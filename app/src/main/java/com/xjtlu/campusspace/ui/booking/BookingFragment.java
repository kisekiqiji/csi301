package com.xjtlu.campusspace.ui.booking;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.tabs.TabLayout;
import com.xjtlu.campusspace.R;
import com.xjtlu.campusspace.adapter.BookableAdapter;
import com.xjtlu.campusspace.adapter.BookableVM;
import com.xjtlu.campusspace.core.StatusCalculator;
import com.xjtlu.campusspace.core.TimeProvider;
import com.xjtlu.campusspace.core.TimeText;
import com.xjtlu.campusspace.data.Repo;
import com.xjtlu.campusspace.data.entity.BookableSlot;
import com.xjtlu.campusspace.data.entity.Lecture;
import com.xjtlu.campusspace.data.entity.LibrarySeat;
import com.xjtlu.campusspace.data.entity.Space;
import com.xjtlu.campusspace.data.store.Rows;
import com.xjtlu.campusspace.i18n.L10n;
import com.xjtlu.campusspace.ui.SpaceUi;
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
    private Spinner spinner;
    private RecyclerView rv;
    private TextView empty;
    private LinearLayout nowContainer;
    private TextView nowEmpty;
    private View cardNow;
    private BookableAdapter adapter;

    @Nullable @Override public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup parent,
                                                @Nullable Bundle state) {
        return inflater.inflate(R.layout.fragment_booking, parent, false);
    }

    @Override public void onViewCreated(@NonNull View v, @Nullable Bundle state) {
        repo = Repo.get(requireContext());
        spinner = v.findViewById(R.id.spinner_zone);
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
            tabs.addTab(tabs.newTab().setText(L10n.s(LABEL_IDS[i])));
        }
        tabs.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override public void onTabSelected(TabLayout.Tab tab) {
                category = tab.getPosition();
                groupId = null;
                buildGroups();
                rv.scrollToPosition(0);
            }
            @Override public void onTabUnselected(TabLayout.Tab tab) {}
            @Override public void onTabReselected(TabLayout.Tab tab) {}
        });
        spinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> p, View child, int position, long id) {
                groupId = position > 0 && position <= groups.size() ? groups.get(position - 1).id : null;
                refresh();
            }
            @Override public void onNothingSelected(AdapterView<?> p) {}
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
        TabLayout.Tab libraryTab = tabs.getTabAt(libraryIndex);
        if (hasLibrary && libraryTab == null) {
            tabs.addTab(tabs.newTab().setText(L10n.s(LABEL_IDS[libraryIndex])));
        } else if (!hasLibrary && libraryTab != null) {
            tabs.removeTab(libraryTab);
        }
        if (!hasLibrary && category == libraryIndex) {
            category = 0;
            groupId = null;
        }
        groups.clear(); groups.addAll(repo.bookingGroups(CATEGORIES[category]));
        List<String> labels = new ArrayList<>(); labels.add(L10n.s(R.string.booking_category_all));
        int selected = 0;
        for (Rows.BookingGroup group : groups) {
            labels.add(group.label);
            if (group.id.equals(groupId)) selected = labels.size() - 1;
        }
        ArrayAdapter<String> choices = new ArrayAdapter<>(requireContext(), android.R.layout.simple_spinner_item, labels);
        choices.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(choices); spinner.setSelection(selected);
        refresh();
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
                String stat;
                int statusColor = 0xFF7D8592;
                boolean freeNow = false;
                int freeUnits = 0, totalUnits = 0, freeUntilMin = -1;
                if (BookableVM.MODE_TIMELINE.equals(group.displayMode)) {
                    int nowMin = TimeProvider.minuteOfDay();
                    List<Lecture> lectures = repo.lecturesOn(resource.spaceId, 0);
                    StatusCalculator.State status = space == null ? StatusCalculator.State.UNKNOWN
                            : StatusCalculator.of(lectures, nowMin);
                    stat = status == StatusCalculator.State.FREE ? L10n.s(R.string.booking_timetable_free)
                            : status == StatusCalculator.State.SOON ? L10n.s(R.string.booking_timetable_soon)
                            : status == StatusCalculator.State.IN_CLASS ? L10n.s(R.string.booking_timetable_in_class)
                            : L10n.s(R.string.booking_timetable_unknown);
                    statusColor = status == StatusCalculator.State.FREE ? 0xFF0E9F6E
                            : status == StatusCalculator.State.UNKNOWN ? 0xFF7D8592 : 0xFFE5A000;
                    freeNow = status == StatusCalculator.State.FREE;
                    if (freeNow) {
                        Lecture next = StatusCalculator.nextLecture(lectures, nowMin);
                        freeUntilMin = next == null ? 22 * 60 : Math.min(22 * 60, next.startMin);
                        freeUnits = Math.max(0, freeUntilMin - nowMin);
                    }
                } else {
                    int[] st = repo.slotStats(resource.id, 0);
                    stat = st[0] < 0 ? L10n.s(R.string.booking_slots_unknown)
                            : st[1] == 0 ? L10n.s(R.string.booking_slots_none)
                            : L10n.s(R.string.booking_slots_stat, st[0], st[1]);
                    if (st[0] >= 0 && st[1] > 0) statusColor = color(st[0], st[1]);
                    int[] now = nowSlotStats(resource.id, TimeProvider.minuteOfDay());
                    freeNow = now[0] > 0;
                    freeUnits = now[1];
                    totalUnits = now[2];
                }
                BookableVM vm = new BookableVM(resource.id, resource.label,
                        space == null ? group.label
                                : L10n.s(R.string.booking_group_with_space, group.label, SpaceUi.subtitle(space)),
                        L10n.s(LABEL_IDS[category]), stat, statusColor, repo.bookingUrlForResource(resource.id), group.displayMode);
                vm.groupId = group.id; vm.spaceId = resource.spaceId;
                vm.freeNow = freeNow; vm.freeUnits = freeUnits;
                vm.totalUnits = totalUnits; vm.freeUntilMin = freeUntilMin;
                items.add(vm);
            }
        }
        adapter.setItems(items);
        renderNow(items);
        rv.setVisibility(items.isEmpty() ? View.GONE : View.VISIBLE);
        empty.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
        empty.setText(L10n.s(R.string.booking_empty));
    }

    private int[] nowSlotStats(String resourceId, int nowMin) {
        boolean freeNow = false;
        int free = 0, total = 0;
        for (BookableSlot slot : repo.slotsOf(resourceId, 0)) {
            if (slot.endMin <= nowMin) continue;
            total++;
            if (!BookableSlot.FREE.equals(slot.status)) continue;
            free++;
            if (slot.startMin <= nowMin && nowMin < slot.endMin) freeNow = true;
        }
        return new int[]{freeNow ? 1 : 0, free, total};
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
        if (BookableVM.MODE_TIMELINE.equals(vm.mode) && vm.freeUntilMin >= 0)
            return L10n.s(R.string.booking_now_free_until, TimeText.hhmm(vm.freeUntilMin));
        if (BookableVM.MODE_SEATS.equals(vm.mode))
            return L10n.s(R.string.booking_now_seats, vm.freeUnits, vm.totalUnits);
        return L10n.s(R.string.booking_now_slots, vm.freeUnits);
    }

    private int color(int free, int total) {
        if (total == 0) return 0xFF7D8592;
        if (free == 0) return 0xFFE05252;
        return free * 2 >= total ? 0xFF0E9F6E : 0xFFE5A000;
    }
}
