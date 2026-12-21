package com.guzifeng.worddungeon.ui;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.guzifeng.worddungeon.core.WordBank;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 主页下拉搜索覆盖层面板（前端纵切）。
 *
 * 结构：全屏覆盖层（铺满整屏，不再露出底部主页）+ 顶部输入栏（输入框 / 清空按钮 / 「共 N 条」计数 / 收起按钮）
 * + 面板内可滚动结果列表（占满剩余屏高）；行点按进入只读词条详情浮层（不改动任何游戏状态）。
 * 返回层级：详情浮层打开时系统返回/返回手势先关浮层回到结果列表（保留查询词与滚动位置），再返回才收起面板。
 *
 * 数据源经构造注入的 {@link SearchFn} 调用；集成时由 MainActivity 把换接后的
 * BackendRouter.search 以同一函数式接口传入即可，面板内部无需改动。
 */
public class SearchPanelView extends FrameLayout {

    /** 数据源函数式接口：query(trim 输入, 词书 id 或 "all", 上限) → 契约 JSON。 */
    public interface SearchFn {
        JSONObject query(String query, String book, int limit);
    }

    private static final int LIMIT = 50;
    private static final long DEBOUNCE_MS = 250;

    private final SearchFn fn;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService exec = Executors.newSingleThreadExecutor();

    private String book = "all";
    private Runnable onClosed;

    private EditText input;
    private TextView countLab;
    private LinearLayout content;
    private LinearLayout topBar;
    private LinearLayout listBody;
    private FrameLayout detailLayer;
    private TextView detailCardBody;

    private long seq = 0;
    private boolean opened = false;
    private boolean closing = false;

    /** 顶栏上滑收手势：起点 / 区域 / 已触发守卫（判定上提到根布局拦截）。 */
    private float swipeX, swipeY;
    private boolean swipeRegion = false;
    private boolean swipeHandled = false;

    private final Runnable debounceTask = this::runQuery;

    public SearchPanelView(Context c, SearchFn fn) {
        super(c);
        this.fn = fn;
        build();
    }

    // ── 布局 ──────────────────────────────────────────────────────────────

    private void build() {
        setBackgroundColor(0x990D1828);
        // 点按遮罩空白处收起（content 自身消费点击，不冒泡到这里）
        setOnClickListener(v -> close());

        // 全屏覆盖：content 铺满整屏（不再限高 62%），结果列表占满剩余屏高
        content = new LinearLayout(getContext());
        content.setOrientation(LinearLayout.VERTICAL);
        content.setGravity(Gravity.CENTER_HORIZONTAL);
        content.setPadding(dp(14), dp(14), dp(14), dp(14));
        content.setBackground(Ui.card(0, Ui.BG1, 0, Ui.LINE));
        content.setClickable(true);   // 阻断内容区点击穿透到遮罩
        FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT);
        content.setLayoutParams(cp);

        content.addView(buildTopBar());

