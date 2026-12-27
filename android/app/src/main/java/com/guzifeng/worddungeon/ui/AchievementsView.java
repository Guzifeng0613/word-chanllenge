package com.guzifeng.worddungeon.ui;

import android.content.Context;
import android.content.res.Configuration;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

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
    private final Badge[] badges = new Badge[ACH_DEFS.length];
    private TextView countLabel;
    private View countFill;
    private int columns, lastCount = -1;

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
            columns = 0;
            body.addView(text("暂时无法读取成就", 14, Ui.RED, false));
            body.addView(gap(8));
            body.addView(action("重试", false, this::refresh));
        });
    }

    private void render() {
        Configuration cfg = getResources().getConfiguration();
        int inset = cfg.screenWidthDp < 350 ? 12 : 16;
        float width = Math.min(620, cfg.screenWidthDp - 2 * inset) / Math.max(1f, cfg.fontScale);
        int cols = width < 282 ? 1 : width < 525 ? 2 : 3;
        if (cols != columns) buildGrid(cols);
        int count = 0;
        for (Badge badge : badges) {
            boolean unlocked = earned.contains(badge.id);
            if (unlocked) count++;
            badge.bind(unlocked);
        }
        if (lastCount == count) return;
        lastCount = count;
        countLabel.setText("已解锁 " + count + " / " + ACH_DEFS.length);
        setFill(countFill, count, ACH_DEFS.length);
    }

    private static void setFill(View fill, int current, int target) {
        LayoutParams params = (LayoutParams) fill.getLayoutParams();
        params.weight = current / (float) target;
        fill.setLayoutParams(params);
    }

    /** 首次进入或列数改变时构建。返回页面仅刷新解锁状态和进度发生变化的卡片。 */
    private void buildGrid(int cols) {
        columns = cols;
        lastCount = -1;
        body.removeAllViews();
        LinearLayout summary = row();
        summary.setPadding(dp(16), dp(14), dp(18), dp(14));
        summary.setBackground(Ui.glass(21));
        ImageView cup = Ui.icon(act, "trophy", 27, Ui.GOLD);
        cup.setScaleType(ImageView.ScaleType.CENTER);
        cup.setBackground(Ui.gradient(16, 0xfffff2cf, 0xffffdb8f, 45));
        summary.addView(cup, dp(48), dp(48));
        summary.addView(gap(14));
        LinearLayout info = column();
        countLabel = text("", 17, Ui.TXT, true);
        info.addView(countLabel);
        info.addView(gap(8));
        View[] bar = Ui.bar(act, 0, Ui.BLUE, 0xff48a3ff, 7);
        countFill = bar[1];
        info.addView(bar[0]);
        summary.addView(info, stretch());
        body.addView(summary);
        body.addView(gap(6));

        for (int first = 0; first < badges.length; first += cols) {
            LinearLayout row = row();
            for (int i = first; i < Math.min(badges.length, first + cols); i++) {
                // 行内不能混入定高 spacer，否则 LinearLayout 以 spacer 的高度测量整行。
                LayoutParams cellParams = new LayoutParams(0, LayoutParams.MATCH_PARENT, 1);
                if (i > first) cellParams.leftMargin = dp(10);
                badges[i] = new Badge(ACH_DEFS[i]);
                row.addView(badges[i].card, cellParams);
            }
            LayoutParams params = new LayoutParams(-1, -2);
            params.topMargin = dp(10);
            body.addView(row, params);
        }
    }

    private final class Badge {
        final String id;
        final LinearLayout card = column();
        final ImageView mark, status;
        private final int target;
        private final String metric;
        private TextView number;
        private View fill;
        private int current = -1;
        private boolean unlocked;

        Badge(String[] def) {
            id = def[3];
            unlocked = earned.contains(id);
            card.setPadding(dp(12), dp(12), dp(12), dp(13));
            LinearLayout icons = row();
            mark = Ui.icon(act, def[0], 20, Ui.MUT);
            mark.setScaleType(ImageView.ScaleType.CENTER);
            icons.addView(mark, dp(33), dp(33));
            icons.addView(new View(act), new LayoutParams(0, 1, 1));
            status = Ui.icon(act, unlocked ? "check" : "lock", 16, unlocked ? Ui.GREEN : Ui.MUT);
            status.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
            icons.addView(status);
            applyStyle();
            card.addView(icons);
            card.addView(gap(7));
            card.addView(text(def[1], 15, Ui.TXT, true));
            card.addView(gap(3));
            card.addView(text(def[2], 12, Ui.MUT, false));
            switch (id) {
                case "master30": case "master60":
                    target = "master30".equals(id) ? 30 : 60;
                    metric = "mastered_total";
                    break;
                case "streak3": case "streak7":
                    target = "streak3".equals(id) ? 3 : 7;
                    metric = "streak";
                    break;
                case "correct50":
                    target = 50;
                    metric = "best_correct";
                    break;
                case "endless5": case "endless10":
                    target = "endless5".equals(id) ? 5 : 10;
                    metric = "endless_best";
                    break;
                default:
                    metric = null;
                    target = 0;
                    return;
            }
            LinearLayout progress = row();
            View[] bar = Ui.bar(act, 0, Ui.BLUE, 0xff48a3ff, 5);
            fill = bar[1];
            progress.addView(bar[0], new LayoutParams(0, dp(5), 1));
            progress.addView(gap(7));
            number = text("", 11.5f, Ui.MUT, false);
            progress.addView(number);
            card.addView(gap(6));
            card.addView(progress);
        }

        private void applyStyle() {
            card.setBackground(unlocked ? Ui.gradient(18, 0xffffffff, 0xffe0efff, 45) : Ui.glass(18));
            mark.setColorFilter(unlocked ? Ui.CYAN : Ui.MUT);
            mark.setBackground(Ui.card(11, unlocked ? 0xffcee6ff : Ui.BG_PILL, 0, 0));
            status.setContentDescription(unlocked ? "已解锁" : "未解锁");
        }

        void bind(boolean earnedNow) {
            if (earnedNow != unlocked) {
                unlocked = earnedNow;
                status.setImageDrawable(new Symbol(unlocked ? "check" : "lock", dp(16),
                        unlocked ? Ui.GREEN : Ui.MUT));
                applyStyle();
            }
            if (metric == null) return;
            int value = Math.min(target, Math.max(0, stats.optInt(metric)));
            if (current == value) return;
            current = value;
            setFill(fill, current, target);
            number.setText(current + "/" + target);
        }
    }
}
