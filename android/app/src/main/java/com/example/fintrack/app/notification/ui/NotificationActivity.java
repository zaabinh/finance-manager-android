package com.example.fintrack.app.notification.ui;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.example.fintrack.BuildConfig;
import com.example.fintrack.R;
import com.example.fintrack.app.FintrackApplication;
import com.example.fintrack.app.core.error.AppError;
import com.example.fintrack.app.core.network.ErrorMapper;
import com.example.fintrack.app.core.network.Resource;
import com.example.fintrack.app.core.ui.SessionExpiry;
import com.example.fintrack.app.core.session.SessionSnapshot;
import com.example.fintrack.app.core.session.SessionStore;
import com.example.fintrack.app.finance.ui.FinanceUi;
import com.example.fintrack.app.notification.adapter.NotificationAdapter;
import com.example.fintrack.app.notification.model.NotificationItem;
import com.example.fintrack.app.notification.provider.NotificationProvider;
import com.example.fintrack.app.notification.remote.NotificationDto;
import com.example.fintrack.app.notification.system.DailyReminderScheduler;
import com.example.fintrack.app.notification.system.NotificationTraySync;
import com.example.fintrack.app.notification.system.SystemNotificationHelper;
import com.example.fintrack.app.notification.util.NotificationTargetNavigator;
import com.example.fintrack.app.notification.util.NotificationTimeFormatter;
import com.example.fintrack.app.notification.viewmodel.NotificationViewModel;
import com.example.fintrack.app.settings.ui.SettingNotificationActivity;
import com.example.fintrack.app.user.viewmodel.UserViewModel;
import com.example.fintrack.databinding.ActivityNotificationBinding;
import com.example.fintrack.databinding.SheetNotificationDetailBinding;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.ArrayList;
import java.util.List;
import java.util.TimeZone;

public class NotificationActivity extends AppCompatActivity {
    /** Only the id travels in the push tap intent; the target is fetched with the authenticated API. */
    public static final String EXTRA_PUSH_NOTIFICATION_ID = "push_notification_id";

    private ActivityNotificationBinding binding;
    private NotificationAdapter todayAdapter;
    private NotificationAdapter yesterdayAdapter;
    private NotificationAdapter earlierAdapter;
    // Mock flavor uses DemoNotificationProvider; real flavors use NotificationViewModel.
    private NotificationProvider provider;
    private NotificationViewModel viewModel;
    private UserViewModel userViewModel;
    private SessionStore sessionStore;
    private SessionSnapshot origin;
    private String userTimeZone = TimeZone.getDefault().getID();
    private BottomSheetDialog detailDialog;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityNotificationBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        com.example.fintrack.app.finance.ui.FinanceUi.insets(findViewById(android.R.id.content));

        sessionStore = FintrackApplication.container(this).sessionStore();
        origin = sessionStore.current();
        if (SessionExpiry.redirectIfEnded(this, origin)) return;

        setupRecyclerViews();
        setupListeners();

