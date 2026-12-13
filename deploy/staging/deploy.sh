#!/usr/bin/env bash
# Deploy one service image to the Compose stack in /srv/dong. Called by GitHub Actions as:
#   sudo /usr/local/sbin/dong-deploy-staging <backend|ai-service|web-admin> <40-char commit SHA>
# Production installs this same file as /usr/local/sbin/dong-deploy-production (docs/deployment/CD_PRODUCTION.md).
# The legacy single-SHA invocation still deploys backend.
# Installed root-owned (0755) and allowed via sudoers for the deploy user only; see docs/deployment/CD_STAGING.md.
# Pulls and verifies the image, switches only that service's tag, and attempts rollback on failure.
set -euo pipefail
umask 077

SERVICE=backend
if (( $# == 1 )); then
    SHA="$1"
elif (( $# == 2 )); then
    SERVICE="$1"
    SHA="$2"
else
    echo "usage: deploy.sh [backend|ai-service|web-admin] <40-char lowercase commit SHA>" >&2; exit 2
fi
[[ "$SHA" =~ ^[0-9a-f]{40}$ ]] || { echo "invalid commit SHA" >&2; exit 2; }
case "$SERVICE" in
    backend) TAG_KEY=BACKEND_TAG; READINESS_URL=http://backend:8080/actuator/health/readiness ;;
    ai-service) TAG_KEY=AI_SERVICE_TAG; READINESS_URL=http://ai-service:8000/health ;;
    web-admin) TAG_KEY=WEB_ADMIN_TAG; READINESS_URL=http://web-admin/health ;;
    *) echo "unsupported service: $SERVICE" >&2; exit 2 ;;
esac

DIR=/srv/dong
LOCAL_IMAGE="finance-manager-$SERVICE"
REGISTRY_IMAGE="ghcr.io/zaabinh/$LOCAL_IMAGE"
READINESS_TIMEOUT=180   # polling sleep budget in seconds, excluding request execution time
LOG="$DIR/releases/deploy.log"
cd "$DIR"
exec 9>"$DIR/releases/.deploy.lock"
flock -n 9 || { echo "another deployment is running" >&2; exit 3; }

log() { printf '%s %s\n' "$(date -u +%FT%TZ)" "$*" | tee -a "$LOG"; }
compose() { docker compose --env-file .env -f compose.yaml "$@"; }
set_tag() { sed -i "s/^$TAG_KEY=.*/$TAG_KEY=$1/" .env; }
ready() {
    # FastAPI JSON may include whitespace; accept its native health payload as well as Actuator's.
    compose exec -T caddy wget -q -T 5 -O- "$READINESS_URL" 2>/dev/null | grep -Eq '"status"[[:space:]]*:[[:space:]]*"UP"'
}
wait_ready() {
    local waited=0
    until ready; do
        (( waited >= READINESS_TIMEOUT )) && return 1
        sleep 5; waited=$(( waited + 5 ))
    done
}

# Refuse ambiguous dotenv syntax rather than changing one value while Compose uses another.
assignments="$(grep -Ec "^[[:space:]]*(export[[:space:]]+)?$TAG_KEY([[:space:]]*=|[[:space:]]*(#.*)?$)" .env || true)"
PREVIOUS="$(sed -n "s/^$TAG_KEY=//p" .env)"
[[ "$assignments" == 1 && "$PREVIOUS" =~ ^[a-zA-Z0-9_][a-zA-Z0-9_.-]{0,127}$ ]] || {
    log "abort: .env must contain exactly one $TAG_KEY=<valid Docker tag> assignment"; exit 2;
}
# Legacy local tags are supported for the first CD rollback; new deployments always use full SHAs.
docker image inspect "$LOCAL_IMAGE:$PREVIOUS" >/dev/null
log "deploy start service=$SERVICE sha=$SHA previous=$PREVIOUS"

docker pull -q "$REGISTRY_IMAGE:$SHA"
revision="$(docker image inspect -f '{{ index .Config.Labels "org.opencontainers.image.revision" }}' "$REGISTRY_IMAGE:$SHA")"
[[ "$revision" == "$SHA" ]] || { log "abort: image revision label does not match requested SHA"; exit 4; }
docker tag "$REGISTRY_IMAGE:$SHA" "$LOCAL_IMAGE:$SHA"

switched=0
finish() {
    local status=$?
    trap - EXIT
    if (( status != 0 && switched == 1 )); then
        log "deploy failed service=$SERVICE for $SHA; rolling back to $PREVIOUS" || true
        compose logs --no-color --tail 80 "$SERVICE" >> "$LOG" 2>&1 || true
        if set_tag "$PREVIOUS" && compose up -d --no-deps --no-build --pull never "$SERVICE" && wait_ready; then
            log "rollback ok tag=$PREVIOUS service=$SERVICE" || true
        else
            log "rollback failed tag=$PREVIOUS service=$SERVICE - manual action needed" || true
        fi
    fi
    exit "$status"
}
trap finish EXIT
trap 'exit 130' INT
trap 'exit 143' TERM

# Arm before mutation so a failing write cannot bypass the rollback attempt.
switched=1
set_tag "$SHA"
compose config --quiet
compose up -d --no-deps --no-build --pull never "$SERVICE"
if wait_ready; then
    log "deploy ok service=$SERVICE sha=$SHA image=$(docker image inspect -f '{{.Id}}' "$LOCAL_IMAGE:$SHA")"
    exit 0
fi

log "readiness failed for $SHA"
exit 1
