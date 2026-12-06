package com.example.fintrack.app.chatbot.data;

import android.content.Context;
import android.content.SharedPreferences;

import com.example.fintrack.app.chatbot.domain.ChatMessage;
import com.example.fintrack.app.finance.domain.FinanceBook;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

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

    /** Giao diện backend trả lời tin nhắn (AI backend: {@link AiChatBackend}). Không còn bộ trả lời rule-based trên máy. */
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

    /** History only (e.g. deleting it on logout); {@link #requestReply} needs a backend. */
    public ChatbotRepository(Context context, String accountId) {
        this(new SharedPrefsStorage(context), accountId, null);
    }

    public ChatbotRepository(Context context, String accountId, AssistantBackend backend) {
        this(new SharedPrefsStorage(context), accountId, backend);
    }

    public ChatbotRepository(Storage storage) {
        this(storage, null, null);
    }

    public ChatbotRepository(Storage storage, String accountId) {
        this(storage, accountId, null);
    }

    public ChatbotRepository(Storage storage, String accountId, AssistantBackend backend) {
        this.storage = storage;
        this.messagesKey = KEY_MESSAGES_PREFIX + sanitizeAccountId(accountId);
        this.backend = backend;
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

    /** Đánh dấu thẻ nháp của tin nhắn {@code messageId} là đã lưu; trả về tin nhắn mới hoặc null nếu không tìm thấy. */
    public synchronized ChatMessage markDraftSaved(String messageId, String savedLabel) {
        List<ChatMessage> list = new ArrayList<>(getMessages());
        for (int i = 0; i < list.size(); i++) {
            ChatMessage message = list.get(i);
            if (message.id.equals(messageId) && message.action != null) {
                ChatMessage updated = message.withAction(message.action.asSaved(savedLabel));
                list.set(i, updated);
                saveMessages(list);
                return updated;
            }
        }
        return null;
    }

    /** Yêu cầu backend phản hồi và tự động lưu tin nhắn bot khi thành công. */
    public Cancelable requestReply(String userMessage, FinanceBook book, ReplyCallback callback) {
        if (backend == null) throw new IllegalStateException("history-only repository");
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

    /** Gợi ý khớp đúng ba việc trợ lý làm được (xem số liệu, ghi giao dịch); không còn mục tư vấn. */
    public static final List<String> DEFAULT_PROMPTS = Collections.unmodifiableList(Arrays.asList(
            "Số dư các ví của tôi?", "Tháng này tôi chi bao nhiêu?", "Ngân sách tháng này còn bao nhiêu?", "Vừa ăn trưa 45k"));

    public static ChatMessage createInitialWelcomeMessage() {
        String welcome = "Chào bạn! Tôi là <b>Đồng Bot</b> — trợ lý tài chính của bạn. 🌿<br/><br/>"
                + "Tôi có thể:<br/>"
                + "• <b>Xem số liệu:</b> số dư ví, thu chi theo tháng, tình hình ngân sách<br/>"
                + "• <b>Ghi lại khoản thu chi:</b> ví dụ <i>'vừa ăn trưa 45k'</i> — tôi tạo bản nháp để bạn kiểm tra và tự lưu<br/><br/>"
                + "Hôm nay bạn muốn xem gì?";
        return ChatMessage.botMessage(welcome, null, new ArrayList<>(DEFAULT_PROMPTS));
    }
}
