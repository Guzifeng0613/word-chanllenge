package com.guzifeng.worddungeon.ui;

import android.content.Context;
import android.text.Editable;
import android.text.InputType;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.widget.AppCompatEditText;

import com.guzifeng.worddungeon.App;
import com.guzifeng.worddungeon.MainActivity;
import com.guzifeng.worddungeon.core.WordBank;
import com.guzifeng.worddungeon.core.WordEntry;
import com.guzifeng.worddungeon.server.SearchKmp;
import com.guzifeng.worddungeon.server.SearchKmp.Hit;

import java.util.Collections;
import java.util.List;

/** 首页全屏查词。搜索与详情只读取词库，关闭后直接回到原来的首页。 */
public final class SearchPanelView extends FrameLayout {
    private static final int LIMIT = 50;
    private static final String[] MATCH = {"精确", "前缀", "包含"};

    private final MainActivity act;
    private final String book;
    private final SearchSwipe swipe;
    private final LinearLayout content, summary;
    private final ScrollView empty;
    private final AppCompatEditText input;
    private final ImageView clear;
    private final TextView count, cap, title, note;
    private final FrameLayout results;
    private final ListView list;
    private final Results adapter = new Results();
    private final Runnable search = this::query;
    private final Runnable keyboard = this::showKeyboard;
    private final Runnable loading = () -> showState("正在查找…", "");
    private volatile int revision;
    private ScrollView detail;

