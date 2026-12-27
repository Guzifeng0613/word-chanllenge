package com.guzifeng.worddungeon;

import android.content.Context;
import android.content.SharedPreferences;
import android.database.sqlite.SQLiteDatabase;
import android.graphics.Rect;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.guzifeng.worddungeon.core.GameConfig;
import com.guzifeng.worddungeon.core.WordRec;
import com.guzifeng.worddungeon.server.BackendRouter;
import com.guzifeng.worddungeon.store.ProgressStore;
import com.guzifeng.worddungeon.ui.HomeView;
import com.guzifeng.worddungeon.ui.RewardDrawView;
import com.guzifeng.worddungeon.ui.ShopView;
import com.guzifeng.worddungeon.ui.SpringView;
import com.guzifeng.worddungeon.ui.Ui;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static com.guzifeng.worddungeon.MainActivity.Screen;
import static org.junit.Assert.*;

/** Run against the real Activity and bundled word bank, without resetting any progress. */
@RunWith(AndroidJUnit4.class)
public class NativeUiTest {
    private ActivityScenario<MainActivity> app;

    @Before public void launch() {
        app = ActivityScenario.launch(MainActivity.class);
        awaitLabel("开始远征");
    }

    @After public void close() {
        if (app != null) app.close();
    }

    @Test public void switchingModesUpdatesLaunchActionAndVisibleControls() {
        app.onActivity(a -> {
            click(a, "快刷");
            require(a, "开始快刷");
            require(a, "普通");
            require(a, "困难");
            require(a, "地狱");
            click(a, "无尽");
            require(a, "开始无尽");
            assertNull(find(a.root(), "地狱"));
            click(a, "远征");
            require(a, "开始远征");
        });
    }

    @Test public void launchButtonStaysInViewOnSmallPhonesAndAfterRotation() {
        app.onActivity(a -> {
            HomeView home = new HomeView(a);
            for (int[] dp : new int[][]{{320, 568}, {592, 296}, {384, 760}}) {
                int width = Ui.dp(a, dp[0]), height = Ui.dp(a, dp[1]);
                home.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
                home.layout(0, 0, width, height);
                View label = find(home, "开始远征");
                assertNotNull(label);
                View button = (View) label.getParent();
                Rect box = new Rect();
                button.getDrawingRect(box);
                home.offsetDescendantRectToMyCoords(button, box);
                assertTrue("Clipped " + box, new Rect(0, 0, width, height).contains(box));
                assertTrue(box.height() >= Ui.dp(a, 44));
            }
        });
    }

    @Test public void achievementGridMeasuresEveryCard() {
        app.onActivity(a -> click(a, "成就"));
        awaitLabel("圣者觉醒");
        app.onActivity(a -> {
            String[] titles = {"初战告捷", "穿透迷雾", "征服深渊", "远征通关", "连击高手",
                    "弹无虚发", "初具规模", "词典大成", "渐入佳境", "词汇达人",
                    "坚持不懈", "一周不辍", "深渊行者", "深渊主宰", "圣者觉醒"};
            for (String title : titles) {
                View label = require(a, title);
                assertTrue(title, label.getWidth() > 0 && label.getHeight() > 0);
                View card = (View) label.getParent();
                assertTrue(title + " collapsed", card.getHeight() >= label.getHeight());
            }
            a.onBackPressed();
            assertEquals(Screen.HOME, a.screen());
        });
    }

    @Test public void nestedPagesReturnToTheirSource() {
        app.onActivity(a -> {
            click(a, "设置");
            click(a, "数据");
            String[] labels = {"回顾看板", "错词本", "成就墙", "词魂祭坛"};
            Screen[] destinations = {Screen.STATS, Screen.WRONGBOOK, Screen.ACHIEVEMENTS, Screen.ALTAR};
            for (int i = 0; i < labels.length; i++) {
                click(a, labels[i]);
                assertEquals(destinations[i], a.screen());
                a.onBackPressed();
                assertEquals(Screen.SETTINGS, a.screen());
                require(a, "学习概况");
            }
            click(a, "体验");
            click(a, "提示框位置");
            assertEquals(Screen.POSITION_EDITOR, a.screen());
            a.onBackPressed();
            require(a, "减少动态效果");
            a.onBackPressed();
            assertEquals(Screen.HOME, a.screen());
            click(a, "学习统计");
            assertEquals(Screen.STATS, a.screen());
            a.onBackPressed();
            assertEquals(Screen.HOME, a.screen());
        });
    }

