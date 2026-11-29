package com.xjtlu.campusspace.core;

import com.xjtlu.campusspace.data.entity.Lecture;
import com.xjtlu.campusspace.data.entity.Space;
import org.junit.Test;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import static org.junit.Assert.*;

public class StudyRecommendationTest {
    private StudyRecommendation.Candidate candidate(String building, String floor, String id, int minutes) {
        Space space = new Space(); space.building = building; space.floorCode = floor; space.id = id; space.name = id;
        return new StudyRecommendation.Candidate(space, StatusCalculator.State.FREE, minutes, StudyRecommendation.CrowdLevel.UNKNOWN, 0);
    }
    private List<String> ids(List<StudyRecommendation.Candidate> candidates) {
        List<String> result = new ArrayList<>(); for (StudyRecommendation.Candidate candidate : candidates) result.add(candidate.space.id); return result;
    }

    private Lecture lecture(int start, int end) {
        Lecture lecture = new Lecture(); lecture.startMin = start; lecture.endMin = end; return lecture;
    }

    private StudyRecommendation.Candidate atTime(List<Lecture> lectures, int minute, boolean covered) {
        Space space = new Space(); space.id = "FB-101";
        return new StudyRecommendation.Candidate(space, StatusCalculator.of(lectures, minute, covered),
                StudyRecommendation.consecutiveFreeMinutes(lectures, minute, covered), null, 0);
    }

    @Test public void continuousIntervalStopsAtNextClassOrCalculationLimitAndRejectsUnknown() {
        Lecture next = new Lecture(); next.startMin = 855; next.endMin = 900;
        assertEquals(15, StudyRecommendation.consecutiveFreeMinutes(Collections.singletonList(next), 840, true));
        assertEquals(0, StudyRecommendation.consecutiveFreeMinutes(Collections.singletonList(next), 855, true));
        assertEquals(210, StudyRecommendation.consecutiveFreeMinutes(Collections.emptyList(), 1230, true));
        assertEquals(180, StudyRecommendation.consecutiveFreeMinutes(Collections.emptyList(), 1260, true));
        assertEquals(-1, StudyRecommendation.consecutiveFreeMinutes(Collections.emptyList(), 840, false));
    }

    @Test public void minimumDurationRequiresFullWindowAndAcceptsClassStartingAtItsEnd() {
        int query = 15 * 60 + 30;
        StudyRecommendation.Candidate untilFour = atTime(Collections.singletonList(lecture(16 * 60, 17 * 60)), query, true);
        assertEquals(30, untilFour.freeMinutes);
        assertFalse(StudyRecommendation.meetsMinimumDuration(untilFour, 60));
        assertFalse(StudyRecommendation.meetsMinimumDuration(untilFour, 120));

        StudyRecommendation.Candidate oneHour = atTime(Arrays.asList(
                lecture(14 * 60, query), lecture(16 * 60 + 30, 17 * 60)), query, true);
        assertEquals(60, oneHour.freeMinutes);
        assertTrue(StudyRecommendation.meetsMinimumDuration(oneHour, 60));
        assertFalse(StudyRecommendation.meetsMinimumDuration(oneHour, 61));
        assertFalse(StudyRecommendation.meetsMinimumDuration(oneHour, 120));

        StudyRecommendation.Candidate twoHours = atTime(Collections.singletonList(lecture(17 * 60 + 30, 18 * 60)), query, true);
        assertEquals(120, twoHours.freeMinutes);
        assertTrue(StudyRecommendation.meetsMinimumDuration(twoHours, 120));
        assertFalse(StudyRecommendation.meetsMinimumDuration(twoHours, 121));
    }

    @Test public void classInsideRequestedWindowCannotBeBridgedByLaterFreeTime() {
        int query = 15 * 60 + 30;
        List<Lecture> classes = Collections.singletonList(lecture(16 * 60, 16 * 60 + 30));
        StudyRecommendation.Candidate candidate = atTime(classes, query, true);
        assertEquals(90, StatusCalculator.freeMinutesLeft(classes, query, query + 120));
        assertEquals(30, candidate.freeMinutes);
        assertFalse(StudyRecommendation.meetsMinimumDuration(candidate, 60));
        assertFalse(StudyRecommendation.meetsMinimumDuration(candidate, 120));
    }

