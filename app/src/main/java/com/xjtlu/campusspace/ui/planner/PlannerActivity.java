package com.xjtlu.campusspace.ui.planner;

import android.app.DatePickerDialog;
import android.content.Context;
import android.content.Intent;
import android.content.DialogInterface;
import android.graphics.Rect;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import com.xjtlu.campusspace.ui.BaseActivity;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputLayout;
import com.xjtlu.campusspace.R;
import com.xjtlu.campusspace.core.ClassroomSearch;
import com.xjtlu.campusspace.core.PlanRecurrence;
import com.xjtlu.campusspace.core.TimeProvider;
import com.xjtlu.campusspace.core.TimeText;
import com.xjtlu.campusspace.data.LocalAuth;
import com.xjtlu.campusspace.data.PlanStore;
import com.xjtlu.campusspace.data.Repo;
import com.xjtlu.campusspace.data.entity.Space;
import com.xjtlu.campusspace.data.store.Rows;
import com.xjtlu.campusspace.i18n.AppLanguage;
import com.xjtlu.campusspace.i18n.L10n;
import com.xjtlu.campusspace.ui.SpaceUi;
import com.xjtlu.campusspace.ui.account.AccountActivity;
import com.xjtlu.campusspace.ui.widget.TimeWheelDialog;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.function.IntConsumer;

/** A local-account daily planner. Plans express intentions, never classroom reservations. */
public class PlannerActivity extends BaseActivity {
    public static final String EXTRA_SPACE_ID = "planner_space_id";
    public static final String EXTRA_STARTS_AT = "planner_starts_at";
    public static final String EXTRA_ENDS_AT = "planner_ends_at";
    private static final TimeZone CAMPUS_ZONE = TimeZone.getTimeZone("Asia/Shanghai");
    private static final int[][] COURSE_PERIODS = {{540, 660}, {660, 780}, {840, 960}, {960, 1080}, {1080, 1200}};
    private static final int[] COURSE_TYPE_LABELS = {R.string.planner_type_lecture, R.string.planner_type_lab,
            R.string.planner_type_tutorial, R.string.planner_type_seminar, R.string.planner_type_other};
    private static final int[] REPEAT_LABELS = {R.string.planner_repeat_once, R.string.planner_repeat_weekly,
            R.string.planner_repeat_fortnightly};
    private LocalAuth auth;
    private PlanStore store;
    private Repo repo;
    private PlannerState state;
    private PlanAdapter adapter;
    private TextView summary, emptyText, dateButton;
    private View empty;
    private ChipGroup week;
    private AlertDialog editor;
    private View editorView;
    private EditText titleInput, locationInput;
    private TextView editorError;
    private int generation;
    private boolean foreground;

    public static Intent createIntent(Context context, String spaceId, long startsAt, long endsAt) {
        return new Intent(context, PlannerActivity.class).putExtra(EXTRA_SPACE_ID, spaceId)
                .putExtra(EXTRA_STARTS_AT, startsAt).putExtra(EXTRA_ENDS_AT, endsAt);
    }

    public static final class Outcome {
        final boolean success;
        final String message, ownerId, savedSpaceId;
        Outcome(boolean success, String message, String ownerId, String savedSpaceId) {
            this.success = success; this.message = message; this.ownerId = ownerId; this.savedSpaceId = savedSpaceId;
        }
    }

    /** Save completion survives an Activity recreation without retaining views or Activity contexts. */
    public static class PlannerState extends ViewModel {
        final MutableLiveData<Outcome> completion = new MutableLiveData<>();
        Rows.PlannedActivity draft;
        long selectedDay, draftDay, originalSeriesDay, resultDay;
        int startMinute, endMinute;
        String editorOwnerId;
        boolean editorOpen, prefillConsumed, initialized, busy, customTime, manualLocation;

        void save(PlanStore store) {
            if (busy || draft == null) return;
            busy = true;
            String owner = editorOwnerId;
            store.save(draft.copy(), new PlanStore.Callback<Rows.PlannedActivity>() {
                @Override public void onSuccess(Rows.PlannedActivity value) {
                    busy = false; editorOpen = false; draft = null;
                    completion.setValue(new Outcome(true, L10n.s(R.string.planner_saved), owner, value.spaceId));
                }
                @Override public void onError(String message) {
                    busy = false; completion.setValue(new Outcome(false, message, owner, null));
                }
            });
        }

        void delete(PlanStore store) {
            if (busy || draft == null || draft.id == null || draft.id.isEmpty()) return;
            busy = true;
            String owner = editorOwnerId;
            store.delete(draft.id, new PlanStore.Callback<Void>() {
                @Override public void onSuccess(Void value) {
                    busy = false; editorOpen = false; draft = null;
                    completion.setValue(new Outcome(true, L10n.s(R.string.planner_cancelled), owner, null));
                }
                @Override public void onError(String message) {
                    busy = false; completion.setValue(new Outcome(false, message, owner, null));
                }
            });
        }
    }

