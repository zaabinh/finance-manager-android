package com.example.fintrack.app.component;

import android.view.View;

import com.example.fintrack.R;

public class FabSpeedDialHelper {

    public interface OnSpeedDialActionListener {
        void onManualInputClick();
        void onOcrScanClick();
        void onVoiceInputClick();
        void onChatbotClick();
    }

    private final View speedDialRoot;
    private final View speedDialScrim;
    private final View btnManualInput;
    private final View btnOcrScan;
    private final View btnVoiceInput;
    private final View btnChatbotInput;
    private final View btnFabClose;
    private final View fabTrigger;
    private final OnSpeedDialActionListener listener;
    private androidx.activity.OnBackPressedCallback backPressedCallback;

    public FabSpeedDialHelper(View rootContainer, OnSpeedDialActionListener listener) {
        this.speedDialRoot = rootContainer.findViewById(R.id.speedDialRoot);
        this.speedDialScrim = rootContainer.findViewById(R.id.speedDialScrim);
        this.btnManualInput = rootContainer.findViewById(R.id.btnManualInput);
        this.btnOcrScan = rootContainer.findViewById(R.id.btnOcrScan);
        this.btnVoiceInput = rootContainer.findViewById(R.id.btnVoiceInput);
        this.btnChatbotInput = rootContainer.findViewById(R.id.btnChatbotInput);
        this.btnFabClose = rootContainer.findViewById(R.id.btnFabClose);
        this.fabTrigger = rootContainer.findViewById(R.id.fabAddTransaction);
        this.listener = listener;

        setupListeners();
        setupBackNavigation(rootContainer);
    }

    private void setupBackNavigation(View rootContainer) {
        if (rootContainer.getContext() instanceof androidx.activity.ComponentActivity) {
            androidx.activity.ComponentActivity activity = (androidx.activity.ComponentActivity) rootContainer.getContext();
            backPressedCallback = new androidx.activity.OnBackPressedCallback(false) {
                @Override
                public void handleOnBackPressed() {
                    hideSpeedDial();
                }
            };
            activity.getOnBackPressedDispatcher().addCallback(activity, backPressedCallback);
        }
    }

    private void setupListeners() {
        if (speedDialScrim != null) {
            speedDialScrim.setOnClickListener(v -> hideSpeedDial());
        }

        if (btnFabClose != null) {
            btnFabClose.setOnClickListener(v -> hideSpeedDial());
        }

        if (btnManualInput != null) {
            btnManualInput.setOnClickListener(v -> {
                hideSpeedDial();
                if (listener != null) {
                    listener.onManualInputClick();
                }
            });
        }

        if (btnOcrScan != null) {
            btnOcrScan.setOnClickListener(v -> {
                hideSpeedDial();
                if (listener != null) {
                    listener.onOcrScanClick();
                }
            });
        }

        if (btnVoiceInput != null) {
            btnVoiceInput.setOnClickListener(v -> {
                hideSpeedDial();
                if (listener != null) {
                    listener.onVoiceInputClick();
                }
            });
        }

        if (btnChatbotInput != null) {
            btnChatbotInput.setOnClickListener(v -> {
                hideSpeedDial();
                if (listener != null) {
                    listener.onChatbotClick();
                }
            });
        }
    }

    public void showSpeedDial() {
        if (speedDialRoot != null) {
            speedDialRoot.setVisibility(View.VISIBLE);
            if (backPressedCallback != null) backPressedCallback.setEnabled(true);
            View focusTarget = btnManualInput != null ? btnManualInput : btnFabClose;
            if (focusTarget != null) {
                focusTarget.requestFocus();
                focusTarget.sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_FOCUSED);
            }
        }
    }

    public void hideSpeedDial() {
        if (speedDialRoot != null) {
            boolean wasShowing = speedDialRoot.getVisibility() == View.VISIBLE;
            speedDialRoot.setVisibility(View.GONE);
            if (backPressedCallback != null) backPressedCallback.setEnabled(false);
            if (wasShowing && fabTrigger != null) {
                fabTrigger.requestFocus();
            }
        }
    }

    public boolean isSpeedDialShowing() {
        return speedDialRoot != null && speedDialRoot.getVisibility() == View.VISIBLE;
    }
}
