package com.example.fintrack.app.voice.ui;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.view.View;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.view.animation.AlphaAnimation;
import android.view.animation.Animation;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;

import com.example.fintrack.R;
import com.example.fintrack.app.FintrackApplication;
import com.example.fintrack.app.ai.remote.AiApiService;
import com.example.fintrack.app.ai.ui.AiDrafts;
import com.example.fintrack.app.core.error.AppError;
import com.example.fintrack.app.core.network.RequestHandle;
import com.example.fintrack.app.core.network.Resource;
import com.example.fintrack.app.core.ui.HapticHelper;
import com.example.fintrack.app.finance.ui.FinanceActivity;
import com.example.fintrack.app.transaction.ui.TransactionFormActivity;
import com.example.fintrack.databinding.ActivityVoiceTransactionBinding;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import android.widget.EditText;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Nhập giao dịch bằng giọng nói (MOB-01): SpeechRecognizer (vi-VN) → backend {@code /api/v1/ai/voice/extract}
 * → màn hình xác nhận. Không phân tích câu nói trên máy và không tự lưu; khi AI lỗi chỉ còn đường nhập thủ công.
 */
public class VoiceTransactionActivity extends FinanceActivity {

    private static final String STATE_TRANSCRIPT = "voice_transcript";
    private static final String STATE_CANDIDATES = "voice_candidates";
    private static final String STATE_ANALYZING = "voice_analyzing";
    private static final int MAX_ALTERNATIVES = 3, MAX_CHARS = 500;

    private ActivityVoiceTransactionBinding binding;
    private SpeechRecognizer speechRecognizer;
    private boolean isListening = false;
    private int consecutiveErrorCount = 0;
    private ArrayList<String> candidates = new ArrayList<>();
    private boolean analyzing;
    private float smoothedRmsScale = 1.0f;
    private RequestHandle request = RequestHandle.NONE;

    // Bộ luân phiên gợi ý câu mẫu động (Rotating Hints)
    private final Handler rotatingHintHandler = new Handler(Looper.getMainLooper());
    private int rotatingHintIndex = 0;
    private final int[] ROTATING_HINT_RES_IDS = new int[]{
            R.string.voice_rotating_hint_1,
            R.string.voice_rotating_hint_2,
            R.string.voice_rotating_hint_3,
            R.string.voice_rotating_hint_4,
            R.string.voice_rotating_hint_5
    };
    private final Runnable rotatingHintRunnable = new Runnable() {
        @Override
        public void run() {
            if (isListening && binding != null) {
                rotatingHintIndex = (rotatingHintIndex + 1) % ROTATING_HINT_RES_IDS.length;
                binding.tvRotatingHint.animate().alpha(0f).setDuration(200).withEndAction(() -> {
                    if (binding != null) {
                        binding.tvRotatingHint.setText(ROTATING_HINT_RES_IDS[rotatingHintIndex]);
                        binding.tvRotatingHint.animate().alpha(1f).setDuration(200).start();
                    }
                }).start();
                rotatingHintHandler.postDelayed(this, 2500);
            }
        }
    };

