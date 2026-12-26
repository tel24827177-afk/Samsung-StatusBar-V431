package com.samsung.colorstatusbar;

import android.app.AlarmManager;
import android.app.NotificationManager;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.content.BroadcastReceiver;
import android.os.PowerManager;
import android.content.res.Configuration;
import android.hardware.display.DisplayManager;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.nfc.NfcAdapter;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.telephony.SignalStrength;
import android.telephony.TelephonyCallback;
import android.telephony.TelephonyDisplayInfo;
import android.telephony.TelephonyManager;
import android.text.TextUtils;
import android.graphics.Rect;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.widget.LinearLayout;
import android.widget.TextClock;
import android.widget.TextView;

/** Accessibility overlay. Draws a non-touchable user-controlled strip at the top of the screen. */
public class OverlayService extends AccessibilityService {
    private static final long STATUS_REFRESH_MS = 4000L;
    private static final long RAINBOW_REFRESH_MS = 160L;

    private WindowManager wm;
    private WalletPortraitLock walletPortrait321;
    private LinearLayout overlay;
    private NavigationColorView navigationOverlay;
    private int navigationWidth, navigationHeight, navigationY, navigationDensityDpi;
    private boolean navigationOverlayInner;
    // TEST138: isolated side-navigation geometry for the cover display.
    private int navigationSide, navigationSideOriginX, navigationSideOriginY;
    // TEST139: a return to cover portrait starts a new outer calibration pass,
    // independent of the lock/unlock sequence and inner-display alignment.
    private int navigationDisplayProfile=-1, coverRotationGeneration;
    // TEST115: keep the underlying scene while SystemUI overlays it.
    private String lastInnerBaseScene;
    // TEST192: preserve the underlying profile only across a same-inner-display rotation.
    private String innerRotationBaseScene;
    private int innerRotationGeneration;
    private Rect[] shadeNavNodes;
    private final java.util.LinkedHashMap<String,Rect[]> shadeNavConfirmedCenters=new java.util.LinkedHashMap<>();
    private String shadeNavGeometry="";
    private int shadeNavEpoch,shadeNavAttempts,shadeNavNodeRetries;
    private long shadeNavLastSample,shadeNavStableAt;
    private boolean shadeNavSampling;
    private int[] shadeNavDelta;
    private final java.util.LinkedHashMap<String,int[]> shadeNavVerified=new java.util.LinkedHashMap<>();
    private final Runnable shadeNavLiveCheck=this::runShadeNavLive;
    private long shadeNavLiveDue;
    private void runShadeNavLive(){shadeNavLiveDue=0;if(!shadeNavGeometry.isEmpty()&&connected&&navigationOverlay!=null&&isScreenInteractive())syncNavigationOverlay();}
    private void scheduleShadeNavLive(long delay){
        long due=android.os.SystemClock.uptimeMillis()+delay;
        if(shadeNavLiveDue!=0&&shadeNavLiveDue<=due)return;
        handler.removeCallbacks(shadeNavLiveCheck);shadeNavLiveDue=due;handler.postAtTime(shadeNavLiveCheck,due);
    }
    private void resetShadeNav(){handler.removeCallbacks(shadeNavLiveCheck);shadeNavLiveDue=0;shadeNavStableAt=0;shadeNavNodes=null;shadeNavGeometry="";shadeNavEpoch++;shadeNavAttempts=0;shadeNavNodeRetries=0;shadeNavSampling=false;shadeNavDelta=null;}
    private String lastInnerAppIdentity = "";
    private static final String LINE_PACKAGE="jp.naver.line.android";
    private boolean lineScene(){return LINE_PACKAGE.equals(lastInnerAppIdentity);}
    private boolean innerPopupPresent;
    private String outerPreflightKey, outerLastStatus;
    private int outerPreflightRetries;
    private int outerWakePollSequence=-1, outerWakePollCount;
    private boolean outerWakePollPending;
    private NavigationColorView outerRestoredView;
    private String outerRestoredKey;
    // TEST132: keep verified cover calibrations for the current wake only.
    private final java.util.HashMap<String,Integer> outerVerifiedWake = new java.util.HashMap<>();
    // TEST134: visible attempts are distinct from verified measurements.
    private final java.util.HashMap<String,Integer> outerVisibleAttemptWake = new java.util.HashMap<>();
    private int outerWindowUnsupportedWake=-1;
    // TEST123: retain only verified numeric corrections across overlay recreation.
    // Bounded, in-memory, scoped to base scene, geometry and current settings.
    private final java.util.LinkedHashMap<String,int[]> pixelCorrectionCache = new java.util.LinkedHashMap<>();
    private String pixelLastRestoreTrace;
    private String pixelVerifiedCacheKey;
    private String innerPopupFallbackTrace;
    private String pixelCurrentKey, pixelPendingKey, pixelAttemptKey;
    private NavigationColorView pixelPendingView, pixelAttemptView;
    private long pixelLastAttemptAt;
    // TEST121: bounded second sample after unlock, plus genuine scene re-entry.
    private String pixelVisitIdentity;
    private int pixelVisitGeneration, pixelAttemptCount;
    private boolean pixelRetryNeeded;
    private long pixelRetryAt;
    private boolean pixelBusy;
    private int pixelSerial;
    static volatile String pixelNavigationReport = "原廠圖案像素對位未啟用";
    // TEST119: debounce conflicting launcher/app classifications during wake.
    private String pendingInnerWakeScene;
    private long pendingInnerWakeAt;
    private int lastInnerSceneWidth, lastInnerSceneHeight;
    // TEST105: remember geometry transitions, not a transient visibility bit.
    private boolean navigationSawWide, navigationKnownThreeButton;
    static volatile String navigationDiagnostic = "尚未啟動彩色狀態列服務";
    private GradientDrawable overlayBackground;
    private SharedPreferences prefs;
    private SignalBars wifiBars, cellBars;
    private BatteryIcon batteryIcon;
    private TextView hourMinute, secondsView, dateView, weekdayView, networkType;
    private SymbolIcon airplaneIcon, alarmIcon, bluetoothIcon, soundIcon, nfcIcon, vpnIcon, dndIcon;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean hasServiceWindow;
    private boolean connected = false;
    // TEST189: a cached LINE correction is provisional, never a reason
    // to skip a fresh, consented calibration after a real page transition.
    private long lineLastRecheck=-6000L;
    // TEST294: portrait LINE may finish taskbar layout after the first valid match.
    private int[] linePriorMatch294;
    private int linePendingDeferrals294;
    private boolean linePortrait294(Rect bounds){return lineScene()&&bounds.width()<bounds.height()&&Math.min(bounds.width(),bounds.height())>=dp(600);}
    private static boolean lineMatchAgrees294(int[] previous,int[] current){return previous!=null&&current!=null&&Math.abs(previous[0]-current[0])<=2&&Math.abs(previous[1]-current[1])<=2;}
    // TEST295: LINE uses outlined neutral native glyphs. A stroke-template peak
    // can select the wrong edge. Use the complete neutral foreground bounding box.
    private static int[] matchLineOutline295(int[][] crops,int side,float density){return matchLineOutline296(crops,side,density,new int[4]);}
    private static int[] matchLineOutline296(int[][] crops,int side,float density,int[] why){
        if(crops==null||crops.length!=3||side<5||density<=0)return null;
        int radius=side/2,rx=Math.round(27*density),ry=Math.round(18*density);
        if(rx>=radius||ry>=radius)return null;
        int[] dx=new int[3],dy=new int[3];
        for(int k=0;k<3;k++){
            why[0]=k+1;why[1]=1;int[] a=crops[k];if(a==null||a.length!=side*side)return null;
            int left=radius-rx,right=radius+rx,top=radius-ry,bottom=radius+ry;
            int[] hist=new int[256];int n=0;
            for(int y=top;y<=bottom;y++)for(int x=left;x<=right;x++){
                if(x>left+2&&x<right-2&&y>top+2&&y<bottom-2)continue;
                int c=a[y*side+x],r=(c>>>16)&255,g=(c>>>8)&255,b=c&255;
                if((c>>>24)<240||Math.max(r,Math.max(g,b))-Math.min(r,Math.min(g,b))>12)continue;
                hist[(r+g+b)/3]++;n++;
            }
            why[1]=2;why[2]=n;if(n<80)return null;
            int bg=0,acc=0;for(;bg<255;bg++){acc+=hist[bg];if(acc>=n/2)break;}
            why[1]=3;why[2]=bg;if(bg>40&&bg<215)return null;
            int polarity=bg<=40?1:-1, colored=0, count=0;
            int[] cols=new int[side],rows=new int[side];
            for(int y=top;y<=bottom;y++)for(int x=left;x<=right;x++){
                int c=a[y*side+x],r=(c>>>16)&255,g=(c>>>8)&255,b=c&255;
                if((c>>>24)<240)continue;
                int chroma=Math.max(r,Math.max(g,b))-Math.min(r,Math.min(g,b));
                if(chroma>25){colored++;continue;}
                if(chroma>12||polarity*((r+g+b)/3-bg)<16)continue;
                cols[x]++;rows[y]++;count++;
            }
            // An older composed rainbow frame must never become a native sample.
            why[1]=4;why[2]=colored;why[3]=count;if(colored>Math.max(8,Math.round(3*density*density)))return null;
            why[1]=5;if(count<Math.round(12*density*density))return null;
            int l=right,r=left,t=bottom,b=top;
            for(int x=left;x<=right;x++)if(cols[x]>=2){l=Math.min(l,x);r=Math.max(r,x);}
            for(int y=top;y<=bottom;y++)if(rows[y]>=2){t=Math.min(t,y);b=Math.max(b,y);}
            why[1]=6;why[2]=r-l+1;why[3]=b-t+1;if(l<=left+1||r>=right-1||t<=top+1||b>=bottom-1||r<=l||b<=t)return null;
            float width=(r-l+1)/density,height=(b-t+1)/density;
            why[1]=7;if(width<(k==2?6:11)||width>(k==2?20:28)||height<11||height>28)return null;
            // Recent must contain three separated strokes, not one isolated edge.
            if(k==0){
                int groups=0;boolean in=false;
                for(int x=l;x<=r;x++){
                    boolean has=cols[x]>=2;
                    if(has&&!in)groups++;
                    in=has;
                }
                why[1]=8;why[2]=groups;if(groups!=3)return null;
            }
            dx[k]=Math.round((l+r)*.5f-radius);
            dy[k]=Math.round((t+b)*.5f-radius);
            why[1]=9;why[2]=dx[k];why[3]=dy[k];if(Math.abs(dx[k])>20*density||Math.abs(dy[k])>12*density)return null;
        }
        java.util.Arrays.sort(dx);java.util.Arrays.sort(dy);
        why[0]=0;why[1]=10;why[2]=dx[2]-dx[0];why[3]=dy[2]-dy[0];if(dx[2]-dx[0]>Math.max(3,Math.round(3*density))||dy[2]-dy[0]>Math.max(3,Math.round(3*density)))return null;
        why[1]=0;return new int[]{dx[1],dy[1],100};
    }

