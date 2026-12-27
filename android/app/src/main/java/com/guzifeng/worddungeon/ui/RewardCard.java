package com.guzifeng.worddungeon.ui;

import android.content.Context;
import android.graphics.Camera;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONObject;

/**
 * 翻动的只有绘制平面。整张卡从第一帧就能被点按和朗读，手指按下时立即亮出对应牌面。
 * 卡面的真实高度由说明文字决定，牌背与光效共用同一边界，不改变列表的测量结果。
 */
final class RewardCard extends FrameLayout {
    enum Tier {
        COMMON("普通", Ui.CYAN, 0xff2979db, 0xff66c9ff, 0xffe9f5ff),
        RARE("稀有", Ui.GOLD, 0xffc46a06, 0xffffcd40, 0xfffff5de),
        EPIC("史诗", Ui.PURPLE, 0xff8041d0, 0xffca98ff, 0xfff2eaff);

        final String label;
        final int ink, accent, light, paper;

        Tier(String label, int ink, int accent, int light, int paper) {
            this.label = label;
            this.ink = ink;
            this.accent = accent;
            this.light = light;
            this.paper = paper;
        }
    }

    private static final int TURN_MS = 148;
    private static final int EDGE_MS = 54;
    private static final int FINISH_MS = 600;
    private final Camera camera = new Camera();
    private final Matrix tilt = new Matrix();
    private final RectF area = new RectF();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final GradientDrawable face, back, pill;
    private final RewardLight light;
    private final Symbol seal;
    private final View jewel;
    private final TextView pick;
    private final float density, corner;
    private float elapsed = FINISH_MS;
    private boolean pinned;

    final Tier tier;
    final JSONObject data;

    RewardCard(Context c, JSONObject data) {
        super(c);
        this.data = data;
        int rarity = data.optInt("rarity");
        tier = rarity >= 2 ? Tier.EPIC : rarity == 1 ? Tier.RARE : Tier.COMMON;
        light = new RewardLight(c, tier.accent);
        density = getResources().getDisplayMetrics().density;
        corner = dp(19);
        camera.setLocation(0, 0, -density * 640 / 72);
        face = Ui.gradient(19, tier.paper, 0xfffcfdff, 0);
        face.setStroke(Math.max(1, dp(.8f)), tier.accent & 0xffffff | 0x3c000000);
        back = Ui.gradient(19, 0xff3977d5, 0xff4e49a8, 45);
        seal = new Symbol("layers", dp(26), Ui.WHITE);
        seal.setBounds(-dp(13), -dp(13), dp(13), dp(13));
        setClipChildren(false);
        setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS);

