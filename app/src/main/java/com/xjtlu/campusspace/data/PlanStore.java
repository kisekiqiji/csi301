package com.xjtlu.campusspace.data;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import com.xjtlu.campusspace.core.ClassroomSearch;
import com.xjtlu.campusspace.core.PlanningIntervals;
import com.xjtlu.campusspace.core.TimeProvider;
import com.xjtlu.campusspace.data.entity.Space;
import com.xjtlu.campusspace.data.store.Rows;
import java.util.ArrayList;
import java.util.Calendar;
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
            if (requested == null) { fail(callback, "请先登录本机账号查看我的时间表"); return; }
            if (actorAtCall != null && !actorAtCall.equals(requested.id)) { fail(callback, "登录状态已变化，请重新操作"); return; }
            String owner = requested.id;
            io.execute(() -> {
                try {
                    validateQuery(from, until);
                    requireOwner(owner);
                    List<Rows.PlannedActivity> ready = new ArrayList<>();
                    for (Rows.PlannedActivity row : db.dao().plansOfOwner(owner, from, until)) ready.add(copy(row));
                    successForOwner(callback, owner, ready);
                } catch (IllegalArgumentException invalid) { fail(callback, invalid.getMessage()); }
                catch (RuntimeException unavailable) { fail(callback, "时间表读取失败，请重试"); }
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
            catch (RuntimeException unavailable) { fail(callback, "自习计划人数读取失败，请重试"); }
        });
    }

    /** Captures editable fields now; author and audit times are always assigned by the store. */
    public void save(Rows.PlannedActivity draft, Callback<Rows.PlannedActivity> callback) {
        final Rows.PlannedActivity captured = draft == null ? null : copy(draft);
        final String actorAtCall = currentOwnerId();
        auth.ensureLoaded(() -> {
            Rows.User requested = auth.currentUser();
            if (requested == null) { fail(callback, "请先登录本机账号规划时间"); return; }
            if (actorAtCall != null && !actorAtCall.equals(requested.id)) { fail(callback, "登录状态已变化，请重新操作"); return; }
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
                    throw new IllegalArgumentException("只能修改当前账号自己的计划");
                if (db.dao().conflictingPlans(owner, row.id, row.startsAt, row.endsAt) > 0)
                    throw new IllegalArgumentException("与已有上课或自习计划时间冲突，请调整时间");
                if ("STUDY".equals(row.kind) && row.spaceId != null) validateStudyRoom(row);
                else if (row.spaceId != null && db.dao().spaceById(row.spaceId) == null)
                    throw new IllegalArgumentException("所选教室已不可用，请重新选择");
                long now = clock.getAsLong();
                if (now <= 0 || (original != null && now < original.createdAt))
                    throw new IllegalArgumentException("设备时间无效，请检查时间设置");
                row.ownerId = owner; row.createdAt = original == null ? now : original.createdAt; row.updatedAt = now;
                if (original == null) { row.id = "PLAN-" + UUID.randomUUID(); db.dao().insertPlan(row); }
                else if (db.dao().updatePlan(row) != 1) throw new IllegalStateException("Plan no longer exists");
                requireOwner(owner);
                return copy(row);
            });
            successForOwner(callback, owner, saved);
        } catch (IllegalArgumentException invalid) { fail(callback, invalid.getMessage()); }
        catch (RuntimeException unavailable) { fail(callback, "计划保存失败，请重试"); }
    }

    public void delete(String id, Callback<Void> callback) {
        final String actorAtCall = currentOwnerId();
        auth.ensureLoaded(() -> {
            Rows.User requested = auth.currentUser();
            if (requested == null) { fail(callback, "请先登录本机账号修改时间表"); return; }
            if (actorAtCall != null && !actorAtCall.equals(requested.id)) { fail(callback, "登录状态已变化，请重新操作"); return; }
            String owner = requested.id;
            io.execute(() -> {
                try {
                    db.runInTransaction(() -> {
                        requireOwner(owner);
                        if (blank(id) || db.dao().deletePlan(id, owner) != 1)
                            throw new IllegalArgumentException("只能取消当前账号自己的计划");
                        requireOwner(owner);
                    });
                    successForOwner(callback, owner, null);
                } catch (IllegalArgumentException invalid) { fail(callback, invalid.getMessage()); }
                catch (RuntimeException unavailable) { fail(callback, "计划取消失败，请重试"); }
            });
        });
    }

    private Rows.PlannedActivity validatedDraft(Rows.PlannedActivity draft) {
        if (draft == null) throw new IllegalArgumentException("请填写计划内容");
        Rows.PlannedActivity row = copy(draft);
        row.id = value(row.id).trim(); row.title = value(row.title).trim();
        row.locationText = value(row.locationText).trim(); row.spaceId = blank(row.spaceId) ? null : row.spaceId.trim();
        if (!"CLASS".equals(row.kind) && !"STUDY".equals(row.kind)) throw new IllegalArgumentException("请选择上课或自习");
        if (row.title.isEmpty() || row.title.length() > 120) throw new IllegalArgumentException("计划名称需要1至120个字");
        if (row.locationText.length() > 200) throw new IllegalArgumentException("地点最多200个字");
        if (row.startsAt <= 0 || row.endsAt <= row.startsAt) throw new IllegalArgumentException("结束时间必须晚于开始时间");
        if (row.endsAt > ClassroomSearch.dayStart(row.startsAt, 1)) throw new IllegalArgumentException("请将跨日计划拆分到两天，结束时间可选当天24:00");
        if ("STUDY".equals(row.kind) && row.spaceId == null) row.locationText = "待选教室";
        return row;
    }

    private void validateStudyRoom(Rows.PlannedActivity row) {
        Rows.Space stored = db.dao().spaceById(row.spaceId);
        if (stored == null || !("CLASSROOM".equals(stored.type) || "DISCUSSION_AREA".equals(stored.subType)))
            throw new IllegalArgumentException("自习计划请选择一个有效教室，或先设为待选教室");
        if (repo == null || !repo.isLoaded()) throw new IllegalArgumentException("课表暂不可用，可先保存为待选教室");
        long anchorNow = TimeProvider.now();
        int day = ClassroomSearch.dayOffset(row.startsAt, anchorNow);
        long dayStart = ClassroomSearch.dayStart(row.startsAt, 0), nextDay = ClassroomSearch.dayStart(row.startsAt, 1);
        if (ClassroomSearch.dayStart(TimeProvider.now(), day) != dayStart)
            throw new IllegalArgumentException("查询日期已变化，请重新保存计划");
        if (!repo.hasSchedule(row.spaceId, day)) throw new IllegalArgumentException("该日期暂无有效课表，可先保存为待选教室");
        int startMinute = minute(row.startsAt), endMinute = row.endsAt == nextDay ? 1440 : minute(row.endsAt);
        // Exact milliseconds matter too: do not allow a rounded minute to mask an overlap.
        if (row.startsAt != dayStart + startMinute * 60_000L || row.endsAt != dayStart + endMinute * 60_000L)
            throw new IllegalArgumentException("计划时间请精确到分钟");
        if (!PlanningIntervals.isStudyWindowFree(repo.lecturesOn(row.spaceId, day), startMinute, endMinute, true))
            throw new IllegalArgumentException("所选教室在这段时间有课，请换时间或教室");
        if (ClassroomSearch.dayStart(TimeProvider.now(), day) != dayStart || !repo.hasSchedule(row.spaceId, day))
            throw new IllegalArgumentException("查询日期或课表有效性已变化，请重新保存计划");
        Space display = repo.spaceOf(row.spaceId);
        row.locationText = display == null ? stored.name : display.name;
    }

    private void requireOwner(String owner) {
        Rows.User current = auth.authenticatedUserForWrite();
        if (current == null || !owner.equals(current.id)) throw new IllegalArgumentException("登录状态已变化，请重新操作");
    }

    private String currentOwnerId() {
        Rows.User user = auth.currentUser();
        return user == null ? null : user.id;
    }

    private <T> void successForOwner(Callback<T> callback, String owner, T value) {
        main.post(() -> {
            Rows.User current = auth.currentUser();
            if (callback == null) return;
            if (current == null || !owner.equals(current.id)) callback.onError("登录状态已变化，请重新操作");
            else callback.onSuccess(value);
        });
    }

    private <T> void fail(Callback<T> callback, String message) {
        main.post(() -> { if (callback != null) callback.onError(message); });
    }

    private static void validateQuery(long from, long until) {
        if (from <= 0 || until <= from) throw new IllegalArgumentException("请选择有效日期和时间段");
    }
    private static int minute(long timestamp) {
        Calendar c = Calendar.getInstance(CAMPUS_ZONE); c.setTimeInMillis(timestamp);
        return c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE);
    }
    private static boolean blank(String text) { return text == null || text.trim().isEmpty(); }
    private static String value(String text) { return text == null ? "" : text; }
    private static Rows.PlannedActivity copy(Rows.PlannedActivity row) {
        Rows.PlannedActivity copy = new Rows.PlannedActivity();
        copy.id = row.id; copy.ownerId = row.ownerId; copy.spaceId = row.spaceId; copy.kind = row.kind;
        copy.title = row.title; copy.locationText = row.locationText; copy.startsAt = row.startsAt;
        copy.endsAt = row.endsAt; copy.createdAt = row.createdAt; copy.updatedAt = row.updatedAt;
        return copy;
    }
    void closeForTests() { io.shutdownNow(); }
}
