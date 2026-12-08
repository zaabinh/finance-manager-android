package com.example.fintrack.app.core.ui;

import com.example.fintrack.app.finance.domain.Category;
import com.example.fintrack.app.finance.domain.FinanceBook;
import com.example.fintrack.app.finance.domain.TransactionType;
import com.example.fintrack.app.finance.domain.Wallet;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.RecyclerView;
import com.example.fintrack.R;
import com.example.fintrack.app.category.model.CategoryIcons;
import com.example.fintrack.app.finance.ui.FinanceUi;
import com.example.fintrack.app.wallet.ui.WalletTypes;
import com.example.fintrack.databinding.ItemPickerOptionBinding;
import com.example.fintrack.databinding.SheetPickerBinding;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Sheet/Container (Figma 629:2895) option picker for wallets and categories. */
public final class PickerSheet {
    private PickerSheet() { }

    public static final class Option {
        public final String id, label, subtitle;
        @DrawableRes public final int icon;
        /** #RRGGBB tint for the icon, or null for the default secondary colour. */
        public final String colorHex;
        public Option(String id, String label, int icon) { this(id, label, icon, null, null); }
        public Option(String id, String label, int icon, String colorHex) { this(id, label, icon, colorHex, null); }
        public Option(String id, String label, int icon, String colorHex, String subtitle) {
            this.id = id; this.label = label; this.icon = icon; this.colorHex = colorHex; this.subtitle = subtitle;
        }
    }

    /** Active wallets, minus excludeId (e.g. the other side of a transfer). */
    public static List<Option> wallets(List<Wallet> all, String excludeId) {
        return wallets(null, all, excludeId, null);
    }

    /** Active wallets with type + current balance subtitles when book/context are provided. */
    public static List<Option> wallets(Context context, List<Wallet> all, String excludeId, FinanceBook book) {
        return wallets(context, all, excludeId, book, true);
    }

    /** Wallets filtered optionally by active status, with type + current balance subtitles. */
    public static List<Option> wallets(Context context, List<Wallet> all, String excludeId, FinanceBook book, boolean activeOnly) {
        List<Option> out = new ArrayList<>();
        for (Wallet w : all) {
            if ((activeOnly && w.archivedAt != null) || w.id.equals(excludeId)) continue;
            String label = w.name + (w.archivedAt != null && context != null ? context.getString(R.string.wallet_archived_suffix) : "");
            String subtitle = null;
            if (book != null && context != null) {
                subtitle = context.getString(WalletTypes.label(w.walletType)) + " · " + FinanceUi.money(book.balance(w.id));
            }
            out.add(new Option(w.id, label, WalletTypes.icon(w.walletType), null, subtitle));
        }
        return out;
    }

    /** Active categories of exactly the given type. */
    public static List<Option> categories(List<Category> all, TransactionType type) {
        return categories(null, all, type, true);
    }

    /** Categories of the given type, optionally including archived items (e.g., for history filtering). */
    public static List<Option> categories(Context context, List<Category> all, TransactionType type, boolean activeOnly) {
        List<Option> out = new ArrayList<>();
        for (Category c : all) {
            if ((!activeOnly || c.archivedAt == null) && (type == null || c.type == type)) {
                String label = c.name + (c.archivedAt != null && context != null ? context.getString(R.string.wallet_archived_suffix) : "");
                out.add(new Option(c.id, label, CategoryIcons.resource(c.iconKey), CategoryIcons.color(c.colorHex, c.type)));
            }
        }
        return out;
    }

    /** The current selection only counts when it is one of the offered options. */
    public static String initialSelection(List<Option> options, String selectedId) {
        for (Option o : options) if (o.id.equals(selectedId)) return selectedId;
        return null;
    }

    /** Explicit-confirm picker (select option, then tap Confirm). */
    public static BottomSheetDialog show(AppCompatActivity host, @StringRes int title, List<Option> options, String selectedId,
            @StringRes int addNewText, Runnable addNew, Consumer<String> confirmed) {
        return showInternal(host, title, options, selectedId, addNewText, addNew, confirmed, false);
    }

