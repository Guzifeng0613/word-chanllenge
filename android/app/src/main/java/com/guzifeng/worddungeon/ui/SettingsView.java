package com.guzifeng.worddungeon.ui;

import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.view.Gravity;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import com.guzifeng.worddungeon.BuildConfig;
import com.guzifeng.worddungeon.MainActivity;
import com.guzifeng.worddungeon.core.GameConfig;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Locale;

/** 学习、体验、数据和关于。各分段按需构建，子页面返回时保留滚动位置。 */
public class SettingsView extends LibraryPage {
    private static final String[] BOOK_IDS = {"gaokao", "cet4", "cet6", "kaoyan", "cs"};
    private static final String[] BOOK_NAMES = {"高考", "四级", "六级", "考研", "计算机"};
    private static final String[] DIFF_IDS = {"adaptive", "all", "easy", "normal", "hard"};
    private static final String[] DIFF_NAMES = {"自适应", "全部", "简单", "中等", "困难"};
    private final SharedPreferences prefs;
    private final SegmentStrip tabs;
    private final LinearLayout[] panels = new LinearLayout[4];
    private final java.util.Map<String, JSONObject> bookProgress = new java.util.HashMap<>();
    private LinearLayout body;
    private final ScrollView scroller;
    private int page;
    private SegmentStrip books, difficulty;
    private TextView scope, mastery, examDate;
    private LinearLayout examConfig;
    private View progress;
    private TextView profile, dailyText, wrongCount, badges, essence;
    private TextView about;
    private JSONObject bank;

    public SettingsView(Context c) {
        super(c, "设置");
        prefs = c.getSharedPreferences("wd_ui", Context.MODE_PRIVATE);
        body = panels[0] = column();
        learning();
        tabs = new SegmentStrip(c, new String[]{"学习", "体验", "数据", "关于"}, 0, i -> {
            open(i);
            refresh();
            reveal(body);
        });
        addView(gap(5));
        addView(tabs);
        scroller = scroll(body);
        addView(scroller, fill());
    }

    /** 主页的词书/难度入口直达首屏，子页面返回则无需重建。 */
    public void openLearning() {
        tabs.setIndex(0, false);
        open(0);
        scroller.scrollTo(0, 0);
    }

    private void open(int i) {
        if (page == i) return;
        page = i;
        scroller.removeAllViews();
        body = panels[i];
        if (body == null) {
            body = panels[i] = column();
            switch (i) {
                case 1: preferences(); break;
                case 2: records(); break;
                case 3: about(); break;
            }
        }
        scroller.addView(body, new ScrollView.LayoutParams(-1, -2));
        scroller.scrollTo(0, 0);
    }

    private void learning() {
        LinearLayout book = group(body);
        section(book, "book", "词书", "切换后立即改变出题范围。下方数字是每本词书的收词量，同一词可以收录在多本词书中。");
        books = new SegmentStrip(act, BOOK_NAMES, new String[]{"—", "—", "—", "—", "—"},
                indexOf(BOOK_IDS, act.book), i -> {
                    act.book = BOOK_IDS[i];
                    act.savePrefs();
                    loadBook();
                });
        book.addView(books);
        book.addView(gap(11));
        scope = text("", 13, Ui.TXT, true);
        book.addView(scope);
        View[] track = Ui.bar(act, 0, Ui.BLUE, Ui.CYAN, 6);
        progress = track[1];
        book.addView(gap(7));
        book.addView(track[0]);
        book.addView(gap(5));
        mastery = text("正在读取进度…", 12, Ui.MUT, false);
        book.addView(mastery);
        book.addView(gap(10));
        divider(book);
        book.addView(gap(6));
        section(book, "layers", "难度", "自适应会根据你的答题表现调整难度。选择“全部”可覆盖各档，也可以指定简单、中等或困难。");
        difficulty = new SegmentStrip(act, DIFF_NAMES, indexOf(DIFF_IDS, act.difficulty), i -> {
            act.difficulty = DIFF_IDS[i];
            act.savePrefs();
            updateScope();
        });
        book.addView(difficulty);

        LinearLayout plan = group(body);
        section(plan, "target", "每日目标", "每日目标用于主页和回顾看板，不限制实际答题数。每档还包含完成一局。");
        int[] questions = {20, 40, 60};
        int[] newWords = {10, 15, 25};
        plan.addView(new SegmentStrip(act, new String[]{"轻松", "标准", "高强度"},
                new String[]{"20 题 · 10 词", "40 题 · 15 词", "60 题 · 25 词"},
                indexOf(questions, prefs.getInt("daily_q", 40)), i ->
                        prefs.edit().putInt("daily_q", questions[i]).putInt("daily_n", newWords[i]).apply()));
        plan.addView(gap(12));
        section(plan, "refresh", "每日复习配额", "远征和无尽中超出配额的到期词会自动顺延。新词、快刷和本局错词巩固不占配额。");
        int[] quotas = {0, 30, 50, 80};
        plan.addView(new SegmentStrip(act, new String[]{"不限", "30 词", "50 词", "80 词"},
                indexOf(quotas, prefs.getInt("review_quota", GameConfig.REVIEW_QUOTA_DEFAULT)),
                i -> prefs.edit().putInt("review_quota", quotas[i]).apply()));
        exam(group(body));
    }

