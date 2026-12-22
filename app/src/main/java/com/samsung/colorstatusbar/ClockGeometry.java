package com.samsung.colorstatusbar;

/** Pure geometry, shared by the preview and lock wallpaper. */
public final class ClockGeometry {
 private ClockGeometry(){}
 public static int clamp(int value,int low,int high){return Math.max(low,Math.min(high,value));}
 public static float clamp(float value,float low,float high){return Math.max(low,Math.min(high,value));}
 public static boolean inner(int width,int height,boolean configInner){
  if(width<=0||height<=0)return configInner;
  float ratio=Math.min(width,height)/(float)Math.max(width,height);
  // Fold cover and unfolded displays are distinct by aspect ratio, even after rotation.
  if(ratio>=.70f)return true;
  if(ratio<=.60f)return false;
  return configInner;
 }
 public static int sizingWidth(int width,int height){return Math.max(1,Math.min(width,Math.round(height*1.5f)));}
 public static float requestedSize(int width,int percent){return Math.max(1,width)*clamp(percent,12,30)/100f;}
 public static float dateSize(float clockSize,int percent){return clockSize*clamp(percent,12,40)/100f;}
 public static int referenceStrip(int width,int height,int percent){return Math.max(1,Math.min(height/3,Math.round(requestedSize(width,percent)*1.65f)));}
 public static int renderStrip(int width,int height,int percent){return Math.max(1,Math.min(height,Math.max(referenceStrip(width,height,percent),Math.round(requestedSize(sizingWidth(width,height),percent)*2.25f))));}
 public static int origin(int height,int strip,int percent){return clamp(Math.round(height*clamp(percent,10,65)/100f)-strip/2,0,Math.max(0,height-strip));}
 public static int expandedOrigin(int height,int referenceStrip,int referenceOrigin,int strip){return clamp(referenceOrigin+referenceStrip/2-strip/2,0,Math.max(0,height-strip));}
}
