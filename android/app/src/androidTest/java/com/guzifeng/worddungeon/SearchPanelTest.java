package com.guzifeng.worddungeon;

import android.graphics.Rect;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.TextView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.guzifeng.worddungeon.core.WordBank;
import com.guzifeng.worddungeon.core.WordEntry;
import com.guzifeng.worddungeon.server.SearchKmp;
import com.guzifeng.worddungeon.ui.HomeView;
import com.guzifeng.worddungeon.ui.SearchPanelView;
import com.guzifeng.worddungeon.ui.Ui;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.Assert.*;

/** 真实 Activity、打包词库与原生手势分发。查词前后不重置或写入用户数据。 */
@RunWith(AndroidJUnit4.class)
public class SearchPanelTest {
    private ActivityScenario<MainActivity> app;
    private MainActivity activity;

    @Before public void launch() {
        app = ActivityScenario.launch(MainActivity.class);
        await(a -> a.backendReady() && find(a.root(), "开始远征") != null && a.root().isLaidOut());
        app.onActivity(a -> activity = a);
    }

    @After public void finish() {
        if (app != null) app.close();
    }

    @Test public void pullFromBlankSpaceOrTopButtonButNotHorizontalUpOrTinyMoves() {
        app.onActivity(a -> {
            HomeView home = (HomeView) find(a.root(), HomeView.class);
            Rect button = bounds(home, find(home, "我的进度"));
            int x = Ui.dp(a, 3), y = button.centerY();
            drag(home, x, y, Ui.dp(a, 68), Ui.dp(a, 4));
            drag(home, x, y, 0, -Ui.dp(a, 28));
            drag(home, x, y, 0, Ui.dp(a, 4));
            assertNull(find(a.root(), SearchPanelView.class));
            drag(home, x, y, 0, Ui.dp(a, 72));
            assertNotNull(find(a.root(), SearchPanelView.class));
            a.onBackPressed();
            assertNull(find(a.root(), SearchPanelView.class));
        });
        await(a -> find(a.root(), "我的进度") != null && !a.root().isLayoutRequested());
        app.onActivity(a -> {
            HomeView home = (HomeView) find(a.root(), HomeView.class);
            Rect button = bounds(home, find(home, "我的进度"));
            drag(home, button.centerX(), button.centerY(), 0, Ui.dp(a, 74));
            assertNotNull(find(a.root(), SearchPanelView.class));
            assertEquals(View.GONE, home.getVisibility());
        });
    }

    @Test public void pullStartingOnDailyProgressOrStartCancelsTheUnderlyingClick() {
        for (String key : new String[]{"今日进度", "答题", "开始远征"}) {
            await(a -> find(a.root(), "答题") != null && !a.root().isLayoutRequested());
            app.onActivity(a -> {
                HomeView home = (HomeView) find(a.root(), HomeView.class);
                View target = find(home, key);
                if (target == null && "今日进度".equals(key)) target = find(home, "今日达标");
                if (target == null && "开始远征".equals(key)) {
                    target = find(home, "开始快刷");
                    if (target == null) target = find(home, "开始无尽");
                }
                Rect start = bounds(home, target);
                drag(home, start.centerX(), start.centerY(), 0, Ui.dp(a, 64));
                assertNotNull(key, panel(a));
                assertEquals(MainActivity.Screen.HOME, a.screen());
                a.onBackPressed();
                assertNull(panel(a));
                assertEquals(MainActivity.Screen.HOME, a.screen());
            });
        }
    }

    @Test public void shortcutAndSearchFieldFitSmallScreensInBothOrientations() {
        app.onActivity(a -> {
            HomeView home = new HomeView(a);
            SearchPanelView panel = new SearchPanelView(a);
            for (int[] dp : new int[][]{{320, 568}, {592, 296}, {384, 760}}) {
                int width = Ui.dp(a, dp[0]), height = Ui.dp(a, dp[1]);
                Rect frame = new Rect(0, 0, width, height);
                for (View page : new View[]{home, panel}) {
                    page.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
                    page.layout(0, 0, width, height);
                }
                Rect search = bounds(home, find(home, "搜索单词"));
                Rect profile = bounds(home, find(home, "我的进度"));
                Rect field = bounds(panel, find(panel, EditText.class));
                Rect collapse = bounds(panel, find(panel, "收起"));
                assertTrue(frame.contains(search) && frame.contains(profile));
                assertTrue(frame.contains(field) && frame.contains(collapse));
                assertFalse(Rect.intersects(search, profile));
                assertFalse(Rect.intersects(field, collapse));
                assertTrue(search.width() >= Ui.dp(a, 44) && field.width() >= Ui.dp(a, 120));
            }
        });
    }

