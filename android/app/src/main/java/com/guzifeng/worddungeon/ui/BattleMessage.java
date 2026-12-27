package com.guzifeng.worddungeon.ui;

import android.content.Context;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.view.animation.OvershootInterpolator;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.guzifeng.worddungeon.store.Positions;

import java.util.List;

/** 按位置编辑器的中心坐标展示短消息，同时有多条时避让主反馈框。 */
final class BattleMessage extends LinearLayout {
    private final String anchor;
    private static final OvershootInterpolator POP = new OvershootInterpolator(1.75f);
    private final boolean main, damage, streak;
    private final TextView heading, detail;
    private final Runnable dismiss = this::fade;
    private final Rect target = new Rect();
    private int x, y;
    private final int gap;

    BattleMessage(Context c, String anchor) {
        super(c);
        this.anchor = anchor;
        main = Positions.ANCHOR_FEEDBACK.equals(anchor);
        damage = Positions.ANCHOR_DMG.equals(anchor);
        streak = Positions.ANCHOR_FLOW.equals(anchor) || Positions.ANCHOR_COMBO_HINT.equals(anchor);
        gap = Ui.dp(c, 6);
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER);
        setVisibility(GONE);
        int padding = Ui.dp(c, damage ? 9 : 16);
        int vertical = Ui.dp(c, main ? 11 : damage ? 3 : 8);
        setPadding(padding, vertical, padding, vertical);
        setElevation(Ui.dp(c, main ? 9 : 5));
        if (streak) setBackground(Ui.gradient(22, 0xFF3339A0, 0xFF0272B6, 0));
        else if (!damage) setBackground(Ui.card(main ? 20 : 16, 0xFDFFFFFF, 1, Ui.WHITE));
        heading = Ui.text(c, "", main ? 17 : damage ? 21 : streak ? 15 : 14, Ui.TXT, true);
        heading.setGravity(Gravity.CENTER);
        if (damage) {
            heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD_ITALIC);
            heading.setIncludeFontPadding(false);
            heading.setPadding(0, 0, Ui.dp(c, 3), 0);
        }
        if (main) {
            LinearLayout status = new LinearLayout(c);
            status.setGravity(Gravity.CENTER);
            status.setBaselineAligned(false);
            status.addView(heading);
            TextView next = Ui.text(c, "点按继续", 12, Ui.BLUE, true);
            next.setPadding(Ui.dp(c, 12), 0, 0, 0);
            next.setOnClickListener(v -> performClick());
            status.addView(next);
            addView(status);
        } else if (streak) {
            LinearLayout burst = new LinearLayout(c);
            burst.setGravity(Gravity.CENTER);
            burst.setBaselineAligned(false);
            burst.addView(Ui.icon(c, "bolt", 20, 0xFFFFD55B));
            heading.setPadding(Ui.dp(c, 5), 0, 0, 0);
            burst.addView(heading);
            addView(burst);
        } else addView(heading);
        detail = Ui.text(c, "", 14, Ui.TXT, false);
        detail.setGravity(Gravity.CENTER);
        detail.setPadding(0, Ui.dp(c, 4), 0, 0);
        detail.setLineSpacing(Ui.dp(c, 2), 1f);
        addView(detail);
        if (main) setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        else setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
    }

    void reset(String scene) {
        hideNow();
        x = Positions.getX(getContext(), scene, anchor);
        y = Positions.getY(getContext(), scene, anchor);
    }

    void show(String text, int color, long duration) {
        show(text, "", color, duration);
    }

    void show(String text, String body, int color, long duration) {
        hideNow();
        heading.setText(text);
        heading.setTextColor(damage || streak ? Ui.WHITE : color);
        if (damage) {
            int bright = color == Ui.GOLD ? 0xFFEA6C00 : color == Ui.PURPLE ? 0xFF9A56F0 : 0xFFEB4160;
            setBackground(Ui.gradient(12, color, bright, 0));
        }
        detail.setText(body);
        detail.setVisibility(body.isEmpty() ? GONE : VISIBLE);
        setVisibility(VISIBLE);
        if (Ui.motion(getContext())) {
            setAlpha(main || damage ? .93f : .78f);
            float scale = damage ? 1.34f : streak ? .74f : .96f;
            setScaleX(scale);
            setScaleY(scale);
            setTranslationX(damage ? -gap * 2.4f : 0f);
            setTranslationY(damage ? 0 : gap);
            setRotation(damage ? -11f : 0f);
            animate().alpha(1f).scaleX(1f).scaleY(1f).rotation(damage ? -5f : 0f)
                    .translationX(0).translationY(damage ? -gap * 1.55f : 0f)
                    .setDuration(damage || streak ? 175 : 136)
                    .setInterpolator(damage ? Ui.EASE : POP).start();
        }
        // 答题反馈与推进动作一起关闭，暂停或跳过不会留下另一个计时器。
        if (duration > 0) postDelayed(dismiss, duration);
    }

    private void fade() {
        if (Ui.motion(getContext())) {
            animate().alpha(0f).translationY(damage ? -gap * 2.1f : -gap).setDuration(90)
                    .setInterpolator(Ui.EASE)
                    .withEndAction(this::hideNow).start();
        } else hideNow();
    }

    void hideNow() {
        removeCallbacks(dismiss);
        animate().cancel();
        setVisibility(GONE);
        setAlpha(1);
        setScaleX(1);
        setScaleY(1);
        setTranslationX(0);
        setTranslationY(0);
        setRotation(0);
    }

    @Override protected void onDetachedFromWindow() {
        hideNow();
        super.onDetachedFromWindow();
    }

    @Override protected void onMeasure(int w, int h) {
        int max = Math.min(Ui.dp(getContext(), 372), Math.max(0, MeasureSpec.getSize(w) - 4 * gap));
        if (MeasureSpec.getMode(h) != MeasureSpec.UNSPECIFIED) {
            h = MeasureSpec.makeMeasureSpec(Math.max(0, MeasureSpec.getSize(h) - 2 * gap), MeasureSpec.AT_MOST);
        }
        super.onMeasure(MeasureSpec.makeMeasureSpec(max, MeasureSpec.AT_MOST), h);
    }

    void place(int width, int height, List<BattleMessage> messages,
               int questionTop, int questionBottom, int hitY, int leftCenter, int rightCenter,
               int comboBottom) {
        if (getVisibility() != VISIBLE) return;
        int w = getMeasuredWidth(), h = getMeasuredHeight();
        int left = Math.max(gap, Math.min(width - w - gap, Math.round(width * x / 100f) - w / 2));
        int top = Math.max(gap, Math.min(height - h - gap, Math.round(height * y / 100f) - h / 2));
        // 只有默认位置跟随题目和敌人。手动指定的位置始终使用已保存的中心坐标。
        if (x == Positions.defaultX(anchor) && y == Positions.defaultY(anchor)) {
            // In quick mode the combo meter sits below the last choice. Use the space
            // above the verdict for streaks instead of obscuring a highlighted answer.
            if (streak && top < comboBottom + gap) {
                if (rightCenter == 0 && hitY > 0 && comboBottom + 2 * gap + h <= height) {
                    top = comboBottom + gap;
                } else {
                    top = Math.max(gap, (hitY == 0 ? height / 8 : 5 * gap) - h / 2);
                }
            }
            // 击败和升级提示留在关卡标题行，避免压住敌人身上的伤害飘字。
            if (Positions.ANCHOR_TOAST.equals(anchor) && hitY > 0) {
                top = Math.max(gap, Math.min(top, (hitY - 5 * gap - h) / 2));
            }
            if (damage && hitY > 0) top = Math.max(gap, Math.min(height - h - gap, hitY - h / 2));
            if (damage && leftCenter > 0) left = Math.max(gap, leftCenter - w / 2);
            if (main && rightCenter > 0) {
                left = Math.max(gap, Math.min(width - w - gap, rightCenter - w / 2));
                top = Math.max(gap, (height - h) / 2);
            } else if (main && questionTop > 0) {
                top = Math.max(gap, Math.min(top, questionTop - h - gap));
                if (top < hitY + 4 * gap && questionBottom + h + 2 * gap <= height) {
                    top = questionBottom + gap;
                }
            }
        }
        target.set(left, top, left + w, top + h);
        int upper = top, lower = top;
        // 用户的锚点顺序不固定。向上或向下移动后，再检查是否碰到了较早放置的消息。
        for (int pass = 0; pass < messages.size(); pass++) {
            int oldUpper = upper, oldLower = lower;
            for (int i = 0; i < messages.size(); i++) {
                BattleMessage other = messages.get(i);
                if (other == this) break;
                if (other.getVisibility() != VISIBLE) continue;
                Rect prior = other.target;
                if (prior.left >= target.right || target.left >= prior.right) continue;
                if (upper < prior.bottom + gap && upper + h > prior.top - gap) upper = prior.top - h - gap;
                if (lower < prior.bottom + gap && lower + h > prior.top - gap) lower = prior.bottom + gap;
            }
            if (oldUpper == upper && oldLower == lower) break;
        }
        target.offsetTo(left, upper >= gap ? upper : lower + h <= height - gap ? lower : top);
        layout(target.left, target.top, target.right, target.bottom);
    }
}
