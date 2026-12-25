package tw.rainbow.zhuyin;
import android.graphics.Color;
/** Immutable-by-copy color presets shared by integrated IME and settings. */
public final class RainbowPreset334 {
 private static final int[] NEON={0xffff005c,0xffff6500,0xffefff00,0xff39ff14,0xff00f5ff,0xff386bff,0xffe600ff};
 private static final int[] SILVER={0xfff2a9c8,0xfff2c5a4,0xffffedb1,0xffa8e6c8,0xffa7e6f5,0xffbbc9f5,0xffd9baf5};
 private static final int[] SHINE={0xffedf1f7,0xffc5cedc,0xfff9fbff,0xffcbd5e1,0xffedf3fb,0xffbac5d6,0xfffafcff};
 private static int[] silverShine(){int[] a=new int[14];for(int i=0;i<7;i++){a[2*i]=SILVER[i];a[2*i+1]=SHINE[i];}return a;}
 private static final int[] SILVER_SHINE=silverShine();
 private RainbowPreset334(){}
 public static int[] colors(boolean silver){return (silver?SILVER_SHINE:NEON).clone();}
 public static int[] loop(boolean silver){int[] a=silver?SILVER_SHINE:NEON;int[] out=java.util.Arrays.copyOf(a,a.length+1);out[a.length]=out[0];return out;}
 public static int sample(boolean silver,float angle,float brightness){
  int[] a=silver?SILVER_SHINE:NEON;float pos=((angle%360+360)%360)*a.length/360f;int i=(int)pos,j=(i+1)%a.length;float t=pos-i,b=Math.max(0,Math.min(1,brightness));
  return Color.rgb(Math.round((Color.red(a[i])*(1-t)+Color.red(a[j])*t)*b),Math.round((Color.green(a[i])*(1-t)+Color.green(a[j])*t)*b),Math.round((Color.blue(a[i])*(1-t)+Color.blue(a[j])*t)*b));
 }
}
