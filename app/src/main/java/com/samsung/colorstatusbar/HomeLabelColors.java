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
 static volatile String report="TEST331｜尚未啟用";
 private final AccessibilityService service;
 private final SharedPreferences prefs;
 private final Handler h;
 private final WindowManager wm;
 private final KeyguardManager keyguard;
 private final PowerManager power;
 private Layer layer;
 private volatile int serial=0;
 private int retries=0;
 private boolean busy=false;
 private long lastCapture=0,lastEvent326=0,lastPublish326=0;
 private int cacheHits326=0,cacheBytes326=0;
 private static final int CACHE_LIMIT326=16*1024*1024;
 private final LinkedHashMap<String,Bitmap> cache326=new LinkedHashMap<>(32,.75f,true);
 private String cacheFrame326="",profile330="";
 private final LinkedHashMap<String,Rect> offsets330=new LinkedHashMap<>(64,.75f,true);
 private int offsetHits330=0,offsetMiss330=0,softPauses330=0,background330=0;
 private long lastScan330=0,workerMs330=0;
 private boolean precise330=true,screenOff331=false,suspended331=false;
 private static final long LOCK_CACHE_TTL331=10*60*1000L;
 private long lockedAt331=-1,wakeAt331=-1,warmUntil331=0,firstSwipe331=-1,wakePublish331=-1,swipePublish331=-1;
 private int lockCacheKB331=0,lockOffsetCount331=0,unlockCount331=0,warmAttempts331=0,expired331=0;
 private final Runnable wakeProbe331=this::wakeProbe331;
 private final Runnable expire331=()->{if(suspended331&&lockedAt331>=0&&SystemClock.elapsedRealtime()-lockedAt331>=LOCK_CACHE_TTL331)expireLocked331();};
 private final java.util.concurrent.ThreadPoolExecutor worker330=new java.util.concurrent.ThreadPoolExecutor(0,1,20,java.util.concurrent.TimeUnit.SECONDS,new java.util.concurrent.ArrayBlockingQueue<Runnable>(1));
 private String shown="", pending="", inkFrame="", lastGeometry="";
 private int kept323=0,replaced323=0,unchanged323=0,scrollClears323=0;
 private int bars324=0,folderChildren324=0,widgetChildren324=0,edgeFallback325=0;
 private String gate324="",focus327="";
 private boolean panelDirty340=false,partialShown340=false;
 private long panelProbeUntil340=0;
 private int partialScenes340=0,panelReject340=0,panelCached340=0;
 private int panelEvents341=0,panelCandidates341=0,panelFallback341=0,motionHidden341=0;
 private long lastUiProbe341=0;
 private boolean settling342=false;
 private static final long MOTION_HOME344=65L,MOTION_DRAWER344=80L,STABLE_HOT344=24L,STABLE_COLD344=48L;
 private static final long LAND_HOME345=100L,LAND_DRAWER345=115L,LAND_HOT345=42L,LAND_COLD345=65L;
 private boolean landscape345=false,unsafeGlyph345=false;
 private Scene panelHome346=null;
 private boolean contentDirty347=false;
 private int samePage351=0,retainedLabels351=0,hardChanges351=0,unconfirmedScroll351=0,unknownFocus351=0;
 private long unknownFocusAt351=-1;
 private int unknownFocusCount351=0;
 private boolean pageGeometrySame351(Scene a,Scene b){
  if(a==null||b==null||a.page348==null||b.page348==null)return false;
  ArrayList<Rect> left=new ArrayList<>(a.page348.cells),right=new ArrayList<>(b.page348.cells);
  if(left.isEmpty()||right.isEmpty())return false;
  return left.size()==right.size()&&new HashSet<>(left).equals(new HashSet<>(right));
 }
 private boolean samePageDelta351(Scene scene){
  Scene old=lastHome343;
  if(old==null||!pageGeometrySame351(old,scene)||!old.profile.equals(scene.profile))return false;
  HashSet<String> before=new HashSet<>();for(Candidate c:old.labels)before.add(c.key());
  int common=0;for(Candidate c:scene.labels)if(before.contains(c.key()))common++;
  boolean keep=LauncherFramePolicy351.retainSamePage(old.frame().equals(scene.frame()),old.drawer343==scene.drawer343,scene.partial340,old.labels.size(),scene.labels.size(),common,false);
  if(keep){samePage351++;retainedLabels351+=common;}
  return keep;
 }
 private boolean retryFocus351(){
  long now=SystemClock.uptimeMillis();
  if(unknownFocusAt351<0)unknownFocusAt351=now;
  if(!LauncherFramePolicy351.retryUnknownFocus(allowed(),now-unknownFocusAt351,unknownFocusCount351))return false;
  unknownFocus351++;unknownFocusCount351++;
  // A transient missing root is not evidence of a new launcher page.
  // Hide all ink until the foreground is verified; preserve only local masks.
  panelDirty340=true;serial++;busy=false;pending="";shown="";
  if(layer!=null){layer.setVisibility(View.INVISIBLE);layer.invalidate();}
  h.removeCallbacks(watch343);h.removeCallbacks(scanTask);
  defer329(120);return true;
 }
 private void clearFocusRetry351(){unknownFocusAt351=-1;unknownFocusCount351=0;}
 private int quietUpdates350=0,actualDraw350=0,actualFrames350=0,repairRounds350=0,repairLabels350=0,repairSuppressed350=0,windowSelf350=0;
 private long repairAt350=0;
 private String repairIdentity350="",lastActual350="";
 private boolean drawComplete350=false;
 private static boolean pageSignal350(String key){
  return key.equals("applist_page_indicator")||key.equals("workspace_page_indicator")||key.equals("page_indicator_container")||key.equals("page_indicator")||key.equals("apps_page_indicator");
 }
 private boolean overlayEvent350(AccessibilityEvent e){
  if(e.getEventType()!=AccessibilityEvent.TYPE_WINDOWS_CHANGED)return false;
  int id=e.getWindowId();if(id<0)return false;
  List<AccessibilityWindowInfo> windows=service.getWindows();if(windows==null)return false;
  for(AccessibilityWindowInfo win:windows)if(win.getId()==id)return win.getType()==AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY;
  return false;
 }
 private void scheduleRepair350(Scene scene,String identity){
  if(scene.partial340||scene.labels.isEmpty()||ink.size()>=scene.labels.size())return;
  if(!identity.equals(repairIdentity350)){repairIdentity350=identity;repairRounds350=0;}
  if(repairRounds350>=2){repairSuppressed350++;return;}
  repairAt350=SystemClock.uptimeMillis()+1800L;
  defer329(1800);
 }
 private void checkRepair350(Scene scene,String identity){
  if(scene.partial340||!identity.equals(repairIdentity350)||repairAt350<=0||SystemClock.uptimeMillis()<repairAt350||repairRounds350>=2)return;
  repairAt350=0;repairRounds350++;repairLabels350+=Math.max(0,scene.labels.size()-ink.size());
  shown="";retries=0;
 }
 private String stablePage348="",movingPage348="",lastPage348="",lastLeft348="",lastRight348="";
 private long movingAt348=0,lastPageCheck348=0,lastFirst348=-1,lastWhole348=-1;
 private int quickChecks348=0,quickMoves348=0,transitionWait348=0,drawerPanel348=0,localCache348=0;
 private int treeFallback349=0,emptyGeometry349=0,emptyBackoff349=0,geometryRecovered349=0;
 private boolean lastGeometryEmpty349=false;
 private static long watchInterval349(boolean partial,boolean drawer,boolean empty){
  return partial?240L:empty?360L:drawer?160L:200L;
 }
 private void collectPageTree349(AccessibilityNodeInfo n,Rect screen,PageCheck348 p,int[] budget,int depth){
  if(n==null||depth>14||budget[0]--<=0||!launcher(n)||!n.isVisibleToUser())return;
  String key=id(n),cls=str(n.getClassName()).toLowerCase(Locale.ROOT);
  if(widgetBody(key,cls))return;
  if((p.drawer&&key.equals("cell_layout"))||(!p.drawer&&(key.equals("wscelllayout")||key.equals("wscelllayoutcontainer")))){
   Rect b=new Rect();n.getBoundsInScreen(b);
   if(b.intersect(screen)&&b.width()>=screen.width()*.04f&&b.height()>=screen.height()*.15f&&!p.cells.contains(b)&&p.cells.size()<4)p.cells.add(b);
  }
  if((p.drawer&&(key.equals("applist_fast_recycler_view")||key.equals("applist_container")))||(!p.drawer&&(key.equals("workspace_fast_recycler_view")||key.equals("workspace_pot_view")||key.equals("home_screen")))){
   Rect b=new Rect();n.getBoundsInScreen(b);
   if(b.intersect(screen)&&b.width()>=screen.width()*.25f&&b.height()>=screen.height()*.15f)p.container349.union(b);
  }
  if(key.equals("icon_container")||key.equals("folder_icon_container")||key.equals("icon")||key.equals("folder_icon_view")){
   Rect b=new Rect();n.getBoundsInScreen(b);
   if(b.intersect(screen)&&!b.isEmpty()&&p.anchors.size()<12&&!p.anchors.contains(b))p.anchors.add(b);
   return;
  }
  for(int i=0;i<Math.min(n.getChildCount(),56)&&budget[0]>0;i++){
   AccessibilityNodeInfo child=n.getChild(i);if(child==null)continue;
   try{collectPageTree349(child,screen,p,budget,depth+1);}finally{child.recycle();}
  }
 }
 private static final class PageCheck348{
  final ArrayList<Rect> cells=new ArrayList<>(),anchors=new ArrayList<>();
  final Rect container349=new Rect();boolean drawer;
  String geometryKey351(){
   ArrayList<Rect> copy=new ArrayList<>(cells);
   copy.sort(Comparator.comparingInt((Rect r)->r.left).thenComparingInt(r->r.top).thenComparingInt(r->r.right).thenComparingInt(r->r.bottom));
   return copy.isEmpty()?"":(drawer?"D":"H")+copy.toString();
  }
  String key(){
   Comparator<Rect> order=Comparator.comparingInt((Rect r)->r.left).thenComparingInt(r->r.top).thenComparingInt(r->r.right).thenComparingInt(r->r.bottom);
   cells.sort(order);anchors.sort(order);
   return cells.isEmpty()?(container349.isEmpty()||anchors.isEmpty()?"":(drawer?"D":"H")+"|container|"+container349.toShortString()+"|"+anchors.toString()):(drawer?"D":"H")+cells.toString()+"|"+anchors.toString();
  }
 }
 private static boolean transitionGeometry348(boolean inner,int width,int count,int minWidth,int maxWidth){
  if(width<=0||count<=0)return false;
  return count>(inner?2:1)||(count>1&&maxWidth>=width*.25f&&minWidth<maxWidth*.65f);
 }
 private void addPageCells348(AccessibilityNodeInfo root,String id,Rect screen,PageCheck348 p){
  List<AccessibilityNodeInfo> cells=root.findAccessibilityNodeInfosByViewId(LAUNCHER+":id/"+id);
  if(cells==null)return;
  for(AccessibilityNodeInfo cell:cells){
   if(cell==null)continue;
   try{
    if(!launcher(cell)||!cell.isVisibleToUser()||p.cells.size()>=4)continue;
    Rect r=new Rect();cell.getBoundsInScreen(r);
    if(!r.intersect(screen)||r.width()<screen.width()*.04f||r.height()<screen.height()*.15f||p.cells.contains(r))continue;
    p.cells.add(r);
    int added=0;
    for(int k=0;k<Math.min(cell.getChildCount(),8)&&added<3;k++){
     AccessibilityNodeInfo child=cell.getChild(k);if(child==null)continue;
     try{
      if(!launcher(child)||!child.isVisibleToUser())continue;
      String key=id(child);
      if(!key.equals("icon_container")&&!key.equals("folder_icon_container")&&!key.equals("icon")&&!key.equals("folder_icon_view"))continue;
      Rect a=new Rect();child.getBoundsInScreen(a);
      if(a.intersect(screen)&&!a.isEmpty()){p.anchors.add(a);added++;}
     }finally{child.recycle();}
    }
   }finally{cell.recycle();}
  }
 }
 private PageCheck348 readPage348(AccessibilityNodeInfo root,boolean drawer,Rect screen){
  PageCheck348 p=new PageCheck348();p.drawer=drawer;
  addPageCells348(root,drawer?"cell_layout":"wscelllayout",screen,p);
  if(p.cells.isEmpty()&&!drawer)addPageCells348(root,"wscelllayoutcontainer",screen,p);
  if(p.cells.isEmpty()){
   collectPageTree349(root,screen,p,new int[]{200},0);
   if(!p.key().isEmpty())treeFallback349++;else emptyGeometry349++;
  }
  return p;
 }
 private boolean pageMoving348(Scene scene){
  if(scene.page348==null||scene.page348.cells.isEmpty())return false;
  int min=Integer.MAX_VALUE,max=0;
  for(Rect r:scene.page348.cells){min=Math.min(min,r.width());max=Math.max(max,r.width());}
  if(!transitionGeometry348(scene.inner,scene.screen.width(),scene.page348.cells.size(),min,max)){movingPage348="";movingAt348=0;return false;}
  String key=scene.page348.key();long now=SystemClock.uptimeMillis();
  if(!key.equals(movingPage348)){movingPage348=key;movingAt348=now;}
  return now-movingAt348<220;
 }
 private void watchPage348(){
  if(!allowed()||settling342)return;
  if(partialShown340){refresh();return;}
  if(lastHome343==null)return;
  AccessibilityNodeInfo root=activeRoot347();
  if(root==null){contentDirty347=true;if(layer!=null)layer.setVisibility(View.INVISIBLE);refresh();return;}
  try{
   if(!launcher(root)){if(!systemUi340(root))invalidatePanelHome346();contentDirty347=true;if(layer!=null)layer.setVisibility(View.INVISIBLE);refresh();return;}
   PageCheck348 p=readPage348(root,drawerVisible343,displayBounds323());
   quickChecks348++;String key=p.key();long now=SystemClock.uptimeMillis();lastGeometryEmpty349=key.isEmpty();
   if(!key.isEmpty()&&!stablePage348.isEmpty()&&!key.equals(stablePage348)){
    String before=lastHome343==null||lastHome343.page348==null?"":lastHome343.page348.geometryKey351();
    String after=p.geometryKey351();
    if(!before.isEmpty()&&!after.isEmpty()&&!before.equals(after)){
     quickMoves348++;startMotion342(now);refresh();return;
    }
    // The anchors can change without a page moving; use the full scene to reconcile.
    refresh();return;
   }
   if(!key.isEmpty()&&stablePage348.isEmpty()){
    geometryRecovered349++;lastPageCheck348=now;refresh();return;
   }
   if(panelHome346!=null&&panelHome346.window==root.getWindowId()&&panelHome346.screen.equals(displayBounds323())&&!key.isEmpty()&&key.equals(stablePage348)&&now-lastPageCheck348<1200)panelHomeAt346=now;
   if(now-lastPageCheck348>=(key.isEmpty()?1600:1200)){lastPageCheck348=now;refresh();return;}
   if(key.isEmpty())emptyBackoff349++;
   watchAgain343();
  }finally{root.recycle();}
 }
 private void restoreLayer348(){
  if(layer!=null&&!ink.isEmpty()){layer.setVisibility(View.VISIBLE);layer.invalidate();}
 }
 private int unchangedContent347=0,changedContent347=0,leftPanel347=0,rightPanel347=0,pinnedHits347=0,pinnedBytes347=0;
 private final LinkedHashMap<String,Bitmap> pinned347=new LinkedHashMap<>();
 private final java.util.concurrent.atomic.AtomicInteger expanded347=new java.util.concurrent.atomic.AtomicInteger(),partialGlyph347=new java.util.concurrent.atomic.AtomicInteger();
 private void clearPinned347(){for(Bitmap b:pinned347.values())b.recycle();pinned347.clear();pinnedBytes347=0;}
 private void pinHome347(Scene scene){
  if(panelHome346==null||scene.partial340||!panelHome346.identity().equals(scene.identity())||!scene.frame().equals(inkFrame))return;
  HashSet<String> keys=new HashSet<>();for(Candidate c:scene.labels)keys.add(c.key());
  for(Ink i:ink){
   if(!keys.contains(i.key)||pinned347.containsKey(i.key))continue;
   int bytes=i.mask.getByteCount();if(pinnedBytes347+bytes>6*1024*1024)continue;
   Bitmap copy=i.mask.copy(Bitmap.Config.ARGB_8888,false);
   if(copy!=null){pinned347.put(i.key,copy);pinnedBytes347+=copy.getByteCount();}
  }
 }
 private AccessibilityNodeInfo activeRoot347(){
  AccessibilityNodeInfo root=service.getRootInActiveWindow();
  if(root!=null)return root;
  List<AccessibilityWindowInfo> windows=service.getWindows();if(windows==null)return null;
  AccessibilityNodeInfo chosen=null;
  for(AccessibilityWindowInfo win:windows){
   if(win.getDisplayId()!=Display.DEFAULT_DISPLAY||win.getType()==AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY||(!win.isActive()&&!win.isFocused()))continue;
   AccessibilityNodeInfo n=win.getRoot();
   if(n==null)continue;
   if(!launcher(n)&&!systemUi340(n)){n.recycle();if(chosen!=null)chosen.recycle();return null;}
   if(chosen!=null){chosen.recycle();n.recycle();return null;}
   chosen=n;
  }
  return chosen;
 }
 private static boolean noticeBody347(String id){
  return id.equals("notification_stack_scroller")||id.equals("notification_stack_scroll_layout")||id.equals("notification_stack_scroller_container")||id.equals("notification_list_container")||id.equals("notification_content_container")||id.equals("notification_scroll_view")||id.equals("notification_list")||id.equals("notification_container")||id.equals("empty_shade_view");
 }
 private static boolean noticeControl347(String id){
  return id.equals("notification_settings_text")||id.equals("notification_settings_button")||id.equals("notification_setting_text")||id.equals("manage_notifications")||id.equals("manage_notification")||id.equals("notification_settings")||id.equals("noti_setting")||id.equals("clear_all")||id.equals("no_notifications")||id.equals("no_notifications_text")||id.equals("empty_shade_text");
 }
 private static boolean leftGeometry347(int w,int h,int l,int t,int r,int b){
  if(w<=0||h<=0||l<0||t<0||r>w||b>h||r<=l||b<=t)return false;
  return l<=w*.20f&&r<=w*.68f&&r-l>=w*.22f&&b-t>=h*.12f&&(l+r)/2f<w*.43f;
 }
 private boolean leftGeometry347(Rect b,Rect screen){return leftGeometry347(screen.width(),screen.height(),b.left-screen.left,b.top-screen.top,b.right-screen.left,b.bottom-screen.top);}
 private void collectNotice347(PanelBounds340 out,String id,Rect b,Rect screen){
  if(b.isEmpty()||!screen.contains(b))return;
  if(noticeBody347(id)&&leftGeometry347(b,screen))out.noticeLeft347.union(b);
  if((noticeControl347(id)||id.equals("header_clock")||id.equals("header_date")||id.equals("notification_header_clock")||id.equals("notification_header_date")||id.equals("notification_shade_clock")||id.equals("notification_shade_date"))&&b.left<screen.left+screen.width()*.48f&&b.right<=screen.left+screen.width()*.68f){
   out.noticeAnchors347.union(b);
   if(noticeControl347(id))out.noticeControl347=true;else out.noticeHeader347=true;
  }
 }
 private Rect leftPanelBounds347(PanelBounds340 out,Rect screen){
  if(!out.marker||out.noticeLeft347.isEmpty()||(!out.noticeControl347&&!out.noticeHeader347))return null;
  Rect b=new Rect(out.noticeLeft347);b.union(out.noticeAnchors347);
  if(!leftGeometry347(b,screen))return null;
  b.inset(-dp(24),-dp(24));if(!b.intersect(screen))return null;
  leftPanel347++;return b;
 }
 private static int[] expandNative347(int[] px,int[] mask,int w,int h){
  int[] out=mask.clone();
  for(int y=1;y<h-1;y++)for(int x=1;x<w-1;x++){
   int k=y*w+x;if((mask[k]>>>24)!=0)continue;
   int v=px[k],lo=Math.min((v>>>16)&255,Math.min((v>>>8)&255,v&255)),hi=Math.max((v>>>16)&255,Math.max((v>>>8)&255,v&255));
   if((v>>>24)<180||lo<170||hi-lo>32)continue;
   if((mask[k-1]>>>24)>0||(mask[k+1]>>>24)>0||(mask[k-w]>>>24)>0||(mask[k+w]>>>24)>0)out[k]=0xffffffff;
  }
  return out;
 }
 private static boolean substantialMissing347(int[] mask,int w,int h,Rect[] glyphs){
  if(glyphs==null||glyphs.length<2)return false;
  int visible=0,missing=0;
  for(Rect q:glyphs){
   if(q.left<0||q.top<0||q.right>w||q.bottom>h||q.width()<3||q.height()<3)continue;
   visible++;boolean any=false;
   for(int y=q.top;y<q.bottom&&!any;y++)for(int x=q.left;x<q.right;x++)if((mask[y*w+x]>>>24)>0){any=true;break;}
   if(!any)missing++;
  }
  return visible>=2&&missing>=1&&missing*3>=visible;
 }
 private long panelHomeAt346=0,panelSession346=0;
 private int panelRootProbe346=0,panelSnapshotUsed346=0,panelSnapshotDenied346=0,landFallback346=0;
 private String panelDetail346="";
 private void invalidatePanelHome346(){clearPinned347();panelHome346=null;panelHomeAt346=0;panelSession346=0;}
 private void rememberPanelHome346(Scene scene){
  if(scene.partial340||scene.labels.isEmpty())return;
  if(panelHome346==null||!panelHome346.identity().equals(scene.identity()))clearPinned347();panelHome346=scene;panelHomeAt346=SystemClock.uptimeMillis();panelSession346=0;pinHome347(scene);
 }
 private static boolean snapshotTime346(long age,boolean continuing){return age>=0&&(continuing||age<=30000L);}
 private Scene snapshotPanel346(Scene scene,List<AccessibilityWindowInfo> windows,int activeId){
  long now=SystemClock.uptimeMillis();
  Scene saved=panelHome346;
  if(saved==null||!scene.inner||!scene.profile.equals(saved.profile)||!scene.screen.equals(saved.screen)||!snapshotTime346(now-panelHomeAt346,panelSession346!=0&&now-panelSession346<=1800)){
   panelSnapshotDenied346++;panelDetail346="缺少同螢幕近期桌面";return null;
  }
  // Require a currently visible trusted SystemUI panel. Never use a guessed side or another app.
  AccessibilityNodeInfo root=activeRoot347();
  if(!systemUi340(root)||root.getWindowId()!=activeId){if(root!=null)root.recycle();return null;}
  Rect panel=null;AccessibilityWindowInfo ui=null;
  try{
   for(AccessibilityWindowInfo win:windows)if(win.getDisplayId()==Display.DEFAULT_DISPLAY&&win.getId()==activeId){ui=win;break;}
   for(AccessibilityWindowInfo win:windows){
    if(win.getDisplayId()!=Display.DEFAULT_DISPLAY||win.getId()==activeId||win.getType()==AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY)continue;
    if(win.getType()==AccessibilityWindowInfo.TYPE_INPUT_METHOD){panelDetail346="鍵盤視窗";return null;}
    if(win.getType()==AccessibilityWindowInfo.TYPE_APPLICATION){
     AccessibilityNodeInfo other=win.getRoot();boolean home=false;try{home=launcher(other);}finally{if(other!=null)other.recycle();}
     if(!home){panelDetail346="其他應用程式視窗";return null;}
    }
    if(win.getType()==AccessibilityWindowInfo.TYPE_SYSTEM&&(win.isActive()||win.isFocused())){panelDetail346="其他系統視窗持有焦點";return null;}
   }
   panelRootProbe346++;panel=panelBoundsRoot346(ui,root,scene.screen);
  }finally{root.recycle();}
  if(panel==null){panelDetail346="SystemUI 局部面板未驗證";return null;}
  scene.window=saved.window;scene.bounds.set(saved.bounds);scene.drawer343=saved.drawer343;scene.partial340=true;scene.barExclusions.add(panel);scene.barExclusions.addAll(saved.barExclusions);
  for(Candidate c:saved.labels)if(scene.barExclusions.stream().noneMatch(q->Rect.intersects(q,c.box))){
   scene.labels.add(c);scene.roles[c.role]++;if(c.exact){scene.exact++;scene.exactRoles[c.role]++;}
  }
  scene.structural328.putAll(saved.structural328);
  panelWindow343=activeId;panelSession346=now;panelSnapshotUsed346++;if(saved.drawer343)drawerPanel348++;partialScenes340++;
  panelDetail346="SystemUI 先辨識／桌面快照 "+scene.labels.size();gate324="通過｜TEST346 SystemUI 先辨識";
  return scene;
 }
 private Rect[] lastGlyphs345=null;
 private int renderRotation345=-1,landExact345=0,landRejected345=0,landGuard345=0,fullRestores345=0;
 private long fullRestoreMs345=-1;
 private String landLast345="";
 private final java.util.concurrent.atomic.AtomicInteger incomplete345=new java.util.concurrent.atomic.AtomicInteger();
 private boolean landscapeNow345(){int r=wm.getDefaultDisplay().getRotation();return r==Surface.ROTATION_90||r==Surface.ROTATION_270;}
 private static boolean landscapeScene345(Scene scene){return scene.rotation==Surface.ROTATION_90||scene.rotation==Surface.ROTATION_270;}
 private static boolean completeGlyphs345(int[] mask,int w,int h,Rect[] glyphs){
  if(glyphs==null||glyphs.length==0)return true;
  for(Rect q:glyphs){
   if(q.left<0||q.top<0||q.right>w||q.bottom>h||q.isEmpty())return false;
   int count=0,need=Math.max(1,Math.min(4,q.width()*q.height()/75));
   for(int y=q.top;y<q.bottom&&count<need;y++)for(int x=q.left;x<q.right&&count<need;x++)if((mask[y*w+x]>>>24)>0)count++;
   if(count<need)return false;
  }
  return true;
 }
 private long motionEvent344=0,restoreMs344=-1;
 private int coalesced344=0,hotChecks344=0,coldChecks344=0,restored344=0;
 private long settleGap344=STABLE_COLD344;
 private long motionGap344(){return landscapeNow345()?(drawerVisible343?LAND_DRAWER345:LAND_HOME345):(drawerVisible343?MOTION_DRAWER344:MOTION_HOME344);}
 private boolean hotScene344(Scene scene){
  if(scene.labels.isEmpty())return false;
  int ready=0;
  for(Candidate c:scene.labels)if(cache326.containsKey(profileKey330(scene,c)))ready++;
  return ready==scene.labels.size();
 }
 private void contentMotion344(long eventAt){
  if(settling342){coalesced344++;return;}
  // A subtree update is not itself a swipe. Compare the next live scene before clearing.
  lastEvent326=eventAt;quietUpdates350++;
 }
 private Scene lastHome343=null;
 private boolean drawerVisible343=false;
 private String stableIdentity343="";
 private int drawerEvents343=0,drawerChanges343=0,drawerPoll343=0,panelKeep343=0,panelRetry343=0,panelSnapshot343=0;
 private String lastPartial343="",lastDrawerReport343="";
 private int panelWindow343=-1;
 private final Runnable watch343=()->{
  if(drawerVisible343)drawerPoll343++;
  watchPage348();
 };
 private void watchAgain343(){
  h.removeCallbacks(watch343);
  if(partialShown340||lastHome343!=null)h.postDelayed(watch343,watchInterval349(partialShown340,drawerVisible343,lastGeometryEmpty349));
 }
 private static boolean drawerId343(String key){
  return key.equals("applist_container")||key.equals("applist_fast_recycler_view")||key.equals("applist_page_indicator")||key.equals("apps_screen")||key.equals("apps_view")||key.equals("apps_paged_view")||key.equals("apps_grid")||key.equals("apps_grid_view")||key.equals("apps_fast_recycler_view")||key.equals("apps_recycler_view")||key.equals("apps_cell_layout")||key.equals("apps_celllayout")||key.equals("apps_pot_view")||key.equals("apps_page_indicator")||key.equals("apps_view_pager")||key.equals("apps_list")||key.equals("app_list")||key.equals("all_apps")||key.equals("app_drawer")||key.equals("apptray")||key.equals("apps_content")||key.startsWith("apps_page_")||key.startsWith("apps_paged_");
 }
 private boolean drawerEvent343(AccessibilityNodeInfo source,AccessibilityEvent e){
  if(!launcher(source))return false;
  String key=id(source);
  if(key.equals("applist_fast_recycler_view")||key.equals("applist_page_indicator")||key.equals("apps_paged_view")||key.equals("apps_fast_recycler_view")||key.equals("apps_recycler_view")||key.equals("apps_page_indicator"))return true;
  if(key.equals("page_indicator_container")||key.equals("page_indicator"))return drawerVisible343;
  if(!drawerVisible343)return false;
  int change=e.getContentChangeTypes();
  if(change!=0&&(change&AccessibilityEvent.CONTENT_CHANGE_TYPE_SUBTREE)==0)return false;
  Rect b=new Rect();source.getBoundsInScreen(b);Rect screen=displayBounds323();
  return source.isScrollable()||(!appIcon(key,str(source.getClassName()).toLowerCase(Locale.ROOT))&&b.width()>=screen.width()*.45f&&b.height()>=screen.height()*.35f);
 }
 private boolean sameSnapshot343(Scene scene){
  return lastHome343!=null&&!settling342&&lastHome343.frame().equals(scene.frame())&&lastHome343.profile.equals(scene.profile);
 }
 private void fillPartial343(Scene scene){
  if(!sameSnapshot343(scene))return;
  HashSet<String> valid=new HashSet<>();for(Candidate c:lastHome343.labels)valid.add(c.key());
  if(scene.labels.stream().anyMatch(c->!valid.contains(c.key())))return;
  HashSet<String> present=new HashSet<>();for(Candidate c:scene.labels)present.add(c.key());
  for(Candidate c:lastHome343.labels)if(!present.contains(c.key())&&scene.barExclusions.stream().noneMatch(q->Rect.intersects(q,c.box))){scene.labels.add(c);panelSnapshot343++;}
 }
 private String settleIdentity342="";
 private long settleAt342=0;
 private int stableChecks342=0,workspaceEvents342=0,panelWindows342=0,panelRoots342=0,panelMarkers342=0;
 private String panelGate342="",panelIds342="";
 private void startMotion342(long eventAt){
  contentDirty347=false;repairAt350=0;repairIdentity350="";repairRounds350=0;drawComplete350=false;stablePage348="";invalidatePanelHome346();lastEvent326=eventAt;lastHome343=null;motionEvent344=SystemClock.uptimeMillis();restoreMs344=-1;fullRestoreMs345=-1;
  if(wakeAt331>=0&&firstSwipe331<0)firstSwipe331=eventAt;
  if(!ink.isEmpty()||busy){clearMotion328();scrollClears323++;motionHidden341++;}
  settling342=true;settleIdentity342="";settleAt342=0;
  motionUntil329=SystemClock.uptimeMillis()+motionGap344();motionBudget329=0;precise330=false;
  if(layer!=null){layer.setVisibility(View.INVISIBLE);layer.invalidate();}
  h.removeCallbacks(motion329);h.removeCallbacks(settle330);h.removeCallbacks(retry329);
  h.postDelayed(settle330,motionGap344());
 }
 private static boolean workspaceMotion342(String key){
  return drawerId343(key)||key.equals("workspace_fast_recycler_view")||key.equals("workspace_pot_view")||key.equals("wscelllayoutcontainer")||key.equals("apps_paged_view")||key.equals("page_indicator_container")||key.equals("workspace_page_indicator");
 }
 private String panelLast341="尚未辨識";
 private String panelReport341(){return "局部面板／拒絕／快取繪製："+partialScenes340+"/"+panelReject340+"/"+panelCached340+"\nTEST341 面板事件／候選／保守側區／滑動撤下："+panelEvents341+"/"+panelCandidates341+"/"+panelFallback341+"/"+motionHidden341+"\n最近面板："+panelLast341+"\nTEST342 視窗探測／根節點／標記／工作區事件／穩定驗證："+panelWindows342+"/"+panelRoots342+"/"+panelMarkers342+"/"+workspaceEvents342+"/"+stableChecks342+"\n面板探測原因："+panelGate342+"｜結構："+panelIds342+"\nTEST343 清單事件／頁面變更／輪詢／面板維持／重試／桌面快取補位："+drawerEvents343+"/"+drawerChanges343+"/"+drawerPoll343+"/"+panelKeep343+"/"+panelRetry343+"/"+panelSnapshot343+"\n最近有效面板："+lastPartial343+"\n最近清單："+lastDrawerReport343+"\nTEST344 合併更新／熱快取驗證／冷快取驗證／恢復次數："+coalesced344+"/"+hotChecks344+"/"+coldChecks344+"/"+restored344+"\n滑動事件至首個七彩輪廓 ms："+restoreMs344+"\nTEST345 橫向即時字元／不穩座標拒絕／缺字輪廓拒絕／方向防護："+landExact345+"/"+landRejected345+"/"+incomplete345.get()+"/"+landGuard345+"\n整頁七彩恢復次數／最近耗時 ms："+fullRestores345+"/"+fullRestoreMs345+"\n最近橫向："+landLast345+"｜輪廓快取 KB："+(cacheBytes326/1024)+"\nTEST346 橫向備援／面板根探測／桌面快照使用／拒絕："+landFallback346+"/"+panelRootProbe346+"/"+panelSnapshotUsed346+"/"+panelSnapshotDenied346+"\n面板獨立引擎："+panelDetail346+"\nTEST347 左／右面板／專用輪廓命中／專用 KB："+leftPanel347+"/"+rightPanel347+"/"+pinnedHits347+"/"+(pinnedBytes347/1024)+"\n內容不變／頁面變更／輪廓補邊／嚴重缺字拒絕："+unchangedContent347+"/"+changedContent347+"/"+expanded347.get()+"/"+partialGlyph347.get()+"\nTEST348 輕量頁面探測／移動撤下／過渡等待／清單面板／同頁備援："+quickChecks348+"/"+quickMoves348+"/"+transitionWait348+"/"+drawerPanel348+"/"+localCache348+"\n最近左側："+lastLeft348+"\n最近右側："+lastRight348+"\n最近有效恢復（首／整頁）ms："+lastFirst348+"/"+lastWhole348+"\n原廠頁面幾何："+lastPage348+"\nTEST349 樹狀幾何備援／空座標／空座標降頻／恢復："+treeFallback349+"/"+emptyGeometry349+"/"+emptyBackoff349+"/"+geometryRecovered349+"\nTEST350 普通更新保留／自身圖層事件略過／補色輪次／待補名稱／補色上限："+quietUpdates350+"/"+windowSelf350+"/"+repairRounds350+"/"+repairLabels350+"/"+repairSuppressed350+"\n實際繪製幀數："+actualFrames350+"｜最近送繪："+lastActual350+"\nTEST351 同頁局部更新／保留名稱／整頁切換／未確認滑動／焦點短暫重試："+samePage351+"/"+retainedLabels351+"/"+hardChanges351+"/"+unconfirmedScroll351+"/"+unknownFocus351;}
 private int sibling327=0,folderAnchor327=0,widgetAnchor327=0;
 private final int[] reject327=new int[4];
 private long scanMs328=0,eventQueue328=-1,firstPublish328=-1,scanEvent328=0;
 private int layerKeeps328=0,fastScans329=0,delayedPreempt329=0;
 private String widgetGeometry329="";
 private static final int MAX_NODES324=1600;
 private Scene blocked324(String reason){gate324=reason;if(SystemClock.uptimeMillis()<panelProbeUntil340)panelGate342=reason;report="TEST351｜主畫面字體七彩\n"+panelReport341()+"\n視窗判斷："+reason+"\n顯示："+geometry323()+"\n僅三星主畫面／解鎖／不記錄名稱。";return null;}
 private final Runnable scanTask=this::scan;
 private final Runnable retry329=()->refresh();
 private final Runnable motion329=this::motionProbe329;
 private final Runnable settle330=()->{precise330=!settling342||offsets330.isEmpty();shown="";refresh();};
 private int motionBudget329=0;
 private long motionUntil329=0;
 private final ArrayList<Ink> ink=new ArrayList<>();
 private int lastCandidates=0,lastExact=0,lastRejected=0,lastDrawn=0;
 HomeLabelColors(AccessibilityService s,SharedPreferences p,Handler handler){
  service=s;prefs=p;h=handler;wm=(WindowManager)s.getSystemService(Context.WINDOW_SERVICE);
  keyguard=(KeyguardManager)s.getSystemService(Context.KEYGUARD_SERVICE);
  power=(PowerManager)s.getSystemService(Context.POWER_SERVICE);
 }
 private int dp(float n){return Math.round(n*service.getResources().getDisplayMetrics().density);}
 private boolean allowed(){return !WalletQuiet335.active&&!screenOff331&&Build.VERSION.SDK_INT>=34&&prefs.getBoolean(ENABLE,false)&&keyguard!=null&&!keyguard.isKeyguardLocked()&&power!=null&&power.isInteractive();}
 private static String str(CharSequence s){return s==null?"":s.toString();}
 private static String id(AccessibilityNodeInfo n){String s=str(n.getViewIdResourceName());int i=s.lastIndexOf('/');return (i<0?s:s.substring(i+1)).toLowerCase(Locale.ROOT);}
 private static boolean launcher(AccessibilityNodeInfo n){return n!=null&&LAUNCHER.contentEquals(str(n.getPackageName()));}
 private static boolean widgetTitle(String id){return id.matches("(?:.*_)?(?:app_?widget|widget)_(?:.*_)?(?:label|title|name|caption)(?:_text|_view)?")||id.equals("widget_label")||id.equals("widget_title")||id.equals("widget_name")||id.equals("widget_app_name")||id.equals("app_widget_label")||id.equals("app_widget_title")||id.equals("widget_title_text")||id.equals("widget_label_text")||id.equals("widget_name_text")||id.equals("widget_caption")||id.equals("widget_caption_text")||id.equals("widget_app_label")||id.equals("appwidget_label")||id.equals("appwidget_title");}
 private static boolean folderLabel(String id){return id.matches("(?:.*_)?folder_(?:.*_)?(?:label|title|name|text)(?:_text|_view)?")||id.equals("folder_name")||id.equals("folder_title")||id.equals("folder_label")||id.equals("folder_text")||id.equals("folder_icon_label")||id.equals("folder_name_text")||id.equals("folder_icon_name")||id.equals("folder_icon_title")||id.equals("folder_title_text")||id.equals("folder_label_text")||id.equals("folder_icon_text");}
 private static boolean genericTitle324(String id){return id.equals("title")||id.equals("label")||id.equals("name")||id.equals("app_name")||id.equals("icon_label")||id.equals("app_label")||id.equals("title_text");}
 private static boolean semanticFolder324(String value){return value.matches("(?is).*(?:[,，、 ]+(?:資料夾|文件夾|folder))\\s*$")||value.matches("(?is)^(?:資料夾|文件夾|folder)[:：,， ]+.+");}
 private static boolean widgetShell(String id){return id.equals("widget_container")||id.equals("widget_wrapper")||id.equals("widget_frame")||id.equals("app_widget_container")||id.equals("appwidget_container")||id.equals("widget_item")||id.equals("widget_cell")||id.equals("widget_item_view")||id.equals("widget_view_wrapper")||id.equals("app_widget_item");}
 private static boolean folder(String id,String cls){return folderLabel(id)||id.equals("folder_icon")||id.equals("folder")||cls.contains("foldericon")||cls.contains("folderview")||cls.contains("folderitem")||id.contains("folder_icon");}
 private static boolean appIcon(String id,String cls){return id.equals("icon")||id.equals("app_icon")||id.equals("favorite")||id.equals("app_name")||id.equals("icon_label")||id.equals("app_label")||cls.contains("bubbletext")||cls.contains("appiconview");}
 private static boolean explicitLabel(String id){return id.equals("app_name")||id.equals("icon_label")||id.equals("app_label")||folderLabel(id)||widgetTitle(id);}
 private static boolean drawer(String id,String cls){return drawerId343(id)||cls.contains("appspaged")||cls.contains("appsrecycler")||id.equals("apps_view")||id.equals("apps_paged_view")||id.equals("all_apps")||id.equals("app_drawer")||id.equals("apps_grid")||cls.contains("allapps")||cls.contains("appdrawer");}
 private static boolean widgetBody(String id,String cls){return !widgetTitle(id)&&(cls.contains("appwidgethostview")||cls.contains("widgethost")||id.contains("appwidget_host")||id.equals("app_widget")||id.equals("widget_host")||id.equals("widget_content")||id.equals("widget_container"));}
 private static final class Candidate{
  final Rect box;final String name;final int role;final boolean exact,compact;Rect[] glyphs345;
  Candidate(Rect b,String n,int r,boolean e,boolean c){box=new Rect(b);name=n;role=r;exact=e;compact=c;}
  String key(){return role+"|"+name+"|"+box.toShortString()+"|"+exact;}
 }
 private static final class Scene{
  int window,rotation,visited,exact;boolean inner,partial340,drawer343;PageCheck348 page348;
  final int[] roles=new int[4],exactRoles=new int[4];
  final Rect bounds=new Rect(),screen=new Rect();
  final ArrayList<Rect> barExclusions=new ArrayList<>(),widgetAnchors327=new ArrayList<>(),folderAnchors327=new ArrayList<>();
  final ArrayList<Candidate> loose327=new ArrayList<>(),widgetText329=new ArrayList<>();
  final ArrayList<String> widgetDebug329=new ArrayList<>();
  final ArrayList<Candidate> labels=new ArrayList<>();
  final LinkedHashMap<String,Integer> structural328=new LinkedHashMap<>();
  String frame(){return window+"|"+rotation+"|"+bounds.toShortString()+"|"+screen.toShortString();}
  String profile;
  String identity(){StringBuilder b=new StringBuilder(frame()).append(drawer343?"|D":"|H");if(partial340)b.append("|panel340|").append(barExclusions);for(Candidate c:labels)b.append('\n').append(c.key());return b.toString();}
 }
 private static final class Ink{
  final Rect box;final Bitmap mask;final String key;
  Ink(Candidate c,Bitmap m){box=new Rect(c.box);mask=m;key=c.key();}
 }
 // A foreground launcher root plus the actual focused/active application window is required.
 // Large higher-layer system/application windows (shade, dialogs) suppress the home overlay.
 private Scene current(){
  if(!allowed()||wm==null)return null;
  AccessibilityNodeInfo active=activeRoot347();
  if(active==null)return blocked324("目前焦點根節點未就緒");
  int activeId;boolean homeActive340;
  try{homeActive340=launcher(active);if(!homeActive340&&!systemUi340(active))return blocked324("目前焦點非三星主畫面／SystemUI");activeId=active.getWindowId();}finally{active.recycle();}
  Scene scene=new Scene();scene.screen.set(displayBounds323());
  scene.rotation=wm.getDefaultDisplay().getRotation();
  scene.profile=scene.screen.toShortString()+"|"+scene.rotation+"|"+service.getResources().getConfiguration().densityDpi+"|"+service.getResources().getConfiguration().fontScale;
  scene.inner=Math.min(scene.screen.width(),scene.screen.height())>=dp(600);
  if(!prefs.getBoolean(PREFIX+(scene.inner?"inner":"outer"),true))return blocked324((scene.inner?"內":"外")+"螢幕開關關閉");
  List<AccessibilityWindowInfo> windows=service.getWindows();if(windows==null)return blocked324("視窗清單未就緒");
  AccessibilityWindowInfo home=null;
  focus327="ID";
  for(AccessibilityWindowInfo win:windows)if(homeActive340&&win.getId()==activeId&&win.getType()==AccessibilityWindowInfo.TYPE_APPLICATION&&win.getDisplayId()==Display.DEFAULT_DISPLAY){home=win;break;}
  if(home!=null&&!home.isActive()&&!home.isFocused())focus327="原廠根節點同ID／焦點旗標備援";
  if(home==null&&homeActive340){
   for(AccessibilityWindowInfo win:windows){
    if(win.getType()!=AccessibilityWindowInfo.TYPE_APPLICATION||win.getDisplayId()!=Display.DEFAULT_DISPLAY||(!win.isActive()&&!win.isFocused()))continue;
    AccessibilityNodeInfo candidate=win.getRoot();boolean isHome=false;
    try{isHome=launcher(candidate);}finally{if(candidate!=null)candidate.recycle();}
    if(isHome){if(home!=null)return blocked324("多個原廠候選視窗");home=win;}
   }
   focus327="原廠根節點／視窗ID備援";
  }
  // A SystemUI panel may own focus while the real launcher remains visible behind it.
  // Never select an arbitrary background app; there must be exactly one launcher window.
  if(home==null&&!homeActive340&&scene.inner){
   for(AccessibilityWindowInfo win:windows){
    if(win.getType()!=AccessibilityWindowInfo.TYPE_APPLICATION||win.getDisplayId()!=Display.DEFAULT_DISPLAY)continue;
    AccessibilityNodeInfo candidate=win.getRoot();boolean isHome=false;
    try{isHome=launcher(candidate);}finally{if(candidate!=null)candidate.recycle();}
    if(isHome){if(home!=null)return blocked324("多個原廠候選視窗");home=win;}
   }
   focus327="局部三星面板後方原廠主畫面";
  }
  if(home==null){
   if(!homeActive340&&scene.inner){Scene partial=snapshotPanel346(scene,windows,activeId);if(partial!=null)return partial;}
   return blocked324("三星主畫面視窗 ID／焦點未匹配 activeId="+activeId+" windows="+windows.size());
  }
  for(AccessibilityWindowInfo win:windows){
   if(win.getId()==home.getId()||win.getDisplayId()!=Display.DEFAULT_DISPLAY||(!win.isActive()&&!win.isFocused()))continue;
   if(win.getType()==AccessibilityWindowInfo.TYPE_INPUT_METHOD)return blocked324("其他應用程式或鍵盤持有焦點");
   if(win.getType()==AccessibilityWindowInfo.TYPE_APPLICATION){AccessibilityNodeInfo other=win.getRoot();boolean trusted=false;try{trusted=scene.inner&&systemUi340(other);}finally{if(other!=null)other.recycle();}if(!trusted)return blocked324("其他應用程式或鍵盤持有焦點");}
  }
  home.getBoundsInScreen(scene.bounds);scene.window=home.getId();
  if(scene.bounds.isEmpty()||!scene.screen.contains(scene.bounds))return blocked324("主畫面視窗幾何未就緒 "+scene.screen.toShortString()+" / "+scene.bounds.toShortString());
  boolean activePanel340=false;ArrayList<Rect> smallUpper340=new ArrayList<>();
  for(AccessibilityWindowInfo win:windows){
   boolean focusedUiCandidate342=scene.inner&&!homeActive340&&win.getId()==activeId;
    if(win.getId()==home.getId()||(!focusedUiCandidate342&&win.getLayer()<=home.getLayer())||win.getType()==AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY||win.getDisplayId()!=Display.DEFAULT_DISPLAY)continue;
   if(win.getType()!=AccessibilityWindowInfo.TYPE_APPLICATION&&win.getType()!=AccessibilityWindowInfo.TYPE_SYSTEM&&win.getType()!=AccessibilityWindowInfo.TYPE_INPUT_METHOD)continue;
   Rect b=new Rect();win.getBoundsInScreen(b);
   if(!Rect.intersects(b,scene.bounds))continue;
   if(scene.inner&&win.getType()==AccessibilityWindowInfo.TYPE_SYSTEM&&edgeBar324(b,scene.screen)&&!win.isActive()&&!win.isFocused()){
    boolean verified=systemBar324(win);
    if(verified||inactiveEdge325(b,scene.screen)){scene.barExclusions.add(new Rect(b));bars324++;if(!verified)edgeFallback325++;continue;}
   }
   if(scene.inner&&(win.getType()==AccessibilityWindowInfo.TYPE_SYSTEM||win.getType()==AccessibilityWindowInfo.TYPE_APPLICATION)&&(b.height()>=scene.screen.height()*.20f||win.getId()==activeId||win.isActive()||win.isFocused())){
    panelWindows342++;Rect panel=panelBounds340(win,scene.screen);
    if(panel!=null){scene.partial340=true;scene.barExclusions.add(panel);activePanel340|=win.getId()==activeId||win.isActive()||win.isFocused();if(win.getId()==activeId||win.isActive()||win.isFocused())panelWindow343=win.getId();continue;}
   }
   if(!homeActive340&&win.getType()==AccessibilityWindowInfo.TYPE_APPLICATION)return blocked324("主畫面上方另有應用程式");
   if(win.isActive()||win.isFocused()||(long)b.width()*b.height()>(long)scene.screen.width()*scene.screen.height()/10)return blocked324("上層視窗排除 type="+win.getType()+" bounds="+b.toShortString()+" active="+win.isActive()+" focused="+win.isFocused());
   // A smaller upper window is also excluded from the visible labels when coexisting with a panel.
   if(scene.inner)smallUpper340.add(new Rect(b));
  }
  if(!homeActive340&&(!scene.partial340||!activePanel340)){panelReject340++;panelLast341="SystemUI 焦點／未驗證局部面板";return blocked324("非主畫面焦點／未驗證局部通知面板");}
  if(scene.partial340)scene.barExclusions.addAll(smallUpper340);
  AccessibilityNodeInfo root=home.getRoot();if(root==null){if(!homeActive340&&scene.inner)return snapshotPanel346(scene,windows,activeId);return null;}
  profile330=scene.profile;landscape345=landscapeScene345(scene);
  Arrays.fill(reject327,0);folderChildren324=0;widgetChildren324=0;sibling327=0;
  try{if(!launcher(root))return blocked324("原廠主畫面根節點未確認");walk(root,scene,false,0);resolveSibling327(scene);if(!scene.partial340)scene.page348=readPage348(root,scene.drawer343,scene.screen);}finally{root.recycle();}
  if(scene.partial340){
   fillPartial343(scene);
   scene.labels.removeIf(c->scene.barExclusions.stream().anyMatch(q->Rect.intersects(q,c.box)));
   Arrays.fill(scene.roles,0);Arrays.fill(scene.exactRoles,0);scene.exact=0;
   for(Candidate c:scene.labels){scene.roles[c.role]++;if(c.exact){scene.exact++;scene.exactRoles[c.role]++;}}
   partialScenes340++;
  }
  gate324="通過｜"+focus327+(scene.partial340?"｜TEST340 局部遮擋 "+scene.barExclusions:"");
  scene.labels.sort(Comparator.comparingInt((Candidate c)->c.box.top).thenComparingInt(c->c.box.left).thenComparingInt(c->c.role));
  return scene;
 }
 // TEST340: only trusted SystemUI shade geometry; no notification text or screenshot is read.
 private static boolean systemUi340(AccessibilityNodeInfo n){return n!=null&&"com.android.systemui".equals(str(n.getPackageName()));}
 static boolean panelGeometry340(int w,int h,int l,int t,int r,int b,int edge){
  if(w<=0||h<=0||l<0||t<0||r>w||b>h||r<=l||b<=t)return false;
  int bw=r-l,bh=b-t;
  return bw>=w*.22f&&bw<=w*.82f&&bh>=h*.20f&&(l<=edge||r>=w-edge);
 }
 private boolean panelGeometry340(Rect q,Rect screen){return panelGeometry340(screen.width(),screen.height(),q.left-screen.left,q.top-screen.top,q.right-screen.left,q.bottom-screen.top,dp(80));}
 private static boolean shadeContainer340(String v){return noticeBody347(v)||v.equals("split_shade_status_bar")||v.equals("sec_qs_container")||v.equals("sec_quick_panel_compose_root")||v.equals("qs_panel")||v.equals("sec_qs_panel")||v.equals("qs_container_impl")||v.equals("notification_panel_view")||v.equals("notification_container")||v.equals("notification_list")||v.equals("notification_panel")||v.equals("notification_container_parent")||v.equals("notification_stack_scroller")||v.equals("qs_frame")||v.equals("quick_settings_container")||v.equals("quick_settings_panel")||v.equals("notification_shelf_text_area")||v.equals("empty_shade_view")||v.equals("qs_container");}
 private static boolean shadeAnchor340(String v){return noticeControl347(v)||v.equals("notification_header_clock")||v.equals("notification_header_date")||v.equals("notification_shade_clock")||v.equals("notification_shade_date")||v.equals("notification_settings_text")||v.equals("notification_settings_button")||v.equals("manage_notifications")||v.equals("no_notifications_text")||v.equals("empty_shade_text")||v.equals("qs_header")||v.equals("quick_status_bar_header")||v.equals("header_clock")||v.equals("header_date")||v.equals("noti_setting")||v.equals("clear_all")||v.equals("edit_button")||v.equals("power_button")||v.equals("settings_button")||v.equals("no_notifications");}
 private static final class PanelBounds340{
  final Rect body=new Rect(),anchors=new Rect(),headerBounds=new Rect(),noticeLeft347=new Rect(),noticeAnchors347=new Rect();boolean marker=false,header=false,control=false,noticeControl347=false,noticeHeader347=false;int count;final LinkedHashSet<String> ids=new LinkedHashSet<>();
 }
 private void panelNodes340(AccessibilityNodeInfo n,Rect screen,PanelBounds340 out,int depth){
  if(n==null||depth>16||out.count++>=320||!systemUi340(n)||!n.isVisibleToUser())return;
  String v=id(n);Rect b=new Rect();n.getBoundsInScreen(b);collectNotice347(out,v,b,screen);
  if(shadeContainer340(v)){out.marker=true;out.ids.add(v);if(!v.equals("split_shade_status_bar")&&panelGeometry340(b,screen))out.body.union(b);}
  if(shadeAnchor340(v)&&!b.isEmpty()&&screen.contains(b)){out.ids.add(v);panelAnchor341(out,v,b);}
  // Never descend into notification cards, private text, credentials or quick-tile contents.
  if(v.equals("notification_stack_scroller")||v.equals("notification_shelf_text_area")||v.equals("notification_list")||v.equals("notification_container")||v.equals("keyguard_root_view")||v.equals("keyguard_message_area_container")||v.equals("keyguard_bottom_shortcut_area"))return;
  for(int j=0;j<Math.min(n.getChildCount(),32)&&out.count<320;j++){AccessibilityNodeInfo child=n.getChild(j);if(child==null)continue;try{panelNodes340(child,screen,out,depth+1);}finally{child.recycle();}}
 }
 private void panelAnchor341(PanelBounds340 out,String id,Rect b){
  out.anchors.union(b);
  if(id.equals("header_clock")||id.equals("header_date")){out.header=true;out.headerBounds.union(b);}else out.control=true;
 }
 // Conservative fallback: only when public header and controls agree on one side.
 static int panelSide341(int w,int l,int r,boolean header,boolean control){
  if(w<=0||l<0||r>w||r<=l||!header||!control)return 0;
  if(r<=w*.52f&&l<w*.35f)return -1;
  if(l>=w*.48f&&r>w*.65f)return 1;
  return 0;
 }
 private Rect panelBounds340(AccessibilityWindowInfo win,Rect screen){
  AccessibilityNodeInfo root=win.getRoot();if(root==null){panelGate342="面板根節點不存在";return null;}
  try{return panelBoundsRoot346(win,root,screen);}finally{root.recycle();}
 }
 private Rect panelBoundsRoot346(AccessibilityWindowInfo win,AccessibilityNodeInfo root,Rect screen){
  PanelBounds340 out=new PanelBounds340();
  {
   if(!systemUi340(root))return null;panelRoots342++;panelNodes340(root,screen,out,0);
   // Query only exact public control IDs, never enumerate notification-card contents.
   for(String key:new String[]{"notification_stack_scroll_layout","notification_stack_scroller_container","notification_list_container","notification_content_container","notification_scroll_view","notification_setting_text","manage_notification","notification_settings","notification_header_clock","notification_header_date","notification_shade_clock","notification_shade_date","split_shade_status_bar","sec_qs_container","sec_quick_panel_compose_root","qs_panel","sec_qs_panel","qs_container_impl","notification_panel_view","notification_container","notification_list","notification_settings_text","notification_settings_button","manage_notifications","no_notifications_text","empty_shade_text","qs_header","quick_status_bar_header","notification_panel","notification_container_parent","notification_stack_scroller","notification_shelf_text_area","empty_shade_view","qs_frame","qs_container","quick_settings_container","quick_settings_panel","header_clock","header_date","noti_setting","clear_all","edit_button","power_button","settings_button","no_notifications"}){
    List<AccessibilityNodeInfo> matches=root.findAccessibilityNodeInfosByViewId("com.android.systemui:id/"+key);
    if(matches==null)continue;
    for(AccessibilityNodeInfo item:matches)try{if(systemUi340(item)&&item.isVisibleToUser()){Rect b=new Rect();item.getBoundsInScreen(b);if(!b.isEmpty()&&screen.contains(b)){collectNotice347(out,key,b,screen);if(shadeContainer340(key)){out.marker=true;out.ids.add(key);if(!key.equals("split_shade_status_bar")&&panelGeometry340(b,screen))out.body.union(b);}else if(shadeAnchor340(key)){out.ids.add(key);panelAnchor341(out,key,b);}}}}finally{if(item!=null)item.recycle();}
   }
  }
  panelIds342=out.ids.toString();
  Rect left347=leftPanelBounds347(out,screen);if(left347!=null){panelMarkers342++;panelCandidates341++;panelLast341="左通知 "+left347.toShortString();panelGate342="左側通知欄已確認";return left347;}
  if(!out.marker){panelGate342="SystemUI 無已知面板標記";return null;}
  panelMarkers342++;
  if(out.anchors.isEmpty()&&out.body.isEmpty()){panelGate342="面板標記有／可用幾何無";return null;}
  panelCandidates341++;
  Rect b=new Rect();if(win!=null)win.getBoundsInScreen(b);else root.getBoundsInScreen(b);
  if(win!=null&&!panelGeometry340(b,screen)){
   Region touch=new Region();win.getRegionInScreen(touch);b=touch.getBounds();
  }
  if(!panelGeometry340(b,screen)){
   // A full-screen touch-dismiss window must not expand a separately bounded native body.
   b.set(out.body);
   if(!panelGeometry340(b,screen)){b.set(out.body);b.union(out.anchors);}
  }
  if(panelGeometry340(b,screen)&&!out.anchors.isEmpty()){
   Rect expanded=new Rect(b);expanded.union(out.anchors);
   if(panelGeometry340(expanded,screen)&&((b.centerX()<screen.centerX())==(expanded.centerX()<screen.centerX())))b.set(expanded);
  }
  if(!panelGeometry340(b,screen)){
   int side=panelSide341(screen.width(),out.anchors.left-screen.left,out.anchors.right-screen.left,out.header,out.control);
   if(side==0&&out.header&&!out.headerBounds.isEmpty()&&out.marker&&(win==null||win.isActive()||win.isFocused())){
    side=panelSide341(screen.width(),out.headerBounds.left-screen.left,out.headerBounds.right-screen.left,true,true);
    if(side!=0&&!out.anchors.isEmpty()&&(side<0?out.anchors.right>screen.left+screen.width()*.56f:out.anchors.left<screen.left+screen.width()*.44f))side=0;
   }
   if(side==0){panelReject340++;panelLast341="原廠標頭／控制項無單側一致範圍 "+out.anchors.toShortString();return null;}
   int reserve=Math.round(screen.width()*.56f);
   b.set(side<0?screen.left:screen.right-reserve,screen.top,side<0?screen.left+reserve:screen.right,screen.bottom);
   panelFallback341++;
  }
  b.inset(-dp(16),-dp(16));if(!b.intersect(screen))return null;
  if(b.centerX()<screen.centerX())leftPanel347++;else rightPanel347++;panelLast341="驗證 "+b.toShortString();panelGate342="局部面板已確認";
  return b;
 }
 // Only a narrow, verified SystemUI navigation/taskbar window may be ignored.
 private boolean edgeBar324(Rect b,Rect screen){
  if(b.isEmpty()||!screen.contains(b))return false;
  boolean bottom=b.bottom>=screen.bottom-dp(8)&&b.height()<=dp(112)&&b.width()>=screen.width()*0.55f;
  boolean side=(b.left<=screen.left+dp(8)||b.right>=screen.right-dp(8))&&b.width()<=dp(112)&&b.height()>=screen.height()*0.55f;
  return bottom||side;
 }
 // An inactive edge strip cannot suppress unrelated launcher labels. Never color inside it.
 static boolean edgeGeometry325(int w,int h,int l,int t,int r,int b,int maxDepth,int tolerance){
  if(w<=0||h<=0||l<0||t<0||r>w||b>h||r<=l||b<=t)return false;
  int bw=r-l,bh=b-t;
  boolean bottom=b>=h-tolerance&&bh<=maxDepth&&bw>=w*.85f;
  boolean side=(l<=tolerance||r>=w-tolerance)&&bw<=maxDepth&&bh>=h*.85f;
  return (bottom||side)&&(long)bw*bh*100<=(long)w*h*13;
 }
 private boolean inactiveEdge325(Rect b,Rect s){return edgeGeometry325(s.width(),s.height(),b.left-s.left,b.top-s.top,b.right-s.left,b.bottom-s.top,dp(112),dp(8));}
 private static boolean barId324(String v){return v.equals("navigation_bar_frame")||v.equals("navigation_bar")||v.equals("nav_bar")||v.equals("taskbar")||v.equals("taskbar_view")||v.equals("taskbar_container")||v.equals("taskbar_root");}
 private boolean systemBar324(AccessibilityWindowInfo win){
  AccessibilityNodeInfo n=win.getRoot();if(n==null)return false;
  try{
   if(!"com.android.systemui".equals(str(n.getPackageName())))return false;
   if(barId324(id(n)))return true;
   for(int i=0;i<Math.min(n.getChildCount(),12);i++){AccessibilityNodeInfo child=n.getChild(i);if(child==null)continue;
    try{if("com.android.systemui".equals(str(child.getPackageName()))&&barId324(id(child)))return true;}finally{child.recycle();}
   }
   return false;
  }finally{n.recycle();}
 }
 private Rect displayBounds323(){
  Point size=new Point();wm.getDefaultDisplay().getRealSize(size);
  if(size.x>0&&size.y>0)return new Rect(0,0,size.x,size.y);
  return new Rect(wm.getCurrentWindowMetrics().getBounds());
 }
 private String geometry323(){try{return displayBounds323().toShortString()+"|"+wm.getDefaultDisplay().getRotation()+"|"+service.getResources().getConfiguration().densityDpi;}catch(Exception e){return "";}}
 // Only traverse launcher-owned structural nodes. Hosted content is a hard boundary.
 private boolean widgetWrapper326(String id,String cls){
  return (widgetShell(id)||cls.contains("widgetcell")||cls.contains("widgetwrapper")||cls.contains("widgetitemview")||cls.contains("widgetframe"))&&!cls.contains("appwidgethostview");
 }
 private void hostBounds326(AccessibilityNodeInfo n,Rect hosted,int depth){
  if(n==null||depth>4)return;
  String ni=id(n),nc=str(n.getClassName()).toLowerCase(Locale.ROOT);
  if(!launcher(n)||(widgetBody(ni,nc)&&!widgetWrapper326(ni,nc))){
   Rect q=new Rect();n.getBoundsInScreen(q);if(!q.isEmpty())hosted.union(q);return;
  }
  for(int j=0;j<Math.min(n.getChildCount(),24);j++){AccessibilityNodeInfo child=n.getChild(j);if(child==null)continue;try{hostBounds326(child,hosted,depth+1);}finally{child.recycle();}}
 }
 private boolean compactText326(AccessibilityNodeInfo n,Rect q){
  String value=str(n.getText()).trim();
  return !value.isEmpty()&&!value.contains("\n")&&value.length()<=50&&q.height()>=dp(7)&&q.height()<=dp(36)&&q.width()>=dp(10)&&q.width()<=dp(240);
 }
 private void widgetCaptions326(AccessibilityNodeInfo n,Scene s,Rect hosted,int depth){
  if(n==null||depth>4||!launcher(n)||!n.isVisibleToUser()||s.visited++>=MAX_NODES324)return;
  String ni=id(n),nc=str(n.getClassName()).toLowerCase(Locale.ROOT);
  if(widgetBody(ni,nc)&&!widgetWrapper326(ni,nc))return;
  Rect q=new Rect();n.getBoundsInScreen(q);
  boolean below=!hosted.isEmpty()&&q.top>=hosted.bottom&&q.top-hosted.bottom<=dp(40)&&q.left<hosted.right&&q.right>hosted.left&&!Rect.intersects(q,hosted);
  if((widgetTitle(ni)&&(hosted.isEmpty()||below))||(below&&(genericTitle324(ni)||compactText326(n,q)))){
   addLabel323(n,s,3,widgetTitle(ni)?ni:"widget_caption");widgetChildren324++;return;
  }
  for(int j=0;j<Math.min(n.getChildCount(),24);j++){AccessibilityNodeInfo child=n.getChild(j);if(child==null)continue;try{widgetCaptions326(child,s,hosted,depth+1);}finally{child.recycle();}}
 }
 private void folderCaptions326(AccessibilityNodeInfo n,Scene s,Rect parent,int depth){
  if(n==null||depth>3||!launcher(n)||!n.isVisibleToUser()||s.visited++>=MAX_NODES324)return;
  String ni=id(n),nc=str(n.getClassName()).toLowerCase(Locale.ROOT);
  if(widgetBody(ni,nc)||widgetWrapper326(ni,nc))return;
  Rect q=new Rect();n.getBoundsInScreen(q);
  if(parent.contains(q)&&q.height()<=dp(36)&&(folderLabel(ni)||genericTitle324(ni)||compactText326(n,q)&&q.top>=parent.bottom-dp(36))){
   addLabel323(n,s,2,"folder_label");folderChildren324++;return;
  }
  for(int j=0;j<Math.min(n.getChildCount(),24);j++){AccessibilityNodeInfo child=n.getChild(j);if(child==null)continue;try{folderCaptions326(child,s,parent,depth+1);}finally{child.recycle();}}
 }
 private boolean below327(Rect label,Rect anchor,int gap){
  return !anchor.isEmpty()&&label.top>=anchor.bottom-dp(2)&&label.top-anchor.bottom<=gap&&Math.abs(label.centerX()-anchor.centerX())<=dp(24)&&label.width()<=anchor.width()+dp(24);
 }
 private void anchor327(ArrayList<Rect> list,Rect b,Scene s){
  if(!b.isEmpty()&&s.bounds.contains(b)&&b.width()>=dp(24)&&b.height()>=dp(24)&&list.size()<64&&!list.contains(b))list.add(new Rect(b));
 }
 private void resolveSibling327(Scene s){
  for(Candidate c:s.loose327){
   int role=-1;
   for(Rect a:s.widgetAnchors327)if(below327(c.box,a,dp(44))){role=3;break;}
   if(role<0)for(Rect a:s.folderAnchors327)if(below327(c.box,a,dp(32))){role=2;break;}
   if(role<0||!prefs.getBoolean(PREFIX+(role==2?"folders":"widgets"),true))continue;
   boolean occupied=false;
   for(Candidate old:s.labels)if(Rect.intersects(old.box,c.box)){occupied=true;break;}
   for(Rect a:s.widgetAnchors327)if(Rect.intersects(a,c.box)){occupied=true;break;}
   for(Rect a:s.barExclusions)if(Rect.intersects(a,c.box)){occupied=true;break;}
   if(!occupied&&s.labels.size()<96){s.labels.add(new Candidate(c.box,c.name,role,c.exact,true));s.roles[role]++;if(c.exact){s.exact++;s.exactRoles[role]++;}sibling327++;}
  }
  resolveWidget329(s);
  folderAnchor327=s.folderAnchors327.size();widgetAnchor327=s.widgetAnchors327.size();
 }
 // One UI exposes the native calendar caption as a launcher-owned sibling label/TextView.
 // Accept only its own text rectangle adjacent to a verified hosted widget.
 private void collectWidget329(AccessibilityNodeInfo n,Scene s){
  if(s.widgetText329.size()>=16||n.isEditable())return;
  Rect node=new Rect();n.getBoundsInScreen(node);
  String value=str(n.getText()).trim();
  if(value.isEmpty())value=str(n.getContentDescription()).trim();
  if(s.widgetDebug329.size()<8)s.widgetDebug329.add("label="+node.toShortString()+" text="+(!value.isEmpty()));
  if(value.isEmpty()||value.length()>50||value.contains("\n")||!s.bounds.contains(node)||node.height()<dp(5)||node.height()>dp(60))return;
  Rect b=characters(n,value,node);boolean exact=b!=null;
  if(!exact){
   Paint measure=new Paint(Paint.ANTI_ALIAS_FLAG);measure.setTypeface(Typeface.create("sans-serif",Typeface.NORMAL));measure.setTextSize(dp(13));
   int half=Math.min(dp(80),Math.max(dp(12),Math.round(measure.measureText(value)/2f)+dp(8)));
   b=new Rect(Math.max(node.left,node.centerX()-half),node.top,Math.min(node.right,node.centerX()+half),node.bottom);
  }
  if(b.width()>=dp(5)&&b.height()>=dp(5)&&b.height()<=dp(40)&&b.width()<=dp(240)&&s.bounds.contains(b))
   s.widgetText329.add(new Candidate(b,value,3,exact,true));
 }
 static boolean widgetGap329(int l,int t,int r,int b,int al,int at,int ar,int ab,int maxGap,int tolerance){
  return r>l&&b>t&&ar>al&&ab>at&&t>=ab&&t-ab<=maxGap&&Math.abs((long)l+r-al-ar)<=2L*tolerance&&r-l<=ar-al+2*tolerance;
 }
 private void resolveWidget329(Scene s){
  for(Candidate c:s.widgetText329){
   boolean near=false,blocked=false;
   for(Rect a:s.widgetAnchors327){
    if(widgetGap329(c.box.left,c.box.top,c.box.right,c.box.bottom,a.left,a.top,a.right,a.bottom,dp(52),dp(32)))near=true;
    if(Rect.intersects(a,c.box))blocked=true;
   }
   if(s.widgetDebug329.size()<16)s.widgetDebug329.add("caption="+c.box.toShortString()+" exact="+c.exact+" near="+near+" overlapsHost="+blocked);
   if(!near||blocked||!prefs.getBoolean(PREFIX+"widgets",true))continue;
   for(Rect a:s.barExclusions)if(Rect.intersects(a,c.box))blocked=true;
   for(Candidate old:s.labels)if(Rect.intersects(old.box,c.box))blocked=true;
   if(!blocked&&s.labels.size()<96){s.labels.add(c);s.roles[3]++;if(c.exact){s.exact++;s.exactRoles[3]++;}widgetChildren324++;}
  }
  widgetGeometry329=s.widgetDebug329+" hosts="+s.widgetAnchors327;
 }
 private void walk(AccessibilityNodeInfo n,Scene s,boolean inDrawer,int depth){
  if(n==null||depth>24||s.visited++>=MAX_NODES324||s.labels.size()>=96||!n.isVisibleToUser()||!launcher(n))return;
  String id=id(n),cls=str(n.getClassName()).toLowerCase(Locale.ROOT);
  boolean apps=inDrawer||drawer(id,cls);if(apps)s.drawer343=true;
  if(s.structural328.size()<36){String key=(id.isEmpty()?"<no-id>":id)+" / "+cls.substring(cls.lastIndexOf('.')+1);if(key.matches("[a-z0-9_<> /.-]{1,140}"))s.structural328.put(key,s.structural328.getOrDefault(key,0)+1);}

  if(!apps&&id.equals("label")&&cls.endsWith("textview"))collectWidget329(n,s);
  // Only direct, explicit launcher-owned captions in a recognized wrapper.
  if((widgetShell(id)||cls.contains("widgetcell")||cls.contains("widgetwrapper")||cls.contains("widgetitemview")||cls.contains("widgetframe"))&&!cls.contains("appwidgethostview")){
   Rect hosted=new Rect();boolean hasHost=false;
   for(int i=0;i<n.getChildCount();i++){AccessibilityNodeInfo child=n.getChild(i);if(child==null)continue;
    try{if(widgetBody(id(child),str(child.getClassName()).toLowerCase(Locale.ROOT))||!launcher(child)){Rect q=new Rect();child.getBoundsInScreen(q);if(!q.isEmpty()){hosted.union(q);hasHost=true;}}}finally{child.recycle();}
   }
   for(int i=0;i<n.getChildCount()&&s.visited<MAX_NODES324;i++){
    AccessibilityNodeInfo child=n.getChild(i);if(child==null)continue;
    try{
     if(launcher(child)&&child.isVisibleToUser()){
      String cid=id(child);Rect q=new Rect();child.getBoundsInScreen(q);
      if(widgetTitle(id(child))||hasHost&&genericTitle324(cid)&&q.height()<=dp(36)&&q.top>=hosted.bottom&&q.top-hosted.bottom<=dp(40)&&q.left<hosted.right&&q.right>hosted.left&&!Rect.intersects(q,hosted)){addLabel323(child,s,3,cid);widgetChildren324++;}
     }
    }finally{child.recycle();}
   }
   Rect actualHost=new Rect();hostBounds326(n,actualHost,0);if(!actualHost.isEmpty())hosted.set(actualHost);
   anchor327(s.widgetAnchors327,hosted,s);
   for(int j=0;j<Math.min(n.getChildCount(),24);j++){AccessibilityNodeInfo child=n.getChild(j);if(child==null)continue;try{widgetCaptions326(child,s,hosted,0);}finally{child.recycle();}}
   return;
  }
  if(widgetBody(id,cls)){Rect b=new Rect();n.getBoundsInScreen(b);anchor327(s.widgetAnchors327,b,s);return;}
  if(!apps&&s.loose327.size()<96&&!n.isEditable()&&!appIcon(id,cls)&&!folder(id,cls)&&!widgetTitle(id)){
   Rect q=new Rect();n.getBoundsInScreen(q);
   if(s.bounds.contains(q)&&compactText326(n,q)){
    String value=str(n.getText()).trim();
    s.loose327.add(new Candidate(q,value,0,false,true));
   }
  }
  // Hosted widget contents are never traversed.
  if(widgetBody(id,cls))return;
  boolean folderNode=folder(id,cls)||(appIcon(id,cls)&&(semanticFolder324(str(n.getContentDescription()))||str(n.getContentDescription()).matches("(?is).*(?:資料夾|文件夾|folder)[,，、:： ]*(?:[0-9]+\\s*(?:個|項|apps?|items?)?).*")));
  int role=widgetTitle(id)?3:folderNode?2:appIcon(id,cls)?(apps?1:0):-1;
  if(folderNode){
   Rect folderBox=new Rect();n.getBoundsInScreen(folderBox);if(folderBox.width()<=dp(240)&&folderBox.height()<=dp(180))anchor327(s.folderAnchors327,folderBox,s);
   for(int i=0;i<n.getChildCount();i++){AccessibilityNodeInfo child=n.getChild(i);if(child==null)continue;
    try{String cid=id(child);Rect q=new Rect();child.getBoundsInScreen(q);
     if(launcher(child)&&child.isVisibleToUser()&&(folderLabel(cid)||genericTitle324(cid))&&q.height()<=dp(36)){addLabel323(child,s,2,cid);folderChildren324++;}
    }finally{child.recycle();}
   }
  }
  if(folderNode&&(id.equals("folder_icon")||cls.contains("foldericon")||appIcon(id,cls))){
   Rect parent=new Rect();n.getBoundsInScreen(parent);
   if(parent.height()<=dp(180)&&parent.width()<=dp(240)){
    for(int j=0;j<Math.min(n.getChildCount(),24);j++){AccessibilityNodeInfo child=n.getChild(j);if(child==null)continue;try{folderCaptions326(child,s,parent,0);}finally{child.recycle();}}
   }
  }
  if(role>=0)addLabel323(n,s,role,id);
  for(int i=0;i<n.getChildCount()&&s.visited<MAX_NODES324&&s.labels.size()<96;i++){AccessibilityNodeInfo child=n.getChild(i);if(child==null)continue;try{walk(child,s,apps,depth+1);}finally{child.recycle();}}
 }
 private void addLabel323(AccessibilityNodeInfo n,Scene s,int role,String id){
  if(s.labels.size()>=96||n.isEditable()||!prefs.getBoolean(PREFIX+new String[]{"icons","drawer","folders","widgets"}[role],true))return;
  String value=str(n.getText()).trim();
  if(value.isEmpty()&&((role!=3&&(!explicitLabel(id)||role==2))||(role==3&&widgetTitle(id)))){
   value=str(n.getContentDescription()).trim();
   if(role==2)value=value.replaceFirst("(?i)^(?:資料夾|文件夾|folder)[:：,， ]+","").replaceFirst("(?i)[,，、 ]+(?:資料夾|文件夾|folder)$","").trim();
  }
  Rect node=new Rect();n.getBoundsInScreen(node);
  if(value.isEmpty()||value.length()>50||value.contains("\n")||node.width()<dp(10)||node.height()<dp(8)||node.height()>dp(180)||!s.bounds.contains(node)||!s.screen.contains(node)){reject327[role]++;return;}
  if(node.width()>dp(240)&&role<2){reject327[role]++;return;}
  Rect chars=characters(n,value,node);
  Rect[] glyphs=lastGlyphs345;
  if(landscape345&&unsafeGlyph345){landRejected345++;landFallback346++;chars=null;glyphs=null;}
  boolean exact=chars!=null,compact=(explicitLabel(id)||role==2||role==3&&genericTitle324(id))&&node.height()<=dp(36);
  Rect b=exact?chars:compact?new Rect(node):null;
  if(b!=null&&!exact&&role>=2&&b.width()>dp(160)){int mid=b.centerX();b.left=mid-dp(80);b.right=mid+dp(80);}
  if(b==null&&role!=3&&node.height()>=dp(42)&&node.height()<=dp(180))b=new Rect(node.left,node.bottom-dp(role==2?32:26),node.right,node.bottom);
  if(b==null||b.height()<dp(7)||b.height()>dp(40)||b.width()>dp(240)||b.width()*b.height()>90000){reject327[role]++;return;}
  final Rect target=b;
  if(s.barExclusions.stream().anyMatch(q->Rect.intersects(q,target)))return;
  for(int i=s.labels.size()-1;i>=0;i--){
   Candidate old=s.labels.get(i);if(!Rect.intersects(old.box,target))continue;
   if((old.role==role&&(exact&&!old.exact||compact&&!old.exact&&!old.compact))||(role>=2&&old.role<2&&(exact||compact))){s.labels.remove(i);s.roles[old.role]--;if(old.exact){s.exact--;s.exactRoles[old.role]--;}}
   else return;
  }
  Candidate candidate345=new Candidate(b,value,role,exact,compact);if(exact&&landscape345)candidate345.glyphs345=glyphs;s.labels.add(candidate345);s.roles[role]++;if(exact){s.exact++;s.exactRoles[role]++;}
 }
 private Rect characters(AccessibilityNodeInfo n,String value,Rect node){
  lastGlyphs345=null;unsafeGlyph345=false;
  if(!value.equals(str(n.getText())))return null;
  String offsetKey=profile330+"|"+id(n)+"|"+str(n.getClassName())+"|"+value+"|"+node.width()+"x"+node.height();
  if(!precise330&&!landscape345){Rect saved=offsets330.get(offsetKey);if(saved!=null){Rect moved=new Rect(saved);moved.offset(node.left,node.top);if(node.contains(moved)){offsetHits330++;return moved;}}offsetMiss330++;}

  String k=AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_KEY;
  try{
   Bundle b=new Bundle();b.putInt(AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_ARG_START_INDEX,0);b.putInt(AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_ARG_LENGTH,value.length());
   if(!n.refreshWithExtraData(k,b))return null;
   if(landscape345){Rect live=new Rect();n.getBoundsInScreen(live);if(!node.equals(live)||!value.equals(str(n.getText()))){unsafeGlyph345=true;return null;}}
   Parcelable[] arr=n.getExtras().getParcelableArray(k);if(arr==null||arr.length!=value.length())return null;
   Rect union=new Rect();int count=0;ArrayList<Rect> glyphs=new ArrayList<>();
   for(int i=0;i<arr.length;i++){
    if(Character.isWhitespace(value.charAt(i)))continue;
    if(!(arr[i] instanceof RectF)){if(landscape345)unsafeGlyph345=true;return null;}
    Rect q=new Rect();((RectF)arr[i]).roundOut(q);
    if(q.isEmpty()||!node.contains(q)||q.height()>dp(34)){if(landscape345)unsafeGlyph345=true;return null;}
    if(landscape345&&Character.isLetterOrDigit(value.charAt(i)))glyphs.add(new Rect(q));
    if(count++==0)union.set(q);else union.union(q);
   }
   if(count==0||union.height()>dp(38)){if(landscape345)unsafeGlyph345=true;return null;}
   union.inset(-dp(1),-dp(1));if(!union.intersect(node))return null;
   if(landscape345){
    for(Rect q:glyphs)q.offset(-union.left,-union.top);
    lastGlyphs345=glyphs.toArray(new Rect[0]);landExact345++;
   }
   Rect relative=new Rect(union);relative.offset(-node.left,-node.top);offsets330.put(offsetKey,relative);
   while(offsets330.size()>512){Iterator<String> it=offsets330.keySet().iterator();it.next();it.remove();}
   return union;
  }catch(Exception ex){return null;}
 }
 void event(AccessibilityEvent e){
  if(!prefs.getBoolean(ENABLE,false))return;
  if(!allowed()){suspend331();return;}
  if(suspended331)resume331();
  int type=e.getEventType();String pkg=str(e.getPackageName());
  if(overlayEvent350(e)){windowSelf350++;return;}
  if(type==AccessibilityEvent.TYPE_VIEW_SCROLLED&&LAUNCHER.equals(pkg)){
    AccessibilityNodeInfo src=e.getSource();boolean real=false;
    try{real=launcher(src)&&LauncherFramePolicy351.knownScroll(id(src));}finally{if(src!=null)src.recycle();}
    if(drawerVisible343)drawerEvents343++;
    if(real){invalidatePanelHome346();startMotion342(e.getEventTime());refresh();}
    else{unconfirmedScroll351++;contentDirty347=true;if(layer!=null){layer.setVisibility(View.INVISIBLE);layer.invalidate();}refresh();}
   }
   else if(type==AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED||type==AccessibilityEvent.TYPE_WINDOWS_CHANGED){
   AccessibilityNodeInfo root=activeRoot347();boolean home=false,ui340=false,unknown=root==null;try{home=launcher(root);ui340=systemUi340(root);}finally{if(root!=null)root.recycle();}
   if(unknown&&retryFocus351())return;
   if(!home&&!ui340){if(root!=null)invalidatePanelHome346();lastHome343=null;panelProbeUntil340=0;pause330();return;}
   clearFocusRetry351();
   if(ui340||partialShown340||"com.android.systemui".equals(pkg)){
    panelEvents341++;panelProbeUntil340=SystemClock.uptimeMillis()+1600;
    // Ignore duplicate accessibility-overlay/window notifications while a verified shade is open.
    boolean recheck=!partialShown340||type==AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED&&"com.android.systemui".equals(pkg)&&e.getWindowId()!=panelWindow343;
    if(recheck){panelDirty340=true;if(layer!=null)layer.invalidate();}
    else panelKeep343++;
   }
   // Revalidate panel geometry before rendering the next partial frame.
   // Launcher can publish redundant state changes without moving labels.
   refresh();
  }else if(type==AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED&&LAUNCHER.equals(pkg)){
    lastEvent326=e.getEventTime();
    AccessibilityNodeInfo source=e.getSource();boolean workspace=false,drawerEvent=false,pageSignal=false;
    try{workspace=launcher(source)&&workspaceMotion342(id(source))&&(e.getContentChangeTypes()&AccessibilityEvent.CONTENT_CHANGE_TYPE_SUBTREE)!=0;drawerEvent=drawerEvent343(source,e);pageSignal=launcher(source)&&pageSignal350(id(source));}finally{if(source!=null)source.recycle();}
    if((workspace||drawerEvent||pageSignal)&&!partialShown340){if(drawerEvent)drawerEvents343++;if(workspace)workspaceEvents342++;
     if(pageSignal&&!settling342){contentDirty347=true;if(layer!=null){layer.setVisibility(View.INVISIBLE);layer.invalidate();}}
     contentMotion344(e.getEventTime());
    }
    refresh();
   }
  else if((type==AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED||type==AccessibilityEvent.TYPE_VIEW_SCROLLED)&&"com.android.systemui".equals(pkg)){
    long now=SystemClock.uptimeMillis();
    if(partialShown340||now<panelProbeUntil340){if(partialShown340)panelProbeUntil340=now+1600;refresh();}
    else if((!ink.isEmpty()||lastHome343!=null||panelHome346!=null)&&now-lastUiProbe341>=160){
     lastUiProbe341=now;
     AccessibilityNodeInfo active=service.getRootInActiveWindow();boolean ui=false;try{ui=systemUi340(active);}finally{if(active!=null)active.recycle();}
     AccessibilityNodeInfo source=e.getSource();boolean shade=false;try{if(systemUi340(source)){String key=id(source);shade=shadeContainer340(key)||shadeAnchor340(key);}}finally{if(source!=null)source.recycle();}
     if(ui||shade){panelEvents341++;panelProbeUntil340=now+1200;panelDirty340=true;if(layer!=null)layer.invalidate();refresh();}
    }
   }
 }
 void refresh(){if(!allowed()){suspend331();return;}if(suspended331)resume331();if(h.hasCallbacks(retry329)){h.removeCallbacks(retry329);delayedPreempt329++;}if(!h.hasCallbacks(scanTask)){long wait=Math.max(0,32-(SystemClock.uptimeMillis()-lastScan330));if(wait==0)h.post(scanTask);else h.postDelayed(scanTask,wait);}}
 private void defer329(long delay){h.removeCallbacks(retry329);h.postDelayed(retry329,Math.max(1,delay));}
 private void motionProbe329(){if(!allowed()||motionBudget329--<=0||SystemClock.uptimeMillis()>motionUntil329)return;refresh();h.postDelayed(motion329,48);}
 void geometryChanged(){String g=geometry323();if(!g.equals(lastGeometry)){invalidatePanelHome346();lastHome343=null;lastGeometry=g;pause330();}refresh();}
 void preferenceChanged(){hide();refresh();}
 void colorChanged(){if(layer!=null)layer.invalidate();}
 // Screen-off removes the overlay and invalidates old screenshot work immediately.
 // Only previously verified launcher glyph masks and relative geometry survive a short lock in RAM.
 void screenOff331(){screenOff331=true;suspend331();}
 void wake331(){
  screenOff331=false;
  if(!prefs.getBoolean(ENABLE,false)){hide();return;}
  if(!allowed()){suspend331();return;}
  if(suspended331)resume331();
  refresh();
 }
 private void suspend331(){
  invalidatePanelHome346();lastHome343=null;panelProbeUntil340=0;
  if(!prefs.getBoolean(ENABLE,false)||Build.VERSION.SDK_INT<34){hide();return;}
  if(!suspended331){
   suspended331=true;lockedAt331=SystemClock.elapsedRealtime();
   lockCacheKB331=cacheBytes326/1024;lockOffsetCount331=offsets330.size();
   h.removeCallbacks(wakeProbe331);h.removeCallbacks(expire331);
   reset326(false);h.postDelayed(expire331,LOCK_CACHE_TTL331);
  }else if(layer!=null||busy){reset326(false);}
 }
 private void expireLocked331(){
  if(!suspended331)return;
  if(cacheBytes326>0||!offsets330.isEmpty()){clearCache326();expired331++;}
 }
 private void resume331(){
  if(!allowed()||!suspended331)return;
  if(lockedAt331>=0&&SystemClock.elapsedRealtime()-lockedAt331>=LOCK_CACHE_TTL331)expireLocked331();
  suspended331=false;lockedAt331=-1;h.removeCallbacks(expire331);
  wakeAt331=SystemClock.uptimeMillis();warmUntil331=wakeAt331+700;
  firstSwipe331=-1;wakePublish331=-1;swipePublish331=-1;unlockCount331++;
  warmAttempts331=0;lastScan330=0;motionUntil329=0;precise330=offsets330.isEmpty();
  shown="";pending="";
  h.removeCallbacks(wakeProbe331);h.post(wakeProbe331);
 }
 private void wakeProbe331(){
  if(!allowed()||suspended331||warmAttempts331>=5)return;
  warmAttempts331++;
  if(ink.isEmpty()||warmAttempts331==1)refresh();
  if(warmAttempts331<5&&ink.isEmpty())h.postDelayed(wakeProbe331,80L*warmAttempts331);
  else{h.removeCallbacks(settle330);h.postDelayed(settle330,240);}
 }
 void hide(){invalidatePanelHome346();lastHome343=null;panelProbeUntil340=0;h.removeCallbacks(wakeProbe331);h.removeCallbacks(expire331);suspended331=false;lockedAt331=-1;wakeAt331=-1;warmUntil331=0;reset326(true);}
 private void pause330(){if(!allowed()){suspend331();return;}softPauses330++;reset326(false);}
 private void reset326(boolean clear){clearFocusRetry351();repairAt350=0;repairIdentity350="";repairRounds350=0;drawComplete350=false;lastGeometryEmpty349=false;stablePage348="";movingPage348="";movingAt348=0;contentDirty347=false;motionEvent344=0;h.removeCallbacks(watch343);drawerVisible343=false;stableIdentity343="";panelWindow343=-1;if(clear)lastHome343=null;settling342=false;settleIdentity342="";settleAt342=0;partialShown340=false;panelDirty340=false;h.removeCallbacks(scanTask);h.removeCallbacks(retry329);h.removeCallbacks(motion329);h.removeCallbacks(settle330);motionBudget329=0;motionUntil329=0;precise330=true;serial++;busy=false;pending="";shown="";retries=0;removeLayer();if(clear)clearCache326();}
 private void clearMotion328(){
  h.removeCallbacks(scanTask);serial++;busy=false;pending="";shown="";retries=0;
  for(Ink i:ink)i.mask.recycle();ink.clear();
  if(layer!=null){layerKeeps328++;layer.invalidate();}
 }
 private void clearCache326(){for(Bitmap b:cache326.values())b.recycle();cache326.clear();offsets330.clear();cacheBytes326=0;cacheFrame326="";}
 private String shapeKey326(Candidate c){return c.role+"|"+c.name+"|"+c.box.width()+"|"+c.box.height()+"|"+c.exact+"|"+c.compact+(c.exact?"":"|"+c.box.toShortString());}
 private String profileKey330(Scene s,Candidate c){return s.profile+"|"+shapeKey326(c)+((c.exact||c.compact)?"":"|stablePage348|"+s.identity());}
 private void cacheInk326(Scene scene,Candidate c,Bitmap mask){
  if(scene.partial340)return;
  cacheFrame326=scene.frame();
  int bytes=mask.getByteCount();if(bytes>CACHE_LIMIT326)return;
  String k=profileKey330(scene,c);Bitmap copy=mask.copy(Bitmap.Config.ARGB_8888,false);if(copy==null)return;
  Bitmap old=cache326.put(k,copy);if(old!=null){cacheBytes326-=old.getByteCount();old.recycle();}
  cacheBytes326+=copy.getByteCount();
  while(cacheBytes326>CACHE_LIMIT326||cache326.size()>512){Iterator<Bitmap> it=cache326.values().iterator();Bitmap victim=it.next();cacheBytes326-=victim.getByteCount();it.remove();victim.recycle();}
 }
 private void reuse326(Scene scene){
  cacheFrame326=scene.frame();
  ArrayList<Ink> found=new ArrayList<>();
  for(Candidate c:scene.labels){
   if(scene.partial340&&panelHome346!=null&&panelHome346.frame().equals(scene.frame())&&!ink.stream().anyMatch(i->i.key.equals(c.key()))){
    Bitmap pinned=pinned347.get(c.key());
    if(pinned!=null){Bitmap copy=pinned.copy(Bitmap.Config.ARGB_8888,false);if(copy!=null){found.add(new Ink(c,copy));pinnedHits347++;continue;}}
   }
   if((scene.partial340&&!c.exact&&!c.compact)||ink.stream().anyMatch(i->i.key.equals(c.key())))continue;
   Bitmap cached=cache326.get(profileKey330(scene,c));if(cached==null)continue;
   Bitmap copy=cached.copy(Bitmap.Config.ARGB_8888,false);if(copy!=null){found.add(new Ink(c,copy));cacheHits326++;if(!c.exact&&!c.compact)localCache348++;}
  }
  if(!found.isEmpty()){publish323(scene,found);lastPublish326=SystemClock.uptimeMillis();if(firstPublish328<0&&scanEvent328>0)firstPublish328=Math.max(0,lastPublish326-scanEvent328);}
 }
 private void removeLayer(){if(layer!=null){try{wm.removeViewImmediate(layer);}catch(Exception ignored){}layer=null;}for(Ink i:ink)i.mask.recycle();ink.clear();inkFrame="";}
 private void retain323(Scene scene){
  renderRotation345=scene.rotation;
  if(!scene.frame().equals(inkFrame)){removeLayer();inkFrame=scene.frame();return;}
  if(layer!=null&&SystemClock.uptimeMillis()<=motionUntil329)layerKeeps328++;
  HashSet<String> valid=new HashSet<>();for(Candidate c:scene.labels)valid.add(c.key());
  for(Iterator<Ink> it=ink.iterator();it.hasNext();){Ink i=it.next();if(!valid.contains(i.key)){i.mask.recycle();it.remove();}else kept323++;}
  if(layer!=null)layer.invalidate();
 }
 private void publish323(Scene scene,ArrayList<Ink> found){
  retain323(scene);
  for(Ink fresh:found){
   for(Iterator<Ink> it=ink.iterator();it.hasNext();){Ink old=it.next();if(old.key.equals(fresh.key)){it.remove();old.mask.recycle();break;}}
   ink.add(fresh);replaced323++;
  }
  boolean newlyPublished331=!found.isEmpty();found.clear();
  pinHome347(scene);
  if(!ink.isEmpty()){if(layer==null)attach();else {layer.setVisibility(View.VISIBLE);layer.invalidate();}}
  if(newlyPublished331&&layer!=null){long at=SystemClock.uptimeMillis();if(motionEvent344>0&&restoreMs344<0&&!scene.partial340){restoreMs344=Math.max(0,at-motionEvent344);lastFirst348=restoreMs344;restored344++;}if(wakeAt331>=0&&wakePublish331<0)wakePublish331=Math.max(0,at-wakeAt331);if(firstSwipe331>=0&&swipePublish331<0)swipePublish331=Math.max(0,at-firstSwipe331);}
 }
 private void scan(){
  Scene scene;long scanStart=SystemClock.uptimeMillis();lastScan330=scanStart;fastScans329++;
   if(scanStart<motionUntil329){defer329(motionUntil329-scanStart);return;}
  if(allowed()&&scanStart<warmUntil331&&!offsets330.isEmpty()&&warmAttempts331<5)precise330=false;
  scanEvent328=lastEvent326;eventQueue328=scanEvent328>0?Math.max(0,scanStart-scanEvent328):-1;
  try{scene=current();}catch(Exception ex){pause330();return;}
  scanMs328=SystemClock.uptimeMillis()-scanStart;
  if(scene==null){
   if(gate324.equals("目前焦點根節點未就緒")&&retryFocus351())return;
   boolean retry=partialShown340||SystemClock.uptimeMillis()<panelProbeUntil340;
   pause330();if(retry&&SystemClock.uptimeMillis()<panelProbeUntil340){panelRetry343++;defer329(110);}return;
  }
  clearFocusRetry351();
  if(!scene.partial340&&pageMoving348(scene)){
    transitionWait348++;
    if(!settling342)startMotion342(SystemClock.uptimeMillis());
    if(layer!=null)layer.setVisibility(View.INVISIBLE);
    defer329(64);return;
   }
   String identity=scene.identity();
   if(!scene.partial340&&!settling342&&!stableIdentity343.isEmpty()&&!identity.equals(stableIdentity343)){
    if(samePageDelta351(scene)){
     // Preserve only unchanged, exactly matching label keys; changed labels use fresh masks.
     serial++;busy=false;pending="";shown="";retries=0;
     retain323(scene);
    }else{
     hardChanges351++;
     if(drawerVisible343||scene.drawer343)drawerChanges343++;if(contentDirty347)changedContent347++;invalidatePanelHome346();drawerVisible343=scene.drawer343;startMotion342(SystemClock.uptimeMillis());defer329(motionGap344());return;
    }
   }
   if(settling342&&!scene.partial340){
    long at=SystemClock.uptimeMillis();
    if(!identity.equals(settleIdentity342)){
     settleIdentity342=identity;settleAt342=at;
     boolean hot=hotScene344(scene);settleGap344=landscapeScene345(scene)?(hot?LAND_HOT345:LAND_COLD345):(hot?STABLE_HOT344:STABLE_COLD344);
     if(hot)hotChecks344++;else coldChecks344++;
     defer329(settleGap344);return;
    }
    if(at-settleAt342<settleGap344){defer329(settleGap344-(at-settleAt342));return;}
    settling342=false;settleIdentity342="";stableChecks342++;
   }else if(scene.partial340){settling342=false;settleIdentity342="";}
   if(contentDirty347){contentDirty347=false;unchangedContent347++;}
   if(!scene.partial340){
    drawerVisible343=scene.drawer343;stableIdentity343=identity;
    if(!scene.labels.isEmpty())lastHome343=scene;
    stablePage348=scene.page348==null?"":scene.page348.key();lastGeometryEmpty349=stablePage348.isEmpty();lastPage348=stablePage348;lastPageCheck348=SystemClock.uptimeMillis();rememberPanelHome346(scene);
    if(drawerVisible343)lastDrawerReport343=(scene.inner?"內螢幕":"外螢幕")+"／候選 "+scene.labels.size()+"／結構 "+scene.structural328;
   }else{panelProbeUntil340=SystemClock.uptimeMillis()+1600;}
   checkRepair350(scene,identity);
   if(identity.equals(shown)){unchanged323++;if(panelDirty340){panelDirty340=false;if(layer!=null)layer.invalidate();}restoreLayer348();watchAgain343();return;}
  if(busy&&identity.equals(pending)){restoreLayer348();watchAgain343();return;}
  if(!identity.equals(pending)){serial++;busy=false;pending=identity;retries=0;firstPublish328=-1;}
  retain323(scene);partialShown340=scene.partial340;panelDirty340=false;shown="";lastGeometry=geometry323();watchAgain343();
  lastCandidates=scene.labels.size();lastExact=scene.exact;
  reuse326(scene);restoreLayer348();
  // During a panel visit, reuse only validated local launcher masks; never capture the shade.
  if(scene.partial340){panelCached340+=ink.size();shown=identity;lastPartial343=panelLast341+"／實際輪廓 "+ink.size()+"／候選 "+scene.labels.size()+"／"+(scene.drawer343?"應用程式清單":"桌面");if(panelLast341.startsWith("左")||(!scene.barExclusions.isEmpty()&&scene.barExclusions.get(0).centerX()<scene.screen.centerX()))lastLeft348=lastPartial343;else lastRight348=lastPartial343;updateReport(scene,ink.size(),Math.max(0,scene.labels.size()-ink.size()),"TEST343 局部遮擋／僅保留已驗證桌面輪廓");return;}
  if(!scene.labels.isEmpty()&&ink.size()>=scene.labels.size()){repairAt350=0;shown=identity;updateReport(scene,ink.size(),0,"已驗證輪廓同步重用");return;}
  if(scene.labels.isEmpty()){shown=identity;updateReport(scene,0,0,"未找到可驗證的名稱位置");return;}
  long now=SystemClock.uptimeMillis();
  if(now<motionUntil329){updateReport(scene,ink.size(),Math.max(0,lastCandidates-ink.size()),"滑動定位優先／待靜止取樣");defer329(Math.max(16,motionUntil329-now));return;}
  if(now-lastCapture<450){updateReport(scene,ink.size(),Math.max(0,lastCandidates-ink.size()),"有效輪廓已先顯示／等待新輪廓取樣");defer329(450-(now-lastCapture));return;}
  if(retries>=3){shown=identity;updateReport(scene,ink.size(),Math.max(0,lastCandidates-ink.size()),"取樣暫停，保留同位置有效輪廓");scheduleRepair350(scene,identity);return;}
  lastCapture=now;retries++;busy=true;final int token=++serial;
  h.postDelayed(()->{if(serial==token&&busy){busy=false;refresh();}},1600);
  try{service.takeScreenshotOfWindow(scene.window,service.getMainExecutor(),new AccessibilityService.TakeScreenshotCallback(){
   @Override public void onFailure(int code){if(serial==token){busy=false;updateReport(scene,ink.size(),Math.max(0,lastCandidates-ink.size()),"原廠輪廓暫不可用 "+code);if(retries<3)defer329(750);}}
   @Override public void onSuccess(AccessibilityService.ScreenshotResult result){
    android.hardware.HardwareBuffer buffer=result.getHardwareBuffer();
    if(serial!=token||!busy||!allowed()){buffer.close();return;}
    try{
     Scene fresh=current();if(fresh==null||!identity.equals(fresh.identity())){buffer.close();busy=false;refresh();return;}
     ArrayList<Candidate> missing=new ArrayList<>();
     for(Candidate c:scene.labels)if(!ink.stream().anyMatch(i->i.key.equals(c.key())))missing.add(c);
     final int minH=dp(5),maxH=dp(24),tol=dp(9),font=dp(13);
     worker330.execute(()->{
      long started=SystemClock.uptimeMillis();Bitmap hw=null;ArrayList<Ink> found=new ArrayList<>();
      boolean ok=false;
      try{
       if(serial!=token)return;
       hw=Bitmap.wrapHardwareBuffer(buffer,result.getColorSpace());
       if(hw!=null){
        boolean windowSize=hw.getWidth()==scene.bounds.width()&&hw.getHeight()==scene.bounds.height();
        boolean screenSize=hw.getWidth()==scene.screen.width()&&hw.getHeight()==scene.screen.height();
        if(windowSize||screenSize){
         Paint measure=new Paint(Paint.ANTI_ALIAS_FLAG);measure.setTypeface(Typeface.create("sans-serif",Typeface.NORMAL));measure.setTextSize(font);
         for(Candidate c:missing){
          if(serial!=token)break;
          Rect b=new Rect(c.box);if(windowSize)b.offset(-scene.bounds.left,-scene.bounds.top);else b.offset(-scene.screen.left,-scene.screen.top);
          if(b.left<0||b.top<0||b.right>hw.getWidth()||b.bottom>hw.getHeight())continue;
          int[] px=new int[b.width()*b.height()];Bitmap region=null,local=null;
          try{region=Bitmap.createBitmap(hw,b.left,b.top,b.width(),b.height());local=region.copy(Bitmap.Config.ARGB_8888,false);if(local==null)continue;local.getPixels(px,0,b.width(),0,0,b.width(),b.height());}
          finally{if(local!=null&&local!=region)local.recycle();if(region!=null&&region!=hw)region.recycle();}
          int[] mask=labelInk322(px,b.width(),b.height(),minH,maxH,tol,measure.measureText(c.name),c.exact);
          if(mask!=null){
           if(c.exact){mask=expandNative347(px,mask,b.width(),b.height());expanded347.incrementAndGet();}
           if(substantialMissing347(mask,b.width(),b.height(),c.glyphs345)){partialGlyph347.incrementAndGet();continue;}
           if(!completeGlyphs345(mask,b.width(),b.height(),c.glyphs345)){
            incomplete345.incrementAndGet();
            // Native glyph crop has already passed shape validation. Glyph coordinates can include
            // ellipsized, clipped or invisible characters; only discard an empty native mask.
           }
           found.add(new Ink(c,Bitmap.createBitmap(mask,b.width(),b.height(),Bitmap.Config.ARGB_8888)));
          }
         }
         ok=true;
        }
       }
      }catch(Exception ignored){}finally{if(hw!=null)hw.recycle();buffer.close();}
      final boolean valid=ok;final long elapsed=SystemClock.uptimeMillis()-started;
      if(!h.post(()->finish330(scene,identity,token,found,valid,elapsed)))for(Ink i:found)i.mask.recycle();
     });
    }catch(Exception ex){buffer.close();if(serial==token){busy=false;defer329(750);}}
   }
  });}catch(Exception ex){busy=false;updateReport(scene,ink.size(),Math.max(0,lastCandidates-ink.size()),"原廠取樣不可用");}
 }
 private void finish330(Scene scene,String identity,int token,ArrayList<Ink> found,boolean valid,long elapsed){
  try{
   if(serial!=token||!busy||!allowed()||settling342||panelDirty340)return;
   workerMs330=elapsed;background330++;
   Scene finalScene=current();if(finalScene==null||!identity.equals(finalScene.identity())){refresh();return;}
   if(!valid){updateReport(scene,ink.size(),Math.max(0,lastCandidates-ink.size()),"背景輪廓辨識未完成");if(retries<3)defer329(750);return;}
   for(Ink verified:found)for(Candidate c:scene.labels)if(verified.key.equals(c.key())){cacheInk326(scene,c,verified.mask);break;}
   boolean changed328=!found.isEmpty();publish323(scene,found);lastPublish326=SystemClock.uptimeMillis();
   if(changed328&&firstPublish328<0&&scanEvent328>0)firstPublish328=Math.max(0,lastPublish326-scanEvent328);
   if(ink.size()>=scene.labels.size()||retries>=3){shown=identity;retries=0;if(ink.size()<scene.labels.size())scheduleRepair350(scene,identity);}else defer329(750);
   updateReport(scene,ink.size(),Math.max(0,scene.labels.size()-ink.size()),"背景取樣／本機文字透明輪廓");
  }catch(Exception ex){if(serial==token){updateReport(scene,ink.size(),Math.max(0,lastCandidates-ink.size()),"背景輪廓辨識中止");if(retries<3)defer329(750);}}
  finally{for(Ink i:found)i.mask.recycle();if(serial==token)busy=false;}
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
   int alpha=low>=232?255:Math.min(255,145+(low-210)*5);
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
  drawComplete350=!s.labels.isEmpty()&&drawn>=s.labels.size();
  if(!s.partial340&&motionEvent344>0&&fullRestoreMs345<0&&!s.labels.isEmpty()&&drawn>=s.labels.size()){
   fullRestoreMs345=Math.max(0,SystemClock.uptimeMillis()-motionEvent344);lastWhole348=fullRestoreMs345;fullRestores345++;
  }
  if(landscapeScene345(s))landLast345=(s.inner?"內":"外")+"屏 "+(s.rotation*90)+"°／候選 "+s.labels.size()+"／繪製 "+drawn;
  lastDrawn=drawn;lastRejected=rejected;report="TEST351｜主畫面字體七彩\n"+panelReport341()+"\n"+(s.inner?"內螢幕":"外螢幕")+"｜方向 "+(s.rotation*90)+"°｜候選 "+lastCandidates+"｜精細座標 "+lastExact+"｜成功 "+drawn+"｜拒絕 "+rejected+"\n"+status+"\n分類候選（主頁／清單／資料夾／小工具）："+Arrays.toString(s.roles)+"｜精細："+Arrays.toString(s.exactRoles)+"\n同位置保留／更新／不變略過／滑動清除："+kept323+"/"+replaced323+"/"+unchanged323+"/"+scrollClears323+"\nTEST331 視窗判斷："+gate324+"｜內屏系統工作列排除："+bars324+"｜幾何邊緣備援："+edgeFallback325+"｜資料夾子標題："+folderChildren324+"｜小工具子標題："+widgetChildren324+"｜掃描節點："+s.visited+"\nTEST331 資料夾／小工具錨點："+folderAnchor327+"/"+widgetAnchor327+"｜獨立相鄰標題："+sibling327+"｜座標拒絕："+Arrays.toString(reject327)+"\nTEST331 同步快取命中："+cacheHits326+"｜快取 KB："+(cacheBytes326/1024)+"｜首次輪廓發布 ms："+firstPublish328+"｜事件至掃描 ms："+eventQueue328+"｜掃描耗時 ms："+scanMs328+"｜滑動保留圖層："+layerKeeps328+"\nTEST331 即時掃描："+fastScans329+"｜取樣排程搶先："+delayedPreempt329+"\nTEST331 相對座標命中／未命中："+offsetHits330+"/"+offsetMiss330+"｜暫停保留快取："+softPauses330+"｜背景取樣："+background330+"｜背景耗時 ms："+workerMs330+"｜座標快取項目："+offsets330.size()+"\nTEST331 鎖屏保留 KB／座標："+lockCacheKB331+"/"+lockOffsetCount331+"｜解鎖次數："+unlockCount331+"｜預熱次數："+warmAttempts331+"｜快取逾期："+expired331+"｜解鎖至首輪廓 ms："+wakePublish331+"｜首次滑動至發布 ms："+swipePublish331+"\n小工具標籤座標（不含名稱）："+widgetGeometry329+"\n原廠結構 ID／類別（不含文字）："+s.structural328+"\n顯示／視窗："+s.screen.toShortString()+" / "+s.bounds.toShortString()+"\n僅三星主畫面／解鎖／原廠透明輪廓，不儲存畫面、不記錄名稱。";
 }
 private final class Layer extends View{
  private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
  private final int[] loc=new int[2];
  Layer(){super(service);}
  @Override protected void onDraw(Canvas c){
   if(!allowed()||panelDirty340||SystemClock.uptimeMillis()<motionUntil329||settling342||contentDirty347)return;
   Display actual=getDisplay();
   if(actual!=null&&actual.getRotation()!=renderRotation345){landGuard345++;post(()->geometryChanged());return;}
   PanelLiveColors.Style style=style();if(style.mode==0||style.opacity==0)return;
   getLocationOnScreen(loc);c.save();c.translate(-loc[0],-loc[1]);
   long now=SystemClock.uptimeMillis();
   for(Ink i:ink){RectF b=new RectF(i.box);int save=c.saveLayer(b,null);p.setShader(null);p.setColor(Color.WHITE);p.setAlpha(255);p.setXfermode(null);c.drawBitmap(i.mask,null,b,p);style.paint(p,b,now);p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_IN));c.drawRect(b,p);p.setXfermode(null);c.restoreToCount(save);}
   c.restore();
   actualDraw350=ink.size();actualFrames350++;
   lastActual350=(partialShown340?"面板":drawerVisible343?"清單":"桌面")+"／方向 "+(renderRotation345*90)+"°／實際送繪 "+actualDraw350+"／"+(drawComplete350?"完整候選":"待驗證");
   if(style.animated()&&!ink.isEmpty())postInvalidateOnAnimation();
  }
 }
}
