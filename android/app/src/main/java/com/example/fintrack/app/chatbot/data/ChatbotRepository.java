package com.example.fintrack.app.chatbot.data;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import com.example.fintrack.app.chatbot.domain.ChatMessage;
import com.example.fintrack.app.chatbot.domain.FinancialChatbotEngine;
import com.example.fintrack.app.finance.domain.FinanceBook;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Quản lý lưu trữ lịch sử trò chuyện theo từng tài khoản và điều phối phản hồi trợ lý.
 */
public class ChatbotRepository {

    public interface Storage {
        String getString(String key, String defValue);
        void putString(String key, String value);
    }

    public interface Cancelable {
        void cancel();
    }

    public interface ReplyCallback {
        void onSuccess(ChatMessage reply);
        void onError(Throwable error);
    }

    /** Giao diện backend trả lời tin nhắn; mặc định dùng rule-based local, sẵn sàng thay bằng AI Backend. */
    public interface AssistantBackend {
        Cancelable reply(String userMessage, FinanceBook book, ReplyCallback callback);
    }

    private static class SharedPrefsStorage implements Storage {
        private final SharedPreferences prefs;

        SharedPrefsStorage(Context context) {
            this.prefs = context.getApplicationContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        }

        @Override
        public String getString(String key, String defValue) {
            return prefs.getString(key, defValue);
        }

        @Override
        public void putString(String key, String value) {
            prefs.edit().putString(key, value).apply();
        }
    }

    /** Rule-based fallback chạy trên main looper với độ trễ ngắn và hỗ trợ hủy theo lifecycle. */
    public static final class LocalRuleBasedBackend implements AssistantBackend {
        private static final long SIMULATED_DELAY_MS = 350L;
        private Handler handler;

        @Override
        public Cancelable reply(String userMessage, FinanceBook book, ReplyCallback callback) {
            if (handler == null) {
                handler = new Handler(Looper.getMainLooper());
            }
            AtomicBoolean cancelled = new AtomicBoolean(false);
            Runnable task = () -> {
                if (cancelled.get()) return;
                try {
                    ChatMessage botReply = FinancialChatbotEngine.process(userMessage, book);
                    if (!cancelled.get()) callback.onSuccess(botReply);
                } catch (Exception e) {
                    if (!cancelled.get()) callback.onError(e);
                }
            };
            handler.postDelayed(task, SIMULATED_DELAY_MS);
            return () -> {
                cancelled.set(true);
                handler.removeCallbacks(task);
            };
        }
    }

    private static final String PREF_NAME = "fintrack_chatbot_prefs";
    private static final String KEY_MESSAGES_PREFIX = "chat_messages_";
    private static final String DEFAULT_ACCOUNT_SCOPE = "guest";
    private static final int MAX_MESSAGES_SAVED = 100;

    private final Storage storage;
    private final String messagesKey;
    private final AssistantBackend backend;
    private final Gson gson;

    public ChatbotRepository(Context context) {
        this(context, null);
    }

    public ChatbotRepository(Context context, String accountId) {
        this(new SharedPrefsStorage(context), accountId, new LocalRuleBasedBackend());
    }

    public ChatbotRepository(Context context, String accountId, AssistantBackend backend) {
        this(new SharedPrefsStorage(context), accountId, backend);
    }

    public ChatbotRepository(Storage storage) {
        this(storage, null, new LocalRuleBasedBackend());
    }

    public ChatbotRepository(Storage storage, String accountId) {
        this(storage, accountId, new LocalRuleBasedBackend());
    }

    public ChatbotRepository(Storage storage, String accountId, AssistantBackend backend) {
        this.storage = storage;
        this.messagesKey = KEY_MESSAGES_PREFIX + sanitizeAccountId(accountId);
        this.backend = backend != null ? backend : new LocalRuleBasedBackend();
        this.gson = new Gson();
    }

    public synchronized List<ChatMessage> getMessages() {
        String json = storage.getString(messagesKey, null);
        if (json == null || json.trim().isEmpty()) {
            List<ChatMessage> initial = new ArrayList<>();
            initial.add(createInitialWelcomeMessage());
            saveMessages(initial);
            return initial;
        }

        try {
            Type listType = new TypeToken<ArrayList<ChatMessage>>() {}.getType();
            List<ChatMessage> list = gson.fromJson(json, listType);
            if (list == null || list.isEmpty()) {
                list = new ArrayList<>();
                list.add(createInitialWelcomeMessage());
                saveMessages(list);
            }
            return Collections.unmodifiableList(list);
        } catch (Exception e) {
            List<ChatMessage> initial = new ArrayList<>();
            initial.add(createInitialWelcomeMessage());
            return initial;
        }
    }

    public synchronized void addMessage(ChatMessage message) {
        if (message == null) return;
        List<ChatMessage> list = new ArrayList<>(getMessages());
        list.add(message);
        if (list.size() > MAX_MESSAGES_SAVED) {
            list = new ArrayList<>(list.subList(list.size() - MAX_MESSAGES_SAVED, list.size()));
        }
        saveMessages(list);
    }

    public synchronized void clearMessages() {
        List<ChatMessage> initial = new ArrayList<>();
        initial.add(createInitialWelcomeMessage());
        saveMessages(initial);
    }

    /** Xóa hẳn lịch sử của tài khoản này khỏi máy (khi đăng xuất); putString(null) = remove với SharedPreferences. */
    public synchronized void deleteHistory() {
        storage.putString(messagesKey, null);
    }

    /** Yêu cầu backend (rule-based hoặc AI Backend) phản hồi và tự động lưu tin nhắn bot khi thành công. */
    public Cancelable requestReply(String userMessage, FinanceBook book, ReplyCallback callback) {
        return backend.reply(userMessage, book, new ReplyCallback() {
            @Override
            public void onSuccess(ChatMessage reply) {
                if (reply != null) addMessage(reply);
                if (callback != null) callback.onSuccess(reply);
            }

            @Override
            public void onError(Throwable error) {
                if (callback != null) callback.onError(error);
            }
        });
    }

    private void saveMessages(List<ChatMessage> list) {
        String json = gson.toJson(list);
        storage.putString(messagesKey, json);
    }

    private static String sanitizeAccountId(String accountId) {
        if (accountId == null || accountId.trim().isEmpty()) {
            return DEFAULT_ACCOUNT_SCOPE;
        }
        return accountId.trim().replaceAll("[^a-zA-Z0-9._-]", "_");
    }

    public static ChatMessage createInitialWelcomeMessage() {
        String welcome = "Chào bạn! Tôi là <b>Đồng Bot</b> — trợ lý tài chính thông minh của bạn. 🌿<br/><br/>"
                + "Tôi có thể hỗ trợ bạn:<br/>"
                + "• <b>Ghi chép giao dịch tự nhiên:</b> ví dụ <i>'vừa ăn trưa 45k'</i> hoặc <i>'thu lương 15 triệu'</i><br/>"
                + "• <b>Kiểm tra tình hình tài chính:</b> số dư ví, ngân sách tháng<br/>"
                + "• <b>Tư vấn tài chính:</b> quy tắc 50/30/20, quỹ khẩn cấp, mẹo tiết kiệm thông minh<br/><br/>"
                + "Hôm nay bạn muốn tôi hỗ trợ điều gì nào?";

        return ChatMessage.botMessage(welcome, null, FinancialChatbotEngine.defaultPrompts());
    }
}
