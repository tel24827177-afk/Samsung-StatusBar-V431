package com.samsung.colorstatusbar;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Shader;
import android.os.SystemClock;
import android.widget.TextClock;
import android.widget.TextView;

/** Color-only rendering; no window geometry or touch changes. */
final class RainbowGradient {
 static final String STATUS="fx_status_",NAV="fx_nav_",BATTERY="fx_battery_number_";
 static final String[] MODES={"原本變色方式","動態漸層","固定漸層","固定單色"};
 static final String[] PALETTES={"沿用狀態列七色","黃金","冰藍","鈦銀","粉藍","自訂三色","七彩螢光","七彩銀光"};
 static final int[] CUSTOM_DEFAULTS={0xffff5050,0xff38e6ff,0xfff06bff};
 private static final int[][] PRESETS={
  {},{0xfffff0ad,0xfff4b44c,0xffb9751d,0xffffe3a1,0xfffff0ad},
  {0xffc8faff,0xff59bcff,0xff627aff,0xffc8faff},
  {0xffecf3ff,0xff8f9aac,0xff41495d,0xfff5f7ff,0xffecf3ff},
  {0xffffb9dc,0xffaaafff,0xff9ce9ff,0xffffb9dc}
 };
 final int mode,direction,fixed;
 final long period;
 private final int[] colors;
 RainbowGradient(SharedPreferences p,String prefix){
  mode=Math.max(0,Math.min(3,p.getInt(prefix+"mode",0)));
  direction=Math.max(0,Math.min(3,p.getInt(prefix+"direction",0)));
  fixed=0xff000000|(p.getInt(prefix+"fixed_color",Color.WHITE)&0xffffff);
  period=12000L/Math.max(1,Math.min(10,p.getInt(prefix+"speed",4)));
  int palette=p.getInt(prefix+"palette",0);
  if(palette==7)colors=NeonRainbow.silverLoop();
  else if(palette==6)colors=NeonRainbow.loop();
  else if(palette==5){colors=new int[4];for(int i=0;i<3;i++)colors[i]=0xff000000|(p.getInt(prefix+"custom"+(i+1),CUSTOM_DEFAULTS[i])&0xffffff);colors[3]=colors[0];}
  else if(palette>0&&palette<PRESETS.length)colors=PRESETS[palette];
  else{colors=new int[8];for(int i=0;i<7;i++)colors[i]=0xff000000|(NeonRainbow.statusColor(p,i,StatusBarSettingsActivity.SEVEN_COLORS[i])&0xffffff);colors[7]=colors[0];}
 }
 boolean enabled(){return mode!=0;}
 boolean animated(){return mode==1;}
 void paint(Paint paint,int legacy,float left,float top,float width,float height,float offset){
  paint.setShader(null);paint.setColor(mode==3?fixed:mode==0?legacy:Color.WHITE);
  if(mode!=1&&mode!=2)return;
  width=Math.max(1,width);height=Math.max(1,height);boolean vertical=direction>=2;
  float phase=(mode==1?(SystemClock.uptimeMillis()%period)/(float)period:0)+offset;
  if(direction==1||direction==3)phase=-phase;
  LinearGradient grad=new LinearGradient(0,0,vertical?0:width,vertical?height:0,colors,null,Shader.TileMode.REPEAT);
  Matrix matrix=new Matrix();matrix.setTranslate(left+(vertical?0:phase*width),top+(vertical?phase*height:0));grad.setLocalMatrix(matrix);paint.setShader(grad);
 }
 interface TextTarget{void gradient(RainbowGradient value,float phase);}
 static final class Clock extends TextClock implements TextTarget{
  private RainbowGradient spec;private float offset;
  Clock(Context c){super(c);}
  public void gradient(RainbowGradient s,float phase){if(spec==s&&offset==phase&&(s==null||!s.animated()))return;spec=s;offset=phase;invalidate();}
  @Override protected void onDraw(Canvas c){drawText(this,spec,offset,()->super.onDraw(c));}
 }
 static final class Label extends TextView implements TextTarget{
  private RainbowGradient spec;private float offset;
  Label(Context c){super(c);}
  public void gradient(RainbowGradient s,float phase){if(spec==s&&offset==phase&&(s==null||!s.animated()))return;spec=s;offset=phase;invalidate();}
  @Override protected void onDraw(Canvas c){drawText(this,spec,offset,()->super.onDraw(c));}
 }
 private static void drawText(TextView v,RainbowGradient spec,float phase,Runnable draw){
  Paint paint=v.getPaint();
  if(spec==null||!spec.enabled()){paint.setShader(null);draw.run();return;}
  float width=v.getLayout()!=null&&v.getLayout().getLineCount()>0?v.getLayout().getLineWidth(0):v.getWidth();
  spec.paint(paint,v.getCurrentTextColor(),0,0,width,v.getHeight(),phase);
  try{draw.run();}finally{paint.setShader(null);}
 }
}