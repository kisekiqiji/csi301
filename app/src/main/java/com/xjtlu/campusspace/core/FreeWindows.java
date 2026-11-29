package com.xjtlu.campusspace.core;

import com.xjtlu.campusspace.data.entity.Lecture;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** Gaps in one fully covered calendar day's timetable, expressed as half-open minute ranges. */
public final class FreeWindows {
    public static final class Window {
        public final int startMin, endMin;
        public Window(int startMin, int endMin) { this.startMin = startMin; this.endMin = endMin; }
    }

    private FreeWindows() { }

    /** Unknown coverage is not a free day. Callers should explain the unknown state separately. */
    public static List<Window> of(List<Lecture> lectures, int fromMinute, int untilMinute, boolean covered) {
        if (!covered || lectures == null) return Collections.emptyList();
        int from = Math.max(0, fromMinute), until = Math.min(1440, untilMinute);
        if (from >= until) return Collections.emptyList();
        List<Lecture> ordered = new ArrayList<>();
        for (Lecture lecture : lectures) {
            if (lecture == null || lecture.endMin <= lecture.startMin) continue;
            if (lecture.endMin > from && lecture.startMin < until) ordered.add(lecture);
        }
        ordered.sort(Comparator.comparingInt(lecture -> lecture.startMin));
        List<Window> result = new ArrayList<>();
        int cursor = from;
        for (Lecture lecture : ordered) {
            int start = Math.max(from, lecture.startMin), end = Math.min(until, lecture.endMin);
            if (start > cursor) result.add(new Window(cursor, start));
            cursor = Math.max(cursor, end);
            if (cursor >= until) break;
        }
        if (cursor < until) result.add(new Window(cursor, until));
        return Collections.unmodifiableList(result);
    }
}
