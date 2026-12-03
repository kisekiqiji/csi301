package com.xjtlu.campusspace.ui.booking;

import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.view.MenuItem;
import android.view.View;
import android.widget.GridLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.xjtlu.campusspace.ui.BaseActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.xjtlu.campusspace.R;
import com.xjtlu.campusspace.adapter.BookableVM;
import com.xjtlu.campusspace.adapter.NoteAdapter;
import com.xjtlu.campusspace.core.BookingSchedule;
import com.xjtlu.campusspace.core.StatusCalculator;
import com.xjtlu.campusspace.core.TimeProvider;
import com.xjtlu.campusspace.core.TimeText;
import com.xjtlu.campusspace.data.Repo;
import com.xjtlu.campusspace.data.FavoritesStore;
import com.xjtlu.campusspace.data.entity.Lecture;
import com.xjtlu.campusspace.data.entity.LibrarySeat;
import com.xjtlu.campusspace.data.entity.Note;
import com.xjtlu.campusspace.data.entity.Space;
import com.xjtlu.campusspace.data.store.Rows;
import com.xjtlu.campusspace.i18n.L10n;
import com.xjtlu.campusspace.ui.SpaceUi;
import com.xjtlu.campusspace.ui.home.RoomDetailActivity;
import com.xjtlu.campusspace.ui.widget.TimelineView;
import com.xjtlu.campusspace.util.UrlOpener;
import java.util.List;

/** Data-defined display modes: booking slots, seat grid, or classroom timeline. */
public class BookingDetailActivity extends BaseActivity {
    public static final String EXTRA_ID = "extra_id";
    public static final String EXTRA_GROUP_ID = "extra_group_id";
    public static final String EXTRA_TITLE = "extra_title";
    public static final String EXTRA_MODE = "extra_mode";
    public static final String EXTRA_BOOKING_URL = "extra_booking_url";
    private Repo repo;
    private Rows.BookingGroup group;
    private Rows.BookingResource resource;
    private String spaceId;
    private int dayOffset;
    private int queryMinute = -1;
    private LinearLayout slotsContainer;
    private GridLayout seatsGrid;
    private ChipGroup days;
    private TextView meta;
    private NoteAdapter notes;

