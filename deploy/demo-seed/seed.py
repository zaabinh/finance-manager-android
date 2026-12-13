"""One-shot synthetic ledger seed. No reset, production mode or admin bootstrap."""
import argparse
import json
import os
import re
import subprocess
import sys
from datetime import date, datetime, timedelta

import bcrypt
from dataset import MAX_AS_OF, NAMESPACE, ZONE, build


def check_database(env):
    database = env.get("PGDATABASE", "")
    mode = env.get("DEMO_ENV", "")
    if "prod" in database.lower() or not re.fullmatch(r"[a-z][a-z0-9_]{0,62}", database):
        raise ValueError("Production or invalid database refused")
    if env.get("DEMO_EXPECTED_DATABASE") != database:
        raise ValueError("DEMO_EXPECTED_DATABASE must match PGDATABASE")
    if mode == "staging":
        if "staging" not in database or env.get("DEMO_CONFIRM_STAGING") != "I_UNDERSTAND_DEMO_DATA":
            raise ValueError("Staging database and explicit confirmation required")
    elif mode == "local":
        if not re.fullmatch(r"(?:dong_demo|finance_manager_demo)_[a-z0-9_]+", database):
            raise ValueError("Local mode requires an isolated demo database")
    else:
        raise ValueError("Only local and staging modes are supported")
    return database


def rename_main(data, username):
    if not re.fullmatch(r'\w{3,50}', username, re.ASCII):
        raise ValueError('Invalid DEMO_USERNAME')
    main_id = data['accounts']['main']['id']
    data['accounts']['main']['username'] = username
    for user in data['tables']['users']:
        if user['id'] == main_id:
            user['username'] = username


def settings(env):
    database = check_database(env)
    cutoff = date.fromisoformat(env.get("DEMO_AS_OF", ""))
    # A complete past day keeps reruns deterministic and avoids future postings.
    if cutoff >= datetime.now(ZONE).date():
        raise ValueError("DEMO_AS_OF must be before today in Asia/Ho_Chi_Minh")
    namespace = env.get("DEMO_NAMESPACE", NAMESPACE)
    data = build(namespace, cutoff)
    username = env.get('DEMO_USERNAME')
    if username:
        rename_main(data, username)
    return database, data


def literal(value):
    return "'" + value.replace("'", "''") + "'"


def guard(database):
    return f"""
DO $guard$
BEGIN
 IF current_database() <> {literal(database)} OR lower(current_database()) LIKE '%prod%' THEN
  RAISE EXCEPTION 'Unexpected or production database';
 END IF;
 IF (SELECT array_agg(version::int ORDER BY version::int)
     FROM fintrack.flyway_schema_history WHERE success AND version IS NOT NULL)
    IS DISTINCT FROM ARRAY(SELECT generate_series(1,18)) THEN
  RAISE EXCEPTION 'Expected Flyway V1-V18; review schema compatibility';
 END IF;
END $guard$;
"""


