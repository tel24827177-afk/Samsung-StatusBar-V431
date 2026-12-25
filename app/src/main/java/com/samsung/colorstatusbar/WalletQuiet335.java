package com.samsung.colorstatusbar;
public final class WalletQuiet335 {
 public static final String ENABLE="wallet_visual_quiet_335";
 public static final String REFRESH="com.samsung.colorstatusbar.WALLET_VISUAL_REFRESH_335";
 public static volatile boolean active=false;
 public static volatile int entered336=0,exited336=0,lockReset336=0;
 private WalletQuiet335(){}
 public static boolean isWallet(String pkg){return "com.samsung.android.spay".equals(pkg)||"com.samsung.android.spayfw".equals(pkg);}
 public static boolean shouldSuppress336(boolean enabled,boolean interactive,boolean locked,String pkg){return enabled&&interactive&&!locked&&isWallet(pkg);}
 public static boolean eligible336(android.content.Context context){android.app.KeyguardManager k=context.getSystemService(android.app.KeyguardManager.class);android.os.PowerManager p=context.getSystemService(android.os.PowerManager.class);return k!=null&&!k.isKeyguardLocked()&&p!=null&&p.isInteractive();}
 public static boolean suppress336(android.content.Context context){return active&&eligible336(context);}
 public static String report336(){return "TEST336 Wallet 防干擾："+(active?"暫停中":"未暫停")+"｜進入／退出／鎖屏解除："+entered336+"/"+exited336+"/"+lockReset336;}
}
