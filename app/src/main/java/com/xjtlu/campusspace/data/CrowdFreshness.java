package com.xjtlu.campusspace.data;

/** Real-time feedback validity is independent of the timetable/demo clock. */
public final class CrowdFreshness {
    public static final long TTL_MILLIS = 30L * 60 * 1000;
    private CrowdFreshness() { }

    /** Valid for [createdAt, createdAt + 30min); future, zero and negative dates are unknown. */
    public static boolean isFresh(long createdAt, long now) {
        return createdAt > 0 && now >= createdAt && now - createdAt < TTL_MILLIS;
    }

    public static boolean isValidLevel(String level) {
        return "LOW".equals(level) || "MEDIUM".equals(level) || "HIGH".equals(level);
    }
}
