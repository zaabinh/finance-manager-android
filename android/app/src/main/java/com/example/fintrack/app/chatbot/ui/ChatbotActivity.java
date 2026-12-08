package com.example.fintrack.app.chatbot.ui;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.os.Bundle;
import android.speech.RecognizerIntent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.example.fintrack.R;
import com.example.fintrack.app.FintrackApplication;
import com.example.fintrack.app.analytics.ui.FinancialReportActivity;
import com.example.fintrack.app.budget.ui.BudgetListActivity;
import com.example.fintrack.app.ai.ui.AiDrafts;
import com.example.fintrack.app.chatbot.data.AiChatBackend;
import com.example.fintrack.app.chatbot.data.ChatbotRepository;
import com.example.fintrack.app.chatbot.domain.ChatMessage;
import com.example.fintrack.app.finance.data.FinanceRepository;
import com.example.fintrack.app.finance.ui.FinanceActivity;
import com.example.fintrack.app.transaction.ui.TransactionFormActivity;
import com.example.fintrack.databinding.ActivityChatbotBinding;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;

import java.util.ArrayList;
import java.util.List;

/**
 * Màn hình Trợ lý Chatbot tài chính (Đồng Bot, MOB-03). Câu trả lời đến từ AI của backend; bản nháp giao dịch
 * hiện thành thẻ chỉ có nút "Xem & sửa" mở màn hình xác nhận. Lịch sử chỉ lưu trên máy, tách theo tài khoản.
 */
public class ChatbotActivity extends FinanceActivity implements ChatAdapter.OnChatActionListener {

    private ActivityChatbotBinding binding;
    private ChatAdapter adapter;
    private ChatbotRepository repository;
    private AiChatBackend chatBackend;
    private ChatbotRepository.Cancelable activeReply;
    private Snackbar activeErrorSnackbar;
    private static final String STATE_REVIEWING = "reviewingMessageId";
    private static final String STATE_CONVERSATION_ID = "conversationId";
    private static final String STATE_LAST_PROMPT = "lastDispatchedPrompt";
    private static final String STATE_REPLYING = "isReplying";
    private static final int MAX_MESSAGE_CHARS = 1000;
    private String lastDispatchedPrompt;
    private boolean isReplying = false;
    /** Message whose draft is open in the review form; its card turns "Đã lưu" when the form saves. */
    private String reviewingMessageId;

