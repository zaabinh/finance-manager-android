"""Host-side Docker runner. Credentials come from /srv/dong/.env, never arguments."""
import argparse
import json
import os
from pathlib import Path
import re
import subprocess
import tempfile

# Image reference: name[:tag][@sha256:digest]; refuses option-like or spaced values.
IMAGE_REF = re.compile(r'[a-z0-9][a-z0-9._/-]*(?::[A-Za-z0-9._-]{1,128})?(?:@sha256:[0-9a-f]{64})?')


def run(args, **kwargs):
    return subprocess.run(args, check=True, **kwargs)


def inspect(name):
    return json.loads(run(['docker', 'inspect', name], capture_output=True, text=True).stdout)[0]


def seed_image():
    image = os.environ.get('DEMO_SEED_IMAGE', 'finance-manager-demo-seed:2026.12.12-env1')
    if not IMAGE_REF.fullmatch(image):
        raise ValueError('Invalid DEMO_SEED_IMAGE')
    return image


def check_stack(environment):
    project = 'dong-' + environment
    info = inspect(project + '-postgres-1')
    backend = inspect(project + '-backend-1')
    profile = 'prod' if environment == 'production' else 'staging'
    for container in (info, backend):
        if not container['State']['Running'] or container['Config']['Labels'].get('com.docker.compose.project') != project:
            raise ValueError('Unexpected stack')
    if 'SPRING_PROFILES_ACTIVE=' + profile not in backend['Config']['Env']:
        raise ValueError('Unexpected backend profile')
    db = {}
    for line in info['Config']['Env']:
        key, separator, value = line.partition('=')
        if separator:
            db[key] = value
    if db['POSTGRES_DB'] != 'finance_manager_' + environment:
        raise ValueError('Unexpected database')
    return project, db


def read_runtime_env(image):
    raw = run(['docker', 'run', '--rm', '--user', '0:0', '--network', 'none', '--read-only',
               '--cap-drop', 'ALL', '--security-opt', 'no-new-privileges', '--mount',
               'type=bind,src=/srv/dong/.env,dst=/runtime.env,readonly', '--entrypoint', 'cat', image,
               '/runtime.env'], capture_output=True, text=True).stdout
    config = {}
    for line in raw.splitlines():
        if '=' in line and not line.lstrip().startswith('#'):
            key, value = line.split('=', 1)
            config[key.strip()] = value.strip().strip('\"\'')
    return config


def job_env(action, environment, db, config):
    env = {'PGHOST': 'postgres', 'PGPORT': '5432', 'PGDATABASE': db['POSTGRES_DB'],
           'PGUSER': db['POSTGRES_USER'], 'PGPASSWORD': db['POSTGRES_PASSWORD'],
           'ACCOUNT_ENV': environment, 'ACCOUNT_EXPECTED_DATABASE': db['POSTGRES_DB']}
    keys = ['ADMIN_USERNAME', 'ADMIN_EMAIL', 'ADMIN_PASSWORD'] if action == 'admin' else [
        'DEMO_USERNAME', 'DEMO_PASSWORD', 'DEMO_NAMESPACE', 'DEMO_AS_OF']
    for key in keys:
        if not config.get(key) or '\n' in config[key] or '\r' in config[key]:
            raise ValueError('Missing/invalid .env key: ' + key)
        env[key] = config[key]
    return env


def write_env(handle, env):
    for key, value in env.items():
        handle.write(key + '=' + value + '\n')


def run_dataset(action, env, db, state, image):
    env.update(DEMO_ENV='staging', DEMO_EXPECTED_DATABASE=db['POSTGRES_DB'],
               DEMO_CONFIRM_STAGING='I_UNDERSTAND_DEMO_DATA')
    target = state / 'seed.env'
    if target.is_symlink():
        raise ValueError('Symlink credential file refused')
    with tempfile.NamedTemporaryFile(mode='w', dir=state, delete=False) as handle:
        write_env(handle, env)
        temporary = handle.name
    os.replace(temporary, target)
    run(['bash', str(Path(__file__).with_name('run.sh')), action],
        env={**os.environ, 'DEMO_SEED_IMAGE': image, 'DEMO_SEED_STATE_DIR': str(state)})


def run_account(action, env, project, state, image):
    with tempfile.NamedTemporaryFile(mode='w', dir=state) as handle:
        write_env(handle, env)
        handle.flush()
        job = ['docker', 'run', '--rm', '--read-only', '--cap-drop', 'ALL', '--security-opt',
               'no-new-privileges', '--network', project + '_default', '--env-file', handle.name]
        if action == 'admin':
            backups = state / 'backups'
            backups.mkdir(exist_ok=True, mode=0o700)
            with tempfile.NamedTemporaryFile(dir=backups, suffix='.dump', delete=False) as backup:
                run(job + ['--entrypoint', 'pg_dump', image, '-Fc', '--no-owner', '--no-acl'], stdout=backup)
                backup.flush()
                with open(backup.name, 'rb') as source:
                    run(['docker', 'run', '--rm', '-i', '--network', 'none', '--entrypoint', 'pg_restore', image, '--list'], stdin=source, stdout=subprocess.DEVNULL)
        run(job + ['-e', 'ACCOUNT_BACKUP_CONFIRMED=BACKUP_VERIFIED', '--entrypoint', 'python3', image,
                   '/app/accounts.py', action])


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('action', choices=['admin', 'demo-credentials', 'seed', 'verify'])
    parser.add_argument('--environment', choices=['staging', 'production'], required=True)
    args = parser.parse_args()
    if args.environment == 'production' and args.action != 'admin':
        parser.error('Demo commands are staging-only')
    # Rebind CLI values to literals so nothing user-typed reaches a docker argument.
    environment = 'production' if args.environment == 'production' else 'staging'
    image = seed_image()
    project, db = check_stack(environment)
    env = job_env(args.action, environment, db, read_runtime_env(image))
    state = Path.home() / '.local/state/dong-demo-seed'
    state.mkdir(parents=True, exist_ok=True, mode=0o700)
    os.chmod(state, 0o700)
    if args.action in ('seed', 'verify'):
        run_dataset('seed' if args.action == 'seed' else 'verify', env, db, state, image)
    else:
        run_account('admin' if args.action == 'admin' else 'demo-credentials', env, project, state, image)


if __name__ == '__main__':
    os.umask(0o077)
    main()
