package com.example.fintrack.app.ai.data;

import com.example.fintrack.app.ai.remote.AiApiService;
import com.example.fintrack.app.core.network.ApiCalls;
import com.example.fintrack.app.core.network.RequestHandle;
import com.example.fintrack.app.core.network.Resource;

import java.util.List;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

import okhttp3.MediaType;
import okhttp3.MultipartBody;
import okhttp3.RequestBody;

/**
 * Calls the backend AI endpoints; results are delivered on {@code main}. No local fallback: when AI fails the
 * screens offer manual entry. Nothing here writes a transaction.
 */
public final class AiRepository {
    private static final MediaType JPEG = MediaType.get("image/jpeg");
    private final AiApiService api;
    private final Executor main;

    public AiRepository(AiApiService api, Executor main) {
        this.api = api;
        this.main = main;
    }

    public RequestHandle voice(String transcript, List<String> alternatives, Consumer<Resource<AiApiService.VoiceResponse>> callback) {
        return ApiCalls.enqueueBody(api.voice(new AiApiService.VoiceRequest(transcript, alternatives)), true, main, callback);
    }

    /** {@code jpeg} comes from {@link ReceiptImage#compress}. */
    public RequestHandle receipt(byte[] jpeg, Consumer<Resource<AiApiService.ReceiptResponse>> callback) {
        MultipartBody.Part part = MultipartBody.Part.createFormData("image", "receipt.jpg", RequestBody.create(jpeg, JPEG));
        return ApiCalls.enqueueBody(api.receipt(part), true, main, callback);
    }

    public RequestHandle chat(String message, String conversationId, Consumer<Resource<AiApiService.ChatResponse>> callback) {
        return ApiCalls.enqueueBody(api.chat(new AiApiService.ChatRequest(message, conversationId)), true, main, callback);
    }
}
