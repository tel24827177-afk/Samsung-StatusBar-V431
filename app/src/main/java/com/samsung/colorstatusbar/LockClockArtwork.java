package com.samsung.colorstatusbar;
import android.content.SharedPreferences;
import android.graphics.*;
import android.os.SystemClock;
import java.text.SimpleDateFormat;
import java.util.*;

public final class LockClockArtwork {
 public static final String PREF="rainbow_lock_clock";
 private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
 private final Matrix matrix=new Matrix();
 private static final int[] RAINBOW={0xffff5050,0xffffda48,0xff66ff80,0xff38e6ff,0xff7e8dff,0xfff06bff,0xffff5050};
 private static final int[][] PALETTES={RAINBOW,{0xfffff0ad,0xfff4b44c,0xffb9751d,0xffffe3a1,0xfffff0ad},{0xffc8faff,0xff59bcff,0xff627aff,0xffc8faff},{0xffecf3ff,0xff8f9aac,0xff41495d,0xfff5f7ff,0xffecf3ff},{0xffffb9dc,0xffaaafff,0xff9ce9ff,0xffffb9dc}};
 public static boolean animated(SharedPreferences p){int d=p.getInt("date_mode",0);return p.getInt("mode",0)==0||(p.getBoolean("date",false)&&d==1);}
 private static int clamp(int n,int lo,int hi){return Math.max(lo,Math.min(hi,n));}
 private static int[] palette(SharedPreferences prefs,int style,boolean date){
  int choice=prefs.getInt(date?"date_palette":"palette",0);
  if(choice==7)return NeonRainbow.silverLoop();
  if(choice==6)return NeonRainbow.loop();
  if(choice==5){String k=date?"date_":"";int a=prefs.getInt(k+"custom1",0xffff5050),b=prefs.getInt(k+"custom2",0xff38e6ff),c=prefs.getInt(k+"custom3",0xfff06bff);return new int[]{a,b,c,a};}
  if(choice>0&&choice<PALETTES.length)return PALETTES[choice];
  if(!date){if(style==4)return PALETTES[1];if(style==5)return PALETTES[2];if(style==6)return PALETTES[3];if(style==7)return PALETTES[4];}
  return RAINBOW;
 }
 private void colors(SharedPreferences prefs,int mode,int style,boolean date,float left,float top,float span,float tall){
  p.setShader(null);p.setColor(Color.WHITE);
  if(mode==2){p.setColor(prefs.getInt(date?"date_color":"fixed_color",Color.WHITE));return;}
  int[] colors=palette(prefs,style,date);int dir=prefs.getInt("direction",0);
  long period=12000/Math.max(1,prefs.getInt("speed",4));
  float phase=mode==0?(SystemClock.uptimeMillis()%period)/(float)period:0f;
  if(dir==1||dir==3)phase=-phase;
  boolean vertical=dir>=2;span=Math.max(1,span);tall=Math.max(1,tall);
  LinearGradient shader=new LinearGradient(0,0,vertical?0:span,vertical?tall:0,colors,null,Shader.TileMode.REPEAT);
  matrix.setTranslate(left+(vertical?0:phase*span),top+(vertical?phase*tall:0));shader.setLocalMatrix(matrix);p.setShader(shader);
 }
 private Typeface face(int style,int weight){
  String family=style==2?"sans-serif-light":style==8?"monospace":style==9?"serif":style==10?"sans-serif-condensed":"sans-serif";
  if(weight==0)return Typeface.create(family,style==2||style==7?Typeface.NORMAL:Typeface.BOLD);
  int w=clamp(weight,100,900);
  if(android.os.Build.VERSION.SDK_INT>=28)return Typeface.create(Typeface.create(family,Typeface.NORMAL),w,false);
  return Typeface.create(family,w>=600?Typeface.BOLD:Typeface.NORMAL);
 }
 public void draw(Canvas canvas,int w,int h,SharedPreferences prefs,String prefix){draw(canvas,w,h,prefs,prefix,0,h,w);}
 public void draw(Canvas canvas,int w,int h,SharedPreferences prefs,String prefix,int layoutTop,int layoutHeight,int sizingWidth){
  if(w<=0||h<=0)return;
  int style=clamp(prefs.getInt("style",0),0,11),mode=prefs.getInt("mode",0);boolean date=prefs.getBoolean("date",false);
  Date now=new Date();String time=new SimpleDateFormat(prefs.getBoolean("seconds",false)?"HH:mm:ss":"HH:mm",Locale.TAIWAN).format(now);
  float size=Math.min(ClockGeometry.requestedSize(sizingWidth,prefs.getInt(prefix+"size",23)),h*(date?.60f:.83f));
  p.setTypeface(face(style,prefs.getInt("weight",0)));p.setTextSize(size);p.setTextAlign(Paint.Align.CENTER);
  p.setStyle(Paint.Style.FILL);p.clearShadowLayer();p.setShader(null);
  if(p.measureText(time)>w*.94f){size*=w*.94f/p.measureText(time);p.setTextSize(size);}
  float tw=p.measureText(time),x=Math.max(tw/2,Math.min(w-tw/2,w*prefs.getInt(prefix+"x",50)/100f));
  float timeAscent=p.ascent(),timeDescent=p.descent(),half=(timeDescent-timeAscent)/2;
  Typeface timeFace=p.getTypeface();
  String d="";float ds=0,da=0,dd=0;float gap=Math.max(1,w*.008f);
  if(date){
   int format=prefs.getInt("date_format",0);
   String fmt=format==1?"M月d日 E":format==2?"MM/dd E":format==3?"yyyy/MM/dd":"M月d日 EEEE";
   d=new SimpleDateFormat(fmt,Locale.TAIWAN).format(now);
   if(format==1||format==2)d=d.replace("星期","週");
   p.setTypeface(Typeface.DEFAULT_BOLD);p.setTextSize(ClockGeometry.dateSize(size,prefs.getInt(prefix+"date_size",23)));
   if(p.measureText(d)>w*.94f)p.setTextSize(p.getTextSize()*w*.94f/p.measureText(d));
   ds=p.getTextSize();da=p.ascent();dd=p.descent();
   p.setTypeface(timeFace);p.setTextSize(size);
  }
  float center=ClockGeometry.clamp(layoutTop+layoutHeight*(date?.61f:.5f),half+(date?dd-da+gap:0),Math.max(half,h-half));
  float baseline=center-(timeAscent+timeDescent)/2;
  float top=baseline+timeAscent,bottom=baseline+timeDescent;
  if(style==11){
   float radius=Math.min(ClockGeometry.requestedSize(sizingWidth,prefs.getInt(prefix+"size",23))*.87f,h*(date?.34f:.42f));float cx=Math.max(radius,Math.min(w-radius,w*prefs.getInt(prefix+"x",50)/100f));float cy=ClockGeometry.clamp(layoutTop+layoutHeight*(date?.65f:.5f),radius+(date?dd-da+gap:0),Math.max(radius,h-radius));top=cy-radius;bottom=cy+radius;
   colors(prefs,mode,style,false,cx-radius,cy-radius,radius*2,radius*2);
   p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(Math.max(1,radius*.045f));canvas.drawCircle(cx,cy,radius,p);
   p.setStrokeCap(Paint.Cap.ROUND);
   for(int i=0;i<12;i++){double rad=Math.PI*i/6;float sx=(float)Math.sin(rad),sy=(float)-Math.cos(rad);float from=radius*(i%3==0?.77f:.86f);canvas.drawLine(cx+sx*from,cy+sy*from,cx+sx*radius*.93f,cy+sy*radius*.93f,p);}
   Calendar cal=Calendar.getInstance();double min=(cal.get(Calendar.MINUTE)+cal.get(Calendar.SECOND)/60.0)*Math.PI/30,hr=(cal.get(Calendar.HOUR)+cal.get(Calendar.MINUTE)/60.0)*Math.PI/6;
   p.setStrokeWidth(radius*.065f);canvas.drawLine(cx,cy,cx+(float)Math.sin(hr)*radius*.5f,cy-(float)Math.cos(hr)*radius*.5f,p);
   p.setStrokeWidth(radius*.045f);canvas.drawLine(cx,cy,cx+(float)Math.sin(min)*radius*.76f,cy-(float)Math.cos(min)*radius*.76f,p);
   if(prefs.getBoolean("seconds",false)){double sec=cal.get(Calendar.SECOND)*Math.PI/30;p.setStrokeWidth(radius*.018f);canvas.drawLine(cx,cy,cx+(float)Math.sin(sec)*radius*.83f,cy-(float)Math.cos(sec)*radius*.83f,p);}
   p.setStyle(Paint.Style.FILL);canvas.drawCircle(cx,cy,radius*.055f,p);p.setStrokeCap(Paint.Cap.BUTT);
  }else{
   if(style==3||style==4||style==6){p.setShader(null);p.setColor(0x80404a60);p.setStyle(Paint.Style.FILL);canvas.drawText(time,x+size*.022f,baseline+size*.038f,p);}
   colors(prefs,mode,style,false,x-tw/2,top,tw,bottom-top);
   p.setStyle(style==1?Paint.Style.STROKE:Paint.Style.FILL);p.setStrokeWidth(Math.max(1,size*.018f));canvas.drawText(time,x,baseline,p);
   if(style==3||style==4||style==5||style==6){
    p.setShader(new LinearGradient(0,top,0,bottom,new int[]{0x99ffffff,0x10ffffff,0x00ffffff,0x45ffffff},new float[]{0,.38f,.55f,1},Shader.TileMode.CLAMP));p.setStyle(Paint.Style.FILL);canvas.drawText(time,x,baseline,p);
   }
   if(style==3||style==5){p.setShader(null);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(Math.max(1,size*.008f));p.setColor(0x99ffffff);canvas.drawText(time,x,baseline,p);}
  }
  if(date){
   int dateMode=prefs.getInt("date_mode",0);
   p.setStyle(Paint.Style.FILL);p.setTypeface(Typeface.DEFAULT_BOLD);p.setTextSize(ds);
   float dw=p.measureText(d),dx=Math.max(dw/2,Math.min(w-dw/2,w*prefs.getInt(prefix+"x",50)/100f));
   float dy=ClockGeometry.clamp(layoutTop+layoutHeight*(.19f-prefs.getInt(prefix+"date_gap",0)/100f),-da,Math.min(h-dd,top-gap-dd));
   if(dateMode!=0)colors(prefs,dateMode-1,0,true,dx-dw/2,dy+p.ascent(),dw,p.descent()-p.ascent());
   else colors(prefs,mode,style,false,x-tw/2,top,tw,bottom-top);
   canvas.drawText(d,dx,dy,p);
  }
  p.setShader(null);p.setStyle(Paint.Style.FILL);p.clearShadowLayer();
 }
}