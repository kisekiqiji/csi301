package com.xjtlu.campusspace.adapter;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.xjtlu.campusspace.R;
import com.xjtlu.campusspace.core.StatusCalculator;
import com.xjtlu.campusspace.data.entity.Space;
import com.xjtlu.campusspace.i18n.L10n;
import com.xjtlu.campusspace.ui.SpaceUi;
import com.xjtlu.campusspace.ui.widget.Pills;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** 首页/详情通用的空间列表 */
public class SpaceAdapter extends RecyclerView.Adapter<SpaceAdapter.VH> {

    public interface OnClick {
        void onClick(Space space);
    }

    public interface OnFavorite {
        void onFavorite(Space space, boolean favorite);
    }

    /** 一行数据：空间 + 已算好的状态 + 副标题 */
    public static class Item {
        public final Space space;
        public final StatusCalculator.State state;
        public final String subtitle;
        public final String availabilityHint;
        public final String crowdHint;
        public final String recommendationHint;
        public final String planHint;

        public Item(Space space, StatusCalculator.State state, String subtitle) {
            this(space, state, subtitle, null, null, null);
        }

        public Item(Space space, StatusCalculator.State state, String subtitle,
                    String availabilityHint, String crowdHint, String recommendationHint) {
            this(space, state, subtitle, availabilityHint, crowdHint, recommendationHint, null);
        }

        public Item(Space space, StatusCalculator.State state, String subtitle,
                    String availabilityHint, String crowdHint, String recommendationHint, String planHint) {
            this.space = space;
            this.state = state;
            this.subtitle = subtitle;
            this.availabilityHint = availabilityHint;
            this.crowdHint = crowdHint;
            this.recommendationHint = recommendationHint;
            this.planHint = planHint;
        }
    }

    private final List<Item> items = new ArrayList<>();
    private final OnClick onClick;
    private final OnFavorite onFavorite;
    private Set<String> favoriteIds = Collections.emptySet();
    private boolean publicScope;

    public SpaceAdapter(OnClick onClick, OnFavorite onFavorite) {
        this.onClick = onClick;
        this.onFavorite = onFavorite;
    }

    public void setItems(List<Item> list) {
        setItems(list, false);
    }

    public void setItems(List<Item> list, boolean publicScope) {
        this.publicScope = publicScope;
        items.clear();
        if (list != null) items.addAll(list);
        notifyDataSetChanged();
    }

    public void setFavoriteIds(Set<String> ids) {
        favoriteIds = ids == null ? Collections.emptySet() : new LinkedHashSet<>(ids);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_space, parent, false);
        return new VH(v);
    }

    @Override
    public void onBindViewHolder(@NonNull VH h, int position) {
        Item it = items.get(position);
        Space s = it.space;
        boolean room = "CLASSROOM".equals(s.type) || s.isDiscussionArea();
        boolean tableArea = s.tableSeating != null;

        boolean showType = publicScope || (room && ("FB".equals(s.building) || "CB".equals(s.building)));
        String name = s.name;
        if (publicScope && !s.locationHint.isEmpty()
                && ("PUBLIC_REST".equals(s.type) || Space.TYPE_OPEN_SEATING.equals(s.type))) {
            name = SpaceUi.locationSummary(s.building, "", s.locationHint);
        }
        h.name.setText(showType ? L10n.s(R.string.home_room_name_with_type, name, SpaceUi.typeLabel(s)) : name);
        String capacity = room && s.capacity > 0 ? L10n.s(R.string.home_room_capacity, s.capacity) : null;
        if (tableArea) capacity = SpaceUi.subtitle(s);
        else if (s.hasCapacityRange()) capacity = SpaceUi.capacityRange(s);
        bindHint(h.sub, capacity);
        bindHint(h.crowd, null);
        bindHint(h.recommendation, null);
        bindHint(h.plan, null);
        bindHint(h.fac, null);
        boolean showStatus = !SpaceUi.usesLocationDetail(s);
        bindHint(h.availability, showStatus ? it.availabilityHint : null);
        if (h.availability.getVisibility() == View.VISIBLE) {
            h.availability.setTextColor(h.itemView.getContext().getColor(R.color.state_free));
            h.availability.setTextSize(13f);
        }

        h.state.setVisibility(showStatus ? View.VISIBLE : View.GONE);
        if (showStatus) {
            boolean occupied = it.state == StatusCalculator.State.IN_CLASS;
            Pills.apply(h.state, h.itemView.getContext().getColor(occupied ? R.color.state_busy : R.color.state_free));
            h.state.setText(L10n.s(occupied ? R.string.home_state_occupied : R.string.home_state_free));
        }

        boolean favorite = favoriteIds.contains(s.id);
        h.fav.setVisibility(onFavorite == null ? View.GONE : View.VISIBLE);
        h.fav.setImageResource(favorite ? R.drawable.ic_star_filled : R.drawable.ic_star);
        h.fav.setContentDescription(L10n.s(favorite ? R.string.home_unfavorite : R.string.home_favorite));
        h.fav.setOnClickListener(v -> {
            if (onFavorite != null) onFavorite.onFavorite(s, !favorite);
        });

        h.itemView.setOnClickListener(v -> {
            if (onClick != null) onClick.onClick(s);
        });
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    private static void bindHint(TextView view, String text) {
        view.setText(text);
        view.setVisibility(text == null || text.isEmpty() ? View.GONE : View.VISIBLE);
    }

    static class VH extends RecyclerView.ViewHolder {
        final TextView name;
        final TextView state;
        final TextView sub;
        final TextView fac;
        final TextView availability, crowd, recommendation, plan;
        final ImageButton fav;

        VH(@NonNull View v) {
            super(v);
            name = v.findViewById(R.id.tv_name);
            state = v.findViewById(R.id.tv_state);
            sub = v.findViewById(R.id.tv_sub);
            fac = v.findViewById(R.id.tv_fac);
            availability = v.findViewById(R.id.tv_availability_hint);
            crowd = v.findViewById(R.id.tv_crowd_hint);
            recommendation = v.findViewById(R.id.tv_recommendation_hint);
            plan = v.findViewById(R.id.tv_plan_hint);
            fav = v.findViewById(R.id.btn_fav);
        }
    }
}