    public SearchPanelView(MainActivity activity) {
        super(activity);
        act = activity;
        book = act.book;
        swipe = new SearchSwipe(act, false, super::dispatchTouchEvent, act::onBackPressed);
        content = column();
        addView(content, new LayoutParams(-1, -1));
        View handle = new View(act);
        handle.setBackground(Ui.pill(0x4653657D, 0));
        LinearLayout.LayoutParams grip = new LinearLayout.LayoutParams(dp(34), dp(4));
        grip.gravity = Gravity.CENTER_HORIZONTAL;
        content.addView(handle, grip);
        LinearLayout top = row();
        top.setPadding(0, dp(9), 0, 0);
        LinearLayout field = row();
        field.setBackground(Ui.glass(18));
        field.setMinimumHeight(dp(48));
        field.setPadding(dp(13), 0, dp(2), 0);
        field.addView(Ui.icon(act, "search", 20, Ui.CYAN));
        input = new AppCompatEditText(act) {
            @Override public boolean onKeyPreIme(int key, KeyEvent event) {
                if (key != KeyEvent.KEYCODE_BACK) return super.onKeyPreIme(key, event);
                if (event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled()) act.onBackPressed();
                return true;
            }
        };
        input.setHint("搜索英文单词");
        input.setTextSize(16);
        input.setTextColor(Ui.TXT);
        input.setHintTextColor(Ui.MUT);
        input.setSingleLine();
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_FILTER
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_FULLSCREEN
                | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        input.setBackground(null);
        input.setPadding(dp(8), dp(6), 0, dp(6));
        input.setMinHeight(dp(48));
        field.addView(input, new LinearLayout.LayoutParams(0, -2, 1));
        clear = Ui.icon(act, "close", 18, Ui.MUT);
        clear.setContentDescription("清空搜索");
        clear.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        clear.setScaleType(ImageView.ScaleType.CENTER);
        clear.setVisibility(INVISIBLE);
        Ui.navigationButton(clear);
        clear.setOnClickListener(v -> {
            input.setText("");
            input.requestFocus();
            showKeyboard();
        });
        field.addView(clear, dp(44), dp(44));
        top.addView(field, new LinearLayout.LayoutParams(0, -2, 1));
        TextView collapse = Ui.text(act, "收起", 15, Ui.BLUE, true);
        collapse.setGravity(Gravity.CENTER);
        collapse.setPadding(dp(12), 0, dp(2), 0);
        collapse.setMinWidth(dp(48));
        collapse.setMinHeight(dp(48));
        Ui.navigationButton(collapse);
        collapse.setOnClickListener(v -> act.onBackPressed());
        top.addView(collapse);
        content.addView(top);

        summary = row();
        summary.setPadding(dp(4), dp(10), dp(4), dp(8));
        count = Ui.text(act, "", 13, Ui.TXT, true);
        count.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        cap = Ui.text(act, "仅显示前 " + LIMIT + " 条", 12, Ui.MUT, false);
        summary.addView(count, new LinearLayout.LayoutParams(0, -2, 1));
        summary.addView(cap);
        content.addView(summary);

        results = new FrameLayout(act);
        content.addView(results, new LinearLayout.LayoutParams(-1, 0, 1));
        list = new ListView(act);
        list.setVerticalScrollBarEnabled(false);
        list.setDivider(null);
        list.setDividerHeight(0);
        list.setClipToPadding(false);
        list.setPadding(0, 0, 0, dp(12));
        list.setAdapter(adapter);
        list.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override public void onScrollStateChanged(AbsListView list, int status) {
                if (status == SCROLL_STATE_TOUCH_SCROLL) hideKeyboard();
            }
            @Override public void onScroll(AbsListView list, int first, int visible, int total) {}
        });
        results.addView(list);

        LinearLayout state = column();
        state.setGravity(Gravity.CENTER);
        state.setPadding(dp(12), dp(12), dp(12), dp(22));
        ImageView icon = Ui.icon(act, "book", 30, Ui.BLUE);
        icon.setScaleType(ImageView.ScaleType.CENTER);
        icon.setBackground(Ui.glass(22));
        state.addView(icon, dp(64), dp(64));
        title = Ui.text(act, "", 19, Ui.TXT, true);
        title.setPadding(0, dp(15), 0, dp(5));
        title.setGravity(Gravity.CENTER);
        state.addView(title);
        note = Ui.text(act, "", 14, Ui.MUT, false);
        note.setGravity(Gravity.CENTER);
        state.addView(note);
        empty = new ScrollView(act);
        empty.setFillViewport(true);
        empty.addView(state);
        results.addView(empty);
        changed("");
        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence text, int start, int removed, int added) {}
            @Override public void onTextChanged(CharSequence text, int start, int removed, int added) {
                changed(text.toString());
            }
            @Override public void afterTextChanged(Editable text) {}
        });
        input.setOnEditorActionListener((v, action, key) -> {
            if (action != EditorInfo.IME_ACTION_SEARCH && (key == null || key.getKeyCode() != KeyEvent.KEYCODE_ENTER)) {
                return false;
            }
            hideKeyboard();
            return true;
        });
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec);
        int inset = Math.max(dp(width < dp(350) ? 12 : 16), (width - dp(620)) / 2);
        content.setPadding(inset, dp(7), inset, 0);
        if (detail != null) {
            int margin = Math.max(dp(18), (width - dp(440)) / 2);
            detail.setPadding(margin, dp(16), margin, dp(16));
        }
        super.onMeasure(widthSpec, heightSpec);
    }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        boolean top = !isDetailOpen() && event.getY() < content.getTop() + results.getTop();
        return swipe.dispatch(event, top);
    }

    public void open() {
        reveal(content, -8);
        input.requestFocus();
        input.post(keyboard);
    }

    public void close() {
        hideKeyboard();
        input.clearFocus();
    }

    private void showKeyboard() {
        if (!input.isAttachedToWindow() || !input.hasFocus() || isDetailOpen()) return;
        InputMethodManager manager = (InputMethodManager) act.getSystemService(Context.INPUT_METHOD_SERVICE);
        if (manager != null) manager.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT);
    }

    private void hideKeyboard() {
        input.removeCallbacks(keyboard);
        InputMethodManager manager = (InputMethodManager) act.getSystemService(Context.INPUT_METHOD_SERVICE);
        if (manager != null && input.getWindowToken() != null) {
            manager.hideSoftInputFromWindow(input.getWindowToken(), 0);
        }
    }

    @Override protected void onDetachedFromWindow() {
        cancelQuery();
        input.removeCallbacks(keyboard);
        super.onDetachedFromWindow();
    }

    private void cancelQuery() {
        revision++;
        act.main().removeCallbacks(search);
        act.main().removeCallbacks(loading);
    }

    private void changed(String text) {
        // 输入时立即使旧结果失效，包括防抖期间与点按清空的情况。
        cancelQuery();
        clear.setVisibility(text.isEmpty() ? INVISIBLE : VISIBLE);
        list.setVisibility(INVISIBLE);
        summary.setVisibility(GONE);
        if (text.trim().isEmpty()) {
            if (!adapter.isEmpty()) adapter.set(Collections.emptyList(), 0);
            showState("查找单词", "输入完整单词或部分字母");
            return;
        }
        empty.setVisibility(GONE);
        act.main().postDelayed(search, 45);
        act.main().postDelayed(loading, 160);
    }

    private void query() {
        final int token = revision;
        String q = input.getText().toString().trim();
        App.DATA.execute(() -> {
            if (token != revision) return;
            SearchKmp.Result found = null;
            try {
                // 词库在同一串行队列中先于查询初始化，冷启动时也不会读取半份词表。
                if (act.backendReady()) found = SearchKmp.query(WordBank.get(), q, book, LIMIT);
            } catch (RuntimeException error) {
                android.util.Log.w("WordDungeon", "查词失败", error);
            }
            if (token != revision) return;
            SearchKmp.Result result = found;
            act.main().post(() -> {
                if (token != revision) return;
                act.main().removeCallbacks(loading);
                if (result == null) {
                    showState("暂时无法查词", "请稍后重新输入");
                    return;
                }
                count.setText("共 " + result.total + " 条");
                cap.setVisibility(result.total > LIMIT ? VISIBLE : GONE);
                summary.setVisibility(VISIBLE);
                if (result.hits.isEmpty()) {
                    if (!adapter.isEmpty()) adapter.set(Collections.emptyList(), 0);
                    showState("没有匹配的单词", "检查拼写，或试试更短的片段");
                    return;
                }
                empty.setVisibility(GONE);
                adapter.set(result.hits, q.length());
                list.setSelection(0);
                list.setVisibility(VISIBLE);
            });
        });
    }

    private void showState(String heading, String message) {
        title.setText(heading);
        note.setText(message);
        empty.setVisibility(VISIBLE);
    }

    private final class Results extends BaseAdapter {
        private List<Hit> rows = Collections.emptyList();
        private int queryLength;

        void set(List<Hit> hits, int length) {
            rows = hits;
            queryLength = length;
            notifyDataSetChanged();
        }

        @Override public int getCount() { return rows.size(); }
        @Override public Hit getItem(int position) { return rows.get(position); }
        @Override public long getItemId(int position) { return position; }

        @Override public View getView(int position, View old, ViewGroup parent) {
            WordRow row = old instanceof WordRow ? (WordRow) old : new WordRow();
            row.bind(getItem(position), queryLength);
            return row;
        }
    }

    /** 只构造可见的结果卡片，翻页时复用内层文字和点击监听。 */
    private final class WordRow extends LinearLayout {
        private final LinearLayout card;
        private final TextView word, part, match, meaning, books;
        private Hit hit;
        private int token;

        WordRow() {
            super(act);
            setOrientation(VERTICAL);
            setPadding(0, 0, 0, dp(8));
            card = column();
            card.setBackground(Ui.glass(18));
            card.setPadding(dp(15), dp(11), dp(13), dp(12));
            LinearLayout line = row();
            word = Ui.text(act, "", 19, Ui.TXT, true);
            part = Ui.text(act, "", 13, Ui.MUT, false);
            part.setPadding(dp(6), 0, dp(10), 0);
            part.setMaxWidth(dp(76));
            match = Ui.text(act, "", 12, Ui.MUT, false);
            line.addView(word, new LinearLayout.LayoutParams(0, -2, 1));
            line.addView(part);
            line.addView(match);
            line.addView(Ui.spacer(act, 4));
            line.addView(Ui.icon(act, "chevron", 15, Ui.MUT));
            card.addView(line);
            meaning = Ui.text(act, "", 14, Ui.TXT, false);
            meaning.setPadding(0, dp(3), 0, 0);
            meaning.setMaxLines(2);
            meaning.setEllipsize(TextUtils.TruncateAt.END);
            card.addView(meaning);
            books = Ui.text(act, "", 12, Ui.MUT, false);
            books.setPadding(0, dp(5), 0, 0);
            books.setMaxLines(1);
            books.setEllipsize(TextUtils.TruncateAt.END);
            card.addView(books);
            Ui.navigationButton(card);
            card.setOnClickListener(v -> {
                if (token == revision && !isDetailOpen()) showDetail(hit);
            });
            addView(card);
        }

        void bind(Hit item, int length) {
            if (hit == item) return;
            if (hit != null) {
                card.animate().cancel();
                card.setScaleX(1f);
                card.setScaleY(1f);
                card.setAlpha(1f);
            }
            hit = item;
            token = revision;
            WordEntry e = hit.entry;
            SpannableString marked = new SpannableString(e.w);
            marked.setSpan(new ForegroundColorSpan(Ui.CYAN), hit.start, hit.start + length,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            word.setText(marked);
            part.setText(e.p);
            match.setText(MATCH[hit.level]);
            match.setTextColor(hit.level == 0 ? Ui.GREEN : Ui.MUT);
            meaning.setText(e.effM(book));
            books.setText(hit.books());
            books.setVisibility(hit.books().isEmpty() ? GONE : VISIBLE);
        }
    }

    /** 详情叠在原列表之上，不重复查词或重新绑定列表，返回时保留输入与滚动位置。 */
    private void showDetail(Hit item) {
        hideKeyboard();
        content.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        content.setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS);
        input.clearFocus();
        detail = new ScrollView(act);
        detail.setFillViewport(true);
        detail.setVerticalScrollBarEnabled(false);
        detail.setBackgroundColor(0x50172339);
        LinearLayout center = column();
        center.setGravity(Gravity.CENTER);
        center.setOnClickListener(v -> dismissDetailIfOpen());
        center.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        detail.addView(center);
        LinearLayout card = column();
        card.setClickable(true);
        card.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        card.setBackground(Ui.card(24, 0xFFFAFCFF, 0, 0));
        card.setPadding(dp(22), dp(24), dp(22), dp(20));
        center.addView(card);
        WordEntry e = item.entry;
        TextView word = Ui.text(act, e.w, e.w.length() > 14 ? 24 : 30, Ui.TXT, true);
        if (android.os.Build.VERSION.SDK_INT >= 28) word.setAccessibilityHeading(true);
        card.addView(word);
        if (!e.p.isEmpty()) {
            card.addView(Ui.spacer(act, 7));
            card.addView(Ui.posBadge(act, e.p), new LinearLayout.LayoutParams(-2, -2));
        }
        TextView definition = Ui.text(act, e.effM(book), 17, Ui.TXT, false);
        definition.setLineSpacing(dp(4), 1f);
        card.addView(Ui.spacer(act, 14));
        card.addView(definition);
        if (!item.books().isEmpty()) {
            card.addView(Ui.spacer(act, 18));
            View divider = new View(act);
            divider.setBackgroundColor(Ui.LINE);
            card.addView(divider, -1, dp(1));
            card.addView(Ui.spacer(act, 12));
            card.addView(Ui.text(act, "词书  " + item.books(), 13, Ui.MUT, false));
        }
        card.addView(Ui.spacer(act, 22));
        TextView back = Ui.button(act, "返回列表", Ui.CARD2, Ui.BLUE, false);
        back.setOnClickListener(v -> dismissDetailIfOpen());
        card.addView(back);
        addView(detail, new LayoutParams(-1, -1));
        reveal(card, 6);
    }

    public boolean isDetailOpen() { return detail != null; }

    public boolean dismissDetailIfOpen() {
        if (detail == null) return false;
        removeView(detail);
        detail = null;
        content.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_AUTO);
        content.setDescendantFocusability(FOCUS_BEFORE_DESCENDANTS);
        return true;
    }

    private void reveal(View target, int offset) {
        if (!Ui.motion(act)) return;
        target.setAlpha(.82f);
        target.setTranslationY(dp(offset));
        target.animate().alpha(1f).translationY(0).setDuration(135).setInterpolator(Ui.EASE).start();
    }

    private int dp(int size) { return Ui.dp(act, size); }

    private LinearLayout column() {
        LinearLayout view = new LinearLayout(act);
        view.setOrientation(LinearLayout.VERTICAL);
        return view;
    }

    private LinearLayout row() {
        LinearLayout view = new LinearLayout(act);
        view.setGravity(Gravity.CENTER_VERTICAL);
        view.setBaselineAligned(false);
        return view;
    }
}
