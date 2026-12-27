package com.guzifeng.worddungeon.ui;

import android.animation.ValueAnimator;
import android.app.Dialog;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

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
import java.util.Random;
import java.util.Set;

/** 本局战报。词汇回顾可滚动，退出和再战操作固定在底部。 */
public class ResultView extends FrameLayout {
    private final MainActivity act;
    private final LinearLayout shell, body;
    private final ScrollView scroll;
    private final TextView again;
    private TextView essence, streak, level, xp;
    private View xpFill;
    private int runNumber;
    private final Runnable celebrate = this::showConfetti;

    public ResultView(Context c) {
        super(c);
        act = (MainActivity) c;
        setBackground(new AmbientBackground());

        shell = column();
        addView(shell, new LayoutParams(-1, -1));
        scroll = new ScrollView(c);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        body = column();
        body.setPadding(0, dp(16), 0, dp(6));
        scroll.addView(body);
        shell.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout controls = row();
        controls.setPadding(0, dp(8), 0, dp(14));
        TextView home = Ui.button(c, "返回主页", Ui.CARD, Ui.CYAN, true);
        home.setOnClickListener(v -> act.show(MainActivity.Screen.HOME));
        controls.addView(home, share());
        controls.addView(spacer(10));
        again = Ui.button(c, "再来一局", Ui.BLUE, Ui.WHITE, true);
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
    }