    @Override protected void onCreate(@Nullable Bundle saved) {
        super.onCreate(saved);
        setContentView(R.layout.activity_planner);
        auth = LocalAuth.get(this); store = PlanStore.get(this); repo = Repo.get(this);
        state = new ViewModelProvider(this).get(PlannerState.class);
        if (!state.initialized) {
            state.initialized = true;
            state.selectedDay = saved == null ? dayStart(getIntent().getLongExtra(EXTRA_STARTS_AT, TimeProvider.now()))
                    : saved.getLong("selected_day", dayStart(TimeProvider.now()));
            if (saved != null) restoreDraft(saved);
        }
        ((MaterialToolbar)findViewById(R.id.planner_toolbar)).setNavigationOnClickListener(this::finishPage);
        summary = findViewById(R.id.planner_summary); emptyText = findViewById(R.id.planner_empty_text);
        dateButton = findViewById(R.id.planner_date); empty = findViewById(R.id.planner_empty);
        week = findViewById(R.id.planner_week);
        RecyclerView list = findViewById(R.id.planner_list);
        list.setLayoutManager(new LinearLayoutManager(this)); adapter = new PlanAdapter(); list.setAdapter(adapter);
        dateButton.setOnClickListener(this::chooseDate);
        findViewById(R.id.planner_today).setOnClickListener(this::selectToday);
        findViewById(R.id.planner_previous_week).setOnClickListener(this::previousWeek);
        findViewById(R.id.planner_next_week).setOnClickListener(this::nextWeek);
        findViewById(R.id.planner_add).setOnClickListener(this::addPlan);
        findViewById(R.id.planner_sign_in).setOnClickListener(this::signIn);
        findViewById(R.id.planner_retry).setOnClickListener(this::retry);
        state.completion.observe(this, this::onOutcome);
        renderDates();
    }

    @Override protected void onResume() { super.onResume(); foreground = true; refresh(); }
    @Override protected void onPause() { foreground = false; super.onPause(); }
    private void finishPage(View ignored) { finish(); }
    private void retry(View ignored) { refresh(); }
    private void signIn(View ignored) { startActivity(new Intent(this, AccountActivity.class)); }
    private boolean alive() { return !isFinishing() && !isDestroyed(); }

    private void refresh() {
        if (!alive()) return;
        final int request = ++generation;
        renderDates();
        auth.ensureLoaded(() -> {
            if (!active(request)) return;
            Rows.User user = auth.currentUser();
            if (state.editorOpen && user != null && !user.id.equals(state.editorOwnerId)) closeEditor(true);
            findViewById(R.id.planner_sign_in).setVisibility(user == null ? View.VISIBLE : View.GONE);
            findViewById(R.id.planner_retry).setVisibility(View.GONE);
            ((TextView)findViewById(R.id.planner_add)).setText(user == null
                    ? L10n.s(R.string.planner_add_after_sign_in) : L10n.s(R.string.planner_add_plan));
            if (user == null) {
                closeEditor(true); adapter.setItems(Collections.emptyList()); empty.setVisibility(View.VISIBLE);
                summary.setText(L10n.s(R.string.planner_guest_summary));
                emptyText.setText(L10n.s(R.string.planner_guest_empty));
                return;
            }
            summary.setText(L10n.s(R.string.planner_summary_reading_day));
            adapter.setItems(Collections.emptyList()); empty.setVisibility(View.GONE);
            store.loadMine(state.selectedDay, nextDay(state.selectedDay), new PlanStore.Callback<List<Rows.PlannedActivity>>() {
                @Override public void onSuccess(List<Rows.PlannedActivity> value) {
                    if (!sameUser(request, user.id)) return;
                    adapter.setItems(value); empty.setVisibility(value.isEmpty() ? View.VISIBLE : View.GONE);
                    emptyText.setText(L10n.s(R.string.planner_empty_day));
                    long study = 0, classes = 0;
                    for (Rows.PlannedActivity plan : value) {
                        long duration = Math.max(0, (plan.endsAt - plan.startsAt) / 60_000L);
                        if ("STUDY".equals(plan.kind)) study += duration; else classes += duration;
                    }
                    summary.setText(L10n.s(R.string.planner_summary_count, value.size(), classes, study));
                }
                @Override public void onError(String message) {
                    if (!sameUser(request, user.id)) return;
                    summary.setText(L10n.s(R.string.planner_summary_failed)); empty.setVisibility(View.VISIBLE); emptyText.setText(message);
                    findViewById(R.id.planner_retry).setVisibility(View.VISIBLE);
                }
            });
            repo.ensureLoaded(() -> {
                if (!sameUser(request, user.id)) return;
                adapter.notifyDataSetChanged();
                if (state.editorOpen) showEditor();
                else consumePrefill(user.id);
            });
        });
    }

