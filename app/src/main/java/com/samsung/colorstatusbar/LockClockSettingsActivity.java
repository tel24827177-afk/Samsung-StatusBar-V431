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
 text("七彩鎖屏時鐘｜TEST187");text("保留 TEST170 已成功的鎖屏桌布時鐘架構。新增 12 款造型及獨立日期色彩。原廠時鐘由 ClockFace 隱藏；本設定不修改解鎖機制。");
 preview=new RainbowLockClock.ClockView(this,p);preview.setBackgroundColor(0xff242432);root.addView(preview,new LinearLayout.LayoutParams(-1,dp(160)));preview.profile(profile);
 toggle("enabled","啟用自訂鎖屏時鐘");choice("style","時鐘造型",new String[]{"01 七彩流光粗體","02 七彩霓虹空心","03 極簡細體","04 水晶立體玻璃","05 奢華黃金","06 冰藍水晶","07 鈦銀金屬","08 粉藍柔光","09 科技等寬","10 藝術襯線","11 修長數字","12 七彩指針"});choice("mode","時鐘色彩模式",new String[]{"動態漸層","固定漸層","固定單色"});choice("palette","時鐘漸層色盤",new String[]{"跟隨造型／七彩","黃金","冰藍","鈦銀","粉藍","自訂三色","七彩螢光","七彩銀光"});color("fixed_color","時鐘固定單色",0xffffffff);color("custom1","時鐘自訂色 1",0xffff5050);color("custom2","時鐘自訂色 2",0xff38e6ff);color("custom3","時鐘自訂色 3",0xfff06bff);slider("speed","流動速度",1,10,4);choice("direction","流動方向",new String[]{"向右","向左","向下","向上"});slider("weight","字體粗細（0＝造型預設）",0,900,0);toggle("seconds","顯示秒數");toggle("date","顯示日期與星期");choice("date_format","日期格式",new String[]{"12月20日 星期日","12月20日 週日","12/20 週日","2026/12/20"});choice("date_mode","日期色彩",new String[]{"跟隨時鐘","獨立動態漸層","獨立固定漸層","獨立固定單色"});choice("date_palette","日期漸層色盤",new String[]{"七彩","黃金","冰藍","鈦銀","粉藍","自訂三色","七彩螢光","七彩銀光"});color("date_color","日期固定單色",0xffffffff);color("date_custom1","日期自訂色 1",0xffff5050);color("date_custom2","日期自訂色 2",0xff38e6ff);color("date_custom3","日期自訂色 3",0xfff06bff);
 Button swap=new Button(this);swap.setText(profile.equals("outer_")?"外螢幕設定（點擊切換內螢幕）":"內螢幕設定（點擊切換外螢幕）");root.addView(swap);swap.setOnClickListener(v->{profile=profile.equals("outer_")?"inner_":"outer_";render();});
 slider(profile+"size","時鐘大小（%）",12,30,23);slider(profile+"x","左右位置（%）",20,80,50);slider(profile+"y","上下位置（%）",10,65,22);slider(profile+"date_size","日期大小（相對時鐘 %）",12,40,23);slider(profile+"date_gap","日期向上間距（%）",-8,8,0);
 Button diag=new Button(this);diag.setText("查看鎖屏桌布診斷");root.addView(diag);diag.setOnClickListener(v->new android.app.AlertDialog.Builder(this).setTitle("鎖屏診斷").setMessage(com.samsung.colorstatusbar.preview.LocalVideoWallpaperService.clockReport+"\n不讀取密碼或畫面文字。").setPositiveButton("確定",null).show());
 Button off=new Button(this);off.setText("關閉自訂時鐘");root.addView(off);off.setOnClickListener(v->{p.edit().putBoolean("enabled",false).apply();Toast.makeText(this,"若曾隱藏原廠時鐘，請在 LockStar 恢復。",Toast.LENGTH_LONG).show();render();});
 }
 private TextView text(String s){TextView t=new TextView(this);t.setText(s);t.setTextSize(16);root.addView(t);return t;}
 private String hexColor(int color){return String.format(java.util.Locale.ROOT,"#%06X",color&0xffffff);}
 private void colorButton(Button b,String label,int color){
  b.setText(label+"  "+hexColor(color));
  android.graphics.drawable.GradientDrawable chip=new android.graphics.drawable.GradientDrawable();
  chip.setColor(color);chip.setCornerRadius(dp(4));chip.setStroke(dp(1),0xff888888);chip.setBounds(0,0,dp(26),dp(26));
  b.setCompoundDrawables(chip,null,null,null);b.setCompoundDrawablePadding(dp(8));
 }
 private void color(String key,String label,int def){
  Button b=new Button(this);colorButton(b,label,p.getInt(key,def));root.addView(b);
  b.setOnClickListener(v->showColorPicker(key,label,def,b));
 }
 private void showColorPicker(String key,String label,int def,Button target){
  final int original=p.getInt(key,def);
  final int[] selected={original};
  final boolean[] updating={false};
  ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);
  LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);panel.setPadding(dp(16),dp(8),dp(16),dp(12));scroll.addView(panel);
  LinearLayout samples=new LinearLayout(this);samples.setOrientation(LinearLayout.HORIZONTAL);panel.addView(samples);
  TextView before=new TextView(this),after=new TextView(this);
  for(TextView sw:new TextView[]{before,after}){sw.setGravity(android.view.Gravity.CENTER);sw.setTextSize(14);sw.setMinHeight(dp(52));samples.addView(sw,new LinearLayout.LayoutParams(0,dp(58),1));}
  before.setText("目前 "+hexColor(original));before.setBackgroundColor(original);before.setTextColor(contrast(original));
  TextView tip=new TextView(this);tip.setText("點選色塊，或使用下方拉桿微調任意顏色");panel.addView(tip);
  int[] colors={
   0xffffebee,0xffffe0b2,0xfffff9c4,0xffdcedc8,0xffb2ebf2,0xffe1bee7,
   0xfff44336,0xffff9800,0xffffeb3b,0xff8bc34a,0xff00bcd4,0xffab47bc,
   0xffe91e63,0xffff5722,0xffffc107,0xff4caf50,0xff2196f3,0xff673ab7,
   0xffad1457,0xffbf360c,0xff9e7900,0xff00796b,0xff0d47a1,0xff4a148c,
   0xfff8fafc,0xffd9e0e8,0xffaeb8c5,0xff7c8796,0xff616161,0xff303030,
   0xffffffff,0xffffd700,0xff00ff88,0xff00ffff,0xffff00ff,0xff000000
  };
  final TextView[] cells=new TextView[colors.length];
  final SeekBar[] bars=new SeekBar[3];final TextView[] labels=new TextView[3];
  final EditText hex=new EditText(this);hex.setSingleLine(true);hex.setTextSize(16);hex.setHint("#RRGGBB");
  hex.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS|android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
  final Runnable sync=()->{
   updating[0]=true;
   int c=selected[0];after.setText("選擇 "+hexColor(c));after.setBackgroundColor(c);after.setTextColor(contrast(c));
   int[] values={android.graphics.Color.red(c),android.graphics.Color.green(c),android.graphics.Color.blue(c)};
   String[] names={"紅 R","綠 G","藍 B"};
   for(int i=0;i<3;i++){bars[i].setProgress(values[i]);labels[i].setText(names[i]+"："+values[i]);}
   String h=hexColor(c);if(!h.equalsIgnoreCase(hex.getText().toString())){hex.setText(h);hex.setSelection(h.length());}
   for(int i=0;i<colors.length;i++){
    android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable();bg.setColor(colors[i]);bg.setCornerRadius(dp(5));
    bg.setStroke(dp(colors[i]==c?3:1),colors[i]==c?contrast(colors[i]):0xff9e9e9e);cells[i].setBackground(bg);
    cells[i].setText(colors[i]==c?"✓":"");cells[i].setTextColor(contrast(colors[i]));
   }
   updating[0]=false;
  };
  for(int row=0;row<6;row++){
   LinearLayout line=new LinearLayout(this);line.setOrientation(LinearLayout.HORIZONTAL);panel.addView(line);
   for(int col=0;col<6;col++){
    final int index=row*6+col;TextView cell=new TextView(this);cells[index]=cell;
    cell.setGravity(android.view.Gravity.CENTER);cell.setTextSize(20);cell.setContentDescription("色塊 "+hexColor(colors[index]));
    LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(39),1);lp.setMargins(dp(2),dp(2),dp(2),dp(2));line.addView(cell,lp);
    cell.setOnClickListener(v->{selected[0]=colors[index];sync.run();});
   }
  }
  String[] names={"紅 R","綠 G","藍 B"};int[] tint={0xffe53935,0xff43a047,0xff1e88e5};
  for(int i=0;i<3;i++){
   final int index=i;TextView t=new TextView(this);labels[i]=t;t.setText(names[i]);panel.addView(t);
   SeekBar bar=new SeekBar(this);bars[i]=bar;bar.setMax(255);bar.setProgressTintList(android.content.res.ColorStateList.valueOf(tint[i]));bar.setThumbTintList(android.content.res.ColorStateList.valueOf(tint[i]));panel.addView(bar);
   bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
    public void onStartTrackingTouch(SeekBar b){}public void onStopTrackingTouch(SeekBar b){}
    public void onProgressChanged(SeekBar b,int progress,boolean user){if(!user||updating[0])return;int[] rgb={android.graphics.Color.red(selected[0]),android.graphics.Color.green(selected[0]),android.graphics.Color.blue(selected[0])};rgb[index]=progress;selected[0]=android.graphics.Color.rgb(rgb[0],rgb[1],rgb[2]);sync.run();}
   });
  }
  TextView code=new TextView(this);code.setText("色碼（可選填）");panel.addView(code);panel.addView(hex);
  hex.addTextChangedListener(new android.text.TextWatcher(){
   public void beforeTextChanged(CharSequence s,int st,int count,int after){}
   public void onTextChanged(CharSequence s,int st,int before,int count){}
   public void afterTextChanged(android.text.Editable e){
    if(updating[0])return;String t=e.toString().trim();if(t.matches("#?[0-9a-fA-F]{6}")){selected[0]=android.graphics.Color.parseColor(t.startsWith("#")?t:"#"+t);sync.run();hex.setError(null);}
   }
  });
  sync.run();
  android.app.AlertDialog dialog=new android.app.AlertDialog.Builder(this).setTitle(label+"｜自訂色盤").setView(scroll)
   .setNegativeButton("取消",null).setNeutralButton("還原原色",null).setPositiveButton("套用",null).create();
  dialog.setOnShowListener(d->{
   dialog.getButton(android.app.AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v->{selected[0]=original;sync.run();});
   dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
    String t=hex.getText().toString().trim();if(!t.matches("#?[0-9a-fA-F]{6}")){hex.setError("請選色或輸入 6 位色碼");return;}
    p.edit().putInt(key,selected[0]).apply();colorButton(target,label,selected[0]);preview.invalidate();dialog.dismiss();
   });
  });
  dialog.show();
  if(dialog.getWindow()!=null)dialog.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN|android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
 }
 private int contrast(int c){return (android.graphics.Color.red(c)*299+android.graphics.Color.green(c)*587+android.graphics.Color.blue(c)*114)>145000?0xff111111:0xffffffff;}
 private void toggle(String key,String label){Switch sw=new Switch(this);sw.setText(label);sw.setChecked(p.getBoolean(key,false));root.addView(sw);sw.setOnCheckedChangeListener((b,c)->{p.edit().putBoolean(key,c).apply();preview.invalidate();});}
 private void choice(String key,String label,String[] items){text(label);Spinner sp=new Spinner(this);sp.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,items));sp.setSelection(Math.max(0,Math.min(items.length-1,p.getInt(key,0))));root.addView(sp);sp.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){public void onNothingSelected(android.widget.AdapterView<?> a){}public void onItemSelected(android.widget.AdapterView<?> a,View v,int i,long id){p.edit().putInt(key,i).apply();preview.invalidate();}});}
 private void slider(String key,String label,int min,int max,int def){int n=p.getInt(key,def);TextView t=text(label+"："+n);SeekBar sb=new SeekBar(this);sb.setMax(max-min);sb.setProgress(n-min);root.addView(sb);sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onStartTrackingTouch(SeekBar b){}public void onStopTrackingTouch(SeekBar b){}public void onProgressChanged(SeekBar b,int v,boolean user){t.setText(label+"："+(v+min));if(user){p.edit().putInt(key,v+min).apply();preview.invalidate();}}});}
}