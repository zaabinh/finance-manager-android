package com.example.fintrack.app.ai.remote;

import androidx.annotation.Nullable;

import com.example.fintrack.app.finance.domain.TransactionType;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/** Shared helpers for mapping backend {@link AiTransactionDraft} fields into Android domain models. */
public final class AiDraftMapper {
    private AiDraftMapper() { }

    public static TransactionType parseType(@Nullable String raw) {
        if (raw == null) return TransactionType.EXPENSE;
        switch (raw.trim().toUpperCase(Locale.ROOT)) {
            case "INCOME":
                return TransactionType.INCOME;
            case "TRANSFER":
                return TransactionType.TRANSFER;
            default:
                return TransactionType.EXPENSE;
        }
    }

    public static long parseInstantMillis(@Nullable String iso) {
        if (iso == null || iso.trim().isEmpty()) return 0L;
        String s = iso.trim();
        String[] patterns = {
                "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
                "yyyy-MM-dd'T'HH:mm:ss'Z'",
                "yyyy-MM-dd'T'HH:mm:ssXXX",
                "yyyy-MM-dd"
        };
        for (String pattern : patterns) {
            try {
                SimpleDateFormat fmt = new SimpleDateFormat(pattern, Locale.ROOT);
                fmt.setTimeZone(TimeZone.getTimeZone("UTC"));
                java.util.Date parsed = fmt.parse(s);
                if (parsed != null) return parsed.getTime();
            } catch (ParseException ignored) {
            }
        }
        return 0L;
    }

    public static boolean containsField(@Nullable List<String> fields, String name) {
        if (fields == null) return false;
        for (String f : fields) {
            if (name.equalsIgnoreCase(f)) return true;
        }
        return false;
    }
}
