package com.xjtlu.campusspace.core;

import com.xjtlu.campusspace.data.entity.BookableSlot;
import com.xjtlu.campusspace.data.entity.Lecture;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** A booking day displayed at minute precision, with reservations starting on the half hour. */
public final class BookingSchedule {
    public static final int OPEN_MINUTE = 9 * 60;
    public static final int CLOSE_MINUTE = 22 * 60;
    public static final int SLOT_MINUTES = 30;
    private static final byte FREE = 1;
    private static final byte BOOKED = 2;

    public static final class Range {
        public final int startMin, endMin;
        public final boolean booked;

        private Range(int startMin, int endMin, boolean booked) {
            this.startMin = startMin;
            this.endMin = endMin;
            this.booked = booked;
        }

        public int duration() { return endMin - startMin; }
    }

    public final List<Range> ranges;

    private BookingSchedule(List<Range> ranges) {
        this.ranges = Collections.unmodifiableList(ranges);
    }

    public static BookingSchedule of(List<BookableSlot> slots) {
        byte[] minutes = new byte[CLOSE_MINUTE - OPEN_MINUTE];
        // Booked data wins if snapshots contain conflicting intervals.
        fill(minutes, slots, false);
        fill(minutes, slots, true);
        List<Range> ranges = new ArrayList<>();
        int start = 0;
        for (int end = 1; end <= minutes.length; end++) {
            if (end < minutes.length && minutes[end] == minutes[start]) continue;
            if (minutes[start] != 0) {
                ranges.add(new Range(OPEN_MINUTE + start, OPEN_MINUTE + end, minutes[start] == BOOKED));
            }
            start = end;
        }
        return new BookingSchedule(ranges);
    }

    private static void fill(byte[] minutes, List<BookableSlot> slots, boolean booked) {
        for (BookableSlot slot : slots) {
            if (BookableSlot.BOOKED.equals(slot.status) != booked) continue;
            int start = Math.max(slot.startMin, OPEN_MINUTE) - OPEN_MINUTE;
            int end = Math.min(slot.endMin, CLOSE_MINUTE) - OPEN_MINUTE;
            if (end > start) Arrays.fill(minutes, start, end, booked ? BOOKED : FREE);
        }
    }

    public static BookingSchedule fromTimetable(List<Lecture> lectures) {
        List<Range> ranges = new ArrayList<>();
        int cursor = OPEN_MINUTE;
        for (FreeWindows.Window free : FreeWindows.of(lectures, OPEN_MINUTE, CLOSE_MINUTE)) {
            if (cursor < free.startMin) ranges.add(new Range(cursor, free.startMin, true));
            ranges.add(new Range(free.startMin, free.endMin, false));
            cursor = free.endMin;
        }
        if (cursor < CLOSE_MINUTE) ranges.add(new Range(cursor, CLOSE_MINUTE, true));
        return new BookingSchedule(ranges);
    }

    public Range longestFreeAfter(int minute) {
        Range longest = null;
        for (Range range : ranges) {
            if (range.booked) continue;
            Range available = bookablePart(range, minute);
            if (available != null && (longest == null || available.duration() > longest.duration())) {
                longest = available;
            }
        }
        return longest;
    }

    public Range freeAt(int minute) {
        for (Range range : ranges) {
            if (!range.booked && range.startMin <= minute && minute < range.endMin) {
                return bookablePart(range, minute);
            }
        }
        return null;
    }

    private static Range bookablePart(Range range, int from) {
        int earliest = Math.max(range.startMin, from);
        if (earliest >= range.endMin) return null;
        int start = (earliest + SLOT_MINUTES - 1) / SLOT_MINUTES * SLOT_MINUTES;
        int end = range.endMin / SLOT_MINUTES * SLOT_MINUTES;
        return end - start >= SLOT_MINUTES ? new Range(start, end, false) : null;
    }
}
