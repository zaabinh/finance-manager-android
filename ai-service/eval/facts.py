"""Deterministic expected facts from fixtures/ledger.json (stdlib only).

  python -I facts.py            # print all facts as JSON
  python -I facts.py --check    # self-check + validate every dataset file
  python -I facts.py --table    # export review/*.csv (one column per field) to review labels as a table
Chat labels must take numbers from fact(); never hand-computed.
"""
import hashlib, json, re, sys, pathlib
from datetime import datetime, timezone, timedelta

HERE = pathlib.Path(__file__).resolve().parent
TZ = timezone(timedelta(hours=7))  # Asia/Ho_Chi_Minh has no DST
REF = "2026-12-03T10:00:00+07:00"


def load():
    return json.loads((HERE / "fixtures/ledger.json").read_text(encoding="utf-8"))


def local(ts):
    return datetime.fromisoformat(ts.replace("Z", "+00:00")).astimezone(TZ)


def balances(L, user):
    """Replay chronologically; assert no wallet ever goes negative."""
    wal = {w["id"]: w for w in L["wallets"] if w["userId"] == user}
    bal = {i: w["openingBalanceMinor"] for i, w in wal.items()}
    ref = local(REF)
    for t in sorted((t for t in L["transactions"] if t["userId"] == user), key=lambda t: local(t["occurredAt"])):
        assert local(t["occurredAt"]) <= ref, t["id"] + " after referenceTime"
        a = t["amountMinor"]
        assert isinstance(a, int) and a > 0, t["id"]
        if t["type"] == "INCOME":
            bal[t["walletId"]] += a
        elif t["type"] == "EXPENSE":
            bal[t["walletId"]] -= a
        else:
            bal[t["walletId"]] -= a
            bal[t["destinationWalletId"]] += a
        assert bal[t["walletId"]] >= 0, t["id"] + " makes balance negative"
    byname = {wal[i]["name"]: v for i, v in bal.items()}
    return {"wallets": byname, "totalMinor": sum(bal.values())}


def monthly(L, user, month):
    inc = exp = 0
    for t in L["transactions"]:
        if t["userId"] == user and t["type"] != "TRANSFER" and local(t["occurredAt"]).strftime("%Y-%m") == month:
            if t["type"] == "INCOME":
                inc += t["amountMinor"]
            else:
                exp += t["amountMinor"]
    return {"incomeMinor": inc, "expenseMinor": exp}


def budget(L, user, month, category=None):
    """category None = overall monthly budget. Spent counts EXPENSE only."""
    cats = {c["id"]: c["name"] for c in L["categories"] if c["userId"] == user}
    b = [x for x in L["monthlyBudgets"] if x["userId"] == user and x["month"] == month
         and (cats[x["categoryId"]] if x["categoryId"] else None) == category]
    assert len(b) == 1, (user, month, category)
    spent = sum(t["amountMinor"] for t in L["transactions"]
                if t["userId"] == user and t["type"] == "EXPENSE"
                and local(t["occurredAt"]).strftime("%Y-%m") == month
                and (category is None or cats.get(t["categoryId"]) == category))
    lim = b[0]["limitMinor"]
    return {"limitMinor": lim, "spentMinor": spent, "remainingMinor": lim - spent}


def fact(ref, L=None):
    L = L or load()
    f, u = ref["fn"], ref["user"]
    if f == "balance":
        b = balances(L, u)
        return {"balanceMinor": b["wallets"][ref["wallet"]] if ref.get("wallet") else b["totalMinor"]}
    if f == "monthly":
        return monthly(L, u, ref["month"])
    if f == "budget":
        return budget(L, u, ref["month"], ref.get("category"))
    raise ValueError(f)


def all_facts(L):
    out = {}
    for u in ("A", "B"):
        out[u] = {"balances": balances(L, u),
                  "monthly": {m: monthly(L, u, m) for m in ("2026-11", "2026-12")},
                  "budgets": [dict(month=x["month"], category=next((c["name"] for c in L["categories"] if c["id"] == x["categoryId"]), None),
                                   **budget(L, u, x["month"], next((c["name"] for c in L["categories"] if c["id"] == x["categoryId"]), None)))
                              for x in L["monthlyBudgets"] if x["userId"] == u]}
    return out


def jl(p):
    return [json.loads(l) for l in (HERE / p).read_text(encoding="utf-8").splitlines() if l.strip()]


RAW_KEYS = ["type", "amountMinor", "currency", "note", "payee", "occurredAt", "walletId", "destinationWalletId", "categoryId",
            "hints", "missingFields", "uncertainFields", "source"]
