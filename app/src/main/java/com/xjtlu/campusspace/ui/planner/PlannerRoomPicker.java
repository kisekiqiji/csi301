package com.xjtlu.campusspace.ui.planner;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import com.xjtlu.campusspace.R;
import com.xjtlu.campusspace.data.entity.Space;
import com.xjtlu.campusspace.i18n.L10n;
import com.xjtlu.campusspace.ui.SpaceUi;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.regex.Pattern;

final class PlannerRoomPicker {
    private static final Pattern SEPARATORS = Pattern.compile("[^\\p{L}\\p{N}]");
    private static final int RECENT_LIMIT = 5;
    private final Context context;
    private final List<Space> classrooms;
    private final List<String> recent;
    private String building;
    private String floor;
    private EditText search;
    private TextView buildingButton, floorButton, empty;
    private ArrayAdapter<Space> adapter;

    PlannerRoomPicker(Context context, List<Space> spaces, String owner) {
        this.context = context;
        classrooms = new ArrayList<>();
        for (Space space : spaces) {
            if ("CLASSROOM".equals(space.type) || space.isDiscussionArea()) classrooms.add(space);
        }
        classrooms.sort(Comparator.comparing((Space space) -> space.building)
                .thenComparingInt(space -> space.floor).thenComparing(space -> space.name));
        recent = recentRooms(context, owner);
    }

    void show(boolean course, Consumer<Space> onRoom, Runnable onAlternative) {
        View view = LayoutInflater.from(context).inflate(R.layout.dialog_planner_room, null);
        search = view.findViewById(R.id.plan_room_search);
        buildingButton = view.findViewById(R.id.plan_room_building);
        floorButton = view.findViewById(R.id.plan_room_floor);
        empty = view.findViewById(R.id.plan_room_empty);
        ListView list = view.findViewById(R.id.plan_room_results);
        adapter = new ArrayAdapter<Space>(context, android.R.layout.simple_list_item_2, android.R.id.text1) {
            @NonNull @Override public View getView(int position, View reused, @NonNull ViewGroup parent) {
                View row = reused == null ? LayoutInflater.from(context)
                        .inflate(android.R.layout.simple_list_item_2, parent, false) : reused;
                Space space = getItem(position);
                ((TextView) row.findViewById(android.R.id.text1)).setText(space.name);
                String subtitle = SpaceUi.subtitle(space);
                if (showRecents() && recent.contains(space.id))
                    subtitle = L10n.s(R.string.planner_room_recent, subtitle);
                ((TextView) row.findViewById(android.R.id.text2)).setText(subtitle);
                return row;
            }
        };
        list.setAdapter(adapter);
        list.setEmptyView(empty);
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { refresh(); }
            @Override public void afterTextChanged(Editable s) { }
        });
        buildingButton.setOnClickListener(v -> chooseBuilding());
        floorButton.setOnClickListener(v -> chooseFloor());
        AlertDialog dialog = new AlertDialog.Builder(context).setTitle(R.string.planner_choose_room)
                .setView(view).setNegativeButton(R.string.planner_cancel, null)
                .setNeutralButton(course ? R.string.planner_manual_location : R.string.planner_pending_room,
                        (ignored, which) -> onAlternative.run()).create();
        list.setOnItemClickListener((parent, row, position, id) -> {
            Space space = adapter.getItem(position);
            dialog.dismiss();
            onRoom.accept(space);
        });
        refresh();
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
                    | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
    }

    private void chooseBuilding() {
        LinkedHashSet<String> available = new LinkedHashSet<>();
        for (Space space : classrooms) available.add(space.building);
        choose(R.string.home_all_buildings, new ArrayList<>(available), building, selection -> {
            building = selection;
            floor = null;
        });
    }

    private void chooseFloor() {
        List<Space> eligible = new ArrayList<>();
        for (Space space : classrooms) {
            if (building == null || building.equals(space.building)) eligible.add(space);
        }
        eligible.sort(Comparator.comparingInt(space -> space.floor));
        LinkedHashSet<String> available = new LinkedHashSet<>();
        for (Space space : eligible) if (!space.floorCode.isEmpty()) available.add(space.floorCode);
        choose(R.string.home_all_floors, new ArrayList<>(available), floor, selection -> floor = selection);
    }

    private void choose(int allLabel, List<String> options, String selected, Consumer<String> onChoice) {
        List<String> labels = new ArrayList<>();
        labels.add(L10n.s(allLabel));
        labels.addAll(options);
        new AlertDialog.Builder(context).setSingleChoiceItems(labels.toArray(new String[0]),
                        selected == null ? 0 : options.indexOf(selected) + 1, (dialog, which) -> {
                            onChoice.accept(which == 0 ? null : options.get(which - 1));
                            dialog.dismiss();
                            refresh();
                        })
                .setNegativeButton(R.string.planner_cancel, null).show();
    }

    private void refresh() {
        String query = normalize(search.getText().toString());
        List<Space> matches = new ArrayList<>();
        for (Space space : classrooms) {
            if (building != null && !building.equals(space.building)) continue;
            if (floor != null && !floor.equals(space.floorCode)) continue;
            if (normalize(space.name).contains(query) || normalize(space.id).contains(query)) matches.add(space);
        }
        if (showRecents()) matches.sort(Comparator.comparingInt(space -> {
            int position = recent.indexOf(space.id);
            return position < 0 ? recent.size() : position;
        }));
        else if (!query.isEmpty()) matches.sort(Comparator.comparing(space -> !normalize(space.name).equals(query)));
        adapter.setNotifyOnChange(false);
        adapter.clear();
        adapter.addAll(matches);
        adapter.notifyDataSetChanged();
        buildingButton.setText(L10n.s(R.string.planner_space_dropdown, building == null ? L10n.s(R.string.home_all_buildings) : building));
        floorButton.setText(L10n.s(R.string.planner_space_dropdown, floor == null ? L10n.s(R.string.home_all_floors) : floor));
    }

    private boolean showRecents() {
        return building == null && floor == null && search.getText().toString().trim().isEmpty();
    }

    private static String normalize(String input) {
        return SEPARATORS.matcher(input.toLowerCase(Locale.ROOT)).replaceAll("");
    }

    static void remember(Context context, String owner, String spaceId) {
        if (spaceId == null) return;
        List<String> ids = recentRooms(context, owner);
        ids.remove(spaceId);
        ids.add(0, spaceId);
        preferences(context).edit().putString(owner, String.join("\n", ids.subList(0, Math.min(RECENT_LIMIT, ids.size())))).apply();
    }

    private static List<String> recentRooms(Context context, String owner) {
        String value = preferences(context).getString(owner, "");
        return value.isEmpty() ? new ArrayList<>() : new ArrayList<>(Arrays.asList(value.split("\n")));
    }

    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences("planner_recent_rooms", Context.MODE_PRIVATE);
    }
}
