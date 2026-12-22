package com.samsung.colorstatusbar;

import android.app.Activity;
import android.content.Intent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import java.util.ArrayList;
import tw.rainbow.zhuyin.RainbowUi;

/** Settings navigation only. Reuses original controls/listeners and preference keys. */
public final class StatusSettingsPages {
 private StatusSettingsPages(){}
 private static final String MODE="rainbow_status_page";
 private static final String SECTION="status-section:";
 private static final String CONTROL="status-control:";
 public static void section(View v,String name){v.setTag(SECTION+name);}
 public static void control(View v,String key){v.setTag(CONTROL+key);}
 private static String key(View v){Object t=v.getTag();return t instanceof String&&((String)t).startsWith(CONTROL)?((String)t).substring(CONTROL.length()):"";}
 private static int dp(Activity a,int n){return Math.round(n*a.getResources().getDisplayMetrics().density);}
 private static LinearLayout column(Activity a){LinearLayout l=new LinearLayout(a);l.setOrientation(LinearLayout.VERTICAL);return l;}
 private static View locate(View v,String name){
  if((SECTION+name).equals(v.getTag()))return v;
  if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++){View found=locate(g.getChildAt(i),name);if(found!=null)return found;}}return null;
 }
 private static void move(View v,LinearLayout target){if(v==null)return;ViewGroup old=(ViewGroup)v.getParent();if(old!=null)old.removeView(v);target.addView(v);}
 private static Button link(Activity a,String label,String id){Button b=new Button(a);b.setAllCaps(false);b.setText(label+"  ›");b.setOnClickListener(v->a.startActivity(new Intent(a,StatusBarSettingsActivity.class).putExtra(MODE,id)));return b;}
 private static void replaceSection(Activity a,View v,String label,String id){
  if(v==null||!(v.getParent() instanceof LinearLayout))return;LinearLayout p=(LinearLayout)v.getParent();int i=p.indexOfChild(v);
  if(i>0&&"rainbow-section".equals(p.getChildAt(i-1).getTag())){p.removeViewAt(i-1);i--;}
  p.removeView(v);p.addView(link(a,label,id),i);
 }
 private static boolean shape(String k){
  if(k.isEmpty())return false;
  return k.equals("navigation_icon_size")||k.equals("navigation_inner_icon_size")||k.endsWith("_width")||k.endsWith("_height")||k.endsWith("_stroke")||k.endsWith("_corner")||k.endsWith("_coverage")||k.endsWith("_gap_adjust");
 }
 private static String shapeGroup(String k){
  if(k.contains("recent"))return "最近使用鍵";
  if(k.contains("home"))return "主畫面鍵";
  if(k.contains("back"))return "返回鍵";
  return "整體圖案";
 }
 private static void separateShape(Activity a,View source,LinearLayout dest,String display){
  if(!(source instanceof LinearLayout))return;LinearLayout p=(LinearLayout)source;ArrayList<View> selected=new ArrayList<>();
  for(int i=0;i<p.getChildCount();i++){View v=p.getChildAt(i);if(shape(key(v)))selected.add(v);}
  if(selected.isEmpty())return;
  dest.addView(RainbowUi.heading(a,display));String group="";
  for(View v:selected){String next=shapeGroup(key(v));if(!group.equals(next)){dest.addView(RainbowUi.heading(a,next));group=next;}move(v,dest);}
 }
 private static void desc(Activity a,LinearLayout l,String text){TextView t=new TextView(a);t.setText(text);t.setTextSize(14);t.setPadding(0,dp(a,5),0,dp(a,8));l.addView(t);}
 public static LinearLayout arrange(Activity a,LinearLayout main,ScrollView scroll){
  View shade=locate(main,"進階手動備援校正"),outer=locate(main,"外螢幕進階手動校正"),inner=locate(main,"內螢幕進階手動校正"),support=locate(main,"進階相容性與故障排查");
  View quick=locate(main,"快速設定面板色彩"),notice=locate(main,"通知面板色彩"),nav=locate(main,"三鍵色彩與漸層");
  LinearLayout shapes=column(a);separateShape(a,outer,shapes,"外螢幕");separateShape(a,inner,shapes,"內螢幕");
  // Keep diagnostic buttons visible in the main page; the advanced page retains other controls.
  if(support instanceof LinearLayout&&support.getParent() instanceof LinearLayout){
   LinearLayout s=(LinearLayout)support,p=(LinearLayout)s.getParent();
   for(int i=0;i<s.getChildCount();i++){View v=s.getChildAt(i);if(v instanceof Button&&"查看／複製定位診斷".contentEquals(((Button)v).getText())){s.removeView(v);p.addView(v,p.indexOfChild(s)+1);break;}}
  }
  String mode=a.getIntent().getStringExtra(MODE);
  if(mode==null||mode.isEmpty()){
   replaceSection(a,shade,"手動備援校正（下拉時間／日期）","shade");
   replaceSection(a,quick,"快速設定面板色彩","quick");
   replaceSection(a,notice,"通知面板色彩","notice");
   replaceSection(a,nav,"三鍵色彩與漸層","nav");
   replaceSection(a,outer,"外螢幕三鍵手動備援","outer");
   replaceSection(a,inner,"內螢幕三鍵手動備援","inner");
   if(support!=null&&support.getParent() instanceof LinearLayout){LinearLayout p=(LinearLayout)support.getParent();int at=p.indexOfChild(support);p.addView(link(a,"三鍵圖案大小與筆畫","shape"),Math.max(0,at-1));}
   replaceSection(a,support,"進階相容性與故障排查","support");
   return main;
  }
  LinearLayout page=column(a);page.setPadding(dp(a,18),dp(a,12),dp(a,18),dp(a,30));
  Button back=new Button(a);back.setAllCaps(false);back.setText("‹ 返回上一頁");back.setOnClickListener(v->a.finish());page.addView(back);
  View selected=null;String title="";
  switch(mode){
   case "shade":title="下拉時間／日期手動備援";selected=shade;break;
   case "quick":title="快速設定面板色彩";selected=quick;break;
   case "notice":title="通知面板色彩";selected=notice;break;
   case "nav":title="三鍵色彩與漸層";selected=nav;break;
   case "outer":title="外螢幕三鍵手動備援";selected=outer;break;
   case "inner":title="內螢幕三鍵手動備援";selected=inner;break;
   case "shape":title="三鍵圖案大小與筆畫";selected=shapes;break;
   case "support":title="進階相容性與故障排查";selected=support;break;
   case "shade-panel-0":title="外螢幕｜快速設定獨立校正";selected=locate(main,title);break;
   case "shade-panel-1":title="外螢幕｜通知面板獨立校正";selected=locate(main,title);break;
   case "shade-panel-2":title="內螢幕｜快速設定獨立校正";selected=locate(main,title);break;
   case "shade-panel-3":title="內螢幕｜通知面板獨立校正";selected=locate(main,title);break;
   default:return main;
  }
  page.addView(RainbowUi.heading(a,title));
  if(mode.equals("outer")||mode.equals("inner")||mode.startsWith("shade"))desc(a,page,"只有原廠追蹤或像素辨識不足時才需手動校正；既有數值保留。");
  if(mode.equals("shape"))desc(a,page,"自動定位主要對準中心；此處可調圖案尺寸、筆畫與露白補償，不改觸控區。");
  if(mode.equals("shade")){
   String[] names={"外螢幕｜快速設定獨立校正","外螢幕｜通知面板獨立校正","內螢幕｜快速設定獨立校正","內螢幕｜通知面板獨立校正"};
   for(int i=0;i<names.length;i++)replaceSection(a,locate(main,names[i]),names[i],"shade-panel-"+i);
  }
  move(selected,page);
  scroll.removeAllViews();scroll.addView(page);
  return page;
 }
}
