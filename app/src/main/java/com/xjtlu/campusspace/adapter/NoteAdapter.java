package com.xjtlu.campusspace.adapter;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Bitmap;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.chip.Chip;

import com.xjtlu.campusspace.R;
import com.xjtlu.campusspace.core.TimeText;
import com.xjtlu.campusspace.data.entity.Facility;
import com.xjtlu.campusspace.data.entity.Note;
import com.xjtlu.campusspace.data.entity.Space;
import com.xjtlu.campusspace.data.Repo;
import com.xjtlu.campusspace.data.store.Rows;
import com.xjtlu.campusspace.i18n.L10n;
import com.xjtlu.campusspace.ui.SpaceUi;
import com.xjtlu.campusspace.ui.facility.FacilityDetailActivity;
import com.xjtlu.campusspace.ui.home.RoomDetailActivity;
import com.xjtlu.campusspace.ui.booking.BookingDetailActivity;
import com.xjtlu.campusspace.ui.widget.Pills;
import com.xjtlu.campusspace.util.ImageStore;

import java.util.ArrayList;
import java.util.List;

/** 纸条列表 */
public class NoteAdapter extends RecyclerView.Adapter<NoteAdapter.VH> {

    public interface OnLocationClick {
        void onLocationClick(Note note);
    }

    private final List<Note> items = new ArrayList<>();
    private final boolean showThumb;
    private final OnLocationClick onLocationClick;

    public NoteAdapter() {
        this(true);
    }

    public NoteAdapter(boolean showThumb) {
        this(showThumb, null);
    }

    public NoteAdapter(boolean showThumb, OnLocationClick onLocationClick) {
        this.showThumb = showThumb;
        this.onLocationClick = onLocationClick;
    }

    public void setItems(List<Note> list) {
        items.clear();
        if (list != null) items.addAll(list);
        notifyDataSetChanged();
    }

