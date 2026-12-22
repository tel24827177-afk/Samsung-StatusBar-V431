package com.samsung.colorstatusbar.preview;

import android.content.SharedPreferences;
import android.graphics.SurfaceTexture;
import android.os.SystemClock;
import java.util.function.BooleanSupplier;
import android.opengl.*;
import android.os.Handler;
import android.os.Looper;
import android.view.Surface;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

/** Frame-driven video compositor. All calls are on the wallpaper engine's main looper. */
final class WallpaperVideoRenderer implements AutoCloseable {
    private static final String VERT="attribute vec2 aPos; attribute vec2 aTex; uniform vec4 uGeometry; uniform mediump mat4 uTex; varying mediump vec2 vTex; varying mediump vec2 vRaw; void main(){gl_Position=vec4(aPos*uGeometry.xy+uGeometry.zw,0.0,1.0);vRaw=aTex;vTex=(uTex*vec4(aTex,0.0,1.0)).xy;}";
    private static final String FRAG="#extension GL_OES_EGL_image_external : require\nprecision mediump float;\nuniform samplerExternalOES uVideo;\nuniform mediump mat4 uTex;\nuniform int uFill;\nuniform vec4 uForeground;\nuniform vec2 uBlurScale;\nuniform vec2 uOverlap;\nvarying mediump vec2 vTex;\nvarying mediump vec2 vRaw;\nvec3 src(vec2 uv){\n    vec2 safe=clamp(uv,vec2(0.003),vec2(0.997));\n    return texture2D(uVideo,(uTex*vec4(safe,0.0,1.0)).xy).rgb;\n}\nvec3 corner(vec2 p){\n    return src(p);\n}\nvoid main(){\n    if(uFill==0){gl_FragColor=texture2D(uVideo,vTex);return;}\n    vec2 screen=vRaw*2.0-1.0;\n    // Background overlaps foreground edges by four physical pixels.\n    // Never leave a hole between the rasterized quad and this discard test.\n    if(all(lessThan(abs(screen-uForeground.zw)+uOverlap,uForeground.xy)))discard;\n    if(uFill==2){\n        vec2 p=(vRaw-0.5)/uBlurScale+0.5;\n        vec2 d=vec2(0.09,0.09);\n        vec3 c=src(p)*0.20;\n        c+=(src(p+vec2(d.x,0.0))+src(p-vec2(d.x,0.0))+src(p+vec2(0.0,d.y))+src(p-vec2(0.0,d.y)))*0.12;\n        c+=(src(p+d)+src(p-d)+src(p+vec2(d.x,-d.y))+src(p+vec2(-d.x,d.y)))*0.08;\n        gl_FragColor=vec4(c,1.0);return;\n    }\n    vec2 q=((vRaw*2.0-1.0-uForeground.zw)/uForeground.xy+1.0)*0.5;\n    vec2 edge=clamp(q,vec2(0.003),vec2(0.997));\n    vec2 delta=q-edge;\n    float dist=max(abs(delta.x),abs(delta.y));\n    vec2 tangent=abs(delta.x)>abs(delta.y)?vec2(0.0,0.025):vec2(0.025,0.0);\n    vec3 rim=src(edge)*0.5+(src(edge+tangent)+src(edge-tangent))*0.25;\n    vec3 bottom=mix(corner(vec2(0.025,0.025)),corner(vec2(0.975,0.025)),edge.x);\n    vec3 top=mix(corner(vec2(0.025,0.975)),corner(vec2(0.975,0.975)),edge.x);\n    vec3 extended=mix(bottom,top,edge.y);\n    gl_FragColor=vec4(mix(rim,extended,smoothstep(0.0,0.18,dist)),1.0);\n}";
    private static int displayUsers;
    private SharedPreferences clockPrefs;
    private BooleanSupplier clockVisible,clockInner;
    private WallpaperClockLayer clockLayer;
    private long lastVideoFrame;
    void setLockClock(SharedPreferences p,BooleanSupplier visible,BooleanSupplier inner){clockPrefs=p;clockVisible=visible;clockInner=inner;}
    void refreshClock(){if(clockLayer!=null)clockLayer.invalidate();redraw();}
    void clockPulse(){if(clockVisible!=null&&SystemClock.uptimeMillis()-lastVideoFrame>=95)redraw();}
    private EGLDisplay display=EGL14.EGL_NO_DISPLAY;
    private EGLContext context=EGL14.EGL_NO_CONTEXT;
    private EGLSurface window=EGL14.EGL_NO_SURFACE;
    private boolean acquired,closed,hasFrame,failed;
    private int texture,program,aPos,aTex,uGeometry,uTex,uVideo,uFill,uForeground,uBlurScale,uOverlap;
    private int width,height,videoWidth,videoHeight;
    private SurfaceTexture frames;
    private Surface input;
    private final SharedPreferences prefs;
    private boolean previewOverride,previewCrop;
    private int previewFill,previewColor;
    private float previewZoom=1f,previewWidth=1f,previewHeight=1f,previewX,previewY;
    private final Runnable failure;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final FloatBuffer vertices=buffer(new float[]{-1,-1, 1,-1, -1,1, 1,1});
    private final FloatBuffer coords=buffer(new float[]{0,0, 1,0, 0,1, 1,1});
    private final float[] matrix=new float[16];
    private final int[] surfaceSize=new int[2];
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
                uFill=GLES20.glGetUniformLocation(program,"uFill");uForeground=GLES20.glGetUniformLocation(program,"uForeground");uBlurScale=GLES20.glGetUniformLocation(program,"uBlurScale");uOverlap=GLES20.glGetUniformLocation(program,"uOverlap");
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
        return WallpaperBackground.MODE.equals(k)||WallpaperBackground.COLOR.equals(k)||VideoWallpaperActivity.ZOOM.equals(k)||VideoWallpaperActivity.WIDTH.equals(k)||VideoWallpaperActivity.HEIGHT.equals(k)||VideoWallpaperActivity.X.equals(k)||VideoWallpaperActivity.Y.equals(k);
    }
    static boolean hasAdjustment(SharedPreferences p){
        return WallpaperBackground.mode(p)!=0||p.getInt(VideoWallpaperActivity.ZOOM,100)!=100||p.getInt(VideoWallpaperActivity.WIDTH,100)!=100||p.getInt(VideoWallpaperActivity.HEIGHT,100)!=100||p.getInt(VideoWallpaperActivity.X,0)!=0||p.getInt(VideoWallpaperActivity.Y,0)!=0;
    }
    void resize(int w,int h){width=Math.max(1,w);height=Math.max(1,h);redraw();}
    void videoSize(int w,int h){videoWidth=w;videoHeight=h;}
    void redraw(){if(hasFrame)draw(false);}
    void previewGeometry(boolean crop,float zoom,float w,float h,float x,float y,int fill,int color){previewOverride=true;previewCrop=crop;previewZoom=zoom/100f;previewWidth=w/100f;previewHeight=h/100f;previewX=x/100f;previewY=y/100f;previewFill=WallpaperBackground.validMode(fill);previewColor=color;redraw();}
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
                if(update){frames.updateTexImage();frames.getTransformMatrix(matrix);hasFrame=true;lastVideoFrame=SystemClock.uptimeMillis();}
                if(!hasFrame)return;
                int[] size=surfaceSize;
                if(EGL14.eglQuerySurface(display,window,EGL14.EGL_WIDTH,size,0)&&EGL14.eglQuerySurface(display,window,EGL14.EGL_HEIGHT,size,1)&&size[0]>0&&size[1]>0){width=size[0];height=size[1];}
                float sx=1f,sy=1f,baseX=1f,baseY=1f;
                if(videoWidth>0&&videoHeight>0){float ratio=(videoWidth/(float)videoHeight)/(width/(float)height);baseX=Math.max(1f,ratio);baseY=Math.max(1f,1f/ratio);}
                if((previewOverride?previewCrop:prefs.getBoolean(VideoWallpaperActivity.CROP,true))&&videoWidth>0&&videoHeight>0){
                    sx=baseX;sy=baseY;
                }
                float zoom=previewOverride?previewZoom:factor(VideoWallpaperActivity.ZOOM,50,300,100);
                sx*=zoom*(previewOverride?previewWidth:factor(VideoWallpaperActivity.WIDTH,50,200,100));
                sy*=zoom*(previewOverride?previewHeight:factor(VideoWallpaperActivity.HEIGHT,50,200,100));
                GLES20.glViewport(0,0,width,height);GLES20.glClearColor(0,0,0,1);GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
                GLES20.glUseProgram(program);GLES20.glActiveTexture(GLES20.GL_TEXTURE0);GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,texture);
                GLES20.glUniform1i(uVideo,0);GLES20.glUniformMatrix4fv(uTex,1,false,matrix,0);
                float tx=previewOverride?previewX:factor(VideoWallpaperActivity.X,-100,100,0);
                float ty=-(previewOverride?previewY:factor(VideoWallpaperActivity.Y,-100,100,0));
                int fill=previewOverride?previewFill:WallpaperBackground.mode(prefs);
                int color=previewOverride?previewColor:WallpaperBackground.color(prefs);
                vertices.position(0);coords.position(0);
                GLES20.glEnableVertexAttribArray(aPos);GLES20.glEnableVertexAttribArray(aTex);
                GLES20.glVertexAttribPointer(aPos,2,GLES20.GL_FLOAT,false,0,vertices);GLES20.glVertexAttribPointer(aTex,2,GLES20.GL_FLOAT,false,0,coords);
                // No extra fill pass when the foreground already covers the surface.
                if(fill!=0&&(sx<1f+Math.abs(tx)||sy<1f+Math.abs(ty))){
                    if(fill==3){
                        GLES20.glClearColor(((color>>16)&255)/255f,((color>>8)&255)/255f,(color&255)/255f,1f);
                        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
                    }else{
                        GLES20.glUniform1i(uFill,fill);
                        GLES20.glUniform4f(uGeometry,1f,1f,0f,0f);
                        GLES20.glUniform4f(uForeground,sx,sy,tx,ty);
                        GLES20.glUniform2f(uBlurScale,baseX,baseY);
                        GLES20.glUniform2f(uOverlap,8f/width,8f/height);
                        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP,0,4);
                    }
                }
                GLES20.glUniform1i(uFill,0);
                GLES20.glUniform4f(uGeometry,sx,sy,tx,ty);
                GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP,0,4);
                if(clockVisible!=null&&clockVisible.getAsBoolean()){
                    try{if(clockLayer==null)clockLayer=new WallpaperClockLayer();clockLayer.draw(width,height,clockPrefs,clockInner!=null&&clockInner.getAsBoolean());}
                    catch(RuntimeException err){LocalVideoWallpaperService.clockReport="時鐘圖層失敗："+err.getClass().getSimpleName();if(clockLayer!=null){clockLayer.close();clockLayer=null;}}
                }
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
                    if(clockLayer!=null){clockLayer.close();clockLayer=null;}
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
