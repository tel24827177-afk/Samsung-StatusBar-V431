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
    private final String[] extraIcons={"line","chatgpt","chrome","gmail","maps","youtube","calculator","playstore","bank","translate","wifi","notes"};
    private final String[] extraNames={"LINE","ChatGPT","Chrome","Gmail","地圖","YouTube","計算機","Play 商店","網路銀行","翻譯","Wi-Fi","備忘錄"};
    private final ArrayList<String> expansionKeys=new ArrayList<>(), expansionNames=new ArrayList<>();
    private static final String PARK="com.samsung.android.themedesigner", THEMES="com.samsung.android.themestore", GOOD="com.samsung.android.goodlock";
    private LinearLayout root, iconGrid;
    private RadioGroup iconStyle;
    private RadioGroup ratio, format;
    private ImageView preview;
    private int dp(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private void info(String s,int size){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setPadding(0,dp(8),0,dp(8));root.addView(t);}
    private void button(String s,Runnable r){Button b=new Button(this);b.setAllCaps(false);b.setText(s);root.addView(b);b.setOnClickListener(v->r.run());}
    private RadioGroup options(String a,String b,int id1,int id2){RadioGroup g=new RadioGroup(this);g.setOrientation(RadioGroup.HORIZONTAL);for(int i=0;i<2;i++){RadioButton r=new RadioButton(this);r.setId(i==0?id1:id2);r.setText(i==0?a:b);g.addView(r);}g.check(id1);root.addView(g);return g;}
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        loadExpansion();
        ScrollView scroll=new ScrollView(this);root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setPadding(dp(16),dp(12),dp(16),dp(24));scroll.addView(root);setContentView(scroll);
        button("‹ 返回",()->finish());
        info("七彩玻璃煙火主題｜TEST146",24);
        info("雙風格版：原版玻璃與立體水晶各 126 款，沿用相同的實機配對。原有煙火桌布不變。主題素材與原有狀態列、三鍵導覽及七彩邊框分離；不會自動套用或改寫任何原有設定。",15);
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
        info("七彩玻璃／水晶圖示包・三星主題",20);
        info("目前整組套用風格："+(defaultCrystal()?"立體水晶":"原版玻璃")+"。兩種風格均可預覽及匯出；整組切換請覆蓋安裝對應風格的 TEST146，再於主題公園重新建立圖示主題。",14);
        button("套用目前 APK 整組圖示（開啟主題公園）",()->new AlertDialog.Builder(this).setTitle("套用整組圖示").setMessage("主題公園 → 圖示 → 建立新項目 → 圖示包 → 選擇本三星狀態列 APK／七彩水晶圖示 → 儲存 → 套用。已配對的 APP 可整組套用；其他 APP 可手動選圖。").setPositiveButton("開啟主題公園",(d,w)->openPark()).setNegativeButton("取消",null).show());
        button("恢復原廠圖示",()->new AlertDialog.Builder(this).setTitle("只恢復原廠圖示").setMessage("在主題公園選預設圖示，或 Galaxy Themes → 我的項目 → 圖示 → 預設 → 套用。此入口不清除桌布或七彩三鍵設定。").setPositiveButton("主題公園",(d,w)->openPark()).setNeutralButton("Galaxy Themes",(d,w)->openThemes()).setNegativeButton("取消",null).show());
        button("恢復三星原廠完整主題",()->new AlertDialog.Builder(this).setTitle("恢復完整原廠主題？").setMessage("Galaxy Themes → 我的項目 → 主題 → 預設 → 套用。可能更換桌布、鎖屏、時鐘和系統顏色；不由本程式清除七彩三鍵資料。").setPositiveButton("開啟 Galaxy Themes",(d,w)->openThemes()).setNegativeButton("取消",null).show());
        button("複製尚未配對的 APP 清單（選用）",()->new AlertDialog.Builder(this).setTitle("取得圖示配對資料").setMessage("只在本機讀取可啟動 APP 的名稱及元件名稱，將未配對清單複製到剪貼簿。不會自動上傳，也不讀取 APP 內容。你可選擇貼上清單，以便補齊自動配對。").setPositiveButton("複製",(d,w)->copyUnmatched()).setNegativeButton("取消",null).show());
        info("三星桌面九宮格（應用程式列表）",18);
        info("這是 One UI Home 的系統按鈕，不是一般 APP。已備有水晶九宮格 PNG；若主題公園的圖示編輯清單提供 Apps／應用程式列表，才可直接指定。無此選項時保留原廠按鈕，不以懸浮層覆蓋。",14);
        button("匯出七彩九宮格圖示",()->exportIcons(new String[]{"apps"},iconStyle==null?defaultCrystal():crystalStyle()));
        info("七彩玻璃圖示｜兩種風格",20);
        iconStyle=options("原版玻璃 "+(24+expansionKeys.size())+"款","立體水晶 "+(24+expansionKeys.size())+"款",301,302);
        iconStyle.check(defaultCrystal()?302:301);
        iconGrid=new LinearLayout(this);iconGrid.setOrientation(LinearLayout.VERTICAL);root.addView(iconGrid);
        iconStyle.setOnCheckedChangeListener((g,id)->renderIcons());
        renderIcons();
        info("點選任一圖示可單獨匯出，或匯出目前整組。水晶版獨立相簿，不覆蓋原版。",14);
        button("匯出目前整組透明 PNG 至三星相簿",()->exportIcons(currentKeys(),crystalStyle()));
        info("圖示包已整合至本 APK；整組套用需 Theme Park 辨識，尚未配對的 APP 可用匯出的 PNG 個別設定。尚未製作 Galaxy Themes 官方整套主題包；鎖屏時鐘、AOD、系統撥號及設定背景目前不會被修改。",14);
        styleSettings(root);
    }
    private void loadExpansion(){
        try(InputStream in=getAssets().open("glass_theme/expansion.json");ByteArrayOutputStream out=new ByteArrayOutputStream()){
            copy(in,out);org.json.JSONArray arr=new org.json.JSONArray(out.toString("UTF-8"));
            for(int i=0;i<arr.length();i++){org.json.JSONObject row=arr.getJSONObject(i);expansionKeys.add(row.getString("key"));expansionNames.add(row.getString("label"));}
        }catch(Exception ex){toast("擴充圖示清單讀取失敗");}
    }
    private boolean launchPkg(String pkg){
        try{Intent i=getPackageManager().getLaunchIntentForPackage(pkg);if(i!=null){startActivity(i);return true;}}catch(Exception ignored){}
        return false;
    }
    private void openPark(){if(!launchPkg(PARK)&&!launchPkg(GOOD))toast("請從 Galaxy Store 開啟或安裝 Good Lock／Theme Park");}
    private void openThemes(){if(!launchPkg(THEMES))toast("請長按三星主畫面空白處 → 主題 → 選單 → 我的項目");}
    private void copyUnmatched(){
        try{
            java.util.HashSet<String> mapped=new java.util.HashSet<>();
            try(InputStream in=getAssets().open("appfilter.xml")){
                org.xmlpull.v1.XmlPullParser parser=android.util.Xml.newPullParser();parser.setInput(in,"UTF-8");
                for(int e=parser.getEventType();e!=org.xmlpull.v1.XmlPullParser.END_DOCUMENT;e=parser.next())
                    if(e==org.xmlpull.v1.XmlPullParser.START_TAG&&"item".equals(parser.getName()))mapped.add(parser.getAttributeValue(null,"component"));
            }
            Intent i=new Intent(Intent.ACTION_MAIN);i.addCategory(Intent.CATEGORY_LAUNCHER);
            java.util.TreeSet<String> rows=new java.util.TreeSet<>();
            for(android.content.pm.ResolveInfo ri:getPackageManager().queryIntentActivities(i,0)){
                if(ri.activityInfo==null)continue;
                String component="ComponentInfo{"+ri.activityInfo.packageName+"/"+ri.activityInfo.name+"}";
                if(!mapped.contains(component))rows.add(ri.loadLabel(getPackageManager())+" | "+component);
            }
            StringBuilder result=new StringBuilder();
            for(String row:rows)result.append(row).append('\n');
            ClipboardManager clipboard=(ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
            if(clipboard!=null){clipboard.setPrimaryClip(ClipData.newPlainText("未配對 APP",result.toString()));toast("已複製 "+rows.size()+" 個未配對 APP");}
        }catch(Exception ex){toast("無法讀取圖示配對清單");}
    }
    private boolean defaultCrystal(){
        try(InputStream in=getAssets().open("icon_style.txt");ByteArrayOutputStream out=new ByteArrayOutputStream()){copy(in,out);return !"glass".equals(out.toString("UTF-8").trim());}catch(IOException e){return true;}
    }
    private boolean crystalStyle(){return iconStyle.getCheckedRadioButtonId()==302;}
    private String[] currentKeys(){
        String[] all=new String[icons.length+extraIcons.length+expansionKeys.size()];
        System.arraycopy(icons,0,all,0,icons.length);
        System.arraycopy(extraIcons,0,all,icons.length,extraIcons.length);for(int i=0;i<expansionKeys.size();i++)all[icons.length+extraIcons.length+i]=expansionKeys.get(i);return all;
    }
    private String iconName(int i){return i<names.length?names[i]:i<names.length+extraNames.length?extraNames[i-names.length]:expansionNames.get(i-names.length-extraNames.length);}
    private String iconAsset(String key,boolean crystal){return "glass_theme/"+(crystal?"crystal/":"")+key+".png";}
    private void renderIcons(){
        iconGrid.removeAllViews();
        final boolean crystal=crystalStyle();
        String[] keys=currentKeys();
        int columns=getResources().getConfiguration().screenWidthDp>=600?4:3;
        LinearLayout row=null;
        for(int i=0;i<keys.length;i++){
            if(i%columns==0){row=new LinearLayout(this);row.setOrientation(LinearLayout.HORIZONTAL);iconGrid.addView(row);}
            final String key=keys[i], label=iconName(i);
            LinearLayout tile=new LinearLayout(this);tile.setOrientation(LinearLayout.VERTICAL);tile.setGravity(android.view.Gravity.CENTER);
            ImageView image=new ImageView(this);image.setScaleType(ImageView.ScaleType.FIT_CENTER);
            try(InputStream in=getAssets().open(iconAsset(key,crystal))){BitmapFactory.Options opts=new BitmapFactory.Options();opts.inSampleSize=2;image.setImageBitmap(BitmapFactory.decodeStream(in,null,opts));}catch(IOException ignored){}
            tile.addView(image,new LinearLayout.LayoutParams(-1,dp(80)));
            TextView title=new TextView(this);title.setText(label);title.setGravity(android.view.Gravity.CENTER);tile.addView(title);
            row.addView(tile,new LinearLayout.LayoutParams(0,dp(110),1));
            tile.setContentDescription(label+"，點選匯出圖示");
            tile.setOnClickListener(v->new AlertDialog.Builder(this).setTitle(label+"｜透明 PNG").setMessage("匯出這款圖示到三星相簿？").setPositiveButton("匯出",(dialog,which)->exportIcons(new String[]{key},crystal)).setNegativeButton("取消",null).show());
        }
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
    private void exportIcons(final String[] keys,final boolean crystal){
        if(android.os.Build.VERSION.SDK_INT<29){toast("圖示相簿匯出需要 Android 10 以上");return;}
        if(!busy.compareAndSet(false,true)){toast("素材處理中");return;}
        new Thread(()->{
            int saved=0;
            for(String key:keys){
                Uri uri=null;
                try{
                    ContentValues values=new ContentValues();values.put(MediaStore.Images.Media.DISPLAY_NAME,(crystal?"七彩水晶_":"七彩玻璃_")+key+".png");values.put(MediaStore.Images.Media.MIME_TYPE,"image/png");values.put(MediaStore.Images.Media.RELATIVE_PATH,crystal?"Pictures/七彩水晶主題":"Pictures/七彩玻璃主題");values.put(MediaStore.Images.Media.IS_PENDING,1);
                    uri=getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,values);
                    if(uri==null)throw new IOException("insert");
                    try(InputStream in=getAssets().open(iconAsset(key,crystal));OutputStream out=getContentResolver().openOutputStream(uri)){if(out==null)throw new IOException("output");copy(in,out);}
                    ContentValues done=new ContentValues();done.put(MediaStore.Images.Media.IS_PENDING,0);getContentResolver().update(uri,done,null,null);saved++;
                }catch(Exception ex){if(uri!=null)try{getContentResolver().delete(uri,null,null);}catch(Exception ignored){}}
            }
            final int count=saved;busy.set(false);runOnUiThread(()->toast("已匯出 "+count+"／"+keys.length+" 張圖示至相簿「"+(crystal?"七彩水晶主題":"七彩玻璃主題")+"」"));
        },"GlassThemeExport").start();
    }
}
