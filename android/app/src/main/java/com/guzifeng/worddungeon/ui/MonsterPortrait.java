package com.guzifeng.worddungeon.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

/** 在 96 × 96 的局部坐标里画词魔。受击只改变角色姿态，不移动弹道的命中点。 */
public final class MonsterPortrait extends View {
    private static final class Pose {
        final float x, y, turn, width, height, arms;

        Pose(float x, float y, float turn, float width, float height, float arms) {
            this.x = x;
            this.y = y;
            this.turn = turn;
            this.width = width;
            this.height = height;
            this.arms = arms;
        }
    }

    private static final Pose READY = new Pose(0, 0, 0, 1, 1, 0);
    private static final Pose SQUASH = new Pose(0, 6, -3, 1.06f, .82f, 12);
    private static final Pose CRUSH = new Pose(0, 10, -5, 1.08f, .68f, 20);
    private static final Pose RECOIL = new Pose(-4, -4, -9, .90f, .99f, 24);
    private static final Pose LAUNCH = new Pose(-6, -5, -14, .83f, .95f, 36);
    private static final Pose LAND = new Pose(1, 3, 4, 1.03f, .93f, -10);
    private static final Pose FLOP = new Pose(3, 17, 21, .91f, .56f, -36);
    private static final Pose DOWN = new Pose(2, 12, 15, .89f, .77f, -28);

    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path body = new Path();
    private final Path hand = new Path();
    private final Path horn = new Path();
    private final Path crown = new Path();
    private LinearGradient coat;
    private boolean ghost, guard, royal, confuser;
    private int dark;
    private boolean heavy, defeated;
    private long hitAt = -1;

    public MonsterPortrait(Context context, String id) {
        super(context);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        ink.setStrokeCap(Paint.Cap.ROUND);
        ink.setStrokeJoin(Paint.Join.ROUND);

        hand.moveTo(22, 52);
        hand.cubicTo(8, 49, 2, 60, 7, 68);
        hand.quadTo(10, 73, 22, 66);
        hand.close();
        horn.moveTo(19, 44);
        horn.quadTo(9, 31, 14, 11);
        horn.quadTo(24, 22, 39, 24);
        horn.close();
        crown.moveTo(31, 27);
        crown.lineTo(24, 8);
        crown.lineTo(39, 16);
        crown.lineTo(48, 3);
        crown.lineTo(57, 16);
        crown.lineTo(72, 8);
        crown.lineTo(65, 27);
        crown.close();
        setMonster(id);
    }

    public void setMonster(String id) {
        resetRecoil();
        ghost = "ghost".equals(id);
        guard = "speller".equals(id);
        confuser = "confuser".equals(id);
        royal = "overlord".equals(id) || id != null && id.startsWith("boss");
        int light;
        if (royal) {
            light = 0xFFFF997B;
            dark = 0xFFC23855;
        } else if (ghost) {
            light = 0xFF94E5FF;
            dark = 0xFF497BCD;
        } else if (guard) {
            light = 0xFF73DED3;
            dark = 0xFF177879;
        } else if (confuser) {
            light = 0xFFD3A4FF;
            dark = 0xFF7444D4;
        } else if ("polysem".equals(id)) {
            light = 0xFFFFCB79;
            dark = 0xFFE46942;
        } else {
            light = 0xFF83AEFF;
            dark = 0xFF3657CF;
        }
        coat = new LinearGradient(28, 18, 63, 86, light, dark, Shader.TileMode.CLAMP);
        body.rewind();
        body.moveTo(14, 55);
        body.cubicTo(14, 11, 80, 6, 82, 55);
        if (ghost) {
            body.quadTo(83, 67, 88, 77);
            body.quadTo(80, 85, 68, 76);
            body.quadTo(60, 90, 49, 78);
            body.quadTo(37, 90, 26, 76);
            body.quadTo(17, 85, 8, 77);
            body.quadTo(14, 67, 14, 55);
        } else {
            body.cubicTo(85, 89, 12, 91, 14, 55);
        }
        body.close();
        invalidate();
    }

    /** 命中时中止入场或上一次受击。减少动态效果下直接显示最终姿态。 */
    void strike(boolean strong, boolean defeated) {
        resetRecoil();
        this.defeated = defeated;
        heavy = strong || defeated;
        if (isShown() && Ui.motion(getContext())) hitAt = SystemClock.uptimeMillis();
        invalidate();
    }

    private void resetRecoil() {
        hitAt = -1;
        defeated = heavy = false;
        animate().cancel();
        setTranslationX(0);
        setTranslationY(0);
        setRotation(0);
        setScaleX(1);
        setScaleY(1);
        setAlpha(1);
    }

    @Override protected void onDetachedFromWindow() {
        resetRecoil();
        super.onDetachedFromWindow();
    }

    private static float mix(float a, float b, float t) {
        return a + (b - a) * t;
    }

    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        float size = Math.min(getWidth(), getHeight());
        if (size <= 0) return;
        c.save();
        c.translate((getWidth() - size) / 2, (getHeight() - size) / 2);
        c.scale(size / 96f, size / 96f);

