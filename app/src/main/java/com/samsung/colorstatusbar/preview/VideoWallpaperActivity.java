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
    static final String PREF="local_video_wallpaper", URI="video_uri", NAME="video_name", CROP="fill_crop";
    private static final int PICK=561;
    SharedPreferences prefs;
    TextView selected;
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private void button(LinearLayout root,String title,Runnable action){
        Button b=new Button(this);b.setText(title);b.setAllCaps(false);root.addView(b);
        b.setOnClickListener(v->action.run());
    }
    private void info(LinearLayout root,String text,int size){
        TextView t=new TextView(this);t.setText(text);t.setTextSize(size);t.setPadding(0,dp(8),0,dp(8));root.addView(t);
    }
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        prefs=getSharedPreferences(PREF,MODE_PRIVATE);
        ScrollView scroll=new ScrollView(this);
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setPadding(dp(16),dp(16),dp(16),dp(24));scroll.addView(root);setContentView(scroll);
        button(root,"‹ 返回",()->finish());
        info(root,"影片動態桌布｜V4.31 TEST56",24);
        info(root,"從手機選擇影片，無額外秒數限制。桌布循環播放、預設靜音；離開可見桌布或熄屏時釋放播放器，返回後繼續播放。影片留在原本的位置，不上傳、不複製整部影片。",16);
        selected=new TextView(this);selected.setTextSize(16);root.addView(selected);refresh();
        button(root,"選取手機影片（MP4 等）",()->{
            Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);i.setType("video/*");i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
            try{startActivityForResult(i,PICK);}catch(RuntimeException ex){toast("無法開啟影片選取器");}
        });
        info(root,"畫面比例",18);
        RadioGroup group=new RadioGroup(this);
        RadioButton crop=new RadioButton(this);crop.setId(android.view.View.generateViewId());crop.setText("滿版裁切（保持比例）");group.addView(crop);
        RadioButton stretch=new RadioButton(this);stretch.setId(android.view.View.generateViewId());stretch.setText("拉伸填滿（可能變形）");group.addView(stretch);
        root.addView(group);group.check(prefs.getBoolean(CROP,true)?crop.getId():stretch.getId());
        group.setOnCheckedChangeListener((g,id)->prefs.edit().putBoolean(CROP,id==crop.getId()).apply());
        button(root,"預覽／設定影片桌布",()->{
            if(prefs.getString(URI,"").isEmpty()){toast("請先選擇影片");return;}
            try{
                Intent i=new Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER);
                i.putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT,new ComponentName(this,LocalVideoWallpaperService.class));
                startActivity(i);
            }catch(RuntimeException ex){toast("系統無法開啟動態桌布預覽");}
        });
        info(root,"請在三星系統預覽畫面確認套用位置（建議先測試主畫面）。內外螢幕與鎖定畫面的套用選項由系統決定。若影片無法播放，請選擇本機 H.264 MP4 再試。選擇影片會立即更新已啟用的本服務桌布。",15);
        button(root,"恢復其他桌布（開啟系統桌布選擇器）",()->{
            try{startActivity(new Intent(Intent.ACTION_SET_WALLPAPER));}catch(RuntimeException ex){toast("請從三星設定變更桌布");}
        });
    }
    private void toast(String t){Toast.makeText(this,t,Toast.LENGTH_LONG).show();}
    private void refresh(){selected.setText("目前影片："+prefs.getString(NAME,"尚未選取"));}
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request!=PICK||result!=RESULT_OK||data==null||data.getData()==null)return;
        Uri uri=data.getData();
        try{
            getContentResolver().takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);
            // Verify that the document is accessible before replacing the saved selection.
            try(android.os.ParcelFileDescriptor fd=getContentResolver().openFileDescriptor(uri,"r")){if(fd==null)throw new java.io.IOException("unreadable video");}
        }catch(Exception e){toast("無法永久存取此影片，請改從手機本機檔案選擇");return;}
        String name="已選取影片";
        try(Cursor c=getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){if(c!=null&&c.moveToFirst()&&c.getString(0)!=null)name=c.getString(0);}catch(RuntimeException ignored){}
        String old=prefs.getString(URI,"");
        if(!prefs.edit().putString(URI,uri.toString()).putString(NAME,name).commit()){toast("儲存影片設定失敗");return;}
        if(!old.isEmpty()&&!old.equals(uri.toString()))try{getContentResolver().releasePersistableUriPermission(Uri.parse(old),Intent.FLAG_GRANT_READ_URI_PERMISSION);}catch(RuntimeException ignored){}
        refresh();toast("影片已選取，請按預覽／設定");
    }
}
