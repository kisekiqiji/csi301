package com.xjtlu.campusspace.ui.home;

import android.os.Bundle;
import android.view.View;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.xjtlu.campusspace.R;
import com.xjtlu.campusspace.adapter.BuildingGridAdapter;
import com.xjtlu.campusspace.data.Repo;
import com.xjtlu.campusspace.data.entity.Building;
import com.xjtlu.campusspace.i18n.L10n;
import com.xjtlu.campusspace.ui.MainActivity;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** A campus directory; buildings without loaded rooms remain selectable. */
public final class BuildingSelectionFragment extends Fragment {
    private Repo repo;
    private BuildingGridAdapter adapter;
    private TextView status;
    private View allBuildings;
    private MaterialButtonToggleGroup scopeToggle;
    private boolean publicScope;
    private String selectedBuilding;

    public BuildingSelectionFragment() {
        super(R.layout.fragment_building_selection);
    }

    @Override public void onCreate(@Nullable Bundle saved) {
        super.onCreate(saved);
        if (saved != null) {
            publicScope = saved.getBoolean("public_scope");
            selectedBuilding = saved.getString("building_code");
        }
    }

    @Override public void onViewCreated(@NonNull View view, @Nullable Bundle saved) {
        super.onViewCreated(view, saved);
        repo = Repo.get(requireContext());
        status = view.findViewById(R.id.tv_building_status);
        allBuildings = view.findViewById(R.id.btn_all_buildings);
        adapter = new BuildingGridAdapter(building -> choose(building.code));
        RecyclerView grid = view.findViewById(R.id.rv_buildings);
        GridLayoutManager layout = new GridLayoutManager(requireContext(), 2);
        layout.setSpanSizeLookup(new GridLayoutManager.SpanSizeLookup() {
            @Override public int getSpanSize(int position) { return adapter.spanAt(position); }
        });
        grid.setLayoutManager(layout); grid.setAdapter(adapter);
        scopeToggle = view.findViewById(R.id.toggle_building_scope);
        scopeToggle.check(publicScope ? R.id.btn_building_public : R.id.btn_building_rooms);
        scopeToggle.addOnButtonCheckedListener((group, id, checked) -> {
            boolean nextScope = id == R.id.btn_building_public;
            if (checked && nextScope != publicScope) {
                publicScope = nextScope;
                if (repo.isLoaded()) render();
            }
        });
        allBuildings.setOnClickListener(v -> choose(null));
        status.setOnClickListener(v -> {
            if (repo.isLoaded()) return;
            ((MainActivity) requireActivity()).loadCampusData();
            load();
        });
    }

    @Override public void onResume() {
        super.onResume();
        load();
    }

    public void setSelection(@Nullable String building, boolean publicScope) {
        selectedBuilding = building;
        this.publicScope = publicScope;
        if (getView() == null) return;
        scopeToggle.check(publicScope ? R.id.btn_building_public : R.id.btn_building_rooms);
        if (repo.isLoaded()) render();
    }

    private void load() {
        View view = requireView();
        if (!repo.isLoaded()) {
            status.setText(L10n.s(R.string.building_status_loading));
            allBuildings.setEnabled(false);
        }
        repo.ensureLoaded(() -> {
            if (getView() == view) render();
        });
    }

    private void render() {
        if (!repo.isLoaded()) {
            status.setText(L10n.s(R.string.building_status_failed));
            allBuildings.setEnabled(false);
            return;
        }
        allBuildings.setEnabled(true);
        Map<String, List<Building>> campuses = new LinkedHashMap<>();
        for (Building building : repo.buildings) {
            String campus = building.campus == null || building.campus.isEmpty()
                    ? L10n.s(R.string.building_campus_other) : building.campus;
            campuses.computeIfAbsent(campus, ignored -> new ArrayList<>()).add(building);
        }
        List<BuildingGridAdapter.Entry> rows = new ArrayList<>();
        for (Map.Entry<String, List<Building>> campus : campuses.entrySet()) {
            rows.add(new BuildingGridAdapter.Entry(campus.getKey()));
            for (Building building : campus.getValue()) {
                rows.add(new BuildingGridAdapter.Entry(building, repo.spacesOf(building.code).size(), repo.publicSpacesOf(building.code).size()));
            }
        }
        adapter.setItems(rows, selectedBuilding, publicScope);
        status.setText(L10n.s(R.string.building_status_count, repo.buildings.size()));
    }

    private void choose(@Nullable String code) {
        if (!repo.isLoaded()) return;
        selectedBuilding = code;
        ((MainActivity) requireActivity()).showSpaces(code, publicScope);
    }

    @Override public void onSaveInstanceState(@NonNull Bundle state) {
        super.onSaveInstanceState(state);
        state.putBoolean("public_scope", publicScope);
        state.putString("building_code", selectedBuilding);
    }

    @Override public void onDestroyView() {
        status = null;
        allBuildings = null;
        scopeToggle = null;
        adapter = null;
        super.onDestroyView();
    }
}
