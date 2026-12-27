package com.guzifeng.worddungeon.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

/**
 * One frame clock for the finger, projectile and impact. Only the presentation is deferred:
 * the quiz, rewards, input lock and advance action never wait for this layer.
 */
final class BattleEffects extends View {
    interface Contact { void show(boolean animated); }

    private static final int TOUCH = 175, WAKE = 116, BURST = 294, SURGE = 390;
    private static final int ICE = 0xFF00CDF5, BLUE = 0xFF1765EF, VIOLET = 0xFF8246F0;
    private static final int AMBER = 0xFFFFB626, FIRE = 0xFFED6022, CORAL = 0xFFF04752;
    private final float dp;
    private final AttackPath path = new AttackPath();
    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path shape = new Path();
    private final RadialGradient shine = new RadialGradient(0, 0, 1,
            new int[]{0xFFFFFFFF, 0xA0FFFFFF, 0x00FFFFFF}, null, Shader.TileMode.CLAMP);
    private final Rect bounds = new Rect();
    private final int[] origin = new int[2];
    private final float[] vx = new float[32], vy = new float[32], rotation = new float[32];
    private final float[] px = new float[24], py = new float[24], nx = new float[24], ny = new float[24];
    private final Runnable frame = this::advance;
    private boolean scheduled, firstShotFrame;
    private long shotAt, dueAt, burstAt;
    private float sx, sy, ex, ey, comboX, comboY;
    private boolean positive, aimed, heavy, lethal, chain, selfHit, charge;
    private int flight, primary, secondary, shards;
    private View destination;
    private Contact pending;

