package com.samsung.colorstatusbar;
public final class WalletQuiet335 {
 public static final String ENABLE="wallet_visual_quiet_335";
 public static final String REFRESH="com.samsung.colorstatusbar.WALLET_VISUAL_REFRESH_335";
 public static volatile boolean active=false;
 private WalletQuiet335(){}
 public static boolean isWallet(String pkg){return "com.samsung.android.spay".equals(pkg)||"com.samsung.android.spayfw".equals(pkg);}
 public static boolean canExit(String pkg){return pkg!=null&&!pkg.isEmpty()&&!isWallet(pkg)&&!"com.android.systemui".equals(pkg);}
}
