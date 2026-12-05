package com.xjtlu.campusspace.ui.cb;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * 可缩放、拖动的楼层平面图。
 *
 * <p>底图按 fitCenter 居中显示；座位标记与底图共用同一个 {@link Matrix} 做
 * 屏幕坐标映射，缩放/拖动后标记始终与地图对齐。点击检测把触摸点逆映射回
 * 归一化坐标，在阈值内命中最近座位，超出阈值不误选。
 *
 * <p>为解决稠密楼层（如 7F 160 座）在全图缩放时标记重叠成块的问题：
 * <ul>
 *   <li>标记半径随缩放变化（地图坐标固定半径 + 屏幕最小/最大钳制），缩小变
 *       小、放大变大；</li>
 *   <li>按当前屏幕距离做聚合：距离过近的标记合并为一个带数字的聚合圆，放大
 *       后自动拆开；</li>
 *   <li>点击聚合圆会以其为中心放大，直到露出单独座位。</li>
 * </ul>
 */
public class FloorPlanView extends View {

    /** 座位标记：坐标为相对底图的归一化值 0..1 */
    public static final class SeatMarker {
        public final String id;
        public final double nx, ny;
        public int color;
        public boolean selected;

        public SeatMarker(String id, double nx, double ny) {
            this.id = id;
            this.nx = nx;
            this.ny = ny;
        }
    }

    public interface OnSeatClickListener {
        void onSeatClick(String seatId);

        void onEmptyClick();
    }

    private static final float MIN_USER_SCALE = 1f;   // 1 = 全图（fitCenter）
    private static final float MAX_USER_SCALE = 8f;   // 稠密楼层需放大到看清单座
    private static final int COLOR_SELECT = 0xFF2563EB;
    private static final int COLOR_SELECT_FILL = 0x332563EB;
    private static final int COLOR_CLUSTER = 0xFFC4B5FD;      // 聚合圆：淡紫
    private static final int COLOR_CLUSTER_TEXT = 0xFF5B21B6; // 聚合圆数字：深紫（淡紫底上更清晰）

    /** 标记在底图像素坐标系下的固定半径（随缩放自然放大缩小） */
    private static final float MAP_MARKER_RADIUS = 5f;
    /** 屏幕半径钳制范围（dp）：保证缩小时仍可见、放大后不致过大 */
    private static final float MIN_SCREEN_RADIUS_DP = 3f;
    private static final float MAX_SCREEN_RADIUS_DP = 11f;
    /** 聚合判定：屏幕距离小于「2×标记半径 + 间距」即合并；间距越大簇越大 */
    private static final float CLUSTER_GAP_DP = 12f;
    /** 单簇最多座位数：稠密区超过该值会拆成多个簇，避免单簇过大 */
    private static final int MAX_CLUSTER_SIZE = 10;
    private static final float CLUSTER_TAP_ZOOM = 1.8f;

    private static final class Cluster {
        float cx, cy;
        int count;
        SeatMarker representative;
        boolean anySelected;
    }

    private Bitmap bitmap;
    private int bmpW = 1, bmpH = 1;
    private final List<SeatMarker> markers = new ArrayList<>();
    private final Matrix matrix = new Matrix();
    private final Matrix inverse = new Matrix();
    private final float[] tmp = new float[2];

    private float baseScale = 1f;   // fitCenter 基准缩放
    private float userScale = 1f;   // 相对 base 的倍数
    private float density = 1f;
    private float selectRadius;

    private final Paint bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint selectPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint selectFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint clusterFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint clusterTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private ScaleGestureDetector scaleDetector;
    private GestureDetector gestureDetector;
    private OnSeatClickListener listener;

    public FloorPlanView(Context context) {
        super(context);
        init(context);
    }

