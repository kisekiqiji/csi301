package com.xjtlu.campusspace.data;

import com.xjtlu.campusspace.R;
import com.xjtlu.campusspace.i18n.L10n;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import com.xjtlu.campusspace.core.ClassroomSearch;
import com.xjtlu.campusspace.core.PlanningIntervals;
import com.xjtlu.campusspace.core.PlanRecurrence;
import com.xjtlu.campusspace.core.TimeProvider;
import com.xjtlu.campusspace.data.entity.Space;
import com.xjtlu.campusspace.data.store.Rows;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Comparator;
import java.util.List;
import java.util.TimeZone;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.LongSupplier;

/** Local personal schedules and anonymous study intentions, never official reservations. */
public final class PlanStore {
    public interface Callback<T> {
        void onSuccess(T value);
        void onError(String message);
    }

    private static final TimeZone CAMPUS_ZONE = TimeZone.getTimeZone("Asia/Shanghai");
    private static volatile PlanStore instance;
    private final AppDatabase db;
    private final LocalAuth auth;
    private final Repo repo;
    private final LongSupplier clock;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());

    private PlanStore(Context context) {
        this(AppDatabase.get(context), LocalAuth.get(context), Repo.get(context), System::currentTimeMillis);
    }

    // Isolated stores let Android tests verify authorization without touching the app's user data.
    PlanStore(AppDatabase db, LocalAuth auth, Repo repo, LongSupplier clock) {
        this.db = db; this.auth = auth; this.repo = repo; this.clock = clock;
    }

    public static PlanStore get(Context context) {
        if (instance == null) {
            synchronized (PlanStore.class) {
                if (instance == null) instance = new PlanStore(context.getApplicationContext());
            }
        }
        return instance;
    }

    public void loadMine(long from, long until, Callback<List<Rows.PlannedActivity>> callback) {
        final String actorAtCall = currentOwnerId();
        auth.ensureLoaded(() -> {
            Rows.User requested = auth.currentUser();
            if (requested == null) { fail(callback, L10n.s(R.string.data_plan_sign_in_list)); return; }
            if (actorAtCall != null && !actorAtCall.equals(requested.id)) { fail(callback, L10n.s(R.string.data_plan_session_changed)); return; }
            String owner = requested.id;
            io.execute(() -> {
                try {
                    validateQuery(from, until);
                    requireOwner(owner);
                    List<Rows.PlannedActivity> ready = new ArrayList<>();
                    for (Rows.PlannedActivity row : db.dao().plansOfOwner(owner, from, until)) {
                        ready.addAll(PlanRecurrence.occurrences(row, from, until));
                    }
                    ready.sort(Comparator.comparingLong((Rows.PlannedActivity row) -> row.startsAt)
                            .thenComparingLong(row -> row.endsAt).thenComparing(row -> row.id));
                    successForOwner(callback, owner, ready);
                } catch (IllegalArgumentException invalid) { fail(callback, invalid.getMessage()); }
                catch (RuntimeException unavailable) { fail(callback, L10n.s(R.string.data_plan_read_failed)); }
            });
        });
    }

    /** Deliberately omits titles, private locations and profile information from this guest read. */
    public void loadStudyPlans(long from, long until, Callback<List<Rows.PlannedActivity>> callback) {
        io.execute(() -> {
            try {
                validateQuery(from, until);
                List<Rows.PlannedActivity> ready = new ArrayList<>();
                for (Rows.PlannedActivity row : db.dao().studyPlans(from, until)) {
                    Rows.PlannedActivity anonymous = new Rows.PlannedActivity();
                    anonymous.id = row.id; anonymous.ownerId = row.ownerId; anonymous.spaceId = row.spaceId;
                    anonymous.kind = "STUDY"; anonymous.startsAt = row.startsAt; anonymous.endsAt = row.endsAt;
                    ready.add(anonymous);
                }
                main.post(() -> { if (callback != null) callback.onSuccess(ready); });
            } catch (IllegalArgumentException invalid) { fail(callback, invalid.getMessage()); }
            catch (RuntimeException unavailable) { fail(callback, L10n.s(R.string.data_plan_count_failed)); }
        });
    }

    /** Captures editable fields now; author and audit times are always assigned by the store. */
    public void save(Rows.PlannedActivity draft, Callback<Rows.PlannedActivity> callback) {
        final Rows.PlannedActivity captured = draft == null ? null : draft.copy();
        final String actorAtCall = currentOwnerId();
        auth.ensureLoaded(() -> {
            Rows.User requested = auth.currentUser();
            if (requested == null) { fail(callback, L10n.s(R.string.data_plan_sign_in_plan)); return; }
            if (actorAtCall != null && !actorAtCall.equals(requested.id)) { fail(callback, L10n.s(R.string.data_plan_session_changed)); return; }
            String owner = requested.id;
            Runnable write = () -> io.execute(() -> saveOnWorker(captured, owner, callback));
            if (captured != null && "STUDY".equals(captured.kind) && !blank(captured.spaceId) && repo != null)
                repo.ensureLoaded(write);
            else write.run();
        });
    }

    private void saveOnWorker(Rows.PlannedActivity draft, String owner, Callback<Rows.PlannedActivity> callback) {
        try {
            Rows.PlannedActivity saved = db.runInTransaction((Callable<Rows.PlannedActivity>) () -> {
                requireOwner(owner);
                Rows.PlannedActivity row = validatedDraft(draft);
                Rows.PlannedActivity original = blank(row.id) ? null : db.dao().planById(row.id);
                if (!blank(row.id) && (original == null || !owner.equals(original.ownerId)))
                    throw new IllegalArgumentException(L10n.s(R.string.data_plan_not_owner));
                long until = row.repeatWeeks == 0 ? row.endsAt
                        : row.repeatUntil == 0 ? Long.MAX_VALUE : row.repeatUntil;
                for (Rows.PlannedActivity existing : db.dao().plansOfOwner(owner, row.startsAt, until)) {
                    if (!existing.id.equals(row.id) && PlanRecurrence.overlaps(row, existing))
                        throw new IllegalArgumentException(L10n.s(R.string.data_plan_conflict));
                }
                if ("STUDY".equals(row.kind) && row.spaceId != null) validateStudyRoom(row);
                else if (row.spaceId != null && db.dao().spaceById(row.spaceId) == null)
                    throw new IllegalArgumentException(L10n.s(R.string.data_plan_room_unavailable));
                long now = clock.getAsLong();
                if (now <= 0 || (original != null && now < original.createdAt))
                    throw new IllegalArgumentException(L10n.s(R.string.data_plan_time_invalid));
                row.ownerId = owner; row.createdAt = original == null ? now : original.createdAt; row.updatedAt = now;
                if (original == null) { row.id = "PLAN-" + UUID.randomUUID(); db.dao().insertPlan(row); }
                else if (db.dao().updatePlan(row) != 1) throw new IllegalStateException("Plan no longer exists");
                requireOwner(owner);
                return row.copy();
            });
            successForOwner(callback, owner, saved);
        } catch (IllegalArgumentException invalid) { fail(callback, invalid.getMessage()); }
        catch (RuntimeException unavailable) { fail(callback, L10n.s(R.string.data_plan_save_failed)); }
    }

    public void delete(String id, Callback<Void> callback) {
        final String actorAtCall = currentOwnerId();
        auth.ensureLoaded(() -> {
            Rows.User requested = auth.currentUser();
            if (requested == null) { fail(callback, L10n.s(R.string.data_plan_sign_in_edit)); return; }
            if (actorAtCall != null && !actorAtCall.equals(requested.id)) { fail(callback, L10n.s(R.string.data_plan_session_changed)); return; }
            String owner = requested.id;
            io.execute(() -> {
                try {
                    db.runInTransaction(() -> {
                        requireOwner(owner);
                        if (blank(id) || db.dao().deletePlan(id, owner) != 1)
                            throw new IllegalArgumentException(L10n.s(R.string.data_plan_cancel_not_owner));
                        requireOwner(owner);
                    });
                    successForOwner(callback, owner, null);
                } catch (IllegalArgumentException invalid) { fail(callback, invalid.getMessage()); }
                catch (RuntimeException unavailable) { fail(callback, L10n.s(R.string.data_plan_cancel_failed)); }
            });
        });
    }

    private Rows.PlannedActivity validatedDraft(Rows.PlannedActivity draft) {
        if (draft == null) throw new IllegalArgumentException(L10n.s(R.string.data_plan_content_required));
        Rows.PlannedActivity row = draft.copy();
        row.id = value(row.id).trim(); row.title = value(row.title).trim();
        row.locationText = value(row.locationText).trim(); row.spaceId = blank(row.spaceId) ? null : row.spaceId.trim();
        if (!"CLASS".equals(row.kind) && !"STUDY".equals(row.kind)) throw new IllegalArgumentException(L10n.s(R.string.data_plan_kind_invalid));
        if (row.title.isEmpty() || row.title.length() > 120) throw new IllegalArgumentException(L10n.s(R.string.data_plan_title_rule));
        if (row.locationText.length() > 200) throw new IllegalArgumentException(L10n.s(R.string.data_plan_location_rule));
        if (row.startsAt <= 0 || row.endsAt <= row.startsAt) throw new IllegalArgumentException(L10n.s(R.string.data_plan_end_before_start));
        if (row.endsAt > ClassroomSearch.dayStart(row.startsAt, 1)) throw new IllegalArgumentException(L10n.s(R.string.data_plan_cross_day));
        if ("STUDY".equals(row.kind)) {
            row.courseType = ""; row.repeatWeeks = 0; row.repeatUntil = 0;
            if (row.spaceId == null) row.locationText = "待选教室";
        } else {
            row.courseType = value(row.courseType);
            if (!row.courseType.isEmpty() && !PlanRecurrence.COURSE_TYPES.contains(row.courseType))
                throw new IllegalArgumentException(L10n.s(R.string.data_plan_kind_invalid));
            if (row.repeatWeeks < 0 || row.repeatWeeks > 2)
                throw new IllegalArgumentException(L10n.s(R.string.data_plan_repeat_unavailable));
            if (row.repeatWeeks == 0) row.repeatUntil = 0;
            if (row.repeatUntil != 0 && (row.repeatUntil <= row.startsAt
                    || row.repeatUntil != ClassroomSearch.dayStart(row.repeatUntil, 0)))
                throw new IllegalArgumentException(L10n.s(R.string.planner_error_repeat_end));
        }
        row.seriesStartsAt = 0;
        return row;
    }

    private void validateStudyRoom(Rows.PlannedActivity row) {
        Rows.Space stored = db.dao().spaceById(row.spaceId);
        if (stored == null || !("CLASSROOM".equals(stored.type) || "DISCUSSION_AREA".equals(stored.subType)))
            throw new IllegalArgumentException(L10n.s(R.string.data_plan_study_space_required));
        if (repo == null || !repo.isLoaded()) throw new IllegalArgumentException(L10n.s(R.string.data_plan_timetable_unavailable));
        long anchorNow = TimeProvider.now();
        int day = ClassroomSearch.dayOffset(row.startsAt, anchorNow);
        long dayStart = ClassroomSearch.dayStart(row.startsAt, 0), nextDay = ClassroomSearch.dayStart(row.startsAt, 1);
        if (ClassroomSearch.dayStart(TimeProvider.now(), day) != dayStart)
            throw new IllegalArgumentException(L10n.s(R.string.data_plan_date_changed));
        int startMinute = minute(row.startsAt), endMinute = row.endsAt == nextDay ? 1440 : minute(row.endsAt);
        // Exact milliseconds matter too: do not allow a rounded minute to mask an overlap.
        if (row.startsAt != dayStart + startMinute * 60_000L || row.endsAt != dayStart + endMinute * 60_000L)
            throw new IllegalArgumentException(L10n.s(R.string.data_plan_minute_precision));
        if (!PlanningIntervals.isStudyWindowFree(repo.lecturesOn(row.spaceId, day), startMinute, endMinute))
            throw new IllegalArgumentException(L10n.s(R.string.data_plan_room_busy));
        if (ClassroomSearch.dayStart(TimeProvider.now(), day) != dayStart)
            throw new IllegalArgumentException(L10n.s(R.string.data_plan_date_changed));
        Space display = repo.spaceOf(row.spaceId);
        row.locationText = display == null ? stored.name : display.name;
    }

    private void requireOwner(String owner) {
        Rows.User current = auth.authenticatedUserForWrite();
        if (current == null || !owner.equals(current.id)) throw new IllegalArgumentException(L10n.s(R.string.data_plan_session_changed));
    }

    private String currentOwnerId() {
        Rows.User user = auth.currentUser();
        return user == null ? null : user.id;
    }

    private <T> void successForOwner(Callback<T> callback, String owner, T value) {
        main.post(() -> {
            Rows.User current = auth.currentUser();
            if (callback == null) return;
            if (current == null || !owner.equals(current.id)) callback.onError(L10n.s(R.string.data_plan_session_changed));
            else callback.onSuccess(value);
        });
    }

    private <T> void fail(Callback<T> callback, String message) {
        main.post(() -> { if (callback != null) callback.onError(message); });
    }

    private static void validateQuery(long from, long until) {
        if (from <= 0 || until <= from) throw new IllegalArgumentException(L10n.s(R.string.data_plan_range_invalid));
    }
    private static int minute(long timestamp) {
        Calendar c = Calendar.getInstance(CAMPUS_ZONE); c.setTimeInMillis(timestamp);
        return c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE);
    }
    private static boolean blank(String text) { return text == null || text.trim().isEmpty(); }
    private static String value(String text) { return text == null ? "" : text; }
    void closeForTests() { io.shutdownNow(); }
}
