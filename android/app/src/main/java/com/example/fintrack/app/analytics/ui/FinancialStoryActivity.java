package com.example.fintrack.app.analytics.ui;

import android.animation.ValueAnimator;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.accessibility.AccessibilityManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.LinearLayout;

import androidx.activity.EdgeToEdge;
import androidx.activity.SystemBarStyle;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.lifecycle.ViewModelProvider;

import com.example.fintrack.R;
import com.example.fintrack.app.FintrackApplication;
import com.example.fintrack.app.analytics.remote.AnalyticsResponse;
import com.example.fintrack.app.analytics.util.AnalyticsFormat;
import com.example.fintrack.app.analytics.util.AnalyticsPeriod;
import com.example.fintrack.app.analytics.util.FinancialStoryContent;
import com.example.fintrack.app.analytics.util.FinancialStoryContent.Chapter;
import com.example.fintrack.app.analytics.util.FinancialStoryContent.Kind;
import com.example.fintrack.app.analytics.util.FinancialStoryContent.Tone;
import com.example.fintrack.app.analytics.viewmodel.AnalyticsViewModel;
import com.example.fintrack.app.core.network.Resource;
import com.example.fintrack.app.core.session.SessionSnapshot;
import com.example.fintrack.app.core.ui.SessionExpiry;
import com.example.fintrack.app.finance.ui.FinanceErrors;
import com.example.fintrack.app.finance.ui.FinanceUi;
import com.example.fintrack.databinding.ActivityFinancialStoryBinding;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.List;

public class FinancialStoryActivity extends AppCompatActivity {
    public static final String EXTRA_MONTH = "story_month";

    private static final String STATE_CHAPTER = "chapter";
    private static final int BRAND_BACKGROUND = 0xFF16492F;
    private static final int BRAND_ACCENT = 0xFFD9EDBC;

    private ActivityFinancialStoryBinding binding;
    private AnalyticsViewModel model;
    private AnalyticsResponse report;
    private SessionSnapshot origin;

    private List<Chapter> chapters = Collections.emptyList();
    private String storyMonth;
    private int currentChapter = 0;

    private int accentColor = BRAND_ACCENT;
    private ValueAnimator highlightAnimator;