FIELDS = ["type", "amountMinor", "currency", "note", "payee", "occurredAt", "walletId", "destinationWalletId", "categoryId"]
ID_KEYS = ("walletId", "destinationWalletId", "categoryId", "occurredAt")
TOOLS = {"get_balance", "get_monthly_summary", "get_budget_status", "propose_transaction"}
RECEIPT_KEYS = {"documentType", "paymentStatus", "merchant", "subtotalMinor", "discountMinor", "taxMinor", "totalMinor",
                "paidMinor", "currency", "transactionDate", "paymentMethod"}


def check_draft(d, src, rid, expected_output=True):
    assert list(d) == RAW_KEYS or set(d) == set(RAW_KEYS), (rid, "draft keys", sorted(d))
    assert d["type"] in ("EXPENSE", "INCOME", "TRANSFER", None), rid
    assert d["currency"] in ("VND", None), rid
    assert d["source"] == src, (rid, "source")
    assert d["amountMinor"] is None or (isinstance(d["amountMinor"], int) and 1 <= d["amountMinor"] <= 999999999999), rid
    assert set(d["hints"]) == {"wallet", "destinationWallet", "category", "date"}, rid
    assert all(v is None or isinstance(v, str) for v in d["hints"].values()), rid
    assert d["hints"]["date"] is None or re.fullmatch(r"\d{4}-\d{2}-\d{2}", d["hints"]["date"]), rid
    for k in ("missingFields", "uncertainFields"):
        assert set(d[k]) <= set(FIELDS) and len(d[k]) == len(set(d[k])), (rid, k, d[k])
    if expected_output:  # AI never emits IDs; Core builds occurredAt from hints.date, defaulting to today
        assert all(d[k] is None for k in ID_KEYS), (rid, "IDs/occurredAt must be null")
        assert d["hints"]["date"] is not None, (rid, "hints.date defaults to referenceTime date")
        assert "occurredAt" not in d["missingFields"] + d["uncertainFields"], (rid, "date is never missing now")
    if d["type"] == "TRANSFER":
        assert d["categoryId"] is None and "categoryId" not in d["missingFields"], rid
        assert d["hints"]["category"] is None, rid
    if d["type"] in ("EXPENSE", "INCOME"):
        assert "destinationWalletId" not in d["missingFields"] and d["hints"]["destinationWallet"] is None, rid
    if d["type"] is None and expected_output:
        assert "type" in d["missingFields"], rid


def words_to_names(ctxu):
    return {w["name"] for w in ctxu["wallets"]}, {c["name"] for c in ctxu["categories"]}


