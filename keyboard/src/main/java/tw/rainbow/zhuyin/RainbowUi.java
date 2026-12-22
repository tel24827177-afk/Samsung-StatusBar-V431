package tw.rainbow.zhuyin;

import android.app.*;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;
import java.util.WeakHashMap;

/** Shared settings-page appearance only. Never changes IME, overlay or wallpaper artwork. */
public final class RainbowUi {
 private RainbowUi(){}
 public static final String[] NAMES={"極光炫彩","深海藍紫","星河霓虹","暮光橙粉","翠綠冰藍","夢幻粉紫"};
 private static final int[][] COLORS={
  {0xff5ff6ff,0xff6871ff,0xffbd68ff,0xffff65c0,0xffffa65a,0xff67f5c1},
  {0xff52acff,0xff4b66ff,0xff9b76ff,0xff5765c9,0xff80bdff,0xffaab5ff},
  {0xffff64d3,0xff975bff,0xff5e75ff,0xff32dfff,0xffbf8bff,0xffff7cb5},
  {0xffffbb72,0xffff8268,0xffff6d9c,0xffda74d2,0xfff2a16d,0xffffb7cb},
  {0xff54f5c4,0xff27c5c9,0xff50baff,0xff6ae3ec,0xff86f9b9,0xff56aaf8},
  {0xffff91ec,0xffd578ff,0xff957bff,0xffff8cad,0xffb2a1ff,0xfff5b3fa}};
 private static SharedPreferences prefs(Context c){return c.getSharedPreferences("wallpaper_ui",Context.MODE_PRIVATE);}
 public static int choice(Context c){return Math.max(0,Math.min(NAMES.length-1,prefs(c).getInt("rainbow_ui_theme",0)));}
 public static boolean synced(Context c){return prefs(c).getBoolean("rainbow_ui_sync",true);}
 public static boolean simple(Context c){return prefs(c).getBoolean("rainbow_ui_simple",false);}
 public static int fingerprint(Context c){return choice(c)*4+(synced(c)?2:0)+(simple(c)?1:0);}
 public static int[] colors(Context c){int[] a=COLORS[choice(c)],out=new int[7];System.arraycopy(a,0,out,0,6);out[6]=a[0];return out;}
 private static int mix(int a,int b,float f){return Color.rgb((int)(Color.red(a)*(1-f)+Color.red(b)*f),(int)(Color.green(a)*(1-f)+Color.green(b)*f),(int)(Color.blue(a)*(1-f)+Color.blue(b)*f));}
 public static int background(Context c){return mix(0xff080d28,colors(c)[1],.07f);}
 private static int dp(Context c,float n){return Math.round(n*c.getResources().getDisplayMetrics().density);}
 public static Drawable pageBackground(Context c){int[] a=colors(c);return new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{mix(background(c),a[0],.14f),background(c),mix(background(c),a[2],.16f)});}
 public static Drawable glass(Context c,int index){int[] a=colors(c);int x=a[Math.floorMod(index,6)],y=a[Math.floorMod(index+2,6)];GradientDrawable g=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{mix(background(c),x,.30f),0xff141b3b,mix(background(c),y,.26f)});g.setCornerRadius(dp(c,13));g.setStroke(dp(c,1),mix(x,y,.38f));return g;}
 public static void darkTheme(Activity a){if(synced(a))a.setTheme(android.R.style.Theme_Material_NoActionBar);}
 public static void window(Activity a){if(!synced(a))return;a.getWindow().setStatusBarColor(background(a));a.getWindow().setNavigationBarColor(background(a));a.getWindow().getDecorView().setSystemUiVisibility(a.getWindow().getDecorView().getSystemUiVisibility()&~(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR));}
 public static TextView heading(Context c,String title){TextView h=new TextView(c);h.setText(title);h.setTextSize(19);h.setTypeface(Typeface.DEFAULT,Typeface.BOLD);h.setGravity(Gravity.CENTER_VERTICAL);h.setPadding(dp(c,12),dp(c,12),dp(c,8),dp(c,9));h.setTag("rainbow-section");h.setTextColor(synced(c)?colors(c)[0]:0xff326caa);return h;}
 public static void stylePage(View root){if(!synced(root.getContext()))return;View v=root;while(v.getParent() instanceof View){View parent=(View)v.getParent();if(parent instanceof ScrollView){parent.setBackground(pageBackground(root.getContext()));break;}v=parent;}if(root instanceof LinearLayout){Drawable b=root.getBackground();if(b instanceof ColorDrawable)root.setBackgroundColor(Color.TRANSPARENT);}styleTree(root,null);}
 public static void styleTree(View view,WeakHashMap<View,Boolean> seen){
  Context c=view.getContext();if(!synced(c)||"palette-swatch".equals(view.getTag()))return;
  if(seen==null||!seen.containsKey(view)){
   if(seen!=null)seen.put(view,true);
   int control=colors(c)[0];ColorStateList active=new ColorStateList(new int[][]{{-android.R.attr.state_enabled},{android.R.attr.state_checked},{}},new int[]{0xff646b85,control,0xff9aa5c9});
   if(view instanceof Switch){Switch sw=(Switch)view;sw.setThumbTintList(active);sw.setTrackTintList(active);sw.setTextColor(Color.WHITE);}
   else if(view instanceof CompoundButton){((CompoundButton)view).setButtonTintList(active);((CompoundButton)view).setTextColor(Color.WHITE);}
   else if(view instanceof Button){Button b=(Button)view;Drawable bg=b.getBackground();boolean plain=!(bg instanceof ColorDrawable);if(plain){b.setBackgroundTintList(null);b.setBackground(glass(c,Math.floorMod(b.getText().toString().hashCode(),6)));b.setTextColor(Color.WHITE);b.setAllCaps(false);}}
   else if(view instanceof SeekBar){SeekBar s=(SeekBar)view;s.setProgressTintList(ColorStateList.valueOf(control));s.setThumbTintList(ColorStateList.valueOf(control));}
   else if(view instanceof EditText){EditText e=(EditText)view;e.setTextColor(Color.WHITE);e.setHintTextColor(0xffaeb9db);e.setBackgroundTintList(ColorStateList.valueOf(control));}
   else if(view instanceof TextView){TextView t=(TextView)view;if("rainbow-section".equals(t.getTag()))t.setTextColor(control);else if(!(t.getBackground() instanceof ColorDrawable)&&!(t.getBackground() instanceof GradientDrawable))t.setTextColor(0xffedf1ff);}
   else if(view instanceof Spinner){view.setBackgroundTintList(ColorStateList.valueOf(control));}
  }
  if(view instanceof ViewGroup){ViewGroup g=(ViewGroup)view;for(int i=0;i<g.getChildCount();i++)styleTree(g.getChildAt(i),seen);}
 }
 public static void picker(Activity a,Runnable legacy){
  LinearLayout body=new LinearLayout(a);body.setOrientation(1);body.setPadding(dp(a,12),dp(a,6),dp(a,12),dp(a,12));body.setBackground(pageBackground(a));
  final int[] chosen={choice(a)};final boolean[] mode={simple(a)};Button[] buttons=new Button[NAMES.length];
  for(int i=0;i<NAMES.length;i+=3){LinearLayout row=new LinearLayout(a);body.addView(row);for(int j=i;j<Math.min(i+3,NAMES.length);j++){final int k=j;Button b=new Button(a);buttons[k]=b;b.setAllCaps(false);b.setText(NAMES[k]+(k==chosen[0]?" ✓":""));b.setTextColor(Color.WHITE);GradientDrawable bg=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{mix(0xff141b3b,COLORS[k][0],.38f),mix(0xff141b3b,COLORS[k][2],.45f)});bg.setCornerRadius(dp(a,10));bg.setStroke(dp(a,1),COLORS[k][0]);b.setBackgroundTintList(null);b.setBackground(bg);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(a,64),1);lp.setMargins(dp(a,3),dp(a,3),dp(a,3),dp(a,3));row.addView(b,lp);b.setOnClickListener(v->{chosen[0]=k;for(int n=0;n<buttons.length;n++)buttons[n].setText(NAMES[n]+(n==k?" ✓":""));});}}
  CheckBox sync=new CheckBox(a);sync.setText("所有功能頁跟隨主選單主題");sync.setTextColor(Color.WHITE);sync.setChecked(synced(a));body.addView(sync);
  RadioGroup modes=new RadioGroup(a);modes.setOrientation(0);RadioButton basic=new RadioButton(a),full=new RadioButton(a);basic.setId(View.generateViewId());full.setId(View.generateViewId());basic.setText("簡易模式");full.setText("完整模式");basic.setTextColor(Color.WHITE);full.setTextColor(Color.WHITE);modes.addView(basic);modes.addView(full);modes.check(mode[0]?basic.getId():full.getId());modes.setOnCheckedChangeListener((g,id)->mode[0]=id==basic.getId());body.addView(modes);
  TextView note=new TextView(a);note.setText("只調整設定介面，不改變鍵盤實際主題、狀態列或桌布效果。");note.setTextColor(0xffc7d4fc);body.addView(note);
  new AlertDialog.Builder(a).setTitle("更換主題・首頁模式").setView(body).setNegativeButton("取消",null).setNeutralButton("原有淺色／深色／自訂色",(d,w)->legacy.run()).setPositiveButton("套用",(d,w)->{prefs(a).edit().putInt("rainbow_ui_theme",chosen[0]).putBoolean("rainbow_ui_sync",sync.isChecked()).putBoolean("rainbow_ui_simple",mode[0]).apply();a.recreate();}).show();
 }
}
