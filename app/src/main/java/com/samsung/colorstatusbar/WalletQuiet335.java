package com.samsung.colorstatusbar;
public final class WalletQuiet335 {
 public static final String ENABLE="wallet_visual_quiet_335";
 public static final String REFRESH="com.samsung.colorstatusbar.WALLET_VISUAL_REFRESH_335";
 public static volatile boolean active=false;
 public static volatile String foreground337="尚未辨識",rotation337="未鎖定";
 public static volatile int entered336=0,exited336=0,lockReset336=0;
 private WalletQuiet335(){}
 public static boolean isWallet(String pkg){return "com.samsung.android.spay".equals(pkg)||"com.samsung.android.spayfw".equals(pkg);}
 public static boolean shouldSuppress336(boolean enabled,boolean interactive,boolean locked,String pkg){return enabled&&interactive&&!locked&&isWallet(pkg);}
 public static boolean eligible336(android.content.Context context){android.app.KeyguardManager k=context.getSystemService(android.app.KeyguardManager.class);android.os.PowerManager p=context.getSystemService(android.os.PowerManager.class);return k!=null&&!k.isKeyguardLocked()&&p!=null&&p.isInteractive();}
 public static boolean suppress336(android.content.Context context){return active&&eligible336(context);}
 // Only package names of current roots are read, not card content or child nodes.
 public static String foregroundPackage337(android.accessibilityservice.AccessibilityService service){
  android.view.accessibility.AccessibilityNodeInfo root=null;
  String rootPkg="";int rootId=-1;
  try{root=service.getRootInActiveWindow();if(root!=null){rootId=root.getWindowId();CharSequence pkg=root.getPackageName();if(pkg!=null)rootPkg=pkg.toString();}}
  catch(RuntimeException ignored){}finally{if(root!=null)root.recycle();}
  try{
   java.util.List<android.view.accessibility.AccessibilityWindowInfo> windows=service.getWindows();
   if(windows==null||windows.isEmpty()){foreground337=isWallet(rootPkg)?"錢包／根視窗":"非錢包或未確認／根視窗";return rootPkg;}
   android.view.accessibility.AccessibilityWindowInfo best=null;int rank=-1;
   for(android.view.accessibility.AccessibilityWindowInfo win:windows){
    if(win.getDisplayId()!=android.view.Display.DEFAULT_DISPLAY)continue;
    int type=win.getType();boolean current=win.isActive()||win.isFocused();
    if(win.getId()==rootId&&current&&type==android.view.accessibility.AccessibilityWindowInfo.TYPE_SYSTEM){
     foreground337=isWallet(rootPkg)?"錢包／系統前景":"系統前景";return rootPkg;
    }
    if(type!=android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION||!current)continue;
    int score=(win.getId()==rootId?4:0)+(win.isFocused()?2:0)+(win.isActive()?1:0);
    if(score>rank){best=win;rank=score;}
   }
   if(best!=null){
    android.view.accessibility.AccessibilityNodeInfo candidate=null;String pkg="";
    try{candidate=best.getRoot();if(candidate!=null&&candidate.getPackageName()!=null)pkg=candidate.getPackageName().toString();}
    catch(RuntimeException ignored){}finally{if(candidate!=null)candidate.recycle();}
    if(pkg.isEmpty()&&best.getId()==rootId)pkg=rootPkg;
    foreground337=isWallet(pkg)?"錢包／應用程式視窗":pkg.isEmpty()?"應用程式前景未確認":"其他應用程式前景";
    return pkg;
   }
   foreground337="無已確認前景應用程式";return "";
  }catch(RuntimeException ignored){foreground337=isWallet(rootPkg)?"錢包／根視窗備援":"前景未確認";return rootPkg;}
 }
 public static String report337(){return "TEST337 Wallet 前景："+foreground337+"｜直向："+rotation337+"\n"+report336();}
 public static String report336(){return "TEST336 Wallet 防干擾："+(active?"暫停中":"未暫停")+"｜進入／退出／鎖屏解除："+entered336+"/"+exited336+"/"+lockReset336;}
}
