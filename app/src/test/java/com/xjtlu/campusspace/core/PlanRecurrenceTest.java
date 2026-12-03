package com.xjtlu.campusspace.core;

import com.xjtlu.campusspace.data.store.Rows;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class PlanRecurrenceTest {
    private final long monday = ClassroomSearch.dayStart(1_797_264_000_000L, 0);

    @Test public void coursesInOppositeWeeksDoNotConflict() {
        Rows.PlannedActivity lab = plan(monday, 540, 660, 2);
        Rows.PlannedActivity otherLab = plan(day(7), 600, 720, 2);
        assertFalse(PlanRecurrence.overlaps(lab, otherLab));
        otherLab.repeatWeeks = 1;
        assertTrue(PlanRecurrence.overlaps(lab, otherLab));
    }

    @Test public void projectionsRespectLocalDateEndPointAndFirstClass() {
        Rows.PlannedActivity lecture = plan(monday, 1380, 1440, 1);
        lecture.repeatUntil = day(15);
        assertEquals(3, PlanRecurrence.occurrences(lecture, day(-7), day(30)).size());
        assertTrue(PlanRecurrence.occurrences(lecture, day(1), day(7)).isEmpty());
        Rows.PlannedActivity next = PlanRecurrence.occurrences(lecture, day(7), day(8)).get(0);
        assertEquals(day(8), next.endsAt);
        assertEquals(lecture.startsAt, next.seriesStartsAt);
        assertFalse(PlanRecurrence.overlaps(lecture, plan(day(21), 1380, 1440, 0)));
    }

    private long day(int offset) { return ClassroomSearch.dayStart(monday, offset); }

    private static Rows.PlannedActivity plan(long day, int start, int end, int weeks) {
        Rows.PlannedActivity plan = new Rows.PlannedActivity();
        plan.startsAt = day + start * 60_000L;
        plan.endsAt = day + end * 60_000L;
        plan.repeatWeeks = weeks;
        return plan;
    }
}
