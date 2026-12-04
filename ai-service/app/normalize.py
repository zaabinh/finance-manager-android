"""Deterministic Vietnamese money/date normalization for spoken transcripts (no digits, words only)."""
import re
import unicodedata
from dataclasses import dataclass, field
from datetime import date, datetime, timedelta
from zoneinfo import ZoneInfo

DIGITS = {"không": 0, "một": 1, "mốt": 1, "hai": 2, "ba": 3, "bốn": 4, "tư": 4, "năm": 5, "lăm": 5,
          "nhăm": 5, "sáu": 6, "bảy": 7, "bẩy": 7, "tám": 8, "chín": 9}
NO_START = {"không", "mốt", "tư", "lăm", "nhăm"}  # only valid after another number word ("đầu tư" is not 4)
TEN = {"mười", "mươi", "chục"}
MAG = {"nghìn": 1000, "ngàn": 1000, "k": 1000, "ca": 1000, "lít": 100_000,
       "triệu": 10**6, "củ": 10**6, "tỷ": 10**9, "tỉ": 10**9}
NUMBERISH = set(DIGITS) | TEN | set(MAG) | {"trăm", "linh", "lẻ", "rưỡi"}
VAGUE = {"mấy", "vài", "dăm"}  # "mấy chục", "vài trăm"
VAGUE_UNIT = {"chai"}  # "hai chai": slang with no agreed value -> abstain
# Applied only to all-ASCII transcripts (STT without diacritics). "tu" -> "từ" (from), not "tư".
ASCII = {"mot": "một", "bon": "bốn", "nam": "năm", "lam": "lăm", "sau": "sáu", "bay": "bảy", "tam": "tám",
         "chin": "chín", "muoi": "mươi", "tram": "trăm", "nghin": "nghìn", "ngan": "ngàn", "trieu": "triệu",
         "ty": "tỷ", "chuc": "chục", "ruoi": "rưỡi", "le": "lẻ", "cu": "củ", "lit": "lít", "khong": "không",
         "tu": "từ", "hom": "hôm", "thu": "thứ", "tuan": "tuần", "truoc": "trước",
         "mung": "mùng", "mong": "mồng", "thang": "tháng", "ngay": "ngày", "chu": "chủ", "nhat": "nhật",
         "nham": "nhầm", "may": "mấy", "vai": "vài", "toi": "tối", "sang": "sáng", "trua": "trưa",
         "chieu": "chiều", "dem": "đêm"}

_D = r"(?:một|mốt|hai|ba|bốn|tư|năm|lăm|nhăm|sáu|bảy|bẩy|tám|chín)"
_DAY = rf"(?:(?:hai|ba)\s+mươi(?:\s+{_D})?|mười(?:\s+{_D})?|(?:hai|ba)\s+(?:mốt|tư|lăm)|{_D})"
_MONTH = r"(?:mười\s+một|mười\s+hai|mười|một|giêng|hai|ba|tư|bốn|năm|sáu|bảy|tám|chín|chạp)"
_END = r"(?!\w)"
DAY_MONTH_RE = re.compile(rf"\b(?:mùng|mồng|ngày)\s+({_DAY})(?:\s+tháng\s+({_MONTH}))?{_END}")
MONTH_RE = re.compile(rf"\btháng\s+{_MONTH}{_END}")
WEEKDAY_RE = re.compile(r"\b(?:thứ\s+(hai|ba|tư|năm|sáu|bảy|bẩy)|chủ\s+nhật)(?:\s+tuần\s+(trước|rồi|qua|này|nay))?" + _END)
RELATIVE = [(re.compile(r"\bhôm\s+kia\b"), -2),
            (re.compile(r"\b(?:hôm|sáng|trưa|chiều|tối|đêm)\s+qua\b"), -1),
            (re.compile(r"\b(?:hôm|sáng|trưa|chiều|tối|đêm)\s+nay\b"), 0)]
CORRECTION_RE = re.compile(r"\bà\s+không\b|\bnhầm\b")
WEEKDAYS = {"hai": 0, "ba": 1, "tư": 2, "năm": 3, "sáu": 4, "bảy": 5, "bẩy": 5}
MONTHS = {"giêng": 1, "chạp": 12}


