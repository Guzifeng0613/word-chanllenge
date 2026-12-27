package com.guzifeng.worddungeon;

import android.app.Instrumentation;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SdkSuppress;
import androidx.test.platform.app.InstrumentationRegistry;

import com.guzifeng.worddungeon.core.RunState;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import static com.guzifeng.worddungeon.MainActivity.Screen;
import static com.guzifeng.worddungeon.NativeUiTest.find;
import static org.junit.Assert.*;
import static org.junit.Assume.assumeTrue;

/**
 * Opt in with -e measureUi navigation|campaign|quick|search|gestures|prefetch on a disposable emulator.
 * Playing a round writes real answers. Default test runs never play a round.
 * Measures dispatch to first submitted frame, excluding system input and display latency.
 */
@SdkSuppress(minSdkVersion = 29)
@RunWith(AndroidJUnit4.class)
public class InteractionTimingTest {
    private final Instrumentation runner = InstrumentationRegistry.getInstrumentation();
    private final Map<String, List<Double>> samples = new LinkedHashMap<>();
    private final StringBuilder pages = new StringBuilder();
    private MainActivity activity;
    private View decor;
    private long down;
    private float x, y;

    @Test public void capture() throws InterruptedException {
        String mode = InstrumentationRegistry.getArguments().getString("measureUi", "");
        assumeTrue(!mode.isEmpty());
        try (ActivityScenario<MainActivity> app = ActivityScenario.launch(MainActivity.class)) {
            app.onActivity(a -> {
                activity = a;
                decor = a.getWindow().getDecorView();
            });
            // Only include input after the word bank and start button are ready.
            SystemClock.sleep(1500);
            assertTrue(activity.backendReady());
            assertTrue(decor.isHardwareAccelerated());
            switch (mode) {
                case "navigation": navigation(); break;
                case "quick": answers(true); break;
                case "campaign": answers(false); break;
                case "search": dictionary(); break;
                case "gestures": skipAfterPause(); break;
                case "prefetch": prefetchAcrossPauses(); break;
                default: fail("Unknown measurement mode " + mode);
            }
            report(mode);
        }
    }

    /** Register before dispatch so an immediate press/impact cannot miss its first frame. */
    private final class Frame implements ViewTreeObserver.OnPreDrawListener {
        final CountDownLatch submitted = new CountDownLatch(1);
        final String name;
        final BooleanSupplier visible;
        long nanos;

        Frame(String name, BooleanSupplier visible) {
            this.name = name;
            this.visible = visible;
        }

        @Override public boolean onPreDraw() {
            if (!visible.getAsBoolean()) return true;
            ViewTreeObserver observer = decor.getViewTreeObserver();
            observer.removeOnPreDrawListener(this);
            observer.registerFrameCommitCallback(() -> {
                nanos = System.nanoTime();
                submitted.countDown();
            });
            return true;
        }
    }

    private void measure(Runnable dispatch, Frame... frames) throws InterruptedException {
        long[] start = new long[1];
        runner.runOnMainSync(() -> {
            for (Frame frame : frames) decor.getViewTreeObserver().addOnPreDrawListener(frame);
            start[0] = System.nanoTime();
            dispatch.run();
        });
        for (Frame frame : frames) {
            assertTrue("Missing frame for " + frame.name, frame.submitted.await(3, TimeUnit.SECONDS));
            double ms = (frame.nanos - start[0]) / 1_000_000.0;
            samples.computeIfAbsent(frame.name, key -> new ArrayList<>()).add(ms);
        }
    }

    private void report(String mode) {
        StringBuilder result = new StringBuilder("\n").append(mode).append("  (ms)\n");
        samples.forEach((group, times) -> {
            int limit = group.equals("press") || group.equals("impact") ? 50 : 200;
            int over = 0;
            for (double ms : times) if (ms > limit) over++;
            Collections.sort(times);
            int n = times.size();
            double median = (times.get((n - 1) / 2) + times.get(n / 2)) / 2;
            result.append(String.format(Locale.ROOT,
                    "%s n=%d median=%.2f p95=%.2f max=%.2f over%d=%d%n", group, n, median,
                    times.get((int) Math.ceil(n * .95) - 1), times.get(n - 1), limit, over));
        });
        Bundle status = new Bundle();
        result.append(pages);
        status.putString(Instrumentation.REPORT_KEY_STREAMRESULT, result.toString());
        runner.sendStatus(0, status);
    }

    private void touch(int action) {
        long now = SystemClock.uptimeMillis();
        if (action == MotionEvent.ACTION_DOWN) down = now;
        MotionEvent event = MotionEvent.obtain(down, now, action, x, y, 0);
        event.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        try {
            assertTrue(decor.dispatchTouchEvent(event));
        } finally {
            event.recycle();
        }
    }