def render(database, data, password_hash=None):
    sql = ["BEGIN ISOLATION LEVEL REPEATABLE READ;",
           "SET LOCAL statement_timeout='60s'; SET LOCAL lock_timeout='10s';",
           guard(database),
           "SELECT pg_advisory_xact_lock(hashtextextended(" + literal('dong-demo:'+data['namespace']) + ",118));"]
    specs = []
    for table, rows in data["tables"].items():
        columns = ",".join(rows[0])
        payload = literal(json.dumps(rows, ensure_ascii=False, separators=(",", ":")))
        sql.append(f"CREATE TEMP TABLE _demo_{table} ON COMMIT DROP AS "
                   f"SELECT (jsonb_populate_record(NULL::fintrack.{table},value)).* "
                   f"FROM jsonb_array_elements({payload}::jsonb);")
        specs.append((table, columns, "id" if table == "users" else "user_id"))
    sql.append("""
DO $dates$ BEGIN
 IF EXISTS(SELECT 1 FROM _demo_transactions WHERE occurred_at >= statement_timestamp()) THEN
  RAISE EXCEPTION 'Future transactions refused';
 END IF;
END $dates$;
""")
    if password_hash is not None:
        if not re.fullmatch(r"\$2[aby]\$12\$[./A-Za-z0-9]{53}", password_hash):
            raise ValueError("Invalid BCrypt cost-12 hash")
        sql.append("""
DO $seed$
DECLARE existing_count int;
BEGIN
 IF EXISTS(SELECT 1 FROM fintrack.users u JOIN _demo_users d
     ON (u.username=d.username OR u.email=d.email) AND u.id<>d.id) THEN
  RAISE EXCEPTION 'Username/email collision; refusing adoption';
 END IF;
 SELECT count(*) INTO existing_count FROM fintrack.users WHERE id IN(SELECT id FROM _demo_users);
 IF existing_count=0 THEN
""")
        for table, columns, _ in specs:
            extra_columns = ",password_hash" if table == "users" else ""
            extra_values = "," + literal(password_hash) if table == "users" else ""
            sql.append(f"INSERT INTO fintrack.{table}({columns}{extra_columns}) "
                       f"SELECT {columns}{extra_values} FROM _demo_{table};")
        sql.append("""
 ELSIF existing_count<>(SELECT count(*) FROM _demo_users) THEN
  RAISE EXCEPTION 'Partial baseline; refusing repair';
 END IF;
END $seed$;
""")
    sql.append("SET CONSTRAINTS ALL IMMEDIATE; DO $verify$ BEGIN")
    for table, columns, owner in specs:
        sql.append(f"""
 IF EXISTS(
  (SELECT {columns} FROM fintrack.{table} WHERE {owner} IN(SELECT id FROM _demo_users)
   EXCEPT SELECT {columns} FROM _demo_{table})
  UNION ALL
  (SELECT {columns} FROM _demo_{table}
   EXCEPT SELECT {columns} FROM fintrack.{table} WHERE {owner} IN(SELECT id FROM _demo_users))
 ) THEN RAISE EXCEPTION 'Modified {table} baseline; preserving interactive changes'; END IF;
""")
    sql.append(r"""
 IF EXISTS(SELECT 1 FROM fintrack.users WHERE id IN(SELECT id FROM _demo_users)
           AND password_hash !~ '^\$2[aby]\$12\$[./A-Za-z0-9]{53}$') THEN
  RAISE EXCEPTION 'Invalid account password hash';
 END IF;
 IF EXISTS(
  SELECT 1 FROM (
   SELECT w.opening_balance_minor + sum(e.delta_minor) OVER(
    PARTITION BY e.wallet_id ORDER BY t.occurred_at,t.id ROWS UNBOUNDED PRECEDING) AS balance
   FROM fintrack.transaction_entries e JOIN fintrack.transactions t ON t.id=e.transaction_id
   JOIN fintrack.wallets w ON w.id=e.wallet_id WHERE t.status='POSTED' AND e.user_id IN(SELECT id FROM _demo_users)
  ) balances WHERE balance<0
 ) THEN RAISE EXCEPTION 'Chronological wallet overdraft'; END IF;
 IF EXISTS(
  SELECT t.id FROM fintrack.transactions t JOIN fintrack.transaction_entries e ON e.transaction_id=t.id
  WHERE t.user_id IN(SELECT id FROM _demo_users)
  GROUP BY t.id HAVING
    (t.transaction_type='TRANSFER' AND (count(*)<>2 OR sum(e.delta_minor)<>0)) OR
    (t.transaction_type='INCOME' AND (count(*)<>1 OR sum(e.delta_minor)<>t.amount_minor)) OR
    (t.transaction_type='EXPENSE' AND (count(*)<>1 OR sum(e.delta_minor)<>-t.amount_minor))
 ) THEN RAISE EXCEPTION 'Unbalanced transaction ledger'; END IF;
END $verify$;
""")
    sql.append("COMMIT;" if password_hash is not None else "ROLLBACK;")
    return "\n".join(sql)


def psql(sql):
    # Capture errors without printing SQL/payload/password hashes to operator logs.
    result = subprocess.run(["psql", "-X", "-q", "-v", "ON_ERROR_STOP=1"], input=sql,
                            text=True, encoding="utf-8", capture_output=True, timeout=120)
    if result.returncode:
        message = next((line.split("ERROR:", 1)[1].strip() for line in result.stderr.splitlines()
                        if "ERROR:" in line), "Database operation failed; check connectivity and credentials")
        raise RuntimeError(message)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("action", choices=["seed", "verify", "backup", "default-date"], nargs="?", default="seed")
    action = parser.parse_args().action
    if action == "default-date":
        print(min(datetime.now(ZONE).date()-timedelta(days=1), MAX_AS_OF).isoformat())
        return
    database, data = settings(os.environ)
    if action == "backup":
        psql("BEGIN; " + guard(database) + " ROLLBACK;")
        result = subprocess.run(["pg_dump", "--format=custom", "--no-owner", "--no-acl"],
                                stdout=sys.stdout.buffer, stderr=subprocess.PIPE, timeout=180)
        if result.returncode:
            raise RuntimeError("Backup failed; seed was not executed")
        return
    password_hash = None
    if action == "seed":
        if os.environ.get("DEMO_BACKUP_CONFIRMED") != "BACKUP_VERIFIED":
            raise ValueError("Use run.sh: a verified backup is required before seed")
        password = os.environ.pop("DEMO_PASSWORD", "").encode("utf-8")
        if not 8 <= len(password) <= 72:
            raise ValueError("DEMO_PASSWORD must be 8-72 UTF-8 bytes; no default password is supplied")
        password_hash = bcrypt.hashpw(password, bcrypt.gensalt(rounds=12)).decode("ascii")
    psql(render(database, data, password_hash))
    print(json.dumps({"status": "PASS", "action": action, "namespace": data["namespace"],
                      "as_of": data["as_of"], "main_username": data["accounts"]["main"]["username"],
                      "expected": data["expected"]}, ensure_ascii=False))


if __name__ == "__main__":
    try:
        main()
    except (ValueError, RuntimeError, subprocess.TimeoutExpired) as error:
        print("Seed refused: " + str(error), file=sys.stderr)
        sys.exit(1)
