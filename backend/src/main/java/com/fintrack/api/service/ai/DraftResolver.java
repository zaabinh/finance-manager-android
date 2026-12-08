package com.fintrack.api.service.ai;

import com.fintrack.api.dto.response.ai.TransactionDraft;
import com.fintrack.api.dto.response.ai.TransactionDraft.Hints;
import java.text.Normalizer;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

/**
 * Turns a raw draft (model output or client pendingDraft) into a reviewable draft for one user.
 * IDs and occurredAt in the input are ignored; names resolve only against that user's active wallets/categories
 * by exact, then case/diacritic-insensitive equality. Several equal candidates stay unresolved and uncertain.
 */
public final class DraftResolver {
    public record Named(UUID id, String name, String type) {}

    private DraftResolver() {}

    public static TransactionDraft resolve(TransactionDraft raw, List<Named> wallets, List<Named> categories,
            ZoneId zone, Instant now, String source) {
        Hints hints = raw.hints() == null ? new Hints(null, null, null, null) : raw.hints();
        Set<String> uncertain = new LinkedHashSet<>();
        if (raw.uncertainFields() != null) raw.uncertainFields().stream().filter(DraftValidator::isField).forEach(uncertain::add);
        String type = raw.type();

        UUID wallet = match(hints.wallet(), wallets, "walletId", uncertain);
        UUID destination = "TRANSFER".equals(type) ? match(hints.destinationWallet(), wallets, "destinationWalletId", uncertain) : null;
        UUID category = "EXPENSE".equals(type) || "INCOME".equals(type)
                ? match(hints.category(), categories.stream().filter(c -> type.equals(c.type())).toList(), "categoryId", uncertain)
                : null;

        LocalDate today = now.atZone(zone).toLocalDate();
        LocalDate date = today;
        if (hints.date() != null) {
            try { date = LocalDate.parse(hints.date()); }
            catch (DateTimeException invalid) { uncertain.add("occurredAt"); }
        }
        // AI_CONTRACT §2.1: the spoken (or today's) date with the user's current local clock time.
        Instant occurredAt = date.atTime(now.atZone(zone).toLocalTime().truncatedTo(ChronoUnit.MINUTES))
                .atZone(zone).toInstant();

        var draft = new TransactionDraft(type, raw.amountMinor(), raw.currency(), raw.note(), raw.payee(), occurredAt,
                wallet, destination, category,
                new Hints(hints.wallet(), hints.destinationWallet(), hints.category(), date.toString()),
                List.of(), List.copyOf(uncertain), source);
        return DraftValidator.validate(draft);
    }

    /** Exact name first, then normalized; never a fuzzy or first-of-many pick. */
    static UUID match(String hint, List<Named> candidates, String field, Set<String> uncertain) {
        if (hint == null || hint.isBlank()) return null;
        UUID exact = single(candidates, Named::name, Normalizer.normalize(hint.strip(), Normalizer.Form.NFC), field, uncertain);
        if (exact != null) return exact;
        return single(candidates, c -> normalize(c.name()), normalize(hint), field, uncertain);
    }

    private static UUID single(List<Named> candidates, Function<Named, String> key, String wanted, String field,
            Set<String> uncertain) {
        List<Named> found = candidates.stream().filter(c -> wanted.equals(key.apply(c))).toList();
        if (found.size() > 1) uncertain.add(field);
        return found.size() == 1 ? found.get(0).id() : null;
    }

    static String normalize(String value) {
        String stripped = Normalizer.normalize(value.strip(), Normalizer.Form.NFD).replaceAll("\\p{M}", "")
                .replace('đ', 'd').replace('Đ', 'D');
        return stripped.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
    }
}
