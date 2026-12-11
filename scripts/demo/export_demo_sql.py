"""Export portable demo SQL; auxiliary credentials are supplied only at execution."""
import argparse
import json
import os
import tempfile
import uuid
from datetime import date
from pathlib import Path
from dataset import build, NAMESPACE, AS_OF, MAIN_USERNAME

SQL_DIR = Path(__file__).parent / "sql"
PROJECT_ROOT = Path(__file__).resolve().parents[2]
SEED_SQL = "seed_demo.sql"
VERIFY_SQL = "verify_demo.sql"
RESET_SQL = "reset_demo_local.sql"
ADMIN_SQL = "admin_local.sql"
EXTEND_SQL = "extend_demo.sql"
LOGIN_SQL = "update_demo_login.sql"
SQL_ENTRYPOINTS = (SEED_SQL, VERIFY_SQL, RESET_SQL, ADMIN_SQL, EXTEND_SQL, LOGIN_SQL)
ARTIFACT_NAMES = frozenset((*SQL_ENTRYPOINTS, "expected.json"))
# Public demo credential requested by the owner: Demo@123, only for the main fixture.
MAIN_PASSWORD_HASH = "$2b$12$Rzy1DAf7ijpoC8S.Am4c3up.R1efsdZzkGnaehrGDuYU0Q.RfYhqC"


def export_directory(value):
    requested = Path(value).expanduser()
    if ".." in requested.parts:
        raise ValueError("Export path must not contain parent traversal")
    destination = requested.absolute()
    roots = (SQL_DIR.absolute(), PROJECT_ROOT / ".demo-state", Path(tempfile.gettempdir()).resolve())
    root = next((base for base in roots if destination.is_relative_to(base)), None)
    if root is None:
        raise ValueError("Export only to scripts/demo/sql, .demo-state, or the OS temporary directory")
    for part in (destination, *destination.parents):
        if part.is_symlink() or getattr(part, "is_junction", lambda: False)():
            raise ValueError("Export directories must not use symbolic links or junctions")
        if part == root:
            break
    if not destination.resolve().is_relative_to(root.resolve()):
        raise ValueError("Export path escapes its allowed root")
    destination.mkdir(parents=True, exist_ok=True)
    return destination.resolve()


def write_artifacts(destination, artifacts):
    if set(artifacts) != ARTIFACT_NAMES:
        raise ValueError("Unexpected export artifact names")
    for name, text in artifacts.items():
        target = destination / name
        if target.is_symlink():
            raise ValueError("Export artifacts must not be symbolic links")
        # Replacing the directory entry never truncates an unrelated hard-link target.
        temporary = None
        try:
            with tempfile.NamedTemporaryFile(mode="w", encoding="utf-8", newline="\n", dir=destination, delete=False) as staged:
                temporary = Path(staged.name)
                staged.write(text)
            os.replace(temporary, target)
        finally:
            if temporary is not None:
                temporary.unlink(missing_ok=True)
