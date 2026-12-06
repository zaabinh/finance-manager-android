package com.example.fintrack.app.ai.remote;

import java.util.List;

public class VoiceExtractRequest {
    public final String transcript;
    public final List<String> alternatives;

    public VoiceExtractRequest(String transcript, List<String> alternatives) {
        this.transcript = transcript;
        this.alternatives = alternatives;
    }
}