        Pose from = defeated ? DOWN : READY;
        Pose to = from;
        float t = 0, flash = 0;
        boolean wince = false;
        if (hitAt >= 0) {
            long elapsed = SystemClock.uptimeMillis() - hitAt;
            int hold = heavy ? 42 : 30;
            int peak = heavy ? 88 : 64;
            int land = heavy ? 148 : 113;
            int finish = heavy ? 196 : 154;
            Pose compressed = heavy ? CRUSH : SQUASH;
            Pose recoil = heavy ? LAUNCH : RECOIL;
            Pose landing = defeated ? FLOP : LAND;
            wince = elapsed < peak + 15;
            flash = Math.max(0, 1 - Math.max(0, elapsed - hold) / 39f);
            if (elapsed < hold) {
                from = to = compressed;
            } else if (elapsed < peak) {
                from = compressed;
                to = recoil;
                float left = (peak - elapsed) / (float) (peak - hold);
                t = 1 - left * left;
            } else if (elapsed < land) {
                from = recoil;
                to = landing;
                t = (elapsed - peak) / (float) (land - peak);
                t *= t;
            } else if (elapsed < finish) {
                from = landing;
                float left = (finish - elapsed) / (float) (finish - land);
                t = 1 - left * left;
            } else hitAt = -1;
            if (hitAt >= 0) postInvalidateOnAnimation();
        }

        float y = mix(from.y, to.y, t);
        // 阴影留在地面。受击时角色从阴影上方弹开，落下后压扁再恢复。
        ink.setColor(y < 0 ? 0x0B0F3269 : 0x190F3269);
        c.drawOval(18 - y * .4f, 81, 78 + y * .4f, 89, ink);
        c.translate(mix(from.x, to.x, t), y);
        c.rotate(mix(from.turn, to.turn, t), 48, 50);
        c.scale(mix(from.width, to.width, t), mix(from.height, to.height, t), 48, 50);
        float arms = mix(from.arms, to.arms, t);
        drawCoat(c, arms, flash);
        drawVisor(c, wince, defeated && !wince);
        c.restore();
    }

    private void drawCoat(Canvas c, float arms, float flash) {
        ink.setColor(dark);
        for (int side = 0; side < 2; side++) {
            c.save();
            if (side == 1) c.scale(-1, 1, 48, 48);
            if (!royal && !ghost && !guard) c.drawPath(horn, ink);
            // 抬手时向内收，重击压缩也要留出头像边缘。
            if (arms > 0) c.translate(arms * .09f, 0);
            c.rotate(arms, 21, 57);
            c.drawPath(hand, ink);
            c.restore();
        }
        ink.setShader(coat);
        c.drawPath(body, ink);
        ink.setShader(null);
        if (flash > 0) {
            ink.setColor(heavy ? 0xFFFFEBC3 : Ui.WHITE);
            ink.setAlpha(Math.round(flash * (heavy ? 194 : 154)));
            c.drawPath(body, ink);
        }
        ink.setColor(0x50FFFFFF);
        c.drawOval(29, 26, 41, 31, ink);
        c.drawCircle(25, 34, 2, ink);
        if (royal) {
            c.save();
            if (defeated && arms < 0) c.rotate(-19, 48, 23);
            ink.setColor(0xFFFFC34E);
            c.drawPath(crown, ink);
            ink.setColor(0xFFE68A1B);
            c.drawRoundRect(30, 24, 66, 28, 2, 2, ink);
            ink.setColor(Ui.WHITE);
            c.drawCircle(48, 18, 3, ink);
            c.restore();
        } else if (guard) {
            ink.setColor(0xFF246485);
            c.drawRoundRect(14, 31, 82, 48, 9, 9, ink);
            ink.setColor(0xFFB5E3EB);
            c.drawRoundRect(44, 17, 52, 43, 4, 4, ink);
        }
    }

    private void drawVisor(Canvas c, boolean wince, boolean down) {
        ink.setColor(0x32FFFFFF);
        c.drawRoundRect(22, 40, 74, 70, 15, 15, ink);
        ink.setColor(0xFF232E51);
        c.drawRoundRect(22, 38, 74, 68, 15, 15, ink);
        ink.setColor(0xFF354266);
        c.drawRoundRect(29, 40, 67, 49, 5, 5, ink);
        ink.setColor(down || wince && heavy ? 0xFFFFDA7D : royal ? 0xFFFFD579 : 0xFFD1FDFF);
        ink.setStrokeWidth(4.6f);
        for (int side = 0; side < 2; side++) {
            c.save();
            if (side == 1) c.scale(-1, 1, 48, 48);
            if (down) {
                c.drawLine(32, 48, 42, 58, ink);
                c.drawLine(32, 58, 42, 48, ink);
            } else if (wince) {
                c.drawLine(32, 48, 42, 53, ink);
                c.drawLine(42, 53, 32, 58, ink);
            } else {
                if (!ghost) c.rotate(confuser || royal ? 28 : 13, 37, 53);
                c.drawRoundRect(34, 47, 40, 60, 3, 3, ink);
            }
            c.restore();
        }
        ink.setColor(0xAAFFFFFF);
        if (down) c.drawOval(44, 71, 52, 78, ink);
        else c.drawRoundRect(43, 73, 53, 76, 1.5f, 1.5f, ink);
    }
}
