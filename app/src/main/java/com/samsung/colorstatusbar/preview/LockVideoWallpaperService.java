package com.samsung.colorstatusbar.preview;

/** Distinct system wallpaper component with its own saved video and ratio. */
public final class LockVideoWallpaperService extends LocalVideoWallpaperService {
    @Override protected String preferenceName(){return VideoWallpaperActivity.LOCK_PREF;}
}
