package com.samsung.colorstatusbar;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.view.View;
final class RainbowLockClock {
 static final String PREF=LockClockArtwork.PREF;
 static final class ClockView extends View{
  private final SharedPreferences prefs;private final LockClockArtwork painter=new LockClockArtwork();private String prefix="outer_";
  ClockView(Context c,SharedPreferences p){super(c);prefs=p;}
  void profile(String p){prefix=p;invalidate();}
  @Override protected void onDraw(Canvas canvas){super.onDraw(canvas);int w=1000,h=prefix.equals("inner_")?1110:2200;int percent=prefs.getInt(prefix+"size",23),pos=prefs.getInt(prefix+"y",22);int ref=ClockGeometry.referenceStrip(w,h,percent),refY=ClockGeometry.origin(h,ref,pos),strip=ClockGeometry.renderStrip(w,h,percent),y=ClockGeometry.expandedOrigin(h,ref,refY,strip);float scale=Math.min(getWidth()/(float)w,getHeight()/700f);canvas.save();canvas.translate((getWidth()-w*scale)/2,(getHeight()-strip*scale)/2);canvas.scale(scale,scale);painter.draw(canvas,w,strip,prefs,prefix,refY-y,ref,ClockGeometry.sizingWidth(w,h));canvas.restore();if(isShown())postInvalidateDelayed(LockClockArtwork.animated(prefs)?50:1000);}
 }
}