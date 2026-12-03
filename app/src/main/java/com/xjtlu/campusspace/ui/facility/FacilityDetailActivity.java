package com.xjtlu.campusspace.ui.facility;

import android.os.Bundle;
import android.view.View;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.TextView;
import androidx.recyclerview.widget.ConcatAdapter;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.appbar.MaterialToolbar;
import com.xjtlu.campusspace.R;
import com.xjtlu.campusspace.adapter.NoteAdapter;
import com.xjtlu.campusspace.adapter.SingleViewAdapter;
import com.xjtlu.campusspace.data.Repo;
import com.xjtlu.campusspace.data.entity.Facility;
import com.xjtlu.campusspace.data.entity.Note;
import com.xjtlu.campusspace.data.entity.Space;
import com.xjtlu.campusspace.i18n.L10n;
import com.xjtlu.campusspace.ui.BaseActivity;
import com.xjtlu.campusspace.ui.SpaceUi;

public final class FacilityDetailActivity extends BaseActivity {
    public static final String EXTRA_EQUIPMENT_ID = "extra_equipment_id";
    public static final String EXTRA_SPACE_ID = "extra_public_space_id";

    private Repo repo;
    private String equipmentId;
    private String spaceId;
    private RecyclerView list;
    private View header;
    private TextView status;
    private NoteAdapter notes;
    private int loadRequest;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_facility_detail);
        repo = Repo.get(this);
        equipmentId = getIntent().getStringExtra(EXTRA_EQUIPMENT_ID);
        spaceId = getIntent().getStringExtra(EXTRA_SPACE_ID);
        MaterialToolbar toolbar = findViewById(R.id.facility_detail_toolbar);
        if (equipmentId == null) toolbar.setTitle(R.string.facility_space_details_title);
        toolbar.setNavigationOnClickListener(view -> finish());
        status = findViewById(R.id.facility_detail_status);
        if (equipmentId == null) status.setText(R.string.facility_space_loading);
        list = findViewById(R.id.facility_detail_list);
        list.setLayoutManager(new LinearLayoutManager(this));
        header = getLayoutInflater().inflate(R.layout.facility_detail_header, list, false);
        notes = new NoteAdapter(true);
        list.setAdapter(new ConcatAdapter(new SingleViewAdapter(header), notes));
    }

    @Override protected void onResume() {
        super.onResume();
        loadDetails();
    }

    private void loadDetails() {
        int request = ++loadRequest;
        repo.ensureLoaded(() -> {
            if (!active(request)) return;
            if (equipmentId != null) {
                Facility equipment = repo.isLoaded() ? repo.facilityOf(equipmentId) : null;
                if (equipment == null) {
                    showUnavailable(R.string.facility_unavailable);
                    return;
                }
                showEquipment(equipment);
                loadNotes(request, Note.T_FACILITY, equipment.id);
            } else {
                Space space = repo.isLoaded() ? repo.spaceOf(spaceId) : null;
                if (!SpaceUi.usesLocationDetail(space)) {
                    showUnavailable(R.string.facility_space_unavailable);
                    return;
                }
                showSpace(space);
                loadNotes(request, Note.T_SPACE, space.id);
            }
        });
    }

    private void showUnavailable(int message) {
        list.setVisibility(View.GONE);
        status.setVisibility(View.VISIBLE);
        status.setText(message);
        status.setOnClickListener(repo.isLoaded() ? null : view -> loadDetails());
    }

    private void loadNotes(int request, String type, String id) {
        repo.notesOf(type, id, rows -> {
            if (!active(request)) return;
            notes.setItems(rows);
            header.findViewById(R.id.facility_notes_empty).setVisibility(rows.isEmpty() ? View.VISIBLE : View.GONE);
        });
    }

    private boolean active(int request) {
        return request == loadRequest && !isFinishing() && !isDestroyed();
    }

    private void showEquipment(Facility equipment) {
        boolean printer = Facility.TYPE_PRINTER.equals(equipment.type);
        String type = L10n.s(printer ? R.string.facility_type_printer : R.string.facility_type_drinking);
        String title = equipment.name.isEmpty() ? type : equipment.name;
        showLocation(title, equipment.building, equipment.floorCode, equipment.locationOnFloor(),
                printer ? R.drawable.ic_facility_printer : R.drawable.ic_facility_drinking, false);
        header.findViewById(R.id.facility_publish_note).setOnClickListener(view ->
                SpaceUi.publish(this, equipment.spaceId, equipment.id));
    }

    private void showSpace(Space space) {
        boolean rest = "PUBLIC_REST".equals(space.type);
        String point = SpaceUi.locationPoint(space);
        String floor = space.floorCode;
        if (space.tableSeating != null) {
            if (floor.isEmpty()) floor = L10n.s(R.string.facility_no_floor_data);
            int pointVisibility = point.isEmpty() ? View.GONE : View.VISIBLE;
            header.findViewById(R.id.facility_guide_point_step).setVisibility(pointVisibility);
            header.findViewById(R.id.facility_guide_point_arrow).setVisibility(pointVisibility);
            showTables(space.tableSeating);
        }
        showLocation(space.name, space.building, floor, point,
                rest ? R.drawable.ic_facility_rest : R.drawable.ic_facility_open_seating, true);
        ((TextView) header.findViewById(R.id.facility_notes_title)).setText(R.string.room_notes_title);
        header.findViewById(R.id.facility_publish_note).setOnClickListener(view -> SpaceUi.publish(this, space.id, null));
    }

    private void showTables(Space.TableSeating seating) {
        header.findViewById(R.id.facility_table_section).setVisibility(View.VISIBLE);
        showText(R.id.facility_table_capacity, L10n.s(R.string.facility_seats_per_table, seating.seatsPerTable));
        GridLayout grid = header.findViewById(R.id.facility_table_grid);
        if (grid.getChildCount() == seating.tableCount) return;
        grid.removeAllViews();
        int columns = grid.getColumnCount();
        for (int index = 0; index < seating.tableCount; index++) {
            TextView number = (TextView) getLayoutInflater().inflate(R.layout.item_facility_table_number, grid, false);
            number.setText(L10n.s(R.string.facility_table_number, index + 1));
            GridLayout.LayoutParams params = (GridLayout.LayoutParams) number.getLayoutParams();
            params.rowSpec = GridLayout.spec(index / columns);
            params.columnSpec = GridLayout.spec(index % columns, GridLayout.FILL, 1f);
            grid.addView(number);
        }
    }

    private void showLocation(String title, String building, String floor, String point, int iconId, boolean artwork) {
        ImageView icon = header.findViewById(R.id.facility_detail_icon);
        icon.setImageResource(iconId);
        showText(R.id.facility_detail_name, title);
        showText(R.id.facility_detail_location, SpaceUi.locationSummary(building, floor, point));
        SpaceUi.bindLocationGuide(header.findViewById(R.id.facility_location_guide_card), building, floor, point, artwork);
        status.setOnClickListener(null);
        status.setVisibility(View.GONE);
        list.setVisibility(View.VISIBLE);
    }

    private void showText(int id, String value) {
        TextView text = header.findViewById(id);
        text.setText(value.isEmpty() ? L10n.s(R.string.facility_location_unspecified) : value);
    }
}
