package com.xjtlu.campusspace.ui.home;

import android.app.Activity;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.content.DialogInterface;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.content.Context;
import android.widget.EditText;
import android.widget.DatePicker;
import android.widget.TimePicker;
import android.widget.TextView;
import android.widget.Toast;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.ActivityResult;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentTransaction;
import androidx.lifecycle.Lifecycle;
import androidx.recyclerview.widget.ConcatAdapter;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.xjtlu.campusspace.R;
import com.xjtlu.campusspace.adapter.SpaceAdapter;
import com.xjtlu.campusspace.core.ClassroomSearch;
import com.xjtlu.campusspace.core.StudyRecommendation;
import com.xjtlu.campusspace.core.PlanningIntervals;
import com.xjtlu.campusspace.core.StatusCalculator;
import com.xjtlu.campusspace.core.TimeProvider;
import com.xjtlu.campusspace.core.TimeText;
import com.xjtlu.campusspace.data.Repo;
import com.xjtlu.campusspace.data.CrowdStore;
import com.xjtlu.campusspace.data.PlanStore;
import com.xjtlu.campusspace.data.LocalAuth;
import com.xjtlu.campusspace.data.FavoritesStore;
import com.xjtlu.campusspace.data.entity.BookableSlot;
import com.xjtlu.campusspace.data.entity.Building;
import com.xjtlu.campusspace.data.entity.LibrarySeat;
import com.xjtlu.campusspace.data.entity.Lecture;
import com.xjtlu.campusspace.data.entity.Space;
import com.xjtlu.campusspace.data.store.Rows;
import com.xjtlu.campusspace.ui.SpaceUi;
import com.xjtlu.campusspace.ui.note.NotesFragment;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;
import java.util.UUID;

/** Find rooms at a chosen calendar time, keeping the application clock untouched. */
public class HomeFragment extends Fragment {
    private static final TimeZone CAMPUS_ZONE = TimeZone.getTimeZone("Asia/Shanghai");
    private static final String ALL_BUILDINGS = "__ALL_BUILDINGS__";
    private static final String NOTES_TAG = "home_notes";
    private static final int[] MINIMUM_FREE_OPTIONS = {0, 30, 60, 90, 120, 180};
    private static final String[] MINIMUM_FREE_LABELS = {"不限", "30分钟", "1小时", "1.5小时", "2小时", "3小时"};
    private Repo repo;
    private SpaceAdapter adapter;
    private View header;
    private TextView summary, empty;
    private MaterialButton dateButton, timeButton;
    private ChipGroup buildingChips, filterChips, advancedChips, recommendationChips;
    private Chip nowChip, tomorrowChip, durationChip;
    private MaterialButtonToggleGroup toggle, pageToggle;
    private EditText search;
    private String building, floorCode, keyword = "";
    private boolean publicScope, whiteboard, projector, queryNow = true, binding;
    private boolean showNotes, preferLowCrowd, advancedExpanded;
    private StudyRecommendation.Mode recommendationMode = StudyRecommendation.Mode.SPREAD;
    private String installationId;
    private long sessionNonce;
    private final Map<String, Rows.CrowdReport> crowdBySpace = new HashMap<>();
    private final List<Rows.PlannedActivity> studyPlans = new ArrayList<>();
    private long studyPlansDay = Long.MIN_VALUE;
    private boolean studyPlansReady, studyPlansLoading, studyPlansFailed;
    private int studyPlanGeneration;
    private int filter = 1, minimumCapacity, queryMinute, minimumFreeMinutes;
    private long selectedDate;
    private List<String> floorOptions = new ArrayList<>();
    private final Runnable delayedSearch = this::refresh;
    private final Runnable minuteTicker = this::tick;
    private final Runnable plansChanged = this::refresh;

