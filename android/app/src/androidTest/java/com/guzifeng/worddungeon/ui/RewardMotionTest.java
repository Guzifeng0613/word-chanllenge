package com.guzifeng.worddungeon.ui;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.os.SystemClock;
import android.view.ContextThemeWrapper;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.guzifeng.worddungeon.MainActivity;
import com.guzifeng.worddungeon.core.CardCatalog;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import static org.junit.Assert.*;

/** 只展示临时组件，不创建真实对局、购买物品或写入结算。 */
@RunWith(AndroidJUnit4.class)
public class RewardMotionTest {
    private ActivityScenario<MainActivity> app;
    private SharedPreferences testUi;

    @Before public void launch() {
        testUi = InstrumentationRegistry.getInstrumentation().getTargetContext()
                .getSharedPreferences("reward_motion_test", Context.MODE_PRIVATE);
        testUi.edit().putBoolean("sfx", false).putBoolean("vibrate", false)
                .putBoolean("reduce_motion", false).apply();
        app = ActivityScenario.launch(MainActivity.class);
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
    }

    @After public void close() {
        if (app != null) app.close();
        testUi.edit().clear().apply();
    }

    private Context narrow(MainActivity activity) {
        Configuration config = new Configuration(activity.getResources().getConfiguration());
        config.fontScale = 1.2f;
        config.screenWidthDp = 320;
        config.screenHeightDp = 640;
        return new ContextThemeWrapper(activity.createConfigurationContext(config),
                android.R.style.Theme_Material_Light_NoActionBar) {
            @Override public SharedPreferences getSharedPreferences(String name, int mode) {
                return "wd_ui".equals(name) ? testUi : super.getSharedPreferences(name, mode);
            }
        };
    }

    private static final class Events implements RewardDrawView.OnReward {
        int chosen, refreshed;
        JSONObject selected;
        @Override public void onReward(JSONObject card) { chosen++; selected = card; }
        @Override public void onReroll() { refreshed++; }
    }

    @Test public void firstFrameTapWorksAndCancelDoesNotChoose() {
        app.onActivity(a -> {
            Events events = new Events();
            RewardDrawView sheet = new RewardDrawView(narrow(a), null, 25, 40, events);
            a.root().addView(sheet);
            layout(sheet, 320, 560);
            // 整个序列在同一主线程回调内完成，翻面动画还没有机会进入下一帧。
            RewardCard first = card(sheet, "速记");
            touch(first, MotionEvent.ACTION_DOWN);
            assertTrue(first.isPressed());
            touch(first, MotionEvent.ACTION_CANCEL);
            assertFalse(first.isPressed());
            assertEquals(0, events.chosen);

            RewardCard second = card(sheet, "灵光乍现");
            touch(second, MotionEvent.ACTION_DOWN);
            touch(second, MotionEvent.ACTION_UP);
            assertEquals(1, events.chosen);
            assertEquals("flash", events.selected.optString("id"));
            first.performClick();
            label(sheet, "放弃选卡").performClick();
            label(sheet, "刷新一组 · 25 词魂").performClick();
            assertEquals(1, events.chosen);
            assertEquals(0, events.refreshed);
            a.root().removeView(sheet);
        });
    }

    @Test public void pendingRerollBlocksSelectionAndSkipUntilFailure() {
        app.onActivity(a -> {
            Events events = new Events();
            RewardDrawView sheet = new RewardDrawView(narrow(a), null, 25, 40, events);
            a.root().addView(sheet);
            View refresh = label(sheet, "刷新一组 · 25 词魂");
            refresh.performClick();
            assertTrue(sheet.isPending());
            assertFalse(refresh.isEnabled());
            card(sheet, "致命一击").performClick();
            label(sheet, "放弃选卡").performClick();
            assertEquals(0, events.chosen);
            assertEquals(1, events.refreshed);
            sheet.refreshFailed();
            assertFalse(sheet.isPending());
            assertTrue(refresh.isEnabled());
            label(sheet, "放弃选卡").performClick();
            assertEquals(1, events.chosen);
            assertNull(events.selected);
            a.root().removeView(sheet);
        });
    }

