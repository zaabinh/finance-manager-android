package com.example.fintrack.app.analytics.viewmodel;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.example.fintrack.app.analytics.remote.AnalyticsResponse;
import com.example.fintrack.app.analytics.repository.AnalyticsRepository;
import com.example.fintrack.app.core.error.AppError;
import com.example.fintrack.app.core.network.RequestHandle;
import com.example.fintrack.app.core.network.Resource;
import com.example.fintrack.app.core.session.SessionSnapshot;
import com.example.fintrack.app.core.session.SessionStore;

public class AnalyticsViewModel extends ViewModel {
    private final AnalyticsRepository repository;
    private final SessionStore sessionStore;
    private final MutableLiveData<Resource<AnalyticsResponse>> report = new MutableLiveData<>();

    private RequestHandle read = RequestHandle.NONE;
    private String selectedMonth;
    private long requestVersion;
    private boolean expired;

    public AnalyticsViewModel(AnalyticsRepository repository, SessionStore sessionStore) {
        this.repository = repository;
        this.sessionStore = sessionStore;
    }

    public LiveData<Resource<AnalyticsResponse>> report() { return report; }

    public String selectedMonth() { return selectedMonth; }

    public void load(String month) {
        selectedMonth = month;
        SessionSnapshot origin = sessionStore.current();
        long version = ++requestVersion;

        read.cancel();
        read = RequestHandle.NONE;

        if (!sessionStore.isCurrent(origin)) {
            expire();
            return;
        }

        expired = false;
        report.setValue(Resource.loading(null));

        read = repository.analytics(month, result -> {
            if (version != requestVersion) return;

            if (sessionStore.isCurrent(origin)) {
                if (result.getStatus() == Resource.Status.SUCCESS) {
                    selectedMonth = result.getData().month;
                }

                report.setValue(result);
            } else {
                expire();
            }
        });
    }

    public void refresh() { load(selectedMonth); }

    private void expire() {
        if (expired) return;
        expired = true;
        report.setValue(Resource.error(AppError.sessionExpired(), null));
    }

    @Override
    protected void onCleared() {
        requestVersion++;
        read.cancel();
    }
}