package com.guzifeng.worddungeon.ui;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** 战斗间歇共用的全屏面板。窄屏可纵向滚动，宽屏限制阅读行长。 */
abstract class BattleSheet extends FrameLayout {
    final LinearLayout panel;
    final TextView subtitle;
    private final ScrollView scroll;
    private final AmbientBackground backdrop = new AmbientBackground(0);

    BattleSheet(Context c, String icon, String title, String detail, int tint) {
        super(c);
        setClickable(true);
        setBackground(backdrop);
        scroll = new ScrollView(c);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(OVER_SCROLL_IF_CONTENT_SCROLLS);
        addView(scroll, new LayoutParams(-1, -1, Gravity.CENTER));
        panel = new LinearLayout(c);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setGravity(Gravity.CENTER_VERTICAL);
        panel.setPadding(dp(18), dp(24), dp(18), dp(24));
        scroll.addView(panel, new LayoutParams(-1, -2));

        LinearLayout head = row();
        head.addView(badge(icon, tint, 48));
        head.addView(space(12));
        LinearLayout labels = column();
        labels.addView(Ui.text(c, title, 24, Ui.TXT, true));
        subtitle = Ui.text(c, detail, 13, Ui.MUT, false);
        subtitle.setPadding(0, dp(2), 0, 0);
        subtitle.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        labels.addView(subtitle);
        head.addView(labels, weight());
        panel.addView(head);
        panel.addView(space(22));
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int size = MeasureSpec.getSize(widthSpec);
        scroll.getLayoutParams().width = size > dp(540) ? dp(540) : LayoutParams.MATCH_PARENT;
        super.onMeasure(widthSpec, heightSpec);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (Ui.motion(getContext())) {
            panel.setAlpha(0f);
            panel.setTranslationY(dp(14));
            panel.animate().alpha(1f).translationY(0).setInterpolator(new DecelerateInterpolator(1.5f))
                    .setDuration(240).start();
        }
    }

    @Override protected void onDetachedFromWindow() {
        backdrop.stop();
        panel.animate().cancel();
        super.onDetachedFromWindow();
    }

    final LinearLayout row() {
        LinearLayout row = new LinearLayout(getContext());
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setBaselineAligned(false);
        return row;
    }

    final LinearLayout column() {
        LinearLayout box = new LinearLayout(getContext());
        box.setOrientation(LinearLayout.VERTICAL);
        return box;
    }

    final FrameLayout badge(String name, int color, int size) {
        FrameLayout badge = new FrameLayout(getContext());
        badge.setLayoutParams(new LinearLayout.LayoutParams(dp(size), dp(size)));
        badge.setBackground(Ui.card(size / 3, tint(color), 0, 0));
        int d = Math.round(size * .56f);
        badge.addView(Ui.icon(getContext(), name, d, color), new LayoutParams(dp(d), dp(d), Gravity.CENTER));
        return badge;
    }

    final TextView button(String label, boolean primary) {
        TextView b = Ui.text(getContext(), label, 15, primary ? Ui.WHITE : Ui.BLUE, true);
        b.setGravity(Gravity.CENTER);
        b.setMinHeight(dp(48));
        b.setPadding(dp(10), dp(10), dp(10), dp(10));
        b.setBackground(primary ? Ui.card(15, Ui.BLUE, 0, 0) : Ui.glass(15));
        Ui.pressable(b);
        return b;
    }

    final int tint(int color) { return 0x16000000 | (color & 0xFFFFFF); }
    final LinearLayout.LayoutParams weight() { return new LinearLayout.LayoutParams(0, -2, 1f); }
    final int dp(float n) { return Ui.dp(getContext(), n); }
    final View space(int n) { return Ui.spacer(getContext(), n); }
}
