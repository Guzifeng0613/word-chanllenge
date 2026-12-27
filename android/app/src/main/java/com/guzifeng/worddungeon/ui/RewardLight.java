package com.guzifeng.worddungeon.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;

/** 卡面与战报共用的局部光效。渐变、位置矩阵和星芒路径只创建一次。 */
final class RewardLight {
    private static final float[] DX = {-.72f, .57f, .93f, -.96f, .18f, -.49f, .78f, -.08f};
    private static final float[] DY = {-.69f, -.82f, .37f, .28f, .98f, .87f, -.63f, -1f};
    private final Paint sheen = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF inset = new RectF();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix position = new Matrix();
    private final Path star = new Path();
    private final float unit, band;
    private final int accent;

    RewardLight(Context c, int accent) {
        this.accent = accent;
        unit = c.getResources().getDisplayMetrics().density;
        band = 54 * unit;
        int tint = accent & 0xffffff;
        sheen.setShader(new LinearGradient(-band, 0, band, band * .64f,
                new int[]{tint, 0x33ffffff, 0x99ffffff, 0x42ffffff, tint | 0x26000000, tint},
                new float[]{0, .30f, .46f, .50f, .60f, 1}, Shader.TileMode.CLAMP));
        rim.setStyle(Paint.Style.STROKE);
        rim.setStrokeWidth(1.5f * unit);
        rim.setShader(new LinearGradient(-band, 0, band, band * .64f,
                new int[]{tint, tint | 0x61000000, 0xffffffff, tint | 0x99000000, tint},
                new float[]{0, .35f, .46f, .55f, 1}, Shader.TileMode.CLAMP));
        star.moveTo(0, -1);
        star.quadTo(.1f, -.12f, .84f, 0);
        star.quadTo(.1f, .12f, 0, 1);
        star.quadTo(-.1f, .12f, -.84f, 0);
        star.quadTo(-.1f, -.12f, 0, -1);
        star.close();
    }

    void sweep(Canvas canvas, RectF area, float radius, float t) {
        if (t <= 0 || t >= 1) return;
        float outside = band * 1.25f + area.height() * .20f;
        float x = area.left - outside + t * (area.width() + outside * 2);
        position.setTranslate(x, area.centerY() - band * .32f);
        sheen.getShader().setLocalMatrix(position);
        rim.getShader().setLocalMatrix(position);
        // 强反射只经过卡边，文字区域留一层较浅的光。
        float fade = Math.min(1, Math.min(t, 1 - t) * 8);
        sheen.setAlpha((int) (115 * fade));
        canvas.drawRoundRect(area, radius, radius, sheen);
        inset.set(area);
        inset.inset(unit, unit);
        rim.setAlpha((int) (255 * fade));
        canvas.drawRoundRect(inset, radius - unit, radius - unit, rim);
    }

    void burst(Canvas canvas, float x, float y, float radius, float t, int count) {
        if (t <= 0 || t >= 1) return;
        float ease = 1 - (1 - t) * (1 - t);
        paint.setColor(accent);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(unit * (1.6f - t));
        paint.setAlpha((int) (142 * (1 - ease)));
        canvas.drawCircle(x, y, radius * (.78f + .62f * ease), paint);
        paint.setStyle(Paint.Style.FILL);
        for (int i = 0; i < Math.min(count, DX.length); i++) {
            float p = t * 1.3f - .10f * (i % 4);
            if (p <= 0 || p >= 1) continue;
            float fade = 4f * p * (1f - p);
            float r = radius * (.83f + (.51f + .09f * (i % 3)) * p * (2 - p));
            float cx = x + DX[i] * r;
            float cy = y + DY[i] * r - p * p * 5 * unit;
            paint.setColor((i & 1) == 0 ? accent : 0xffffaf22);
            paint.setAlpha((int) (245 * fade));
            if (i % 3 == 2) {
                canvas.drawCircle(cx, cy, unit * 1.75f * fade, paint);
            } else {
                float size = (i == 0 ? 6 : 4.5f) * unit * fade;
                canvas.save();
                canvas.translate(cx, cy);
                canvas.scale(size, size);
                canvas.drawPath(star, paint);
                canvas.restore();
            }
        }
    }
}
