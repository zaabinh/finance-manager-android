package com.example.fintrack.app.ai.data;

import com.example.fintrack.app.ai.remote.AiApiService;
import com.example.fintrack.app.ai.remote.AiDraftMapper;
import com.example.fintrack.app.ai.remote.AiTransactionDraft;
import com.example.fintrack.app.ai.remote.ChatMessageRequest;
import com.example.fintrack.app.ai.remote.ChatMessageResponse;
import com.example.fintrack.app.chatbot.data.ChatbotRepository;
import com.example.fintrack.app.chatbot.domain.ChatMessage;
import com.example.fintrack.app.core.di.AppExecutors;
import com.example.fintrack.app.finance.domain.Category;
import com.example.fintrack.app.finance.domain.FinanceBook;
import com.example.fintrack.app.finance.domain.TransactionType;

import java.util.Collections;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import retrofit2.Call;
import retrofit2.Response;

/**
 * {@link ChatbotRepository.AssistantBackend} backed by backend {@code POST /api/v1/ai/chat/messages}.
 */
public final class RemoteAiAssistantBackend implements ChatbotRepository.AssistantBackend {
    private final AiApiService api;
    private final AppExecutors executors;
    private String conversationId;

    public RemoteAiAssistantBackend(AiApiService api, AppExecutors executors) {
        this.api = api;
        this.executors = executors;
    }

    @Override
    public ChatbotRepository.Cancelable reply(String userMessage, FinanceBook book, ChatbotRepository.ReplyCallback callback) {
        AtomicBoolean cancelled = new AtomicBoolean(false);
        Call<ChatMessageResponse> call = api.chat(
                UUID.randomUUID().toString(),
                new ChatMessageRequest(userMessage, conversationId, null));

        executors.io().execute(() -> {
            if (cancelled.get()) return;
            try {
                Response<ChatMessageResponse> response = call.execute();
                if (cancelled.get()) return;
                if (!response.isSuccessful() || response.body() == null) {
                    postError(callback, cancelled, new IllegalStateException("AI chat HTTP " + response.code()));
                    return;
                }
                ChatMessageResponse body = response.body();
                if (body.conversationId != null && !body.conversationId.trim().isEmpty()) {
                    conversationId = body.conversationId;
                }
                ChatMessage message = toChatMessage(body, book);
                executors.main().execute(() -> {
                    if (!cancelled.get()) callback.onSuccess(message);
                });
            } catch (Exception e) {
                postError(callback, cancelled, e);
            }
        });

        return () -> {
            cancelled.set(true);
            call.cancel();
        };
    }

    private void postError(ChatbotRepository.ReplyCallback callback, AtomicBoolean cancelled, Throwable error) {
        executors.main().execute(() -> {
            if (!cancelled.get()) callback.onError(error);
        });
    }

    private static ChatMessage toChatMessage(ChatMessageResponse body, FinanceBook book) {
        String answer = body.answer != null ? body.answer : "";
        ChatMessage.ChatAction action = null;
        if ("REVIEW_DRAFT".equalsIgnoreCase(body.action) && body.draft != null
                && body.draft.amountMinor != null && body.draft.amountMinor > 0) {
            AiTransactionDraft d = body.draft;
            TransactionType txType = AiDraftMapper.parseType(d.type);
            String note = d.note != null ? d.note : (d.payee != null ? d.payee : "");
            String catName = resolveCategoryName(d, book);
            action = ChatMessage.ChatAction.createTransaction(d.amountMinor, txType, note, catName);
        }
        return new ChatMessage(
                UUID.randomUUID().toString(),
                ChatMessage.Sender.BOT,
                answer,
                System.currentTimeMillis(),
                action,
                Collections.emptyList());
    }

    private static String resolveCategoryName(AiTransactionDraft d, FinanceBook book) {
        if (book != null && d.categoryId != null) {
            Category c = book.category(d.categoryId);
            if (c != null && c.name != null) return c.name;
        }
        if (d.hints != null && d.hints.category != null) return d.hints.category;
        return "";
    }
}
