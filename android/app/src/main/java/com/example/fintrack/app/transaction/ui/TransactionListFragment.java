package com.example.fintrack.app.transaction.ui;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.RecyclerView;

import com.example.fintrack.BuildConfig;
import com.example.fintrack.R;
import com.example.fintrack.app.FintrackApplication;
import com.example.fintrack.app.core.network.Resource;
import com.example.fintrack.app.core.ui.PickerSheet;
import com.example.fintrack.app.finance.domain.FinanceBook;
import com.example.fintrack.app.finance.domain.Transaction;
import com.example.fintrack.app.finance.domain.TransactionType;
import com.example.fintrack.app.finance.ui.FinanceErrors;
import com.example.fintrack.app.finance.ui.FinanceFragment;
import com.example.fintrack.app.finance.ui.FinanceUi;
import com.example.fintrack.app.main.ui.MainActivity;
import com.example.fintrack.app.ocr.ui.OcrCameraActivity;
import com.example.fintrack.app.transaction.adapter.TransactionAdapter;
import com.example.fintrack.app.transaction.viewmodel.TransactionListViewModel;
import com.example.fintrack.app.wallet.ui.WalletDetailActivity;
import com.example.fintrack.databinding.ActivityTransactionListBinding;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.chip.Chip;
import com.google.android.material.snackbar.Snackbar;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class TransactionListFragment extends FinanceFragment {
    private static final String STATE_MONTH = "month", STATE_WALLET = "wallet", STATE_CATEGORY = "category",
            STATE_EXPLICIT_MONTH = "explicitMonth", STATE_TYPE = "type", STATE_SEARCH = "search";

    private String month = FinanceBook.month(System.currentTimeMillis()), walletFilter, categoryFilter;
    private TransactionType type;
    private TransactionAdapter adapter;
    private boolean explicitMonth;
    private TransactionListViewModel history;
    private boolean firstResume = true, updatingFilters;
    private ActivityTransactionListBinding binding;
    private final Handler searchHandler = new Handler(Looper.getMainLooper());
    private final Runnable searchRunnable = this::search;
    private static final long SEARCH_DEBOUNCE_MS = 350;

    @Override
    protected View contentView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container) {
        binding = ActivityTransactionListBinding.inflate(inflater, container, false);
        if (getActivity() instanceof MainActivity) {
            MainActivity.stripEmbeddedBottomNav(binding.getRoot());
        }
        return binding.getRoot();
    }

    @Override
    protected void bind(@Nullable Bundle saved) {
        history = new ViewModelProvider(this, FintrackApplication.container(requireContext()).viewModelFactory())
                .get(TransactionListViewModel.class);
        if (saved != null) {
            month = saved.getString(STATE_MONTH, month);
            walletFilter = saved.getString(STATE_WALLET);
            categoryFilter = saved.getString(STATE_CATEGORY);
            explicitMonth = saved.getBoolean(STATE_EXPLICIT_MONTH);
            String savedType = saved.getString(STATE_TYPE);
            type = savedType == null ? null : TransactionType.valueOf(savedType);
            binding.etTransactionSearch.setText(saved.getString(STATE_SEARCH, ""));
        } else {
            Bundle args = getArguments();
            Intent intent = requireActivity().getIntent();
            walletFilter = args != null ? args.getString(WalletDetailActivity.EXTRA_WALLET_ID)
                    : intent.getStringExtra(WalletDetailActivity.EXTRA_WALLET_ID);
            categoryFilter = args != null ? args.getString(TransactionListActivity.EXTRA_CATEGORY_ID)
                    : intent.getStringExtra(TransactionListActivity.EXTRA_CATEGORY_ID);
            String requested = args != null ? args.getString(TransactionListActivity.EXTRA_MONTH)
                    : intent.getStringExtra(TransactionListActivity.EXTRA_MONTH);
            if (requested != null && requested.matches("[0-9]{4}-(0[1-9]|1[0-2])")) {
                month = requested;
                explicitMonth = true;
            }
        }
        if (!(getActivity() instanceof MainActivity)) {
            FinanceUi.navigation(requireActivity(), R.id.navReport);
        }
        FinanceUi.visible(binding.tvMonthSummary, BuildConfig.USE_MOCK);
        FinanceUi.visible(binding.tvMonthSummaryNote, BuildConfig.USE_MOCK);
        binding.btnPrevMonth.setOnClickListener(view -> stepMonth(-1));
        binding.btnNextMonth.setOnClickListener(view -> stepMonth(1));
        binding.tvTransactionMonth.setOnClickListener(view -> FinanceUi.month((androidx.appcompat.app.AppCompatActivity) requireActivity(), month, value -> { month = value; explicitMonth = true; search(); }));
        binding.tvChangeMonth.setOnClickListener(view -> FinanceUi.month((androidx.appcompat.app.AppCompatActivity) requireActivity(), month, value -> { month = value; explicitMonth = true; search(); }));
        binding.chipGroupTransactionType.check(type == TransactionType.INCOME ? R.id.chipFilterIncome
                : type == TransactionType.EXPENSE ? R.id.chipFilterExpense
                : type == TransactionType.TRANSFER ? R.id.chipFilterTransfer : R.id.chipFilterAll);
        binding.chipGroupTransactionType.setOnCheckedStateChangeListener((group, ids) -> {
            if (updatingFilters) return;
            int id = ids.isEmpty() ? R.id.chipFilterAll : ids.get(0);
            type = id == R.id.chipFilterExpense ? TransactionType.EXPENSE : id == R.id.chipFilterIncome ? TransactionType.INCOME
                    : id == R.id.chipFilterTransfer ? TransactionType.TRANSFER : null;
            search();
        });
        binding.etTransactionSearch.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                if (!updatingFilters) {
                    searchHandler.removeCallbacks(searchRunnable);
                    searchHandler.postDelayed(searchRunnable, SEARCH_DEBOUNCE_MS);
                }
            }
            public void afterTextChanged(Editable value) { }
        });
        MaterialToolbar toolbar = binding.toolbarTransactions;
        toolbar.getMenu().add(R.string.finance_filters).setOnMenuItemClickListener(item -> {
            openFilterSheet();
            return true;
        });
        toolbar.getMenu().add(R.string.transaction_refresh).setOnMenuItemClickListener(item -> {
            if (history != null) history.refresh();
            return true;
        });
        toolbar.getMenu().add(R.string.receipt_import_title).setOnMenuItemClickListener(item -> {
            startActivity(new Intent(requireContext(), OcrCameraActivity.class));
            return true;
        });
        binding.stateEmpty.btnStatePrimary.setOnClickListener(view -> startActivity(new Intent(requireContext(), TransactionFormActivity.class)));
        binding.stateEmpty.btnStateSecondary.setOnClickListener(view -> clearFilters());
        binding.rvTransactions.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override public void onScrolled(@NonNull RecyclerView view, int dx, int dy) {
                if (dy > 0 && !view.canScrollVertically(1)) history.more();
            }
        });
        history.state().observe(getViewLifecycleOwner(), resource -> {
            if (resource.getStatus() == Resource.Status.ERROR && !authenticated()) return;
            updateLoading();
            render();
            if (resource.getStatus() == Resource.Status.ERROR && getView() != null) {
                Snackbar.make(getView(), FinanceUi.error(FinanceErrors.problem(resource.getError())),
                        Snackbar.LENGTH_INDEFINITE).setAction(R.string.action_retry, view -> history.refresh()).show();
            }
        });
        history.loadMoreError().observe(getViewLifecycleOwner(), error -> {
            updateLoading();
            if (error != null && getView() != null) {
                Snackbar.make(getView(), FinanceUi.error(FinanceErrors.problem(error)),
                        Snackbar.LENGTH_INDEFINITE).setAction(R.string.action_retry, view -> history.more()).show();
            }
        });
        if (history.query() == null) search();
    }

    private void stepMonth(int delta) {
        try {
            int y = Integer.parseInt(month.substring(0, 4));
            int m = Integer.parseInt(month.substring(5, 7)) + delta;
            while (m < 1) { m += 12; y--; }
            while (m > 12) { m -= 12; y++; }
            if (y < 1 || y > 9998) return;
            month = String.format(Locale.ROOT, "%04d-%02d", y, m);
            explicitMonth = true;
            search();
        } catch (Exception ignored) { }
    }

    private void search() {
        if (binding == null) return;
        String query = binding.etTransactionSearch.getText().toString();
        history.query(FinanceBook.Query.month(month, type, walletFilter, categoryFilter, query));
        render();
    }

    private void clearFilters() {
        if (binding == null) return;
        walletFilter = null; categoryFilter = null; type = null;
        updatingFilters = true;
        binding.etTransactionSearch.setText("");
        binding.chipGroupTransactionType.check(R.id.chipFilterAll);
        updatingFilters = false;
        search();
    }

    @Override
    protected void render() {
        if (book == null || binding == null) return;
        if (!explicitMonth) {
            String currentMonth = book.monthAt(System.currentTimeMillis());
            if (!currentMonth.equals(month)) { month = currentMonth; search(); return; }
        }
        List<Transaction> rows = history.rows();
        if (adapter == null) { adapter = new TransactionAdapter(book, rows); binding.rvTransactions.setAdapter(adapter); }
        else adapter.submit(book, rows);
        binding.tvTransactionMonth.setText(FinanceUi.monthLabel(requireContext(), month));
        if (BuildConfig.USE_MOCK) {
            binding.tvMonthSummary.setText(getString(R.string.transaction_month_summary,
                    FinanceUi.money(book.total(TransactionType.EXPENSE, month)), FinanceUi.money(book.total(TransactionType.INCOME, month))));
            binding.tvLoadedTransactionsCount.setVisibility(View.GONE);
        } else {
            binding.tvLoadedTransactionsCount.setVisibility(rows.isEmpty() ? View.GONE : View.VISIBLE);
            binding.tvLoadedTransactionsCount.setText(getString(R.string.transaction_loaded_count, rows.size()));
        }
        FinanceBook.Query query = history.query();
        boolean filtered = type != null || (query != null && query.q != null) || walletFilter != null || categoryFilter != null;
        FinanceUi.visible(binding.stateEmpty.getRoot(), rows.isEmpty() && !history.initialLoading()
                && (history.state().getValue() == null || history.state().getValue().getStatus() != Resource.Status.ERROR));
        FinanceUi.visible(binding.rvTransactions, !rows.isEmpty());
        FinanceUi.visible(binding.stateEmpty.btnStatePrimary, !filtered);
        FinanceUi.visible(binding.stateEmpty.btnStateSecondary, filtered);
        binding.stateEmpty.btnStateSecondary.setText(getString(R.string.transaction_clear_filters));
        binding.stateEmpty.tvStateTitle.setText(getString(filtered ? R.string.transaction_no_results_title : R.string.transaction_empty_title));
        binding.stateEmpty.tvStateBody.setText(filtered ? getString(R.string.finance_no_results) : getString(R.string.transaction_empty_body));
        renderActiveFilterChips();
    }

    private void openFilterSheet() {
        List<PickerSheet.Option> options = new ArrayList<>();
        options.add(new PickerSheet.Option("wallet", getString(R.string.transaction_filter_picker_wallet), R.drawable.ic_wallet));
        options.add(new PickerSheet.Option("category", getString(R.string.transaction_filter_picker_category), R.drawable.ic_category));
        if (walletFilter != null || categoryFilter != null || type != null) {
            options.add(new PickerSheet.Option("clear", getString(R.string.transaction_filter_picker_clear), R.drawable.ic_close));
        }
        PickerSheet.showInstant((androidx.appcompat.app.AppCompatActivity) requireActivity(), R.string.transaction_filter_sheet_title, options, null, 0, null, key -> {
            if ("wallet".equals(key)) pickWalletFilter();
            else if ("category".equals(key)) pickCategoryFilter();
            else if ("clear".equals(key)) clearFilters();
        });
    }

    private void pickWalletFilter() {
        if (book == null) return;
        List<PickerSheet.Option> wallets = PickerSheet.wallets(requireContext(), book.wallets(), null, book, false);
        if (wallets.isEmpty()) return;
        PickerSheet.showInstant((androidx.appcompat.app.AppCompatActivity) requireActivity(), R.string.picker_wallet_title, wallets, walletFilter, 0, null, value -> {
            walletFilter = value;
            search();
        });
    }

    private void pickCategoryFilter() {
        if (book == null) return;
        TransactionType catType = type == TransactionType.INCOME ? TransactionType.INCOME
                : type == TransactionType.EXPENSE ? TransactionType.EXPENSE : null;
        List<PickerSheet.Option> categories = PickerSheet.categories(requireContext(), book.categories(), catType, false);
        if (categories.isEmpty()) return;
        PickerSheet.showInstant((androidx.appcompat.app.AppCompatActivity) requireActivity(), R.string.picker_category_title, categories, categoryFilter, 0, null, value -> {
            categoryFilter = value;
            search();
        });
    }

    private void renderActiveFilterChips() {
        com.google.android.material.chip.ChipGroup group = binding.chipGroupActiveFilters;
        group.removeAllViews();
        binding.tvActiveTransactionFilters.setVisibility(View.GONE);
        if (walletFilter != null && book.wallet(walletFilter) != null) {
            addActiveFilterChip(book.wallet(walletFilter).name, () -> { walletFilter = null; search(); });
        }
        if (categoryFilter != null && book.category(categoryFilter) != null) {
            addActiveFilterChip(book.category(categoryFilter).name, () -> { categoryFilter = null; search(); });
        }
        FinanceUi.visible(binding.scrollActiveFilters, group.getChildCount() > 0);
    }

    private void addActiveFilterChip(String label, Runnable onRemove) {
        Chip chip = new Chip(requireContext());
        chip.setText(label);
        chip.setCloseIconVisible(true);
        chip.setEnsureMinTouchTargetSize(true);
        chip.setChipBackgroundColorResource(R.color.chip_filter_bg);
        chip.setChipStrokeColorResource(R.color.chip_filter_stroke);
        chip.setChipStrokeWidth(getResources().getDimension(R.dimen.divider_height));
        chip.setTextColor(ContextCompat.getColorStateList(requireContext(), R.color.chip_filter_fg));
        chip.setOnClickListener(v -> onRemove.run());
        chip.setOnCloseIconClickListener(v -> onRemove.run());
        binding.chipGroupActiveFilters.addView(chip);
    }

    @Override
    protected void loading(boolean loading) { updateLoading(); }

    private void updateLoading() {
        if (binding == null) return;
        FinanceUi.visible(binding.stateLoadingList.getRoot(), history != null && history.initialLoading() && history.rows().isEmpty());
        FinanceUi.visible(binding.pbLoadMore, history != null && history.pageLoading());
    }

    @Override
    public void onResume() {
        super.onResume();
        if (firstResume) firstResume = false;
        else if (!isHidden() && isAdded() && history != null) history.refresh();
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden && isResumed() && history != null) history.refresh();
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        out.putString(STATE_MONTH, month);
        out.putString(STATE_WALLET, walletFilter);
        out.putString(STATE_CATEGORY, categoryFilter);
        out.putBoolean(STATE_EXPLICIT_MONTH, explicitMonth);
        out.putString(STATE_TYPE, type == null ? null : type.name());
        if (binding != null) out.putString(STATE_SEARCH, binding.etTransactionSearch.getText().toString());
    }

    @Override
    public void onDestroyView() {
        searchHandler.removeCallbacks(searchRunnable);
        binding = null;
        super.onDestroyView();
    }
}