    @Override protected void onCreate(@Nullable Bundle saved) {
        super.onCreate(saved);
        setContentView(R.layout.activity_booking_detail);
        repo = Repo.get(this);
        dayOffset = saved == null ? getIntent().getIntExtra(RoomDetailActivity.EXTRA_DAY_OFFSET, 0) : saved.getInt("day_offset", 0);
        queryMinute = saved == null ? getIntent().getIntExtra(RoomDetailActivity.EXTRA_QUERY_MINUTE, -1) : saved.getInt("query_minute", -1);
        ((MaterialToolbar)findViewById(R.id.toolbar)).setNavigationOnClickListener(v -> finish());
        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        toolbar.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == R.id.action_favorite) {
                toggleFavorite(item);
                return true;
            }
            return false;
        });
        updateFavoriteIcon();
        meta = findViewById(R.id.tv_meta);
        slotsContainer = findViewById(R.id.container_slots);
        seatsGrid = findViewById(R.id.grid_seats);
        days = findViewById(R.id.chips_day);
        RecyclerView rv = findViewById(R.id.rv_notes);
        rv.setLayoutManager(new LinearLayoutManager(this));
        notes = new NoteAdapter(true); rv.setAdapter(notes);
        findViewById(R.id.btn_note).setOnClickListener(v -> {
            if (spaceId != null) SpaceUi.publish(this, spaceId, null);
        });
        meta.setText(L10n.s(R.string.booking_detail_loading));
        findViewById(R.id.btn_reserve).setEnabled(false);
        load();
    }

    private void load() {
        repo.ensureLoaded(() -> {
            if (isFinishing() || isDestroyed()) return;
            if (!repo.isLoaded()) {
                String error = repo.getLoadError();
                meta.setText(L10n.s(R.string.booking_detail_load_failed, error == null ? "" : error));
                meta.setOnClickListener(v -> load()); return;
            }
            meta.setOnClickListener(null);
            resource = repo.resourceOf(getIntent().getStringExtra(EXTRA_ID));
            String groupId = getIntent().getStringExtra(EXTRA_GROUP_ID);
            group = repo.groupOf(groupId != null ? groupId : resource == null ? null : resource.groupId);
            if (group == null) { meta.setText(L10n.s(R.string.booking_detail_group_missing)); return; }
            if (resource == null) {
                List<Rows.BookingResource> resources = repo.bookingResources(group.id);
                if (!resources.isEmpty()) resource = resources.get(0);
            }
            spaceId = resource == null ? null : resource.spaceId;
            Space space = repo.spaceOf(spaceId);
            if (SpaceUi.usesLocationDetail(space)) {
                SpaceUi.open(this, space);
                finish();
                return;
            }
            View guide = findViewById(R.id.facility_location_guide_card);
            if (space != null && Space.TYPE_BOOKABLE_DISCUSSION_AREA.equals(space.type)) {
                SpaceUi.bindLocationGuide(guide, space.building, space.floorCode, SpaceUi.locationPoint(space), true);
                guide.setVisibility(View.VISIBLE);
            } else {
                guide.setVisibility(View.GONE);
            }
            updateFavoriteIcon();
            String title = BookableVM.MODE_SEATS.equals(group.displayMode) ? group.label
                    : resource == null ? group.label : resource.label;
            ((MaterialToolbar)findViewById(R.id.toolbar)).setTitle(title);
            ((TextView)findViewById(R.id.tv_title)).setText(title);
            MaterialButton reserve = findViewById(R.id.btn_reserve);
            String url = resource == null ? null : repo.bookingUrlForResource(resource.id);
            boolean configured = configuredUrl(url);
            reserve.setEnabled(configured);
            reserve.setText(configured ? L10n.s(R.string.booking_reserve)
                    : L10n.s(R.string.booking_reserve_unconfigured));
            reserve.setOnClickListener(v -> UrlOpener.open(this, url));
            findViewById(R.id.btn_note).setEnabled(spaceId != null && repo.spaceOf(spaceId) != null);
            buildDays(); render();
        });
    }

    private void toggleFavorite(MenuItem item) {
        if (spaceId == null) return;
        boolean favorite = FavoritesStore.get(this).toggle(spaceId);
        item.setIcon(favorite ? R.drawable.ic_star_filled : R.drawable.ic_star);
        item.setTitle(favorite ? L10n.s(R.string.booking_unfavorite) : L10n.s(R.string.booking_favorite));
        Toast.makeText(this, favorite ? L10n.s(R.string.booking_favorited) : L10n.s(R.string.booking_unfavorited),
                Toast.LENGTH_SHORT).show();
    }

    private void updateFavoriteIcon() {
        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        if (toolbar == null || toolbar.getMenu() == null) return;
        MenuItem item = toolbar.getMenu().findItem(R.id.action_favorite);
        if (item == null) return;
        item.setVisible(spaceId != null);
        boolean favorite = spaceId != null && FavoritesStore.get(this).isFavorite(spaceId);
        item.setIcon(favorite ? R.drawable.ic_star_filled : R.drawable.ic_star);
        item.setTitle(favorite ? L10n.s(R.string.booking_unfavorite) : L10n.s(R.string.booking_favorite));
    }

    private boolean configuredUrl(String url) {
        if (url == null || url.trim().isEmpty()) return false;
        Uri uri = Uri.parse(url);
        if (!"https".equals(uri.getScheme()) && !"http".equals(uri.getScheme())) return false;
        String host = uri.getHost();
        if (host == null) return false;
        return !("www.xjtlu.edu.cn".equals(host) && (uri.getPath() == null || uri.getPath().isEmpty() || "/".equals(uri.getPath())));
    }

    @Override protected void onResume() { super.onResume(); if (group != null) load(); }
    @Override protected void onSaveInstanceState(@NonNull Bundle out) {
        out.putInt("day_offset", dayOffset); out.putInt("query_minute", queryMinute); super.onSaveInstanceState(out);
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
        Space space = repo.spaceOf(spaceId);
        String location = space != null && space.hasCapacityRange() ? SpaceUi.subtitle(space) : group.label;
        meta.setText(L10n.s(R.string.booking_detail_meta, location, TimeProvider.dayLabel(dayOffset)));
        boolean isSeats = BookableVM.MODE_SEATS.equals(group.displayMode);
        seatsGrid.setVisibility(isSeats ? View.VISIBLE : View.GONE);
        slotsContainer.setVisibility(isSeats ? View.GONE : View.VISIBLE);
        findViewById(R.id.tv_legend).setVisibility(isSeats ? View.VISIBLE : View.GONE);
        if (isSeats) renderSeats();
        else if (BookableVM.MODE_TIMELINE.equals(group.displayMode)) renderTimeline();
        else renderBookingTimeline();
        if (spaceId != null) repo.notesOf(Note.T_SPACE, spaceId, rows -> {
            if (!isFinishing() && !isDestroyed()) notes.setItems(rows);
        });
    }
    private void renderBookingTimeline() {
        slotsContainer.removeAllViews();
        if (resource == null) { message(L10n.s(R.string.booking_no_resource)); return; }
        BookingSchedule schedule = BookingSchedule.of(repo.slotsOf(resource.id, dayOffset));
        showTimelineHours();
        showLongest(schedule);
        TimelineView timeline = new TimelineView(this);
        timeline.setBookingSchedule(schedule);
        addTimeline(timeline);
        message(L10n.s(R.string.booking_slot_timeline_legend));
    }

    private void showTimelineHours() {
        message(L10n.s(R.string.booking_slot_timeline_header, TimeText.hhmm(BookingSchedule.OPEN_MINUTE),
                TimeText.hhmm(BookingSchedule.CLOSE_MINUTE)));
    }

    private void showLongest(BookingSchedule schedule) {
        BookingSchedule.Range longest = schedule.longestFreeAfter(BookingSchedule.OPEN_MINUTE);
        if (schedule.ranges.isEmpty()) message(L10n.s(R.string.booking_no_slots_day));
        else if (longest == null) message(L10n.s(R.string.booking_no_free_slots_day));
        else message(L10n.s(R.string.booking_longest_free, TimeText.hhmm(longest.startMin),
                TimeText.hhmm(longest.endMin), TimeText.duration(longest.duration())));
    }
    private void renderTimeline() {
        slotsContainer.removeAllViews();
        if (spaceId == null || repo.spaceOf(spaceId) == null) { message(L10n.s(R.string.booking_no_space_link)); return; }
        com.google.android.material.button.MaterialButton plans = new com.google.android.material.button.MaterialButton(this);
        plans.setText(L10n.s(R.string.booking_room_plans));
        plans.setOnClickListener(this::openRoomPlans);
        slotsContainer.addView(plans);
        List<Lecture> lectures = repo.lecturesOn(spaceId, dayOffset);
        if (dayOffset == 0 || queryMinute >= 0) {
            int minute = queryMinute >= 0 && queryMinute < 1440 ? queryMinute : TimeProvider.minuteOfDay();
            StatusCalculator.State state = StatusCalculator.of(lectures, minute);
            if (queryMinute >= 0) message(L10n.s(R.string.booking_query_time,
                    TimeProvider.dayLabel(dayOffset), TimeText.hhmm(minute)));
            message(state == StatusCalculator.State.IN_CLASS ? L10n.s(R.string.booking_timetable_msg_in_class)
                    : state == StatusCalculator.State.SOON ? L10n.s(R.string.booking_timetable_msg_soon)
                    : L10n.s(R.string.booking_timetable_msg_free));
        } else if (lectures.isEmpty()) {
            message(L10n.s(R.string.room_status_all_day_free, TimeProvider.dayLabel(dayOffset)));
        } else message(L10n.s(R.string.booking_lecture_count, TimeProvider.dayLabel(dayOffset), lectures.size()));
        TimelineView timeline = new TimelineView(this);
        timeline.setLectures(lectures);
        timeline.setBookingHours();
        showTimelineHours();
        showLongest(BookingSchedule.fromTimetable(lectures));
        addTimeline(timeline);
        message(L10n.s(R.string.booking_timeline_legend));
    }

    private void addTimeline(TimelineView timeline) {
        timeline.setShowNowLine(dayOffset == 0);
        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.addView(timeline, new HorizontalScrollView.LayoutParams(dp(780), dp(60)));
        slotsContainer.addView(scroll);
    }

    private void openRoomPlans(View ignored) {
        if (spaceId == null) return;
        android.content.Intent intent = new android.content.Intent(this, RoomDetailActivity.class);
        intent.putExtra(RoomDetailActivity.EXTRA_SPACE_ID, spaceId);
        intent.putExtra(RoomDetailActivity.EXTRA_DAY_OFFSET, dayOffset);
        intent.putExtra(RoomDetailActivity.EXTRA_QUERY_MINUTE, queryMinute);
        startActivity(intent);
    }
    private void message(String text) {
        TextView view = new TextView(this); view.setText(text); view.setTextColor(0xFF6B7280);
        view.setTextSize(13); view.setPadding(dp(14), dp(12), dp(14), dp(12));
        slotsContainer.addView(view);
    }
    private void renderSeats() {
        seatsGrid.removeAllViews();
        List<LibrarySeat> seats = repo.seatsOfGroup(group.id, dayOffset);
        if (seats.isEmpty()) {
            seatsGrid.setColumnCount(1);
            TextView empty = new TextView(this); empty.setText(L10n.s(R.string.booking_seats_empty));
            empty.setPadding(dp(14), dp(16), dp(14), dp(16)); seatsGrid.addView(empty); return;
        }
        int minRow = Integer.MAX_VALUE, maxRow = Integer.MIN_VALUE;
        int minCol = Integer.MAX_VALUE, maxCol = Integer.MIN_VALUE;
        for (LibrarySeat seat : seats) {
            minRow = Math.min(minRow, seat.row); maxRow = Math.max(maxRow, seat.row);
            minCol = Math.min(minCol, seat.col); maxCol = Math.max(maxCol, seat.col);
        }
        seatsGrid.setColumnCount(maxCol - minCol + 1);
        seatsGrid.setRowCount(maxRow - minRow + 1);
        for (LibrarySeat seat : seats) {
            TextView cell = new TextView(this);
            String no = seat.seatNo == null ? seat.id : seat.seatNo;
            cell.setText(no.length() > 3 ? no.substring(no.length() - 3) : no);
            cell.setGravity(android.view.Gravity.CENTER); cell.setTextSize(10); cell.setTextColor(0xFFFFFFFF);
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams(GridLayout.spec(seat.row - minRow),
                    GridLayout.spec(seat.col - minCol, 1f));
            lp.width = 0; lp.height = dp(40); lp.setMargins(dp(3), dp(3), dp(3), dp(3)); cell.setLayoutParams(lp);
            GradientDrawable bg = new GradientDrawable(); bg.setCornerRadius(dp(6)); bg.setColor(seatColor(seat.status));
            cell.setBackground(bg);
            String description = L10n.s(R.string.booking_seat_description, no,
                    seatLabel(seat.status), TimeProvider.dayLabel(dayOffset));
            cell.setContentDescription(description);
            cell.setOnClickListener(v -> Toast.makeText(this, description, Toast.LENGTH_SHORT).show());
            seatsGrid.addView(cell);
        }
    }
    private String seatLabel(String status) {
        if (LibrarySeat.AVAILABLE.equals(status)) return L10n.s(R.string.booking_seat_available);
        if (LibrarySeat.PART_FREE.equals(status)) return L10n.s(R.string.booking_seat_part_free);
        if (LibrarySeat.RESERVED.equals(status)) return L10n.s(R.string.booking_seat_reserved);
        if (LibrarySeat.UNAVAILABLE.equals(status)) return L10n.s(R.string.booking_seat_unavailable);
        return L10n.s(R.string.booking_seat_unknown);
    }
    private int seatColor(String status) {
        if (LibrarySeat.AVAILABLE.equals(status)) return 0xFF4CAF50;
        if (LibrarySeat.PART_FREE.equals(status)) return 0xFF8BC34A;
        if (LibrarySeat.RESERVED.equals(status)) return 0xFFBE8B00;
        if (LibrarySeat.UNAVAILABLE.equals(status)) return 0xFF9E9E9E;
        return 0xFF596579;
    }
    private int dp(int value) { return (int)(value * getResources().getDisplayMetrics().density); }
}
