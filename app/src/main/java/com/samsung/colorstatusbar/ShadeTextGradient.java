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
 * processes only allowlisted clock/date rectangles, without saving screenshots or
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
 private long checkDue;
 private int originRepairs,changedDuringRead;
 private int freshLockReads,expiredLockGlyphs,heldLocalGlyphs,anchorRecenters,routeChanges,flexGlyphHits,flexMaskHits;
 private final LinkedHashMap<String,String> lockTrace=new LinkedHashMap<>();
 // TEST207: bounded, RAM-only event history. No screenshots or new polling.
 private final ArrayDeque<String> driftEvents=new ArrayDeque<>();
 private final HashMap<String,DriftState> driftStates=new HashMap<>();
 private long driftStart=SystemClock.elapsedRealtime();
 private static final class DriftState {
  long start,last;String signature="",detail="",value="";
 }
 private void driftEvent(String message){
  if(driftEvents.size()>=160)driftEvents.removeFirst();
  driftEvents.addLast("+"+((SystemClock.elapsedRealtime()-driftStart)/1000f)+"秒 "+message);
 }
 private void driftEnd(String why){
  if(driftStates.isEmpty())return;
  driftEvent("結束／"+why);driftStates.clear();publishReport();
 }
 private void driftDraw(Label l,RectF painted){
  if(!l.createdLocked||!locked()||l.kind>1||!l.geometryAtCreation.equals(displayGeometry))return;
  String key=panelName(l.inner,l.quick,true)+" "+(l.kind==0?"時":"日");
  long now=SystemClock.elapsedRealtime();
  DriftState state=driftStates.get(key);
  if(state==null){state=new DriftState();state.start=now;driftStates.put(key,state);}
  Rect glyph=null;if(l.glyphBox!=null){glyph=new Rect();l.glyphBox.round(glyph);}
  Rect actual=new Rect();painted.round(actual);actual.offset(l.box.left,l.box.top);
  String geom="節"+l.box.toShortString()+" 字"+(glyph==null?"無":glyph.toShortString())+" 畫"+actual.toShortString()
   +" 窗"+l.screenOrigin[0]+","+l.screenOrigin[1]+" ID"+l.windowId+" 層"+System.identityHashCode(l);
  String sig=geom+" "+l.drawRoute+" "+l.traceSource;
  boolean changed=!sig.equals(state.signature)||!l.nativeLabel.equals(state.value);
  // Record exact changes with previous state, plus a 10-second heartbeat.
  // Suppress rapid animation churn, but never suppress a route/source change.
  if(changed&&!state.signature.isEmpty()&&now-state.last<200
    &&state.signature.endsWith(" "+l.drawRoute+" "+l.traceSource)&&l.nativeLabel.equals(state.value))return;
  if(!changed&&now-state.last<10000)return;
  String reason=state.signature.isEmpty()?"開始":changed?(!l.nativeLabel.equals(state.value)?"文字更新／變化":"變化"):"定期";
  String detail=geom+" "+l.drawRoute+" "+l.traceSource+" 原廠文字="+l.nativeLabel+" 輪廓透明邊緣增益%="+l.lockedInkAlphaPercent();
  if(changed&&!state.detail.isEmpty())driftEvent(key+" "+reason+" 前 "+state.detail);
  driftEvent(key+" "+reason+" 面板"+((now-state.start)/1000f)+"秒 "+detail);
  state.signature=sig;state.detail=detail;state.value=l.nativeLabel;state.last=now;
 }
 private volatile int pixelSerial;
 private int lastReset;
 // TEST362: header clock/date use the same bounded off-main ROI readback discipline.
 private final java.util.concurrent.ThreadPoolExecutor headerWorker362=new java.util.concurrent.ThreadPoolExecutor(0,1,10L,java.util.concurrent.TimeUnit.SECONDS,new java.util.concurrent.SynchronousQueue<Runnable>());
 private boolean headerReadBusy362;
 private long headerScanMax362,headerReadMax362,headerApplyMax362,headerReadCount362,headerStale362;
 private long headerScanResume363,headerPruned363,headerNodes363;
 private String displayGeometry="";
 private int displayGeneration;
 private long recoverUntil,lockedRebindUntil;
 private boolean lastLockedState;
 private int lockRebindGeneration;
 private String stableHeaderKey="";
 private long stableHeaderAt,rotationQuietUntil;
 private final HashMap<String,String> independentHeaderKeys=new HashMap<>();
 private final HashMap<String,Long> independentHeaderSince=new HashMap<>();
 private int clockIndependentRejects,dateIndependentRejects;
 private int transitionRejects,lockedRebuilds,retainedLockedGlyphs;
 private int liveMoves;
 private long lastLiveMove;
 private String lastLockedGeometry="尚未旋轉";
 private final LinkedHashMap<String,RectF> lockedCharacterGeometry=new LinkedHashMap<>();
 private final LinkedHashMap<String,GlyphSample> localLockedShapes=new LinkedHashMap<>();
 private final LinkedHashMap<String,RectF> inkGeometry=new LinkedHashMap<>();
 private final LinkedHashMap<String,RectF> inkGlyphGeometry=new LinkedHashMap<>();
 private final LinkedHashMap<String,RectF[]> clockCellGeometry=new LinkedHashMap<>();
 // Keep the original whole-date RAM cache for compatibility; TEST227 also
 // persists a cropped date-only alpha silhouette, with no screenshot or absolute position.
 private static final class CoverDateSample {
  final Ink ink; final RectF line;
  CoverDateSample(Ink i,RectF l){ink=i;line=new RectF(l);}
 }
 private final LinkedHashMap<String,CoverDateSample> coverDates=new LinkedHashMap<>();
 // TEST227: retain only the validated date text's cropped alpha silhouette,
 // never a screenshot, background, notification, clock sequence or screen coordinates.
 // Exact text and font profile are matched by a hash; stale dates cannot render.
 private SharedPreferences dateMaskPrefs;
 private static final int DATE_MASK_LIMIT=32; // TEST231: retain separate measured width profiles
 private static final class DateMask {
  final Bitmap mask;final float lineWidth,lineHeight,dx,dy;
  DateMask(Bitmap m,float w,float h,float x,float y){mask=m;lineWidth=w;lineHeight=h;dx=x;dy=y;}
 }
 private final LinkedHashMap<String,DateMask> dateMasks=new LinkedHashMap<>();
 private final LinkedHashMap<String,String> dateSaveStatus=new LinkedHashMap<>();
 private final LinkedHashMap<String,String> dateRestoreStatus=new LinkedHashMap<>();
 private int dateLoaded,dateWrites,dateVariantWrites;
 private final HashSet<String> dateVariantHits=new HashSet<>();
 private String datePanel(boolean inner,boolean quick){return (inner?"i":"o")+(quick?"q":"n");}
 private String dateRect(Rect r){return r.width()+"x"+r.height();}
 private void dateLearnStatus(Target t,String reason){dateSaveStatus.put(datePanel(t.inner,t.quick),reason+" 節點="+dateRect(t.box));}
 private void dateReadStatus(boolean inner,boolean quick,String reason){dateRestoreStatus.put(datePanel(inner,quick),reason);}

 private String dateMaskKey(boolean inner,boolean quick,Rect box,String value){
  return dateHash(inner,quick,dateGlyphProfile(inner,quick,box)+value);
 }
 private String dateHash(boolean inner,boolean quick,String profile){
  try{
   byte[] hash=java.security.MessageDigest.getInstance("SHA-256").digest(profile.getBytes(java.nio.charset.StandardCharsets.UTF_8));
   return (inner?"i":"o")+(quick?"q":"n")+":"+android.util.Base64.encodeToString(hash,android.util.Base64.NO_WRAP|android.util.Base64.URL_SAFE);
  }catch(java.security.NoSuchAlgorithmException e){return "";}
 }
 // TEST231: retain distinct native widths rather than overwriting the other
 // layout's date. Only a verified, unlocked alpha crop is persisted.
 private String dateVariantKey(boolean inner,boolean quick,Rect box,String value,int width){
  boolean expanded=box.width()>dateNominalWidth(value)+20;
  return dateHash(inner,quick,"v231:"+dateGlyphProfile(inner,quick,box)+displayGeometry+":"+(expanded?"wide":"compact")+":"+width+":"+value);
 }
 // TEST232: right inner header retains an orientation-independent native
 // width sample, since only its absolute position changes on rotation.
 private String rightDateVariantKey(Rect box,String value,int width){
  return dateHash(true,true,"v232:"+dateGlyphProfile(true,true,box)+":"+width+":"+value);
 }
 private DateMask findDateVariant(boolean inner,boolean quick,Rect box,String value,RectF glyph){
  if(box.height()!=59)return null;
  float nominal=dateNominalWidth(value);
  if(nominal<=0)return null;
  float target=glyph!=null?glyph.width():box.width()<=nominal+20?box.width():nominal;
  int center=Math.round(target);
  DateMask best=null;float error=Float.MAX_VALUE;String hit=null;
  for(int d=-4;d<=4;d++){
   String key=dateVariantKey(inner,quick,box,value,center+d);
   DateMask v=null;
   if(inner&&quick){String nativeKey=rightDateVariantKey(box,value,center+d);v=dateMasks.get(nativeKey);if(v!=null)key=nativeKey;}
   if(v==null)v=dateMasks.get(key);
   if(v==null)continue;
   float e=Math.abs(v.lineWidth-target);
   if(e<error){error=e;best=v;hit=key;}
  }
  if(best!=null&&error<=4f){if(dateVariantHits.size()<64)dateVariantHits.add(hit);return best;}
  return null;
 }
 private void rememberDateVariant(Target t,DateMask sample,String encoded){
  if(t.box.height()!=59)return;
  String key=t.inner&&t.quick?rightDateVariantKey(t.box,t.nativeLabel,Math.round(sample.lineWidth)):
   dateVariantKey(t.inner,t.quick,t.box,t.nativeLabel,Math.round(sample.lineWidth));
  if(key.isEmpty())return;
  DateMask old=dateMasks.get(key);
  // Keep identical geometry unless a new capture measurably improves the ink.
  if(old!=null&&old.mask.getWidth()==sample.mask.getWidth()&&old.mask.getHeight()==sample.mask.getHeight()
    &&Math.abs(old.dx-sample.dx)<.25f&&Math.abs(old.dy-sample.dy)<.25f&&Math.abs(old.lineWidth-sample.lineWidth)<.25f){
   int a=0,b=0;
   for(int y=0;y<sample.mask.getHeight();y++)for(int x=0;x<sample.mask.getWidth();x++){
    a+=old.mask.getPixel(x,y)>>>24;b+=sample.mask.getPixel(x,y)>>>24;
   }
   if(b<=a*1.015f||b>a*1.15f)return;
  }
  SharedPreferences.Editor edit=dateMaskPrefs.edit();
  while(dateMasks.size()>=DATE_MASK_LIMIT&&!dateMasks.containsKey(key)){
   String first=dateMasks.keySet().iterator().next();dateMasks.remove(first);edit.remove(first);
  }
  dateMasks.put(key,sample);edit.putString(key,encoded).apply();dateVariantWrites++;
 }
 private float dateNominalWidth(String value){
  if(!value.matches("[0-9]{1,2}月[0-9]{1,2}日[週周][日一二三四五六]"))return 0;
  float width=0;for(int i=0;i<value.length();i++)width+=Character.isDigit(value.charAt(i))?22f:36f;
  return width;
 }
 private boolean dateMaskValid(int w,int h,float lw,float lh,float dx,float dy){
  return w>=100&&w<=320&&h>=30&&h<=39&&w*h<=13000
   &&Float.isFinite(lw)&&Float.isFinite(lh)&&Float.isFinite(dx)&&Float.isFinite(dy)
   &&lw>=100&&lw<=330&&lh>=58&&lh<=60&&dx>=-1&&dx<=8
   &&dy>=10&&dy<=18&&dx+w<=lw+2&&w>=lw*.85f&&dy+h<=53;
 }
 private void loadDateMasks(){
  dateMaskPrefs=service.getSharedPreferences("shade_validated_date_alpha_v227",Context.MODE_PRIVATE);
  for(Map.Entry<String,?> e:dateMaskPrefs.getAll().entrySet())try{
   if(dateMasks.size()>=DATE_MASK_LIMIT)break;
   if(!e.getKey().matches("[io][qn]:[A-Za-z0-9_=-]{40,48}")||!(e.getValue() instanceof String))continue;
   String[] a=((String)e.getValue()).split("\\|",7);if(a.length!=7)continue;
   int w=Integer.parseInt(a[0]),h=Integer.parseInt(a[1]);
   float lw=Float.parseFloat(a[2]),lh=Float.parseFloat(a[3]),dx=Float.parseFloat(a[4]),dy=Float.parseFloat(a[5]);
   if(!dateMaskValid(w,h,lw,lh,dx,dy)||a[6].length()>18000)continue;
   byte[] alpha=android.util.Base64.decode(a[6],android.util.Base64.NO_WRAP);
   if(alpha.length!=w*h)continue;
   int[] px=new int[alpha.length];int solid=0;
   for(int i=0;i<px.length;i++){int v=alpha[i]&255;px[i]=(v<<24)|0xffffff;if(v>64)solid++;}
   if(solid<50||solid>px.length*.8f)continue;
   dateMasks.put(e.getKey(),new DateMask(Bitmap.createBitmap(px,w,h,Bitmap.Config.ARGB_8888),lw,lh,dx,dy));dateLoaded++;
  }catch(RuntimeException ignored){}
 }
 private void rememberDateMask(Target t,Ink ink){
  if(locked()||dateMaskPrefs==null||t.kind!=1)return;
  if(service.getResources().getDisplayMetrics().densityDpi!=420){dateLearnStatus(t,"密度不相容");return;}
  float nominal=dateNominalWidth(t.nativeLabel);if(nominal<=0){dateLearnStatus(t,"日期格式不相容");return;}
  Rect r=ink.bounds;int w=r.width(),h=r.height();
  if(w<100||w>320||h<30||h>39||Math.abs(w-nominal)>14){dateLearnStatus(t,"原廠輪廓尺寸不符 "+dateRect(r));return;}
  if(!new Rect(0,0,ink.mask.getWidth(),ink.mask.getHeight()).contains(r)){dateLearnStatus(t,"輪廓超出元件");return;}
  // Learn the already validated alpha silhouette, even when unlocked SystemUI
  // supplies a different node height or an oversized accessibility rectangle.
  // Convert only the local baseline to the observed 59px locked profile.
  RectF live=t.glyphBox==null?null:new RectF(t.glyphBox);
  if(live!=null)live.offset(-t.box.left,-t.box.top);
  boolean exact=live!=null&&new RectF(0,0,t.box.width(),t.box.height()).contains(live)
    &&Math.abs(live.width()-nominal)<=14&&live.height()>=58&&live.height()<=60;
  float lw=exact?live.width():Math.max(nominal,w+1f),lh=59f;
  boolean measuredNode=!exact&&t.box.height()==59&&r.left>=0&&r.left<=8&&r.top>=11&&r.top<=17;
  float dx=exact?r.left-live.left:measuredNode?r.left:1f,dy=exact?r.top-live.top:measuredNode?r.top:(t.inner?15f:14f);
  if(measuredNode)lw=Math.max(nominal,dx+w);
  boolean measuredProfile=exact||measuredNode;
  if(!dateMaskValid(w,h,lw,lh,dx,dy)||dy<11||dy>17||dy+h>52||dx+w>lw+1){
   measuredProfile=false;
   lw=Math.max(nominal,w+1f);dx=1f;dy=t.inner?15f:14f;
   if(dy+h>52)dy=52-h;
  }
  if(!dateMaskValid(w,h,lw,lh,dx,dy)||dy<11||dy>17||dy+h>52){dateLearnStatus(t,"正規化後輪廓不符 "+dateRect(r));return;}
  Rect canonical=new Rect(0,0,Math.round(lw),59);
  String key=dateMaskKey(t.inner,t.quick,canonical,t.nativeLabel);if(key.isEmpty())return;
  int[] px=new int[w*h];ink.mask.getPixels(px,0,w,r.left,r.top,w,h);
  byte[] alpha=new byte[px.length];int solid=0;
  for(int i=0;i<px.length;i++){int v=px[i]>>>24;alpha[i]=(byte)v;px[i]=(v<<24)|0xffffff;if(v>64)solid++;}
  if(solid<50||solid>px.length*.8f){dateLearnStatus(t,"輪廓透明度不符");return;}
  String encoded=w+"|"+h+"|"+lw+"|"+lh+"|"+dx+"|"+dy+"|"+android.util.Base64.encodeToString(alpha,android.util.Base64.NO_WRAP);
  if(measuredProfile)rememberDateVariant(t,new DateMask(Bitmap.createBitmap(px,w,h,Bitmap.Config.ARGB_8888),lw,lh,dx,dy),encoded);
  DateMask old=dateMasks.get(key);
  if(old!=null&&Math.abs(old.lineWidth-lw)<=1&&Math.abs(old.dx-dx)<=1&&Math.abs(old.dy-dy)<=1
    &&old.mask.getWidth()==w&&old.mask.getHeight()==h){
   int oldSolid=0;int[] prior=new int[w*h];old.mask.getPixels(prior,0,w,0,0,w,h);
   for(int v:prior)if((v>>>24)>64)oldSolid++;
   if(solid<=oldSolid*1.025f||solid>oldSolid*1.20f){dateLearnStatus(t,"已有相容本機輪廓 "+w+"x"+h);return;}
  }
  SharedPreferences.Editor edit=dateMaskPrefs.edit();
  while(dateMasks.size()>=DATE_MASK_LIMIT&&!dateMasks.containsKey(key)){
   String first=dateMasks.keySet().iterator().next();dateMasks.remove(first);edit.remove(first);
  }
  dateMasks.put(key,new DateMask(Bitmap.createBitmap(px,w,h,Bitmap.Config.ARGB_8888),lw,lh,dx,dy));
  edit.putString(key,encoded);
  edit.apply();dateWrites++;
  dateLearnStatus(t,"已提交本機保存 "+w+"x"+h+(exact?"（實測字元）":measuredNode?"（實測元件局部）":"（局部基線正規化）"));
 }
 private String coverDateProfile(boolean quick,Rect box){
  return displayGeometry+":"+(quick?"q":"n")+":"+box.height()+":"+
   service.getResources().getDisplayMetrics().densityDpi+":"+
   service.getResources().getConfiguration().fontScale+":"+
   (Build.VERSION.SDK_INT>=31?service.getResources().getConfiguration().fontWeightAdjustment:0)+":"+Build.FINGERPRINT+":";
 }
 private String coverDateKey(boolean quick,Rect box,String value){return coverDateProfile(quick,box)+value;}
 private static final int COVER_GLYPH_LIMIT=192;
 private SharedPreferences coverGlyphPrefs;
 private static final class CoverGlyph {
  final Bitmap mask;final float cw,ch,dx,dy;
  CoverGlyph(Bitmap m,float w,float h,float x,float y){mask=m;cw=w;ch=h;dx=x;dy=y;}
 }
 private final LinkedHashMap<String,CoverGlyph> coverGlyphs=new LinkedHashMap<>();
 // TEST225: orientation-independent isolated date glyph profiles, with
 // same-screen panel compatibility and migration of TEST224 cover glyphs.
 private String dateGlyphProfile(boolean inner,boolean quick,Rect box){
  return "v225:"+(inner?"i":"o")+":"+(quick?"q":"n")+":"+box.height()+":"+
   service.getResources().getDisplayMetrics().densityDpi+":"+
   service.getResources().getConfiguration().fontScale+":"+
   (Build.VERSION.SDK_INT>=31?service.getResources().getConfiguration().fontWeightAdjustment:0)+":"+Build.FINGERPRINT+":";
 }
 private String coverGlyphKey(boolean inner,boolean quick,Rect box,char c){return dateGlyphProfile(inner,quick,box)+(int)c;}
 private CoverGlyph reusableDateGlyph(boolean inner,boolean quick,Rect box,char c,RectF cell){
  CoverGlyph g=coverGlyphs.get(coverGlyphKey(inner,quick,box,c));
  if(dateGlyphCompatible(g,cell))return g;
  g=coverGlyphs.get(coverGlyphKey(inner,!quick,box,c));
  if(dateGlyphCompatible(g,cell))return g;
  if(!inner){
   g=coverGlyphs.get(coverDateProfile(quick,box)+(int)c);
   if(dateGlyphCompatible(g,cell))return g;
  }
  return null;
 }
 private boolean dateGlyphCompatible(CoverGlyph g,RectF cell){
  if(g==null)return false;
  if(cell==null)return true;
  float sx=cell.width()/g.cw,sy=cell.height()/g.ch;
  return sx>=.85f&&sx<=1.15f&&sy>=.95f&&sy<=1.05f;
 }
 private boolean coverGlyphChar(char c){return "0123456789月日週周一二三四五六".indexOf(c)>=0;}
 private void loadCoverGlyphs(){
  coverGlyphPrefs=service.getSharedPreferences("shade_cover_date_glyph_alpha_v224",Context.MODE_PRIVATE);
  Map<String,?> all=coverGlyphPrefs.getAll();
  if(all.size()>COVER_GLYPH_LIMIT){coverGlyphPrefs.edit().clear().apply();return;}
  for(Map.Entry<String,?> e:all.entrySet())try{
   if(!(e.getValue() instanceof String))continue;
   int c=Integer.parseInt(e.getKey().substring(e.getKey().lastIndexOf(':')+1));
   if(c<0||c>65535||!coverGlyphChar((char)c))continue;
   String[] a=((String)e.getValue()).split("\\|",7);if(a.length!=7)continue;
   int w=Integer.parseInt(a[0]),h=Integer.parseInt(a[1]);
   float cw=Float.parseFloat(a[2]),ch=Float.parseFloat(a[3]),dx=Float.parseFloat(a[4]),dy=Float.parseFloat(a[5]);
   if(w<2||h<2||w>128||h>128||w*h>12000||!Float.isFinite(cw)||!Float.isFinite(ch)
    ||!Float.isFinite(dx)||!Float.isFinite(dy)||cw<2||cw>160||ch<2||ch>160
    ||dx< -1||dy< -1||dx+w>cw+1||dy+h>ch+1)continue;
   byte[] alpha=android.util.Base64.decode(a[6],android.util.Base64.NO_WRAP);
   if(alpha.length!=w*h)continue;
   int[] px=new int[alpha.length];boolean visible=false;
   for(int i=0;i<px.length;i++){int v=alpha[i]&255;px[i]=(v<<24)|0xffffff;visible|=v>64;}
   if(visible)coverGlyphs.put(e.getKey(),new CoverGlyph(Bitmap.createBitmap(px,w,h,Bitmap.Config.ARGB_8888),cw,ch,dx,dy));
  }catch(RuntimeException ignored){}
 }
 // TEST226: recover isolated glyph cells from a validated, unlocked date
 // mask even when the accessibility node exposes no character rectangles.
 // Boundaries must fall on empty alpha columns, near expected advances.
 // The full string and its position are never written to preferences.
 private RectF[] dateLearningCells(Target t,Ink ink){
  String value=t.nativeLabel;
  if(!value.matches("[0-9]{1,2}月[0-9]{1,2}日[週周][日一二三四五六]")||t.box.height()!=59
    ||service.getResources().getDisplayMetrics().densityDpi!=420)return null;
  int n=value.length();
  if(t.characters!=null&&t.characters.length==n){
   boolean all=true;
   for(RectF c:t.characters)if(c==null||c.isEmpty()||!new RectF(t.box).contains(c))all=false;
   if(all)return t.characters;
  }
  Rect r=ink.bounds;
  if(r.left<0||r.right>t.box.width()||r.top<10||r.top>18||r.height()<30||r.height()>39||r.bottom>54)return null;
  float total=0;
  for(int i=0;i<n;i++)total+=Character.isDigit(value.charAt(i))?22f:36f;
  if(Math.abs(r.width()-total)>10)return null;
  int left=Math.max(0,r.left-1),right=Math.min(t.box.width(),r.right+1);
  float advance=0;
  int[] edges=new int[n+1];edges[0]=left;edges[n]=right;
  for(int i=1;i<n;i++){
   advance+=Character.isDigit(value.charAt(i-1))?22f:36f;
   float expected=left+(right-left)*advance/total;
   int best=-1;float distance=Float.MAX_VALUE;
   for(int x=Math.max(edges[i-1]+8,Math.round(expected)-6);x<=Math.min(right-8,Math.round(expected)+6);x++){
    boolean clear=true;
    for(int y=r.top;y<r.bottom;y++)if((ink.mask.getPixel(x,y)>>>24)>12){clear=false;break;}
    if(clear&&Math.abs(x-expected)<distance){best=x;distance=Math.abs(x-expected);}
   }
   if(best<0)return null;
   edges[i]=best;
  }
  RectF[] cells=new RectF[n];
  for(int i=0;i<n;i++){
   int cw=edges[i+1]-edges[i];float nominal=Character.isDigit(value.charAt(i))?22f:36f;
   if(cw<nominal-9||cw>nominal+9)return null;
   cells[i]=new RectF(t.box.left+edges[i],t.box.top,t.box.left+edges[i+1],t.box.bottom);
  }
  return cells;
 }
 private void rememberCoverGlyphs(Target t,Ink ink){
  if(locked()||coverGlyphPrefs==null||t.kind!=1)return;
  if(t.box.height()!=59||ink.bounds.height()<30||ink.bounds.height()>39)return;
  RectF[] dateCells=dateLearningCells(t,ink);if(dateCells==null)return;
  boolean estimated=t.characters==null||dateCells!=t.characters;
  SharedPreferences.Editor edit=coverGlyphPrefs.edit();boolean changed=false;
  for(int i=0;i<dateCells.length;i++){
   char c=t.nativeLabel.charAt(i);RectF cell=dateCells[i];
   if(!coverGlyphChar(c)||cell==null)continue;
   RectF local=new RectF(cell);local.offset(-t.box.left,-t.box.top);
   if(local.isEmpty()||!new RectF(0,0,t.box.width(),t.box.height()).contains(local)
     ||local.width()>160||local.height()>160)continue;
   Rect crop=clockCellCrop(local,ink.mask);if(crop==null||!crop.intersect(ink.bounds))continue;
   Rect tight=new Rect(crop.right,crop.bottom,crop.left,crop.top);boolean core=false;
   for(int y=crop.top;y<crop.bottom;y++)for(int x=crop.left;x<crop.right;x++){
    int alpha=ink.mask.getPixel(x,y)>>>24;
    if(alpha>0){tight.left=Math.min(tight.left,x);tight.top=Math.min(tight.top,y);tight.right=Math.max(tight.right,x+1);tight.bottom=Math.max(tight.bottom,y+1);}
    core|=alpha>64;
   }
   int w=tight.width(),h=tight.height();
   if(!core||w<2||h<2||w>128||h>128||w*h>12000||tight.left<local.left-1||tight.top<local.top-1
     ||tight.right>local.right+1||tight.bottom>local.bottom+1)continue;
   // A glyph can legitimately touch its cell edge. Reject overlapping
   // verified cells rather than discarding these legitimate glyphs.
   boolean overlap=false;
   for(int j=0;j<dateCells.length;j++)if(i!=j&&dateCells[j]!=null){
    RectF other=new RectF(dateCells[j]);other.offset(-t.box.left,-t.box.top);
    Rect otherCrop=clockCellCrop(other,ink.mask);
    if(otherCrop!=null&&Rect.intersects(crop,otherCrop)){overlap=true;break;}
   }
   if(overlap)continue;
   String key=coverGlyphKey(t.inner,t.quick,t.box,c);
   CoverGlyph old=coverGlyphs.get(key);
   // Prefer live character geometry over segmented estimates. An estimate
   // fills missing entries only; a later verified cell can replace it.
   if(old!=null&&(estimated||Math.abs(old.cw-local.width())<=.1f&&Math.abs(old.ch-local.height())<=.1f))continue;
   int[] px=new int[w*h];ink.mask.getPixels(px,0,w,tight.left,tight.top,w,h);
   byte[] alpha=new byte[px.length];for(int k=0;k<px.length;k++){alpha[k]=(byte)(px[k]>>>24);px[k]=(px[k]&0xff000000)|0xffffff;}
   float dx=tight.left-local.left,dy=tight.top-local.top;
   while(coverGlyphs.size()>=COVER_GLYPH_LIMIT&&!coverGlyphs.containsKey(key)){
    String first=coverGlyphs.keySet().iterator().next();coverGlyphs.remove(first);edit.remove(first);
   }
   coverGlyphs.put(key,new CoverGlyph(Bitmap.createBitmap(px,w,h,Bitmap.Config.ARGB_8888),local.width(),local.height(),dx,dy));
   edit.putString(key,w+"|"+h+"|"+local.width()+"|"+local.height()+"|"+dx+"|"+dy+"|"+android.util.Base64.encodeToString(alpha,android.util.Base64.NO_WRAP));changed=true;
  }
  if(changed)edit.apply();
 }
 private ClockSlice savedCoverGlyph(boolean inner,boolean quick,Rect box,char c,RectF cell){
  CoverGlyph g=reusableDateGlyph(inner,quick,box,c,cell);if(g==null)return null;
  float sx=cell.width()/g.cw,sy=cell.height()/g.ch;
  if(sx<.85f||sx>1.15f||sy<.95f||sy>1.05f)return null;
  int w=g.mask.getWidth(),h=g.mask.getHeight();
  RectF dest=new RectF(cell.left+g.dx*sx,cell.top+g.dy*sy,cell.left+(g.dx+w)*sx,cell.top+(g.dy+h)*sy);
  if(dest.isEmpty()||!new RectF(0,0,box.width(),box.height()).contains(dest))return null;
  return new ClockSlice(g.mask,new Rect(0,0,w,h),dest);
 }
 private void rememberCoverDate(Target t,Ink ink){
  if(locked()||t.inner||t.kind!=1||t.glyphBox==null||t.nativeLabel.isEmpty())return;
  RectF line=new RectF(t.glyphBox);line.offset(-t.box.left,-t.box.top);
  if(line.isEmpty()||!new RectF(0,0,t.box.width(),t.box.height()).contains(line))return;
  RectF bounds=new RectF(ink.bounds);
  RectF margin=new RectF(line);margin.inset(-dp(1),-dp(1));
  float ratio=bounds.height()/line.height();
  if(!margin.contains(bounds)||ratio<.40f||ratio>.85f||bounds.width()/line.width()<.80f)return;
  String key=coverDateKey(t.quick,t.box,t.nativeLabel);
  coverDates.remove(key);
  while(coverDates.size()>=12)coverDates.remove(coverDates.keySet().iterator().next());
  coverDates.put(key,new CoverDateSample(ink,line));
 }
 private final LinkedHashMap<String,Rect[]> nodeClockDigits=new LinkedHashMap<>();
 // TEST220: retain only individual, validated clock alpha masks in app-private storage.
 // No screenshot, whole header, date, timestamp or absolute position is persisted.
 private SharedPreferences digitPrefs;
 private final LinkedHashMap<String,NativeDigit> savedDigits=new LinkedHashMap<>();
 private static final int DIGIT_LIMIT=320;
 private static final class NativeDigit {
  final Bitmap mask;final int top,inkTop,inkBottom,left,right,width;
  final float cw,ch,cx,cy;
  NativeDigit(Bitmap m,int t,int it,int ib,int l,int r,int w,float a,float b,float c,float d){
   mask=m;top=t;inkTop=it;inkBottom=ib;left=l;right=r;width=w;cw=a;ch=b;cx=c;cy=d;
  }
 }
 private String digitProfile(boolean inner,boolean quick,Rect box){
  return displayGeometry+clockPanel(inner,quick)+clockHeight(box)+Build.FINGERPRINT+"|"+
    (Build.VERSION.SDK_INT>=31?service.getResources().getConfiguration().fontWeightAdjustment:0)+"|";
 }
 private String digitKey(String profile,char ch,int len,int index){return profile+len+"|"+index+"|"+ch;}
 private void loadNativeDigits(){
  digitPrefs=service.getSharedPreferences("shade_native_digit_alpha_v220",Context.MODE_PRIVATE);
  Map<String,?> all=digitPrefs.getAll();
  if(all.size()>DIGIT_LIMIT){digitPrefs.edit().clear().apply();return;}
  for(Map.Entry<String,?> e:all.entrySet())try{
   if(!(e.getValue() instanceof String))continue;
   String[] p=((String)e.getValue()).split("\\|",13);
   if(p.length!=13)continue;
   int w=Integer.parseInt(p[0]),h=Integer.parseInt(p[1]);
   if(w<2||h<2||w>128||h>160||w*h>12000)continue;
   byte[] alpha=android.util.Base64.decode(p[12],android.util.Base64.NO_WRAP);
   if(alpha.length!=w*h)continue;
   int[] px=new int[alpha.length];boolean visible=false;
   for(int i=0;i<px.length;i++){int v=alpha[i]&255;px[i]=(v<<24)|0xffffff;visible|=v>64;}
   if(!visible)continue;
   int top=Integer.parseInt(p[2]),it=Integer.parseInt(p[3]),ib=Integer.parseInt(p[4]),l=Integer.parseInt(p[5]),r=Integer.parseInt(p[6]),nw=Integer.parseInt(p[7]);
   float cw=Float.parseFloat(p[8]),ch=Float.parseFloat(p[9]),cx=Float.parseFloat(p[10]),cy=Float.parseFloat(p[11]);
   if(top<it||it<0||ib<=it||ib>160||top+h>ib||l<0||r<0||nw<2||nw>600
      ||!Float.isFinite(cw)||!Float.isFinite(ch)||!Float.isFinite(cx)||!Float.isFinite(cy)
      ||cw<0||ch<0||cw>160||ch>160||Math.abs(cx)>160||Math.abs(cy)>160)continue;
   savedDigits.put(e.getKey(),new NativeDigit(Bitmap.createBitmap(px,w,h,Bitmap.Config.ARGB_8888),top,it,ib,l,r,nw,cw,ch,cx,cy));
  }catch(RuntimeException ignored){}
 }
 private void rememberNativeDigits(Target t,Ink ink,Rect[] parts,RectF[] cells){
  if(locked()||digitPrefs==null||parts==null||parts.length!=t.nativeLabel.length())return;
  String profile=digitProfile(t.inner,t.quick,t.box);
  SharedPreferences.Editor editor=digitPrefs.edit();boolean changed=false;
  for(int i=0;i<parts.length;i++){
   char ch=t.nativeLabel.charAt(i);if("0123456789:：".indexOf(ch)<0)continue;
   Rect r=parts[i];if(r==null||r.width()<2||r.height()<2||r.width()>128||r.height()>160||r.width()*r.height()>12000)continue;
   RectF cell=cells==null?null:cells[i];
   if(cell!=null&&(cell.isEmpty()||!new RectF(0,0,t.box.width(),t.box.height()).contains(cell)
     ||r.left<cell.left-1||r.right>cell.right+1||r.top<cell.top-1||r.bottom>cell.bottom+1))cell=null;
   String key=digitKey(profile,ch,parts.length,i);
   NativeDigit old=savedDigits.get(key);
   if(old!=null&&(old.cw>0||cell==null))continue;
   int[] px=new int[r.width()*r.height()];ink.mask.getPixels(px,0,r.width(),r.left,r.top,r.width(),r.height());
   byte[] alpha=new byte[px.length];for(int k=0;k<px.length;k++){alpha[k]=(byte)(px[k]>>>24);px[k]=(px[k]&0xff000000)|0xffffff;}
   float cw=cell==null?0:cell.width(),chh=cell==null?0:cell.height(),cx=cell==null?0:r.left-cell.left,cy=cell==null?0:r.top-cell.top;
   NativeDigit d=new NativeDigit(Bitmap.createBitmap(px,r.width(),r.height(),Bitmap.Config.ARGB_8888),r.top,ink.bounds.top,ink.bounds.bottom,
      ink.bounds.left,t.box.width()-ink.bounds.right,t.box.width(),cw,chh,cx,cy);
   while(savedDigits.size()>=DIGIT_LIMIT&&!savedDigits.containsKey(key)){
    String first=savedDigits.keySet().iterator().next();savedDigits.remove(first);editor.remove(first);
   }
   savedDigits.put(key,d);
   editor.putString(key,r.width()+"|"+r.height()+"|"+d.top+"|"+d.inkTop+"|"+d.inkBottom+"|"+d.left+"|"+d.right+"|"+d.width+"|"+cw+"|"+chh+"|"+cx+"|"+cy+"|"+android.util.Base64.encodeToString(alpha,android.util.Base64.NO_WRAP));changed=true;
  }
  if(changed){editor.apply();nativeDigitRevision++;}
 }
 // Prefer the current display/panel; allow only identical font and height
 // profiles on another orientation, then the opposite INNER panel.
 // The persisted masks contain no absolute screen coordinates.
 private ArrayList<String> savedProfiles(boolean inner,boolean quick,Rect box,int tier){
  ArrayList<String> profiles=new ArrayList<>();
  String exact=digitProfile(inner,quick,box);
  if(tier==0){profiles.add(exact);return profiles;}
  if(tier==2&&!inner)return profiles;
  String panel=clockPanel(inner,tier==2?!quick:quick);
  String tail=panel+clockHeight(box)+Build.FINGERPRINT+"|"+
    (Build.VERSION.SDK_INT>=31?service.getResources().getConfiguration().fontWeightAdjustment:0)+"|";
  for(String key:savedDigits.keySet()){
   int n=key.indexOf(tail);if(n<0)continue;
   String profile=key.substring(0,n+tail.length());
   if(!profile.equals(exact)&&!profiles.contains(profile))profiles.add(profile);
  }
  return profiles;
 }
 private ClockSlice savedCellSlice(boolean inner,boolean quick,Rect box,char ch,RectF cell,int index){
  if(cell==null||cell.isEmpty())return null;
  ClockSlice best=null;float bestScore=Float.MAX_VALUE;
  for(int tier=0;tier<3;tier++)for(String profile:savedProfiles(inner,quick,box,tier))
  for(int len:new int[]{5,4})for(int i=0;i<len;i++){
   NativeDigit d=savedDigits.get(digitKey(profile,ch,len,i));if(d==null)continue;
   float x,y,w=d.mask.getWidth(),h=d.mask.getHeight(),score=tier*4+(i==index?0:2);
   if(tier==2&&(d.cw<=0||d.ch<=0))continue;
   if(d.cw>0&&d.ch>0){
    float sx=cell.width()/d.cw,sy=cell.height()/d.ch;
    if(sx<.85f||sx>1.15f||sy<.90f||sy>1.10f)continue;
    score+=Math.abs(cell.width()-d.cw)*3+Math.abs(cell.height()-d.ch)*3;
    x=cell.left+d.cx*sx;y=cell.top+d.cy*sy;w*=sx;h*=sy;
   }else{
    if(w>cell.width()+1||cell.height()<box.height()*.75f||cell.height()>box.height()*1.01f)continue;
    score+=100; // centering is an estimate; prefer measured character bearings
    x=cell.centerX()-w/2;y=cell.top+d.top*cell.height()/box.height();h*=cell.height()/box.height();
   }
   RectF dest=new RectF(x,y,x+w,y+h);
   if(score<bestScore&&new RectF(0,0,box.width(),box.height()).contains(dest)&&dest.bottom<=cell.bottom+1){
    bestScore=score;best=new ClockSlice(d.mask,new Rect(0,0,d.mask.getWidth(),d.mask.getHeight()),dest);
   }
  }
  return best;
 }
 private ClockSlice savedNodeSlice(boolean inner,boolean quick,Rect box,String value,int index,RectF fit){
  for(int tier=0;tier<3;tier++)for(String profile:savedProfiles(inner,quick,box,tier))
  for(int pass=0;pass<2;pass++)for(int i=0;i<value.length();i++){
   if((pass==0)!=(i==index))continue;
   NativeDigit d=savedDigits.get(digitKey(profile,value.charAt(index),value.length(),i));
   if(d==null||(tier==2&&Math.abs(d.width-box.width())>dp(12))||Math.abs(d.inkBottom-d.inkTop-fit.height())>dp(1)
      ||Math.abs(d.inkTop-fit.top)>dp(1)||Math.abs(d.left-fit.left)>dp(1)
      ||Math.abs(d.right-(box.width()-fit.right))>dp(1))continue;
   RectF local=new RectF(0,d.top-d.inkTop,d.mask.getWidth(),d.top-d.inkTop+d.mask.getHeight());
   if(local.top>=0&&local.bottom<=fit.height())return new ClockSlice(d.mask,new Rect(0,0,d.mask.getWidth(),d.mask.getHeight()),local);
  }
  return null;
 }
 private RectF savedNodeFit(boolean inner,boolean quick,Rect box,String value){
  if(!inner||!value.matches("[0-9]{1,2}[:：][0-9]{2}"))return null;
  for(int tier=0;tier<3;tier++){
   RectF fit=null;boolean conflict=false;
   for(String profile:savedProfiles(inner,quick,box,tier)){
    for(Map.Entry<String,NativeDigit> e:savedDigits.entrySet()){
     String key=e.getKey();if(!key.startsWith(profile+value.length()+"|"))continue;
     NativeDigit d=e.getValue();
     if(Math.abs(d.width-box.width())>dp(tier==2?6:12)||d.left>dp(6)||d.right>dp(6)
        ||d.inkBottom-d.inkTop<box.height()*.35f)continue;
     RectF next=new RectF(d.left,d.inkTop,box.width()-d.right,d.inkBottom);
     if(next.isEmpty()||!new RectF(0,0,box.width(),box.height()).contains(next))continue;
     if(fit==null)fit=next;else if(!agreeLocal(fit,next)){conflict=true;break;}
    }
    if(conflict)break;
   }
   if(fit!=null&&!conflict)return fit;
  }
  return null;
 }
 // When full column segmentation fails, independently learn only confirmed
 // nonoverlapping cells whose measured alpha ink has a plausible glyph shape.
 private Rect[] verifiedDigitCells(Target t,Ink ink,RectF[] cells){
  if(cells==null||cells.length!=t.nativeLabel.length())return null;
  Rect[] out=new Rect[cells.length];boolean any=false;
  for(int i=0;i<cells.length;i++){
   Rect crop=clockCellCrop(cells[i],ink.mask);if(crop==null)continue;
   boolean overlap=false;
   for(int j=0;j<cells.length;j++)if(j!=i){
    Rect other=clockCellCrop(cells[j],ink.mask);
    if(other!=null&&Rect.intersects(crop,other)){overlap=true;break;}
   }
   if(overlap)continue;
   Rect bounds=new Rect(crop.right,crop.bottom,crop.left,crop.top);int core=0;
   for(int y=crop.top;y<crop.bottom;y++)for(int x=crop.left;x<crop.right;x++){
    int alpha=ink.mask.getPixel(x,y)>>>24;
    if(alpha>0){bounds.left=Math.min(bounds.left,x);bounds.top=Math.min(bounds.top,y);bounds.right=Math.max(bounds.right,x+1);bounds.bottom=Math.max(bounds.bottom,y+1);}
    if(alpha>64)core++;
   }
   boolean colon=t.nativeLabel.charAt(i)==':'||t.nativeLabel.charAt(i)=='：';
   if(bounds.isEmpty()||core<4||bounds.width()<2||bounds.height()<ink.bounds.height()*(colon?.30f:.70f)
     ||bounds.width()>ink.bounds.height()*(colon?.40f:.95f))continue;
   // Reject a crop with ink outside the independently verified cell.
   if(bounds.left<ink.bounds.left||bounds.top<ink.bounds.top||bounds.right>ink.bounds.right||bounds.bottom>ink.bounds.bottom)continue;
   out[i]=bounds;any=true;
  }
  return any?out:null;
 }
 private String persistentInventory(){
  StringBuilder out=new StringBuilder();
  for(boolean inner:new boolean[]{true,false})for(boolean quick:new boolean[]{true,false}){
   TreeSet<Character> digits=new TreeSet<>();
   for(String key:savedDigits.keySet())if(key.contains(clockPanel(inner,quick))&&key.length()>0){
    char ch=key.charAt(key.length()-1);if(ch>='0'&&ch<='9')digits.add(ch);
   }
   if(out.length()>0)out.append("；");
   out.append(inner?"內":"外").append(quick?"快":"通").append(" ").append(digits.size()).append("/10 ").append(digits);
  }
  return out.toString();
 }
 private int nodeClockSamples,compressedRejects,sharedInnerHits;
 private int rightBearingPlans,rightBearingRejects,nativeDigitRevision;
 private int rightMeasuredPlans,rightMeasuredFallbacks;
 private String rightMeasuredDetail="尚未建立";
 private final HashMap<Integer,Long> nativeCacheRefreshAt=new HashMap<>();
 private final HashMap<Integer,Long> nativeCacheMinute=new HashMap<>();
 private int nativeCacheRefreshes,nativeClockMoves,nativeDateMoves;
 private final LinkedHashMap<String,String> nativeBoundsReport=new LinkedHashMap<>();
 private final LinkedHashMap<String,RectF> verifiedCharacterGeometry=new LinkedHashMap<>();
 private String currentGeometry(){
  if(Build.VERSION.SDK_INT<30)return "";
  try{Rect b=wm.getCurrentWindowMetrics().getBounds();android.view.Display d=wm.getDefaultDisplay();return b.toShortString()+":"+d.getRotation()+":"+service.getResources().getDisplayMetrics().densityDpi;}catch(RuntimeException e){return "";}
 }
 void configurationChanged(){
  String before=displayGeometry;
  displayChanged();
  // displayChanged already starts a new generation when geometry changes.
  if(allowed()&&before.equals(displayGeometry)){
   recoverUntil=SystemClock.uptimeMillis()+14000L;
   if(locked()){glyphCache.clear();lockedRebindUntil=Math.max(lockedRebindUntil,recoverUntil);}
   schedule(80);
  }
 }
 private void rebindLocked(){
  if(!allowed()||!locked())return;
  lockedRebuilds++;lastLockedGeometry=displayGeometry;
  lockedRebindUntil=SystemClock.uptimeMillis()+14000L;rotationQuietUntil=SystemClock.uptimeMillis()+140L;stableHeaderKey="";stableHeaderAt=0;int token=++lockRebindGeneration;
  glyphCache.clear();resetVisit();clear();handler.removeCallbacks(checkTask);scheduled=false;
  schedule(65);
  for(long delay:new long[]{200,350,600,1000,1600,2800,4200,6200,8200,10500,13200})handler.postDelayed(()->{if(token==lockRebindGeneration&&allowed()&&locked())schedule(0);},delay);
 }
 void displayChanged(){
  if(closed||!prefs.getBoolean(ENABLE,false))return;
  String next=currentGeometry();if(next.isEmpty()||next.equals(displayGeometry))return;
  driftEnd("顯示幾何變更");displayGeometry=next;rotationQuietUntil=SystemClock.uptimeMillis()+140L;stableHeaderKey="";stableHeaderAt=0;int generation=++displayGeneration;
  handler.removeCallbacks(checkTask);scheduled=false;resetVisit();clear();glyphCache.clear();emptyPanelChecks=0;
  recoverUntil=SystemClock.uptimeMillis()+8000L;
  if(allowed()){if(locked())rebindLocked();else schedule(65);}
  for(long delay:new long[]{400L,900L,1800L,3200L,5200L,7400L})handler.postDelayed(()->{if(generation==displayGeneration&&allowed())schedule(0);},delay);
 }
 private long lastPixelRequest;
 // TEST190: failed samples belong to a panel visit, not to the life of the service.
 private String panelVisit="";
 private int missingHeaderChecks,visitSamples,emptyPanelChecks,partialHeaderChecks;
 private long visitSampleMinute=-1L;
 private void resetVisit(){
  panelVisit="";missingHeaderChecks=0;visitSamples=0;visitSampleMinute=-1L;partialHeaderChecks=0;coverNoticeInk317.clear();
  pixelSerial++;pixelBusy=false;pixelAttempts.clear();pixelAttemptCounts.clear();
  // Keep verified masks for the same text and geometry, including lockscreen reuse.
  glyphCache.entrySet().removeIf(e->e.getValue().bounds==null);
 }
 private void updateVisit(ArrayList<Target> targets,boolean lockedNow,Rect screen){
  TreeSet<String> parts=new TreeSet<>();
  for(Target t:targets)if(t.kind<=1)parts.add((t.inner?"i":"o")+(t.quick?"q":"n")+":"+t.windowId);
  if(parts.isEmpty()){
   if(!panelVisit.isEmpty()&&++missingHeaderChecks>=4)resetVisit();
   return;
  }
  missingHeaderChecks=0;
  String next=(lockedNow?"L:":"U:")+screen.toShortString()+":"+parts.toString();
  if(!next.equals(panelVisit)){
   resetVisit();panelVisit=next;
  }
 }
 private String pixelReport="未啟用像素辨識";
 private final LinkedHashMap<String,Ink> inkCache=new LinkedHashMap<>();
 // Exact text, local node size, density and font scale. No locked screenshots.
 private final LinkedHashMap<String,Ink> nodeInkCache=new LinkedHashMap<>();
 private final HashMap<String,Long> pixelAttempts=new HashMap<>();
 private final HashMap<String,Integer> pixelAttemptCounts=new HashMap<>();
 private final LinkedHashMap<String,String> lastPanels=new LinkedHashMap<>();
 private String lastPanel="尚未取得有效標頭";
 private String pixelFailure="";
 private int unlockedAnchor293=0,unlockedNative293=0,unlockedWait293=0;
 private final String[] unlockedRoutes293={"尚未繪製","尚未繪製"};
 private final LinkedHashMap<String,Ink> coverNoticeInk317=new LinkedHashMap<>();
 private final LinkedHashMap<String,Ink> coverLocal332=new LinkedHashMap<>(16,.75f,true);
 private final HashMap<String,Long> coverAt332=new HashMap<>();
 private final int[] coverReuse332=new int[2];
 private static final long COVER_TTL332=120000L;
 private int coverRetry332=0,coverSave335=0,coverReject335=0,coverCooldown335=0;
 static boolean coverLocalValid332(boolean locked,boolean exact,long age,int w,int h,int mw,int mh){return !locked&&exact&&age>=0&&age<=120000L&&w==mw&&h==mh;}
 private final LinkedHashMap<String,String> coverNoticeTrace317=new LinkedHashMap<>();
 private final int[] coverNoticeSamples317=new int[2],coverNoticeWait317=new int[2];
 private int coverNoticeAnchor317=0;
 static boolean coverNoticeScope317(boolean locked,boolean inner,boolean landscape,int kind,boolean stackAligned){return !locked&&!inner&&landscape&&kind>=0&&kind<=1&&stackAligned;}
 // TEST339: keep landscape and lockscreen paths untouched.
 static boolean portraitDateScope339(boolean locked,boolean landscape,int kind,boolean quick,boolean notice){return !locked&&!landscape&&kind==1&&!quick&&notice;}
 private boolean coverStackAligned317(Rect screen,Target t,ArrayList<Rect> stacks){
  for(Rect r:stacks)if(r.width()>=dp(100)&&r.width()<screen.width()*.85f&&r.height()>=dp(40)&&r.bottom>t.box.bottom&&t.box.left>=r.left-dp(8)&&t.box.left<=r.left+dp(240)&&t.box.right<=r.right+dp(8))return true;
  return false;
 }
 private String coverNoticeKey317(int window,int kind,Rect box,RectF glyph,String value){
  return displayGeometry+"|notice317|"+window+"|"+kind+"|"+box.toShortString()+"|"+(glyph==null?"node":glyph.toShortString())+"|"+value;
 }
 private String localCoverKey332(int kind,Rect box,RectF glyph,String value){
  if(glyph==null||value.isEmpty()||glyph.isEmpty())return "";
  RectF tolerance335=new RectF(box);tolerance335.inset(-1f,-1f);if(!tolerance335.contains(glyph))return "";
  RectF relative=new RectF(glyph);relative.offset(-box.left,-box.top);
  return displayGeometry+"|"+service.getResources().getConfiguration().fontScale+"|"+service.getResources().getConfiguration().getLocales().toLanguageTags()+"|"+kind+"|"+box.width()+"x"+box.height()+"|"+relative.toShortString()+"|"+value;
 }
 private Ink localCover332(int kind,Rect box,RectF glyph,String value){
  String key=localCoverKey332(kind,box,glyph,value);if(key.isEmpty()||locked())return null;
  Ink ink=coverLocal332.get(key);if(ink==null)return null;
  long age=SystemClock.uptimeMillis()-coverAt332.getOrDefault(key,-1000000L);
  if(!coverLocalValid332(locked(),glyph!=null,age,box.width(),box.height(),ink.mask.getWidth(),ink.mask.getHeight())){coverLocal332.remove(key);coverAt332.remove(key);return null;}return ink;
 }
 private Ink localCoverTarget332(Target t){return !t.portraitDate339&&"字元座標成功".equals(t.geometryStatus)?localCover332(t.kind,t.box,t.glyphBox,t.nativeLabel):null;}
 private void rememberCover332(Target t,Ink ink){
  String key=localCoverKey332(t.kind,t.box,t.glyphBox,t.nativeLabel);if(key.isEmpty()||locked()||!"字元座標成功".equals(t.geometryStatus)){coverReject335++;return;}
  coverLocal332.put(key,ink);coverAt332.put(key,SystemClock.uptimeMillis());coverSave335++;
  while(coverLocal332.size()>24){String first=coverLocal332.keySet().iterator().next();coverLocal332.remove(first);coverAt332.remove(first);}
 }
 private String captureKey317(Target t){return t.coverNotice317?coverNoticeKey317(t.windowId,t.kind,t.box,t.glyphBox,t.nativeLabel):displayGeometry+inkGeometrySuffix(t.inner,t.quick,t.kind,t.box,t.nativeLabel);}
 private void recordCoverNotice317(Label l,String route){
  if(!l.coverNotice317)return;
  l.getLocationOnScreen(l.screenOrigin);
  coverNoticeTrace317.put(displayGeometry+"|"+(l.kind==0?"時間":"日期"),"節點"+l.box.toShortString()+" 字元"+(l.glyphBox==null?"無":l.glyphBox.toShortString())+" 實窗"+Arrays.toString(l.screenOrigin)+" 局部"+(l.box.left-l.screenOrigin[0])+","+(l.box.top-l.screenOrigin[1])+" "+route);
  while(coverNoticeTrace317.size()>8)coverNoticeTrace317.remove(coverNoticeTrace317.keySet().iterator().next());
 }
 private void publishReport(){
  StringBuilder b=new StringBuilder(lastPanel);
   b.append("\nTEST293 內屏解鎖右側：視窗重新定錨 ").append(unlockedAnchor293).append("；原廠備援切換 ").append(unlockedNative293).append("；無相容輪廓保留原廠 ").append(unlockedWait293).append("；時間／日期繪法 ").append(Arrays.toString(unlockedRoutes293));
  b.append("\nTEST317 外屏解鎖橫向通知：重新定錨 ").append(coverNoticeAnchor317).append("；原廠輪廓 ").append(Arrays.toString(coverNoticeSamples317)).append("；等待原廠 ").append(Arrays.toString(coverNoticeWait317));
  b.append("\nTEST339 內外屏解鎖直向通知日期：僅現場輪廓／無有效輪廓保留原廠");
   for(Map.Entry<String,String> e:coverNoticeTrace317.entrySet())b.append("\n").append(e.getKey()).append(" ").append(e.getValue());
  b.append("\nTEST332 外屏通知時間／日期快取命中：").append(Arrays.toString(coverReuse332)).append("；局部快取數：").append(coverLocal332.size()).append("；取樣期限排程：").append(coverRetry332).append("；TEST335 快取保存／拒絕／等待補查：").append(coverSave335).append("/").append(coverReject335).append("/").append(coverCooldown335);
   b.append("\n顯示幾何：").append(displayGeometry).append("；鎖屏旋轉重建：").append(SystemClock.uptimeMillis()<lockedRebindUntil?"進行中":"待命").append("；過渡重複標頭排除：").append(transitionRejects).append("\n鎖屏重建次數：").append(lockedRebuilds).append("；最近鎖屏幾何：").append(lastLockedGeometry).append("；鎖屏字元穩定保留：").append(retainedLockedGlyphs);
  b.append("\n動態追蹤移動次數：").append(liveMoves).append("；鎖屏視窗位置修正：").append(originRepairs).append("；排除讀取中移動標頭：").append(changedDuringRead);
   b.append("\n鎖屏現場讀取：").append(freshLockReads).append("；過期字元排除：").append(expiredLockGlyphs).append("；同標頭局部保留：").append(heldLocalGlyphs).append("；緩衝視窗重置：").append(anchorRecenters).append("；繪法切換：").append(routeChanges).append("；寬度變更字形保留：").append(flexGlyphHits).append("；寬度相容遮罩命中：").append(flexMaskHits);
   b.append("\n內外屏原廠數字分割樣本：").append(nodeClockSamples).append("；過渡縮小排除：").append(compressedRejects).append("；內屏左右標頭相容字元命中：").append(sharedInnerHits).append("\n獨立定位排除：時鐘 ").append(clockIndependentRejects).append("；日期 ").append(dateIndependentRejects);
   b.append("\n鎖屏輪廓透明邊緣增益（%）：時鐘 ").append(prefs.getInt("shade_lock_clock_ink_alpha_v216",0)).append("；日期 ").append(prefs.getInt("shade_lock_date_ink_alpha_v216",0)).append("；單次繪製／不擴張筆畫");
    b.append("\n原廠視窗快取刷新：").append(nativeCacheRefreshes).append("；原廠節點變動：時鐘 ").append(nativeClockMoves).append("；日期 ").append(nativeDateMoves);
    for(Map.Entry<String,String> e:nativeBoundsReport.entrySet())b.append("\n").append(e.getKey()).append(" ").append(e.getValue());
    if(!driftEvents.isEmpty()){
    b.append("\nTEST240 鎖屏跑位時間軸（節=原廠節點，字=字元範圍，畫=估計繪製範圍；最新在下）：");
    for(String event:driftEvents)b.append("\n").append(event);
   }
   if(!lockTrace.isEmpty()){
    b.append("\n鎖屏定位紀錄（依方向保留）：");
    for(Map.Entry<String,String> e:lockTrace.entrySet())b.append("\n").append(e.getKey()).append(" ").append(e.getValue());
   }
   b.append("\n原廠數字樣本庫（記憶體／解鎖學習）：").append(digitInventory());
   b.append("\nTEST240 內屏右側原廠字距方案：成功 ").append(rightBearingPlans).append("｜維持舊備援 ").append(rightBearingRejects);
   b.append("\nTEST240 右側逐字實測校正：命中 ").append(rightMeasuredPlans).append("｜舊方案備援 ").append(rightMeasuredFallbacks).append("｜").append(rightMeasuredDetail);
   b.append("\nTEST240 右側輪廓：逐字遮罩／16%鄰接覆蓋差／上限40 alpha／方向獨立快取／冒號不變");
   b.append("\nTEST240 日期實測寬度分組：本次保存 ").append(dateVariantWrites).append("｜不同分組命中 ").append(dateVariantHits.size());
   b.append("\n原廠單字遮罩（本機保留／含不同方向樣本）：").append(persistentInventory()).append("｜樣本 ").append(savedDigits.size()).append("/").append(DIGIT_LIMIT);
   b.append("\n日期完整本機原廠輪廓：").append(dateMasks.size()).append("/").append(DATE_MASK_LIMIT)
    .append("｜啟動載入：").append(dateLoaded).append("｜本次保存：").append(dateWrites);
   for(String panel:new String[]{"iq","in","oq","on"}){
    b.append("\n日期 ").append(panel).append(" 保存：").append(dateSaveStatus.getOrDefault(panel,"尚未取樣"))
     .append("｜還原：").append(dateRestoreStatus.getOrDefault(panel,"尚未嘗試"));
   }
   for(String panel:new String[]{"iq","in","oq","on"}){
    int count=0;for(String key:dateMasks.keySet())if(key.startsWith(panel+":"))count++;
    b.append("｜").append(panel).append(" ").append(count);
   }
   b.append("\n日期原廠單字遮罩（本機保留）：").append(coverGlyphs.size()).append("/").append(COVER_GLYPH_LIMIT);
   for(String panel:new String[]{"i:q","i:n","o:q","o:n"}){
    java.util.TreeSet<Character> chars=new java.util.TreeSet<>();
    for(String key:coverGlyphs.keySet())if(key.startsWith("v225:"+panel+":"))try{chars.add((char)Integer.parseInt(key.substring(key.lastIndexOf(':')+1)));}catch(RuntimeException ignored){}
    b.append("｜").append(panel).append(" ").append(chars.size()).append(" ").append(chars);
   }
  b.append("\n最近像素取樣：").append(pixelReport);
  if(!lastPanels.isEmpty()){
   b.append("\n各面板最近有效紀錄：");
   for(Map.Entry<String,String> e:lastPanels.entrySet())b.append("\n").append(e.getKey()).append("：").append(e.getValue());
  }
  b.append("\n收合面板不清除有效紀錄；只分析時間日期，不儲存或上傳畫面。");
  b.append("\nTEST362 時間日期｜主掃描／背景像素／主提交最長ms：").append(headerScanMax362).append("/").append(headerReadMax362).append("/").append(headerApplyMax362).append("｜背景完成／過期拒絕：").append(headerReadCount362).append("/").append(headerStale362);
  b.append("\nTEST363 時間日期｜掃描節點／略過快捷鍵子樹：").append(headerNodes363).append("/").append(headerPruned363);
  report=b.toString();
 }
 private void pixelStatus(String message){pixelReport=message;publishReport();}
 private String panelName(boolean inner,boolean quick,boolean lockedNow){
  return (inner?"內":"外")+"屏"+(quick?"快速設定":"通知")+(lockedNow?"（鎖屏）":"（解鎖）");
 }
 private void schedule(long delay){
  if(closed)return;
  long due=Math.max(SystemClock.uptimeMillis()+Math.max(0L,delay),headerScanResume363);
  if(scheduled&&checkDue<=due)return;
  handler.removeCallbacks(checkTask);scheduled=true;checkDue=due;
  handler.postAtTime(checkTask,due);
 }
 private final Runnable checkTask=this::check;
 ShadeTextGradient(AccessibilityService service,SharedPreferences prefs){
  this.service=service;this.prefs=prefs;wm=service.getSystemService(WindowManager.class);
  keyguard=service.getSystemService(KeyguardManager.class);power=service.getSystemService(PowerManager.class);lastReset=prefs.getInt("shade_text_pixel_reset",0);loadNativeDigits();loadCoverGlyphs();loadDateMasks();
 }
 void refresh(){if(closed)return;if(!prefs.getBoolean(ENABLE,false)){hide();return;}schedule(25);}
  private boolean sameLiveHeader(Label l,Target t){return l.kind==t.kind&&l.quick==t.quick&&l.inner==t.inner&&l.coverNotice317==t.coverNotice317&&l.windowId==t.windowId&&l.createdLocked==locked()&&l.geometryAtCreation.equals(displayGeometry);}
  private boolean trackable(Collection<Target> targets){
   if(targets.size()!=views.size()||targets.isEmpty())return false;
   for(Target t:targets){boolean found=false;for(Label l:views)if(sameLiveHeader(l,t)&&Math.abs(l.box.centerX()-t.box.centerX())<=dp(48)&&Math.abs(l.box.centerY()-t.box.centerY())<=dp(48)){found=true;break;}if(!found)return false;}
   return true;
  }
 void hide(){coverLocal332.clear();coverAt332.clear();driftEnd("面板服務隱藏");stableHeaderKey="";stableHeaderAt=0;displayGeneration++;lockRebindGeneration++;lockedRebindUntil=0;recoverUntil=0;handler.removeCallbacks(checkTask);scheduled=false;resetVisit();clear();}
 void close(){closed=true;hide();headerWorker362.shutdown();}
 private int dp(float n){return Math.round(n*service.getResources().getDisplayMetrics().density);}
 private boolean locked(){return keyguard==null||keyguard.isKeyguardLocked();}
 private boolean allowed(){return !WalletQuiet335.suppress336(service)&&!closed&&prefs.getBoolean(ENABLE,false)&&wm!=null&&power!=null&&power.isInteractive()&&keyguard!=null&&(!locked()||prefs.getBoolean("shade_text_lock_quick",false)||prefs.getBoolean("shade_text_lock_inner_notice",false));}
 private static boolean sys(AccessibilityNodeInfo n){return n!=null&&"com.android.systemui".contentEquals(n.getPackageName()==null?"":n.getPackageName());}
 private static String id(AccessibilityNodeInfo n){String s=n.getViewIdResourceName();return s!=null&&s.startsWith("com.android.systemui:id/")?s.substring(s.lastIndexOf('/')+1):"";}
 private static boolean one(String s,String... names){for(String n:names)if(n.equals(s))return true;return false;}
 private static final class Target {
  final int kind;final Rect box;boolean quick,inner;String nativeLabel="",headerId="";RectF glyphBox;RectF[] characters;int windowId=-1;Rect windowBox;
  String geometryStatus="尚未取得字元";boolean changedDuringRead,coverNotice317,portraitDate339;long glyphAt;
  Rect nativeWindowLocal;
  Target(int kind,Rect box){this.kind=kind;this.box=new Rect(box);}
 }
 private static final class Scan {
  final ArrayList<Target> targets=new ArrayList<>();
  final ArrayList<Rect> quickMarkers=new ArrayList<>(),noticeMarkers=new ArrayList<>(),noticeStacks317=new ArrayList<>();
  final LinkedHashSet<String> ids=new LinkedHashSet<>();
  int visited;
  boolean credential;
 }
 private static String cleanHeader(CharSequence raw,int kind,boolean inner){
  if(raw==null||raw.length()>40)return "";
  String v=raw.toString().trim().replace("\u200e","").replace("\u200f","");
  if(inner){
   v=v.replaceAll("[\\u061c\\u202a-\\u202e\\u2066-\\u2069\\ufeff]","");
   v=v.replace('\u00a0',' ').replace('\u202f',' ').replace('\u3000',' ').trim();
  }
  if(kind==0&&v.matches("[0-9]{1,2}[:：][0-9]{2}"))return v;
  if(kind==1){
   String test=inner?v.replaceAll(" +",""):v;
   if(test.matches("[0-9]{1,2}月[0-9]{1,2}日[ \\u00A0]*(星期|週|周)?[一二三四五六日天]?"))return v;
  }
  return "";
 }
 private void scan(AccessibilityNodeInfo n,Rect panel,Rect screen,Scan result,int depth){
  if(n==null||!sys(n)||depth>22||result.visited++>=900)return;
  String id=id(n);headerNodes363++;
  // Skip notification row subtrees. Never call getText/contentDescription.
  if(one(id,"expandable_notification_row","notification_row","notification_content","notification_template","notification_children_container","notification_main_column","media_metadata","media_metadata_container","media_title","media_artist"))return;
  Rect r=new Rect();n.getBoundsInScreen(r);
  // A tile label/icon is not a clock/date or a notification footer. Keep
  // credential checks on the node itself; skip only its known control subtree.
  if(sys(n)&&!n.isPassword()&&(id.startsWith("TileIcon:")||one(id,"label_group","tile_label","qs_tile_label","tile_text","app_label"))){headerPruned363++;return;}
  if(n.isVisibleToUser()&&Rect.intersects(r,panel)){
   String clsName=String.valueOf(n.getClassName()).toLowerCase(Locale.ROOT);
   if(n.isPassword()||id.contains("bouncer")||id.contains("pin_entry")||id.contains("password_entry")||id.contains("keyguard_security")||id.contains("security_container")||id.contains("lock_pattern")||clsName.contains("bouncer")||clsName.contains("keyguardpin")||clsName.contains("keyguardpassword")||clsName.contains("lockpatternview"))result.credential=true;
   if(one(id,"qs_panel","quick_qs_panel","quick_settings_panel","qs_container","qs_container_impl","qs_header","quick_status_bar_header","sec_qs_panel","qs_paged_tile_layout","quick_settings_container","qs_tile_layout","sec_quick_qs_panel","qs_tile_page")&&r.width()>=dp(60))result.quickMarkers.add(new Rect(r));
   if(one(id,"notification_stack_scroller","notification_list","notification_container","notification_stack_scroll_layout","notification_stack_scroller_container","notification_list_container","notification_content_container","notification_scroll_view","notification_panel_view","empty_shade_view","no_notifications","empty_shade_text","no_notifications_text","notification_settings_text","notification_settings_button","notification_setting_text","manage_notifications","manage_notification","notification_settings")&&r.width()>=dp(20))result.noticeMarkers.add(new Rect(r));
   if(one(id,"notification_stack_scroller","notification_stack_scroll_layout","notification_stack_scroller_container","notification_list_container")&&panel.contains(r)&&screen.contains(r))result.noticeStacks317.add(new Rect(r));
    CharSequence cls=n.getClassName();String cl=cls==null?"":cls.toString();
   boolean text=cl.endsWith("TextView")||cl.endsWith("TextClock")||cl.endsWith("Button");
   boolean header=r.top>=Math.max(panel.top,screen.top+dp(28))&&r.top<=panel.top+dp(180);
   if(!id.isEmpty()&&result.ids.size()<40&&(id.contains("clock")||id.contains("date")||id.contains("header")||id.contains("notification")||id.contains("shade")||id.startsWith("qs_")))result.ids.add(id);
   int kind=-1;
   if(text&&header&&one(id,"clock","qs_clock","header_clock","qs_header_clock","shade_header_clock","notification_panel_clock","clock_text","date_time_clock","notification_clock","notification_header_clock","notification_shade_clock","notification_panel_header_clock"))kind=0;
   if(text&&header&&one(id,"date","qs_date","header_date","qs_header_date","shade_header_date","date_view","date_text","date_time_date","notification_date","notification_header_date","notification_shade_date","notification_panel_header_date"))kind=1;
   if(text&&one(id,"no_notifications","empty_shade_text","no_notifications_text"))kind=2;
   if(text&&one(id,"notification_settings_text","notification_settings_button","notification_setting_text","manage_notifications","manage_notification"))kind=3;
   // Refresh only already allowlisted clock/date nodes.
    if(kind>=0&&kind<=1&&locked()){
     try{
      if(!n.refresh()||!n.isVisibleToUser())kind=-1;
      else{n.getBoundsInScreen(r);freshLockReads++;
       if(r.top<Math.max(panel.top,screen.top+dp(28))||r.top>panel.top+dp(180))kind=-1;}
     }catch(RuntimeException ignored){kind=-1;}
    }
    if(kind>=0&&r.width()>=dp(12)&&r.height()>=dp(10)&&r.height()<=dp(72)&&r.width()<=Math.min(panel.width(),dp(300))&&panel.contains(r)&&screen.contains(r)){
    boolean duplicate=false;for(Target t:result.targets)if(t.kind==kind&&Rect.intersects(t.box,r))duplicate=true;
    if(!duplicate&&result.targets.size()<12){
     Target t=new Target(kind,r);t.headerId=id;
     if(kind<=1&&locked()&&Build.VERSION.SDK_INT>=34){
      try{Rect local=new Rect();n.getBoundsInWindow(local);if(!local.isEmpty())t.nativeWindowLocal=local;}catch(RuntimeException ignored){}
     }
     // Only the already allowlisted SystemUI time/date label itself. Never
     // read notification rows, messages, settings buttons or credentials.
     if(kind<=1&&!result.credential){
      boolean innerDisplay=Math.min(screen.width(),screen.height())>=dp(600);
      CharSequence value=n.getText();
      t.nativeLabel=cleanHeader(value,kind,innerDisplay);
      if(innerDisplay&&t.nativeLabel.isEmpty()){
       // Only this already allowlisted, non-password clock/date node.
       // Accept description only if it is exactly a validated clock/date string.
       CharSequence description=n.getContentDescription();
       t.nativeLabel=cleanHeader(description,kind,true);
      }
      t.geometryStatus=t.nativeLabel.isEmpty()?"標頭文字未提供或格式不符":"標頭文字已確認";
      if(!t.nativeLabel.isEmpty()&&prefs.getBoolean("shade_text_auto_"+(innerDisplay?"inner":"outer"),false)){
       t.glyphBox=characterBounds(n,r,t.nativeLabel,value,innerDisplay,t);
       t.geometryStatus=t.glyphBox==null?"無精細字元座標":"字元座標成功";
      }
     }
     // Ignore unverified inner header text rather than synthesizing a duplicate.
     if(!t.changedDuringRead&&(kind>1||Math.min(screen.width(),screen.height())<dp(600)||!t.nativeLabel.isEmpty()))result.targets.add(t);
    }
   }
  }
  for(int i=0;i<n.getChildCount()&&result.visited<900;i++){
   AccessibilityNodeInfo child=n.getChild(i);
   if(child!=null)try{scan(child,panel,screen,result,depth+1);}finally{child.recycle();}
  }
 }
 private static final class GlyphSample {
  final long at=SystemClock.uptimeMillis();final RectF bounds;final RectF[] characters;
  GlyphSample(RectF r,RectF[] c){bounds=r==null?null:new RectF(r);characters=c;}
 }
 private final LinkedHashMap<String,GlyphSample> glyphCache=new LinkedHashMap<>();
 // Android's optional per-character layout geometry, not a screen capture.
 // Only known time/date nodes with validated text reach this method.
 private RectF characterBounds(AccessibilityNodeInfo n,Rect nodeBounds,String label,CharSequence raw,boolean inner,Target target){
  if(Build.VERSION.SDK_INT<26||n.isPassword()||raw==null||label.length()<3||raw.length()>40||(!inner&&!label.contentEquals(raw)))return null;
  if(inner&&!label.equals(cleanHeader(raw,id(n).contains("date")?1:0,true)))return null;
  String key=displayGeometry+":"+(locked()?"L:":"U:")+(inner?"i:":"o:")+n.getWindowId()+":"+id(n)+":"+nodeBounds.toShortString()+":"+raw.toString();
  GlyphSample cached=glyphCache.get(key);
  if(cached!=null&&SystemClock.uptimeMillis()-cached.at<(locked()?(cached.bounds==null?150L:250L):(cached.bounds==null?500L:1800L))){target.characters=cached.characters;target.glyphAt=cached.at;return cached.bounds==null?null:new RectF(cached.bounds);}
  RectF result=null;RectF[] characters=null;
  try{
   String extra=AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_KEY;
   List<String> available=n.getAvailableExtraData();
   if(available!=null&&available.contains(extra)){
    Bundle args=new Bundle();
    args.putInt(AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_ARG_START_INDEX,0);
    args.putInt(AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_ARG_LENGTH,raw.length());
    if(n.refreshWithExtraData(extra,args)){
     if(locked()||!inner&&wm.getCurrentWindowMetrics().getBounds().width()>wm.getCurrentWindowMetrics().getBounds().height()){
      Rect current=new Rect();n.getBoundsInScreen(current);
      if(!current.equals(nodeBounds)||!n.isVisibleToUser()||!label.equals(cleanHeader(n.getText(),id(n).contains("date")?1:0,inner))){
       target.changedDuringRead=true;changedDuringRead++;return null;
      }
     }
     Parcelable[] boxes=n.getExtras().getParcelableArray(extra);
     if(boxes!=null&&boxes.length==raw.length()){
      RectF union=new RectF();int count=0;
      RectF[] per=label.contentEquals(raw)?new RectF[raw.length()]:null;
      for(int i=0;i<boxes.length;i++){
       char ch=raw.charAt(i);if(Character.isWhitespace(ch)||(inner&&(Character.isSpaceChar(ch)||Character.getType(ch)==Character.FORMAT)))continue;
       if(!(boxes[i] instanceof RectF)){count=-100;break;}
       RectF r=(RectF)boxes[i];
       if(r.isEmpty()||!new RectF(nodeBounds).contains(r)){count=-100;break;}
       union.union(r);count++;if(per!=null)per[i]=new RectF(r);
      }
      if(count>=3&&union.width()>0&&union.height()>0&&union.height()<=nodeBounds.height()){result=union;characters=per;}
     }
    }
   }
  }catch(RuntimeException ignored){}
  if(glyphCache.size()>=32)glyphCache.clear();
  target.characters=characters;GlyphSample sample=new GlyphSample(result,characters);target.glyphAt=sample.at;glyphCache.put(key,sample);
  return result==null?null:new RectF(result);
 }
 private boolean nearby(ArrayList<Rect> markers,Target t){for(Rect r:markers)if(t.box.centerX()>=r.left&&t.box.centerX()<r.right)return true;return false;}
 private void check(){
  long began362=SystemClock.uptimeMillis();
  if(began362<headerScanResume363){scheduled=false;schedule(headerScanResume363-began362);return;}
  try{checkHeader362();}finally{long duration=SystemClock.uptimeMillis()-began362;headerScanMax362=Math.max(headerScanMax362,duration);headerScanResume363=SystemClock.uptimeMillis()+(duration>=32?Math.min(120L,duration/2):0L);}
 }
 private void checkHeader362(){
  scheduled=false;
  if(!allowed()){coverLocal332.clear();coverAt332.clear();driftEnd("服務暫停／螢幕非互動");nativeCacheRefreshAt.clear();nativeCacheMinute.clear();resetVisit();clear();return;}
  String geometry=currentGeometry();if(!geometry.isEmpty()&&!geometry.equals(displayGeometry)){displayChanged();return;}
  boolean activePanel=false;
  boolean lockState=locked();if(lockState!=lastLockedState){coverLocal332.clear();coverAt332.clear();driftEnd("鎖屏狀態切換");lastLockedState=lockState;stableHeaderKey="";stableHeaderAt=0;glyphCache.clear();resetVisit();clear();}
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
     // Refresh only a previously tracked SystemUI panel subtree while locked.
     // No screen capture, global cache disable or additional polling loop.
     boolean refreshed=false;
     if(lockedNow&&Build.VERSION.SDK_INT>=33&&sys(node)&&shouldRefreshNativeWindow(win.getId())){
      try{refreshed=service.clearCachedSubtree(node);}catch(RuntimeException ignored){}
     }
     if(refreshed){
      nativeCacheRefreshes++;glyphCache.clear();
      node.recycle();node=win.getRoot();if(node==null)continue;
     }
    Scan result=new Scan();
    try{if(!sys(node))continue;scan(node,panel,screen,result,0);}finally{node.recycle();}
    if(result.credential){credential=true;continue;}
    boolean inner=Math.min(screen.width(),screen.height())>=dp(600);
    if(!focused&&!(lockedNow&&((inner&&prefs.getBoolean("shade_text_lock_inner_notice",false)&&!result.noticeMarkers.isEmpty())||(prefs.getBoolean("shade_text_lock_quick",false)&&!result.quickMarkers.isEmpty()))))continue;
    if(result.quickMarkers.isEmpty()&&result.noticeMarkers.isEmpty()&&result.targets.isEmpty())continue;
    activePanel=true;ids.addAll(result.ids);
    for(Target t:result.targets){
     boolean quick=nearby(result.quickMarkers,t),notice=nearby(result.noticeMarkers,t);
     t.inner=inner;t.windowId=win.getId();t.windowBox=new Rect(panel);
     t.coverNotice317=coverNoticeScope317(lockedNow,inner,screen.width()>screen.height(),t.kind,notice&&coverStackAligned317(screen,t,result.noticeStacks317));
     if(t.coverNotice317)t.quick=false;
     else if(t.kind>=2){if(!notice||lockedNow)continue;t.quick=false;}
     else if(inner&&t.box.centerX()<screen.centerX()&&notice)t.quick=false;
     else if(quick&&!notice)t.quick=true;
     else if(notice&&!quick)t.quick=false;
     else if(quick&&notice&&inner)t.quick=t.box.centerX()>screen.centerX();
     else if(quick&&notice)t.quick=true;
     else continue;
     // TEST339: share exact-window capture/anchor only for the unlocked portrait notification date.
      t.portraitDate339=portraitDateScope339(lockedNow,screen.width()>screen.height(),t.kind,t.quick,notice)
       &&pixelEnabled(inner)&&prefs.getBoolean("shade_text_auto_"+(inner?"inner":"outer"),false);
      if(t.portraitDate339)t.coverNotice317=true;
      // On keyguard draw only verified header labels, never notification
     // contents, buttons, or credential surfaces.
     if(lockedNow){
      if(t.kind>=2||t.nativeLabel.isEmpty())continue;
      if(t.quick&&(!quick||!prefs.getBoolean("shade_text_lock_quick",false)))continue;
      if(!t.quick&&(!inner||!notice||!prefs.getBoolean("shade_text_lock_inner_notice",false)))continue;
     }
     if(t.quick)q++;else n++;
     if(selected.size()<8)selected.add(t);
    }
   }
   if(credential){hide();return;}
   RainbowGradient quick=new RainbowGradient(prefs,QUICK);
   RainbowGradient notice=prefs.getInt(NOTIFY+"mode",0)==4?quick:new RainbowGradient(prefs,NOTIFY);
   ArrayList<Target> render=new ArrayList<>();
   for(Target t:selected)if((t.quick?quick:notice).enabled())render.add(t);
   // Do not draw two sets of headers while Samsung animates between panels.
   // One header of each kind per panel, or one per kind on the cover display.
   if(lockedNow){
    if(SystemClock.uptimeMillis()<rotationQuietUntil){
     driftEnd("旋轉過渡");clear();schedule(Math.max(40L,rotationQuietUntil-SystemClock.uptimeMillis()));return;
    }
    render=independentLockedHeaders(render);
    q=0;n=0;
    for(Target t:render){if(t.quick)q++;else n++;}
    if(render.isEmpty()&&views.isEmpty()&&activePanel)schedule(90);
   }else if(SystemClock.uptimeMillis()<recoverUntil){
    TreeMap<String,Target> unique=new TreeMap<>();
    boolean conflict=false;
    for(Target t:render){
     if(t.kind>1)continue;
     String key=(t.inner?(t.quick?"iq":"in"):"outer")+":"+t.kind;
     Target old=unique.get(key);
     if(old==null)unique.put(key,t);
     else if(!old.box.equals(t.box)||!old.nativeLabel.equals(t.nativeLabel)||old.quick!=t.quick)conflict=true;
     else if(old.glyphBox==null&&t.glyphBox!=null)unique.put(key,t);
    }
    // Clock and date must belong to the same native window and header.
    for(Target a:unique.values())for(Target b:unique.values()){
     if(a.kind==0&&b.kind==1&&a.inner==b.inner&&(!a.inner||a.quick==b.quick)){
      if(a.windowId!=b.windowId||a.quick!=b.quick||Math.abs(a.box.centerY()-b.box.centerY())>dp(18)
        ||b.box.left<a.box.left||b.box.left-a.box.right>dp(60))conflict=true;
     }
    }
    StringBuilder signature=new StringBuilder(displayGeometry).append(lockedNow);
    for(Map.Entry<String,Target> e:unique.entrySet()){
     Target t=e.getValue();signature.append(e.getKey()).append(t.windowId).append(t.box.toShortString());
    }
    long now=SystemClock.uptimeMillis();String next=signature.toString();
    if(conflict||unique.isEmpty()||now<rotationQuietUntil){
     driftEnd(conflict?"標頭衝突":unique.isEmpty()?"標頭消失":"旋轉過渡");
     stableHeaderKey="";stableHeaderAt=0;clear();
     if(conflict)transitionRejects++;
     if(activePanel||now<recoverUntil||now<lockedRebindUntil)schedule(180);
     return;
    }
    if(!next.equals(stableHeaderKey)){
     stableHeaderKey=next;stableHeaderAt=now;
      if(!trackable(unique.values())){clear();schedule(75);return;}
      lastLiveMove=now;
    }
    if(lockedNow&&now-stableHeaderAt<700L){
      boolean clipped=false;
      for(Target t:unique.values())if(compressedHeader(t)){clipped=true;break;}
      if(clipped){compressedRejects++;clear();schedule(150);return;}
     }
     if(now-stableHeaderAt<75L&&!trackable(unique.values())){schedule(75);return;}
    render.clear();render.addAll(unique.values());q=0;n=0;
    for(Target t:render){if(t.quick)q++;else n++;}
   }
   int reset=prefs.getInt("shade_text_pixel_reset",0);
   if(reset!=lastReset){lastReset=reset;coverLocal332.clear();coverAt332.clear();resetVisit();inkCache.clear();nodeInkCache.clear();coverDates.clear();pixelAttempts.clear();pixelAttemptCounts.clear();glyphCache.clear();inkGeometry.clear();inkGlyphGeometry.clear();clockCellGeometry.clear();nodeClockDigits.clear();/* TEST221: a position reset is not a digit-library deletion. */verifiedCharacterGeometry.clear();lockedCharacterGeometry.clear();localLockedShapes.clear();lastPanels.clear();lastPanel="等待重新辨識";pixelStatus("等待重新辨識");}
   updateVisit(render,lockedNow,screen);
   if(!lockedNow)for(Target t:render){
    if(t.kind>1||t.glyphBox==null||t.nativeLabel.isEmpty())continue;
    RectF local=new RectF(t.glyphBox);local.offset(-t.box.left,-t.box.top);
    if(verifiedCharacterGeometry.size()>=96)verifiedCharacterGeometry.remove(verifiedCharacterGeometry.keySet().iterator().next());
    verifiedCharacterGeometry.put(displayGeometry+inkGeometrySuffix(t.inner,t.quick,t.kind,t.box,t.nativeLabel),local);
   }
   // A later accessibility pass may omit optional character locations.
   // Do not replace a verified current window's geometry with a guess.
   if(lockedNow)for(Target t:render){
    if(t.kind>1||t.glyphBox!=null||t.nativeLabel.isEmpty())continue;
    for(Label l:views){
     if(!l.createdLocked||!l.geometryAtCreation.equals(displayGeometry)||l.windowId!=t.windowId
       ||l.kind!=t.kind||l.inner!=t.inner||l.quick!=t.quick
       ||l.box.height()!=t.box.height()||(t.kind==0&&l.box.width()!=t.box.width())
       ||!l.nativeLabel.equals(t.nativeLabel)||l.glyphBox==null)continue;
     // Same visible native window, geometry, label and component dimensions:
     // retain only LOCAL character shape for this visit, translating it with
     // freshly read node coordinates. Never reuse old absolute positions.
     int dx=t.box.left-l.box.left,dy=t.box.top-l.box.top;
     t.glyphBox=new RectF(l.glyphBox);t.glyphBox.offset(dx,dy);
     if(!new RectF(t.box).contains(t.glyphBox)){t.glyphBox=null;continue;}
     if(l.characters!=null){
      t.characters=new RectF[l.characters.length];
      for(int i=0;i<l.characters.length;i++)if(l.characters[i]!=null){t.characters[i]=new RectF(l.characters[i]);t.characters[i].offset(dx,dy);}
     }
     t.glyphAt=l.glyphAt;
     t.geometryStatus="同一標頭局部字元保留（非本次取樣）";retainedLockedGlyphs++;heldLocalGlyphs++;if(l.box.width()!=t.box.width())flexGlyphHits++;break;
    }
   }
   // Same current window, orientation, panel, text, height and font scale.
   // Retain local glyph cells rather than the width of a TextView.
   if(lockedNow)for(Target t:render){
    if(t.kind>1||t.nativeLabel.isEmpty()||!safeNodeRegion(t))continue;
    String key=localShapeKey(t);
    if(t.glyphBox!=null&&"字元座標成功".equals(t.geometryStatus)){
     RectF local=new RectF(t.glyphBox);local.offset(-t.box.left,-t.box.top);
     if(!new RectF(0,0,t.box.width(),t.box.height()).contains(local))continue;
     RectF[] chars=translateCharacters(t.characters,-t.box.left,-t.box.top);
     if(localLockedShapes.size()>=96&&!localLockedShapes.containsKey(key))localLockedShapes.remove(localLockedShapes.keySet().iterator().next());
     localLockedShapes.put(key,new GlyphSample(local,chars));
    }else if(t.glyphBox==null){
     GlyphSample old=localLockedShapes.get(key);
     if(old==null){
      // Same window and panel, height, font scale, density and exact text;
      // never transfer screen coordinates. Ambiguous local cells are rejected.
      String suffix=key.substring(displayGeometry.length());
      for(Map.Entry<String,GlyphSample> e:localLockedShapes.entrySet()){
       String k=e.getKey();if(!k.endsWith(suffix))continue;
       String geom=k.substring(0,k.length()-suffix.length());
       if(!geom.endsWith(":"+service.getResources().getDisplayMetrics().densityDpi))continue;
       GlyphSample candidate=e.getValue();if(candidate.bounds==null)continue;
       if(old==null)old=candidate;
       else if(!agreeLocal(old.bounds,candidate.bounds)||!sameCells(old.characters,candidate.characters)){old=null;break;}
      }
     }
     boolean shared=false;
     if(old==null&&t.inner){old=sharedInnerShape(t);shared=old!=null;}
     if(old==null||old.bounds==null||!new RectF(0,0,t.box.width(),t.box.height()).contains(old.bounds))continue;
     t.glyphBox=new RectF(old.bounds);t.glyphBox.offset(t.box.left,t.box.top);
     t.characters=translateCharacters(old.characters,t.box.left,t.box.top);
     t.glyphAt=old.at;t.geometryStatus=shared?"內屏左右相容局部字元（估計，非本次取樣）":"相符標頭局部字形備援（可跨方向）";flexGlyphHits++;if(shared)sharedInnerHits++;
    }
   }
   // Learn local character bounds from stable, allowlisted locked headers too.
   // Absolute coordinates are never copied from the opposite orientation.
   if(lockedNow)for(Target t:render){
    if(t.kind>1||t.glyphBox==null||t.nativeLabel.isEmpty()||!safeNodeRegion(t)
      ||t.geometryStatus.startsWith("內屏左右相容"))continue;
    RectF local=new RectF(t.glyphBox);local.offset(-t.box.left,-t.box.top);
    if(!new RectF(0,0,t.box.width(),t.box.height()).contains(local))continue;
    if(lockedCharacterGeometry.size()>=96)lockedCharacterGeometry.remove(lockedCharacterGeometry.keySet().iterator().next());
    lockedCharacterGeometry.put(displayGeometry+inkGeometrySuffix(t.inner,t.quick,t.kind,t.box,t.nativeLabel),local);
   }
   String afterScan=currentGeometry();
   if(!afterScan.isEmpty()&&!afterScan.equals(displayGeometry)){displayChanged();return;}
   if(lockedNow!=locked()){clear();schedule(80);return;}
   reconcile(render,quick,notice);
   if(lockedNow)for(Target t:render){
    if(t.kind>1)continue;
    String key=panelName(t.inner,t.quick,true)+" "+(screen.width()>screen.height()?"橫":"直")+" "+(t.kind==0?"時間":"日期");
    String actual="未建立";
    for(Label l:views)if(sameLiveHeader(l,t)&&l.isLaidOut()){
     int[] p=new int[2];l.getLocationOnScreen(p);
     int dx=t.box.left-p[0],dy=t.box.top-p[1];
     boolean fits=l.createdLocked&&dx>=0&&dy>=0&&dx+t.box.width()<=l.getWidth()&&dy+t.box.height()<=l.getHeight();
     actual=(fits?t.box.left:p[0])+","+(fits?t.box.top:p[1])+" Δ"+(fits?0:dx)+","+(fits?0:dy)+" 實窗"+p[0]+","+p[1]+" 局部"+dx+","+dy+" 繪法："+l.drawRoute;break;
    }
    lockTrace.put(key,"節點"+t.box.toShortString()+" 字元"+(t.glyphBox==null?"無":t.glyphBox.toShortString())+" 圖層"+actual);
    while(lockTrace.size()>16)lockTrace.remove(lockTrace.keySet().iterator().next());
   }
   int autoCount=0,headerCount=0,maskCount=0;boolean partialInner=false;StringBuilder geometryDetails=new StringBuilder();
   LinkedHashMap<String,int[]> counts=new LinkedHashMap<>();
   for(Target t:render){
    if(t.kind>1)continue;
    headerCount++;if(t.glyphBox!=null)autoCount++;
    if(t.kind<=1){geometryDetails.append("\n").append(t.kind==0?"時間：":"日期：").append(t.geometryStatus).append("；").append(t.glyphBox!=null?"字元範圍":safeNodeRegion(t)?"可用元件範圍":"無可用元件範圍");}
    boolean hasMask=pixelEnabled(t.inner)&&(t.coverNotice317?(coverNoticeInk317.containsKey(captureKey317(t))||localCoverTarget332(t)!=null):lockedNow?(widthCompatibleInkKey(t.inner,t.quick,t.kind,t.box,t.nativeLabel)!=null||lockedInkKey(t.inner,t.quick,t.kind,t.box,t.nativeLabel)!=null||sharedInnerInkKey(t.inner,t.quick,t.kind,t.box,t.nativeLabel,t.glyphBox)!=null):inkCache.containsKey(inkKey(t.inner,t.quick,t.kind,t.box,t.nativeLabel)));
    if(hasMask)maskCount++;
    else if(lockedNow){
     if(t.glyphBox!=null)geometryDetails.append("（鎖屏現場字元範圍）");
     if(pixelEnabled(t.inner)&&exactLocalInk(t.inner,t.quick,t.kind,t.box,t.nativeLabel,t.glyphBox)!=null)geometryDetails.append("（已驗證局部字形尺寸備援，非鎖屏取樣）");
     else if(t.glyphBox==null&&savedLocalCharacters(t.inner,t.quick,t.kind,t.box,t.nativeLabel)!=null)geometryDetails.append("（相符元件局部字元範圍備援）");
     else if(t.glyphBox==null)geometryDetails.append("（缺少精準資料，保留手動備援）");
    }
    int[] stats=counts.get(panelName(t.inner,t.quick,lockedNow));
    if(stats==null){stats=new int[4];counts.put(panelName(t.inner,t.quick,lockedNow),stats);}
    stats[0]++;if(t.glyphBox!=null)stats[1]++;if(hasMask)stats[2]++;stats[3]|=1<<t.kind;
   }
   if(headerCount>0){
    lastPanel="最近有效定位： "+(lockedNow?"鎖屏":"已解鎖")+"\n自動文字定位："+autoCount+"/"+headerCount+(lockedNow?"｜解鎖遮罩備援：":"｜有效像素：")+maskCount+"/"+headerCount+"\n快速設定標籤："+q+"｜通知標籤："+n+"｜繪製圖層："+views.size()+"\n系統資源名稱："+ids.toString()+geometryDetails.toString();
    for(Map.Entry<String,int[]> e:counts.entrySet()){
     int[] v=e.getValue();boolean missing=e.getKey().startsWith("內")&&v[3]!=3;
     partialInner|=missing;
     lastPanels.put(e.getKey(),"字元 "+v[1]+"/"+v[0]+"；像素 "+v[2]+"/"+v[0]+(missing?"；缺少"+((v[3]&1)==0?"時間":"日期")+"標頭（預期2項）":""));
    }
    publishReport();
   }
   if(!lockedNow)requestPixel(render);
   if(headerCount>0||!render.isEmpty()){
    emptyPanelChecks=0;
    if(partialInner&&partialHeaderChecks++<12)schedule(100);
    else{if(!partialInner)partialHeaderChecks=0;long now=SystemClock.uptimeMillis();schedule(now<recoverUntil||now<lockedRebindUntil||now-lastLiveMove<1800L?100:lockedNow?250:300);}
   }
   else if(SystemClock.uptimeMillis()<recoverUntil||(lockedNow&&SystemClock.uptimeMillis()<lockedRebindUntil)||!panelVisit.isEmpty()||(activePanel&&(lockedNow||emptyPanelChecks++<6)))schedule(lockedNow?180:150);
   else if(!activePanel)emptyPanelChecks=0;
  }catch(RuntimeException ex){clear();pixelStatus("面板辨識失敗："+ex.getClass().getSimpleName());if(SystemClock.uptimeMillis()<recoverUntil)schedule(350);}
 }
 // TEST212: stability, clipping and conflicts are evaluated per native label.
 // Global credential/display/lock-state checks remain in the caller.
 private String independentKey(Target t){
  return (t.inner?(t.quick?"iq":"in"):"outer")+":"+t.kind;
 }
 private boolean individuallyTrackable(Target t){
  for(Label l:views)if(sameLiveHeader(l,t)&&Math.abs(l.box.centerX()-t.box.centerX())<=dp(48)
    &&Math.abs(l.box.centerY()-t.box.centerY())<=dp(48))return true;
  return false;
 }
 private void rejectIndependent(Target t,String reason){
  if(t.kind==0)clockIndependentRejects++;else dateIndependentRejects++;
  String key=panelName(t.inner,t.quick,true)+" "+(t.kind==0?"時":"日");
  if(driftStates.remove(key)!=null)driftEvent(key+" 獨立暫停／"+reason);
 }
 private ArrayList<Target> independentLockedHeaders(ArrayList<Target> targets){
  TreeMap<String,Target> unique=new TreeMap<>();HashSet<String> conflicts=new HashSet<>();
  for(Target t:targets){
   if(t.kind>1)continue;
   String key=independentKey(t);Target old=unique.get(key);
   if(old==null)unique.put(key,t);
   else if(!old.box.equals(t.box)||!old.nativeLabel.equals(t.nativeLabel)||old.quick!=t.quick||old.windowId!=t.windowId)conflicts.add(key);
   else if(old.glyphBox==null&&t.glyphBox!=null)unique.put(key,t);
  }
  // Do not attach a clock from another native window to a valid date.
  // Reject the ambiguous clock only; the independently validated date remains.
  for(Target a:unique.values())for(Target b:unique.values()){
   if(a.kind==0&&b.kind==1&&a.inner==b.inner&&(!a.inner||a.quick==b.quick)){
    if(a.windowId!=b.windowId||a.quick!=b.quick||Math.abs(a.box.centerY()-b.box.centerY())>dp(18)
      ||b.box.left<a.box.left||b.box.left-a.box.right>dp(60))conflicts.add(independentKey(a));
   }
  }
  independentHeaderKeys.keySet().retainAll(unique.keySet());
  independentHeaderSince.keySet().retainAll(unique.keySet());
  long now=SystemClock.uptimeMillis();
  ArrayList<Target> ready=new ArrayList<>();
  for(Map.Entry<String,Target> e:unique.entrySet()){
   String key=e.getKey();Target t=e.getValue();
   if(conflicts.contains(key)){
    independentHeaderKeys.remove(key);independentHeaderSince.remove(key);
    rejectIndependent(t,"元件衝突");transitionRejects++;schedule(150);continue;
   }
   String signature=displayGeometry+":"+t.windowId+":"+t.quick+":"+t.box.toShortString();
   if(!signature.equals(independentHeaderKeys.get(key))){
    independentHeaderKeys.put(key,signature);independentHeaderSince.put(key,now);lastLiveMove=now;
   }
   long age=now-independentHeaderSince.getOrDefault(key,now);
   if(compressedHeader(t)){
    compressedRejects++;rejectIndependent(t,"縮小過渡");schedule(150);continue;
   }
   if(age<75L&&!individuallyTrackable(t)){
    rejectIndependent(t,"等待個別座標穩定");schedule(75);continue;
   }
   ready.add(t);
  }
  // End only the missing label's timeline. Reconcile removes only its view.
  HashSet<String> present=new HashSet<>();
  for(Target t:ready)present.add(panelName(t.inner,t.quick,true)+" "+(t.kind==0?"時":"日"));
  for(String key:new ArrayList<>(driftStates.keySet()))if(!present.contains(key)){
   driftStates.remove(key);driftEvent(key+" 獨立結束／標頭未就緒");
  }
  return ready;
 }
 private boolean shouldRefreshNativeWindow(int id){
  boolean tracked=false;
  for(Label l:views)if(l.createdLocked&&l.windowId==id&&l.kind<=1){tracked=true;break;}
  if(!tracked)return false;
  long now=SystemClock.uptimeMillis(),minute=System.currentTimeMillis()/60000L;
  long last=nativeCacheRefreshAt.getOrDefault(id,0L);
  if(now-last<500L)return false;
  if(now-last<5000L&&nativeCacheMinute.getOrDefault(id,-1L)==minute)return false;
  if(nativeCacheRefreshAt.size()>=16&&!nativeCacheRefreshAt.containsKey(id)){nativeCacheRefreshAt.clear();nativeCacheMinute.clear();}
  nativeCacheRefreshAt.put(id,now);nativeCacheMinute.put(id,minute);return true;
 }
 private void recordNativeBounds(Target t){
  String key=panelName(t.inner,t.quick,true)+" "+(t.kind==0?"時":"日");
  String value="螢幕"+t.box.toShortString()+" 原廠窗內"+(t.nativeWindowLocal==null?"未提供":t.nativeWindowLocal.toShortString())+" 原廠視窗"+(t.windowBox==null?"無":t.windowBox.toShortString());
  if(!value.equals(nativeBoundsReport.get(key)))nativeBoundsReport.put(key,value);
  while(nativeBoundsReport.size()>12)nativeBoundsReport.remove(nativeBoundsReport.keySet().iterator().next());
 }
 private void reconcile(ArrayList<Target> targets,RainbowGradient quick,RainbowGradient notice){
   ArrayList<Label> old=new ArrayList<>(views),next=new ArrayList<>();
   for(Target t:targets){
    if(locked()&&t.kind<=1)recordNativeBounds(t);
     Label l=null;
    for(Label candidate:old)if(sameLiveHeader(candidate,t)){l=candidate;break;}
    if(l!=null){
     old.remove(l);
     boolean moved=!l.box.equals(t.box);
     boolean glyphMoved=!Objects.equals(l.glyphBox,t.glyphBox);
     if(moved){
       if(l.createdLocked&&t.kind<=1){
        if(t.kind==0)nativeClockMoves++;else nativeDateMoves++;
        if(Math.abs(t.box.left-l.box.left)>1||Math.abs(t.box.top-l.box.top)>1||Math.abs(t.box.width()-l.box.width())>2){
         driftEvent(panelName(t.inner,t.quick,true)+" "+(t.kind==0?"時":"日")+" 原廠節點移動 "+l.box.toShortString()+" → "+t.box.toShortString()+" 窗內"+(t.nativeWindowLocal==null?"未提供":t.nativeWindowLocal.toShortString()));
        }
       }
      try{
       WindowManager.LayoutParams lp=(WindowManager.LayoutParams)l.getLayoutParams();
       if(!l.paddedHeader293()){
        lp.width=t.box.width();lp.height=t.box.height();lp.x=t.box.left;lp.y=t.box.top;
        wm.updateViewLayout(l,lp);
       }
       l.box.set(t.box);liveMoves++;lastLiveMove=SystemClock.uptimeMillis();
      }catch(RuntimeException e){try{wm.removeViewImmediate(l);}catch(RuntimeException ignored){}l=null;}
     }
     if(l!=null){
      if(glyphMoved)lastLiveMove=SystemClock.uptimeMillis();
      l.spec=t.quick?quick:notice;l.nativeLabel=t.nativeLabel;l.glyphBox=t.glyphBox;l.characters=t.characters;l.glyphAt=t.glyphAt;l.windowId=t.windowId;l.traceSource=t.geometryStatus;if(l.paddedHeader293())l.ensureLockedAnchor();l.invalidate();next.add(l);continue;
     }
    }
    l=new Label(service,t);l.spec=t.quick?quick:notice;
    int pad=l.paddedHeader293()?dp(64):0;
    WindowManager.LayoutParams lp=new WindowManager.LayoutParams(t.box.width()+2*pad,t.box.height()+2*pad,WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
     WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE|WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL|WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN|WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,PixelFormat.TRANSLUCENT);
    if(Build.VERSION.SDK_INT>=30)lp.setFitInsetsTypes(0);
    lp.gravity=Gravity.TOP|Gravity.LEFT;lp.x=t.box.left-pad;lp.y=t.box.top-pad;lp.setTitle("Rainbow panel label");
    l.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
    try{wm.addView(l,lp);next.add(l);}catch(RuntimeException ignored){}
   }
   for(Label l:old)try{wm.removeViewImmediate(l);}catch(RuntimeException ignored){}
   views.clear();views.addAll(next);
  }

 private RectF[] translateCharacters(RectF[] source,int dx,int dy){
  if(source==null)return null;
  RectF[] copy=new RectF[source.length];
  for(int i=0;i<source.length;i++)if(source[i]!=null){copy[i]=new RectF(source[i]);copy[i].offset(dx,dy);}
  return copy;
 }
 private boolean sameCells(RectF[] a,RectF[] b){
  if(a==null||b==null)return a==b;
  if(a.length!=b.length)return false;
  for(int i=0;i<a.length;i++){
   if(a[i]==null||b[i]==null){if(a[i]!=b[i])return false;}
   else if(!agreeLocal(a[i],b[i]))return false;
  }
  return true;
 }
 private String localShapeKey(Target t){
  return displayGeometry+":"+t.windowId+":"+(t.inner?"i":"o")+(t.quick?"q":"n")+":"+t.kind+":"+t.headerId+":"+t.box.height()+":"+service.getResources().getConfiguration().fontScale+":"+t.nativeLabel;
 }
 // Only exact matching text and allowlisted identical native header ID.
 // Both sides are anchored independently to current live node positions.
 private GlyphSample sharedInnerShape(Target t){
  if(!t.inner||!(t.kind==0?"header_clock":"header_date").equals(t.headerId))return null;
  String suffix=":"+t.windowId+":"+(t.quick?"in":"iq")+":"+t.kind+":"+t.headerId+":"+t.box.height()+":"+service.getResources().getConfiguration().fontScale+":"+t.nativeLabel;
  for(int pass=0;pass<2;pass++){
   GlyphSample found=null;boolean conflict=false;
   for(Map.Entry<String,GlyphSample> e:localLockedShapes.entrySet()){
    String k=e.getKey();if(!k.endsWith(suffix))continue;
    String geom=k.substring(0,k.length()-suffix.length());
    if(!geom.endsWith(":"+service.getResources().getDisplayMetrics().densityDpi)||(pass==0)!=geom.equals(displayGeometry))continue;
    GlyphSample candidate=e.getValue();RectF r=candidate.bounds;
    if(r==null||candidate.characters==null||candidate.characters.length!=t.nativeLabel.length()
      ||!new RectF(0,0,t.box.width(),t.box.height()).contains(r)||r.left>dp(2)
      ||t.box.width()-r.right>(t.kind==0?dp(3):dp(55)))continue;
    boolean valid=true;
    for(RectF cell:candidate.characters)if(cell!=null&&!new RectF(0,0,t.box.width(),t.box.height()).contains(cell)){valid=false;break;}
    if(!valid)continue;
    if(found==null)found=candidate;
    else if(!agreeLocal(found.bounds,r)||!sameCells(found.characters,candidate.characters)){conflict=true;break;}
   }
   if(conflict)return null;
   if(found!=null)return found;
  }
  return null;
 }
 private String profile(boolean inner,boolean quick,int kind){
  return "shade_text_"+(inner?"inner_":"outer_")+(quick?"quick_":"notice_")+(kind==0?"clock_":"date_");
 }
 private String inkKey(boolean inner,boolean quick,int kind,Rect box,String value){
  return displayGeometry+":"+(inner?"i":"o")+(quick?"q":"n")+":"+kind+":"+box.width()+"x"+box.height()+":"+value;
 }
 private String inkGeometrySuffix(boolean inner,boolean quick,int kind,Rect box,String value){
  // Only validated SystemUI headers; reuse local geometry, never old text.
  return ":"+(inner?"i":"o")+(quick?"q":"n")+":"+kind+":"+box.width()+"x"+box.height()+":"+service.getResources().getDisplayMetrics().densityDpi+":"+service.getResources().getConfiguration().fontScale+":"+value;
 }
 private RectF learnedInkGeometry(boolean inner,boolean quick,int kind,Rect box,String value){
  String suffix=inkGeometrySuffix(inner,quick,kind,box,value);
  RectF exact=inkGeometry.get(displayGeometry+suffix);
  if(exact!=null)return new RectF(exact);
  // A rotation may leave the local text component identical. Accept another
  // orientation only for the same display class, panel type, node dimensions,
  // font metrics and text length (clock) or identical date, with agreement.
  RectF found=null;
  for(Map.Entry<String,RectF> e:inkGeometry.entrySet())if(e.getKey().endsWith(suffix)){
   RectF r=e.getValue();
   if(found==null)found=new RectF(r);
   else if(Math.abs(found.left-r.left)>dp(1)||Math.abs(found.top-r.top)>dp(1)||Math.abs(found.right-r.right)>dp(1)||Math.abs(found.bottom-r.bottom)>dp(1))return null;
  }
  return found;
 }
 // TEST195: use native local ink dimensions once, not a font-size estimate
 // followed by a second manual stretch. Only confirmed current header nodes.
 private RectF exactLocalInk(boolean inner,boolean quick,int kind,Rect box,String value,RectF currentGlyph){
  if(value.isEmpty())return null;
  String key=displayGeometry+inkGeometrySuffix(inner,quick,kind,box,value);
  RectF learned=inkGeometry.get(key);if(learned!=null)learned=new RectF(learned);
  if(currentGlyph==null){
   if(learned!=null)return learned;
   String compatible=widthCompatibleInkKey(inner,quick,kind,box,value);
   if(compatible!=null){Ink local=nodeInkCache.get(compatible);if(local!=null)return new RectF(local.bounds);}
   // Exact date or clock text from an identical native component may
   // retain its local ink geometry when rotated. No old absolute position.
   learned=learnedInkGeometry(inner,quick,kind,box,value);
   if(learned!=null)return learned;
   return kind==0?sameLayoutClockInk(inner,quick,box,value):null;
  }
  RectF now=new RectF(currentGlyph);now.offset(-box.left,-box.top);
  RectF before=inkGlyphGeometry.get(key);
  if(learned!=null&&before!=null&&before.width()>0&&before.height()>0){
   float sx=now.width()/before.width(),sy=now.height()/before.height();
   if(sx>=.85f&&sx<=1.15f&&sy>=.85f&&sy<=1.15f){
    RectF fitted=new RectF(now.left+(learned.left-before.left)*sx,now.top+(learned.top-before.top)*sy,
     now.left+(learned.right-before.left)*sx,now.top+(learned.bottom-before.top)*sy);
    if(new RectF(0,0,box.width(),box.height()).contains(fitted))return fitted;
   }
  }
  if(learned!=null&&new RectF(now.left-dp(2),now.top-dp(2),now.right+dp(2),now.bottom+dp(2)).contains(learned))return learned;
  return null;
 }
 private RectF savedLocalCharacters(boolean inner,boolean quick,int kind,Rect box,String value){
  String suffix=inkGeometrySuffix(inner,quick,kind,box,value);
  RectF r=lockedCharacterGeometry.get(displayGeometry+suffix);
  if(r==null)r=verifiedCharacterGeometry.get(displayGeometry+suffix);
  if(r!=null)return new RectF(r);
  // Reuse only local dimensions of an identical confirmed native node and
  // text, not its screen position. Reject disagreement across measurements.
  RectF candidate=null;
  for(Map<String,RectF> map:Arrays.asList(lockedCharacterGeometry,verifiedCharacterGeometry)){
   for(Map.Entry<String,RectF> e:map.entrySet()){
    if(!e.getKey().endsWith(suffix))continue;
    RectF next=e.getValue();
    if(candidate==null)candidate=new RectF(next);
    else if(!agreeLocal(candidate,next))return null;
   }
  }
  return candidate;
 }
 private boolean agreeLocal(RectF a,RectF b){
  return Math.abs(a.left-b.left)<=dp(1)&&Math.abs(a.top-b.top)<=dp(1)
    &&Math.abs(a.right-b.right)<=dp(1)&&Math.abs(a.bottom-b.bottom)<=dp(1);
 }
 private RectF sameLayoutClockInk(boolean inner,boolean quick,Rect box,String value){
  if(!value.matches("[0-9]{1,2}[:：][0-9]{2}"))return null;
  String suffix=inkGeometrySuffix(inner,quick,0,box,value);
  String prefix=":"+(inner?"i":"o")+(quick?"q":"n")+":0:";
   String middle="x"+box.height()+":"+service.getResources().getDisplayMetrics().densityDpi+":"+service.getResources().getConfiguration().fontScale+":";
   Paint measure=new Paint(Paint.ANTI_ALIAS_FLAG);
   measure.setTypeface(Typeface.create("sans-serif",Typeface.BOLD));measure.setTextSize(box.height());
  RectF candidate=null;
  // Clock changes every minute. Local ink estimates may transfer between
  // rotations only for the same panel, density, font scale and height.
  // Prefer same-direction measurements; reject disagreement within a tier.
  boolean sameDirection=false;
  for(Map.Entry<String,RectF> e:inkGeometry.entrySet()){
   int start=e.getKey().indexOf(prefix);if(start<0)continue;
   int split=e.getKey().indexOf(middle,start+prefix.length());if(split<0)continue;
   boolean same=e.getKey().startsWith(displayGeometry+prefix);
   if(sameDirection&&!same)continue;
   String previous=e.getKey().substring(split+middle.length());
   if(previous.length()!=value.length()||!previous.matches("[0-9]{1,2}[:：][0-9]{2}"))continue;
   RectF next=new RectF(e.getValue());
   float ratio=measure.measureText(value)/Math.max(1f,measure.measureText(previous));
   if(ratio<.9f||ratio>1.1f)continue;
   next.right=next.left+next.width()*ratio;
   if(!new RectF(0,0,box.width(),box.height()).contains(next))continue;
   if(same&&!sameDirection){candidate=null;sameDirection=true;}
   if(candidate==null)candidate=new RectF(next);
   else if(!agreeLocal(candidate,next))return null;
  }
  return candidate;
 }
 private RectF nativeLineRatios(boolean inner,boolean quick,int kind,Rect box,String value){
  String suffix=inkGeometrySuffix(inner,quick,kind,box,value);
  RectF result=null;
  for(Map.Entry<String,RectF> e:inkGlyphGeometry.entrySet()){
   if(!e.getKey().endsWith(suffix))continue;
   RectF glyph=e.getValue(),ink=inkGeometry.get(e.getKey());
   if(ink==null||glyph.height()<1||glyph.width()<1)continue;
   float top=(ink.top-glyph.top)/glyph.height(),bottom=(ink.bottom-glyph.top)/glyph.height();
   if(top<-.10f||bottom>1.10f||bottom-top<.25f||bottom-top>1.05f)continue;
   RectF r=new RectF(0,top,1,bottom);
   if(result==null)result=r;
   else if(Math.abs(result.top-top)>.12f||Math.abs(result.bottom-bottom)>.12f)return null;
  }
  return result;
 }
 // A node-only sample still has a verified ink mask. It is usable as a
 // local estimate for an identical node/text, not as a new locked sample.
 private String lockedInkKey(boolean inner,boolean quick,int kind,Rect box,String value){
  String suffix=inkGeometrySuffix(inner,quick,kind,box,value);
  String exact=displayGeometry+suffix;
  if(nodeInkCache.containsKey(exact))return exact;
  String found=null;
  for(Map.Entry<String,Ink> e:nodeInkCache.entrySet()){
   if(!e.getKey().endsWith(suffix))continue;
   if(found==null)found=e.getKey();
   else if(!agreeLocal(new RectF(nodeInkCache.get(found).bounds),new RectF(e.getValue().bounds)))return null;
  }
  return found;
 }
 private String widthCompatibleInkKey(boolean inner,boolean quick,int kind,Rect box,String value){
  String exact=displayGeometry+inkGeometrySuffix(inner,quick,kind,box,value);
  if(nodeInkCache.containsKey(exact))return exact;
  String prefix=displayGeometry+":"+(inner?"i":"o")+(quick?"q":"n")+":"+kind+":";
  String suffix="x"+box.height()+":"+service.getResources().getDisplayMetrics().densityDpi+":"+service.getResources().getConfiguration().fontScale+":"+value;
  String found=null;
  for(int pass=0;pass<2;pass++){
   String panel=":"+(inner?"i":"o")+(quick?"q":"n")+":"+kind+":";
   for(Map.Entry<String,Ink> e:nodeInkCache.entrySet()){
    String k=e.getKey();
    if(!k.endsWith(suffix))continue;
    if(pass==0&&!k.startsWith(prefix))continue;
    if(pass==1&&(k.startsWith(prefix)||!k.contains(panel)))continue;
    Rect r=e.getValue().bounds;
    if(r.left<0||r.top<0||r.right>box.width()||r.bottom>box.height())continue;
    if(found==null)found=k;
    else if(!agreeLocal(new RectF(nodeInkCache.get(found).bounds),new RectF(r)))return null;
   }
   if(found!=null)return found;
  }
  return null;
 }
 // TEST209: assemble current digits from existing unlocked, validated native masks.
 // Never sample a locked screen or reuse the complete previous time string.
 private Rect clockCellCrop(RectF cell,Bitmap bitmap){
  if(cell==null||cell.isEmpty())return null;
  Rect r=new Rect(Math.round(cell.left),Math.round(cell.top),Math.round(cell.right),Math.round(cell.bottom));
  if(r.isEmpty()||r.left<0||r.top<0||r.right>bitmap.getWidth()||r.bottom>bitmap.getHeight())return null;
  return r;
 }
 private static final class ClockSlice {
  final Bitmap mask;final Rect crop;final RectF dest;
  ClockSlice(Bitmap m,Rect c,RectF d){mask=m;crop=c;dest=d;}
 }
 private ClockSlice findClockSlice(boolean inner,boolean quick,Rect box,char digit,RectF destCell,int index){
  ClockSlice exact=findHeaderSlice(inner,quick,0,box,digit,destCell,null,index);
   if(exact!=null)return exact;
   ClockSlice segmented=findSegmentedClockSlice(inner,quick,box,digit,destCell,index);
   return segmented!=null?segmented:savedCellSlice(inner,quick,box,digit,destCell,index);
 }
 // TEST218: use validated segmented native ink even without source character cells.
 private ClockSlice findSegmentedClockSlice(boolean inner,boolean quick,Rect box,char digit,RectF destCell,int index){
  if(destCell==null||destCell.isEmpty()||!new RectF(0,0,box.width(),box.height()).contains(destCell))return null;
  String height=clockHeight(box);
  ArrayList<String> keys=new ArrayList<>(nodeClockDigits.keySet());
  for(int pass=0;pass<(inner?4:2);pass++)for(int positionPass=0;positionPass<2;positionPass++)for(int k=keys.size()-1;k>=0;k--){
   String panel=clockPanel(inner,pass<2?quick:!quick),key=keys.get(k);
   String old=clockSampleText(key,panel,height);
   if(old==null||((pass%2)==0)!=key.startsWith(displayGeometry+panel))continue;
   Ink ink=nodeInkCache.get(key);Rect[] parts=nodeClockDigits.get(key);
   if(ink==null||parts==null||parts.length!=old.length()||ink.mask.getHeight()!=box.height())continue;
   if(destCell.height()<box.height()*.75f||destCell.height()>box.height()*1.01f)continue;
   for(int i=0;i<old.length();i++){
    if(old.charAt(i)!=digit||parts[i]==null||(positionPass==0)!=(i==index))continue;
    Rect r=parts[i];
    if(r.width()>destCell.width()+1f||r.width()<2||r.height()<2)continue;
    float x=destCell.centerX()-r.width()/2f;
    float y=destCell.top+r.top*destCell.height()/box.height();
    RectF dest=new RectF(x,y,x+r.width(),y+r.height()*destCell.height()/box.height());
    if(!new RectF(0,0,box.width(),box.height()).contains(dest)||dest.bottom>destCell.bottom+.5f)continue;
    return new ClockSlice(ink.mask,new Rect(r),dest);
   }
  }
  return null;
 }
 private ClockSlice findHeaderSlice(boolean inner,boolean quick,int kind,Rect box,char digit,RectF destCell,String exactText,int index){
  String panel=":"+(inner?"i":"o")+(quick?"q":"n")+":"+kind+":";
  String height="x"+box.height()+":"+service.getResources().getDisplayMetrics().densityDpi+":"+service.getResources().getConfiguration().fontScale+":";
  ArrayList<String> keys=new ArrayList<>(clockCellGeometry.keySet());
  for(int pass=0;pass<2;pass++)for(int positionPass=0;positionPass<(kind==0?2:1);positionPass++)for(int k=keys.size()-1;k>=0;k--){
   String key=keys.get(k);int start=key.indexOf(panel);
   if(start<0)continue;
   boolean same=key.startsWith(displayGeometry+panel);
   if((pass==0)!=same)continue;
   int split=key.indexOf(height,start+panel.length());if(split<0)continue;
   String previous=key.substring(split+height.length());
   if(kind==0&&!previous.matches("[0-9]{1,2}[:：][0-9]{2}"))continue;
   if(kind==1&&!previous.equals(exactText))continue;
   Ink ink=nodeInkCache.get(key);RectF[] cells=clockCellGeometry.get(key);
   if(ink==null||cells==null||cells.length!=previous.length())continue;
   for(int i=0;i<previous.length();i++){
    RectF source=cells[i];if((kind==1&&i!=index)||(kind==0&&(positionPass==0)!=(i==index))||previous.charAt(i)!=digit||source==null||source.isEmpty())continue;
    float sx=destCell.width()/source.width(),sy=destCell.height()/source.height();
    if(sx<.85f||sx>1.15f||sy<.90f||sy>1.10f)continue;
    Rect crop=clockCellCrop(source,ink.mask);if(crop==null||!crop.intersect(ink.bounds))continue;
    RectF dest=new RectF(destCell.left+(crop.left-source.left)*sx,destCell.top+(crop.top-source.top)*sy,
      destCell.left+(crop.right-source.left)*sx,destCell.top+(crop.bottom-source.top)*sy);
    if(!dest.isEmpty()&&new RectF(0,0,box.width(),box.height()).contains(dest))return new ClockSlice(ink.mask,crop,dest);
   }
  }
  return null;
 }
 // Calibrate actual ink height across minute changes using same-panel native
 // samples with matching height, density and font scale.
 private RectF clockLiveInk(boolean inner,boolean quick,Rect box,String value,RectF currentGlyph){
  if(currentGlyph==null||!value.matches("[0-9]{1,2}[:：][0-9]{2}"))return null;
  String panel=":"+(inner?"i":"o")+(quick?"q":"n")+":0:";
  String height="x"+box.height()+":"+service.getResources().getDisplayMetrics().densityDpi+":"+service.getResources().getConfiguration().fontScale+":";
  RectF now=new RectF(currentGlyph);now.offset(-box.left,-box.top);
  if(now.isEmpty()||!new RectF(0,0,box.width(),box.height()).contains(now))return null;
  for(int pass=0;pass<2;pass++){
   RectF best=null;
   for(Map.Entry<String,RectF> e:inkGlyphGeometry.entrySet()){
    String key=e.getKey();int start=key.indexOf(panel);if(start<0)continue;
    boolean same=key.startsWith(displayGeometry+panel);if((pass==0)!=same)continue;
    int split=key.indexOf(height,start+panel.length());if(split<0)continue;
    String old=key.substring(split+height.length());if(!old.matches("[0-9]{1,2}[:：][0-9]{2}"))continue;
    RectF line=e.getValue(),ink=inkGeometry.get(key);
    if(ink==null||line.isEmpty())continue;
    float top=(ink.top-line.top)/line.height(),bottom=(ink.bottom-line.top)/line.height();
    if(top<0||bottom>1f||bottom-top<.25f||bottom-top>.95f)continue;
    RectF next=new RectF(now.left,now.top+top*now.height(),now.right,now.top+bottom*now.height());
    if(best==null)best=next;
    else if(Math.abs(best.top-next.top)>dp(1)||Math.abs(best.bottom-next.bottom)>dp(1)){best=null;break;}
   }
   if(best!=null)return best;
  }
  return null;
 }
 // Segment only validated unlocked clock masks; reject ambiguous columns.
 private Rect[] splitNativeClock(Ink ink,String value){
  if(!value.matches("[0-9]{1,2}[:：][0-9]{2}"))return null;
  // Recover separated cores when measured faint edges bridge columns.
  for(int threshold:new int[]{32,64,96}){
   Rect[] parts=splitNativeClockAt(ink,value,threshold);
   if(parts!=null)return parts;
  }
  return null;
 }
 private Rect[] splitNativeClockAt(Ink ink,String value,int threshold){
  ArrayList<Rect> parts=new ArrayList<>();
  Rect r=ink.bounds;int first=-1;
  for(int x=r.left;x<=r.right;x++){
   boolean occupied=false;
   if(x<r.right)for(int y=r.top;y<r.bottom;y++)if((ink.mask.getPixel(x,y)>>>24)>threshold){occupied=true;break;}
   if(occupied){if(first<0)first=x;}
   else if(first>=0){
    Rect part=new Rect(first,r.bottom,x,r.top);
    for(int xx=first;xx<x;xx++)for(int yy=r.top;yy<r.bottom;yy++)if((ink.mask.getPixel(xx,yy)>>>24)>threshold){
     part.top=Math.min(part.top,yy);part.bottom=Math.max(part.bottom,yy+1);
    }
    parts.add(part);first=-1;
   }
  }
  if(parts.size()!=value.length())return null;
  for(int i=0;i<parts.size();i++){
   Rect part=parts.get(i);char ch=value.charAt(i);
   boolean colon=ch==':'||ch=='：';
   if(part.isEmpty()||part.width()<2||part.height()<r.height()*(colon?.30f:.70f)
      ||part.width()>r.height()*.95f||colon&&part.width()>r.height()*.40f)return null;
  }
  // Assign existing edge pixels to nonoverlapping digit crops.
   int[] edges=new int[parts.size()+1];edges[0]=r.left;edges[parts.size()]=r.right;
   for(int i=1;i<parts.size();i++)edges[i]=(parts.get(i-1).right+parts.get(i).left)/2;
   for(int i=0;i<parts.size();i++){
    Rect part=parts.get(i);
    for(int x=edges[i];x<edges[i+1];x++)for(int y=r.top;y<r.bottom;y++){
     if((ink.mask.getPixel(x,y)>>>24)==0)continue;
     part.left=Math.min(part.left,x);part.right=Math.max(part.right,x+1);
     part.top=Math.min(part.top,y);part.bottom=Math.max(part.bottom,y+1);
    }
   }
   return parts.toArray(new Rect[0]);
 }
 private String digitInventory(){
  StringBuilder out=new StringBuilder();
  for(boolean inner:new boolean[]{true,false})for(boolean quick:new boolean[]{true,false}){
   String panel=clockPanel(inner,quick);TreeSet<Character> digits=new TreeSet<>();
   for(Map.Entry<String,Rect[]> e:nodeClockDigits.entrySet()){
    String key=e.getKey();if(!key.contains(panel)||!nodeInkCache.containsKey(key))continue;
    int length=e.getValue().length;
    if(length<4||length>5||key.length()<length)continue;
    String value=key.substring(key.length()-length);
    if(!value.matches("[0-9]{1,2}[:：][0-9]{2}"))continue;
    for(char c:value.toCharArray())if(c>='0'&&c<='9')digits.add(c);
   }
   if(out.length()>0)out.append("；");
   out.append(inner?"內":"外").append(quick?"快":"通").append(" ").append(digits.size()).append("/10 ").append(digits);
  }
  return out.toString();
 }
 private String clockPanel(boolean inner,boolean quick){return ":"+(inner?"i":"o")+(quick?"q":"n")+":0:";}
 private String clockHeight(Rect box){return "x"+box.height()+":"+service.getResources().getDisplayMetrics().densityDpi+":"+service.getResources().getConfiguration().fontScale+":";}
 private String clockSampleText(String key,String panel,String height){
  int start=key.indexOf(panel);if(start<0)return null;
  int split=key.indexOf(height,start+panel.length());if(split<0)return null;
  String value=key.substring(split+height.length());
  return value.matches("[0-9]{1,2}[:：][0-9]{2}")?value:null;
 }
 // Use measured local insets of tightly sized clock nodes, not old screen positions.
 private RectF nodeClockFit(boolean inner,boolean quick,Rect box,String value){
  if(!inner||!value.matches("[0-9]{1,2}[:：][0-9]{2}"))return null;
  String panel=clockPanel(inner,quick),height=clockHeight(box);
  for(int pass=0;pass<4;pass++){
   String sourcePanel=pass<2?panel:clockPanel(true,!quick);
   RectF result=null;boolean disagree=false;
   for(Map.Entry<String,Ink> e:nodeInkCache.entrySet()){
    String key=e.getKey();String previous=clockSampleText(key,sourcePanel,height);
    if(previous==null||previous.length()!=value.length()||((pass%2)==0)!=key.startsWith(displayGeometry+sourcePanel))continue;
    Ink ink=e.getValue();Rect r=ink.bounds;
    int oldWidth=ink.mask.getWidth(),rightInset=oldWidth-r.right;
    if(ink.mask.getHeight()!=box.height()||Math.abs(oldWidth-box.width())>dp(pass>=2?6:12)
      ||r.left<0||r.left>dp(6)||rightInset<0||rightInset>dp(6)||r.height()<box.height()*.35f)continue;
    RectF candidate=new RectF(r.left,r.top,box.width()-rightInset,r.bottom);
    if(candidate.isEmpty()||!new RectF(0,0,box.width(),box.height()).contains(candidate))continue;
    if(result==null)result=candidate;
    else if(!agreeLocal(result,candidate)){disagree=true;break;}
   }
   if(result!=null&&!disagree)return result;
  }
  return null;
 }
 private boolean compressedHeader(Target t){
  if(t.kind>1)return false;
  // Inner expanded headers have normal TextView heights of 83/59 px at 420 dpi.
  // Reject both clipped and anomalously expanded bounds throughout collapse,
  // even if accessibility supplies character cells during the transition.
  if(t.inner){
   int nominal=dp(t.kind==0?83f/2.625f:59f/2.625f);
   return t.box.height()<nominal*.90f||t.box.height()>nominal*1.12f;
  }
  // Expanded cover headers use the same nominal heights as observed on TEST229.
  // Reject clipped nodes even when character cells remain accessible, and
  // even after the panel has been visible for more than 700 ms.
  int outerNominal=dp(t.kind==0?83f/2.625f:59f/2.625f);
  if(t.box.height()<outerNominal*.90f)return true;
  if(t.glyphBox!=null||!pixelEnabled(false))return false;
  String panel=displayGeometry+":"+(t.quick?"oq":"on")+":"+t.kind+":";
  String suffix=":"+service.getResources().getDisplayMetrics().densityDpi+":"+service.getResources().getConfiguration().fontScale+":"+t.nativeLabel;
  for(Map.Entry<String,Ink> e:nodeInkCache.entrySet()){
   if(!e.getKey().startsWith(panel)||!e.getKey().endsWith(suffix))continue;
   Ink ink=e.getValue();
   if(t.box.height()<ink.mask.getHeight()*.90f&&Math.abs(t.box.width()-ink.mask.getWidth())<=dp(8))return true;
  }
  return false;
 }
 // The opposite inner panel may supply an exact native mask when its live
 // glyph cells (or tightly matched node-only dimensions) validate the fit.
 private String sharedInnerInkKey(boolean inner,boolean quick,int kind,Rect box,String value,RectF glyph){
  if(!inner||value.isEmpty())return null;
  String panel=":"+(quick?"in":"iq")+":"+kind+":";
  String suffix="x"+box.height()+":"+service.getResources().getDisplayMetrics().densityDpi+":"+service.getResources().getConfiguration().fontScale+":"+value;
  RectF local=glyph==null?null:new RectF(glyph);if(local!=null)local.offset(-box.left,-box.top);
  for(int pass=0;pass<2;pass++){
   String found=null;
   for(Map.Entry<String,Ink> e:nodeInkCache.entrySet()){
    String key=e.getKey();if(!key.contains(panel)||!key.endsWith(suffix)||(pass==0)!=key.startsWith(displayGeometry+panel))continue;
    Ink ink=e.getValue();RectF r=new RectF(ink.bounds);
    if(!new RectF(0,0,box.width(),box.height()).contains(r)||r.left>dp(3))continue;
    if(kind==0&&Math.abs(ink.mask.getWidth()-box.width())>dp(3))continue;
    if(local!=null){RectF tolerance=new RectF(local);tolerance.inset(-dp(2),-dp(2));if(!tolerance.contains(r))continue;}
    else if(kind==0&&box.width()-r.right>dp(5))continue;
    else if(kind==1&&box.width()-r.right>dp(55))continue;
    if(found==null)found=key;
    else if(!agreeLocal(new RectF(nodeInkCache.get(found).bounds),r))return null;
   }
   if(found!=null)return found;
  }
  return null;
 }
 private boolean pixelEnabled(boolean inner){return prefs.getBoolean("shade_text_pixel_"+(inner?"inner":"outer"),false);}
 // Only an exact native header label and its local mask are held in RAM.
 private static final class Ink {
  final Bitmap mask;final Rect bounds;
  Ink(Bitmap m,Rect b){mask=m;bounds=b;}
 }
 private boolean matching(Target t){
  for(Label v:views)if(v.windowId==t.windowId&&v.kind==t.kind&&v.inner==t.inner&&v.quick==t.quick&&v.coverNotice317==t.coverNotice317&&v.box.equals(t.box)&&v.nativeLabel.equals(t.nativeLabel)&&(!t.coverNotice317||Objects.equals(v.glyphBox,t.glyphBox)))return true;
  return false;
 }
 private void requestPixel(ArrayList<Target> targets){
  if(Build.VERSION.SDK_INT<34||locked()||!allowed()||pixelBusy)return;
  if(headerReadBusy362)return;
  long now=SystemClock.uptimeMillis();
  // Renew the bounded sampling budget only while unlocked.
  long minute=System.currentTimeMillis()/60000L;
  if(minute!=visitSampleMinute){visitSampleMinute=minute;visitSamples=0;}
  boolean coverUrgent332=targets.stream().anyMatch(t->t.coverNotice317&&pixelEnabled(t.inner)&&!coverNoticeInk317.containsKey(captureKey317(t))&&localCoverTarget332(t)==null);
   long minGap332=coverUrgent332?650:1000;
   if(visitSamples>=8)return;
   if(now-lastPixelRequest<minGap332){if(coverUrgent332){coverRetry332++;schedule(minGap332-(now-lastPixelRequest));}return;}
  ArrayList<Target> wanted=new ArrayList<>();int window=-1;
  for(Target t:targets){
   if(t.kind>1||!pixelEnabled(t.inner)||t.nativeLabel.isEmpty()||t.windowId<0||t.windowBox==null)continue;
   if(t.glyphBox==null&&!safeNodeRegion(t))continue;
   String key=captureKey317(t);
    // Learn each display geometry independently, without increasing sampling frequency.
   if(!t.inner&&!t.coverNotice317&&now-lastPixelRequest<2000)continue;
    if(t.coverNotice317&&localCoverTarget332(t)!=null)continue;
   if((t.coverNotice317?coverNoticeInk317.containsKey(key):nodeInkCache.containsKey(key))||pixelAttemptCounts.getOrDefault(key,0)>=4)continue;
   long wait335=(t.coverNotice317?900:t.inner?1500:2500)-(now-pixelAttempts.getOrDefault(key,-100000L));
   if(wait335>0){if(t.coverNotice317){coverCooldown335++;schedule(wait335);}continue;}
   if(window<0)window=t.windowId;
   if(t.windowId==window)wanted.add(t);
  }
  if(wanted.isEmpty())return;
  if(pixelAttempts.size()>128){pixelAttempts.clear();pixelAttemptCounts.clear();}
  for(Target t:wanted){
   String k=captureKey317(t);
    pixelAttempts.put(k,now);pixelAttemptCounts.put(k,pixelAttemptCounts.getOrDefault(k,0)+1);
  }
  final int id=window,serial=++pixelSerial;
  pixelBusy=true;lastPixelRequest=now;visitSamples++;pixelStatus(panelName(wanted.get(0).inner,wanted.get(0).quick,false)+"：取樣中（本分鐘第 "+visitSamples+"/8 輪）");
  handler.postDelayed(()->{if(pixelSerial==serial&&pixelBusy){pixelBusy=false;pixelSerial++;pixelStatus("像素辨識逾時，沿用字元定位");}},1500);
  try{
   service.takeScreenshotOfWindow(id,service.getMainExecutor(),new AccessibilityService.TakeScreenshotCallback(){
    @Override public void onFailure(int code){if(serial==pixelSerial){pixelBusy=false;pixelStatus("像素辨識不可用（"+code+"），沿用字元定位");}}
    @Override public void onSuccess(AccessibilityService.ScreenshotResult result){
     android.hardware.HardwareBuffer buffer=result.getHardwareBuffer();boolean handed362=false;
     try{
      if(serial!=pixelSerial||!pixelBusy||!allowed()||locked())return;
      Rect bounds=new Rect(wanted.get(0).windowBox);
      if(!headerWindow362(id,bounds)){pixelStatus("視窗已變更，取消取樣");return;}
      ArrayList<Target> approved362=new ArrayList<>();ArrayList<Rect> regions362=new ArrayList<>();
      for(Target t:wanted){
       if(!matching(t)||!pixelEnabled(t.inner)||locked())continue;
       Rect r=new Rect(t.box);r.offset(-bounds.left,-bounds.top);
       if(r.left<0||r.top<0||r.right>bounds.width()||r.bottom>bounds.height()||r.width()<=0||r.height()<=0||(long)r.width()*r.height()>200000)continue;
       approved362.add(t);regions362.add(r);
      }
      if(approved362.isEmpty())return;
      final int generation362=displayGeneration;
      headerWorker362.execute(()->{
       long began362=SystemClock.uptimeMillis();Bitmap hw=null;ArrayList<int[]> pixels362=new ArrayList<>();
       try{
        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
        if(serial==pixelSerial&&!locked()){
         hw=Bitmap.wrapHardwareBuffer(buffer,result.getColorSpace());
         if(hw!=null&&hw.getWidth()==bounds.width()&&hw.getHeight()==bounds.height()){
          for(Rect r:regions362){
           if(serial!=pixelSerial||locked())break;
           Bitmap region=null,local=null;
           try{region=Bitmap.createBitmap(hw,r.left,r.top,r.width(),r.height());local=region.copy(Bitmap.Config.ARGB_8888,false);if(local==null){pixels362.add(null);continue;}int[] px=new int[r.width()*r.height()];local.getPixels(px,0,r.width(),0,0,r.width(),r.height());pixels362.add(px);}
           finally{if(local!=null&&local!=region)local.recycle();if(region!=null&&region!=hw)region.recycle();}
          }
         }
        }
       }catch(RuntimeException|OutOfMemoryError e){for(int[] px:pixels362)if(px!=null)Arrays.fill(px,0);pixels362.clear();}
       finally{if(hw!=null)hw.recycle();buffer.close();}
       long elapsed362=SystemClock.uptimeMillis()-began362;
       handler.post(()->finishHeader362(serial,id,bounds,generation362,wanted,approved362,regions362,pixels362,elapsed362));
      });
      handed362=true;headerReadBusy362=true;
     }catch(RuntimeException|OutOfMemoryError e){pixelStatus("像素辨識未完成，沿用字元定位");}
     finally{if(!handed362){buffer.close();if(serial==pixelSerial)pixelBusy=false;}}
    }
   });
  }catch(RuntimeException e){pixelBusy=false;pixelStatus("視窗取樣不可用，沿用字元定位");}
 }
 private boolean headerWindow362(int id,Rect bounds){
  boolean valid=false;
  for(AccessibilityWindowInfo win:service.getWindows()){
   if(win.getId()!=id)continue;
   Rect fresh=new Rect();win.getBoundsInScreen(fresh);
   if(!fresh.equals(bounds)||!(win.isActive()||win.isFocused()))continue;
   AccessibilityNodeInfo node=win.getRoot();
   if(node!=null)try{valid=sys(node);}finally{node.recycle();}
  }
  return valid;
 }
 private void finishHeader362(int serial,int id,Rect bounds,int generation362,ArrayList<Target> wanted,ArrayList<Target> approved362,ArrayList<Rect> regions362,ArrayList<int[]> pixels362,long elapsed362){
  long began362=SystemClock.uptimeMillis();headerReadBusy362=false;headerReadCount362++;headerReadMax362=Math.max(headerReadMax362,elapsed362);
  try{
   if(serial!=pixelSerial||!pixelBusy||!allowed()||locked()||generation362!=displayGeneration||pixels362.size()!=approved362.size()||!headerWindow362(id,bounds)){headerStale362++;return;}
   int count=0;StringBuilder details=new StringBuilder();
   for(int i362=0;i362<approved362.size();i362++){
    Target t=approved362.get(i362);Rect r=regions362.get(i362);int[] px=pixels362.get(i362);
    if(px==null||!matching(t)||!pixelEnabled(t.inner)||locked())continue;
       Ink ink=makeInk(px,r.width(),r.height(),t);
        if(ink==null&&t.inner)ink=makeInnerAdaptiveInk(px,r.width(),r.height(),t);
       details.append(t.kind==0?" 時間：":" 日期：").append(t.glyphBox==null?"元件範圍／":"字元範圍／").append(ink==null?pixelFailure:pixelFailure.isEmpty()?"成功":pixelFailure);
       if(ink!=null){
        if(t.coverNotice317){String key=captureKey317(t);if(coverNoticeInk317.size()>=16&&!coverNoticeInk317.containsKey(key))coverNoticeInk317.remove(coverNoticeInk317.keySet().iterator().next());coverNoticeInk317.put(key,ink);if(!t.portraitDate339)rememberCover332(t,ink);coverNoticeSamples317[t.kind]++;count++;continue;}
        if(inkCache.size()>=48)inkCache.remove(inkCache.keySet().iterator().next());
        inkCache.put(inkKey(t.inner,t.quick,t.kind,t.box,t.nativeLabel),ink);count++;
        if(inkGeometry.size()>=96)inkGeometry.remove(inkGeometry.keySet().iterator().next());
        String geoKey=displayGeometry+inkGeometrySuffix(t.inner,t.quick,t.kind,t.box,t.nativeLabel);
        inkGeometry.put(geoKey,new RectF(ink.bounds));
         if(nodeInkCache.size()>=96&&!nodeInkCache.containsKey(geoKey))nodeInkCache.remove(nodeInkCache.keySet().iterator().next());
         nodeInkCache.put(geoKey,ink);
         rememberCoverDate(t,ink);
         rememberDateMask(t,ink);
         rememberCoverGlyphs(t,ink);
         if(t.kind<=1&&t.characters!=null&&t.characters.length==t.nativeLabel.length()){
          RectF[] cells=translateCharacters(t.characters,-t.box.left,-t.box.top);
          for(int i=0;i<cells.length;i++){
           Rect crop=clockCellCrop(cells[i],ink.mask);
           boolean visible=false;
           if(crop!=null)for(int yy=crop.top;yy<crop.bottom&&!visible;yy++)for(int xx=crop.left;xx<crop.right;xx++){
            if((ink.mask.getPixel(xx,yy)>>>24)>64){visible=true;break;}
           }
           if(!visible)cells[i]=null;
          }
          clockCellGeometry.put(geoKey,cells);
         }
         clockCellGeometry.keySet().retainAll(nodeInkCache.keySet());
         if(t.kind==0){
          Rect[] digits=splitNativeClock(ink,t.nativeLabel);
          if(digits!=null){
           nodeClockDigits.put(geoKey,digits);nodeClockSamples++;
           Rect[] measured=verifiedDigitCells(t,ink,clockCellGeometry.get(geoKey));
           if(measured!=null)for(int i=0;i<measured.length;i++)if(measured[i]==null)measured[i]=digits[i];
           rememberNativeDigits(t,ink,measured==null?digits:measured,clockCellGeometry.get(geoKey));
          }
          else {nodeClockDigits.remove(geoKey);if(t.inner)rememberNativeDigits(t,ink,verifiedDigitCells(t,ink,clockCellGeometry.get(geoKey)),clockCellGeometry.get(geoKey));}
         }
         nodeClockDigits.keySet().retainAll(nodeInkCache.keySet());
         if(t.glyphBox!=null){
         RectF local=new RectF(t.glyphBox);local.offset(-t.box.left,-t.box.top);
         if(inkGlyphGeometry.size()>=96)inkGlyphGeometry.remove(inkGlyphGeometry.keySet().iterator().next());
         inkGlyphGeometry.put(geoKey,local);
        }else inkGlyphGeometry.remove(geoKey);
       }
      }
      pixelStatus(panelName(wanted.get(0).inner,wanted.get(0).quick,false)+" "+count+"/"+wanted.size()+" 個像素輪廓成功。"+details.toString());
      schedule(25);
      for(Label v:views)v.invalidate();
  }catch(RuntimeException|OutOfMemoryError e){pixelStatus("像素辨識未完成，沿用字元定位");}
  finally{if(serial==pixelSerial)pixelBusy=false;headerApplyMax362=Math.max(headerApplyMax362,SystemClock.uptimeMillis()-began362);for(int[] px:pixels362)if(px!=null)Arrays.fill(px,0);}
 }
 private boolean safeNodeRegion(Target t){
  if(t.kind>1||t.nativeLabel.isEmpty()||t.windowBox==null||!t.windowBox.contains(t.box))return false;
  int minWidth=dp(t.kind==0?20:30),maxWidth=dp(t.kind==0?140:240);
  return t.box.width()>=minWidth&&t.box.width()<=maxWidth&&t.box.height()>=dp(12)&&t.box.height()<=dp(56)
    &&t.box.width()>t.box.height()*.65f&&((long)t.box.width()*t.box.height())<=200000;
 }
 private int neutralLevel(int p){return Math.min((p>>>16)&255,Math.min((p>>>8)&255,p&255));}
 private Ink rejectInk(String why){pixelFailure=why;return null;}
 private Ink makeInk(int[] px,int w,int h,Target t){
  boolean nodeOnly=t.glyphBox==null;
  if(nodeOnly&&!safeNodeRegion(t))return rejectInk("標頭元件範圍不適合像素辨識");
  RectF local=nodeOnly?new RectF(0,0,w,h):new RectF(t.glyphBox);
  if(!nodeOnly)local.offset(-t.box.left,-t.box.top);
  int left=Math.max(0,(int)Math.floor(local.left)-1),right=Math.min(w,(int)Math.ceil(local.right)+1);
  int top=Math.max(0,(int)Math.floor(local.top)-1),bottom=Math.min(h,(int)Math.ceil(local.bottom)+1);
  if(right-left<4||bottom-top<4)return rejectInk("字元範圍過小");
  int area=(right-left)*(bottom-top),transparent=0;
  for(int y=top;y<bottom;y++)for(int x=left;x<right;x++)if((px[y*w+x]>>>24)<24)transparent++;
  boolean alphaBackground=transparent>area*.35f;
  // Use a local lower percentile instead of one global dark-background cutoff.
  // White glyphs are brighter than their immediate surroundings even on many
  // light themes. Reject weak contrast or oversized masks rather than painting
  // unrelated pixels. No notification text recognition is performed.
  int[] bg=new int[w],noise=new int[w],samples=new int[(bottom-top)*5];
  for(int x=left;x<right;x++){
   int n=0;
   for(int xx=Math.max(left,x-2);xx<Math.min(right,x+3);xx++)for(int y=top;y<bottom;y++)samples[n++]=neutralLevel(px[y*w+xx]);
   Arrays.sort(samples,0,n);bg[x]=samples[n/5];noise[x]=Math.max(0,samples[n*2/5]-bg[x]);
  }
  int[] core=new int[w*h];int strong=0,nonzero=0;
  Rect inkBounds=new Rect(w,h,0,0);
  for(int y=top;y<bottom;y++)for(int x=left;x<right;x++){
   int p=px[y*w+x],a=p>>>24,r=(p>>>16)&255,g=(p>>>8)&255,b=p&255;
   int hi=Math.max(r,Math.max(g,b)),lo=Math.min(r,Math.min(g,b));
   if(hi-lo>45||hi<145)continue;
   float coverage;
   if(alphaBackground){coverage=a/255f;}
   else{
    int contrast=255-bg[x],delta=lo-bg[x];
    if(contrast<24||delta<Math.max(12,noise[x]+5))continue;
    coverage=delta/(float)contrast;
   }
   if(coverage<.23f)continue;
   core[y*w+x]=coverage>.46f?255:Math.min(255,Math.round(coverage*550));
   if(coverage>.68f)strong++;
   nonzero++;
   inkBounds.left=Math.min(inkBounds.left,x);inkBounds.top=Math.min(inkBounds.top,y);inkBounds.right=Math.max(inkBounds.right,x+1);inkBounds.bottom=Math.max(inkBounds.bottom,y+1);
  }
  if(strong<8)return rejectInk("白字對比不足");
  if(nonzero<area*.018f||nonzero>area*.67f)return rejectInk("輪廓面積不合理");
  if(!nodeOnly&&(inkBounds.width()<local.width()*.62f||inkBounds.height()<local.height()*.27f))return rejectInk("輪廓尺寸不足");
  if(nodeOnly){
   // A node may have padding. Use conservative evidence of a single row of
   // text within its own bounds, rather than requiring ink to fill the node.
   int iw=inkBounds.width(),ih=inkBounds.height();
   if(iw<Math.max(dp(t.kind==0?16:24),w*.22f)||ih<Math.max(dp(7),h*.20f)||iw<ih*1.3f||ih>h*.92f)return rejectInk("元件內文字尺寸不合理");
   int[] cols=new int[w],rows=new int[h];
   for(int y=inkBounds.top;y<inkBounds.bottom;y++)for(int x=inkBounds.left;x<inkBounds.right;x++)if(core[y*w+x]>200){cols[x]++;rows[y]++;}
   int occupied=0;for(int x=inkBounds.left;x<inkBounds.right;x++)if(cols[x]>0)occupied++;
   int occupiedRows=0;for(int y=inkBounds.top;y<inkBounds.bottom;y++)if(rows[y]>0)occupiedRows++;
   if(occupied<iw*.48f||occupiedRows<ih*.70f||nonzero>iw*ih*.72f)return rejectInk("元件內筆畫分布信心不足");
  }
  // Only expand into adjacent pixels with actual white-edge evidence, avoiding
  // a blanket rectangular fill and keeping the original background transparent.
  int[] mask=new int[w*h];
  for(int y=top;y<bottom;y++)for(int x=left;x<right;x++){
   int i=y*w+x,opacity=core[i];
   if(opacity==0){
    boolean neighbor=(x>left&&core[i-1]>200)||(x+1<right&&core[i+1]>200)||(y>top&&core[i-w]>200)||(y+1<bottom&&core[i+w]>200);
    if(neighbor){
     int p=px[i],lo=neutralLevel(p),hi=Math.max((p>>>16)&255,Math.max((p>>>8)&255,p&255));
     float cv=alphaBackground?(p>>>24)/255f:(lo-bg[x])/(float)Math.max(24,255-bg[x]);
     if(hi-lo<=50&&cv>.10f&&(alphaBackground||lo-bg[x]>=Math.max(7,noise[x]+3)))opacity=Math.min(255,Math.round(cv*650));
    }
   }
   if(opacity>0)mask[i]=(opacity<<24)|0xffffff;
  }
  pixelFailure="";
  // Retain existing antialias pixels in source crop, not extra strokes.
   for(int y=top;y<bottom;y++)for(int x=left;x<right;x++)if((mask[y*w+x]>>>24)>0){
    inkBounds.left=Math.min(inkBounds.left,x);inkBounds.top=Math.min(inkBounds.top,y);
    inkBounds.right=Math.max(inkBounds.right,x+1);inkBounds.bottom=Math.max(inkBounds.bottom,y+1);
   }
   return new Ink(Bitmap.createBitmap(mask,w,h,Bitmap.Config.ARGB_8888),inkBounds);
 }

 // Inner split shade may return translucent window pixels, with white ink
 // distinguished by alpha as well as RGB. Keep the outer algorithm unchanged.
 // Only the validated native clock/date crop is analyzed; no locked sampling.
 private Ink makeInnerAdaptiveInk(int[] px,int w,int h,Target t){
  if(!t.inner||!safeNodeRegion(t))return null;
  RectF local=t.glyphBox==null?new RectF(0,0,w,h):new RectF(t.glyphBox);
  if(t.glyphBox!=null)local.offset(-t.box.left,-t.box.top);
  int l=Math.max(0,(int)Math.floor(local.left)),r=Math.min(w,(int)Math.ceil(local.right));
  int top=Math.max(0,(int)Math.floor(local.top)),bottom=Math.min(h,(int)Math.ceil(local.bottom));
  if(r-l<8||bottom-top<8)return rejectInk("內屏取樣範圍過小");
  int area=(r-l)*(bottom-top);
  int[] alphaBg=new int[w],rgbBg=new int[w],alphaNoise=new int[w],rgbNoise=new int[w];
  int[] aa=new int[(bottom-top)*9],vv=new int[aa.length];
  int maxAlpha=0,maxWhite=0;
  for(int x=l;x<r;x++){
   int n=0;
   for(int xx=Math.max(l,x-4);xx<Math.min(r,x+5);xx++)for(int y=top;y<bottom;y++){
    int p=px[y*w+xx];aa[n]=p>>>24;vv[n]=neutralLevel(p);n++;
   }
   Arrays.sort(aa,0,n);Arrays.sort(vv,0,n);
   alphaBg[x]=aa[n/5];rgbBg[x]=vv[n/5];
   alphaNoise[x]=aa[n*2/5]-alphaBg[x];rgbNoise[x]=vv[n*2/5]-rgbBg[x];
  }
  int[] mask=new int[w*h];Rect bounds=new Rect(w,h,0,0);
  int count=0,strong=0;int[] cols=new int[w],rows=new int[h];
  for(int y=top;y<bottom;y++)for(int x=l;x<r;x++){
   int p=px[y*w+x],a=p>>>24,lo=neutralLevel(p);
   int hi=Math.max((p>>>16)&255,Math.max((p>>>8)&255,p&255));
   maxAlpha=Math.max(maxAlpha,a);maxWhite=Math.max(maxWhite,lo);
   // Require near-neutral, visibly light ink. Prefer alpha only where the
   // local window is actually translucent and alpha has distinct contrast.
   if(hi-lo>55||lo<125||a<24)continue;
   int da=a-alphaBg[x],dv=lo-rgbBg[x];
   float ac=0f,vc=0f;
   if(alphaBg[x]<=235&&da>=Math.max(8,alphaNoise[x]*2+5))
    ac=da/(float)Math.max(16,255-alphaBg[x]);
   if(rgbBg[x]<=243&&dv>=Math.max(7,rgbNoise[x]*2+5))
    vc=dv/(float)Math.max(12,255-rgbBg[x]);
   float signal=Math.max(ac,vc);
   if(signal<.28f)continue;
   int opacity=signal>=.60f?255:Math.min(255,Math.round(signal*425));
   mask[y*w+x]=(opacity<<24)|0xffffff;
   count++;if(signal>=.60f){strong++;cols[x]++;rows[y]++;}
   bounds.left=Math.min(bounds.left,x);bounds.right=Math.max(bounds.right,x+1);
   bounds.top=Math.min(bounds.top,y);bounds.bottom=Math.max(bounds.bottom,y+1);
  }
  String detail="（A="+maxAlpha+"，白="+maxWhite+"）";
  if(maxAlpha==0&&maxWhite==0)return rejectInk("內屏標頭裁切全透明／黑色，保留既有樣本"+detail);
  if(strong<Math.max(8,area/200)||count<area*.012f||count>area*.55f)
   return rejectInk("內屏自適應對比不足"+detail);
  int iw=bounds.width(),ih=bounds.height();
  if(iw<Math.max(dp(t.kind==0?16:24),w*.22f)||ih<Math.max(dp(7),h*.20f)||iw<ih*1.3f||ih>h*.94f||count>iw*ih*.68f)
   return rejectInk("內屏自適應輪廓尺寸不足"+detail);
  int occupied=0,occupiedRows=0,gaps=0;
  boolean previous=false;
  for(int x=bounds.left;x<bounds.right;x++){
   boolean ink=cols[x]>0;if(ink){occupied++;if(!previous)gaps++;}previous=ink;
  }
  for(int y=bounds.top;y<bounds.bottom;y++)if(rows[y]>0)occupiedRows++;
  if(occupied<iw*.42f||occupiedRows<ih*.65f||gaps<2||gaps>t.nativeLabel.length()*4)
   return rejectInk("內屏自適應筆畫分布不足"+detail);
  // TEST219: retain only adjacent measured neutral edge pixels.
  // No synthetic stroke, coordinate shift or locked screenshot.
  int[] edgeMask=mask.clone();
  for(int y=top;y<bottom;y++)for(int x=l;x<r;x++){
   int i=y*w+x;if(mask[i]!=0)continue;
   boolean neighbor=(x>l&&(mask[i-1]>>>24)>200)||(x+1<r&&(mask[i+1]>>>24)>200)
     ||(y>top&&(mask[i-w]>>>24)>200)||(y+1<bottom&&(mask[i+w]>>>24)>200);
   if(!neighbor)continue;
   int pxv=px[i],a=pxv>>>24,lo=neutralLevel(pxv);
   int hi=Math.max((pxv>>>16)&255,Math.max((pxv>>>8)&255,pxv&255));
   if(a<24||lo<125||hi-lo>45)continue;
   int da=a-alphaBg[x],dv=lo-rgbBg[x];
   float ac=alphaBg[x]<=235&&da>=Math.max(5,alphaNoise[x]*2+4)
     ?da/(float)Math.max(16,255-alphaBg[x]):0f;
   float vc=rgbBg[x]<=243&&dv>=Math.max(5,rgbNoise[x]*2+4)
     ?dv/(float)Math.max(12,255-rgbBg[x]):0f;
   float signal=Math.max(ac,vc);if(signal<.16f)continue;
   int opacity=Math.min(255,Math.round(signal*425));
   edgeMask[i]=(opacity<<24)|0xffffff;
   bounds.left=Math.min(bounds.left,x);bounds.right=Math.max(bounds.right,x+1);
   bounds.top=Math.min(bounds.top,y);bounds.bottom=Math.max(bounds.bottom,y+1);
  }
  pixelFailure="內屏自適應輪廓成功"+detail;
  return new Ink(Bitmap.createBitmap(edgeMask,w,h,Bitmap.Config.ARGB_8888),bounds);
 }

 private void clear(){independentHeaderKeys.clear();independentHeaderSince.clear();for(Label l:views)try{wm.removeViewImmediate(l);}catch(RuntimeException ignored){}views.clear();}
 private final class Label extends View {
  final Rect box;final int kind;final boolean quick,inner,coverNotice317,portraitDate339;final String geometryAtCreation=displayGeometry;String nativeLabel;RectF glyphBox;RectF[] characters;int windowId;long glyphAt;String drawRoute="尚未繪製";
  final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);RainbowGradient spec;
  final boolean createdLocked=locked();
   boolean paddedHeader293(){return createdLocked||coverNotice317||inner&&quick&&kind<=1;}
  final int[] screenOrigin=new int[2];
  long anchorRetryAt;
  String lastFlexibleMask="",traceSource="";
  private void setRoute(String route){
   if(!route.equals(drawRoute)){if(!"尚未繪製".equals(drawRoute))routeChanges++;drawRoute=route;if(!createdLocked&&inner&&quick&&kind<=1){unlockedRoutes293[kind]=route;if(route.startsWith("解鎖等待"))unlockedWait293++;else if(!route.equals("解鎖現場原廠遮罩"))unlockedNative293++;}}
  }
  // Keep the actual overlay window padded and stable while the native node
  // moves. Draw only inside its latest verified rectangle. Do not chase small
  // movements through asynchronous WindowManager transactions.
  void ensureLockedAnchor(){
   if(!paddedHeader293()||createdLocked!=locked()||!isLaidOut()||!isAttachedToWindow()||!geometryAtCreation.equals(displayGeometry))return;
   long now=SystemClock.uptimeMillis();if(now<anchorRetryAt||now<rotationQuietUntil)return;
   getLocationOnScreen(screenOrigin);
   int x=box.left-screenOrigin[0],y=box.top-screenOrigin[1],margin=dp(8);
   if(x>=margin&&y>=margin&&x+box.width()<=getWidth()-margin&&y+box.height()<=getHeight()-margin)return;
   WindowManager.LayoutParams lp=(WindowManager.LayoutParams)getLayoutParams();
   int pad=dp(64);
   lp.width=box.width()+2*pad;lp.height=box.height()+2*pad;lp.x=box.left-pad;lp.y=box.top-pad;
   anchorRetryAt=now+500L;
   try{wm.updateViewLayout(this,lp);if(createdLocked){anchorRecenters++;originRepairs++;}else if(coverNotice317)coverNoticeAnchor317++;else unlockedAnchor293++;}catch(RuntimeException ignored){}
   schedule(180);
  }
  Label(Context c,Target t){super(c);box=new Rect(t.box);kind=t.kind;quick=t.quick;inner=t.inner;coverNotice317=t.coverNotice317;portraitDate339=t.portraitDate339;nativeLabel=t.nativeLabel;glyphBox=t.glyphBox;characters=t.characters;glyphAt=t.glyphAt;windowId=t.windowId;traceSource=t.geometryStatus;}
  // TEST216: native masks are rendered exactly once. Optional alpha gain
  // adjusts existing edge pixels only; no translation, dilation or extra stroke.
  // New keys default to zero rather than migrating old dp values.
  private int lockedInkAlphaPercent(){
   if(!createdLocked||!locked()||kind>1)return 0;
   return Math.max(0,Math.min(20,prefs.getInt(kind==0?"shade_lock_clock_ink_alpha_v216":"shade_lock_date_ink_alpha_v216",0)));
  }
  private int lastInkGain=-1;
  private android.graphics.ColorMatrixColorFilter inkAlphaFilter;
  private void drawCoveredMask(Canvas canvas,Bitmap mask,Rect crop,RectF dest){
   int gain=lockedInkAlphaPercent();
   if(gain==0){canvas.drawBitmap(mask,crop,dest,p);return;}
   if(gain!=lastInkGain){
    inkAlphaFilter=new android.graphics.ColorMatrixColorFilter(new float[]{
     1,0,0,0,0, 0,1,0,0,0, 0,0,1,0,0, 0,0,0,1f+gain/100f,0
    });
    lastInkGain=gain;
   }
   android.graphics.ColorFilter prior=p.getColorFilter();
   p.setColorFilter(inkAlphaFilter);
   canvas.drawBitmap(mask,crop,dest,p);
   p.setColorFilter(prior);
  }
  // TEST233: modest alpha-only correction of existing ink in the estimated right header.
  // No dilation, extra draw, or absolute offset. Exact live masks remain unchanged.
  private final android.graphics.ColorMatrixColorFilter rightEdgeFilter=new android.graphics.ColorMatrixColorFilter(new float[]{
   1,0,0,0,0, 0,1,0,0,0, 0,0,1,0,0, 0,0,0,1.12f,0
  });
  private void drawRightRefinedMask(Canvas canvas,Bitmap mask,Rect crop,RectF dest){
   android.graphics.ColorFilter prior=p.getColorFilter();
   p.setColorFilter(rightEdgeFilter);
   canvas.drawBitmap(mask,crop,dest,p);
   p.setColorFilter(prior);
  }
  // TEST237: only the measured right-side clock receives this modest alpha gain.
  // Keep the date and TEST235 fallback on their existing 1.12 filter.
  // Alpha zero stays zero; no stroke, dilation, resampling or second draw.
  private final android.graphics.ColorMatrixColorFilter rightClockEdgeFilter=new android.graphics.ColorMatrixColorFilter(new float[]{
   1,0,0,0,0, 0,1,0,0,0, 0,0,1,0,0, 0,0,0,1.18f,0
  });
  // TEST240: alpha-only refinement for all decimal digits; preserve the TEST238 layout.
  // Existing transparent pixels stay transparent. Keep the colon unchanged.
  private final android.graphics.ColorMatrixColorFilter rightClock012EdgeFilter=new android.graphics.ColorMatrixColorFilter(new float[]{
   1,0,0,0,0, 0,1,0,0,0, 0,0,1,0,0, 0,0,0,1.26f,0
  });
  private final android.graphics.ColorMatrixColorFilter rightClockOtherDigitEdgeFilter=new android.graphics.ColorMatrixColorFilter(new float[]{
   1,0,0,0,0, 0,1,0,0,0, 0,0,1,0,0, 0,0,0,1.24f,0
  });
  private void drawRightClockRefinedMask(Canvas canvas,Bitmap mask,Rect crop,RectF dest,char digit){
   android.graphics.ColorFilter prior=p.getColorFilter();
   p.setColorFilter(digit>='0'&&digit<='2'?rightClock012EdgeFilter:
     digit>='3'&&digit<='9'?rightClockOtherDigitEdgeFilter:rightClockEdgeFilter);
   try{canvas.drawBitmap(mask,crop,dest,p);}finally{p.setColorFilter(prior);}
  }
  // Distribute the width residual according to measured cell-center distances,
  // not the character index. Retain the first and last bearings, and cap the
  // deviation from TEST236 to half a pixel before integer pixel snapping.
  private float rightClockSpacingShift(float residual,int index,int count,float x,float advance,float firstAdvance,float lastAdvance,float total){
   if(count<2)return 0f;
   float oldShift=residual*index/(count-1f);
   if(index==0||index==count-1||Math.abs(residual)>6f)return oldShift;
   float span=total-(firstAdvance+lastAdvance)*.5f;
   if(span<=0f)return oldShift;
   float fraction=(x+advance*.5f-firstAdvance*.5f)/span;
   float measured=residual*Math.max(0f,Math.min(1f,fraction));
   return oldShift+Math.max(-.5f,Math.min(.5f,measured-oldShift));
  }
  // TEST231: choose the combination whose measured advances agree with the
  // live node width. Persist only individual digits, never a clock sequence.
  private final class ClockLayoutChoice {
   final ArrayList<NativeDigit> digits;final float width,cost;
   ClockLayoutChoice(ArrayList<NativeDigit> d,float w,float c){digits=d;width=w;cost=c;}
  }
  private ClockLayoutChoice chooseClockLayout(String profile,String value,int w,int h){
   return chooseClockLayout(profile,value,w,h,3);
  }
  private ClockLayoutChoice chooseClockLayout(String profile,String value,int w,int h,int tolerance){
   HashMap<Integer,ClockLayoutChoice> states=new HashMap<>();
   states.put(0,new ClockLayoutChoice(new ArrayList<>(),0,0));
   for(int i=0;i<value.length();i++){
    HashMap<Integer,ClockLayoutChoice> next=new HashMap<>();
    for(int len:new int[]{value.length(),value.length()==5?4:5})for(int k=0;k<len;k++){
     NativeDigit d=savedDigits.get(digitKey(profile,value.charAt(i),len,k));
     if(d==null||d.cw<3||d.cw>65||Math.abs(d.ch-h)>2||d.cx< -1||d.cy<0||
       d.cx+d.mask.getWidth()>d.cw+1||d.cy+d.mask.getHeight()>h+1)continue;
     float cost=(k==i?0:2)+(len==value.length()?0:1)+Math.abs(d.ch-h);
     for(ClockLayoutChoice old:states.values()){
      float width=old.width+d.cw;if(width>w+tolerance)continue;
      int q=Math.round(width*4);float total=old.cost+cost;
      ClockLayoutChoice prior=next.get(q);
      if(prior==null||total<prior.cost){
       ArrayList<NativeDigit> ds=new ArrayList<>(old.digits);ds.add(d);
       next.put(q,new ClockLayoutChoice(ds,width,total));
      }
     }
    }
    states=next;if(states.isEmpty())return null;
   }
   ClockLayoutChoice best=null;float score=Float.MAX_VALUE;
   for(ClockLayoutChoice v:states.values()){
    float error=Math.abs(v.width-w),c=v.cost+error*6;
    if(error<=tolerance&&c<score){score=c;best=v;}
   }
   return best;
  }
  private boolean drawSavedClockLayout(Canvas canvas,String value,int w,int h){
   if(kind!=0||glyphBox!=null||!inner||h!=83||!value.matches("[0-9]{1,2}[:：][0-9]{2}"))return false;
   for(int tier=0;tier<3;tier++)for(String profile:savedProfiles(inner,quick,box,tier)){
    ClockLayoutChoice chosen=chooseClockLayout(profile,value,w,h);
    if(chosen==null)continue;
    ArrayList<NativeDigit> samples=chosen.digits;float advance=chosen.width;
    float x=0,scale=w/advance;RectF painted=new RectF();ArrayList<RectF> destinations=new ArrayList<>();
    boolean valid=true;
    for(NativeDigit d:samples){
     RectF dest=new RectF((x+d.cx)*scale,d.cy,(x+d.cx+d.mask.getWidth())*scale,d.cy+d.mask.getHeight());
     if(!new RectF(0,0,w,h).contains(dest)||dest.isEmpty()){valid=false;break;}
     destinations.add(dest);painted.union(dest);x+=d.cw;
    }
    if(!valid||painted.height()<h*.40f||painted.height()>h*.75f)continue;
    int layer=canvas.saveLayer(0,0,w,h,null);
    p.setShader(null);p.setAlpha(255);p.setStyle(Paint.Style.FILL);p.setFilterBitmap(true);
    for(int i=0;i<samples.size();i++){
     Bitmap mask=samples.get(i).mask;
     drawCoveredMask(canvas,mask,new Rect(0,0,mask.getWidth(),mask.getHeight()),destinations.get(i));
    }
    p.setFilterBitmap(false);spec.paint(p,Color.WHITE,painted.left,painted.top,painted.width(),painted.height(),0);
    p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_IN));
    canvas.drawRect(0,0,w,h,p);p.setXfermode(null);p.setShader(null);canvas.restoreToCount(layer);
    setRoute("內屏時鐘本機原廠字距還原／實測字寬最佳組合"+(tier==2?"（同屏相容）":"（獨立面板）"));
    driftDraw(this,painted);if(isShown()&&getWindowVisibility()==View.VISIBLE)postInvalidateDelayed(spec.animated()?80L:1000L);
    return true;
   }
   return false;
  }
  // TEST232: right inner SystemUI normally exposes node bounds but no live
  // character cells. Reuse measured advances and preserve actual glyph ink
  // widths; adjust spacing, not the horizontal scale of the glyph itself.
  // Restrict this additional route to the locked right quick-settings header.
  // TEST236: keep each native digit's own advance, bearing, and baseline
  // together, rather than transplanting its mask into a sibling's cell.
  private final class RightMeasuredChoice {
   final ArrayList<NativeDigit> digits;
   final String sources;
   final float width,cost;
   RightMeasuredChoice(ArrayList<NativeDigit> d,String s,float w,float c){
    digits=d;sources=s;width=w;cost=c;
   }
  }
  private ArrayList<ClockSlice> planRightMeasuredClock(String value,int w,int h){
   if(h!=83||service.getResources().getDisplayMetrics().densityDpi!=420)return null;
   int tolerance=Math.min(10,Math.max(3,Math.round(w*.065f)));
   HashMap<Integer,RightMeasuredChoice> states=new HashMap<>();
   states.put(0,new RightMeasuredChoice(new ArrayList<>(),"",0,0));
   for(int i=0;i<value.length();i++){
    HashMap<Integer,RightMeasuredChoice> next=new HashMap<>();
    for(int tier=0;tier<3;tier++)for(String profile:savedProfiles(true,true,box,tier))
     for(int len:new int[]{value.length(),value.length()==5?4:5})for(int j=0;j<len;j++){
      NativeDigit d=savedDigits.get(digitKey(profile,value.charAt(i),len,j));
      if(d==null||d.cw<3||d.cw>65||Math.abs(d.ch-h)>2||d.cx< -1||
        d.cx+d.mask.getWidth()>d.cw+1||d.top<0||d.top+d.mask.getHeight()>h)continue;
      float penalty=(tier==0?0:tier==1?4:24)+(j==i?0:8)+(len==value.length()?0:5)+Math.abs(d.ch-h);
      for(RightMeasuredChoice old:states.values()){
       float width=old.width+d.cw;if(width>w+tolerance)continue;
       int key=Math.round(width*4);float cost=old.cost+penalty;
       RightMeasuredChoice prior=next.get(key);
       if(prior==null||cost<prior.cost){
        ArrayList<NativeDigit> digits=new ArrayList<>(old.digits);digits.add(d);
        next.put(key,new RightMeasuredChoice(digits,old.sources+tier,width,cost));
       }
      }
     }
    states=next;if(states.isEmpty())return null;
   }
   ArrayList<ClockSlice> best=null;float bestCost=Float.MAX_VALUE;
   String bestDetail="";RightMeasuredChoice bestChoice=null;
   for(RightMeasuredChoice choice:states.values()){
    float residual=w-choice.width;
    if(Math.abs(residual)>tolerance||(choice.sources.indexOf('0')<0&&choice.sources.indexOf('1')<0))continue;
    float x=0,previousRight=-1;RectF painted=new RectF();
    ArrayList<ClockSlice> slices=new ArrayList<>();
    StringBuilder detail=new StringBuilder();boolean valid=true;
    for(int i=0;i<choice.digits.size();i++){
     NativeDigit d=choice.digits.get(i);
     float shift=choice.digits.size()>1?residual*i/(choice.digits.size()-1f):0;
     float left=Math.round(x+d.cx+shift),top=d.top;
     RectF dest=new RectF(left,top,left+d.mask.getWidth(),top+d.mask.getHeight());
     if(dest.isEmpty()||!new RectF(0,0,w,h).contains(dest)||dest.left<previousRight){valid=false;break;}
     slices.add(new ClockSlice(d.mask,new Rect(0,0,d.mask.getWidth(),d.mask.getHeight()),dest));
     painted.union(dest);previousRight=dest.right;x+=d.cw;
     if(i>0)detail.append(";");
     detail.append(value.charAt(i)).append("@").append((int)left).append(",").append((int)top)
       .append("/").append(d.mask.getWidth()).append("x").append(d.mask.getHeight());
    }
    float cost=choice.cost+Math.abs(residual)*6;
    if(valid&&slices.size()==value.length()&&painted.height()>=h*.40f&&painted.height()<=h*.75f&&cost<bestCost){
     best=slices;bestCost=cost;bestChoice=choice;
     bestDetail="來源(0本方向/1右側其他方向/2左側)="+choice.sources+"，寬差="+Math.round(residual*100)/100f+"px，"+detail;
    }
   }
   if(best==null)return null;
   rightMeasuredDetail=bestDetail+"｜字距維持236";
   // Refine only the already accepted TEST236 candidate, without rerunning
   // the search or changing its masks, order, baseline or fallback selection.
   if(bestChoice==null||!bestChoice.sources.matches("0+"))return best;
   float residual=w-bestChoice.width,x=0f,previousRight=-1f;
   int count=bestChoice.digits.size(),maxDelta=0;
   ArrayList<ClockSlice> refined=new ArrayList<>();StringBuilder detail=new StringBuilder();
   for(int i=0;i<count;i++){
    NativeDigit d=bestChoice.digits.get(i);ClockSlice base=best.get(i);
    float shift=rightClockSpacingShift(residual,i,count,x,d.cw,bestChoice.digits.get(0).cw,
      bestChoice.digits.get(count-1).cw,bestChoice.width);
    float left=Math.round(x+d.cx+shift);RectF dest=new RectF(base.dest);
    int delta=Math.round(left-base.dest.left);dest.offset(delta,0);
    if(Math.abs(delta)>1||dest.left<previousRight||!new RectF(0,0,w,h).contains(dest))return best;
    refined.add(new ClockSlice(base.mask,base.crop,dest));maxDelta=Math.max(maxDelta,Math.abs(delta));
    if(i>0)detail.append(";");detail.append(value.charAt(i)).append(":").append(delta);
    previousRight=dest.right;x+=d.cw;
   }
   rightMeasuredDetail=bestDetail+"｜微距最大位移="+maxDelta+"px｜逐字ΔX="+detail;
   return refined;
  }
  private String rightPlanKey="";
  private boolean rightMeasuredPlan;
  private ArrayList<ClockSlice> rightPlan;
  private ArrayList<ClockSlice> rightContourPlan;
  // TEST240: cache a very small coverage correction per digit and geometry.
  // Keep TEST239 bearings, baseline, alpha filters and gradient bounds unchanged.
  // Only the measured locked inner-right route uses these transient masks.
  private ArrayList<ClockSlice> refineRightClockContour(ArrayList<ClockSlice> source,String value,int w,int h){
   ArrayList<ClockSlice> out=new ArrayList<>(source);
   for(int i=0;i<source.size();i++){
    char digit=value.charAt(i);if(digit<'0'||digit>'9')continue;
    ClockSlice s=source.get(i);int sw=s.crop.width(),sh=s.crop.height();
    if(sw<2||sh<2||sw*sh>12000||Math.abs(s.dest.width()-sw)>.01f||Math.abs(s.dest.height()-sh)>.01f)continue;
    // Share available inter-glyph space without overlapping adjacent masks.
    float prev=i==0?0:source.get(i-1).dest.right;
    float next=i==source.size()-1?w:source.get(i+1).dest.left;
    int pl=s.dest.left-prev>=2f?1:0,pr=next-s.dest.right>=2f?1:0;
    int pt=s.dest.top>=1f?1:0,pb=h-s.dest.bottom>=1f?1:0;
    int mw=sw+pl+pr,mh=sh+pt+pb;
    int[] raw=new int[sw*sh],a=new int[mw*mh],pixels=new int[mw*mh];
    try{
     s.mask.getPixels(raw,0,sw,s.crop.left,s.crop.top,sw,sh);
     for(int y=0;y<sh;y++)for(int x=0;x<sw;x++)a[(y+pt)*mw+x+pl]=raw[y*sw+x]>>>24;
     // A bounded fractional coverage repair, not a whole-glyph shift or scale.
     // Each digit uses its own native contour; solid pixels stay unchanged.
     for(int y=0;y<mh;y++)for(int x=0;x<mw;x++){
      int k=y*mw+x,old=a[k],near=old;
      if(x>0)near=Math.max(near,a[k-1]);if(x+1<mw)near=Math.max(near,a[k+1]);
      if(y>0)near=Math.max(near,a[k-mw]);if(y+1<mh)near=Math.max(near,a[k+mw]);
      int add=Math.min(40,Math.round((near-old)*.16f));
      pixels[k]=((old+add)<<24)|0xffffff;
     }
     RectF dest=new RectF(s.dest.left-pl,s.dest.top-pt,s.dest.right+pr,s.dest.bottom+pb);
     if(!new RectF(0,0,w,h).contains(dest))continue;
     Bitmap mask=Bitmap.createBitmap(pixels,mw,mh,Bitmap.Config.ARGB_8888);
     out.set(i,new ClockSlice(mask,new Rect(0,0,mw,mh),dest));
    }catch(RuntimeException ignored){/* retain the TEST239 digit */}
   }
   return out;
  }
  private NativeDigit rightNativeDigit(String value,int index,NativeDigit measured,int h){
   NativeDigit best=null;float score=Float.MAX_VALUE;
   for(int tier=0;tier<2;tier++)for(String profile:savedProfiles(true,true,box,tier))
    for(int len:new int[]{value.length(),value.length()==5?4:5})for(int j=0;j<len;j++){
     NativeDigit d=savedDigits.get(digitKey(profile,value.charAt(index),len,j));
     if(d==null||Math.abs(d.mask.getWidth()-measured.mask.getWidth())>3
       ||Math.abs(d.mask.getHeight()-measured.mask.getHeight())>3
       ||Math.abs(d.top-measured.top)>4||d.top<0||d.top+d.mask.getHeight()>h)continue;
     float cost=tier*5+(j==index?0:6)+(len==value.length()?0:3)
       +Math.abs(d.mask.getWidth()-measured.mask.getWidth())+Math.abs(d.top-measured.top);
     if(cost<score){score=cost;best=d;}
    }
   return best==null?measured:best;
  }
  private ArrayList<ClockSlice> planRightClock(String value,int w,int h){
   if(h!=83||service.getResources().getDisplayMetrics().densityDpi!=420)return null;
   ArrayList<ClockSlice> best=null;float bestCost=Float.MAX_VALUE;
   // Sibling inner cells are allowed only with identical font/height and
   // a small measured total-width difference (observed 4-8px on this device).
   int tolerance=Math.min(10,Math.max(3,Math.round(w*.065f)));
   for(int tier=0;tier<3;tier++)for(String profile:savedProfiles(true,true,box,tier)){
    ClockLayoutChoice choice=chooseClockLayout(profile,value,w,h,tolerance);
    if(choice==null||choice.width<=0)continue;
    float scale=w/choice.width;
    if(scale<.935f||scale>1.065f)continue;
    float x=0,previousRight=-1;RectF painted=new RectF();
     // Preserve native outer bearings, distributing residual width between glyphs.
     float residual=w-choice.width;
    ArrayList<ClockSlice> slices=new ArrayList<>();boolean valid=true;
    for(int i=0;i<choice.digits.size();i++){
     NativeDigit measured=choice.digits.get(i),nativeDigit=tier<2?measured:rightNativeDigit(value,i,measured,h);
     float width=nativeDigit.mask.getWidth(),height=nativeDigit.mask.getHeight();
      float shift=choice.digits.size()>1?residual*i/(choice.digits.size()-1f):0f;
      float bearing=measured.cx+(measured.mask.getWidth()-width)*.5f;
      float left=x+bearing+shift;
      if(left< -1f||left+width>w+1f){valid=false;break;}
     // TEST233: keep native ink on the pixel grid rather than fractionally shifting its edge.
     left=Math.max(0f,Math.min(w-width,Math.round(left)));
     // TEST235: top is measured in node-local pixels, cy is cell-relative.
     // Avoid losing the source cell's vertical offset during reconstruction.
     float top=nativeDigit.top;
     RectF dest=new RectF(left,top,left+width,top+height);
     if(dest.isEmpty()||!new RectF(0,0,w,h).contains(dest)||dest.left<previousRight-.1f){valid=false;break;}
     slices.add(new ClockSlice(nativeDigit.mask,new Rect(0,0,nativeDigit.mask.getWidth(),nativeDigit.mask.getHeight()),dest));
     painted.union(dest);previousRight=dest.right;x+=measured.cw;
    }
    float cost=choice.cost+Math.abs(choice.width-w)*10+(tier==2?60:tier*8);
    if(valid&&slices.size()==value.length()&&painted.height()>=h*.40f&&painted.height()<=h*.75f&&cost<bestCost){
     best=slices;bestCost=cost;
    }
   }
   return best;
  }
  private boolean drawRightClockBearingLayout(Canvas canvas,String value,int w,int h){
   if(!inner||!quick||kind!=0||glyphBox!=null||!value.matches("[0-9]{1,2}[:：][0-9]{2}"))return false;
   String key=displayGeometry+":"+value+":"+w+":"+h+":"+nativeDigitRevision;
   if(!key.equals(rightPlanKey)){
    rightPlanKey=key;rightPlan=planRightMeasuredClock(value,w,h);rightMeasuredPlan=rightPlan!=null;
    if(rightMeasuredPlan)rightMeasuredPlans++;else{rightMeasuredFallbacks++;rightMeasuredDetail="保留TEST235備援";rightPlan=planRightClock(value,w,h);}
    rightContourPlan=rightMeasuredPlan&&createdLocked&&locked()&&rightPlan!=null?refineRightClockContour(rightPlan,value,w,h):null;
    if(rightPlan==null)rightBearingRejects++;else rightBearingPlans++;
   }
   if(rightPlan==null)return false;
   RectF painted=new RectF();for(ClockSlice slice:rightPlan)painted.union(slice.dest);
   int layer=canvas.saveLayer(0,0,w,h,null);
   p.setShader(null);p.setAlpha(255);p.setStyle(Paint.Style.FILL);p.setFilterBitmap(false);
   for(int i=0;i<rightPlan.size();i++){
    ClockSlice slice=rightContourPlan!=null&&createdLocked&&locked()?rightContourPlan.get(i):rightPlan.get(i);
    if(rightMeasuredPlan&&createdLocked&&locked())drawRightClockRefinedMask(canvas,slice.mask,slice.crop,slice.dest,value.charAt(i));
    else drawRightRefinedMask(canvas,slice.mask,slice.crop,slice.dest);
   }
   spec.paint(p,Color.WHITE,painted.left,painted.top,painted.width(),painted.height(),0);
   p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_IN));
   canvas.drawRect(0,0,w,h,p);p.setXfermode(null);p.setShader(null);canvas.restoreToCount(layer);
   setRoute(rightMeasuredPlan?"內屏右側原廠字形／逐字實測／0–9次像素輪廓補償":"內屏右側原廠字形／TEST235備援");driftDraw(this,painted);
   if(isShown()&&getWindowVisibility()==View.VISIBLE)postInvalidateDelayed(spec.animated()?80L:1000L);
   return true;
  }
  private boolean drawNodeClock(Canvas canvas,String value,int w,int h,RectF fit){
    if(!inner||kind!=0||glyphBox!=null||fit==null||!value.matches("[0-9]{1,2}[:：][0-9]{2}"))return false;
    String panel=clockPanel(inner,quick),height=clockHeight(box);
    ArrayList<String> keys=new ArrayList<>(nodeClockDigits.keySet());
    ArrayList<ClockSlice> slices=new ArrayList<>();
    float total=0;int missing=0;StringBuilder missingDigits=new StringBuilder();
    for(int i=0;i<value.length();i++){
     ClockSlice best=null;
     // Prefer the same panel and orientation, then a strictly compatible inner panel.
     for(int pass=0;pass<4&&best==null;pass++)for(int positionPass=0;positionPass<2&&best==null;positionPass++)for(int k=keys.size()-1;k>=0&&best==null;k--){
      String sourcePanel=pass<2?panel:clockPanel(true,!quick);
      String key=keys.get(k);String old=clockSampleText(key,sourcePanel,height);
      if(old==null||old.length()!=value.length()||((pass%2)==0)!=key.startsWith(displayGeometry+sourcePanel))continue;
      Ink ink=nodeInkCache.get(key);Rect[] digits=nodeClockDigits.get(key);
      if(ink==null||digits==null||digits.length!=old.length()||Math.abs(ink.bounds.height()-fit.height())>dp(1))continue;
      if(pass>=2&&(ink.mask.getHeight()!=h||Math.abs(ink.bounds.left-fit.left)>dp(1)
         ||Math.abs(ink.bounds.top-fit.top)>dp(1)||Math.abs(ink.bounds.bottom-fit.bottom)>dp(1)
         ||Math.abs((ink.mask.getWidth()-ink.bounds.right)-(w-fit.right))>dp(1)
         ||Math.abs(ink.mask.getWidth()-w)>dp(12)))continue;
      for(int m=0;m<old.length();m++)if(old.charAt(m)==value.charAt(i)&&(positionPass==0)==(m==i)){
       Rect r=digits[m];
       RectF local=new RectF(0,r.top-ink.bounds.top,r.width(),r.bottom-ink.bounds.top);
       if(local.bottom>fit.height())continue;
       best=new ClockSlice(ink.mask,r,local);break;
      }
     }
     if(best==null)best=savedNodeSlice(inner,quick,box,value,i,fit);
     if(best==null){missing++;slices.add(null);missingDigits.append(i+1).append(':').append(value.charAt(i)).append(' ');}
     else{total+=best.dest.width();slices.add(best);}
    }
    // Preserve native shapes even when two digits are unavailable.
    Paint fallback=null;Rect[] fallbackInk=new Rect[value.length()];
    if(missing>0){
     if(missing>2||value.length()-missing<3)return false;
     fallback=new Paint(Paint.ANTI_ALIAS_FLAG);
     fallback.setTypeface(Typeface.create("sans-serif",Typeface.BOLD));fallback.setTextAlign(Paint.Align.LEFT);
     fallback.setColor(Color.WHITE);fallback.setStyle(Paint.Style.FILL);fallback.setTextSize(h);
     Rect metrics=new Rect();fallback.getTextBounds("0123456789",0,10,metrics);
     if(metrics.height()<=0)return false;
     fallback.setTextSize(h*fit.height()/metrics.height());
     for(int i=0;i<slices.size();i++)if(slices.get(i)==null){
      if(!Character.isDigit(value.charAt(i)))return false;
      String digit=value.substring(i,i+1);Rect r=new Rect();fallback.getTextBounds(digit,0,1,r);
      if(r.isEmpty())return false;fallbackInk[i]=r;total+=r.width();
     }
    }
    float gap=(fit.width()-total)/Math.max(1,slices.size()-1);
    if(gap<0||gap>dp(8))return false;
    // Uniform inter-character gaps are an estimate, not live character coordinates.
    int layer=canvas.saveLayer(0,0,w,h,null);
    p.setShader(null);p.setAlpha(255);p.setStyle(Paint.Style.FILL);p.setFilterBitmap(true);
    float x=fit.left;
    for(int i=0;i<slices.size();i++){
     ClockSlice slice=slices.get(i);
     if(slice==null){
      Rect r=fallbackInk[i];
      canvas.drawText(value.substring(i,i+1),x-r.left,fit.top-r.top,fallback);
      x+=r.width()+gap;continue;
     }
     RectF dest=new RectF(slice.dest);dest.offset(x,fit.top);
     drawCoveredMask(canvas,slice.mask,slice.crop,dest);
     x+=slice.dest.width()+gap;
    }
    p.setFilterBitmap(false);
    spec.paint(p,Color.WHITE,fit.left,fit.top,fit.width(),fit.height(),0);
    p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_IN));
    canvas.drawRect(0,0,w,h,p);p.setXfermode(null);p.setShader(null);canvas.restoreToCount(layer);
    setRoute("內屏原廠數字單次遮罩 "+(value.length()-missing)+"/"+value.length()+"／元件定位估計"+(missing>0?"／備援 "+missingDigits:""));driftDraw(this,fit);
    if(isShown()&&getWindowVisibility()==View.VISIBLE)postInvalidateDelayed(spec.animated()?80L:1000L);
    return true;
   }
 // On the cover display, an identical date may move with the clock.
 // Reuse validated native cells without scaling the entire date string.
 private RectF[] restoreDateCells(String value,int w,int h){
  if(!coverDateCalibrated(value,h))return null;
  float sum=0;float[] widths=new float[value.length()];
  for(int i=0;i<value.length();i++){
   CoverGlyph g=reusableDateGlyph(inner,quick,box,value.charAt(i),null);
   if(g==null||Math.abs(g.ch-h)>2)return null;
   widths[i]=g.cw;sum+=g.cw;
  }
  RectF line=glyphBox==null?new RectF(0,0,sum,h):new RectF(glyphBox);
  if(glyphBox!=null)line.offset(-box.left,-box.top);
  if(line.isEmpty()||!new RectF(0,0,w,h).contains(line)||Math.abs(line.width()-sum)>8)return null;
  float x=line.left,scale=line.width()/sum;
  RectF[] cells=new RectF[value.length()];
  for(int i=0;i<cells.length;i++){
   float next=i==cells.length-1?line.right:x+widths[i]*scale;
   cells[i]=new RectF(x+box.left,line.top+box.top,next+box.left,line.bottom+box.top);x=next;
  }
  return cells;
 }
 private boolean drawCoverDateCells(Canvas canvas,String value,int w,int h){
  if(kind!=1)return false;
  RectF[] dateCells=characters;
  boolean restored=dateCells==null||dateCells.length!=value.length()||glyphBox==null;
  if(!restored)for(RectF c:dateCells)if(c==null||c.isEmpty()){restored=true;break;}
  if(restored)dateCells=restoreDateCells(value,w,h);
  if(dateCells==null)return false;
  ArrayList<ClockSlice> slices=new ArrayList<>();RectF painted=new RectF();boolean saved=false;
  for(int i=0;i<value.length();i++){
   char ch=value.charAt(i);if(Character.isWhitespace(ch)||Character.isSpaceChar(ch)||Character.getType(ch)==Character.FORMAT)continue;
   RectF cell=dateCells[i];if(cell==null)return false;
   RectF local=new RectF(cell);local.offset(-box.left,-box.top);
   if(local.isEmpty()||!new RectF(0,0,w,h).contains(local))return false;
   ClockSlice slice=restored?null:findHeaderSlice(inner,quick,1,box,ch,local,value,i);
   if(slice==null){slice=savedCoverGlyph(inner,quick,box,ch,local);saved|=slice!=null;}
   if(slice==null)return false;
   slices.add(slice);painted.union(slice.dest);
  }
  if(slices.size()<3||painted.isEmpty())return false;
  if(coverDateCalibrated(value,h)){
   RectF line=glyphBox==null?new RectF(dateCells[0]):new RectF(glyphBox);
   if(glyphBox==null)for(RectF c:dateCells)line.union(c);
   line.offset(-box.left,-box.top);
   if(!coverDateInkFits(line,painted))return false;
  }
  int layer=canvas.saveLayer(0,0,w,h,null);
  p.setShader(null);p.setAlpha(255);p.setStyle(Paint.Style.FILL);p.setFilterBitmap(true);
  for(ClockSlice slice:slices)drawCoveredMask(canvas,slice.mask,slice.crop,slice.dest);
  p.setFilterBitmap(false);
  spec.paint(p,Color.WHITE,painted.left,painted.top,painted.width(),painted.height(),0);
  p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_IN));
  canvas.drawRect(0,0,w,h,p);p.setXfermode(null);p.setShader(null);canvas.restoreToCount(layer);
  setRoute((inner?"內屏":"外屏")+(restored?"日期本機遮罩局部重組（估計定位）":saved?"日期本機原廠單字遮罩":"日期原廠逐字遮罩"));driftDraw(this,painted);
  if(isShown()&&getWindowVisibility()==View.VISIBLE)postInvalidateDelayed(spec.animated()?80L:1000L);
  return true;
 }
 // Refit the same validated date to its current local glyph box, not a past
 // absolute position. Only the identical display, panel, font and text match.
 private boolean drawSavedDateMask(Canvas canvas,String value,int w,int h){
  if(!coverDateCalibrated(value,h))return false;
  RectF live=glyphBox==null?null:new RectF(glyphBox);
  if(live!=null)live.offset(-box.left,-box.top);
  DateMask sample=findDateVariant(inner,quick,box,value,live);
  boolean variant=sample!=null;
  if(sample==null)sample=dateMasks.get(dateMaskKey(inner,quick,box,value));
  boolean sibling=false;
  if(sample==null){sample=dateMasks.get(dateMaskKey(inner,!quick,box,value));sibling=sample!=null;}
  if(sample==null){dateReadStatus(inner,quick,"缺少本日相容樣本");return false;}
  RectF line=glyphBox==null?new RectF(0,0,sample.lineWidth,h):new RectF(glyphBox);
  if(glyphBox!=null)line.offset(-box.left,-box.top);
  // Prefer a validated native right-side width over an estimated sibling width.
  boolean rightOwnEstimate=inner&&quick&&variant&&((createdLocked&&locked())||(!createdLocked&&!locked()&&prefs.getBoolean("shade_text_auto_inner",false)))
    &&!"字元座標成功".equals(traceSource)
    &&w>dateNominalWidth(value)+20
    &&sample==dateMasks.get(rightDateVariantKey(box,value,Math.round(sample.lineWidth)))
    &&Math.abs(line.width()-sample.lineWidth)<=4f;
  if(rightOwnEstimate){
   RectF measuredLine=new RectF(line.left,line.top,line.left+sample.lineWidth,line.top+sample.lineHeight);
   if(new RectF(0,0,w,h).contains(measuredLine))line.set(measuredLine);
   else rightOwnEstimate=false;
  }
  if(line.isEmpty()||!new RectF(0,0,w,h).contains(line)){dateReadStatus(inner,quick,"現場字元超出元件");return false;}
  float sx=line.width()/sample.lineWidth,sy=line.height()/sample.lineHeight;
  if(sx<.95f||sx>1.05f||sy<.98f||sy>1.02f){dateReadStatus(inner,quick,"現場比例不相容 "+line.width()+"x"+line.height());return false;}
  RectF fit=new RectF(line.left+sample.dx*sx,line.top+sample.dy*sy,
   line.left+(sample.dx+sample.mask.getWidth())*sx,line.top+(sample.dy+sample.mask.getHeight())*sy);
  RectF scaledFit=new RectF(fit);
  if((inner&&quick&&variant&&Math.abs(line.width()-sample.lineWidth)<=4f)
    ||(!variant&&Math.abs(line.width()-sample.lineWidth)<=3f)
    ||(variant&&Math.abs(line.width()-sample.lineWidth)<=.5f)){
   float left=line.left+sample.dx,top=line.top+sample.dy;
   fit.set(left,top,inner&&quick&&variant?left+sample.mask.getWidth():Math.min(line.right+1,left+sample.mask.getWidth()),top+sample.mask.getHeight());
  }
  if(fit.right>w&&fit.right-w<=3f)fit.right=w;
  if(fit.left<0&&fit.left>=-1f)fit.left=0;
  // TEST235: estimated right header may be 1-4 pixels narrower than the saved crop.
  // If native-size placement fails, retry the verified proportional mapping,
  // then a tightly bounded horizontal fit. Never loosen validation globally.
  boolean rightAdjusted=false;
  if(inner&&quick&&variant&&!coverDateInkFits(line,fit)&&Math.abs(line.width()-sample.lineWidth)<=4f){
   if(new RectF(0,0,w,h).contains(scaledFit)&&coverDateInkFits(line,scaledFit)){
    fit.set(scaledFit);rightAdjusted=true;
   }else if(fit.right>line.right+1f&&fit.right-line.right<=4f){
    RectF candidate=new RectF(fit);candidate.right=Math.min(w,line.right);
    if(!candidate.isEmpty()&&new RectF(0,0,w,h).contains(candidate)&&coverDateInkFits(line,candidate)){
     fit.set(candidate);rightAdjusted=true;
    }
   }
  }
  if(fit.isEmpty()||!new RectF(0,0,w,h).contains(fit)||!coverDateInkFits(line,fit)){dateReadStatus(inner,quick,"映射輪廓未通過驗證 "+fit.toShortString()+"／字元"+line.toShortString());return false;}
  int layer=canvas.saveLayer(0,0,w,h,null);
  p.setShader(null);p.setAlpha(255);p.setStyle(Paint.Style.FILL);p.setFilterBitmap(true);
  if(inner&&quick){
   if(Math.abs(fit.width()-sample.mask.getWidth())<.01f&&Math.abs(fit.height()-sample.mask.getHeight())<.01f){
    float left=Math.round(fit.left),top=Math.round(fit.top);
    if(left>=0&&top>=0&&left+sample.mask.getWidth()<=w&&top+sample.mask.getHeight()<=h){fit.set(left,top,left+sample.mask.getWidth(),top+sample.mask.getHeight());p.setFilterBitmap(false);}
   }
   drawRightRefinedMask(canvas,sample.mask,new Rect(0,0,sample.mask.getWidth(),sample.mask.getHeight()),fit);
  }else drawCoveredMask(canvas,sample.mask,new Rect(0,0,sample.mask.getWidth(),sample.mask.getHeight()),fit);
  p.setFilterBitmap(false);spec.paint(p,Color.WHITE,fit.left,fit.top,fit.width(),fit.height(),0);
  p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_IN));
  canvas.drawRect(0,0,w,h,p);p.setXfermode(null);p.setShader(null);canvas.restoreToCount(layer);
  dateReadStatus(inner,quick,rightOwnEstimate?"右側實測原始輪廓／保留原寬":rightAdjusted?"獨立輪廓命中／窄幅映射驗證":sibling?"同屏相容面板輪廓命中":"獨立輪廓命中");
  setRoute((inner?"內屏":"外屏")+"日期完整本機原廠輪廓還原"+(variant?"（實測寬度分組）":sibling?"（同屏備援）":"")+(glyphBox==null?"（元件定位估計）":""));
  driftDraw(this,fit);
  if(isShown()&&getWindowVisibility()==View.VISIBLE)postInvalidateDelayed(spec.animated()?80L:1000L);
  return true;
 }
 private boolean drawRetainedCoverDate(Canvas canvas,String value,int w,int h){
  if(inner||kind!=1||glyphBox==null)return false;
  CoverDateSample sample=coverDates.get(coverDateKey(quick,box,value));
  if(sample==null)return false;
  RectF line=new RectF(glyphBox);line.offset(-box.left,-box.top);
  if(line.isEmpty()||!new RectF(0,0,w,h).contains(line))return false;
  float sx=line.width()/sample.line.width(),sy=line.height()/sample.line.height();
  if(sx<.95f||sx>1.05f||sy<.95f||sy>1.05f)return false;
  Rect r=sample.ink.bounds;
  RectF fit=new RectF(line.left+(r.left-sample.line.left)*sx,line.top+(r.top-sample.line.top)*sy,
   line.left+(r.right-sample.line.left)*sx,line.top+(r.bottom-sample.line.top)*sy);
  if(fit.isEmpty()||!new RectF(0,0,w,h).contains(fit)||coverDateCalibrated(value,h)&&!coverDateInkFits(line,fit))return false;
  int layer=canvas.saveLayer(0,0,w,h,null);
  p.setShader(null);p.setAlpha(255);p.setStyle(Paint.Style.FILL);p.setFilterBitmap(true);
  drawCoveredMask(canvas,sample.ink.mask,r,fit);
  p.setFilterBitmap(false);spec.paint(p,Color.WHITE,fit.left,fit.top,fit.width(),fit.height(),0);
  p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_IN));
  canvas.drawRect(0,0,w,h,p);p.setXfermode(null);p.setShader(null);canvas.restoreToCount(layer);
  setRoute("外屏日期獨立原廠遮罩保留");driftDraw(this,fit);
  if(isShown()&&getWindowVisibility()==View.VISIBLE)postInvalidateDelayed(spec.animated()?80L:1000L);
  return true;
 }
 // TEST223: cold fallback calibrated from TEST222's cover-native date ink
 // (35px high, 14px below the 59px cell top at density 420). It is an
 // estimate, not a captured mask. Only use it on the observed font geometry.
 private boolean coverDateCalibrated(String value,int h){
  return kind==1&&h==59&&service.getResources().getDisplayMetrics().densityDpi==420
   &&value.matches("[0-9]{1,2}月[0-9]{1,2}日[週周][日一二三四五六]");
 }
 private boolean coverDateInkFits(RectF line,RectF ink){
  return line.height()>=58&&line.height()<=60&&ink.height()>=30&&ink.height()<=39
   &&ink.top>=line.top+11&&ink.top<=line.top+17&&ink.bottom<=line.top+52
   &&ink.left>=line.left-1&&ink.right<=line.right+1;
 }
 private boolean drawCoverDateFit(Canvas canvas,String value,int w,int h){
  if(!coverDateCalibrated(value,h))return false;
  RectF line;
  if(glyphBox!=null){line=new RectF(glyphBox);line.offset(-box.left,-box.top);}
  else{
   float estimated=0;
   for(int i=0;i<value.length();i++)estimated+=Character.isDigit(value.charAt(i))?22f:36f;
   if(w<estimated-5)return false;
   line=new RectF(0,0,Math.min(w,estimated),h);
  }
  if(line.height()<58||line.height()>60||line.width()<100||
     !new RectF(0,0,w,h).contains(line))return false;
  float inkTop=inner?15f:14f,inkHeight=inner?36f:35f;
  RectF fit=new RectF(line.left+1,line.top+inkTop,line.right,line.top+inkTop+inkHeight);
  p.setShader(null);p.setStyle(Paint.Style.FILL);p.setTextAlign(Paint.Align.LEFT);
  p.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));p.setTextScaleX(1f);p.setTextSize(h);
  Rect ink=new Rect();p.getTextBounds(value,0,value.length(),ink);
  if(ink.height()<=0||ink.width()<=0)return false;
  p.setTextSize(p.getTextSize()*fit.height()/ink.height());p.getTextBounds(value,0,value.length(),ink);
  if(ink.width()<=0)return false;
  p.setTextScaleX(Math.max(.45f,Math.min(2f,(fit.width()-1f)/ink.width())));p.getTextBounds(value,0,value.length(),ink);
  float x=fit.left-ink.left+.5f,y=fit.top-ink.top;
  spec.paint(p,Color.WHITE,fit.left,fit.top,fit.width(),fit.height(),0);
  // Only the estimated fallback gains a small stroke, never native masks.
  p.setStyle(Paint.Style.FILL_AND_STROKE);p.setStrokeJoin(Paint.Join.ROUND);p.setStrokeWidth(1.2f);
  canvas.drawText(value,x,y,p);p.setStyle(Paint.Style.FILL);p.setShader(null);p.setTextScaleX(1f);
  setRoute((inner?"內屏":"外屏")+"日期首次校準筆畫（估計）");driftDraw(this,new RectF(x+ink.left-.6f,y+ink.top-.6f,x+ink.right+.6f,y+ink.bottom+.6f));
  if(isShown()&&getWindowVisibility()==View.VISIBLE)postInvalidateDelayed(spec.animated()?80L:1000L);
  return true;
 }
 private boolean drawRebuiltClock(Canvas canvas,String value,int w,int h){
    if(kind!=0||characters==null||characters.length!=value.length()||glyphBox==null
       ||!value.matches("[0-9]{1,2}[:：][0-9]{2}"))return false;
    ArrayList<ClockSlice> slices=new ArrayList<>();RectF painted=new RectF();
    for(int i=0;i<value.length();i++){
     RectF cell=characters[i];if(cell==null)return false;
     RectF local=new RectF(cell);local.offset(-box.left,-box.top);
     if(local.isEmpty()||!new RectF(0,0,w,h).contains(local))return false;
     ClockSlice slice=findClockSlice(inner,quick,box,value.charAt(i),local,i);
     if(slice==null)return false;
     slices.add(slice);painted.union(slice.dest);
    }
    if(painted.isEmpty())return false;
    int layer=canvas.saveLayer(0,0,w,h,null);
    p.setShader(null);p.setAlpha(255);p.setStyle(Paint.Style.FILL);p.setFilterBitmap(true);
    for(ClockSlice slice:slices)drawCoveredMask(canvas,slice.mask,slice.crop,slice.dest);
    p.setFilterBitmap(false);
    spec.paint(p,Color.WHITE,painted.left,painted.top,painted.width(),painted.height(),0);
    p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_IN));
    canvas.drawRect(0,0,w,h,p);p.setXfermode(null);p.setShader(null);canvas.restoreToCount(layer);
    setRoute("時鐘原生字元遮罩重組");driftDraw(this,painted);
    if(isShown()&&getWindowVisibility()==View.VISIBLE)postInvalidateDelayed(spec.animated()?80L:1000L);
    return true;
   }
 private boolean drawLockedCharacters(Canvas canvas,String value,int w,int h){
   RectF line=new RectF(glyphBox);line.offset(-box.left,-box.top);
   if(line.isEmpty()||!new RectF(0,0,w,h).contains(line))return false;
   int visible=0;
   for(int i=0;i<value.length();i++){
    char ch=value.charAt(i);
    if(Character.isWhitespace(ch)||Character.isSpaceChar(ch)||Character.getType(ch)==Character.FORMAT)continue;
    RectF r=characters[i];
    if(r==null||r.isEmpty()||!new RectF(box).contains(r))return false;
    visible++;
   }
   if(visible<3)return false;
   p.setTextScaleX(1f);p.setTextSize(h);
   float height=Math.max(1f,p.descent()-p.ascent());
   p.setTextSize(h*line.height()/height);
   float baseline=line.centerY()-(p.ascent()+p.descent())*.5f;
    RectF calibrated=kind==0&&pixelEnabled(inner)?clockLiveInk(inner,quick,box,value,glyphBox):null;
    if(calibrated==null&&kind==0&&pixelEnabled(inner)&&h==83&&service.getResources().getDisplayMetrics().densityDpi==420){
     float top=inner?20f:18f,actualHeight=inner?(quick?47f:45f):47f;
     calibrated=new RectF(line.left,line.top+top,line.right,line.top+top+actualHeight);
    }
    if(calibrated!=null){
     Rect ink=new Rect();p.getTextBounds(value,0,value.length(),ink);
     if(ink.height()>0){
      p.setTextSize(p.getTextSize()*calibrated.height()/ink.height());
      p.getTextBounds(value,0,value.length(),ink);
      baseline=calibrated.top-ink.top;
     }
    }
    RectF painted=new RectF();
    ArrayList<ClockSlice> nativeSlices=new ArrayList<>();
    int nativeCount=0;StringBuilder missingDigits=new StringBuilder();
    if(kind==0&&pixelEnabled(inner)){
     for(int i=0;i<value.length();i++){
      RectF cell=characters[i];ClockSlice slice=null;
      if(cell!=null){
       RectF local=new RectF(cell);local.offset(-box.left,-box.top);
       slice=findClockSlice(inner,quick,box,value.charAt(i),local,i);
      }
      nativeSlices.add(slice);if(slice!=null)nativeCount++;else missingDigits.append(i+1).append(':').append(value.charAt(i)).append(' ');
     }
    }
    // Compose a single gradient over both native glyphs and only the
    // missing fallback digits. Never discard a validated native digit.
    int mixedLayer=nativeCount>0?canvas.saveLayer(0,0,w,h,null):-1;
    if(mixedLayer>=0){p.setShader(null);p.setColor(Color.WHITE);p.setAlpha(255);}
    else spec.paint(p,Color.WHITE,line.left,line.top,line.width(),line.height(),0);
   int common=prefs.getInt("shade_text_cover_stroke",8);
   int chosen=prefs.getInt(profile(inner,quick,kind)+"stroke",common);
   float stroke=service.getResources().getDisplayMetrics().density*Math.max(0,Math.min(20,chosen))/10f;
    if(stroke>0&&!(kind==0&&calibrated!=null)){p.setStrokeJoin(Paint.Join.ROUND);p.setStrokeWidth(stroke);p.setStyle(Paint.Style.FILL_AND_STROKE);}
   for(int i=0;i<value.length();i++){
    RectF r=characters[i];if(r==null)continue;
    ClockSlice nativeSlice=nativeCount>0?nativeSlices.get(i):null;
    if(nativeSlice!=null){
     Paint.Style prior=p.getStyle();p.setStyle(Paint.Style.FILL);p.setFilterBitmap(true);
     drawCoveredMask(canvas,nativeSlice.mask,nativeSlice.crop,nativeSlice.dest);
     p.setFilterBitmap(false);p.setStyle(prior);painted.union(nativeSlice.dest);continue;
    }
    String ch=value.substring(i,i+1);
    p.setTextScaleX(1f);
    float advance=p.measureText(ch);
    if(advance<=0)continue;
    p.setTextScaleX(Math.max(.45f,Math.min(2f,r.width()/advance)));
    float drawX=r.left-box.left;
     canvas.drawText(ch,drawX,baseline,p);
     Rect actual=new Rect();p.getTextBounds(ch,0,ch.length(),actual);
     if(!actual.isEmpty())painted.union(new RectF(drawX+actual.left,baseline+actual.top,drawX+actual.right,baseline+actual.bottom));
    }
    if(mixedLayer>=0){
     p.setStyle(Paint.Style.FILL);p.setAlpha(255);
     spec.paint(p,Color.WHITE,line.left,line.top,line.width(),line.height(),0);
     p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_IN));
     canvas.drawRect(0,0,w,h,p);p.setXfermode(null);p.setShader(null);canvas.restoreToCount(mixedLayer);
    }
    setRoute(nativeCount>0?"時鐘原廠字元混合 "+nativeCount+"/"+value.length()+"／備援 "+missingDigits:calibrated!=null?"時鐘校準字形／逐字元繪製":"逐字元繪製");
    if(!painted.isEmpty())driftDraw(this,painted);
    p.setShader(null);p.setStyle(Paint.Style.FILL);p.setTextScaleX(1f);
   if(isShown()&&getWindowVisibility()==View.VISIBLE)postInvalidateDelayed(spec.animated()?80L:1000L);
   return true;
  }
  @Override protected void onDraw(Canvas canvas){
   super.onDraw(canvas);
   if(!allowed()||spec==null||!spec.enabled()||!geometryAtCreation.equals(displayGeometry))return;
   if((locked()||paddedHeader293())&&(!geometryAtCreation.equals(currentGeometry())||SystemClock.uptimeMillis()<rotationQuietUntil||createdLocked!=locked())){schedule(120);return;}
   if(locked()&&(kind>=2||(quick?!prefs.getBoolean("shade_text_lock_quick",false):!inner||!prefs.getBoolean("shade_text_lock_inner_notice",false))))return;
   String value;
   if(kind==0)value=DateFormat.format(DateFormat.is24HourFormat(getContext())?"HH:mm":"h:mm",new Date()).toString();
   else if(kind==1){Calendar cal=Calendar.getInstance();value=(cal.get(Calendar.MONTH)+1)+"月"+cal.get(Calendar.DAY_OF_MONTH)+"日週"+"日一二三四五六".charAt(cal.get(Calendar.DAY_OF_WEEK)-1);}
   else value=kind==2?"無通知":"通知設定";
   if(kind<=1&&!nativeLabel.isEmpty())value=nativeLabel;
   boolean lockedHeader=locked()&&kind<=1;
   boolean unlockedNativeHeader293=!lockedHeader&&inner&&quick&&kind<=1&&pixelEnabled(inner)&&prefs.getBoolean("shade_text_auto_inner",false)&&!nativeLabel.isEmpty();
   boolean anchored293=lockedHeader||paddedHeader293();
   int w=anchored293?box.width():getWidth(),h=anchored293?box.height():getHeight();if(w<=0||h<=0)return;
   if(anchored293){
    if(createdLocked!=locked()||!isLaidOut())return;
    getLocationOnScreen(screenOrigin);
    int dx=box.left-screenOrigin[0],dy=box.top-screenOrigin[1];
    if(dx<0||dy<0||dx+w>getWidth()||dy+h>getHeight()){schedule(120);return;}
    canvas.translate(dx,dy);
    canvas.clipRect(0,0,w,h);
   }
   p.setShader(null);p.setStyle(Paint.Style.FILL);
   // TEST339: exact live portrait date, current window/rectangle/text only.
   // Never draw a synthetic font, a persisted date or another orientation here.
   if(portraitDate339){
    Ink ink=coverNoticeInk317.get(coverNoticeKey317(windowId,kind,box,glyphBox,nativeLabel));
    if(ink==null||nativeLabel.isEmpty()||ink.mask.getWidth()!=w||ink.mask.getHeight()!=h){
     setRoute("TEST339 直向通知日期等待現場輪廓／保留原廠");recordCoverNotice317(this,drawRoute);schedule(300);return;
    }
    int layer=canvas.saveLayer(0,0,w,h,null);
    p.setShader(null);p.setAlpha(255);p.setFilterBitmap(false);canvas.drawBitmap(ink.mask,0,0,p);
    RectF painted=new RectF(ink.bounds);
    spec.paint(p,Color.WHITE,painted.left,painted.top,painted.width(),painted.height(),0);
    p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_IN));canvas.drawRect(0,0,w,h,p);p.setXfermode(null);p.setShader(null);canvas.restoreToCount(layer);
    setRoute("TEST339 直向通知日期現場輪廓／視窗定錨");recordCoverNotice317(this,drawRoute);
    if(isShown()&&getWindowVisibility()==View.VISIBLE)postInvalidateDelayed(spec.animated()?80L:1000L);return;
   }
   // TEST317: only exact current notification-window ink, never a guessed date or stale direction.
   if(coverNotice317&&pixelEnabled(false)&&prefs.getBoolean("shade_text_auto_outer",false)){
    Ink ink=coverNoticeInk317.get(coverNoticeKey317(windowId,kind,box,glyphBox,nativeLabel));
     boolean reused332=false;
     if(ink==null&&"字元座標成功".equals(traceSource)){ink=localCover332(kind,box,glyphBox,nativeLabel);reused332=ink!=null;}
    if(ink==null||nativeLabel.isEmpty()){
     if(!"外屏通知等待現場輪廓".equals(drawRoute)){coverNoticeWait317[kind]++;setRoute("外屏通知等待現場輪廓");}
     recordCoverNotice317(this,drawRoute);schedule(300);return;
    }
    if(ink.mask.getWidth()!=w||ink.mask.getHeight()!=h)return;
    int layer=canvas.saveLayer(0,0,w,h,null);
    p.setShader(null);p.setAlpha(255);p.setFilterBitmap(false);canvas.drawBitmap(ink.mask,0,0,p);
    RectF painted=new RectF(ink.bounds);
    spec.paint(p,Color.WHITE,painted.left,painted.top,painted.width(),painted.height(),0);
    p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_IN));canvas.drawRect(0,0,w,h,p);p.setXfermode(null);p.setShader(null);canvas.restoreToCount(layer);
    if(reused332){if(!"外屏通知同字同尺寸快取／現場定錨".equals(drawRoute))coverReuse332[kind]++;setRoute("外屏通知同字同尺寸快取／現場定錨");}else setRoute("外屏通知現場原廠輪廓／視窗定錨");recordCoverNotice317(this,drawRoute);
    if(isShown()&&getWindowVisibility()==View.VISIBLE)postInvalidateDelayed(spec.animated()?80L:1000L);return;
   }
   int opacity=Math.max(0,Math.min(100,prefs.getInt("shade_text_backdrop_opacity",0)));
   if(opacity>0){p.setColor(prefs.getInt("shade_text_backdrop",0xff505050));p.setAlpha(Math.round(opacity*255/100f));canvas.drawRect(0,0,w,h,p);}
   p.setAlpha(255);
   // TEST229: prefer validated live masks, then persistent masks.
   if(kind<=1&&pixelEnabled(inner)&&!nativeLabel.isEmpty()){
    Ink ink=inkCache.get(inkKey(inner,quick,kind,box,nativeLabel));
     RectF mappedInk=null;
     if(lockedHeader||unlockedNativeHeader293&&ink==null){
      String key=widthCompatibleInkKey(inner,quick,kind,box,nativeLabel);
      if(key==null)key=lockedInkKey(inner,quick,kind,box,nativeLabel);
      boolean sharedMask=false;
      if(key==null&&lockedHeader){key=sharedInnerInkKey(inner,quick,kind,box,nativeLabel,glyphBox);sharedMask=key!=null;}
      ink=key==null?null:nodeInkCache.get(key);
      if(ink!=null){
       RectF before=inkGlyphGeometry.get(key);
       RectF now=glyphBox==null?null:new RectF(glyphBox);
       if(now!=null)now.offset(-box.left,-box.top);
       RectF fit=new RectF(ink.bounds);
       boolean valid=ink.mask.getHeight()==h&&new RectF(0,0,w,h).contains(fit);
       if(now!=null&&before!=null&&before.width()>0&&before.height()>0){
        float sx=now.width()/before.width(),sy=now.height()/before.height();
        if(sx>=.85f&&sx<=1.15f&&sy>=.85f&&sy<=1.15f){
         Rect r=ink.bounds;
         fit.set(now.left+(r.left-before.left)*sx,now.top+(r.top-before.top)*sy,
          now.left+(r.right-before.left)*sx,now.top+(r.bottom-before.top)*sy);
        }else valid=false;
       }else if(now!=null){
        RectF expanded=new RectF(now);expanded.inset(-dp(2),-dp(2));
        valid=valid&&expanded.contains(fit);
       }else if(kind==0&&ink.mask.getWidth()!=w){
        int oldWidth=ink.mask.getWidth(),rightInset=oldWidth-ink.bounds.right;
        float right=w-rightInset,ratio=(right-fit.left)/Math.max(1f,fit.width());
        if(Math.abs(oldWidth-w)<=dp(3)&&rightInset>=0&&rightInset<=dp(6)&&fit.left<=dp(6)&&ratio>=.90f&&ratio<=1.10f)fit.right=right;
       }
       if(valid&&new RectF(0,0,w,h).contains(fit)&&(!coverDateCalibrated(nativeLabel,h)||coverDateInkFits(now==null?new RectF(0,0,w,h):now,fit))){
        if(ink.mask.getWidth()!=w&&!key.equals(lastFlexibleMask)){flexMaskHits++;lastFlexibleMask=key;}
        mappedInk=fit;
        setRoute(sharedMask?"內屏左右相容原廠遮罩（估計）":now==null?"相同元件遮罩備援":before==null?"元件遮罩／字元驗證":"字元映射遮罩");
       }else ink=null;
      }
     }
     if(ink!=null){
      int layer=canvas.saveLayer(0,0,w,h,null);
      p.setShader(null);p.setAlpha(255);
      RectF painted=mappedInk==null?new RectF(ink.bounds):mappedInk;
      if(mappedInk==null){if(unlockedNativeHeader293)setRoute("解鎖現場原廠遮罩");canvas.drawBitmap(ink.mask,0,0,p);}
      else{p.setFilterBitmap(true);drawCoveredMask(canvas,ink.mask,ink.bounds,mappedInk);p.setFilterBitmap(false);}
      spec.paint(p,Color.WHITE,painted.left,painted.top,painted.width(),painted.height(),0);
      p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_IN));canvas.drawRect(0,0,w,h,p);p.setXfermode(null);p.setShader(null);canvas.restoreToCount(layer);
      if(lockedHeader)driftDraw(this,painted);
     if(isShown()&&getWindowVisibility()==View.VISIBLE)postInvalidateDelayed(spec.animated()?80L:1000L);return;
    }
   }
   if((lockedHeader||unlockedNativeHeader293)&&kind==1&&pixelEnabled(inner)&&prefs.getBoolean("shade_text_auto_"+(inner?"inner":"outer"),false)){
    if(!inner&&drawRetainedCoverDate(canvas,value,w,h))return;
    if(drawSavedDateMask(canvas,value,w,h)||drawCoverDateCells(canvas,value,w,h)||drawCoverDateFit(canvas,value,w,h))return;
    if(!inner&&coverDateCalibrated(value,h)){
     setRoute("外屏日期等待有效字元範圍");schedule(120);return;
    }
   }
    p.setTypeface(Typeface.create(kind==0?"sans-serif":"sans-serif-medium",kind==0?Typeface.BOLD:Typeface.NORMAL));p.setTextAlign(Paint.Align.LEFT);
   p.setTextScaleX(1f);
   float factor=prefs.getInt(kind==0?"shade_text_clock_scale":"shade_text_date_scale",kind==0?80:76)/100f;
   p.setTextSize(h*factor);float tw=p.measureText(value);if(tw>w*.99f)p.setTextSize(p.getTextSize()*w*.99f/tw);
   tw=p.measureText(value);float y=h*.5f-(p.ascent()+p.descent())*.5f;
   float x=kind<=1?0:Math.max(0,(w-tw)*.5f);
   if(kind<=1){
    boolean autoEnabled=prefs.getBoolean("shade_text_auto_"+(inner?"inner":"outer"),false);
    // TEST198: when the current locked header publishes individual character
    // cells, use their positions directly instead of applying unlocked width
    // and offset sliders a second time. Never sample the locked display.
    RectF learned=lockedHeader&&autoEnabled&&pixelEnabled(inner)?exactLocalInk(inner,quick,kind,box,nativeLabel,glyphBox):null;
    if((lockedHeader||unlockedNativeHeader293)&&autoEnabled&&pixelEnabled(inner)&&inner&&kind==0&&glyphBox==null){
     if(quick&&drawRightClockBearingLayout(canvas,value,w,h))return;
     if(drawSavedClockLayout(canvas,value,w,h))return;
      RectF nodeFit=nodeClockFit(inner,quick,box,value);
     if(nodeFit==null)nodeFit=savedNodeFit(inner,quick,box,value);
     if(nodeFit!=null){
      if(drawNodeClock(canvas,value,w,h,nodeFit))return;
      learned=nodeFit;
     }
    }
     if((lockedHeader||unlockedNativeHeader293)&&autoEnabled&&kind==0&&pixelEnabled(inner)&&drawRebuiltClock(canvas,value,w,h))return;
     if(unlockedNativeHeader293){setRoute("解鎖等待相容原廠輪廓／保留原廠");schedule(300);return;}
      if(lockedHeader&&autoEnabled&&characters!=null&&characters.length==value.length()&&glyphBox!=null&&learned==null
        &&drawLockedCharacters(canvas,value,w,h))return;
     if(lockedHeader)setRoute(learned!=null?"已驗證局部字形尺寸備援":glyphBox!=null?"即時／保留字元範圍":"元件範圍／手動備援");
    RectF localGlyph=null;
    if(autoEnabled&&glyphBox!=null&&!nativeLabel.isEmpty()){localGlyph=new RectF(glyphBox);localGlyph.offset(-box.left,-box.top);}
    else if(lockedHeader&&autoEnabled&&!nativeLabel.isEmpty()){
      String key=displayGeometry+inkGeometrySuffix(inner,quick,kind,box,nativeLabel);
      RectF saved=lockedCharacterGeometry.get(key);if(saved==null)saved=verifiedCharacterGeometry.get(key);
      if(saved!=null)localGlyph=new RectF(saved);
     }
    boolean preciseInk=false;
    if(localGlyph!=null){
     RectF r=localGlyph;
     float currentLine=Math.max(1f,p.descent()-p.ascent());
     p.setTextSize(p.getTextSize()*Math.max(.65f,Math.min(1.5f,r.height()/currentLine)));
     p.setTextScaleX(Math.max(.65f,Math.min(1.5f,r.width()/Math.max(1f,p.measureText(value)))));
     tw=p.measureText(value);x=r.left;y=r.centerY()-(p.ascent()+p.descent())*.5f;
    }
    if(learned!=null){
     Rect ink=new Rect();p.getTextBounds(value,0,value.length(),ink);
     if(ink.width()>0&&ink.height()>0){
      if(lockedHeader){
       // Compute true ink size independently of the user's initial size slider.
       p.setTextScaleX(1f);
       p.setTextSize(h);
       p.getTextBounds(value,0,value.length(),ink);
       p.setTextSize(p.getTextSize()*Math.max(.20f,Math.min(1.8f,learned.height()/Math.max(1f,ink.height()))));
       p.getTextBounds(value,0,value.length(),ink);
       p.setTextScaleX(Math.max(.45f,Math.min(2f,learned.width()/Math.max(1f,ink.width()))));
       p.getTextBounds(value,0,value.length(),ink);
       preciseInk=true;
      }else{
       p.setTextSize(p.getTextSize()*Math.max(.65f,Math.min(1.6f,learned.height()/ink.height())));
       p.getTextBounds(value,0,value.length(),ink);
       p.setTextScaleX(Math.max(.65f,Math.min(1.6f,learned.width()/Math.max(1f,ink.width()))));
       p.getTextBounds(value,0,value.length(),ink);
      }
      tw=p.measureText(value);x=learned.left-ink.left;y=learned.top-ink.top;
     }
    }
    String prefix="shade_text_"+(inner?"inner_":"outer_")+(kind==0?"clock_":"date_");
    String panelPrefix=profile(inner,quick,kind);
    float stretch=Math.max(70,Math.min(130,prefs.getInt(panelPrefix+"width",prefs.getInt(prefix+"width",100))))/100f;
    // An ink-verified lockscreen target is already fitted; avoid double
    // scaling or offsets from the unlocked manual calibration.
    if(!preciseInk&&!(lockedHeader&&autoEnabled&&localGlyph!=null)){
     p.setTextScaleX(p.getTextScaleX()*stretch);tw=p.measureText(value);
     float room=Math.max(1f,w-Math.max(0f,x));
     if(tw>room*.99f){p.setTextScaleX(p.getTextScaleX()*room*.99f/tw);tw=p.measureText(value);}
     x+=dp(prefs.getInt(panelPrefix+"x",prefs.getInt(prefix+"x",0)));y+=dp(prefs.getInt(panelPrefix+"y",prefs.getInt(prefix+"y",0)));
    }
   }
   spec.paint(p,Color.WHITE,x,y+p.ascent(),tw,p.descent()-p.ascent(),0);
   int commonStroke=prefs.getInt("shade_text_cover_stroke",8);
   int chosenStroke=kind<=1?prefs.getInt(profile(inner,quick,kind)+"stroke",commonStroke):commonStroke;
   float stroke=service.getResources().getDisplayMetrics().density*Math.max(0,Math.min(20,chosenStroke))/10f;
   if(kind<=1&&stroke>0){p.setStrokeJoin(Paint.Join.ROUND);p.setStrokeWidth(stroke);p.setStyle(Paint.Style.FILL_AND_STROKE);}
   if(lockedHeader){Rect bounds=new Rect();p.getTextBounds(value,0,value.length(),bounds);driftDraw(this,new RectF(x+bounds.left,y+bounds.top,x+bounds.right,y+bounds.bottom));}
   canvas.drawText(value,x,y,p);p.setShader(null);p.setStyle(Paint.Style.FILL);p.setTextScaleX(1f);
   if(isShown()&&getWindowVisibility()==View.VISIBLE)postInvalidateDelayed(spec.animated()?80L:1000L);
  }
 }
}