@dataclass(frozen=True)
class AmountParse:
    value: int | None  # confident amount in đồng, else None
    ambiguous: bool  # True -> caller must abstain (amountMinor null + uncertain)
    candidates: list[int] = field(default_factory=list)


def _prep(text: str) -> str:
    t = unicodedata.normalize("NFC", text).lower()
    words = re.findall(r"\w+", t)
    if t.isascii():
        words = [ASCII.get(w, w) for w in words]
    out: list[str] = []
    for w in words:  # STT split words: "mư ơi" -> "mươi"
        if out and out[-1] not in NUMBERISH and out[-1] + w in NUMBERISH:
            out[-1] += w
        else:
            out.append(w)
    return " ".join(out)


def _small(ts: list[str]) -> int | None:
    """0..99 from words: năm | mười lăm | bốn mươi lăm | bốn lăm | năm chục | năm chục rưỡi."""
    if not ts:
        return 0
    if ts[0] in TEN:
        tens, rest = 1, ts[1:]
    elif ts[0] in DIGITS and len(ts) > 1 and ts[1] in TEN:
        tens, rest = DIGITS[ts[0]], ts[2:]
    elif len(ts) == 2 and ts[0] in DIGITS and ts[1] in DIGITS:  # short form "bốn lăm" = 45
        return DIGITS[ts[0]] * 10 + DIGITS[ts[1]]
    elif len(ts) == 1 and ts[0] in DIGITS:
        return DIGITS[ts[0]]
    else:
        return None
    if not rest:
        return tens * 10
    if rest == ["rưỡi"]:
        return tens * 10 + 5
    if len(rest) == 1 and rest[0] in DIGITS:
        return tens * 10 + DIGITS[rest[0]]
    return None


def _group(ts: list[str]) -> int | None:
    """0..999: adds hundreds (một trăm linh năm, hai trăm rưỡi, một trăm hai = 120)."""
    if "trăm" not in ts:
        return _small(ts)
    i = ts.index("trăm")
    h, rest = _small(ts[:i]) if i else 1, ts[i + 1:]
    if h is None or h > 9:
        return None
    if rest and rest[0] in ("linh", "lẻ"):
        r = _small(rest[1:])
        return None if r is None or r > 9 else h * 100 + r
    if rest == ["rưỡi"]:
        return h * 100 + 50
    if len(rest) == 1 and rest[0] in DIGITS:
        return h * 100 + DIGITS[rest[0]] * 10
    r = _small(rest)
    return None if r is None else h * 100 + r


def _run_value(run: list[str]) -> int | None:
    """Value in đồng of one run of number words; 0 = bare number (not money); None = unparseable."""
    total, group, last = 0, [], None
    for t in run:
        if t in MAG:
            g = _group(group) if group else 1
            if g is None:
                return None
            total, group, last = total + g * MAG[t], [], MAG[t]
        else:
            group.append(t)
    if last is None:  # no magnitude: "năm chục", "hai trăm rưỡi" imply nghìn; "bốn lăm" alone is not money
        g = _group(group)
        if g is None:
            return None
        return g * 1000 if {"trăm", "chục"} & set(group) else 0
    if not group:
        return total
    if group == ["rưỡi"]:  # ba triệu rưỡi
        return total + last // 2
    if len(group) == 1 and group[0] in DIGITS:  # một triệu hai = 1.2M, ba lít hai = 320k
        return total + DIGITS[group[0]] * last // 10
    g = _group(group)  # một triệu hai trăm (nghìn implied)
    return None if g is None else total + g * (1000 if last > 1000 else 1)


def _scan(text: str) -> tuple[list[int | None], bool]:
    toks = text.split()
    values, vague, i = [], False, 0
    while i < len(toks):
        t = toks[i]
        if t in VAGUE and i + 1 < len(toks) and toks[i + 1] in NUMBERISH:
            vague = True
        if (t in DIGITS and t not in NO_START) or t == "mười":
            j = i + 1
            while j < len(toks) and toks[j] in NUMBERISH:
                j += 1
            if j < len(toks) and toks[j] in VAGUE_UNIT:
                vague = True
            v = _run_value(toks[i:j])
            if v != 0:
                values.append(v)
            i = j
        else:
            i += 1
    return values, vague


