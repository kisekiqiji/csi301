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
import com.xjtlu.campusspace.R;
import com.xjtlu.campusspace.adapter.NoteAdapter;
import com.xjtlu.campusspace.data.Repo;
import com.xjtlu.campusspace.data.entity.Building;
import com.xjtlu.campusspace.data.entity.Note;
import com.xjtlu.campusspace.data.store.Rows;
import com.xjtlu.campusspace.ui.SpaceUi;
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
                parentBuilding = saved == null ? building : initial.getString("parent_building");
                parentFloor = saved == null ? floor : initial.getString("parent_floor");
                publicScope = initial.getBoolean("public_scope"); scopeReceived = true;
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
        RecyclerView list = view.findViewById(R.id.notes_list);
        list.setLayoutManager(new LinearLayoutManager(requireContext()));
        adapter = new NoteAdapter(true); list.setAdapter(adapter);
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
                    count.setText("正在搜索当前范围的纸条…");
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
        count.setText("正在读取当前范围的纸条…");
        buildingButton.setEnabled(false); floorButton.setEnabled(false);
        repo.ensureLoaded(() -> {
            if (!active(request)) return;
            buildingButton.setEnabled(repo.isLoaded()); floorButton.setEnabled(repo.isLoaded());
            if (!repo.isLoaded()) { showError(request, "空间数据加载失败，请重试"); return; }
            repo.notesForLocation(selectedBuilding, selectedFloor, selectedKeyword,
                    rows -> showRows(request, rows), error -> showError(request, error));
        });
    }

    private void showRows(int request, List<Note> rows) {
        if (!active(request)) return;
        adapter.setItems(rows);
        count.setText("显示 " + rows.size() + " 条 · 当前范围最多展示最新100条");
        empty.setVisibility(rows.isEmpty() ? View.VISIBLE : View.GONE);
        root.findViewById(R.id.notes_retry).setVisibility(View.GONE);
        emptyText.setText(keyword.trim().isEmpty() ? "这个范围还没有纸条。\n可以切换楼栋或楼层，也可以选一个具体空间发布。"
                : "没有匹配的纸条。\n试试其他关键词，或切换楼栋、楼层。搜索在当前范围内进行。");
    }

    private void showError(int request, String message) {
        if (!active(request)) return;
        count.setText("纸条读取失败 · 点击下方重新读取");
        empty.setVisibility(View.VISIBLE); emptyText.setText(message);
        root.findViewById(R.id.notes_retry).setVisibility(View.VISIBLE);
    }

    private void updateScopeLabel() {
        if (root == null) return;
        title.setText(building == null ? (floor == null ? "全部空间纸条" : "全部楼栋 · " + floor + " 的纸条")
                : building + (floor == null ? "" : " · " + floor) + " 的空间纸条");
        buildingButton.setText((building == null ? "全部楼栋" : building) + " ▾");
        floorButton.setText((floor == null ? "全部楼层" : floor) + " ▾");
    }

    private void chooseBuilding(View ignored) {
        if (!repo.isLoaded()) return;
        List<String> codes = new ArrayList<>(), labels = new ArrayList<>();
        codes.add(null); labels.add("全部楼栋");
        for (Building row : repo.buildings) { codes.add(row.code); labels.add(row.campus + " · " + row.code); }
        int selected = Math.max(0, codes.indexOf(building));
        new AlertDialog.Builder(requireContext()).setTitle("筛选纸条 · 楼栋")
                .setSingleChoiceItems(labels.toArray(new String[0]), selected, (dialog, which) -> {
                    building = codes.get(which); floor = null; dialog.dismiss(); updateScopeLabel(); load();
                }).setNegativeButton("取消", null).show();
    }

    private void chooseFloor(View ignored) {
        if (!repo.isLoaded()) return;
        Set<String> codes = new LinkedHashSet<>();
        for (Building row : repo.buildings) {
            if (building != null && !building.equals(row.code)) continue;
            for (Rows.Floor rowFloor : repo.floorsOf(row.code)) codes.add(rowFloor.code);
        }
        List<String> labels = new ArrayList<>(); labels.add("全部楼层"); labels.addAll(codes);
        int selected = floor == null ? 0 : Math.max(0, labels.indexOf(floor));
        new AlertDialog.Builder(requireContext()).setTitle("筛选纸条 · 楼层")
                .setSingleChoiceItems(labels.toArray(new String[0]), selected, (dialog, which) -> {
                    floor = which == 0 ? null : labels.get(which); dialog.dismiss(); updateScopeLabel(); load();
                }).setNegativeButton("取消", null).show();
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
        saved.putBoolean("public_scope", publicScope); super.onSaveInstanceState(saved);
    }
    @Override public void onDestroyView() {
        generation++; if (root != null) root.removeCallbacks(delayedLoad);
        root = null; super.onDestroyView();
    }
}
