package com.guzifeng.worddungeon.ui;

import android.app.Dialog;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.guzifeng.worddungeon.App;
import com.guzifeng.worddungeon.MainActivity;
import com.guzifeng.worddungeon.core.GameConfig;
import com.guzifeng.worddungeon.core.WordBank;
import com.guzifeng.worddungeon.core.WordEntry;
import com.guzifeng.worddungeon.server.BackendRouter;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** 本局战报。词汇回顾可滚动，退出和再战操作固定在底部。 */
public class ResultView extends FrameLayout {
    private final MainActivity act;
    private final LinearLayout shell;
    private final ScrollView scroll;
    private final TextView home, again;
    private static final PathInterpolator POP = new PathInterpolator(.17f, .93f, .29f, 1.35f);
    private ImageView badge, rewardsArrow, gift;
    private GoalDial gauge;
    private TextView headline, subhead, answers, comboValue, lastLabel, lastValue;
    private TextView essence, souls, streak, level, xp, gain;
    private LinearLayout summaryPanel, rewardsPanel, rewardDetails;
    private View xpFill, wordPanel, wordGap;
    private WordGroup learned, missed;
    private int badgeState = -1;
    private int runNumber;
    private RewardFlash titleFlash, rewardsFlash;
    private boolean pendingSummary, pendingRewards;
    private float accuracyFill;

    public ResultView(Context c) {
        super(c);
        act = (MainActivity) c;

        shell = column();
        addView(shell, new LayoutParams(-1, -1));
        scroll = new ScrollView(c);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout body = column();
        body.setPadding(0, dp(16), 0, dp(6));
        summaryPanel = summary();
        body.addView(summaryPanel);
        body.addView(spacer(12));
        rewardsPanel = rewards();
        body.addView(rewardsPanel);
        wordPanel = words();
        LinearLayout.LayoutParams wordParams = new LinearLayout.LayoutParams(-1, -2);
        wordParams.topMargin = dp(12);
        body.addView(wordPanel, wordParams);
        scroll.addView(body);
        shell.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout controls = row();
        controls.setPadding(0, dp(8), 0, dp(14));
        home = Ui.button(c, "返回主页", Ui.CARD, Ui.CYAN, true);
        Ui.navigationButton(home);
        home.setOnClickListener(v -> act.show(MainActivity.Screen.HOME));
        controls.addView(home, share());
        controls.addView(spacer(10));
        again = Ui.button(c, "再来一局", Ui.BLUE, Ui.WHITE, true);
        Ui.navigationButton(again);
        again.setOnClickListener(v -> act.show(MainActivity.Screen.BATTLE));
        controls.addView(again, share());
        shell.addView(controls);
        applyInsets();
    }

    private void applyInsets() {
        int side = Math.max(16, (getResources().getConfiguration().screenWidthDp - 580) / 2);
        shell.setPadding(dp(side), 0, dp(side), 0);
    }