    /** 1-tap instant picker: tapping an option immediately selects it and dismisses the sheet. */
    public static BottomSheetDialog showInstant(AppCompatActivity host, @StringRes int title, List<Option> options, String selectedId,
            @StringRes int addNewText, Runnable addNew, Consumer<String> confirmed) {
        return showInternal(host, title, options, selectedId, addNewText, addNew, confirmed, true);
    }

    private static BottomSheetDialog showInternal(AppCompatActivity host, @StringRes int title, List<Option> options, String selectedId,
            @StringRes int addNewText, Runnable addNew, Consumer<String> confirmed, boolean instant) {
        SheetPickerBinding binding = SheetPickerBinding.inflate(LayoutInflater.from(host));
        binding.tvPickerTitle.setText(title);
        View confirm = binding.btnPickerConfirm;
        View confirmContainer = (View) confirm.getParent();
        String[] selection = {initialSelection(options, selectedId)};
        confirm.setEnabled(selection[0] != null);
        if (instant && confirmContainer != null) {
            confirmContainer.setVisibility(View.GONE);
        }
        RecyclerView list = binding.rvPickerOptions;
        // Cap the list so the confirm button stays on screen; the list scrolls inside.
        int max = host.getResources().getDisplayMetrics().heightPixels / 2;
        int rows = options.size() * host.getResources().getDimensionPixelSize(R.dimen.selector_min_height);
        if (rows > max) list.getLayoutParams().height = max;
        BottomSheetDialog dialog = SheetDialog.show(host, binding.getRoot());
        list.setAdapter(new Adapter(options, selection, () -> {
            confirm.setEnabled(selection[0] != null);
            if (instant && selection[0] != null) {
                dialog.dismiss();
                confirmed.accept(selection[0]);
            }
        }));
        binding.btnPickerClose.setOnClickListener(v -> dialog.dismiss());
        confirm.setOnClickListener(v -> { dialog.dismiss(); if (selection[0] != null) confirmed.accept(selection[0]); });
        TextView add = binding.btnPickerAddNew;
        if (addNewText != 0 && addNew != null) {
            add.setText(addNewText); add.setVisibility(View.VISIBLE);
            add.setOnClickListener(v -> { dialog.dismiss(); addNew.run(); });
        }
        return dialog;
    }

    private static final class Adapter extends RecyclerView.Adapter<Adapter.Holder> {
        private final List<Option> options; private final String[] selection; private final Runnable changed;
        Adapter(List<Option> options, String[] selection, Runnable changed) {
            this.options = options; this.selection = selection; this.changed = changed;
        }
        @NonNull @Override public Holder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            return new Holder(ItemPickerOptionBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
        }
        @Override public void onBindViewHolder(@NonNull Holder h, int position) {
            Option o = options.get(position);
            h.label.setText(o.label);
            if (o.subtitle != null && !o.subtitle.isEmpty()) {
                h.subtitle.setText(o.subtitle);
                h.subtitle.setVisibility(View.VISIBLE);
            } else {
                h.subtitle.setVisibility(View.GONE);
            }
            h.icon.setImageResource(o.icon);
            if (o.colorHex != null) {
                h.icon.setImageTintList(android.content.res.ColorStateList.valueOf(android.graphics.Color.parseColor(o.colorHex)));
            } else {
                h.icon.setImageTintList(android.content.res.ColorStateList.valueOf(
                        androidx.core.content.ContextCompat.getColor(h.itemView.getContext(), R.color.text_secondary)));
            }
            h.itemView.setSelected(o.id.equals(selection[0]));
            h.itemView.setOnClickListener(v -> {
                String previous = selection[0];
                if (o.id.equals(previous)) {
                    changed.run();
                    return;
                }
                selection[0] = o.id;
                for (int i = 0; i < options.size(); i++) {
                    String id = options.get(i).id;
                    if (id.equals(previous) || id.equals(o.id)) {
                        notifyItemChanged(i);
                    }
                }
                changed.run();
            });
        }
        @Override public int getItemCount() { return options.size(); }
        static final class Holder extends RecyclerView.ViewHolder {
            final TextView label, subtitle; final ImageView icon;
            Holder(ItemPickerOptionBinding b) {
                super(b.getRoot());
                label = b.tvOptionLabel;
                subtitle = b.tvOptionSubtitle;
                icon = b.ivOptionIcon;
            }
        }
    }
}