    /**
     * 纸条分类在数据库里存的是 {@link Note#C_LOST} 等常量值，不能翻译；
     * 只在显示时把常量映射成当前语言的标签，未知值原样返回。
     */
    public static String categoryLabel(String category) {
        if (Note.C_LOST.equals(category)) return L10n.s(R.string.note_category_lost);
        if (Note.C_REPAIR.equals(category)) return L10n.s(R.string.note_category_repair);
        if (Note.C_CHAT.equals(category)) return L10n.s(R.string.note_category_chat);
        return category == null ? "" : category;
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_note, parent, false);
        return new VH(v);
    }

    @Override
    public void onBindViewHolder(@NonNull VH h, int position) {
        Note n = items.get(position);

        Activity activity = activityOf(h.itemView.getContext());
        boolean current = activity != null && isCurrentLocation(activity, n);
        boolean locationAlreadyShown = current && activity instanceof FacilityDetailActivity;
        boolean clickable = n.locationAvailable && (onLocationClick != null || !current);
        String location = n.locationLabel == null || n.locationLabel.isEmpty()
                ? L10n.s(R.string.note_location_missing_label) : n.locationLabel;
        h.location.setText(clickable ? L10n.s(R.string.note_location_open, location) : location);
        h.location.setEnabled(n.locationAvailable);
        h.location.setContentDescription(current ? L10n.s(R.string.note_location_desc_current, location)
                : clickable ? L10n.s(R.string.note_location_desc_open, location)
                : L10n.s(R.string.note_location_desc_unavailable, location));
        h.location.setOnClickListener(clickable ? view -> openLocation(view.getContext(), n) : null);
        h.location.setClickable(clickable);
        h.location.setFocusable(clickable);
        h.location.setVisibility(locationAlreadyShown ? View.GONE : View.VISIBLE);
        h.locationDetail.setText(n.locationSubtitle);
        h.locationDetail.setVisibility(locationAlreadyShown || n.locationSubtitle == null
                || n.locationSubtitle.isEmpty() ? View.GONE : View.VISIBLE);

        int color;
        if (Note.C_LOST.equals(n.category)) {
            color = 0xFFFFF1D6;
        } else if (Note.C_REPAIR.equals(n.category)) {
            color = 0xFFFFE0E0;
        } else {
            color = 0xFFE6EEFF;
        }
        Pills.applySoft(h.category, color);
        h.category.setText(categoryLabel(n.category));

        h.nick.setText(n.nickname == null || n.nickname.trim().isEmpty()
                ? L10n.s(R.string.note_anonymous) : n.nickname);
        h.time.setText(TimeText.ago(n.createdAt));
        h.content.setText(n.content);

        String firstImage = n.imagePaths != null && !n.imagePaths.isEmpty() ? n.imagePaths.get(0) : n.imagePath;
        h.thumb.setOnClickListener(null);
        h.thumb.setImageDrawable(null);
        if (showThumb && firstImage != null) {
            Bitmap bmp = ImageStore.loadThumb(firstImage, 240);
            if (bmp != null) {
                h.thumb.setImageBitmap(bmp);
                h.thumb.setVisibility(View.VISIBLE);
                int count = n.imagePaths == null || n.imagePaths.isEmpty() ? 1 : n.imagePaths.size();
                h.thumb.setContentDescription(L10n.s(R.string.note_image_desc_count, count));
                h.thumb.setOnClickListener(v -> {
                    List<String> paths = new ArrayList<>();
                    if (n.imagePaths != null && !n.imagePaths.isEmpty()) paths.addAll(n.imagePaths);
                    else paths.add(firstImage);
                    String[] labels = new String[paths.size()];
                    for (int i = 0; i < labels.length; i++) labels[i] = L10n.s(R.string.note_image_index, i + 1);
                    new AlertDialog.Builder(v.getContext()).setTitle(L10n.s(R.string.note_images_title))
                            .setItems(labels, (dialog, which) -> {
                                ImageView image = new ImageView(v.getContext());
                                image.setAdjustViewBounds(true);
                                image.setImageBitmap(ImageStore.loadThumb(paths.get(which), 1000));
                                new AlertDialog.Builder(v.getContext()).setView(image)
                                        .setPositiveButton(L10n.s(R.string.note_close), null).show();
                            }).show();
                });
            } else {
                h.thumb.setVisibility(View.GONE);
            }
        } else {
            h.thumb.setVisibility(View.GONE);
        }
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    private void openLocation(Context context, Note note) {
        Repo repo = Repo.get(context);
        Space space = repo.spaceOf(note.spaceId);
        Activity activity = activityOf(context);
        if (space == null) {
            Toast.makeText(context, L10n.s(R.string.note_location_unavailable), Toast.LENGTH_SHORT).show();
            return;
        }
        if (onLocationClick != null) { onLocationClick.onLocationClick(note); return; }
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        if (isCurrentLocation(activity, note)) return;
        Facility equipment = repo.facilityOf(note.equipmentId);
        if (equipment != null && space.id.equals(equipment.spaceId)) SpaceUi.openEquipment(activity, equipment.id);
        else SpaceUi.open(activity, space);
    }

    private static Activity activityOf(Context context) {
        while (context instanceof ContextWrapper) {
            if (context instanceof Activity) return (Activity)context;
            Context base = ((ContextWrapper)context).getBaseContext();
            if (base == context) break;
            context = base;
        }
        return null;
    }

    private static boolean isCurrentLocation(Activity activity, Note note) {
        if (activity instanceof FacilityDetailActivity) {
            if (note.equipmentId != null) return note.equipmentId.equals(
                    activity.getIntent().getStringExtra(FacilityDetailActivity.EXTRA_EQUIPMENT_ID));
            return note.spaceId != null && note.spaceId.equals(
                    activity.getIntent().getStringExtra(FacilityDetailActivity.EXTRA_SPACE_ID));
        }
        if (note.equipmentId != null && Repo.get(activity).facilityOf(note.equipmentId) != null) return false;
        String spaceId = note.spaceId;
        if (spaceId == null || spaceId.isEmpty()) return false;
        if (activity instanceof RoomDetailActivity)
            return spaceId.equals(activity.getIntent().getStringExtra(RoomDetailActivity.EXTRA_SPACE_ID));
        if (activity instanceof BookingDetailActivity) {
            Repo repo = Repo.get(activity);
            Rows.BookingResource resource = repo.resourceOf(activity.getIntent().getStringExtra(BookingDetailActivity.EXTRA_ID));
            if (resource != null) return spaceId.equals(resource.spaceId);
            String groupId = activity.getIntent().getStringExtra(BookingDetailActivity.EXTRA_GROUP_ID);
            if (groupId != null) for (Rows.BookingResource row : repo.bookingResources(groupId))
                if (spaceId.equals(row.spaceId)) return true;
        }
        return false;
    }

    static class VH extends RecyclerView.ViewHolder {
        final TextView category;
        final TextView nick;
        final TextView time;
        final TextView content;
        final ImageView thumb;
        final Chip location;
        final TextView locationDetail;

        VH(@NonNull View v) {
            super(v);
            category = v.findViewById(R.id.tv_category);
            nick = v.findViewById(R.id.tv_nick);
            time = v.findViewById(R.id.tv_time);
            content = v.findViewById(R.id.tv_content);
            thumb = v.findViewById(R.id.iv_thumb);
            location = v.findViewById(R.id.note_location);
            locationDetail = v.findViewById(R.id.note_location_detail);
        }
    }
}
