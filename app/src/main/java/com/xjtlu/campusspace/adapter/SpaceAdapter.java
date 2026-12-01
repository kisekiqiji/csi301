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
import com.xjtlu.campusspace.i18n.DataText;
import com.xjtlu.campusspace.i18n.L10n;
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
        public final boolean compact;
        public final String statusLabel;

        public Item(Space space, StatusCalculator.State state, String availability, String label) {
            this.space=space; this.state=state; subtitle=""; availabilityHint=availability;
            crowdHint=recommendationHint=planHint=null; compact=true; statusLabel=label;
        }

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
            this.compact = false; this.statusLabel = null;
        }
    }

        // Compact query results keep only identity, state and the free interval.
    private final List<Item> items = new ArrayList<>();
    private final OnClick onClick;
    private final OnFavorite onFavorite;
    private Set<String> favoriteIds = Collections.emptySet();

    public SpaceAdapter(OnClick onClick, OnFavorite onFavorite) {
        this.onClick = onClick;
        this.onFavorite = onFavorite;
    }

    public void setItems(List<Item> list) {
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

        h.name.setText(s.name);
        h.name.setTextSize(it.compact ? 20 : 16);
        h.sub.setText(it.subtitle);
        h.sub.setVisibility(it.compact ? View.GONE : View.VISIBLE);
        bindHint(h.availability, it.availabilityHint);
        bindHint(h.crowd, it.compact ? null : it.crowdHint);
        bindHint(h.recommendation, it.compact ? null : it.recommendationHint);
        bindHint(h.plan, it.compact ? null : it.planHint);

        String fac = DataText.facilities(s.facilities);
        h.fac.setText(fac);
        h.fac.setVisibility(it.compact || fac.isEmpty() ? View.GONE : View.VISIBLE);

        int color;
        String label;
        boolean room = "CLASSROOM".equals(s.type) || s.isDiscussionArea();
        if (it.state == StatusCalculator.State.IN_CLASS) {
            color = h.itemView.getContext().getResources().getColor(R.color.state_busy, null);
            label = L10n.s(room ? R.string.home_state_in_class : R.string.home_state_no_free);
        } else if (it.state == StatusCalculator.State.SOON) {
            color = h.itemView.getContext().getResources().getColor(R.color.state_soon, null);
            label = L10n.s(R.string.home_state_soon);
        } else if (it.state == StatusCalculator.State.FREE) {
            color = h.itemView.getContext().getResources().getColor(R.color.state_free, null);
            label = L10n.s(room ? R.string.home_state_free : R.string.home_state_available);
        } else {
            color = 0xFF7D8592;
            label = L10n.s(R.string.home_state_unknown);
        }
        if (it.compact) {
            if (it.state == StatusCalculator.State.SOON) color = h.itemView.getContext().getResources().getColor(R.color.state_free, null);
            h.state.setBackground(null); h.state.setPadding(0,0,0,0); h.state.setTextColor(color);
            label = it.statusLabel;
            h.availability.setTextColor(h.itemView.getContext().getResources().getColor(room ? R.color.state_free : R.color.text_secondary, null));
        } else {
            Pills.apply(h.state, color);
            h.availability.setTextColor(h.itemView.getContext().getResources().getColor(R.color.text_primary, null));
        }
        h.state.setText(label);

        boolean favorite = favoriteIds.contains(s.id);
        h.fav.setVisibility(onFavorite == null || it.compact ? View.GONE : View.VISIBLE);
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
