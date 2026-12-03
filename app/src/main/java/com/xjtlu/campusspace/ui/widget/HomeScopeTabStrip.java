package com.xjtlu.campusspace.ui.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.AttributeSet;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.RadioGroup;

import com.google.android.material.color.MaterialColors;
import com.xjtlu.campusspace.R;

/** Draws outward curves where the tabs meet the content below. */
public final class HomeScopeTabStrip extends LinearLayout {
    private final Paint joinPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path joins = new Path();
    private final int surfaceColor;
    private final int trackColor;
    private final float joinRadius;
    private RadioGroup tabs;

    public HomeScopeTabStrip(Context context, AttributeSet attrs) {
        super(context, attrs);
        surfaceColor = MaterialColors.getColor(this, com.google.android.material.R.attr.colorSurface);
        trackColor = MaterialColors.getColor(this, com.google.android.material.R.attr.colorSurfaceVariant);
        joinRadius = 10f * getResources().getDisplayMetrics().density;
    }

    @Override protected void onFinishInflate() {
        super.onFinishInflate();
        tabs = findViewById(R.id.toggle_scope);
    }

    @Override protected void dispatchDraw(Canvas canvas) {
        super.dispatchDraw(canvas);
        if (tabs == null || tabs.getCheckedRadioButtonId() == View.NO_ID) return;
        View selected = tabs.findViewById(tabs.getCheckedRadioButtonId());
        if (selected == null || selected.getWidth() == 0) return;

        float left = tabs.getLeft() + selected.getLeft();
        float right = tabs.getLeft() + selected.getRight();
        float bottom = tabs.getTop() + selected.getBottom();
        float radius = Math.min(joinRadius, selected.getHeight());

        // The unselected tab only needs a separate curve on the outside edge.
        joins.rewind();
        if (selected.getLeft() == 0) {
            addRightJoin(tabs.getRight(), bottom, radius);
        } else {
            addLeftJoin(tabs.getLeft(), bottom, radius);
        }
        joinPaint.setColor(trackColor);
        canvas.drawPath(joins, joinPaint);

        joins.rewind();
        addLeftJoin(left, bottom, radius);
        addRightJoin(right, bottom, radius);
        joinPaint.setColor(surfaceColor);
        canvas.drawPath(joins, joinPaint);
    }

    private void addLeftJoin(float edge, float bottom, float radius) {
        float diameter = 2f * radius;
        joins.arcTo(edge - diameter, bottom - diameter, edge, bottom, 90f, -90f, true);
        joins.lineTo(edge + 1f, bottom - radius);
        joins.lineTo(edge + 1f, bottom);
        joins.close();
    }

    private void addRightJoin(float edge, float bottom, float radius) {
        float diameter = 2f * radius;
        joins.arcTo(edge, bottom - diameter, edge + diameter, bottom, 180f, -90f, true);
        joins.lineTo(edge - 1f, bottom);
        joins.lineTo(edge - 1f, bottom - radius);
        joins.close();
    }
}
