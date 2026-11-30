package com.xjtlu.campusspace.ui.account;

import android.content.Context;
import androidx.appcompat.app.AlertDialog;

import com.xjtlu.campusspace.R;
import com.xjtlu.campusspace.i18n.L10n;

/** The same rules are reachable from registration and the profile page. */
public final class AccountRules {
    private AccountRules() { }

    public static void show(Context context) {
        new AlertDialog.Builder(context)
                .setTitle(R.string.account_rules_title)
                .setMessage(L10n.s(R.string.account_rules_body))
                .setPositiveButton(R.string.account_rules_accept, null)
                .show();
    }
}
