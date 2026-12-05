package com.xjtlu.campusspace.ui.cb;

import android.app.DatePickerDialog;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.xjtlu.campusspace.R;
import com.xjtlu.campusspace.core.BookingSchedule;
import com.xjtlu.campusspace.core.TimeProvider;
import com.xjtlu.campusspace.core.TimeText;
import com.xjtlu.campusspace.data.cb.CbBooking;
import com.xjtlu.campusspace.data.cb.CbFloor;
import com.xjtlu.campusspace.data.cb.CbSeat;
import com.xjtlu.campusspace.data.cb.CbSeatCatalog;
import com.xjtlu.campusspace.data.cb.CbSeatStatus;
import com.xjtlu.campusspace.data.entity.LibrarySeat;
import com.xjtlu.campusspace.i18n.L10n;
import com.xjtlu.campusspace.ui.BaseActivity;
import com.xjtlu.campusspace.ui.widget.TimeWheelDialog;
import com.xjtlu.campusspace.util.UrlOpener;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/**
 * CB 座位页面：按楼层查看可缩放平面图、点击座位、查看所选时段可用情况。
 * 状态为演示数据（见 {@link CbSeatStatus}），不根据底图颜色推断实时状态。
 */
public class CbSeatActivity extends BaseActivity {

    private static final int COLOR_AVAILABLE = 0xFF0E9F6E;
    private static final int COLOR_PART_FREE = 0xFFE5A000;
    private static final int COLOR_UNAVAILABLE = 0xFFE05252;
    private static final int COLOR_UNKNOWN = 0xFF9AA1AE;

    private CbSeatCatalog catalog;
    private CbFloor currentFloor;
    private int dayOffset = 0;
    private int startMin = BookingSchedule.OPEN_MINUTE;
    private int endMin = BookingSchedule.OPEN_MINUTE + 60;
    private String selectedId;

    private FloorPlanView floorPlan;
    private ChipGroup floorChips;
    private MaterialButton btnDate, btnStart, btnEnd, btnReset;
    private TextView statsText, demoNote;
    private LinearLayout legendRow;

    @Override
    protected void onCreate(@Nullable Bundle saved) {
        super.onCreate(saved);
        setContentView(R.layout.activity_cb_seat);

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        toolbar.setNavigationOnClickListener(v -> finish());

        floorChips = findViewById(R.id.floorChips);
        btnDate = findViewById(R.id.btnDate);
        btnStart = findViewById(R.id.btnStart);
        btnEnd = findViewById(R.id.btnEnd);
        btnReset = findViewById(R.id.btnReset);
        statsText = findViewById(R.id.statsText);
        demoNote = findViewById(R.id.demoNote);
        legendRow = findViewById(R.id.legendRow);
        floorPlan = findViewById(R.id.floorPlan);

        catalog = CbSeatCatalog.get(this);

        if (saved != null) {
            dayOffset = saved.getInt("dayOffset", 0);
            startMin = saved.getInt("startMin", startMin);
            endMin = saved.getInt("endMin", endMin);
            selectedId = saved.getString("selectedId");
        } else {
            initDefaultTime();
        }

        buildFloorChips();
        buildLegend();
        wireControls();

        List<CbFloor> floors = catalog.floors();
        currentFloor = floors.isEmpty() ? null : floors.get(0);
        if (currentFloor != null) {
            int idx = floors.indexOf(currentFloor);
            if (saved != null) idx = saved.getInt("floorIdx", idx);
            selectFloor(idx, false);
        }
        refreshHeader();
        refreshMap();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("dayOffset", dayOffset);
        out.putInt("startMin", startMin);
        out.putInt("endMin", endMin);
        out.putString("selectedId", selectedId);
        List<CbFloor> floors = catalog.floors();
        out.putInt("floorIdx", floors.indexOf(currentFloor));
    }

