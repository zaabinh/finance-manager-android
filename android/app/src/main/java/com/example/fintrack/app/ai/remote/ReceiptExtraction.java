package com.example.fintrack.app.ai.remote;

import java.util.Map;

public class ReceiptExtraction {
    public String documentType;
    public String paymentStatus;
    public String merchant;
    public Long subtotalMinor;
    public Long discountMinor;
    public Long taxMinor;
    public Long totalMinor;
    public Long paidMinor;
    public String currency;
    public String transactionDate;
    public String paymentMethod;
    public Map<String, String> evidence;
}
