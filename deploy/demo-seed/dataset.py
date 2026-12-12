"""Deterministic synthetic student ledger; no AI fixtures or provider calls."""
import re
import uuid
from collections import defaultdict
from datetime import date, datetime, time
from zoneinfo import ZoneInfo

ZONE = ZoneInfo("Asia/Ho_Chi_Minh")
AS_OF = date(2026, 12, 29)
MAX_AS_OF = date(2026, 12, 31)
NAMESPACE = "reviewer-2026"
MAIN_USERNAME = "demo_reviewer_2026_main"
FOOD = "Ăn uống"
SHOPPING = "Mua sắm"
BILLS = "Hóa đơn định kì"
TRAVEL = "Đi lại"
HOUSING = "Nhà ở"
OTHER = "Khác"
SALARY = "Lương"
BONUS = "Thưởng"
OTHER_INCOME = "Thu nhập khác"
EXPENSES = {FOOD: ("coffee", 1_800_000, 1_900_000),
            SHOPPING: ("shopping_bag", 600_000, 500_000),
            BILLS: ("receipt", 300_000, 300_000),
            TRAVEL: ("car", 450_000, 400_000),
            HOUSING: ("school", 1_500_000, 1_500_000),
            OTHER: ("more_horiz", 250_000, 250_000)}
INCOMES = {SALARY: ("briefcase", 3_000_000, 5),
           BONUS: ("gift", 500_000, 25),
           OTHER_INCOME: ("more_horiz", 4_000_000, 1)}
LIMITS = {11: [1_500_000, 650_000, 400_000, 500_000, 1_600_000, 550_000],
          12: [2_100_000, 400_000, 350_000, 450_000, 1_800_000, 400_000]}
WALLETS = [("cash", "Tiền mặt", "CASH", 300_000),
           ("bank", "Ngân hàng", "BANK", 1_200_000),
           ("savings", "Tiết kiệm", "SAVINGS", 2_000_000),
           ("emergency", "Khẩn cấp", "SAVINGS", 1_000_000)]
INCOME_DETAILS = {
    SALARY: ("Công việc bán thời gian", "Lương làm thêm"),
    BONUS: ("Thưởng công việc bán thời gian", "Thưởng tháng"),
    OTHER_INCOME: ("Gia đình", "Gia đình hỗ trợ sinh hoạt"),
}
EXPENSE_DETAILS = {
    HOUSING: ([8], "Chủ trọ", "Tiền thuê phòng trọ tháng"),
    BILLS: ([4, 10, 18], "Dịch vụ sinh hoạt", "Điện / nước / internet"),
    TRAVEL: ([3, 7, 11, 16, 21, 26], "Đi lại sinh viên", "Xăng xe / vé xe buýt / gửi xe"),
    SHOPPING: ([9, 13, 22], "Nhà sách và siêu thị", "Đồ dùng học tập / đồ sinh hoạt"),
    OTHER: ([2, 12, 19, 27], "Sinh hoạt cá nhân", "In tài liệu / hoạt động câu lạc bộ"),
}
TRANSFERS = [
    (1, "bank", "cash", 1_800_000, "Rút tiền chi tiêu đầu tháng"),
    (15, "bank", "cash", 1_000_000, "Bổ sung tiền mặt"),
    (6, "bank", "savings", 500_000, "Gửi vào quỹ tiết kiệm"),
    (6, "bank", "emergency", 200_000, "Bổ sung quỹ khẩn cấp"),
]