    private float touchStartX, touchStartY;
    private boolean swipeEligible;
    private long touchStartTime;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        EdgeToEdge.enable(this, SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT));
        super.onCreate(savedInstanceState);

        origin = FintrackApplication.container(this).sessionStore().current();
        if (!authenticated()) return;

        binding = ActivityFinancialStoryBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        FinanceUi.edgeToEdgeInsets(binding.getRoot());

        applyTone(Tone.BRAND);
        setupListeners();

        storyMonth = getIntent().getStringExtra(EXTRA_MONTH);

        if (!validMonth(storyMonth)) {
            showError(getString(R.string.financial_report_story_unavailable), false);
            return;
        }

        binding.tvStoryMonthLabel.setText(FinanceUi.monthLabel(this, storyMonth));

        if (savedInstanceState != null) {
            currentChapter = Math.max(0,
                    savedInstanceState.getInt(STATE_CHAPTER, 0));
        }

        model = new ViewModelProvider(this,
                FintrackApplication.container(this).viewModelFactory())
                .get(AnalyticsViewModel.class);

        model.report().observe(this, this::renderState);

        if (model.report().getValue() == null) {
            model.load(storyMonth);
        }
    }

    private void setupListeners() {
        binding.btnCloseStory.setOnClickListener(v -> finish());
        binding.btnStoryFinish.setOnClickListener(v -> finish());
        binding.btnCloseEmptyStory.setOnClickListener(v -> finish());

        binding.btnRetryStory.setOnClickListener(v -> {
            if (model != null) model.load(storyMonth);
        });

        binding.btnStoryOpenReport.setOnClickListener(v -> openReport());

        binding.tvStoryNavigationHint.setOnClickListener(v ->
                changeChapter(currentChapter + 1));

        ViewCompat.addAccessibilityAction(
                binding.scrollFinancialStory,
                getString(R.string.btn_prev),
                (view, args) -> changeChapter(currentChapter - 1));

        ViewCompat.addAccessibilityAction(
                binding.scrollFinancialStory,
                getString(R.string.btn_next),
                (view, args) -> changeChapter(currentChapter + 1));
    }

    private void renderState(Resource<AnalyticsResponse> resource) {
        if (!authenticated() || resource == null) return;

        switch (resource.getStatus()) {
            case LOADING:
                cancelAnimations();
                report = null;
                chapters = Collections.emptyList();

                applyTone(Tone.BRAND);
                showState(binding.layoutStoryLoading);
                break;

            case SUCCESS:
                renderReport(resource.getData());
                break;

            case ERROR:
                report = null;
                chapters = Collections.emptyList();

                showError(getString(FinanceUi.error(
                        FinanceErrors.problem(resource.getError()))), true);
                break;
        }
    }

    private void renderReport(AnalyticsResponse data) {
        if (data == null || !storyMonth.equals(data.month)) {
            showError(getString(R.string.financial_story_error), true);
            return;
        }

        String latestCompletedMonth = AnalyticsPeriod.latestCompletedMonth(
                data.snapshotAt, data.timeZone);

        if (latestCompletedMonth == null
                || storyMonth.compareTo(latestCompletedMonth) > 0) {
            showError(getString(R.string.financial_report_story_unavailable), false);
            return;
        }

        report = data;
        chapters = FinancialStoryContent.build(this, report);

        if (chapters.isEmpty()) {
            applyTone(Tone.BRAND);
            showState(binding.layoutStoryEmpty);
            return;
        }

        currentChapter = Math.min(currentChapter, chapters.size() - 1);

        showState(binding.layoutStoryContent);
        renderChapter(true, 0);
    }

    private void showState(View active) {
        FinanceUi.visible(binding.layoutStoryContent,
                active == binding.layoutStoryContent);

        FinanceUi.visible(binding.layoutStoryLoading,
                active == binding.layoutStoryLoading);

        FinanceUi.visible(binding.layoutStoryError,
                active == binding.layoutStoryError);

        FinanceUi.visible(binding.layoutStoryEmpty,
                active == binding.layoutStoryEmpty);

        FinanceUi.visible(binding.containerStoryProgress,
                active == binding.layoutStoryContent);
    }

    private void showError(String message, boolean retry) {
        cancelAnimations();
        applyTone(Tone.BRAND);

        binding.tvStoryError.setText(message);
        FinanceUi.visible(binding.btnRetryStory, retry);

        showState(binding.layoutStoryError);
    }

    private boolean changeChapter(int index) {
        if (report == null || chapters.isEmpty()
                || index < 0 || index >= chapters.size()
                || index == currentChapter) {
            return false;
        }

        int direction = index > currentChapter ? 1 : -1;

        currentChapter = index;
        renderChapter(true, direction);

        return true;
    }

    private void renderChapter(boolean animate, int direction) {
        if (chapters.isEmpty()) return;

        cancelAnimations();

        Chapter chapter = chapters.get(currentChapter);

        applyTone(chapter.tone);

        binding.tvStoryChapterLabel.setText(chapterLabel(chapter.kind));
        binding.ivStoryIcon.setImageResource(chapter.icon);
        binding.tvStoryTitle.setText(chapter.title);

        binding.tvStoryHighlight.setText(chapter.highlight);
        binding.tvStoryBody.setText(chapter.body);
        binding.tvStoryNote.setText(chapter.note);

        boolean isBudget = chapter.kind == Kind.BUDGET;
        boolean isMoment = chapter.kind == Kind.MOMENT;
        boolean isEnding = chapter.kind == Kind.ENDING;
        boolean isIntro = chapter.kind == Kind.INTRO;

        FinanceUi.visible(binding.tvStoryHighlight,
                !isBudget && !chapter.highlight.isEmpty());

        FinanceUi.visible(binding.tvStoryBody,
                !isBudget && !chapter.body.isEmpty());

        FinanceUi.visible(binding.tvStoryNote,
                !chapter.note.isEmpty());

        FinanceUi.visible(binding.viewStoryDivider,
                !chapter.note.isEmpty() && !isMoment && !isBudget);

        FinanceUi.visible(binding.storyWeekTimeline, isMoment);
        FinanceUi.visible(binding.storyBudgetRing, isBudget);

        FinanceUi.visible(binding.layoutStoryEndingActions, isEnding);
        FinanceUi.visible(binding.tvStoryNavigationHint, !isEnding);

        binding.tvStoryNavigationHint.setText(isIntro
                ? R.string.story_v2_start
                : R.string.story_v2_continue);

        binding.tvStoryHighlight.setTextSize(isIntro
                ? 24f : chapter.kind == Kind.CASH_FLOW ? 40f : 48f);

        binding.tvStoryTitle.setTextSize(
                chapter.kind == Kind.BUDGET ? 26f : 30f);

        binding.tvStoryNote.setTypeface(Typeface.DEFAULT,
                isEnding ? Typeface.ITALIC : Typeface.NORMAL);

        if (isMoment) {
            binding.storyWeekTimeline.setData(
                    report.weeks, chapter.weekNumber, accentColor);
        }

        if (isBudget) {
            binding.storyBudgetRing.setData(
                    chapter.percentage, accentColor);
        }

        renderProgress();

        binding.scrollFinancialStory.scrollTo(0, 0);
        binding.scrollFinancialStory.post(() ->
                binding.scrollFinancialStory.scrollTo(0, 0));

        if (animate && !isTouchExplorationEnabled()) {
            animateChapter(chapter, direction);
        }
    }

    private int chapterLabel(Kind kind) {
        switch (kind) {
            case CASH_FLOW: return R.string.story_v2_label_flow;
            case CATEGORY: return R.string.story_v2_label_category;
            case MOMENT: return R.string.story_v2_label_moment;
            case BUDGET: return R.string.story_v2_label_budget;
            case ADVICE: return R.string.story_v2_label_advice;
            case ENDING: return R.string.story_v2_label_ending;
            default: return R.string.story_v2_label_intro;
        }
    }

    private void renderProgress() {
        binding.containerStoryProgress.removeAllViews();

        for (int i = 0; i < chapters.size(); i++) {
            View segment = new View(this);

            LinearLayout.LayoutParams params =
                    new LinearLayout.LayoutParams(
                            0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);

            if (i < chapters.size() - 1) params.setMarginEnd(dp(5));

            segment.setLayoutParams(params);

            GradientDrawable background = new GradientDrawable();
            background.setCornerRadius(dp(4));
            background.setColor(i <= currentChapter
                    ? accentColor : 0x40FFFFFF);

            segment.setBackground(background);

            binding.containerStoryProgress.addView(segment);
        }

        binding.containerStoryProgress.setContentDescription(
                getString(R.string.story_v2_step,
                        currentChapter + 1, chapters.size()));
    }

    private void applyTone(Tone tone) {
        int background;

        switch (tone) {
            case POSITIVE:
                background = 0xFF285C43;
                accentColor = 0xFFD9EDBC;
                break;

            case NEUTRAL:
                background = 0xFF48574F;
                accentColor = 0xFFDDE8DF;
                break;

            case DISCOVERY:
                background = 0xFF203F64;
                accentColor = 0xFFC6DFFB;
                break;

            case MOMENT:
                background = 0xFF493D69;
                accentColor = 0xFFE1D3FF;
                break;

            case WARNING:
                background = 0xFF65512B;
                accentColor = 0xFFFFE0A0;
                break;

            case CAUTION:
                background = 0xFF663E2C;
                accentColor = 0xFFFFDBAC;
                break;

            default:
                background = BRAND_BACKGROUND;
                accentColor = BRAND_ACCENT;
        }

        binding.getRoot().setBackgroundColor(background);

        binding.tvStoryMonthLabel.setTextColor(accentColor);
        binding.tvStoryChapterLabel.setTextColor(accentColor);
        binding.tvStoryHighlight.setTextColor(accentColor);
        binding.tvStoryNote.setTextColor(accentColor);
        binding.tvStoryNavigationHint.setTextColor(accentColor);
        binding.tvStoryBrand.setTextColor(accentColor);

        binding.ivStoryIcon.setImageTintList(
                ColorStateList.valueOf(accentColor));

        getWindow().setStatusBarColor(background);
        getWindow().setNavigationBarColor(background);

        WindowInsetsControllerCompat controller =
                WindowCompat.getInsetsController(
                        getWindow(), binding.getRoot());

        controller.setAppearanceLightStatusBars(false);
        controller.setAppearanceLightNavigationBars(false);
    }

    private void animateChapter(Chapter chapter, int direction) {
        View slide = binding.containerStorySlide;

        slide.setAlpha(0f);
        slide.setTranslationX(dp(24) * direction);

        slide.animate()
                .alpha(1f)
                .translationX(0f)
                .setDuration(280)
                .setInterpolator(new DecelerateInterpolator())
                .start();

        binding.ivStoryIcon.setScaleX(0.75f);
        binding.ivStoryIcon.setScaleY(0.75f);
        binding.ivStoryIcon.setAlpha(0f);

        binding.ivStoryIcon.animate()
                .scaleX(1f)
                .scaleY(1f)
                .alpha(1f)
                .setDuration(450)
                .setStartDelay(80)
                .setInterpolator(new DecelerateInterpolator())
                .start();

        reveal(binding.tvStoryChapterLabel, 40);
        reveal(binding.tvStoryTitle, 160);
        reveal(binding.tvStoryHighlight, 260);
        reveal(binding.tvStoryBody, 380);
        reveal(binding.storyWeekTimeline, 420);
        reveal(binding.storyBudgetRing, 320);
        reveal(binding.tvStoryNote, 500);
        reveal(binding.layoutStoryEndingActions, 550);

        animateHighlight(chapter);
    }

    private void reveal(View view, long delay) {
        if (view.getVisibility() != View.VISIBLE) return;

        view.setAlpha(0f);
        view.setTranslationY(dp(12));

        view.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(delay)
                .setDuration(350)
                .setInterpolator(new DecelerateInterpolator())
                .start();
    }

    private void animateHighlight(Chapter chapter) {
        boolean isCashFlow = chapter.kind == Kind.CASH_FLOW;

        boolean isPercent = chapter.kind == Kind.CATEGORY
                || chapter.kind == Kind.MOMENT
                || chapter.kind == Kind.BUDGET;

        if (!isCashFlow && !isPercent) return;
        if (isPercent && chapter.percentage == null) return;

        BigDecimal target = isCashFlow
                ? BigDecimal.valueOf(report.monthlyFlow.netDifferenceMinor)
                : chapter.percentage;

        highlightAnimator = ValueAnimator.ofFloat(0f, 1f);
        highlightAnimator.setDuration(850);
        highlightAnimator.setStartDelay(250);
        highlightAnimator.setInterpolator(new DecelerateInterpolator());

        highlightAnimator.addUpdateListener(animator -> {
            float fraction = (float) animator.getAnimatedValue();

            BigDecimal value = target.multiply(
                    BigDecimal.valueOf(fraction));

            if (chapter.kind == Kind.BUDGET) {
                binding.storyBudgetRing.setData(value, accentColor);

            } else if (isCashFlow) {
                binding.tvStoryHighlight.setText(
                        AnalyticsFormat.signedMoney(value.longValue()));

            } else {
                binding.tvStoryHighlight.setText(
                        AnalyticsFormat.percent(value));
            }
        });

        highlightAnimator.start();
    }

    private void cancelAnimations() {
        if (highlightAnimator != null) {
            highlightAnimator.cancel();
            highlightAnimator = null;
        }

        if (binding == null) return;

        resetAnimation(binding.containerStorySlide);
        resetAnimation(binding.ivStoryIcon);
        resetAnimation(binding.tvStoryChapterLabel);
        resetAnimation(binding.tvStoryTitle);
        resetAnimation(binding.tvStoryHighlight);
        resetAnimation(binding.tvStoryBody);
        resetAnimation(binding.tvStoryNote);
        resetAnimation(binding.storyWeekTimeline);
        resetAnimation(binding.storyBudgetRing);
        resetAnimation(binding.layoutStoryEndingActions);
    }

    private void resetAnimation(View view) {
        view.animate().cancel();
        view.animate().setStartDelay(0);

        view.setAlpha(1f);
        view.setScaleX(1f);
        view.setScaleY(1f);
        view.setTranslationX(0f);
        view.setTranslationY(0f);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        if (binding == null || report == null || chapters.isEmpty()
                || binding.layoutStoryContent.getVisibility() != View.VISIBLE
                || isTouchExplorationEnabled()) {
            return super.dispatchTouchEvent(event);
        }

        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                touchStartX = event.getRawX();
                touchStartY = event.getRawY();
                touchStartTime = event.getEventTime();

                swipeEligible = insideStory(
                        touchStartX, touchStartY);
                break;

            case MotionEvent.ACTION_MOVE:
                float moveX = event.getRawX() - touchStartX;
                float moveY = event.getRawY() - touchStartY;

                if (Math.abs(moveY) > dp(20)
                        && Math.abs(moveY) > Math.abs(moveX)) {
                    swipeEligible = false;
                }
                break;

            case MotionEvent.ACTION_POINTER_DOWN:
            case MotionEvent.ACTION_CANCEL:
                swipeEligible = false;
                break;

            case MotionEvent.ACTION_UP:
                float dx = event.getRawX() - touchStartX;
                float dy = event.getRawY() - touchStartY;

                int slop = ViewConfiguration.get(this)
                        .getScaledTouchSlop();

                boolean swipe = swipeEligible
                        && Math.abs(dx) >= dp(64)
                        && Math.abs(dx) > Math.abs(dy) * 1.5f;

                boolean tap = swipeEligible
                        && Math.abs(dx) < slop
                        && Math.abs(dy) < slop
                        && event.getEventTime() - touchStartTime < 500;

                swipeEligible = false;

                if (swipe || tap) {
                    int direction = swipe
                            ? (dx < 0 ? 1 : -1)
                            : (isRightHalf(touchStartX) ? 1 : -1);

                    MotionEvent cancel = MotionEvent.obtain(event);
                    cancel.setAction(MotionEvent.ACTION_CANCEL);
                    super.dispatchTouchEvent(cancel);
                    cancel.recycle();

                    changeChapter(currentChapter + direction);
                    return true;
                }
                break;
        }

        return super.dispatchTouchEvent(event);
    }

    private boolean insideStory(float x, float y) {
        View view = binding.scrollFinancialStory;
        int[] location = new int[2];

        view.getLocationOnScreen(location);

        return x >= location[0]
                && x < location[0] + view.getWidth()
                && y >= location[1]
                && y < location[1] + view.getHeight();
    }

    private boolean isRightHalf(float x) {
        View view = binding.scrollFinancialStory;
        int[] location = new int[2];

        view.getLocationOnScreen(location);

        return x >= location[0] + view.getWidth() / 2f;
    }

    private boolean isTouchExplorationEnabled() {
        AccessibilityManager manager =
                (AccessibilityManager) getSystemService(ACCESSIBILITY_SERVICE);

        return manager != null && manager.isTouchExplorationEnabled();
    }

    private void openReport() {
        if (report == null || !validMonth(storyMonth)) return;

        Intent result = new Intent()
                .putExtra(EXTRA_MONTH, storyMonth);

        setResult(RESULT_OK, result);
        finish();
    }

    private boolean validMonth(String month) {
        if (month == null
                || !month.matches("[0-9]{4}-(0[1-9]|1[0-2])")) {
            return false;
        }

        int year = Integer.parseInt(month.substring(0, 4));

        return year >= 1 && year <= 9998;
    }

    private int dp(float value) {
        return Math.round(value * getResources()
                .getDisplayMetrics().density);
    }

    private boolean authenticated() {
        return !isFinishing()
                && !SessionExpiry.redirectIfEnded(this, origin);
    }

    @Override
    protected void onResume() {
        super.onResume();

        if (origin != null) authenticated();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);

        outState.putInt(STATE_CHAPTER, currentChapter);
    }

    @Override
    protected void onDestroy() {
        cancelAnimations();

        super.onDestroy();
    }
}