    @Test public void positionEditorFitsEachEntirePreview() {
        app.onActivity(a -> {
            click(a, "设置");
            click(a, "体验");
            click(a, "提示框位置");
        });
        String[][] samples = {
                {"远征", "alarm", "荣誉，光荣", "生命 100/100"},
                {"快刷", "快速刷题", "alarm", "荣誉，光荣"},
                {"错词复习", "1 / 8", "focus", "记住了"}
        };
        for (String[] section : samples) {
            app.onActivity(a -> click(a, section[0]));
            awaitLabel(section[1]);
            app.onActivity(a -> {
                for (int i = 1; i < section.length; i++) {
                    View label = require(a, section[i]);
                    assertTrue(section[0] + " / " + section[i] + " clipped",
                            label.getGlobalVisibleRect(new android.graphics.Rect()));
                }
            });
        }
    }

    @Test public void reducedMotionRemovesPageTransition() {
        app.onActivity(a -> {
            SharedPreferences p = a.getSharedPreferences("wd_ui", Context.MODE_PRIVATE);
            boolean hadKey = p.contains("reduce_motion");
            boolean wasOn = p.getBoolean("reduce_motion", false);
            try {
                click(a, "设置");
                click(a, "体验");
                if (!wasOn) click(a, "减少动态效果");
                assertFalse(Ui.motion(a));
                a.onBackPressed();
                View page = a.root().getChildAt(0);
                assertEquals(1f, page.getAlpha(), 0f);
                assertEquals(0f, page.getTranslationX(), 0f);
                assertEquals(0f, page.getTranslationY(), 0f);
            } finally {
                if (hadKey) p.edit().putBoolean("reduce_motion", wasOn).apply();
                else p.edit().remove("reduce_motion").apply();
            }
        });
    }

    @Test public void hiddenExamControlsOpenAndCloseWithoutDuplicatingDates() {
        app.onActivity(a -> {
            SharedPreferences prefs = a.getSharedPreferences("wd_ui", Context.MODE_PRIVATE);
            boolean existed = prefs.contains("exam_on");
            boolean enabled = prefs.getBoolean("exam_on", false);
            try {
                prefs.edit().putBoolean("exam_on", false).apply();
                click(a, "设置");
                assertNull(find(a.root(), "设置日期"));
                click(a, "考试倒计时");
                View date = require(a, "设置日期");
                click(a, "考试倒计时");
                assertNull(find(a.root(), "设置日期"));
                click(a, "考试倒计时");
                assertSame(date, require(a, "设置日期"));
            } finally {
                if (existed) prefs.edit().putBoolean("exam_on", enabled).apply();
                else prefs.edit().remove("exam_on").apply();
            }
        });
    }

    @Test public void answerButtonsActivateOnReleaseButIgnoreCanceledGestures() {
        AtomicInteger clicks = new AtomicInteger();
        app.onActivity(a -> {
            View button = Ui.button(a, "测试选项", Ui.BLUE, Ui.WHITE, false);
            Ui.answerButton(button);
            button.setOnClickListener(v -> clicks.incrementAndGet());
            a.root().addView(button, Ui.dp(a, 150), Ui.dp(a, 64));
        });
        awaitLabel("测试选项");
        app.onActivity(a -> {
            View button = require(a, "测试选项");
            touch(button, MotionEvent.ACTION_DOWN, 15);
            assertTrue(button.isPressed());
            touch(button, MotionEvent.ACTION_CANCEL, 15);
            assertFalse(button.isPressed());
            touch(button, MotionEvent.ACTION_DOWN, 15);
            touch(button, MotionEvent.ACTION_MOVE, button.getWidth() * 2f);
            touch(button, MotionEvent.ACTION_UP, 15);
            assertEquals(0, clicks.get());
            touch(button, MotionEvent.ACTION_DOWN, 15);
            touch(button, MotionEvent.ACTION_UP, 15);
            assertEquals(1, clicks.get());
            assertTrue(button.performClick());
            assertEquals(2, clicks.get());
        });
    }