        boolean narrow = getResources().getConfiguration().screenWidthDp < 360;
        LinearLayout row = new LinearLayout(c);
        row.setBaselineAligned(false);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(narrow ? 94 : 102));
        row.setPadding(dp(narrow ? 9 : 13), dp(13), dp(narrow ? 10 : 14), dp(13));
        jewel = new Jewel(c, tier, glyph(data.optString("id")));
        int size = dp(narrow ? 41 : 49);
        row.addView(jewel, size, size);
        row.addView(Ui.spacer(c, narrow ? 8 : 11));

        String name = data.optString("name", "词典卡");
        LinearLayout copy = new LinearLayout(c);
        copy.setOrientation(LinearLayout.VERTICAL);
        copy.setPadding(0, 0, dp(7), 0);
        LinearLayout heading = new LinearLayout(c);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        heading.setBaselineAligned(false);
        heading.addView(Ui.text(c, name, 16, Ui.TXT, true), -2, -2);
        heading.addView(Ui.spacer(c, 7));
        TextView title = Ui.text(c, tier.label, 11.5f, tier.ink, true);
        title.setBackground(Ui.card(7, tier.accent & 0xffffff | 0x18000000, 0, 0));
        title.setPadding(dp(6), dp(2), dp(6), dp(2));
        heading.addView(title);
        copy.addView(heading);
        TextView effect = Ui.text(c, data.optString("effect", ""), 13, 0xff3d4e66, false);
        effect.setPadding(0, dp(5), 0, 0);
        effect.setLineSpacing(dp(2), 1f);
        copy.addView(effect);
        row.addView(copy, new LinearLayout.LayoutParams(0, -2, 1));

        pick = Ui.text(c, "选择", 14, tier.ink, true);
        pick.setGravity(Gravity.CENTER);
        pick.setMinHeight(dp(44));
        pick.setMinWidth(dp(48));
        int pad = dp(narrow ? 9 : 12);
        pick.setPadding(pad, dp(8), pad, dp(8));
        pill = Ui.card(14, tier.accent & 0xffffff | 0x1c000000, 0, 0);
        pick.setBackground(pill);
        row.addView(pick);
        addView(row, new LayoutParams(-1, -2));
        setContentDescription("选择" + tier.label + "卡，" + name + "，" + effect.getText());
        Ui.navigationButton(this);
    }

    private static String glyph(String id) {
        switch (id) {
            case "steady": case "lifesteal": case "immortal": return "heart";
            case "shield": case "unstop": return "shield";
            case "warmup": case "timectrl": case "timewarp": return "clock";
            case "critstorm": case "combolightning": case "flash": return "bolt";
            case "soulmagnet": case "spellmaster": return "spark";
            case "wordfire": case "braver": return "flame";
            case "deadly": case "doubleedged": case "firstblood": return "sword";
            case "glasscannon": case "retreat": return "target";
            case "combomaster": case "buildup": return "layers";
            default: return "book";
        }
    }

    private int dp(float n) { return Ui.dp(getContext(), n); }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        area.set(0, 0, w, h);
        face.setBounds(0, 0, w, h);
        back.setBounds(0, 0, w, h);
    }

    void render(float ms) {
        int end = tier == Tier.COMMON ? 410 : FINISH_MS;
        if (pinned || elapsed == ms || (elapsed >= end && ms >= end)) return;
        elapsed = ms;
        invalidate();
    }

    void settle() {
        pinned = true;
        elapsed = FINISH_MS;
        invalidate();
    }

    View action() { return pick; }

    @Override protected void drawableStateChanged() {
        super.drawableStateChanged();
        if (pill == null) return;
        boolean active = isPressed() || isSelected();
        if (active) settle();
        pick.setTextColor(active ? Ui.WHITE : tier.ink);
        pill.setColor(active ? tier.ink : tier.accent & 0xffffff | 0x1c000000);
        invalidate();
    }

    @Override protected void dispatchDraw(Canvas canvas) {
        int restore = canvas.save();
        float cx = area.centerX(), cy = area.centerY();
        if (elapsed < TURN_MS) {
            float angle;
            if (elapsed < EDGE_MS) {
                float p = elapsed / EDGE_MS;
                angle = -6 - 84 * p * p;
            } else {
                float p = (elapsed - EDGE_MS) / (TURN_MS - EDGE_MS);
                float remain = 1 - p;
                angle = 90 * remain * remain * remain - 4 * p * (float) Math.sin(Math.PI * p);
            }
            // 侧面有厚度。即使一帧恰落在 90°，也不出现一块空白。
            float edge = Math.abs(angle) / 90f;
            if (edge > .65f) {
                paint.setColor(0xff789bcf);
                paint.setAlpha((int) (210 * (edge - .65f) / .35f));
                float d = density * 2.2f;
                canvas.drawRoundRect(d, cy - d, area.right - d, cy + d, d, d, paint);
            }
            camera.save();
            camera.rotateX(angle);
            camera.getMatrix(tilt);
            camera.restore();
            tilt.preTranslate(-cx, -cy);
            tilt.postTranslate(cx, cy);
            canvas.concat(tilt);
        }
        if (elapsed < EDGE_MS) {
            drawBack(canvas, cx, cy);
        } else {
            face.draw(canvas);
            super.dispatchDraw(canvas);
            if (isPressed() || isSelected()) {
                paint.setColor(tier.accent & 0xffffff | 0x13000000);
                canvas.drawRoundRect(area, corner, corner, paint);
            }
            if (elapsed < FINISH_MS) {
                light.sweep(canvas, area, corner, (elapsed - 75) / 335);
                if (tier != Tier.COMMON) {
                    float x = jewel.getLeft() + jewel.getWidth() / 2f;
                    light.burst(canvas, x, cy, jewel.getWidth() * .47f,
                            (elapsed - 102) / 498, tier == Tier.EPIC ? 8 : 5);
                }
            }
        }
        canvas.restoreToCount(restore);
    }

    private void drawBack(Canvas canvas, float cx, float cy) {
        back.draw(canvas);
        canvas.translate(cx, cy);
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(0x73ffffff);
        paint.setStrokeWidth(density);
        float d = 6 * density;
        canvas.drawRoundRect(-cx + d, -cy + d, cx - d, cy - d, corner - d, corner - d, paint);
        canvas.drawLine(-cx + 4 * d, 0, -6 * d, 0, paint);
        canvas.drawLine(cx - 4 * d, 0, 6 * d, 0, paint);
        canvas.save();
        canvas.rotate(45);
        for (int i = 0; i < 2; i++) {
            float r = (3 + i) * d;
            canvas.drawRoundRect(-r, -r, r, r, d, d, paint);
        }
        canvas.restore();
        paint.setStyle(Paint.Style.FILL);
        seal.draw(canvas);
    }

    /** 以八个切面包围图标。深浅两层切边区分卡阶，中心图标提示实际效果。 */
    private static final class Jewel extends View {
        private static final int[] X = {15, 35, 48, 48, 35, 15, 2, 2};
        private static final int[] Y = {1, 1, 14, 36, 49, 49, 36, 14};
        private static final int[] TINT = {0x68ffffff, 0x4dffffff, 0x1affffff, 0x29123266,
                0x42123266, 0x32123266, 0x1fffffff, 0x75ffffff};
        private final Path outline = new Path();
        private final Path[] facets = new Path[8];
        private final Paint crystal = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint tint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Symbol symbol;

        Jewel(Context c, Tier tier, String glyph) {
            super(c);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            symbol = new Symbol(glyph, 26, Ui.WHITE);
            symbol.setBounds(12, 12, 38, 38);
            crystal.setShader(new LinearGradient(12, 1, 35, 42,
                    tier.light, tier.accent, Shader.TileMode.CLAMP));
            outline.moveTo(X[0], Y[0]);
            for (int i = 0; i < facets.length; i++) {
                int next = (i + 1) % X.length;
                outline.lineTo(X[next], Y[next]);
                Path side = new Path();
                side.moveTo(X[i], Y[i]);
                side.lineTo(X[next], Y[next]);
                side.lineTo(inset(X[next]), inset(Y[next]));
                side.lineTo(inset(X[i]), inset(Y[i]));
                side.close();
                facets[i] = side;
            }
            outline.close();
        }

        private static float inset(int v) { return 25 + .76f * (v - 25); }

        @Override protected void onDraw(Canvas c) {
            c.save();
            c.scale(getWidth() / 50f, getHeight() / 50f);
            c.drawPath(outline, crystal);
            for (int i = 0; i < facets.length; i++) {
                tint.setColor(TINT[i]);
                c.drawPath(facets[i], tint);
            }
            symbol.draw(c);
            c.restore();
        }
    }
}
