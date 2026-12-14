package com.samsung.colorstatusbar.preview;

import android.content.SharedPreferences;
import android.graphics.SurfaceTexture;
import android.opengl.*;
import android.os.Handler;
import android.os.Looper;
import android.view.Surface;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

/** Frame-driven video compositor. All calls are on the wallpaper engine's main looper. */
final class WallpaperVideoRenderer implements AutoCloseable {
    private static final String VERT="attribute vec2 aPos; attribute vec2 aTex; uniform vec4 uGeometry; uniform mat4 uTex; varying vec2 vTex; void main(){gl_Position=vec4(aPos*uGeometry.xy+uGeometry.zw,0.0,1.0);vTex=(uTex*vec4(aTex,0.0,1.0)).xy;}";
    private static final String FRAG="#extension GL_OES_EGL_image_external : require\nprecision mediump float; uniform samplerExternalOES uVideo; varying vec2 vTex; void main(){gl_FragColor=texture2D(uVideo,vTex);}";
    private static int displayUsers;
    private EGLDisplay display=EGL14.EGL_NO_DISPLAY;
    private EGLContext context=EGL14.EGL_NO_CONTEXT;
    private EGLSurface window=EGL14.EGL_NO_SURFACE;
    private boolean acquired,closed,hasFrame,failed;
    private int texture,program,aPos,aTex,uGeometry,uTex,uVideo;
    private int width,height,videoWidth,videoHeight;
    private SurfaceTexture frames;
    private Surface input;
    private final SharedPreferences prefs;
    private boolean previewOverride,previewCrop;
    private float previewZoom=1f,previewWidth=1f,previewHeight=1f,previewX,previewY;
    private final Runnable failure;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final FloatBuffer vertices=buffer(new float[]{-1,-1, 1,-1, -1,1, 1,1});
    private final FloatBuffer coords=buffer(new float[]{0,0, 1,0, 0,1, 1,1});
    private final float[] matrix=new float[16];
    WallpaperVideoRenderer(Surface output,int w,int h,SharedPreferences p,Runnable onFailure){
        prefs=p;failure=onFailure;width=Math.max(1,w);height=Math.max(1,h);
        try{
            display=EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
            check(display!=EGL14.EGL_NO_DISPLAY,"display");
            if(displayUsers==0){int[] version=new int[2];check(EGL14.eglInitialize(display,version,0,version,1),"initialize");}
            displayUsers++;acquired=true;
            int[] attrs={EGL14.EGL_RED_SIZE,8,EGL14.EGL_GREEN_SIZE,8,EGL14.EGL_BLUE_SIZE,8,EGL14.EGL_RENDERABLE_TYPE,EGL14.EGL_OPENGL_ES2_BIT,EGL14.EGL_SURFACE_TYPE,EGL14.EGL_WINDOW_BIT,EGL14.EGL_NONE};
            EGLConfig[] configs=new EGLConfig[1];int[] count=new int[1];
            check(EGL14.eglChooseConfig(display,attrs,0,configs,0,1,count,0)&&count[0]>0,"config");
            context=EGL14.eglCreateContext(display,configs[0],EGL14.EGL_NO_CONTEXT,new int[]{EGL14.EGL_CONTEXT_CLIENT_VERSION,2,EGL14.EGL_NONE},0);
            check(context!=EGL14.EGL_NO_CONTEXT,"context");
            window=EGL14.eglCreateWindowSurface(display,configs[0],output,new int[]{EGL14.EGL_NONE},0);
            check(window!=EGL14.EGL_NO_SURFACE,"window");
            bind();
            try{
                program=link();
                aPos=GLES20.glGetAttribLocation(program,"aPos");aTex=GLES20.glGetAttribLocation(program,"aTex");
                uGeometry=GLES20.glGetUniformLocation(program,"uGeometry");uTex=GLES20.glGetUniformLocation(program,"uTex");uVideo=GLES20.glGetUniformLocation(program,"uVideo");
                int[] t=new int[1];GLES20.glGenTextures(1,t,0);texture=t[0];check(texture!=0,"texture");
                GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,texture);
                GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,GLES20.GL_TEXTURE_MIN_FILTER,GLES20.GL_LINEAR);
                GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,GLES20.GL_TEXTURE_MAG_FILTER,GLES20.GL_LINEAR);
                GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,GLES20.GL_TEXTURE_WRAP_S,GLES20.GL_CLAMP_TO_EDGE);
                GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,GLES20.GL_TEXTURE_WRAP_T,GLES20.GL_CLAMP_TO_EDGE);
                frames=new SurfaceTexture(texture);input=new Surface(frames);
                frames.setOnFrameAvailableListener(t0->draw(true),handler);
            }finally{unbind();}
        }catch(RuntimeException e){close();throw e;}
    }
    Surface inputSurface(){return input;}
    void setInputSize(int w,int h){if(frames!=null)frames.setDefaultBufferSize(w,h);}
    static boolean isAdjustment(String k){
        return VideoWallpaperActivity.ZOOM.equals(k)||VideoWallpaperActivity.WIDTH.equals(k)||VideoWallpaperActivity.HEIGHT.equals(k)||VideoWallpaperActivity.X.equals(k)||VideoWallpaperActivity.Y.equals(k);
    }
    static boolean hasAdjustment(SharedPreferences p){
        return p.getInt(VideoWallpaperActivity.ZOOM,100)!=100||p.getInt(VideoWallpaperActivity.WIDTH,100)!=100||p.getInt(VideoWallpaperActivity.HEIGHT,100)!=100||p.getInt(VideoWallpaperActivity.X,0)!=0||p.getInt(VideoWallpaperActivity.Y,0)!=0;
    }
    void resize(int w,int h){width=Math.max(1,w);height=Math.max(1,h);redraw();}
    void videoSize(int w,int h){videoWidth=w;videoHeight=h;}
    void redraw(){if(hasFrame)draw(false);}
    void previewGeometry(boolean crop,float zoom,float w,float h,float x,float y){previewOverride=true;previewCrop=crop;previewZoom=zoom/100f;previewWidth=w/100f;previewHeight=h/100f;previewX=x/100f;previewY=y/100f;redraw();}
    private static FloatBuffer buffer(float[] a){FloatBuffer b=ByteBuffer.allocateDirect(a.length*4).order(ByteOrder.nativeOrder()).asFloatBuffer();b.put(a).position(0);return b;}
    private static void check(boolean ok,String what){if(!ok)throw new IllegalStateException("Wallpaper EGL "+what);}
    private void bind(){check(EGL14.eglMakeCurrent(display,window,window,context),"make current");}
    private void unbind(){EGL14.eglMakeCurrent(display,EGL14.EGL_NO_SURFACE,EGL14.EGL_NO_SURFACE,EGL14.EGL_NO_CONTEXT);}
    private static int shader(int type,String code){
        int s=GLES20.glCreateShader(type);GLES20.glShaderSource(s,code);GLES20.glCompileShader(s);
        int[] ok=new int[1];GLES20.glGetShaderiv(s,GLES20.GL_COMPILE_STATUS,ok,0);
        if(ok[0]==0){String log=GLES20.glGetShaderInfoLog(s);GLES20.glDeleteShader(s);throw new IllegalStateException(log);}
        return s;
    }
    private static int link(){
        int v=shader(GLES20.GL_VERTEX_SHADER,VERT),f=0,p=0;
        try{f=shader(GLES20.GL_FRAGMENT_SHADER,FRAG);p=GLES20.glCreateProgram();GLES20.glAttachShader(p,v);GLES20.glAttachShader(p,f);GLES20.glLinkProgram(p);int[] ok=new int[1];GLES20.glGetProgramiv(p,GLES20.GL_LINK_STATUS,ok,0);if(ok[0]==0){GLES20.glDeleteProgram(p);throw new IllegalStateException("Wallpaper shader link");}return p;}
        finally{GLES20.glDeleteShader(v);if(f!=0)GLES20.glDeleteShader(f);}
    }
    private float factor(String k,int lo,int hi,int def){return Math.max(lo,Math.min(hi,prefs.getInt(k,def)))/100f;}
    private void draw(boolean update){
        if(closed||failed)return;
        try{
            bind();
            try{
                if(update){frames.updateTexImage();frames.getTransformMatrix(matrix);hasFrame=true;}
                if(!hasFrame)return;
                int[] size=new int[2];
                if(EGL14.eglQuerySurface(display,window,EGL14.EGL_WIDTH,size,0)&&EGL14.eglQuerySurface(display,window,EGL14.EGL_HEIGHT,size,1)&&size[0]>0&&size[1]>0){width=size[0];height=size[1];}
                float sx=1f,sy=1f;
                if((previewOverride?previewCrop:prefs.getBoolean(VideoWallpaperActivity.CROP,true))&&videoWidth>0&&videoHeight>0){
                    float ratio=(videoWidth/(float)videoHeight)/(width/(float)height);
                    sx=Math.max(1f,ratio);sy=Math.max(1f,1f/ratio);
                }
                float zoom=previewOverride?previewZoom:factor(VideoWallpaperActivity.ZOOM,50,300,100);
                sx*=zoom*(previewOverride?previewWidth:factor(VideoWallpaperActivity.WIDTH,50,200,100));
                sy*=zoom*(previewOverride?previewHeight:factor(VideoWallpaperActivity.HEIGHT,50,200,100));
                GLES20.glViewport(0,0,width,height);GLES20.glClearColor(0,0,0,1);GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
                GLES20.glUseProgram(program);GLES20.glActiveTexture(GLES20.GL_TEXTURE0);GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,texture);
                GLES20.glUniform1i(uVideo,0);GLES20.glUniformMatrix4fv(uTex,1,false,matrix,0);
                GLES20.glUniform4f(uGeometry,sx,sy,previewOverride?previewX:factor(VideoWallpaperActivity.X,-100,100,0),-(previewOverride?previewY:factor(VideoWallpaperActivity.Y,-100,100,0)));
                vertices.position(0);coords.position(0);
                GLES20.glEnableVertexAttribArray(aPos);GLES20.glEnableVertexAttribArray(aTex);
                GLES20.glVertexAttribPointer(aPos,2,GLES20.GL_FLOAT,false,0,vertices);GLES20.glVertexAttribPointer(aTex,2,GLES20.GL_FLOAT,false,0,coords);
                GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP,0,4);
                check(EGL14.eglSwapBuffers(display,window),"swap");
            }finally{unbind();}
        }catch(RuntimeException ex){failed=true;handler.post(()->{if(!closed)failure.run();});}
    }
    @Override public void close(){
        if(closed)return;closed=true;
        if(frames!=null)frames.setOnFrameAvailableListener(null);
        if(input!=null){input.release();input=null;}
        if(frames!=null){frames.release();frames=null;}
        if(acquired){
            if(context!=EGL14.EGL_NO_CONTEXT&&window!=EGL14.EGL_NO_SURFACE){
                if(EGL14.eglMakeCurrent(display,window,window,context)){
                    if(program!=0)GLES20.glDeleteProgram(program);
                    if(texture!=0)GLES20.glDeleteTextures(1,new int[]{texture},0);
                    unbind();
                }
            }
            if(window!=EGL14.EGL_NO_SURFACE)EGL14.eglDestroySurface(display,window);
            if(context!=EGL14.EGL_NO_CONTEXT)EGL14.eglDestroyContext(display,context);
            if(--displayUsers==0)EGL14.eglTerminate(display);
            acquired=false;
        }
    }
}
