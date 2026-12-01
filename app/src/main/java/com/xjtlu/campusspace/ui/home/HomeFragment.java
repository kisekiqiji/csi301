package com.xjtlu.campusspace.ui.home;

import android.app.Activity;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.content.DialogInterface;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.content.Context;
import android.widget.EditText;
import android.widget.DatePicker;
import android.widget.TimePicker;
import android.widget.TextView;
import android.widget.Toast;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.ActivityResult;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentTransaction;
import androidx.lifecycle.Lifecycle;
import androidx.recyclerview.widget.ConcatAdapter;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.xjtlu.campusspace.R;
import com.xjtlu.campusspace.adapter.SpaceAdapter;
import com.xjtlu.campusspace.core.ClassroomSearch;
import com.xjtlu.campusspace.core.StudyRecommendation;
import com.xjtlu.campusspace.core.PlanningIntervals;
import com.xjtlu.campusspace.core.StatusCalculator;
import com.xjtlu.campusspace.core.TimeProvider;
import com.xjtlu.campusspace.core.TimeText;
import com.xjtlu.campusspace.data.Repo;
import com.xjtlu.campusspace.core.ClassroomAvailability;
import com.xjtlu.campusspace.data.PlanStore;
import com.xjtlu.campusspace.data.LocalAuth;
import com.xjtlu.campusspace.data.FavoritesStore;
import com.xjtlu.campusspace.data.entity.BookableSlot;
import com.xjtlu.campusspace.data.entity.Building;
import com.xjtlu.campusspace.data.entity.LibrarySeat;
import com.xjtlu.campusspace.data.entity.Lecture;
import com.xjtlu.campusspace.data.entity.Space;
import com.xjtlu.campusspace.data.store.Rows;
import com.xjtlu.campusspace.i18n.AppLanguage;
import com.xjtlu.campusspace.i18n.L10n;
import com.xjtlu.campusspace.ui.SpaceUi;
import com.xjtlu.campusspace.ui.note.NotesFragment;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;
import java.util.UUID;

