package com.fintrack.api.service.ai;

import static org.assertj.core.api.Assertions.*;

import com.fintrack.api.dto.response.ai.TransactionDraft;
import com.fintrack.api.dto.response.ai.TransactionDraft.Hints;
import com.fintrack.api.service.ai.DraftResolver.Named;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class DraftResolverTest {
    static final ZoneId HCM = ZoneId.of("Asia/Ho_Chi_Minh");
    static final Instant NOW = Instant.parse("2026-12-04T03:30:45Z"); // 10:30:45 in Ho Chi Minh City
    final UUID cash = UUID.randomUUID(), bank = UUID.randomUUID(), vi = UUID.randomUUID(), viDiacritic = UUID.randomUUID();
    final UUID drinks = UUID.randomUUID(), salary = UUID.randomUUID();
    final List<Named> wallets = List.of(new Named(cash, "Tiền mặt", "CASH"), new Named(bank, "Vietcombank", "BANK"),
            new Named(vi, "Vi", "CASH"), new Named(viDiacritic, "Ví", "CASH"));
    final List<Named> categories = List.of(new Named(drinks, "Đồ uống", "EXPENSE"), new Named(salary, "Lương", "INCOME"));

    static TransactionDraft raw(String type, Long amount, Hints hints) {
        return new TransactionDraft(type, amount, "VND", "Cà phê", null, null, null, null, null, hints, List.of(), List.of(), "VOICE");
    }

    TransactionDraft resolve(TransactionDraft raw) { return DraftResolver.resolve(raw, wallets, categories, HCM, NOW, "VOICE"); }

    @Test void resolvesExactAndCaseDiacriticInsensitiveNames() {
        var draft = resolve(raw("EXPENSE", 45_000L, new Hints("tien mat", null, "ĐỒ UỐNG", null)));
        assertThat(draft.walletId()).isEqualTo(cash);
        assertThat(draft.categoryId()).isEqualTo(drinks);
        assertThat(draft.missingFields()).isEmpty();
        assertThat(draft.uncertainFields()).isEmpty();
        // Exact match wins even though "vi" and "ví" normalize to the same text.
        assertThat(resolve(raw("EXPENSE", 1L, new Hints("Ví", null, null, null))).walletId()).isEqualTo(viDiacritic);
    }

    @Test void ambiguousNamesStayNullAndUncertainNeverFirstPick() {
        var draft = resolve(raw("EXPENSE", 45_000L, new Hints("VI", null, "đồ uống", null)));
        assertThat(draft.walletId()).isNull();
        assertThat(draft.missingFields()).containsExactly("walletId");
        assertThat(draft.uncertainFields()).containsExactly("walletId");
        var unknown = resolve(raw("EXPENSE", 45_000L, new Hints("Momo", null, "Tiền mặt nhà", null)));
        assertThat(unknown.walletId()).isNull();
        assertThat(unknown.categoryId()).isNull();
        assertThat(unknown.missingFields()).containsExactly("walletId", "categoryId");
        assertThat(unknown.uncertainFields()).isEmpty();
    }

    @Test void categoryMustMatchTransactionType() {
        var draft = resolve(raw("EXPENSE", 45_000L, new Hints("Tiền mặt", null, "Lương", null)));
        assertThat(draft.categoryId()).isNull();
        assertThat(draft.missingFields()).containsExactly("categoryId");
        assertThat(resolve(raw("INCOME", 10_000_000L, new Hints("Vietcombank", null, "lương", null))).categoryId()).isEqualTo(salary);
    }

    @Test void idsFromModelOrClientAreDroppedAndReResolved() {
        UUID foreign = UUID.randomUUID();
        var input = new TransactionDraft("EXPENSE", 45_000L, "VND", null, null, Instant.parse("2020-01-01T00:00:00Z"),
                foreign, foreign, foreign, new Hints(null, null, null, null), List.of(), java.util.Arrays.asList("bogus", null), "CHAT");
        var draft = resolve(input);
        assertThat(draft.walletId()).isNull();
        assertThat(draft.categoryId()).isNull();
        assertThat(draft.destinationWalletId()).isNull();
        assertThat(draft.occurredAt()).isEqualTo(Instant.parse("2026-12-04T03:30:00Z"));
        assertThat(draft.uncertainFields()).isEmpty();
        assertThat(draft.missingFields()).containsExactly("walletId", "categoryId");
    }

    @Test void composesHintDateWithCurrentLocalTimeAndDefaultsToUserToday() {
        assertThat(resolve(raw("EXPENSE", 1L, new Hints("Tiền mặt", null, null, "2026-12-02"))).occurredAt())
                .isEqualTo(Instant.parse("2026-12-02T03:30:00Z"));
        // 18:10Z on 4 Dec is already 01:10 on 5 Dec in the user's time zone.
        var lateUtc = DraftResolver.resolve(raw("EXPENSE", 1L, new Hints(null, null, null, null)), wallets, categories, HCM,
                Instant.parse("2026-12-04T18:10:59Z"), "VOICE");
        assertThat(lateUtc.occurredAt()).isEqualTo(Instant.parse("2026-12-04T18:10:00Z"));
        assertThat(lateUtc.hints().date()).isEqualTo("2026-12-05");
        assertThat(lateUtc.missingFields()).doesNotContain("occurredAt");
        var garbage = resolve(raw("EXPENSE", 1L, new Hints(null, null, null, "hôm qua")));
        assertThat(garbage.hints().date()).isEqualTo("2026-12-04");
        assertThat(garbage.uncertainFields()).contains("occurredAt");
    }

    @Test void transferRulesAndInvalidValues() {
        var transfer = resolve(new TransactionDraft("TRANSFER", 500_000L, "VND", null, null, null, null, null, null,
                new Hints("Vietcombank", "Vietcombank", "Đồ uống", null), List.of(), List.of(), "VOICE"));
        assertThat(transfer.categoryId()).isNull();
        assertThat(transfer.destinationWalletId()).isNull();
        assertThat(transfer.missingFields()).containsExactly("destinationWalletId");
        assertThat(transfer.uncertainFields()).containsExactly("destinationWalletId");
        var ok = resolve(new TransactionDraft("TRANSFER", 500_000L, "VND", null, null, null, null, null, null,
                new Hints("Vietcombank", "tiền mặt", null, null), List.of(), List.of(), "VOICE"));
        assertThat(ok.destinationWalletId()).isEqualTo(cash);
        assertThat(ok.missingFields()).isEmpty();

        var invalid = resolve(new TransactionDraft("REFUND", 0L, "USD", "x".repeat(2100), null, null, null, null, null,
                new Hints("Tiền mặt", null, "Đồ uống", null), List.of(), List.of(), "VOICE"));
        assertThat(invalid.type()).isNull();
        assertThat(invalid.amountMinor()).isNull();
        assertThat(invalid.currency()).isNull();
        assertThat(invalid.categoryId()).isNull();
        assertThat(invalid.note()).hasSize(2000);
        assertThat(invalid.missingFields()).containsExactly("type", "amountMinor", "currency");
        assertThat(invalid.uncertainFields()).containsExactly("type", "amountMinor", "currency");
        assertThat(resolve(raw("EXPENSE", 1_000_000_000_000L, null)).amountMinor()).isNull();
    }
}
