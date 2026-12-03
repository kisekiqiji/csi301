package com.xjtlu.campusspace.ui.demo;

import android.app.DatePickerDialog;
import android.os.Bundle;
import android.view.View;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;
import com.xjtlu.campusspace.ui.BaseActivity;

import com.google.android.material.appbar.MaterialToolbar;
import com.xjtlu.campusspace.R;
import com.xjtlu.campusspace.core.DemoClock;
import com.xjtlu.campusspace.core.TimeProvider;
import com.xjtlu.campusspace.i18n.AppLanguage;
import com.xjtlu.campusspace.i18n.L10n;
import com.xjtlu.campusspace.ui.widget.TimeWheelDialog;

import java.util.Calendar;
import java.util.TimeZone;

/** 答辩演示用：拨表、快速场景与演示数据重建。 */
public class DemoConsoleActivity extends BaseActivity {
    private static final TimeZone CAMPUS_ZONE = TimeZone.getTimeZone("Asia/Shanghai");
    private static final String STATE_CUSTOM = "custom_time";

    private final Calendar custom = Calendar.getInstance(CAMPUS_ZONE);
    private TextView mode, demoNow, realNow, hint, message;
    private ProgressBar progress;
    private View[] actions;
    private View customDate, customTime;
    private boolean busy;

    @Override protected void onCreate(@Nullable Bundle saved) {
        super.onCreate(saved);
        setContentView(R.layout.activity_demo_console);
        ((MaterialToolbar) findViewById(R.id.toolbar)).setNavigationOnClickListener(v -> finish());

        mode = findViewById(R.id.tv_mode);
        demoNow = findViewById(R.id.tv_demo_now);
        realNow = findViewById(R.id.tv_real_now);
        hint = findViewById(R.id.tv_hint);
        message = findViewById(R.id.tv_message);
        progress = findViewById(R.id.progress);
        customDate = findViewById(R.id.btn_custom_date);
        customTime = findViewById(R.id.btn_custom_time);
        actions = new View[]{
                findViewById(R.id.btn_preset_class), findViewById(R.id.btn_preset_noon),
                findViewById(R.id.btn_preset_afternoon), findViewById(R.id.btn_preset_evening),
                findViewById(R.id.btn_preset_tomorrow), findViewById(R.id.btn_preset_weekend),
                findViewById(R.id.btn_apply), findViewById(R.id.btn_restore), findViewById(R.id.btn_rebuild)
        };

        if (saved != null) custom.setTimeInMillis(saved.getLong(STATE_CUSTOM, custom.getTimeInMillis()));
        else resetCustomTo(TimeProvider.now());

        findViewById(R.id.btn_preset_class).setOnClickListener(v -> preset(0, 10, 30));
        findViewById(R.id.btn_preset_noon).setOnClickListener(v -> preset(0, 12, 30));
        findViewById(R.id.btn_preset_afternoon).setOnClickListener(v -> preset(0, 14, 30));
        findViewById(R.id.btn_preset_evening).setOnClickListener(v -> preset(0, 19, 30));
        findViewById(R.id.btn_preset_tomorrow).setOnClickListener(v -> preset(1, 10, 30));
        findViewById(R.id.btn_preset_weekend).setOnClickListener(v -> weekendPreset());
        customDate.setOnClickListener(v -> pickDate());
        customTime.setOnClickListener(v -> pickTime());
        findViewById(R.id.btn_apply).setOnClickListener(v -> applyCustom());
        findViewById(R.id.btn_restore).setOnClickListener(v -> restoreReal());
        findViewById(R.id.btn_rebuild).setOnClickListener(v -> rebuildSnapshots());

        refreshLabels();
        updateCustomLabels();
    }

    private void preset(int dayOffset, int hour, int minute) {
        if (busy) return;
        Calendar target = Calendar.getInstance(CAMPUS_ZONE);
        target.setTimeInMillis(TimeProvider.now());
        target.add(Calendar.DAY_OF_MONTH, dayOffset);
        target.set(Calendar.HOUR_OF_DAY, hour);
        target.set(Calendar.MINUTE, minute);
        target.set(Calendar.SECOND, 0);
        target.set(Calendar.MILLISECOND, 0);
        applyTime(target.getTimeInMillis());
    }

    private void weekendPreset() {
        if (busy) return;
        Calendar target = Calendar.getInstance(CAMPUS_ZONE);
        target.setTimeInMillis(TimeProvider.now());
        int dow = target.get(Calendar.DAY_OF_WEEK);
        int daysUntilSaturday = (Calendar.SATURDAY - dow + 7) % 7;
        target.add(Calendar.DAY_OF_MONTH, daysUntilSaturday);
        target.set(Calendar.HOUR_OF_DAY, 14);
        target.set(Calendar.MINUTE, 0);
        target.set(Calendar.SECOND, 0);
        target.set(Calendar.MILLISECOND, 0);
        applyTime(target.getTimeInMillis());
    }