CONTEXT = r"""
\set ON_ERROR_STOP on
\set QUIET on
\getenv demo_env DEMO_ENV
\getenv demo_db DEMO_EXPECTED_DATABASE
\if :{?demo_env}
\else
\echo 'Set DEMO_ENV=local or staging.'
\quit 1
\endif
\if :{?demo_db}
\else
\echo 'Set DEMO_EXPECTED_DATABASE to the exact target database.'
\quit 1
\endif
\getenv demo_staging DEMO_CONFIRM_STAGING
\if :{?demo_staging}
\else
\set demo_staging ''
\endif
\getenv demo_future DEMO_ALLOW_FUTURE
\if :{?demo_future}
\else
\set demo_future ''
\endif
BEGIN ISOLATION LEVEL REPEATABLE READ;
SET LOCAL statement_timeout = '60s';
SET LOCAL lock_timeout = '10s';
CREATE TEMP TABLE _demo_runtime(environment text, expected_database text, staging_confirmation text, future_confirmation text) ON COMMIT DROP;
INSERT INTO _demo_runtime VALUES (:'demo_env', :'demo_db', :'demo_staging', :'demo_future');
DO $guard$
DECLARE c record;
BEGIN
 SELECT * INTO c FROM _demo_runtime;
 IF c.expected_database <> current_database() OR lower(current_database()) LIKE '%prod%' THEN
  RAISE EXCEPTION 'Unexpected or production database';
 END IF;
 IF c.environment = 'local' THEN
  IF current_database() !~ '^(dong_demo|finance_manager_demo)_[a-z0-9_]+$' THEN
   RAISE EXCEPTION 'Local mode requires a dedicated demo database';
  END IF;
 ELSIF c.environment = 'staging' THEN
  IF lower(current_database()) NOT LIKE '%staging%' OR c.staging_confirmation <> 'I_UNDERSTAND_DEMO_DATA' THEN
   RAISE EXCEPTION 'Staging requires its named database and confirmation';
  END IF;
 ELSE RAISE EXCEPTION 'DEMO_ENV must be local or staging';
 END IF;
 IF (SELECT max(version::int) FROM fintrack.flyway_schema_history WHERE success AND version IS NOT NULL) <> 18
    OR (SELECT count(*) FROM fintrack.flyway_schema_history WHERE success AND version IS NOT NULL) <> 18 THEN
  RAISE EXCEPTION 'Expected Flyway V1-V18; inspect compatibility before seeding';
 END IF;
END $guard$;
\ir _dataset.sql
SELECT pg_advisory_xact_lock(hashtextextended('dong-demo:' || namespace,118)) FROM _demo_config;
DO $dates$
BEGIN
 IF (SELECT environment FROM _demo_runtime) = 'staging'
    AND EXISTS(SELECT 1 FROM _demo_transactions WHERE occurred_at > statement_timestamp())
    AND NOT ((SELECT future_confirmation FROM _demo_runtime)='DEMO_2026_12_29'
             AND (SELECT namespace='student-2026' AND as_of='2026-12-29'::date FROM _demo_config)) THEN
  RAISE EXCEPTION 'Future transactions require explicit DEMO_ALLOW_FUTURE=DEMO_2026_12_29 for the agreed student-2026 fixture';
 END IF;
END $dates$;
"""
PASSWORD = r"""
\getenv demo_password_hash DEMO_PASSWORD_HASH
\if :{?demo_password_hash}
\else
\echo 'Set DEMO_PASSWORD_HASH to a BCrypt cost-12 hash; never put a password in this file.'
\quit 1
\endif
CREATE TEMP TABLE _demo_password(hash text) ON COMMIT DROP;
INSERT INTO _demo_password VALUES (:'demo_password_hash');
DO $password$
BEGIN
 IF (SELECT hash FROM _demo_password) !~ '^\$2[aby]\$12\$[./A-Za-z0-9]{53}$' THEN
  RAISE EXCEPTION 'Expected a valid BCrypt cost-12 hash';
 END IF;
END $password$;
"""

