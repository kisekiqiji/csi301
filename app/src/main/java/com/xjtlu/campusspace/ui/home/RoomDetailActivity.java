package com.xjtlu.campusspace.ui.home;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.content.Intent;
import android.view.MenuItem;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.xjtlu.campusspace.R;
import com.xjtlu.campusspace.adapter.NoteAdapter;
import com.xjtlu.campusspace.core.StatusCalculator;
import com.xjtlu.campusspace.core.TimeProvider;
import com.xjtlu.campusspace.core.TimeText;
import com.xjtlu.campusspace.data.FavoritesStore;
import com.xjtlu.campusspace.data.CrowdStore;
import com.xjtlu.campusspace.data.LocalAuth;
import com.xjtlu.campusspace.data.Repo;
import com.xjtlu.campusspace.data.store.Rows;
import com.xjtlu.campusspace.data.entity.Lecture;
import com.xjtlu.campusspace.data.entity.Note;
import com.xjtlu.campusspace.data.entity.Space;
import com.xjtlu.campusspace.ui.SpaceUi;
import com.xjtlu.campusspace.ui.account.AccountActivity;
import com.xjtlu.campusspace.ui.widget.TimelineView;
import java.util.List;

public class RoomDetailActivity extends AppCompatActivity {
    public static final String EXTRA_SPACE_ID = "space_id";
    public static final String EXTRA_DAY_OFFSET = "day_offset";
    public static final String EXTRA_QUERY_MINUTE = "query_minute";
    private Repo repo;
    private Space space;
    private int dayOffset;
    private int queryMinute = -1;
    private TimelineView timeline;
    private TextView status;
    private ChipGroup days;
    private NoteAdapter notes;
    private final Handler refreshHandler = new Handler(Looper.getMainLooper());
    private boolean foreground, reporting;
    private final Runnable crowdTicker = this::onCrowdTick;