    @Test public void positiveDurationRejectsUnknownAndBusyWhileNoMinimumAddsNoFilter() {
        StudyRecommendation.Candidate noCoverage = atTime(Collections.emptyList(), 930, false);
        StudyRecommendation.Candidate busy = new StudyRecommendation.Candidate(noCoverage.space,
                StatusCalculator.State.IN_CLASS, 180, null, 0);
        StudyRecommendation.Candidate unknown = new StudyRecommendation.Candidate(noCoverage.space,
                StatusCalculator.State.UNKNOWN, 180, null, 0);
        StudyRecommendation.Candidate unknownDuration = candidate("FB", "1F", "FB-102", -1);
        assertFalse(StudyRecommendation.meetsMinimumDuration(noCoverage, 60));
        assertFalse(StudyRecommendation.meetsMinimumDuration(busy, 60));
        assertFalse(StudyRecommendation.meetsMinimumDuration(unknown, 120));
        assertFalse(StudyRecommendation.meetsMinimumDuration(unknownDuration, 60));
        assertTrue(StudyRecommendation.meetsMinimumDuration(noCoverage, 0));
        assertTrue(StudyRecommendation.meetsMinimumDuration(busy, 0));
        assertTrue(StudyRecommendation.meetsMinimumDuration(unknown, -1));
    }

    @Test public void eveningDurationsUseCoveredDayRemainderWithoutAssumingClosingTime() {
        StudyRecommendation.Candidate evening = atTime(Collections.emptyList(), 20 * 60 + 30, true);
        assertEquals(210, evening.freeMinutes);
        assertTrue(StudyRecommendation.meetsMinimumDuration(evening, 120));

        StudyRecommendation.Candidate late = atTime(Collections.emptyList(), 23 * 60, true);
        assertEquals(60, late.freeMinutes);
        assertTrue(StudyRecommendation.meetsMinimumDuration(late, 60));
        assertFalse(StudyRecommendation.meetsMinimumDuration(late, 120));

        StudyRecommendation.Candidate interrupted = atTime(Collections.singletonList(lecture(21 * 60, 21 * 60 + 30)),
                20 * 60 + 30, true);
        assertEquals(30, interrupted.freeMinutes);
        assertFalse(StudyRecommendation.meetsMinimumDuration(interrupted, 60));
        assertFalse(StudyRecommendation.meetsMinimumDuration(interrupted, 120));
    }

    @Test public void spreadRotatesBuildingsAndFloorsWithinTheSameSuitability() {
        List<StudyRecommendation.Candidate> input = new ArrayList<>();
        for (String building : Arrays.asList("FB", "CB", "SA")) for (String floor : Arrays.asList("1F", "2F"))
            for (int room = 0; room < 3; room++) input.add(candidate(building, floor, building + floor + room, 90));
        List<StudyRecommendation.Candidate> result = StudyRecommendation.order(input, StudyRecommendation.Mode.SPREAD, false, 10000, 71);
        Set<String> firstBuildings = new HashSet<>(); for (int i = 0; i < 3; i++) firstBuildings.add(result.get(i).space.building);
        assertEquals(3, firstBuildings.size());
        for (int i = 0; i < 3; i++) assertNotEquals(result.get(i).space.floorCode, result.get(i + 3).space.floorCode);
        assertEquals(input.size(), new HashSet<>(ids(result)).size());
    }

