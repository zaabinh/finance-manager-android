package com.fintrack.api.service.ai;

import com.fintrack.api.dto.response.ai.TransactionDraft;
import com.fintrack.api.service.finance.FinanceSupport;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** AI_CONTRACT §2.1: drops invalid values and recomputes missingFields; never fills a value in. */
public final class DraftValidator {
    public static final List<String> FIELDS = List.of("type", "amountMinor", "currency", "note", "payee",
            "occurredAt", "walletId", "destinationWalletId", "categoryId");
    private static final List<String> TYPES = List.of("EXPENSE", "INCOME", "TRANSFER");

    private DraftValidator() {}

    static boolean isField(String name) { return name != null && FIELDS.contains(name); }

    public static TransactionDraft validate(TransactionDraft d) {
        Set<String> missing = new LinkedHashSet<>(), uncertain = new LinkedHashSet<>();
        if (d.uncertainFields() != null) d.uncertainFields().stream().filter(DraftValidator::isField).forEach(uncertain::add);

        String type = d.type();
        if (type != null && !TYPES.contains(type)) { type = null; uncertain.add("type"); }
        Long amount = d.amountMinor();
        if (amount != null && (amount < 1 || amount > FinanceSupport.MAX_MONEY)) { amount = null; uncertain.add("amountMinor"); }
        String currency = d.currency();
        if (currency != null && !"VND".equals(currency)) { currency = null; uncertain.add("currency"); }
        var wallet = d.walletId();
        var destination = "TRANSFER".equals(type) ? d.destinationWalletId() : null;
        var category = "EXPENSE".equals(type) || "INCOME".equals(type) ? d.categoryId() : null;
        if (destination != null && destination.equals(wallet)) { destination = null; uncertain.add("destinationWalletId"); }

        if (type == null) missing.add("type");
        if (amount == null) missing.add("amountMinor");
        if (currency == null) missing.add("currency");
        if (wallet == null) missing.add("walletId");
        if (d.occurredAt() == null) missing.add("occurredAt");
        if ("TRANSFER".equals(type) && destination == null) missing.add("destinationWalletId");
        if (category == null && type != null && !"TRANSFER".equals(type)) missing.add("categoryId");

        return new TransactionDraft(type, amount, currency, cut(d.note(), 2000), cut(d.payee(), 160), d.occurredAt(),
                wallet, destination, category, d.hints(), ordered(missing), ordered(uncertain), d.source());
    }

    private static List<String> ordered(Set<String> names) {
        return FIELDS.stream().filter(names::contains).toList();
    }

    // Same limits as the Transaction API; the form still lets the user edit the text.
    private static String cut(String value, int max) {
        if (value == null || value.codePointCount(0, value.length()) <= max) return value;
        return value.substring(0, value.offsetByCodePoints(0, max));
    }
}
