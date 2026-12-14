package com.samsung.colorstatusbar.preview;

import android.service.wallpaper.WallpaperService;
import android.content.*;
import android.graphics.Canvas;
import android.graphics.Color;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;
import android.view.SurfaceHolder;

/** Native wallpaper engine; independent of accessibility overlays and edge animation. */
public class LocalVideoWallpaperService extends WallpaperService {
    protected String preferenceName(){return VideoWallpaperActivity.PREF;}
    @Override public Engine onCreateEngine(){return new VideoEngine();}
    private final class VideoEngine extends Engine implements SharedPreferences.OnSharedPreferenceChangeListener {
        private SharedPreferences prefs;
        private MediaPlayer player;
        private WallpaperVideoRenderer renderer;
        private boolean renderFallback;
        private int videoWidth,videoHeight;
        private SurfaceHolder surface;
        private boolean visible, prepared, destroyed, registered;
        private int position;
        private String loaded="";
        private final BroadcastReceiver screen=new BroadcastReceiver(){
            @Override public void onReceive(Context c,Intent i){
                if(Intent.ACTION_SCREEN_OFF.equals(i.getAction()))release(true);
                else sync();
            }
        };
        @Override public void onCreate(SurfaceHolder h){
            super.onCreate(h);
            prefs=getSharedPreferences(preferenceName(),MODE_PRIVATE);
            prefs.registerOnSharedPreferenceChangeListener(this);
            setTouchEventsEnabled(false);setOffsetNotificationsEnabled(false);
            IntentFilter f=new IntentFilter(Intent.ACTION_SCREEN_OFF);f.addAction(Intent.ACTION_SCREEN_ON);
            try{
                if(Build.VERSION.SDK_INT>=33)registerReceiver(screen,f,Context.RECEIVER_NOT_EXPORTED);
                else registerReceiver(screen,f);
                registered=true;
            }catch(RuntimeException ignored){}
        }
        private boolean interactive(){
            PowerManager pm=(PowerManager)getSystemService(POWER_SERVICE);
            return pm!=null&&pm.isInteractive();
        }
        private boolean shouldPlay(){
            return !destroyed&&visible&&interactive()&&surface!=null&&surface.getSurface()!=null&&surface.getSurface().isValid();
        }
        @Override public void onVisibilityChanged(boolean value){
            super.onVisibilityChanged(value);visible=value;sync();
        }
        @Override public void onSurfaceCreated(SurfaceHolder h){
            super.onSurfaceCreated(h);surface=h;sync();
        }
        @Override public void onSurfaceChanged(SurfaceHolder h,int format,int width,int height){
            super.onSurfaceChanged(h,format,width,height);
            if(surface!=h){release(true);surface=h;}
            if(renderer!=null)renderer.resize(width,height);
            sync();scale();
        }
        @Override public void onSurfaceDestroyed(SurfaceHolder h){
            release(true);surface=null;super.onSurfaceDestroyed(h);
        }
        @Override public void onSharedPreferenceChanged(SharedPreferences p,String key){
            if(destroyed)return;
            if(VideoWallpaperActivity.URI.equals(key)){release(false);position=0;loaded="";renderFallback=false;sync();}
            else if(VideoWallpaperActivity.CROP.equals(key)||WallpaperVideoRenderer.isAdjustment(key)){
                if(!shouldPlay())return;
                // Preserve the original direct player for default crop; switch only when needed.
                if(!renderFallback && player!=null && (renderer!=null)!=needsRenderer()){release(true);sync();}
                else scale();
            }
        }
        private boolean needsRenderer(){return !prefs.getBoolean(VideoWallpaperActivity.CROP,true)||WallpaperVideoRenderer.hasAdjustment(prefs);}
        private void scale(){
            if(renderer!=null){renderer.videoSize(videoWidth,videoHeight);renderer.redraw();return;}
            if(player!=null&&prepared)try{
                player.setVideoScalingMode(prefs.getBoolean(VideoWallpaperActivity.CROP,true)?MediaPlayer.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING:MediaPlayer.VIDEO_SCALING_MODE_SCALE_TO_FIT);
            }catch(RuntimeException ignored){}
        }
        private void black(){
            if(surface==null||!surface.getSurface().isValid())return;
            Canvas c=null;try{c=surface.lockCanvas();if(c!=null)c.drawColor(Color.BLACK);}
            catch(RuntimeException ignored){}finally{if(c!=null)try{surface.unlockCanvasAndPost(c);}catch(RuntimeException ignored){}}
        }
        private void sync(){
            if(!shouldPlay()){release(true);return;}
            String uri=prefs.getString(VideoWallpaperActivity.URI,"");
            if(uri.isEmpty()){release(false);black();return;}
            if(player!=null&&uri.equals(loaded))return;
            if(!uri.equals(loaded)){release(false);position=0;}
            loaded=uri;
            MediaPlayer m=new MediaPlayer();player=m;prepared=false;
            try{
                m.setDataSource(LocalVideoWallpaperService.this,Uri.parse(uri));
                videoWidth=0;videoHeight=0;
                if(needsRenderer()&&!renderFallback){
                    try{
                        final android.graphics.Rect frame=surface.getSurfaceFrame();
                        renderer=new WallpaperVideoRenderer(surface.getSurface(),frame.width(),frame.height(),prefs,()->{
                            if(player!=m)return;
                            renderFallback=true;release(true);sync();
                        });
                        m.setSurface(renderer.inputSurface());
                    }catch(RuntimeException ex){
                        if(renderer!=null){renderer.close();renderer=null;}
                        renderFallback=true;
                        m.setSurface(surface.getSurface());
                    }
                }else m.setSurface(surface.getSurface());
                m.setLooping(true);m.setVolume(0f,0f);
                m.setOnPreparedListener(p->{
                    if(player!=p)return;
                    if(!shouldPlay()){release(true);return;}
                    prepared=true;videoWidth=p.getVideoWidth();videoHeight=p.getVideoHeight();scale();
                    try{
                        int duration=p.getDuration();
                        if(position>0&&duration>0){p.setOnSeekCompleteListener(q->{if(player==q&&shouldPlay())try{q.start();}catch(RuntimeException ex){release(false);black();}});p.seekTo(position%duration);}
                        else p.start();
                    }catch(RuntimeException ex){release(false);black();}
                });
                m.setOnVideoSizeChangedListener((p,w,h)->{if(player==p){videoWidth=w;videoHeight=h;scale();}});
                m.setOnErrorListener((p,what,extra)->{if(player==p){release(false);if(shouldPlay())black();}return true;});
                m.prepareAsync();
            }catch(Exception ex){release(false);black();}
        }
        private void release(boolean remember){
            MediaPlayer old=player;player=null;
            if(old!=null){
                if(remember&&prepared)try{position=Math.max(0,old.getCurrentPosition());}catch(RuntimeException ignored){}
                try{old.release();}catch(RuntimeException ignored){}
            }
            if(renderer!=null){renderer.close();renderer=null;}
            if(!remember)position=0;
            prepared=false;
        }
        @Override public void onDestroy(){
            destroyed=true;visible=false;release(false);
            if(prefs!=null)prefs.unregisterOnSharedPreferenceChangeListener(this);
            if(registered)try{unregisterReceiver(screen);}catch(RuntimeException ignored){}
            surface=null;super.onDestroy();
        }
    }
}