        if (BuildConfig.USE_MOCK) {
            provider = FintrackApplication.container(this).notificationProvider();
            if (provider == null) showNotConnected();
            else loadMockNotifications();
        } else {
            ViewModelProvider.Factory factory = FintrackApplication.container(this).viewModelFactory();
            viewModel = new ViewModelProvider(this, factory).get(NotificationViewModel.class);
            userViewModel = new ViewModelProvider(this, factory).get(UserViewModel.class);
            observeRemote();
            FintrackApplication.container(this).pushNotifications().changes().observe(this, pushedSession -> {
                if (pushedSession != null && pushedSession.generation == origin.generation && sessionStore.isCurrent(origin)) {
                    viewModel.refresh();
                }
            });
            observePushOpen();
            String pushId = getIntent().getStringExtra(EXTRA_PUSH_NOTIFICATION_ID);
            getIntent().removeExtra(EXTRA_PUSH_NOTIFICATION_ID); // consume once
            if (savedInstanceState == null && pushId != null) viewModel.openDetail(pushId);
            userViewModel.fetchProfile();
            viewModel.refresh();
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (viewModel != null && intent != null) {
            String pushId = intent.getStringExtra(EXTRA_PUSH_NOTIFICATION_ID);
            intent.removeExtra(EXTRA_PUSH_NOTIFICATION_ID);
            if (pushId != null) viewModel.openDetail(pushId);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (sessionStore != null && SessionExpiry.redirectIfEnded(this, origin)) return;
        if (viewModel != null) viewModel.refresh();
    }

    private void setupRecyclerViews() {
        NotificationAdapter.OnNotificationLongClickListener longClick = this::confirmDelete;

        todayAdapter = new NotificationAdapter(this::onItemClick, longClick);
        binding.rvTodayNotifs.setLayoutManager(new LinearLayoutManager(this));
        binding.rvTodayNotifs.setAdapter(todayAdapter);

        yesterdayAdapter = new NotificationAdapter(this::onItemClick, longClick);
        binding.rvYesterdayNotifs.setLayoutManager(new LinearLayoutManager(this));
        binding.rvYesterdayNotifs.setAdapter(yesterdayAdapter);

        earlierAdapter = new NotificationAdapter(this::onItemClick, longClick);
        binding.rvEarlierNotifs.setLayoutManager(new LinearLayoutManager(this));
        binding.rvEarlierNotifs.setAdapter(earlierAdapter);
    }

    private void observeRemote() {
        userViewModel.getProfileResult().observe(this, res -> {
            if (res != null && res.getStatus() == Resource.Status.SUCCESS && res.getData() != null) {
                String tz = res.getData().getTimeZone();
                if (tz != null && !tz.trim().isEmpty()) {
                    userTimeZone = tz.trim();
                    DailyReminderScheduler.updateTimeZone(this, origin.userId, userTimeZone);
                    NotificationViewModel.InboxState current = viewModel.inbox().getValue();
                    if (current != null && !current.items.isEmpty()) renderRemoteState(current);
                }
            }
        });

        viewModel.inbox().observe(this, this::renderRemoteState);

        viewModel.readAllEvent().observe(this, event -> {
            Resource<com.example.fintrack.app.notification.remote.NotificationReadAllResponse> res =
                    event == null ? null : event.getContentIfNotHandled();
            if (res == null) return;
            if (res.getStatus() == Resource.Status.SUCCESS) {
                cancelTrayNotificationsInSnapshot(viewModel.getLastReadAllThrough());
                Toast.makeText(this, R.string.notification_all_marked_read, Toast.LENGTH_SHORT).show();
            } else if (res.getStatus() == Resource.Status.ERROR) {
                handleRemoteError(res.getError());
            }
        });

        viewModel.deleteEvent().observe(this, event -> {
            Resource<String> res = event == null ? null : event.getContentIfNotHandled();
            if (res == null) return;
            if (res.getStatus() == Resource.Status.SUCCESS) {
                SystemNotificationHelper.cancelNotification(this, res.getData());
                Toast.makeText(this, R.string.notification_deleted, Toast.LENGTH_SHORT).show();
            } else if (res.getStatus() == Resource.Status.ERROR) {
                handleRemoteError(res.getError());
            }
        });

        viewModel.actionError().observe(this, event -> {
            AppError error = event == null ? null : event.getContentIfNotHandled();
            if (error != null) handleRemoteError(error);
        });
    }

    private void observePushOpen() {
        viewModel.detailEvent().observe(this, event -> {
            Resource<NotificationDto> res = event == null ? null : event.getContentIfNotHandled();
            if (res == null) return;
            if (res.getStatus() == Resource.Status.ERROR) { handleRemoteError(res.getError()); return; }
            NotificationDto dto = res.getData();
            if (res.getStatus() != Resource.Status.SUCCESS || dto == null || !sessionStore.isCurrent(origin)) return;
            if (dto.readAt == null) {
                viewModel.markRead(dto.notificationId);
                SystemNotificationHelper.cancelNotification(this, dto.notificationId);
            }
            Intent targetIntent = NotificationTargetNavigator.intentFor(this, dto.target);
            if (targetIntent != null) {
                startActivity(targetIntent);
            } else {
                showNotificationDetail(toNotificationItem(dto, System.currentTimeMillis()));
            }
        });
    }

    private void renderRemoteState(NotificationViewModel.InboxState state) {
        if (state == null) return;
        binding.progressNotifications.setVisibility(
                state.loading && state.items.isEmpty() ? View.VISIBLE : View.GONE);

        if (state.error != null) {
            if (isUnauthorized(state.error)) {
                SessionExpiry.redirectIfEnded(this, origin);
                return;
            }
            if (state.items.isEmpty()) {
                binding.tvEmptyTitle.setText(R.string.notification_title);
                binding.tvEmptyBody.setText(ErrorMapper.text(this, state.error));
                binding.btnRetry.setVisibility(View.VISIBLE);
                showPopulatedState(false);
                return;
            } else {
                Toast.makeText(this, ErrorMapper.text(this, state.error), Toast.LENGTH_SHORT).show();
            }
        }

        if (state.loading && state.items.isEmpty()) {
            binding.layoutPopulatedState.setVisibility(View.GONE);
            binding.layoutEmptyState.setVisibility(View.GONE);
            binding.btnMarkAllRead.setVisibility(View.GONE);
            return;
        }

        binding.btnRetry.setVisibility(View.GONE);
        NotificationTraySync.syncUnread(this, origin.userId, state.items, userTimeZone);
        long nowMillis = System.currentTimeMillis();
        List<NotificationItem> today = new ArrayList<>();
        List<NotificationItem> yesterday = new ArrayList<>();
        List<NotificationItem> earlier = new ArrayList<>();

        for (NotificationDto dto : state.items) {
            long createdMillis = NotificationTimeFormatter.parseUtcMillis(dto.createdAt);
            NotificationTimeFormatter.Bucket bucket =
                    NotificationTimeFormatter.bucket(createdMillis, nowMillis, userTimeZone);
            NotificationItem item = toNotificationItem(dto, nowMillis);

            if (bucket == NotificationTimeFormatter.Bucket.TODAY) today.add(item);
            else if (bucket == NotificationTimeFormatter.Bucket.YESTERDAY) yesterday.add(item);
            else earlier.add(item);
        }

        applySections(today, yesterday, earlier);
        binding.btnLoadMore.setVisibility(state.hasMore() ? View.VISIBLE : View.GONE);
        binding.btnLoadMore.setEnabled(!state.loadingMore);
    }

    private NotificationItem toNotificationItem(NotificationDto dto, long nowMillis) {
        long createdMillis = NotificationTimeFormatter.parseUtcMillis(dto.createdAt);
        NotificationTimeFormatter.Bucket bucket =
                NotificationTimeFormatter.bucket(createdMillis, nowMillis, userTimeZone);
        String timeText = NotificationTimeFormatter.formatTime(createdMillis, nowMillis, userTimeZone);
        String amountText = dto.amountMinor != null ? FinanceUi.money(dto.amountMinor) : null;
        int iconRes = "DAILY_REMINDER".equals(dto.type) ? R.drawable.ic_transactions : R.drawable.ic_receipt;
        String section = bucket == NotificationTimeFormatter.Bucket.TODAY
                ? getString(R.string.section_today)
                : bucket == NotificationTimeFormatter.Bucket.YESTERDAY
                ? getString(R.string.section_yesterday)
                : getString(R.string.section_earlier);

        return new NotificationItem(
                dto.notificationId,
                dto.type,
                dto.title,
                dto.body,
                timeText,
                amountText,
                section,
                iconRes,
                dto.readAt != null,
                dto.target);
    }

    private void onItemClick(NotificationItem item) {
        if (provider != null) {
            provider.markRead(item.getId());
            SystemNotificationHelper.cancelNotification(this, item.getId());
            loadMockNotifications();
            Intent targetIntent = NotificationTargetNavigator.intentFor(this, item.getTarget());
            if (targetIntent != null) startActivity(targetIntent);
            else showNotificationDetail(item);
            return;
        }
        if (viewModel != null) {
            if (!item.isRead()) {
                viewModel.markRead(item.getId());
                SystemNotificationHelper.cancelNotification(this, item.getId());
            }
            Intent targetIntent = NotificationTargetNavigator.intentFor(this, item.getTarget());
            if (targetIntent != null) startActivity(targetIntent);
            else showNotificationDetail(item);
        }
    }

    private void showNotificationDetail(NotificationItem item) {
        if (item == null || isFinishing() || isDestroyed()) return;
        if (detailDialog != null && detailDialog.isShowing()) {
            detailDialog.dismiss();
        }
        SheetNotificationDetailBinding sheet = SheetNotificationDetailBinding.inflate(getLayoutInflater());
        sheet.tvDetailTitle.setText(item.getTitle());

        String time = item.getTime();
        if (time != null && !time.trim().isEmpty()) {
            sheet.tvDetailTime.setVisibility(View.VISIBLE);
            sheet.tvDetailTime.setText(time);
        } else {
            sheet.tvDetailTime.setVisibility(View.GONE);
        }

        String amount = item.getAmount();
        if (amount != null && !amount.trim().isEmpty()) {
            sheet.tvDetailAmount.setVisibility(View.VISIBLE);
            sheet.tvDetailAmount.setText(amount);
        } else {
            sheet.tvDetailAmount.setVisibility(View.GONE);
        }

        String body = item.getBody();
        if (body != null && !body.trim().isEmpty()) {
            sheet.tvDetailBody.setText(body.trim());
        } else {
            sheet.tvDetailBody.setText(item.getTitle());
        }

        if (item.getIconResId() != 0) {
            sheet.ivDetailIcon.setImageResource(item.getIconResId());
        }
        String type = item.getType();
        int tintRes = R.color.status_error;
        if ("DAILY_REMINDER".equals(type)) tintRes = R.color.color_brand_fg;
        else if ("BUDGET_WARNING".equals(type)) tintRes = R.color.status_warning;
        sheet.ivDetailIcon.setColorFilter(ContextCompat.getColor(this, tintRes));

        BottomSheetDialog dialog = new BottomSheetDialog(this);
        dialog.setContentView(sheet.getRoot());
        sheet.btnDetailClose.setOnClickListener(v -> dialog.dismiss());
        sheet.btnDetailDone.setOnClickListener(v -> dialog.dismiss());
        detailDialog = dialog;
        dialog.show();
    }

    private void confirmDelete(NotificationItem item) {
        if (item == null || (viewModel == null && provider == null)) return;
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.notification_delete_title)
                .setMessage(R.string.notification_delete_message)
                .setNegativeButton(R.string.btn_cancel, null)
                .setPositiveButton(R.string.btn_delete, (d, w) -> {
                    if (provider != null) {
                        provider.delete(item.getId());
                        SystemNotificationHelper.cancelNotification(this, item.getId());
                        loadMockNotifications();
                        Toast.makeText(this, R.string.notification_deleted, Toast.LENGTH_SHORT).show();
                    } else if (viewModel != null) {
                        viewModel.delete(item.getId());
                    }
                })
                .show();
    }

