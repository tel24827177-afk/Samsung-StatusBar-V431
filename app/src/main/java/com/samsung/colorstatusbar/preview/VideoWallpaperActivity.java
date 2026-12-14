package com.samsung.colorstatusbar.preview;

import android.app.Activity;
import android.app.WallpaperManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.database.Cursor;
import android.widget.*;
import android.app.AlertDialog;
import android.content.res.ColorStateList;
import android.graphics.Color;
import java.util.ArrayList;

public final class VideoWallpaperActivity extends Activity {
    // Retain TEST56 home preference keys for existing installations.
    static final String PREF="local_video_wallpaper", LOCK_PREF="local_video_wallpaper_lock", URI="video_uri", NAME="video_name", CROP="fill_crop", ZOOM="video_zoom", WIDTH="video_width", HEIGHT="video_height", X="video_x", Y="video_y";
    private static final int PICK_HOME=561, PICK_LOCK=562, EDIT_HOME=601, EDIT_LOCK=602;
    private final SeekBar[][] adjustmentBars=new SeekBar[2][];
    private final RadioGroup[] ratioGroups=new RadioGroup[2];
    private final int[][] ratioIds=new int[2][2];
    static final String AUDIO="media_audio", SWIPE="media_swipe", TAP="media_tap", REPEAT_ALL="media_repeat_all", RESTART="media_restart";
    private final TextView[] selected=new TextView[2];
    private final LinearLayout[] libraries=new LinearLayout[2];
    private SharedPreferences ui;
    private int accent;
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private SharedPreferences prefs(int slot){return getSharedPreferences(slot==0?PREF:LOCK_PREF,MODE_PRIVATE);}
    private void button(LinearLayout root,String title,Runnable action){
        Button b=new Button(this);b.setText(title);b.setAllCaps(false);if(accent!=0){b.setBackgroundTintList(ColorStateList.valueOf(accent));b.setTextColor(Color.WHITE);}root.addView(b);b.setOnClickListener(v->action.run());
    }
    private void info(LinearLayout root,String text,int size){
        TextView t=new TextView(this);t.setText(text);t.setTextSize(size);t.setPadding(0,dp(8),0,dp(8));root.addView(t);
    }
    @Override public void onCreate(Bundle state){
        ui=getSharedPreferences("wallpaper_ui",MODE_PRIVATE);
        setTheme(ui.getBoolean("dark",false)?android.R.style.Theme_Material_NoActionBar:android.R.style.Theme_Material_Light_NoActionBar);
        accent=ui.getInt("accent",0);
        super.onCreate(state);
        ScrollView scroll=new ScrollView(this);
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setPadding(dp(16),dp(16),dp(16),dp(24));scroll.addView(root);setContentView(scroll);
        button(root,"‹ 返回",()->finish());
        info(root,"影片動態桌布｜V4.31 TEST61",24);
        info(root,"主畫面與鎖定螢幕各有獨立影片及比例。循環播放、預設靜音；不可見或熄屏時釋放播放器。影片留在手機原本位置，不上傳。",16);
        button(root,"桌布介面設定",()->new AlertDialog.Builder(this).setTitle("介面設定").setItems(new String[]{"淺色模式","深色模式","預設色","海洋藍","紫色","青綠色"},(d,i)->{
            if(i<2)ui.edit().putBoolean("dark",i==1).apply();
            else ui.edit().putInt("accent",new int[]{0,0xff2962b8,0xff7750a3,0xff087e80}[i-2]).apply();
            recreate();
        }).show());
        section(root,0);
        android.view.View divider=new android.view.View(this);divider.setBackgroundColor(0xffbdbdbd);
        LinearLayout.LayoutParams line=new LinearLayout.LayoutParams(-1,dp(1));line.setMargins(0,dp(16),0,dp(16));root.addView(divider,line);
        section(root,1);
        info(root,"請先套用主畫面影片，在三星預覽選「主畫面」；再套用鎖定影片，選「螢幕鎖定」。不要選「主畫面和螢幕鎖定」，否則兩處可能共用同一桌布服務。內外螢幕仍使用同一組用途設定；三星實際套用選項以系統為準。若無法播放，請選擇本機 H.264 MP4。",15);
        button(root,"恢復其他桌布（開啟系統桌布選擇器）",()->{
            try{startActivity(new Intent(Intent.ACTION_SET_WALLPAPER));}catch(RuntimeException ex){toast("請從三星設定變更桌布");}
        });
    }
    private void section(LinearLayout root,int slot){
        final SharedPreferences p=prefs(slot);
        String title=slot==0?"主畫面":"鎖定螢幕";
        info(root,title+"影片桌布",22);
        selected[slot]=new TextView(this);selected[slot].setTextSize(16);root.addView(selected[slot]);refresh(slot);
        LinearLayout types=new LinearLayout(this);types.setOrientation(LinearLayout.HORIZONTAL);root.addView(types);
        mediaButton(types,"影片",()->pick(slot,"video/*"));
        mediaButton(types,"GIF",()->pick(slot,"image/gif"));
        mediaButton(types,"照片",()->pick(slot,"image/*"));
        mediaButton(types,"模板",()->templates(slot));
        info(root,"已加入的項目（點選套用／長按管理）",16);
        libraries[slot]=new LinearLayout(this);libraries[slot].setOrientation(LinearLayout.VERTICAL);root.addView(libraries[slot]);refresh(slot);
        button(root,"即時預覽／手勢調整"+title,()->openEditor(slot));
        toggle(root,p,AUDIO,"影片聲音（預設關閉）",false);
        toggle(root,p,TAP,"雙擊桌布播放／暫停（實驗）",false);
        toggle(root,p,SWIPE,"左右滑動切換素材（實驗）",false);
        toggle(root,p,REPEAT_ALL,"輪流播放全部素材（關閉＝單項循環）",false);
        toggle(root,p,RESTART,"返回桌面時從頭播放",false);
        info(root,"輪播時每部影片播放至結束，照片與 GIF 各顯示 10 秒。手勢是否可用取決於三星桌面及鎖屏。",14);
        info(root,"畫面比例",18);
        RadioGroup group=new RadioGroup(this);
        RadioButton crop=new RadioButton(this);crop.setId(android.view.View.generateViewId());crop.setText("滿版裁切（保持比例）");group.addView(crop);
        RadioButton stretch=new RadioButton(this);stretch.setId(android.view.View.generateViewId());stretch.setText("拉伸填滿（可能變形）");group.addView(stretch);
        root.addView(group);ratioGroups[slot]=group;ratioIds[slot][0]=crop.getId();ratioIds[slot][1]=stretch.getId();group.check(p.getBoolean(CROP,true)?crop.getId():stretch.getId());
        group.setOnCheckedChangeListener((g,id)->p.edit().putBoolean(CROP,id==crop.getId()).apply());
        info(root,"自由調整影片大小與位置",18);
        SeekBar[] bars=new SeekBar[5];adjustmentBars[slot]=bars;
        bars[0]=slider(root,p,ZOOM,"整體縮放",50,300,100,"%");
        bars[1]=slider(root,p,WIDTH,"左右寬度",50,200,100,"%");
        bars[2]=slider(root,p,HEIGHT,"上下高度",50,200,100,"%");
        bars[3]=slider(root,p,X,"水平位置",-100,100,0,"%");
        bars[4]=slider(root,p,Y,"垂直位置",-100,100,0,"%");
        button(root,"重設大小及位置",()->{
            p.edit().putInt(ZOOM,100).putInt(WIDTH,100).putInt(HEIGHT,100).putInt(X,0).putInt(Y,0).apply();
            bars[0].setProgress(50);bars[1].setProgress(50);bars[2].setProgress(50);bars[3].setProgress(100);bars[4].setProgress(100);
        });
        info(root,"進入即時編輯器雙指縮放、單指拖曳。按「背景填滿」選智慧延伸、模糊、原始黑邊或自訂色；主畫面與鎖定畫面分開儲存。",14);
        button(root,"預覽／套用"+title+"桌布",()->openEditor(slot));
    }
    private void openEditor(int slot){
        if(WallpaperMedia.active(prefs(slot))==null){toast("請先選擇素材");return;}
        Intent i=new Intent(this,WallpaperEditorActivity.class);i.putExtra("slot",slot);
        startActivityForResult(i,slot==0?EDIT_HOME:EDIT_LOCK);
    }
    private void applyWallpaper(int slot){
        try{
            Intent i=new Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER);
            i.putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT,new ComponentName(this,slot==0?LocalVideoWallpaperService.class:LockVideoWallpaperService.class));
            toast("請在系統畫面選擇「"+(slot==0?"主畫面":"螢幕鎖定")+"」");
            startActivity(i);
        }catch(RuntimeException ex){toast("系統無法開啟動態桌布預覽");}
    }
    private void refreshAdjustments(int slot){
        SharedPreferences p=prefs(slot);SeekBar[] bars=adjustmentBars[slot];if(bars==null)return;
        int[] values={p.getInt(ZOOM,100)-50,p.getInt(WIDTH,100)-50,p.getInt(HEIGHT,100)-50,p.getInt(X,0)+100,p.getInt(Y,0)+100};
        for(int j=0;j<bars.length;j++)bars[j].setProgress(values[j]);
        ratioGroups[slot].check(ratioIds[slot][p.getBoolean(CROP,true)?0:1]);
    }
    private SeekBar slider(LinearLayout root,SharedPreferences p,String key,String name,int min,int max,int def,String unit){
        TextView label=new TextView(this);label.setTextSize(16);root.addView(label);
        SeekBar bar=new SeekBar(this);bar.setMax(max-min);
        int value=Math.max(min,Math.min(max,p.getInt(key,def)));
        label.setText(name+"："+value+unit);bar.setProgress(value-min);root.addView(bar);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar b,int progress,boolean user){
                label.setText(name+"："+(progress+min)+unit);
                if(user)p.edit().putInt(key,progress+min).apply();
            }
            public void onStartTrackingTouch(SeekBar b){}
            public void onStopTrackingTouch(SeekBar b){}
        });
        return bar;
    }
    private void mediaButton(LinearLayout row,String name,Runnable action){
        Button b=new Button(this);b.setText(name);b.setAllCaps(false);row.addView(b,new LinearLayout.LayoutParams(0,-2,1));b.setOnClickListener(v->action.run());
    }
    private void toggle(LinearLayout root,SharedPreferences p,String key,String label,boolean def){
        Switch s=new Switch(this);s.setText(label);s.setChecked(p.getBoolean(key,def));root.addView(s);
        s.setOnCheckedChangeListener((v,checked)->p.edit().putBoolean(key,checked).apply());
    }
    private void templates(int slot){
        String[] names={"極光漸層","深海藍","紫夜星光","暖色夕陽"};
        new AlertDialog.Builder(this).setTitle("內建靜態配色模板").setItems(names,(d,i)->add(slot,new WallpaperMedia.Item("template:"+i,names[i],"template"))).show();
    }
    private void pick(int slot,String type){
        Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);i.setType(type);i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try{startActivityForResult(i,slot==0?PICK_HOME:PICK_LOCK);}catch(RuntimeException ex){toast("無法開啟影片選取器");}
    }
    private void toast(String t){Toast.makeText(this,t,Toast.LENGTH_LONG).show();}
    private void refresh(int slot){
        SharedPreferences p=prefs(slot);
        selected[slot].setText("目前素材："+p.getString(NAME,"尚未選取"));
        if(libraries[slot]==null)return;
        LinearLayout root=libraries[slot];root.removeAllViews();
        ArrayList<WallpaperMedia.Item> items=WallpaperMedia.items(p);
        if(items.isEmpty()){info(root,"尚未加入素材",14);return;}
        for(int i=0;i<items.size();i++){
            WallpaperMedia.Item item=items.get(i);final int index=i;
            Button b=new Button(this);b.setAllCaps(false);
            b.setText((item.uri.equals(p.getString(URI,""))?"✓ ":"")+(i+1)+". "+item.label()+"｜"+item.name);
            root.addView(b);
            b.setOnClickListener(v->{WallpaperMedia.save(p,items,item);refresh(slot);});
            b.setOnLongClickListener(v->{
                new AlertDialog.Builder(this).setTitle(item.name).setItems(new String[]{"設為目前素材","往前移動","往後移動","移除（不刪除原始檔）"},(d,which)->{
                    ArrayList<WallpaperMedia.Item> list=WallpaperMedia.items(p);
                    int at=WallpaperMedia.index(list,item.uri);if(at<0)return;
                    WallpaperMedia.Item active=WallpaperMedia.active(p);
                    if(which==0)active=item;
                    if(which==1&&at>0)java.util.Collections.swap(list,at,at-1);
                    if(which==2&&at+1<list.size())java.util.Collections.swap(list,at,at+1);
                    if(which==3){list.remove(at);if(active!=null&&active.uri.equals(item.uri))active=list.isEmpty()?null:list.get(Math.min(at,list.size()-1));}
                    WallpaperMedia.save(p,list,active);
                    if(which==3&&!item.uri.startsWith("template:")&&WallpaperMedia.index(WallpaperMedia.items(prefs(1-slot)),item.uri)<0)try{getContentResolver().releasePersistableUriPermission(Uri.parse(item.uri),Intent.FLAG_GRANT_READ_URI_PERMISSION);}catch(RuntimeException ignored){}
                    refresh(slot);
                }).show();return true;
            });
        }
    }
    private void add(int slot,WallpaperMedia.Item item){
        SharedPreferences p=prefs(slot);ArrayList<WallpaperMedia.Item> list=WallpaperMedia.items(p);
        if(WallpaperMedia.index(list,item.uri)<0){if(list.size()>=50){toast("每組最多 50 個素材");return;}list.add(item);}
        WallpaperMedia.save(p,list,item);refresh(slot);toast("素材已加入，請預覽／套用");
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request==EDIT_HOME||request==EDIT_LOCK){
            if(result==RESULT_OK){int slot=request==EDIT_HOME?0:1;refreshAdjustments(slot);if(data!=null&&data.getBooleanExtra("apply",false))applyWallpaper(slot);}
            return;
        }
        if((request!=PICK_HOME&&request!=PICK_LOCK)||result!=RESULT_OK||data==null||data.getData()==null)return;
        int slot=request==PICK_HOME?0:1;
        SharedPreferences p=prefs(slot);
        Uri uri=data.getData();
        try{
            getContentResolver().takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);
            try(android.os.ParcelFileDescriptor fd=getContentResolver().openFileDescriptor(uri,"r")){if(fd==null)throw new java.io.IOException("unreadable video");}
        }catch(Exception e){toast("無法永久存取此影片，請改從手機本機檔案選擇");return;}
        String name="已選取影片";
        try(Cursor c=getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){if(c!=null&&c.moveToFirst()&&c.getString(0)!=null)name=c.getString(0);}catch(RuntimeException ignored){}
        String mime=getContentResolver().getType(uri);
        String lower=name.toLowerCase(java.util.Locale.ROOT);
        String kind=(lower.endsWith(".gif")||"image/gif".equals(mime))?"gif":((mime!=null&&mime.startsWith("image/"))||lower.matches(".*\\.(jpg|jpeg|png|webp|heic|heif|bmp)$")?"image":"video");
        add(slot,new WallpaperMedia.Item(uri.toString(),name,kind));
    }
}
