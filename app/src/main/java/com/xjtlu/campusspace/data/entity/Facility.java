package com.xjtlu.campusspace.data.entity;

/** 公共设备界面投影：饮水机 / 打印机；休息处与开放座位区属于 Space。 */
public class Facility {
    public static final String TYPE_PRINTER = "打印机";

    public String id = "";
    public String spaceId = "";
    public String name = "";
    public String building = "";
    public int floor;
    public String floorCode = "";
    public String type = "";
    public String locationText = "";

    /** The point description after any repeated building and floor prefix. */
    public String locationOnFloor() {
        String location = locationText.trim();
        if (!building.isEmpty() && location.startsWith(building + " ")) {
            location = location.substring(building.length()).trim();
        }
        if (floorCode.isEmpty()) return location;
        if (location.equals(floorCode)) return "";
        if (location.startsWith(floorCode + " ")) return location.substring(floorCode.length()).trim();
        return location;
    }
}
