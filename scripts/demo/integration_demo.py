"""Real local SQL + API verification. Does not create any scripted AI transactions."""
import json
import os
import secrets
import subprocess
import tempfile
import time
import uuid
from datetime import date, datetime, timezone
from pathlib import Path
from urllib.error import HTTPError
from urllib.request import urlopen
import bcrypt
from common import Api, DATABASE, HERE, compose, run_sql, sql
from dataset import build
from export_demo_sql import export, EXTEND_SQL

SEED_SQL = "seed_demo.sql"
NOTIFICATIONS_PATH = "/api/v1/notifications"


def recover_local_database_password():
    """Reuse only this test stack's postgres credential, privately, to support reruns."""
    os.environ.setdefault("DEMO_DB_PASSWORD", secrets.token_urlsafe(24))
    existing = compose("ps", "-q", "postgres", capture_output=True, text=True).stdout.strip()
    if existing:
        config = json.loads(subprocess.check_output(["docker", "inspect", existing], text=True))[0]
        for value in config["Config"]["Env"]:
            if value.startswith("POSTGRES_PASSWORD="):
                os.environ["DEMO_DB_PASSWORD"] = value.partition("=")[2]


def must_fail(script, folder, encoded=None):
    try:
        run_sql(script, encoded, folder, capture=True)
    except subprocess.CalledProcessError:
        return
    raise AssertionError("Unsafe or mutated dataset unexpectedly accepted")


def wait_for(check):
    deadline = time.monotonic() + 30
    while not check():
        if time.monotonic() > deadline:
            raise AssertionError("Notification producer did not reach the expected state")
        time.sleep(0.25)


def seed_partial_then_extend(namespace, folder, encoded):
    partial_folder = folder / "dec10"
    previous = export(namespace, partial_folder, date(2026, 12, 10))
    run_sql(SEED_SQL, encoded, partial_folder, capture=True)
    row = previous["tables"]["transactions"][0]
    sql("UPDATE fintrack.transactions SET note='interactive extension check' WHERE id=%s", (row["id"],))
    must_fail(EXTEND_SQL, folder)
    assert sql("SELECT count(*) FROM fintrack.transactions WHERE user_id IN(SELECT id FROM fintrack.users WHERE username LIKE %s)",
               ("demo_" + namespace.replace("-", "_") + "_%",))[0][0] == 160
    sql("UPDATE fintrack.transactions SET note=%s WHERE id=%s", (row["note"], row["id"]))
    original = sql("SELECT password_hash FROM fintrack.users WHERE id=%s", (row["user_id"],))[0][0]
    for _ in range(2):
        run_sql(EXTEND_SQL, sql_dir=folder, capture=True)
    assert sql("SELECT password_hash FROM fintrack.users WHERE id=%s", (row["user_id"],))[0][0] == original
    run_sql("verify_demo.sql", sql_dir=folder, capture=True)


