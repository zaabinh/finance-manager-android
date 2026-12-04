package com.example.fintrack.app.chatbot.data;

import com.example.fintrack.app.chatbot.domain.ChatMessage;

import org.junit.Before;
import org.junit.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class ChatbotRepositoryTest {

    private static class FakeStorage implements ChatbotRepository.Storage {
        final Map<String, String> data = new HashMap<>();

        @Override
        public String getString(String key, String defValue) {
            return data.getOrDefault(key, defValue);
        }

        @Override
        public void putString(String key, String value) {
            data.put(key, value);
        }
    }

    private FakeStorage storage;
    private ChatbotRepository repository;

    @Before
    public void setUp() {
        storage = new FakeStorage();
        repository = new ChatbotRepository(storage);
    }

    @Test
    public void getMessages_initially_returnsWelcomeMessage() {
        List<ChatMessage> messages = repository.getMessages();

        assertNotNull(messages);
        assertEquals(1, messages.size());
        assertEquals(ChatMessage.Sender.BOT, messages.get(0).sender);
        assertTrue(messages.get(0).content.contains("Đồng Bot"));
    }

    @Test
    public void addMessage_appendsAndPersistsMessage() {
        ChatMessage userMsg = ChatMessage.userMessage("Hỏi về ngân sách");
        repository.addMessage(userMsg);

        List<ChatMessage> list = repository.getMessages();
        assertEquals(2, list.size());
        assertEquals("Hỏi về ngân sách", list.get(1).content);
        assertEquals(ChatMessage.Sender.USER, list.get(1).sender);
    }

    @Test
    public void deleteHistory_removesOnlyThatAccountsHistory() {
        ChatbotRepository alice = new ChatbotRepository(storage, "alice");
        ChatbotRepository bob = new ChatbotRepository(storage, "bob");
        alice.addMessage(ChatMessage.userMessage("A"));
        bob.addMessage(ChatMessage.userMessage("B"));

        alice.deleteHistory();

        assertEquals(null, storage.getString("chat_messages_alice", null));
        assertEquals(2, bob.getMessages().size());
        assertEquals(1, new ChatbotRepository(storage, "alice").getMessages().size());
    }

    @Test
    public void clearMessages_resetsToWelcomeMessage() {
        repository.addMessage(ChatMessage.userMessage("Tin nhắn 1"));
        repository.addMessage(ChatMessage.botMessage("Tin nhắn 2"));
        assertEquals(3, repository.getMessages().size());

        repository.clearMessages();

        List<ChatMessage> list = repository.getMessages();
        assertEquals(1, list.size());
        assertTrue(list.get(0).content.contains("Đồng Bot"));
    }

    @Test
    public void addMessage_limitsMaximumSavedMessages() {
        for (int i = 0; i < 120; i++) {
            repository.addMessage(ChatMessage.userMessage("Msg " + i));
        }

        List<ChatMessage> list = repository.getMessages();
        assertTrue(list.size() <= 100);
    }

    @Test
    public void history_isIsolatedPerAccount() {
        ChatbotRepository repoUser1 = new ChatbotRepository(storage, "user-1");
        ChatbotRepository repoUser2 = new ChatbotRepository(storage, "user-2");

        repoUser1.addMessage(ChatMessage.userMessage("Tin nhắn riêng của user 1"));

        assertEquals(2, repoUser1.getMessages().size());
        assertEquals(1, repoUser2.getMessages().size());

        repoUser1.clearMessages();
        repoUser2.addMessage(ChatMessage.userMessage("Tin nhắn của user 2"));

        assertEquals(1, repoUser1.getMessages().size());
        assertEquals(2, repoUser2.getMessages().size());
        assertEquals("Tin nhắn của user 2", repoUser2.getMessages().get(1).content);
    }

    @Test
    public void requestReply_persistsOnSuccess_andDoesNotPersistOnError() {
        ChatbotRepository successRepo = new ChatbotRepository(storage, "user-ok", (msg, book, cb) -> {
            cb.onSuccess(ChatMessage.botMessage("AI trả lời: " + msg));
            return () -> {};
        });
        final ChatMessage[] received = new ChatMessage[1];
        successRepo.requestReply("Xin chào", null, new ChatbotRepository.ReplyCallback() {
            @Override public void onSuccess(ChatMessage reply) { received[0] = reply; }
            @Override public void onError(Throwable error) {}
        });
        assertNotNull(received[0]);
        assertEquals(2, successRepo.getMessages().size());
        assertEquals("AI trả lời: Xin chào", successRepo.getMessages().get(1).content);

        ChatbotRepository errorRepo = new ChatbotRepository(storage, "user-err", (msg, book, cb) -> {
            cb.onError(new RuntimeException("Backend timeout"));
            return () -> {};
        });
        final Throwable[] receivedErr = new Throwable[1];
        errorRepo.requestReply("Xin chào", null, new ChatbotRepository.ReplyCallback() {
            @Override public void onSuccess(ChatMessage reply) {}
            @Override public void onError(Throwable error) { receivedErr[0] = error; }
        });
        assertNotNull(receivedErr[0]);
        assertEquals(1, errorRepo.getMessages().size());
    }
}
