package com.example.fintrack.app.analytics.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.View;

import androidx.core.content.ContextCompat;

import com.example.fintrack.R;
import com.example.fintrack.app.analytics.remote.AnalyticsResponse;
import com.example.fintrack.app.analytics.util.AnalyticsFormat;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

public class WeeklyBarChartView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF bar = new RectF();
    private final List<AnalyticsResponse.WeekExpense> weeks = new ArrayList<>();

    private Integer peakWeekNumber;
    private String asOfDate;
    private long maxAmount;

    public WeeklyBarChartView(Context context) {
        this(context, null);
    }

    public WeeklyBarChartView(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public WeeklyBarChartView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
    }

    public void setData(List<AnalyticsResponse.WeekExpense> data,
                        Integer peakWeekNumber, String asOfDate) {
        weeks.clear();
        if (data != null) weeks.addAll(data);

        this.peakWeekNumber = peakWeekNumber;
        this.asOfDate = asOfDate;

        maxAmount = 0;

        for (AnalyticsResponse.WeekExpense week : weeks) {
            maxAmount = Math.max(maxAmount, week.amountMinor);
        }

        updateDescription();
        invalidate();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        setMeasuredDimension(
                resolveSize(Math.round(dp(320)), widthMeasureSpec),
                resolveSize(Math.round(dp(210)), heightMeasureSpec)
        );
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);

        if (weeks.isEmpty()) return;

        float left = getPaddingLeft() + dp(8);
        float right = getWidth() - getPaddingRight() - dp(8);
        float top = getPaddingTop() + dp(28);
        float bottom = getHeight() - getPaddingBottom() - dp(46);
        float chartHeight = bottom - top;

        if (chartHeight <= 0 || right <= left) return;

        drawGrid(canvas, left, right, top, bottom);

        float slotWidth = (right - left) / weeks.size();
        float barWidth = Math.min(dp(36), slotWidth * 0.52f);

        for (int i = 0; i < weeks.size(); i++) {
            AnalyticsResponse.WeekExpense week = weeks.get(i);

            float center = left + slotWidth * (i + 0.5f);

            float barHeight = maxAmount == 0 ? 0
                    : (float) (week.amountMinor / (double) maxAmount * chartHeight);

            boolean future = isFuture(week) && week.amountMinor == 0;

            drawBar(canvas, week, center, bottom, barWidth, barHeight, future);
            drawLabels(canvas, week, center, bottom, barHeight, slotWidth, future);
        }
    }

    private void drawGrid(Canvas canvas, float left, float right,
                          float top, float bottom) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(1));
        paint.setColor(color(R.color.divider_light));

        for (int i = 0; i <= 3; i++) {
            float y = top + (bottom - top) * i / 3f;
            canvas.drawLine(left, y, right, y, paint);
        }

        paint.setStyle(Paint.Style.FILL);
    }

    private void drawBar(Canvas canvas, AnalyticsResponse.WeekExpense week,
                         float center, float bottom, float width,
                         float height, boolean future) {
        boolean peak = peakWeekNumber != null
                && peakWeekNumber == week.weekNumber && week.amountMinor > 0;

        int barColor = peak ? color(R.color.color_primary)
                : color(R.color.green_accent_500);

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(barColor);
        paint.setAlpha(peak ? 255 : 165);

        if (future) {
            paint.setColor(color(R.color.divider_light));
            paint.setAlpha(180);
        } else if (week.amountMinor == 0) {
            paint.setColor(color(R.color.divider_light));
        }

        float visibleHeight = Math.max(dp(3), height);

        bar.set(center - width / 2f, bottom - visibleHeight,
                center + width / 2f, bottom);

        canvas.drawRoundRect(bar, dp(5), dp(5), paint);
        paint.setAlpha(255);
    }

    private void drawLabels(Canvas canvas, AnalyticsResponse.WeekExpense week,
                            float center, float bottom, float height,
                            float slotWidth, boolean future) {
        paint.setStyle(Paint.Style.FILL);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTypeface(Typeface.DEFAULT_BOLD);
        paint.setColor(color(R.color.text_primary));

        String amount = future ? "—" : compactAmount(week.amountMinor);

        fitText(amount, sp(11), slotWidth - dp(4));

        canvas.drawText(amount, center,
                bottom - Math.max(dp(3), height) - dp(7), paint);

        paint.setTypeface(Typeface.DEFAULT);
        paint.setColor(color(R.color.text_secondary));

        String label = getContext().getString(
                R.string.analytics_chart_week_short, week.weekNumber);

        fitText(label, sp(12), slotWidth - dp(4));
        canvas.drawText(label, center, bottom + dp(17), paint);

        String days = day(week.fromDate) + "–" + day(week.toDate);

        fitText(days, sp(10), slotWidth - dp(4));
        canvas.drawText(days, center, bottom + dp(33), paint);
    }

    private boolean isFuture(AnalyticsResponse.WeekExpense week) {
        return asOfDate != null && week.fromDate != null
                && week.fromDate.compareTo(asOfDate) > 0;
    }

    private String compactAmount(long amount) {
        if (amount >= 1_000_000_000L) return compact(amount, 1_000_000_000L, "tỷ");
        if (amount >= 1_000_000L) return compact(amount, 1_000_000L, "tr");
        if (amount >= 1_000L) return compact(amount, 1_000L, "k");

        return String.valueOf(amount);
    }

    private String compact(long amount, long divisor, String suffix) {
        return BigDecimal.valueOf(amount)
                .divide(BigDecimal.valueOf(divisor), 2, RoundingMode.HALF_UP)
                .stripTrailingZeros()
                .toPlainString()
                .replace('.', ',') + suffix;
    }

    private String day(String date) {
        if (date == null || date.length() != 10) return "—";
        return String.valueOf(Integer.parseInt(date.substring(8, 10)));
    }

    private void fitText(String text, float size, float maxWidth) {
        paint.setTextSize(size);
        float width = paint.measureText(text);

        if (width > maxWidth && width > 0 && maxWidth > 0) {
            paint.setTextSize(size * maxWidth / width);
        }
    }

    private void updateDescription() {
        StringBuilder description = new StringBuilder(
                getContext().getString(R.string.analytics_chart_weekly_title));

        for (AnalyticsResponse.WeekExpense week : weeks) {
            description.append(". ")
                    .append(getContext().getString(
                            R.string.analytics_chart_week_short, week.weekNumber))
                    .append(": ")
                    .append(isFuture(week) && week.amountMinor == 0
                            ? getContext().getString(R.string.analytics_chart_future_week)
                            : AnalyticsFormat.money(week.amountMinor));
        }

        setContentDescription(description.toString());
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