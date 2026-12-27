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
            knob.animate().translationX(target).setDuration(130).setInterpolator(EASE).start();
        } else {
            knob.setTranslationX(target);
        }
    }

    /** One short pulse per impact, never a repeating vibration or an animation delay. */
    @SuppressWarnings("deprecation")
    public static void impact(Context c, int kind) {
        if (!c.getSharedPreferences("wd_ui", Context.MODE_PRIVATE).getBoolean("vibrate", true)) return;
        Vibrator vibrator = (Vibrator) c.getSystemService(Context.VIBRATOR_SERVICE);
        if (vibrator == null || !vibrator.hasVibrator()) return;
        boolean heavy = kind == Sfx.CRIT || kind == Sfx.KILL;
        if (Build.VERSION.SDK_INT >= 29 && kind != Sfx.HURT) {
            vibrator.vibrate(VibrationEffect.createPredefined(heavy
                    ? VibrationEffect.EFFECT_HEAVY_CLICK : VibrationEffect.EFFECT_CLICK));
            return;
        }
        long length = kind == Sfx.HURT ? 35 : heavy ? 24 : 13;
        if (Build.VERSION.SDK_INT >= 26) {
            vibrator.vibrate(VibrationEffect.createOneShot(length, heavy ? 240 : 145));
        } else {
            vibrator.vibrate(length);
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

    public static void pressable(View v) {
        bindPress(v, false);
    }

    /** The answer itself is its own sound cue. Dispatch the click in the release
     * event so it does not have to wait behind another frame in the main queue. */
    public static void answerButton(View v) {
        v.setSoundEffectsEnabled(false);
        // Prepare the release animator while binding the question, outside ACTION_DOWN.
        v.animate().setInterpolator(RELEASE).setDuration(125);
        navigationButton(v);
    }

    /** For single actions with no long press. The parent can still intercept a scroll. */
    public static void navigationButton(View v) {
        bindPress(v, true);
    }

    private static void bindPress(View v, boolean immediate) {
        v.setClickable(true);
        v.setFocusable(true);
        v.setOnTouchListener(new View.OnTouchListener() {
            private final int slop = android.view.ViewConfiguration.get(v.getContext()).getScaledTouchSlop();
            private float alpha;
            private boolean moving, active;

            @Override public boolean onTouch(View view, MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        active = true;
                        moving = motion(view.getContext());
                        if (immediate) view.setPressed(true);
                        // Apply the pressed state on the next draw. Only release needs animation.
                        if (moving) {
                            view.animate().cancel();
                            view.setScaleX(.968f);
                            view.setScaleY(.968f);
                        } else {
                            alpha = view.getAlpha();
                            view.setAlpha(alpha * .74f);
                        }
                        break;
                    case MotionEvent.ACTION_MOVE:
                        if (immediate && !inside(view, event)) release(view);
                        break;
                    case MotionEvent.ACTION_POINTER_DOWN:
                    case MotionEvent.ACTION_CANCEL:
                        release(view);
                        break;
                    case MotionEvent.ACTION_UP:
                        boolean click = immediate && active && inside(view, event)
                                && view.isEnabled() && view.isAttachedToWindow();
                        release(view);
                        if (click) view.performClick();
                        break;
                    default: break;
                }
                // A ScrollView may still intercept a drag; standard controls keep
                // Android's default gesture, long-press and keyboard handling.
                return immediate;
            }

            private boolean inside(View view, MotionEvent e) {
                return e.getX() >= -slop && e.getY() >= -slop
                        && e.getX() < view.getWidth() + slop && e.getY() < view.getHeight() + slop;
            }

            private void release(View view) {
                if (!active) return;
                active = false;
                if (immediate) view.setPressed(false);
                if (moving) {
                    view.animate().scaleX(1f).scaleY(1f).setStartDelay(0)
                            .setDuration(125).setInterpolator(RELEASE).start();
                } else {
                    view.setAlpha(alpha);
                }
            }
        });
    }
}
