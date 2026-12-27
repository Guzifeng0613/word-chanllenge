package com.guzifeng.worddungeon.ui;

import android.app.Activity;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.guzifeng.worddungeon.MainActivity;
import com.guzifeng.worddungeon.store.Positions;

import java.util.ArrayDeque;

/** Transient notices use a non-touchable overlay, scoped to the current window. */
public final class TopToast {
    private static final String TAG = "worddungeon.notices";
    private TopToast() {}

    public static void success(Activity act, String msg) { show(act, msg, "success"); }
    public static void error(Activity act, String msg) { show(act, msg, "error"); }
    public static void info(Activity act, String msg) { show(act, msg, "info"); }

    public static void show(Activity act, String msg, String type) {
        if (act == null || msg == null || msg.trim().isEmpty()) return;
        act.runOnUiThread(() -> {
            if (act.isFinishing() || act.isDestroyed()) return;
            ViewGroup root = act.findViewById(android.R.id.content);
            if (root == null) return;
            Host host = root.findViewWithTag(TAG);
            if (host == null) {
                host = new Host(act);
                root.addView(host, new FrameLayout.LayoutParams(-1, -1));
            }
            host.enqueue(msg, type);
        });
    }

    private static final class Notice {
        final String text, type;
        Notice(String text, String type) { this.text = text; this.type = type; }
    }

    private static final class Host extends FrameLayout {
        private final Activity activity;
        private final ArrayDeque<Notice> notices = new ArrayDeque<>();
        private final int margin;
        private final Runnable dismiss = this::dismissCurrent;

        Host(Activity act) {
            super(act);
            activity = act;
            setTag(TAG);
            margin = Ui.dp(act, 10);
            setPadding(margin, margin, margin, margin);
            setClipToPadding(false);
        }

        void enqueue(String msg, String type) {
            for (Notice n : notices) if (n.text.equals(msg)) return;
            notices.add(new Notice(msg, type));
            if (notices.size() == 1) display();
        }

        private void display() {
            Notice n = notices.peek();
            if (n == null) return;
            boolean ok = "success".equals(n.type);
            boolean error = "error".equals(n.type);
            int tint = ok ? Ui.GREEN : error ? Ui.RED : Ui.CYAN;
            LinearLayout row = new LinearLayout(activity);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(Ui.dp(activity, 14), margin, Ui.dp(activity, 14), margin);
            row.setBackground(Ui.card(18, 0xFCFFFFFF, 0, 0));
            row.setElevation(Ui.dp(activity, 5));
            row.addView(Ui.icon(activity, ok ? "check" : error ? "alert" : "info", 18, tint));
            row.addView(Ui.spacer(activity, 8));
            TextView label = Ui.text(activity, n.text, 14, Ui.TXT, true);
            label.setMaxWidth(Ui.dp(activity, 380));
            label.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
            row.addView(label);
            addView(row, new FrameLayout.LayoutParams(-2, -2));
            if (Ui.motion(activity)) {
                row.setAlpha(0f);
                row.setTranslationY(-margin);
                row.animate().alpha(1f).translationY(0f).setDuration(190).setInterpolator(Ui.EASE).start();
            }
            postDelayed(dismiss, 2200);
        }

        private void dismissCurrent() {
            View row = getChildAt(0);
            if (row == null) return;
            Runnable finish = () -> {
                removeView(row);
                notices.poll();
                display();
            };
            if (Ui.motion(activity)) {
                row.animate().alpha(0f).translationY(-margin).setDuration(155).withEndAction(finish).start();
            } else {
                finish.run();
            }
        }

        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            View row = getChildAt(0);
            if (row == null) return;
            String scene = Positions.SCENE_EXPEDITION;
            if (activity instanceof MainActivity) {
                MainActivity a = (MainActivity) activity;
                scene = a.screen() == MainActivity.Screen.WRONGBOOK
                        ? Positions.SCENE_REVIEW : Positions.sceneFromMode(a.mode);
            }
            int w = row.getMeasuredWidth(), h = row.getMeasuredHeight();
            int x = coordinate(r - l, w, Positions.getX(activity, scene, Positions.ANCHOR_TOAST));
            int y = coordinate(b - t, h, Positions.getY(activity, scene, Positions.ANCHOR_TOAST));
            row.layout(x, y, x + w, y + h);
        }

        private int coordinate(int available, int size, int percent) {
            int start = Math.round(available * percent / 100f) - size / 2;
            return Math.max(margin, Math.min(start, available - size - margin));
        }

        @Override protected void onDetachedFromWindow() {
            removeCallbacks(dismiss);
            if (getChildCount() != 0) getChildAt(0).animate().cancel();
            notices.clear();
            removeAllViews();
            super.onDetachedFromWindow();
        }
    }
}