    private void loadMockNotifications() {
        List<NotificationItem> today = new ArrayList<>();
        List<NotificationItem> yesterday = new ArrayList<>();
        String todayLabel = getString(R.string.section_today);
        for (NotificationItem item : provider.notifications())
            (todayLabel.equals(item.getSection()) ? today : yesterday).add(item);

        applySections(today, yesterday, new ArrayList<>());
        binding.btnLoadMore.setVisibility(View.GONE);
    }

    private void applySections(List<NotificationItem> today, List<NotificationItem> yesterday, List<NotificationItem> earlier) {
        todayAdapter.setNotifications(today);
        yesterdayAdapter.setNotifications(yesterday);
        earlierAdapter.setNotifications(earlier);

        binding.tvTodayHeader.setVisibility(today.isEmpty() ? View.GONE : View.VISIBLE);
        binding.rvTodayNotifs.setVisibility(today.isEmpty() ? View.GONE : View.VISIBLE);
        binding.tvYesterdayHeader.setVisibility(yesterday.isEmpty() ? View.GONE : View.VISIBLE);
        binding.rvYesterdayNotifs.setVisibility(yesterday.isEmpty() ? View.GONE : View.VISIBLE);
        binding.tvEarlierHeader.setVisibility(earlier.isEmpty() ? View.GONE : View.VISIBLE);
        binding.rvEarlierNotifs.setVisibility(earlier.isEmpty() ? View.GONE : View.VISIBLE);

        boolean hasNotifs = !today.isEmpty() || !yesterday.isEmpty() || !earlier.isEmpty();
        if (!hasNotifs) {
            binding.tvEmptyTitle.setText(R.string.no_notifications_title);
            binding.tvEmptyBody.setText(R.string.no_notifications_desc);
        }
        showPopulatedState(hasNotifs);
    }

