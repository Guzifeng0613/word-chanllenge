package com.guzifeng.worddungeon.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.SystemClock;
import android.view.View;

/** 逐帧绘制的区域仅在按下位置和受击头像附近。所有粒子复用，最后一帧立即停绘。 */
final class BattleEffects extends View {
    private static final int CONTACT_MS = 100;
    private static final int STRIKE_MS = 155;
    private final Paint brush = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path slash = new Path();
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
            brush.setStrokeWidth(density * (3 - t * 2));
            brush.setColor(contactColor);
            brush.setAlpha(Math.round(196 * (1 - t)));
            c.drawCircle(touchX, touchY, density * (8 + 15 * t), brush);
            // 触点先紧后松。让选中的答案留在原位，视线沿着冲击线回到敌人。
            float inner = density * (6 + 13 * t);
            float outer = inner + density * 9 * (1 - t);
            for (int i = 0; i < 4; i++) {
                float sx = (i & 1) == 0 ? .8f : -.8f;
                float sy = (i & 2) == 0 ? .6f : -.6f;
                c.drawLine(touchX + sx * inner, touchY + sy * inner,
                        touchX + sx * outer, touchY + sy * outer, brush);
            }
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
            if (t < .78f) {
                // 斩痕在第一帧达到最亮，重击追加交叉斩。只在头像内绘制，不遮挡题目。
                int alpha = Math.round(255 * (1 - t * t / (.78f * .78f)));
                float reach = density * (strong ? 30 : 26) * (.82f + .18f * ease);
                float half = density * (strong ? 5f : 3.7f) * (1 - t);
                c.save();
                c.translate(centerX, centerY);
                c.rotate(-38);
                blade(c, reach, half, alpha);
                if (strong) {
                    c.rotate(88);
                    blade(c, reach * .77f, half * .76f, alpha);
                }
                c.restore();
            }
        }
        if (active) postInvalidateOnAnimation();
    }

    private void blade(Canvas canvas, float reach, float half, int alpha) {
        slash.rewind();
        slash.moveTo(-reach, 0);
        slash.lineTo(0, -half);
        slash.lineTo(reach, 0);
        slash.lineTo(-half, half);
        slash.close();
        brush.setStyle(Paint.Style.FILL);
        brush.setColor(strong ? 0xFFFFB124 : accent);
        brush.setAlpha(alpha);
        canvas.drawPath(slash, brush);
        brush.setColor(Ui.WHITE);
        brush.setAlpha(alpha);
        brush.setStrokeWidth(Math.max(density, half * .72f));
        canvas.drawLine(-reach * .74f, 0, reach * .86f, 0, brush);
    }

    @Override protected void onDetachedFromWindow() {
        contactAt = chargeAt = strikeAt = 0;
        super.onDetachedFromWindow();
    }
}