    @Override protected void onCreate(@Nullable Bundle saved) {
        super.onCreate(saved);
        setContentView(R.layout.activity_room_detail);
        dayOffset = saved == null ? getIntent().getIntExtra(EXTRA_DAY_OFFSET, 0) : saved.getInt("day_offset", 0);
        queryMinute = saved == null ? getIntent().getIntExtra(EXTRA_QUERY_MINUTE, -1) : saved.getInt(EXTRA_QUERY_MINUTE, -1);
        repo = Repo.get(this);
        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        toolbar.setNavigationOnClickListener(v -> finish());
        toolbar.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == R.id.action_favorite) {
                toggleFavorite(item);
                return true;
            }
            return false;
        });
        updateFavoriteIcon();
        timeline = findViewById(R.id.timeline);
        status = findViewById(R.id.tv_status);
        days = findViewById(R.id.chips_day);
        RecyclerView rv = findViewById(R.id.rv_notes);
        rv.setLayoutManager(new LinearLayoutManager(this));
        notes = new NoteAdapter(true); rv.setAdapter(notes);
        findViewById(R.id.tv_input).setOnClickListener(v -> publish());
        findViewById(R.id.tv_send).setOnClickListener(v -> publish());
        findViewById(R.id.btn_crowd_low).setTag("LOW");
        findViewById(R.id.btn_crowd_medium).setTag("MEDIUM");
        findViewById(R.id.btn_crowd_high).setTag("HIGH");
        for (int id : new int[]{R.id.btn_crowd_low, R.id.btn_crowd_medium, R.id.btn_crowd_high})
            findViewById(id).setOnClickListener(this::reportCrowd);
        findViewById(R.id.btn_crowd_now).setOnClickListener(this::showNowForCrowd);
        status.setText("正在加载空间数据…");
        load();
    }

    private void load() {
        repo.ensureLoaded(() -> {
            if (isFinishing() || isDestroyed()) return;
            if (!repo.isLoaded()) {
                status.setText("空间数据加载失败，点击重试\n" + repo.getLoadError());
                status.setOnClickListener(v -> load()); return;
            }
            status.setOnClickListener(null);
            space = repo.spaceOf(getIntent().getStringExtra(EXTRA_SPACE_ID));
            updateFavoriteIcon();
            if (space == null) { status.setText("找不到这个空间，请返回列表重选"); return; }
            ((MaterialToolbar)findViewById(R.id.toolbar)).setTitle(space.name);
            ((TextView)findViewById(R.id.tv_title)).setText(space.name);
            ((TextView)findViewById(R.id.tv_meta)).setText(SpaceUi.subtitle(space) + "\n" + repo.dataLabel());
            ChipGroup facilities = findViewById(R.id.chips_fac);
            facilities.removeAllViews();
            for (String label : space.facilityList()) {
                Chip chip = new Chip(this); chip.setText(label); chip.setClickable(false);
                facilities.addView(chip);
            }
            buildDays(); render();
        });
    }

    @Override protected void onResume() {
        super.onResume(); foreground = true;
        if (space != null) load();
        refreshHandler.postDelayed(crowdTicker, 60_000L);
    }
    @Override protected void onPause() {
        foreground = false; refreshHandler.removeCallbacks(crowdTicker); super.onPause();
    }
    @Override protected void onSaveInstanceState(@androidx.annotation.NonNull Bundle out) {
        out.putInt("day_offset", dayOffset); out.putInt(EXTRA_QUERY_MINUTE, queryMinute); super.onSaveInstanceState(out);
    }
    private void publish() { if (space != null) SpaceUi.publish(this, space.id, null); }

    private void toggleFavorite(MenuItem item) {
        if (space == null) return;
        boolean favorite = FavoritesStore.get(this).toggle(space.id);
        item.setIcon(favorite ? R.drawable.ic_star_filled : R.drawable.ic_star);
        item.setTitle(favorite ? "取消收藏" : "收藏");
        Toast.makeText(this, favorite ? "已收藏 " + space.name : "已取消收藏 " + space.name,
                Toast.LENGTH_SHORT).show();
    }

    private void updateFavoriteIcon() {
        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        if (toolbar == null || toolbar.getMenu() == null) return;
        MenuItem item = toolbar.getMenu().findItem(R.id.action_favorite);
        if (item == null) return;
        item.setVisible(space != null);
        boolean favorite = space != null && FavoritesStore.get(this).isFavorite(space.id);
        item.setIcon(favorite ? R.drawable.ic_star_filled : R.drawable.ic_star);
        item.setTitle(favorite ? "取消收藏" : "收藏");
    }

    private void buildDays() {
        days.removeAllViews();
        java.util.LinkedHashSet<Integer> offsets = new java.util.LinkedHashSet<>();
        for (int off : new int[]{-1, 0, 1, 2}) offsets.add(off);
        offsets.add(dayOffset);
        for (int off : offsets) {
            Chip chip = new Chip(this); chip.setText(TimeProvider.dayLabel(off));
            chip.setCheckable(true); chip.setChecked(off == dayOffset);
            chip.setOnClickListener(v -> { dayOffset = off; buildDays(); render(); });
            days.addView(chip);
        }
    }

    private void render() {
        boolean known = repo.hasSchedule(space.id, dayOffset);
        List<Lecture> lectures = repo.lecturesOn(space.id, dayOffset);
        timeline.setLectures(lectures); timeline.setDataKnown(known); timeline.setShowNowLine(dayOffset == 0);
        if (!known) status.setText(TimeProvider.dayLabel(dayOffset) + "暂无有效课表，状态未知");
        else if (queryMinute >= 0 && queryMinute < 1440) {
            StatusCalculator.State selected = StatusCalculator.of(lectures, queryMinute);
            status.setText(TimeProvider.dayLabel(dayOffset) + " " + TimeText.hhmm(queryMinute) + " · "
                    + (selected == StatusCalculator.State.IN_CLASS ? "有课" : selected == StatusCalculator.State.SOON ? "课表空档，30 分钟内有课" : "课表空档")
                    + " · 当天共 " + lectures.size() + " 节课");
        }
        else if (dayOffset != 0) status.setText(TimeProvider.dayLabel(dayOffset) + "共 " + lectures.size() + " 节课 · 仅反映课表安排");
        else {
            int now = TimeProvider.minuteOfDay();
            StatusCalculator.State state = StatusCalculator.of(lectures, now);
            Integer end = StatusCalculator.currentEndMin(lectures, now);
            Lecture next = StatusCalculator.nextLecture(lectures, now);
            if (state == StatusCalculator.State.IN_CLASS && end != null)
                status.setText("上课中，" + TimeText.hhmm(end) + " 下课（还有 " + (end - now) + " 分钟）");
            else if (next != null) status.setText((state == StatusCalculator.State.SOON ? "即将上课" : "当前为课表空档")
                    + " · " + TimeText.hhmm(next.startMin) + " " + next.course);
            else status.setText("今天余下时间未排课 · 请以现场使用情况为准");
        }
        repo.notesOf(Note.T_SPACE, space.id, rows -> {
            if (!isFinishing() && !isDestroyed()) notes.setItems(rows);
        });
        refreshCrowd();
    }

    private boolean showingNow() { return dayOffset == 0 && queryMinute < 0 && !TimeProvider.isFake(); }

    private void onCrowdTick() {
        if (!foreground) return;
        if (space != null) load();
        refreshHandler.postDelayed(crowdTicker, 60_000L);
    }

    private void showNowForCrowd(View ignored) {
        dayOffset = 0; queryMinute = -1; buildDays(); render();
    }

    private void refreshCrowd() {
        TextView text = findViewById(R.id.tv_crowd_status);
        boolean now = showingNow();
        findViewById(R.id.crowd_actions).setVisibility(now ? View.VISIBLE : View.GONE);
        findViewById(R.id.btn_crowd_now).setVisibility(!now && !TimeProvider.isFake() ? View.VISIBLE : View.GONE);
        if (!now) {
            text.setText(TimeProvider.isFake() ? "演示时间不显示真实现场反馈" : "所选时间的现场人数未知；当前反馈不能预测未来人数");
            return;
        }
        final String requestedSpace = space.id;
        CrowdStore.get(this).load(rows -> {
            if (!foreground || space == null || !requestedSpace.equals(space.id) || !showingNow()) return;
            Rows.CrowdReport latest = null;
            long realNow = System.currentTimeMillis();
            for (Rows.CrowdReport row : rows) {
                long age = realNow - row.createdAt;
                if (requestedSpace.equals(row.spaceId) && age >= 0 && age < CrowdStore.TTL_MILLIS
                        && (latest == null || row.createdAt > latest.createdAt)) latest = row;
            }
            if (latest == null) text.setText("现场人数未知 · 暂无 30 分钟内的本机反馈");
            else {
                long minutes = Math.max(0, (realNow - latest.createdAt) / 60_000L);
                String label = "LOW".equals(latest.level) ? "人少" : "MEDIUM".equals(latest.level) ? "适中" : "较拥挤";
                text.setText("本机反馈：" + label + " · " + (minutes == 0 ? "刚刚" : minutes + " 分钟前"));
            }
            refreshHandler.removeCallbacks(crowdTicker);
            long untilExpiry = latest == null ? 60_000L : latest.createdAt + CrowdStore.TTL_MILLIS - System.currentTimeMillis();
            refreshHandler.postDelayed(crowdTicker, Math.max(1L, Math.min(60_000L, untilExpiry)));
        });
    }

    private void reportCrowd(View button) {
        if (reporting || space == null || !showingNow()) return;
        LocalAuth.get(this).ensureLoaded(() -> {
            if (!foreground || space == null || !showingNow() || reporting) return;
            if (LocalAuth.get(this).currentUser() == null) {
                Toast.makeText(this, "登录本机账号后，可反馈当前现场人数", Toast.LENGTH_SHORT).show();
                startActivity(new Intent(this, AccountActivity.class));
                return;
            }
            setReporting(true);
            CrowdStore.get(this).report(space.id, (String) button.getTag(), new CrowdStore.Callback<Rows.CrowdReport>() {
                @Override public void onSuccess(Rows.CrowdReport value) {
                    if (isFinishing() || isDestroyed()) return;
                    setReporting(false); refreshCrowd();
                    Toast.makeText(RoomDetailActivity.this, "已保存本机反馈，30 分钟后自动失效", Toast.LENGTH_SHORT).show();
                }
                @Override public void onError(String message) {
                    if (isFinishing() || isDestroyed()) return;
                    setReporting(false);
                    Toast.makeText(RoomDetailActivity.this, message, Toast.LENGTH_SHORT).show();
                }
            });
        });
    }

    private void setReporting(boolean value) {
        reporting = value;
        for (int id : new int[]{R.id.btn_crowd_low, R.id.btn_crowd_medium, R.id.btn_crowd_high})
            findViewById(id).setEnabled(!value);
    }
}
