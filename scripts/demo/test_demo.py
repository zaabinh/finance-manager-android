"""Offline checks for dates, actual ledger postings and exact demo money totals."""
import json
import hashlib
import os
import tempfile
import unittest
from http.client import RemoteDisconnected
from unittest.mock import patch, MagicMock
from collections import defaultdict
from datetime import date, datetime, timedelta
from pathlib import Path
from dataset import build, AS_OF, EXPENSES
from export_demo_sql import export
from bootstrap_demo import wait_ready
from export_demo_sql import MAIN_PASSWORD_HASH
import bcrypt


class DatasetTests(unittest.TestCase):
    def test_submission_extends_dec29_without_changing_existing_rows(self):
        baseline, submission = build(), build(as_of=date(2026, 12, 31))
        for table, rows in baseline["tables"].items():
            by_id = {row.get("id", row.get("user_id")): row for row in submission["tables"][table]}
            self.assertTrue(all(by_id[row.get("id", row.get("user_id"))] == row for row in rows))
        # Transactions are grouped by account, so compare by identity for appended main rows.
        old_ids = {t["id"] for t in baseline["tables"]["transactions"]}
        extra = [t for t in submission["tables"]["transactions"] if t["id"] not in old_ids]
        self.assertEqual({t["occurred_at"][:10] for t in extra}, {"2026-12-30", "2026-12-31"})
        self.assertEqual(sum(t["amount_minor"] for t in extra), 50_000)
        self.assertEqual(submission["expected"]["total_assets"], 9_700_000)
        self.assertEqual(submission["expected"]["available"], 5_300_000)
        self.assertEqual(submission["expected"]["main_transactions"], 167)
        with self.assertRaises(ValueError):
            build(as_of=date(2027, 1, 1))

    def test_bootstrap_waits_for_backend_socket_to_be_ready(self):
        response = MagicMock()
        response.__enter__.return_value.read.return_value = b'{"status":"UP"}'
        with patch("bootstrap_demo.urlopen", side_effect=[RemoteDisconnected(), response]), patch("bootstrap_demo.time.sleep"):
            wait_ready(timeout=5)
        with patch("bootstrap_demo.time.monotonic", side_effect=[0, 6]):
            with self.assertRaises(TimeoutError):
                wait_ready(timeout=5)

    def test_dataset_matches_pre_refactor_full_and_staging_snapshots(self):
        snapshots = {
            date(2026, 12, 10): "fe89c4678e0e8eb2238ae52ba4e3785a21521e54816f79210958477ddf3c1185",
            AS_OF: "4fcbb90915fa1ec3113de5c1afbc5915dd282c6e775436d5899b4925b5b5fd8a",
        }
        for cutoff, digest in snapshots.items():
            with self.subTest(cutoff=cutoff):
                data = build(as_of=cutoff)
                self.assertEqual(data["accounts"]["main"]["username"], "demouser123")
                # Only the public login changed; every prior financial/profile value is preserved.
                data["accounts"]["main"]["username"] = "demo_student_2026_main"
                next(u for u in data["tables"]["users"] if u["id"] == data["accounts"]["main"]["id"])["username"] = "demo_student_2026_main"
                payload = json.dumps(data, sort_keys=True, ensure_ascii=False, separators=(",", ":"))
                self.assertEqual(hashlib.sha256(payload.encode()).hexdigest(), digest)

    def test_public_main_credential_is_scoped_to_default_fixture(self):
        self.assertTrue(bcrypt.checkpw(b"Demo@123", MAIN_PASSWORD_HASH.encode()))
        self.assertNotEqual(build("integration-other")["accounts"]["main"]["username"], "demouser123")

    def test_export_rejects_parent_traversal(self):
        with tempfile.TemporaryDirectory() as folder:
            destination = Path(folder) / "safe" / ".." / "escaped"
            with self.assertRaises(ValueError):
                export(output=destination)
            self.assertFalse((Path(folder) / "escaped").exists())

    def test_export_cannot_overwrite_an_unrelated_hard_link(self):
        with tempfile.TemporaryDirectory() as folder:
            root = Path(folder)
            output = root / "output"
            output.mkdir()
            sentinel = root / "unrelated.sql"
            sentinel.write_text("keep this unrelated file", encoding="utf-8")
            os.link(sentinel, output / "seed_demo.sql")
            export(output=output)
            self.assertEqual(sentinel.read_text(encoding="utf-8"), "keep this unrelated file")

    def test_export_rejects_symlink_artifacts_and_directories(self):
        with tempfile.TemporaryDirectory() as folder:
            root = Path(folder)
            output = root / "output"
            output.mkdir()
            sentinel_file = root / "unrelated.sql"
            sentinel_file.write_text("keep unrelated data", encoding="utf-8")
            try:
                (output / "seed_demo.sql").symlink_to(sentinel_file)
            except OSError as error:
                self.skipTest(f"OS does not allow this user to create symbolic links: {error}")
            with self.assertRaises(ValueError):
                export(output=output)
            self.assertEqual(sentinel_file.read_text(encoding="utf-8"), "keep unrelated data")
            linked_directory = root / "linked"
            linked_directory.symlink_to(output, target_is_directory=True)
            with self.assertRaises(ValueError):
                export(output=linked_directory)

    def test_staging_cutoff_omits_future_postings_without_rescaling_history(self):
        full, partial = build(), build(as_of=date(2026, 12, 10))
        expected = [t for t in full["tables"]["transactions"] if t["occurred_at"][:10] <= "2026-12-10"]
        self.assertEqual(partial["tables"]["transactions"], expected)
        ids = {t["id"] for t in expected}
        self.assertTrue(all(e["transaction_id"] in ids for e in partial["tables"]["transaction_entries"]))
        self.assertEqual(partial["expected"]["months"]["2026-11"], full["expected"]["months"]["2026-11"])
        self.assertEqual(partial["expected"]["months"]["2026-12"]["INCOME"], 7_000_000)
        self.assertLess(partial["expected"]["main_transactions"], full["expected"]["main_transactions"])
        self.assertEqual(partial["as_of"], "2026-12-10")

    def test_two_months_every_day_and_all_requested_categories_and_income(self):
        d = build()
        main = d["accounts"]["main"]["id"]
        rows = [t for t in d["tables"]["transactions"] if t["user_id"] == main]
        expenses = [t for t in rows if t["transaction_type"] == "EXPENSE"]
        days = {datetime.fromisoformat(t["occurred_at"]).date() for t in expenses}
        expected = {date(2026, 11, 1) + timedelta(days=i) for i in range(59)}
        self.assertEqual(days, expected)
        self.assertEqual(max(days), AS_OF)
        categories = {c["name"]: c for c in d["tables"]["categories"] if c["user_id"] == main}
        self.assertEqual(set(categories), {*EXPENSES, "Lương", "Thưởng", "Thu nhập khác"})
        income_categories = {t["category_id"] for t in rows if t["transaction_type"] == "INCOME"}
        self.assertEqual(income_categories, {categories[n]["id"] for n in ("Lương", "Thưởng", "Thu nhập khác")})

    def test_postings_and_asset_conservation_with_savings_and_transfers(self):
        d = build()
        main = d["accounts"]["main"]["id"]
        entries = defaultdict(list)
        for e in d["tables"]["transaction_entries"]:
            entries[e["transaction_id"]].append(e)
        for t in d["tables"]["transactions"]:
            legs = entries[t["id"]]
            if t["transaction_type"] == "TRANSFER":
                self.assertEqual(len(legs), 2)
                self.assertNotEqual(legs[0]["wallet_id"], legs[1]["wallet_id"])
                self.assertEqual(sum(e["delta_minor"] for e in legs), 0)
            else:
                self.assertEqual(len(legs), 1)
                self.assertEqual(legs[0]["delta_minor"], t["amount_minor"] * (1 if t["transaction_type"] == "INCOME" else -1))
        expected = d["expected"]
        self.assertEqual(expected["total_assets"], 4_500_000 + 15_000_000 - 9_750_000)
        self.assertEqual(expected["available"], 5_350_000)
        self.assertEqual(expected["balances"], {"Tiền mặt": 2_687_000, "Ngân hàng": 2_663_000, "Tiết kiệm": 3_000_000, "Khẩn cấp": 1_400_000})
        self.assertEqual(sum(t["amount_minor"] for t in d["tables"]["transactions"] if t["user_id"] == main and t["transaction_type"] == "INCOME"), 15_000_000)

    def test_story_peak_and_budget_risk_states(self):
        d = build()
        main = d["accounts"]["main"]["id"]
        weeks, spent = defaultdict(int), defaultdict(int)
        for t in d["tables"]["transactions"]:
            if t["user_id"] == main and t["transaction_type"] == "EXPENSE":
                day = datetime.fromisoformat(t["occurred_at"])
                spent[day.month, t["category_id"]] += t["amount_minor"]
                if day.month == 11:
                    weeks[(day.day - 1) // 7 + 1] += t["amount_minor"]
        self.assertEqual(max(weeks, key=weeks.get), 2)
        self.assertGreaterEqual(weeks[2] * 100, 40 * 4_900_000)
        risks = {}
        for b in d["tables"]["budgets"]:
            month = int(b["period_start"][5:7])
            amount = spent[month, b["category_id"]]
            status = "EXCEEDED" if amount > b["limit_minor"] else "WARNING" if amount * 100 >= 90 * b["limit_minor"] else "SAFE"
            risks.setdefault(month, set()).add(status)
        self.assertEqual(risks[12], {"SAFE", "WARNING", "EXCEEDED"})

    def test_generation_is_stable_namespaced_and_has_no_ai_usage_data(self):
        first, repeated = build(), build()
        self.assertEqual(first, repeated)
        other = build("integration-example")
        self.assertNotEqual(first["accounts"]["main"]["id"], other["accounts"]["main"]["id"])
        self.assertEqual(len(first["accounts"]), 13)
        self.assertNotIn("ai_usage_events", first["tables"])
        self.assertFalse(next(u for u in first["tables"]["users"] if u["id"] == first["accounts"]["fresh"]["id"])["onboarding_completed"])
        with self.assertRaises(ValueError):
            build("unsafe'; DROP TABLE users;--")

    def test_export_is_standalone_with_public_main_and_runtime_auxiliary_credentials(self):
        with tempfile.TemporaryDirectory() as folder:
            export(output=folder)
            text = (Path(folder) / "seed_demo.sql").read_text(encoding="utf-8")
            self.assertNotIn("\\ir ", text)
            self.assertIn("BEGIN ISOLATION LEVEL REPEATABLE READ", text)
            self.assertIn("SET CONSTRAINTS ALL IMMEDIATE", text)
            self.assertIn("DEMO_PASSWORD_HASH", text)
            self.assertIn("staging_confirmation", text)
            self.assertIn("Future transactions require explicit", text)
            self.assertIn(MAIN_PASSWORD_HASH, text)
            before = {p.name: p.read_bytes() for p in Path(folder).iterdir()}
            export(output=folder)
            self.assertEqual(before, {p.name: p.read_bytes() for p in Path(folder).iterdir()})

    def test_extension_only_appends_and_validates_previous_cutoff(self):
        with tempfile.TemporaryDirectory() as folder:
            export(output=folder)
            text = (Path(folder) / "extend_demo.sql").read_text(encoding="utf-8")
            self.assertNotIn("\\ir ", text)
            self.assertNotIn("UPDATE fintrack.", text)
            self.assertNotIn("DELETE FROM fintrack.", text)
            self.assertNotIn("DEMO_PASSWORD_HASH", text)
            self.assertIn("Previous demo transactions missing or modified", text)
            self.assertIn("baseline_reset", text)
            full, old = build(), build(as_of=date(2026, 12, 10))
            self.assertEqual(len(full["tables"]["transactions"]) - len(old["tables"]["transactions"]), 49)
            self.assertEqual(len(full["tables"]["transaction_entries"]) - len(old["tables"]["transaction_entries"]), 50)


if __name__ == "__main__":
    unittest.main()
