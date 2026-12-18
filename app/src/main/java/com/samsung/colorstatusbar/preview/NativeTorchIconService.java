package com.samsung.colorstatusbar.preview;

import android.accessibilityservice.AccessibilityService;
import android.app.KeyguardManager;
import android.content.*;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.os.*;
import android.view.*;
import android.view.accessibility.*;
import android.widget.ImageView;
import java.util.Locale;

/** Visual-only decoration of an exposed native Samsung flashlight shortcut.
 * Never launches activities, controls the camera, filters keys, or dispatches gestures.
 */
public final class NativeTorchIconService extends AccessibilityService {
    static final String PREFS="native_torch_icon_151";
    private final Handler h=new Handler(Looper.getMainLooper());
    private WindowManager wm;
    private KeyguardManager kg;
    private PowerManager pm;
    private SharedPreferences prefs;
    private ImageView icon;
    private Rect shown;
    private int shownRes;
    private boolean registered;
    private final Runnable tick=new Runnable(){public void run(){
        refresh();
        if(pm!=null&&pm.isInteractive()&&kg!=null&&kg.isKeyguardLocked())h.postDelayed(this,650);
    }};
    private final BroadcastReceiver receiver=new BroadcastReceiver(){
        @Override public void onReceive(Context c,Intent i){
            if(Intent.ACTION_SCREEN_OFF.equals(i.getAction())||Intent.ACTION_USER_PRESENT.equals(i.getAction())){
                h.removeCallbacks(tick);hide();
            }else kick();
        }
    };
    private final SharedPreferences.OnSharedPreferenceChangeListener listener=(p,k)->{if(!"status".equals(k))kick();};
    @Override protected void onServiceConnected(){
        super.onServiceConnected();
        wm=getSystemService(WindowManager.class);kg=getSystemService(KeyguardManager.class);pm=getSystemService(PowerManager.class);
        prefs=getSharedPreferences(PREFS,MODE_PRIVATE);prefs.registerOnSharedPreferenceChangeListener(listener);
        IntentFilter f=new IntentFilter();f.addAction(Intent.ACTION_SCREEN_ON);f.addAction(Intent.ACTION_SCREEN_OFF);f.addAction(Intent.ACTION_USER_PRESENT);f.addAction(Intent.ACTION_CONFIGURATION_CHANGED);
        if(Build.VERSION.SDK_INT>=33)registerReceiver(receiver,f,Context.RECEIVER_NOT_EXPORTED);else registerReceiver(receiver,f);
        registered=true;kick();
    }
    private void kick(){h.removeCallbacks(tick);h.post(tick);}
    @Override public void onAccessibilityEvent(AccessibilityEvent e){if(e!=null&&"com.android.systemui".contentEquals(e.getPackageName()==null?"":e.getPackageName()))kick();}
    @Override public void onConfigurationChanged(android.content.res.Configuration c){super.onConfigurationChanged(c);hide();kick();}
    private void status(String s){if(prefs!=null&&!s.equals(prefs.getString("status","")))prefs.edit().putString("status",s).apply();}
    private static String lower(CharSequence s){return s==null?"":s.toString().toLowerCase(Locale.ROOT);}
    private boolean isShortcut(String id){
        return id.contains("shortcut")||id.contains("affordance")||id.contains("bottom_start_button")||id.contains("bottom_end_button")||id.contains("left_button")||id.contains("right_button");
    }
    private boolean isTorch(String s){
        return s.equals("閃光燈")||s.equals("手電筒")||s.equals("flashlight")||s.equals("torch")||
        s.startsWith("閃光燈，")||s.startsWith("手電筒，")||s.startsWith("閃光燈,")||s.startsWith("手電筒,")||
        s.startsWith("flashlight,")||s.startsWith("flashlight ")||s.startsWith("torch,");
    }
    private static final class Scan{Rect target;boolean blocked;int count;}
    private void scan(AccessibilityNodeInfo n,Rect screen,Scan s,int depth){
        if(n==null||depth>32||s.count++>1400)return;
        String id=lower(n.getViewIdResourceName()),cl=lower(n.getClassName());
        if(n.isVisibleToUser()&&(id.contains("bouncer")||id.contains("keyguard_pin")||id.contains("keyguard_password")||id.contains("keyguard_pattern")||id.contains("emergency_dial")||cl.contains("keyguardpin")||cl.contains("keyguardpassword")||cl.contains("keyguardpattern")||cl.contains("bouncer")))s.blocked=true;
        if(n.isVisibleToUser()&&isShortcut(id)&&isTorch(lower(n.getContentDescription()).trim())){
            Rect b=new Rect();n.getBoundsInScreen(b);
            int max=Math.round(120*getResources().getDisplayMetrics().density);
            if(b.width()>0&&b.height()>0&&b.width()<=max&&b.height()<=max&&screen.contains(b)
                &&b.centerY()>screen.top+screen.height()*0.78
                &&(b.centerX()<screen.left+screen.width()*0.30||b.centerX()>screen.left+screen.width()*0.70)){
                if(s.target==null||b.width()*b.height()>s.target.width()*s.target.height())s.target=b;
            }
        }
        for(int i=0;i<n.getChildCount();i++){
            AccessibilityNodeInfo child=n.getChild(i);
            if(child!=null){try{scan(child,screen,s,depth+1);}finally{child.recycle();}}
        }
    }
    private void refresh(){
        if(prefs==null||wm==null||kg==null||pm==null||!prefs.getBoolean("enabled",false)||!pm.isInteractive()||!kg.isKeyguardLocked()){hide();return;}
        AccessibilityNodeInfo root=getRootInActiveWindow();
        if(root==null){hide();status("鎖屏尚未公開原廠快捷鍵");return;}
        try{
            if(!"com.android.systemui".contentEquals(root.getPackageName()==null?"":root.getPackageName())){hide();return;}
            Rect screen=Build.VERSION.SDK_INT>=30?wm.getCurrentWindowMetrics().getBounds():new Rect(0,0,getResources().getDisplayMetrics().widthPixels,getResources().getDisplayMetrics().heightPixels);
            Scan s=new Scan();scan(root,screen,s,0);
            if(s.blocked||s.target==null){hide();status("未偵測到可安全覆蓋的原廠閃光燈節點");return;}
            Rect b=s.target;
            boolean inner=screen.width()/getResources().getDisplayMetrics().density>=600;
            String p=inner?"in_":"out_";
            int size=Math.round(Math.min(b.width(),b.height())*prefs.getInt(p+"scale",100)/100f);
            int x=b.centerX()-size/2-screen.left+Math.round(prefs.getInt(p+"x",0)*getResources().getDisplayMetrics().density);
            int y=b.centerY()-size/2-screen.top+Math.round(prefs.getInt(p+"y",0)*getResources().getDisplayMetrics().density);
            Rect place=new Rect(x,y,x+size,y+size);
            int res=prefs.getBoolean("crystal",true)?R.drawable.crystal_flashlight:R.drawable.glass_flashlight;
            if(icon!=null&&place.equals(shown)&&res==shownRes)return;
            WindowManager.LayoutParams lp=new WindowManager.LayoutParams(size,size,WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE|WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,PixelFormat.TRANSLUCENT);
            lp.gravity=Gravity.TOP|Gravity.LEFT;lp.x=x;lp.y=y;
            if(Build.VERSION.SDK_INT>=30)lp.setFitInsetsTypes(0);
            if(icon==null){ImageView v=new ImageView(this);v.setScaleType(ImageView.ScaleType.FIT_CENTER);v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);v.setImageResource(res);wm.addView(v,lp);icon=v;}
            else{icon.setImageResource(res);wm.updateViewLayout(icon,lp);}
            shown=place;shownRes=res;status((inner?"內":"外")+"螢幕：已辨識原廠閃光燈，純圖示覆蓋");
        }catch(RuntimeException e){hide();status("系統不允許此畫面顯示圖示");}
        finally{root.recycle();}
    }
    private void hide(){if(icon!=null){try{wm.removeViewImmediate(icon);}catch(RuntimeException ignored){}icon=null;}shown=null;}
    @Override public void onInterrupt(){hide();}
    private void cleanup(){h.removeCallbacksAndMessages(null);hide();if(prefs!=null)prefs.unregisterOnSharedPreferenceChangeListener(listener);if(registered){unregisterReceiver(receiver);registered=false;}}
    @Override public boolean onUnbind(Intent i){cleanup();return super.onUnbind(i);}
    @Override public void onDestroy(){cleanup();super.onDestroy();}
}