    private void consumePrefill(String userId) {
        if (!foreground || state.prefillConsumed || !getIntent().hasExtra(EXTRA_SPACE_ID)) return;
        state.prefillConsumed = true;
        long start = getIntent().getLongExtra(EXTRA_STARTS_AT, 0), end = getIntent().getLongExtra(EXTRA_ENDS_AT, 0);
        if (start <= 0 || end <= start || end > nextDay(dayStart(start))) {
            Toast.makeText(this, L10n.s(R.string.planner_prefill_unavailable), Toast.LENGTH_SHORT).show(); return;
        }
        newDraft(userId);
        state.draftDay = dayStart(start); state.selectedDay = state.draftDay;
        state.startMinute = minuteOfDay(start); state.endMinute = end == nextDay(state.draftDay) ? 1440 : minuteOfDay(end);
        Space space = repo.spaceOf(getIntent().getStringExtra(EXTRA_SPACE_ID));
        if (space != null && isClassroom(space)) state.draft.spaceId = space.id;
        state.draft.title = L10n.s(R.string.planner_default_study_title);
        renderDates(); showEditor();
    }

    private boolean active(int request) { return alive() && request == generation; }
    private boolean sameUser(int request, String ownerId) {
        Rows.User user = auth.currentUser();
        return active(request) && user != null && ownerId.equals(user.id);
    }

    private void renderDates() {
        dateButton.setText(L10n.s(R.string.planner_date_dropdown,
                dateText(state.selectedDay, "M月d日 EEEE", "MMM d, EEEE")));
        week.removeAllViews();
        Calendar calendar = calendar(state.selectedDay);
        int iso = calendar.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY ? 7 : calendar.get(Calendar.DAY_OF_WEEK) - 1;
        calendar.add(Calendar.DAY_OF_MONTH, 1 - iso);
        for (int i = 0; i < 7; i++) {
            long date = calendar.getTimeInMillis();
            Chip chip = new Chip(this); chip.setText(dateText(date, "E d日", "EEE d")); chip.setCheckable(true);
            chip.setChecked(date == state.selectedDay); chip.setTag(date); chip.setOnClickListener(this::selectDay);
            week.addView(chip); calendar.add(Calendar.DAY_OF_MONTH, 1);
        }
    }

    private void selectDay(View view) { state.selectedDay = (Long)view.getTag(); refresh(); }
    private void selectToday(View ignored) { state.selectedDay = dayStart(TimeProvider.now()); refresh(); }
    private void previousWeek(View ignored) { moveWeek(-7); }
    private void nextWeek(View ignored) { moveWeek(7); }
    private void moveWeek(int days) {
        Calendar calendar = calendar(state.selectedDay); calendar.add(Calendar.DAY_OF_MONTH, days);
        state.selectedDay = calendar.getTimeInMillis(); refresh();
    }
    private void chooseDate(View ignored) {
        Calendar calendar = calendar(state.selectedDay);
        new DatePickerDialog(this, (picker, year, month, day) -> {
            state.selectedDay = dateOf(year, month, day); refresh();
        }, calendar.get(Calendar.YEAR), calendar.get(Calendar.MONTH), calendar.get(Calendar.DAY_OF_MONTH)).show();
    }

    private void addPlan(View ignored) {
        Rows.User user = auth.currentUser();
        if (user == null) { signIn(ignored); return; }
        if (state.busy) return;
        newDraft(user.id); showEditor();
    }

    private void newDraft(String userId) {
        state.draft = new Rows.PlannedActivity(); state.draft.kind = "STUDY";
        state.draft.title = L10n.s(R.string.planner_default_study_title);
        state.draftDay = state.selectedDay;
        state.originalSeriesDay = 0;
        state.customTime = false;
        state.manualLocation = false;
        int now = minuteOfDay(TimeProvider.now());
        state.startMinute = state.selectedDay == dayStart(TimeProvider.now()) ? Math.min(1430, ((now + 4) / 5) * 5) : 9 * 60;
        state.endMinute = Math.min(1440, state.startMinute + 60);
        state.editorOwnerId = userId; state.editorOpen = true;
    }

    private void editPlan(Rows.PlannedActivity plan) {
        Rows.User user = auth.currentUser();
        if (user == null || state.busy) return;
        state.draft = plan.copy();
        state.draftDay = dayStart(plan.seriesStartsAt == 0 ? plan.startsAt : plan.seriesStartsAt);
        state.originalSeriesDay = plan.repeatWeeks == 0 ? 0 : state.draftDay;
        state.startMinute = minuteOfDay(plan.startsAt);
        state.endMinute = plan.endsAt == nextDay(dayStart(plan.startsAt)) ? 1440 : minuteOfDay(plan.endsAt);
        state.customTime = !isPresetPeriod();
        state.manualLocation = isCourseDraft() && plan.spaceId == null && !plan.locationText.isEmpty();
        state.editorOwnerId = user.id; state.editorOpen = true; showEditor();
    }