        ScrollView listScroll = new ScrollView(getContext());
        listScroll.setFillViewport(true);
        listBody = new LinearLayout(getContext());
        listBody.setOrientation(LinearLayout.VERTICAL);
        listScroll.addView(listBody);
        content.addView(listScroll, new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, 0, 1f));

        addView(content);
        addView(buildDetailLayer());
    }

    private LinearLayout buildTopBar() {
        LinearLayout bar = new LinearLayout(getContext());
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        topBar = bar;

        input = new EditText(getContext());
        input.setSingleLine(true);
        input.setHint("搜索单词…");
        input.setTextColor(Ui.TXT);
        input.setHintTextColor(Ui.MUT);
        input.setBackground(Ui.card(10, Ui.BG0, 1, Ui.LINE));
        input.setPadding(dp(10), dp(8), dp(10), dp(8));
        input.setTextSize(15);
        input.setFocusable(true);
        input.setFocusableInTouchMode(true);
        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(android.text.Editable e) {
                // 250ms 防抖：连续输入只在停顿后发一次查询
                main.removeCallbacks(debounceTask);
                main.postDelayed(debounceTask, DEBOUNCE_MS);
            }
        });
        bar.addView(input, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));

        TextView clear = Ui.text(getContext(), "✕", 14, Ui.MUT, true);
        clear.setPadding(dp(10), dp(8), dp(10), dp(8));
        clear.setOnClickListener(v -> input.setText(""));
        bar.addView(clear);

        countLab = Ui.text(getContext(), "共 0 条", 11, Ui.MUT, false);
        countLab.setPadding(dp(6), 0, dp(4), 0);
        bar.addView(countLab);

        // 全屏后遮罩空白不再可点，顶栏提供显式「收起」入口（与返回/上滑同路径 close()）
        TextView collapse = Ui.text(getContext(), "收起", 13, Ui.CYAN, true);
        collapse.setPadding(dp(8), dp(8), dp(4), dp(8));
        collapse.setOnClickListener(v -> close());
        bar.addView(collapse);
        return bar;
    }

    /** 起点是否落在顶栏条带内（root 局部坐标；结果列表区域不触发上滑关闭）。 */
    private boolean inTopBand(float y) {
        if (topBar == null || content == null) return false;
        int top = content.getTop() + content.getPaddingTop() + topBar.getTop();
        int bottom = content.getTop() + content.getPaddingTop() + topBar.getBottom();
        return y >= top - dp(4) && y <= bottom + dp(4);
    }

    /** 合格上滑：起点在顶栏条带、位移超 touchSlop、主方向向上；同一手势只触发一次。
     *  详情浮层打开时上滑不收起面板（返回层级：先关浮层）。 */
    private boolean qualifiesUp(float x, float y) {
        if (!swipeRegion || swipeHandled || isDetailOpen()) return false;
        int slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
        float dx = x - swipeX;
        float dy = y - swipeY;
        return dy < -slop && Math.abs(dy) > Math.abs(dx);
    }

    /**
     * 可点 child（EditText / ✕ / 计数）路径：DOWN 仍先派给子 View；MOVE 判定为合格上滑时
     * 拦截偷走手势，child 收 CANCEL；仅顶栏起点触发，结果列表向上滚动不受影响。
     */
    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                swipeX = ev.getX();
                swipeY = ev.getY();
                swipeHandled = false;
                swipeRegion = inTopBand(ev.getY());
                return false;
            case MotionEvent.ACTION_MOVE:
                if (qualifiesUp(ev.getX(), ev.getY())) {
                    swipeHandled = true;
                    close();
                    return true;
                }
                return false;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                swipeHandled = false;
                swipeRegion = false;
                return false;
        }
        return false;
    }

    /** 非点击区路径：DOWN 保留触摸目标；MOVE 在此完成上滑判定；UP/CANCEL 复位并保留遮罩点击。 */
    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                swipeX = ev.getX();
                swipeY = ev.getY();
                swipeHandled = false;
                swipeRegion = inTopBand(ev.getY());
                return super.onTouchEvent(ev);
            case MotionEvent.ACTION_MOVE:
                if (qualifiesUp(ev.getX(), ev.getY())) {
                    swipeHandled = true;
                    close();
                }
                return super.onTouchEvent(ev);
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                swipeHandled = false;
                swipeRegion = false;
                return super.onTouchEvent(ev);
        }
        return super.onTouchEvent(ev);
    }

    private FrameLayout buildDetailLayer() {
        detailLayer = new FrameLayout(getContext());
        detailLayer.setVisibility(GONE);
        detailLayer.setBackgroundColor(0xCC0D1828);
        detailLayer.setClickable(true);

        LinearLayout card = new LinearLayout(getContext());
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(16), dp(16), dp(16));
        card.setBackground(Ui.card(16, Ui.CARD, 1, Ui.GOLD));
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        card.setLayoutParams(clp);

        detailCardBody = Ui.text(getContext(), "", 14, Ui.TXT, false);
        detailCardBody.setLineSpacing(dp(4), 1f);
        card.addView(detailCardBody);

        TextView back = Ui.text(getContext(), "‹ 返回列表", 13, Ui.CYAN, true);
        back.setPadding(0, dp(12), 0, 0);
        back.setOnClickListener(v -> hideDetail());
        card.addView(back);

        detailLayer.addView(card);
        return detailLayer;
    }

    // ── 查询与渲染 ────────────────────────────────────────────────────────

    private void runQuery() {
        if (closing) return;
        final String q = input.getText().toString().trim();
        final String b = book;
        final long mySeq = ++seq;   // 单调 seq：过期结果到达后直接丢弃
        exec.submit(() -> {
            JSONObject res = null;
            try {
                res = fn.query(q, b, LIMIT);
            } catch (Throwable t) {
                res = null;
            }
            final JSONObject result = res;
            main.post(() -> {
                if (mySeq != seq || closing) return;   // 仅最新一轮在 UI 线程渲染
                render(result);
            });
        });
    }

    private void render(JSONObject res) {
        listBody.removeAllViews();
        JSONArray results = null;
        int total = 0;
        if (res != null) {
            total = res.optInt("total", 0);
            results = res.optJSONArray("results");
        }
        countLab.setText("共 " + total + " 条");

        if (results == null || results.length() == 0) {
            TextView empty = Ui.text(getContext(),
                    res == null ? "搜索暂时不可用" : "没有匹配的单词", 14, Ui.MUT, false);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(0, dp(28), 0, dp(28));
            listBody.addView(empty);
            return;
        }
        for (int i = 0; i < results.length(); i++) {
            JSONObject row = results.optJSONObject(i);
            if (row != null) listBody.addView(buildRow(row));
        }
    }

    private View buildRow(JSONObject r) {
        LinearLayout row = new LinearLayout(getContext());
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(dp(12), dp(10), dp(12), dp(10));
        row.setBackground(Ui.card(12, Ui.CARD, 1, Ui.LINE));

        LinearLayout top = new LinearLayout(getContext());
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView w = Ui.text(getContext(), r.optString("w", ""), 16, Ui.TXT, true);
        top.addView(w);
        TextView p = Ui.posBadge(getContext(), r.optString("p", ""));
        p.setPadding(dp(7), dp(2), dp(7), dp(2));
        top.addView(p);
        TextView matchTag = Ui.text(getContext(), matchLabel(r.optString("match", "")),
                10, matchColor(r.optString("match", "")), true);
        top.addView(matchTag);
        row.addView(top);

        TextView m = Ui.text(getContext(), r.optString("m", ""), 12.5f, Ui.MUT, false);
        m.setPadding(0, dp(4), 0, 0);
        row.addView(m);

        JSONArray bs = r.optJSONArray("books");
        if (bs != null && bs.length() > 0) {
            LinearLayout chips = new LinearLayout(getContext());
            chips.setOrientation(LinearLayout.HORIZONTAL);
            chips.setPadding(0, dp(6), 0, 0);
            for (int i = 0; i < bs.length(); i++) {
                String bid = bs.optString(i, "");
                TextView chip = Ui.text(getContext(), bookName(bid), 10, Ui.TEAL, false);
                chip.setPadding(dp(7), dp(2), dp(7), dp(2));
                chip.setBackground(Ui.pill(Ui.BG_PILL, Ui.TEAL));
                chips.addView(chip);
                if (i < bs.length() - 1) chips.addView(Ui.spacer(getContext(), 6));
            }
            row.addView(chips);
        }

        row.setOnClickListener(v -> showDetail(r));
        Ui.pressable(row);
        // 行间距
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        rlp.bottomMargin = dp(8);
        row.setLayoutParams(rlp);
        return row;
    }

    /** 只读词条详情浮层：展示 w / p / m / books，不改任何游戏状态。 */
    private void showDetail(JSONObject r) {
        StringBuilder sb = new StringBuilder();
        sb.append(r.optString("w", "")).append("\n");
        String p = r.optString("p", "");
        if (!p.isEmpty()) sb.append("词性：").append(p).append("\n");
        sb.append("释义：").append(r.optString("m", "")).append("\n");
        JSONArray bs = r.optJSONArray("books");
        if (bs != null && bs.length() > 0) {
            StringBuilder names = new StringBuilder();
            for (int i = 0; i < bs.length(); i++) {
                if (i > 0) names.append("、");
                names.append(bookName(bs.optString(i, "")));
            }
            sb.append("词书：").append(names);
        }
        detailCardBody.setText(sb.toString().trim());
        detailLayer.setVisibility(VISIBLE);
    }

    private void hideDetail() {
        detailLayer.setVisibility(GONE);
    }

    /** 详情浮层是否打开（供返回层级链查询）。 */
    public boolean isDetailOpen() {
        return detailLayer != null && detailLayer.getVisibility() == VISIBLE;
    }

    /** 返回层级：详情浮层打开时先关浮层回到结果列表（保留查询词与滚动位置），返回 true 表示已消费本次返回。 */
    public boolean dismissDetailIfOpen() {
        if (!isDetailOpen()) return false;
        hideDetail();
        return true;
    }

    // ── 展开 / 收起 ────────────────────────────────────────────────────────

    /** 面板挂到根布局后调用：展开动画、自动获焦弹键盘、触发首轮查询。 */
    public void open() {
        opened = true;
        content.setAlpha(0f);
        content.setTranslationY(-dp(24));
        content.animate().alpha(1f).translationY(0f).setDuration(220).start();
        input.requestFocus();
        showKeyboard();
        runQuery();
    }

    /** 收起：动画结束后由父布局移除视图并回调 onClosed。 */
    public void close() {
        if (closing) return;
        closing = true;
        seq++;   // 丢弃在途查询结果
        hideKeyboard();
        hideDetail();
        animate().alpha(0f).setDuration(160).withEndAction(() -> {
            ViewGroup parent = (ViewGroup) getParent();
            if (parent != null) parent.removeView(this);
            exec.shutdownNow();
            if (onClosed != null) onClosed.run();
        }).start();
    }

    public boolean isOpen() { return opened && !closing; }

    public void setBook(String book) { this.book = book == null ? "all" : book; }

    public void setOnClosed(Runnable r) { this.onClosed = r; }

    // ── 小工具 ────────────────────────────────────────────────────────────

    private void showKeyboard() {
        try {
            InputMethodManager imm = (InputMethodManager)
                    getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT);
        } catch (Throwable ignore) {}
    }

    private void hideKeyboard() {
        try {
            InputMethodManager imm = (InputMethodManager)
                    getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.hideSoftInputFromWindow(input.getWindowToken(), 0);
        } catch (Throwable ignore) {}
    }

    private String matchLabel(String match) {
        if ("exact".equals(match)) return "精确";
        if ("prefix".equals(match)) return "前缀";
        if ("substring".equals(match)) return "包含";
        return "";
    }

    private int matchColor(String match) {
        if ("exact".equals(match)) return Ui.GOLD;
        if ("prefix".equals(match)) return Ui.CYAN;
        return Ui.MUT;
    }

    private String bookName(String id) {
        if (id == null || id.isEmpty()) return "";
        try {
            JSONArray books = WordBank.get().meta.optJSONArray("books");
            if (books != null) {
                for (int i = 0; i < books.length(); i++) {
                    JSONObject b = books.optJSONObject(i);
                    if (b != null && id.equals(b.optString("id"))) return b.optString("name", id);
                }
            }
        } catch (Throwable ignore) {}
        return id;
    }

    private int dp(float v) { return Ui.dp(getContext(), v); }
}
