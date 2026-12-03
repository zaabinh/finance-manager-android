package com.example.fintrack.app.notification.viewmodel;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.example.fintrack.app.core.error.AppError;
import com.example.fintrack.app.core.network.Resource;
import com.example.fintrack.app.core.session.SessionSnapshot;
import com.example.fintrack.app.core.session.SessionStore;
import com.example.fintrack.app.notification.remote.NotificationApiService;
import com.example.fintrack.app.notification.remote.NotificationDto;
import com.example.fintrack.app.notification.remote.NotificationPageResponse;
import com.example.fintrack.app.notification.remote.NotificationReadAllResponse;
import com.example.fintrack.app.notification.remote.NotificationUnreadCountResponse;
import com.example.fintrack.app.notification.repository.NotificationRepository;
import com.example.fintrack.app.testing.FakeApi;
import com.example.fintrack.app.testing.FakeSessionStorage;
import com.example.fintrack.app.testing.InstantLiveData;
import com.example.fintrack.app.testing.StubCall;
import com.google.gson.Gson;

import org.junit.Rule;
import org.junit.Test;

public class NotificationViewModelTest {
    @Rule public final InstantLiveData instantLiveData = new InstantLiveData();

    private final SessionStore store = new SessionStore(new FakeSessionStorage());
    private final FakeApi api = new FakeApi();
    private final NotificationViewModel model = new NotificationViewModel(
            new NotificationRepository(api.create(NotificationApiService.class), Runnable::run), store);
    private final Gson gson = new Gson();

    private SessionSnapshot loggedIn(String access) {
        SessionSnapshot s = store.login(access, "refresh-" + access, true, true);
        store.updateProfile(s, "user-1", "u@example.com", "User");
        return s;
    }

    private NotificationPageResponse page(int page, long totalPages, long unread, String snapshotAt, String... ids) {
        StringBuilder itemsJson = new StringBuilder("[");
        for (int i = 0; i < ids.length; i++) {
            if (i > 0) itemsJson.append(',');
            itemsJson.append("{\"notificationId\":\"").append(ids[i]).append("\",")
                    .append("\"type\":\"DAILY_REMINDER\",\"title\":\"Title ").append(ids[i]).append("\",")
                    .append("\"createdAt\":\"2026-11-10T10:00:00Z\"}");
        }
        itemsJson.append("]");
        return gson.fromJson("{\"items\":" + itemsJson + ",\"page\":" + page
                + ",\"totalPages\":" + totalPages + ",\"unreadCount\":" + unread
                + ",\"snapshotAt\":\"" + snapshotAt + "\"}", NotificationPageResponse.class);
    }

    @Test
    public void refreshAndPaginationAppendPagesAndTrackSnapshot() {
        loggedIn("a1");
        model.refresh();
        assertTrue(model.inbox().getValue().loading);

        StubCall<NotificationPageResponse> page0 = api.call("list", 0);
        page0.succeed(page(0, 2, 3, "2026-11-10T12:00:00Z", "n1", "n2"));

        NotificationViewModel.InboxState s0 = model.inbox().getValue();
        assertFalse(s0.loading);
        assertEquals(2, s0.items.size());
        assertEquals(3, s0.unreadCount);
        assertTrue(s0.hasMore());

        model.loadNextPage();
        StubCall<NotificationPageResponse> page1 = api.call("list", 1);
        page1.succeed(page(1, 2, 3, "2026-11-10T12:00:05Z", "n3"));

        NotificationViewModel.InboxState s1 = model.inbox().getValue();
        assertEquals(3, s1.items.size());
        assertFalse(s1.hasMore());
    }

