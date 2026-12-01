package com.xjtlu.campusspace.data;
import android.content.Context;
import android.content.SharedPreferences;
import com.xjtlu.campusspace.data.store.Rows;
import java.util.*;
/** Legacy guest favourites and each registered local account use separate scopes. */
public final class FavoritesStore {
 private static final String GUEST="space_ids",PREFIX="account_spaces:";
 private static volatile FavoritesStore instance;
 private final SharedPreferences prefs;private final java.util.function.Supplier<String> owner;
 private FavoritesStore(Context c){Context app=c.getApplicationContext();prefs=app.getSharedPreferences("favorites",Context.MODE_PRIVATE);LocalAuth auth=LocalAuth.get(app);owner=()->{Rows.User u=auth.currentUser();return u==null?null:u.id;};}
 public static FavoritesStore get(Context c){if(instance==null)synchronized(FavoritesStore.class){if(instance==null)instance=new FavoritesStore(c);}return instance;}
 FavoritesStore(SharedPreferences prefs,java.util.function.Supplier<String> owner){this.prefs=prefs;this.owner=owner;}
 private String actorKey(){String id=owner.get();return id==null||id.isEmpty()?GUEST:PREFIX+id;}
 private Set<String> read(String key){return new LinkedHashSet<>(prefs.getStringSet(key,Collections.emptySet()));}
 public synchronized Set<String> ids(){return read(actorKey());}
 public synchronized boolean isFavorite(String id){return id!=null&&read(actorKey()).contains(id);}
 public synchronized int count(){return read(actorKey()).size();}
 public synchronized boolean toggle(String id){
  if(id==null||id.isEmpty())return false;String key=actorKey();Set<String> next=read(key);boolean on=!next.remove(id);if(on)next.add(id);save(key,next);return on;
 }
 public synchronized void set(String id,boolean on){if(id==null||id.isEmpty())return;String key=actorKey();Set<String> next=read(key);if(on)next.add(id);else next.remove(id);save(key,next);}
 public synchronized int peopleCount(String id){
  if(id==null||id.isEmpty())return 0;int count=0;
  for(Map.Entry<String,?> row:prefs.getAll().entrySet())if(row.getKey().startsWith(PREFIX)&&row.getKey().length()>PREFIX.length()&&row.getValue() instanceof Set&&((Set<?>)row.getValue()).contains(id))count++;
  return count;
 }
 private void save(String key,Set<String> ids){prefs.edit().putStringSet(key,new HashSet<>(ids)).apply();}
}
