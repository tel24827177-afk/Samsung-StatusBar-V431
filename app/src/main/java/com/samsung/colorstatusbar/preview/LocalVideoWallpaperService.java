package com.samsung.colorstatusbar.preview;

import android.service.wallpaper.WallpaperService;
import android.content.*;
import android.graphics.Canvas;
import android.graphics.Color;
import android.media.MediaPlayer;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import java.util.ArrayList;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;
import android.view.SurfaceHolder;

/** Native wallpaper engine; independent of accessibility overlays and edge animation. */
public class LocalVideoWallpaperService extends WallpaperService {
    public static volatile String clockReport="尚未啟動本 App 的鎖屏桌布引擎";
    protected String preferenceName(){return VideoWallpaperActivity.PREF;}
    @Override public Engine onCreateEngine(){return new VideoEngine();}
    private final class VideoEngine extends Engine implements SharedPreferences.OnSharedPreferenceChangeListener {
        private SharedPreferences prefs,clockPrefs;
        private android.app.KeyguardManager clockKeyguard;
        private boolean lockEngine;
        private final Runnable clockPulse=new Runnable(){public void run(){if(!shouldPlay()||!clockEnabled()||renderer==null)return;renderer.clockPulse();handler.postDelayed(this,100);}};
        private boolean clockEnabled(){return lockEngine&&clockPrefs!=null&&clockPrefs.getBoolean("enabled",false);}
        private boolean clockVisible(){return clockEnabled()&&shouldPlay()&&(isPreview()||(clockKeyguard!=null&&clockKeyguard.isKeyguardLocked()));}
        private boolean innerClock(){return getResources().getConfiguration().smallestScreenWidthDp>=600;}
        private void setupClock(){if(renderer!=null&&lockEngine){renderer.setLockClock(clockPrefs,this::clockVisible,this::innerClock);handler.removeCallbacks(clockPulse);if(clockEnabled())handler.post(clockPulse);}}
        private MediaPlayer player;
        private WallpaperVideoRenderer renderer;
        private WallpaperStillSource still;
        private final Handler handler=new Handler(Looper.getMainLooper());
        private final Runnable slide=()->advance(1);
        private String cursor="", selection="";
        private boolean paused, audioGranted;
        private float downX,downY,lastTapX,lastTapY;
        private long downAt,lastTapAt;
        private final AudioManager.OnAudioFocusChangeListener audioListener=change->{audioGranted=change==AudioManager.AUDIOFOCUS_GAIN;volume();};
        private boolean renderFallback;
        private int videoWidth,videoHeight;
        private SurfaceHolder surface;
        private boolean visible, prepared, destroyed, registered;
        private int position;
        private String loaded="";
        private final BroadcastReceiver screen=new BroadcastReceiver(){
            @Override public void onReceive(Context c,Intent i){
                if(Intent.ACTION_SCREEN_OFF.equals(i.getAction()))hide();
                else {sync();if(renderer!=null)renderer.redraw();}
            }
        };
        @Override public void onCreate(SurfaceHolder h){
            super.onCreate(h);
            prefs=getSharedPreferences(preferenceName(),MODE_PRIVATE);
            lockEngine=VideoWallpaperActivity.LOCK_PREF.equals(preferenceName());
            if(lockEngine){clockPrefs=getSharedPreferences(com.samsung.colorstatusbar.LockClockArtwork.PREF,MODE_PRIVATE);clockPrefs.registerOnSharedPreferenceChangeListener(this);clockKeyguard=getSystemService(android.app.KeyguardManager.class);clockReport="鎖屏桌布引擎已啟動";}
            prefs.registerOnSharedPreferenceChangeListener(this);
            touchSettings();setOffsetNotificationsEnabled(false);
            IntentFilter f=new IntentFilter(Intent.ACTION_SCREEN_OFF);f.addAction(Intent.ACTION_SCREEN_ON);f.addAction(Intent.ACTION_USER_PRESENT);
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
            super.onVisibilityChanged(value);visible=value;if(value)sync();else hide();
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
            if(p==clockPrefs){if("enabled".equals(key)){release(true);renderFallback=false;sync();}else if(renderer!=null)renderer.refreshClock();return;}
            if(VideoWallpaperActivity.URI.equals(key)){selection="";cursor="";release(false);position=0;loaded="";renderFallback=false;paused=false;sync();}
            else if(WallpaperMedia.LIST.equals(key)){
                WallpaperMedia.Item item=current();
                if(item==null||!item.uri.equals(loaded)){release(false);sync();}
                else{if(player!=null&&prepared)try{player.setLooping(!repeatAll());}catch(RuntimeException ignored){}slideTimer();}
            }else if(VideoWallpaperActivity.AUDIO.equals(key))audio();
            else if(VideoWallpaperActivity.TAP.equals(key)||VideoWallpaperActivity.SWIPE.equals(key))touchSettings();
            else if(VideoWallpaperActivity.REPEAT_ALL.equals(key)){if(player!=null&&prepared)try{player.setLooping(!repeatAll());}catch(RuntimeException ignored){}slideTimer();}
            else if(VideoWallpaperActivity.CROP.equals(key)||WallpaperVideoRenderer.isAdjustment(key)){
                if(!shouldPlay())return;
                // Preserve the original direct player for default crop; switch only when needed.
                if(!renderFallback && player!=null && (renderer!=null)!=needsRenderer()){release(true);sync();}
                else scale();
            }
        }
        private void touchSettings(){setTouchEventsEnabled(prefs.getBoolean(VideoWallpaperActivity.TAP,false)||prefs.getBoolean(VideoWallpaperActivity.SWIPE,false));}
        private void hide(){release(!prefs.getBoolean(VideoWallpaperActivity.RESTART,false));paused=false;lastTapAt=0;}
        private WallpaperMedia.Item current(){
            ArrayList<WallpaperMedia.Item> list=WallpaperMedia.items(prefs);
            String selected=prefs.getString(VideoWallpaperActivity.URI,"");
            if(!selected.equals(selection)){selection=selected;cursor=selected;}
            int index=WallpaperMedia.index(list,cursor);
            if(index<0){cursor=selected;index=WallpaperMedia.index(list,cursor);}
            return index>=0?list.get(index):null;
        }
        private void advance(int delta){
            if(!shouldPlay()||paused)return;
            ArrayList<WallpaperMedia.Item> list=WallpaperMedia.items(prefs);if(list.size()<2)return;
            WallpaperMedia.Item item=current();int i=item==null?0:WallpaperMedia.index(list,item.uri);
            cursor=list.get((i+delta+list.size())%list.size()).uri;
            release(false);renderFallback=false;sync();
        }
        private boolean repeatAll(){return prefs.getBoolean(VideoWallpaperActivity.REPEAT_ALL,false)&&WallpaperMedia.items(prefs).size()>1;}
        private void slideTimer(){handler.removeCallbacks(slide);if(still!=null&&repeatAll()&&!paused&&shouldPlay())handler.postDelayed(slide,10000);}
        private void volume(){if(player!=null&&prepared)try{float v=audioGranted&&prefs.getBoolean(VideoWallpaperActivity.AUDIO,false)&&shouldPlay()&&!paused?1f:0f;player.setVolume(v,v);}catch(RuntimeException ignored){}}
        private void audio(){
            AudioManager am=(AudioManager)getSystemService(AUDIO_SERVICE);if(am==null)return;
            if(prefs.getBoolean(VideoWallpaperActivity.AUDIO,false)&&shouldPlay()&&!paused&&player!=null&&prepared){
                if(!audioGranted)audioGranted=am.requestAudioFocus(audioListener,AudioManager.STREAM_MUSIC,AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)==AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
            }else{am.abandonAudioFocus(audioListener);audioGranted=false;}
            volume();
        }
        @Override public void onTouchEvent(MotionEvent e){
            super.onTouchEvent(e);if(!shouldPlay()||e.getPointerCount()!=1)return;
            float density=getResources().getDisplayMetrics().density;
            if(e.getActionMasked()==MotionEvent.ACTION_DOWN){downX=e.getX();downY=e.getY();downAt=e.getEventTime();}
            else if(e.getActionMasked()==MotionEvent.ACTION_UP){
                float dx=e.getX()-downX,dy=e.getY()-downY;long now=e.getEventTime();
                if(prefs.getBoolean(VideoWallpaperActivity.SWIPE,false)&&Math.abs(dx)>70*density&&Math.abs(dx)>Math.abs(dy)*1.5f&&now-downAt<1000){lastTapAt=0;advance(dx<0?1:-1);return;}
                if(prefs.getBoolean(VideoWallpaperActivity.TAP,false)&&Math.abs(dx)<18*density&&Math.abs(dy)<18*density&&now-downAt<300){
                    if(lastTapAt>0&&now-lastTapAt<350&&Math.hypot(e.getX()-lastTapX,e.getY()-lastTapY)<40*density){
                        lastTapAt=0;paused=!paused;
                        if(still!=null)still.pause(paused);
                        if(player!=null&&prepared)try{if(paused)player.pause();else player.start();}catch(RuntimeException ignored){}
                        audio();slideTimer();
                    }else{lastTapAt=now;lastTapX=e.getX();lastTapY=e.getY();}
                }
            }
        }
        private boolean needsRenderer(){return clockEnabled()||!prefs.getBoolean(VideoWallpaperActivity.CROP,true)||WallpaperVideoRenderer.hasAdjustment(prefs);}
        private void scale(){
            if(renderer!=null){if(still==null)renderer.videoSize(videoWidth,videoHeight);renderer.redraw();return;}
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
            WallpaperMedia.Item item=current();
            if(item==null){release(false);return;}
            String uri=item.uri;
            if((player!=null||still!=null)&&uri.equals(loaded))return;
            if(!uri.equals(loaded)){release(false);position=0;}
            loaded=uri;
            if(!"video".equals(item.kind)){
                try{
                    final android.graphics.Rect frame=surface.getSurfaceFrame();
                    renderer=new WallpaperVideoRenderer(surface.getSurface(),frame.width(),frame.height(),prefs,()->{release(false);});
                    setupClock();
                    still=new WallpaperStillSource(LocalVideoWallpaperService.this,item,renderer,()->slideTimer(),()->{release(false);android.util.Log.w("WallpaperMedia","Image or GIF unavailable");});
                }catch(RuntimeException ex){release(false);}
                return;
            }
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
                        setupClock();
                        m.setSurface(renderer.inputSurface());
                    }catch(RuntimeException ex){
                        if(renderer!=null){renderer.close();renderer=null;}
                        renderFallback=true;
                        m.setSurface(surface.getSurface());
                    }
                }else m.setSurface(surface.getSurface());
                m.setLooping(!repeatAll());m.setVolume(0f,0f);
                m.setOnCompletionListener(p->{if(player==p&&repeatAll())advance(1);});
                m.setOnPreparedListener(p->{
                    if(player!=p)return;
                    if(!shouldPlay()){release(true);return;}
                    prepared=true;videoWidth=p.getVideoWidth();videoHeight=p.getVideoHeight();p.setLooping(!repeatAll());scale();audio();
                    try{
                        int duration=p.getDuration();
                        if(position>0&&duration>0){p.setOnSeekCompleteListener(q->{if(player==q&&shouldPlay()&&!paused)try{q.start();}catch(RuntimeException ex){release(false);black();}});p.seekTo(position%duration);}
                        else if(!paused)p.start();
                    }catch(RuntimeException ex){release(false);black();}
                });
                m.setOnVideoSizeChangedListener((p,w,h)->{if(player==p){videoWidth=w;videoHeight=h;scale();}});
                m.setOnErrorListener((p,what,extra)->{if(player==p){release(false);if(shouldPlay())black();}return true;});
                m.prepareAsync();
            }catch(Exception ex){release(false);black();}
        }
        private void release(boolean remember){
            handler.removeCallbacks(slide);handler.removeCallbacks(clockPulse);
            if(still!=null){still.close();still=null;}
            MediaPlayer old=player;player=null;
            AudioManager am=(AudioManager)getSystemService(AUDIO_SERVICE);if(am!=null)am.abandonAudioFocus(audioListener);audioGranted=false;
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
            if(clockPrefs!=null)clockPrefs.unregisterOnSharedPreferenceChangeListener(this);
            if(registered)try{unregisterReceiver(screen);}catch(RuntimeException ignored){}
            surface=null;super.onDestroy();
        }
    }
}
