package com.xjtlu.campusspace.data.cb;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 从 assets/cb_seat_map.json 加载 CB 座位坐标清单（静态配置，不入库）。
 * 单例缓存；加载失败时列表为空，UI 会展示"未知"。
 */
public final class CbSeatCatalog {
    private static CbSeatCatalog instance;

    private final Map<CbFloor, List<CbSeat>> seatsByFloor = new HashMap<>();
    private final Map<CbFloor, int[]> imageSize = new HashMap<>();
    private boolean loaded;

    private CbSeatCatalog() {
    }

    public static synchronized CbSeatCatalog get(Context ctx) {
        if (instance == null) {
            instance = new CbSeatCatalog();
        }
        instance.ensureLoaded(ctx.getApplicationContext());
        return instance;
    }

    private void ensureLoaded(Context ctx) {
        if (loaded) return;
        try (InputStream is = ctx.getAssets().open("cb_seat_map.json")) {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int n;
            while ((n = is.read(buffer)) != -1) {
                bos.write(buffer, 0, n);
            }
            String text = new String(bos.toByteArray(), "UTF-8");
            JSONObject root = new JSONObject(text);
            JSONObject floors = root.getJSONObject("floors");
            for (CbFloor f : CbFloor.values()) {
                if (!floors.has(f.label)) continue;
                JSONObject fo = floors.getJSONObject(f.label);
                imageSize.put(f, new int[]{fo.getInt("imageWidth"), fo.getInt("imageHeight")});
                JSONArray arr = fo.getJSONArray("seats");
                List<CbSeat> list = new ArrayList<>(arr.length());
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject s = arr.getJSONObject(i);
                    list.add(new CbSeat(
                            s.getString("id"),
                            f,
                            s.getDouble("nx"),
                            s.getDouble("ny"),
                            s.optString("color", "green")));
                }
                seatsByFloor.put(f, list);
            }
            loaded = true;
        } catch (Exception e) {
            // 坐标缺失：保持空列表，调用方按"未知"处理，不默认可用
        }
    }

    /** 已加载到数据的楼层，按配置顺序返回 */
    public List<CbFloor> floors() {
        List<CbFloor> out = new ArrayList<>();
        for (CbFloor f : CbFloor.values()) {
            if (seatsByFloor.containsKey(f)) out.add(f);
        }
        return out;
    }

    public List<CbSeat> seats(CbFloor f) {
        List<CbSeat> l = seatsByFloor.get(f);
        return l == null ? new ArrayList<>() : l;
    }

    /** [width, height] of the source base map */
    public int[] imageSize(CbFloor f) {
        int[] s = imageSize.get(f);
        return s == null ? new int[]{1, 1} : s;
    }

    public int totalSeats() {
        int n = 0;
        for (List<CbSeat> l : seatsByFloor.values()) n += l.size();
        return n;
    }
}
