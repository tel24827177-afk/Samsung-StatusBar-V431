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
  @Override protected void onDraw(Canvas canvas){super.onDraw(canvas);painter.draw(canvas,getWidth(),getHeight(),prefs,prefix);if(isShown())postInvalidateDelayed(LockClockArtwork.animated(prefs)?50:1000);}
 }
}