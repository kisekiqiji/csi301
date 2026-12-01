package com.xjtlu.campusspace.core;
import com.xjtlu.campusspace.data.entity.Lecture;
import java.util.List;
/** Availability within one fully covered day. Unknown data never implies a free room. */
public final class ClassroomAvailability {
 public enum Filter { ALL, FREE, OPENING_WITHIN_2H, LONG_FREE }
 public static final class Result {
  public final StatusCalculator.State state;
  public final int queryMinute, freeStart, freeEnd;
  public final FreeWindows.Window current, next;
  private Result(StatusCalculator.State state,int minute,FreeWindows.Window current,FreeWindows.Window next) {
   this.state=state;queryMinute=minute;this.current=current;this.next=next;
   FreeWindows.Window shown=current!=null?current:next;
   freeStart=shown==null?-1:shown.startMin;freeEnd=shown==null?-1:shown.endMin;
  }
  public boolean isFree(){return current!=null;}
  public int remainingFreeMinutes(){return state==StatusCalculator.State.UNKNOWN?-1:current==null?0:current.endMin-queryMinute;}
  public boolean matches(Filter filter){
   if(filter==null||filter==Filter.ALL)return true;
   switch(filter){
    case FREE:return isFree();
    case OPENING_WITHIN_2H:return state==StatusCalculator.State.IN_CLASS&&next!=null&&next.startMin>queryMinute&&next.startMin-queryMinute<=120;
    case LONG_FREE:return isFree()&&remainingFreeMinutes()>120;
    default:return false;
   }
  }
 }
 private ClassroomAvailability(){}
 public static Result at(List<Lecture> lectures,int minute,boolean covered){
  if(!covered||lectures==null||minute<0||minute>=1440)return new Result(StatusCalculator.State.UNKNOWN,minute,null,null);
  for(Lecture l:lectures)if(l==null||l.startMin<0||l.endMin>1440||l.endMin<=l.startMin)return new Result(StatusCalculator.State.UNKNOWN,minute,null,null);
  FreeWindows.Window current=null,next=null;
  for(FreeWindows.Window w:FreeWindows.of(lectures,0,1440,true)){
   if(w.startMin<=minute&&minute<w.endMin)current=w;
   else if(w.startMin>minute&&next==null)next=w;
  }
  StatusCalculator.State state=current==null?StatusCalculator.State.IN_CLASS:current.endMin<1440&&current.endMin-minute<=30?StatusCalculator.State.SOON:StatusCalculator.State.FREE;
  return new Result(state,minute,current,next);
 }
}
