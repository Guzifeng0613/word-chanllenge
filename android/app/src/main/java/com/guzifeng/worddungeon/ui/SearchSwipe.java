package com.guzifeng.worddungeon.ui;

import android.content.Context;
import android.view.MotionEvent;
import android.view.ViewConfiguration;

/**
 * 首页下拉与查词顶栏上滑共用方向判定。先让按钮和输入框接收 DOWN，确认拉动后
 * 再向原控件发送 CANCEL。即使子控件请求独占触摸，也能在分发入口观察完整手势。
 */
final class SearchSwipe {
    interface Dispatch { boolean send(MotionEvent event); }

    private final Dispatch normal;
    private final Runnable action;
    private final int direction, slop, threshold;
    private float x, y;
    private boolean watching, consumed;

    SearchSwipe(Context c, boolean down, Dispatch normal, Runnable action) {
        this.normal = normal;
        this.action = action;
        direction = down ? 1 : -1;
        slop = ViewConfiguration.get(c).getScaledTouchSlop();
        threshold = Math.max(slop * 2, Ui.dp(c, down ? 36 : 22));
    }

    boolean dispatch(MotionEvent event, boolean eligible) {
        int type = event.getActionMasked();
        if (type == MotionEvent.ACTION_DOWN) {
            watching = eligible;
            consumed = false;
            x = event.getX();
            y = event.getY();
        } else if (consumed) {
            return true;
        } else if (type == MotionEvent.ACTION_MOVE && watching && event.getPointerCount() == 1) {
            float dx = Math.abs(event.getX() - x);
            float dy = (event.getY() - y) * direction;
            if (dy < -slop || (dx > slop && dx >= dy)) {
                watching = false;
            } else if (dy >= threshold && dy > dx * 1.25f) {
                watching = false;
                consumed = true;
                MotionEvent cancel = MotionEvent.obtain(event);
                cancel.setAction(MotionEvent.ACTION_CANCEL);
                normal.send(cancel);
                cancel.recycle();
                action.run();
                return true;
            }
        } else {
            watching = false;
        }
        // 空白区域可能没有控件消费 DOWN，仍需保留当前触摸目标。
        return normal.send(event) || watching;
    }
}
