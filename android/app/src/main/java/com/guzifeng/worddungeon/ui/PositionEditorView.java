package com.guzifeng.worddungeon.ui;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.guzifeng.worddungeon.store.Positions;

/** 提示框中心使用 0–100% 坐标。拖动只更新绘制，抬手再保存，避免每一帧写偏好或重排预览。 */
public class PositionEditorView extends LibraryPage {
    private final LinearLayout workspace, panel;
    private final ScrollView controls;
    private final Preview preview;
    private final TextView[] anchors = new TextView[Positions.ANCHORS.length];
    private final TextView note;
    private TextView xValue, yValue;
    private int sceneIndex, anchorIndex;
    private int x, y;
    private boolean wide;

    public PositionEditorView(Context c) {
        super(c, "提示框位置");
        TextView reset = text("恢复默认", 14, Ui.BLUE, true);
        reset.setGravity(Gravity.CENTER);
        reset.setMinHeight(dp(44));
        reset.setPadding(dp(6), 0, dp(6), 0);
        Ui.pressable(reset);
        reset.setOnClickListener(v -> reset());
        header.addView(reset);
        preview = new Preview(c);

        panel = column();
        panel.addView(new SegmentStrip(c, Positions.SCENE_LABELS, sceneIndex, i -> {
            sceneIndex = i;
            preview.changeScene();
            refreshPosition();
        }));
        panel.addView(gap(9));
        panel.addView(anchorRow());
        panel.addView(gap(9));
        LinearLayout axes = row();
        axes.setBackground(Ui.glass(17));
        axes.setPadding(dp(5), dp(7), dp(5), dp(7));
        axes.addView(stepper(true), stretch());
        axes.addView(gap(6));
        axes.addView(stepper(false), stretch());
        panel.addView(axes);
        note = text("", 12, Ui.MUT, false);
        note.setPadding(dp(2), dp(9), dp(2), 0);
        note.setGravity(Gravity.CENTER);
        panel.addView(note);

        controls = scroll(panel);
        controls.setPadding(0, dp(6), 0, dp(10));
        workspace = column();
        workspace.setPadding(0, 0, 0, dp(12));
        workspace.addView(controls, lp(-1, -2));
        workspace.addView(preview, fill());
        addView(workspace, fill());
        refreshPosition();
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        boolean horizontal = MeasureSpec.getSize(heightSpec) < dp(430)
                && MeasureSpec.getSize(widthSpec) >= dp(460);
        if (wide != horizontal) {
            wide = horizontal;
            workspace.setOrientation(wide ? HORIZONTAL : VERTICAL);
            LayoutParams panelParams = (LayoutParams) controls.getLayoutParams();
            panelParams.width = wide ? dp(288) : -1;
            panelParams.height = wide ? -1 : -2;
            LayoutParams previewParams = (LayoutParams) preview.getLayoutParams();
            previewParams.width = wide ? 0 : -1;
            previewParams.height = wide ? -1 : 0;
            previewParams.leftMargin = wide ? dp(12) : 0;
        }
        super.onMeasure(widthSpec, heightSpec);
    }

    private String scene() { return Positions.SCENES[sceneIndex]; }
    private String anchor() { return Positions.ANCHORS[anchorIndex]; }

    private void reset() {
        String scope = Positions.SCENE_REVIEW.equals(scene()) ? "错词复习" : "远征与快刷";
        new AlertDialog.Builder(act).setTitle("恢复默认位置？")
                .setMessage("将重置" + scope + "的全部提示框位置。")
                .setNegativeButton("取消", null)
                .setPositiveButton("恢复默认", (d, w) -> {
                    Positions.resetScene(act, scene());
                    refreshPosition();
                }).show();
    }

    private HorizontalScrollView anchorRow() {
        HorizontalScrollView strip = new HorizontalScrollView(act);
        strip.setHorizontalScrollBarEnabled(false);
        strip.setHorizontalFadingEdgeEnabled(true);
        strip.setFadingEdgeLength(dp(15));
        LinearLayout choices = row();
        for (int i = 0; i < anchors.length; i++) {
            int index = i;
            TextView button = text(Positions.ANCHOR_LABELS[i], 13, Ui.TXT, true);
            button.setGravity(Gravity.CENTER);
            button.setPadding(dp(12), dp(7), dp(12), dp(7));
            button.setMinHeight(dp(44));
            Ui.pressable(button);
            button.setOnClickListener(v -> {
                anchorIndex = index;
                refreshPosition();
                int to = button.getLeft() - (strip.getWidth() - button.getWidth()) / 2;
                if (Ui.motion(act)) strip.smoothScrollTo(to, 0);
                else strip.scrollTo(to, 0);
            });
            anchors[i] = button;
            if (i > 0) choices.addView(gap(6));
            choices.addView(button);
        }
        strip.addView(choices);
        return strip;
    }

