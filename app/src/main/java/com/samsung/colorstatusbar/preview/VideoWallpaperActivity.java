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

public final class VideoWallpaperActivity extends Activity {
    // Retain TEST56 home preference keys for existing installations.
    static final String PREF="local_video_wallpaper", LOCK_PREF="local_video_wallpaper_lock", URI="video_uri", NAME="video_name", CROP="fill_crop";
    private static final int PICK_HOME=561, PICK_LOCK=562;
    private final TextView[] selected=new TextView[2];
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private SharedPreferences prefs(int slot){return getSharedPreferences(slot==0?PREF:LOCK_PREF,MODE_PRIVATE);}
    private void button(LinearLayout root,String title,Runnable action){
        Button b=new Button(this);b.setText(title);b.setAllCaps(false);root.addView(b);b.setOnClickListener(v->action.run());
    }
    private void info(LinearLayout root,String text,int size){
        TextView t=new TextView(this);t.setText(text);t.setTextSize(size);t.setPadding(0,dp(8),0,dp(8));root.addView(t);
    }
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        ScrollView scroll=new ScrollView(this);
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setPadding(dp(16),dp(16),dp(16),dp(24));scroll.addView(root);setContentView(scroll);
        button(root,"‹ 返回",()->finish());
        info(root,"影片動態桌布｜V4.31 TEST57",24);
        info(root,"主畫面與鎖定螢幕各有獨立影片及比例。循環播放、預設靜音；不可見或熄屏時釋放播放器。影片留在手機原本位置，不上傳。",16);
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
        button(root,"選取"+title+"影片（MP4 等）",()->pick(slot));
        info(root,"畫面比例",18);
        RadioGroup group=new RadioGroup(this);
        RadioButton crop=new RadioButton(this);crop.setId(android.view.View.generateViewId());crop.setText("滿版裁切（保持比例）");group.addView(crop);
        RadioButton stretch=new RadioButton(this);stretch.setId(android.view.View.generateViewId());stretch.setText("拉伸填滿（可能變形）");group.addView(stretch);
        root.addView(group);group.check(p.getBoolean(CROP,true)?crop.getId():stretch.getId());
        group.setOnCheckedChangeListener((g,id)->p.edit().putBoolean(CROP,id==crop.getId()).apply());
        button(root,"預覽／套用"+title+"影片",()->{
            if(p.getString(URI,"").isEmpty()){toast("請先選擇"+title+"影片");return;}
            try{
                Intent i=new Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER);
                i.putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT,new ComponentName(this,slot==0?LocalVideoWallpaperService.class:LockVideoWallpaperService.class));
                toast("請在系統畫面選擇「"+(slot==0?"主畫面":"螢幕鎖定")+"」");
                startActivity(i);
            }catch(RuntimeException ex){toast("系統無法開啟動態桌布預覽");}
        });
    }
    private void pick(int slot){
        Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);i.setType("video/*");i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try{startActivityForResult(i,slot==0?PICK_HOME:PICK_LOCK);}catch(RuntimeException ex){toast("無法開啟影片選取器");}
    }
    private void toast(String t){Toast.makeText(this,t,Toast.LENGTH_LONG).show();}
    private void refresh(int slot){selected[slot].setText("目前影片："+prefs(slot).getString(NAME,"尚未選取"));}
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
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
        String old=p.getString(URI,"");
        if(!p.edit().putString(URI,uri.toString()).putString(NAME,name).commit()){toast("儲存影片設定失敗");return;}
        // SAF grants are shared by the app, not by wallpaper slots.
        if(!old.isEmpty()&&!old.equals(uri.toString())&&!old.equals(prefs(1-slot).getString(URI,"")))try{getContentResolver().releasePersistableUriPermission(Uri.parse(old),Intent.FLAG_GRANT_READ_URI_PERMISSION);}catch(RuntimeException ignored){}
        refresh(slot);toast("影片已選取，請按對應的預覽／套用");
    }
}
