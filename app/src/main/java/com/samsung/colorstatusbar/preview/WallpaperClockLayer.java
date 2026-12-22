package com.samsung.colorstatusbar.preview;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.opengl.GLES20;
import android.opengl.GLUtils;
import android.os.SystemClock;
import com.samsung.colorstatusbar.LockClockArtwork;
import com.samsung.colorstatusbar.ClockGeometry;
import java.nio.*;
final class WallpaperClockLayer {
 private final LockClockArtwork art=new LockClockArtwork();
 private final FloatBuffer quad=buffer(new float[8]),uv=buffer(new float[]{0,1,1,1,0,0,1,0});
 private int program,tex,pos,coord,sampler;
 private Bitmap bitmap;private long last=-1;private String profile="";private int oldW,oldH;private boolean dirty=true;
 private static FloatBuffer buffer(float[] a){FloatBuffer b=ByteBuffer.allocateDirect(a.length*4).order(ByteOrder.nativeOrder()).asFloatBuffer();b.put(a).position(0);return b;}
 private static int shader(int kind,String code){int s=GLES20.glCreateShader(kind);GLES20.glShaderSource(s,code);GLES20.glCompileShader(s);int[] ok={0};GLES20.glGetShaderiv(s,GLES20.GL_COMPILE_STATUS,ok,0);if(ok[0]==0){GLES20.glDeleteShader(s);throw new IllegalStateException("clock shader");}return s;}
 WallpaperClockLayer(){
  int v=0,f=0;
  try{
   v=shader(GLES20.GL_VERTEX_SHADER,"attribute vec2 p;attribute vec2 t;varying vec2 q;void main(){gl_Position=vec4(p,0.,1.);q=t;}");
   f=shader(GLES20.GL_FRAGMENT_SHADER,"precision mediump float;uniform sampler2D image;varying vec2 q;void main(){gl_FragColor=texture2D(image,q);}");
   program=GLES20.glCreateProgram();GLES20.glAttachShader(program,v);GLES20.glAttachShader(program,f);GLES20.glLinkProgram(program);int[] ok={0};GLES20.glGetProgramiv(program,GLES20.GL_LINK_STATUS,ok,0);if(ok[0]==0)throw new IllegalStateException("clock link");
   pos=GLES20.glGetAttribLocation(program,"p");coord=GLES20.glGetAttribLocation(program,"t");sampler=GLES20.glGetUniformLocation(program,"image");
   int[] a={0};GLES20.glGenTextures(1,a,0);tex=a[0];if(tex==0)throw new IllegalStateException("clock texture");
   GLES20.glBindTexture(GLES20.GL_TEXTURE_2D,tex);
   GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_MIN_FILTER,GLES20.GL_LINEAR);GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_MAG_FILTER,GLES20.GL_LINEAR);GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_WRAP_S,GLES20.GL_CLAMP_TO_EDGE);GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_WRAP_T,GLES20.GL_CLAMP_TO_EDGE);
  }catch(RuntimeException e){close();throw e;}finally{if(v!=0)GLES20.glDeleteShader(v);if(f!=0)GLES20.glDeleteShader(f);}
 }
 void invalidate(){dirty=true;}
 void draw(int w,int h,SharedPreferences prefs,boolean configInner){
  boolean inner=ClockGeometry.inner(w,h,configInner);String key=inner?"inner_":"outer_";
  int percent=prefs.getInt(key+"size",23),position=prefs.getInt(key+"y",22);
  int reference=ClockGeometry.referenceStrip(w,h,percent),refY=ClockGeometry.origin(h,reference,position);
  int strip=ClockGeometry.renderStrip(w,h,percent),y=ClockGeometry.expandedOrigin(h,reference,refY,strip);
  int bw=Math.min(1024,w),bh=Math.max(1,Math.round(strip*bw/(float)w));
  boolean resized=bitmap==null||bitmap.getWidth()!=bw||bitmap.getHeight()!=bh;
  if(resized){if(bitmap!=null)bitmap.recycle();bitmap=Bitmap.createBitmap(bw,bh,Bitmap.Config.ARGB_8888);}
  long now=SystemClock.uptimeMillis();GLES20.glActiveTexture(GLES20.GL_TEXTURE0);GLES20.glBindTexture(GLES20.GL_TEXTURE_2D,tex);
  if(dirty||resized||!profile.equals(key)||oldW!=w||oldH!=h||last<0||now-last>=(LockClockArtwork.animated(prefs)?95:500)){
   bitmap.eraseColor(0);art.draw(new Canvas(bitmap),bw,bh,prefs,key,Math.round((refY-y)*bh/(float)strip),Math.round(reference*bh/(float)strip),Math.round(ClockGeometry.sizingWidth(w,h)*bw/(float)w));
   if(resized||last<0)GLUtils.texImage2D(GLES20.GL_TEXTURE_2D,0,bitmap,0);else GLUtils.texSubImage2D(GLES20.GL_TEXTURE_2D,0,0,0,bitmap);
   last=now;profile=key;oldW=w;oldH=h;dirty=false;
  }
  float top=1f-2f*y/h,bottom=1f-2f*(y+strip)/h;
  quad.position(0);quad.put(new float[]{-1,bottom,1,bottom,-1,top,1,top}).position(0);uv.position(0);
  GLES20.glUseProgram(program);GLES20.glUniform1i(sampler,0);
  GLES20.glEnableVertexAttribArray(pos);GLES20.glEnableVertexAttribArray(coord);
  GLES20.glVertexAttribPointer(pos,2,GLES20.GL_FLOAT,false,0,quad);GLES20.glVertexAttribPointer(coord,2,GLES20.GL_FLOAT,false,0,uv);
  GLES20.glEnable(GLES20.GL_BLEND);GLES20.glBlendFunc(GLES20.GL_ONE,GLES20.GL_ONE_MINUS_SRC_ALPHA);
  GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP,0,4);GLES20.glDisable(GLES20.GL_BLEND);
  GLES20.glDisableVertexAttribArray(pos);GLES20.glDisableVertexAttribArray(coord);
  LocalVideoWallpaperService.clockReport="鎖屏桌布時鐘已繪製｜"+(inner?"內螢幕":"外螢幕")+"｜"+w+"×"+h+"｜時間 "+percent+"%｜日期 "+prefs.getInt(key+"date_size",23)+"%｜配置 "+(configInner?"內":"外")+"｜不代表系統實際可見";
 }
 void close(){if(bitmap!=null){bitmap.recycle();bitmap=null;}if(tex!=0){GLES20.glDeleteTextures(1,new int[]{tex},0);tex=0;}if(program!=0){GLES20.glDeleteProgram(program);program=0;}}
}