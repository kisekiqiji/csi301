package com.xjtlu.campusspace.core;

import com.xjtlu.campusspace.data.entity.Lecture;
import com.xjtlu.campusspace.data.store.Rows;
import org.junit.Test;
import java.util.Arrays;
import java.util.Collections;
import static org.junit.Assert.*;

public class PlanningIntervalsTest {
    @Test public void intervalsAreHalfOpenAndRejectInvalidRangesWithoutSubtractingLongs() {
        assertTrue(PlanningIntervals.overlaps(10, 30, 20, 40));
        assertFalse(PlanningIntervals.overlaps(10, 20, 20, 30));
        assertFalse(PlanningIntervals.overlaps(20, 20, 10, 30));
        assertFalse(PlanningIntervals.overlaps(30, 20, 10, 40));
        assertTrue(PlanningIntervals.overlaps(Long.MIN_VALUE, Long.MAX_VALUE, 0, 1));
    }

    @Test public void countDistinctStudyPeopleInExactRoomAndWindowRatherThanPlansOrOccupancy() {
        Rows.PlannedActivity aliceFirst = plan("alice", "FB-101", "STUDY", 10, 20);
        Rows.PlannedActivity aliceLater = plan("alice", "FB-101", "STUDY", 30, 40);
        Rows.PlannedActivity bob = plan("bob", "FB-101", "STUDY", 15, 25);
        Rows.PlannedActivity classEntry = plan("carol", "FB-101", "CLASS", 10, 40);
        Rows.PlannedActivity anotherRoom = plan("dan", "FB-102", "STUDY", 10, 40);
        Rows.PlannedActivity pending = plan("eve", null, "STUDY", 10, 40);
        assertEquals(2, PlanningIntervals.countStudyPeople(Arrays.asList(aliceFirst, aliceLater, bob, classEntry, anotherRoom, pending), "FB-101", 10, 40));
        assertEquals(0, PlanningIntervals.countStudyPeople(Arrays.asList(aliceFirst, bob), "FB-101", 25, 30));
        assertEquals(0, PlanningIntervals.countStudyPeople(null, "FB-101", 10, 40));
        assertEquals(0, PlanningIntervals.countStudyPeople(Collections.singletonList(aliceFirst), null, 10, 40));
        assertEquals(0, PlanningIntervals.countStudyPeople(Collections.singletonList(aliceFirst), "FB-101", 20, 20));
    }

    @Test public void fullStudyWindowRequiresCoverageAndNeverBridgesAClass() {
        Lecture lesson = new Lecture(); lesson.startMin = 960; lesson.endMin = 990;
        assertFalse(PlanningIntervals.isStudyWindowFree(Collections.singletonList(lesson), 930, 1050, true));
        assertTrue(PlanningIntervals.isStudyWindowFree(Collections.singletonList(lesson), 930, 960, true));
        assertTrue(PlanningIntervals.isStudyWindowFree(Collections.singletonList(lesson), 990, 1110, true));
        assertFalse(PlanningIntervals.isStudyWindowFree(Collections.emptyList(), 930, 1050, false));
        assertFalse(PlanningIntervals.isStudyWindowFree(null, 930, 1050, true));
    }

    @Test public void studyWindowCanEndAtMidnightButDoesNotInferNextDay() {
        assertTrue(PlanningIntervals.isStudyWindowFree(Collections.emptyList(), 1380, 1440, true));
        assertFalse(PlanningIntervals.isStudyWindowFree(Collections.emptyList(), 1380, 1500, true));
        assertFalse(PlanningIntervals.isStudyWindowFree(Collections.emptyList(), 1440, 1440, true));
    }

    private Rows.PlannedActivity plan(String owner, String room, String kind, long start, long end) {
        Rows.PlannedActivity plan = new Rows.PlannedActivity(); plan.ownerId = owner; plan.spaceId = room;
        plan.kind = kind; plan.startsAt = start; plan.endsAt = end; return plan;
    }
}
