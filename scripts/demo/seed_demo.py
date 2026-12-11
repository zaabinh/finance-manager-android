"""Export SQL, then execute it only against the isolated local Compose database."""
import argparse
import json
import bcrypt
from common import password, run_sql
from export_demo_sql import export, LOGIN_SQL
from dataset import NAMESPACE

if __name__ == "__main__":
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("--export-only", action="store_true")
    p.add_argument("--namespace", default=NAMESPACE)
    args = p.parse_args()
    data = export(args.namespace)
    if not args.export_only:
        encoded = bcrypt.hashpw(password().encode(), bcrypt.gensalt(rounds=12)).decode()
        if args.namespace == NAMESPACE:
            run_sql(LOGIN_SQL)
        run_sql("seed_demo.sql", encoded)
    print(json.dumps({"accounts": data["accounts"], "expected": data["expected"]}, ensure_ascii=True, indent=2))
