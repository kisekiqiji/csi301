package com.xjtlu.campusspace.data;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import com.xjtlu.campusspace.data.store.Rows;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.LongSupplier;

/** Local-only observations; they are never official occupancy or booking states. */
public final class CrowdStore {
    public interface Callback<T> {
        void onSuccess(T value);
        void onError(String message);
    }

    public static final long TTL_MILLIS = CrowdFreshness.TTL_MILLIS;
    private static volatile CrowdStore instance;
    private final AppDatabase db;
    private final LocalAuth auth;
    private final LongSupplier clock;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());

    private CrowdStore(Context context) {
        this(AppDatabase.get(context), LocalAuth.get(context), System::currentTimeMillis);
    }

    CrowdStore(AppDatabase db, LocalAuth auth, LongSupplier clock) {
        this.db = db;
        this.auth = auth;
        this.clock = clock;
    }

    public static CrowdStore get(Context context) {
        if (instance == null) {
            synchronized (CrowdStore.class) {
                if (instance == null) instance = new CrowdStore(context.getApplicationContext());
            }
        }
        return instance;
    }

    /** Guest browsing is allowed. Empty means there is no currently valid local observation. */
    public void load(Repo.Callback<List<Rows.CrowdReport>> callback) {
        io.execute(() -> {
            List<Rows.CrowdReport> result = new ArrayList<>();
            try {
                long now = clock.getAsLong();
                long earliest = now > TTL_MILLIS ? now - TTL_MILLIS : 0;
                for (Rows.CrowdReport report : db.dao().currentCrowdReports(earliest, now)) {
                    if (CrowdFreshness.isFresh(report.createdAt, now) && CrowdFreshness.isValidLevel(report.level)) {
                        result.add(copy(report));
                    }
                }
            } catch (RuntimeException unavailable) { result.clear(); }
            List<Rows.CrowdReport> ready = result;
            main.post(() -> { if (callback != null) callback.onResult(ready); });
        });
    }

    /** No author or timestamp is accepted from the caller. A second report updates the same row. */
    public void report(String spaceId, String level, Callback<Rows.CrowdReport> callback) {
        auth.ensureLoaded(() -> {
            Rows.User requested = auth.currentUser();
            if (requested == null) { fail(callback, "请先登录后再上报现场人数"); return; }
            String expectedAuthor = requested.id;
            io.execute(() -> {
                try {
                    Rows.CrowdReport saved = db.runInTransaction((Callable<Rows.CrowdReport>) () -> {
                        Rows.User author = auth.authenticatedUserForWrite();
                        if (author == null || !expectedAuthor.equals(author.id)) {
                            throw new IllegalArgumentException("登录状态已变化，请重新上报");
                        }
                        if (!CrowdFreshness.isValidLevel(level)) throw new IllegalArgumentException("请选择人少、适中或较多");
                        if (spaceId == null || db.dao().spaceById(spaceId) == null) {
                            throw new IllegalArgumentException("请选择一个有效空间");
                        }
                        Rows.CrowdReport previous = db.dao().crowdReportOf(author.id, spaceId);
                        Rows.CrowdReport row = new Rows.CrowdReport();
                        row.id = previous == null ? "CROWD-" + UUID.randomUUID() : previous.id;
                        row.spaceId = spaceId;
                        row.authorId = author.id;
                        row.level = level;
                        row.createdAt = clock.getAsLong();
                        if (row.createdAt <= 0) throw new IllegalStateException("设备时间无效");
                        if (previous == null) db.dao().insertCrowdReport(row);
                        else if (db.dao().updateCrowdReport(row) != 1) throw new IllegalStateException("Report was removed");
                        Rows.User current = auth.currentUser();
                        if (current == null || !expectedAuthor.equals(current.id)) {
                            throw new IllegalArgumentException("登录状态已变化，请重新上报");
                        }
                        return row;
                    });
                    main.post(() -> { if (callback != null) callback.onSuccess(copy(saved)); });
                } catch (IllegalArgumentException invalid) {
                    fail(callback, invalid.getMessage());
                } catch (RuntimeException unavailable) {
                    fail(callback, "现场反馈保存失败，请重试");
                }
            });
        });
    }

    private <T> void fail(Callback<T> callback, String message) {
        main.post(() -> { if (callback != null) callback.onError(message); });
    }

    private static Rows.CrowdReport copy(Rows.CrowdReport report) {
        Rows.CrowdReport row = new Rows.CrowdReport();
        row.id = report.id; row.spaceId = report.spaceId; row.authorId = report.authorId;
        row.level = report.level; row.createdAt = report.createdAt;
        return row;
    }

    void closeForTests() { io.shutdownNow(); }
}
