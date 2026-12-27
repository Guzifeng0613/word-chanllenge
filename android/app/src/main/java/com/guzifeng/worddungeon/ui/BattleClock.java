package com.guzifeng.worddungeon.ui;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.View;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;
import android.widget.TextView;

/**
 * 截止时间只由系统单调时钟决定。进度条平移交给渲染线程，文字只在秒数变化时更新。
 * 暂停、窗口变化或系统缩放动画时，始终按真实剩余时间校准进度。
 */
final class BattleClock extends FrameLayout {
    private static final LinearInterpolator LINEAR = new LinearInterpolator();
    private final View fill;
    private final GradientDrawable tint;
    private final TextView label;
    private final Handler main;
    private final Runnable timeout;
    private final Runnable tick = this::tick;
    private long duration, left, deadline;
    private boolean running, smooth, danger;
    private int tickSecond;

    BattleClock(Context c, Handler handler, TextView label, Runnable onTimeout) {
        super(c);
        main = handler;
        this.label = label;
        timeout = onTimeout;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        setBackground(Ui.pill(Ui.BG_PILL, 0));
        setClipToOutline(true);
        tint = Ui.pill(Ui.BLUE, 0);
        fill = new View(c);
        fill.setBackground(tint);
        addView(fill, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
    }

    void start(double seconds) {
        stop();
        duration = left = Math.max(0L, Math.round(seconds * 1000));
        tickSecond = -1;
        int visibility = duration == 0 ? GONE : VISIBLE;
        setVisibility(visibility);
        label.setVisibility(visibility);
        if (duration > 0) resume();
    }

    void resume() {
        if (running || duration == 0) return;
        running = true;
        deadline = SystemClock.uptimeMillis() + left;
        // A scaled system animation would run ahead of or behind the quiz.
        smooth = Ui.motion(getContext()) && Settings.Global.getFloat(getContext().getContentResolver(),
                Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 1f;
        if (smooth) syncFill();
        tick();
    }

    double stop() {
        left = remaining();
        running = false;
        main.removeCallbacks(tick);
        main.removeCallbacks(timeout);
        label.setTextColor(Ui.MUT);
        syncFill();
        return left / 1000d;
    }

    private long remaining() {
        return running ? Math.max(0, deadline - SystemClock.uptimeMillis()) : left;
    }

    private void syncFill() {
        fill.animate().cancel();
        int width = getWidth();
        if (width == 0 || duration == 0) return;
        long time = remaining();
        fill.setTranslationX(width * (time / (float) duration - 1f));
        if (smooth && running && time > 0) {
            fill.animate().translationX(-width).setInterpolator(LINEAR).setDuration(time).start();
        }
    }

    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (w != oldw) syncFill();
    }

    private void tick() {
        if (!running) return;
        long now = SystemClock.uptimeMillis();
        left = Math.max(0, deadline - now);
        boolean critical = left <= 2000;
        if (critical != danger) {
            danger = critical;
            tint.setColor(danger ? Ui.RED : Ui.BLUE);
        }
        int seconds = (int) ((left + 999) / 1000);
        int tenths = (int) ((left + 99) / 100);
        if (danger && seconds != tickSecond && seconds > 0) {
            tickSecond = seconds;
            Sfx.play(getContext(), Sfx.TICK);
        }
        label.setTextColor(danger ? Ui.RED : Ui.BLUE);
        label.setText(danger ? (tenths / 10) + "." + (tenths % 10) + " 秒" : seconds + " 秒");
        if (!smooth || left == 0) syncFill();
        if (left == 0) {
            main.postDelayed(timeout, 60);
        } else {
            long unit = danger ? 100 : 1000;
            main.postAtTime(tick, now + (left - 1) % unit + 1);
        }
    }

    @Override protected void onDetachedFromWindow() {
        stop();
        super.onDetachedFromWindow();
    }
}
