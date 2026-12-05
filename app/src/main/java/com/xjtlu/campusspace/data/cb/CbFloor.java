package com.xjtlu.campusspace.data.cb;

/**
 * CB 楼层配置。
 * 枚举顺序即页面展示顺序；label 必须与 assets/cb_seat_map.json 中的楼层键一致。
 */
public enum CbFloor {
    NORTH_3F("3F-North", "CB-3N", "cb_3f_north.png"),
    F_4F("4F", "CB-4F", "cb_4f.png"),
    F_5F("5F", "CB-5F", "cb_5f.png"),
    F_7F("7F", "CB-7F", "cb_7f.png"),
    F_8F("8F", "CB-8F", "cb_8f.png"),
    F_10F("10F", "CB-10F", "cb_10f.png");

    public final String label;
    public final String code;
    public final String asset;

    CbFloor(String label, String code, String asset) {
        this.label = label;
        this.code = code;
        this.asset = asset;
    }

    public static CbFloor byLabel(String label) {
        for (CbFloor f : values()) {
            if (f.label.equals(label)) return f;
        }
        return null;
    }
}
