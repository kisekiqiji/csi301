package com.xjtlu.campusspace.core;

import com.xjtlu.campusspace.data.entity.BookableSlot;
import java.util.Arrays;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

public class BookingScheduleTest {
    @Test public void consecutiveHalfHoursMergeButGapsDoNot() {
        BookingSchedule schedule = BookingSchedule.of(Arrays.asList(
                slot(570, 600, BookableSlot.FREE), slot(540, 570, BookableSlot.FREE),
                slot(600, 630, BookableSlot.BOOKED), slot(630, 660, BookableSlot.FREE),
                slot(690, 720, BookableSlot.FREE), slot(720, 750, BookableSlot.FREE)));

        assertRange(schedule.longestFreeAfter(540), 540, 600);
        assertRange(schedule.longestFreeAfter(541), 690, 750);
        assertNull(schedule.freeAt(660));
    }

    @Test public void bookedOverlapsWinAndOperatingHoursClipTheDay() {
        BookingSchedule schedule = BookingSchedule.of(Arrays.asList(
                slot(510, 1380, BookableSlot.FREE), slot(600, 630, BookableSlot.BOOKED)));

        assertEquals(3, schedule.ranges.size());
        assertRange(schedule.longestFreeAfter(0), 630, 1320);
        assertNull(schedule.freeAt(510));
        assertNull(schedule.freeAt(600));
        assertNull(schedule.freeAt(1320));
    }

    @Test public void aRemainingFragmentShorterThanHalfAnHourIsNotBookable() {
        BookingSchedule schedule = BookingSchedule.of(Arrays.asList(
                slot(1230, 1320, BookableSlot.FREE)));

        assertRange(schedule.freeAt(1285), 1290, 1320);
        assertNull(schedule.freeAt(1291));
        assertNull(schedule.longestFreeAfter(1291));
    }

    private static BookableSlot slot(int start, int end, String status) {
        BookableSlot slot = new BookableSlot();
        slot.startMin = start;
        slot.endMin = end;
        slot.status = status;
        return slot;
    }

    private static void assertRange(BookingSchedule.Range range, int start, int end) {
        assertNotNull(range);
        assertEquals(start, range.startMin);
        assertEquals(end, range.endMin);
    }
}
