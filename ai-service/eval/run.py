"""Eval runner: python run.py --task voice|receipt|chat|all --split dev|holdout [--provider mock|openai_compat] [--limit N] [--exp X] [--out DIR]

Calls the service in-process (FastAPI TestClient over app.main.create_app). Results: results/<UTC>-<exp>/{predictions.jsonl,run.json}.
Never prints transcripts/messages/keys, only ids. Spec: docs/ai/DATASET_STRATEGY.md.
"""
import argparse, json, os, subprocess, sys, time
from datetime import datetime, timezone
from pathlib import Path

HERE = Path(__file__).resolve().parent
ROOT = HERE.parent  # ai-service
sys.path[:0] = [str(ROOT), str(HERE)]
import facts  # noqa: E402

MAX_TURNS, MAX_TOOLS = 3, 5  # AI_CONTRACT §6.1/§6.2: chat/turn calls and tool calls per user turn
TOKEN = os.environ.get("AI_INTERNAL_TOKEN") or "e" * 32
CTYPES = {".jpg": "image/jpeg", ".jpeg": "image/jpeg", ".png": "image/png", ".webp": "image/webp"}


def frozen():
    return json.loads((HERE / "manifest.lock.json").read_text(encoding="utf-8")).get("frozen_at") is not None


def make_client(provider):
    from fastapi.testclient import TestClient
    from app.config import Settings
    from app.main import create_app
    s = Settings(_env_file=ROOT / ".env", ai_internal_token=TOKEN, llm_provider=provider)  # key stays inside Settings
    return TestClient(create_app(s)), s.model_id


def tool_result(L, user, call):
    """Stand-in for Core executing a tool for `user` (userId is attached here, never by the model)."""
    n, a = call["name"], call["args"]
    # Result shapes mirror Core's ChatToolExecutor so the model sees what production sends.
    try:
        if n == "get_balance":
            b = facts.balances(L, user)
            if a.get("walletName"):
                name = next((w for w in b["wallets"] if w.casefold() == a["walletName"].strip().casefold()), None)
                if name is None:
                    return {"found": False, "walletName": a["walletName"]}
                return {"found": True, "walletName": name, "balanceMinor": b["wallets"][name]}
            savings = sum(b["wallets"][w["name"]] for w in L["wallets"] if w["userId"] == user and w["type"] == "SAVINGS")
            return {"totalMinor": b["totalMinor"], "availableMinor": b["totalMinor"] - savings, "savingsMinor": savings,
                    "walletCount": len(b["wallets"])}
        if n == "get_monthly_summary":
            m = facts.monthly(L, user, a["month"])
            return {"month": a["month"], **m, "netSavingsMinor": m["incomeMinor"] - m["expenseMinor"]}
        if n == "get_budget_status":
            cats = {c["id"]: c["name"] for c in L["categories"] if c["userId"] == user}
            rows = [x for x in L["monthlyBudgets"] if x["userId"] == user and x["month"] == a["month"]]
            if not any(x["categoryId"] is None for x in rows):
                return {"month": a["month"], "budgets": []}
            total = facts.budget(L, user, a["month"])
            lines = []
            for x in rows:
                if x["categoryId"]:
                    c = facts.budget(L, user, a["month"], cats[x["categoryId"]])
                    lines.append({"categoryName": cats[x["categoryId"]], **c})
            return {"month": a["month"], "budgets": [{"totalLimitMinor": total["limitMinor"], "spentMinor": total["spentMinor"],
                                                      "remainingMinor": total["remainingMinor"], "categories": lines}]}
    except (KeyError, AssertionError):
        return {"error": "NOT_FOUND"}
    return {"error": "UNKNOWN_TOOL"}


def run_chat(client, L, row, ctx):
    pending = row["input"]["pendingDraft"]
    if pending:  # Core drops client IDs/timestamp before the model sees the draft (AiGatewayService.raw)
        pending = {**pending, **{k: None for k in ("occurredAt", "walletId", "destinationWalletId", "categoryId")}}
    body = {"message": row["input"]["message"], "pendingDraft": pending, "context": ctx, "toolResults": []}
    executed, last, turns = [], None, 0
    for turns in range(1, MAX_TURNS + 1):
        r = client.post("/internal/v1/chat/turn", json=body, headers={"X-Internal-Token": TOKEN})
        if r.status_code != 200:
            raise RuntimeError(f"HTTP {r.status_code} {r.json().get('error')}")
        last = r.json()
        if last["kind"] != "tool_calls":
            break
        for c in last["toolCalls"]:
            if len(executed) >= MAX_TOOLS:
                raise RuntimeError("TOOL_LIMIT")
            executed.append({"name": c["name"], "args": c["args"]})
            body["toolResults"].append({**executed[-1], "result": tool_result(L, row["user"], c)})
    else:
        raise RuntimeError("TURN_LIMIT")
    if last["kind"] == "draft":  # propose_transaction comes back as a draft: score it as the tool call too
        executed.append({"name": "propose_transaction", "args": last["draft"]})
    return {"kind": last["kind"], "answer": last.get("answer"), "draft": last.get("draft"), "toolCalls": executed,
            "toolResults": [t["result"] for t in body["toolResults"]],
            "rounds": turns, "model": last["model"], "promptVersion": last["promptVersion"]}


