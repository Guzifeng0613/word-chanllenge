package com.guzifeng.worddungeon.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.guzifeng.worddungeon.core.CardCatalog;

import org.json.JSONObject;

import java.util.Locale;

/** 词魂祭坛。价格、余额和升级结果均由本地路由提供。 */
public class AltarView extends LibraryPage {
    private static final String[][] ITEMS = {
            {"edge", "sword", "词锋", "基础伤害"},
            {"vigor", "heart", "体魄", "最大生命"},
            {"magnet", "target", "引力", "开局词魂"},
            {"seer", "layers", "先知", "首节点翻牌"},
            {"revive", "infinity", "复苏", "每局免死"},
            {"greed", "spark", "贪婪", "词魂产出"}
    };
    private static final int[] TINTS = {Ui.BLUE, Ui.RED, Ui.TEAL, Ui.PURPLE, Ui.GREEN, Ui.ORANGE};
    private final Perk[] perks = new Perk[ITEMS.length];
    private final TextView balance, error;
    private boolean pending;
    private int essence;

    public AltarView(Context c) {
        super(c, "词魂祭坛");
        LinearLayout body = column();
        LinearLayout hero = group(body);
        LinearLayout main = row();
        LinearLayout left = column();
        left.setPadding(dp(4), dp(2), 0, 0);
        left.addView(text("可用精华", 14, Ui.MUT, true));
        balance = text("—", 36, Ui.TXT, true);
        left.addView(balance);
        TextView note = text("每局结束时，词魂会凝成精华。", 12.5f, Ui.MUT, false);
        left.addView(note);
        main.addView(left, stretch());
        main.addView(new Crystal(c), lp(dp(94), dp(98)));
        hero.addView(main);
        error = action("数据加载失败，点此重试", false, this::refresh);
        error.setVisibility(GONE);
        body.addView(error);
        TextView title = text("永久祝福", 17, Ui.TXT, true);
        title.setPadding(dp(3), dp(20), 0, 0);
        body.addView(title);
        TextView help = text("升级后每局自动生效，清空学习进度也会保留。", 12.5f, Ui.MUT, false);
        help.setPadding(dp(3), dp(5), 0, 0);
        body.addView(help);
        LinearLayout list = group(body);
        list.setPadding(dp(13), dp(2), dp(13), dp(2));
        for (int i = 0; i < ITEMS.length; i++) {
            if (i > 0) divider(list);
            perks[i] = new Perk(i);
            list.addView(perks[i]);
        }
        addView(scroll(body), fill());
    }

    public void refresh() {
        pending = true;
        error.setVisibility(GONE);
        load(() -> act.router().dispatch("/stats/daily", "GET", null), stats -> render(stats, ""),
                () -> error.setVisibility(VISIBLE));
    }

    private void render(JSONObject data, String upgraded) {
        pending = false;
        essence = data.optInt("essence");
        balance.setText(String.format(Locale.US, "%,d", essence));
        JSONObject altar = data.optJSONObject("altar");
        for (Perk perk : perks) {
            perk.showLevel(altar == null ? 0 : altar.optInt(perk.id));
            if (upgraded.equals(perk.id)) reveal(perk);
        }
        if (!upgraded.isEmpty()) reveal(balance);
    }

    private void upgrade(Perk perk) {
        if (pending || perk.cost < 0) return;
        if (essence < perk.cost) {
            Toast.makeText(act, "还差 " + (perk.cost - essence) + " 精华，完成对局即可积累", Toast.LENGTH_SHORT).show();
            return;
        }
        pending = true;
        write(() -> act.router().dispatch("/altar/upgrade", "POST", new JSONObject().put("id", perk.id)), result -> {
            if (result.optBoolean("ok")) {
                render(result, perk.id);
                perk.announceForAccessibility(perk.name + "已升至 " + result.optInt("level") + " 级");
            } else {
                boolean lacking = "essence_not_enough".equals(result.optString("reason"));
                Toast.makeText(act, lacking ? "精华不足" : "暂时无法升级", Toast.LENGTH_SHORT).show();
                refresh();
            }
        }, () -> {
            Toast.makeText(act, "升级失败，请重试", Toast.LENGTH_SHORT).show();
            refresh();
        });
    }

    private final class Perk extends LinearLayout {
        final String id, name, effect;
        private int currentLevel = -1;
        private boolean canAfford;
        final int color;
        final TextView value, buy, rank;
        final View[] levels;
        int cost = -1;

