package com.xjtlu.campusspace.ui;

import android.content.Context;
import android.content.Intent;
import android.text.TextUtils;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;
import androidx.annotation.StringRes;
import com.xjtlu.campusspace.R;
import com.xjtlu.campusspace.core.StatusCalculator;
import com.xjtlu.campusspace.core.TimeProvider;
import com.xjtlu.campusspace.data.Repo;
import com.xjtlu.campusspace.data.entity.Facility;
import com.xjtlu.campusspace.data.entity.Space;
import com.xjtlu.campusspace.data.entity.LibrarySeat;
import com.xjtlu.campusspace.data.store.Rows;
import com.xjtlu.campusspace.i18n.L10n;
import com.xjtlu.campusspace.ui.booking.BookingDetailActivity;
import com.xjtlu.campusspace.ui.facility.FacilityDetailActivity;
import com.xjtlu.campusspace.ui.home.RoomDetailActivity;
import com.xjtlu.campusspace.ui.note.NotePublishActivity;
import com.xjtlu.campusspace.util.BuildingArtwork;
import java.util.ArrayList;
import java.util.List;

/** Shared navigation uses stored identifiers, never guesses an object's type from its ID. */
public final class SpaceUi {
    private SpaceUi() {}

    public static String typeLabel(Space s) {
        return L10n.s(typeLabelRes(s));
    }

    @StringRes public static int typeLabelRes(Space s) {
        if (s.isDiscussionArea()) return R.string.common_type_discussion_area;
        switch (s.type == null ? "" : s.type) {
            case "CLASSROOM":
                if ("STANDARD_CLASSROOM".equals(s.size)) return R.string.common_type_standard_classroom;
                if ("LECTURE_THEATRE".equals(s.size)) return R.string.common_type_lecture_theatre;
                if ("LARGE_LECTURE_THEATRE".equals(s.size)) return R.string.common_type_large_lecture_theatre;
                if ("FLEXIBLE_TEACHING".equals(s.size)) return R.string.common_type_flexible_teaching;
                if ("COMPUTER_LAB".equals(s.size)) return R.string.common_type_computer_lab;
                if ("MEETING_ROOM".equals(s.size)) return R.string.common_type_meeting_room;
                if ("TRAINING_ROOM".equals(s.size)) return R.string.common_type_training_room;
                return "LARGE".equals(s.size) ? R.string.common_type_classroom_large : R.string.common_type_classroom;
            case "DISCUSSION_ROOM": return R.string.common_type_discussion_room;
            case "QUIET_POD": return R.string.common_type_quiet_pod;
            case Space.TYPE_BOOKABLE_DISCUSSION_AREA: return R.string.common_type_discussion_area;
            case "PUBLIC_REST": return R.string.common_type_public_rest;
            case Space.TYPE_OPEN_SEATING: case "OPEN_SEAT_AREA": return R.string.common_type_open_seating;
            case "LIBRARY_AREA": return R.string.common_type_library_area;
            default: return R.string.common_type_public_space;
        }
    }

    public static String subtitle(Space s) {
        if (s.tableSeating != null) {
            return L10n.s(R.string.facility_public_tables_summary, s.building,
                    s.tableSeating.tableCount, s.tableSeating.seatsPerTable);
        }
        String floor = s.floorCode == null || s.floorCode.isEmpty() ? s.floor + "F" : s.floorCode;
        String type = typeLabel(s);
        if (s.hasCapacityRange()) {
            return L10n.s(R.string.common_space_subtitle, s.building, floor, type) + " · " + capacityRange(s);
        }
        return s.capacity > 0
                ? L10n.s(R.string.common_space_subtitle_capacity, s.building, floor, type, s.capacity)
                : L10n.s(R.string.common_space_subtitle, s.building, floor, type);
    }

    public static String capacityRange(Space space) {
        return L10n.s(R.string.common_capacity_range, space.minimumOccupancy, space.capacity);
    }

    public static StatusCalculator.State state(Repo repo, Space s) {
        if ("CLASSROOM".equals(s.type) || s.isDiscussionArea() || repo.hasSchedule(s.id, 0)) {
            return StatusCalculator.of(repo.lecturesOn(s.id, 0), TimeProvider.minuteOfDay());
        }
        Rows.BookingGroup group = repo.bookingGroupForSpace(s.id);
        if (group != null && "SLOTS".equals(group.displayMode)) {
            int free = 0, total = 0;
            for (Rows.BookingResource resource : repo.bookingResources(group.id)) {
                if (!s.id.equals(resource.spaceId)) continue;
                int[] stats = repo.slotStats(resource.id, 0);
                if (stats[0] < 0) return StatusCalculator.State.UNKNOWN;
                free += stats[0]; total += stats[1];
            }
            if (total > 0) return free > 0 ? StatusCalculator.State.FREE : StatusCalculator.State.IN_CLASS;
        }
        if (group != null && "SEATS".equals(group.displayMode)) {
            int known = 0, total = 0;
            for (LibrarySeat seat : repo.seatsOfGroup(group.id, 0)) {
                if (!s.id.equals(seat.spaceId)) continue;
                total++;
                if (LibrarySeat.AVAILABLE.equals(seat.status))
                    return StatusCalculator.State.FREE;
                if (!LibrarySeat.UNKNOWN.equals(seat.status) && !LibrarySeat.PART_FREE.equals(seat.status)) known++;
            }
            if (total > 0 && known == total) return StatusCalculator.State.IN_CLASS;
        }
        return StatusCalculator.State.UNKNOWN;
    }

