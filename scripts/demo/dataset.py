"""Deterministic synthetic student ledger; no AI fixtures or provider calls."""
import re
import uuid
from collections import defaultdict
from datetime import date, datetime, time
from zoneinfo import ZoneInfo

ZONE = ZoneInfo("Asia/Ho_Chi_Minh")
AS_OF = date(2026, 12, 29)
NAMESPACE = "student-2026"
EXPENSES = {"Ăn uống": ("coffee", 1_800_000, 1_900_000),
            "Mua sắm": ("shopping_bag", 600_000, 500_000),
            "Hóa đơn định kì": ("receipt", 300_000, 300_000),
            "Đi lại": ("car", 450_000, 400_000),
            "Nhà ở": ("school", 1_500_000, 1_500_000),
            "Khác": ("more_horiz", 250_000, 250_000)}
INCOMES = {"Lương": ("briefcase", 3_000_000, 5),
           "Thưởng": ("gift", 500_000, 25),
           "Thu nhập khác": ("more_horiz", 4_000_000, 1)}
LIMITS = {11: [1_500_000, 650_000, 400_000, 500_000, 1_600_000, 550_000],
          12: [2_100_000, 400_000, 350_000, 450_000, 1_800_000, 400_000]}
WALLETS = [("cash", "Tiền mặt", "CASH", 300_000),
           ("bank", "Ngân hàng", "BANK", 1_200_000),
           ("savings", "Tiết kiệm", "SAVINGS", 2_000_000),
           ("emergency", "Khẩn cấp", "SAVINGS", 1_000_000)]