    private void applyCustom() {
        if (busy) return;
        custom.set(Calendar.SECOND, 0);
        custom.set(Calendar.MILLISECOND, 0);
        applyTime(custom.getTimeInMillis());
    }

    private void applyTime(long timestamp) {
        resetCustomTo(timestamp);
        setBusy(true, L10n.s(R.string.demo_busy_apply));
        DemoController.apply(this, timestamp, this::afterRebuild);
    }

    private void restoreReal() {
        if (busy) return;
        setBusy(true, L10n.s(R.string.demo_busy_restore));
        DemoController.restoreReal(this, (success, text) -> {
            if (success) resetCustomTo(System.currentTimeMillis());
            afterRebuild(success, text);
        });
    }

    private void rebuildSnapshots() {
        if (busy) return;
        setBusy(true, L10n.s(R.string.demo_busy_rebuild));
        DemoController.rebuild(this, this::afterRebuild);
    }

    private void afterRebuild(boolean success, String text) {
        if (isFinishing() || isDestroyed()) return;
        setBusy(false, text);
        refreshLabels();
        updateCustomLabels();
        if (success) Toast.makeText(this, text, Toast.LENGTH_SHORT).show();
    }

    private void setBusy(boolean value, String text) {
        busy = value;
        progress.setVisibility(value ? View.VISIBLE : View.GONE);
        message.setText(text);
        message.setVisibility(text == null || text.isEmpty() ? View.GONE : View.VISIBLE);
        for (View action : actions) action.setEnabled(!value);
        customDate.setEnabled(!value);
        customTime.setEnabled(!value);
    }

    private void pickDate() {
        if (busy) return;
        new DatePickerDialog(this, (picker, year, month, day) -> {
            custom.set(year, month, day);
            updateCustomLabels();
        }, custom.get(Calendar.YEAR), custom.get(Calendar.MONTH), custom.get(Calendar.DAY_OF_MONTH)).show();
    }

    private void pickTime() {
        if (busy) return;
        int minute = custom.get(Calendar.HOUR_OF_DAY) * 60 + custom.get(Calendar.MINUTE);
        TimeWheelDialog.builder(this, R.string.demo_pick_time, minute, selected -> {
            custom.set(Calendar.HOUR_OF_DAY, selected / 60);
            custom.set(Calendar.MINUTE, selected % 60);
            updateCustomLabels();
        }).show();
    }

    private void resetCustomTo(long timestamp) {
        custom.setTimeInMillis(timestamp);
        custom.set(Calendar.SECOND, 0);
        custom.set(Calendar.MILLISECOND, 0);
    }

    private void refreshLabels() {
        boolean demo = DemoClock.isDemo(this);
        long virtual = TimeProvider.now();
        mode.setText(demo ? R.string.demo_mode_demo : R.string.demo_mode_real);
        mode.setTextColor(demo ? 0xFFB45309 : 0xFF0E9F6E);
        demoNow.setText(demo ? L10n.s(R.string.demo_demo_now, DemoClock.label(virtual))
                : L10n.s(R.string.demo_using_real_time));
        realNow.setText(demo
                ? L10n.s(R.string.demo_real_now, DemoClock.label(System.currentTimeMillis()))
                : L10n.s(R.string.demo_real_now_same, DemoClock.label(System.currentTimeMillis())));
        hint.setText(demo ? R.string.demo_hint_demo : R.string.demo_hint_real);
    }

    private void updateCustomLabels() {
        java.util.Locale locale = AppLanguage.localeOf(AppLanguage.current(this));
        String pattern = AppLanguage.isEnglish(this) ? "MMM d, EEE" : "M月d日 E";
        java.text.SimpleDateFormat date = new java.text.SimpleDateFormat(pattern, locale);
        java.text.SimpleDateFormat time = new java.text.SimpleDateFormat("HH:mm", locale);
        date.setTimeZone(CAMPUS_ZONE);
        time.setTimeZone(CAMPUS_ZONE);
        ((TextView) customDate).setText(date.format(custom.getTime()) + "  ▾");
        ((TextView) customTime).setText(time.format(custom.getTime()) + "  ▾");
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        out.putLong(STATE_CUSTOM, custom.getTimeInMillis());
        super.onSaveInstanceState(out);
    }
}
