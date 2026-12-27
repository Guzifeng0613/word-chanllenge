package com.guzifeng.worddungeon.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.view.View;
import android.view.animation.OvershootInterpolator;

/**
 * 词魔的原生小头像。96 × 96 的本地坐标让战斗页、设置预览使用同一套图案。
 * 渐变仅在更换角色时重建，入场与受击动画移动完整视图。
 */
public final class MonsterPortrait extends View {
    private static final OvershootInterpolator RECOIL = new OvershootInterpolator(1.55f);
    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private LinearGradient coat;
    private boolean ghost, guard, royal, confuser;
    private int dark;
    private boolean flash;
    private final Runnable clearFlash = () -> {
        flash = false;
        invalidate();
    };

    public MonsterPortrait(Context context, String id) {
        super(context);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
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
        invalidate();
    }

    /** 在命中帧就产生后坐和闪光。只有头像运动，题卡和选项位置保持不变。 */
    void strike(boolean strong, boolean defeated) {
        resetRecoil();
        if (!isShown() || !Ui.motion(getContext())) return;
        flash = true;
        invalidate();
        postDelayed(clearFlash, strong ? 66 : 48);
        setScaleX(strong ? 1.18f : 1.11f);
        setScaleY(strong ? .80f : .88f);
        setTranslationX(-Ui.dp(getContext(), strong ? 5 : 3));
        setTranslationY(-Ui.dp(getContext(), strong ? 4 : 2));
        setRotation(strong ? -15 : -9);
        animate().scaleX(defeated ? .88f : 1).scaleY(defeated ? .88f : 1)
                .rotation(defeated ? 8 : 0).alpha(defeated ? .62f : 1f)
                .translationX(0).translationY(0).setDuration(strong ? 155 : 130)
                .setInterpolator(RECOIL).start();
    }

    private void resetRecoil() {
        removeCallbacks(clearFlash);
        flash = false;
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

    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        float size = Math.min(getWidth(), getHeight());
        c.save();
        c.translate((getWidth() - size) / 2, (getHeight() - size) / 2);
        c.scale(size / 96f, size / 96f);

        ink.setColor(0x130F3269);
        c.drawOval(18, 81, 78, 89, ink);
        ink.setColor(dark);
        for (int side = 0; side < 2; side++) {
            c.save();
            if (side == 1) c.scale(-1, 1, 48, 48);
            // 悬空的小手和角
            path.rewind();
            path.moveTo(22, 52);
            path.cubicTo(8, 49, 2, 60, 7, 68);
            path.quadTo(10, 73, 22, 66);
            c.drawPath(path, ink);
            if (!royal && !ghost && !guard) {
                path.rewind();
                path.moveTo(19, 44);
                path.quadTo(9, 31, 14, 11);
                path.quadTo(24, 22, 39, 24);
                path.close();
                c.drawPath(path, ink);
            }
            c.restore();
        }

        path.rewind();
        path.moveTo(14, 55);
        path.cubicTo(14, 11, 80, 6, 82, 55);
        if (ghost) {
            path.quadTo(83, 67, 88, 77);
            path.quadTo(80, 85, 68, 76);
            path.quadTo(60, 90, 49, 78);
            path.quadTo(37, 90, 26, 76);
            path.quadTo(17, 85, 8, 77);
            path.quadTo(14, 67, 14, 55);
        } else {
            path.cubicTo(85, 89, 12, 91, 14, 55);
        }
        ink.setShader(coat);
        c.drawPath(path, ink);
        ink.setShader(null);
        ink.setColor(0x50FFFFFF);
        c.drawOval(29, 26, 41, 31, ink);
        c.drawCircle(25, 34, 2, ink);

        if (royal) {
            path.rewind();
            path.moveTo(31, 27);
            path.lineTo(24, 8);
            path.lineTo(39, 16);
            path.lineTo(48, 3);
            path.lineTo(57, 16);
            path.lineTo(72, 8);
            path.lineTo(65, 27);
            path.close();
            ink.setColor(0xFFFFC34E);
            c.drawPath(path, ink);
            ink.setColor(0xFFE68A1B);
            c.drawRoundRect(30, 24, 66, 28, 2, 2, ink);
            ink.setColor(Ui.WHITE);
            c.drawCircle(48, 18, 3, ink);
        } else if (guard) {
            ink.setColor(0xFF246485);
            c.drawRoundRect(14, 31, 82, 48, 9, 9, ink);
            ink.setColor(0xFFB5E3EB);
            c.drawRoundRect(44, 17, 52, 43, 4, 4, ink);
        }

        // 深色面罩与高光
        ink.setColor(0x32FFFFFF);
        c.drawRoundRect(22, 40, 74, 70, 15, 15, ink);
        ink.setColor(0xFF232E51);
        c.drawRoundRect(22, 38, 74, 68, 15, 15, ink);
        ink.setColor(0xFF354266);
        c.drawRoundRect(29, 40, 67, 49, 5, 5, ink);
        ink.setColor(royal ? 0xFFFFD579 : 0xFFD1FDFF);
        for (int side = 0; side < 2; side++) {
            c.save();
            if (side == 1) c.scale(-1, 1, 48, 48);
            if (!ghost) c.rotate(confuser || royal ? 28 : 13, 37, 53);
            c.drawRoundRect(34, 47, 40, 60, 3, 3, ink);
            c.restore();
        }
        ink.setColor(0xAAFFFFFF);
        c.drawRoundRect(43, 73, 53, 76, 1.5f, 1.5f, ink);
        if (flash) {
            ink.setColor(0xA8FFFFFF);
            c.drawPath(path, ink);
        }
        c.restore();
    }
}
