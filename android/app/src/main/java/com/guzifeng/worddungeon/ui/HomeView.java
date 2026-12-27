package com.guzifeng.worddungeon.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.view.Gravity;
import android.view.View;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.guzifeng.worddungeon.MainActivity;
import com.guzifeng.worddungeon.core.GameConfig;
import com.guzifeng.worddungeon.server.BackendRouter;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Calendar;

/** 首页。角色与今日目标共用一张景观卡，模式选择和底栏独立于学习数据刷新。 */
public class HomeView extends LinearLayout {

    private static final String[] MODES = {"campaign", "endless", "quick"};
    private static final String[] MODE_LABELS = {"远征", "无尽", "快刷"};
    private static final String[] QUICK_LABELS = {"普通", "困难", "地狱"};
    private static final int[] RING_COLORS = {0xff1377eb, 0xff00a284, 0xffee851f};
    private static final int[] TITLE_COLORS = {Ui.TXT, Ui.CYAN, Ui.GOLD, Ui.PURPLE};
    private static final int[] STREAK_COLORS = {Ui.MUT, Ui.ORANGE, Ui.RED, Ui.PURPLE};
    private static final int REVIEW_HEAVY_THRESHOLD = 60;

    private final MainActivity act;
    private final LinearLayout body, overview, actions;
    private final LinearLayout[] quickTabs = new LinearLayout[QUICK_LABELS.length];
    private final TextView[] goalValues = new TextView[RING_COLORS.length];

    private LinearLayout header, scene, goals, goalRows, legend, modeCard, config, quickOptions, launch, dock;
    private TextView name, title, streak, xp, target, goalTitle, percent, review, configName, configDetail;
    private TextView configDifficulty, launchText, wrongCount, achievementCount, error;
    private ImageView flame;
    private View xpFill, reviewRow, examCard;
    private GoalDial dial;
    private ModeTabs tabs;
    private int modeIndex, previousWidth, previousHeight;
    private int requestNumber;
    private boolean ready;

    public HomeView(Context c) {
        super(c);
        act = (MainActivity) c;
        setOrientation(VERTICAL);
        setBackground(new AmbientBackground());
        ScrollView scroll = new ScrollView(c);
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

    /** 适配窄屏、横屏和分屏。紧凑高度优先压缩插画，字体放大时整页仍可滚动。 */
    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int w = MeasureSpec.getSize(widthSpec), h = MeasureSpec.getSize(heightSpec);
        if (w != previousWidth || h != previousHeight) {
            previousWidth = w;
            previousHeight = h;
            boolean split = w >= dp(600) && w > h;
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
            int art = Math.min(dp(109 - compact * 16) + extra * 2 / 5, panel * 3 / 5);
            body.setOrientation(split ? HORIZONTAL : VERTICAL);
            body.setPadding(gutter, top, gutter, dp(16 - compact * 6));
            overview.setLayoutParams(new LayoutParams(split ? 0 : -1, -2, split ? 1 : 0));
            LayoutParams right = new LayoutParams(split ? 0 : -1, -2, 1);
            right.leftMargin = split ? dp(20) : 0;
            right.topMargin = split ? 0 : gap;
            actions.setLayoutParams(right);
            name.setMinHeight(dp(44 - compact * 5));
            header.setPadding(dp(3), 0, dp(3), gap / 2);
            scene.setMinimumHeight(Math.max(dp(93), art));
            int skyInset = dp(10 - compact * 7);
            scene.setPadding(side, skyInset, 0, skyInset);
            goals.setPadding(side, gap, side, 0);
            goalRows.setPadding(0, dp(7 - compact * 3) + extra / 30, 0, gap);
            for (int i = 0; i < legend.getChildCount(); i++) {
                legend.getChildAt(i).setMinimumHeight(dp(28 - compact * 4));
            }
            reviewRow.setMinimumHeight(dp(48 - compact * 4));
            int diameter = Math.min(panel / 3, dp(85 - compact * 10) + extra / 11);
            dial.setLayoutParams(new LayoutParams(diameter, diameter));
            modeCard.setPadding(side - dp(2), gap, side - dp(2), gap);
            int rowHeight = dp(64 - compact * 10) + extra / 13;
            config.setMinimumHeight(rowHeight);
            int cfgInset = dp(7 - compact * 3);
            config.setPadding(dp(5), cfgInset, dp(2), cfgInset);
            quickOptions.setMinimumHeight(rowHeight);
            quickOptions.setPadding(0, dp(3), 0, dp(3));
            launch.setMinimumHeight(dp(50 - compact * 5));
            int dockInset = dp(5 - compact) + extra / 36;
            dock.setPadding(dp(5), dockInset, dp(5), dockInset);
            for (int i = 0; i < dock.getChildCount(); i++) {
                dock.getChildAt(i).setMinimumHeight(dp(58 - compact * 10));
            }
            ((LayoutParams) dock.getLayoutParams()).topMargin = gap + dp(3 - compact * 3);
        }
        super.onMeasure(widthSpec, heightSpec);
    }