def export(namespace=NAMESPACE, output=SQL_DIR, as_of=AS_OF):
    d = build(namespace, as_of)
    output = export_directory(output)
    artifacts = {}

    def write(name, text):
        artifacts[name] = text.strip() + "\n"
    configs = json.dumps({k: d[k] for k in ("namespace", "as_of")}, ensure_ascii=False)
    payload = "CREATE TEMP TABLE _demo_config ON COMMIT DROP AS SELECT * FROM jsonb_to_record($cfg$" + configs + "$cfg$::jsonb) AS x(namespace text, as_of date);\n"
    specs = []
    for table, rows in d["tables"].items():
        columns = ",".join(rows[0])
        data = json.dumps(rows, ensure_ascii=False, separators=(",", ":"))
        payload += f"CREATE TEMP TABLE _demo_{table} ON COMMIT DROP AS SELECT (jsonb_populate_record(NULL::fintrack.{table},value)).* FROM jsonb_array_elements($data$" + data + "$data$::jsonb);\n"
        specs.append((table, columns, "id" if table == "users" else "user_id"))
    write("_dataset.sql", "-- Generated by export_demo_sql.py; regenerate rather than edit.\n" + payload)
    checks = "CREATE FUNCTION pg_temp.demo_check() RETURNS void LANGUAGE plpgsql AS $check$\nBEGIN\n"
    subset_checks = checks
    for table, cols, owner in specs:
        subset_checks += f"""
 IF EXISTS(SELECT {cols} FROM _demo_{table}
           EXCEPT SELECT {cols} FROM fintrack.{table}) THEN
  RAISE EXCEPTION 'Expected demo {table} missing or modified; refusing overwrite';
 END IF;
"""
        checks += f"""
 IF EXISTS(
  (SELECT {cols} FROM fintrack.{table} WHERE {owner} IN(SELECT id FROM _demo_users)
   EXCEPT SELECT {cols} FROM _demo_{table})
  UNION ALL
  (SELECT {cols} FROM _demo_{table}
   EXCEPT SELECT {cols} FROM fintrack.{table} WHERE {owner} IN(SELECT id FROM _demo_users))
 ) THEN RAISE EXCEPTION 'Demo {table} differs from baseline; preserve interactive changes'; END IF;
"""
    invariants = r"""
 IF EXISTS(SELECT 1 FROM fintrack.users WHERE id IN(SELECT id FROM _demo_users)
           AND password_hash !~ '^\$2[aby]\$12\$[./A-Za-z0-9]{53}$') THEN
  RAISE EXCEPTION 'Invalid demo password hash';
 END IF;
 IF EXISTS(
  SELECT 1 FROM (
   SELECT w.opening_balance_minor + sum(e.delta_minor) OVER(
    PARTITION BY e.wallet_id ORDER BY t.occurred_at,t.id ROWS UNBOUNDED PRECEDING) AS balance
   FROM fintrack.transaction_entries e JOIN fintrack.transactions t ON t.id=e.transaction_id
   JOIN fintrack.wallets w ON w.id=e.wallet_id WHERE t.status='POSTED' AND e.user_id IN(SELECT id FROM _demo_users)
  ) balances WHERE balance<0
 ) THEN RAISE EXCEPTION 'Chronological wallet overdraft'; END IF;
 IF EXISTS(SELECT 1 FROM fintrack.transactions t JOIN fintrack.categories c ON c.id=t.category_id
           WHERE t.user_id IN(SELECT id FROM _demo_users) AND c.category_type<>t.transaction_type) THEN
  RAISE EXCEPTION 'Category and transaction type mismatch';
 END IF;
 IF EXISTS(SELECT 1 FROM fintrack.budgets b JOIN fintrack.categories c ON c.id=b.category_id
           WHERE b.user_id IN(SELECT id FROM _demo_users)
             AND (c.category_type<>'EXPENSE' OR b.period_end<>(b.period_start+interval '1 month')::date)) THEN
  RAISE EXCEPTION 'Invalid category budget';
 END IF;
 IF EXISTS(
  SELECT 1 FROM fintrack.monthly_budgets m
  WHERE m.user_id IN(SELECT id FROM _demo_users) AND greatest(
   (SELECT sum(b.limit_minor) FROM fintrack.budgets b WHERE b.monthly_budget_id=m.id)
   -coalesce((SELECT sum(t.amount_minor) FROM fintrack.transactions t
      WHERE t.user_id=m.user_id AND t.status='POSTED' AND t.transaction_type='EXPENSE'
       AND t.occurred_at>=m.month::timestamp AT TIME ZONE 'Asia/Ho_Chi_Minh'
       AND t.occurred_at<(m.month+interval '1 month')::timestamp AT TIME ZONE 'Asia/Ho_Chi_Minh'),0),0)
   >(SELECT sum(w.balance_minor) FROM fintrack.wallet_balances w
      WHERE w.user_id=m.user_id AND w.archived_at IS NULL AND w.include_in_assets AND w.wallet_type<>'SAVINGS')
 ) THEN RAISE EXCEPTION 'Budget remaining exceeds available balance'; END IF;
END $check$;
SELECT pg_temp.demo_check();
"""
    checks += invariants
    subset_checks += invariants
    write("_checks.sql", checks)
    write("_context.sql", CONTEXT)
    main_hash = (f"CASE WHEN id='{d['accounts']['main']['id']}'::uuid THEN '{MAIN_PASSWORD_HASH}' ELSE (SELECT hash FROM _demo_password) END"
                 if namespace == NAMESPACE else "(SELECT hash FROM _demo_password)")
    inserts = "\n".join(
        f"INSERT INTO fintrack.{table}({cols}{',password_hash' if table == 'users' else ''}) SELECT {cols}{',' + main_hash if table == 'users' else ''} FROM _demo_{table};"
        for table, cols, _ in specs)
    write(SEED_SQL, "\\ir _context.sql\n" + PASSWORD + r"""
DO $seed$
DECLARE existing_count int;
BEGIN
 IF EXISTS(SELECT 1 FROM fintrack.users u JOIN _demo_users d ON
     (u.username=d.username OR u.email=d.email) AND u.id<>d.id) THEN
  RAISE EXCEPTION 'Username/email belongs to another account';
 END IF;
 SELECT count(*) INTO existing_count FROM fintrack.users WHERE id IN(SELECT id FROM _demo_users);
 IF existing_count=0 THEN
""" + inserts + r"""
 ELSE
  IF existing_count<>(SELECT count(*) FROM _demo_users) THEN RAISE EXCEPTION 'Partial demo dataset; refusing to repair or adopt'; END IF;
 END IF;
END $seed$;
SET CONSTRAINTS ALL IMMEDIATE;
\ir _checks.sql
COMMIT;
\echo 'PASS: demo baseline matches; existing rows/passwords preserved.'
""")
    write(VERIFY_SQL, r"""
\ir _context.sql
\ir _checks.sql
ROLLBACK;
\echo 'PASS: expected dataset and ledger invariants.'
""")
    write(EXTEND_SQL, extension_sql(d, specs, subset_checks))
    write(LOGIN_SQL, login_sql(d))
    write(RESET_SQL, r"""
\ir _context.sql
\getenv demo_reset DEMO_CONFIRM_RESET
\if :{?demo_reset}
\else
\echo 'Set DEMO_CONFIRM_RESET=RESET_OWNED_LOCAL_DEMO.'
\quit 1
\endif
CREATE TEMP TABLE _demo_reset(value text) ON COMMIT DROP;
INSERT INTO _demo_reset VALUES (:'demo_reset');
DO $reset$
BEGIN
 IF (SELECT environment FROM _demo_runtime)<>'local'
    OR (SELECT value FROM _demo_reset)<>'RESET_OWNED_LOCAL_DEMO' THEN
  RAISE EXCEPTION 'Reset is local-only and requires confirmation';
 END IF;
 IF EXISTS(SELECT 1 FROM fintrack.users u JOIN _demo_users d ON u.id=d.id
           WHERE u.username<>d.username OR u.email<>d.email OR u.role<>'USER') THEN
  RAISE EXCEPTION 'User ownership or role mismatch';
 END IF;
 DELETE FROM fintrack.transactions WHERE user_id IN(SELECT id FROM _demo_users);
 DELETE FROM fintrack.budgets WHERE user_id IN(SELECT id FROM _demo_users);
 DELETE FROM fintrack.monthly_budgets WHERE user_id IN(SELECT id FROM _demo_users);
 DELETE FROM fintrack.wallets WHERE user_id IN(SELECT id FROM _demo_users);
 DELETE FROM fintrack.categories WHERE user_id IN(SELECT id FROM _demo_users);
 DELETE FROM fintrack.users WHERE id IN(SELECT id FROM _demo_users);
END $reset$;
SET CONSTRAINTS ALL IMMEDIATE;
COMMIT;
\echo 'PASS: removed only owned local demo USER accounts.'
""")
    admin_id = str(uuid.uuid5(uuid.uuid5(uuid.NAMESPACE_URL, "dong-demo:" + namespace), "user:admin"))
    admin_name = "demo_" + namespace.replace("-", "_") + "_admin"
    write(ADMIN_SQL, "\\ir _context.sql\n" + PASSWORD + f"""
DO $admin$
BEGIN
 IF (SELECT environment FROM _demo_runtime)<>'local' THEN RAISE EXCEPTION 'Admin bootstrap is local-only'; END IF;
 IF EXISTS(SELECT 1 FROM fintrack.users WHERE (username='{admin_name}' OR email='{admin_name}@example.com') AND id<>'{admin_id}'::uuid) THEN
  RAISE EXCEPTION 'Admin identity collision';
 END IF;
 IF EXISTS(SELECT 1 FROM fintrack.users WHERE id='{admin_id}' AND (username<>'{admin_name}' OR email<>'{admin_name}@example.com' OR role<>'ADMIN' OR NOT email_verified OR status<>'ACTIVE')) THEN
  RAISE EXCEPTION 'Admin identity/state mismatch';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM fintrack.users WHERE id='{admin_id}') THEN
  INSERT INTO fintrack.users(id,username,email,password_hash,role,status,email_verified,onboarding_completed)
  SELECT '{admin_id}','{admin_name}','{admin_name}@example.com',hash,'ADMIN','ACTIVE',true,true FROM _demo_password;
  INSERT INTO fintrack.user_preferences(user_id,display_name,categories_initialized)
  VALUES('{admin_id}','Quản trị demo local',true);
 END IF;
END $admin$;
COMMIT;
\\echo 'PASS: local demo administrator ready; existing password preserved.'
""")
    # Keep each entry point standalone: copy just seed_demo.sql to the VPS if desired.
    context = CONTEXT.replace("\\ir _dataset.sql", payload)
    for name in SQL_ENTRYPOINTS:
        body = artifacts[name]
        write(name, "-- Generated by scripts/demo/export_demo_sql.py; do not edit. PostgreSQL psql.\n"
              + body.replace("\\ir _context.sql", context).replace("\\ir _checks.sql", checks))
    for name in ("_dataset.sql", "_checks.sql", "_context.sql"):
        del artifacts[name]
    write("expected.json", json.dumps({k: v for k, v in d.items() if k != "tables"}, ensure_ascii=False, indent=2))
    write_artifacts(output, artifacts)
    return d