    private void showEditor() {
        if (!alive() || !foreground || editor != null || !state.editorOpen || state.draft == null) return;
        Rows.User user = auth.currentUser();
        if (user == null || !user.id.equals(state.editorOwnerId)) { closeEditor(true); return; }
        editorView = getLayoutInflater().inflate(R.layout.dialog_planned_activity, null);
        titleInput = editorView.findViewById(R.id.plan_editor_title);
        locationInput = editorView.findViewById(R.id.plan_editor_location);
        editorError = editorView.findViewById(R.id.plan_editor_error);
        titleInput.setText(state.draft.title); locationInput.setText(state.draft.locationText);
        MaterialButtonToggleGroup kinds = editorView.findViewById(R.id.plan_editor_kind);
        kinds.check("CLASS".equals(state.draft.kind) ? R.id.plan_editor_class : R.id.plan_editor_study);
        kinds.addOnButtonCheckedListener(this::selectKind);
        editorView.findViewById(R.id.plan_editor_date).setOnClickListener(this::chooseEditorDate);
        editorView.findViewById(R.id.plan_editor_start).setOnClickListener(this::chooseStart);
        editorView.findViewById(R.id.plan_editor_end).setOnClickListener(this::chooseEnd);
        editorView.findViewById(R.id.plan_editor_space).setOnClickListener(this::chooseSpace);
        editorView.findViewById(R.id.plan_editor_course_type).setOnClickListener(this::chooseCourseType);
        editorView.findViewById(R.id.plan_editor_preset).setOnClickListener(this::choosePeriod);
        editorView.findViewById(R.id.plan_editor_repeat).setOnClickListener(this::chooseRepeat);
        editorView.findViewById(R.id.plan_editor_repeat_end).setOnClickListener(this::chooseRepeatEnd);
        int title = isNewDraft() ? R.string.planner_add_title : state.originalSeriesDay != 0
                ? R.string.planner_edit_series : R.string.planner_edit_title;
        AlertDialog.Builder builder = new MaterialAlertDialogBuilder(this)
                .setTitle(L10n.s(title))
                .setView(editorView).setPositiveButton(L10n.s(R.string.planner_save), null)
                .setNegativeButton(L10n.s(R.string.planner_cancel), this::cancelEditor);
        if (!isNewDraft()) builder.setNeutralButton(L10n.s(R.string.planner_delete), null);
        editor = builder.create(); editor.setOnCancelListener(this::cancelEditor);
        editor.setOnDismissListener(dialog -> { editor = null; editorView = null; });
        editor.show();
        editor.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(this::saveDraft);
        if (!isNewDraft()) editor.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(this::confirmDelete);
        bindEditor();
    }

    private boolean isNewDraft() { return state.draft.id == null || state.draft.id.isEmpty(); }
    private boolean isCourseDraft() { return "CLASS".equals(state.draft.kind); }
    private void selectKind(MaterialButtonToggleGroup group, int id, boolean checked) {
        if (!checked || state.draft == null) return;
        captureDraft(); state.draft.kind = id == R.id.plan_editor_class ? "CLASS" : "STUDY";
        String defaultTitle = L10n.s(R.string.planner_default_study_title);
        if (isCourseDraft() && state.draft.courseType.isEmpty()) {
            state.draft.courseType = PlanRecurrence.COURSE_TYPES.get(0);
            if (isNewDraft()) {
                state.draft.repeatWeeks = 1;
                setPeriod(0);
            } else state.customTime = !isPresetPeriod();
        }
        if (isCourseDraft() && defaultTitle.equals(titleInput.getText().toString().trim())) titleInput.setText("");
        if ("STUDY".equals(state.draft.kind) && titleInput.getText().toString().trim().isEmpty()) titleInput.setText(defaultTitle);
        bindEditor();
    }

    private void bindEditor() {
        if (editorView == null || state.draft == null) return;
        boolean course = isCourseDraft();
        boolean repeating = course && state.draft.repeatWeeks > 0;
        TextInputLayout title = editorView.findViewById(R.id.plan_editor_title_wrap);
        title.setHint(L10n.s(course ? R.string.planner_course_name : R.string.planner_study_name));
        editorDropdown(R.id.plan_editor_date, L10n.s(repeating ? R.string.planner_first_class : R.string.planner_dated,
                dateText(state.draftDay, "M月d日 E", "MMM d, EEE")));
        editorView.findViewById(R.id.plan_editor_course_type).setVisibility(course ? View.VISIBLE : View.GONE);
        editorDropdown(R.id.plan_editor_course_type, L10n.s(R.string.planner_course_type_field,
                courseTypeLabel(state.draft.courseType)));
        editorView.findViewById(R.id.plan_editor_preset).setVisibility(course ? View.VISIBLE : View.GONE);
        String hours = timeRange(state.startMinute, state.endMinute);
        editorDropdown(R.id.plan_editor_preset, state.customTime
                ? L10n.s(R.string.planner_custom_period_value, hours) : hours);
        editorView.findViewById(R.id.plan_editor_custom_times).setVisibility(!course || state.customTime ? View.VISIBLE : View.GONE);
        ((TextView)editorView.findViewById(R.id.plan_editor_start)).setText(
                L10n.s(R.string.planner_start_time, TimeText.hhmm(state.startMinute)));
        ((TextView)editorView.findViewById(R.id.plan_editor_end)).setText(
                L10n.s(R.string.planner_end_time, endLabel(state.endMinute)));
        Space space = state.draft.spaceId == null ? null : repo.spaceOf(state.draft.spaceId);
        ((TextView) editorView.findViewById(R.id.plan_editor_space_label)).setText(
                L10n.s(course ? R.string.planner_course_location : R.string.planner_study_location));
        String spaceLabel = space != null ? SpaceUi.locationSummary(space.name, space.floorCode, "")
                : state.draft.spaceId != null ? state.draft.spaceId
                : course ? L10n.s(state.manualLocation ? R.string.planner_manual_location : R.string.planner_choose_room)
                : L10n.s(R.string.planner_pending_room);
        editorDropdown(R.id.plan_editor_space, spaceLabel);
        editorView.findViewById(R.id.plan_editor_location_wrap).setVisibility(
                course && state.draft.spaceId == null && state.manualLocation ? View.VISIBLE : View.GONE);
        editorView.findViewById(R.id.plan_editor_recurrence).setVisibility(course ? View.VISIBLE : View.GONE);
        editorDropdown(R.id.plan_editor_repeat, L10n.s(REPEAT_LABELS[state.draft.repeatWeeks]));
        editorView.findViewById(R.id.plan_editor_repeat_end).setVisibility(repeating ? View.VISIBLE : View.GONE);
        editorDropdown(R.id.plan_editor_repeat_end, state.draft.repeatUntil == 0
                ? L10n.s(R.string.planner_repeat_unlimited)
                : L10n.s(R.string.planner_repeat_end_value,
                        dateText(state.draft.repeatUntil - 1, "yyyy年M月d日", "MMM d, yyyy")));
        setEditorBusy();
    }