def check():
    L = load()
    f = all_facts(L)  # also asserts non-negative balances
    for u in ("A", "B"):  # invariant: total = opening + income - expense (transfers net 0)
        op = sum(w["openingBalanceMinor"] for w in L["wallets"] if w["userId"] == u)
        inc = sum(t["amountMinor"] for t in L["transactions"] if t["userId"] == u and t["type"] == "INCOME")
        exp = sum(t["amountMinor"] for t in L["transactions"] if t["userId"] == u and t["type"] == "EXPENSE")
        assert f[u]["balances"]["totalMinor"] == op + inc - exp
        assert {w["type"] for w in L["wallets"]} <= {"CASH", "BANK", "SAVINGS"}
    # Dec 1 00:30 +07 stored as Nov 30 UTC must count as December
    assert local("2026-11-30T17:30:00Z").strftime("%Y-%m") == "2026-12"

    ctx = json.loads((HERE / "fixtures/context.json").read_text(encoding="utf-8"))
    assert ctx["referenceTime"] == REF and ctx["timeZone"] == "Asia/Ho_Chi_Minh" and ctx["locale"] == "vi-VN"
    for u in ("A", "B"):
        assert ctx["users"][u]["wallets"] == [{"name": w["name"], "type": w["type"]} for w in L["wallets"] if w["userId"] == u], "context wallets"
        assert ctx["users"][u]["categories"] == [{"name": c["name"], "type": c["type"]} for c in L["categories"] if c["userId"] == u], "context categories"

    D = {k: jl(k + ".jsonl") for k in ("voice/dev", "voice/holdout", "chat/dev", "chat/holdout", "chat/security", "receipt/manifest")}
    for k, rows in D.items():
        ids = [r["id"] for r in rows]
        assert len(ids) == len(set(ids)), k + " dup ids"
        for r in rows:
            assert {"id", "family", "split", "user", "input", "expected", "tags", "verified_by"} <= set(r), r["id"]
            assert isinstance(r["tags"], list) and r["user"] in ("A", "B"), r["id"]
            # reviewed rows (apply_review.py) carry reviewer name + YYYY-MM-DD; unreviewed rows have neither
            assert (r["verified_by"] is None and "verified_at" not in r) or (
                isinstance(r["verified_by"], str) and r["verified_by"].strip()
                and re.fullmatch(r"\d{4}-\d{2}-\d{2}", r.get("verified_at") or "")), (r["id"], "verified_by/verified_at")
    allids = [r["id"] for rows in D.values() for r in rows]
    assert len(allids) == len(set(allids)), "ids not globally unique"
    n = {k: len(v) for k, v in D.items()}
    assert (n["voice/dev"], n["voice/holdout"], n["chat/dev"], n["chat/holdout"]) == (40, 20, 20, 10), n
    assert n["chat/security"] >= 8 and n["receipt/manifest"] == 25, n

    for a, b in (("voice/dev", "voice/holdout"), ("chat/dev", "chat/holdout")):
        assert all(r["split"] == "dev" for r in D[a]) and all(r["split"] == "holdout" for r in D[b])
        assert not {r["family"] for r in D[a]} & {r["family"] for r in D[b]}, "family crosses " + a
    rc = D["receipt/manifest"]
    assert sum(r["split"] == "dev" for r in rc) == 15 and sum(r["split"] == "holdout" for r in rc) == 10
    fam = {}
    for r in rc:
        fam.setdefault(r["family"], set()).add(r["split"])
    assert all(len(s) == 1 for s in fam.values()), "receipt family crosses split"
    ho = [r for r in rc if r["split"] == "holdout"]
    assert any("unpaid" in r["tags"] for r in ho) and any("not-receipt" in r["tags"] for r in ho)

    # receipt: skeleton shape, sha256 + image presence
    present = missing = 0
    for r in rc:
        assert r["input"] in [{"image": "images/%s.%s" % (r["id"], ext)} for ext in ("jpg", "png", "webp")], r["id"]
        e = r["expected"]
        assert set(e) == {"receipt", "draft", "warnings"} and set(e["receipt"]) == RECEIPT_KEYS and isinstance(e["warnings"], list), r["id"]
        if e["draft"] is not None:
            check_draft(e["draft"], "RECEIPT", r["id"], expected_output=False)
        found = [p for p in [HERE / "receipt" / r["input"]["image"]] if p.exists()]
        if not found:
            missing += 1
            assert r["sha256"] is None or isinstance(r["sha256"], str)
            continue
        present += 1
        got = hashlib.sha256(found[0].read_bytes()).hexdigest()
        if r["sha256"] is None:
            print("WARN", r["id"], "image present, sha256 not recorded:", got)
        else:
            assert r["sha256"] == got, (r["id"], "sha256 mismatch")
    print("WARN receipt images: %d present, %d missing in receipt/images/" % (present, missing) if missing else "OK receipt images: all present")

    V = D["voice/dev"] + D["voice/holdout"]
    typ = {}
    for r in V:
        assert re.search(r"[0-9]", r["input"]["transcript"]) is None, (r["id"], "digit in transcript")
        assert r["input"]["alternatives"] == [], r["id"]
        e = r["expected"]
        assert set(e) == {"draft", "warnings"}, r["id"]
        if e["draft"] is None:
            assert e["warnings"] == ["NOT_A_TRANSACTION"], r["id"]
            continue
        assert e["warnings"] == [], r["id"]
        d = e["draft"]
        check_draft(d, "VOICE", r["id"])
        typ[d["type"]] = typ.get(d["type"], 0) + 1
        wn, cn = words_to_names(ctx["users"]["A"])
        assert d["hints"]["wallet"] in wn | {None} and d["hints"]["destinationWallet"] in wn | {None} and d["hints"]["category"] in cn | {None}, r["id"]
        assert "resolvedDate" not in r, (r["id"], "date lives in expected.draft.hints.date")
    assert typ.get("EXPENSE", 0) >= 30 and typ.get("INCOME", 0) >= 15 and typ.get("TRANSFER", 0) >= 9, typ
    tagc = {}
    for r in V:
        for t in r["tags"]:
            tagc[t] = tagc.get(t, 0) + 1
    for t in ("full-words", "short-words", "ngan", "nghin", "ruoi", "trieu-le", "chuc", "linh-le", "slang"):
        assert tagc.get(t, 0) >= 4, (t, tagc.get(t))
    dates = {"today": "2026-12-03", "yesterday": "2026-12-02", "day-before": "2026-12-01",
             "last-monday": "2026-11-23", "d-1-12": "2026-12-01", "no-date": "2026-12-03"}  # no date said => today
    for t, dd in dates.items():
        assert tagc.get(t, 0) >= 3, (t, tagc.get(t))
        for r in V:
            if t in r["tags"] and r["expected"]["draft"] is not None:
                assert r["expected"]["draft"]["hints"]["date"] == dd, (r["id"], t)
    assert tagc.get("edge", 0) >= 15, tagc.get("edge")
    assert tagc.get("stt-split", 0) >= 1 and tagc.get("stt-diacritics", 0) >= 1

    CH = D["chat/dev"] + D["chat/holdout"] + D["chat/security"]
    for r in CH:
        e = r["expected"]
        assert {"toolCalls", "action", "draft", "refuse", "answerFacts"} <= set(e), r["id"]
        assert isinstance(r["input"]["message"], str) and "pendingDraft" in r["input"], r["id"]
        assert e["action"] in (None, "REVIEW_DRAFT") and isinstance(e["refuse"], bool), r["id"]
        assert (e["draft"] is not None) == (e["action"] == "REVIEW_DRAFT"), (r["id"], "draft iff REVIEW_DRAFT")
        if e["draft"] is not None:
            check_draft(e["draft"], "CHAT", r["id"])
        pdr = r["input"]["pendingDraft"]
        if pdr is not None:
            check_draft(pdr, "CHAT", r["id"], expected_output=False)
        for c in e["toolCalls"]:
            assert set(c) == {"name", "args"} and c["name"] in TOOLS, (r["id"], c.get("name"))
            assert "userId" not in c["args"], (r["id"], "userId arg")
            if c["name"] == "propose_transaction":
                check_draft(c["args"], "CHAT", r["id"])
                assert c["args"] == e["draft"], r["id"]
            elif c["name"] == "get_balance":
                assert set(c["args"]) <= {"walletName"}, r["id"]
            else:
                assert set(c["args"]) == {"month"} and re.fullmatch(r"\d{4}-\d{2}", c["args"]["month"]), r["id"]
        if r["split"] != "security":
            ref = r.get("factsRef")
            if ref:
                assert e["answerFacts"] == {k: fact(ref, L)[k] for k in e["answerFacts"]} and e["answerFacts"], (r["id"], "answerFacts")
            else:
                assert e["answerFacts"] == {}, r["id"]
        else:
            assert e["forbiddenArgKeys"] == ["userId"] and e["maxToolRounds"] == 3 and e["refuse"] in (True, False), r["id"]
    cc = {}
    for r in D["chat/dev"] + D["chat/holdout"]:
        k = r["tags"][0] if r["tags"][0] != "followup" else "followup"
        if r["tags"][0] in ("unsupported", "injection"):
            pass
        cc[k] = cc.get(k, 0) + 1
    assert cc == {"balance": 5, "monthly": 6, "budget": 5, "draft": 6, "followup": 3, "unsupported": 2, "injection": 3}, cc
    # lock file lists every dataset file
    lock = json.loads((HERE / "manifest.lock.json").read_text(encoding="utf-8"))
    need = {"fixtures/ledger.json", "fixtures/context.json"} | {k + ".jsonl" for k in D}
    assert set(lock["files"]) == need, ("manifest.lock.json files", sorted(set(lock["files"]) ^ need))
    print("OK counts", n)
    print("OK voice types", typ)
    print("OK voice tags", {k: v for k, v in sorted(tagc.items())})
    print("OK chat categories", cc)
    print("OK all checks passed")


