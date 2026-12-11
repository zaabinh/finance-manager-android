"""Build the isolated reviewer stack, create/migrate its DB, then seed Dec29 data."""
import getpass
import json
import os
import time
from http.client import HTTPException
from urllib.request import urlopen

import bcrypt
from common import compose, password, run_sql
from export_demo_sql import LOGIN_SQL


def wait_ready(timeout=300):
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        try:
            with urlopen("http://127.0.0.1:18092/actuator/health/readiness", timeout=5) as response:
                if json.load(response)["status"] == "UP":
                    return
        except (OSError, HTTPException):
            pass
        time.sleep(2)
    raise TimeoutError("Backend not ready; inspect Compose logs. No seed/reset was executed.")


def bootstrap():
    if not os.environ.get("DEMO_DB_PASSWORD"):
        os.environ["DEMO_DB_PASSWORD"] = getpass.getpass("Dedicated demo PostgreSQL password: ")
    if not os.environ["DEMO_DB_PASSWORD"]:
        raise ValueError("PostgreSQL password must not be empty")
    # The caller retains this password; only its BCrypt hash reaches PostgreSQL.
    encoded = bcrypt.hashpw(password().encode(), bcrypt.gensalt(rounds=12)).decode()
    compose("config", "--quiet")
    compose("up", "-d", "--build")
    wait_ready()
    # POSTGRES_DB creates the database on a new volume; Flyway owns the schema.
    # Use the committed SQL artifacts, so the reviewer gets the handed-over fixture.
    run_sql(LOGIN_SQL)
    run_sql("seed_demo.sql", encoded)
    run_sql("admin_local.sql", encoded)
    run_sql("verify_demo.sql")
    print("PASS: reviewer database + Dec29 dataset + local ADMIN ready.")
    print("API: http://127.0.0.1:18092 | Admin: http://127.0.0.1:18093")
    print("Main USER: demouser123 / Demo@123 | ADMIN: demo_student_2026_admin")
    print("Other new accounts use the entered password; existing auxiliary passwords are retained.")


if __name__ == "__main__":
    bootstrap()
