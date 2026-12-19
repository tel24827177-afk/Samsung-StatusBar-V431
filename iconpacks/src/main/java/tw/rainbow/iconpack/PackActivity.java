package tw.rainbow.iconpack;
import android.app.Activity;
import android.os.Bundle;
import android.widget.TextView;
public final class PackActivity extends Activity {
 @Override public void onCreate(Bundle saved){super.onCreate(saved);TextView t=new TextView(this);t.setPadding(32,64,32,32);t.setTextSize(20);t.setText(getApplicationInfo().loadLabel(getPackageManager())+"\n127 款圖示\n請在三星主題公園 → 圖示 → 建立新項目 → 圖示包中選擇本圖示包，再儲存及套用。");setContentView(t);}
}
