package com.example.fintrack.app.ai.remote;

import java.util.List;

public class VoiceExtractResponse {
    public AiTransactionDraft draft;
    public List<String> warnings;
    public String model;
    public String promptVersion;
}
