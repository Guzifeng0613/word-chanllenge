package com.guzifeng.worddungeon;

import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.guzifeng.worddungeon.ui.SearchPanelView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.function.Supplier;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/**
 * 搜索面板「全屏覆盖 + 详情返回层级」JVM UI 回归（Robolectric，替代不可用的模拟器/真机）。
 *
 * 覆盖两条意见：
 *  意见① 面板全屏覆盖：content 高度 == 屏幕高（measure/layout 后）；
 *  意见② 返回层级：详情浮层打开时，第一次返回先关浮层回结果列表（保留查询词与滚动位置），
 *         第二次返回才收起面板；无详情时一次返回即收起面板。
 *
 * 被测生产代码：MainActivity.handleBackNavigation（先 dismissDetailIfOpen() 再 closeSearch()）、
 * SearchPanelView.isDetailOpen() / dismissDetailIfOpen()；本测试只做 UI 行为断言，不改游戏/搜索语义。
 */
@RunWith(org.robolectric.RobolectricTestRunner.class)
@Config(sdk = 34)
public class SearchPanelBackTest {

    private static Object getField(Object target, String name) throws Exception {
        Field f = target.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(target);
    }

    private static void invokeOpenSearch(MainActivity activity) throws Exception {
        Method m = MainActivity.class.getDeclaredMethod("openSearch");
        m.setAccessible(true);
        m.invoke(activity);
    }

    private static SearchPanelView getPanel(MainActivity activity) throws Exception {
        return (SearchPanelView) getField(activity, "searchPanel");
    }

    /** 轮询等待后台查询渲染到列表（executor 后台线程 + main.post 回 UI 线程）。 */
    private static void waitFor(Supplier<Boolean> condition, long timeoutMs) throws InterruptedException {
        long end = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < end) {
            ShadowLooper.idleMainLooper(300);
            if (condition.get()) return;
            Thread.sleep(30);
        }
        ShadowLooper.idleMainLooper(300);
    }

    @Test
    public void detailOpen_backFirstDismissDetail_thenSecondClosePanel() throws Exception {
        ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class);
        MainActivity activity = controller.setup().get();

        invokeOpenSearch(activity);
        ShadowLooper.idleMainLooper();

        FrameLayout root = activity.root();
        SearchPanelView panel = getPanel(activity);
        assertNotNull("openSearch 后面板字段应非空", panel);
        assertSame("面板应挂在根 FrameLayout 上", root, panel.getParent());

        // ── 意见①：全屏覆盖（measure/layout 后 content 高度 == 屏幕高） ──
        int screenW = activity.getResources().getDisplayMetrics().widthPixels;
        int screenH = activity.getResources().getDisplayMetrics().heightPixels;
        root.measure(View.MeasureSpec.makeMeasureSpec(screenW, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(screenH, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, screenW, screenH);

        LinearLayout content = (LinearLayout) getField(panel, "content");
        ScrollView listScroll = (ScrollView) content.getChildAt(1);
        LinearLayout listBody = (LinearLayout) getField(panel, "listBody");
        EditText input = (EditText) getField(panel, "input");
        FrameLayout detailLayer = (FrameLayout) getField(panel, "detailLayer");
        TextView countLab = (TextView) getField(panel, "countLab");

        System.out.println("[fullscreen] screenW=" + screenW + " screenH=" + screenH
                + " panelH=" + panel.getHeight() + " contentH=" + content.getHeight());
        assertEquals("面板高度应铺满屏幕", screenH, panel.getHeight());
        assertEquals("content 高度应铺满屏幕（意见①）", screenH, content.getHeight());

        // 输入查询词，等待防抖 + 后台查询 + 渲染出可点按的结果行（初始空态占位行不可点）
        input.setText("apple");
        waitFor(() -> listBody.getChildCount() > 0 && listBody.getChildAt(0).isClickable(), 3000);
        assertTrue("查询 apple 应渲染出至少一条结果行",
                listBody.getChildCount() > 0 && listBody.getChildAt(0).isClickable());
        System.out.println("[search] rows=" + listBody.getChildCount()
                + " input=\"" + input.getText() + "\" scrollY=" + listScroll.getScrollY());

        System.out.println("[debug] countLab=" + countLab.getText()
                + " child0=" + listBody.getChildAt(0).getClass().getName()
                + " clickable=" + listBody.getChildAt(0).isClickable()
                + " bankWords=" + com.guzifeng.worddungeon.core.WordBank.get().words.size());

        // 点第一行 → 详情浮层 VISIBLE
        View firstRow = listBody.getChildAt(0);
        assertNotNull(firstRow);
        firstRow.performClick();
        ShadowLooper.idleMainLooper();
        assertEquals("点按结果行后详情浮层应 VISIBLE", View.VISIBLE, detailLayer.getVisibility());
        assertTrue("isDetailOpen() 应返回 true", panel.isDetailOpen());

        String textBefore = input.getText().toString();
        int scrollBefore = listScroll.getScrollY();

        // ── 意见② 第一层：返回 → 关详情浮层，面板仍打开，查询词/滚动位置不变 ──
        activity.getOnBackPressedDispatcher().onBackPressed();
        ShadowLooper.idleMainLooper();
        assertEquals("第一次返回后详情浮层应 GONE", View.GONE, detailLayer.getVisibility());
        assertFalse("isDetailOpen() 应返回 false", panel.isDetailOpen());
        assertSame("面板应仍挂在根布局上", root, panel.getParent());
        assertEquals("返回列表后查询词应保留", textBefore, input.getText().toString());
        assertEquals("返回列表后滚动位置应保留", scrollBefore, listScroll.getScrollY());
        System.out.println("[back-layer1] detail=GONE panel=attached input=\""
                + input.getText() + "\" scrollY=" + listScroll.getScrollY());

        // ── 意见② 第二层：再返回 → 收起面板（动画结束后从 root 移除 / searchPanel 置空） ──
        activity.getOnBackPressedDispatcher().onBackPressed();
        waitFor(() -> panel.getParent() == null, 1500);
        assertTrue("第二次返回后面板应从根布局移除", panel.getParent() == null);
        assertTrue("收起后 searchPanel 字段应已置空", getPanel(activity) == null);
        System.out.println("[back-layer2] panel detached from root, searchPanel=null");

        controller.destroy();
    }

    @Test
    public void noDetail_singleBackClosesPanel() throws Exception {
        ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class);
        MainActivity activity = controller.setup().get();

        invokeOpenSearch(activity);
        ShadowLooper.idleMainLooper();

        FrameLayout root = activity.root();
        SearchPanelView panel = getPanel(activity);
        assertNotNull(panel);
        assertSame(root, panel.getParent());
        assertFalse("初始无详情浮层", panel.isDetailOpen());

        // 无详情：一次返回即收起面板
        activity.getOnBackPressedDispatcher().onBackPressed();
        waitFor(() -> panel.getParent() == null, 1500);
        assertTrue("无详情时一次返回后面板应移除", panel.getParent() == null);
        assertTrue("searchPanel 字段应已置空", getPanel(activity) == null);
        System.out.println("[back-no-detail] single back detached panel");

        controller.destroy();
    }
}
