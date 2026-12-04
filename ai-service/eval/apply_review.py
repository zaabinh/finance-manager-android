"""Apply notebook review export to eval datasets: ok -> verified_by/verified_at; bad/ask/null -> unverify.

Usage: python -X utf8 apply_review.py export.json --by NAME [--write] [--dataset-dir DIR]
Labels are never changed here; bad/ask rows are only listed.
"""
import argparse
import json
import os
import subprocess
import sys
from datetime import datetime, timedelta, timezone
from pathlib import Path

HERE = Path(__file__).resolve().parent
TABLES = {t.replace("/", "_"): t + ".jsonl" for t in
          ("voice/dev", "voice/holdout", "chat/dev", "chat/holdout", "chat/security", "receipt/manifest")}
ICT = timezone(timedelta(hours=7))  # Asia/Ho_Chi_Minh has no DST


def vn_date(at):
    return datetime.fromisoformat(at.replace("Z", "+00:00")).astimezone(ICT).strftime("%Y-%m-%d")


def process(path, marks, by):
    """Return (new_text, counts, flagged, unverified, unknown) for one file."""
    raw = path.read_bytes().decode("utf-8")
    lines = raw.split("\n")
    seen, flagged, unver, changed = set(), [], [], False
    for i, line in enumerate(lines):
        if not line.strip():
            continue
        row = json.loads(line)
        m = marks.get(row["id"])
        if m is None:
            continue
        seen.add(row["id"])
        mark = m.get("mark")
        new = dict(row)
        if mark == "ok":
            if not m.get("at"):
                print("WARN %s: ok without 'at', skipped" % row["id"])
                continue
            new["verified_by"] = by
            new["verified_at"] = vn_date(m["at"])
        else:
            if mark in ("bad", "ask"):
                flagged.append((row["id"], mark, m.get("note") or ""))
            if row.get("verified_by") is not None:
                unver.append(row["id"])
                new["verified_by"] = None
                new.pop("verified_at", None)
        if new != row or list(new) != list(row):
            lines[i] = json.dumps(new, ensure_ascii=False) + line[len(line.rstrip(chr(13))):]  # keep CRLF
            changed = True
    unknown = sorted(set(marks) - seen)
    return ("\n".join(lines) if changed else None), flagged, unver, unknown


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("export")
    ap.add_argument("--by", required=True)
    ap.add_argument("--write", action="store_true")
    ap.add_argument("--dataset-dir", default=str(HERE))
    a = ap.parse_args()
    data = json.loads(Path(a.export).read_text(encoding="utf-8"))
    root = Path(a.dataset_dir)
    to_write = []
    for table, marks in data.items():
        if table not in TABLES:
            print("WARN unknown table %r, skipped" % table)
            continue
        path = root / TABLES[table]
        text, flagged, unver, unknown = process(path, marks, a.by)
        c = {k: sum(1 for m in marks.values() if m.get("mark") == k) for k in ("ok", "bad", "ask")}
        print("%s: ok=%d bad=%d ask=%d unmarked=%d unknown_ids=%d" % (
            table, c["ok"], c["bad"], c["ask"], len(marks) - sum(c.values()), len(unknown)))
        for u in unknown:
            print("  WARN unknown id %s" % u)
        for rid in unver:
            print("  UNVERIFIED (was verified): %s" % rid)
        for rid, mark, note in flagged:
            print("  %s %s: %s" % (mark.upper(), rid, note))
        if text is not None:
            to_write.append((path, text))
    print("%d file(s) %s" % (len(to_write), "to be written" if not a.write else "written"))
    if not a.write:
        print("dry run; pass --write to apply")
        return 0
    for path, text in to_write:
        tmp = path.with_name(path.name + ".tmp")
        tmp.write_bytes(text.encode("utf-8"))
        os.replace(tmp, path)
    r = subprocess.run([sys.executable, "-X", "utf8", str(HERE / "facts.py"), "--check"],
                       cwd=HERE, capture_output=True, text=True, encoding="utf-8")
    print("facts.py --check exit=%d\n%s%s" % (r.returncode, r.stdout, r.stderr))
    return 0


if __name__ == "__main__":
    sys.exit(main())