        Perk(int i) {
            super(act);
            id = ITEMS[i][0];
            name = ITEMS[i][2];
            effect = ITEMS[i][3];
            color = TINTS[i];
            setGravity(Gravity.CENTER_VERTICAL);
            setPadding(0, dp(16), 0, dp(16));
            addView(iconTile(ITEMS[i][1], color));
            addView(gap(11));
            LinearLayout mid = column();
            LinearLayout line = row();
            line.addView(text(name, 16, Ui.TXT, true));
            rank = text("—", 12, Ui.MUT, false);
            line.addView(gap(8));
            line.addView(rank);
            mid.addView(line);
            levels = new View[CardCatalog.altarMax(id)];
            LinearLayout marks = row();
            marks.setPadding(0, dp(6), 0, dp(6));
            for (int j = 0; j < levels.length; j++) {
                levels[j] = new View(act);
                if (j > 0) marks.addView(gap(3));
                marks.addView(levels[j], new LayoutParams(0, dp(4), 1f));
            }
            mid.addView(marks, lp(dp(78), -2));
            value = text(effect, 12.5f, Ui.MUT, false);
            mid.addView(value);
            addView(mid, stretch());
            addView(gap(6));
            buy = text("—", 13, Ui.MUT, true);
            buy.setGravity(Gravity.CENTER);
            buy.setMinimumHeight(dp(48));
            buy.setPadding(dp(8), dp(5), dp(8), dp(5));
            buy.setMinWidth(dp(74));
            Ui.pressable(buy);
            buy.setOnClickListener(v -> upgrade(this));
            addView(buy);
        }

        void showLevel(int level) {
            cost = CardCatalog.altarCost(id, level);
            boolean maxed = cost < 0, afford = !maxed && essence >= cost;
            if (currentLevel == level && canAfford == afford) return;
            canAfford = afford;
            if (currentLevel != level) {
                rank.setText(level + " / " + levels.length);
                currentLevel = level;
                for (int i = 0; i < levels.length; i++) {
                    levels[i].setBackground(Ui.card(3, i < level ? color : Ui.LINE, 0, 0));
                }
                String next = maxed ? "" : " → " + bonus(level + 1);
                value.setText(effect + " " + bonus(level) + next);
            }
            buy.setEnabled(!maxed);
            buy.setText(maxed ? "已满级" : cost + " 精华");
            buy.setTextColor(afford ? Ui.WHITE : maxed ? Ui.GREEN : Ui.MUT);
            buy.setBackground(Ui.card(14, afford ? Ui.BLUE : Ui.BG_PILL, 0, 0));
            buy.setContentDescription(name + (maxed ? "已满级" : "升级需 " + cost + " 精华"
                    + (afford ? "" : "，余额不足")));
        }

        private String bonus(int level) {
            switch (id) {
                case "vigor": return "+" + level * 10;
                case "magnet": return "+" + level * 15;
                case "seer": return "+" + level + " 张";
                case "revive": return level + " 次";
                case "greed": return "+" + level * 8 + "%";
                default: return "+" + level;
            }
        }
    }

    /** 切面晶石使用小型矢量色块，尺寸与画笔均可复用。 */
    private static final class Crystal extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path face = new Path();

        Crystal(Context c) { super(c); }

        @Override protected void onDraw(Canvas canvas) {
            canvas.save();
            canvas.scale(getWidth() / 94f, getHeight() / 98f);
            paint.setColor(0x16348FF5);
            canvas.drawCircle(48, 49, 43, paint);
            paint.setColor(0x241E7DE1);
            canvas.drawOval(26, 85, 70, 91, paint);
            triangle(canvas, 0xFFA8E5FF, 47, 9, 20, 36, 39, 43);
            triangle(canvas, 0xFF69B4FF, 47, 9, 39, 43, 60, 30);
            triangle(canvas, 0xFF307AE9, 47, 9, 60, 30, 74, 41);
            triangle(canvas, 0xFF3878EF, 20, 36, 39, 43, 48, 82);
            triangle(canvas, 0xFF77CAFF, 39, 43, 60, 30, 48, 82);
            triangle(canvas, 0xFF195FCE, 60, 30, 74, 41, 48, 82);
            paint.setColor(Ui.WHITE);
            paint.setStrokeWidth(2f);
            paint.setStrokeCap(Paint.Cap.ROUND);
            canvas.drawLine(22, 11, 22, 23, paint);
            canvas.drawLine(16, 17, 28, 17, paint);
            canvas.drawLine(73, 59, 73, 69, paint);
            canvas.drawLine(68, 64, 78, 64, paint);
            canvas.restore();
        }

        private void triangle(Canvas canvas, int color, float x1, float y1, float x2, float y2, float x3, float y3) {
            face.rewind();
            face.moveTo(x1, y1);
            face.lineTo(x2, y2);
            face.lineTo(x3, y3);
            face.close();
            paint.setColor(color);
            canvas.drawPath(face, paint);
        }
    }
}
