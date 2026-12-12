# Demo seed container

See [the Vietnamese deployment guide](../../docs/deployment/DEMO_SEED.md).

```bash
docker build -t finance-manager-demo-seed:2026.12.12 deploy/demo-seed
# On the staging VPS, with access to the existing dong-staging Docker stack:
bash deploy/demo-seed/run.sh
```

The image contains Python, BCrypt, PostgreSQL 17 clients and a synthetic November/December 2026 ledger. It never starts a database or backend. It has no production mode, reset command, default password or admin bootstrap. Only `dataset.py` and `seed.py` enter the image; credentials, backups, tests and shell helpers do not.
