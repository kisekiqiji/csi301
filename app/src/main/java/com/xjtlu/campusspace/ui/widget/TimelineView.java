package com.xjtlu.campusspace.ui.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.View;

import androidx.annotation.Nullable;

import com.xjtlu.campusspace.R;
import com.xjtlu.campusspace.core.TimeProvider;
import com.xjtlu.campusspace.core.TimeText;
import com.xjtlu.campusspace.data.entity.BookableSlot;
import com.xjtlu.campusspace.data.entity.Lecture;
import com.xjtlu.campusspace.i18n.L10n;

import java.util.ArrayList;
import java.util.List;

/**
 * 横向时间轴，可显示课表或预约时段。未列出的预约时间用灰色表示。
 */
public class TimelineView extends View {

    private static final int START_H = 8;
    private static final int END_H = 21;

    private List<Lecture> lectures = new ArrayList<>();
    private List<BookableSlot> bookingSlots;
    private int startHour = START_H;
    private int endHour = END_H;
    private boolean showNowLine = true;
    private boolean dataKnown = true;

    private final Paint paintFree = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint paintBusy = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint paintBookable = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint paintBookingUnknown = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint paintNow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint paintTick = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint paintLabel = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint paintBusyText = new Paint(Paint.ANTI_ALIAS_FLAG);

    public TimelineView(Context context) {
        this(context, null);
    }