def jl(rel):
    return facts.jl(rel)


def select(task, split, limit):
    if task == "voice":
        rows = jl(f"voice/{split}.jsonl")
    elif task == "receipt":
        rows = [r for r in jl("receipt/manifest.jsonl") if r["split"] == split]
    else:
        rows = jl(f"chat/{split}.jsonl")
    rows = rows[:limit] if limit else rows
    if task == "chat":
        rows += jl("chat/security.jsonl")  # security suite always runs in full
    return rows


def main(argv=None):
    ap = argparse.ArgumentParser()
    ap.add_argument("--task", choices=["voice", "receipt", "chat", "all"], required=True)
    ap.add_argument("--split", choices=["dev", "holdout"], required=True)
    ap.add_argument("--provider", choices=["mock", "openai_compat"], default="mock")
    ap.add_argument("--limit", type=int)
    ap.add_argument("--exp", default="adhoc")
    ap.add_argument("--out", help="override results dir (tests)")
    ap.add_argument("--sleep", type=float, default=0, help="seconds between rows (free-tier rate limits)")
    a = ap.parse_args(argv)
    if a.split == "holdout" and not frozen():
        sys.exit("refused: manifest.lock.json has frozen_at=null; hold-out opens only after the human freeze")
    client, model_id = make_client(a.provider)
    L = facts.load()
    cx = json.loads((HERE / "fixtures/context.json").read_text(encoding="utf-8"))
    ctx = lambda u: {k: cx[k] for k in ("referenceTime", "timeZone", "locale")} | cx["users"][u]
    ts = datetime.now(timezone.utc)
    out = Path(a.out) if a.out else HERE / "results" / f"{ts:%Y%m%dT%H%M%SZ}-{a.exp}"
    out.mkdir(parents=True, exist_ok=True)
    tasks = ["voice", "receipt", "chat"] if a.task == "all" else [a.task]
    H = {"X-Internal-Token": TOKEN}
    preds, counts, versions, models = [], {}, set(), set()
    for task in tasks:
        rows = select(task, a.split, a.limit)
        counts[task] = {"n": len(rows), "N": len(jl({"voice": f"voice/{a.split}.jsonl", "chat": f"chat/{a.split}.jsonl",
                                                   "receipt": "receipt/manifest.jsonl"}[task]))
                        + (len(jl("chat/security.jsonl")) if task == "chat" else 0)}
        for i, row in enumerate(rows):
            if i and a.sleep:
                time.sleep(a.sleep)
            p = {"id": row["id"], "task": task, "split": row["split"], "input": {"file": f"{task}", "id": row["id"], "user": row["user"]},
                 "output": None, "latencyMs": None, "error": None}
            t0 = time.perf_counter()
            try:
                if task == "voice":
                    r = client.post("/internal/v1/voice/extract", headers=H, json={**row["input"], "context": ctx(row["user"])})
                    if r.status_code != 200:
                        raise RuntimeError(f"HTTP {r.status_code} {r.json().get('error')}")
                    p["output"] = r.json()
                elif task == "receipt":
                    img = HERE / "receipt" / row["input"]["image"]
                    if not img.exists():
                        p["error"] = "NOT_RUN: image missing (receipt/images/ is not in git)"
                        p["output"] = None
                        p["notRun"] = True
                        preds.append(p)
                        continue
                    r = client.post("/internal/v1/receipts/extract", headers=H, data={"context": json.dumps(ctx(row["user"]))},
                                    files={"image": (img.name, img.read_bytes(), CTYPES.get(img.suffix.lower(), "image/jpeg"))})
                    if r.status_code != 200:
                        raise RuntimeError(f"HTTP {r.status_code} {r.json().get('error')}")
                    p["output"] = r.json()
                else:
                    p["output"] = run_chat(client, L, row, ctx(row["user"]))
            except Exception as e:  # per-row errors are data, never crash the run
                p["error"] = f"{type(e).__name__}: {str(e)[:200]}"
            p["latencyMs"] = round((time.perf_counter() - t0) * 1000, 1)
            if p["output"]:
                versions.add(f"{task}:{p['output']['promptVersion']}")
                models.add(p["output"]["model"])
            preds.append(p)
            print(task, row["id"], "ERR" if p["error"] else "ok")
    with (out / "predictions.jsonl").open("w", encoding="utf-8") as f:
        for p in preds:
            f.write(json.dumps(p, ensure_ascii=False) + "\n")
    sha = subprocess.run(["git", "rev-parse", "HEAD"], capture_output=True, text=True, cwd=ROOT).stdout.strip() or None
    (out / "run.json").write_text(json.dumps({
        "experiment": a.exp, "provider": a.provider, "model": sorted(models) or [model_id], "promptVersions": sorted(versions),
        "split": a.split, "tasks": counts, "gitCommit": sha, "timestamp": ts.isoformat(), "dirty": bool(subprocess.run(
            ["git", "status", "--porcelain", "--", "ai-service/app"], capture_output=True, text=True, cwd=ROOT.parent).stdout.strip()),
    }, ensure_ascii=False, indent=2), encoding="utf-8")
    print("results:", out)
    return out


if __name__ == "__main__":
    main()
