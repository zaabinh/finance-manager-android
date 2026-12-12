"""Host-side Docker runner. Credentials come from /srv/dong/.env, never arguments."""
import argparse
import json
import os
from pathlib import Path
import subprocess
import tempfile


def run(args, **kwargs):
    return subprocess.run(args, check=True, **kwargs)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('action', choices=['admin', 'demo-credentials', 'seed', 'verify'])
    parser.add_argument('--environment', choices=['staging', 'production'], required=True)
    args = parser.parse_args()
    if args.environment == 'production' and args.action != 'admin':
        parser.error('Demo commands are staging-only')
    image = os.environ.get('DEMO_SEED_IMAGE', 'finance-manager-demo-seed:2026.12.12-env1')
    project = 'dong-' + args.environment
    info = json.loads(run(['docker', 'inspect', project + '-postgres-1'], capture_output=True, text=True).stdout)[0]
    backend = json.loads(run(['docker', 'inspect', project + '-backend-1'], capture_output=True, text=True).stdout)[0]
    profile = 'prod' if args.environment == 'production' else 'staging'
    for container in (info, backend):
        if not container['State']['Running'] or container['Config']['Labels'].get('com.docker.compose.project') != project:
            raise ValueError('Unexpected stack')
    if 'SPRING_PROFILES_ACTIVE=' + profile not in backend['Config']['Env']:
        raise ValueError('Unexpected backend profile')
    raw = run(['docker', 'run', '--rm', '--user', '0:0', '--network', 'none', '--read-only',
               '--cap-drop', 'ALL', '--security-opt', 'no-new-privileges', '--mount',
               'type=bind,src=/srv/dong/.env,dst=/runtime.env,readonly', '--entrypoint', 'cat', image,
               '/runtime.env'], capture_output=True, text=True).stdout
    config = {}
    for line in raw.splitlines():
        if '=' in line and not line.lstrip().startswith('#'):
            key, value = line.split('=', 1)
            config[key.strip()] = value.strip().strip('\"\'')
    db = dict(line.split('=', 1) for line in info['Config']['Env'] if '=' in line)
    env = {'PGHOST': 'postgres', 'PGPORT': '5432', 'PGDATABASE': db['POSTGRES_DB'],
           'PGUSER': db['POSTGRES_USER'], 'PGPASSWORD': db['POSTGRES_PASSWORD'],
           'ACCOUNT_ENV': args.environment, 'ACCOUNT_EXPECTED_DATABASE': db['POSTGRES_DB']}
    if db['POSTGRES_DB'] != 'finance_manager_' + args.environment:
        raise ValueError('Unexpected database')
    keys = ['ADMIN_USERNAME', 'ADMIN_EMAIL', 'ADMIN_PASSWORD'] if args.action == 'admin' else [
        'DEMO_USERNAME', 'DEMO_PASSWORD', 'DEMO_NAMESPACE', 'DEMO_AS_OF']
    for key in keys:
        if not config.get(key) or '\n' in config[key] or '\r' in config[key]:
            raise ValueError('Missing/invalid .env key: ' + key)
        env[key] = config[key]
    state = Path.home() / '.local/state/dong-demo-seed'
    state.mkdir(parents=True, exist_ok=True, mode=0o700)
    os.chmod(state, 0o700)
    if args.action in ('seed', 'verify'):
        env.update(DEMO_ENV='staging', DEMO_EXPECTED_DATABASE=db['POSTGRES_DB'],
                   DEMO_CONFIRM_STAGING='I_UNDERSTAND_DEMO_DATA')
        target = state / 'seed.env'
        if target.is_symlink():
            raise ValueError('Symlink credential file refused')
        with tempfile.NamedTemporaryFile(mode='w', dir=state, delete=False) as handle:
            for key, value in env.items():
                handle.write(key + '=' + value + '\n')
            temporary = handle.name
        os.replace(temporary, target)
        run(['bash', str(Path(__file__).with_name('run.sh')), args.action],
            env={**os.environ, 'DEMO_SEED_IMAGE': image, 'DEMO_SEED_STATE_DIR': str(state)})
        return
    with tempfile.NamedTemporaryFile(mode='w', dir=state) as handle:
        for key, value in env.items():
            handle.write(key + '=' + value + '\n')
        handle.flush()
        job = ['docker', 'run', '--rm', '--read-only', '--cap-drop', 'ALL', '--security-opt',
               'no-new-privileges', '--network', project + '_default', '--env-file', handle.name]
        if args.action == 'admin':
            backups = state / 'backups'
            backups.mkdir(exist_ok=True, mode=0o700)
            with tempfile.NamedTemporaryFile(dir=backups, suffix='.dump', delete=False) as backup:
                run(job + ['--entrypoint', 'pg_dump', image, '-Fc', '--no-owner', '--no-acl'], stdout=backup)
                backup.flush()
                with open(backup.name, 'rb') as source:
                    run(['docker', 'run', '--rm', '-i', '--network', 'none', '--entrypoint', 'pg_restore', image, '--list'], stdin=source, stdout=subprocess.DEVNULL)
        run(job + ['-e', 'ACCOUNT_BACKUP_CONFIRMED=BACKUP_VERIFIED', '--entrypoint', 'python3', image,
                   '/app/accounts.py', args.action])


if __name__ == '__main__':
    os.umask(0o077)
    main()
