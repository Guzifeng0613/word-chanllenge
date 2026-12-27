package com.guzifeng.worddungeon.ui;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/**
 * 首页的城堡插画。以 340 × 144 为设计坐标，城堡等比靠右下方，
 * 宽屏只延伸左侧云雾，不拉伸塔楼。绘制与进度条分层，不需要逐帧更新。
 */
final class CastleScene extends Drawable {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final Shader sky = new LinearGradient(210, 0, 218, 142,
            new int[]{0xff91c7ff, 0xffbce6ff, 0xfffaead7}, null, Shader.TileMode.CLAMP);
    private final Shader mist = new LinearGradient(74, 0, 202, 0,
            new int[]{0xffeff8ff, 0xddeff8ff, 0x00eff8ff},
            new float[]{0f, .38f, 1f}, Shader.TileMode.CLAMP);
    private final Shader slope = new LinearGradient(0, 92, 0, 153,
            0xff489d9e, 0xff2c568e, Shader.TileMode.CLAMP);

    @Override public void draw(Canvas c) {
        if (getBounds().isEmpty()) return;
        float w = getBounds().width(), h = getBounds().height();
        float scale = Math.min(w / 340f, h / 144f);
        float left = 340 - w / scale, top = 144 - h / scale;
        c.save();
        c.translate(getBounds().right, getBounds().bottom);
        c.scale(scale, scale);
        c.translate(-340, -144);
        paint.setShader(sky);
        c.drawRect(left, top, 340, 144, paint);
        paint.setShader(null);
        // 朝阳，错落的云层和远山。
        dot(c, 294, 38, 27, 0x22fff9dd);
        dot(c, 294, 38, 20, 0x4cfff7dc);
        dot(c, 294, 38, 15, 0xfffff4c9);
        cloud(c, 145, 41, 1.05f);
        cloud(c, 258, 28, .49f);
        cloud(c, 306, 51, .84f);
        cloud(c, 114, 75, .67f);
        bird(c, 195, 25, 4);
        bird(c, 186, 19, 3);
        bird(c, 180, 31, 2.5f);

        path.rewind();
        path.moveTo(60, 124);
        path.lineTo(150, 66);
        path.lineTo(172, 87);
        path.lineTo(198, 59);
        path.lineTo(252, 105);
        path.lineTo(313, 60);
        path.lineTo(340, 81);
        path.lineTo(340, 144);
        path.lineTo(60, 144);
        fill(c, 0xffa5c8ef);
        tri(c, 272, 94, 313, 60, 305, 78, 0xffc8e4fc);
        tri(c, 181, 78, 198, 59, 192, 77, 0xffd3e7fa);
        path.rewind();
        path.moveTo(70, 112);
        path.quadTo(135, 79, 187, 94);
        path.quadTo(214, 102, 263, 98);
        path.lineTo(287, 83);
        path.lineTo(297, 89);
        path.lineTo(340, 65);
        path.lineTo(340, 144);
        path.lineTo(70, 144);
        fill(c, 0xff80addc);
        path.rewind();
        path.moveTo(110, 140);
        path.quadTo(196, 81, 241, 114);
        path.quadTo(304, 101, 340, 81);
        path.lineTo(340, 144);
        fill(c, 0xff5487bf);

        // 山脊上的城堡，亮面朝左，深色屋顶和珊瑚旗帜。
        tower(c, 259, 50, 17, 91, 19);
        flag(c, 236, 17, 17);
        tower(c, 236, 48, 25, 89, 31);
        tower(c, 217, 65, 21, 99, 22);
        tower(c, 276, 69, 18, 98, 23);
        rect(c, 209, 72, 273, 104, 0xffb0c5e2);
        rect(c, 209, 69, 273, 74, 0xffe7e8e7);
        for (int i = 0; i < 8; i++) rect(c, 211 + i * 8, 66, 216 + i * 8, 71, 0xfffff8ea);
        tower(c, 200, 78, 16, 104, 17);
        tower(c, 287, 81, 14, 104, 16);
        // 拱门和内墙。
        rect(c, 227, 80, 260, 108, 0xfffdf2d9);
        rect(c, 225, 78, 262, 82, 0xfffffcf4);
        rect(c, 253, 82, 260, 107, 0xffbfd1e6);
        for (int i = 0; i < 4; i++) rect(c, 226 + i * 10, 74, 231 + i * 10, 79, 0xfffffbef);
        arch(c, 241, 86, 8.4f, 106, 0xff809ac3);
        arch(c, 242, 88, 6.7f, 106, 0xff233e73);
        arch(c, 241, 92, 3.8f, 106, 0xffffc45e);
        for (int i = 0; i < 2; i++) {
            arch(c, 214 + 8 * i, 81, 1.8f, 89, 0xff6988b8);
            arch(c, 266 + 8 * i, 81, 1.8f, 89, 0xff6988b8);
        }

        // 近景树林与山路。
        for (int i = 0; i < 6; i++) {
            fir(c, 152 + i * 9, 116 - i * 2, 16 + i % 3 * 5, 0xff4d91b1);
            fir(c, 289 + i * 10, 110 - i * 2, 22 + i % 3 * 6, 0xff377fac);
        }
        path.rewind();
        path.moveTo(85, 144);
        path.quadTo(145, 120, 187, 105);
        path.quadTo(226, 101, 260, 104);
        path.quadTo(297, 99, 340, 116);
        path.lineTo(340, 144);
        paint.setShader(slope);
        c.drawPath(path, paint);
        paint.setShader(null);
        path.rewind();
        path.moveTo(128, 144);
        path.quadTo(177, 96, 253, 103);
        path.quadTo(284, 104, 300, 113);
        path.quadTo(252, 111, 244, 119);
        path.quadTo(221, 131, 210, 144);
        fill(c, 0xff8dd8be);
        path.rewind();
        path.moveTo(239, 103);
        path.cubicTo(195, 113, 271, 115, 195, 144);
        path.lineTo(230, 144);
        path.cubicTo(285, 114, 203, 113, 246, 103);
        fill(c, 0xffffe3b1);
        fir(c, 203, 116, 21, 0xff357d97);
        fir(c, 211, 119, 16, 0xff1b6685);
        fir(c, 266, 119, 20, 0xff27628b);
        fir(c, 275, 116, 29, 0xff277399);
        path.rewind();
        path.moveTo(225, 144);
        path.quadTo(295, 120, 340, 108);
        path.lineTo(340, 144);
        fill(c, 0xff2f659c);
        for (int i = 0; i < 5; i++) {
            fir(c, 273 + i * 17, 144 - i * 4, 27 + i % 3 * 7, 0xff224e80);
        }
        fir(c, 327, 139, 68, 0xff164475);
        fir(c, 179, 143, 39, 0xff326b8d);
        fir(c, 190, 145, 24, 0xff245877);
        paint.setShader(mist);
        c.drawRect(left, top, 340, 144, paint);
        paint.setShader(null);
        c.restore();
    }

