package com.xjtlu.campusspace.data;

import android.content.Context;
import android.content.SharedPreferences;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.util.Collections;
import java.util.UUID;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

@RunWith(AndroidJUnit4.class)
public class FavoritesStoreTest {
    private Context context;
    private String preferencesName;
    private SharedPreferences preferences;
    private FavoritesStore store;

    @Before public void setUp() {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        preferencesName = "test_favorites_" + UUID.randomUUID();
        preferences = context.getSharedPreferences(preferencesName, Context.MODE_PRIVATE);
        store = new FavoritesStore(preferences);
    }

    @After public void tearDown() {
        context.deleteSharedPreferences(preferencesName);
    }

    @Test public void readsExistingFavorites() {
        preferences.edit().putStringSet("space_ids", Collections.singleton("room")).apply();

        assertTrue(store.isFavorite("room"));
        assertEquals(1, store.count());
    }

    @Test public void duplicateFavoritesCountOnce() {
        store.set("room", true);
        store.set("room", true);

        assertEquals(Collections.singleton("room"), store.ids());
        assertEquals(1, store.count());
    }

    @Test public void togglePersistsWithoutChangingOtherFavorites() {
        store.set("other", true);
        assertTrue(store.toggle("room"));
        assertFalse(store.toggle("room"));

        FavoritesStore restored = new FavoritesStore(preferences);
        assertFalse(restored.isFavorite("room"));
        assertTrue(restored.isFavorite("other"));
        assertEquals(1, restored.count());
    }
}