    private final ActivityResultLauncher<Intent> reviewLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), result -> {
                String id = reviewingMessageId;
                reviewingMessageId = null;
                if (result.getResultCode() != RESULT_OK || id == null) return; // left without saving: keep the card
                ChatMessage updated = repository.markDraftSaved(id, getString(R.string.ai_chat_draft_saved));
                if (updated != null) adapter.replaceMessage(updated);
            });

    private final ActivityResultLauncher<Intent> voiceLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> {
                if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                    ArrayList<String> matches = result.getData().getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
                    if (matches != null && !matches.isEmpty()) {
                        String spokenText = matches.get(0);
                        if (spokenText != null && !spokenText.trim().isEmpty()) {
                            sendMessage(spokenText.trim());
                        }
                    }
                }
            }
    );

    @Override
    protected View contentView() {
        binding = ActivityChatbotBinding.inflate(getLayoutInflater());
        return binding.getRoot();
    }

    @Override
    protected FinanceRepository.Scope readScope() {
        return FinanceRepository.Scope.ALL;
    }

    @Override
    protected void bind(Bundle saved) {
        String userId = FintrackApplication.container(this).sessionStore().current().userId;
        chatBackend = new AiChatBackend(this, FintrackApplication.container(this).aiRepository());
        repository = new ChatbotRepository(this, userId, chatBackend);
        if (saved != null) {
            reviewingMessageId = saved.getString(STATE_REVIEWING);
            chatBackend.setConversationId(saved.getString(STATE_CONVERSATION_ID));
            lastDispatchedPrompt = saved.getString(STATE_LAST_PROMPT);
        }

        initViews();
        setupListeners();
        loadHistory();

        if (saved != null && saved.getBoolean(STATE_REPLYING) && lastDispatchedPrompt != null && !lastDispatchedPrompt.trim().isEmpty()) {
            setReplyLoading(true);
            dispatchReply(lastDispatchedPrompt);
        }
    }

    /** The book only names wallets/categories on draft cards; replies never wait for it. */
    @Override
    protected void render() { }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putString(STATE_REVIEWING, reviewingMessageId);
        if (chatBackend != null) out.putString(STATE_CONVERSATION_ID, chatBackend.getConversationId());
        out.putString(STATE_LAST_PROMPT, lastDispatchedPrompt);
        out.putBoolean(STATE_REPLYING, isReplying);
    }

    private void initViews() {
        adapter = new ChatAdapter(this);
        LinearLayoutManager layoutManager = new LinearLayoutManager(this);
        layoutManager.setStackFromEnd(true);
        binding.rvChatMessages.setLayoutManager(layoutManager);
        binding.rvChatMessages.setAdapter(adapter);
    }

    private void setupListeners() {
        binding.toolbarChatbot.setNavigationOnClickListener(v -> finish());

        binding.btnClearHistory.setOnClickListener(v -> showClearHistoryDialog());

        binding.btnSend.setOnClickListener(v -> submitInputMessage());

        binding.etMessage.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                submitInputMessage();
                return true;
            }
            return false;
        });

        binding.btnVoiceInput.setOnClickListener(v -> startVoiceRecognition());

        // Quick prompts click listeners
        binding.chipPromptBudget.setOnClickListener(v -> sendMessage(getString(R.string.chatbot_prompt_budget)));
        binding.chipPromptBalance.setOnClickListener(v -> sendMessage(getString(R.string.chatbot_prompt_balance)));
        binding.chipPromptSampleTx.setOnClickListener(v -> sendMessage(getString(R.string.chatbot_prompt_sample_tx)));
        // Advice prompts are out of the assistant's scope (balances, monthly figures, budgets, recording only).
        binding.chipPrompt503020.setVisibility(View.GONE);
        binding.chipPromptEmergency.setVisibility(View.GONE);
        binding.chipPromptSaving.setVisibility(View.GONE);
    }

    private void loadHistory() {
        List<ChatMessage> list = repository.getMessages();
        adapter.setMessages(list);
        scrollToBottom();
    }

    private void submitInputMessage() {
        String text = binding.etMessage.getText().toString();
        if (sendMessage(text)) {
            binding.etMessage.setText("");
        }
    }

    private boolean sendMessage(String text) {
        if (text == null || text.trim().isEmpty() || isReplying) return false;

        String cleanText = text.trim();
        if (cleanText.length() > MAX_MESSAGE_CHARS) {
            Snackbar.make(binding.getRoot(), R.string.ai_error_input, Snackbar.LENGTH_LONG).show();
            return false;
        }
        ChatMessage userMsg = ChatMessage.userMessage(cleanText);
        repository.addMessage(userMsg);
        adapter.addMessage(userMsg);
        scrollToBottom();

        setReplyLoading(true);
        dispatchReply(cleanText);
        return true;
    }

    private void dispatchReply(String text) {
        if (text == null || text.trim().isEmpty()) return;
        lastDispatchedPrompt = text;
        if (activeReply != null) {
            activeReply.cancel();
            activeReply = null;
        }
        activeReply = repository.requestReply(text, book, new ChatbotRepository.ReplyCallback() {
            @Override
            public void onSuccess(ChatMessage botReply) {
                activeReply = null;
                lastDispatchedPrompt = null;
                if (isFinishing() || isDestroyed() || binding == null) return;
                if (botReply != null) {
                    adapter.addMessage(botReply);
                }
                setReplyLoading(false);
                scrollToBottom();
            }

            @Override
            public void onError(Throwable error) {
                activeReply = null;
                if (isFinishing() || isDestroyed() || binding == null) return;
                showReplyError(error instanceof AiChatBackend.AiFailure
                        ? AiDrafts.errorText(ChatbotActivity.this, ((AiChatBackend.AiFailure) error).error)
                        : getString(R.string.chatbot_reply_error));
            }
        });
    }

    private void retryLastPrompt() {
        if (lastDispatchedPrompt == null || lastDispatchedPrompt.trim().isEmpty() || isReplying) return;
        setReplyLoading(true);
        dispatchReply(lastDispatchedPrompt);
    }

    private void setReplyLoading(boolean loading) {
        isReplying = loading;
        if (loading && activeErrorSnackbar != null) {
            activeErrorSnackbar.dismiss();
            activeErrorSnackbar = null;
        }
        if (binding == null) return;
        binding.layoutTypingIndicator.setVisibility(loading ? View.VISIBLE : View.GONE);
        binding.btnSend.setEnabled(!loading);
        binding.btnSend.setAlpha(loading ? 0.45f : 1.0f);
        binding.btnVoiceInput.setEnabled(!loading);
        binding.btnVoiceInput.setAlpha(loading ? 0.45f : 1.0f);
        boolean chipsEnabled = !loading;
        binding.chipPromptBudget.setEnabled(chipsEnabled);
        binding.chipPromptBalance.setEnabled(chipsEnabled);
        binding.chipPromptSampleTx.setEnabled(chipsEnabled);
        binding.chipPrompt503020.setEnabled(chipsEnabled);
        binding.chipPromptEmergency.setEnabled(chipsEnabled);
        binding.chipPromptSaving.setEnabled(chipsEnabled);
    }

    private void showReplyError(String message) {
        setReplyLoading(false);
        if (binding != null) {
            boolean canRetry = lastDispatchedPrompt != null && !lastDispatchedPrompt.trim().isEmpty();
            Snackbar snackbar = Snackbar.make(binding.getRoot(), message,
                    canRetry ? Snackbar.LENGTH_INDEFINITE : Snackbar.LENGTH_LONG);
            if (canRetry) {
                snackbar.setAction(R.string.action_retry, v -> retryLastPrompt());
            }
            activeErrorSnackbar = snackbar;
            snackbar.show();
        }
    }

    private void startVoiceRecognition() {
        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "vi-VN");
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "vi-VN");
        intent.putExtra(RecognizerIntent.EXTRA_PROMPT, getString(R.string.voice_state_listening));

        try {
            voiceLauncher.launch(intent);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, R.string.voice_error_not_available, Toast.LENGTH_SHORT).show();
        }
    }

    private void showClearHistoryDialog() {
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.chatbot_clear_confirm_title)
                .setMessage(R.string.chatbot_clear_confirm_msg)
                .setPositiveButton(R.string.chatbot_clear_confirm_yes, (dialog, which) -> {
                    repository.clearMessages();
                    loadHistory();
                })
                .setNegativeButton(R.string.chatbot_clear_confirm_cancel, null)
                .show();
    }

    private void scrollToBottom() {
        int count = adapter.getItemCount();
        if (count > 0) {
            binding.rvChatMessages.smoothScrollToPosition(count - 1);
        }
    }

    @Override
    public void onActionClick(ChatMessage message) {
        ChatMessage.ChatAction action = message.action;
        if (action == null || action.saved) return;

        if (action.draft != null) {
            reviewingMessageId = message.id;
            reviewLauncher.launch(AiDrafts.reviewIntent(this, action.draft));
        } else if (action.type == ChatMessage.ActionType.CREATE_TRANSACTION) {
            // Card saved by an older app version (no draft): open the form with what it carried.
            Intent intent = new Intent(this, TransactionFormActivity.class);
            if (action.amount > 0) {
                intent.putExtra(TransactionFormActivity.EXTRA_AMOUNT, action.amount);
                intent.putExtra(TransactionFormActivity.EXTRA_PREFILL_AMOUNT_MINOR, action.amount);
            }
            if (action.note != null && !action.note.isEmpty()) {
                intent.putExtra(TransactionFormActivity.EXTRA_NOTE, action.note);
            }
            if (action.transactionType != null) {
                intent.putExtra(TransactionFormActivity.EXTRA_PREFILL_TYPE, action.transactionType.name());
            }
            startActivity(intent);
        } else if (action.type == ChatMessage.ActionType.VIEW_BUDGET) {
            startActivity(new Intent(this, BudgetListActivity.class));
        } else if (action.type == ChatMessage.ActionType.VIEW_ANALYTICS) {
            startActivity(new Intent(this, FinancialReportActivity.class));
        }
    }

    @Override
    public void onPromptClick(String prompt) {
        if (prompt != null && !prompt.isEmpty()) {
            sendMessage(prompt);
        }
    }

    @Override
    protected void onDestroy() {
        if (activeReply != null) {
            activeReply.cancel();
            activeReply = null;
        }
        super.onDestroy();
    }
}
