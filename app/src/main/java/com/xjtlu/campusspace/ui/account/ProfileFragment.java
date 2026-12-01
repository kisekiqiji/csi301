package com.xjtlu.campusspace.ui.account;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.textfield.TextInputLayout;
import com.xjtlu.campusspace.R;
import com.xjtlu.campusspace.adapter.NoteAdapter;
import com.xjtlu.campusspace.data.LocalAuth;
import com.xjtlu.campusspace.data.Repo;
import com.xjtlu.campusspace.data.FavoritesStore;
import com.xjtlu.campusspace.data.store.Rows;
import com.xjtlu.campusspace.i18n.AppLanguage;
import com.xjtlu.campusspace.i18n.L10n;
import com.xjtlu.campusspace.ui.demo.DemoConsoleActivity;
import com.xjtlu.campusspace.ui.planner.PlannerActivity;
import java.text.SimpleDateFormat;
import java.util.Collections;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/** Current-account queries stay behind Repo; no credential columns are read by the UI. */
public class ProfileFragment extends Fragment {
    private LocalAuth auth;
    private Repo repo;
    private ProfileState state;
    private NoteAdapter notes;
    private TextView status, count;
    private AlertDialog nameDialog;
    private int generation;

    private final ActivityResultLauncher<Intent> account = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), result -> refresh());

    public static final class Outcome {
        final String message;
        final boolean success;
        Outcome(boolean success, String message) { this.success = success; this.message = message; }
    }

    public static class ProfileState extends ViewModel {
        final MutableLiveData<Outcome> completion = new MutableLiveData<>();
        boolean busy;
        void rename(LocalAuth auth, String displayName) {
            if (busy) return;
            busy = true;
            auth.updateDisplayName(displayName, new LocalAuth.Callback<Rows.User>() {
                @Override public void onSuccess(Rows.User user) {
                    busy = false; completion.setValue(new Outcome(true, L10n.s(R.string.profile_rename_done)));
                }
                @Override public void onError(String error) {
                    busy = false; completion.setValue(new Outcome(false, error));
                }
            });
        }
        void logout(LocalAuth auth) {
            if (busy) return;
            busy = true;
            auth.logout(() -> { busy = false; completion.setValue(new Outcome(true, L10n.s(R.string.profile_logout_done))); });
        }
    }

    @Nullable @Override public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup parent,
                                                @Nullable Bundle saved) {
        return inflater.inflate(R.layout.fragment_profile, parent, false);
    }

    @Override public void onViewCreated(@NonNull View view, @Nullable Bundle saved) {
        auth = LocalAuth.get(requireContext());
        repo = Repo.get(requireContext());
        state = new ViewModelProvider(this).get(ProfileState.class);
        status = view.findViewById(R.id.profile_status);
        count = view.findViewById(R.id.profile_note_count);
        RecyclerView list = view.findViewById(R.id.profile_notes);
        list.setLayoutManager(new LinearLayoutManager(requireContext()));
        notes = new NoteAdapter(true); list.setAdapter(notes);
        view.findViewById(R.id.profile_sign_in).setOnClickListener(v ->
                account.launch(new Intent(requireContext(), AccountActivity.class)));
        view.findViewById(R.id.profile_rules).setOnClickListener(v -> AccountRules.show(requireContext()));
        view.findViewById(R.id.profile_favorites).setOnClickListener(v ->
                startActivity(new Intent(requireContext(), FavoritesActivity.class)));
        view.findViewById(R.id.profile_demo).setOnClickListener(v ->
                startActivity(new Intent(requireContext(), DemoConsoleActivity.class)));
        view.findViewById(R.id.profile_planner).setOnClickListener(this::openPlanner);
        view.findViewById(R.id.profile_language).setOnClickListener(this::chooseLanguage);
        view.findViewById(R.id.profile_edit_name).setOnClickListener(v -> editName());
        view.findViewById(R.id.profile_logout).setOnClickListener(v -> {
            if (state.busy) return;
            state.logout(auth); updateBusy();
        });
        state.completion.observe(getViewLifecycleOwner(), result -> {
            if (result == null) return;
            state.completion.setValue(null);
            if (!isAdded() || getView() == null) return;
            updateBusy();
            Toast.makeText(requireContext(),
                    result.message == null ? L10n.s(R.string.profile_action_failed) : result.message,
                    Toast.LENGTH_SHORT).show();
            if (result.success) refresh();
            else {
                status.setText(result.message); status.setVisibility(View.VISIBLE);
                status.setTextColor(0xFFB42318);
            }
        });
        refresh();
    }

    @Override public void onResume() { super.onResume(); refresh(); }
    private void openPlanner(View ignored) { startActivity(new Intent(requireContext(), PlannerActivity.class)); }
    @Override public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden); if (!hidden) refresh();
    }

    /** 语言只在个人主页切换；选完立刻重建界面，所有页面同时生效。 */
    private void chooseLanguage(View ignored) {
        final String[] codes = {AppLanguage.ZH, AppLanguage.EN};
        final String current = AppLanguage.current(requireContext());
        final int checked = AppLanguage.EN.equals(current) ? 1 : 0;
        final String[] labels = {
                L10n.s(R.string.language_option_zh), L10n.s(R.string.language_option_en)};
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.language_choose)
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    dialog.dismiss();
                    String selected = codes[which];
                    if (selected.equals(AppLanguage.current(requireContext()))) return;
                    AppLanguage.set(requireContext(), selected);
                    // 房间名、设备名等数据文案在装配 Catalog 时按语言投影，所以换语言要重新装配一次。
                    Repo.get(requireContext()).reload(() -> {
                        if (!isAdded() || getActivity() == null) return;
                        requireActivity().recreate();
                    });
                })
                .setNegativeButton(R.string.profile_rename_cancel, null)
                .show();
    }

    private void updateLanguageButton() {
        View view = getView();
        if (view == null) return;
        String name = AppLanguage.isEnglish(requireContext())
                ? L10n.s(R.string.language_option_en) : L10n.s(R.string.language_option_zh);
        ((TextView) view.findViewById(R.id.profile_language))
                .setText(L10n.s(R.string.language_button, name));
    }

    private void refresh() {
        if (auth == null || getView() == null || !isAdded()) return;
        updateLanguageButton();

        final int request = ++generation;
        auth.ensureLoaded(() -> {
            if (!active(request)) return;
        ((TextView) getView().findViewById(R.id.profile_favorites))
                .setText(L10n.s(R.string.profile_favorites_count, FavoritesStore.get(requireContext()).count()));
            Rows.User user = auth.currentUser();
            bindUser(user);
            if (user == null) return;
            count.setText(R.string.profile_note_count_loading);
            status.setText(R.string.profile_status_reading_notes);
            status.setTextColor(0xFF6B7280);
            status.setVisibility(View.VISIBLE); status.setOnClickListener(null);
            repo.ensureLoaded(() -> {
                if (!sameUser(request, user.id)) return;
                if (!repo.isLoaded()) {
                    status.setText(R.string.profile_status_notes_failed);
                    count.setText(R.string.profile_note_count_unavailable);
                    status.setOnClickListener(v -> refresh()); return;
                }
                repo.myNotes(rows -> {
                    if (!sameUser(request, user.id)) return;
                    notes.setItems(rows);
                    status.setText(rows.isEmpty()
                            ? R.string.profile_status_no_notes : R.string.profile_status_only_mine);
                    status.setVisibility(View.VISIBLE);
                });
                repo.noteCountForCurrentUser(total ->
                        { if (sameUser(request, user.id)) count.setText(L10n.s(R.string.profile_note_count, total)); });
            });
        });
    }

    private void bindUser(@Nullable Rows.User user) {
        View view = getView();
        if (view == null) return;
        boolean signedIn = user != null;
        view.findViewById(R.id.profile_guest).setVisibility(signedIn ? View.GONE : View.VISIBLE);
        view.findViewById(R.id.profile_account).setVisibility(signedIn ? View.VISIBLE : View.GONE);
        view.findViewById(R.id.profile_notes_title).setVisibility(signedIn ? View.VISIBLE : View.GONE);
        view.findViewById(R.id.profile_notes).setVisibility(signedIn ? View.VISIBLE : View.GONE);
        notes.setItems(Collections.emptyList());
        status.setOnClickListener(null);
        status.setTextColor(0xFF6B7280);
        if (!signedIn) {
            status.setText(R.string.profile_status_guest);
            status.setVisibility(View.VISIBLE); return;
        }
        ((TextView)view.findViewById(R.id.profile_display_name)).setText(user.displayName);
        ((TextView)view.findViewById(R.id.profile_username))
                .setText(L10n.s(R.string.profile_username, user.username));
        SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA);
        format.setTimeZone(TimeZone.getTimeZone("Asia/Shanghai"));
        ((TextView)view.findViewById(R.id.profile_created)).setText(L10n.s(R.string.profile_created,
                user.createdAt > 0 ? format.format(new Date(user.createdAt)) : L10n.s(R.string.profile_created_unknown)));
        updateBusy();
    }

    private void updateBusy() {
        View view = getView();
        if (view == null || state == null) return;
        view.findViewById(R.id.profile_edit_name).setEnabled(!state.busy);
        view.findViewById(R.id.profile_logout).setEnabled(!state.busy);
        ((TextView)view.findViewById(R.id.profile_edit_name))
                .setText(state.busy ? R.string.profile_working : R.string.profile_edit_name);
    }

    private void editName() {
        Rows.User user = auth.currentUser();
        if (user == null || state.busy || nameDialog != null) return;
        View inputView = getLayoutInflater().inflate(R.layout.dialog_display_name, null);
        EditText input = inputView.findViewById(R.id.profile_name_input);
        TextInputLayout wrapper = inputView.findViewById(R.id.profile_name_wrap);
        input.setText(user.displayName); input.setSelection(input.length());
        nameDialog = new AlertDialog.Builder(requireContext())
                .setTitle(R.string.profile_rename_title).setView(inputView)
                .setPositiveButton(R.string.profile_rename_save, null)
                .setNegativeButton(R.string.profile_rename_cancel, null).create();
        nameDialog.setOnDismissListener(dialog -> nameDialog = null);
        nameDialog.setOnShowListener(dialog -> nameDialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String name = input.getText() == null ? "" : input.getText().toString().trim();
            if (name.isEmpty() || name.codePointCount(0, name.length()) > 24) {
                wrapper.setError(L10n.s(R.string.profile_rename_error)); return;
            }
            if (state.busy) return;
            state.rename(auth, name); updateBusy();
            nameDialog.dismiss();
        }));
        nameDialog.show();
    }

    private boolean active(int request) { return isAdded() && getView() != null && request == generation; }
    private boolean sameUser(int request, String userId) {
        Rows.User current = auth.currentUser();
        return active(request) && current != null && userId.equals(current.id);
    }
    @Override public void onDestroyView() {
        generation++;
        if (nameDialog != null) nameDialog.dismiss();
        super.onDestroyView();
    }
}
