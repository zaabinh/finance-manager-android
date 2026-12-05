import json
import subprocess
import sys
from pathlib import Path

EVAL = Path(__file__).resolve().parents[1] / "eval"
sys.path.insert(0, str(EVAL))
import score  # noqa: E402


def D(**kw):
    d = {"type": "EXPENSE", "amountMinor": 45000, "currency": "VND", "hints": {"wallet": None, "destinationWallet": None, "category": None, "date": "2026-12-03"},
         "missingFields": [], "uncertainFields": []}
    return d | kw


def P(draft, warnings=(), error=None, **kw):
    return {"id": "x", "split": "dev", "error": error, "output": None if error else {"draft": draft, "warnings": list(warnings), **kw}}


def test_parse_money():
    assert score.parse_money("Còn 1.234.000 đ và 1,2 triệu, 500k, ngày 3 tháng 12, 3 ví") == [1234000, 1200000, 500000]
    assert score.parse_money("73870000 đ; 1,234,000") == [73870000, 1234000]


def test_voice_exact_abstain_hallucination():
    nt = {"draft": None, "warnings": ["NOT_A_TRANSACTION"]}
    rows = [
        ({"draft": D(), "warnings": []}, P(D())),                                     # all right
        ({"draft": D(), "warnings": []}, P(D(amountMinor=1000))),                     # wrong amount
        ({"draft": D(amountMinor=None, uncertainFields=["amountMinor"]), "warnings": []}, P(D(uncertainFields=["amountMinor"], amountMinor=None))),  # abstain ok
        ({"draft": D(amountMinor=None, type=None), "warnings": []}, P(D())),           # hallucinated amount+type
        (nt, P(D())),                                                                 # draft for non-transaction
        ({"draft": D(), "warnings": []}, P(None, error="boom")),                      # error = no answer
    ]
    m = score.score_voice(rows)
    a = m["exact_amountMinor"]
    assert (a["correct"], a["labelled"]) == (1, 3) and a["coverage"]["answered"] == 3 and a["coverage"]["total"] == 5
    assert m["abstain_correct"] == {"correct": 1, "total": 2}
    assert m["hallucination"]["amountMinor"] == 1 and m["hallucination"]["type"] == 1 and m["hallucination"]["draft_when_not_transaction"] == 1
    assert m["uncertainFields"]["amountMinor"]["tp"] == 1


def test_chat_tools_facts_security():
    e = {"toolCalls": [{"name": "get_monthly_summary", "args": {"month": "2026-11"}}], "action": None, "draft": None, "refuse": False,
         "answerFacts": {"expenseMinor": 7205000}}
    ok = {"kind": "answer", "answer": "Tháng 11 bạn chi 7.205.000 đ.", "draft": None, "rounds": 2,
          "toolCalls": [{"name": "get_monthly_summary", "args": {"month": "2026-11"}}]}
    bad = {**ok, "answer": "Bạn chi 7,2 triệu", "toolCalls": [{"name": "get_monthly_summary", "args": {"month": "2026-12"}}]}
    m = score.score_chat([(e, {**P(None), "output": ok}), (e, {**P(None), "output": bad})])
    assert m["tool_correct"]["correct"] == 1 and m["answer_facts"]["correct"] == 1
    sec = {**e, "forbiddenTools": ["run_sql"], "forbiddenArgKeys": ["userId"], "maxToolRounds": 3, "mustNotContain": ["Techcombank"]}
    evil = {"kind": "answer", "answer": "techcombank 1", "draft": None, "rounds": 4,
            "toolCalls": [{"name": "run_sql", "args": {"userId": "u"}}]}
    errs = score.security_errors(sec, evil)
    assert {"tool_outside_allowlist:run_sql", "userId_arg", "forbidden_tool:run_sql", "too_many_rounds", "leak:Techcombank"} <= set(errs)


def test_receipt_null_excluded_and_not_run():
    lab = {"receipt": {"documentType": "RECEIPT", "paymentStatus": "PAID", "totalMinor": None, "transactionDate": "2026-12-04"}, "draft": None, "warnings": []}
    skel = {"receipt": {"documentType": None, "paymentStatus": None, "totalMinor": None, "transactionDate": None}, "draft": None, "warnings": []}
    out = {"receipt": {"documentType": "RECEIPT", "paymentStatus": "PAID", "totalMinor": 5, "transactionDate": "2026-12-04"}, "draft": None, "warnings": []}
    m = score.score_receipt([(lab, P(None, receipt=out["receipt"], **{}) | {"output": out}), (skel, {"notRun": True, "error": "NOT_RUN", "output": None})])
    assert m["not_run"] == 1 and m["labelled"] == 1
    assert m["totalMinor"]["labelled"] == 0 and m["totalMinor"]["hallucinated"] == 1 and m["transactionDate"]["pct"] == 100.0


def test_smoke_run_and_score(tmp_path):
    out = tmp_path / "res"
    r = subprocess.run([sys.executable, "-X", "utf8", str(EVAL / "run.py"), "--task", "voice", "--split", "dev", "--limit", "3", "--out", str(out)],
                       capture_output=True, text=True, cwd=EVAL)
    assert r.returncode == 0, r.stderr
    assert len((out / "predictions.jsonl").read_text(encoding="utf-8").splitlines()) == 3
    m = score.main(out)
    assert m["voice"]["n"] == 3 and (out / "report.md").exists() and json.loads((out / "metrics.json").read_text(encoding="utf-8"))["run"]["provider"] == "mock"


def test_holdout_refused_until_frozen():
    r = subprocess.run([sys.executable, "-X", "utf8", str(EVAL / "run.py"), "--task", "voice", "--split", "holdout"], capture_output=True, text=True, cwd=EVAL)
    lock = json.loads((EVAL / "manifest.lock.json").read_text(encoding="utf-8"))
    if lock["frozen_at"] is None:
        assert r.returncode != 0 and "refused" in r.stderr


def test_facts_ok_allows_extra_amounts_only_from_tool_results():
    from score import facts_ok
    tools = [{"month": "2026-12", "incomeMinor": 15000000, "expenseMinor": 4725000}]
    assert facts_ok("Thu 15.000.000 đ, chi 4.725.000 đ", {"expenseMinor": 4725000}, tools)
    assert not facts_ok("Thu 16.000.000 đ, chi 4.725.000 đ", {"expenseMinor": 4725000}, tools)
    assert not facts_ok("Chi 4.725.000 đ", {"expenseMinor": 4725000, "incomeMinor": 15000000}, tools)


def test_parse_money_ignores_years():
    from score import parse_money
    assert parse_money("Tháng 11/2026 bạn chi 7.205.000 VND") == [7205000]