    private void editorDropdown(int id, String label) {
        ((TextView) editorView.findViewById(id)).setText(L10n.s(R.string.planner_date_dropdown, label));
    }

    private void chooseEditorDate(View ignored) {
        if (!isCourseDraft()) {
            showEditorCalendar();
            return;
        }
        Calendar calendar = calendar(state.draftDay);
        int offset = (calendar.get(Calendar.DAY_OF_WEEK) + 5) % 7;
        calendar.add(Calendar.DAY_OF_MONTH, -offset);
        long[] dates = new long[7];
        String[] options = new String[dates.length + 1];
        for (int i = 0; i < dates.length; i++) {
            dates[i] = calendar.getTimeInMillis();
            options[i] = dateText(dates[i], "EEEE · M月d日", "EEEE · MMM d");
            calendar.add(Calendar.DAY_OF_MONTH, 1);
        }
        options[dates.length] = L10n.s(R.string.planner_other_date);
        showChoice(R.string.planner_choose_weekday, options, offset, which -> {
            if (which == dates.length) showEditorCalendar();
            else { state.draftDay = dates[which]; bindEditor(); }
        });
    }

    private void showEditorCalendar() {
        showCalendar(state.draftDay, (picker, year, month, day) -> {
            state.draftDay = dateOf(year, month, day); bindEditor();
        }).show();
    }

    private DatePickerDialog showCalendar(long date, DatePickerDialog.OnDateSetListener listener) {
        Calendar day = calendar(date);
        return new DatePickerDialog(this, listener, day.get(Calendar.YEAR), day.get(Calendar.MONTH),
                day.get(Calendar.DAY_OF_MONTH));
    }

    private void chooseCourseType(View ignored) {
        showChoice(R.string.planner_choose_type, labels(COURSE_TYPE_LABELS),
                PlanRecurrence.COURSE_TYPES.indexOf(state.draft.courseType), which -> {
                    state.draft.courseType = PlanRecurrence.COURSE_TYPES.get(which);
                    bindEditor();
                });
    }

    private void chooseRepeat(View ignored) {
        showChoice(R.string.planner_repeat, labels(REPEAT_LABELS), state.draft.repeatWeeks, which -> {
            state.draft.repeatWeeks = which;
            bindEditor();
        });
    }

    private void chooseRepeatEnd(View ignored) {
        long initial = state.draft.repeatUntil == 0 ? state.draftDay : state.draft.repeatUntil - 1;
        DatePickerDialog dialog = showCalendar(initial, (picker, year, month, day) -> {
            state.draft.repeatUntil = nextDay(dateOf(year, month, day));
            bindEditor();
        });
        dialog.setTitle(L10n.s(R.string.planner_repeat_end));
        dialog.setButton(DialogInterface.BUTTON_NEUTRAL, L10n.s(R.string.planner_repeat_unlimited), (ignoredDialog, which) -> {
            state.draft.repeatUntil = 0;
            bindEditor();
        });
        dialog.show();
    }

    private int selectedPeriod() {
        for (int i = 0; i < COURSE_PERIODS.length; i++) {
            if (state.startMinute == COURSE_PERIODS[i][0] && state.endMinute == COURSE_PERIODS[i][1]) return i;
        }
        return -1;
    }

    private boolean isPresetPeriod() { return selectedPeriod() >= 0; }

    private void setPeriod(int period) {
        state.startMinute = COURSE_PERIODS[period][0];
        state.endMinute = COURSE_PERIODS[period][1];
        state.customTime = false;
    }

