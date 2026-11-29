package com.xjtlu.campusspace.data;

import org.junit.Test;
import static org.junit.Assert.*;

public class CrowdFreshnessTest {
    @Test public void expiresExactlyAfterThirtyMinutes() {
        long created = 1_800_000_000_000L;
        assertTrue(CrowdFreshness.isFresh(created, created));
        assertTrue(CrowdFreshness.isFresh(created, created + CrowdFreshness.TTL_MILLIS - 1));
        assertFalse(CrowdFreshness.isFresh(created, created + CrowdFreshness.TTL_MILLIS));
        assertFalse(CrowdFreshness.isFresh(created, created + CrowdFreshness.TTL_MILLIS + 1));
    }

    @Test public void futureAndInvalidTimestampsNeverBecomeLiveReports() {
        long now = 1_800_000_000_000L;
        assertFalse(CrowdFreshness.isFresh(0, now));
        assertFalse(CrowdFreshness.isFresh(-1, now));
        assertFalse(CrowdFreshness.isFresh(now + 1, now));
        assertFalse(CrowdFreshness.isFresh(Long.MAX_VALUE, now));
        assertFalse("A clock rollback must not make a future observation appear current",
                CrowdFreshness.isFresh(now, now - 60_000));
    }

    @Test public void boundaryArithmeticDoesNotOverflow() {
        assertFalse(CrowdFreshness.isFresh(1, Long.MAX_VALUE));
        assertFalse(CrowdFreshness.isFresh(Long.MAX_VALUE, Long.MIN_VALUE));
        assertTrue(CrowdFreshness.isFresh(Long.MAX_VALUE - 1000, Long.MAX_VALUE));
    }

    @Test public void onlyTheThreeSupportedObservationLevelsAreAccepted() {
        assertTrue(CrowdFreshness.isValidLevel("LOW"));
        assertTrue(CrowdFreshness.isValidLevel("MEDIUM"));
        assertTrue(CrowdFreshness.isValidLevel("HIGH"));
        assertFalse(CrowdFreshness.isValidLevel(null));
        assertFalse(CrowdFreshness.isValidLevel("low"));
        assertFalse(CrowdFreshness.isValidLevel("FREE"));
    }
}
