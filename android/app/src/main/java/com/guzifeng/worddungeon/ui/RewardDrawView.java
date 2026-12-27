package com.guzifeng.worddungeon.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.LinearInterpolator;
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
    private static final int DEAL_MS = 636;
    private final ValueAnimator deal = ValueAnimator.ofFloat(0, 1);
    private final List<RewardCard> cards = new ArrayList<>();
    private final TextView refresh;
    private boolean done, refreshing, dealt, epicPlayed;
    private int firstEpic = -1;

    public RewardDrawView(Context c, JSONObject draw, int cost, int souls, OnReward cb) {
        this(c, draw, cost, souls, cb, false);
    }

    RewardDrawView(Context c, JSONObject draw, int cost, int souls, OnReward cb, boolean rerolled) {
        super(c, "trophy", "战斗胜利", "选择一张词典卡  ·  持有 " + souls + " 词魂", Ui.GOLD);
        callback = cb;
        if (getResources().getConfiguration().screenWidthDp < 360) {
            panel.setPadding(dp(12), dp(16), dp(12), dp(16));
        }
        panel.setClipChildren(false);
        panel.setClipToPadding(false);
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
            RewardCard card = new RewardCard(c, data);
            if (firstEpic < 0 && card.tier == RewardCard.Tier.EPIC) firstEpic = cards.size();
            card.setOnClickListener(v -> choose(card));
            cards.add(card);
            panel.addView(card);
            panel.addView(space(10));
        }
        panel.addView(space(10));
        refresh = button(rerolled ? "本组已刷新" : "刷新一组 · " + cost + " 词魂", false);
        Ui.navigationButton(refresh);
        if (rerolled || souls < cost) {
            refresh.setTextColor(Ui.MUT);
            refresh.setEnabled(false);
        } else {
            refresh.setOnClickListener(v -> {
                if (done || refreshing) return;
                refreshing = true;
                refresh.setEnabled(false);
                subtitle.setText("正在刷新词典卡…");
                callback.onReroll();
            });
        }
        panel.addView(refresh);
        panel.addView(space(8));
        TextView skip = button("放弃选卡", false);
        Ui.navigationButton(skip);
        skip.setTextColor(Ui.MUT);
        skip.setBackground(null);
        skip.setOnClickListener(v -> choose(null));
        panel.addView(skip);
    }

    private void choose(RewardCard chosen) {
        if (done || refreshing) return;
        done = true;
        deal.cancel();
        for (RewardCard card : cards) card.settle();
        if (chosen == null) {
            callback.onReward(null);
            return;
        }

        chosen.setSelected(true);
        ViewGroup host = getParent() instanceof ViewGroup ? (ViewGroup) getParent() : null;
        Rect origin = null;
        if (host != null && chosen.isLaidOut() && Ui.motion(getContext())) {
            origin = new Rect();
            View pick = chosen.action();
            pick.getDrawingRect(origin);
            host.offsetDescendantRectToMyCoords(pick, origin);
        }

        // 选择直接交付。下一页可以立即操作，勾选反馈只借用父层的绘制空间。
        callback.onReward(chosen.data);
        if (origin != null && host.getChildCount() > 0) {
            View owner = host.getChildAt(host.getChildCount() - 1);
            if (owner instanceof BattleSheet) {
                RewardFlash.acquired(host, owner, origin, chosen.tier.ink);
            }
        }
    }

    boolean isPending() { return refreshing; }

    void refreshFailed() {
        if (!refreshing || done) return;
        refreshing = false;
        refresh.setEnabled(true);
        subtitle.setText("未能刷新，请重试");
    }

    @Override View entranceView() { return head; }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (dealt || done) return;
        dealt = true;
        if (!Ui.motion(getContext())) {
            for (RewardCard card : cards) card.settle();
            playEpic();
            return;
        }
        Sfx.play(getContext(), Sfx.FLIP);
        deal.setDuration(DEAL_MS);
        deal.setInterpolator(new LinearInterpolator());
        deal.addUpdateListener(a -> {
            float ms = a.getAnimatedFraction() * DEAL_MS;
            for (int i = 0; i < cards.size(); i++) {
                // 先知增加选项时，最后一张的翻面仍在 184ms 内完成。
                float elapsed = Math.max(0, ms - Math.min(36, 14 * i));
                cards.get(i).render(elapsed);
                if (i == firstEpic && elapsed >= 80) playEpic();
            }
        });
        for (RewardCard card : cards) card.render(0);
        deal.start();
    }

    private void playEpic() {
        if (firstEpic < 0 || epicPlayed || done) return;
        epicPlayed = true;
        Ui.vibrate(getContext(), new long[]{0, 40, 30, 60});
        Sfx.play(getContext(), Sfx.EPIC);
    }

    @Override protected void onDetachedFromWindow() {
        deal.cancel();
        for (RewardCard card : cards) {
            card.setPressed(false);
            card.animate().cancel();
            card.setScaleX(1);
            card.setScaleY(1);
            card.setAlpha(1);
            card.settle();
        }
        super.onDetachedFromWindow();
    }
}