    private void exam(LinearLayout group) {
        toggle(group, "考试倒计时", "在主页查看剩余天数和当前进度", "exam_on", false, this::refreshExam);
        examConfig = column();
        group.addView(examConfig);
        refreshExam();
    }

    private void buildExamControls() {
        divider(examConfig);
        examDate = text("", 14, Ui.TXT, true);
        LinearLayout dateRow = row();
        dateRow.setMinimumHeight(dp(52));
        dateRow.addView(examDate, stretch());
        dateRow.addView(text("设置日期", 14, Ui.BLUE, true));
        Ui.pressable(dateRow);
        dateRow.setOnClickListener(v -> {
            Calendar when = examCalendar(prefs.getString("exam_date", ""));
            if (when == null) when = Calendar.getInstance();
            new DatePickerDialog(act, (picker, y, m, d) -> {
                Calendar date = Calendar.getInstance();
                date.set(y, m, d);
                saveDate(formatDate(date));
            }, when.get(Calendar.YEAR), when.get(Calendar.MONTH), when.get(Calendar.DAY_OF_MONTH)).show();
        });
        examConfig.addView(dateRow);
        examConfig.addView(text("预设日期，可按实际考期修改", 12, Ui.MUT, false));
        examConfig.addView(gap(8));
        LinearLayout choices = row();
        String[] names = {"四级", "六级", "考研"};
        int[][] dates = {{6, 14}, {12, 13}, {12, 21}};
        for (int i = 0; i < names.length; i++) {
            String date = nextOccur(dates[i][0], dates[i][1]);
            LinearLayout item = column();
            item.setGravity(Gravity.CENTER);
            item.setMinimumHeight(dp(54));
            item.setBackground(Ui.card(12, Ui.BG_PILL, 0, 0));
            item.addView(centerText(names[i], 13, Ui.BLUE, true));
            item.addView(centerText(date, 11, Ui.MUT, false));
            Ui.pressable(item);
            item.setOnClickListener(v -> saveDate(date));
            if (i > 0) choices.addView(gap(6));
            choices.addView(item, stretch());
        }
        examConfig.addView(choices);
    }

    private void saveDate(String date) {
        prefs.edit().putString("exam_date", date).apply();
        refreshExam();
    }

    private void refreshExam() {
        boolean enabled = prefs.getBoolean("exam_on", false);
        examConfig.setVisibility(enabled ? VISIBLE : GONE);
        if (!enabled) return;
        if (examDate == null) buildExamControls();
        String date = prefs.getString("exam_date", "");
        examDate.setText(date.isEmpty() ? "未设置日期" : date);
    }

    private static String nextOccur(int month, int day) {
        Calendar now = Calendar.getInstance();
        Calendar c = Calendar.getInstance();
        c.set(now.get(Calendar.YEAR), month - 1, day);
        if (c.get(Calendar.DAY_OF_YEAR) < now.get(Calendar.DAY_OF_YEAR)) c.add(Calendar.YEAR, 1);
        return formatDate(c);
    }

