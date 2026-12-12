#!/usr/bin/env bash
set -euo pipefail
umask 077
action="${1:-seed}"
[[ "$action" == seed || "$action" == verify ]] || { echo 'Usage: run.sh [seed|verify]' >&2; exit 1; }
image="${DEMO_SEED_IMAGE:-finance-manager-demo-seed:2026.12.12}"
state="${DEMO_SEED_STATE_DIR:-$HOME/.local/state/dong-demo-seed}"
fail() { printf '%s\n' "$*" >&2; exit 1; }
for tool in docker openssl flock; do command -v "$tool" >/dev/null || fail "Missing $tool"; done
mkdir -p "$state/backups"
chmod 0700 "$state" "$state/backups"
exec 9>"$state/seed.lock"
flock -n 9 || fail 'Another seed job is running.'

# Inspect the existing stack; never create/reconfigure a backend or database here.
db_container=dong-staging-postgres-1
backend_container=dong-staging-backend-1
for container in "$db_container" "$backend_container"; do
    project="$(docker inspect -f '{{index .Config.Labels "com.docker.compose.project"}}' "$container")"
    [[ "$project" == dong-staging ]] || fail 'Only the dong-staging stack is supported.'
    [[ "$(docker inspect -f '{{.State.Running}}' "$container")" == true ]] || fail "$container is not running."
done
backend_env="$(docker inspect -f '{{range .Config.Env}}{{println .}}{{end}}' "$backend_container")"
[[ "$(printf '%s\n' "$backend_env" | sed -n 's/^SPRING_PROFILES_ACTIVE=//p')" == staging ]] || fail 'Backend is not staging.'
network=dong-staging_default
[[ "$(docker network inspect -f '{{index .Labels "com.docker.compose.project"}}' "$network")" == dong-staging ]] || fail 'Unexpected Docker network.'
db_env="$(docker inspect -f '{{range .Config.Env}}{{println .}}{{end}}' "$db_container")"
database="$(printf '%s\n' "$db_env" | sed -n 's/^POSTGRES_DB=//p')"
[[ "$database" == *staging* && "${database,,}" != *prod* ]] || fail 'Refusing non-staging database.'
env_file="$state/seed.env"
[[ ! -L "$env_file" ]] || fail 'Credential file must not be a symbolic link.'
if [[ ! -f "$env_file" ]]; then
    namespace="${DEMO_NAMESPACE:-reviewer-2026}"
    [[ "$namespace" =~ ^[a-z][a-z0-9-]{0,27}$ ]] || fail 'Invalid namespace.'
    cutoff="$(docker run --rm --network none --read-only --cap-drop ALL --security-opt no-new-privileges "$image" default-date)"
    temporary="$(mktemp "$state/seed-env.XXXXXXXX")"
    trap 'rm -f -- "${temporary:-}"' EXIT
    {
        printf 'PGHOST=postgres\nPGPORT=5432\n'
        while IFS= read -r line; do
            case "$line" in
                POSTGRES_DB=*) printf 'PGDATABASE=%s\n' "${line#*=}";;
                POSTGRES_USER=*) printf 'PGUSER=%s\n' "${line#*=}";;
                POSTGRES_PASSWORD=*) printf 'PGPASSWORD=%s\n' "${line#*=}";;
            esac
        done <<< "$db_env"
        printf 'DEMO_ENV=staging\nDEMO_EXPECTED_DATABASE=%s\nDEMO_CONFIRM_STAGING=I_UNDERSTAND_DEMO_DATA\n' "$database"
        printf 'DEMO_NAMESPACE=%s\nDEMO_AS_OF=%s\n' "$namespace" "$cutoff"
        printf 'DEMO_PASSWORD=%s\n' "$(openssl rand -hex 16)"
    } > "$temporary"
    mv -T "$temporary" "$env_file"
    temporary=''
fi
chmod 0600 "$env_file"
[[ "$(sed -n 's/^PGDATABASE=//p' "$env_file")" == "$database" ]] || fail 'Saved target differs from this staging database.'
unset backend_env db_env
job=(docker run --rm --read-only --tmpfs /tmp:rw,noexec,nosuid,size=16m --cap-drop ALL
     --security-opt no-new-privileges --network "$network" --env-file "$env_file")
if [[ "$action" == seed ]]; then
    backup="$(mktemp "$state/backups/before-seed-XXXXXXXX.dump")"
    if ! "${job[@]}" "$image" backup > "$backup"; then
        rm -f -- "$backup"
        fail 'Backup failed; no seed was executed.'
    fi
    test -s "$backup" || fail 'Backup is empty; no seed was executed.'
    docker run --rm -i --network none --read-only --cap-drop ALL --security-opt no-new-privileges \
        --entrypoint pg_restore "$image" --list < "$backup" > /dev/null
    printf 'Verified backup: %s\n' "$backup"
    "${job[@]}" -e DEMO_BACKUP_CONFIRMED=BACKUP_VERIFIED "$image" seed
fi
"${job[@]}" "$image" verify
printf 'Login password is stored privately in %s (DEMO_PASSWORD); no password is embedded in the image.\n' "$env_file"
