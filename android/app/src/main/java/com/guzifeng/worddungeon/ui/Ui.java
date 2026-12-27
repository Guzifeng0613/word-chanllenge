package com.guzifeng.worddungeon.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.guzifeng.worddungeon.App;

/** Shared materials, type and motion for the native screens. All dimensions are dp unless noted. */
public final class Ui {
    public static final int BG0 = 0xFFF1F6FD;
    public static final int BG1 = 0xFFE7EFFA;
    public static final int WHITE = 0xFFFFFFFF;
    public static final int CARD = 0xD9FFFFFF;
    public static final int CARD2 = 0xE6ECF3FE;
    public static final int BG_PILL = 0xFFE7EDF6;
    public static final int LINE = 0xFFD1DCEB;
    public static final int TXT = 0xFF172339;
    public static final int MUT = 0xFF53657D;
    public static final int BLUE = 0xFF0066D6;
    public static final int CYAN = 0xFF005CBD;
    public static final int GREEN = 0xFF10754E;
    public static final int TEAL = 0xFF006E78;
    public static final int RED = 0xFFBD283B;
    public static final int GOLD = 0xFF905900;
    public static final int ORANGE = 0xFFAA4804;
    public static final int PURPLE = 0xFF7446B6;

    public static final Interpolator EASE = new PathInterpolator(0.2f, 0f, 0.1f, 1f);
    private static final Interpolator RELEASE = new PathInterpolator(0.18f, 0.9f, 0.26f, 1.12f);
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;
    private Ui() {}

    public static int dp(Context c, float value) {
        return Math.round(value * c.getResources().getDisplayMetrics().density);
    }

