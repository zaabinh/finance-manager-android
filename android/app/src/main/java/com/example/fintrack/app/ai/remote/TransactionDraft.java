package com.example.fintrack.app.ai.remote;

import java.util.List;

/**
 * AI draft shared by voice, receipt and chat (AI_CONTRACT §2). Core has already checked every ID against the
 * user's active wallets/categories; an unmatched name stays in {@link #hints} with the ID null.
 * It only prefills the review form: the user always confirms and saves (§2.2).
 */
public class TransactionDraft {
    public String type;              // EXPENSE | INCOME | TRANSFER | null
    public Long amountMinor;         // whole đồng, never divided by 100
    public String currency;
    public String note;
    public String payee;
    public String occurredAt;        // ISO-8601 instant, always set by Core
    public String walletId;
    public String destinationWalletId;
    public String categoryId;
    public Hints hints;
    public List<String> missingFields;
    public List<String> uncertainFields;
    public String source;            // VOICE | RECEIPT | CHAT

    public static class Hints {
        public String wallet;
        public String destinationWallet;
        public String category;
        public String date;
    }
}
