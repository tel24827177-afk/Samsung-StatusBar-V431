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
    private TextView smartCount, packStatus;
    private String lastPackStamp="";
    private final java.util.concurrent.ExecutorService thumbnails=java.util.concurrent.Executors.newSingleThreadExecutor();
    private final java.util.concurrent.ExecutorService summaries=java.util.concurrent.Executors.newSingleThreadExecutor();
    private volatile int renderGeneration, previewGeneration, scanGeneration;
    private volatile boolean destroyed;
    private boolean gridDirty=true;
    private android.view.ViewTreeObserver.OnGlobalLayoutListener gridVisibilityListener;
    private static final String SMART_PREF="smart_icon_exports_v1";
    private RadioGroup iconStyle;
    private CheckBox originalArtwork;
    private static final int EXPORT_BOTH=1471;
    private static final String[] STYLES={"glass","crystal","luxe","aurora","diamond","neon","pearl"};
    private static final String[] TITLES={"原版玻璃","立體水晶","七彩水晶玻璃","七彩極光漸層","七彩鑽石琉璃","七彩霓虹能量","七彩珍珠幻彩"};
    private String selectedStyle(){int i=iconStyle==null?1:iconStyle.getCheckedRadioButtonId()-301;return STYLES[Math.max(0,Math.min(6,i))];}
    private String styleTitle(String style){for(int i=0;i<STYLES.length;i++)if(STYLES[i].equals(style))return TITLES[i];return TITLES[1];}
    private void applySelected(){String style=selectedStyle();boolean original=originalArtwork!=null&&originalArtwork.isChecked();String modeTitle=styleTitle(style)+(original?"・手機原圖":"・內建圖案");String pkg="tw.rainbow.iconpack."+style+(original?"":"stock"); boolean installed;try{getPackageManager().getApplicationInfo(pkg,0);installed=true;}catch(Exception e){installed=false;}new AlertDialog.Builder(this).setTitle("套用 "+modeTitle).setMessage((installed?"已安裝獨立圖示包。":"尚未偵測到此獨立圖示包，請先安裝對應 APK。")+"\n主題公園 → 圖示 → 建立新項目 → 圖示包 → 選擇「"+modeTitle+"」→ 儲存 → 套用。此按鈕只開啟主題公園，不會直接改寫系統主題。\n若找不到圖示包，可使用單張 PNG 匯出手動指定。 ").setPositiveButton("開啟主題公園",(d,w)->openPark()).setNegativeButton("取消",null).show();}
    private final Map<String,ComponentName> originalComponents=new java.util.concurrent.ConcurrentHashMap<>();
    private final Map<String,Bitmap> plates=new HashMap<>();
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
        info("七彩玻璃煙火主題｜TEST167",24);
        info("精簡資源版：七種風格各 127 款，完整圖案優先讀取獨立圖示包。可在本機讀取已安裝 APP 圖示並合成不同外框。原有煙火桌布不變。主題素材與原有狀態列、三鍵導覽及七彩邊框分離；不會自動套用或改寫任何原有設定。",15);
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
        info("正式桌面資源狀態："+bundledReport()+"。打勾選手機原圖包，不打勾選內建圖案包；主題公園須手動儲存並套用。尚未取得的圖案列為待補，不以匯出成功等同桌面套用成功。",14);
        button("套用目前選擇的整組圖示（開啟主題公園）",()->applySelected());
        button("恢復原廠圖示",()->new AlertDialog.Builder(this).setTitle("只恢復原廠圖示").setMessage("在主題公園選預設圖示，或 Galaxy Themes → 我的項目 → 圖示 → 預設 → 套用。此入口不清除桌布或七彩三鍵設定。").setPositiveButton("主題公園",(d,w)->openPark()).setNeutralButton("Galaxy Themes",(d,w)->openThemes()).setNegativeButton("取消",null).show());
        button("恢復三星原廠完整主題",()->new AlertDialog.Builder(this).setTitle("恢復完整原廠主題？").setMessage("Galaxy Themes → 我的項目 → 主題 → 預設 → 套用。可能更換桌布、鎖屏、時鐘和系統顏色；不由本程式清除七彩三鍵資料。").setPositiveButton("開啟 Galaxy Themes",(d,w)->openThemes()).setNegativeButton("取消",null).show());
        button("複製尚未配對的 APP 清單（選用）",()->new AlertDialog.Builder(this).setTitle("取得圖示配對資料").setMessage("只在本機讀取可啟動 APP 的名稱及元件名稱，將未配對清單複製到剪貼簿。不會自動上傳，也不讀取 APP 內容。你可選擇貼上清單，以便補齊自動配對。").setPositiveButton("複製",(d,w)->copyUnmatched()).setNegativeButton("取消",null).show());
        info("智慧圖示管理｜新安裝 APP",20);
        smartCount=new TextView(this);smartCount.setTextSize(14);root.addView(smartCount);
        button("智慧掃描／搜尋 APP・七種風格",()->openSmartManager());
        info("每次回到此頁自動掃描可啟動的 APP；新 APP 可直接產生七彩 PNG，不用重編圖示包。主題公園仍需手動指定單張圖示。新 APP 使用手機原始圖案，不會憑空產生不存在的內建設計。",14);
        info("三星桌面九宮格（應用程式列表）",18);
        info("這是 One UI Home 的系統按鈕，不是一般 APP。已備有水晶九宮格 PNG；若主題公園的圖示編輯清單提供 Apps／應用程式列表，才可直接指定。無此選項時保留原廠按鈕，不以懸浮層覆蓋。",14);
        button("匯出七彩九宮格圖示",()->exportIcons(new String[]{"apps"},selectedStyle()));
        info("七彩主題圖示｜七種風格",20);
        iconStyle=new RadioGroup(this);iconStyle.setOrientation(RadioGroup.VERTICAL);
        for(int i=0;i<STYLES.length;i++){RadioButton r=new RadioButton(this);r.setId(301+i);r.setText(TITLES[i]+" 127款");iconStyle.addView(r);}
        root.addView(iconStyle);int savedStyle=getPreferences(MODE_PRIVATE).getInt("icon_style",302);iconStyle.check(savedStyle>=301&&savedStyle<=307?savedStyle:302);
        originalArtwork=new CheckBox(this);originalArtwork.setText("使用手機原始 APP 圖案（本機合成）");originalArtwork.setChecked(getPreferences(MODE_PRIVATE).getBoolean("original_artwork",true));root.addView(originalArtwork);
        info("已找到 "+originalComponents.size()+" 種圖示的實際 APP 元件。若圖示沒有可分離的前景，保留原始完整圖案；無對應 APP 時保留既有素材。資料不會自動上傳。",14);
        originalArtwork.setOnCheckedChangeListener((b,on)->{getPreferences(MODE_PRIVATE).edit().putBoolean("original_artwork",on).apply();renderIcons();});
        button("複製原始圖案診斷結果",()->copyArtworkReport());
        button("匯出兩種風格原圖案 ZIP（供整組圖示包編譯）",()->{
            if(busy.get()){toast("素材處理中");return;}
            Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);i.setType("application/zip");i.putExtra(Intent.EXTRA_TITLE,"Rainbow-TEST167-original-icons.zip");startActivityForResult(i,EXPORT_BOTH);
        });
        packStatus=new TextView(this);packStatus.setTextSize(14);root.addView(packStatus);
        button("重新讀取已安裝圖示包",()->{originalComponents.clear();loadOriginalComponents();renderIcons();});
        iconGrid=new LinearLayout(this);iconGrid.setOrientation(LinearLayout.VERTICAL);root.addView(iconGrid);
        iconStyle.setOnCheckedChangeListener((g,id)->{getPreferences(MODE_PRIVATE).edit().putInt("icon_style",id).apply();renderIcons();});
        gridVisibilityListener=()->{if(gridDirty&&iconGrid.isShown())renderIcons();};
        iconGrid.getViewTreeObserver().addOnGlobalLayoutListener(gridVisibilityListener);
        info("點選任一圖示可單獨匯出，或匯出目前整組。各風格獨立相簿，不覆蓋其他風格。",14);
        button("匯出目前整組透明 PNG 至三星相簿",()->exportIcons(currentKeys(),selectedStyle()));
        info("整組套用請安裝對應的獨立風格圖示包，需 Theme Park 辨識，尚未配對的 APP 可用匯出的 PNG 個別設定。尚未製作 Galaxy Themes 官方整套主題包；鎖屏時鐘、AOD、系統撥號及設定背景目前不會被修改。",14);
        styleSettings(root);
    }
    private static final class SmartApp {
        final ComponentName component;
        final String label;
        final boolean mapped;
        SmartApp(ComponentName c,String l,boolean m){component=c;label=l;mapped=m;}
        String id(){return component.flattenToString();}
    }
    private ArrayList<SmartApp> scanSmartApps(){
        ArrayList<SmartApp> rows=new ArrayList<>();
        Set<String> exact=new HashSet<>();
        try(InputStream in=getAssets().open("appfilter.xml")){
            org.xmlpull.v1.XmlPullParser p=android.util.Xml.newPullParser();p.setInput(in,"UTF-8");
            for(int e=p.getEventType();e!=org.xmlpull.v1.XmlPullParser.END_DOCUMENT;e=p.next())
                if(e==org.xmlpull.v1.XmlPullParser.START_TAG&&"item".equals(p.getName())){
                    String c=p.getAttributeValue(null,"component");
                    if(c!=null&&c.startsWith("ComponentInfo{")&&c.endsWith("}"))exact.add(c.substring(14,c.length()-1));
                }
        }catch(Exception e){throw new IllegalStateException("mapping",e);}
        Intent i=new Intent(Intent.ACTION_MAIN);i.addCategory(Intent.CATEGORY_LAUNCHER);
        PackageManager pm=getPackageManager();Set<String> seen=new HashSet<>();
        for(ResolveInfo ri:pm.queryIntentActivities(i,0)){
            if(ri.activityInfo==null)continue;
            ComponentName c=new ComponentName(ri.activityInfo.packageName,ri.activityInfo.name);
            if(!seen.add(c.flattenToString()))continue;
            CharSequence l=ri.loadLabel(pm);
            rows.add(new SmartApp(c,l==null?c.getPackageName():l.toString(),exact.contains(c.flattenToString())));
        }
        java.text.Collator collator=java.text.Collator.getInstance(java.util.Locale.TRADITIONAL_CHINESE);
        rows.sort((a,b)->{int n=collator.compare(a.label,b.label);return n!=0?n:a.id().compareTo(b.id());});
        return rows;
    }
    @Override protected void onResume(){
        super.onResume();
        if(smartCount!=null)refreshSmartCount();
        if(iconGrid!=null&&!gridDirty&&!lastPackStamp.equals(packStamp()))renderIcons();
    }
    private void refreshSmartCount(){
        final int generation=++scanGeneration;
        if(destroyed)return;
        summaries.execute(()->{
            if(destroyed||generation!=scanGeneration)return;
            String message;
            try{
                ArrayList<SmartApp> apps=scanSmartApps();int missing=0;
                for(SmartApp app:apps)if(!app.mapped)missing++;
                message="可啟動元件 "+apps.size()+" 個｜未列入整組圖示包 "+missing+" 個";
            }catch(Exception e){message="掃描未完成，請開啟智慧圖示管理重試";}
            final String result=message;
            runOnUiThread(()->{if(!destroyed&&generation==scanGeneration&&smartCount!=null)smartCount.setText(result);});
        });
    }
    @Override protected void onDestroy(){
        destroyed=true;++renderGeneration;++previewGeneration;++scanGeneration;
        if(iconGrid!=null&&gridVisibilityListener!=null&&iconGrid.getViewTreeObserver().isAlive())
            iconGrid.getViewTreeObserver().removeOnGlobalLayoutListener(gridVisibilityListener);
        thumbnails.shutdownNow();summaries.shutdownNow();
        super.onDestroy();
    }
    private String recordKey(SmartApp a,String style){return a.id()+"|"+style;}
    private int recordedStyles(SmartApp a){
        int n=0;SharedPreferences p=getSharedPreferences(SMART_PREF,MODE_PRIVATE);
        for(String style:STYLES)if(p.contains(recordKey(a,style)))n++;
        return n;
    }
    private void openSmartManager(){
        final ArrayList<SmartApp> all=new ArrayList<>(),shown=new ArrayList<>();
        LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);panel.setPadding(dp(16),dp(4),dp(16),dp(8));
        EditText search=new EditText(this);search.setSingleLine(true);search.setHint("搜尋 APP 名稱或套件名稱");panel.addView(search);
        CheckBox only=new CheckBox(this);only.setText("只顯示未配對 APP");only.setChecked(true);panel.addView(only);
        TextView count=new TextView(this);panel.addView(count);
        Button refresh=new Button(this);refresh.setText("重新掃描");panel.addView(refresh);
        ListView list=new ListView(this);panel.addView(list,new LinearLayout.LayoutParams(-1,dp(320)));
        ArrayAdapter<String> adapter=new ArrayAdapter<>(this,android.R.layout.simple_list_item_1,new ArrayList<String>());list.setAdapter(adapter);
        Runnable filter=()->{
            shown.clear();adapter.clear();String q=search.getText().toString().trim().toLowerCase(java.util.Locale.ROOT);
            for(SmartApp a:all){
                if(only.isChecked()&&a.mapped)continue;
                if(!a.label.toLowerCase(java.util.Locale.ROOT).contains(q)&&!a.id().toLowerCase(java.util.Locale.ROOT).contains(q))continue;
                shown.add(a);int n=recordedStyles(a);
                adapter.add(a.label+"  "+(a.mapped?"已配對":"未配對")+(n>0?"｜匯出紀錄 "+n+"/7":"")+"\n"+a.id());
            }
            count.setText("顯示 "+shown.size()+"／"+all.size()+" 個可啟動元件");
        };
        Runnable scan=()->{try{all.clear();all.addAll(scanSmartApps());filter.run();refreshSmartCount();}catch(Exception ex){toast("APP 掃描失敗");}};
        search.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int st,int c,int a){}
            public void onTextChanged(CharSequence s,int st,int b,int c){filter.run();}
            public void afterTextChanged(android.text.Editable e){}
        });
        only.setOnCheckedChangeListener((b,on)->filter.run());
        refresh.setOnClickListener(v->scan.run());
        list.setOnItemClickListener((parent,v,pos,id)->{if(pos>=0&&pos<shown.size())showSmartApp(shown.get(pos),filter);});
        scan.run();
        new AlertDialog.Builder(this).setTitle("智慧圖示管理").setView(panel).setNegativeButton("關閉",null).show();
    }
    private Bitmap smartBitmap(SmartApp app,String style,int size)throws IOException{
        Drawable raw=readOriginal(app.component);
        if(raw==null)throw new IOException("no drawable");
        Bitmap art=null,plate=null;
        try{
            boolean separated=false;Rect bounds;
            if(raw instanceof AdaptiveIconDrawable&&((AdaptiveIconDrawable)raw).getForeground()!=null){
                art=drawArtwork(((AdaptiveIconDrawable)raw).getForeground(),true);
                separated=usableForeground(art,alphaBounds(art));
                if(!separated){art.recycle();art=null;}
            }
            if(art==null)art=drawArtwork(raw,false);
            bounds=alphaBounds(art);if(bounds.isEmpty())throw new IOException("empty artwork");
            try(InputStream in=getAssets().open("icon_plates/"+style+".png")){plate=BitmapFactory.decodeStream(in);}
            if(plate==null)throw new IOException("missing plate");
            Bitmap result=Bitmap.createBitmap(size,size,Bitmap.Config.ARGB_8888);
            Canvas canvas=new Canvas(result);canvas.scale(size/384f,size/384f);
            Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
            canvas.drawBitmap(plate,null,new Rect(0,0,384,384),paint);
            float scale=(separated?214f:190f)/Math.max(bounds.width(),bounds.height());
            float w=bounds.width()*scale,h=bounds.height()*scale;
            canvas.drawBitmap(art,bounds,new RectF(192-w/2,192-h/2,192+w/2,192+h/2),paint);
            return result;
        }finally{if(art!=null)art.recycle();if(plate!=null)plate.recycle();}
    }
    private void showSmartApp(SmartApp app,Runnable refresh){
        LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);panel.setPadding(dp(16),dp(4),dp(16),dp(8));
        Spinner spinner=new Spinner(this);ArrayAdapter<String> choices=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,TITLES);
        choices.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);spinner.setAdapter(choices);
        spinner.setSelection(Math.max(0,Arrays.asList(STYLES).indexOf(selectedStyle())));panel.addView(spinner);
        ImageView image=new ImageView(this);image.setScaleType(ImageView.ScaleType.FIT_CENTER);panel.addView(image,new LinearLayout.LayoutParams(-1,dp(144)));
        TextView note=new TextView(this);note.setText("使用原始 APP 圖案；匯出後到主題公園個別選取 PNG。");panel.addView(note);
        final Bitmap[] previous={null};
        Runnable previewSmart=()->{try{Bitmap next=smartBitmap(app,STYLES[spinner.getSelectedItemPosition()],192);image.setImageBitmap(next);if(previous[0]!=null)previous[0].recycle();previous[0]=next;}catch(Exception ex){image.setImageDrawable(null);if(previous[0]!=null){previous[0].recycle();previous[0]=null;}note.setText("無法讀取此 APP 圖案，可能已移除。");}};
        spinner.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){
            public void onItemSelected(android.widget.AdapterView<?> p,android.view.View v,int pos,long id){previewSmart.run();}
            public void onNothingSelected(android.widget.AdapterView<?> p){}
        });
        Button one=new Button(this);one.setText("匯出目前風格 PNG");panel.addView(one);
        Button seven=new Button(this);seven.setText("一鍵匯出全部七種風格");panel.addView(seven);
        one.setOnClickListener(v->exportSmart(app,new String[]{STYLES[spinner.getSelectedItemPosition()]},refresh));
        seven.setOnClickListener(v->exportSmart(app,STYLES.clone(),refresh));
        AlertDialog d=new AlertDialog.Builder(this).setTitle(app.label).setView(panel).setNeutralButton("開啟主題公園",(a,b)->openPark()).setNegativeButton("返回",null).create();
        d.setOnDismissListener(v->{image.setImageDrawable(null);if(previous[0]!=null){previous[0].recycle();previous[0]=null;}});
        d.show();
    }
    private void exportSmart(SmartApp app,String[] styles,Runnable refresh){
        if(android.os.Build.VERSION.SDK_INT<29){toast("圖示相簿匯出需要 Android 10 以上");return;}
        if(!busy.compareAndSet(false,true)){toast("素材處理中");return;}
        new Thread(()->{
            int saved=0;
            String id=java.util.UUID.nameUUIDFromBytes(app.id().getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
            for(String style:styles){
                Uri uri=null;Bitmap bitmap=null;
                try{
                    bitmap=smartBitmap(app,style,384);
                    ContentValues values=new ContentValues();
                    String label=app.label.replaceAll("[^\\p{L}\\p{N} _.-]","_");if(label.length()>48)label=label.substring(0,48);
                    values.put(MediaStore.Images.Media.DISPLAY_NAME,label+"_"+id+"_"+style+".png");
                    values.put(MediaStore.Images.Media.MIME_TYPE,"image/png");
                    values.put(MediaStore.Images.Media.RELATIVE_PATH,"Pictures/智慧七彩圖示/"+styleTitle(style));
                    values.put(MediaStore.Images.Media.IS_PENDING,1);
                    uri=getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,values);
                    if(uri==null)throw new IOException("insert");
                    try(OutputStream out=getContentResolver().openOutputStream(uri)){if(out==null||!bitmap.compress(Bitmap.CompressFormat.PNG,100,out))throw new IOException("write");}
                    ContentValues done=new ContentValues();done.put(MediaStore.Images.Media.IS_PENDING,0);
                    if(getContentResolver().update(uri,done,null,null)!=1)throw new IOException("publish");
                    getSharedPreferences(SMART_PREF,MODE_PRIVATE).edit().putString(recordKey(app,style),uri.toString()).apply();saved++;
                }catch(Exception ex){if(uri!=null)try{getContentResolver().delete(uri,null,null);}catch(Exception ignored){}}
                finally{if(bitmap!=null)bitmap.recycle();}
            }
            final int count=saved;busy.set(false);runOnUiThread(()->{if(!isFinishing()){refresh.run();toast("已匯出 "+count+"／"+styles.length+" 張至「智慧七彩圖示」相簿");}});
        },"SmartIconExport").start();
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
        StringBuilder b=new StringBuilder("TEST154 原圖案診斷\n");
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
    private Bitmap localIcon(String key,String style,boolean useOriginal,int size){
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
                    plate=plates.get(style);
                    if(plate==null){try(InputStream in=getAssets().open("icon_plates/"+style+".png")){plate=BitmapFactory.decodeStream(in);}if(plate!=null)plates.put(style,plate);}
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
        Bitmap fromPack=installedPackIcon(key,style,useOriginal,size);
        if(fromPack!=null)return fromPack;
        // Retain a small set of special offline assets and the original integrated
        // glass/crystal compatibility resources. Never silently use phone art in stock mode.
        try(InputStream in=getAssets().open(iconAsset(key,style,useOriginal))){
            BitmapFactory.Options opts=new BitmapFactory.Options();opts.inSampleSize=size<=192?2:1;
            Bitmap b=BitmapFactory.decodeStream(in,null,opts);if(b!=null)return b;
        }catch(IOException ignored){}
        if(useOriginal&&(style.equals("glass")||style.equals("crystal"))){
            int id=getResources().getIdentifier(style+"_"+key,"drawable",getPackageName());
            if(id!=0){
                BitmapFactory.Options opts=new BitmapFactory.Options();opts.inScaled=false;opts.inSampleSize=size<=192?2:1;
                Bitmap b=BitmapFactory.decodeResource(getResources(),id,opts);if(b!=null)return b;
            }
        }
        artworkStatus.put(key,"missing_pack");return null;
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
                            Bitmap b=localIcon(key,crystal?"crystal":"glass",true,384);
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
    private String[] currentKeys(){
        String[] all=new String[icons.length+extraIcons.length+expansionKeys.size()];
        System.arraycopy(icons,0,all,0,icons.length);
        System.arraycopy(extraIcons,0,all,icons.length,extraIcons.length);for(int i=0;i<expansionKeys.size();i++)all[icons.length+extraIcons.length+i]=expansionKeys.get(i);return all;
    }
    private String iconName(int i){return i<names.length?names[i]:i<names.length+extraNames.length?extraNames[i-names.length]:expansionNames.get(i-names.length-extraNames.length);}
    private String packName(String style,boolean useOriginal){return "tw.rainbow.iconpack."+style+(useOriginal?"":"stock");}
    private String packStamp(){
        StringBuilder s=new StringBuilder();
        for(String style:STYLES)for(boolean original:new boolean[]{true,false}){
            String pkg=packName(style,original);
            try{PackageInfo pi=getPackageManager().getPackageInfo(pkg,0);s.append(pkg).append(':').append(pi.lastUpdateTime).append(';');}catch(Exception ignored){}
        }
        return s.toString();
    }
    private boolean hasPack(String style,boolean original){
        try{getPackageManager().getApplicationInfo(packName(style,original),0);return true;}catch(Exception e){return false;}
    }
    private Bitmap installedPackIcon(String key,String style,boolean original,int size){
        String pkg=packName(style,original);
        try{
            android.content.res.Resources r=getPackageManager().getResourcesForApplication(pkg);
            int id=r.getIdentifier("pack_"+key,"drawable",pkg);
            if(id==0)return null;
            BitmapFactory.Options opts=new BitmapFactory.Options();opts.inScaled=false;opts.inSampleSize=size<=192?2:1;
            return BitmapFactory.decodeResource(r,id,opts);
        }catch(Exception e){return null;}
    }
    private String iconAsset(String key,String style,boolean useOriginal){return (useOriginal?"glass_theme/":"stock_theme/")+(style.equals("glass")?"":style+"/")+key+".png";}
    private void renderIcons(){
        gridDirty=true;
        final int generation=++renderGeneration;
        if(destroyed||iconGrid==null||!iconGrid.isShown())return;
        gridDirty=false;
        iconGrid.removeAllViews();
        final String style=selectedStyle();
        final boolean original=originalArtwork!=null&&originalArtwork.isChecked();
        lastPackStamp=packStamp();
        if(packStatus!=null)packStatus.setText(styleTitle(style)+(original?"・手機原圖":"・內建圖案")+(hasPack(style,original)?"：已安裝獨立圖示包":"：尚未安裝對應圖示包；可用本機合成及保留素材，缺少圖示請安裝對應包。"));
        final String[] keys=currentKeys();
        final int columns=getResources().getConfiguration().screenWidthDp>=600?4:3;
        final ImageView[] images=new ImageView[keys.length];
        final TextView[] labels=new TextView[keys.length];
        final LinearLayout[] tiles=new LinearLayout[keys.length];
        final String[] titles=new String[keys.length];
        LinearLayout row=null;
        for(int i=0;i<keys.length;i++){
            if(i%columns==0){row=new LinearLayout(this);row.setOrientation(LinearLayout.HORIZONTAL);iconGrid.addView(row);}
            final String key=keys[i],label=iconName(i);
            LinearLayout tile=new LinearLayout(this);tile.setOrientation(LinearLayout.VERTICAL);tile.setGravity(android.view.Gravity.CENTER);
            ImageView image=new ImageView(this);image.setScaleType(ImageView.ScaleType.FIT_CENTER);
            tile.addView(image,new LinearLayout.LayoutParams(-1,dp(80)));
            TextView title=new TextView(this);title.setText(label);title.setGravity(android.view.Gravity.CENTER);tile.addView(title);
            row.addView(tile,new LinearLayout.LayoutParams(0,dp(110),1));
            tile.setContentDescription(label+"，預覽載入中");
            tile.setOnClickListener(v->toast("圖示預覽載入中"));
            images[i]=image;labels[i]=title;tiles[i]=tile;titles[i]=label;
        }
        styleSettings(iconGrid);
        thumbnails.execute(()->{
            for(int i=0;i<keys.length;i++){
                if(destroyed||generation!=renderGeneration||Thread.currentThread().isInterrupted())return;
                final int index=i;
                final String key=keys[i],label=titles[i];
                Bitmap loaded=null;
                try{loaded=localIcon(key,style,original,192);}catch(Exception ignored){}
                final Bitmap bitmap=loaded;
                final boolean fallback=original&&artworkStatus.getOrDefault(key,"").startsWith("fallback");
                if(destroyed||generation!=renderGeneration){if(bitmap!=null)bitmap.recycle();return;}
                runOnUiThread(()->{
                    if(destroyed||generation!=renderGeneration){if(bitmap!=null)bitmap.recycle();return;}
                    if(bitmap!=null)images[index].setImageBitmap(bitmap);
                    labels[index].setText(label+(bitmap==null?"（需圖示包）":fallback?"（備援）":""));
                    tiles[index].setContentDescription(label+"，點選匯出圖示");
                    tiles[index].setOnClickListener(v->{if(bitmap==null){toast("請先安裝對應風格圖示包");return;}new AlertDialog.Builder(this).setTitle(label+"｜透明 PNG").setMessage("匯出這款圖示到三星相簿？").setPositiveButton("匯出",(dialog,which)->exportIcons(new String[]{key},style)).setNegativeButton("取消",null).show();});
                });
            }
        });
    }
    private String ratioName(){return ratio.getCheckedRadioButtonId()==102?"inner":"cover";}
    private void preview(){
        final String asset="glass_theme/"+ratioName()+".jpg";
        final int generation=++previewGeneration;
        if(destroyed)return;
        summaries.execute(()->{
            if(destroyed||generation!=previewGeneration)return;
            Bitmap loaded=null;
            try(InputStream in=getAssets().open(asset)){
                BitmapFactory.Options opts=new BitmapFactory.Options();opts.inSampleSize=2;
                loaded=BitmapFactory.decodeStream(in,null,opts);
            }catch(IOException ignored){}
            final Bitmap bitmap=loaded;
            runOnUiThread(()->{
                if(destroyed||generation!=previewGeneration){if(bitmap!=null)bitmap.recycle();return;}
                if(bitmap!=null)preview.setImageBitmap(bitmap);else toast("預覽素材讀取失敗");
            });
        });
    }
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
    private void exportIcons(final String[] keys,final String style){
        if(android.os.Build.VERSION.SDK_INT<29){toast("圖示相簿匯出需要 Android 10 以上");return;}
        if(!busy.compareAndSet(false,true)){toast("素材處理中");return;}
        final boolean useOriginal=originalArtwork!=null&&originalArtwork.isChecked();
        new Thread(()->{
            int saved=0;
            for(String key:keys){
                Uri uri=null;
                try{
                    ContentValues values=new ContentValues();values.put(MediaStore.Images.Media.DISPLAY_NAME,(styleTitle(style)+"_")+key+".png");values.put(MediaStore.Images.Media.MIME_TYPE,"image/png");values.put(MediaStore.Images.Media.RELATIVE_PATH,"Pictures/"+styleTitle(style));values.put(MediaStore.Images.Media.IS_PENDING,1);
                    uri=getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,values);
                    if(uri==null)throw new IOException("insert");
                    Bitmap b=localIcon(key,style,useOriginal,384);if(b==null)throw new IOException(key);
                    try(OutputStream out=getContentResolver().openOutputStream(uri)){if(out==null||!b.compress(Bitmap.CompressFormat.PNG,100,out))throw new IOException("output");}finally{b.recycle();}
                    ContentValues done=new ContentValues();done.put(MediaStore.Images.Media.IS_PENDING,0);getContentResolver().update(uri,done,null,null);saved++;
                }catch(Exception ex){if(uri!=null)try{getContentResolver().delete(uri,null,null);}catch(Exception ignored){}}
            }
            final int count=saved;busy.set(false);runOnUiThread(()->toast("已匯出 "+count+"／"+keys.length+" 張圖示至相簿「"+styleTitle(style)+"」"+(count<keys.length?"；部分圖示缺少，請確認已安裝對應圖示包。":"")));
        },"GlassThemeExport").start();
    }
}