def login_sql(data):
    main = data["accounts"]["main"]
    return "\\ir _context.sql\n" + f"""
DO $login$
DECLARE current_user_row record;
BEGIN
 IF (SELECT namespace FROM _demo_config)<>'{NAMESPACE}' THEN
  RAISE EXCEPTION 'Login migration is only for the default student demo';
 END IF;
 SELECT * INTO current_user_row FROM fintrack.users WHERE id='{main['id']}'::uuid FOR UPDATE;
 IF NOT FOUND THEN RETURN; END IF;
 IF current_user_row.username NOT IN ('demo_student_2026_main','{MAIN_USERNAME}')
    OR current_user_row.email<>'{main['email']}' OR current_user_row.role<>'USER'
    OR current_user_row.status<>'ACTIVE' OR NOT current_user_row.email_verified THEN
  RAISE EXCEPTION 'Main demo identity/state mismatch; refusing account takeover';
 END IF;
 IF EXISTS(SELECT 1 FROM fintrack.users WHERE username='{MAIN_USERNAME}' AND id<>current_user_row.id) THEN
  RAISE EXCEPTION 'Requested demo username already belongs to another account';
 END IF;
 IF current_user_row.username<>'{MAIN_USERNAME}' OR current_user_row.password_hash<>'{MAIN_PASSWORD_HASH}' THEN
  UPDATE fintrack.users SET username='{MAIN_USERNAME}',password_hash='{MAIN_PASSWORD_HASH}' WHERE id=current_user_row.id;
  UPDATE fintrack.refresh_sessions SET revoked_at=coalesce(revoked_at,statement_timestamp()),
   revoke_reason=coalesce(revoke_reason,'PASSWORD_CHANGED'),successor_token_ciphertext=NULL
   WHERE user_id=current_user_row.id AND (revoked_at IS NULL OR successor_token_ciphertext IS NOT NULL);
 END IF;
END $login$;
COMMIT;
\\echo 'PASS: main demo login ready; financial data and other accounts preserved.'
"""


