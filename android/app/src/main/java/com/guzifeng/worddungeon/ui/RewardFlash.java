package com.guzifeng.worddungeon.ui;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.LinearInterpolator;

/** 短暂附着在 ViewOverlay 上的奖励反馈，不新增触摸层。承载页离开时立即清理。 */
final class RewardFlash extends Drawable implements View.OnAttachStateChangeListener {
    private final ValueAnimator timer = ValueAnimator.ofFloat(0, 1);
    private final ViewGroup host;
    private final View owner;
    private final RewardLight light;
    private final RectF area;
    private final Paint disk = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Symbol check;
    private final float x, y, unit, radius;
    private final int count;
    private float phase;

    static void acquired(ViewGroup host, View sheet, Rect origin, int accent) {
        if (sheet != null && sheet.isAttachedToWindow() && host.getWidth() > 0) {
            new RewardFlash(host, sheet, origin, accent, 6, true);
        }
    }

    static RewardFlash shine(ViewGroup card, View anchor, int accent, int count) {
        Rect icon = new Rect();
        anchor.getDrawingRect(icon);
        card.offsetDescendantRectToMyCoords(anchor, icon);
        return new RewardFlash(card, card, icon, accent, count, false);
    }

    private RewardFlash(ViewGroup host, View owner, Rect origin, int color, int count, boolean pickup) {
        this.host = host;
        this.owner = owner;
        this.count = count;
        unit = host.getResources().getDisplayMetrics().density;
        x = origin.exactCenterX();
        y = origin.exactCenterY();
        radius = pickup ? 18 * unit : origin.height() * .48f;
        light = new RewardLight(host.getContext(), color);
        area = new RectF(0, 0, host.getWidth(), host.getHeight());
        if (pickup) {
            disk.setColor(color);
            check = new Symbol("check", 20, Ui.WHITE);
            int d = Math.round(unit * 10);
            check.setBounds(-d, -d, d, d);
        } else {
            check = null;
        }
        setBounds(0, 0, host.getWidth(), host.getHeight());
        owner.addOnAttachStateChangeListener(this);
        host.getOverlay().add(this);
        timer.setDuration(pickup ? 310 : 560);
        timer.setInterpolator(new LinearInterpolator());
        timer.addUpdateListener(a -> {
            phase = a.getAnimatedFraction();
            invalidateSelf();
        });
        timer.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animation) {
                owner.removeOnAttachStateChangeListener(RewardFlash.this);
                host.getOverlay().remove(RewardFlash.this);
            }
        });
        timer.start();
    }

    void cancel() { timer.cancel(); }
    @Override public void onViewAttachedToWindow(View v) {}
    @Override public void onViewDetachedFromWindow(View v) { cancel(); }

    @Override public void draw(Canvas c) {
        if (check == null) {
            light.sweep(c, area, unit * 21, phase * 1.3f);
            light.burst(c, x, y, radius, phase, count);
            return;
        }
        float lift = unit * 15 * (1 - (1 - phase) * (1 - phase));
        light.burst(c, x, y - lift, radius, phase, count);
        float scale = .91f + .18f * (float) Math.sin(phase * Math.PI);
        int alpha = (int) (255 * Math.min(1, (1 - phase) * 2));
        c.save();
        c.translate(x, y - lift);
        c.scale(scale, scale);
        disk.setAlpha(alpha);
        c.drawCircle(0, 0, radius, disk);
        check.setAlpha(alpha);
        check.draw(c);
        c.restore();
    }

    @Override public void setAlpha(int alpha) { disk.setAlpha(alpha); }
    @Override public void setColorFilter(ColorFilter filter) { disk.setColorFilter(filter); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
