package com.guzifeng.worddungeon.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.drawable.GradientDrawable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.ScrollView;
import android.widget.TextView;

import com.guzifeng.worddungeon.App;
import com.guzifeng.worddungeon.MainActivity;
import com.guzifeng.worddungeon.core.GameConfig;
import com.guzifeng.worddungeon.server.BackendRouter;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Calendar;

/** 首页。今日进度与开始按钮常驻，角色和词书详情按需展示。 */
public class HomeView extends LinearLayout {

    private static final String[] MODES = {"campaign", "endless", "quick"};
    private static final String[] MODE_LABELS = {"远征", "无尽", "快刷"};
    private static final String[] QUICK_LABELS = {"普通", "困难", "地狱"};
    private static final String[] QUICK_NOTES = {"高频优先", "错词加权", "拼写为主"};
    private static final int[] RING_COLORS = {0xff1377eb, 0xff00a284, 0xffee851f};
    private static final int[] TITLE_COLORS = {Ui.TXT, Ui.CYAN, Ui.GOLD, Ui.PURPLE};
    private static final int[] STREAK_COLORS = {Ui.MUT, Ui.ORANGE, Ui.RED, Ui.PURPLE};
    private static final int REVIEW_HEAVY_THRESHOLD = 60;

    private final MainActivity act;
    private final ScrollView scroll;
    private final SearchSwipe pull;
    private TextView profileLabel;
    private View profileGap;
    private final LinearLayout body, overview, actions;
    private final TextView[] quickTabs = new TextView[QUICK_LABELS.length];
    private final TextView[] goalValues = new TextView[RING_COLORS.length];
    private final float[] ratios = new float[RING_COLORS.length];
    private final int[] currents = new int[RING_COLORS.length], targets = new int[RING_COLORS.length];

    private LinearLayout header, scene, goals, modeCard, config, quickOptions, launch, dock, shortcuts;
    private TextView appTitle, goalTitle, review, configName, configDifficulty, launchText, error;
    private ImageView profileArrow;
    private View reviewRow;
    private GoalDial dial;
    private ModeTabs tabs;
    private int modeIndex, previousWidth, previousHeight;
    private volatile int requestNumber;
    private boolean ready;
    private int dueCount, bookTotal;
    private JSONObject stats;
    private int statsVersion;
    private ProgressPanel profile;

