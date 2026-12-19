package com.samsung.colorstatusbar;
import android.app.Activity;
import android.os.Bundle;
import android.content.SharedPreferences;
import android.widget.*;
import android.view.View;

public final class LockClockSettingsActivity extends Activity{
 private SharedPreferences p;private LinearLayout root;private RainbowLockClock.ClockView preview;private String profile="outer_";
 private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
 @Override public void onCreate(Bundle b){super.onCreate(b);p=getSharedPreferences(RainbowLockClock.PREF,0);render();}
 private void render(){ScrollView scroll=new ScrollView(this);root=new LinearLayout(this);root.setOrientation(1);root.setPadding(dp(16),dp(12),dp(16),dp(24));scroll.addView(root);setContentView(scroll);
 text("七彩鎖屏時鐘｜TEST171");text("保留 TEST170 已成功的鎖屏桌布時鐘架構。新增 12 款造型及獨立日期色彩。原廠時鐘由 ClockFace 隱藏；本設定不修改解鎖機制。");
 preview=new RainbowLockClock.ClockView(this,p);preview.setBackgroundColor(0xff242432);root.addView(preview,new LinearLayout.LayoutParams(-1,dp(160)));preview.profile(profile);
 toggle("enabled","啟用自訂鎖屏時鐘");choice("style","時鐘造型",new String[]{"01 七彩流光粗體","02 七彩霓虹空心","03 極簡細體","04 水晶立體玻璃","05 奢華黃金","06 冰藍水晶","07 鈦銀金屬","08 粉藍柔光","09 科技等寬","10 藝術襯線","11 修長數字","12 七彩指針"});choice("mode","時鐘色彩模式",new String[]{"動態漸層","固定漸層","固定單色"});choice("palette","時鐘漸層色盤",new String[]{"跟隨造型／七彩","黃金","冰藍","鈦銀","粉藍","自訂三色"});color("fixed_color","時鐘固定單色",0xffffffff);color("custom1","時鐘自訂色 1",0xffff5050);color("custom2","時鐘自訂色 2",0xff38e6ff);color("custom3","時鐘自訂色 3",0xfff06bff);slider("speed","流動速度",1,10,4);choice("direction","流動方向",new String[]{"向右","向左","向下","向上"});slider("weight","字體粗細（0＝造型預設）",0,900,0);toggle("seconds","顯示秒數");toggle("date","顯示日期與星期");choice("date_format","日期格式",new String[]{"12月20日 星期日","12月20日 週日","12/20 週日","2026/12/20"});choice("date_mode","日期色彩",new String[]{"跟隨時鐘","獨立動態漸層","獨立固定漸層","獨立固定單色"});choice("date_palette","日期漸層色盤",new String[]{"七彩","黃金","冰藍","鈦銀","粉藍","自訂三色"});color("date_color","日期固定單色",0xffffffff);color("date_custom1","日期自訂色 1",0xffff5050);color("date_custom2","日期自訂色 2",0xff38e6ff);color("date_custom3","日期自訂色 3",0xfff06bff);
 Button swap=new Button(this);swap.setText(profile.equals("outer_")?"外螢幕設定（點擊切換內螢幕）":"內螢幕設定（點擊切換外螢幕）");root.addView(swap);swap.setOnClickListener(v->{profile=profile.equals("outer_")?"inner_":"outer_";render();});
 slider(profile+"size","時鐘大小（%）",12,30,23);slider(profile+"x","左右位置（%）",20,80,50);slider(profile+"y","上下位置（%）",10,65,22);slider(profile+"date_size","日期大小（相對時鐘 %）",12,40,23);slider(profile+"date_gap","日期向上間距（%）",-8,8,0);
 Button diag=new Button(this);diag.setText("查看鎖屏桌布診斷");root.addView(diag);diag.setOnClickListener(v->new android.app.AlertDialog.Builder(this).setTitle("鎖屏診斷").setMessage(com.samsung.colorstatusbar.preview.LocalVideoWallpaperService.clockReport+"\n不讀取密碼或畫面文字。").setPositiveButton("確定",null).show());
 Button off=new Button(this);off.setText("關閉自訂時鐘");root.addView(off);off.setOnClickListener(v->{p.edit().putBoolean("enabled",false).apply();Toast.makeText(this,"若曾隱藏原廠時鐘，請在 LockStar 恢復。",Toast.LENGTH_LONG).show();render();});
 }
 private TextView text(String s){TextView t=new TextView(this);t.setText(s);t.setTextSize(16);root.addView(t);return t;}
 private void color(String key,String label,int def){
  Button b=new Button(this);int value=p.getInt(key,def);b.setText(label+"  "+String.format(java.util.Locale.ROOT,"#%06X",value&0xffffff));root.addView(b);
  b.setOnClickListener(v->{EditText field=new EditText(this);field.setSingleLine();field.setText(String.format(java.util.Locale.ROOT,"#%06X",p.getInt(key,def)&0xffffff));new android.app.AlertDialog.Builder(this).setTitle(label+"（RGB 色碼）").setView(field).setNegativeButton("取消",null).setPositiveButton("儲存",(d,i)->{try{String t=field.getText().toString().trim();if(!t.matches("#?[0-9a-fA-F]{6}"))throw new IllegalArgumentException();int c=android.graphics.Color.parseColor(t.startsWith("#")?t:"#"+t);p.edit().putInt(key,c).apply();b.setText(label+"  "+String.format(java.util.Locale.ROOT,"#%06X",c&0xffffff));preview.invalidate();}catch(IllegalArgumentException e){Toast.makeText(this,"請輸入 6 位 RGB 色碼，例如 #FF00FF",Toast.LENGTH_LONG).show();}}).show();});
 }
 private void toggle(String key,String label){Switch sw=new Switch(this);sw.setText(label);sw.setChecked(p.getBoolean(key,false));root.addView(sw);sw.setOnCheckedChangeListener((b,c)->{p.edit().putBoolean(key,c).apply();preview.invalidate();});}
 private void choice(String key,String label,String[] items){text(label);Spinner sp=new Spinner(this);sp.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,items));sp.setSelection(Math.max(0,Math.min(items.length-1,p.getInt(key,0))));root.addView(sp);sp.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){public void onNothingSelected(android.widget.AdapterView<?> a){}public void onItemSelected(android.widget.AdapterView<?> a,View v,int i,long id){p.edit().putInt(key,i).apply();preview.invalidate();}});}
 private void slider(String key,String label,int min,int max,int def){int n=p.getInt(key,def);TextView t=text(label+"："+n);SeekBar sb=new SeekBar(this);sb.setMax(max-min);sb.setProgress(n-min);root.addView(sb);sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onStartTrackingTouch(SeekBar b){}public void onStopTrackingTouch(SeekBar b){}public void onProgressChanged(SeekBar b,int v,boolean user){t.setText(label+"："+(v+min));if(user){p.edit().putInt(key,v+min).apply();preview.invalidate();}}});}
}