package com.xjtlu.campusspace.util;

import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapRegionDecoder;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Rect;
import android.graphics.drawable.BitmapDrawable;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.util.LruCache;
import android.widget.ImageView;
import androidx.annotation.Nullable;
import com.xjtlu.campusspace.R;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Displays the supplied building drawings without changing their original image files. */
public final class BuildingArtwork {
    private static final String TAG = "BuildingArtwork";
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final LruCache<String, Bitmap> CACHE = new LruCache<String, Bitmap>(8 * 1024 * 1024) {
        @Override protected int sizeOf(String key, Bitmap bitmap) { return bitmap.getAllocationByteCount(); }
    };
    // The drawings already have transparency: retain their alpha while matching the card palette.
    private static final PorterDuffColorFilter INK = new PorterDuffColorFilter(
        Color.rgb(56, 69, 55), PorterDuff.Mode.SRC_IN);
    // Read only on IO, alongside image decoding.
    private static Map<String, Artwork> catalogue;

    private BuildingArtwork() {}

    public static void bind(ImageView image, @Nullable String buildingCode) {
        String key = keyFor(buildingCode);
        image.setTag(key);
        image.clearColorFilter();
        image.setImageResource(R.drawable.ic_building_sketch);
        if (key == null) return;
        Bitmap cached = CACHE.get(key);
        if (cached != null) {
            show(image, cached);
            return;
        }
        AssetManager assets = image.getContext().getApplicationContext().getAssets();
        IO.execute(() -> {
            Bitmap bitmap = CACHE.get(key);
            if (bitmap == null) {
                bitmap = load(assets, key);
                if (bitmap != null) CACHE.put(key, bitmap);
            }
            if (bitmap == null) return;
            Bitmap ready = bitmap;
            MAIN.post(() -> {
                // The holder may already represent a different building after a fast scroll.
                if (key.equals(image.getTag())) show(image, ready);
            });
        });
    }

    private static void show(ImageView image, Bitmap bitmap) {
        BitmapDrawable drawable = new BitmapDrawable(image.getResources(), bitmap);
        drawable.setFilterBitmap(true);
        image.setImageDrawable(drawable);
        image.setColorFilter(INK);
    }

    @Nullable private static String keyFor(@Nullable String code) {
        if (code == null) return null;
        switch (code.trim().toUpperCase(Locale.ROOT)) {
            case "AS":
            case "FILM & CREATIVE TECH":
            case "FILM AND CREATIVE TECHNOLOGY BUILDING": return "AS";
            case "BS": return "BS";
            case "CB":
            case "CENTRAL BUILDING": return "CB";
            case "DB":
            case "DESIGN BUILDING": return "DB";
            case "EB": return "EB";
            case "EE": return "EE";
            case "ES":
            case "EMERGING SCIENCES": return "ES";
            case "FB": return "FB";
            case "HS":
            case "HUMANITIES": return "HS";
            case "IA": return "IA";
            case "IR": return "IR";
            case "MA":
            case "MB":
            case "MA-MB": return "MA-MB";
            case "SA":
            case "SB":
            case "SC":
            case "SD":
            case "SA-SD": return "SA-SD";
            default: return null;
        }
    }

    @Nullable @SuppressWarnings("deprecation")
    private static Bitmap load(AssetManager assets, String key) {
        BitmapRegionDecoder decoder = null;
        try {
            if (catalogue == null) catalogue = readCatalogue(assets);
            Artwork artwork = catalogue.get(key);
            if (artwork == null) return null;
            try (InputStream input = assets.open("buildings/" + artwork.file)) {
                decoder = BitmapRegionDecoder.newInstance(input, false);
                if (decoder == null) return null;
                Rect region = new Rect(artwork.bounds);
                if (!region.intersect(0, 0, decoder.getWidth(), decoder.getHeight())) return null;
                BitmapFactory.Options options = new BitmapFactory.Options();
                int longest = Math.max(region.width(), region.height());
                // Decode only the drawing, at approximately card resolution rather than all 1536² pixels.
                options.inSampleSize = 1;
                while (longest / (options.inSampleSize * 2) >= 640) options.inSampleSize *= 2;
                options.inPreferredConfig = Bitmap.Config.ARGB_8888;
                Bitmap bitmap = decoder.decodeRegion(region, options);
                if (bitmap != null) bitmap.setDensity(Bitmap.DENSITY_NONE);
                return bitmap;
            }
        } catch (IOException | JSONException | RuntimeException error) {
            Log.w(TAG, "Could not load drawing for " + key, error);
            return null;
        } finally {
            if (decoder != null) decoder.recycle();
        }
    }

    private static Map<String, Artwork> readCatalogue(AssetManager assets) throws IOException, JSONException {
        String json;
        try (InputStream input = assets.open("buildings/artwork.json");
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[2048];
            int count;
            while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
            json = new String(output.toByteArray(), StandardCharsets.UTF_8);
        }
        JSONArray rows = new JSONObject(json).getJSONArray("artworks");
        Map<String, Artwork> result = new HashMap<>();
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.getJSONObject(i);
            JSONArray bounds = row.getJSONArray("bounds");
            result.put(row.getString("key"), new Artwork(row.getString("file"), new Rect(
                bounds.getInt(0), bounds.getInt(1), bounds.getInt(2), bounds.getInt(3))));
        }
        return result;
    }

    private static final class Artwork {
        final String file;
        final Rect bounds;
        Artwork(String file, Rect bounds) { this.file = file; this.bounds = bounds; }
    }
}