    public HomeView(Context c) {
        super(c);
        act = (MainActivity) c;
        setOrientation(VERTICAL);
        pull = new SearchSwipe(c, true, super::dispatchTouchEvent, act::openSearch);
        scroll = new ScrollView(c);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        addView(scroll, new LayoutParams(-1, -1));

        body = column();
        body.setGravity(Gravity.CENTER_VERTICAL);
        scroll.addView(body, new FrameLayout.LayoutParams(-1, -2));
        overview = column();
        actions = column();
        body.addView(overview);
        body.addView(actions);

        buildProfile();
        buildLauncher();
        buildDock();
        ready = act.backendReady();
        updateMode();
    }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        boolean eligible = false;
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN && !scroll.canScrollVertically(-1)) {
            float x = event.getX() - body.getLeft();
            float y = event.getY() - body.getTop() + scroll.getScrollY();
            // 顶栏上的按钮和标题均可下拉。下方只在留白处响应，保留模式、开始等操作。
            boolean top = x >= overview.getLeft() && x < overview.getRight()
                    && y < overview.getTop() + header.getBottom() + dp(12);
            eligible = top || !overAction(body, x, y);
        }
        return pull.dispatch(event, eligible);
    }

    private static boolean overAction(View v, float x, float y) {
        if (v.isClickable()) return true;
        if (!(v instanceof ViewGroup)) return false;
        ViewGroup group = (ViewGroup) v;
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child.getVisibility() == VISIBLE && x >= child.getLeft() && x < child.getRight()
                    && y >= child.getTop() && y < child.getBottom()
                    && overAction(child, x - child.getLeft(), y - child.getTop())) return true;
        }
        return false;
    }

    /** 适配窄屏、横屏和分屏。紧凑高度优先压缩插画，字体放大时整页仍可滚动。 */
    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int w = MeasureSpec.getSize(widthSpec), h = MeasureSpec.getSize(heightSpec);
        if (w != previousWidth || h != previousHeight) {
            previousWidth = w;
            previousHeight = h;
            // 横屏三键导航还会占约 48dp，640dp 宽的手机实际可能只剩 592dp。
            boolean split = w >= dp(532) && w > h;
            int inset = w < dp(360) ? dp(12) : dp(16);
            int gutter = Math.max(inset, (w - dp(split ? 1032 : 548)) / 2);
            int panel = split ? (w - 2 * gutter - dp(20)) / 2 : w - 2 * gutter;
            int extra = Math.max(0, Math.min(dp(245), h - dp(split ? 358 : 647)));
            // 扣除系统栏后 568dp 高的设备仍能看到底栏，按钮最小 44dp。
            float compact = split ? clamp((dp(362) - h) / (float) dp(48))
                    : clamp((dp(642) - h) / (float) dp(74));
            int gap = dp(10 - compact * 2) + extra / 24;
            int side = panel < dp(305) ? dp(12) : dp(17);
            int top = dp(7 - compact * 3) + extra / 19;
            boolean shallow = split && h < dp(310);
            int art = shallow ? dp(114) : Math.min(dp(149 - compact * 18) + extra * 2 / 5, panel * 2 / 3);
            body.setOrientation(split ? HORIZONTAL : VERTICAL);
            body.setPadding(gutter, top, gutter, dp(16 - compact * 6));
            overview.setLayoutParams(new LayoutParams(split ? 0 : -1, -2, split ? 1 : 0));
            LayoutParams right = new LayoutParams(split ? 0 : -1, -2, 1);
            right.leftMargin = split ? dp(20) : 0;
            right.topMargin = split ? 0 : gap;
            actions.setLayoutParams(right);
            header.setPadding(dp(3), 0, dp(3), gap / 2);
            float scale = getResources().getConfiguration().fontScale;
            boolean compactProfile = panel < dp(104 + 178 * scale);
            profileLabel.setVisibility(compactProfile ? GONE : VISIBLE);
            profileGap.setVisibility(compactProfile ? GONE : VISIBLE);
            float reserved = compactProfile ? dp(116) : dp(116 + 57 * scale);
            float fit = (panel - reserved) / (5.1f * getResources().getDisplayMetrics().density * scale);
            appTitle.setTextSize(Math.max(17, Math.min(26, fit)));
            scene.setMinimumHeight(art);
            int skyInset = dp(8 - compact * 5);
            scene.setPadding(0, skyInset, 0, skyInset);
            int diameter = Math.min(panel * 3 / 8, shallow ? dp(80) : dp(104 - 14 * compact) + extra / 5);
            dial.setLayoutParams(new LayoutParams(diameter, diameter));
            goals.setPadding(dp(4), gap + dp(3), dp(4), gap + dp(2));
            shortcuts.setMinimumHeight(dp(48 - compact * 4));
            modeCard.setPadding(side - dp(2), gap, side - dp(2), gap);
            int rowHeight = dp(58 - compact * 8) + extra / 14;
            config.setMinimumHeight(rowHeight);
            quickOptions.setMinimumHeight(rowHeight);
            launch.setMinimumHeight(dp(58 - compact * 6) + extra / 32);
            int dockInset = dp(6 - compact * 2) + extra / 34;
            dock.setPadding(dp(5), dockInset, dp(5), dockInset);
            boolean stacked = (panel - dp(10)) / 3 < dp(31 + 43 * getResources().getConfiguration().fontScale);
            for (int i = 0; i < dock.getChildCount(); i++) {
                LinearLayout item = (LinearLayout) dock.getChildAt(i);
                item.setOrientation(stacked ? VERTICAL : HORIZONTAL);
            }
            ((LayoutParams) dock.getLayoutParams()).topMargin = gap + dp(3 - compact * 3);
        }
        super.onMeasure(widthSpec, heightSpec);
    }

    private void buildProfile() {
        header = row();
        appTitle = text("单词地下城", 26, Ui.TXT, true);
        appTitle.setGravity(Gravity.CENTER_VERTICAL);
        appTitle.setSingleLine();
        appTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
        header.addView(appTitle, share());
        ImageView search = Ui.icon(act, "search", 21, Ui.CYAN);
        search.setScaleType(ImageView.ScaleType.CENTER);
        search.setBackground(Ui.glass(22));
        search.setContentDescription("搜索单词");
        search.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        Ui.navigationButton(search);
        search.setOnClickListener(v -> act.openSearch());
        header.addView(search, dp(44), dp(44));
        header.addView(spacer(8));
        LinearLayout more = row();
        more.setMinimumHeight(dp(44));
        more.setBackground(Ui.glass(22));
        more.setPadding(dp(11), 0, dp(10), 0);
        more.addView(Ui.icon(act, "user", 17, Ui.CYAN));
        profileGap = spacer(5);
        more.addView(profileGap);
        profileLabel = text("我的进度", 13, Ui.TXT, true);
        more.addView(profileLabel);
        more.setContentDescription("我的进度");
        more.addView(spacer(3));
        profileArrow = Ui.icon(act, "chevron", 14, Ui.MUT);
        profileArrow.setRotation(90);
        more.addView(profileArrow);
        Ui.pressable(more);
        more.setOnClickListener(v -> {
            if (stats == null) {
                TopToast.info(act, "正在读取学习进度");
                return;
            }
            if (profile == null) profile = new ProgressPanel();
            profile.open();
        });
        header.addView(more);
        overview.addView(header);

        error = text("", 13, Ui.RED, false);
        error.setPadding(dp(12), dp(10), dp(12), dp(10));
        error.setBackground(Ui.glass(13));
        error.setVisibility(GONE);
        overview.addView(error);

        LinearLayout card = column();
        card.setBackground(Ui.glass(24));
        card.setClipToOutline(true);
        overview.addView(card);
        scene = row();
        scene.setBackground(new CastleScene());
        LinearLayout today = column();
        today.setGravity(Gravity.CENTER);
        goalTitle = text("今日进度", 17, Ui.TXT, true);
        goalTitle.setGravity(Gravity.CENTER);
        today.addView(goalTitle);
        today.addView(spacer(5));
        dial = new GoalDial(act, null, RING_COLORS);
        today.addView(dial);
        Ui.navigationButton(today);
        today.setOnClickListener(v -> open(MainActivity.Screen.STATS));
        scene.setWeightSum(1f);
        scene.addView(today, new LayoutParams(0, -2, .46f));
        card.addView(scene);

        goals = row();
        String[] labels = {"答题", "新学", "对局"};
        for (int i = 0; i < labels.length; i++) {
            LinearLayout metric = column();
            LinearLayout label = row();
            label.setGravity(Gravity.CENTER);
            View dot = new View(act);
            dot.setBackground(Ui.pill(RING_COLORS[i], 0));
            label.addView(dot, dp(7), dp(7));
            label.addView(spacer(6));
            label.addView(text(labels[i], 13, Ui.MUT, false));
            metric.addView(label);
            metric.addView(spacer(3));
            goalValues[i] = text("—", 19, Ui.TXT, true);
            goalValues[i].setGravity(Gravity.CENTER);
            metric.addView(goalValues[i]);
            goals.addView(metric, share());
        }
        Ui.navigationButton(goals);
        goals.setOnClickListener(v -> open(MainActivity.Screen.STATS));
        card.addView(goals);
        divider(card);

        shortcuts = row();
        LinearLayout reviewAction = row();
        reviewAction.setGravity(Gravity.CENTER);
        reviewAction.setMinimumHeight(dp(44));
        reviewAction.addView(Ui.icon(act, "clock", 17, Ui.CYAN));
        reviewAction.addView(spacer(6));
        review = text("今日复习", 13, Ui.CYAN, false);
        reviewAction.addView(review);
        Ui.navigationButton(reviewAction);
        reviewAction.setEnabled(false);
        reviewAction.setOnClickListener(v -> open(dueCount > 0
                ? MainActivity.Screen.WRONGBOOK : MainActivity.Screen.BATTLE));
        reviewRow = reviewAction;
        shortcuts.addView(reviewAction, share());
        LinearLayout report = row();
        report.setGravity(Gravity.CENTER);
        report.setMinimumHeight(dp(44));
        report.addView(Ui.icon(act, "chart", 17, Ui.CYAN));
        report.addView(spacer(6));
        report.addView(text("学习统计", 13, Ui.CYAN, false));
        Ui.navigationButton(report);
        report.setOnClickListener(v -> open(MainActivity.Screen.STATS));
        shortcuts.addView(report, share());
        card.addView(shortcuts);
    }

    private void divider(LinearLayout parent) {
        View line = new View(act);
        line.setBackgroundColor(Ui.LINE);
        LayoutParams params = new LayoutParams(-1, 1);
        params.leftMargin = params.rightMargin = dp(17);
        parent.addView(line, params);
    }

    private void buildLauncher() {
        modeCard = column();
        modeCard.setBackground(Ui.glass(23));
        modeCard.setClipToPadding(false);
        tabs = new ModeTabs(act);
        String[] names = {"sword", "infinity", "bolt"};
        for (int i = 0; i < MODES.length; i++) {
            int index = i;
            LinearLayout tab = row();
            tab.setGravity(Gravity.CENTER);
            tab.setMinimumHeight(dp(44));
            tab.addView(Ui.icon(act, names[i], 18, Ui.MUT));
            tab.addView(spacer(5));
            tab.addView(text(MODE_LABELS[i], 14, Ui.MUT, true));
            Ui.pressable(tab);
            tab.setOnClickListener(v -> {
                if (modeIndex == index) return;
                modeIndex = index;
                updateMode();
                View content = modeIndex == 2 ? quickOptions : config;
                if (Ui.motion(act)) {
                    content.animate().cancel();
                    content.setAlpha(.7f);
                    content.animate().alpha(1f).setDuration(135).setInterpolator(Ui.EASE).start();
                }
            });
            tabs.addView(tab, share());
        }
        modeCard.addView(tabs);

        // 两种配置共享同一高度，切换快刷时不移动开始按钮。
        FrameLayout options = new FrameLayout(act);
        config = row();
        config.addView(Ui.icon(act, "book", 21, Ui.CYAN));
        config.addView(spacer(10));
        config.setPadding(dp(5), 0, dp(2), 0);
        configName = text("正在读取词书…", 15, Ui.TXT, true);
        config.addView(configName, share());
        configDifficulty = text(difficultyName(), 13, Ui.MUT, false);
        config.addView(configDifficulty);
        config.addView(spacer(4));
        config.addView(Ui.icon(act, "chevron", 17, Ui.MUT));
        Ui.navigationButton(config);
        config.setOnClickListener(v -> open(MainActivity.Screen.SETTINGS));
        options.addView(config, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER));

        quickOptions = row();
        for (int i = 0; i < QUICK_LABELS.length; i++) {
            int index = i;
            TextView level = text(QUICK_LABELS[i], 14, Ui.TXT, true);
            level.setMinHeight(dp(44));
            level.setGravity(Gravity.CENTER);
            android.graphics.drawable.StateListDrawable states = new android.graphics.drawable.StateListDrawable();
            states.addState(new int[]{android.R.attr.state_selected}, Ui.card(12, Ui.CARD2, 0, 0));
            level.setBackground(states);
            Ui.pressable(level);
            level.setOnClickListener(v -> {
                if (level.isSelected()) return;
                act.quickLevel = GameConfig.QUICK_LEVELS[index];
                updateQuickLevel();
                act.savePrefs();
            });
            quickOptions.addView(level, share());
            quickTabs[i] = level;
        }
        options.addView(quickOptions, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER));
        modeCard.addView(options);

        launch = row();
        launch.setGravity(Gravity.CENTER);
        launch.setBackground(Ui.gradient(17, 0xff0970e3, 0xff005fcf, 90));
        launch.setElevation(dp(2));
        launch.addView(Ui.icon(act, "play", 18, Ui.WHITE));
        launch.addView(spacer(7));
        launchText = text("", 18, Ui.WHITE, true);
        launch.addView(launchText);
        Ui.navigationButton(launch);
        launch.setOnClickListener(v -> open(MainActivity.Screen.BATTLE));
        modeCard.addView(launch);
        actions.addView(modeCard);
    }

    private void buildDock() {
        // 竖屏的剩余高度留在底栏上方。横屏时 actions 包裹内容，底栏紧随按钮。
        actions.addView(new View(act), new LayoutParams(1, 0, 1));
        dock = row();
        dock.setBackground(Ui.glass(26));
        dock.setElevation(dp(3));
        destination("book", "错词本", MainActivity.Screen.WRONGBOOK);
        destination("trophy", "成就", MainActivity.Screen.ACHIEVEMENTS);
        destination("settings", "设置", MainActivity.Screen.SETTINGS);
        actions.addView(dock);
    }

    private void destination(String icon, String title, MainActivity.Screen screen) {
        LinearLayout item = row();
        item.setGravity(Gravity.CENTER);
        item.setMinimumHeight(dp(44));
        item.addView(Ui.icon(act, icon, 21, Ui.MUT));
        item.addView(spacer(7));
        item.addView(text(title, 14, Ui.TXT, true));
        Ui.navigationButton(item);
        item.setOnClickListener(v -> open(screen));
        dock.addView(item, share());
    }

    private void open(MainActivity.Screen screen) {
        if (!ready && screen != MainActivity.Screen.SETTINGS) {
            TopToast.info(act, "词库尚未就绪");
            return;
        }
        if (screen == MainActivity.Screen.BATTLE) act.mode = MODES[modeIndex];
        act.show(screen);
    }

    private void updateMode() {
        tabs.select(modeIndex);
        boolean quick = modeIndex == 2;
        config.setVisibility(quick ? INVISIBLE : VISIBLE);
        quickOptions.setVisibility(quick ? VISIBLE : INVISIBLE);
        if (quick) updateQuickLevel();
        launch.setEnabled(ready);
        launch.setAlpha(ready ? 1 : .62f);
        launchText.setText(ready ? "开始" + MODE_LABELS[modeIndex] : "正在加载词库…");
    }

    private void updateQuickLevel() {
        for (int i = 0; i < quickTabs.length; i++) {
            boolean selected = GameConfig.QUICK_LEVELS[i].equals(act.quickLevel);
            TextView item = quickTabs[i];
            if (item.isSelected() == selected) continue;
            item.setSelected(selected);
            item.setTextColor(selected ? Ui.CYAN : Ui.TXT);
        }
    }

    private void updateBook() {
        configDifficulty.setText(difficultyName());
        if (act.bankMeta == null) return;
        JSONArray books = act.bankMeta.optJSONArray("books");
        JSONObject counts = act.bankMeta.optJSONObject("counts");
        String name = "全部词书";
        int total = act.bankMeta.optInt("total");
        for (int i = 0; books != null && i < books.length(); i++) {
            JSONObject b = books.optJSONObject(i);
            if (b != null && act.book.equals(b.optString("id"))) {
                name = b.optString("name", name);
                total = counts == null ? 0 : counts.optInt(act.book);
                break;
            }
        }
        configName.setText(name);
        bookTotal = total;
    }

    private String difficultyName() {
        switch (act.difficulty) {
            case "adaptive": return "自适应";
            case "easy": return "简单";
            case "normal": return "中等";
            case "hard": return "困难";
            case "hell": return "地狱";
            default: return "全部";
        }
    }

    public void onCrashInfo(String crash) {
        String note = crash.replaceAll("[\\r\\n]+", " ");
        showWarning("上次启动异常：" + (note.length() <= 180 ? note : note.substring(0, 180) + "…"));
    }

    public void onBackendState(boolean available, String message) {
        ready = available;
        updateMode();
        if (!ready) {
            showWarning("词库加载失败：" + (message == null ? "未知错误" : message));
            launchText.setText("词库不可用");
            configName.setText("词书不可用");
            reviewRow.setVisibility(GONE);
        }
    }

    private void showWarning(String message) {
        error.setText(message);
        error.setVisibility(VISIBLE);
        error.setOnClickListener(v -> error.setVisibility(GONE));
    }

    /**
     * 词库摘要不访问磁盘。学习进度与到期队列要扫描多条本地记录，放在后台读取。
     * 仅当前这次首页可写回状态，防止切进战斗后旧的词魂余额覆盖局内余额。
     */
    public void refreshMeta() {
        BackendRouter router = act.router();
        if (router == null || act.screen() != MainActivity.Screen.HOME) return;
        int request = ++requestNumber;
        ready = act.backendReady();
        try {
            if (act.bankMeta == null) act.bankMeta = router.dispatch("/bank/meta", "GET", null);
        } catch (Exception e) {
            showWarning("词书加载失败：" + e.getMessage());
        }
        updateMode();
        updateBook();
        App.DATA.execute(() -> {
            if (request != requestNumber) return;
            try {
                JSONObject result = router.dispatch("/stats/daily", "GET", null);
                if (request != requestNumber) return;
                act.main().post(() -> {
                    if (request != requestNumber || act.screen() != MainActivity.Screen.HOME) return;
                    stats = result;
                    statsVersion = request;
                    bindStats();
                    if (profile != null && profile.isOpen()) profile.bind();
                });
            } catch (Exception e) {
                act.main().post(() -> {
                    if (request != requestNumber || act.screen() != MainActivity.Screen.HOME) return;
                    showWarning("学习进度加载失败：" + e.getMessage());
                    reviewRow.setVisibility(GONE);
                });
            }
        });
    }

    private void bindStats() {
        act.lastBest = stats.optInt("endless_best", 0);
        act.souls = stats.optInt("souls", act.souls);
        dueCount = stats.optInt("due_learning") + stats.optInt("due_graduated");
        review.setText(dueCount > 0 ? "复习 " + dueCount + " 词" : "学新词");
        reviewRow.setEnabled(true);
        reviewRow.setVisibility(VISIBLE);
        JSONObject daily = stats.optJSONObject("daily");
        goals.setVisibility(daily == null ? GONE : VISIBLE);
        if (daily == null) return;
        ratios[0] = showGoal(0, daily.optInt("questions"), daily.optInt("questions_goal", 40));
        ratios[1] = showGoal(1, daily.optInt("new_words"), daily.optInt("new_words_goal", 15));
        ratios[2] = showGoal(2, daily.optInt("run"), daily.optInt("run_goal", 1));
        dial.setProgress(ratios);
        int value = Math.round((ratios[0] + ratios[1] + ratios[2]) * 100 / 3f);
        boolean done = ratios[0] == 1 && ratios[1] == 1 && ratios[2] == 1;
        goalTitle.setText(done ? "今日达标" : "今日进度");
        goalTitle.setTextColor(done ? Ui.GREEN : Ui.TXT);
        dial.setPercent(done ? 100 : Math.min(value, 99));
    }

    private float showGoal(int index, int current, int goal) {
        goal = Math.max(1, goal);
        if (targets[index] == goal && currents[index] == current) return ratios[index];
        targets[index] = goal;
        currents[index] = current;
        goalValues[index].setText(withDetail(String.valueOf(current), " / " + goal, Ui.MUT));
        return clamp(current / (float) goal);
    }

    private static SpannableString withDetail(String value, String detail, int color) {
        SpannableString s = new SpannableString(value + detail);
        s.setSpan(new RelativeSizeSpan(.74f), value.length(), s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        s.setSpan(new ForegroundColorSpan(color), value.length(), s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return s;
    }

    /** 次要数据按需展开，不改变首页主操作的位置。点空白处或返回键即可收起。 */
    private final class ProgressPanel {
        private final LinearLayout box = column();
        private final ScrollView scroll = new ScrollView(act);
        private final PopupWindow window = new PopupWindow(scroll, 0, -2, true);
        private final TextView title, streak, experience, goal, book, mode, quota, reviewDetail;
        private final TextView collection, countdown, hint;
        private final ImageView flame;
        private final View xpFill;
        private int examVersion = -1;

        ProgressPanel() {
            scroll.setVerticalScrollBarEnabled(false);
            scroll.addView(box);
            box.setPadding(dp(18), dp(16), dp(18), dp(16));
            LinearLayout identity = row();
            title = text("", 18, Ui.TXT, true);
            identity.addView(title, share());
            flame = Ui.icon(act, "flame", 17, Ui.ORANGE);
            identity.addView(flame);
            identity.addView(spacer(5));
            streak = text("", 13, Ui.MUT, true);
            identity.addView(streak);
            box.addView(identity);
            box.addView(spacer(10));
            View[] bar = Ui.bar(act, 0, Ui.BLUE, 0xff41a6ff, 6);
            xpFill = bar[1];
            box.addView(bar[0]);
            box.addView(spacer(6));
            LinearLayout numbers = row();
            experience = text("", 13, Ui.CYAN, true);
            goal = text("", 12, Ui.MUT, false);
            numbers.addView(experience, share());
            numbers.addView(goal);
            box.addView(numbers);
            book = line("book");
            mode = detail();
            quota = line("clock");
            reviewDetail = detail();
            collection = line("trophy");
            countdown = line("calendar");
            hint = detail();
            window.setAnimationStyle(0);
            window.setElevation(dp(10));
            window.setBackgroundDrawable(Ui.card(22, 0xfffafdff, 0, 0));
            window.setOutsideTouchable(true);
            window.setInputMethodMode(PopupWindow.INPUT_METHOD_NOT_NEEDED);
            window.setOnDismissListener(() -> profileArrow.setRotation(90));
        }

        private TextView line(String icon) {
            LinearLayout row = row();
            row.setPadding(0, dp(15), 0, 0);
            row.addView(Ui.icon(act, icon, 18, Ui.CYAN));
            row.addView(spacer(9));
            TextView value = text("", 14, Ui.TXT, true);
            row.addView(value, share());
            box.addView(row);
            return value;
        }

        private TextView detail() {
            TextView label = text("", 12.5f, Ui.MUT, false);
            label.setPadding(dp(27), dp(4), 0, 0);
            box.addView(label);
            return label;
        }

        boolean isOpen() { return window.isShowing(); }

        void open() {
            if (isOpen()) {
                window.dismiss();
                return;
            }
            bind();
            scroll.scrollTo(0, 0);
            window.setWidth(header.getWidth());
            window.showAsDropDown(header, 0, dp(2));
            profileArrow.setRotation(-90);
            scroll.animate().cancel();
            if (Ui.motion(act)) {
                scroll.setAlpha(.72f);
                scroll.setTranslationY(-dp(5));
                scroll.animate().alpha(1).translationY(0).setDuration(145).setInterpolator(Ui.EASE).start();
            } else {
                scroll.setAlpha(1);
                scroll.setTranslationY(0);
            }
        }

        void bind() {
            int level = stats.optInt("level", 1);
            int xp = stats.optInt("xp", 0);
            int needed = Math.max(1, stats.optInt("xp_needed", 120));
            int days = stats.optInt("streak", 0);
            int stage = GameConfig.titleStage(level);
            int spark = GameConfig.sparkStage(days);
            title.setText(withDetail(GameConfig.TITLE_NAMES[stage], "  Lv." + level, Ui.CYAN));
            title.setTextColor(TITLE_COLORS[stage]);
            streak.setText("连续 " + days + " 天");
            streak.setTextColor(STREAK_COLORS[spark]);
            flame.setColorFilter(days == 0 ? Ui.ORANGE : STREAK_COLORS[spark]);
            experience.setText(xp + " / " + needed + " XP");
            goal.setText("目标正确率 " + Math.round(stats.optDouble("target_rate", .85) * 100) + "%");
            LayoutParams bar = (LayoutParams) xpFill.getLayoutParams();
            bar.weight = clamp(xp / (float) needed);
            xpFill.setLayoutParams(bar);
            book.setText(configName.getText() + "  ·  " + bookTotal + " 词");
            if (modeIndex == 2) {
                for (int i = 0; i < QUICK_LABELS.length; i++) {
                    if (quickTabs[i].isSelected()) mode.setText("快刷" + QUICK_LABELS[i] + "档  ·  " + QUICK_NOTES[i]);
                }
            } else {
                String desc = modeIndex == 1 ? (act.lastBest > 0 ? "无尽最高第 " + act.lastBest + " 层" : "无尽挑战")
                        : GameConfig.LAYER_COUNT + " 层远征";
                mode.setText(desc + "  ·  " + difficultyName());
            }
            int limit = stats.optInt("review_quota");
            int done = stats.optInt("review_done");
            quota.setText("今日复习  " + done + (limit > 0 ? " / " + limit : "") + " 词");
            if (dueCount == 0) {
                reviewDetail.setText("暂无到期词");
            } else if (limit > 0 && done >= limit) {
                reviewDetail.setText("已达今日配额，剩余 " + dueCount + " 词顺延至明日");
            } else {
                reviewDetail.setText("到期 " + dueCount + " 词" + (dueCount > REVIEW_HEAVY_THRESHOLD ? "，可分批复习" : ""));
            }
            JSONArray ach = stats.optJSONArray("ach");
            collection.setText("错词 " + stats.optInt("wrong_total") + " 个  ·  成就 "
                    + (ach == null ? 0 : ach.length()) + " / " + AchievementsView.ACH_DEFS.length);
            if (examVersion != statsVersion) loadExam(statsVersion);
        }

        /** 计算考前建议需遍历整本词书。只在本次首页第一次展开面板时读取。 */
        private void loadExam(int version) {
            examVersion = version;
            SharedPreferences prefs = act.getSharedPreferences("wd_ui", Context.MODE_PRIVATE);
            Calendar exam = prefs.getBoolean("exam_on", false)
                    ? SettingsView.examCalendar(prefs.getString("exam_date", "")) : null;
            ((View) countdown.getParent()).setVisibility(exam == null ? GONE : VISIBLE);
            hint.setVisibility(GONE);
            if (exam == null) return;
            long days = daysToExam(exam);
            countdown.setText(days > 0 ? "距考试还有 " + days + " 天"
                    : days == 0 ? "今天考试，祝你顺利" : "考试已结束 " + (-days) + " 天");
            if (days <= 0) return;
            BackendRouter router = act.router();
            JSONObject daily = stats.optJSONObject("daily");
            String book = act.book;
            App.DATA.execute(() -> {
                if (version != requestNumber) return;
                String text = roundHint(router, book, daily, days);
                if (text.isEmpty()) return;
                act.main().post(() -> {
                    if (version != requestNumber || act.screen() != MainActivity.Screen.HOME) return;
                    hint.setText(text);
                    hint.setVisibility(VISIBLE);
                });
            });
        }
    }

    private static long daysToExam(Calendar exam) {
        Calendar today = Calendar.getInstance();
        Calendar target = (Calendar) exam.clone();
        for (Calendar date : new Calendar[]{today, target}) {
            date.set(Calendar.HOUR_OF_DAY, 0);
            date.set(Calendar.MINUTE, 0);
            date.set(Calendar.SECOND, 0);
            date.set(Calendar.MILLISECOND, 0);
        }
        return Math.round((target.getTimeInMillis() - today.getTimeInMillis()) / 86400000.0);
    }

    private static String roundHint(BackendRouter router, String book, JSONObject daily, long days) {
        if (days <= 0) return "";
        try {
            JSONObject stats = router.dispatch("/stats/book", "POST", new JSONObject().put("book", book));
            int remaining = Math.max(0, stats.optInt("total") - stats.optInt("seen"));
            if (remaining == 0) return "这本词书已学完一轮，记得定期复习。";
            int goal = daily == null ? 15 : daily.optInt("new_words_goal", 15);
            if (days * goal >= remaining) return "还剩 " + remaining + " 词，每天新学 " + goal + " 词，考前可学完一轮。";
            long need = (long) Math.ceil(remaining / (double) days);
            return "还剩 " + remaining + " 词，每天需学约 " + need + " 词，当前目标为 " + goal + " 词。";
        } catch (Exception unavailable) {
            return "";
        }
    }

    @Override protected void onSizeChanged(int w, int h, int oldWidth, int oldHeight) {
        super.onSizeChanged(w, h, oldWidth, oldHeight);
        if (profile != null) profile.window.dismiss();
    }

    @Override protected void onDetachedFromWindow() {
        if (profile != null) profile.window.dismiss();
        requestNumber++;
        super.onDetachedFromWindow();
    }

    private int dp(float v) { return Ui.dp(act, v); }
    private static float clamp(float v) { return Math.max(0, Math.min(v, 1)); }
    private View spacer(int size) { return Ui.spacer(act, size); }
    private LayoutParams share() { return new LayoutParams(0, -2, 1); }
    private TextView text(String s, float sp, int color, boolean bold) {
        return Ui.text(act, s, sp, color, bold);
    }

    private LinearLayout column() {
        LinearLayout view = new LinearLayout(act);
        view.setOrientation(VERTICAL);
        return view;
    }

    private LinearLayout row() {
        LinearLayout view = new LinearLayout(act);
        view.setOrientation(HORIZONTAL);
        view.setBaselineAligned(false);
        view.setGravity(Gravity.CENTER_VERTICAL);
        return view;
    }

    /** 选中底片的位置与真实子项宽度绑定，快速来回点按会从当前位置继续。 */
    private static final class ModeTabs extends LinearLayout {
        private final GradientDrawable knob = Ui.segment(true);
        private float position, from;
        private int selected = -1;
        private final ValueAnimator animator = ValueAnimator.ofFloat(0, 1);

        ModeTabs(Context context) {
            super(context);
            setOrientation(HORIZONTAL);
            setBaselineAligned(false);
            setBackground(Ui.card(15, Ui.BG_PILL, 0, 0));
            int inset = Ui.dp(context, 3);
            setPadding(inset, inset, inset, inset);
            animator.setDuration(155);
            animator.setInterpolator(Ui.EASE);
            animator.addUpdateListener(a -> {
                position = from + (selected - from) * a.getAnimatedFraction();
                invalidate();
            });
        }

        void select(int index) {
            if (index == selected) return;
            for (int i = 0; i < getChildCount(); i++) {
                if (selected != -1 && i != selected && i != index) continue;
                LinearLayout item = (LinearLayout) getChildAt(i);
                item.setSelected(i == index);
                ((ImageView) item.getChildAt(0)).setColorFilter(i == index ? Ui.BLUE : Ui.MUT);
                ((TextView) item.getChildAt(2)).setTextColor(i == index ? Ui.CYAN : Ui.MUT);
            }
            animator.cancel();
            selected = index;
            if (position == index || !isLaidOut() || !Ui.motion(getContext())) {
                position = index;
                invalidate();
                return;
            }
            from = position;
            animator.start();
        }

        @Override protected void dispatchDraw(Canvas canvas) {
            if (getChildCount() > 0) {
                int first = (int) position;
                View a = getChildAt(first);
                View b = getChildAt(Math.min(first + 1, getChildCount() - 1));
                int x = Math.round(a.getLeft() + (b.getLeft() - a.getLeft()) * (position - first));
                knob.setBounds(x, getPaddingTop(), x + a.getWidth(), getHeight() - getPaddingBottom());
                knob.draw(canvas);
            }
            super.dispatchDraw(canvas);
        }

        @Override protected void onDetachedFromWindow() {
            if (animator.isStarted()) animator.end();
            super.onDetachedFromWindow();
        }
    }
}
