package com.samsung.colorstatusbar.preview;

import android.app.AlertDialog;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.content.pm.*;
import java.util.*;
import java.util.zip.*;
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
    private CheckBox originalArtwork;
    private static final int EXPORT_BOTH=1471;
    private final Map<String,ComponentName> originalComponents=new HashMap<>();
    private final Map<Boolean,Bitmap> plates=new HashMap<>();
    private final Map<String,String> artworkStatus=new java.util.concurrent.ConcurrentHashMap<>();
    private RadioGroup ratio, format;
    private ImageView preview;
    private int dp(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private void info(String s,int size){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setPadding(0,dp(8),0,dp(8));root.addView(t);}
    private void button(String s,Runnable r){Button b=new Button(this);b.setAllCaps(false);b.setText(s);root.addView(b);b.setOnClickListener(v->r.run());}
    private RadioGroup options(String a,String b,int id1,int id2){RadioGroup g=new RadioGroup(this);g.setOrientation(RadioGroup.HORIZONTAL);for(int i=0;i<2;i++){RadioButton r=new RadioButton(this);r.setId(i==0?id1:id2);r.setText(i==0?a:b);g.addView(r);}g.check(id1);root.addView(g);return g;}
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        loadExpansion();
        loadOriginalComponents();
        ScrollView scroll=new ScrollView(this);root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setPadding(dp(16),dp(12),dp(16),dp(24));scroll.addView(root);setContentView(scroll);
        button("‹ 返回",()->finish());
        info("七彩玻璃煙火主題｜TEST151",24);
        info("原圖案資源匯入版：原版玻璃與立體水晶各 127 款。可在本機讀取已安裝 APP 圖示並合成兩種玻璃外框。原有煙火桌布不變。主題素材與原有狀態列、三鍵導覽及七彩邊框分離；不會自動套用或改寫任何原有設定。",15);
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
        info("正式桌面資源狀態："+bundledReport()+"。下方預覽與匯出使用手機原始圖案。尚未取得的圖案列為待補，不以匯出成功等同桌面套用成功。",14);
        button("套用目前 APK 整組圖示（開啟主題公園）",()->new AlertDialog.Builder(this).setTitle("套用整組圖示").setMessage("主題公園 → 圖示 → 建立新項目 → 圖示包 → 選擇本三星狀態列 APK／七彩水晶圖示 → 儲存 → 套用。已配對的 APP 可整組套用；其他 APP 可手動選圖。").setPositiveButton("開啟主題公園",(d,w)->openPark()).setNegativeButton("取消",null).show());
        button("恢復原廠圖示",()->new AlertDialog.Builder(this).setTitle("只恢復原廠圖示").setMessage("在主題公園選預設圖示，或 Galaxy Themes → 我的項目 → 圖示 → 預設 → 套用。此入口不清除桌布或七彩三鍵設定。").setPositiveButton("主題公園",(d,w)->openPark()).setNeutralButton("Galaxy Themes",(d,w)->openThemes()).setNegativeButton("取消",null).show());
        button("恢復三星原廠完整主題",()->new AlertDialog.Builder(this).setTitle("恢復完整原廠主題？").setMessage("Galaxy Themes → 我的項目 → 主題 → 預設 → 套用。可能更換桌布、鎖屏、時鐘和系統顏色；不由本程式清除七彩三鍵資料。").setPositiveButton("開啟 Galaxy Themes",(d,w)->openThemes()).setNegativeButton("取消",null).show());
        button("複製尚未配對的 APP 清單（選用）",()->new AlertDialog.Builder(this).setTitle("取得圖示配對資料").setMessage("只在本機讀取可啟動 APP 的名稱及元件名稱，將未配對清單複製到剪貼簿。不會自動上傳，也不讀取 APP 內容。你可選擇貼上清單，以便補齊自動配對。").setPositiveButton("複製",(d,w)->copyUnmatched()).setNegativeButton("取消",null).show());
        info("鎖屏原廠手電筒與相機",18);
        info("免解鎖方式：請先將三星鎖屏左下角改回「動作 → 閃光燈」，不要選應用程式七彩手電筒。下列功能只替換可辨識的原廠圖示外觀，原廠負責開關，不攔截滑動。若系統未公開快捷鍵節點，保留白色原廠圖示。",14);
        SharedPreferences torchPrefs=getSharedPreferences(NativeTorchIconService.PREFS,MODE_PRIVATE);
        Switch nativeIcon=new Switch(this);nativeIcon.setText("顯示鎖屏原廠閃光燈的七彩圖示");nativeIcon.setChecked(torchPrefs.getBoolean("enabled",false));root.addView(nativeIcon);
        nativeIcon.setOnCheckedChangeListener((b,on)->torchPrefs.edit().putBoolean("enabled",on).apply());
        RadioGroup torchStyle=options("原版玻璃","立體水晶",15101,15102);
        torchStyle.check(torchPrefs.getBoolean("crystal",true)?15102:15101);
        torchStyle.setOnCheckedChangeListener((g,id)->torchPrefs.edit().putBoolean("crystal",id==15102).apply());
        button("開啟鎖屏手電筒圖示無障礙服務",()->startActivity(new Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        button("內外螢幕圖示微調",()->torchCalibration(torchPrefs));
        button("查看鎖屏圖示診斷",()->new AlertDialog.Builder(this).setTitle("原廠閃光燈圖示診斷").setMessage(torchPrefs.getString("status","尚未測試；請啟用七彩鎖屏手電筒圖示服務並鎖屏")).setPositiveButton("確定",null).show());
        button("測試一般 APP 手電筒（可能需解鎖）",()->startActivity(new Intent(this,TorchShortcutActivity.class)));
        button("匯出目前風格的手電筒與相機",()->exportIcons(new String[]{"flashlight","camera"},iconStyle==null?defaultCrystal():crystalStyle()));
        info("三星桌面九宮格（應用程式列表）",18);
        info("這是 One UI Home 的系統按鈕，不是一般 APP。已備有水晶九宮格 PNG；若主題公園的圖示編輯清單提供 Apps／應用程式列表，才可直接指定。無此選項時保留原廠按鈕，不以懸浮層覆蓋。",14);
        button("匯出七彩九宮格圖示",()->exportIcons(new String[]{"apps"},iconStyle==null?defaultCrystal():crystalStyle()));
        info("七彩玻璃圖示｜兩種風格",20);
        iconStyle=options("原版玻璃 "+(24+expansionKeys.size())+"款","立體水晶 "+(24+expansionKeys.size())+"款",301,302);
        iconStyle.check(defaultCrystal()?302:301);
        originalArtwork=new CheckBox(this);originalArtwork.setText("使用手機原始 APP 圖案（本機合成）");originalArtwork.setChecked(true);root.addView(originalArtwork);
        info("已找到 "+originalComponents.size()+" 種圖示的實際 APP 元件。若圖示沒有可分離的前景，保留原始完整圖案；無對應 APP 時保留既有素材。資料不會自動上傳。",14);
        originalArtwork.setOnCheckedChangeListener((b,on)->renderIcons());
        button("複製原始圖案診斷結果",()->copyArtworkReport());
        button("匯出兩種風格原圖案 ZIP（供整組圖示包編譯）",()->{
            if(busy.get()){toast("素材處理中");return;}
            Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);i.setType("application/zip");i.putExtra(Intent.EXTRA_TITLE,"Rainbow-TEST151-original-icons.zip");startActivityForResult(i,EXPORT_BOTH);
        });
        iconGrid=new LinearLayout(this);iconGrid.setOrientation(LinearLayout.VERTICAL);root.addView(iconGrid);
        iconStyle.setOnCheckedChangeListener((g,id)->renderIcons());
        renderIcons();
        info("點選任一圖示可單獨匯出，或匯出目前整組。水晶版獨立相簿，不覆蓋原版。",14);
        button("匯出目前整組透明 PNG 至三星相簿",()->exportIcons(currentKeys(),crystalStyle()));
        info("圖示包已整合至本 APK；整組套用需 Theme Park 辨識，尚未配對的 APP 可用匯出的 PNG 個別設定。尚未製作 Galaxy Themes 官方整套主題包；鎖屏時鐘、AOD、系統撥號及設定背景目前不會被修改。",14);
        styleSettings(root);
    }
    private void torchCalibration(SharedPreferences p){
        LinearLayout layout=new LinearLayout(this);layout.setOrientation(LinearLayout.VERTICAL);layout.setPadding(dp(16),dp(8),dp(16),dp(8));
        boolean inner=getResources().getConfiguration().screenWidthDp>=600;
        String prefix=inner?"in_":"out_";
        String[] keys={"scale","x","y"};String[] labels={"大小 %","左右 dp","上下 dp"};int[] mins={80,-24,-24},maxs={150,24,24},defs={100,0,0};
        for(int i=0;i<keys.length;i++){
            final int j=i;TextView label=new TextView(this);int v=p.getInt(prefix+keys[i],defs[i]);label.setText(labels[i]+"："+v);layout.addView(label);
            SeekBar bar=new SeekBar(this);bar.setMax(maxs[i]-mins[i]);bar.setProgress(v-mins[i]);layout.addView(bar);
            bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
                public void onProgressChanged(SeekBar s,int progress,boolean fromUser){int value=progress+mins[j];label.setText(labels[j]+"："+value);if(fromUser)p.edit().putInt(prefix+keys[j],value).apply();}
                public void onStartTrackingTouch(SeekBar s){}
                public void onStopTrackingTouch(SeekBar s){}
            });
        }
        new AlertDialog.Builder(this).setTitle((inner?"內":"外")+"螢幕手電筒圖示微調").setView(layout).setNeutralButton("恢復預設",(d,w)->{SharedPreferences.Editor e=p.edit();for(String k:keys)e.remove(prefix+k);e.apply();}).setPositiveButton("完成",null).show();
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
    private void openTorchSettings(){
        try{startActivity(new Intent().setComponent(new ComponentName("tw.rainbow.torch","tw.rainbow.torch.OverlaySettingsActivity")));}
        catch(Exception ex){toast("未找到原有七彩手電筒設定；請保留三星原廠手電筒快捷鍵。");}
    }
    private String bundledReport(){
        try(InputStream in=getAssets().open("artwork_build_status.txt");ByteArrayOutputStream out=new ByteArrayOutputStream()){copy(in,out);return out.toString("UTF-8").trim();}catch(Exception e){return "未匯入實機 PNG，保留舊版桌面圖示";}
    }
    private void copyArtworkReport(){
        StringBuilder b=new StringBuilder("TEST151 原圖案診斷\n");
        for(String key:currentKeys())b.append(key).append(" | ").append(artworkStatus.getOrDefault(key,"尚未檢查")).append('\n');
        ClipboardManager cm=(ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
        if(cm!=null){cm.setPrimaryClip(ClipData.newPlainText("圖案診斷",b.toString()));toast("已複製診斷，未上傳");}
    }
    private void loadOriginalComponents(){
        try{
            Map<String,String> mapping=new LinkedHashMap<>();
            try(InputStream in=getAssets().open("appfilter.xml")){
                org.xmlpull.v1.XmlPullParser p=android.util.Xml.newPullParser();p.setInput(in,"UTF-8");
                for(int e=p.getEventType();e!=org.xmlpull.v1.XmlPullParser.END_DOCUMENT;e=p.next()){
                    if(e!=org.xmlpull.v1.XmlPullParser.START_TAG||!"item".equals(p.getName()))continue;
                    String component=p.getAttributeValue(null,"component"),drawable=p.getAttributeValue(null,"drawable");
                    if(component==null||drawable==null||!component.startsWith("ComponentInfo{")||!component.endsWith("}"))continue;
                    String key=drawable.substring(drawable.indexOf('_')+1);
                    mapping.put(component.substring(14,component.length()-1),key);
                }
            }
            Intent i=new Intent(Intent.ACTION_MAIN);i.addCategory(Intent.CATEGORY_LAUNCHER);
            List<ResolveInfo> installed=getPackageManager().queryIntentActivities(i,0);
            Map<String,ComponentName> actual=new HashMap<>();
            for(ResolveInfo ri:installed){if(ri.activityInfo==null)continue;ComponentName cn=new ComponentName(ri.activityInfo.packageName,ri.activityInfo.name);actual.put(cn.getPackageName()+"/"+cn.getClassName(),cn);}
            for(Map.Entry<String,String> entry:mapping.entrySet()){
                ComponentName cn=actual.get(entry.getKey());
                if(cn!=null&&!originalComponents.containsKey(entry.getValue()))originalComponents.put(entry.getValue(),cn);
            }
            // Package fallback only when every known component for that package maps to one key.
            Map<String,Set<String>> packageKeys=new HashMap<>();
            for(Map.Entry<String,String> e:mapping.entrySet()){
                String pkg=e.getKey().split("/",2)[0];
                packageKeys.computeIfAbsent(pkg,x->new HashSet<>()).add(e.getValue());
            }
            for(ComponentName cn:actual.values()){
                Set<String> ks=packageKeys.get(cn.getPackageName());
                if(ks!=null&&ks.size()==1){String key=ks.iterator().next();if(!originalComponents.containsKey(key))originalComponents.put(key,cn);}
            }
        }catch(Exception ex){originalComponents.clear();}
    }
    private Drawable readOriginal(ComponentName cn){
        PackageManager pm=getPackageManager();
        Drawable d=null;
        try{ActivityInfo ai=pm.getActivityInfo(cn,0);int id=ai.getIconResource();if(id!=0)d=pm.getDrawable(ai.packageName,id,ai.applicationInfo);}catch(Exception ignored){}
        if(d==null)try{d=pm.getActivityIcon(cn);}catch(Exception ignored){}
        if(d==null)try{d=pm.getActivityInfo(cn,0).loadIcon(pm);}catch(Exception ignored){}
        if(d==null)try{d=pm.getApplicationIcon(cn.getPackageName());}catch(Exception ignored){}
        if(d==null)try{d=pm.getApplicationInfo(cn.getPackageName(),0).loadIcon(pm);}catch(Exception ignored){}
        return d;
    }
    private Bitmap drawArtwork(Drawable d,boolean foreground){
        Bitmap b=Bitmap.createBitmap(256,256,Bitmap.Config.ARGB_8888);
        Canvas c=new Canvas(b);
        // Adaptive foreground extends beyond its nominal 72dp mask. Inspect the visible center.
        if(foreground)d.setBounds(-64,-64,320,320);else d.setBounds(0,0,256,256);
        d.draw(c);return b;
    }
    private Rect alphaBounds(Bitmap b){
        int minX=b.getWidth(),minY=b.getHeight(),maxX=-1,maxY=-1;
        int[] pixels=new int[b.getWidth()*b.getHeight()];b.getPixels(pixels,0,b.getWidth(),0,0,b.getWidth(),b.getHeight());
        for(int y=0;y<b.getHeight();y++)for(int x=0;x<b.getWidth();x++)if((pixels[y*b.getWidth()+x]>>>24)>24){minX=Math.min(minX,x);minY=Math.min(minY,y);maxX=Math.max(maxX,x);maxY=Math.max(maxY,y);}
        return maxX<0?new Rect():new Rect(minX,minY,maxX+1,maxY+1);
    }
    private boolean usableForeground(Bitmap b,Rect bounds){
        if(bounds.isEmpty())return false;
        int count=0,total=0;
        for(int y=0;y<256;y+=4)for(int x=0;x<256;x+=4){
            if((x-128)*(x-128)+(y-128)*(y-128)>126*126)continue;
            total++;if((b.getPixel(x,y)>>>24)>32)count++;
        }
        return count>total*.025&&count<total*.82&&bounds.width()<250&&bounds.height()<250;
    }
    private Bitmap localIcon(String key,boolean crystal,boolean useOriginal,int size){
        ComponentName cn=originalComponents.get(key);
        boolean fixed=key.equals("apps")||key.equals("flashlight")||key.equals("wifi")||key.equals("bank");
        if(useOriginal&&!fixed&&cn!=null){
            Bitmap art=null,b=null;
            try{
                Drawable raw=readOriginal(cn);
                if(raw==null)throw new IOException("no drawable");
                boolean separated=false;
                Rect bounds;
                if(raw instanceof AdaptiveIconDrawable&&((AdaptiveIconDrawable)raw).getForeground()!=null){
                    art=drawArtwork(((AdaptiveIconDrawable)raw).getForeground(),true);
                    bounds=alphaBounds(art);
                    separated=usableForeground(art,bounds);
                    if(!separated){art.recycle();art=null;}
                }
                if(art==null)art=drawArtwork(raw,false);
                bounds=alphaBounds(art);
                if(bounds.isEmpty())throw new IOException("empty artwork");
                Bitmap plate;
                synchronized(plates){
                    plate=plates.get(crystal);
                    if(plate==null){try(InputStream in=getAssets().open("icon_plates/"+(crystal?"crystal":"glass")+".png")){plate=BitmapFactory.decodeStream(in);}if(plate!=null)plates.put(crystal,plate);}
                }
                if(plate==null)throw new IOException("plate");
                b=Bitmap.createBitmap(size,size,Bitmap.Config.ARGB_8888);
                Canvas canvas=new Canvas(b);canvas.scale(size/384f,size/384f);
                Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
                canvas.drawBitmap(plate,null,new Rect(0,0,384,384),paint);
                float scale=(separated?214f:190f)/Math.max(bounds.width(),bounds.height());
                float w=bounds.width()*scale,h=bounds.height()*scale;
                RectF dest=new RectF(192-w/2,192-h/2,192+w/2,192+h/2);
                canvas.drawBitmap(art,bounds,dest,paint);
                artworkStatus.put(key,separated?"foreground":"full_icon");
                return b;
            }catch(Exception ex){if(b!=null)b.recycle();artworkStatus.put(key,"fallback_read_error");}
            finally{if(art!=null)art.recycle();}
        }else artworkStatus.put(key,fixed?"system_design":useOriginal?"fallback_no_component":"stock_preview");
        try(InputStream in=getAssets().open(iconAsset(key,crystal))){
            BitmapFactory.Options opts=new BitmapFactory.Options();opts.inSampleSize=size<=192?2:1;
            return BitmapFactory.decodeStream(in,null,opts);
        }catch(IOException ignored){artworkStatus.put(key,"missing");return null;}
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request!=EXPORT_BOTH||result!=RESULT_OK||data==null||data.getData()==null)return;
        final Uri uri=data.getData();
        if(!busy.compareAndSet(false,true)){toast("素材處理中");return;}
        final String[] keys=currentKeys();
        new Thread(()->{
            try(OutputStream stream=getContentResolver().openOutputStream(uri,"w")){
                if(stream==null)throw new IOException("output");
                try(ZipOutputStream zip=new ZipOutputStream(stream)){
                    for(boolean crystal:new boolean[]{false,true}){
                        for(String key:keys){
                            Bitmap b=localIcon(key,crystal,true,384);
                            if(b==null)throw new IOException(key);
                            try{zip.putNextEntry(new ZipEntry((crystal?"crystal/":"glass/")+key+".png"));if(!b.compress(Bitmap.CompressFormat.PNG,100,zip))throw new IOException(key);zip.closeEntry();}finally{b.recycle();}
                        }
                    }
                    org.json.JSONObject report=new org.json.JSONObject();
                    report.put("schema",1);report.put("count",keys.length);
                    org.json.JSONObject statuses=new org.json.JSONObject();
                    for(String key:keys)statuses.put(key,artworkStatus.getOrDefault(key,"missing"));
                    report.put("artwork",statuses);
                    zip.putNextEntry(new ZipEntry("artwork_report.json"));
                    zip.write(report.toString(2).getBytes("UTF-8"));zip.closeEntry();
                }
                runOnUiThread(()->toast("已匯出兩種風格 "+(keys.length*2)+" 張 PNG 及診斷；未自動上傳。"));
            }catch(Exception ex){runOnUiThread(()->toast("ZIP 匯出失敗，請重試"));}
            finally{busy.set(false);}
        },"OriginalIconZip").start();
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
            image.setImageBitmap(localIcon(key,crystal,originalArtwork!=null&&originalArtwork.isChecked(),192));
            tile.addView(image,new LinearLayout.LayoutParams(-1,dp(80)));
            TextView title=new TextView(this);title.setText(label+(originalArtwork!=null&&originalArtwork.isChecked()&&artworkStatus.getOrDefault(key,"").startsWith("fallback")?"（待修）":""));title.setGravity(android.view.Gravity.CENTER);tile.addView(title);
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
        final boolean useOriginal=originalArtwork!=null&&originalArtwork.isChecked();
        new Thread(()->{
            int saved=0;
            for(String key:keys){
                Uri uri=null;
                try{
                    ContentValues values=new ContentValues();values.put(MediaStore.Images.Media.DISPLAY_NAME,(crystal?"七彩水晶_":"七彩玻璃_")+key+".png");values.put(MediaStore.Images.Media.MIME_TYPE,"image/png");values.put(MediaStore.Images.Media.RELATIVE_PATH,crystal?"Pictures/七彩水晶主題":"Pictures/七彩玻璃主題");values.put(MediaStore.Images.Media.IS_PENDING,1);
                    uri=getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,values);
                    if(uri==null)throw new IOException("insert");
                    Bitmap b=localIcon(key,crystal,useOriginal,384);if(b==null)throw new IOException(key);
                    try(OutputStream out=getContentResolver().openOutputStream(uri)){if(out==null||!b.compress(Bitmap.CompressFormat.PNG,100,out))throw new IOException("output");}finally{b.recycle();}
                    ContentValues done=new ContentValues();done.put(MediaStore.Images.Media.IS_PENDING,0);getContentResolver().update(uri,done,null,null);saved++;
                }catch(Exception ex){if(uri!=null)try{getContentResolver().delete(uri,null,null);}catch(Exception ignored){}}
            }
            final int count=saved;busy.set(false);runOnUiThread(()->toast("已匯出 "+count+"／"+keys.length+" 張圖示至相簿「"+(crystal?"七彩水晶主題":"七彩玻璃主題")+"」"));
        },"GlassThemeExport").start();
    }
}
