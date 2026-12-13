# Continuous deployment — production from `main`

Staging deploys from `develop` ([CD_STAGING.md](CD_STAGING.md)). Production deploys **only commits on `main`**:

- [deploy-production.yml](../../.github/workflows/deploy-production.yml) runs on push to `main` (same paths as staging plus
  `deploy/production/**`) or by hand with `main` selected. Every job requires `refs/heads/main`.
- The GitHub environment `production` allows only the `main` branch, so its secrets are unavailable to any other ref.
- Jobs: **test** → **image** (build `ghcr.io/zaabinh/finance-manager-<service>:<main SHA>` with label
  `org.opencontainers.image.revision=<main SHA>`) → **deploy** (SSH as `deploy`, run
  `sudo -n /usr/local/sbin/dong-deploy-production ai-service|backend|web-admin <main SHA>`, then public readiness check).
- `dong-deploy-production` is the same [deploy.sh](../../deploy/staging/deploy.sh) as staging: verify the image label, switch one
  `*_TAG` in `/srv/dong/.env`, recreate that service, check readiness through Caddy, roll back the tag on failure.

Production therefore has the same layout as staging: [deploy/production/compose.yaml](../../deploy/production/compose.yaml)
with Caddy on `127.0.0.1:18080` in front of `backend`, and per-service tags `BACKEND_TAG`, `AI_SERVICE_TAG`, `WEB_ADMIN_TAG`.
Host Nginx, certificates, volumes and secrets are unchanged.


> **SOURCE-VERIFIED blocker (13/12/2026):** the step "Validate production SSH secrets" exports `SSH_HOST`, `SSH_USER`, `SSH_PRIVATE_KEY`, `SSH_KNOWN_HOSTS`, but its loop dereferences `PROD_SSH_*`. Those shell variables are not exported by the step, so the validation reports them missing even when the GitHub secrets exist. Fix the loop/environment names in a separate reviewed runtime change before relying on this workflow. This documentation audit did not deploy or modify the workflow.

Both Backend Video (redeploy) and Reproduce Video (fresh deployment) use staging. These production commands are for a separate maintenance procedure; they are not video instructions. Workflow source alone does not prove that GitHub environment policies, secrets or the live VPS have been configured.

## One-time setup (admin)

These steps change the live production server. Run them in a maintenance window; step 3 restarts backend, AI and Web Admin.

### 1. GitHub

```bash
# Environment limited to main
gh api -X PUT repos/zaabinh/finance-manager-android/environments/production \
  -F 'deployment_branch_policy[protected_branches]=false' -F 'deployment_branch_policy[custom_branch_policies]=true'
gh api -X POST repos/zaabinh/finance-manager-android/environments/production/deployment-branch-policies -f name=main -f type=branch

# Dedicated CI key (never reuse the staging key)
ssh-keygen -t ed25519 -N '' -C github-actions-deploy-production -f ~/.ssh/fm_production_ci
gh secret set PROD_SSH_PRIVATE_KEY --env production < ~/.ssh/fm_production_ci
gh secret set PROD_SSH_HOST --env production --body '<production IP>'
gh secret set PROD_SSH_USER --env production --body deploy
ssh-keyscan -t ed25519 <production IP> | gh secret set PROD_SSH_KNOWN_HOSTS --env production
```

Compare the scanned host key with `ssh-keygen -lf /etc/ssh/ssh_host_ed25519_key.pub` on the server before trusting it.

### 2. Server: CI key, script, sudoers

```bash
# As root on production, from a reviewed checkout of main
echo "restrict $(cat fm_production_ci.pub)" >> /home/deploy/.ssh/authorized_keys
install -o root -g root -m 0755 deploy/staging/deploy.sh /usr/local/sbin/dong-deploy-production
install -d -o root -g root -m 0700 /srv/dong/releases
echo 'deploy ALL=(root) NOPASSWD: /usr/local/sbin/dong-deploy-production' > /etc/sudoers.d/dong-deploy
chmod 0440 /etc/sudoers.d/dong-deploy && visudo -cf /etc/sudoers.d/dong-deploy
gpasswd -d deploy sudo    # deploy must not keep general sudo
sudo -l -U deploy         # only /usr/local/sbin/dong-deploy-production
```

### 3. Server: move to the Caddy layout

```bash
cd /srv/dong
ts=$(date +%Y%m%d%H%M%S); cp -a compose.yaml compose.yaml.before-caddy-$ts; cp -a .env .env.before-caddy-$ts
install -o root -g root -m 0600 <checkout>/deploy/production/compose.yaml compose.yaml
install -o root -g root -m 0644 <checkout>/deploy/staging/Caddyfile Caddyfile
sha=$(sed -n 's/^RELEASE_SHA=//p' .env)
sed -i "s/^RELEASE_SHA=.*/BACKEND_TAG=$sha\nAI_SERVICE_TAG=$sha\nWEB_ADMIN_TAG=$sha/" .env
grep -c '^RELEASE_SHA=' .env    # 0
docker compose --env-file .env -f compose.yaml config --quiet
docker compose --env-file .env -f compose.yaml up -d --no-build --pull never
docker compose --env-file .env -f compose.yaml exec -T caddy wget -qO- http://backend:8080/actuator/health/readiness
curl -fsS http://127.0.0.1:18080/actuator/health/readiness
```

Rollback: copy back the two `*.before-caddy-*` files, remove `Caddyfile`, run `up -d --remove-orphans`.

### 4. First deployment

GitHub → Actions → Deploy Production → Run workflow → `main`. Or merge a `develop` → `main` pull request that touches a deploy path.

## Operational proof for production (outside both staging videos)

```bash
git fetch origin && git rev-parse origin/main                      # SHA of main
gh run list --workflow deploy-production.yml -L 1                 # run on branch main, same SHA
ssh dong-production "docker ps --format '{{.Names}} {{.Image}}'"  # backend/ai-service/web-admin at that SHA
ssh dong-production "tail -3 /srv/dong/releases/deploy.log"       # deploy ok service=... sha=...
```

Flyway runs at backend startup; an image rollback does not undo a migration. Back up the database before releasing a new migration to `main`.