    private static void touch(View button, int action, float x) {
        long now = SystemClock.uptimeMillis();
        MotionEvent event = MotionEvent.obtain(now, now, action, x, 15, 0);
        try { button.dispatchTouchEvent(event); }
        finally { event.recycle(); }
    }

    @Test public void progressTrackReflectsFractionAndClamps() {
        app.onActivity(a -> {
            for (float f : new float[]{-0.5f, 0, .25f, .75f, 1f, 1.5f}) {
                View[] bar = Ui.bar(a, f, Ui.BLUE, Ui.CYAN, 6);
                bar[0].measure(View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(16, View.MeasureSpec.EXACTLY));
                assertEquals(Math.round(400 * Math.min(1f, Math.max(0f, f))), bar[1].getMeasuredWidth());
            }
        });
    }

    @Test public void springStartsWithMostMissedWordAndCapsHealing() {
        app.onActivity(a -> {
            Map<String, String[]> words = new LinkedHashMap<>();
            words.put("often", new String[]{"adv.", "常常", "1"});
            words.put("river", new String[]{"n.", "河流", "3"});
            AtomicInteger hp = new AtomicInteger();
            AtomicBoolean left = new AtomicBoolean();
            a.root().addView(new SpringView(a, words, 69, 100, new SpringView.OnSpring() {
                @Override public void onHeal(int value) { hp.set(value); }
                @Override public void onDone() { left.set(true); }
            }));
            assertEquals(99, hp.get());
            require(a, "river");
            click(a, "记得  +1 生命");
            require(a, "often");
            assertEquals(100, hp.get());
            click(a, "不记得");
            require(a, "复习完成");
            click(a, "前往商店");
            assertTrue(left.get());
        });
    }

    @Test public void onlyOneRewardCanBeChosen() {
        AtomicInteger chosen = new AtomicInteger();
        app.onActivity(a -> a.root().addView(new RewardDrawView(a, null, 25, 40,
                new RewardDrawView.OnReward() {
                    @Override public void onReward(JSONObject card) {
                        assertNotNull(card);
                        chosen.incrementAndGet();
                    }
                    @Override public void onReroll() { fail("Already chose a card"); }
                })));
        awaitLabel("选择");
        app.onActivity(a -> {
            click(a, "选择");
            click(a, "选择");
            click(a, "放弃选卡");
            click(a, "刷新一组 · 25 词魂");
            assertEquals(1, chosen.get());
        });
    }

    @Test public void shopGuardsPendingPurchaseAndAllowsRetry() {
        app.onActivity(a -> {
            AtomicReference<ShopView.Result> pending = new AtomicReference<>();
            AtomicInteger bought = new AtomicInteger();
            AtomicInteger left = new AtomicInteger();
            ShopView.Item potion = new ShopView.Item("heal", "血药", "恢复 30 点生命", 30, null);
            a.root().addView(new ShopView(a, 35, Collections.singletonList(potion), 25,
                    new ShopView.OnShop() {
                        @Override public void onBuy(String kind, int price, JSONObject card, ShopView.Result result) {
                            assertEquals(30, price);
                            bought.incrementAndGet();
                            pending.set(result);
                        }
                        @Override public void onReroll(ShopView.Result result) { fail("Purchase in progress"); }
                        @Override public void onLeave() { left.incrementAndGet(); }
                    }));
            click(a, "30 词魂");
            click(a, "购买中");
            click(a, "刷新商品 · 25 词魂");
            click(a, "离开商店，进入下一层");
            assertEquals(1, bought.get());
            assertEquals(0, left.get());
            pending.get().done(false);
            click(a, "30 词魂");
            pending.get().done(true);
            assertEquals(2, bought.get());
            assertFalse(require(a, "已购买").isEnabled());
            click(a, "离开商店，进入下一层");
            assertEquals(1, left.get());
        });
    }

