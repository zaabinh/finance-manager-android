package com.example.fintrack.app.transaction.ui;

import com.example.fintrack.app.finance.domain.Category;
import com.example.fintrack.app.finance.domain.FinanceBook;
import com.example.fintrack.app.finance.domain.FinanceFailure;
import com.example.fintrack.app.finance.domain.Transaction;
import com.example.fintrack.app.finance.domain.TransactionType;
import com.example.fintrack.app.finance.domain.Wallet;
import com.example.fintrack.app.finance.domain.WalletType;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.lifecycle.ViewModelProvider;
import com.example.fintrack.R;
import com.example.fintrack.app.FintrackApplication;
import com.example.fintrack.app.core.network.Resource;
import com.example.fintrack.app.core.ui.PickerSheet;
import com.example.fintrack.app.finance.data.FinanceAction;
import com.example.fintrack.app.finance.ui.FinanceActivity;
import com.example.fintrack.app.finance.ui.FinanceUi;
import com.example.fintrack.app.finance.ui.FinanceViewModel;
import com.example.fintrack.app.ocr.ui.OcrCameraActivity;
import com.example.fintrack.app.ocr.ui.OcrTempFiles;
import com.example.fintrack.app.transaction.domain.TransactionParser;
import com.example.fintrack.app.transaction.viewmodel.TransactionReceiptViewModel;
import com.example.fintrack.databinding.ActivityTransactionReviewBinding;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Màn hình xem lại kết quả trích xuất thông tin hóa đơn từ OCR (số tiền, cửa hàng, ngày tháng, danh mục, ghi chú).
 */
public final class TransactionReviewActivity extends FinanceActivity {
    private static final String STATE_ID = "id", STATE_REQUEST_ID = "requestId", STATE_CATEGORY = "category", STATE_WALLET = "wallet",
            STATE_PAYEE = "payee", STATE_DATE = "date", STATE_NOTE = "note", STATE_APPLIED = "applied",
            STATE_OCR_DATE = "ocrDate", STATE_OCR_CATEGORY = "ocrCategory", STATE_OCR_WALLET = "ocrWallet",
            STATE_WALLET_CONFIRMED = "walletConfirmed", STATE_ITEM_COUNT = "itemCount";

    /** Receipt image URIs (strings); one screen reviews the image at EXTRA_INDEX, then opens the next. */
    public static final String EXTRA_IMAGES = "images", EXTRA_INDEX = "index";
    private ArrayList<String> images;
    private int index;
    private String id = UUID.randomUUID().toString(), requestId = UUID.randomUUID().toString(),
            category, wallet, payee = "", note = "", ocrCategory, ocrWalletHint;
    private long date = System.currentTimeMillis();
    private Long ocrDate = null;
    private int itemCount = 0;
    private boolean applied, reading = true, unreadable, walletConfirmed, saving, savedSuccess, batchAdvanced;

    private ActivityTransactionReviewBinding binding;
    @Override protected View contentView() { binding = ActivityTransactionReviewBinding.inflate(getLayoutInflater()); return binding.getRoot(); }

