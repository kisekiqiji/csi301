package com.xjtlu.campusspace.core;

import com.xjtlu.campusspace.data.entity.Lecture;
import com.xjtlu.campusspace.data.store.Rows;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Half-open dated intervals: intentions that touch an endpoint do not overlap. */
public final class PlanningIntervals {
    private PlanningIntervals() { }

    public static boolean overlaps(long start, long end, long otherStart, long otherEnd) {
        return start < end && otherStart < otherEnd && start < otherEnd && otherStart < end;
    }

    /** Counts people with any overlapping intention, not simultaneous occupancy or bookings. */
    public static int countStudyPeople(List<Rows.PlannedActivity> plans, String spaceId, long from, long until) {
        if (plans == null || spaceId == null || spaceId.isEmpty() || from >= until) return 0;
        Set<String> owners = new HashSet<>();
        for (Rows.PlannedActivity plan : plans) {
            if (plan != null && "STUDY".equals(plan.kind) && spaceId.equals(plan.spaceId)
                    && plan.ownerId != null && !plan.ownerId.isEmpty()
                    && overlaps(plan.startsAt, plan.endsAt, from, until)) owners.add(plan.ownerId);
        }
        return owners.size();
    }

    public static boolean isStudyWindowFree(List<Lecture> lectures, int startMinute, int endMinute, boolean covered) {
        if (!covered || lectures == null || startMinute < 0 || endMinute > 1440 || startMinute >= endMinute) return false;
        for (Lecture lecture : lectures)
            if (overlaps(startMinute, endMinute, lecture.startMin, lecture.endMin)) return false;
        return true;
    }
}
