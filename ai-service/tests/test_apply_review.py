import json
import shutil
import subprocess
import sys
from pathlib import Path

EVAL = Path(__file__).resolve().parents[1] / "eval"
FILES = ["voice/dev", "voice/holdout", "chat/dev", "chat/holdout", "chat/security", "receipt/manifest"]


def make_dataset(tmp_path):
    for f in FILES:
        (tmp_path / f).parent.mkdir(exist_ok=True)
        shutil.copy(EVAL / (f + ".jsonl"), tmp_path / (f + ".jsonl"))
    rows = [json.loads(l) for l in (tmp_path / "voice/dev.jsonl").read_text(encoding="utf-8").splitlines()]
    return rows


def run(tmp_path, export, *extra):
    p = tmp_path / "export.json"
    p.write_text(json.dumps(export), encoding="utf-8")
    return subprocess.run([sys.executable, "-X", "utf8", str(EVAL / "apply_review.py"), str(p), "--by", "Tester",
                           "--dataset-dir", str(tmp_path), *extra], capture_output=True, text=True, encoding="utf-8")


def snap(tmp_path):
    return {f: (tmp_path / (f + ".jsonl")).read_bytes() for f in FILES}


def test_dry_run_changes_nothing(tmp_path):
    rows = make_dataset(tmp_path)
    before = snap(tmp_path)
    r = run(tmp_path, {"voice_dev": {rows[0]["id"]: {"mark": "ok", "note": "", "at": "2026-12-04T09:28:37.555Z"}}})
    assert r.returncode == 0 and snap(tmp_path) == before and "dry run" in r.stdout


def test_write_ok_bad_unknown(tmp_path):
    rows = make_dataset(tmp_path)
    a, b, c = rows[0]["id"], rows[1]["id"], rows[2]["id"]
    # 17:30Z on Dec 4 is already Dec 5 in +07
    ok = {"mark": "ok", "note": "", "at": "2026-12-04T17:30:00Z"}
    r = run(tmp_path, {"voice_dev": {a: ok, c: ok}, "nope": {}}, "--write")
    assert "WARN unknown table" in r.stdout
    out = [json.loads(l) for l in (tmp_path / "voice/dev.jsonl").read_text(encoding="utf-8").splitlines()]
    assert out[0]["verified_by"] == "Tester" and out[0]["verified_at"] == "2026-12-05"
    assert list(out[0])[-2:] == ["verified_by", "verified_at"]
    # now mark a bad, c ask, unknown id
    r = run(tmp_path, {"voice_dev": {a: {"mark": "bad", "note": "fix me", "at": None}, "zzz": ok}}, "--write")
    assert "fix me" in r.stdout and "UNVERIFIED" in r.stdout and "unknown id zzz" in r.stdout
    lines = (tmp_path / "voice/dev.jsonl").read_bytes().split(b"\n")
    out = [json.loads(l) for l in lines if l]
    assert out[0]["verified_by"] is None and "verified_at" not in out[0]
    assert out[2]["verified_by"] == "Tester"  # untouched by second run
    orig = (EVAL / "voice/dev.jsonl").read_bytes().split(b"\n")
    assert lines[1] == orig[1] and lines[3:] == orig[3:] and lines[0] == orig[0]
    for f in FILES[1:]:
        assert (tmp_path / (f + ".jsonl")).read_bytes() == (EVAL / (f + ".jsonl")).read_bytes()