    public FloorPlanView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    public FloorPlanView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init(context);
    }

    private void init(Context ctx) {
        density = ctx.getResources().getDisplayMetrics().density;
        selectRadius = 16f * density;

        fillPaint.setStyle(Paint.Style.FILL);
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeWidth(1.5f * density);
        strokePaint.setColor(Color.WHITE);

        selectPaint.setStyle(Paint.Style.STROKE);
        selectPaint.setStrokeWidth(2.5f * density);
        selectPaint.setColor(COLOR_SELECT);
        selectFillPaint.setStyle(Paint.Style.FILL);
        selectFillPaint.setColor(COLOR_SELECT_FILL);

        clusterFillPaint.setStyle(Paint.Style.FILL);
        clusterTextPaint.setColor(COLOR_CLUSTER_TEXT);
        clusterTextPaint.setTypeface(Typeface.DEFAULT_BOLD);
        clusterTextPaint.setTextAlign(Paint.Align.CENTER);

        scaleDetector = new ScaleGestureDetector(ctx, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(ScaleGestureDetector d) {
                zoomAt(d.getFocusX(), d.getFocusY(), d.getScaleFactor());
                return true;
            }
        });

        gestureDetector = new GestureDetector(ctx, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onSingleTapConfirmed(MotionEvent e) {
                handleTap(e.getX(), e.getY());
                return true;
            }

            @Override
            public boolean onDoubleTap(MotionEvent e) {
                float target = (userScale > MIN_USER_SCALE * 1.2f)
                        ? MIN_USER_SCALE : MIN_USER_SCALE * 2.5f;
                zoomAt(e.getX(), e.getY(), target / userScale);
                return true;
            }
        });
    }

    public void setOnSeatClickListener(OnSeatClickListener l) {
        this.listener = l;
    }

    public void setBitmap(Bitmap bmp) {
        this.bitmap = bmp;
        this.bmpW = bmp == null ? 1 : bmp.getWidth();
        this.bmpH = bmp == null ? 1 : bmp.getHeight();
        applyFitCenter();
        invalidate();
    }

    public void setMarkers(List<SeatMarker> list) {
        markers.clear();
        if (list != null) markers.addAll(list);
        invalidate();
    }

    /** 恢复全图 */
    public void resetTransform() {
        userScale = MIN_USER_SCALE;
        applyFitCenter();
        invalidate();
    }

    /** 以 (x,y) 为中心缩放 factor 倍，自动钳制到 [MIN, MAX]。 */
    private void zoomAt(float x, float y, float factor) {
        float old = userScale;
        userScale = Math.max(MIN_USER_SCALE, Math.min(MAX_USER_SCALE, userScale * factor));
        if (userScale != old) {
            matrix.postScale(userScale / old, userScale / old, x, y);
            clamp();
            invalidate();
        }
    }

    private void applyFitCenter() {
        int vw = getWidth(), vh = getHeight();
        if (vw <= 0 || vh <= 0 || bitmap == null) return;
        baseScale = Math.min((float) vw / bmpW, (float) vh / bmpH);
        if (userScale < MIN_USER_SCALE) userScale = MIN_USER_SCALE;
        float total = baseScale * userScale;
        matrix.reset();
        matrix.postScale(total, total);
        matrix.postTranslate((vw - bmpW * total) / 2f, (vh - bmpH * total) / 2f);
        clamp();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        applyFitCenter();
    }

    /** 限制平移范围：图比视口小时居中，比视口大时不允许完全拖出 */
    private void clamp() {
        if (bitmap == null) return;
        float[] pts = {0, 0, bmpW, bmpH};
        matrix.mapPoints(pts);
        float left = pts[0], top = pts[1], right = pts[2], bottom = pts[3];
        float mapW = right - left, mapH = bottom - top;
        int vw = getWidth(), vh = getHeight();
        float dx = 0, dy = 0;
        if (mapW <= vw) {
            dx = (vw - mapW) / 2f - left;
        } else if (left > 0) {
            dx = -left;
        } else if (right < vw) {
            dx = vw - right;
        }
        if (mapH <= vh) {
            dy = (vh - mapH) / 2f - top;
        } else if (top > 0) {
            dy = -top;
        } else if (bottom < vh) {
            dy = vh - bottom;
        }
        if (dx != 0 || dy != 0) matrix.postTranslate(dx, dy);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (bitmap != null) canvas.drawBitmap(bitmap, matrix, bitmapPaint);
        float r = currentMarkerRadiusPx();
        for (Cluster c : buildClusters()) {
            if (c.count == 1) {
                drawSeat(canvas, c, r);
            } else {
                drawCluster(canvas, c);
            }
        }
    }

    private void drawSeat(Canvas canvas, Cluster c, float r) {
        SeatMarker m = c.representative;
        if (m.selected) canvas.drawCircle(c.cx, c.cy, selectRadius, selectFillPaint);
        fillPaint.setColor(m.color);
        canvas.drawCircle(c.cx, c.cy, r, fillPaint);
        canvas.drawCircle(c.cx, c.cy, r, strokePaint);
        if (m.selected) canvas.drawCircle(c.cx, c.cy, selectRadius, selectPaint);
    }

    private void drawCluster(Canvas canvas, Cluster c) {
        float cr = clusterRadiusPx(c.count);
        if (c.anySelected) canvas.drawCircle(c.cx, c.cy, cr + dp(4f), selectFillPaint);
        clusterFillPaint.setColor(c.anySelected ? COLOR_SELECT : COLOR_CLUSTER);
        canvas.drawCircle(c.cx, c.cy, cr, clusterFillPaint);
        canvas.drawCircle(c.cx, c.cy, cr, strokePaint);
        String text = String.valueOf(c.count);
        clusterTextPaint.setTextSize(Math.min(cr * 0.85f, dp(12f)));
        Paint.FontMetrics fm = clusterTextPaint.getFontMetrics();
        float ty = c.cy - (fm.ascent + fm.descent) / 2f;
        canvas.drawText(text, c.cx, ty, clusterTextPaint);
    }

    /** 当前缩放下座位标记的屏幕半径（px），钳制到最小可见 / 最大可控。 */
    private float currentMarkerRadiusPx() {
        float px = MAP_MARKER_RADIUS * getTotalScale();
        return Math.max(dp(MIN_SCREEN_RADIUS_DP), Math.min(dp(MAX_SCREEN_RADIUS_DP), px));
    }

    /** 聚合圆屏幕半径：随数量增大，上下限钳制。 */
    private float clusterRadiusPx(int count) {
        float r = dp(13f) + (float) Math.sqrt(count) * dp(2.2f);
        return Math.min(r, dp(26f));
    }

    private float dp(float v) {
        return v * density;
    }

    /**
     * 按当前屏幕距离聚合标记：屏幕距离小于 2×标记半径 + 间距 的归入同一簇。
     * 顺序质心聚类，n≤160 时为 O(n²)，开销可忽略。
     */
    private List<Cluster> buildClusters() {
        int n = markers.size();
        List<Cluster> clusters = new ArrayList<>();
        if (n == 0) return clusters;

        float[] sx = new float[n];
        float[] sy = new float[n];
        for (int i = 0; i < n; i++) {
            SeatMarker m = markers.get(i);
            tmp[0] = (float) (m.nx * bmpW);
            tmp[1] = (float) (m.ny * bmpH);
            matrix.mapPoints(tmp);
            sx[i] = tmp[0];
            sy[i] = tmp[1];
        }

        float r = currentMarkerRadiusPx();
        float mergeDist = r * 2f + dp(CLUSTER_GAP_DP);
        float mergeDistSq = mergeDist * mergeDist;
        boolean[] visited = new boolean[n];

        for (int i = 0; i < n; i++) {
            if (visited[i]) continue;
            Cluster c = new Cluster();
            c.cx = sx[i];
            c.cy = sy[i];
            c.representative = markers.get(i);
            c.anySelected = markers.get(i).selected;
            c.count = 1;
            visited[i] = true;
            boolean changed = true;
            while (changed) {
                changed = false;
                for (int j = 0; j < n; j++) {
                    if (visited[j]) continue;
                    if (c.count >= MAX_CLUSTER_SIZE) break; // 簇已满，余下座位另起新簇
                    float dx = sx[j] - c.cx;
                    float dy = sy[j] - c.cy;
                    if (dx * dx + dy * dy <= mergeDistSq) {
                        float newCount = c.count + 1;
                        c.cx = (c.cx * c.count + sx[j]) / newCount;
                        c.cy = (c.cy * c.count + sy[j]) / newCount;
                        c.count = (int) newCount;
                        if (markers.get(j).selected) c.anySelected = true;
                        visited[j] = true;
                        changed = true;
                    }
                }
            }
            clusters.add(c);
        }
        return clusters;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        scaleDetector.onTouchEvent(event);
        gestureDetector.onTouchEvent(event);
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                lastX = event.getX();
                lastY = event.getY();
                break;
            case MotionEvent.ACTION_MOVE:
                if (!scaleDetector.isInProgress() && event.getPointerCount() == 1) {
                    float dx = event.getX() - lastX;
                    float dy = event.getY() - lastY;
                    if (dx != 0 || dy != 0) {
                        matrix.postTranslate(dx, dy);
                        clamp();
                        invalidate();
                    }
                    lastX = event.getX();
                    lastY = event.getY();
                }
                break;
            default:
                break;
        }
        return true;
    }

    private float lastX, lastY;

    private void handleTap(float x, float y) {
        if (bitmap == null) return;
        List<Cluster> clusters = buildClusters();
        float r = currentMarkerRadiusPx();
        Cluster best = null;
        double bestDist = Double.MAX_VALUE;
        for (Cluster c : clusters) {
            float hitR = (c.count == 1 ? r : clusterRadiusPx(c.count)) * 1.3f;
            float dx = x - c.cx;
            float dy = y - c.cy;
            double d = Math.sqrt(dx * dx + dy * dy);
            if (d <= hitR && d < bestDist) {
                bestDist = d;
                best = c;
            }
        }
        if (listener == null) return;
        if (best == null) {
            listener.onEmptyClick();
        } else if (best.count == 1) {
            listener.onSeatClick(best.representative.id);
        } else {
            // 点中聚合圆：以其为中心放大，直到拆出单独座位
            zoomAt(best.cx, best.cy, CLUSTER_TAP_ZOOM);
        }
    }

    private float getTotalScale() {
        float[] vals = new float[9];
        matrix.getValues(vals);
        return vals[Matrix.MSCALE_X];
    }
}