    private void choosePeriod(View ignored) {
        String[] options = new String[COURSE_PERIODS.length + 1];
        for (int i = 0; i < COURSE_PERIODS.length; i++) {
            options[i] = timeRange(COURSE_PERIODS[i][0], COURSE_PERIODS[i][1]);
        }
        options[COURSE_PERIODS.length] = L10n.s(R.string.planner_custom_period);
        showChoice(R.string.planner_choose_period, options,
                state.customTime ? COURSE_PERIODS.length : selectedPeriod(), which -> {
                    if (which == COURSE_PERIODS.length) state.customTime = true;
                    else setPeriod(which);
                    bindEditor();
                });
    }

    private void showChoice(int title, String[] labels, int selected, IntConsumer onChoice) {
        new MaterialAlertDialogBuilder(this).setTitle(title)
                .setSingleChoiceItems(labels, selected, (dialog, which) -> {
                    dialog.dismiss(); onChoice.accept(which);
                })
                .setNegativeButton(R.string.planner_cancel, null).show();
    }
    private void chooseStart(View ignored) {
        TimeWheelDialog.builder(this, R.string.planner_choose_start_time, state.startMinute, selected -> {
            state.startMinute = selected;
            bindEditor();
        }).show();
    }

    private void chooseEnd(View ignored) {
        TimeWheelDialog.builder(this, R.string.planner_choose_end_time, state.endMinute % 1440, selected -> {
            state.endMinute = selected == 0 ? 1440 : selected;
            bindEditor();
        }).show();
    }

    private void chooseSpace(View ignored) {
        boolean course = isCourseDraft();
        new PlannerRoomPicker(this, repo.allSpaces(), state.editorOwnerId).show(course, space -> {
            state.draft.spaceId = space.id;
            state.manualLocation = false;
            locationInput.setText("");
            bindEditor();
        }, () -> {
            state.draft.spaceId = null;
            state.manualLocation = course;
            bindEditor();
        });
    }

    private void captureDraft() {
        if (state == null || state.draft == null || editorView == null) return;
        state.draft.title = titleInput.getText() == null ? "" : titleInput.getText().toString().trim();
        state.draft.locationText = "CLASS".equals(state.draft.kind) && state.draft.spaceId == null
                ? locationInput.getText().toString().trim() : "";
        state.draft.startsAt = atMinute(state.draftDay, state.startMinute);
        state.draft.endsAt = atMinute(state.draftDay, state.endMinute);
    }

    private void saveDraft(View ignored) {
        if (state.busy || state.draft == null) return;
        Rows.User user = auth.currentUser();
        if (user == null || !user.id.equals(state.editorOwnerId)) { closeEditor(true); refresh(); return; }
        captureDraft();
        if (state.draft.title.isEmpty()) { showEditorError(L10n.s(R.string.planner_error_title_required)); return; }
        if (state.endMinute <= state.startMinute) { showEditorError(L10n.s(R.string.planner_error_end_before_start)); return; }
        if (isCourseDraft() && state.draft.repeatWeeks > 0 && state.draft.repeatUntil != 0
                && state.draft.repeatUntil <= state.draftDay) {
            showEditorError(L10n.s(R.string.planner_error_repeat_end));
            return;
        }
        state.resultDay = state.originalSeriesDay != 0 && state.originalSeriesDay == state.draftDay
                && isCourseDraft() && state.draft.repeatWeeks > 0 ? state.selectedDay : state.draftDay;
        editorError.setVisibility(View.GONE); state.save(store); setEditorBusy();
    }

    private void confirmDelete(View ignored) {
        if (state.busy) return;
        new MaterialAlertDialogBuilder(this).setTitle(state.originalSeriesDay != 0
                        ? R.string.planner_delete_series_title : R.string.planner_delete_title)
                .setPositiveButton(L10n.s(R.string.planner_delete), (dialog, which) -> {
                    state.resultDay = state.selectedDay; state.delete(store); setEditorBusy();
                })
                .setNegativeButton(L10n.s(R.string.planner_keep), null).show();
    }

    private void setEditorBusy() {
        if (editor == null) return;
        boolean enabled = !state.busy;
        editor.setCancelable(enabled); editor.setCanceledOnTouchOutside(enabled);
        for (int button : new int[]{AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEGATIVE, AlertDialog.BUTTON_NEUTRAL})
            if (editor.getButton(button) != null) editor.getButton(button).setEnabled(enabled);
        editor.getButton(AlertDialog.BUTTON_POSITIVE).setText(enabled
                ? L10n.s(R.string.planner_save) : L10n.s(R.string.planner_saving));
        for (int id : new int[]{R.id.plan_editor_class, R.id.plan_editor_study, R.id.plan_editor_title,
                R.id.plan_editor_location, R.id.plan_editor_date, R.id.plan_editor_start, R.id.plan_editor_end,
                R.id.plan_editor_space, R.id.plan_editor_course_type, R.id.plan_editor_preset,
                R.id.plan_editor_repeat, R.id.plan_editor_repeat_end})
            editorView.findViewById(id).setEnabled(enabled);
    }

