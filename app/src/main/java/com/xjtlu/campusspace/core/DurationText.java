package com.xjtlu.campusspace.core;
/** Human-readable elapsed minutes, independent of Android for boundary testing. */
public final class DurationText {
 private DurationText(){}
 public static String format(int minutes,boolean english){
  if(minutes<0)return english?"Unknown":"未知";
  int h=minutes/60,m=minutes%60;
  if(h==0)return m+(english?"min":"分钟");
  return h+(english?"h":"小时")+(m==0?"":(english?" ":"")+m+(english?"min":"分钟"));
 }
}