    public static void open(Context context, Space space) {
        open(context, space, 0, -1);
    }

    public static void open(Context context, Space space, int dayOffset, int queryMinute) {
        if (usesLocationDetail(space)) {
            Intent intent = new Intent(context, FacilityDetailActivity.class);
            intent.putExtra(FacilityDetailActivity.EXTRA_SPACE_ID, space.id);
            context.startActivity(intent);
            return;
        }
        Repo repo = Repo.get(context);
        Rows.BookingGroup group = repo.bookingGroupForSpace(space.id);
        if (group != null && !"CLASSROOM".equals(space.type) && !space.isDiscussionArea()) {
            for (Rows.BookingResource resource : repo.bookingResources(group.id)) {
                if (space.id.equals(resource.spaceId)) {
                    Intent i = new Intent(context, BookingDetailActivity.class);
                    i.putExtra(BookingDetailActivity.EXTRA_ID, resource.id);
                    i.putExtra(BookingDetailActivity.EXTRA_GROUP_ID, group.id);
                    i.putExtra(RoomDetailActivity.EXTRA_DAY_OFFSET, dayOffset);
                    i.putExtra(RoomDetailActivity.EXTRA_QUERY_MINUTE, queryMinute);
                    context.startActivity(i);
                    return;
                }
            }
        }
        Intent i = new Intent(context, RoomDetailActivity.class);
        i.putExtra(RoomDetailActivity.EXTRA_SPACE_ID, space.id);
        i.putExtra(RoomDetailActivity.EXTRA_DAY_OFFSET, dayOffset);
        i.putExtra(RoomDetailActivity.EXTRA_QUERY_MINUTE, queryMinute);
        context.startActivity(i);
    }

    public static boolean usesLocationDetail(Space space) {
        return space != null && ("PUBLIC_REST".equals(space.type) || Space.TYPE_OPEN_SEATING.equals(space.type)
                || "OPEN_SEAT_AREA".equals(space.type));
    }

    public static String locationPoint(Space space) {
        if (!space.locationHint.isEmpty()) {
            String prefix = space.floorCode + " ";
            return space.locationHint.startsWith(prefix)
                    ? space.locationHint.substring(prefix.length()) : space.locationHint;
        }
        if (!Space.TYPE_BOOKABLE_DISCUSSION_AREA.equals(space.type)) return "";
        String prefix = space.building + "-" + space.floorCode + " ";
        String point = space.name.startsWith(prefix) ? space.name.substring(prefix.length()) : space.name;
        int suffix = point.length() - 4;
        if (suffix < 0) return point;
        int direction;
        switch (point.substring(suffix)) {
            case "(SE)": direction = R.string.facility_direction_se; break;
            case "(NE)": direction = R.string.facility_direction_ne; break;
            case "(NW)": direction = R.string.facility_direction_nw; break;
            case "(SW)": direction = R.string.facility_direction_sw; break;
            default: return point;
        }
        return L10n.s(R.string.facility_point_with_direction, point.substring(0, suffix).trim(), L10n.s(direction));
    }

    public static void bindLocationGuide(View guide, String building, String floor, String point, boolean showArtwork) {
        setLocationStep(guide, R.id.facility_guide_building, building);
        setLocationStep(guide, R.id.facility_guide_floor, floor);
        setLocationStep(guide, R.id.facility_guide_point, point);
        if (showArtwork) {
            ImageView drawing = guide.findViewById(R.id.facility_guide_artwork);
            BuildingArtwork.bind(drawing, building);
            drawing.setVisibility(View.VISIBLE);
        }
    }

    private static void setLocationStep(View guide, int id, String value) {
        TextView step = guide.findViewById(id);
        step.setText(value.isEmpty() ? L10n.s(R.string.facility_location_unspecified) : value);
    }

    public static void publish(Context context, String spaceId, String equipmentId) {
        Intent i = new Intent(context, NotePublishActivity.class);
        i.putExtra(NotePublishActivity.EXTRA_SPACE_ID, spaceId);
        i.putExtra(NotePublishActivity.EXTRA_EQUIPMENT_ID, equipmentId);
        context.startActivity(i);
    }

    public static void openEquipment(Context context, String equipmentId) {
        Intent intent = new Intent(context, FacilityDetailActivity.class);
        intent.putExtra(FacilityDetailActivity.EXTRA_EQUIPMENT_ID, equipmentId);
        context.startActivity(intent);
    }

    public static String equipmentLocation(Facility equipment) {
        return locationSummary(equipment.building, equipment.floorCode, equipment.locationOnFloor());
    }

    public static String locationSummary(String building, String floor, String point) {
        List<String> parts = new ArrayList<>();
        if (!building.isEmpty()) parts.add(building);
        if (!floor.isEmpty()) parts.add(floor);
        if (!point.isEmpty()) parts.add(point);
        return TextUtils.join(" · ", parts);
    }
}
