package com.guzifeng.worddungeon.core;

import org.junit.Test;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class LearningSummaryTest {
    @Test public void englishWordFormsAreIndependentOfTheDeviceLocale() {
        Locale saved = Locale.getDefault();
        try {
            Locale.setDefault(new Locale("tr", "TR"));
            assertFalse(GameConfig.isIrregular("VISIT", "past", "visited"));
            assertTrue(GameConfig.isIrregular("GIVE", "past", "gave"));
        } finally {
            Locale.setDefault(saved);
        }
    }

    private static WordRec record(String state, int errors, boolean graduated, long due) {
        WordRec item = new WordRec();
        item.state = state;
        item.wrongCount = errors;
        item.graduated = graduated;
        item.due = due;
        return item;
    }

    @Test public void wrongBookBadgeIncludesUnfinishedLearningAndCountsEachWordOnce() {
        Map<String, WordRec> items = new LinkedHashMap<>();
        assertEquals(0, SrsEngine.wrongBookSize(items));
        items.put("new", record("NEW", 0, false, 0));
        items.put("learning", record("LEARNING", 0, false, 1));
        items.put("several", record("LEARNING", 5, false, 2));
        items.put("past", record("MASTERED", 1, true, 3));
        items.put("clear", record("MASTERED", 0, true, 4));
        assertEquals(3, SrsEngine.wrongBookSize(items));
    }

    @Test public void reviewQueuesRespectDueBoundaryAndSkipUnscheduledWords() {
        Map<String, WordRec> items = new LinkedHashMap<>();
        items.put("none", record("LEARNING", 1, false, 0));
        items.put("now", record("LEARNING", 1, false, 100));
        items.put("past", record("MASTERED", 0, true, 99));
        items.put("future", record("MASTERED", 0, true, 101));
        assertEquals(Collections.singletonList("now"), SrsEngine.dueLearning(items, 100));
        assertEquals(Collections.singletonList("past"), SrsEngine.dueGraduated(items, 100));
    }

    @Test public void quickWeightsReadSparseCountersWithoutFillingEmptyLevels() {
        WordRec clean = new WordRec();
        assertEquals(0d, QuickEngine.errorBoost(clean), 0d);
        assertFalse(QuickEngine.hasAnyError(clean));
        assertTrue(clean.wrongBy.isEmpty());
        WordRec sparse = new WordRec();
        sparse.wrongBy.put("hard", Collections.singletonMap("spell", 2));
        WordRec expanded = new WordRec();
        QuickEngine.markQuickWrong(expanded, "hard", "spell");
        QuickEngine.markQuickWrong(expanded, "hard", "spell");
        assertEquals(QuickEngine.errorBoost(expanded), QuickEngine.errorBoost(sparse), 1e-8);
        assertTrue(QuickEngine.hasAnyError(sparse));
        assertEquals(1, sparse.wrongBy.size());
    }

    @Test public void profileBadgesAdvanceAtDisplayedThresholds() {
        assertEquals(0, GameConfig.titleStage(2));
        assertEquals(1, GameConfig.titleStage(3));
        assertEquals(2, GameConfig.titleStage(6));
        assertEquals(3, GameConfig.titleStage(10));
        assertEquals(0, GameConfig.sparkStage(2));
        assertEquals(1, GameConfig.sparkStage(3));
        assertEquals(2, GameConfig.sparkStage(7));
        assertEquals(3, GameConfig.sparkStage(30));
        assertEquals(3, GameConfig.sparkStage(365));
    }
}
