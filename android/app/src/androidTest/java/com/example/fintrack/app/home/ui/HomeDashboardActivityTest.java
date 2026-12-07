package com.example.fintrack.app.home.ui;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.withId;

import android.content.Context;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.example.fintrack.R;
import com.example.fintrack.app.FintrackApplication;
import com.example.fintrack.app.core.session.SessionSnapshot;
import com.example.fintrack.app.core.session.SessionStore;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.UUID;

@RunWith(AndroidJUnit4.class)
public class HomeDashboardActivityTest {
    private final Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
    private SessionStore session;
    private SessionSnapshot old;

    @Before
    public void setUp() {
        session = FintrackApplication.container(context).sessionStore();
        old = session.current();
        session.updateProfile(session.login("fixture", "fixture", true, true),
                "home-test-" + UUID.randomUUID(), "fixture@example.invalid", "Test");
    }

    @After
    public void tearDown() {
        SessionSnapshot restored = session.login(old.accessToken, old.refreshToken, old.setupCompleted, true);
        if (old.loggedIn) session.updateProfile(restored, old.userId, old.email, old.name);
        else session.clear(restored);
    }

    @Test
    public void testDashboardViewsDisplayed() {
        try (ActivityScenario<HomeDashboardActivity> scenario = ActivityScenario.launch(HomeDashboardActivity.class)) {
            onView(withId(R.id.tvTotalBalance)).check(matches(isDisplayed()));
            onView(withId(R.id.tvAvailableBalance)).check(matches(isDisplayed()));
            onView(withId(R.id.tvSavingsBalance)).check(matches(isDisplayed()));
        }
    }

    @Test
    public void testToggleBalanceVisibility() {
        try (ActivityScenario<HomeDashboardActivity> scenario = ActivityScenario.launch(HomeDashboardActivity.class)) {
            onView(withId(R.id.btnToggleBalanceVisibility)).perform(click());
        }
    }
}
