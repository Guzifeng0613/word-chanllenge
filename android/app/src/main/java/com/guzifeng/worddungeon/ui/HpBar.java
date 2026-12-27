package com.guzifeng.worddungeon.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/** 仅重绘自身的圆角血条。血量、受击和濒死提示共用一次短动画。 */
public class HpBar extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final ValueAnimator change = ValueAnimator.ofFloat(0f, 1f);
    private final int bg;
    private int fg;
    private float ratio = 1f, from = 1f, target = 1f;
    private float flash;
    private boolean dynamicColor, critical, hit;

    public HpBar(Context c, int fg, int bg) {
        super(c);
        this.fg = fg;
        this.bg = bg;
        change.setDuration(150);
        change.setInterpolator(Ui.EASE);
        change.addUpdateListener(a -> {
            float p = a.getAnimatedFraction();
            ratio = hit && target < from ? target : from + (target - from) * p;
            flash = hit ? 1f - p : 0f;
            invalidate();
        });
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    public void setRatio(float r) {
        float next = Math.max(0f, Math.min(1f, r));
        if (next == target) return;
        target = next;
        animateToTarget(false);
    }

    private void animateToTarget(boolean withHit) {
        change.cancel();
        if (!isShown() || !Ui.motion(getContext())) {
            ratio = target;
            flash = 0;
            invalidate();
            return;
        }
        hit = withHit;
        from = ratio;
        flash = hit ? 1f : 0f;
        change.start();
    }

    public void setColor(int color) { fg = color; invalidate(); }
    public void setDynamicColor(boolean enabled) { dynamicColor = enabled; invalidate(); }
    public void setCritical(boolean enabled) { critical = enabled; invalidate(); }

    public void flashHit() {
        if (change.isStarted()) {
            hit = true;
            flash = 1f;
            ratio = target;
            invalidate();
        } else animateToTarget(true);
    }

    @Override protected void onDetachedFromWindow() {
        change.cancel();
        ratio = target;
        flash = 0;
        super.onDetachedFromWindow();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float h = getHeight(), w = getWidth(), radius = h / 2;
        paint.setColor(critical ? 0xFFFFE1E2 : bg);
        canvas.drawRoundRect(0, 0, w, h, radius, radius, paint);
        if (flash > 0 && from > target) {
            // 当前生命立即落在真实值，刚刚扣掉的一段单独拖尾。
            paint.setColor(0xFFFFAD36);
            paint.setAlpha(Math.round(235 * flash));
            canvas.drawRoundRect(0, 0, w * (target + (from - target) * flash), h, radius, radius, paint);
        }
        if (ratio <= 0) return;
        int color = dynamicColor ? ratio <= .30f ? Ui.RED : ratio <= .55f ? Ui.GOLD : Ui.GREEN : fg;
        paint.setColor(color);
        paint.setAlpha(Math.round(255 - flash * 55));
        // 只剩最后一点生命时也要能看见填充。
        float end = Math.max(1f, w * ratio);
        canvas.drawRoundRect(0, 0, end, h, radius, radius, paint);
    }
}