/** A concise result page; the building picker owns the ordered query workflow. */
public class HomeFragment extends Fragment {
 private static final String NOTES_TAG="home_notes";
 private static final TimeZone CAMPUS_ZONE=TimeZone.getTimeZone("Asia/Shanghai");
 private Repo repo;private SpaceAdapter adapter;private View header;private TextView summary,empty,contextLabel;private EditText search;
 private String building,floorCode,keyword="";private boolean publicScope,showNotes,queryNow=true,whiteboard,projector;
 private int filter=1,queryMinute,minimumFreeMinutes,minimumCapacity;private long selectedDate,sessionNonce;
 private String installationId="local";private StudyRecommendation.Mode recommendationMode=StudyRecommendation.Mode.SPREAD;
 private final Runnable delayedSearch=this::refresh;
 private final Runnable minuteTicker=()->{refresh();scheduleTick();};
 private final ActivityResultLauncher<Intent> buildingPicker=registerForActivityResult(new ActivityResultContracts.StartActivityForResult(),this::onBuildingSelected);
 @Override public void onCreate(@Nullable Bundle state){
  super.onCreate(state);
  android.content.SharedPreferences p=requireContext().getSharedPreferences("campusspace_recommendation",Context.MODE_PRIVATE);
  installationId=p.getString("installation_id",null);if(installationId==null){installationId=UUID.randomUUID().toString();p.edit().putString("installation_id",installationId).apply();}
  selectedDate=ClassroomSearch.dayStart(TimeProvider.now(),0);queryMinute=TimeProvider.minuteOfDay();sessionNonce=UUID.randomUUID().getMostSignificantBits();
  if(state!=null){
   building=state.getString("building");publicScope=state.getBoolean("public_scope");floorCode=state.getString("floor");keyword=state.getString("keyword","");
   filter=state.getInt("filter",1);queryNow=state.getBoolean("query_now",true);queryMinute=state.getInt("query_minute",queryMinute);selectedDate=state.getLong("query_date",selectedDate);
   minimumFreeMinutes=state.getInt("minimum_free_minutes");minimumCapacity=state.getInt("capacity");whiteboard=state.getBoolean("whiteboard");projector=state.getBoolean("projector");showNotes=state.getBoolean("show_notes");sessionNonce=state.getLong("recommendation_nonce",sessionNonce);
   try{recommendationMode=StudyRecommendation.Mode.valueOf(state.getString("recommendation_mode","SPREAD"));}catch(IllegalArgumentException ignored){}
  }
 }
 @Nullable @Override public View onCreateView(@NonNull LayoutInflater inflater,@Nullable ViewGroup parent,@Nullable Bundle state){return inflater.inflate(R.layout.fragment_home,parent,false);}
 @Override public void onViewCreated(@NonNull View view,@Nullable Bundle state){
  repo=Repo.get(requireContext());RecyclerView list=view.findViewById(R.id.rv_spaces);list.setLayoutManager(new LinearLayoutManager(requireContext()));list.setItemAnimator(null);
  header=getLayoutInflater().inflate(R.layout.home_search_header,list,false);
  summary=header.findViewById(R.id.tv_summary);empty=header.findViewById(R.id.tv_search_empty);contextLabel=header.findViewById(R.id.query_context);
  search=header.findViewById(R.id.et_room_search);search.setText(keyword);
  adapter=new SpaceAdapter(this::openSpace,this::toggleFavorite);list.setAdapter(new ConcatAdapter(new SingleViewAdapter(header),adapter));
  MaterialButtonToggleGroup pages=view.findViewById(R.id.toggle_home_page);pages.check(showNotes?R.id.btn_home_notes:R.id.btn_home_spaces);
  pages.addOnButtonCheckedListener((g,id,checked)->{if(checked){showNotes=id==R.id.btn_home_notes;renderPage();if(!showNotes)refresh();}});
  header.findViewById(R.id.btn_select_building).setOnClickListener(this::openBuildingPicker);
  header.findViewById(R.id.btn_more_filters).setOnClickListener(v->showOptions());
  search.addTextChangedListener(new TextWatcher(){
   @Override public void beforeTextChanged(CharSequence s,int start,int count,int after){}
   @Override public void onTextChanged(CharSequence s,int start,int before,int count){keyword=s.toString();header.removeCallbacks(delayedSearch);header.postDelayed(delayedSearch,180);}
   @Override public void afterTextChanged(Editable e){}
  });
  search.setOnEditorActionListener((v,id,event)->{if(id!=EditorInfo.IME_ACTION_SEARCH)return false;hideKeyboard();refresh();return true;});
  view.findViewById(R.id.fab_note).setOnClickListener(v->SpaceUi.publish(requireContext(),null,null));
  renderPage();load();
 }
 private void load(){
  repo.ensureLoaded(()->{if(!isAdded()||getView()==null)return;LocalAuth.get(requireContext()).ensureLoaded(()->{if(isAdded()&&getView()!=null){renderPage();refresh();}});});
 }
 @Override public void onResume(){super.onResume();if(repo!=null)load();scheduleTick();}
 @Override public void onPause(){if(header!=null)header.removeCallbacks(minuteTicker);super.onPause();}
 @Override public void onHiddenChanged(boolean hidden){super.onHiddenChanged(hidden);if(!hidden&&repo!=null)load();}
 private void scheduleTick(){if(header!=null&&isResumed()){header.removeCallbacks(minuteTicker);header.postDelayed(minuteTicker,60000);}}
 private void hideKeyboard(){search.clearFocus();InputMethodManager k=(InputMethodManager)requireContext().getSystemService(Context.INPUT_METHOD_SERVICE);if(k!=null)k.hideSoftInputFromWindow(search.getWindowToken(),0);}
 private void openSpace(Space space){hideKeyboard();SpaceUi.open(requireContext(),space,selectedOffset(),queryNow?-1:selectedMinute());}
 private void toggleFavorite(Space space,boolean favorite){FavoritesStore.get(requireContext()).set(space.id,favorite);adapter.setFavoriteIds(FavoritesStore.get(requireContext()).ids());}
 private void openBuildingPicker(View v){
  hideKeyboard();buildingPicker.launch(new Intent(requireContext(),BuildingSelectionActivity.class)
   .putExtra(BuildingSelectionActivity.EXTRA_BUILDING,building).putExtra(BuildingSelectionActivity.EXTRA_PUBLIC_SCOPE,publicScope)
   .putExtra(BuildingSelectionActivity.EXTRA_STATUS,filter).putExtra(BuildingSelectionActivity.EXTRA_QUERY_NOW,queryNow)
   .putExtra(BuildingSelectionActivity.EXTRA_QUERY_DATE,selectedDate).putExtra(BuildingSelectionActivity.EXTRA_QUERY_MINUTE,queryMinute));
 }
 private void onBuildingSelected(ActivityResult result){
  if(result.getResultCode()!=Activity.RESULT_OK||result.getData()==null)return;Intent d=result.getData();
  building=d.getStringExtra(BuildingSelectionActivity.EXTRA_BUILDING);publicScope=d.getBooleanExtra(BuildingSelectionActivity.EXTRA_PUBLIC_SCOPE,false);
  filter=publicScope?0:d.getIntExtra(BuildingSelectionActivity.EXTRA_STATUS,1);queryNow=d.getBooleanExtra(BuildingSelectionActivity.EXTRA_QUERY_NOW,true);
  selectedDate=d.getLongExtra(BuildingSelectionActivity.EXTRA_QUERY_DATE,ClassroomSearch.dayStart(TimeProvider.now(),0));
  queryMinute=d.getIntExtra(BuildingSelectionActivity.EXTRA_QUERY_MINUTE,TimeProvider.minuteOfDay());floorCode=null;
  if(publicScope)minimumFreeMinutes=0;
  if(getView()!=null){syncNoteScope();refresh();}
 }
 private void refresh(){
  if(repo==null||getView()==null||header==null)return;
  if(!repo.isLoaded()){summary.setText(R.string.home_load_failed);summary.setOnClickListener(v->load());return;}
  summary.setOnClickListener(null);
  if(repo.pendingBuilding!=null){building=repo.pendingBuilding;repo.pendingBuilding=null;publicScope=true;filter=0;floorCode=null;minimumFreeMinutes=0;}
  syncNoteScope();if(showNotes)return;
  int minute=selectedMinute(),day=selectedOffset();
  int[] labels={R.string.flow_all,R.string.flow_free,R.string.flow_soon_free,R.string.flow_long_free};
  int chosen=Math.max(0,Math.min(3,filter));
  String place=building==null?L10n.s(R.string.home_all_buildings):building;
  ((MaterialButton)header.findViewById(R.id.btn_select_building)).setText(place+" · "+L10n.s(publicScope?R.string.home_scope_public:R.string.home_scope_room)+"  ↗");
  contextLabel.setText((publicScope?"":L10n.s(labels[chosen])+" · ")+dateLabel()+" "+TimeText.hhmm(minute)+(queryNow?" · "+L10n.s(R.string.flow_now):""));
  ClassroomSearch.Filters f=new ClassroomSearch.Filters();f.building=building;f.keyword=keyword;f.minimumCapacity=publicScope?0:minimumCapacity;f.floorCode=floorCode;f.status=ClassroomSearch.StatusFilter.ALL;
  if(!publicScope&&whiteboard)f.facilities.add("白板");if(!publicScope&&projector)f.facilities.add("投影");
  List<Space> spaces=publicScope?repo.publicSpacesOf(building):repo.spacesOf(building);
  ClassroomSearch.Results results=ClassroomSearch.search(spaces,f,s->stateAt(s,day,minute));
  Map<String,ClassroomAvailability.Result> windows=new HashMap<>();List<StudyRecommendation.Candidate> candidates=new ArrayList<>();
  for(ClassroomSearch.Match match:results.matches){
   ClassroomAvailability.Result a=ClassroomAvailability.at(repo.lecturesOn(match.space.id,day),minute,repo.hasSchedule(match.space.id,day));
   if(!publicScope&&!a.matches(ClassroomAvailability.Filter.values()[chosen]))continue;
   int duration=publicScope?freeMinutesFor(match.space,day,minute):a.isFree()?a.remainingFreeMinutes():a.freeStart<0?-1:a.freeEnd-a.freeStart;
   if(!publicScope&&minimumFreeMinutes>0&&(!a.isFree()&&chosen!=2||duration<minimumFreeMinutes))continue;
   windows.put(match.space.id,a);
   candidates.add(new StudyRecommendation.Candidate(match.space,publicScope?match.state:a.state,duration,StudyRecommendation.CrowdLevel.UNKNOWN,0));
  }
  Rows.User user=LocalAuth.get(requireContext()).currentUser();
  long seed=StudyRecommendation.seed(installationId,user==null?"guest":user.id,sessionNonce);
  List<SpaceAdapter.Item> items=new ArrayList<>();
  for(StudyRecommendation.Candidate c:StudyRecommendation.order(candidates,recommendationMode,false,System.currentTimeMillis(),seed)){
   ClassroomAvailability.Result a=windows.get(c.space.id);String window=null,label;
   if(publicScope){label=SpaceUi.typeLabel(c.space);window=SpaceUi.subtitle(c.space);}
   else{
    label=L10n.s(a.state==StatusCalculator.State.UNKNOWN?R.string.flow_unknown:a.isFree()?(queryNow?R.string.flow_free_now:R.string.flow_free_at):(queryNow?R.string.flow_busy_now:R.string.flow_busy_at));
    if(a.freeStart>=0)window=L10n.s(a.isFree()?R.string.flow_free_range:R.string.flow_next_range,minuteLabel(a.freeStart),minuteLabel(a.freeEnd));
   }
   items.add(new SpaceAdapter.Item(c.space,c.state,window,label));
  }
  adapter.setFavoriteIds(FavoritesStore.get(requireContext()).ids());adapter.setItems(items);
  summary.setText(minimumFreeMinutes>0&&!publicScope?L10n.s(R.string.flow_query_count,items.size(),L10n.s(R.string.flow_duration_value,TimeText.duration(minimumFreeMinutes))):L10n.s(R.string.flow_count,items.size()));
  if(!publicScope&&results.unknownCount>0) summary.append(" · "+L10n.s(R.string.flow_coverage_unknown,results.unknownCount));
  empty.setVisibility(items.isEmpty()?View.VISIBLE:View.GONE);
 }
 private void showOptions(){
  int[] options=publicScope?new int[]{R.string.flow_floor,R.string.flow_sort,R.string.flow_clear,R.string.flow_help}:
   new int[]{R.string.flow_duration,R.string.flow_floor,R.string.flow_capacity,R.string.flow_facilities,R.string.flow_sort,R.string.flow_shuffle,R.string.flow_clear,R.string.flow_help};
  String[] labels=new String[options.length];for(int i=0;i<labels.length;i++)labels[i]=L10n.s(options[i]);
  new AlertDialog.Builder(requireContext()).setTitle(R.string.flow_options).setItems(labels,(d,which)->option(options[which])).show();
 }
 private void option(int id){
  if(id==R.string.flow_help){new AlertDialog.Builder(requireContext()).setTitle(id).setMessage(R.string.flow_help_text).setPositiveButton(android.R.string.ok,null).show();return;}
  if(id==R.string.flow_shuffle){sessionNonce++;refresh();return;}
  if(id==R.string.flow_clear){minimumFreeMinutes=minimumCapacity=0;whiteboard=projector=false;floorCode=null;refresh();return;}
  if(id==R.string.flow_duration){int[] values={0,30,60,90,120,180};String[] labels=new String[values.length];int selected=0;
   for(int i=0;i<values.length;i++){labels[i]=values[i]==0?L10n.s(R.string.flow_any):TimeText.duration(values[i]);if(minimumFreeMinutes==values[i])selected=i;}
   new AlertDialog.Builder(requireContext()).setTitle(id).setSingleChoiceItems(labels,selected,(d,i)->{minimumFreeMinutes=values[i];d.dismiss();refresh();}).show();return;
  }
  if(id==R.string.flow_capacity){int[] values={0,20,50,100};String[] labels={L10n.s(R.string.flow_any),"20+","50+","100+"};int selected=0;for(int i=0;i<values.length;i++)if(values[i]==minimumCapacity)selected=i;
   new AlertDialog.Builder(requireContext()).setTitle(id).setSingleChoiceItems(labels,selected,(d,i)->{minimumCapacity=values[i];d.dismiss();refresh();}).show();return;
  }
  if(id==R.string.flow_facilities){new AlertDialog.Builder(requireContext()).setTitle(id).setMultiChoiceItems(new String[]{L10n.s(R.string.home_facility_whiteboard),L10n.s(R.string.home_facility_projector)},new boolean[]{whiteboard,projector},(d,i,on)->{if(i==0)whiteboard=on;else projector=on;refresh();}).setPositiveButton(android.R.string.ok,null).show();return;}
  if(id==R.string.flow_sort){new AlertDialog.Builder(requireContext()).setTitle(id).setSingleChoiceItems(new String[]{L10n.s(R.string.home_mode_spread),L10n.s(R.string.home_mode_longest),L10n.s(R.string.home_mode_room_number)},recommendationMode.ordinal(),(d,i)->{recommendationMode=StudyRecommendation.Mode.values()[i];d.dismiss();refresh();}).show();return;}
  if(id==R.string.flow_floor){Set<String> codes=new LinkedHashSet<>();for(Building b:repo.buildings)if(building==null||building.equals(b.code))for(Rows.Floor f:repo.floorsOf(b.code))codes.add(f.code);
   List<String> labels=new ArrayList<>();labels.add(L10n.s(R.string.home_all_floors));labels.addAll(codes);
   new AlertDialog.Builder(requireContext()).setTitle(id).setSingleChoiceItems(labels.toArray(new String[0]),floorCode==null?0:Math.max(0,labels.indexOf(floorCode)),(d,i)->{floorCode=i==0?null:labels.get(i);d.dismiss();refresh();}).show();
  }
 }
 private int selectedOffset(){return queryNow?0:ClassroomSearch.dayOffset(selectedDate,TimeProvider.now());}
 private int selectedMinute(){return queryNow?TimeProvider.minuteOfDay():queryMinute;}
 private String dateLabel(){SimpleDateFormat f=new SimpleDateFormat("MM-dd",L10n.locale());f.setTimeZone(CAMPUS_ZONE);return f.format(new Date(queryNow?TimeProvider.now():selectedDate));}
 private static String minuteLabel(int minute){return minute==1440?"24:00":TimeText.hhmm(minute);}
 @Override public void onSaveInstanceState(@NonNull Bundle out){super.onSaveInstanceState(out);out.putString("building",building);out.putBoolean("public_scope",publicScope);out.putString("floor",floorCode);out.putString("keyword",keyword);out.putInt("filter",filter);out.putBoolean("query_now",queryNow);out.putLong("query_date",selectedDate);out.putInt("query_minute",queryMinute);out.putInt("minimum_free_minutes",minimumFreeMinutes);out.putInt("capacity",minimumCapacity);out.putBoolean("whiteboard",whiteboard);out.putBoolean("projector",projector);out.putBoolean("show_notes",showNotes);out.putLong("recommendation_nonce",sessionNonce);out.putString("recommendation_mode",recommendationMode.name());}
 @Override public void onDestroyView(){if(header!=null){header.removeCallbacks(delayedSearch);header.removeCallbacks(minuteTicker);}header=null;super.onDestroyView();}
    private void renderPage() {
        View view = getView();
        if (view == null) return;
        view.findViewById(R.id.home_space_panel).setVisibility(showNotes ? View.GONE : View.VISIBLE);
        view.findViewById(R.id.home_notes_container).setVisibility(showNotes ? View.VISIBLE : View.GONE);
        if (getChildFragmentManager().isStateSaved()) return;
        Fragment current = getChildFragmentManager().findFragmentByTag(NOTES_TAG);
        if (current == null && !showNotes) return;
        NotesFragment papers = current instanceof NotesFragment ? (NotesFragment) current
                : NotesFragment.newInstance(building, publicScope, floorCode);
        papers.setScope(building, publicScope, floorCode);
        FragmentTransaction transaction = getChildFragmentManager().beginTransaction();
        if (!papers.isAdded()) transaction.add(R.id.home_notes_container, papers, NOTES_TAG);
        if (showNotes) transaction.show(papers); else transaction.hide(papers);
        transaction.setMaxLifecycle(papers, showNotes ? Lifecycle.State.RESUMED : Lifecycle.State.STARTED);
        transaction.commitNow();
    }
    private void syncNoteScope() {
        Fragment current = getChildFragmentManager().findFragmentByTag(NOTES_TAG);
        if (current instanceof NotesFragment) ((NotesFragment) current).setScope(building, publicScope, floorCode);
    }
    private StatusCalculator.State stateAt(Space space, int day, int minute) {
        if ("CLASSROOM".equals(space.type) || space.isDiscussionArea() || repo.hasSchedule(space.id, day)) {
            return ClassroomSearch.stateAt(repo.lecturesOn(space.id, day), minute, repo.hasSchedule(space.id, day));
        }
        Rows.BookingGroup group = repo.bookingGroupForSpace(space.id);
        if (group == null) return StatusCalculator.State.UNKNOWN;
        if ("SLOTS".equals(group.displayMode)) {
            boolean busy = false, unknown = false, found = false;
            for (Rows.BookingResource resource : repo.bookingResources(group.id)) {
                if (!space.id.equals(resource.spaceId)) continue;
                if (!repo.hasBookingSnapshot(resource.id, day)) { unknown = true; continue; }
                for (BookableSlot slot : repo.slotsOf(resource.id, day)) {
                    if (minute < slot.startMin || minute >= slot.endMin) continue;
                    found = true;
                    if (BookableSlot.FREE.equals(slot.status)) return StatusCalculator.State.FREE;
                    if (BookableSlot.BOOKED.equals(slot.status)) busy = true; else unknown = true;
                }
            }
            return found && busy && !unknown ? StatusCalculator.State.IN_CLASS : StatusCalculator.State.UNKNOWN;
        }
        if ("SEATS".equals(group.displayMode) && queryNow) {
            boolean unknown = false; int count = 0;
            for (LibrarySeat seat : repo.seatsOfGroup(group.id, day)) {
                if (!space.id.equals(seat.spaceId)) continue;
                count++;
                if (LibrarySeat.AVAILABLE.equals(seat.status)) return StatusCalculator.State.FREE;
                if (LibrarySeat.UNKNOWN.equals(seat.status) || LibrarySeat.PART_FREE.equals(seat.status)) unknown = true;
            }
            if (count > 0 && !unknown) return StatusCalculator.State.IN_CLASS;
        }
        return StatusCalculator.State.UNKNOWN;
    }
    private int freeMinutesFor(Space space, int day, int minute) {
        if ("CLASSROOM".equals(space.type) || space.isDiscussionArea() || repo.hasSchedule(space.id, day)) {
            return StudyRecommendation.consecutiveFreeMinutes(repo.lecturesOn(space.id, day), minute, repo.hasSchedule(space.id, day));
        }
        Rows.BookingGroup group = repo.bookingGroupForSpace(space.id);
        if (group == null || !"SLOTS".equals(group.displayMode)) return -1;
        int best = -1;
        for (Rows.BookingResource resource : repo.bookingResources(group.id)) {
            if (!space.id.equals(resource.spaceId) || !repo.hasBookingSnapshot(resource.id, day)) continue;
            if (minute >= StudyRecommendation.CALCULATION_LIMIT_MINUTE) return 0;
            List<BookableSlot> slots = repo.slotsOf(resource.id, day);
            int cursor = minute;
            boolean extended;
            do {
                extended = false;
                for (BookableSlot slot : slots) {
                    if (BookableSlot.FREE.equals(slot.status) && slot.startMin <= cursor && slot.endMin > cursor) {
                        cursor = slot.endMin; extended = true;
                    }
                }
            } while (extended);
            if (cursor > minute) best = Math.max(best, Math.min(cursor, StudyRecommendation.CALCULATION_LIMIT_MINUTE) - minute);
        }
        return best;
    }
 private static final class SingleViewAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder>{
  private final View view;SingleViewAdapter(View view){this.view=view;}
  @NonNull @Override public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent,int type){return new RecyclerView.ViewHolder(view){};}
  @Override public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder,int position){}
  @Override public int getItemCount(){return 1;}
 }
}
