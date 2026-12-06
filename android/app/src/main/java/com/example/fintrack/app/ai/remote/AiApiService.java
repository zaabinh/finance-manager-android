package com.example.fintrack.app.ai.remote;

import okhttp3.MultipartBody;
import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.Header;
import retrofit2.http.Multipart;
import retrofit2.http.POST;
import retrofit2.http.Part;

/**
 * Retrofit endpoints matching backend {@code AiController} (@RequestMapping("/api/v1/ai")).
 */
public interface AiApiService {

    @POST("api/v1/ai/voice/extract")
    Call<VoiceExtractResponse> extractVoice(
            @Header("X-Request-Id") String requestId,
            @Body VoiceExtractRequest body);

    @Multipart
    @POST("api/v1/ai/receipts/extract")
    Call<ReceiptExtractResponse> extractReceipt(
            @Header("X-Request-Id") String requestId,
            @Part MultipartBody.Part image);

    @POST("api/v1/ai/chat/messages")
    Call<ChatMessageResponse> chat(
            @Header("X-Request-Id") String requestId,
            @Body ChatMessageRequest body);
}
