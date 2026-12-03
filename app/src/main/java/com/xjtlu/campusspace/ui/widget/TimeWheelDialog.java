package com.xjtlu.campusspace.ui.widget;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.TimePicker;
import androidx.annotation.StringRes;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.xjtlu.campusspace.R;
import java.util.function.IntConsumer;

public final class TimeWheelDialog {
    private TimeWheelDialog() { }

    public static MaterialAlertDialogBuilder builder(Context context, @StringRes int title, int minuteOfDay,
                                                     IntConsumer onTimeSelected) {
        MaterialAlertDialogBuilder dialog = new MaterialAlertDialogBuilder(context);
        View content = LayoutInflater.from(dialog.getContext()).inflate(R.layout.dialog_time_wheel, null);
        TimePicker picker = content.findViewById(R.id.time_wheel_picker);
        picker.setIs24HourView(true);
        picker.setHour(minuteOfDay / 60);
        picker.setMinute(minuteOfDay % 60);
        return dialog.setTitle(title).setView(content)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, (ignored, which) -> {
                    picker.clearFocus();
                    onTimeSelected.accept(picker.getHour() * 60 + picker.getMinute());
                });
    }
}
