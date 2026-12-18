package com.samsung.colorstatusbar;

import android.accessibilityservice.AccessibilityService;
import android.app.KeyguardManager;
import android.content.*;
import android.content.res.Configuration;
import android.graphics.*;
import android.os.*;
import android.text.TextUtils;
import android.view.*;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Locale;

/** Optional, local-only Samsung workspace label overlay. Never changes launcher data or touches. */
public final class HomeLabelService extends AccessibilityService {
    static volatile String report = "尚未啟用桌面文字服務";
    private final Handler h = new Handler(Looper.getMainLooper());
    private SharedPreferences prefs;
    private WindowManager wm;
    private PowerManager power;
    private KeyguardManager lock;
    private LabelView view;
    private boolean connected, receiverRegistered;
    private long lastWindowTransition;
    private final Runnable scan = () -> refresh();
    private static final class Item {
        final String label;
        final Rect bounds;
        Item(String label, Rect bounds) { this.label=label; this.bounds=new Rect(bounds); }
    }
    private static final class ScanResult {
        final ArrayList<Item> items=new ArrayList<>();
        final HashSet<String> positions=new HashSet<>();
        int visited, workspaceCount;
        boolean blocked;
    }
    private final SharedPreferences.OnSharedPreferenceChangeListener prefListener=(p,k)->{
        if(k!=null && k.startsWith("home_label_")) {
            if(!enabled()) { h.removeCallbacks(scan); hide(); report="桌面文字已關閉"; }
            else schedule(250);
        }
    };
    private final BroadcastReceiver screenReceiver=new BroadcastReceiver(){
        @Override public void onReceive(Context c, Intent i){
            hide(); h.removeCallbacks(scan);
            if(!Intent.ACTION_SCREEN_OFF.equals(i.getAction())) schedule(300);
        }
    };
    private boolean enabled(){return connected && prefs!=null && prefs.getBoolean("home_label_enabled",false);}
    private static boolean launcher(CharSequence p){
        return p!=null && ("com.sec.android.app.launcher".contentEquals(p)||"com.samsung.android.launcher".contentEquals(p));
    }
    @Override protected void onServiceConnected(){
        super.onServiceConnected();
        connected=true;
        prefs=getSharedPreferences(StatusBarSettingsActivity.class.getName(),MODE_PRIVATE);
        wm=getSystemService(WindowManager.class);
        power=getSystemService(PowerManager.class);
        lock=getSystemService(KeyguardManager.class);
        prefs.registerOnSharedPreferenceChangeListener(prefListener);
        if(!receiverRegistered){
            IntentFilter f=new IntentFilter(Intent.ACTION_SCREEN_OFF);
            f.addAction(Intent.ACTION_SCREEN_ON); f.addAction(Intent.ACTION_USER_PRESENT);
            if(Build.VERSION.SDK_INT>=33) registerReceiver(screenReceiver,f,Context.RECEIVER_NOT_EXPORTED); else registerReceiver(screenReceiver,f);
            receiverRegistered=true;
        }
        report="服務已連接，等待三星主畫面";
        schedule(300);
    }
    private void schedule(long delay){
        h.removeCallbacks(scan);
        if(enabled()) h.postDelayed(scan,delay);
    }
    @Override public void onAccessibilityEvent(AccessibilityEvent e){
        if(!enabled()||e==null)return;
        int type=e.getEventType();
        boolean home=launcher(e.getPackageName());
        if(type==AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED||type==AccessibilityEvent.TYPE_WINDOWS_CHANGED){
            hide(); lastWindowTransition=SystemClock.uptimeMillis();
            schedule(280); return;
        }
        if(!home)return;
        if(type==AccessibilityEvent.TYPE_VIEW_SCROLLED){hide();schedule(240);}
        else if(type==AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED){schedule(180);}
    }
    @Override public void onConfigurationChanged(Configuration config){
        super.onConfigurationChanged(config); hide(); schedule(350);
    }
    private void refresh(){
        if(!enabled()||wm==null||power==null||lock==null||!power.isInteractive()||lock.isKeyguardLocked()){
            hide(); return;
        }
        AccessibilityNodeInfo root=null;
        ScanResult result=new ScanResult();
        try{
            root=getRootInActiveWindow();
            if(root==null||!launcher(root.getPackageName())){hide();return;}
            // Only traverse the active Samsung launcher. No screenshots, no other app content.
            collect(root,false,result,0);
        }catch(RuntimeException e){report="桌面辨識暫時不可用";hide();return;}
        finally{if(root!=null)root.recycle();}
        if(result.blocked||result.workspaceCount==0||result.items.isEmpty()){
            hide();report="未辨識到可用主畫面圖示；工作區="+result.workspaceCount+"，圖示="+result.items.size()+"，特殊畫面="+result.blocked;
            return;
        }
        report="主畫面辨識到 "+result.items.size()+" 個圖示（僅目前頁）";
        if(view==null){
            try{
                view=new LabelView(this);
                view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
                WindowManager.LayoutParams lp=new WindowManager.LayoutParams(-1,-1,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE|WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT);
                lp.gravity=Gravity.TOP|Gravity.LEFT;
                if(Build.VERSION.SDK_INT>=30)lp.setFitInsetsTypes(0);
                wm.addView(view,lp);
            }catch(RuntimeException ex){hide();report="系統不允許建立桌面文字圖層";return;}
        }
        view.items=result.items;view.invalidate();
        // Bounded refresh only while the actual home page is visible.
        schedule(900);
    }
    private static String id(AccessibilityNodeInfo n){
        String value=n.getViewIdResourceName();
        if(value==null)return "";
        int i=value.lastIndexOf('/');
        return value.substring(i+1).toLowerCase(Locale.ROOT);
    }
    private static boolean workspace(String id){
        return id.equals("workspace")||id.equals("home_workspace")||id.equals("home_screen")||id.equals("homescreen");
    }
    private static boolean special(String id){
        return id.equals("apps_view")||id.equals("apps_content")||id.equals("all_apps_container")||id.equals("app_drawer")
            ||id.equals("folder_content")||id.equals("open_folder")||id.equals("folder_name")||id.equals("overview_panel")
            ||id.equals("drag_layer_edit")||id.equals("home_edit_panel")||id.equals("search_view");
    }
    private void collect(AccessibilityNodeInfo n,boolean inWorkspace,ScanResult r,int depth){
        if(depth>30||r.visited++>=1200||!n.isVisibleToUser()||!launcher(n.getPackageName()))return;
        String id=id(n);
        if(special(id)){r.blocked=true;return;}
        boolean inside=inWorkspace||workspace(id);
        if(workspace(id))r.workspaceCount++;
        String cls=n.getClassName()==null?"":n.getClassName().toString().toLowerCase(Locale.ROOT);
        boolean textIcon=cls.endsWith("textview")||cls.contains("bubbletext")||cls.contains("iconview");
        boolean knownIcon=id.equals("icon")||id.equals("app_icon")||id.equals("home_icon")||id.equals("shortcut")||id.equals("bubble_text");
        if(inside && (knownIcon|| (textIcon&&n.isClickable())) && !id.contains("folder") && !id.contains("widget")){
            CharSequence text=n.getText();
            if(TextUtils.isEmpty(text))text=n.getContentDescription();
            if(!TextUtils.isEmpty(text)){
                String label=text.toString().trim();
                Rect b=new Rect();n.getBoundsInScreen(b);
                float d=getResources().getDisplayMetrics().density;
                if(!label.isEmpty()&&label.length()<=48&&!label.contains("\n")&&b.width()>=d*24&&b.width()<=d*180&&b.height()>=d*24&&b.height()<=d*200){
                    String key=b.centerX()+":"+b.centerY();
                    if(r.positions.add(key)&&r.items.size()<80)r.items.add(new Item(label,b));
                }
            }
        }
        for(int i=0;i<n.getChildCount()&&r.visited<1200;i++){
            AccessibilityNodeInfo child=n.getChild(i);
            if(child!=null)try{collect(child,inside,r,depth+1);}finally{child.recycle();}
        }
    }
    private void hide(){
        if(view!=null){try{wm.removeViewImmediate(view);}catch(RuntimeException ignored){}view=null;}
    }
    private final class LabelView extends View {
        final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        ArrayList<Item> items=new ArrayList<>();
        LabelView(Context c){super(c);setFocusable(false);setClickable(false);}
        @Override protected void onDraw(Canvas canvas){
            super.onDraw(canvas);
            if(!enabled())return;
            float density=getResources().getDisplayMetrics().density;
            float size=prefs.getInt("home_label_size",12)*getResources().getDisplayMetrics().scaledDensity;
            boolean inner=getResources().getConfiguration().screenWidthDp>=600;
            int offset=prefs.getInt(inner?"home_label_y_inner":"home_label_y_outer",0);
            int color=prefs.getInt("home_label_color",Color.BLACK);
            boolean rainbow=prefs.getBoolean("home_label_rainbow",false);
            boolean outline=prefs.getBoolean("home_label_outline",false);
            int[] loc=new int[2];getLocationOnScreen(loc);
            paint.setTextSize(size);paint.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
            paint.setTextAlign(Paint.Align.CENTER);
            for(Item item:items){
                float x=item.bounds.centerX()-loc[0], y=item.bounds.bottom-loc[1]+offset*density;
                if(y<0||y>getHeight()||x<0||x>getWidth())continue;
                float maxWidth=Math.max(16*density,item.bounds.width()+16*density);
                String text=TextUtils.ellipsize(item.label,new android.text.TextPaint(paint),maxWidth,TextUtils.TruncateAt.END).toString();
                if(outline){paint.setShader(null);paint.setColor(color==Color.BLACK&&!rainbow?Color.WHITE:Color.BLACK);paint.setStrokeWidth(2*density);paint.setStyle(Paint.Style.STROKE);canvas.drawText(text,x,y,paint);}
                paint.setStyle(Paint.Style.FILL);paint.setColor(rainbow?Color.WHITE:color);
                float width=Math.max(1,paint.measureText(text));
                paint.setShader(rainbow?new LinearGradient(x-width/2,y,x+width/2,y,new int[]{0xffff5252,0xffff9800,0xffffeb3b,0xff4caf50,0xff29b6f6,0xff536dfe,0xffce5cff},null,Shader.TileMode.CLAMP):null);
                canvas.drawText(text,x,y,paint);
                paint.setShader(null);
            }
        }
    }
    @Override public void onInterrupt(){h.removeCallbacks(scan);hide();}
    @Override public boolean onUnbind(Intent i){cleanup();return super.onUnbind(i);}
    @Override public void onDestroy(){cleanup();super.onDestroy();}
    private void cleanup(){
        connected=false;h.removeCallbacksAndMessages(null);hide();
        if(prefs!=null)prefs.unregisterOnSharedPreferenceChangeListener(prefListener);
        if(receiverRegistered){try{unregisterReceiver(screenReceiver);}catch(RuntimeException ignored){}receiverRegistered=false;}
        report="桌面文字服務已停止";
    }
}
