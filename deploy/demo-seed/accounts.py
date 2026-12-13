"""Explicit account bootstrap; demo accounts remain staging-only."""
import json
import os
import re
import subprocess
import sys
import uuid

import bcrypt
from seed import literal


def query(sql):
    result = subprocess.run(['psql', '-X', '-Atq', '-v', 'ON_ERROR_STOP=1'],
                            input=sql, text=True, capture_output=True, timeout=120)
    if result.returncode:
        raise ValueError('Account operation refused; check account identity, role and database schema')
    return result.stdout.strip()


def check_target():
    mode = os.environ.get('ACCOUNT_ENV')
    database = os.environ.get('PGDATABASE', '')
    if mode not in ('staging', 'production', 'local') or os.environ.get('ACCOUNT_EXPECTED_DATABASE') != database:
        raise ValueError('Explicit matching account environment/database required')
    if mode != 'local' and database != 'finance_manager_' + mode:
        raise ValueError('Unexpected database')
    if mode == 'local' and not re.fullmatch(r'finance_manager_demo_[a-z0-9_]+', database):
        raise ValueError('Isolated local database required')
    if query('SELECT current_database()') != database or query('SELECT string_agg(version,\',\' ORDER BY version::int) FROM fintrack.flyway_schema_history WHERE success AND version IS NOT NULL') != ','.join(map(str, range(1, 19))):
        raise ValueError('Expected database with Flyway V1-V18')
    return mode


def credentials(action, mode):
    if action not in ('admin', 'demo-credentials') or (action == 'demo-credentials' and mode == 'production'):
        raise ValueError('Demo credentials are staging-only')
    prefix = 'ADMIN' if action == 'admin' else 'DEMO'
    username = os.environ.get(prefix + '_USERNAME', '')
    password = os.environ.pop(prefix + '_PASSWORD', '').encode()
    if not re.fullmatch(r'\w{3,50}', username, re.ASCII) or not 8 <= len(password) <= 72:
        raise ValueError('Username and password (8-72 UTF-8 bytes) required')
    return username, password


def check_existing(action, user, password):
    # Never adopt another role or silently reset an existing password.
    if user['role'] != ('ADMIN' if action == 'admin' else 'USER') or user['status'] != 'ACTIVE' or not user['email_verified']:
        raise ValueError('Existing account role/status differs; preserving account')
    if not bcrypt.checkpw(password, user['password_hash'].encode()):
        raise ValueError('Configured password differs; existing password preserved')


def valid_email(email):
    local, at, domain = email.partition('@')
    plain = local and domain and not any(c.isspace() or c == '@' for c in local + domain)
    return bool(at and plain and '.' in domain.strip('.'))


def create_admin(username, password):
    if os.environ.get('ACCOUNT_BACKUP_CONFIRMED') != 'BACKUP_VERIFIED':
        raise ValueError('Verified backup required')
    email = os.environ.get('ADMIN_EMAIL', '')
    if not valid_email(email):
        raise ValueError('ADMIN_EMAIL required')
    hashed = bcrypt.hashpw(password, bcrypt.gensalt(12)).decode()
    query('BEGIN; SET LOCAL lock_timeout=\'10s\'; INSERT INTO fintrack.users '
          '(id,username,email,password_hash,role,status,email_verified,onboarding_completed) VALUES (' +
          ','.join(map(literal, [str(uuid.uuid4()), username, email, hashed, 'ADMIN', 'ACTIVE'])) + ',true,true); COMMIT;')


def main():
    action = sys.argv[1]
    mode = check_target()
    username, password = credentials(action, mode)
    rows = query('SELECT row_to_json(u) FROM (SELECT id,role,status,email_verified,password_hash FROM fintrack.users WHERE username=' + literal(username) + ') u;')
    if rows:
        check_existing(action, json.loads(rows), password)
    elif action == 'admin':
        create_admin(username, password)
    else:
        raise ValueError('Demo account missing; run staging dataset seed first')
    print(json.dumps({'status': 'PASS', 'action': action, 'username': username, 'environment': mode}))


if __name__ == '__main__':
    try:
        main()
    except (ValueError, subprocess.TimeoutExpired) as error:
        print(str(error), file=sys.stderr)
        sys.exit(1)
