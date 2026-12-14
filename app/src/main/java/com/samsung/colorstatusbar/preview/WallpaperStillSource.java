package com.samsung.colorstatusbar.preview;

import android.content.Context;
import android.graphics.*;
import android.net.Uri;
import android.os.*;
import android.view.Surface;
import java.io.*;
import java.util.concurrent.*;

final class WallpaperStillSource implements AutoCloseable {
    private static final ExecutorService DECODE=Executors.newSingleThreadExecutor();
    private final Handler h=new Handler(Looper.getMainLooper());
    private final WallpaperVideoRenderer renderer;
    private final Runnable ready, failure;
    private Future<?> pending;
    private Bitmap bitmap;
    private Movie gif;
    private int w,hgt;
    private long started;
    private boolean closed,paused;
    private final Runnable tick=()->frame();
    WallpaperStillSource(Context c,WallpaperMedia.Item item,WallpaperVideoRenderer r,Runnable onReady,Runnable onFailure){
        renderer=r;ready=onReady;failure=onFailure;
        pending=DECODE.submit(()->{
            Bitmap b=null;Movie m=null;
            try{
                if("template".equals(item.kind)){
                    int[][] palettes={{0xff12264c,0xff47c8ad,0xff9364c7},{0xff081328,0xff245c95,0xff0bb3bb},{0xff19152d,0xff5e357d,0xffc474b5},{0xff672d49,0xffef895c,0xffffd189}};
                    int i=Math.max(0,Math.min(3,Integer.parseInt(item.uri.substring(9))));
                    b=Bitmap.createBitmap(720,1280,Bitmap.Config.ARGB_8888);Canvas canvas=new Canvas(b);Paint p=new Paint();p.setShader(new LinearGradient(0,0,720,1280,palettes[i],null,Shader.TileMode.CLAMP));canvas.drawRect(0,0,720,1280,p);
                }else{
                    Uri uri=Uri.parse(item.uri);
                    if("gif".equals(item.kind)){
                        byte[] bytes;
                        try(InputStream in=c.getContentResolver().openInputStream(uri);ByteArrayOutputStream out=new ByteArrayOutputStream()){
                            if(in==null)throw new IOException();
                            byte[] chunk=new byte[16384];int n,total=0;
                            while((n=in.read(chunk))!=-1){if(Thread.currentThread().isInterrupted())throw new IOException();total+=n;if(total>12*1024*1024)throw new IOException("GIF exceeds 12MB");out.write(chunk,0,n);}bytes=out.toByteArray();
                        }
                        BitmapFactory.Options bounds=new BitmapFactory.Options();bounds.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(bytes,0,bytes.length,bounds);
                        if(bounds.outWidth<1||bounds.outHeight<1||bounds.outWidth>1920||bounds.outHeight>1920)throw new IOException("GIF dimensions");
                        m=Movie.decodeByteArray(bytes,0,bytes.length);if(m==null)throw new IOException("GIF decode");
                    }else{
                        BitmapFactory.Options opts=new BitmapFactory.Options();opts.inJustDecodeBounds=true;
                        try(InputStream in=c.getContentResolver().openInputStream(uri)){BitmapFactory.decodeStream(in,null,opts);}
                        if(opts.outWidth<1||opts.outHeight<1)throw new IOException("image bounds");
                        opts.inSampleSize=1;while(Math.max(opts.outWidth,opts.outHeight)/opts.inSampleSize>1920)opts.inSampleSize*=2;opts.inJustDecodeBounds=false;
                        try(InputStream in=c.getContentResolver().openInputStream(uri)){b=BitmapFactory.decodeStream(in,null,opts);}
                        if(b==null)throw new IOException("image decode");
                    }
                }
                final Bitmap result=b;final Movie animation=m;
                h.post(()->{
                    if(closed){if(result!=null)result.recycle();return;}
                    bitmap=result;gif=animation;w=bitmap!=null?bitmap.getWidth():gif.width();hgt=bitmap!=null?bitmap.getHeight():gif.height();
                    if(w<1||hgt<1){failure.run();return;}
                    renderer.setInputSize(w,hgt);renderer.videoSize(w,hgt);started=SystemClock.uptimeMillis();frame();if(!closed)ready.run();
                });
            }catch(Exception|OutOfMemoryError ex){if(b!=null)b.recycle();h.post(()->{if(!closed)failure.run();});}
        });
    }
    private void frame(){
        if(closed||paused||(bitmap==null&&gif==null))return;
        Surface s=renderer.inputSurface();Canvas canvas=null;boolean ok=true;
        try{
            canvas=s.lockCanvas(null);canvas.drawColor(Color.BLACK);
            if(bitmap!=null)canvas.drawBitmap(bitmap,null,new Rect(0,0,canvas.getWidth(),canvas.getHeight()),null);
            else{gif.setTime((int)((SystemClock.uptimeMillis()-started)%Math.max(1,gif.duration()==0?1000:gif.duration())));canvas.scale(canvas.getWidth()/(float)w,canvas.getHeight()/(float)hgt);gif.draw(canvas,0,0);}
        }catch(RuntimeException e){ok=false;}finally{if(canvas!=null)try{s.unlockCanvasAndPost(canvas);}catch(RuntimeException e){ok=false;}}
        if(!ok){failure.run();return;}
        if(gif!=null)h.postDelayed(tick,50);
    }
    void pause(boolean p){if(closed||paused==p)return;paused=p;h.removeCallbacks(tick);if(!p)frame();}
    @Override public void close(){closed=true;h.removeCallbacks(tick);if(pending!=null)pending.cancel(true);if(bitmap!=null){bitmap.recycle();bitmap=null;}gif=null;}
}
