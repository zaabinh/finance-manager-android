package com.example.fintrack.app.notification.adapter;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.example.fintrack.R;
import com.example.fintrack.databinding.ItemNotificationBinding;
import com.example.fintrack.app.notification.model.NotificationItem;

import java.util.ArrayList;
import java.util.List;

public class NotificationAdapter extends RecyclerView.Adapter<NotificationAdapter.ViewHolder> {

    public interface OnNotificationClickListener {
        void onNotificationClick(NotificationItem item);
    }

    public interface OnNotificationLongClickListener {
        void onNotificationLongClick(NotificationItem item);
    }

    private final List<NotificationItem> list = new ArrayList<>();
    private final OnNotificationClickListener listener;
    private final OnNotificationLongClickListener longClickListener;

    public NotificationAdapter(OnNotificationClickListener listener) {
        this(listener, null);
    }

    public NotificationAdapter(OnNotificationClickListener listener, OnNotificationLongClickListener longClickListener) {
        this.listener = listener;
        this.longClickListener = longClickListener;
    }

    public void setNotifications(List<NotificationItem> items) {
        final List<NotificationItem> oldList = new ArrayList<>(list);
        final List<NotificationItem> newList = items != null ? new ArrayList<>(items) : new ArrayList<>();
        androidx.recyclerview.widget.DiffUtil.DiffResult diff = androidx.recyclerview.widget.DiffUtil.calculateDiff(
                new androidx.recyclerview.widget.DiffUtil.Callback() {
                    @Override public int getOldListSize() { return oldList.size(); }
                    @Override public int getNewListSize() { return newList.size(); }
                    @Override public boolean areItemsTheSame(int oldPos, int newPos) {
                        return java.util.Objects.equals(oldList.get(oldPos).getId(), newList.get(newPos).getId());
                    }
                    @Override public boolean areContentsTheSame(int oldPos, int newPos) {
                        NotificationItem o = oldList.get(oldPos);
                        NotificationItem n = newList.get(newPos);
                        return o.isRead() == n.isRead()
                                && o.getIconResId() == n.getIconResId()
                                && java.util.Objects.equals(o.getTitle(), n.getTitle())
                                && java.util.Objects.equals(o.getBody(), n.getBody())
                                && java.util.Objects.equals(o.getTime(), n.getTime())
                                && java.util.Objects.equals(o.getAmount(), n.getAmount())
                                && java.util.Objects.equals(o.getType(), n.getType());
                    }
                });
        list.clear();
        list.addAll(newList);
        diff.dispatchUpdatesTo(this);
    }

    public List<NotificationItem> getNotifications() {
        return list;
    }

    /** Normalizes newlines/extra spaces so the list card shows a compact 1-2 line preview with ellipsis. */
    public static String previewBody(String body) {
        if (body == null) return null;
        String collapsed = body.trim().replaceAll("\\s+", " ");
        return collapsed.isEmpty() ? null : collapsed;
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new ViewHolder(ItemNotificationBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        holder.bind(list.get(position), listener, longClickListener);
    }

    @Override
    public int getItemCount() {
        return list.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        private final FrameLayout flNotifIconBg;
        private final ImageView ivNotifIcon;
        private final TextView tvNotifTitle;
        private final TextView tvNotifBody;
        private final TextView tvNotifTime;
        private final TextView tvNotifAmount;

        ViewHolder(@NonNull ItemNotificationBinding binding) {
            super(binding.getRoot());
            flNotifIconBg = binding.flNotifIconBg;
            ivNotifIcon = binding.ivNotifIcon;
            tvNotifTitle = binding.tvNotifTitle;
            tvNotifBody = binding.tvNotifBody;
            tvNotifTime = binding.tvNotifTime;
            tvNotifAmount = binding.tvNotifAmount;
        }

        public void bind(NotificationItem item, OnNotificationClickListener listener,
                         OnNotificationLongClickListener longClickListener) {
            tvNotifTitle.setText(item.getTitle());
            tvNotifTime.setText(item.getTime());

            String preview = previewBody(item.getBody());
            if (preview != null) {
                tvNotifBody.setVisibility(View.VISIBLE);
                tvNotifBody.setText(preview);
            } else {
                tvNotifBody.setVisibility(View.GONE);
            }

            if (item.getAmount() != null && !item.getAmount().isEmpty()) {
                tvNotifAmount.setVisibility(View.VISIBLE);
                tvNotifAmount.setText(item.getAmount());
            } else {
                tvNotifAmount.setVisibility(View.GONE);
            }

            if (item.getIconResId() != 0) {
                ivNotifIcon.setImageResource(item.getIconResId());
            }
            String type = item.getType();
            int tintRes = R.color.status_error;
            if ("DAILY_REMINDER".equals(type)) tintRes = R.color.color_brand_fg;
            else if ("BUDGET_WARNING".equals(type)) tintRes = R.color.status_warning;
            ivNotifIcon.setColorFilter(ContextCompat.getColor(itemView.getContext(), tintRes));

            // Hiệu ứng mờ nhẹ cho thông báo đã đọc
            itemView.setAlpha(item.isRead() ? 0.65f : 1.0f);

            itemView.setOnClickListener(v -> {
                if (listener != null) {
                    listener.onNotificationClick(item);
                }
            });

            itemView.setOnLongClickListener(v -> {
                if (longClickListener != null) {
                    longClickListener.onNotificationLongClick(item);
                    return true;
                }
                return false;
            });
        }
    }
}