    private BackendRouter router() {
        AtomicReference<BackendRouter> ref = new AtomicReference<>();
        app.onActivity(a -> ref.set(a.router()));
        assertNotNull(ref.get());
        return ref.get();
    }

    @Test public void homeCountsAgreeWithFullLibrary() throws Exception {
        BackendRouter api = router();
        JSONObject stats = api.dispatch("/stats/daily", "GET", null);
        JSONObject book = api.dispatch("/wrongbook", "GET", null);
        JSONObject due = api.dispatch("/review/due", "POST", null);
        assertEquals(book.getJSONObject("summary").getInt("total"), stats.getInt("wrong_total"));
        assertEquals(due.getInt("review_quota"), stats.getInt("review_quota"));
        assertEquals(due.getInt("review_done"), stats.getInt("review_done"));
        // A scheduled word can become due while the two requests are running.
        assertTrue(due.getInt("learning_count") >= stats.getInt("due_learning"));
        assertTrue(due.getInt("review_count") >= stats.getInt("due_graduated"));
    }

    @Test public void openingContainsTheFirstQuestionAndOnlyTheRequiredEncounter() throws Exception {
        BackendRouter api = router();
        JSONObject stats = api.dispatch("/stats/daily", "GET", null);
        for (String mode : new String[]{"campaign", "endless", "quick"}) {
            JSONObject args = new JSONObject().put("mode", mode).put("book", "gaokao").put("layer", 1);
            if ("quick".equals(mode)) args.put("quick_level", "normal");
            JSONObject opening = api.dispatch("/battle/start", "POST", args);
            assertEquals(stats.getInt("level"), opening.getInt("level"));
            assertEquals(stats.getJSONObject("altar").optInt("edge"), opening.getJSONObject("altar").optInt("edge"));
            assertFalse(opening.getJSONObject("quiz").getString("word").isEmpty());
            assertEquals(!"quick".equals(mode), opening.has("enemy"));
            if ("campaign".equals(mode)) {
                assertEquals(0, opening.getJSONObject("enemy").getInt("enc_index"));
            }
        }
    }

    @Test public void damageAndRewardUseTheSameFinalHit() throws Exception {
        ProgressStore store = ProgressStore.get(App.ctx());
        SQLiteDatabase db = store.getWritableDatabase();
        db.beginTransaction();
        try {
            store.saveMeta(store.getMeta().put("altar", new JSONObject()).put("souls", 0));
            WordRec fresh = new WordRec();
            fresh.due = System.currentTimeMillis() + 86400000;
            BackendRouter api = new BackendRouter(App.ctx());
            JSONObject answer = new JSONObject().put("word", "apple").put("answer", "apple")
                    .put("qtype", "cn2en").put("mode", "campaign").put("book", "gaokao")
                    .put("time_limit", 8).put("remain", 7).put("souls", 10)
                    .put("soul_magnet", true).put("focus_revenge", true);
            for (int hp : new int[]{20, 19}) {
                store.upsertRec("apple", fresh, System.currentTimeMillis() / 1000);
                JSONObject hit = api.dispatch("/quiz/answer", "POST", answer.put("enemy_hp", hp));
                int reward = hp == 19 ? 25 : 0; // 20 fast-kill souls plus 5 in-run magnet souls
                assertEquals(19, hit.getInt("damage"));
                assertEquals(19, hit.getJSONObject("detail").getInt("total"));
                assertEquals(reward, hit.getInt("soul_gain"));
                assertEquals(10 + reward, hit.getInt("souls"));
                assertEquals(hp == 19 ? 20 : 0, store.getMeta().getInt("souls"));
            }
        } finally {
            db.endTransaction();
        }
    }

