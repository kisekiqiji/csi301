package com.xjtlu.campusspace.data;

import android.content.Context;
import android.content.SharedPreferences;
import android.database.sqlite.SQLiteDatabase;
import android.os.Handler;
import android.os.Looper;
import androidx.annotation.NonNull;
import androidx.room.Room;
import androidx.room.RoomDatabase;
import androidx.sqlite.db.SupportSQLiteDatabase;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.xjtlu.campusspace.core.ClassroomSearch;
import com.xjtlu.campusspace.core.PlanningIntervals;
import com.xjtlu.campusspace.data.store.Rows;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class PlanStoreTest {
    private static final String MIGRATION_DB = "plans-v4-migration-test.db";
    private Context context;
    private AppDatabase db;
    private LocalAuth auth;
    private PlanStore store;
    private SharedPreferences preferences;
    private long day;

    @Before public void setUp() throws Exception {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        preferences = context.getSharedPreferences("plan-auth-test-" + UUID.randomUUID(), Context.MODE_PRIVATE);
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase.class).allowMainThreadQueries()
                .addCallback(new RoomDatabase.Callback() {
                    @Override public void onCreate(@NonNull SupportSQLiteDatabase sql) {
                        SchemaV2.installTriggers(sql); AuthMigration.installTriggers(sql);
                        CrowdMigration.installTriggers(sql); PlanMigration.installTriggers(sql);
                        PlanMigration.installRecurrenceTriggers(sql);
                    }
                }).build();
        Rows.Building b = new Rows.Building(); b.id = "FB"; b.code = "FB";
        db.dao().insertBuildings(Collections.singletonList(b));
        Rows.Floor f = new Rows.Floor(); f.id = "F"; f.buildingId = "FB"; f.code = "1F";
        db.dao().insertFloors(Collections.singletonList(f));
        Rows.Space room = new Rows.Space(); room.id = "ROOM"; room.code = "ROOM"; room.name = "教室"; room.floorId = "F";
        Rows.Space publicSpace = new Rows.Space(); publicSpace.id = "PUBLIC"; publicSpace.code = "PUBLIC";
        publicSpace.floorId = "F"; publicSpace.type = "OPEN_SEATING";
        db.dao().insertSpaces(Arrays.asList(room, publicSpace));
        db.dao().insertUser(account("alice")); db.dao().insertUser(account("bob"));
        Rows.User legacy = new Rows.User(); legacy.id = "legacy"; legacy.displayName = "旧纸条作者"; db.dao().insertUser(legacy);
        day = ClassroomSearch.dayStart(System.currentTimeMillis(), 1);
        createStore();
    }

    @After public void tearDown() {
        if (store != null) store.closeForTests();
        if (auth != null) auth.closeForTests();
        if (db != null) db.close();
        preferences.edit().clear().commit(); context.deleteDatabase(MIGRATION_DB);
    }

    @Test public void ownPlansPreserveOwnerRejectConflictsAllowAdjacencyAndCancel() throws Exception {
        Rows.PlannedActivity pending = draft("", null, "STUDY", 9 * 60, 10 * 60);
        assertNotNull(this.<Rows.PlannedActivity>call(cb -> store.save(pending, cb)).error);
        activate("alice");
        pending.ownerId = "bob"; pending.createdAt = Long.MAX_VALUE; pending.updatedAt = Long.MAX_VALUE;
        Outcome<Rows.PlannedActivity> first = call(cb -> store.save(pending, cb));
        assertNull(first.error); assertEquals("alice", first.value.ownerId);
        assertEquals("待选教室", first.value.locationText); assertTrue(first.value.createdAt < Long.MAX_VALUE);
        assertTrue(first.value.createdAt > 0);
        Rows.PlannedActivity lesson = draft("", null, "CLASS", 10 * 60, 11 * 60);
        lesson.locationText = "手动上课地点";
        Outcome<Rows.PlannedActivity> second = call(cb -> store.save(lesson, cb));
        assertNull(second.error); assertEquals("手动上课地点", second.value.locationText);
        assertNotNull(this.<Rows.PlannedActivity>call(cb -> store.save(draft("", null, "CLASS", 9 * 60 + 30, 10 * 60 + 30), cb)).error);
        first.value.title = "更新后的自习计划";
        Outcome<Rows.PlannedActivity> changed = call(cb -> store.save(first.value, cb));
        assertNull(changed.error); assertEquals(first.value.id, changed.value.id);
        assertEquals(first.value.createdAt, changed.value.createdAt);
        Outcome<List<Rows.PlannedActivity>> mine = call(cb -> store.loadMine(day, day + 86_400_000L, cb));
        assertNull(mine.error); assertEquals(2, mine.value.size());
        assertTrue(this.<List<Rows.PlannedActivity>>call(cb -> store.loadStudyPlans(day, day + 86_400_000L, cb)).value.isEmpty());
        assertTrue(db.dao().studyPlans(day, day + 86_400_000L).isEmpty());
        Outcome<Void> deleted = call(cb -> store.delete(first.value.id, cb));
        assertNull(deleted.error); assertNull(db.dao().planById(first.value.id));
        assertEquals(1, db.dao().plansOfOwner("alice", day, day + 86_400_000L).size());
    }

    @Test public void accountIsolationAndStudyCountProjectionDoNotRevealPrivateTitles() throws Exception {
        activate("alice");
        Outcome<Rows.PlannedActivity> alice = call(cb -> store.save(draft("", null, "CLASS", 9 * 60, 10 * 60), cb));
        assertNull(alice.error);
        activate("bob");
        Outcome<List<Rows.PlannedActivity>> mine = call(cb -> store.loadMine(day, day + 86_400_000L, cb));
        assertTrue(mine.value.isEmpty());
        assertNotNull(this.<Rows.PlannedActivity>call(cb -> store.save(alice.value, cb)).error);
        assertNotNull(this.<Void>call(cb -> store.delete(alice.value.id, cb)).error);
        Rows.PlannedActivity bound = raw("raw-bound", "alice", "ROOM", "STUDY", 11 * 60, 12 * 60);
        bound.title = "不应该出现在人数统计的私人标题"; bound.locationText = "私人地点备注";
        db.dao().insertPlan(bound);
        Outcome<List<Rows.PlannedActivity>> anonymous = call(cb -> store.loadStudyPlans(day, day + 86_400_000L, cb));
        assertNull(anonymous.error); assertEquals(1, anonymous.value.size());
        assertEquals("", anonymous.value.get(0).title); assertEquals("", anonymous.value.get(0).locationText);
        assertEquals(1, PlanningIntervals.countStudyPeople(anonymous.value, "ROOM", day + 11 * 3_600_000L, day + 12 * 3_600_000L));
        assertNotNull(this.<Rows.PlannedActivity>call(cb -> store.save(draft("", "PUBLIC", "STUDY", 13 * 60, 14 * 60), cb)).error);
        assertNotNull("Binding a room without valid official coverage must fail", this.<Rows.PlannedActivity>call(cb -> store.save(draft("", "ROOM", "STUDY", 13 * 60, 14 * 60), cb)).error);
    }

    @Test public void fortnightlyCourseUsesItsFirstWeekAndChecksFutureConflicts() throws Exception {
        activate("alice");
        long secondWeek = ClassroomSearch.dayStart(day, 7);
        long thirdWeek = ClassroomSearch.dayStart(day, 14);
        long fifthWeek = ClassroomSearch.dayStart(day, 28);
        Rows.PlannedActivity lab = draft("", "ROOM", "CLASS", 540, 660);
        lab.courseType = "LAB";
        lab.repeatWeeks = 2;
        lab.repeatUntil = ClassroomSearch.dayStart(thirdWeek, 1);
        Outcome<Rows.PlannedActivity> saved = call(cb -> store.save(lab, cb));
        assertNull(saved.error);

        assertTrue(this.<List<Rows.PlannedActivity>>call(cb -> store.loadMine(secondWeek,
                ClassroomSearch.dayStart(secondWeek, 1), cb)).value.isEmpty());
        List<Rows.PlannedActivity> third = this.<List<Rows.PlannedActivity>>call(cb -> store.loadMine(thirdWeek,
                ClassroomSearch.dayStart(thirdWeek, 1), cb)).value;
        assertEquals(1, third.size());
        assertEquals("LAB", third.get(0).courseType);
        assertEquals(lab.startsAt, third.get(0).seriesStartsAt);
        assertEquals(thirdWeek + 540 * 60_000L, third.get(0).startsAt);
        assertTrue(this.<List<Rows.PlannedActivity>>call(cb -> store.loadMine(fifthWeek,
                ClassroomSearch.dayStart(fifthWeek, 1), cb)).value.isEmpty());

        Rows.PlannedActivity study = draft("", null, "STUDY", 600, 690);
        study.startsAt += thirdWeek - day;
        study.endsAt += thirdWeek - day;
        assertNotNull(this.<Rows.PlannedActivity>call(cb -> store.save(study, cb)).error);
        assertNull(this.<Void>call(cb -> store.delete(saved.value.id, cb)).error);
        assertNull(this.<Rows.PlannedActivity>call(cb -> store.save(study, cb)).error);
    }

    @Test public void sqliteEnforcesIntervalsIdentityRegisteredOwnersAndClassroomTypes() {
        db.dao().insertPlan(raw("first", "alice", "ROOM", "STUDY", 9 * 60, 10 * 60));
        expectFailure(() -> db.dao().insertPlan(raw("overlap", "alice", null, "CLASS", 9 * 60 + 30, 11 * 60)));
        db.dao().insertPlan(raw("touching", "alice", null, "CLASS", 10 * 60, 11 * 60));
        db.dao().insertPlan(raw("other-owner", "bob", "ROOM", "STUDY", 9 * 60, 10 * 60));
        expectFailure(() -> db.dao().insertPlan(raw("anonymous", "legacy", "ROOM", "STUDY", 12 * 60, 13 * 60)));
        expectFailure(() -> db.dao().insertPlan(raw("wrong-space", "alice", "PUBLIC", "STUDY", 12 * 60, 13 * 60)));
        expectFailure(() -> db.dao().insertPlan(raw("wrong-kind", "alice", null, "MEETING", 12 * 60, 13 * 60)));
        expectFailure(() -> db.dao().insertPlan(raw("zero-duration", "alice", null, "CLASS", 12 * 60, 12 * 60)));
        expectFailure(() -> db.dao().insertPlan(raw("cross-midnight", "alice", null, "CLASS", 23 * 60, 25 * 60)));
        db.dao().insertPlan(raw("ends-at-midnight", "alice", null, "CLASS", 23 * 60, 24 * 60));
        Rows.PlannedActivity stolen = db.dao().planById("first"); stolen.ownerId = "bob";
        expectFailure(() -> db.dao().updatePlan(stolen));
        Rows.PlannedActivity moved = db.dao().planById("touching"); moved.startsAt = day + 9 * 3_600_000L;
        expectFailure(() -> db.dao().updatePlan(moved));
        try (android.database.Cursor c = db.getOpenHelper().getWritableDatabase().query("PRAGMA foreign_key_check")) { assertFalse(c.moveToFirst()); }
    }

    @Test public void actorChangingBeforeQueuedCallbackCannotMoveANewPlanToTheOtherAccount() throws Exception {
        activate("alice");
        CountDownLatch blocked = new CountDownLatch(1), release = new CountDownLatch(1), completed = new CountDownLatch(1);
        new Handler(Looper.getMainLooper()).post(() -> {
            blocked.countDown();
            try { release.await(5, TimeUnit.SECONDS); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        });
        assertTrue(blocked.await(5, TimeUnit.SECONDS));
        AtomicReference<String> error = new AtomicReference<>();
        try {
            store.save(draft("", null, "CLASS", 9 * 60, 10 * 60), new PlanStore.Callback<Rows.PlannedActivity>() {
                @Override public void onSuccess(Rows.PlannedActivity row) { completed.countDown(); }
                @Override public void onError(String message) { error.set(message); completed.countDown(); }
            });
            auth.login("bob", "Password987".toCharArray(), new LocalAuth.Callback<Rows.User>() {
                @Override public void onSuccess(Rows.User row) { }
                @Override public void onError(String message) { }
            });
            long deadline = System.currentTimeMillis() + 4000;
            while ((auth.currentUser() == null || !"bob".equals(auth.currentUser().id)) && System.currentTimeMillis() < deadline) Thread.sleep(10);
            assertNotNull(auth.currentUser()); assertEquals("bob", auth.currentUser().id);
        } finally { release.countDown(); }
        assertTrue(completed.await(10, TimeUnit.SECONDS)); assertNotNull(error.get());
        assertTrue(db.dao().plansOfOwner("alice", day, day + 86_400_000L).isEmpty());
        assertTrue(db.dao().plansOfOwner("bob", day, day + 86_400_000L).isEmpty());
    }

    @Test public void versionFourUpgradePreservesAccountsNotesImagesAndCrowd() {
        store.closeForTests(); auth.closeForTests(); db.close(); context.deleteDatabase(MIGRATION_DB);
        long now = System.currentTimeMillis() - 1000;
        try (SQLiteDatabase old = context.openOrCreateDatabase(MIGRATION_DB, Context.MODE_PRIVATE, null)) {
            for (String sql : SchemaV2.TABLE_DDL) old.execSQL(sql);
            for (String sql : SchemaV2.INDEX_DDL) old.execSQL(sql);
            for (String sql : AuthMigration.ALTER_DDL) old.execSQL(sql);
            old.execSQL(CrowdMigration.TABLE_DDL); for (String sql : CrowdMigration.INDEX_DDL) old.execSQL(sql);
            old.execSQL("INSERT INTO buildings VALUES ('FB','FB','原楼栋','中校区',0)");
            old.execSQL("INSERT INTO floors VALUES ('F','FB','1F',1)");
            old.execSQL("INSERT INTO spaces VALUES ('ROOM','F','ROOM','原教室','CLASSROOM','',0,20,'SMALL','CLASSROOM')");
            old.execSQL("INSERT INTO users (id,display_name,username,password_hash,password_salt,password_algorithm,password_iterations,created_at,rules_accepted_at) VALUES ('alice','原昵称','alice',?,?,'PBKDF2WithHmacSHA256',1,1,1)", new Object[]{repeat('0', 64), repeat('0', 32)});
            old.execSQL("INSERT INTO notes VALUES ('N','ROOM','alice',NULL,'空间碎碎念','原正文',123456,'VISIBLE')");
            old.execSQL("INSERT INTO note_images VALUES ('I','N','notes/original.jpg',0)");
            old.execSQL("INSERT INTO crowd_reports VALUES ('C','ROOM','alice','LOW',?)", new Object[]{now});
            old.setVersion(4);
        }
        db = Room.databaseBuilder(context, AppDatabase.class, MIGRATION_DB).allowMainThreadQueries()
                .addMigrations(PlanMigration.MIGRATION_4_5, AppDatabase.MIGRATION_5_6, PlanMigration.MIGRATION_6_7).build();
        assertEquals(1, db.dao().countNotes()); // Opens the actual Room schema validator.
        assertEquals("原正文", db.dao().notes().get(0).body); assertEquals("notes/original.jpg", db.dao().noteImages().get(0).objectKey);
        assertEquals("原昵称", db.dao().userById("alice").displayName);
        assertEquals("LOW", db.dao().crowdReportOf("alice", "ROOM").level);
        assertTrue(db.dao().plansOfOwner("alice", day, day + 86_400_000L).isEmpty());
        db.dao().insertPlan(raw("new-plan", "alice", "ROOM", "STUDY", 9 * 60, 10 * 60));
        expectFailure(() -> db.dao().insertPlan(raw("overlap", "alice", null, "CLASS", 9 * 60 + 30, 10 * 60 + 30)));
    }

    private void createStore() { auth = new LocalAuth(context, db, preferences, System::currentTimeMillis); store = new PlanStore(db, auth, null, System::currentTimeMillis); }
    private void activate(String owner) throws Exception {
        store.closeForTests(); auth.closeForTests(); preferences.edit().putString("user_id", owner).commit(); createStore();
        CountDownLatch ready = new CountDownLatch(1); auth.ensureLoaded(ready::countDown); assertTrue(ready.await(10, TimeUnit.SECONDS));
        assertEquals(owner, auth.currentUser().id);
    }
    private <T> Outcome<T> call(Consumer<PlanStore.Callback<T>> start) throws Exception {
        Outcome<T> result = new Outcome<>(); CountDownLatch done = new CountDownLatch(1); AtomicBoolean main = new AtomicBoolean();
        start.accept(new PlanStore.Callback<T>() {
            @Override public void onSuccess(T value) { result.value = value; finish(); }
            @Override public void onError(String error) { result.error = error; finish(); }
            private void finish() { main.set(Looper.myLooper() == Looper.getMainLooper()); done.countDown(); }
        });
        assertTrue(done.await(15, TimeUnit.SECONDS)); assertTrue(main.get()); return result;
    }
    private Rows.PlannedActivity draft(String id, String space, String kind, int start, int end) {
        Rows.PlannedActivity row = new Rows.PlannedActivity(); row.id = id; row.spaceId = space; row.kind = kind;
        row.title = "测试计划"; row.locationText = "STUDY".equals(kind) && space == null ? "待选教室" : "教室";
        row.startsAt = day + start * 60_000L; row.endsAt = day + end * 60_000L; return row;
    }
    private Rows.PlannedActivity raw(String id, String owner, String space, String kind, int start, int end) {
        Rows.PlannedActivity row = draft(id, space, kind, start, end); row.ownerId = owner;
        row.createdAt = row.updatedAt = System.currentTimeMillis() - 1000; return row;
    }
    private Rows.User account(String id) throws Exception {
        Rows.User user = new Rows.User(); user.id = id; user.username = id; user.displayName = id;
        user.salt = repeat('0', 32); user.passwordAlgorithm = PasswordHasher.SHA256; user.passwordIterations = 1;
        user.passwordHash = PasswordHasher.hex(PasswordHasher.derive("Password987".toCharArray(), new byte[16], PasswordHasher.SHA256, 1, 32));
        user.createdAt = user.rulesAcceptedAt = 1; return user;
    }
    private static class Outcome<T> { T value; String error; }
    private static String repeat(char value, int count) { char[] chars = new char[count]; Arrays.fill(chars, value); return new String(chars); }
    private static void expectFailure(Runnable action) { try { action.run(); fail("Expected constraint rejection"); } catch (RuntimeException expected) { } }
}
