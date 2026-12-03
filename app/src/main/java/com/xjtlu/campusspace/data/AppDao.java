package com.xjtlu.campusspace.data;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import androidx.room.Update;
import androidx.annotation.Nullable;
import com.xjtlu.campusspace.data.store.Rows;
import java.util.List;

/** Duplicate identities abort instead of replacing and deleting referenced rows. */
@Dao
public interface AppDao {
    @Query("SELECT COUNT(*) FROM spaces") int countSpaces();
    @Query("SELECT COUNT(*) FROM notes") int countNotes();
    @Query("SELECT * FROM buildings ORDER BY sort_order, code") List<Rows.Building> buildings();
    @Query("SELECT * FROM floors ORDER BY building_id, sort_order, code") List<Rows.Floor> floors();
    @Query("SELECT * FROM spaces ORDER BY floor_id, code") List<Rows.Space> spaces();
    @Nullable @Query("SELECT * FROM spaces WHERE id = :id LIMIT 1") Rows.Space spaceById(String id);
    @Query("SELECT * FROM space_facilities ORDER BY space_id, facility_code") List<Rows.SpaceFacility> spaceFacilities();
    @Query("SELECT * FROM equipment ORDER BY space_id, id") List<Rows.Equipment> equipment();
    @Query("SELECT * FROM classroom_events ORDER BY starts_at, id") List<Rows.ClassroomEvent> events();
    @Query("SELECT * FROM booking_groups ORDER BY sort_order, id") List<Rows.BookingGroup> bookingGroups();
    @Query("SELECT * FROM booking_resources ORDER BY group_id, grid_row, grid_col, label") List<Rows.BookingResource> bookingResources();
    @Query("SELECT * FROM booking_slots ORDER BY starts_at, id") List<Rows.BookingSlot> bookingSlots();
    @Query("SELECT * FROM seat_states ORDER BY resource_id, sync_run_id") List<Rows.SeatState> seatStates();
    @Query("SELECT * FROM data_sources ORDER BY code") List<Rows.DataSource> dataSources();
    @Query("SELECT * FROM sync_runs ORDER BY fetched_at DESC, id") List<Rows.SyncRun> syncRuns();
    @Query("SELECT * FROM users ORDER BY id") List<Rows.User> users();
    @Nullable @Query("SELECT * FROM users WHERE id = :id LIMIT 1") Rows.User userById(String id);
    @Nullable @Query("SELECT * FROM users WHERE username = :username COLLATE NOCASE LIMIT 1") Rows.User userByUsername(String username);
    @Query("UPDATE users SET failed_attempts = :failedAttempts, locked_until = :lockedUntil WHERE id = :id AND username IS NOT NULL")
    int updateLoginState(String id, int failedAttempts, long lockedUntil);
    @Query("UPDATE users SET display_name = :displayName WHERE id = :id AND username IS NOT NULL")
    int updateAccountDisplayName(String id, String displayName);
    @Query("SELECT * FROM notes ORDER BY created_at DESC, id") List<Rows.Note> notes();
    @Query("SELECT * FROM note_images ORDER BY note_id, sort_order") List<Rows.NoteImage> noteImages();
    @Query("SELECT n.* FROM notes n JOIN spaces s ON s.id = n.space_id "
            + "JOIN floors f ON f.id = s.floor_id JOIN buildings b ON b.id = f.building_id "
            + "WHERE n.status = 'VISIBLE' AND upper(b.code) != 'LIB' "
            + "ORDER BY n.created_at DESC, n.id LIMIT :limit")
    List<Rows.Note> latestNotes(int limit);
    @Query("SELECT * FROM notes WHERE space_id = :spaceId AND status = 'VISIBLE' ORDER BY created_at DESC, id") List<Rows.Note> notesOfSpace(String spaceId);
    @Query("SELECT * FROM notes WHERE equipment_id = :equipmentId AND status = 'VISIBLE' ORDER BY created_at DESC, id") List<Rows.Note> notesOfEquipment(String equipmentId);
    @Query("SELECT * FROM notes WHERE author_id = :authorId AND status = 'VISIBLE' ORDER BY created_at DESC, id") List<Rows.Note> notesOfAuthor(String authorId);
    @Query("SELECT COUNT(*) FROM notes WHERE author_id = :authorId AND status = 'VISIBLE'") int countNotesOfAuthor(String authorId);
    @Query("SELECT n.* FROM notes n JOIN spaces s ON s.id = n.space_id "
            + "JOIN floors f ON f.id = s.floor_id JOIN buildings b ON b.id = f.building_id "
            + "LEFT JOIN equipment e ON e.id = n.equipment_id "
            + "WHERE n.status = 'VISIBLE' AND (:building IS NULL OR b.code = :building) "
            + "AND upper(b.code) != 'LIB' "
            + "AND (:floor IS NULL OR f.code = :floor) AND (:keyword IS NULL OR :keyword = '' "
            + "OR instr(lower(s.name), lower(:keyword)) > 0 OR instr(lower(s.code), lower(:keyword)) > 0 "
            + "OR instr(lower(n.body), lower(:keyword)) > 0 OR instr(lower(e.name), lower(:keyword)) > 0 "
            + "OR instr(lower(e.location_hint), lower(:keyword)) > 0) ORDER BY n.created_at DESC, n.id DESC LIMIT :limit")
    List<Rows.Note> notesForLocation(String building, String floor, String keyword, int limit);
    @Query("SELECT c.* FROM crowd_reports c JOIN users u ON u.id = c.author_id WHERE c.created_at > :earliestExclusive AND c.created_at <= :now AND c.created_at > 0 AND u.username IS NOT NULL AND length(trim(u.username)) > 0 ORDER BY c.created_at DESC, c.id")
    List<Rows.CrowdReport> currentCrowdReports(long earliestExclusive, long now);
    @Nullable @Query("SELECT * FROM crowd_reports WHERE author_id = :authorId AND space_id = :spaceId LIMIT 1")
    Rows.CrowdReport crowdReportOf(String authorId, String spaceId);
    @Insert(onConflict = OnConflictStrategy.ABORT) void insertCrowdReport(Rows.CrowdReport row);
    @Update(onConflict = OnConflictStrategy.ABORT) int updateCrowdReport(Rows.CrowdReport row);

