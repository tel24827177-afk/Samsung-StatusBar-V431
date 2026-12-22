package com.samsung.colorstatusbar.preview;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.*;

public final class RainbowDashboard {
 private final MainActivity a;
 private final int columns;
 private final LinearLayout root;
 private final int[] RAINBOW;
 private RainbowDashboard(MainActivity activity){a=activity;RAINBOW=tw.rainbow.zhuyin.RainbowUi.colors(a);columns=a.getResources().getConfiguration().screenWidthDp>=600?4:2;root=vertical();}
 static void show(MainActivity a,Runnable theme){new RainbowDashboard(a).build(theme);}
 private int dp(float v){return Math.round(v*a.getResources().getDisplayMetrics().density);}
 private LinearLayout vertical(){LinearLayout l=new LinearLayout(a);l.setOrientation(1);return l;}
 private TextView text(CharSequence s,int size,boolean bold){TextView t=new TextView(a);t.setText(s);t.setTextSize(size);t.setTextColor(tw.rainbow.zhuyin.RainbowUi.foreground(a));t.setGravity(Gravity.CENTER);if(bold)t.setTypeface(android.graphics.Typeface.DEFAULT,1);return t;}
 private void open(Class<?> cls){a.startActivity(new Intent(a,cls));}
 private void edge(int section){a.startActivity(new Intent(a,MainActivity.class).putExtra("edge_section",section));}
 private void backup(int mode){a.startActivity(new Intent(a,RainbowBackupActivity.class).putExtra("mode",mode));}
 private void build(Runnable theme){
  ScrollView scroll=new ScrollView(a);scroll.setFillViewport(true);scroll.setBackground(tw.rainbow.zhuyin.RainbowUi.pageBackground(a));
  root.setPadding(dp(8),dp(6),dp(8),dp(18));scroll.addView(root);a.setContentView(scroll);
  android.view.Window w=a.getWindow();w.setStatusBarColor(tw.rainbow.zhuyin.RainbowUi.background(a));w.setNavigationBarColor(tw.rainbow.zhuyin.RainbowUi.background(a));tw.rainbow.zhuyin.RainbowUi.bars(a,tw.rainbow.zhuyin.RainbowUi.contrast(tw.rainbow.zhuyin.RainbowUi.background(a))==Color.BLACK);
  FrameLayout header=new FrameLayout(a);header.setBackground(tw.rainbow.zhuyin.RainbowUi.classic(a)?tw.rainbow.zhuyin.RainbowUi.glass(a,0):new Glass(0,0xff11183e));root.addView(header,new LinearLayout.LayoutParams(-1,dp(columns==4?138:125)));
  if(!tw.rainbow.zhuyin.RainbowUi.classic(a))header.addView(new Aurora(a),new FrameLayout.LayoutParams(-1,-1));
  LinearLayout title=vertical();title.setGravity(Gravity.CENTER);title.setPadding(dp(42),dp(4),dp(42),dp(4));header.addView(title,new FrameLayout.LayoutParams(-1,-1));
  title.addView(text("三星 Fold8 Ultra",columns==4?21:15,true));
  TextView rainbow=text("七彩高級設定",columns==4?34:25,true);if(!tw.rainbow.zhuyin.RainbowUi.classic(a)){rainbow.setLayerType(View.LAYER_TYPE_SOFTWARE,null);rainbow.setShadowLayer(dp(6),0,0,0xffa044ff);}else rainbow.setTextColor(tw.rainbow.zhuyin.RainbowUi.readableAccent(a));title.addView(rainbow);
  if(!tw.rainbow.zhuyin.RainbowUi.classic(a))rainbow.post(()->{rainbow.getPaint().setShader(new LinearGradient(0,0,Math.max(1,rainbow.getWidth()),0,RAINBOW,null,Shader.TileMode.CLAMP));rainbow.invalidate();});
  title.addView(text("V4.31-249",15,true));TextView mode=text(tw.rainbow.zhuyin.RainbowUi.simple(a)?"簡易模式・點擊切換":"完整模式・點擊切換",12,false);title.addView(mode);mode.setOnClickListener(v->tw.rainbow.zhuyin.RainbowUi.picker(a,theme));
  TextView menu=text("☰",25,true),settings=text("⚙",25,true);FrameLayout.LayoutParams left=new FrameLayout.LayoutParams(dp(40),dp(45),Gravity.TOP|Gravity.LEFT),right=new FrameLayout.LayoutParams(dp(40),dp(45),Gravity.TOP|Gravity.RIGHT);
  header.addView(menu,left);header.addView(settings,right);menu.setOnClickListener(v->new AlertDialog.Builder(a).setTitle("快速選單").setItems(new String[]{"七彩備份與還原中心","原有邊框設定","版本資訊"},(d,i)->{if(i==0)backup(0);else if(i==1)edge(0);else version();}).show());settings.setOnClickListener(v->tw.rainbow.zhuyin.RainbowUi.picker(a,theme));
  String[] names={"共用介面設定","七彩注音鍵盤","七彩玻璃煙火","七彩鎖屏時鐘","影片動態桌布","多平台素材下載","彩色狀態列","七彩邊框設定"};
  String[] subs={"淺色／深色／主題色","設定與主題","桌布與圖示主題","造型與位置","選取影片／預覽／套用","影片／照片／GIF","電池・下拉面板・底部三鍵","開關與顯示方式"};
  String[] icons={"⚙","⌨","✺","◷","▷","⇩","▰","▢"};
  Runnable[] actions={()->tw.rainbow.zhuyin.RainbowUi.picker(a,theme),()->open(tw.rainbow.zhuyin.SettingsActivity.class),()->open(GlassThemeActivity.class),()->open(com.samsung.colorstatusbar.LockClockSettingsActivity.class),()->open(VideoWallpaperActivity.class),()->open(PinterestDownloadActivity.class),()->open(com.samsung.colorstatusbar.StatusBarSettingsActivity.class),()->edge(0)};
  grid(names,subs,icons,actions,columns,columns==4?140:126,46);
  if(!tw.rainbow.zhuyin.RainbowUi.simple(a)){
  TextView advanced=text("✦ 進階設定與工具",18,true);advanced.setGravity(Gravity.LEFT|Gravity.CENTER_VERTICAL);advanced.setPadding(dp(6),dp(12),0,dp(4));root.addView(advanced);
  String[] more={"色彩模式\n與流動方向","自訂多色色盤\n與預設","邊框服務\n與無障礙","亮起時間\n粗細・透明度・速度","權限與\n通知存取","啟動・測試\n診斷・停止"};
  String[] mi={"◉","✿","◇","☷","♧","⚒"};Runnable[] ma=new Runnable[6];for(int i=0;i<6;i++){final int n=i+1;ma[i]=()->edge(n);}
  grid(more,null,mi,ma,columns==4?6:3,columns==4?92:100,28);
  }else{TextView common=text("✦ 常用工具",18,true);common.setGravity(Gravity.LEFT);root.addView(common);}
  String[] bottom={"主題預覽","匯入主題","備份設定","還原設定","恢復原廠主題","版本資訊"};
  String[] bi={"▷","⇩","▣","↶","✎","ⓘ"};
  Runnable[] ba={()->open(GlassThemeActivity.class),()->new AlertDialog.Builder(a).setTitle("匯入主題素材").setItems(new String[]{"七彩注音主題／相簿背景","玻璃煙火桌布與圖示","從備份檔還原七彩設定"},(d,i)->{if(i==0)open(tw.rainbow.zhuyin.SettingsActivity.class);else if(i==1)open(GlassThemeActivity.class);else backup(2);}).show(),()->backup(1),()->backup(2),()->new AlertDialog.Builder(a).setTitle("恢復三星原廠主題").setMessage("Galaxy Themes → 我的項目 → 主題 → 預設 → 套用。這不會清除七彩設定。").setPositiveButton("開啟主題", (d,i)->{try{Intent t=a.getPackageManager().getLaunchIntentForPackage("com.samsung.android.themestore");if(t!=null)a.startActivity(t);else open(GlassThemeActivity.class);}catch(Exception e){open(GlassThemeActivity.class);}}).setNegativeButton("取消",null).show(),this::version};
  grid(bottom,null,bi,ba,columns==4?6:3,76,25);
 }
 private void version(){new AlertDialog.Builder(a).setTitle("版本資訊").setMessage("Fold8 Ultr七彩高級設定\nV4.31-TEST249\n七彩注音 TEST47 整合\n原有功能保留；本機備份不會上傳。").setPositiveButton("確認",null).show();}
 private void grid(String[] names,String[] subs,String[] icons,Runnable[] actions,int cols,int height,int iconSize){
  for(int start=0;start<names.length;start+=cols){LinearLayout row=new LinearLayout(a);row.setOrientation(0);root.addView(row,new LinearLayout.LayoutParams(-1,dp(height)));
   for(int c=0;c<cols;c++){int i=start+c;LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-1,1);lp.setMargins(dp(3),dp(4),dp(3),dp(4));
    if(i>=names.length){row.addView(new View(a),lp);continue;}
    LinearLayout tile=vertical();tile.setGravity(Gravity.CENTER);tile.setPadding(dp(4),dp(4),dp(4),dp(4));tile.setBackground(tw.rainbow.zhuyin.RainbowUi.classic(a)?tw.rainbow.zhuyin.RainbowUi.glass(a,i):new Glass(i,0xff171e49));row.addView(tile,lp);
    TextView icon=text(icons[i],iconSize,true);icon.setTextColor(tw.rainbow.zhuyin.RainbowUi.classic(a)?tw.rainbow.zhuyin.RainbowUi.readableAccent(a):RAINBOW[i%6]);if(!tw.rainbow.zhuyin.RainbowUi.classic(a)){icon.setLayerType(View.LAYER_TYPE_SOFTWARE,null);icon.setShadowLayer(dp(5),0,0,RAINBOW[i%6]);}tile.addView(icon,new LinearLayout.LayoutParams(-1,0,1));
    TextView name=text(names[i],cols==6?12:15,true);name.setMaxLines(2);tile.addView(name,new LinearLayout.LayoutParams(-1,-2));
    if(subs!=null){TextView sub=text(subs[i],cols==4?11:11,false);sub.setTextColor(tw.rainbow.zhuyin.RainbowUi.foreground(a));sub.setMaxLines(2);tile.addView(sub,new LinearLayout.LayoutParams(-1,-2));}
    tile.setContentDescription(names[i]+(subs==null?"":"，"+subs[i]));tile.setFocusable(true);tile.setClickable(true);tile.setOnClickListener(v->actions[i].run());
   }
  }
 }
 static void openSection(LinearLayout root,ScrollView scroll,int section){
  String[] labels={"七彩邊框｜開關與顯示方式","色彩模式與流動方向","自訂多色色盤與預設","邊框服務與無障礙","亮起時間・粗細・透明度・速度","權限與通知存取","啟動・測試・診斷・停止"};
  if(section<0||section>=labels.length)return;
  for(int i=0;i<root.getChildCount();i++){View v=root.getChildAt(i);if(v instanceof TextView&&"rainbow-section".equals(v.getTag())&&((TextView)v).getText().toString().equals(labels[section])){scroll.post(()->scroll.smoothScrollTo(0,v.getTop()));return;}}
 }
 private final class Glass extends Drawable{
  final int idx,base;final Paint p=new Paint(3);Glass(int i,int b){idx=i;base=b;}
  @Override public void draw(Canvas c){Rect b=getBounds();float r=dp(17);RectF f=new RectF(b.left+dp(2),b.top+dp(2),b.right-dp(2),b.bottom-dp(2));if(f.width()<=0||f.height()<=0)return;
   int co=RAINBOW[idx%6];p.setStyle(Paint.Style.FILL);p.setShader(new LinearGradient(f.left,f.top,f.right,f.bottom,new int[]{co,base,0xff090e2b,RAINBOW[(idx+2)%6]},new float[]{0,.23f,.77f,1},Shader.TileMode.CLAMP));c.drawRoundRect(f,r,r,p);
   p.setShader(new LinearGradient(f.left,f.top,f.right,f.bottom,RAINBOW,null,Shader.TileMode.CLAMP));p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(1.5f));c.drawRoundRect(f,r,r,p);p.setShader(null);p.setStyle(Paint.Style.FILL);
  }
  @Override public void setAlpha(int a){p.setAlpha(a);}@Override public void setColorFilter(ColorFilter f){p.setColorFilter(f);}@Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
 }
 private final class Aurora extends View{
  final Paint p=new Paint(3);Aurora(Context c){super(c);setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
  @Override protected void onDraw(Canvas c){super.onDraw(c);float w=getWidth(),h=getHeight();if(w==0||h==0)return;
   p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(3);for(int n=0;n<5;n++){Path wave=new Path();wave.moveTo(0,h*(.67f+n*.055f));wave.cubicTo(w*.25f,h*.3f,w*.3f,h*1.1f,w*.54f,h*.84f);wave.cubicTo(w*.7f,h*.65f,w*.86f,h*.33f,w,h*(.62f+n*.065f));p.setShader(new LinearGradient(0,0,w,0,RAINBOW,null,Shader.TileMode.CLAMP));c.drawPath(wave,p);}p.setShader(null);
   float cx=w*.88f,cy=h*.35f;for(int i=0;i<32;i++){double ang=i*Math.PI/16;p.setColor(RAINBOW[i%6]);p.setStrokeWidth(2);float r=h*(.12f+(i%5)*.024f);c.drawLine(cx+(float)Math.cos(ang)*h*.045f,cy+(float)Math.sin(ang)*h*.045f,cx+(float)Math.cos(ang)*r,cy+(float)Math.sin(ang)*r,p);}
   float x=w*.12f,y=h*.44f,s=h*.15f;p.setColor(0xff8ef4ff);p.setStrokeWidth(3);Path cat=new Path();cat.moveTo(x-s,y);cat.lineTo(x-s,y-s*1.5f);cat.lineTo(x-s*.2f,y-s*.8f);cat.lineTo(x+s*.65f,y-s*1.5f);cat.lineTo(x+s*.9f,y-s*.35f);cat.cubicTo(x+s*1.7f,y+s*.8f,x-s*1.7f,y+s*.9f,x-s,y);c.drawPath(cat,p);c.drawOval(x-s*.85f,y+s*.4f,x+s*.9f,y+s*2f,p);p.setStyle(Paint.Style.FILL);
  }
 }
}
