package com.xjtlu.campusspace.ui.note;

import android.content.Context;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.xjtlu.campusspace.R;
import com.xjtlu.campusspace.adapter.NoteAdapter;
import com.xjtlu.campusspace.data.Repo;
import com.xjtlu.campusspace.data.entity.Building;
import com.xjtlu.campusspace.data.entity.Note;
import com.xjtlu.campusspace.data.store.Rows;
import com.xjtlu.campusspace.i18n.L10n;
import com.xjtlu.campusspace.ui.SpaceUi;
import com.xjtlu.campusspace.ui.widget.ScrollTopButton;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/** A dedicated, independently scrolling note feed for the Home secondary tab. */
public class NotesFragment extends Fragment {
    private String building, floor, keyword = "";
    private String parentBuilding, parentFloor;
    private boolean publicScope, scopeReceived;
    private Repo repo;
    private NoteAdapter adapter;
    private View root, empty;
    private TextView title, count, emptyText, buildingButton, floorButton;
    private EditText search;
    private int generation;
    /** 0=全部，1=空间碎碎念，2=失物招领，3=设备报修（数据里存的就是中文类型） */
    private int typeFilter;
    private static final String[] NOTE_TYPES = {null, "空间碎碎念", "失物招领", "设备报修"};
    private ChipGroup typeChips;
    private final Runnable delayedLoad = this::load;

    public static NotesFragment newInstance(@Nullable String building, boolean publicScope, @Nullable String floorCode) {
        NotesFragment fragment = new NotesFragment();
        Bundle args = new Bundle(); args.putString("building", building); args.putString("floor", floorCode);
        args.putBoolean("public_scope", publicScope); fragment.setArguments(args);
        return fragment;
    }

    /** Repeated parent renders do not erase the note page's own geographic selection. */
    public void setScope(@Nullable String building, boolean publicScope, @Nullable String floorCode) {
        String nextBuilding = normalize(building), nextFloor = normalize(floorCode);
        if (scopeReceived && Objects.equals(parentBuilding, nextBuilding)
                && Objects.equals(parentFloor, nextFloor) && this.publicScope == publicScope) return;
        scopeReceived = true;
        parentBuilding = nextBuilding; parentFloor = nextFloor; this.publicScope = publicScope;
        this.building = nextBuilding; floor = nextFloor;
        if (root != null) { updateScopeLabel(); load(); }
    }

    @Override public void onCreate(@Nullable Bundle saved) {
        super.onCreate(saved);
        Bundle initial = saved == null ? getArguments() : saved;
        if (initial != null) {
            keyword = initial.getString("keyword", "");
            if (!scopeReceived) {
                building = initial.getString("building"); floor = initial.getString("floor");
                if ("LIB".equalsIgnoreCase(building)) {
                    building = null;
                    floor = null;
                }
                parentBuilding = saved == null ? building : initial.getString("parent_building");
                parentFloor = saved == null ? floor : initial.getString("parent_floor");
                publicScope = initial.getBoolean("public_scope"); scopeReceived = true;
                typeFilter = initial.getInt("note_type", typeFilter);
            }
        }
    }

