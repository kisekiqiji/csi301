package com.xjtlu.campusspace.ui.home;

import android.app.DatePickerDialog;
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
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentTransaction;
import androidx.lifecycle.Lifecycle;
import androidx.recyclerview.widget.ConcatAdapter;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.appbar.AppBarLayout;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.xjtlu.campusspace.R;
import com.xjtlu.campusspace.adapter.SpaceAdapter;
import com.xjtlu.campusspace.adapter.SingleViewAdapter;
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
import com.xjtlu.campusspace.i18n.AppLanguage;
import com.xjtlu.campusspace.i18n.L10n;
import com.xjtlu.campusspace.ui.MainActivity;
import com.xjtlu.campusspace.ui.SpaceUi;
import com.xjtlu.campusspace.ui.note.NotesFragment;
import com.xjtlu.campusspace.ui.widget.ScrollTopButton;
import com.xjtlu.campusspace.ui.widget.TimeWheelDialog;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Comparator;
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
    private static final int[] MINIMUM_FREE_LABELS = {
            R.string.home_free_any, R.string.home_free_30, R.string.home_free_60,
            R.string.home_free_90, R.string.home_free_120, R.string.home_free_180};
    private Repo repo;
    private SpaceAdapter adapter;
    private AppBarLayout header;
    private View filtersHeader;
    private TextView summary, empty;
    private MaterialButton dateButton, timeButton, floorButton, spaceTypeButton;
    private ChipGroup buildingChips, filterChips, advancedChips, recommendationChips;
    private Chip durationChip;
    private RadioGroup scopeTabs;
    private MaterialButtonToggleGroup pageToggle;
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
    private int minimumCapacity, queryMinute, minimumFreeMinutes;
    private int publicType;
    private int durationBand;
    private long selectedDate;
    private List<String> floorOptions = new ArrayList<>();
    private final Runnable delayedSearch = this::refresh;
    private final Runnable minuteTicker = this::tick;
    private final Runnable plansChanged = this::refresh;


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
            publicType = state.getInt("public_type");
            if ("LIB".equalsIgnoreCase(building)) {
                building = null;
                floorCode = null;
            }
            whiteboard = state.getBoolean("whiteboard"); projector = state.getBoolean("projector");
            minimumCapacity = state.getInt("capacity");
            queryNow = state.getBoolean("query_now", true); queryMinute = state.getInt("query_minute");
            selectedDate = state.getLong("query_date", ClassroomSearch.dayStart(TimeProvider.now(), 0));
            showNotes = state.getBoolean("show_notes");
            minimumFreeMinutes = state.getInt("minimum_free_minutes", state.getBoolean("suitable_only") ? 30 : 0);
            minimumFreeMinutes = MINIMUM_FREE_OPTIONS[durationOptionIndex()];
            preferLowCrowd = state.getBoolean("prefer_low_crowd");
            advancedExpanded = state.getBoolean("advanced_expanded");
            durationBand = state.getInt("duration_band");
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
        LinearLayoutManager layoutManager = new LinearLayoutManager(requireContext());
        list.setLayoutManager(layoutManager);
        list.setItemAnimator(null);
        header = view.findViewById(R.id.home_app_bar);
        filtersHeader = getLayoutInflater().inflate(R.layout.home_filter_header, list, false);
        summary = filtersHeader.findViewById(R.id.tv_summary); empty = filtersHeader.findViewById(R.id.tv_search_empty);
        buildingChips = header.findViewById(R.id.chips_building);
        filterChips = filtersHeader.findViewById(R.id.chips_filter);
        advancedChips = filtersHeader.findViewById(R.id.chips_advanced_filter);
        recommendationChips = filtersHeader.findViewById(R.id.chips_recommendation);
        dateButton = header.findViewById(R.id.btn_query_date); timeButton = header.findViewById(R.id.btn_query_time);
        floorButton = header.findViewById(R.id.btn_query_floor);
        spaceTypeButton = header.findViewById(R.id.btn_query_space_type);
        durationChip = filtersHeader.findViewById(R.id.chip_minimum_free);
        search = header.findViewById(R.id.et_room_search); search.setText(keyword);
        adapter = new SpaceAdapter(this::openSpace, this::toggleFavorite);
        list.setAdapter(new ConcatAdapter(new SingleViewAdapter(filtersHeader), adapter));
        ScrollTopButton.attach(list, view.findViewById(R.id.btn_scroll_top), header);
        pageToggle = view.findViewById(R.id.toggle_home_page);
        pageToggle.check(showNotes ? R.id.btn_home_notes : R.id.btn_home_spaces);
        pageToggle.addOnButtonCheckedListener(this::selectPage);
        scopeTabs = header.findViewById(R.id.toggle_scope);
        syncControls();
        scopeTabs.setOnCheckedChangeListener(this::selectScope);
        header.findViewById(R.id.btn_select_building).setOnClickListener(v -> openBuildingDirectory());
        dateButton.setOnClickListener(this::pickDate); timeButton.setOnClickListener(this::pickTime);
        floorButton.setOnClickListener(this::pickFloor);
        spaceTypeButton.setOnClickListener(this::pickSpaceType);
        durationChip.setOnClickListener(this::pickMinimumDuration);
        filtersHeader.findViewById(R.id.btn_more_filters).setOnClickListener(this::toggleAdvancedFilters);
        final View filterPanel = filtersHeader.findViewById(R.id.filter_panel);
        header.findViewById(R.id.btn_toggle_filters).setOnClickListener(v -> {
            boolean open = filterPanel.getVisibility() != View.VISIBLE;
            filterPanel.setVisibility(open ? View.VISIBLE : View.GONE);
            ((TextView) v).setText(L10n.s(open ? R.string.home_close_filters : R.string.home_open_filters));
            if (open) layoutManager.scrollToPositionWithOffset(0, 0);
        });
        filtersHeader.findViewById(R.id.btn_shuffle_recommendations).setOnClickListener(this::shuffleRecommendations);
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                keyword = s.toString();
                if (header != null) { header.removeCallbacks(delayedSearch); header.postDelayed(delayedSearch, 180); }
            }
            @Override public void afterTextChanged(Editable editable) { }
        });
        search.setOnEditorActionListener(this::submitSearch);
        summary.setText(L10n.s(R.string.home_status_loading));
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
            summary.setText(L10n.s(R.string.home_load_failed));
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

    public void setBuildingSelection(@Nullable String building, boolean nextScope) {
        this.building = building;
        publicScope = nextScope; floorCode = null;
        if (getView() != null) { syncControls(); refresh(); }
    }

    private void openSpace(Space space) {
        dismissSearchKeyboard();
        SpaceUi.open(requireContext(), space, selectedOffset(), queryNow ? -1 : selectedMinute());
    }

    private void dismissSearchKeyboard() {
        search.clearFocus();
        InputMethodManager keyboard = (InputMethodManager) requireContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (keyboard != null) keyboard.hideSoftInputFromWindow(search.getWindowToken(), 0);
    }

    private void toggleFavorite(Space space, boolean favorite) {
        FavoritesStore.get(requireContext()).set(space.id, favorite);
        adapter.setFavoriteIds(FavoritesStore.get(requireContext()).ids());
        String message = favorite
                ? L10n.s(R.string.home_favorite_added, space.name)
                : L10n.s(R.string.home_favorite_removed);
        Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show();
    }

    public void openBuildingDirectory() {
        dismissSearchKeyboard();
        ((MainActivity) requireActivity()).showBuildingDirectory(building, publicScope);
    }

    private void selectScope(RadioGroup group, int id) {
        ((View) group.getParent()).invalidate();
        if (binding || id == View.NO_ID) return;
        publicScope = id == R.id.btn_scope_public;
        floorCode = null; syncControls(); refresh();
    }

    private boolean submitSearch(TextView view, int action, KeyEvent event) {
        if (action != EditorInfo.IME_ACTION_SEARCH) return false;
        InputMethodManager keyboard = (InputMethodManager) requireContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (keyboard != null) keyboard.hideSoftInputFromWindow(search.getWindowToken(), 0);
        search.clearFocus(); header.removeCallbacks(delayedSearch); refresh(); return true;
    }


    private void selectBuilding(View view) {
        String code = (String) view.getTag();
        building = ALL_BUILDINGS.equals(code) ? null : code;
        floorCode = null; syncControls(); refresh();
    }

    /** 0 = 全部；1 = 2 小时内空闲；2 = 较长空闲（> 2 小时）。只看教室时生效。 */
    private void selectFilter(View view) {
        durationBand = (Integer) view.getTag();
        buildFilters(); refresh();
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

    private String durationLabel() { return L10n.s(MINIMUM_FREE_LABELS[durationOptionIndex()]); }

    private String durationValueLabel() {
        String label = durationLabel();
        return minimumFreeMinutes > 0 ? L10n.s(R.string.home_duration_value_min, label) : label;
    }

    private String[] durationLabels() {
        String[] labels = new String[MINIMUM_FREE_LABELS.length];
        for (int i = 0; i < labels.length; i++) labels[i] = L10n.s(MINIMUM_FREE_LABELS[i]);
        return labels;
    }

    private void pickMinimumDuration(View view) {
        new AlertDialog.Builder(requireContext()).setTitle(R.string.home_minimum_free_title)
                .setSingleChoiceItems(durationLabels(), durationOptionIndex(), this::selectMinimumDuration)
                .setNegativeButton(R.string.home_cancel, null).show();
    }

    private void selectMinimumDuration(DialogInterface dialog, int which) {
        minimumFreeMinutes = MINIMUM_FREE_OPTIONS[which];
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
        floorCode = null; publicType = 0;
        syncFloorButton(); syncSpaceTypeButton(); buildAdvanced(); refresh();
    }

    private void syncControls() {
        if (header == null) return;
        binding = true;
        scopeTabs.check(publicScope ? R.id.btn_scope_public : R.id.btn_scope_room);
        dateButton.setText(dateButtonText());
        timeButton.setText(timeButtonText());
        syncFloorButton();
        syncSpaceTypeButton();
        buildBuildings(); buildFilters(); buildAdvanced(); buildRecommendations(); syncNoteScope();
        binding = false;
    }

    private void buildBuildings() {
        buildingChips.removeAllViews();
        addBuildingChip(null, L10n.s(R.string.home_all_buildings));
        // 楼栋标签可横向滚动。
        Set<String> quick = new LinkedHashSet<>();
        for (Building row : repo.buildings) quick.add(row.code);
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
        int[] labels = {R.string.home_filter_all_status, R.string.home_filter_short, R.string.home_filter_long};
        for (int i = 0; i < labels.length; i++) {
            Chip chip = chip(L10n.s(labels[i]), durationBand == i);
            chip.setTag(i); chip.setOnClickListener(this::selectFilter);
            filterChips.addView(chip);
        }
    }

    private void buildAdvanced() {
        advancedChips.removeAllViews();
        durationChip.setText(L10n.s(R.string.home_suffix_closed,
                L10n.s(R.string.home_duration_chip, durationValueLabel())));
        durationChip.setContentDescription(minimumFreeMinutes > 0
                ? L10n.s(R.string.home_duration_cd_set, durationLabel())
                : L10n.s(R.string.home_duration_cd_any));
        filtersHeader.findViewById(R.id.advanced_filters_row).setVisibility(advancedExpanded ? View.VISIBLE : View.GONE);
        int selectedFilters = (minimumCapacity > 0 ? 1 : 0) + (whiteboard ? 1 : 0) + (projector ? 1 : 0)
                + (preferLowCrowd ? 1 : 0);
        String filtersLabel = selectedFilters > 0
                ? L10n.s(R.string.home_filters_count, selectedFilters)
                : L10n.s(R.string.home_more_filters);
        ((TextView) filtersHeader.findViewById(R.id.btn_more_filters)).setText(
                L10n.s(advancedExpanded ? R.string.home_suffix_open : R.string.home_suffix_closed, filtersLabel));
        Chip crowd = chip(L10n.s(R.string.home_prefer_low_crowd), preferLowCrowd);
        crowd.setEnabled(canUseCrowd()); crowd.setOnClickListener(this::selectCrowdPreference);
        Chip capacity20 = chip(L10n.s(R.string.home_capacity_option, 20), minimumCapacity == 20);
        capacity20.setTag(20); capacity20.setOnClickListener(this::selectCapacity);
        Chip capacity50 = chip(L10n.s(R.string.home_capacity_option, 50), minimumCapacity == 50);
        capacity50.setTag(50); capacity50.setOnClickListener(this::selectCapacity);
        Chip board = chip(L10n.s(R.string.home_facility_whiteboard), whiteboard);
        board.setOnClickListener(this::selectWhiteboard);
        Chip projection = chip(L10n.s(R.string.home_facility_projector), projector);
        projection.setOnClickListener(this::selectProjector);
        Chip clear = chip(L10n.s(R.string.home_reset_filters), false); clear.setCheckable(false);
        clear.setOnClickListener(this::resetConditions);
        for (Chip chip : new Chip[]{crowd, capacity20, capacity50, board, projection, clear}) advancedChips.addView(chip);
    }

    private void buildRecommendations() {
        recommendationChips.removeAllViews();
        StudyRecommendation.Mode[] modes = StudyRecommendation.Mode.values();
        int[] labels = {R.string.home_mode_spread, R.string.home_mode_longest, R.string.home_mode_room_number};
        for (int i = 0; i < modes.length; i++) {
            Chip chip = chip(L10n.s(labels[i]), recommendationMode == modes[i]);
            chip.setTag(modes[i]); chip.setOnClickListener(this::selectRecommendationMode);
            recommendationChips.addView(chip);
        }
        filtersHeader.findViewById(R.id.btn_shuffle_recommendations).setEnabled(recommendationMode == StudyRecommendation.Mode.SPREAD);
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
        TimeWheelDialog.builder(requireContext(), R.string.home_pick_time, selectedMinute(), this::selectTime)
                .setNeutralButton(R.string.home_time_use_now, (ignored, button) -> {
                    queryNow = true;
                    syncControls();
                    refresh();
                }).show();
    }

    private void selectTime(int minute) {
        if (queryNow) selectedDate = ClassroomSearch.dayStart(TimeProvider.now(), 0);
        queryMinute = minute; queryNow = false; syncControls(); refresh();
    }

    private void pickFloor(View view) {
        Set<String> codes = new LinkedHashSet<>();
        for (Building row : repo.buildings) {
            if (building != null && !building.equals(row.code)) continue;
            for (Rows.Floor floor : repo.floorsOf(row.code)) codes.add(floor.code);
        }
        List<String> options = new ArrayList<>();
        options.add(L10n.s(R.string.home_all_floors));
        options.addAll(codes);
        floorOptions = options;
        int selected = floorCode == null ? 0 : Math.max(0, options.indexOf(floorCode));
        new AlertDialog.Builder(requireContext()).setTitle(R.string.home_floor_dialog_title)
                .setSingleChoiceItems(options.toArray(new String[0]), selected, this::selectFloor)
                .setNegativeButton(R.string.home_cancel, null).show();
    }

    private void selectFloor(DialogInterface dialog, int which) {
        floorCode = which == 0 ? null : floorOptions.get(which);
        dialog.dismiss();
        syncFloorButton();
        refresh();
        RecyclerView results = requireView().findViewById(R.id.rv_spaces);
        results.scrollToPosition(0);
    }

    private void syncFloorButton() {
        String label = floorCode == null ? L10n.s(R.string.home_all_floors) : floorCode;
        floorButton.setText(L10n.s(R.string.home_suffix_closed, label));
        floorButton.setContentDescription(L10n.s(R.string.home_floor_button_cd, label));
    }

    private void pickSpaceType(View view) {
        Set<Integer> types = new LinkedHashSet<>();
        types.add(0);
        for (Space space : repo.publicSpacesOf(building)) types.add(SpaceUi.typeLabelRes(space));
        List<Integer> options = new ArrayList<>(types);
        String[] labels = new String[options.size()];
        for (int i = 0; i < options.size(); i++) {
            labels[i] = L10n.s(options.get(i) == 0 ? R.string.home_all_space_types : options.get(i));
        }
        new AlertDialog.Builder(requireContext()).setTitle(R.string.home_space_type)
                .setSingleChoiceItems(labels, Math.max(0, options.indexOf(publicType)), (dialog, which) -> {
                    publicType = options.get(which);
                    dialog.dismiss();
                    syncSpaceTypeButton();
                    refresh();
                    ((RecyclerView) requireView().findViewById(R.id.rv_spaces)).scrollToPosition(0);
                })
                .setNegativeButton(R.string.home_cancel, null).show();
    }

    private void syncSpaceTypeButton() {
        spaceTypeButton.setVisibility(publicScope ? View.VISIBLE : View.GONE);
        String label = L10n.s(publicType == 0 ? R.string.home_space_type : publicType);
        spaceTypeButton.setText(L10n.s(R.string.home_suffix_closed, label));
        spaceTypeButton.setContentDescription(publicType == 0 ? label
                : L10n.s(R.string.home_space_type_selected_cd, label));
    }

    private void refresh() {
        if (repo == null || getView() == null || !repo.isLoaded()) return;
        syncNoteScope();
        if (showNotes) return;
        dateButton.setText(dateButtonText());
        timeButton.setText(timeButtonText());
        ClassroomSearch.Filters filters = new ClassroomSearch.Filters();
        filters.building = building; filters.keyword = keyword; filters.minimumCapacity = minimumCapacity; filters.floorCode = floorCode;
        // Facility codes are data values matched by ClassroomSearch, so they stay in Chinese.
        if (whiteboard) filters.facilities.add("白板"); if (projector) filters.facilities.add("投影");
        List<Space> spaces = publicScope ? repo.publicSpacesOf(building) : repo.spacesOf(building);
        if (publicScope && publicType != 0) {
            if (spaces.stream().anyMatch(space -> SpaceUi.typeLabelRes(space) == publicType)) {
                spaces.removeIf(space -> SpaceUi.typeLabelRes(space) != publicType);
            } else {
                publicType = 0;
                syncSpaceTypeButton();
            }
        }
        final int day = selectedOffset(), minute = selectedMinute();
        final long dayStart = ClassroomSearch.dayStart(TimeProvider.now(), day);
        ensureStudyPlans(dayStart);
        ClassroomSearch.Results results = ClassroomSearch.search(spaces, filters, space ->
                stateAt(space, day, minute) == StatusCalculator.State.IN_CLASS
                        ? StatusCalculator.State.IN_CLASS : StatusCalculator.State.FREE);
        long now = System.currentTimeMillis();
        List<StudyRecommendation.Candidate> candidates = new ArrayList<>();
        for (ClassroomSearch.Match match : results.matches) {
            int freeMinutes = freeMinutesFor(match.space, day, minute);
            // 文档要求的状态筛选：2 小时内空闲 / 较长空闲（> 2 小时）
            if (durationBand == 1 && (freeMinutes <= 0 || freeMinutes > 120)) continue;
            if (durationBand == 2 && (freeMinutes < 0 || freeMinutes <= 120)) continue;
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
        ordered.sort(Comparator.comparing(candidate -> candidate.state == StatusCalculator.State.IN_CLASS));
        List<SpaceAdapter.Item> items = new ArrayList<>();
        int suitableCount = 0;
        for (StudyRecommendation.Candidate candidate : ordered) {
            String subtitle = L10n.s(R.string.home_scope_datetime,
                    SpaceUi.subtitle(candidate.space), dateLabel(), TimeText.hhmm(minute));
            if (StudyRecommendation.available(candidate) && candidate.freeMinutes >= 30) suitableCount++;
            items.add(new SpaceAdapter.Item(candidate.space, candidate.state, subtitle,
                    availabilityHint(candidate, minute), crowdHint(candidate, now), recommendationHint(candidate, now),
                    studyPlanHint(candidate, dayStart, minute)));
        }
        adapter.setFavoriteIds(FavoritesStore.get(requireContext()).ids());
        adapter.setItems(items, publicScope);
        String location = building == null ? L10n.s(R.string.home_all_buildings) : building;
        String message = L10n.s(R.string.home_scope_datetime, location, dateLabel(), TimeText.hhmm(minute));
        if (minimumFreeMinutes > 0) {
            message += L10n.s(R.string.home_summary_minimum, TimeText.hhmm(minute),
                    windowEndLabel(minute + minimumFreeMinutes), durationLabel(), items.size());
        } else {
            message += L10n.s(publicScope ? R.string.home_summary_free_public : R.string.home_summary_free_room,
                    items.size(), suitableCount);
        }
        if (recommendationMode == StudyRecommendation.Mode.SPREAD)
            message += L10n.s(R.string.home_summary_spread_note);
        if (preferLowCrowd && !canUseCrowd()) message += L10n.s(R.string.home_summary_crowd_disabled);
        if (!publicScope) message += L10n.s(R.string.home_summary_study_plans);
        summary.setText(message);
        empty.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
        if (items.isEmpty()) {
            if (spaces.isEmpty()) {
                empty.setText(L10n.s(publicScope
                        ? R.string.home_empty_no_spaces_public : R.string.home_empty_no_spaces_room));
            } else if (results.candidateCount == 0) {
                empty.setText(L10n.s(publicScope
                        ? R.string.home_empty_no_match_public : R.string.home_empty_no_match_room));
            } else if (minimumFreeMinutes > 0
                    && minute + minimumFreeMinutes > StudyRecommendation.CALCULATION_LIMIT_MINUTE) {
                empty.setText(L10n.s(R.string.home_empty_cross_day));
            } else if (minimumFreeMinutes > 0) {
                empty.setText(L10n.s(R.string.home_empty_minimum, durationLabel()));
            } else {
                empty.setText(L10n.s(publicScope
                        ? R.string.home_empty_none_public : R.string.home_empty_none_room));
            }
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
        if (!StudyRecommendation.available(candidate)) return L10n.s(R.string.home_plan_unknown);
        if (!studyPlansReady) {
            return L10n.s(studyPlansFailed ? R.string.home_plan_failed : R.string.home_plan_loading);
        }
        int duration = minimumFreeMinutes > 0 ? minimumFreeMinutes : candidate.freeMinutes;
        int endMinute = Math.min(1440, minute + duration);
        long from = dayStart + minute * 60_000L, until = dayStart + endMinute * 60_000L;
        int people = PlanningIntervals.countStudyPeople(studyPlans, candidate.space.id, from, until);
        String range = L10n.s(R.string.home_time_range, TimeText.hhmm(minute), windowEndLabel(endMinute));
        return L10n.s(R.string.home_plan_hint, people, range);
    }

    private int freeMinutesFor(Space space, int day, int minute) {
        if ("CLASSROOM".equals(space.type) || space.isDiscussionArea() || repo.hasSchedule(space.id, day)) {
            return StudyRecommendation.consecutiveFreeMinutes(repo.lecturesOn(space.id, day), minute);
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
        if (candidate.state == StatusCalculator.State.IN_CLASS || candidate.freeMinutes <= 0) return null;
        boolean classroom = "CLASSROOM".equals(candidate.space.type) || candidate.space.isDiscussionArea();
        return L10n.s(classroom
                        ? R.string.home_availability_window_room : R.string.home_availability_window_public,
                TimeText.hhmm(minute), windowEndLabel(minute + candidate.freeMinutes));
    }

    private static String windowEndLabel(int minute) {
        if (minute == 1440) return "24:00";
        String time = TimeText.hhmm(minute);
        return minute > 1440 ? L10n.s(R.string.home_next_day, time) : time;
    }

    private String crowdHint(StudyRecommendation.Candidate candidate, long now) {
        if (!canUseCrowd() || !StudyRecommendation.freshCrowd(candidate.crowdLevel, candidate.crowdReportedAt, now)) {
            return L10n.s(R.string.home_crowd_unknown);
        }
        int level = candidate.crowdLevel == StudyRecommendation.CrowdLevel.LOW ? R.string.home_crowd_low
                : candidate.crowdLevel == StudyRecommendation.CrowdLevel.MEDIUM ? R.string.home_crowd_medium
                : R.string.home_crowd_high;
        long minutes = (now - candidate.crowdReportedAt) / 60000;
        String ago = minutes == 0
                ? L10n.s(R.string.home_crowd_just_now) : L10n.s(R.string.home_crowd_minutes_ago, minutes);
        return L10n.s(R.string.home_crowd_hint, L10n.s(level), ago);
    }

    private String recommendationHint(StudyRecommendation.Candidate candidate, long now) {
        if (!StudyRecommendation.available(candidate)) return null;
        boolean classroom = "CLASSROOM".equals(candidate.space.type) || candidate.space.isDiscussionArea();
        String reason = minimumFreeMinutes > 0
                ? L10n.s(R.string.home_reason_minimum, durationLabel())
                : candidate.freeMinutes >= 30
                        ? L10n.s(classroom ? R.string.home_reason_30_room : R.string.home_reason_30_public)
                        : L10n.s(R.string.home_reason_short);
        if (preferLowCrowd && canUseCrowd() && candidate.crowdLevel == StudyRecommendation.CrowdLevel.LOW
                && StudyRecommendation.freshCrowd(candidate.crowdLevel, candidate.crowdReportedAt, now)) {
            return L10n.s(R.string.home_reason_with_low_crowd, reason);
        }
        if (recommendationMode == StudyRecommendation.Mode.SPREAD) {
            return L10n.s(R.string.home_reason_with_spread, reason);
        }
        return reason;
    }

    private StatusCalculator.State stateAt(Space space, int day, int minute) {
        if ("CLASSROOM".equals(space.type) || space.isDiscussionArea() || repo.hasSchedule(space.id, day)) {
            return ClassroomSearch.stateAt(repo.lecturesOn(space.id, day), minute);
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
    private String dateButtonText() { return L10n.s(R.string.home_suffix_closed, dateLabel()); }
    private String timeButtonText() {
        String time = TimeText.hhmm(selectedMinute());
        return L10n.s(R.string.home_suffix_closed,
                queryNow ? L10n.s(R.string.home_time_now, time) : time);
    }
    private String dateLabel() {
        long date = queryNow ? TimeProvider.now() : selectedDate;
        Locale locale = AppLanguage.isEnglish(requireContext()) ? Locale.ENGLISH : Locale.SIMPLIFIED_CHINESE;
        SimpleDateFormat format = new SimpleDateFormat(L10n.s(R.string.home_date_pattern), locale);
        format.setTimeZone(CAMPUS_ZONE);
        return format.format(new Date(date));
    }

    @Override public void onSaveInstanceState(@NonNull Bundle state) {
        super.onSaveInstanceState(state);
        state.putString("building", building); state.putBoolean("public_scope", publicScope);
        state.putString("floor", floorCode); state.putString("keyword", keyword);
        state.putInt("public_type", publicType);
        state.putInt("capacity", minimumCapacity); state.putBoolean("whiteboard", whiteboard); state.putBoolean("projector", projector);
        state.putBoolean("query_now", queryNow); state.putLong("query_date", selectedDate); state.putInt("query_minute", queryMinute);
        state.putBoolean("show_notes", showNotes); state.putInt("minimum_free_minutes", minimumFreeMinutes);
        state.putBoolean("prefer_low_crowd", preferLowCrowd); state.putLong("recommendation_nonce", sessionNonce);
        state.putBoolean("advanced_expanded", advancedExpanded);
        state.putInt("duration_band", durationBand);
        state.putString("recommendation_mode", recommendationMode.name());
    }

    @Override public void onDestroyView() {
        if (header != null) { header.removeCallbacks(delayedSearch); header.removeCallbacks(minuteTicker); header.removeCallbacks(plansChanged); }
        invalidateStudyPlans();
        header = null;
        filtersHeader = null;
        super.onDestroyView();
    }

}
