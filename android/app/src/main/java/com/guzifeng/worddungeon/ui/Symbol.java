package com.guzifeng.worddungeon.ui;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

import androidx.core.graphics.PathParser;

/** Small optical-size symbols on a 24-unit grid. Paths are parsed once, never in draw(). */
final class Symbol extends Drawable {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path shape;
    private final int side;

    Symbol(String name, int side, int color) {
        this.side = side;
        paint.setColor(color);
        paint.setStyle("play".equals(name) || "pause".equals(name)
                ? Paint.Style.FILL : Paint.Style.STROKE);
        paint.setStrokeWidth("chevron".equals(name) || "back".equals(name) ? 2.3f : 1.85f);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        shape = PathParser.createPathFromPathData(path(name));
    }

    private static String path(String name) {
        switch (name) {
            case "book": return "M12 6Q8 3 2 4.5V19Q7 17 12 20Q17 17 22 19V4.5Q16 3 12 6V20";
            case "trophy": return "M6 3H18V8Q18 15 12 15Q6 15 6 8ZM6 5H2Q2 12 7 12M18 5H22Q22 12 17 12M12 15V19M7 21H17M9 21L10 19H14L15 21";
            case "settings": return "M10 2H14L14.7 4.6L16.8 5.5L19.2 4.2L21.5 8L19.5 10V14L21.5 16L19.2 19.8L16.8 18.5L14.7 19.4L14 22H10L9.3 19.4L7.2 18.5L4.8 19.8L2.5 16L4.5 14V10L2.5 8L4.8 4.2L7.2 5.5L9.3 4.6ZM15.5 12A3.5 3.5 0 1 1 8.5 12A3.5 3.5 0 1 1 15.5 12";
            case "sword": return "M7 14L17 3L21 2.8L20.7 7L10 17M4 11L13 20M8.5 15.5L3.5 20.5M2 19L5 22";
            case "infinity": return "M12 12C9 8 8 6.7 6 6.7C0.2 6.7 0.2 17.3 6 17.3C10.7 17.3 13.3 6.7 18 6.7C23.8 6.7 23.8 17.3 18 17.3C16 17.3 15 16 12 12";
            case "bolt": return "M14.2 2L4.5 13.4H11L9.8 22L19.5 10.6H13Z";
            case "play": return "M6 4.3Q6 2.2 8.2 3.4L20 10.6Q22 12 20 13.4L8.2 20.6Q6 21.8 6 19.7Z";
            case "pause": return "M5 4Q5 3 6 3H9Q10 3 10 4V20Q10 21 9 21H6Q5 21 5 20ZM14 4Q14 3 15 3H18Q19 3 19 4V20Q19 21 18 21H15Q14 21 14 20Z";
            case "chevron": return "M9 5L16 12L9 19";
            case "back": return "M15 4L7 12L15 20";
            case "flame": return "M12 22C4 22 1 14 7 7Q7.5 10 9 10C9 6 12 5 11.5 2Q17 4 17 10L19 8C23 17 18 22 12 22ZM12 21Q7 19 12 14Q17 19 12 21";
            case "clock": return circle(9.5f) + "M12 6.5V12L16 14.5";
            case "check": return "M4 12L9.5 17.5L20.5 6.5";
            case "close": return "M5.5 5.5L18.5 18.5M5.5 18.5L18.5 5.5";
            case "star": return "M12 2L15 8.4L22 9.4L17 14.2L18.2 21.2L12 18L5.8 21.2L7 14.2L2 9.4L9 8.4Z";
            case "chart": return "M4 19V12H7V19ZM10.5 19V5H13.5V19ZM17 19V9H20V19Z";
            case "heart": return "M12 21C8 18 2 13 2 8.8C2 3.3 9 1.5 12 6.7C15 1.5 22 3.3 22 8.8C22 13 16 18 12 21Z";
            case "target": return circle(9.5f) + circle(5.25f) + "M12 11.5V12.5";
            case "refresh": return "M20 9A8.5 8.5 0 1 0 20 15M20 4V9H15";
            case "spark": return "M10 3Q11 11 18 12Q11 13 10 21Q9 13 2 12Q9 11 10 3ZM19 2V7M16.5 4.5H21.5M19 17V21M17 19H21";
            case "calendar": return "M6 5H18Q21 5 21 8V18Q21 21 18 21H6Q3 21 3 18V8Q3 5 6 5ZM3 10H21M8 3V7M16 3V7M8 14H9M12 14H13M16 14H17M8 17H9M12 17H13";
            case "crown": return "M5 17L2 6L8 10L12 3L16 10L22 6L19 17ZM6 20H18";
            case "user": return "M16 7A4 4 0 1 1 8 7A4 4 0 1 1 16 7M4 21V19Q4 14 12 14Q20 14 20 19V21Z";
            case "info": return circle(9.5f) + "M11.9 7H12.1M10.5 11H12V17H13.5";
            case "arrow": return "M3 12H21M14 5L21 12L14 19";
            case "layers": return "M2 8L12 3L22 8L12 13ZM2 12L12 17L22 12M2 16L12 21L22 16";
            case "search": return "M17 10A7 7 0 1 1 3 10A7 7 0 1 1 17 10M15 15L21 21";
            case "gift": return "M2.5 8H21.5V12H2.5ZM4 12V21H20V12M12 8V21M12 8C3 8 4 3 7 3Q10 3 12 8Q14 3 17 3C20 3 21 8 12 8";
            case "shield": return "M12 2L21 6Q21 18 12 22Q3 18 3 6ZM8 12L11 15L16 9";
            case "plus": return "M5 12H19M12 5V19";
            case "minus": return "M5 12H19";
            case "lock": return "M6 10H18Q20 10 20 12V19Q20 21 18 21H6Q4 21 4 19V12Q4 10 6 10ZM7 10V7C7 0.5 17 0.5 17 7V10M12 14V17";
            case "drop": return "M12 2C10 6 5 11 5 15C5 24 19 24 19 15C19 11 14 6 12 2ZM9 15Q9 17 11 18";
            case "bag": return "M4 8H20L21 19Q21 21 19 21H5Q3 21 3 19ZM8 10V7C8 1 16 1 16 7V10";
            case "volume": return "M3 9H7L12 4V20L7 15H3ZM15.5 9Q18.5 12 15.5 15M18.5 5.5Q25 12 18.5 18.5";
            case "edit": return "M3 21L4 16L17 3Q18 2 19 3L21 5Q22 6 21 7L8 20ZM14 6L18 10";
            case "trash": return "M3 6H21M9 6V3H15V6M5 6L6 21H18L19 6M10 10V17M14 10V17";
            case "upload": return "M12 16V3M7 8L12 3L17 8M4 14V19Q4 21 6 21H18Q20 21 20 19V14";
            case "download": return "M12 3V15M7 10L12 15L17 10M4 14V19Q4 21 6 21H18Q20 21 20 19V14";
            case "flag": return "M4 22V4C10 0 14 8 21 4V15C14 19 10 11 4 15";
            case "alert": return circle(9.5f) + "M12 7V13M12 16.5V17";
            default: throw new IllegalArgumentException("Unknown symbol: " + name);
        }
    }

    private static String circle(float r) {
        return "M" + (12 + r) + " 12a" + r + " " + r + " 0 1 1 " + (-2 * r)
                + " 0a" + r + " " + r + " 0 1 1 " + (2 * r) + " 0";
    }

    @Override public void draw(Canvas canvas) {
        Rect r = getBounds();
        canvas.save();
        canvas.translate(r.left, r.top);
        canvas.scale(r.width() / 24f, r.height() / 24f);
        canvas.drawPath(shape, paint);
        canvas.restore();
    }

    @Override public int getIntrinsicWidth() { return side; }
    @Override public int getIntrinsicHeight() { return side; }
    @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); invalidateSelf(); }
    @Override public void setColorFilter(ColorFilter f) { paint.setColorFilter(f); invalidateSelf(); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
