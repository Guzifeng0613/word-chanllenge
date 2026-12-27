package com.guzifeng.worddungeon.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.view.View;

/** 独立的短时战斗特效层。复用粒子，不为一次击杀创建几十个子视图或动画对象。 */
final class BattleEffects extends View {
    static final int FLIGHT_MS = 190;
    private static final int LIFE_MS = 410;
    private final Paint brush = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Spark[] sparks = new Spark[42];
    private final float density;
    private int next;
    private float startX, startY, endX, endY;
    private long flightStart, ringStart;
    private int flightColor, ringColor;

    private static final class Spark {
        float x, y, dx, dy, radius;
        int color;
        long born;
    }

    BattleEffects(Context context) {
        super(context);
        density = getResources().getDisplayMetrics().density;
        for (int i = 0; i < sparks.length; i++) sparks[i] = new Spark();
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    void fly(float x, float y, float ex, float ey, int color) {
        startX = x;
        startY = y;
        endX = ex;
        endY = ey;
        flightColor = color;
        flightStart = SystemClock.uptimeMillis();
        invalidate();
    }

    void ring(int color) {
        if (!Ui.motion(getContext())) return;
        ringColor = color;
        ringStart = SystemClock.uptimeMillis();
        invalidate();
    }

    void burst(float x, float y, int n, int color, float spread) {
        if (!Ui.motion(getContext())) return;
        long now = SystemClock.uptimeMillis();
        for (int i = 0; i < n; i++) {
            double angle = (i + Math.random() * .8) * 2 * Math.PI / n;
            float distance = density * spread * (.55f + .45f * (float) Math.random());
            Spark p = sparks[next];
            next = (next + 1) % sparks.length;
            p.x = x;
            p.y = y;
            p.dx = (float) Math.cos(angle) * distance;
            p.dy = (float) Math.sin(angle) * distance - density * 10;
            p.color = color;
            p.radius = density * (1.8f + (float) Math.random());
            p.born = now;
        }
        invalidate();
    }

    @Override protected void onDraw(Canvas c) {
        long now = SystemClock.uptimeMillis();
        boolean active = false;
        if (flightStart > 0 && now - flightStart < FLIGHT_MS) {
            active = true;
            float fraction = (now - flightStart) / (float) FLIGHT_MS;
            brush.setColor(flightColor);
            for (int i = 0; i < 5; i++) {
                float p = Math.max(0, fraction - i * .035f);
                float arc = density * 44 * p * (1f - p);
                brush.setAlpha(255 - i * 46);
                c.drawCircle(startX + p * (endX - startX) + arc,
                        startY + p * (endY - startY), density * (4.7f - i * .7f), brush);
            }
        }
        if (ringStart > 0 && now - ringStart < LIFE_MS) {
            active = true;
            float p = (now - ringStart) / (float) LIFE_MS;
            brush.setColor(ringColor);
            brush.setStyle(Paint.Style.STROKE);
            brush.setStrokeWidth(density * 2);
            brush.setAlpha((int) (115 * (1 - p)));
            c.drawCircle(getWidth() * .5f, getHeight() * .42f, density * (35 + 90 * p), brush);
            brush.setStyle(Paint.Style.FILL);
        }
        for (Spark s : sparks) {
            if (s.born == 0 || now - s.born >= LIFE_MS) continue;
            active = true;
            float p = (now - s.born) / (float) LIFE_MS;
            float outward = p * (2f - p);
            brush.setColor(s.color);
            brush.setAlpha((int) (225 * (1f - p)));
            c.drawCircle(s.x + s.dx * outward, s.y + s.dy * outward + density * 12 * p * p,
                    s.radius * (1 - p * .6f), brush);
        }
        if (active) postInvalidateOnAnimation();
    }

    @Override protected void onDetachedFromWindow() {
        ringStart = flightStart = 0;
        for (Spark spark : sparks) spark.born = 0;
        super.onDetachedFromWindow();
    }
}
