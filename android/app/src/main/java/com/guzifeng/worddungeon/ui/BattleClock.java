package com.guzifeng.worddungeon.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Handler;
import android.os.SystemClock;
import android.view.View;
import android.widget.TextView;

/**
 * 问题倒计时。截止时刻为唯一时间源，帧率、主线程繁忙或调整窗口不会改变答题时间。
 * 数字只在值变化时更新，进度只重画自身，避免每帧重新测量整张题目卡。
 */
final class BattleClock extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextView label;
    private final Handler main;
    private final Runnable timeout;
    private final Runnable tick = this::tick;
    private long duration, left, deadline;
    private boolean running, smooth;
    private int tickSecond;

    BattleClock(Context c, Handler handler, TextView label, Runnable onTimeout) {
        super(c);
        main = handler;
        this.label = label;
        timeout = onTimeout;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    void start(double seconds) {
        stop();
        duration = left = Math.max(0L, Math.round(seconds * 1000));
        tickSecond = -1;
        smooth = Ui.motion(getContext());
        int visibility = duration == 0 ? GONE : VISIBLE;
        setVisibility(visibility);
        label.setVisibility(visibility);
        if (duration > 0) resume();
    }

    void resume() {
        if (running || duration == 0) return;
        running = true;
        deadline = SystemClock.uptimeMillis() + left;
        tick();
    }

    double stop() {
        left = remaining();
        running = false;
        main.removeCallbacks(tick);
        main.removeCallbacks(timeout);
        label.setTextColor(Ui.MUT);
        invalidate();
        return left / 1000d;
    }

    private long remaining() {
        return running ? Math.max(0, deadline - SystemClock.uptimeMillis()) : left;
    }

    private void tick() {
        if (!running) return;
        left = remaining();
        boolean danger = left <= 2000;
        int seconds = (int) ((left + 999) / 1000);
        int tenths = (int) ((left + 99) / 100);
        if (danger && seconds != tickSecond && seconds > 0) {
            tickSecond = seconds;
            Sfx.play(getContext(), Sfx.TICK);
        }
        label.setTextColor(danger ? Ui.RED : Ui.BLUE);
        label.setText(danger ? (tenths / 10) + "." + (tenths % 10) + " 秒" : seconds + " 秒");
        invalidate();
        if (left <= 0) {
            main.postDelayed(timeout, 60);
        } else {
            long unit = danger ? 100 : 1000;
            main.postDelayed(tick, (left - 1) % unit + 1);
        }
    }

    @Override protected void onDraw(Canvas canvas) {
        float w = getWidth(), h = getHeight(), r = h / 2;
        long time = remaining();
        paint.setColor(Ui.BG_PILL);
        canvas.drawRoundRect(0, 0, w, h, r, r, paint);
        if (time <= 0 || duration == 0) return;
        paint.setColor(time <= 2000 ? Ui.RED : Ui.BLUE);
        canvas.drawRoundRect(0, 0, w * time / duration, h, r, r, paint);
        if (smooth && running) postInvalidateOnAnimation();
    }

    @Override protected void onDetachedFromWindow() {
        stop();
        super.onDetachedFromWindow();
    }
}
