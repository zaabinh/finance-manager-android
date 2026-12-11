"""Local command helpers. No staging deployment or AI transaction automation."""
import getpass
import json
import os
import re
import subprocess
import sys
import time
from pathlib import Path
from urllib.request import Request, build_opener, HTTPRedirectHandler
from urllib.error import HTTPError
from dataset import build

ROOT = Path(__file__).resolve().parents[2]
HERE = Path(__file__).resolve().parent
PROJECT = "dong-demo-student"
DATABASE = "dong_demo_student_2026"


def compose(*args, **kwargs):
    command = ["docker", "compose", "--env-file", str(HERE / ".env.example"), "-p", PROJECT,
               "-f", str(HERE / "compose.yaml"), *args]
    return subprocess.run(command, cwd=ROOT, check=True, **kwargs)


def password():
    value = os.environ.get("DEMO_PASSWORD") or getpass.getpass("Auxiliary demo accounts password (default main uses Demo@123): ")
    if not (8 <= len(value) <= 64 and len(value.encode()) <= 72 and re.search("[a-z]", value)
            and re.search("[A-Z]", value) and re.search(r"\d", value, re.ASCII)
            and any(not c.isalnum() and not c.isspace() for c in value) and all(c.isprintable() for c in value)):
        raise ValueError("Password must have 8-64 characters, <=72 UTF-8 bytes, upper/lowercase, digit and symbol.")
    return value


def run_sql(name, encoded=None, sql_dir=None, capture=False):
    env = dict(os.environ, DEMO_ENV="local", DEMO_EXPECTED_DATABASE=DATABASE)
    if encoded:
        env["DEMO_PASSWORD_HASH"] = encoded
    keys = ["DEMO_ENV", "DEMO_EXPECTED_DATABASE", "DEMO_PASSWORD_HASH", "DEMO_CONFIRM_RESET"]
    forwarded = [part for key in keys if key in env for part in ("-e", key)]
    for attempt in range(3):
        try:
            result = compose("exec", "-T", *forwarded, "postgres", "psql", "-X", "-U", "dong_demo",
                             "-d", DATABASE, "-v", "ON_ERROR_STOP=1", "-v", "VERBOSITY=verbose", "-f", "-",
                             input=((sql_dir or HERE / "sql") / name).read_text(encoding="utf-8"),
                             text=True, encoding="utf-8", env=env, capture_output=True)
        except subprocess.CalledProcessError as error:
            # The producer may update notification state while a local reset deletes it.
            # Retry the entire rolled-back transaction only for PostgreSQL serialization failure.
            if "ERROR:  40001:" not in (error.stderr or "") or attempt == 2:
                raise
            time.sleep(0.2 * (attempt + 1))
        else:
            if not capture:
                print(result.stdout, end="")
                print(result.stderr, end="", file=sys.stderr)
            return result


def sql(query, params=()):
    import psycopg
    # Fixed dedicated loopback database; no credentials accepted through CLI flags.
    with psycopg.connect(host="127.0.0.1", port=15449, dbname=DATABASE, user="dong_demo",
                          password=os.environ["DEMO_DB_PASSWORD"], connect_timeout=10) as conn:
        result = conn.execute(query, params)
        return result.fetchall() if result.description else []


class NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None


class Api:
    def __init__(self, base="http://127.0.0.1:18092"):
        self.base, self.token, self.refresh = base, None, None
        self.opener = build_opener(NoRedirect())

    def request(self, method, path, body=None, headers=None):
        supplied = {"Content-Type": "application/json", **(headers or {})}
        if self.token:
            supplied["Authorization"] = "Bearer " + self.token
        request = Request(self.base + path, None if body is None else json.dumps(body).encode(),
                          headers=supplied, method=method)
        with self.opener.open(request, timeout=30) as response:
            content = response.read()
            result = json.loads(content) if content else None
            return result["data"] if isinstance(result, dict) and result.get("success") is True and "data" in result else result

    def login(self, username, secret):
        result = self.request("POST", "/api/v1/auth/login", {"usernameOrEmail": username, "password": secret, "rememberMe": True})
        self.token, self.refresh = result["token"]["accessToken"], result["token"]["refreshToken"]
        return result

    def close(self):
        if self.refresh:
            self.request("POST", "/api/v1/auth/logout", {"refreshToken": self.refresh})
        self.token = self.refresh = None
