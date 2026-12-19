package com.samsung.colorstatusbar;
import android.accessibilityservice.AccessibilityService;
import android.app.KeyguardManager;
import android.content.*;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import java.text.SimpleDateFormat;
import java.util.*;

final class RainbowLockClock {
 static final String PREF="rainbow_lock_clock";
 private final AccessibilityService service;
 private final SharedPreferences prefs;
 private final WindowManager wm;
 private final KeyguardManager kg;
 private final PowerManager power;
 private final Handler handler=new Handler(Looper.getMainLooper());
 private ClockView view;
 private WindowManager.LayoutParams lp;
 private boolean awake,closed;
 static volatile String report="尚未測試鎖屏";
 private String lastEvent="無";
 private boolean credentialEvent;
 private long credentialAt;
 private final Runnable tick=new Runnable(){public void run(){if(closed)return;update();if(awake&&prefs.getBoolean("enabled",false)&&kg!=null&&kg.isKeyguardLocked()&&power!=null&&power.isInteractive())handler.postDelayed(this,400);}};
 private final SharedPreferences.OnSharedPreferenceChangeListener listener=(p,k)->refresh();
 RainbowLockClock(AccessibilityService s){service=s;prefs=s.getSharedPreferences(PREF,0);wm=s.getSystemService(WindowManager.class);kg=s.getSystemService(KeyguardManager.class);power=s.getSystemService(PowerManager.class);prefs.registerOnSharedPreferenceChangeListener(listener);}
 void wake(){awake=true;credentialEvent=false;credentialAt=0;refresh();}
 void sleep(){awake=false;handler.removeCallbacks(tick);remove();}
 void close(){closed=true;sleep();prefs.unregisterOnSharedPreferenceChangeListener(listener);}
 void refresh(){if(!closed){handler.removeCallbacks(tick);handler.post(tick);}}
 void event(AccessibilityEvent e){
  if(e==null||!awake||!prefs.getBoolean("enabled",false))return;
  if(e.getEventType()==AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED){
   String pkg=String.valueOf(e.getPackageName()),cls=String.valueOf(e.getClassName()).toLowerCase(Locale.ROOT);
   if(pkg.equals("com.android.systemui")){lastEvent=cls;credentialEvent=credential(cls);if(credentialEvent){credentialAt=SystemClock.elapsedRealtime();remove();}}
  }
  if(e.getEventType()==AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED||e.getEventType()==AccessibilityEvent.TYPE_WINDOWS_CHANGED)refresh();
 }
 private static boolean credential(String s){
  return s.contains("bouncer")||s.contains("password")||s.contains("keyguardpin")||s.contains("pin_entry")||s.contains("pinentry")||s.contains("pin_view")||s.contains("pattern")||s.contains("emergency")||s.contains("security_container")||s.contains("securitycontainer")||s.contains("security_view")||s.contains("keyguardsecurity")||s.contains("password_entry")||s.contains("sim_pin")||s.contains("puk_entry");
 }
 private static boolean clockMarker(String s){
  return s.contains("keyguard_clock")||s.contains("keyguardclock")||s.contains("keyguard_status_view")||s.contains("keyguardstatusview")||s.contains("lockscreen_clock")||s.contains("lockscreenclock")||s.contains("clock_container")||s.contains("clock_switch")||s.contains("clockview")||s.contains("clock_view")||s.contains("clockwidget");
 }
 // Only public SystemUI resource IDs, class metadata and visibility; never text,
 // entered credentials, content descriptions, or screenshot pixels.
 private void scan(AccessibilityNodeInfo n,int[] state,int depth){
  if(n==null||depth>20||state[0]++>=180)return;
  if(!"com.android.systemui".contentEquals(n.getPackageName()==null?"":n.getPackageName()))return;
  if(n.isVisibleToUser()){
   String id=String.valueOf(n.getViewIdResourceName()).toLowerCase(Locale.ROOT);
   String cls=String.valueOf(n.getClassName()).toLowerCase(Locale.ROOT);
   if(credential(id)||credential(cls)||n.isPassword())state[1]++;
   if(clockMarker(id)||clockMarker(cls))state[2]++;
  }
  for(int i=0;i<n.getChildCount()&&state[0]<180;i++){AccessibilityNodeInfo child=n.getChild(i);if(child!=null)try{scan(child,state,depth+1);}finally{child.recycle();}}
 }
 private boolean normalLockScene(){
  int[] state=new int[3];boolean input=false;int roots=0;
  try{
   for(AccessibilityWindowInfo window:service.getWindows()){
    if(window.getType()==AccessibilityWindowInfo.TYPE_INPUT_METHOD){input=true;continue;}
    if(window.getType()!=AccessibilityWindowInfo.TYPE_SYSTEM && window.getType()!=AccessibilityWindowInfo.TYPE_APPLICATION)continue;
    AccessibilityNodeInfo node=window.getRoot();if(node==null)continue;
    try{if("com.android.systemui".contentEquals(node.getPackageName()==null?"":node.getPackageName())){roots++;scan(node,state,0);}}finally{node.recycle();}
   }
   if(roots==0){AccessibilityNodeInfo node=service.getRootInActiveWindow();if(node!=null)try{if("com.android.systemui".contentEquals(node.getPackageName()==null?"":node.getPackageName())){roots++;scan(node,state,0);}}finally{node.recycle();}}
  }catch(RuntimeException ignored){}
  boolean recentCredential=credentialEvent&&SystemClock.elapsedRealtime()-credentialAt<1800;
  boolean visible=!input&&state[1]==0&&!recentCredential&&state[2]>0;
  report="SystemUI視窗："+roots+"｜時鐘節點："+state[2]+"｜驗證節點："+state[1]+"｜鍵盤："+input+"｜事件："+lastEvent+"｜"+(visible?"正常鎖屏候選":"隱藏（未確認正常鎖屏）");
  return visible;
 }
 private void update(){
  if(!awake||!prefs.getBoolean("enabled",false)||wm==null||kg==null||!kg.isKeyguardLocked()||power==null||!power.isInteractive()){remove();return;}
  if(!normalLockScene()){remove();return;}
  try{
   Rect b;
   if(Build.VERSION.SDK_INT>=30)b=wm.getCurrentWindowMetrics().getBounds();
   else{Point p=new Point();wm.getDefaultDisplay().getRealSize(p);b=new Rect(0,0,p.x,p.y);}
   int w=b.width(),h=b.height();if(w<=0||h<=0){remove();return;}
   String prefix=(service.getResources().getConfiguration().smallestScreenWidthDp>=600||Math.min(w,h)/service.getResources().getDisplayMetrics().density>=600)?"inner_":"outer_";
   int height=Math.min(h/3,Math.max(1,Math.round(w*prefs.getInt(prefix+"size",23)/100f*1.65f)));
   int y=Math.max(0,Math.min(h-height,Math.round(h*prefs.getInt(prefix+"y",22)/100f)-height/2));
   if(view==null){
    view=new ClockView(service,prefs);view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
    lp=new WindowManager.LayoutParams(w,height,WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL|WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN|WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,PixelFormat.TRANSLUCENT);
    if(Build.VERSION.SDK_INT>=30)lp.setFitInsetsTypes(0);
    lp.gravity=Gravity.TOP|Gravity.LEFT;lp.y=y;lp.setTitle("Rainbow lock clock");view.profile(prefix);wm.addView(view,lp);
   }else{view.profile(prefix);if(lp.width!=w||lp.height!=height||lp.y!=y){lp.width=w;lp.height=height;lp.y=y;wm.updateViewLayout(view,lp);}}
   report+="｜圖層已建立（不代表系統實際可見）";
  }catch(RuntimeException ex){report+="｜建立失敗："+ex.getClass().getSimpleName();remove();}
 }
 private void remove(){if(view!=null){try{wm.removeViewImmediate(view);}catch(RuntimeException ignored){}view=null;}}
 static final class ClockView extends View{
  private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);private final Matrix matrix=new Matrix();private final SharedPreferences prefs;private String prefix="outer_";
  private static final int[] COLORS={0xffff5050,0xffffda48,0xff66ff80,0xff38e6ff,0xff7e8dff,0xfff06bff,0xffff5050};
  ClockView(Context c,SharedPreferences prefs){super(c);this.prefs=prefs;}
  void profile(String s){prefix=s;invalidate();}
  @Override protected void onDraw(Canvas canvas){super.onDraw(canvas);int w=getWidth(),h=getHeight();if(w<=0||h<=0)return;
   int style=prefs.getInt("style",0),mode=prefs.getInt("mode",0);boolean date=prefs.getBoolean("date",false);
   Date now=new Date();String time=new SimpleDateFormat(prefs.getBoolean("seconds",false)?"HH:mm:ss":"HH:mm",Locale.TAIWAN).format(now);
   float size=Math.min(w*prefs.getInt(prefix+"size",23)/100f,h*(date?.56f:.83f));
   p.setTypeface(Typeface.create(style==2?"sans-serif-light":"sans-serif",style==2?Typeface.NORMAL:Typeface.BOLD));p.setTextSize(size);p.setTextAlign(Paint.Align.CENTER);
   if(p.measureText(time)>w*.94f){size*=w*.94f/p.measureText(time);p.setTextSize(size);}
   float tw=p.measureText(time),x=Math.max(tw/2,Math.min(w-tw/2,w*prefs.getInt(prefix+"x",50)/100f));
   p.setColor(Color.WHITE);p.setStyle(style==1?Paint.Style.STROKE:Paint.Style.FILL);p.setStrokeWidth(Math.max(1,size*.018f));
   if(mode!=2){float span=Math.max(1,tw);LinearGradient shader=new LinearGradient(0,0,span,0,COLORS,null,Shader.TileMode.REPEAT);long period=12000/Math.max(1,prefs.getInt("speed",4));float phase=mode==0?(SystemClock.uptimeMillis()%period)/(float)period:0;matrix.setTranslate(x-tw/2+phase*span,0);shader.setLocalMatrix(matrix);p.setShader(shader);}else p.setShader(null);
   canvas.drawText(time,x,h*(date?.61f:.5f)-(p.ascent()+p.descent())/2,p);
   if(date){p.setStyle(Paint.Style.FILL);p.setTypeface(Typeface.DEFAULT_BOLD);p.setTextSize(Math.min(size*.23f,h*.17f));canvas.drawText(new SimpleDateFormat("M月d日 EEEE",Locale.TAIWAN).format(now),x,h*.19f,p);}
   p.setShader(null);p.setStyle(Paint.Style.FILL);if(isShown())postInvalidateDelayed(mode==0?50:1000);
  }
 }
}