def parse_amount(text: str) -> AmountParse:
    t = _prep(text)
    for rx in (DAY_MONTH_RE, MONTH_RE, WEEKDAY_RE):  # "tháng mười một", "thứ hai" are not money
        t = rx.sub(" ", t)
    parts = CORRECTION_RE.split(t)
    values, vague = _scan(parts[-1])
    if len(parts) > 1 and not values:  # "... hai trăm nghìn, tôi nhầm": retracted with no replacement
        head, _ = _scan(" ".join(parts[:-1]))
        if head:
            return AmountParse(None, True, [v for v in head if v])
    cands = sorted({v for v in values if v})
    ok = len(values) == 1 and values[0] is not None and 1 <= values[0] <= 999_999_999_999
    if vague or not ok:
        return AmountParse(None, vague or bool(values), cands)
    return AmountParse(values[0], False, cands)


TYPED_UNIT = {"k": 1000, "nghìn": 1000, "ngàn": 1000, "tr": 10**6, "triệu": 10**6, "củ": 10**6,
              "tỷ": 10**9, "tỉ": 10**9, "đồng": 1, "đ": 1, "vnđ": 1, "vnd": 1}
GROUPED_RE = re.compile(r"\d{1,3}(?:[.,]\d{3})+")
TYPED_RE = re.compile(r"(?<![\w/.,-])(\d{1,3}(?:[.,]\d{3})+|\d+(?:[.,]\d{1,2})?)\s*"
                      r"(k|nghìn|ngàn|triệu|tr|củ|tỷ|tỉ|đồng|vnđ|vnd|đ)?(\d)?(?![\w/])", re.I)


def parse_typed_amount(text: str) -> int | None:
    """The single VND amount written with digits in a typed message ("15 triệu", "50k", "1tr2", "120.000đ").
    Bare ungrouped numbers ("2 ly", "2026", "1/12") are not money. None when absent or several differ."""
    vals = set()
    for num, unit, frac in TYPED_RE.findall(text):
        grouped = bool(GROUPED_RE.fullmatch(num))
        if not unit and not grouped:
            continue
        n = float(re.sub(r"[.,]", "", num)) if grouped else float(num.replace(",", "."))
        mult = TYPED_UNIT[unit.lower()] if unit else 1
        vals.add(round(n * mult + int(frac or 0) * mult / 10))  # "1tr2" = 1.200.000
    v = vals.pop() if len(vals) == 1 else None
    return v if v is not None and 1 <= v <= 999_999_999_999 else None


def local_today(reference_time: datetime, tz: str) -> date:
    try:
        return reference_time.astimezone(ZoneInfo(tz)).date()
    except (KeyError, ValueError):
        # shortcut: no tz database (Windows without tzdata) -> use referenceTime's own offset, which Core
        # sends in the user's zone; add tzdata to dependencies if Core ever sends UTC instants.
        return reference_time.date()


def resolve_date(text: str, reference_time: datetime, tz: str) -> date | None:
    """Date the transcript speaks about, or None when it names none (caller defaults to today)."""
    t, today = _prep(text), local_today(reference_time, tz)
    if m := DAY_MONTH_RE.search(t):
        day = _small(m.group(1).split())
        month = today.month
        if m.group(2):
            month = MONTHS.get(m.group(2)) or _small(m.group(2).split())
        try:
            d = date(today.year, month, day)
            if d > today:  # spoken past dates: roll back a month (day only) or a year
                d = date(today.year - 1, month, day) if m.group(2) else (d.replace(day=1) - timedelta(days=1)).replace(day=day)
            return d
        except ValueError:
            return None
    if m := WEEKDAY_RE.search(t):
        wd = WEEKDAYS[m.group(1)] if m.group(1) else 6
        monday = today - timedelta(days=today.weekday())
        if m.group(2) in ("trước", "rồi", "qua"):
            return monday - timedelta(days=7) + timedelta(days=wd)
        if m.group(2) in ("này", "nay"):
            return monday + timedelta(days=wd)
        return today - timedelta(days=(today.weekday() - wd) % 7)  # bare "thứ hai": most recent one
    for rx, delta in RELATIVE:
        if rx.search(t):
            return today + timedelta(days=delta)
    return None
