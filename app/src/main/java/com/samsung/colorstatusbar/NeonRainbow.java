package com.samsung.colorstatusbar;
import android.content.SharedPreferences;
/** Shared fluorescent rainbow: an opt-in palette, not a glow or geometry effect. */
public final class NeonRainbow {
 private static final int[] COLORS={0xffff005c,0xffff6500,0xffefff00,0xff39ff14,0xff00f5ff,0xff386bff,0xffe600ff};
 private NeonRainbow(){}
 public static int[] colors(){return COLORS.clone();}
 public static int[] loop(){int[] c=java.util.Arrays.copyOf(COLORS,8);c[7]=c[0];return c;}
 public static int statusColor(SharedPreferences p,int i,int fallback){return p.getInt("rainbow_palette_type",0)==1?COLORS[i]:p.getInt("rainbow_"+i,fallback);}
}