def split(total, count):
    base, extra = divmod(total // 1000, count)
    return [(base + (i < extra)) * 1000 + (total % 1000 if i == count - 1 else 0)
            for i in range(count)]


def build(namespace=NAMESPACE, as_of=AS_OF):
    if not re.fullmatch(r"[a-z][a-z0-9-]{0,27}", namespace):
        raise ValueError("namespace must be 1-28 lowercase letters/digits/hyphens")
    if not date(2026, 12, 1) <= as_of <= AS_OF:
        raise ValueError("as_of must be between 2026-12-01 and 2026-12-29")
    owner = uuid.uuid5(uuid.NAMESPACE_URL, "dong-demo:" + namespace)
    ident = lambda key: str(uuid.uuid5(owner, key))
    tables = {t: [] for t in ("users", "user_preferences", "notification_settings", "categories",
                             "wallets", "transactions", "transaction_entries", "monthly_budgets", "budgets")}
    accounts = {}
    keys = ["main", "fresh", "crud"] + [f"s{i:02}" for i in range(1, 11)]
    for index, key in enumerate(keys):
        user = ident("user:" + key)
        username = "demo_" + namespace.replace("-", "_") + "_" + key
        accounts[key] = dict(id=user, username=username, email=username + "@example.com")
        created = datetime(2026, 11 if index < 7 else 12, 1 + index % 7, 7, tzinfo=ZONE).isoformat()
        tables["users"].append(dict(**accounts[key], role="USER",
                    status="ACTIVE" if index < 11 else ("LOCKED" if index == 11 else "DISABLED"),
                    email_verified=True, onboarding_completed=key != "fresh", created_at=created))
        tables["user_preferences"].append(dict(user_id=user, display_name="Nguyễn Minh" if key == "main" else "Sinh viên demo " + key,
                    currency_code="VND", time_zone="Asia/Ho_Chi_Minh", week_starts_on=1, categories_initialized=True))
        tables["notification_settings"].append(dict(user_id=user, notifications_enabled=key == "main", daily_reminder_enabled=False,
                    daily_reminder_time="20:00:00", budget_alert_enabled=True, budget_alert_threshold_percent=90,
                    budget_exceed_alert_enabled=True, other_notifications_enabled=True, email_finance_enabled=False))
        categories = {}
        for order, (name, values) in enumerate([*EXPENSES.items(), *INCOMES.items()]):
            categories[name] = ident(f"category:{key}:{name}")
            tables["categories"].append(dict(id=categories[name], user_id=user, name=name,
                    category_type="EXPENSE" if name in EXPENSES else "INCOME", icon_key=values[0],
                    color_hex=None, sort_order=order, archived_at=None))
        if key == "fresh":
            continue
        wallets = {}
        for order, (code, name, kind, opening) in enumerate(WALLETS if key == "main" else [WALLETS[1]]):
            wallets[code] = ident(f"wallet:{key}:{code}")
            tables["wallets"].append(dict(id=wallets[code], user_id=user, name=name, wallet_type=kind,
                    currency_code="VND", opening_balance_minor=opening if key == "main" else 500_000,
                    include_in_assets=True, sort_order=order, archived_at=None))

        def post(label, kind, amount, day, category=None, wallet="bank", destination=None, payee="", note="", hour=9, minute=0):
            transaction = ident(f"transaction:{key}:{label}")
            at = datetime.combine(day, time(hour, minute), ZONE).isoformat()
            tables["transactions"].append(dict(id=transaction, user_id=user, transaction_type=kind,
                    amount_minor=amount, category_id=categories.get(category), adjustment_direction=None,
                    occurred_at=at, note=note, payee=payee, status="POSTED",
                    client_request_id=None, request_fingerprint=None, voided_at=None))
            legs = [(wallet, amount if kind == "INCOME" else -amount)]
            if destination:
                legs.append((destination, amount))
            for code, delta in legs:
                tables["transaction_entries"].append(dict(id=ident(f"entry:{key}:{label}:{code}"), user_id=user,
                        transaction_id=transaction, wallet_id=wallets[code], delta_minor=delta))

        if key != "main":
            for month in (11, 12):
                post(f"{month}:income", "INCOME", 1_500_000, date(2026, month, 1), "Thu nhập khác",
                     note="Hỗ trợ sinh hoạt (demo)")
                post(f"{month}:expense", "EXPENSE", 450_000 + index * 1000, date(2026, month, 6),
                     "Mua sắm", payee="Nhà sách sinh viên", note="Sách và dụng cụ học tập (demo)")
            continue

        for month in (11, 12):
            start = date(2026, month, 1)
            last = 30 if month == 11 else AS_OF.day
            for name, (_, amount, day) in INCOMES.items():
                post(f"{month}:income:{name}", "INCOME", amount, start.replace(day=day), name,
                     payee={"Lương": "Công việc bán thời gian", "Thưởng": "Thưởng công việc bán thời gian", "Thu nhập khác": "Gia đình"}[name],
                     note={"Lương": "Lương làm thêm", "Thưởng": "Thưởng tháng", "Thu nhập khác": "Gia đình hỗ trợ sinh hoạt"}[name], hour=6)
            for day, source, destination, amount, note in [
                (1, "bank", "cash", 1_800_000, "Rút tiền chi tiêu đầu tháng"),
                (15, "bank", "cash", 1_000_000, "Bổ sung tiền mặt"),
                (6, "bank", "savings", 500_000, "Gửi vào quỹ tiết kiệm"),
                (6, "bank", "emergency", 200_000, "Bổ sung quỹ khẩn cấp")]:
                post(f"{month}:transfer:{destination}:{day}", "TRANSFER", amount, start.replace(day=day),
                     wallet=source, destination=destination, note=note, hour=7)
            for name, (_, nov, dec) in EXPENSES.items():
                total = nov if month == 11 else dec
                if name == "Ăn uống":
                    ordinary = last - (month == 12)
                    amounts = split(total - (25_000 if month == 12 else 0), ordinary * 2)
                    for j, amount in enumerate(amounts):
                        day, meal = j // 2 + 1, j % 2
                        post(f"{month}:food:{j}", "EXPENSE", amount, start.replace(day=day), name,
                             wallet="cash" if meal == 0 else "bank",
                             payee="Căn tin trường" if meal == 0 else "Quán cơm sinh viên",
                             note="Ăn sáng" if meal == 0 else "Cơm trưa", hour=8 if meal == 0 else 12, minute=15)
                    if month == 12:
                        post("12:last-day-food", "EXPENSE", 25_000, AS_OF, name, wallet="cash",
                             payee="Bánh mì đầu ngõ", note="Ăn khuya", hour=0, minute=1)
                else:
                    days, payee, note = {
                        "Nhà ở": ([8], "Chủ trọ", "Tiền thuê phòng trọ tháng"),
                        "Hóa đơn định kì": ([4, 10, 18], "Dịch vụ sinh hoạt", "Điện / nước / internet"),
                        "Đi lại": ([3, 7, 11, 16, 21, 26], "Đi lại sinh viên", "Xăng xe / vé xe buýt / gửi xe"),
                        "Mua sắm": ([9, 13, 22], "Nhà sách và siêu thị", "Đồ dùng học tập / đồ sinh hoạt"),
                        "Khác": ([2, 12, 19, 27], "Sinh hoạt cá nhân", "In tài liệu / hoạt động câu lạc bộ")}[name]
                    for j, (day, amount) in enumerate(zip(days, split(total, len(days)))):
                        post(f"{month}:{name}:{j}", "EXPENSE", amount, start.replace(day=day), name,
                             wallet="cash" if name in ("Đi lại", "Khác") else "bank",
                             payee=payee, note=note, hour=16, minute=j)
            parent = ident(f"monthly:main:{month}")
            end = date(2026, month + 1, 1) if month < 12 else date(2027, 1, 1)
            tables["monthly_budgets"].append(dict(id=parent, user_id=user, month=start.isoformat(), archived_at=None))
            for name, limit in zip(EXPENSES, LIMITS[month]):
                tables["budgets"].append(dict(id=ident(f"budget:main:{month}:{name}"), user_id=user,
                        category_id=categories[name], period_start=start.isoformat(), period_end=end.isoformat(),
                        limit_minor=limit, monthly_budget_id=parent, archived_at=None))

    # Keep amounts/identities from the full scenario; an earlier cutoff omits later postings.
    tables["transactions"] = [t for t in tables["transactions"]
                              if datetime.fromisoformat(t["occurred_at"]).date() <= as_of]
    included = {t["id"] for t in tables["transactions"]}
    tables["transaction_entries"] = [e for e in tables["transaction_entries"] if e["transaction_id"] in included]
    for user in tables["users"]:
        created = datetime.fromisoformat(user["created_at"])
        if created.date() > as_of:
            user["created_at"] = datetime.combine(as_of, created.timetz()).isoformat()
    main = accounts["main"]["id"]
    balances = {w["id"]: w["opening_balance_minor"] for w in tables["wallets"]}
    entries = defaultdict(list)
    for entry in tables["transaction_entries"]:
        entries[entry["transaction_id"]].append(entry)
    totals = defaultdict(lambda: defaultdict(int))
    for row in sorted(tables["transactions"], key=lambda r: (r["occurred_at"], r["id"])):
        for entry in entries[row["id"]]:
            balances[entry["wallet_id"]] += entry["delta_minor"]
            if balances[entry["wallet_id"]] < 0:
                raise ValueError("Dataset would overdraw a wallet")
        if row["user_id"] == main:
            totals[row["occurred_at"][:7]][row["transaction_type"]] += row["amount_minor"]
    expected = dict(months=dict(totals),
                    balances={w["name"]: balances[w["id"]] for w in tables["wallets"] if w["user_id"] == main},
                    main_transactions=sum(t["user_id"] == main for t in tables["transactions"]),
                    counts={name: len(rows) for name, rows in tables.items()})
    expected["total_assets"] = sum(expected["balances"].values())
    expected["available"] = sum(balances[w["id"]] for w in tables["wallets"] if w["user_id"] == main and w["wallet_type"] != "SAVINGS")
    return dict(version=2, namespace=namespace, as_of=as_of.isoformat(), accounts=accounts, tables=tables, expected=expected)
