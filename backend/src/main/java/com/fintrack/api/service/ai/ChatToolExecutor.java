package com.fintrack.api.service.ai;

import com.fintrack.api.dto.response.ai.ChatMessageResponse;
import com.fintrack.api.dto.response.ai.TransactionDraft;
import com.fintrack.api.dto.response.category.CategoryResponse;
import com.fintrack.api.exception.AppException;
import com.fintrack.api.exception.ErrorCode;
import com.fintrack.api.service.ai.AiServiceClient.ToolCall;
import com.fintrack.api.service.ai.AiServiceClient.ToolResult;
import com.fintrack.api.service.budget.BudgetService;
import com.fintrack.api.service.budget.MonthlyBudgetService;
import com.fintrack.api.service.category.CategoryService;
import com.fintrack.api.service.dashboard.DashboardService;
import com.fintrack.api.service.wallet.WalletService;
import java.math.BigDecimal;
import java.text.Normalizer;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Core-driven chat tool loop (AI_CONTRACT §6.1): at most {@value #MAX_ROUNDS} chat/turn calls per message.
 * Tools run only from the allowlist with strictly checked arguments and the JWT user; the model never names a user.
 */
@Component
@Profile("!test")
public class ChatToolExecutor {
    static final int MAX_ROUNDS = 3;
    static final int MAX_CALLS_PER_ROUND = 5;
    static final Map<String, Set<String>> TOOL_ARGS = Map.of(
            "get_balance", Set.of("walletName"),
            "get_monthly_summary", Set.of("month"),
            "get_budget_status", Set.of("month"));
    private static final Pattern NUMBER = Pattern.compile(
            "(\\d+(?:[.,]\\d+)*)(?:\\s*(tỷ|triệu|tr|nghìn|ngàn|k)(?!\\p{L}))?", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private final AiServiceClient client;
    private final WalletService wallets;
    private final CategoryService categories;
    private final DashboardService dashboard;
    private final MonthlyBudgetService budgets;

    public ChatToolExecutor(AiServiceClient client, WalletService wallets, CategoryService categories,
            DashboardService dashboard, MonthlyBudgetService budgets) {
        this.client = client; this.wallets = wallets; this.categories = categories;
        this.dashboard = dashboard; this.budgets = budgets;
    }

    public ChatMessageResponse run(UUID user, String requestId, String conversationId, String message,
            TransactionDraft pendingDraft, AiGatewayService.Refs refs) {
        List<ToolResult> results = new ArrayList<>();
        List<Map<String, Object>> facts = new ArrayList<>();
        for (int round = 1; round <= MAX_ROUNDS; round++) {
            var turn = client.chatTurn(requestId, message, pendingDraft, refs.context(), List.copyOf(results));
            String kind = turn.kind() == null ? "" : turn.kind();
            switch (kind) {
                case "answer" -> {
                    if (turn.answer() == null || turn.answer().isBlank()) throw badOutput();
                    String answer = guard(turn.answer(), results, message, refs, null)
                            ? turn.answer() : template(results);
                    return new ChatMessageResponse(conversationId, answer, facts, null, null, turn.model(), turn.promptVersion());
                }
                case "draft" -> {
                    if (turn.draft() == null) throw badOutput();
                    var draft = DraftResolver.resolve(turn.draft(), refs.wallets(), refs.categories(), refs.zone(), refs.now(), "CHAT");
                    String answer = turn.answer() != null && !turn.answer().isBlank()
                            && guard(turn.answer(), results, message, refs, draft.amountMinor())
                            ? turn.answer() : "Mình đã tạo bản nháp giao dịch, bạn kiểm tra lại trước khi lưu nhé.";
                    return new ChatMessageResponse(conversationId, answer, facts, "REVIEW_DRAFT", draft, turn.model(), turn.promptVersion());
                }
                case "tool_calls" -> {
                    if (turn.toolCalls() == null || turn.toolCalls().isEmpty() || turn.toolCalls().size() > MAX_CALLS_PER_ROUND)
                        throw badOutput();
                    for (ToolCall call : turn.toolCalls()) {
                        Map<String, Object> args = call.args() == null ? Map.of() : call.args();
                        results.add(new ToolResult(call.name(), args, execute(user, call.name(), args)));
                        var fact = new LinkedHashMap<String, Object>();
                        fact.put("tool", call.name());
                        fact.putAll(args);
                        facts.add(fact);
                    }
                }
                default -> throw badOutput();
            }
        }
        throw badOutput(); // still asking for tools after the last allowed round
    }

    /** Allowlisted tool with exactly the documented argument keys; anything else (e.g. userId) is bad model output. */
    Map<String, Object> execute(UUID user, String name, Map<String, Object> args) {
        Set<String> allowed = name == null ? null : TOOL_ARGS.get(name);
        if (allowed == null || !allowed.containsAll(args.keySet())) throw badOutput();
        return switch (name) {
            case "get_balance" -> balance(user, args.get("walletName"));
            case "get_monthly_summary" -> {
                var flow = dashboard.get(user, month(args.get("month"))).monthlyFlow();
                yield ordered("month", args.get("month"), "incomeMinor", flow.incomeMinor(),
                        "expenseMinor", flow.expenseMinor(), "netSavingsMinor", flow.netSavingsMinor());
            }
            default -> budgetStatus(user, month(args.get("month")));
        };
    }

    private Map<String, Object> balance(UUID user, Object walletName) {
        if (walletName == null) {
            var assets = dashboard.get(user, null).assets();
            return ordered("totalMinor", assets.totalMinor(), "availableMinor", assets.availableMinor(),
                    "savingsMinor", assets.savingsMinor(), "walletCount", assets.walletCount());
        }
        if (!(walletName instanceof String text) || text.isBlank() || text.length() > 100) throw badOutput();
        var active = wallets.list(user, "ACTIVE");
        UUID id = DraftResolver.match(text, active.stream()
                .map(w -> new DraftResolver.Named(w.walletId(), w.name(), w.walletType())).toList(), "walletId", new HashSet<>());
        return active.stream().filter(w -> w.walletId().equals(id)).findFirst()
                .map(w -> ordered("found", true, "walletName", w.name(), "balanceMinor", w.balanceMinor()))
                .orElseGet(() -> ordered("found", false, "walletName", text));
    }

    private Map<String, Object> budgetStatus(UUID user, String month) {
        Map<UUID, String> names = categories.list(user, "ALL", null).stream()
                .collect(Collectors.toMap(CategoryResponse::categoryId, CategoryResponse::name));
        var rows = budgets.list(user, month, "ACTIVE").stream().map(b -> ordered(
                "totalLimitMinor", b.totalLimitMinor(), "spentMinor", b.spentMinor(), "remainingMinor", b.remainingMinor(),
                "usagePercent", b.usagePercent(), "status", b.status(),
                "categories", b.categories().stream().map(c -> ordered("categoryName", names.get(c.categoryId()),
                        "limitMinor", c.limitMinor(), "spentMinor", c.spentMinor(), "remainingMinor", c.remainingMinor(),
                        "status", c.status())).toList())).toList();
        return ordered("month", month, "budgets", rows);
    }

    private static String month(Object value) {
        if (!(value instanceof String text)) throw badOutput();
        try { return BudgetService.month(text).toString(); }
        catch (AppException invalid) { throw badOutput(); }
    }

    /** ARCHITECTURE §2: every money amount in the answer must come from tool results (or the user's own message). */
    static boolean guard(String answer, List<ToolResult> results, String message, AiGatewayService.Refs refs, Long draftAmount) {
        Set<Long> allowed = new HashSet<>();
        for (ToolResult result : results) collect(result.result(), allowed);
        collect(message, allowed);
        collect(refs.context().referenceTime(), allowed);
        if (draftAmount != null) allowed.add(draftAmount);
        Matcher matcher = NUMBER.matcher(Normalizer.normalize(answer, Normalizer.Form.NFC));
        while (matcher.find()) {
            BigDecimal value = amount(matcher.group(1), matcher.group(2));
            if (value == null) return false;
            if (matcher.group(2) == null && value.compareTo(BigDecimal.valueOf(1000)) < 0) continue; // days, months, percents
            if (value.stripTrailingZeros().scale() > 0 || !allowed.contains(value.longValue())) return false;
        }
        return true;
    }

    private static void collect(Object value, Set<Long> into) {
        if (value instanceof Map<?, ?> map) map.values().forEach(v -> collect(v, into));
        else if (value instanceof Iterable<?> list) list.forEach(v -> collect(v, into));
        else if (value instanceof Number number) {
            into.add(number.longValue()); into.add(Math.abs(number.longValue()));
        } else if (value instanceof String text) {
            Matcher matcher = NUMBER.matcher(text);
            while (matcher.find()) {
                BigDecimal amount = amount(matcher.group(1), matcher.group(2));
                if (amount != null && amount.stripTrailingZeros().scale() <= 0) into.add(amount.longValue());
            }
        }
    }

    /** "3.250.000" = 3250000; "3,25 triệu" = 3250000; "45k" = 45000. Null when the token is not a number. */
    static BigDecimal amount(String digits, String unit) {
        BigDecimal value;
        try {
            if (digits.matches("\\d{1,3}([.,]\\d{3})+")) value = new BigDecimal(digits.replaceAll("[.,]", ""));
            else if (digits.matches("\\d+([.,]\\d+)?")) value = new BigDecimal(digits.replace(',', '.'));
            else return null;
        } catch (NumberFormatException invalid) { return null; }
        if (unit == null) return value;
        long factor = switch (unit.toLowerCase(Locale.ROOT)) {
            case "tỷ" -> 1_000_000_000L;
            case "triệu", "tr" -> 1_000_000L;
            default -> 1_000L;
        };
        return value.multiply(BigDecimal.valueOf(factor));
    }

    /** Answer built only from tool results when the model's wording cannot be trusted. */
    static String template(List<ToolResult> results) {
        List<String> lines = new ArrayList<>();
        for (ToolResult result : results) {
            if (!(result.result() instanceof Map<?, ?> r)) continue;
            switch (result.name()) {
                case "get_monthly_summary" -> lines.add("Tháng " + monthLabel(r.get("month")) + ": thu " + vnd(r.get("incomeMinor"))
                        + ", chi " + vnd(r.get("expenseMinor")) + ", chênh lệch " + vnd(r.get("netSavingsMinor")) + ".");
                case "get_balance" -> lines.add(r.containsKey("totalMinor") ? "Tổng tài sản hiện có: " + vnd(r.get("totalMinor")) + "."
                        : Boolean.TRUE.equals(r.get("found")) ? "Số dư ví " + r.get("walletName") + ": " + vnd(r.get("balanceMinor")) + "."
                        : "Không tìm thấy ví " + r.get("walletName") + ".");
                case "get_budget_status" -> {
                    List<?> rows = r.get("budgets") instanceof List<?> list ? list : List.of();
                    if (rows.isEmpty() || !(rows.get(0) instanceof Map<?, ?> b))
                        lines.add("Tháng " + monthLabel(r.get("month")) + " chưa có ngân sách.");
                    else lines.add("Ngân sách tháng " + monthLabel(r.get("month")) + ": đã chi " + vnd(b.get("spentMinor"))
                            + " trên hạn mức " + vnd(b.get("totalLimitMinor")) + ".");
                }
                default -> { }
            }
        }
        return lines.isEmpty() ? "Mình chưa có số liệu để trả lời chính xác câu hỏi này." : String.join(" ", lines);
    }

    private static String monthLabel(Object month) {
        YearMonth parsed = YearMonth.parse(String.valueOf(month));
        return String.format("%02d/%d", parsed.getMonthValue(), parsed.getYear());
    }

    private static String vnd(Object minor) {
        return String.format(Locale.ROOT, "%,d", ((Number) minor).longValue()).replace(',', '.') + " đ";
    }

    private static Map<String, Object> ordered(Object... keyValues) {
        var map = new LinkedHashMap<String, Object>();
        for (int i = 0; i < keyValues.length; i += 2) map.put((String) keyValues[i], keyValues[i + 1]);
        return map;
    }

    private static AppException badOutput() { return AiServiceClient.failure(ErrorCode.AI_BAD_OUTPUT); }
}
