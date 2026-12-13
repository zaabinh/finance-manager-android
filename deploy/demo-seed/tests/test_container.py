"""Real PostgreSQL + Flyway integration checks; no ports or persistent test volumes.

Run: python -m unittest discover -s deploy/demo-seed/tests -v
Set DEMO_TEST_BACKEND_IMAGE to an existing backend image containing Flyway V1-V18.
"""
import json
import os
import subprocess
import time
import unittest
import uuid


IMAGE = os.environ.get("DEMO_SEED_IMAGE", "finance-manager-demo-seed:2026.12.12-env1")
BACKEND = os.environ.get("DEMO_TEST_BACKEND_IMAGE", "finance-manager-backend:local")
POSTGRES = "postgres:17-alpine@sha256:f9cf3e1f0066f0eb0c48707d864f0ac5941e9ff454a072077d97a4d278d07d73"


def docker(*args, input=None, check=True, binary=False):
    result = subprocess.run(["docker", *args], input=input, text=not binary,
                            encoding=None if binary else "utf-8", capture_output=True, timeout=180)
    if check and result.returncode:
        raise AssertionError(result.stderr)
    return result


class ContainerTest(unittest.TestCase):
    def test_account_bootstrap_and_password_preservation(self):
        def account(password='integration-admin-only', mode='local', action='admin'):
            return docker('run', '--rm', '--network', self.prefix, '--entrypoint', 'python3',
                          '-e', 'PGHOST=postgres', '-e', 'PGDATABASE=finance_manager_demo_container',
                          '-e', 'PGUSER=finance_demo', '-e', 'PGPASSWORD=integration-only-password',
                          '-e', 'ACCOUNT_EXPECTED_DATABASE=finance_manager_demo_container',
                          '-e', 'ACCOUNT_ENV=' + mode, '-e', 'ADMIN_USERNAME=it_admin',
                          '-e', 'ADMIN_EMAIL=it_admin@example.invalid', '-e', 'ADMIN_PASSWORD=' + password,
                          '-e', 'ACCOUNT_BACKUP_CONFIRMED=BACKUP_VERIFIED', IMAGE,
                          '/app/accounts.py', action, check=False)
        self.assertEqual(account().returncode, 0)
        before = self.sql("SELECT password_hash FROM fintrack.users WHERE username='it_admin'")
        self.assertEqual(account().returncode, 0)
        self.assertNotEqual(account('different-password').returncode, 0)
        self.assertNotEqual(account(mode='production', action='demo-credentials').returncode, 0)
        self.assertEqual(before, self.sql("SELECT password_hash FROM fintrack.users WHERE username='it_admin'"))
        self.assertEqual(self.sql("SELECT role FROM fintrack.users WHERE username='it_admin'"), 'ADMIN')

    @classmethod
    def setUpClass(cls):
        cls.prefix = "dong-seed-it-" + uuid.uuid4().hex[:8]
        cls.db = cls.prefix + "-db"
        cls.redis = cls.prefix + "-redis"
        cls.backend = cls.prefix + "-backend"
        cls.addClassCleanup(cls.cleanup)
        docker("network", "create", cls.prefix)
        docker("run", "-d", "--name", cls.db, "--network", cls.prefix, "--network-alias", "postgres",
               "--tmpfs", "/var/lib/postgresql/data", "-e", "POSTGRES_DB=finance_manager_demo_container",
               "-e", "POSTGRES_USER=finance_demo", "-e", "POSTGRES_PASSWORD=integration-only-password", POSTGRES)
        for _ in range(40):
            if docker("exec", cls.db, "pg_isready", "-U", "finance_demo", check=False).returncode == 0:
                break
            time.sleep(1)
        docker("run", "-d", "--name", cls.redis, "--network", cls.prefix, "--network-alias", "redis", "redis:7.4-alpine")
        docker("run", "-d", "--name", cls.backend, "--network", cls.prefix,
               "-e", "SPRING_PROFILES_ACTIVE=dev", "-e", "DB_HOST=postgres", "-e", "DB_PORT=5432",
               "-e", "DB_NAME=finance_manager_demo_container", "-e", "DB_USERNAME=finance_demo",
               "-e", "DB_PASSWORD=integration-only-password", "-e", "REDIS_HOST=redis",
               "-e", "AI_ENABLED=false", "-e", "NOTIFICATION_PRODUCERS_ENABLED=false", BACKEND)
        for _ in range(90):
            r = docker("exec", cls.db, "psql", "-U", "finance_demo", "-d", "finance_manager_demo_container",
                       "-Atc", "SELECT max(version::int) FROM fintrack.flyway_schema_history WHERE success AND version IS NOT NULL", check=False)
            if r.returncode == 0 and r.stdout.strip() == "18":
                break
            time.sleep(2)
        else:
            raise AssertionError("Real backend Flyway migrations did not reach V18")
        # Migration source is the real backend, not a fabricated history table.
        docker("stop", cls.backend)

    @classmethod
    def cleanup(cls):
        for name in [cls.backend, cls.redis, cls.db]:
            docker("rm", "-f", name, check=False)
        docker("network", "rm", cls.prefix, check=False)

    def sql(self, query):
        return docker("exec", self.db, "psql", "-X", "-v", "ON_ERROR_STOP=1", "-U", "finance_demo",
                      "-d", "finance_manager_demo_container", "-Atc", query).stdout.strip()

    def job(self, namespace, action="seed", overrides=None, check=True, binary=False):
        env = dict(PGHOST="postgres", PGDATABASE="finance_manager_demo_container", PGUSER="finance_demo",
                   PGPASSWORD="integration-only-password", DEMO_ENV="local",
                   DEMO_EXPECTED_DATABASE="finance_manager_demo_container", DEMO_AS_OF="2026-12-11",
                   DEMO_NAMESPACE=namespace, DEMO_PASSWORD="local-integration-only-password",
                   DEMO_BACKUP_CONFIRMED="BACKUP_VERIFIED")
        env.update(overrides or {})
        args = ["run", "--rm", "--network", self.prefix, "--read-only", "--tmpfs", "/tmp",
                "--cap-drop", "ALL", "--security-opt", "no-new-privileges"]
        for key, value in env.items():
            args += ["-e", key+"="+value]
        return docker(*args, IMAGE, action, check=check, binary=binary)

    def test_seed_finances_and_idempotency(self):
        first = json.loads(self.job("it-baseline").stdout)
        self.assertEqual(first["expected"]["main_transactions"], 119)
        self.assertEqual(first["expected"]["total_assets"], 11221000)
        self.assertEqual(self.sql("SELECT count(*) FROM fintrack.users WHERE username LIKE 'demo_it_baseline_%'"), "13")
        self.assertEqual(self.sql("SELECT sum(balance_minor) FROM fintrack.wallet_balances WHERE user_id=(SELECT id FROM fintrack.users WHERE username='demo_it_baseline_main')"), "11221000")
        before = self.sql("SELECT password_hash FROM fintrack.users WHERE username='demo_it_baseline_main'")
        second = json.loads(self.job("it-baseline", overrides={"DEMO_PASSWORD":"a-different-runtime-password"}).stdout)
        self.assertEqual(first["expected"], second["expected"])
        self.assertEqual(before, self.sql("SELECT password_hash FROM fintrack.users WHERE username='demo_it_baseline_main'"))
        self.assertEqual(json.loads(self.job("it-baseline", "verify").stdout)["status"], "PASS")
        self.assertEqual(self.sql("SELECT count(*) FROM fintrack.notification_settings WHERE notifications_enabled AND user_id IN (SELECT id FROM fintrack.users WHERE username LIKE 'demo_it_baseline_%')"), "0")

    def test_guards_before_writing(self):
        for overrides in [
            {"PGDATABASE":"finance_manager_production", "DEMO_EXPECTED_DATABASE":"finance_manager_production"},
            {"DEMO_ENV":"prod"}, {"DEMO_EXPECTED_DATABASE":"other_database"},
            {"DEMO_ENV":"staging"}, {"DEMO_AS_OF":"2099-01-01"},
            {"DEMO_BACKUP_CONFIRMED":""}, {"DEMO_PASSWORD":"short"},
            {"DEMO_NAMESPACE":"bad'; drop schema fintrack;--"},
        ]:
            with self.subTest(overrides=list(overrides)):
                self.assertNotEqual(self.job("it-guard", overrides=overrides, check=False).returncode, 0)
        self.assertEqual(self.sql("SELECT count(*) FROM fintrack.users WHERE username LIKE 'demo_it_guard_%'"), "0")

    def test_modified_baseline_is_preserved(self):
        self.job("it-modified")
        self.sql("UPDATE fintrack.user_preferences SET display_name='Reviewer edit' WHERE user_id=(SELECT id FROM fintrack.users WHERE username='demo_it_modified_main')")
        result = self.job("it-modified", check=False)
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("preserving interactive changes", result.stderr)
        self.assertEqual(self.sql("SELECT display_name FROM fintrack.user_preferences WHERE user_id=(SELECT id FROM fintrack.users WHERE username='demo_it_modified_main')"), "Reviewer edit")

    def test_collision_rolls_back(self):
        self.sql("INSERT INTO fintrack.users(username,email,password_hash) VALUES('demo_it_collision_main','unrelated@example.invalid','not-a-login-hash')")
        before = self.sql("SELECT count(*) FROM fintrack.users")
        self.assertNotEqual(self.job("it-collision", check=False).returncode, 0)
        self.assertEqual(self.sql("SELECT count(*) FROM fintrack.users"), before)

    def test_partial_baseline_not_repaired(self):
        self.job("it-partial")
        self.sql("DELETE FROM fintrack.user_preferences WHERE user_id=(SELECT id FROM fintrack.users WHERE username='demo_it_partial_main')")
        self.assertNotEqual(self.job("it-partial", check=False).returncode, 0)
        self.assertEqual(self.sql("SELECT count(*) FROM fintrack.user_preferences WHERE user_id=(SELECT id FROM fintrack.users WHERE username='demo_it_partial_main')"), "0")

    def test_insert_failure_is_atomic(self):
        self.sql("ALTER TABLE fintrack.wallets ADD CONSTRAINT test_seed_rollback CHECK(name<>'Tiền mặt') NOT VALID")
        try:
            self.assertNotEqual(self.job("it-rollback", check=False).returncode, 0)
            self.assertEqual(self.sql("SELECT count(*) FROM fintrack.users WHERE username LIKE 'demo_it_rollback_%'"), "0")
        finally:
            self.sql("ALTER TABLE fintrack.wallets DROP CONSTRAINT test_seed_rollback")

    def test_unknown_schema_refused(self):
        self.sql("UPDATE fintrack.flyway_schema_history SET version='19' WHERE version='18'")
        try:
            result = self.job("it-schema", check=False)
            self.assertNotEqual(result.returncode, 0)
            self.assertIn("V1-V18", result.stderr)
        finally:
            self.sql("UPDATE fintrack.flyway_schema_history SET version='18' WHERE version='19'")

    def test_backup_can_restore_into_another_local_database(self):
        archive = self.job("it-backup", "backup", binary=True).stdout
        self.assertTrue(archive.startswith(b"PGDMP"))
        docker("exec", self.db, "createdb", "-U", "finance_demo", "finance_manager_demo_restore")
        docker("exec", "-i", self.db, "pg_restore", "-U", "finance_demo", "-d", "finance_manager_demo_restore",
               "--exit-on-error", "--no-owner", "--no-acl", input=archive, binary=True)
        count = docker("exec", self.db, "psql", "-U", "finance_demo", "-d", "finance_manager_demo_restore",
                       "-Atc", "SELECT count(*) FROM fintrack.flyway_schema_history").stdout.strip()
        self.assertEqual(count, "19")

    def test_image_runs_without_root(self):
        result = docker("run", "--rm", "--network", "none", "--entrypoint", "id", IMAGE, "-u")
        self.assertEqual(result.stdout.strip(), "10001")
