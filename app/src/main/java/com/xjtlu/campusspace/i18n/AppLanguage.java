package com.xjtlu.campusspace.i18n;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.os.LocaleList;
import android.util.Log;

import java.util.Locale;

/**
 * 应用内界面语言。选择结果保存在本机，并应用到每个界面。
 *
 * <p>语言只在 {@link Context} 上生效：{@link #wrap(Context)} 返回一个带指定
 * locale 的 context，Activity 在 {@code attachBaseContext} 里使用它，
 * 之后所有资源查找（包括布局 inflate）都会得到对应语言的文案。
 * 静态工具类通过 {@link L10n} 取词。
 */
public final class AppLanguage {
    public static final String ZH = "zh";
    public static final String EN = "en";

    private static final String TAG = "AppLanguage";
    private static final String PREFERENCES = "campusspace_settings";
    private static final String KEY_LANGUAGE = "language";

    private AppLanguage() {
    }

    /** 当前选择的语言代码，默认中文。 */
    public static String current(Context context) {
        String stored = preferences(context).getString(KEY_LANGUAGE, null);
        return EN.equals(stored) ? EN : ZH;
    }

    public static boolean isEnglish(Context context) {
        return EN.equals(current(context));
    }

    /** 保存语言选择；调用方负责重建界面（{@code Activity.recreate()}）。 */
    public static void set(Context context, String code) {
        preferences(context).edit().putString(KEY_LANGUAGE, EN.equals(code) ? EN : ZH).apply();
        L10n.refresh();
    }

    public static Locale localeOf(String code) {
        return EN.equals(code) ? Locale.ENGLISH : Locale.SIMPLIFIED_CHINESE;
    }

    /** 返回一个使用当前所选语言解析资源的 context。 */
    public static Context wrap(Context base) {
        if (base == null) return null;
        try {
            Configuration configuration = new Configuration(base.getResources().getConfiguration());
            Locale locale = localeOf(current(base));
            configuration.setLocale(locale);
            configuration.setLocales(new LocaleList(locale));
            configuration.setLayoutDirection(locale);
            return base.createConfigurationContext(configuration);
        } catch (RuntimeException failure) {
            // 极端情况下宁可显示默认语言，也不要让界面起不来。
            Log.w(TAG, "Cannot apply the stored language", failure);
            return base;
        }
    }

    private static SharedPreferences preferences(Context context) {
        Context app = context.getApplicationContext();
        return (app == null ? context : app).getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE);
    }
}
