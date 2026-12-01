package com.xjtlu.campusspace.ui;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentTransaction;
import androidx.lifecycle.Lifecycle;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.xjtlu.campusspace.R;
import com.xjtlu.campusspace.core.DemoClock;
import com.xjtlu.campusspace.core.TimeProvider;
import com.xjtlu.campusspace.data.Repo;
import com.xjtlu.campusspace.i18n.L10n;
import com.xjtlu.campusspace.ui.account.ProfileFragment;
import com.xjtlu.campusspace.ui.booking.BookingFragment;
import com.xjtlu.campusspace.ui.demo.DemoConsoleActivity;
import com.xjtlu.campusspace.ui.facility.FacilityFragment;
import com.xjtlu.campusspace.ui.home.BuildingSelectionActivity;
import com.xjtlu.campusspace.ui.note.NotesFragment;
import com.xjtlu.campusspace.ui.home.HomeFragment;

import androidx.activity.result.ActivityResult;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;

public class MainActivity extends BaseActivity {
    private BottomNavigationView nav;
    private TextView dataLabel, loadState;
    private Repo repo;
    private boolean pickerShown;
    private boolean coldStart;
    private boolean pickerReturned;

    /** 启动先让用户选「下一站去哪里学习」，选完带着楼栋回首页。 */
    private final ActivityResultLauncher<Intent> buildingPicker = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), (ActivityResult result) -> {
                if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                    Intent data = result.getData();
                    String code = data.getStringExtra(BuildingSelectionActivity.EXTRA_BUILDING);
                    if (code != null && repo != null) {
                        repo.pendingBuilding = code;
                        repo.pendingScopePublic = data.getBooleanExtra(
                                BuildingSelectionActivity.EXTRA_PUBLIC_SCOPE, false);
                    }
                }
                // 无论是否选了楼栋，都进首页（没选就是全部楼栋）
                pickerReturned = true;
                if (repo != null && repo.isLoaded()) {
                    show(R.id.tab_home);
                    nav.getMenu().findItem(R.id.tab_home).setChecked(true);
                } else {
                    load();
                }
            });

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        DemoClock.restore(this);
        setContentView(R.layout.activity_main);
        repo = Repo.get(this);
        nav = findViewById(R.id.bottom_nav);
        dataLabel = findViewById(R.id.tv_data_label);
        loadState = findViewById(R.id.tv_load_state);
        dataLabel.setOnClickListener(v -> openDemoConsole());
        nav.setOnItemSelectedListener(item -> {
            if (!repo.isLoaded()) return false;
            show(item.getItemId());
            return true;
        });
        loadState.setOnClickListener(v -> load());
        coldStart = state == null;
        if (coldStart) {
            // 先把「下一站，去哪里学习」推到最前，数据在后台并行加载；
            // 这样不会出现"首页骨架闪一下再跳转"的卡顿感
            pickerShown = true;
            buildingPicker.launch(new Intent(this, BuildingSelectionActivity.class));
        }
        load();
    }

    private void openDemoConsole() {
        startActivity(new Intent(this, DemoConsoleActivity.class));
    }

    private void renderDataLabel() {
        if (repo == null || !repo.isLoaded() || dataLabel == null) return;
        String label = repo.dataLabel();
        if (DemoClock.isDemo(this)) {
            dataLabel.setText(L10n.s(R.string.main_demo_banner,
                    DemoClock.label(TimeProvider.now()), label));
            dataLabel.setBackgroundColor(0xFFFFE7C2);
            dataLabel.setTextColor(0xFF7A4A00);
        } else {
            dataLabel.setText(label);
            dataLabel.setBackgroundColor(0xFFFFF3DB);
            dataLabel.setTextColor(0xFF765A23);
        }
    }

    private void load() {
        for (int n = 0; n < nav.getMenu().size(); n++) nav.getMenu().getItem(n).setEnabled(false);
        dataLabel.setText(L10n.s(R.string.main_loading_data));
        loadState.setVisibility(View.GONE);
        repo.ensureLoaded(() -> {
            if (isFinishing() || isDestroyed()) return;
            String error = repo.getLoadError();
            if (error != null || !repo.isLoaded()) {
                dataLabel.setText(L10n.s(R.string.main_load_failed));
                loadState.setText(L10n.s(R.string.main_load_error,
                        error == null ? L10n.s(R.string.main_data_unavailable) : error));
                loadState.setVisibility(View.VISIBLE);
                return;
            }
            renderDataLabel();
            for (int n = 0; n < nav.getMenu().size(); n++) nav.getMenu().getItem(n).setEnabled(true);
            // 冷启动且选楼栋页还没返回时，先不渲染首页（等用户选完再显示，避免闪屏）
            if (!coldStart || pickerReturned) show(nav.getSelectedItemId());
        });
    }

    private void show(int id) {
        String tag = id == R.id.tab_booking ? "booking" : id == R.id.tab_facility ? "facility"
                : id == R.id.tab_notes ? "notes"
                : id == R.id.tab_profile ? "profile" : "home";
        Fragment target = getSupportFragmentManager().findFragmentByTag(tag);
        if (target == null) target = "booking".equals(tag) ? new BookingFragment()
                : "facility".equals(tag) ? new FacilityFragment()
                : "notes".equals(tag) ? NotesFragment.newInstance(null, false, null)
                : "profile".equals(tag) ? new ProfileFragment() : new HomeFragment();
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
        if (repo != null && repo.isLoaded()) {
            renderDataLabel();
            repo.ensureLoaded(() -> {
                if (!isFinishing() && !isDestroyed()) renderDataLabel();
            });
        }
    }

    public void selectTab(int index) {
        nav.setSelectedItemId(index == 0 ? R.id.tab_home : index == 1 ? R.id.tab_booking
                : index == 3 ? R.id.tab_notes : index == 4 ? R.id.tab_profile : R.id.tab_facility);
    }

    public void toast(@NonNull String message) { Toast.makeText(this, message, Toast.LENGTH_SHORT).show(); }
}