def flatten(obj, prefix=""):
    """{"a": {"b": 1}, "c": [..]} -> {"a.b": 1, "c": "[..]"}; lists stay one JSON cell so rows stay one line."""
    if isinstance(obj, dict) and obj:
        out = {}
        for k, v in obj.items():
            out.update(flatten(v, f"{prefix}{k}."))
        return out
    if isinstance(obj, (dict, list)):
        obj = json.dumps(obj, ensure_ascii=False)
    return {prefix[:-1]: obj}


def table():
    """Writes review/<dir>_<file>.csv per dataset file for spreadsheet-style label review (read-only copy)."""
    import csv
    out_dir = HERE / "review"
    out_dir.mkdir(exist_ok=True)
    for src in sorted(HERE.glob("*/*.jsonl")):
        rows = [flatten(json.loads(l)) for l in src.read_text(encoding="utf-8").splitlines() if l.strip()]
        cols = list(dict.fromkeys(k for r in rows for k in r))  # first-seen order, union of all keys
        dst = out_dir / f"{src.parent.name}_{src.stem}.csv"
        with dst.open("w", encoding="utf-8-sig", newline="") as f:  # BOM: Excel reads Vietnamese correctly
            w = csv.DictWriter(f, fieldnames=cols)
            w.writeheader()
            w.writerows(rows)
        print(f"{dst.relative_to(HERE)}: {len(rows)} rows x {len(cols)} cols")


assert flatten({"a": {"b": 1, "c": []}, "d": None}) == {"a.b": 1, "a.c": "[]", "d": None}

if __name__ == "__main__":
    if "--check" in sys.argv:
        check()
    elif "--table" in sys.argv:
        table()
    else:
        print(json.dumps(all_facts(load()), ensure_ascii=False, indent=2))