    public void onFinish(boolean win, String mode, int layer, int wrong, int combo,
                         int questions, int correct, int maxCombo, int kills) {
        int run = ++runNumber;
        int souls = act.souls;
        int cards = act.runCards;
        body.removeAllViews();
        scroll.scrollTo(0, 0);
        boolean endless = "endless".equals(mode);
        int accuracy = questions > 0 ? Math.round(correct * 100f / questions) : 0;
        body.addView(summary(win, mode, layer, questions, accuracy, maxCombo, kills));
        body.addView(spacer(12));
        body.addView(rewards(act.soulsGained));
        body.addView(spacer(12));
        body.addView(words());
        again.setText(endless ? "再战深渊" : win ? "再来一局" : "再战一局");
        if (win) {
            Ui.vibrate(act, new long[]{0, 60, 50, 90, 60, 120});
            if (Ui.motion(act)) postDelayed(celebrate, 260);
        }
        Sfx.play(act, win ? Sfx.WIN : Sfx.FAIL);

        // 使用本局快照结算，避免快速再战后读到下一局词魂和选卡数。
        new Thread(() -> {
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
                        TopToast.error(act, "结算失败，请在学习统计中核对本局记录");
                    }
                });
            }
        }, "wd-finish-run").start();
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

    private LinearLayout summary(boolean win, String mode, int layer, int questions,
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
                    : "抵达第 " + layer + " 层，已记录本局进度";
        }
        LinearLayout panel = panel();
        LinearLayout top = row();
        ImageView icon = Ui.icon(act, win ? "trophy" : "shield", 28, win ? Ui.GOLD : Ui.CYAN);
        icon.setScaleType(ImageView.ScaleType.CENTER);
        icon.setBackground(win ? Ui.gradient(18, 0xfffff2ce, 0xffffd581, 45)
                : Ui.gradient(18, 0xffddf1ff, 0xffbfdcff, 45));
        top.addView(icon, dp(52), dp(52));
        top.addView(spacer(13));
        LinearLayout copy = column();
        copy.addView(Ui.text(act, heading, 24, Ui.TXT, true));
        copy.addView(spacer(2));
        copy.addView(Ui.text(act, note, 13, Ui.MUT, false));
        top.addView(copy, share());
        panel.addView(top);
        divider(panel);

        LinearLayout performance = row();
        GoalDial gauge = new GoalDial(act, Ui.BLUE);
        LinearLayout label = column();
        label.addView(centered(accuracy + "%", 21, Ui.TXT, true));
        label.addView(centered("正确率", 12, Ui.MUT, false));
        gauge.addView(label, new LayoutParams(-2, -2, Gravity.CENTER));
        gauge.post(() -> gauge.setProgress(accuracy / 100f));
        performance.addView(gauge, dp(96), dp(96));
        performance.addView(spacer(20));
        LinearLayout rows = column();
        rows.addView(stat("答题数", questions));
        rows.addView(stat("最高连击", maxCombo));
        rows.addView(endless ? stat("击败敌人", kills) : stat("新学词", act.runNewWords.size()));
        performance.addView(rows, share());
        panel.addView(performance);
        return panel;
    }

    private View stat(String title, int value) {
        LinearLayout line = row();
        line.setMinimumHeight(dp(30));
        line.addView(Ui.text(act, title, 13, Ui.MUT, false), share());
        line.addView(Ui.text(act, String.valueOf(value), 17, Ui.TXT, true));
        return line;
    }

    private View rewards(int soulsGained) {
        LinearLayout panel = panel();
        panel.addView(Ui.text(act, "本局收获", 16, Ui.TXT, true));
        panel.addView(spacer(9));
        LinearLayout values = row();
        essence = reward(values, "spark", "精华", "—", Ui.GOLD);
        reward(values, "layers", "词魂", "+" + soulsGained, Ui.CYAN);
        streak = reward(values, "flame", "连续打卡", "—", Ui.ORANGE);
        panel.addView(values);
        divider(panel);
        LinearLayout player = row();
        level = Ui.text(act, "正在结算…", 13, Ui.TXT, true);
        xp = Ui.text(act, "", 12, Ui.MUT, false);
        player.addView(level, share());
        player.addView(xp);
        panel.addView(player);
        panel.addView(spacer(7));
        View[] progress = Ui.bar(act, 0f, Ui.BLUE, 0xff48a3ff, 6);
        xpFill = progress[1];
        panel.addView(progress[0]);
        return panel;
    }

    private TextView reward(LinearLayout parent, String icon, String title, String value, int color) {
        LinearLayout cell = column();
        LinearLayout top = row();
        top.setGravity(Gravity.CENTER);
        top.addView(Ui.icon(act, icon, 16, color));
        top.addView(spacer(4));
        top.addView(Ui.text(act, title, 12, Ui.MUT, false));
        cell.addView(top);
        cell.addView(spacer(3));
        TextView number = centered(value, 18, color, true);
        cell.addView(number);
        parent.addView(cell, share());
        return number;
    }

    private void showRewards(JSONObject result) {
        essence.setText("+" + result.optInt("essence_gained"));
        streak.setText(result.optInt("streak") + " 天");
        int lv = Math.max(1, result.optInt("level", 1));
        int current = result.optInt("xp");
        int required = BackendRouter.XP_BASE * lv;
        level.setText(GameConfig.TITLE_NAMES[GameConfig.titleStage(lv)] + "  Lv." + lv);
        xp.setText(current + " / " + required + " XP");
        LinearLayout.LayoutParams fill = (LinearLayout.LayoutParams) xpFill.getLayoutParams();
        fill.weight = Math.max(0, Math.min(1, current / (float) required));
        xpFill.setLayoutParams(fill);
    }

    private View words() {
        LinearLayout panel = panel();
        panel.addView(Ui.text(act, "本局新学  " + act.runNewWords.size(), 16, Ui.TXT, true));
        panel.addView(spacer(7));
        panel.addView(chips(act.runNewWords, false));
        panel.addView(spacer(9));
        LinearLayout heading = row();
        heading.addView(Ui.text(act, "待复习  " + act.runWrongWords.size(), 16, Ui.TXT, true), share());
        if (!act.runWrongWords.isEmpty()) {
            TextView open = Ui.button(act, "去错词本复习", 0, Ui.CYAN, false);
            open.setPadding(dp(6), 0, 0, 0);
            open.setOnClickListener(v -> act.show(MainActivity.Screen.WRONGBOOK));
            heading.addView(open);
        } else {
            heading.setPadding(0, dp(4), 0, dp(7));
        }
        panel.addView(heading);
        panel.addView(chips(act.runWrongWords, true));
        return panel;
    }

    private View chips(List<String> source, boolean wrong) {
        if (source.isEmpty()) {
            return Ui.text(act, wrong ? "本局没有错词" : "本局没有新词", 13, Ui.MUT, false);
        }
        return new WordStrip(source, wrong);
    }

    /** 保留全部词条。长局只构造首批可见词，向右滑到末端时再追加一屏。 */
    private final class WordStrip extends HorizontalScrollView {
        private final LinearLayout items;
        private final List<String> words;
        private final boolean wrong;

        WordStrip(List<String> source, boolean wrong) {
            super(act);
            this.wrong = wrong;
            words = new ArrayList<>(source);
            setHorizontalScrollBarEnabled(false);
            items = row();
            addView(items);
            appendBatch();
        }

        @Override protected void onScrollChanged(int l, int t, int oldL, int oldT) {
            super.onScrollChanged(l, t, oldL, oldT);
            if (items != null && items.getChildCount() < words.size()
                    && l + getWidth() + dp(160) > items.getWidth()) appendBatch();
        }

        private void appendBatch() {
            int first = items.getChildCount();
            for (int i = first; i < Math.min(first + 14, words.size()); i++) {
                String word = words.get(i);
                TextView chip = Ui.text(act, word, 14, wrong ? Ui.RED : Ui.CYAN, true);
                chip.setSingleLine();
                chip.setMinHeight(dp(44));
                chip.setMinWidth(dp(44));
                chip.setGravity(Gravity.CENTER);
                chip.setPadding(dp(13), dp(6), dp(13), dp(6));
                chip.setBackground(Ui.card(13, wrong ? 0xffffebef : Ui.CARD2, 0, 0));
                Ui.pressable(chip);
                chip.setOnClickListener(v -> lookup(word));
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, -2);
                if (i > 0) params.leftMargin = dp(7);
                items.addView(chip, params);
            }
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
            if (!Ui.motion(c)) window.setWindowAnimations(0);
        }
        dialog.show();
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

    private void showConfetti() {
        if (!isAttachedToWindow() || !Ui.motion(act)) return;
        Confetti layer = new Confetti(act);
        addView(layer, new LayoutParams(-1, -1));
        layer.play();
    }

    @Override protected void onDetachedFromWindow() {
        removeCallbacks(celebrate);
        if (getBackground() instanceof AmbientBackground) ((AmbientBackground) getBackground()).stop();
        super.onDetachedFromWindow();
    }

    /** 胜利彩带用一个绘制层和一个有限时长的动画，避免每粒彩带触发一次布局。 */
    private static final class Confetti extends View {
        private static final int[] COLORS = {0xffffad36, 0xff329aff, 0xffab83eb, 0xff19bc91};
        private static final int COUNT = 32;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float[] xs = new float[COUNT], delays = new float[COUNT], sizes = new float[COUNT];
        private final ValueAnimator animator = ValueAnimator.ofFloat(0, 1);
        private float phase;

        Confetti(Context context) {
            super(context);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            Random random = new Random();
            for (int i = 0; i < COUNT; i++) {
                xs[i] = random.nextFloat();
                delays[i] = random.nextFloat() * .25f;
                sizes[i] = Ui.dp(context, 2 + random.nextFloat() * 2);
            }
        }

        void play() {
            animator.setDuration(1650);
            animator.setInterpolator(new LinearInterpolator());
            animator.addUpdateListener(a -> {
                phase = a.getAnimatedFraction();
                invalidate();
                if (phase >= 1f) post(this::remove);
            });
            animator.start();
        }

        private void remove() {
            if (getParent() instanceof FrameLayout) ((FrameLayout) getParent()).removeView(this);
        }

        @Override protected void onDraw(Canvas c) {
            for (int i = 0; i < COUNT; i++) {
                float t = (phase - delays[i]) / (1f - delays[i]);
                if (t <= 0) continue;
                float size = sizes[i];
                float x = xs[i] * getWidth() + size * 4 * (float) Math.sin(8 * t + i);
                float y = (.24f + .8f * t) * t * getHeight();
                paint.setColor(COLORS[i % COLORS.length]);
                paint.setAlpha((int) (215 * (1 - t * t)));
                c.save();
                c.rotate(620 * t + i * 31, x, y);
                c.drawRoundRect(x - size, y - 1.6f * size, x + size, y + 1.6f * size, 2, 2, paint);
                c.restore();
            }
        }

        @Override protected void onDetachedFromWindow() {
            animator.cancel();
            post(this::remove);
            super.onDetachedFromWindow();
        }
    }
}
