package com.samsung.colorstatusbar.preview;

import android.app.AlertDialog;
import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.text.Html;
import android.view.View;
import android.widget.*;
import com.samsung.colorstatusbar.SettingsThemeActivity;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.*;

/** Explicit, local-only downloading of authorized public Pinterest media.
 * No credentials, cookies, third-party resolver, or HLS/DRM bypass. */
public final class PinterestDownloadActivity extends SettingsThemeActivity {
 private static final Pattern LINK=Pattern.compile("https://[^\\s<>\"']+",Pattern.CASE_INSENSITIVE);
 private static final Pattern META=Pattern.compile("<meta\\b[^>]*>",Pattern.CASE_INSENSITIVE);
 private static final Pattern ATTR=Pattern.compile("([\\w:-]+)\\s*=\\s*([\"'])(.*?)\\2",Pattern.DOTALL);
 private static final Pattern LD=Pattern.compile("<script\\b[^>]*type\\s*=\\s*[\"']application/ld\\+json[\"'][^>]*>(.*?)</script>",Pattern.CASE_INSENSITIVE|Pattern.DOTALL);
 private static final long MAX_VIDEO=500L*1024*1024, MAX_IMAGE=30L*1024*1024;
 private EditText link;
 private RadioGroup kinds;
 private Spinner youtubeQuality;
 private CheckBox youtubeSilent;
 private CheckBox authorized;
 private TextView state;
 private ProgressBar progress;
 private Button download;
 private Button directYoutubeButton;
 private Button externalBrowserButton;
 private Spinner sourceChoice, browserChoice;
 private TextView browserLabel, browserHelp;
 private Button browserGuide;
 private static final String[] BROWSER_NAMES={"三星瀏覽器（使用已啟用的廣告阻擋器）","Chrome（快速返回分頁）","系統預設瀏覽器（快速返回分頁）"};
 private TextView sourceHelp;
 private static final class DownloadSource{
  final String id,name,url;
  DownloadSource(String id,String name,String url){this.id=id;this.name=name;this.url=url;}
 }
 private final ArrayList<DownloadSource> downloadSources=new ArrayList<>();
 private final ArrayList<DownloadSource> customSources=new ArrayList<>();
 private static final String DEFAULT_SOURCE_KEY="download_default_v90";
 private static final String CUSTOM_SOURCE_KEY="download_custom_v90";
 private Button defaultSourceButton;
 private TextView defaultSourceLabel;
 private ArrayAdapter<String> sourceAdapter;
 private TextView youtubeQualityLabel, youtubeHelp;
 private final ExecutorService previewWorker=Executors.newSingleThreadExecutor();
 private final android.util.LruCache<String,MediaPreview> previews=new android.util.LruCache<>(32);
 private volatile int historyGeneration=0;
 private Future<?> previewTask;
 private android.app.Dialog mediaWebDialog;
 private static final String MEDIA_WEB_HOME="https://yt1ss.pro/zh-tw199/";
 private boolean externalReturnPending=false;
 private LinearLayout history;
 private final ExecutorService worker=Executors.newSingleThreadExecutor();
 private volatile boolean closing;
 private volatile HttpURLConnection active;
 private Future<?> task;
 private SharedPreferences prefs;
 private volatile String diagnostic="尚未執行解析";
 private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
 @Override public void onCreate(Bundle saved){
  super.onCreate(saved);
  prefs=getSharedPreferences("pinterest_downloads",MODE_PRIVATE);
  if(saved!=null)externalReturnPending=saved.getBoolean("externalReturnPending",false);
  ScrollView scroll=new ScrollView(this);LinearLayout root=new LinearLayout(this);
  root.setOrientation(LinearLayout.VERTICAL);root.setPadding(dp(16),dp(12),dp(16),dp(24));scroll.addView(root);setContentView(scroll);
  button(root,"‹ 返回",()->finish());
  label(root,"網頁素材下載｜V4.31 TEST90",23);
  label(root,"多平台素材下載中心：可自行管理網站及設定預設來源，或使用原本內建的公開素材下載器。支援 MP4、GIF、JPG、PNG、WebP 匯入。僅下載平台及權利人允許的素材。",15);
  link=new EditText(this);link.setSingleLine(false);link.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_URI);link.setHint("貼上 YouTube、Pinterest、Google 分享或公開 HTTPS 素材連結");root.addView(link);
  Intent incoming=getIntent();if(Intent.ACTION_SEND.equals(incoming.getAction())){String v=incoming.getStringExtra(Intent.EXTRA_TEXT);if(v!=null)link.setText(v);}
  if(saved!=null&&saved.containsKey("mediaLink"))link.setText(saved.getString("mediaLink",""));
  button(root,"貼上連結",()->{ClipboardManager cm=(ClipboardManager)getSystemService(CLIPBOARD_SERVICE);if(cm!=null&&cm.hasPrimaryClip()){ClipData clip=cm.getPrimaryClip();if(clip!=null&&clip.getItemCount()>0)link.setText(clip.getItemAt(0).coerceToText(this));}});
  label(root,"下載來源",17);
  sourceChoice=new Spinner(this);
  sourceAdapter=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,new ArrayList<String>());
  sourceAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);sourceChoice.setAdapter(sourceAdapter);root.addView(sourceChoice);
  loadCustomSources();
  rebuildSources(prefs.getString(DEFAULT_SOURCE_KEY,"savedock"));
  defaultSourceLabel=label(root,"",14);
  defaultSourceButton=button(root,"將目前來源設為預設",()->{
   DownloadSource src=selectedSource();
   if(src==null)return;
   prefs.edit().putString(DEFAULT_SOURCE_KEY,src.id).apply();
   updateDefaultSourceLabel();toast("已設為預設："+src.name);
  });
  button(root,"管理自訂下載網站（新增／修改／刪除）",()->showCustomSources());
  updateDefaultSourceLabel();
  sourceHelp=label(root,"",14);
  browserLabel=label(root,"瀏覽器選擇",17);
  browserChoice=new Spinner(this);
  ArrayAdapter<String> browsers=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,BROWSER_NAMES);
  browsers.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);browserChoice.setAdapter(browsers);root.addView(browserChoice);
  browserChoice.setSelection(Math.max(0,Math.min(BROWSER_NAMES.length-1,prefs.getInt("download_browser_v89",0))));
  browserHelp=label(root,"",14);
  browserGuide=button(root,"防廣告／防跳轉設定說明",()->showBrowserGuide());
  browserChoice.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
   public void onItemSelected(AdapterView<?> parent,View view,int position,long id){prefs.edit().putInt("download_browser_v89",position).apply();updateBrowserHelp();}
   public void onNothingSelected(AdapterView<?> parent){}
  });
  updateBrowserHelp();
  kinds=new RadioGroup(this);kinds.setOrientation(RadioGroup.HORIZONTAL);String[] names={"影片 MP4","照片","GIF","自動辨識"};for(int i=0;i<names.length;i++){RadioButton rb=new RadioButton(this);rb.setId(100+i);rb.setText(names[i]);kinds.addView(rb);}kinds.check(103);root.addView(kinds);
  youtubeQualityLabel=label(root,"YouTube 畫質（舊版直接解析）",15);
  youtubeQuality=new Spinner(this);
  ArrayAdapter<String> qualities=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,new String[]{"自動（最高可用）","360p","480p","720p","1080p"});
  qualities.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);youtubeQuality.setAdapter(qualities);root.addView(youtubeQuality);
  youtubeSilent=new CheckBox(this);youtubeSilent.setText("允許無聲 MP4（只作影片桌布時可勾選）");root.addView(youtubeSilent);
  youtubeHelp=label(root,"YouTube：請在瀏覽器網頁選擇畫質。動態桌布建議 720p 或以上（視來源支援）；下載完成後返回匯入。",15);
  authorized=new CheckBox(this);authorized.setText("我確認平台及權利人允許我下載及使用此素材");root.addView(authorized);
  download=button(root,"解析並下載",()->{
   if(task!=null&&!task.isDone())return;
   DownloadSource selected=selectedSource();
   if(selected==null)return;
   if(!selected.url.isEmpty())openSelectedSource(selected);
   else if("builtin".equals(selected.id)&&isYoutubeInput()){toast("原本內建下載器無法直接取得 YouTube 影片，請選擇外部來源");}
   else if(isYoutubeInput())openYoutubeCustomTab();
   else startDownload();
  });
  directYoutubeButton=button(root,"YouTube 直接解析（實驗功能）",()->startDownload());
  externalBrowserButton=button(root,"外部瀏覽器下載（備用）",()->openExternalYoutube());
  link.addTextChangedListener(new android.text.TextWatcher(){
   public void beforeTextChanged(CharSequence s,int start,int count,int after){}
   public void onTextChanged(CharSequence s,int start,int before,int count){updateDownloadButtons();}
   public void afterTextChanged(android.text.Editable e){}
  });
  sourceChoice.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
   public void onItemSelected(AdapterView<?> parent,View view,int position,long id){updateDownloadButtons();updateDefaultSourceLabel();}
   public void onNothingSelected(AdapterView<?> parent){}
  });
  updateDownloadButtons();
  button(root,"開啟原始網頁",()->{try{URL u=parse(link.getText().toString());startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(u.toString())));}catch(Exception e){toast("請輸入有效 HTTPS 網頁連結");}});
  button(root,"YouTube 官方下載（自己上傳的影片）",()->{
   try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://studio.youtube.com/")));}catch(Exception e){toast("請開啟 YouTube Studio 下載後匯入");}
  });
  button(root,"匯入手機影片／照片／GIF",()->showImportOptions());
  progress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);progress.setMax(100);progress.setVisibility(View.GONE);root.addView(progress);
  state=label(root,"尚未下載。影片上限 500 MB；照片／GIF 上限 30 MB。",15);
  state.setTextIsSelectable(true);
  button(root,"查看／複製解析診斷",()->{
   final String report=diagnostic;
   new AlertDialog.Builder(this).setTitle("網頁素材解析診斷").setMessage(report).setPositiveButton("複製診斷",(d,w)->{ClipboardManager cm=(ClipboardManager)getSystemService(CLIPBOARD_SERVICE);if(cm!=null){cm.setPrimaryClip(ClipData.newPlainText("網頁素材解析診斷",report));toast("已複製診斷");}}).setNegativeButton("關閉",null).show();
  });
  button(root,"取消下載",()->{if(task!=null&&!task.isDone()){task.cancel(true);HttpURLConnection c=active;if(c!=null)c.disconnect();state.setText("已要求取消");}});

  label(root,"下載紀錄｜加入桌布",20);
   button(root,"全部清除紀錄（保留檔案）",()->clearAllRecords());
  history=new LinearLayout(this);history.setOrientation(LinearLayout.VERTICAL);root.addView(history);refreshHistory();
  styleSettings(root);
  if(saved==null)handleSharedMedia(incoming);
 }
 private void openExternalYoutube(){
  if(!authorized.isChecked()){toast("請先確認平台及權利人允許下載及使用");return;}
  final String canonical;
  try{URL u=parse(link.getText().toString());if(!youtubeHost(u.getHost()))throw new IOException("請先貼上 YouTube 影片連結");canonical="https://www.youtube.com/watch?v="+youtubeId(u);}
  catch(Exception e){toast("請先貼上有效 YouTube 單支影片連結");return;}
  new AlertDialog.Builder(this).setTitle("YouTube 外部下載／匯入")
   .setMessage("YT1S 是未驗證的外部網站，並非 YouTube 官方服務。僅下載平台及權利人允許的影片，勿登入、提供個資或安裝推薦 APK。按繼續會複製標準網址並開啟瀏覽器，由您自行貼上及選擇畫質；返回本 APP 時可快速選取已下載的 MP4。")
   .setNegativeButton("取消",null).setPositiveButton("複製連結並開啟",(d,w)->{
    try{
     ClipboardManager cm=(ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
     if(cm==null){toast("無法使用剪貼簿");return;}
     cm.setPrimaryClip(ClipData.newPlainText("YouTube",canonical));
     externalReturnPending=true;
     startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://yt1ss.pro/zh-tw199/")));
    }catch(Exception e){externalReturnPending=false;toast("無法開啟外部網站，請使用瀏覽器");}
   }).show();
 }
 private int selectedBrowser(){return browserChoice==null?0:Math.max(0,browserChoice.getSelectedItemPosition());}
 private void updateBrowserHelp(){
  if(browserHelp==null)return;
  int b=selectedBrowser();
  browserHelp.setText(b==0?"三星瀏覽器：使用完整瀏覽器及您已啟用的廣告阻擋器，下載後手動返回 APP。":b==1?"Chrome：使用瀏覽器分頁，可關閉返回 APP；請在 Chrome 設定封鎖彈出式視窗與重新導向。":"使用系統處理 HTTPS 的預設瀏覽器；防廣告能力依該瀏覽器設定而定。");
 }
 private void showBrowserGuide(){
  new AlertDialog.Builder(this).setTitle("防廣告／防跳轉設定")
   .setMessage("三星瀏覽器：開啟瀏覽器選單 → 廣告阻擋器，安裝並啟用可信的阻擋器；設定中可檢查封鎖彈出式視窗。\n\nChrome：選單 → 設定 → 網站設定 → 彈出式視窗與重新導向，設為封鎖。\n\n若跳至購物網站或其他 APP，直接返回或關閉頁面。不要安裝推薦 APK 或提供個資。\n\n本 APP 不會修改其他瀏覽器的設定、攔截其網路或繞過網站驗證；廣告阻擋效果取決於瀏覽器與網站，無法保證全部封鎖。")
   .setPositiveButton("了解",null).show();
 }
 private void launchChosenBrowser(String page){
  int b=selectedBrowser();
  Intent tab=new Intent(Intent.ACTION_VIEW,Uri.parse(page));
  if(b==0){
   tab.setPackage("com.sec.android.app.sbrowser");
  }else{
   if(b==1)tab.setPackage("com.android.chrome");
   Bundle extra=new Bundle();extra.putBinder("android.support.customtabs.extra.SESSION",null);tab.putExtras(extra);
   tab.putExtra("android.support.customtabs.extra.TOOLBAR_COLOR",0xff087d83);
   tab.putExtra("android.support.customtabs.extra.TITLE_VISIBILITY",1);
  }
  try{
   externalReturnPending=true;
   startActivity(tab);
  }catch(ActivityNotFoundException e){
   externalReturnPending=false;
   new AlertDialog.Builder(this).setTitle("找不到選擇的瀏覽器")
    .setMessage("請確認瀏覽器已安裝及啟用，或改用系統預設瀏覽器。")
    .setPositiveButton("改用系統預設",(d,w)->{
     browserChoice.setSelection(2);
     try{externalReturnPending=true;startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(page)));}
     catch(Exception ex){externalReturnPending=false;toast("無法開啟瀏覽器");}
    }).setNegativeButton("取消",null).show();
  }
 }
 private DownloadSource selectedSource(){
  int n=sourceChoice==null?-1:sourceChoice.getSelectedItemPosition();
  return n>=0&&n<downloadSources.size()?downloadSources.get(n):null;
 }
 private String validatedSite(String value)throws IOException{
  if(value==null||value.length()>2048)throw new IOException();
  URL u=publicSyntax(new URL(value.trim()));
  if(!u.getHost().matches("[A-Za-z0-9.-]{1,253}")||u.getRef()!=null||u.getQuery()!=null||!u.toString().equals(u.toString().trim()))throw new IOException();
  if(value.matches("(?s).*\\s.*"))throw new IOException();
  return u.toExternalForm();
 }
 private void loadCustomSources(){
  customSources.clear();
  try{
   JSONArray list=new JSONArray(prefs.getString(CUSTOM_SOURCE_KEY,"[]"));
   HashSet<String> ids=new HashSet<>();
   for(int i=0;i<list.length()&&customSources.size()<30;i++){
    JSONObject o=list.optJSONObject(i);if(o==null)continue;
    String id=o.optString("id"),name=o.optString("name").trim();
    if(!id.matches("custom-[a-f0-9-]{36}")||name.isEmpty()||name.length()>50||!ids.add(id))continue;
    try{customSources.add(new DownloadSource(id,name,validatedSite(o.optString("url"))));}catch(Exception ignored){}
   }
  }catch(Exception ignored){}
 }
 private void saveCustomSources(){
  JSONArray list=new JSONArray();
  for(DownloadSource src:customSources){
   JSONObject o=new JSONObject();
   try{o.put("id",src.id);o.put("name",src.name);o.put("url",src.url);list.put(o);}catch(JSONException ignored){}
  }
  prefs.edit().putString(CUSTOM_SOURCE_KEY,list.toString()).apply();
 }
 private void rebuildSources(String selection){
  downloadSources.clear();
  downloadSources.add(new DownloadSource("auto","自動（原本下載方式）",""));
  downloadSources.add(new DownloadSource("savedock","SaveDock｜多平台","https://savedock.pro/"));
  downloadSources.add(new DownloadSource("pasteandsave","PasteAndSave｜多平台","https://pasteandsave.com/"));
  downloadSources.add(new DownloadSource("raptor","Raptor｜影片及圖片","https://raptordownloader.com/"));
  downloadSources.add(new DownloadSource("yt1s","YT1S｜YouTube 繁體中文",MEDIA_WEB_HOME));
  downloadSources.add(new DownloadSource("builtin","原本內建素材下載器",""));
  downloadSources.addAll(customSources);
  int index=1;
  ArrayList<String> names=new ArrayList<>();
  for(int i=0;i<downloadSources.size();i++){
   DownloadSource src=downloadSources.get(i);
   names.add(src.id.startsWith("custom-")?"自訂｜"+src.name:src.name);
   if(src.id.equals(selection))index=i;
  }
  sourceAdapter.setNotifyOnChange(false);
  sourceAdapter.clear();sourceAdapter.addAll(names);sourceAdapter.notifyDataSetChanged();
  sourceChoice.setSelection(index);
  updateDownloadButtons();updateDefaultSourceLabel();
 }
 private void updateDefaultSourceLabel(){
  if(defaultSourceLabel==null)return;
  String id=prefs.getString(DEFAULT_SOURCE_KEY,"savedock");
  String name="SaveDock｜多平台";
  for(DownloadSource src:downloadSources)if(src.id.equals(id)){name=src.name;break;}
  defaultSourceLabel.setText("預設來源："+name+"（下次進入時自動選取）");
 }
 private void showCustomSources(){
  if(customSources.isEmpty()){
   new AlertDialog.Builder(this).setTitle("自訂下載網站").setMessage("目前沒有自訂網站。可新增可信的公開 HTTPS 網站；網站服務及安全性由網站本身決定。")
    .setPositiveButton("新增網站",(d,w)->editCustomSource(null)).setNegativeButton("關閉",null).show();return;
  }
  String[] entries=new String[customSources.size()];
  for(int i=0;i<entries.length;i++){DownloadSource src=customSources.get(i);entries[i]=src.name+"\n"+src.url;}
  new AlertDialog.Builder(this).setTitle("自訂下載網站")
   .setItems(entries,(d,w)->showCustomActions(customSources.get(w)))
   .setPositiveButton("新增網站",(d,w)->editCustomSource(null)).setNegativeButton("關閉",null).show();
 }
 private void showCustomActions(DownloadSource src){
  new AlertDialog.Builder(this).setTitle(src.name)
   .setItems(new String[]{"修改名稱／網址","設為預設來源","刪除此網站"},(d,w)->{
    if(w==0)editCustomSource(src);
    else if(w==1){prefs.edit().putString(DEFAULT_SOURCE_KEY,src.id).apply();rebuildSources(src.id);toast("已設為預設");}
    else new AlertDialog.Builder(this).setTitle("刪除自訂網站？").setMessage("只刪除網站設定，不會刪除已下載檔案或紀錄。")
     .setNegativeButton("取消",null).setPositiveButton("刪除",(dd,ww)->{
      DownloadSource current=selectedSource();String keep=current==null?"savedock":current.id;
      customSources.remove(src);
      if(src.id.equals(prefs.getString(DEFAULT_SOURCE_KEY,"savedock")))prefs.edit().putString(DEFAULT_SOURCE_KEY,"savedock").apply();
      saveCustomSources();rebuildSources(src.id.equals(keep)?"savedock":keep);
     }).show();
   }).setNegativeButton("返回",(d,w)->showCustomSources()).show();
 }
 private void editCustomSource(DownloadSource existing){
  if(existing==null&&customSources.size()>=30){toast("最多可新增 30 個自訂網站");return;}
  LinearLayout layout=new LinearLayout(this);layout.setOrientation(LinearLayout.VERTICAL);layout.setPadding(dp(16),dp(8),dp(16),dp(8));
  label(layout,"網站名稱",15);
  EditText name=new EditText(this);name.setSingleLine(true);name.setHint("例如：我的素材網站");layout.addView(name);
  label(layout,"網站首頁 HTTPS 網址（不含查詢參數）",15);
  EditText url=new EditText(this);url.setSingleLine(true);url.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_URI);url.setHint("https://example.com/");layout.addView(url);
  if(existing!=null){name.setText(existing.name);url.setText(existing.url);}
  CheckBox makeDefault=new CheckBox(this);makeDefault.setText("設為預設下載來源");layout.addView(makeDefault);
  AlertDialog dialog=new AlertDialog.Builder(this).setTitle(existing==null?"新增自訂網站":"修改自訂網站")
   .setView(layout).setPositiveButton("儲存",null).setNegativeButton("取消",null).create();
  dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
   String n=name.getText().toString().trim(),u;
   if(n.isEmpty()||n.length()>50||n.matches("(?s).*\\p{Cntrl}.*")){name.setError("請輸入 1 至 50 字的網站名稱");return;}
   try{u=validatedSite(url.getText().toString().trim());}
   catch(Exception e){url.setError("請輸入有效的 HTTPS 網站首頁網址");return;}
   for(DownloadSource src:downloadSources)if(src!=existing&&(src.name.equalsIgnoreCase(n)||(!src.url.isEmpty()&&src.url.equalsIgnoreCase(u)))){url.setError("此名稱或網址已存在");return;}
   DownloadSource changed=new DownloadSource(existing==null?"custom-"+UUID.randomUUID().toString():existing.id,n,u);
   if(existing==null)customSources.add(changed);else{int index=customSources.indexOf(existing);if(index<0)return;customSources.set(index,changed);}
   saveCustomSources();
   if(makeDefault.isChecked())prefs.edit().putString(DEFAULT_SOURCE_KEY,changed.id).apply();
   rebuildSources(changed.id);dialog.dismiss();toast("已儲存網站");
  }));
  dialog.show();
 }
 private void openSelectedSource(DownloadSource selected){
  if(selected==null||selected.url.isEmpty()||closing||(task!=null&&!task.isDone()))return;
  if(!authorized.isChecked()){toast("請先確認平台及權利人允許下載及使用");return;}
  final URL input;
  try{input=parse(link.getText().toString());}
  catch(Exception e){toast("請先貼上有效 HTTPS 素材網址");return;}
  if("yt1s".equals(selected.id)&&!youtubeHost(input.getHost())){toast("YT1S 僅供 YouTube 使用，請切換多平台來源");return;}
  final String title=selected.name;
  final String page=selected.url;
  String copy=input.toString();
  if(youtubeHost(input.getHost()))try{copy="https://www.youtube.com/watch?v="+youtubeId(input);}catch(Exception ignored){}
  final String mediaLink=copy;
  new AlertDialog.Builder(this).setTitle("開啟 "+title+" 外部網站？")
   .setMessage("將影片網址複製到剪貼簿，並開啟您選擇的瀏覽器；由您自行決定是否貼上及下載。網站並非本 APP 或來源平台官方服務，安全性及可用性未經驗證。若網站要求登入或註冊，可取消並切換來源。僅下載獲授權的素材，不要登入、提供個資或安裝推薦 APK。下載完成後返回匯入。")
   .setNegativeButton("取消",null).setPositiveButton("複製連結並開啟",(d,w)->{
    try{
     ClipboardManager cm=(ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
     if(cm==null){toast("無法使用剪貼簿");return;}
     cm.setPrimaryClip(ClipData.newPlainText("素材連結",mediaLink));
     launchChosenBrowser(page);
    }catch(Exception e){externalReturnPending=false;toast("無法開啟網站，請切換下載來源或瀏覽器");}
   }).show();
 }
 private void openYoutubeCustomTab(){
  if(task!=null&&!task.isDone()){toast("請先完成目前下載");return;}
  if(!authorized.isChecked()){toast("請先確認平台及權利人允許下載及使用");return;}
  final String canonical;
  try{URL u=parse(link.getText().toString());if(!youtubeHost(u.getHost()))throw new IOException();canonical="https://www.youtube.com/watch?v="+youtubeId(u);}
  catch(Exception e){toast("請先貼上有效 YouTube 單支影片連結");return;}
  new AlertDialog.Builder(this).setTitle("開啟第三方瀏覽器分頁？")
   .setMessage("使用您選擇的瀏覽器開啟 YT1S，由您自行完成網站驗證、貼上網址及操作。僅下載平台及權利人允許的影片。YT1S 安全性及可用性未經驗證，勿登入、提供個資或安裝推薦 APK。返回 APP 後可選取下載好的 MP4。")
   .setNegativeButton("取消",null).setPositiveButton("複製連結並開啟",(d,w)->{
    try{
     ClipboardManager cm=(ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
     if(cm==null){toast("無法使用剪貼簿");return;}
     cm.setPrimaryClip(ClipData.newPlainText("YouTube",canonical));
     launchChosenBrowser(MEDIA_WEB_HOME);
    }catch(Exception e){externalReturnPending=false;toast("無法開啟網站，請切換瀏覽器");}
   }).show();
 }
 private void openEmbeddedYoutube(){
  if(task!=null&&!task.isDone()){toast("請先完成目前下載");return;}
  if(!authorized.isChecked()){toast("請先確認平台及權利人允許下載及使用");return;}
  final String canonical;
  try{URL u=parse(link.getText().toString());if(!youtubeHost(u.getHost()))throw new IOException();canonical="https://www.youtube.com/watch?v="+youtubeId(u);}
  catch(Exception e){toast("請先貼上有效 YouTube 單支影片連結");return;}
  new AlertDialog.Builder(this).setTitle("開啟 APP 內第三方網頁？")
   .setMessage("YT1S 不是 YouTube 官方服務，安全性與可用性未經驗證。只下載平台及權利人允許的影片，不要登入、提供個資或安裝其他 APK。將複製影片網址，請在網頁自行貼上。若網站不相容，可使用外部瀏覽器。")
   .setNegativeButton("取消",null).setPositiveButton("開啟網頁",(d,w)->{
    try{ClipboardManager cm=(ClipboardManager)getSystemService(CLIPBOARD_SERVICE);if(cm!=null)cm.setPrimaryClip(ClipData.newPlainText("YouTube",canonical));showMediaWeb(canonical);}
    catch(Exception e){toast("無法開啟內嵌網頁，請使用外部瀏覽器備用功能");}
   }).show();
 }
 private static boolean embeddedPageAllowed(Uri uri){
  String h=uri.getHost();return "https".equalsIgnoreCase(uri.getScheme())&&h!=null&&(h.equalsIgnoreCase("yt1ss.pro")||h.equalsIgnoreCase("www.yt1ss.pro"))&&(uri.getPort()==-1||uri.getPort()==443)&&uri.getUserInfo()==null;
 }
 private void showMediaWeb(String canonical){
  if(isFinishing()||closing)return;
  if(mediaWebDialog!=null)mediaWebDialog.dismiss();
  android.app.Dialog dialog=new android.app.Dialog(this,android.R.style.Theme_Material_Light_NoActionBar);
  mediaWebDialog=dialog;
  LinearLayout layout=new LinearLayout(this);layout.setOrientation(LinearLayout.VERTICAL);
  label(layout,"APP 內網頁｜YT1S（第三方網站）",17);
  LinearLayout controls=new LinearLayout(this);controls.setOrientation(LinearLayout.HORIZONTAL);layout.addView(controls);
  button(controls,"返回",()->dialog.dismiss());
  button(controls,"複製網址",()->{ClipboardManager cm=(ClipboardManager)getSystemService(CLIPBOARD_SERVICE);if(cm!=null){cm.setPrimaryClip(ClipData.newPlainText("YouTube",canonical));toast("已複製，請長按網頁輸入框貼上");}});
  android.webkit.WebView web=new android.webkit.WebView(this);
  button(controls,"重新整理",()->web.reload());
  button(layout,"外部瀏覽器（備用）",()->{dialog.dismiss();openExternalYoutube();});
  TextView webStatus=label(layout,"請貼上影片網址，再由您自行操作網頁。",14);
  layout.addView(web,new LinearLayout.LayoutParams(-1,0,1f));
  android.webkit.WebSettings settings=web.getSettings();
  settings.setJavaScriptEnabled(true);
  settings.setDomStorageEnabled(true);
  settings.setAllowFileAccess(false);settings.setAllowContentAccess(false);
  settings.setAllowFileAccessFromFileURLs(false);settings.setAllowUniversalAccessFromFileURLs(false);
  settings.setMixedContentMode(android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW);
  settings.setJavaScriptCanOpenWindowsAutomatically(false);settings.setSupportMultipleWindows(false);
  settings.setGeolocationEnabled(false);settings.setSafeBrowsingEnabled(true);
  android.webkit.CookieManager.getInstance().setAcceptThirdPartyCookies(web,false);
  web.setWebChromeClient(new android.webkit.WebChromeClient());
  web.setWebViewClient(new android.webkit.WebViewClient(){
   @Override public boolean shouldOverrideUrlLoading(android.webkit.WebView view,android.webkit.WebResourceRequest request){
    Uri uri=request.getUrl();
    if(!request.isForMainFrame())return !"https".equalsIgnoreCase(uri.getScheme());
    if(embeddedPageAllowed(uri))return false;
    webStatus.setText("已停止跨網站跳轉。如網頁下載不相容，請使用外部瀏覽器。");
    return true;
   }
   @Override public void onReceivedError(android.webkit.WebView view,android.webkit.WebResourceRequest request,android.webkit.WebResourceError error){
    if(request.isForMainFrame())webStatus.setText("網頁載入失敗，可使用外部瀏覽器。");
   }
   @Override public void onPageFinished(android.webkit.WebView view,String url){
    if(!embeddedPageAllowed(Uri.parse(url))){view.stopLoading();webStatus.setText("非允許的網站頁面");}
   }
  });
  web.setDownloadListener((url,agent,disposition,mime,len)->{
   if(!dialog.isShowing()||closing)return;
   String guessed=android.webkit.URLUtil.guessFileName(url,disposition,mime);
   final URL file;
   try{
    file=publicSyntax(new URL(url));
    if(!"video/mp4".equalsIgnoreCase(mime)&&!guessed.toLowerCase(Locale.ROOT).endsWith(".mp4"))throw new IOException();
    if(len>MAX_VIDEO)throw new IOException();
   }catch(Exception e){webStatus.setText("只支援網站直接提供的 HTTPS MP4 檔案（500 MB 內）；其他格式請用外部瀏覽器。");return;}
   new AlertDialog.Builder(this).setTitle("儲存網頁提供的 MP4？")
    .setMessage("來源網域："+file.getHost()+"\n只讀取網站提供的直接檔案，不傳送登入資料或破解限制。請確認有權下載。")
    .setNegativeButton("取消",null).setPositiveButton("下載並儲存",(d,w)->{
     dialog.dismiss();downloadWebFile(file);
    }).show();
  });
  dialog.setContentView(layout);
  dialog.setOnDismissListener(d->{web.stopLoading();web.setDownloadListener(null);layout.removeView(web);web.destroy();if(mediaWebDialog==dialog)mediaWebDialog=null;});
  dialog.show();
  web.loadUrl(MEDIA_WEB_HOME);
 }
 private void downloadWebFile(URL file){
  if(closing||!authorized.isChecked()||(task!=null&&!task.isDone()))return;
  diagnostic="TEST90｜內嵌網頁提供的直接 MP4\n來源："+file.getHost();
  download.setEnabled(false);progress.setVisibility(View.VISIBLE);progress.setIndeterminate(true);state.setText("正在驗證網頁提供的 MP4…");
  task=worker.submit(()->{
   try{
    WallpaperMedia.Item item=saveConnection(genericConnect(file),"video",null);
    runOnUiThread(()->{if(closing)return;append(item,true);refreshHistory();state.setText("已下載並儲存："+item.name);
     new AlertDialog.Builder(this).setTitle("影片下載完成").setItems(new String[]{"加入主畫面動態桌布","加入鎖定畫面動態桌布","只保留下載紀錄"},(d,w)->{if(w<2)addWallpaper(item,w);}).show();
    });
   }catch(Exception e){diagnostic+="\n結果：未完成（"+e.getClass().getSimpleName()+"）";runOnUiThread(()->{if(!closing)state.setText("網頁檔案無法直接儲存，請使用外部瀏覽器下載後快速匯入。");});}
   finally{runOnUiThread(()->{if(!closing){download.setEnabled(true);progress.setVisibility(View.GONE);}});}
  });
 }
 private boolean isYoutubeInput(){
  try{return youtubeHost(parse(link.getText().toString()).getHost());}catch(Exception e){return false;}
 }
 private void updateDownloadButtons(){
  if(download==null||directYoutubeButton==null||link==null)return;
  boolean yt=isYoutubeInput();
  DownloadSource selected=selectedSource();
  if(selected==null)return;
  boolean external=!selected.url.isEmpty();
  boolean builtin="builtin".equals(selected.id);
  download.setText(external?"開啟 "+selected.name+" 下載網頁":yt&&builtin?"內建下載（YouTube 不支援）":yt?"YouTube 影片下載（瀏覽器分頁）":"解析並下載");
  if(sourceHelp!=null)sourceHelp.setText(external?"在選擇的瀏覽器貼上網址並選擇格式。外部網站的語言、支援範圍與服務可用性由該網站決定；下載後返回匯入。":yt&&builtin?"內建下載器目前不支援 YouTube；請切換來源。":yt?"YouTube 使用原有的 YT1S 瀏覽器分頁，不支援直接內建下載。":"使用原本內建素材下載器（僅公開且可直接取得的檔案）。");
  directYoutubeButton.setVisibility(View.GONE);
  youtubeQualityLabel.setVisibility(View.GONE);youtubeQuality.setVisibility(View.GONE);youtubeSilent.setVisibility(View.GONE);
  kinds.setVisibility(yt||external?View.GONE:View.VISIBLE);
  youtubeHelp.setVisibility(yt&&!external?View.VISIBLE:View.GONE);
  if(externalBrowserButton!=null)externalBrowserButton.setVisibility(View.GONE);
  int visibility=(external||(yt&&"auto".equals(selected.id)))?View.VISIBLE:View.GONE;
  if(browserLabel!=null)browserLabel.setVisibility(visibility);
  if(browserChoice!=null)browserChoice.setVisibility(visibility);
  if(browserHelp!=null)browserHelp.setVisibility(visibility);
  if(browserGuide!=null)browserGuide.setVisibility(visibility);
 }
 private void showImportOptions(){
  new AlertDialog.Builder(this).setTitle("匯入影片／照片／GIF")
   .setItems(new String[]{"從手機相簿選取影片 MP4","從手機相簿選取照片／GIF","從檔案資料夾選取（備用）"},(d,w)->{
    if(w==0)pickVideoGallery();else if(w==1)pickImageGallery();else pickMedia(false);
   }).setNegativeButton("取消",null).show();
 }
 private void pickImageGallery(){
  if(Build.VERSION.SDK_INT>=33){
   try{
    Intent i=new Intent(MediaStore.ACTION_PICK_IMAGES);
    i.setType("image/*");i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
    startActivityForResult(i,665);return;
   }catch(Exception ignored){}
  }
  Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);i.setType("image/*");
  i.putExtra(Intent.EXTRA_MIME_TYPES,new String[]{"image/jpeg","image/png","image/webp","image/gif"});
  i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
  try{startActivityForResult(i,665);}catch(Exception e){toast("無法開啟照片選擇器");}
 }
 private void pickVideoGallery(){
  if(Build.VERSION.SDK_INT>=33){
   try{
    Intent i=new Intent(MediaStore.ACTION_PICK_IMAGES);
    i.setType("video/mp4");
    i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
    startActivityForResult(i,664);return;
   }catch(Exception ignored){}
  }
  pickMedia(true);
 }
 private void pickMedia(boolean videoOnly){
  Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);
  i.addCategory(Intent.CATEGORY_OPENABLE);
  i.setType(videoOnly?"video/mp4":"*/*");
  if(!videoOnly)i.putExtra(Intent.EXTRA_MIME_TYPES,new String[]{"video/mp4","image/jpeg","image/png","image/webp","image/gif"});
  i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
  if(videoOnly&&Build.VERSION.SDK_INT>=26){
   i.putExtra(android.provider.DocumentsContract.EXTRA_INITIAL_URI,android.provider.DocumentsContract.buildRootUri("com.android.providers.downloads.documents","downloads"));
  }
  try{startActivityForResult(i,videoOnly?663:662);}catch(Exception e){toast("無法開啟檔案選擇器");}
 }
 @Override protected void onSaveInstanceState(Bundle out){
  out.putBoolean("externalReturnPending",externalReturnPending);
  if(link!=null)out.putString("mediaLink",link.getText().toString());
  super.onSaveInstanceState(out);
 }
 @Override protected void onResume(){
  super.onResume();
  if(externalReturnPending){
   externalReturnPending=false;
   if(state!=null)state.setText("已返回 APP。若影片已下載完成，請選取 MP4 匯入。");
   new AlertDialog.Builder(this).setTitle("影片已下載完成？")
    .setMessage("請先確認瀏覽器已顯示下載完成。可從手機影片相簿選取；若找不到，可到瀏覽器下載內容，按影片的分享按鈕，選擇本 APP 匯入檔案。")
    .setPositiveButton("從相簿選取",(d,w)->pickVideoGallery()).setNeutralButton("下載資料夾",(d,w)->pickMedia(true)).setNegativeButton("稍後匯入",null).show();
  }
 }
 private void handleSharedMedia(Intent intent){
  if(intent==null||!Intent.ACTION_SEND.equals(intent.getAction()))return;
  String type=intent.getType();
  if(type==null||!(type.startsWith("video/")||type.startsWith("image/")))return;
  Uri u;
  try{
   if(Build.VERSION.SDK_INT>=33)u=intent.getParcelableExtra(Intent.EXTRA_STREAM,Uri.class);
   else u=intent.getParcelableExtra(Intent.EXTRA_STREAM);
   if(u==null&&intent.getClipData()!=null&&intent.getClipData().getItemCount()==1)u=intent.getClipData().getItemAt(0).getUri();
  }catch(Exception e){toast("無法讀取分享檔案");return;}
  if(u==null||!"content".equals(u.getScheme())){toast("請分享手機中的實際影片或照片檔案");return;}
  final Uri source=u;
  new AlertDialog.Builder(this).setTitle("匯入分享的媒體？").setMessage("將所選影片或照片複製到本 APP 的相簿資料夾，加入下載紀錄。原始檔案會保留。僅匯入您有權使用的素材。")
   .setPositiveButton("匯入",(d,w)->importSharedCopy(source)).setNegativeButton("取消",null).show();
 }
 private void importSharedCopy(Uri source){
  if(closing||source==null||!"content".equals(source.getScheme())){toast("無法讀取此來源");return;}
  if(task!=null&&!task.isDone()){toast("請先完成目前下載");return;}
  diagnostic="TEST90｜本機媒體匯入";download.setEnabled(false);progress.setVisibility(View.VISIBLE);progress.setIndeterminate(true);
  state.setText("正在匯入媒體副本…");
  task=worker.submit(()->{
   File temp=null;
   try{
    temp=File.createTempFile("import_",".part",getCacheDir());
    String ext,kind;
    try(InputStream in=getContentResolver().openInputStream(source);OutputStream out=new FileOutputStream(temp)){
     if(in==null)throw new IOException("無法開啟分享檔案");
     byte[] h=new byte[16];int n=0,k;while(n<h.length&&(k=in.read(h,n,h.length-n))>0)n+=k;
     ext=sniff(h,n);if(ext.isEmpty())throw new IOException("不支援的媒體格式");
     kind=kindForExt(ext);long limit="video".equals(kind)?MAX_VIDEO:MAX_IMAGE,total=n;
     out.write(h,0,n);byte[] buf=new byte[65536];
     while((k=in.read(buf))!=-1){if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();total+=k;if(total>limit)throw new IOException("素材超過大小上限");out.write(buf,0,k);}
    }
    if("video".equals(kind)){
     android.media.MediaMetadataRetriever r=new android.media.MediaMetadataRetriever();
     try{r.setDataSource(temp.getAbsolutePath());if(metadataNumber(r,android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)<=0||metadataNumber(r,android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)<=0)throw new IOException("不是有效的 MP4 影片");}
     finally{try{r.release();}catch(Exception ignored){}}
    }
    WallpaperMedia.Item item=publishDownloaded(temp,ext,kind);
    runOnUiThread(()->{if(closing)return;append(item,true);refreshHistory();state.setText("已匯入副本："+item.name+"（原始檔保留）");if("video".equals(item.kind))showImportedVideo(item);});
   }catch(Exception e){diagnostic+="\n本機匯入未完成："+e.getClass().getSimpleName();runOnUiThread(()->{if(!closing)state.setText("匯入未完成："+(e instanceof InterruptedIOException?"已取消":"無法讀取或格式不相容"));});}
   finally{if(temp!=null)temp.delete();runOnUiThread(()->{if(!closing){download.setEnabled(true);progress.setVisibility(View.GONE);}});}
  });
 }
 private TextView label(LinearLayout root,String text,int sp){TextView t=new TextView(this);t.setText(text);t.setTextSize(sp);t.setPadding(0,dp(6),0,dp(6));root.addView(t);return t;}
 private Button button(LinearLayout root,String title,Runnable action){Button b=new Button(this);b.setText(title);b.setAllCaps(false);root.addView(b);b.setOnClickListener(v->action.run());styleSettings(b);return b;}
 private void toast(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
 @Override protected void onActivityResult(int request,int result,Intent data){
  super.onActivityResult(request,result,data);if((request!=662&&request!=663&&request!=664&&request!=665)||result!=RESULT_OK||data==null||data.getData()==null)return;
  Uri u=data.getData();String mime=getContentResolver().getType(u);
  String kind="video/mp4".equals(mime)?"video":"image/gif".equals(mime)?"gif":mime!=null&&mime.matches("image/(jpeg|png|webp)")?"image":null;
  if(kind==null||((request==663||request==664)&&!"video".equals(kind))||(request==665&&"video".equals(kind))){toast("請選擇相容的 MP4、JPG、PNG、WEBP 或 GIF");return;}
  try{getContentResolver().takePersistableUriPermission(u,Intent.FLAG_GRANT_READ_URI_PERMISSION);}catch(SecurityException ex){new AlertDialog.Builder(this).setTitle("匯入媒體副本？").setMessage("這個來源無法提供長期讀取權限。可將所選檔案複製到本 APP 的相簿資料夾，原始檔會保留。").setPositiveButton("複製並匯入",(d,w)->importSharedCopy(u)).setNegativeButton("取消",null).show();return;}
  String name="匯入素材";
  try(Cursor c=getContentResolver().query(u,new String[]{android.provider.OpenableColumns.DISPLAY_NAME},null,null,null)){if(c!=null&&c.moveToFirst())name=c.getString(0);}catch(Exception ignored){}
  WallpaperMedia.Item item=new WallpaperMedia.Item(u.toString(),name,kind);
  boolean known=false;JSONArray old=records();for(int j=0;j<old.length();j++){JSONObject o=old.optJSONObject(j);if(o!=null&&item.uri.equals(o.optString("uri"))){known=true;break;}}
  if(!known)append(item,false);
  refreshHistory();state.setText((known?"已存在於紀錄：":"已匯入：")+name);
  if("video".equals(kind))showImportedVideo(item);
 }
 private static final Pattern PIN_ID=Pattern.compile("^/pin/(?:[^/]*--)?([0-9]+)/?$");
 private static final Pattern SCRIPT=Pattern.compile("<script\\b[^>]*>(.*?)</script\\s*>",Pattern.CASE_INSENSITIVE|Pattern.DOTALL);
 private static String pinId(URL u){Matcher m=PIN_ID.matcher(u.getPath());return m.find()?m.group(1):"";}
 private static final class VideoScan {
  int matched, mp4, hls, parsed, invalid, blocked;
  long bestArea=-1;URL best;
  void add(JSONObject entry){
   for(String k:new String[]{"url","contentUrl","content_url","videoUrl","video_url"}){
    String raw=entry.optString(k,"");if(raw.isEmpty())continue;
    if(raw.toLowerCase(Locale.ROOT).contains(".m3u8")){hls++;continue;}
    URL u=candidate(raw,"video");if(u==null)continue;
    mp4++;long area=(long)Math.max(0,entry.optInt("width",0))*Math.max(0,entry.optInt("height",0));
    if(area>bestArea){best=u;bestArea=area;}
   }
  }
 }
 private static boolean downloadDisabled(JSONObject o){
  for(String k:new String[]{"is_downloadable","isDownloadable","allow_download","allowDownload","video_download_enabled","videoDownloadEnabled","isVideoDownloadEnabled","is_video_download_enabled"}){
   if(o.has(k)&&Boolean.FALSE.equals(o.opt(k)))return true;
  }
  return false;
 }
 private static boolean samePinId(String value,String id){return id.equals(value)||("Pin:"+id).equals(value);}
 private static void scanRenditions(Object value,VideoScan scan,int depth,int[] budget){
  if(depth>18||--budget[0]<0||Thread.currentThread().isInterrupted())return;
  if(value instanceof JSONObject){JSONObject o=(JSONObject)value;
   if(downloadDisabled(o)){scan.blocked++;return;}scan.add(o);
   Iterator<String> keys=o.keys();while(keys.hasNext()&&budget[0]>0){String k=keys.next();Object child=o.opt(k);if(child instanceof JSONObject||child instanceof JSONArray)scanRenditions(child,scan,depth+1,budget);}
  }else if(value instanceof JSONArray){JSONArray a=(JSONArray)value;for(int i=0;i<a.length()&&budget[0]>0;i++)scanRenditions(a.opt(i),scan,depth+1,budget);}
  else if(value instanceof String){String raw=(String)value;URL u=candidate(raw,"video");if(u!=null){scan.mp4++;if(scan.best==null){scan.best=u;scan.bestArea=0;}}else if(raw.toLowerCase(Locale.ROOT).contains(".m3u8"))scan.hls++;}
 }
 private static void scanVideoFields(Object value,VideoScan scan,int depth,int[] budget){
  if(depth>16||--budget[0]<0||Thread.currentThread().isInterrupted())return;
  if(value instanceof JSONObject){JSONObject o=(JSONObject)value;if(downloadDisabled(o)){scan.blocked++;return;}
   for(String k:new String[]{"video_list","videoList","video_urls","videoUrls","videoList1080P","videoList720P","videoListMobile","video_list_1080p","video_list_720p","video_list_mobile"}){
    if(o.has(k))scanRenditions(o.opt(k),scan,0,budget);
   }
   for(String k:new String[]{"videos","video","videoData","video_data","story_pin_data","storyPinData","pages","blocks"}){
    if(o.has(k))scanVideoFields(o.opt(k),scan,depth+1,budget);
   }
   if(depth>0)scan.add(o);
  }else if(value instanceof JSONArray){JSONArray a=(JSONArray)value;for(int i=0;i<a.length()&&budget[0]>0;i++)scanVideoFields(a.opt(i),scan,depth+1,budget);}
 }
 private static void exactPinVideo(Object value,String id,int depth,int[] budget,VideoScan scan){
  if(depth>60||--budget[0]<0||Thread.currentThread().isInterrupted())return;
  if(value instanceof JSONObject){JSONObject o=(JSONObject)value;
   if(samePinId(o.optString("id",""),id)||samePinId(o.optString("pin_id",""),id)||samePinId(o.optString("pinId",""),id)||samePinId(o.optString("__id",""),id)){
    scan.matched++;if(downloadDisabled(o)){scan.blocked++;return;}scanVideoFields(o,scan,0,budget);
   }
   Iterator<String> keys=o.keys();while(keys.hasNext()&&budget[0]>0){String key=keys.next();Object child=o.opt(key);
    if(samePinId(key,id)&&child instanceof JSONObject){scan.matched++;scanVideoFields(child,scan,0,budget);}
    exactPinVideo(child,id,depth+1,budget,scan);
   }
  }else if(value instanceof JSONArray){JSONArray a=(JSONArray)value;for(int i=0;i<a.length()&&budget[0]>0;i++)exactPinVideo(a.opt(i),id,depth+1,budget,scan);}
  else if(value instanceof String&&depth<20){String raw=((String)value).trim();if(raw.contains(id)&&(raw.startsWith("{")||raw.startsWith("["))){try{exactPinVideo(new JSONTokener(raw).nextValue(),id,depth+1,budget,scan);}catch(JSONException ignored){}}}
 }
 private URL embeddedVideo(String html,String id)throws IOException{
  if(id.isEmpty())return null;Matcher m=SCRIPT.matcher(html);int[] budget={300000};VideoScan scan=new VideoScan();
  while(m.find()&&budget[0]>0&&!Thread.currentThread().isInterrupted()){
   String raw=m.group(1).trim();if(!raw.contains(id))continue;
   if(!(raw.startsWith("{")||raw.startsWith("[")))continue;
   try{Object data=new JSONTokener(raw).nextValue();scan.parsed++;exactPinVideo(data,id,0,budget,scan);}catch(JSONException ignored){scan.invalid++;}
  }
  diagnostic+="\n符合 Pin 的 JSON 物件："+scan.matched+"\n已解析 JSON 區塊："+scan.parsed+"\nJSON 格式錯誤："+scan.invalid
    +"\n對應 Pin 的 MP4 候選："+scan.mp4+"\n對應 Pin 的 HLS 候選："+scan.hls+"\n明確禁止下載欄位："+scan.blocked;
  if(scan.blocked>0)throw new IOException("來源資料含禁止下載設定，請使用原始 Pin 提供的儲存方式");
  return scan.best;
 }
 private static final class GifScan {
  int matched,parsed,invalid,blocked,found;
  int bestScore=-1;long bestArea=-1;URL best;
  void add(String raw,int score,long area){
   URL u=candidate(raw,"gif");if(u==null)return;found++;
   if(score>bestScore||(score==bestScore&&area>bestArea)){best=u;bestScore=score;bestArea=area;}
  }
 }
 private static void gifImageFields(Object value,GifScan scan,int priority,int depth,int[] budget){
  if(depth>12||--budget[0]<0||Thread.currentThread().isInterrupted())return;
  if(value instanceof JSONObject){JSONObject o=(JSONObject)value;
   if(downloadDisabled(o)){scan.blocked++;return;}
   long area=(long)Math.max(0,o.optInt("width",0))*Math.max(0,o.optInt("height",0));
   for(String k:new String[]{"url","src","contentUrl","content_url","imageUrl","image_url","gifUrl","gif_url","originalUrl","original_url"})scan.add(o.optString(k,""),priority,area);
   Iterator<String> keys=o.keys();while(keys.hasNext()&&budget[0]>0){String k=keys.next();Object child=o.opt(k);
    if(child instanceof JSONObject||child instanceof JSONArray){
     boolean original=k.equalsIgnoreCase("orig")||k.equalsIgnoreCase("original")||k.equalsIgnoreCase("originals");
     gifImageFields(child,scan,original?Math.max(100,priority):priority,depth+1,budget);
    }else if(child instanceof String&&(k.equalsIgnoreCase("orig")||k.equalsIgnoreCase("original")||k.matches("[0-9]+x[0-9]*")))scan.add((String)child,k.matches("[0-9]+x[0-9]*")?priority:100,0);
   }
  }else if(value instanceof JSONArray){JSONArray a=(JSONArray)value;for(int i=0;i<a.length()&&budget[0]>0;i++)gifImageFields(a.opt(i),scan,priority,depth+1,budget);}
  else if(value instanceof String)scan.add((String)value,priority,0);
 }
 private static void scanPinGif(JSONObject o,GifScan scan,int[] budget){
  scan.matched++;if(downloadDisabled(o)){scan.blocked++;return;}
  for(String k:new String[]{"gif_url","gifUrl","original_image_url","originalImageUrl","original_url","originalUrl","link","source_url","sourceUrl"})scan.add(o.optString(k,""),100,0);
  for(String k:new String[]{"images","image","imageData","image_data","imageSpec","image_spec","image_url","imageUrl","gif","animated_image","animatedImage","original_image","originalImage","image_list","imageList"}){
   if(o.has(k))gifImageFields(o.opt(k),scan,k.startsWith("original")?100:10,0,budget);
  }
 }
 private static void exactPinGif(Object value,String id,int depth,int[] budget,GifScan scan){
  if(depth>60||--budget[0]<0||Thread.currentThread().isInterrupted())return;
  if(value instanceof JSONObject){JSONObject o=(JSONObject)value;
   if(samePinId(o.optString("id",""),id)||samePinId(o.optString("pin_id",""),id)||samePinId(o.optString("pinId",""),id)||samePinId(o.optString("__id",""),id))scanPinGif(o,scan,budget);
   Iterator<String> keys=o.keys();while(keys.hasNext()&&budget[0]>0){String k=keys.next();Object child=o.opt(k);
    if(samePinId(k,id)&&child instanceof JSONObject)scanPinGif((JSONObject)child,scan,budget);
    exactPinGif(child,id,depth+1,budget,scan);
   }
  }else if(value instanceof JSONArray){JSONArray a=(JSONArray)value;for(int i=0;i<a.length()&&budget[0]>0;i++)exactPinGif(a.opt(i),id,depth+1,budget,scan);}
  else if(value instanceof String&&depth<20){String raw=((String)value).trim();if(raw.contains(id)&&(raw.startsWith("{")||raw.startsWith("["))){try{exactPinGif(new JSONTokener(raw).nextValue(),id,depth+1,budget,scan);}catch(JSONException ignored){}}}
 }
 private URL embeddedGif(String html,String id)throws IOException{
  if(id.isEmpty())return null;Matcher m=SCRIPT.matcher(html);int[] budget={300000};GifScan scan=new GifScan();
  while(m.find()&&budget[0]>0&&!Thread.currentThread().isInterrupted()){
   String raw=m.group(1).trim();if(!raw.contains(id)||!(raw.startsWith("{")||raw.startsWith("[")))continue;
   try{Object data=new JSONTokener(raw).nextValue();scan.parsed++;exactPinGif(data,id,0,budget,scan);}catch(JSONException ignored){scan.invalid++;}
  }
  diagnostic+="\nGIF：符合 Pin 的 JSON 物件："+scan.matched+"\nGIF：已解析／錯誤 JSON："+scan.parsed+"／"+scan.invalid
    +"\n對應 Pin 的 GIF 候選："+scan.found+"\n明確禁止下載欄位："+scan.blocked;
  if(scan.blocked>0)throw new IOException("來源資料含禁止下載設定，請使用原始 Pin 提供的儲存方式");
  return scan.best;
 }
 private static boolean pinHost(String host){String h=host.toLowerCase(Locale.ROOT);return h.equals("pin.it")||h.equals("pinterest.com")||h.endsWith(".pinterest.com")||h.equals("pinterest.tw")||h.endsWith(".pinterest.tw");}
 private static boolean mediaHost(String host){String h=host.toLowerCase(Locale.ROOT);return h.equals("pinimg.com")||h.endsWith(".pinimg.com");}
 private static URL check(URL u,boolean mediaOnly)throws IOException{
  if(!"https".equalsIgnoreCase(u.getProtocol())||u.getUserInfo()!=null||(u.getPort()!=-1&&u.getPort()!=443)||u.getHost().isEmpty()||!(mediaHost(u.getHost())||(!mediaOnly&&pinHost(u.getHost()))))throw new IOException("僅支援 Pinterest HTTPS 公開連結");
  return u;
 }
 private static URL parse(String raw)throws IOException{Matcher m=LINK.matcher(raw.trim());if(!m.find())throw new IOException("請貼上有效 HTTPS 連結");String s=m.group().replaceAll("[)\\]，。；、]+$","");return publicSyntax(new URL(s));}
 private HttpURLConnection connect(URL u,boolean mediaOnly)throws IOException{return connect(u,mediaOnly,false);}
 private HttpURLConnection connect(URL u,boolean mediaOnly,boolean fresh)throws IOException{
  for(int i=0;i<(fresh?10:6);i++){check(u,mediaOnly);if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
   HttpURLConnection c=(HttpURLConnection)u.openConnection();active=c;c.setConnectTimeout(15000);c.setReadTimeout(20000);c.setInstanceFollowRedirects(false);if(fresh){c.setUseCaches(false);c.setRequestProperty("Cache-Control","no-cache");}c.setRequestProperty("User-Agent","Mozilla/5.0 (Android)");c.setRequestProperty("Accept",mediaOnly?"video/mp4,image/*":"text/html,application/xhtml+xml");
   int status;try{status=c.getResponseCode();}catch(IOException ex){c.disconnect();throw ex;}
   if(!mediaOnly)diagnostic += "\nHTTP "+status+"｜"+u.getHost()+"｜"+(pinId(u).isEmpty()?"非標準 Pin 路徑":"Pin ID "+pinId(u));
   if(status>=300&&status<400){String loc=c.getHeaderField("Location");c.disconnect();if(loc==null)throw new IOException("無效的轉址");u=new URL(u,loc);continue;}
   if(status!=200){c.disconnect();throw new IOException("來源暫時無法存取（HTTP "+status+"）");}return c;
  }throw new IOException("轉址次數過多");
 }
 private static String decoded(String v){return Html.fromHtml(v,Html.FROM_HTML_MODE_LEGACY).toString().trim();}
 private static String kindOf(URL u){String p=u.getPath().toLowerCase(Locale.ROOT);if(p.endsWith(".mp4"))return "video";if(p.endsWith(".gif"))return "gif";if(p.matches(".*\\.(jpg|jpeg|png|webp)$"))return "image";return "";}
 private static URL candidate(String value,String kind){try{URL u=check(new URL(decoded(value)),true);return kind.equals(kindOf(u))?u:null;}catch(Exception ignored){return null;}}
 private static URL ldCandidate(Object node,String kind,int depth){
  if(depth>10)return null;
  if(node instanceof JSONObject){JSONObject o=(JSONObject)node;Object type=o.opt("@type");if("video".equals(kind)&&("VideoObject".equals(type)||String.valueOf(type).contains("VideoObject"))){URL u=candidate(o.optString("contentUrl",""),kind);if(u!=null)return u;}if(!"video".equals(kind)&&"ImageObject".equals(type)){URL u=candidate(o.optString("contentUrl",""),kind);if(u!=null)return u;}
   for(String key:new String[]{"@graph","mainEntity","video","image"}){URL u=ldCandidate(o.opt(key),kind,depth+1);if(u!=null)return u;}
  }else if(node instanceof JSONArray){JSONArray a=(JSONArray)node;for(int i=0;i<a.length();i++){URL u=ldCandidate(a.opt(i),kind,depth+1);if(u!=null)return u;}}return null;
 }
 private static int countToken(String text,String token){int n=0,pos=0;while((pos=text.indexOf(token,pos))>=0){n++;pos+=token.length();}return n;}
 private void inspectPage(String html,URL url,String contentType){
  String lower=html.toLowerCase(Locale.ROOT);int scripts=0,jsonScripts=0;Matcher m=SCRIPT.matcher(html);
  while(m.find()){scripts++;String t=m.group(1).trim();if(t.startsWith("{")||t.startsWith("["))jsonScripts++;}
  String id=pinId(url);
  diagnostic+="\n網頁類型："+contentType+"\n網頁長度："+html.length()+" 字元"
   +"\nPin ID："+(id.isEmpty()?"未取得":id)
   +"\nScript / JSON 區塊："+scripts+" / "+jsonScripts
   +"\nGIF 字樣："+countToken(lower,".gif")
   +"\nMP4 字樣："+countToken(lower,".mp4")
   +"\nM3U8 字樣："+countToken(lower,".m3u8")
   +"\nvideo_list 字樣："+countToken(lower,"video_list")
   +"\n登入路徑："+(url.getPath().toLowerCase(Locale.ROOT).contains("login")?"是":"否")
   +"\n說明：字樣數量不代表該素材可下載；未收集帳號、Cookie、完整網址或網頁原文。";
 }
 private static final class RetryablePinException extends IOException{
  RetryablePinException(String message){super(message);}
 }
 private static final Pattern LINK_TAG=Pattern.compile("<link\\b[^>]*>",Pattern.CASE_INSENSITIVE);
 private static Map<String,String> attrs(String tag){
  Map<String,String> a=new HashMap<>();Matcher m=ATTR.matcher(tag);
  while(m.find())a.put(m.group(1).toLowerCase(Locale.ROOT),m.group(3));return a;
 }
 private static String officialPinId(URL base,String raw){
  if(raw==null||raw.isEmpty())return "";
  try{URL u=check(new URL(base,decoded(raw)),false);return pinHost(u.getHost())?pinId(u):"";}catch(Exception e){return "";}
 }
 // Only inspect actual head tags. Ignore markup embedded in scripts,
 // comments, templates, or recommendation content.
 private static String pageHead(String html){
  String lower=html.toLowerCase(Locale.ROOT);
  int begin=lower.indexOf("<head");
  if(begin<0)return "";
  int open=html.indexOf('>',begin),end=lower.indexOf("</head",begin);
  if(open<0||end<open)return "";
  String head=html.substring(open+1,end);
  return head.replaceAll("(?is)<!--.*?-->|<(script|style|template|noscript)\\b[^>]*>.*?</\\1\\s*>","");
 }
 private static final class PinIdentity{
  String finalId="", canonicalId="", ogId="";
  boolean conflict;
  String selected(){return !finalId.isEmpty()?finalId:conflict?"":!canonicalId.isEmpty()?canonicalId:ogId;}
 }
 private static PinIdentity identifyPin(String html,URL base){
  PinIdentity result=new PinIdentity();result.finalId=pinId(base);
  Set<String> ids=new HashSet<>();
  String head=pageHead(html);Matcher links=LINK_TAG.matcher(head);
  while(links.find()){
   Map<String,String> a=attrs(links.group());String rel=a.get("rel");
   if(rel!=null&&Arrays.asList(rel.toLowerCase(Locale.ROOT).split("\\s+")).contains("canonical")){
    String id=officialPinId(base,a.get("href"));if(!id.isEmpty()){ids.add(id);if(result.canonicalId.isEmpty())result.canonicalId=id;}
   }
  }
  Matcher meta=META.matcher(head);
  while(meta.find()){
   Map<String,String> a=attrs(meta.group());if("og:url".equalsIgnoreCase(a.get("property"))||"og:url".equalsIgnoreCase(a.get("name"))){
    String id=officialPinId(base,a.get("content"));if(!id.isEmpty()){ids.add(id);if(result.ogId.isEmpty())result.ogId=id;}
   }
  }
  if(!result.finalId.isEmpty())ids.add(result.finalId);
  result.conflict=ids.size()>1;return result;
 }
 private static String idLabel(String id){return id.isEmpty()?"未取得":id;}
 private URL findPageMedia(String html,String id,String kind,boolean exactOnly)throws IOException{
  if("video".equals(kind)){showState("正在檢查 Pin 內嵌影片資料…",-1);URL u=embeddedVideo(html,id);if(u!=null)return u;}
  if("gif".equals(kind)){showState("正在檢查 Pin 原始 GIF 圖片資料…",-1);URL u=embeddedGif(html,id);if(u!=null)return u;}
  if(exactOnly)return null;
  Matcher m=META.matcher(pageHead(html));
  while(m.find()){Map<String,String> a=attrs(m.group());String property=a.get("property");if(property==null)property=a.get("name");if(property==null)continue;property=property.toLowerCase(Locale.ROOT);String value=a.get("content");if(value==null)continue;
   boolean matches="video".equals(kind)?(property.startsWith("og:video")||property.equals("twitter:player:stream")):(property.startsWith("og:image")||property.equals("twitter:image"));
   if(matches){URL u=candidate(value,kind);if(u!=null)return u;}
  }
  Matcher json=LD.matcher(html);while(json.find()){try{Object data=new JSONTokener(json.group(1)).nextValue();URL u=ldCandidate(data,kind,0);if(u!=null)return u;}catch(JSONException ignored){}}
  return null;
 }
 private URL resolve(URL input,String kind)throws IOException{return resolve(input,kind,false);}
 private URL resolve(URL input,String kind,boolean canonicalFollowed)throws IOException{
  boolean auto="auto".equals(kind),fresh=auto||"gif".equals(kind);
  if(mediaHost(input.getHost())){if((auto&&!kindOf(input).isEmpty())||kind.equals(kindOf(input)))return input;throw new IOException("連結格式與所選素材類型不符");}
  HttpURLConnection c=connect(input,false,fresh);URL finalUrl=c.getURL();String html;
  try{
   if(mediaHost(finalUrl.getHost())){if((auto&&!kindOf(finalUrl).isEmpty())||kind.equals(kindOf(finalUrl)))return finalUrl;throw new IOException("轉址素材格式不符");}
   String contentType=c.getContentType();if(contentType==null||!contentType.toLowerCase(Locale.ROOT).contains("html"))throw new IOException("來源不是公開 Pin 網頁");
   String path=finalUrl.getPath().toLowerCase(Locale.ROOT);if(fresh&&(path.contains("/login")||path.contains("/signup")||path.contains("/auth/")))throw new IOException("來源需要登入，請使用 Pinterest 官方下載功能");
   ByteArrayOutputStream out=new ByteArrayOutputStream();
   try(InputStream in=c.getInputStream()){byte[] buf=new byte[16384];int n;while((n=in.read(buf))!=-1){if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();if(out.size()+n>8*1024*1024)throw new IOException("網頁過大，請改用直接素材連結");out.write(buf,0,n);}}
   html=new String(out.toByteArray(),StandardCharsets.UTF_8);inspectPage(html,finalUrl,contentType);
  }finally{c.disconnect();active=null;}
  String id=pinId(finalUrl);boolean exactOnly=false;
  if(fresh){
   PinIdentity identity=identifyPin(html,finalUrl);id=identity.selected();exactOnly=identity.conflict;
   diagnostic+="\n轉址 Pin ID："+idLabel(identity.finalId)+"\nCanonical Pin ID："+idLabel(identity.canonicalId)+"\nOG Pin ID："+idLabel(identity.ogId)
    +"\n正式 Pin ID："+idLabel(id)+"\n網址資料衝突："+(identity.conflict?"是":"否");
   if(id.isEmpty())throw new RetryablePinException("無法確認原始 Pin 網址；請從原始 Pin 複製連結，或使用官方下載圖片後匯入。");
   // Preserve explicit Pin identity. Never use another Pin's metadata as a fallback.
   String requestedId=pinId(input);
   if(!requestedId.isEmpty()&&!requestedId.equals(id))throw new RetryablePinException("原始 Pin 與轉址的 Pin 不一致，請使用官方下載圖片後匯入。");
   if(identity.finalId.isEmpty()&&!canonicalFollowed){
    if(!identity.conflict&&"gif".equals(kind)){URL initial=embeddedGif(html,id);if(initial!=null){diagnostic+="\n原始回應已取得相符 GIF";return initial;}}
    diagnostic+="\n依公開 canonical／og:url 重新開啟正式 Pin";
    return resolve(new URL("https://www.pinterest.com/pin/"+id+"/"),kind,true);
   }
   if(identity.finalId.isEmpty())throw new RetryablePinException("正式 Pin 網頁仍未正常開啟");
   if(exactOnly)diagnostic+="\n保留已確認的轉址 Pin ID，只解析完全相符的內嵌素材";
  }
  if(auto){
   for(String k:new String[]{"gif","video","image"}){URL u=findPageMedia(html,id,k,exactOnly);if(u!=null){diagnostic+="\n自動辨識格式："+k;return u;}}
  }else{
   URL u=findPageMedia(html,id,kind,exactOnly);if(u!=null)return u;
   if("gif".equals(kind)){URL mp4=embeddedVideo(html,id);if(mp4!=null)throw new IOException("未找到原始 GIF，但此 Pin 有公開 MP4 候選；可選影片 MP4 或自動辨識，仍會保留動畫。");}
  }
  if(exactOnly){
   if(!canonicalFollowed){
    diagnostic+="\n相符素材未取得，重新請求已確認的正式 Pin";
    return resolve(new URL("https://www.pinterest.com/pin/"+id+"/"),kind,true);
   }
   throw new RetryablePinException("已確認 Pin ID，但網頁資訊不一致且無相符素材。請使用 Pinterest 的下載圖片，再匯入本機 GIF。");
  }
  String message="已檢查公開網頁及內嵌資料，未找到可直接下載的 "+("video".equals(kind)?"MP4":"gif".equals(kind)?"GIF":auto?"素材":"照片")+"；可改用可下載的素材連結或從原始 Pin 儲存後匯入。";
  if(fresh)throw new RetryablePinException(message);
  throw new IOException(message);
 }
 private URL resolveWithRetry(URL u,String kind)throws IOException{
  try{return resolve(u,kind);}catch(RetryablePinException e){
   if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
   diagnostic+="\n第一次未取得對應素材，重新解析一次（不使用快取）";
   showState("正在重新解析最新公開連結…",-1);
   return resolve(u,kind);
  }
 }
 // Match a stable public CDN path, rather than the changing share link.
 private static String sourceKey(URL u){
  try{
   String value=u.getHost().toLowerCase(Locale.ROOT)+u.getPath();
   byte[] hash=java.security.MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
   StringBuilder b=new StringBuilder();for(byte v:hash)b.append(String.format(Locale.ROOT,"%02x",v&255));return b.toString();
  }catch(Exception e){return "";}
 }
 private String existingDownload(String key,String kind){
  if(key.isEmpty())return null;JSONArray a=records();
  for(int i=0;i<a.length();i++){JSONObject o=a.optJSONObject(i);if(o==null||!key.equals(o.optString("sourceKey"))||!kind.equals(o.optString("kind")))continue;
   try(InputStream in=getContentResolver().openInputStream(Uri.parse(o.optString("uri")))){
    if(in!=null&&in.read()!=-1)return o.optString("name","已下載素材");
   }catch(Exception ignored){}
  }return null;
 }

 // Generic public HTTPS path is separate from Pinterest's identity-scoped resolver.
 private static URL publicSyntax(URL u)throws IOException{
  String host=u.getHost().toLowerCase(Locale.ROOT);
  if(!"https".equalsIgnoreCase(u.getProtocol())||u.getUserInfo()!=null||(u.getPort()!=-1&&u.getPort()!=443)
    ||host.isEmpty()||!host.contains(".")||host.endsWith(".")||host.endsWith(".local")||host.endsWith(".internal")
    ||host.endsWith(".localhost")||host.endsWith(".home.arpa")||host.matches("[0-9.]+")||host.contains(":"))
   throw new IOException("僅支援公開 HTTPS 網域連結");
  return u;
 }
 private static void publicAddress(URL u)throws IOException{
  publicSyntax(u);
  for(InetAddress a:InetAddress.getAllByName(u.getHost())){
   byte[] b=a.getAddress();int x=b[0]&255,y=b[1]&255;
   boolean reserved=b.length==4?(x==0||x==10||x==127||x>=224||(x==100&&y>=64&&y<=127)||(x==169&&y==254)||(x==172&&y>=16&&y<=31)||(x==192&&(y==0||y==168))||(x==198&&(y==18||y==19))):
     ((x&0xe0)!=0x20||(x==0x20&&y==0x01&&(b[2]&255)==0x0d&&(b[3]&255)==0xb8));
   if(reserved||a.isAnyLocalAddress()||a.isLoopbackAddress()||a.isLinkLocalAddress()||a.isSiteLocalAddress()||a.isMulticastAddress())
    throw new IOException("不支援私人或保留網路位址");
  }
 }
 private HttpURLConnection genericConnect(URL url)throws IOException{return genericConnect(url,false);}
 private URL checkedYoutubeRedirect(URL current,URL next)throws IOException{
  String scheme=next.getProtocol().toLowerCase(Locale.ROOT),host=next.getHost().toLowerCase(Locale.ROOT),p=next.getPath().toLowerCase(Locale.ROOT);
  boolean videoPath=p.equals("/watch")||p.startsWith("/shorts/");
  boolean restriction=p.contains("/sorry")||p.contains("/signin")||p.contains("/login")||p.contains("/consent")||p.contains("/verify")||p.contains("/challenge")||p.contains("/captcha")||host.startsWith("consent.")||host.startsWith("accounts.");
  diagnostic+="\nYouTube 轉址："+scheme+"｜"+(host.matches("[a-z0-9.-]{1,253}")?host:"未知網域")+"｜"+(restriction?"登入／驗證／同意":videoPath?"影片頁面":"其他頁面")+"；連接埠："+next.getPort();
  if(restriction)throw new IOException("YouTube 要求登入、驗證或同意設定，請使用官方下載後匯入");
  if(!youtubeHost(host))throw new IOException("YouTube 轉址至其他網域，未繼續下載");
  if("http".equals(scheme)&&videoPath&&next.getUserInfo()==null&&(next.getPort()==-1||next.getPort()==80)){
   String fromId=youtubeId(current),toId=youtubeId(next);
   if(!fromId.equals(toId))throw new IOException("YouTube 轉址影片 ID 不相符");
   URL secure=new URL("https",next.getHost(),next.getFile());
   publicSyntax(secure);
   diagnostic+="\n同一影片的普通 HTTP 轉址已改用 HTTPS，未發出 HTTP 請求";
   return secure;
  }
  publicSyntax(next);
  return next;
 }
 private HttpURLConnection genericConnect(URL url,boolean youtubePage)throws IOException{return genericConnect(url,youtubePage,false);}
 private HttpURLConnection genericConnect(URL url,boolean youtubePage,boolean youtubeTrack)throws IOException{
  for(int i=0;i<10;i++){
   if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
   if(youtubePage&&!youtubeHost(url.getHost()))throw new IOException("YouTube 網頁轉址至其他服務，請使用官方網站");
   if(youtubeTrack&&!youtubeMediaHost(url.getHost()))throw new IOException("影音轉址來源不符");
   publicAddress(url);
   HttpURLConnection c=(HttpURLConnection)url.openConnection(java.net.Proxy.NO_PROXY);active=c;
   c.setInstanceFollowRedirects(false);c.setUseCaches(false);c.setConnectTimeout(15000);c.setReadTimeout(20000);
   c.setRequestProperty("Cache-Control","no-cache");c.setRequestProperty("User-Agent",youtubePage?"Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36":"Mozilla/5.0 (Android)");
   c.setRequestProperty("Accept",youtubePage?"text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8":"text/html,application/xhtml+xml,image/gif,image/webp,image/png,image/jpeg,video/mp4,application/octet-stream");
   if(youtubePage)c.setRequestProperty("Accept-Language","zh-TW,zh;q=0.9,en;q=0.7");
   c.setRequestProperty("Accept-Encoding","identity");
   int status;try{status=c.getResponseCode();}catch(IOException ex){c.disconnect();throw ex;}
   diagnostic+="\n公開來源 HTTP "+status+"｜"+url.getHost();
   if(status==301||status==302||status==303||status==307||status==308){
    String loc=c.getHeaderField("Location");c.disconnect();active=null;
    if(loc==null)throw new IOException("轉址沒有目的地");
    URL next=new URL(url,loc);
    if(youtubePage)next=checkedYoutubeRedirect(url,next);
    url=next;continue;
   }
   if(status!=200){c.disconnect();throw new IOException("來源無法存取（HTTP "+status+"）");}return c;
  }
  throw new IOException("轉址次數過多");
 }
 private static String kindForExt(String ext){
  return ".mp4".equals(ext)?"video":".gif".equals(ext)?"gif":"image";
 }
 private static String sniff(byte[] header,int n){
  for(String ext:new String[]{".gif",".mp4",".png",".webp",".jpg"})if(validHeader(header,n,ext))return ext;
  return "";
 }
 private static URL genericCandidate(URL base,String raw){
  if(raw==null||raw.trim().isEmpty())return null;
  try{return publicSyntax(new URL(base,decoded(raw)));}catch(Exception e){return null;}
 }
 private static boolean googleHost(String host){
  String h=host.toLowerCase(Locale.ROOT);return h.equals("google.com")||h.equals("www.google.com")||h.equals("images.google.com")||h.equals("www.google.com.tw");
 }
 private static URL googleImage(URL url){
  if(!googleHost(url.getHost())||!"/imgres".equals(url.getPath()))return null;
  String raw=Uri.parse(url.toString()).getQueryParameter("imgurl");
  if(raw==null||!raw.startsWith("https://"))return null;
  return genericCandidate(url,raw);
 }
 private URL genericPageCandidate(String html,URL base,String kind)throws IOException{
  // Metadata is page-declared, not arbitrary URLs found in scripts/recommendations.
  Map<String,LinkedHashMap<String,URL>> choices=new HashMap<>();
  Matcher m=META.matcher(pageHead(html));
  while(m.find()){
   Map<String,String> a=attrs(m.group());String property=a.get("property");if(property==null)property=a.get("name");if(property==null)continue;
   property=property.toLowerCase(Locale.ROOT);
   String declared=Arrays.asList("og:video","og:video:url","og:video:secure_url","twitter:player:stream").contains(property)?"video":
    Arrays.asList("og:image","og:image:url","og:image:secure_url","twitter:image","twitter:image:src").contains(property)?"image":"";
   if(declared.isEmpty())continue;
   URL u=genericCandidate(base,a.get("content"));if(u==null)continue;
   String pathKind=kindOf(u);String k=pathKind.isEmpty()?declared:pathKind;
   if("image".equals(declared)&&"video".equals(k))continue;
   choices.computeIfAbsent(k,v->new LinkedHashMap<>()).put(u.toExternalForm(),u);
  }
  diagnostic+="\n頁面公開媒體候選："+choices.values().stream().mapToInt(Map::size).sum();
  String[] order="auto".equals(kind)?new String[]{"gif","video","image"}:"gif".equals(kind)?new String[]{"gif","image"}:new String[]{kind};
  for(String k:order){
   LinkedHashMap<String,URL> list=choices.get(k);if(list==null||list.isEmpty())continue;
   if(list.size()!=1)throw new IOException("頁面有多個媒體候選，請從原始網站長按目標素材，複製其直接連結或下載後匯入");
   return list.values().iterator().next();
  }
  throw new IOException("網頁沒有可確認的公開素材連結，請按開啟原始網頁，下載或複製直接素材網址");
 }
 private WallpaperMedia.Item downloadGeneric(URL u,String requested)throws IOException{
  HttpURLConnection c=genericConnect(u);
  URL finalUrl=c.getURL();String type=c.getContentType();
  String content=type==null?"":type.toLowerCase(Locale.ROOT);
  if(youtubeHost(finalUrl.getHost())){c.disconnect();active=null;throw new IOException("請貼上 YouTube 原始影片網址再解析");}
  if(pinHost(finalUrl.getHost())){
   c.disconnect();active=null;URL media=resolveWithRetry(finalUrl,requested);
   String actual=kindOf(media);if(actual.isEmpty())throw new IOException("素材格式不符");
   return save(media,actual);
  }
  URL explicit=googleImage(finalUrl);
  if(explicit!=null){c.disconnect();active=null;diagnostic+="\nGoogle 圖片：取得公開原圖連結";return saveConnection(genericConnect(explicit),requested,null);}
  if(!content.contains("html"))return saveConnection(c,requested,null);
  String html;
  try{
   String path=finalUrl.getPath().toLowerCase(Locale.ROOT);
   if(path.contains("/login")||path.contains("/signin")||path.contains("/signup"))throw new IOException("來源需要登入，請使用原網站下載");
   ByteArrayOutputStream out=new ByteArrayOutputStream();
   try(InputStream in=c.getInputStream()){byte[] buf=new byte[16384];int n;while((n=in.read(buf))!=-1){if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();if(out.size()+n>8*1024*1024)throw new IOException("網頁過大，請使用直接素材連結");out.write(buf,0,n);}}
   html=new String(out.toByteArray(),StandardCharsets.UTF_8);
  }finally{c.disconnect();active=null;}
  if(googleHost(finalUrl.getHost())||"share.google".equalsIgnoreCase(finalUrl.getHost()))
   throw new IOException("Google 分享未提供可確認的原圖連結；請在 Google 圖片按造訪，複製原網站或直接圖片連結");
  URL media=genericPageCandidate(html,finalUrl,requested);
  return saveConnection(genericConnect(media),requested,null);
 }
 // YouTube watch pages are never handled by the generic image/metadata resolver.
 private static boolean youtubeHost(String raw){
  String h=raw.toLowerCase(Locale.ROOT);
  return h.equals("youtube.com")||h.equals("www.youtube.com")||h.equals("m.youtube.com")||h.equals("youtu.be")||h.equals("www.youtu.be");
 }
 private static String youtubeId(URL u)throws IOException{
  String h=u.getHost().toLowerCase(Locale.ROOT),p=u.getPath(),id=null;
  if(h.equals("youtu.be")||h.equals("www.youtu.be")){if(p.matches("/[A-Za-z0-9_-]{11}/?"))id=p.substring(1,12);}
  else if("/watch".equals(p))id=Uri.parse(u.toString()).getQueryParameter("v");
  else if(p.matches("/(shorts|live|embed)/[A-Za-z0-9_-]{11}/?"))id=p.split("/")[2];
  if(id==null||!id.matches("[A-Za-z0-9_-]{11}"))throw new IOException("請貼上 YouTube 單支影片或 Shorts 網址，不支援播放清單");
  return id;
 }
 private static boolean youtubeMediaHost(String raw){
  String h=raw.toLowerCase(Locale.ROOT);return h.equals("googlevideo.com")||h.endsWith(".googlevideo.com");
 }
 private JSONObject youtubePlayer(String html,String id)throws IOException{
  // Accept only explicit player-response fields from the public page. Never
  // evaluate JavaScript, obtain credentials or request alternate player APIs.
  Pattern marker=Pattern.compile("(?:\\bytInitialPlayerResponse\\s*=|[\"']ytInitialPlayerResponse[\"']\\s*\\]\\s*=|\"(?:ytInitialPlayerResponse|playerResponse|player_response)\"\\s*:)\\s*");
  Matcher m=marker.matcher(html);
  int matches=0,parsed=0,wrongId=0;
  JSONObject limited=null;
  while(m.find()&&matches<24){
   matches++;
   try{
    Object value=new JSONTokener(html.substring(m.end())).nextValue();
    if(value instanceof String)value=new JSONTokener((String)value).nextValue();
    if(!(value instanceof JSONObject))continue;
    JSONObject candidate=(JSONObject)value;
    JSONObject details=candidate.optJSONObject("videoDetails"),status=candidate.optJSONObject("playabilityStatus");
    if(status==null)continue;
    parsed++;
    if(details!=null&&id.equals(details.optString("videoId"))){
     diagnostic+="\n影片回應：已解析且 ID 相符（候選 "+matches+"）";
     return candidate;
    }
    if(details!=null&&!details.optString("videoId").isEmpty()){wrongId++;continue;}
    if(!"OK".equals(status.optString("status")))limited=candidate;
   }catch(JSONException ignored){}
  }
  diagnostic+="\n影片回應欄位："+matches+"；有效 JSON："+parsed+"；其他影片："+wrongId;
  if(limited!=null)return limited;
  String lower=html.toLowerCase(Locale.ROOT);
  diagnostic+="\n頁面標記：playerResponse="+lower.contains("playerresponse")+"；streamingData="+lower.contains("streamingdata")+"；playabilityStatus="+lower.contains("playabilitystatus");
  if(lower.contains("sign in to confirm")||lower.contains("confirm you’re not a bot")||lower.contains("confirm you're not a bot")){
   diagnostic+="\n網頁包含登入或人機驗證提示";
   throw new IOException("YouTube 要求登入或人機驗證，請使用官方下載後匯入");
  }
  throw new IOException("公開網頁沒有相符且可讀取的影片回應；請查看診斷或使用官方下載後匯入");
 }
 private static int youtubeHeight(JSONObject f){
  int h=f.optInt("height",0),w=f.optInt("width",0);
  return h>0&&w>0?Math.min(h,w):h;
 }
 private WallpaperMedia.Item downloadYoutube(URL input,int requestedHeight,boolean allowSilent)throws IOException{
  String id=youtubeId(input);
  diagnostic+="\nYouTube：已辨識單支影片（"+(input.getPath().startsWith("/shorts/")?"Shorts":"一般影片")+"）";
  showState("正在檢查 YouTube 公開 MP4…",-1);
  diagnostic+="\n網頁模式：一般電腦版 HTML（不登入、不使用替代 API）";
  HttpURLConnection c=genericConnect(new URL("https://www.youtube.com/watch?v="+id),true);
  String html;
  try{
   if(!youtubeHost(c.getURL().getHost()))throw new IOException("YouTube 要求登入或同意設定，請使用官方下載");
   String type=c.getContentType();
   diagnostic+="\n最終網域："+c.getURL().getHost()+"；回應類型："+(type==null?"未知":type.split(";")[0]);
   ByteArrayOutputStream out=new ByteArrayOutputStream();
   try(InputStream in=c.getInputStream()){
    byte[] buf=new byte[16384];int n;
    while((n=in.read(buf))!=-1){if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();if(out.size()+n>12*1024*1024)throw new IOException("YouTube 頁面過大");out.write(buf,0,n);}
   }
   html=new String(out.toByteArray(),StandardCharsets.UTF_8);
   diagnostic+="\n網頁大小："+out.size()+" bytes";
   Matcher pageTitle=Pattern.compile("<title[^>]*>([^<]{0,160})</title>",Pattern.CASE_INSENSITIVE).matcher(html);
   if(pageTitle.find()){String title=pageTitle.group(1).replaceAll("[\\r\\n\\t]"," ").trim();if(!title.contains("://"))diagnostic+="\n頁面標題："+title;}
   String lower=html.toLowerCase(Locale.ROOT);
   diagnostic+="\n頁面狀態標記：登入提示="+(lower.contains("sign in to confirm")||lower.contains("confirm you’re not a bot")||lower.contains("confirm you're not a bot"))+"；同意提示="+(lower.contains("consent.youtube.com")||lower.contains("before you continue"))+"；需要 JavaScript="+(lower.contains("enable javascript")||lower.contains("javascript is disabled"));
  }finally{c.disconnect();active=null;}
  JSONObject player=youtubePlayer(html,id),status=player.optJSONObject("playabilityStatus"),details=player.optJSONObject("videoDetails");
  String code=status==null?"MISSING":status.optString("status","MISSING");
  diagnostic+="\n播放狀態："+(code.matches("[A-Z_]{1,40}")?code:"UNKNOWN");
  if(status==null||!"OK".equals(status.optString("status"))||details==null||!id.equals(details.optString("videoId"))||details.optBoolean("isLive")||details.optBoolean("isLiveContent"))
   throw new IOException("無法確認此影片可公開下載，或為直播／限制影片；請使用官方下載");
  JSONObject streaming=player.optJSONObject("streamingData");JSONArray formats=streaming==null?null:streaming.optJSONArray("formats");
  diagnostic+="\n有聲格式數："+(formats==null?0:formats.length())+"；獨立影音格式數："+(streaming==null||streaming.optJSONArray("adaptiveFormats")==null?0:streaming.optJSONArray("adaptiveFormats").length());
  URL selected=null;int selectedHeight=-1;TreeSet<Integer> available=new TreeSet<>();
  if(formats!=null)for(int i=0;i<formats.length();i++){
   JSONObject f=formats.optJSONObject(i);if(f==null)continue;
   String mime=f.optString("mimeType").toLowerCase(Locale.ROOT);
   if(!mime.startsWith("video/mp4")||f.optString("audioQuality").isEmpty()||f.has("drmFamilies")||f.has("drmTrackType")||f.has("signatureCipher")||f.has("cipher"))continue;
   String raw=f.optString("url");if(raw.isEmpty())continue;
   URL media;
   try{media=publicSyntax(new URL(raw));if(!youtubeMediaHost(media.getHost()))continue;}catch(Exception ignored){continue;}
   int height=youtubeHeight(f);if(height<=0)continue;
   available.add(height);
   if((requestedHeight==0||height==requestedHeight)&&height>selectedHeight){selected=media;selectedHeight=height;}
  }
  diagnostic+="\n直接有聲 MP4 可用畫質："+available;
  if(selected==null)return downloadYoutubeAdaptive(streaming,requestedHeight,allowSilent,available);
  showState("正在下載 YouTube "+selectedHeight+"p MP4…",0);
  HttpURLConnection media=genericConnect(selected,false,true);
  if(!youtubeMediaHost(media.getURL().getHost())){media.disconnect();active=null;throw new IOException("影片轉址來源不符");}
  // Actual file signature and size are verified by the existing save path.
  return saveConnection(media,"video",null);
 }
 private static URL directYoutubeTrack(JSONObject f){
  if(f==null||f.has("signatureCipher")||f.has("cipher")||f.has("drmFamilies")||f.has("drmTrackType")||f.has("licenseInfos")||f.optBoolean("isDrc"))return null;
  String raw=f.optString("url");if(raw.isEmpty())return null;
  try{URL u=publicSyntax(new URL(raw));return youtubeMediaHost(u.getHost())?u:null;}catch(Exception ex){return null;}
 }
 private WallpaperMedia.Item downloadYoutubeAdaptive(JSONObject streaming,int requestedHeight,boolean allowSilent,TreeSet<Integer> progressive)throws IOException{
  JSONArray a=streaming==null?null:streaming.optJSONArray("adaptiveFormats");
  URL video=null,audio=null;int bestHeight=-1,bestVideoRate=-1,bestAudioRate=-1;
  int videoCount=0,audioCount=0,unavailable=0,all=0,direct=0,noUrl=0,cipher=0,protectedCount=0,invalid=0,otherDirect=0,av1Count=0;TreeMap<String,Integer> directTypes=new TreeMap<>();TreeSet<Integer> heights=new TreeSet<>(progressive);
  if(a!=null)for(int i=0;i<a.length();i++){
   JSONObject f=a.optJSONObject(i);if(f==null)continue;
   String type=f.optString("mimeType").toLowerCase(Locale.ROOT);
   all++;
   boolean protectedTrack=f.has("drmFamilies")||f.has("drmTrackType")||f.has("licenseInfos");
   boolean signed=f.has("signatureCipher")||f.has("cipher");
   URL u=directYoutubeTrack(f);
   if(protectedTrack)protectedCount++;else if(signed)cipher++;else if(f.optString("url").isEmpty())noUrl++;else if(u==null)invalid++;
   if(u!=null){direct++;String k=type.split(";")[0];if(k.matches("(video|audio)/[a-z0-9.+-]{1,32}"))directTypes.put(k,directTypes.getOrDefault(k,0)+1);}
   boolean av1=type.contains("av01")&&Build.VERSION.SDK_INT>=34;
   boolean v=type.startsWith("video/mp4")&&(type.contains("avc1")||av1)&&f.optString("audioQuality").isEmpty();
   boolean au=type.startsWith("audio/mp4")&&type.contains("mp4a");
   if(!v&&!au){if(u!=null)otherDirect++;continue;}
   if(u==null){unavailable++;continue;}
   if(v&&av1)av1Count++;
   int rate=f.optInt("bitrate",0);
   if(v){int h=youtubeHeight(f);if(h<=0||h>1080)continue;videoCount++;heights.add(h);
    if((requestedHeight==0||h==requestedHeight)&&(h>bestHeight||(h==bestHeight&&rate>bestVideoRate))){video=u;bestHeight=h;bestVideoRate=rate;}
   }else{audioCount++;if(rate>bestAudioRate){audio=u;bestAudioRate=rate;}}
  }
  diagnostic+="\n全部獨立格式："+all+"；直接可用網址："+direct+"；缺少網址："+noUrl+"；簽章欄位："+cipher+"；保護欄位："+protectedCount+"；其他無效："+invalid;
  diagnostic+="\n直接網址的媒體類型："+directTypes+"；其他直接格式："+otherDirect;
  diagnostic+="\n可選 AVC／AV1 影像："+videoCount+"（AV1 候選："+av1Count+"）；AAC 音訊："+audioCount+"；相容候選但無直接網址："+unavailable;
  diagnostic+="\n可用 MP4 畫質："+heights;
  if(video==null)throw new IOException(heights.isEmpty()?(direct==0?"全部獨立格式都沒有通過直接網址檢查；請使用官方下載後匯入":"有直接網址，但沒有相容的 AVC／AV1 MP4 影像；請使用官方下載後匯入"):"所選畫質不可用，可用畫質："+heights+"；請選自動或相符畫質");
  if(audio==null&&!allowSilent)throw new IOException("只有可直接取得的影像，沒有直接 AAC 音訊；如只作桌布可勾選允許無聲 MP4");
  File vf=null,af=null,out=null;
  try{
   vf=File.createTempFile("yt_video_",".mp4",getCacheDir());
   fetchYoutubeTrack(video,vf,MAX_VIDEO,"影像 "+bestHeight+"p");
   if(audio!=null){af=File.createTempFile("yt_audio_",".m4a",getCacheDir());fetchYoutubeTrack(audio,af,Math.min(MAX_VIDEO-vf.length(),100L*1024*1024),"音訊 AAC");}
   out=File.createTempFile("yt_merged_",".mp4",getCacheDir());
   showState("正在手機內合併 MP4…",-1);
   muxYoutubeTracks(vf,af,out);
   if(out.length()<=0||out.length()>MAX_VIDEO)throw new IOException("合併後影片大小無效或超過 500 MB");
   diagnostic+="\nMP4 合併完成（"+(af==null?"無聲":"有聲")+"）";
   return publishDownloaded(out,".mp4","video");
  }finally{if(vf!=null)vf.delete();if(af!=null)af.delete();if(out!=null)out.delete();}
 }
 private void fetchYoutubeTrack(URL source,File dest,long limit,String label)throws IOException{
  if(limit<=0)throw new IOException("影音檔案超過大小上限");
  HttpURLConnection c=genericConnect(source,false,true);
  try{
   long len=c.getContentLengthLong();if(len>limit)throw new IOException("影音檔案超過大小上限");
   try(InputStream in=c.getInputStream();OutputStream out=new FileOutputStream(dest)){
    byte[] h=new byte[16];int n=0,k;while(n<h.length&&(k=in.read(h,n,h.length-n))!=-1)n+=k;
    if(!validHeader(h,n,".mp4"))throw new IOException("來源不是有效 MP4／M4A 檔案");
    out.write(h,0,n);long total=n;byte[] buf=new byte[65536];int last=-2;
    while((k=in.read(buf))!=-1){if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();total+=k;if(total>limit)throw new IOException("影音檔案超過大小上限");out.write(buf,0,k);
     int pct=len>0?(int)Math.min(99,total*100/len):-1;if(pct!=last){last=pct;showState("正在下載 "+label+"… "+(total/1024/1024)+" MB",pct);}
    }
    if(len>=0&&total!=len)throw new IOException("影音檔案下載不完整");
   }
  }finally{c.disconnect();active=null;}
 }
 private static android.media.MediaFormat selectYoutubeTrack(android.media.MediaExtractor ex,File file,String prefix)throws IOException{
  ex.setDataSource(file.getAbsolutePath());
  if(ex.getDrmInitData()!=null)throw new IOException("影音含有 DRM 資料，停止處理");
  for(int i=0;i<ex.getTrackCount();i++){
   android.media.MediaFormat format=ex.getTrackFormat(i);String mime=format.getString(android.media.MediaFormat.KEY_MIME);
   if(mime!=null&&mime.startsWith(prefix)){ex.selectTrack(i);return format;}
  }
  throw new IOException("影音檔案沒有預期的軌道");
 }
 private static void muxYoutubeTracks(File video,File audio,File out)throws IOException{
  android.media.MediaExtractor v=new android.media.MediaExtractor(),a=new android.media.MediaExtractor();
  android.media.MediaMuxer mux=null;boolean started=false;
  try{
   android.media.MediaFormat vf=selectYoutubeTrack(v,video,"video/");
   String videoMime=vf.getString(android.media.MediaFormat.KEY_MIME);
   if(!"video/avc".equals(videoMime)&&!(Build.VERSION.SDK_INT>=34&&"video/av01".equals(videoMime)))throw new IOException("影像不是相容的 AVC／AV1 格式");
   android.media.MediaFormat af=audio==null?null:selectYoutubeTrack(a,audio,"audio/");
   if(af!=null&&!"audio/mp4a-latm".equals(af.getString(android.media.MediaFormat.KEY_MIME)))throw new IOException("音訊不是相容的 AAC 格式");
   mux=new android.media.MediaMuxer(out.getAbsolutePath(),android.media.MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
   if(vf.containsKey("rotation-degrees")){int rotation=vf.getInteger("rotation-degrees");if(rotation==0||rotation==90||rotation==180||rotation==270)mux.setOrientationHint(rotation);}
   int vt=mux.addTrack(vf),at=af==null?-1:mux.addTrack(af);mux.start();started=true;
   java.nio.ByteBuffer buffer=java.nio.ByteBuffer.allocateDirect(16*1024*1024);
   android.media.MediaCodec.BufferInfo info=new android.media.MediaCodec.BufferInfo();
   long v0=v.getSampleTime(),a0=af==null?-1:a.getSampleTime();int vn=0,an=0;
   if(v0<0||(af!=null&&a0<0))throw new IOException("影音軌道沒有可用資料");
   while(v.getSampleTime()>=0||(af!=null&&a.getSampleTime()>=0)){
    if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
    long tv=v.getSampleTime(),ta=af==null?-1:a.getSampleTime();
    boolean useV=tv>=0&&(ta<0||tv-v0<=ta-a0);
    android.media.MediaExtractor ex=useV?v:a;int flags=ex.getSampleFlags();
    if((flags&android.media.MediaExtractor.SAMPLE_FLAG_ENCRYPTED)!=0)throw new IOException("影音軌道含加密資料，停止處理");
    if((flags&4)!=0)throw new IOException("不支援分段取樣格式");
    if(Build.VERSION.SDK_INT>=28&&ex.getSampleSize()>buffer.capacity())throw new IOException("影音單一取樣過大");
    buffer.clear();int n=ex.readSampleData(buffer,0);if(n<=0||n>buffer.capacity())throw new IOException("影音取樣無效");
    info.set(0,n,Math.max(0,ex.getSampleTime()-(useV?v0:a0)),(flags&android.media.MediaExtractor.SAMPLE_FLAG_SYNC)!=0?android.media.MediaCodec.BUFFER_FLAG_KEY_FRAME:0);
    buffer.position(0);buffer.limit(n);mux.writeSampleData(useV?vt:at,buffer,info);
    if(useV)vn++;else an++;
    ex.advance();
   }
   if(vn==0||(af!=null&&an==0))throw new IOException("影音合併資料不完整");
   mux.stop();started=false;
  }catch(RuntimeException e){throw new IOException("手機影音合併失敗：格式不相容",e);}
  finally{if(mux!=null){if(started)try{mux.stop();}catch(Exception ignored){}try{mux.release();}catch(Exception ignored){}}v.release();a.release();}
 }
 private void startDownload(){
  if(task!=null&&!task.isDone())return;
  if(!authorized.isChecked()){toast("請先確認你有權下載此素材");return;}
  final URL u;try{u=parse(link.getText().toString());}catch(Exception e){toast(e.getMessage());return;}
  final String kind=kinds.getCheckedRadioButtonId()==100?"video":kinds.getCheckedRadioButtonId()==102?"gif":kinds.getCheckedRadioButtonId()==103?"auto":"image";
  final boolean youtube=youtubeHost(u.getHost());
  if(youtube&&!"video".equals(kind)&&!"auto".equals(kind)){toast("YouTube 影片請選 MP4 或自動辨識");return;}
  final int requestedHeight=new int[]{0,360,480,720,1080}[Math.max(0,youtubeQuality.getSelectedItemPosition())];
  final boolean allowSilent=youtubeSilent.isChecked();
  diagnostic="TEST90｜素材類型："+kind+"\n開始解析："+u.getHost();
  download.setEnabled(false);progress.setVisibility(View.VISIBLE);progress.setIndeterminate(true);state.setText("正在解析公開素材…");
  task=worker.submit(()->{
   try{
    if(youtube){
     WallpaperMedia.Item item=downloadYoutube(u,requestedHeight,allowSilent);
     runOnUiThread(()->{if(closing)return;append(item,true);state.setText("YouTube 下載完成："+item.name);refreshHistory();});return;
    }
    if(!pinHost(u.getHost())&&(!mediaHost(u.getHost())||kindOf(u).isEmpty())){
     WallpaperMedia.Item item=downloadGeneric(u,kind);
     runOnUiThread(()->{if(closing)return;append(item,true);state.setText("下載完成："+item.name);refreshHistory();});return;
    }
    URL media=resolveWithRetry(u,kind);String actual=kindOf(media);
    if(actual.isEmpty()||(!"auto".equals(kind)&&!kind.equals(actual)))throw new IOException("素材格式不符");
    String key=sourceKey(media);diagnostic+="\n解析結果：找到相符媒體格式 "+actual;
    String existing=existingDownload(key,actual);
    if(existing!=null){diagnostic+="\n結果：已有相同素材";runOnUiThread(()->{if(!closing)state.setText("已下載過此素材："+existing+"（保留原檔案）");});return;}
    showState("正在下載 "+actual+" 素材…",0);WallpaperMedia.Item item=save(media,actual);
    runOnUiThread(()->{if(closing)return;append(item,true,key);state.setText("下載完成："+item.name);refreshHistory();});
   }
   catch(Exception ex){diagnostic+="\n結果：未完成（"+ex.getClass().getSimpleName()+"）";if(youtube&&ex.getMessage()!=null){String msg=ex.getMessage();if(!msg.contains("http")&&!msg.contains("://")&&msg.length()<250)diagnostic+="\n原因："+msg;}runOnUiThread(()->{if(!closing)state.setText("下載未完成："+(ex instanceof InterruptedIOException?"已取消或連線逾時":ex.getMessage())+"\n請按「查看／複製解析診斷」。");});}
   finally{runOnUiThread(()->{if(!closing){download.setEnabled(true);progress.setVisibility(View.GONE);}});}
  });
 }
 private void showState(String s,int percent){runOnUiThread(()->{if(!closing){state.setText(s);progress.setIndeterminate(percent<0);if(percent>=0)progress.setProgress(percent);}});}
 private static String extension(URL u){String p=u.getPath();return p.substring(p.lastIndexOf('.')).toLowerCase(Locale.ROOT);}
 private static String mime(String ext){return ".mp4".equals(ext)?"video/mp4":".gif".equals(ext)?"image/gif":".png".equals(ext)?"image/png":".webp".equals(ext)?"image/webp":"image/jpeg";}
 private static boolean validHeader(byte[] h,int n,String ext){if(n<12)return false;
  if(".mp4".equals(ext))return h[4]=='f'&&h[5]=='t'&&h[6]=='y'&&h[7]=='p';
  if(".gif".equals(ext))return h[0]=='G'&&h[1]=='I'&&h[2]=='F'&&h[3]=='8'&&(h[4]=='7'||h[4]=='9')&&h[5]=='a';
  if(".png".equals(ext))return (h[0]&255)==137&&h[1]=='P'&&h[2]=='N'&&h[3]=='G';
  if(".webp".equals(ext))return h[0]=='R'&&h[1]=='I'&&h[2]=='F'&&h[3]=='F'&&h[8]=='W'&&h[9]=='E'&&h[10]=='B'&&h[11]=='P';
  return (h[0]&255)==255&&(h[1]&255)==216;
 }
 private WallpaperMedia.Item save(URL media,String kind)throws IOException{
  HttpURLConnection c=connect(media,true);return saveConnection(c,kind,extension(media));
 }
 private WallpaperMedia.Item saveConnection(HttpURLConnection c,String requested,String expectedExt)throws IOException{
  File temp=null;
  try{
   if(expectedExt!=null&&!requested.equals(kindOf(c.getURL())))throw new IOException("素材轉址格式不符");
   String ext,kind;long len=c.getContentLengthLong();
   if(len>MAX_VIDEO)throw new IOException("素材超過大小上限");
   temp=File.createTempFile("pin_","part",getCacheDir());
   try(InputStream in=c.getInputStream();OutputStream out=new FileOutputStream(temp)){
    byte[] header=new byte[16];int n=0,k;while(n<header.length&&(k=in.read(header,n,header.length-n))!=-1)n+=k;
    ext=sniff(header,n);if(ext.isEmpty()||(expectedExt!=null&&!validHeader(header,n,expectedExt)))throw new IOException("來源不是支援的有效媒體檔案");
    kind=kindForExt(ext);
    if(!"auto".equals(requested)&&!requested.equals(kind))throw new IOException("實際格式為 "+ext+"，與所選格式不同；請改用自動辨識");
    long limit="video".equals(kind)?MAX_VIDEO:MAX_IMAGE;
    if(len>limit)throw new IOException("素材超過大小上限");
    diagnostic+="\n實際檔案格式："+ext;
    out.write(header,0,n);long total=n;byte[] buf=new byte[65536];int last=-1;
    while((k=in.read(buf))!=-1){if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();total+=k;if(total>limit)throw new IOException("素材超過大小上限");out.write(buf,0,k);int pct=len>0?(int)Math.min(99,total*100/len):-1;if(pct!=last){last=pct;showState("正在下載素材… "+(total/1024/1024)+" MB",pct);}}
    if(len>=0&&total!=len)throw new IOException("下載不完整");
   }
   return publishDownloaded(temp,ext,kind);
  }finally{if(temp!=null)temp.delete();c.disconnect();active=null;}
 }
 private WallpaperMedia.Item publishDownloaded(File temp,String ext,String kind)throws IOException{
  Uri dest=null;boolean done=false;String mime=mime(ext);
  try{
   if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
   String name="Pinterest_"+System.currentTimeMillis()+ext;
   if(Build.VERSION.SDK_INT>=29){
    ContentValues cv=new ContentValues();cv.put(MediaStore.MediaColumns.DISPLAY_NAME,name);cv.put(MediaStore.MediaColumns.MIME_TYPE,mime);cv.put(MediaStore.MediaColumns.RELATIVE_PATH,"video".equals(kind)?"Movies/PinterestWallpaper":"Pictures/PinterestWallpaper");cv.put(MediaStore.MediaColumns.IS_PENDING,1);
    dest=getContentResolver().insert("video".equals(kind)?MediaStore.Video.Media.EXTERNAL_CONTENT_URI:MediaStore.Images.Media.EXTERNAL_CONTENT_URI,cv);
    if(dest==null)throw new IOException("無法建立相簿檔案");
    try(OutputStream out=getContentResolver().openOutputStream(dest);InputStream in=new FileInputStream(temp)){if(out==null)throw new IOException("無法寫入相簿");copy(in,out);}
    if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
    ContentValues ready=new ContentValues();ready.put(MediaStore.MediaColumns.IS_PENDING,0);if(getContentResolver().update(dest,ready,null,null)!=1)throw new IOException("相簿儲存失敗");
   }else{
    File dir=new File(getFilesDir(),"pinterest_downloads");if(!dir.exists()&&!dir.mkdirs())throw new IOException("無法建立下載資料夾");File file=new File(dir,name);
    try(OutputStream out=new FileOutputStream(file);InputStream in=new FileInputStream(temp)){copy(in,out);}catch(IOException e){file.delete();throw e;}dest=Uri.fromFile(file);
   }
   done=true;return new WallpaperMedia.Item(dest.toString(),name,kind);
  }finally{if(!done&&dest!=null&&"content".equals(dest.getScheme()))try{getContentResolver().delete(dest,null,null);}catch(Exception ignored){}}
 }
 private static void copy(InputStream in,OutputStream out)throws IOException{byte[] buf=new byte[65536];int n;while((n=in.read(buf))!=-1){if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();out.write(buf,0,n);}}
 private JSONArray records(){try{return new JSONArray(prefs.getString("items","[]"));}catch(Exception e){return new JSONArray();}}
 private void append(WallpaperMedia.Item item,boolean downloaded){append(item,downloaded,"");}
 private void append(WallpaperMedia.Item item,boolean downloaded,String key){try{JSONArray old=records(),a=new JSONArray();JSONObject o=new JSONObject();o.put("uri",item.uri);o.put("name",item.name);o.put("kind",item.kind);o.put("downloaded",downloaded);if(!key.isEmpty())o.put("sourceKey",key);a.put(o);for(int i=0;i<Math.min(99,old.length());i++)a.put(old.get(i));prefs.edit().putString("items",a.toString()).apply();}catch(JSONException ignored){}}
 private void refreshHistory(){
  final int generation=++historyGeneration;if(previewTask!=null)previewTask.cancel(true);
  final ArrayList<Runnable> pending=new ArrayList<>();
  history.removeAllViews();JSONArray a=records();if(a.length()==0){label(history,"尚無下載紀錄",14);return;}
  for(int i=0;i<a.length();i++){JSONObject o=a.optJSONObject(i);if(o==null)continue;WallpaperMedia.Item item=new WallpaperMedia.Item(o.optString("uri"),o.optString("name"),o.optString("kind","video"));
   final boolean mayOwn=!o.has("downloaded")||o.optBoolean("downloaded",false);
   LinearLayout row=new LinearLayout(this);row.setOrientation(LinearLayout.HORIZONTAL);row.setGravity(android.view.Gravity.CENTER_VERTICAL);history.addView(row);
   LinearLayout info=new LinearLayout(this);info.setOrientation(LinearLayout.VERTICAL);
   if("video".equals(item.kind)){
    ImageView thumb=new ImageView(this);thumb.setScaleType(ImageView.ScaleType.FIT_CENTER);thumb.setImageResource(android.R.drawable.ic_media_play);thumb.setContentDescription("影片縮圖");row.addView(thumb,new LinearLayout.LayoutParams(dp(88),dp(70)));
    TextView details=new TextView(this);details.setTextSize(13);details.setText("讀取影片資訊…");
    pending.add(()->{MediaPreview p=readMediaPreview(item);runOnUiThread(()->{if(!closing&&generation==historyGeneration){details.setText(p.summary);if(p.bitmap!=null)thumb.setImageBitmap(p.bitmap);}});});
    row.addView(info,new LinearLayout.LayoutParams(0,-2,1f));
    Button entry=button(info,item.label()+"｜"+item.name,()->showHistoryActions(item,mayOwn));entry.setMaxLines(3);entry.setEllipsize(android.text.TextUtils.TruncateAt.END);
    info.addView(details);
   }else{
   Button entry=button(row,item.label()+"｜"+item.name,()->new AlertDialog.Builder(this).setTitle(item.name).setItems(new String[]{"加入並設為主畫面素材","加入並設為鎖定畫面素材","開啟檔案","移除紀錄／管理檔案"},(d,which)->{if(which<2)addWallpaper(item,which);else if(which==2){try{Intent view=new Intent(Intent.ACTION_VIEW);view.setDataAndType(Uri.parse(item.uri),"video".equals(item.kind)?"video/*":"image/*");view.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);startActivity(view);}catch(Exception e){toast("請從相簿或桌布預覽開啟");}}else showRemove(item,mayOwn);}).show());
   entry.setLayoutParams(new LinearLayout.LayoutParams(0,android.view.ViewGroup.LayoutParams.WRAP_CONTENT,1f));
   }
   ImageButton remove=new ImageButton(this);remove.setImageResource(android.R.drawable.ic_menu_delete);remove.setColorFilter(settingsForeground());remove.setContentDescription("清除紀錄："+item.name);remove.setOnClickListener(v->showRemove(item,mayOwn));row.addView(remove,new LinearLayout.LayoutParams(dp(52),dp(48)));
  }
  if(!pending.isEmpty())previewTask=previewWorker.submit(()->{for(Runnable job:pending){if(Thread.currentThread().isInterrupted()||closing||generation!=historyGeneration)return;job.run();}});
 }
 private void showHistoryActions(WallpaperMedia.Item item,boolean mayOwn){
  new AlertDialog.Builder(this).setTitle(item.name).setItems(new String[]{"加入並設為主畫面素材","加入並設為鎖定畫面素材","開啟檔案","移除紀錄／管理檔案"},(d,which)->{if(which<2)addWallpaper(item,which);else if(which==2){try{Intent view=new Intent(Intent.ACTION_VIEW);view.setDataAndType(Uri.parse(item.uri),"video".equals(item.kind)?"video/*":"image/*");view.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);startActivity(view);}catch(Exception e){toast("請從相簿或桌布預覽開啟");}}else showRemove(item,mayOwn);}).show();
 }
 private static final class MediaPreview {
  final String summary;final android.graphics.Bitmap bitmap;
  MediaPreview(String s,android.graphics.Bitmap b){summary=s;bitmap=b;}
 }
 private static long metadataNumber(android.media.MediaMetadataRetriever r,int key){try{return Long.parseLong(r.extractMetadata(key));}catch(Exception e){return -1;}}
 private MediaPreview readMediaPreview(WallpaperMedia.Item item){
  MediaPreview cached=previews.get(item.uri);if(cached!=null)return cached;
  Uri u=Uri.parse(item.uri);long size=-1;
  try{
   if("file".equals(u.getScheme()))size=new File(u.getPath()).length();
   else try(Cursor c=getContentResolver().query(u,new String[]{android.provider.OpenableColumns.SIZE},null,null,null)){if(c!=null&&c.moveToFirst()&&!c.isNull(0))size=c.getLong(0);}
  }catch(Exception ignored){}
  ArrayList<String> parts=new ArrayList<>();android.graphics.Bitmap bitmap=null;
  android.media.MediaMetadataRetriever r=new android.media.MediaMetadataRetriever();
  try{
   r.setDataSource(this,u);
   long width=metadataNumber(r,android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH),height=metadataNumber(r,android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT),rotation=metadataNumber(r,android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION);
   if(rotation==90||rotation==270){long t=width;width=height;height=t;}
   if(width>0&&height>0)parts.add(width+" × "+height);
   long ms=metadataNumber(r,android.media.MediaMetadataRetriever.METADATA_KEY_DURATION);
   if(ms>=0){long sec=ms/1000;parts.add(String.format(Locale.ROOT,"%02d:%02d:%02d",sec/3600,(sec/60)%60,sec%60));}
   if(Build.VERSION.SDK_INT>=27&&!Thread.currentThread().isInterrupted()){
    try{bitmap=r.getScaledFrameAtTime(0,android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC,dp(128),dp(96));}catch(Exception ignored){}
   }
  }catch(Exception ignored){}finally{try{r.release();}catch(Exception ignored){}}
  if(size>=0)parts.add(String.format(Locale.ROOT,"%.2f MB",size/1048576.0));
  MediaPreview result=new MediaPreview(parts.isEmpty()?"無法讀取影片資訊":android.text.TextUtils.join("  ｜  ",parts),bitmap);
  if(!parts.isEmpty()&&!Thread.currentThread().isInterrupted())previews.put(item.uri,result);
  return result;
 }
 private void showImportedVideo(WallpaperMedia.Item item){
  LinearLayout layout=new LinearLayout(this);layout.setOrientation(LinearLayout.VERTICAL);layout.setPadding(dp(16),dp(8),dp(16),dp(8));
  ImageView thumb=new ImageView(this);thumb.setScaleType(ImageView.ScaleType.FIT_CENTER);thumb.setImageResource(android.R.drawable.ic_media_play);layout.addView(thumb,new LinearLayout.LayoutParams(-1,dp(120)));
  TextView details=label(layout,"正在讀取實際影片資訊…",15);
  AlertDialog dialog=new AlertDialog.Builder(this).setTitle("已匯入 MP4").setView(layout).setNegativeButton("只保留紀錄",null).create();
  label(layout,item.name,14);
  button(layout,"加入主畫面動態桌布",()->{dialog.dismiss();addWallpaper(item,0);});
  button(layout,"加入鎖定畫面動態桌布",()->{dialog.dismiss();addWallpaper(item,1);});
  dialog.show();
  previewWorker.submit(()->{MediaPreview p=readMediaPreview(item);runOnUiThread(()->{if(!closing&&dialog.isShowing()){details.setText(p.summary);if(p.bitmap!=null)thumb.setImageBitmap(p.bitmap);}});});
 }
 private void clearAllRecords(){
  if(records().length()==0){toast("尚無下載紀錄");return;}
  new AlertDialog.Builder(this).setTitle("全部清除下載紀錄？").setMessage("只清空此清單，手機相簿及已加入主畫面／鎖定畫面的桌布素材都會保留。").setNegativeButton("取消",null).setPositiveButton("全部清除",(d,w)->{
   if(prefs.edit().remove("items").commit()){refreshHistory();state.setText("已清除全部下載紀錄（保留檔案）");}else toast("無法儲存紀錄變更，請重試");
  }).show();
 }
 private void removeRecord(String uri){JSONArray old=records(),a=new JSONArray();for(int i=0;i<old.length();i++){JSONObject o=old.optJSONObject(i);if(o!=null&&!uri.equals(o.optString("uri")))a.put(o);}if(prefs.edit().putString("items",a.toString()).commit()){refreshHistory();state.setText("已移除紀錄");}else toast("無法儲存紀錄變更，請重試");}
 private void showRemove(WallpaperMedia.Item item,boolean mayOwn){
  boolean canDelete=mayOwn&&ownedDownload(item)&&!wallpaperProtected(item);
  AlertDialog.Builder b=new AlertDialog.Builder(this).setTitle(item.name).setMessage(canDelete?"僅清除紀錄會保留相簿檔案。也可選擇同時刪除本程式下載的檔案。":"此素材已加入桌布、由外部匯入，或無法確認檔案安全性；僅可清除紀錄，原始檔案會保留。").setNegativeButton("取消",null).setPositiveButton("僅清除紀錄",(d,w)->removeRecord(item.uri));
  if(canDelete)b.setNeutralButton("同時刪除檔案",(d,w)->new AlertDialog.Builder(this).setTitle("永久刪除檔案？").setMessage("將刪除手機中的 "+item.name+"，並移除下載紀錄。此動作無法復原。").setNegativeButton("取消",null).setPositiveButton("確認刪除",(dd,ww)->deleteDownloaded(item,mayOwn)).show());
  b.show();
 }
 // Legacy records have no source flag. Only allow deletion if MediaStore ownership
 // and the exact app-created folder/name are verified (or the private legacy folder).
 private boolean ownedDownload(WallpaperMedia.Item item){
  try{
   Uri u=Uri.parse(item.uri);
   if(!item.name.matches("Pinterest_[0-9]+\\.(mp4|gif|jpg|jpeg|png|webp)"))return false;
   if("file".equals(u.getScheme())){
    File dir=new File(getFilesDir(),"pinterest_downloads").getCanonicalFile();
    File f=new File(u.getPath()).getCanonicalFile();
    return f.isFile()&&dir.equals(f.getParentFile())&&item.name.equals(f.getName());
   }
   if(Build.VERSION.SDK_INT<29||!"content".equals(u.getScheme())||!"media".equals(u.getAuthority()))return false;
   String expected="video".equals(item.kind)?"Movies/PinterestWallpaper/":"Pictures/PinterestWallpaper/";
   try(Cursor c=getContentResolver().query(u,new String[]{MediaStore.MediaColumns.OWNER_PACKAGE_NAME,MediaStore.MediaColumns.RELATIVE_PATH,MediaStore.MediaColumns.DISPLAY_NAME},null,null,null)){
    return c!=null&&c.moveToFirst()&&getPackageName().equals(c.getString(0))&&expected.equals(c.getString(1))&&item.name.equals(c.getString(2));
   }
  }catch(Exception ex){return false;}
 }
 // Resolve document aliases when possible. If identity cannot be established,
 // fail closed instead of risking deletion of an active or queued wallpaper.
 private Uri mediaIdentity(Uri u){
  if("content".equals(u.getScheme())&&"media".equals(u.getAuthority()))return u;
  if(Build.VERSION.SDK_INT>=31&&"content".equals(u.getScheme()))try{return MediaStore.getMediaUri(this,u);}catch(Exception ignored){}
  return null;
 }
 private boolean wallpaperProtected(WallpaperMedia.Item target){
  try{
   Uri u=Uri.parse(target.uri);Uri targetMedia=mediaIdentity(u);
   for(String pref:new String[]{VideoWallpaperActivity.PREF,VideoWallpaperActivity.LOCK_PREF}){
    for(WallpaperMedia.Item item:WallpaperMedia.items(getSharedPreferences(pref,MODE_PRIVATE))){
     if(item.uri.startsWith("template:"))continue;
     if(target.uri.equals(item.uri)||target.name.equals(item.name))return true;
     Uri other=Uri.parse(item.uri);
     if("file".equals(u.getScheme())&&"file".equals(other.getScheme())){
      if(new File(u.getPath()).getCanonicalFile().equals(new File(other.getPath()).getCanonicalFile()))return true;
      continue;
     }
     Uri otherMedia=mediaIdentity(other);
     if(targetMedia==null||otherMedia==null)return true;
     // Treat identical IDs conservatively even if URI volume aliases differ.
     long id=ContentUris.parseId(targetMedia),otherId=ContentUris.parseId(otherMedia);
     if(id<0||otherId<0||id==otherId)return true;
    }
   }
   return false;
  }catch(Exception ex){return true;}
 }
 private void deleteDownloaded(WallpaperMedia.Item item,boolean mayOwn){
  if(!mayOwn||!ownedDownload(item)||wallpaperProtected(item)){toast("素材受到保護或無法確認檔案，未刪除");return;}
  try{
   Uri u=Uri.parse(item.uri);
   boolean deleted="file".equals(u.getScheme())?new File(u.getPath()).delete():getContentResolver().delete(u,null,null)==1;
   if(!deleted){toast("刪除失敗，下載紀錄已保留");return;}
   removeRecord(item.uri);toast("檔案已刪除");
  }catch(Exception ex){toast("無法刪除檔案，下載紀錄已保留");}
 }
 private void addWallpaper(WallpaperMedia.Item item,int slot){
  try(InputStream in=getContentResolver().openInputStream(Uri.parse(item.uri))){if(in==null)throw new IOException();}catch(Exception e){toast("素材已不存在或無法讀取");return;}
  SharedPreferences p=getSharedPreferences(slot==0?VideoWallpaperActivity.PREF:VideoWallpaperActivity.LOCK_PREF,MODE_PRIVATE);
  ArrayList<WallpaperMedia.Item> list=WallpaperMedia.items(p);
  if(WallpaperMedia.index(list,item.uri)<0){if(list.size()>=50){toast("桌布素材已達 50 個，請先移除不需要的項目");return;}list.add(item);}
  WallpaperMedia.save(p,list,item);
  toast("已設為目前素材，請進入即時預覽／調整／套用");
  startActivity(new Intent(this,VideoWallpaperActivity.class));
 }
 @Override protected void onDestroy(){closing=true;if(mediaWebDialog!=null)mediaWebDialog.dismiss();if(task!=null)task.cancel(true);HttpURLConnection c=active;if(c!=null)c.disconnect();worker.shutdownNow();if(previewTask!=null)previewTask.cancel(true);previewWorker.shutdownNow();previews.evictAll();super.onDestroy();}
}
