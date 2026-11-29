package com.xjtlu.campusspace.core;

import com.xjtlu.campusspace.data.entity.Lecture;
import com.xjtlu.campusspace.data.entity.Space;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/** Local ordering of equally suitable spaces, not an estimate of live occupancy. */
public final class StudyRecommendation {
    /** Calculate only within the covered calendar day; this does not establish opening hours or access. */
    public static final int CALCULATION_LIMIT_MINUTE = 24 * 60;
    public static final long CROWD_TTL_MILLIS = 30L * 60 * 1000;
    public enum Mode { SPREAD, LONGEST, ROOM_NUMBER }
    public enum CrowdLevel { LOW, MEDIUM, HIGH, UNKNOWN }

    public static final class Candidate {
        public final Space space;
        public final StatusCalculator.State state;
        /** -1 means that a continuous free interval cannot be established. */
        public final int freeMinutes;
        public final CrowdLevel crowdLevel;
        public final long crowdReportedAt;

        public Candidate(Space space, StatusCalculator.State state, int freeMinutes,
                         CrowdLevel crowdLevel, long crowdReportedAt) {
            this.space = space; this.state = state; this.freeMinutes = freeMinutes;
            this.crowdLevel = crowdLevel == null ? CrowdLevel.UNKNOWN : crowdLevel;
            this.crowdReportedAt = crowdReportedAt;
        }
        public Candidate(ClassroomSearch.Match match, int freeMinutes, CrowdLevel crowdLevel, long reportedAt) {
            this(match.space, match.state, freeMinutes, crowdLevel, reportedAt);
        }
    }

    private StudyRecommendation() { }

    public static int consecutiveFreeMinutes(List<Lecture> lectures, int minute, boolean covered) {
        if (!covered || lectures == null || minute < 0 || minute >= 1440) return -1;
        if (minute >= CALCULATION_LIMIT_MINUTE) return 0;
        int end = CALCULATION_LIMIT_MINUTE;
        for (Lecture lecture : lectures) {
            if (lecture.startMin <= minute && minute < lecture.endMin) return 0;
            if (lecture.startMin > minute) end = Math.min(end, lecture.startMin);
        }
        return Math.max(0, end - minute);
    }

    public static boolean available(Candidate candidate) {
        return (candidate.state == StatusCalculator.State.FREE || candidate.state == StatusCalculator.State.SOON)
                && candidate.freeMinutes > 0;
    }

    /** The whole requested interval must be free; a class beginning exactly at its end is allowed. */
    public static boolean meetsMinimumDuration(Candidate candidate, int minimumMinutes) {
        return minimumMinutes <= 0 || (candidate != null && available(candidate)
                && candidate.freeMinutes >= minimumMinutes);
    }

    public static CrowdLevel crowdLevel(String value) {
        if (value == null) return CrowdLevel.UNKNOWN;
        try { return CrowdLevel.valueOf(value.toUpperCase(Locale.ROOT)); }
        catch (IllegalArgumentException ignored) { return CrowdLevel.UNKNOWN; }
    }

    public static boolean freshCrowd(CrowdLevel level, long reportedAt, long now) {
        return level != null && level != CrowdLevel.UNKNOWN && reportedAt > 0
                && reportedAt <= now && now - reportedAt < CROWD_TTL_MILLIS;
    }

    /** Installs and signed-in accounts get different tie orders; a session nonce is saved on rotation. */
    public static long seed(String installationId, String userId, long sessionNonce) {
        return mix(hash(value(installationId) + "\u0000" + value(userId))) + sessionNonce;
    }

    public static List<Candidate> order(List<Candidate> candidates, Mode mode, boolean preferLowCrowd,
                                        long now, long seed) {
        List<Candidate> result = new ArrayList<>(candidates);
        if (mode == Mode.ROOM_NUMBER) {
            result.sort(StudyRecommendation::compareRooms);
            return result;
        }
        if (mode == Mode.LONGEST) {
            result.sort((a, b) -> {
                int eligible = Boolean.compare(available(b), available(a));
                if (eligible != 0) return eligible;
                int duration = Integer.compare(b.freeMinutes, a.freeMinutes);
                if (duration != 0) return duration;
                int crowd = Integer.compare(crowdRank(a, preferLowCrowd, now), crowdRank(b, preferLowCrowd, now));
                return crowd != 0 ? crowd : compareTie(a, b, seed);
            });
            return result;
        }
        // At least 30 minutes is one suitability class; short gaps remain available but rank later.
        Map<Integer, List<Candidate>> buckets = new TreeMap<>();
        for (Candidate candidate : candidates) {
            int suitability = !available(candidate) ? 2 : candidate.freeMinutes >= 30 ? 0 : 1;
            int quality = suitability * 3 + (suitability == 2 ? 0 : crowdRank(candidate, preferLowCrowd, now));
            buckets.computeIfAbsent(quality, ignored -> new ArrayList<>()).add(candidate);
        }
        result.clear();
        for (List<Candidate> bucket : buckets.values()) result.addAll(spread(bucket, seed));
        return result;
    }