    public TimelineView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        paintFree.setColor(0xFFE3E6EC);
        paintBusy.setColor(0xFF2F6FED);
        paintBookable.setColor(0xFF087954);
        paintBookingUnknown.setColor(0xFF606B7B);
        paintNow.setColor(0xFFEF4444);
        paintNow.setStrokeWidth(dp(2));
        paintTick.setColor(0x22000000);
        paintTick.setStrokeWidth(dp(1));
        paintLabel.setColor(0xFF6B7280);
        paintLabel.setTextSize(sp(10));
        paintBusyText.setColor(0xFFFFFFFF);
        paintBusyText.setTextSize(sp(10));
    }

    private float dp(float v) {
        return v * getResources().getDisplayMetrics().density;
    }

    private float sp(float v) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v,
                getResources().getDisplayMetrics());
    }

    public void setLectures(List<Lecture> list) {
        this.lectures = (list == null) ? new ArrayList<>() : list;
        bookingSlots = null;
        startHour = START_H;
        endHour = END_H;
        invalidate();
    }

    public void setBookingSlots(List<BookableSlot> slots) {
        bookingSlots = new ArrayList<>(slots);
        startHour = START_H;
        endHour = END_H;
        StringBuilder description = new StringBuilder(L10n.s(R.string.booking_slot_timeline_title));
        for (BookableSlot slot : bookingSlots) {
            startHour = Math.min(startHour, slot.startMin / 60);
            endHour = Math.max(endHour, (slot.endMin + 59) / 60);
            description.append(" · ").append(slotTime(slot)).append(' ').append(bookingStatus(slot));
        }
        setContentDescription(description);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        invalidate();
    }

    public void setDataKnown(boolean known) {
        dataKnown = known;
        setContentDescription(L10n.s(known
                ? R.string.widget_timeline_description : R.string.widget_timeline_unknown));
        invalidate();
    }

    /** 看历史/未来日期时不需要"现在"红线 */
    public void setShowNowLine(boolean show) {
        this.showNowLine = show;
        invalidate();
    }

    private float pxPerMin() {
        return getWidth() / (float) ((endHour - startHour) * 60);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int w = resolveSize((int) dp(780), widthMeasureSpec);
        int h = resolveSize((int) dp(56), heightMeasureSpec);
        setMeasuredDimension(w, h);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float h = getHeight();
        float u = pxPerMin();
        float barTop = 0;
        float barBottom = h * 0.68f;

        canvas.drawRect(0, barTop, getWidth(), barBottom, paintFree);

        if (!dataKnown) {
            canvas.save();
            canvas.clipRect(0, barTop, getWidth(), barBottom);
            for (float x = -barBottom; x < getWidth(); x += dp(12)) {
                canvas.drawLine(x, barBottom, x + barBottom, 0, paintTick);
            }
            canvas.restore();
        }

        if (dataKnown && bookingSlots != null) drawBookingSlots(canvas, barBottom, u);
        else if (dataKnown) drawLectures(canvas, barBottom, u);

        for (int hr = startHour; hr <= endHour; hr++) {
            float x = (hr - startHour) * 60 * u;
            canvas.drawLine(x, bookingSlots == null ? barTop : barBottom, x, barBottom + dp(4), paintTick);
            if (hr % 2 == 0) {
                String label = hr + ":00";
                float tw = paintLabel.measureText(label);
                // 首尾标签别被画到视图外面
                float tx = x - tw / 2f;
                tx = Math.max(dp(1), Math.min(tx, getWidth() - tw - dp(1)));
                canvas.drawText(label, tx, barBottom + dp(18), paintLabel);
            }
        }

        if (showNowLine && dataKnown) {
            int nowMin = TimeProvider.minuteOfDay();
            if (nowMin >= startHour * 60 && nowMin <= endHour * 60) {
                float x = (nowMin - startHour * 60) * u;
                canvas.drawLine(x, barTop - dp(3), x, barBottom + dp(3), paintNow);
                canvas.drawCircle(x, barTop - dp(3), dp(3), paintNow);
            }
        }
    }

    private void drawLectures(Canvas canvas, float barBottom, float u) {
        for (Lecture l : lectures) {
            float left = (l.startMin - startHour * 60) * u;
            float right = (l.endMin - startHour * 60) * u;
            left = Math.max(left, 0);
            right = Math.min(right, getWidth());
            if (right <= left) continue;
            canvas.drawRect(left, 0, right, barBottom, paintBusy);

            String label = l.course;
            if (right - left > paintBusyText.measureText(label) + dp(8)) {
                float baseline = barBottom / 2f - (paintBusyText.descent() + paintBusyText.ascent()) / 2f;
                canvas.drawText(label, left + dp(4), baseline, paintBusyText);
            }
        }

    }

    private void drawBookingSlots(Canvas canvas, float barBottom, float u) {
        for (BookableSlot slot : bookingSlots) {
            float left = Math.max(0, (slot.startMin - startHour * 60) * u);
            float right = Math.min(getWidth(), (slot.endMin - startHour * 60) * u);
            if (right <= left) continue;
            Paint color = slot.isFree() ? paintBookable
                    : BookableSlot.BOOKED.equals(slot.status) ? paintBusy : paintBookingUnknown;
            canvas.drawRect(left, 0, right, barBottom, color);
            canvas.drawLine(left, 0, left, barBottom, paintTick);
            float middle = (left + right) / 2;
            drawCenteredBookingLabel(canvas, bookingStatus(slot), middle, barBottom * 0.43f, right - left);
            drawCenteredBookingLabel(canvas, slotTime(slot), middle, barBottom * 0.76f, right - left);
        }
    }

    private void drawCenteredBookingLabel(Canvas canvas, String label, float middle, float baseline, float width) {
        float textWidth = paintBusyText.measureText(label);
        if (textWidth + dp(4) <= width) canvas.drawText(label, middle - textWidth / 2, baseline, paintBusyText);
    }

    private static String bookingStatus(BookableSlot slot) {
        return L10n.s(slot.isFree() ? R.string.booking_slot_free
                : BookableSlot.BOOKED.equals(slot.status) ? R.string.booking_slot_booked : R.string.booking_status_unknown);
    }

    private static String slotTime(BookableSlot slot) {
        String end = slot.endMin == 1440 ? "24:00" : TimeText.hhmm(slot.endMin);
        return TimeText.hhmm(slot.startMin) + "–" + end;
    }
}
