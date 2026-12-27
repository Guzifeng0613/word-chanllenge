package com.guzifeng.worddungeon.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.view.View;

/** 实际生命值立即更新。丢失的血量、高光及回血扫光只绘制在当前血条内。 */
public class HpBar extends View {
    private static final int LOSS_HOLD_MS = 66;
    private static final int LOSS_END_MS = 232;
    private static final int HEAL_MS = 146;
    private static final int FLASH_MS = 105;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int bg;
    private int fg;
    private float ratio = 1f, from = 1f;
    private long changeAt = -1, flashAt = -1;
    private boolean dynamicColor, critical;

    public HpBar(Context c, int fg, int bg) {
        super(c);
        this.fg = fg;
        this.bg = bg;
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    public void setRatio(float r) {
        if (Float.isNaN(r)) return;
        float next = Math.max(0f, Math.min(1f, r));
        if (next == ratio) return;
        long now = SystemClock.uptimeMillis();
        // 连续受击时从上一段还看得见的残影继续扣。新敌人从零重置到满血时不播放回血。
        boolean animate = ratio > 0 && isShown() && Ui.motion(getContext());
        from = next < ratio ? lossEdge(now) : ratio;
        ratio = next;
        changeAt = animate ? now : -1;
        flashAt = -1;
        invalidate();
    }

    public void setColor(int color) {
        if (fg == color) return;
        fg = color;
        invalidate();
    }

    public void setDynamicColor(boolean enabled) {
        if (dynamicColor == enabled) return;
        dynamicColor = enabled;
        invalidate();
    }

    public void setCritical(boolean enabled) {
        if (critical == enabled) return;
        critical = enabled;
        invalidate();
    }

    /** 护盾完全吸收时也可短暂闪光，不虚构损失。 */
    public void flashHit() {
        if (!isShown() || !Ui.motion(getContext())) return;
        flashAt = SystemClock.uptimeMillis();
        invalidate();
    }

    private float lossEdge(long now) {
        if (changeAt < 0 || from <= ratio) return ratio;
        long elapsed = now - changeAt;
        if (elapsed <= LOSS_HOLD_MS) return from;
        if (elapsed >= LOSS_END_MS) return ratio;
        float p = (elapsed - LOSS_HOLD_MS) / (float) (LOSS_END_MS - LOSS_HOLD_MS);
        return from + (ratio - from) * p * p * (3f - 2f * p);
    }

    @Override protected void onDetachedFromWindow() {
        changeAt = flashAt = -1;
        super.onDetachedFromWindow();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float h = getHeight(), w = getWidth(), radius = h / 2;
        if (h <= 0 || w <= 0) return;
        long now = SystemClock.uptimeMillis();
        paint.setColor(critical ? 0xFFFFE1E2 : bg);
        canvas.drawRoundRect(0, 0, w, h, radius, radius, paint);

        boolean loss = from > ratio;
        if (changeAt >= 0 && now - changeAt >= (loss ? LOSS_END_MS : HEAL_MS)) changeAt = -1;
        if (flashAt >= 0 && now - flashAt >= FLASH_MS) flashAt = -1;
        float flash = flashAt < 0 ? 0f : 1f - (now - flashAt) / (float) FLASH_MS;
        float end = ratio > 0 ? Math.max(1f, w * ratio) : 0;

        if (loss && changeAt >= 0) {
            // 先画整段旧血量，再以实色覆盖仍然保留的部分，窄屏上也能看清分界。
            float edge = w * lossEdge(now);
            float fade = Math.min(1f, (LOSS_END_MS - (now - changeAt)) / 74f);
            paint.setColor(0xFFFFAB20);
            paint.setAlpha(Math.round(255 * fade));
            canvas.drawRoundRect(0, 0, edge, h, radius, radius, paint);
            if (edge > h) {
                paint.setColor(0xFFFFE5A3);
                paint.setAlpha(Math.round(205 * fade));
                canvas.drawRoundRect(radius, h * .12f, edge - radius, h * .40f, radius, radius, paint);
            }
        }
        if (end > 0) {
            int color = dynamicColor ? ratio <= .30f ? Ui.RED : ratio <= .55f ? Ui.GOLD : Ui.GREEN : fg;
            paint.setColor(color);
            canvas.drawRoundRect(0, 0, end, h, radius, radius, paint);
            if (!loss && changeAt >= 0) {
                float p = (now - changeAt) / (float) HEAL_MS;
                float start = w * from;
                float edge = start + (end - start) * p * (2 - p);
                paint.setColor(0xFF53F3B7);
                paint.setAlpha(Math.round(215 * (1 - p)));
                canvas.drawRoundRect(start, 0, end, h, radius, radius, paint);
                shine(canvas, edge, h, end, 1 - p);
            }
            if (flash > 0) {
                paint.setColor(Ui.WHITE);
                paint.setAlpha(Math.round(100 * flash * flash));
                canvas.drawRoundRect(0, 0, end, h, radius, radius, paint);
                shine(canvas, end - radius, h, end, flash);
            }
        }
        // 零生命时仍要画完最后一帧，确保金色残影彻底清空。
        if (changeAt >= 0 || flashAt >= 0) postInvalidateOnAnimation();
    }

    private void shine(Canvas canvas, float x, float height, float end, float strength) {
        float radius = height * .34f;
        float center = Math.max(0, Math.min(x, end));
        paint.setColor(Ui.WHITE);
        paint.setAlpha(Math.round(240 * strength));
        canvas.drawRoundRect(Math.max(0, center - radius), height * .08f,
                Math.min(end, center + radius), height * .92f, radius, radius, paint);
    }
}
