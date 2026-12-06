package com.example.fintrack.app.ai.remote;

import java.util.List;

import okhttp3.MultipartBody;
import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.Multipart;
import retrofit2.http.POST;
import retrofit2.http.Part;

/** AI endpoints of the backend (AI_CONTRACT §3). Success bodies are plain DTOs, not wrapped in ApiResponse. */
public interface AiApiService {

    @POST("api/v1/ai/voice/extract")
    Call<VoiceResponse> voice(@Body VoiceRequest request);

    /** One part named {@code image}; OkHttp writes the multipart boundary. */
    @Multipart
    @POST("api/v1/ai/receipts/extract")
    Call<ReceiptResponse> receipt(@Part MultipartBody.Part image);

    @POST("api/v1/ai/chat/messages")
    Call<ChatResponse> chat(@Body ChatRequest request);

    class VoiceRequest {
        public final String transcript;
        public final List<String> alternatives;
        public VoiceRequest(String transcript, List<String> alternatives) {
            this.transcript = transcript;
            this.alternatives = alternatives;
        }
    }

    class VoiceResponse {
        public TransactionDraft draft;
        public List<String> warnings;
    }

    class ReceiptResponse {
        public Receipt receipt;
        public TransactionDraft draft;
        public List<String> warnings;
    }

    class Receipt {
        public String documentType;   // RECEIPT | INVOICE | TRANSFER_SLIP | OTHER | UNREADABLE
        public String paymentStatus;  // PAID | UNPAID | UNKNOWN
        public String merchant;
        public Long totalMinor;
        public String transactionDate; // YYYY-MM-DD
        public String paymentMethod;  // CASH | CARD | TRANSFER | EWALLET | UNKNOWN
    }

    /** No {@code pendingDraft}: chat follow-up edits are off server-side (contract §3.3), absent means null. */
    class ChatRequest {
        public final String message;
        public final String conversationId;
        public ChatRequest(String message, String conversationId) {
            this.message = message;
            this.conversationId = conversationId;
        }
    }

    class ChatResponse {
        public String conversationId;
        public String answer;
        public String action;          // null | REVIEW_DRAFT
        public TransactionDraft draft;
    }
}
