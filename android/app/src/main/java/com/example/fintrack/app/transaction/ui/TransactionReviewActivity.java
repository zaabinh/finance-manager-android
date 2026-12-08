package com.example.fintrack.app.transaction.ui;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.lifecycle.ViewModelProvider;

import com.example.fintrack.R;
import com.example.fintrack.app.FintrackApplication;
import com.example.fintrack.app.ai.remote.AiApiService;
import com.example.fintrack.app.ai.ui.AiDrafts;
import com.example.fintrack.app.core.error.AppError;
import com.example.fintrack.app.core.network.Resource;
import com.example.fintrack.app.finance.ui.FinanceActivity;
import com.example.fintrack.app.finance.ui.FinanceUi;
import com.example.fintrack.app.ocr.ui.OcrCameraActivity;
import com.example.fintrack.app.ocr.ui.OcrTempFiles;
import com.example.fintrack.app.transaction.viewmodel.TransactionReceiptViewModel;
import com.example.fintrack.databinding.ActivityTransactionReviewBinding;

import java.util.ArrayList;
import java.util.List;

/**
 * Kết quả đọc hoá đơn bằng AI của backend (MOB-02). Hiển thị cửa hàng, tổng tiền, ngày, phương thức và trạng thái
 * thanh toán cùng các cảnh báo; có bản nháp thì "Xem & sửa" mở màn hình xác nhận. Màn hình này không lưu giao dịch.
 * Nhiều ảnh: xem từng ảnh theo EXTRA_INDEX rồi mở ảnh tiếp theo.
 */
public final class TransactionReviewActivity extends FinanceActivity {
    /** Receipt image URIs (strings); one screen reviews the image at EXTRA_INDEX, then opens the next. */
    public static final String EXTRA_IMAGES = "images", EXTRA_INDEX = "index";
    private ArrayList<String> images;
    private int index;
    private boolean batchAdvanced;
    private Uri imageUri;
    private TransactionReceiptViewModel receipt;
    private Resource<AiApiService.ReceiptResponse> state;