    @Test public void onlyTopSwipeClosesFullScreenSearch() {
        open();
        app.onActivity(a -> {
            SearchPanelView panel = panel(a);
            assertEquals(a.root().getWidth(), panel.getWidth());
            assertEquals(a.root().getHeight(), panel.getHeight());
            input(a).setText("a");
        });
        await(a -> find(a.root(), "仅显示前 50 条") != null && listReady(a));
        app.onActivity(a -> {
            SearchPanelView panel = panel(a);
            ListView list = list(a);
            assertEquals(50, list.getCount());
            assertTrue(list.getChildCount() < 50);
            Rect box = bounds(panel, list);
            drag(panel, box.centerX(), box.centerY(), 0, -Ui.dp(a, 64));
            assertSame(panel, panel(a));
            Rect edit = bounds(panel, input(a));
            drag(panel, edit.centerX(), edit.centerY(), 0, -Ui.dp(a, 34));
            assertNull(find(a.root(), SearchPanelView.class));
            assertNotNull(find(a.root(), "开始远征"));
        });
    }

    @Test public void latestInputWinsAndClearInvalidatesPendingResults() throws Exception {
        open();
        CountDownLatch blocked = new CountDownLatch(1), release = new CountDownLatch(1);
        App.DATA.execute(() -> {
            blocked.countDown();
            try { release.await(4, TimeUnit.SECONDS); }
            catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); }
        });
        try {
            assertTrue(blocked.await(4, TimeUnit.SECONDS));
            app.onActivity(a -> input(a).setText("a"));
            SystemClock.sleep(90); // 让第一轮已过防抖，等待后台数据队列
            app.onActivity(a -> {
                input(a).setText("ab");
                input(a).setText("apple");
                click(find(a.root(), "清空搜索"));
                assertEquals("", input(a).getText().toString());
            });
        } finally {
            release.countDown();
        }
        CountDownLatch drained = new CountDownLatch(1);
        App.DATA.execute(drained::countDown);
        assertTrue(drained.await(4, TimeUnit.SECONDS));
        app.onActivity(a -> {
            assertNotNull(find(a.root(), "查找单词"));
            assertNull(find(a.root(), ListView.class));
            input(a).setText("zzzzzzzzzzzzzzzz");
        });
        await(a -> find(a.root(), "没有匹配的单词") != null);
        app.onActivity(a -> {
            input(a).setText("c");
            input(a).setText("   ApPlE  ");
        });
        await(a -> find(a.root(), "apple") != null && find(a.root(), "精确") != null);
        app.onActivity(a -> {
            ListView list = list(a);
            click(find(a.root(), "清空搜索"));
            assertEquals(0, list.getCount());
            assertNotNull(find(a.root(), "查找单词"));
            click(find(a.root(), "收起"));
            assertNull(find(a.root(), SearchPanelView.class));
        });
    }

    @Test public void backKeepsQueryAndScrollThenRestoresHomeWithoutWritingProgress() throws Exception {
        String before = progress();
        app.onActivity(a -> click(find(a.root(), "快刷")));
        open();
        app.onActivity(a -> input(a).setText("a"));
        await(SearchPanelTest::listReady);
        app.onActivity(a -> list(a).setSelectionFromTop(12, 0));
        await(a -> listReady(a) && list(a).getFirstVisiblePosition() == 12);
        AtomicInteger offset = new AtomicInteger();
        AtomicReference<SearchPanelView> original = new AtomicReference<>();
        app.onActivity(a -> {
            ListView results = list(a);
            original.set(panel(a));
            offset.set(results.getChildAt(0).getTop());
            SearchKmp.Hit first = (SearchKmp.Hit) results.getItemAtPosition(12);
            click(find(results, first.entry.w));
            assertTrue(panel(a).isDetailOpen());
            assertNotNull(find(a.root(), "返回列表"));
            assertNotNull(find(a.root(), "词书  " + first.books()));
        });
        await(a -> find(a.root(), "返回列表") != null && find(a.root(), "返回列表").isLaidOut());
        app.onActivity(a -> {
            a.getOnBackPressedDispatcher().onBackPressed();
            assertSame(original.get(), panel(a));
            assertFalse(panel(a).isDetailOpen());
            assertEquals("a", input(a).getText().toString());
            assertEquals(12, list(a).getFirstVisiblePosition());
            assertEquals(offset.get(), list(a).getChildAt(0).getTop());
            a.getOnBackPressedDispatcher().onBackPressed();
            assertNull(original.get().getParent());
            assertNotNull(find(a.root(), "开始快刷"));
            assertFalse(a.isFinishing());
        });
        assertEquals(before, progress());
    }

    /** 按原版契约，使用朴素子串匹配与全量排序独立核对 KMP 和截断后的前 50 条。 */
    @Test public void rankingAndTotalsMatchFullScan() {
        WordBank bank = WordBank.get();
        for (String query : new String[]{"a", "  ApPlE  ", "CPU", "ana", "  "}) {
            String q = query.trim().toLowerCase(Locale.US);
            String book = "cs";
            List<WordEntry> expected = new ArrayList<>();
            if (!q.isEmpty()) {
                for (WordEntry e : bank.words) {
                    if (e.w.toLowerCase(Locale.US).contains(q)) expected.add(e);
                }
            }
            Collections.sort(expected, (a, b) -> {
                int byLevel = Integer.compare(level(a, q), level(b, q));
                if (byLevel != 0) return byLevel;
                if (a.f != b.f) return Integer.compare(a.f, b.f);
                if (a.inBook(book) != b.inBook(book)) return a.inBook(book) ? -1 : 1;
                return a.w.compareTo(b.w);
            });
            SearchKmp.Result result = SearchKmp.query(bank, query, book, 50);
            assertEquals(expected.size(), result.total);
            assertEquals(Math.min(50, expected.size()), result.hits.size());
            for (int i = 0; i < result.hits.size(); i++) {
                SearchKmp.Hit hit = result.hits.get(i);
                assertSame(expected.get(i), hit.entry);
                assertEquals(level(hit.entry, q), hit.level);
                assertEquals(hit.entry.w.toLowerCase(Locale.US).indexOf(q), hit.start);
            }
        }
        SearchKmp.Result countOnly = SearchKmp.query(bank, "a", "gaokao", 0);
        assertTrue(countOnly.total > 50 && countOnly.hits.isEmpty());
    }

    private static int level(WordEntry e, String q) {
        String word = e.w.toLowerCase(Locale.US);
        return word.equals(q) ? 0 : word.startsWith(q) ? 1 : 2;
    }

    private String progress() throws Exception {
        JSONObject snapshot = activity.router().backup();
        snapshot.remove("exported_at");
        return snapshot.toString();
    }

    private void open() {
        app.onActivity(a -> click(find(a.root(), "搜索单词")));
        await(a -> find(a.root(), EditText.class) != null && panel(a).isLaidOut());
    }

    private interface Ready { boolean check(MainActivity activity); }

    private void await(Ready condition) {
        long end = SystemClock.uptimeMillis() + 12000;
        AtomicBoolean ready = new AtomicBoolean();
        do {
            app.onActivity(a -> ready.set(condition.check(a)));
            if (ready.get()) return;
            SystemClock.sleep(32);
        } while (SystemClock.uptimeMillis() < end);
        fail("等待查词界面超时");
    }

    private static void drag(View root, int x, int y, int dx, int dy) {
        long start = SystemClock.uptimeMillis();
        for (int i = 0; i <= 4; i++) {
            int action = i == 0 ? MotionEvent.ACTION_DOWN : i == 4 ? MotionEvent.ACTION_UP : MotionEvent.ACTION_MOVE;
            MotionEvent event = MotionEvent.obtain(start, start + i * 16L, action,
                    x + i * dx / 4f, y + i * dy / 4f, 0);
            root.dispatchTouchEvent(event);
            event.recycle();
        }
    }

    private static Rect bounds(ViewGroup root, View v) {
        assertNotNull(v);
        Rect box = new Rect();
        v.getDrawingRect(box);
        root.offsetDescendantRectToMyCoords(v, box);
        return box;
    }

    private static void click(View v) {
        assertNotNull(v);
        while (!v.isClickable() && v.getParent() instanceof View) v = (View) v.getParent();
        assertTrue(v.isEnabled() && v.performClick());
    }

    static boolean listReady(MainActivity a) {
        return list(a) != null && list(a).getChildCount() > 0;
    }

    static ListView list(MainActivity a) { return (ListView) find(a.root(), ListView.class); }
    static EditText input(MainActivity a) { return (EditText) find(a.root(), EditText.class); }
    static SearchPanelView panel(MainActivity a) {
        return (SearchPanelView) find(a.root(), SearchPanelView.class);
    }

    private static View find(View v, Object key) {
        if (v.getVisibility() != View.VISIBLE) return null;
        if (key instanceof Class && ((Class<?>) key).isInstance(v)) return v;
        if (key instanceof String && (key.equals(v.getContentDescription())
                || v instanceof TextView && ((String) key).contentEquals(((TextView) v).getText()))) return v;
        if (v instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) v;
            for (int i = 0; i < group.getChildCount(); i++) {
                View found = find(group.getChildAt(i), key);
                if (found != null) return found;
            }
        }
        return null;
    }
}
