package com.guzifeng.worddungeon.ui;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/**
 * A diffuse wallpaper behind the translucent controls. All paths and shaders
 * follow the bounds, so a still screen does not request any additional frames.
 */
public final class AmbientBackground extends Drawable {
    private static final int[] LIGHT = {0xA98BCBFF, 0xA797B6FF, 0x9FBCA9F9, 0x9FFBB87D, 0x9FF3999D};
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Path ridge = new Path();
    private final Path lower = new Path();
    private Shader sky, sunlight, crest, lake;
    private int layer;

    public AmbientBackground() {}
    public AmbientBackground(int ignoredParticleCount) {}

    public void setLayer(int floor) {
        int next = Math.min(LIGHT.length - 1, Math.max(0, floor - 1));
        if (next == layer) return;
        layer = next;
        onBoundsChange(getBounds());
        invalidateSelf();
    }

    @Override protected void onBoundsChange(Rect b) {
        float w = b.width(), h = b.height();
        if (w <= 0 || h <= 0) return;
        sky = new LinearGradient(0, 0, 0, h,
                new int[]{0xFFE5F1FF, 0xFFF3F7FE, 0xFFE3EDFF, 0xFFC3DCFA},
                new float[]{0, 0.32f, 0.69f, 1}, Shader.TileMode.CLAMP);
        int hue = LIGHT[layer];
        sunlight = new RadialGradient(0.94f * w, 0.17f * h, Math.min(w, h) * 0.9f,
                hue, hue & 0x00FFFFFF, Shader.TileMode.CLAMP);
        ridge.rewind();
        ridge.moveTo(0, h * 0.48f);
        ridge.cubicTo(w * 0.12f, h * 0.64f, w * 0.61f, h * 0.76f, w, h * 0.61f);
        ridge.lineTo(w, h);
        ridge.lineTo(0, h);
        ridge.close();
        crest = new LinearGradient(0, h * 0.7f, w, h * 0.76f,
                new int[]{0x869FD7FA, 0x38FFFFFF, 0x6079ACFA}, null, Shader.TileMode.CLAMP);
        lower.rewind();
        lower.moveTo(0, h * 0.89f);
        lower.cubicTo(w * 0.34f, h * 0.78f, w * 0.83f, h * 0.84f, w, h * 0.65f);
        lower.lineTo(w, h);
        lower.lineTo(0, h);
        lower.close();
        lake = new LinearGradient(w * 0.8f, h * 0.77f, w * 0.87f, h,
                new int[]{0x94F1FDFF, 0x59B3D6FF, 0xB2D0DCFD}, null, Shader.TileMode.CLAMP);
    }

    @Override public void draw(Canvas canvas) {
        Rect b = getBounds();
        if (b.isEmpty() || sky == null) return;
        canvas.save();
        canvas.translate(b.left, b.top);
        paint.setShader(sky);
        canvas.drawRect(0, 0, b.width(), b.height(), paint);
        paint.setShader(sunlight);
        canvas.drawRect(0, 0, b.width(), b.height(), paint);
        paint.setShader(crest);
        canvas.drawPath(ridge, paint);
        paint.setShader(lake);
        canvas.drawPath(lower, paint);
        canvas.restore();
    }

    public void stop() { /* No frame callbacks are registered. */ }

    @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); invalidateSelf(); }
    @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); invalidateSelf(); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
