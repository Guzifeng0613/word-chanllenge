package com.guzifeng.worddungeon.ui;

import android.content.Context;
import android.view.Gravity;
import android.view.animation.AccelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.guzifeng.worddungeon.core.CardCatalog;
import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** 胜利选卡。按稀有度依次翻开，先知追加的卡牌也能纵向滚动查看。 */
public class RewardDrawView extends BattleSheet {

    public interface OnReward {
        void onReward(JSONObject card);
        void onReroll();
    }

    private final OnReward callback;
    private static final AccelerateInterpolator FLIP_OUT = new AccelerateInterpolator();
    private final List<Card> cards = new ArrayList<>();
    private final TextView refresh;
    private boolean done, refreshing;

    public RewardDrawView(Context c, JSONObject draw, int cost, int souls, OnReward cb) {
        this(c, draw, cost, souls, cb, false);
    }

    RewardDrawView(Context c, JSONObject draw, int cost, int souls, OnReward cb, boolean rerolled) {
        super(c, "trophy", "战斗胜利", "选择一张词典卡  ·  持有 " + souls + " 词魂", Ui.GOLD);
        callback = cb;
        List<JSONObject> options = new ArrayList<>();
        JSONArray slots = draw == null ? null : draw.optJSONArray("slots");
        if (slots != null) {
            for (int i = 0; i < slots.length(); i++) {
                JSONObject slot = slots.optJSONObject(i);
                JSONObject data = slot == null ? null : slot.optJSONObject("card");
                if (data != null) options.add(data);
            }
        }
        // 沿用原有断路时的三种保底选项，名称、效果和 ID 均从词典卡目录读取。
        if (options.isEmpty()) {
            options.add(CardCatalog.byId("speednote").toJson());
            options.add(CardCatalog.byId("flash").toJson());
            options.add(CardCatalog.byId("deadly").toJson());
        }
        Collections.sort(options, (a, b) -> Integer.compare(a.optInt("rarity"), b.optInt("rarity")));
        for (JSONObject data : options) {
            Card card = new Card(data);
            cards.add(card);
            panel.addView(card.frame);
            panel.addView(space(10));
        }
        panel.addView(space(10));
        refresh = button(rerolled ? "本组已刷新" : "刷新一组 · " + cost + " 词魂", false);
        if (rerolled || souls < cost) {
            refresh.setTextColor(Ui.MUT);
            refresh.setEnabled(false);
        } else {
            refresh.setOnClickListener(v -> {
                if (done || refreshing) return;
                refreshing = true;
                refresh.setEnabled(false);
                callback.onReroll();
            });
        }
        panel.addView(refresh);
        panel.addView(space(8));
        TextView skip = button("放弃选卡", false);
        skip.setTextColor(Ui.MUT);
        skip.setBackground(null);
        skip.setOnClickListener(v -> choose(null));
        panel.addView(skip);
    }

    private void choose(JSONObject data) {
        if (done || refreshing) return;
        done = true;
        callback.onReward(data);
    }

    boolean isPending() { return refreshing; }

    void refreshFailed() {
        refreshing = false;
        refresh.setEnabled(true);
        subtitle.setText("未能刷新，请重试");
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        boolean animate = Ui.motion(getContext());
        for (int i = 0; i < cards.size(); i++) {
            Card card = cards.get(i);
            if (animate) {
                postDelayed(card.flip, Math.min(24L, 7L * i));
            } else {
                card.reveal();
            }
        }
    }

    @Override protected void onDetachedFromWindow() {
        for (Card card : cards) {
            removeCallbacks(card.flip);
            card.frame.animate().cancel();
        }
        super.onDetachedFromWindow();
    }

    /** 卡背和正面共享已测量的大小，翻开长文案时不会推动后续卡片。 */
    private final class Card {
        final FrameLayout frame;
        final LinearLayout front, back;
        final int rarity;
        final Runnable flip = this::flip;

        Card(JSONObject data) {
            Context c = getContext();
            rarity = data.optInt("rarity", 0);
            int color = rarity >= 2 ? Ui.PURPLE : rarity == 1 ? Ui.GOLD : Ui.CYAN;
            String rank = rarity >= 2 ? "史诗" : rarity == 1 ? "稀有" : "普通";
            String icon = rarity >= 2 ? "crown" : rarity == 1 ? "star" : "book";
            String name = data.optString("name", "词典卡");
            frame = new FrameLayout(c);
            frame.setCameraDistance(dp(3600));
            front = row();
            front.setMinimumHeight(dp(96));
            front.setPadding(dp(14), dp(14), dp(14), dp(14));
            front.setBackground(rarity >= 2 ? Ui.gradient(19, 0xFFF5EFFF, Ui.WHITE, 0) : Ui.glass(19));
            front.addView(badge(icon, color, 42));
            front.addView(space(12));
            LinearLayout copy = column();
            TextView title = Ui.text(c, name + "  ·  " + rank, 15, color, true);
            copy.addView(title);
            TextView effect = Ui.text(c, data.optString("effect", ""), 13, Ui.TXT, false);
            effect.setPadding(0, dp(5), dp(8), 0);
            effect.setLineSpacing(dp(2), 1f);
            copy.addView(effect);
            front.addView(copy, weight());
            TextView pick = Ui.text(c, "选择", 14, Ui.BLUE, true);
            pick.setGravity(Gravity.CENTER);
            pick.setPadding(dp(12), dp(10), dp(12), dp(10));
            pick.setBackground(Ui.card(13, tint(Ui.BLUE), 0, 0));
            front.addView(pick);
            Ui.pressable(front);
            front.setOnClickListener(v -> choose(data));
            front.setContentDescription("选择" + rank + "卡，" + name + "，" + effect.getText());
            front.setVisibility(INVISIBLE);
            frame.addView(front, new LayoutParams(-1, -2));

            back = row();
            back.setGravity(Gravity.CENTER);
            back.setBackground(Ui.glass(19));
            back.addView(badge("layers", Ui.BLUE, 44));
            back.addView(space(10));
            back.addView(Ui.text(c, "词典卡", 15, Ui.MUT, true));
            frame.addView(back, new LayoutParams(-1, -1));
        }

        void reveal() {
            back.setVisibility(GONE);
            front.setVisibility(VISIBLE);
            if (rarity >= 2) {
                Ui.vibrate(getContext(), new long[]{0, 40, 30, 60});
                Sfx.play(getContext(), Sfx.EPIC);
            }
        }

        void flip() {
            if (done || !isAttachedToWindow()) return;
            if (cards.get(0) == this) Sfx.play(getContext(), Sfx.FLIP);
            frame.animate().rotationX(90).setDuration(48).setInterpolator(FLIP_OUT)
                    .withEndAction(() -> {
                        reveal();
                        frame.setRotationX(-90);
                        frame.animate().rotationX(0).setDuration(80)
                                .setInterpolator(Ui.EASE).start();
                    }).start();
        }
    }
}
