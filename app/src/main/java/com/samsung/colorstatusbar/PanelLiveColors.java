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
 private final LinkedHashMap<String,String> history=new LinkedHashMap<>();
 private final HashMap<String,Integer> historyScores=new HashMap<>();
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
 private static boolean privateBranch(String id,String cls){
  String k=id.toLowerCase(Locale.ROOT);
  return PRIVATE_BRANCH.contains(id)||cls.toLowerCase(Locale.ROOT).contains("expandablenotificationrow")||k.contains("expandablenotificationrow")||k.contains("notificationrow")||k.contains("notification_row")||k.contains("notification_content")||k.contains("notification_template")||k.contains("notification_children")||k.contains("media_metadata")||k.contains("media_title")||k.contains("media_artist")||k.equals("remote_input");
 }
 private static boolean footerId(String id){return FOOTER.contains(id)||id.equals("noti_setting")||id.startsWith("noti_setting_")||id.contains("notification_settings")||id.contains("notification_setting")||id.contains("manage_notification")||id.contains("no_notification")||id.contains("empty_shade")||id.contains("clear_all")||id.contains("dismiss_all");}
 private static boolean footerText(String value){return Arrays.asList("無通知","没有通知","無任何通知","No notifications","通知設定","通知設置","通知设置","Notification settings","清除","全部清除","Clear","Clear all").contains(value);}
 private static boolean known(String value){return LOCKED_LABELS.contains(value)||footerText(value)||Arrays.asList("Wi-Fi","WiFi","螢幕投放","屏幕镜像","裝置控制","设备控制","蓝牙","播放音乐","附近设备","模式与日常程序","自動同步","掃描 QR 碼","掃描QR碼","螢幕錄影","螢幕截圖","安全資料夾","快速分享","Quick Share","Screen recorder","Screenshot","Auto sync","Secure Folder","Do not disturb","Extra dim","額外調暗","護眼模式","Eye comfort shield","深色模式","Dark mode","無線電力分享","Wireless power sharing").contains(value);}
 private static boolean quickId(String id,String cls){return QUICK.contains(id)||id.startsWith("qs_")||id.startsWith("sec_qs_")||id.startsWith("quick_qs_")||cls.contains("QSTileView")||cls.contains("SecQSTile");}
 private static boolean controlId(String id){return LABELS.contains(id)||id.equals("sec_play_last_song_text")||id.equals("sec_media_output_text")||id.contains("wifi")||id.contains("bluetooth")||id.contains("smart_view")||id.contains("smartview")||id.contains("smartthings")||id.contains("nearby")||id.contains("device_control")||id.contains("media_output")||id.contains("play_music")||id.contains("mode_label")||id.contains("tile_label")||id.contains("tile_text");}
 private static int knownIcon(String id,CharSequence desc){
  int k=icon(id);if(k!=0)return k;
  if(id.contains("edit_button")||id.contains("edit_icon")||id.contains("qs_edit"))return 1;
  if(id.contains("power_button")||id.contains("power_icon")||id.contains("power_menu"))return 2;
  if(id.contains("settings_button")||id.contains("settings_icon")||id.contains("qs_settings"))return 3;
  String v=desc==null?"":desc.toString().trim();
  if(Arrays.asList("編輯","编辑","Edit","編輯快速設定","Edit quick settings").contains(v))return 1;
  if(Arrays.asList("電源","電源選單","关机","Power","Power menu").contains(v))return 2;
  if(Arrays.asList("設定","设置","Settings").contains(v))return 3;
  return 0;
 }
 private static final class Target{
  final String text;final Rect box;final RectF[] chars;final int icon;final boolean notice;
  Target(String t,Rect b,RectF[] c,int i,boolean n){text=t;box=new Rect(b);chars=c;icon=i;notice=n;}
 }
 private static final class Slot{
  final String id,caption;final Rect bounds;
  Slot(String i,String c,Rect b){id=i;caption=c;bounds=new Rect(b);}
 }
 private static final class Scan{
  final ArrayList<Slot> labelSlots=new ArrayList<>(),tileIcons=new ArrayList<>();
  final ArrayList<Target> targets=new ArrayList<>();final LinkedHashSet<String> ids=new LinkedHashSet<>();
  final LinkedHashSet<String> decisions=new LinkedHashSet<>();
  boolean quick,notice,credential;int visited,skipped,candidates,iconCandidates,fallback,visible,filtered,virtualLabels;
 }
 private static String tileCaption(String id,boolean secondary){
  if(secondary){if(id.equals("TileIcon: AllShareCast"))return "螢幕鏡射";return "";}
  switch(id){
   case "TileIcon: Wifi":return "WiFi";
   case "TileIcon: Bluetooth":return "藍牙";
   case "TileIcon: AllShareCast":return "Smart View";
   case "TileIcon: LifestyleMode":return "模式";
   case "TileIcon: NearbyDevices":case "TileIcon: NearbyDevice":return "附近裝置";
   case "TileIcon: SmartThings":case "TileIcon: DeviceControl":return "SmartThings";
   case "TileIcon: Flashlight":return "手電筒";
   case "TileIcon: AirplaneMode":return "飛航模式";
   case "TileIcon: Nfc":return "NFC";
   case "TileIcon: MobileData":return "行動數據";
   case "TileIcon: Location":return "定位";
   default:return "";
  }
 }
 private String knownCaption(CharSequence description){
  String d=description==null?"":description.toString().trim();
  return known(d)?d:"";
 }
 private void resolveVirtual(Scan s){
  for(Slot label:s.labelSlots){
   if(s.targets.size()>=64)break;
   Rect r=label.bounds;boolean secondary=label.id.equals("app_label");String value=label.caption;
   Slot match=null;float best=Float.MAX_VALUE;boolean ambiguous=false;
   // Match live bounds, never a fixed screen position or tile index.
   for(Slot icon:s.tileIcons){
    Rect b=icon.bounds;int gap=r.left-b.right;
    if(gap< -dp(3)||gap>dp(38)||Math.abs(r.centerY()-b.centerY())>Math.max(dp(15),b.height()*.43f))continue;
    float score=Math.abs(gap)+Math.abs(r.centerY()-b.centerY())*1.6f;
    if(score+dp(3)<best){best=score;match=icon;ambiguous=false;}else if(Math.abs(score-best)<=dp(3))ambiguous=true;
   }
   if(value.isEmpty()&&match!=null&&!ambiguous)value=tileCaption(match.id,secondary);
   if(value.isEmpty()||!known(value)||!tightText(value,r,true)){
    decision(s,label.id,"View",r,"虛擬文字未確認／保留原廠");continue;
   }
   boolean duplicate=false;for(Target t:s.targets)if(t.icon==0&&Rect.intersects(t.box,r)){duplicate=true;break;}
   if(duplicate)continue;
   s.candidates++;s.fallback++;s.virtualLabels++;
   s.targets.add(new Target(value,r,null,0,false));
   decision(s,label.id,"View",r,"虛擬標籤備援 "+(match==null||ambiguous?"系統說明":match.id));
  }
 }
 private static boolean actualTile(String id){return id.startsWith("TileIcon:")||id.equals("tile_label")||id.equals("qs_tile_label")||id.equals("tile_text");}
 private static boolean exactCaption(String id){return id.equals("sec_play_last_song_text")||id.equals("sec_media_output_text")||id.equals("wifi_label")||id.equals("bluetooth_label")||id.equals("smart_view_text")||id.equals("smart_view_label")||id.equals("nearby_devices_text")||id.equals("nearby_devices_label")||id.equals("smartthings_text")||id.equals("smartthings_label")||id.equals("mode_text")||id.equals("modes_text");}
 private static boolean headerIcon(String id){return id.equals("edit_button")||id.equals("power_button")||id.equals("settings_button")||id.equals("qs_edit_button")||id.equals("qs_power_button")||id.equals("qs_settings_button");}
 private void decision(Scan s,String id,String cls,Rect r,String result){
  if(s.decisions.size()>=50)return;
  String type=cls.substring(cls.lastIndexOf('.')+1);
  s.decisions.add((id.isEmpty()?"(child)":id)+" "+type+" "+r.toShortString()+" "+result);
 }
 private boolean tightText(String value,Rect r,boolean explicit){
  if(r.height()<dp(10)||r.height()>dp(explicit?68:42)||r.width()>dp(300)||r.width()<dp(8))return false;
  Paint m=new Paint();m.setTypeface(Typeface.create("sans-serif",Typeface.NORMAL));m.setTextSize(dp(14));
  float width=m.measureText(value);
  return r.width()>=width*.52f&&r.width()<=width+dp(explicit?72:32);
 }
 private void scan(AccessibilityNodeInfo node,Rect screen,Rect panel,Scan s,boolean inQuick,boolean inTile,boolean inFooter,boolean locked,int depth){
  if(node==null||depth>40||s.visited++>=1600||!sys(node))return;
  String id=id(node);String cls=String.valueOf(node.getClassName());
  if(node.isPassword()||credential(id,cls)){s.credential=true;return;}
  if(privateBranch(id,cls)){s.filtered++;return;}
  inQuick|=quickId(id,cls);
  inTile|=id.startsWith("TileIcon:")||id.equals("qs_tile_view")||id.equals("sec_qs_tile_view")||id.equals("qs_tile")||cls.contains("QSTileView")||cls.contains("SecQSTile");
  inFooter|=footerId(id);
  Rect r=new Rect();node.getBoundsInScreen(r);
  boolean visible=node.isVisibleToUser()&&Rect.intersects(panel,r)&&Rect.intersects(screen,r);
  boolean tile=actualTile(id),caption=exactCaption(id),head=headerIcon(id),footerNode=footerId(id);
  boolean labelId=tile&&!id.startsWith("TileIcon:")||caption||footerNode;
  boolean generic=Arrays.asList("label","label_text","primary_label","secondary_label","secondary_label_text").contains(id);
  boolean knownControl=labelId||head||id.startsWith("TileIcon:")||id.equals("app_label");
  if(visible){
   s.visible++;
   s.quick|=QUICK.contains(id)||id.equals("sec_qs_container")||id.equals("qs_frame")||tile||caption||head;
   s.notice|=NOTICE_MARKERS.contains(id)||inFooter;
   if(!id.isEmpty()&&s.ids.size()<100)s.ids.add(id);
   if(id.startsWith("TileIcon:")&&panel.contains(r)&&screen.contains(r)&&r.width()>=dp(12)&&r.height()>=dp(12)&&r.width()<=dp(96)&&r.height()<=dp(96))s.tileIcons.add(new Slot(id,"",r));
  }
  if(visible&&panel.contains(r)&&screen.contains(r)&&r.width()>=dp(5)&&r.height()>=dp(5)&&s.targets.size()<64){
   // Samsung's virtual nodes may use android.view.View rather than TextView.
   // Explicit control IDs and descendants of known tiles/footers are sufficient.
   // Do not inspect text in unrelated nodes or notification/media content.
   boolean labelClass=cls.endsWith("TextView")||cls.endsWith("Button")||cls.endsWith("CheckedTextView");
   boolean labelScope=labelId||inFooter||inTile&&(generic||id.equals("app_label")||labelClass)||inQuick&&labelClass&&controlId(id);
   if((labelScope||id.equals("app_label"))&&!head&&r.height()<=dp(100)&&r.width()<=dp(420)){
    CharSequence raw=node.getText();String value=raw==null?"":raw.toString().trim();
    if(value.isEmpty()&&(id.equals("tile_label")||id.equals("qs_tile_label")||id.equals("tile_text")||id.equals("app_label"))&&r.height()>=dp(10)&&r.height()<=dp(42))s.labelSlots.add(new Slot(id,knownCaption(node.getContentDescription()),r));
    boolean isKnown=known(value),footer=footerText(value)&&(inFooter||footerNode);
    boolean privateValue=id.contains("secondary")||id.equals("app_label")||id.contains("media")||id.contains("wifi")||id.contains("bluetooth");
    boolean dynamic=!locked&&!privateValue&&(id.equals("tile_label")||id.equals("qs_tile_label")||id.equals("tile_text")||inTile&&Arrays.asList("label","label_text","primary_label").contains(id));
    boolean accept=footer||!footerText(value)&&((labelId||inTile||inQuick)&&isKnown||dynamic);
    if(accept&&value.length()>0&&value.length()<=48&&!value.contains("\n")&&!value.contains("\r")){
     s.candidates++;
     RectF[] c=characters(node,value,r);
     if(c!=null){s.targets.add(new Target(value,r,c,0,footer));decision(s,id,cls,r,"字元成功");}
     else{
      s.skipped++;
      // Fallback only for known system captions. For a dynamic label use real
      // character locations, not guessed text placement.
      if(isKnown&&tightText(value,r,labelId||inFooter)){
       s.targets.add(new Target(value,r,null,0,footer));s.fallback++;decision(s,id,cls,r,"邊界備援");
      }else decision(s,id,cls,r,"字元缺失／備援不符");
     }
    }else if(knownControl||inFooter&&labelClass)decision(s,id,cls,r,value.isEmpty()?"未提供文字":"文字非合格系統標籤");
   }else if(knownControl&&!head)decision(s,id,cls,r,"僅容器／超出文字範圍");
   if(head&&prefs.getInt(ICON+"mode",0)!=0&&!inFooter){
    int kind=knownIcon(id,null);s.iconCandidates++;
    // A SystemUI header button often exposes its touch target instead of the
    // ink bounds. Keep the painted icon centered and capped at 24dp.
    if(kind>0&&r.width()>=dp(12)&&r.height()>=dp(12)&&r.width()<=dp(80)&&r.height()<=dp(80)&&Math.abs(r.width()-r.height())<=dp(24)){
     int d=Math.min(dp(32),Math.min(r.width(),r.height()));
     Rect ink=new Rect(r.centerX()-d/2,r.centerY()-d/2,r.centerX()+(d+1)/2,r.centerY()+(d+1)/2);
     s.targets.add(new Target("",ink,null,kind,false));decision(s,id,cls,r,"圖標中心備援");
    }else decision(s,id,cls,r,"圖標範圍不符");
   }
  }else if(visible&&knownControl)decision(s,id,cls,r,"超出視窗／尺寸不符");
  int count=node.getChildCount();for(int i=0;i<count&&s.visited<1600;i++){AccessibilityNodeInfo child=node.getChild(i);if(child!=null)try{scan(child,screen,panel,s,inQuick,inTile,inFooter,locked,depth+1);}finally{child.recycle();}}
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
  boolean locked=keyguard.isKeyguardLocked();ArrayList<Target> targets=new ArrayList<>();LinkedHashSet<String> ids=new LinkedHashSet<>(),decisions=new LinkedHashSet<>();boolean panelSeen=false,quickSeen=false,noticeSeen=false;int skipped=0,visited=0,candidates=0,iconCandidates=0,fallback=0,visible=0,filtered=0,virtualLabels=0;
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
    try{if(!sys(root))continue;scan(root,screen,panel,s,false,false,false,locked,0);}finally{root.recycle();}
    if(s.credential){hide();report="安全畫面：停止顯示";return;}
    if(!s.quick&&!s.notice)continue;
    if(s.quick)resolveVirtual(s);
    panelSeen=true;quickSeen|=s.quick;noticeSeen|=s.notice;skipped+=s.skipped;visited+=s.visited;candidates+=s.candidates;iconCandidates+=s.iconCandidates;fallback+=s.fallback;virtualLabels+=s.virtualLabels;visible+=s.visible;filtered+=s.filtered;ids.addAll(s.ids);decisions.addAll(s.decisions);
    for(Target t:s.targets){if((t.notice&&!s.notice)||(!t.notice&&!s.quick))continue;String prefix=t.notice?NOTICE:t.icon>0?ICON:TEXT;if(prefs.getInt(prefix+"mode",0)==0)continue;boolean duplicate=false;for(Target old:targets)if(old.icon==t.icon&&old.text.equals(t.text)&&Rect.intersects(old.box,t.box)){duplicate=true;break;}if(!duplicate&&targets.size()<48)targets.add(t);}
   }
   if(panelSeen){
    String profile=(Math.min(screen.width(),screen.height())>=dp(600)?"內螢幕":"外螢幕")+"｜"+(locked?"鎖屏":"解鎖")+"｜"+(quickSeen&&noticeSeen?"混合面板":quickSeen?"快速設定":"通知面板");
    String record=profile+"\n有效文字："+targets.stream().filter(t->t.icon==0).count()+"｜有效圖標："+targets.stream().filter(t->t.icon>0).count()+"\n文字候選："+candidates+"｜圖標候選："+iconCandidates+"｜缺少精確座標："+skipped+"｜邊界備援："+fallback+"｜虛擬標籤："+virtualLabels+"\n節點："+visited+"｜可見："+visible+"｜隱私區略過："+filtered+"\n元件 ID："+ids+"\n候選判斷（無文字內容）：\n"+String.join("\n",decisions);
    int score=targets.size()*1000+candidates*10+iconCandidates*10+Math.min(visible,100);
    if(!history.containsKey(profile)||score>=historyScores.get(profile)){
     history.remove(profile);history.put(profile,record);historyScores.put(profile,score);
     while(history.size()>8){String first=history.keySet().iterator().next();history.remove(first);historyScores.remove(first);}
    }
    StringBuilder combined=new StringBuilder("TEST256｜最近掃描（不含通知內容）\n").append(record);
    for(Map.Entry<String,String> entry:history.entrySet())if(!entry.getKey().equals(profile)||!entry.getValue().equals(record))combined.append("\n\n保留較完整紀錄：\n").append(entry.getValue());
    report=combined.toString();
   }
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
    if(t.chars==null){
     p.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));p.setTextAlign(Paint.Align.LEFT);p.setShader(null);p.setTextSize(Math.min(dp(16),box.height()*.78f));Rect ink=new Rect();p.getTextBounds(t.text,0,t.text.length(),ink);
     float sx=Math.min(1.18f,(box.width()-dp(1))/Math.max(1,ink.width()));p.setTextScaleX(sx);float x=box.centerX()-ink.exactCenterX()*sx,baseline=box.centerY()-ink.exactCenterY();style.paint(p,box,now);p.setStyle(Paint.Style.FILL_AND_STROKE);p.setStrokeWidth(dp(.45f));c.drawText(t.text,x,baseline,p);p.setTextScaleX(1);p.setStyle(Paint.Style.FILL);c.restore();continue;
    }
    for(int i=0;i<t.text.length();i++){RectF r=t.chars[i];if(r==null)continue;String glyph=t.text.substring(i,i+1);p.setShader(null);p.setTextSize(r.height()*.83f);Rect ink=new Rect();p.getTextBounds(glyph,0,glyph.length(),ink);if(ink.width()<=0||ink.height()<=0)continue;float sx=Math.min(1.25f,r.width()/ink.width());float x=r.centerX()-ink.exactCenterX()*sx,y=r.centerY()-ink.exactCenterY();style.paint(p,box,now);p.setTextScaleX(sx);p.setStyle(Paint.Style.FILL_AND_STROKE);p.setStrokeWidth(dp(.45f));c.drawText(glyph,x,y,p);p.setTextScaleX(1);p.setStyle(Paint.Style.FILL);}
    c.restore();
   }
   c.restore();p.setShader(null);if(animated&&!targets.isEmpty())postInvalidateDelayed(80);
  }
  private void drawIcon(Canvas c,Target t,Style s,long now){
   RectF r=new RectF(t.box);s.paint(p,r,now);float x=r.centerX(),y=r.centerY(),z=Math.min(r.width(),r.height())*.33f;float stroke=Math.max(1,z*.22f);p.setStrokeWidth(stroke);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);p.setStyle(Paint.Style.STROKE);
   if(t.icon==1){c.save();c.rotate(45,x,y);p.setStyle(Paint.Style.FILL);c.drawRoundRect(x-z*.28f,y-z*.85f,x+z*.28f,y+z*.48f,z*.08f,z*.08f,p);Path tip=new Path();tip.moveTo(x-z*.28f,y+z*.58f);tip.lineTo(x+z*.28f,y+z*.58f);tip.lineTo(x,y+z*.98f);tip.close();c.drawPath(tip,p);c.restore();}
   else if(t.icon==2){c.drawArc(x-z,y-z,x+z,y+z,-48,276,false,p);c.drawLine(x,y-z*1.13f,x,y-z*.12f,p);}
   else{Path gear=new Path();for(int i=0;i<32;i++){double a=(i+.5)*Math.PI/16;float rad=z*((i%4==0||i%4==3)?.79f:1.06f);float xx=x+(float)Math.cos(a)*rad,yy=y+(float)Math.sin(a)*rad;if(i==0)gear.moveTo(xx,yy);else gear.lineTo(xx,yy);}gear.close();gear.addCircle(x,y,z*.39f,Path.Direction.CCW);gear.setFillType(Path.FillType.EVEN_ODD);p.setStyle(Paint.Style.FILL);c.drawPath(gear,p);}
   p.setStyle(Paint.Style.FILL);
  }
 }
}
