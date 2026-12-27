package com.guzifeng.worddungeon.ui;

import android.content.Context;
import android.content.res.Configuration;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.guzifeng.worddungeon.MainActivity;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.HashSet;
import java.util.Set;

/** 成就墙与设置页共用图标、标题、条件和成就 ID。 */
public class AchievementsView extends LinearLayout {
    static final String[][] ACH_DEFS = {
            {"flag", "初战告捷", "击败第 1 层守卫", "boss1"},
            {"sword", "穿透迷雾", "击败第 2 层守卫", "boss2"},
            {"shield", "征服深渊", "击败第 3 层守卫", "boss3"},
            {"trophy", "远征通关", "完成一次完整远征", "first_win"},
            {"bolt", "连击高手", "单局连击达到 10 次", "combo10"},
            {"target", "弹无虚发", "单局答对 50 题", "correct50"},
            {"book", "初具规模", "单局收集 5 张词典卡", "cards5"},
            {"layers", "词典大成", "单局收集 10 张词典卡", "cards10"},
            {"star", "渐入佳境", "累计掌握 30 个词", "master30"},
            {"crown", "词汇达人", "累计掌握 60 个词", "master60"},
            {"calendar", "坚持不懈", "连续打卡 3 天", "streak3"},
            {"flame", "一周不辍", "连续打卡 7 天", "streak7"},
            {"infinity", "深渊行者", "无尽模式抵达第 5 层", "endless5"},
            {"infinity", "深渊主宰", "无尽模式抵达第 10 层", "endless10"},
            {"spark", "圣者觉醒", "达到 10 级且连续打卡 30 天", "saint_awakened"}
    };

    private final MainActivity act;
    private final LinearLayout body;
    private final Set<String> earned = new HashSet<>();
    private JSONObject stats;
    private int requestNumber;

    public AchievementsView(Context c) {
        super(c);
        act = (MainActivity) c;
        setOrientation(VERTICAL);
        setBackground(new AmbientBackground());
        addView(Ui.header(c, "成就墙", act::onBackPressed));
        ScrollView scroll = new ScrollView(c);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFillViewport(true);
        body = new LinearLayout(c);
        body.setOrientation(VERTICAL);
        body.setPadding(0, dp(12), 0, dp(24));
        scroll.addView(body);
        addView(scroll, new LayoutParams(-1, 0, 1));
        applyInsets();
    }

    private void applyInsets() {
        int side = Math.max(16, (getResources().getConfiguration().screenWidthDp - 740) / 2);
        setPadding(dp(side), dp(8), dp(side), 0);
    }