    @Query("SELECT * FROM planned_activities WHERE owner_id = :ownerId AND starts_at < :until AND ends_at > :from ORDER BY starts_at, ends_at, id")
    List<Rows.PlannedActivity> plansOfOwner(String ownerId, long from, long until);
    @Query("SELECT * FROM planned_activities WHERE kind = 'STUDY' AND space_id IS NOT NULL AND starts_at < :until AND ends_at > :from ORDER BY starts_at, id")
    List<Rows.PlannedActivity> studyPlans(long from, long until);
    @Nullable @Query("SELECT * FROM planned_activities WHERE id = :id LIMIT 1") Rows.PlannedActivity planById(String id);
    @Query("SELECT COUNT(*) FROM planned_activities WHERE owner_id = :ownerId AND id != :exceptId AND starts_at < :until AND ends_at > :from")
    int conflictingPlans(String ownerId, String exceptId, long from, long until);
    @Insert(onConflict = OnConflictStrategy.ABORT) void insertPlan(Rows.PlannedActivity row);
    @Update(onConflict = OnConflictStrategy.ABORT) int updatePlan(Rows.PlannedActivity row);
    @Query("DELETE FROM planned_activities WHERE id = :id AND owner_id = :ownerId") int deletePlan(String id, String ownerId);

    @Insert(onConflict = OnConflictStrategy.ABORT) void insertBuildings(List<Rows.Building> rows);
    @Insert(onConflict = OnConflictStrategy.ABORT) void insertFloors(List<Rows.Floor> rows);
    @Insert(onConflict = OnConflictStrategy.ABORT) void insertSpaces(List<Rows.Space> rows);
    @Query("UPDATE spaces SET name = :name, size = :size, capacity = :capacity WHERE id = :id AND type = 'CLASSROOM'")
    void updateClassroomDetails(String id, String name, String size, int capacity);
    @Query("UPDATE spaces SET floor_id = :floorId WHERE id = :id AND type = 'OPEN_SEATING'")
    void updateOpenSeatingFloor(String id, String floorId);
    @Insert(onConflict = OnConflictStrategy.ABORT) void insertSpaceFacilities(List<Rows.SpaceFacility> rows);
    @Query("DELETE FROM space_facilities WHERE space_id IN (:roomIds)")
    void deleteSpaceFacilitiesForRooms(List<String> roomIds);
    @Insert(onConflict = OnConflictStrategy.ABORT) void insertEquipment(List<Rows.Equipment> rows);
    @Insert(onConflict = OnConflictStrategy.ABORT) void insertEvents(List<Rows.ClassroomEvent> rows);
    @Insert(onConflict = OnConflictStrategy.ABORT) void insertBookingGroups(List<Rows.BookingGroup> rows);
    @Insert(onConflict = OnConflictStrategy.ABORT) void insertBookingResources(List<Rows.BookingResource> rows);
    @Insert(onConflict = OnConflictStrategy.ABORT) void insertBookingSlots(List<Rows.BookingSlot> rows);
    @Insert(onConflict = OnConflictStrategy.ABORT) void insertSeatStates(List<Rows.SeatState> rows);
    @Insert(onConflict = OnConflictStrategy.ABORT) void insertDataSources(List<Rows.DataSource> rows);
    @Insert(onConflict = OnConflictStrategy.ABORT) void insertSyncRuns(List<Rows.SyncRun> rows);
    @Insert(onConflict = OnConflictStrategy.ABORT) void insertUsers(List<Rows.User> rows);
    @Insert(onConflict = OnConflictStrategy.ABORT) void insertNotes(List<Rows.Note> rows);
    @Insert(onConflict = OnConflictStrategy.ABORT) void insertNoteImages(List<Rows.NoteImage> rows);
    @Insert(onConflict = OnConflictStrategy.ABORT) void insertNote(Rows.Note row);
    @Insert(onConflict = OnConflictStrategy.ABORT) void insertUser(Rows.User row);
    @Insert(onConflict = OnConflictStrategy.IGNORE) void insertUsersIgnore(List<Rows.User> rows);

