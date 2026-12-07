package com.example.fintrack.app.main.ui;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentTransaction;

import com.example.fintrack.R;
import com.example.fintrack.app.budget.ui.BudgetListFragment;
import com.example.fintrack.app.finance.ui.FinanceUi;
import com.example.fintrack.app.home.ui.HomeDashboardFragment;
import com.example.fintrack.app.settings.ui.SettingFragment;
import com.example.fintrack.app.transaction.ui.TransactionListFragment;
import com.example.fintrack.databinding.ActivityMainBinding;

/**
 * Single host Activity for the 4 main tabs (Home, Transactions, Budget, Settings) so the bottom
 * navigation bar and center FAB remain fixed without recreating or animating during tab switches.
 */
public class MainActivity extends AppCompatActivity {
    public static final String EXTRA_TAB = "tab";
    public static final int TAB_HOME = R.id.navHome;
    public static final int TAB_TRANSACTIONS = R.id.navReport;
    public static final int TAB_BUDGET = R.id.navBudget;
    public static final int TAB_SETTING = R.id.navSetting;

    private static final String STATE_ACTIVE_TAB = "activeTab";

    private ActivityMainBinding binding;
    private int activeTab = TAB_HOME;

    public static Intent intentForTab(Context context, int tabId) {
        return new Intent(context, MainActivity.class)
                .putExtra(EXTRA_TAB, tabId)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
    }

    /** Hides the child bottom bar (keeping its ID for ConstraintLayout anchors) and removes duplicate speed dial. */
    public static void stripEmbeddedBottomNav(@NonNull View root) {
        View nav = root.findViewById(R.id.bottomNavContainer);
        if (nav != null) nav.setVisibility(View.GONE);
        if (root instanceof ViewGroup) {
            View speedDial = root.findViewById(R.id.speedDialRoot);
            if (speedDial != null) ((ViewGroup) root).removeView(speedDial);
        }
    }

    public View bottomNavRoot() {
        return binding.bottomNavContainer.getRoot();
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityMainBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        FinanceUi.insets(findViewById(android.R.id.content));

        if (savedInstanceState != null) {
            activeTab = savedInstanceState.getInt(STATE_ACTIVE_TAB, TAB_HOME);
        } else {
            activeTab = normalizeTab(getIntent().getIntExtra(EXTRA_TAB, TAB_HOME));
        }

        selectTab(activeTab);

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (activeTab != TAB_HOME) {
                    selectTab(TAB_HOME);
                } else {
                    setEnabled(false);
                    getOnBackPressedDispatcher().onBackPressed();
                }
            }
        });
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent != null && intent.hasExtra(EXTRA_TAB)) {
            selectTab(normalizeTab(intent.getIntExtra(EXTRA_TAB, TAB_HOME)));
        }
    }

    public void selectTab(int tabId) {
        int targetTab = normalizeTab(tabId);
        FragmentManager fm = getSupportFragmentManager();
        FragmentTransaction tx = fm.beginTransaction();

        int[] allTabs = {TAB_HOME, TAB_TRANSACTIONS, TAB_BUDGET, TAB_SETTING};
        for (int tab : allTabs) {
            String tag = tagFor(tab);
            Fragment existing = fm.findFragmentByTag(tag);
            if (tab == targetTab) {
                if (existing == null) {
                    existing = createFragment(tab);
                    tx.add(R.id.mainFragmentContainer, existing, tag);
                } else {
                    tx.show(existing);
                }
            } else if (existing != null && !existing.isHidden()) {
                tx.hide(existing);
            }
        }
        tx.commitNowAllowingStateLoss();
        activeTab = targetTab;
        FinanceUi.navigation(this, activeTab);
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(STATE_ACTIVE_TAB, activeTab);
    }

    private static int normalizeTab(int tabId) {
        if (tabId == TAB_TRANSACTIONS || tabId == TAB_BUDGET || tabId == TAB_SETTING) return tabId;
        return TAB_HOME;
    }

    private static String tagFor(int tabId) {
        return "tab_" + tabId;
    }

    private Fragment createFragment(int tabId) {
        if (tabId == TAB_TRANSACTIONS) return new TransactionListFragment();
        if (tabId == TAB_BUDGET) return new BudgetListFragment();
        if (tabId == TAB_SETTING) return new SettingFragment();
        return new HomeDashboardFragment();
    }
}
