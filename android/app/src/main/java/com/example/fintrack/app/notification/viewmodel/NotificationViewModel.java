package com.example.fintrack.app.notification.viewmodel;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.example.fintrack.app.core.error.AppError;
import com.example.fintrack.app.core.network.RequestHandle;
import com.example.fintrack.app.core.network.Resource;
import com.example.fintrack.app.core.session.SessionSnapshot;
import com.example.fintrack.app.core.session.SessionStore;
import com.example.fintrack.app.core.util.Event;
import com.example.fintrack.app.notification.remote.NotificationDto;
import com.example.fintrack.app.notification.remote.NotificationPageResponse;
import com.example.fintrack.app.notification.remote.NotificationReadAllResponse;
import com.example.fintrack.app.notification.remote.NotificationUnreadCountResponse;
import com.example.fintrack.app.notification.repository.NotificationRepository;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Manages authenticated notification inbox pagination, snapshot-based read-all, single read/delete,
 * and unread badge count. Every response is checked against the session generation that issued it.
 */
public class NotificationViewModel extends ViewModel {
    public static final int DEFAULT_PAGE_SIZE = 20;
    public static final String STATUS_ALL = "ALL";

    public static final class InboxState {
        public final List<NotificationDto> items;
        public final int page;
        public final long totalPages;
        public final long unreadCount;
        public final String snapshotAt;
        public final boolean loading;
        public final boolean loadingMore;
        public final AppError error;

        public InboxState(List<NotificationDto> items, int page, long totalPages, long unreadCount,
                          String snapshotAt, boolean loading, boolean loadingMore, AppError error) {
            this.items = items;
            this.page = page;
            this.totalPages = totalPages;
            this.unreadCount = unreadCount;
            this.snapshotAt = snapshotAt;
            this.loading = loading;
            this.loadingMore = loadingMore;
            this.error = error;
        }

        public boolean hasMore() {
            return page + 1 < totalPages;
        }
    }

    private final NotificationRepository repository;
    private final SessionStore sessionStore;

    private final MutableLiveData<InboxState> inbox = new MutableLiveData<>();
    private final MutableLiveData<Resource<NotificationUnreadCountResponse>> unreadCount = new MutableLiveData<>();
    private final MutableLiveData<Event<Resource<NotificationReadAllResponse>>> readAllEvent = new MutableLiveData<>();
    private final MutableLiveData<Event<Resource<String>>> deleteEvent = new MutableLiveData<>();
    private final MutableLiveData<Event<Resource<NotificationDto>>> detailEvent = new MutableLiveData<>();
    private final MutableLiveData<Event<AppError>> actionError = new MutableLiveData<>();

    private final List<NotificationDto> items = new ArrayList<>();
    private int currentPage = 0;
    private long totalPages = 0;
    private long currentUnread = 0;
    private String snapshotAt = null;
    private String lastReadAllThrough = null;
    private boolean loading = false;
    private boolean loadingMore = false;

    private RequestHandle listHandle = RequestHandle.NONE;
    private RequestHandle countHandle = RequestHandle.NONE;
    private RequestHandle readAllHandle = RequestHandle.NONE;
    private final List<RequestHandle> actionHandles = new ArrayList<>();

    public NotificationViewModel(NotificationRepository repository, SessionStore sessionStore) {
        this.repository = repository;
        this.sessionStore = sessionStore;
    }

    public LiveData<InboxState> inbox() { return inbox; }
    public LiveData<Resource<NotificationUnreadCountResponse>> unreadCount() { return unreadCount; }
    public LiveData<Event<Resource<NotificationReadAllResponse>>> readAllEvent() { return readAllEvent; }
    public LiveData<Event<Resource<String>>> deleteEvent() { return deleteEvent; }
    public LiveData<Event<Resource<NotificationDto>>> detailEvent() { return detailEvent; }
    public LiveData<Event<AppError>> actionError() { return actionError; }
    public String getLastReadAllThrough() { return lastReadAllThrough; }

