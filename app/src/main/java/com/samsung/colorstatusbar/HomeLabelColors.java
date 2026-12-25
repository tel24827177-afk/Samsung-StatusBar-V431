package com.samsung.colorstatusbar;

import android.accessibilityservice.AccessibilityService;
import android.app.KeyguardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.view.accessibility.*;
import java.util.*;

/** TEST322: opt-in, launcher-only visual ink overlay. Never reads widget contents or saves pixels. */
final class HomeLabelColors {
 static final String PREFIX="home_label_",ENABLE=PREFIX+"enabled";
 private static final String LAUNCHER="com.sec.android.app.launcher";
 static volatile String report="TEST322｜尚未啟用";
 private final AccessibilityService service;
 private final SharedPreferences prefs;
 private final Handler h;
 private final WindowManager wm;
 private final KeyguardManager keyguard;
 private final PowerManager power;
 private Layer layer;
 private int serial=0, retries=0;
 private boolean busy=false;
 private long lastCapture=0;
 private String shown="", pending="";
 private final Runnable scanTask=this::scan;
 private final ArrayList<Ink> ink=new ArrayList<>();
 private int lastCandidates=0,lastExact=0,lastRejected=0,lastDrawn=0;
 HomeLabelColors(AccessibilityService s,SharedPreferences p,Handler handler){
  service=s;prefs=p;h=handler;wm=(WindowManager)s.getSystemService(Context.WINDOW_SERVICE);
  keyguard=(KeyguardManager)s.getSystemService(Context.KEYGUARD_SERVICE);
  power=(PowerManager)s.getSystemService(Context.POWER_SERVICE);
 }
 private int dp(float n){return Math.round(n*service.getResources().getDisplayMetrics().density);}
 private boolean allowed(){return Build.VERSION.SDK_INT>=34&&prefs.getBoolean(ENABLE,false)&&keyguard!=null&&!keyguard.isKeyguardLocked()&&power!=null&&power.isInteractive();}
 private static String str(CharSequence s){return s==null?"":s.toString();}
 private static String id(AccessibilityNodeInfo n){String s=str(n.getViewIdResourceName());int i=s.lastIndexOf('/');return (i<0?s:s.substring(i+1)).toLowerCase(Locale.ROOT);}
 private static boolean launcher(AccessibilityNodeInfo n){return n!=null&&LAUNCHER.contentEquals(str(n.getPackageName()));}
 private static boolean widgetTitle(String id){return id.equals("widget_label")||id.equals("widget_title")||id.equals("widget_name")||id.equals("widget_app_name");}
 private static boolean folder(String id,String cls){return id.equals("folder_name")||id.equals("folder_title")||id.equals("folder_icon")||cls.contains("foldericon");}
 private static boolean appIcon(String id,String cls){return id.equals("icon")||id.equals("app_icon")||id.equals("favorite")||id.equals("app_name")||id.equals("icon_label")||id.equals("app_label")||cls.contains("bubbletext")||cls.contains("appiconview");}
 private static boolean explicitLabel(String id){return id.equals("app_name")||id.equals("icon_label")||id.equals("app_label")||id.equals("folder_name")||id.equals("folder_title")||widgetTitle(id);}
 private static boolean drawer(String id,String cls){return id.equals("apps_view")||id.equals("apps_paged_view")||id.equals("all_apps")||id.equals("app_drawer")||id.equals("apps_grid")||cls.contains("allapps")||cls.contains("appdrawer");}
 private static boolean widgetBody(String id,String cls){return !widgetTitle(id)&&(cls.contains("appwidgethostview")||id.equals("app_widget")||id.equals("widget_host")||id.equals("widget_content")||id.equals("widget_container"));}
 private static final class Candidate{
  final Rect box;final String name;final int role;final boolean exact,compact;
  Candidate(Rect b,String n,int r,boolean e,boolean c){box=new Rect(b);name=n;role=r;exact=e;compact=c;}
  String key(){return role+"|"+name+"|"+box.toShortString()+"|"+exact;}
 }
 private static final class Scene{
  int window,rotation,visited,exact;boolean inner;
  final Rect bounds=new Rect(),screen=new Rect();
  final ArrayList<Candidate> labels=new ArrayList<>();
  String identity(){StringBuilder b=new StringBuilder().append(window).append('|').append(rotation).append('|').append(bounds.toShortString()).append('|').append(screen.toShortString());for(Candidate c:labels)b.append('\n').append(c.key());return b.toString();}
 }
 private static final class Ink{
  final Rect box;final Bitmap mask;
  Ink(Rect b,Bitmap m){box=new Rect(b);mask=m;}
 }
 // A foreground launcher root plus the actual focused/active application window is required.
 // Large higher-layer system/application windows (shade, dialogs) suppress the home overlay.
 private Scene current(){
  if(!allowed()||wm==null)return null;
  AccessibilityNodeInfo active=service.getRootInActiveWindow();
  if(active==null)return null;
  int activeId;
  try{if(!launcher(active))return null;activeId=active.getWindowId();}finally{active.recycle();}
  Scene scene=new Scene();scene.screen.set(wm.getCurrentWindowMetrics().getBounds());
  scene.rotation=wm.getDefaultDisplay().getRotation();
  scene.inner=Math.min(scene.screen.width(),scene.screen.height())>=dp(600);
  if(!prefs.getBoolean(PREFIX+(scene.inner?"inner":"outer"),true))return null;
  List<AccessibilityWindowInfo> windows=service.getWindows();if(windows==null)return null;
  AccessibilityWindowInfo home=null;
  for(AccessibilityWindowInfo win:windows)if(win.getId()==activeId&&win.getType()==AccessibilityWindowInfo.TYPE_APPLICATION&&(win.isActive()||win.isFocused())&&win.getDisplayId()==Display.DEFAULT_DISPLAY){home=win;break;}
  if(home==null)return null;
  home.getBoundsInScreen(scene.bounds);scene.window=home.getId();
  if(scene.bounds.isEmpty()||!scene.screen.contains(scene.bounds))return null;
  for(AccessibilityWindowInfo win:windows){
   if(win.getLayer()<=home.getLayer()||win.getType()==AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY||win.getDisplayId()!=Display.DEFAULT_DISPLAY)continue;
   if(win.getType()!=AccessibilityWindowInfo.TYPE_APPLICATION&&win.getType()!=AccessibilityWindowInfo.TYPE_SYSTEM&&win.getType()!=AccessibilityWindowInfo.TYPE_INPUT_METHOD)continue;
   Rect b=new Rect();win.getBoundsInScreen(b);
   if(Rect.intersects(b,scene.bounds)&&(win.isActive()||win.isFocused()||(long)b.width()*b.height()>(long)scene.screen.width()*scene.screen.height()/10))return null;
  }
  AccessibilityNodeInfo root=home.getRoot();if(root==null)return null;
  try{if(!launcher(root))return null;walk(root,scene,false,0);}finally{root.recycle();}
  scene.labels.sort(Comparator.comparingInt((Candidate c)->c.box.top).thenComparingInt(c->c.box.left).thenComparingInt(c->c.role));
  return scene;
 }
 private void walk(AccessibilityNodeInfo n,Scene s,boolean inDrawer,int depth){
  if(n==null||depth>24||s.visited++>=700||s.labels.size()>=96||!n.isVisibleToUser()||!launcher(n))return;
  String id=id(n),cls=str(n.getClassName()).toLowerCase(Locale.ROOT);
  boolean apps=inDrawer||drawer(id,cls);
  if(widgetBody(id,cls))return; // do not descend into hosted widget content
  int role=widgetTitle(id)?3:folder(id,cls)?2:appIcon(id,cls)?(apps?1:0):-1;
  if(role>=0&&!n.isEditable()&&prefs.getBoolean(PREFIX+new String[]{"icons","drawer","folders","widgets"}[role],true)){
   String value=str(n.getText()).trim();
   // Content descriptions are accepted only for recognized icon views; never for widget bodies.
   if(value.isEmpty()&&role!=3&&!explicitLabel(id))value=str(n.getContentDescription()).trim();
   Rect node=new Rect();n.getBoundsInScreen(node);
   if(!value.isEmpty()&&value.length()<=50&&!value.contains("\n")&&node.width()>=dp(10)&&node.width()<=dp(240)&&node.height()>=dp(8)&&node.height()<=dp(180)&&s.bounds.contains(node)&&s.screen.contains(node)){
    Rect chars=characters(n,value,node);
    boolean exact=chars!=null,compact=explicitLabel(id)&&node.height()<=dp(36);
    Rect b=exact?chars:compact?new Rect(node):null;
    // When icon accessibility bounds include the icon, inspect only its lower label strip.
    if(b==null&&role!=3&&node.height()>=dp(42)&&node.height()<=dp(150))b=new Rect(node.left,node.bottom-dp(26),node.right,node.bottom);
    if(b!=null&&b.height()>=dp(7)&&b.height()<=dp(40)&&b.width()<=dp(240)&&b.width()*b.height()<=90000){
     final Rect target=b;
     boolean overlap=s.labels.stream().anyMatch(c->Rect.intersects(c.box,target));
     if(!overlap){s.labels.add(new Candidate(b,value,role,exact,compact));if(exact)s.exact++;}
    }
   }
  }
  for(int i=0;i<n.getChildCount()&&s.visited<700&&s.labels.size()<96;i++){AccessibilityNodeInfo child=n.getChild(i);if(child==null)continue;try{walk(child,s,apps,depth+1);}finally{child.recycle();}}
 }
 private Rect characters(AccessibilityNodeInfo n,String value,Rect node){
  if(!value.equals(str(n.getText())))return null;
  String k=AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_KEY;
  try{
   Bundle b=new Bundle();b.putInt(AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_ARG_START_INDEX,0);b.putInt(AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_ARG_LENGTH,value.length());
   if(!n.refreshWithExtraData(k,b))return null;
   Parcelable[] arr=n.getExtras().getParcelableArray(k);if(arr==null||arr.length!=value.length())return null;
   Rect union=new Rect();int count=0;
   for(int i=0;i<arr.length;i++){
    if(Character.isWhitespace(value.charAt(i)))continue;
    if(!(arr[i] instanceof RectF))return null;
    Rect q=new Rect();((RectF)arr[i]).roundOut(q);
    if(q.isEmpty()||!node.contains(q)||q.height()>dp(34))return null;
    if(count++==0)union.set(q);else union.union(q);
   }
   if(count==0||union.height()>dp(38))return null;
   union.inset(-dp(1),-dp(1));if(!union.intersect(node))return null;return union;
  }catch(Exception ex){return null;}
 }
 void event(AccessibilityEvent e){
  if(!prefs.getBoolean(ENABLE,false))return;
  int type=e.getEventType();String pkg=str(e.getPackageName());
  if(type==AccessibilityEvent.TYPE_VIEW_SCROLLED&&LAUNCHER.equals(pkg)){hide();refresh();}
  else if(type==AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED||type==AccessibilityEvent.TYPE_WINDOWS_CHANGED){
   AccessibilityNodeInfo root=service.getRootInActiveWindow();boolean home=false;try{home=launcher(root);}finally{if(root!=null)root.recycle();}
   if(!home){hide();return;}
   if(type==AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED)hide();
   refresh();
  }else if(type==AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED&&LAUNCHER.equals(pkg))refresh();
 }
 void refresh(){h.removeCallbacks(scanTask);if(!allowed()){hide();return;}h.postDelayed(scanTask,220);}
 void geometryChanged(){hide();refresh();}
 void preferenceChanged(){hide();refresh();}
 void colorChanged(){if(layer!=null)layer.invalidate();}
 void hide(){h.removeCallbacks(scanTask);serial++;busy=false;pending="";shown="";retries=0;removeLayer();}
 private void removeLayer(){if(layer!=null){try{wm.removeViewImmediate(layer);}catch(Exception ignored){}layer=null;}for(Ink i:ink)i.mask.recycle();ink.clear();}
 private void scan(){
  Scene scene;
  try{scene=current();}catch(Exception ex){hide();return;}
  if(scene==null){hide();return;}
  String identity=scene.identity();
  if(identity.equals(shown))return;
  if(busy&&identity.equals(pending))return;
  if(!identity.equals(pending)){serial++;busy=false;pending=identity;retries=0;}
  removeLayer();shown="";
  lastCandidates=scene.labels.size();lastExact=scene.exact;
  if(scene.labels.isEmpty()){shown=identity;updateReport(scene,0,0,"未找到可驗證的名稱位置");return;}
  long now=SystemClock.uptimeMillis();
  if(now-lastCapture<650){h.removeCallbacks(scanTask);h.postDelayed(scanTask,650-(now-lastCapture));return;}
  if(retries>=3){updateReport(scene,0,0,"取樣暫停，等下一次頁面變更");return;}
  lastCapture=now;retries++;busy=true;final int token=++serial;
  h.postDelayed(()->{if(serial==token&&busy){busy=false;refresh();}},1600);
  try{service.takeScreenshotOfWindow(scene.window,service.getMainExecutor(),new AccessibilityService.TakeScreenshotCallback(){
   @Override public void onFailure(int code){if(serial==token){busy=false;updateReport(scene,0,0,"原廠輪廓暫不可用 "+code);if(retries<3){h.removeCallbacks(scanTask);h.postDelayed(scanTask,750);}}}
   @Override public void onSuccess(AccessibilityService.ScreenshotResult result){
    android.hardware.HardwareBuffer buffer=result.getHardwareBuffer();Bitmap hw=null;ArrayList<Ink> found=new ArrayList<>();
    try{
     if(serial!=token||!busy||!allowed())return;
     Scene fresh=current();if(fresh==null||!identity.equals(fresh.identity())){refresh();return;}
     hw=Bitmap.wrapHardwareBuffer(buffer,result.getColorSpace());
     if(hw==null||hw.getWidth()!=scene.bounds.width()||hw.getHeight()!=scene.bounds.height()){updateReport(scene,0,0,"視窗尺寸不符");return;}
     int rejected=0;
     for(Candidate c:scene.labels){
      Rect b=new Rect(c.box);b.offset(-scene.bounds.left,-scene.bounds.top);
      if(b.left<0||b.top<0||b.right>hw.getWidth()||b.bottom>hw.getHeight())continue;
      int[] px=new int[b.width()*b.height()];Bitmap region=null,local=null;
      try{region=Bitmap.createBitmap(hw,b.left,b.top,b.width(),b.height());local=region.copy(Bitmap.Config.ARGB_8888,false);if(local==null)continue;local.getPixels(px,0,b.width(),0,0,b.width(),b.height());}
      finally{if(local!=null&&local!=region)local.recycle();if(region!=null&&region!=hw)region.recycle();}
      Paint measure=new Paint(Paint.ANTI_ALIAS_FLAG);measure.setTypeface(Typeface.create("sans-serif",Typeface.NORMAL));measure.setTextSize(dp(13));
      float expected=measure.measureText(c.name);
      int[] mask=labelInk322(px,b.width(),b.height(),dp(5),dp(24),dp(9),expected,c.exact);
      if(mask==null){rejected++;continue;}
      found.add(new Ink(c.box,Bitmap.createBitmap(mask,b.width(),b.height(),Bitmap.Config.ARGB_8888)));
     }
     if(serial!=token||!allowed())return;
     Scene finalScene=current();if(finalScene==null||!identity.equals(finalScene.identity())){refresh();return;}
     removeLayer();ink.addAll(found);found.clear();shown=identity;retries=0;
     if(!ink.isEmpty())attach();
     updateReport(scene,ink.size(),rejected,"僅本機文字透明輪廓");
    }catch(Exception ex){if(serial==token)updateReport(scene,0,0,"輪廓辨識中止");}
    finally{for(Ink i:found)i.mask.recycle();if(hw!=null)hw.recycle();buffer.close();if(serial==token)busy=false;}
   }
  });}catch(Exception ex){busy=false;updateReport(scene,0,0,"原廠取樣不可用");}
 }
 // Keep only near-white native foreground pixels. Reject broad/edge-touching or implausible
 // shapes on live wallpaper. No background fill, simulated glyph or guessed fixed screen location.
 static int[] labelInk322(int[] px,int w,int h,int minH,int maxH,int centerTolerance,float expected,boolean exact){
  if(w<3||h<3||px.length!=w*h)return null;
  int[] mask=new int[px.length];int minX=w,minY=h,maxX=-1,maxY=-1,n=0,edge=0;
  for(int y=0;y<h;y++)for(int x=0;x<w;x++){
   int v=px[y*w+x],a=v>>>24,r=(v>>>16)&255,g=(v>>>8)&255,b=v&255;
   int low=Math.min(r,Math.min(g,b)),high=Math.max(r,Math.max(g,b));
   if(a<180||low<210||high-low>28)continue;
   int alpha=low>=245?255:Math.min(255,90+(low-210)*5);
   mask[y*w+x]=(alpha<<24)|0xffffff;n++;minX=Math.min(minX,x);maxX=Math.max(maxX,x);minY=Math.min(minY,y);maxY=Math.max(maxY,y);
   if(x==0||y==0||x==w-1||y==h-1)edge++;
  }
  int iw=maxX-minX+1,ih=maxY-minY+1;
  if(n<8||ih<minH||ih>maxH||iw<3||n>px.length*.45f||n>iw*ih*.82f||edge>Math.max(2,n/20))return null;
  if(!exact&&(Math.abs((minX+maxX+1)/2f-w/2f)>centerTolerance||iw<Math.min(w*.5f,expected*.52f)||iw>expected*1.6f+centerTolerance||minY<1||maxY>=h-1))return null;
  return mask;
 }
 private PanelLiveColors.Style style(){
  if(prefs.getBoolean(PREFIX+"follow",true)){
   PanelLiveColors.Style n=new PanelLiveColors.Style(prefs,PanelLiveColors.NOTICE);if(n.mode!=0)return n;
   PanelLiveColors.Style t=new PanelLiveColors.Style(prefs,PanelLiveColors.TEXT);if(t.mode!=0)return t;
  }
  return new PanelLiveColors.Style(prefs,PREFIX);
 }
 private void attach(){
  if(!allowed()||ink.isEmpty())return;
  WindowManager.LayoutParams lp=new WindowManager.LayoutParams(WindowManager.LayoutParams.MATCH_PARENT,WindowManager.LayoutParams.MATCH_PARENT,WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
   WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE|WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL|WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN|WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,PixelFormat.TRANSLUCENT);
  lp.gravity=Gravity.TOP|Gravity.LEFT;lp.setFitInsetsTypes(0);lp.layoutInDisplayCutoutMode=WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
  try{layer=new Layer();layer.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);wm.addView(layer,lp);}catch(Exception ex){removeLayer();}
 }
 private void updateReport(Scene s,int drawn,int rejected,String status){
  lastDrawn=drawn;lastRejected=rejected;report="TEST322｜主畫面字體七彩\n"+(s.inner?"內螢幕":"外螢幕")+"｜方向 "+(s.rotation*90)+"°｜候選 "+lastCandidates+"｜精細座標 "+lastExact+"｜成功 "+drawn+"｜拒絕 "+rejected+"\n"+status+"\n僅三星主畫面／解鎖／原廠透明輪廓，不儲存畫面、不記錄名稱。";
 }
 private final class Layer extends View{
  private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
  Layer(){super(service);}
  @Override protected void onDraw(Canvas c){
   if(!allowed())return;
   PanelLiveColors.Style style=style();if(style.mode==0||style.opacity==0)return;
   int[] loc=new int[2];getLocationOnScreen(loc);c.save();c.translate(-loc[0],-loc[1]);
   long now=SystemClock.uptimeMillis();
   for(Ink i:ink){RectF b=new RectF(i.box);int save=c.saveLayer(b,null);p.setShader(null);p.setColor(Color.WHITE);p.setAlpha(255);p.setXfermode(null);c.drawBitmap(i.mask,null,b,p);style.paint(p,b,now);p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_IN));c.drawRect(b,p);p.setXfermode(null);c.restoreToCount(save);}
   c.restore();if(style.animated())postInvalidateDelayed(42);
  }
 }
}
