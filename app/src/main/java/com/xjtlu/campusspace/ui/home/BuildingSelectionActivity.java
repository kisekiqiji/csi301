package com.xjtlu.campusspace.ui.home;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.activity.OnBackPressedCallback;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.xjtlu.campusspace.R;
import com.xjtlu.campusspace.ui.BaseActivity;
import com.xjtlu.campusspace.adapter.BuildingGridAdapter;
import com.xjtlu.campusspace.core.ClassroomSearch;
import com.xjtlu.campusspace.core.TimeProvider;
import com.xjtlu.campusspace.core.TimeText;
import com.xjtlu.campusspace.data.Repo;
import com.xjtlu.campusspace.data.entity.Building;
import com.xjtlu.campusspace.i18n.L10n;
import java.util.*;
/** Location, space type, classroom status and query time are selected in that order. */
public final class BuildingSelectionActivity extends BaseActivity {
 public static final String EXTRA_BUILDING="building_code",EXTRA_PUBLIC_SCOPE="public_scope",
 EXTRA_STATUS="classroom_status",EXTRA_QUERY_NOW="query_now",EXTRA_QUERY_DATE="query_date",EXTRA_QUERY_MINUTE="query_minute";
 private final TimeZone zone=TimeZone.getTimeZone("Asia/Shanghai");
 private Repo repo;private BuildingGridAdapter adapter;
 private int step,statusFilter=1,minute;private boolean publicScope,queryNow=true,loading;
 private long date;private String building;private LinearLayout content;
 @Override protected void onCreate(@Nullable Bundle saved){
  super.onCreate(saved);setContentView(R.layout.activity_building_selection);
  Bundle data=saved==null?getIntent().getExtras():saved;if(data==null)data=new Bundle();
  step=data.getInt("step",0);building=data.getString(EXTRA_BUILDING);publicScope=data.getBoolean(EXTRA_PUBLIC_SCOPE);
  statusFilter=data.getInt(EXTRA_STATUS,1);queryNow=data.getBoolean(EXTRA_QUERY_NOW,true);
  date=data.getLong(EXTRA_QUERY_DATE,ClassroomSearch.dayStart(TimeProvider.now(),0));
  minute=data.getInt(EXTRA_QUERY_MINUTE,TimeProvider.minuteOfDay());
  if(statusFilter<0||statusFilter>3)statusFilter=1;
  repo=Repo.get(this);content=findViewById(R.id.wizard_content);
  ((MaterialToolbar)findViewById(R.id.toolbar)).setNavigationOnClickListener(v->back());
  getOnBackPressedDispatcher().addCallback(this,new OnBackPressedCallback(true){@Override public void handleOnBackPressed(){back();}});
  adapter=new BuildingGridAdapter(b->choose(b.code));
  RecyclerView grid=findViewById(R.id.rv_buildings);GridLayoutManager layout=new GridLayoutManager(this,2);
  layout.setSpanSizeLookup(new GridLayoutManager.SpanSizeLookup(){@Override public int getSpanSize(int p){return adapter.spanAt(p);}});
  grid.setLayoutManager(layout);grid.setAdapter(adapter);
  findViewById(R.id.btn_all_buildings).setOnClickListener(v->choose(null));
  findViewById(R.id.flow_back).setOnClickListener(v->back());
  findViewById(R.id.flow_next).setOnClickListener(v->finishQuery());
  load();
 }
 private void load(){
  if(loading)return;loading=true;render();
  repo.ensureLoaded(()->{if(!isFinishing()&&!isDestroyed()){loading=false;render();}});
 }
 private void choose(String code){if(!repo.isLoaded())return;building=code;step=1;render();}
 private void back(){if(step==0){finish();return;}step=step==3&&publicScope?1:step-1;render();}
 private void render(){
  String[] headings={L10n.s(R.string.flow_building),L10n.s(R.string.flow_type),L10n.s(R.string.flow_status),L10n.s(R.string.flow_time)};
  ((TextView)findViewById(R.id.tv_building_status)).setText((step+1)+" / 4  ·  "+headings[step]);
  findViewById(R.id.rv_buildings).setVisibility(step==0?View.VISIBLE:View.GONE);
  findViewById(R.id.btn_all_buildings).setVisibility(step==0?View.VISIBLE:View.GONE);
  findViewById(R.id.wizard_scroll).setVisibility(step==0?View.GONE:View.VISIBLE);
  findViewById(R.id.flow_next).setVisibility(step==3?View.VISIBLE:View.GONE);
  content.removeAllViews();
  findViewById(R.id.btn_all_buildings).setEnabled(repo.isLoaded());
  ((MaterialButton)findViewById(R.id.flow_back)).setText(step==0?R.string.home_cancel:R.string.flow_back);
  if(step==0){
   if(!repo.isLoaded()){
    TextView message=findViewById(R.id.tv_building_status);
    message.setText(loading?R.string.building_status_loading:R.string.building_status_failed);
    message.setOnClickListener(loading?null:v->load());return;
   }
   findViewById(R.id.tv_building_status).setOnClickListener(null);
   Map<String,List<Building>> campuses=new LinkedHashMap<>();
   for(Building b:repo.buildings)campuses.computeIfAbsent(b.campus,k->new ArrayList<>()).add(b);
   List<BuildingGridAdapter.Entry> rows=new ArrayList<>();
   for(Map.Entry<String,List<Building>> entry:campuses.entrySet()){
    rows.add(new BuildingGridAdapter.Entry(entry.getKey()));
    for(Building b:entry.getValue())rows.add(new BuildingGridAdapter.Entry(b,repo.spacesOf(b.code).size(),repo.publicSpacesOf(b.code).size()));
   }
   adapter.setItems(rows,building,publicScope);return;
  }
  TextView location=new TextView(this);location.setText(building==null?L10n.s(R.string.home_all_buildings):building);
  location.setTextSize(22);location.setPadding(0,12,0,18);content.addView(location);
  if(step==1){
   button(L10n.s(R.string.home_scope_room),()->{publicScope=false;step=2;render();});
   button(L10n.s(R.string.home_scope_public),()->{publicScope=true;statusFilter=0;step=3;render();});
  }else if(step==2){
   int[] labels={R.string.flow_free,R.string.flow_soon_free,R.string.flow_long_free,R.string.flow_all};
   int[] values={1,2,3,0};
   for(int i=0;i<labels.length;i++){final int value=values[i];button(L10n.s(labels[i]),()->{statusFilter=value;step=3;render();});}
  }else{
   button(L10n.s(R.string.flow_date)+": "+dateLabel(),this::pickDate);
   button(L10n.s(R.string.flow_time)+": "+TimeText.hhmm(queryNow?TimeProvider.minuteOfDay():minute),this::pickTime);
   button(L10n.s(R.string.flow_now),this::resetTime);
   button(L10n.s(R.string.flow_tomorrow),()->quickDay(1));
   button(L10n.s(R.string.flow_after_tomorrow),()->quickDay(2));
   button(L10n.s(R.string.flow_reset),this::resetTime);
  }
 }
 private void button(String title,Runnable click){
  MaterialButton b=new MaterialButton(this);b.setText(title);b.setAllCaps(false);
  LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=8;b.setLayoutParams(lp);
  b.setOnClickListener(v->click.run());content.addView(b);
 }
 private String dateLabel(){
  java.text.SimpleDateFormat f=new java.text.SimpleDateFormat("yyyy-MM-dd",L10n.locale());f.setTimeZone(zone);
  return f.format(new Date(queryNow?TimeProvider.now():date));
 }
 private void resetTime(){queryNow=true;date=ClassroomSearch.dayStart(TimeProvider.now(),0);minute=TimeProvider.minuteOfDay();render();}
 private void quickDay(int offset){if(queryNow)minute=TimeProvider.minuteOfDay();queryNow=false;date=ClassroomSearch.dayStart(TimeProvider.now(),offset);render();}
 private void pickDate(){
  Calendar c=Calendar.getInstance(zone);c.setTimeInMillis(queryNow?TimeProvider.now():date);
  new DatePickerDialog(this,(v,y,m,d)->{if(queryNow)minute=TimeProvider.minuteOfDay();Calendar n=Calendar.getInstance(zone);n.clear();n.set(y,m,d);date=n.getTimeInMillis();queryNow=false;render();},c.get(Calendar.YEAR),c.get(Calendar.MONTH),c.get(Calendar.DAY_OF_MONTH)).show();
 }
 private void pickTime(){int value=queryNow?TimeProvider.minuteOfDay():minute;
  new TimePickerDialog(this,(v,h,m)->{if(queryNow)date=ClassroomSearch.dayStart(TimeProvider.now(),0);minute=h*60+m;queryNow=false;render();},value/60,value%60,true).show();
 }
 private void finishQuery(){
  if(!repo.isLoaded())return;
  setResult(RESULT_OK,new Intent().putExtra(EXTRA_BUILDING,building).putExtra(EXTRA_PUBLIC_SCOPE,publicScope)
   .putExtra(EXTRA_STATUS,publicScope?0:statusFilter).putExtra(EXTRA_QUERY_NOW,queryNow)
   .putExtra(EXTRA_QUERY_DATE,date).putExtra(EXTRA_QUERY_MINUTE,minute));finish();
 }
 @Override protected void onSaveInstanceState(Bundle out){
  super.onSaveInstanceState(out);out.putInt("step",step);out.putString(EXTRA_BUILDING,building);out.putBoolean(EXTRA_PUBLIC_SCOPE,publicScope);
  out.putInt(EXTRA_STATUS,statusFilter);out.putBoolean(EXTRA_QUERY_NOW,queryNow);out.putLong(EXTRA_QUERY_DATE,date);out.putInt(EXTRA_QUERY_MINUTE,minute);
 }
}