    private final ActivityResultLauncher<Intent> review = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), result -> advanceBatch(result.getResultCode() == RESULT_OK));

    private ActivityTransactionReviewBinding binding;
    @Override protected View contentView() { binding = ActivityTransactionReviewBinding.inflate(getLayoutInflater()); return binding.getRoot(); }

    @Override protected void bind(Bundle saved) {
        binding.toolbarReceiptReview.setNavigationOnClickListener(view -> finish());
        images = getIntent().getStringArrayListExtra(EXTRA_IMAGES);
        index = getIntent().getIntExtra(EXTRA_INDEX, 0);
        if (images == null || index < 0 || index >= images.size()) { finish(); return; }
        binding.toolbarReceiptReview.setTitle(images.size() > 1
                ? getString(R.string.receipt_review_title_batch, index + 1, images.size())
                : getString(R.string.receipt_review_title));

        imageUri = Uri.parse(images.get(index));
        try {
            binding.ivReceiptPreview.setImageURI(imageUri);
            binding.cardReceiptPreview.setOnClickListener(v -> viewReceiptImage(imageUri));
        } catch (Exception ignored) {
            binding.cardReceiptPreview.setVisibility(View.GONE);
        }
        binding.toolbarReceiptReview.getMenu().add(R.string.finance_view_receipt).setOnMenuItemClickListener(item -> {
            viewReceiptImage(imageUri);
            return true;
        });

        // Fields are filled in the review form now; this screen only shows what the AI read.
        binding.groupReviewFields.setVisibility(View.GONE);
        binding.btnConfirmReceipt.setText(R.string.ai_review_edit);
        binding.btnConfirmReceipt.setOnClickListener(view -> onPrimaryAction());
        boolean hasNextInBatch = images.size() > 1 && index + 1 < images.size();
        FinanceUi.visible(binding.btnAddReceipt, hasNextInBatch);
        binding.btnAddReceipt.setText(getString(R.string.finance_skip_receipt));
        binding.btnAddReceipt.setOnClickListener(view -> advanceBatch(false));
        binding.btnRescan.setOnClickListener(view -> rescan());
        binding.stateUnreadable.btnStatePrimary.setOnClickListener(view -> rescan());
        binding.btnManualEntry.setText(R.string.ai_manual_entry);
        binding.btnManualEntry.setOnClickListener(view -> {
            cleanupBatchFrom(index);
            startActivity(new Intent(this, TransactionFormActivity.class));
            finish();
        });

        receipt = new ViewModelProvider(this, FintrackApplication.container(this).viewModelFactory())
                .get(TransactionReceiptViewModel.class);
        receipt.result().observe(this, value -> { state = value; render(); });
        receipt.read(imageUri);
    }

    @Override protected void render() {
        if (state == null) return;
        boolean reading = state.getStatus() == Resource.Status.LOADING;
        AiApiService.ReceiptResponse body = state.getStatus() == Resource.Status.SUCCESS ? state.getData() : null;
        AppError error = state.getStatus() == Resource.Status.ERROR ? state.getError() : null;
        List<String> warnings = body == null || body.warnings == null ? new ArrayList<>() : body.warnings;
        boolean retake = error != null && isImageError(error)
                || body != null && body.draft == null && (warnings.contains("NOT_A_RECEIPT") || warnings.contains("UNREADABLE"));

        boolean canRetry = error != null && !isImageError(error);
        boolean canReview = body != null && body.draft != null;

        FinanceUi.visible(binding.stateUnreadable.getRoot(), retake);
        FinanceUi.visible(binding.cardReceiptPreview, !retake);
        FinanceUi.visible(binding.feedbackReview, !retake);
        FinanceUi.visible(binding.btnConfirmReceipt, canReview || canRetry);
        binding.btnConfirmReceipt.setText(canRetry ? R.string.action_retry : R.string.ai_review_edit);
        FinanceUi.visible(binding.btnManualEntry, !reading);
        binding.btnRescan.setEnabled(!reading);

        if (reading) {
            binding.ivReviewFeedbackIcon.setImageResource(R.drawable.ic_sparkles);
            binding.tvReviewFeedback.setText(R.string.ai_receipt_analyzing);
        } else if (retake) {
            binding.stateUnreadable.tvStateTitle.setText(R.string.receipt_unreadable_title);
            binding.stateUnreadable.tvStateBody.setText(error != null ? AiDrafts.errorText(this, error)
                    : getString(warnings.contains("NOT_A_RECEIPT") ? R.string.ai_warning_not_receipt : R.string.ai_warning_unreadable));
            binding.stateUnreadable.btnStatePrimary.setText(R.string.receipt_retake);
        } else if (error != null) {
            binding.ivReviewFeedbackIcon.setImageResource(R.drawable.ic_triangle_alert);
            binding.tvReviewFeedback.setText(AiDrafts.errorText(this, error));
        } else {
            binding.ivReviewFeedbackIcon.setImageResource(
                    warnings.isEmpty() && canReview ? R.drawable.ic_circle_check : R.drawable.ic_triangle_alert);
            binding.tvReviewFeedback.setText(summary(body, warnings));
        }
    }

    /** Receipt facts, then payment status, then one line per warning (several can apply). */
    private String summary(AiApiService.ReceiptResponse body, List<String> warnings) {
        List<String> lines = new ArrayList<>();
        AiApiService.Receipt receipt = body.receipt;
        if (receipt != null) {
            if (!TextUtils.isEmpty(receipt.merchant)) lines.add(getString(R.string.ai_receipt_summary_merchant, receipt.merchant));
            if (receipt.totalMinor != null) lines.add(getString(R.string.ai_receipt_summary_total, FinanceUi.money(receipt.totalMinor)));
            if (!TextUtils.isEmpty(receipt.transactionDate)) lines.add(getString(R.string.ai_receipt_summary_date, receipt.transactionDate));
            int method = method(receipt.paymentMethod);
            if (method != 0) lines.add(getString(R.string.ai_receipt_summary_method, getString(method)));
            lines.add(getString("PAID".equals(receipt.paymentStatus) ? R.string.ai_receipt_status_paid
                    : "UNPAID".equals(receipt.paymentStatus) ? R.string.ai_receipt_status_unpaid : R.string.ai_receipt_status_unknown));
        }
        for (String warning : warnings) {
            int text = warning(warning);
            if (text != 0) lines.add(getString(text));
        }
        if (body.draft == null && lines.isEmpty()) lines.add(getString(R.string.ai_receipt_no_draft));
        return TextUtils.join("\n", lines);
    }

    static int method(String value) {
        if ("CASH".equals(value)) return R.string.ai_receipt_method_cash;
        if ("CARD".equals(value)) return R.string.ai_receipt_method_card;
        if ("TRANSFER".equals(value)) return R.string.ai_receipt_method_transfer;
        if ("EWALLET".equals(value)) return R.string.ai_receipt_method_ewallet;
        return 0;
    }

    static int warning(String value) {
        if ("UNPAID_DOCUMENT".equals(value)) return R.string.ai_warning_unpaid;
        if ("NOT_A_RECEIPT".equals(value)) return R.string.ai_warning_not_receipt;
        if ("UNREADABLE".equals(value)) return R.string.ai_warning_unreadable;
        if ("UNSUPPORTED_CURRENCY".equals(value)) return R.string.ai_warning_currency;
        if ("AMOUNT_INCONSISTENT".equals(value)) return R.string.ai_warning_inconsistent;
        if ("MULTIPLE_TOTALS".equals(value)) return R.string.ai_warning_multiple_totals;
        return 0;
    }

    private static boolean isImageError(AppError error) {
        return TransactionReceiptViewModel.IMAGE_INVALID.equals(error.code) || "AI_IMAGE_TOO_LARGE".equals(error.code);
    }

    private void onPrimaryAction() {
        if (state != null && state.getStatus() == Resource.Status.ERROR && !isImageError(state.getError())) {
            if (receipt != null && imageUri != null) receipt.read(imageUri);
            return;
        }
        openDraft();
    }

    private void openDraft() {
        if (state == null || state.getData() == null || state.getData().draft == null) return;
        review.launch(AiDrafts.reviewIntent(this, state.getData().draft));
    }

    private void rescan() {
        cleanupBatchFrom(index);
        startActivity(new Intent(this, OcrCameraActivity.class));
        finish();
    }

    private void viewReceiptImage(Uri uri) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(uri, "image/*")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
        } catch (android.content.ActivityNotFoundException error) {
            Toast.makeText(this, R.string.finance_camera_error, Toast.LENGTH_LONG).show();
        }
    }

    private void advanceBatch(boolean saved) {
        batchAdvanced = true;
        OcrTempFiles.deleteIfTemp(this, images.get(index));
        if (index + 1 < images.size()) {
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
        for (int i = Math.max(0, startIndex); i < images.size(); i++) OcrTempFiles.deleteIfTemp(this, images.get(i));
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        // Temp photos are removed on every exit, including errors (issue #35 §3).
        if (isFinishing() && !isChangingConfigurations() && !batchAdvanced) cleanupBatchFrom(index);
    }
}