    private void onOutcome(Outcome outcome) {
        if (outcome == null || !alive()) return;
        state.completion.setValue(null);
        Rows.User current = auth.currentUser();
        if (current == null || !current.id.equals(outcome.ownerId)) { closeEditor(true); refresh(); return; }
        if (outcome.success) {
            PlannerRoomPicker.remember(this, outcome.ownerId, outcome.savedSpaceId);
            state.selectedDay = state.resultDay; closeEditor(false);
            Toast.makeText(this, outcome.message, Toast.LENGTH_SHORT).show(); refresh();
        } else { showEditorError(outcome.message); setEditorBusy(); }
    }

    private void showEditorError(String message) {
        if (editorError != null && editor != null) {
            editorError.setText(message == null ? L10n.s(R.string.planner_error_save) : message); editorError.setVisibility(View.VISIBLE);
            TextView error = editorError;
            error.post(() -> error.requestRectangleOnScreen(new Rect(0, 0, error.getWidth(), error.getHeight())));
        } else Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }
    private void cancelEditor(android.content.DialogInterface ignored) { if (!state.busy) closeEditor(true); }
    private void cancelEditor(android.content.DialogInterface ignored, int which) { cancelEditor(ignored); }
    private void closeEditor(boolean discard) {
        if (discard) { state.editorOpen = false; state.draft = null; }
        if (editor != null) { editor.dismiss(); editor = null; editorView = null; }
    }

    private void openSpace(Rows.PlannedActivity plan) {
        Space space = plan.spaceId == null ? null : repo.spaceOf(plan.spaceId);
        if (space == null) return;
        SpaceUi.open(this, space, ClassroomSearch.dayOffset(dayStart(plan.startsAt), TimeProvider.now()), minuteOfDay(plan.startsAt));
    }

