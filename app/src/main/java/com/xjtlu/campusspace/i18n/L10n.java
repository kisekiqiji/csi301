package com.xjtlu.campusspace.i18n;

import android.annotation.SuppressLint;
import android.content.Context;
import android.util.Log;

/**
 * 统一的取词入口：{@code L10n.s(R.string.xxx)}。
 *
 * <p>数据层、工具类和纯静态方法没有 Activity 上下文，用这里缓存的
 * 应用级 context 取词，保证任何位置取到的都是当前语言的文案。
 * 语言切换后由 {@link AppLanguage#set(Context, String)} 触发 {@link #refresh()}。
 */
public final class L10n {
    private static final String TAG = "L10n";

    @SuppressLint("StaticFieldLeak")
    private static volatile Context application;
    private static volatile Context localized;

    private L10n() {
    }

    /** 由 Application 在 onCreate 中调用一次。 */
    public static void install(Context context) {
        Context app = context.getApplicationContext();
        application = app == null ? context : app;
        localized = AppLanguage.wrap(application);
    }

    /** 语言改变后重建缓存的资源。 */
    public static void refresh() {
        Context base = application;
        if (base != null) localized = AppLanguage.wrap(base);
    }

    public static String s(int id) {
        Context context = localize();
        return context == null ? "" : context.getString(id);
    }

    public static String s(int id, Object... arguments) {
        Context context = localize();
        return context == null ? "" : context.getString(id, arguments);
    }

    /** 当前界面语言的 locale，供日期格式等需要 Locale 的地方使用。 */
    public static java.util.Locale locale() {
        Context context = localize();
        if (context == null) return java.util.Locale.getDefault();
        return context.getResources().getConfiguration().getLocales().get(0);
    }

    /** 当前界面语言是否为英文。 */
    public static boolean isEnglish() {
        Context context = localize();
        if (context == null) return false;
        return "en".equals(context.getResources().getConfiguration().getLocales().get(0).getLanguage());
    }

    private static Context localize() {
        Context context = localized;
        if (context != null) return context;
        Context base = application;
        if (base == null) {
            Log.w(TAG, "L10n used before install(); returning empty text");
            return null;
        }
        Context built = AppLanguage.wrap(base);
        localized = built;
        return built;
    }
}