    private LinearLayout stepper(boolean horizontal) {
        String axis = horizontal ? "横向" : "纵向";
        LinearLayout row = row();
        View minus = stepButton(axis, horizontal, -1);
        View plus = stepButton(axis, horizontal, 1);
        row.addView(minus, lp(dp(42), dp(44)));
        LinearLayout middle = column();
        middle.setGravity(Gravity.CENTER);
        middle.addView(centerText(horizontal ? "横向 X" : "纵向 Y", 11, Ui.MUT, false));
        TextView value = text("", 14, Ui.TXT, true);
        value.setGravity(Gravity.CENTER);
        if (horizontal) xValue = value; else yValue = value;
        middle.addView(value);
        row.addView(middle, stretch());
        row.addView(plus, lp(dp(42), dp(44)));
        return row;
    }

    private View stepButton(String axis, boolean horizontal, int delta) {
        View button = Ui.icon(act, delta < 0 ? "minus" : "plus", 18, Ui.BLUE);
        button.setPadding(dp(11), dp(12), dp(11), dp(12));
        button.setBackground(Ui.card(12, Ui.BG_PILL, 0, 0));
        button.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        button.setContentDescription(axis + (delta < 0 ? "减小" : "增大") + "百分之一");
        Ui.pressable(button);
        button.setOnClickListener(v -> {
            move(horizontal ? x + delta : x, horizontal ? y : y + delta);
            save();
        });
        return button;
    }

    private void refreshPosition() {
        for (int i = 0; i < anchors.length; i++) {
            boolean active = anchorIndex == i;
            TextView button = anchors[i];
            button.setSelected(active);
            button.setBackground(Ui.card(14, active ? Ui.BLUE : Ui.CARD, 0, 0));
            button.setTextColor(active ? Ui.WHITE : Ui.TXT);
        }
        boolean review = Positions.SCENE_REVIEW.equals(scene());
        note.setText("拖动蓝点或点按预览  ·  " + (review ? "错词复习单独保存" : "远征与快刷共用位置"));
        move(Positions.getX(act, scene(), anchor()), Positions.getY(act, scene(), anchor()));
    }

    private void move(int newX, int newY) {
        x = Math.max(0, Math.min(100, newX));
        y = Math.max(0, Math.min(100, newY));
        xValue.setText(x + "%");
        yValue.setText(y + "%");
        preview.invalidate();
    }

    private void save() { Positions.setBoth(act, scene(), anchor(), x, y); }

    /** 拖动与点击都相对缩放后的页面区域定位，两侧留白不计入坐标。 */
    private final class Preview extends FrameLayout {
        private final LinearLayout sample;
        private final RectF area = new RectF(), tag = new RectF();
        private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final DashPathEffect dashes = new DashPathEffect(new float[]{dp(3), dp(4)}, 0f);
        private final float radius;
        private float dx, dy, markerX, markerY;

        Preview(Context c) {
            super(c);
            setBackground(Ui.glass(20));
            setClipToOutline(true);
            setClickable(true);
            radius = dp(8);
            sample = column();
            sample.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            sample.setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS);
            sample.setBackgroundColor(Ui.BG1);
            sample.setPivotX(0);
            sample.setPivotY(0);
            sample.setAlpha(.86f);
            addView(sample);
            changeScene();
            ink.setTextAlign(Paint.Align.CENTER);
            ink.setTextSize(dp(12.5f));
            ink.setTypeface(Typeface.DEFAULT_BOLD);
        }

