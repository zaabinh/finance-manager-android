package com.example.fintrack.app.ai.remote;

import java.util.List;

/** Matches backend TransactionDraft (AI_CONTRACT §2). */
public class AiTransactionDraft {
    public String type;
    public Long amountMinor;
    public String currency;
    public String note;
    public String payee;
    public String occurredAt;
    public String walletId;
    public String destinationWalletId;
    public String categoryId;
    public Hints hints;
    public List<String> missingFields;
    public List<String> uncertainFields;
    public String source;

    public static class Hints {
        public String wallet;
        public String destinationWallet;
        public String category;
        public String date;
    }
}
