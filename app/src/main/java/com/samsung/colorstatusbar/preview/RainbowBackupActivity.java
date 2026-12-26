package com.samsung.colorstatusbar.preview;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;
import java.util.zip.*;

/** Local, user-selected SAF files only; no network, no other apps' private data. */
public final class RainbowBackupActivity extends Activity {
 private static final int SAVE_SETTINGS=801,LOAD_SETTINGS=802,APK_FOLDER=803,LOAD_APKS=804,MANAGE_FOLDER=805,UNKNOWN=806;
 private static final String INSTALL_RESULT="com.samsung.colorstatusbar.preview.BACKUP_INSTALL_RESULT";
 private static final long MAX_MEDIA=4L*1024*1024*1024, MAX_JSON=8L*1024*1024;
 private static final int MAX_FILES=5000;
 private static final String[] GROUPS={"共用介面與色盤","七彩注音鍵盤","彩色狀態列・電池・底部三鍵・智慧省電","七彩邊框","鎖屏時鐘","主題與圖示設定","影片動態桌布設定","下載器設定","自訂鍵盤背景、主題與已匯入桌布素材"};
 private static final String[][] PREFS={
  {"wallpaper_ui"},
  {"style"},
  {"com.samsung.colorstatusbar.StatusBarSettingsActivity","StatusBarSettingsActivity"},
  {"edge"},
  {"rainbow_lock_clock"},
  {"GlassThemeActivity","com.samsung.colorstatusbar.preview.GlassThemeActivity","smart_icon_exports_v1"},
  {"local_video_wallpaper","local_video_wallpaper_lock"},
  {"pinterest_downloads"},
  {}
 };
 private static final String[] MEDIA={"keyboard-themes","wallpaper_album","glass_theme"};
 private final ExecutorService worker=Executors.newSingleThreadExecutor();
 private final ArrayDeque<Uri> installQueue=new ArrayDeque<>();
 private boolean busy=false,installing=false,destroyed=false;
 private boolean[] selectedGroups=new boolean[GROUPS.length];
 private ArrayList<PackageInfo> selectedApps=new ArrayList<>();
 private TextView status;
 private LinearLayout root;
 private int dp(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
 @Override public void onCreate(Bundle b){tw.rainbow.zhuyin.RainbowUi.darkTheme(this);super.onCreate(b);Arrays.fill(selectedGroups,true);show();if(INSTALL_RESULT.equals(getIntent().getAction()))handleInstallResult(getIntent());}
 @Override protected void onNewIntent(Intent i){super.onNewIntent(i);if(INSTALL_RESULT.equals(i.getAction()))handleInstallResult(i);}
 @Override protected void onDestroy(){destroyed=true;worker.shutdown();super.onDestroy();}
 private void show(){
  getWindow().setStatusBarColor(0xff080d28);getWindow().setNavigationBarColor(0xff080d28);getWindow().getDecorView().setSystemUiVisibility(0);
  ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);if(tw.rainbow.zhuyin.RainbowUi.synced(this))scroll.setBackground(tw.rainbow.zhuyin.RainbowUi.pageBackground(this));else scroll.setBackgroundColor(0xff080d28);
  root=new LinearLayout(this);root.setOrientation(1);root.setPadding(dp(12),dp(8),dp(12),dp(24));scroll.addView(root);setContentView(scroll);
  TextView header=label("🌈 七彩備份與還原中心",25);header.setGravity(Gravity.CENTER);root.addView(header);labelAdd("本機儲存・不需要 Root・不會上傳資料");
  button("返回首頁",()->finish());
  heading("① 七彩設定備份與還原");
  button("備份設定｜選擇要備份的內容",this::chooseSettings);
  button("還原設定｜選擇七彩備份檔",()->pick(LOAD_SETTINGS,Intent.ACTION_OPEN_DOCUMENT,"*/*",false));
  heading("② 全手機 APK 備份");
  button("已安裝的 APP｜單選・多選・全部備份",()->chooseApps(false));
  button("包含系統 APP｜顯示完整清單",()->chooseApps(true));
  heading("③ APK 還原與備份管理");
  button("選擇 APK／APKS｜依序重新安裝",()->pick(LOAD_APKS,Intent.ACTION_OPEN_DOCUMENT,"*/*",true));
  button("備份資料夾｜查看・分享・刪除",()->folder(MANAGE_FOLDER));
  status=label("尚未執行備份或還原",15);status.setPadding(dp(8),dp(12),dp(8),dp(12));root.addView(status);
  labelAdd("注意：APK 備份不含其他 APP 私人設定、聊天紀錄或登入資料。系統權限、三星原廠主題及外部檔案授權需重新設定。備份檔未加密，請保存於自己掌控的資料夾。");
  int mode=getIntent().getIntExtra("mode",0);if(mode==1)status.setText("請選擇七彩設定備份，或其他 APP 安裝檔備份。");if(mode==2)status.setText("請選擇七彩設定備份檔，或 APK／APKS 安裝檔。");
  tw.rainbow.zhuyin.RainbowUi.window(this);tw.rainbow.zhuyin.RainbowUi.stylePage(root);
 }
 private TextView label(String s,int size){TextView v=new TextView(this);v.setText(s);v.setTextSize(size);v.setTextColor(Color.WHITE);return v;}
 private void labelAdd(String s){TextView t=label(s,14);t.setTextColor(0xffc9d3fa);t.setPadding(dp(6),dp(6),dp(6),dp(6));root.addView(t);}
 private void heading(String s){TextView t=label(s,19);t.setTypeface(android.graphics.Typeface.DEFAULT,1);t.setTextColor(0xffb5eaff);t.setPadding(dp(4),dp(15),0,dp(5));root.addView(t);}
 private void button(String s,Runnable r){Button b=new Button(this);b.setAllCaps(false);b.setText(s);b.setTextSize(16);b.setTextColor(Color.WHITE);GradientDrawable g=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xff333c83,0xff18213e,0xff402b72});g.setCornerRadius(dp(13));g.setStroke(dp(1),0xff8faaff);b.setBackground(g);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,dp(55));lp.setMargins(0,dp(4),0,dp(4));root.addView(b,lp);b.setOnClickListener(v->{if(busy||installing){toast("正在處理，請先完成目前操作");return;}r.run();});}
 private void toast(String s){if(!destroyed)Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
 private void report(String s){runOnUiThread(()->{if(!destroyed){status.setText(s);toast(s);}});}
 private interface Work {void run() throws Exception;}
 private void work(String title,Work task){if(busy)return;busy=true;status.setText(title);worker.execute(()->{try{task.run();}catch(Exception e){report("未完成："+message(e));}finally{runOnUiThread(()->busy=false);}});}
 private static String message(Exception e){String s=e.getMessage();return s==null?e.getClass().getSimpleName():s;}
 private void pick(int request,String action,String mime,boolean multi){Intent i=new Intent(action);i.addCategory(Intent.CATEGORY_OPENABLE);i.setType(mime);i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,multi);if(request==SAVE_SETTINGS)i.putExtra(Intent.EXTRA_TITLE,"Fold8Ultra_RainbowBackup_"+stamp()+".rbk");startActivityForResult(i,request);}
 private void folder(int request){startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION),request);}
 private static String stamp(){return new SimpleDateFormat("yyyyMMdd_HHmmss",Locale.ROOT).format(new Date());}
 private void chooseSettings(){new AlertDialog.Builder(this).setTitle("選擇要備份的內容").setMultiChoiceItems(GROUPS,selectedGroups,(d,i,on)->selectedGroups[i]=on).setNegativeButton("取消",null).setPositiveButton("選擇儲存位置",(d,w)->{boolean any=false;for(boolean v:selectedGroups)any|=v;if(any)pick(SAVE_SETTINGS,Intent.ACTION_CREATE_DOCUMENT,"application/octet-stream",false);else toast("至少選擇一項設定");}).show();}
 private void chooseApps(boolean system){
  work("正在讀取已安裝的 APP",()->{
   ArrayList<PackageInfo> list=new ArrayList<>();PackageManager pm=getPackageManager();
   for(PackageInfo p:pm.getInstalledPackages(0)){ApplicationInfo a=p.applicationInfo;if(a==null||a.sourceDir==null)continue;if(!system&&(a.flags&ApplicationInfo.FLAG_SYSTEM)!=0&&(a.flags&ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)==0)continue;list.add(p);}
   list.sort(Comparator.comparing(p->p.applicationInfo.loadLabel(pm).toString(),String.CASE_INSENSITIVE_ORDER));
   String[] labels=new String[list.size()];boolean[] checked=new boolean[list.size()];
   for(int i=0;i<list.size();i++){PackageInfo p=list.get(i);long bytes=new File(p.applicationInfo.sourceDir).length();if(p.applicationInfo.splitSourceDirs!=null)for(String f:p.applicationInfo.splitSourceDirs)bytes+=new File(f).length();labels[i]=p.applicationInfo.loadLabel(pm)+"  "+p.versionName+"  "+String.format(Locale.ROOT,"%.1f MB",bytes/1048576d)+"\n"+p.packageName;}
   runOnUiThread(()->{if(destroyed)return;ListView apps=new ListView(this);apps.setChoiceMode(ListView.CHOICE_MODE_MULTIPLE);apps.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_list_item_multiple_choice,labels){
    @Override public View getView(int pos,View convert,android.view.ViewGroup parent){CheckedTextView row=(CheckedTextView)super.getView(pos,convert,parent);try{android.graphics.drawable.Drawable icon=list.get(pos).applicationInfo.loadIcon(pm);icon.setBounds(0,0,dp(36),dp(36));row.setCompoundDrawables(icon,null,null,null);row.setCompoundDrawablePadding(dp(9));}catch(Exception ignored){row.setCompoundDrawables(null,null,null,null);}return row;}
   });apps.setOnItemClickListener((parent,view,pos,id)->checked[pos]=apps.isItemChecked(pos));AlertDialog d=new AlertDialog.Builder(this).setTitle("選擇備份 APP（"+list.size()+"）").setView(apps).setNeutralButton("全選／取消全選",null).setNegativeButton("取消",null).setPositiveButton("選擇資料夾",(di,w)->{selectedApps.clear();for(int i=0;i<checked.length;i++)if(checked[i])selectedApps.add(list.get(i));if(selectedApps.isEmpty())toast("請選擇 APP");else folder(APK_FOLDER);}).create();d.setOnShowListener(v->d.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(btn->{boolean all=true;for(boolean c:checked)all&=c;for(int i=0;i<checked.length;i++){checked[i]=!all;apps.setItemChecked(i,!all);}}));d.show();status.setText("已讀取 "+list.size()+" 個 APP");});
  });
 }
 @Override protected void onActivityResult(int request,int result,Intent data){super.onActivityResult(request,result,data);
  if(request==UNKNOWN){if(getPackageManager().canRequestPackageInstalls())nextInstall();else{installQueue.clear();toast("尚未允許安裝未知應用程式");}return;}
  if(result!=RESULT_OK||data==null)return;Uri uri=data.getData();
  if(request==SAVE_SETTINGS&&uri!=null){boolean[] selected=selectedGroups.clone();work("正在備份七彩設定",()->backupSettings(uri,selected));}
  else if(request==LOAD_SETTINGS&&uri!=null){new AlertDialog.Builder(this).setTitle("還原七彩設定？").setMessage("只合併備份中所選的七彩設定及素材，不清除其他 APP 資料。相同名稱的設定或素材會被取代；請使用自己建立的備份。").setNegativeButton("取消",null).setPositiveButton("還原",(d,w)->work("驗證並還原備份",()->restoreSettings(uri))).show();}
  else if(request==APK_FOLDER&&uri!=null){ArrayList<PackageInfo> list=new ArrayList<>(selectedApps);work("正在備份 "+list.size()+" 個 APP",()->backupApks(uri,list));}
  else if(request==MANAGE_FOLDER&&uri!=null){work("讀取備份檔案",()->manage(uri));}
  else if(request==LOAD_APKS){ArrayList<Uri> items=new ArrayList<>();if(data.getClipData()!=null){for(int i=0;i<data.getClipData().getItemCount();i++)items.add(data.getClipData().getItemAt(i).getUri());}else if(uri!=null)items.add(uri);if(!items.isEmpty())confirmInstall(items);}
 }
 private static boolean secret(String key){String s=key.toLowerCase(Locale.ROOT);return s.startsWith("home_label_")||s.contains("api_key")||s.contains("apikey")||s.contains("secret")||s.contains("password")||s.contains("credential")||s.contains("access_token")||s.contains("auth_token")||s.contains("cookie")||s.contains("authorization")||s.contains("bearer")||s.contains("diagnostic");}
 private boolean allowedPref(String n){for(String[] group:PREFS)for(String s:group)if(s.equals(n))return true;return false;}
 private static JSONObject typed(Object v)throws JSONException{
  JSONObject j=new JSONObject();if(v instanceof Boolean)j.put("t","b").put("v",v);else if(v instanceof Integer)j.put("t","i").put("v",v);else if(v instanceof Long)j.put("t","l").put("v",v.toString());else if(v instanceof Float)j.put("t","f").put("v",v.toString());else if(v instanceof String)j.put("t","s").put("v",v);else if(v instanceof Set){JSONArray a=new JSONArray();for(Object x:(Set<?>)v)if(x instanceof String)a.put(x);j.put("t","set").put("v",a);}else throw new JSONException("不支援的設定型別");return j;
 }
 private static void apply(SharedPreferences.Editor e,String key,JSONObject j)throws JSONException{
  switch(j.getString("t")){case "b":e.putBoolean(key,j.getBoolean("v"));break;case "i":e.putInt(key,j.getInt("v"));break;case "l":e.putLong(key,Long.parseLong(j.getString("v")));break;case "f":float f=Float.parseFloat(j.getString("v"));if(Float.isNaN(f)||Float.isInfinite(f))throw new JSONException("錯誤數值");e.putFloat(key,f);break;case "s":e.putString(key,j.getString("v"));break;case "set":JSONArray a=j.getJSONArray("v");HashSet<String> s=new HashSet<>();for(int i=0;i<a.length();i++)s.add(a.getString(i));e.putStringSet(key,s);break;default:throw new JSONException("未知設定型別");}
 }
 private void backupSettings(Uri uri,boolean[] selected)throws Exception{
  File tmp=File.createTempFile("rainbow-settings-",".rbk",getCacheDir());
  try{
   JSONObject settings=new JSONObject();JSONArray groups=new JSONArray();for(int i=0;i<selected.length;i++)if(selected[i]){groups.put(GROUPS[i]);for(String n:PREFS[i]){JSONObject values=new JSONObject();for(Map.Entry<String,?> item:getSharedPreferences(n,MODE_PRIVATE).getAll().entrySet())if(!secret(item.getKey()))values.put(item.getKey(),typed(item.getValue()));if(values.length()>0)settings.put(n,values);}}
   JSONObject manifest=new JSONObject().put("format","rainbow-settings").put("schema",1).put("package",getPackageName()).put("version","4.31-TEST258").put("created",System.currentTimeMillis()).put("groups",groups).put("settings",settings);
   byte[] json=manifest.toString().getBytes("UTF-8");if(json.length>MAX_JSON)throw new IOException("設定資料過大");
   long[] count={0,0};try(ZipOutputStream z=new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(tmp)))){z.putNextEntry(new ZipEntry("settings.json"));z.write(json);z.closeEntry();if(selected[8])for(String n:MEDIA)addMedia(z,new File(getFilesDir(),n),"media/"+n,count);}
   try(ZipFile z=new ZipFile(tmp)){if(z.getEntry("settings.json")==null)throw new IOException("備份驗證失敗");}
   writeVerified(tmp,uri);report("七彩設定備份成功："+groups.length()+" 類，"+count[0]+" 個素材，"+size(tmp.length()));
  }catch(Exception e){try{DocumentsContract.deleteDocument(getContentResolver(),uri);}catch(Exception ignored){}throw e;}finally{tmp.delete();}
 }
 private void addMedia(ZipOutputStream z,File f,String name,long[] count)throws Exception{
  if(!f.exists())return;if(!f.getCanonicalPath().startsWith(getFilesDir().getCanonicalPath()+File.separator))throw new IOException("不允許的素材路徑");
  if(f.isDirectory()){File[] files=f.listFiles();if(files!=null)for(File c:files)addMedia(z,c,name+"/"+c.getName(),count);return;}
  if(++count[0]>MAX_FILES||f.length()>MAX_MEDIA-count[1])throw new IOException("素材容量或數量超出限制");count[1]+=f.length();
  z.putNextEntry(new ZipEntry(name));try(InputStream in=new FileInputStream(f)){copy(in,z,MAX_MEDIA);}z.closeEntry();
 }
 private boolean mediaName(String name){if(name.contains("\\")||name.startsWith("/")||name.contains("//"))return false;String[] pieces=name.split("/");if(pieces.length<3||!pieces[0].equals("media"))return false;boolean ok=false;for(String n:MEDIA)ok|=n.equals(pieces[1]);for(String p:pieces)if(p.isEmpty()||p.equals(".")||p.equals(".."))return false;return ok;}
 private void restoreSettings(Uri uri)throws Exception{
  File stage=new File(getCacheDir(),"rainbow-restore-"+UUID.randomUUID());if(!stage.mkdirs())throw new IOException("無法建立暫存空間");JSONObject data=null;long total=0;int count=0;HashSet<String> seen=new HashSet<>();
  try{
   try(InputStream in=open(uri);ZipInputStream z=new ZipInputStream(new BufferedInputStream(in))){
    for(ZipEntry entry;(entry=z.getNextEntry())!=null;){String n=entry.getName();if(entry.isDirectory()||!seen.add(n)||++count>MAX_FILES+1)throw new IOException("備份檔案格式不正確");
     if(n.equals("settings.json")){ByteArrayOutputStream b=new ByteArrayOutputStream();copy(z,b,MAX_JSON);data=new JSONObject(b.toString("UTF-8"));}
     else if(mediaName(n)){File f=new File(stage,n);if(!f.getCanonicalPath().startsWith(stage.getCanonicalPath()+File.separator))throw new IOException("不允許的檔案路徑");File parent=f.getParentFile();if(!parent.isDirectory()&&!parent.mkdirs())throw new IOException("暫存資料夾失敗");try(OutputStream o=new FileOutputStream(f)){total+=copy(z,o,MAX_MEDIA-total);}}
     else throw new IOException("不支援的備份內容："+n);z.closeEntry();
    }
   }
   if(data==null||!"rainbow-settings".equals(data.optString("format"))||data.optInt("schema")!=1||!getPackageName().equals(data.optString("package")))throw new IOException("不是此版本支援的七彩備份檔");
   JSONObject sets=data.getJSONObject("settings");ArrayList<SharedPreferences.Editor> edits=new ArrayList<>();int keys=0;
   for(Iterator<String> it=sets.keys();it.hasNext();){String name=it.next();if(!allowedPref(name))throw new IOException("未知設定分類");SharedPreferences pref=getSharedPreferences(name,MODE_PRIVATE);Map<String,?> existing=pref.getAll();SharedPreferences.Editor edit=pref.edit();JSONObject values=sets.getJSONObject(name);
    for(Iterator<String> k=values.keys();k.hasNext();){String key=k.next();if(secret(key))continue;JSONObject v=values.getJSONObject(key);Object old=existing.get(key);if(old!=null&&!typed(old).getString("t").equals(v.getString("t")))throw new IOException("設定型別與目前版本不相容："+key);apply(edit,key,v);keys++;}edits.add(edit);
   }
   File media=new File(stage,"media");if(media.isDirectory())restoreMedia(media,getFilesDir());
   for(SharedPreferences.Editor edit:edits)if(!edit.commit())throw new IOException("部分設定寫入失敗，請檢查剩餘容量後重試");
   sendBroadcast(new Intent("edge.preview.ACCESS_REFRESH").setPackage(getPackageName()));
   report("已合併還原 "+keys+" 個設定；請返回首頁，必要時重新啟動 APP／相關服務，外部素材與系統權限可能需要重選。");
  }finally{remove(stage);}
 }
 private void restoreMedia(File source,File dest)throws Exception{File[] list=source.listFiles();if(list==null)return;for(File f:list){File out=new File(dest,f.getName());if(!out.getCanonicalPath().startsWith(getFilesDir().getCanonicalPath()+File.separator))throw new IOException("素材路徑不正確");if(f.isDirectory()){if(!out.isDirectory()&&!out.mkdirs())throw new IOException("建立素材資料夾失敗");restoreMedia(f,out);}else{android.util.AtomicFile atomic=new android.util.AtomicFile(out);FileOutputStream o=atomic.startWrite();try(InputStream in=new FileInputStream(f)){copy(in,o,MAX_MEDIA);atomic.finishWrite(o);}catch(Exception e){atomic.failWrite(o);throw e;}}}}
 private static void remove(File f){if(f.isDirectory()){File[] children=f.listFiles();if(children!=null)for(File c:children)remove(c);}f.delete();}
 private InputStream open(Uri u)throws IOException{InputStream in=getContentResolver().openInputStream(u);if(in==null)throw new IOException("無法讀取檔案");return in;}
 private static long copy(InputStream in,OutputStream out,long max)throws IOException{byte[] b=new byte[65536];long n=0;int r;while((r=in.read(b))!=-1){if(r>max-n)throw new IOException("檔案超出容量限制");out.write(b,0,r);n+=r;}return n;}
 private static byte[] digest(InputStream in)throws Exception{try(InputStream x=in){MessageDigest d=MessageDigest.getInstance("SHA-256");byte[] b=new byte[65536];for(int n;(n=x.read(b))!=-1;)d.update(b,0,n);return d.digest();}}
 private void writeVerified(File src,Uri dst)throws Exception{if(src.length()<=0)throw new IOException("拒絕空白檔案");byte[] expected=digest(new FileInputStream(src));try(InputStream in=new FileInputStream(src);OutputStream out=getContentResolver().openOutputStream(dst,"wt")){if(out==null)throw new IOException("無法寫入選定資料夾");copy(in,out,MAX_MEDIA+MAX_JSON+10485760);}if(!Arrays.equals(expected,digest(open(dst))))throw new IOException("檔案 SHA-256 驗證失敗");}
 private static String size(long n){return String.format(Locale.ROOT,"%.1f MB",n/1048576d);}
 private static class Doc{Uri uri;String name;long bytes;Doc(Uri u,String n,long b){uri=u;name=n;bytes=b;}}
 private Uri treeRoot(Uri tree){return DocumentsContract.buildDocumentUriUsingTree(tree,DocumentsContract.getTreeDocumentId(tree));}
 private ArrayList<Doc> docs(Uri tree)throws Exception{ArrayList<Doc> out=new ArrayList<>();Uri children=DocumentsContract.buildChildDocumentsUriUsingTree(tree,DocumentsContract.getTreeDocumentId(tree));String[] projection={DocumentsContract.Document.COLUMN_DOCUMENT_ID,DocumentsContract.Document.COLUMN_DISPLAY_NAME,DocumentsContract.Document.COLUMN_SIZE,DocumentsContract.Document.COLUMN_MIME_TYPE};try(Cursor c=getContentResolver().query(children,projection,null,null,null)){if(c==null)throw new IOException("無法讀取資料夾");while(c.moveToNext()){if(DocumentsContract.Document.MIME_TYPE_DIR.equals(c.getString(3)))continue;out.add(new Doc(DocumentsContract.buildDocumentUriUsingTree(tree,c.getString(0)),c.getString(1),c.getLong(2)));}}return out;}
 private void backupApks(Uri tree,ArrayList<PackageInfo> list)throws Exception{
  ArrayList<Doc> existing=docs(tree);int ok=0,skip=0,fail=0;StringBuilder errors=new StringBuilder();
  for(PackageInfo p:list){File tmp=null;Uri target=null;try{
   ApplicationInfo a=p.applicationInfo;boolean split=a.splitSourceDirs!=null&&a.splitSourceDirs.length>0;String ext=split?".apks":".apk";String base=p.packageName+"_v"+(Build.VERSION.SDK_INT>=28?p.getLongVersionCode():p.versionCode);
   tmp=File.createTempFile("rainbow-apk-",ext,getCacheDir());
   if(split){try(ZipOutputStream z=new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(tmp)))){zipApk(z,new File(a.sourceDir),"base.apk");for(int i=0;i<a.splitSourceDirs.length;i++)zipApk(z,new File(a.splitSourceDirs[i]),"split_"+i+".apk");}}else{try(InputStream in=new FileInputStream(a.sourceDir);OutputStream out=new FileOutputStream(tmp)){if(copy(in,out,MAX_MEDIA)<=0)throw new IOException("空白安裝檔");}}
   byte[] hash=digest(new FileInputStream(tmp));boolean duplicate=false,collision=false;for(Doc d:existing)if((d.name.equals(base+ext)||d.name.startsWith(base+"_"))&&(d.name.endsWith(ext)||d.name.endsWith(ext+".zip"))){collision=true;try{if(d.bytes==tmp.length()&&Arrays.equals(hash,digest(open(d.uri)))){duplicate=true;break;}}catch(Exception ignored){}}
   if(duplicate){skip++;continue;}String name=base+(collision?"_"+stamp():"")+ext;
   target=DocumentsContract.createDocument(getContentResolver(),treeRoot(tree),split?"application/octet-stream":"application/vnd.android.package-archive",name);if(target==null)throw new IOException("無法建立備份檔");writeVerified(tmp,target);existing.add(new Doc(target,name,tmp.length()));ok++;target=null;
  }catch(Exception e){fail++;if(errors.length()<1800)errors.append("\n").append(p.packageName).append("：").append(message(e));if(target!=null)try{DocumentsContract.deleteDocument(getContentResolver(),target);}catch(Exception ignored){}}
  finally{if(tmp!=null)tmp.delete();}
  final String progress="APK 備份進度 "+(ok+skip+fail)+"/"+list.size();runOnUiThread(()->{if(!destroyed)status.setText(progress);});
  }
  report("完成：成功 "+ok+"，相同檔案略過 "+skip+"，失敗 "+fail+errors);
 }
 private static void zipApk(ZipOutputStream z,File file,String name)throws Exception{if(file.length()<=0)throw new IOException("空白分割檔");ZipEntry entry=new ZipEntry(name);entry.setTime(0);z.putNextEntry(entry);try(InputStream in=new FileInputStream(file)){copy(in,z,MAX_MEDIA);}z.closeEntry();}
 private void manage(Uri tree)throws Exception{ArrayList<Doc> list=docs(tree);list.removeIf(d->{String n=d.name.toLowerCase(Locale.ROOT);return !n.endsWith(".apk")&&!n.endsWith(".apks")&&!n.endsWith(".rbk")&&!n.endsWith(".rbk.zip")&&!n.endsWith(".apks.zip");});list.sort((a,b)->a.name.compareToIgnoreCase(b.name));String[] labels=new String[list.size()];for(int i=0;i<labels.length;i++)labels[i]=list.get(i).name+"\n"+size(list.get(i).bytes);
  runOnUiThread(()->{if(destroyed)return;status.setText("找到 "+list.size()+" 個備份檔");new AlertDialog.Builder(this).setTitle("備份資料夾（"+list.size()+"）").setItems(labels,(d,i)->manageDoc(tree,list.get(i))).setNegativeButton("關閉",null).show();});
 }
 private void manageDoc(Uri tree,Doc d){new AlertDialog.Builder(this).setTitle(d.name).setItems(new String[]{"分享備份檔","永久刪除"},(di,i)->{if(i==0){Intent send=new Intent(Intent.ACTION_SEND).setType("*/*").putExtra(Intent.EXTRA_STREAM,d.uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);send.setClipData(ClipData.newRawUri(d.name,d.uri));startActivity(Intent.createChooser(send,"分享備份檔"));}else new AlertDialog.Builder(this).setTitle("永久刪除這個備份檔？").setMessage(d.name).setNegativeButton("取消",null).setPositiveButton("刪除",(x,y)->work("刪除備份",()->{if(!DocumentsContract.deleteDocument(getContentResolver(),d.uri))throw new IOException("刪除未成功");report("已刪除備份檔");manage(tree);})).show();}).setNegativeButton("取消",null).show();}
 private String displayName(Uri uri){try(Cursor c=getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){if(c!=null&&c.moveToFirst())return c.getString(0);}catch(Exception ignored){}return "unknown.apk";}
 private void confirmInstall(ArrayList<Uri> items){new AlertDialog.Builder(this).setTitle("還原 "+items.size()+" 個安裝檔？").setMessage("請確認檔案來源可信。每個 APP 仍需 Android 安裝確認；簽章不符、舊版或不相容版本可能被拒絕。").setNegativeButton("取消",null).setPositiveButton("開始安裝",(d,w)->{installQueue.clear();installQueue.addAll(items);if(!getPackageManager().canRequestPackageInstalls()){startActivityForResult(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+getPackageName())),UNKNOWN);}else nextInstall();}).show();}
 private void nextInstall(){if(destroyed)return;Uri uri=installQueue.poll();if(uri==null){installing=false;status.setText("安裝流程結束，請確認系統顯示的結果。");return;}installing=true;status.setText("準備安裝："+displayName(uri));worker.execute(()->{try{install(uri);}catch(Exception e){runOnUiThread(()->{toast("安裝未完成："+message(e));installing=false;nextInstall();});}});}
 private void install(Uri uri)throws Exception{
  String name=displayName(uri).toLowerCase(Locale.ROOT);boolean split=name.endsWith(".apks")||name.endsWith(".apks.zip");if(!split&&!name.endsWith(".apk"))throw new IOException("請選擇 APK 或 APKS");
  PackageInstaller installer=getPackageManager().getPackageInstaller();PackageInstaller.SessionParams params=new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);if(Build.VERSION.SDK_INT>=31)params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED);
  int id=installer.createSession(params);boolean committed=false;
  try(PackageInstaller.Session session=installer.openSession(id);InputStream in=open(uri)){
   if(split){HashSet<String> seen=new HashSet<>();long total=0;int files=0;try(ZipInputStream zip=new ZipInputStream(new BufferedInputStream(in))){for(ZipEntry e;(e=zip.getNextEntry())!=null;){String n=e.getName();if(e.isDirectory()||!n.matches("[A-Za-z0-9_.-]+\\.apk")||!seen.add(n)||++files>300)throw new IOException("APKS 格式錯誤");try(OutputStream out=session.openWrite(n,0,-1)){long size=copy(zip,out,MAX_MEDIA-total);if(size<=0)throw new IOException("空白 APK");total+=size;session.fsync(out);}zip.closeEntry();}}if(!seen.contains("base.apk"))throw new IOException("APKS 缺少 base.apk");}
   else{try(OutputStream out=session.openWrite("base.apk",0,-1)){if(copy(in,out,MAX_MEDIA)<=0)throw new IOException("空白 APK");session.fsync(out);}}
   Intent callback=new Intent(this,RainbowBackupActivity.class).setAction(INSTALL_RESULT).setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP|Intent.FLAG_ACTIVITY_CLEAR_TOP);
   PendingIntent pi=PendingIntent.getActivity(this,id,callback,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_MUTABLE);
   session.commit(pi.getIntentSender());committed=true;
  }finally{if(!committed)try{installer.abandonSession(id);}catch(Exception ignored){}}
 }
 private void handleInstallResult(Intent i){int code=i.getIntExtra(PackageInstaller.EXTRA_STATUS,PackageInstaller.STATUS_FAILURE);if(code==PackageInstaller.STATUS_PENDING_USER_ACTION){Intent confirm=i.getParcelableExtra(Intent.EXTRA_INTENT);if(confirm!=null){try{startActivity(confirm);}catch(Exception e){toast("無法開啟系統安裝畫面");installing=false;installQueue.clear();}}return;}
  String result=code==PackageInstaller.STATUS_SUCCESS?"安裝成功":"安裝未完成："+i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);toast(result);status.setText(result);installing=false;if(!installQueue.isEmpty())nextInstall();
 }
}