    @Test public void stableSeedIsRepeatableAndDifferentUserOrBatchChangesTieOrder() {
        List<StudyRecommendation.Candidate> input = new ArrayList<>();
        for (int room = 0; room < 20; room++) input.add(candidate("FB", "1F", "FB-" + room, 90));
        long seed = StudyRecommendation.seed("install-a", "user-a", 4);
        List<String> first = ids(StudyRecommendation.order(input, StudyRecommendation.Mode.SPREAD, false, 10000, seed));
        assertEquals(first, ids(StudyRecommendation.order(input, StudyRecommendation.Mode.SPREAD, false, 10000, seed)));
        assertNotEquals(first, ids(StudyRecommendation.order(input, StudyRecommendation.Mode.SPREAD, false, 10000,
                StudyRecommendation.seed("install-a", "user-b", 4))));
        assertNotEquals(first, ids(StudyRecommendation.order(input, StudyRecommendation.Mode.SPREAD, false, 10000,
                StudyRecommendation.seed("install-a", "user-a", 5))));
    }

    @Test public void shortSoonGapRanksAfterSuitableAndUnavailableIsNeverEligible() {
        StudyRecommendation.Candidate shortGap = candidate("FB", "1F", "FB-1", 15);
        StudyRecommendation.Candidate longGap = candidate("FB", "1F", "FB-2", 60);
        StudyRecommendation.Candidate busy = new StudyRecommendation.Candidate(shortGap.space, StatusCalculator.State.IN_CLASS, 60, null, 0);
        StudyRecommendation.Candidate unknown = new StudyRecommendation.Candidate(shortGap.space, StatusCalculator.State.UNKNOWN, -1, null, 0);
        assertFalse(StudyRecommendation.available(busy)); assertFalse(StudyRecommendation.available(unknown));
        assertSame(longGap, StudyRecommendation.order(Arrays.asList(shortGap, longGap), StudyRecommendation.Mode.SPREAD, false, 10000, 0).get(0));
    }

    @Test public void onlyFreshActualReportCanInfluenceCrowdPreference() {
        long now = 10000000;
        StudyRecommendation.Candidate low = candidate("FB", "1F", "FB-1", 90);
        low = new StudyRecommendation.Candidate(low.space, low.state, 90, StudyRecommendation.CrowdLevel.LOW, now - 60000);
        StudyRecommendation.Candidate high = candidate("CB", "2F", "CB-1", 90);
        high = new StudyRecommendation.Candidate(high.space, high.state, 90, StudyRecommendation.CrowdLevel.HIGH, now - 60000);
        assertSame(low, StudyRecommendation.order(Arrays.asList(high, low), StudyRecommendation.Mode.SPREAD, true, now, 4).get(0));
        assertFalse(StudyRecommendation.freshCrowd(StudyRecommendation.CrowdLevel.LOW, now - StudyRecommendation.CROWD_TTL_MILLIS, now));
        assertFalse(StudyRecommendation.freshCrowd(StudyRecommendation.CrowdLevel.LOW, now + 1, now));
        assertFalse(StudyRecommendation.freshCrowd(StudyRecommendation.CrowdLevel.UNKNOWN, now, now));
        StudyRecommendation.Candidate expired = new StudyRecommendation.Candidate(low.space, low.state, 90,
                StudyRecommendation.CrowdLevel.LOW, now - StudyRecommendation.CROWD_TTL_MILLIS - 1);
        StudyRecommendation.Candidate noData = new StudyRecommendation.Candidate(low.space, low.state, 90, null, 0);
        assertEquals(ids(StudyRecommendation.order(Arrays.asList(noData, high), StudyRecommendation.Mode.SPREAD, true, now, 9)),
                ids(StudyRecommendation.order(Arrays.asList(expired, high), StudyRecommendation.Mode.SPREAD, true, now, 9)));
    }

    @Test public void explicitLongestAndNaturalRoomNumberOrdersRemainAvailable() {
        StudyRecommendation.Candidate ten = candidate("FB", "1F", "FB-10", 30);
        StudyRecommendation.Candidate two = candidate("FB", "1F", "FB-2", 120);
        assertSame(two, StudyRecommendation.order(Arrays.asList(ten, two), StudyRecommendation.Mode.ROOM_NUMBER, true, 10000, 9).get(0));
        assertSame(two, StudyRecommendation.order(Arrays.asList(ten, two), StudyRecommendation.Mode.LONGEST, false, 10000, 9).get(0));
    }
}
