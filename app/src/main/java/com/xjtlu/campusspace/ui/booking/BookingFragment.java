package com.xjtlu.campusspace.ui.booking;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.tabs.TabLayout;
import com.xjtlu.campusspace.R;
import com.xjtlu.campusspace.adapter.BookableAdapter;
import com.xjtlu.campusspace.adapter.BookableVM;
import com.xjtlu.campusspace.core.BookingSchedule;
import com.xjtlu.campusspace.core.TimeProvider;
import com.xjtlu.campusspace.core.TimeText;
import com.xjtlu.campusspace.data.Repo;
import com.xjtlu.campusspace.data.entity.LibrarySeat;
import com.xjtlu.campusspace.data.entity.Space;
import com.xjtlu.campusspace.data.store.Rows;
import com.xjtlu.campusspace.i18n.L10n;
import com.xjtlu.campusspace.ui.SpaceUi;
import com.xjtlu.campusspace.ui.cb.CbSeatActivity;
import com.xjtlu.campusspace.ui.widget.ScrollTopButton;
import java.util.ArrayList;
import java.util.List;

/** Category labels are presentation; available zones and resources come from the database. */
public class BookingFragment extends Fragment {
    private static final String[] CATEGORIES = {"DISCUSSION_ROOM", "QUIET_POD", "DISCUSSION_AREA", "LIBRARY_SEAT"};
    private static final int[] LABEL_IDS = {
            R.string.booking_category_discussion_room, R.string.booking_category_quiet_pod,
            R.string.booking_category_discussion_area, R.string.booking_category_library_seat};
    private Repo repo;
    private int category;
    private String groupId;
    private final List<Rows.BookingGroup> groups = new ArrayList<>();
    private TabLayout tabs;
    private View zoneRow, zoneArrow;
    private TextView zoneValue;
    private RecyclerView rv;
    private TextView empty;
    private LinearLayout nowContainer;
    private TextView nowEmpty;
    private View cardNow;
    private BookableAdapter adapter;
    private static final Object TAG_CB = "cb";
    private int lastCategory;
    private boolean restoringTab;

