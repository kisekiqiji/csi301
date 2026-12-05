package com.xjtlu.campusspace.data.cb;

/**
 * CB 座位。
 * 坐标 nx/ny 为相对于楼层底图的归一化值（0..1），绘制与点击检测共用同一套坐标变换。
 * mapColor 仅记录底图原始标记颜色（green/yellow），用于参考展示，不代表实时状态。
 */
public class CbSeat {
    /** 演示编号，非官方编号，如 CB-7F-001 */
    public final String id;
    public final CbFloor floor;
    public final double nx;
    public final double ny;
    public final String mapColor;

    public CbSeat(String id, CbFloor floor, double nx, double ny, String mapColor) {
        this.id = id;
        this.floor = floor;
        this.nx = nx;
        this.ny = ny;
        this.mapColor = mapColor;
    }
}
