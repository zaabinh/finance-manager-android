package com.example.fintrack.app.chatbot.data;

import android.content.Context;
import android.text.TextUtils;

import com.example.fintrack.R;
import com.example.fintrack.app.ai.data.AiRepository;
import com.example.fintrack.app.ai.remote.AiApiService;
import com.example.fintrack.app.ai.remote.TransactionDraft;
import com.example.fintrack.app.chatbot.domain.ChatMessage;
import com.example.fintrack.app.core.error.AppError;
import com.example.fintrack.app.core.network.RequestHandle;
import com.example.fintrack.app.core.network.Resource;
import com.example.fintrack.app.finance.domain.Category;
import com.example.fintrack.app.finance.domain.FinanceBook;
import com.example.fintrack.app.finance.domain.TransactionType;
import com.example.fintrack.app.finance.domain.Wallet;
import com.example.fintrack.app.finance.ui.FinanceUi;

import java.util.ArrayList;
import java.util.List;

/**
 * Chat replies from the backend (MOB-03, {@code /api/v1/ai/chat/messages}). The server keeps no history; the
 * conversation ID only correlates turns and lives as long as this object. Refusals arrive as normal answers.
 */
public final class AiChatBackend implements ChatbotRepository.AssistantBackend {

    /** Carries the typed error of a failed AI call through {@link ChatbotRepository.ReplyCallback#onError}. */
    public static final class AiFailure extends RuntimeException {
        public final AppError error;
        AiFailure(AppError error) {
            super(error.code);
            this.error = error;
        }
    }

    private final Context context;
    private final AiRepository ai;
    private String conversationId;

    public AiChatBackend(Context context, AiRepository ai) {
        this.context = context.getApplicationContext();
        this.ai = ai;
    }

    public String getConversationId() { return conversationId; }

    public void setConversationId(String conversationId) { this.conversationId = conversationId; }

    @Override
    public ChatbotRepository.Cancelable reply(String userMessage, FinanceBook book, ChatbotRepository.ReplyCallback callback) {
        RequestHandle handle = ai.chat(userMessage, conversationId, result -> {
            if (result.getStatus() != Resource.Status.SUCCESS) {
                callback.onError(new AiFailure(result.getError()));
                return;
            }
            AiApiService.ChatResponse body = result.getData();
            conversationId = body.conversationId;
            ChatMessage.ChatAction action = "REVIEW_DRAFT".equals(body.action) && body.draft != null
                    ? ChatMessage.ChatAction.reviewDraft(draftLabel(body.draft, book), body.draft) : null;
            callback.onSuccess(ChatMessage.botMessage(html(body.answer), action, null));
        });
        return handle::cancel;
    }

    /** Bot bubbles render HTML, so the model's text is escaped and only line breaks are kept. */
    static String html(String answer) {
        return answer == null ? "" : TextUtils.htmlEncode(answer).replace("\n", "<br/>");
    }

    /** Draft card: type, amount, category, wallet, date, then the fields to check (issue #35 §4). */
    private String draftLabel(TransactionDraft draft, FinanceBook book) {
        List<String> parts = new ArrayList<>();
        TransactionType type = type(draft.type);
        if (type != null) parts.add(context.getString(FinanceUi.typeName(type)));
        if (draft.amountMinor != null) parts.add(FinanceUi.money(draft.amountMinor));
        String category = categoryName(book, draft.categoryId, draft.hints == null ? null : draft.hints.category);
        if (category != null) parts.add(category);
        String wallet = walletName(book, draft.walletId, draft.hints == null ? null : draft.hints.wallet);
        if (wallet != null) parts.add(wallet);
        if (type == TransactionType.TRANSFER) {
            String destination = walletName(book, draft.destinationWalletId, draft.hints == null ? null : draft.hints.destinationWallet);
            if (destination != null) parts.add("→ " + destination);
        }
        if (draft.hints != null && draft.hints.date != null) parts.add(draft.hints.date);
        String label = context.getString(R.string.ai_chat_draft_title) + ": " + TextUtils.join(" · ", parts);
        List<String> flagged = new ArrayList<>();
        addFlags(flagged, draft.missingFields);
        addFlags(flagged, draft.uncertainFields);
        return flagged.isEmpty() ? label
                : label + "\n" + context.getString(R.string.ai_chat_draft_needs, TextUtils.join(", ", flagged));
    }

    private void addFlags(List<String> out, List<String> fields) {
        if (fields == null) return;
        for (String field : fields) {
            int label = "type".equals(field) ? R.string.transaction_field_type : "amountMinor".equals(field) ? R.string.transaction_field_amount
                    : "categoryId".equals(field) ? R.string.transaction_field_category : "walletId".equals(field) ? R.string.transaction_field_wallet
                    : "destinationWalletId".equals(field) ? R.string.transaction_field_destination_wallet
                    : "occurredAt".equals(field) ? R.string.transaction_field_date : "payee".equals(field) ? R.string.transaction_field_payee
                    : "note".equals(field) ? R.string.transaction_field_note : 0;
            if (label != 0 && !out.contains(context.getString(label))) out.add(context.getString(label));
        }
    }

    private static TransactionType type(String value) {
        for (TransactionType type : TransactionType.values()) if (type.name().equals(value)) return type;
        return null;
    }

    private static String walletName(FinanceBook book, String id, String hint) {
        Wallet wallet = book == null || id == null ? null : book.wallet(id);
        return wallet != null ? wallet.name : hint;
    }

    private static String categoryName(FinanceBook book, String id, String hint) {
        Category category = book == null || id == null ? null : book.category(id);
        return category != null ? category.name : hint;
    }
}
