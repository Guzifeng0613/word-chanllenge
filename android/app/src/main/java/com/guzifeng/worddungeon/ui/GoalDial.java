package com.guzifeng.worddungeon.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** 首页的三项目标和结算页的正确率共用轻量进度环。复用画笔和边界，计数文本只在数据变化时更新。 */
final class GoalDial extends FrameLayout {
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF oval = new RectF();
    private final float[] progress;
    private final int[] colors;
    private final TextView percentage;
    private final TextView caption;
    private final float valueSize, captionSize;
    private ValueAnimator animator;

    GoalDial(Context context, String description, int... colors) {
        super(context);
        this.colors = colors;
        progress = new float[colors.length];
        setWillNotDraw(false);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        LinearLayout label = new LinearLayout(context);
        label.setOrientation(LinearLayout.VERTICAL);
        percentage = Ui.text(context, "—", description == null ? 14 : 21, Ui.TXT, true);
        percentage.setGravity(Gravity.CENTER);
        label.addView(percentage);
        valueSize = percentage.getTextSize();
        caption = description == null ? null : Ui.text(context, description, 12, Ui.MUT, false);
        if (caption != null) {
            caption.setGravity(Gravity.CENTER);
            label.addView(caption);
        }
        captionSize = caption == null ? 0 : caption.getTextSize();
        addView(label, new LayoutParams(-2, -2, Gravity.CENTER));
    }

    void setPercent(int value) {
        percentage.setText(value + "%");
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        // 环中心尺寸有限。大字体只在文字将碰到内圈时缩小，外部数字保持系统字号。
        float side = Math.min(MeasureSpec.getSize(widthSpec), MeasureSpec.getSize(heightSpec));
        if (side > 0) {
            if (caption == null) {
                fit(percentage, Math.min(valueSize, side * .21f), side * .44f);
            } else {
                fit(percentage, Math.min(valueSize, side * .255f), side * .70f);
                fit(caption, Math.min(captionSize, side * .15f), side * .60f);
            }
        }
        super.onMeasure(widthSpec, heightSpec);
    }

    private static void fit(TextView text, float nominal, float available) {
        float width = text.getPaint().measureText(text.getText().toString());
        float current = text.getTextSize();
        float size = width > 0 ? Math.min(nominal, current * available / width) : nominal;
        if (Math.abs(current - size) > .25f) text.setTextSize(TypedValue.COMPLEX_UNIT_PX, size);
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
        animator.setInterpolator(Ui.EASE);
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
        if (animator != null) {
            animator.end();
            animator = null;
        }
        super.onDetachedFromWindow();
    }
}