    @Override protected void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        applyInsets();
        if (stats != null) render();
    }

    public void refresh() {
        if (act.router() == null) return;
        int request = ++requestNumber;
        if (body.getChildCount() == 0) {
            body.addView(Ui.text(act, "正在读取成就…", 14, Ui.MUT, false));
        }
        new Thread(() -> {
            try {
                JSONObject result = act.router().dispatch("/stats/daily", "GET", null);
                act.main().post(() -> {
                    if (request != requestNumber) return;
                    stats = result;
                    earned.clear();
                    JSONArray ids = stats.optJSONArray("ach");
                    if (ids != null) {
                        for (int i = 0; i < ids.length(); i++) earned.add(ids.optString(i));
                    }
                    render();
                });
            } catch (Exception e) {
                act.main().post(() -> {
                    if (request != requestNumber) return;
                    body.removeAllViews();
                    stats = null;
                    body.addView(Ui.text(act, "成就加载失败：" + e.getMessage(), 14, Ui.RED, false));
                    TextView retry = Ui.button(act, "重试", Ui.CARD, Ui.CYAN, false);
                    retry.setOnClickListener(v -> refresh());
                    body.addView(retry);
                });
            }
        }, "wd-achievements").start();
    }

    private void render() {
        body.removeAllViews();
        int count = 0;
        for (String[] def : ACH_DEFS) if (earned.contains(def[3])) count++;
        LinearLayout summary = new LinearLayout(act);
        summary.setGravity(Gravity.CENTER_VERTICAL);
        summary.setPadding(dp(16), dp(14), dp(18), dp(14));
        summary.setBackground(Ui.glass(21));
        ImageView cup = Ui.icon(act, "trophy", 27, Ui.GOLD);
        cup.setScaleType(ImageView.ScaleType.CENTER);
        cup.setBackground(Ui.gradient(16, 0xfffff2cf, 0xffffdb8f, 45));
        summary.addView(cup, dp(48), dp(48));
        summary.addView(Ui.spacer(act, 14));
        LinearLayout info = new LinearLayout(act);
        info.setOrientation(VERTICAL);
        info.addView(Ui.text(act, "已解锁 " + count + " / " + ACH_DEFS.length, 17, Ui.TXT, true));
        info.addView(Ui.spacer(act, 8));
        info.addView(Ui.bar(act, count / (float) ACH_DEFS.length, Ui.BLUE, 0xff48a3ff, 7)[0]);
        summary.addView(info, new LayoutParams(0, -2, 1));
        body.addView(summary);
        body.addView(Ui.spacer(act, 6));

        Configuration cfg = getResources().getConfiguration();
        float width = (cfg.screenWidthDp - 32) / Math.max(1f, cfg.fontScale);
        int cols = width < 282 ? 1 : width < 525 ? 2 : 3;
        for (int first = 0; first < ACH_DEFS.length; first += cols) {
            LinearLayout row = new LinearLayout(act);
            row.setBaselineAligned(false);
            for (int i = first; i < Math.min(ACH_DEFS.length, first + cols); i++) {
                String[] def = ACH_DEFS[i];
                // 行内不能混入定高 spacer，否则 LinearLayout 以 spacer 的高度测量整行。
                LayoutParams cellParams = new LayoutParams(0, LayoutParams.MATCH_PARENT, 1);
                if (i > first) cellParams.leftMargin = dp(10);
                row.addView(cell(def, earned.contains(def[3])), cellParams);
            }
            LayoutParams params = new LayoutParams(-1, -2);
            params.topMargin = dp(10);
            body.addView(row, params);
        }
    }

    private LinearLayout cell(String[] def, boolean unlocked) {
        String id = def[3];
        int accent = unlocked ? Ui.CYAN : Ui.MUT;
        LinearLayout card = new LinearLayout(act);
        card.setOrientation(VERTICAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(12), dp(12), dp(12), dp(13));
        card.setBackground(unlocked ? Ui.gradient(18, 0xffffffff, 0xffe0efff, 45) : Ui.glass(18));
        LinearLayout badges = new LinearLayout(act);
        badges.setGravity(Gravity.CENTER_VERTICAL);
        ImageView mark = Ui.icon(act, def[0], 20, accent);
        mark.setScaleType(ImageView.ScaleType.CENTER);
        mark.setBackground(Ui.card(11, unlocked ? 0xffcee6ff : Ui.BG_PILL, 0, 0));
        badges.addView(mark, dp(33), dp(33));
        badges.addView(new View(act), new LayoutParams(0, 1, 1));
        ImageView status = Ui.icon(act, unlocked ? "check" : "lock", 16, unlocked ? Ui.GREEN : Ui.MUT);
        status.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        status.setContentDescription(unlocked ? "已解锁" : "未解锁");
        badges.addView(status);
        card.addView(badges);
        card.addView(Ui.spacer(act, 7));
        card.addView(Ui.text(act, def[1], 15, Ui.TXT, true));
        card.addView(Ui.spacer(act, 3));
        card.addView(Ui.text(act, def[2], 12, Ui.MUT, false));
        int target;
        int current;
        switch (id) {
            case "master30": case "master60":
                target = "master30".equals(id) ? 30 : 60;
                current = stats.optInt("mastered_total");
                break;
            case "streak3": case "streak7":
                target = "streak3".equals(id) ? 3 : 7;
                current = stats.optInt("streak");
                break;
            case "correct50":
                target = 50;
                current = stats.optInt("best_correct");
                break;
            case "endless5": case "endless10":
                target = "endless5".equals(id) ? 5 : 10;
                current = stats.optInt("endless_best");
                break;
            default:
                return card;
        }
        current = Math.min(target, Math.max(0, current));
        LinearLayout progress = new LinearLayout(act);
        progress.setGravity(Gravity.CENTER_VERTICAL);
        progress.addView(Ui.bar(act, current / (float) target, Ui.BLUE, 0xff48a3ff, 5)[0],
                new LayoutParams(0, dp(5), 1));
        progress.addView(Ui.spacer(act, 7));
        progress.addView(Ui.text(act, current + "/" + target, 11.5f, Ui.MUT, false));
        card.addView(Ui.spacer(act, 6));
        card.addView(progress);
        return card;
    }

    @Override protected void onDetachedFromWindow() {
        requestNumber++;
        if (getBackground() instanceof AmbientBackground) ((AmbientBackground) getBackground()).stop();
        super.onDetachedFromWindow();
    }

    private int dp(float v) { return Ui.dp(act, v); }
}
