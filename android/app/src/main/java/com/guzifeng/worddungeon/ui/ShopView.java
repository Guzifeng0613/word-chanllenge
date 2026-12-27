package com.guzifeng.worddungeon.ui;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** 词境商店。所有价格由 BattleView 提供，后端确认购买后同步更新全部按钮。 */
public class ShopView extends BattleSheet {

    public static class Item {
        public final String kind, name, desc;
        public final int price;
        public final JSONObject card;
        public Item(String kind, String name, String desc, int price, JSONObject card) {
            this.kind = kind; this.name = name; this.desc = desc;
            this.price = price; this.card = card;
        }
    }

    public interface Result {
        void done(boolean success);
    }

    public interface OnShop {
        void onBuy(String kind, int price, JSONObject card, Result r);
        void onReroll(Result r);
        void onLeave();
    }

    private final OnShop cb;
    private final List<Item> items;
    private final List<TextView> prices = new ArrayList<>();
    private final TextView refresh, leave;
    private final int rerollCost;
    private final boolean[] purchased;
    private boolean pending;
    private int souls;

    public ShopView(Context c, int startSouls, List<Item> shopItems, int rerollCost, OnShop callback) {
        super(c, "bag", "词境商店", "", Ui.BLUE);
        cb = callback;
        items = shopItems == null ? java.util.Collections.emptyList() : shopItems;
        purchased = new boolean[items.size()];
        this.rerollCost = rerollCost;
        souls = startSouls;

        LinearLayout group = null;
        boolean cards = false;
        for (int i = 0; i < items.size(); i++) {
            Item it = items.get(i);
            if (group == null || cards != (it.card != null)) {
                if (group != null) panel.addView(space(16));
                cards = it.card != null;
                TextView label = Ui.text(c, cards ? "词典卡" : "战斗补给", 13, Ui.MUT, true);
                label.setPadding(dp(6), 0, 0, dp(6));
                panel.addView(label);
                group = column();
                group.setBackground(Ui.glass(20));
                group.setPadding(dp(12), dp(4), dp(12), dp(4));
                panel.addView(group);
            } else {
                View separator = new View(c);
                separator.setBackgroundColor(Ui.LINE);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, 1);
                lp.leftMargin = dp(44);
                group.addView(separator, lp);
            }
            group.addView(item(it, i));
        }
        panel.addView(space(18));
        refresh = button("刷新商品 · " + rerollCost + " 词魂", false);
        refresh.setOnClickListener(v -> reroll());
        panel.addView(refresh);
        panel.addView(space(10));
        leave = button("离开商店，进入下一层", true);
        leave.setOnClickListener(v -> { if (!pending) cb.onLeave(); });
        panel.addView(leave);
        refreshBalance(null);
    }

    private LinearLayout item(Item it, int index) {
        Context c = getContext();
        LinearLayout row = row();
        row.setPadding(0, dp(10), 0, dp(10));
        int rarity = it.card == null ? -1 : it.card.optInt("rarity", 0);
        boolean heal = "heal".equals(it.kind);
        int color = rarity < 0 ? (heal ? Ui.GREEN : Ui.ORANGE)
                : rarity >= 2 ? Ui.PURPLE : rarity == 1 ? Ui.GOLD : Ui.CYAN;
        String icon = rarity < 0 ? (heal ? "heart" : "sword")
                : rarity >= 2 ? "crown" : rarity == 1 ? "star" : "book";
        row.addView(badge(icon, color, 34));
        row.addView(space(10));
        LinearLayout text = column();
        text.addView(Ui.text(c, it.name, 14, Ui.TXT, true));
        TextView description = Ui.text(c, it.desc, 12, Ui.MUT, false);
        description.setPadding(0, dp(3), dp(4), 0);
        description.setLineSpacing(dp(2), 1);
        text.addView(description);
        row.addView(text, weight());
        TextView price = Ui.text(c, "", 13, Ui.BLUE, true);
        price.setGravity(Gravity.CENTER);
        price.setMinWidth(dp(72));
        price.setMinHeight(dp(44));
        price.setPadding(dp(7), dp(6), dp(7), dp(6));
        Ui.pressable(price);
        price.setOnClickListener(v -> buy(index));
        row.addView(price);
        prices.add(price);
        return row;
    }

    private boolean canSpend(int price) {
        if (pending) return false;
        if (souls < price) {
            refreshBalance("还差 " + (price - souls) + " 词魂");
            return false;
        }
        pending = true;
        return true;
    }

    private void buy(int index) {
        Item it = items.get(index);
        if (purchased[index] || !canSpend(it.price)) return;
        prices.get(index).setText("购买中");
        cb.onBuy(it.kind, it.price, it.card, success -> {
            pending = false;
            if (success) {
                purchased[index] = true;
                souls -= it.price;
            }
            refreshBalance(success ? "已购入" + it.name : "购买失败，请重试");
        });
    }

    private void reroll() {
        if (!canSpend(rerollCost)) return;
        refresh.setText("正在刷新");
        cb.onReroll(success -> {
            pending = false;
            if (!success) {
                refresh.setText("刷新商品 · " + rerollCost + " 词魂");
                refreshBalance("刷新失败，请重试");
            }
            // 成功时 BattleView 会用后端余额和新商品重建面板。
        });
    }

    boolean isPending() { return pending; }

    private void refreshBalance(String status) {
        subtitle.setText("持有 " + souls + " 词魂" + (status == null ? "" : "  ·  " + status));
        refresh.setTextColor(souls >= rerollCost ? Ui.BLUE : Ui.MUT);
        for (int i = 0; i < prices.size(); i++) {
            TextView button = prices.get(i);
            Item it = items.get(i);
            boolean available = souls >= it.price;
            int color = purchased[i] ? Ui.GREEN : available ? Ui.BLUE : Ui.MUT;
            button.setEnabled(!purchased[i]);
            button.setText(purchased[i] ? "已购买" : it.price + " 词魂");
            button.setContentDescription(it.name + "，" + (purchased[i] ? "已购买"
                    : "购买需 " + it.price + " 词魂" + (available ? "" : "，余额不足")));
            button.setTextColor(color);
            button.setBackground(Ui.card(14, tint(color), 0, 0));
        }
    }
}
