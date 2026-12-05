package com.xjtlu.campusspace.data.cb;

/**
 * CB 座位官方预约入口配置。
 *
 * <p>留空（默认）表示未配置，UI 会显示"预约入口待配置"。
 * 不编造学校 API、不抓取未授权系统；仅在配置了合法官方链接时跳转浏览器。
 */
public final class CbBooking {

    /** 学校官方预约系统 URL；为空则视为未配置。 */
    public static final String OFFICIAL_URL = "";

    private CbBooking() {
    }

    public static boolean isConfigured() {
        return OFFICIAL_URL != null && !OFFICIAL_URL.trim().isEmpty();
    }
}
