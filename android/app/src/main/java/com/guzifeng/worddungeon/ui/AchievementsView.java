package com.guzifeng.worddungeon.ui;

import android.content.Context;
import android.content.res.Configuration;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.HashSet;
import java.util.Set;

/** 成就墙与设置页共用图标、标题、条件和成就 ID。 */
public class AchievementsView extends LibraryPage {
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

    private final LinearLayout body;
    private final Set<String> earned = new HashSet<>();
    private JSONObject stats;

    public AchievementsView(Context c) {
        super(c, "成就墙");
        body = column();
        addView(scroll(body), fill());
    }

    @Override protected void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        if (stats != null) render();
    }

    public void refresh() {
        if (body.getChildCount() == 0) body.addView(text("正在读取成就…", 14, Ui.MUT, false));
        if (act.router() == null) return;
        load(() -> act.router().dispatch("/stats/daily", "GET", null), result -> {
            stats = result;
            earned.clear();
            JSONArray ids = result.optJSONArray("ach");
            if (ids != null) {
                for (int i = 0; i < ids.length(); i++) earned.add(ids.optString(i));
            }
            render();
        }, () -> {
            body.removeAllViews();
            stats = null;
            body.addView(text("暂时无法读取成就", 14, Ui.RED, false));
            body.addView(gap(8));
            body.addView(action("重试", false, this::refresh));
        });
    }

    private void render() {
        body.removeAllViews();
        int count = 0;
        for (String[] def : ACH_DEFS) if (earned.contains(def[3])) count++;
        LinearLayout summary = row();
        summary.setPadding(dp(16), dp(14), dp(18), dp(14));
        summary.setBackground(Ui.glass(21));
        ImageView cup = Ui.icon(act, "trophy", 27, Ui.GOLD);
        cup.setScaleType(ImageView.ScaleType.CENTER);
        cup.setBackground(Ui.gradient(16, 0xfffff2cf, 0xffffdb8f, 45));
        summary.addView(cup, dp(48), dp(48));
        summary.addView(gap(14));
        LinearLayout info = column();
        info.addView(text("已解锁 " + count + " / " + ACH_DEFS.length, 17, Ui.TXT, true));
        info.addView(gap(8));
        info.addView(Ui.bar(act, count / (float) ACH_DEFS.length, Ui.BLUE, 0xff48a3ff, 7)[0]);
        summary.addView(info, stretch());
        body.addView(summary);
        body.addView(gap(6));

        Configuration cfg = getResources().getConfiguration();
        int inset = cfg.screenWidthDp < 350 ? 12 : 16;
        float width = Math.min(620, cfg.screenWidthDp - 2 * inset) / Math.max(1f, cfg.fontScale);
        int cols = width < 282 ? 1 : width < 525 ? 2 : 3;
        for (int first = 0; first < ACH_DEFS.length; first += cols) {
            LinearLayout row = row();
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
        LinearLayout card = column();
        card.setPadding(dp(12), dp(12), dp(12), dp(13));
        card.setBackground(unlocked ? Ui.gradient(18, 0xffffffff, 0xffe0efff, 45) : Ui.glass(18));
        LinearLayout badges = row();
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
        card.addView(gap(7));
        card.addView(text(def[1], 15, Ui.TXT, true));
        card.addView(gap(3));
        card.addView(text(def[2], 12, Ui.MUT, false));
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
        LinearLayout progress = row();
        progress.addView(Ui.bar(act, current / (float) target, Ui.BLUE, 0xff48a3ff, 5)[0],
                new LayoutParams(0, dp(5), 1));
        progress.addView(gap(7));
        progress.addView(text(current + "/" + target, 11.5f, Ui.MUT, false));
        card.addView(gap(6));
        card.addView(progress);
        return card;
    }
}