def split(total, count):
    base, extra = divmod(total // 1000, count)
    return [(base + (i < extra)) * 1000 + (total % 1000 if i == count - 1 else 0)
            for i in range(count)]


class AccountSeed:
    """Build one synthetic account and its ledger in a shared set of tables."""

    def __init__(self, namespace, index, key, ident, tables):
        self.index, self.key, self.ident, self.tables = index, key, ident, tables
        self.user = ident("user:" + key)
        legacy_name = "demo_" + namespace.replace("-", "_") + "_" + key
        username = MAIN_USERNAME if namespace == NAMESPACE and key == "main" else legacy_name
        self.account = {"id": self.user, "username": username, "email": legacy_name + "@example.com"}
        self.categories = {}
        self.wallets = {}

    def profile(self):
        status = "ACTIVE"
        if self.index == 11:
            status = "LOCKED"
        elif self.index == 12:
            status = "DISABLED"
        created = datetime(2026, 11 if self.index < 7 else 12, 1 + self.index % 7, 7, tzinfo=ZONE).isoformat()
        self.tables["users"].append({
            **self.account, "role": "USER", "status": status, "email_verified": True,
            "onboarding_completed": self.key != "fresh", "created_at": created})
        self.tables["user_preferences"].append({
            "user_id": self.user, "display_name": "Nguyễn Minh" if self.key == "main" else "Sinh viên demo " + self.key,
            "currency_code": "VND", "time_zone": "Asia/Ho_Chi_Minh", "week_starts_on": 1, "categories_initialized": True})
        self.tables["notification_settings"].append({
            "user_id": self.user, "notifications_enabled": False, "daily_reminder_enabled": False,
            "daily_reminder_time": "20:00:00", "budget_alert_enabled": True, "budget_alert_threshold_percent": 90,
            "budget_exceed_alert_enabled": True, "other_notifications_enabled": True, "email_finance_enabled": False})
        for order, (name, values) in enumerate([*EXPENSES.items(), *INCOMES.items()]):
            self.categories[name] = self.ident(f"category:{self.key}:{name}")
            self.tables["categories"].append({
                "id": self.categories[name], "user_id": self.user, "name": name,
                "category_type": "EXPENSE" if name in EXPENSES else "INCOME", "icon_key": values[0],
                "color_hex": None, "sort_order": order, "archived_at": None})

    def seed(self):
        self.profile()
        if self.key == "fresh":
            return
        for order, (code, name, kind, opening) in enumerate(WALLETS if self.key == "main" else [WALLETS[1]]):
            self.wallets[code] = self.ident(f"wallet:{self.key}:{code}")
            self.tables["wallets"].append({
                "id": self.wallets[code], "user_id": self.user, "name": name, "wallet_type": kind,
                "currency_code": "VND", "opening_balance_minor": opening if self.key == "main" else 500_000,
                "include_in_assets": True, "sort_order": order, "archived_at": None})
        for month in (11, 12):
            if self.key == "main":
                self.main_month(month)
            else:
                self.secondary_month(month)

    def post(self, label, kind, amount, day, category=None, wallet="bank", destination=None,
             payee="", note="", hour=9, minute=0):
        transaction = self.ident(f"transaction:{self.key}:{label}")
        at = datetime.combine(day, time(hour, minute), ZONE).isoformat()
        self.tables["transactions"].append({
            "id": transaction, "user_id": self.user, "transaction_type": kind,
            "amount_minor": amount, "category_id": self.categories.get(category), "adjustment_direction": None,
            "occurred_at": at, "note": note, "payee": payee, "status": "POSTED",
            "client_request_id": None, "request_fingerprint": None, "voided_at": None})
        legs = [(wallet, amount if kind == "INCOME" else -amount)]
        if destination:
            legs.append((destination, amount))
        for code, delta in legs:
            self.tables["transaction_entries"].append({
                "id": self.ident(f"entry:{self.key}:{label}:{code}"), "user_id": self.user,
                "transaction_id": transaction, "wallet_id": self.wallets[code], "delta_minor": delta})

    def secondary_month(self, month):
        self.post(f"{month}:income", "INCOME", 1_500_000, date(2026, month, 1), OTHER_INCOME,
                  note="Hỗ trợ sinh hoạt (demo)")
        self.post(f"{month}:expense", "EXPENSE", 450_000 + self.index * 1000, date(2026, month, 6),
                  SHOPPING, payee="Nhà sách sinh viên", note="Sách và dụng cụ học tập (demo)")

    def main_month(self, month):
        start = date(2026, month, 1)
        for name, (_, amount, day) in INCOMES.items():
            payee, note = INCOME_DETAILS[name]
            self.post(f"{month}:income:{name}", "INCOME", amount, start.replace(day=day), name,
                      payee=payee, note=note, hour=6)
        for day, source, destination, amount, note in TRANSFERS:
            self.post(f"{month}:transfer:{destination}:{day}", "TRANSFER", amount, start.replace(day=day),
                      wallet=source, destination=destination, note=note, hour=7)
        for name, (_, nov, dec) in EXPENSES.items():
            total = nov if month == 11 else dec
            if name == FOOD:
                self.food(month, total)
            else:
                self.expense(month, name, total)
        self.budgets(month)

    def food(self, month, total):
        start = date(2026, month, 1)
        last = 30 if month == 11 else AS_OF.day
        ordinary = last - (month == 12)
        amounts = split(total - (25_000 if month == 12 else 0), ordinary * 2)
        for index, amount in enumerate(amounts):
            day, meal = index // 2 + 1, index % 2
            self.post(f"{month}:food:{index}", "EXPENSE", amount, start.replace(day=day), FOOD,
                      wallet="cash" if meal == 0 else "bank",
                      payee="Căn tin trường" if meal == 0 else "Quán cơm sinh viên",
                      note="Ăn sáng" if meal == 0 else "Cơm trưa", hour=8 if meal == 0 else 12, minute=15)
        if month == 12:
            self.post("12:last-day-food", "EXPENSE", 25_000, AS_OF, FOOD, wallet="cash",
                      payee="Bánh mì đầu ngõ", note="Ăn khuya", hour=0, minute=1)

    def expense(self, month, name, total):
        days, payee, note = EXPENSE_DETAILS[name]
        for index, (day, amount) in enumerate(zip(days, split(total, len(days)))):
            self.post(f"{month}:{name}:{index}", "EXPENSE", amount, date(2026, month, day), name,
                      wallet="cash" if name in (TRAVEL, OTHER) else "bank",
                      payee=payee, note=note, hour=16, minute=index)

    def budgets(self, month):
        start = date(2026, month, 1)
        parent = self.ident(f"monthly:main:{month}")
        end = date(2026, month + 1, 1) if month < 12 else date(2027, 1, 1)
        self.tables["monthly_budgets"].append({
            "id": parent, "user_id": self.user, "month": start.isoformat(), "archived_at": None})
        for name, limit in zip(EXPENSES, LIMITS[month]):
            self.tables["budgets"].append({
                "id": self.ident(f"budget:main:{month}:{name}"), "user_id": self.user,
                "category_id": self.categories[name], "period_start": start.isoformat(), "period_end": end.isoformat(),
                "limit_minor": limit, "monthly_budget_id": parent, "archived_at": None})


def apply_cutoff(tables, as_of):
    # Keep amounts/identities from the full scenario; an earlier cutoff omits later postings.
    tables["transactions"] = [t for t in tables["transactions"]
                              if datetime.fromisoformat(t["occurred_at"]).date() <= as_of]
    included = {t["id"] for t in tables["transactions"]}
    tables["transaction_entries"] = [e for e in tables["transaction_entries"] if e["transaction_id"] in included]
    for user in tables["users"]:
        created = datetime.fromisoformat(user["created_at"])
        if created.date() > as_of:
            user["created_at"] = datetime.combine(as_of, created.timetz()).isoformat()


def ledger_totals(tables, main):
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
    return balances, totals


def expected_results(tables, main):
    balances, totals = ledger_totals(tables, main)
    expected = {
        "months": dict(totals),
        "balances": {w["name"]: balances[w["id"]] for w in tables["wallets"] if w["user_id"] == main},
        "main_transactions": sum(t["user_id"] == main for t in tables["transactions"]),
        "counts": {name: len(rows) for name, rows in tables.items()}}
    expected["total_assets"] = sum(expected["balances"].values())
    expected["available"] = sum(balances[w["id"]] for w in tables["wallets"]
                                if w["user_id"] == main and w["wallet_type"] != "SAVINGS")
    return expected


def build(namespace=NAMESPACE, as_of=AS_OF):
    if not re.fullmatch(r"[a-z][a-z0-9-]{0,27}", namespace):
        raise ValueError("namespace must be 1-28 lowercase letters/digits/hyphens")
    if not date(2026, 12, 1) <= as_of <= MAX_AS_OF:
        raise ValueError("as_of must be between 2026-12-01 and 2026-12-31")
    owner = uuid.uuid5(uuid.NAMESPACE_URL, "dong-demo:" + namespace)

    def ident(key):
        return str(uuid.uuid5(owner, key))

    tables = {t: [] for t in ("users", "user_preferences", "notification_settings", "categories",
                             "wallets", "transactions", "transaction_entries", "monthly_budgets", "budgets")}
    accounts = {}
    keys = ["main", "fresh", "crud"] + [f"s{i:02}" for i in range(1, 11)]
    for index, key in enumerate(keys):
        account = AccountSeed(namespace, index, key, ident, tables)
        account.seed()
        # Preserve the deployed Dec29 ledger exactly; append the final two days.
        if key == "main" and as_of > AS_OF:
            for day in range(30, as_of.day + 1):
                account.post(f"12:extension-food:{day}", "EXPENSE", 25_000, date(2026, 12, day), FOOD,
                             wallet="cash", payee="Căn tin trường", note="Bữa ăn cuối năm", hour=8)
        accounts[key] = account.account
    apply_cutoff(tables, as_of)
    return {"version": 2, "namespace": namespace, "as_of": as_of.isoformat(), "accounts": accounts,
            "tables": tables, "expected": expected_results(tables, accounts["main"]["id"])}
