package com.xjtlu.campusspace.ui.facility;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Spinner;
import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.ConcatAdapter;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.appbar.MaterialToolbar;
import com.xjtlu.campusspace.R;
import com.xjtlu.campusspace.adapter.FacilityAdapter;
import com.xjtlu.campusspace.adapter.NoteAdapter;
import com.xjtlu.campusspace.data.Repo;
import com.xjtlu.campusspace.data.entity.Building;
import com.xjtlu.campusspace.data.entity.Facility;
import com.xjtlu.campusspace.data.entity.Note;
import com.xjtlu.campusspace.data.entity.Space;
import com.xjtlu.campusspace.data.store.Rows;
import com.xjtlu.campusspace.i18n.L10n;
import com.xjtlu.campusspace.ui.SpaceUi;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The equipment tab also links to public spaces stored in spaces. */
public class FacilityFragment extends Fragment {
    /** 数据库里的设备类型值：只参与筛选和比较，不能换成资源。 */
    private static final String[] LABELS = {"饮水机", Facility.TYPE_PRINTER, "公共休息处", "开放座位区"};
    private static final int PRINTER_INDEX = 1;
    /** 与 {@link #LABELS} 一一对应的显示文案。 */
    private static final int[] LABELS_RES = {R.string.facility_type_drinking, R.string.facility_type_printer,
            R.string.facility_type_rest, R.string.facility_type_open_seating};
    private static final int[] CATEGORY_BUTTONS = {R.id.cell_drinking, R.id.cell_printer,
            R.id.cell_rest, R.id.cell_open};
    private static final String STATE_TYPE = "facility_type";
    private static final String STATE_BUILDING = "facility_building";
    private Repo repo;
    private String building;
    private int typeIndex = -1;
    private Spinner buildingSpinner;
    private final Map<String, Map<String, List<FacilityAdapter.Item>>> locations = new LinkedHashMap<>();
    private int notesRequest;
    private View categoryPage, listPage, empty;
    private MaterialToolbar listToolbar;
    private RecyclerView equipmentList;
    private FacilityAdapter adapter;
    private NoteAdapter notes;
    private final OnBackPressedCallback returnToCategories = new OnBackPressedCallback(false) {
        @Override public void handleOnBackPressed() { showCategories(); }
    };

