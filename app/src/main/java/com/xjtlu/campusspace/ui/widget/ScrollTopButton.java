package com.xjtlu.campusspace.ui.widget;

import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.appbar.AppBarLayout;

/**
 * 长列表的「回到顶部」按钮。
 *
 * <p>列表滚离顶部超过一小段距离才显示，点击平滑滚回第一条。
 * 教学楼、可预约、空间纸条三个长列表页共用同一份逻辑。
 */
public final class ScrollTopButton {
    /** 滚过这么多像素才算「不在顶部」，避免回弹抖动时按钮闪来闪去。 */
    private static final int SHOW_THRESHOLD_PX = 24;

    private ScrollTopButton() {
    }

    /**
     * 给列表挂上按钮。必须在 {@code setAdapter} 之后调用，
     * 这样列表换数据（筛选、换一批、重试）时按钮状态也能跟着更新。
     */
    public static void attach(@NonNull RecyclerView list, @NonNull View button) {
        attach(list, button, null);
    }

    public static void attach(@NonNull RecyclerView list, @NonNull View button, @Nullable AppBarLayout appBar) {
        Runnable syncButton = () -> sync(list, button, appBar == null ? 0 : Math.max(0, -appBar.getTop()));
        button.setVisibility(View.GONE);
        button.setOnClickListener(v -> {
            if (appBar != null) appBar.setExpanded(true, true);
            if (list.getLayoutManager() != null) list.smoothScrollToPosition(0);
        });
        if (appBar != null) appBar.addOnOffsetChangedListener((bar, offset) -> syncButton.run());
        list.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                syncButton.run();
            }
        });
        RecyclerView.Adapter<?> adapter = list.getAdapter();
        if (adapter != null) {
            adapter.registerAdapterDataObserver(new RecyclerView.AdapterDataObserver() {
                @Override public void onChanged() {
                    // 数据刷新期间不能直接算滚动位置，等这一帧布局结束再判断。
                    list.post(syncButton);
                }
                @Override public void onItemRangeInserted(int position, int count) {
                    list.post(syncButton);
                }
                @Override public void onItemRangeRemoved(int position, int count) {
                    list.post(syncButton);
                }
            });
        }
        list.post(syncButton);
    }

    /** 按当前滚动位置刷新按钮的显示与隐藏。 */
    private static void sync(@NonNull RecyclerView list, @NonNull View button, int headerOffset) {
        boolean awayFromTop = list.computeVerticalScrollOffset() + headerOffset > SHOW_THRESHOLD_PX;
        int visibility = awayFromTop ? View.VISIBLE : View.GONE;
        if (button.getVisibility() != visibility) button.setVisibility(visibility);
    }
}
