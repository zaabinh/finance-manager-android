package com.example.fintrack.app.auth.ui;

import android.animation.Animator;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.View;
import android.view.animation.AccelerateDecelerateInterpolator;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.splashscreen.SplashScreen;

import com.example.fintrack.BuildConfig;
import com.example.fintrack.R;
import com.example.fintrack.app.FintrackApplication;
import com.example.fintrack.app.core.session.SessionSnapshot;
import com.example.fintrack.app.finance.ui.FinanceUi;
import com.example.fintrack.app.main.ui.MainActivity;
import com.example.fintrack.app.setup.ui.SetupWelcomeActivity;
import com.example.fintrack.databinding.ActivitySplashBinding;

import java.util.ArrayList;
import java.util.List;

/**
 * Màn hình chào (Splash Screen) hiển thị nhận diện thương hiệu Đồng và điều hướng theo phiên đăng nhập.
 */
public class SplashActivity extends AppCompatActivity {

    private static final long SPLASH_DELAY_MS = 1500L;
    private static final long DOT_STEP_MS = 280L;
    private static final long DOT_PULSE_DURATION_MS = 560L;
    private static final long DOT_STAGGER_MS = 160L;

    private ActivitySplashBinding binding;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final List<Animator> dotAnimators = new ArrayList<>();
    private int activeDotIndex = 0;
    private boolean navigated = false;

    private final Runnable dotTicker = new Runnable() {
        @Override
        public void run() {
            if (isFinishing() || isDestroyed()) {
                return;
            }
            activeDotIndex = (activeDotIndex + 1) % 3;
            renderDots(activeDotIndex);
            handler.postDelayed(this, DOT_STEP_MS);
        }
    };

    private final Runnable navigateRunnable = this::navigateNext;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        SplashScreen.installSplashScreen(this);
        super.onCreate(savedInstanceState);

        binding = ActivitySplashBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        FinanceUi.insets(findViewById(android.R.id.content));

        binding.tvSplashVersion.setText(getString(R.string.splash_version_format, BuildConfig.VERSION_NAME));
        renderDots(activeDotIndex);
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (!navigated) {
            handler.removeCallbacksAndMessages(null);
            startDotLoadingAnimation();
            handler.postDelayed(dotTicker, DOT_STEP_MS);
            handler.postDelayed(navigateRunnable, SPLASH_DELAY_MS);
        }
    }

    @Override
    protected void onStop() {
        handler.removeCallbacksAndMessages(null);
        stopDotLoadingAnimation();
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        stopDotLoadingAnimation();
        super.onDestroy();
    }

    private void startDotLoadingAnimation() {
        stopDotLoadingAnimation();
        if (binding == null) {
            return;
        }
        float bouncePx = -4f * getResources().getDisplayMetrics().density;
        View[] dots = {binding.viewSplashDot1, binding.viewSplashDot2, binding.viewSplashDot3};
        AccelerateDecelerateInterpolator interpolator = new AccelerateDecelerateInterpolator();

        for (int i = 0; i < dots.length; i++) {
            View dot = dots[i];
            ObjectAnimator scaleX = ObjectAnimator.ofFloat(dot, View.SCALE_X, 0.85f, 1.35f);
            scaleX.setRepeatCount(ValueAnimator.INFINITE);
            scaleX.setRepeatMode(ValueAnimator.REVERSE);

            ObjectAnimator scaleY = ObjectAnimator.ofFloat(dot, View.SCALE_Y, 0.85f, 1.35f);
            scaleY.setRepeatCount(ValueAnimator.INFINITE);
            scaleY.setRepeatMode(ValueAnimator.REVERSE);

            ObjectAnimator translateY = ObjectAnimator.ofFloat(dot, View.TRANSLATION_Y, 0f, bouncePx);
            translateY.setRepeatCount(ValueAnimator.INFINITE);
            translateY.setRepeatMode(ValueAnimator.REVERSE);

            ObjectAnimator alpha = ObjectAnimator.ofFloat(dot, View.ALPHA, 0.45f, 1.0f);
            alpha.setRepeatCount(ValueAnimator.INFINITE);
            alpha.setRepeatMode(ValueAnimator.REVERSE);

            AnimatorSet set = new AnimatorSet();
            set.playTogether(scaleX, scaleY, translateY, alpha);
            set.setDuration(DOT_PULSE_DURATION_MS);
            set.setStartDelay(i * DOT_STAGGER_MS);
            set.setInterpolator(interpolator);
            set.start();
            dotAnimators.add(set);
        }
    }

    private void stopDotLoadingAnimation() {
        for (Animator animator : dotAnimators) {
            animator.cancel();
        }
        dotAnimators.clear();
        if (binding != null) {
            View[] dots = {binding.viewSplashDot1, binding.viewSplashDot2, binding.viewSplashDot3};
            for (View dot : dots) {
                dot.setScaleX(1f);
                dot.setScaleY(1f);
                dot.setTranslationY(0f);
                dot.setAlpha(1f);
            }
        }
    }

    private void renderDots(int activeIndex) {
        if (binding == null) {
            return;
        }
        View[] dots = {binding.viewSplashDot1, binding.viewSplashDot2, binding.viewSplashDot3};
        for (int i = 0; i < dots.length; i++) {
            dots[i].setBackgroundResource(
                    i == activeIndex ? R.drawable.bg_splash_dot_active : R.drawable.bg_splash_dot_inactive
            );
        }
    }

    private void navigateNext() {
        if (navigated || isFinishing() || isDestroyed()) {
            return;
        }
        navigated = true;
        SessionSnapshot session = FintrackApplication.container(this).sessionStore().current();
        Class<?> target;
        if (session.loggedIn && !TextUtils.isEmpty(session.userId)) {
            target = session.setupCompleted ? MainActivity.class : SetupWelcomeActivity.class;
        } else {
            target = LoginActivity.class;
        }
        startActivity(new Intent(this, target));
        finish();
    }
}
