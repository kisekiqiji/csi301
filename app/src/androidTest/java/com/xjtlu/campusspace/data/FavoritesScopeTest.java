package com.xjtlu.campusspace.data;
import android.content.Context;
import android.content.SharedPreferences;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.*;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
@RunWith(AndroidJUnit4.class)
public class FavoritesScopeTest {
 private SharedPreferences prefs;private AtomicReference<String> owner;private FavoritesStore store;
 @Before public void setUp(){Context c=InstrumentationRegistry.getInstrumentation().getTargetContext();prefs=c.getSharedPreferences("test_favorites_"+UUID.randomUUID(),Context.MODE_PRIVATE);owner=new AtomicReference<>(null);store=new FavoritesStore(prefs,owner::get);}
 @After public void tearDown(){prefs.edit().clear().commit();}
 @Test public void legacyGuestMarksAreNotClaimedByAccount(){prefs.edit().putStringSet("space_ids",new HashSet<>(Arrays.asList("room"))).commit();assertTrue(store.isFavorite("room"));owner.set("A");assertFalse(store.isFavorite("room"));assertEquals(0,store.peopleCount("room"));owner.set(null);assertTrue(store.isFavorite("room"));}
 @Test public void twoAccountsCountOnceEach(){owner.set("A");store.set("room",true);store.set("room",true);owner.set("B");assertFalse(store.isFavorite("room"));store.set("room",true);assertEquals(2,store.peopleCount("room"));assertEquals(1,store.count());}
 @Test public void unfavouritingLeavesOtherAccountsIntact(){owner.set("A");store.set("room",true);owner.set("B");store.set("room",true);owner.set("A");store.toggle("room");assertEquals(1,store.peopleCount("room"));assertFalse(store.isFavorite("room"));owner.set("B");assertTrue(store.isFavorite("room"));}
 @Test public void guestMarksDoNotCreatePeople(){store.set("room",true);assertEquals(0,store.peopleCount("room"));owner.set("A");store.set("room",true);assertEquals(1,store.peopleCount("room"));owner.set(null);store.set("room",false);assertEquals(1,store.peopleCount("room"));}
 @Test public void scopeSurvivesStoreRecreation(){owner.set("A");store.set("first",true);owner.set("B");store.set("second",true);FavoritesStore restored=new FavoritesStore(prefs,owner::get);assertTrue(restored.isFavorite("second"));assertFalse(restored.isFavorite("first"));owner.set("A");assertTrue(restored.isFavorite("first"));}
}