    // Bộ yêu cầu quyền truy cập Micro
    private final ActivityResultLauncher<String> permissionLauncher = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(),
            isGranted -> {
                if (isGranted) {
                    binding.layoutPermissionRationale.setVisibility(View.GONE);
                    startListening();
                } else {
                    binding.layoutPermissionRationale.setVisibility(View.VISIBLE);
                    showErrorUi(getString(R.string.voice_permission_rationale));
                }
            }
    );

    // Nhận diện giọng nói hệ thống (khi dịch vụ SpeechRecognizer không khả dụng)
    private final ActivityResultLauncher<Intent> systemSpeechLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> {
                isListening = false;
                stopPulseAnimation();
                showIdleMic();
                ArrayList<String> matches = result.getResultCode() == RESULT_OK && result.getData() != null
                        ? result.getData().getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS) : null;
                if (matches != null && !matches.isEmpty()) {
                    consecutiveErrorCount = 0;
                    binding.btnSystemSpeechFromError.setVisibility(View.GONE);
                    analyze(matches);
                } else {
                    showErrorUi(getString(R.string.voice_error_no_match));
                }
            }
    );

    @Override
    protected View contentView() {
        binding = ActivityVoiceTransactionBinding.inflate(getLayoutInflater());
        return binding.getRoot();
    }

    @Override
    protected void bind(Bundle saved) {
        binding.toolbarVoice.setNavigationOnClickListener(v -> finish());
        binding.toolbarVoice.findViewById(R.id.btnVoiceHelp).setOnClickListener(v -> showVoiceHelpDialog());
        // The old on-device result card (amount chips, category picker, direct save) is gone: drafts open the review form.
        binding.cardRecognitionResult.setVisibility(View.GONE);
        setupListeners();
        setupExamplePromptChips();

        if (saved != null && saved.getBoolean(STATE_ANALYZING)) {
            // The request died with the old activity; send the same transcript again.
            ArrayList<String> restored = saved.getStringArrayList(STATE_CANDIDATES);
            if (restored != null && !restored.isEmpty()) { analyze(restored); return; }
        }
        if (saved != null && saved.getString(STATE_TRANSCRIPT) != null) {
            showTranscript(saved.getString(STATE_TRANSCRIPT));
            return;
        }
        binding.layoutExamplePrompts.setVisibility(View.VISIBLE);
        checkPermissionAndStart();
    }

    @Override
    protected void render() { }

    private void setupListeners() {
        binding.btnMicTrigger.setOnClickListener(v -> {
            if (analyzing) return;
            if (isListening) stopListening(); else checkPermissionAndStart();
        });
        binding.btnGrantPermission.setOnClickListener(v -> permissionLauncher.launch(Manifest.permission.RECORD_AUDIO));
        binding.btnRetryOnError.setOnClickListener(v -> {
            binding.layoutVoiceError.setVisibility(View.GONE);
            checkPermissionAndStart();
        });
        binding.btnManualFromVoice.setOnClickListener(v -> openManualForm(transcript()));
        binding.btnSystemSpeechFromError.setOnClickListener(v -> launchSystemSpeechRecognizer());
        binding.tvVoiceTranscript.setOnClickListener(v -> {
            if (!analyzing && !isListening && transcript() != null) showEditTranscriptDialog();
        });
    }

    private void setupExamplePromptChips() {
        binding.chipPromptLunch.setOnClickListener(v -> simulatePrompt("Ăn trưa 45k"));
        binding.chipPromptCoffee.setOnClickListener(v -> simulatePrompt("Cà phê 30k"));
        binding.chipPromptGas.setOnClickListener(v -> simulatePrompt("Đổ xăng 50k"));
        binding.chipPromptSalary.setOnClickListener(v -> simulatePrompt("Thu lương 15 triệu"));
        binding.chipPromptTransfer.setOnClickListener(v -> simulatePrompt("Chuyển 200k vào Momo"));
        binding.chipPromptYesterday.setOnClickListener(v -> simulatePrompt("Hôm qua mua sách 120k"));
    }

    private void simulatePrompt(String transcript) {
        stopListening();
        analyze(Collections.singletonList(transcript));
    }

    private void showVoiceHelpDialog() {
        BottomSheetDialog dialog = new BottomSheetDialog(this);
        View sheetView = getLayoutInflater().inflate(R.layout.sheet_voice_help, null);
        sheetView.findViewById(R.id.btnHelpClose).setOnClickListener(v -> dialog.dismiss());
        sheetView.findViewById(R.id.btnHelpGotIt).setOnClickListener(v -> dialog.dismiss());
        dialog.setContentView(sheetView);
        dialog.show();
    }

    private void startRotatingHints() {
        stopRotatingHints();
        rotatingHintIndex = 0;
        binding.tvRotatingHint.setText(ROTATING_HINT_RES_IDS[0]);
        binding.tvRotatingHint.setAlpha(1f);
        rotatingHintHandler.postDelayed(rotatingHintRunnable, 2500);
    }

    private void stopRotatingHints() {
        rotatingHintHandler.removeCallbacks(rotatingHintRunnable);
    }

    private void checkPermissionAndStart() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            binding.layoutPermissionRationale.setVisibility(View.GONE);
            startListening();
        } else {
            binding.layoutPermissionRationale.setVisibility(View.VISIBLE);
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO);
        }
    }

    private void startListening() {
        binding.layoutVoiceError.setVisibility(View.GONE);
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            launchSystemSpeechRecognizer();
            return;
        }
        stopListening();
        try {
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this);
        } catch (Exception e) {
            launchSystemSpeechRecognizer();
            return;
        }

        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "vi-VN");
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "vi-VN");
        intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
        intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1 + MAX_ALTERNATIVES);

        speechRecognizer.setRecognitionListener(new RecognitionListener() {
            private boolean isUiDestroyed() {
                return isFinishing() || isDestroyed() || binding == null;
            }

            @Override public void onReadyForSpeech(Bundle params) {
                if (isUiDestroyed()) return;
                isListening = true;
                smoothedRmsScale = 1.0f;
                binding.tvVoiceStatus.setText(R.string.voice_state_listening);
                showIdleMic();
                startPulseAnimation();
                startRotatingHints();
                HapticHelper.tick(VoiceTransactionActivity.this);
            }

            @Override public void onBeginningOfSpeech() { stopRotatingHints(); }

            @Override public void onRmsChanged(float rmsdB) {
                if (isUiDestroyed()) return;
                float target = 1.0f + Math.min(0.18f, Math.max(0f, rmsdB) * 0.015f);
                smoothedRmsScale = smoothedRmsScale * 0.7f + target * 0.3f;
                binding.viewPulseRingInner.animate()
                        .scaleX(smoothedRmsScale)
                        .scaleY(smoothedRmsScale)
                        .setDuration(120)
                        .start();
            }

            @Override public void onBufferReceived(byte[] buffer) { }

            @Override public void onEndOfSpeech() {
                if (isUiDestroyed()) return;
                isListening = false;
                stopPulseAnimation();
                stopRotatingHints();
                binding.tvVoiceStatus.setText(R.string.voice_state_processing);
                showBusyMic();
                HapticHelper.doubleTick(VoiceTransactionActivity.this);
            }

            @Override public void onError(int error) {
                if (isUiDestroyed()) return;
                isListening = false;
                stopPulseAnimation();
                stopRotatingHints();
                showIdleMic();
                consecutiveErrorCount++;
                binding.btnSystemSpeechFromError.setVisibility(consecutiveErrorCount >= 2 ? View.VISIBLE : View.GONE);
                showErrorUi(getErrorMessage(error));
            }

            @Override public void onResults(Bundle results) {
                if (isUiDestroyed()) return;
                isListening = false;
                stopPulseAnimation();
                showIdleMic();
                ArrayList<String> matches = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                if (matches != null && !matches.isEmpty()) {
                    consecutiveErrorCount = 0;
                    binding.btnSystemSpeechFromError.setVisibility(View.GONE);
                    analyze(matches);
                } else {
                    consecutiveErrorCount++;
                    if (consecutiveErrorCount >= 2) binding.btnSystemSpeechFromError.setVisibility(View.VISIBLE);
                    showErrorUi(getString(R.string.voice_error_no_match));
                }
            }

            @Override public void onPartialResults(Bundle partialResults) {
                if (isUiDestroyed()) return;
                ArrayList<String> partial = partialResults.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                if (partial != null && !partial.isEmpty()) showTranscript(partial.get(0));
            }

            @Override public void onEvent(int eventType, Bundle params) { }
        });
        speechRecognizer.startListening(intent);
    }

    private void launchSystemSpeechRecognizer() {
        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "vi-VN");
        intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1 + MAX_ALTERNATIVES);
        intent.putExtra(RecognizerIntent.EXTRA_PROMPT, getString(R.string.voice_input_subtitle));
        try {
            systemSpeechLauncher.launch(intent);
        } catch (Exception e) {
            showErrorUi(getString(R.string.voice_error_not_available));
        }
    }

    /** Best result first, then up to three alternatives, each cut to the contract's 500 characters. */
    static ArrayList<String> clean(List<String> matches) {
        ArrayList<String> out = new ArrayList<>();
        for (String match : matches) {
            if (match == null || match.trim().isEmpty()) continue;
            String text = match.trim();
            if (text.length() > MAX_CHARS) text = text.substring(0, MAX_CHARS);
            if (!out.contains(text)) out.add(text);
            if (out.size() == 1 + MAX_ALTERNATIVES) break;
        }
        return out;
    }

    private void analyze(List<String> matches) {
        candidates = clean(matches);
        if (candidates.isEmpty()) { showErrorUi(getString(R.string.voice_error_no_match)); return; }
        analyzing = true;
        binding.layoutExamplePrompts.setVisibility(View.GONE);
        binding.layoutVoiceError.setVisibility(View.GONE);
        showTranscript(candidates.get(0));
        binding.tvVoiceStatus.setText(R.string.ai_voice_analyzing);
        showBusyMic();
        request.cancel();
        request = FintrackApplication.container(this).aiRepository().voice(candidates.get(0),
                new ArrayList<>(candidates.subList(1, candidates.size())), this::onVoiceResult);
    }

    private void onVoiceResult(Resource<AiApiService.VoiceResponse> result) {
        analyzing = false;
        showIdleMic();
        if (result.getStatus() == Resource.Status.SUCCESS) {
            AiApiService.VoiceResponse body = result.getData();
            if (body.draft != null) {
                startActivity(AiDrafts.reviewIntent(this, body.draft));
                finish();
            } else {
                // NOT_A_TRANSACTION: offer to speak again, edit transcript, or type it in.
                showErrorUi(R.string.voice_state_idle, getString(R.string.ai_voice_not_transaction));
            }
            return;
        }
        AppError error = result.getError();
        Integer status = error.httpStatus;
        if (status != null && status >= 500 || error.category == AppError.Category.NETWORK) {
            // AI unavailable: a blank form with what the user said kept in the note (issue #35 §2).
            openManualForm(transcript());
            return;
        }
        showErrorUi(R.string.voice_state_idle, AiDrafts.errorText(this, error));
    }

    private String transcript() {
        return candidates.isEmpty() ? null : candidates.get(0);
    }

    private void showEditTranscriptDialog() {
        String current = transcript();
        if (current == null) return;
        EditText input = new EditText(this);
        input.setText(current);
        input.setSelection(current.length());
        int pad = getResources().getDimensionPixelSize(R.dimen.spacing_16);
        android.widget.FrameLayout container = new android.widget.FrameLayout(this);
        container.setPadding(pad, pad / 2, pad, 0);
        container.addView(input);
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.voice_edit_transcript_title)
                .setView(container)
                .setPositiveButton(R.string.voice_edit_transcript_action, (d, w) -> {
                    String edited = input.getText().toString().trim();
                    if (!edited.isEmpty()) analyze(Collections.singletonList(edited));
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void showTranscript(String text) {
        binding.tvVoiceTranscript.setVisibility(View.VISIBLE);
        binding.tvVoiceTranscript.setText(String.format("\"%s\"", text));
    }

    private void showIdleMic() {
        binding.pbVoiceLoading.setVisibility(View.GONE);
        binding.ivMicIcon.setVisibility(View.VISIBLE);
    }

    private void showBusyMic() {
        binding.pbVoiceLoading.setVisibility(View.VISIBLE);
        binding.ivMicIcon.setVisibility(View.INVISIBLE);
    }

    private void stopListening() {
        isListening = false;
        stopPulseAnimation();
        stopRotatingHints();
        if (speechRecognizer != null) {
            try {
                speechRecognizer.cancel();
                speechRecognizer.destroy();
            } catch (Exception ignored) { }
            speechRecognizer = null;
        }
    }

    private void startPulseAnimation() {
        binding.viewPulseRingOuter.setVisibility(View.VISIBLE);
        binding.viewPulseRingInner.setVisibility(View.VISIBLE);
        AlphaAnimation pulse = new AlphaAnimation(0.25f, 0.55f);
        pulse.setDuration(1400);
        pulse.setInterpolator(new AccelerateDecelerateInterpolator());
        pulse.setRepeatMode(Animation.REVERSE);
        pulse.setRepeatCount(Animation.INFINITE);
        binding.viewPulseRingOuter.startAnimation(pulse);
    }

    private void stopPulseAnimation() {
        binding.viewPulseRingOuter.clearAnimation();
        binding.viewPulseRingOuter.setVisibility(View.INVISIBLE);
        binding.viewPulseRingInner.animate().cancel();
        smoothedRmsScale = 1.0f;
        binding.viewPulseRingInner.setScaleX(1f);
        binding.viewPulseRingInner.setScaleY(1f);
        binding.viewPulseRingInner.setVisibility(View.INVISIBLE);
    }

    private void showErrorUi(String message) {
        showErrorUi(R.string.voice_state_error, message);
    }

    private void showErrorUi(int statusResId, String message) {
        binding.tvVoiceStatus.setText(statusResId);
        binding.layoutVoiceError.setVisibility(View.VISIBLE);
        binding.tvVoiceErrorMessage.setText(message);
    }

    private String getErrorMessage(int errorCode) {
        switch (errorCode) {
            case SpeechRecognizer.ERROR_NETWORK:
            case SpeechRecognizer.ERROR_NETWORK_TIMEOUT:
                return getString(R.string.voice_error_network);
            case SpeechRecognizer.ERROR_AUDIO:
                return getString(R.string.voice_error_audio);
            default:
                return getString(R.string.voice_error_no_match);
        }
    }

    private void openManualForm(String note) {
        Intent intent = new Intent(this, TransactionFormActivity.class);
        if (note != null) intent.putExtra(TransactionFormActivity.EXTRA_NOTE, note);
        startActivity(intent);
        finish();
    }

    @Override
    protected void onStop() {
        stopListening();
        stopRotatingHints();
        super.onStop();
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        out.putString(STATE_TRANSCRIPT, transcript());
        out.putStringArrayList(STATE_CANDIDATES, candidates);
        out.putBoolean(STATE_ANALYZING, analyzing);
    }

    @Override
    protected void onDestroy() {
        stopListening();
        stopRotatingHints();
        request.cancel();
        super.onDestroy();
    }
}