    private final ActivityResultLauncher<Intent> buildingPicker = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), this::onBuildingSelected);

    @Override public void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        android.content.SharedPreferences preferences = requireContext().getSharedPreferences("campusspace_recommendation", Context.MODE_PRIVATE);
        installationId = preferences.getString("installation_id", null);
        if (installationId == null) {
            installationId = UUID.randomUUID().toString();
            preferences.edit().putString("installation_id", installationId).apply();
        }
        sessionNonce = state == null ? UUID.randomUUID().getMostSignificantBits() : state.getLong("recommendation_nonce");
        if (state != null) {
            building = state.getString("building"); publicScope = state.getBoolean("public_scope");
            floorCode = state.getString("floor"); keyword = state.getString("keyword", "");
            whiteboard = state.getBoolean("whiteboard"); projector = state.getBoolean("projector");
            filter = state.getInt("filter", 1); minimumCapacity = state.getInt("capacity");
            queryNow = state.getBoolean("query_now", true); queryMinute = state.getInt("query_minute");
            selectedDate = state.getLong("query_date", ClassroomSearch.dayStart(TimeProvider.now(), 0));
            showNotes = state.getBoolean("show_notes");
            minimumFreeMinutes = state.getInt("minimum_free_minutes", state.getBoolean("suitable_only") ? 30 : 0);
            minimumFreeMinutes = MINIMUM_FREE_OPTIONS[durationOptionIndex()];
            preferLowCrowd = state.getBoolean("prefer_low_crowd");
            advancedExpanded = state.getBoolean("advanced_expanded");
            try { recommendationMode = StudyRecommendation.Mode.valueOf(state.getString("recommendation_mode", "SPREAD")); }
            catch (IllegalArgumentException ignored) { recommendationMode = StudyRecommendation.Mode.SPREAD; }
        } else selectedDate = ClassroomSearch.dayStart(TimeProvider.now(), 0);
    }

    @Nullable @Override public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup parent,
                                                @Nullable Bundle state) {
        return inflater.inflate(R.layout.fragment_home, parent, false);
    }

    @Override public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        repo = Repo.get(requireContext());
        RecyclerView list = view.findViewById(R.id.rv_spaces);
        list.setLayoutManager(new LinearLayoutManager(requireContext()));
        list.setItemAnimator(null);
        header = getLayoutInflater().inflate(R.layout.home_search_header, list, false);
        summary = header.findViewById(R.id.tv_summary); empty = header.findViewById(R.id.tv_search_empty);
        buildingChips = header.findViewById(R.id.chips_building);
        filterChips = header.findViewById(R.id.chips_filter);
        advancedChips = header.findViewById(R.id.chips_advanced_filter);
        recommendationChips = header.findViewById(R.id.chips_recommendation);
        dateButton = header.findViewById(R.id.btn_query_date); timeButton = header.findViewById(R.id.btn_query_time);
        nowChip = header.findViewById(R.id.chip_query_now); tomorrowChip = header.findViewById(R.id.chip_query_tomorrow);
        durationChip = header.findViewById(R.id.chip_minimum_free);
        search = header.findViewById(R.id.et_room_search); search.setText(keyword);
        adapter = new SpaceAdapter(this::openSpace, this::toggleFavorite);
        list.setAdapter(new ConcatAdapter(new SingleViewAdapter(header), adapter));
        pageToggle = view.findViewById(R.id.toggle_home_page);
        pageToggle.check(showNotes ? R.id.btn_home_notes : R.id.btn_home_spaces);
        pageToggle.addOnButtonCheckedListener(this::selectPage);
        toggle = header.findViewById(R.id.toggle_scope);
        syncControls();
        toggle.addOnButtonCheckedListener(this::selectScope);
        header.findViewById(R.id.btn_select_building).setOnClickListener(this::openBuildingPicker);
        dateButton.setOnClickListener(this::pickDate); timeButton.setOnClickListener(this::pickTime);
        nowChip.setOnClickListener(this::selectNow);
        tomorrowChip.setOnClickListener(this::selectTomorrow);
        durationChip.setOnClickListener(this::pickMinimumDuration);
        header.findViewById(R.id.btn_more_filters).setOnClickListener(this::toggleAdvancedFilters);
        header.findViewById(R.id.btn_shuffle_recommendations).setOnClickListener(this::shuffleRecommendations);
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                keyword = s.toString();
                if (header != null) { header.removeCallbacks(delayedSearch); header.postDelayed(delayedSearch, 180); }
            }
            @Override public void afterTextChanged(Editable editable) { }
        });
        search.setOnEditorActionListener(this::submitSearch);
        view.findViewById(R.id.fab_note).setOnClickListener(this::publishNote);
        summary.setText("正在读取校园空间…");
        renderPage();
        load();
    }

    @Override public void onResume() {
        super.onResume();
        invalidateStudyPlans();
        if (repo != null) { renderPage(); load(); }
        scheduleTick();
    }
    @Override public void onPause() {
        if (header != null) header.removeCallbacks(minuteTicker);
        studyPlanGeneration++; studyPlansLoading = false;
        super.onPause();
    }
    @Override public void onHiddenChanged(boolean hidden) { super.onHiddenChanged(hidden); if (!hidden && repo != null) load(); }

    private void load() {
        repo.ensureLoaded(this::onLoaded);
    }

    private void onLoaded() {
        if (!isAdded() || getView() == null) return;
        if (!repo.isLoaded()) {
            summary.setText("空间数据加载失败，点击此处重试");
            summary.setOnClickListener(this::retryLoad);
            return;
        }
        summary.setOnClickListener(null); syncControls(); refresh();
        CrowdStore.get(requireContext()).load(this::onCrowdLoaded);
        LocalAuth.get(requireContext()).ensureLoaded(this::refresh);
    }

    private void onCrowdLoaded(List<Rows.CrowdReport> reports) {
        if (!isAdded() || getView() == null) return;
        crowdBySpace.clear();
        long now = System.currentTimeMillis();
        for (Rows.CrowdReport report : reports) {
            if (report.id == null || report.id.isEmpty() || report.authorId == null || report.authorId.isEmpty()
                    || !StudyRecommendation.freshCrowd(StudyRecommendation.crowdLevel(report.level), report.createdAt, now)) continue;
            Rows.CrowdReport previous = crowdBySpace.get(report.spaceId);
            if (previous == null || report.createdAt > previous.createdAt) crowdBySpace.put(report.spaceId, report);
        }
        refresh();
        scheduleTick();
    }

    private void tick() {
        if (header == null || !isResumed()) return;
        if (studyPlansFailed) invalidateStudyPlans();
        if (!showNotes) refresh();
        scheduleTick();
    }

    private void scheduleTick() {
        if (header == null || !isResumed()) return;
        long delay = 60000, now = System.currentTimeMillis();
        if (canUseCrowd()) for (Rows.CrowdReport report : crowdBySpace.values()) {
            long remaining = report.createdAt + StudyRecommendation.CROWD_TTL_MILLIS - now;
            if (remaining > 0) delay = Math.min(delay, remaining);
        }
        header.removeCallbacks(minuteTicker);
        header.postDelayed(minuteTicker, Math.max(1, delay));
    }

    private void retryLoad(View view) { load(); }

    private void selectPage(MaterialButtonToggleGroup group, int id, boolean checked) {
        if (!checked) return;
        showNotes = id == R.id.btn_home_notes;
        search.clearFocus();
        InputMethodManager keyboard = (InputMethodManager) requireContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (keyboard != null) keyboard.hideSoftInputFromWindow(search.getWindowToken(), 0);
        renderPage();
        if (!showNotes) refresh();
    }

    private void renderPage() {
        View view = getView();
        if (view == null) return;
        view.findViewById(R.id.home_space_panel).setVisibility(showNotes ? View.GONE : View.VISIBLE);
        view.findViewById(R.id.home_notes_container).setVisibility(showNotes ? View.VISIBLE : View.GONE);
        if (getChildFragmentManager().isStateSaved()) return;
        Fragment current = getChildFragmentManager().findFragmentByTag(NOTES_TAG);
        if (current == null && !showNotes) return;
        NotesFragment papers = current instanceof NotesFragment ? (NotesFragment) current
                : NotesFragment.newInstance(building, publicScope, floorCode);
        papers.setScope(building, publicScope, floorCode);
        FragmentTransaction transaction = getChildFragmentManager().beginTransaction();
        if (!papers.isAdded()) transaction.add(R.id.home_notes_container, papers, NOTES_TAG);
        if (showNotes) transaction.show(papers); else transaction.hide(papers);
        transaction.setMaxLifecycle(papers, showNotes ? Lifecycle.State.RESUMED : Lifecycle.State.STARTED);
        transaction.commitNow();
    }

    private void syncNoteScope() {
        Fragment current = getChildFragmentManager().findFragmentByTag(NOTES_TAG);
        if (current instanceof NotesFragment) ((NotesFragment) current).setScope(building, publicScope, floorCode);
    }

    private void onBuildingSelected(ActivityResult result) {
        if (result.getResultCode() != Activity.RESULT_OK || result.getData() == null) return;
        Intent data = result.getData();
        building = data.getStringExtra(BuildingSelectionActivity.EXTRA_BUILDING);
        boolean nextScope = data.getBooleanExtra(BuildingSelectionActivity.EXTRA_PUBLIC_SCOPE, false);
        if (publicScope != nextScope) filter = nextScope ? 0 : 1;
        publicScope = nextScope; floorCode = null;
        if (getView() != null) { syncControls(); refresh(); }
    }

    private void openSpace(Space space) {
        search.clearFocus();
        InputMethodManager keyboard = (InputMethodManager) requireContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (keyboard != null) keyboard.hideSoftInputFromWindow(search.getWindowToken(), 0);
        SpaceUi.open(requireContext(), space, selectedOffset(), queryNow ? -1 : selectedMinute());
    }

    private void toggleFavorite(Space space, boolean favorite) {
        FavoritesStore.get(requireContext()).set(space.id, favorite);
        adapter.setFavoriteIds(FavoritesStore.get(requireContext()).ids());
        Toast.makeText(requireContext(), favorite ? "已收藏 " + space.name : "已取消收藏",
                Toast.LENGTH_SHORT).show();
    }

    private void openBuildingPicker(View view) {
        buildingPicker.launch(new Intent(requireContext(), BuildingSelectionActivity.class)
                .putExtra(BuildingSelectionActivity.EXTRA_BUILDING, building)
                .putExtra(BuildingSelectionActivity.EXTRA_PUBLIC_SCOPE, publicScope));
    }

    private void selectScope(MaterialButtonToggleGroup group, int id, boolean checked) {
        if (!checked || binding) return;
        publicScope = id == R.id.btn_scope_public; filter = publicScope ? 0 : 1;
        floorCode = null; syncControls(); refresh();
    }

    private void selectNow(View view) {
        queryNow = true; filter = 1; syncControls(); refresh();
    }

    private void selectTomorrow(View view) {
        queryNow = false; selectedDate = ClassroomSearch.dayStart(TimeProvider.now(), 1); queryMinute = 840;
        filter = 1; syncControls(); refresh();
    }

    private boolean submitSearch(TextView view, int action, KeyEvent event) {
        if (action != EditorInfo.IME_ACTION_SEARCH) return false;
        InputMethodManager keyboard = (InputMethodManager) requireContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (keyboard != null) keyboard.hideSoftInputFromWindow(search.getWindowToken(), 0);
        search.clearFocus(); header.removeCallbacks(delayedSearch); refresh(); return true;
    }

    private void publishNote(View view) { SpaceUi.publish(requireContext(), null, null); }

    private void selectBuilding(View view) {
        String code = (String) view.getTag();
        building = ALL_BUILDINGS.equals(code) ? null : code;
        floorCode = null; syncControls(); refresh();
    }

    private void selectFilter(View view) {
        filter = (Integer) view.getTag(); buildFilters(); refresh();
    }

    private void selectCapacity(View view) {
        int capacity = (Integer) view.getTag();
        minimumCapacity = minimumCapacity == capacity ? 0 : capacity; buildAdvanced(); refresh();
    }

    private void selectWhiteboard(View view) { whiteboard = !whiteboard; buildAdvanced(); refresh(); }
    private void selectProjector(View view) { projector = !projector; buildAdvanced(); refresh(); }
    private int durationOptionIndex() {
        for (int i = 0; i < MINIMUM_FREE_OPTIONS.length; i++)
            if (MINIMUM_FREE_OPTIONS[i] == minimumFreeMinutes) return i;
        return 0;
    }

    private String durationLabel() { return MINIMUM_FREE_LABELS[durationOptionIndex()]; }

    private void pickMinimumDuration(View view) {
        new AlertDialog.Builder(requireContext()).setTitle("至少连续空闲")
                .setSingleChoiceItems(MINIMUM_FREE_LABELS, durationOptionIndex(), this::selectMinimumDuration)
                .setNegativeButton("取消", null).show();
    }

    private void selectMinimumDuration(DialogInterface dialog, int which) {
        minimumFreeMinutes = MINIMUM_FREE_OPTIONS[which];
        if (minimumFreeMinutes > 0) filter = 1;
        dialog.dismiss(); buildFilters(); buildAdvanced(); refresh();
    }
    private void selectCrowdPreference(View view) { preferLowCrowd = !preferLowCrowd; buildAdvanced(); refresh(); }
    private void toggleAdvancedFilters(View view) { advancedExpanded = !advancedExpanded; buildAdvanced(); }
    private void selectRecommendationMode(View view) {
        recommendationMode = (StudyRecommendation.Mode) view.getTag(); buildRecommendations(); refresh();
    }
    private void shuffleRecommendations(View view) {
        sessionNonce++; refresh();
    }
    private void resetConditions(View view) {
        minimumCapacity = minimumFreeMinutes = 0; whiteboard = projector = preferLowCrowd = false;
        floorCode = null; buildAdvanced(); refresh();
    }

    private void syncControls() {
        if (header == null) return;
        binding = true;
        toggle.check(publicScope ? R.id.btn_scope_public : R.id.btn_scope_room);
        nowChip.setChecked(queryNow);
        tomorrowChip.setChecked(!queryNow && selectedOffset() == 1 && queryMinute == 840);
        dateButton.setText(dateLabel() + "  ▾");
        timeButton.setText(TimeText.hhmm(selectedMinute()) + (queryNow ? " · 现在" : "") + "  ▾");
        buildBuildings(); buildFilters(); buildAdvanced(); buildRecommendations(); syncNoteScope();
        binding = false;
    }

    private void buildBuildings() {
        buildingChips.removeAllViews();
        addBuildingChip(null, "全部楼栋");
        Set<String> quick = new LinkedHashSet<>();
        for (String code : new String[]{"FB", "CB", "SA", "LIB"}) {
            for (Building row : repo.buildings) if (code.equals(row.code)) quick.add(code);
        }
        if (building != null) quick.add(building);
        for (String code : quick) addBuildingChip(code, code);
    }

    private void addBuildingChip(String code, String label) {
        Chip chip = chip(label, code == null ? building == null : code.equals(building));
        chip.setTag(code == null ? ALL_BUILDINGS : code);
        chip.setOnClickListener(this::selectBuilding);
        buildingChips.addView(chip);
    }

    private void buildFilters() {
        filterChips.removeAllViews();
        String[] labels = {"全部状态", "该时刻空闲", "即将上课"};
        for (int i = 0; i < labels.length; i++) {
            Chip chip = chip(labels[i], filter == i);
            chip.setTag(i); chip.setOnClickListener(this::selectFilter);
            filterChips.addView(chip);
        }
    }

    private void buildAdvanced() {
        advancedChips.removeAllViews();
        durationChip.setText("连续空闲：" + (minimumFreeMinutes > 0 ? "≥" : "") + durationLabel() + " ▾");
        durationChip.setContentDescription(minimumFreeMinutes > 0
                ? "至少连续空闲" + durationLabel() + "，点击修改" : "连续空闲时长不限，点击筛选");
        header.findViewById(R.id.advanced_filters_row).setVisibility(advancedExpanded ? View.VISIBLE : View.GONE);
        int selectedFilters = (minimumCapacity > 0 ? 1 : 0) + (whiteboard ? 1 : 0) + (projector ? 1 : 0)
                + (floorCode != null ? 1 : 0) + (preferLowCrowd ? 1 : 0);
        ((TextView) header.findViewById(R.id.btn_more_filters)).setText((selectedFilters > 0 ? "筛选 · " + selectedFilters : "更多筛选")
                + (advancedExpanded ? " ▴" : " ▾"));
        Chip crowd = chip("优先人少反馈", preferLowCrowd);
        crowd.setEnabled(canUseCrowd()); crowd.setOnClickListener(this::selectCrowdPreference);
        Chip capacity20 = chip("20人+", minimumCapacity == 20);
        capacity20.setTag(20); capacity20.setOnClickListener(this::selectCapacity);
        Chip capacity50 = chip("50人+", minimumCapacity == 50);
        capacity50.setTag(50); capacity50.setOnClickListener(this::selectCapacity);
        Chip board = chip("白板", whiteboard);
        board.setOnClickListener(this::selectWhiteboard);
        Chip projection = chip("投影", projector);
        projection.setOnClickListener(this::selectProjector);
        Chip floors = chip((floorCode == null ? "全部楼层" : floorCode) + " ▾", floorCode != null);
        floors.setCheckable(false); floors.setOnClickListener(this::pickFloor);
        Chip clear = chip("重置条件", false); clear.setCheckable(false);
        clear.setOnClickListener(this::resetConditions);
        for (Chip chip : new Chip[]{crowd, capacity20, capacity50, board, projection, floors, clear}) advancedChips.addView(chip);
    }

    private void buildRecommendations() {
        recommendationChips.removeAllViews();
        StudyRecommendation.Mode[] modes = StudyRecommendation.Mode.values();
        String[] labels = {"分散推荐", "空档更长", "按房间号"};
        for (int i = 0; i < modes.length; i++) {
            Chip chip = chip(labels[i], recommendationMode == modes[i]);
            chip.setTag(modes[i]); chip.setOnClickListener(this::selectRecommendationMode);
            recommendationChips.addView(chip);
        }
        header.findViewById(R.id.btn_shuffle_recommendations).setEnabled(recommendationMode == StudyRecommendation.Mode.SPREAD);
    }

    private Chip chip(String label, boolean checked) {
        Chip chip = new Chip(requireContext());
        chip.setText(label); chip.setCheckable(true); chip.setChecked(checked); return chip;
    }

    private void pickDate(View view) {
        Calendar calendar = Calendar.getInstance(CAMPUS_ZONE);
        calendar.setTimeInMillis(queryNow ? TimeProvider.now() : selectedDate);
        new DatePickerDialog(requireContext(), this::selectDate, calendar.get(Calendar.YEAR),
                calendar.get(Calendar.MONTH), calendar.get(Calendar.DATE)).show();
    }

    private void selectDate(DatePicker picker, int year, int month, int day) {
        Calendar selected = Calendar.getInstance(CAMPUS_ZONE); selected.clear(); selected.set(year, month, day);
        if (queryNow) queryMinute = TimeProvider.minuteOfDay();
        selectedDate = selected.getTimeInMillis(); queryNow = false; syncControls(); refresh();
    }

    private void pickTime(View view) {
        int minute = selectedMinute();
        new TimePickerDialog(requireContext(), this::selectTime, minute / 60, minute % 60, true).show();
    }

    private void selectTime(TimePicker picker, int hour, int min) {
        if (queryNow) selectedDate = ClassroomSearch.dayStart(TimeProvider.now(), 0);
        queryMinute = hour * 60 + min; queryNow = false; syncControls(); refresh();
    }

    private void pickFloor(View view) {
        Set<String> codes = new LinkedHashSet<>();
        for (Building row : repo.buildings) {
            if (building != null && !building.equals(row.code)) continue;
            for (Rows.Floor floor : repo.floorsOf(row.code)) codes.add(floor.code);
        }
        List<String> options = new ArrayList<>(); options.add("全部楼层"); options.addAll(codes);
        floorOptions = options;
        int selected = floorCode == null ? 0 : Math.max(0, options.indexOf(floorCode));
        new AlertDialog.Builder(requireContext()).setTitle("筛选楼层")
                .setSingleChoiceItems(options.toArray(new String[0]), selected, this::selectFloor)
                .setNegativeButton("取消", null).show();
    }

    private void selectFloor(DialogInterface dialog, int which) {
        floorCode = which == 0 ? null : floorOptions.get(which); dialog.dismiss(); buildAdvanced(); syncNoteScope(); refresh();
    }

    private void refresh() {
        if (repo == null || getView() == null || !repo.isLoaded()) return;
        if (repo.pendingBuilding != null) {
            building = repo.pendingBuilding; repo.pendingBuilding = null;
            publicScope = true; filter = 0; floorCode = null; syncControls();
        }
        syncNoteScope();
        if (showNotes) return;
        dateButton.setText(dateLabel() + "  ▾");
        timeButton.setText(TimeText.hhmm(selectedMinute()) + (queryNow ? " · 现在" : "") + "  ▾");
        ClassroomSearch.Filters filters = new ClassroomSearch.Filters();
        filters.building = building; filters.keyword = keyword; filters.minimumCapacity = minimumCapacity; filters.floorCode = floorCode;
        if (whiteboard) filters.facilities.add("白板"); if (projector) filters.facilities.add("投影");
        filters.status = filter == 1 ? ClassroomSearch.StatusFilter.FREE : filter == 2 ? ClassroomSearch.StatusFilter.SOON : ClassroomSearch.StatusFilter.ALL;
        List<Space> spaces = publicScope ? repo.publicSpacesOf(building) : repo.spacesOf(building);
        final int day = selectedOffset(), minute = selectedMinute();
        final long dayStart = ClassroomSearch.dayStart(TimeProvider.now(), day);
        ensureStudyPlans(dayStart);
        ClassroomSearch.Results results = ClassroomSearch.search(spaces, filters, space -> stateAt(space, day, minute));
        long now = System.currentTimeMillis();
        List<StudyRecommendation.Candidate> candidates = new ArrayList<>();
        for (ClassroomSearch.Match match : results.matches) {
            int freeMinutes = freeMinutesFor(match.space, day, minute);
            Rows.CrowdReport report = activeCrowd(match.space.id, now);
            StudyRecommendation.Candidate candidate = new StudyRecommendation.Candidate(match, freeMinutes,
                    report == null ? StudyRecommendation.CrowdLevel.UNKNOWN : StudyRecommendation.crowdLevel(report.level),
                    report == null ? 0 : report.createdAt);
            if (!StudyRecommendation.meetsMinimumDuration(candidate, minimumFreeMinutes)) continue;
            candidates.add(candidate);
        }
        Rows.User user = LocalAuth.get(requireContext()).currentUser();
        long seed = StudyRecommendation.seed(installationId, user == null ? "guest" : user.id, sessionNonce);
        List<StudyRecommendation.Candidate> ordered = StudyRecommendation.order(candidates, recommendationMode,
                preferLowCrowd && canUseCrowd(), now, seed);
        List<SpaceAdapter.Item> items = new ArrayList<>();
        int suitableCount = 0;
        for (StudyRecommendation.Candidate candidate : ordered) {
            String subtitle = SpaceUi.subtitle(candidate.space) + " · " + dateLabel() + " " + TimeText.hhmm(minute);
            if (StudyRecommendation.available(candidate) && candidate.freeMinutes >= 30) suitableCount++;
            items.add(new SpaceAdapter.Item(candidate.space, candidate.state, subtitle,
                    availabilityHint(candidate, minute), crowdHint(candidate, now), recommendationHint(candidate, now),
                    studyPlanHint(candidate, dayStart, minute)));
        }
        adapter.setFavoriteIds(FavoritesStore.get(requireContext()).ids());
        adapter.setItems(items);
        String scope = publicScope ? "公共空间" : "教室";
        String message = (building == null ? "全部楼栋" : building) + " · " + dateLabel() + " " + TimeText.hhmm(minute);
        if (minimumFreeMinutes > 0) message += "\n" + TimeText.hhmm(minute) + "—"
                + windowEndLabel(minute + minimumFreeMinutes) + " 连续空闲至少" + durationLabel()
                + " · 显示 " + items.size() + " 处";
        else message += "\n显示 " + items.size() + " 处 · ≥30分钟" + (publicScope ? "可用时段 " : "课表空档 ") + suitableCount + " 处";
        if (results.unknownCount > 0) message += " · " + results.unknownCount + " 处状态未知";
        if (recommendationMode == StudyRecommendation.Mode.SPREAD) message += "\n同等条件轮换楼栋/楼层，展示顺序不代表实时人数。";
        if ((day < -1 || day > 7) && results.unknownCount > 0) message += "\n超出演示课表范围（昨天至未来7天），无有效数据不计入空闲。";
        if (publicScope && !queryNow) message += "\n座位仅有当前快照，指定时刻无数据时显示未知。";
        if (preferLowCrowd && !canUseCrowd()) message += "\n指定时刻或演示时间不使用现场反馈排序。";
        if (!publicScope) message += "\n自习人数仅统计本机账号的重叠计划，不代表实际到场。";
        summary.setText(message);
        empty.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
        if (items.isEmpty()) {
            if (spaces.isEmpty()) empty.setText("此楼栋暂无" + scope + "数据。\n可从「选择楼栋」切换，或试试全部楼栋。");
            else if (results.candidateCount == 0) empty.setText("没有符合名称、容量、设施或楼层条件的" + scope + "。\n试试清除搜索词或重置条件。");
            else if (results.unknownCount == results.candidateCount) empty.setText("所选日期或时刻暂无有效状态，无法确认空闲。\n将连续空闲设为「不限」并切换「全部状态」可查看空间，也可以改选其他日期。");
            else if (minimumFreeMinutes > 30 && filter == 2)
                empty.setText("「即将上课」表示30分钟内有课，无法同时连续空闲" + durationLabel() + "。\n请切换「该时刻空闲」，或缩短连续空闲时长。");
            else if (minimumFreeMinutes > 0 && minute + minimumFreeMinutes > StudyRecommendation.CALCULATION_LIMIT_MINUTE)
                empty.setText("所选时段跨过当天，暂时无法确认完整空档。\n请提前开始、缩短时长，或将连续空闲设为「不限」。");
            else if (minimumFreeMinutes > 0) empty.setText("当前条件下没有可确认连续空闲至少" + durationLabel() + "的空间。\n中途有课、预约占用或时长未知均已排除；可缩短时长或调整开始时间。");
            else empty.setText("所选时刻没有符合筛选条件的" + scope + "。\n试试其他时间或切换全部状态。");
        }
        scheduleTick();
    }

    private void invalidateStudyPlans() {
        studyPlanGeneration++; studyPlansDay = Long.MIN_VALUE;
        studyPlansReady = studyPlansLoading = studyPlansFailed = false; studyPlans.clear();
    }

    private void ensureStudyPlans(long dayStart) {
        if (studyPlansDay == dayStart && (studyPlansReady || studyPlansLoading || studyPlansFailed)) return;
        final int request = ++studyPlanGeneration;
        studyPlansDay = dayStart; studyPlans.clear();
        studyPlansReady = studyPlansFailed = false; studyPlansLoading = true;
        PlanStore.get(requireContext()).loadStudyPlans(dayStart, ClassroomSearch.dayStart(dayStart, 1),
                new PlanStore.Callback<List<Rows.PlannedActivity>>() {
                    @Override public void onSuccess(List<Rows.PlannedActivity> rows) {
                        if (getView() == null || request != studyPlanGeneration || studyPlansDay != dayStart) return;
                        studyPlans.clear(); studyPlans.addAll(rows);
                        studyPlansLoading = false; studyPlansReady = true;
                        if (header != null) header.post(plansChanged);
                    }
                    @Override public void onError(String error) {
                        if (getView() == null || request != studyPlanGeneration || studyPlansDay != dayStart) return;
                        studyPlansLoading = false; studyPlansReady = false; studyPlansFailed = true;
                        if (header != null) header.post(plansChanged);
                    }
                });
    }

    private String studyPlanHint(StudyRecommendation.Candidate candidate, long dayStart, int minute) {
        if (!"CLASSROOM".equals(candidate.space.type) && !candidate.space.isDiscussionArea()) return null;
        if (!StudyRecommendation.available(candidate)) return "本机自习计划：空闲时段未知";
        if (!studyPlansReady) return studyPlansFailed ? "本机自习计划：人数读取失败" : "本机自习计划：正在读取…";
        int duration = minimumFreeMinutes > 0 ? minimumFreeMinutes : candidate.freeMinutes;
        int endMinute = Math.min(1440, minute + duration);
        long from = dayStart + minute * 60_000L, until = dayStart + endMinute * 60_000L;
        int people = PlanningIntervals.countStudyPeople(studyPlans, candidate.space.id, from, until);
        String range = TimeText.hhmm(minute) + "—" + windowEndLabel(endMinute);
        return "本机自习计划：" + people + "人 · " + range + "（重叠统计）";
    }

    private int freeMinutesFor(Space space, int day, int minute) {
        if ("CLASSROOM".equals(space.type) || space.isDiscussionArea() || repo.hasSchedule(space.id, day)) {
            return StudyRecommendation.consecutiveFreeMinutes(repo.lecturesOn(space.id, day), minute, repo.hasSchedule(space.id, day));
        }
        Rows.BookingGroup group = repo.bookingGroupForSpace(space.id);
        if (group == null || !"SLOTS".equals(group.displayMode)) return -1;
        int best = -1;
        for (Rows.BookingResource resource : repo.bookingResources(group.id)) {
            if (!space.id.equals(resource.spaceId) || !repo.hasBookingSnapshot(resource.id, day)) continue;
            if (minute >= StudyRecommendation.CALCULATION_LIMIT_MINUTE) return 0;
            List<BookableSlot> slots = repo.slotsOf(resource.id, day);
            int cursor = minute;
            boolean extended;
            do {
                extended = false;
                for (BookableSlot slot : slots) {
                    if (BookableSlot.FREE.equals(slot.status) && slot.startMin <= cursor && slot.endMin > cursor) {
                        cursor = slot.endMin; extended = true;
                    }
                }
            } while (extended);
            if (cursor > minute) best = Math.max(best, Math.min(cursor, StudyRecommendation.CALCULATION_LIMIT_MINUTE) - minute);
        }
        return best;
    }

    private boolean canUseCrowd() { return queryNow && !TimeProvider.isFake(); }

    private Rows.CrowdReport activeCrowd(String spaceId, long now) {
        if (!canUseCrowd()) return null;
        Rows.CrowdReport report = crowdBySpace.get(spaceId);
        return report != null && StudyRecommendation.freshCrowd(StudyRecommendation.crowdLevel(report.level), report.createdAt, now)
                ? report : null;
    }

    private String availabilityHint(StudyRecommendation.Candidate candidate, int minute) {
        boolean classroom = "CLASSROOM".equals(candidate.space.type) || candidate.space.isDiscussionArea();
        if (candidate.state == StatusCalculator.State.IN_CLASS) return classroom ? "该时刻有课" : "预约显示占用";
        if (candidate.freeMinutes < 0) return classroom ? "连续课表空档未知" : "连续可用时段未知";
        if (candidate.freeMinutes == 0) return "连续时长未知";
        return "连续" + (classroom ? "课表空档 " : "预约空闲时段 ") + candidate.freeMinutes + " 分钟 · 至 "
                + windowEndLabel(minute + candidate.freeMinutes);
    }

    private static String windowEndLabel(int minute) {
        if (minute == 1440) return "24:00";
        return (minute > 1440 ? "次日 " : "") + TimeText.hhmm(minute);
    }

    private String crowdHint(StudyRecommendation.Candidate candidate, long now) {
        if (!canUseCrowd() || !StudyRecommendation.freshCrowd(candidate.crowdLevel, candidate.crowdReportedAt, now)) return "现场人数未知";
        String level = candidate.crowdLevel == StudyRecommendation.CrowdLevel.LOW ? "人少"
                : candidate.crowdLevel == StudyRecommendation.CrowdLevel.MEDIUM ? "适中" : "较拥挤";
        long minutes = (now - candidate.crowdReportedAt) / 60000;
        return "本机反馈：" + level + " · " + (minutes == 0 ? "刚刚" : minutes + "分钟前");
    }

    private String recommendationHint(StudyRecommendation.Candidate candidate, long now) {
        if (!StudyRecommendation.available(candidate)) return null;
        boolean classroom = "CLASSROOM".equals(candidate.space.type) || candidate.space.isDiscussionArea();
        String reason = minimumFreeMinutes > 0 ? "满足" + durationLabel() + "连续空闲"
                : candidate.freeMinutes >= 30 ? "≥30分钟" + (classroom ? "课表空档" : "预约空闲时段") : "短空档 · 不足30分钟";
        if (preferLowCrowd && canUseCrowd() && candidate.crowdLevel == StudyRecommendation.CrowdLevel.LOW
                && StudyRecommendation.freshCrowd(candidate.crowdLevel, candidate.crowdReportedAt, now)) return reason + " · 人少反馈优先";
        if (recommendationMode == StudyRecommendation.Mode.SPREAD) return reason + " · 同等条件分散展示";
        return reason;
    }

    private StatusCalculator.State stateAt(Space space, int day, int minute) {
        if ("CLASSROOM".equals(space.type) || space.isDiscussionArea() || repo.hasSchedule(space.id, day)) {
            return ClassroomSearch.stateAt(repo.lecturesOn(space.id, day), minute, repo.hasSchedule(space.id, day));
        }
        Rows.BookingGroup group = repo.bookingGroupForSpace(space.id);
        if (group == null) return StatusCalculator.State.UNKNOWN;
        if ("SLOTS".equals(group.displayMode)) {
            boolean busy = false, unknown = false, found = false;
            for (Rows.BookingResource resource : repo.bookingResources(group.id)) {
                if (!space.id.equals(resource.spaceId)) continue;
                if (!repo.hasBookingSnapshot(resource.id, day)) { unknown = true; continue; }
                for (BookableSlot slot : repo.slotsOf(resource.id, day)) {
                    if (minute < slot.startMin || minute >= slot.endMin) continue;
                    found = true;
                    if (BookableSlot.FREE.equals(slot.status)) return StatusCalculator.State.FREE;
                    if (BookableSlot.BOOKED.equals(slot.status)) busy = true; else unknown = true;
                }
            }
            return found && busy && !unknown ? StatusCalculator.State.IN_CLASS : StatusCalculator.State.UNKNOWN;
        }
        if ("SEATS".equals(group.displayMode) && queryNow) {
            boolean unknown = false; int count = 0;
            for (LibrarySeat seat : repo.seatsOfGroup(group.id, day)) {
                if (!space.id.equals(seat.spaceId)) continue;
                count++;
                if (LibrarySeat.AVAILABLE.equals(seat.status)) return StatusCalculator.State.FREE;
                if (LibrarySeat.UNKNOWN.equals(seat.status) || LibrarySeat.PART_FREE.equals(seat.status)) unknown = true;
            }
            if (count > 0 && !unknown) return StatusCalculator.State.IN_CLASS;
        }
        return StatusCalculator.State.UNKNOWN;
    }

    private int selectedOffset() { return queryNow ? 0 : ClassroomSearch.dayOffset(selectedDate, TimeProvider.now()); }
    private int selectedMinute() { return queryNow ? TimeProvider.minuteOfDay() : queryMinute; }
    private String dateLabel() {
        long date = queryNow ? TimeProvider.now() : selectedDate;
        SimpleDateFormat format = new SimpleDateFormat("M月d日 E", Locale.CHINA); format.setTimeZone(CAMPUS_ZONE);
        return format.format(new Date(date));
    }

    @Override public void onSaveInstanceState(@NonNull Bundle state) {
        super.onSaveInstanceState(state);
        state.putString("building", building); state.putBoolean("public_scope", publicScope);
        state.putString("floor", floorCode); state.putString("keyword", keyword); state.putInt("filter", filter);
        state.putInt("capacity", minimumCapacity); state.putBoolean("whiteboard", whiteboard); state.putBoolean("projector", projector);
        state.putBoolean("query_now", queryNow); state.putLong("query_date", selectedDate); state.putInt("query_minute", queryMinute);
        state.putBoolean("show_notes", showNotes); state.putInt("minimum_free_minutes", minimumFreeMinutes);
        state.putBoolean("prefer_low_crowd", preferLowCrowd); state.putLong("recommendation_nonce", sessionNonce);
        state.putBoolean("advanced_expanded", advancedExpanded);
        state.putString("recommendation_mode", recommendationMode.name());
    }

    @Override public void onDestroyView() {
        if (header != null) { header.removeCallbacks(delayedSearch); header.removeCallbacks(minuteTicker); header.removeCallbacks(plansChanged); }
        invalidateStudyPlans();
        header = null; super.onDestroyView();
    }

    private static final class SingleViewAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        private final View view;
        SingleViewAdapter(View view) { this.view = view; }
        @NonNull @Override public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            return new RecyclerView.ViewHolder(view) { };
        }
        @Override public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) { }
        @Override public int getItemCount() { return 1; }
    }
}