    @Nullable @Override public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup parent,
                                                @Nullable Bundle state) {
        return inflater.inflate(R.layout.fragment_booking, parent, false);
    }

    @Override public void onViewCreated(@NonNull View v, @Nullable Bundle state) {
        repo = Repo.get(requireContext());
        zoneRow = v.findViewById(R.id.booking_zone_row);
        zoneValue = v.findViewById(R.id.booking_zone_value);
        zoneArrow = v.findViewById(R.id.booking_zone_arrow);
        empty = v.findViewById(R.id.tv_empty);
        nowContainer = v.findViewById(R.id.container_now);
        nowEmpty = v.findViewById(R.id.tv_now_empty);
        cardNow = v.findViewById(R.id.card_now);
        rv = v.findViewById(R.id.rv);
        rv.setLayoutManager(new LinearLayoutManager(requireContext()));
        adapter = new BookableAdapter(this::open);
        rv.setAdapter(adapter);
        ScrollTopButton.attach(rv, v.findViewById(R.id.btn_scroll_top));
        tabs = v.findViewById(R.id.tabs);
        for (int i = 0; i < LABEL_IDS.length - 1; i++) {
            tabs.addTab(tabs.newTab().setText(L10n.s(LABEL_IDS[i])).setTag(i));
        }
        tabs.addTab(tabs.newTab().setText(L10n.s(R.string.cb_entry_title)).setTag(TAG_CB));
        tabs.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override public void onTabSelected(TabLayout.Tab tab) {
                Object tag = tab.getTag();
                if (TAG_CB.equals(tag)) {
                    startActivity(new Intent(requireContext(), CbSeatActivity.class));
                    restoreCategoryTab();
                    return;
                }
                if (restoringTab) return;
                category = (Integer) tag;
                lastCategory = category;
                groupId = null;
                buildGroups();
                rv.scrollToPosition(0);
            }
            @Override public void onTabUnselected(TabLayout.Tab tab) {}
            @Override public void onTabReselected(TabLayout.Tab tab) {
                Object tag = tab.getTag();
                if (TAG_CB.equals(tag)) {
                    startActivity(new Intent(requireContext(), CbSeatActivity.class));
                    restoreCategoryTab();
                }
            }
        });
        buildGroups();
        repo.ensureLoaded(() -> {
            if (isAdded() && getView() != null && repo.isLoaded()) buildGroups();
        });
    }

    @Override public void onResume() {
        super.onResume();
        if (repo != null) repo.ensureLoaded(() -> {
            if (isAdded() && getView() != null && repo.isLoaded()) buildGroups();
        });
    }
    @Override public void onHiddenChanged(boolean hidden) { super.onHiddenChanged(hidden); if (!hidden) refresh(); }

    private void buildGroups() {
        int libraryIndex = CATEGORIES.length - 1;
        boolean hasLibrary = !repo.bookingGroups(CATEGORIES[libraryIndex]).isEmpty();
        TabLayout.Tab libraryTab = findTabByTag(libraryIndex);
        if (hasLibrary && libraryTab == null) {
            tabs.addTab(tabs.newTab().setText(L10n.s(LABEL_IDS[libraryIndex])).setTag(libraryIndex));
        } else if (!hasLibrary && libraryTab != null) {
            tabs.removeTab(libraryTab);
        }
        if (!hasLibrary && category == libraryIndex) {
            category = 0;
            lastCategory = 0;
            groupId = null;
        }
        groups.clear(); groups.addAll(repo.bookingGroups(CATEGORIES[category]));
        updateZoneSelector();
        refresh();
    }

    private TabLayout.Tab findTabByTag(Object tag) {
        for (int i = 0; i < tabs.getTabCount(); i++) {
            TabLayout.Tab t = tabs.getTabAt(i);
            if (t != null && tag.equals(t.getTag())) return t;
        }
        return null;
    }

    private void restoreCategoryTab() {
        restoringTab = true;
        TabLayout.Tab target = findTabByTag(lastCategory);
        if (target != null) target.select();
        restoringTab = false;
    }

    private void updateZoneSelector() {
        String label = L10n.s(R.string.booking_category_all);
        boolean selected = false;
        for (Rows.BookingGroup group : groups) {
            if (group.id.equals(groupId)) {
                label = group.label;
                selected = true;
                break;
            }
        }
        if (!selected) groupId = null;
        if (groups.size() == 1) label = groups.get(0).label;
        zoneValue.setText(label);
        zoneRow.setVisibility(groups.isEmpty() ? View.GONE : View.VISIBLE);
        boolean canSelect = groups.size() > 1;
        zoneArrow.setVisibility(canSelect ? View.VISIBLE : View.GONE);
        zoneRow.setOnClickListener(canSelect ? this::pickZone : null);
        zoneRow.setClickable(canSelect);
        zoneRow.setFocusable(canSelect);
    }

    private void pickZone(View view) {
        List<Rows.BookingGroup> options = new ArrayList<>(groups);
        String[] labels = new String[options.size() + 1];
        labels[0] = L10n.s(R.string.booking_category_all);
        int checked = 0;
        for (int i = 0; i < options.size(); i++) {
            Rows.BookingGroup group = options.get(i);
            labels[i + 1] = group.label;
            if (group.id.equals(groupId)) checked = i + 1;
        }
        new AlertDialog.Builder(requireContext()).setTitle(R.string.booking_zone)
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    groupId = which == 0 ? null : options.get(which - 1).id;
                    dialog.dismiss();
                    updateZoneSelector();
                    refresh();
                    rv.scrollToPosition(0);
                })
                .setNegativeButton(R.string.home_cancel, null).show();
    }

    private void open(BookableVM vm) {
        Space space = repo.spaceOf(vm.spaceId);
        if (SpaceUi.usesLocationDetail(space)) {
            SpaceUi.open(requireContext(), space);
            return;
        }
        Intent i = new Intent(requireContext(), BookingDetailActivity.class);
        i.putExtra(BookingDetailActivity.EXTRA_ID, vm.id);
        i.putExtra(BookingDetailActivity.EXTRA_GROUP_ID, vm.groupId);
        startActivity(i);
    }

    private void refresh() {
        if (repo == null || getView() == null || !repo.isLoaded()) return;
        List<BookableVM> items = new ArrayList<>();
        int nowMin = TimeProvider.minuteOfDay();
        for (Rows.BookingGroup group : groups) {
            if (groupId != null && !groupId.equals(group.id)) continue;
            List<Rows.BookingResource> resources = repo.bookingResources(group.id);
            if (BookableVM.MODE_SEATS.equals(group.displayMode)) {
                List<LibrarySeat> seats = repo.seatsOfGroup(group.id, 0);
                int free = 0, known = 0;
                for (LibrarySeat seat : seats) {
                    if (!LibrarySeat.UNKNOWN.equals(seat.status)) known++;
                    if (LibrarySeat.AVAILABLE.equals(seat.status) || LibrarySeat.PART_FREE.equals(seat.status)) free++;
                }
                String stat = known == 0 ? L10n.s(R.string.booking_seats_unknown)
                        : L10n.s(known < seats.size() ? R.string.booking_seats_stat_partial
                                : R.string.booking_seats_stat, free, seats.size());
                BookableVM vm = new BookableVM(group.id, group.label,
                        L10n.s(R.string.booking_library_subtitle, seats.size()),
                        L10n.s(LABEL_IDS[category]), stat, known == 0 ? 0xFF7D8592 : color(free, seats.size()),
                        resources.isEmpty() ? "" : repo.bookingUrlForResource(resources.get(0).id), group.displayMode);
                vm.groupId = group.id;
                if (!resources.isEmpty()) vm.spaceId = resources.get(0).spaceId;
                vm.freeNow = free > 0;
                vm.freeUnits = free;
                vm.totalUnits = seats.size();
                items.add(vm);
                continue;
            }
            for (Rows.BookingResource resource : resources) {
                Space space = repo.spaceOf(resource.spaceId);
                BookingSchedule schedule = BookableVM.MODE_TIMELINE.equals(group.displayMode) && space != null
                        ? BookingSchedule.fromTimetable(repo.lecturesOn(resource.spaceId, 0))
                        : BookingSchedule.of(repo.slotsOf(resource.id, 0));
                BookingSchedule.Range longest = schedule.longestFreeAfter(nowMin);
                String stat;
                int statusColor;
                if (longest != null) {
                    stat = L10n.s(R.string.booking_longest_remaining, TimeText.hhmm(longest.startMin),
                            TimeText.hhmm(longest.endMin));
                    statusColor = 0xFF0E9F6E;
                } else if (schedule.ranges.isEmpty()) {
                    stat = L10n.s(R.string.booking_slots_none);
                    statusColor = 0xFF7D8592;
                } else {
                    stat = L10n.s(R.string.booking_no_remaining_slots);
                    statusColor = 0xFFE05252;
                }
                BookableVM vm = new BookableVM(resource.id, resource.label,
                        space == null ? group.label
                                : L10n.s(R.string.booking_group_with_space, group.label, SpaceUi.subtitle(space)),
                        L10n.s(LABEL_IDS[category]), stat, statusColor, repo.bookingUrlForResource(resource.id), group.displayMode);
                vm.groupId = group.id; vm.spaceId = resource.spaceId;
                BookingSchedule.Range current = schedule.freeAt(nowMin);
                if (current != null) {
                    vm.freeNow = true;
                    vm.freeUnits = current.duration();
                    vm.freeUntilMin = current.endMin;
                }
                items.add(vm);
            }
        }
        adapter.setItems(items);
        renderNow(items);
        rv.setVisibility(items.isEmpty() ? View.GONE : View.VISIBLE);
        empty.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
        empty.setText(L10n.s(R.string.booking_empty));
    }

    private void renderNow(List<BookableVM> items) {
        nowContainer.removeAllViews();
        cardNow.setVisibility(items.isEmpty() ? View.GONE : View.VISIBLE);
        List<BookableVM> free = new ArrayList<>();
        for (BookableVM vm : items) if (vm.freeNow) free.add(vm);
        free.sort((a, b) -> Integer.compare(b.freeUnits, a.freeUnits));
        int count = Math.min(3, free.size());
        nowEmpty.setText(L10n.s(R.string.booking_now_empty, L10n.s(LABEL_IDS[category])));
        nowEmpty.setVisibility(count == 0 ? View.VISIBLE : View.GONE);
        nowContainer.setVisibility(count == 0 ? View.GONE : View.VISIBLE);
        for (int i = 0; i < count; i++) {
            BookableVM vm = free.get(i);
            View row = getLayoutInflater().inflate(R.layout.item_now, nowContainer, false);
            ((TextView) row.findViewById(R.id.tv_now_name)).setText(vm.title);
            ((TextView) row.findViewById(R.id.tv_now_sub)).setText(vm.subtitle);
            TextView stat = row.findViewById(R.id.tv_now_stat);
            stat.setText(nowStatText(vm));
            stat.setTextColor(0xFF0E9F6E);
            row.setOnClickListener(v -> open(vm));
            nowContainer.addView(row);
        }
    }

    private String nowStatText(BookableVM vm) {
        if (BookableVM.MODE_SEATS.equals(vm.mode))
            return L10n.s(R.string.booking_now_seats, vm.freeUnits, vm.totalUnits);
        return L10n.s(R.string.booking_now_free_until, TimeText.hhmm(vm.freeUntilMin));
    }

    private int color(int free, int total) {
        if (total == 0) return 0xFF7D8592;
        if (free == 0) return 0xFFE05252;
        return free * 2 >= total ? 0xFF0E9F6E : 0xFFE5A000;
    }
}
