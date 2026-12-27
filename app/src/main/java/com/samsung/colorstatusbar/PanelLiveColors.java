package com.samsung.colorstatusbar;

import android.accessibilityservice.AccessibilityService;
import android.app.KeyguardManager;
import android.content.SharedPreferences;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.view.accessibility.*;
import java.util.*;
import java.io.*;
import java.security.MessageDigest;

/** Experimental non-interactive recoloring of SystemUI control labels only.
 * No notification contents, network or clicks. Opt-in unlocked SystemUI sampling only; fixed media captions use an explicit allowlist and ephemeral glyph masks. No notification contents are inspected or persisted; static control glyph masks only in private no-backup storage.
 */
final class PanelLiveColors {
 static final String ENABLE="shade_live_enabled", PREFIX="shade_live_";
 static final String TEXT=PREFIX+"text_", ICON=PREFIX+"icon_", NOTICE=PREFIX+"notice_";
 static volatile String report="尚未啟用";
 private String lastPanelStats289="";
 static final String[] MODES={"保留原廠顏色","固定單色","固定漸層","七彩動態流動","自訂三色流動","銀色金屬流光","七彩銀色流光","七彩螢光","七彩銀光"};
 private final AccessibilityService service;
 private final SharedPreferences prefs;
 private final WindowManager wm;
 private final PowerManager power;
 private final KeyguardManager keyguard;
 private final Handler h=new Handler(Looper.getMainLooper());
 private final Runnable task=this::check;
 // TEST360: measure main-thread work and avoid back-to-back costly scans.
 private long scanLast360,scanMax360,captureLast360,captureMax360,reportAt360;
 private long drawMax360,frameGapMax360,lateFrames360,frameCount360;
 private int reportSkipped360;
 private String reportProfile360="";
 // TEST361: bounded native ROI readback; keep all UI/cache mutation on the main looper.
 private final java.util.concurrent.ThreadPoolExecutor pixelWorker361=new java.util.concurrent.ThreadPoolExecutor(0,1,10L,java.util.concurrent.TimeUnit.SECONDS,new java.util.concurrent.SynchronousQueue<Runnable>());
 private boolean readbackBusy361=false;
 private long epoch361,scanResume361,captureResume361,validateMax361,readbackMax361,applyMax361,readbackCount361,staleReadback361,batchTrim361;
 private final LinkedHashMap<String,Long> attempted361=new LinkedHashMap<>();
 private static long rest361(long duration){return duration>=32?Math.min(120L,Math.max(24L,duration/2)):0L;}
 private void limitBatch361(ArrayList<Target> wanted,long now){
  if(wanted.size()<=4){for(Target t:wanted)attempted361.put(t.maskKey,now);while(attempted361.size()>512)attempted361.remove(attempted361.keySet().iterator().next());return;}
  ArrayList<Target> ordered=new ArrayList<>(wanted);
  ordered.sort(Comparator.comparingLong(t->attempted361.getOrDefault(t.maskKey,0L)));
  ArrayList<Target> chosen=new ArrayList<>();HashSet<String> seen=new HashSet<>();
  for(Target t:ordered)if(t.marquee&&t.livePixels275&&chosen.size()<3&&seen.add(t.maskKey))chosen.add(t);
  for(Target t:ordered)if(chosen.size()<4&&seen.add(t.maskKey))chosen.add(t);
  batchTrim361+=wanted.size()-chosen.size();wanted.clear();wanted.addAll(chosen);
  for(Target t:wanted)attempted361.put(t.maskKey,now);
  while(attempted361.size()>512)attempted361.remove(attempted361.keySet().iterator().next());
 }
 private static long scanGap360(long base,long scan,long capture){
  long costly=Math.max(scan,capture);
  return costly>=32?Math.max(base,Math.min(220L,costly*2)):base;
 }
 private boolean closed=false,scheduled=false;
 private String geometry="";
 private String appearance291="";
 private int configurationResets291=0;
 private boolean activeMarquee292=false;
 // TEST298: per-role continuity, never extend a sample across a new window/box.
 private final HashMap<String,Integer> motionStreak298=new HashMap<>();
 private final int[] freshRole298=new int[3],gapRole298=new int[3],consistentRole298=new int[3];
 private final long[] maxGap298=new long[3];
 private int intervalBackoff298=0;
 private long captureNotBefore298=0;
 private long lastScreenshot292=0;
 private int captureInterval292=0, captureOther292=0;
 private final int[] learnReject292=new int[3];
 private int rotation273=-1;private boolean locked273;private int rebuilt273=0,mixedSamples273=0,directionHits273=0;
 private Layer layer;
 private int footerHits=0, footerSaved=0, marqueeDeferred=0, recoveredClips=0;
 private int footerEnhanced318=0;
 private int footerExactHits319=0,footerLegacyHits319=0,footerFresh319=0;
 static String footerKey319(boolean inner,String role,String direction,String legacy){
  return inner&&role.startsWith("footer269:")?"footer319|"+direction+"|"+legacy:legacy;
 }
 // TEST320: preserve TEST319 inner keys and the original locked cover keys.
 static String footerCoverKey320(boolean inner,boolean locked,String role,String direction,String existing){
  return !inner&&!locked&&role.startsWith("footer269:")?"footer319|cover-unlocked:"+direction+"|"+existing:existing;
 }
 private Ink footerLegacy319(Target t){
  if(!t.notice||!t.tileKey.startsWith("footer319|"))return null;
  Target legacy=new Target(t.text,t.box,t.chars,0,true);legacy.maskId=t.maskId;legacy.tileKey=nativeKey(t.maskId,t.box);
  return cachedInk(legacy);
 }
 // TEST338: recover only the exact same cover-screen direction, text and crop.
 private int footerCoverHits338=0,footerCoverMiss338=0;
 private Ink footerCoverLocked338(Target t,Scan s,boolean inner,boolean locked){
  if(inner||!locked||!t.notice||!t.maskId.startsWith("footer269:")||!footerSafe(s,t))return null;
  String key=footerCoverKey320(false,false,t.maskId,directionKey273(),nativeKey(t.maskId,t.box));
  Target probe=new Target(t.text,t.box,t.chars,0,true);probe.maskId=t.maskId;probe.tileKey=key;
  Ink ink=cachedInk(probe);
  if(ink!=null&&ink.bitmap.getWidth()==t.box.width()&&ink.bitmap.getHeight()==t.box.height()){footerCoverHits338++;return ink;}
  footerCoverMiss338++;return null;
 }
 private final LinkedHashMap<Bitmap,Bitmap> footerInkCache318=new LinkedHashMap<>(12,.75f,true);
 static boolean footerScope318(boolean notice,String role){return notice&&role.startsWith("footer269:");}
 // Preserve the low-alpha antialias edge and all zero pixels; strengthen only the existing stroke interior.
 static int footerAlpha318(int a){return a<=96?a:Math.min(255,96+((a-96)*3+1)/2);}
 private Bitmap footerInk318(Target t){
  if(!footerScope318(t.notice,t.maskId)||t.mask==null)return t.mask;
  Bitmap source=t.mask;
  Bitmap cached=footerInkCache318.get(source);if(cached!=null)return cached;
  int w=source.getWidth(),h=source.getHeight();if(w<=0||h<=0||(long)w*h>50000)return source;
  int[] pixels=new int[w*h];source.getPixels(pixels,0,w,0,0,w,h);
  for(int i=0;i<pixels.length;i++){int v=pixels[i];pixels[i]=(footerAlpha318(v>>>24)<<24)|(v&0xffffff);}
  Bitmap result=Bitmap.createBitmap(pixels,w,h,Bitmap.Config.ARGB_8888);
  footerInkCache318.put(source,result);footerEnhanced318++;
  while(footerInkCache318.size()>12)footerInkCache318.remove(footerInkCache318.keySet().iterator().next());
  return result;
 }
 private int marqueeLive271=0, secureRecovered271=0, modeNative271=0;
 private int modeRestored272=0, modeDrawn272=0, modeSampled272=0, marqueePartial272=0;
 private int wideFooter274=0, secureClip274=0, mediaCandidates274=0, mediaDrawn274=0, movingRetry274=0;
 private final int[] movingSeen274=new int[3],movingLive274=new int[3];
 private int marqueePixels275=0,marqueeReject275=0,mediaPixel275=0,secureLine275=0,bottomClip275=0;
 private long movingMinute275=-1,movingLast275=0;private int movingRounds275=0;
 private static final long MARQUEE_TTL275=3500, MOVING_TTL280=1000, MOVING_SAMPLE_GAP280=350;
 private int lockFitRejected288=0;
 private int gridFragment290=0,gridOverlap290=0,gridScroll290=0,partialIcon290=0;
 private final int[] lockFitReason290=new int[3];
 private final int[] learnFitReason299=new int[3], movingFamilyRejected299=new int[3];
 private final int[] fitChecked300=new int[3],fitPassed300=new int[3],fitFailed300=new int[3];
 private long matchMaxMs300=0;private int matchCount300=0;
 private int footerDeferred301=0,footerSlots301=0,deadlineScheduled301=0;
 private final int[] fitAdvance301=new int[3],fitOutline301=new int[3],fitEdge301=new int[3];
 private final String[] fitDetail301={"-","-","-"};
 private final long[] stableLongest302=new long[3];
 private final int[] tightFit302=new int[3];
 private int subtitleDirection302=0;
  private int torchFastLock303=0,torchFastSample303=0,subtitleGray303=0,subtitleGrayReject303=0;
 private final HashSet<String> movingFamilies299=new HashSet<>();
 private long gridQuietUntil290=0;
  private int movingAccepted280=0, movingUnverified280=0, lockedNoCoordinates280=0, freshFirst283=0, freshUnmatched283=0, lockFamily283=0, lockWaiting283=0;
  private int scrollRechecks284=0,lockExpired284=0,lockTimerRestart284=0,lockWaitOnly284=0;
  private final long[] lockLongest284=new long[3];
  private final int[] diskSettledSaved285=new int[3],diskSettledRestored285=new int[3];
  private final String[] learnedSize285={"-","-","-"},lockedSize285={"-","-","-"};
  private final HashSet<String> settledDiskMiss285=new HashSet<>();
  private final HashMap<String,Long> lockLastSeen284=new HashMap<>();
 private final HashMap<String,Float> marqueeVelocity280=new HashMap<>();
 // TEST281: per-role stable learning, separate from transient live masks.
 private final LinkedHashMap<String,Ink> settled281=new LinkedHashMap<>();
 private final HashMap<String,Long> stableSince281=new HashMap<>(), lockSince281=new HashMap<>();
 private final HashSet<String> lockSeen281=new HashSet<>();
 private final HashMap<String,Long> firstSeen304=new HashMap<>();
 private final HashSet<String> liveSeen304=new HashSet<>();
 private final int[] firstUnlocked304=new int[3],firstLocked304=new int[3];
 private final int[] firstDisk305=new int[3],firstMiss305=new int[3],scrollBridge306=new int[3];
 private int fastScroll306=0;
 private int coverFast307=0;
 private final int[] earlyLearn308=new int[3],smoothHold308=new int[3];
 // TEST310: independent locally rendered captions, not sampled moving pixels.
 private final int[] independentDraw310=new int[3],independentReject310=new int[3];
 // TEST312: transparent glyphs only; no sampled or fixed rectangular background.
 private final int[] nativeCaption312=new int[3],transparentCaption312=new int[3];
 static boolean nativeCaptionReady312(long age,boolean stable,boolean complete,boolean moving){return age>=0&&age<=520&&stable&&complete&&!moving;}
 // TEST313: never synthesize a fixed title over a potentially moving SystemUI glyph.
 private final int[] nativeOnly313=new int[3],originalOnly313=new int[3];
 static boolean captionAllowed313(boolean locked,float scale,boolean moving,boolean verified){return verified&&!moving&&Float.isFinite(scale)&&scale>0f&&(!locked||scale<=1f);}
 static boolean captionFresh313(long now,long sampled,boolean locked){return locked?sampled==0:sampled>0&&now>=sampled&&now-sampled<=520;}
 // TEST314: unlocked exact-window/geometry/role/bounds verified foreground only.
 private final HashMap<String,Ink> verifiedCaptions314=new HashMap<>();
 private final int[] captionHold314=new int[3],captionRenew314=new int[3],captionDrop314=new int[3];
 static boolean captionFresh314(long now,long sampled,boolean locked){return locked?captionFresh313(now,sampled,true):sampled>0&&now>=sampled&&now-sampled<=1500;}
 static boolean captionVerify314(boolean full,boolean moving,int stable,boolean matchingPrior){return full&&!moving&&(stable>=2||matchingPrior);}
 // TEST315: bounded first-frame bridge from locally learned stationary native glyphs.
 private final HashMap<String,Ink> captionBridge315=new HashMap<>();
 private final int[] captionFirst315=new int[3],captionMatch315=new int[3],captionMismatch315=new int[3];
 static boolean captionBridgeAllowed315(boolean locked,float scale,boolean moving,boolean seen,boolean scrolling){return !locked&&Float.isFinite(scale)&&scale>0f&&scale<=1f&&!moving&&!seen&&!scrolling;}
 private Ink firstCaption315(Target t,int role,long now){
  String key=t.maskKey,family=settledFamily283(t.maskId,t.box);
  boolean moving=movingFamilies299.contains(family)||marqueeVelocity280.getOrDefault(key,0f)!=0f||motionStreak298.getOrDefault(key,0)>0;
  if(role<0||!nativeEnabled()||!captionBridgeAllowed315(keyguard.isKeyguardLocked(),service.getResources().getConfiguration().fontScale,moving,liveSeen304.contains(key),scrolling))return null;
  Ink bridge=captionBridge315.get(key);
  if(bridge!=null)return captionFresh314(now,bridge.at,false)?bridge:null;
  if(firstSeen304.containsKey(key))return null;
  firstSeen304.put(key,now);
  Ink learned=settled281.get(settledKey281(t.maskId,t.box));
  if(!usableSettled305(t,learned,now))learned=settled281.get(family);
  if(!usableSettled305(t,learned,now))learned=restoreSettled285(t,family,role);
  if(!usableSettled305(t,learned,now))return null;
  bridge=new Ink(learned.bitmap,now);captionBridge315.put(key,bridge);captionFirst315[role]++;return bridge;
 }
 // TEST316: use the same learned native glyph source as lockscreen, only for affected unlocked layouts.
 private final HashSet<String> captionVeto316=new HashSet<>();
 private final int[] captionFirst316=new int[3],captionScroll316=new int[3],captionMiss316=new int[3],captionVetoCount316=new int[3];
 static boolean captionScope316(boolean locked,boolean inner,boolean wide,int role){return !locked&&(inner||wide)&&role>=0&&role<3;}
 static boolean captionPermit316(float scale,boolean moving,boolean veto,boolean seen,boolean scrolling){return Float.isFinite(scale)&&scale>0f&&scale<=1f&&!moving&&!veto&&(!seen||scrolling);}
 private boolean captionLayout316(int role){return captionScope316(keyguard.isKeyguardLocked(),innerScreen306(),coverLandscape307(),role);}
 private Ink firstCaption316(Target t,int role,long now){
  if(!nativeEnabled()||!captionLayout316(role)||t.maskKey.isEmpty())return null;
  String key=t.maskKey,family=settledFamily283(t.maskId,t.box);
  boolean moving=movingFamilies299.contains(family)||marqueeVelocity280.getOrDefault(key,0f)!=0f||motionStreak298.getOrDefault(key,0)>0;
  boolean seen=liveSeen304.contains(key);
  if(!captionPermit316(service.getResources().getConfiguration().fontScale,moving,captionVeto316.contains(key),seen,scrolling))return null;
  Ink bridge=captionBridge315.get(key);
  if(bridge!=null)return captionFresh314(now,bridge.at,false)?bridge:null;
  Long first=firstSeen304.get(key);
  if(first==null||scrolling){first=now;firstSeen304.put(key,now);}
  if(now<first||now-first>1500)return null;
  Ink learned=settled281.get(settledKey281(t.maskId,t.box));
  if(!usableSettled305(t,learned,now))learned=settled281.get(family);
  if(!usableSettled305(t,learned,now))learned=restoreSettled285(t,family,role);
  if(!usableSettled305(t,learned,now)){if(now==first)captionMiss316[role]++;return null;}
  bridge=new Ink(learned.bitmap,now);captionBridge315.put(key,bridge);captionFirst316[role]++;
  if(scrolling)captionScroll316[role]++;
  return bridge;
 }
 private void verifyCaption314(Target t,Ink current,int role){
  if(role<0||!nativeEnabled())return;
  String key=t.maskKey;Ink prior=verifiedCaptions314.get(key);
  boolean moving=movingFamilies299.contains(settledFamily283(t.maskId,t.box))||marqueeVelocity280.getOrDefault(key,0f)!=0f||motionStreak298.getOrDefault(key,0)>0;
  boolean matching=prior!=null&&captionFresh314(current.at,prior.at,false)&&sameGlyph276(prior.bitmap,current.bitmap);
  boolean full=lockMaskFits288(t,current.bitmap,false);
  Ink bridge=captionBridge315.remove(key);
  if(captionLayout316(role)&&(!full||moving||prior!=null&&!sameGlyph276(prior.bitmap,current.bitmap)||bridge!=null&&!sameGlyph276(bridge.bitmap,current.bitmap))){if(captionVeto316.add(key))captionVetoCount316[role]++;}
  if(bridge!=null){
   boolean match=captionFresh314(current.at,bridge.at,false)&&full&&!moving&&sameGlyph276(bridge.bitmap,current.bitmap);
   if(match){matching=true;captionMatch315[role]++;}else{captionMismatch315[role]++;}
  }
  if(captionVerify314(full,moving,marqueeStable277.getOrDefault(key,0),matching)){
   verifiedCaptions314.put(key,current);if(matching)captionRenew314[role]++;
  }else{if(verifiedCaptions314.remove(key)!=null)captionDrop314[role]++;}
 }
 private String rotationObserved310="";
 private long rotationObservedAt310=0;
 private int rotationDeferred310=0;
 static boolean independentScope310(int role,boolean safe,boolean full,boolean overlap){return role>=0&&role<3&&safe&&full&&!overlap;}
 static float fitScale310(float available,float advance){return available>0&&advance>0?Math.min(1f,available/advance):0f;}
 static boolean rotationStable310(String state,long age){return state!=null&&!state.endsWith(":unknown")&&age>=650;}
 private boolean readyRotation310(Slot slot){
  String current=geometry+"|"+slot.state;long now=SystemClock.uptimeMillis();
  if(!current.equals(rotationObserved310)){rotationObserved310=current;rotationObservedAt310=now;}
  boolean ready=rotationStable310(slot.state,now-rotationObservedAt310);
  if(!ready)rotationDeferred310++;
  return ready;
 }
 private final int[] movingHold309=new int[3],pauseHold309=new int[3],lockMovingWhite309=new int[3];
 // Only these three public SystemUI captions; never infer lockscreen phase.
 static boolean narrowCaption309(float fontScale,int role,int width,int height){return fontScale>1f&&height>0&&width>0&&role>=0&&role<3&&width<height*(role==0?3.45f:role==1?4.05f:4.30f);}
 static boolean motionScope309(float fontScale,int role,boolean unlocked,boolean verifiedFamily){return fontScale>1f&&role>=0&&role<3&&unlocked&&verifiedFamily;}
 static long motionHold309(long original,int stable,int streak,float velocity){if(velocity==0f)return stable>=2?Math.max(original,850L):original;if(streak<2||!Float.isFinite(velocity))return original;return Math.max(original,Math.min(1050L,(long)(32f/Math.abs(velocity))));}
 static float motionOpacity309(long age,long ttl,float velocity){if(age<0||age>=ttl)return 0f;float time=Math.min(1f,(ttl-age)/40f),distance=Math.abs(velocity)*age;return Math.min(time,velocity==0f?1f:Math.max(0f,Math.min(1f,(32f-distance)/2f)));}
 private boolean movingLayout309(Rect screen,String role,Rect box){return movingLayout273(screen)||narrowCaption309(service.getResources().getConfiguration().fontScale,movingIndex274(role),box.width(),box.height());}
 private boolean verifiedMotion309(Target t){return t.marquee&&t.livePixels275&&t.maskId.startsWith("marquee275:")&&motionScope309(service.getResources().getConfiguration().fontScale,movingIndex274(t.maskId.substring("marquee275:".length())),nativeEnabled(),movingFamilies299.contains(settledFamily283(t.maskId,t.box)));}
 private boolean smoothMotion309(Target t){return verifiedMotion309(t)&&(motionStreak298.getOrDefault(t.maskKey,0)>=2||marqueeStable277.getOrDefault(t.maskKey,0)>=2);}
 private long captionTtl309(Target t,Ink ink){long ttl=captionTtl308(t,ink);return ink!=null&&smoothMotion309(t)?motionHold309(ttl,marqueeStable277.getOrDefault(t.maskKey,0),motionStreak298.getOrDefault(t.maskKey,0),marqueeVelocity280.getOrDefault(t.maskKey,0f)):ttl;}
 static boolean scope308(boolean inner,boolean wide,int role){return role>=0&&role<3&&(inner||wide&&role!=0);}
 static long stableHold308(long original,boolean scope,boolean complete,boolean stationary,boolean moving){return scope&&complete&&stationary&&!moving?Math.max(original,1500L):original;}
 static boolean bridge308(long now,long first,long learned){return now>=first&&now-first<1500&&cacheFresh304(now,learned);}
 static long learnTime308(boolean scope){return scope?2000L:6000L;}
 private boolean captionScope308(int role){return nativeEnabled()&&scope308(innerScreen306(),coverLandscape307(),role);}
 private long captionTtl308(Target t,Ink ink){
  long ttl=marqueeTtl280(t.maskKey);int role=movingIndex274(t.maskId.substring("marquee275:".length()));
  if(ink==null||!captionScope308(role)||movingFamilies299.contains(settledFamily283(t.maskId,t.box))||marqueeVelocity280.getOrDefault(t.maskKey,0f)!=0f||motionStreak298.getOrDefault(t.maskKey,0)>0)return ttl;
  boolean stable=marqueeStable277.getOrDefault(t.maskKey,0)>=1;
  if(!stable){Ink learned=settled281.get(settledKey281(t.maskId,t.box));if(!usableSettled305(t,learned,SystemClock.uptimeMillis()))learned=settled281.get(settledFamily283(t.maskId,t.box));if(!usableSettled305(t,learned,SystemClock.uptimeMillis()))learned=coverRecent307.get(settledKey281(t.maskId,t.box));stable=usableSettled305(t,learned,SystemClock.uptimeMillis())&&sameGlyph276(learned.bitmap,ink.bitmap);}
  return stableHold308(ttl,true,lockMaskFits288(t,ink.bitmap,false),stable,false);
 }
 private final int[] coverBridge307=new int[3],coverLearn307=new int[3];
 private final LinkedHashMap<String,Ink> coverRecent307=new LinkedHashMap<>();
 static boolean coverRole307(boolean wide,boolean unlocked,int role){return wide&&unlocked&&(role==1||role==2);}
 static boolean coverLearnAllowed307(int streak,long elapsed,boolean moving,boolean fits){return streak>=2&&elapsed>=2000&&!moving&&fits;}
 static boolean coverRecentFresh307(long now,long at){return now>=at&&now-at<=60000;}
 private boolean coverLandscape307(){return nativeEnabled()&&wideCover273(wm.getCurrentWindowMetrics().getBounds());}
 private boolean coverCaption307(int role){return coverRole307(coverLandscape307(),true,role);}
 private boolean innerScreen306(){Rect r=wm.getCurrentWindowMetrics().getBounds();return Math.min(r.width(),r.height())>=dp(600);}
 static boolean firstScanAllowed306(boolean seen,boolean scrolling,boolean inner){return !seen&&(!scrolling||inner);}
 static long scanGap306(boolean active,boolean scrolling,boolean inner){return active?(scrolling&&inner?80:175):240;}
 private static final long FIRST_BRIDGE305=900;
 private void firstUnlockedMask304(Target t){
  int role=movingIndex274(t.maskId.substring("marquee275:".length()));
  boolean cover=coverCaption307(role),smooth=captionScope308(role);
  if(role<0||!firstScanAllowed306(liveSeen304.contains(t.maskKey),scrolling,innerScreen306()||cover))return;
  long now=SystemClock.uptimeMillis(),first=firstSeen304.computeIfAbsent(t.maskKey,k->now);
  String family=settledFamily283(t.maskId,t.box);
  long bridgeTtl=smooth?1500L:FIRST_BRIDGE305;
  if(movingFamilies299.contains(family)||now-first>=bridgeTtl)return;
  Ink ink=settled281.get(settledKey281(t.maskId,t.box));
  if(!usableSettled305(t,ink,now))ink=settled281.get(family);
  if(cover&&!usableSettled305(t,ink,now)){Ink recent=coverRecent307.get(settledKey281(t.maskId,t.box));if(recent!=null&&coverRecentFresh307(now,recent.at)&&usableSettled305(t,recent,now))ink=recent;}
  if(!usableSettled305(t,ink,now)){
   ink=restoreSettled285(t,family,role);
   if(ink!=null)firstDisk305[role]++;
  }
  if(!usableSettled305(t,ink,now)||!(smooth?bridge308(now,first,ink.at):firstFrame305(now,first,ink.at,false,true))){if(now==first)firstMiss305[role]++;return;}
  t.mask=ink.bitmap;t.maskAt275=first;t.ttl280=bridgeTtl;t.velocity280=0;firstUnlocked304[role]++;if(cover)coverBridge307[role]++;else if(scrolling)scrollBridge306[role]++;
 }
 private boolean usableSettled305(Target t,Ink ink,long now){
  return ink!=null&&cacheFresh304(now,ink.at)&&lockMaskFits288(t,ink.bitmap,false);
 }
 private final int[] learned281=new int[3], lockRestored281=new int[3], liveDraw281=new int[3], lockCandidates282=new int[3], lockMiss282=new int[3], edgeAccepted282=new int[3];
 private static final long SETTLE281=6000, LOCK_SETTLE281=750, LOCK_CACHE_AGE281=1800000;
 private static boolean lockReady281(long now,long first,long learned){return now>=first&&now-first>=LOCK_SETTLE281&&now>=learned&&now-learned<=LOCK_CACHE_AGE281;}
 // Only the previously validated torch caption gets a shorter lockscreen wait.
  static boolean torchReady303(long now,long first,long learned){
   return now>=first&&now-first>=250&&now>=learned&&now-learned<=LOCK_CACHE_AGE281;
  }
  // TEST304: only a verified, unexpired stationary mask may bridge the first scan.
 static boolean firstFrame304(long now,long first,long learned,boolean moving,boolean fits){
  return !moving&&fits&&now>=first&&now-first<520&&now>=learned&&now-learned<=LOCK_CACHE_AGE281;
 }
 // Bounded bridge only before any live frame; actual live pixels replace it immediately.
 static boolean firstFrame305(long now,long first,long learned,boolean moving,boolean fits){
  return !moving&&fits&&now>=first&&now-first<FIRST_BRIDGE305&&cacheFresh304(now,learned);
 }
 static boolean cacheFresh304(long now,long learned){return now>=learned&&now-learned<=LOCK_CACHE_AGE281;}
 private static float predicted281(float velocity,long age){return velocity*Math.max(0,Math.min(MOVING_TTL280,age));}
 private String settledKey281(String role,Rect r){return directionKey273()+"|"+service.getResources().getDisplayMetrics().densityDpi+"|"+service.getResources().getConfiguration().fontScale+"|"+service.getResources().getConfiguration().getLocales().toLanguageTags()+"|"+role+"|"+r.width()+"x"+r.height();}
 private String settledFamily283(String role,Rect r){
   Rect d=wm.getCurrentWindowMetrics().getBounds();
   return "family|"+Math.min(d.width(),d.height())+"x"+Math.max(d.width(),d.height())+"|"+appearanceKey291()+"|"+role+"|"+r.width()+"x"+r.height();
  }
  private void clearLock281(){lockSince281.clear();lockSeen281.clear();lockLastSeen284.clear();}
 private void learnSettled281(Target t,Ink ink){
  int i=movingIndex274(t.maskId.substring("marquee275:".length()));if(i<0)return;
  // Never replace a complete stationary sample with an edge-clipped marquee fragment.
  if(movingFamilies299.contains(settledFamily283(t.maskId,t.box))){movingFamilyRejected299[i]++;return;}
  if(!lockMaskFits299(t,ink.bitmap,learnFitReason299)){learnReject292[i]++;return;}
  String key=settledKey281(t.maskId,t.box),family=settledFamily283(t.maskId,t.box);settled281.put(key,ink);settled281.put(family,ink);learned281[i]++;learnedSize285[i]=t.box.width()+"x"+t.box.height()+"/"+direction273();
   saveSettled285(t,ink,family,i);
  while(settled281.size()>72)settled281.remove(settled281.keySet().iterator().next());
 }
 // Persist only settled, opt-in, unlocked allowlisted caption masks; no lockscreen screenshots.
  private void saveSettled285(Target t,Ink ink,String family,int i){
   if(!nativeEnabled()||!t.marquee||!t.livePixels275||i<0||!fixedCaptionComplete279(ink.bitmap,t.box.width(),t.box.height()))return;
   File f=diskFile("settled299|"+family);if(f==null)return;
   long now=System.currentTimeMillis();if(f.isFile()&&now>=f.lastModified()&&now-f.lastModified()<60000)return;
   File dir=f.getParentFile();if(dir==null||!dir.exists()&&!dir.mkdirs())return;
   File tmp=new File(dir,f.getName()+".settled.tmp");
   try{
    boolean ok;try(FileOutputStream out=new FileOutputStream(tmp)){ok=ink.bitmap.compress(Bitmap.CompressFormat.PNG,100,out);}
    if(ok&&tmp.length()<=200000&&tmp.renameTo(f)){diskSettledSaved285[i]++;settledDiskMiss285.remove(family);}
    File[] entries=dir.listFiles((d,name)->name.endsWith(".png"));if(entries!=null&&entries.length>384){Arrays.sort(entries,Comparator.comparingLong(File::lastModified));for(int j=0;j<entries.length-384;j++)entries[j].delete();}
   }catch(IOException|RuntimeException ignored){}finally{tmp.delete();}
  }
  private Ink restoreSettled285(Target t,String family,int i){
   if(i<0||i>=3||!t.marquee||!t.maskId.startsWith("marquee275:")||movingIndex274(t.maskId.substring("marquee275:".length()))!=i||!nativeDisplayEnabled()||movingFamilies299.contains(family)||settledDiskMiss285.contains(family))return null;
   // Same verified, locally learned caption only; no new capture while locked.
   if(keyguard.isKeyguardLocked()? !t.lockCandidate281 : !t.livePixels275||!nativeEnabled())return null;
   File f=diskFile("settled299|"+family);long now=System.currentTimeMillis();
   if(f!=null&&f.isFile()&&f.length()<=200000){
    long age=now-f.lastModified(),uptime=SystemClock.uptimeMillis();
    // Keep the original 30-minute age limit, including after service restart.
    if(age>=0&&age<=LOCK_CACHE_AGE281)try{
     Bitmap b=BitmapFactory.decodeFile(f.getPath());
     if(b!=null){if(lockMaskFits288(t,b,false)){Ink ink=new Ink(b,uptime-age);settled281.put(family,ink);diskSettledRestored285[i]++;return ink;}b.recycle();}
    }catch(RuntimeException ignored){}
   }
   if(settledDiskMiss285.size()>128)settledDiskMiss285.clear();settledDiskMiss285.add(family);return null;
  }
  private void rememberMoving299(Target t,int role){
   if(role<0||!nativeEnabled())return;
   String family=settledFamily283(t.maskId,t.box);
   if(movingFamilies299.size()>=128&&!movingFamilies299.contains(family))movingFamilies299.clear();
   if(movingFamilies299.add(family)){
    settled281.remove(family);settled281.remove(settledKey281(t.maskId,t.box));
    // Same-family exact-direction entries must not be restored once motion was observed.
    settled281.entrySet().removeIf(e->!e.getKey().startsWith("family|")&&e.getKey().endsWith("|"+t.maskId+"|"+t.box.width()+"x"+t.box.height()));
    File file=diskFile("settled299|"+family);if(file!=null)file.delete();
   }
  }
  private void lockedMarquee281(Scan s,String role,Rect r){
  if(!nativeDisplayEnabled()||!keyguard.isKeyguardLocked()||!movingTitle(role)||r.width()<dp(20)||r.width()>dp(150)||r.height()<dp(12)||r.height()>dp(35))return;
  for(Target t:s.targets)if(t.marquee&&Rect.intersects(t.box,r))return;
  // Never capture the lockscreen. Only a previously verified same-layout stationary mask.
  // TEST288: the full-fit guard below rejects potentially clipped or scrolling captions.
  Target t=nativeTarget("marquee275:"+role,r,0,true);t.marquee=true;t.lockCandidate281=true;s.targets.add(t);
 }

