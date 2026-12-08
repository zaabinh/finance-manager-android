package com.example.fintrack.app.ai.ui;

import android.content.Context;
import android.content.Intent;

import com.example.fintrack.R;
import com.example.fintrack.app.ai.remote.TransactionDraft;
import com.example.fintrack.app.core.error.AppError;
import com.example.fintrack.app.finance.domain.FinanceFailure;
import com.example.fintrack.app.transaction.remote.TransactionResponse;
import com.example.fintrack.app.transaction.ui.TransactionFormActivity;

import java.util.ArrayList;
import java.util.List;

/** Shared by the three AI flows: draft → review form, and AI error → Vietnamese text. */
public final class AiDrafts {
    private AiDrafts() { }

    /** Opens the review form prefilled from {@code draft} (AI_CONTRACT §2.2). The user still confirms and saves. */
    public static Intent reviewIntent(Context context, TransactionDraft draft) {
        Intent intent = new Intent(context, TransactionFormActivity.class);
        put(intent, TransactionFormActivity.EXTRA_PREFILL_TYPE, draft.type);
        put(intent, TransactionFormActivity.EXTRA_PREFILL_WALLET_ID, draft.walletId);
        put(intent, TransactionFormActivity.EXTRA_PREFILL_DESTINATION_WALLET_ID, draft.destinationWalletId);
        put(intent, TransactionFormActivity.EXTRA_PREFILL_CATEGORY_ID, draft.categoryId);
        put(intent, TransactionFormActivity.EXTRA_NOTE, draft.note);
        put(intent, TransactionFormActivity.EXTRA_PAYEE, draft.payee);
        if (draft.amountMinor != null) intent.putExtra(TransactionFormActivity.EXTRA_PREFILL_AMOUNT_MINOR, draft.amountMinor);
        Long occurredAt = millis(draft.occurredAt);
        if (occurredAt != null) intent.putExtra(TransactionFormActivity.EXTRA_DATE, occurredAt);
        if (draft.hints != null) {
            put(intent, TransactionFormActivity.EXTRA_AI_HINT_WALLET, draft.hints.wallet);
            put(intent, TransactionFormActivity.EXTRA_AI_HINT_DESTINATION, draft.hints.destinationWallet);
            put(intent, TransactionFormActivity.EXTRA_AI_HINT_CATEGORY, draft.hints.category);
        }
        intent.putStringArrayListExtra(TransactionFormActivity.EXTRA_AI_MISSING, list(draft.missingFields));
        intent.putStringArrayListExtra(TransactionFormActivity.EXTRA_AI_UNCERTAIN, list(draft.uncertainFields));
        return intent;
    }

    /** Text for an AI call failure (AI_CONTRACT §4). */
    public static String errorText(Context context, AppError error) {
        String code = error == null ? null : error.code;
        if ("AI_RATE_LIMITED".equals(code)) {
            Long seconds = error.retryAfterSeconds;
            return seconds == null ? context.getString(R.string.ai_error_rate_limited_soon)
                    : context.getString(R.string.ai_error_rate_limited, (int) Math.max(1, (seconds + 59) / 60));
        }
        if ("AI_IMAGE_TOO_LARGE".equals(code) || "AI_IMAGE_UNSUPPORTED".equals(code)) return context.getString(R.string.ai_error_image);
        if ("VALIDATION_ERROR".equals(code)) return context.getString(R.string.ai_error_input);
        if (error != null && error.httpStatus != null && error.httpStatus == 401)
            return context.getString(R.string.error_unauthorized);
        return context.getString(R.string.ai_error_busy);
    }

    static Long millis(String instant) {
        if (instant == null) return null;
        try { return TransactionResponse.parseTimestamp(instant); }
        catch (FinanceFailure ignored) { return null; }
    }

    private static ArrayList<String> list(List<String> values) {
        return values == null ? new ArrayList<>() : new ArrayList<>(values);
    }

    private static void put(Intent intent, String key, String value) {
        if (value != null && !value.trim().isEmpty()) intent.putExtra(key, value);
    }
}