    private static int crowdRank(Candidate candidate, boolean prefer, long now) {
        if (!prefer || !freshCrowd(candidate.crowdLevel, candidate.crowdReportedAt, now)) return 1;
        return candidate.crowdLevel == CrowdLevel.LOW ? 0 : candidate.crowdLevel == CrowdLevel.HIGH ? 2 : 1;
    }

    private static List<Candidate> spread(List<Candidate> candidates, long seed) {
        Map<String, Map<String, List<Candidate>>> buildings = new LinkedHashMap<>();
        for (Candidate candidate : candidates) {
            String building = value(candidate.space.building);
            String floor = value(candidate.space.floorCode);
            buildings.computeIfAbsent(building, ignored -> new LinkedHashMap<>())
                    .computeIfAbsent(floor, ignored -> new ArrayList<>()).add(candidate);
        }
        List<String> buildingKeys = new ArrayList<>(buildings.keySet());
        buildingKeys.sort((a, b) -> compareKey(a, b, seed));
        List<BuildingQueue> queues = new ArrayList<>();
        for (String building : buildingKeys) {
            Map<String, List<Candidate>> floors = buildings.get(building);
            List<String> floorKeys = new ArrayList<>(floors.keySet());
            floorKeys.sort((a, b) -> compareKey(building + "/" + a, building + "/" + b, seed));
            BuildingQueue queue = new BuildingQueue();
            for (String floor : floorKeys) {
                List<Candidate> rooms = floors.get(floor);
                rooms.sort((a, b) -> compareTie(a, b, seed));
                queue.floors.add(new ArrayDeque<>(rooms));
            }
            queues.add(queue);
        }
        List<Candidate> result = new ArrayList<>();
        while (result.size() < candidates.size()) {
            for (BuildingQueue queue : queues) {
                Candidate next = queue.next();
                if (next != null) result.add(next);
            }
        }
        return result;
    }

    private static final class BuildingQueue {
        final List<Deque<Candidate>> floors = new ArrayList<>();
        int cursor;
        Candidate next() {
            for (int checked = 0; checked < floors.size(); checked++) {
                Deque<Candidate> floor = floors.get(cursor);
                cursor = (cursor + 1) % floors.size();
                if (!floor.isEmpty()) return floor.removeFirst();
            }
            return null;
        }
    }

    private static int compareTie(Candidate a, Candidate b, long seed) {
        return compareKey(a.space.id, b.space.id, seed);
    }

    private static int compareKey(String a, String b, long seed) {
        int comparison = Long.compareUnsigned(mix(hash(value(a)) ^ seed), mix(hash(value(b)) ^ seed));
        return comparison != 0 ? comparison : value(a).compareTo(value(b));
    }

    private static int compareRooms(Candidate a, Candidate b) {
        int building = naturalCompare(value(a.space.building), value(b.space.building));
        if (building != 0) return building;
        int room = naturalCompare(value(a.space.name), value(b.space.name));
        return room != 0 ? room : naturalCompare(value(a.space.id), value(b.space.id));
    }

    private static int naturalCompare(String a, String b) {
        int x = 0, y = 0;
        while (x < a.length() && y < b.length()) {
            if (Character.isDigit(a.charAt(x)) && Character.isDigit(b.charAt(y))) {
                int xEnd = x, yEnd = y;
                while (xEnd < a.length() && Character.isDigit(a.charAt(xEnd))) xEnd++;
                while (yEnd < b.length() && Character.isDigit(b.charAt(yEnd))) yEnd++;
                String left = a.substring(x, xEnd).replaceFirst("^0+(?!$)", "");
                String right = b.substring(y, yEnd).replaceFirst("^0+(?!$)", "");
                int length = Integer.compare(left.length(), right.length());
                if (length != 0) return length;
                int digits = left.compareTo(right);
                if (digits != 0) return digits;
                x = xEnd; y = yEnd;
            } else {
                int letter = Character.compare(Character.toUpperCase(a.charAt(x)), Character.toUpperCase(b.charAt(y)));
                if (letter != 0) return letter;
                x++; y++;
            }
        }
        return Integer.compare(a.length(), b.length());
    }

    private static long hash(String text) {
        long value = 0xcbf29ce484222325L;
        for (int i = 0; i < text.length(); i++) { value ^= text.charAt(i); value *= 0x100000001b3L; }
        return value;
    }

    private static long mix(long value) {
        value = (value ^ (value >>> 30)) * 0xbf58476d1ce4e5b9L;
        value = (value ^ (value >>> 27)) * 0x94d049bb133111ebL;
        return value ^ (value >>> 31);
    }

    private static String value(String value) { return value == null ? "" : value; }
}
