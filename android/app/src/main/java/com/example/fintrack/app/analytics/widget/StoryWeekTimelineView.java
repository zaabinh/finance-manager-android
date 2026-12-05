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
import com.example.fintrack.app.analytics.remote.AnalyticsResponse;

import java.util.ArrayList;
import java.util.List;

public class StoryWeekTimelineView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF bounds = new RectF();
    private final List<AnalyticsResponse.WeekExpense> weeks = new ArrayList<>();

    private static final int DEFAULT_ACCENT = Color.rgb(225, 211, 255);
    private static final int SELECTED_TEXT = Color.rgb(73, 61, 105);
    private static final int INACTIVE_BACKGROUND = 0x33FFFFFF;

    private Integer peakWeekNumber;
    private int accentColor = DEFAULT_ACCENT;

    public StoryWeekTimelineView(Context context) {
        this(context, null);
    }

    public StoryWeekTimelineView(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public StoryWeekTimelineView(Context context, AttributeSet attrs,
                                 int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        setMinimumHeight(dp(96));
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
    }

    public void setData(List<AnalyticsResponse.WeekExpense> data,
                        Integer peakWeekNumber, int accentColor) {
        weeks.clear();

        if (data != null) weeks.addAll(data);

        this.peakWeekNumber = peakWeekNumber;
        this.accentColor = accentColor;

        setContentDescription(peakWeekNumber == null
                ? null
                : getContext().getString(
                R.string.story_v2_week_timeline_description,
                peakWeekNumber));

        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);

        if (weeks.isEmpty()) return;

        float width = getWidth() - getPaddingLeft() - getPaddingRight();
        float height = getHeight() - getPaddingTop() - getPaddingBottom();
        float gap = dp(6);

        float cellWidth = (width - gap * (weeks.size() - 1)) / weeks.size();
        float cellHeight = Math.min(height, dp(80));

        if (cellWidth <= 0 || cellHeight <= 0) return;

        float top = getPaddingTop() + (height - cellHeight) / 2f;

        for (int i = 0; i < weeks.size(); i++) {
            AnalyticsResponse.WeekExpense week = weeks.get(i);

            boolean selected = peakWeekNumber != null
                    && peakWeekNumber.equals(week.weekNumber);

            float left = getPaddingLeft() + i * (cellWidth + gap);
            float centerX = left + cellWidth / 2f;

            bounds.set(left, top, left + cellWidth, top + cellHeight);

            paint.setStyle(Paint.Style.FILL);
            paint.setColor(selected ? accentColor : INACTIVE_BACKGROUND);

            canvas.drawRoundRect(bounds, dp(12), dp(12), paint);

            int textColor = selected ? SELECTED_TEXT : Color.WHITE;

            drawText(canvas,
                    getContext().getString(R.string.story_v2_week_label),
                    centerX,
                    top + cellHeight * 0.30f,
                    Math.min(sp(12), cellWidth * 0.28f),
                    textColor,
                    false);

            drawText(canvas,
                    String.valueOf(week.weekNumber),
                    centerX,
                    top + cellHeight * 0.68f,
                    Math.min(sp(24), cellWidth * 0.5f),
                    textColor,
                    true);
        }
    }

    private void drawText(Canvas canvas, String text,
                          float x, float y, float size,
                          int color, boolean bold) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        paint.setTextSize(size);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTypeface(bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);

        Paint.FontMetrics metrics = paint.getFontMetrics();
        float baseline = y - (metrics.ascent + metrics.descent) / 2f;

        canvas.drawText(text, x, baseline, paint);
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