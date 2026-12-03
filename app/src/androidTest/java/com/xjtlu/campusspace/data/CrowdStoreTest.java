package com.xjtlu.campusspace.data;

import android.content.Context;
import android.content.SharedPreferences;
import android.database.sqlite.SQLiteDatabase;
import android.os.Looper;
import androidx.annotation.NonNull;
import androidx.room.Room;
import androidx.room.RoomDatabase;
import androidx.sqlite.db.SupportSQLiteDatabase;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.xjtlu.campusspace.data.store.Rows;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class CrowdStoreTest {
    private static final String MIGRATION_DB = "crowd-v3-migration-test.db";
    private Context context;
    private AppDatabase db;
    private LocalAuth auth;
    private CrowdStore store;
    private SharedPreferences preferences;
    private final AtomicLong clock = new AtomicLong(System.currentTimeMillis());

    @Before public void setUp() {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        preferences = context.getSharedPreferences("crowd-auth-test-" + UUID.randomUUID(), Context.MODE_PRIVATE);
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase.class).allowMainThreadQueries()
                .addCallback(new RoomDatabase.Callback() {
                    @Override public void onCreate(@NonNull SupportSQLiteDatabase sql) {
                        SchemaV2.installTriggers(sql); AuthMigration.installTriggers(sql); CrowdMigration.installTriggers(sql); PlanMigration.installTriggers(sql);
                    }
                }).build();
        auth = new LocalAuth(context, db, preferences, clock::get);
        store = new CrowdStore(db, auth, clock::get);
        Rows.Building building = new Rows.Building(); building.id = "FB"; building.code = "FB";
        db.dao().insertBuildings(Collections.singletonList(building));
        Rows.Floor floor = new Rows.Floor(); floor.id = "F"; floor.buildingId = "FB"; floor.code = "1F";
        db.dao().insertFloors(Collections.singletonList(floor));
        List<Rows.Space> spaces = new ArrayList<>();
        for (String id : Arrays.asList("ROOM", "PUBLIC")) {
            Rows.Space space = new Rows.Space(); space.id = id; space.code = id; space.name = id; space.floorId = "F";
            space.type = "ROOM".equals(id) ? "CLASSROOM" : "OPEN_SEATING"; spaces.add(space);
        }
        db.dao().insertSpaces(spaces);
    }

    @After public void tearDown() {
        if (store != null) store.closeForTests();
        if (auth != null) auth.closeForTests();
        if (db != null) db.close();
        preferences.edit().clear().commit();
        context.deleteDatabase(MIGRATION_DB);
    }

    @Test public void guestsCannotReportAndOneAccountUpdatesTheSameExpiringObservation() throws Exception {
        assertTrue(load().isEmpty());
        assertNotNull(report("ROOM", "LOW").error);
        CountDownLatch registered = new CountDownLatch(1); AtomicReference<String> failure = new AtomicReference<>();
        auth.register("crowd_user", "现场反馈测试", "password".toCharArray(), true, new LocalAuth.Callback<Rows.User>() {
            @Override public void onSuccess(Rows.User value) { registered.countDown(); }
            @Override public void onError(String message) { failure.set(message); registered.countDown(); }
        });
        assertTrue(registered.await(45, TimeUnit.SECONDS)); assertNull(failure.get());
        Outcome first = report("ROOM", "LOW");
        assertNull(first.error); assertNotNull(first.row); assertEquals(auth.currentUser().id, first.row.authorId);
        clock.incrementAndGet();
        Outcome updated = report("ROOM", "HIGH");
        assertNull(updated.error); assertEquals(first.row.id, updated.row.id);
        assertEquals(first.row.createdAt + 1, updated.row.createdAt); assertEquals("HIGH", load().get(0).level);
        assertNotNull(report("missing-space", "LOW").error);
        assertNotNull(report("ROOM", "FREE").error);
        clock.set(updated.row.createdAt + CrowdFreshness.TTL_MILLIS);
        assertTrue("Exactly thirty minutes old is expired", load().isEmpty());
        assertNotNull("A caller cannot store a forged future timestamp", report("ROOM", "MEDIUM").error);
        assertEquals("HIGH", db.dao().crowdReportOf(first.row.authorId, "ROOM").level);
        clock.set(System.currentTimeMillis());
        Outcome refreshed = report("ROOM", "MEDIUM");
        assertNull(refreshed.error); assertEquals(first.row.id, refreshed.row.id);
        assertEquals(1, load().size());
        CountDownLatch loggedOut = new CountDownLatch(1); auth.logout(loggedOut::countDown);
        assertTrue(loggedOut.await(10, TimeUnit.SECONDS));
        assertNotNull(report("ROOM", "LOW").error);
        assertEquals("Guest browsing still sees valid local observations", 1, load().size());
    }

    @Test public void databaseRejectsAnonymousAuthorsFutureDatesDuplicatesAndOwnershipChanges() {
        Rows.User anonymous = new Rows.User(); anonymous.id = "anon"; anonymous.displayName = "旧作者";
        db.dao().insertUser(anonymous);
        db.dao().insertUser(account("alice")); db.dao().insertUser(account("bob"));
        long now = System.currentTimeMillis();
        expectFailure(() -> db.dao().insertCrowdReport(row("anonymous", "ROOM", "anon", "LOW", now - 1000)));
        expectFailure(() -> db.dao().insertCrowdReport(row("bad-level", "ROOM", "alice", "FREE", now - 1000)));
        expectFailure(() -> db.dao().insertCrowdReport(row("future", "PUBLIC", "alice", "LOW", now + 60_000)));
        expectFailure(() -> db.dao().insertCrowdReport(row("zero", "PUBLIC", "alice", "LOW", 0)));
        Rows.CrowdReport first = row("valid", "ROOM", "alice", "LOW", now - 1000);
        db.dao().insertCrowdReport(first);
        expectFailure(() -> db.dao().insertCrowdReport(row("duplicate", "ROOM", "alice", "HIGH", now - 1000)));
        Rows.CrowdReport stolen = row("valid", "ROOM", "bob", "HIGH", now - 1000);
        expectFailure(() -> db.dao().updateCrowdReport(stolen));
        assertEquals("alice", db.dao().crowdReportOf("alice", "ROOM").authorId);
        assertNull(db.dao().crowdReportOf("bob", "ROOM"));
        try (android.database.Cursor c = db.getOpenHelper().getWritableDatabase().query("PRAGMA foreign_key_check")) {
            assertFalse(c.moveToFirst());
        }
    }

    @Test public void versionThreeUpgradePreservesAccountsNotesAndImagesAndStartsWithNoReports() {
        store.closeForTests(); auth.closeForTests(); db.close(); context.deleteDatabase(MIGRATION_DB);
        try (SQLiteDatabase old = context.openOrCreateDatabase(MIGRATION_DB, Context.MODE_PRIVATE, null)) {
            for (String sql : SchemaV2.TABLE_DDL) old.execSQL(sql);
            for (String sql : SchemaV2.INDEX_DDL) old.execSQL(sql);
            for (String sql : AuthMigration.ALTER_DDL) old.execSQL(sql);
            old.execSQL("INSERT INTO buildings VALUES ('FB','FB','原楼栋','中校区',0)");
            old.execSQL("INSERT INTO floors VALUES ('F','FB','1F',1)");
            old.execSQL("INSERT INTO spaces VALUES ('S','F','S','原教室','CLASSROOM','',0,20,'SMALL','CLASSROOM')");
            old.execSQL("INSERT INTO users (id,auth_subject,display_name) VALUES ('legacy',NULL,'原作者')");
            old.execSQL("INSERT INTO users (id,display_name,username,password_hash,password_salt,password_algorithm,password_iterations,created_at,rules_accepted_at) VALUES ('account','账号昵称','account',?,?,'PBKDF2WithHmacSHA256',600000,1,1)",
                    new Object[]{repeat('0', 64), repeat('0', 32)});
            old.execSQL("INSERT INTO notes VALUES ('N','S','legacy',NULL,'空间碎碎念','原正文',123456,'VISIBLE')");
            old.execSQL("INSERT INTO note_images VALUES ('I','N','notes/original.jpg',0)");
            old.setVersion(3);
        }
        db = Room.databaseBuilder(context, AppDatabase.class, MIGRATION_DB).allowMainThreadQueries()
                .addMigrations(CrowdMigration.MIGRATION_3_4, PlanMigration.MIGRATION_4_5, AppDatabase.MIGRATION_5_6, PlanMigration.MIGRATION_6_7).build();
        assertEquals(1, db.dao().countNotes()); // Opens Room's actual current schema validator.
        assertEquals("原正文", db.dao().notes().get(0).body);
        assertEquals("notes/original.jpg", db.dao().noteImages().get(0).objectKey);
        assertEquals("原作者", db.dao().userById("legacy").displayName);
        assertEquals("account", db.dao().userById("account").username);
        assertEquals(repeat('0', 64), db.dao().userById("account").passwordHash);
        long now = System.currentTimeMillis();
        assertTrue(db.dao().currentCrowdReports(now - CrowdFreshness.TTL_MILLIS, now).isEmpty());
        expectFailure(() -> db.dao().insertCrowdReport(row("anonymous", "S", "legacy", "LOW", now - 1000)));
        db.dao().insertCrowdReport(row("new-feedback", "S", "account", "MEDIUM", now - 1000));
        assertEquals(1, db.dao().currentCrowdReports(now - CrowdFreshness.TTL_MILLIS, now).size());
    }

    @Test public void locationNotesFilterBeforeLimitAndSearchPercentAndUnderscoreLiterally() {
        Rows.User author = new Rows.User(); author.id = "note-author"; author.displayName = "纸条作者";
        db.dao().insertUser(author);
        Rows.Building cb = new Rows.Building(); cb.id = "CB"; cb.code = "CB";
        db.dao().insertBuildings(Collections.singletonList(cb));
        Rows.Floor cbFloor = new Rows.Floor(); cbFloor.id = "CB-F1"; cbFloor.buildingId = "CB"; cbFloor.code = "1F";
        Rows.Floor fbFloor = new Rows.Floor(); fbFloor.id = "FB-F2"; fbFloor.buildingId = "FB"; fbFloor.code = "2F";
        db.dao().insertFloors(Arrays.asList(cbFloor, fbFloor));
        Rows.Space cbSpace = new Rows.Space(); cbSpace.id = "CB-101"; cbSpace.floorId = cbFloor.id; cbSpace.code = cbSpace.id; cbSpace.name = cbSpace.id;
        Rows.Space fbUpstairs = new Rows.Space(); fbUpstairs.id = "FB-201"; fbUpstairs.floorId = fbFloor.id; fbUpstairs.code = fbUpstairs.id; fbUpstairs.name = fbUpstairs.id;
        db.dao().insertSpaces(Arrays.asList(cbSpace, fbUpstairs));
        long now = System.currentTimeMillis();
        List<Rows.Note> rows = new ArrayList<>();
        for (int i = 0; i < 120; i++) rows.add(note("other-" + i, cbSpace.id, "他楼纸条 " + i, now - i));
        rows.add(note("upstairs", fbUpstairs.id, "别的楼层", now - 500));
        rows.add(note("selected", "ROOM", "白板角落 50% 完好_安静", now - 10_000));
        rows.add(note("selected-newer", "PUBLIC", "普通自习建议", now - 9_000));
        db.dao().insertNotes(rows);
        List<Rows.Note> selected = db.dao().notesForLocation("FB", "1F", "", 100);
        assertEquals(2, selected.size()); assertEquals("selected-newer", selected.get(0).id);
        assertEquals("selected", selected.get(1).id);
        assertEquals("selected", db.dao().notesForLocation("FB", "1F", "room", 1).get(0).id);
        assertEquals("selected", db.dao().notesForLocation("FB", "1F", "完好", 1).get(0).id);
        assertEquals(1, db.dao().notesForLocation("FB", "1F", "%", 100).size());
        assertEquals(1, db.dao().notesForLocation("FB", "1F", "_", 100).size());
        assertEquals("selected", db.dao().notesForLocation("FB", "1F", "%", 100).get(0).id);
        assertTrue(db.dao().notesForLocation("FB", "1F", "完全没有这个内容", 100).isEmpty());
    }

    private List<Rows.CrowdReport> load() throws Exception {
        CountDownLatch ready = new CountDownLatch(1);
        AtomicReference<List<Rows.CrowdReport>> rows = new AtomicReference<>(); AtomicBoolean mainThread = new AtomicBoolean();
        store.load(value -> { rows.set(value); mainThread.set(Looper.myLooper() == Looper.getMainLooper()); ready.countDown(); });
        assertTrue(ready.await(10, TimeUnit.SECONDS)); assertTrue(mainThread.get()); return rows.get();
    }
    private Outcome report(String space, String level) throws Exception {
        CountDownLatch done = new CountDownLatch(1); Outcome outcome = new Outcome(); AtomicBoolean mainThread = new AtomicBoolean();
        store.report(space, level, new CrowdStore.Callback<Rows.CrowdReport>() {
            @Override public void onSuccess(Rows.CrowdReport value) { outcome.row = value; finish(); }
            @Override public void onError(String value) { outcome.error = value; finish(); }
            private void finish() { mainThread.set(Looper.myLooper() == Looper.getMainLooper()); done.countDown(); }
        });
        assertTrue(done.await(10, TimeUnit.SECONDS)); assertTrue(mainThread.get()); return outcome;
    }
    private static final class Outcome { Rows.CrowdReport row; String error; }
    private static Rows.User account(String id) {
        Rows.User user = new Rows.User(); user.id = id; user.username = id; user.displayName = id;
        user.passwordHash = repeat('0', 64); user.salt = repeat('0', 32); user.passwordAlgorithm = PasswordHasher.SHA256;
        user.passwordIterations = PasswordHasher.SHA256_ITERATIONS; user.createdAt = 1; user.rulesAcceptedAt = 1; return user;
    }
    private static Rows.CrowdReport row(String id, String space, String author, String level, long created) {
        Rows.CrowdReport report = new Rows.CrowdReport(); report.id = id; report.spaceId = space;
        report.authorId = author; report.level = level; report.createdAt = created; return report;
    }
    private static Rows.Note note(String id, String space, String body, long created) {
        Rows.Note note = new Rows.Note(); note.id = id; note.spaceId = space; note.authorId = "note-author";
        note.type = "空间碎碎念"; note.body = body; note.createdAt = created; note.status = "VISIBLE"; return note;
    }
    private static String repeat(char value, int count) { char[] chars = new char[count]; Arrays.fill(chars, value); return new String(chars); }
    private static void expectFailure(Runnable action) {
        try { action.run(); fail("Expected constraint rejection"); } catch (RuntimeException expected) { /* expected */ }
    }
}
