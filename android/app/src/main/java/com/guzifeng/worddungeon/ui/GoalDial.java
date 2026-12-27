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
    private final float[] progress, start, target;
    private final int[] colors;
    private final TextView percentage;
    private final TextView caption;
    private final float valueSize, captionSize;
    private int percent = -1;
    private final ValueAnimator animator = ValueAnimator.ofFloat(0, 1);

    GoalDial(Context context, String description, int... colors) {
        super(context);
        this.colors = colors;
        progress = new float[colors.length];
        start = new float[colors.length];
        target = new float[colors.length];
        animator.setDuration(150);
        animator.setInterpolator(Ui.EASE);
        animator.addUpdateListener(a -> {
            float fraction = a.getAnimatedFraction();
            for (int i = 0; i < progress.length; i++) {
                progress[i] = start[i] + fraction * (target[i] - start[i]);
            }
            invalidate();
        });
        setWillNotDraw(false);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        LinearLayout label = new LinearLayout(context);
        label.setOrientation(LinearLayout.VERTICAL);
        percentage = Ui.text(context, "—", description == null ? 18 : 21, Ui.TXT, true);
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
        if (percent == value) return;
        percent = value;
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
        if (java.util.Arrays.equals(target, next)) return;
        animator.cancel();
        System.arraycopy(next, 0, target, 0, target.length);
        if (!Ui.motion(getContext()) || !isAttachedToWindow()) {
            System.arraycopy(next, 0, progress, 0, progress.length);
            invalidate();
            return;
        }
        System.arraycopy(progress, 0, start, 0, progress.length);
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
        if (animator.isStarted()) animator.end();
        super.onDetachedFromWindow();
    }
}
