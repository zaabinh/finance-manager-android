package com.example.fintrack.app.transaction.viewmodel;

import com.example.fintrack.app.core.error.AppError;

import android.content.Context;
import android.net.Uri;
import androidx.annotation.Nullable;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import com.example.fintrack.app.ai.remote.AiApiService;
import com.example.fintrack.app.ai.remote.AiDraftMapper;
import com.example.fintrack.app.ai.remote.AiTransactionDraft;
import com.example.fintrack.app.ai.remote.ReceiptExtractResponse;
import com.example.fintrack.app.ai.remote.ReceiptExtraction;
import com.example.fintrack.app.core.network.Resource;
import com.example.fintrack.app.core.di.AppExecutors;
import com.example.fintrack.app.transaction.domain.TransactionParser;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.UUID;

import okhttp3.MediaType;
import okhttp3.MultipartBody;
import okhttp3.RequestBody;
import retrofit2.Response;

/**
 * ViewModel quản lý quá trình đọc và trích xuất dữ liệu từ hình ảnh hóa đơn
 * (ưu tiên Backend AI Gateway {@code /api/v1/ai/receipts/extract}, fallback Google ML Kit OCR).
 */
public final class TransactionReceiptViewModel extends ViewModel {
    @Nullable
    private TextRecognizer recognizer;
    private final MutableLiveData<Resource<TransactionParser.Draft>> draft = new MutableLiveData<>();
    private final Context appContext;
    private final AppExecutors executors;
    @Nullable
    private final AiApiService aiApi;

    public TransactionReceiptViewModel(Context appContext, AppExecutors executors) {
        this(appContext, executors, null);
    }

    public TransactionReceiptViewModel(Context appContext, AppExecutors executors, @Nullable AiApiService aiApi) {
        this.appContext = appContext;
        this.executors = executors;
        this.aiApi = aiApi;
    }

    public LiveData<Resource<TransactionParser.Draft>> draft() { 
        return draft; 
    }

    public void read(Uri image) {
        // Rotation calls read() again: keep a finished or in-flight result, retry only after an error.
        if (draft.getValue() != null && draft.getValue().getStatus() != Resource.Status.ERROR) return;
        draft.postValue(Resource.loading(null));
        executors.computation().execute(() -> {
            if (aiApi != null) {
                TransactionParser.Draft remote = tryRemoteExtract(image);
                if (remote != null) {
                    draft.postValue(Resource.success(remote));
                    return;
                }
            }
            try {
                TextRecognizer client = getOrCreateRecognizer();
                if (client == null) {
                    draft.postValue(Resource.error(AppError.local(AppError.Category.DOMAIN, "OCR_UNREADABLE", null), null));
                    return;
                }
                InputImage input = InputImage.fromFilePath(appContext, image);
                client.process(input).addOnSuccessListener(text -> {
                    if (text == null || text.getText().trim().isEmpty()) {
                        draft.postValue(Resource.error(AppError.local(AppError.Category.DOMAIN, "OCR_UNREADABLE", null), null));
                    } else {
                        TransactionParser.Draft parsed = TransactionParser.parse(text.getText());
                        draft.postValue(Resource.success(parsed));
                    }
                }).addOnFailureListener(error -> draft.postValue(Resource.error(AppError.local(AppError.Category.DOMAIN, "OCR_UNREADABLE", null), null)));
            } catch (Throwable error) { 
                draft.postValue(Resource.error(AppError.local(AppError.Category.DOMAIN, "OCR_UNREADABLE", null), null)); 
            }
        });
    }

    @Nullable
    private synchronized TextRecognizer getOrCreateRecognizer() {
        if (recognizer != null) return recognizer;
        try {
            recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
        } catch (Throwable ignored) {
            recognizer = null;
        }
        return recognizer;
    }

    @Nullable
    private TransactionParser.Draft tryRemoteExtract(Uri image) {
        try (InputStream in = appContext.getContentResolver().openInputStream(image)) {
            if (in == null) return null;
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            int read;
            while ((read = in.read(chunk)) != -1) {
                buffer.write(chunk, 0, read);
                if (buffer.size() > 8 * 1024 * 1024) return null;
            }
            byte[] bytes = buffer.toByteArray();
            if (bytes.length == 0) return null;
            String mime = appContext.getContentResolver().getType(image);
            if (mime == null || !mime.startsWith("image/")) mime = "image/jpeg";
            RequestBody body = RequestBody.create(bytes, MediaType.parse(mime));
            MultipartBody.Part part = MultipartBody.Part.createFormData("image", "receipt.jpg", body);
            Response<ReceiptExtractResponse> response = aiApi.extractReceipt(UUID.randomUUID().toString(), part).execute();
            if (!response.isSuccessful() || response.body() == null) return null;
            ReceiptExtractResponse res = response.body();
            AiTransactionDraft d = res.draft;
            ReceiptExtraction r = res.receipt;
            if (d == null && r == null) return null;
            long amount = d != null && d.amountMinor != null && d.amountMinor > 0
                    ? d.amountMinor
                    : (r != null && r.totalMinor != null && r.totalMinor > 0 ? r.totalMinor : 0L);
            String payee = d != null && d.payee != null ? d.payee : (r != null && r.merchant != null ? r.merchant : "");
            long millis = d != null ? AiDraftMapper.parseInstantMillis(d.occurredAt) : 0L;
            Long date = millis > 0 ? millis : null;
            String catHint = d != null ? (d.categoryId != null ? d.categoryId : (d.hints != null ? d.hints.category : null)) : null;
            String walletHint = d != null ? (d.walletId != null ? d.walletId : (d.hints != null ? d.hints.wallet : null)) : null;
            String note = d != null && d.note != null ? d.note : "";
            boolean amountUncertain = amount <= 0 || (d != null && (AiDraftMapper.containsField(d.missingFields, "amountMinor")
                    || AiDraftMapper.containsField(d.uncertainFields, "amountMinor")));
            boolean payeeUncertain = payee.trim().isEmpty() || (d != null && AiDraftMapper.containsField(d.uncertainFields, "payee"));
            boolean dateUncertain = date == null || (d != null && AiDraftMapper.containsField(d.uncertainFields, "occurredAt"));
            boolean catUncertain = catHint == null || (d != null && AiDraftMapper.containsField(d.uncertainFields, "categoryId"));
            return new TransactionParser.Draft(amount, payee, date, catHint, walletHint, note, 0,
                    amountUncertain, payeeUncertain, dateUncertain, catUncertain);
        } catch (Exception ignored) {
            return null;
        }
    }

    public void rescan(Uri image) {
        draft.setValue(null);
        read(image);
    }

    @Override 
    protected synchronized void onCleared() { 
        if (recognizer != null) {
            recognizer.close();
            recognizer = null;
        }
    }
}
