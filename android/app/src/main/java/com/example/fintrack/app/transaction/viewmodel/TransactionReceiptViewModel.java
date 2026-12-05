package com.example.fintrack.app.transaction.viewmodel;

import android.content.ContentResolver;
import android.net.Uri;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.example.fintrack.app.ai.data.AiRepository;
import com.example.fintrack.app.ai.data.ReceiptImage;
import com.example.fintrack.app.ai.remote.AiApiService;
import com.example.fintrack.app.core.di.AppExecutors;
import com.example.fintrack.app.core.error.AppError;
import com.example.fintrack.app.core.network.RequestHandle;
import com.example.fintrack.app.core.network.Resource;

import java.io.IOException;

/**
 * Sends one receipt photo to the backend AI (MOB-02). The result survives rotation, so a photo is uploaded once;
 * leaving the screen cancels the request.
 */
public final class TransactionReceiptViewModel extends ViewModel {
    /** Local code when the photo cannot be read or stays over 6 MB after compression; shown like a 413/415. */
    public static final String IMAGE_INVALID = "AI_IMAGE_UNSUPPORTED";
    private final MutableLiveData<Resource<AiApiService.ReceiptResponse>> result = new MutableLiveData<>();
    private final ContentResolver resolver;
    private final AiRepository ai;
    private final AppExecutors executors;
    private volatile boolean cleared;
    private RequestHandle request = RequestHandle.NONE;

    public TransactionReceiptViewModel(ContentResolver resolver, AiRepository ai, AppExecutors executors) {
        this.resolver = resolver;
        this.ai = ai;
        this.executors = executors;
    }

    public LiveData<Resource<AiApiService.ReceiptResponse>> result() { return result; }

    public void read(Uri image) {
        // Rotation calls read() again: keep a finished or in-flight result, retry only after an error.
        if (result.getValue() != null && result.getValue().getStatus() != Resource.Status.ERROR) return;
        result.setValue(Resource.loading(null));
        executors.io().execute(() -> {
            byte[] jpeg;
            try {
                jpeg = ReceiptImage.compress(resolver, image);
            } catch (IOException | RuntimeException | OutOfMemoryError error) {
                result.postValue(Resource.error(AppError.local(AppError.Category.DOMAIN, IMAGE_INVALID, null), null));
                return;
            }
            executors.main().execute(() -> {
                if (!cleared) request = ai.receipt(jpeg, result::setValue);
            });
        });
    }

    @Override
    protected void onCleared() {
        cleared = true;
        request.cancel();
    }
}