    private void initDefaultTime() {
        int now = TimeProvider.minuteOfDay();
        int aligned = ((now + BookingSchedule.SLOT_MINUTES - 1) / BookingSchedule.SLOT_MINUTES)
                * BookingSchedule.SLOT_MINUTES;
        startMin = Math.max(BookingSchedule.OPEN_MINUTE, Math.min(aligned, BookingSchedule.CLOSE_MINUTE - 60));
        if (startMin < BookingSchedule.OPEN_MINUTE) startMin = BookingSchedule.OPEN_MINUTE;
        endMin = Math.min(BookingSchedule.CLOSE_MINUTE, startMin + 60);
    }

    private void buildFloorChips() {
        floorChips.removeAllViews();
        for (int i = 0; i < catalog.floors().size(); i++) {
            CbFloor f = catalog.floors().get(i);
            Chip chip = new Chip(this);
            chip.setText(f.label);
            chip.setCheckable(true);
            chip.setClickable(true);
            final int idx = i;
            chip.setOnClickListener(v -> selectFloor(idx, true));
            floorChips.addView(chip);
        }
    }

    private void buildLegend() {
        legendRow.removeAllViews();
        addLegend(COLOR_AVAILABLE, L10n.s(R.string.cb_available));
        addLegend(COLOR_PART_FREE, L10n.s(R.string.cb_part_free));
        addLegend(COLOR_UNAVAILABLE, L10n.s(R.string.cb_unavailable));
        addLegend(COLOR_UNKNOWN, L10n.s(R.string.cb_unknown));
    }