    BattleEffects(Context c) {
        super(c);
        dp = getResources().getDisplayMetrics().density;
        ink.setStrokeCap(Paint.Cap.ROUND);
        ink.setStrokeJoin(Paint.Join.ROUND);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /** Local answer feedback starts in ACTION_UP. This alone cannot deal damage. */
    void release(float x, float y, boolean right, View target, int streak) {
        clear(true);
        if (!Ui.motion(getContext()) || !isShown()) return;
        shotAt = SystemClock.uptimeMillis();
        firstShotFrame = true;
        sx = x;
        sy = y;
        positive = right;
        primary = !right ? CORAL : streak >= 8 ? FIRE : streak >= 3 ? VIOLET : BLUE;
        secondary = !right ? 0xFFFF91A4 : streak >= 5 ? AMBER : ICE;
        destination = right ? target : null;
        aimed = locate(destination);
        flight = aimed ? AttackPath.duration((float) Math.hypot(ex - sx, ey - sy) / dp) : 0;
        dueAt = shotAt + flight;
        redraw();
    }

    /** Synchronize the health display and sound with arrival, even on slow storage. */
    void confirm(View target, boolean strong, boolean defeated, int streak, View meter, Contact presentation) {
        if (!Ui.motion(getContext()) || !isShown()) {
            clear(false);
            presentation.show(false);
            return;
        }
        heavy = strong;
        lethal = defeated;
        selfHit = false;
        chain = AttackPath.milestone(streak);
        charge = chain && meter != null && meter.getGlobalVisibleRect(bounds);
        if (charge) {
            getLocationOnScreen(origin);
            comboX = bounds.exactCenterX() - origin[0];
            comboY = bounds.exactCenterY() - origin[1];
        }
        if (shotAt == 0 || !positive) {
            // Sacrifice has no answer projectile.
            primary = VIOLET;
            secondary = ICE;
            aimed = false;
        }
        destination = target;
        pending = presentation;
        if (!aimed || SystemClock.uptimeMillis() >= dueAt) land();
        redraw();
    }

    /** Player damage is a local red fracture, never a successful shot toward the enemy. */
    void hurt(View heart) {
        if (!Ui.motion(getContext()) || !locate(heart)) return;
        aimed = chain = charge = heavy = lethal = false;
        selfHit = true;
        primary = CORAL;
        secondary = 0xFFFF9961;
        burstAt = SystemClock.uptimeMillis();
        scatter();
        redraw();
    }

    /** Called on skip, pause, detach and restart. No old shot can cross the next board. */
    void clear(boolean settle) {
        removeCallbacks(frame);
        scheduled = false;
        Contact remaining = pending;
        pending = null;
        destination = null;
        shotAt = burstAt = dueAt = 0L;
        firstShotFrame = false;
        aimed = chain = charge = heavy = lethal = selfHit = positive = false;
        if (settle && remaining != null) remaining.show(false);
        invalidate();
    }

    private boolean locate(View target) {
        if (target == null || !target.isShown() || !target.getGlobalVisibleRect(bounds)) return false;
        getLocationOnScreen(origin);
        ex = bounds.exactCenterX() - origin[0];
        ey = bounds.exactCenterY() - origin[1];
        path.aim(sx, sy, ex, ey, getWidth(), getHeight(), dp);
        return true;
    }

    private void land() {
        Contact contact = pending;
        pending = null;
        if (!locate(destination)) {
            aimed = false;
            contact.show(false);
            return;
        }
        destination = null;
        burstAt = SystemClock.uptimeMillis();
        if (lethal) { primary = FIRE; secondary = AMBER; }
        else if (heavy) { primary = VIOLET; secondary = AMBER; }
        scatter();
        contact.show(true);
    }

    private void scatter() {
        shards = selfHit ? 10 : lethal || chain ? vx.length : heavy ? 22 : 14;
        float radius = dp * (selfHit ? 36 : lethal || chain ? 103 : heavy ? 83 : 62);
        // A golden-angle spread distributes both short and long facets around the impact.
        for (int i = 0; i < shards; i++) {
            double a = 2.39996323 * i + (burstAt % 109) * .05;
            float distance = radius * (.47f + .53f * ((i * 23) % 31) / 30f);
            vx[i] = (float) Math.cos(a) * distance;
            vy[i] = (float) Math.sin(a) * distance * .80f;
            rotation[i] = (float) Math.toDegrees(a);
        }
    }

    private void redraw() {
        invalidate();
        if (!scheduled) {
            scheduled = true;
            postOnAnimation(frame);
        }
    }

    private void advance() {
        scheduled = false;
        long now = SystemClock.uptimeMillis();
        if (pending != null && now >= dueAt) land();
        if (shotAt != 0 && now - shotAt >= Math.max(TOUCH, flight + WAKE)) shotAt = 0;
        if (burstAt != 0 && now - burstAt >= (chain || lethal ? SURGE : BURST)) burstAt = 0;
        if (pending != null || shotAt != 0 || burstAt != 0) redraw();
        else invalidate();
    }

    @Override protected void onSizeChanged(int w, int h, int oldWidth, int oldHeight) {
        // If the board rotates mid-flight, settle the confirmed hit instead of drawing across
        // the new question or targeting the old portrait coordinates.
        if (oldWidth > 0 && oldHeight > 0 && (shotAt != 0 || burstAt != 0 || pending != null)) {
            clear(true);
        }
    }

    @Override protected void onDetachedFromWindow() {
        clear(false);
        super.onDetachedFromWindow();
    }

    @Override protected void onDraw(Canvas c) {
        long now = SystemClock.uptimeMillis();
        boolean justReleased = firstShotFrame && now - shotAt < 50;
        if (shotAt != 0) {
            float age = now - shotAt;
            if (age < TOUCH) contact(c, age / TOUCH);
            if (aimed && age < flight + WAKE) trail(c, age);
            firstShotFrame = false;
        }
        if (burstAt != 0 && !(justReleased && selfHit)) {
            float age = now - burstAt;
            float t = age / (chain || lethal ? SURGE : BURST);
            if (t < 1) impact(c, t);
            if (charge && age < SURGE) surge(c, age / SURGE);
        }
    }

    private void fill(int color, float opacity) {
        ink.setStyle(Paint.Style.FILL);
        ink.setColor(color);
        ink.setAlpha(Math.round(255 * Math.min(1f, Math.max(0f, opacity))));
    }

    private void stroke(int color, float opacity, float width) {
        fill(color, opacity);
        ink.setStyle(Paint.Style.STROKE);
        ink.setStrokeWidth(width * dp);
    }

    private void glow(Canvas c, float radius, float opacity) {
        c.save();
        c.scale(radius, radius);
        fill(Ui.WHITE, opacity);
        ink.setShader(shine);
        c.drawCircle(0, 0, 1f, ink);
        ink.setShader(null);
        c.restore();
    }

    private void contact(Canvas c, float t) {
        float power = 1 - t;
        c.save();
        c.translate(sx, sy);
        float r = dp * (9 + (1 - power * power) * 25);
        if (!firstShotFrame && t > .095f) glow(c, r, power);
        stroke(primary, power, 1 + 2 * power);
        c.drawCircle(0, 0, r, ink);
        stroke(secondary, power, 1.5f);
        c.drawCircle(0, 0, r * .71f, ink);
        for (int i = 0; i < 6; i++) {
            c.rotate(60);
            stroke(i % 2 == 0 ? primary : Ui.WHITE, power, 2.5f);
            c.drawLine(r * .77f, 0, r + dp * 11 * power, 0, ink);
        }
        c.restore();
    }

    private void trail(Canvas c, float age) {
        float progress = Math.min(1, age / flight);
        float head = progress * (.68f + .32f * progress);
        float fade = 1 - Math.max(0, age - flight) / WAKE;
        float tail = Math.max(0, head - .66f * fade);
        // Reserve the first frame for touch and lock. On a slow frame catch up directly
        // to the current position so the projectile still has time to reach its target.
        if (progress < 1f) {
            c.save();
            c.translate(ex, ey);
            c.rotate(progress * 66);
            float r = dp * (37 - progress * 13);
            stroke(primary, .82f, 2.4f);
            c.drawArc(-r, -r, r, r, 16, 98, false, ink);
            c.drawArc(-r, -r, r, r, 196, 98, false, ink);
            c.restore();
        }
        if (age < 15f || (firstShotFrame && age < 50f) || head - tail < .001f) return;
        // Sample the trajectory once per frame. Reuse its normals for the wake and both filaments.
        int n = px.length - 1;
        float dx = 1, dy = 0;
        for (int i = 0; i <= n; i++) {
            float k = tail + (head - tail) * i / n;
            px[i] = path.x(k);
            py[i] = path.y(k);
            if (i > 0) {
                dx = px[i] - px[i - 1];
                dy = py[i] - py[i - 1];
                float scale = dp / Math.max(.01f, (float) Math.sqrt(dx * dx + dy * dy));
                nx[i] = -dy * scale;
                ny[i] = dx * scale;
            }
        }
        nx[0] = nx[1];
        ny[0] = ny[1];
        ribbon(c, 10, 0, primary, .13f * fade);
        ribbon(c, 5, 0, primary, .88f * fade);
        ribbon(c, 3.4f, 0, secondary, fade);
        ribbon(c, 1.6f, 0, Ui.WHITE, fade);
        ribbon(c, .85f, 8, secondary, .87f * fade);
        ribbon(c, .60f, -6, primary, .54f * fade);
        for (int i = 2; i < n - 2; i += 4) {
            float offset = i % 8 == 2 ? 8 : -9;
            fill(i % 8 == 2 ? secondary : primary, fade * i / n);
            c.drawCircle(px[i] + nx[i] * offset, py[i] + ny[i] * offset, dp * 1.9f, ink);
        }
        if (progress >= 1) return;
        c.save();
        c.translate(px[n], py[n]);
        c.rotate((float) Math.toDegrees(Math.atan2(dy, dx)));
        glow(c, dp * 27, 1);
        blade(c, dp * 19, dp * 7, primary, 1);
        c.rotate(90);
        blade(c, dp * 9, dp * 2.4f, secondary, 1);
        c.restore();
    }

    private void ribbon(Canvas c, float width, float offset, int color, float opacity) {
        shape.rewind();
        shape.moveTo(px[0], py[0]);
        for (int side = 1; side >= -1; side -= 2) {
            for (int j = 0; j < px.length; j++) {
                int i = side == 1 ? j : px.length - 1 - j;
                float t = i / (float) (px.length - 1);
                float dist = width * side * t + offset * (4 * t * (1 - t));
                shape.lineTo(px[i] + nx[i] * dist, py[i] + ny[i] * dist);
            }
        }
        shape.close();
        fill(color, opacity);
        c.drawPath(shape, ink);
    }

    private void impact(Canvas c, float t) {
        c.save();
        c.translate(ex, ey);
        float remain = 1 - t;
        float energy = remain * remain;
        float radius = dp * (selfHit ? 32 : lethal || chain ? 75 : heavy ? 62 : 50);
        float wave = radius * (1 - .76f * energy);
        glow(c, wave * 1.38f, Math.max(0, 1 - 2.8f * t));
        stroke(primary, .84f * energy, (heavy || chain ? 5 : 3) * remain);
        c.drawCircle(0, 0, wave, ink);
        stroke(Ui.WHITE, energy, 1.5f);
        c.drawCircle(0, 0, wave - 3 * dp, ink);
        if (heavy || chain) {
            c.save();
            c.rotate(115 * t);
            stroke(secondary, remain, 3.8f * remain);
            float ring = wave * .72f;
            for (int i = 0; i < 3; i++) {
                c.rotate(120);
                c.drawArc(-ring, -ring, ring, ring, 0, 93, false, ink);
            }
            c.restore();
        }
        // Facets eject radially, tumble and drop as the short shockwave dissipates.
        for (int i = 0; i < shards; i++) {
            float travel = 1 - energy * .88f;
            float x = vx[i] * travel;
            float y = vy[i] * travel + dp * (selfHit ? 9 : 28) * t * t;
            int tint = i % 4 == 0 ? Ui.WHITE : i % 2 == 0 ? primary : secondary;
            if (i % 3 == 1) {
                stroke(tint, remain, 1 + 2 * remain);
                c.drawLine(x - vx[i] * .38f * energy, y - vy[i] * .38f * energy, x, y, ink);
            } else {
                c.save();
                c.translate(x, y);
                c.rotate(rotation[i] + t * (i % 2 == 0 ? 166 : -122));
                float length = dp * (i % 3 == 0 ? 10 : 6) * (1 - t * .8f);
                shape.rewind();
                shape.moveTo(length, 0);
                shape.lineTo(-length * .6f, length * .33f);
                shape.lineTo(-length * .3f, -length * .36f);
                shape.close();
                fill(tint, 1 - t * t);
                c.drawPath(shape, ink);
                c.restore();
            }
        }
        if (t < .54f) {
            float power = 1 - t / .54f;
            float reach = radius * (.83f + .17f * (1 - power));
            c.rotate(-36 + 10 * t);
            blade(c, reach, dp * (heavy ? 9 : 6) * power, primary, power);
            if (heavy || chain || selfHit) {
                c.rotate(84);
                blade(c, reach * .86f, dp * 6.5f * power, secondary, power);
            }
        }
        c.restore();
    }

    private void blade(Canvas c, float radius, float half, int color, float opacity) {
        shape.rewind();
        shape.moveTo(-radius, 0);
        shape.lineTo(-half, -half);
        shape.lineTo(radius, 0);
        shape.lineTo(half, half);
        shape.close();
        fill(color, opacity);
        c.drawPath(shape, ink);
        stroke(Ui.WHITE, opacity, half * .65f / dp);
        c.drawLine(-radius * .76f, 0, radius * .84f, 0, ink);
    }

    private void surge(Canvas c, float t) {
        c.save();
        c.translate(comboX, comboY);
        float intensity = 1 - t;
        float r = dp * (10 + 46 * (1 - intensity * intensity));
        for (int i = 0; i < 10; i++) {
            c.rotate(36);
            float offset = i % 2 == 0 ? .78f : 1f;
            stroke(i % 2 == 0 ? primary : AMBER, intensity, 2.9f * intensity);
            float end = offset * r;
            c.drawLine(end - dp * 14 * intensity, 0, end, 0, ink);
            fill(secondary, intensity);
            c.drawCircle(end + dp * 4, 0, dp * 2.3f * intensity, ink);
        }
        c.restore();
    }
}