        void changeScene() {
            sample.removeAllViews();
            sample.setPadding(dp(14), dp(12), dp(14), dp(12));
            if (Positions.SCENE_REVIEW.equals(scene())) mockReview(sample);
            else mockBattle(sample, Positions.SCENE_QUICK.equals(scene()));
            requestLayout();
        }

        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            int w = MeasureSpec.getSize(widthSpec), h = MeasureSpec.getSize(heightSpec);
            setMeasuredDimension(w, h);
            int base = dp(360);
            int baseH = dp(640);
            sample.measure(MeasureSpec.makeMeasureSpec(base, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            baseH = Math.max(baseH, sample.getMeasuredHeight());
            sample.measure(MeasureSpec.makeMeasureSpec(base, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(baseH, MeasureSpec.EXACTLY));
        }

        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int w = sample.getMeasuredWidth(), h = sample.getMeasuredHeight();
            float scale = Math.max(.01f, Math.min((getWidth() - dp(20)) / (float) w, (getHeight() - dp(20)) / (float) h));
            float left = (getWidth() - w * scale) * .5f;
            float top = (getHeight() - h * scale) * .5f;
            area.set(left, top, left + w * scale, top + h * scale);
            sample.layout(0, 0, w, h);
            sample.setTranslationX(left);
            sample.setTranslationY(top);
            sample.setScaleX(scale);
            sample.setScaleY(scale);
        }

        @Override protected void dispatchDraw(Canvas c) {
            super.dispatchDraw(c);
            markerX = area.left + area.width() * x / 100f;
            markerY = area.top + area.height() * y / 100f;
            ink.setStyle(Paint.Style.STROKE);
            ink.setStrokeWidth(Math.max(1, dp(.7f)));
            ink.setColor(0x67405C79);
            ink.setPathEffect(dashes);
            for (int i = 1; i < 4; i++) {
                float gx = area.left + area.width() * i / 4f, gy = area.top + area.height() * i / 4f;
                c.drawLine(gx, area.top, gx, area.bottom, ink);
                c.drawLine(area.left, gy, area.right, gy, ink);
            }
            ink.setPathEffect(null);
            ink.setColor(0xAA0066D6);
            c.drawLine(markerX, area.top, markerX, area.bottom, ink);
            c.drawLine(area.left, markerY, area.right, markerY, ink);
            ink.setStyle(Paint.Style.FILL);
            ink.setColor(Ui.WHITE);
            c.drawCircle(markerX, markerY, radius + dp(2), ink);
            ink.setColor(Ui.BLUE);
            c.drawCircle(markerX, markerY, radius, ink);
            ink.setColor(Ui.WHITE);
            c.drawCircle(markerX, markerY, dp(3), ink);

            String label = Positions.ANCHOR_LABELS[anchorIndex];
            float half = ink.measureText(label) / 2 + dp(12);
            float cx = Math.max(half + dp(4), Math.min(getWidth() - half - dp(4), markerX));
            float cy = markerY < dp(54) ? markerY + dp(31) : markerY - dp(31);
            tag.set(cx - half, cy - dp(14), cx + half, cy + dp(14));
            ink.setColor(Ui.BLUE);
            c.drawRoundRect(tag, dp(10), dp(10), ink);
            ink.setColor(Ui.WHITE);
            c.drawText(label, cx, cy - (ink.ascent() + ink.descent()) * .5f, ink);
        }

        @Override public boolean onInterceptTouchEvent(MotionEvent e) { return true; }

        @Override public boolean onTouchEvent(MotionEvent e) {
            float px = e.getX(), py = e.getY();
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    boolean hit = tag.contains(px, py) || Math.hypot(px - markerX, py - markerY) < dp(19);
                    dx = hit ? px - markerX : 0;
                    dy = hit ? py - markerY : 0;
                    if (!hit && !area.contains(px, py)) return false;
                    getParent().requestDisallowInterceptTouchEvent(true);
                    break;
                case MotionEvent.ACTION_CANCEL:
                    refreshPosition();
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_MOVE:
                    break;
                default:
                    return true;
            }
            int nx = Math.round((px - dx - area.left) * 100 / area.width());
            int ny = Math.round((py - dy - area.top) * 100 / area.height());
            if (nx != x || ny != y) move(nx, ny);
            if (e.getActionMasked() == MotionEvent.ACTION_UP) {
                save();
                performClick();
            }
            return true;
        }

