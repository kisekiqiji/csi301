package com.xjtlu.campusspace.ui;

import android.os.Bundle;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;
import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentTransaction;
import androidx.lifecycle.Lifecycle;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.xjtlu.campusspace.R;
import com.xjtlu.campusspace.core.DemoClock;
import com.xjtlu.campusspace.data.Repo;
import com.xjtlu.campusspace.i18n.L10n;
import com.xjtlu.campusspace.ui.account.ProfileFragment;
import com.xjtlu.campusspace.ui.booking.BookingFragment;
import com.xjtlu.campusspace.ui.facility.FacilityFragment;
import com.xjtlu.campusspace.ui.home.BuildingSelectionFragment;
import com.xjtlu.campusspace.ui.note.NotesFragment;
import com.xjtlu.campusspace.ui.home.HomeFragment;

public class MainActivity extends BaseActivity {
    private static final String BUILDINGS_TAG = "buildings";
    private static final String SPACES_TAG = "home";
    private static final String STATE_DIRECTORY = "showing_building_directory";
    private static final String STATE_TAB = "selected_tab";
    private BottomNavigationView nav;
    private TextView loadState;
    private Repo repo;
    private boolean showingBuildingDirectory = true;
    private final OnBackPressedCallback returnToBuildings = new OnBackPressedCallback(false) {
        @Override public void handleOnBackPressed() { openDirectoryFromSpaces(); }
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        DemoClock.restore(this);
        setContentView(R.layout.activity_main);
        repo = Repo.get(this);
        nav = findViewById(R.id.bottom_nav);
        loadState = findViewById(R.id.tv_load_state);
        if (state != null) {
            showingBuildingDirectory = state.getBoolean(STATE_DIRECTORY, true);
            nav.getMenu().findItem(state.getInt(STATE_TAB, R.id.tab_home)).setChecked(true);
        }
        getOnBackPressedDispatcher().addCallback(this, returnToBuildings);
        nav.setOnItemSelectedListener(item -> {
            if (!repo.isLoaded()) return false;
            show(item.getItemId());
            return true;
        });
        nav.setOnItemReselectedListener(item -> {
            if (item.getItemId() == R.id.tab_home && !showingBuildingDirectory) openDirectoryFromSpaces();
        });
        loadState.setOnClickListener(v -> loadCampusData());
        show(nav.getSelectedItemId());
        loadCampusData();
    }

    @Override protected void onSaveInstanceState(@NonNull Bundle state) {
        super.onSaveInstanceState(state);
        state.putBoolean(STATE_DIRECTORY, showingBuildingDirectory);
        state.putInt(STATE_TAB, nav.getSelectedItemId());
    }

    public void loadCampusData() {
        for (int n = 0; n < nav.getMenu().size(); n++) nav.getMenu().getItem(n).setEnabled(false);
        loadState.setVisibility(View.GONE);
        repo.ensureLoaded(() -> {
            if (isFinishing() || isDestroyed()) return;
            String error = repo.getLoadError();
            if (error != null || !repo.isLoaded()) {
                loadState.setText(L10n.s(R.string.main_load_error,
                        error == null ? L10n.s(R.string.main_data_unavailable) : error));
                boolean directory = showingBuildingDirectory && nav.getSelectedItemId() == R.id.tab_home;
                loadState.setVisibility(directory ? View.GONE : View.VISIBLE);
                return;
            }
            for (int n = 0; n < nav.getMenu().size(); n++) nav.getMenu().getItem(n).setEnabled(true);
        });
    }

    public void showSpaces(@Nullable String building, boolean publicScope) {
        showingBuildingDirectory = false;
        HomeFragment spaces = (HomeFragment) page(SPACES_TAG);
        spaces.setBuildingSelection(building, publicScope);
        showPage(spaces, SPACES_TAG);
    }

    public void showBuildingDirectory(@Nullable String building, boolean publicScope) {
        showingBuildingDirectory = true;
        BuildingSelectionFragment directory = (BuildingSelectionFragment) page(BUILDINGS_TAG);
        directory.setSelection(building, publicScope);
        showPage(directory, BUILDINGS_TAG);
    }

    private void openDirectoryFromSpaces() {
        HomeFragment spaces = (HomeFragment) getSupportFragmentManager().findFragmentByTag(SPACES_TAG);
        if (spaces != null) spaces.openBuildingDirectory();
    }

    private void show(int id) {
        String tag = id == R.id.tab_booking ? "booking" : id == R.id.tab_facility ? "facility"
                : id == R.id.tab_notes ? "notes" : id == R.id.tab_profile ? "profile"
                : showingBuildingDirectory ? BUILDINGS_TAG : SPACES_TAG;
        showPage(page(tag), tag);
    }

    private Fragment page(String tag) {
        Fragment existing = getSupportFragmentManager().findFragmentByTag(tag);
        if (existing != null) return existing;
        switch (tag) {
            case "booking": return new BookingFragment();
            case "facility": return new FacilityFragment();
            case "notes": return NotesFragment.newInstance(null, false, null);
            case "profile": return new ProfileFragment();
            case BUILDINGS_TAG: return new BuildingSelectionFragment();
            default: return new HomeFragment();
        }
    }

    private void showPage(Fragment target, String tag) {
        boolean directory = BUILDINGS_TAG.equals(tag);
        loadState.setVisibility(!directory && repo.getLoadError() != null ? View.VISIBLE : View.GONE);
        returnToBuildings.setEnabled(SPACES_TAG.equals(tag));
        FragmentTransaction ft = getSupportFragmentManager().beginTransaction();
        for (Fragment fragment : getSupportFragmentManager().getFragments()) {
            if (fragment != target && fragment.isAdded()) {
                ft.hide(fragment);
                ft.setMaxLifecycle(fragment, Lifecycle.State.STARTED);
            }
        }
        if (!target.isAdded()) ft.add(R.id.container, target, tag);
        else ft.show(target);
        ft.setMaxLifecycle(target, Lifecycle.State.RESUMED);
        ft.commitNowAllowingStateLoss();
    }

    @Override protected void onResume() {
        super.onResume();
        if (repo != null && repo.isLoaded()) repo.ensureLoaded(null);
    }

    public void selectTab(int index) {
        nav.setSelectedItemId(index == 0 ? R.id.tab_home : index == 1 ? R.id.tab_booking
                : index == 3 ? R.id.tab_notes : index == 4 ? R.id.tab_profile : R.id.tab_facility);
    }

    public void toast(@NonNull String message) { Toast.makeText(this, message, Toast.LENGTH_SHORT).show(); }
}
