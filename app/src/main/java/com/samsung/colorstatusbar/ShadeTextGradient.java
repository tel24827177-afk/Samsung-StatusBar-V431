package com.samsung.colorstatusbar;

import android.accessibilityservice.AccessibilityService;
import android.app.KeyguardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.*;
import android.os.*;
import android.text.format.DateFormat;
import android.view.*;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import java.util.*;

/**
 * Opt-in experiment: only redraw known, non-sensitive SystemUI header labels.
 * No notification messages or titles are read. Optional unlocked window sampling
 * processes only allowlisted clock/date rectangles, without saving images or
 * actions. All windows are non-touchable. Locked headers require explicit opt-in. Only allowlisted header text is used.
 */
final class ShadeTextGradient {
 static final String ENABLE="shade_text_experiment";
 static final String QUICK="fx_shade_quick_", NOTIFY="fx_shade_notify_";
 static volatile String report="尚未測試下拉面板";
 private final AccessibilityService service;
 private final SharedPreferences prefs;
 private final WindowManager wm;
 private final KeyguardManager keyguard;
 private final PowerManager power;
 private final Handler handler=new Handler(Looper.getMainLooper());
 private final ArrayList<Label> views=new ArrayList<>();
 private boolean closed,scheduled,pixelBusy;
 private int pixelSerial,lastReset;
 private long lastPixelRequest;
 private String pixelReport="未啟用像素辨識";
 private final LinkedHashMap<String,Ink> inkCache=new LinkedHashMap<>();
 private final HashMap<String,Long> pixelAttempts=new HashMap<>();
 private void schedule(long delay){if(!scheduled&&!closed){scheduled=true;handler.postDelayed(checkTask,delay);}}
 private final Runnable checkTask=this::check;
 ShadeTextGradient(AccessibilityService service,SharedPreferences prefs){
  this.service=service;this.prefs=prefs;wm=service.getSystemService(WindowManager.class);
  keyguard=service.getSystemService(KeyguardManager.class);power=service.getSystemService(PowerManager.class);
 }
 void refresh(){if(closed)return;if(!prefs.getBoolean(ENABLE,false)){hide();return;}schedule(80);}
 void hide(){handler.removeCallbacks(checkTask);scheduled=false;pixelSerial++;pixelBusy=false;clear();}
 void close(){closed=true;hide();}
 private int dp(float n){return Math.round(n*service.getResources().getDisplayMetrics().density);}
 private boolean locked(){return keyguard==null||keyguard.isKeyguardLocked();}
 private boolean allowed(){return !closed&&prefs.getBoolean(ENABLE,false)&&wm!=null&&power!=null&&power.isInteractive()&&keyguard!=null&&(!locked()||prefs.getBoolean("shade_text_lock_quick",false)||prefs.getBoolean("shade_text_lock_inner_notice",false));}
 private static boolean sys(AccessibilityNodeInfo n){return n!=null&&"com.android.systemui".contentEquals(n.getPackageName()==null?"":n.getPackageName());}
 private static String id(AccessibilityNodeInfo n){String s=n.getViewIdResourceName();return s!=null&&s.startsWith("com.android.systemui:id/")?s.substring(s.lastIndexOf('/')+1):"";}
 private static boolean one(String s,String... names){for(String n:names)if(n.equals(s))return true;return false;}
 private static final class Target {
  final int kind;final Rect box;boolean quick,inner;String nativeLabel="";RectF glyphBox;int windowId=-1;Rect windowBox;
  Target(int kind,Rect box){this.kind=kind;this.box=new Rect(box);}
 }
 private static final class Scan {
  final ArrayList<Target> targets=new ArrayList<>();
  final ArrayList<Rect> quickMarkers=new ArrayList<>(),noticeMarkers=new ArrayList<>();
  final LinkedHashSet<String> ids=new LinkedHashSet<>();
  int visited;
  boolean credential;
 }
 private void scan(AccessibilityNodeInfo n,Rect panel,Rect screen,Scan result,int depth){
  if(n==null||!sys(n)||depth>22||result.visited++>=260)return;
  String id=id(n);
  // Skip notification row subtrees. Never call getText/contentDescription.
  if(one(id,"expandable_notification_row","notification_row","notification_content","notification_template","notification_children_container","notification_main_column"))return;
  Rect r=new Rect();n.getBoundsInScreen(r);
  if(n.isVisibleToUser()&&Rect.intersects(r,panel)){
   String clsName=String.valueOf(n.getClassName()).toLowerCase(Locale.ROOT);
   if(n.isPassword()||id.contains("bouncer")||id.contains("pin_entry")||id.contains("password_entry")||id.contains("keyguard_security")||id.contains("security_container")||id.contains("lock_pattern")||clsName.contains("bouncer")||clsName.contains("keyguardpin")||clsName.contains("keyguardpassword")||clsName.contains("lockpatternview"))result.credential=true;
   if(one(id,"qs_panel","quick_qs_panel","quick_settings_panel","qs_container","qs_container_impl","qs_header","quick_status_bar_header","sec_qs_panel","qs_paged_tile_layout","quick_settings_container","qs_tile_layout","sec_quick_qs_panel","qs_tile_page")&&r.width()>=dp(60))result.quickMarkers.add(new Rect(r));
   if(one(id,"notification_stack_scroller","notification_list","notification_container","notification_stack_scroll_layout","notification_stack_scroller_container","notification_list_container","notification_content_container","notification_scroll_view","notification_panel_view","empty_shade_view","no_notifications","empty_shade_text","no_notifications_text","notification_settings_text","notification_settings_button","notification_setting_text","manage_notifications","manage_notification","notification_settings")&&r.width()>=dp(20))result.noticeMarkers.add(new Rect(r));
   CharSequence cls=n.getClassName();String cl=cls==null?"":cls.toString();
   boolean text=cl.endsWith("TextView")||cl.endsWith("TextClock")||cl.endsWith("Button");
   boolean header=r.top>=Math.max(panel.top,screen.top+dp(28))&&r.top<=panel.top+dp(180);
   if(!id.isEmpty()&&result.ids.size()<40&&(id.contains("clock")||id.contains("date")||id.contains("header")||id.contains("notification")||id.contains("shade")||id.startsWith("qs_")))result.ids.add(id);
   int kind=-1;
   if(text&&header&&one(id,"clock","qs_clock","header_clock","qs_header_clock","shade_header_clock","notification_panel_clock","clock_text","date_time_clock","notification_clock","notification_header_clock","notification_shade_clock","notification_panel_header_clock"))kind=0;
   if(text&&header&&one(id,"date","qs_date","header_date","qs_header_date","shade_header_date","date_view","date_text","date_time_date","notification_date","notification_header_date","notification_shade_date","notification_panel_header_date"))kind=1;
   if(text&&one(id,"no_notifications","empty_shade_text","no_notifications_text"))kind=2;
   if(text&&one(id,"notification_settings_text","notification_settings_button","notification_setting_text","manage_notifications","manage_notification"))kind=3;
   if(kind>=0&&r.width()>=dp(12)&&r.height()>=dp(10)&&r.height()<=dp(72)&&r.width()<=Math.min(panel.width(),dp(300))&&panel.contains(r)&&screen.contains(r)){
    boolean duplicate=false;for(Target t:result.targets)if(t.kind==kind&&Rect.intersects(t.box,r))duplicate=true;
    if(!duplicate&&result.targets.size()<12){
     Target t=new Target(kind,r);
     // Only the already allowlisted SystemUI time/date label itself. Never
     // read notification rows, messages, settings buttons or credentials.
     if(kind<=1&&!result.credential){
      CharSequence value=n.getText();
      if(value!=null&&value.length()<=32){
       String candidate=value.toString().trim().replace("\u200e","").replace("\u200f","");
       if(kind==0&&candidate.matches("[0-9]{1,2}[:：][0-9]{2}"))t.nativeLabel=candidate;
       else if(kind==1&&candidate.matches("[0-9]{1,2}月[0-9]{1,2}日[ \\u00A0]*(星期|週|周)?[一二三四五六日天]?"))t.nativeLabel=candidate;
       boolean innerDisplay=Math.min(screen.width(),screen.height())>=dp(600);
       if(!t.nativeLabel.isEmpty()&&prefs.getBoolean("shade_text_auto_"+(innerDisplay?"inner":"outer"),false))
        t.glyphBox=characterBounds(n,r,t.nativeLabel,value);
      }
     }
     result.targets.add(t);
    }
   }
  }
  for(int i=0;i<n.getChildCount()&&result.visited<260;i++){
   AccessibilityNodeInfo child=n.getChild(i);
   if(child!=null)try{scan(child,panel,screen,result,depth+1);}finally{child.recycle();}
  }
 }
 private static final class GlyphSample {
  final long at=SystemClock.uptimeMillis();final RectF bounds;
  GlyphSample(RectF r){bounds=r==null?null:new RectF(r);}
 }
 private final LinkedHashMap<String,GlyphSample> glyphCache=new LinkedHashMap<>();
 // Android's optional per-character layout geometry, not a screen capture.
 // Only known time/date nodes with validated text reach this method.
 private RectF characterBounds(AccessibilityNodeInfo n,Rect nodeBounds,String label,CharSequence raw){
  if(Build.VERSION.SDK_INT<26||n.isPassword()||raw==null||!label.contentEquals(raw)||label.length()<3||label.length()>32)return null;
  String key=id(n)+":"+nodeBounds.toShortString()+":"+label;
  GlyphSample cached=glyphCache.get(key);
  if(cached!=null&&SystemClock.uptimeMillis()-cached.at<1800)return cached.bounds==null?null:new RectF(cached.bounds);
  RectF result=null;
  try{
   String extra=AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_KEY;
   List<String> available=n.getAvailableExtraData();
   if(available!=null&&available.contains(extra)){
    Bundle args=new Bundle();
    args.putInt(AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_ARG_START_INDEX,0);
    args.putInt(AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_ARG_LENGTH,label.length());
    if(n.refreshWithExtraData(extra,args)){
     Parcelable[] boxes=n.getExtras().getParcelableArray(extra);
     if(boxes!=null&&boxes.length==label.length()){
      RectF union=new RectF();int count=0;
      for(int i=0;i<boxes.length;i++){
       if(Character.isWhitespace(label.charAt(i)))continue;
       if(!(boxes[i] instanceof RectF)){count=-100;break;}
       RectF r=(RectF)boxes[i];
       if(r.isEmpty()||!new RectF(nodeBounds).contains(r)){count=-100;break;}
       union.union(r);count++;
      }
      if(count>=3&&union.width()>0&&union.height()>0&&union.height()<=nodeBounds.height())result=union;
     }
    }
   }
  }catch(RuntimeException ignored){}
  if(glyphCache.size()>=32)glyphCache.clear();
  glyphCache.put(key,new GlyphSample(result));
  return result==null?null:new RectF(result);
 }
 private boolean nearby(ArrayList<Rect> markers,Target t){for(Rect r:markers)if(t.box.centerX()>=r.left&&t.box.centerX()<r.right)return true;return false;}
 private void check(){
  scheduled=false;
  if(!allowed()){clear();return;}
  boolean activePanel=false;
  try{
   Rect screen;
   if(Build.VERSION.SDK_INT>=30)screen=new Rect(wm.getCurrentWindowMetrics().getBounds());
   else{android.util.DisplayMetrics dm=service.getResources().getDisplayMetrics();screen=new Rect(0,0,dm.widthPixels,dm.heightPixels);}
   ArrayList<Target> selected=new ArrayList<>();
   LinkedHashSet<String> ids=new LinkedHashSet<>();
   int q=0,n=0;boolean credential=false;boolean lockedNow=locked();
   // Only inspect the active, top-level SystemUI panel; never another app.
   List<AccessibilityWindowInfo> windows=service.getWindows();
   int activeOther=Integer.MIN_VALUE;
   for(AccessibilityWindowInfo win:windows){
    if(!(win.isActive()||win.isFocused())||win.getType()==AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY)continue;
    AccessibilityNodeInfo node=win.getRoot();if(node!=null)try{if(!sys(node))activeOther=Math.max(activeOther,win.getLayer());}finally{node.recycle();}
   }
   for(AccessibilityWindowInfo win:windows){
    if(win.getType()!=AccessibilityWindowInfo.TYPE_SYSTEM&&win.getType()!=AccessibilityWindowInfo.TYPE_APPLICATION)continue;
    boolean focused=win.isActive()||win.isFocused();
    if(win.getLayer()<activeOther||(!focused&&!lockedNow))continue;
    Rect panel=new Rect();win.getBoundsInScreen(panel);
    if(panel.top>screen.top+dp(96)||panel.width()<screen.width()*.30f||panel.height()<dp(160)||!screen.contains(panel))continue;
    AccessibilityNodeInfo node=win.getRoot();if(node==null)continue;
    Scan result=new Scan();
    try{if(!sys(node))continue;scan(node,panel,screen,result,0);}finally{node.recycle();}
    if(result.credential){credential=true;continue;}
    boolean inner=Math.min(screen.width(),screen.height())>=dp(600);
    if(!focused&&!(lockedNow&&inner&&prefs.getBoolean("shade_text_lock_inner_notice",false)&&!result.noticeMarkers.isEmpty()))continue;
    if(result.quickMarkers.isEmpty()&&result.noticeMarkers.isEmpty()&&result.targets.isEmpty())continue;
    activePanel=true;ids.addAll(result.ids);
    for(Target t:result.targets){
     boolean quick=nearby(result.quickMarkers,t),notice=nearby(result.noticeMarkers,t);
     t.inner=inner;t.windowId=win.getId();t.windowBox=new Rect(panel);
     if(t.kind>=2){if(!notice||lockedNow)continue;t.quick=false;}
     else if(inner&&t.box.centerX()<screen.centerX()&&notice)t.quick=false;
     else if(quick&&!notice)t.quick=true;
     else if(notice&&!quick)t.quick=false;
     else if(quick&&notice&&inner)t.quick=t.box.centerX()>screen.centerX();
     else if(quick&&notice)t.quick=true;
     else continue;
     // On keyguard draw only verified header labels, never notification
     // contents, buttons, or credential surfaces.
     if(lockedNow){
      if(t.kind>=2)continue;
      if(t.quick&&(!quick||!prefs.getBoolean("shade_text_lock_quick",false)))continue;
      if(!t.quick&&(!inner||!notice||!prefs.getBoolean("shade_text_lock_inner_notice",false)))continue;
     }
     if(t.quick)q++;else n++;
     if(selected.size()<8)selected.add(t);
    }
   }
   if(credential){clear();report="驗證畫面：已隱藏實驗圖層";return;}
   RainbowGradient quick=new RainbowGradient(prefs,QUICK);
   RainbowGradient notice=prefs.getInt(NOTIFY+"mode",0)==4?quick:new RainbowGradient(prefs,NOTIFY);
   ArrayList<Target> render=new ArrayList<>();
   for(Target t:selected)if((t.quick?quick:notice).enabled())render.add(t);
   int reset=prefs.getInt("shade_text_pixel_reset",0);
   if(reset!=lastReset){lastReset=reset;pixelSerial++;pixelBusy=false;inkCache.clear();pixelAttempts.clear();glyphCache.clear();pixelReport="等待重新辨識";}
   reconcile(render,quick,notice);
   if(!lockedNow)requestPixel(render);else pixelReport="鎖屏：使用字元定位或同字元已驗證的記憶體像素";
   int autoCount=0;for(Target t:render)if(t.glyphBox!=null)autoCount++;
   if(activePanel)report="自動文字定位："+autoCount+"/"+render.size()+"（未取得字元座標時沿用手動）\n"+(lockedNow?"鎖屏":"已解鎖")+"｜快速設定標籤："+q+"｜通知標籤："+n+"｜繪製圖層："+views.size()+"\n系統資源名稱："+(ids.isEmpty()?"未提供":ids.toString())+"\n像素定位："+pixelReport+"\n只處理時間日期；視窗取樣不儲存、不上傳。";
   if(activePanel)schedule(350);
  }catch(RuntimeException ex){clear();report="面板辨識失敗："+ex.getClass().getSimpleName();}
 }
 private void reconcile(ArrayList<Target> targets,RainbowGradient quick,RainbowGradient notice){
  boolean same=targets.size()==views.size();
  if(same)for(int i=0;i<targets.size();i++){Target t=targets.get(i);Label l=views.get(i);if(t.kind!=l.kind||t.quick!=l.quick||t.inner!=l.inner||!t.box.equals(l.box)){same=false;break;}}
  if(!same)clear();
  if(!same){
   for(Target t:targets){
    Label l=new Label(service,t);l.spec=t.quick?quick:notice;
    WindowManager.LayoutParams lp=new WindowManager.LayoutParams(t.box.width(),t.box.height(),WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
     WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE|WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL|WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN|WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,PixelFormat.TRANSLUCENT);
    if(Build.VERSION.SDK_INT>=30)lp.setFitInsetsTypes(0);
    lp.gravity=Gravity.TOP|Gravity.LEFT;lp.x=t.box.left;lp.y=t.box.top;lp.setTitle("Rainbow panel label");
    l.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
    try{wm.addView(l,lp);views.add(l);}catch(RuntimeException ignored){}
   }
  }else for(int i=0;i<views.size();i++){Label l=views.get(i);l.spec=l.quick?quick:notice;l.nativeLabel=targets.get(i).nativeLabel;l.glyphBox=targets.get(i).glyphBox;l.windowId=targets.get(i).windowId;l.invalidate();}
 }

