package com.samsung.colorstatusbar.preview;

import android.app.AlertDialog;
import android.content.*;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.widget.*;
import java.io.*;
import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicBoolean;

/** Local assets only; no overlay, service, navigation or status-bar preference changes. */
public final class GlassThemeActivity extends com.samsung.colorstatusbar.SettingsThemeActivity {
    private final AtomicBoolean busy=new AtomicBoolean();
    private final String[] icons={"phone","camera","gallery","messages","contacts","settings","clock","calendar","folder","browser","flashlight","apps"};
    private final String[] names={"電話","相機","相簿","訊息","聯絡人","設定","時鐘","日曆","我的檔案","瀏覽器","手電筒","應用程式"};
    private LinearLayout root;
    private RadioGroup ratio, format;
    private ImageView preview;
    private int dp(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private void info(String s,int size){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setPadding(0,dp(8),0,dp(8));root.addView(t);}
    private void button(String s,Runnable r){Button b=new Button(this);b.setAllCaps(false);b.setText(s);root.addView(b);b.setOnClickListener(v->r.run());}
    private RadioGroup options(String a,String b,int id1,int id2){RadioGroup g=new RadioGroup(this);g.setOrientation(RadioGroup.HORIZONTAL);for(int i=0;i<2;i++){RadioButton r=new RadioButton(this);r.setId(i==0?id1:id2);r.setText(i==0?a:b);g.addView(r);}g.check(id1);root.addView(g);return g;}
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        ScrollView scroll=new ScrollView(this);root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setPadding(dp(16),dp(12),dp(16),dp(24));scroll.addView(root);setContentView(scroll);
        button("‹ 返回",()->finish());
        info("七彩玻璃煙火主題｜TEST141",24);
        info("第一階段：原創煙火靜態／動態桌布、12 款七彩玻璃圖示。主題素材與原有狀態列、三鍵導覽及七彩邊框分離；不會自動套用或改寫任何原有設定。",15);
        info("桌布素材比例",18);
        ratio=options("外螢幕長版","內螢幕寬版",101,102);
        if(getResources().getConfiguration().screenWidthDp>=600)ratio.check(102);
        preview=new ImageView(this);preview.setScaleType(ImageView.ScaleType.FIT_CENTER);root.addView(preview,new LinearLayout.LayoutParams(-1,dp(300)));
        ratio.setOnCheckedChangeListener((g,id)->preview());preview();
        format=options("動態煙火（MP4）","靜態煙火（JPG）",201,202);
        button("加入主畫面桌布素材",()->importMedia(false));
        button("加入鎖定螢幕桌布素材",()->importMedia(true));
        info("加入素材不會更換目前桌布。請進入影片動態桌布，選取新增素材，使用原有即時預覽及三星套用流程。內外螢幕比例為兩種素材選擇，不是新增獨立桌布服務。",14);
        button("開啟原有影片動態桌布設定",()->startActivity(new Intent(this,VideoWallpaperActivity.class)));
        info("七彩玻璃圖示｜12 款",20);
        LinearLayout row=null;
        for(int i=0;i<icons.length;i++){
            if(i%3==0){row=new LinearLayout(this);row.setOrientation(LinearLayout.HORIZONTAL);root.addView(row);}
            LinearLayout tile=new LinearLayout(this);tile.setOrientation(LinearLayout.VERTICAL);tile.setGravity(android.view.Gravity.CENTER);
            ImageView image=new ImageView(this);image.setScaleType(ImageView.ScaleType.FIT_CENTER);
            try(InputStream in=getAssets().open("glass_theme/"+icons[i]+".png")){image.setImageBitmap(BitmapFactory.decodeStream(in));}catch(IOException ignored){}
            tile.addView(image,new LinearLayout.LayoutParams(-1,dp(80)));
            TextView label=new TextView(this);label.setText(names[i]);label.setGravity(android.view.Gravity.CENTER);tile.addView(label);
            row.addView(tile,new LinearLayout.LayoutParams(0,dp(110),1));
        }
        button("匯出全部透明 PNG 圖示至三星相簿",()->exportIcons());
        info("圖示匯出後可在 Theme Park 的圖示編輯功能個別選用（若該版本支援）。尚未製作 Galaxy Themes 官方整套主題包；鎖屏時鐘、AOD、系統撥號及設定背景目前不會被修改。",14);
        styleSettings(root);
    }
    private String ratioName(){return ratio.getCheckedRadioButtonId()==102?"inner":"cover";}
    private void preview(){try(InputStream in=getAssets().open("glass_theme/"+ratioName()+".jpg")){preview.setImageBitmap(BitmapFactory.decodeStream(in));}catch(IOException ex){toast("預覽素材讀取失敗");}}
    private void toast(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
    private static void copy(InputStream in,OutputStream out)throws IOException{byte[] buf=new byte[65536];int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);}
    private void importMedia(boolean lock){
        final String ratioValue=ratioName();
        final boolean video=format.getCheckedRadioButtonId()==201;
        final String ext=video?".mp4":".jpg";
        final String fileName=ratioValue+ext;
        final String title="七彩玻璃煙火・"+(ratioValue.equals("inner")?"內屏寬版":"外屏長版")+(video?" 動態":" 靜態");
        final SharedPreferences p=getSharedPreferences(lock?VideoWallpaperActivity.LOCK_PREF:VideoWallpaperActivity.PREF,MODE_PRIVATE);
        if(!busy.compareAndSet(false,true)){toast("素材處理中");return;}
        final File dir=new File(getFilesDir(),"glass_theme");
        final File target=new File(dir,fileName);
        final String uri=Uri.fromFile(target).toString();
        if(WallpaperMedia.index(WallpaperMedia.items(p),uri)<0 && WallpaperMedia.items(p).size()>=50){busy.set(false);toast("每組最多 50 個素材");return;}
        new Thread(()->{
            try{
                if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("mkdir");
                File temp=File.createTempFile("glass_",".tmp",dir);
                try{
                    try(InputStream in=getAssets().open("glass_theme/"+fileName);OutputStream out=new FileOutputStream(temp)){copy(in,out);}
                    if(temp.length()==0||!temp.renameTo(target))throw new IOException("copy");
                }finally{temp.delete();}
                runOnUiThread(()->{
                    try{
                        ArrayList<WallpaperMedia.Item> list=WallpaperMedia.items(p);
                        if(WallpaperMedia.index(list,uri)<0){
                            if(list.size()>=50){toast("每組最多 50 個素材");return;}
                            list.add(new WallpaperMedia.Item(uri,title,video?"video":"image"));
                            WallpaperMedia.save(p,list,WallpaperMedia.active(p));
                        }
                        toast("素材已加入："+title+"。目前桌布不變。");
                    }finally{busy.set(false);}
                });
            }catch(Exception ex){busy.set(false);runOnUiThread(()->toast("無法加入主題素材"));}
        },"GlassThemeImport").start();
    }
    private void exportIcons(){
        if(android.os.Build.VERSION.SDK_INT<29){toast("圖示相簿匯出需要 Android 10 以上");return;}
        if(!busy.compareAndSet(false,true)){toast("素材處理中");return;}
        new Thread(()->{
            int saved=0;
            for(int i=0;i<icons.length;i++){
                Uri uri=null;
                try{
                    ContentValues values=new ContentValues();values.put(MediaStore.Images.Media.DISPLAY_NAME,"七彩玻璃_"+icons[i]+".png");values.put(MediaStore.Images.Media.MIME_TYPE,"image/png");values.put(MediaStore.Images.Media.RELATIVE_PATH,"Pictures/七彩玻璃主題");values.put(MediaStore.Images.Media.IS_PENDING,1);
                    uri=getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,values);
                    if(uri==null)throw new IOException("insert");
                    try(InputStream in=getAssets().open("glass_theme/"+icons[i]+".png");OutputStream out=getContentResolver().openOutputStream(uri)){if(out==null)throw new IOException("output");copy(in,out);}
                    ContentValues done=new ContentValues();done.put(MediaStore.Images.Media.IS_PENDING,0);getContentResolver().update(uri,done,null,null);saved++;
                }catch(Exception ex){if(uri!=null)try{getContentResolver().delete(uri,null,null);}catch(Exception ignored){}}
            }
            final int count=saved;busy.set(false);runOnUiThread(()->toast("已匯出 "+count+"／12 張圖示至相簿「七彩玻璃主題」"));
        },"GlassThemeExport").start();
    }
}