 private static final long PANEL_SCAN_GAP276=240, LIVE_SAMPLE_GAP276=1000;
 private long lastPanelCheck276=0;
 private int stableMarquee276=0,movingDeferred276=0;
 // Ephemeral probes only. A moving glyph must agree with the previous sample before drawing.
 private final LinkedHashMap<String,Ink> marqueeProbe276=new LinkedHashMap<>();
 private final HashMap<String,Integer> marqueeStable277=new HashMap<>();
 private int mediaNotice277=0, translatorRecovered277=0;
 private int cardCaption278=0, cardMedia278=0, noticeWithoutMedia278=0;
 private int emptyChecks=0, partialRejected=0, clippedRejected=0, movedRejected=0, diskHits=0, diskWrites=0;private long bundledDraws=0;
 private final HashSet<String> diskMisses=new HashSet<>();
 private final HashMap<String,Bitmap> bundledGlyphs=new HashMap<>();
 private long nextScanAt=0;
 private boolean scrolling=false, panelWasVisible=false;
 private boolean coverPending332=false;
 private long motionUntil335=0;
 private boolean staticCapture335=false;
 private int motionScans335=0,staticCaptureKeep335=0;
 private long motionScanMs335=0,motionPublish335=-1;
 static boolean keepHeader335(boolean bundled,String role,boolean unlocked){return unlocked&&bundled&&("header:edit_button".equals(role)||"header:power_button".equals(role)||"header:settings_button".equals(role));}
 private long coverScrollAt332=-1,coverScanMs332=0,coverPublishMs332=-1;
 private int coverFastScans332=0,coverCached332=0,coverDeadline332=0,coverEmpty332=0;
 static long coverScanGap332(boolean cover,boolean moving,long normal){return cover&&moving?48:normal;}
 static long coverSampleGap332(boolean cover,boolean tracking,boolean live,long normal){return cover&&!tracking&&!live?550:normal;}
  private long fastUntil=0;
 static final String NATIVE=PREFIX+"native_ink";
 private final LinkedHashMap<String,Ink> masks=new LinkedHashMap<>();
 // Verified non-content SystemUI glyph silhouettes only. Never persist screenshots or user content.
 private final LinkedHashMap<String,Ink> tileMasks=new LinkedHashMap<>(96,.75f,true);
 private final HashSet<String> liveMaskKeys=new HashSet<>();
  private final LinkedHashMap<String,Ink> sharedTileInk=new LinkedHashMap<>(64,.75f,true);
  private int sharedHits=0;
 private boolean pixelBusy=false;private long lastPixel=0,pixelMinute=-1;private int pixelRounds=0;private volatile int pixelSerial=0;private long footerMinute=-1,footerLastPixel=0;private int footerRounds=0;
 private String pixelStatus="尚未取樣";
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
 void refresh(){if(closed)return;epoch361++;if(!allowed()){hide();return;}emptyChecks=0;schedule(35);}
 void onScroll(){if(closed||!allowed())return;epoch361++;scrolling=true;scrollRechecks284++;long now332=SystemClock.uptimeMillis();boolean cover332=coverLandscape307();
  gridQuietUntil290=now332+120;
  boolean unlocked335=!keyguard.isKeyguardLocked();
  if(unlocked335){motionUntil335=now332+260;coverPending332=true;coverScrollAt332=now332;coverPublishMs332=-1;motionPublish335=-1;if(layer!=null)layer.invalidate();}
  else if(cover332){coverPending332=true;coverScrollAt332=now332;coverPublishMs332=-1;if(layer!=null)layer.invalidate();}
  else if(layer!=null){layer.targets=Collections.emptyList();layer.invalidate();}
  if(unlocked335&&pixelBusy&&staticCapture335)staticCaptureKeep335++;else{pixelSerial++;pixelBusy=false;}captionBridge315.clear();verifiedCaptions314.clear();marqueeVelocity280.clear();motionStreak298.clear();marqueeStable277.clear();stableSince281.clear();marqueeProbe276.clear();schedule(16);}
 private void schedule(long delay){if(closed)return;long now=SystemClock.uptimeMillis();boolean coverFast=scrolling&&coverLandscape307();long gap=coverScanGap332(coverFast,scrolling,activeMarquee292&&scrolling&&innerScreen306()?scanGap306(true,true,true):activeMarquee292?175:PANEL_SCAN_GAP276);if(now<motionUntil335&&!keyguard.isKeyguardLocked())gap=Math.min(gap,48L);gap=scanGap360(gap,scanLast360,captureLast360);long at=Math.max(Math.max(now+delay,lastPanelCheck276+gap),Math.max(scanResume361,captureResume361));if(coverFast)coverFast307++;else if(gap==80)fastScroll306++;delay=Math.max(0,at-now);if(scheduled&&nextScanAt<=at)return;if(scheduled)h.removeCallbacks(task);scheduled=true;nextScanAt=at;h.postDelayed(task,delay);}
 private String appearanceKey291(){android.content.res.Configuration c=service.getResources().getConfiguration();return service.getResources().getDisplayMetrics().densityDpi+":"+c.fontScale+":"+(Build.VERSION.SDK_INT>=31?c.fontWeightAdjustment:0)+":"+c.getLocales().toLanguageTags();}
 private void refreshAppearance291(){String a=appearanceKey291();if(a.equals(appearance291))return;boolean changed=!appearance291.isEmpty();appearance291=a;if(!changed)return;hide();coverRecent307.clear();tileMasks.clear();sharedTileInk.clear();settled281.clear();diskMisses.clear();settledDiskMiss285.clear();history.clear();historyScores.clear();pixelRounds=0;lastPixel=0;footerRounds=0;footerLastPixel=0;gridQuietUntil290=0;configurationResets291++;}
 void geometryChanged(){refreshAppearance291();String next=geometryKey();int turn=rotation273();if(!next.equals(geometry)||turn!=rotation273){geometry=next;rotation273=turn;rebuilt273++;hide();pixelRounds=0;lastPixel=0;}refresh();}
 private int rotation273(){try{return wm.getDefaultDisplay().getRotation();}catch(RuntimeException e){return -1;}}
 private String direction273(){switch(rotation273()){case 1:return "橫向90°";case 3:return "橫向270°";case 2:return "倒直向";default:return "直向";}}
 private String directionKey273(){return geometry+":r"+rotation273();}
 private static boolean wideCover273(Rect screen){return screen.width()>screen.height()*1.6f;}
 private static boolean movingLayout273(Rect screen){return screen.width()>screen.height()||Math.min(screen.width(),screen.height())/(float)Math.max(screen.width(),screen.height())>=.70f;}
 private String geometryKey(){if(wm==null)return "";try{Rect r=Build.VERSION.SDK_INT>=30?wm.getCurrentWindowMetrics().getBounds():new Rect(0,0,service.getResources().getDisplayMetrics().widthPixels,service.getResources().getDisplayMetrics().heightPixels);return r.toShortString()+":"+service.getResources().getConfiguration().orientation+":"+appearanceKey291();}catch(RuntimeException e){return "";}}
 void hide(){coverPending332=false;coverScrollAt332=-1;motionUntil335=0;staticCapture335=false;clearLock281();activeMarquee292=false;panelWasVisible=false;fastUntil=0;clearInk();h.removeCallbacks(task);scheduled=false;if(layer!=null){layer.targets=Collections.emptyList();try{wm.removeViewImmediate(layer);}catch(RuntimeException ignored){}layer=null;}}
 void close(){closed=true;hide();pixelWorker361.shutdown();tileMasks.clear();sharedTileInk.clear();settled281.clear();attempted361.clear();}
 private boolean allowed(){return !WalletQuiet335.suppress336(service)&&!closed&&prefs.getBoolean(ENABLE,false)&&wm!=null&&power!=null&&power.isInteractive()&&keyguard!=null&&(!keyguard.isKeyguardLocked()||prefs.getBoolean(PREFIX+"lock",false));}
 private int dp(float v){return Math.round(v*service.getResources().getDisplayMetrics().density);}
 private static boolean sys(AccessibilityNodeInfo n){return n!=null&&"com.android.systemui".contentEquals(n.getPackageName()==null?"":n.getPackageName());}
 private static String id(AccessibilityNodeInfo n){
   String raw=n.getViewIdResourceName(),prefix="com.android.systemui:id/";
   if(raw==null||!raw.startsWith(prefix))return "";
   String key=raw.substring(prefix.length());
   // A custom TileService resource ID includes a slash inside its component.
   if(key.startsWith("TileIcon:")&&key.length()<=300)return key;
   int custom=key.indexOf("custom(");
   if(custom>=0&&key.endsWith(")")&&key.length()<=300&&key.substring(custom).matches("custom\\([A-Za-z0-9_.$/]+\\)"))return "TileIcon: "+key.substring(custom);
   if(key.endsWith("Service)")&&key.length()<=300&&key.matches("[A-Za-z0-9_.$/]+\\)"))return "TileIcon: custom("+key;
   return key.substring(key.lastIndexOf('/')+1);
  }
  private static boolean customTile(String id){return id.startsWith("TileIcon:")&&id.contains("custom(");}
  private static boolean preferNativeCard(String id){return fullCard(id)||id.contains("TileIcon: QRScanner")||id.contains("TileIcon: BatteryMode");}
 private static boolean credential(String id,String cls){String s=(id+" "+cls).toLowerCase(Locale.ROOT);return s.contains("bouncer")||s.contains("pin_entry")||s.contains("password_entry")||s.contains("keyguard_security")||s.contains("security_container")||s.contains("lock_pattern")||s.contains("lockpatternview");}
 private static int icon(String id){switch(id){case "edit_button":case "edit":case "qs_edit":case "qs_edit_button":return 1;case "power_button":case "power":case "qs_power_button":case "power_menu_button":return 2;case "settings_button":case "settings":case "qs_settings_button":case "settings_button_container":return 3;default:return 0;}}
 private static boolean privateBranch(String id,String cls){
  String k=id.toLowerCase(Locale.ROOT);
  return PRIVATE_BRANCH.contains(id)||cls.toLowerCase(Locale.ROOT).contains("expandablenotificationrow")||k.contains("expandablenotificationrow")||k.contains("notificationrow")||k.contains("notification_row")||k.contains("notification_content")||k.contains("notification_template")||k.contains("notification_children")||k.contains("media_metadata")||k.contains("media_title")||k.contains("media_artist")||k.equals("remote_input");
 }
 private static boolean footerId(String id){return FOOTER.contains(id)||id.equals("noti_setting")||id.startsWith("noti_setting_")||id.contains("notification_settings")||id.contains("notification_setting")||id.contains("manage_notification")||id.contains("no_notification")||id.contains("empty_shade")||id.contains("clear_all")||id.contains("dismiss_all");}
 private static boolean modeRole271(String id){return id.equals("mode271:模式")||id.equals("mode272:模式");}
 private static boolean secureRole271(String id){return id.equals("grid:TileIcon: SecureFolder");}
 private static boolean movingTitle(String value){return value.equals("Smart View")||value.equals("SmartThings")||value.equals("七彩手電筒");}
 static boolean wideEmptyCandidate274(boolean wide,boolean text,String id,int w,int h,int maxW,int maxH){
  return wide&&text&&Arrays.asList("no_notifications","empty_shade_text","no_notifications_text").contains(id)&&h>0&&h<=maxH&&w>maxW;
 }
 private static boolean emptyNotice(String value){return Arrays.asList("無通知","没有通知","無任何通知","No notifications").contains(value);}
 private static boolean footerRole(String role){return role.startsWith("footer269:")||role.startsWith("footer270-empty:");}
 private static boolean torchStatus(String v){return Arrays.asList("已關閉","已開啟").contains(v);}
 private static boolean footerText(String value){return Arrays.asList("無通知","没有通知","無任何通知","No notifications","通知設定","通知設置","通知设置","Notification settings","清除","全部清除","Clear","Clear all").contains(value);}
 private static boolean known(String value){return LOCKED_LABELS.contains(value)||footerText(value)||movingTitle(value)||Arrays.asList("Wi-Fi","WiFi","螢幕投放","屏幕镜像","裝置控制","设备控制","蓝牙","播放音乐","附近设备","模式与日常程序","自動同步","掃描 QR 碼","掃描QR碼","螢幕錄影","螢幕截圖","安全資料夾","快速分享","Quick Share","Screen recorder","Screenshot","Auto sync","Secure Folder","Do not disturb","Extra dim","額外調暗","護眼模式","Eye comfort shield","深色模式","Dark mode","無線電力分享","Wireless power sharing").contains(value);}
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
 private static final class Ink{
  final Bitmap bitmap;final long at; int gridCheck359=0;
  Ink(Bitmap b){this(b,SystemClock.uptimeMillis());}
  Ink(Bitmap b,long timestamp){bitmap=b;at=timestamp;}
 }
 private static final class Target{
  final String text;final Rect box;final RectF[] chars;final int icon;final boolean notice;
  String maskId="",maskKey="",tileKey="";final long observedAt=SystemClock.uptimeMillis();boolean maskOnly=false,virtual=false,marquee=false,bundled=false;int clipTop=Integer.MIN_VALUE,clipBottom=Integer.MAX_VALUE;boolean livePixels275=false,lockCandidate281=false,motionDraw309=false,independent310=false;long maskAt275=0;long ttl280=MARQUEE_TTL275;float velocity280=0;Bitmap mask;
  Target(String t,Rect b,RectF[] c,int i,boolean n){text=t;box=new Rect(b);chars=c;icon=i;notice=n;}
 }
 private static final class Slot{
  final String id,caption,state;final Rect bounds;
  Slot(String i,String c,Rect b){this(i,c,b,"");}
  Slot(String i,String c,Rect b,String st){id=i;caption=c;bounds=new Rect(b);state=st;}
 }
 private static final class Scan{
  final ArrayList<Slot> labelSlots=new ArrayList<>(),tileIcons=new ArrayList<>(),auxAnchors=new ArrayList<>(),gridLabels=new ArrayList<>();
  final ArrayList<Rect> privateBounds=new ArrayList<>();
  final java.util.IdentityHashMap<Slot,Slot> owners359=new java.util.IdentityHashMap<>();
  final ArrayList<Slot> fixedSlots363=new ArrayList<>();
  int tileCount359,lastFixedIndex359;Slot lastFixed359;
   final ArrayList<Target> targets=new ArrayList<>();final LinkedHashSet<String> ids=new LinkedHashSet<>();
  final LinkedHashSet<String> decisions=new LinkedHashSet<>();
  int headerBottom=0,panelTop275=0,panelBottom275=0,customLabels=0,customIcons=0;
  boolean quick,notice,credential,movingPending274;int visited,skipped,candidates,iconCandidates,fallback,visible,filtered,virtualLabels;
 }
 private static String tileCaption(String id,boolean secondary){
  if(secondary){if(id.equals("TileIcon: AllShareCast"))return "螢幕鏡射";if(id.equals("TileIcon: SmartThings")||id.equals("TileIcon: DeviceControl"))return "裝置操控";return "";}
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
 private static String cardHint(CharSequence raw){
  if(raw==null)return "";String v=raw.toString().trim();
  if(Arrays.asList("七彩手電筒","七彩手電筒，已關閉","七彩手電筒, 已關閉","七彩手電筒 已關閉","七彩手電筒，已開啟","七彩手電筒, 已開啟","七彩手電筒 已開啟").contains(v))return "七彩手電筒";
  if(Arrays.asList("Smart View","Smart View 螢幕鏡射","Smart View, 螢幕鏡射","Smart View，螢幕鏡射","Smart View, Screen mirroring").contains(v))return "Smart View";
  if(Arrays.asList("附近裝置","附近設備","Nearby devices","Nearby Devices").contains(v))return "附近裝置";
  if(Arrays.asList("SmartThings","SmartThings 裝置操控","SmartThings，裝置操控","SmartThings, 裝置操控","SmartThings, Device control","裝置操控","Device control").contains(v))return "SmartThings";
  return "";
 }
 private String torchSubtitle(AccessibilityNodeInfo n,Rect label){
  AccessibilityNodeInfo p=n.getParent();
  for(int d=0;d<4&&p!=null;d++){
   AccessibilityNodeInfo next=null;
   try{if(!sys(p)||privateBranch(id(p),String.valueOf(p.getClassName())))return "";
    Rect b=new Rect();p.getBoundsInScreen(b);if(!b.contains(label)||b.width()>dp(110)||b.height()>dp(150))return "";
    if(cardChildHint(p,0).equals("七彩手電筒")){
     CharSequence raw=n.getText(),desc=n.getContentDescription(),pd=p.getContentDescription();
     for(CharSequence c:new CharSequence[]{raw,desc,pd})if(c!=null){String v=c.toString().trim();if(torchStatus(v))return v;
      for(String state:Arrays.asList("已關閉","已開啟"))if(v.equals("七彩手電筒，"+state)||v.equals("七彩手電筒, "+state)||v.equals("七彩手電筒 "+state))return state;
     }
    }
    next=p.getParent();
   }finally{p.recycle();}p=next;
  }if(p!=null)p.recycle();return "";
 }
 // Reuse a fixed semantic ancestor hint only within the current node's scan.
 private AccessibilityNodeInfo captionNode362;
 private Rect captionRect362;
 private String captionHint362;
 private long captionReuse362;
 private String parentCaption(AccessibilityNodeInfo n,Rect label,boolean secondary){
  String hint;
  if(captionNode362==n&&captionRect362!=null&&captionRect362.equals(label)&&captionHint362!=null){hint=captionHint362;captionReuse362++;}
  else{hint=parentCaptionRaw362(n,label);captionNode362=n;captionRect362=new Rect(label);captionHint362=hint;}
  return secondary?(hint.equals("SmartThings")?"裝置操控":hint.equals("Smart View")?"螢幕鏡射":""):hint;
 }
 private void clearCaption362(){captionNode362=null;captionRect362=null;captionHint362=null;}
 private String parentCaptionRaw362(AccessibilityNodeInfo n,Rect label){
  AccessibilityNodeInfo p=n.getParent();
  for(int depth=0;depth<4&&p!=null;depth++){
   AccessibilityNodeInfo next=null;
   try{
    if(!sys(p)||privateBranch(id(p),String.valueOf(p.getClassName())))return "";
    Rect b=new Rect();p.getBoundsInScreen(b);
    if(!b.contains(label)||b.width()>dp(420)||b.height()>dp(150))return "";
    String pid=id(p),hint="";
    if(pid.equals("TileIcon: AllShareCast")||pid.equals("smart_view_text")||pid.equals("smart_view_label"))hint="Smart View";
    else if(pid.toLowerCase(Locale.ROOT).contains("nearby"))hint="附近裝置";
    else if(pid.toLowerCase(Locale.ROOT).contains("smartthings")||pid.toLowerCase(Locale.ROOT).contains("device_control"))hint="SmartThings";
    if(hint.isEmpty())hint=cardHint(p.getContentDescription());
    if(hint.isEmpty())hint=cardChildHint(p,0);
    if(!hint.isEmpty())return hint;
    next=p.getParent();
   }finally{p.recycle();}
   p=next;
  }
  if(p!=null)p.recycle();return "";
 }
 // Inspect only explicit SystemUI control IDs / exact known card descriptions, never notification or media content.
 private String cardChildHint(AccessibilityNodeInfo p,int depth){
  if(depth>2||!sys(p)||privateBranch(id(p),String.valueOf(p.getClassName())))return "";
  String key=id(p).toLowerCase(Locale.ROOT);
  if(key.contains("tw.rainbow.crystaltorch"))return "七彩手電筒";
  if(key.equals("tileicon: allsharecast")||key.equals("smart_view_text")||key.equals("smart_view_label"))return "Smart View";
  if(key.contains("nearby"))return "附近裝置";
  if(key.contains("smartthings")||key.contains("device_control")||key.contains("devicecontrol"))return "SmartThings";
  String hint=cardHint(p.getContentDescription());if(!hint.isEmpty())return hint;
  int count=Math.min(p.getChildCount(),16);
  for(int i=0;i<count;i++){AccessibilityNodeInfo c=p.getChild(i);if(c!=null)try{hint=cardChildHint(c,depth+1);if(!hint.isEmpty())return hint;}finally{c.recycle();}}
  return "";
 }
 // Confirm generic card icon and label live in one compact control, not just the same row.
 private boolean relatedCardPart(AccessibilityNodeInfo n,Rect anchor,boolean needIcon,int depth){
  if(depth>3||!sys(n)||privateBranch(id(n),String.valueOf(n.getClassName())))return false;
  String key=id(n);Rect r=new Rect();n.getBoundsInScreen(r);
  boolean kind=needIcon?(key.equals("icon")||key.startsWith("TileIcon:")):(key.equals("tile_label")||key.equals("qs_tile_label"));
  int gap=needIcon?anchor.left-r.right:r.left-anchor.right;
  if(kind&&n.isVisibleToUser()&&gap>=-dp(3)&&gap<=dp(40)&&Math.abs(anchor.centerY()-r.centerY())<=dp(30)&&r.width()>=dp(8)&&r.height()>=dp(10)&&r.width()<=dp(155)&&r.height()<=dp(65))return true;
  for(int i=0;i<Math.min(n.getChildCount(),16);i++){AccessibilityNodeInfo c=n.getChild(i);if(c!=null)try{if(relatedCardPart(c,anchor,needIcon,depth+1))return true;}finally{c.recycle();}}
  return false;
 }
 private boolean compactCardPart(AccessibilityNodeInfo n,Rect anchor,boolean needIcon){
  AccessibilityNodeInfo p=n.getParent();
  for(int d=0;d<4&&p!=null;d++){
   AccessibilityNodeInfo next=null;
   try{
    Rect b=new Rect();p.getBoundsInScreen(b);
    if(!sys(p)||privateBranch(id(p),String.valueOf(p.getClassName()))||!b.contains(anchor)||b.width()>dp(245)||b.height()>dp(115))return false;
    if(relatedCardPart(p,anchor,needIcon,0))return true;
    next=p.getParent();
   }finally{p.recycle();}
   p=next;
  }
  if(p!=null)p.recycle();return false;
 }
 private boolean nativeDisplayEnabled(){return Build.VERSION.SDK_INT>=34&&prefs.getBoolean(NATIVE,false)&&allowed();}
 private boolean nativeEnabled(){return nativeDisplayEnabled()&&!keyguard.isKeyguardLocked();}
 private String tileCacheKey(Slot slot,Rect b){
  // A generic icon has no stable semantic identity; keep it position-specific.
  String state=fixedShape(slot.id)?"fixed-shape":slot.state;if(slot.id.equals("TileIcon: RotationLock"))state="v310:"+state;
  return directionKey273()+"|"+service.getResources().getDisplayMetrics().densityDpi+"|"+slot.id+"|"+state+"|"+b.width()+"x"+b.height()+(slot.id.startsWith("TileIcon:")?"":"|"+b.toShortString());
 }
 // Alpha-only silhouettes reconstructed from fixed SystemUI control samples, not screen images.
 private static String bundledData(String role){
  switch(role){
   case "edit":return "eNpjYBh4wFg5GUNM8/2fADQhgfn//19FVxfz//9fVIWMASz3///fhCIm+UwAqPA5shDT+n+JLOf/f0cWkwKp8fl/Bdk0oKX/EpnPFSCb9h8IvguYCSApWw8S+1+IbJoEWOj/UwYMZf8LMJV9R7MUBBLQLQVZi18ZB6YyBtv/mI7Lx1TGsB7DbQxM50FCP1ACExS8//+hmMbA/h7NC0DA9e///98JqGK2//+sakKLQqtTLQLo0cpkwDA4AACz24tz";
   case "power":return "eNpjYBhgILFTAEPM/38CqgCzAlCsgEEYWaxnMVCskXnOZISQ5v+fDPH/G9n//zaACTHO//8dqK6Q7f3/w3Ar//2fCDKPse7/bwWoWOz/lwJgO4AKJ0C1rv+/gAEsxtD//jJEjPX+H6DRdiD3af//ARFjf/8d7OZGoPT7XxDfSP0/AvMH0/6/ENfY/N8EJDleg6yc/w/iQ9//DXDX1/8LgIotRBJLQNILAf1QMZ3/m+Fi8/8GQO19Cg+z878FoO77BQtidpibmc5DDWEQiPt/BWbw/yuMYI8zn4c7Qfv/X4hCn/9/YIHKfP/9CwcgHX4erpWBIeb//5tlqZ33/0F9AQIs6/////8OiI8ixZvk+f8gcNIAOTI99/3//++kA2qss5WXlykMcPIEAJ5biIw=";
   case "settings":return "eNpjYKAfYHQvL0EXY7337q0DmpjE////G9HEtIFim9DE/IBiT5DNryx13w8U++0cPl0BKsb2/t/9/yBw5/3/AqiYzr//cAA1k7EfIfT/B0SMGazx3933IOovxEAWsNhSo2iwGMThjPMhesD0TwGIZi0gewOQlgHSG2HuW///XwKQZn///7cAzNH5//+BjGF9//8bA5JYANjtCDGgxf8aIHr/wsLLF2j2JZB/gPRViBAT2P8ODMzngfQfiEJWsJvvzNyL5Gam80j+hTkmFkkMah4DJ5LYRKgY8/4T6aBA+be8+7UBzIGmBgygMPwhwByMHEd6QLHLaPEmBRRbiCbGDhRLQBNjnjl7pwLDwAIAJBXZtw==";
   case "nearby":return "eNpjYBhgEL0ZQ8j8/x8BVBGm2v///xuYoYjl/f/9/rfAfWTtnP+vG1g2MdT/S0CIrf+pAKJYzn+DC3H8L4AwpP47wMT8v8M1XISxzm9gYGBUUgK6RRYmy/LPgIHB9t27ywwM7P+gjuT6DdL1//8PoOr7UJtlQbbt////J0hqAURM/xNEHUis/iBU7CJCnT/UYnskMf2HEDG5gwi9MHVMCgh1MPMYGDHtZVpXANOr9R/qPq7/QAf63r13mIFhPkyM5x/IB4pCQG+dfw/Vy/7/Fyw06v8HQFlZsPBjYJuKEc47UOLjhiIDg8j+f8jxlvv/z4rZ7/8fQRZjrAHG7//jqJHOaD5zZvJAJ08AZ3J8RQ==";
   case "device":return "eNpjYBgiwGMahhD7//8L0MXkvsd+RRfzv8D2A11M77H0d3Qxzn/3L6IIuBswMM7/Y8DAlCoAE5L+/0uAgfsjA0P9/yswsf6T9wsYfL8JMP+f/Rem8LyB/wHO//8Psf9gOO+AEPu1/mXNn3lAMQOoWP3N++//OTCe//9/9R+YeVL/f6oDOfWL8v4fhrvFxIARaHh/ApOzALITzzeKvDdA80f+3/O/UEUYndff+/vPWQFZLPb/HyXF+f9fIAkx/T/3G6j9z/8ChBjHLyagBfsL4g8gBdR3hvsGQD/IIwUX679KoPvmH9uPHCXz/z9hYJD5/xfZYtbpQB5jRuHQSHYAv7hlUQ==";
   case "mode":return "eNpjYKAREGQQQBMRrn3E/LYFRVT8/P/HzO//b0USYrn3Hyz2fxFCLP8/VOyvAUyI7T9M7P9TmJg/QuwfVCHjfYTY/4sQMc7/SGI/IGJ2yGL/FMBi/Uhif6eC3c14HiG20xGilfk/VOz/3xYgF6yXFSZ2S5GBQajmCkiMHSoGYpvv+/8NSewr0ORqoEuRxf4Eme0F0d+QzPv/F+y+/1+Q7IWBTyAxpvvvkcU+gh24HkVsA1isHkWvA1hMFlnoDySeWJHFvkLDeT+S2ASomDRC6Dcsipnvw8UOweNSCib0UwERwbVQ7wUgJQSmOWB3NKKkIUb3WaenOTLQDwAAv9A5aA==";
   case "qr":return "eNpjEGAQFBQUYBQEAwYmAUEhJQYwYBQUAFECIJagEJBUNjZWgEgJubgoMgkwMjCwds6cWQgRE585szMBpC171e7VjRAxyd2rdm8FKmNetTw0zAAiJpKa1rULaA7r7gAGGADawb4aqJl9lwEDEmDdg09MxImBUYHBxAkm9tqAge3ObYfoTWxnzjgwsJ4pYGBgu63AEHtz7UKfg9Y35x5mYNoLtJIxmIFhboPkM5GAvAlcLxgYXKEGr0vg/MbAkF/A+QNhWe6R+Cs6h/ye+n5FiEn//9dg95Dz/9+FCDHGrmkMdpcYu1YIIDuVUdB6IwMK0N7Mc6ZRawsjspj+F/7/C3i/oqiTLGBJTc1sCw1TQBJUDWSI/8T1/78DUmDc/21gtcRj1Sokdf5/729k1H4KjEsEWD9J9zuDDKod9xO4vkstc181Cxq8zG0CDP1b/J7afwHaEcDAWAk0k/O/AoPs//8TNCaxzpxpwMD6v4GBgeOvAgPz/hcwn7K8B4Yzxz+gYiG4I1hBYpx/UePtPVhvALIY+z+gOvb/h5HDzPcf0H9M7//s3lUATVerVr3/DbJN5////5cgYrpAJjhoGWfvXtMAEZPYveeEAAPVAQBIrZVP";
   case "battery":return "eNpjYIACQUFBISUIgAmB2IKoYkKVM2fODEIVYwMKzWxiFAQyGeFiK1etWjURaCpQTBAsImzsARRatcTZkAEmxjR71+pVq3fv3n17lwMDWC0DA/tuKNhzZhHMHRyr4YLHYGKSuzHFpM7AAYbY2bt3r8HEpO9ABZHF7t69e/be3bv3kMS4gUL/dqSmhmW/fQ4Xe3v33WEQg/P/d5iYzLt3fwRADC6EmOz//48ZMMUasIg5MDAXoIspMMR9QrEDKGbA/n8C0DIUscD5P4AMOxSx0/8TgIx8FLH/V0Chfh5Z7B84jKT+IYn9TWJ0EWAQWf8fSey3Us3/HR37/yOL/b/77/1/MEC24+5/TLH/5IrxIsS+wcS4EGIXYWIM62BCfw3gYmwd5RBQwEApAAD1owP4";
   case "smartview":return "eNpjYKAcmIamhaCKMHW/////3wkDZKG+/2DwSwEhFvv/347S0Kr7/5/DhTj+/y0C0Wr3/989CBWb/38ihCH+/v8vAaiybzAd9e//QeyJ/xcAE4v//x8sxnQProxBFqqX8/8CuBjz7EYwzfdPAcNX9T9ApNQRqPPBrtr/GUTaQ93D/RtIMJ4HO9Pu/x+w7Vz/HIDGvm+AiEF8y/4/gYGB5X8BVOz/NaA7WNHEQCw2dLEAmNh7uBjIOWAxpvsLoGLPBcABArL+/CeI2C+w77nBAdMPdp/93wSwm/X+gEgWsHc5FyL7lIFBACm27oNNYpC60wAX4/w/AUz3//+CCKS/YE2M5///gAmx/v8Kphn3//8NM7HuPdSY/P//t0BYVv9/wTTMfP9/qyHQTs/3UBtAwPr//z9l6euAoYUUJzmQNHQDJba8z77//3arAGrsCbm6GFIhaTMAAP36pVE=";
   default:return null;
  }
 }
 private Bitmap bundledGlyph(String role){
  Bitmap b=bundledGlyphs.get(role);if(b!=null)return b;
  String encoded=bundledData(role);if(encoded==null)return null;
  try{
   byte[] compressed=android.util.Base64.decode(encoded,android.util.Base64.DEFAULT);
   byte[] packed=new byte[800];int n=0;
   try(java.util.zip.InflaterInputStream in=new java.util.zip.InflaterInputStream(new ByteArrayInputStream(compressed))){
    while(n<packed.length){int k=in.read(packed,n,packed.length-n);if(k<0)break;n+=k;}
    if(n!=packed.length||in.read()!=-1)return null;
   }
   int[] out=new int[1600];for(int i=0;i<800;i++){int v=packed[i]&255;out[i*2]=(((v>>4)*17)<<24)|0xffffff;out[i*2+1]=(((v&15)*17)<<24)|0xffffff;}
   b=Bitmap.createBitmap(out,40,40,Bitmap.Config.ARGB_8888);bundledGlyphs.put(role,b);return b;
  }catch(IOException|RuntimeException ex){return null;}
 }
 private boolean useBundled(Target t,String role){
  Rect screen=wm.getCurrentWindowMetrics().getBounds();int w=Math.min(screen.width(),screen.height()),h=Math.max(screen.width(),screen.height());
  if(service.getResources().getDisplayMetrics().densityDpi!=420||!((w==1080&&h==2520)||(w==2256&&h==2504)))return false;
  int expected=role.equals("edit")||role.equals("power")||role.equals("settings")?62:role.equals("nearby")||role.equals("device")?116:role.equals("mode")||role.equals("smartview")?92:80;
  if(Math.abs(t.box.width()-expected)>5||Math.abs(t.box.height()-expected)>5)return false;
  Bitmap b=bundledGlyph(role);if(b==null)return false;t.mask=b;t.bundled=true;return true;
 }
 private static final Set<String> FIXED_ICONS=new HashSet<>(Arrays.asList("Wifi","Bluetooth","ScreenCapture","ScreenRecorder","AirplaneMode","MobileData","Flashlight","QRScanner","Hotspot","BatteryMode","RotationLock","Location","Translator","SecureFolder","Nfc","ShareLive","MultiControl","UiModeNight","SoundMode","AllShareCast","LifestyleMode","Aux_Brightness","Aux_Volume","Aux_PlayMusicNote","Aux_MediaOutput","Aux_NearbyDevices","Aux_DeviceControl"));
 private static final Set<String> FIXED_GRID=new HashSet<>(Arrays.asList("ScreenCapture","ScreenRecorder","AirplaneMode","MobileData","Flashlight","QRScanner","Hotspot","BatteryMode","Location","Translator","SecureFolder","Nfc","MultiControl"));
 private static final Set<String> STATIC_GRID_270=new HashSet<>(Arrays.asList("ScreenCapture","AirplaneMode","QRScanner","Location","Translator","SecureFolder","Nfc","MultiControl","WindowsLink","custom(com.openai.chatgpt/com.openai.feature.voice.impl.quicktile.QuickTileService)","custom(com.samsung.android.voc/.diagnosis.service.DiagnosticsTileService)"));
 private static boolean staticGrid270(String id){return id.startsWith("grid:TileIcon: ")&&STATIC_GRID_270.contains(id.substring(15));}
 private static boolean diskGrid270(String id){return staticGrid270(id)||id.equals("grid:TileIcon: DesktopMode")||id.equals("grid:TileIcon: RotationLock")||id.equals("grid:TileIcon: ShareLive")||id.equals("grid:TileIcon: Flashlight")||id.equals("grid:TileIcon: custom(tw.rainbow.crystaltorch/.RainbowTorchTileService)");}
 private static boolean fixedShape(String id){return Arrays.asList("TileIcon: BatteryMode","TileIcon: AllShareCast","TileIcon: LifestyleMode","TileIcon: Aux_NearbyDevices","TileIcon: Aux_DeviceControl").contains(id);}
 private static boolean fullCard(String id){return id.contains("AllShareCast")||id.contains("LifestyleMode")||id.contains("Aux_NearbyDevices")||id.contains("Aux_DeviceControl");}
 private boolean diskSafe(Target t){
  if(t.tileKey.isEmpty()||t.marquee)return false;
   if(t.notice)return footerRole(t.maskId)&&footerText(t.text);
  String id=t.maskId;
  if(id.startsWith("header:"))return headerIcon(id.substring(7));
  if(id.startsWith("media274:")||id.equals("media275:Previous")||id.equals("media275:Play")||id.equals("media275:Next"))return true; // Created only for verified fixed action roles.
  if(id.startsWith("tile:TileIcon: ")){String role=id.substring(15);int colon=role.indexOf(':');if(colon>=0)role=role.substring(0,colon);return FIXED_ICONS.contains(role);}
  if(id.startsWith("grid:TileIcon: "))return diskGrid270(id)||FIXED_GRID.contains(id.substring(15));
  if(id.startsWith("torch-status270:"))return torchStatus(t.text);
  if(id.startsWith("card-sub279:"))return fixedSubtitle278(id.substring("card-sub279:".length()));
  if(id.startsWith("idle-caption279:"))return idleCaption279(id.substring("idle-caption279:".length()));
  if(modeRole271(id)||id.equals("mode272:模式"))return t.text.equals("模式");
  return Arrays.asList("label:WiFi","label:藍牙","label:Smart View","label:SmartThings","label:模式","label:附近裝置","label:裝置操控","label:螢幕鏡射","label:sec_play_last_song_text:播放音樂","label:sec_play_last_song_text:Play music").contains(id);
 }
 private File diskFolder(){return new File(service.getNoBackupFilesDir(),"panel-glyphs-263");}
 private File diskFile(String key){
  try{
   String spec=Build.FINGERPRINT+"|"+service.getResources().getConfiguration().getLocales().toLanguageTags()+"|"+service.getResources().getConfiguration().fontScale+"|"+key;
   byte[] hash=MessageDigest.getInstance("SHA-256").digest(spec.getBytes(java.nio.charset.StandardCharsets.UTF_8));
   StringBuilder hex=new StringBuilder();for(byte b:hash)hex.append(String.format(Locale.ROOT,"%02x",b&255));
   return new File(diskFolder(),hex+".png");
  }catch(Exception ex){return null;}
 }
 private boolean fullCardMask(String id,Bitmap b){
  if(!fullCard(id))return true;
  int[] a=maskCoverage(b);int w=b.getWidth(),h=b.getHeight();
  if(a[0]<24||a[7]-a[5]<w*.43f||a[8]-a[6]<h*.43f)return false;
  if(Math.min(a[1],a[2])<Math.max(8,Math.max(a[1],a[2])*.30f)||Math.min(a[3],a[4])<Math.max(8,Math.max(a[3],a[4])*.30f))return false;
  return a[5]<w*.40f&&a[7]>w*.60f&&a[6]<h*.40f&&a[8]>h*.60f;
 }
 private String sharedKey(Target t,int w,int h){
   if(t.notice||t.marquee||t.tileKey.isEmpty())return "";
   String role=t.maskId;
   // Share only identified icon shapes at the same density and state.
   if(t.icon==4&&role.startsWith("tile:TileIcon: ")&&!role.contains("Aux_")&&!role.contains("RotationLock"))
    return "icon|"+service.getResources().getDisplayMetrics().densityDpi+"|"+role+"|"+w+"x"+h;
   // Fixed text can be reused only with identical dimensions and semantic state.
   if(t.icon==0&&role.startsWith("grid:TileIcon: ")&&FIXED_GRID.contains(role.substring(15))){
    int split=t.tileKey.indexOf("|grid:");
    if(split>=0)return "text|"+appearanceKey291()+t.tileKey.substring(split);
   }
   return "";
  }
  private void rememberShared(Target t,Ink ink){
   String key=sharedKey(t,ink.bitmap.getWidth(),ink.bitmap.getHeight());
   if(key.isEmpty())return;
   sharedTileInk.put(key,ink);
   while(sharedTileInk.size()>160)sharedTileInk.remove(sharedTileInk.keySet().iterator().next());
  }
  private Ink compatibleShared(Target t){
   int w=t.box.width(),h=t.box.height();
   String key=sharedKey(t,w,h);
   if(key.isEmpty())return null;
   Ink exact=sharedTileInk.get(key);if(exact!=null){sharedHits++;return exact;}
   if(t.icon!=4)return null;
   for(int dw=-1;dw<=1;dw++)for(int dh=-1;dh<=1;dh++){
    if(dw==0&&dh==0)continue;
    Ink candidate=sharedTileInk.get(sharedKey(t,w+dw,h+dh));
    if(candidate!=null&&fullCardMask(t.maskId,candidate.bitmap)){
     Bitmap scaled=Bitmap.createScaledBitmap(candidate.bitmap,w,h,true);
     Ink result=new Ink(scaled);sharedHits++;return result;
    }
   }
   return null;
  }
  private Ink directionInk273(Target t){
  if(t.tileKey.isEmpty()||t.marquee||t.notice||!diskSafe(t))return null;
  String role=t.maskId;
  // Only a named fixed glyph/label with identical dimensions and semantic state.
  boolean safe=t.icon==4&&role.startsWith("tile:TileIcon: ")&&!role.contains("Aux_")&&!role.contains("RotationLock")||
    t.icon==0&&(staticGrid270(role)||FIXED_GRID.contains(role.startsWith("grid:TileIcon: ")?role.substring(15):"")||modeRole271(role)||role.equals("label:WiFi")||role.equals("label:藍牙")||role.equals("label:附近裝置")||role.equals("label:裝置操控")||role.equals("label:螢幕鏡射"));
  if(!safe)return null;
  String prefix=directionKey273()+"|";if(!t.tileKey.startsWith(prefix))return null;
  String suffix=t.tileKey.substring(prefix.length());
  Rect scr=wm.getCurrentWindowMetrics().getBounds();int w=scr.width(),h=scr.height();
  // Same physical display, same dimensions of the actual glyph. Never reuse screen coordinates.
  String swapped=new Rect(scr.left,scr.top,scr.left+h,scr.top+w).toShortString()+":"+(w>h?1:2)+":"+appearanceKey291();
  for(String base:Arrays.asList(geometry,swapped))for(String rot:Arrays.asList("",":r0",":r1",":r2",":r3")){
   String old=base+rot+"|"+suffix;if(old.equals(t.tileKey))continue;
   Ink v=tileMasks.get(old);
   if(v==null&&!diskMisses.contains(old)){
    File file=diskFile(old);if(file!=null&&file.isFile()&&file.length()<=200000)try{Bitmap b=BitmapFactory.decodeFile(file.getPath());if(b!=null){if(b.getWidth()==t.box.width()&&b.getHeight()==t.box.height()&&(t.icon==0||fullCardMask(role,b))&&(!modeRole271(role)||modeMask272(b,t.box.width(),t.box.height())))v=new Ink(b);else b.recycle();}}catch(RuntimeException ignored){}
    if(v==null){if(diskMisses.size()>2048)diskMisses.clear();diskMisses.add(old);}
   }
   if(v!=null&&v.bitmap.getWidth()==t.box.width()&&v.bitmap.getHeight()==t.box.height()&&(t.icon==0||fullCardMask(role,v.bitmap))&&(!modeRole271(role)||modeMask272(v.bitmap,t.box.width(),t.box.height()))){directionHits273++;return v;}
  }
  return null;
 }
 private static boolean gridRole290(String role){return role.startsWith("grid:TileIcon: ");}
 private static boolean gridShape290(int[] a,int w,int h){
  if(w<12||h<12||a[0]<Math.max(12,w*h/100)||a[0]>w*h*.48f)return false;
  return a[7]-a[5]+1>=w*.12f&&a[8]-a[6]+1>=h*.35f&&a[6]>=2&&a[8]<h-2&&Math.abs((a[5]+a[7])*.5f-w*.5f)<=w*.24f&&Math.abs((a[6]+a[8])*.5f-h*.5f)<=h*.24f;
 }
 private static boolean gridMask290(Bitmap b){return b!=null&&gridShape290(maskCoverage(b),b.getWidth(),b.getHeight());}
 private boolean verifiedGrid359(Ink ink){
  // The native alpha bitmap is immutable for the lifetime of this Ink.
  if(ink.gridCheck359==0){ink.gridCheck359=gridMask290(ink.bitmap)?1:-1;gridChecks359++;}
  else gridReuses359++;
  return ink.gridCheck359==1;
 }
 private int gridChecks359,gridReuses359,ownerHits359,ownerMiss359,ownerSeen359,batteryClip359;
 private static boolean tile359(String id){return "TileIcon: Hotspot".equals(id)||"TileIcon: BatteryMode".equals(id);}
 private Ink fixedLabel359(Slot owner,Slot label,Rect r){
  // Only exact semantic state and dimensions; reuse the same native glyph,
  // never the previous screen location. No extra screenshot request.
  String role="grid:"+owner.id;
  for(String kind:Arrays.asList(label.id,"label_group","tile_label","qs_tile_label","tile_text")){
   Target probe=nativeTarget(role,r,0,true);
   probe.tileKey=nativeKey(role+":"+owner.state+":"+kind,r);
   Ink ink=cachedInk(probe);if(ink!=null)return ink;
  }
  return null;
 }
 private Ink cachedInk(Target t){
  Ink ink=cachedInkRaw290(t);
  if(ink!=null&&gridRole290(t.maskId)&&!verifiedGrid359(ink)){gridFragment290++;tileMasks.remove(t.tileKey);String key=sharedKey(t,t.box.width(),t.box.height());if(!key.isEmpty())sharedTileInk.remove(key);return null;}return ink;
 }
 private Ink cachedInkRaw290(Target t){
  if(t.maskId.startsWith("card-sub279:")||t.maskId.startsWith("idle-caption279:"))return fixedCaptionCache279(t);

  Ink ink=tileMasks.get(t.tileKey);
  if(ink!=null){if(t.icon==0||fullCardMask(t.maskId,ink.bitmap)){rememberShared(t,ink);return ink;}tileMasks.remove(t.tileKey);}
   Ink shared=compatibleShared(t);if(shared!=null){tileMasks.put(t.tileKey,shared);return shared;}
  Ink dir=directionInk273(t);if(dir!=null){tileMasks.put(t.tileKey,dir);rememberShared(t,dir);return dir;}
  String newPrefix=directionKey273()+"|";
  if(diskSafe(t)&&t.tileKey.startsWith(newPrefix)){
   String old=geometry+"|"+t.tileKey.substring(newPrefix.length());Ink prev=tileMasks.get(old);
   if(prev==null&&!diskMisses.contains(old)){File file=diskFile(old);if(file!=null&&file.isFile()&&file.length()<=200000)try{Bitmap b=BitmapFactory.decodeFile(file.getPath());if(b!=null){if(b.getWidth()==t.box.width()&&b.getHeight()==t.box.height()&&(t.icon==0||fullCardMask(t.maskId,b)))prev=new Ink(b);else b.recycle();}}catch(RuntimeException ignored){}if(prev==null){if(diskMisses.size()>2048)diskMisses.clear();diskMisses.add(old);}}
   if(prev!=null&&prev.bitmap.getWidth()==t.box.width()&&prev.bitmap.getHeight()==t.box.height()&&(t.icon==0||fullCardMask(t.maskId,prev.bitmap))){tileMasks.put(t.tileKey,prev);rememberShared(t,prev);return prev;}
  }
  if(staticGrid270(t.maskId)&&t.icon==0){
   String[] parts=t.tileKey.split("\\|");
   if(parts.length==4){
    String suffix=":"+parts[2].substring(parts[2].lastIndexOf(':')+1)+"|"+parts[3];
    Ink found=null;
    for(Map.Entry<String,Ink> e:tileMasks.entrySet()){
     String k=e.getKey();if(k.startsWith(parts[0]+"|"+parts[1]+"|"+t.maskId+":")&&k.endsWith(suffix)){found=e.getValue();break;}
    }
    if(found!=null){tileMasks.put(t.tileKey,found);sharedHits++;return found;}
   }
  }
  if(modeRole271(t.maskId)&&t.maskId.equals("mode272:模式")){
   // Same display, density, locale, font scale and exact dimensions only. Never share arbitrary card masks.
   for(String role:Arrays.asList("mode271:模式","label:模式","label:tile_label:模式","label:mode_text:模式","label:modes_text:模式","label:qs_tile_label:模式")){
    Target old=new Target("模式",t.box,null,0,false);old.maskId=role;old.tileKey=nativeKey(role,t.box);
    Ink previous=tileMasks.get(old.tileKey);
    if(previous==null&&!diskMisses.contains(old.tileKey)){File file=diskFile(old.tileKey);if(file!=null&&file.isFile()&&file.length()<=200000){
     try{Bitmap b=BitmapFactory.decodeFile(file.getPath());if(b!=null){if(modeMask272(b,t.box.width(),t.box.height()))previous=new Ink(b);else b.recycle();}}catch(RuntimeException ignored){}
    }if(previous==null){if(diskMisses.size()>2048)diskMisses.clear();diskMisses.add(old.tileKey);}}
    if(previous!=null&&modeMask272(previous.bitmap,t.box.width(),t.box.height())){tileMasks.put(t.tileKey,previous);modeRestored272++;return previous;}
   }
  }
  if(!diskSafe(t)||diskMisses.contains(t.tileKey))return null;
  File f=diskFile(t.tileKey);
  if(f!=null&&f.isFile()&&f.length()<=200000){
   try{
    Bitmap b=BitmapFactory.decodeFile(f.getPath());
    if(b!=null&&b.getWidth()==t.box.width()&&b.getHeight()==t.box.height()&&(t.icon==0||fullCardMask(t.maskId,b))){
     ink=new Ink(b);tileMasks.put(t.tileKey,ink);rememberShared(t,ink);diskHits++;return ink;
    }
    if(b!=null)b.recycle();f.delete();
   }catch(RuntimeException ignored){}
  }
  if(staticGrid270(t.maskId)&&t.icon==0){
   String[] parts=t.tileKey.split("\\|");
   if(parts.length==4){String tail=parts[2].substring(parts[2].lastIndexOf(':')+1);
    for(int state=0;state<8;state++){
     String flags=""+((state>>2)&1)+((state>>1)&1)+(state&1);
     String old=parts[0]+"|"+parts[1]+"|"+t.maskId+":"+flags+":"+tail+"|"+parts[3];
     if(old.equals(t.tileKey))continue;File prev=diskFile(old);
     if(prev==null||!prev.isFile()||prev.length()>200000)continue;
     try{Bitmap b=BitmapFactory.decodeFile(prev.getPath());if(b!=null&&b.getWidth()==t.box.width()&&b.getHeight()==t.box.height()){
      ink=new Ink(b);tileMasks.put(t.tileKey,ink);rememberShared(t,ink);diskHits++;sharedHits++;return ink;
     }if(b!=null)b.recycle();}catch(RuntimeException ignored){}
    }
   }
  }
  if(diskMisses.size()>2048)diskMisses.clear();diskMisses.add(t.tileKey);return null;
 }
 // Fixed captions use exact semantic role, orientation, density and crop size.
 // Reuse older complete native masks only after full-height validation.
 private Ink fixedCaptionCache279(Target t){
  boolean sub=t.maskId.startsWith("card-sub279:");
  String value=t.maskId.substring(t.maskId.indexOf(':')+1);
  String[] roles=sub?new String[]{t.maskId,"card-sub278:"+value,"label:"+value,"label:app_label:"+value}:new String[]{t.maskId,"label:sec_play_last_song_text:"+value};
  LinkedHashSet<String> keys302=new LinkedHashSet<>();
  for(String role:roles)keys302.add(nativeKey(role,t.box));
  if(sub&&fixedSubtitle278(value)){
   Rect scr=wm.getCurrentWindowMetrics().getBounds();int w=scr.width(),h=scr.height();
   String swapped=new Rect(scr.left,scr.top,scr.left+h,scr.top+w).toShortString()+":"+(w>h?1:2)+":"+appearanceKey291();
   String suffix=nativeKey(t.maskId,t.box).substring(directionKey273().length());
   for(String base:Arrays.asList(geometry,swapped))for(String rot:Arrays.asList(":r0",":r1",":r2",":r3"))keys302.add(base+rot+suffix);
  }
  for(String key:keys302){
   Ink ink=tileMasks.get(key);
   if(ink==null&&!diskMisses.contains(key)){
    File f=diskFile(key);
    if(f!=null&&f.isFile()&&f.length()<=200000)try{
     Bitmap b=BitmapFactory.decodeFile(f.getPath());
     if(b!=null){if(fixedCaptionComplete279(b,t.box.width(),t.box.height()))ink=new Ink(b);else b.recycle();}
    }catch(RuntimeException ignored){}
    if(ink==null){if(diskMisses.size()>2048)diskMisses.clear();diskMisses.add(key);}
   }
   if(ink!=null&&fixedCaptionComplete279(ink.bitmap,t.box.width(),t.box.height())){
    if(sub&&!key.startsWith(directionKey273()+"|"))subtitleDirection302++;
    tileMasks.put(t.tileKey,ink);return ink;
   }
  }
  return null;
 }
 private void saveInk(Target t,Bitmap b){
  if(!diskSafe(t)||!nativeEnabled()||(t.icon>0&&!fullCardMask(t.maskId,b)))return;
  File f=diskFile(t.tileKey);if(f==null||f.exists())return;
  File dir=f.getParentFile();if(dir==null||!dir.exists()&&!dir.mkdirs())return;
  File tmp=new File(dir,f.getName()+".tmp");
  try{
   boolean ok;try(FileOutputStream out=new FileOutputStream(tmp)){ok=b.compress(Bitmap.CompressFormat.PNG,100,out);}
   if(ok&&tmp.length()<=200000&&tmp.renameTo(f)){diskWrites++;diskMisses.remove(t.tileKey);}
   File[] entries=dir.listFiles((d,name)->name.endsWith(".png"));if(entries!=null&&entries.length>384){Arrays.sort(entries,Comparator.comparingLong(File::lastModified));for(int i=0;i<entries.length-384;i++)entries[i].delete();}
  }catch(IOException|RuntimeException ignored){}finally{tmp.delete();}
 }
 private void clearDiskInk(){coverRecent307.clear();settledDiskMiss285.clear();File[] entries=diskFolder().listFiles();if(entries!=null)for(File f:entries)f.delete();diskMisses.clear();}
 private void clearInk(){verifiedCaptions314.clear();captionBridge315.clear();captionVeto316.clear();firstSeen304.clear();liveSeen304.clear();pixelSerial++;pixelBusy=false;masks.clear();marqueeProbe276.clear();marqueeStable277.clear();marqueeVelocity280.clear();motionStreak298.clear();stableSince281.clear();liveMaskKeys.clear();staticCapture335=false;}
 private Target nativeTarget(String id,Rect r,int icon,boolean only){
  Target t=new Target("",r,null,icon,false);t.maskId=id;t.maskOnly=only;return t;
 }
 private String nativeKey(String role,Rect r){return (role.startsWith("header:")?"shared-header":footerRole(role)?"shared-footer-269:"+service.getResources().getConfiguration().fontScale+":"+service.getResources().getConfiguration().getLocales().toLanguageTags():directionKey273())+"|"+service.getResources().getDisplayMetrics().densityDpi+"|"+role+"|"+r.width()+"x"+r.height();}
 private String secureParent271(AccessibilityNodeInfo node,Rect label){
  AccessibilityNodeInfo p=node.getParent();
  for(int depth=0;depth<3&&p!=null;depth++){
   AccessibilityNodeInfo next=null;
   try{
    Rect b=new Rect();p.getBoundsInScreen(b);
    if(!sys(p)||privateBranch(id(p),String.valueOf(p.getClassName()))||!b.contains(label)||b.width()>dp(110)||b.height()>dp(150))return "";
    String state=secureChild271(p,label,0);if(!state.isEmpty())return state;
    String pid=id(p);String pd=String.valueOf(p.getContentDescription());
    if(Arrays.asList("TileIcon: SecureFolder","secure_folder_tile","secure_folder").contains(pid)||Arrays.asList("安全資料夾","Secure Folder").contains(pd)){
     return (p.isChecked()?"1":"0")+(p.isSelected()?"1":"0")+(p.isEnabled()?"1":"0");
    }
    next=p.getParent();
   }finally{p.recycle();}p=next;
  }
  if(p!=null)p.recycle();return "";
 }
 private String secureChild271(AccessibilityNodeInfo node,Rect label,int depth){
  if(depth>2||!sys(node)||privateBranch(id(node),String.valueOf(node.getClassName())))return "";
  if(id(node).equals("TileIcon: SecureFolder")){
   Rect b=new Rect();node.getBoundsInScreen(b);
   if(b.width()>=dp(12)&&b.height()>=0&&Math.abs(b.centerX()-label.centerX())<=dp(14)&&label.top>=b.bottom-dp(2)&&label.top<=b.bottom+dp(28))
    return (node.isChecked()?"1":"0")+(node.isSelected()?"1":"0")+(node.isEnabled()?"1":"0");
  }
  for(int i=0;i<Math.min(node.getChildCount(),12);i++){
   AccessibilityNodeInfo c=node.getChild(i);if(c!=null)try{String state=secureChild271(c,label,depth+1);if(!state.isEmpty())return state;}finally{c.recycle();}
  }
  return "";
 }
 private String translatorParent277(AccessibilityNodeInfo node,Rect label){
  AccessibilityNodeInfo p=node.getParent();
  for(int depth=0;depth<3&&p!=null;depth++){
   AccessibilityNodeInfo next=null;
   try{
    Rect b=new Rect();p.getBoundsInScreen(b);
    if(!sys(p)||p.isPassword()||privateBranch(id(p),String.valueOf(p.getClassName()))||!b.contains(label)||b.width()>dp(110)||b.height()>dp(150))return "";
    String role=id(p),desc=String.valueOf(p.getContentDescription());
    if(role.equals("TileIcon: Translator")||role.equals("translator_tile")||desc.equals("翻譯助理")||desc.equals("Interpreter")){
     return "translator:"+(p.isChecked()?"1":"0")+(p.isSelected()?"1":"0")+(p.isEnabled()?"1":"0");
    }
    for(int i=0;i<Math.min(p.getChildCount(),12);i++){
     AccessibilityNodeInfo ch=p.getChild(i);if(ch==null)continue;
     try{Rect c=new Rect();ch.getBoundsInScreen(c);
      if(sys(ch)&&!ch.isPassword()&&id(ch).equals("TileIcon: Translator")&&Math.abs(c.centerX()-label.centerX())<=dp(14)&&label.top>=c.bottom-dp(2)&&label.top<=c.bottom+dp(28))
       return "translator:"+(ch.isChecked()?"1":"0")+(ch.isSelected()?"1":"0")+(ch.isEnabled()?"1":"0");
     }finally{ch.recycle();}
    }
    next=p.getParent();
   }finally{p.recycle();}p=next;
  }
  if(p!=null)p.recycle();return "";
 }
 private String gridParent277(AccessibilityNodeInfo node,Rect label){
  String secure=secureParent271(node,label);return secure.isEmpty()?translatorParent277(node,label):secure;
 }
 private int parentAvoid363,fixedOwner363,fixedClip363,batteryPeer363;
 // A visible ordinary square tile already establishes the grid label relationship.
 // The expensive special-parent searches are still used for missing, clipped,
 // SecureFolder and Translator tiles, and any ambiguous match.
 private String gridParent363(Scan s,AccessibilityNodeInfo node,Rect label){
  Slot matched=null;
  for(Slot tile:s.tileIcons){
   Rect b=tile.bounds;int gap=label.top-b.bottom;
   if(!tile.id.startsWith("TileIcon:")||b.width()<=0||b.height()<b.width()*.82f||Math.abs(b.centerX()-label.centerX())>dp(14)||gap< -dp(2)||gap>dp(28))continue;
   if(matched!=null)return gridParent277(node,label);matched=tile;
  }
  if(matched!=null&&FIXED_GRID.contains(matched.id.substring(10))&&!matched.id.equals("TileIcon: SecureFolder")&&!matched.id.equals("TileIcon: Translator")){parentAvoid363++;return "";}
  return gridParent277(node,label);
 }
 // Use only a currently observed semantic tile node (including a shortened
 // accessibility bound), not a previous screen position or an assumed index.
 private Slot fixedOwner363(Scan s,Slot label){
  if(!label.id.equals("label_group"))return null;
  Slot found=null;Rect r=label.bounds;
  for(Slot tile:s.fixedSlots363){
   Rect b=tile.bounds;int gap=r.top-b.bottom;
   if(b.width()<dp(12)||Math.abs(b.centerX()-r.centerX())>dp(7)||gap< -dp(2)||gap>dp(28))continue;
   if(found!=null&&!found.id.equals(tile.id))return null;found=tile;
  }
  if(found!=null)fixedOwner363++;
  return found;
 }
 private void resolveGridLabels(Scan s){
  for(Slot label:s.gridLabels){
   Rect r=label.bounds;Slot best=null;int distance=Integer.MAX_VALUE;
   for(Slot tile:s.tileIcons){
    if(!tile.id.startsWith("TileIcon:")||tile.id.startsWith("TileIcon: Aux_"))continue;
    Rect b=tile.bounds;int gap=r.top-b.bottom,dx=Math.abs(r.centerX()-b.centerX());
    if(gap< -dp(2)||gap>dp(28)||dx>dp(14)||r.width()>dp(90)||r.height()>dp(58))continue;
    if(Arrays.asList("TileIcon: Wifi","TileIcon: Bluetooth","TileIcon: UiModeNight","TileIcon: SoundMode","TileIcon: AllShareCast","TileIcon: LifestyleMode").contains(tile.id))continue;
    int d=dx+Math.abs(gap);if(d<distance){distance=d;best=tile;}
   }
   Slot owner359=s.owners359.get(label);
   if(owner359==null&&best==null)owner359=fixedOwner363(s,label);
   if(owner359!=null&&(best==null||best.bounds.height()<best.bounds.width()*.82f)){
    ownerSeen359++;
    if(best!=null&&!best.id.equals(owner359.id))continue;
    if(s.headerBottom>0&&(r.bottom<=s.headerBottom||r.top<s.headerBottom-dp(6))||s.privateBounds.stream().anyMatch(b->Rect.intersects(b,r)))continue;
    if(s.tileIcons.stream().anyMatch(b->Rect.intersects(b.bounds,r))||s.targets.stream().anyMatch(t->t.icon==0&&Rect.intersects(t.box,r)))continue;
    if(s.targets.size()>=96)continue;
    Ink ink=nativeDisplayEnabled()?fixedLabel359(owner359,label,r):null;
    if(ink==null){ownerMiss359++;continue;}
    Target t=nativeTarget("grid:"+owner359.id,r,0,true);
    t.mask=ink.bitmap; // Deliberately no new capture or disk write for this bridge.
    if(s.headerBottom>0&&r.top<s.headerBottom){t.clipTop=s.headerBottom;fixedClip363++;}
    s.targets.add(t);s.candidates++;ownerHits359++;
    decision(s,label.id,"View",r,"TEST359 現場單一快捷鍵／完整輪廓 "+owner359.id);continue;
   }
   boolean translator=label.state.startsWith("translator:");
    if(translator){
     Target probe=nativeTarget("grid:TileIcon: Translator",r,0,true);probe.tileKey=nativeKey("grid:TileIcon: Translator:"+label.state.substring(11)+":"+label.id,r);
     Ink verified=cachedInk(probe);if(verified!=null){best=new Slot("TileIcon: Translator","",r,label.state.substring(11));translatorRecovered277++;}
     else if(best==null||!best.id.equals("TileIcon: Translator")){best=new Slot("TileIcon: Translator","",r,label.state.substring(11));translatorRecovered277++;}
    }
    boolean recoveredParent=!translator&&!label.state.isEmpty()&&label.id.equals("label_group")&&(best==null||best.id.equals("TileIcon: SecureFolder")&&best.bounds.height()<best.bounds.width()*.82f);
   if(recoveredParent)secureClip274++;
   if(recoveredParent){
    // Use verified semantic association only; no inferred icon placement or tile index.
    best=new Slot("TileIcon: SecureFolder","",r,label.state);
   }
   if(best==null&&label.id.equals("label_group")&&s.headerBottom>0&&r.top>=s.headerBottom&&r.top<s.headerBottom+dp(58)){
    // The secure icon may have scrolled out. Confirm its column using the current
    // Translator tile (same row), and require a verified SecureFolder full mask.
    for(Slot neighbour:s.tileIcons){Rect b=neighbour.bounds;
     if(!neighbour.id.equals("TileIcon: Translator")||r.centerX()-b.centerX()<dp(45)||r.centerX()-b.centerX()>dp(120)||r.top-b.bottom< -dp(4)||r.top-b.bottom>dp(28))continue;
     Target probe=nativeTarget("grid:TileIcon: SecureFolder",r,0,true);probe.tileKey=nativeKey("grid:TileIcon: SecureFolder:001:label_group",r);
     Ink ink=cachedInk(probe);if(ink!=null){best=new Slot("TileIcon: SecureFolder","",r,"001");recoveredParent=true;secureLine275++;break;}
    }
   }
   boolean iconOverlap290=false;for(Slot icon:s.tileIcons)if(Rect.intersects(icon.bounds,r)){iconOverlap290=true;break;}
    if(iconOverlap290){gridOverlap290++;continue;}
    if(best==null||s.targets.size()>=96||!recoveredParent&&best.bounds.width()<best.bounds.height()*.82f)continue;
   boolean secure=best.id.equals("TileIcon: SecureFolder");
   boolean upperClipped=s.headerBottom>0&&best.bounds.top<s.headerBottom+dp(6)&&r.top>=s.headerBottom;
   if(secure&&upperClipped)secureClip274++;
   if(!translator&&!recoveredParent&&best.bounds.height()<best.bounds.width()*.82f&&!upperClipped&&!(secure&&r.top>=s.headerBottom&&best.bounds.height()>=best.bounds.width()*.35f))continue;
   boolean overlap=false;for(Target old:s.targets)if(old.icon==0&&Rect.intersects(old.box,r)){overlap=true;break;}
   if(overlap&&!secure)continue;
   if(best.id.contains("tw.rainbow.crystaltorch")&&(movingLayout273(wm.getCurrentWindowMetrics().getBounds())||s.labelSlots.stream().anyMatch(slot->!slot.id.equals("app_label")&&slot.caption.equals("七彩手電筒")&&Rect.intersects(slot.bounds,r)&&movingLayout309(wm.getCurrentWindowMetrics().getBounds(),slot.caption,slot.bounds)))){
     // The first line moves. Only the separate status line may use a stationary native mask.
     // label_group includes both lines, and must never become a static overlay.
     marqueeDeferred++;continue;
    }
    Target t=nativeTarget("grid:"+best.id,r,0,true);
   t.tileKey=nativeKey("grid:"+best.id+":"+best.state+":"+label.id,r);
   if(secure){
    Ink verified=nativeDisplayEnabled()?cachedInk(t):null;
    // Reuse exact-size static SecureFolder text only; both dimensions and role must match.
    if(verified==null&&nativeDisplayEnabled()&&label.id.equals("label_group")){
     for(String role:Arrays.asList("tile_label","qs_tile_label","tile_text")){
      Target alt=nativeTarget(t.maskId,r,0,true);alt.tileKey=nativeKey("grid:"+best.id+":"+best.state+":"+role,r);
      Ink candidate=cachedInk(alt);if(candidate!=null){verified=candidate;break;}
     }
    }
    if(verified!=null){t.mask=verified.bitmap;tileMasks.put(t.tileKey,verified);secureRecovered271++;}
    if(overlap){
     boolean canReplace=verified!=null;
     for(Target old:s.targets)if(old.icon==0&&Rect.intersects(old.box,r)){
      if(!secureRole271(old.maskId)||old.mask!=null||nativeDisplayEnabled()&&cachedInk(old)!=null)canReplace=false;
     }
     if(!canReplace)continue;
     s.targets.removeIf(old->old.icon==0&&secureRole271(old.maskId)&&Rect.intersects(old.box,r));
    }
   }
   s.targets.add(t);s.candidates++;if(customTile(best.id))s.customLabels++;
   decision(s,label.id,"View",r,"快捷鍵下方文字／原廠整行輪廓 "+best.id);
  }
 }
 // One mask per verified Mode caption. No synthetic text and no duplicate overlay.
 private void addMode271(Scan s,Rect r){
  for(Target old:s.targets)if(modeRole271(old.maskId)&&Rect.intersects(old.box,r))return;
  s.targets.removeIf(old->old.icon==0&&!old.notice&&old.text.equals("模式")&&Rect.intersects(old.box,r));
  Target t=new Target("模式",r,null,0,false);t.maskId="mode272:模式";t.tileKey=nativeKey(t.maskId,r);t.maskOnly=true;
  s.targets.add(t);s.candidates++;modeNative271++;decision(s,"mode_text","View",r,"模式單一原廠輪廓／禁止重複文字");
 }
 private static boolean fixedSubtitle278(String value){
   return Arrays.asList("螢幕鏡射","裝置操控","Screen mirroring","Device control").contains(value);
  }
  private static boolean idleCaption279(String value){
   return Arrays.asList("播放上一首歌","播放上一次的歌曲","播放音樂","Play last song","Play music").contains(value);
  }
  private void addIdle279(Scan s,String value,Rect r){
   if(!idleCaption279(value)||!tightText(value,r,true))return;
   if(s.targets.stream().anyMatch(t->t.maskId.startsWith("idle-caption279:")&&Rect.intersects(t.box,r)))return;
   Target t=nativeTarget("idle-caption279:"+value,r,0,true);t.tileKey=nativeKey(t.maskId,r);
   s.targets.add(t);s.candidates++;decision(s,"sec_play_last_song_text","View",r,"固定播放文字／完整輪廓");
  }
  private void addSubtitle278(Scan s,String value,Rect r){
   if(!fixedSubtitle278(value)||r.width()<dp(12)||r.width()>dp(150)||r.height()<dp(10)||r.height()>dp(42))return;
   for(Target old:s.targets)if(old.maskId.startsWith("card-sub279:")&&Rect.intersects(old.box,r))return;
   // Only replace the old label when the complete mask is ready. Keep its safe fallback otherwise.
   Target probe=nativeTarget("card-sub279:"+value,r,0,true);probe.tileKey=nativeKey(probe.maskId,r);
   if(nativeDisplayEnabled()&&cachedInk(probe)!=null)s.targets.removeIf(old->old.icon==0&&!old.notice&&!old.marquee&&old.text.equals(value)&&Rect.intersects(old.box,r));
   Target t=nativeTarget("card-sub279:"+value,r,0,true);t.tileKey=nativeKey(t.maskId,r);
   s.targets.add(t);s.candidates++;cardCaption278++;
   decision(s,"app_label","View",r,"獨立完整副標籤／本方向原廠輪廓");
  }
  private void resolveVirtual(Scan s,boolean locked,boolean inner){
  for(Slot label:s.labelSlots){
   if(s.targets.size()>=96)break;
   Rect r=label.bounds;boolean secondary=label.id.equals("app_label");String value=label.caption;
   if(secondary&&torchStatus(value)){
    boolean matchTorch=false;for(Slot icon:s.tileIcons)if(icon.id.contains("tw.rainbow.crystaltorch")&&Math.abs(icon.bounds.centerX()-r.centerX())<=dp(12)&&r.top>=icon.bounds.bottom-dp(2)&&r.top<=icon.bounds.bottom+dp(40))matchTorch=true;
    if(matchTorch){Target status=new Target(value,r,null,0,false);status.maskId="torch-status270:"+value;status.tileKey=nativeKey(status.maskId,r);status.maskOnly=true;s.targets.add(status);s.candidates++;decision(s,label.id,"View",r,"手電筒獨立狀態輪廓");continue;}
   }
   Slot match=null;float best=Float.MAX_VALUE;boolean ambiguous=false;
   // Match live bounds, never a fixed screen position or tile index.
   for(Slot icon:s.tileIcons){
    Rect b=icon.bounds;int gap=r.left-b.right;
    if(gap< -dp(3)||gap>dp(38)||Math.abs(r.centerY()-b.centerY())>Math.max(dp(15),b.height()*.43f))continue;
    float score=Math.abs(gap)+Math.abs(r.centerY()-b.centerY())*1.6f;
    if(score+dp(3)<best){best=score;match=icon;ambiguous=false;}else if(Math.abs(score-best)<=dp(3))ambiguous=true;
   }
   if(value.isEmpty()&&match!=null&&!ambiguous)value=tileCaption(match.id,secondary);
   if(value.isEmpty()&&!secondary&&label.state.equals("card")){
    String found="";for(Slot sub:s.labelSlots){Rect b=sub.bounds;if(!sub.id.equals("app_label")||Math.abs(b.left-r.left)>dp(6)||b.top<r.bottom-dp(3)||b.top>r.bottom+dp(10))continue;
     String role=Arrays.asList("裝置操控","裝置控制","Device control").contains(sub.caption)?"SmartThings":Arrays.asList("螢幕鏡射","Screen mirroring").contains(sub.caption)?"Smart View":"";
     if(!role.isEmpty()){if(!found.isEmpty()&&!found.equals(role)){found="";break;}found=role;}}
    value=found;
   }
   if(secondary&&fixedSubtitle278(value)&&(label.state.equals("card")||match!=null&&!ambiguous)){addSubtitle278(s,value,r);continue;}
   if(!secondary&&value.equals("模式")&&match!=null&&!ambiguous&&match.id.equals("TileIcon: LifestyleMode")){
    addMode271(s,r);continue;
   }
   if(Arrays.asList("WiFi","Wi-Fi","藍牙","Bluetooth").contains(value)&&
      (match==null||ambiguous||match.bounds.height()<match.bounds.width()*.82f||s.headerBottom==0&&!wideCover273(wm.getCurrentWindowMetrics().getBounds())||r.top<s.headerBottom)){
    decision(s,label.id,"View",r,"WiFi／藍牙裁切或標頭未就緒");continue;
   }
   // Samsung inner-screen Smart View/SmartThings can marquee within a stationary node.
   // Without live character bounds do not leave a static overlay on moving text.
   boolean marquee=!secondary&&movingTitle(value)&&movingLayout309(wm.getCurrentWindowMetrics().getBounds(),value,r);
   if(marquee){
    // An unobservable moving label must never use a static overlay on the lockscreen.
    if(!locked&&nativeEnabled())addMovingPixels275(s,value,r);else if(locked){lockedNoCoordinates280++;lockedMarquee281(s,value,r);} // TEST288: only a full-fit, same-layout cache may be considered
    decision(s,label.id,"View",r,"跑馬燈／即時像素備援，無有效畫面時保留原廠");continue;
   }
   boolean sample=!locked&&nativeEnabled()&&!s.notice&&(!secondary||!value.isEmpty()||label.state.equals("card"));
   if(value.isEmpty()||!known(value)||!tightText(value,r,true)){
    if(sample&&(label.state.equals("card")||match!=null&&!ambiguous||!value.isEmpty())&&r.width()<=dp(150)&&r.height()<=dp(42)){
     Target t=nativeTarget("label:"+label.id,r,0,true);s.targets.add(t);s.candidates++;
     decision(s,label.id,"View",r,"未知系統標籤／只取原廠像素");
    }else decision(s,label.id,"View",r,"虛擬文字未確認／保留原廠");
    continue;
   }
   boolean duplicate=false;for(Target t:s.targets)if(t.icon==0&&Rect.intersects(t.box,r)){duplicate=true;break;}
   if(duplicate)continue;
   s.candidates++;s.fallback++;s.virtualLabels++;
   Target t=new Target(value,r,null,0,false);t.virtual=true;t.maskId="label:"+value;t.tileKey=nativeKey(t.maskId,r);s.targets.add(t);
   decision(s,label.id,"View",r,"虛擬標籤備援 "+(match==null||ambiguous?"系統說明":match.id));
  }
 }
 // Supplemental icon candidates are based on live SystemUI controls.
  // Never draw a candidate unless its native silhouette passes validation.
  private void auxIcon(Scan s,Rect screen,Rect panel,String role,int x,int y,int size){
   int d=dp(size);Rect r=new Rect(x-d/2,y-d/2,x+(d+1)/2,y+(d+1)/2);
   if(!screen.contains(r)||!panel.contains(r))return;
   for(Iterator<Slot> it=s.tileIcons.iterator();it.hasNext();){
    Slot other=it.next();if(!Rect.intersects(other.bounds,r))continue;
    boolean card=role.equals("NearbyDevices")||role.equals("DeviceControl");
    if(card&&other.id.equals("icon")&&Math.abs(other.bounds.centerX()-r.centerX())<=dp(12)&&Math.abs(other.bounds.centerY()-r.centerY())<=dp(12)){
     int cx=other.bounds.centerX(),cy=other.bounds.centerY();r.set(cx-d/2,cy-d/2,cx+(d+1)/2,cy+(d+1)/2);it.remove();continue;
    }
    return;
   }
   if(!screen.contains(r)||!panel.contains(r))return;
   s.tileIcons.add(new Slot("TileIcon: Aux_"+role,"",r,"verified-anchor"));
   decision(s,"aux:"+role,"View",r,"補充圖標候選／必須通過原廠輪廓");
  }
  private void resolveAuxIcons(Scan s,Rect screen,Rect panel){
   if(!s.quick||s.credential)return;
   boolean inner=Math.min(screen.width(),screen.height())>=dp(600);
   Slot leftCard=null;
   for(Slot tile:s.tileIcons)if(tile.id.equals("TileIcon: AllShareCast")||tile.id.equals("TileIcon: Wifi")){leftCard=tile;if(tile.id.equals("TileIcon: AllShareCast"))break;}
   if(leftCard!=null)for(Slot tile:new ArrayList<>(s.tileIcons)){
    if(!tile.id.equals("TileIcon: UiModeNight")&&!tile.id.equals("TileIcon: SoundMode"))continue;
    Rect b=tile.bounds;int x=leftCard.bounds.centerX()-dp(inner?2:9);
    if(b.centerX()-x<dp(140))continue;
    auxIcon(s,screen,panel,tile.id.endsWith("UiModeNight")?"Brightness":"Volume",x,b.centerY(),38);
   }
   for(Slot a:s.auxAnchors){
    Rect r=a.bounds;
    if(a.id.equals("slider")||a.id.equals("seekbar")){
     if(r.width()<dp(145)||r.height()<dp(26)||r.height()>dp(95))continue;
     for(Slot tile:new ArrayList<>(s.tileIcons)){
      if(!tile.id.equals("TileIcon: UiModeNight")&&!tile.id.equals("TileIcon: SoundMode"))continue;
      Rect b=tile.bounds;int gap=b.left-r.right;
      if(gap< -dp(4)||gap>dp(55)||Math.abs(b.centerY()-r.centerY())>dp(12))continue;
      String role=tile.id.endsWith("UiModeNight")?"Brightness":"Volume";
      auxIcon(s,screen,panel,role,r.left+dp(30),r.centerY(),30);
     }
    }else if(a.id.equals("sec_play_last_song_text")){
     auxIcon(s,screen,panel,"PlayMusicNote",r.left-dp(15),r.centerY(),30);
     for(Slot output:s.auxAnchors){
      Rect b=output.bounds;
      if(!output.id.equals("sec_media_output_text")||b.left<r.right||Math.abs(b.centerY()-r.centerY())>dp(16)||b.width()>dp(95)||b.height()>dp(100))continue;
      auxIcon(s,screen,panel,"MediaOutput",b.centerX(),b.centerY(),30);
     }
    }
   }
   for(Slot label:s.labelSlots){
    if(!label.id.equals("tile_label")&&!label.id.equals("qs_tile_label"))continue;
    String value=label.caption;Rect r=label.bounds;
    if(!value.equals("附近裝置")&&!value.equals("SmartThings"))continue;
    int cy=r.centerY();if(value.equals("SmartThings"))for(Slot sub:s.labelSlots){
     if(sub.id.equals("app_label")&&sub.caption.equals("裝置操控")&&Math.abs(sub.bounds.left-r.left)<=dp(5)&&sub.bounds.top>=r.top&&sub.bounds.top-r.bottom<=dp(8)){cy=(r.top+sub.bounds.bottom)/2;break;}
    }
    auxIcon(s,screen,panel,value.equals("SmartThings")?"DeviceControl":"NearbyDevices",r.left-dp(28),cy,44);
   }
  }
  private void addMedia275(Scan s,Rect screen,Rect panel){
   if((!s.quick&&!s.notice)||s.credential||!nativeDisplayEnabled())return;
   for(Slot card:s.auxAnchors){if(!card.id.equals("media-card275"))continue;Rect r=card.bounds;
    boolean idle=false;for(Slot a:s.auxAnchors)if(a.id.equals("sec_play_last_song_text")&&r.contains(a.bounds))idle=true;
    if(idle&&wideCover273(screen)&&r.width()>=dp(170)&&r.height()>=dp(95)&&r.width()>r.height()*1.35f){
     // Native idle horizontal card: use its live rectangle, not screen coordinates.
     int cy=r.top+Math.round(r.height()*.61f);String[] roles={"Previous","Play","Next"};float[] xs={.29f,.50f,.71f};
     for(int i=0;i<3;i++)mediaCrop275(s,panel,r,roles[i],r.left+Math.round(r.width()*xs[i]),cy,30);
    }else if(!idle&&r.width()>=dp(160)&&r.height()>=dp(110)){
     // Active portrait card: candidate only; no overlay without verified play/pause shape.
     mediaCrop275(s,panel,r,"ActiveToggle",r.centerX(),r.top+Math.round(r.height()*.78f),30);
    }
    for(Slot a:s.auxAnchors)if(a.id.equals("media-output275")&&r.contains(a.bounds))mediaCrop275(s,panel,r,"Output",a.bounds.centerX(),a.bounds.centerY(),30);
    cardMedia278++;
   }
  }
  private void mediaCrop275(Scan s,Rect panel,Rect card,String role,int x,int y,int size){
   int d=dp(size);Rect b=new Rect(x-d/2,y-d/2,x+(d+1)/2,y+(d+1)/2);
   if(!panel.contains(b)||!card.contains(b))return;
   for(Rect p:s.privateBounds)if(Rect.intersects(p,b))return;
   for(Target old:s.targets)if(old.icon>0&&Rect.intersects(old.box,b))return;
   Target t=nativeTarget("media275:"+role,b,4,true);
   boolean idle=role.equals("Previous")||role.equals("Play")||role.equals("Next");
   t.livePixels275=!idle;if(idle)t.tileKey=nativeKey(t.maskId,b);s.targets.add(t);s.iconCandidates++;mediaCandidates274++;
   decision(s,"media275:"+role,"View",b,"媒體候選／現場形狀確認才上色");
  }
  private String rotationState(){
  try{
   int auto=android.provider.Settings.System.getInt(service.getContentResolver(),android.provider.Settings.System.ACCELEROMETER_ROTATION,-1);
   int angle=android.provider.Settings.System.getInt(service.getContentResolver(),android.provider.Settings.System.USER_ROTATION,-1);
   return auto==1?"auto":auto==0&&angle>=0?"locked-"+angle:"unknown";
  }catch(RuntimeException e){return "unknown";}
 }
 private static boolean actualTile(String id){return id.startsWith("TileIcon:")||id.equals("tile_label")||id.equals("qs_tile_label")||id.equals("tile_text");}
 private static String mediaRole274(String id){
  switch(id){
   case "media_prev":case "media_previous":case "action_prev":case "action_previous":case "sec_media_prev":case "previous_button":return "Previous";
   case "action_pause":case "pause_button":case "media_pause":case "media_play":case "media_play_pause":case "action_play_pause":case "action_play":case "sec_media_play":case "play_button":case "play_pause_button":return "PlayPause";
   case "media_next":case "action_next":case "sec_media_next":case "next_button":return "Next";
   default:return "";
  }
 }
 private static String actionRole274(String action){
  if(Arrays.asList("上一首","上一曲","Previous","Previous track","Previous song","上一個","上一個曲目","上一首歌曲").contains(action))return "Previous";
  if(Arrays.asList("下一首","下一曲","Next","Next track","Next song","下一個","下一個曲目","下一首歌曲").contains(action))return "Next";
  if(Arrays.asList("播放","暫停","Play","Pause","播放音樂","暫停播放","播放媒體").contains(action))return "PlayPause";
  return "";
 }
 private String mediaAncestor274(AccessibilityNodeInfo n,Rect child){
  AccessibilityNodeInfo p=n.getParent();
  for(int i=0;i<5&&p!=null;i++){
   AccessibilityNodeInfo next=null;
   try{if(!sys(p)||privateBranch(id(p),String.valueOf(p.getClassName()))||p.isPassword())return "";
    Rect b=new Rect();p.getBoundsInScreen(b);if(!b.contains(child))return "";
    if(Arrays.asList("media_player_container","media_control_panel","sec_media_player_container","media_player").contains(id(p)))return id(p);
    next=p.getParent();
   }finally{p.recycle();}p=next;
  }if(p!=null)p.recycle();return "";
 }
 private static String fixedMediaValue279(AccessibilityNodeInfo n){
  CharSequence raw=n.getText();String v=raw==null?"":raw.toString().trim();
  if(fixedMediaCaption275(v))return v;
  if(!v.isEmpty())return "";
  CharSequence desc=n.getContentDescription();v=desc==null?"":desc.toString().trim();
  return fixedMediaCaption275(v)?v:"";
 }
 private static boolean fixedMediaCaption275(String v){return Arrays.asList("這支手機","此手機","本機","This phone","This device","朗讀","朗讀 ·","朗讀 •","Read aloud","ChatGPT").contains(v);}
 private void scanFixedMedia275(AccessibilityNodeInfo n,Rect screen,Rect panel,Scan s,int depth){
  if(depth>4||!sys(n)||n.isPassword()||s.targets.size()>=96)return;
  String id=id(n);if(id.startsWith("notification")||id.contains("artist")||id.contains("album")||credential(id,String.valueOf(n.getClassName()))||privateBranch(id,String.valueOf(n.getClassName()))&&!Arrays.asList("media_metadata","media_metadata_container","media_title","media_title_text").contains(id))return;
  Rect r=new Rect();n.getBoundsInScreen(r);
  if(n.isVisibleToUser()&&panel.contains(r)&&screen.contains(r)&&Arrays.asList("media_title","media_player_title","title","media_app_name","app_name","media_device_name","device_name","media_output_device_name","sec_media_output_text","media_title_text","media_device_text").contains(id)){
   String v=fixedMediaValue279(n);
   if(fixedMediaCaption275(v)&&tightText(v,r,true)&&s.targets.stream().noneMatch(t->t.icon==0&&Rect.intersects(t.box,r))){Target t=nativeTarget("media-fixed275:"+v,r,0,true);t.livePixels275=true;s.targets.add(t);s.candidates++;}
  }
  for(int i=0;i<Math.min(n.getChildCount(),12);i++){AccessibilityNodeInfo ch=n.getChild(i);if(ch!=null)try{scanFixedMedia275(ch,screen,panel,s,depth+1);}finally{ch.recycle();}}
 }
 private static boolean exactCaption(String id){return id.equals("sec_play_last_song_text")||id.equals("sec_media_output_text")||id.equals("wifi_label")||id.equals("bluetooth_label")||id.equals("smart_view_text")||id.equals("smart_view_label")||id.equals("nearby_devices_text")||id.equals("nearby_devices_label")||id.equals("smartthings_text")||id.equals("smartthings_label")||id.equals("mode_text")||id.equals("modes_text");}
 private static boolean headerIcon(String id){return id.equals("edit_button")||id.equals("power_button")||id.equals("settings_button")||id.equals("qs_edit_button")||id.equals("qs_power_button")||id.equals("qs_settings_button");}
 private void decision(Scan s,String id,String cls,Rect r,String result){
  if(s.decisions.size()>=100)return;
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
  clearCaption362();
  if(node==null||depth>40||s.visited++>=1600||!sys(node))return;
  String id=id(node);String cls=String.valueOf(node.getClassName());
  if(node.isPassword()||credential(id,cls)){s.credential=true;return;}
  if(privateBranch(id,cls)){
   s.filtered++;Rect privateRect=new Rect();node.getBoundsInScreen(privateRect);
   if(!locked&&nativeEnabled()&&(id.equals("media_metadata")||id.equals("media_metadata_container")||id.equals("media_title"))&&!mediaAncestor274(node,privateRect).isEmpty()){
    scanFixedMedia275(node,screen,panel,s,0);
   }
   if(!privateRect.isEmpty())s.privateBounds.add(privateRect);return;
  }
  inQuick|=quickId(id,cls);
  inTile|=id.startsWith("TileIcon:")||id.equals("qs_tile_view")||id.equals("sec_qs_tile_view")||id.equals("qs_tile")||cls.contains("QSTileView")||cls.contains("SecQSTile");
  inFooter|=footerId(id);
  Rect r=new Rect();node.getBoundsInScreen(r);
  int tileStart359=s.tileCount359,labelStart359=s.gridLabels.size();
  if(id.startsWith("TileIcon:")){
   s.tileCount359++;
   if(tile359(id)){
    s.lastFixedIndex359=s.tileCount359;
    s.lastFixed359=new Slot(id,"",r,(node.isChecked()?"1":"0")+(node.isSelected()?"1":"0")+(node.isEnabled()?"1":"0"));
    s.fixedSlots363.add(s.lastFixed359);
   }
  }
  boolean visible=node.isVisibleToUser()&&Rect.intersects(panel,r)&&Rect.intersects(screen,r);
  boolean tile=actualTile(id),caption=exactCaption(id),head=headerIcon(id),footerNode=footerId(id);
  boolean labelId=tile&&!id.startsWith("TileIcon:")||caption||footerNode;
  boolean generic=Arrays.asList("label","label_text","primary_label","secondary_label","secondary_label_text").contains(id);
  boolean knownControl=labelId||head||id.startsWith("TileIcon:")||id.equals("app_label");
  if(visible){
   s.visible++;
   if(!inFooter&&panel.contains(r)&&screen.contains(r)&&r.width()>=dp(16)&&r.height()>=dp(16)&&r.width()<=dp(72)&&r.height()<=dp(72)){
    String role=mediaRole274(id);
    boolean actionButton=cls.endsWith("Button")||cls.endsWith("ImageButton")||id.matches("(?:media_)?action_?[0-9]+")||cls.endsWith("ImageView");
    if((!role.isEmpty()||actionButton)&&!mediaAncestor274(node,r).isEmpty()){
     // Button description is a fixed action only, never read media title/artist.
     String action=String.valueOf(node.getContentDescription());
     String exactAction=actionRole274(action);
     if(exactAction.isEmpty()&&(role.equals("Previous")||role.equals("Next"))){exactAction=role;action=role;}
     if(!exactAction.isEmpty()&&(role.isEmpty()||role.equals(exactAction))){role=exactAction;
      int d=Math.min(dp(32),Math.min(r.width(),r.height()));Rect glyph=new Rect(r.centerX()-d/2,r.centerY()-d/2,r.centerX()+(d+1)/2,r.centerY()+(d+1)/2);
      Target t=nativeTarget("media274:"+role+":"+action,glyph,4,true);t.tileKey=nativeKey(t.maskId,glyph);s.targets.add(t);s.iconCandidates++;mediaCandidates274++;decision(s,id,cls,glyph,"媒體原廠按鍵輪廓候選");
     }
    }
   }
    if(!inFooter&&panel.contains(r)&&screen.contains(r)){
     if(Arrays.asList("media_player_container","media_control_panel","sec_media_player_container","media_player").contains(id)&&r.width()>=dp(140)&&r.height()>=dp(75)){s.auxAnchors.add(new Slot("media-card275","",r));if(!locked&&nativeEnabled())scanFixedMedia275(node,screen,panel,s,0);}
     if(id.equals("sec_media_output_text")||id.equals("media_output_button")||id.equals("media_output_icon")||id.equals("media_seamless")||id.equals("media_output_switcher")||id.equals("media_output_switcher_icon")){
      if(!mediaAncestor274(node,r).isEmpty()&&r.width()<=dp(100)&&r.height()<=dp(90))s.auxAnchors.add(new Slot("media-output275","",r));
     }
     if(!locked&&Arrays.asList("media_app_icon","media_application_icon","app_icon").contains(id)&&!mediaAncestor274(node,r).isEmpty()&&r.width()>=dp(12)&&r.height()>=dp(12)&&r.width()<=dp(38)&&r.height()<=dp(38)){
      Target t=nativeTarget("media275:AppIcon",r,4,true);t.livePixels275=true;s.targets.add(t);s.iconCandidates++;mediaCandidates274++;
     }
     if(Arrays.asList("media_device_name","media_output_device_name","device_name","media_title","media_player_title","title","media_app_name","app_name").contains(id)&&!mediaAncestor274(node,r).isEmpty()&&!locked){
      String v275=fixedMediaValue279(node);
      if(fixedMediaCaption275(v275)&&tightText(v275,r,true)){
       Target t=nativeTarget("media-fixed275:"+v275,r,0,true);t.livePixels275=true;s.targets.add(t);s.candidates++;
      }
     }
    }
    if(!wideCover273(screen)&&(head||id.equals("header_clock")||id.equals("header_date"))&&r.top>=panel.top&&r.top<panel.top+dp(180)&&r.height()<=dp(80))s.headerBottom=Math.max(s.headerBottom,r.bottom);
   s.quick|=QUICK.contains(id)||id.equals("sec_qs_container")||id.equals("qs_frame")||tile||caption||head;
   s.notice|=NOTICE_MARKERS.contains(id)||inFooter;
   if(!id.isEmpty()&&s.ids.size()<100)s.ids.add(id);
    if(!inFooter&&panel.contains(r)&&screen.contains(r)&&(id.equals("slider")||id.equals("sec_play_last_song_text")||id.equals("sec_media_output_text")||inQuick&&cls.endsWith("SeekBar")))s.auxAnchors.add(new Slot(cls.endsWith("SeekBar")?"seekbar":id,"",r));
    if(panel.contains(r)&&screen.contains(r)&&(id.equals("label_group")||id.equals("tile_label")||id.equals("qs_tile_label")||id.equals("tile_text"))&&r.width()>=dp(12)&&r.width()<=dp(90)&&r.height()>=dp(10)&&r.height()<=dp(58))s.gridLabels.add(new Slot(id,"",r,id.equals("label_group")?gridParent363(s,node,r):""));
   if((id.startsWith("TileIcon:")||id.equals("icon")&&inQuick&&compactCardPart(node,r,false))&&panel.contains(r)&&screen.contains(r)&&r.width()>=dp(12)&&r.height()>=dp(12)&&r.width()<=dp(96)&&r.height()<=dp(96))s.tileIcons.add(new Slot(id,"",r,(node.isChecked()?"1":"0")+(node.isSelected()?"1":"0")+(node.isEnabled()?"1":"0")+(id.equals("TileIcon: RotationLock")?":"+rotationState():"")));
  }
  if(visible&&panel.contains(r)&&screen.contains(r)&&r.width()>=dp(5)&&r.height()>=dp(5)&&s.targets.size()<96){
   // Samsung's virtual nodes may use android.view.View rather than TextView.
   // Explicit control IDs and descendants of known tiles/footers are sufficient.
   // Do not inspect text in unrelated nodes or notification/media content.
   boolean labelClass=cls.endsWith("TextView")||cls.endsWith("Button")||cls.endsWith("CheckedTextView");
   boolean labelScope=labelId||inFooter||inTile&&(generic||id.equals("app_label")||labelClass)||inQuick&&labelClass&&controlId(id);
   boolean wideEmpty274=wideEmptyCandidate274(wideCover273(screen),labelClass,id,r.width(),r.height(),dp(420),dp(45));
   if((labelScope||id.equals("app_label"))&&!head&&r.height()<=dp(100)&&(r.width()<=dp(420)||wideEmpty274)){
    CharSequence raw=node.getText();String value=raw==null?"":raw.toString().trim();
    // Only visible, explicitly named SystemUI footer controls; never notification content.
    boolean coverFooter338=locked&&!innerScreen306()&&footerNode&&(id.equals("noti_setting")||id.equals("clear_all"));
    if(coverFooter338&&value.isEmpty()){CharSequence desc=node.getContentDescription();String label=desc==null?"":desc.toString().trim();if(footerText(label)&&!emptyNotice(label))value=label;}
    if(wideEmpty274&&emptyNotice(value))wideFooter274++;
    boolean partialMoving272=false;
    if(!inFooter&&!id.equals("app_label")&&!value.isEmpty()&&!movingTitle(value)&&
      (id.equals("tile_label")||id.equals("qs_tile_label")||id.equals("tile_text")||id.equals("smart_view_text")||id.equals("smart_view_label")||id.equals("smartthings_text")||id.equals("smartthings_label")||id.equals("device_control_text")||id.equals("device_control_label"))){
     String role=marqueeRole272(node,r);
     if(validMarqueePart272(role,value)&&movingLayout309(screen,role,r)){
      partialMoving272=true;
      if(addMarquee274(s,node,role,r))decision(s,id,cls,r,"跑馬燈實際可見片段／即時字元");
     }
    }
    if(value.isEmpty()&&(id.equals("tile_label")||id.equals("qs_tile_label")||id.equals("tile_text")||id.equals("app_label")||id.equals("smart_view_text")||id.equals("smart_view_label")||id.equals("smartthings_text")||id.equals("smartthings_label")||id.equals("device_control_text")||id.equals("device_control_label"))&&r.height()>=dp(10)&&r.height()<=dp(42)){
     String hint=knownCaption(node.getContentDescription());if(hint.isEmpty())hint=parentCaption(node,r,id.equals("app_label"));
     if(hint.isEmpty()&&!id.equals("app_label")){hint=cardHint(node.getContentDescription());if(hint.isEmpty())hint=marqueeRole272(node,r);}
     if(id.equals("app_label")){String state=torchSubtitle(node,r);if(!state.isEmpty())hint=state;}
     s.labelSlots.add(new Slot(id,hint,r,compactCardPart(node,r,true)?"card":""));
     if(!id.equals("app_label")&&movingTitle(hint)&&movingLayout309(screen,hint,r)){
      boolean live=addMarquee274(s,node,hint,r);
      if(live){decision(s,id,cls,r,"跑馬燈原廠字元／子元件定位");}
      else decision(s,id,cls,r,"內屏跑馬燈缺少可驗證的即時字元座標");
     }
    }
    if(id.equals("app_label")&&torchStatus(value)&&value.equals(torchSubtitle(node,r))){
     Target status=new Target(value,r,null,0,false);status.maskId="torch-status270:"+value;status.tileKey=nativeKey(status.maskId,r);status.maskOnly=true;s.targets.add(status);s.candidates++;
    }
    if(id.equals("sec_play_last_song_text")&&idleCaption279(value)){
     addIdle279(s,value,r);
     // Keep explicit known caption eligible for native glyph rendering below.
    }
    boolean isKnown=known(value),footer=footerText(value)&&footerNode&&(labelClass||coverFooter338&&!emptyNotice(value));
    boolean privateValue=id.contains("secondary")||id.equals("app_label")||id.contains("media")||id.contains("wifi")||id.contains("bluetooth");
    boolean dynamic=!locked&&!privateValue&&(id.equals("tile_label")||id.equals("qs_tile_label")||id.equals("tile_text")||inTile&&Arrays.asList("label","label_text","primary_label").contains(id));
    boolean accept=(!wideEmpty274||emptyNotice(value))&&!partialMoving272&&(footer||!footerText(value)&&((labelId||inTile||inQuick)&&isKnown||dynamic));
    if(id.equals("sec_play_last_song_text")&&idleCaption279(value)){
     // Already handled by its dedicated fixed caption candidate.
    }else if(accept&&!footer&&movingTitle(value)&&movingLayout309(screen,value,r)){
     if(!addMarquee274(s,node,value,r))decision(s,id,cls,r,"跑馬燈等待原廠即時字元");
    }else if(accept&&id.equals("app_label")&&fixedSubtitle278(value)&&value.equals(parentCaption(node,r,true))){
     addSubtitle278(s,value,r);
    }else if(accept&&value.equals("模式")&&!inFooter&&(id.equals("mode_text")||id.equals("modes_text")||labelId)&&tightText(value,r,true)){
     addMode271(s,r);
    }else if(accept&&value.length()>0&&value.length()<=48&&!value.contains("\n")&&!value.contains("\r")){
     s.candidates++;
     boolean moving=!footer&&movingTitle(value)&&movingLayout309(screen,value,r);
      RectF[] c=moving?marqueeCharacters271(node,value,r):characters(node,value,r,false);
     if(moving&&c!=null)marqueeLive271++;
     if(c!=null){Target t=footer?footerTarget(value,r,c):new Target(value,r,c,0,false);t.marquee=moving;if(!footer&&isKnown&&!t.marquee){t.maskId="label:"+id+":"+value;t.tileKey=nativeKey(t.maskId,r);}s.targets.add(t);decision(s,id,cls,r,"字元成功");}
     else{
      s.skipped++;
      // Fallback only for known system captions. For a dynamic label use real
      // character locations, not guessed text placement.
      if(footer||isKnown&&tightText(value,r,labelId||inFooter)&&!moving){
       Target t=footer?footerTarget(value,r,null):new Target(value,r,null,0,false);if(!footer&&isKnown){t.maskId="label:"+id+":"+value;t.tileKey=nativeKey(t.maskId,r);}s.targets.add(t);s.fallback++;decision(s,id,cls,r,"邊界備援");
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
     Target t=new Target("",ink,null,kind,false);t.maskId="header:"+id;t.tileKey=nativeKey(t.maskId,ink);if(nativeDisplayEnabled())useBundled(t,kind==1?"edit":kind==2?"power":"settings");s.targets.add(t);decision(s,id,cls,r,t.bundled?"內建原廠完整輪廓":"圖標中心備援");
    }else decision(s,id,cls,r,"圖標範圍不符");
   }
  }else if(visible&&knownControl)decision(s,id,cls,r,"超出視窗／尺寸不符");
  int count=node.getChildCount();for(int i=0;i<count&&s.visited<1600;i++){AccessibilityNodeInfo child=node.getChild(i);if(child!=null)try{scan(child,screen,panel,s,inQuick,inTile,inFooter,locked,depth+1);}finally{child.recycle();}}
  // Reuse the existing traversal, including an icon that is not currently
  // visible. A compact subtree containing exactly one tile is the owner.
  if(s.tileCount359-tileStart359==1&&s.lastFixedIndex359==s.tileCount359&&s.lastFixed359!=null&&
     s.gridLabels.size()>labelStart359&&r.width()>=dp(12)&&r.width()<=dp(110)&&r.height()<=dp(150)){
   for(int j=labelStart359;j<s.gridLabels.size();j++){
    Slot label=s.gridLabels.get(j);if(!r.contains(label.bounds))continue;
    Rect icon=s.lastFixed359.bounds;
    if(!icon.isEmpty()&&Math.abs(icon.centerX()-label.bounds.centerX())>dp(14))continue;
    s.owners359.putIfAbsent(label,s.lastFixed359);
   }
  }
 }
 private String marqueeRole272(AccessibilityNodeInfo n,Rect box){
  String key=id(n);if(key.equals("smart_view_text")||key.equals("smart_view_label"))return "Smart View";
  if(key.equals("smartthings_text")||key.equals("smartthings_label")||key.equals("device_control_text")||key.equals("device_control_label"))return "SmartThings";
  String role=cardHint(n.getContentDescription());if(role.isEmpty())role=parentCaption(n,box,false);return movingTitle(role)?role:"";
 }
 static boolean validMarqueePart272(String role,String part){
  if(!movingTitle(role)||part==null||part.length()<2||part.length()>role.length()||part.equals(role))return false;
  int visible=0;for(int i=0;i<part.length();i++)if(!Character.isWhitespace(part.charAt(i)))visible++;
  return visible>=2&&role.contains(part);
 }
 private static int movingIndex274(String role){return role.equals("七彩手電筒")?0:role.equals("Smart View")?1:role.equals("SmartThings")?2:-1;}
 private boolean addMarquee274(Scan s,AccessibilityNodeInfo node,String role,Rect box){
  int index=movingIndex274(role);if(index<0)return false;movingSeen274[index]++;
  if(addMarqueeNode274(s,node,role,box,0)){movingLive274[index]++;return true;}
  s.movingPending274=true;
  // Real moving pixels, never a frozen copy of the whole caption. Unlocked only.
  if(nativeEnabled())addMovingPixels275(s,role,box);
  else if(keyguard.isKeyguardLocked()){lockedNoCoordinates280++;lockedMarquee281(s,role,box);}
  return false;
 }
 private void addMovingPixels275(Scan s,String role,Rect r){
  if(!movingTitle(role)||r.width()<dp(20)||r.width()>dp(150)||r.height()<dp(12)||r.height()>dp(35))return;
  for(Target old:s.targets)if(old.marquee&&Rect.intersects(old.box,r))return;
  Target t=nativeTarget("marquee275:"+role,r,0,true);t.marquee=true;t.livePixels275=true;s.targets.add(t);s.candidates++;
 }
 private boolean addMarqueeNode274(Scan s,AccessibilityNodeInfo node,String role,Rect box,int depth){
  if(depth>3||!sys(node)||privateBranch(id(node),String.valueOf(node.getClassName()))||node.isPassword())return false;
  Rect actual=new Rect();node.getBoundsInScreen(actual);
  if(!node.isVisibleToUser()||!Rect.intersects(box,actual))return false;
  CharSequence raw=node.getText();String value=raw==null||raw.length()==0?role:raw.toString();
  if(value.equals(role)||validMarqueePart272(role,value)){
   RectF[] chars=characters(node,value,box,true);
   if(chars!=null){
    s.targets.removeIf(old->old.lockCandidate281&&Rect.intersects(old.box,box));
    for(Target old:s.targets)if(old.marquee&&Rect.intersects(old.box,box))return true;
    Target t=new Target(value,box,chars,0,false);t.marquee=true;s.targets.add(t);s.candidates++;marqueeLive271++;if(!value.equals(role))marqueePartial272++;return true;
   }
  }
  for(int i=0;i<Math.min(node.getChildCount(),12);i++){
   AccessibilityNodeInfo child=node.getChild(i);if(child==null)continue;
   try{Rect b=new Rect();child.getBoundsInScreen(b);if(box.contains(b)&&addMarqueeNode274(s,child,role,box,depth+1))return true;}finally{child.recycle();}
  }
  return false;
 }
 private RectF[] marqueeCharacters271(AccessibilityNodeInfo node,String value,Rect box){
  if(!movingTitle(value))return null;
  RectF[] direct=characters(node,value,box,true);
  if(direct!=null)return direct;
  return marqueeChild271(node,value,box,0);
 }
 private RectF[] marqueeChild271(AccessibilityNodeInfo parent,String value,Rect box,int depth){
  if(depth>=2||!sys(parent)||privateBranch(id(parent),String.valueOf(parent.getClassName())))return null;
  for(int i=0;i<Math.min(parent.getChildCount(),8);i++){
   AccessibilityNodeInfo child=parent.getChild(i);if(child==null)continue;
   try{
    if(!sys(child)||!child.isVisibleToUser()||privateBranch(id(child),String.valueOf(child.getClassName())))continue;
    Rect b=new Rect();child.getBoundsInScreen(b);
    if(!box.contains(b)||b.isEmpty())continue;
    CharSequence text=child.getText();
    if(text!=null&&value.contentEquals(text)){
     RectF[] live=characters(child,value,box,true);if(live!=null)return live;
    }
    RectF[] nested=marqueeChild271(child,value,box,depth+1);if(nested!=null)return nested;
   }finally{child.recycle();}
  }
  return null;
 }
 private RectF[] characters(AccessibilityNodeInfo n,String value,Rect box){return characters(n,value,box,false);}
 private RectF[] characters(AccessibilityNodeInfo n,String value,Rect box,boolean knownVirtual){
  if(Build.VERSION.SDK_INT<26)return null;
  try{
   String key=AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_KEY;
   if(!n.getAvailableExtraData().contains(key)&&!knownVirtual)return null;
   Bundle args=new Bundle();args.putInt(AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_ARG_START_INDEX,0);args.putInt(AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_ARG_LENGTH,value.length());
   if(!n.refreshWithExtraData(key,args))return null;
   CharSequence current=n.getText();
   if(current==null||!value.contentEquals(current)){
    if(!knownVirtual||current!=null&&current.length()>0)return null;
    String hint=knownCaption(n.getContentDescription());if(hint.isEmpty())hint=parentCaption(n,box,false);if(hint.isEmpty()&&movingTitle(value))hint=cardHint(n.getContentDescription());
    if(!hint.equals(value)&&!marqueeRole272(n,box).equals(value))return null;
   }
   android.os.Parcelable[] raw=n.getExtras().getParcelableArray(key);if(raw==null||raw.length<value.length())return null;
   RectF[] out=new RectF[value.length()];RectF allowed=new RectF(box);allowed.inset(-dp(2),-dp(2));
   int validChars=0;
    boolean partialMarquee=knownVirtual&&(movingTitle(value)||validMarqueePart272(marqueeRole272(n,box),value));
    for(int i=0;i<value.length();i++){if(Character.isWhitespace(value.charAt(i)))continue;
     if(!(raw[i] instanceof RectF)){if(partialMarquee)continue;return null;}
     RectF r=new RectF((RectF)raw[i]);
     boolean clippedLive=partialMarquee&&r.width()>0&&r.height()>0&&r.width()<=dp(48)&&r.height()<=dp(48)&&r.top>=allowed.top&&r.bottom<=allowed.bottom&&RectF.intersects(r,new RectF(box));
     if(r.width()<=0||r.height()<=0||!allowed.contains(r)&&!clippedLive){if(partialMarquee)continue;return null;}
     out[i]=r;validChars++;
    }
    if(partialMarquee&&validChars<2)return null;
   if(knownVirtual){
    // A native marquee can wrap once; actual character boxes, not guessed text, are authoritative.
    float prev=Float.NEGATIVE_INFINITY;int wraps=0;ArrayList<RectF> used=new ArrayList<>();
    for(RectF r:out)if(r!=null){if(r.left<prev-dp(1)&&++wraps>1)return null;for(RectF other:used){RectF overlap=new RectF(r);if(overlap.intersect(other)&&overlap.width()>Math.min(r.width(),other.width())*.5f)return null;}used.add(r);prev=r.left;}
   }
   return out;
  }catch(RuntimeException e){return null;}
 }
 private Target footerTarget(String value,Rect bounds,RectF[] chars){
   // Keep the crop inside the flat middle of the pill, never the rounded ends.
   // Use the same center-relative crop with or without accessibility character data.
   Paint measure=new Paint(Paint.ANTI_ALIAS_FLAG);measure.setTypeface(Typeface.create("sans-serif",Typeface.BOLD));measure.setTextSize(dp(16));
   boolean empty=emptyNotice(value);
   // Empty-state text is larger than the bottom buttons. Allow generous background margins
   // and use the current character center when the measured line is tightly bounded.
   int maxW=empty?Math.max(dp(84),Math.round(measure.measureText(value))+dp(28)):Math.round(measure.measureText(value))+dp(10);
   int w=Math.min(bounds.width(),maxW),h=Math.min(bounds.height(),dp(empty?28:21));
   int cx=bounds.centerX(),cy=bounds.centerY();
   if(empty&&chars!=null){RectF line=new RectF();for(RectF c:chars)if(c!=null)line.union(c);
    if(!line.isEmpty()&&line.width()<=w-dp(6)&&line.height()<=h&&Math.abs(line.centerX()-cx)<dp(12)&&Math.abs(line.centerY()-cy)<dp(5))cx=Math.round(line.centerX());
   }
   Rect crop=new Rect(cx-w/2,cy-h/2,cx+(w+1)/2,cy+(h+1)/2);
   Target t=new Target(value,crop,chars,0,true);
   t.maskId=(empty?"footer270-empty:":"footer269:")+value;t.tileKey=footerKey319(innerScreen306(),t.maskId,directionKey273(),nativeKey(t.maskId,crop));t.tileKey=footerCoverKey320(innerScreen306(),keyguard.isKeyguardLocked(),t.maskId,directionKey273(),t.tileKey);t.maskOnly=true;
   return t;
  }
  private boolean footerSafe(Scan s,Target t){
   if(!s.notice||s.credential||!t.notice||!footerRole(t.maskId)||!footerText(t.text)||t.box.width()*t.box.height()>50000)return false;
   if(!s.tileIcons.isEmpty())return false; // Never sample across mixed content.
   for(Target other:s.targets)if(!other.notice&&Rect.intersects(other.box,t.box))return false;
   for(Rect r:s.privateBounds)if(Rect.intersects(r,t.box))return false;
   return true;
  }
  private boolean mediaSafe277(Scan s,Target t){
   if((!s.notice&&!s.quick)||s.credential||!nativeEnabled()||t.box.width()*t.box.height()>50000)return false;
   String role=t.maskId;
   boolean fixed=role.startsWith("media-fixed275:")&&fixedMediaCaption275(role.substring("media-fixed275:".length()));
   boolean action=role.equals("media275:ActiveToggle")||role.equals("media275:Output")||role.equals("media275:AppIcon")||role.startsWith("media274:");
   if(!fixed&&!action)return false;
   boolean inside=false;for(Slot card:s.auxAnchors)if(card.id.equals("media-card275")&&card.bounds.contains(t.box)){inside=true;break;}
   if(!inside)return false;
   if(!fixed)for(Rect b:s.privateBounds)if(Rect.intersects(b,t.box))return false;
   return true;
  }
  private boolean mediaPanel277(Scan s){return s.targets.stream().anyMatch(t->mediaSafe277(s,t));}
  private boolean quickPanel273(Scan s){return s.quick&&!s.credential&&!s.tileIcons.isEmpty();}
 private boolean quickTarget273(Scan s,Target t){
  if(!quickPanel273(s)||t.notice||t.maskId.isEmpty())return false;
  if(t.livePixels275){if(!nativeEnabled()||t.box.width()*t.box.height()>50000)return false;
   // Explicitly verified fixed media caption is the sole exception to the metadata subtree exclusion.
   if(t.maskId.startsWith("media-fixed275:"))return fixedMediaCaption275(t.maskId.substring("media-fixed275:".length()));
   for(Rect b:s.privateBounds)if(Rect.intersects(b,t.box))return false;return true;}
  if(t.maskId.startsWith("media275:")){for(Rect b:s.privateBounds)if(Rect.intersects(b,t.box))return false;}
  if(t.marquee)return false;
  if(!s.notice)return true;
  if(t.box.width()*t.box.height()>50000)return false;
  for(Rect b:s.privateBounds)if(Rect.intersects(b,t.box))return false;
  String id=t.maskId;
  if(t.icon>0)return diskSafe(t)||id.startsWith("tile:TileIcon: custom(tw.rainbow.crystaltorch/.RainbowTorchTileService):")||id.startsWith("tile:TileIcon: custom(com.openai.chatgpt/com.openai.feature.voice.impl.quicktile.QuickTileService):")||id.startsWith("tile:TileIcon: custom(com.samsung.android.voc/.diagnosis.service.DiagnosticsTileService):");
  // No generic system text, arbitrary media title, or notification body.
  return id.startsWith("grid:TileIcon: ")&&diskSafe(t)||modeRole271(id)||id.startsWith("torch-status270:")&&torchStatus(t.text)||
    id.startsWith("card-sub279:")&&fixedSubtitle278(id.substring("card-sub279:".length()))||
    id.startsWith("idle-caption279:")&&idleCaption279(id.substring("idle-caption279:".length()))||
    Arrays.asList("label:WiFi","label:藍牙","label:Smart View","label:SmartThings","label:附近裝置","label:裝置操控","label:螢幕鏡射","label:sec_play_last_song_text:播放音樂","label:sec_play_last_song_text:Play music").contains(id);
 }
 private boolean footerPanelSafe(Scan s){
   for(Target t:s.targets)if(footerSafe(s,t))return true;
   return false;
  }
  // TEST301: reserve one eligible footer slot, not an entire one-second modulo window.
 static boolean chooseFooter301(boolean onlyFooter,boolean moving,int used,long elapsed){return onlyFooter||used<3&&elapsed>=(moving?3000:1200);}
 private void requestMasks(int window,Rect bounds,ArrayList<Target> wanted){
  if(!nativeEnabled()||pixelBusy||wanted.isEmpty())return;
  if(readbackBusy361)return;
  long now=SystemClock.uptimeMillis(),minute=now/60000L;
  if(minute!=pixelMinute){pixelMinute=minute;pixelRounds=0;}
  boolean footerRequest=wanted.stream().allMatch(t->t.notice);
  if(footerMinute!=minute){footerMinute=minute;footerRounds=0;}
  boolean liveRequest=wanted.stream().anyMatch(t->t.livePixels275);
  if(movingMinute275!=minute){movingMinute275=minute;movingRounds275=0;}
  if(liveRequest&&movingRounds275>=170){wanted.removeIf(t->t.livePixels275);liveRequest=false;if(wanted.isEmpty())return;}
  // During opening/rotation, let the existing clock/date engine settle before live capture.
  if(liveRequest&&now<fastUntil){
    wanted.removeIf(t->t.livePixels275&&!(t.marquee&&t.maskId.startsWith("marquee275:")&&movingIndex274(t.maskId.substring("marquee275:".length()))>=0));
    liveRequest=wanted.stream().anyMatch(t->t.livePixels275);
    if(liveRequest)torchFastSample303++;
    if(wanted.isEmpty())return;
   }
  // Faster only for unresolved allowlisted marquee labels; stationary text/media retain existing cadence.
  boolean tracking280=wanted.stream().anyMatch(t->t.marquee);
  boolean cover332=coverLandscape307()&&!footerRequest;
  long sampleGap332=coverSampleGap332(cover332,tracking280,liveRequest,tracking280?MOVING_SAMPLE_GAP280:liveRequest?LIVE_SAMPLE_GAP276:now<fastUntil?550:1000);
  long due301=Math.max(captureNotBefore298,Math.max(lastScreenshot292+MOVING_SAMPLE_GAP280,lastPixel+sampleGap332));
  if(now<due301){if(tracking280||cover332){deadlineScheduled301++;if(cover332)coverDeadline332++;schedule(due301-now);}return;}
  limitBatch361(wanted,now);
  if(liveRequest)movingRounds275++;
  if(footerRequest){if(footerRounds>=3||now-footerLastPixel<1200)return;footerRounds++;footerSlots301++;footerLastPixel=now;}
  else if(!liveRequest){if(pixelRounds>=12)return;pixelRounds++;}
  staticCapture335=wanted.stream().noneMatch(t->t.marquee||t.livePixels275||t.notice||t.maskId.startsWith("media"));final int serial=++pixelSerial;final String g=geometry;final int turn=rotation273();pixelBusy=true;lastPixel=now;lastScreenshot292=now;
  h.postDelayed(()->{if(pixelSerial==serial&&pixelBusy){pixelBusy=false;pixelSerial++;pixelStatus="像素取樣逾時";}},1800);
  try{service.takeScreenshotOfWindow(window,service.getMainExecutor(),new AccessibilityService.TakeScreenshotCallback(){
   @Override public void onFailure(int code){if(pixelSerial==serial){pixelBusy=false;if(code==3){captureInterval292++;intervalBackoff298++;captureNotBefore298=SystemClock.uptimeMillis()+MOVING_SAMPLE_GAP280;schedule(MOVING_SAMPLE_GAP280);}else captureOther292++;pixelStatus="視窗像素不可用 "+code;}}
   @Override public void onSuccess(AccessibilityService.ScreenshotResult result){
    long captureBegin360=SystemClock.uptimeMillis();android.hardware.HardwareBuffer buffer=result.getHardwareBuffer();boolean handed361=false;
    try{
     if(pixelSerial!=serial||!pixelBusy||!nativeEnabled()||!g.equals(geometryKey())||turn!=rotation273())return;
     long validateStart361=SystemClock.uptimeMillis();HashSet<String> freshTargets=freshTargets361(window,bounds,wanted);
     validateMax361=Math.max(validateMax361,SystemClock.uptimeMillis()-validateStart361);
     if(freshTargets==null){for(Target t:wanted)if(t.marquee)dropMarquee280(t.maskKey);pixelStatus="面板已變更／取消";return;}
     ArrayList<Target> approved361=new ArrayList<>();ArrayList<Rect> regions361=new ArrayList<>();
     for(Target t:wanted){
      if(!liveMaskKeys.contains(t.maskKey)||!nativeEnabled()||t.marquee&&!t.livePixels275||t.clipTop!=Integer.MIN_VALUE||t.clipBottom!=Integer.MAX_VALUE)continue;
      if(!freshTargets.contains(identity(t))){movedRejected++;if(t.marquee)dropMarquee280(t.maskKey);continue;}
      Rect b=new Rect(t.box);b.offset(-bounds.left,-bounds.top);
      if(b.left<0||b.top<0||b.right>bounds.width()||b.bottom>bounds.height()||b.width()<=0||b.height()<=0||b.width()*b.height()>50000)continue;
      approved361.add(t);regions361.add(b);
     }
     if(approved361.isEmpty())return;
     final long revision361=epoch361,mainBefore361=SystemClock.uptimeMillis()-captureBegin360,stamp361=result.getTimestamp();
     pixelWorker361.execute(()->{
      long workerStart361=SystemClock.uptimeMillis();Bitmap hw=null;ArrayList<int[]> pixels361=new ArrayList<>();
      try{
       android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
       if(pixelSerial==serial&&!keyguard.isKeyguardLocked()){
        hw=Bitmap.wrapHardwareBuffer(buffer,result.getColorSpace());
        if(hw!=null&&hw.getWidth()==bounds.width()&&hw.getHeight()==bounds.height()){
         for(Rect b:regions361){
          if(pixelSerial!=serial||keyguard.isKeyguardLocked())break;
          int[] px=new int[b.width()*b.height()];Bitmap region=null,local=null;
          try{region=Bitmap.createBitmap(hw,b.left,b.top,b.width(),b.height());local=region.copy(Bitmap.Config.ARGB_8888,false);if(local==null){pixels361.add(null);continue;}local.getPixels(px,0,b.width(),0,0,b.width(),b.height());pixels361.add(px);}
          finally{if(local!=null&&local!=region)local.recycle();if(region!=null&&region!=hw)region.recycle();}
         }
        }
       }
      }catch(RuntimeException|OutOfMemoryError ignored){pixels361.clear();}
      finally{if(hw!=null)hw.recycle();buffer.close();}
      long workerMs361=SystemClock.uptimeMillis()-workerStart361;
      h.post(()->finishReadback361(serial,g,turn,window,bounds,wanted,approved361,regions361,pixels361,revision361,mainBefore361,stamp361,workerMs361));
     });
     handed361=true;readbackBusy361=true;
    }catch(RuntimeException|OutOfMemoryError ex){pixelStatus="像素辨識未完成／保留原廠";}
    finally{if(!handed361){buffer.close();if(pixelSerial==serial)pixelBusy=false;}long mainMs361=SystemClock.uptimeMillis()-captureBegin360;captureLast360=mainMs361;captureMax360=Math.max(captureMax360,mainMs361);captureResume361=Math.max(captureResume361,SystemClock.uptimeMillis()+rest361(mainMs361));}
   }
  });}catch(RuntimeException e){pixelBusy=false;pixelStatus="像素取樣未支援";}
 }
 private HashSet<String> freshTargets361(int window,Rect bounds,ArrayList<Target> wanted){
  boolean valid=false;HashSet<String> freshTargets=new HashSet<>();
     for(AccessibilityWindowInfo win:service.getWindows()){
      if(win.getId()!=window||!(win.isActive()||win.isFocused()))continue;
      Rect fresh=new Rect();win.getBoundsInScreen(fresh);if(!fresh.equals(bounds))continue;
      AccessibilityNodeInfo root=win.getRoot();if(root==null)continue;
      try{if(!sys(root))continue;Rect scr=wm.getCurrentWindowMetrics().getBounds();Scan scan=new Scan();scan(root,scr,fresh,scan,false,false,false,false,0);
       boolean footerSample=wanted.stream().allMatch(t->t.notice);
        resolveCurrent(scan,scr,fresh,false);
        valid=footerSample?footerPanelSafe(scan):quickPanel273(scan)||mediaPanel277(scan);
        if(valid){for(Target t:scan.targets)if(!outsideVisibleHeader(scan,t)){if(footerSample?footerSafe(scan,t):quickTarget273(scan,t)||mediaSafe277(scan,t))freshTargets.add(identity(t));}}
      }finally{clearCaption362();root.recycle();}
     }
  return valid?freshTargets:null;
 }
 private void finishReadback361(int serial,String g,int turn,int window,Rect bounds,ArrayList<Target> wanted,ArrayList<Target> approved361,ArrayList<Rect> regions361,ArrayList<int[]> pixels361,long revision361,long mainBefore361,long stamp361,long workerMs361){
  long applyStart361=SystemClock.uptimeMillis();readbackBusy361=false;readbackCount361++;readbackMax361=Math.max(readbackMax361,workerMs361);
  try{
   if(pixelSerial!=serial||!pixelBusy||!nativeEnabled()||!g.equals(geometryKey())||turn!=rotation273()||pixels361.size()!=approved361.size()){staleReadback361++;return;}
   // If the window emitted any update during worker readback, repeat the exact native safety scan before publication.
   HashSet<String> freshTargets=null;
   if(revision361!=epoch361){long start361=SystemClock.uptimeMillis();freshTargets=freshTargets361(window,bounds,wanted);validateMax361=Math.max(validateMax361,SystemClock.uptimeMillis()-start361);if(freshTargets==null){staleReadback361++;return;}}
   int ok=0;
   for(int i361=0;i361<approved361.size();i361++){
    Target t=approved361.get(i361);Rect b=regions361.get(i361);int[] px=pixels361.get(i361);
    if(px==null||!liveMaskKeys.contains(t.maskKey)||!nativeEnabled()||t.marquee&&!t.livePixels275||t.clipTop!=Integer.MIN_VALUE||t.clipBottom!=Integer.MAX_VALUE)continue;
    if(freshTargets!=null&&!freshTargets.contains(identity(t))){movedRejected++;if(t.marquee)dropMarquee280(t.maskKey);continue;}
      boolean round=t.maskId.contains("AllShareCast")||t.maskId.contains("LifestyleMode")||t.maskId.contains("Aux_NearbyDevices")||t.maskId.contains("Aux_DeviceControl");
       Bitmap mask=(t.livePixels275||t.maskId.startsWith("media275:"))?liveMask275(t,px,b.width(),b.height()):t.icon>0?extractTileInk(px,b.width(),b.height(),round):t.notice?extractFooterInk(px,b.width(),b.height()):modeRole271(t.maskId)?extractMode271(px,b.width(),b.height()):(t.maskId.startsWith("card-sub279:")||t.maskId.startsWith("idle-caption279:"))?subtitleMask278(px,b.width(),b.height()):extractInk(px,b.width(),b.height(),false);
       if(mask==null&&t.maskId.startsWith("card-sub279:")&&fixedSubtitle278(t.maskId.substring("card-sub279:".length()))&&Math.min(wm.getCurrentWindowMetrics().getBounds().width(),wm.getCurrentWindowMetrics().getBounds().height())>=dp(600)){
          int[] gray=graySubtitle303(px,b.width(),b.height());
          if(gray!=null){mask=Bitmap.createBitmap(gray,b.width(),b.height(),Bitmap.Config.ARGB_8888);subtitleGray303++;}
          else subtitleGrayReject303++;
        }
        if(mask!=null){
          if(gridRole290(t.maskId)&&!gridMask290(mask)){gridFragment290++;mask.recycle();continue;}
         if(t.livePixels275){
         if(t.marquee){
          marqueePixels275++;
          long stamp=stamp361,age=SystemClock.uptimeMillis()-stamp;
          if(age<0||age>250){mask.recycle();movingUnverified280++;continue;}
          Ink current=new Ink(mask,stamp),probe=marqueeProbe276.put(t.maskKey,current);
          long elapsed=probe==null?0:stamp-probe.at;
          int role298=movingIndex274(t.maskId.substring("marquee275:".length()));
          if(role298>=0){freshRole298[role298]++;if((freshRole298[role298]-1)%6==0){fitChecked300[role298]++;if(lockMaskFits299(t,mask,fitFailed300))fitPassed300[role298]++;inspectCaption301(t,mask,role298);}if(elapsed>0&&elapsed<=2200){maxGap298[role298]=Math.max(maxGap298[role298],elapsed);if(elapsed>marqueeTtl280(t.maskKey))gapRole298[role298]++;}}
          if(probe==null||elapsed<=0||elapsed>850){motionStreak298.remove(t.maskKey);marqueeStable277.put(t.maskKey,0);stableSince281.remove(t.maskKey);marqueeVelocity280.put(t.maskKey,0f);freshFirst283++;}
          else if(sameGlyph276(probe.bitmap,mask)){
           int streak=marqueeStable277.getOrDefault(t.maskKey,0)+1;marqueeStable277.put(t.maskKey,Math.min(3,streak));
           marqueeVelocity280.put(t.maskKey,0f);motionStreak298.remove(t.maskKey);stableMarquee276++;
           long since=stableSince281.computeIfAbsent(t.maskKey,k->probe.at);
           if(role298>=0)stableLongest302[role298]=Math.max(stableLongest302[role298],stamp-since);
           if(coverCaption307(role298)&&coverLearnAllowed307(streak,stamp-since,movingFamilies299.contains(settledFamily283(t.maskId,t.box)),lockMaskFits288(t,mask,false))){String ck=settledKey281(t.maskId,t.box);coverRecent307.put(ck,current);coverLearn307[role298]++;while(coverRecent307.size()>12)coverRecent307.remove(coverRecent307.keySet().iterator().next());}
           if(streak>=2&&stamp-since>=learnTime308(captionScope308(role298))){if(captionScope308(role298)&&stamp-since<SETTLE281&&lockMaskFits288(t,mask,false))earlyLearn308[role298]++;learnSettled281(t,current);}
          }else{
           if(coverCaption307(role298))coverRecent307.remove(settledKey281(t.maskId,t.box));
           marqueeStable277.put(t.maskKey,0);stableSince281.remove(t.maskKey);
           long matchStart300=SystemClock.uptimeMillis();int shift=horizontalShift280(probe.bitmap,mask);matchMaxMs300=Math.max(matchMaxMs300,SystemClock.uptimeMillis()-matchStart300);matchCount300++;
           if(shift==0){marqueeVelocity280.put(t.maskKey,0f);motionStreak298.remove(t.maskKey);movingUnverified280++;freshUnmatched283++;}
           else{float next=shift/(float)elapsed,prior=marqueeVelocity280.getOrDefault(t.maskKey,0f);int streak=consistentMotion298(prior,next)?Math.min(3,motionStreak298.getOrDefault(t.maskKey,1)+1):1;motionStreak298.put(t.maskKey,streak);marqueeVelocity280.put(t.maskKey,next);if(streak>=2&&role298>=0){consistentRole298[role298]++;rememberMoving299(t,role298);}movingAccepted280++;}
          }
          verifyCaption314(t,current,role298);liveSeen304.add(t.maskKey);masks.put(t.maskKey,current);publishMarquee280(t.maskKey,current);int index=movingIndex274(t.maskId.substring("marquee275:".length()));if(index>=0)liveDraw281[index]++;ok++;continue;
         }else mediaPixel275++;
         masks.put(t.maskKey,new Ink(mask));ok++;continue;
        }
        if(t.maskId.startsWith("media275:"))mediaPixel275++;if(modeRole271(t.maskId))modeSampled272++;
        Ink prior=t.tileKey.isEmpty()?masks.get(t.maskKey):cachedInk(t);
        if(t.icon>0&&(!fullCardMask(t.maskId,mask)||t.bundled&&!compatibleWithBundled(t,mask)||!t.bundled&&prior!=null&&!coverageCompatible(prior.bitmap,mask))){partialRejected++;mask.recycle();continue;}
        Ink ink=new Ink(mask);masks.put(t.maskKey,ink);if(!t.tileKey.isEmpty()){tileMasks.put(t.tileKey,ink);rememberShared(t,ink);saveInk(t,mask);}if(t.notice){footerSaved++;if(t.tileKey.startsWith("footer319|"))footerFresh319++;}ok++;
       }else if(t.livePixels275){if(t.marquee){marqueeReject275++;/* A single failed sample must not reset the previous verified glyph, velocity or stable streak. */}else masks.remove(t.maskKey);}else if(t.icon>0)partialRejected++;
     }
     while(masks.size()>96)masks.remove(masks.keySet().iterator().next());
     while(marqueeProbe276.size()>12)marqueeProbe276.remove(marqueeProbe276.keySet().iterator().next());
     while(tileMasks.size()>320)tileMasks.remove(tileMasks.keySet().iterator().next());
     pixelStatus="原廠輪廓 "+ok+"/"+wanted.size()+"（解鎖快速設定／本機暫存）";
     schedule(30);
  }catch(RuntimeException|OutOfMemoryError ex){pixelStatus="像素辨識未完成／保留原廠";}
  finally{if(pixelSerial==serial)pixelBusy=false;long ms361=SystemClock.uptimeMillis()-applyStart361;applyMax361=Math.max(applyMax361,ms361);captureLast360=Math.max(mainBefore361,ms361);captureMax360=Math.max(captureMax360,captureLast360);captureResume361=Math.max(captureResume361,SystemClock.uptimeMillis()+rest361(ms361));for(int[] px:pixels361)if(px!=null)Arrays.fill(px,0);}
 }
 // Moving masks are ephemeral, and are never reused on the lock screen.
 private long marqueeTtl280(String key){return marqueeLifetime298(marqueeStable277.getOrDefault(key,0),motionStreak298.getOrDefault(key,0),marqueeVelocity280.getOrDefault(key,0f));}
 static long marqueeLifetime298(int stable,int motion,float velocity){return stable>=2?1050L:velocity==0f?520L:motion>=2?780L:650L;}
 static boolean consistentMotion298(float previous,float next){return previous*next>0f&&Math.abs(previous-next)<=Math.max(.012f,Math.abs(next)*.30f);}
  // TEST288: fade only the overlay, never change the global gradient phase or native text.
  static float marqueeOpacity288(long age,long ttl,float velocity){
   if(age<0||age>=ttl)return 0f;
   float time=Math.min(1f,(ttl-age)/120f),distance=Math.abs(velocity)*age;
   float motion=velocity==0f?1f:Math.max(0f,Math.min(1f,(32f-distance)/8f));
   return Math.min(time,motion);
  }
  static float marqueeShift288(long age,float velocity){return Math.max(-32f,Math.min(32f,velocity*Math.max(0L,age)));}
 private void attachMarquee280(Target t,Ink ink){
  t.mask=ink==null?null:ink.bitmap;t.maskAt275=ink==null?0:ink.at;
  t.motionDraw309=ink!=null&&smoothMotion309(t);t.ttl280=captionTtl309(t,ink);if(t.motionDraw309){int role=movingIndex274(t.maskId.substring("marquee275:".length()));if(marqueeVelocity280.getOrDefault(t.maskKey,0f)==0f)pauseHold309[role]++;else movingHold309[role]++;}if(t.ttl280>marqueeTtl280(t.maskKey)){int i=movingIndex274(t.maskId.substring("marquee275:".length()));if(i>=0)smoothHold308[i]++;}t.velocity280=marqueeVelocity280.getOrDefault(t.maskKey,0f);
 }
 private void publishMarquee280(String key,Ink ink){
  if(layer==null)return;
  for(Target t:layer.targets){if(t.marquee&&t.livePixels275&&key.equals(t.maskKey))attachMarquee280(t,ink);else if(t.independent310&&key.equals(t.maskKey)&&nativeEnabled()){Ink verified=verifiedCaptions314.get(key);if(ink==null||verified==null||!captionFresh314(SystemClock.uptimeMillis(),verified.at,false)){t.mask=null;t.maskAt275=0;}else{t.mask=verified.bitmap;t.maskAt275=verified.at;}}}
  layer.invalidate();
 }
 private void dropMarquee280(String key){verifiedCaptions314.remove(key);captionBridge315.remove(key);if(innerScreen306()||coverLandscape307())captionVeto316.add(key);masks.remove(key);marqueeProbe276.remove(key);marqueeStable277.remove(key);marqueeVelocity280.remove(key);motionStreak298.remove(key);stableSince281.remove(key);publishMarquee280(key,null);}
 // Compare only the extracted foreground alpha. Allow horizontal translation and clipping;
 // reject a weak or ambiguous match rather than painting a guessed moving string.
 private static int horizontalShift280(Bitmap a,Bitmap b){
  int w=a.getWidth(),h=a.getHeight();if(w!=b.getWidth()||h!=b.getHeight()||w*h>50000)return 0;
  int[] x=new int[w*h],y=new int[w*h];a.getPixels(x,0,w,0,0,w,h);b.getPixels(y,0,w,0,0,w,h);
  return horizontalShift280(x,y,w,h);
 }
 // TEST300: exact same overlap scores, packed 64 foreground pixels per word.
 static int horizontalShift280(int[] x,int[] y,int w,int h){
  if(w<12||h<12||w*h>50000||x.length!=w*h||y.length!=w*h)return 0;
  int words=(w+63)/64;
  long[] a=new long[words*h],b=new long[words*h];
  for(int row=0;row<h;row++)for(int col=0;col<w;col++){
   int index=row*words+(col>>>6);long bit=1L<<(col&63);
   if((x[row*w+col]>>>24)>=120)a[index]|=bit;
   if((y[row*w+col]>>>24)>=120)b[index]|=bit;
  }
  int limit=Math.min(w/3,48),bestShift=0;float best=0,second=0;
  for(int dx=-limit;dx<=limit;dx++){
   int both=0,union=0,old=0,fresh=0;
   int from=Math.max(0,dx),to=Math.min(w,w+dx);
   for(int k=from>>>6;k<=(to-1)>>>6;k++){
    int base=k*64,lo=Math.max(0,from-base),hi=Math.min(64,to-base);
    long valid=(-1L<<lo)&(-1L>>>(64-hi));
    int source=base-dx,q=Math.floorDiv(source,64),bit=source&63;
    for(int row=0;row<h;row++){
     int offset=row*words;
     long u=(q>=0&&q<words?a[offset+q]:0L)>>>bit;
     if(bit!=0&&q+1>=0&&q+1<words)u|=a[offset+q+1]<<(64-bit);
     u&=valid;long v=b[offset+k]&valid;
     old+=Long.bitCount(u);fresh+=Long.bitCount(v);both+=Long.bitCount(u&v);union+=Long.bitCount(u|v);
    }
   }
   if(both<12||union==0||both<Math.max(old,fresh)*.70f)continue;
   float score=both/(float)union;
   if(score>best){second=best;best=score;bestShift=dx;}else if(score>second)second=score;
  }
  return best>=.78f&&best-second>=.045f?bestShift:0;
 }
 // Compare only verified glyph alpha, never store or compare underlying screen pixels.
 private static boolean sameGlyph276(Bitmap a,Bitmap b){
  int w=a.getWidth(),h=a.getHeight();if(w!=b.getWidth()||h!=b.getHeight()||w*h>50000)return false;
  int[] x=new int[w*h],y=new int[w*h];a.getPixels(x,0,w,0,0,w,h);b.getPixels(y,0,w,0,0,w,h);
  int union=0,different=0;for(int i=0;i<x.length;i++){boolean u=(x[i]>>>24)>=120,v=(y[i]>>>24)>=120;if(u||v)union++;if(u!=v)different++;}
  return union>=10&&different*100<=union*5;
 }
 // Fresh alpha only, never persisted. Moving captions may legitimately touch horizontal edges.
 private Bitmap liveMask275(Target t,int[] px,int w,int h){
  int[] out=liveAlpha275(px,w,h,t.marquee);if(out==null&&t.marquee){int[] alternate=fixedCaptionAlpha271(px,w,h,false);if(fixedCaptionComplete279(alternate,w,h))out=alternate;}if(out==null&&t.marquee&&t.maskId.equals("marquee275:SmartThings")){out=edgeAlpha282(px,w,h);if(out!=null)edgeAccepted282[2]++;}if(out==null)return null;
  if(t.icon>0&&!mediaShape275(out,w,h,t.maskId.substring(t.maskId.lastIndexOf(':')+1)))return null;
  return Bitmap.createBitmap(out,w,h,Bitmap.Config.ARGB_8888);
 }
 // TEST282: tolerate a cropped right-hand letter and isolated background gradients.
 static int[] edgeAlpha282(int[] px,int w,int h){
  if(w<12||h<12||px.length!=w*h||w*h>50000)return null;
  int pad=Math.max(2,h/12),bad=0,count=0,minX=w,maxX=-1,minY=h,maxY=-1;
  int[] out=new int[px.length];
  for(int x=0;x<w;x++){
   int top=0,bottom=0;for(int y=0;y<pad;y++){top+=minRgb(px[y*w+x]);bottom+=minRgb(px[(h-1-y)*w+x]);}top/=pad;bottom/=pad;
   if(Math.abs(top-bottom)>65||top>145||bottom>145){bad++;continue;}
   for(int y=pad;y<h-pad;y++){
    int v=px[y*w+x],lo=minRgb(v),hi=Math.max((v>>>16)&255,Math.max((v>>>8)&255,v&255)),bg=(top*(h-1-y)+bottom*y)/(h-1),diff=lo-bg;
    if(hi-lo>45||diff<24||lo<78)continue;
    int a=Math.min(255,diff*5);out[y*w+x]=(a<<24)|0xffffff;
    if(a>=120){count++;minX=Math.min(minX,x);maxX=Math.max(maxX,x);minY=Math.min(minY,y);maxY=Math.max(maxY,y);}
   }
  }
  if(bad>w*.12f||count<Math.max(12,w*h/100)||count>w*h*.42f||maxX-minX<w*.20f||maxY-minY<h*.30f||maxY-minY>h*.84f)return null;
  return out;
 }
 static int[] liveAlpha275(int[] px,int w,int h,boolean moving){
  if(w<12||h<12||px.length!=w*h||w*h>50000)return null;
  int pad=Math.max(2,moving?h/16:h/10),count=0,minY=h,maxY=-1,minX=w,maxX=-1;int[] out=new int[px.length];
  for(int x=0;x<w;x++){
   int top=0,bottom=0;for(int y=0;y<pad;y++){top+=minRgb(px[y*w+x]);bottom+=minRgb(px[(h-1-y)*w+x]);}top/=pad;bottom/=pad;
   if(Math.abs(top-bottom)>65)return null;
   for(int y=0;y<h;y++){
    int v=px[y*w+x],lo=minRgb(v),hi=Math.max((v>>>16)&255,Math.max((v>>>8)&255,v&255)),bg=(top*(h-1-y)+bottom*y)/(h-1);
    int diff=lo-bg;if(hi-lo>50||diff<24||lo<75)continue;
    if(y<pad||y>=h-pad||!moving&&(x<2||x>=w-2)){if(diff>55)return null;continue;}
    int a=Math.min(255,diff*5);out[y*w+x]=(a<<24)|0xffffff;
    if(a>=120){count++;minY=Math.min(minY,y);maxY=Math.max(maxY,y);minX=Math.min(minX,x);maxX=Math.max(maxX,x);}
   }
  }
  if(count<Math.max(10,w*h/100)||count>w*h*.45f||maxY-minY<h*.20f||maxY-minY>h*.84f||maxX-minX<3)return null;
  return out;
 }
 static boolean mediaShape275(int[] a,int w,int h,String role){
  int x0=w,x1=-1,y0=h,y1=-1,n=0;for(int y=0;y<h;y++)for(int x=0;x<w;x++)if((a[y*w+x]>>>24)>=120){n++;x0=Math.min(x0,x);x1=Math.max(x1,x);y0=Math.min(y0,y);y1=Math.max(y1,y);}
  if(n<12||x1-x0<w*.18f||y1-y0<h*.22f||x1-x0>w*.84f||y1-y0>h*.84f||Math.abs((x0+x1)*.5f-w*.5f)>w*.16f||Math.abs((y0+y1)*.5f-h*.5f)>h*.16f)return false;
  if(role.equals("Output")||role.equals("AppIcon"))return true;
  int mid=(x0+x1)/2,blank=0;for(int y=y0;y<=y1;y++)if((a[y*w+mid]>>>24)<120)blank++;
  int left=0,right=0;for(int y=y0;y<=y1;y++)for(int x=x0;x<=x1;x++)if((a[y*w+x]>>>24)>=120){if(x<mid)left++;else right++;}
  if(role.equals("ActiveToggle")&&blank>(y1-y0)*.7f)return Math.min(left,right)>Math.max(left,right)*.55f; // pause bars
  int first=0,last=0,cy=(y0+y1)/2;for(int y=y0;y<=y1;y++){if((a[y*w+x0+1]>>>24)>=120)first++;if((a[y*w+x1-1]>>>24)>=120)last++;}
  int center=0;for(int x=x0;x<=x1;x++)if((a[cy*w+x]>>>24)>=120)center++;
  if(center<(x1-x0)*.40f)return false;
  if(role.equals("Previous"))return first>=(y1-y0)*.55f;
  if(role.equals("Next"))return last>=(y1-y0)*.55f;
  return first>last*1.3f&&first>=(y1-y0)*.35f;
 }
 // Tile masks are sampled inside the existing button, not its circular background.
 // Both light-on-dark and dark-on-light glyphs use the same local contrast test.
 private static Bitmap extractTileInk(int[] px,int w,int h,boolean round){
  if(w<12||h<12)return null;
  int[] rs=new int[w*h],gs=new int[w*h],bs=new int[w*h];int n=0;
  for(int y=0;y<h;y++)for(int x=0;x<w;x++)if(x<3||x>=w-3||y<3||y>=h-3){
   int v=px[y*w+x];rs[n]=Color.red(v);gs[n]=Color.green(v);bs[n]=Color.blue(v);n++;
  }
  if(n==0)return null;Arrays.sort(rs,0,n);Arrays.sort(gs,0,n);Arrays.sort(bs,0,n);
  int br=rs[n/2],bg=gs[n/2],bb=bs[n/2],count=0,edge=0,minX=w,minY=h,maxX=-1,maxY=-1;
  int[] out=new int[w*h];
  for(int y=0;y<h;y++)for(int x=0;x<w;x++){
   int v=px[y*w+x];if(Color.alpha(v)<100)continue;
   int dr=Math.abs(Color.red(v)-br),dg=Math.abs(Color.green(v)-bg),db=Math.abs(Color.blue(v)-bb);
   int contrast=Math.max(dr,Math.max(dg,db));
   if(contrast<(round?13:22)||dr+dg+db<(round?26:43))continue;
   count++;if(x<2||x>=w-2||y<2||y>=h-2)edge++;
   minX=Math.min(minX,x);maxX=Math.max(maxX,x);minY=Math.min(minY,y);maxY=Math.max(maxY,y);
   out[y*w+x]=(Math.min(255,Math.max(0,(contrast-(round?5:10))*(round?22:16)))<<24)|0xffffff;
  }
  if(count<Math.max(10,w*h/65)||count>w*h*.65f||edge>Math.max(5,count/10)||maxX-minX<4||maxY-minY<4)return null;
  if(Math.abs((minX+maxX)*.5f-w*.5f)>w*.20f||Math.abs((minY+maxY)*.5f-h*.5f)>h*.20f)return null;
   if(round&&(maxY-minY<h*.43f||maxX-minX<w*.43f||minY>=h*.43f||maxY<=h*.57f))return null;
  return Bitmap.createBitmap(out,w,h,Bitmap.Config.ARGB_8888);
 }
 // TEST362: an alpha mask's generation changes when its pixels change.
 private static final class Coverage362 {
  final int generation;final int[] values;
  Coverage362(int g,int[] v){generation=g;values=v;}
 }
 private static final WeakHashMap<Bitmap,Coverage362> coverageCache362=new WeakHashMap<>();
 private static int[] maskCoverage(Bitmap b){
  int generation=b.getGenerationId();Coverage362 old=coverageCache362.get(b);
  if(old!=null&&old.generation==generation)return old.values;
  int[] values=computeCoverage362(b);
  if(coverageCache362.size()>=640)coverageCache362.clear();
  coverageCache362.put(b,new Coverage362(generation,values));return values;
 }
 private static int[] computeCoverage362(Bitmap b){
   int w=b.getWidth(),h=b.getHeight(),n=0,top=0,bottom=0,left=0,right=0;
   int minX=w,minY=h,maxX=-1,maxY=-1;
   int[] a=new int[w*h];b.getPixels(a,0,w,0,0,w,h);
   for(int y=0;y<h;y++)for(int x=0;x<w;x++)if(Color.alpha(a[y*w+x])>=96){
    n++;if(y<h/2)top++;else bottom++;if(x<w/2)left++;else right++;
    minX=Math.min(minX,x);minY=Math.min(minY,y);maxX=Math.max(maxX,x);maxY=Math.max(maxY,y);
   }
   return new int[]{n,top,bottom,left,right,minX,minY,maxX,maxY};
 }
 private boolean compatibleWithBundled(Target t,Bitmap candidate){
   if(t.mask==null||candidate==null)return false;
   Bitmap scaled=Bitmap.createScaledBitmap(t.mask,candidate.getWidth(),candidate.getHeight(),true);
   try{return coverageCompatible(scaled,candidate)&&fullCardMask(t.maskId,candidate);}
   finally{if(scaled!=t.mask)scaled.recycle();}
  }
  private static boolean coverageCompatible(Bitmap old,Bitmap candidate){
   if(old.getWidth()!=candidate.getWidth()||old.getHeight()!=candidate.getHeight())return false;
   int[] a=maskCoverage(old),b=maskCoverage(candidate);
   if(a[0]<10||b[0]<a[0]*.78f)return false;
   for(int i=1;i<=4;i++)if(a[i]>=12&&b[i]<a[i]*.60f)return false;
   if(b[5]>a[5]+3||b[6]>a[6]+3||b[7]<a[7]-3||b[8]<a[8]-3)return false;
   return true;
 }
 private Rect tileInkBounds(Slot slot){
  Rect b=new Rect(slot.bounds);
  if(slot.id.startsWith("TileIcon:")&&!slot.id.startsWith("TileIcon: Aux_")&&Math.min(b.width(),b.height())>=dp(34)){
   b.inset(Math.round(b.width()*.17f),Math.round(b.height()*.17f));
  }
  return b;
 }
 private static int inkClass(int v,int bg,boolean icon){
  if(Color.alpha(v)<100)return 0;
  int r=Color.red(v),g=Color.green(v),b=Color.blue(v),lo=Math.min(r,Math.min(g,b)),hi=Math.max(r,Math.max(g,b));
  if(lo>=Math.max(100,bg+20)&&hi-lo<=48)return 1;
  if(!icon)return 0;
  if(g>=135&&g-r>=35&&g-b>=45)return 2;
  if(b>=145&&b-r>=35&&b-g>=28)return 3;
  return 0;
 }
 private static Bitmap extractFooterInk(int[] px,int w,int h){
  int[] out=footerAlpha(px,w,h);
  return out==null?null:Bitmap.createBitmap(out,w,h,Bitmap.Config.ARGB_8888);
 }
 // Pure alpha extraction: local row background, neutral bright original text,
 // no edge-connected components, no rounded pill background.
 static int[] footerAlpha(int[] px,int w,int h){return fixedCaptionAlpha271(px,w,h,true);}
 static int[] fixedCaptionAlpha271(int[] px,int w,int h,boolean centered){
  if(w<12||h<12||px.length!=w*h)return null;
  int[] delta=new int[px.length];int peak=0;
  int pad=Math.max(2,w/(centered?20:30));
  int[] side=new int[2*h];
  for(int y=0;y<h;y++){
   for(int x=0;x<pad;x++){side[y]+=minRgb(px[y*w+x]);side[h+y]+=minRgb(px[y*w+w-1-x]);}
   side[y]/=pad;side[h+y]/=pad;
  }
  int[] sorted=side.clone();Arrays.sort(sorted);int base=sorted[h];
  for(int v:side)if(v>=100&&v>base+45)return null;
  for(int y=0;y<h;y++){
   int left=0,right=0;
   for(int x=0;x<pad;x++){left+=minRgb(px[y*w+x]);right+=minRgb(px[y*w+w-1-x]);}
   left/=pad;right/=pad;
   for(int x=0;x<w;x++){
    int v=px[y*w+x],lo=minRgb(v),hi=Math.max((v>>>16)&255,Math.max((v>>>8)&255,v&255));
    int bg=(left*(w-1-x)+right*x)/(w-1);
    if(hi-lo>42||lo<Math.max(78,bg+18))continue;
    int d=lo-bg;delta[y*w+x]=d;peak=Math.max(peak,d);
   }
  }
  if(peak<45)return null;
  int[] out=new int[px.length];int count=0,minX=w,minY=h,maxX=-1,maxY=-1;
  for(int y=0;y<h;y++)for(int x=0;x<w;x++){
   int d=delta[y*w+x];if(d<Math.max(18,peak/7))continue;
   int alpha=Math.min(255,Math.round(d*255f/Math.max(1,peak-12)));
   // A bright border means the crop is contaminated or the glyph is clipped.
   if(x<pad||x>=w-pad||y<2||y>=h-2){if(alpha>=80)return null;continue;}
   out[y*w+x]=(alpha<<24)|0xffffff;
   if(alpha>=96){count++;minX=Math.min(minX,x);maxX=Math.max(maxX,x);minY=Math.min(minY,y);maxY=Math.max(maxY,y);}
  }
  if(count<Math.max(12,w*h/90)||count>w*h*.48f||maxX-minX<w*.30f||maxY-minY<h*.28f||centered&&Math.abs((minX+maxX)*.5f-w*.5f)>w*.12f||Math.abs((minY+maxY)*.5f-h*.5f)>h*.18f)return null;
  return out;
 }
 // Mode is a short left-aligned fixed caption. Preserve soft edges, reject background / clipped samples.
 private static Bitmap extractMode271(int[] px,int w,int h){
  int[] out=modeAlpha272(px,w,h);
  return out==null?null:Bitmap.createBitmap(out,w,h,Bitmap.Config.ARGB_8888);
 }
 // Exact mode label has tight horizontal advance bounds. Background is estimated from
 // blank top/bottom rows instead of sides that can touch native glyph strokes.
 static int[] modeAlpha272(int[] px,int w,int h){
  if(w<16||h<16||px.length!=w*h)return null;
  int pad=Math.max(2,h/12),peak=0;int[] delta=new int[px.length];
  for(int x=0;x<w;x++){
   int top=0,bottom=0;for(int y=0;y<pad;y++){top+=minRgb(px[y*w+x]);bottom+=minRgb(px[(h-1-y)*w+x]);}top/=pad;bottom/=pad;
   if(top>130||bottom>130||Math.abs(top-bottom)>65)return null;
   for(int y=0;y<h;y++){
    int v=px[y*w+x],lo=minRgb(v),hi=Math.max((v>>>16)&255,Math.max((v>>>8)&255,v&255));
    int bg=(top*(h-1-y)+bottom*y)/(h-1);if(hi-lo>46||lo<Math.max(70,bg+18))continue;
    int d=lo-bg;delta[y*w+x]=d;peak=Math.max(peak,d);
   }
  }
  if(peak<55)return null;int[] out=new int[px.length];
  for(int y=0;y<h;y++)for(int x=0;x<w;x++){
   int d=delta[y*w+x];if(d<Math.max(18,peak/7))continue;
   int a=Math.min(255,Math.round(d*255f/Math.max(1,peak-10)));
   if(y<2||y>=h-2){if(a>=80)return null;continue;}out[y*w+x]=(a<<24)|0xffffff;
  }
  return modeShape272(out,w,h)?out:null;
 }
 static boolean modeShape272(int[] px,int w,int h){
  if(px.length!=w*h||w<16||h<16)return false;
  int count=0,minX=w,maxX=-1,minY=h,maxY=-1,left=0,right=0;
  for(int y=0;y<h;y++)for(int x=0;x<w;x++)if((px[y*w+x]>>>24)>=96){count++;if(y<2||y>=h-2)return false;minX=Math.min(minX,x);maxX=Math.max(maxX,x);minY=Math.min(minY,y);maxY=Math.max(maxY,y);if(x<w/2)left++;else right++;}
  return count>=Math.max(16,w*h/35)&&count<=w*h*.58f&&maxX-minX>=w*.50f&&maxY-minY>=h*.30f&&maxY-minY<=h*.88f&&Math.min(left,right)>=Math.max(4,count/8)&&Math.abs((minY+maxY)*.5f-h*.5f)<=h*.20f;
 }
 private static boolean modeMask272(Bitmap b,int w,int h){
  if(b==null||b.getWidth()!=w||b.getHeight()!=h||w*h>50000)return false;int[] px=new int[w*h];b.getPixels(px,0,w,0,0,w,h);return modeShape272(px,w,h);
 }
 // Fixed known captions only. Top/bottom sampling tolerates tight horizontal bounds.
 static boolean fixedCaptionComplete279(int[] alpha,int w,int h){
  if(w<12||h<12||alpha==null||alpha.length!=w*h)return false;
  int min=h,max=-1,upper=0,lower=0,left=w,right=-1,count=0;
  for(int y=0;y<h;y++)for(int x=0;x<w;x++)if((alpha[y*w+x]>>>24)>=96){
   if(y<2||y>=h-2)return false;
   min=Math.min(min,y);max=Math.max(max,y);left=Math.min(left,x);right=Math.max(right,x);
   if(y<h/2)upper++;else lower++;count++;
  }
  return max-min>=h*.35f&&right-left>=w*.30f&&count>=12&&count<=w*h*.55f&&Math.min(upper,lower)>=Math.max(5,Math.max(upper,lower)*.20f);
 }
 // TEST288: conservative eligibility for a stationary cache, not proof of lockscreen motion.
 private boolean lockMaskFits288(Target t,Bitmap mask){return lockMaskFits288(t,mask,true);}
 private boolean lockMaskFits288(Target t,Bitmap mask,boolean report){return lockMaskFits299(t,mask,report?lockFitReason290:null);}
 // Estimate the actual type size from the observed glyph height, rather than a fixed 14dp floor.
 // Full fit is necessary, not sufficient to prove the lockscreen phase.
 static boolean completeWidth299(float advance,float outline,int inkWidth,int width,int margin){
  return advance>0&&outline>0&&inkWidth>0&&margin>=0&&advance+2*margin<=width&&inkWidth>=outline*.90f&&inkWidth<=outline*1.12f;
 }
 // TEST302: tight wrap-content bounds can have a one-pixel blank edge. No actual edge contact,
 // bounded font-estimate error, and a near-full outline are mandatory; motion history still vetoes.
 static boolean tightWidth302(float advance,float outline,int inkWidth,int width,int left,int right){
  return advance>0&&outline>0&&left>=1&&right>=1&&inkWidth==width-left-right&&advance<=width*1.03f&&inkWidth>=outline*.92f&&inkWidth<=outline*1.08f;
 }
 private boolean lockMaskFits299(Target t,Bitmap mask,int[] reasons){
  if(mask==null||!fixedCaptionComplete279(mask,t.box.width(),t.box.height())){if(reasons!=null)reasons[0]++;return false;}
  int w=mask.getWidth(),h=mask.getHeight(),left=w,right=-1,top=h,bottom=-1;
  int[] pixels=new int[w*h];mask.getPixels(pixels,0,w,0,0,w,h);
  for(int y=0;y<h;y++)for(int x=0;x<w;x++)if((pixels[y*w+x]>>>24)>=96){left=Math.min(left,x);right=Math.max(right,x);top=Math.min(top,y);bottom=Math.max(bottom,y);}
  int margin=Math.max(3,dp(2));if(left<1||w-1-right<1||right<left){if(reasons!=null)reasons[1]++;return false;}
  String role=t.maskId.substring("marquee275:".length());if(!movingTitle(role))return false;
  Paint m=new Paint(Paint.ANTI_ALIAS_FLAG);m.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));m.setTextSize(100f);
  Rect bounds=new Rect();m.getTextBounds(role,0,role.length(),bounds);
  if(bounds.height()<=0||bounds.width()<=0){if(reasons!=null)reasons[2]++;return false;}
  float scale=(bottom-top+1)/(float)bounds.height();
  float advance=m.measureText(role)*scale,outline=bounds.width()*scale;
  boolean strict=left>=margin&&w-1-right>=margin&&completeWidth299(advance,outline,right-left+1,w,margin);
  boolean tight=!strict&&tightWidth302(advance,outline,right-left+1,w,left,w-1-right);
  if(tight&&reasons==learnFitReason299){int i=movingIndex274(role);if(i>=0)tightFit302[i]++;}
  if(!strict&&!tight&&reasons!=null)reasons[left<margin||w-1-right<margin?1:2]++;return strict||tight;
 }
 // Independent read-only measurements even when the strict edge guard rejects.
 private void inspectCaption301(Target t,Bitmap mask,int role){
  int w=mask.getWidth(),h=mask.getHeight(),l=w,r=-1,top=h,bot=-1;
  int[] px=new int[w*h];mask.getPixels(px,0,w,0,0,w,h);
  for(int yy=0;yy<h;yy++)for(int xx=0;xx<w;xx++)if((px[yy*w+xx]>>>24)>=96){l=Math.min(l,xx);r=Math.max(r,xx);top=Math.min(top,yy);bot=Math.max(bot,yy);}
  if(r<l||bot<top)return;
  String value=t.maskId.substring("marquee275:".length());
  Paint m=new Paint(Paint.ANTI_ALIAS_FLAG);m.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));m.setTextSize(100f);
  Rect b=new Rect();m.getTextBounds(value,0,value.length(),b);if(b.height()<=0||b.width()<=0)return;
  float scale=(bot-top+1)/(float)b.height(),advance=m.measureText(value)*scale,outline=b.width()*scale;
  int margin=Math.max(3,dp(2)),ink=r-l+1;
  if(advance+2*margin<=w)fitAdvance301[role]++;
  if(ink>=outline*.90f&&ink<=outline*1.12f)fitOutline301[role]++;
  if(l==0||r==w-1)fitEdge301[role]++;
  fitDetail301[role]=w+"x"+h+"/ink="+ink+"/edges="+l+","+(w-1-r)+"/margin="+margin+"/advance="+Math.round(advance)+"/outline="+Math.round(outline);
 }
 private static boolean fixedCaptionComplete279(Bitmap b,int w,int h){
  if(b==null||b.getWidth()!=w||b.getHeight()!=h||w*h>50000)return false;
  int[] a=new int[w*h];b.getPixels(a,0,w,0,0,w,h);return fixedCaptionComplete279(a,w,h);
 }
 private static Bitmap subtitleMask278(int[] px,int w,int h){
  int[] a=fixedCaptionAlpha271(px,w,h,false);
  if(!fixedCaptionComplete279(a,w,h))a=liveAlpha275(px,w,h,true);
  return fixedCaptionComplete279(a,w,h)?Bitmap.createBitmap(a,w,h,Bitmap.Config.ARGB_8888):null;
 }
 // Fixed allowlisted secondary text only: local contrast and complete outline.
  static int[] graySubtitle303(int[] px,int w,int h){
   if(px==null||w<20||h<16||w*h>50000||px.length!=w*h)return null;
   int pad=Math.max(2,h/10),peak=0;int[] delta=new int[px.length];
   for(int x=0;x<w;x++){
    int top=0,bottom=0;
    for(int y=0;y<pad;y++){top+=minRgb(px[y*w+x]);bottom+=minRgb(px[(h-1-y)*w+x]);}
    top/=pad;bottom/=pad;
    if(Math.abs(top-bottom)>36)return null;
    for(int y=0;y<h;y++){
     int v=px[y*w+x],lo=minRgb(v),hi=Math.max((v>>>16)&255,Math.max((v>>>8)&255,v&255));
     int bg=(top*(h-1-y)+bottom*y)/(h-1),d=lo-bg;
     if(hi-lo>58||d<12||lo<48)continue;
     delta[y*w+x]=d;peak=Math.max(peak,d);
    }
   }
   if(peak<28)return null;
   int[] out=new int[px.length];int l=w,r=-1,n=0;
   for(int y=0;y<h;y++)for(int x=0;x<w;x++){
    int d=delta[y*w+x];if(d<Math.max(12,peak/5))continue;
    int a=Math.min(255,Math.round(d*255f/peak));
    if(y<pad||y>=h-pad||x==0||x==w-1){if(a>=80)return null;continue;}
    out[y*w+x]=(a<<24)|0xffffff;
    if(a>=96){l=Math.min(l,x);r=Math.max(r,x);n++;}
   }
   return n>=Math.max(20,w*h/65)&&r-l+1>=w*.65f&&fixedCaptionComplete279(out,w,h)?out:null;
  }
  private static int minRgb(int v){return Math.min((v>>>16)&255,Math.min((v>>>8)&255,v&255));}
 private static Bitmap extractInk(int[] px,int w,int h,boolean icon){
  if(w<8||h<8)return null;int border=0,bc=0;
  for(int y=0;y<h;y++)for(int x=0;x<w;x++)if(x<2||x>=w-2||y<2||y>=h-2){int v=px[y*w+x];border+=Math.min(Color.red(v),Math.min(Color.green(v),Color.blue(v)));bc++;}
  int bg=bc==0?0:border/bc;int[] hist=new int[4],edge=new int[4];
  for(int y=0;y<h;y++)for(int x=0;x<w;x++){int k=inkClass(px[y*w+x],bg,icon);if(k==0)continue;hist[k]++;if(x<2||x>=w-2||y<2||y>=h-2)edge[k]++;}
  int k=1;for(int j=2;j<=3;j++)if(hist[j]>hist[k])k=j;
  int n=hist[k];if(n<Math.max(9,w*h/100)||n>w*h*.42f||edge[k]>Math.max(4,n/12))return null;
  int[] out=new int[px.length];int minX=w,minY=h,maxX=-1,maxY=-1;
  for(int y=0;y<h;y++)for(int x=0;x<w;x++)if(inkClass(px[y*w+x],bg,icon)==k){out[y*w+x]=0xffffffff;minX=Math.min(minX,x);minY=Math.min(minY,y);maxX=Math.max(maxX,x);maxY=Math.max(maxY,y);}
  if(maxX-minX<3||maxY-minY<3||icon&&(Math.abs((minX+maxX)*.5f-w*.5f)>w*.25f||Math.abs((minY+maxY)*.5f-h*.5f)>h*.25f))return null;
  return Bitmap.createBitmap(out,w,h,Bitmap.Config.ARGB_8888);
 }
 private void addNativeIcons(Scan s){
   if(!nativeDisplayEnabled()||!s.quick||prefs.getInt(ICON+"mode",0)==0)return;
   for(Slot slot:s.tileIcons){
    if(s.targets.size()>=96)break;
    if(slot.id.equals("TileIcon: RotationLock")&&!readyRotation310(slot))continue;
    Rect raw=slot.bounds;
    boolean partial=slot.id.startsWith("TileIcon: ")&&!slot.id.startsWith("TileIcon: Aux_")&&raw.height()>=raw.width()*.28f&&raw.height()<raw.width()*.82f;
    boolean recover=partial&&(s.headerBottom>0&&raw.top<=s.headerBottom+dp(8)||s.headerBottom==0&&raw.top<=s.panelTop275+dp(40));
    boolean recoverBottom=partial&&!recover&&raw.bottom>=s.panelBottom275-dp(12);
    // Samsung can shorten only the disabled battery node while its two
    // neighbouring controls still expose full square bounds on the same row.
    boolean batteryRow363=false;
    if(partial&&!recoverBottom&&"TileIcon: BatteryMode".equals(slot.id)&&raw.width()>=dp(34)){
     int fullPeers=0;
     for(Slot peer:s.tileIcons){Rect q=peer.bounds;int dx=Math.abs(q.centerX()-raw.centerX());
      if(peer!=slot&&peer.id.startsWith("TileIcon: ")&&!peer.id.startsWith("TileIcon: Aux_")&&Math.abs(q.width()-raw.width())<=2&&Math.abs(q.height()-q.width())<=2&&Math.abs(q.bottom-raw.bottom)<=2&&dx>=raw.width()&&dx<=raw.width()*4)fullPeers++;
     }
     batteryRow363=fullPeers>=2;
     if(batteryRow363){recover=true;batteryPeer363++;}
    }
      // Only the fixed battery glyph may use the already observed full
      // square size and visible edge, confirmed by two current row peers.
      boolean battery359=false;
      if((recover||recoverBottom)&&"TileIcon: BatteryMode".equals(slot.id)&&raw.width()>=dp(34)){
       int peers=0;
       for(Slot peer:s.tileIcons){
        if(peer==slot||!peer.id.startsWith("TileIcon: ")||peer.id.startsWith("TileIcon: Aux_"))continue;
        Rect q=peer.bounds;int dx=Math.abs(q.centerX()-raw.centerX());
        if(Math.abs(q.width()-raw.width())>2||dx<raw.width()||dx>raw.width()*4)continue;
        if(recover&&Math.abs(q.bottom-raw.bottom)<=2&&(Math.abs(q.top-raw.top)<=2||Math.abs(q.height()-raw.width())<=2))peers++;
        else if(recoverBottom&&Math.abs(q.top-raw.top)<=2&&(Math.abs(q.bottom-raw.bottom)<=2||Math.abs(q.height()-raw.width())<=2))peers++;
       }
       battery359=peers>=2&&(!recover||batteryRow363||s.headerBottom>0&&Math.abs(raw.top-s.headerBottom)<=dp(8));
      }
      if((recover||recoverBottom)&&!battery359){partialIcon290++;continue;} // no guessed full icon geometry during clipping
     if(!recover&&!recoverBottom&&(raw.width()<raw.height()*.82f||raw.height()<raw.width()*.82f)){clippedRejected++;continue;}
    Slot source=slot;if(recover||recoverBottom){Rect full=new Rect(raw);if(recover)full.top=full.bottom-full.width();else full.bottom=full.top+full.width();source=new Slot(slot.id,slot.caption,full,slot.state);}
     Rect inkBox=tileInkBounds(source);
    Target t=nativeTarget("tile:"+slot.id+":"+slot.state,inkBox,4,true);
    t.tileKey=tileCacheKey(source,inkBox);if(recover){t.clipTop=batteryRow363?Math.max(s.headerBottom,source.bounds.top):Math.max(s.headerBottom,raw.top);recoveredClips++;}if(recoverBottom){t.clipBottom=raw.bottom;bottomClip275++;}
     if(slot.id.equals("TileIcon: RotationLock")&&slot.state.endsWith(":unknown"))t.tileKey="";
     String role="";switch(slot.id){
      case "TileIcon: Aux_NearbyDevices":case "TileIcon: NearbyDevices":case "TileIcon: NearbyDevice":role="nearby";break;
      case "TileIcon: Aux_DeviceControl":case "TileIcon: SmartThings":case "TileIcon: DeviceControl":role="device";break;
      case "TileIcon: LifestyleMode":if(!slot.state.startsWith("1")&&!slot.state.startsWith("01"))role="mode";break;
      case "TileIcon: AllShareCast":if(!slot.state.startsWith("1")&&!slot.state.startsWith("01"))role="smartview";break;
      case "TileIcon: QRScanner":role="qr";break;
      case "TileIcon: BatteryMode":role="battery";break;
     }
     if(!role.isEmpty()&&useBundled(t,role)){
       if(preferNativeCard(t.maskId)){
        Ink cached=cachedInk(t);
        if(cached!=null&&compatibleWithBundled(t,cached.bitmap)){t.mask=cached.bitmap;t.bundled=false;}
       }
       decision(s,slot.id,"View",inkBox,t.bundled?"內建原廠完整輪廓":"原廠全輪廓優先");
      }else{Ink cached=cachedInk(t);if(cached!=null)t.mask=cached.bitmap;}
     if(battery359){
      if(t.mask==null)continue;
      if(!batteryRow363)t.clipTop=Math.max(t.clipTop,raw.top);t.clipBottom=Math.min(t.clipBottom,raw.bottom);
      if(Math.max(t.clipTop,t.box.top)>=Math.min(t.clipBottom,t.box.bottom))continue;
      batteryClip359++;
     }
     s.targets.add(t);s.iconCandidates++;if(customTile(slot.id))s.customIcons++;
   }
 }
 private boolean outsideVisibleHeader(Scan s,Target t){
   if(s.headerBottom<=0||t.notice||t.icon==1||t.icon==2||t.icon==3)return false;
    if(t.box.bottom<=s.headerBottom||t.clipTop==Integer.MIN_VALUE&&t.box.top<s.headerBottom-t.box.height()/2)return true;
    if(t.box.top<s.headerBottom)t.clipTop=s.headerBottom;
    return false;
 }
 private String identity(Target t){return t.maskId+"|"+t.tileKey+"|"+t.box.toShortString();}
 // Only known, already identified primary marquee captions are replaced.
 // Fixed captions, subtitles, other icons and preferences retain the previous path.
 private Target independentCaption310(Scan s,Target t,Rect screen,Rect panel){return independentCaption310(s,t,screen,panel,true);}
 private Target independentCaption310(Scan s,Target t,Rect screen,Rect panel,boolean count){
  if(!t.marquee||!t.maskId.startsWith("marquee275:"))return null;
  String value=t.maskId.substring("marquee275:".length());int role=movingIndex274(value);
  if(role<0)return null;
  boolean safe=nativeDisplayEnabled()&&s.quick&&!s.notice&&!s.credential&&prefs.getInt(TEXT+"mode",0)!=0&&prefs.getInt(TEXT+"opacity",100)>0;
  boolean full=panel.contains(t.box)&&screen.contains(t.box)&&t.clipTop==Integer.MIN_VALUE&&t.clipBottom==Integer.MAX_VALUE&&t.box.width()>=dp(20)&&t.box.width()<=dp(150)&&t.box.height()>=dp(12)&&t.box.height()<=dp(35);
  boolean overlap=s.privateBounds.stream().anyMatch(b->Rect.intersects(b,t.box));
  for(Target other:s.targets)if(other!=t&&Rect.intersects(other.box,t.box)&&(other.icon>0||other.notice||other.maskId.startsWith("card-sub279:")||other.maskId.startsWith("torch-status270:")||other.maskId.startsWith("header:"))){overlap=true;break;}
  if(!independentScope310(role,safe,full,overlap)){if(count)independentReject310[role]++;return null;}
  Target out=new Target(value,t.box,null,0,false);out.maskId="independent310:"+value;out.independent310=true;out.marquee=true;if(count)independentDraw310[role]++;return out;
 }
 private void resolveCurrent(Scan s,Rect screen,Rect panel,boolean locked){
   s.panelTop275=panel.top;s.panelBottom275=panel.bottom;if(s.quick){resolveGridLabels(s);resolveVirtual(s,locked,Math.min(screen.width(),screen.height())>=dp(600));resolveAuxIcons(s,screen,panel);}
   if(s.quick||s.notice)addMedia275(s,screen,panel);
    if(s.notice&&!s.quick&&s.auxAnchors.stream().noneMatch(a->a.id.equals("media-card275")))noticeWithoutMedia278++;
   addNativeIcons(s);
 }
 private void check(){
  long begin360=SystemClock.uptimeMillis(),resume361=Math.max(scanResume361,captureResume361);
  if(begin360<resume361){scheduled=false;schedule(resume361-begin360);return;}
  try{checkCore360();}finally{scanLast360=SystemClock.uptimeMillis()-begin360;scanMax360=Math.max(scanMax360,scanLast360);scanResume361=Math.max(scanResume361,SystemClock.uptimeMillis()+rest361(scanLast360));}
 }
 private void checkCore360(){
  lastPanelCheck276=SystemClock.uptimeMillis();long started332=lastPanelCheck276;scheduled=false;refreshAppearance291();String nextGeometry=geometryKey();int turn=rotation273();boolean lockNow=keyguard!=null&&keyguard.isKeyguardLocked();
  if(!nextGeometry.equals(geometry)||turn!=rotation273||lockNow!=locked273){
   if(layer!=null){layer.targets=Collections.emptyList();layer.invalidate();}
   clearInk();clearLock281();geometry=nextGeometry;rotation273=turn;locked273=lockNow;rebuilt273++;pixelRounds=0;lastPixel=0;fastUntil=SystemClock.uptimeMillis()+1800;
  }
  if(!allowed()){hide();return;}
  boolean locked=keyguard.isKeyguardLocked();lockSeen281.clear();if(!prefs.getBoolean(NATIVE,false)){tileMasks.clear();sharedTileInk.clear();settled281.clear();clearLock281();clearDiskInk();}if(locked||!nativeEnabled())clearInk();ArrayList<Target> targets=new ArrayList<>(),wanted=new ArrayList<>();int sampleWindow=-1;Rect sampleBounds=null;liveMaskKeys.clear();LinkedHashSet<String> ids=new LinkedHashSet<>(),decisions=new LinkedHashSet<>();boolean panelSeen=false,quickSeen=false,noticeSeen=false,movingPending274=false;int skipped=0,visited=0,candidates=0,iconCandidates=0,fallback=0,visible=0,filtered=0,virtualLabels=0,customLabels=0,customIcons=0;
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
    try{if(!sys(root))continue;scan(root,screen,panel,s,false,false,false,locked,0);}finally{clearCaption362();root.recycle();}
    if(s.credential){hide();report="TEST316｜安全畫面：停止顯示\n本機輪廓還原："+diskHits+"｜本機輪廓保存："+diskWrites+(lastPanelStats289.isEmpty()?"":"\n\n上次有效掃描統計：\n"+lastPanelStats289)+(history.isEmpty()?"":"\n\n保留較完整紀錄：\n"+String.join("\n\n",history.values()));return;}
    if(!s.quick&&!s.notice)continue;
    boolean inner=Math.min(screen.width(),screen.height())>=dp(600);
    resolveCurrent(s,screen,panel,locked);movingPending274|=s.movingPending274;customLabels+=s.customLabels;customIcons+=s.customIcons;
     boolean sampleNotice=nativeEnabled()&&footerPanelSafe(s)&&(w.isActive()||w.isFocused());
     boolean sample=nativeEnabled()&&quickPanel273(s)&&(w.isActive()||w.isFocused());if(sample&&s.notice)mixedSamples273++;
    panelSeen=true;quickSeen|=s.quick;noticeSeen|=s.notice;skipped+=s.skipped;visited+=s.visited;candidates+=s.candidates;iconCandidates+=s.iconCandidates;fallback+=s.fallback;virtualLabels+=s.virtualLabels;visible+=s.visible;filtered+=s.filtered;ids.addAll(s.ids);decisions.addAll(s.decisions);
    for(Target t:s.targets){if(outsideVisibleHeader(s,t)){clippedRejected++;continue;}
     Target independent=independentCaption310(s,t,screen,panel);
     if(independent!=null){
      boolean conflict=targets.stream().anyMatch(old->old.independent310&&Rect.intersects(old.box,independent.box));
      if(!conflict&&targets.size()<96){
        int role312=movingIndex274(independent.text);
        long now312=SystemClock.uptimeMillis();
        // Use only the exact current verified native foreground; never synthesize text.
        if(sample&&!locked&&!s.notice&&t.livePixels275&&quickTarget273(s,t)&&(sampleWindow<0||sampleWindow==w.getId())){
         sampleWindow=w.getId();sampleBounds=new Rect(panel);t.maskKey=sampleWindow+"|"+geometry+"|"+t.maskId+"|"+t.box.toShortString();liveMaskKeys.add(t.maskKey);
         Ink ink312=verifiedCaptions314.get(t.maskKey);
         if(ink312!=null&&captionFresh314(now312,ink312.at,false)&&lockMaskFits288(t,ink312.bitmap,false)&&!movingFamilies299.contains(settledFamily283(t.maskId,t.box))&&marqueeVelocity280.getOrDefault(t.maskKey,0f)==0f&&motionStreak298.getOrDefault(t.maskKey,0)==0){independent.mask=ink312.bitmap;independent.maskAt275=ink312.at;if(now312-ink312.at>520)captionHold314[role312]++;}
         if(independent.mask==null){Ink bridge315=captionLayout316(role312)?firstCaption316(t,role312,now312):firstCaption315(t,role312,now312);if(bridge315!=null){independent.mask=bridge315.bitmap;independent.maskAt275=bridge315.at;}}
         independent.maskKey=t.maskKey;wanted.add(t);
        }else if(locked&&service.getResources().getConfiguration().fontScale<=1f&&!movingFamilies299.contains(settledFamily283(t.maskId,t.box))){
         Ink ink312=settled281.get(settledKey281(t.maskId,t.box));
         if(!usableSettled305(t,ink312,now312))ink312=settled281.get(settledFamily283(t.maskId,t.box));
         if(!usableSettled305(t,ink312,now312))ink312=restoreSettled285(t,settledFamily283(t.maskId,t.box),role312);
         if(usableSettled305(t,ink312,now312))independent.mask=ink312.bitmap;
        }
        boolean moving313=movingFamilies299.contains(settledFamily283(t.maskId,t.box))||marqueeVelocity280.getOrDefault(t.maskKey,0f)!=0f||motionStreak298.getOrDefault(t.maskKey,0)>0;
        if(captionAllowed313(locked,service.getResources().getConfiguration().fontScale,moving313,independent.mask!=null)){nativeCaption312[role312]++;nativeOnly313[role312]++;targets.add(independent);}
        else{originalOnly313[role312]++;}
        // Empty safe target stays invisible until the verified callback.
        if(!locked&&!moving313&&independent.mask==null&&!independent.maskKey.isEmpty())targets.add(independent);
       }
       continue;
     }
      if(t.marquee&&t.maskId.startsWith("marquee275:")&&movingIndex274(t.maskId.substring("marquee275:".length()))>=0)continue;
      if(gridRole290(t.maskId)&&SystemClock.uptimeMillis()<gridQuietUntil290&&t.mask==null&&cachedInk(t)==null){gridScroll290++;continue;}
     if(t.lockCandidate281){
      if(!locked||!s.quick||s.credential||!panel.contains(t.box)||t.clipTop!=Integer.MIN_VALUE||t.clipBottom!=Integer.MAX_VALUE||s.privateBounds.stream().anyMatch(b->Rect.intersects(b,t.box)))continue;
      String key=settledKey281(t.maskId,t.box),anchor=w.getId()+"|"+key+"|"+t.box.toShortString();lockSeen281.add(anchor);
      long now=SystemClock.uptimeMillis();Long previous=lockLastSeen284.put(anchor,now);if(previous!=null&&now-previous>1000){lockSince281.remove(anchor);lockTimerRestart284++;}long first=lockSince281.computeIfAbsent(anchor,k->now);Ink learned=settled281.get(key);if(!usableSettled305(t,learned,now)){learned=settled281.get(settledFamily283(t.maskId,t.box));if(usableSettled305(t,learned,now))lockFamily283++;else learned=null;}
      int roleIndex=movingIndex274(t.maskId.substring("marquee275:".length()));if(roleIndex>=0){lockedSize285[roleIndex]=t.box.width()+"x"+t.box.height()+"/"+direction273();if(learned==null)learned=restoreSettled285(t,settledFamily283(t.maskId,t.box),roleIndex);lockCandidates282[roleIndex]++;lockLongest284[roleIndex]=Math.max(lockLongest284[roleIndex],now-first);}
      if(movingFamilies299.contains(settledFamily283(t.maskId,t.box))){if(roleIndex>=0){movingFamilyRejected299[roleIndex]++;lockMovingWhite309[roleIndex]++;}continue;}
       if(learned!=null&&!lockMaskFits288(t,learned.bitmap,false)){lockFitRejected288++;lockMaskFits288(t,learned.bitmap);learned=null;}
      if(learned==null||!cacheFresh304(now,learned.at)){if(roleIndex>=0&&learned==null)lockMiss282[roleIndex]++;else{lockWaiting283++;if(learned!=null&&(now<learned.at||now-learned.at>LOCK_CACHE_AGE281))lockExpired284++;else lockWaitOnly284++;}continue;}
      if(!lockMaskFits288(t,learned.bitmap)){lockFitRejected288++;continue;}
       t.mask=learned.bitmap;int index=movingIndex274(t.maskId.substring("marquee275:".length()));if(index>=0)lockRestored281[index]++;if(index==0&&now-first<LOCK_SETTLE281)torchFastLock303++;if(index>=0&&now==first)firstLocked304[index]++;
     }if((t.notice&&!s.notice)||(!t.notice&&!s.quick&&!mediaSafe277(s,t)))continue;String prefix=t.notice?NOTICE:t.icon>0?ICON:TEXT;if(prefs.getInt(prefix+"mode",0)==0)continue;if(nativeDisplayEnabled()&&!t.bundled&&!t.tileKey.isEmpty()){Ink cached=footerCoverLocked338(t,s,inner,locked);if(cached==null)cached=cachedInk(t);if(cached!=null){t.mask=cached.bitmap;if(t.notice)footerHits++;if(t.tileKey.startsWith("footer319|"))footerExactHits319++;}else if(t.tileKey.startsWith("footer319|")){Ink legacy=footerLegacy319(t);if(legacy!=null){t.mask=legacy.bitmap;footerLegacyHits319++;}}}if((sample&&quickTarget273(s,t)||sampleNotice&&footerSafe(s,t)||mediaSafe277(s,t)&&(w.isActive()||w.isFocused()))&&t.clipTop==Integer.MIN_VALUE&&t.clipBottom==Integer.MAX_VALUE&&(!t.bundled||preferNativeCard(t.maskId))&&!t.maskId.isEmpty()&&(sampleWindow<0||sampleWindow==w.getId())){sampleWindow=w.getId();sampleBounds=new Rect(panel);t.maskKey=sampleWindow+"|"+geometry+"|"+t.maskId+"|"+t.box.toShortString();liveMaskKeys.add(t.maskKey);Ink ink=masks.get(t.maskKey);if(t.livePixels275){if(t.marquee){if(ink!=null&&SystemClock.uptimeMillis()-ink.at<captionTtl309(t,ink))attachMarquee280(t,ink);else if(ink==null&&s.quick&&!s.credential&&panel.contains(t.box)&&s.privateBounds.stream().noneMatch(b->Rect.intersects(b,t.box)))firstUnlockedMask304(t);}else if(ink!=null&&SystemClock.uptimeMillis()-ink.at<1500){t.mask=ink.bitmap;t.maskAt275=ink.at;}wanted.add(t);}else if(!t.tileKey.isEmpty()){Ink cached=cachedInk(t);if(cached!=null&&!t.bundled){t.mask=cached.bitmap;if(!t.notice&&t.icon>0&&SystemClock.uptimeMillis()-cached.at>=60000)wanted.add(t);}else if(cached==null||!t.notice&&t.icon>0&&SystemClock.uptimeMillis()-cached.at>=60000)wanted.add(t);}else if(t.marquee){wanted.add(t);}else if(ink!=null&&SystemClock.uptimeMillis()-ink.at<8000)t.mask=ink.bitmap;else wanted.add(t);}
     if((t.maskOnly||nativeDisplayEnabled()&&t.icon>=1&&t.icon<=3)&&t.mask==null&&!(t.marquee&&t.livePixels275&&!t.maskKey.isEmpty()))continue;boolean duplicate=false;for(Target old:targets)if(old.icon==t.icon&&old.text.equals(t.text)&&Rect.intersects(old.box,t.box)){duplicate=true;break;}if(!duplicate&&targets.size()<96){
      if(t.mask!=null&&(t.maskId.startsWith("card-sub279:")||t.maskId.startsWith("idle-caption279:")))targets.removeIf(old->old.icon==0&&!old.notice&&!old.marquee&&Rect.intersects(old.box,t.box)&&old.maskId.startsWith("label:")&&old.text.equals(t.maskId.substring(t.maskId.indexOf(':')+1)));
      targets.add(t);if(!s.quick&&mediaSafe277(s,t))mediaNotice277++;
     }}
   }
   lockSince281.keySet().retainAll(lockSeen281);lockLastSeen284.keySet().retainAll(lockSeen281);
   if(sampleWindow>=0&&sampleBounds!=null){
    long now301=SystemClock.uptimeMillis();
    boolean hasFooter301=wanted.stream().anyMatch(t->t.notice),onlyFooter301=hasFooter301&&wanted.stream().allMatch(t->t.notice),hasMoving301=wanted.stream().anyMatch(t->t.marquee&&t.livePixels275);
    int usedFooter301=footerMinute==now301/60000L?footerRounds:0;
    if(hasFooter301&&chooseFooter301(onlyFooter301,hasMoving301,usedFooter301,now301-footerLastPixel)){
     wanted.removeIf(t->!t.notice);wanted.sort((a,b)->Boolean.compare(!emptyNotice(a.text),!emptyNotice(b.text)));
    }else{if(hasFooter301&&hasMoving301)footerDeferred301++;wanted.removeIf(t->t.notice);wanted.sort(Comparator.comparingInt(t->modeRole271(t.maskId)?0:t.maskId.startsWith("card-sub279:")||t.maskId.startsWith("idle-caption279:")?1:t.marquee?-1:t.maskId.startsWith("media")?2:3));}
    verifiedCaptions314.keySet().retainAll(liveMaskKeys);captionBridge315.keySet().retainAll(liveMaskKeys);captionVeto316.retainAll(liveMaskKeys);firstSeen304.keySet().retainAll(liveMaskKeys);liveSeen304.retainAll(liveMaskKeys);masks.keySet().retainAll(liveMaskKeys);marqueeProbe276.keySet().retainAll(liveMaskKeys);marqueeStable277.keySet().retainAll(liveMaskKeys);marqueeVelocity280.keySet().retainAll(liveMaskKeys);motionStreak298.keySet().retainAll(liveMaskKeys);stableSince281.keySet().retainAll(liveMaskKeys);requestMasks(sampleWindow,sampleBounds,wanted);
   }else if(!liveMaskKeys.isEmpty()||!masks.isEmpty()||pixelBusy)clearInk();
   if(coverPending332){motionScans335++;motionScanMs335=SystemClock.uptimeMillis()-started332;motionPublish335=targets.isEmpty()?-1:Math.max(0,SystemClock.uptimeMillis()-coverScrollAt332);coverFastScans332++;coverScanMs332=SystemClock.uptimeMillis()-started332;coverCached332=(int)targets.stream().filter(t->t.mask!=null&&!t.marquee&&!t.livePixels275).count();if(targets.isEmpty())coverEmpty332++;else coverPublishMs332=Math.max(0,SystemClock.uptimeMillis()-coverScrollAt332);coverPending332=false;}
   if(targets.isEmpty()){if(layer!=null){try{wm.removeViewImmediate(layer);}catch(RuntimeException ignored){}layer=null;}}
   else{
    if(layer==null){Layer next=new Layer();WindowManager.LayoutParams lp=new WindowManager.LayoutParams(-1,-1,WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE|WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL|WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN|WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,PixelFormat.TRANSLUCENT);lp.gravity=Gravity.TOP|Gravity.LEFT;if(Build.VERSION.SDK_INT>=30)lp.setFitInsetsTypes(0);lp.setTitle("Rainbow panel control colors");wm.addView(next,lp);layer=next;}
    layer.targets=targets;layer.invalidate();
   }
   if(panelSeen){
    String profile=(Math.min(screen.width(),screen.height())>=dp(600)?"內螢幕":"外螢幕")+"｜"+(locked?"鎖屏":"解鎖")+"｜"+direction273()+"｜"+(quickSeen&&noticeSeen?"混合面板":quickSeen?"快速設定":"通知面板");
    long nowReport360=SystemClock.uptimeMillis();
    mediaDrawn274+=(int)targets.stream().filter(t->(t.maskId.startsWith("media274:")||t.maskId.startsWith("media275:"))&&t.mask!=null).count();modeDrawn272+=(int)targets.stream().filter(t->modeRole271(t.maskId)&&t.mask!=null).count();long bundledNow=targets.stream().filter(t->t.bundled).count();bundledDraws+=bundledNow;
    if(!profile.equals(reportProfile360)||nowReport360-reportAt360>=500L||reportAt360==0){
    reportProfile360=profile;reportAt360=nowReport360;
    String record=profile+"\n有效文字："+targets.stream().filter(t->t.icon==0).count()+"｜有效圖標："+targets.stream().filter(t->t.icon>0).count()+"\n文字候選："+candidates+"｜圖標候選："+iconCandidates+"｜缺少精確座標："+skipped+"｜邊界備援："+fallback+"｜虛擬標籤："+virtualLabels+"｜原廠像素："+targets.stream().filter(t->t.mask!=null).count()+"｜原廠圖標輪廓："+targets.stream().filter(t->t.icon==4&&t.mask!=null).count()+"\n已驗證圖標快取："+tileMasks.size()+"｜鎖屏只使用快取："+locked+"\n原廠取樣開關："+prefs.getBoolean(NATIVE,false)+"｜像素診斷："+pixelStatus+"\n節點："+visited+"｜可見："+visible+"｜隱私區略過："+filtered+"\n元件 ID："+ids+"\n候選判斷（無文字內容）：\n"+String.join("\n",decisions);
    int score=targets.size()*1000+candidates*10+iconCandidates*10+Math.min(visible,100);
    if(!history.containsKey(profile)||score>=historyScores.get(profile)){
     history.remove(profile);history.put(profile,record);historyScores.put(profile,score);
     while(history.size()>24){String first=history.keySet().iterator().next();history.remove(first);historyScores.remove(first);}
    }
    StringBuilder combined=new StringBuilder("TEST359｜單次掃描固定快捷鍵／命中／未命中／省電裁切：").append(ownerSeen359).append("/").append(ownerHits359).append("/").append(ownerMiss359).append("/").append(batteryClip359).append("｜完整輪廓實際驗證／記憶體重用：").append(gridChecks359).append("/").append(gridReuses359).append("\nTEST320｜最近掃描（不含通知內容）\n鎖屏跑馬燈：限定三組2秒完整穩定／其餘6秒／緊邊完整輪廓／已確認移動保留原廠；解鎖輪廓 520/650/780/1050ms／驗證靜止1500ms／跑馬燈掃描175ms／取樣間隔350ms／位移上限32px\n第三方圖標候選：").append(customIcons).append("｜第三方文字候選：").append(customLabels).append("\n內建完整圖標：").append(bundledNow).append("｜累計繪製：").append(bundledDraws).append("\n本機輪廓還原：").append(diskHits).append("｜本機輪廓保存：").append(diskWrites).append("｜跨屏相容輪廓：").append(sharedHits).append("\n通知輪廓命中：").append(footerHits).append("｜通知局部取樣：").append(footerSaved).append("｜TEST318 底部兩鍵輪廓增益：").append(footerEnhanced318).append("｜TEST320 內屏及解鎖外屏方向獨立輪廓／舊輪廓暫用／新取樣：").append(footerExactHits319).append("/").append(footerLegacyHits319).append("/").append(footerFresh319).append("｜手電筒跑馬燈保守退回：").append(marqueeDeferred).append("｜跑馬燈現場字元：").append(marqueeLive271).append("｜安全資料夾輪廓命中：").append(secureRecovered271).append("｜模式獨立輪廓候選：").append(modeNative271).append("｜模式舊輪廓還原：").append(modeRestored272).append("｜模式新取樣：").append(modeSampled272).append("｜模式有效繪製：").append(modeDrawn272).append("｜跑馬燈可見片段：").append(marqueePartial272).append("\n方向／鎖屏重建：").append(rebuilt273).append("｜顯示設定重建：").append(configurationResets291).append("｜顯示設定：").append(appearance291).append("｜方向相容輪廓：").append(directionHits273).append("｜混合面板安全候選掃描：").append(mixedSamples273).append("｜裁切輪廓復用：").append(recoveredClips).append("\n半截輪廓拒絕：").append(partialRejected).append("｜滑動裁切：").append(clippedRejected).append("｜過期座標拒絕：").append(movedRejected).append("\nTEST285 橫向無通知候選：").append(wideFooter274).append("｜安全資料夾裁切復用候選：").append(secureClip274).append("｜媒體按鍵候選：").append(mediaCandidates274).append("｜媒體有效繪製：").append(mediaDrawn274).append("｜跑馬燈補查：").append(movingRetry274).append("\n跑馬燈即時定位（手電筒／Smart View／SmartThings）：").append(Arrays.toString(movingLive274)).append("／候選：").append(Arrays.toString(movingSeen274)).append("\nTEST285 即時跑馬像素：").append(marqueePixels275).append("｜拒絕：").append(marqueeReject275).append("｜穩定雙幀：").append(stableMarquee276).append("｜移動保留原廠：").append(movingDeferred276).append("｜移動追蹤命中：").append(movingAccepted280).append("｜移動輪廓未確認：").append(movingUnverified280).append("｜鎖屏無字元座標：").append(lockedNoCoordinates280).append("｜分項即時繪製：").append(Arrays.toString(liveDraw281)).append("｜分項定格學習：").append(Arrays.toString(learned281)).append("｜分項不完整定格拒絕：").append(Arrays.toString(learnReject292)).append("｜取樣間隔限制：").append(captureInterval292).append("｜其他取樣失敗：").append(captureOther292).append("｜TEST298 分項新幀：").append(Arrays.toString(freshRole298)).append("｜超過前幀有效時間：").append(Arrays.toString(gapRole298)).append("｜最長取樣間隔ms：").append(Arrays.toString(maxGap298)).append("｜連續同向確認：").append(Arrays.toString(consistentRole298)).append("｜系統間隔退避：").append(intervalBackoff298).append("｜TEST299 學習拒絕（輪廓／邊緣／字寬）：").append(Arrays.toString(learnFitReason299)).append("｜已確認移動不套定格：").append(Arrays.toString(movingFamilyRejected299)).append("｜TEST300 完整字寬抽查：").append(Arrays.toString(fitChecked300)).append("｜完整符合：").append(Arrays.toString(fitPassed300)).append("｜抽查拒絕原因（輪廓／邊緣／字寬）：").append(Arrays.toString(fitFailed300)).append("｜位移比對次數／最長ms：").append(matchCount300).append("/").append(matchMaxMs300).append("｜TEST301 字寬可容納：").append(Arrays.toString(fitAdvance301)).append("｜輪廓寬吻合：").append(Arrays.toString(fitOutline301)).append("｜實際碰邊：").append(Arrays.toString(fitEdge301)).append("｜分項實測：").append(Arrays.toString(fitDetail301)).append("｜TEST302 分項最長穩定ms：").append(Arrays.toString(stableLongest302)).append("｜緊邊完整學習：").append(Arrays.toString(tightFit302)).append("｜副標同屏同尺寸跨方向命中：").append(subtitleDirection302).append("｜TEST303 手電筒快速鎖屏／快速取樣：").append(torchFastLock303).append('/').append(torchFastSample303).append("｜內屏灰色副標成功／拒絕：").append(subtitleGray303).append('/').append(subtitleGrayReject303).append("｜TEST304 首幀快取（解鎖／鎖屏）：").append(Arrays.toString(firstUnlocked304)).append("/").append(Arrays.toString(firstLocked304)).append("｜TEST305 解鎖磁碟首幀／首掃未命中：").append(Arrays.toString(firstDisk305)).append("/").append(Arrays.toString(firstMiss305)).append("｜TEST306 內屏滑動首幀快取：").append(Arrays.toString(scrollBridge306)).append("｜80ms事件排程：").append(fastScroll306).append("｜TEST307 外屏橫向首幀／短期學習：").append(Arrays.toString(coverBridge307)).append("/").append(Arrays.toString(coverLearn307)).append("｜外屏橫向80ms事件：").append(coverFast307).append("｜TEST308 三組提早完整學習／連續保留：").append(Arrays.toString(earlyLearn308)).append("/").append(Arrays.toString(smoothHold308)).append("｜TEST309 大字移動／暫停連續繪製：").append(Arrays.toString(movingHold309)).append("/").append(Arrays.toString(pauseHold309)).append("｜鎖屏移動無可靠座標保留原廠：").append(Arrays.toString(lockMovingWhite309)).append("｜通知取樣讓位／使用：").append(footerDeferred301).append("/").append(footerSlots301).append("｜取樣期限排程：").append(deadlineScheduled301).append("｜分項鎖屏定格估計：").append(Arrays.toString(lockRestored281)).append("｜定格快取：").append(settled281.size()).append("｜鎖屏分項候選：").append(Arrays.toString(lockCandidates282)).append("｜鎖屏分項無定格快取：").append(Arrays.toString(lockMiss282)).append("｜SmartThings裁切補救：").append(edgeAccepted282[2]).append("｜新鮮首幀：").append(freshFirst283).append("｜新鮮未配對：").append(freshUnmatched283).append("｜同屏同尺寸備援：").append(lockFamily283).append("｜鎖屏等待或過期：").append(lockWaiting283).append("｜鎖屏完整字形拒絕：").append(lockFitRejected288).append("｜鎖屏拒絕原因（輪廓／邊緣／字寬）：").append(Arrays.toString(lockFitReason290)).append("｜快捷鍵殘片拒絕：").append(gridFragment290).append("｜圖文交疊拒絕：").append(gridOverlap290).append("｜滑動暫停文字：").append(gridScroll290).append("｜裁切圖標保留原廠：").append(partialIcon290).append("｜鎖屏等待未滿：").append(lockWaitOnly284).append("｜快取過期：").append(lockExpired284).append("｜分項最長連續等待ms：").append(Arrays.toString(lockLongest284)).append("｜等待中斷重算：").append(lockTimerRestart284).append("｜捲動重新核對：").append(scrollRechecks284).append("｜分項本機定格保存：").append(Arrays.toString(diskSettledSaved285)).append("｜分項本機定格還原：").append(Arrays.toString(diskSettledRestored285)).append("｜分項學習尺寸：").append(Arrays.toString(learnedSize285)).append("｜分項鎖屏尺寸：").append(Arrays.toString(lockedSize285)).append("｜通知媒體繪製：").append(mediaNotice277).append("｜固定副標籤候選：").append(cardCaption278).append("｜媒體卡片候選：").append(cardMedia278).append("｜通知無媒體節點：").append(noticeWithoutMedia278).append("｜翻譯標籤語意還原：").append(translatorRecovered277).append("｜媒體現場輪廓：").append(mediaPixel275).append("｜安全資料夾行備援：").append(secureLine275).append("｜底部裁切候選：").append(bottomClip275).append("\nTEST310 獨立標題命中／拒絕：").append(Arrays.toString(independentDraw310)).append("/").append(Arrays.toString(independentReject310)).append("｜旋轉圖標狀態穩定等待：").append(rotationDeferred310).append("｜TEST312 原廠完整透明輪廓／獨立透明標題：").append(Arrays.toString(nativeCaption312)).append("/").append(Arrays.toString(transparentCaption312)).append("｜TEST313 驗證輪廓／保留原廠：").append(Arrays.toString(nativeOnly313)).append("/").append(Arrays.toString(originalOnly313)).append("｜TEST314 解鎖1500ms保留／同形續接／拒絕：").append(Arrays.toString(captionHold314)).append("/").append(Arrays.toString(captionRenew314)).append("/").append(Arrays.toString(captionDrop314)).append("｜TEST315 首幀原廠快取／現場同形／不相符或過期：").append(Arrays.toString(captionFirst315)).append("/").append(Arrays.toString(captionMatch315)).append("/").append(Arrays.toString(captionMismatch315)).append("｜TEST316 同步首幀／滑動重新定位／未命中／不符禁止：").append(Arrays.toString(captionFirst316)).append("/").append(Arrays.toString(captionScroll316)).append("/").append(Arrays.toString(captionMiss316)).append("/").append(Arrays.toString(captionVetoCount316)).append("｜無矩形底色／無自繪標題／鎖屏不取樣").append('\n').append(record);
    lastPanelStats289=combined.substring(0,combined.length()-record.length()-1);
     for(Map.Entry<String,String> entry:history.entrySet())if(!entry.getKey().equals(profile)||!entry.getValue().equals(record))combined.append("\n\n保留較完整紀錄：\n").append(entry.getValue());
    report=combined.toString()+"\nTEST332 外屏橫向快速定位／取樣期限／空白掃描："+coverFastScans332+"/"+coverDeadline332+"/"+coverEmpty332+"｜上次掃描 ms："+coverScanMs332+"｜滑動事件至提交 ms："+coverPublishMs332+"｜固定輪廓重用："+coverCached332+"\nTEST335 解鎖滑動重新定位："+motionScans335+"｜掃描 ms："+motionScanMs335+"｜有效目標提交 ms："+motionPublish335+"｜固定取樣未取消："+staticCaptureKeep335+"\nTEST338 外屏鎖屏通知底部同方向輪廓命中／未命中："+footerCoverHits338+"/"+footerCoverMiss338+"\nTEST360｜掃描最近／最長ms："+scanLast360+"/"+scanMax360+"｜像素回呼最近／最長ms："+captureLast360+"/"+captureMax360+"｜動畫繪製最長ms："+drawMax360+"｜動畫幀間隔最長ms："+frameGapMax360+"｜延遲幀／總幀："+lateFrames360+"/"+frameCount360+"｜診斷合併："+reportSkipped360+"\nTEST361｜主執行緒驗證／提交最長ms："+validateMax361+"/"+applyMax361+"｜背景像素讀取最長ms："+readbackMax361+"｜背景完成／過期拒絕／分批延後："+readbackCount361+"/"+staleReadback361+"/"+batchTrim361+"\nTEST362｜同次節點語意重用："+captionReuse362+"｜輪廓世代快取："+coverageCache362.size()+"\nTEST363｜普通快捷鍵省略父節點／現場固定標籤／標頭裁切／省電同列修復："+parentAvoid363+"/"+fixedOwner363+"/"+fixedClip363+"/"+batteryPeer363;
    }else reportSkipped360++;
   }

  }catch(RuntimeException e){hide();report="辨識中止：保留原廠顯示";return;}
  activeMarquee292=panelSeen&&!locked&&nativeEnabled()&&targets.stream().anyMatch(t->t.marquee&&(t.livePixels275||t.independent310&&!t.maskKey.isEmpty()&&captionLayout316(movingIndex274(t.text))));
  if(!panelSeen)clearLock281();
  if(panelSeen){if(!panelWasVisible)fastUntil=SystemClock.uptimeMillis()+1200;panelWasVisible=true;emptyChecks=0;if(movingPending274)movingRetry274++;schedule(SystemClock.uptimeMillis()<motionUntil335&&!locked?48:scrolling||!lockSeen281.isEmpty()||targets.stream().anyMatch(t->t.marquee)?100:SystemClock.uptimeMillis()<fastUntil?80:movingPending274&&movingRounds275<170?300:450);}else{panelWasVisible=false;if(++emptyChecks<3)schedule(350);}scrolling=false;
 }
 static final class Style{
  final int mode,direction,opacity,fixed;final long period;final int[] colors;
  Style(SharedPreferences p,String prefix){mode=Math.max(0,Math.min(8,p.getInt(prefix+"mode",0)));direction=p.getInt(prefix+"direction",0);opacity=Math.max(0,Math.min(100,p.getInt(prefix+"opacity",100)));fixed=p.getInt(prefix+"fixed",Color.WHITE);period=12000L/Math.max(1,Math.min(10,p.getInt(prefix+"speed",4)));
   if(mode==8)colors=NeonRainbow.silverLoop();
   else if(mode==7)colors=NeonRainbow.loop();
   else if(mode==5)colors=new int[]{0xff626e82,0xffc9d2e0,0xffFFFFFF,0xff9da9bc,0xff626e82};
   else if(mode==6)colors=new int[]{0xffcbd5e1,0xffff83bd,0xfff8f9ff,0xff84dcff,0xffd6b5ff,0xffffffff,0xffa0e4b6,0xffcbd5e1};
   else if(mode==2||mode==4){int a=p.getInt(prefix+"custom1",0xffff5050);colors=new int[]{a,p.getInt(prefix+"custom2",0xff38e6ff),p.getInt(prefix+"custom3",0xfff06bff),a};}
   else{colors=new int[8];for(int i=0;i<7;i++)colors[i]=NeonRainbow.statusColor(p,i,StatusBarSettingsActivity.SEVEN_COLORS[i]);colors[7]=colors[0];}
  }
  boolean animated(){return mode>=3;}
  void paint(Paint p,RectF r,long now){p.setShader(null);p.setColor(mode==1?fixed:Color.WHITE);p.setAlpha(Math.round(opacity*2.55f));if(mode<2)return;boolean vertical=direction>=2;float length=Math.max(1,vertical?r.height():r.width());float phase=animated()?(now%period)/(float)period:0;if(direction==1||direction==3)phase=-phase;
   LinearGradient shader=new LinearGradient(0,0,vertical?0:length,vertical?length:0,colors,null,Shader.TileMode.REPEAT);Matrix m=new Matrix();m.setTranslate(r.left+(vertical?0:phase*length),r.top+(vertical?phase*length:0));shader.setLocalMatrix(m);p.setShader(shader);
  }
 }
 private final class Layer extends View{
  List<Target> targets=Collections.emptyList();final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);final int[] loc=new int[2];final PorterDuffXfermode maskMode360=new PorterDuffXfermode(PorterDuff.Mode.SRC_IN);long lastAnimated360=0,expectedGap360=0;
  Layer(){super(service);setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);}
  @Override protected void onDraw(Canvas c){
   super.onDraw(c);if(!allowed()||rotation273()!=rotation273||keyguard.isKeyguardLocked()!=locked273){lastAnimated360=0;return;}long drawBegin360=SystemClock.uptimeMillis();getLocationOnScreen(loc);c.save();c.translate(-loc[0],-loc[1]);boolean animated=false;long now=SystemClock.uptimeMillis();
   Style text=new Style(prefs,TEXT),icons=new Style(prefs,ICON),notice=new Style(prefs,NOTICE);
   for(Target t:targets){if(coverPending332&&!keepHeader335(t.bundled,t.maskId,!locked273))continue;if(t.livePixels275&&(t.mask==null||now-t.maskAt275>(t.marquee?t.ttl280:1500)))continue;if(t.marquee&&!t.livePixels275&&now-t.observedAt>(t.lockCandidate281?800:500))continue;if(t.marquee||t.livePixels275)animated=true;Style style=t.notice?notice:t.icon>0?icons:text;if(style.mode==0)continue;animated|=style.animated();RectF box=new RectF(t.box);c.save();c.clipRect(box);if(t.clipTop!=Integer.MIN_VALUE||t.clipBottom!=Integer.MAX_VALUE)c.clipRect(box.left,Math.max(box.top,t.clipTop),box.right,Math.min(box.bottom,t.clipBottom));
    if(t.independent310){drawIndependent310(c,t,style,now,box);c.restore();continue;}
    if(t.mask!=null){int save=c.saveLayer(box,null);p.setShader(null);p.setColor(Color.WHITE);p.setAlpha(255);p.setStyle(Paint.Style.FILL);p.setFilterBitmap(t.bundled);RectF inkBox=new RectF(box);float overlayAlpha=1f;if(t.marquee&&t.livePixels275){long age=now-t.maskAt275;overlayAlpha=t.motionDraw309?motionOpacity309(age,t.ttl280,t.velocity280):marqueeOpacity288(age,t.ttl280,t.velocity280);inkBox.offset(marqueeShift288(age,t.velocity280),0f);}c.drawBitmap(footerInk318(t),null,inkBox,p);style.paint(p,box,now);if(overlayAlpha<1f)p.setAlpha(Math.round(p.getAlpha()*overlayAlpha));p.setXfermode(maskMode360);c.drawRect(box,p);p.setXfermode(null);c.restoreToCount(save);c.restore();continue;}
    if(t.icon>0){drawIcon(c,t,style,now);c.restore();continue;}
    if(t.notice&&t.chars!=null){drawFooter(c,t,style,now,box);c.restore();continue;}
    p.setTypeface(Typeface.create("sans-serif",Typeface.BOLD));p.setTextAlign(Paint.Align.LEFT);p.setStyle(Paint.Style.FILL);
    if(t.chars==null){
     p.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));p.setTextAlign(Paint.Align.LEFT);p.setShader(null);p.setTextSize(Math.min(dp(16),box.height()*.78f));Rect ink=new Rect();p.getTextBounds(t.text,0,t.text.length(),ink);
     float sx=Math.min(1.18f,(box.width()-dp(1))/Math.max(1,ink.width()));p.setTextScaleX(sx);float x=box.centerX()-ink.exactCenterX()*sx,baseline=box.centerY()-ink.exactCenterY();style.paint(p,box,now);p.setStyle(t.notice?Paint.Style.FILL:Paint.Style.FILL_AND_STROKE);p.setStrokeWidth(t.notice?0:dp(.45f));c.drawText(t.text,x,baseline,p);p.setTextScaleX(1);p.setStyle(Paint.Style.FILL);c.restore();continue;
    }
    for(int i=0;i<t.text.length();i++){RectF r=t.chars[i];if(r==null)continue;String glyph=t.text.substring(i,i+1);p.setShader(null);p.setTextSize(r.height()*.83f);Rect ink=new Rect();p.getTextBounds(glyph,0,glyph.length(),ink);if(ink.width()<=0||ink.height()<=0)continue;float sx=Math.min(1.25f,r.width()/ink.width());float x=r.centerX()-ink.exactCenterX()*sx,y=r.centerY()-ink.exactCenterY();style.paint(p,box,now);p.setTextScaleX(sx);p.setStyle(t.marquee?Paint.Style.FILL:Paint.Style.FILL_AND_STROKE);p.setStrokeWidth(t.marquee?0:dp(.45f));c.drawText(glyph,x,y,p);p.setTextScaleX(1);p.setStyle(Paint.Style.FILL);}
    c.restore();
   }
   c.restore();p.setShader(null);drawMax360=Math.max(drawMax360,SystemClock.uptimeMillis()-drawBegin360);
   if(animated&&!targets.isEmpty()){
    if(lastAnimated360!=0){long gap360=drawBegin360-lastAnimated360;frameGapMax360=Math.max(frameGapMax360,gap360);if(gap360>expectedGap360+34)lateFrames360++;frameCount360++;}
    lastAnimated360=drawBegin360;expectedGap360=targets.stream().anyMatch(t->t.marquee&&t.livePixels275)?40:80;postInvalidateDelayed(expectedGap360);
   }else lastAnimated360=0;
  }
  // TEST312: draw foreground alpha only; never paint a rectangular background.
  private void drawIndependent310(Canvas c,Target t,Style style,long now,RectF box){
   if(style.opacity<=0||box.width()<=dp(2)||box.height()<=dp(2))return;
   p.setXfermode(null);p.setShader(null);p.setStyle(Paint.Style.FILL);p.setColor(Color.WHITE);p.setAlpha(255);
   if(t.mask!=null&&captionFresh314(now,t.maskAt275,keyguard.isKeyguardLocked())){
    int glyphLayer=c.saveLayer(box,null);
    p.setFilterBitmap(false);c.drawBitmap(t.mask,null,box,p);
    style.paint(p,box,now);p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_IN));c.drawRect(box,p);p.setXfermode(null);
    c.restoreToCount(glyphLayer);p.setShader(null);p.setAlpha(255);return;
   }
   // No complete current glyph: leave the original title visible; no guessed text or background.
  }
  // Footer uses a single text run, anchored to the current character advance bounds.
  private void drawFooter(Canvas c,Target t,Style style,long now,RectF box){
   RectF line=new RectF();boolean have=false;
   for(RectF r:t.chars)if(r!=null){if(!have){line.set(r);have=true;}else line.union(r);}
   if(!have||line.width()<=0||line.height()<=0)return;
   p.setTypeface(Typeface.create("sans-serif",Typeface.BOLD));
   p.setTextAlign(Paint.Align.LEFT);p.setTextScaleX(1);p.setStyle(Paint.Style.FILL);
   p.setStrokeWidth(0);p.setShader(null);p.setTextSize(dp(16));
   Paint.FontMetrics fm=p.getFontMetrics();
   float size=p.getTextSize()*line.height()/Math.max(1f,fm.descent-fm.ascent);
   p.setTextSize(Math.min(dp(24),Math.max(dp(8),size)));fm=p.getFontMetrics();
   float advance=p.measureText(t.text);if(advance<=0)return;
   p.setTextScaleX(line.width()/advance);
   float baseline=line.centerY()-(fm.ascent+fm.descent)*.5f;
   style.paint(p,box,now);p.setStyle(Paint.Style.FILL_AND_STROKE);p.setStrokeWidth(dp(.35f));c.drawText(t.text,line.left,baseline,p);p.setStyle(Paint.Style.FILL);
   p.setTextScaleX(1);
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
