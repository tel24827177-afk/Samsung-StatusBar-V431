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

public final class VideoWallpaperActivity extends com.samsung.colorstatusbar.SettingsThemeActivity {
    // Retain TEST56 home preference keys for existing installations.
    static final String PREF="local_video_wallpaper", LOCK_PREF="local_video_wallpaper_lock", URI="video_uri", NAME="video_name", CROP="fill_crop", ZOOM="video_zoom", WIDTH="video_width", HEIGHT="video_height", X="video_x", Y="video_y";
    private static final int PICK_HOME=561, PICK_LOCK=562, EDIT_HOME=601, EDIT_LOCK=602;
    static final String AUDIO="media_audio", SWIPE="media_swipe", TAP="media_tap", REPEAT_ALL="media_repeat_all", RESTART="media_restart";
    private static final String SAMSUNG_GALLERY="com.sec.android.gallery3d";
    private static final java.util.concurrent.atomic.AtomicBoolean COPYING=new java.util.concurrent.atomic.AtomicBoolean(false);
    private final TextView[] selected=new TextView[2];
    private final LinearLayout[] libraries=new LinearLayout[2];
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private SharedPreferences prefs(int slot){return getSharedPreferences(slot==0?PREF:LOCK_PREF,MODE_PRIVATE);}
    private void button(LinearLayout root,String title,Runnable action){
        Button b=new Button(this);b.setText(title);b.setAllCaps(false);styleSettings(b);root.addView(b);b.setOnClickListener(v->action.run());
    }
    private void info(LinearLayout root,String text,int size){
        TextView t=new TextView(this);t.setText(text);t.setTextSize(size);t.setPadding(0,dp(8),0,dp(8));root.addView(t);
    }
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        ScrollView scroll=new ScrollView(this);
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setPadding(dp(16),dp(16),dp(16),dp(24));scroll.addView(root);setContentView(scroll);
        button(root,"‹ 返回",()->finish());
        info(root,"影片動態桌布｜V4.31 TEST103",24);
        info(root,"主畫面與鎖定螢幕各有獨立影片及比例。循環播放、預設靜音；不可見或熄屏時釋放播放器。素材保存在手機，不上傳；三星相簿若不提供長期讀取權限，會儲存本機副本。",16);
        button(root,"Pinterest 素材下載（影片／照片／GIF）",()->startActivity(new Intent(this,PinterestDownloadActivity.class)));
        section(root,0);
        android.view.View divider=new android.view.View(this);divider.setBackgroundColor(0xffbdbdbd);
        LinearLayout.LayoutParams line=new LinearLayout.LayoutParams(-1,dp(1));line.setMargins(0,dp(16),0,dp(16));root.addView(divider,line);
        section(root,1);
        info(root,"請先套用主畫面影片，在三星預覽選「主畫面」；再套用鎖定影片，選「螢幕鎖定」。不要選「主畫面和螢幕鎖定」，否則兩處可能共用同一桌布服務。內外螢幕仍使用同一組用途設定；三星實際套用選項以系統為準。若無法播放，請選擇本機 H.264 MP4。",15);
        button(root,"恢復其他桌布（開啟系統桌布選擇器）",()->{
            try{startActivity(new Intent(Intent.ACTION_SET_WALLPAPER));}catch(RuntimeException ex){toast("請從三星設定變更桌布");}
        });
        styleSettings(root);
    }
    private void section(LinearLayout root,int slot){
        final SharedPreferences p=prefs(slot);
        String title=slot==0?"主畫面":"鎖定螢幕";
        info(root,title+"影片桌布",22);
        selected[slot]=new TextView(this);selected[slot].setTextSize(16);root.addView(selected[slot]);refresh(slot);
        LinearLayout types=new LinearLayout(this);types.setOrientation(LinearLayout.HORIZONTAL);root.addView(types);
        mediaButton(types,"相簿",()->pick(slot));
        mediaButton(types,"模板",()->templates(slot));
        info(root,"已加入的項目（點選套用／長按管理）",16);
        libraries[slot]=new LinearLayout(this);libraries[slot].setOrientation(LinearLayout.VERTICAL);root.addView(libraries[slot]);refresh(slot);
        button(root,"即時預覽／調整／套用"+title,()->openEditor(slot));
        info(root,"大小、位置、比例及背景填滿統一在即時預覽內調整。按「精細調整」可使用五個拉桿。",14);
        toggle(root,p,AUDIO,"影片聲音（預設關閉）",false);
        toggle(root,p,TAP,"雙擊桌布播放／暫停（實驗）",false);
        toggle(root,p,SWIPE,"左右滑動切換素材（實驗）",false);
        toggle(root,p,REPEAT_ALL,"輪流播放全部素材（關閉＝單項循環）",false);
        toggle(root,p,RESTART,"返回桌面時從頭播放",false);
        info(root,"輪播時每部影片播放至結束，照片與 GIF 各顯示 10 秒。手勢是否可用取決於三星桌面及鎖屏。",14);
    }
    @Override protected void onResume(){super.onResume();for(int i=0;i<2;i++)if(selected[i]!=null)refresh(i);}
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
    private boolean launchSamsungGallery(int slot,String type){
        String[] actions={Intent.ACTION_GET_CONTENT,Intent.ACTION_PICK};
        for(String action:actions){
            Intent i=new Intent(action);
            i.setPackage(SAMSUNG_GALLERY);
            i.setType(type);
            if(Intent.ACTION_GET_CONTENT.equals(action))i.addCategory(Intent.CATEGORY_OPENABLE);
            if("*/*".equals(type))i.putExtra(Intent.EXTRA_MIME_TYPES,new String[]{"image/*","video/*"});
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            try{startActivityForResult(i,slot==0?PICK_HOME:PICK_LOCK);return true;}
            catch(RuntimeException ignored){}
        }
        return false;
    }
    private void pick(int slot){
        if(COPYING.get()){toast("正在儲存素材，請稍候");return;}
        // Target Samsung Gallery explicitly; never launch Android/Google Photo Picker.
        if(launchSamsungGallery(slot,"*/*"))return;
        new AlertDialog.Builder(this).setTitle("三星相簿")
            .setMessage("此版本的三星相簿可能不支援混合選取，請選擇素材類型。")
            .setPositiveButton("照片／GIF",(d,w)->{if(!launchSamsungGallery(slot,"image/*"))toast("無法開啟三星相簿");})
            .setNeutralButton("影片",(d,w)->{if(!launchSamsungGallery(slot,"video/*"))toast("無法開啟三星相簿");})
            .setNegativeButton("取消",null).show();
    }
    private java.io.File privateMediaDir(){return new java.io.File(getFilesDir(),"wallpaper_album");}
    private void releaseRemovedMedia(String value){
        if(value.startsWith("template:"))return;
        Uri u=Uri.parse(value);
        if("file".equals(u.getScheme())){
            try{
                java.io.File file=new java.io.File(u.getPath()).getCanonicalFile();
                if(privateMediaDir().getCanonicalFile().equals(file.getParentFile()))file.delete();
            }catch(Exception ignored){}
        }else try{getContentResolver().releasePersistableUriPermission(u,Intent.FLAG_GRANT_READ_URI_PERMISSION);}catch(RuntimeException ignored){}
    }
    private void copyAlbumMedia(int slot,Uri source,String name,String kind){
        if(!COPYING.compareAndSet(false,true)){toast("正在儲存素材，請稍候");return;}
        toast("正在儲存相簿素材的本機副本");
        final android.content.Context app=getApplicationContext();
        new Thread(()->{
            java.io.File output=null;
            try{
                java.io.File dir=new java.io.File(app.getFilesDir(),"wallpaper_album");
                if(!dir.isDirectory()&&!dir.mkdirs())throw new java.io.IOException("mkdir failed");
                output=java.io.File.createTempFile("album_",".media",dir);
                try(java.io.InputStream in=app.getContentResolver().openInputStream(source);
                    java.io.FileOutputStream out=new java.io.FileOutputStream(output)){
                    if(in==null)throw new java.io.IOException("missing source");
                    byte[] buffer=new byte[65536];int count;
                    while((count=in.read(buffer))!=-1)out.write(buffer,0,count);
                }
                if(output.length()==0)throw new java.io.IOException("empty file");
                final java.io.File saved=output;
                runOnUiThread(()->{
                    try{
                        SharedPreferences p=prefs(slot);
                        if(WallpaperMedia.items(p).size()>=50){saved.delete();toast("每組最多 50 個素材");return;}
                        add(slot,new WallpaperMedia.Item(Uri.fromFile(saved).toString(),name,kind));
                    }finally{COPYING.set(false);}
                });
            }catch(Exception ex){
                if(output!=null)output.delete();
                COPYING.set(false);
                runOnUiThread(()->toast("無法儲存相簿素材，請確認檔案可讀取且手機空間足夠"));
            }
        },"WallpaperAlbumImport").start();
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
            root.addView(b);styleSettings(b);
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
                    if(which==3&&WallpaperMedia.index(WallpaperMedia.items(prefs(1-slot)),item.uri)<0)releaseRemovedMedia(item.uri);
                    refresh(slot);
                }).show();return true;
            });
        }
    }
    private void add(int slot,WallpaperMedia.Item item){
        SharedPreferences p=prefs(slot);ArrayList<WallpaperMedia.Item> list=WallpaperMedia.items(p);
        if(WallpaperMedia.index(list,item.uri)<0){if(list.size()>=50){toast("每組最多 50 個素材");return;}list.add(item);}
        WallpaperMedia.save(p,list,item);refresh(slot);toast("素材已加入，請開啟即時預覽／調整／套用");
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request==EDIT_HOME||request==EDIT_LOCK){
            if(result==RESULT_OK&&data!=null&&data.getBooleanExtra("apply",false)){applyWallpaper(request==EDIT_HOME?0:1);}
            return;
        }
        if((request!=PICK_HOME&&request!=PICK_LOCK)||result!=RESULT_OK||data==null||data.getData()==null)return;
        int slot=request==PICK_HOME?0:1;
        Uri uri=data.getData();
        if(!"content".equals(uri.getScheme())){toast("無法讀取相簿來源");return;}
        String name="已選取素材";
        try(Cursor c=getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){if(c!=null&&c.moveToFirst()&&c.getString(0)!=null)name=c.getString(0);}catch(RuntimeException ignored){}
        String mime=getContentResolver().getType(uri);
        String lower=name.toLowerCase(java.util.Locale.ROOT);
        String kind=(lower.endsWith(".gif")||"image/gif".equals(mime))?"gif":
            ((mime!=null&&mime.startsWith("image/"))||lower.matches(".*\\.(jpg|jpeg|png|webp|heic|heif|bmp)$"))?"image":
            ((mime!=null&&mime.startsWith("video/"))||lower.matches(".*\\.(mp4|m4v|mov|webm|3gp|mkv|avi)$"))?"video":null;
        if(kind==null){toast("請選擇影片、GIF 或照片");return;}
        if(WallpaperMedia.index(WallpaperMedia.items(prefs(slot)),uri.toString())<0&&WallpaperMedia.items(prefs(slot)).size()>=50){toast("每組最多 50 個素材");return;}
        try{
            getContentResolver().takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);
            try(android.os.ParcelFileDescriptor fd=getContentResolver().openFileDescriptor(uri,"r")){if(fd==null)throw new java.io.IOException("unreadable media");}
        }catch(Exception e){
            copyAlbumMedia(slot,uri,name,kind);
            return;
        }
        add(slot,new WallpaperMedia.Item(uri.toString(),name,kind));
    }
}