    private void tap(Supplier<View> target, Frame... response) throws InterruptedException {
        View[] control = new View[1];
        runner.runOnMainSync(() -> {
            View v = target.get();
            assertNotNull("Control missing on " + activity.screen(), v);
            Rect rect = new Rect();
            assertTrue(v.getGlobalVisibleRect(rect));
            int[] origin = new int[2];
            decor.getLocationOnScreen(origin);
            x = rect.centerX() - origin[0];
            y = rect.centerY() - origin[1];
            while (!v.isClickable() && v.getParent() instanceof View) v = (View) v.getParent();
            control[0] = v;
        });
        if (response[0].name.equals("skip")) {
            runner.runOnMainSync(() -> touch(MotionEvent.ACTION_DOWN));
        } else {
            measure(() -> touch(MotionEvent.ACTION_DOWN), new Frame("press", () ->
                    control[0].getScaleX() < 1 || control[0].getAlpha() < 1 || control[0].isPressed()));
        }
        SystemClock.sleep(40);
        measure(() -> touch(MotionEvent.ACTION_UP), response);
        // Keep separate inputs outside the previous transition. Never add this to the sample.
        SystemClock.sleep(240);
    }

    private View text(String label) { return find(activity.root(), label); }

    private void change(String tab, String expected) throws InterruptedException {
        tap(() -> text(tab), new Frame("tab", () -> text(expected) != null));
    }

    private void open(String label, Screen screen) throws InterruptedException {
        tap(() -> text(label), new Frame("page", () -> activity.screen() == screen));
        List<Double> values = samples.get("page");
        pages.append(String.format(Locale.ROOT, "open(%s) %.2f ms%n", screen, values.get(values.size() - 1)));
    }

    private void back() throws InterruptedException {
        measure(activity::onBackPressed, new Frame("back", () -> activity.screen() == Screen.HOME));
        SystemClock.sleep(240);
    }

    private void navigation() throws InterruptedException {
        for (int i = 0; i < 3; i++) {
            change("无尽", "开始无尽");
            change("快刷", "开始快刷");
            change("远征", "开始远征");
            open("错词本", Screen.WRONGBOOK);
            back();
            open("成就", Screen.ACHIEVEMENTS);
            back();
            open("学习统计", Screen.STATS);
            back();
            open("设置", Screen.SETTINGS);
            change("体验", "减少动态效果");
            change("数据", "学习概况");
            change("关于", "怎么玩");
            change("学习", "每日目标");
            back();
        }
    }

    /** Time the first move that crosses the pull threshold, including view construction.
     * Query time includes the debounce, worker, ranking and list layout. IME startup is separate. */
    private void dictionary() throws InterruptedException {
        for (String query : new String[] {"apple", "a", "tion"}) {
            runner.runOnMainSync(() -> {
                Rect rect = new Rect();
                assertTrue(text("单词地下城").getGlobalVisibleRect(rect));
                int[] origin = new int[2];
                decor.getLocationOnScreen(origin);
                x = rect.centerX() - origin[0];
                y = rect.centerY() - origin[1];
                touch(MotionEvent.ACTION_DOWN);
            });
            SystemClock.sleep(36);
            measure(() -> {
                y += 54 * decor.getResources().getDisplayMetrics().density;
                touch(MotionEvent.ACTION_MOVE);
            }, new Frame("pull", () -> SearchPanelTest.input(activity) != null));
            runner.runOnMainSync(() -> touch(MotionEvent.ACTION_UP));
            SystemClock.sleep(360);
            measure(() -> SearchPanelTest.input(activity).setText(query),
                    new Frame("search", () -> SearchPanelTest.listReady(activity)));
            SystemClock.sleep(120);
            tap(() -> ((ViewGroup) SearchPanelTest.list(activity).getChildAt(0)).getChildAt(0),
                    new Frame("detail", () -> SearchPanelTest.panel(activity).isDetailOpen()));
            measure(activity::onBackPressed, new Frame("list", () ->
                    !SearchPanelTest.panel(activity).isDetailOpen() && SearchPanelTest.listReady(activity)));
            SystemClock.sleep(180);
            measure(activity::onBackPressed, new Frame("close", () ->
                    SearchPanelTest.panel(activity) == null && text("单词地下城") != null));
            SystemClock.sleep(200);
        }
    }

