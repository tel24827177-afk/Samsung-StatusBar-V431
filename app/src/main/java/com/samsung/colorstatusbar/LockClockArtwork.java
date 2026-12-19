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
 private static final int[] COLORS={0xffff5050,0xffffda48,0xff66ff80,0xff38e6ff,0xff7e8dff,0xfff06bff,0xffff5050};
 public void draw(Canvas canvas,int w,int h,SharedPreferences prefs,String prefix){
  if(w<=0||h<=0)return;
   int style=prefs.getInt("style",0),mode=prefs.getInt("mode",0);boolean date=prefs.getBoolean("date",false);
   Date now=new Date();String time=new SimpleDateFormat(prefs.getBoolean("seconds",false)?"HH:mm:ss":"HH:mm",Locale.TAIWAN).format(now);
   float size=Math.min(w*prefs.getInt(prefix+"size",23)/100f,h*(date?.56f:.83f));
   p.setTypeface(Typeface.create(style==2?"sans-serif-light":"sans-serif",style==2?Typeface.NORMAL:Typeface.BOLD));p.setTextSize(size);p.setTextAlign(Paint.Align.CENTER);
   if(p.measureText(time)>w*.94f){size*=w*.94f/p.measureText(time);p.setTextSize(size);}
   float tw=p.measureText(time),x=Math.max(tw/2,Math.min(w-tw/2,w*prefs.getInt(prefix+"x",50)/100f));
   p.setColor(Color.WHITE);p.setStyle(style==1?Paint.Style.STROKE:Paint.Style.FILL);p.setStrokeWidth(Math.max(1,size*.018f));
   if(mode!=2){float span=Math.max(1,tw);LinearGradient shader=new LinearGradient(0,0,span,0,COLORS,null,Shader.TileMode.REPEAT);long period=12000/Math.max(1,prefs.getInt("speed",4));float phase=mode==0?(SystemClock.uptimeMillis()%period)/(float)period:0;matrix.setTranslate(x-tw/2+phase*span,0);shader.setLocalMatrix(matrix);p.setShader(shader);}else p.setShader(null);
   canvas.drawText(time,x,h*(date?.61f:.5f)-(p.ascent()+p.descent())/2,p);
   if(date){p.setStyle(Paint.Style.FILL);p.setTypeface(Typeface.DEFAULT_BOLD);p.setTextSize(Math.min(size*.23f,h*.17f));canvas.drawText(new SimpleDateFormat("M月d日 EEEE",Locale.TAIWAN).format(now),x,h*.19f,p);}
   p.setShader(null);p.setStyle(Paint.Style.FILL);
 }
}