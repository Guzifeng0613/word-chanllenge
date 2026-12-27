package com.guzifeng.worddungeon.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;

/** 首页的三项目标和结算页的正确率共用轻量进度环。复用画笔和边界，计数文本只在数据变化时更新。 */
final class GoalDial extends FrameLayout {
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF oval = new RectF();
    private final float[] progress;
    private final int[] colors;
    private ValueAnimator animator;

    GoalDial(Context context, int... colors) {
        super(context);
        this.colors = colors;
        progress = new float[colors.length];
        setWillNotDraw(false);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
    }

    void setProgress(float... next) {
        if (animator != null) animator.cancel();
        if (java.util.Arrays.equals(progress, next)) return;
        if (!Ui.motion(getContext()) || !isAttachedToWindow()) {
            System.arraycopy(next, 0, progress, 0, progress.length);
            invalidate();
            return;
        }
        float[] start = progress.clone();
        animator = ValueAnimator.ofFloat(0, 1);
        animator.setDuration(425);
        animator.setInterpolator(new PathInterpolator(.2f, .8f, .25f, 1));
        animator.addUpdateListener(a -> {
            float fraction = (float) a.getAnimatedValue();
            for (int i = 0; i < progress.length; i++) {
                progress[i] = start[i] + fraction * (next[i] - start[i]);
            }
            invalidate();
        });
        animator.start();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float size = Math.min(getWidth(), getHeight());
        float line = size * (colors.length == 1 ? .076f : .064f);
        stroke.setStrokeWidth(line);
        for (int i = 0; i < progress.length; i++) {
            float inset = line / 2 + 1 + i * size * .089f;
            oval.set(inset, inset, size - inset, size - inset);
            stroke.setColor(colors[i]);
            stroke.setAlpha(44);
            canvas.drawOval(oval, stroke);
            stroke.setAlpha(255);
            if (progress[i] > 0) canvas.drawArc(oval, -90, 360 * progress[i], false, stroke);
            else canvas.drawPoint(size / 2, inset, stroke);
        }
    }

    @Override protected void onDetachedFromWindow() {
        if (animator != null) animator.end();
        super.onDetachedFromWindow();
    }
}
