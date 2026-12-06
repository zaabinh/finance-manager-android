package com.example.fintrack.app.core.ui;

import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.text.method.DigitsKeyListener;
import android.view.View;
import android.view.ViewParent;
import android.widget.EditText;
import android.widget.TextView;
import com.example.fintrack.R;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import java.util.List;

/** Attaches thousands grouping, invalid-paste rejection, and optional suggestion chips to an amount EditText. */
public final class MoneyInput {
    private MoneyInput() { }

    public static void attach(EditText input) { attach(input, null); }

    /** @param chips optional group shown only while there are suggestions (its scroll parent is toggled too). */
    public static void attach(EditText input, ChipGroup chips) {
        final boolean[] busy = {false};
        final boolean[] showingInputIssue = {false};
        input.setKeyListener(DigitsKeyListener.getInstance("0123456789."));
        input.setRawInputType(InputType.TYPE_CLASS_NUMBER);
        // Reject ambiguous decimals ("1,5"), negatives ("-500"), non-numeric paste, and >12-digit overflow visibly.
        input.setFilters(new InputFilter[]{(source, start, end, dest, dstart, dend) -> {
            if (busy[0]) return null;
            CharSequence slice = source.subSequence(start, end);
            MoneyFormat.InputIssue issue = MoneyFormat.validateInsertion(slice, dest, dstart, dend);
            if (issue == MoneyFormat.InputIssue.NONE) {
                if (showingInputIssue[0] && slice.length() > 0) {
                    showingInputIssue[0] = false;
                    clearIssue(input);
                }
                return null;
            }
            showingInputIssue[0] = true;
            showIssue(input, issue);
            return dest.subSequence(dstart, dend);
        }});
        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable s) {
                if (busy[0]) return;
                busy[0] = true;
                try {
                    String grouped = MoneyFormat.group(s);
                    if (!grouped.contentEquals(s)) {
                        int digitsBefore = MoneyFormat.digitsBefore(s, input.getSelectionStart());
                        s.replace(0, s.length(), grouped);
                        // Clamp: any remaining filter could still make s differ from grouped.
                        input.setSelection(Math.min(MoneyFormat.indexAfterDigits(grouped, digitsBefore), s.length()));
                    }
                    String digits = MoneyFormat.digits(s);
                    if (!digits.isEmpty() && Long.parseLong(digits) > 0 && !showingInputIssue[0]) {
                        clearIssue(input);
                    }
                    if (chips != null) showSuggestions(input, chips, MoneyFormat.suggestions(grouped));
                } finally { busy[0] = false; }
            }
        });
        if (chips != null) showSuggestions(input, chips, MoneyFormat.suggestions(input.getText()));
    }

    private static void showIssue(EditText input, MoneyFormat.InputIssue issue) {
        int messageRes = issue == MoneyFormat.InputIssue.OVERFLOW
                ? R.string.finance_amount_overflow
                : R.string.finance_amount_paste_invalid;
        String message = input.getContext().getString(messageRes);
        TextView errorView = findErrorView(input);
        if (errorView != null) {
            errorView.setText(message);
            errorView.setVisibility(View.VISIBLE);
            errorView.announceForAccessibility(message);
        } else {
            input.setError(message);
        }
    }

    private static void clearIssue(EditText input) {
        TextView errorView = findErrorView(input);
        if (errorView != null) {
            errorView.setVisibility(View.GONE);
        } else {
            input.setError(null);
        }
    }

    private static TextView findErrorView(View input) {
        ViewParent parent = input.getParent();
        for (int depth = 0; depth < 3 && parent instanceof View; depth++) {
            View found = ((View) parent).findViewById(R.id.tvAmountError);
            if (found instanceof TextView) return (TextView) found;
            parent = parent.getParent();
        }
        return null;
    }

    private static void showSuggestions(EditText input, ChipGroup group, List<Long> values) {
        group.removeAllViews();
        for (long value : values) {
            String text = MoneyFormat.group(value);
            Chip chip = new Chip(group.getContext());
            chip.setText(text);
            chip.setContentDescription(group.getContext().getString(R.string.amount_suggestion_description, text));
            chip.setOnClickListener(v -> { input.setText(text); input.setSelection(input.length()); });
            group.addView(chip);
        }
        int visibility = values.isEmpty() ? View.GONE : View.VISIBLE;
        ViewParent parent = group.getParent();
        if (parent instanceof android.widget.HorizontalScrollView) ((View) parent).setVisibility(visibility);
        else group.setVisibility(visibility);
    }
}
