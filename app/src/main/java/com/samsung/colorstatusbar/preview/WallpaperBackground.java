package com.samsung.colorstatusbar.preview;
import android.content.SharedPreferences;
/** Local per-wallpaper fill settings. No segmentation or network processing. */
final class WallpaperBackground {
    static final String MODE="wallpaper_background_mode",COLOR="wallpaper_background_color";
    static final String[] NAMES={"原始黑邊","智慧延伸（取樣影片邊緣）","模糊填滿","自訂背景顏色"};
    static int validMode(int v){return Math.max(0,Math.min(3,v));}
    static int mode(SharedPreferences p){return validMode(p.getInt(MODE,0));}
    static int color(SharedPreferences p){return p.getInt(COLOR,0xffaaaaaa)|0xff000000;}
    private WallpaperBackground(){}
}
