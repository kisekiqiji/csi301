package com.xjtlu.campusspace.adapter;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import com.xjtlu.campusspace.R;
import com.xjtlu.campusspace.i18n.L10n;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** A display row can represent equipment or a canonical public space without duplicating stored entities. */
public class FacilityAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
    private static final int HEADING = 0;
    private static final int POINT = 1;

    public static final class Item {
        public final String title, location, spaceId, equipmentId;
        public Item(String title, String location, String spaceId, String equipmentId) {
            this.title = title; this.location = location; this.spaceId = spaceId; this.equipmentId = equipmentId;
        }
    }
    public interface OnLink { void onLink(Item item); }

    private static final class Row {
        final String heading;
        final Item item;

        Row(String heading, Item item) {
            this.heading = heading;
            this.item = item;
        }
    }

    private final List<Row> rows = new ArrayList<>();
    private final OnLink onLink;
    private boolean showNotesHeading;

    public FacilityAdapter(OnLink listener) { onLink = listener; }

    public void setGroups(Map<String, List<Item>> groups) {
        rows.clear();
        for (Map.Entry<String, List<Item>> group : groups.entrySet()) {
            rows.add(new Row(group.getKey(), null));
            for (Item item : group.getValue()) rows.add(new Row(null, item));
        }
        showNotesHeading = false;
        notifyDataSetChanged();
    }

    public void setNotesHeadingVisible(boolean visible) {
        if (showNotesHeading == visible) return;
        showNotesHeading = visible;
        if (visible) notifyItemInserted(rows.size());
        else notifyItemRemoved(rows.size());
    }

    @Override public int getItemViewType(int position) {
        return position == rows.size() || rows.get(position).item == null ? HEADING : POINT;
    }

    @NonNull @Override public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        if (type == HEADING) {
            return new HeadingVH((TextView) inflater.inflate(R.layout.item_facility_floor_heading, parent, false));
        }
        return new VH(inflater.inflate(R.layout.item_facility, parent, false));
    }

    @Override public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        if (holder instanceof HeadingVH) {
            String label = position == rows.size() ? L10n.s(R.string.facility_notes_title) : rows.get(position).heading;
            ((HeadingVH) holder).title.setText(label);
            return;
        }
        Item item = rows.get(position).item;
        VH card = (VH) holder;
        card.type.setText(item.title);
        card.loc.setText(item.location);
        card.loc.setVisibility(item.location.isEmpty() ? View.GONE : View.VISIBLE);
        card.link.setText(item.equipmentId == null
                ? L10n.s(R.string.facility_view_space)
                : L10n.s(R.string.facility_view_details));
        card.itemView.setOnClickListener(v -> onLink.onLink(item));
    }

    @Override public int getItemCount() { return rows.size() + (showNotesHeading ? 1 : 0); }

    private static final class HeadingVH extends RecyclerView.ViewHolder {
        final TextView title;

        HeadingVH(TextView title) {
            super(title);
            this.title = title;
        }
    }
    static class VH extends RecyclerView.ViewHolder {
        final TextView type, loc, link;
        VH(@NonNull View view) {
            super(view);
            type = view.findViewById(R.id.tv_type);
            loc = view.findViewById(R.id.tv_loc);
            link = view.findViewById(R.id.tv_link);
        }
    }
}