    public void refresh() {
        SessionSnapshot origin = sessionStore.current();
        listHandle.cancel();
        if (!sessionStore.isCurrent(origin)) {
            emitState(AppError.sessionExpired());
            return;
        }
        loading = true;
        loadingMore = false;
        emitState(null);
        listHandle = repository.list(0, DEFAULT_PAGE_SIZE, STATUS_ALL, result -> {
            if (!sessionStore.isCurrent(origin)) {
                loading = false;
                emitState(AppError.sessionExpired());
                return;
            }
            loading = false;
            if (result.getStatus() == Resource.Status.SUCCESS && result.getData() != null) {
                NotificationPageResponse data = result.getData();
                items.clear();
                if (data.items != null) items.addAll(data.items);
                currentPage = data.page;
                totalPages = data.totalPages;
                currentUnread = data.unreadCount;
                snapshotAt = data.snapshotAt;
                emitState(null);
            } else {
                emitState(result.getError());
            }
        });
    }

    public void loadNextPage() {
        if (loading || loadingMore || currentPage + 1 >= totalPages) return;
        SessionSnapshot origin = sessionStore.current();
        if (!sessionStore.isCurrent(origin)) {
            emitState(AppError.sessionExpired());
            return;
        }
        loadingMore = true;
        emitState(null);
        int nextPage = currentPage + 1;
        listHandle = repository.list(nextPage, DEFAULT_PAGE_SIZE, STATUS_ALL, result -> {
            if (!sessionStore.isCurrent(origin)) {
                loadingMore = false;
                emitState(AppError.sessionExpired());
                return;
            }
            loadingMore = false;
            if (result.getStatus() == Resource.Status.SUCCESS && result.getData() != null) {
                NotificationPageResponse data = result.getData();
                appendUniqueItems(data.items);
                currentPage = data.page;
                totalPages = data.totalPages;
                currentUnread = data.unreadCount;
                if (data.snapshotAt != null) snapshotAt = data.snapshotAt;
                emitState(null);
            } else {
                emitState(result.getError());
            }
        });
    }

    public void fetchUnreadCount() {
        SessionSnapshot origin = sessionStore.current();
        countHandle.cancel();
        if (!sessionStore.isCurrent(origin)) {
            unreadCount.setValue(Resource.error(AppError.sessionExpired(), null));
            return;
        }
        unreadCount.setValue(Resource.loading(null));
        countHandle = repository.unreadCount(result -> {
            if (!sessionStore.isCurrent(origin)) {
                unreadCount.setValue(Resource.error(AppError.sessionExpired(), null));
                return;
            }
            if (result.getStatus() == Resource.Status.SUCCESS && result.getData() != null) {
                currentUnread = result.getData().unreadCount;
                if (snapshotAt == null) snapshotAt = result.getData().snapshotAt;
            }
            unreadCount.setValue(result);
        });
    }

    public void markRead(String notificationId) {
        if (notificationId == null) return;
        SessionSnapshot origin = sessionStore.current();
        if (!sessionStore.isCurrent(origin)) {
            actionError.setValue(new Event<>(AppError.sessionExpired()));
            return;
        }
        RequestHandle[] holder = new RequestHandle[1];
        holder[0] = repository.markRead(notificationId, result -> {
            actionHandles.remove(holder[0]);
            if (!sessionStore.isCurrent(origin)) {
                actionError.setValue(new Event<>(AppError.sessionExpired()));
                return;
            }
            if (result.getStatus() == Resource.Status.SUCCESS && result.getData() != null) {
                NotificationDto updated = result.getData();
                for (int i = 0; i < items.size(); i++) {
                    if (notificationId.equals(items.get(i).notificationId)) {
                        if (items.get(i).readAt == null && updated.readAt != null && currentUnread > 0) {
                            currentUnread--;
                        }
                        items.set(i, updated);
                        break;
                    }
                }
                emitState(null);
            } else if (result.getError() != null && Integer.valueOf(404).equals(result.getError().httpStatus)) {
                removeLocalItem(notificationId);
                emitState(null);
            } else if (result.getError() != null) {
                actionError.setValue(new Event<>(result.getError()));
            }
        });
        actionHandles.add(holder[0]);
    }