    @Override protected void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        applyInsets();
        updatePreview();
    }

    public void onFinish(boolean win, String mode, int layer, int wrong, int combo,
                         int questions, int correct, int maxCombo, int kills) {
        int run = ++runNumber;
        int souls = act.souls;
        int cards = act.runCards;
        scroll.scrollTo(0, 0);
        boolean endless = "endless".equals(mode);
        int accuracy = questions > 0 ? Math.round(correct * 100f / questions) : 0;
        bindSummary(win, mode, layer, questions, accuracy, maxCombo, kills);
        resetRewards();
        learned.bind(act.runNewWords);
        missed.bind(act.runWrongWords);
        boolean hasNew = !act.runNewWords.isEmpty(), hasMissed = !act.runWrongWords.isEmpty();
        wordPanel.setVisibility(hasNew || hasMissed ? VISIBLE : GONE);
        wordGap.setVisibility(hasNew && hasMissed ? VISIBLE : GONE);
        again.setText(endless ? "再战深渊" : win ? "再来一局" : "再战一局");
        if (win) Ui.vibrate(act, new long[]{0, 60, 50, 90, 60, 120});
        Sfx.play(act, win ? Sfx.WIN : Sfx.FAIL);

        // 使用本局快照结算，避免快速再战后读到下一局词魂和选卡数。
        App.DATA.execute(() -> {
            try {
                JSONObject before;
                try {
                    before = act.router().dispatch("/stats/daily", "GET", null);
                } catch (Exception unavailable) {
                    before = null;
                }
                JSONObject data = new JSONObject()
                        .put("mode", mode).put("layer", layer).put("win", win)
                        .put("max_combo", maxCombo).put("correct", correct).put("questions", questions)
                        .put("wrong", wrong).put("kills", kills).put("souls", souls).put("cards", cards);
                JSONObject result = act.router().dispatch("/progress/finish", "POST", data);
                String unlocked = newAchievements(before, result);
                act.main().post(() -> {
                    if (run != runNumber || act.isDestroyed()) return;
                    showRewards(result);
                    if (act.screen() != MainActivity.Screen.RESULT) return;
                    boolean saint = result.optBoolean("saint_triggered");
                    if (saint) new SaintAwakeningView(act).play(act.root());
                    if (!unlocked.isEmpty()) TopToast.success(act, "解锁成就 · " + unlocked);
                    if (saint || !unlocked.isEmpty()) Sfx.play(act, Sfx.EPIC);
                });
            } catch (Exception failed) {
                act.main().post(() -> {
                    if (run != runNumber || act.isDestroyed()) return;
                    level.setText("本局结算失败");
                    xp.setText("");
                    if (act.screen() == MainActivity.Screen.RESULT) {
                        setRewardsExpanded(true, false);
                        TopToast.error(act, "结算失败，请在学习统计中核对本局记录");
                    }
                });
            }
        });
    }

    /** 后端可能直接返回新成就，也可能只返回全量。快照缺失时不能把全部成就当成新解锁。 */
    private static String newAchievements(JSONObject before, JSONObject result) {
        JSONArray ids = result.optJSONArray("new_ach");
        Set<String> known = new HashSet<>();
        if (ids == null) {
            JSONArray previous = before == null ? null : before.optJSONArray("ach");
            if (previous == null) return "";
            for (int i = 0; i < previous.length(); i++) known.add(previous.optString(i));
            ids = result.optJSONArray("ach");
        }
        StringBuilder names = new StringBuilder();
        for (int i = 0; ids != null && i < ids.length(); i++) {
            String key = ids.optString(i);
            if (key.isEmpty() || !known.add(key)) continue;
            if (names.length() > 0) names.append("、");
            names.append(MainActivity.achName(key));
        }
        return names.toString();
    }

    private LinearLayout summary() {
        LinearLayout panel = panel();
        LinearLayout top = row();
        top.setClipChildren(false);
        badge = new ImageView(act);
        badge.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        badge.setScaleType(ImageView.ScaleType.CENTER);
        top.addView(badge, dp(52), dp(52));
        top.addView(spacer(13));
        LinearLayout copy = column();
        headline = Ui.text(act, "", 24, Ui.TXT, true);
        subhead = Ui.text(act, "", 13, Ui.MUT, false);
        copy.addView(headline);
        copy.addView(spacer(2));
        copy.addView(subhead);
        top.addView(copy, share());
        panel.addView(top);
        divider(panel);

        LinearLayout performance = row();
        gauge = new GoalDial(act, "正确率", Ui.BLUE);
        performance.addView(gauge, dp(96), dp(96));
        performance.addView(spacer(20));
        LinearLayout rows = column();
        answers = stat(rows, Ui.text(act, "答题数", 13, Ui.MUT, false));
        comboValue = stat(rows, Ui.text(act, "最高连击", 13, Ui.MUT, false));
        lastLabel = Ui.text(act, "", 13, Ui.MUT, false);
        lastValue = stat(rows, lastLabel);
        performance.addView(rows, share());
        panel.addView(performance);
        return panel;
    }

    private TextView stat(LinearLayout parent, TextView title) {
        LinearLayout line = row();
        line.setMinimumHeight(dp(30));
        line.addView(title, share());
        TextView value = Ui.text(act, "", 17, Ui.TXT, true);
        line.addView(value);
        parent.addView(line);
        return value;
    }

    private void bindSummary(boolean win, String mode, int layer, int questions,
                             int accuracy, int maxCombo, int kills) {
        boolean endless = "endless".equals(mode);
        String heading, note;
        if (endless) {
            heading = "无尽挑战";
            note = "抵达第 " + layer + " 层" + (layer > act.lastBest ? "，刷新个人纪录" : "");
        } else if ("quick".equals(mode)) {
            heading = win ? "快刷完成" : "快刷中断";
            note = "本轮快刷了 " + questions + " 题";
        } else {
            heading = win ? "远征通关" : "远征未通关";
            note = win ? "击败深渊领主，完成 " + GameConfig.LAYER_COUNT + " 层远征"
                    : "抵达第 " + layer + " 层，击败 " + kills + " 个敌人";
        }
        int state = win ? 1 : 0;
        if (state != badgeState) {
            badgeState = state;
            summaryPanel.setBackground(win ? Ui.gradient(22, 0xfffffaeb, 0xf6ffffff, 45) : Ui.glass(22));
            badge.setImageDrawable(new Symbol(win ? "trophy" : "shield", dp(28), win ? Ui.GOLD : Ui.CYAN));
            badge.setBackground(win ? Ui.gradient(18, 0xfffff2ce, 0xffffd581, 45)
                    : Ui.gradient(18, 0xffddf1ff, 0xffbfdcff, 45));
        }
        headline.setText(heading);
        subhead.setText(note);
        gauge.setPercent(accuracy);
        accuracyFill = accuracy / 100f;
        pendingSummary = Ui.motion(act);
        // 数字从首帧起就是真实结果，只有圆环和徽章做短暂入场。
        gauge.setProgress(pendingSummary && !isAttachedToWindow() ? 0 : accuracyFill);
        answers.setText(String.valueOf(questions));
        comboValue.setText(String.valueOf(maxCombo));
        lastLabel.setText(endless ? "击败敌人" : "新学词");
        lastValue.setText(String.valueOf(endless ? kills : act.runNewWords.size()));
    }

    private LinearLayout rewards() {
        LinearLayout panel = panel();
        panel.setPadding(dp(17), dp(3), dp(17), dp(3));
        LinearLayout toggle = row();
        toggle.setMinimumHeight(dp(50));
        gift = Ui.icon(act, "gift", 21, Ui.CYAN);
        toggle.addView(gift);
        toggle.addView(spacer(9));
        toggle.addView(Ui.text(act, "本局收获", 16, Ui.TXT, true), share());
        gain = Ui.text(act, "", 14, Ui.GOLD, true);
        gain.setPadding(0, 0, dp(8), 0);
        toggle.addView(gain);
        rewardsArrow = Ui.icon(act, "chevron", 17, Ui.MUT);
        toggle.addView(rewardsArrow);
        Ui.navigationButton(toggle);
        toggle.setOnClickListener(v -> setRewardsExpanded(rewardDetails.getVisibility() != VISIBLE, true));
        panel.addView(toggle);

        rewardDetails = column();
        rewardDetails.setPadding(0, dp(4), 0, dp(14));
        LinearLayout values = row();
        essence = reward(values, "spark", "精华", "—", Ui.GOLD);
        souls = reward(values, "layers", "词魂", "—", Ui.CYAN);
        streak = reward(values, "flame", "连续打卡", "—", Ui.ORANGE);
        rewardDetails.addView(values);
        divider(rewardDetails);
        LinearLayout player = row();
        level = Ui.text(act, "正在结算…", 13, Ui.TXT, true);
        xp = Ui.text(act, "", 12, Ui.MUT, false);
        player.addView(level, share());
        player.addView(xp);
        rewardDetails.addView(player);
        rewardDetails.addView(spacer(7));
        View[] progress = Ui.bar(act, 0f, Ui.BLUE, 0xff48a3ff, 6);
        xpFill = progress[1];
        rewardDetails.addView(progress[0]);
        panel.addView(rewardDetails);
        setRewardsExpanded(false, false);
        return panel;
    }

    private void resetRewards() {
        gain.setText("");
        setRewardsExpanded(false, false);
        essence.setText("—");
        souls.setText("+" + act.soulsGained);
        streak.setText("—");
        level.setText("正在结算…");
        xp.setText("");
        setExperience(0, 1);
    }

    private void setRewardsExpanded(boolean show, boolean animate) {
        boolean motion = animate && Ui.motion(act);
        cancelRewardMotion();
        gift.setColorFilter(show ? Ui.GOLD : Ui.CYAN);
        float rotation = show ? -90 : 90;
        View toggle = (View) rewardsArrow.getParent();
        toggle.setContentDescription(show ? "收起本局收获" : "展开本局收获");
        rewardsArrow.animate().cancel();
        if (motion) {
            rewardsArrow.animate().rotation(rotation).setDuration(145).setInterpolator(Ui.EASE).start();
        } else {
            rewardsArrow.setRotation(rotation);
        }
        rewardDetails.setVisibility(show ? VISIBLE : GONE);
        updatePreview();
        pendingRewards = motion && show;
        if (pendingRewards) {
            rewardDetails.setAlpha(.80f);
            rewardDetails.setTranslationY(-dp(4));
            rewardDetails.animate().alpha(1).translationY(0).setDuration(135).setInterpolator(Ui.EASE).start();
        }
    }

    private TextView reward(LinearLayout parent, String icon, String title, String value, int color) {
        LinearLayout cell = column();
        LinearLayout top = row();
        top.setGravity(Gravity.CENTER);
        Configuration cfg = getResources().getConfiguration();
        if (cfg.screenWidthDp >= 72 + 225 * cfg.fontScale) {
            top.addView(Ui.icon(act, icon, 16, color));
            top.addView(spacer(4));
        }
        top.addView(centered(title, 12, Ui.MUT, false));
        cell.addView(top);
        cell.addView(spacer(3));
        TextView number = centered(value, 18, color, true);
        cell.setClipChildren(false);
        cell.addView(number);
        parent.addView(cell, share());
        return number;
    }

    private void updatePreview() {
        Configuration cfg = getResources().getConfiguration();
        boolean fits = cfg.screenWidthDp >= 92 + 180 * cfg.fontScale;
        boolean preview = fits && gain.length() > 0 && rewardDetails.getVisibility() != VISIBLE;
        gain.setVisibility(preview ? VISIBLE : GONE);
    }

    private void showRewards(JSONObject result) {
        int earned = result.optInt("essence_gained");
        essence.setText("+" + earned);
        gain.setText(earned > 0 ? "精华 +" + earned : "");
        updatePreview();
        if (gain.isShown() && Ui.motion(act)) pop(gain, .82f, -3, 0);
        streak.setText(result.optInt("streak") + " 天");
        int lv = Math.max(1, result.optInt("level", 1));
        int current = result.optInt("xp");
        int required = BackendRouter.XP_BASE * lv;
        level.setText(GameConfig.TITLE_NAMES[GameConfig.titleStage(lv)] + "  Lv." + lv);
        xp.setText(current + " / " + required + " XP");
        setExperience(current, required);
        if (rewardDetails.isShown() && !pendingRewards && Ui.motion(act)) {
            pop(essence, .88f, 0, 0);
            pop(streak, .88f, 0, 12);
            animateExperience();
        }
    }

    private void setExperience(int current, int required) {
        LinearLayout.LayoutParams fill = (LinearLayout.LayoutParams) xpFill.getLayoutParams();
        fill.weight = Math.max(0, Math.min(1, current / (float) required));
        xpFill.setLayoutParams(fill);
    }

    private View words() {
        LinearLayout panel = panel();
        learned = new WordGroup(panel, false);
        wordGap = spacer(9);
        panel.addView(wordGap);
        missed = new WordGroup(panel, true);
        return panel;
    }

    private final class WordGroup {
        private final TextView title;
        private final LinearLayout heading;
        private final WordStrip strip;
        private final boolean wrong;

        WordGroup(LinearLayout parent, boolean wrong) {
            this.wrong = wrong;
            heading = row();
            title = Ui.text(act, "", 16, Ui.TXT, true);
            heading.addView(title, share());
            if (wrong) {
                TextView open = Ui.button(act, "去错词本复习", 0, Ui.CYAN, false);
                open.setPadding(dp(6), 0, 0, 0);
                open.setOnClickListener(v -> act.show(MainActivity.Screen.WRONGBOOK));
                heading.addView(open);
            } else {
                heading.setPadding(0, 0, 0, dp(7));
            }
            parent.addView(heading);
            strip = new WordStrip(wrong);
            parent.addView(strip);
        }

        void bind(List<String> words) {
            boolean any = !words.isEmpty();
            title.setText((wrong ? "待复习  " : "本局新学  ") + words.size());
            heading.setVisibility(any ? VISIBLE : GONE);
            strip.setVisibility(any ? VISIBLE : GONE);
            strip.bind(words);
        }
    }

    /** 首屏复用一批词条控件，长局滑到末端时再追加。新一局释放多余控件。 */
    private final class WordStrip extends HorizontalScrollView {
        private static final int BATCH = 12;
        private final LinearLayout items;
        private final List<String> words = new ArrayList<>();
        private final boolean wrong;
        private int shown;

        WordStrip(boolean wrong) {
            super(act);
            this.wrong = wrong;
            setHorizontalScrollBarEnabled(false);
            items = row();
            addView(items);
        }

        void bind(List<String> source) {
            words.clear();
            scrollTo(0, 0);
            words.addAll(source);
            shown = 0;
            int count = items.getChildCount();
            if (count > BATCH) items.removeViews(BATCH, count - BATCH);
            appendBatch();
            for (int i = shown; i < items.getChildCount(); i++) items.getChildAt(i).setVisibility(GONE);
        }

        @Override protected void onScrollChanged(int l, int t, int oldL, int oldT) {
            super.onScrollChanged(l, t, oldL, oldT);
            if (items != null && shown < words.size()
                    && l + getWidth() + dp(160) > items.getWidth()) appendBatch();
        }

        private void appendBatch() {
            int end = Math.min(shown + BATCH, words.size());
            while (shown < end) {
                TextView chip = (TextView) items.getChildAt(shown);
                if (chip == null) chip = createChip();
                chip.setVisibility(VISIBLE);
                chip.setText(words.get(shown++));
            }
        }

        private TextView createChip() {
            TextView chip = Ui.text(act, "", 14, wrong ? Ui.RED : Ui.CYAN, true);
            chip.setSingleLine();
            chip.setMinHeight(dp(44));
            chip.setMinWidth(dp(44));
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(dp(13), dp(6), dp(13), dp(6));
            chip.setBackground(Ui.card(13, wrong ? 0xffffebef : Ui.CARD2, 0, 0));
            Ui.pressable(chip);
            chip.setOnClickListener(v -> lookup(((TextView) v).getText().toString()));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, -2);
            if (shown > 0) params.leftMargin = dp(7);
            items.addView(chip, params);
            return chip;
        }
    }

    private void lookup(String word) {
        WordEntry entry = WordBank.get().entry(word);
        String meaning = "";
        if (entry != null) {
            String translated = act.book == null || "all".equals(act.book) ? entry.m : entry.effM(act.book);
            String pos = entry.p == null ? "" : entry.p.trim();
            meaning = (pos.isEmpty() ? "" : pos + "　") + (translated == null ? "" : translated);
        }
        showWordDialog(act, word, meaning);
    }

    /** 错词本和结算页共用。长释义可滚动，关闭、点击空白处或系统返回均可退出。 */
    static void showWordDialog(Context c, String word, String meaning) {
        Dialog dialog = new Dialog(c);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        ScrollView scroll = new ScrollView(c);
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(Ui.card(24, Ui.WHITE, 0, 0));
        int pad = Ui.dp(c, 20);
        box.setPadding(pad, Ui.dp(c, 13), pad, Ui.dp(c, 24));
        LinearLayout heading = new LinearLayout(c);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = Ui.text(c, word, 23, Ui.TXT, true);
        heading.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        heading.addView(Ui.spacer(c, 8));
        ImageView close = Ui.icon(c, "close", 18, Ui.MUT);
        close.setScaleType(ImageView.ScaleType.CENTER);
        close.setBackground(Ui.pill(Ui.BG_PILL, 0));
        close.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        close.setContentDescription("关闭");
        Ui.pressable(close);
        close.setOnClickListener(v -> dialog.dismiss());
        int side = Ui.dp(c, 44);
        heading.addView(close, side, side);
        box.addView(heading);
        box.addView(Ui.spacer(c, 9));
        String content = meaning == null || meaning.trim().isEmpty() ? "词库中暂无释义" : meaning;
        TextView definition = Ui.text(c, content, 16, Ui.TXT, false);
        definition.setLineSpacing(Ui.dp(c, 3), 1f);
        definition.setTextIsSelectable(true);
        box.addView(definition);
        scroll.addView(box);
        dialog.setContentView(scroll);
        dialog.setCanceledOnTouchOutside(true);
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setDimAmount(.24f);
            window.setWindowAnimations(0);
        }
        dialog.show();
        if (Ui.motion(c)) {
            scroll.setAlpha(.74f);
            scroll.animate().alpha(1).setDuration(130).setInterpolator(Ui.EASE).start();
        }
        if (window != null) {
            int width = c.getResources().getConfiguration().screenWidthDp;
            window.setLayout(Ui.dp(c, Math.min(480, width - 36)), LayoutParams.WRAP_CONTENT);
        }
    }

    private LinearLayout column() {
        LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        return box;
    }

    private LinearLayout row() {
        LinearLayout box = new LinearLayout(act);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setBaselineAligned(false);
        return box;
    }

    private LinearLayout panel() {
        LinearLayout box = column();
        box.setBackground(Ui.glass(22));
        box.setPadding(dp(17), dp(16), dp(17), dp(16));
        return box;
    }

    private TextView centered(String name, float size, int color, boolean bold) {
        TextView text = Ui.text(act, name, size, color, bold);
        text.setGravity(Gravity.CENTER);
        return text;
    }

    private void divider(LinearLayout parent) {
        View line = new View(act);
        line.setBackgroundColor(Ui.LINE);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, 1);
        params.topMargin = params.bottomMargin = dp(14);
        parent.addView(line, params);
    }

    private int dp(float v) { return Ui.dp(act, v); }
    private View spacer(int size) { return Ui.spacer(act, size); }
    private LinearLayout.LayoutParams share() { return new LinearLayout.LayoutParams(0, -2, 1); }

    @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        // 此时徽章位置已知。返回本局错词回顾时不重新庆祝，也不等待动画才能操作。
        if (pendingSummary) {
            pendingSummary = false;
            gauge.setProgress(accuracyFill);
            if (Ui.motion(act)) {
                if (titleFlash != null) titleFlash.cancel();
                if (badgeState == 1) titleFlash = RewardFlash.shine(summaryPanel, badge, 0xffdc800e, 8);
                pop(badge, .76f, badgeState == 1 ? -13 : -4, 0);
            }
        }
        if (pendingRewards) {
            pendingRewards = false;
            if (!Ui.motion(act)) return;
            rewardsFlash = RewardFlash.shine(rewardsPanel, gift, 0xffde8612, 5);
            pop(gift, .78f, -12, 0);
            pop(essence, .84f, 0, 0);
            pop(souls, .84f, 0, 13);
            pop(streak, .84f, 0, 26);
            animateExperience();
        }
    }

    private void animateExperience() {
        xpFill.animate().cancel();
        xpFill.setPivotX(0);
        xpFill.setScaleX(.12f);
        xpFill.animate().scaleX(1).setDuration(155).setInterpolator(Ui.EASE).start();
    }

    private static void pop(View v, float scale, float tilt, long delay) {
        v.animate().cancel();
        v.setScaleX(scale);
        v.setScaleY(scale);
        v.setRotation(tilt);
        v.animate().scaleX(1).scaleY(1).rotation(0).setStartDelay(delay)
                .setDuration(155).setInterpolator(POP).start();
    }

    private static void resetPose(View v) {
        v.animate().cancel();
        v.setPressed(false);
        v.setAlpha(1);
        v.setScaleX(1);
        v.setScaleY(1);
        v.setRotation(0);
    }

    private void cancelRewardMotion() {
        pendingRewards = false;
        if (rewardsFlash != null) {
            rewardsFlash.cancel();
            rewardsFlash = null;
        }
        rewardDetails.animate().cancel();
        rewardDetails.setAlpha(1);
        rewardDetails.setTranslationY(0);
        resetPose(gift);
        resetPose(gain);
        resetPose(essence);
        resetPose(souls);
        resetPose(streak);
        resetPose(xpFill);
    }

    @Override protected void onDetachedFromWindow() {
        if (titleFlash != null) {
            titleFlash.cancel();
            titleFlash = null;
        }
        resetPose(badge);
        resetPose(home);
        resetPose(again);
        resetPose((View) rewardsArrow.getParent());
        cancelRewardMotion();
        rewardsArrow.animate().cancel();
        rewardsArrow.setRotation(rewardDetails.getVisibility() == VISIBLE ? -90 : 90);
        super.onDetachedFromWindow();
    }
}