    /** Real flavors when no notification source is connected. */
    private void showNotConnected() {
        binding.tvEmptyTitle.setText(R.string.notification_not_connected_title);
        binding.tvEmptyBody.setText(R.string.notification_not_connected_body);
        showPopulatedState(false);
    }

    private void showPopulatedState(boolean isPopulated) {
        binding.layoutPopulatedState.setVisibility(isPopulated ? View.VISIBLE : View.GONE);
        binding.layoutEmptyState.setVisibility(isPopulated ? View.GONE : View.VISIBLE);
        binding.btnMarkAllRead.setVisibility(isPopulated ? View.VISIBLE : View.GONE);
    }

    private void cancelTrayNotificationsInSnapshot(String throughSnapshotAt) {
        NotificationViewModel.InboxState state = viewModel != null ? viewModel.inbox().getValue() : null;
        if (state == null || state.items == null) return;
        String effectiveThrough = throughSnapshotAt != null ? throughSnapshotAt : state.snapshotAt;
        long throughMillis = NotificationTimeFormatter.parseUtcMillis(effectiveThrough);
        for (NotificationDto dto : state.items) {
            if (dto == null || dto.notificationId == null) continue;
            if (throughMillis < 0) {
                SystemNotificationHelper.cancelNotification(this, dto.notificationId);
            } else {
                long createdMillis = NotificationTimeFormatter.parseUtcMillis(dto.createdAt);
                if (createdMillis < 0 || createdMillis <= throughMillis) {
                    SystemNotificationHelper.cancelNotification(this, dto.notificationId);
                }
            }
        }
    }

