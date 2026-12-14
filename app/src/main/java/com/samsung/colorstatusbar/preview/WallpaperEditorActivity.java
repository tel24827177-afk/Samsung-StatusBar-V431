package com.samsung.colorstatusbar.preview;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Bundle;
import android.view.*;
import android.widget.*;

/** Local gesture editor. Geometry is held in memory until the user explicitly saves. */
public final class WallpaperEditorActivity extends Activity implements SurfaceHolder.Callback {
    private SharedPreferences prefs;
    private WallpaperMedia.Item item;
    private SurfaceView preview;
    private WallpaperVideoRenderer renderer;
    private WallpaperStillSource still;
    private MediaPlayer player;
    private SurfaceHolder holder;
    private boolean resumed,ready,crop,updating,drag;
    private float zoom,w,h,x,y,lastX,lastY;
    private int slot,fillMode,fillColor;
    private Button fillButton;
    private TextView status;
    private Button save,apply;
    private LinearLayout detail;
    private final SeekBar[] bars=new SeekBar[5];
    private final TextView[] labels=new TextView[5];
    private final String[] titles={"整體縮放","左右寬度","上下高度","水平位置","垂直位置"};
    private final int[] min={50,50,50,-100,-100},max={300,200,200,100,100};
    private CheckBox cropBox;
    private ScaleGestureDetector detector;
    private int dp(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private static float clamp(float n,float a,float b){return Math.max(a,Math.min(b,n));}
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        slot=getIntent().getIntExtra("slot",0)==1?1:0;
        prefs=getSharedPreferences(slot==0?VideoWallpaperActivity.PREF:VideoWallpaperActivity.LOCK_PREF,MODE_PRIVATE);
        item=WallpaperMedia.active(prefs);
        if(item==null){finish();return;}
        zoom=prefs.getInt(VideoWallpaperActivity.ZOOM,100);w=prefs.getInt(VideoWallpaperActivity.WIDTH,100);h=prefs.getInt(VideoWallpaperActivity.HEIGHT,100);
        x=prefs.getInt(VideoWallpaperActivity.X,0);y=prefs.getInt(VideoWallpaperActivity.Y,0);crop=prefs.getBoolean(VideoWallpaperActivity.CROP,true);
        if(state!=null&&item.uri.equals(state.getString("uri"))){zoom=state.getFloat("z",zoom);w=state.getFloat("w",w);h=state.getFloat("h",h);x=state.getFloat("x",x);y=state.getFloat("y",y);crop=state.getBoolean("crop",crop);}
        fillMode=WallpaperBackground.mode(prefs);fillColor=WallpaperBackground.color(prefs);
        if(state!=null&&item.uri.equals(state.getString("uri"))){fillMode=WallpaperBackground.validMode(state.getInt("fillMode",fillMode));fillColor=state.getInt("fillColor",fillColor)|0xff000000;}
        zoom=clamp(zoom,50,300);w=clamp(w,50,200);h=clamp(h,50,200);x=clamp(x,-100,100);y=clamp(y,-100,100);
        getWindow().setStatusBarColor(Color.BLACK);getWindow().setNavigationBarColor(Color.BLACK);
        FrameLayout root=new FrameLayout(this);root.setBackgroundColor(Color.BLACK);
        preview=new SurfaceView(this);root.addView(preview,new FrameLayout.LayoutParams(-1,-1));preview.getHolder().addCallback(this);
        LinearLayout top=new LinearLayout(this);top.setOrientation(LinearLayout.HORIZONTAL);top.setGravity(Gravity.CENTER_VERTICAL);top.setPadding(dp(8),dp(4),dp(8),dp(4));top.setBackgroundColor(0xb9000000);
        Button back=new Button(this);back.setText("取消");back.setOnClickListener(v->finish());top.addView(back);
        TextView title=new TextView(this);title.setText((slot==0?"主畫面":"鎖定畫面")+"｜即時調整");title.setTextSize(18);title.setTextColor(Color.WHITE);title.setGravity(Gravity.CENTER);top.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        root.addView(top,new FrameLayout.LayoutParams(-1,-2,Gravity.TOP));
        LinearLayout bottom=new LinearLayout(this);bottom.setOrientation(LinearLayout.VERTICAL);bottom.setPadding(dp(8),dp(4),dp(8),dp(6));bottom.setBackgroundColor(0xc9000000);
        status=new TextView(this);status.setTextColor(Color.WHITE);status.setTextSize(14);status.setGravity(Gravity.CENTER);bottom.addView(status);
        LinearLayout actions=new LinearLayout(this);actions.setGravity(Gravity.CENTER);bottom.addView(actions);
        rowButton(actions,"精細調整",()->detail.setVisibility(detail.getVisibility()==View.VISIBLE?View.GONE:View.VISIBLE));
        rowButton(actions,"重設",()->{zoom=w=h=100;x=y=0;crop=true;changed();});
        fillButton=new Button(this);fillButton.setAllCaps(false);bottom.addView(fillButton);
        fillButton.setOnClickListener(v->chooseBackground());
        detail=new LinearLayout(this);detail.setOrientation(LinearLayout.VERTICAL);detail.setVisibility(View.GONE);
        cropBox=new CheckBox(this);cropBox.setText("滿版裁切（取消＝拉伸填滿）");cropBox.setTextColor(Color.WHITE);detail.addView(cropBox);
        cropBox.setOnCheckedChangeListener((v,on)->{if(!updating){crop=on;changed();}});
        for(int i=0;i<5;i++){
            final int idx=i;LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);detail.addView(row);
            labels[i]=new TextView(this);labels[i].setTextColor(Color.WHITE);labels[i].setTextSize(13);row.addView(labels[i],new LinearLayout.LayoutParams(dp(126),-2));
            bars[i]=new SeekBar(this);bars[i].setMax(max[i]-min[i]);row.addView(bars[i],new LinearLayout.LayoutParams(0,dp(36),1));
            bars[i].setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
                public void onProgressChanged(SeekBar b,int value,boolean user){if(user&&!updating){set(idx,value+min[idx]);changed();}}
                public void onStartTrackingTouch(SeekBar b){}
                public void onStopTrackingTouch(SeekBar b){}
            });
        }
        ScrollView detailsScroll=new ScrollView(this);detailsScroll.setFillViewport(false);detailsScroll.addView(detail);bottom.addView(detailsScroll,new LinearLayout.LayoutParams(-1,-2));
        LinearLayout confirm=new LinearLayout(this);bottom.addView(confirm);
        save=rowButton(confirm,"只儲存",()->save(false));apply=rowButton(confirm,"儲存並套用",()->save(true));
        root.addView(bottom,new FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM));
        detector=new ScaleGestureDetector(this,new ScaleGestureDetector.SimpleOnScaleGestureListener(){
            @Override public boolean onScaleBegin(ScaleGestureDetector d){drag=false;return true;}
            @Override public boolean onScale(ScaleGestureDetector d){
                float old=zoom;zoom=clamp(zoom*d.getScaleFactor(),50,300);
                float ratio=zoom/old;
                float fx=200f*d.getFocusX()/Math.max(1,preview.getWidth())-100f;
                float fy=200f*d.getFocusY()/Math.max(1,preview.getHeight())-100f;
                x=clamp(fx+(x-fx)*ratio,-100,100);y=clamp(fy+(y-fy)*ratio,-100,100);
                changed();return true;
            }
        });
        detector.setQuickScaleEnabled(false);detector.setStylusScaleEnabled(false);
        preview.setOnTouchListener((view,e)->{
            detector.onTouchEvent(e);
            switch(e.getActionMasked()){
                case MotionEvent.ACTION_DOWN: drag=true;lastX=e.getX();lastY=e.getY();break;
                case MotionEvent.ACTION_POINTER_DOWN:case MotionEvent.ACTION_POINTER_UP:drag=false;break;
                case MotionEvent.ACTION_MOVE:
                    if(e.getPointerCount()==1&&!detector.isInProgress()){
                        if(drag){x=clamp(x+200f*(e.getX()-lastX)/Math.max(1,preview.getWidth()),-100,100);y=clamp(y+200f*(e.getY()-lastY)/Math.max(1,preview.getHeight()),-100,100);changed();}
                        lastX=e.getX();lastY=e.getY();drag=true;
                    }else drag=false;break;
                case MotionEvent.ACTION_UP:case MotionEvent.ACTION_CANCEL:drag=false;break;
            }return true;
        });
        setContentView(root);changed();ready(false);
    }
    private Button rowButton(LinearLayout row,String title,Runnable action){Button b=new Button(this);b.setText(title);b.setAllCaps(false);row.addView(b,new LinearLayout.LayoutParams(0,-2,1));b.setOnClickListener(v->action.run());return b;}
    private void set(int i,float n){switch(i){case 0:zoom=n;break;case 1:w=n;break;case 2:h=n;break;case 3:x=n;break;case 4:y=n;break;}}
    private void chooseBackground(){
        new AlertDialog.Builder(this).setTitle("縮小後的背景填滿").setSingleChoiceItems(WallpaperBackground.NAMES,fillMode,(d,i)->{
            d.dismiss();
            if(i==3){chooseColor();return;}
            fillMode=i;changed();
        }).setNegativeButton("取消",null).show();
    }
    private void chooseColor(){
        LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);panel.setPadding(dp(20),dp(8),dp(20),dp(8));
        TextView tip=new TextView(this);tip.setText("輸入 RGB 色碼，例如 #AAAAAA（灰色）");panel.addView(tip);
        EditText hex=new EditText(this);hex.setSingleLine(true);hex.setText(String.format(java.util.Locale.ROOT,"#%06X",fillColor&0xffffff));panel.addView(hex);
        LinearLayout colors=new LinearLayout(this);panel.addView(colors);
        int[] palette={0xffaaaaaa,0xffc6c3c0,0xff777777,0xffeeeeee,0xff000000};
        for(int value:palette){Button swatch=new Button(this);swatch.setBackgroundTintList(android.content.res.ColorStateList.valueOf(value));swatch.setContentDescription(String.format(java.util.Locale.ROOT,"#%06X",value&0xffffff));colors.addView(swatch,new LinearLayout.LayoutParams(0,dp(42),1));swatch.setOnClickListener(v->hex.setText(String.format(java.util.Locale.ROOT,"#%06X",value&0xffffff)));}
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("自訂背景顏色").setView(panel).setNegativeButton("取消",null).setPositiveButton("確定",null).create();
        dialog.setOnShowListener(v->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(btn->{
            String value=hex.getText().toString().trim();if(!value.matches("#[0-9a-fA-F]{6}")){hex.setError("請輸入 #RRGGBB");return;}
            fillColor=Color.parseColor(value);fillMode=3;dialog.dismiss();changed();
        }));dialog.show();
    }
    private void changed(){
        if(renderer!=null)renderer.previewGeometry(crop,zoom,w,h,x,y,fillMode,fillColor);
        if(fillButton!=null)fillButton.setText("背景填滿："+WallpaperBackground.NAMES[fillMode]);
        updating=true;
        float[] v={zoom,w,h,x,y};
        for(int i=0;i<5;i++){labels[i].setText(titles[i]+" "+Math.round(v[i])+"%");bars[i].setProgress(Math.round(v[i])-min[i]);}
        cropBox.setChecked(crop);updating=false;
        if(ready)status.setText("雙指縮放・單指移動｜"+Math.round(zoom)+"%");
    }
    private void ready(boolean ok){ready=ok;save.setEnabled(ok);apply.setEnabled(ok);status.setText(ok?"雙指縮放・單指移動｜"+Math.round(zoom)+"%":"載入素材中…");}
    private void failure(){release();if(status!=null)status.setText("無法預覽此素材，請返回改選本機檔案");}
    private void start(){
        if(!resumed||holder==null||!holder.getSurface().isValid()||renderer!=null)return;
        ready(false);
        try{
            android.graphics.Rect rect=holder.getSurfaceFrame();
            renderer=new WallpaperVideoRenderer(holder.getSurface(),rect.width(),rect.height(),prefs,()->failure());
            renderer.previewGeometry(crop,zoom,w,h,x,y,fillMode,fillColor);
            if(!"video".equals(item.kind)){
                still=new WallpaperStillSource(this,item,renderer,()->{if(resumed&&renderer!=null)ready(true);},()->failure());
                return;
            }
            MediaPlayer m=new MediaPlayer();player=m;
            m.setDataSource(this,Uri.parse(item.uri));m.setSurface(renderer.inputSurface());m.setLooping(true);m.setVolume(0f,0f);
            m.setOnVideoSizeChangedListener((p,vw,vh)->{if(player==p&&renderer!=null){renderer.videoSize(vw,vh);renderer.redraw();}});
            m.setOnPreparedListener(p->{if(player!=p||!resumed||renderer==null)return;try{renderer.videoSize(p.getVideoWidth(),p.getVideoHeight());p.start();ready(true);}catch(RuntimeException ex){failure();}});
            m.setOnErrorListener((p,what,extra)->{if(player==p)failure();return true;});
            m.prepareAsync();
        }catch(Exception e){failure();}
    }
    private void release(){
        ready=false;if(save!=null){save.setEnabled(false);apply.setEnabled(false);}
        if(still!=null){still.close();still=null;}
        MediaPlayer old=player;player=null;if(old!=null)try{old.release();}catch(RuntimeException ignored){}
        if(renderer!=null){renderer.close();renderer=null;}
    }
    private void save(boolean applyNow){
        if(!ready)return;
        WallpaperMedia.Item current=WallpaperMedia.active(prefs);
        if(current==null||!item.uri.equals(current.uri)){Toast.makeText(this,"素材已變更，請重新開啟編輯器",Toast.LENGTH_LONG).show();return;}
        boolean ok=prefs.edit().putBoolean(VideoWallpaperActivity.CROP,crop).putInt(VideoWallpaperActivity.ZOOM,Math.round(zoom)).putInt(VideoWallpaperActivity.WIDTH,Math.round(w)).putInt(VideoWallpaperActivity.HEIGHT,Math.round(h)).putInt(VideoWallpaperActivity.X,Math.round(x)).putInt(VideoWallpaperActivity.Y,Math.round(y)).putInt(WallpaperBackground.MODE,fillMode).putInt(WallpaperBackground.COLOR,fillColor).commit();
        if(!ok){Toast.makeText(this,"儲存失敗",Toast.LENGTH_SHORT).show();return;}
        setResult(RESULT_OK,new Intent().putExtra("apply",applyNow));finish();
    }
    @Override protected void onResume(){super.onResume();resumed=true;start();}
    @Override protected void onPause(){resumed=false;release();super.onPause();}
    @Override protected void onDestroy(){release();super.onDestroy();}
    @Override protected void onSaveInstanceState(Bundle out){super.onSaveInstanceState(out);if(item!=null){out.putString("uri",item.uri);out.putFloat("z",zoom);out.putFloat("w",w);out.putFloat("h",h);out.putFloat("x",x);out.putFloat("y",y);out.putBoolean("crop",crop);out.putInt("fillMode",fillMode);out.putInt("fillColor",fillColor);}}
    @Override public void surfaceCreated(SurfaceHolder h){holder=h;start();}
    @Override public void surfaceChanged(SurfaceHolder h,int format,int width,int height){holder=h;if(renderer!=null)renderer.resize(width,height);else start();}
    @Override public void surfaceDestroyed(SurfaceHolder h){release();holder=null;}
}
