package com.xjtlu.campusspace.core;

import com.xjtlu.campusspace.data.store.Rows;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.TimeZone;

/** Projects personal course series into the requested campus-local dates. */
public final class PlanRecurrence {
    public static final List<String> COURSE_TYPES = Collections.unmodifiableList(
            Arrays.asList("LECTURE", "LAB", "TUTORIAL", "SEMINAR", "OTHER"));
    private static final TimeZone CAMPUS_ZONE = TimeZone.getTimeZone("Asia/Shanghai");

    private PlanRecurrence() { }

    public static List<Rows.PlannedActivity> occurrences(Rows.PlannedActivity plan, long from, long until) {
        List<Rows.PlannedActivity> result = new ArrayList<>();
        if (plan.repeatWeeks == 0) {
            if (PlanningIntervals.overlaps(plan.startsAt, plan.endsAt, from, until)) result.add(plan.copy());
            return result;
        }
        int intervalDays = plan.repeatWeeks * 7;
        int daysFromFirst = Math.max(0, ClassroomSearch.dayOffset(from, plan.startsAt));
        Calendar next = Calendar.getInstance(CAMPUS_ZONE);
        next.setTimeInMillis(plan.startsAt);
        next.add(Calendar.DAY_OF_MONTH, (daysFromFirst / intervalDays) * intervalDays);
        long limit = plan.repeatUntil == 0 ? until : Math.min(until, plan.repeatUntil);
        while (next.getTimeInMillis() < limit) {
            long start = next.getTimeInMillis(), end = start + (plan.endsAt - plan.startsAt);
            if (PlanningIntervals.overlaps(start, end, from, until)) {
                Rows.PlannedActivity occurrence = plan.copy();
                occurrence.seriesStartsAt = plan.startsAt;
                occurrence.startsAt = start;
                occurrence.endsAt = end;
                result.add(occurrence);
            }
            next.add(Calendar.DAY_OF_MONTH, intervalDays);
        }
        return result;
    }

    public static boolean overlaps(Rows.PlannedActivity first, Rows.PlannedActivity second) {
        long from = Math.max(first.startsAt, second.startsAt);
        // Weekly and fortnightly schedules repeat every 14 days at most.
        long until = ClassroomSearch.dayStart(from, 15);
        for (Rows.PlannedActivity occurrence : occurrences(first, from, until)) {
            if (!occurrences(second, occurrence.startsAt, occurrence.endsAt).isEmpty()) return true;
        }
        return false;
    }
}