    @Nullable @Override public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup parent,
                                                @Nullable Bundle state) {
        return inflater.inflate(R.layout.fragment_facility, parent, false);
    }
    @Override public void onViewCreated(@NonNull View v, @Nullable Bundle state) {
        if (state != null) {
            typeIndex = state.getInt(STATE_TYPE, -1);
            building = state.getString(STATE_BUILDING);
        }
        repo = Repo.get(requireContext());
        buildingSpinner = v.findViewById(R.id.spinner_building);
        empty = v.findViewById(R.id.facility_empty);
        categoryPage = v.findViewById(R.id.facility_categories);
        listPage = v.findViewById(R.id.facility_list);
        listToolbar = v.findViewById(R.id.facility_list_toolbar);
        listToolbar.setNavigationOnClickListener(view -> showCategories());
        requireActivity().getOnBackPressedDispatcher().addCallback(getViewLifecycleOwner(), returnToCategories);
        for (int n = 0; n < CATEGORY_BUTTONS.length; n++) {
            final int selected = n;
            v.findViewById(CATEGORY_BUTTONS[n]).setOnClickListener(view -> {
                typeIndex = selected;
                updatePage();
                rebuildLocations();
                equipmentList.scrollToPosition(0);
            });
        }
        equipmentList = v.findViewById(R.id.rv);
        equipmentList.setLayoutManager(new LinearLayoutManager(requireContext()));
        adapter = new FacilityAdapter(this::open);
        notes = new NoteAdapter(false);
        equipmentList.setAdapter(new ConcatAdapter(adapter, notes));

        buildingSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> p, View view, int position, long id) {
                String next = (String) p.getSelectedItem();
                if (typeIndex < 0 || next == null || next.equals(building)) return;
                building = next;
                showBuilding();
                equipmentList.scrollToPosition(0);
            }
            @Override public void onNothingSelected(AdapterView<?> p) {}
        });
        updatePage();
    }
    @Override public void onResume() {
        super.onResume();
        returnToCategories.setEnabled(typeIndex >= 0);
        repo.ensureLoaded(() -> {
            if (isAdded() && getView() != null) rebuildLocations();
        });
    }
    @Override public void onPause() {
        returnToCategories.setEnabled(false);
        super.onPause();
    }

    @Override public void onSaveInstanceState(@NonNull Bundle state) {
        super.onSaveInstanceState(state);
        state.putInt(STATE_TYPE, typeIndex);
        state.putString(STATE_BUILDING, building);
    }

    private void showCategories() {
        typeIndex = -1;
        notesRequest++;
        updatePage();
    }

    private void updatePage() {
        boolean showingList = typeIndex >= 0;
        categoryPage.setVisibility(showingList ? View.GONE : View.VISIBLE);
        listPage.setVisibility(showingList ? View.VISIBLE : View.GONE);
        if (showingList) listToolbar.setTitle(LABELS_RES[typeIndex]);
        returnToCategories.setEnabled(showingList && isResumed());
    }

    private void rebuildLocations() {
        if (typeIndex < 0 || !repo.isLoaded()) return;
        locations.clear();
        String typeLabel = L10n.s(LABELS_RES[typeIndex]);
        if (typeIndex < 2) {
            for (Facility facility : repo.facilities()) {
                if (!LABELS[typeIndex].equals(facility.type)) continue;
                boolean printer = typeIndex == PRINTER_INDEX;
                String title = printer ? facility.name : facility.locationText;
                if (title.isEmpty()) title = typeLabel;
                String location = printer ? facility.locationText : "";
                if (location.equals(facility.building + " " + facility.floorCode)) location = "";
                addLocation(facility.building, facility.floorCode, new FacilityAdapter.Item(title,
                        location, facility.spaceId, facility.id));
            }
        } else {
            String type = typeIndex == 2 ? "PUBLIC_REST" : Space.TYPE_OPEN_SEATING;
            for (Space space : repo.publicSpacesOf(null)) {
                if (!type.equals(space.type)) continue;
                if (space.tableSeating != null) {
                    addLocation(space.building, space.floorCode,
                            new FacilityAdapter.Item(space.name, SpaceUi.subtitle(space), space.id, null));
                    continue;
                }
                String title = space.locationHint.isEmpty() ? space.name : space.locationHint;
                addLocation(space.building, space.floorCode, new FacilityAdapter.Item(title, "", space.id, null));
            }
        }
        List<String> labels = new ArrayList<>();
        for (Building row : repo.buildings) {
            if (locations.containsKey(row.code)) labels.add(row.code);
        }
        int selected = Math.max(0, labels.indexOf(building));
        building = labels.isEmpty() ? null : labels.get(selected);
        ArrayAdapter<String> choices = new ArrayAdapter<>(requireContext(), android.R.layout.simple_spinner_item, labels);
        choices.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        buildingSpinner.setAdapter(choices);
        buildingSpinner.setEnabled(!labels.isEmpty());
        if (!labels.isEmpty()) buildingSpinner.setSelection(selected);
        showBuilding();
    }

    private void addLocation(String buildingCode, String floor, FacilityAdapter.Item item) {
        locations.computeIfAbsent(buildingCode, ignored -> new LinkedHashMap<>())
                .computeIfAbsent(floor == null ? "" : floor, ignored -> new ArrayList<>()).add(item);
    }

    private void showBuilding() {
        Map<String, List<FacilityAdapter.Item>> floors = new LinkedHashMap<>(
                locations.getOrDefault(building, Collections.emptyMap()));
        Map<String, List<FacilityAdapter.Item>> groups = new LinkedHashMap<>();
        // Use the building's numeric floor order, including any basement and ground floors.
        for (Rows.Floor floor : repo.floorsOf(building)) {
            List<FacilityAdapter.Item> points = floors.remove(floor.code);
            if (points != null) groups.put(floor.code, points);
        }
        List<FacilityAdapter.Item> unspecified = floors.remove("");
        groups.putAll(floors);
        if (unspecified != null) groups.put(L10n.s(R.string.facility_no_floor_data), unspecified);
        adapter.setGroups(groups);
        empty.setVisibility(groups.isEmpty() ? View.VISIBLE : View.GONE);
        equipmentList.setVisibility(groups.isEmpty() ? View.GONE : View.VISIBLE);
        loadNotes(groups);
    }

    private void loadNotes(Map<String, List<FacilityAdapter.Item>> groups) {
        int request = ++notesRequest;
        notes.setItems(Collections.emptyList());
        if (groups.isEmpty()) return;
        Set<String> equipmentIds = new HashSet<>();
        Set<String> spaceIds = new HashSet<>();
        for (List<FacilityAdapter.Item> points : groups.values()) {
            for (FacilityAdapter.Item item : points) {
                if (item.equipmentId == null) spaceIds.add(item.spaceId);
                else equipmentIds.add(item.equipmentId);
            }
        }
        repo.notesForLocation(building, null, null, rows -> {
            if (request != notesRequest || !isAdded() || getView() == null) return;
            List<Note> filtered = new ArrayList<>();
            for (Note note : rows) {
                boolean matches = note.equipmentId == null
                        ? spaceIds.contains(note.spaceId) && Note.C_REPAIR.equals(note.category)
                        : equipmentIds.contains(note.equipmentId);
                if (matches) filtered.add(note);
            }
            adapter.setNotesHeadingVisible(!filtered.isEmpty());
            notes.setItems(filtered);
        });
    }

    private void open(FacilityAdapter.Item item) {
        if (item.equipmentId != null) {
            SpaceUi.openEquipment(requireContext(), item.equipmentId);
            return;
        }
        Space space = repo.spaceOf(item.spaceId);
        if (space != null) SpaceUi.open(requireContext(), space);
    }
}