    private void addLegend(int color, String text) {
        LinearLayout item = new LinearLayout(this);
        item.setOrientation(LinearLayout.HORIZONTAL);
        item.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        ip.setMarginEnd(dp(16));
        item.setLayoutParams(ip);

        View dot = new View(this);
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(color);
        dot.setBackground(d);
        int s = dp(10);
        LinearLayout.LayoutParams dp1 = new LinearLayout.LayoutParams(s, s);
        dp1.gravity = Gravity.CENTER_VERTICAL;
        dp1.setMarginEnd(dp(5));
        dot.setLayoutParams(dp1);

        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(0xFF111827);
        tv.setTextSize(11);

        item.addView(dot);
        item.addView(tv);
        legendRow.addView(item);
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    private void wireControls() {
        btnReset.setOnClickListener(v -> floorPlan.resetTransform());
        btnDate.setOnClickListener(v -> pickDate());
        btnStart.setOnClickListener(v -> TimeWheelDialog.builder(this, R.string.cb_start, startMin, m -> {
            startMin = m;
            clampEnd();
            refreshHeader();
            refreshMap();
        }).show());
        btnEnd.setOnClickListener(v -> TimeWheelDialog.builder(this, R.string.cb_end, endMin, m -> {
            endMin = m;
            clampEnd();
            refreshHeader();
            refreshMap();
        }).show());
        floorPlan.setOnSeatClickListener(new FloorPlanView.OnSeatClickListener() {
            @Override
            public void onSeatClick(String seatId) {
                selectedId = seatId;
                refreshMap();
                CbSeat seat = findSeat(seatId);
                if (seat != null) showDetail(seat);
            }

            @Override
            public void onEmptyClick() {
                if (selectedId != null) {
                    selectedId = null;
                    refreshMap();
                }
            }
        });
    }

    private void clampEnd() {
        if (endMin <= startMin) {
            endMin = Math.min(BookingSchedule.CLOSE_MINUTE, startMin + BookingSchedule.SLOT_MINUTES);
            Toast.makeText(this, L10n.s(R.string.cb_time_invalid), Toast.LENGTH_SHORT).show();
        }
        if (endMin > BookingSchedule.CLOSE_MINUTE) endMin = BookingSchedule.CLOSE_MINUTE;
        if (startMin < BookingSchedule.OPEN_MINUTE) startMin = BookingSchedule.OPEN_MINUTE;
    }

    private void pickDate() {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(TimeProvider.now() + (long) dayOffset * 24L * 3600L * 1000L);
        int y = c.get(Calendar.YEAR), m = c.get(Calendar.MONTH), d = c.get(Calendar.DAY_OF_MONTH);
        new DatePickerDialog(this, (view, year, month, dayOfMonth) -> {
            Calendar sel = Calendar.getInstance();
            sel.set(year, month, dayOfMonth, 0, 0, 0);
            sel.set(Calendar.MILLISECOND, 0);
            Calendar today = Calendar.getInstance();
            today.setTimeInMillis(TimeProvider.now());
            today.set(Calendar.HOUR_OF_DAY, 0);
            today.set(Calendar.MINUTE, 0);
            today.set(Calendar.SECOND, 0);
            today.set(Calendar.MILLISECOND, 0);
            long diff = (sel.getTimeInMillis() - today.getTimeInMillis()) / (24L * 3600L * 1000L);
            dayOffset = (int) diff;
            selectedId = null;
            refreshHeader();
            refreshMap();
        }, y, m, d).show();
    }

    private void selectFloor(int idx, boolean refresh) {
        List<CbFloor> floors = catalog.floors();
        if (idx < 0 || idx >= floors.size()) return;
        currentFloor = floors.get(idx);
        if (floorChips.getChildCount() > idx) {
            Chip chip = (Chip) floorChips.getChildAt(idx);
            chip.setChecked(true);
        }
        selectedId = null;
        loadFloorMap(currentFloor);
        if (refresh) refreshMap();
    }

    private void loadFloorMap(CbFloor f) {
        Bitmap bmp = null;
        try (InputStream is = getAssets().open("cb_maps/" + f.asset)) {
            bmp = BitmapFactory.decodeStream(is);
        } catch (Exception ignored) {
        }
        floorPlan.setBitmap(bmp);
    }

    private void refreshHeader() {
        btnDate.setText(dateLabel(dayOffset));
        btnStart.setText(TimeText.hhmm(startMin));
        btnEnd.setText(TimeText.hhmm(endMin));
        demoNote.setText(L10n.s(R.string.cb_demo_note));
    }

    private String dateLabel(int off) {
        String day = TimeProvider.dayLabel(off);
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(TimeProvider.now() + (long) off * 24L * 3600L * 1000L);
        String md = String.format("%02d-%02d", c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH));
        return (day == null ? "" : day + " ") + md;
    }

    private void refreshMap() {
        if (currentFloor == null) {
            statsText.setText("");
            floorPlan.setMarkers(new ArrayList<>());
            return;
        }
        long dm = CbSeatStatus.dayMillis(dayOffset);
        List<CbSeat> seats = catalog.seats(currentFloor);
        int[] stats = CbSeatStatus.floorStats(seats, dm, startMin, endMin);
        List<FloorPlanView.SeatMarker> markers = new ArrayList<>(seats.size());
        for (CbSeat s : seats) {
            String st = CbSeatStatus.statusFor(s.id, dm, startMin, endMin);
            FloorPlanView.SeatMarker m = new FloorPlanView.SeatMarker(s.id, s.nx, s.ny);
            m.color = colorForStatus(st);
            m.selected = s.id.equals(selectedId);
            markers.add(m);
        }
        floorPlan.setMarkers(markers);
        int total = seats.size();
        String txt = L10n.s(R.string.cb_stats, stats[0], total);
        if (stats[3] > 0) txt += L10n.s(R.string.cb_stats_unknown, stats[3]);
        statsText.setText(txt);
    }

    private int colorForStatus(String status) {
        if (LibrarySeat.AVAILABLE.equals(status)) return COLOR_AVAILABLE;
        if (LibrarySeat.PART_FREE.equals(status)) return COLOR_PART_FREE;
        if (LibrarySeat.UNAVAILABLE.equals(status)) return COLOR_UNAVAILABLE;
        return COLOR_UNKNOWN;
    }