 private String profile(boolean inner,boolean quick,int kind){
  return "shade_text_"+(inner?"inner_":"outer_")+(quick?"quick_":"notice_")+(kind==0?"clock_":"date_");
 }
 private String inkKey(boolean inner,boolean quick,int kind,Rect box,String value){
  return (inner?"i":"o")+(quick?"q":"n")+":"+kind+":"+box.width()+"x"+box.height()+":"+value;
 }
 private boolean pixelEnabled(boolean inner){return prefs.getBoolean("shade_text_pixel_"+(inner?"inner":"outer"),false);}
 // Only an exact native header label and its local mask are held in RAM.
 private static final class Ink {
  final Bitmap mask;final Rect bounds;
  Ink(Bitmap m,Rect b){mask=m;bounds=b;}
 }
 private boolean matching(Target t){
  for(Label v:views)if(v.windowId==t.windowId&&v.kind==t.kind&&v.inner==t.inner&&v.quick==t.quick&&v.box.equals(t.box)&&v.nativeLabel.equals(t.nativeLabel))return true;
  return false;
 }
 private void requestPixel(ArrayList<Target> targets){
  if(Build.VERSION.SDK_INT<34||locked()||!allowed()||pixelBusy)return;
  long now=SystemClock.uptimeMillis();
  if(now-lastPixelRequest<1800)return;
  ArrayList<Target> wanted=new ArrayList<>();int window=-1;
  for(Target t:targets){
   if(t.kind>1||!pixelEnabled(t.inner)||t.nativeLabel.isEmpty()||t.glyphBox==null||t.windowId<0||t.windowBox==null)continue;
   String key=inkKey(t.inner,t.quick,t.kind,t.box,t.nativeLabel);
   if(inkCache.containsKey(key)||now-pixelAttempts.getOrDefault(key,-100000L)<15000)continue;
   if(window<0)window=t.windowId;
   if(t.windowId==window)wanted.add(t);
  }
  if(wanted.isEmpty())return;
  if(pixelAttempts.size()>64)pixelAttempts.clear();
  for(Target t:wanted)pixelAttempts.put(inkKey(t.inner,t.quick,t.kind,t.box,t.nativeLabel),now);
  final int id=window,serial=++pixelSerial;
  pixelBusy=true;lastPixelRequest=now;pixelReport="原廠視窗局部辨識中";
  handler.postDelayed(()->{if(pixelSerial==serial&&pixelBusy){pixelBusy=false;pixelSerial++;pixelReport="像素辨識逾時，沿用字元定位";}},1500);
  try{
   service.takeScreenshotOfWindow(id,service.getMainExecutor(),new AccessibilityService.TakeScreenshotCallback(){
    @Override public void onFailure(int code){if(serial==pixelSerial){pixelBusy=false;pixelReport="像素辨識不可用（"+code+"），沿用字元定位";}}
    @Override public void onSuccess(AccessibilityService.ScreenshotResult result){
     android.hardware.HardwareBuffer buffer=result.getHardwareBuffer();Bitmap hw=null,copy=null;
     try{
      if(serial!=pixelSerial||!pixelBusy||!allowed()||locked())return;
      Rect bounds=wanted.get(0).windowBox;
      // Recheck the original window is still present and has the same geometry.
      boolean valid=false;
      for(AccessibilityWindowInfo win:service.getWindows()){
       if(win.getId()!=id)continue;
       Rect fresh=new Rect();win.getBoundsInScreen(fresh);
       if(!fresh.equals(bounds)||!(win.isActive()||win.isFocused()))continue;
       AccessibilityNodeInfo node=win.getRoot();
       if(node!=null)try{valid=sys(node);}finally{node.recycle();}
      }
      if(!valid)return;
      hw=Bitmap.wrapHardwareBuffer(buffer,result.getColorSpace());
      if(hw==null||hw.getWidth()!=bounds.width()||hw.getHeight()!=bounds.height())return;
      copy=hw.copy(Bitmap.Config.ARGB_8888,false);if(copy==null)return;
      int count=0;
      for(Target t:wanted){
       if(!matching(t)||!pixelEnabled(t.inner)||locked())continue;
       Rect r=new Rect(t.box);r.offset(-bounds.left,-bounds.top);
       if(r.left<0||r.top<0||r.right>copy.getWidth()||r.bottom>copy.getHeight()||r.width()*r.height()>200000)continue;
       int[] px=new int[r.width()*r.height()];
       copy.getPixels(px,0,r.width(),r.left,r.top,r.width(),r.height());
       Ink ink=makeInk(px,r.width(),r.height(),t);
       if(ink!=null){
        if(inkCache.size()>=24)inkCache.clear();
        inkCache.put(inkKey(t.inner,t.quick,t.kind,t.box,t.nativeLabel),ink);count++;
       }
      }
      pixelReport=count+"/"+wanted.size()+" 個像素輪廓成功（低信心時沿用字元定位）";
      for(Label v:views)v.invalidate();
     }catch(RuntimeException|OutOfMemoryError e){pixelReport="像素辨識未完成，沿用字元定位";}
     finally{if(copy!=null)copy.recycle();if(hw!=null)hw.recycle();buffer.close();if(serial==pixelSerial)pixelBusy=false;}
    }
   });
  }catch(RuntimeException e){pixelBusy=false;pixelReport="視窗取樣不可用，沿用字元定位";}
 }
 private Ink makeInk(int[] px,int w,int h,Target t){
  RectF local=new RectF(t.glyphBox);local.offset(-t.box.left,-t.box.top);
  int left=Math.max(0,(int)Math.floor(local.left)-1),right=Math.min(w,(int)Math.ceil(local.right)+1);
  int top=Math.max(0,(int)Math.floor(local.top)-1),bottom=Math.min(h,(int)Math.ceil(local.bottom)+1);
  if(right-left<4||bottom-top<4)return null;
  // Estimate background from perimeter. Reject bright or nonuniform backgrounds
  // instead of guessing; only neutral white foreground is supported this pass.
  int min=255,max=0,count=0,transparent=0;long sum=0;
  for(int y=top;y<bottom;y++)for(int x=left;x<right;x++){
   if(x!=left&&x!=right-1&&y!=top&&y!=bottom-1)continue;
   int p=px[y*w+x],a=p>>>24;
   if(a<24)transparent++;
   int v=Math.max((p>>>16)&255,Math.max((p>>>8)&255,p&255));
   if(a<24)v=0;
   min=Math.min(min,v);max=Math.max(max,v);sum+=v;count++;
  }
  if(count==0)return null;
  boolean alphaBackground=transparent>count*.8f;
  float bg=sum/(float)count;
  if(!alphaBackground&&(bg>155||max-min>65))return null;
  int[] mask=new int[w*h];Rect inkBounds=new Rect(w,h,0,0);int strong=0,nonzero=0;
  for(int y=top;y<bottom;y++)for(int x=left;x<right;x++){
   int p=px[y*w+x],a=p>>>24,r=(p>>>16)&255,g=(p>>>8)&255,b=p&255;
   int hi=Math.max(r,Math.max(g,b)),lo=Math.min(r,Math.min(g,b));
   if(hi-lo>45||hi<160)continue;
   float coverage=alphaBackground?a/255f:(lo-bg)/Math.max(1f,255-bg);
   if(coverage<.30f)continue;
   int opacity=coverage>.50f?255:Math.round(coverage*510);
   mask[y*w+x]=(Math.min(255,opacity)<<24)|0xffffff;
   nonzero++;if(coverage>.75f)strong++;
   inkBounds.left=Math.min(inkBounds.left,x);inkBounds.top=Math.min(inkBounds.top,y);inkBounds.right=Math.max(inkBounds.right,x+1);inkBounds.bottom=Math.max(inkBounds.bottom,y+1);
  }
  int area=(right-left)*(bottom-top);
  if(strong<8||nonzero<area*.025f||nonzero>area*.65f||inkBounds.width()<local.width()*.65f||inkBounds.height()<local.height()*.30f)return null;
  return new Ink(Bitmap.createBitmap(mask,w,h,Bitmap.Config.ARGB_8888),inkBounds);
 }

