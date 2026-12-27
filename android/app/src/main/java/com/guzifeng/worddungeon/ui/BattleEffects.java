package com.guzifeng.worddungeon.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.view.View;

/** 逐帧绘制的区域仅在按下位置和受击头像附近。所有粒子复用，最后一帧立即停绘。 */
final class BattleEffects extends View {
    private static final int CONTACT_MS = 100;
    private static final int STRIKE_MS = 155;
    private final Paint brush = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float[] dx = new float[18], dy = new float[18];
    private final float density;
    private float touchX, touchY, centerX, centerY;
    private long contactAt, chargeAt, strikeAt;
    private int contactColor, accent, shards;
    private boolean strong, defeated;

    BattleEffects(Context context) {
        super(context);
        density = getResources().getDisplayMetrics().density;
        brush.setStrokeCap(Paint.Cap.ROUND);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    void contact(float x, float y, int color) {
        if (!Ui.motion(getContext())) return;
        touchX = x;
        touchY = y;
        contactColor = color;
        contactAt = SystemClock.uptimeMillis();
        invalidate();
    }

    void charge(float x, float y) {
        if (!Ui.motion(getContext())) return;
        centerX = x;
        centerY = y;
        chargeAt = SystemClock.uptimeMillis();
        invalidate();
    }

    void strike(float x, float y, boolean heavy, boolean lethal, int color) {
        if (!Ui.motion(getContext())) return;
        centerX = x;
        centerY = y;
        accent = color;
        strong = heavy;
        defeated = lethal;
        shards = lethal ? 18 : heavy ? 14 : 9;
        float radius = density * (lethal ? 48 : heavy ? 43 : 35);
        for (int i = 0; i < shards; i++) {
            double angle = (i + Math.random() * .5) * 2 * Math.PI / shards;
            float distance = radius * (.68f + .32f * (float) Math.random());
            dx[i] = (float) Math.cos(angle) * distance;
            dy[i] = (float) Math.sin(angle) * distance * .82f;
        }
        chargeAt = 0;
        strikeAt = SystemClock.uptimeMillis();
        invalidate();
    }

    @Override protected void onDraw(Canvas c) {
        long now = SystemClock.uptimeMillis();
        boolean active = false;
        brush.setStyle(Paint.Style.STROKE);
        if (contactAt != 0 && now - contactAt < CONTACT_MS) {
            active = true;
            float t = (now - contactAt) / (float) CONTACT_MS;
            brush.setStrokeWidth(density * 2);
            brush.setColor(contactColor);
            brush.setAlpha(Math.round(196 * (1 - t)));
            c.drawCircle(touchX, touchY, density * (8 + 15 * t), brush);
        }
        if (chargeAt != 0 && now - chargeAt < CONTACT_MS) {
            active = true;
            float t = (now - chargeAt) / (float) CONTACT_MS;
            brush.setColor(Ui.BLUE);
            brush.setAlpha(Math.round(174 * (1 - t)));
            brush.setStrokeWidth(density * 2.4f);
            c.drawCircle(centerX, centerY, density * (28 - 15 * t), brush);
        }
        if (strikeAt != 0 && now - strikeAt < STRIKE_MS) {
            active = true;
            float t = (now - strikeAt) / (float) STRIKE_MS;
            float ease = t * (2f - t);
            float r = density * (9 + (strong ? 29 : 22) * ease);
            brush.setColor(accent);
            brush.setAlpha(Math.round(205 * (1 - t)));
            brush.setStrokeWidth(density * (strong ? 3.5f : 2f) * (1 - .65f * t));
            c.drawCircle(centerX, centerY, r, brush);
            if (strong) {
                brush.setColor(0xFFFFB234);
                brush.setAlpha(Math.round(195 * (1 - t)));
                brush.setStrokeWidth(density * 1.6f);
                c.drawCircle(centerX, centerY, r * .75f, brush);
            }
            // 第一帧已有打击闪光。尖锐短线向外散开，收尾时缩短并淡出。
            float head = .38f + .62f * ease;
            float tail = head - .28f * (1 - t);
            for (int i = 0; i < shards; i++) {
                brush.setColor(i % 3 == 0 ? Ui.WHITE : defeated && i % 2 == 0 ? 0xFFFFAD2D : accent);
                brush.setAlpha(Math.round(255 * (1 - t * t)));
                brush.setStrokeWidth(density * (i % 3 == 0 ? 3.1f : 1.9f));
                c.drawLine(centerX + dx[i] * tail, centerY + dy[i] * tail,
                        centerX + dx[i] * head, centerY + dy[i] * head, brush);
            }
            if (t < .45f) {
                brush.setColor(Ui.WHITE);
                brush.setAlpha(Math.round(240 * (1 - t / .45f)));
                brush.setStrokeWidth(density * (strong ? 4 : 2));
                float w = density * (strong ? 22 : 15);
                c.drawLine(centerX - w, centerY + w * .65f, centerX + w, centerY - w * .65f, brush);
            }
        }
        if (active) postInvalidateOnAnimation();
    }

    @Override protected void onDetachedFromWindow() {
        contactAt = chargeAt = strikeAt = 0;
        super.onDetachedFromWindow();
    }
}