    private final class PlanAdapter extends RecyclerView.Adapter<PlanHolder> {
        private final List<Rows.PlannedActivity> items = new ArrayList<>();
        void setItems(List<Rows.PlannedActivity> list) { items.clear(); items.addAll(list); notifyDataSetChanged(); }
        @NonNull @Override public PlanHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            return new PlanHolder(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_planned_activity, parent, false));
        }
        @Override public void onBindViewHolder(@NonNull PlanHolder holder, int position) {
            Rows.PlannedActivity plan = items.get(position);
            holder.time.setText(L10n.s(R.string.planner_time_range, format(plan.startsAt, "HH:mm"),
                    plan.endsAt == nextDay(dayStart(plan.startsAt)) ? "24:00" : format(plan.endsAt, "HH:mm")));
            String kind = "STUDY".equals(plan.kind) ? L10n.s(R.string.planner_kind_study_plan)
                    : plan.courseType.isEmpty() ? L10n.s(R.string.planner_kind_class_plan) : courseTypeLabel(plan.courseType);
            holder.kind.setText(plan.repeatWeeks == 0 ? kind
                    : L10n.s(R.string.planner_kind_with_repeat, kind, L10n.s(REPEAT_LABELS[plan.repeatWeeks])));
            holder.kind.setTextColor("STUDY".equals(plan.kind) ? 0xFF00856A : 0xFF3268B8);
            holder.title.setText(plan.title);
            Space space = plan.spaceId == null ? null : repo.spaceOf(plan.spaceId);
            holder.location.setText(space != null
                    ? L10n.s(R.string.planner_location_with_space, space.name, SpaceUi.subtitle(space))
                    : plan.spaceId != null ? (plan.locationText == null || plan.locationText.isEmpty()
                    ? L10n.s(R.string.planner_space_data_unavailable) : plan.locationText)
                    : "STUDY".equals(plan.kind) ? L10n.s(R.string.planner_pending_room)
                    : plan.locationText == null || plan.locationText.isEmpty()
                    ? L10n.s(R.string.planner_location_missing) : plan.locationText);
            holder.space.setVisibility(space == null ? View.GONE : View.VISIBLE);
            holder.space.setOnClickListener(view -> openSpace(plan));
            holder.itemView.setOnClickListener(view -> editPlan(plan));
        }
        @Override public int getItemCount() { return items.size(); }
    }
    private static class PlanHolder extends RecyclerView.ViewHolder {
        final TextView time, kind, title, location; final View space;
        PlanHolder(View view) {
            super(view); time = view.findViewById(R.id.plan_item_time); kind = view.findViewById(R.id.plan_item_kind);
            title = view.findViewById(R.id.plan_item_title); location = view.findViewById(R.id.plan_item_location);
            space = view.findViewById(R.id.plan_item_space);
        }
    }

    @Override protected void onSaveInstanceState(@NonNull Bundle out) {
        captureDraft(); out.putLong("selected_day", state.selectedDay); out.putBoolean("prefill_consumed", state.prefillConsumed);
        out.putBoolean("editor_open", state.editorOpen); out.putString("editor_owner", state.editorOwnerId);
        if (state.draft != null) {
            Rows.PlannedActivity draft = state.draft;
            out.putString("draft_id", draft.id); out.putString("draft_space", draft.spaceId);
            out.putString("draft_kind", draft.kind); out.putString("draft_title", draft.title); out.putString("draft_location", draft.locationText);
            out.putString("draft_course_type", draft.courseType); out.putInt("draft_repeat_weeks", draft.repeatWeeks);
            out.putLong("draft_repeat_until", draft.repeatUntil); out.putLong("draft_series_day", state.originalSeriesDay);
            out.putBoolean("draft_custom_time", state.customTime); out.putBoolean("draft_manual_location", state.manualLocation);
            out.putLong("draft_day", state.draftDay); out.putInt("draft_start", state.startMinute); out.putInt("draft_end", state.endMinute);
        }
        super.onSaveInstanceState(out);
    }
    private void restoreDraft(Bundle saved) {
        state.prefillConsumed = saved.getBoolean("prefill_consumed"); state.editorOpen = saved.getBoolean("editor_open");
        state.editorOwnerId = saved.getString("editor_owner");
        if (!state.editorOpen) return;
        state.draft = new Rows.PlannedActivity(); state.draft.id = saved.getString("draft_id", "");
        state.draft.spaceId = saved.getString("draft_space"); state.draft.kind = saved.getString("draft_kind", "STUDY");
        state.draft.title = saved.getString("draft_title", L10n.s(R.string.planner_default_study_title));
        state.draft.locationText = saved.getString("draft_location", "");
        state.draft.courseType = saved.getString("draft_course_type", "");
        state.draft.repeatWeeks = saved.getInt("draft_repeat_weeks"); state.draft.repeatUntil = saved.getLong("draft_repeat_until");
        state.originalSeriesDay = saved.getLong("draft_series_day");
        state.customTime = saved.getBoolean("draft_custom_time"); state.manualLocation = saved.getBoolean("draft_manual_location");
        state.draftDay = saved.getLong("draft_day", state.selectedDay); state.startMinute = saved.getInt("draft_start", 540); state.endMinute = saved.getInt("draft_end", 600);
    }
    @Override protected void onDestroy() {
        captureDraft();
        if (editor != null) { editor.setOnDismissListener(null); editor.dismiss(); editor = null; editorView = null; }
        generation++; super.onDestroy();
    }

    private static boolean isClassroom(Space space) { return "CLASSROOM".equals(space.type) || space.isDiscussionArea(); }
    private static Calendar calendar(long timestamp) { Calendar calendar = Calendar.getInstance(CAMPUS_ZONE); calendar.setTimeInMillis(timestamp); return calendar; }
    private static long dayStart(long timestamp) {
        Calendar calendar = calendar(timestamp); calendar.set(Calendar.HOUR_OF_DAY, 0); calendar.set(Calendar.MINUTE, 0);
        calendar.set(Calendar.SECOND, 0); calendar.set(Calendar.MILLISECOND, 0); return calendar.getTimeInMillis();
    }
    private static long nextDay(long day) { Calendar calendar = calendar(day); calendar.add(Calendar.DAY_OF_MONTH, 1); return calendar.getTimeInMillis(); }
    private static long atMinute(long day, int minute) { Calendar calendar = calendar(day); calendar.add(Calendar.MINUTE, minute); return calendar.getTimeInMillis(); }
    private static int minuteOfDay(long time) { Calendar calendar = calendar(time); return calendar.get(Calendar.HOUR_OF_DAY) * 60 + calendar.get(Calendar.MINUTE); }
    private static long dateOf(int year, int month, int day) { Calendar calendar = Calendar.getInstance(CAMPUS_ZONE); calendar.clear(); calendar.set(year, month, day); return calendar.getTimeInMillis(); }
    private static String format(long timestamp, String pattern) { SimpleDateFormat format = new SimpleDateFormat(pattern, Locale.CHINA); format.setTimeZone(CAMPUS_ZONE); return format.format(new Date(timestamp)); }
    /** 日期文案随界面语言切换 pattern 与 Locale；英文界面不能沿用中文 pattern。 */
    private String dateText(long timestamp, String chinesePattern, String englishPattern) {
        boolean english = AppLanguage.isEnglish(this);
        SimpleDateFormat formatter = new SimpleDateFormat(english ? englishPattern : chinesePattern,
                AppLanguage.localeOf(english ? AppLanguage.EN : AppLanguage.ZH));
        formatter.setTimeZone(CAMPUS_ZONE);
        return formatter.format(new Date(timestamp));
    }
    private static String endLabel(int minute) { return minute == 1440 ? "24:00" : TimeText.hhmm(minute); }
    private static String timeRange(int start, int end) {
        return L10n.s(R.string.planner_time_range, TimeText.hhmm(start), endLabel(end));
    }

    private static String courseTypeLabel(String type) {
        int index = PlanRecurrence.COURSE_TYPES.indexOf(type);
        return L10n.s(index < 0 ? R.string.planner_choose_type : COURSE_TYPE_LABELS[index]);
    }

    private static String[] labels(int[] resources) {
        String[] result = new String[resources.length];
        for (int i = 0; i < resources.length; i++) result[i] = L10n.s(resources[i]);
        return result;
    }
}