    /** Authenticated lookup used by a push tap; 404/errors are reported and the caller stays in the inbox. */
    public void openDetail(String notificationId) {
        if (notificationId == null) return;
        SessionSnapshot origin = sessionStore.current();
        if (!sessionStore.isCurrent(origin)) {
            detailEvent.setValue(new Event<>(Resource.error(AppError.sessionExpired(), null)));
            return;
        }
        RequestHandle[] holder = new RequestHandle[1];
        holder[0] = repository.detail(notificationId, result -> {
            actionHandles.remove(holder[0]);
            detailEvent.setValue(new Event<>(sessionStore.isCurrent(origin) ? result
                    : Resource.error(AppError.sessionExpired(), null)));
        });
        actionHandles.add(holder[0]);
    }

    public void markAllRead() {
        if (snapshotAt == null) return;
        SessionSnapshot origin = sessionStore.current();
        if (!sessionStore.isCurrent(origin)) {
            readAllEvent.setValue(new Event<>(Resource.error(AppError.sessionExpired(), null)));
            return;
        }
        final String through = snapshotAt;
        readAllHandle.cancel();
        readAllHandle = repository.readAll(through, result -> {
            if (!sessionStore.isCurrent(origin)) {
                readAllEvent.setValue(new Event<>(Resource.error(AppError.sessionExpired(), null)));
                return;
            }
            if (result.getStatus() == Resource.Status.SUCCESS && result.getData() != null) {
                NotificationReadAllResponse data = result.getData();
                currentUnread = data.unreadCount;
                lastReadAllThrough = through;
                readAllEvent.setValue(new Event<>(result));
                refresh();
            } else {
                readAllEvent.setValue(new Event<>(result));
            }
        });
    }

    public void delete(String notificationId) {
        if (notificationId == null) return;
        SessionSnapshot origin = sessionStore.current();
        if (!sessionStore.isCurrent(origin)) {
            deleteEvent.setValue(new Event<>(Resource.error(AppError.sessionExpired(), null)));
            return;
        }
        RequestHandle[] holder = new RequestHandle[1];
        holder[0] = repository.delete(notificationId, result -> {
            actionHandles.remove(holder[0]);
            if (!sessionStore.isCurrent(origin)) {
                deleteEvent.setValue(new Event<>(Resource.error(AppError.sessionExpired(), null)));
                return;
            }
            if (result.getStatus() == Resource.Status.SUCCESS
                    || (result.getError() != null && Integer.valueOf(404).equals(result.getError().httpStatus))) {
                removeLocalItem(notificationId);
                emitState(null);
                deleteEvent.setValue(new Event<>(Resource.success(notificationId)));
            } else {
                deleteEvent.setValue(new Event<>(Resource.error(result.getError(), notificationId)));
            }
        });
        actionHandles.add(holder[0]);
    }

    private void appendUniqueItems(List<NotificationDto> incoming) {
        if (incoming == null || incoming.isEmpty()) return;
        Set<String> seenIds = new HashSet<>();
        for (NotificationDto existing : items) {
            if (existing != null && existing.notificationId != null) {
                seenIds.add(existing.notificationId);
            }
        }
        for (NotificationDto dto : incoming) {
            if (dto == null) continue;
            if (dto.notificationId == null || seenIds.add(dto.notificationId)) {
                items.add(dto);
            }
        }
    }

    private void removeLocalItem(String notificationId) {
        for (int i = 0; i < items.size(); i++) {
            NotificationDto dto = items.get(i);
            if (notificationId.equals(dto.notificationId)) {
                if (dto.readAt == null && currentUnread > 0) currentUnread--;
                items.remove(i);
                break;
            }
        }
    }

    private void emitState(AppError error) {
        inbox.setValue(new InboxState(
                new ArrayList<>(items),
                currentPage,
                totalPages,
                currentUnread,
                snapshotAt,
                loading,
                loadingMore,
                error));
    }

    @Override
    protected void onCleared() {
        listHandle.cancel();
        countHandle.cancel();
        readAllHandle.cancel();
        for (RequestHandle handle : actionHandles) {
            if (handle != null) handle.cancel();
        }
        actionHandles.clear();
    }
}