    private void tower(Canvas c, float x, float y, float width, float base, float roof) {
        float l = x - width / 2, r = x + width / 2;
        rect(c, l, y, r, base, 0xfffff4da);
        rect(c, x + width * .1f, y, r, base, 0xff9ab4d8);
        rect(c, l, y, r, y + 3, 0xff92a7ca);
        tri(c, l - 3, y, x, y - roof, r + 3, y, 0xff326bcb);
        tri(c, x, y - roof, r + 3, y, x + width * .12f, y, 0xff1e4895);
        tri(c, l - 3, y, x, y - roof, l + 2, y, 0xff5aa4ed);
        arch(c, x - width * .19f, y + 6, width * .086f, y + 6 + width * .42f, 0xff2a548b);
        arch(c, x + width * .28f, y + 6, width * .057f, y + 6 + width * .39f, 0xff385c99);
    }

    private void flag(Canvas c, float x, float y, float w) {
        rect(c, x - .6f, y - 12, x + .6f, y + 2, 0xff365689);
        path.rewind();
        path.moveTo(x, y - 12);
        path.cubicTo(x + 6, y - 16, x + 11, y - 9, x + w, y - 12);
        path.lineTo(x + w - 3, y - 8);
        path.lineTo(x + w, y - 5);
        path.cubicTo(x + 10, y - 3, x + 6, y - 9, x, y - 5);
        fill(c, 0xfffa6453);
    }

    private void fir(Canvas c, float x, float base, float h, int color) {
        for (int i = 0; i < 3; i++) {
            float y = base - i * h * .22f;
            float w = h * (.23f - i * .044f);
            tri(c, x - w, y, x, y - h * .56f, x + w, y, color);
        }
    }

    private void cloud(Canvas c, float x, float y, float s) {
        c.save();
        c.translate(x, y);
        c.scale(s, s);
        path.rewind();
        path.moveTo(0, 0);
        path.quadTo(3, -6, 12, -6);
        path.cubicTo(14, -21, 35, -24, 39, -10);
        path.quadTo(52, -10, 54, -3);
        path.lineTo(67, 0);
        fill(c, 0xaaffffff);
        c.restore();
    }

    private void bird(Canvas c, float x, float y, float s) {
        path.rewind();
        path.moveTo(x - s, y - s * .5f);
        path.quadTo(x - s * .5f, y - s * .6f, x, y);
        path.quadTo(x + s * .5f, y - s * .6f, x + s, y - s * .5f);
        path.lineTo(x, y + s * .4f);
        fill(c, 0xff436fa7);
    }

    private void arch(Canvas c, float x, float y, float radius, float base, int color) {
        dot(c, x, y + radius, radius, color);
        rect(c, x - radius, y + radius, x + radius, base, color);
    }

    private void dot(Canvas c, float x, float y, float r, int color) {
        paint.setColor(color);
        c.drawCircle(x, y, r, paint);
    }

    private void rect(Canvas c, float x, float y, float r, float b, int color) {
        paint.setColor(color);
        c.drawRect(x, y, r, b, paint);
    }

    private void tri(Canvas c, float x, float y, float x1, float y1, float x2, float y2, int color) {
        path.rewind();
        path.moveTo(x, y);
        path.lineTo(x1, y1);
        path.lineTo(x2, y2);
        fill(c, color);
    }

    private void fill(Canvas c, int color) {
        paint.setColor(color);
        c.drawPath(path, paint);
    }

    @Override public void setAlpha(int alpha) {}
    @Override public void setColorFilter(ColorFilter filter) {}
    @Override public int getOpacity() { return PixelFormat.OPAQUE; }
}
