package com.xjtlu.campusspace.data.cb;

import com.xjtlu.campusspace.core.BookingSchedule;
import com.xjtlu.campusspace.core.TimeProvider;
import com.xjtlu.campusspace.data.entity.BookableSlot;
import com.xjtlu.campusspace.data.entity.LibrarySeat;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Random;

/**
 * CB 座位状态计算（演示数据）。
 *
 * <p>不根据底图颜色推断实时状态；为每个座位按 (座位ID + 日期) 确定性生成
 * 当日 9:00–22:00 的演示预约时段，复用 {@link BookingSchedule} 的计算规则
 * 与 {@link LibrarySeat} 的状态枚举语义。结果随演示时钟日期变化，同一座位
 * 同一天结果稳定。数据来源明确标注为"演示数据"。
 */
public final class CbSeatStatus {

    private CbSeatStatus() {
    }

    /** 当天午夜毫秒（基于演示时钟，dayOffset 相对演示今天） */
    public static long dayMillis(int dayOffset) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(TimeProvider.now() + (long) dayOffset * 24L * 3600L * 1000L);
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    private static long seed(String seatId, long dayMillis) {
        return (seatId + ":" + dayMillis).hashCode();
    }

    /** 生成该座位当天的完整演示时段（覆盖 9:00–22:00，FREE/BOOKED 交替） */
    public static List<BookableSlot> demoSlots(String seatId, long dayMillis) {
        Random rnd = new Random(seed(seatId, dayMillis));
        List<BookableSlot> slots = new ArrayList<>();
        int cur = BookingSchedule.OPEN_MINUTE;
        while (cur < BookingSchedule.CLOSE_MINUTE) {
            int seg = (1 + rnd.nextInt(4)) * BookingSchedule.SLOT_MINUTES; // 30–120 分钟
            int end = Math.min(BookingSchedule.CLOSE_MINUTE, cur + seg);
            BookableSlot s = new BookableSlot();
            s.startMin = cur;
            s.endMin = end;
            // 约 40% 时段被占用（演示），不同座位/日期分布不同
            s.status = rnd.nextDouble() < 0.40 ? BookableSlot.BOOKED : BookableSlot.FREE;
            slots.add(s);
            cur = end;
        }
        return slots;
    }

    public static BookingSchedule schedule(String seatId, long dayMillis) {
        return BookingSchedule.of(demoSlots(seatId, dayMillis));
    }

    /**
     * 所选时段 [startMin, endMin) 的座位状态，返回 LibrarySeat 状态字符串：
     * AVAILABLE / PART_FREE / UNAVAILABLE / UNKNOWN。
     * 非营业时段或时段非法返回 UNKNOWN。
     */
    public static String statusFor(String seatId, long dayMillis, int startMin, int endMin) {
        if (startMin < 0 || endMin <= startMin) return LibrarySeat.UNKNOWN;
        int s = Math.max(startMin, BookingSchedule.OPEN_MINUTE);
        int e = Math.min(endMin, BookingSchedule.CLOSE_MINUTE);
        if (e <= s) return LibrarySeat.UNKNOWN; // 所选时段全在闭馆区间外
        int freeMin = 0, bookedMin = 0;
        for (BookingSchedule.Range r : schedule(seatId, dayMillis).ranges) {
            int o = overlap(s, e, r.startMin, r.endMin);
            if (o > 0) {
                if (r.booked) bookedMin += o;
                else freeMin += o;
            }
        }
        if (freeMin > 0 && bookedMin == 0) return LibrarySeat.AVAILABLE;
        if (freeMin == 0 && bookedMin > 0) return LibrarySeat.UNAVAILABLE;
        if (freeMin > 0) return LibrarySeat.PART_FREE;
        return LibrarySeat.UNKNOWN;
    }

    /** 当天可用（FREE）时段列表 [startMin, endMin]，用于详情面板展示 */
    public static List<int[]> freeRanges(String seatId, long dayMillis) {
        List<int[]> out = new ArrayList<>();
        for (BookingSchedule.Range r : schedule(seatId, dayMillis).ranges) {
            if (!r.booked) out.add(new int[]{r.startMin, r.endMin});
        }
        return out;
    }

    private static int overlap(int a, int b, int c, int d) {
        return Math.max(0, Math.min(b, d) - Math.max(a, c));
    }

    /** 楼层统计：返回 [available, partFree, unavailable, unknown] */
    public static int[] floorStats(List<CbSeat> seats, long dayMillis, int startMin, int endMin) {
        int[] stats = new int[4];
        for (CbSeat seat : seats) {
            String st = statusFor(seat.id, dayMillis, startMin, endMin);
            if (LibrarySeat.AVAILABLE.equals(st)) stats[0]++;
            else if (LibrarySeat.PART_FREE.equals(st)) stats[1]++;
            else if (LibrarySeat.UNAVAILABLE.equals(st)) stats[2]++;
            else stats[3]++;
        }
        return stats;
    }
}
