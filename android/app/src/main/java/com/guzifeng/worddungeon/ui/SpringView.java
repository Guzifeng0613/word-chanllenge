package com.guzifeng.worddungeon.ui;

import android.content.Context;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Arrays;
import java.util.Collections;
import java.util.Map;

/** 复习之泉。先恢复至多 30 点生命，再按本层答错次数从高到低依次复习。 */
public class SpringView extends BattleSheet {

    public interface OnSpring {
        void onHeal(int newHp);
        void onDone();
    }

    private final Map<String, String[]> words;
    private final String[] keys;
    private final OnSpring cb;
    private final int maxHp;
    private final HpBar life;
    private final TextView health;
    private final LinearLayout quiz;
    private int hp;
    private int index;

    public SpringView(Context c, Map<String, String[]> layerWrong, int curHp, int maxHp, OnSpring callback) {
        super(c, "drop", "复习之泉", "", Ui.TEAL);
        words = layerWrong == null ? Collections.emptyMap() : layerWrong;
        keys = words.keySet().toArray(new String[0]);
        Arrays.sort(keys, (a, b) -> Integer.compare(count(words.get(b)), count(words.get(a))));
        cb = callback;
        this.maxHp = maxHp;
        hp = Math.max(0, Math.min(maxHp, curHp + 30));
        cb.onHeal(hp);
        subtitle.setText(hp > curHp ? "泉水恢复了 " + (hp - curHp) + " 点生命" : "生命已满");

        LinearLayout stats = row();
        stats.setBackground(Ui.glass(16));
        stats.setPadding(dp(16), dp(14), dp(16), dp(14));
        stats.addView(Ui.icon(c, "heart", 19, Ui.GREEN), new LinearLayout.LayoutParams(dp(19), dp(19)));
        stats.addView(space(8));
        stats.addView(Ui.text(c, "生命", 14, Ui.TXT, true));
        stats.addView(space(14));
        life = new HpBar(c, Ui.GREEN, Ui.BG_PILL);
        stats.addView(life, new LinearLayout.LayoutParams(0, dp(7), 1));
        stats.addView(space(14));
        health = Ui.text(c, "", 14, Ui.GREEN, true);
        stats.addView(health);
        panel.addView(stats);
        panel.addView(space(14));
        quiz = column();
        panel.addView(quiz);
        render();
    }

    private void render() {
        health.setText(hp + " / " + maxHp);
        life.setRatio(hp / (float) Math.max(1, maxHp));
        quiz.removeAllViews();
        LinearLayout card = column();
        card.setGravity(Gravity.CENTER);
        card.setMinimumHeight(dp(208));
        card.setPadding(dp(18), dp(22), dp(18), dp(22));
        card.setBackground(Ui.glass(24));
        quiz.addView(card);
        quiz.addView(space(16));
        if (index >= keys.length) {
            card.addView(badge("check", Ui.GREEN, 56));
            card.addView(space(14));
            card.addView(centered(keys.length == 0 ? "本层全对" : "复习完成", 22, Ui.TXT, true));
            card.addView(space(6));
            card.addView(centered(keys.length == 0 ? "没有需要复习的错词" : "已回顾 " + keys.length + " 个错词",
                    14, Ui.MUT, false));
            TextView next = button("前往商店", true);
            next.setOnClickListener(v -> cb.onDone());
            quiz.addView(next);
            return;
        }

        String word = keys[index];
        String[] entry = words.get(word);
        String pos = entry != null && entry.length > 0 ? entry[0] : "";
        String mean = entry != null && entry.length > 1 ? entry[1] : "";
        card.addView(centered("本层错词   " + (index + 1) + " / " + keys.length, 13, Ui.MUT, true));
        card.addView(space(18));
        card.addView(centered(word, word.length() > 12 ? 23 : 31, Ui.TXT, true));
        if (pos != null && !pos.isEmpty()) {
            card.addView(space(6));
            card.addView(Ui.posBadge(getContext(), pos), new LinearLayout.LayoutParams(-2, -2));
        }
        card.addView(space(12));
        card.addView(centered(mean, 17, Ui.TXT, false));
        quiz.addView(centered("还记得这个词吗？", 14, Ui.MUT, false));
        quiz.addView(space(10));
        LinearLayout actions = row();
        TextView forgot = button("不记得", false);
        TextView remembered = button(hp < maxHp ? "记得  +" + Math.min(maxHp - hp, 2) + " 生命" : "记得", true);
        remembered.setOnClickListener(v -> {
            hp = Math.min(maxHp, hp + 2);
            cb.onHeal(hp);
            Ui.vibrate(getContext(), 22);
            index++;
            render();
        });
        forgot.setOnClickListener(v -> { index++; render(); });
        actions.addView(forgot, weight());
        actions.addView(space(10));
        actions.addView(remembered, weight());
        quiz.addView(actions);
        if (index > 0 && Ui.motion(getContext())) {
            card.setAlpha(.85f);
            card.setTranslationY(dp(4));
            card.animate().alpha(1f).translationY(0f).setDuration(115).setInterpolator(Ui.EASE).start();
        }
    }

    private TextView centered(String text, float size, int color, boolean bold) {
        TextView v = Ui.text(getContext(), text, size, color, bold);
        v.setGravity(Gravity.CENTER);
        v.setLineSpacing(dp(2), 1f);
        return v;
    }

    private static int count(String[] item) {
        if (item == null || item.length < 3) return 1;
        try { return Integer.parseInt(item[2]); }
        catch (NumberFormatException invalid) { return 1; }
    }
}