def extension_sql(data, specs, checks):
    """Append the agreed Dec10 -> Dec29 fixture; never repair existing rows."""
    previous = build(data["namespace"], date(2026, 12, 10))
    required = ""
    for table, cols, _ in specs:
        source = "_demo_" + table
        if table in ("transactions", "transaction_entries"):
            rows = json.dumps(previous["tables"][table], ensure_ascii=False, separators=(",", ":"))
            source = "_previous_" + table
            required += f"CREATE TEMP TABLE {source} ON COMMIT DROP AS SELECT (jsonb_populate_record(NULL::fintrack.{table},value)).* FROM jsonb_array_elements($previous${rows}$previous$::jsonb);\n"
        required += f"""
DO $previous$
BEGIN
 IF EXISTS(SELECT {cols} FROM {source} EXCEPT SELECT {cols} FROM fintrack.{table}) THEN
  RAISE EXCEPTION 'Previous demo {table} missing or modified; extension aborted';
 END IF;
END $previous$;
"""
    return "\\ir _context.sql\n" + r"""
-- Coordinate with app writers while validating and appending this small fixture.
LOCK TABLE fintrack.users,fintrack.user_preferences,fintrack.notification_settings,
 fintrack.categories,fintrack.wallets,fintrack.transactions,fintrack.transaction_entries,
 fintrack.monthly_budgets,fintrack.budgets IN SHARE ROW EXCLUSIVE MODE;
DO $cutoff$
BEGIN
 IF (SELECT as_of FROM _demo_config)<>'2026-12-29'::date THEN
  RAISE EXCEPTION 'Extension requires the full Dec29 export';
 END IF;
END $cutoff$;
""" + required + r"""
CREATE TEMP TABLE _demo_new_transactions ON COMMIT DROP AS
 SELECT d.* FROM _demo_transactions d WHERE NOT EXISTS(SELECT 1 FROM fintrack.transactions t WHERE t.id=d.id);
""" + "\n".join(
        f"INSERT INTO fintrack.{table}({cols}) SELECT {cols} FROM _demo_{table} WHERE "
        + ("id" if table == "transactions" else "transaction_id")
        + " IN(SELECT id FROM _demo_new_transactions);"
        for table, cols, _ in specs if table in ("transactions", "transaction_entries")) + r"""
-- Baseline fixture risk, without generating historical Inbox/push/email deliveries.
INSERT INTO fintrack.notification_finance_events(user_id,baseline_reset)
 SELECT DISTINCT user_id,true FROM _demo_new_transactions;
SET CONSTRAINTS ALL IMMEDIATE;
""" + checks + r"""
COMMIT;
\echo 'PASS: Dec29 fixture appended; existing rows/passwords preserved (extra app rows allowed).'
"""


if __name__ == "__main__":
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("--namespace", default=NAMESPACE)
    p.add_argument("--output", type=Path, default=SQL_DIR)
    p.add_argument("--as-of", type=date.fromisoformat, default=AS_OF)
    args = p.parse_args()
    data = export(args.namespace, args.output, args.as_of)
    print(json.dumps(data["expected"], ensure_ascii=True, indent=2))