    @Test public void singleWordWritesRefreshTheHomeAndReviewSnapshots() throws Exception {
        // Keep this router private to the rollback transaction. Never publish a
        // simulated word or answer to the running Activity.
        ProgressStore store = ProgressStore.get(App.ctx());
        SQLiteDatabase db = store.getWritableDatabase();
        db.beginTransaction();
        try {
            String word = "apple";
            WordRec fresh = new WordRec();
            fresh.due = System.currentTimeMillis() + 86400000;
            store.upsertRec(word, fresh, System.currentTimeMillis() / 1000);
            BackendRouter api = new BackendRouter(App.ctx());
            int before = api.dispatch("/stats/daily", "GET", null).getInt("wrong_total");
            JSONObject response = api.dispatch("/quiz/answer", "POST", new JSONObject()
                    .put("word", word).put("answer", "wrong").put("qtype", "en2cn")
                    .put("mode", "quick").put("quick_level", "hard").put("book", "gaokao"));
            assertFalse(response.getBoolean("correct"));
            WordRec missed = store.loadWord(word);
            assertEquals(1, missed.wrongCount);
            assertEquals(Integer.valueOf(1), missed.wrongBy.get("hard").get("en2cn"));
            assertEquals(before + 1, api.dispatch("/stats/daily", "GET", null).getInt("wrong_total"));
            api.dispatch("/wrongbook/review", "POST", new JSONObject()
                    .put("word", word).put("remembered", true));
            WordRec reviewed = store.loadWord(word);
            assertTrue(reviewed.quickPass);
            assertTrue(reviewed.wrongBy.isEmpty());
            assertEquals(0, reviewed.wrongCount);
            assertEquals(before, api.dispatch("/stats/daily", "GET", null).getInt("wrong_total"));
        } finally {
            db.endTransaction();
        }
    }

    @Test public void finishCountsAsRunOnlyAndUnlocksClearedFloors() throws Exception {
        BackendRouter api = router();
        ProgressStore store = ProgressStore.get(App.ctx());
        SQLiteDatabase db = store.getWritableDatabase();
        db.beginTransaction();
        try {
            store.saveMeta(store.getMeta().put("ach", new JSONArray()));
            JSONObject before = api.dispatch("/stats/daily", "GET", null).getJSONObject("daily");
            JSONObject run = new JSONObject().put("mode", "campaign").put("layer", 2).put("win", false);
            String loss = api.dispatch("/progress/finish", "POST", run).getJSONArray("ach").toString();
            assertTrue(loss.contains("boss1"));
            assertFalse(loss.contains("boss2"));
            assertFalse(loss.contains("first_win"));
            JSONObject after = api.dispatch("/stats/daily", "GET", null).getJSONObject("daily");
            assertEquals(before.getInt("questions"), after.getInt("questions"));
            assertEquals(before.getInt("correct"), after.getInt("correct"));
            assertEquals(before.getInt("run") + 1, after.getInt("run"));
            run.put("layer", GameConfig.LAYER_COUNT).put("win", true);
            String win = api.dispatch("/progress/finish", "POST", run).getJSONArray("ach").toString();
            assertTrue(win.contains("boss3"));
            assertTrue(win.contains("first_win"));
        } finally {
            // No setTransactionSuccessful(). Always roll back these simulated runs.
            db.endTransaction();
        }
    }

    private void awaitLabel(String text) {
        long end = SystemClock.uptimeMillis() + 12000;
        AtomicBoolean ready = new AtomicBoolean();
        do {
            app.onActivity(a -> {
                View v = find(a.root(), text);
                ready.set(v != null && v.isLaidOut() && v.getHeight() > 0);
            });
            if (ready.get()) return;
            SystemClock.sleep(40);
        } while (SystemClock.uptimeMillis() < end);
        fail("Timed out waiting for " + text);
    }

    private static void click(MainActivity a, String text) {
        View v = require(a, text);
        while (!v.isClickable() && v.getParent() instanceof View) v = (View) v.getParent();
        assertTrue("Missing action for " + text, v.isEnabled() && v.performClick());
    }

    private static View require(MainActivity a, String text) {
        View v = find(a.root(), text);
        assertNotNull("Missing " + text + " on " + a.screen(), v);
        return v;
    }

    static View find(View v, String text) {
        if (v.getVisibility() != View.VISIBLE) return null;
        if (v instanceof TextView && text.contentEquals(((TextView) v).getText())) return v;
        if (v instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) v;
            for (int i = 0; i < group.getChildCount(); i++) {
                View label = find(group.getChildAt(i), text);
                if (label != null) return label;
            }
        }
        return null;
    }
}
