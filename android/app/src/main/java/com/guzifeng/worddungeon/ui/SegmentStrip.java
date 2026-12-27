package com.guzifeng.worddungeon.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.LinearLayout;
import android.widget.TextView;

/** 分段选择器。只平移白色底片，文字保留原生排版和无障碍焦点。 */
final class SegmentStrip extends LinearLayout {
    interface Listener { void select(int index); }

    private final GradientDrawable highlight = Ui.segment(true);
    private final TextView[] titles;
    private final TextView[] details;
    private int selected = -1;
    private float position;
    private ValueAnimator glide;

    SegmentStrip(Context c, String[] names, int index, Listener listener) {
        this(c, names, null, index, listener);
    }

    SegmentStrip(Context c, String[] names, String[] captions, int index, Listener listener) {
        super(c);
        int inset = Ui.dp(c, 3);
        setPadding(inset, inset, inset, inset);
        setBackground(Ui.card(14, Ui.BG_PILL, 0, 0));
        setBaselineAligned(false);
        setGravity(Gravity.CENTER_VERTICAL);
        setWillNotDraw(false);
        titles = new TextView[names.length];
        details = new TextView[names.length];
        for (int i = 0; i < names.length; i++) {
            final int slot = i;
            LinearLayout tab = new LinearLayout(c);
            tab.setOrientation(VERTICAL);
            tab.setGravity(Gravity.CENTER);
            tab.setMinimumHeight(Ui.dp(c, captions == null ? 44 : 56));
            tab.setPadding(1, Ui.dp(c, 5), 1, Ui.dp(c, 5));
            titles[i] = Ui.text(c, names[i], names.length > 4 ? 13 : 14, Ui.TXT, true);
            titles[i].setGravity(Gravity.CENTER);
            tab.addView(titles[i]);
            if (captions != null) {
                details[i] = Ui.text(c, captions[i], 11.5f, Ui.MUT, false);
                details[i].setGravity(Gravity.CENTER);
                details[i].setPadding(0, Ui.dp(c, 2), 0, 0);
                tab.addView(details[i]);
            }
            tab.setFocusable(true);
            Ui.pressable(tab);
            tab.setOnClickListener(v -> {
                if (selected == slot) return;
                setIndex(slot, true);
                listener.select(slot);
            });
            addView(tab, new LayoutParams(0, -2, 1f));
        }
        setIndex(index, false);
    }

    void setCaption(int i, String caption) { details[i].setText(caption); }

    void setIndex(int index, boolean animate) {
        if (index == selected) return;
        if (glide != null) glide.cancel();
        selected = index;
        for (int i = 0; i < titles.length; i++) {
            boolean on = index == i;
            getChildAt(i).setSelected(on);
            titles[i].setTextColor(on ? Ui.BLUE : Ui.MUT);
            if (details[i] != null) details[i].setTextColor(on ? Ui.CYAN : Ui.MUT);
        }
        if (animate && index >= 0 && isLaidOut() && Ui.motion(getContext())) {
            glide = ValueAnimator.ofFloat(position, index);
            glide.setDuration(205);
            glide.setInterpolator(new DecelerateInterpolator(1.8f));
            glide.addUpdateListener(a -> {
                position = (float) a.getAnimatedValue();
                invalidate();
            });
            glide.start();
        } else {
            position = index;
            invalidate();
        }
    }

    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        if (selected < 0) return;
        float slot = (getWidth() - getPaddingLeft() - getPaddingRight()) / (float) getChildCount();
        float at = getLayoutDirection() == LAYOUT_DIRECTION_RTL ? getChildCount() - 1 - position : position;
        int x = getPaddingLeft() + Math.round(slot * at);
        highlight.setBounds(x, getPaddingTop(), x + Math.round(slot), getHeight() - getPaddingBottom());
        highlight.draw(c);
    }

    @Override protected void onDetachedFromWindow() {
        if (glide != null) glide.cancel();
        position = selected;
        super.onDetachedFromWindow();
    }
}