    @Test
    public void loadNextPageDeduplicatesShiftedItems() {
        loggedIn("a1");
        model.refresh();
        api.<NotificationPageResponse>call("list", 0)
                .succeed(page(0, 2, 3, "2026-11-10T12:00:00Z", "n1", "n2"));

        model.loadNextPage();
        api.<NotificationPageResponse>call("list", 1)
                .succeed(page(1, 2, 3, "2026-11-10T12:00:05Z", "n2", "n3"));

        NotificationViewModel.InboxState s1 = model.inbox().getValue();
        assertEquals(3, s1.items.size());
        assertEquals("n1", s1.items.get(0).notificationId);
        assertEquals("n2", s1.items.get(1).notificationId);
        assertEquals("n3", s1.items.get(2).notificationId);
    }

    @Test
    public void markAllReadUsesCapturedSnapshotAt() {
        loggedIn("a1");
        model.refresh();
        api.<NotificationPageResponse>call("list", 0)
                .succeed(page(0, 1, 2, "2026-11-10T12:00:00Z", "n1", "n2"));

        model.markAllRead();
        StubCall<NotificationReadAllResponse> readAll = api.call("readAll", 0);
        NotificationReadAllResponse resp = gson.fromJson(
                "{\"affectedCount\":2,\"unreadCount\":0,\"snapshotAt\":\"2026-11-10T12:00:10Z\"}",
                NotificationReadAllResponse.class);
        readAll.succeed(resp);

        assertNotNull(model.readAllEvent().getValue().getContentIfNotHandled());
        assertEquals("2026-11-10T12:00:00Z", model.getLastReadAllThrough());
        // Before refresh completes, snapshotAt must remain the request cutoff, not the read-all response snapshotAt.
        assertEquals("2026-11-10T12:00:00Z", model.inbox().getValue().snapshotAt);
        // Refresh is triggered after read-all succeeds
        api.<NotificationPageResponse>call("list", 1)
                .succeed(page(0, 1, 0, "2026-11-10T12:00:10Z", "n1", "n2"));
        assertEquals(0, model.inbox().getValue().unreadCount);
    }

    @Test
    public void deleteRemovesItemAndDecrementsUnread() {
        loggedIn("a1");
        model.refresh();
        api.<NotificationPageResponse>call("list", 0)
                .succeed(page(0, 1, 2, "2026-11-10T12:00:00Z", "n1", "n2"));

        model.delete("n1");
        api.<Void>call("delete", 0).succeed(null);

        assertEquals(1, model.inbox().getValue().items.size());
        assertEquals(1, model.inbox().getValue().unreadCount);
    }

    @Test
    public void staleSessionResponseIsIgnoredAndSignalsSessionExpired() {
        SessionSnapshot old = loggedIn("a1");
        model.fetchUnreadCount();
        store.clear(old);
        loggedIn("a2");

        NotificationUnreadCountResponse count = gson.fromJson(
                "{\"unreadCount\":5,\"snapshotAt\":\"2026-11-10T12:00:00Z\"}",
                NotificationUnreadCountResponse.class);
        api.<NotificationUnreadCountResponse>call("unreadCount", 0).succeed(count);

        Resource<NotificationUnreadCountResponse> res = model.unreadCount().getValue();
        assertEquals(Resource.Status.ERROR, res.getStatus());
        assertEquals(AppError.SESSION_EXPIRED, res.getError().code);
        assertNull(res.getData());
    }

    @Test
    public void markReadUpdatesItemReadAtAndUnreadCount() {
        loggedIn("a1");
        model.refresh();
        api.<NotificationPageResponse>call("list", 0)
                .succeed(page(0, 1, 1, "2026-11-10T12:00:00Z", "n1"));

        model.markRead("n1");
        NotificationDto updated = gson.fromJson(
                "{\"notificationId\":\"n1\",\"type\":\"DAILY_REMINDER\",\"title\":\"Title n1\","
                        + "\"createdAt\":\"2026-11-10T10:00:00Z\",\"readAt\":\"2026-11-10T12:01:00Z\"}",
                NotificationDto.class);
        api.<NotificationDto>call("markRead", 0).succeed(updated);

        assertNotNull(model.inbox().getValue().items.get(0).readAt);
        assertEquals(0, model.inbox().getValue().unreadCount);
    }
}
