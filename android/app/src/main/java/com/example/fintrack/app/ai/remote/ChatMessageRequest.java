package com.example.fintrack.app.ai.remote;

public class ChatMessageRequest {
    public final String message;
    public final String conversationId;
    public final AiTransactionDraft pendingDraft;

    public ChatMessageRequest(String message, String conversationId, AiTransactionDraft pendingDraft) {
        this.message = message;
        this.conversationId = conversationId;
        this.pendingDraft = pendingDraft;
    }
}
