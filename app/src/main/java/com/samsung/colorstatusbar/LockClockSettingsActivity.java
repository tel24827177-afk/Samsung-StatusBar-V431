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
 text("七彩鎖屏時鐘｜TEST170");text("TEST170 改由本 App 的鎖屏影片桌布繪製即時時鐘。請先使用本 App 的鎖屏動態桌布，保留原廠時鐘測試。若密碼頁顯示桌布，時鐘可能留在背景，但不覆蓋按鍵。");
 preview=new RainbowLockClock.ClockView(this,p);preview.setBackgroundColor(0xff242432);root.addView(preview,new LinearLayout.LayoutParams(-1,dp(160)));preview.profile(profile);
 toggle("enabled","啟用自訂鎖屏時鐘");choice("style","時鐘造型",new String[]{"七彩粗體","霓虹空心","極簡細體"});choice("mode","色彩模式",new String[]{"動態七彩","固定七彩","固定白色"});slider("speed","流動速度",1,10,4);toggle("date","顯示日期與星期");toggle("seconds","顯示秒數");
 Button swap=new Button(this);swap.setText(profile.equals("outer_")?"外螢幕設定（點擊切換內螢幕）":"內螢幕設定（點擊切換外螢幕）");root.addView(swap);swap.setOnClickListener(v->{profile=profile.equals("outer_")?"inner_":"outer_";render();});
 slider(profile+"size","時鐘大小（%）",12,30,23);slider(profile+"x","左右位置（%）",20,80,50);slider(profile+"y","上下位置（%）",10,65,22);
 Button diag=new Button(this);diag.setText("查看鎖屏桌布診斷");root.addView(diag);diag.setOnClickListener(v->new android.app.AlertDialog.Builder(this).setTitle("鎖屏診斷").setMessage(com.samsung.colorstatusbar.preview.LocalVideoWallpaperService.clockReport+"\n不讀取密碼或畫面文字。").setPositiveButton("確定",null).show());
 Button off=new Button(this);off.setText("關閉自訂時鐘");root.addView(off);off.setOnClickListener(v->{p.edit().putBoolean("enabled",false).apply();Toast.makeText(this,"若曾隱藏原廠時鐘，請在 LockStar 恢復。",Toast.LENGTH_LONG).show();render();});
 }
 private TextView text(String s){TextView t=new TextView(this);t.setText(s);t.setTextSize(16);root.addView(t);return t;}
 private void toggle(String key,String label){Switch sw=new Switch(this);sw.setText(label);sw.setChecked(p.getBoolean(key,false));root.addView(sw);sw.setOnCheckedChangeListener((b,c)->{p.edit().putBoolean(key,c).apply();preview.invalidate();});}
 private void choice(String key,String label,String[] items){text(label);Spinner sp=new Spinner(this);sp.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,items));sp.setSelection(Math.max(0,Math.min(items.length-1,p.getInt(key,0))));root.addView(sp);sp.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){public void onNothingSelected(android.widget.AdapterView<?> a){}public void onItemSelected(android.widget.AdapterView<?> a,View v,int i,long id){p.edit().putInt(key,i).apply();preview.invalidate();}});}
 private void slider(String key,String label,int min,int max,int def){int n=p.getInt(key,def);TextView t=text(label+"："+n);SeekBar sb=new SeekBar(this);sb.setMax(max-min);sb.setProgress(n-min);root.addView(sb);sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onStartTrackingTouch(SeekBar b){}public void onStopTrackingTouch(SeekBar b){}public void onProgressChanged(SeekBar b,int v,boolean user){t.setText(label+"："+(v+min));if(user){p.edit().putInt(key,v+min).apply();preview.invalidate();}}});}
}