        @Override public boolean performClick() {
            super.performClick();
            return true;
        }
    }

    /** 预览不启动真实对局。复用同一怪物头像和复习卡，尺寸不足时整页等比缩小。 */
    private void mockReview(LinearLayout sample) {
        LinearLayout top = row();
        top.addView(Ui.icon(act, "back", 22, Ui.BLUE));
        top.addView(gap(10));
        top.addView(text("错词本", 23, Ui.TXT, true), stretch());
        top.addView(text("1 / 8", 13, Ui.MUT, true));
        sample.addView(top);
        sample.addView(gap(16));
        sample.addView(Ui.bar(act, .125f, Ui.BLUE, Ui.CYAN, 5)[0]);
        sample.addView(new View(act), fill());
        WrongbookView.ReviewCard review = new WrongbookView.ReviewCard(act);
        review.bind("focus", "v.  集中注意力", 3);
        sample.addView(review);
        sample.addView(gap(14));
        sample.addView(centered("已记住 0 词  ·  本轮剩余 8 词", 13, Ui.MUT));
        sample.addView(new View(act), fill());
    }

    private void mockBattle(LinearLayout sample, boolean quick) {
        LinearLayout top = row();
        top.setMinimumHeight(dp(44));
        top.addView(Ui.icon(act, "pause", 20, Ui.BLUE));
        top.addView(gap(8));
        top.addView(centered(quick ? "快速刷题" : "第 1 层 · 热身回廊  1/2", 15, Ui.TXT), stretch());
        if (quick) top.addView(text("已刷 12 词", 12, Ui.MUT, true));
        else top.addView(pips(false));
        sample.addView(top);
        if (quick) {
            sample.addView(new View(act), fill());
        } else {
            LinearLayout enemy = group(sample);
            LinearLayout status = row();
            status.addView(new MonsterPortrait(act, "confuser"), lp(dp(64), dp(64)));
            status.addView(gap(10));
            LinearLayout detail = column();
            detail.addView(text("易混词妖", 17, Ui.TXT, true));
            detail.addView(text("答错或超时受到 8 点伤害", 12, Ui.MUT, false));
            detail.addView(gap(6));
            detail.addView(Ui.bar(act, .75f, Ui.RED, Ui.RED, 6)[0]);
            detail.addView(text("27 / 36", 12, Ui.TXT, true));
            status.addView(detail, stretch());
            enemy.addView(status);
            enemy.addView(gap(8));
            divider(enemy);
            enemy.addView(gap(10));
            LinearLayout objective = row();
            objective.addView(text("本场连击达到 4", 12, Ui.TXT, true), stretch());
            objective.addView(text("进行中", 12, Ui.BLUE, true));
            enemy.addView(objective);
            enemy.addView(gap(8));
            TextView sacrifice = centered("献祭  ·  40 词魂换 45 伤害", 12, Ui.MUT);
            sacrifice.setBackground(Ui.card(12, Ui.BG_PILL, 0, 0));
            sacrifice.setMinimumHeight(dp(35));
            enemy.addView(sacrifice);
            sample.addView(gap(12));
        }
        LinearLayout combo = column();
        combo.setGravity(Gravity.CENTER);
        combo.addView(centered("连击  2", 17, Ui.BLUE));
        combo.addView(gap(6));
        combo.addView(pips(true), lp(-2, -2));
        sample.addView(combo);

        LinearLayout question = group(sample);
        LinearLayout time = row();
        time.addView(Ui.posBadge(act, "n."));
        time.addView(new View(act), stretch());
        time.addView(text("4.2 秒", 13, Ui.BLUE, true));
        question.addView(time);
        question.addView(centered("alarm", 28, Ui.TXT));
        question.addView(centered("选择正确的中文释义", 13, Ui.MUT));
        question.addView(gap(10));
        question.addView(Ui.bar(act, .68f, Ui.BLUE, Ui.CYAN, 5)[0]);
        sample.addView(gap(11));
        String[] options = {"应当，将要", "惊恐，警报", "判断，法官", "荣誉，光荣"};
        LinearLayout line = null;
        for (int i = 0; i < options.length; i++) {
            if (quick || i % 2 == 0) {
                line = row();
                if (i > 0) sample.addView(gap(8));
                sample.addView(line);
            } else line.addView(gap(8));
            LinearLayout answer = row();
            answer.setBackground(Ui.glass(14));
            answer.setPadding(dp(11), dp(9), dp(11), dp(9));
            answer.setMinimumHeight(dp(50));
            answer.addView(text(String.valueOf((char) ('A' + i)), 14, Ui.BLUE, true));
            answer.addView(gap(10));
            answer.addView(text(options[i], 14, Ui.TXT, false), stretch());
            line.addView(answer, stretch());
        }
        sample.addView(new View(act), fill());
        if (!quick) {
            sample.addView(gap(10));
            LinearLayout player = row();
            player.setPadding(dp(12), dp(13), dp(12), dp(13));
            player.setBackground(Ui.glass(15));
            player.addView(Ui.icon(act, "heart", 18, Ui.GREEN));
            player.addView(gap(6));
            player.addView(text("100 / 100", 13, Ui.TXT, true));
            player.addView(gap(8));
            player.addView(Ui.bar(act, 1, Ui.GREEN, Ui.GREEN, 7)[0], new LayoutParams(0, dp(7), 1f));
            player.addView(gap(12));
            player.addView(text("词魂 0", 13, Ui.GOLD, true));
            sample.addView(player);
        }
    }

    private LinearLayout pips(boolean combo) {
        LinearLayout row = row();
        for (int i = 0; i < 5; i++) {
            if (i > 0) row.addView(gap(4));
            View dot = new View(act);
            dot.setBackground(Ui.pill(i < (combo ? 2 : 1) ? Ui.BLUE : Ui.LINE, 0));
            row.addView(dot, lp(dp(combo ? 16 : 7), dp(combo ? 5 : 7)));
        }
        return row;
    }

    private TextView centered(String label, float size, int color) {
        TextView title = text(label, size, color, color != Ui.MUT);
        title.setGravity(Gravity.CENTER);
        return title;
    }
}
