package com.example.fintrack.app.analytics.util;

import android.graphics.Color;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import com.example.fintrack.app.analytics.remote.AnalyticsResponse;

public final class AnalyticsColors {
    private static final int OTHER_COLOR = Color.parseColor("#98A69C");
    private static final String[] PALETTE = {
            "#287B47", "#2E68B5", "#C58A26", "#7A4FB3",
            "#1F7A7A", "#B73E36", "#C2410C"
    };

    private AnalyticsColors() { }

    public static Map<String, Integer> resolve(List<AnalyticsResponse.CategoryExpense> categories) {
        Map<String, Integer> colors = new HashMap<>();
        Set<Integer> used = new HashSet<>();

        for (AnalyticsResponse.CategoryExpense category : categories) {
            if ("Khác".equalsIgnoreCase(category.name)
                    || "more_horiz".equals(category.iconKey)) {
                colors.put(category.categoryId, OTHER_COLOR);
                used.add(OTHER_COLOR);
            } else if (valid(category.colorHex)) {
                int color = Color.parseColor(category.colorHex);
                colors.put(category.categoryId, color);
                used.add(color);
            }
        }

        for (AnalyticsResponse.CategoryExpense category : categories) {
            if (colors.containsKey(category.categoryId)) continue;

            int start = Math.floorMod(category.categoryId.hashCode(), PALETTE.length);
            int color = Color.parseColor(PALETTE[start]);

            for (int i = 0; i < PALETTE.length; i++) {
                int candidate = Color.parseColor(PALETTE[(start + i) % PALETTE.length]);

                if (!used.contains(candidate)) {
                    color = candidate;
                    break;
                }
            }

            colors.put(category.categoryId, color);
            used.add(color);
        }

        return colors;
    }

    private static boolean valid(String hex) {
        return hex != null && hex.matches("#[0-9a-fA-F]{6}");
    }
}