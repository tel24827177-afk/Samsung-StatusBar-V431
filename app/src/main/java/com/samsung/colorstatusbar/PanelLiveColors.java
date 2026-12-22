package com.samsung.colorstatusbar;

import android.accessibilityservice.AccessibilityService;
import android.app.KeyguardManager;
import android.content.SharedPreferences;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.view.accessibility.*;
import java.util.*;

/** Experimental non-interactive recoloring of SystemUI control labels only.
 * No notification contents, screenshot capture, network, stored strings or clicks.
 */
final class PanelLiveColors {
 static final String ENABLE="shade_live_enabled", PREFIX="shade_live_";
 static final String TEXT=PREFIX+"text_", ICON=PREFIX+"icon_", NOTICE=PREFIX+"notice_";
 static volatile String report="尚未啟用";
 static final String[] MODES={"保留原廠顏色","固定單色","固定漸層","七彩動態流動","自訂三色流動","銀色金屬流光","七彩銀色流光"};
 private final AccessibilityService service;
 private final SharedPreferences prefs;
 private final WindowManager wm;
 private final PowerManager power;
 private final KeyguardManager keyguard;
 private final Handler h=new Handler(Looper.getMainLooper());
 private final Runnable task=this::check;
 private boolean closed=false,scheduled=false;
 private String geometry="";
 private Layer layer;
 private int emptyChecks=0;
 private static final Set<String> QUICK=new HashSet<>(Arrays.asList("qs_panel","quick_qs_panel","quick_settings_panel","qs_container","qs_container_impl","qs_header","quick_status_bar_header","sec_qs_panel","qs_paged_tile_layout","quick_settings_container","qs_tile_layout","sec_quick_qs_panel","qs_tile_page","qs_tile_view","sec_qs_tile_view","qs_tile"));
 private static final Set<String> NOTICE_MARKERS=new HashSet<>(Arrays.asList("notification_stack_scroller","notification_list","notification_container","notification_panel_view","empty_shade_view","no_notifications","empty_shade_text","no_notifications_text","notification_settings_text","notification_settings_button","notification_setting_text","manage_notifications","manage_notification","notification_settings"));
 private static final Set<String> FOOTER=new HashSet<>(Arrays.asList("no_notifications","empty_shade_text","no_notifications_text","notification_settings_text","notification_settings_button","notification_setting_text","manage_notifications","manage_notification","notification_settings","clear_all","clear_all_button","clear_all_text","dismiss_text","dismiss_all","dismiss_all_button"));
 private static final Set<String> LABELS=new HashSet<>(Arrays.asList("tile_label","tile_text","qs_tile_label","label","label_text","primary_label","secondary_label","secondary_label_text","wifi_label","bluetooth_label","media_title","media_output_text","media_output_label","media_output_button","media_player_title","play_music_text","play_music","smart_view_text","smart_view_label","device_control_text","device_control_label","nearby_devices_text","nearby_devices_label","modes_text","mode_text","smartthings_text","smartthings_label"));
 // Only system-control captions are allowed. Never read arbitrary notification body or media metadata.
 private static final Set<String> LOCKED_LABELS=new HashSet<>(Arrays.asList("WiFi","Wi-Fi","WLAN","藍牙","Bluetooth","播放音樂","Play music","Smart View","螢幕鏡射","Screen mirroring","模式","Modes","附近裝置","Nearby devices","SmartThings","裝置操控","Device control","無通知","No notifications","通知設定","Notification settings","清除","Clear","Clear all","媒體輸出","Media output","手電筒","Flashlight","飛航模式","Airplane mode","NFC","省電模式","Power saving","行動數據","Mobile data","定位","Location","自動旋轉","Auto rotate","勿擾模式","Do not disturb"));
 private static final Set<String> PRIVATE_BRANCH=new HashSet<>(Arrays.asList("notification_row","expandable_notification_row","notification_content","notification_content_view","notification_main_column","notification_children_container","notification_template","notification_title","notification_text","message_text","media_metadata","media_metadata_container"));
 PanelLiveColors(AccessibilityService s,SharedPreferences p){service=s;prefs=p;wm=s.getSystemService(WindowManager.class);power=s.getSystemService(PowerManager.class);keyguard=s.getSystemService(KeyguardManager.class);}
 void refresh(){if(closed)return;if(!allowed()){hide();return;}emptyChecks=0;schedule(70);}
 private void schedule(long delay){if(closed||scheduled)return;scheduled=true;h.postDelayed(task,delay);}
 void geometryChanged(){String next=geometryKey();if(!next.equals(geometry)){geometry=next;hide();}refresh();}
 private String geometryKey(){if(wm==null)return "";try{Rect r=Build.VERSION.SDK_INT>=30?wm.getCurrentWindowMetrics().getBounds():new Rect(0,0,service.getResources().getDisplayMetrics().widthPixels,service.getResources().getDisplayMetrics().heightPixels);return r.toShortString()+":"+service.getResources().getConfiguration().orientation;}catch(RuntimeException e){return "";}}
 void hide(){h.removeCallbacks(task);scheduled=false;if(layer!=null){layer.targets=Collections.emptyList();try{wm.removeViewImmediate(layer);}catch(RuntimeException ignored){}layer=null;}}
 void close(){closed=true;hide();}
 private boolean allowed(){return !closed&&prefs.getBoolean(ENABLE,false)&&wm!=null&&power!=null&&power.isInteractive()&&keyguard!=null&&(!keyguard.isKeyguardLocked()||prefs.getBoolean(PREFIX+"lock",false));}
 private int dp(float v){return Math.round(v*service.getResources().getDisplayMetrics().density);}
 private static boolean sys(AccessibilityNodeInfo n){return n!=null&&"com.android.systemui".contentEquals(n.getPackageName()==null?"":n.getPackageName());}
 private static String id(AccessibilityNodeInfo n){String s=n.getViewIdResourceName();return s!=null&&s.startsWith("com.android.systemui:id/")?s.substring(s.lastIndexOf('/')+1):"";}
 private static boolean credential(String id,String cls){String s=(id+" "+cls).toLowerCase(Locale.ROOT);return s.contains("bouncer")||s.contains("pin_entry")||s.contains("password_entry")||s.contains("keyguard_security")||s.contains("security_container")||s.contains("lock_pattern")||s.contains("lockpatternview");}
 private static int icon(String id){switch(id){case "edit_button":case "edit":case "qs_edit":case "qs_edit_button":return 1;case "power_button":case "power":case "qs_power_button":case "power_menu_button":return 2;case "settings_button":case "settings":case "qs_settings_button":case "settings_button_container":return 3;default:return 0;}}
 private static final class Target{
  final String text;final Rect box;final RectF[] chars;final int icon;final boolean notice;
  Target(String t,Rect b,RectF[] c,int i,boolean n){text=t;box=new Rect(b);chars=c;icon=i;notice=n;}
 }
 private static final class Scan{
  final ArrayList<Target> targets=new ArrayList<>();final LinkedHashSet<String> ids=new LinkedHashSet<>();
  boolean quick,notice,credential;int visited,skipped;
 }
 private void scan(AccessibilityNodeInfo node,Rect screen,Rect panel,Scan s,boolean inQuick,boolean inTile,boolean locked,int depth){
  if(node==null||depth>32||s.visited++>=1100||!sys(node))return;
  String id=id(node);String cls=String.valueOf(node.getClassName());
  if(node.isPassword()||credential(id,cls)){s.credential=true;return;}
  if(PRIVATE_BRANCH.contains(id)||cls.contains("ExpandableNotificationRow"))return;
  inQuick|=QUICK.contains(id)||cls.contains("QSTileView")||cls.contains("SecQSTile");
  inTile|=id.equals("qs_tile_view")||id.equals("sec_qs_tile_view")||id.equals("qs_tile")||cls.contains("QSTileView")||cls.contains("SecQSTile");
  if(NOTICE_MARKERS.contains(id)){inQuick=false;inTile=false;}
  s.quick|=QUICK.contains(id);s.notice|=NOTICE_MARKERS.contains(id);
  if((inQuick||FOOTER.contains(id))&&!id.isEmpty()&&s.ids.size()<64)s.ids.add(id);
  Rect r=new Rect();node.getBoundsInScreen(r);
  if(node.isVisibleToUser()&&panel.contains(r)&&screen.contains(r)&&r.width()>=dp(9)&&r.height()>=dp(9)&&s.targets.size()<48){
   boolean footer=FOOTER.contains(id);boolean label=cls.endsWith("TextView")||cls.endsWith("Button");
   boolean genericLabel=Arrays.asList("label","label_text","primary_label","secondary_label","secondary_label_text").contains(id);
   boolean controlLabel=footer||(inQuick&&LABELS.contains(id)&&(!genericLabel||inTile));
   if(label&&!id.equals("media_title")&&!id.equals("media_player_title")&&controlLabel&&r.height()<=dp(64)&&r.width()<=dp(320)){
    CharSequence raw=node.getText();String value=raw==null?"":raw.toString().trim();
    boolean privateValue=id.contains("secondary")||id.contains("media_output");
    // Dynamic quick-tile primary labels can change with user rearrangement.
    // Secondary labels and media may carry personal content, so only static captions.
    if(value.length()>0&&value.length()<=48&&!value.contains("\n")&&((!locked&&!footer&&!privateValue&&inTile)||LOCKED_LABELS.contains(value))){
     RectF[] c=characters(node,value,r);
     if(c!=null)s.targets.add(new Target(value,r,c,0,footer));else s.skipped++;
    }
   }else if(inQuick&&prefs.getInt(ICON+"mode",0)!=0){
    int kind=icon(id);
    if(kind>0&&(cls.endsWith("ImageView")||cls.endsWith("ImageButton"))&&r.width()<=dp(38)&&r.height()<=dp(38)&&Math.abs(r.width()-r.height())<=dp(5))
     s.targets.add(new Target("",r,null,kind,false));
   }
  }
  int count=node.getChildCount();for(int i=0;i<count&&s.visited<1100;i++){AccessibilityNodeInfo child=node.getChild(i);if(child!=null)try{scan(child,screen,panel,s,inQuick,inTile,locked,depth+1);}finally{child.recycle();}}
 }
 private RectF[] characters(AccessibilityNodeInfo n,String value,Rect box){
  if(Build.VERSION.SDK_INT<26)return null;
  try{
   String key=AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_KEY;
   if(!n.getAvailableExtraData().contains(key))return null;
   Bundle args=new Bundle();args.putInt(AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_ARG_START_INDEX,0);args.putInt(AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_ARG_LENGTH,value.length());
   if(!n.refreshWithExtraData(key,args))return null;
   CharSequence current=n.getText();if(current==null||!value.contentEquals(current))return null;
   android.os.Parcelable[] raw=n.getExtras().getParcelableArray(key);if(raw==null||raw.length<value.length())return null;
   RectF[] out=new RectF[value.length()];RectF allowed=new RectF(box);allowed.inset(-dp(2),-dp(2));
   for(int i=0;i<value.length();i++){if(Character.isWhitespace(value.charAt(i)))continue;if(!(raw[i] instanceof RectF))return null;RectF r=new RectF((RectF)raw[i]);if(r.width()<=0||r.height()<=0||!allowed.contains(r))return null;out[i]=r;}
   return out;
  }catch(RuntimeException e){return null;}
 }
 private void check(){
  scheduled=false;geometry=geometryKey();
  if(!allowed()){hide();return;}
  boolean locked=keyguard.isKeyguardLocked();ArrayList<Target> targets=new ArrayList<>();LinkedHashSet<String> ids=new LinkedHashSet<>();boolean panelSeen=false;int skipped=0,visited=0;
  try{
   Rect screen=Build.VERSION.SDK_INT>=30?new Rect(wm.getCurrentWindowMetrics().getBounds()):new Rect(0,0,service.getResources().getDisplayMetrics().widthPixels,service.getResources().getDisplayMetrics().heightPixels);
   List<AccessibilityWindowInfo> windows=service.getWindows();int activeOther=Integer.MIN_VALUE;
   for(AccessibilityWindowInfo w:windows){if(w.getType()==AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY||!(w.isActive()||w.isFocused()))continue;AccessibilityNodeInfo n=w.getRoot();if(n!=null)try{if(!sys(n))activeOther=Math.max(activeOther,w.getLayer());}finally{n.recycle();}}
   for(AccessibilityWindowInfo w:windows){
    if(w.getType()!=AccessibilityWindowInfo.TYPE_SYSTEM&&w.getType()!=AccessibilityWindowInfo.TYPE_APPLICATION)continue;
    if(w.getLayer()<activeOther||(!(w.isActive()||w.isFocused())&&!locked))continue;
    Rect panel=new Rect();w.getBoundsInScreen(panel);
    if(panel.top>screen.top+dp(96)||panel.width()<screen.width()*.30f||panel.height()<dp(160)||!screen.contains(panel))continue;
    AccessibilityNodeInfo root=w.getRoot();if(root==null)continue;Scan s=new Scan();
    try{if(!sys(root))continue;scan(root,screen,panel,s,false,false,locked,0);}finally{root.recycle();}
    if(s.credential){hide();report="安全畫面：停止顯示";return;}
    if(!s.quick&&!s.notice)continue;panelSeen=true;skipped+=s.skipped;visited+=s.visited;ids.addAll(s.ids);
    for(Target t:s.targets){if((t.notice&&!s.notice)||(!t.notice&&!s.quick))continue;String prefix=t.notice?NOTICE:t.icon>0?ICON:TEXT;if(prefs.getInt(prefix+"mode",0)==0)continue;boolean duplicate=false;for(Target old:targets)if(old.icon==t.icon&&old.text.equals(t.text)&&Rect.intersects(old.box,t.box)){duplicate=true;break;}if(!duplicate&&targets.size()<48)targets.add(t);}
   }
   if(panelSeen)report="最近面板："+(panelSeen?"已辨識":"未辨識")+"｜"+(locked?"鎖屏":"解鎖")+"｜"+(Math.min(screen.width(),screen.height())>=dp(600)?"內螢幕":"外螢幕")+"\n有效文字："+targets.stream().filter(t->t.icon==0).count()+"｜有效圖標："+targets.stream().filter(t->t.icon>0).count()+"｜缺少精確字元座標："+skipped+"｜節點數："+visited+"\n元件 ID（不含文字內容）："+ids;
   if(targets.isEmpty()){if(layer!=null){try{wm.removeViewImmediate(layer);}catch(RuntimeException ignored){}layer=null;}}
   else{
    if(layer==null){Layer next=new Layer();WindowManager.LayoutParams lp=new WindowManager.LayoutParams(-1,-1,WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE|WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL|WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN|WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,PixelFormat.TRANSLUCENT);lp.gravity=Gravity.TOP|Gravity.LEFT;if(Build.VERSION.SDK_INT>=30)lp.setFitInsetsTypes(0);lp.setTitle("Rainbow panel control colors");wm.addView(next,lp);layer=next;}
    layer.targets=targets;layer.invalidate();
   }
  }catch(RuntimeException e){hide();report="辨識中止：保留原廠顯示";return;}
  if(panelSeen){emptyChecks=0;schedule(450);}else if(++emptyChecks<3)schedule(350);
 }
 static final class Style{
  final int mode,direction,opacity,fixed;final long period;final int[] colors;
  Style(SharedPreferences p,String prefix){mode=Math.max(0,Math.min(6,p.getInt(prefix+"mode",0)));direction=p.getInt(prefix+"direction",0);opacity=Math.max(0,Math.min(100,p.getInt(prefix+"opacity",100)));fixed=p.getInt(prefix+"fixed",Color.WHITE);period=12000L/Math.max(1,Math.min(10,p.getInt(prefix+"speed",4)));
   if(mode==5)colors=new int[]{0xff626e82,0xffc9d2e0,0xffFFFFFF,0xff9da9bc,0xff626e82};
   else if(mode==6)colors=new int[]{0xffcbd5e1,0xffff83bd,0xfff8f9ff,0xff84dcff,0xffd6b5ff,0xffffffff,0xffa0e4b6,0xffcbd5e1};
   else if(mode==2||mode==4){int a=p.getInt(prefix+"custom1",0xffff5050);colors=new int[]{a,p.getInt(prefix+"custom2",0xff38e6ff),p.getInt(prefix+"custom3",0xfff06bff),a};}
   else{colors=new int[8];for(int i=0;i<7;i++)colors[i]=p.getInt("rainbow_"+i,StatusBarSettingsActivity.SEVEN_COLORS[i]);colors[7]=colors[0];}
  }
  boolean animated(){return mode>=3;}
  void paint(Paint p,RectF r,long now){p.setShader(null);p.setColor(mode==1?fixed:Color.WHITE);p.setAlpha(Math.round(opacity*2.55f));if(mode<2)return;boolean vertical=direction>=2;float length=Math.max(1,vertical?r.height():r.width());float phase=animated()?(now%period)/(float)period:0;if(direction==1||direction==3)phase=-phase;
   LinearGradient shader=new LinearGradient(0,0,vertical?0:length,vertical?length:0,colors,null,Shader.TileMode.REPEAT);Matrix m=new Matrix();m.setTranslate(r.left+(vertical?0:phase*length),r.top+(vertical?phase*length:0));shader.setLocalMatrix(m);p.setShader(shader);
  }
 }
 private final class Layer extends View{
  List<Target> targets=Collections.emptyList();final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);final int[] loc=new int[2];
  Layer(){super(service);setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);}
  @Override protected void onDraw(Canvas c){
   super.onDraw(c);if(!allowed())return;getLocationOnScreen(loc);c.save();c.translate(-loc[0],-loc[1]);boolean animated=false;long now=SystemClock.uptimeMillis();
   Style text=new Style(prefs,TEXT),icons=new Style(prefs,ICON),notice=new Style(prefs,NOTICE);
   for(Target t:targets){Style style=t.notice?notice:t.icon>0?icons:text;if(style.mode==0)continue;animated|=style.animated();RectF box=new RectF(t.box);c.save();c.clipRect(box);
    if(t.icon>0){drawIcon(c,t,style,now);c.restore();continue;}
    p.setTypeface(Typeface.create("sans-serif",Typeface.BOLD));p.setTextAlign(Paint.Align.LEFT);p.setStyle(Paint.Style.FILL);
    for(int i=0;i<t.text.length();i++){RectF r=t.chars[i];if(r==null)continue;String glyph=t.text.substring(i,i+1);p.setShader(null);p.setTextSize(r.height()*.83f);Rect ink=new Rect();p.getTextBounds(glyph,0,glyph.length(),ink);if(ink.width()<=0||ink.height()<=0)continue;float sx=Math.min(1.25f,r.width()/ink.width());float x=r.centerX()-ink.exactCenterX()*sx,y=r.centerY()-ink.exactCenterY();style.paint(p,box,now);p.setTextScaleX(sx);c.drawText(glyph,x,y,p);p.setTextScaleX(1);}
    c.restore();
   }
   c.restore();p.setShader(null);if(animated&&!targets.isEmpty())postInvalidateDelayed(80);
  }
  private void drawIcon(Canvas c,Target t,Style s,long now){
   RectF r=new RectF(t.box);s.paint(p,r,now);float x=r.centerX(),y=r.centerY(),z=Math.min(r.width(),r.height())*.33f;float stroke=Math.max(1,z*.22f);p.setStrokeWidth(stroke);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);p.setStyle(Paint.Style.STROKE);
   if(t.icon==1){c.drawLine(x-z*.7f,y+z*.7f,x+z*.65f,y-z*.65f,p);c.drawLine(x-z*.7f,y+z*.7f,x-z*.15f,y+z*.6f,p);}
   else if(t.icon==2){c.drawArc(x-z,y-z,x+z,y+z,-48,276,false,p);c.drawLine(x,y-z*1.13f,x,y-z*.12f,p);}
   else{c.drawCircle(x,y,z*.8f,p);c.drawCircle(x,y,z*.27f,p);for(int i=0;i<8;i++){double a=i*Math.PI/4;c.drawLine(x+(float)Math.cos(a)*z*.78f,y+(float)Math.sin(a)*z*.78f,x+(float)Math.cos(a)*z*1.14f,y+(float)Math.sin(a)*z*1.14f,p);}}
   p.setStyle(Paint.Style.FILL);
  }
 }
}