    @Nullable @Override public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup parent,
                                                @Nullable Bundle saved) {
        return inflater.inflate(R.layout.fragment_notes, parent, false);
    }

    @Override public void onViewCreated(@NonNull View view, @Nullable Bundle saved) {
        root = view; repo = Repo.get(requireContext());
        title = view.findViewById(R.id.notes_scope_title); count = view.findViewById(R.id.notes_count);
        empty = view.findViewById(R.id.notes_empty); emptyText = view.findViewById(R.id.notes_empty_text);
        buildingButton = view.findViewById(R.id.notes_building_filter); floorButton = view.findViewById(R.id.notes_floor_filter);
        search = view.findViewById(R.id.notes_search); search.setText(keyword);
        typeChips = view.findViewById(R.id.chips_note_type);
        buildTypeChips();
        RecyclerView list = view.findViewById(R.id.notes_list);
        list.setLayoutManager(new LinearLayoutManager(requireContext()));
        adapter = new NoteAdapter(true); list.setAdapter(adapter);
        ScrollTopButton.attach(list, view.findViewById(R.id.btn_scroll_top));
        buildingButton.setOnClickListener(this::chooseBuilding);
        floorButton.setOnClickListener(this::chooseFloor);
        view.findViewById(R.id.notes_publish).setOnClickListener(this::publish);
        view.findViewById(R.id.notes_empty_publish).setOnClickListener(this::publish);
        view.findViewById(R.id.notes_retry).setOnClickListener(this::retry);
        search.setOnEditorActionListener(this::searchNow);
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence text, int start, int removed, int added) { }
            @Override public void onTextChanged(CharSequence text, int start, int before, int added) {
                keyword = text.toString();
                generation++;
                if (root != null) {
                    count.setText(L10n.s(R.string.note_searching));
                    root.removeCallbacks(delayedLoad); root.postDelayed(delayedLoad, 180);
                }
            }
            @Override public void afterTextChanged(Editable text) { }
        });
        updateScopeLabel(); load();
    }

    @Override public void onResume() { super.onResume(); load(); }
    @Override public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (hidden) { generation++; if (root != null) root.removeCallbacks(delayedLoad); }
        else load();
    }

    private void load() {
        if (root == null || repo == null || !isAdded() || isHidden()) return;
        root.removeCallbacks(delayedLoad);
        final int request = ++generation;
        final String selectedBuilding = building, selectedFloor = floor, selectedKeyword = keyword;
        updateScopeLabel();
        adapter.setItems(new ArrayList<>()); empty.setVisibility(View.GONE);
        count.setText(L10n.s(R.string.note_loading));
        buildingButton.setEnabled(false); floorButton.setEnabled(false);
        repo.ensureLoaded(() -> {
            if (!active(request)) return;
            buildingButton.setEnabled(repo.isLoaded()); floorButton.setEnabled(repo.isLoaded());
            if (!repo.isLoaded()) { showError(request, L10n.s(R.string.note_space_load_failed)); return; }
            repo.notesForLocation(selectedBuilding, selectedFloor, selectedKeyword,
                    rows -> showRows(request, rows), error -> showError(request, error));
        });
    }

    private void showRows(int request, List<Note> rows) {
        if (!active(request)) return;
        List<Note> visible = new ArrayList<>();
        for (Note note : rows) {
            if (typeFilter > 0 && !NOTE_TYPES[typeFilter].equals(note.category)) continue;
            visible.add(note);
        }
        adapter.setItems(visible);
        count.setText(L10n.s(R.string.note_count, visible.size()));
        empty.setVisibility(visible.isEmpty() ? View.VISIBLE : View.GONE);
        root.findViewById(R.id.notes_retry).setVisibility(View.GONE);
        emptyText.setText(keyword.trim().isEmpty() ? L10n.s(R.string.note_empty)
                : L10n.s(R.string.note_empty_search));
    }

    private void showError(int request, String message) {
        if (!active(request)) return;
        count.setText(L10n.s(R.string.note_load_failed));
        empty.setVisibility(View.VISIBLE); emptyText.setText(message);
        root.findViewById(R.id.notes_retry).setVisibility(View.VISIBLE);
    }

    private void buildTypeChips() {
        if (typeChips == null) return;
        typeChips.removeAllViews();
        int[] labels = {R.string.note_filter_all_types, R.string.note_category_chat,
                R.string.note_category_lost, R.string.note_category_repair};
        for (int i = 0; i < labels.length; i++) {
            Chip chip = new Chip(requireContext());
            chip.setText(L10n.s(labels[i]));
            chip.setCheckable(true);
            chip.setChecked(typeFilter == i);
            final int index = i;
            chip.setOnClickListener(v -> v.post(() -> {
                typeFilter = index;
                buildTypeChips();
                load();
            }));
            typeChips.addView(chip);
        }
    }

    private void updateScopeLabel() {
        if (root == null) return;
        if (building == null) {
            title.setText(floor == null ? L10n.s(R.string.note_scope_all_spaces)
                    : L10n.s(R.string.note_scope_all_buildings_floor, floor));
        } else {
            title.setText(floor == null ? L10n.s(R.string.note_scope_building, building)
                    : L10n.s(R.string.note_scope_building_floor, building, floor));
        }
        buildingButton.setText(L10n.s(R.string.note_filter_caret,
                building == null ? L10n.s(R.string.note_all_buildings) : building));
        floorButton.setText(L10n.s(R.string.note_filter_caret,
                floor == null ? L10n.s(R.string.note_all_floors) : floor));
    }

    private void chooseBuilding(View ignored) {
        if (!repo.isLoaded()) return;
        List<String> codes = new ArrayList<>(), labels = new ArrayList<>();
        codes.add(null); labels.add(L10n.s(R.string.note_all_buildings));
        for (Building row : repo.buildings) {
            codes.add(row.code); labels.add(L10n.s(R.string.note_building_option, row.campus, row.code));
        }
        int selected = Math.max(0, codes.indexOf(building));
        new AlertDialog.Builder(requireContext()).setTitle(R.string.note_filter_building_title)
                .setSingleChoiceItems(labels.toArray(new String[0]), selected, (dialog, which) -> {
                    building = codes.get(which); floor = null; dialog.dismiss(); updateScopeLabel(); load();
                }).setNegativeButton(R.string.note_cancel, null).show();
    }

    private void chooseFloor(View ignored) {
        if (!repo.isLoaded()) return;
        Set<String> codes = new LinkedHashSet<>();
        for (Building row : repo.buildings) {
            if (building != null && !building.equals(row.code)) continue;
            for (Rows.Floor rowFloor : repo.floorsOf(row.code)) codes.add(rowFloor.code);
        }
        List<String> labels = new ArrayList<>(); labels.add(L10n.s(R.string.note_all_floors)); labels.addAll(codes);
        int selected = floor == null ? 0 : Math.max(0, labels.indexOf(floor));
        new AlertDialog.Builder(requireContext()).setTitle(R.string.note_filter_floor_title)
                .setSingleChoiceItems(labels.toArray(new String[0]), selected, (dialog, which) -> {
                    floor = which == 0 ? null : labels.get(which); dialog.dismiss(); updateScopeLabel(); load();
                }).setNegativeButton(R.string.note_cancel, null).show();
    }

    private boolean searchNow(TextView input, int action, KeyEvent event) {
        if (action != EditorInfo.IME_ACTION_SEARCH) return false;
        InputMethodManager keyboard = (InputMethodManager)requireContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (keyboard != null) keyboard.hideSoftInputFromWindow(input.getWindowToken(), 0);
        input.clearFocus(); load(); return true;
    }
    private void retry(View ignored) { load(); }
    private void publish(View ignored) { SpaceUi.publish(requireContext(), null, null); }
    private boolean active(int request) { return root != null && isAdded() && request == generation; }
    private static String normalize(String value) { return value == null || value.trim().isEmpty() ? null : value.trim(); }

    @Override public void onSaveInstanceState(@NonNull Bundle saved) {
        saved.putString("building", building); saved.putString("floor", floor); saved.putString("keyword", keyword);
        saved.putString("parent_building", parentBuilding); saved.putString("parent_floor", parentFloor);
        saved.putBoolean("public_scope", publicScope); saved.putInt("note_type", typeFilter);
        super.onSaveInstanceState(saved);
    }
    @Override public void onDestroyView() {
        generation++; if (root != null) root.removeCallbacks(delayedLoad);
        root = null; super.onDestroyView();
    }
}
