package tw.rainbow.crystal.iconpack;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.provider.Settings;
import android.graphics.Color;
import android.widget.*;
import android.view.Gravity;
import android.graphics.drawable.GradientDrawable;

public final class MainActivity extends Activity {
    private LinearLayout root;
    private static final String PARK="com.samsung.android.themedesigner", THEMES="com.samsung.android.themestore", GOOD="com.samsung.android.goodlock";
    private final String[] keys={"phone","camera","gallery","messages","contacts","settings","clock","calendar","folder","browser","flashlight","apps","line","chatgpt","chrome","gmail","maps","youtube","calculator","playstore","bank","translate","wifi","notes"};
    private final String[] labels={"電話","相機","相簿","訊息","聯絡人","設定","時鐘","日曆","我的檔案","瀏覽器","手電筒","應用程式","LINE","ChatGPT","Chrome","Gmail","地圖","YouTube","計算機","Play 商店","網路銀行","翻譯","Wi-Fi","備忘錄"};
    private int dp(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private void info(String s,int size){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(Color.rgb(40,40,65));t.setPadding(0,dp(10),0,dp(8));root.addView(t);}
    private void button(String s,Runnable r){Button b=new Button(this);b.setAllCaps(false);b.setText(s);root.addView(b);b.setOnClickListener(v->r.run());}
    private boolean launch(String pkg){
        try{Intent i=getPackageManager().getLaunchIntentForPackage(pkg);if(i!=null){startActivity(i);return true;}}catch(Exception ignored){}
        return false;
    }
    private void park(){if(!launch(PARK)&&!launch(GOOD))new AlertDialog.Builder(this).setTitle("找不到主題公園").setMessage("請從 Galaxy Store 安裝 Good Lock 與 Theme Park，再回到這裡操作。").setPositiveButton("確定",null).show();}
    private void themes(){if(!launch(THEMES)){new AlertDialog.Builder(this).setTitle("請手動開啟 Galaxy Themes").setMessage("長按三星主畫面空白處 → 主題 → 選單 → 我的項目。").setPositiveButton("開啟手機設定",(d,w)->startActivity(new Intent(Settings.ACTION_SETTINGS))).setNegativeButton("取消",null).show();}}
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        ScrollView scroll=new ScrollView(this);root=new LinearLayout(this);root.setOrientation(1);root.setPadding(dp(20),dp(16),dp(20),dp(28));root.setBackgroundColor(0xfff6f5fb);scroll.addView(root);setContentView(scroll);
        info("七彩水晶圖示包 V1.0 TEST01",24);
        info("獨立圖示包・不修改七彩狀態列 APK，也不需要無障礙、Root 或背景服務。圖示由三星主題公園套用。",15);
        button("套用七彩水晶圖示（開啟主題公園）",()->new AlertDialog.Builder(this).setTitle("套用整組圖示").setMessage("主題公園 → 圖示 → 建立新項目 → 圖示包／第三方圖示包 → 七彩水晶圖示包 → 儲存 → 套用。未對應的 APP 可能仍顯示原圖示，依主題公園版本而異。").setPositiveButton("開啟主題公園",(d,w)->park()).setNegativeButton("取消",null).show());
        button("恢復原廠圖示",()->new AlertDialog.Builder(this).setTitle("只恢復原廠圖示").setMessage("在主題公園的圖示頁選 Default／預設；若找不到，請到 Galaxy Themes → 選單 → 我的項目 → 圖示 → 預設 → 套用。此按鈕只開啟三星設定入口，不會清除桌布或七彩三鍵設定。").setPositiveButton("主題公園",(d,w)->park()).setNeutralButton("Galaxy Themes",(d,w)->themes()).setNegativeButton("取消",null).show());
        button("恢復三星原廠完整主題",()->new AlertDialog.Builder(this).setTitle("恢復完整原廠主題？").setMessage("Galaxy Themes → 選單 → 我的項目 → 主題 → 預設 → 套用。完整主題可能更換目前的桌布、鎖屏、時鐘及系統顏色；請先確認你願意更換。七彩狀態列的資料不會由本圖示包清除。").setPositiveButton("開啟 Galaxy Themes",(d,w)->themes()).setNegativeButton("取消",null).show());
        info("24 款七彩水晶素材",20);
        LinearLayout row=null;int cols=getResources().getConfiguration().screenWidthDp>=600?4:3;
        for(int i=0;i<keys.length;i++){
            if(i%cols==0){row=new LinearLayout(this);root.addView(row);}
            LinearLayout tile=new LinearLayout(this);tile.setOrientation(1);tile.setGravity(Gravity.CENTER);
            ImageView im=new ImageView(this);int id=getResources().getIdentifier("crystal_"+keys[i],"drawable",getPackageName());if(id!=0)im.setImageResource(id);
            tile.addView(im,new LinearLayout.LayoutParams(dp(74),dp(74)));
            TextView t=new TextView(this);t.setText(labels[i]);t.setTextColor(0xff303040);t.setGravity(Gravity.CENTER);tile.addView(t);
            row.addView(tile,new LinearLayout.LayoutParams(0,dp(110),1));
        }
        info("提醒：三星的主題套用與還原需要在三星介面確認。此 APK 不會在背景強制更換主題，不會清除原本任何設定。",14);
    }
}
