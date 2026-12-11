"""Verify the SQL baseline in the isolated local DB; no login/session writes."""
from common import run_sql

if __name__ == "__main__":
    run_sql("verify_demo.sql")
