package com.samsung.colorstatusbar;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
/** Common settings-only appearance. Retains existing wallpaper_ui preferences. */
public class SettingsThemeActivity extends Activity {
 private SharedPreferences appearance;
 private boolean dark;
 private int accent;
 private int rainbowFingerprint;
 @Override public void onCreate(Bundle state){
  appearance=getSharedPreferences("wallpaper_ui",MODE_PRIVATE);
  dark=appearance.getBoolean("dark",false);accent=appearance.getInt("accent",0);rainbowFingerprint=tw.rainbow.zhuyin.RainbowUi.fingerprint(this);
  setTheme((dark||tw.rainbow.zhuyin.RainbowUi.synced(this))?android.R.style.Theme_Material_NoActionBar:android.R.style.Theme_Material_Light_NoActionBar);
  super.onCreate(state);tw.rainbow.zhuyin.RainbowUi.window(this);
 }
 @Override protected void onResume(){
  super.onResume();
  if(appearance!=null&&(dark!=appearance.getBoolean("dark",false)||accent!=appearance.getInt("accent",0)||rainbowFingerprint!=tw.rainbow.zhuyin.RainbowUi.fingerprint(this)))recreate();
 }
 protected int settingsBackground(){return tw.rainbow.zhuyin.RainbowUi.synced(this)?tw.rainbow.zhuyin.RainbowUi.background(this):dark?0xff181818:Color.WHITE;}
 protected int settingsForeground(){return (dark||tw.rainbow.zhuyin.RainbowUi.synced(this))?0xfff4f4f4:Color.BLACK;}
 private int contrasting(int color){return (Color.red(color)*299+Color.green(color)*587+Color.blue(color)*114)/1000>145?Color.BLACK:Color.WHITE;}
 protected void styleSettings(View view){
  if(tw.rainbow.zhuyin.RainbowUi.synced(this)){tw.rainbow.zhuyin.RainbowUi.stylePage(view);return;}
  if("palette-swatch".equals(view.getTag()))return;
  if(accent!=0){
   int control=accent|0xff000000;
   ColorStateList active=new ColorStateList(new int[][]{new int[]{-android.R.attr.state_enabled},new int[]{android.R.attr.state_checked},new int[]{}},new int[]{dark?0xff555555:0xffbbbbbb,control,dark?0xff999999:0xff777777});
   if(view instanceof Switch){Switch sw=(Switch)view;sw.setThumbTintList(active);sw.setTrackTintList(new ColorStateList(new int[][]{new int[]{android.R.attr.state_checked},new int[]{}},new int[]{(control&0xffffff)|0x66000000,dark?0xff555555:0xffbdbdbd}));}
   else if(view instanceof CompoundButton)((CompoundButton)view).setButtonTintList(active);
   else if(view instanceof Button){view.setBackgroundTintList(ColorStateList.valueOf(control));((Button)view).setTextColor(contrasting(control));}
   if(view instanceof SeekBar){SeekBar bar=(SeekBar)view;bar.setProgressTintList(ColorStateList.valueOf(control));bar.setThumbTintList(ColorStateList.valueOf(control));}
  }
  if(view instanceof ViewGroup){ViewGroup group=(ViewGroup)view;for(int i=0;i<group.getChildCount();i++)styleSettings(group.getChildAt(i));}
 }
 protected void showThemeSettings(){
  new AlertDialog.Builder(this).setTitle("共用介面設定").setItems(new String[]{"淺色模式","深色模式","預設色","海洋藍","紫色","青綠色","自訂主題顏色"},(d,i)->{
   if(i==6){customTheme();return;}
   SharedPreferences.Editor e=appearance.edit();
   if(i<2)e.putBoolean("dark",i==1);else e.putInt("accent",new int[]{0,0xff2962b8,0xff7750a3,0xff087e80}[i-2]);
   e.apply();recreate();
  }).setNegativeButton("取消",null).show();
 }
 private void customTheme(){
  EditText edit=new EditText(this);edit.setSingleLine(true);edit.setText(String.format(java.util.Locale.ROOT,"#%06X",(accent==0?0xff087e80:accent)&0xffffff));
  AlertDialog d=new AlertDialog.Builder(this).setTitle("自訂主題顏色（#RRGGBB）").setView(edit).setNegativeButton("取消",null).setPositiveButton("套用",null).create();
  d.setOnShowListener(v->d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(btn->{
   String value=edit.getText().toString().trim();if(!value.matches("#[0-9a-fA-F]{6}")){edit.setError("請輸入 #RRGGBB");return;}
   appearance.edit().putInt("accent",Color.parseColor(value)).apply();d.dismiss();recreate();
  }));d.show();
 }
}
