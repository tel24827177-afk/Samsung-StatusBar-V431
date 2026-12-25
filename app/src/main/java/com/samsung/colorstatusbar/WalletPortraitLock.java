package com.samsung.colorstatusbar;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.Surface;
import android.view.accessibility.AccessibilityNodeInfo;

/** TEST321: opt-in, foreground-only rotation policy. No Wallet content or NFC access. */
final class WalletPortraitLock {
    static final String ENABLE="wallet_portrait_lock";
    private static final String WALLET="com.samsung.android.spay";
    private final AccessibilityService service;
    private final SharedPreferences prefs, journal;
    private final Handler handler;
    private boolean active, pending, closed;
    private final Runnable checkTask=()->{pending=false;check();};

    WalletPortraitLock(AccessibilityService service,SharedPreferences prefs,Handler handler){
        this.service=service;this.prefs=prefs;this.handler=handler;
        journal=service.getSharedPreferences("wallet_rotation_restore_321",Context.MODE_PRIVATE);
    }
    static boolean isWallet321(String pkg){return WALLET.equals(pkg);}
    static boolean shouldRestore321(int current,int imposed,int previous){return current==imposed&&current!=previous;}
    void start(){closed=false;release();request();}
    void request(){
        if(closed||WalletQuiet335.active)return;
        if(!prefs.getBoolean(ENABLE,false)&&!journal.getBoolean("pending",false))return;
        if(!pending){pending=true;handler.postDelayed(checkTask,120L);}
    }
    void preferenceChanged(){if(!prefs.getBoolean(ENABLE,false))suspend();else request();}
    void suspend(){handler.removeCallbacks(checkTask);pending=false;release();}
    void close(){closed=true;suspend();}
    private boolean interactive(){
        PowerManager p=(PowerManager)service.getSystemService(Context.POWER_SERVICE);
        return p!=null&&p.isInteractive();
    }
    private String activePackage(){
        AccessibilityNodeInfo root=null;
        try{
            root=service.getRootInActiveWindow();
            CharSequence pkg=root==null?null:root.getPackageName();
            return pkg==null?"":pkg.toString();
        }catch(RuntimeException e){return "";}
        finally{if(root!=null)root.recycle();}
    }
    private void check(){
        if(closed||WalletQuiet335.active||!prefs.getBoolean(ENABLE,false)||!interactive()||!Settings.System.canWrite(service)||!isWallet321(activePackage())){
            release();return;
        }
        if(active)return;
        // Restore an interrupted session before creating a new journal.
        if(journal.getBoolean("pending",false)){
            release();
            if(journal.getBoolean("pending",false))return;
        }
        try{
            int auto=read(Settings.System.ACCELEROMETER_ROTATION);
            int rot=read(Settings.System.USER_ROTATION);
            if(auto==0&&rot==Surface.ROTATION_0){active=true;return;}
            if(!journal.edit().putInt("auto",auto).putInt("rot",rot).putBoolean("pending",true).commit())return;
            // Journal is committed before any system setting is changed.
            if(!write(Settings.System.ACCELEROMETER_ROTATION,0)||!write(Settings.System.USER_ROTATION,Surface.ROTATION_0)){
                release();return;
            }
            active=true;
        }catch(Exception e){release();}
    }
    private int read(String key) throws Settings.SettingNotFoundException {
        return Settings.System.getInt(service.getContentResolver(),key);
    }
    private boolean write(String key,int value) throws Settings.SettingNotFoundException {
        return read(key)==value||Settings.System.putInt(service.getContentResolver(),key,value);
    }
    private void release(){
        active=false;
        if(!journal.getBoolean("pending",false)||!Settings.System.canWrite(service))return;
        try{
            int previousAuto=journal.getInt("auto",0),previousRot=journal.getInt("rot",Surface.ROTATION_0);
            int currentAuto=read(Settings.System.ACCELEROMETER_ROTATION),currentRot=read(Settings.System.USER_ROTATION);
            boolean ok=true;
            // Never overwrite a setting the user has changed away from our imposed value.
            if(shouldRestore321(currentRot,Surface.ROTATION_0,previousRot))ok=write(Settings.System.USER_ROTATION,previousRot);
            if(shouldRestore321(currentAuto,0,previousAuto))ok=write(Settings.System.ACCELEROMETER_ROTATION,previousAuto)&&ok;
            if(ok)journal.edit().clear().commit();
        }catch(Exception ignored){/* Keep journal for next authorized reconnect. */}
    }
}
