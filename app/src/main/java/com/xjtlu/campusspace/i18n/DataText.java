package com.xjtlu.campusspace.i18n;

import com.xjtlu.campusspace.R;

/**
 * 数据里带中文的名称在英文界面下的显示映射。
 *
 * <p>房间名、区域名、设备位置这些字符串来自 {@code seed.json} 和数据库，是**数据值**，
 * 不能改写：纸条、预约、触发器都在用它们。英文界面下只在显示前把其中已知的中文片段
 * 换成英文，例如 {@code "CB-1F 讨论室 01"} → {@code "CB-1F Discussion room 01"}。
 *
 * <p>中文界面直接返回原值，显示与改动前完全一致。
 */
public final class DataText {
    /** 按长度从长到短匹配，避免「座位区」先于「开放座位区」被替换。 */
    private static final String[] SOURCE = {
            "公共桌椅区", "开放座位区", "公共区域", "走廊尽头", "楼梯旁", "电梯口", "座位区",
            "讨论室", "静音仓", "休息处", "饮水机", "打印机", "图书馆",
            "中庭", "东侧", "西侧"
    };
    private static final int[] TARGET = {
            R.string.facility_public_tables_name, R.string.data_name_open_seating, R.string.data_name_common_area,
            R.string.data_name_corridor_end, R.string.data_name_stairs,
            R.string.data_name_lift_lobby, R.string.data_name_seating_area,
            R.string.data_name_discussion_room, R.string.data_name_quiet_pod,
            R.string.data_name_rest_area, R.string.data_name_water_dispenser,
            R.string.data_name_printer, R.string.data_name_library,
            R.string.data_name_atrium, R.string.data_name_east, R.string.data_name_west
    };

    private DataText() {
    }

    /** Localizes campus names, including the former name stored by older versions. */
    public static String campus(String raw) {
        if ("北校区".equals(raw) || "中校区".equals(raw)) return L10n.s(R.string.data_name_campus_north);
        if ("南校区".equals(raw)) return L10n.s(R.string.data_name_campus_south);
        return of(raw);
    }

    public static String of(String raw) {
        if (raw == null || raw.isEmpty() || !L10n.isEnglish()) return raw;
        String result = raw;
        for (int i = 0; i < SOURCE.length; i++) {
            if (result.contains(SOURCE[i])) result = result.replace(SOURCE[i], L10n.s(TARGET[i]));
        }
        // 「CB区」「FB区」这类区域名：把剩下的「区」换成区域后缀。
        if (result.contains("区")) result = result.replace("区", " " + L10n.s(R.string.data_name_zone_suffix));
        return result;
    }

    /** 设施编码（白板、投影…）来自数据库，只在英文界面下换成显示名。 */
    public static String facility(String code) {
        if (code == null || !L10n.isEnglish()) return code;
        switch (code.trim()) {
            case "多媒体": return L10n.s(R.string.data_facility_multimedia);
            case "投影":
            case "投影仪": return L10n.s(R.string.data_facility_projector);
            case "空调": return L10n.s(R.string.data_facility_aircon);
            case "白板": return L10n.s(R.string.data_facility_whiteboard);
            case "电视": return L10n.s(R.string.data_facility_tv);
            case "隔音": return L10n.s(R.string.data_facility_soundproof);
            case "电源": return L10n.s(R.string.data_facility_power);
            case "阅读灯": return L10n.s(R.string.data_facility_reading_light);
            default: return code;
        }
    }

    /** 逗号分隔的设施编码 → 卡片底部那行小字，英文界面下逐个翻译。 */
    public static String facilities(String csv) {
        if (csv == null || csv.isEmpty()) return "";
        StringBuilder text = new StringBuilder();
        for (String code : csv.split(",")) {
            String trimmed = code.trim();
            if (trimmed.isEmpty()) continue;
            if (text.length() > 0) text.append(" · ");
            text.append(facility(trimmed));
        }
        return text.toString();
    }
}