    // TEST297: each role has its own measured center. No median translation.
    // [common fallback x,y, recent x,y, home x,y, back x,y, confirmed bitmask]
    private static int[] matchSingleLine297(int[] crop,int k,int side,float density,int[] why){
        if(side<5||density<=0||k<0||k>=3)return null;
        int radius=side/2,rx=Math.round(27*density),ry=Math.round(18*density);
        if(rx>=radius||ry>=radius)return null;
        int[] dx=new int[3],dy=new int[3];
            why[0]=k+1;why[1]=1;int[] a=crop;if(a==null||a.length!=side*side)return null;
            int left=radius-rx,right=radius+rx,top=radius-ry,bottom=radius+ry;
            int[] hist=new int[256];int n=0;
            for(int y=top;y<=bottom;y++)for(int x=left;x<=right;x++){
                if(x>left+2&&x<right-2&&y>top+2&&y<bottom-2)continue;
                int c=a[y*side+x],r=(c>>>16)&255,g=(c>>>8)&255,b=c&255;
                if((c>>>24)<240||Math.max(r,Math.max(g,b))-Math.min(r,Math.min(g,b))>12)continue;
                hist[(r+g+b)/3]++;n++;
            }
            why[1]=2;why[2]=n;if(n<80)return null;
            int bg=0,acc=0;for(;bg<255;bg++){acc+=hist[bg];if(acc>=n/2)break;}
            why[1]=3;why[2]=bg;if(bg>40&&bg<215)return null;
            int polarity=bg<=40?1:-1, colored=0, count=0;
            int[] cols=new int[side],rows=new int[side];
            for(int y=top;y<=bottom;y++)for(int x=left;x<=right;x++){
                int c=a[y*side+x],r=(c>>>16)&255,g=(c>>>8)&255,b=c&255;
                if((c>>>24)<240)continue;
                int chroma=Math.max(r,Math.max(g,b))-Math.min(r,Math.min(g,b));
                if(chroma>25){colored++;continue;}
                if(chroma>12||polarity*((r+g+b)/3-bg)<16)continue;
                cols[x]++;rows[y]++;count++;
            }
            // An older composed rainbow frame must never become a native sample.
            why[1]=4;why[2]=colored;why[3]=count;if(colored>Math.max(8,Math.round(3*density*density)))return null;
            why[1]=5;if(count<Math.round(12*density*density))return null;
            int l=right,r=left,t=bottom,b=top;
            for(int x=left;x<=right;x++)if(cols[x]>=2){l=Math.min(l,x);r=Math.max(r,x);}
            for(int y=top;y<=bottom;y++)if(rows[y]>=2){t=Math.min(t,y);b=Math.max(b,y);}
            why[1]=6;why[2]=r-l+1;why[3]=b-t+1;if(l<=left+1||r>=right-1||t<=top+1||b>=bottom-1||r<=l||b<=t)return null;
            float width=(r-l+1)/density,height=(b-t+1)/density;
            why[1]=7;if(width<(k==2?6:11)||width>(k==2?20:28)||height<11||height>28)return null;
            // Recent must contain three separated strokes, not one isolated edge.
            if(k==0){
                int groups=0;boolean in=false;
                for(int x=l;x<=r;x++){
                    boolean has=cols[x]>=2;
                    if(has&&!in)groups++;
                    in=has;
                }
                why[1]=8;why[2]=groups;if(groups!=3)return null;
            }
            dx[k]=Math.round((l+r)*.5f-radius);
            dy[k]=Math.round((t+b)*.5f-radius);
            why[1]=9;why[2]=dx[k];why[3]=dy[k];if(Math.abs(dx[k])>20*density||Math.abs(dy[k])>12*density)return null;
        why[1]=0;return new int[]{dx[k],dy[k]};
    }
    private static int[] matchLineIndependent297(int[][] crops,int side,float density,int[] reasons){
        int[] out=new int[9];
        if(crops==null||crops.length!=3)return out;
        for(int k=0;k<3;k++){
            int[] why=new int[4];int[] p=matchSingleLine297(crops[k],k,side,density,why);
            reasons[k]=why[1];
            if(p!=null){out[2+2*k]=p[0];out[3+2*k]=p[1];out[8]|=1<<k;}
        }
        return out;
    }
    private static int[] confirmedLine297(int[] previous,int[] current){
        int[] out=new int[9];
        if(previous==null||previous.length!=9||current==null||current.length!=9)return out;
        for(int k=0;k<3;k++){
            int bit=1<<k,i=2+2*k;
            if((previous[8]&current[8]&bit)==0||Math.abs(previous[i]-current[i])>2||Math.abs(previous[i+1]-current[i+1])>2)continue;
            out[i]=current[i];out[i+1]=current[i+1];out[8]|=bit;
        }
        return out;
    }
    private static int[] mergeLine297(int[] old,int[] confirmed){
        int[] out=old!=null&&old.length==9?old.clone():new int[9];
        for(int k=0;k<3;k++){int bit=1<<k,i=2+2*k;if((confirmed[8]&bit)!=0){out[i]=confirmed[i];out[i+1]=confirmed[i+1];out[8]|=bit;}}
        return out;
    }
    private final Runnable lineNavigationSettle=this::recheckLineNavigation;
    // TEST353: bounded cold-entry checks, independent of whether the overlay was created yet.
    private int lineEntryEpoch353,lineEntryRecovery353;
    private long lineEntryScheduled353=-10000L;
    private String lineFreshKey353="";
    private int[] lineFresh353=new int[9];
    private int lineEntryChecks353;
    private long lineEntryAt354=-1,lineFirstVisible354=-1;
    private int lineCacheFast354,lineFreshFast354;
    private int linePageKeep355,lineNoEvidence355,lineConflict355;
    private float[] lineVerifiedBase355;
    private static final class LineProfile356 {
        final int wake; final float[] base; final int[] correction;
        LineProfile356(int wake,float[] base,int[] correction){
            this.wake=wake;this.base=base.clone();this.correction=correction.clone();
        }
    }
    private final java.util.LinkedHashMap<String,LineProfile356> lineProfiles356=new java.util.LinkedHashMap<>();
    private int lineRotationRestore356,lineContrastRestore356,lineProfileReject356;
    private int[] linePriorContrast357;
    private int lineRotationVerify357,lineContrastShift357,lineContrastConflict357;
    private boolean lineRestoredNeedsCheck357;
    // Shared contrast evidence is usable only when the three native glyph
    // neighborhoods are neutral and do not contain a composed rainbow frame.
    private static boolean lineNeutral357(int[][] crops,int side,float density){
        if(crops==null||crops.length!=3||side<5||!Float.isFinite(density)||density<=0)return false;
        int r=side/2,rx=Math.round(27*density),ry=Math.round(18*density);
        if(rx>=r||ry>=r)return false;
        for(int[] a:crops){
            if(a==null||a.length!=side*side)return false;
            int neutral=0,colored=0;
            for(int y=r-ry;y<=r+ry;y++)for(int x=r-rx;x<=r+rx;x++){
                int c=a[y*side+x];
                if((c>>>24)<240)continue;
                int red=(c>>>16)&255,green=(c>>>8)&255,blue=c&255;
                int chroma=Math.max(red,Math.max(green,blue))-Math.min(red,Math.min(green,blue));
                if(chroma>25)colored++;else if(chroma<=12)neutral++;
            }
            if(neutral<80||colored>Math.max(8,Math.round(3*density*density)))return false;
        }
        return true;
    }
    private static boolean strongContrast357(int[] p){
        return p!=null&&p.length>=3&&p[2]>=140;
    }
    private static int[] confirmedContrast357(int[] prior,int[] now){
        if(!strongContrast357(prior)||!strongContrast357(now)
                ||Math.abs(prior[0]-now[0])>2||Math.abs(prior[1]-now[1])>2)return null;
        // The template matcher measures a shared translation of all three
        // glyphs. This is not an independent outline measurement.
        return new int[]{0,0,now[0],now[1],now[0],now[1],now[0],now[1],7};
    }
    private static boolean lineProfileMatches356(int savedWake,int wake,float[] saved,float[] current,int[] correction){
        return savedWake==wake&&correction!=null&&correction.length==9&&correction[8]==7&&lineBaseSame355(saved,current);
    }
    private static boolean lineContrastAgrees356(int[] correction,int[] match){
        if(correction==null||correction.length!=9||correction[8]!=7||match==null||match.length<3||match[2]<100)return false;
        for(int k=0;k<3;k++){
            int i=2+2*k;
            if(Math.abs(correction[i]-match[0])>3||Math.abs(correction[i+1]-match[1])>3)return false;
        }
        return true;
    }
    private void saveLineProfile356(String key,NavigationColorView v,int[] correction){
        if(key==null||!v.isLaidOut()||correction==null||correction.length!=9||correction[8]!=7)return;
        float[] base=v.baseCentersOnScreen();
        if(!lineBaseSame355(base,base))return;
        lineProfiles356.remove(key);
        lineProfiles356.put(key,new LineProfile356(navigationWakeSequence,base,correction));
        while(lineProfiles356.size()>8)lineProfiles356.remove(lineProfiles356.keySet().iterator().next());
    }
    private boolean restoreLineProfile356(NavigationColorView v,String key,String scene,Rect bounds){
        if(!linePortrait294(bounds)||!"一般APP".equals(scene)||!lineOptions353()
                ||!pixelStillValid(v,key,bounds)||v.getWidth()!=bounds.width()||v.getHeight()!=navigationHeight)return false;
        String cache=pixelCacheKey(scene,bounds);
        LineProfile356 p=cache==null?null:lineProfiles356.get(cache);
        int[] stored=cache==null?null:pixelCorrectionCache.get(cache);
        if(p==null||!java.util.Arrays.equals(p.correction,stored))return false;
        if(!lineProfileMatches356(p.wake,navigationWakeSequence,p.base,v.baseCentersOnScreen(),p.correction)){
            lineProfileReject356++;return false;
        }
        lineFresh353=p.correction.clone();
        lineVerifiedBase355=p.base.clone();
        v.setIndependentPixelCorrection(lineFresh353);
        pixelVerifiedCacheKey=cache;v.setLinePending353(false);
        lineRotationRestore356++;
        traceNavigation("#"+navigationWakeSequence+" TEST356 LINE直向同幾何已驗證備援｜"+java.util.Arrays.toString(lineFresh353)+"｜恢復="+lineRotationRestore356);
        return true;
    }
    private static boolean lineEvidenceConflicts355(int[] verified,int[] measured){
        if(verified==null||verified.length!=9||verified[8]!=7||measured==null||measured.length!=9)return false;
        for(int k=0;k<3;k++){
            int i=2+2*k;
            if((measured[8]&(1<<k))!=0&&(Math.abs(verified[i]-measured[i])>2||Math.abs(verified[i+1]-measured[i+1])>2))return true;
        }
        return false;
    }
    private static boolean lineBaseSame355(float[] old,float[] current){
        if(old==null||current==null||old.length!=6||current.length!=6)return false;
        for(int i=0;i<6;i++)if(!Float.isFinite(old[i])||!Float.isFinite(current[i])||Math.abs(old[i]-current[i])>1f)return false;
        return true;
    }
    private boolean lineVerifiedVisit355(NavigationColorView v,String key,String scene,Rect bounds){
        String cache=pixelCacheKey(scene,bounds);
        return v!=null&&v.isLaidOut()&&cache!=null&&lineFresh353[8]==7
            &&(key+"|"+cache).equals(lineFreshKey353)
            &&lineBaseSame355(lineVerifiedBase355,v.baseCentersOnScreen());
    }
    private static final long LINE_FIRST354=250L,LINE_CAPTURE_GAP354=750L;
    private static boolean lineFullMatch354(int[] reference,int[] measured){
        return reference!=null&&reference.length==9&&reference[8]==7
            &&measured!=null&&measured.length==9&&measured[8]==7
            &&confirmedLine297(reference,measured)[8]==7;
    }
    private void showVerifiedLine354(NavigationColorView v,int[] confirmed,String cacheKey,boolean cached){
        lineFresh353=confirmed.clone();
        v.setIndependentPixelCorrection(lineFresh353);
        lineVerifiedBase355=v.baseCentersOnScreen().clone();
        rememberPixelCorrection(cacheKey,lineFresh353);
        saveLineProfile356(cacheKey,v,lineFresh353);
        pixelVerifiedCacheKey=cacheKey;
        v.setLinePending353(false);
        if(lineFirstVisible354<0&&lineEntryAt354>=0){
            lineFirstVisible354=android.os.SystemClock.elapsedRealtime()-lineEntryAt354;
            if(cached)lineCacheFast354++;else lineFreshFast354++;
        }
    }
    private boolean lineOptions353(){
        return connected&&isScreenInteractive()&&canRender()&&show("navigation_color_enabled",false)
            &&show("navigation_inner_enabled",false)&&show("navigation_inner_manual",false)
            &&show("navigation_inner_pixel_align",false)&&show("navigation_inner_pixel_apps",false)
            &&!WalletQuiet335.active&&Build.VERSION.SDK_INT>=30;
    }
    private void scheduleLineEntry353(boolean freshVisit){
        if(!lineOptions353())return;
        long now=android.os.SystemClock.elapsedRealtime();
        if(!freshVisit&&now-lineEntryScheduled353<8500L)return;
        lineEntryScheduled353=now;
        final int generation=++lineEntryEpoch353;
        final int wake=navigationWakeSequence;
        for(long delay:new long[]{250L,800L,1500L,2800L,4500L,6500L,8000L}){
            handler.postDelayed(()->{
                if(generation!=lineEntryEpoch353||wake!=navigationWakeSequence||!lineOptions353())return;
                try{
                    android.app.KeyguardManager kg=(android.app.KeyguardManager)getSystemService(KEYGUARD_SERVICE);
                    if(kg==null||kg.isKeyguardLocked())return;
                    android.view.WindowMetrics m=wm.getCurrentWindowMetrics();
                    Rect b=m.getBounds();
                    if(Math.min(b.width(),b.height())<dp(600)||b.width()>=b.height()
                       ||m.getWindowInsets().isVisible(android.view.WindowInsets.Type.ime())
                       ||(overlay!=null&&overlay.getRootWindowInsets()!=null&&overlay.getRootWindowInsets().isVisible(android.view.WindowInsets.Type.ime())))return;
                    String scene=innerNavigationScene(b);
                    if(!lineScene()||!"一般APP".equals(scene)||innerPopupPresent)return;
                    String key=pixelSceneKey(scene,b);
                    if(key==null)return;
                    lineEntryChecks353++;
                    if(!pixelBusy&&pixelPendingView==null&&key.equals(pixelAttemptKey)
                        &&pixelAttemptCount>=3&&lineFresh353[8]!=7&&lineEntryRecovery353<1){
                        lineEntryRecovery353++;
                        pixelAttemptKey=null;pixelAttemptView=null;pixelAttemptCount=0;
                        pixelRetryNeeded=false;linePriorMatch294=null;linePendingDeferrals294=0;
                        traceNavigation("#"+navigationWakeSequence+" TEST353 LINE首次進入｜有限補驗");
                    }
                    syncNavigationOverlay();
                }catch(RuntimeException ignored){}
            },delay);
        }
    }
    private void recheckLineNavigation(){
        if(!connected||!isScreenInteractive()||!canRender()||!navigationOverlayInner
                ||navigationOverlay==null||!show("navigation_inner_pixel_align",false)
                ||!show("navigation_inner_pixel_apps",false)||!show("navigation_inner_manual",false)
                ||!show("navigation_color_enabled",false)||Build.VERSION.SDK_INT<30)return;
        try{
            android.app.KeyguardManager kg=(android.app.KeyguardManager)getSystemService(KEYGUARD_SERVICE);
            if(kg==null||kg.isKeyguardLocked())return;
            android.view.WindowMetrics m=wm.getCurrentWindowMetrics();
            if(m.getWindowInsets().isVisible(android.view.WindowInsets.Type.ime())
                ||(overlay!=null&&overlay.getRootWindowInsets()!=null
                   &&overlay.getRootWindowInsets().isVisible(android.view.WindowInsets.Type.ime())))return;
            Rect bounds=m.getBounds();
            String scene=innerNavigationScene(bounds);
            String currentLineKey=pixelSceneKey(scene,bounds);
            if(!lineScene()||currentLineKey==null)return;
            if(linePortrait294(bounds)&&lineVerifiedVisit355(navigationOverlay,currentLineKey,scene,bounds)){
                // A contact/chat switch in the same verified full-screen layout is
                // not a new taskbar. Keep the current three glyphs and avoid a new capture.
                linePageKeep355++;
                if(!pixelBusy){navigationOverlay.setIndependentPixelCorrection(lineFresh353);navigationOverlay.setLinePending353(false);}
                return;
            }
            if(linePortrait294(bounds)&&navigationOverlay==pixelAttemptView&&currentLineKey.equals(pixelAttemptKey)&&pixelRetryNeeded){syncNavigationOverlay();return;}
            if(pixelBusy||pixelPendingView!=null)return; // existing guarded attempt owns this pass
            long now=android.os.SystemClock.elapsedRealtime();
            if(now-lineLastRecheck<6000L)return; // no repeated capture on rapid taps
            lineLastRecheck=now;
            pixelAttemptKey=null;pixelAttemptView=null;pixelAttemptCount=0;linePriorMatch294=null;linePendingDeferrals294=0;
            pixelRetryNeeded=false;pixelPendingKey=null;pixelPendingView=null;
            traceNavigation("#"+navigationWakeSequence+" LINE頁面切換｜保留暫時座標，重新驗證");
            syncNavigationOverlay();
        }catch(RuntimeException ignored){}
    }
    private boolean powerReceiverRegistered;
    // TEST54: independent opt-out for the second-stage optimizations.
    private boolean stage2Enabled;
    private boolean colorsDirty = true;
    private RainbowGradient statusGradient,navGradient,batteryNumberGradient;
    private void updateGradients(){
        statusGradient=new RainbowGradient(prefs,RainbowGradient.STATUS);
        navGradient=new RainbowGradient(prefs,RainbowGradient.NAV);
        batteryNumberGradient=prefs.getInt(RainbowGradient.BATTERY+"mode",0)==4
            ?statusGradient:new RainbowGradient(prefs,RainbowGradient.BATTERY);
    }
    private boolean gradientAnimation(){return (statusGradient!=null&&statusGradient.animated())||(navGradient!=null&&navGradient.animated())||(batteryNumberGradient!=null&&batteryNumberGradient.animated());}
    private boolean cachedRainbowActive, cachedGlobalRainbow, cachedBackgroundRainbow, cachedBatteryFollow;
    private long cachedCycle;
    private int cachedOpacity;
    private final int[] cachedPalette = new int[7];
    private final int[] cachedFixed = new int[StatusBarSettingsActivity.COLOR_KEYS.length];
    private final boolean[] cachedItemRainbow = new boolean[StatusBarSettingsActivity.COLOR_KEYS.length];
    private boolean geometryCheckPending;
    private final Runnable deferredGeometryCheck = () -> {
        geometryCheckPending = false;
        checkDisplayGeometry();
    };
    private void refreshColorCache() {
        if (!colorsDirty) return;
        updateGradients();
        cachedGlobalRainbow = show("rainbow_enabled", false);
        cachedBackgroundRainbow = show("rainbow_bg", false);
        cachedBatteryFollow = show("battery_follow_rainbow", false);
        cachedCycle = opt("rainbow_period", 7, 2, 30) * 1000L;
        cachedOpacity = opt("background_opacity", 76, 0, 100);
        cachedRainbowActive = cachedGlobalRainbow || cachedBackgroundRainbow;
        for (int i=0; i<cachedPalette.length; i++)
            cachedPalette[i] = NeonRainbow.statusColor(prefs,i,StatusBarSettingsActivity.SEVEN_COLORS[i]);
        for (int i=0; i<cachedFixed.length; i++) {
            cachedFixed[i] = StatusBarSettingsActivity.getIndividualColor(prefs, i);
            cachedItemRainbow[i] = show("rainbow_item_" + StatusBarSettingsActivity.COLOR_KEYS[i], false);
            cachedRainbowActive |= cachedItemRainbow[i];
        }
        colorsDirty = false;
    }
    private boolean shouldColor(View view, boolean animationOnly) {
        return view != null && (!stage2Enabled || !animationOnly || view.getVisibility() == View.VISIBLE);
    }
    private void colorText(TextView view, int color) {
        if (!stage2Enabled || view.getCurrentTextColor() != color) view.setTextColor(color);
    }
    private void gradientText(TextView v,int legacy,int slot){
        RainbowGradient s=statusGradient;boolean use=s!=null&&s.enabled();
        colorText(v,use?(s.mode==3?s.fixed:Color.WHITE):legacy);
        if(v instanceof RainbowGradient.TextTarget)((RainbowGradient.TextTarget)v).gradient(use?s:null,slot*.10f);
    }
    private boolean canRender() {
        if(WalletQuiet335.suppress336(this))return false;
        if (prefs == null || !prefs.getBoolean("smart_power", true)) return true;
        PowerManager power = (PowerManager) getSystemService(POWER_SERVICE);
        return power == null || power.isInteractive();
    }
    // Bounded wake/unlock reconciliation; no new perpetual polling or wakelock.
    private boolean wakeChecksPending;
    private int navigationRecoveryCount;
    // TEST109: sample only our own overlay and public insets; never read other apps.
    // TEST110: opt-in SystemUI accessibility bounds probe; never capture pixels or text.
    static volatile String nativeNavigationReport = "原廠座標診斷未啟用";
    private int nativeNavigationBucket = -2;
    private ShadeTextGradient shadeText;
    private PanelLiveColors panelLive;
    private void configureNativeNavigationProbe() {
        android.accessibilityservice.AccessibilityServiceInfo info = getServiceInfo();
        if (info == null) return;
        int flags = android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
            | android.accessibilityservice.AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS;
        int next = (show("navigation_native_probe", false) || show("navigation_inner_enabled", false) || show("navigation_outer_pixel_align",false) || show(ShadeTextGradient.ENABLE,false) || show(PanelLiveColors.ENABLE,false)) ? info.flags | flags : info.flags & ~flags;
        int extra328=android.accessibilityservice.AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS;
        next&=~extra328;
        int events=info.eventTypes;
        int newEvents=(show(ShadeTextGradient.ENABLE,false)||show(PanelLiveColors.ENABLE,false))?events|AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED:events&~AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED;
        if(show(PanelLiveColors.ENABLE,false)||show(ShadeTextGradient.ENABLE,false))newEvents|=AccessibilityEvent.TYPE_VIEW_SCROLLED;
        long timeout327=100L;
        if (next != info.flags||newEvents!=events||info.notificationTimeout!=timeout327) { info.flags = next;info.eventTypes=newEvents;info.notificationTimeout=timeout327;setServiceInfo(info); }
        nativeNavigationBucket = -2;
        if (!show("navigation_native_probe", false)) nativeNavigationReport = "原廠座標診斷未啟用";
    }
    private void findNativeButtons(android.view.accessibility.AccessibilityNodeInfo node,
            android.graphics.Rect area, android.graphics.Rect[] found, int[] count) {
        if (node == null || count[0]++ >= 120) return;
        if (!"com.android.systemui".contentEquals(node.getPackageName() == null ? "" : node.getPackageName())) return;
        String id = node.getViewIdResourceName();
        if (id != null && node.isVisibleToUser() && id.startsWith("com.android.systemui:id/")) {
            String key = id.substring(id.lastIndexOf('/') + 1);
            int index = ("recent_apps".equals(key) || "recents".equals(key) || "recent".equals(key)) ? 0 :
                "home".equals(key) ? 1 : "back".equals(key) ? 2 : -1;
            if (index >= 0) {
                android.graphics.Rect r = new android.graphics.Rect();
                node.getBoundsInScreen(r);
                if (!r.isEmpty() && area.contains(r) && (area.width() >= area.height()
                        ? r.width() < area.width()/2 : r.height() < area.height()/2)) found[index] = r;
            }
        }
        for (int i=0; i<node.getChildCount() && count[0]<120; i++) {
            android.view.accessibility.AccessibilityNodeInfo child = node.getChild(i);
            if (child != null) {
                try { findNativeButtons(child, area, found, count); }
                finally { child.recycle(); }
            }
        }
    }
    private void sampleNativeNavigation(android.graphics.Rect screen, int bottom) {
        if (!show("navigation_native_probe", false)) return;
        long elapsed = navigationWakeAt < 0 ? -1 : android.os.SystemClock.elapsedRealtime() - navigationWakeAt;
        int bucket = -1;
        for (int i=0;i<NAV_TRACE_MS.length;i++) if (elapsed >= NAV_TRACE_MS[i]) bucket=i;
        if (bucket <= nativeNavigationBucket) return;
        nativeNavigationBucket = bucket;
        android.graphics.Rect area = new android.graphics.Rect(screen.left, screen.bottom-bottom, screen.right, screen.bottom);
        android.graphics.Rect[] found = new android.graphics.Rect[3];
        String report;
        try {
            int candidates = 0;
            for (android.view.accessibility.AccessibilityWindowInfo window : getWindows()) {
                if (window.getType() != android.view.accessibility.AccessibilityWindowInfo.TYPE_SYSTEM) continue;
                android.graphics.Rect wr = new android.graphics.Rect();
                window.getBoundsInScreen(wr);
                if (!android.graphics.Rect.intersects(wr, area) || wr.height() > bottom*2) continue;
                android.view.accessibility.AccessibilityNodeInfo root = window.getRoot();
                if (root == null) continue;
                try {
                    if ("com.android.systemui".contentEquals(root.getPackageName() == null ? "" : root.getPackageName())) {
                        candidates++;
                        findNativeButtons(root, area, found, new int[]{0});
                    }
                } finally { root.recycle(); }
            }
            String[] labels = {"最近使用", "主畫面", "返回"};
            StringBuilder b = new StringBuilder("SystemUI 底部視窗 ").append(candidates);
            for (int i=0;i<3;i++) {
                b.append("｜").append(labels[i]).append(" ");
                if (found[i] == null) b.append("未公開");
                else b.append(found[i].toShortString()).append(" 中心 ")
                    .append(found[i].exactCenterX()).append(",").append(found[i].exactCenterY());
            }
            report = b.append("｜僅節點範圍，非實際圖案像素").toString();
        } catch (RuntimeException e) { report = "原廠節點無法取得：" + e.getClass().getSimpleName(); }
        nativeNavigationReport = report;
        traceNavigation("#" + navigationWakeSequence + " +" + elapsed + "ms 原廠節點｜" + report);
    }
    private long navigationWakeAt = -1L;
    private int navigationWakeSequence, navigationTraceBucket = -1;
    private static final int[] NAV_TRACE_MS = {0, 250, 1000, 1500, 3000, 8000, 15000, 30000};
    private final java.util.ArrayDeque<String> navigationTraceRows = new java.util.ArrayDeque<>();
    static volatile String navigationWakeTrace = "尚無亮屏紀錄";
    private void traceNavigation(String row) {
        if (navigationTraceRows.size() >= 32) navigationTraceRows.removeFirst();
        navigationTraceRows.addLast(row);
        navigationWakeTrace = android.text.TextUtils.join("\n\n", navigationTraceRows);
    }
    private void sampleNavigationWake(String details, int[] location) {
        if (navigationWakeAt < 0 || navigationOverlay == null || !navigationOverlay.isLaidOut()) return;
        long elapsed = android.os.SystemClock.elapsedRealtime() - navigationWakeAt;
        int bucket = -1;
        for (int i=0; i<NAV_TRACE_MS.length; i++) {
            if (elapsed >= NAV_TRACE_MS[i]) bucket=i;
        }
        if (bucket <= navigationTraceBucket) return;
        navigationTraceBucket = bucket;
        traceNavigation("#" + navigationWakeSequence + " +" + elapsed + "ms｜"
            + details + "｜圖層 " + location[0] + "," + location[1]
            + " " + navigationOverlay.getWidth() + "x" + navigationOverlay.getHeight()
            + "｜" + navigationOverlay.allCentersDiagnostic(location[0], location[1]));
    }
    private final Runnable wakeGeometryCheck = () -> {
        if (!connected || !canRender() || !isScreenInteractive()) return;
        if (overlay == null) {
            if (show("enabled", false)) this.rebuildTask.run();
        } else {
            checkDisplayGeometry();
            applyColors();
        }
    };
    private final Runnable finishWakeCheck = () -> {
        if (!connected || !canRender() || !isScreenInteractive()) {
            wakeChecksPending = false;
            return;
        }
        if (overlay != null) {
            // Allow the last bounded wake check to correct a misplaced window too.
            checkDisplayGeometry();
            // Reconcile once after the system has settled, even if metrics
            // are identical to the first frame of the unlock transition.
            if (navigationOverlay != null) {
                configureNavigationView(navigationOverlay);
                applyNavigationColors(navigationOverlay);
                navigationOverlay.requestLayout();
                navigationOverlay.invalidate();
            }
        }
        wakeChecksPending = false;
        if (overlay != null) syncNavigationOverlay();
    };
    private boolean isScreenInteractive() {
        PowerManager power = (PowerManager)getSystemService(POWER_SERVICE);
        return power == null || power.isInteractive();
    }
    private void cancelWakeChecks() {
        handler.removeCallbacks(wakeGeometryCheck);
        handler.removeCallbacks(finishWakeCheck);
        wakeChecksPending = false;
    }
    private void resumeAfterWake() {
        cancelWakeChecks();
        if (!connected || !canRender() || !isScreenInteractive()) return;
        handler.removeCallbacks(rebuildTask);
        if (!show("enabled", false)) return;
        wakeChecksPending = true;
        navigationRecoveryCount = 0;
        pendingInnerWakeScene = null;
        pendingInnerWakeAt = 0L;
        navigationWakeAt = android.os.SystemClock.elapsedRealtime();
        navigationTraceBucket = -1;
        nativeNavigationBucket = -2;
        navigationWakeSequence++;
        // TEST129: invalidate callbacks from a previous cover unlock, including
        // SCREEN_ON followed immediately by USER_PRESENT on the same view.
        if (show("navigation_outer_pixel_align",false)) {
            try {
                Rect cover=wm.getCurrentWindowMetrics().getBounds();
                if (cover.width()<dp(600) && cover.width()<cover.height()) {
                    if (pixelBusy && navigationOverlay!=null && !navigationOverlayInner) {
                        pixelSerial++; pixelBusy=false; navigationOverlay.setAlpha(1f);
                    }
                    pixelPendingKey=null; pixelPendingView=null;
                    pixelAttemptKey=null; pixelAttemptView=null;
                    pixelAttemptCount=0; pixelRetryNeeded=false;
                    outerPreflightKey=null; outerPreflightRetries=0;
                    outerWakePollSequence=navigationWakeSequence;
                    outerWakePollCount=0; outerWakePollPending=false;
                    outerRestoredView=null; outerRestoredKey=null;
                }
            } catch (RuntimeException ignored) {}
        }
        if (show("navigation_color_enabled", false)) traceNavigation("#" + navigationWakeSequence + " 亮屏／解鎖事件");
        int settleMs = opt("navigation_wake_settle_seconds", 0, 0, 30)*1000;
        if (settleMs > 0) handler.postDelayed(wakeGeometryCheck, settleMs + 50L);
        wakeGeometryCheck.run();
        handler.postDelayed(wakeGeometryCheck, 32L);
        handler.postDelayed(wakeGeometryCheck, 80L);
        handler.postDelayed(wakeGeometryCheck, 250L);
        handler.postDelayed(wakeGeometryCheck, 650L);
        handler.postDelayed(wakeGeometryCheck, 1000L);
        handler.postDelayed(wakeGeometryCheck, 1500L);
        handler.postDelayed(wakeGeometryCheck, 2200L);
        if (show("navigation_inner_enabled", false)) {
            handler.postDelayed(wakeGeometryCheck, 3000L);
            handler.postDelayed(wakeGeometryCheck, 3800L);
            handler.postDelayed(finishWakeCheck, Math.max(4500L, settleMs + 600L));
            if (show("navigation_inner_pixel_align",false) || show("navigation_outer_pixel_align",false)) {
                handler.postDelayed(wakeGeometryCheck, 5200L);
                handler.postDelayed(wakeGeometryCheck, 6500L);
            }
        } else {
            handler.postDelayed(finishWakeCheck, Math.max(3000L, settleMs + 600L));
            if (show("navigation_outer_pixel_align",false)) {
                handler.postDelayed(wakeGeometryCheck, 5200L);
                handler.postDelayed(wakeGeometryCheck, 6500L);
            }
        }
    }
    private final BroadcastReceiver powerReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (!connected) return;
            if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) {
                handler.removeCallbacks(walletExit335);
                resetWalletAtSleep336();
                if(walletPortrait321!=null)walletPortrait321.suspend();
                if(shadeText!=null)shadeText.hide();
                if(panelLive!=null)panelLive.hide();
                cancelWakeChecks();
                if (show("navigation_color_enabled", false) && navigationOverlay != null && navigationOverlay.isLaidOut()) {
                    int[] beforeOff = new int[2];
                    navigationOverlay.getLocationOnScreen(beforeOff);
                    traceNavigation("#" + navigationWakeSequence + " 熄屏前｜"
                        + navigationOverlay.allCentersDiagnostic(beforeOff[0], beforeOff[1])
                        + "｜熄屏前配置 " + navigationDiagnostic);
                }
                navigationWakeAt = -1L;
                removeNavigationOverlay();
                if (prefs.getBoolean("smart_power", true)) {
                    handler.removeCallbacks(rebuildTask);
                    removeOverlay();
                }
            } else if (Intent.ACTION_SCREEN_ON.equals(intent.getAction()) ||
                    Intent.ACTION_USER_PRESENT.equals(intent.getAction())) {
                handler.removeCallbacks(walletExit335);
                checkWallet335();
                resumeAfterWake();
                if(walletPortrait321!=null)walletPortrait321.request();
                if(shadeText!=null)shadeText.refresh();
                if(panelLive!=null)panelLive.refresh();
            }
        }
    };
    private DisplayManager displayManager;
    private String navigationConfig291="";
    private int lastDisplayWidth = -1;
    private int lastDisplayHeight = -1;
    private LinearLayout dateAndTime;
    private int dateFitMode = 0;
    private int lastBackgroundColor = Integer.MIN_VALUE;
    private final SharedPreferences.OnSharedPreferenceChangeListener settingsListener =
        (sp, key) -> onSettingsChanged(key);
    private final DisplayManager.DisplayListener displayListener = new DisplayManager.DisplayListener() {
        @Override public void onDisplayAdded(int displayId) { checkDisplayGeometry(); }
        @Override public void onDisplayRemoved(int displayId) { checkDisplayGeometry(); }
        @Override public void onDisplayChanged(int displayId) { if(shadeText!=null&&displayId==android.view.Display.DEFAULT_DISPLAY)shadeText.displayChanged(); if(panelLive!=null&&displayId==android.view.Display.DEFAULT_DISPLAY)panelLive.geometryChanged(); checkDisplayGeometry(); }
    };
    private final Runnable rebuildTask = new Runnable() {
        @Override public void run() {
            if (!connected || prefs == null) return;
            if (prefs.getBoolean("enabled", false) && canRender()) showOverlay();
            else removeOverlay();
        }
    };
    private int overrideNetworkType;
    private TelephonyManager telephonyManager;
    private TelephonyCallback mobileCallback;

    private final Runnable statusTask = new Runnable() {
        @Override public void run() {
            if (overlay == null || !canRender()) return;
            updateStatus();
            syncNavigationOverlay();
            handler.postDelayed(this, STATUS_REFRESH_MS);
        }
    };
    private final Runnable rainbowTask = new Runnable() {
        @Override public void run() {
            if (overlay == null || !canRender()) return;
            applyColors(true);
            if (isRainbowActive()) handler.postDelayed(this, gradientAnimation()?80L:RAINBOW_REFRESH_MS);
        }
    };

    @Override public void onCreate() {
        super.onCreate();
        prefs = getSharedPreferences(StatusBarSettingsActivity.class.getName(), MODE_PRIVATE);
        SharedPreferences.Editor retiredHomeLabels = prefs.edit();
        for(String key:prefs.getAll().keySet()) if(key.startsWith("home_label_")) retiredHomeLabels.remove(key);
        retiredHomeLabels.apply();
        stage2Enabled = prefs.getBoolean("smart_power_stage2", true);
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
    }

    @Override protected void onServiceConnected() {
        super.onServiceConnected();
        connected = true;
        if(walletPortrait321==null)walletPortrait321=new WalletPortraitLock(this,prefs,handler);
        walletPortrait321.start();
        if(shadeText==null)shadeText=new ShadeTextGradient(this,prefs);
        if(panelLive==null)panelLive=new PanelLiveColors(this,prefs);
        stage2Enabled = prefs.getBoolean("smart_power_stage2", true);
        colorsDirty = true;
        prefs.registerOnSharedPreferenceChangeListener(settingsListener);
        configureNativeNavigationProbe();
        panelLive.refresh();
        checkWallet335();
        if (!powerReceiverRegistered) {
            IntentFilter filter = new IntentFilter(Intent.ACTION_SCREEN_ON);
            filter.addAction(Intent.ACTION_SCREEN_OFF);
            filter.addAction(Intent.ACTION_USER_PRESENT);
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(powerReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
            else registerReceiver(powerReceiver, filter);
            powerReceiverRegistered = true;
        }
        displayManager = (DisplayManager) getSystemService(Context.DISPLAY_SERVICE);
        if (displayManager != null) displayManager.registerDisplayListener(displayListener, handler);
        scheduleRebuild();
    }

    // Visual isolation checks foreground package only.
    private final Runnable walletExit335=this::checkWallet335;
    private void queueWallet336(long delay){
        if(connected&&!handler.hasCallbacks(walletExit335))handler.postDelayed(walletExit335,delay);
    }
    private void resetWalletAtSleep336(){
        if(!WalletQuiet335.active)return;
        WalletQuiet335.active=false;
        WalletQuiet335.exited336++;
        WalletQuiet335.lockReset336++;
        sendBroadcast(new Intent(WalletQuiet335.REFRESH).setPackage(getPackageName()));
    }
    private void checkWallet335(){
        if(!connected)return;
        handler.removeCallbacks(walletExit335);
        if(!prefs.getBoolean(WalletQuiet335.ENABLE,true)||!WalletQuiet335.eligible336(this)){
            if(WalletQuiet335.active)WalletQuiet335.lockReset336++;
            setWalletQuiet335(false);return;
        }
        String pkg=WalletQuiet335.foregroundPackage337(this);
        // Never enter from a stale event; an unverified foreground fails open.
        setWalletQuiet335(WalletQuiet335.shouldSuppress336(true,true,false,pkg));
        if(WalletQuiet335.active){if(walletPortrait321!=null)walletPortrait321.request();queueWallet336(350L);}
    }
    private void setWalletQuiet335(boolean active){
        active=active&&WalletQuiet335.eligible336(this);
        if(WalletQuiet335.active==active)return;
        WalletQuiet335.active=active;
        if(active)WalletQuiet335.entered336++;else WalletQuiet335.exited336++;
        sendBroadcast(new Intent(WalletQuiet335.REFRESH).setPackage(getPackageName()));
        if(active){
            handler.removeCallbacks(rebuildTask);cancelWakeChecks();
            if(shadeText!=null)shadeText.hide();
            if(panelLive!=null)panelLive.hide();
            removeOverlay();
        }else if(connected&&isScreenInteractive()){
            scheduleRebuild();
            if(shadeText!=null)shadeText.refresh();
            if(panelLive!=null)panelLive.refresh();
        }
    }
    // This service does NOT inspect or collect text from other apps.
    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        if(WalletQuiet335.active&&!WalletQuiet335.eligible336(this)){
            WalletQuiet335.lockReset336++;
            handler.removeCallbacks(walletExit335);setWalletQuiet335(false);
        }
        if(event!=null&&(event.getEventType()==AccessibilityEvent.TYPE_WINDOWS_CHANGED||event.getEventType()==AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED)){
            String pkg=event.getPackageName()==null?"":event.getPackageName().toString();
            if(walletPortrait321!=null)walletPortrait321.request();
            if(WalletQuiet335.active||WalletQuiet335.isWallet(pkg)){
                checkWallet335();
                if(WalletQuiet335.isWallet(pkg)&&WalletQuiet335.eligible336(this)&&prefs.getBoolean(WalletQuiet335.ENABLE,true))queueWallet336(120L);
            }else if(prefs.getBoolean(WalletQuiet335.ENABLE,true)&&WalletQuiet335.eligible336(this)){
                queueWallet336(120L);
            }
        }
        if(WalletQuiet335.suppress336(this))return;
        if(panelLive!=null&&event!=null&&show(PanelLiveColors.ENABLE,false)){
            int type=event.getEventType();
            if(type==AccessibilityEvent.TYPE_WINDOWS_CHANGED||type==AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED)panelLive.refresh();
            else if(type==AccessibilityEvent.TYPE_VIEW_SCROLLED&&"com.android.systemui".contentEquals(event.getPackageName()==null?"":event.getPackageName()))panelLive.onScroll();
            else if(type==AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED&&"com.android.systemui".contentEquals(event.getPackageName()==null?"":event.getPackageName()))panelLive.refresh();
        }
        if(event!=null&&LINE_PACKAGE.contentEquals(event.getPackageName()==null?"":event.getPackageName())
                &&(event.getEventType()==AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                    ||event.getEventType()==AccessibilityEvent.TYPE_WINDOWS_CHANGED))scheduleLineEntry353(false);
        // TEST187: a LINE page transition is not a display rotation. Recheck
        // the final layout after the transition, coalescing rapid events.
        // Only package and event type are used; no LINE text or content.
        if(event!=null&&show("navigation_inner_enabled",false)
                &&navigationOverlayInner&&LINE_PACKAGE.contentEquals(event.getPackageName()==null?"":event.getPackageName())
                &&(event.getEventType()==AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                    ||event.getEventType()==AccessibilityEvent.TYPE_WINDOWS_CHANGED
                    ||event.getEventType()==AccessibilityEvent.TYPE_VIEW_CLICKED)){
            handler.removeCallbacks(lineNavigationSettle);
            handler.postDelayed(lineNavigationSettle,650L);
        }
        if(shadeText!=null&&event!=null&&show(ShadeTextGradient.ENABLE,false)){
            int type=event.getEventType();
            if(type==AccessibilityEvent.TYPE_WINDOWS_CHANGED||type==AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED){shadeText.refresh();}
            else if(type==AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED||type==AccessibilityEvent.TYPE_VIEW_SCROLLED){if("com.android.systemui".contentEquals(event.getPackageName()==null?"":event.getPackageName()))shadeText.refresh();return;}
        }
        if (!stage2Enabled) { checkDisplayGeometry(); return; }
        // Coalesce noisy content-change events; real DisplayManager and
        // configuration events still take their original immediate path.
        if (!connected || overlay == null || geometryCheckPending || !canRender() || !isScreenInteractive()) return;
        geometryCheckPending = true;
        boolean windowTransition = event != null &&
            (event.getEventType() == AccessibilityEvent.TYPE_WINDOWS_CHANGED
             || event.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED);
        handler.postDelayed(deferredGeometryCheck,
            windowTransition && show("navigation_inner_enabled",false) ? 32L : 200L);
    }

    @Override public void onInterrupt() { if(walletPortrait321!=null)walletPortrait321.suspend(); if(shadeText!=null)shadeText.hide(); if(panelLive!=null)panelLive.hide(); }

    @Override public void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        if(walletPortrait321!=null)walletPortrait321.request();
        refreshNavigationConfig291();
        if(shadeText!=null)shadeText.configurationChanged();
        if(panelLive!=null)panelLive.geometryChanged();
        resetShadeNav();
        if (config.screenWidthDp >= 600) navigationSawWide = true;
        scheduleRebuild();
        final int generation=++innerRotationGeneration;
        if(show("navigation_inner_enabled",false)) {
            for(long delay:new long[]{350L,700L,1300L,2200L,3500L}) handler.postDelayed(()->{
                if(generation!=innerRotationGeneration||!connected||overlay==null||!canRender()||!isScreenInteractive())return;
                int[] dims=getScreenSize();
                if(Math.min(dims[0],dims[1])>=dp(600))checkDisplayGeometry();
            },delay);
        }
    }

    private void scheduleRebuild() {
        if (!connected) return;
        handler.removeCallbacks(rebuildTask);
        if (!canRender()) { removeOverlay(); return; }
        handler.postDelayed(rebuildTask, 350);
    }

    private int[] getScreenSize() {
        if (Build.VERSION.SDK_INT >= 30 && wm != null) {
            try {
                Rect bounds = wm.getCurrentWindowMetrics().getBounds();
                return new int[]{bounds.width(), bounds.height()};
            } catch (RuntimeException ignored) { }
        }
        return new int[]{getResources().getDisplayMetrics().widthPixels,
            getResources().getDisplayMetrics().heightPixels};
    }

    private void refreshNavigationConfig291(){
        Configuration c=getResources().getConfiguration();
        String stamp=getResources().getDisplayMetrics().densityDpi+":"+c.fontScale+":"+(Build.VERSION.SDK_INT>=31?c.fontWeightAdjustment:0);
        if(stamp.equals(navigationConfig291))return;
        boolean changed=!navigationConfig291.isEmpty(); navigationConfig291=stamp;
        if(!changed)return;
        lineProfiles356.clear();pixelCorrectionCache.clear();outerVerifiedWake.clear();outerVisibleAttemptWake.clear();pixelAttemptKey=null;pixelAttemptView=null;pixelAttemptCount=0;pixelRetryNeeded=false;pixelVisitGeneration++;
        removeNavigationOverlay();
    }

    private void checkDisplayGeometry() {
        if (!connected || overlay == null || !canRender()) return;
        refreshNavigationConfig291();
        int[] dims = getScreenSize();
        if (dims[0] >= dp(600)) navigationSawWide = true;
        // Samsung's display-change callbacks can fire without the physical size
        // changing (e.g. refresh rate changes). Rebuilding then made the bar flash.
        if (dims[0] != lastDisplayWidth || dims[1] != lastDisplayHeight) {
            if (navigationOverlayInner || (show("navigation_inner_enabled",false) && Math.min(dims[0],dims[1])>=dp(600))) removeNavigationOverlay();
            scheduleRebuild();
        } else syncNavigationOverlay();
    }

    private void onSettingsChanged(String key) {
        if (!connected || prefs == null) return;
        if(WalletQuiet335.ENABLE.equals(key)){checkWallet335();if(walletPortrait321!=null)walletPortrait321.preferenceChanged();return;}
        if(WalletPortraitLock.ENABLE.equals(key)){if(walletPortrait321!=null)walletPortrait321.preferenceChanged();return;}
        colorsDirty = true;
        if(key!=null&&key.startsWith(PanelLiveColors.PREFIX)){if(PanelLiveColors.ENABLE.equals(key))configureNativeNavigationProbe();if(panelLive!=null)panelLive.refresh();return;}
        if(key!=null&&(key.startsWith("shade_text_")||key.startsWith(ShadeTextGradient.QUICK)||key.startsWith(ShadeTextGradient.NOTIFY))){
            if(ShadeTextGradient.ENABLE.equals(key))configureNativeNavigationProbe();
            if(shadeText!=null)shadeText.refresh();return;
        }
        if(key!=null&&(key.startsWith("status_margin_")||key.equals("left")||key.equals("right")||key.equals("top_edge_gap"))){
            updateStatusMargins();return;
        }
        if(key!=null&&key.startsWith("fx_")){
            if(!canRender())return;
            if(overlay!=null){applyColors();handler.removeCallbacks(rainbowTask);if(isRainbowActive())handler.post(rainbowTask);}
            return;
        }
        if (key != null && key.startsWith("navigation_")) {
            if ("navigation_native_probe".equals(key) || "navigation_inner_enabled".equals(key) || "navigation_outer_pixel_align".equals(key)) configureNativeNavigationProbe();
            if (key.startsWith("navigation_outer_pixel_")) pixelCorrectionCache.keySet().removeIf(k -> k.startsWith("outer:"));
            else {pixelCorrectionCache.clear();lineProfiles356.clear();}
            outerVerifiedWake.clear();
            outerVisibleAttemptWake.clear();
            pixelLastRestoreTrace=null; pixelVerifiedCacheKey=null;
            outerRestoredView=null; outerRestoredKey=null;
            pixelAttemptKey = null; pixelAttemptView = null;
            pixelAttemptCount = 0; pixelRetryNeeded = false;
            pixelPendingView = null; pixelPendingKey = null;
            pixelVisitGeneration++;
            if (pixelBusy) { pixelSerial++; pixelBusy=false; if (navigationOverlay!=null) navigationOverlay.setAlpha(1f); }
            if (navigationOverlay != null) navigationOverlay.setPixelCorrection(0,0);
            if (navigationOverlay != null) {
                configureNavigationView(navigationOverlay);
            }
            syncNavigationOverlay();
            colorNavigationOverlay();
            return;
        }
        if ("smart_power_stage2".equals(key)) {
            stage2Enabled = prefs.getBoolean("smart_power_stage2", true);
            scheduleRebuild();
            return;
        }
        if ("smart_power".equals(key)) { scheduleRebuild(); return; }
        if (!canRender()) { removeOverlay(); return; }
        if (key != null && (key.endsWith("_color")
            || key.startsWith("rainbow_") || key.equals("background_opacity"))) {
            if (overlay != null) {
                applyColors();
                handler.removeCallbacks(rainbowTask);
                if (isRainbowActive()) handler.post(rainbowTask);
            }
            return;
        }
        if ("battery_follow_rainbow".equals(key) && batteryIcon != null) {
            applyColors();
            return;
        }
        if ("battery_style".equals(key) && batteryIcon != null) {
            batteryIcon.setStyle(opt("battery_style", 0, 0, 49));
            scheduleRebuild(); // Refresh spacing when switching portrait/landscape.
            return;
        }
        if ("battery_text_size".equals(key) && batteryIcon != null) {
            batteryIcon.setFontSp(opt("battery_text_size", 18, 7, 22));
            if (opt("battery_style", 0, 0, 49) == 49) {
                batteryIcon.resizeCat50ForFont();
            }
            return;
        }
        if ("corner_radius".equals(key) && overlayBackground != null) {
            overlayBackground.setCornerRadius(dp(opt("corner_radius", 8, 0, 25)));
            return;
        }
        scheduleRebuild();
    }

    private int dp(float value) {
        return (int)(value * getResources().getDisplayMetrics().density + 0.5f);
    }
    private int opt(String key, int def, int min, int max) {
        return Math.max(min, Math.min(max, prefs.getInt(key, def)));
    }
    private boolean show(String key, boolean def) { return prefs.getBoolean(key, def); }
    private int savedColor(int index) {
        if (stage2Enabled) { refreshColorCache(); return cachedFixed[index]; }
        return StatusBarSettingsActivity.getIndividualColor(prefs, index);
    }
    private TextClock clock(String format, int size, int color) {
        TextClock t = new RainbowGradient.Clock(this);
        t.setFormat24Hour(format);
        t.setFormat12Hour(format);
        t.setIncludeFontPadding(false);
        t.setGravity(Gravity.TOP);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setSingleLine(true);
        return t;
    }
    private SymbolIcon addSymbol(LinearLayout parent, int shape, int size) {
        SymbolIcon icon = new SymbolIcon(this, shape);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(size), dp(size));
        int gap = dp(opt("icon_spacing", 3, 0, 15));
        lp.leftMargin = gap / 2;
        lp.rightMargin = gap - gap / 2;
        parent.addView(icon, lp);
        return icon;
    }
    // TEST12: picker numbers 06,07,08,13,14,15,16,18,19,20.
    private static boolean isTest47Upright(int style) {
        return style == 40 || style == 41 || style == 46 || style == 47;
    }
    private static boolean isUprightBatteryStyle(int style) {
        switch (style) {
            case 5: case 6: case 7: case 12: case 13:
            case 14: case 15: case 17: case 18: case 19: case 40: case 41: case 46: case 47: return true;
            default: return false;
        }
    }

    // TEST177: margins are independently saved for the two physical displays.
    // Unset profile values inherit the original common settings.
    private String statusMarginProfile(int[] screen) {
        return Math.min(screen[0],screen[1]) >= dp(600) ? "inner" : "outer";
    }
    private int statusMargin(String side,String profile,int def,int max) {
        return opt("status_margin_"+profile+"_"+side,opt(side,def,0,max),0,max);
    }
    private void applyStatusMargins(WindowManager.LayoutParams params,int[] screen) {
        String profile=statusMarginProfile(screen);
        int left=statusMargin("left",profile,12,80);
        int right=statusMargin("right",profile,12,80);
        int top=statusMargin("top_edge_gap",profile,4,16);
        int minWidth=Math.min(screen[0],dp(110));
        int leftPx=Math.min(dp(left),Math.max(0,screen[0]-minWidth));
        int rightPx=Math.min(dp(right),Math.max(0,screen[0]-minWidth-leftPx));
        params.width=Math.max(minWidth,screen[0]-leftPx-rightPx);
        params.x=leftPx;
        params.y=dp(top);
    }
    private void updateStatusMargins(){
        if(overlay==null||wm==null||!canRender())return;
        if(!(overlay.getLayoutParams() instanceof WindowManager.LayoutParams))return;
        WindowManager.LayoutParams params=(WindowManager.LayoutParams)overlay.getLayoutParams();
        int width=params.width,x=params.x,y=params.y;
        applyStatusMargins(params,getScreenSize());
        if(width==params.width&&x==params.x&&y==params.y)return;
        try{wm.updateViewLayout(overlay,params);if(dateAndTime!=null)dateAndTime.post(this::fitDateToSpace);}
        catch(RuntimeException ignored){params.width=width;params.x=x;params.y=y;}
    }
    private void showOverlay() {
        removeOverlay();
        if(!canRender())return;
        int height = opt("height", 44, 24, 90);

        overlay = new LinearLayout(this);
        overlay.setOrientation(LinearLayout.HORIZONTAL);
        overlay.setGravity(Gravity.CENTER_VERTICAL);
        overlay.setPadding(dp(5), 0, dp(5), 0);
        overlayBackground = new GradientDrawable();
        overlayBackground.setCornerRadius(dp(opt("corner_radius", 8, 0, 25)));
        overlay.setBackground(overlayBackground);

        // First row is ONLY one line: HH:mm:ss followed by yyyy/M/d weekday.
        dateAndTime = new LinearLayout(this);
        dateAndTime.setOrientation(LinearLayout.HORIZONTAL);
        // Align TextClock baselines, not their bounding-box centers.
        dateAndTime.setBaselineAligned(true);
        dateAndTime.setGravity(Gravity.TOP | Gravity.LEFT);
        dateAndTime.setClipChildren(true);
        dateFitMode = 0;
        int timeSp = opt("time_text_size", 16, 10, 30);
        hourMinute = clock("HH:mm", timeSp, savedColor(1));
        dateAndTime.addView(hourMinute);
        if (show("show_seconds", true)) {
            secondsView = clock(":ss", opt("seconds_text_size", 13, 8, 26), savedColor(2));
            dateAndTime.addView(secondsView);
        }
        boolean hasDate = show("show_date", true);
        boolean hasWeekday = show("show_weekday", true);
        if (hasDate) {
            String datePattern = show("short_date", false) ? "M/d" : "yyyy年M月d日";
            dateView = clock(datePattern, opt("date_text_size", 10, 8, 22), savedColor(3));
            dateView.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams dateLp = new LinearLayout.LayoutParams(-2, -2);
            dateLp.leftMargin = dp(opt("date_spacing", 8, 0, 24));
            dateAndTime.addView(dateView, dateLp);
        }
        if (hasWeekday) {
            weekdayView = clock(show("short_date", false) ? "E" : "EEEE",
                opt("date_text_size", 10, 8, 22), savedColor(9));
            LinearLayout.LayoutParams weekLp = new LinearLayout.LayoutParams(-2, -2);
            weekLp.leftMargin = dp(hasDate ? 3 : opt("date_spacing", 8, 0, 24));
            dateAndTime.addView(weekdayView, weekLp);
        }
        overlay.addView(dateAndTime, new LinearLayout.LayoutParams(0, -2, 1));
        dateAndTime.addOnLayoutChangeListener((v, l, t, r, b, oldL, oldT, oldR, oldB) -> {
            if (r - l > 0 && r - l != oldR - oldL) fitDateToSpace();
        });

        LinearLayout indicators = new LinearLayout(this);
        indicators.setOrientation(LinearLayout.HORIZONTAL);
        indicators.setGravity(Gravity.CENTER_VERTICAL | Gravity.RIGHT);
        int iconSize = opt("other_icon_size", 19, 12, 34);
        airplaneIcon = addSymbol(indicators, SymbolIcon.AIRPLANE, iconSize);
        alarmIcon = addSymbol(indicators, SymbolIcon.ALARM, iconSize);
        bluetoothIcon = addSymbol(indicators, SymbolIcon.BLUETOOTH, iconSize);
        soundIcon = addSymbol(indicators, SymbolIcon.VIBRATE, iconSize);
        nfcIcon = addSymbol(indicators, SymbolIcon.NFC, iconSize);
        vpnIcon = addSymbol(indicators, SymbolIcon.VPN, iconSize);
        dndIcon = addSymbol(indicators, SymbolIcon.DND, iconSize);

        int gap = dp(opt("icon_spacing", 3, 0, 15));
        wifiBars = new SignalBars(this, true);
        int wifiSize = opt("wifi_size", 20, 12, 36);
        LinearLayout.LayoutParams wifiLp = new LinearLayout.LayoutParams(dp(wifiSize), dp(wifiSize));
        wifiLp.setMargins(gap / 2, 0, gap / 2, 0);
        indicators.addView(wifiBars, wifiLp);

        cellBars = new SignalBars(this, false);
        int cellSize = opt("cell_size", 20, 12, 36);
        LinearLayout.LayoutParams cellLp = new LinearLayout.LayoutParams(dp(cellSize), dp(cellSize));
        cellLp.setMargins(gap / 2, 0, 0, 0);
        indicators.addView(cellBars, cellLp);
        networkType = new RainbowGradient.Label(this);
        networkType.setTextSize(opt("network_text_size", 12, 8, 22));
        networkType.setIncludeFontPadding(false);
        networkType.setSingleLine(true);
        networkType.setGravity(Gravity.CENTER_VERTICAL);
        indicators.addView(networkType);

        batteryIcon = new BatteryIcon(this);
        batteryIcon.setFontSp(opt("battery_text_size", 18, 7, 22));
        batteryIcon.setStyle(opt("battery_style", 0, 0, 49));
        // Use physical display width in dp to separate cover and unfolded layouts.
        // A fold/unfold geometry change already triggers a rebuild of this overlay.
        int screenWidthDp = Math.round(getScreenSize()[0] / getResources().getDisplayMetrics().density);
        String screenKey = screenWidthDp >= 600 ? "inner" : "outer";
        int width = opt("battery_size_" + screenKey, 40, 28, 90);
        int batteryHeight = opt("battery_height_" + screenKey, Math.max(19, width / 2), 16, 60);
        // TEST18: style 17 is a circular ring; avoid reserving a wide, empty battery slot.
        int selectedBatteryStyle = opt("battery_style", 0, 0, 49);
        // TEST33: compact circular assets 24 and 33 to their actual diameter.
        // Other styles keep TEST32's independent width/height sliders.
        boolean compactRound = selectedBatteryStyle == 23 || selectedBatteryStyle == 32 || selectedBatteryStyle == 31;
        // TEST34: use the requested width for bitmap circles 24/33.
        // TEST33 capped them at height+4dp, so increasing width had no effect.
        // Style 17 retains its established compact layout.
        // TEST39: 24,33 use the same compact slot as 17; cat 40 fits its own shape.
        // All other icons and their original TEST34 sizes remain unchanged.
        int displayedBatteryWidth = (selectedBatteryStyle == 16 || compactRound)
            ? Math.min(width, batteryHeight + 4)
            : (selectedBatteryStyle == 39
                ? Math.min(width, Math.round(batteryHeight * 1.5f) + 4)
                : width);
        // TEST52: reserve a wider compact slot for the semicircular 32 only.
        // Keep the original 2dp margin and the other battery styles untouched.
        if (selectedBatteryStyle == 31) {
            displayedBatteryWidth = Math.min(width, Math.round(batteryHeight * 1.20f) + 4);
        }
        int renderedBatteryHeight = isTest47Upright(selectedBatteryStyle)
            ? Math.min(height, batteryHeight + 2) : batteryHeight;
        // TEST48: give the full kitten and battery more vertical space.
        if (selectedBatteryStyle == 48 || selectedBatteryStyle == 49) {
            renderedBatteryHeight = Math.min(height, batteryHeight + 8);
            if (selectedBatteryStyle == 48) {
                displayedBatteryWidth = Math.min(width, Math.round(renderedBatteryHeight * 1.18f) + 2);
            } else {
                // TEST50: reserve a little extra space for the external live percentage.
                displayedBatteryWidth = width + 12;
            }
        }
        // TEST51: 19/20 retain their original artwork and charging path,
        // but occupy a taller viewport. 50 reserves only its current text width.
        if (selectedBatteryStyle == 18 || selectedBatteryStyle == 19) {
            renderedBatteryHeight = Math.min(height, batteryHeight + 5);
        }
        int batteryWidthPx = dp(displayedBatteryWidth);
        if (selectedBatteryStyle == 49) {
            batteryWidthPx = batteryIcon.compactCat50Width(batteryWidthPx, dp(renderedBatteryHeight));
        }
        LinearLayout.LayoutParams batteryLp = new LinearLayout.LayoutParams(batteryWidthPx, dp(renderedBatteryHeight));
        // TEST95: every artwork uses the same adjustable signal gap.
        // Optical corrections are additive and cannot override the slider.
        batteryLp.leftMargin = dp(BatterySpacing.marginDp(
            selectedBatteryStyle, opt("battery_spacing", 10, 0, 30),
            opt("battery_x_" + screenKey, 100, 0, 200)));
        indicators.addView(batteryIcon, batteryLp);
        batteryIcon.setAlpha(opt("battery_opacity", 100, 20, 100) / 100f);
        overlay.addView(indicators, new LinearLayout.LayoutParams(-2, -1));

        int[] screen = getScreenSize();
        int screenWidth = screen[0];
        lastDisplayWidth = screenWidth;
        lastDisplayHeight = screen[1];
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
            screenWidth, dp(height), WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.LEFT;
        applyStatusMargins(params,screen);
        try {
            overlay.setOnApplyWindowInsetsListener((view, insets) -> {
                if (connected && overlay == view && !geometryCheckPending && isScreenInteractive()) {
                    geometryCheckPending = true;
                    handler.post(deferredGeometryCheck);
                }
                return insets;
            });
            wm.addView(overlay, params);
            hasServiceWindow = true;
            dateAndTime.post(this::fitDateToSpace);
            registerMobileTypeCallback();
            syncNavigationOverlay();
            applyColors();
            updateStatus();
            handler.postDelayed(statusTask, STATUS_REFRESH_MS);
            if (isRainbowActive()) handler.post(rainbowTask);
        } catch (Exception error) {
            removeOverlay();
            // Vendor restrictions may reject this window type; keep the service
            // alive so the user can change settings or disable accessibility.
        }
    }

    private void fitDateToSpace() {
        if (dateAndTime == null || dateView == null || !show("auto_compact_date", true)) return;
        int available = dateAndTime.getWidth();
        if (available <= 0 || show("short_date", false)) return;

        // Keep time, date and weekday adjacent and on one baseline. When icons
        // take away space (including on a folded display), shorten only the date.
        java.util.Date now = new java.util.Date();
        java.util.Locale locale = java.util.Locale.TAIWAN;
        String[] patterns = {"yyyy年M月d日", "M月d日", "M/d"};
        float fixed = hourMinute.getPaint().measureText(hourMinute.getText().toString());
        if (secondsView != null) fixed += secondsView.getPaint().measureText(
            secondsView.getText().toString());
        fixed += dp(opt("date_spacing", 8, 0, 24));
        if (weekdayView != null) fixed += weekdayView.getPaint().measureText(
            weekdayView.getText().toString()) + dp(3);
        int mode = patterns.length - 1;
        for (int i = 0; i < patterns.length; i++) {
            String formatted = new java.text.SimpleDateFormat(patterns[i], locale).format(now);
            if (fixed + dateView.getPaint().measureText(formatted) < available - dp(2)) {
                mode = i;
                break;
            }
        }
        if (mode != dateFitMode) {
            dateFitMode = mode;
            dateView.setText(new java.text.SimpleDateFormat(patterns[mode], locale).format(new java.util.Date()));
        }
    }

    private void updateStatus() {
        if (batteryIcon != null) updateBattery();
        if (wifiBars != null) updateWifi();
        if (cellBars != null) updateCellular();
        if (bluetoothIcon != null) updateBluetooth();
        if (alarmIcon != null) updateAlarm();
        if (soundIcon != null) updateSoundAndAirplane();
        if (dndIcon != null) updateDnd();
        if (nfcIcon != null) updateNfcAndVpn();
        // Newly visible symbols receive their current color immediately.
        if (stage2Enabled) applyColors();
    }

    private void updateBattery() {
        if (!show("show_battery", true)) { batteryIcon.setVisibility(View.GONE); return; }
        batteryIcon.setVisibility(View.VISIBLE);
        int level = -1;
        boolean charging = false;
        try {
            Intent i = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (i != null) {
                int raw = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                int scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
                if (raw >= 0 && scale > 0) level = Math.round(raw * 100f / scale);
                int s = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
                charging = s == BatteryManager.BATTERY_STATUS_CHARGING
                    || s == BatteryManager.BATTERY_STATUS_FULL;
            }
            if (level < 0) {
                BatteryManager manager = (BatteryManager) getSystemService(BATTERY_SERVICE);
                if (manager != null) {
                    level = manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
                    charging = manager.isCharging();
                }
            }
        } catch (Exception ignored) {}
        batteryIcon.setBattery(level, charging);
    }

    private void updateWifi() {
        if (!show("show_wifi", true)) { wifiBars.setVisibility(View.GONE); return; }
        boolean connected = false;
        int bars = 0;
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            if (cm != null) {
                for (Network network : cm.getAllNetworks()) {
                    NetworkCapabilities caps = cm.getNetworkCapabilities(network);
                    if (caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                        connected = true;
                        if (Build.VERSION.SDK_INT >= 29 && caps.getTransportInfo() instanceof WifiInfo) {
                            int rssi = ((WifiInfo)caps.getTransportInfo()).getRssi();
                            if (rssi > -127 && rssi <= 0)
                                bars = Math.max(bars, Math.max(1, Math.min(4, WifiManager.calculateSignalLevel(rssi, 5))));
                        }
                    }
                }
            }
            WifiManager wmWifi = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
            if (wmWifi != null && wmWifi.isWifiEnabled()) {
                WifiInfo wifi = wmWifi.getConnectionInfo();
                if (wifi != null) {
                    int rssi = wifi.getRssi();
                    if (rssi > -127 && rssi <= 0) {
                        connected = true;
                        bars = Math.max(bars, Math.max(1, Math.min(4, WifiManager.calculateSignalLevel(rssi, 5))));
                    }
                }
            }
        } catch (Exception ignored) { }
        wifiBars.setVisibility(connected ? View.VISIBLE : View.GONE);
        wifiBars.setLevel(bars);
    }

    private void updateCellular() {
        if (!show("show_cell", true)) {
            cellBars.setVisibility(View.GONE); networkType.setVisibility(View.GONE); return;
        }
        boolean airplane = Settings.Global.getInt(getContentResolver(),
            Settings.Global.AIRPLANE_MODE_ON, 0) == 1;
        int bars = 0;
        String type = "";
        boolean hasSim = false;
        try {
            TelephonyManager tm = (TelephonyManager)getSystemService(TELEPHONY_SERVICE);
            if (tm != null) {
                hasSim = tm.getSimState() == TelephonyManager.SIM_STATE_READY;
                if (hasSim && !airplane) {
                    SignalStrength signal = tm.getSignalStrength();
                    if (signal != null) bars = Math.max(0, Math.min(4, signal.getLevel()));
                    try {
                        type = cellularName(tm.getDataNetworkType());
                    } catch (SecurityException ignored) { type = ""; }
                    if (overrideNetworkType == TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_NR_NSA
                        || overrideNetworkType == TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_NR_ADVANCED)
                        type = "5G";
                }
            }
        } catch (Exception ignored) { }
        boolean visible = hasSim && !airplane;
        cellBars.setVisibility(visible ? View.VISIBLE : View.GONE);
        cellBars.setLevel(bars);
        if (!TextUtils.equals(networkType.getText(), type)) networkType.setText(type);
        networkType.setVisibility(visible && !type.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private String cellularName(int t) {
        switch (t) {
            case TelephonyManager.NETWORK_TYPE_NR: return "5G";
            case TelephonyManager.NETWORK_TYPE_LTE: return "4G";
            case TelephonyManager.NETWORK_TYPE_HSPA:
            case TelephonyManager.NETWORK_TYPE_HSPAP:
            case TelephonyManager.NETWORK_TYPE_HSDPA:
            case TelephonyManager.NETWORK_TYPE_HSUPA:
            case TelephonyManager.NETWORK_TYPE_UMTS:
            case TelephonyManager.NETWORK_TYPE_EVDO_0:
            case TelephonyManager.NETWORK_TYPE_EVDO_A:
            case TelephonyManager.NETWORK_TYPE_EVDO_B: return "3G";
            case TelephonyManager.NETWORK_TYPE_EDGE:
            case TelephonyManager.NETWORK_TYPE_GPRS:
            case TelephonyManager.NETWORK_TYPE_GSM:
            case TelephonyManager.NETWORK_TYPE_CDMA:
            case TelephonyManager.NETWORK_TYPE_1xRTT: return "2G";
            default: return "";
        }
    }

    /** 5G NSA is often reported as LTE by getDataNetworkType; use the public override callback. */
    private void registerMobileTypeCallback() {
        if (Build.VERSION.SDK_INT < 31 || mobileCallback != null) return;
        try {
            telephonyManager = (TelephonyManager)getSystemService(TELEPHONY_SERVICE);
            if (telephonyManager == null) return;
            mobileCallback = new DisplayCallback();
            telephonyManager.registerTelephonyCallback(getMainExecutor(), mobileCallback);
        } catch (Exception e) { mobileCallback = null; }
    }
    private final class DisplayCallback extends TelephonyCallback
        implements TelephonyCallback.DisplayInfoListener {
        @Override public void onDisplayInfoChanged(TelephonyDisplayInfo info) {
            overrideNetworkType = info.getOverrideNetworkType();
            if (overlay != null && cellBars != null) { updateCellular(); if (stage2Enabled) applyColors(); }
        }
    }

    private void updateBluetooth() {
        if (!show("show_bluetooth", true)) { bluetoothIcon.setVisibility(View.GONE); return; }
        boolean on = false;
        try {
            BluetoothManager bm = (BluetoothManager)getSystemService(BLUETOOTH_SERVICE);
            BluetoothAdapter adapter = bm == null ? null : bm.getAdapter();
            on = adapter != null && adapter.isEnabled();
        } catch (SecurityException e) {
            on = Settings.Global.getInt(getContentResolver(), "bluetooth_on", 0) == 1;
        } catch (Exception ignored) {}
        bluetoothIcon.setVisibility(on ? View.VISIBLE : View.GONE);
    }
    private void updateAlarm() {
        if (!show("show_alarm", true)) { alarmIcon.setVisibility(View.GONE); return; }
        boolean on = false;
        try {
            AlarmManager manager = (AlarmManager)getSystemService(ALARM_SERVICE);
            on = manager != null && manager.getNextAlarmClock() != null;
        } catch (Exception ignored) {}
        alarmIcon.setVisibility(on ? View.VISIBLE : View.GONE);
    }
    private void updateSoundAndAirplane() {
        boolean airplane = Settings.Global.getInt(getContentResolver(),
            Settings.Global.AIRPLANE_MODE_ON, 0) == 1;
        airplaneIcon.setVisibility(airplane && show("show_airplane", true) ? View.VISIBLE : View.GONE);
        if (!show("show_sound", true)) { soundIcon.setVisibility(View.GONE); return; }
        try {
            AudioManager audio = (AudioManager)getSystemService(AUDIO_SERVICE);
            int mode = audio == null ? AudioManager.RINGER_MODE_NORMAL : audio.getRingerMode();
            if (mode == AudioManager.RINGER_MODE_VIBRATE) {
                soundIcon.setShape(SymbolIcon.VIBRATE);
                soundIcon.setColor(resolve(15, 3));
                soundIcon.setVisibility(View.VISIBLE);
            } else if (mode == AudioManager.RINGER_MODE_SILENT) {
                soundIcon.setShape(SymbolIcon.MUTE);
                soundIcon.setColor(resolve(16, 4));
                soundIcon.setVisibility(View.VISIBLE);
            } else soundIcon.setVisibility(View.GONE);
        } catch (Exception ignored) { soundIcon.setVisibility(View.GONE); }
    }
    private void updateDnd() {
        if (!show("show_dnd", true)) { dndIcon.setVisibility(View.GONE); return; }
        boolean on = false;
        try {
            NotificationManager manager = (NotificationManager)getSystemService(NOTIFICATION_SERVICE);
            int f = manager == null ? NotificationManager.INTERRUPTION_FILTER_ALL
                : manager.getCurrentInterruptionFilter();
            on = f != NotificationManager.INTERRUPTION_FILTER_ALL
                && f != NotificationManager.INTERRUPTION_FILTER_UNKNOWN;
        } catch (Exception ignored) {}
        dndIcon.setVisibility(on ? View.VISIBLE : View.GONE);
    }
    private void updateNfcAndVpn() {
        boolean nfcOn = false;
        if (show("show_nfc", false)) {
            try {
                NfcAdapter nfc = NfcAdapter.getDefaultAdapter(this);
                nfcOn = nfc != null && nfc.isEnabled();
            } catch (Exception ignored) {}
        }
        nfcIcon.setVisibility(nfcOn ? View.VISIBLE : View.GONE);
        boolean vpn = false;
        if (show("show_vpn", true)) {
            try {
                ConnectivityManager cm = (ConnectivityManager)getSystemService(CONNECTIVITY_SERVICE);
                if (cm != null) {
                    for (Network network : cm.getAllNetworks()) {
                        NetworkCapabilities caps = cm.getNetworkCapabilities(network);
                        if (caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) {
                            vpn = true; break;
                        }
                    }
                }
            } catch (Exception ignored) {}
        }
        vpnIcon.setVisibility(vpn ? View.VISIBLE : View.GONE);
    }

    private boolean isRainbowActive() {
        if (stage2Enabled) { refreshColorCache(); return cachedRainbowActive||gradientAnimation(); }
        if(gradientAnimation())return true;
        if (show("rainbow_enabled", false) || show("rainbow_bg", false)) return true;
        for (String key : StatusBarSettingsActivity.COLOR_KEYS)
            if (show("rainbow_item_" + key, false)) return true;
        return false;
    }
    private int rainbowColor(int slot) {
        if (stage2Enabled) refreshColorCache();
        long cycle = stage2Enabled ? cachedCycle : opt("rainbow_period", 7, 2, 30) * 1000L;
        double position = ((System.currentTimeMillis() % cycle) / (double)cycle * 7.0 + slot * 0.72) % 7.0;
        int i = (int)Math.floor(position);
        double amount = position - i;
        int a = stage2Enabled ? cachedPalette[i] : NeonRainbow.statusColor(prefs,i,StatusBarSettingsActivity.SEVEN_COLORS[i]);
        int j = (i + 1) % 7;
        int b = stage2Enabled ? cachedPalette[j] : NeonRainbow.statusColor(prefs,j,StatusBarSettingsActivity.SEVEN_COLORS[j]);
        return Color.rgb((int)(Color.red(a) + (Color.red(b) - Color.red(a)) * amount),
            (int)(Color.green(a) + (Color.green(b) - Color.green(a)) * amount),
            (int)(Color.blue(a) + (Color.blue(b) - Color.blue(a)) * amount));
    }
    private int resolve(int index, int slot) {
        if (stage2Enabled) {
            refreshColorCache();
            return (cachedGlobalRainbow || cachedItemRainbow[index]) ? rainbowColor(slot) : cachedFixed[index];
        }
        return (show("rainbow_enabled", false)
            || show("rainbow_item_" + StatusBarSettingsActivity.COLOR_KEYS[index], false))
            ? rainbowColor(slot) : savedColor(index);
    }
    private void applyColors() { applyColors(false); }
    private void applyColors(boolean animationOnly) {
        if (overlay == null || overlayBackground == null) return;
        if (stage2Enabled) refreshColorCache();
        else if(colorsDirty||statusGradient==null){updateGradients();colorsDirty=false;}
        int opacity = stage2Enabled ? cachedOpacity : opt("background_opacity", 76, 0, 100);
        boolean bgRainbow = stage2Enabled ? (cachedBackgroundRainbow || cachedItemRainbow[0])
            : (show("rainbow_bg", false) || show("rainbow_item_" + StatusBarSettingsActivity.COLOR_KEYS[0], false));
        int bg = bgRainbow ? rainbowColor(4) : savedColor(0);
        int alpha = Math.round(opacity * 255f / 100);
        int background = (alpha << 24) | (bg & 0xFFFFFF);
        if (background != lastBackgroundColor) {
            lastBackgroundColor = background;
            overlayBackground.setColor(background);
        }
        if (shouldColor(hourMinute, animationOnly)) gradientText(hourMinute, resolve(1, 0), 0);
        if (shouldColor(secondsView, animationOnly)) gradientText(secondsView, resolve(2, 1), 1);
        if (shouldColor(dateView, animationOnly)) gradientText(dateView, resolve(3, 2), 2);
        if (shouldColor(weekdayView, animationOnly)) gradientText(weekdayView, resolve(9, 3), 3);
        if (shouldColor(wifiBars, animationOnly)) {wifiBars.setColor(resolve(4, 4));wifiBars.setGradient(statusGradient,4*.10f);}
        if (shouldColor(cellBars, animationOnly)) {cellBars.setColor(resolve(5, 5));cellBars.setGradient(statusGradient,5*.10f);}
        if (shouldColor(networkType, animationOnly)) gradientText(networkType, resolve(6, 6), 6);
        if (shouldColor(batteryIcon, animationOnly)) {
            // The battery follows rainbow only when explicitly opted in.
            boolean follow = stage2Enabled ? cachedBatteryFollow : show("battery_follow_rainbow", false);
            batteryIcon.setFollowRainbow(follow);
            batteryIcon.setColor(follow ? resolve(7, 7) : savedColor(7));
            batteryIcon.setNumberColor(follow ? resolve(10, 8) : savedColor(10));
            batteryIcon.setNumberGradient(batteryNumberGradient);
            batteryIcon.setFillColor(follow ? resolve(11, 9) : savedColor(11));
        }
        if (shouldColor(airplaneIcon, animationOnly)) {airplaneIcon.setColor(resolve(12, 0));airplaneIcon.setGradient(statusGradient,0*.10f);}
        if (shouldColor(alarmIcon, animationOnly)) {alarmIcon.setColor(resolve(13, 1));alarmIcon.setGradient(statusGradient,1*.10f);}
        if (shouldColor(bluetoothIcon, animationOnly)) {bluetoothIcon.setColor(resolve(14, 2));bluetoothIcon.setGradient(statusGradient,2*.10f);}
        if (shouldColor(soundIcon, animationOnly)) {soundIcon.setColor(soundIcon.isShape(SymbolIcon.MUTE)
            ? resolve(16, 4) : resolve(15, 3));soundIcon.setGradient(statusGradient, .3f);}
        // TEST41: NFC and cellular signal keep separate saved colors and rainbow toggles.
        // Their former shared slot 5 made both rainbow colors identical at every instant.
        // Slot 10 offsets NFC by ~half a seven-color cycle, without changing other icons.
        if (shouldColor(nfcIcon, animationOnly)) {nfcIcon.setColor(resolve(17, 10));nfcIcon.setGradient(statusGradient,10*.10f);}
        if (shouldColor(vpnIcon, animationOnly)) {vpnIcon.setColor(resolve(18, 6));vpnIcon.setGradient(statusGradient,6*.10f);}
        if (shouldColor(dndIcon, animationOnly)) {dndIcon.setColor(resolve(19, 7));dndIcon.setGradient(statusGradient,7*.10f);}
        colorNavigationOverlay();
    }

    private void colorNavigationOverlay() {
        if (navigationOverlay != null) {
            applyNavigationColors(navigationOverlay);
        }
    }

    private void configureNavigationView(NavigationColorView view) {
        if (navigationSide != 0) configureSideNavigationView(view);
        else configureNavigationView(view,navigationOverlayInner);
    }
    private void configureNavigationView(NavigationColorView view, boolean inner) {
        String prefix = inner ? "navigation_inner_" : "navigation_";
        view.configure(opt(prefix+"icon_size", 20, 14, 28),
            opt(prefix+"spread", 29, 20, 36),
            opt(prefix+"vertical", 10, 0, 20)-10,
            show(prefix+"reverse", false));
        view.configureOffsets(
            opt(prefix+"recent_x", 12, 0, 24)-12,
            opt(prefix+"recent_y", 12, 0, 24)-12,
            opt(prefix+"home_x", 12, 0, 24)-12,
            opt(prefix+"home_y", 12, 0, 24)-12,
            opt(prefix+"back_x", 12, 0, 24)-12,
            opt(prefix+"back_y", 12, 0, 24)-12);
        String[] keys = {"recent","home","back"};
        String[] fields = {"x","y","width","height","stroke"};
        int[][] fine = new int[3][5];
        for (int i=0;i<3;i++) for (int j=0;j<5;j++) {
            int limit = j == 4 ? 8 : 16;
            fine[i][j] = opt(prefix+"fine_"+keys[i]+"_"+fields[j],0,-limit,limit);
        }
        view.configureFine(fine,opt(prefix+"fine_home_corner",0,-12,12));
        view.configureHomeCoverage(opt(prefix+"home_coverage",2,0,6));
        view.configureRecentFine(opt(prefix+"recent_gap_adjust",0,-8,8),
            opt(prefix+"recent_coverage",1,0,6));
    }

    private void applyNavigationColors(NavigationColorView view) {
        if(navGradient==null)updateGradients();
        view.setGradient(navGradient,show("navigation_individual_colors",true));
        int recent = resolve(1, 0);
        if (show("navigation_individual_colors", true)) {
            // Same palette and cycle; separate phases approximately a third apart.
            view.setColors(recent, resolve(1, 3), resolve(1, 6));
        } else {
            view.setColors(recent, recent, recent);
        }
    }

    private void removeNavigationOverlay() {
        resetShadeNav();
        pixelCurrentKey = null;
        pixelVerifiedCacheKey=null;
        pixelLastRestoreTrace=null;
        outerRestoredView=null; outerRestoredKey=null;
        pixelPendingKey=null; pixelPendingView=null;
        if (pixelBusy) { pixelSerial++; pixelBusy=false; }
        if (navigationOverlay != null) {
            try { wm.removeViewImmediate(navigationOverlay); } catch (RuntimeException ignored) {}
            navigationOverlay = null;
        }
        navigationWidth = navigationHeight = navigationY = navigationDensityDpi = 0;
        navigationOverlayInner = false;
        navigationSide = navigationSideOriginX = navigationSideOriginY = 0;
    }

    // Only query SystemUI navigation nodes; never read labels, text, screenshots or other apps.
    private android.graphics.Rect[] readInnerNavigationBounds(Rect screen, int bottom) {
        Rect area = new Rect(screen.left,screen.bottom-bottom,screen.right,screen.bottom);
        Rect[] found = new Rect[3];
        try {
            for (android.view.accessibility.AccessibilityWindowInfo window : getWindows()) {
                if (window.getType() != android.view.accessibility.AccessibilityWindowInfo.TYPE_SYSTEM) continue;
                Rect wr = new Rect(); window.getBoundsInScreen(wr);
                if (!Rect.intersects(wr,area) || wr.height()>bottom*2) continue;
                android.view.accessibility.AccessibilityNodeInfo root=window.getRoot();
                if(root==null) continue;
                try { findNativeButtons(root,area,found,new int[]{0}); }
                finally { root.recycle(); }
            }
        } catch(RuntimeException ignored) { return null; }
        for(Rect r:found) if(r==null) return null;
        for(int i=0;i<3;i++) for(int j=i+1;j<3;j++) if(Rect.intersects(found[i],found[j])) return null;
        return found;
    }
    // TEST115: classify underlying layout separately from notification shade.
    // Use only window metadata and root package; never inspect app text or pixels.
    private String innerNavigationScene(Rect screen) {
        if (lastInnerSceneWidth != screen.width() || lastInnerSceneHeight != screen.height()) {
            boolean sameInner=Math.min(lastInnerSceneWidth,lastInnerSceneHeight)>=dp(600)
                && Math.min(screen.width(),screen.height())>=dp(600);
            if(!sameInner)innerRotationBaseScene=null;
            else if(lastInnerBaseScene!=null)innerRotationBaseScene=lastInnerBaseScene;
            lastInnerBaseScene = null;
            pendingInnerWakeScene = null;
            pendingInnerWakeAt = 0L;
            lastInnerSceneWidth = screen.width();
            lastInnerSceneHeight = screen.height();
        }
        try {
            int launcherLayer = Integer.MIN_VALUE;
            int appLayer = Integer.MIN_VALUE;
            String appIdentity = "";
            int shadeLayer = Integer.MIN_VALUE;
            boolean settingsSmall = false;
            boolean settingsActive = false;
            boolean floatingApp = false;
            boolean activeLauncher = false;
            boolean shadeFocused = false;
            int appCount = 0;
            boolean otherAppWindow=false;
            for (android.view.accessibility.AccessibilityWindowInfo window : getWindows()) {
                int type = window.getType();
                if (type != android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION
                        && type != android.view.accessibility.AccessibilityWindowInfo.TYPE_SYSTEM) continue;
                Rect r = new Rect(); window.getBoundsInScreen(r);
                if (!Rect.intersects(r, screen)) continue;
                boolean active = window.isActive() || window.isFocused();
                boolean large = r.width() >= screen.width() * .85f
                        && r.height() >= screen.height() * .80f;
                boolean substantial = r.width() >= screen.width() * .30f
                        && r.height() >= screen.height() * .30f
                        && (long)r.width()*r.height() >= (long)screen.width()*screen.height()*.20;
                android.view.accessibility.AccessibilityNodeInfo root = window.getRoot();
                String pkg = "";
                if (root != null) {
                    try {
                        CharSequence name = root.getPackageName();
                        pkg = name == null ? "" : name.toString();
                    } finally { root.recycle(); }
                }
                boolean systemUI = "com.android.systemui".equals(pkg);
                // Samsung may expose the shade as an application window or a
                // system window. Active top panels with a temporarily null root
                // also count; narrow status/nav bars are excluded by geometry.
                if (systemUI || type == android.view.accessibility.AccessibilityWindowInfo.TYPE_SYSTEM) {
                    boolean topPanel = r.top <= screen.top + dp(96)
                        && r.width() >= screen.width() * .30f
                        && r.height() >= dp(96);
                    if (topPanel && (systemUI || (pkg.isEmpty() && active))) {
                        if (active || large || r.height() >= screen.height()*.25f) {
                            shadeLayer = Math.max(shadeLayer, window.getLayer());
                            shadeFocused |= active;
                        }
                    }
                    continue;
                }
                if (getPackageName().equals(pkg) && !large) {
                    settingsSmall = true;
                    settingsActive |= active;
                    continue;
                }
                if ("com.sec.android.app.launcher".equals(pkg)) {
                    if (substantial || active) launcherLayer = Math.max(launcherLayer, window.getLayer());
                    activeLauncher |= active;
                } else if (!pkg.isEmpty()) {
                    // TEST118: a freeform popup over Home does not own the taskbar.
                    // Side-by-side/top-bottom split panes span a screen axis or
                    // reach the bottom taskbar, so they still count as real apps.
                    // TEST153: a portrait freeform window may span almost the entire
                    // width. A window inset at both vertical edges is not a split pane.
                    boolean floating = r.height() < screen.height()*.85f
                        && r.bottom < screen.bottom - dp(72)
                        && (r.width() < screen.width()*.90f
                            || r.top > screen.top + dp(48));
                    if (floating) { floatingApp = true; continue; }
                    if (substantial || active) {
                        if (window.getLayer() >= appLayer) appIdentity = pkg;
                        appLayer = Math.max(appLayer, window.getLayer());
                        appCount++;
                        if(!LINE_PACKAGE.equals(pkg))otherAppWindow=true;
                    }
                }
            }
            innerPopupPresent = settingsSmall || floatingApp;
            int baseLayer = Math.max(launcherLayer, appLayer);
            String base = null;
            if (settingsSmall && settingsActive && !show("navigation_inner_popup_preview", true))
                base = "一般APP（預覽關閉）";
            else if (appLayer != Integer.MIN_VALUE && appLayer >= launcherLayer)
                base = appCount > 1 && !(LINE_PACKAGE.equals(appIdentity)&&!otherAppWindow) ? "分割／多視窗APP" : "一般APP";
            else if (launcherLayer != Integer.MIN_VALUE || activeLauncher)
                base = (settingsSmall || floatingApp) ? "主畫面浮窗預覽" : "三星主畫面";

            // The shade is not a new app layout. Keep the last confirmed base
            // because Samsung may temporarily drop or reorder underlying windows.
            if (shadeLayer != Integer.MIN_VALUE && (shadeFocused || shadeLayer >= baseLayer)) {
                String retained = lastInnerBaseScene != null ? lastInnerBaseScene : (base!=null?base:innerRotationBaseScene);
                return "通知面板／" + (retained != null ? retained : "背景未確認");
            }
            if (base != null) {
                boolean oldLauncher = lastInnerBaseScene != null &&
                    (lastInnerBaseScene.endsWith("三星主畫面") || lastInnerBaseScene.endsWith("主畫面浮窗預覽"));
                boolean newLauncher = base.endsWith("三星主畫面") || base.endsWith("主畫面浮窗預覽");
                long now = android.os.SystemClock.elapsedRealtime();
                if (wakeChecksPending && navigationWakeAt >= 0 && now-navigationWakeAt < 2000L
                        && lastInnerBaseScene != null && oldLauncher != newLauncher) {
                    if (!base.equals(pendingInnerWakeScene)) {
                        pendingInnerWakeScene = base;
                        pendingInnerWakeAt = now;
                        return "過渡／" + lastInnerBaseScene;
                    }
                    if (now-pendingInnerWakeAt < 150L)
                        return "過渡／" + lastInnerBaseScene;
                }
                pendingInnerWakeScene = null;
                pendingInnerWakeAt = 0L;
                lastInnerBaseScene = base;
                innerRotationBaseScene=null;
                lastInnerAppIdentity = newLauncher ? "" : appIdentity;
                return base;
            }
            return lastInnerBaseScene != null ? "過渡／" + lastInnerBaseScene : "背景未確認";
        } catch (RuntimeException ignored) {
            return lastInnerBaseScene != null ? "過渡／" + lastInnerBaseScene : "背景未確認";
        }
    }


    // TEST120: explicitly opted-in visual calibration, no image persistence or network.
    // Capture is limited to stable manual inner-display scenes. The Android API supplies
    // a transient full-display buffer; only three small navigation glyph neighborhoods
    // are extracted. Uncertain matches never change the user's stored settings.
    private String pixelCacheKey(String scene, Rect bounds) {
        if (scene==null || !show("navigation_inner_pixel_align",false)
                || !show("navigation_inner_manual",false)) return null;
        boolean home=scene.endsWith("三星主畫面") || scene.endsWith("主畫面浮窗預覽");
        boolean app=scene.endsWith("一般APP") || scene.endsWith("分割／多視窗APP");
        if (!home && (!app || !show("navigation_inner_pixel_apps",false)
                || lastInnerAppIdentity.isEmpty())) return null;
        // Keep split-screen and normal-app layouts separate, and never reuse
        // another app's measurement or a measurement from a different display.
        String profile=home ? "home" : (scene.endsWith("分割／多視窗APP") ? "split:" : "app:")+lastInnerAppIdentity;
        return bounds.toShortString()+":"+getResources().getDisplayMetrics().densityDpi
            +":"+navigationHeight+":"+profile+(lineScene()?":rotation"+wm.getDefaultDisplay().getRotation():"");
    }

    private void rememberPixelCorrection(String key,int[] match) {
        if (key==null) return;
        pixelCorrectionCache.remove(key);
        pixelCorrectionCache.put(key,match.length==9?match.clone():new int[]{match[0],match[1]});
        while (pixelCorrectionCache.size()>24) {
            String oldest=pixelCorrectionCache.keySet().iterator().next();
            pixelCorrectionCache.remove(oldest);
            outerVerifiedWake.remove(oldest);
            outerVisibleAttemptWake.remove(oldest);
        }
    }

    private boolean restorePixelCorrection(NavigationColorView v,String scene,Rect bounds) {
        String key=pixelCacheKey(scene,bounds);
        int[] cached=key==null ? null : pixelCorrectionCache.get(key);
        if (cached==null) return false;
        if(cached.length==9)v.setIndependentPixelCorrection(cached);else v.setPixelCorrection(cached[0],cached[1]);
        pixelVerifiedCacheKey=key;
        String trace=navigationWakeSequence+":"+key;
        if (!trace.equals(pixelLastRestoreTrace)) {
            pixelLastRestoreTrace=trace;
            pixelNavigationReport=cached.length==9?"TEST297 恢復各鍵已驗證座標（非本次實測）｜"+java.util.Arrays.toString(cached):"恢復已驗證座標（非本次重新辨識）｜水平 "+cached[0]
                +" px｜上下 "+cached[1]+" px";
            traceNavigation("#"+navigationWakeSequence+" 浮窗／分割座標恢復｜"+pixelNavigationReport);
        }
        return true;
    }

    // TEST126: when a popup stays open while the underlying app changes,
    // exact app cache may be absent. Use only agreeing measured corrections
    // from the identical inner-display geometry and app layout class.
    // Never mix Home, split, outer display or different manual settings.
    private boolean restoreInnerPopupProfile(NavigationColorView v,String scene,Rect bounds) {
        String key=pixelCacheKey(scene,bounds);
        if (key==null) return false;
        if (restorePixelCorrection(v,scene,bounds)) return true;
        if(lineScene()){v.setPixelCorrection(0,0);return false;} // never borrow another app for LINE
        boolean split="分割／多視窗APP".equals(scene);
        if (!split && !"一般APP".equals(scene)) return false;
        String prefix=bounds.toShortString()+":"+getResources().getDisplayMetrics().densityDpi
            +":"+navigationHeight+":"+(split ? "split:" : "app:");
        int minX=Integer.MAX_VALUE,minY=Integer.MAX_VALUE,maxX=Integer.MIN_VALUE,maxY=Integer.MIN_VALUE;
        long sumX=0,sumY=0;
        int count=0;
        for (java.util.Map.Entry<String,int[]> item : pixelCorrectionCache.entrySet()) {
            if (!item.getKey().startsWith(prefix)) continue;
            int[] p=item.getValue();if(p.length!=2)continue;
            minX=Math.min(minX,p[0]); maxX=Math.max(maxX,p[0]);
            minY=Math.min(minY,p[1]); maxY=Math.max(maxY,p[1]);
            sumX+=p[0]; sumY+=p[1]; count++;
        }
        if (count==0 || maxX-minX>4 || maxY-minY>4) {
            v.setPixelCorrection(0,0);
            String trace=navigationWakeSequence+":"+key+":missing:"+count;
            if (!trace.equals(innerPopupFallbackTrace)) {
                innerPopupFallbackTrace=trace;
                pixelNavigationReport="內屏浮窗｜同版面紀錄不足或不一致，保留手動位置";
                traceNavigation("#"+navigationWakeSequence+" "+pixelNavigationReport);
            }
            return false;
        }
        int x=Math.round((float)sumX/count),y=Math.round((float)sumY/count);
        v.setPixelCorrection(x,y);
        // This is a reference estimate, not a verified measurement for this app.
        // Do not store it as an exact app result or alter manual settings.
        pixelVerifiedCacheKey=null;
        String trace=navigationWakeSequence+":"+key+":reference:"+x+":"+y+":"+count;
        if (!trace.equals(innerPopupFallbackTrace)) {
            innerPopupFallbackTrace=trace;
            pixelNavigationReport="內屏浮窗｜同版面參考定位（非本APP實測）｜水平 "+x
                +" px｜上下 "+y+" px｜參考 "+count+" 組";
            traceNavigation("#"+navigationWakeSequence+" "+pixelNavigationReport);
        }
        return true;
    }

    private String pixelSceneKey(String scene, Rect bounds) {
        if (Build.VERSION.SDK_INT < 30 || !show("navigation_inner_pixel_align",false)
                || !show("navigation_inner_manual",false) || scene==null || innerPopupPresent) return null;
        boolean home = "三星主畫面".equals(scene);
        boolean app = "一般APP".equals(scene) || "分割／多視窗APP".equals(scene);
        if (!home && (!app || !show("navigation_inner_pixel_apps",false)
                || lastInnerAppIdentity.isEmpty())) return null;
        // TEST122: the full-screen settings activity uses the same opt-in app
        // alignment as other apps. Floating settings, keyboard, locked screen
        // and notification shade remain excluded by the existing checks.
        return navigationWakeSequence + ":" + bounds.width() + "x" + bounds.height()
            + ":" + (home ? "home" : (lineScene()&&"分割／多視窗APP".equals(scene)?"split:":"app:")+lastInnerAppIdentity) + ":visit"+pixelVisitGeneration+(lineScene()?":rotation"+wm.getDefaultDisplay().getRotation():"");
    }

    // TEST130: on the cover display Samsung can report navigationBars invisible
    // after folding even while all three native buttons remain visible.
    // Use fresh SystemUI button nodes only as visibility evidence, NOT glyph centers.
    // Never bypass the existing lock, keyboard, scene, screenshot consent or mode guards.
    private boolean outerNativeVisible(android.view.WindowMetrics metrics) {
        Rect screen=metrics.getBounds();
        android.view.WindowInsets insets=metrics.getWindowInsets();
        int nav=android.view.WindowInsets.Type.navigationBars();
        int tapType=android.view.WindowInsets.Type.tappableElement();
        int bottom=insets.getInsetsIgnoringVisibility(nav).bottom;
        int liveTap=insets.getInsets(tapType).bottom;
        if (screen.width()>=dp(600) || screen.width()>=screen.height()
                || bottom<dp(24) || bottom>dp(80)
                || insets.getInsetsIgnoringVisibility(tapType).bottom<dp(16)
                || insets.isVisible(android.view.WindowInsets.Type.ime())) return false;
        android.view.WindowInsets actual=overlay==null?null:overlay.getRootWindowInsets();
        if (actual!=null && actual.isVisible(android.view.WindowInsets.Type.ime())) return false;
        int mode=-1;
        try { mode=Settings.Secure.getInt(getContentResolver(),"navigation_mode",-1); }
        catch(RuntimeException ignored) {}
        if (mode!=0 && !(mode==-1 && navigationKnownThreeButton)) return false;
        if (insets.isVisible(nav)) return true;
        if (mode!=0 || !show("navigation_fold_compat",true) || liveTap<dp(16)) return false;
        Rect[] buttons=readInnerNavigationBounds(screen,bottom);
        if (buttons==null) return false;
        for (Rect button:buttons) {
            if (button.height()<dp(16) || button.width()<dp(16)
                    || Math.abs(button.exactCenterY()-(screen.bottom-bottom/2f))>bottom*.25f)
                return false;
        }
        if (Math.abs(buttons[0].exactCenterX()-buttons[1].exactCenterX())<dp(32)
                || Math.abs(buttons[2].exactCenterX()-buttons[1].exactCenterX())<dp(32)) return false;
        return true;
    }

    private boolean pixelStillValid(NavigationColorView v,String key,Rect original) {
        if (Build.VERSION.SDK_INT < 30 || !connected || navigationOverlay!=v
                || (navigationOverlayInner == key.startsWith("outer:")) || !v.isLaidOut() || !isScreenInteractive()
                || !key.equals(pixelCurrentKey) || !show("navigation_color_enabled",false)) return false;
        android.app.KeyguardManager kg=(android.app.KeyguardManager)getSystemService(KEYGUARD_SERVICE);
        if (kg==null || kg.isKeyguardLocked()) return false;
        try {
            android.view.WindowMetrics m=wm.getCurrentWindowMetrics();
            Rect current=m.getBounds();
            if (!original.equals(current) || m.getWindowInsets().isVisible(android.view.WindowInsets.Type.ime())) return false;
            if (key.startsWith("outer:")) {
                if (!outerNativeVisible(m)) return false;
                return key.equals(outerPixelSceneKey(innerNavigationScene(current),current));
            }
            return key.equals(pixelSceneKey(innerNavigationScene(current),current));
        } catch (RuntimeException e) { return false; }
    }

    private void queuePixelAlignment(NavigationColorView v,String scene,Rect bounds) {
        if (!show("navigation_inner_pixel_align",false)) {
            v.setLinePending353(false);
            pixelCurrentKey=null;
            v.setPixelCorrection(0,0);
            pixelNavigationReport="原廠圖案像素對位未啟用";
            return;
        }
        // Track real base-scene switches even when app screenshots are disabled.
        // Do not invalidate the base visit simply because the shade is open.
        String visit=null;
        if ("三星主畫面".equals(scene) || "主畫面浮窗預覽".equals(scene))
            visit="home";
        else if ("一般APP".equals(scene) || "分割／多視窗APP".equals(scene)
                || "一般APP（預覽關閉）".equals(scene))
            visit=("分割／多視窗APP".equals(scene) ? "split:" : "app:")+lastInnerAppIdentity;
        if (visit!=null && !visit.equals(pixelVisitIdentity)) {
            pixelVisitIdentity=visit;
            lineFreshKey353="";lineFresh353=new int[9];lineVerifiedBase355=null;lineEntryRecovery353=0;
            if(linePortrait294(bounds))scheduleLineEntry353(true);
            else{lineEntryEpoch353++;lineEntryScheduled353=-10000L;}
            pixelVerifiedCacheKey=null; pixelLastRestoreTrace=null; innerPopupFallbackTrace=null;
            pixelVisitGeneration++;
            pixelAttemptKey=null; pixelAttemptView=null;
            pixelAttemptCount=0; pixelRetryNeeded=false;
            pixelPendingKey=null; pixelPendingView=null;
            if(!lineScene()||!restorePixelCorrection(v,scene,bounds))v.setPixelCorrection(0,0);
        }
        String key=pixelSceneKey(scene,bounds);
        pixelCurrentKey=key;
        if (key==null) {
            v.setLinePending353(false);
            // TEST123: a locked/unlocked freeform window recreates the overlay
            // but screenshot sampling is intentionally excluded here. Restore
            // the last verified correction for the same base layout instead.
            // No screenshot is taken in a floating window or shade.
            if (innerPopupPresent && scene!=null && !scene.startsWith("通知面板")) {
                if (scene.startsWith("過渡") && restorePixelCorrection(v,scene,bounds)) return;
                if (!scene.startsWith("過渡") && restoreInnerPopupProfile(v,scene,bounds)) return;
            }
            // When the shade remains open across inner rotation, reuse only a
            // verified correction for this exact geometry and underlying profile.
            if(scene!=null&&scene.startsWith("通知面板／")
                    && restorePixelCorrection(v,scene,bounds)) return;
            // Retain a successful underlying correction while the shade/popup is open.
            // Never initiate a screenshot in these transient scenes.
            if (scene==null || (visit!=null && (visit.startsWith("app:") || visit.startsWith("split:"))
                    && !show("navigation_inner_pixel_apps",false))) {
                v.setPixelCorrection(0,0);
                if (visit!=null) pixelNavigationReport="一般APP像素對位未啟用，使用原有手動設定";
            }
            return;
        }
        boolean sameAttempt=v==pixelAttemptView && key.equals(pixelAttemptKey);
        final boolean linePortrait=linePortrait294(bounds);
        if(linePortrait){
            String freshKey=key+"|"+pixelCacheKey(scene,bounds);
            if(!freshKey.equals(lineFreshKey353)){
                lineFreshKey353=freshKey;lineFresh353=new int[9];lineVerifiedBase355=null;lineEntryRecovery353=0;
                lineEntryAt354=android.os.SystemClock.elapsedRealtime();lineFirstVisible354=-1;
                linePriorMatch294=null;linePriorContrast357=null;lineRestoredNeedsCheck357=false;
            }
            if(lineFresh353[8]==7){
                if(v.isLaidOut()&&!lineBaseSame355(lineVerifiedBase355,v.baseCentersOnScreen())){
                    lineFresh353=new int[9];lineVerifiedBase355=null;linePriorMatch294=null;linePriorContrast357=null;lineRestoredNeedsCheck357=false;
                    pixelAttemptKey=null;pixelAttemptView=null;pixelAttemptCount=0;pixelRetryNeeded=false;
                    sameAttempt=false;
                }else v.setIndependentPixelCorrection(lineFresh353);
            }
            if(lineFresh353[8]!=7&&restoreLineProfile356(v,key,scene,bounds)){
                // Restore this exact portrait profile provisionally, then
                // schedule a new live sample on the recreated view.
                // Matching our overlay geometry is not proof of native position.
                lineRestoredNeedsCheck357=true;linePriorContrast357=null;
                lineRotationVerify357++;
                sameAttempt=false;
                pixelAttemptView=null;pixelAttemptKey=null;pixelAttemptCount=0;
                pixelRetryNeeded=true;linePriorMatch294=null;
                pixelPendingView=null;pixelPendingKey=null;
            }
            v.setLinePending353(lineFresh353[8]!=7);
        }else v.setLinePending353(false);
        if (sameAttempt && (!pixelRetryNeeded || pixelAttemptCount>=(linePortrait?3:2))) return;
        if (v==pixelPendingView && key.equals(pixelPendingKey)) return;
        if (pixelBusy) return;
        if (!sameAttempt) {
            // A recreated overlay in the same LINE scene can reuse a verified
            // correction immediately. Cache keys include display and bar geometry.
            boolean lineRestored=lineScene()&&restorePixelCorrection(v,scene,bounds);
            boolean splitWake=scene!=null && scene.equals("分割／多視窗APP")
                && navigationWakeAt>=0 && android.os.SystemClock.elapsedRealtime()-navigationWakeAt<8000L;
            if (!lineRestored && (!splitWake || !restorePixelCorrection(v,scene,bounds))) v.setPixelCorrection(0,0);
        }
        pixelPendingView=v; pixelPendingKey=key;
        final Rect expected=new Rect(bounds);
        long now=android.os.SystemClock.elapsedRealtime();
        long wakeDelay=navigationWakeAt<0 ? 0 : 1800-(now-navigationWakeAt);
        long delay=linePortrait
            ?Math.max(LINE_FIRST354,Math.max(navigationWakeAt<0?0:650L-(now-navigationWakeAt),LINE_CAPTURE_GAP354-(now-pixelLastAttemptAt)))
            :Math.max(250L,Math.max(wakeDelay,1600L-(now-pixelLastAttemptAt)));
        if (sameAttempt) delay=Math.max(delay,pixelRetryAt-now);
        handler.postDelayed(() -> {
            if (v!=pixelPendingView || !key.equals(pixelPendingKey)) return;
            pixelPendingView=null; pixelPendingKey=null;
            if (!pixelStillValid(v,key,expected) || pixelBusy) {
                if(linePortrait&&navigationOverlay==v&&key.equals(pixelCurrentKey)&&linePendingDeferrals294++<4){
                    handler.postDelayed(()->{if(navigationOverlay==v&&key.equals(pixelCurrentKey)&&isScreenInteractive())syncNavigationOverlay();},450L);
                }
                return;
            }
            linePendingDeferrals294=0;
            if (v!=pixelAttemptView || !key.equals(pixelAttemptKey)) {
                pixelAttemptCount=0; pixelRetryNeeded=false;linePriorMatch294=null;
            }
            pixelAttemptView=v; pixelAttemptKey=key;
            pixelLastAttemptAt=android.os.SystemClock.elapsedRealtime();
            pixelAttemptCount++;
            // One late Home sample, even if the early match passed. Samsung
            // may finish laying out its taskbar several seconds after unlock.
            pixelRetryNeeded=linePortrait?pixelAttemptCount<3:pixelAttemptCount==1 && ("home".equals(pixelVisitIdentity)
                && navigationWakeAt>=0 && pixelLastAttemptAt-navigationWakeAt<5000L || lineScene());
            pixelRetryAt=linePortrait?Math.max(pixelLastAttemptAt+LINE_CAPTURE_GAP354,navigationWakeAt+650L):Math.max(pixelLastAttemptAt+2000L,navigationWakeAt+4800L);
            if(lineScene())lineLastRecheck=pixelLastAttemptAt;
            beginPixelAlignment(v,key,expected);
        },delay);
    }

    private void finishPixelAlignment(NavigationColorView v,int serial,String report) {
        if (serial!=pixelSerial || !pixelBusy) return;
        pixelBusy=false;
        v.setAlpha(1f);
        pixelNavigationReport=report;
        traceNavigation("#"+navigationWakeSequence+" "+(pixelAttemptKey!=null && pixelAttemptKey.startsWith("outer:") ? "外螢幕 " : "")+"像素對位第"+pixelAttemptCount+"次｜"+report);
        if (pixelRetryNeeded && pixelAttemptView==v && pixelAttemptKey!=null
                && pixelAttemptKey.equals(pixelCurrentKey)) {
            final String key=pixelAttemptKey;
            final long delay=Math.max(100L,pixelRetryAt-android.os.SystemClock.elapsedRealtime());
            handler.postDelayed(() -> {
                if (navigationOverlay==v && key.equals(pixelCurrentKey)
                        && pixelRetryNeeded && isScreenInteractive()) syncNavigationOverlay();
            },delay);
        }
    }


    // TEST124: independent cover-display opt-in, cache namespace and geometry.
    private String outerPixelCacheKey(String scene, Rect bounds) {
        if (!show("navigation_outer_pixel_align",false) || scene==null
                || bounds.width()>=dp(600) || bounds.width()>=bounds.height()) return null;
        boolean home=scene.endsWith("三星主畫面") || scene.endsWith("主畫面浮窗預覽");
        boolean app=scene.endsWith("一般APP") || scene.endsWith("分割／多視窗APP");
        if (!home && (!app || !show("navigation_outer_pixel_apps",false)
                || lastInnerAppIdentity.isEmpty())) return null;
        return "outer:"+bounds.toShortString()+":"+getResources().getDisplayMetrics().densityDpi
            +":"+navigationHeight+":"+(home ? "home" : (scene.endsWith("分割／多視窗APP") ? "split:" : "app:")+lastInnerAppIdentity);
    }
    private String outerPixelSceneKey(String scene,Rect bounds) {
        if (Build.VERSION.SDK_INT<30 || innerPopupPresent || scene==null
                || !("三星主畫面".equals(scene) || "一般APP".equals(scene)
                    || "分割／多視窗APP".equals(scene))) return null;
        String cache=outerPixelCacheKey(scene,bounds);
        return cache==null ? null : cache+":wake"+navigationWakeSequence+":visit"+pixelVisitGeneration;
    }
    private void outerAlignmentStatus(String status) {
        String report="外螢幕｜"+status;
        if (!report.equals(outerLastStatus)) {
            outerLastStatus=report;
            pixelNavigationReport=report;
            traceNavigation("#"+navigationWakeSequence+" "+report);
        }
    }
    // TEST127: restore the exact previously verified numeric correction before
    // waiting for fresh pixels. A popup never grants additional capture access.
    private boolean restoreOuterWakeCorrection(NavigationColorView v,String cache,String scene,Rect bounds) {
        if (cache==null) return false;
        int[] value=pixelCorrectionCache.get(cache);
        boolean exact=value!=null;
        if (!exact && innerPopupPresent && "一般APP".equals(scene)) {
            String prefix="outer:"+bounds.toShortString()+":"+getResources().getDisplayMetrics().densityDpi
                +":"+navigationHeight+":app:";
            int n=0,minX=Integer.MAX_VALUE,minY=Integer.MAX_VALUE,maxX=Integer.MIN_VALUE,maxY=Integer.MIN_VALUE;
            long sx=0,sy=0;
            for (java.util.Map.Entry<String,int[]> e:pixelCorrectionCache.entrySet()) {
                if (!e.getKey().startsWith(prefix)) continue;
                int[] p=e.getValue(); n++; sx+=p[0]; sy+=p[1];
                minX=Math.min(minX,p[0]); maxX=Math.max(maxX,p[0]);
                minY=Math.min(minY,p[1]); maxY=Math.max(maxY,p[1]);
            }
            if (n>0 && maxX-minX<=4 && maxY-minY<=4)
                value=new int[]{Math.round((float)sx/n),Math.round((float)sy/n)};
        }
        if (value==null) return false;
        v.setPixelCorrection(value[0],value[1]);
        pixelVerifiedCacheKey=exact?cache:null;
        if (outerRestoredView!=v || !cache.equals(outerRestoredKey)) {
            outerRestoredView=v; outerRestoredKey=cache;
            outerAlignmentStatus((exact ? "亮屏／場景恢復已驗證座標" : "浮窗同版面參考定位（非本APP實測）")
                +"｜水平 "+value[0]+" px｜上下 "+value[1]+" px");
        }
        return true;
    }
    // Bounded geometry/scene checks only. The existing screenshot guards and
    // attempt limits still govern any actual capture.
    private void scheduleOuterWakePoll(NavigationColorView v) {
        long now=android.os.SystemClock.elapsedRealtime();
        if (navigationWakeAt<0 || now-navigationWakeAt>8000L) return;
        final int sequence=navigationWakeSequence;
        if (outerWakePollSequence!=sequence) {
            outerWakePollSequence=sequence; outerWakePollCount=0; outerWakePollPending=false;
        }
        if (outerWakePollPending || outerWakePollCount>=8) return;
        outerWakePollPending=true; outerWakePollCount++;
        handler.postDelayed(() -> {
            if (outerWakePollSequence!=sequence) return;
            outerWakePollPending=false;
            if (sequence!=navigationWakeSequence || navigationWakeAt<0 || !isScreenInteractive()
                    || navigationOverlay==null || navigationOverlayInner
                    || !show("navigation_outer_pixel_align",false)) return;
            syncNavigationOverlay();
        },400L);
    }
    // Select only the small SystemUI window containing all three native nav
    // buttons. Never target the foreground app or notification panel.
    private int coverNavigationWindow(Rect screen,Rect out) {
        int bottom=navigationHeight;
        if (bottom<=0 || bottom>dp(80)) return -1;
        Rect area=new Rect(screen.left,screen.bottom-bottom,screen.right,screen.bottom);
        int id=-1;
        try {
            for (android.view.accessibility.AccessibilityWindowInfo w:getWindows()) {
                if (w.getType()!=android.view.accessibility.AccessibilityWindowInfo.TYPE_SYSTEM
                        || w.getDisplayId()!=android.view.Display.DEFAULT_DISPLAY) continue;
                Rect r=new Rect(); w.getBoundsInScreen(r);
                if (!area.contains(r) || r.width()<screen.width()*.8f || r.height()<dp(16)) continue;
                android.view.accessibility.AccessibilityNodeInfo root=w.getRoot();
                if (root==null) continue;
                Rect[] found=new Rect[3];
                try { findNativeButtons(root,area,found,new int[]{0}); }
                finally { root.recycle(); }
                if (found[0]==null || found[1]==null || found[2]==null) continue;
                boolean valid=true;
                for (Rect b:found) if (!r.contains(b)) valid=false;
                for (int a=0;a<3;a++) for (int b=a+1;b<3;b++)
                    if (Rect.intersects(found[a],found[b])) valid=false;
                if (!valid) continue;
                if (id!=-1) return -1;
                id=w.getId(); out.set(r);
            }
        } catch(RuntimeException e) { return -1; }
        return id;
    }
    private void queueOuterPixelAlignment(NavigationColorView v,Rect bounds,boolean nativeVisible) {
        if (!show("navigation_outer_pixel_align",false)) {
            pixelCurrentKey=null;
            v.setPixelCorrection(0,0);
            return;
        }
        String scene=innerNavigationScene(bounds);
        String cache=outerPixelCacheKey(scene,bounds);
        String visit=cache==null ? "outer:disabled:"+bounds.toShortString() : cache;
        boolean transientScene=scene.startsWith("通知面板") || scene.startsWith("過渡")
            || "背景未確認".equals(scene);
        if (!transientScene && !visit.equals(pixelVisitIdentity)) {
            pixelVisitIdentity=visit;
            pixelVisitGeneration++;
            pixelAttemptKey=null; pixelAttemptView=null;
            pixelAttemptCount=0; pixelRetryNeeded=false;
            pixelPendingKey=null; pixelPendingView=null;
            pixelLastRestoreTrace=null; pixelVerifiedCacheKey=null;
            outerPreflightKey=null; outerPreflightRetries=0; outerLastStatus=null;
            outerRestoredView=null; outerRestoredKey=null;
            if (!restoreOuterWakeCorrection(v,cache,scene,bounds)) v.setPixelCorrection(0,0);
        }
        String key=nativeVisible ? outerPixelSceneKey(scene,bounds) : null;
        pixelCurrentKey=key;
        if (cache==null) {
            if (!transientScene) v.setPixelCorrection(0,0);
            if (transientScene) scheduleOuterWakePoll(v);
            outerAlignmentStatus(transientScene ? "場景過渡，等待確認" : "此場景未啟用像素定位");
            return;
        }
        if (key==null) {
            // Restore before waiting on transient SystemUI reports. Do not
            // capture the shade, a popup, or an invisible native bar.
            boolean restored=restoreOuterWakeCorrection(v,cache,scene,bounds);
            if (!nativeVisible || transientScene) scheduleOuterWakePoll(v);
            if (!restored) outerAlignmentStatus((!nativeVisible ? "原廠導覽列未回報可見" : "浮窗／場景過渡")
                +"，尚無可用座標");
            return;
        }
        // An exact pixel result measured during this wake can be restored
        // without hiding the overlay again on each app visit.
        Integer verifiedWake=outerVerifiedWake.get(cache);
        if (!pixelBusy && verifiedWake!=null && verifiedWake==navigationWakeSequence
                && pixelCorrectionCache.containsKey(cache) && !pixelRetryNeeded) {
            restoreOuterWakeCorrection(v,cache,scene,bounds);
            pixelPendingView=null; pixelPendingKey=null;
            outerAlignmentStatus("同輪亮屏已驗證，直接套用座標，不重複截圖");
            return;
        }
        // A failed visible capture must not flash again in the same wake
        // if the exact same layout already has a measured correction.
        Integer visibleWake=outerVisibleAttemptWake.get(cache);
        if (!pixelBusy && visibleWake!=null && visibleWake==navigationWakeSequence
                && pixelCorrectionCache.containsKey(cache)) {
            restoreOuterWakeCorrection(v,cache,scene,bounds);
            pixelRetryNeeded=false;
            pixelPendingView=null; pixelPendingKey=null;
            outerAlignmentStatus("本輪已嘗試可見辨識，保留同場景舊座標；下次亮屏再確認");
            return;
        }
        boolean same=v==pixelAttemptView && key.equals(pixelAttemptKey);
        boolean nearWake=navigationWakeAt>=0 && android.os.SystemClock.elapsedRealtime()-navigationWakeAt<8500L;
        int limit=nearWake ? 3 : 2;
        if (same && (!pixelRetryNeeded || pixelAttemptCount>=limit)) return;
        if (v==pixelPendingView && key.equals(pixelPendingKey)) return;
        if (!same && (outerRestoredView!=v || !cache.equals(outerRestoredKey))) {
            if (!restoreOuterWakeCorrection(v,cache,scene,bounds)) v.setPixelCorrection(0,0);
        }
        if (pixelBusy) { scheduleOuterWakePoll(v); return; }
        if (!key.equals(outerPreflightKey)) { outerPreflightKey=key; outerPreflightRetries=0; }
        pixelPendingView=v; pixelPendingKey=key;
        final Rect expected=new Rect(bounds);
        long now=android.os.SystemClock.elapsedRealtime();
        long wakeDelay=navigationWakeAt<0 ? 0 : 850-(now-navigationWakeAt);
        long sceneDelay="三星主畫面".equals(scene) ? 250L : 500L;
        long delay=Math.max(sceneDelay,Math.max(wakeDelay,1600L-(now-pixelLastAttemptAt)));
        if (same) delay=Math.max(delay,pixelRetryAt-now);
        handler.postDelayed(() -> {
            if (v!=pixelPendingView || !key.equals(pixelPendingKey)) return;
            pixelPendingView=null; pixelPendingKey=null;
            if (!pixelStillValid(v,key,expected) || pixelBusy) {
                outerAlignmentStatus("辨識前畫面尚未穩定");
                if (navigationOverlay==v && key.equals(pixelCurrentKey) && outerPreflightRetries<2) {
                    outerPreflightRetries++;
                    handler.postDelayed(() -> {
                        if (navigationOverlay==v && key.equals(pixelCurrentKey) && isScreenInteractive())
                            syncNavigationOverlay();
                    },650L);
                }
                return;
            }
            if (v!=pixelAttemptView || !key.equals(pixelAttemptKey)) {
                pixelAttemptCount=0; pixelRetryNeeded=false;
            }
            pixelAttemptView=v; pixelAttemptKey=key;
            pixelLastAttemptAt=android.os.SystemClock.elapsedRealtime();
            pixelAttemptCount++;
            // TEST125: also confirm ordinary app entries, not just wake events.
            boolean wakeVisit=navigationWakeAt>=0 && pixelLastAttemptAt-navigationWakeAt<8500L;
            pixelRetryNeeded=pixelAttemptCount==1 || (wakeVisit && pixelAttemptCount==2);
            pixelRetryAt=pixelLastAttemptAt+2000L;
            if (wakeVisit)
                pixelRetryAt=Math.max(pixelRetryAt,navigationWakeAt+(pixelAttemptCount==1?3200L:6000L));
            outerLastStatus=null;
            beginCoverPixelAlignment(v,key,expected);
        },delay);
    }

    // Android 14+ can capture a single native window without the accessibility
    // overlay obscuring it. Keep the colored buttons visible on this path.
    private void beginCoverPixelAlignment(NavigationColorView v,String key,Rect bounds) {
        if (Build.VERSION.SDK_INT<34 || outerWindowUnsupportedWake==navigationWakeSequence) {
            beginPixelAlignment(v,key,bounds); return;
        }
        Rect window=new Rect();
        int windowId=coverNavigationWindow(bounds,window);
        if (windowId<0) { beginPixelAlignment(v,key,bounds); return; }
        android.accessibilityservice.AccessibilityServiceInfo info=getServiceInfo();
        if (info==null || (info.getCapabilities() &
                android.accessibilityservice.AccessibilityServiceInfo.CAPABILITY_CAN_TAKE_SCREENSHOT)==0) {
            beginPixelAlignment(v,key,bounds); return;
        }
        pixelBusy=true;
        final int serial=++pixelSerial;
        final int wake=navigationWakeSequence;
        final float[] centers=v.baseCentersOnScreen();
        final float density=getResources().getDisplayMetrics().density;
        pixelNavigationReport="外螢幕｜原廠視窗辨識中（彩色三鍵保持顯示）";
        // On unsupported/ambiguous results fall back to the previous verified
        // full-screen method on a subsequent guarded attempt.
        handler.postDelayed(() -> {
            if (serial!=pixelSerial || !pixelBusy) return;
            outerWindowUnsupportedWake=wake;
            finishPixelAlignment(v,serial,"外屏原廠視窗辨識逾時，保留座標");
        },1100L);
        try {
            takeScreenshotOfWindow(windowId,getMainExecutor(),new AccessibilityService.TakeScreenshotCallback() {
                @Override public void onSuccess(AccessibilityService.ScreenshotResult result) {
                    android.hardware.HardwareBuffer buffer=result.getHardwareBuffer();
                    android.graphics.Bitmap hw=null,bitmap=null;
                    String report="外螢幕｜原廠視窗未確認圖案，保留座標";
                    boolean accepted=false;
                    try {
                        if (serial!=pixelSerial || !pixelBusy || !pixelStillValid(v,key,bounds)) return;
                        Rect fresh=new Rect();
                        if (coverNavigationWindow(bounds,fresh)!=windowId || !fresh.equals(window)) return;
                        hw=android.graphics.Bitmap.wrapHardwareBuffer(buffer,result.getColorSpace());
                        if (hw==null || hw.getWidth()!=window.width() || hw.getHeight()!=window.height()
                                || density<.75f || density>6f) return;
                        bitmap=hw.copy(android.graphics.Bitmap.Config.ARGB_8888,false);
                        if (bitmap==null) return;
                        int radius=NativeNavigationMatcher.radius(density),side=radius*2+1;
                        int[][] crops=new int[3][side*side];
                        for (int k=0;k<3;k++) {
                            int left=Math.round(centers[2*k])-window.left-radius;
                            int top=Math.round(centers[2*k+1])-window.top-radius;
                            int x=Math.max(0,left),y=Math.max(0,top);
                            int right=Math.min(bitmap.getWidth(),left+side),bottom=Math.min(bitmap.getHeight(),top+side);
                            if (right<=x || bottom<=y) return;
                            bitmap.getPixels(crops[k],(y-top)*side+x-left,side,x,y,right-x,bottom-y);
                            // Alpha contrast helps when the native bar has a transparent background.
                            for (int n=0;n<crops[k].length;n++) {
                                int p=crops[k][n],a=p>>>24;
                                crops[k][n]=0xff000000|((((p>>>16)&255)*a/255)<<16)
                                    |((((p>>>8)&255)*a/255)<<8)|((p&255)*a/255);
                            }
                        }
                        int[] match=NativeNavigationMatcher.match(crops,side,density);
                        if (match==null || !pixelStillValid(v,key,bounds)) return;
                        String cache=outerPixelCacheKey(lastInnerBaseScene,bounds);
                        if (cache==null || !key.startsWith(cache+":wake")) return;
                        v.setPixelCorrection(match[0],match[1]);
                        rememberPixelCorrection(cache,match);
                        outerVerifiedWake.put(cache,wake);
                        pixelVerifiedCacheKey=cache;
                        pixelRetryNeeded=false; accepted=true;
                        pixelPendingView=null; pixelPendingKey=null;
                        report="外螢幕｜原廠視窗無閃爍辨識通過｜水平 "+match[0]+" px｜上下 "+match[1]+" px｜信心 "+match[2];
                    } catch(RuntimeException | OutOfMemoryError e) {
                        report="外螢幕｜原廠視窗辨識未完成";
                    } finally {
                        if (bitmap!=null) bitmap.recycle();
                        if (hw!=null) hw.recycle();
                        buffer.close();
                        if (serial==pixelSerial && pixelBusy && !accepted && pixelStillValid(v,key,bounds))
                            outerWindowUnsupportedWake=wake;
                        finishPixelAlignment(v,serial,report);
                    }
                }
                @Override public void onFailure(int errorCode) {
                    if (serial==pixelSerial && pixelBusy) outerWindowUnsupportedWake=wake;
                    finishPixelAlignment(v,serial,"外螢幕｜原廠視窗截圖不可用（"+errorCode+"），保留座標");
                }
            });
        } catch(RuntimeException e) {
            outerWindowUnsupportedWake=wake;
            finishPixelAlignment(v,serial,"外螢幕｜原廠視窗截圖不可用");
        }
    }

    private void beginPixelAlignment(NavigationColorView v,String key,Rect bounds) {
        if (Build.VERSION.SDK_INT < 30 || v.getDisplay()==null
                || v.getDisplay().getDisplayId()!=android.view.Display.DEFAULT_DISPLAY) return;
        android.accessibilityservice.AccessibilityServiceInfo info=getServiceInfo();
        if (info==null || (info.getCapabilities() &
            android.accessibilityservice.AccessibilityServiceInfo.CAPABILITY_CAN_TAKE_SCREENSHOT)==0) {
            pixelRetryNeeded=false;
            pixelNavigationReport="未取得截圖能力，保留手動位置；請重新啟用無障礙服務";
            return;
        }
        if (key.startsWith("outer:")) {
            if (!pixelStillValid(v,key,bounds)) return;
            String cache=outerPixelCacheKey(lastInnerBaseScene,bounds);
            if (cache!=null && pixelCorrectionCache.containsKey(cache)) {
                Integer prior=outerVisibleAttemptWake.get(cache);
                if (prior!=null && prior==navigationWakeSequence) {
                    pixelRetryNeeded=false;
                    restoreOuterWakeCorrection(v,cache,lastInnerBaseScene,bounds);
                    outerAlignmentStatus("避免重複閃爍，保留同場景舊座標");
                    return;
                }
                outerVisibleAttemptWake.put(cache,navigationWakeSequence);
            }
            traceNavigation("#"+navigationWakeSequence+" 外螢幕完整截圖辨識：暫隱三鍵");
        }
        pixelBusy=true;
        final int serial=++pixelSerial;
        pixelNavigationReport="原廠圖案辨識中";
        v.setAlpha(0f);
        handler.postDelayed(() -> finishPixelAlignment(v,serial,"辨識逾時，保留手動位置"),1100L);
        handler.postDelayed(() -> {
            if (serial!=pixelSerial || !pixelBusy) return;
            if (!pixelStillValid(v,key,bounds)) {
                finishPixelAlignment(v,serial,"畫面切換，取消辨識");
                return;
            }
            final float[] centers=v.baseCentersOnScreen();
            final float density=getResources().getDisplayMetrics().density;
            try {
                takeScreenshot(android.view.Display.DEFAULT_DISPLAY,getMainExecutor(),
                    new AccessibilityService.TakeScreenshotCallback() {
                        @Override public void onSuccess(AccessibilityService.ScreenshotResult result) {
                            android.hardware.HardwareBuffer buffer=result.getHardwareBuffer();
                            android.graphics.Bitmap hw=null, bitmap=null;
                            String report="未確認三顆原廠圖案，保留手動位置";
                            try {
                                if (serial!=pixelSerial || !pixelBusy || !pixelStillValid(v,key,bounds)) {
                                    report="畫面已切換，取消辨識"; return;
                                }
                                hw=android.graphics.Bitmap.wrapHardwareBuffer(buffer,result.getColorSpace());
                                if (hw==null || hw.getWidth()!=bounds.width() || hw.getHeight()!=bounds.height()
                                        || density<.75f || density>6f) {
                                    report="截圖解析度不同，保留手動位置"; return;
                                }
                                bitmap=hw.copy(android.graphics.Bitmap.Config.ARGB_8888,false);
                                if (bitmap==null) return;
                                int radius=NativeNavigationMatcher.radius(density), side=radius*2+1;
                                int[][] crops=new int[3][side*side];
                                for (int k=0;k<3;k++) {
                                    int left=Math.round(centers[2*k])-bounds.left-radius;
                                    int top=Math.round(centers[2*k+1])-bounds.top-radius;
                                    int x=Math.max(0,left), y=Math.max(0,top);
                                    int right=Math.min(bitmap.getWidth(),left+side);
                                    int bottom=Math.min(bitmap.getHeight(),top+side);
                                    if (right<=x || bottom<=y) return;
                                    bitmap.getPixels(crops[k],(y-top)*side+x-left,side,x,y,right-x,bottom-y);
                                }
                                boolean outlineLine295=!key.startsWith("outer:")&&linePortrait294(bounds);
                                if(outlineLine295){
                                    int[] reasons=new int[3];
                                    int[] measured=matchLineIndependent297(crops,side,density,reasons);
                                    int[] confirmed=confirmedLine297(linePriorMatch294,measured);
                                    linePriorMatch294=measured.clone();
                                    String cacheKey=pixelCacheKey(lastInnerBaseScene,bounds);
                                    int[] old=cacheKey==null?null:pixelCorrectionCache.get(cacheKey);
                                    int[] merged=mergeLine297(old,confirmed);
                                    int[] contrast356=measured[8]==0&&lineNeutral357(crops,side,density)?NativeNavigationMatcher.match(crops,side,density):null;
                                    int[] contrastConfirmed357=confirmedContrast357(linePriorContrast357,contrast356);
                                    linePriorContrast357=strongContrast357(contrast356)?contrast356.clone():null;
                                    if(pixelStillValid(v,key,bounds)){
                                        // Never display a partially confirmed LINE overlay on cold entry.
                                        // The latest two measurements must agree on all three glyphs.
                                        if(confirmed[8]==7){
                                            showVerifiedLine354(v,confirmed,cacheKey,false);
                                        }else if(lineFresh353[8]!=7&&lineFullMatch354(old,measured)){
                                            // A full, current measurement agrees with the same-profile
                                            // previously verified three-key correction. Display now,
                                            // but continue the normal second live confirmation.
                                            showVerifiedLine354(v,measured,cacheKey,true);
                                        }else if(lineFresh353[8]!=7&&lineContrastAgrees356(old,contrast356)
                                                &&"一般APP".equals(lastInnerBaseScene)
                                                &&!lineEvidenceConflicts355(old,measured)){
                                            // A separate three-glyph template measurement corroborates
                                            // all three prior independent offsets. Never invent offsets.
                                            showVerifiedLine354(v,old,cacheKey,true);lineContrastRestore356++;
                                        }else if(contrastConfirmed357!=null
                                                &&"一般APP".equals(lastInnerBaseScene)
                                                &&(lineFresh353[8]!=7||!lineContrastAgrees356(lineFresh353,contrast356))){
                                            // Two new, neutral, strong samples agree on all three
                                            // native templates. Replace a stale shared translation.
                                            showVerifiedLine354(v,contrastConfirmed357,cacheKey,false);
                                            lineContrastShift357++;
                                        }else if(lineVerifiedVisit355(v,key,lastInnerBaseScene,bounds)
                                                &&strongContrast357(contrast356)
                                                &&!lineContrastAgrees356(lineFresh353,contrast356)){
                                            // Real new evidence conflicts with the restored position.
                                            // Hide it until the next bounded sample confirms the shift.
                                            lineContrastConflict357++;
                                            if(cacheKey!=null){lineProfiles356.remove(cacheKey);pixelCorrectionCache.remove(cacheKey);}
                                            lineFresh353=new int[9];lineVerifiedBase355=null;
                                            v.setLinePending353(true);
                                        }else if(lineVerifiedVisit355(v,key,lastInnerBaseScene,bounds)
                                                &&!lineEvidenceConflicts355(lineFresh353,measured)){
                                            // Rejected or partial pixels are not proof that the
                                            // already verified coordinates moved.
                                            lineNoEvidence355++;
                                            v.setIndependentPixelCorrection(lineFresh353);
                                            v.setLinePending353(false);
                                        }else{
                                            if(lineEvidenceConflicts355(lineFresh353,measured)||lineEvidenceConflicts355(old,measured)){
                                                lineConflict355++;if(cacheKey!=null){lineProfiles356.remove(cacheKey);pixelCorrectionCache.remove(cacheKey);}
                                            }
                                            lineFresh353=new int[9];lineVerifiedBase355=null;
                                            v.setLinePending353(true);
                                        }
                                    }
                                    pixelRetryNeeded=pixelAttemptCount<3&&confirmed[8]!=7&&(lineFresh353[8]!=7||measured[8]==7||lineRestoredNeedsCheck357);
                                    if(confirmed[8]==7||contrastConfirmed357!=null||!pixelRetryNeeded){lineRestoredNeedsCheck357=false;if(lineFresh353[8]==7)pixelRetryNeeded=false;}
                                    if(!pixelRetryNeeded){pixelPendingView=null;pixelPendingKey=null;}
                                    report="TEST357 LINE三鍵第"+pixelAttemptCount+"/3輪｜方向="+(wm.getDefaultDisplay().getRotation()*90)+"°｜旋轉後實測="+lineRotationVerify357+"｜對比新定位="+lineContrastShift357+"｜對比衝突="+lineContrastConflict357+"｜直向快取恢復="+lineRotationRestore356+"｜對比驗證備援="+lineContrastRestore356+"｜幾何拒絕="+lineProfileReject356+"｜同版面保留="+linePageKeep355+"｜無有效新證據保留="+lineNoEvidence355+"｜實測衝突="+lineConflict355+"｜首次顯示ms="+lineFirstVisible354+"｜歷史相符快速顯示="+lineCacheFast354+"｜雙輪顯示="+lineFreshFast354+"｜首次複查="+lineEntryChecks353+"｜補驗="+lineEntryRecovery353+"｜實測="+measured[8]+"｜雙輪確認="+confirmed[8]+"｜本次可顯示="+lineFresh353[8]+"｜歷史合併="+merged[8]+"｜各鍵XY="+java.util.Arrays.toString(java.util.Arrays.copyOfRange(measured,2,8))+"｜拒絕原因="+java.util.Arrays.toString(reasons);
                                    return;
                                }
                                int[] match=NativeNavigationMatcher.match(crops,side,density);
                                if (match!=null && pixelStillValid(v,key,bounds)) {
                                    v.setPixelCorrection(match[0],match[1]);
                                    String cacheKey=key.startsWith("outer:") ? outerPixelCacheKey(lastInnerBaseScene,bounds) : pixelCacheKey(lastInnerBaseScene,bounds);
                                    // TEST133: both cover capture paths stop on the first
                                    // successful three-glyph match, including new/changed offsets.
                                    // Only failed attempts retain the bounded retry schedule.
                                    boolean outerAccepted=key.startsWith("outer:") && cacheKey!=null;
                                    boolean linePortrait=!key.startsWith("outer:")&&linePortrait294(bounds);
                                    boolean lineStable=linePortrait&&lineMatchAgrees294(linePriorMatch294,match);
                                    if (linePortrait) {
                                        linePriorMatch294=match.clone();
                                        pixelRetryNeeded=pixelAttemptCount<3&&!lineStable;
                                    }
                                    if (outerAccepted || (!key.startsWith("outer:") && lineScene()&&!linePortrait) || lineStable) {
                                        pixelRetryNeeded=false;
                                        pixelPendingView=null; pixelPendingKey=null;
                                    }
                                    if(!linePortrait||lineStable)rememberPixelCorrection(cacheKey,match);
                                    if (outerAccepted)
                                        outerVerifiedWake.put(cacheKey,navigationWakeSequence);
                                    pixelVerifiedCacheKey=linePortrait&&!lineStable?null:cacheKey;
                                    report=(key.startsWith("outer:") ? "外螢幕｜" : "")+"三鍵辨識通過｜水平 "+match[0]+" px｜上下 "+match[1]+" px｜信心 "+match[2]+(outerAccepted ? "｜本輪成功，停止複查" : "")+(linePortrait?"｜TEST296 LINE安全取樣第"+pixelAttemptCount+"/3輪｜"+(lineStable?"雙輪相符":pixelRetryNeeded?"暫定位置／等待複查":"最後實測，停止複查"):"");
                                }
                            } catch (RuntimeException | OutOfMemoryError e) {
                                report="像素辨識未完成，保留手動位置";
                            } finally {
                                if (bitmap!=null) bitmap.recycle();
                                if (hw!=null) hw.recycle();
                                buffer.close();
                                finishPixelAlignment(v,serial,report);
                            }
                        }
                        @Override public void onFailure(int errorCode) {
                            finishPixelAlignment(v,serial,"系統截圖不可用（"+errorCode+"），保留手動位置");
                        }
                    });
            } catch (RuntimeException e) {
                finishPixelAlignment(v,serial,"截圖能力不可用，保留手動位置");
            }
        },linePortrait294(bounds)&&!key.startsWith("outer:")?220L:130L);
    }

    // The side strip uses its own anchors and never enters portrait pixel alignment.
    private void configureSideNavigationView(NavigationColorView view) {
        configureNavigationView(view,false);
        view.configure(opt("navigation_icon_size",20,14,28),29,0,false);
        view.configureOffsets(0,0,0,0,0,0);
        String[] keys={"recent","home","back"};
        String[] fields={"x","y","width","height","stroke"};
        int[][] fine=new int[3][5];
        for(int i=0;i<3;i++) for(int j=2;j<5;j++) {
            int limit=j==4?8:16;
            fine[i][j]=opt("navigation_fine_"+keys[i]+"_"+fields[j],0,-limit,limit);
        }
        view.configureFine(fine,opt("navigation_fine_home_corner",0,-12,12));
    }

    private Rect[] readSideNavigationBounds(Rect area) {
        Rect[] found=new Rect[3];
        try {
            for(android.view.accessibility.AccessibilityWindowInfo window:getWindows()) {
                if(window.getType()!=android.view.accessibility.AccessibilityWindowInfo.TYPE_SYSTEM) continue;
                Rect wr=new Rect(); window.getBoundsInScreen(wr);
                if(!Rect.intersects(wr,area) || wr.width()>area.width()*2) continue;
                android.view.accessibility.AccessibilityNodeInfo root=window.getRoot();
                if(root==null) continue;
                try { findNativeButtons(root,area,found,new int[]{0}); }
                finally { root.recycle(); }
            }
        } catch(RuntimeException ignored) { return null; }
        for(Rect r:found) if(r==null) return null;
        for(int i=0;i<3;i++) for(int j=i+1;j<3;j++)
            if(Rect.intersects(found[i],found[j]) ||
               Math.abs(found[i].exactCenterY()-found[j].exactCenterY())<dp(32)) return null;
        return found;
    }

    // TEST153: only inspect the native SystemUI navigation strip, not the popup's contents.
    // Require all three visible nodes from one window and reject ambiguous geometry.
    private Rect[] readPopupNavigationBounds(Rect area,boolean side) {
        Rect[] result=null;
        try {
            for(android.view.accessibility.AccessibilityWindowInfo window:getWindows()) {
                if(window.getType()!=android.view.accessibility.AccessibilityWindowInfo.TYPE_SYSTEM
                        || window.getDisplayId()!=android.view.Display.DEFAULT_DISPLAY) continue;
                Rect wr=new Rect();window.getBoundsInScreen(wr);
                if(!Rect.intersects(wr,area) ||
                   (side?wr.width()>area.width()*2:wr.height()>area.height()*2)) continue;
                android.view.accessibility.AccessibilityNodeInfo root=window.getRoot();
                if(root==null) continue;
                Rect[] found=new Rect[3];
                try { findNativeButtons(root,area,found,new int[]{0}); }
                finally {root.recycle();}
                if(found[0]==null||found[1]==null||found[2]==null) continue;
                boolean valid=true;
                for(int i=0;i<3;i++) for(int j=i+1;j<3;j++) {
                    float along=side?Math.abs(found[i].exactCenterY()-found[j].exactCenterY()):
                        Math.abs(found[i].exactCenterX()-found[j].exactCenterX());
                    float across=side?Math.abs(found[i].exactCenterX()-found[j].exactCenterX()):
                        Math.abs(found[i].exactCenterY()-found[j].exactCenterY());
                    if(Rect.intersects(found[i],found[j])||along<dp(32)||across>dp(16)) valid=false;
                }
                if(!valid) continue;
                if(result!=null&&!java.util.Arrays.equals(result,found)) return null;
                result=found;
            }
        } catch(RuntimeException ignored) { return null; }
        return result;
    }

    private boolean applyPopupNavigationCenters(NavigationColorView v,Rect bounds,Rect area,
            boolean side,String scene) {
        if(scene==null) scene=innerNavigationScene(bounds);
        boolean popup=innerPopupPresent && scene!=null && !scene.startsWith("通知面板")
            && !scene.contains("預覽關閉");
        boolean rotatedInnerShade=!side && navigationOverlayInner
            && Math.min(bounds.width(),bounds.height())>=dp(600)
            && scene!=null && scene.startsWith("通知面板／");
        Rect lookupArea=new Rect(area);
        if(rotatedInnerShade)lookupArea.top=Math.max(bounds.top,area.top-dp(32));
        Rect[] buttons=(popup||rotatedInnerShade)?readPopupNavigationBounds(lookupArea,side):null;
        if(rotatedInnerShade){
            String geometry=bounds.toShortString()+":"+wm.getDefaultDisplay().getRotation()+":"+getResources().getDisplayMetrics().densityDpi+":"+area.toShortString()+":"+scene;
            if(!geometry.equals(shadeNavGeometry)){resetShadeNav();shadeNavGeometry=geometry;}
            long now=android.os.SystemClock.elapsedRealtime();
            if(!java.util.Arrays.equals(buttons,shadeNavNodes)){
                shadeNavNodes=buttons;shadeNavEpoch++;shadeNavAttempts=0;shadeNavSampling=false;
                shadeNavStableAt=now;
                shadeNavDelta=buttons==null?null:shadeNavVerified.get(shadeNavKey());
            }
            scheduleShadeNavLive(now-shadeNavStableAt<1800L?150L:600L);
            if(buttons==null||now-shadeNavStableAt<160L){
                Rect[] confirmed=buttons==null?shadeNavConfirmedCenters.get(geometry+":"+scene):null;
                if(confirmed!=null){
                    v.setPopupNativeCenters(confirmed);
                    v.setPixelCorrection(0,0);v.setShadeTransitionHidden(false);
                    pixelNavigationReport="下拉三鍵｜同方向同場景已驗證原廠圖案座標";
                    
                    return true;
                }
                v.setPopupNativeCenters(null);
                // TEST198: native nodes may be unavailable for the entire
                // landscape shade visit. Keep the current geometry's configured
                // anchors visible, preferring a verified correction if present.
                boolean restored=restorePixelCorrection(v,scene,bounds);
                if(!restored){
                    // TEST200: observed inner landscape Home shade offset on
                    // the 2504 x 2256 / 420dpi device only. Never apply to LINE,
                    // portrait, other displays or an already verified profile.
                    boolean homeLandscape=bounds.width()==2504&&bounds.height()==2256
                        &&getResources().getDisplayMetrics().densityDpi==420
                        &&scene.endsWith("三星主畫面");
                    v.setPixelCorrection(homeLandscape?-dp(8):0,0);
                }
                v.setShadeTransitionHidden(false);
                pixelNavigationReport=restored?"下拉三鍵｜同版面已驗證座標備援":"下拉三鍵｜目前方向手動座標備援，等待原廠節點";
                
                return true;
            }
            shadeNavNodeRetries=0;
            v.setShadeTransitionHidden(false);
            if(buttons!=null){
                if(shadeNavDelta==null)sampleShadeNavigation(v,bounds,lookupArea,buttons);
                if(shadeNavDelta!=null){
                    Rect[] corrected=new Rect[3];
                    for(int i=0;i<3;i++){corrected[i]=new Rect(buttons[i]);corrected[i].offset(shadeNavDelta[0],shadeNavDelta[1]);}
                    buttons=corrected;
                    if(shadeNavConfirmedCenters.size()>=16)shadeNavConfirmedCenters.remove(shadeNavConfirmedCenters.keySet().iterator().next());
                    shadeNavConfirmedCenters.put(geometry+":"+scene,corrected);
                }
            }
        }else {if(!shadeNavGeometry.isEmpty())resetShadeNav();v.setShadeTransitionHidden(false);}
        if(buttons!=null)v.setLinePending353(false);
        boolean previouslyNative=v.setPopupNativeCenters(buttons);
        if(buttons!=null) {
            // Invalidate queued captures from the preceding normal scene. No new capture
            // is initiated in the popup; native node centers are not pixel measurements.
            pixelCurrentKey=null;pixelPendingKey=null;pixelPendingView=null;
            pixelVerifiedCacheKey=null;
            v.setPixelCorrection(0,0);
            pixelNavigationReport=(rotatedInnerShade?"內屏直橫向下拉":"浮窗")+"｜"+(rotatedInnerShade&&shadeNavDelta!=null?"原廠三鍵圖案像素校正":"原廠三鍵節點中心（非像素辨識）")+"｜"+java.util.Arrays.toString(buttons);
            return true;
        }
        if(previouslyNative) {
            pixelAttemptKey=null;pixelAttemptView=null;pixelAttemptCount=0;
            pixelPendingKey=null;pixelPendingView=null;pixelCurrentKey=null;
            pixelRetryNeeded=false;
        }
        return false;
    }

    // TEST194: independent, opt-in native navigation-strip sampling. No shade,
    // foreground app, full screen or locked screen image is requested here.
    private String shadeNavKey(){return shadeNavGeometry+":"+java.util.Arrays.toString(shadeNavNodes);}
    private int shadeNavigationWindow(Rect screen,Rect area,Rect[] nodes,Rect out){
        int id=-1;
        try{
            for(android.view.accessibility.AccessibilityWindowInfo win:getWindows()){
                if(win.getType()!=android.view.accessibility.AccessibilityWindowInfo.TYPE_SYSTEM||win.getDisplayId()!=android.view.Display.DEFAULT_DISPLAY)continue;
                Rect r=new Rect();win.getBoundsInScreen(r);
                if(!area.contains(r)||r.height()>dp(100)||r.height()<dp(16)||r.width()<screen.width()*.55f)continue;
                Rect[] found=new Rect[3];android.view.accessibility.AccessibilityNodeInfo root=win.getRoot();
                if(root==null)continue;
                try{findNativeButtons(root,area,found,new int[]{0});}finally{root.recycle();}
                if(!java.util.Arrays.equals(found,nodes))continue;
                boolean valid=true;for(Rect b:found)if(b==null||!r.contains(b))valid=false;
                if(!valid)continue;
                if(id!=-1)return -1;
                id=win.getId();out.set(r);
            }
        }catch(RuntimeException ignored){return -1;}
        return id;
    }
    private boolean shadeNavValid(NavigationColorView v,Rect bounds,int epoch){
        if(epoch!=shadeNavEpoch||shadeNavGeometry.isEmpty()||navigationOverlay!=v||!connected||!isScreenInteractive()||!show("navigation_inner_pixel_align",false))return false;
        android.app.KeyguardManager kg=(android.app.KeyguardManager)getSystemService(KEYGUARD_SERVICE);
        if(kg==null||kg.isKeyguardLocked())return false;
        try{return bounds.equals(wm.getCurrentWindowMetrics().getBounds())&&innerNavigationScene(bounds).startsWith("通知面板／");}catch(RuntimeException ignored){return false;}
    }
    private void sampleShadeNavigation(NavigationColorView v,Rect bounds,Rect area,Rect[] nodes){
        if(Build.VERSION.SDK_INT<34||shadeNavSampling||pixelBusy||shadeNavAttempts>=3||!show("navigation_inner_pixel_align",false))return;
        long now=android.os.SystemClock.elapsedRealtime();if(now-shadeNavLastSample<1800L)return;
        final int epoch=shadeNavEpoch;
        if(!shadeNavValid(v,bounds,epoch))return;
        Rect window=new Rect();int id=shadeNavigationWindow(bounds,area,nodes,window);
        if(id<0)return;
        final Rect expected=new Rect(bounds),region=new Rect(area);
        final String key=shadeNavKey();
        final float density=getResources().getDisplayMetrics().density;
        if(density<.75f||density>6f)return;
        shadeNavSampling=true;shadeNavAttempts++;shadeNavLastSample=now;
        handler.postDelayed(()->{if(epoch==shadeNavEpoch&&shadeNavSampling){shadeNavSampling=false;shadeNavEpoch++;}},1400L);
        try{takeScreenshotOfWindow(id,getMainExecutor(),new AccessibilityService.TakeScreenshotCallback(){
            @Override public void onSuccess(AccessibilityService.ScreenshotResult result){
                android.hardware.HardwareBuffer buffer=result.getHardwareBuffer();
                android.graphics.Bitmap hw=null,bmp=null;
                try{
                    if(!shadeNavSampling||!shadeNavValid(v,expected,epoch)||!key.equals(shadeNavKey()))return;
                    Rect fresh=new Rect();if(shadeNavigationWindow(expected,region,nodes,fresh)!=id||!fresh.equals(window))return;
                    hw=android.graphics.Bitmap.wrapHardwareBuffer(buffer,result.getColorSpace());
                    if(hw==null||hw.getWidth()!=window.width()||hw.getHeight()!=window.height())return;
                    bmp=hw.copy(android.graphics.Bitmap.Config.ARGB_8888,false);if(bmp==null)return;
                    int radius=NativeNavigationMatcher.radius(density),side=radius*2+1;
                    int[][] crops=new int[3][side*side];
                    for(int k=0;k<3;k++){
                        int left=Math.round(nodes[k].exactCenterX())-window.left-radius,top=Math.round(nodes[k].exactCenterY())-window.top-radius;
                        int x=Math.max(0,left),y=Math.max(0,top),right=Math.min(bmp.getWidth(),left+side),bottom=Math.min(bmp.getHeight(),top+side);
                        if(right<=x||bottom<=y)return;
                        bmp.getPixels(crops[k],(y-top)*side+x-left,side,x,y,right-x,bottom-y);
                        for(int n=0;n<crops[k].length;n++){int q=crops[k][n],a=q>>>24;crops[k][n]=0xff000000|((((q>>>16)&255)*a/255)<<16)|((((q>>>8)&255)*a/255)<<8)|((q&255)*a/255);}
                    }
                    int[] match=NativeNavigationMatcher.match(crops,side,density);
                    if(match!=null&&shadeNavValid(v,expected,epoch)&&key.equals(shadeNavKey())){
                        shadeNavDelta=new int[]{match[0],match[1]};
                        if(shadeNavVerified.size()>=16)shadeNavVerified.remove(shadeNavVerified.keySet().iterator().next());
                        shadeNavVerified.put(key,shadeNavDelta);
                        handler.post(()->{if(shadeNavValid(v,expected,epoch))syncNavigationOverlay();});
                    }
                }catch(RuntimeException|OutOfMemoryError ignored){}
                finally{if(bmp!=null)bmp.recycle();if(hw!=null)hw.recycle();buffer.close();if(epoch==shadeNavEpoch)shadeNavSampling=false;}
            }
            @Override public void onFailure(int error){if(epoch==shadeNavEpoch)shadeNavSampling=false;}
        });}catch(RuntimeException ignored){if(epoch==shadeNavEpoch)shadeNavSampling=false;}
    }

    private void syncCoverSideNavigation(Rect screen, android.view.WindowInsets insets,
            android.view.WindowInsets actual, int navMode, boolean keyboard) {
        int nav=android.view.WindowInsets.Type.navigationBars();
        int tap=android.view.WindowInsets.Type.tappableElement();
        android.graphics.Insets bars=insets.getInsetsIgnoringVisibility(nav);
        android.graphics.Insets touch=insets.getInsetsIgnoringVisibility(tap);
        android.graphics.Insets live=insets.getInsets(tap);
        int side=bars.left>bars.right?-1:bars.right>bars.left?1:0;
        int width=side<0?bars.left:bars.right;
        int touchWidth=side<0?touch.left:touch.right;
        int liveWidth=side<0?live.left:live.right;
        if(keyboard || side==0 || width<dp(24) || width>dp(100) ||
                touchWidth<dp(16) || (navMode!=0 && !(navMode==-1 && navigationKnownThreeButton)) ||
                show("navigation_native_compare",false)) {
            navigationDiagnostic="外螢幕橫向｜未符合三鍵顯示條件";
            removeNavigationOverlay(); return;
        }
        Rect area=side<0?new Rect(screen.left,screen.top,screen.left+width,screen.bottom):
            new Rect(screen.right-width,screen.top,screen.right,screen.bottom);
        Rect[] nativeButtons=readSideNavigationBounds(area);
        boolean visible=insets.isVisible(nav) || (actual!=null && actual.isVisible(nav));
        if(nativeButtons==null && (!visible || liveWidth<dp(16))) {
            navigationDiagnostic="外螢幕橫向｜原廠導覽列未確認可見";
            removeNavigationOverlay(); return;
        }
        long sinceWake=navigationWakeAt<0?Long.MAX_VALUE:
            android.os.SystemClock.elapsedRealtime()-navigationWakeAt;
        if(sinceWake<opt("navigation_wake_settle_seconds",0,0,30)*1000L) {
            removeNavigationOverlay(); return;
        }
        float[] x=new float[3],y=new float[3];
        if(nativeButtons!=null) {
            for(int i=0;i<3;i++) {
                x[i]=nativeButtons[i].exactCenterX()-area.left;
                y[i]=nativeButtons[i].exactCenterY()-area.top;
            }
        } else {
            // Samsung cover landscape: evenly spaced side buttons, mirrored by edge.
            // This is a geometry estimate, not a verified native pixel measurement.
            boolean recentAtTop=(side<0)!=show("navigation_reverse",false);
            for(int i=0;i<3;i++) x[i]=width/2f;
            y[0]=area.height()*(recentAtTop?.22f:.78f);
            y[1]=area.height()*.5f;
            y[2]=area.height()*(recentAtTop?.78f:.22f);
        }
        int density=getResources().getDisplayMetrics().densityDpi;
        if(navigationOverlay==null || navigationSide!=side || navigationWidth!=width ||
                navigationHeight!=area.height() || navigationSideOriginX!=area.left ||
                navigationSideOriginY!=area.top || navigationDensityDpi!=density) {
            removeNavigationOverlay();
            NavigationColorView v=new NavigationColorView(this);
            configureSideNavigationView(v);
            v.setInnerAnchors(x,y);
            v.setInnerExpectedOrigin(area.left,area.top);
            applyNavigationColors(v);
            WindowManager.LayoutParams lp=new WindowManager.LayoutParams(width,area.height(),
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,PixelFormat.TRANSLUCENT);
            lp.setFitInsetsTypes(0);
            lp.gravity=Gravity.TOP|(side<0?Gravity.LEFT:Gravity.RIGHT);
            lp.x=0; lp.y=0;
            wm.addView(v,lp);
            navigationOverlay=v; navigationSide=side;
            navigationSideOriginX=area.left; navigationSideOriginY=area.top;
            navigationWidth=width; navigationHeight=area.height();
            navigationDensityDpi=density; navigationY=area.top-screen.top;
            v.addOnLayoutChangeListener((view,l,t,r,b,ol,ot,or,ob)->{
                if(navigationOverlay==v) v.invalidate();
            });
        } else {
            navigationOverlay.setInnerAnchors(x,y);
            navigationOverlay.setInnerExpectedOrigin(area.left,area.top);
        }
        boolean popupNative=applyPopupNavigationCenters(navigationOverlay,screen,area,true,null);
        navigationDiagnostic="外螢幕橫向｜"+(side<0?"左側":"右側")+"｜"+
            (popupNative?"浮窗原廠三鍵節點中心":nativeButtons!=null?"原廠節點定位":"側邊比例預估（非像素辨識）")+
            "｜圖層 "+area.toShortString()+"｜側邊不使用直向像素快取";
    }

    private void updateNavigationDisplayProfile(Rect bounds) {
        int w=bounds.width(),h=bounds.height();
        int profile=Math.min(w,h)>=dp(600)?0:(w>h?2:1);
        int previous=navigationDisplayProfile;
        if(previous==profile) return;
        navigationDisplayProfile=profile;
        final int generation=++coverRotationGeneration;
        if(previous!=2 || profile!=1 || !show("navigation_outer_pixel_align",false)) return;

        // Keep measured corrections, but do not treat pre-rotation measurements
        // or failed visible attempts as already verified in this portrait visit.
        // Invalidate callbacks tied to the old side overlay, if it still exists.
        removeNavigationOverlay();
        outerVerifiedWake.clear();
        outerVisibleAttemptWake.clear();
        outerWindowUnsupportedWake=-1;
        pixelAttemptKey=null; pixelAttemptView=null;
        pixelAttemptCount=0; pixelRetryNeeded=false;
        pixelPendingKey=null; pixelPendingView=null;
        pixelCurrentKey=null;
        pixelVisitGeneration++;
        if(pixelVisitIdentity!=null && pixelVisitIdentity.startsWith("outer:"))
            pixelVisitIdentity=null;
        outerPreflightKey=null; outerPreflightRetries=0;
        outerLastStatus=null;
        outerAlignmentStatus("橫向轉回直向｜保留已驗證座標，啟動重新對位");
        final Rect expected=new Rect(bounds);
        final int wake=navigationWakeSequence;
        // SystemUI may publish stale side insets immediately after rotation.
        // Bounded geometry checks only; existing opt-in and screenshot guards
        // still control sampling, and a successful match stops repeat captures.
        for(long delay:new long[]{350L,850L,1600L,3000L,4800L,6500L}) {
            handler.postDelayed(()->{
                if(generation!=coverRotationGeneration || wake!=navigationWakeSequence
                        || !connected || overlay==null || !canRender() || !isScreenInteractive()
                        || !show("navigation_color_enabled",false)
                        || !show("navigation_outer_pixel_align",false)) return;
                try {
                    android.app.KeyguardManager kg=(android.app.KeyguardManager)getSystemService(KEYGUARD_SERVICE);
                    if(kg!=null && kg.isKeyguardLocked()) return;
                    if(!expected.equals(wm.getCurrentWindowMetrics().getBounds())) return;
                    syncNavigationOverlay();
                } catch(RuntimeException ignored) {}
            },delay);
        }
    }

    private void syncNavigationOverlay() {
        if (Build.VERSION.SDK_INT < 30 || overlay == null || !hasServiceWindow
                || !canRender() || !show("navigation_color_enabled", false)) {
            navigationDiagnostic = "未啟用／狀態列未顯示／熄屏";
            removeNavigationOverlay(); return;
        }
        try {
            android.app.KeyguardManager keyguard =
                (android.app.KeyguardManager)getSystemService(KEYGUARD_SERVICE);
            android.os.PowerManager power = (android.os.PowerManager)getSystemService(POWER_SERVICE);
            if ((keyguard != null && keyguard.isKeyguardLocked()) ||
                    (power != null && !power.isInteractive())) {
                navigationDiagnostic = "鎖屏或熄屏";
                removeNavigationOverlay(); return;
            }
            android.view.WindowMetrics metrics = wm.getCurrentWindowMetrics();
            Rect bounds = metrics.getBounds();
            android.view.WindowInsets insets = metrics.getWindowInsets();
            android.view.WindowInsets actual = overlay.getRootWindowInsets();
            // Preserve the narrow display path. Wide mode has its own opt-in profile.
            int w = bounds.width(), h = bounds.height();
            updateNavigationDisplayProfile(bounds);
            int nav = android.view.WindowInsets.Type.navigationBars();
            int ime = android.view.WindowInsets.Type.ime();
            int bottom = insets.getInsetsIgnoringVisibility(nav).bottom;
            int tap = insets.getInsetsIgnoringVisibility(android.view.WindowInsets.Type.tappableElement()).bottom;
            boolean navVisible = insets.isVisible(nav);
            int liveTap = insets.getInsets(android.view.WindowInsets.Type.tappableElement()).bottom;
            int navMode = -1;
            try { navMode = Settings.Secure.getInt(getContentResolver(), "navigation_mode", -1); }
            catch (RuntimeException ignored) { }
            if (w >= dp(600)) navigationSawWide = true;
            boolean inner = Math.min(w,h) >= dp(600) && show("navigation_inner_enabled", false);
            boolean topNavVisible = actual != null && actual.isVisible(nav);
            boolean keyboard = insets.isVisible(ime) || (actual != null && actual.isVisible(ime));
            if (w > h && Math.min(w,h) < dp(600)) {
                syncCoverSideNavigation(bounds,insets,actual,navMode,keyboard);
                return;
            }
            if (navigationSide != 0) removeNavigationOverlay();
            boolean phoneButtons = w < dp(600) && w < h && bottom >= dp(24)
                && bottom <= dp(80) && tap >= dp(16);
            if (phoneButtons && navVisible && !keyboard && (navMode == 0 || navMode == -1))
                navigationKnownThreeButton = true;
            if (navMode > 0) navigationKnownThreeButton = false;
            // Samsung may keep reporting invisible after a wide-to-narrow transition.
            // Only allow the opt-out compatibility path for a narrow three-button layout,
            // with a known button mode (or previously confirmed mode if the setting is absent).
            boolean knownButtons = navMode == 0 || (navMode == -1 && navigationKnownThreeButton);
            boolean foldFallback = !navVisible && phoneButtons && !keyboard && knownButtons
                && show("navigation_fold_compat", true)
                && (liveTap >= dp(16) || navigationSawWide);
            String details = "螢幕 " + w + "x" + h + "｜底部 " + bottom
                + " px｜可點區 " + tap + " px｜系統導覽列 " + navVisible
                + "｜頂部視窗回報 " + topNavVisible + "｜鍵盤 " + keyboard
                + "｜模式 " + navMode + "｜即時可點區 " + liveTap
                + "｜曾有寬螢幕 " + navigationSawWide + "｜相容恢復 " + foldFallback;
            float[] innerX = null, innerY = null;
            boolean innerAllowed = false;
            boolean innerLauncherProfile = false;
            String pixelScene = null;
            int drawingHeight = bottom;
            if (inner) {
                // TEST139 FIX1: Samsung may report both navigation visibility flags false while
                // the live tappable bottom area still matches a real three-button bar.
                boolean innerVisibilityFallback = !navVisible && !topNavVisible && navMode==0
                    && !keyboard && bottom>=dp(24) && bottom<=dp(120)
                    && liveTap>=dp(16) && Math.abs(liveTap-bottom)<=dp(4);
                details += "｜內螢幕｜內屏可點區相容恢復 " + innerVisibilityFallback;
                if (!keyboard && (navMode==0 || navMode==-1) && bottom>=dp(24) && bottom<=dp(120) && tap>=dp(16)) {
                    Rect[] nativeButtons = readInnerNavigationBounds(bounds,bottom);
                    if (nativeButtons != null && !show("navigation_inner_manual",false)) {
                        innerX=new float[3]; innerY=new float[3];
                        for(int i=0;i<3;i++) {
                            innerX[i]=nativeButtons[i].exactCenterX()-bounds.left;
                            innerY[i]=nativeButtons[i].exactCenterY()-(bounds.bottom-bottom);
                        }
                        innerAllowed=true;
                        details += "｜內屏原廠節點定位 " + java.util.Arrays.toString(nativeButtons);
                    } else if(show("navigation_inner_manual",false) && navMode==0 && (navVisible || topNavVisible || innerVisibilityFallback)) {
                        innerX=new float[]{w*opt("navigation_inner_recent_percent",22,1,99)/100f,
                            w*opt("navigation_inner_home_percent",50,1,99)/100f,
                            w*opt("navigation_inner_back_percent",78,1,99)/100f};
                        innerY=new float[]{bottom/2f,bottom/2f,bottom/2f};
                        String scene = innerNavigationScene(bounds);
                        pixelScene = scene;
                        innerLauncherProfile = show("navigation_inner_launcher_profile",true)
                            && (scene.endsWith("三星主畫面") || scene.endsWith("主畫面浮窗預覽"));
                        // TEST118: remove the TEST117 forced right shift; independent optional tuning.
                        int innerShiftX = opt(innerLauncherProfile ? "navigation_inner_launcher_group_x"
                            : "navigation_inner_app_group_x",0,-48,48);
                        for (int i=0; i<3; i++) innerX[i] += innerShiftX;
                        // TEST119: general-app vertical calibration is independent of Home.
                        int appShiftY = innerLauncherProfile ? 0 : opt("navigation_inner_app_group_y",0,-48,48);
                        if (!innerLauncherProfile && appShiftY != 0) {
                            int extra = Math.min(h-bottom,dp(64));
                            drawingHeight = bottom+extra;
                            for (int i=0;i<3;i++) innerY[i] += extra+appShiftY;
                        }
                        if (innerLauncherProfile) {
                            // Extra transparent drawing area above the bar; all touches pass through.
                            int extra = dp(64);
                            drawingHeight = Math.min(h,bottom+extra);
                            extra = drawingHeight-bottom;
                            int shift = dp(opt("navigation_inner_launcher_vertical", -20, -40, 20));
                            String[] keyNames = {"recent","home","back"};
                            for(int i=0;i<3;i++) {
                                innerX[i] += opt("navigation_inner_launcher_"+keyNames[i]+"_x",0,-32,32);
                                innerY[i] += extra+shift
                                    + opt("navigation_inner_launcher_"+keyNames[i]+"_y",0,-32,32);
                            }
                        }
                        innerAllowed=Math.abs(innerX[0]-innerX[1])>=dp(32) &&
                            Math.abs(innerX[1]-innerX[2])>=dp(32) && Math.abs(innerX[0]-innerX[2])>=dp(32);
                        details += "｜內屏手動定位 " + innerAllowed
                            + "｜內屏場景 " + scene + "｜內屏配置 " + (innerLauncherProfile ? "主畫面校正" : "一般APP校正")
                            + "｜主畫面額外上下 " + (innerLauncherProfile
                                ? opt("navigation_inner_launcher_vertical",-20,-40,20) : 0) + " dp"
                            + "｜場景獨立水平補償 " + innerShiftX + " px"
                            + "｜一般APP上下補償 " + appShiftY + " px"
                            + "｜原廠節點 " + (nativeButtons == null ? "未公開" : java.util.Arrays.toString(nativeButtons))
                            + "｜繪製高度 " + drawingHeight + " px";
                    } else details += "｜內屏原廠節點未公開／手動模式未符合顯示條件";
                }
            }
            if (keyboard || (inner ? !innerAllowed : (!phoneButtons || (!navVisible && !foldFallback)))) {
                navigationDiagnostic = "暫停顯示｜" + details;
                removeNavigationOverlay(); return;
            }
            sampleNativeNavigation(bounds, bottom);
            if (!inner && !navVisible && show("navigation_outer_pixel_align",false) && outerNativeVisible(metrics))
                details += "｜外屏原廠三節點確認可見（系統Insets回報不一致）";
            // TEST109: isolate native glyphs without disabling the status bar or changing calibration.
            if (show("navigation_native_compare", false)) {
                navigationDiagnostic = "原廠三鍵比對模式（彩色三鍵暫停）｜" + details
                    + "｜未取得原廠按鍵實際繪製座標";
                removeNavigationOverlay();
                return;
            }
            // Optional settling interval, off by default. The native buttons remain usable.
            long sinceWake = navigationWakeAt < 0 ? Long.MAX_VALUE :
                android.os.SystemClock.elapsedRealtime() - navigationWakeAt;
            int settleMs = opt("navigation_wake_settle_seconds", 0, 0, 30)*1000;
            // The wide display can publish a temporary SystemUI layout just after unlock.
            // Keep the outer-screen behavior and user-selected longer wait unchanged.
            if (inner) settleMs = Math.max(settleMs, 350);
            if (sinceWake < settleMs) {
                navigationDiagnostic = "亮屏等待原廠版面穩定｜" + sinceWake + "/" + settleMs + " ms｜" + details;
                removeNavigationOverlay();
                return;
            }
            navigationDiagnostic = "符合顯示條件｜" + details;
            int y = h-drawingHeight;
            int densityDpi = getResources().getDisplayMetrics().densityDpi;
            if (navigationOverlay != null && navigationWidth==w &&
                    navigationHeight==drawingHeight && navigationY==y && navigationOverlayInner==inner) {
                if(inner) {
                    navigationOverlay.setInnerAnchors(innerX,innerY);
                    navigationOverlay.setInnerExpectedOrigin(bounds.left,bounds.bottom-drawingHeight);
                } else if (show("navigation_outer_pixel_align",false)) {
                    navigationOverlay.setInnerExpectedOrigin(bounds.left,bounds.bottom-drawingHeight);
                } else navigationOverlay.clearExpectedOrigin();
                if (navigationDensityDpi != densityDpi) {
                    navigationDensityDpi = densityDpi;
                    configureNavigationView(navigationOverlay);
                    navigationOverlay.requestLayout();
                }
                int[] location = new int[2];
                navigationOverlay.getLocationOnScreen(location);
                // A matching cached size does not guarantee a correct actual window.
                // TEST117: allow a second wide-display recovery if geometry moves again.
                if (wakeChecksPending && navigationRecoveryCount < (inner ? 2 : 1) &&
                        navigationOverlay.isLaidOut() &&
                        (Math.abs(location[0] - bounds.left) > 1 ||
                         Math.abs(location[1] - (bounds.bottom-drawingHeight)) > 1 ||
                         navigationOverlay.getWidth() != w ||
                         navigationOverlay.getHeight() != drawingHeight)) {
                    navigationRecoveryCount++;
                    removeNavigationOverlay();
                    syncNavigationOverlay();
                    return;
                }
                navigationDiagnostic = "圖層已存在（不代表系統可見）｜" + details
                    + "｜實際座標 " + location[0] + "," + location[1]
                    + "｜預期 Y " + (bounds.bottom-drawingHeight)
                    + "｜圖層尺寸 " + navigationOverlay.getWidth() + "x" + navigationOverlay.getHeight()
                    + "｜亮屏校正中 " + wakeChecksPending
                    + "｜亮屏重建次數 " + navigationRecoveryCount
                    + "｜密度 " + densityDpi
                    + "｜" + navigationOverlay.allCentersDiagnostic(location[0], location[1])
                    + "｜座標僅為彩色圖層，非三星原廠按鍵";
                Rect popupArea=new Rect(bounds.left,bounds.bottom-bottom,bounds.right,bounds.bottom);
                if(applyPopupNavigationCenters(navigationOverlay,bounds,popupArea,false,pixelScene)) {
                    navigationDiagnostic += "｜浮窗原廠三鍵節點中心";
                } else {
                    if (inner) queuePixelAlignment(navigationOverlay,pixelScene,bounds);
                    else queueOuterPixelAlignment(navigationOverlay,bounds,show("navigation_outer_pixel_align",false) && outerNativeVisible(metrics));
                    if(innerPopupPresent) navigationDiagnostic += "｜浮窗原廠節點未公開，沿用既有定位";
                }
                sampleNavigationWake(details, location);
                return;
            }
            removeNavigationOverlay();
            NavigationColorView v = new NavigationColorView(this);
            configureNavigationView(v,inner);
            if(inner) {
                v.setInnerAnchors(innerX,innerY);
                v.setInnerExpectedOrigin(bounds.left,bounds.bottom-drawingHeight);
            } else if (show("navigation_outer_pixel_align",false)) {
                v.setInnerExpectedOrigin(bounds.left,bounds.bottom-drawingHeight);
            }
            applyNavigationColors(v);
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(w,drawingHeight,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                    | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                    | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                    | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                    | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
            lp.setFitInsetsTypes(0);
            // Anchor to the bottom of the display instead of a stale absolute Y.
            lp.gravity=Gravity.BOTTOM|Gravity.LEFT;
            lp.x=0; lp.y=0;
            wm.addView(v,lp);
            navigationOverlay=v;
            navigationOverlayInner=inner;
            navigationWidth=w; navigationHeight=drawingHeight; navigationY=y;
            navigationDensityDpi=densityDpi;
            if (inner || show("navigation_outer_pixel_align",false)) {
                v.addOnLayoutChangeListener((view,l,t,r,b,ol,ot,or,ob) -> {
                    if (navigationOverlay == v) v.invalidate();
                });
            }
            navigationDiagnostic = "已建立圖層（不代表系統可見）｜" + details;
            Rect popupArea=new Rect(bounds.left,bounds.bottom-bottom,bounds.right,bounds.bottom);
            if(applyPopupNavigationCenters(v,bounds,popupArea,false,pixelScene)) {
                navigationDiagnostic += "｜浮窗原廠三鍵節點中心";
            } else {
                if (inner) queuePixelAlignment(v,pixelScene,bounds);
                else queueOuterPixelAlignment(v,bounds,show("navigation_outer_pixel_align",false) && outerNativeVisible(metrics));
                if(innerPopupPresent) navigationDiagnostic += "｜浮窗原廠節點未公開，沿用既有定位";
            }
        } catch (RuntimeException error) {
            navigationDiagnostic = "圖層建立失敗：" + error.getClass().getSimpleName();
            removeNavigationOverlay();
        }
    }

    private void removeOverlay() {
        removeNavigationOverlay();
        handler.removeCallbacks(deferredGeometryCheck);
        handler.removeCallbacks(lineNavigationSettle);
        lineEntryEpoch353++;lineEntryScheduled353=-10000L;lineFreshKey353="";lineFresh353=new int[9];lineVerifiedBase355=null;linePriorContrast357=null;lineRestoredNeedsCheck357=false;lineEntryAt354=-1;lineFirstVisible354=-1;
        geometryCheckPending = false;
        handler.removeCallbacks(statusTask);
        handler.removeCallbacks(rainbowTask);
        if (hasServiceWindow && overlay != null) {
            try { wm.removeView(overlay); } catch (Exception ignored) {}
        }
        hasServiceWindow = false;
        overlay = null;
        dateAndTime = null;
        lastBackgroundColor = Integer.MIN_VALUE;
        hourMinute = secondsView = dateView = weekdayView = networkType = null;
        airplaneIcon = alarmIcon = bluetoothIcon = soundIcon = nfcIcon = vpnIcon = dndIcon = null;
        wifiBars = cellBars = null;
        batteryIcon = null;
        if (Build.VERSION.SDK_INT >= 31 && telephonyManager != null && mobileCallback != null) {
            try { telephonyManager.unregisterTelephonyCallback(mobileCallback); } catch (Exception ignored) {}
        }
        mobileCallback = null;
        telephonyManager = null;
        overrideNetworkType = 0;
    }
    @Override public boolean onUnbind(Intent intent) {
        cleanup();
        return super.onUnbind(intent);
    }
    @Override public void onDestroy() { cleanup(); super.onDestroy(); }
    private void cleanup() {
        if(walletPortrait321!=null){walletPortrait321.close();walletPortrait321=null;}
        if(shadeText!=null){shadeText.close();shadeText=null;}
        if(panelLive!=null){panelLive.close();panelLive=null;}
        if (powerReceiverRegistered) {
            try { unregisterReceiver(powerReceiver); } catch (IllegalArgumentException ignored) {}
            powerReceiverRegistered = false;
        }
        if (connected) {
            connected = false;
            if (prefs != null) prefs.unregisterOnSharedPreferenceChangeListener(settingsListener);
            if (displayManager != null) displayManager.unregisterDisplayListener(displayListener);
        }
        handler.removeCallbacks(rebuildTask);
        handler.removeCallbacks(walletExit335);
        setWalletQuiet335(false);
        cancelWakeChecks();
        removeOverlay();
    }

    /** Draws cellular bars or Wi-Fi arcs; does not claim a signal strength if Android withholds RSSI. */
    private static final class SignalBars extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final boolean wifi;
        private int color = 0xFFFFFFFF;
        private int level;
        private RainbowGradient gradient;private float phase;
        void setGradient(RainbowGradient value,float offset){if(gradient==value&&phase==offset&&(value==null||!value.animated()))return;gradient=value;phase=offset;invalidate();}
        SignalBars(Context context, boolean wifi) { super(context); this.wifi = wifi; }
        void setLevel(int value) {
            int next = Math.max(0, Math.min(4, value));
            if (level != next) { level = next; invalidate(); }
        }
        void setColor(int c) { if (color != c) { color = c; invalidate(); } }
        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            canvas.save();
            canvas.scale(w / 24f, h / 24f);
            paint.setStrokeCap(Paint.Cap.ROUND);
            if (!wifi) {
                paint.setStyle(Paint.Style.FILL);
                for (int i = 0; i < 4; i++) {
                    if(gradient!=null)gradient.paint(paint,color,0,0,24,24,phase);else {paint.setShader(null);paint.setColor(color);}
                    paint.setAlpha(i < level ? 255 : 58);
                    float x = 2f + i * 5.2f;
                    float y = 18f - i * 4f;
                    canvas.drawRoundRect(x, y, x + 3.4f, 22f, 1f, 1f, paint);
                }
            } else {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(2.7f);
                for (int ring = 3; ring >= 1; ring--) {
                    if(gradient!=null)gradient.paint(paint,color,0,0,24,24,phase);else {paint.setShader(null);paint.setColor(color);}
                    paint.setAlpha(level >= ring + 1 ? 255 : 58);
                    float r = ring * 4.8f;
                    canvas.drawArc(new RectF(12f - r, 20f - r, 12f + r, 20f + r),
                        220f, 100f, false, paint);
                }
                paint.setStyle(Paint.Style.FILL);
                if(gradient!=null)gradient.paint(paint,color,0,0,24,24,phase);else {paint.setShader(null);paint.setColor(color);}
                paint.setAlpha(level > 0 ? 255 : 58);
                canvas.drawCircle(12f, 20f, 2f, paint);
            }
            paint.setStyle(Paint.Style.FILL);
            paint.setAlpha(255);paint.setShader(null);
            canvas.restore();
        }
    }

    /** Filled Samsung-like pill, battery percentage rendered INSIDE the outline. */
    static final class BatteryIcon extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Bitmap[] test30Bitmaps = new android.graphics.Bitmap[30];
        // TEST40: retain TEST39's existing bounds; also cache style 32's transparent margins.
        private final Rect[] test39VisibleBounds = new Rect[30];
        private int cat50ReferenceWidth = 0;
        private int level = -1;
        private int color = 0xFFFF8A80;
        private int numberColor = Color.WHITE;
        private RainbowGradient numberGradient;
        void setNumberGradient(RainbowGradient spec){
            if(numberGradient==spec&&(spec==null||!spec.animated()))return;
            numberGradient=spec;invalidate();
        }
        // Apply only while drawing the percentage glyphs; preserve all art,
        // charging effects, sizing, text alignment and existing shadow.
        private void drawPercentage(Canvas c,String value,float x,float baseline){
            RainbowGradient spec=numberGradient;
            if(spec==null||!spec.enabled()){c.drawText(value,x,baseline,paint);return;}
            float width=Math.max(1f,paint.measureText(value));
            float left=x;
            if(paint.getTextAlign()==Paint.Align.CENTER)left-=width/2f;
            else if(paint.getTextAlign()==Paint.Align.RIGHT)left-=width;
            Paint.FontMetrics fm=paint.getFontMetrics();
            spec.paint(paint,numberColor,left,baseline+fm.ascent,width,fm.descent-fm.ascent,0f);
            try{c.drawText(value,x,baseline,paint);}
            finally{paint.setShader(null);paint.setColor(numberColor);}
        }
        private int fillColor = 0xFFFF8A80;
        private boolean charging;
        private int fontSp = 18;
        private int style = 0;
        void setStyle(int s) { if (style != s) { style = s; invalidate(); } }
        BatteryIcon(Context context) { super(context); }
        void setBattery(int p, boolean c) {
            if (level != p || charging != c) { level = p; charging = c; invalidate(); }
        }
        void setColor(int c) { if (color != c) { color = c; invalidate(); } }
        void setNumberColor(int c) { if (numberColor != c) { numberColor = c; invalidate(); } }
        void setFillColor(int c) { if (fillColor != c) { fillColor = c; invalidate(); } }
        void setFontSp(int sp) { if (fontSp != sp) { fontSp = sp; invalidate(); } }
        // TEST6: distinct vector compositions for the twenty reference styles.
        // The artwork is drawn at normalized 200x100 coordinates, then scaled.
        private void shape(Canvas c, float l,float t,float r,float b,float rad,int color) {
            paint.setShader(null); paint.setStyle(Paint.Style.FILL); paint.setColor(color);
            c.drawRoundRect(l,t,r,b,rad,rad,paint);
        }
        private void gradient(Canvas c,float l,float t,float r,float b,float rad,int... colors) {
            paint.setStyle(Paint.Style.FILL); paint.setColor(Color.WHITE);
            paint.setShader(new android.graphics.LinearGradient(l,t,r,b,colors,null,android.graphics.Shader.TileMode.CLAMP));
            c.drawRoundRect(l,t,r,b,rad,rad,paint); paint.setShader(null);
        }
        private void ring(Canvas c,float x,float y,float radius,float thickness,int color) {
            paint.setShader(null); paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(thickness);paint.setColor(color);
            c.drawCircle(x,y,radius,paint);paint.setStyle(Paint.Style.FILL);
        }
        private void bolt(Canvas c,float x,float y,float size,int color) {
            Path b=new Path(); b.moveTo(x+size*.50f,y);b.lineTo(x+size*.14f,y+size*.53f);
            b.lineTo(x+size*.43f,y+size*.53f);b.lineTo(x+size*.31f,y+size);
            b.lineTo(x+size*.88f,y+size*.39f);b.lineTo(x+size*.56f,y+size*.39f);b.close();
            paint.setShader(null);paint.setStyle(Paint.Style.FILL);paint.setColor(color);c.drawPath(b,paint);
        }
        // TEST11: common full-width horizontal battery, preserves metallic ends and charge level.
        private int levelColor(float pct) {
            if (pct <= .20f) return 0xFFFF363B;
            float t = Math.min(1f,(pct-.20f)/.80f);
            // Red at 20%, blue at 100%, smoothly interpolated.
            return Color.rgb(Math.round(255*(1-t)+30*t),
                Math.round(54*(1-t)+165*t),Math.round(59*(1-t)+255*t));
        }
        private void drawHorizontalCell(Canvas c,float pct,int primary,int secondary,
                boolean rainbowLiquid,int colorCount,boolean lightning) {
            // Main silhouette spans nearly all the 200-unit view width.
            gradient(c,11,17,180,83,20,0xFF515D6B,0xFFF5FAFF,0xFF515D6B);
            gradient(c,21,22,172,78,14,0xFF172A42,secondary,0xFF10253B);
            c.save();c.clipRect(24,25,24+145*pct,75);
            if (rainbowLiquid) {
                // 26 closely spaced color bands based on the rainbow glass reference.
                for(int i=0;i<colorCount;i++) {
                    float left=24f+i*145f/colorCount;
                    float right=24f+(i+1)*145f/colorCount+0.5f;
                    float hue=(185f+i*300f/(colorCount-1))%360f;
                    paint.setShader(null);paint.setStyle(Paint.Style.FILL);
                    paint.setColor(Color.HSVToColor(new float[]{hue,.78f,.98f}));
                    c.drawRect(left,25,right,75,paint);
                }
                paint.setColor(0x88FFFFFF);
                for(int i=0;i<13;i++)c.drawCircle(32+(i*37)%132,33+(i*19)%37,1.6f+i%3,paint);
            } else {
                gradient(c,24,25,169,75,11,primary,secondary,primary);
            }
            c.restore();
            // Glossy reflection and chrome end caps.
            gradient(c,24,25,169,38,6,0xB8FFFFFF,0x22FFFFFF,0x00FFFFFF);
            gradient(c,11,17,26,83,8,0xFF48505D,0xFFEDF6FC,0xFF39434F);
            gradient(c,169,17,183,83,8,0xFF434B57,0xFFFAFFFF,0xFF3C4650);
            gradient(c,183,39,193,61,4,0xFF4D5964,0xFFE8F0F7,0xFF48505D);
            if (lightning) bolt(c,77,29,42,0xEEFFFFFF);
        }
        private boolean isTest51MetalCan() { return style == 18 || style == 19; }
        private float test51CanWidth(float w, float h) {
            return Math.max(1f, Math.min(w * .46f, h * .77f));
        }
        private void drawStyledBattery(Canvas canvas,float w,float h) {
            canvas.save();
            if (isTest51MetalCan()) {
                // Original artwork spans x=68..132 and y=3..91.
                // Map only that visible body to the left of the slot.
                float density = getResources().getDisplayMetrics().density;
                float sx = test51CanWidth(w,h) / 64f;
                float sy = h * .96f / 88f;
                canvas.translate(Math.min(density,w*.02f)-68f*sx, h*.02f-3f*sy);
                canvas.scale(sx,sy);
            } else if (style == 22) {
                // TEST32: keep 23's double-ring transform exactly unchanged.
                canvas.translate(w * 0.04f, h * 0.06f);
                canvas.scale(w * 0.92f / 200f, h * 0.88f / 100f);
            } else if (style == 31) {
                // TEST52: 120-unit gauge viewport, centered, uniform aspect.
                float scale = Math.min(w / 120f, h / 100f);
                canvas.translate(w / 2f, h / 2f);
                canvas.scale(scale, scale);
                canvas.translate(-100f, -50f);
            } else if (style == 16 || style == 23 || style == 32) {
                // Retain the original circular viewport for 17, 24 and 33.
                float scale = Math.min(w / 100f, h / 100f);
                canvas.translate(w / 2f, h / 2f);
                canvas.scale(scale, scale);
                canvas.translate(-100f, -50f);
            } else if (style == 37) {
                // TEST42: fill more of the 38th icon's horizontal slot.
                // Adjust only the outer canvas mapping, so the existing PNG,
                // percentage and charging perimeter still share one coordinate space.
                canvas.translate(w * 0.01f, h * 0.04f);
                canvas.scale(w * 0.98f / 200f, h * 0.92f / 100f);
            } else if (style >= 20 && style <= 39) {
                // TEST32: all other PNGs retain their existing safe-area transform.
                canvas.translate(w * 0.04f, h * 0.04f);
                canvas.scale(w * 0.92f / 200f, h * 0.92f / 100f);
            } else {
                canvas.scale(w / 200f, h / 100f);
            }
            // TEST15: move upright artwork toward the 4G label; the original
            // artwork was centered in a wide 200-unit drawing area.
            if (isUprightBatteryStyle(style) && !isTest51MetalCan()) canvas.translate(-36f, 0f);

if (style == 37) {
    // TEST32: remove the extra 115% zoom that clipped style 38.
    // The regular safe-area transform above now controls its dimensions.
}

Canvas c=canvas;
float pct=Math.max(0,Math.min(100,level))/100f;
            int cyan=0xFF4FE9FF,blue=0xFF168EFF, silver=0xFFDDEBF5;
            int green=0xFF80F645,pink=0xFFFF4BCF, gold=0xFFFFC954;
            int tint=followRainbow?color:cyan;
            // TEST30: use the approved V4 transparent PNGs for styles 21–40.
            // Keep the original 1–20 vector drawing code unchanged.
            if (style >= 20 && style <= 49) {
                int assetIndex = style - 20;
                if (test30Bitmaps[assetIndex] == null) {
                    int drawableId = getResources().getIdentifier(
                        "battery_" + (style + 1), "drawable", getContext().getPackageName());
                    if (drawableId != 0) {
                        try {
                            test30Bitmaps[assetIndex] =
                                android.graphics.BitmapFactory.decodeResource(getResources(), drawableId);
                        } catch (RuntimeException ignored) {
                            // TEST32: keep drawing instead of losing the whole icon.
                        }
                    }
                }
                android.graphics.Bitmap artwork = test30Bitmaps[assetIndex];
                if (artwork != null) {
                    paint.setShader(null);
                    paint.setStyle(Paint.Style.FILL);
                    paint.setAlpha(255);
                    paint.setColor(Color.WHITE);
                    // TEST39: apply transparent crop only to icons 24, 33 and 40.
                    boolean roundAsset = style == 22 || style == 23 || style == 31 || style == 32;
                    // TEST44: only these eight additional icons match 39's visible
                    // horizontal fill. IDs here are zero-based (21 -> 20).
                    boolean matchStyle39 = style == 20 || style == 21 || style == 22
                        || style == 24 || style == 26 || style == 30
                        || style == 35 || style == 36;
                    boolean correctedIcon = style == 23 || style == 32 || style == 39
                        || style == 31 || style == 37 || matchStyle39;
                    Rect src = null;
                    if (correctedIcon) {
                        if (test39VisibleBounds[assetIndex] == null) {
                            int aw = artwork.getWidth(), ah = artwork.getHeight();
                            int[] pixels = new int[aw * ah];
                            artwork.getPixels(pixels, 0, aw, 0, 0, aw, ah);
                            int minX = aw, minY = ah, maxX = -1, maxY = -1;
                            for (int yy = 0; yy < ah; yy++) {
                                for (int xx = 0; xx < aw; xx++) {
                                    if ((pixels[yy * aw + xx] >>> 24) > 12) {
                                        if (xx < minX) minX = xx;
                                        if (xx > maxX) maxX = xx;
                                        if (yy < minY) minY = yy;
                                        if (yy > maxY) maxY = yy;
                                    }
                                }
                            }
                            // TEST43: the original 38 PNG (1836 x 857) has
                            // about 24% combined horizontal transparent margin.
                            // Keep a 2.5% safety border around the visible glow.
                            if ((style == 37 || matchStyle39) && maxX >= minX && maxY >= minY) {
                                // TEST44: retain an extra 1.5% of PNG halo on
                                // the eight icons; 38 keeps its 2.5% safe edge.
                                float safePad = style == 37 ? 0.025f : 0.015f;
                                int padX = Math.max(1, Math.round((maxX - minX + 1) * safePad));
                                int padY = Math.max(1, Math.round((maxY - minY + 1) * safePad));
                                minX = Math.max(0, minX - padX);
                                maxX = Math.min(aw - 1, maxX + padX);
                                minY = Math.max(0, minY - padY);
                                maxY = Math.min(ah - 1, maxY + padY);
                            }
                            test39VisibleBounds[assetIndex] = (maxX >= minX && maxY >= minY)
                                ? new Rect(minX, minY, maxX + 1, maxY + 1)
                                : new Rect(0, 0, aw, ah);
                        }
                        src = test39VisibleBounds[assetIndex];
                    }
                    RectF bounds;
                    if (style >= 40 && style <= 49) {
                        // New 41-50 PNG reference images: preserve original aspect ratio.
                        float ratio46 = artwork.getWidth() / (float)Math.max(1, artwork.getHeight());
                        boolean vertical46 = style == 40 || style == 41 || style == 46 || style == 47;
                        boolean cat46 = style == 48 || style == 49;
                        float maxWidth46 = vertical46 ? 75f : (cat46 ? 99f : 194f);
                        float maxHeight46 = 94f;
                        float width46 = Math.min(maxWidth46, maxHeight46 * ratio46);
                        float height46 = width46 / Math.max(0.01f, ratio46);
                        float centerX46 = cat46 ? 60f : (vertical46 ? 87f : 100f);
                        bounds = new RectF(centerX46 - width46 / 2f,
                            50f - height46 / 2f, centerX46 + width46 / 2f,
                            50f + height46 / 2f);
                    } else if (style == 23 || style == 32) {
                        // 24 and 33: exact same 100x100 circle viewport as 17.
                        bounds = new RectF(50f, 0f, 150f, 100f);
                    } else if (style == 31) {
                        // TEST52: enlarge visible gauge by up to 20%,
                        // retaining the cropped PNG's native aspect ratio.
                        float gaugeRatio = src.width() / (float) Math.max(1, src.height());
                        float gaugeW = Math.min(120f, 98f * gaugeRatio);
                        float gaugeH = gaugeW / Math.max(.01f, gaugeRatio);
                        bounds = new RectF(100f - gaugeW * 0.5f, 50f - gaugeH * 0.5f,
                            100f + gaugeW * 0.5f, 50f + gaugeH * 0.5f);
                    } else if (matchStyle39) {
                        // TEST44: 39's visible image uses roughly 182/200
                        // horizontal drawing units at the same slider values.
                        // Render eight cropped PNGs into that same near-full
                        // width without stretching them over 15% horizontally.
                        float visibleRatio = src.width() / (float)Math.max(1, src.height());
                        float widthUnits = Math.min(186f, 96f * visibleRatio * 1.15f);
                        bounds = new RectF(100f - widthUnits / 2f, 2f,
                            100f + widthUnits / 2f, 98f);
                    } else if (style == 37) {
                        // TEST43: fit 38's trimmed visible body into the
                        // available width/height WITHOUT distorting its aspect
                        // ratio. Charging perimeter continues using the
                        // original unchanged drawing coordinates.
                        float ratio38 = src.width() / (float) Math.max(1, src.height());
                        float width38 = Math.max(1f, w * 0.98f);
                        float height38 = Math.max(1f, h * 0.92f);
                        float drawnWidth38 = Math.min(width38, height38 * ratio38);
                        float drawnHeight38 = drawnWidth38 / ratio38;
                        float unitsWidth38 = 200f * drawnWidth38 / width38;
                        float unitsHeight38 = 100f * drawnHeight38 / height38;
                        bounds = new RectF(100f - unitsWidth38 / 2f,
                            50f - unitsHeight38 / 2f,
                            100f + unitsWidth38 / 2f,
                            50f + unitsHeight38 / 2f);
                    } else if (style == 39) {
                        // 40: keep ears, paws and original PNG aspect ratio.
                        float ratio = src.width() / (float) Math.max(1, src.height());
                        float availW = Math.max(1f, w * 0.92f);
                        float availH = Math.max(1f, h * 0.92f);
                        float actualW = Math.min(availW, availH * ratio);
                        float actualH = actualW / ratio;
                        float destW = 200f * actualW / availW;
                        float destH = 100f * actualH / availH;
                        bounds = new RectF(100f - destW / 2f, 50f - destH / 2f,
                            100f + destW / 2f, 50f + destH / 2f);
                    } else if (roundAsset) {
                        float ratio = artwork.getWidth() / (float) artwork.getHeight();
                        float widthUnits = Math.min(100f * ratio, 188f);
                        float heightUnits = widthUnits / ratio;
                        bounds = new RectF(100f - widthUnits / 2f,
                            50f - heightUnits / 2f, 100f + widthUnits / 2f,
                            50f + heightUnits / 2f);
                    } else {
                        float ratio = artwork.getWidth() / (float) artwork.getHeight();
                        float widthUnits = Math.min(194f, 96f * ratio);
                        float heightUnits = widthUnits / ratio;
                        bounds = new RectF(100f - widthUnits / 2f,
                            50f - heightUnits / 2f, 100f + widthUnits / 2f,
                            50f + heightUnits / 2f);
                    }
                    c.drawBitmap(artwork, src, bounds, paint);
                } else if (style == 37) {
                    // TEST32: visible fallback when style 38 bitmap cannot load.
                    paint.setShader(null);
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(5f);
                    paint.setColor(0xFF21E8FF);
                    c.drawRoundRect(14f, 19f, 180f, 81f, 12f, 12f, paint);
                    paint.setColor(0xFFFF5CEC);
                    c.drawRoundRect(18f, 23f, 176f, 77f, 10f, 10f, paint);
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(0xFFFFFF33);
                    c.drawRoundRect(181f, 39f, 193f, 61f, 3f, 3f, paint);
                }
            } else switch(style) {
                case 0: // aurora wave capsule
                    gradient(c,9,15,179,84,30,0xFF104777,0xFF522FDD,0xFF1FADFC);
                    gradient(c,15,20,15+158*pct,79,25,0xFF31CBFF,0xFF7162FF,0xFF5F25C7);
                    paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(4);paint.setColor(tint);
                    c.drawRoundRect(8,13,181,86,28,28,paint);paint.setStyle(Paint.Style.FILL);
                    Path wave=new Path();wave.moveTo(34,56);wave.cubicTo(62,12,88,28,110,53);wave.cubicTo(132,79,153,66,171,45);
                    paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(3);paint.setColor(0xFFE1F6FF);c.drawPath(wave,paint);paint.setStyle(Paint.Style.FILL);
                    shape(c,184,39,194,60,4,tint);break;
                case 1: // V4.30 original: drawn by legacy onDraw branch
                    break;
                case 2: // five separate RGB cells
                    shape(c,9,16,181,84,12,0xFF182738);
                    int[] cells={0xFFFF428C,0xFFB24BFF,0xFF4685FF,0xFF31D9E4,0xFF27B38B};
                    for(int i=0;i<5;i++)shape(c,18+i*31,25,43+i*31,75,5,pct*5>i?cells[i]:0xFF28313A);
                    ring(c,185,50,1,1,cyan);shape(c,181,39,191,61,3,cyan);break;
                case 3: // TEST11: 26-tone horizontal rainbow liquid glass cylinder
                    drawHorizontalCell(c,pct,0xFF1EACFF,0xFFEE5CBA,true,26,false);
                    break;
                case 4: // gold beveled premium battery (provisional)
                    gradient(c,19,20,176,80,18,0xFF8A4C0E,0xFFFFE8A1,0xFFC38320,0xFF78440D);
                    gradient(c,29,28,29+137*pct,72,10,0xFFFFD64F,0xFFFFA925,0xFFB36C14);
                    shape(c,179,39,193,61,4,gold);break;
                case 5: // tilted transparent low charge glass
                    c.rotate(-15,100,50);gradient(c,62,10,139,90,18,0x55FFFFFF,0xAACAD9E8,0x55FFFFFF);
                    gradient(c,70,68,131,82,8,0xFFFF934F,0xFFFF4629);
                    paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(3);paint.setColor(silver);c.drawRoundRect(62,10,139,90,18,18,paint);paint.setStyle(Paint.Style.FILL);break;
                case 6: // blue rectangular battery with orange bolt
                    gradient(c,45,9,150,91,5,0xFF83F8FF,0xFF119DD7,0xFF38354C);
                    shape(c,84,2,111,10,2,silver);bolt(c,75,18,57,0xFFFF8B13);break;
                case 7: // tall glass plasma vessel
                    gradient(c,71,6,129,94,12,0xFF173452,0xFF19AFFF,0xFF10234F);
                    ring(c,100,8,23,4,0xFFB6DAF1);ring(c,100,92,23,4,0xFF70CFFF);
                    bolt(c,83,27,36,0xFF4FFFFF);break;
                case 8: // tilted horizontal rainbow glass cylinder
                    c.rotate(-16,100,50);gradient(c,25,24,169,76,17,0xFFFF4970,0xFFFFE546,0xFF45F26C,0xFF5762FF);
                    ring(c,27,50,24,6,silver);ring(c,171,50,24,6,0xFFB8C2D5);break;
                case 9: // segmented blue mechanical energy cylinder
                    gradient(c,23,23,171,78,13,0xFF0C4175,0xFF26CAFF,0xFF184C9A);
                    for(int i=0;i<4;i++)shape(c,48+i*27,25,50+i*27,76,1,0x885DCAFF);
                    shape(c,17,17,35,84,7,0xFF8E99AD);shape(c,165,17,183,84,7,0xFF7B8799);
                    bolt(c,83,28,34,0xFFFFCF22);break;
                case 10: // green glass cylinder
                    gradient(c,23,24,174,76,17,0xFFE7FFFF,0xFF73F445,0xFF32B940,0xFFD9FFFF);
                    shape(c,33,36,33+129*pct,64,8,0x9954E62D);
                    paint.setColor(0xCCFFFFFF);paint.setStrokeWidth(3);c.drawLine(40,32,155,32,paint);break;
                case 11: // TEST11: glossy pink lightning tube, level blue -> red
                    drawHorizontalCell(c,pct,levelColor(pct),0xFFFF48A9,false,0,true);
                    break;
                case 12: // vertical titanium can
                    gradient(c,66,12,134,88,15,0xFF3A445C,0xFF38C6F7,0xFF122C74,0xFF9AAABF);
                    gradient(c,65,10,135,26,12,0xFF64768B,0xFFF3F6FF,0xFF59697C);
                    gradient(c,65,74,135,90,12,0xFF5A6676,0xFFBFCBD8,0xFF29394A);break;
                case 13: // transparent upright rainbow liquid bubbles
                    gradient(c,68,11,132,89,13,0xFFCCD5DC,0xFF44F6EA,0xFFFFE96E,0xFFFF5CBD);
                    gradient(c,67,8,133,22,9,0xFF6D7583,0xFFE5F1F9,0xFF748294);
                    for(int i=0;i<8;i++)ring(c,83+(i*13)%36,32+(i*19)%48,2+(i%3),1,0xAAFFFFFF);break;
                case 14: // slender purple neon transparent tube
                    c.rotate(15,100,50);gradient(c,84,5,117,95,9,0xFF2A177C,0xFF62E7FF,0xFFFF63D9);
                    paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(4);paint.setColor(0xFFDA9DFF);
                    c.drawRoundRect(84,5,117,95,9,9,paint);paint.setStyle(Paint.Style.FILL);break;
                case 15: // blue bubble science can + dial
                    ring(c,100,50,47,2,0xFF8CA4BB);gradient(c,76,13,124,87,10,0xFF0C4B86,0xFF24C6FF,0xFF07518F);
                    gradient(c,75,10,125,23,8,0xFF68798B,0xFFDFEAF0,0xFF788C9D);
                    for(int i=0;i<8;i++)ring(c,87+(i*11)%27,29+(i*13)%48,2,1,0xAAFFFFFF);break;
                case 16: // rainbow dual neon rings
                    int[] rainbow={0xFFFF4977,0xFFFFCF35,0xFF42F48E,0xFF2ED8FF,0xFF9861FF};
                    for(int i=0;i<5;i++) {paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(7);
                        paint.setColor(rainbow[i]);c.drawArc(58,8,142,92,-90+i*72,70,false,paint);}
                    ring(c,100,50,34,2,0xFF7ACBFF);paint.setStyle(Paint.Style.FILL);break;
                case 17: // diagonal square metallic battery
                    c.rotate(-30,100,50);gradient(c,55,13,145,87,8,0xFF6C7C8C,0xFF24C6FF,0xFF066FAF);
                    shape(c,90,7,111,14,2,silver);shape(c,59,19,59+81*pct,78,5,0x7752D8FF);break;
                case 18: // TEST8: upright glass can, silver caps, red/orange/green energy
                    // Artwork follows the supplied cylindrical battery reference, rendered as vector.
                    gradient(c,72,12,128,88,10,0xFF386C4E,0xB0C6FFDC,0xFF2B865A,0xFFB5FFE0);
                    shape(c,78,20,122,81,7,0xC8172522);
                    if (pct > 0f) {
                        float top = 80f - 57f * pct;
                        c.save();c.clipRect(79,top,121,80);
                        gradient(c,79,20,121,80,5,0xFF70F33D,0xFFFFB728,0xFFEA4A32);
                        c.restore();
                    }
                    gradient(c,68,9,132,23,8,0xFF68767A,0xFFF7FFFD,0xFF7B8A8A,0xFFBCC6C5);
                    gradient(c,86,3,114,13,4,0xFF536367,0xFFFAFFFF,0xFF5B6869);
                    gradient(c,69,79,131,91,7,0xFF677477,0xFFE7F0EE,0xFF667476);
                    paint.setColor(0x77FFFFFF);paint.setStrokeWidth(2);c.drawLine(79,26,79,76,paint);
                    for(int i=0;i<3;i++) {
                        float yy=36+i*16;
                        paint.setColor(0x9954FF2D);c.drawCircle(100,yy,3,paint);
                    }
                    break;
                case 19: // TEST8: upright chrome can with four level-dependent colors
                    gradient(c,72,13,128,87,8,0xFF3A4047,0xFF7E909A,0xFF202B34,0xFF86949B);
                    shape(c,77,21,123,81,3,0xFF13191D);
                    int liquid = level <= 20 ? 0xFFFF4238 : level <= 50 ? 0xFFFF9836
                        : level <= 85 ? 0xFFB2F538 : 0xFF30BFFF;
                    if(pct>0) {
                        float top=80-58*pct;
                        shape(c,78,top,122,80,2,liquid);
                        paint.setColor(0x66FFFFFF);paint.setStrokeWidth(2);c.drawLine(80,top+1,119,top+1,paint);
                    }
                    gradient(c,69,11,131,23,5,0xFF5B6269,0xFFF5FAFC,0xFF68717A);
                    shape(c,88,5,112,13,3,0xFFD7E0E3);
                    gradient(c,69,79,131,89,5,0xFF59616A,0xFFEDF4F7,0xFF606A73);
                    break;

                // TEST25: original vector interpretations of classic 3Minit-era styles.
                // 21-40 (zero-based 20-39). No copyrighted icon files are embedded.
                case 20: case 21: case 22: case 30: case 31: case 32: {
                    int segments = style == 21 ? 12 : style == 31 ? 16 : 8;
                    float radius = style == 22 ? 38f : 36f;
                    ring(c,100,50,43,3,0xFF8BB7D4);
                    for (int i=0;i<segments;i++) {
                        float start=-90f+i*360f/segments;
                        float hue=(style==30||style==31)?(i*360f/segments):style==32?195f:205f;
                        int col=Color.HSVToColor(new float[]{hue,.78f,1f});
                        paint.setShader(null);
                        paint.setColor(i < Math.ceil(pct*segments)?col:0xFF293648);
                        paint.setStyle(Paint.Style.STROKE);
                        paint.setStrokeWidth(style==31?7f:10f);
                        c.drawArc(100-radius,50-radius,100+radius,50+radius,start,360f/segments-5f,false,paint);
                    }
                    paint.setStyle(Paint.Style.FILL);
                    if(style==22||style==32)bolt(c,100,28,22,0xFFFFFFFF);
                    break;
                }
                case 23: { // 24: blue glass bubble
                    gradient(c,59,7,141,93,40,0xFF03152B,0xFF0378C9,0xFF75F3FF);
                    ring(c,100,50,42,3,0xFFB9F6FF);
                    for(int i=0;i<9;i++)ring(c,72+(i*17)%55,22+(i*23)%56,3+i%4,1,0x99FFFFFF);
                    break;
                }
                case 24: { // 25: Android robot
                    paint.setShader(null);paint.setColor(0xFF90F22A);paint.setStyle(Paint.Style.FILL);
                    c.drawArc(65,4,135,62,180,180,false,paint);
                    shape(c,65,35,135,76,7,0xFF90F22A);
                    shape(c,49,39,61,74,6,0xFF90F22A);shape(c,139,39,151,74,6,0xFF90F22A);
                    shape(c,77,74,88,93,4,0xFF90F22A);shape(c,112,74,123,93,4,0xFF90F22A);
                    ring(c,84,28,2,2,Color.WHITE);ring(c,116,28,2,2,Color.WHITE);
                    break;
                }
                case 25: case 26: case 27: case 28: case 29:
                case 33: case 34: case 35: case 36: case 37: case 38: case 39: {
                    int primary=0xFF17D7FF, secondary=0xFF11549A;
                    if(style==29||style==36){primary=0xFF82F63B;secondary=0xFF176B39;}
                    if(style==33||style==34){primary=0xFFBC5DFF;secondary=0xFF2639B5;}
                    if(style==35){primary=0xFF74E7FF;secondary=0xFF793BFF;}
                    if(style==38){primary=0xFFEA4646;secondary=0xFF35343C;}
                    if(style==39){primary=0xFFFF8BDD;secondary=0xFF6E2CCF;}
                    gradient(c,12,18,181,82,16,0xFF43566D,0xFFDAF7FF,0xFF354559);
                    gradient(c,20,24,173,76,11,0xFF0B1831,secondary,0xFF0B1527);
                    c.save();c.clipRect(22,26,22+148*pct,74);
                    if(style==37){
                        for(int i=0;i<7;i++)shape(c,22+i*22,26,45+i*22,74,2,
                            Color.HSVToColor(new float[]{i*50f,.9f,1f}));
                    } else gradient(c,22,26,170,74,9,primary,secondary,primary);
                    c.restore();
                    shape(c,183,40,193,60,4,primary);
                    if(style==25||style==36){
                        for(int i=0;i<7;i++)shape(c,28+i*20,30,30+i*20,70,1,0x88FFFFFF);
                    }
                    if(style==26){
                        for(int i=0;i<12;i++)ring(c,35+(i%6)*25,37+(i/6)*26,7,1,0x6689F9FF);
                    }
                    if(style==27){
                        Path ecg=new Path();ecg.moveTo(27,52);ecg.lineTo(65,52);
                        ecg.lineTo(76,30);ecg.lineTo(91,70);ecg.lineTo(104,43);
                        ecg.lineTo(116,52);ecg.lineTo(165,52);
                        paint.setShader(null);paint.setColor(Color.WHITE);paint.setStrokeWidth(3);
                        paint.setStyle(Paint.Style.STROKE);c.drawPath(ecg,paint);
                        paint.setStyle(Paint.Style.FILL);
                    }
                    if(style==28||style==34){
                        Path wave2=new Path();wave2.moveTo(23,54);wave2.cubicTo(62,18,103,82,172,45);
                        paint.setShader(null);paint.setStyle(Paint.Style.STROKE);
                        paint.setStrokeWidth(4);paint.setColor(0xBFFFFFFF);
                        c.drawPath(wave2,paint);paint.setStyle(Paint.Style.FILL);
                    }
                    if(style==29||style==33)bolt(c,124,30,34,0xFFFFFFA0);
                    if(style==35){
                        Path facet=new Path();facet.moveTo(20,25);facet.lineTo(56,12);
                        facet.lineTo(141,12);facet.lineTo(180,42);facet.lineTo(154,80);
                        paint.setShader(null);paint.setColor(0x77FFFFFF);
                        paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(2);
                        c.drawPath(facet,paint);paint.setStyle(Paint.Style.FILL);
                    }
                    if(style==38)for(int i=0;i<18;i++){
                        paint.setShader(null);paint.setColor(0x448A99A7);paint.setStrokeWidth(1);
                        c.drawLine(20+i*9,25,45+i*9,76,paint);
                    }
                    if(style==39){
                        Path ears=new Path();ears.moveTo(55,22);ears.lineTo(62,3);ears.lineTo(82,19);
                        ears.moveTo(120,19);ears.lineTo(139,3);ears.lineTo(147,22);
                        paint.setShader(null);paint.setColor(0xFFFFB7EF);
                        paint.setStrokeWidth(4);paint.setStyle(Paint.Style.STROKE);
                        c.drawPath(ears,paint);paint.setStyle(Paint.Style.FILL);
                    }
                    break;
                }
            }
            // TEST16: draw percentage in screen pixels after restoring the canvas.
            // This prevents horizontal and ring styles from shrinking the text
            // together with the normalized 200x100 battery artwork.
            if (charging && (style < 20 || style == 37)) {
                float phase = (System.currentTimeMillis() % 1050L) / 1050f;
                paint.setShader(null); paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeCap(Paint.Cap.ROUND);
                
if (style == 37) {
    float perimeter = 2f * (170f + 56f);
    float head = phase * perimeter;
    float segment = 52f;

    paint.setShader(null);
    paint.setStyle(Paint.Style.STROKE);
    paint.setStrokeWidth(5f);
    paint.setStrokeCap(Paint.Cap.ROUND);

    android.graphics.Path frame = new android.graphics.Path();
    frame.addRoundRect(15f, 19f, 185f, 81f,
            10f, 10f, android.graphics.Path.Direction.CW);

    android.graphics.PathMeasure measure =
            new android.graphics.PathMeasure(frame, false);
    float length = measure.getLength();

    int[] rainbow = {
            0xFFFF3333, 0xFFFFCC00, 0xFF33FF66,
            0xFF00DDFF, 0xFF4466FF, 0xFFFF44EE
    };

    for (int i = 0; i < 36; i++) {
        float start = (head + i * segment / 36f) % length;
        float end = start + segment / 36f;
        android.graphics.Path part = new android.graphics.Path();

        if (end <= length) {
            measure.getSegment(start, end, part, true);
        } else {
            measure.getSegment(start, length, part, true);
            measure.getSegment(0f, end - length, part, true);
        }

        paint.setColor(rainbow[i % rainbow.length]);
        c.drawPath(part, paint);
    }

} else if (style == 16) {
                    float start = -90f + phase * 360f;
                    paint.setColor(0xB000E8FF);paint.setStrokeWidth(12f);
                    c.drawArc(58,8,142,92,start,85f,false,paint);
                    paint.setColor(Color.WHITE);paint.setStrokeWidth(5f);
                    c.drawArc(58,8,142,92,start+10f,55f,false,paint);
                } else if (isUprightBatteryStyle(style)) {
                    // Light runs vertically inside the upright glass, not in a side ring.
                    float yy = 26f + 49f * phase;
                    paint.setStrokeWidth(8f);paint.setColor(0xB000E8FF);
                    c.drawLine(91f,yy,109f,yy,paint);
                    paint.setStrokeWidth(3f);paint.setColor(Color.WHITE);
                    c.drawLine(93f,yy,107f,yy,paint);
                } else {
                    float xx=29f+132f*phase;
                    paint.setStrokeWidth(13f);paint.setColor(0xB000E8FF);
                    c.drawLine(xx,31f,xx,70f,paint);
                    paint.setStrokeWidth(5f);paint.setColor(Color.WHITE);
                    c.drawLine(xx,34f,xx,67f,paint);
                }
                paint.setStrokeCap(Paint.Cap.BUTT);
                paint.setStyle(Paint.Style.FILL);paint.setAlpha(255);
            }
            // TEST33: charging highlight for imported 21–40 artwork.
            // Retain style 38's original rainbow perimeter animation unchanged.
            if (charging && style >= 20 && style <= 39 && style != 37) {
                float phase33 = (System.currentTimeMillis() % 1400L) / 1400f;
                float pulse33 = 0.5f + 0.5f * (float)Math.sin(phase33 * Math.PI * 2.0);
                boolean round33 = style == 22 || style == 23 || style == 31 || style == 32;
                paint.setShader(null);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeCap(Paint.Cap.ROUND);
                paint.setStrokeWidth(round33 ? 3.2f : 3.8f);
                paint.setColor(Color.argb(90 + Math.round(145f * pulse33), 65, 235, 255));
                if (round33) {
                    // Keep 32's charging sweep proportional to its larger gauge.
                    float radius33 = style == 31 ? 44.4f : 37f;
                    c.drawArc(100f-radius33, 50f-radius33, 100f+radius33,
                        50f+radius33, -90f + phase33 * 360f, 90f, false, paint);
                } else {
                    float sweep33 = 35f + phase33 * 115f;
                    c.drawLine(sweep33, 18f, sweep33 + 20f, 18f, paint);
                    c.drawLine(sweep33, 82f, sweep33 + 20f, 82f, paint);
                }
                paint.setStyle(Paint.Style.FILL);
                paint.setAlpha(255);
            }
            // TEST46: dynamic charge light only for the 10 newly imported icons.
            if (charging && style >= 40 && style <= 49) {
                float phase46 = (System.currentTimeMillis() % 1250L) / 1250f;
                paint.setShader(null);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeCap(Paint.Cap.ROUND);
                paint.setStrokeWidth(3f);
                paint.setColor(Color.argb(100 + Math.round(125f *
                    (0.5f + 0.5f * (float)Math.sin(phase46 * Math.PI * 2f))),
                    72, 225, 255));
                if (style == 40 || style == 41 || style == 46 || style == 47) {
                    c.drawLine(55f, 5f + phase46 * 88f, 77f,
                        5f + phase46 * 88f, paint);
                } else {
                    float xx46 = 23f + phase46 * 145f;
                    c.drawLine(xx46, 12f, xx46 + 14f, 12f, paint);
                    c.drawLine(xx46, 88f, xx46 + 14f, 88f, paint);
                }
                paint.setStyle(Paint.Style.FILL);
                paint.setAlpha(255);
            }
            paint.setShader(null);paint.setStyle(Paint.Style.FILL);canvas.restore();
            // TEST16: shared percentage rendering for all custom styles,
            // including horizontal batteries and style 17 (index 16) rings.
            paint.setShader(null);
            paint.setStyle(Paint.Style.FILL);
            paint.setTypeface(android.graphics.Typeface.create(
                "sans-serif", android.graphics.Typeface.BOLD));
            paint.setColor(numberColor);
            String value = level < 0 ? "--" : level + "%";
            float textPx = fontSp * getResources().getDisplayMetrics().scaledDensity;
            paint.setTextSize(textPx);
            boolean upright = isUprightBatteryStyle(style) || style == 48 || style == 49;
            float textX;
            float maxTextWidth;
            if (isTest51MetalCan()) {
                float density = getResources().getDisplayMetrics().density;
                float pad = Math.min(density,w*.02f);
                paint.setTextAlign(Paint.Align.LEFT);
                textX = pad + test51CanWidth(w,h) + Math.min(2f*density,w*.06f);
                maxTextWidth = Math.max(1f,w-textX-pad);
            } else if (upright) {
                paint.setTextAlign(Paint.Align.RIGHT);
                textX = w - 1f;
                maxTextWidth = Math.max(1f, w - 2f);
            } else {
                paint.setTextAlign(Paint.Align.CENTER);
                // TEST17: ring percentage stays centered; allow up to 90% of view width so the font slider remains effective.
                // The ring has its percentage in the circular center.
                // Other horizontal styles use the center of their main body.
                textX = w * ((style == 16 || style == 20 || style == 21 || style == 22 || style == 23 || style == 30 || style == 31 || style == 32) ? 0.50f : 0.525f);
                maxTextWidth = Math.max(1f, w * ((style == 16 || style == 20 || style == 21 || style == 22 || style == 23 || style == 30 || style == 31 || style == 32) ? 0.90f : 0.70f));
            }
            float measured = paint.measureText(value);
            if (measured > maxTextWidth) {
                paint.setTextSize(textPx * maxTextWidth / measured);
            }
            Paint.FontMetrics fm = paint.getFontMetrics();
            float baseline = h * (upright && !isTest51MetalCan() ? 0.62f : 0.50f)
                - (fm.ascent + fm.descent) / 2f;
            paint.setShadowLayer(1f, 0, 1f, Color.BLACK);
            drawPercentage(canvas,value,textX,baseline);
            paint.clearShadowLayer();
            if (charging && style != 1 && getVisibility() == View.VISIBLE) postInvalidateDelayed(60);
        }
        // TEST46: transparent cat artwork; keep the original battery and kitten only.
        // Render in physical pixels to avoid stretching the cat on fold/unfold.
        // TEST47: independent compact vertical battery + percent, only 41/42/47/48.
        private void drawTest47Upright(Canvas c, float w, float h) {
            int index = style - 20;
            android.graphics.Bitmap art = test30Bitmaps[index];
            if (art == null) {
                int id = getResources().getIdentifier("battery_" + (style + 1),
                    "drawable", getContext().getPackageName());
                if (id != 0) {
                    art = android.graphics.BitmapFactory.decodeResource(getResources(), id);
                    test30Bitmaps[index] = art;
                }
            }
            if (art == null) return;
            Rect src = test39VisibleBounds[index];
            if (src == null) {
                int aw = art.getWidth(), ah = art.getHeight();
                int[] pixels = new int[aw * ah];
                art.getPixels(pixels,0,aw,0,0,aw,ah);
                int x0=aw,y0=ah,x1=-1,y1=-1;
                for(int yy=0; yy<ah; yy++) for(int xx=0; xx<aw; xx++) {
                    if((pixels[yy*aw+xx] >>> 24)>16) {
                        x0=Math.min(x0,xx); y0=Math.min(y0,yy);
                        x1=Math.max(x1,xx); y1=Math.max(y1,yy);
                    }
                }
                src = x1>=x0 && y1>=y0
                    ? new Rect(Math.max(0,x0-1),Math.max(0,y0-1),
                        Math.min(aw,x1+2),Math.min(ah,y1+2))
                    : new Rect(0,0,aw,ah);
                test39VisibleBounds[index]=src;
            }
            float density=getResources().getDisplayMetrics().density;
            float gap=Math.min(2f*density,w*.06f);
            float pad=Math.min(density,w*.025f);
            float imageH=h*.98f;
            float ratio=src.width()/(float)Math.max(1,src.height());
            // Increase visual body width by 18%; preserve full height and no clipping.
            float imageW=Math.min(w*.44f,imageH*ratio*1.18f);
            imageW=Math.min(imageW,Math.max(1f,w-2*pad-gap-w*.36f));
            String value=level<0?"--":level+"%";
            paint.setShader(null); paint.clearShadowLayer();
            paint.setStyle(Paint.Style.FILL);
            paint.setTypeface(android.graphics.Typeface.create("sans-serif",android.graphics.Typeface.BOLD));
            paint.setTextAlign(Paint.Align.LEFT);
            float size=Math.min(fontSp*getResources().getDisplayMetrics().scaledDensity,h*.78f);
            paint.setTextSize(Math.max(1f,size));
            float available=Math.max(1f,w-2*pad-gap-imageW);
            float measured=paint.measureText(value);
            if(measured>available) paint.setTextSize(Math.max(1f,size*available/measured));
            float textW=paint.measureText(value);
            float left=Math.max(pad,(w-imageW-gap-textW)*.5f);
            float top=(h-imageH)*.5f;
            RectF dst=new RectF(left,top,left+imageW,top+imageH);
            paint.setColor(Color.WHITE); paint.setAlpha(255); paint.setFilterBitmap(true);
            c.drawBitmap(art,src,dst,paint);
            if(charging) {
                float phase=(System.currentTimeMillis()%1250L)/1250f;
                float y=top+imageH*(.17f+.66f*phase);
                paint.setStrokeWidth(Math.max(1f,imageH*.045f));
                paint.setStrokeCap(Paint.Cap.ROUND);
                paint.setColor(0xB0FFFFFF);
                c.drawLine(left+imageW*.20f,y,left+imageW*.80f,y,paint);
                paint.setStrokeCap(Paint.Cap.BUTT);
                if(getVisibility()==View.VISIBLE) postInvalidateDelayed(60);
            }
            paint.setColor(numberColor);
            Paint.FontMetrics fm=paint.getFontMetrics();
            paint.setShadowLayer(1f,0f,1f,Color.BLACK);
            drawPercentage(c,value,left+imageW+gap,h*.5f-(fm.ascent+fm.descent)*.5f);
            paint.clearShadowLayer();
        }
        // TEST48: transparent kitten artwork, no background or fixed percentage.
        private android.graphics.Bitmap getCatArt(int index) {
            android.graphics.Bitmap art = test30Bitmaps[index];
            if (art == null) {
                int id = getResources().getIdentifier("battery_" + (index + 21),
                        "drawable", getContext().getPackageName());
                if (id != 0) {
                    art = android.graphics.BitmapFactory.decodeResource(getResources(), id);
                    test30Bitmaps[index] = art;
                }
            }
            return art;
        }
        private Rect getCatBounds(int index, android.graphics.Bitmap art) {
            Rect src=test39VisibleBounds[index];
            if(src==null){
                int iw=art.getWidth(), ih=art.getHeight();
                int[] pixels=new int[iw*ih];
                art.getPixels(pixels,0,iw,0,0,iw,ih);
                int x0=iw,y0=ih,x1=-1,y1=-1;
                for(int yy=0;yy<ih;yy++) for(int xx=0;xx<iw;xx++){
                    if((pixels[yy*iw+xx]>>>24)>16){
                        x0=Math.min(x0,xx); y0=Math.min(y0,yy);
                        x1=Math.max(x1,xx); y1=Math.max(y1,yy);
                    }
                }
                src=x1>=x0 && y1>=y0
                    ? new Rect(Math.max(0,x0-1),Math.max(0,y0-1),
                        Math.min(iw,x1+2),Math.min(ih,y1+2))
                    : new Rect(0,0,iw,ih);
                test39VisibleBounds[index]=src;
            }
            return src;
        }
        // Calculate the same artwork/text size as TEST50 using its original
        // reference slot. The live layout then drops unused right-side space.
        private float cat50ArtworkWidth(float referenceW,float h,float ratio){
            float density=getResources().getDisplayMetrics().density;
            float oldGap=Math.min(2f*density,referenceW*.06f);
            float pad=Math.min(density*.5f,referenceW*.02f);
            return Math.min(Math.min(referenceW-2*pad,h*.98f*ratio),
                Math.max(1f,(referenceW-12f*density)*.64f-oldGap));
        }
        private float cat50MaxTextWidth(float referenceW,float artworkW) {
            float density=getResources().getDisplayMetrics().density;
            float oldGap=Math.min(2f*density,referenceW*.06f);
            float pad=Math.min(density*.5f,referenceW*.02f);
            return Math.max(1f,referenceW-2*pad-artworkW-oldGap);
        }
        private int compactCat50Width(int referenceW,int h) {
            cat50ReferenceWidth=referenceW;
            android.graphics.Bitmap art=getCatArt(29);
            if(art==null || h<=0) return referenceW;
            Rect src=getCatBounds(29,art);
            float ratio=src.width()/(float)Math.max(1,src.height());
            float aw=cat50ArtworkWidth(referenceW,h,ratio);
            float density=getResources().getDisplayMetrics().density;
            float gap=Math.min(density,referenceW*.06f);
            float pad=Math.min(density*.5f,referenceW*.02f);
            Paint measure=new Paint(Paint.ANTI_ALIAS_FLAG);
            measure.setTypeface(android.graphics.Typeface.create("sans-serif",android.graphics.Typeface.BOLD));
            measure.setTextSize(100f);
            float fraction=.48f+.52f*Math.max(0f,Math.min(1f,(fontSp-7f)/15f));
            float textWidth=0f;
            // Reserve for 0..100% without rebuilding on each battery broadcast.
            for(String sample:new String[]{"88%","100%","8%","--"}){
                Rect glyph=new Rect();
                measure.getTextBounds(sample,0,sample.length(),glyph);
                float rw=Math.max(1f,measure.measureText(sample));
                float rh=Math.max(1f,glyph.height());
                float factor=Math.min(cat50MaxTextWidth(referenceW,aw)/rw,h*.52f/rh);
                textWidth=Math.max(textWidth,rw*factor*fraction);
            }
            return Math.min(referenceW,Math.max(1,(int)Math.ceil(aw+gap+textWidth+2*pad+1f)));
        }
        private void resizeCat50ForFont(){
            if(style!=49 || cat50ReferenceWidth<=0 || getLayoutParams()==null) return;
            android.view.ViewGroup.LayoutParams lp=getLayoutParams();
            int next=compactCat50Width(cat50ReferenceWidth,lp.height);
            if(lp.width!=next){lp.width=next;setLayoutParams(lp);}
        }
        private void drawTransparentCatBattery(Canvas c, float w, float h) {
            int index = style - 20;
            android.graphics.Bitmap art=getCatArt(index);
            if(art==null) return;
            Rect src=getCatBounds(index,art);
            boolean embedded=style==48;
            float density=getResources().getDisplayMetrics().density;
            float referenceW=!embedded && cat50ReferenceWidth>0 ? cat50ReferenceWidth : w;
            float gap=Math.min((embedded?2f:1f)*density,w*.06f);
            float pad=Math.min(density*.5f,w*.02f);
            float ratio=src.width()/(float)Math.max(1,src.height());
            float aw=embedded ? Math.min(w-2*pad,h*.98f*ratio)
                : cat50ArtworkWidth(referenceW,h,ratio);
            float ah=aw/ratio;
            String value=level<0?"--":level+"%";
            paint.setShader(null); paint.clearShadowLayer();
            paint.setStyle(Paint.Style.FILL);
            paint.setTypeface(android.graphics.Typeface.create("sans-serif",android.graphics.Typeface.BOLD));
            paint.setTextAlign(Paint.Align.CENTER);
            // TEST50: fit the maximum font once, then scale within that
            // range. Never clamp individual slider steps or squeeze glyphs.
            // 49's mid-range is intentionally larger; 50 has a dedicated
            // right-hand text area, separate from the kitten.
            float maxTextWidth=embedded ? aw*.61f : cat50MaxTextWidth(referenceW,aw);
            float maxGlyphHeight=embedded ? ah*.29f : h*.52f;
            paint.setTextSize(100f);
            Rect sampleBounds=new Rect();
            paint.getTextBounds(value,0,value.length(),sampleBounds);
            float referenceWidth=Math.max(1f,paint.measureText(value));
            float referenceHeight=Math.max(1f,sampleBounds.height());
            float maxSize=100f*Math.min(maxTextWidth/referenceWidth,maxGlyphHeight/referenceHeight);
            float slider=Math.max(0f,Math.min(1f,(fontSp-7f)/15f));
            float fraction=embedded
                ? .66f+.34f*(float)Math.sqrt(slider)
                : .48f+.52f*slider;
            paint.setTextSize(Math.max(1f,maxSize*fraction));
            float textW=paint.measureText(value);
            // Live 50 has a compact slot; gallery centers the actual artwork + text.
            float left=embedded ? (w-aw)*.5f
                : (cat50ReferenceWidth>0 ? pad : Math.max(pad,(w-aw-gap-textW)*.5f));
            float top=(h-ah)*.5f;
            RectF dst=new RectF(left,top,left+aw,top+ah);
            paint.setColor(Color.WHITE); paint.setAlpha(255); paint.setFilterBitmap(true);
            c.drawBitmap(art,src,dst,paint);
            if(charging){
                float phase=(System.currentTimeMillis()%1250L)/1250f;
                RectF face=new RectF(left+aw*.12f,top+ah*.67f,
                    left+aw*.84f,top+ah*.93f);
                float x=face.left+face.width()*phase;
                int save=c.save();
                c.clipRect(face);
                paint.setShader(new android.graphics.LinearGradient(
                    x-aw*.1f,0,x+aw*.1f,0,
                    new int[]{0x00FFFFFF,0xC0FFFFFF,0x00FFFFFF},null,
                    android.graphics.Shader.TileMode.CLAMP));
                c.drawRect(face,paint);
                paint.setShader(null); c.restoreToCount(save);
                if(getVisibility()==View.VISIBLE) postInvalidateDelayed(60);
            }
            paint.setColor(numberColor);
            Paint.FontMetrics fm=paint.getFontMetrics();
            float x=embedded ? left+aw*.60f : left+aw+gap+textW*.5f;
            float y=embedded ? top+ah*.79f : h*.5f;
            paint.setShadowLayer(1f,0f,1f,Color.BLACK);
            Rect glyph=new Rect();
            paint.getTextBounds(value,0,value.length(),glyph);
            drawPercentage(c,value,x,y-(glyph.top+glyph.bottom)*.5f);
            paint.clearShadowLayer();
        }
        private boolean followRainbow = false;
        void setFollowRainbow(boolean value) { if(followRainbow!=value){followRainbow=value;invalidate();} }
        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            if (isTest47Upright(style)) { drawTest47Upright(canvas, w, h); return; }
            if (style == 48 || style == 49) { drawTransparentCatBattery(canvas, w, h); return; }
            if (style >= 0 && style <= 49 && style != 1) { drawStyledBattery(canvas, w, h); return; }
            float x = w * 0.04f, y = h * 0.16f, right = w * 0.90f, bottom = h * 0.84f;
            float radius = Math.min(h * 0.22f, w * 0.09f);
            paint.setColor(color);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Math.max(1.5f, h * 0.075f));
            canvas.drawRoundRect(x, y, right, bottom, radius, radius, paint);
            paint.setStyle(Paint.Style.FILL);
            canvas.drawRoundRect(right + w * 0.012f, h * 0.37f,
                w * 0.98f, h * 0.63f, h * 0.035f, h * 0.035f, paint);
            // Dark inner panel keeps the white percentage legible even with transparent bar backgrounds.
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xD5212530);
            canvas.drawRoundRect(x + w * 0.025f, y + h * 0.065f,
                right - w * 0.02f, bottom - h * 0.065f,
                h * 0.08f, h * 0.08f, paint);
            paint.setColor(fillColor);
            paint.setAlpha(92);
            if (level >= 0) {
                float innerX = x + w * 0.032f;
                float innerRight = right - w * 0.03f;
                float filledRight = innerX + (innerRight - innerX)
                    * Math.max(0, Math.min(100, level)) / 100f;
                if (filledRight > innerX) canvas.drawRoundRect(innerX, y + h * 0.1f,
                    filledRight, bottom - h * 0.1f, h * 0.07f, h * 0.07f, paint);
            }
            paint.setAlpha(255);
            String number = level >= 0 ? level + "%" : "--";
            paint.setColor(numberColor);
            if (charging) {
                Path lightning = new Path();
                lightning.moveTo(x + w * 0.17f, h * 0.29f);
                lightning.lineTo(x + w * 0.10f, h * 0.53f);
                lightning.lineTo(x + w * 0.18f, h * 0.53f);
                lightning.lineTo(x + w * 0.14f, h * 0.72f);
                lightning.lineTo(x + w * 0.28f, h * 0.44f);
                lightning.lineTo(x + w * 0.20f, h * 0.44f);
                lightning.close();
                canvas.drawPath(lightning, paint);
            }
            paint.setStyle(Paint.Style.FILL);
            paint.setTypeface(android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD));
            float scaledDensity = getResources().getDisplayMetrics().scaledDensity;
            // Respect the slider's sp value, constrained only by available battery height.
            float textSize = fontSp * scaledDensity;
            paint.setTextSize(textSize);
            float available = (right - x) * (charging ? 0.66f : 0.92f);
            float measuredWidth = paint.measureText(number);
            if (measuredWidth > available && measuredWidth > 0f) {
                paint.setTextSize(textSize * available / measuredWidth);
            }
            paint.setTextAlign(Paint.Align.CENTER);
            Paint.FontMetrics fm = paint.getFontMetrics();
            float textY = (y + bottom) / 2f - (fm.ascent + fm.descent) / 2f;
            drawPercentage(canvas,number,(x+right)/2f+(charging?w*.075f:0f),textY);
        }
    }

    /** Vector symbols without emoji/font dependencies; vibrate and mute are actual drawings. */
    private static final class SymbolIcon extends View {
        static final int AIRPLANE=1, ALARM=2, BLUETOOTH=3, VIBRATE=4, MUTE=5, NFC=6, VPN=7, DND=8;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int shape;
        private int color = 0xFFCE93D8;
        private RainbowGradient gradient;private float phase;
        void setGradient(RainbowGradient value,float offset){if(gradient==value&&phase==offset&&(value==null||!value.animated()))return;gradient=value;phase=offset;invalidate();}
        SymbolIcon(Context context, int s) { super(context); shape=s; }
        void setShape(int s) { if (shape != s) { shape=s; invalidate(); } }
        boolean isShape(int s) { return shape == s; }
        void setColor(int c) { if (color != c) { color=c; invalidate(); } }
        private void segment(Canvas c, float x1, float y1, float x2, float y2) {
            c.drawLine(x1, y1, x2, y2, paint);
        }
        private void path(Canvas c, float... points) {
            Path p = new Path();
            p.moveTo(points[0], points[1]);
            for (int i=2; i<points.length; i+=2) p.lineTo(points[i], points[i+1]);
            c.drawPath(p, paint);
        }
        @Override protected void onDraw(Canvas c) {
            super.onDraw(c);
            if (getWidth() <= 0 || getHeight() <= 0) return;
            c.save(); c.scale(getWidth()/24f, getHeight()/24f);
            if(gradient!=null)gradient.paint(paint,color,0,0,24,24,phase);else {paint.setShader(null);paint.setColor(color);} paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2f); paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            switch (shape) {
                case AIRPLANE:
                    path(c, 3,11, 10,13, 20,3, 22,5, 13,14, 15,21, 12,19, 10,15, 5,13, 3,11);
                    break;
                case ALARM:
                    c.drawCircle(12,13,7,paint);
                    segment(c,12,13,12,8); segment(c,12,13,15,15);
                    path(c,4,6,7,3,10,4); path(c,14,4,17,3,20,6);
                    segment(c,7,21,5,23); segment(c,17,21,19,23);
                    break;
                case BLUETOOTH:
                    path(c,12,2,18,7,7,17); path(c,12,22,18,17,7,7);
                    segment(c,12,2,12,22);
                    break;
                case VIBRATE:
                    c.drawRoundRect(7,4,17,20,2,2,paint);
                    segment(c,10,17,14,17);
                    path(c,4,7,2,10,4,13); path(c,20,7,22,10,20,13);
                    segment(c,4,17,2,19); segment(c,20,17,22,19);
                    break;
                case MUTE:
                    path(c,3,10,7,10,12,5,12,19,7,14,3,14,3,10);
                    segment(c,16,8,22,16); segment(c,22,8,16,16);
                    break;
                case NFC:
                    c.drawRoundRect(4,4,20,20,2,2,paint);
                    path(c,7,17,7,7,17,17,17,7);
                    break;
                case VPN:
                    c.drawCircle(8,12,4,paint); segment(c,12,12,22,12);
                    segment(c,17,12,17,16); segment(c,20,12,20,15);
                    break;
                case DND:
                    c.drawCircle(12,12,9,paint); segment(c,7,12,17,12);
                    break;
            }
            paint.setShader(null);c.restore();
        }
    }
}
