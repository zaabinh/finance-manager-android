package com.example.fintrack.app.notification.system;

import com.example.fintrack.app.notification.remote.NotificationDto;
import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class NotificationPushDedupeTest {
    private final Map<String,Set<String>> backing = new HashMap<>();
    private final NotificationTraySync.SeenStore store = new NotificationTraySync.SeenStore() {
        @Override public Set<String> seenIds(String key) { return backing.getOrDefault(key, new LinkedHashSet<>()); }
        @Override public void saveSeenIds(String key, Set<String> ids) { backing.put(key, new LinkedHashSet<>(ids)); }
    };
    private List<NotificationDto> inbox() {
        NotificationDto dto = new NotificationDto(); dto.notificationId = "same-item"; dto.type = "SYSTEM";
        return Collections.singletonList(dto);
    }
    @Test public void pushThenInboxAndDuplicatePushOnlyPostOnce() {
        int[] posts = {0};
        assertTrue(NotificationTraySync.postOnce("user", "same-item", store, () -> { posts[0]++; return true; }));
        NotificationTraySync.syncUnreadWithStore(null, "user", inbox(), null, store, null,
                dto -> { posts[0]++; return true; });
        assertFalse(NotificationTraySync.postOnce("user", "same-item", store, () -> { posts[0]++; return true; }));
        assertEquals(1, posts[0]);
    }
    @Test public void inboxThenPushOnlyPostsOnce() {
        int[] posts = {0};
        NotificationTraySync.syncUnreadWithStore(null, "user", inbox(), null, store, null,
                dto -> { posts[0]++; return true; });
        assertFalse(NotificationTraySync.postOnce("user", "same-item", store, () -> { posts[0]++; return true; }));
        assertEquals(1, posts[0]);
    }
    @Test public void blockedPushAndBlockedInboxRemainUnseenAndCanRetry() {
        assertFalse(NotificationTraySync.postOnce("user", "same-item", store, () -> false));
        NotificationTraySync.syncUnreadWithStore(null, "user", inbox(), null, store, null, dto -> false);
        assertTrue(store.seenIds(NotificationTraySync.accountKey("user")).isEmpty());
        assertTrue(NotificationTraySync.postOnce("user", "same-item", store, () -> true));
        assertFalse(NotificationTraySync.postOnce("user", "same-item", store, () -> true));
    }
    @Test public void seenIsScopedToAccount() {
        assertTrue(NotificationTraySync.postOnce("user-a", "same-item", store, () -> true));
        assertTrue(NotificationTraySync.postOnce("user-b", "same-item", store, () -> true));
    }
}
