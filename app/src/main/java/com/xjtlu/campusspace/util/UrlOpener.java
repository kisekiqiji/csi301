package com.xjtlu.campusspace.util;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.widget.Toast;

import com.xjtlu.campusspace.R;
import com.xjtlu.campusspace.i18n.L10n;

/** 打开外部浏览器（跳官方预约系统） */
public final class UrlOpener {

    private UrlOpener() {
    }

    public static void open(Context context, String url) {
        if (url == null || url.trim().isEmpty()) {
            Toast.makeText(context, L10n.s(R.string.note_url_no_entry), Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if (i.resolveActivity(context.getPackageManager()) != null) {
                context.startActivity(i);
            } else {
                Toast.makeText(context, L10n.s(R.string.note_url_no_browser), Toast.LENGTH_SHORT).show();
            }
        } catch (Exception e) {
            Toast.makeText(context, L10n.s(R.string.note_url_open_failed), Toast.LENGTH_SHORT).show();
        }
    }
}