    public static boolean motion(Context c) {
        if (c.getSharedPreferences("wd_ui", Context.MODE_PRIVATE).getBoolean("reduce_motion", false)) {
            return false;
        }
        if (Build.VERSION.SDK_INT >= 26) return ValueAnimator.areAnimatorsEnabled();
        return Settings.Global.getFloat(c.getContentResolver(),
                Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0;
    }

    public static GradientDrawable card(int radius, int fill, int strokeDp, int strokeColor) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(App.ctx(), radius));
        if (strokeDp > 0) g.setStroke(dp(App.ctx(), strokeDp), strokeColor);
        return g;
    }

    public static GradientDrawable gradient(int radius, int start, int end, int angleDeg) {
        GradientDrawable.Orientation direction;
        switch (angleDeg) {
            case 45:  direction = GradientDrawable.Orientation.TL_BR; break;
            case 90:  direction = GradientDrawable.Orientation.TOP_BOTTOM; break;
            case 135: direction = GradientDrawable.Orientation.TR_BL; break;
            case 180: direction = GradientDrawable.Orientation.RIGHT_LEFT; break;
            default:  direction = GradientDrawable.Orientation.LEFT_RIGHT;
        }
        GradientDrawable g = new GradientDrawable(direction, new int[]{start, end});
        g.setCornerRadius(dp(App.ctx(), radius));
        return g;
    }

    /** Translucent over an already diffuse backdrop. No live blur or off-screen bitmaps. */
    public static GradientDrawable glass(int radius) {
        GradientDrawable g = gradient(radius, 0xEEFFFFFF, 0xBDFBFDFF, 45);
        g.setStroke(Math.max(1, dp(App.ctx(), 0.65f)), 0xF5FFFFFF);
        return g;
    }

    public static GradientDrawable segment(boolean selected) {
        return card(11, selected ? WHITE : 0, 0, 0);
    }

    public static GradientDrawable pill(int fill, int strokeColor) {
        return card(999, fill, strokeColor == 0 ? 0 : 1, strokeColor);
    }

    public static TextView text(Context c, String s, float sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setFontFeatureSettings("tnum");
        if (bold) {
            t.setTypeface(Build.VERSION.SDK_INT >= 28
                    ? Typeface.create(Typeface.DEFAULT, sp >= 22 ? 700 : 600, false)
                    : Typeface.DEFAULT_BOLD);
            if (sp >= 20) t.setLetterSpacing(-0.018f);
        }
        return t;
    }

    public static ImageView icon(Context c, String name, int size, int color) {
        ImageView view = new ImageView(c);
        int side = dp(c, size);
        view.setImageDrawable(new Symbol(name, side, color));
        view.setLayoutParams(new LinearLayout.LayoutParams(side, side));
        view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return view;
    }

    public static LinearLayout header(Context c, String title, Runnable back) {
        LinearLayout header = new LinearLayout(c);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setMinimumHeight(dp(c, 54));
        header.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, WRAP));
        ImageView arrow = icon(c, "back", 22, BLUE);
        arrow.setScaleType(ImageView.ScaleType.CENTER);
        arrow.setContentDescription("返回");
        arrow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        arrow.setBackground(glass(22));
        arrow.setOnClickListener(v -> back.run());
        pressable(arrow);
        header.addView(arrow, dp(c, 44), dp(c, 44));
        header.addView(spacer(c, 10));
        TextView label = text(c, title, 24, TXT, true);
        if (Build.VERSION.SDK_INT >= 28) label.setAccessibilityHeading(true);
        header.addView(label, new LinearLayout.LayoutParams(0, WRAP, 1));
        return header;
    }

    public static TextView button(Context c, String s, int bg, int fg, boolean big) {
        TextView b = text(c, s, big ? 17 : 14, fg, true);
        b.setGravity(Gravity.CENTER);
        b.setMinHeight(dp(c, big ? 52 : 44));
        b.setPadding(dp(c, 12), dp(c, 7), dp(c, 12), dp(c, 7));
        b.setBackground(card(big ? 17 : 13, bg, 0, 0));
        pressable(b);
        return b;
    }

    public static TextView goldBadge(Context c, String s, int sizeDp) {
        TextView t = text(c, s, sizeDp * 0.4f, 0xFF674100, true);
        t.setGravity(Gravity.CENTER);
        t.setBackground(gradient(999, 0xFFFFF2C2, 0xFFFFCE69, 45));
        int px = dp(c, sizeDp);
        t.setLayoutParams(new LinearLayout.LayoutParams(px, px));
        return t;
    }

    /** Returns the track and fill. A single weighted child needs a fixed weight sum. */
    public static View[] bar(Context c, float pct01, int start, int end, int height) {
        LinearLayout track = new LinearLayout(c);
        track.setBackground(pill(BG_PILL, 0));
        track.setWeightSum(1f);
        int px = dp(c, height);
        track.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px));
        View fill = new View(c);
        fill.setBackground(gradient(999, start, end, 0));
        track.addView(fill, new LinearLayout.LayoutParams(0, px, Math.max(0f, Math.min(1f, pct01))));
        return new View[]{track, fill};
    }

    public static View switchBtn(Context c, boolean on) {
        LinearLayout track = new LinearLayout(c);
        track.setGravity(Gravity.CENTER_VERTICAL);
        track.setPadding(dp(c, 3), 0, dp(c, 3), 0);
        track.setLayoutParams(new LinearLayout.LayoutParams(dp(c, 46), dp(c, 28)));
        View knob = new View(c);
        knob.setBackground(pill(WHITE, 0));
        knob.setElevation(dp(c, 1));
        track.addView(knob, dp(c, 22), dp(c, 22));
        track.setClickable(true);
        applySwitch(track, on);
        return track;
    }

    public static void applySwitch(LinearLayout track, boolean on) {
        Context c = track.getContext();
        track.setBackground(pill(on ? BLUE : 0xFFAAB6C7, 0));
        track.setSelected(on);
        track.setContentDescription(on ? "已开启" : "已关闭");
        View knob = track.getChildAt(0);
        float target = on ? dp(c, 18) : 0;
        knob.animate().cancel();
        if (track.isLaidOut() && motion(c)) {
            knob.animate().translationX(target).setDuration(190).setInterpolator(EASE).start();
        } else {
            knob.setTranslationX(target);
        }
    }

    public static void vibrate(Context c, long ms) {
        vibrate(c, new long[]{0, ms});
    }

    @SuppressWarnings("deprecation")
    public static void vibrate(Context c, long[] wav) {
        if (!c.getSharedPreferences("wd_ui", Context.MODE_PRIVATE).getBoolean("vibrate", true)) return;
        Vibrator vb = (Vibrator) c.getSystemService(Context.VIBRATOR_SERVICE);
        if (vb == null || !vb.hasVibrator()) return;
        if (Build.VERSION.SDK_INT >= 26) vb.vibrate(VibrationEffect.createWaveform(wav, -1));
        else vb.vibrate(wav, -1);
    }

    public static TextView posBadge(Context c, String pos) {
        String label = pos == null ? "" : pos.trim();
        int color = MUT;
        String l = label.toLowerCase(java.util.Locale.ROOT);
        if (l.startsWith("n")) color = CYAN;
        else if (l.startsWith("v")) color = ORANGE;
        else if (l.startsWith("adj")) color = GREEN;
        else if (l.startsWith("adv")) color = TEAL;
        else if (l.startsWith("prep")) color = PURPLE;
        TextView t = text(c, label, 12, color, true);
        t.setPadding(dp(c, 7), dp(c, 2), dp(c, 7), dp(c, 2));
        t.setBackground(card(7, (color & 0xFFFFFF) | 0x15000000, 0, 0));
        return t;
    }

    public static View spacer(Context c, int size) {
        View v = new View(c);
        int px = dp(c, size);
        v.setLayoutParams(new LinearLayout.LayoutParams(px, px));
        return v;
    }

    /** Returning false preserves click, keyboard and ScrollView cancellation handling. */
    @SuppressWarnings("ClickableViewAccessibility")
    public static void pressable(View v) {
        v.setClickable(true);
        v.setFocusable(true);
        v.setOnTouchListener((view, event) -> {
            int action = event.getActionMasked();
            if (action != MotionEvent.ACTION_DOWN && action != MotionEvent.ACTION_CANCEL
                    && action != MotionEvent.ACTION_UP) return false;
            boolean down = action == MotionEvent.ACTION_DOWN;
            if (motion(view.getContext())) {
                float scale = down ? 0.975f : 1f;
                view.animate().scaleX(scale).scaleY(scale).setStartDelay(0)
                        .setDuration(down ? 75 : 195).setInterpolator(down ? EASE : RELEASE).start();
            } else {
                view.setAlpha(down ? 0.76f : 1f);
            }
            return false;
        });
    }

    public static void entrance(View v, long delay) {
        if (!motion(v.getContext())) return;
        v.setAlpha(0f);
        v.setTranslationY(dp(v.getContext(), 8));
        v.animate().alpha(1f).translationY(0).setStartDelay(delay).setDuration(220)
                .setInterpolator(EASE).start();
    }

    public static void ctaGlow(View v) {
        pressable(v);
    }
}
