"""Reset only synthetic USER accounts in the dedicated local database."""
import argparse
import os
from common import run_sql

if __name__ == "__main__":
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("--confirm", action="store_true")
    args = p.parse_args()
    if not args.confirm:
        p.error("Use --confirm; staging reset is never supported.")
    os.environ["DEMO_CONFIRM_RESET"] = "RESET_OWNED_LOCAL_DEMO"
    run_sql("reset_demo_local.sql")