    @Override protected void bind(Bundle saved) {
        binding.toolbarReceiptReview.setNavigationOnClickListener(view -> finish());
        // Gắn bộ hỗ trợ nhập số tiền nhanh
        com.example.fintrack.app.core.ui.MoneyInput.attach(binding.amountInput.etAmount, binding.getRoot().<ChipGroup>findViewById(R.id.chipGroupAmountSuggestions));
        images = getIntent().getStringArrayListExtra(EXTRA_IMAGES);
        index = getIntent().getIntExtra(EXTRA_INDEX, 0);
        if (images == null || index < 0 || index >= images.size()) { finish(); return; }

        if (saved != null) {
            id = saved.getString(STATE_ID);
            requestId = saved.getString(STATE_REQUEST_ID, requestId);
            category = saved.getString(STATE_CATEGORY);
            wallet = saved.getString(STATE_WALLET);
            payee = saved.getString(STATE_PAYEE, "");
            note = saved.getString(STATE_NOTE, "");
            date = saved.getLong(STATE_DATE);
            applied = saved.getBoolean(STATE_APPLIED);
            if (saved.containsKey(STATE_OCR_DATE)) ocrDate = saved.getLong(STATE_OCR_DATE);
            ocrCategory = saved.getString(STATE_OCR_CATEGORY);
            ocrWalletHint = saved.getString(STATE_OCR_WALLET);
            walletConfirmed = saved.getBoolean(STATE_WALLET_CONFIRMED, false);
            itemCount = saved.getInt(STATE_ITEM_COUNT, 0);
        }

        MaterialToolbar toolbar = binding.toolbarReceiptReview;
        toolbar.setTitle(getString(R.string.receipt_review_title_batch, index + 1, images.size()));

        // Hiển thị thumbnail ảnh hóa đơn gốc và hỗ trợ chạm để phóng to
        Uri imageUri = Uri.parse(images.get(index));
        try {
            binding.ivReceiptPreview.setImageURI(imageUri);
            binding.cardReceiptPreview.setOnClickListener(v -> viewReceiptImage(imageUri));
        } catch (Exception ignored) {
            binding.cardReceiptPreview.setVisibility(View.GONE);
        }

        // Menu xem ảnh gốc hóa đơn
        toolbar.getMenu().add(R.string.finance_view_receipt).setOnMenuItemClickListener(item -> {
            viewReceiptImage(imageUri);
            return true;
        });

        binding.amountInput.tvAmountLabel.setText(getString(R.string.receipt_amount_label));
        binding.amountInput.tvAmountSign.setVisibility(View.GONE);
        binding.tvReviewFeedback.setText(getString(R.string.finance_receipt_check));

        binding.amountInput.etAmount.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable s) {
                if (!reading && !unreadable) render();
            }
        });

        // Thiết lập sự kiện chọn danh mục, ví, thời gian, cửa hàng và ghi chú
        binding.fieldCategory.setOnClickListener(view -> chooseCategory());
        binding.fieldWallet.setOnClickListener(view -> chooseWallet());
        binding.fieldDate.setOnClickListener(view -> FinanceUi.dateTime(this, date, value -> { date = value; ocrDate = value; render(); }));
        binding.fieldStore.setOnClickListener(view -> showTextInputDialog(
                R.string.transaction_store_label,
                R.string.transaction_store_label,
                payee,
                160,
                1,
                value -> { payee = value; render(); }
        ));

        binding.fieldNote.setOnClickListener(view -> showTextInputDialog(
                R.string.transaction_note_label,
                R.string.transaction_note_hint,
                note,
                2000,
                4,
                value -> { note = value; render(); }
        ));

        binding.btnConfirmReceipt.setOnClickListener(view -> save());
        binding.btnAddReceipt.setOnClickListener(view -> advanceBatch(false));
        binding.btnAddReceipt.setText(getString(R.string.finance_skip_receipt));

        // Nút quét lại: mở lại màn hình camera OCR
        binding.btnRescan.setOnClickListener(view -> {
            cleanupBatchFrom(index);
            startActivity(new Intent(this, OcrCameraActivity.class));
            finish();
        });

        binding.stateUnreadable.btnStatePrimary.setOnClickListener(view -> {
            cleanupBatchFrom(index);
            startActivity(new Intent(this, OcrCameraActivity.class));
            finish();
        });

        // Nút nhập tay thay thế: chuyển sang form nhập tay với đầy đủ dữ liệu đã nhận diện được
        binding.btnManualEntry.setOnClickListener(view -> {
            Intent intent = new Intent(this, TransactionFormActivity.class);
            long parsedAmt = parseAmountInput();
            if (parsedAmt > 0) intent.putExtra(TransactionFormActivity.EXTRA_AMOUNT, parsedAmt);
            if (!payee.isEmpty()) intent.putExtra(TransactionFormActivity.EXTRA_PAYEE, payee);
            if (!note.isEmpty()) intent.putExtra(TransactionFormActivity.EXTRA_NOTE, note);
            if (category != null && !category.isEmpty()) intent.putExtra(TransactionFormActivity.EXTRA_CATEGORY, category);
            if (wallet != null && !wallet.isEmpty()) intent.putExtra(TransactionFormActivity.EXTRA_WALLET, wallet);
            if (date > 0) intent.putExtra(TransactionFormActivity.EXTRA_DATE, date);
            cleanupBatchFrom(index);
            startActivity(intent);
            finish();
        });

        // Đọc dữ liệu từ ảnh bằng OCR ViewModel
        TransactionReceiptViewModel receipt = new ViewModelProvider(this, FintrackApplication.container(this).viewModelFactory()).get(TransactionReceiptViewModel.class);
        receipt.draft().observe(this, resource -> {
            reading = resource.getStatus() == Resource.Status.LOADING;
            unreadable = resource.getStatus() == Resource.Status.ERROR;
            if (resource.getData() != null && !applied) {
                TransactionParser.Draft d = resource.getData();
                if (d.payee != null && !d.payee.isEmpty()) payee = d.payee;
                if (d.amount > 0) binding.amountInput.etAmount.setText(Long.toString(d.amount));
                if (d.date != null) {
                    date = d.date;
                    ocrDate = d.date;
                }
                if (d.categoryHint != null) {
                    ocrCategory = d.categoryHint;
                    resolveCategory(d.categoryHint);
                }
                if (d.walletHint != null) {
                    ocrWalletHint = d.walletHint;
                    resolveWallet(d.walletHint);
                }
                if (d.note != null && !d.note.isEmpty() && note.isEmpty()) {
                    note = d.note;
                }
                itemCount = d.itemCount;
                applied = true;
            }
            render();
            loading(model.saveLoading());
        });
        receipt.read(imageUri);
    }

    private void viewReceiptImage(Uri uri) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(uri, "image/*")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
        } catch (android.content.ActivityNotFoundException error) {
            Toast.makeText(this, R.string.finance_camera_error, Toast.LENGTH_LONG).show();
        }
    }

    private void resolveCategory(String categoryHint) {
        if (category != null || book == null || categoryHint == null) return;
        Category cat = book.category(categoryHint);
        if (cat != null && cat.type == TransactionType.EXPENSE) {
            category = cat.id;
            return;
        }
        for (Category c : book.categories()) {
            if (c.archivedAt == null && c.type == TransactionType.EXPENSE) {
                if (c.id.equalsIgnoreCase(categoryHint) || c.name.equalsIgnoreCase(categoryHint)) {
                    category = c.id;
                    return;
                }
            }
        }
    }

    private void resolveWallet(String walletHint) {
        if (wallet != null || book == null || walletHint == null) return;
        String normalizedHint = walletHint.toLowerCase().trim();

        // 1. Tìm ví có tên chứa hint (VD: "momo", "vnpay", "techcombank", "vietcombank", "tiền mặt")
        for (Wallet w : book.wallets()) {
            if (w.archivedAt != null) continue;
            String name = w.name.toLowerCase();
            if (name.contains(normalizedHint) || normalizedHint.contains(name)) {
                wallet = w.id;
                walletConfirmed = true;
                return;
            }
        }

        // 2. Phân loại theo WalletType
        if ("cash".equals(normalizedHint)) {
            for (Wallet w : book.wallets()) {
                if (w.archivedAt != null) continue;
                if (w.walletType == WalletType.CASH) {
                    wallet = w.id;
                    walletConfirmed = true;
                    return;
                }
            }
        } else if ("bank".equals(normalizedHint)) {
            for (Wallet w : book.wallets()) {
                if (w.archivedAt != null) continue;
                if (w.walletType == WalletType.BANK) {
                    wallet = w.id;
                    walletConfirmed = true;
                    return;
                }
            }
        }
    }

    @Override protected void render() {
        FinanceUi.visible(binding.cardReceiptPreview, !unreadable && !reading);
        FinanceUi.visible(binding.groupReviewFields, !unreadable && !reading);
        FinanceUi.visible(binding.stateUnreadable.getRoot(), unreadable);
        FinanceUi.visible(binding.feedbackReview, !unreadable);
        FinanceUi.visible(binding.btnManualEntry, !reading);
        FinanceUi.visible(binding.btnConfirmReceipt, !unreadable && !reading);

        if (unreadable) {
            binding.tvReviewFeedback.setText(getString(R.string.receipt_unreadable_title));
            binding.stateUnreadable.tvStateTitle.setText(getString(R.string.receipt_unreadable_title));
            binding.stateUnreadable.tvStateBody.setText(getString(R.string.receipt_unreadable_body));
            binding.stateUnreadable.btnStatePrimary.setText(getString(R.string.receipt_retake));
            return;
        }

        if (reading) {
            binding.tvReviewFeedback.setText(getString(R.string.receipt_import_reading));
            return;
        }

        if (book != null) {
            if (category == null && ocrCategory != null) {
                resolveCategory(ocrCategory);
            }
            if (wallet == null && ocrWalletHint != null) {
                resolveWallet(ocrWalletHint);
            }
            // Do not silently fall back to wallet 0 when OCR has no confident wallet match.
        }

        long amountVal = parseAmountInput();
        boolean amountUncertain = amountVal <= 0;
        int amountHPad = amountUncertain ? getResources().getDimensionPixelSize(R.dimen.spacing_12) : 0;
        int amountVPad = getResources().getDimensionPixelSize(R.dimen.spacing_8);
        binding.amountInput.layoutAmountRow.setBackgroundResource(
                amountUncertain ? R.drawable.bg_field_selector_uncertain : R.drawable.bg_amount_underline);
        binding.amountInput.layoutAmountRow.setPadding(amountHPad, amountVPad, amountHPad, amountVPad);
        binding.amountInput.tvAmountLabel.setText(
                amountUncertain ? R.string.receipt_amount_uncertain_label : R.string.receipt_amount_label);
        binding.amountInput.tvAmountLabel.setTextColor(
                getColor(amountUncertain ? R.color.status_warning : R.color.text_secondary));

        // Tên cửa hàng
        boolean storeUncertain = payee.isEmpty();
        binding.tvStoreValue.setText(storeUncertain ? getString(R.string.transaction_category_placeholder) : payee);
        applyFieldState(binding.fieldStore, binding.tvStoreLabel, storeUncertain,
                R.string.transaction_store_label, R.string.receipt_store_uncertain_label);

        // Ngày giờ
        boolean dateUncertain = (ocrDate == null);
        binding.tvDateValue.setText(FinanceUi.date(date));
        applyFieldState(binding.fieldDate, binding.tvDateLabel, dateUncertain,
                R.string.transaction_date_label, R.string.receipt_date_suggested_label);

        // Danh mục
        Category catObj = book != null ? book.category(category) : null;
        boolean categoryUncertain = (catObj == null || catObj.archivedAt != null);
        binding.tvCategoryValue.setText(catObj == null ? "" : catObj.name
                + (catObj.archivedAt == null ? "" : getString(R.string.wallet_archived_suffix)));
        applyFieldState(binding.fieldCategory, binding.tvCategoryLabel, categoryUncertain,
                R.string.transaction_category_label, R.string.receipt_category_suggested_label);

        // Ví tiền
        Wallet walletObj = book != null ? book.wallet(wallet) : null;
        boolean walletMissing = walletObj == null || walletObj.archivedAt != null;
        boolean walletUncertain = !walletConfirmed || walletMissing;
        binding.tvWalletValue.setText(walletObj == null ? "" : walletObj.name
                + (walletObj.archivedAt == null ? "" : getString(R.string.wallet_archived_suffix)));
        applyFieldState(binding.fieldWallet, binding.tvWalletLabel, walletUncertain,
                R.string.transaction_wallet_label,
                walletMissing ? R.string.receipt_wallet_uncertain_label : R.string.receipt_wallet_suggested_label);

        // Ghi chú
        binding.tvNoteValue.setText(note.isEmpty() ? getString(R.string.transaction_note_hint) : note);

        // Liệt kê rõ từng trường chưa chắc chắn để người dùng kiểm tra
        List<String> uncertainFields = new ArrayList<>();
        if (amountUncertain) uncertainFields.add(getString(R.string.transaction_field_amount));
        if (storeUncertain) uncertainFields.add(getString(R.string.transaction_store_label));
        if (categoryUncertain) uncertainFields.add(getString(R.string.transaction_field_category));
        if (dateUncertain) uncertainFields.add(getString(R.string.transaction_field_date));
        if (walletUncertain) uncertainFields.add(getString(R.string.transaction_field_wallet));

        if (!uncertainFields.isEmpty()) {
            binding.tvReviewFeedback.setText(getString(
                    R.string.receipt_review_uncertain,
                    uncertainFields.size(),
                    TextUtils.join(", ", uncertainFields)));
        } else if (itemCount > 1) {
            binding.tvReviewFeedback.setText(getString(R.string.receipt_review_multi_item, itemCount));
        } else {
            binding.tvReviewFeedback.setText(getString(R.string.finance_receipt_check));
        }
    }

    private void applyFieldState(View field, TextView labelView, boolean uncertain, int certainLabelRes, int uncertainLabelRes) {
        field.setBackgroundResource(uncertain ? R.drawable.bg_field_selector_uncertain : R.drawable.bg_field_selector);
        labelView.setText(uncertain ? uncertainLabelRes : certainLabelRes);
        labelView.setTextColor(getColor(uncertain ? R.color.status_warning : R.color.text_secondary));
    }

    private long parseAmountInput() {
        try {
            String digits = binding.amountInput.etAmount.getText().toString().replaceAll("[.,\\s]", "");
            return digits.isEmpty() ? 0 : Long.parseLong(digits);
        } catch (Exception ignored) {
            return 0;
        }
    }

    private void chooseCategory() {
        if (book == null || model.saveLoading()) return;
        List<PickerSheet.Option> options = PickerSheet.categories(book.categories(), TransactionType.EXPENSE);
        if (options.isEmpty()) {
            com.google.android.material.snackbar.Snackbar.make(binding.getRoot(), R.string.finance_category_empty,
                    com.google.android.material.snackbar.Snackbar.LENGTH_LONG).show();
            return;
        }
        PickerSheet.showInstant(this, R.string.picker_category_title, options, category, 0, null, value -> {
            category = value;
            render();
        });
    }

    private void chooseWallet() {
        if (book == null || model.saveLoading()) return;
        List<PickerSheet.Option> options = PickerSheet.wallets(this, book.wallets(), null, book);
        if (options.isEmpty()) {
            com.google.android.material.snackbar.Snackbar.make(binding.getRoot(), R.string.finance_wallet_empty,
                    com.google.android.material.snackbar.Snackbar.LENGTH_LONG).show();
            return;
        }
        PickerSheet.showInstant(this, R.string.picker_wallet_title, options, wallet, 0, null, value -> {
            wallet = value;
            walletConfirmed = true;
            ocrWalletHint = null;
            render();
        });
    }

    private void showTextInputDialog(int titleRes, int hintRes, String initialValue, int maxLength, int maxLines,
                                     java.util.function.Consumer<String> onConfirmed) {
        android.widget.FrameLayout wrapper = new android.widget.FrameLayout(this);
        int hPad = getResources().getDimensionPixelSize(R.dimen.spacing_24);
        int vPad = getResources().getDimensionPixelSize(R.dimen.spacing_12);
        wrapper.setPadding(hPad, vPad, hPad, 0);
        com.google.android.material.textfield.TextInputLayout til =
                new com.google.android.material.textfield.TextInputLayout(
                        new android.view.ContextThemeWrapper(this, R.style.Widget_App_TextInputLayout));
        til.setHintEnabled(false);
        com.google.android.material.textfield.TextInputEditText edit =
                new com.google.android.material.textfield.TextInputEditText(til.getContext());
        edit.setHint(hintRes);
        edit.setText(initialValue);
        edit.setMaxLines(maxLines);
        edit.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(maxLength)});
        if (initialValue != null) edit.setSelection(initialValue.length());
        til.addView(edit);
        wrapper.addView(til);
        new MaterialAlertDialogBuilder(this)
                .setTitle(titleRes)
                .setView(wrapper)
                .setNegativeButton(R.string.btn_cancel, null)
                .setPositiveButton(R.string.picker_confirm, (dialog, which) ->
                        onConfirmed.accept(edit.getText() == null ? "" : edit.getText().toString().trim()))
                .show();
    }

    // Lưu giao dịch được trích xuất từ hóa đơn vào cơ sở dữ liệu
    private void save() {
        if (reading || book == null || model.saveLoading() || saving || savedSuccess) return;
        long amount;
        try {
            amount = FinanceBook.parseAmount(binding.amountInput.etAmount.getText().toString());
        } catch (FinanceFailure error) {
            binding.amountInput.tvAmountError.setVisibility(View.VISIBLE);
            binding.amountInput.tvAmountError.setText(getString(R.string.finance_amount_error));
            binding.amountInput.etAmount.requestFocus();
            return;
        }
        binding.amountInput.tvAmountError.setVisibility(View.GONE);

        Category selectedCat = book.category(category);
        if (category == null || category.isEmpty() || selectedCat == null || selectedCat.archivedAt != null) {
            binding.fieldCategory.setBackgroundResource(R.drawable.bg_field_selector_error);
            binding.fieldCategory.requestFocus();
            int msgRes = selectedCat != null && selectedCat.archivedAt != null
                    ? R.string.transaction_category_archived : R.string.error_required_category;
            com.google.android.material.snackbar.Snackbar.make(binding.getRoot(), msgRes,
                    com.google.android.material.snackbar.Snackbar.LENGTH_LONG).show();
            chooseCategory();
            return;
        }

        Wallet selectedWallet = book.wallet(wallet);
        if (wallet == null || wallet.isEmpty() || selectedWallet == null || selectedWallet.archivedAt != null) {
            binding.fieldWallet.setBackgroundResource(R.drawable.bg_field_selector_error);
            binding.fieldWallet.requestFocus();
            int msgRes = selectedWallet != null && selectedWallet.archivedAt != null
                    ? R.string.transaction_wallet_archived : R.string.error_required_wallet;
            com.google.android.material.snackbar.Snackbar.make(binding.getRoot(), msgRes,
                    com.google.android.material.snackbar.Snackbar.LENGTH_LONG).show();
            chooseWallet();
            return;
        }

        saving = true;
        binding.btnConfirmReceipt.setEnabled(false);
        Transaction value = new Transaction(id, TransactionType.EXPENSE, amount, category, wallet, null, date, note, payee)
                .withClientRequestId(requestId);
        model.change(FinanceAction.transaction(value, false), true);
    }

    @Override protected CharSequence failure(FinanceViewModel.Command command) {
        saving = false;
        if (command.failure != null && "TRANSACTION_REPLAY_VOIDED".equals(command.failure.code)) {
            requestId = UUID.randomUUID().toString();
        }
        return super.failure(command);
    }

    @Override protected void loading(boolean loading) {
        FinanceUi.progress(binding.btnConfirmReceipt, loading);
        binding.btnConfirmReceipt.setEnabled(!loading && !reading && !saving && !savedSuccess);
    }

    @Override protected void completed() {
        savedSuccess = true;
        saving = false;
        advanceBatch(true);
    }

    private void advanceBatch(boolean saved) {
        batchAdvanced = true;
        if (images != null && index >= 0 && index < images.size()) {
            OcrTempFiles.deleteIfTemp(this, images.get(index));
        }
        if (images != null && index + 1 < images.size()) {
            String statusText = saved ? getString(R.string.finance_saved) : getString(R.string.receipt_skipped);
            Toast.makeText(this, getString(R.string.receipt_review_title_batch, index + 1, images.size()) + " - " + statusText, Toast.LENGTH_SHORT).show();
            startActivity(new Intent(this, TransactionReviewActivity.class)
                    .putStringArrayListExtra(EXTRA_IMAGES, images).putExtra(EXTRA_INDEX, index + 1));
        } else {
            Toast.makeText(this, saved ? R.string.finance_saved : R.string.receipt_skipped, Toast.LENGTH_SHORT).show();
        }
        finish();
    }

    private void cleanupBatchFrom(int startIndex) {
        batchAdvanced = true;
        if (images == null) return;
        for (int i = Math.max(0, startIndex); i < images.size(); i++) {
            OcrTempFiles.deleteIfTemp(this, images.get(i));
        }
    }

    @Override protected void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        out.putString(STATE_ID, id);
        out.putString(STATE_REQUEST_ID, requestId);
        out.putString(STATE_CATEGORY, category);
        out.putString(STATE_WALLET, wallet);
        out.putString(STATE_PAYEE, payee);
        out.putString(STATE_NOTE, note);
        out.putLong(STATE_DATE, date);
        out.putBoolean(STATE_APPLIED, applied);
        if (ocrDate != null) out.putLong(STATE_OCR_DATE, ocrDate);
        if (ocrCategory != null) out.putString(STATE_OCR_CATEGORY, ocrCategory);
        if (ocrWalletHint != null) out.putString(STATE_OCR_WALLET, ocrWalletHint);
        out.putBoolean(STATE_WALLET_CONFIRMED, walletConfirmed);
        out.putInt(STATE_ITEM_COUNT, itemCount);
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        if (isFinishing() && !isChangingConfigurations() && !batchAdvanced) {
            cleanupBatchFrom(index);
        }
    }
}