def run():
    recover_local_database_password()
    deadline = time.monotonic() + 180
    while True:
        try:
            if json.load(urlopen("http://127.0.0.1:18092/actuator/health/readiness", timeout=5))["status"] == "UP":
                break
        except Exception:
            pass
        if time.monotonic() > deadline:
            raise AssertionError("Demo backend not ready; start the isolated Compose stack first")
        time.sleep(2)
    namespace = "integration-" + uuid.uuid4().hex[:10]
    secret = "Demo!" + secrets.token_hex(16)
    encoded = bcrypt.hashpw(secret.encode(), bcrypt.gensalt(rounds=12)).decode()
    sentinel_user_id = str(uuid.uuid4())
    sentinel_name = "outside_" + uuid.uuid4().hex[:16]
    sql("INSERT INTO fintrack.users(id,username,email,password_hash,email_verified) VALUES(%s,%s,%s,%s,true)",
        (sentinel_user_id, sentinel_name, sentinel_name + "@example.com", encoded))
    checks = []
    with tempfile.TemporaryDirectory() as tmp:
        folder = Path(tmp)
        data = export(namespace, folder)
        main = data["accounts"]["main"]["id"]
        admin_id = str(uuid.uuid5(uuid.uuid5(uuid.NAMESPACE_URL, "dong-demo:" + namespace), "user:admin"))
        try:
            seed_partial_then_extend(namespace, folder, encoded)
            checks += ["Dec10 to Dec29 append/idempotency, modified baseline refusal and password preservation"]
            run_sql(SEED_SQL, encoded, folder, capture=True)
            original = sql("SELECT id,password_hash FROM fintrack.users WHERE id=%s", (main,))[0]
            different = bcrypt.hashpw(secret.encode(), bcrypt.gensalt(rounds=12)).decode()
            run_sql(SEED_SQL, different, folder, capture=True)
            assert sql("SELECT id,password_hash FROM fintrack.users WHERE id=%s", (main,))[0] == original
            run_sql("verify_demo.sql", sql_dir=folder, capture=True)
            checks += ["standalone SQL apply", "idempotent rerun preserves password", "exact ledger / chronological balances"]
            user = Api()
            try:
                user.login(data["accounts"]["main"]["username"], secret)
                dashboard = user.request("GET", "/api/v1/dashboard?month=2026-12")
                assert dashboard["assets"]["totalMinor"] == data["expected"]["total_assets"]
                assert dashboard["assets"]["availableMinor"] == data["expected"]["available"]
                assert dashboard["monthlyFlow"]["incomeMinor"] == 7_500_000
                assert dashboard["monthlyFlow"]["expenseMinor"] == 4_850_000
                budgets = user.request("GET", "/api/v1/budgets?month=2026-12")
                assert {b["status"] for b in budgets} == {"SAFE", "WARNING", "EXCEEDED"}
                for month in ("2026-11", "2026-12"):
                    report = user.request("GET", "/api/v1/analytics?month=" + month)
                    actual = sql("""SELECT coalesce(sum(amount_minor) FILTER(WHERE transaction_type='INCOME'),0),
                        coalesce(sum(amount_minor) FILTER(WHERE transaction_type='EXPENSE'),0)
                        FROM fintrack.transactions WHERE user_id=%s AND status='POSTED'
                        AND occurred_at>=%s::timestamp AT TIME ZONE 'Asia/Ho_Chi_Minh'
                        AND occurred_at<(%s::date+interval '1 month')::timestamp AT TIME ZONE 'Asia/Ho_Chi_Minh'
                        AND occurred_at<%s::timestamptz""", (main, month+"-01", month+"-01", report["snapshotAt"]))[0]
                    assert report["monthlyFlow"]["incomeMinor"] == actual[0]
                    assert report["monthlyFlow"]["expenseMinor"] == actual[1]
                checks += ["authenticated dashboard balances", "three budget risk states", "reports match real snapshot cutoff (including future local preview)"]
            finally:
                user.close()
            run_sql("admin_local.sql", encoded, folder, capture=True)
            admin = Api()
            try:
                admin.login("demo_" + namespace.replace("-", "_") + "_admin", secret)
                dashboard = admin.request("GET", "/api/v1/admin/dashboard")
                actual_users = sql("SELECT count(*) FROM fintrack.users WHERE role='USER'")[0][0]
                assert dashboard["statistics"]["totalUsers"] == actual_users
                checks += ["real Admin authentication and user aggregates"]
            finally:
                admin.close()
            row = data["tables"]["transactions"][0]
            sql("UPDATE fintrack.transactions SET note='interactive change' WHERE id=%s", (row["id"],))
            must_fail(SEED_SQL, folder, encoded)
            assert sql("SELECT note FROM fintrack.transactions WHERE id=%s", (row["id"],))[0][0] == "interactive change"
            sql("UPDATE fintrack.transactions SET note=%s WHERE id=%s", (row["note"], row["id"]))
            checks += ["interactive changes refused and preserved"]
            wait_for(lambda: sql("SELECT count(*) FROM fintrack.notification_finance_events WHERE user_id=%s AND processed_at IS NULL", (main,))[0][0] == 0)
            live = Api()
            try:
                live.login(data["accounts"]["main"]["username"], secret)
                assert live.request("GET", NOTIFICATIONS_PATH)["items"] == []
                checks += ["seed baselines without historical notification spam"]
                current_month = sql("SELECT to_char(current_timestamp AT TIME ZONE 'Asia/Ho_Chi_Minh','YYYY-MM')")[0][0]
                if current_month == "2026-12":
                    category = next(c["id"] for c in data["tables"]["categories"] if c["user_id"] == main and c["name"] == "Đi lại")
                    wallet = next(w["id"] for w in data["tables"]["wallets"] if w["user_id"] == main and w["wallet_type"] == "BANK")
                    for amount, kind in ((10_000, "BUDGET_WARNING"), (50_000, "BUDGET_EXCEEDED")):
                        live.request("POST", "/api/v1/transactions", {
                            "transactionType": "EXPENSE", "amountMinor": amount, "categoryId": category,
                            "walletId": wallet, "occurredAt": datetime.now(timezone.utc).isoformat(),
                            "note": "Integration budget threshold", "clientRequestId": str(uuid.uuid4())})
                        wait_for(lambda kind=kind: any(n["type"] == kind for n in live.request("GET", NOTIFICATIONS_PATH)["items"]))
                    items = live.request("GET", NOTIFICATIONS_PATH)["items"]
                    assert sorted(n["type"] for n in items) == ["BUDGET_EXCEEDED", "BUDGET_WARNING"]
                    assert all(n["target"]["screen"] == "BUDGET_DETAIL" for n in items)
                    count = sql("SELECT count(*) FROM fintrack.transactions WHERE user_id=%s", (main,))[0][0]
                    run_sql(EXTEND_SQL, sql_dir=folder, capture=True)
                    assert sql("SELECT count(*) FROM fintrack.transactions WHERE user_id=%s", (main,))[0][0] == count
                    assert live.request("GET", NOTIFICATIONS_PATH)["items"] == items
                    checks += ["extension rerun preserves extra app transactions and real Inbox alerts"]
                    checks += ["live expense crossing creates one warning then one exceeded in Inbox"]
                else:
                    checks += ["live December notification crossing skipped outside December 2026"]
            finally:
                live.close()
            os.environ["DEMO_CONFIRM_RESET"] = "RESET_OWNED_LOCAL_DEMO"
            run_sql("reset_demo_local.sql", sql_dir=folder, capture=True)
            assert sql("SELECT count(*) FROM fintrack.users WHERE id=%s", (main,))[0][0] == 0
            assert sql("SELECT username FROM fintrack.users WHERE id=%s", (sentinel_user_id,))[0][0] == sentinel_name
            run_sql(SEED_SQL, encoded, folder, capture=True)
            run_sql("verify_demo.sql", sql_dir=folder, capture=True)
            checks += ["owned local reset/reseed", "unrelated sentinel preserved"]
        finally:
            os.environ["DEMO_CONFIRM_RESET"] = "RESET_OWNED_LOCAL_DEMO"
            run_sql("reset_demo_local.sql", sql_dir=folder, capture=True)
            sql("DELETE FROM fintrack.users WHERE id=%s AND role='ADMIN'", (admin_id,))
            sql("DELETE FROM fintrack.users WHERE id=%s AND username=%s", (sentinel_user_id, sentinel_name))
    print(json.dumps({"result": "PASS", "checks": checks,
                      "not_verified": ["real phone UI/FCM", "real OTP email", "AI provider interpretation", "staging execution"]}, indent=2))


if __name__ == "__main__":
    try:
        run()
    except subprocess.CalledProcessError as error:
        message = next((line for line in (error.stderr or "").splitlines() if "ERROR:" in line), "Local SQL/Compose verification failed")
        raise SystemExit(message[:500]) from None
