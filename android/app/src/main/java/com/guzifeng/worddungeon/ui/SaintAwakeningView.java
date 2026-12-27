package com.guzifeng.worddungeon.ui;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.Gravity;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Random;

/** 等级和连续打卡均满阶时的首次觉醒。可点按跳过，减少动效时保留静态奖励。 */
public class SaintAwakeningView extends FrameLayout {
    private static final int N = 36;

    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint spark = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float[] x = new float[N], y = new float[N], speed = new float[N], size = new float[N];
    private final ValueAnimator animator = ValueAnimator.ofFloat(0, 1);
    private final Runnable dismiss = this::finish;
    private final LinearLayout message;
    private final int titleMarginX, titleMarginY, introOffset;
    private float progress = .45f;

    public SaintAwakeningView(Context c) {
        super(c);
        titleMarginX = Ui.dp(c, 112);
        titleMarginY = Ui.dp(c, 94);
        introOffset = Ui.dp(c, 8);
        setWillNotDraw(false);
        setBackgroundColor(0xf2f5f8ff);
        setContentDescription("圣者觉醒，词灵圣者，连续打卡 30 天。轻触关闭");
        setOnClickListener(v -> finish());
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeWidth(Ui.dp(c, 1.5f));

        Random random = new Random();
        for (int i = 0; i < N; i++) {
            x[i] = random.nextFloat();
            y[i] = random.nextFloat();
            speed[i] = .10f + random.nextFloat() * .36f;
            size[i] = Ui.dp(c, 1.25f + random.nextFloat() * 1.8f);
        }

        message = new LinearLayout(c);
        message.setOrientation(LinearLayout.VERTICAL);
        message.setGravity(Gravity.CENTER);
        ImageView badge = Ui.icon(c, "crown", 41, Ui.GOLD);
        badge.setScaleType(ImageView.ScaleType.CENTER);
        badge.setBackground(Ui.gradient(999, 0xfffff7d4, 0xffffcf71, 45));
        message.addView(badge, Ui.dp(c, 82), Ui.dp(c, 82));
        message.addView(Ui.spacer(c, 17));
        TextView title = Ui.text(c, "圣者觉醒", 32, Ui.TXT, true);
        title.setGravity(Gravity.CENTER);
        message.addView(title);
        message.addView(Ui.spacer(c, 6));
        TextView caption = Ui.text(c, "词灵圣者 · 连续打卡 30 天", 15, Ui.PURPLE, true);
        caption.setGravity(Gravity.CENTER);
        message.addView(caption);
        addView(message, new LayoutParams(-1, -2, Gravity.CENTER));
    }

    public void play(FrameLayout host) {
        host.addView(this, new LayoutParams(-1, -1));
        if (!Ui.motion(getContext())) {
            postDelayed(dismiss, 1600);
            return;
        }
        // 约 144ms 淡入淡出。奖励停留期间也始终可以点按跳过。
        setAlpha(.6f);
        animator.setDuration(1600);
        animator.setInterpolator(new LinearInterpolator());
        animator.addUpdateListener(a -> {
            progress = a.getAnimatedFraction();
            float enter = Ui.EASE.getInterpolation(Math.min(1, progress / .09f));
            setAlpha(Math.min(.6f + .4f * enter, (1 - progress) / .09f));
            message.setTranslationY(introOffset * (1 - enter));
            invalidate();
        });
        animator.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animation) { finish(); }
        });
        animator.start();
    }

    @Override protected void onSizeChanged(int w, int h, int oldWidth, int oldHeight) {
        super.onSizeChanged(w, h, oldWidth, oldHeight);
        if (w > 0 && h > 0) {
            glow.setShader(new RadialGradient(w / 2f, h / 2f, Math.min(w, h) * .72f,
                    new int[]{0x99fff8d5, 0x49cfbcff, 0x00eff5ff},
                    new float[]{0, .6f, 1}, Shader.TileMode.CLAMP));
        }
    }

    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        int w = getWidth(), h = getHeight();
        float radius = Math.min(w, h);
        c.drawRect(0, 0, w, h, glow);
        for (int i = 0; i < 2; i++) {
            float t = (progress + i * .5f) % 1;
            ring.setColor(i == 0 ? 0xff9875db : 0xffefb342);
            ring.setAlpha((int) (130 * (1 - t)));
            c.drawCircle(w * .5f, h * .5f, radius * (.25f + .63f * t), ring);
        }
        for (int i = 0; i < N; i++) {
            float px = x[i] * w;
            float py = (1 + y[i] - progress * speed[i]) % 1 * h;
            if (Math.abs(px - w / 2f) < titleMarginX
                    && Math.abs(py - h / 2f) < titleMarginY) continue;
            spark.setColor(i % 3 == 0 ? 0x889777dd : 0xaadd9227);
            c.drawCircle(px, py, size[i], spark);
        }
    }

    private void finish() {
        if (getParent() instanceof FrameLayout) ((FrameLayout) getParent()).removeView(this);
    }

    @Override protected void onDetachedFromWindow() {
        removeCallbacks(dismiss);
        animator.removeAllListeners();
        animator.cancel();
        super.onDetachedFromWindow();
    }
}
