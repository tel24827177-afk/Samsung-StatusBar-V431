package com.samsung.colorstatusbar.preview;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.hardware.camera2.*;
import android.os.*;
import android.widget.Toast;

/** Only stays alive while controlling the flashlight. Does not open a camera or capture images. */
public final class TorchShortcutService extends Service {
    static final String TOGGLE="com.samsung.colorstatusbar.v431test.TORCH_TOGGLE";
    static final String OFF="com.samsung.colorstatusbar.v431test.TORCH_OFF";
    private final Handler handler=new Handler(Looper.getMainLooper());
    private CameraManager manager;
    private String cameraId;
    private CameraManager.TorchCallback callback;
    private boolean ownsTorch;
    private final Runnable timeout=()->fail("無法取得手電筒目前狀態");
    @Override public void onCreate(){super.onCreate();manager=getSystemService(CameraManager.class);}
    @Override public int onStartCommand(Intent intent,int flags,int startId){
        if(intent==null){stopSelf();return START_NOT_STICKY;}
        try{
            String channel="rainbow_torch_150";
            getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel(channel,"七彩手電筒",NotificationManager.IMPORTANCE_LOW));
            PendingIntent off=PendingIntent.getService(this,150,new Intent(this,TorchShortcutService.class).setAction(OFF),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
            Notification notification=new Notification.Builder(this,channel).setSmallIcon(android.R.drawable.ic_menu_camera).setContentTitle("七彩手電筒").setContentText("使用手電筒快捷鍵或此通知關閉").setOngoing(true).addAction(new Notification.Action.Builder((android.graphics.drawable.Icon)null,"關閉",off).build()).build();
            if(Build.VERSION.SDK_INT>=29)startForeground(15001,notification,ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA);
            else startForeground(15001,notification);
            if(cameraId==null){
                for(String id:manager.getCameraIdList()){
                    CameraCharacteristics c=manager.getCameraCharacteristics(id);
                    if(Boolean.TRUE.equals(c.get(CameraCharacteristics.FLASH_INFO_AVAILABLE)) && Integer.valueOf(CameraCharacteristics.LENS_FACING_BACK).equals(c.get(CameraCharacteristics.LENS_FACING))){cameraId=id;break;}
                }
            }
            if(cameraId==null){fail("未找到後置閃光燈");return START_NOT_STICKY;}
            clearCallback();
            if(OFF.equals(intent.getAction())){setTorch(false);return START_NOT_STICKY;}
            if(!TOGGLE.equals(intent.getAction())){stopSelf();return START_NOT_STICKY;}
            callback=new CameraManager.TorchCallback(){
                private boolean initial=true;
                @Override public void onTorchModeChanged(String id,boolean enabled){
                    if(callback!=this||!id.equals(cameraId))return;
                    if(initial){initial=false;handler.removeCallbacks(timeout);setTorch(!enabled);}
                    else if(!enabled&&ownsTorch){ownsTorch=false;stopSelf();}
                }
                @Override public void onTorchModeUnavailable(String id){
                    if(callback==this&&id.equals(cameraId))fail("閃光燈目前無法使用");
                }
            };
            handler.postDelayed(timeout,2500);
            manager.registerTorchCallback(callback,handler);
        }catch(Exception e){fail("系統限制或相機使用中，無法控制手電筒");}
        return START_NOT_STICKY;
    }
    private void clearCallback(){
        handler.removeCallbacks(timeout);
        if(callback!=null){try{manager.unregisterTorchCallback(callback);}catch(Exception ignored){}callback=null;}
    }
    private void setTorch(boolean on){
        try{manager.setTorchMode(cameraId,on);ownsTorch=on;if(!on)stopSelf();}
        catch(Exception e){fail("無法切換手電筒");}
    }
    private void fail(String message){Toast.makeText(this,message,Toast.LENGTH_SHORT).show();stopSelf();}
    @Override public void onDestroy(){
        clearCallback();
        if(ownsTorch&&cameraId!=null){try{manager.setTorchMode(cameraId,false);}catch(Exception ignored){}}
        stopForeground(STOP_FOREGROUND_REMOVE);super.onDestroy();
    }
    @Override public IBinder onBind(Intent intent){return null;}
}
