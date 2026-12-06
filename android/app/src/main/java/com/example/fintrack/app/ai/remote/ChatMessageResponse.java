package com.example.fintrack.app.ai.remote;

import java.util.List;
import java.util.Map;

public class ChatMessageResponse {
    public String conversationId;
    public String answer;
    public List<Map<String, Object>> facts;
    public String action;
    public AiTransactionDraft draft;
    public String model;
    public String promptVersion;
}