    private static String formatDate(Calendar date) {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(date.getTime());
    }

    public static Calendar examCalendar(String s) {
        if (s == null || s.isEmpty()) return null;
        try {
            SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
            fmt.setLenient(false);
            Calendar c = Calendar.getInstance();
            c.setTime(fmt.parse(s));
            return c;
        } catch (java.text.ParseException invalid) {
            return null;
        }
    }

    private void preferences() {
        LinearLayout play = group(body);
        section(play, "clock", "答题", null);
        toggle(play, "答题倒计时", "关闭后可慢慢想，超时不扣血", "time_limit_on", true, null);
        divider(play);
        toggle(play, "英英释义", "复习时偶尔根据英文释义选单词", "en2en_on", false, null);
        divider(play);
        slider(play, "答题反馈时长", "feedback_hold_ms", 500, 3000, 1000);
        play.addView(text("0.5 到 3 秒，点按可跳过等待。", 12, Ui.MUT, false));

        LinearLayout audio = group(body);
        section(audio, "volume", "声音与触感", null);
        toggle(audio, "打击音效", "命中、暴击、复仇和受击时播放", "sfx", true, null);
        divider(audio);
        slider(audio, "音效音量", "vol_sfx", 0, 100, 85);
        divider(audio);
        toggle(audio, "震动触感", "命中、暴击和受击时震动", "vibrate", true, null);
        divider(audio);
        toggle(audio, "单词发音", "进入新题时自动朗读美式发音", "speak", act.speak,
                () -> act.speak = prefs.getBoolean("speak", true));

        LinearLayout display = group(body);
        section(display, "layers", "界面", null);
        toggle(display, "减少动态效果", "简化页面切换与按压动画", "reduce_motion", false, null);
        divider(display);
        link(display, "edit", "提示框位置", "拖动提示框或按百分比微调", () ->
                act.show(MainActivity.Screen.POSITION_EDITOR));
    }