    private void buildProfile() {
        header = row();
        name = text("单词地下城", 26, Ui.TXT, true);
        name.setGravity(Gravity.CENTER_VERTICAL);
        header.addView(name, share());
        LinearLayout days = row();
        days.setBackground(Ui.glass(18));
        days.setPadding(dp(10), dp(7), dp(11), dp(7));
        flame = Ui.icon(act, "flame", 17, Ui.ORANGE);
        days.addView(flame);
        days.addView(spacer(5));
        streak = text("连续 — 天", 12.5f, Ui.MUT, true);
        days.addView(streak);
        header.addView(days);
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
        LinearLayout identity = column();
        title = text("词灵使", 20, Ui.TXT, true);
        identity.addView(title);
        identity.addView(spacer(9));
        View[] bar = Ui.bar(act, 0, Ui.BLUE, 0xff41a6ff, 6);
        bar[0].setBackground(Ui.pill(0xffd0e2f6, 0));
        xpFill = bar[1];
        identity.addView(bar[0]);
        identity.addView(spacer(5));
        xp = text("— / — XP", 13, Ui.CYAN, true);
        identity.addView(xp);
        target = text("目标正确率 85%", 12, Ui.MUT, false);
        target.setPadding(0, dp(3), 0, 0);
        identity.addView(target);
        scene.setWeightSum(1f);
        scene.addView(identity, new LayoutParams(0, -2, .45f));
        card.addView(scene);

        goals = column();
        LinearLayout heading = row();
        goalTitle = text("今日目标", 16, Ui.TXT, true);
        heading.addView(goalTitle, share());
        heading.addView(Ui.icon(act, "chart", 16, Ui.BLUE));
        heading.addView(spacer(5));
        heading.addView(text("学习统计", 13, Ui.CYAN, false));
        heading.addView(spacer(2));
        heading.addView(Ui.icon(act, "chevron", 14, Ui.CYAN));
        goals.addView(heading);
        goalRows = row();
        dial = new GoalDial(act);
        percent = text("—", 14, Ui.TXT, true);
        percent.setGravity(Gravity.CENTER);
        dial.addView(percent, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        goalRows.addView(dial);
        legend = column();
        String[] labels = {"答题", "新学", "对局"};
        for (int i = 0; i < labels.length; i++) {
            LinearLayout line = row();
            View dot = new View(act);
            dot.setBackground(Ui.pill(RING_COLORS[i], 0));
            line.addView(dot, new LayoutParams(dp(8), dp(8)));
            line.addView(spacer(8));
            line.addView(text(labels[i], 13.5f, Ui.TXT, false), share());
            goalValues[i] = text("—", 16, Ui.TXT, true);
            line.addView(goalValues[i]);
            legend.addView(line);
        }
        LayoutParams legendParams = share();
        legendParams.leftMargin = dp(22);
        goalRows.addView(legend, legendParams);
        goals.addView(goalRows);
        Ui.pressable(goals);
        goals.setOnClickListener(v -> open(MainActivity.Screen.STATS));
        card.addView(goals);

        LinearLayout footer = row();
        footer.setPadding(dp(16), dp(7), dp(14), dp(7));
        footer.setBackground(Ui.card(0, 0x155abbff, 0, 0));
        footer.addView(Ui.icon(act, "clock", 17, Ui.CYAN));
        footer.addView(spacer(8));
        review = text("正在读取复习进度…", 13, Ui.CYAN, false);
        footer.addView(review, share());
        footer.addView(spacer(6));
        footer.addView(Ui.icon(act, "chevron", 16, Ui.CYAN));
        reviewRow = footer;
        Ui.pressable(footer);
        footer.setEnabled(false);
        card.addView(footer);
    }

    private void buildLauncher() {
        modeCard = column();
        modeCard.setBackground(Ui.glass(23));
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
                    content.setAlpha(.52f);
                    content.animate().alpha(1f).setDuration(175).start();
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
        LinearLayout book = column();
        configName = text("正在读取词书…", 15, Ui.TXT, true);
        configDetail = text("—", 12, Ui.MUT, false);
        configDetail.setPadding(0, dp(3), 0, 0);
        book.addView(configName);
        book.addView(configDetail);
        config.addView(book, share());
        configDifficulty = text(difficultyName(), 13, Ui.MUT, false);
        config.addView(configDifficulty);
        config.addView(spacer(4));
        config.addView(Ui.icon(act, "chevron", 17, Ui.MUT));
        Ui.pressable(config);
        config.setOnClickListener(v -> open(MainActivity.Screen.SETTINGS));
        options.addView(config, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER));

        quickOptions = row();
        String[] subtitles = {"高频优先", "错词加权", "拼写为主"};
        for (int i = 0; i < QUICK_LABELS.length; i++) {
            int index = i;
            LinearLayout level = column();
            level.setMinimumHeight(dp(48));
            level.setGravity(Gravity.CENTER);
            TextView label = text(QUICK_LABELS[i], 14, Ui.TXT, true);
            TextView subtitle = text(subtitles[i], 11.5f, Ui.MUT, false);
            label.setGravity(Gravity.CENTER);
            subtitle.setGravity(Gravity.CENTER);
            level.addView(label);
            level.addView(subtitle);
            Ui.pressable(level);
            level.setOnClickListener(v -> {
                act.quickLevel = GameConfig.QUICK_LEVELS[index];
                act.savePrefs();
                updateQuickLevel();
            });
            quickOptions.addView(level, share());
            quickTabs[i] = level;
        }
        options.addView(quickOptions, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER));
        modeCard.addView(options);