    private int statusLabelRes(String status) {
        if (LibrarySeat.AVAILABLE.equals(status)) return R.string.cb_available;
        if (LibrarySeat.PART_FREE.equals(status)) return R.string.cb_part_free;
        if (LibrarySeat.UNAVAILABLE.equals(status)) return R.string.cb_unavailable;
        return R.string.cb_unknown;
    }

    private CbSeat findSeat(String id) {
        for (CbSeat s : catalog.seats(currentFloor)) {
            if (s.id.equals(id)) return s;
        }
        return null;
    }

    private void showDetail(CbSeat seat) {
        BottomSheetDialog dlg = new BottomSheetDialog(this);
        View v = LayoutInflater.from(this).inflate(R.layout.dialog_cb_seat_detail, null);
        long dm = CbSeatStatus.dayMillis(dayOffset);
        String status = CbSeatStatus.statusFor(seat.id, dm, startMin, endMin);

        ((TextView) v.findViewById(R.id.seatId)).setText(seat.id);
        ((TextView) v.findViewById(R.id.floorText)).setText(seat.floor.label);
        ((TextView) v.findViewById(R.id.dateText)).setText(dateLabel(dayOffset));
        ((TextView) v.findViewById(R.id.timeText)).setText(
                TimeText.hhmm(startMin) + " – " + TimeText.hhmm(endMin));

        View statusDot = v.findViewById(R.id.statusDot);
        GradientDrawable sd = new GradientDrawable();
        sd.setShape(GradientDrawable.OVAL);
        sd.setColor(colorForStatus(status));
        statusDot.setBackground(sd);
        ((TextView) v.findViewById(R.id.statusText)).setText(L10n.s(statusLabelRes(status)));

        LinearLayout freeContainer = v.findViewById(R.id.freeSlotsContainer);
        freeContainer.removeAllViews();
        List<int[]> free = CbSeatStatus.freeRanges(seat.id, dm);
        if (free.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText(L10n.s(R.string.cb_no_free_slots));
            empty.setTextColor(0xFF9AA1AE);
            empty.setTextSize(12);
            freeContainer.addView(empty);
        } else {
            for (int[] r : free) {
                TextView tv = new TextView(this);
                tv.setText(TimeText.hhmm(r[0]) + " – " + TimeText.hhmm(r[1]));
                tv.setTextColor(0xFF111827);
                tv.setTextSize(13);
                tv.setPadding(0, dp(2), 0, dp(2));
                freeContainer.addView(tv);
            }
        }

        TextView source = v.findViewById(R.id.sourceText);
        source.setText(L10n.s(R.string.cb_source) + ": " + L10n.s(R.string.cb_source_value)
                + "  ·  " + L10n.s(R.string.cb_valid_range) + ": " + L10n.s(R.string.cb_valid_range_value)
                + "  ·  " + L10n.s(R.string.cb_map_yellow_note));

        MaterialButton bookingBtn = v.findViewById(R.id.bookingBtn);
        if (CbBooking.isConfigured()) {
            bookingBtn.setText(L10n.s(R.string.cb_go_official));
        } else {
            bookingBtn.setText(L10n.s(R.string.cb_booking_not_configured));
        }
        bookingBtn.setOnClickListener(b -> {
            if (LibrarySeat.UNKNOWN.equals(status)) {
                Toast.makeText(this, L10n.s(R.string.cb_unknown_cannot_book), Toast.LENGTH_SHORT).show();
                return;
            }
            if (CbBooking.isConfigured()) {
                UrlOpener.open(this, CbBooking.OFFICIAL_URL);
            } else {
                Toast.makeText(this, L10n.s(R.string.cb_booking_not_configured), Toast.LENGTH_SHORT).show();
            }
        });

        dlg.setContentView(v);
        dlg.show();
    }
}
