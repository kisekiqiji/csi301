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

    @Test public void continuousIntervalStopsAtNextClassOrCalculationLimitAndRejectsUnknown() {
        Lecture next = new Lecture(); next.startMin = 855; next.endMin = 900;
        assertEquals(15, StudyRecommendation.consecutiveFreeMinutes(Collections.singletonList(next), 840, true));
        assertEquals(0, StudyRecommendation.consecutiveFreeMinutes(Collections.singletonList(next), 855, true));
        assertEquals(30, StudyRecommendation.consecutiveFreeMinutes(Collections.emptyList(), 1230, true));
        assertEquals(0, StudyRecommendation.consecutiveFreeMinutes(Collections.emptyList(), 1260, true));
        assertEquals(-1, StudyRecommendation.consecutiveFreeMinutes(Collections.emptyList(), 840, false));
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