        launch = row();
        launch.setGravity(Gravity.CENTER);
        launch.setBackground(Ui.card(15, Ui.BLUE, 0, 0));
        launch.addView(Ui.icon(act, "play", 18, Ui.WHITE));
        launch.addView(spacer(7));
        launchText = text("", 17, Ui.WHITE, true);
        launch.addView(launchText);
        Ui.pressable(launch);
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
        wrongCount = destination("book", "错词本", "—", Ui.BLUE, MainActivity.Screen.WRONGBOOK);
        achievementCount = destination("trophy", "成就", "—", Ui.GOLD, MainActivity.Screen.ACHIEVEMENTS);
        destination("settings", "设置", "学习偏好", Ui.MUT, MainActivity.Screen.SETTINGS);
        actions.addView(dock);
    }

    private TextView destination(String icon, String title, String hint, int color, MainActivity.Screen screen) {
        LinearLayout item = row();
        item.setGravity(Gravity.CENTER);
        item.addView(Ui.icon(act, icon, 22, color));
        item.addView(spacer(7));
        LinearLayout labels = column();
        labels.addView(text(title, 14, Ui.TXT, true));
        TextView detail = text(hint, 11.5f, Ui.MUT, false);
        detail.setPadding(0, dp(2), 0, 0);
        labels.addView(detail);
        item.addView(labels, new LayoutParams(-2, -2));
        Ui.pressable(item);
        item.setOnClickListener(v -> open(screen));
        dock.addView(item, share());
        return detail;
    }

    private void open(MainActivity.Screen screen) {
        if (!ready) {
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
        updateBook();
        launch.setEnabled(ready);
        launch.setAlpha(ready ? 1 : .62f);
        launchText.setText(ready ? "开始" + MODE_LABELS[modeIndex] : "正在加载词库…");
    }

    private void updateQuickLevel() {
        for (int i = 0; i < quickTabs.length; i++) {
            boolean selected = GameConfig.QUICK_LEVELS[i].equals(act.quickLevel);
            LinearLayout item = quickTabs[i];
            item.setSelected(selected);
            item.setBackground(selected ? Ui.card(12, Ui.CARD2, 0, 0) : null);
            ((TextView) item.getChildAt(0)).setTextColor(selected ? Ui.CYAN : Ui.TXT);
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
        String desc = modeIndex == 1 ? (act.lastBest > 0 ? "最高第 " + act.lastBest + " 层" : "无限下潜")
                : GameConfig.LAYER_COUNT + " 层远征";
        configDetail.setText(total + " 词  ·  " + desc);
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
        String book = act.book;
        SharedPreferences prefs = act.getSharedPreferences("wd_ui", Context.MODE_PRIVATE);
        Calendar exam = prefs.getBoolean("exam_on", false)
                ? SettingsView.examCalendar(prefs.getString("exam_date", "")) : null;
        if (examCard != null) {
            overview.removeView(examCard);
            examCard = null;
        }

        new Thread(() -> {
            try {
                JSONObject stats = router.dispatch("/stats/daily", "GET", null);
                JSONObject daily = stats.optJSONObject("daily");
                JSONObject summary = router.dispatch("/wrongbook", "GET", null).optJSONObject("summary");
                JSONObject due;
                try {
                    due = router.dispatch("/review/due", "POST", new JSONObject().put("book", book));
                } catch (Exception unavailable) {
                    due = null;
                }
                JSONObject reviewData = due;
                long days = exam == null ? 0 : daysToExam(exam);
                String hint = exam == null ? "" : roundHint(router, book, daily, days);
                act.main().post(() -> {
                    if (request != requestNumber || act.screen() != MainActivity.Screen.HOME) return;
                    bindStats(stats, summary);
                    bindReview(reviewData);
                    if (exam != null) addExam(days, hint);
                });
            } catch (Exception e) {
                act.main().post(() -> {
                    if (request != requestNumber || act.screen() != MainActivity.Screen.HOME) return;
                    showWarning("学习进度加载失败：" + e.getMessage());
                    reviewRow.setVisibility(GONE);
                });
            }
        }, "wd-home-stats").start();
    }

    private void bindStats(JSONObject stats, JSONObject summary) {
        int level = stats.optInt("level", 1);
        int experience = stats.optInt("xp", 0);
        int needed = Math.max(1, stats.optInt("xp_needed", 120));
        int days = stats.optInt("streak", 0);
        int stage = GameConfig.titleStage(level);
        int spark = GameConfig.sparkStage(days);
        title.setText(withDetail(GameConfig.TITLE_NAMES[stage], "  Lv." + level, Ui.CYAN));
        title.setTextColor(TITLE_COLORS[stage]);
        streak.setText("连续 " + days + " 天");
        streak.setTextColor(STREAK_COLORS[spark]);
        flame.setColorFilter(days == 0 ? Ui.ORANGE : STREAK_COLORS[spark]);
        xp.setText(experience + " / " + needed + " XP");
        target.setText("目标正确率 " + Math.round(stats.optDouble("target_rate", .85) * 100) + "%");
        LayoutParams bar = (LayoutParams) xpFill.getLayoutParams();
        bar.weight = clamp(experience / (float) needed);
        xpFill.setLayoutParams(bar);

        act.lastBest = stats.optInt("endless_best", 0);
        act.souls = stats.optInt("souls", act.souls);
        updateBook();
        JSONArray ach = stats.optJSONArray("ach");
        achievementCount.setText((ach == null ? 0 : ach.length()) + " / " + AchievementsView.ACH_DEFS.length);
        wrongCount.setText((summary == null ? 0 : summary.optInt("total", 0)) + " 词");
        JSONObject daily = stats.optJSONObject("daily");
        goals.setVisibility(daily == null ? GONE : VISIBLE);
        if (daily == null) return;
        float[] ratios = {
                showGoal(0, daily.optInt("questions"), daily.optInt("questions_goal", 40)),
                showGoal(1, daily.optInt("new_words"), daily.optInt("new_words_goal", 15)),
                showGoal(2, daily.optInt("run"), daily.optInt("run_goal", 1))
        };
        dial.setProgress(ratios);
        int value = Math.round((ratios[0] + ratios[1] + ratios[2]) * 100 / 3f);
        boolean done = ratios[0] == 1 && ratios[1] == 1 && ratios[2] == 1;
        goalTitle.setText(done ? "今日目标已完成" : "今日目标");
        goalTitle.setTextColor(done ? Ui.GREEN : Ui.TXT);
        percent.setText((done ? 100 : Math.min(value, 99)) + "%");
    }

    private float showGoal(int index, int current, int goal) {
        goal = Math.max(1, goal);
        TextView value = goalValues[index];
        value.setText(withDetail(String.valueOf(current), " / " + goal, Ui.MUT));
        value.setTextColor(current > goal ? Ui.GOLD : current == goal ? Ui.GREEN : Ui.TXT);
        return clamp(current / (float) goal);
    }

    private static SpannableString withDetail(String value, String detail, int color) {
        SpannableString s = new SpannableString(value + detail);
        s.setSpan(new RelativeSizeSpan(.74f), value.length(), s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        s.setSpan(new ForegroundColorSpan(color), value.length(), s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return s;
    }

    private void bindReview(JSONObject due) {
        reviewRow.setVisibility(due == null ? GONE : VISIBLE);
        if (due == null) return;
        int count = due.optInt("learning_count") + due.optInt("review_count");
        int quota = due.optInt("review_quota");
        int done = due.optInt("review_done");
        if (count == 0) {
            review.setText("暂无到期复习，去学新词");
        } else if (quota > 0 && done >= quota) {
            review.setText("今日已复习 " + quota + " 词，剩余 " + count + " 词顺延至明日");
        } else {
            String progress = quota > 0 ? done + "/" + quota : String.valueOf(done);
            review.setText("今日复习 " + progress + " · 到期 " + count + " 词"
                    + (count > REVIEW_HEAVY_THRESHOLD ? "，可分批" : ""));
        }
        reviewRow.setEnabled(true);
        reviewRow.setOnClickListener(v -> open(count > 0 ? MainActivity.Screen.WRONGBOOK : MainActivity.Screen.BATTLE));
    }

    private void addExam(long days, String hint) {
        LinearLayout card = row();
        card.setBackground(Ui.glass(17));
        card.setPadding(dp(15), dp(12), dp(15), dp(12));
        card.addView(Ui.icon(act, "calendar", 22, Ui.CYAN));
        card.addView(spacer(11));
        LinearLayout copy = column();
        String label = days > 0 ? "距考试还有 " + days + " 天"
                : days == 0 ? "今天考试，祝你顺利" : "考试已结束 " + (-days) + " 天";
        copy.addView(text(label, 15, days == 0 ? Ui.GREEN : Ui.TXT, true));
        if (!hint.isEmpty()) {
            copy.addView(spacer(4));
            copy.addView(text(hint, 12, Ui.MUT, false));
        }
        card.addView(copy, share());
        LayoutParams params = new LayoutParams(-1, -2);
        params.topMargin = dp(10);
        overview.addView(card, params);
        examCard = card;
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

    @Override protected void onDetachedFromWindow() {
        requestNumber++;
        if (getBackground() instanceof AmbientBackground) ((AmbientBackground) getBackground()).stop();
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
        private float position;
        private ValueAnimator animator;

        ModeTabs(Context context) {
            super(context);
            setOrientation(HORIZONTAL);
            setBaselineAligned(false);
            setBackground(Ui.card(15, Ui.BG_PILL, 0, 0));
            int inset = Ui.dp(context, 3);
            setPadding(inset, inset, inset, inset);
        }

        void select(int index) {
            for (int i = 0; i < getChildCount(); i++) {
                LinearLayout item = (LinearLayout) getChildAt(i);
                item.setSelected(i == index);
                ((ImageView) item.getChildAt(0)).setColorFilter(i == index ? Ui.BLUE : Ui.MUT);
                ((TextView) item.getChildAt(2)).setTextColor(i == index ? Ui.CYAN : Ui.MUT);
            }
            if (animator != null) animator.cancel();
            if (position == index || !isLaidOut() || !Ui.motion(getContext())) {
                position = index;
                invalidate();
                return;
            }
            animator = ValueAnimator.ofFloat(position, index);
            animator.setDuration(235);
            animator.setInterpolator(new PathInterpolator(.23f, .85f, .22f, 1));
            animator.addUpdateListener(a -> {
                position = (float) a.getAnimatedValue();
                invalidate();
            });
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
            if (animator != null) animator.end();
            super.onDetachedFromWindow();
        }
    }

    /** 三圈分别对应答题、新学和对局。复用画笔和边界，计数文本只在数据变化时更新。 */
    private static final class GoalDial extends FrameLayout {
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF oval = new RectF();
        private final float[] progress = new float[RING_COLORS.length];
        private ValueAnimator animator;

        GoalDial(Context context) {
            super(context);
            setWillNotDraw(false);
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeCap(Paint.Cap.ROUND);
        }

        void setProgress(float[] next) {
            if (animator != null) animator.cancel();
            if (java.util.Arrays.equals(progress, next)) return;
            if (!Ui.motion(getContext()) || !isAttachedToWindow()) {
                System.arraycopy(next, 0, progress, 0, progress.length);
                invalidate();
                return;
            }
            float[] start = progress.clone();
            animator = ValueAnimator.ofFloat(0, 1);
            animator.setDuration(425);
            animator.setInterpolator(new PathInterpolator(.2f, .8f, .25f, 1));
            animator.addUpdateListener(a -> {
                float fraction = (float) a.getAnimatedValue();
                for (int i = 0; i < progress.length; i++) {
                    progress[i] = start[i] + fraction * (next[i] - start[i]);
                }
                invalidate();
            });
            animator.start();
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float size = Math.min(getWidth(), getHeight());
            float line = size * .064f;
            stroke.setStrokeWidth(line);
            for (int i = 0; i < progress.length; i++) {
                float inset = line / 2 + 1 + i * size * .089f;
                oval.set(inset, inset, size - inset, size - inset);
                stroke.setColor(RING_COLORS[i]);
                stroke.setAlpha(44);
                canvas.drawOval(oval, stroke);
                stroke.setAlpha(255);
                if (progress[i] > 0) canvas.drawArc(oval, -90, 360 * progress[i], false, stroke);
                else canvas.drawPoint(size / 2, inset, stroke);
            }
        }

        @Override protected void onDetachedFromWindow() {
            if (animator != null) animator.end();
            super.onDetachedFromWindow();
        }
    }
}