    // 演示模式重建：先删快照子表，再删演示批次；用户数据不受影响。
    @Query("DELETE FROM classroom_events WHERE sync_run_id IN (SELECT id FROM sync_runs WHERE source_id = 'DEMO_TIMETABLE')")
    void deleteDemoEvents();
    @Query("DELETE FROM booking_slots WHERE sync_run_id IN (SELECT id FROM sync_runs WHERE source_id = 'DEMO_BOOKING')")
    void deleteDemoSlots();
    @Query("DELETE FROM booking_slots WHERE sync_run_id IN (SELECT id FROM sync_runs "
            + "WHERE source_id = 'DEMO_BOOKING' AND data_kind = 'SLOTS' AND scope_key IN (:groupIds))")
    void deleteDemoSlotsForGroups(List<String> groupIds);
    @Query("DELETE FROM sync_runs WHERE source_id = 'DEMO_BOOKING' AND data_kind = 'SLOTS' AND scope_key IN (:groupIds)")
    void deleteDemoSlotRunsForGroups(List<String> groupIds);
    @Query("DELETE FROM seat_states WHERE sync_run_id IN (SELECT id FROM sync_runs WHERE source_id = 'DEMO_BOOKING')")
    void deleteDemoSeats();
    @Query("DELETE FROM sync_runs WHERE source_id IN ('DEMO_TIMETABLE', 'DEMO_BOOKING')")
    void deleteDemoRuns();
    @Query("DELETE FROM notes WHERE author_id LIKE 'SEED-AUTHOR-%'")
    void deleteSeedNotes();
    @Query("DELETE FROM notes WHERE author_id LIKE 'SEED-AUTHOR-%' AND space_id IN (:spaceIds)")
    void deleteSeedNotesForSpaces(List<String> spaceIds);
    @Query("DELETE FROM notes WHERE author_id LIKE 'SEED-AUTHOR-%' AND equipment_id IN "
            + "(SELECT id FROM equipment WHERE type = :type AND id NOT IN (:currentIds))")
    void deleteRetiredSeedEquipmentNotes(String type, List<String> currentIds);
}