    @Test public void extraCardsRemainAvailableAfterInterruptionAndWithReducedMotion() throws Exception {
        JSONArray slots = new JSONArray();
        for (String id : new String[]{"immortal", "doubleedged", "spellmaster", "steady", "critstorm"}) {
            slots.put(new JSONObject().put("card", CardCatalog.byId(id).toJson()));
        }
        JSONObject draw = new JSONObject().put("slots", slots);
        app.onActivity(a -> {
            Events events = new Events();
            Context c = narrow(a);
            RewardDrawView sheet = new RewardDrawView(c, draw, 25, 40, events);
            a.root().addView(sheet);
            a.root().removeView(sheet);
            a.root().addView(sheet);
            layout(sheet, 620, 300);
            RewardCard last = card(sheet, "暴击风暴");
            assertTrue(last.getHeight() > 0);
            assertEquals(1f, last.getScaleX(), 0f);
            assertEquals(1f, last.getAlpha(), 0f);
            a.root().removeView(sheet);

            testUi.edit().putBoolean("reduce_motion", true).apply();
            assertFalse(Ui.motion(c));
            RewardDrawView quiet = new RewardDrawView(c, draw, 25, 40, events, true);
            a.root().addView(quiet);
            layout(quiet, 320, 560);
            assertFalse(label(quiet, "本组已刷新").isEnabled());
            TextView detail = label(quiet, CardCatalog.byId("doubleedged").desc);
            assertTrue(detail.getLineCount() > 1);
            assertTrue(detail.getHeight() >= detail.getLayout().getHeight());
            card(quiet, "暴击风暴").performClick();
            assertEquals(1, events.chosen);
            assertEquals("critstorm", events.selected.optString("id"));
            a.root().removeView(quiet);
        });
    }

    @Test public void reopeningRewardsAfterRapidCollapseDoesNotLeaveInvisibleControls() {
        app.onActivity(a -> {
            ResultView result = new ResultView(a);
            a.root().addView(result);
            layout(result, 320, 560);
            View toggle = (View) label(result, "本局收获").getParent();
            toggle.performClick();
            layout(result, 320, 560);
            assertTrue(label(result, "精华").isShown());
            toggle.performClick();
            assertFalse(label(result, "精华").isShown());
            toggle.performClick();
            layout(result, 320, 560);
            assertTrue(label(result, "词魂").isShown());
            a.root().removeView(result);
            a.root().addView(result);
            layout(result, 640, 300);
            assertTrue(label(result, "返回主页").isShown());
            assertTrue(label(result, "再来一局").isShown());
            a.root().removeView(result);
        });
    }

    private static void layout(View view, int w, int h) {
        int width = Ui.dp(view.getContext(), w), height = Ui.dp(view.getContext(), h);
        view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, width, height);
    }

    private static void touch(View v, int action) {
        long t = SystemClock.uptimeMillis();
        MotionEvent event = MotionEvent.obtain(t, t, action, v.getWidth() / 2f, v.getHeight() / 2f, 0);
        try { assertTrue(v.dispatchTouchEvent(event)); } finally { event.recycle(); }
    }

    private static RewardCard card(View panel, String name) {
        View v = label(panel, name);
        while (!(v instanceof RewardCard)) v = (View) v.getParent();
        return (RewardCard) v;
    }

    private static TextView label(View root, String text) {
        TextView found = find(root, text);
        assertNotNull(text, found);
        return found;
    }

    private static TextView find(View v, String text) {
        if (v instanceof TextView && text.contentEquals(((TextView) v).getText())) return (TextView) v;
        if (v instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) v;
            for (int i = 0; i < group.getChildCount(); i++) {
                TextView found = find(group.getChildAt(i), text);
                if (found != null) return found;
            }
        }
        return null;
    }
}
