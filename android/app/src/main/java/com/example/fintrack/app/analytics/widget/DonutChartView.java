package com.example.fintrack.app.analytics.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;

import androidx.core.content.ContextCompat;

import com.example.fintrack.R;
import com.example.fintrack.app.analytics.remote.AnalyticsResponse;
import com.example.fintrack.app.analytics.util.AnalyticsFormat;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

public class DonutChartView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF bounds = new RectF();
    private final List<AnalyticsResponse.CategoryExpense> categories = new ArrayList<>();
    private final Map<String, Integer> colors = new HashMap<>();
    private final GestureDetector gestures;

    private String selectedCategoryId;
    private Consumer<String> selectionListener;
    private long total;
    private float centerX, centerY, radius, strokeWidth;

    public DonutChartView(Context context) {
        this(context, null);
    }

    public DonutChartView(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public DonutChartView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);

        gestures = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDown(MotionEvent event) {
                return true;
            }

            @Override
            public boolean onSingleTapUp(MotionEvent event) {
                return selectAt(event.getX(), event.getY());
            }
        });

        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
    }

    public void setData(List<AnalyticsResponse.CategoryExpense> data,
                        Map<String, Integer> categoryColors) {
        categories.clear();
        colors.clear();
        total = 0;

        if (data != null) {
            for (AnalyticsResponse.CategoryExpense item : data) {
                if (item.amountMinor <= 0) continue;
                categories.add(item);
                total += item.amountMinor;
            }
        }

        if (categoryColors != null) colors.putAll(categoryColors);

        if (selectedCategory() == null) selectedCategoryId = null;

        updateDescription();
        invalidate();
    }

    public void setOnCategorySelectedListener(Consumer<String> listener) {
        selectionListener = listener;
    }

    public void setSelectedCategory(String categoryId) {
        selectedCategoryId = categoryId;

        if (selectedCategory() == null) selectedCategoryId = null;

        updateDescription();
        invalidate();
    }

    private AnalyticsResponse.CategoryExpense selectedCategory() {
        if (selectedCategoryId == null) return null;

        for (AnalyticsResponse.CategoryExpense item : categories) {
            if (selectedCategoryId.equals(item.categoryId)) return item;
        }

        return null;
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int size = Math.round(dp(240));

        setMeasuredDimension(
                resolveSize(size, widthMeasureSpec),
                resolveSize(size, heightMeasureSpec)
        );
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);

        float width = getWidth() - getPaddingLeft() - getPaddingRight();
        float height = getHeight() - getPaddingTop() - getPaddingBottom();
        float size = Math.min(width, height);

        if (size <= dp(32)) return;

        centerX = getPaddingLeft() + width / 2f;
        centerY = getPaddingTop() + height / 2f;

        strokeWidth = size * 0.15f;
        radius = size / 2f - strokeWidth / 2f - dp(8);

        bounds.set(centerX - radius, centerY - radius,
                centerX + radius, centerY + radius);

        drawRing(canvas);
        drawCenter(canvas);
    }

    private void drawRing(Canvas canvas) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.BUTT);
        paint.setStrokeWidth(strokeWidth);
        paint.setColor(color(R.color.divider_light));

        canvas.drawCircle(centerX, centerY, radius, paint);

        if (total <= 0) return;

        float start = -90f;

        for (AnalyticsResponse.CategoryExpense item : categories) {
            float sweep = (float) (item.amountMinor * 360d / total);
            boolean selected = item.categoryId.equals(selectedCategoryId);

            int segmentColor = colors.getOrDefault(item.categoryId,
                    color(R.color.color_primary));

            paint.setColor(segmentColor);
            paint.setAlpha(selectedCategoryId == null || selected ? 255 : 75);
            paint.setStrokeWidth(selected ? strokeWidth + dp(6) : strokeWidth);

            canvas.drawArc(bounds, start, sweep, false, paint);
            start += sweep;
        }

        paint.setAlpha(255);
    }

    private void drawCenter(Canvas canvas) {
        AnalyticsResponse.CategoryExpense selected = selectedCategory();

        String label = selected == null
                ? getContext().getString(R.string.analytics_chart_total_expense)
                : selected.name;

        String amount = AnalyticsFormat.money(
                selected == null ? total : selected.amountMinor);

        float maxWidth = Math.max(dp(16), (radius - strokeWidth / 2f) * 1.8f);

        paint.setStyle(Paint.Style.FILL);
        paint.setTextAlign(Paint.Align.CENTER);

        paint.setColor(color(R.color.text_secondary));
        paint.setTypeface(Typeface.DEFAULT);
        fitText(label, sp(13), maxWidth);

        canvas.drawText(label, centerX, centerY - dp(7), paint);

        paint.setColor(color(R.color.text_primary));
        paint.setTypeface(Typeface.DEFAULT_BOLD);
        fitText(amount, sp(20), maxWidth);

        canvas.drawText(amount, centerX, centerY + dp(18), paint);
    }

    private void fitText(String text, float size, float maxWidth) {
        paint.setTextSize(size);

        float width = paint.measureText(text);

        if (width > maxWidth && width > 0) {
            paint.setTextSize(size * maxWidth / width);
        }
    }

    private boolean selectAt(float x, float y) {
        if (total <= 0) return false;

        float dx = x - centerX;
        float dy = y - centerY;
        double distance = Math.hypot(dx, dy);

        if (distance < radius - strokeWidth / 2f) {
            if (selectedCategoryId == null) return false;
            notifySelection(null);
            return true;
        }

        if (distance > radius + strokeWidth / 2f + dp(4)) return false;

        double angle = (Math.toDegrees(Math.atan2(dy, dx)) + 450) % 360;
        double start = 0;

        for (AnalyticsResponse.CategoryExpense item : categories) {
            double sweep = item.amountMinor * 360d / total;

            if (angle >= start && angle < start + sweep) {
                notifySelection(item.categoryId.equals(selectedCategoryId)
                        ? null : item.categoryId);
                return true;
            }

            start += sweep;
        }

        return false;
    }

    private void notifySelection(String id) {
        setSelectedCategory(id);
        performClick();

        if (selectionListener != null) selectionListener.accept(id);
    }

    private void updateDescription() {
        AnalyticsResponse.CategoryExpense selected = selectedCategory();

        String label = selected == null
                ? getContext().getString(R.string.analytics_chart_total_expense)
                : selected.name;

        setContentDescription(label + ": " + AnalyticsFormat.money(
                selected == null ? total : selected.amountMinor));
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        return gestures.onTouchEvent(event);
    }

    @Override
    public boolean performClick() {
        super.performClick();
        return true;
    }

    private int color(int resource) {
        return ContextCompat.getColor(getContext(), resource);
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }

    private float sp(float value) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP,
                value, getResources().getDisplayMetrics());
    }
}