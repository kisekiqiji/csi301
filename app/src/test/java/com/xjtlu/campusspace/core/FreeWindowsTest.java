package com.xjtlu.campusspace.core;

import com.xjtlu.campusspace.data.entity.Lecture;
import org.junit.Test;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import static org.junit.Assert.*;

public class FreeWindowsTest {
    private Lecture lecture(int from, int until) {
        Lecture lecture = new Lecture(); lecture.startMin = from; lecture.endMin = until; return lecture;
    }

    @Test public void unknownTimetableCannotProduceAFreeDay() {
        assertTrue(FreeWindows.of(Collections.emptyList(), 480, 1440, false).isEmpty());
        assertTrue(FreeWindows.of(null, 480, 1440, true).isEmpty());
        List<FreeWindows.Window> known = FreeWindows.of(Collections.emptyList(), 480, 1440, true);
        assertEquals(1, known.size()); assertEquals(480, known.get(0).startMin); assertEquals(1440, known.get(0).endMin);
    }

    @Test public void overlappingUnsortedAndAdjacentClassesDoNotInventGaps() {
        List<FreeWindows.Window> windows = FreeWindows.of(Arrays.asList(
                lecture(660, 720), lecture(570, 660), lecture(540, 600), lecture(780, 840)), 480, 900, true);
        assertEquals(3, windows.size());
        assertEquals(480, windows.get(0).startMin); assertEquals(540, windows.get(0).endMin);
        assertEquals(720, windows.get(1).startMin); assertEquals(780, windows.get(1).endMin);
        assertEquals(840, windows.get(2).startMin); assertEquals(900, windows.get(2).endMin);
    }

    @Test public void queryStartClipsRunningWindowAndOmitsPastWindows() {
        List<FreeWindows.Window> windows = FreeWindows.of(Arrays.asList(
                lecture(540, 600), lecture(960, 990)), 930, 1440, true);
        assertEquals(2, windows.size());
        assertEquals(930, windows.get(0).startMin); assertEquals(960, windows.get(0).endMin);
        assertEquals(990, windows.get(1).startMin); assertEquals(1440, windows.get(1).endMin);
    }

    @Test public void classContainingQueryAndDayBoundaryAreHandledAsHalfOpenIntervals() {
        List<Lecture> classes = Arrays.asList(lecture(420, 540), lecture(930, 990), lecture(1410, 1500));
        List<FreeWindows.Window> during = FreeWindows.of(classes, 960, 1440, true);
        assertEquals(1, during.size()); assertEquals(990, during.get(0).startMin); assertEquals(1410, during.get(0).endMin);
        List<FreeWindows.Window> atEnd = FreeWindows.of(classes, 990, 1440, true);
        assertEquals(1, atEnd.size()); assertEquals(990, atEnd.get(0).startMin);
        assertTrue(FreeWindows.of(classes, 1440, 1440, true).isEmpty());
    }
}
