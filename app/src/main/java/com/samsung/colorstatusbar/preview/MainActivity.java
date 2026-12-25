package com.samsung.colorstatusbar.preview;
import android.app.Activity;import android.os.Bundle;import android.content.Intent;import android.content.SharedPreferences;import android.provider.Settings;import android.net.Uri;import android.view.View;import android.graphics.Color;import android.graphics.drawable.GradientDrawable;import android.widget.*;
public class MainActivity extends com.samsung.colorstatusbar.SettingsThemeActivity{
 private SharedPreferences p;private LinearLayout root;private Spinner colorPicker;
 private void checkbox(String key,String label,boolean value){CheckBox c=new CheckBox(this);c.setText(label);c.setTextSize(17);c.setChecked(p.getBoolean(key,value));root.addView(c);c.setOnCheckedChangeListener((b,checked)->{SharedPreferences.Editor editor=p.edit().putBoolean(key,checked);
 if(checked && "notifications".equals(key)){editor.putBoolean("always",false).putBoolean("enabled",true);}
 if(checked && "always".equals(key)){editor.putBoolean("notifications",false).putBoolean("enabled",true);}
 editor.apply();if(checked && ("notifications".equals(key)||"always".equals(key))){recreate();}else refresh();});}
 private void slider(String key,String label,int min,int max,int def){TextView t=new TextView(this);t.setText(label+"："+p.getInt(key,def));root.addView(t);SeekBar s=new SeekBar(this);s.setMax(max-min);s.setProgress(p.getInt(key,def)-min);root.addView(s);s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar b,int v,boolean user){t.setText(label+"："+(v+min));}public void onStartTrackingTouch(SeekBar b){}public void onStopTrackingTouch(SeekBar b){p.edit().putInt(key,b.getProgress()+min).apply();refresh();}});}
 private void button(String label,View.OnClickListener f){Button b=new Button(this);b.setText(label);root.addView(b);b.setOnClickListener(f);}
 @Override public void onCreate(Bundle b){super.onCreate(b);if(!getIntent().hasExtra("edge_section")){RainbowDashboard.show(this,()->showThemeSettings());return;}p=getSharedPreferences("edge",0);p.edit().putBoolean("access_mode",true).putBoolean("v417_top_separate",false).putBoolean("v422_cover_joined",true).apply();ScrollView scroll=new ScrollView(this);root=new LinearLayout(this);root.setOrientation(1);root.setPadding(24,24,24,40);scroll.addView(root);setContentView(scroll);

 button("共用介面設定（淺色／深色／主題色）",v->showThemeSettings());
 button("七彩注音鍵盤（TEST47 整合版）",v->startActivity(new Intent(this,tw.rainbow.zhuyin.SettingsActivity.class)));
 button("七彩玻璃煙火主題中心（TEST187）",v->startActivity(new Intent(this,GlassThemeActivity.class)));
 button("七彩鎖屏時鐘（TEST187）",v->startActivity(new Intent(this,com.samsung.colorstatusbar.LockClockSettingsActivity.class)));
 TextView integratedInfo = new TextView(this);
 integratedInfo.setText("V4.30 整合測試：七彩邊框沿用 V4.29 原有程式。狀態列 V3 在另一個設定畫面，請分別手動啟用兩項無障礙服務。初次測試先關閉舊 App 的同類無障礙服務，避免重疊；不必卸載舊版。");
 integratedInfo.setTextSize(16); root.addView(integratedInfo);
 button("影片動態桌布（選取影片／預覽／套用）",v->startActivity(new Intent(this,VideoWallpaperActivity.class)));
 button("Pinterest 素材下載（影片／照片／GIF）",v->startActivity(new Intent(this,PinterestDownloadActivity.class)));
 Button statusSettings = new Button(this);statusSettings.setText("開啟彩色狀態列 V3 設定");root.addView(statusSettings);
 statusSettings.setOnClickListener(v -> startActivity(new Intent(this, com.samsung.colorstatusbar.StatusBarSettingsActivity.class)));
 TextView title=new TextView(this);title.setText("七彩邊框 V4.29｜整合測試 V4.30");title.setTextSize(22);root.addView(title);
 TextView info=new TextView(this);info.setText("V4.24 保留你實機確認的 V4.22 外螢幕四邊銜接方式，移除 V4.17 衝突實驗。鎖屏、底部邊框、觸控穿透與內螢幕維持原邏輯；請手動啟用無障礙服務。");root.addView(info);
 checkbox("enabled","開啟八色邊框",false);checkbox("always","螢幕亮起持續顯示",true);checkbox("notifications","任何 App 通知來時亮邊（預設關閉）",false);checkbox("charging","充電期間持續顯示七彩邊框（拔除後停止）",false);
 TextView colorTitle=new TextView(this);colorTitle.setText("邊框色彩：八色流動、單色、自訂多色或時鐘式漸層");colorTitle.setTextSize(18);root.addView(colorTitle);
 final String[] colors={"🌈 八色流動","自訂多色（2～5 色）","紅色","橘色","黃色","綠色","青色","藍色","紫色","白色","時鐘式七彩漸層","七彩螢光","七彩銀光"};
 colorPicker=new Spinner(this);ArrayAdapter<String> ca=new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,colors);colorPicker.setAdapter(ca);
 int currentMode=p.getInt("mode",-1);colorPicker.setSelection(currentMode==-4?11:currentMode==-5?12:currentMode==-3?10:currentMode==-1?0:currentMode==-2?1:Math.max(2,Math.min(9,currentMode+2)));
 root.addView(colorPicker);colorPicker.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){public void onNothingSelected(android.widget.AdapterView<?> parent){}public void onItemSelected(android.widget.AdapterView<?> parent,View v,int pos,long id){int selected=pos==12?-5:pos==11?-4:pos==10?-3:pos==0?-1:pos==1?-2:pos-2;if(p.getInt("mode",-1)!=selected){p.edit().putInt("mode",selected).apply();refresh();}}});
 addEdgeGradientSettings();
 TextView directionLabel=new TextView(this);directionLabel.setText("七彩邊框流動方向");directionLabel.setTextSize(18);root.addView(directionLabel);
 Spinner directionPicker=new Spinner(this);final String[] directions={"順時針","逆時針","兩邊一起往中間"};directionPicker.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,directions));directionPicker.setSelection(Math.max(0,Math.min(2,p.getInt("flow_direction",0))));root.addView(directionPicker);
 directionPicker.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){public void onNothingSelected(android.widget.AdapterView<?> parent){}public void onItemSelected(android.widget.AdapterView<?> parent,View v,int pos,long id){if(p.getInt("flow_direction",0)!=pos){p.edit().putInt("flow_direction",pos).apply();refresh();}}});
 TextView countLabel=new TextView(this);countLabel.setText("自訂多色：選擇顏色數量");countLabel.setTextSize(18);root.addView(countLabel);
 Spinner countSpinner=new Spinner(this);String[] counts={"2 個顏色","3 個顏色","4 個顏色","5 個顏色"};countSpinner.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,counts));countSpinner.setSelection(Math.max(0,Math.min(3,p.getInt("multi_count",3)-2)));root.addView(countSpinner);
 LinearLayout swatches=new LinearLayout(this);swatches.setOrientation(LinearLayout.HORIZONTAL);root.addView(swatches);
 countSpinner.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){public void onNothingSelected(android.widget.AdapterView<?> a){}public void onItemSelected(android.widget.AdapterView<?> a,View v,int position,long id){if(p.getInt("multi_count",3)!=position+2){p.edit().putInt("multi_count",position+2).apply();refresh();}populateSwatches(swatches,position+2);}});
 populateSwatches(swatches,p.getInt("multi_count",3));
 TextView presetsLabel=new TextView(this);presetsLabel.setText("預設多色組合（點一下可套用，再個別調整）");root.addView(presetsLabel);
 int[][] presets={{0xff00e5e5,0xffe100ce,0xfffd3209,0xff00d86c,0xff4a00ec},{0xff32d8ff,0xff2970ff,0xff8b33fa,0xffff80e8,0xff67ffde},{0xffff402f,0xffffa023,0xffffef3c,0xff63f34e,0xff00cfe7},{0xffffbfcf,0xffff63ab,0xff994ee4,0xff4a91e9,0xff67e5ff}};
 for(int n=0;n<presets.length;n++){final int idx=n;Button preset=new Button(this);preset.setText("多色預設 "+(n+1));root.addView(preset);preset.setOnClickListener(v->{SharedPreferences.Editor editor=p.edit().putInt("mode",-2);for(int j=0;j<5;j++)editor.putInt("multi_color_"+j,presets[idx][j]);editor.apply();colorPicker.setSelection(1);populateSwatches(swatches,p.getInt("multi_count",3));refresh();});}
 button("保存並套用多色色盤",v->{
  int count=Math.max(2,Math.min(5,p.getInt("multi_count",3)));
  SharedPreferences.Editor e=p.edit().putInt("mode",-2).putInt("multi_count",count).putInt("saved_palette_count",count);
  for(int j=0;j<5;j++){int c=p.getInt("multi_color_"+j,DEFAULT_MULTI[j]);e.putInt("multi_color_"+j,c).putInt("saved_palette_color_"+j,c);}
  e.putBoolean("saved_palette_exists",true).putLong("palette_refresh_token",System.nanoTime());
  if(!e.commit()){Toast.makeText(this,"儲存失敗，請再試一次",Toast.LENGTH_LONG).show();return;}
  colorPicker.setSelection(1);populateSwatches(swatches,count);refresh();
  Toast.makeText(this,"已儲存並套用 "+count+" 色；可隨時載入",Toast.LENGTH_SHORT).show();
 });
 button("載入已儲存的自訂色盤",v->{
  if(!p.getBoolean("saved_palette_exists",false)){Toast.makeText(this,"尚未儲存自訂色盤",Toast.LENGTH_SHORT).show();return;}
  int count=Math.max(2,Math.min(5,p.getInt("saved_palette_count",3)));
  SharedPreferences.Editor e=p.edit().putInt("mode",-2).putInt("multi_count",count).putLong("palette_refresh_token",System.nanoTime());
  for(int j=0;j<5;j++)e.putInt("multi_color_"+j,p.getInt("saved_palette_color_"+j,DEFAULT_MULTI[j]));
  if(!e.commit()){Toast.makeText(this,"載入失敗，請再試一次",Toast.LENGTH_LONG).show();return;}
  colorPicker.setSelection(1);countSpinner.setSelection(count-2);populateSwatches(swatches,count);refresh();
  Toast.makeText(this,"已載入自訂色盤",Toast.LENGTH_SHORT).show();
 });
 TextView accessInfo=new TextView(this);accessInfo.setText("主要邊框模式：無障礙覆蓋視窗（需手動授權；不讀取畫面內容）");accessInfo.setTextSize(16);root.addView(accessInfo);
 button("前往無障礙服務設定（請手動同意）",v->startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
 button("重新載入主要邊框",v->{sendBroadcast(new Intent("edge.preview.ACCESS_REFRESH").setPackage(getPackageName()));refresh();});
 slider("seconds","通知亮起秒數",5,60,10);slider("thick","邊框粗細 dp",2,14,4);slider("opacity","邊框透明度 %",10,100,90);slider("speed","流動速度",2,80,15);
 button("授權懸浮視窗",v->startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:"+getPackageName()))));
 button("設定通知存取權限",v->startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
 button("檢查通知監聽授權",v->{
 boolean allowed=false;
 try{android.app.NotificationManager nm=(android.app.NotificationManager)getSystemService(NOTIFICATION_SERVICE);
 allowed=nm.isNotificationListenerAccessGranted(new android.content.ComponentName(this,EdgeNotificationListener.class));}catch(Exception ignored){}
 new android.app.AlertDialog.Builder(this).setTitle("V4.24 通知監聽權限")
 .setMessage(allowed?"已授權通知存取。收到其他 App 的新通知時，應顯示七彩邊框。":"尚未授權通知存取！請點『設定通知存取權限』，開啟八色邊框測試版，否則無法接收 LINE、微信或其他 App 的通知事件。")
 .setPositiveButton("確定",null).show();
 });
 button("啟動／更新邊框",v->{p.edit().putBoolean("enabled",true).apply();refresh();Toast.makeText(this,"已啟用邊框；若未出現請確認無障礙服務已授權",Toast.LENGTH_LONG).show();});
 button("查看鎖屏診斷",v->{new android.app.AlertDialog.Builder(this).setTitle("最近鎖屏／亮屏狀態變化").setMessage(p.getString("diagnostic_history",p.getString("diagnostic","尚無紀錄；請先開啟邊框、鎖屏後解鎖，再按此按鈕。"))+"\n注意：這不能判斷系統是否實際顯示了邊框。").setPositiveButton("確定",null).show();});
 button("測試充電亮起",v->{p.edit().putBoolean("enabled",true).putBoolean("charging",true).apply();Intent i=new Intent("edge.preview.CHARGE_TEST");i.setPackage(getPackageName());sendBroadcast(i);refresh();});
 button("測試通知亮起",v->{p.edit().putBoolean("enabled",true).putBoolean("always",false).putBoolean("notifications",true).apply();Intent i=new Intent("edge.preview.NOTIFY");i.setPackage(getPackageName());sendBroadcast(i);refresh();});
 button("停止邊框",v->{p.edit().putBoolean("enabled",false).apply();refresh();});styleSettings(root);RainbowDashboard.openSection(root,scroll,getIntent().getIntExtra("edge_section",0));}
 private void populateSwatches(LinearLayout bar,int count){bar.removeAllViews();for(int i=0;i<count;i++){final int slot=i;int color=p.getInt("multi_color_"+i,DEFAULT_MULTI[i]);Button b=new Button(this);b.setText("色"+(i+1));b.setTag("palette-swatch");b.setAllCaps(false);b.setMinHeight(0);b.setMinimumHeight(0);b.setPadding(0,0,0,0);b.setTextColor((Color.red(color)*299+Color.green(color)*587+Color.blue(color)*114)/1000>145?Color.BLACK:Color.WHITE);b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(color));bar.addView(b,new LinearLayout.LayoutParams(0,Math.round(48*getResources().getDisplayMetrics().density),1));b.setOnClickListener(v->showRgbPicker(slot,bar));}}
 private static final int[] DEFAULT_MULTI={0xff00e5e5,0xffe100ce,0xfffd3209,0xff00d86c,0xff4a00ec};
 private void showRgbPicker(int slot,LinearLayout swatches){int current=p.getInt("multi_color_"+slot,DEFAULT_MULTI[slot]);LinearLayout dialog=new LinearLayout(this);dialog.setPadding(28,18,28,12);dialog.setOrientation(LinearLayout.VERTICAL);TextView preview=new TextView(this);preview.setText("顏色 "+(slot+1)+" 預覽");preview.setGravity(android.view.Gravity.CENTER);preview.setTextSize(20);dialog.addView(preview,new LinearLayout.LayoutParams(-1,95));int[] channels={Color.red(current),Color.green(current),Color.blue(current)};String[] names={"紅 R","綠 G","藍 B"};for(int j=0;j<3;j++){final int ch=j;TextView text=new TextView(this);text.setText(names[j]+"："+channels[j]);dialog.addView(text);SeekBar slider=new SeekBar(this);slider.setMax(255);slider.setProgress(channels[j]);dialog.addView(slider);slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar s,int value,boolean user){channels[ch]=value;text.setText(names[ch]+"："+value);int c=Color.rgb(channels[0],channels[1],channels[2]);preview.setBackgroundColor(c);preview.setTextColor((channels[0]*299+channels[1]*587+channels[2]*114)/1000>145?Color.BLACK:Color.WHITE);}public void onStartTrackingTouch(SeekBar s){}public void onStopTrackingTouch(SeekBar s){}});}preview.setBackgroundColor(current);preview.setTextColor((Color.red(current)*299+Color.green(current)*587+Color.blue(current)*114)/1000>145?Color.BLACK:Color.WHITE);styleSettings(dialog);new android.app.AlertDialog.Builder(this).setTitle("自訂第 "+(slot+1)+" 色").setView(dialog).setNegativeButton("取消",null).setPositiveButton("保存顏色",(d,w)->{if(!p.edit().putInt("multi_color_"+slot,Color.rgb(channels[0],channels[1],channels[2])).putInt("mode",-2).putLong("palette_refresh_token",System.nanoTime()).commit()){Toast.makeText(this,"儲存失敗，請再試一次",Toast.LENGTH_LONG).show();return;}colorPicker.setSelection(1);populateSwatches(swatches,p.getInt("multi_count",3));refresh();}).show();}
 private void addEdgeGradientSettings(){
  LinearLayout parent=root;
  Button expand=new Button(this);expand.setText("展開｜邊框時鐘式漸層色彩");parent.addView(expand);
  LinearLayout panel=new LinearLayout(this);panel.setOrientation(1);panel.setVisibility(View.GONE);parent.addView(panel);
  expand.setOnClickListener(v->{boolean open=panel.getVisibility()!=View.VISIBLE;panel.setVisibility(open?View.VISIBLE:View.GONE);expand.setText((open?"收合":"展開")+"｜邊框時鐘式漸層色彩");});
  root=panel;
  TextView note=new TextView(this);note.setText("請在上方邊框色彩選擇「時鐘式七彩漸層」啟用。原有八色及自訂多色設定不變。此處速度及方向只影響新模式。");root.addView(note);
  button("啟用時鐘式七彩漸層",v->{p.edit().putInt("mode",-3).apply();colorPicker.setSelection(10);refresh();});
  edgeChoice("fx_mode","邊框色彩模式",new String[]{"動態漸層","固定漸層","固定單色"});
  edgeChoice("fx_palette","邊框漸層色盤",new String[]{"七彩","黃金","冰藍","鈦銀","粉藍","自訂三色","跟隨狀態列七色","七彩螢光","七彩銀光"});
  edgeColor("fx_fixed","固定單色",0xffffffff);
  edgeColor("fx_custom1","自訂色 1",0xffff5050);
  edgeColor("fx_custom2","自訂色 2",0xff38e6ff);
  edgeColor("fx_custom3","自訂色 3",0xfff06bff);
  slider("fx_speed","漸層流動速度",1,10,4);
  edgeChoice("fx_direction","漸層流動方向",new String[]{"向右","向左","向下","向上","順時針","逆時針"});
  root=parent;
 }
 private void edgeChoice(String key,String title,String[] choices){
  TextView name=new TextView(this);name.setText(title);root.addView(name);
  Spinner sp=new Spinner(this);sp.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,choices));sp.setSelection(Math.max(0,Math.min(choices.length-1,p.getInt(key,0))));root.addView(sp);
  sp.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){public void onNothingSelected(android.widget.AdapterView<?> a){}public void onItemSelected(android.widget.AdapterView<?> a,View v,int i,long id){if(p.getInt(key,0)!=i)p.edit().putInt(key,i).apply();}});
 }
 private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
 private void edgeColor(String key,String title,int def){Button b=new Button(this);b.setTag("palette-swatch");colorButton(b,title,p.getInt(key,def));root.addView(b);b.setOnClickListener(v->showColorPicker(key,title,def,b));}
 private String hexColor(int color){return String.format(java.util.Locale.ROOT,"#%06X",color&0xffffff);}
 private void colorButton(Button b,String label,int color){
  b.setText(label+"  "+hexColor(color));
  android.graphics.drawable.GradientDrawable chip=new android.graphics.drawable.GradientDrawable();
  chip.setColor(color);chip.setCornerRadius(dp(4));chip.setStroke(dp(1),0xff888888);chip.setBounds(0,0,dp(26),dp(26));
  b.setCompoundDrawables(chip,null,null,null);b.setCompoundDrawablePadding(dp(8));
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
    p.edit().putInt(key,selected[0]).apply();colorButton(target,label,selected[0]);dialog.dismiss();
   });
  });
  dialog.show();
  if(dialog.getWindow()!=null)dialog.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN|android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
 }
 private int contrast(int c){return (android.graphics.Color.red(c)*299+android.graphics.Color.green(c)*587+android.graphics.Color.blue(c)*114)>145000?0xff111111:0xffffffff;}

 private void refresh(){sendBroadcast(new Intent("edge.preview.ACCESS_REFRESH").setPackage(getPackageName()));try{startService(new Intent(this,EdgeService.class));}catch(Exception e){Toast.makeText(this,e.toString(),Toast.LENGTH_LONG).show();}}
}
