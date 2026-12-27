package com.guzifeng.worddungeon.ui;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.ContextThemeWrapper;
import android.view.View;
import android.widget.FrameLayout;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.guzifeng.worddungeon.MainActivity;
import com.guzifeng.worddungeon.store.Positions;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.*;

/** Test the presentation layer in isolation without drawing a word or submitting an answer. */
@RunWith(AndroidJUnit4.class)
public class BattleMotionTest {
    private ActivityScenario<MainActivity> app;
    private SharedPreferences settings;
    private Context context;
    private BattleEffects effects;
    private View portrait;

    @Before public void open() {
        settings = InstrumentationRegistry.getInstrumentation().getTargetContext()
                .getSharedPreferences("battle_motion_test", Context.MODE_PRIVATE);
        settings.edit().clear().apply();
        app = ActivityScenario.launch(MainActivity.class);
        app.onActivity(a -> {
            context = new ContextThemeWrapper(a, android.R.style.Theme_Material_Light_NoActionBar) {
                @Override public SharedPreferences getSharedPreferences(String name, int mode) {
                    return "wd_ui".equals(name) || Positions.PREFS.equals(name)
                            ? settings : super.getSharedPreferences(name, mode);
                }
            };
            FrameLayout layer = new FrameLayout(context);
            portrait = new View(context);
            layer.addView(portrait, dp(48), dp(48));
            effects = new BattleEffects(context);
            layer.addView(effects, -1, -1);
            a.root().addView(layer, -1, -1);
        });
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
    }

    @After public void close() {
        if (app != null) app.close();
        settings.edit().clear().apply();
    }

    private int dp(int n) { return Ui.dp(context, n); }

    private void shoot(BattleEffects.Contact done) {
        effects.release(dp(200), dp(250), true, portrait, 5);
        effects.confirm(portrait, true, false, 5, null, done);
    }

    @Test public void skippingOrRotatingSettlesEachPendingShotExactlyOnce() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        CountDownLatch finalShot = new CountDownLatch(1);
        app.onActivity(a -> {
            assertTrue(portrait.isShown() && portrait.getWidth() > 0);
            shoot(animated -> calls.incrementAndGet());
            effects.clear(true);
            effects.clear(true);
            assertEquals(1, calls.get());
            shoot(animated -> calls.incrementAndGet());
            effects.layout(0, 0, dp(260), dp(178));
            assertEquals(2, calls.get());
            shoot(animated -> finalShot.countDown());
        });
        assertTrue(finalShot.await(2, TimeUnit.SECONDS));
        assertEquals(2, calls.get());
    }

    @Test public void reducedMotionUpdatesHealthImmediatelyWithoutBurst() {
        settings.edit().putBoolean("reduce_motion", true).apply();
        app.onActivity(a -> {
            AtomicInteger calls = new AtomicInteger();
            shoot(animated -> {
                assertFalse(animated);
                calls.incrementAndGet();
            });
            assertEquals(1, calls.get());
            effects.clear(true);
            assertEquals(1, calls.get());
        });
    }

    @Test public void quickStreakIsAboveVerdictAndOptionsInPortrait() {
        app.onActivity(a -> {
            BattleMessage verdict = new BattleMessage(context, Positions.ANCHOR_FEEDBACK);
            BattleMessage streak = new BattleMessage(context, Positions.ANCHOR_FLOW);
            List<BattleMessage> messages = Arrays.asList(verdict, streak);
            for (BattleMessage message : messages) message.reset(Positions.SCENE_QUICK);
            verdict.show("答对", "正确释义 · 进入", Ui.GREEN, 0);
            streak.show("5 连击  ·  进入心流", Ui.CYAN, 0);
            for (int[] size : new int[][]{{320, 530}, {384, 760}}) {
                int w = dp(size[0]), h = dp(size[1]);
                for (BattleMessage message : messages) {
                    message.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.AT_MOST),
                            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.AT_MOST));
                    message.place(w, h, messages, h / 3, h / 2, 0, 0, 0, h - dp(14));
                }
                assertTrue(streak.getTop() >= 0);
                assertTrue(streak.getBottom() < verdict.getTop());
                assertTrue(verdict.getBottom() < h / 2);
            }
        });
    }
}
