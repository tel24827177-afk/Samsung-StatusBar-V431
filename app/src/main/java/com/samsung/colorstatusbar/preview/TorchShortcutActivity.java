package com.samsung.colorstatusbar.preview;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Handler;
import android.widget.TextView;
import android.widget.Toast;

/** Ordinary launcher entry; never dismisses or bypasses the system keyguard. */
public final class TorchShortcutActivity extends Activity {
    private boolean handled;
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        handled=state!=null && state.getBoolean("handled");
        TextView view=new TextView(this);
        view.setText("七彩手電筒");view.setGravity(android.view.Gravity.CENTER);
        view.setTextSize(20);setContentView(view);
    }
    @Override protected void onPostResume(){
        super.onPostResume();
        if(handled)return;
        handled=true;
        if(checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED){
            requestPermissions(new String[]{Manifest.permission.CAMERA},150);
        }else toggle();
    }
    @Override protected void onSaveInstanceState(Bundle out){
        super.onSaveInstanceState(out);out.putBoolean("handled",handled);
    }
    @Override public void onRequestPermissionsResult(int request,String[] perms,int[] result){
        super.onRequestPermissionsResult(request,perms,result);
        if(request!=150)return;
        if(checkSelfPermission(Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED)toggle();
        else{Toast.makeText(this,"請允許相機權限，僅用來控制閃光燈",Toast.LENGTH_SHORT).show();finish();}
    }
    private void toggle(){
        try{
            startForegroundService(new Intent(this,TorchShortcutService.class).setAction(TorchShortcutService.TOGGLE));
            new Handler(getMainLooper()).postDelayed(this::finish,450);
        }catch(RuntimeException e){
            Toast.makeText(this,"系統限制，請先解鎖後再試",Toast.LENGTH_SHORT).show();finish();
        }
    }
}
