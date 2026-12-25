package com.samsung.colorstatusbar;
import android.content.SharedPreferences;
/** Shared fluorescent rainbow: an opt-in palette, not a glow or geometry effect. */
public final class NeonRainbow {
 private static final int[] COLORS={0xffff005c,0xffff6500,0xffefff00,0xff39ff14,0xff00f5ff,0xff386bff,0xffe600ff};
 private static final int[] SILVER={0xfff2a9c8,0xfff2c5a4,0xffffedb1,0xffa8e6c8,0xffa7e6f5,0xffbbc9f5,0xffd9baf5};
 private static final int[] SHINE={0xffedf1f7,0xffc5cedc,0xfff9fbff,0xffcbd5e1,0xffedf3fb,0xffbac5d6,0xfffafcff};
 private static int[] silverShine(){int[] a=new int[14];for(int i=0;i<7;i++){a[2*i]=SILVER[i];a[2*i+1]=SHINE[i];}return a;}
 private NeonRainbow(){}
 public static int[] silverColors(){return silverShine();}
 public static int[] silverLoop(){int[] c=java.util.Arrays.copyOf(silverShine(),15);c[14]=c[0];return c;}
 public static int[] colors(){return COLORS.clone();}
 public static int[] loop(){int[] c=java.util.Arrays.copyOf(COLORS,8);c[7]=c[0];return c;}
 public static int statusColor(SharedPreferences p,int i,int fallback){int choice=p.getInt("rainbow_palette_type",0);return choice==1?COLORS[i]:choice==2?SILVER[i]:p.getInt("rainbow_"+i,fallback);}
}