 private void clear(){for(Label l:views)try{wm.removeViewImmediate(l);}catch(RuntimeException ignored){}views.clear();}
 private final class Label extends View {
  final Rect box;final int kind;final boolean quick,inner;String nativeLabel;RectF glyphBox;int windowId;
  final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);RainbowGradient spec;
  Label(Context c,Target t){super(c);box=new Rect(t.box);kind=t.kind;quick=t.quick;inner=t.inner;nativeLabel=t.nativeLabel;glyphBox=t.glyphBox;windowId=t.windowId;}
  @Override protected void onDraw(Canvas canvas){
   super.onDraw(canvas);
   if(!allowed()||spec==null||!spec.enabled())return;
   if(locked()&&(kind>=2||(quick?!prefs.getBoolean("shade_text_lock_quick",false):!inner||!prefs.getBoolean("shade_text_lock_inner_notice",false))))return;
   String value;
   if(kind==0)value=DateFormat.format(DateFormat.is24HourFormat(getContext())?"HH:mm":"h:mm",new Date()).toString();
   else if(kind==1){Calendar cal=Calendar.getInstance();value=(cal.get(Calendar.MONTH)+1)+"月"+cal.get(Calendar.DAY_OF_MONTH)+"日週"+"日一二三四五六".charAt(cal.get(Calendar.DAY_OF_WEEK)-1);}
   else value=kind==2?"無通知":"通知設定";
   if(kind<=1&&!nativeLabel.isEmpty())value=nativeLabel;
   int w=getWidth(),h=getHeight();if(w<=0||h<=0)return;
   p.setShader(null);p.setStyle(Paint.Style.FILL);
   int opacity=Math.max(0,Math.min(100,prefs.getInt("shade_text_backdrop_opacity",0)));
   if(opacity>0){p.setColor(prefs.getInt("shade_text_backdrop",0xff505050));p.setAlpha(Math.round(opacity*255/100f));canvas.drawRect(0,0,w,h,p);}
   p.setAlpha(255);
   if(kind<=1&&pixelEnabled(inner)&&!nativeLabel.isEmpty()){
    Ink ink=inkCache.get(inkKey(inner,quick,kind,box,nativeLabel));
    if(ink!=null){
     int layer=canvas.saveLayer(0,0,w,h,null);
     p.setShader(null);p.setAlpha(255);canvas.drawBitmap(ink.mask,0,0,p);
     spec.paint(p,Color.WHITE,ink.bounds.left,ink.bounds.top,ink.bounds.width(),ink.bounds.height(),0);
     p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_IN));canvas.drawRect(0,0,w,h,p);p.setXfermode(null);p.setShader(null);canvas.restoreToCount(layer);
     if(isShown()&&getWindowVisibility()==View.VISIBLE)postInvalidateDelayed(spec.animated()?80L:1000L);return;
    }
   }
   p.setTypeface(Typeface.create(kind==0?"sans-serif":"sans-serif-medium",kind==0?Typeface.BOLD:Typeface.NORMAL));p.setTextAlign(Paint.Align.LEFT);
   p.setTextScaleX(1f);
   float factor=prefs.getInt(kind==0?"shade_text_clock_scale":"shade_text_date_scale",kind==0?80:76)/100f;
   p.setTextSize(h*factor);float tw=p.measureText(value);if(tw>w*.99f)p.setTextSize(p.getTextSize()*w*.99f/tw);
   tw=p.measureText(value);float y=h*.5f-(p.ascent()+p.descent())*.5f;
   float x=kind<=1?0:Math.max(0,(w-tw)*.5f);
   if(kind<=1){
    boolean auto=prefs.getBoolean("shade_text_auto_"+(inner?"inner":"outer"),false)&&glyphBox!=null&&!nativeLabel.isEmpty();
    if(auto){
     RectF r=new RectF(glyphBox);r.offset(-box.left,-box.top);
     float currentLine=Math.max(1f,p.descent()-p.ascent());
     p.setTextSize(p.getTextSize()*Math.max(.65f,Math.min(1.5f,r.height()/currentLine)));
     p.setTextScaleX(Math.max(.65f,Math.min(1.5f,r.width()/Math.max(1f,p.measureText(value)))));
     tw=p.measureText(value);x=r.left;y=r.centerY()-(p.ascent()+p.descent())*.5f;
    }
    String prefix="shade_text_"+(inner?"inner_":"outer_")+(kind==0?"clock_":"date_");
    String panelPrefix=profile(inner,quick,kind);
    float stretch=Math.max(70,Math.min(130,prefs.getInt(panelPrefix+"width",prefs.getInt(prefix+"width",100))))/100f;
    p.setTextScaleX(p.getTextScaleX()*stretch);tw=p.measureText(value);
    float room=Math.max(1f,w-Math.max(0f,x));
    if(tw>room*.99f){p.setTextScaleX(p.getTextScaleX()*room*.99f/tw);tw=p.measureText(value);}
    x+=dp(prefs.getInt(panelPrefix+"x",prefs.getInt(prefix+"x",0)));y+=dp(prefs.getInt(panelPrefix+"y",prefs.getInt(prefix+"y",0)));
   }
   spec.paint(p,Color.WHITE,x,y+p.ascent(),tw,p.descent()-p.ascent(),0);
   int commonStroke=prefs.getInt("shade_text_cover_stroke",8);
   int chosenStroke=kind<=1?prefs.getInt(profile(inner,quick,kind)+"stroke",commonStroke):commonStroke;
   float stroke=service.getResources().getDisplayMetrics().density*Math.max(0,Math.min(20,chosenStroke))/10f;
   if(kind<=1&&stroke>0){p.setStrokeJoin(Paint.Join.ROUND);p.setStrokeWidth(stroke);p.setStyle(Paint.Style.FILL_AND_STROKE);}
   canvas.drawText(value,x,y,p);p.setShader(null);p.setStyle(Paint.Style.FILL);p.setTextScaleX(1f);
   if(isShown()&&getWindowVisibility()==View.VISIBLE)postInvalidateDelayed(spec.animated()?80L:1000L);
  }
 }
}