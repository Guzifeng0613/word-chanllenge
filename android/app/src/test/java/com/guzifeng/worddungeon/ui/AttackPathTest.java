package com.guzifeng.worddungeon.ui;

import org.junit.Test;
import static org.junit.Assert.*;

public class AttackPathTest {
    @Test public void allLanesLeadFromAnswerToVisibleTarget() {
        AttackPath shot = new AttackPath();
        float[][] cases = {
                {384, 832, 289, 472, 51, 82},
                {384, 832, 90, 548, 51, 82},
                {320, 500, 16, 392, 45, 74},
                {820, 385, 730, 235, 65, 76},
                {820, 385, 585, 155, 340, 180},
                {384, 832, 190, 355, 105, 732},
                {384, 832, 180, 370, 180, 370}
        };
        for (float[] c : cases) {
            shot.aim(c[2], c[3], c[4], c[5], c[0], c[1], 1f);
            assertEquals(c[2], shot.x(0), .001);
            assertEquals(c[3], shot.y(0), .001);
            assertEquals(c[4], shot.x(1), .001);
            assertEquals(c[5], shot.y(1), .001);
            for (int i = 0; i <= 60; i++) {
                float t = i / 60f;
                assertTrue(shot.x(t) >= 0 && shot.x(t) <= c[0]);
                assertTrue(shot.y(t) >= 0 && shot.y(t) <= c[1]);
            }
        }
    }

    @Test public void portraitCurvesSkirtTheReadingArea() {
        AttackPath path = new AttackPath();
        path.aim(80, 480, 52, 84, 384, 832, 1);
        assertTrue(path.x(.45f) < 80);
        path.aim(290, 480, 52, 84, 384, 832, 1);
        assertTrue(path.x(.45f) > 275);
    }

    @Test public void travelHasAFixedCeilingAndStreaksKeepTheirMeaning() {
        assertEquals(90, AttackPath.duration(0));
        assertEquals(114, AttackPath.duration(9999));
        assertTrue(AttackPath.duration(80) < AttackPath.duration(360));
        for (int n = 0; n <= 21; n++) {
            assertEquals(n == 3 || n == 5 || n == 8 || n == 10 || n == 12 || n == 15 || n == 20,
                    AttackPath.milestone(n));
        }
    }
}