    // Observe gameplay without exposing test hooks in the release API. Only run on the UI thread.
    private Object state(String key) {
        View battle = activity.root().getChildAt(0);
        try {
            Field field = battle.getClass().getDeclaredField(key);
            field.setAccessible(true);
            return field.get(battle);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private boolean asking() {
        return activity.screen() == Screen.BATTLE && (boolean) state("answering");
    }

    private boolean onUi(BooleanSupplier condition) {
        boolean[] result = new boolean[1];
        runner.runOnMainSync(() -> result[0] = condition.getAsBoolean());
        return result[0];
    }

    private View option(boolean right) {
        JSONObject quiz = (JSONObject) state("quiz");
        List<?> options = (List<?>) state("optionViews");
        List<?> values = (List<?>) state("optionValues");
        int index = values.indexOf(quiz.optString("correct"));
        assertTrue(index >= 0);
        return (View) options.get(right ? index : (index + 1) % options.size());
    }

    private void startRound(boolean quick) throws InterruptedException {
        if (quick) {
            change("快刷", "开始快刷");
            runner.runOnMainSync(() -> {
                View normal = text("普通");
                while (!normal.isClickable()) normal = (View) normal.getParent();
                assertTrue(normal.performClick());
            });
            SystemClock.sleep(240);
        }
        tap(() -> text(quick ? "开始快刷" : "开始远征"), new Frame("launch", this::asking));
    }

    /** Exercise the original tap point again, where an option on the next word may appear. */
    private void skipAfterPause() throws InterruptedException {
        startRound(true);
        tap(() -> option(true), new Frame("impact", () -> (boolean) state("impactStarted")),
                new Frame("verdict", () -> ((View) state("feedback")).isShown()));
        runner.runOnMainSync(activity::onBackPressed);
        SystemClock.sleep(3150); // longer than the longest reading preference
        runner.runOnMainSync(() -> {
            assertTrue((boolean) state("paused"));
            assertEquals(1, state("questionsInRun"));
            assertNotNull(state("feedbackAction"));
            activity.onBackPressed();
            assertTrue(((View) state("feedback")).isShown());
            touch(MotionEvent.ACTION_DOWN);
            touch(MotionEvent.ACTION_UP);
            assertNull(state("feedbackAction"));
            touch(MotionEvent.ACTION_DOWN);
            assertTrue((boolean) state("consumeTap"));
            touch(MotionEvent.ACTION_UP);
        });
        SystemClock.sleep(350);
        Object[] next = new Object[1];
        runner.runOnMainSync(() -> {
            assertTrue(asking());
            next[0] = state("quiz");
        });
        // The original delayed callback must not skip another word.
        SystemClock.sleep(3050);
        runner.runOnMainSync(() -> {
            assertTrue(asking());
            assertSame(next[0], state("quiz"));
            assertEquals(1, state("questionsInRun"));
        });
    }

    /** Force both orderings of the skip and the draw without timing the database or relying on sleeps. */
    private void prefetchAcrossPauses() throws InterruptedException {
        startRound(true);
        for (int round = 1; round <= 2; round++) {
            boolean skipFirst = round == 2;
            int answered = round;
            CountDownLatch release = new CountDownLatch(1);
            CountDownLatch drained = new CountDownLatch(1);
            try {
                runner.runOnMainSync(() -> {
                    assertTrue(option(true).performClick());
                    // The answer is queued, but its callback cannot enqueue the next draw yet.
                    App.DATA.execute(() -> {
                        try {
                            release.await(8, TimeUnit.SECONDS);
                        } catch (InterruptedException interrupted) {
                            Thread.currentThread().interrupt();
                        }
                    });
                    activity.onBackPressed();
                });
                long limit = SystemClock.uptimeMillis() + 3000;
                while (!onUi(() -> (boolean) state("paused")) && SystemClock.uptimeMillis() < limit) {
                    SystemClock.sleep(10);
                }
                runner.runOnMainSync(() -> {
                    assertTrue((boolean) state("paused"));
                    assertNotNull(state("feedbackAction"));
                    assertEquals(answered, state("questionsInRun"));
                    assertFalse(asking());
                    if (skipFirst) {
                        activity.onBackPressed();
                        assertTrue(((View) state("feedback")).performClick());
                        assertNull(state("feedbackAction"));
                        assertFalse(asking());
                        activity.onBackPressed();
                    }
                    App.DATA.execute(drained::countDown);
                });
            } finally {
                release.countDown();
            }
            assertTrue(drained.await(3, TimeUnit.SECONDS));
            runner.runOnMainSync(() -> {
                assertTrue((boolean) state("paused"));
                assertFalse(asking());
                activity.onBackPressed();
                if (!skipFirst) {
                    assertFalse(asking());
                    assertTrue(((View) state("feedback")).performClick());
                }
                assertTrue(asking());
                assertNull(state("feedbackAction"));
                RunState run = RunState.fromJson((JSONObject) state("runState"));
                assertEquals(answered, run.drawnTotal);
                int drawn = 0;
                for (int count : run.drawn.values()) drawn += count;
                assertEquals(answered + 1, drawn);
            });
            runner.waitForIdleSync();
        }
    }

    private void answers(boolean quick) throws InterruptedException {
        startRound(quick);
        for (int i = 0; i < (quick ? 15 : 8); i++) {
            // Stop at a spelling question or layer boundary. Do not change the quiz sequence.
            if (!onUi(() -> asking() && !"spell".equals(((JSONObject) state("quiz")).optString("qtype")))) break;
            boolean right = i % 4 != 1;
            Frame contact = new Frame("impact", () -> (boolean) state("impactStarted"));
            Frame verdict = new Frame("verdict", () -> ((View) state("feedback")).isShown());
            if (!quick && right) {
                tap(() -> option(true), contact, verdict, new Frame("strike", () ->
                        ((View) state("damagePop")).isShown()));
            } else {
                tap(() -> option(right), contact, verdict);
            }
            if (!onUi(() -> activity.screen() == Screen.BATTLE && state("feedbackAction") != null)) break;
            tap(() -> text("点按继续"), new Frame("skip", () ->
                    activity.screen() != Screen.BATTLE || asking() || state("overlayView") != null));
        }
    }
}
