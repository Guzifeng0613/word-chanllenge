package com.guzifeng.worddungeon.ui;

/** A single cubic in battle coordinates. The shoulders keep the shot away from the word. */
final class AttackPath {
    private float sx, sy, ax, ay, bx, by, ex, ey;

    void aim(float x, float y, float targetX, float targetY, float width, float height, float dp) {
        sx = x;
        sy = y;
        ex = targetX;
        ey = targetY;
        float dx = ex - sx, dy = ey - sy;
        if (Math.abs(dx) > Math.abs(dy) * 1.15f) {
            // Landscape. Sweep above the two panels, then cut back toward the target.
            float top = clamp(Math.min(sy, ey) - Math.abs(dx) * .19f, 14 * dp, height);
            ax = sx + dx * .27f;
            ay = top;
            bx = sx + dx * .75f;
            by = top;
        } else {
            float side = sx < width * .5f ? -1f : 1f;
            float edge = sx + side * Math.min(148 * dp, Math.abs(dy) * .49f);
            edge = clamp(edge, 16 * dp, width - 16 * dp);
            ax = edge;
            ay = sy + dy * .45f;
            bx = edge + (ex - edge) * .09f;
            by = sy + dy * .95f;
        }
    }

    float x(float t) { return cubic(sx, ax, bx, ex, t); }
    float y(float t) { return cubic(sy, ay, by, ey, t); }

    static int duration(float distanceDp) {
        return Math.round(90 + clamp(distanceDp * .095f, 0, 42));
    }

    static boolean milestone(int combo) {
        return combo == 3 || combo == 8 || combo == 12 || combo > 0 && combo % 5 == 0;
    }

    private static float cubic(float start, float a, float b, float end, float t) {
        float s = 1f - t;
        return s * s * (s * start + 3 * t * a) + t * t * (3 * s * b + t * end);
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }
}