    private void handleRemoteError(AppError error) {
        if (error == null) return;
        if (isUnauthorized(error)) {
            SessionExpiry.redirectIfEnded(this, origin);
            return;
        }
        Toast.makeText(this, ErrorMapper.text(this, error), Toast.LENGTH_SHORT).show();
    }

    private static boolean isUnauthorized(AppError error) {
        return error.category == AppError.Category.HTTP && Integer.valueOf(401).equals(error.httpStatus);
    }

    private void setupListeners() {
        binding.btnBack.setOnClickListener(v -> finish());

        binding.btnMarkAllRead.setOnClickListener(v -> {
            if (provider != null) {
                provider.markAllRead();
                loadMockNotifications();
                Toast.makeText(this, R.string.notification_all_marked_read, Toast.LENGTH_SHORT).show();
            } else if (viewModel != null) {
                viewModel.markAllRead();
            }
        });

        binding.btnLoadMore.setOnClickListener(v -> {
            if (viewModel != null) viewModel.loadNextPage();
        });

        binding.btnRetry.setOnClickListener(v -> {
            if (viewModel != null) viewModel.refresh();
        });

        binding.btnOpenSettings.setOnClickListener(v ->
                startActivity(new Intent(this, SettingNotificationActivity.class)));
    }

    @Override
    protected void onDestroy() {
        if (detailDialog != null && detailDialog.isShowing()) {
            detailDialog.dismiss();
        }
        detailDialog = null;
        super.onDestroy();
    }
}
