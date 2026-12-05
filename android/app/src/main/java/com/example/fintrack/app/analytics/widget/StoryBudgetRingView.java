package com.example.fintrack.app.analytics.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.View;

import com.example.fintrack.R;
import com.example.fintrack.app.analytics.util.AnalyticsFormat;

import java.math.BigDecimal;

public class StoryBudgetRingView extends View {
    private static final BigDecimal FULL_PERCENT = BigDecimal.valueOf(100);

    private static final int TRACK_COLOR = 0x29FFFFFF;
    private static final int WITHIN_COLOR = Color.rgb(184, 218, 163);
    private static final int EXCEEDED_COLOR = Color.rgb(246, 172, 112);
    private static final int DEFAULT_ACCENT = Color.rgb(217, 237, 188);

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF arcBounds = new RectF();

    private BigDecimal usagePercent;
    private int accentColor = DEFAULT_ACCENT;

    public StoryBudgetRingView(Context context) {
        this(context, null);
    }

    public StoryBudgetRingView(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public StoryBudgetRingView(Context context, AttributeSet attrs,
                               int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        setMinimumHeight(dp(220));
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
    }

    public void setData(BigDecimal usagePercent, int accentColor) {
        this.usagePercent = usagePercent == null
                ? null : usagePercent.max(BigDecimal.ZERO);

        this.accentColor = accentColor;

        setContentDescription(this.usagePercent == null
                ? null
                : getContext().getString(R.string.story_v2_budget_used)
                  + ": " + AnalyticsFormat.percent(this.usagePercent));

        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);

        if (usagePercent == null) return;

        float width = getWidth() - getPaddingLeft() - getPaddingRight();
        float height = getHeight() - getPaddingTop() - getPaddingBottom();
        float size = Math.min(width, height);

        if (size <= 0) return;

        float centerX = getPaddingLeft() + width / 2f;
        float centerY = getPaddingTop() + height / 2f;

        float strokeWidth = size * 0.045f;
        float outerRadius = size * 0.42f;
        float innerRadius = size * 0.34f;

        float within = usagePercent.min(FULL_PERCENT).floatValue();

        float exceeded = usagePercent.subtract(FULL_PERCENT)
                .max(BigDecimal.ZERO)
                .min(FULL_PERCENT)
                .floatValue();

        boolean isExceeded = usagePercent.compareTo(FULL_PERCENT) > 0;

        drawRing(canvas, centerX, centerY,
                innerRadius, strokeWidth, within,
                isExceeded ? WITHIN_COLOR : accentColor);

        if (isExceeded) {
            drawRing(canvas, centerX, centerY,
                    outerRadius, strokeWidth, exceeded, EXCEEDED_COLOR);
        }

        drawCenterText(canvas, centerX, centerY, innerRadius);
    }

    private void drawRing(Canvas canvas, float centerX, float centerY,
                          float radius, float strokeWidth,
                          float percentage, int color) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(strokeWidth);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setColor(TRACK_COLOR);

        canvas.drawCircle(centerX, centerY, radius, paint);

        if (percentage <= 0f) return;

        paint.setColor(color);

        if (percentage >= 100f) {
            canvas.drawCircle(centerX, centerY, radius, paint);
            return;
        }

        arcBounds.set(
                centerX - radius,
                centerY - radius,
                centerX + radius,
                centerY + radius
        );

        canvas.drawArc(arcBounds,
                -90f, percentage * 3.6f, false, paint);
    }

    private void drawCenterText(Canvas canvas, float centerX,
                                float centerY, float radius) {
        String value = AnalyticsFormat.percent(usagePercent);
        String label = getContext().getString(R.string.story_v2_budget_used);

        float availableWidth = radius * 1.65f;

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.WHITE);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTypeface(Typeface.DEFAULT_BOLD);
        paint.setTextSize(Math.min(sp(44), radius * 0.68f));

        fitText(value, availableWidth);

        Paint.FontMetrics metrics = paint.getFontMetrics();

        float baseline = centerY - dp(8)
                - (metrics.ascent + metrics.descent) / 2f;

        canvas.drawText(value, centerX, baseline, paint);

        paint.setColor(accentColor);
        paint.setTypeface(Typeface.DEFAULT);
        paint.setTextSize(Math.min(sp(12), radius * 0.22f));

        fitText(label, availableWidth);

        canvas.drawText(label, centerX,
                centerY + radius * 0.34f, paint);
    }

    private void fitText(String text, float maxWidth) {
        float measured = paint.measureText(text);

        if (measured > maxWidth && measured > 0f) {
            paint.setTextSize(paint.getTextSize() * maxWidth / measured);
        }
    }

    private int dp(float value) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                value, getResources().getDisplayMetrics()));
    }

    private float sp(float value) {
        return TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_SP,
                value, getResources().getDisplayMetrics());
    }
}