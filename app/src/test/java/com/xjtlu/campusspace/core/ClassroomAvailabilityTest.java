package com.xjtlu.campusspace.core;
import org.junit.Test;
import static org.junit.Assert.*;
import com.xjtlu.campusspace.data.entity.Lecture;
import java.util.*;
public class ClassroomAvailabilityTest {
 private Lecture lesson(int from,int to){Lecture l=new Lecture();l.startMin=from;l.endMin=to;return l;}
 @Test public void missingCoverageIsUnknown(){assertFalse(ClassroomAvailability.at(Collections.emptyList(),600,false).matches(ClassroomAvailability.Filter.FREE));assertEquals(-1,ClassroomAvailability.at(null,600,true).freeEnd);}
 @Test public void emptyCoveredDayHasWholeDayWindow(){ClassroomAvailability.Result r=ClassroomAvailability.at(Collections.emptyList(),930,true);assertEquals(0,r.freeStart);assertEquals(1440,r.freeEnd);assertEquals(510,r.remainingFreeMinutes());}
 @Test public void longMeansStrictlyMoreThanTwoHours(){List<Lecture> ls=Arrays.asList(lesson(840,960));assertFalse(ClassroomAvailability.at(ls,720,true).matches(ClassroomAvailability.Filter.LONG_FREE));assertTrue(ClassroomAvailability.at(ls,719,true).matches(ClassroomAvailability.Filter.LONG_FREE));}
 @Test public void nextOpeningIncludesExactTwoHourBoundary(){List<Lecture> ls=Arrays.asList(lesson(540,780));assertTrue(ClassroomAvailability.at(ls,660,true).matches(ClassroomAvailability.Filter.OPENING_WITHIN_2H));assertFalse(ClassroomAvailability.at(ls,659,true).matches(ClassroomAvailability.Filter.OPENING_WITHIN_2H));}
 @Test public void alreadyFreeIsNotAnUpcomingOpening(){assertFalse(ClassroomAvailability.at(Collections.emptyList(),660,true).matches(ClassroomAvailability.Filter.OPENING_WITHIN_2H));}
 @Test public void adjacentAndOverlappingLessonsHaveNoArtificialGap(){List<Lecture> ls=Arrays.asList(lesson(660,780),lesson(540,660),lesson(600,720));ClassroomAvailability.Result r=ClassroomAvailability.at(ls,630,true);assertEquals(780,r.freeStart);assertFalse(r.matches(ClassroomAvailability.Filter.OPENING_WITHIN_2H));}
 @Test public void midnightIsNotTomorrowAvailability(){assertEquals(-1,ClassroomAvailability.at(Arrays.asList(lesson(1300,1440)),1380,true).freeStart);assertEquals(StatusCalculator.State.UNKNOWN,ClassroomAvailability.at(Collections.emptyList(),1440,true).state);}
 @Test public void imminentLessonIsStillFreeAndUsesRemainingTime(){ClassroomAvailability.Result r=ClassroomAvailability.at(Arrays.asList(lesson(660,780)),650,true);assertEquals(StatusCalculator.State.SOON,r.state);assertTrue(r.matches(ClassroomAvailability.Filter.FREE));assertEquals(10,r.remainingFreeMinutes());}
 @Test public void durationsUseHoursAndMinutes(){assertEquals("1小时",DurationText.format(60,false));assertEquals("1小时40分钟",DurationText.format(100,false));assertEquals("2小时15分钟",DurationText.format(135,false));assertEquals("3小时",DurationText.format(180,false));assertEquals("1h 40min",DurationText.format(100,true));}
}