    /** 整行都可以切换。读屏只报告一个带选中状态的开关。 */
    private void toggle(LinearLayout parent, String title, String note, String key, boolean def, Runnable changed) {
        LinearLayout row = new LinearLayout(act) {
            @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(info);
                info.setClassName(android.widget.Switch.class.getName());
                info.setCheckable(true);
                info.setChecked(prefs.getBoolean(key, def));
            }
        };
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(56));
        row.setContentDescription(title + "，" + note);
        row.setFocusable(true);
        row.setPadding(0, dp(9), 0, dp(9));
        LinearLayout labels = column();
        labels.addView(text(title, 15, Ui.TXT, false));
        labels.addView(gap(3));
        labels.addView(text(note, 12, Ui.MUT, false));
        labels.setPadding(0, 0, dp(10), 0);
        labels.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        row.addView(labels, stretch());
        LinearLayout sw = (LinearLayout) Ui.switchBtn(act, prefs.getBoolean(key, def));
        sw.setClickable(false);
        sw.setFocusable(false);
        sw.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        row.addView(sw);
        Ui.pressable(row);
        row.setOnClickListener(v -> {
            boolean next = !prefs.getBoolean(key, def);
            prefs.edit().putBoolean(key, next).apply();
            Ui.applySwitch(sw, next);
            if (changed != null) changed.run();
        });
        parent.addView(row);
    }

    private void slider(LinearLayout parent, String label, String key, int min, int max, int def) {
        LinearLayout line = row();
        line.setPadding(0, dp(12), 0, 0);
        line.addView(text(label, 15, Ui.TXT, false), stretch());
        int value = Math.min(max, Math.max(min, prefs.getInt(key, def)));
        TextView current = text(formatValue(key, value), 14, Ui.BLUE, true);
        line.addView(current);
        parent.addView(line);
        SeekBar bar = new SeekBar(act);
        bar.setContentDescription(label);
        bar.setMax(max - min);
        bar.setProgress(value - min);
        bar.setProgressTintList(ColorStateList.valueOf(Ui.BLUE));
        bar.setThumbTintList(ColorStateList.valueOf(Ui.BLUE));
        bar.setProgressBackgroundTintList(ColorStateList.valueOf(Ui.LINE));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            private boolean dragging;
            private int shown = -1;
            @Override public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                int units = max == 100 ? progress : (min + progress + 50) / 100;
                if (units != shown) {
                    current.setText(formatValue(key, min + progress));
                    shown = units;
                }
                // 键盘与读屏无拖拽结束事件，需要即时保存。
                if (fromUser && !dragging) prefs.edit().putInt(key, min + progress).apply();
            }
            @Override public void onStartTrackingTouch(SeekBar sb) { dragging = true; }
            @Override public void onStopTrackingTouch(SeekBar sb) {
                dragging = false;
                prefs.edit().putInt(key, min + sb.getProgress()).apply();
            }
        });
        parent.addView(bar, lp(-1, dp(44)));
    }

    private static String formatValue(String key, int value) {
        if ("vol_sfx".equals(key)) return value + "%";
        int tenths = (value + 50) / 100;
        return tenths / 10 + "." + tenths % 10 + " 秒";
    }

    private void records() {
        LinearLayout overview = group(body);
        section(overview, "user", "学习概况", null);
        profile = text("正在读取进度…", 15, Ui.TXT, true);
        dailyText = text("", 13, Ui.MUT, false);
        dailyText.setLineSpacing(dp(5), 1f);
        overview.addView(profile);
        overview.addView(gap(6));
        overview.addView(dailyText);

        LinearLayout destinations = group(body);
        destinations.setPadding(dp(15), dp(5), dp(15), dp(5));
        link(destinations, "chart", "回顾看板", "答题趋势、模式占比与最近战绩",
                () -> act.show(MainActivity.Screen.STATS));
        divider(destinations);
        wrongCount = link(destinations, "book", "错词本", "按错误次数分级复习",
                () -> act.show(MainActivity.Screen.WRONGBOOK));
        divider(destinations);
        badges = link(destinations, "trophy", "成就墙", "查看解锁条件和当前进度",
                () -> act.show(MainActivity.Screen.ACHIEVEMENTS));
        divider(destinations);
        essence = link(destinations, "spark", "词魂祭坛", "用精华升级永久祝福",
                () -> act.show(MainActivity.Screen.ALTAR));

        LinearLayout backup = group(body);
        section(backup, "shield", "备份与恢复", null);
        link(backup, "upload", "导出学习数据", "保存进度、成就和战绩为 JSON 文件", act::launchExport);
        divider(backup);
        link(backup, "download", "恢复学习数据", "从 JSON 备份恢复，会覆盖当前进度", act::launchImport);

        TextView reset = action("清空所有学习进度", false, this::confirmReset);
        reset.setTextColor(Ui.RED);
        reset.setBackground(Ui.glass(16));
        body.addView(gap(20));
        body.addView(reset);
    }

    private void confirmReset() {
        AlertDialog dialog = new AlertDialog.Builder(act)
                .setTitle("清空所有学习进度？")
                .setMessage("等级、经验、词书进度、错词本、成就、词魂和战绩将被清空。精华与已购买的永久祝福将保留。此操作无法撤销。")
                .setNegativeButton("取消", null)
                .setPositiveButton("确认清空", (d, which) -> {
                    bookProgress.clear();
                    write(() -> act.router().dispatch("/progress/reset", "POST", new JSONObject()),
                            result -> {
                                refresh();
                                Toast.makeText(act, "学习进度已清空", Toast.LENGTH_SHORT).show();
                            }, () -> Toast.makeText(act, "清空失败，请重试", Toast.LENGTH_SHORT).show());
                }).show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(Ui.RED);
    }

    private void about() {
        LinearLayout identity = group(body);
        identity.setGravity(Gravity.CENTER_HORIZONTAL);
        identity.addView(gap(8));
        View emblem = Ui.icon(act, "book", 34, Ui.WHITE);
        emblem.setPadding(dp(13), dp(13), dp(13), dp(13));
        emblem.setBackground(Ui.gradient(16, 0xFF379AFF, Ui.CYAN, 45));
        identity.addView(emblem, lp(dp(60), dp(60)));
        identity.addView(gap(10));
        identity.addView(centerText(act.getString(com.guzifeng.worddungeon.R.string.app_name), 22, Ui.TXT, true));
        identity.addView(gap(4));
        identity.addView(centerText("版本 " + BuildConfig.VERSION_NAME, 13, Ui.MUT, false));
        identity.addView(gap(8));
        LinearLayout how = group(body);
        section(how, "sword", "怎么玩", null);
        paragraph(how, "答题攻击", "答对就能攻击敌人。答得越快，伤害越高。留意 n.、v. 和 adj. 等词性提示，可以帮助判断词义。");
        paragraph(how, "保持连击", "连续答对 5 题进入心流，额外获得词魂。连续答错会触发凝神，下一题多 2 秒。");
        paragraph(how, "错词复习", "答错或超时会受到反击，连击清零。错词会按记忆曲线再次出现，也可在错词本集中复习。");
        LinearLayout source = group(body);
        section(source, "book", "词库与学习方式", null);
        about = text("", 13, Ui.MUT, false);
        about.setLineSpacing(dp(5), 1f);
        source.addView(about);
    }

    private void paragraph(LinearLayout parent, String title, String note) {
        parent.addView(text(title, 14, Ui.TXT, true));
        TextView copy = text(note, 13, Ui.MUT, false);
        copy.setLineSpacing(dp(4), 1f);
        copy.setPadding(0, dp(4), 0, dp(12));
        parent.addView(copy);
    }

    /** 有说明的标题整行可点，避免只允许点击小图标。 */
    private void section(LinearLayout parent, String icon, String title, String tip) {
        LinearLayout row = row();
        row.setMinimumHeight(dp(tip == null ? 32 : 44));
        row.addView(Ui.icon(act, icon, 19, Ui.BLUE));
        row.addView(gap(8));
        row.addView(text(title, 16, Ui.TXT, true), stretch());
        if (tip != null) {
            row.addView(Ui.icon(act, "info", 18, Ui.MUT));
            row.setContentDescription(title + "，查看说明");
            Ui.pressable(row);
            row.setOnClickListener(v -> new AlertDialog.Builder(act).setTitle(title)
                    .setMessage(tip).setPositiveButton("知道了", null).show());
        }
        parent.addView(row);
        parent.addView(gap(5));
    }

    private TextView link(LinearLayout parent, String icon, String name, String hint, Runnable tap) {
        LinearLayout row = row();
        row.setPadding(0, dp(13), 0, dp(13));
        row.addView(iconTile(icon, Ui.BLUE));
        row.addView(gap(10));
        LinearLayout copy = column();
        copy.addView(text(name, 15, Ui.TXT, true));
        copy.addView(gap(2));
        copy.addView(text(hint, 12, Ui.MUT, false));
        row.addView(copy, stretch());
        TextView status = text("", 12, Ui.MUT, false);
        status.setPadding(dp(4), 0, dp(3), 0);
        row.addView(status);
        row.addView(Ui.icon(act, "chevron", 16, Ui.MUT));
        Ui.pressable(row);
        row.setOnClickListener(v -> tap.run());
        parent.addView(row);
        return status;
    }

    @Override protected void onDetachedFromWindow() {
        bookProgress.clear();
        super.onDetachedFromWindow();
    }

    public void refresh() {
        if (act.router() != null && bank == null) {
            try { bank = act.router().dispatch("/bank/meta", "GET", null); }
            catch (Exception e) { bank = act.bankMeta; }
        }
        switch (page) {
            case 0:
                books.setIndex(indexOf(BOOK_IDS, act.book), false);
                difficulty.setIndex(indexOf(DIFF_IDS, act.difficulty), false);
                JSONObject counts = bank == null ? null : bank.optJSONObject("counts");
                if (counts != null) {
                    for (int i = 0; i < BOOK_IDS.length; i++) {
                        books.setCaption(i, String.valueOf(counts.optInt(BOOK_IDS[i])));
                    }
                }
                refreshExam();
                loadBook();
                break;
            case 2:
                loadData();
                break;
            case 3:
                String total = bank != null ? String.valueOf(bank.optInt("total")) : "—";
                about.setText("开源 ECDICT 词典，共 " + total + " 词，涵盖高考、四级、六级、考研与计算机学术。\n"
                        + "根据你的答题表现调整难度，结合 SM-2 间隔复习，逐步练习判断、选义、选词和拼写。\n"
                        + "支持五层远征、无尽挑战与高频快刷。学习数据保存在本机。");
                break;
        }
    }

    private void updateScope() {
        int book = indexOf(BOOK_IDS, act.book);
        int diff = indexOf(DIFF_IDS, act.difficulty);
        scope.setText((book < 0 ? "全部词书" : BOOK_NAMES[book]) + "  ·  "
                + (diff < 0 ? act.difficulty : DIFF_NAMES[diff] + "难度"));
    }

    private void loadBook() {
        updateScope();
        String book = act.book;
        if (act.router() == null) return;
        JSONObject cached = bookProgress.get(book);
        if (cached != null) {
            showBook(cached);
            return;
        }
        mastery.setText("正在读取进度…");
        setFraction(progress, 0);
        load(() -> act.router().dispatch("/stats/book", "POST", new JSONObject().put("book", book)), bs -> {
            bookProgress.put(book, bs);
            if (page == 0 && book.equals(act.book)) showBook(bs);
        }, () -> {
            if (page == 0 && book.equals(act.book)) mastery.setText("暂时无法读取进度，请重新进入设置");
        });
    }

    private void showBook(JSONObject stats) {
        int seen = stats.optInt("seen"), total = stats.optInt("total");
        mastery.setText("已学 " + seen + " / " + total + "  ·  已掌握 " + stats.optInt("mastered") + " 词");
        setFraction(progress, total > 0 ? seen / (float) total : 0);
    }

    private void loadData() {
        if (act.router() == null) return;
        load(() -> act.router().dispatch("/stats/daily", "GET", null), stats -> {
            if (page != 2) return;
            int level = stats.optInt("level", 1);
            int stage = GameConfig.titleStage(level);
            profile.setText(GameConfig.TITLE_NAMES[stage] + "  ·  Lv." + level + "  ·  "
                    + stats.optInt("xp") + " / " + stats.optInt("xp_needed", 120) + " XP");
            JSONObject day = stats.optJSONObject("daily");
            if (day == null) day = new JSONObject();
            dailyText.setText("连续打卡 " + stats.optInt("streak") + " 天  ·  能力值 θ "
                    + String.format(Locale.US, "%.2f", stats.optDouble("theta", 1.5)) + "\n"
                    + "答题 " + day.optInt("questions") + "/" + day.optInt("questions_goal", 40)
                    + "  ·  新学 " + day.optInt("new_words") + "/" + day.optInt("new_words_goal", 15)
                    + "  ·  对局 " + day.optInt("run") + "/" + day.optInt("run_goal", 1) + "\n"
                    + "今日到期  ·  学习中 " + stats.optInt("due_learning") + " 词  ·  已毕业 "
                    + stats.optInt("due_graduated") + " 词");
            wrongCount.setText(stats.optInt("wrong_total") + " 词");
            JSONArray ach = stats.optJSONArray("ach");
            badges.setText((ach == null ? 0 : ach.length()) + "/" + AchievementsView.ACH_DEFS.length);
            essence.setText(stats.optInt("essence") + " 精华");
        }, () -> {
            if (page == 2) profile.setText("进度读取失败，请重新打开数据页");
        });
    }

    private static int indexOf(String[] ids, String value) {
        for (int i = 0; i < ids.length; i++) if (ids[i].equals(value)) return i;
        return -1;
    }

    private static int indexOf(int[] values, int value) {
        for (int i = 0; i < values.length; i++) if (values[i] == value) return i;
        return -1;
    }
}
