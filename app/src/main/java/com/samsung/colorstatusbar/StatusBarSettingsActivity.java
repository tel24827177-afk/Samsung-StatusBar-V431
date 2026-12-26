package com.samsung.colorstatusbar;

import android.Manifest;
import android.app.Activity;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.ComponentName;
import android.view.accessibility.AccessibilityManager;
import java.util.List;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.app.Dialog;
import android.widget.GridLayout;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.ArrayAdapter;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;

/** V2 full settings: one-line date, live icons, editable palette and rainbow animation. */
public class StatusBarSettingsActivity extends SettingsThemeActivity {
    private LinearLayout root;
    private TextView state;
    private SharedPreferences settings;
    private Spinner colorTarget;
    private EditText hexField;
    private View colorPreview;
    private CheckBox colorItemRainbow;
    private TextView navigationSummary;
    private boolean updatingColorSelection;

    // The original V3 color keys (0-8) remain unchanged, so existing settings
    // are preserved when upgrading. Each additional symbol has its own key.
    static final String[] COLOR_KEYS = {
        "background_color", "time_color", "seconds_color", "date_color",
        "wifi_color", "cell_color", "network_color", "battery_color", "other_color",
        "weekday_color", "battery_number_color", "battery_fill_color",
        "airplane_color", "alarm_color", "bluetooth_color", "vibrate_color",
        "silent_color", "nfc_color", "vpn_color", "dnd_color"
    };
    static final String[] COLOR_NAMES = {
        "狀態列背景", "時間（時、分）", "秒數", "日期（年月日）",
        "Wi-Fi 訊號格數", "手機訊號格數", "4G／5G 文字", "電池外框", "其他圖標舊版預設色",
        "星期幾", "電池內百分比數字", "電池電量填充",
        "飛航模式", "鬧鐘", "藍牙", "震動模式",
        "靜音模式", "NFC", "VPN", "勿擾模式"
    };
    static final int[] DEFAULT_COLORS = {
        0xFF242733, 0xFFFFD54F, 0xFFFFD54F, 0xFFA5D6A7,
        0xFF4FC3F7, 0xFF81C784, 0xFF81C784, 0xFFFF8A80, 0xFFCE93D8,
        0xFFA5D6A7, 0xFFFFFFFF, 0xFFFF8A80,
        0xFFCE93D8, 0xFFCE93D8, 0xFFCE93D8, 0xFFCE93D8,
        0xFFCE93D8, 0xFFCE93D8, 0xFFCE93D8, 0xFFCE93D8
    };
    // Fall back to the user's V2/V3 colors until individual values are edited.
    static int getIndividualColor(SharedPreferences settings, int index) {
        String key = COLOR_KEYS[index];
        if (settings.contains(key)) return settings.getInt(key, DEFAULT_COLORS[index]);
        if (index == 9) return settings.getInt("date_color", DEFAULT_COLORS[3]);
        if (index == 11) return settings.getInt("battery_color", DEFAULT_COLORS[7]);
        if (index >= 12) return settings.getInt("other_color", DEFAULT_COLORS[8]);
        return DEFAULT_COLORS[index];
    }
    static final int[] SEVEN_COLORS = { 0xFFFF5252, 0xFFFF9800, 0xFFFFEB3B,
        0xFF4CAF50, 0xFF29B6F6, 0xFF536DFE, 0xFFCE5CFF };
    static final int[] PALETTE = { 0xFFFFFFFF, 0xFF222222, 0xFFFF5252, 0xFFFF9800,
        0xFFFFEB3B, 0xFF4CAF50, 0xFF00BCD4, 0xFF448AFF, 0xFF9575CD, 0xFFE040FB,
        0xFFFF80AB, 0xFFB0BEC5, 0xFFFFD54F, 0xFF81C784 };

    private void showBatteryGallery(String[] styles, Button button) {
        Dialog dialog = new Dialog(this);
        ScrollView scroll = new ScrollView(this);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(12), dp(12), dp(12), dp(12));
        content.setBackgroundColor(0xFF20242B);
        TextView title = new TextView(this);
        title.setText("3Minit 風格電池圖庫｜50 款（41～50參考圖片）");
        title.setTextColor(Color.WHITE);
        title.setTextSize(20);
        title.setPadding(dp(8), dp(8), dp(8), dp(16));
        content.addView(title);
        // TEST24: use weighted LinearLayout rows rather than GridLayout's
        // intrinsic minimum column widths. Long labels and preview views must
        // never force the right column outside the dialog on the cover screen.
        int screenWidth = getResources().getDisplayMetrics().widthPixels;
        int columns = screenWidth / getResources().getDisplayMetrics().density >= 600 ? 3 : 2;
        LinearLayout galleryRows = new LinearLayout(this);
        galleryRows.setOrientation(LinearLayout.VERTICAL);
        LinearLayout currentRow = null;
        for (int i = 0; i < styles.length; i++) {
            final int index = i;
            if (i % columns == 0) {
                currentRow = new LinearLayout(this);
                currentRow.setOrientation(LinearLayout.HORIZONTAL);
                galleryRows.addView(currentRow, new LinearLayout.LayoutParams(-1, dp(158)));
            }
            LinearLayout tile = new LinearLayout(this);
            tile.setOrientation(LinearLayout.VERTICAL);
            tile.setGravity(Gravity.CENTER);
            tile.setPadding(dp(4), dp(8), dp(4), dp(8));
            tile.setClipChildren(true);
            tile.setClipToPadding(true);
            int selected = settings.getInt("battery_style", 0);
            tile.setBackgroundColor(i == selected ? 0xFF285A70 : 0xFF303640);
            OverlayService.BatteryIcon preview = new OverlayService.BatteryIcon(this);
            preview.setStyle(i);
            preview.setBattery(80, false);
            preview.setColor(0xFF4FE9FF);
            preview.setNumberColor(Color.WHITE);
            preview.setFillColor(0xFF4FE9FF);
            preview.setFontSp(26); // TEST23: readable percentage after preview scaling
            // Draw each real BatteryIcon in a fixed virtual canvas, then scale the
            // entire result (including its percentage) to fit its own grid cell.
            View fittedPreview = new View(this) {
                final int virtualWidth = dp(200);
                final int virtualHeight = dp(100);
                @Override protected void onDraw(Canvas canvas) {
                    super.onDraw(canvas);
                    int availableW = getWidth();
                    int availableH = getHeight();
                    if (availableW <= 0 || availableH <= 0) return;
                    float scale = Math.min((float) availableW / virtualWidth,
                                           (float) availableH / virtualHeight);
                    int saved = canvas.save();
                    canvas.clipRect(0, 0, availableW, availableH);
                    canvas.translate((availableW - virtualWidth * scale) / 2f,
                                     (availableH - virtualHeight * scale) / 2f);
                    canvas.scale(scale, scale);
                    preview.measure(
                        View.MeasureSpec.makeMeasureSpec(virtualWidth, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(virtualHeight, View.MeasureSpec.EXACTLY));
                    preview.layout(0, 0, virtualWidth, virtualHeight);
                    preview.draw(canvas);
                    canvas.restoreToCount(saved);
                }
            };
            tile.addView(fittedPreview, new LinearLayout.LayoutParams(-1, dp(96)));
            TextView label = new TextView(this);
            label.setText(styles[i]);
            label.setTextColor(Color.WHITE);
            label.setTextSize(12);
            label.setGravity(Gravity.CENTER);
            label.setMaxLines(2);
            label.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_SIMPLE);
            label.setEllipsize(android.text.TextUtils.TruncateAt.END);
            tile.addView(label, new LinearLayout.LayoutParams(-1, dp(42)));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -1, 1f);
            params.setMargins(dp(2), dp(2), dp(2), dp(2));
            currentRow.addView(tile, params);
            tile.setOnClickListener(v -> {
                settings.edit().putInt("battery_style", index).apply();
                button.setText("開啟電池圖庫｜目前：" + styles[index]);
                dialog.dismiss();
            });
        }
        content.addView(galleryRows, new LinearLayout.LayoutParams(-1, -2));
        Button close = new Button(this);
        close.setText("關閉圖庫");
        close.setOnClickListener(v -> dialog.dismiss());
        content.addView(close);
        styleSettings(close);
        scroll.addView(content);
        dialog.setContentView(scroll);
        android.view.Window window = dialog.getWindow();
        if (window != null) window.setLayout(-1, -2);
        dialog.show();
        window = dialog.getWindow();
        if (window != null) window.setLayout(Math.min(getResources().getDisplayMetrics().widthPixels - dp(24), dp(900)), -1);
    }

    @Override public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        settings = getSharedPreferences(StatusBarSettingsActivity.class.getName(), MODE_PRIVATE);
        SharedPreferences legacy = getPreferences(MODE_PRIVATE);
        if (!settings.contains("left") && legacy.contains("left")) {
            settings.edit().putInt("left", legacy.getInt("left", 12))
                .putInt("right", legacy.getInt("right", 12))
                .putInt("height", legacy.getInt("height", 34)).apply();
        }
        ScrollView scroll = new ScrollView(this);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(12), dp(18), dp(30));
        root.setBackgroundColor(settingsBackground());
        scroll.addView(root);

        heading("三星彩色狀態列 V3｜V4.31", 22);
        note("無障礙浮動列可顯示在頂部，但是否能完整覆蓋原生列、與第三方邊緣燈的前後層次，仍取決於三星系統。這項服務不讀取其他 App 的畫面文字。");
        note("第一次使用：按『啟動／更新』後，到系統『已安裝的應用程式／無障礙』啟用『三星彩色狀態列 V3』。啟用後會自動出現；再回此頁調整樣式。");

        heading("智慧省電", 18);
        addCheckBox("smart_power", "熄屏暫停狀態列更新，亮屏自動恢復", true);
        note("獨立於三星省電模式；熄屏移除狀態列浮動視窗，亮屏後重新建立。若鎖屏或摺疊切換異常，可關閉此選項。亮屏動畫速度及原本邊框設定不變。");
        addCheckBox("smart_power_stage2", "亮屏減少重複運算", true);
        note("快取七彩配色、跳過隱藏圖標動畫、合併重複的尺寸檢查。原有動畫頻率、秒數、充電動畫及邊框維持原樣；可獨立關閉以比較。");
        addCheckBox("smart_power_stage3", "七彩邊框高效率繪圖", true);
        note("以快取漸層取代逐段繪圖，維持原本40毫秒更新及流動速度。固定色不持續重繪；若色彩或方向不符合原本效果，可關閉此選項切回舊引擎。");
        heading("Samsung Wallet｜NFC 直向鎖定", 18);
        addCheckBox(WalletQuiet335.ENABLE, "Samsung Wallet 防干擾模式（建議開啟）", true);
        note("僅解鎖且確認 Samsung Wallet 位於前景時，暫停本 APK 七彩懸浮及畫面取樣。熄屏、鎖屏或離開錢包即解除暫停。不讀取卡片或支付資料。與下方自動鎖定直向獨立運作，可同時開啟。");
        addCheckBox(WalletPortraitLock.ENABLE, "Samsung Wallet 自動鎖定直向", false);
        Button walletPermission321 = new Button(this);
        walletPermission321.setAllCaps(false);
        walletPermission321.setText("授權／檢查修改系統設定");
        root.addView(walletPermission321);
        walletPermission321.setOnClickListener(v -> {
            if(Settings.System.canWrite(this)){
                Toast.makeText(this,"已授權修改系統設定",Toast.LENGTH_SHORT).show();
                return;
            }
            try { startActivity(new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:"+getPackageName()))); }
            catch(Exception e){ Toast.makeText(this,"請至設定 → 應用程式 → 特殊存取 → 修改系統設定授權",Toast.LENGTH_LONG).show(); }
        });
        note("開啟 Samsung Wallet 時鎖定直向，離開或熄屏還原原本旋轉設定。首次須授權修改系統設定並啟用狀態列無障礙服務。只辨識前景套件名稱，不讀取卡片、付款或 NFC 內容。若強制停止後旋轉未恢復，可在快速設定手動恢復自動旋轉。部分系統或錢包頁面可能自行指定方向。");
        heading("位置、大小與間距", 18);
        LinearLayout outerMarginParent=beginSettingsSection("外螢幕｜狀態列邊距");
        addStatusMarginSliders("outer");
        root=outerMarginParent;
        LinearLayout innerMarginParent=beginSettingsSection("內螢幕｜狀態列邊距");
        addStatusMarginSliders("inner");
        root=innerMarginParent;
        note("內外螢幕分開儲存。左側增加：時間日期向右；右側增加：訊號電池向左；上方增加：整排向下。");
        addSlider("height", "狀態列高度", 44, 24, 90, " dp");
        addSlider("icon_spacing", "各圖標間距", 3, 0, 15, " dp");
        addSlider("battery_spacing", "訊號和電池的額外間距", 10, 0, 30, " dp");
        addSlider("other_icon_size", "藍牙／鬧鐘／震動等圖標大小", 19, 12, 34, " dp");
        addSlider("wifi_size", "Wi-Fi 圖標大小", 20, 12, 36, " dp");
        addSlider("cell_size", "手機訊號圖標大小", 20, 12, 36, " dp");
        addSlider("network_text_size", "4G／5G 文字大小", 12, 8, 22, " sp");
        heading("背景與透明度", 18);
        addSlider("background_opacity", "背景不透明度（0=完全透明）", 76, 0, 100, "%");
        addSlider("corner_radius", "狀態列圓角", 8, 0, 25, " dp");

        heading("日期、星期與時間（同一排）", 18);
        addCheckBox("show_date", "顯示年月日（時間右邊）", true);
        addCheckBox("show_weekday", "顯示星期幾（時間右邊）", true);
        addCheckBox("show_seconds", "顯示秒數", true);
        addCheckBox("short_date", "固定使用精簡日期", false);
        addCheckBox("auto_compact_date", "空間不足時自動縮短年月日", true);
        addSlider("date_text_size", "日期／星期字體", 10, 8, 22, " sp");
        addSlider("time_text_size", "時分字體", 16, 10, 30, " sp");
        addSlider("seconds_text_size", "秒數字體", 13, 8, 26, " sp");
        addSlider("date_spacing", "時間與日期間距", 8, 0, 24, " dp");

        heading("訊號、電池和其他圖標", 18);
        addCheckBox("show_wifi", "顯示 Wi-Fi 格數（僅連線時）", true);
        addCheckBox("show_cell", "顯示手機訊號與 4G／5G", true);
        addCheckBox("show_battery", "顯示三星風格電池（數字在電池內）", true);
        addCheckBox("show_bluetooth", "顯示藍牙（開啟時）", true);
        addCheckBox("show_alarm", "顯示鬧鐘（有設定鬧鐘時）", true);
        addCheckBox("show_sound", "顯示震動／靜音圖示", true);
        addCheckBox("show_airplane", "顯示飛航模式", true);
        addCheckBox("show_nfc", "顯示 NFC（預設隱藏 N）", false);
        addCheckBox("show_vpn", "顯示 VPN", true);
        addCheckBox("show_dnd", "顯示勿擾模式", true);
        heading("3Minit 風格電池圖庫｜50 款", 18);
        final String[] batteryStyles = {
            "01 極光波浪", "02 V4.30 原版電池", "03 RGB 五色", "04 數字電量光環",
            "05 金色立體", "06 透明低電量", "07 藍色閃電", "08 藍色電漿閃電",
            "09 七彩透明圓柱", "10 藍色機械能量", "11 經典綠色玻璃", "12 藍色漸層金屬",
            "13 鈦銀藍光圓柱", "14 七彩氣泡液態", "15 紫藍霓虹透明", "16 藍色氣泡科技",
            "17 RGB 七彩霓虹雙環", "18 透明金屬三色能量圓柱", "19 金屬四色電量圓柱", "20 銀黑金屬綠光數位 100%",
            "21 經典藍光斷環", "22 精密機械刻度環", "23 金屬閃電圓環", "24 藍色玻璃氣泡",
            "25 Android 機器人", "26 藍光分段電池", "27 蜂巢科技電池", "28 心電波能量",
            "29 藍光水波電池", "30 綠光閃電電池", "31 RGB 彩虹光環", "32 七彩精密刻度",
            "33 藍色閃電環", "34 紫光閃電金屬", "35 紫色水波能量", "36 水晶透明能量",
            "37 綠光分段科技", "38 七彩分段金屬", "39 紅黑碳纖電池", "40 粉紫貓耳電池",
            "41 彩虹彩鋼圓柱", "42 七彩刻度玻璃圓柱", "43 RGB玻璃光柱",
            "44 彩虹透明玻璃", "45 幻彩霓虹晶體", "46 彩虹波浪金屬",
            "47 藍粉霓虹圓柱", "48 紅藍漸層金屬圓柱",
            "49 粉彩貓咪電池", "50 夢幻貓咪能量電池"
        };
        final Button galleryButton = new Button(this);
        galleryButton.setAllCaps(false);
        galleryButton.setText("開啟電池圖庫｜目前：" + batteryStyles[Math.max(0, Math.min(49, settings.getInt("battery_style", 0)))]);
        galleryButton.setOnClickListener(v -> showBatteryGallery(batteryStyles, galleryButton));
        root.addView(galleryButton);
        note("點選圖庫內的縮圖即可套用。縮圖直接使用狀態列的同一套電池繪製程式，固定預覽 80% 電量；實際電量與個人顏色設定仍以狀態列為準。49、50號只保留透明貓咪及電池；49號顯示即時電量。");
        heading("V4.31｜內外螢幕電池大小與位置", 18);
        addSlider("battery_size_outer", "外螢幕電池寬度（拉長／縮短）", 40, 28, 90, " dp");
        addSlider("battery_height_outer", "外螢幕電池高度（拉高／壓扁）", 20, 16, 60, " dp");
        addSlider("battery_x_outer", "外螢幕左右（100=原位）", 100, 0, 200, " dp");
        addSlider("battery_size_inner", "內螢幕電池寬度（拉長／縮短）", 40, 28, 90, " dp");
        addSlider("battery_height_inner", "內螢幕電池高度（拉高／壓扁）", 20, 16, 60, " dp");
        addSlider("battery_x_inner", "內螢幕左右（100=原位）", 100, 0, 200, " dp");
        addSlider("battery_text_size", "電池內百分比字體", 11, 7, 22, " sp");
        heading("電池獨立設定", 18);
        addCheckBox("battery_follow_rainbow", "電池跟隨狀態列七彩（關閉時保持自訂原色）", false);
        addSlider("battery_opacity", "電池透明度", 100, 20, 100, "%");
        note("寬度和高度可獨立調整電池形狀；左右位置則只移動圖標。數字字體獨立設定，超出圖案時會限制大小以避免裁切。");

        heading("自訂色盤", 18);
        note("先選時間、日期、星期、訊號、電池或各個圖標，再點色塊／輸入 #RRGGBB 儲存。每項都有自己的顏色；更改後會立即更新。若開啟下方的『全部圖標七彩』，會暫時蓋過單獨選色，但不會刪除你的顏色。");
        colorTarget = new Spinner(this);
        ArrayAdapter<String> items = new ArrayAdapter<>(this,
            android.R.layout.simple_spinner_dropdown_item, COLOR_NAMES);
        colorTarget.setAdapter(items);
        root.addView(colorTarget);
        colorTarget.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(android.widget.AdapterView<?> parent, View view, int position, long id) {
                if (hexField != null) {
                    updatingColorSelection = true;
                    hexField.setText(String.format(java.util.Locale.US, "#%06X",
                        getIndividualColor(settings, position) & 0xFFFFFF));
                    if (colorItemRainbow != null)
                        colorItemRainbow.setChecked(settings.getBoolean("rainbow_item_" + COLOR_KEYS[position], false));
                    updatingColorSelection = false;
                    refreshPreview();
                }
            }
            @Override public void onNothingSelected(android.widget.AdapterView<?> parent) {}
        });
        LinearLayout palette = new LinearLayout(this);
        palette.setOrientation(LinearLayout.VERTICAL);
        for (int row = 0; row < 2; row++) {
            LinearLayout line = new LinearLayout(this);
            line.setOrientation(LinearLayout.HORIZONTAL);
            for (int col = 0; col < 7; col++) {
                final int chosenColor = PALETTE[row * 7 + col];
                Button swatch = new Button(this);
                GradientDrawable shape = new GradientDrawable();
                shape.setColor(chosenColor);
                shape.setCornerRadius(dp(9));
                shape.setStroke(dp(1), 0xFF9E9E9E);
                swatch.setBackground(shape);swatch.setTag("palette-swatch");
                LinearLayout.LayoutParams sw = new LinearLayout.LayoutParams(0, dp(38), 1);
                sw.setMargins(dp(2), dp(3), dp(2), dp(3));
                line.addView(swatch, sw);
                swatch.setOnClickListener(v -> applyChosenColor(chosenColor));
            }
            palette.addView(line);
        }
        root.addView(palette);
        LinearLayout custom = new LinearLayout(this);
        custom.setOrientation(LinearLayout.HORIZONTAL);
        custom.setGravity(Gravity.CENTER_VERTICAL);
        hexField = new EditText(this);
        hexField.setSingleLine(true);
        hexField.setText("#242733");
        hexField.setTextSize(16);
        hexField.setInputType(InputType.TYPE_CLASS_TEXT);
        custom.addView(hexField, new LinearLayout.LayoutParams(0, dp(55), 1));
        Button applyHex = new Button(this);
        applyHex.setText("套用顏色");
        custom.addView(applyHex);
        applyHex.setOnClickListener(v -> {
            try { applyChosenColor(Color.parseColor(hexField.getText().toString().trim())); }
            catch (IllegalArgumentException error) { Toast.makeText(this, "請輸入有效色碼，例如 #FF8800", Toast.LENGTH_SHORT).show(); }
        });
        root.addView(custom);
        colorPreview = new View(this);
        root.addView(colorPreview, new LinearLayout.LayoutParams(-1, dp(16)));
        refreshPreview();
        colorItemRainbow = new CheckBox(this);
        colorItemRainbow.setText("只有目前選取的項目使用七彩變色");
        colorItemRainbow.setTextColor(settingsForeground());
        colorItemRainbow.setTextSize(15);
        root.addView(colorItemRainbow);
        colorItemRainbow.setOnCheckedChangeListener((button, checked) -> {
            if (updatingColorSelection) return;
            int at = colorTarget.getSelectedItemPosition();
            if (at < 0 || at >= COLOR_KEYS.length) return;
            settings.edit().putBoolean("rainbow_item_" + COLOR_KEYS[at], checked).apply();
        });
        int currentTarget = colorTarget.getSelectedItemPosition();
        if (currentTarget < 0 || currentTarget >= COLOR_KEYS.length) currentTarget = 0;
        colorItemRainbow.setChecked(settings.getBoolean("rainbow_item_" + COLOR_KEYS[currentTarget], false));

        heading("七彩自動變色（七色可自訂）", 18);
        addCheckBox("rainbow_enabled", "全部時間、日期、星期與圖標七彩循環變色（覆蓋個別靜態色）", false);
        addCheckBox("rainbow_bg", "背景也七彩循環變色", false);
        addSlider("rainbow_period", "七彩循環週期", 7, 2, 30, " 秒");

        note("以下七色依原本順序循環。點選各色按鈕開啟 36 色色盤，選色或微調 RGB 後按套用立即儲存。");
        Spinner rainbowPaletteType333=gradientChoice("rainbow_palette_type","七彩循環色盤",new String[]{"原本七色／自訂","七彩螢光","七彩銀光"});
        gradientListener(rainbowPaletteType333,"rainbow_palette_type",()->{});
        note("七彩螢光與七彩銀光為獨立預設，切回原本七色即可恢復原先自訂色彩。");
        for (int i = 0; i < 7; i++) addRainbowEditor(i);
        LinearLayout statusGradientParent = beginSettingsSection("狀態列｜時鐘式漸層色彩");
        note("原本變色方式保留原有個別顏色與七彩開關。新漸層模式只影響時間、日期、星期、訊號及一般圖標，不修改電池原有圖案或背景。");
        addGradientSettings(RainbowGradient.STATUS,"狀態列");
        root = statusGradientParent;
        LinearLayout batteryGradientParent = beginSettingsSection("電池數字｜時鐘式漸層色彩");
        note("只改電池百分比數字（含 %），原有電池外框、填充、充電圖案、大小及位置不變。原本變色方式保留原設定；跟隨狀態列時沿用其新漸層設定，若狀態列仍使用原本方式則保留原電池數字色。");
        addGradientSettings(RainbowGradient.BATTERY,"電池數字");
        root = batteryGradientParent;
        LinearLayout shadeParent=beginSettingsSection("下拉面板與通知｜七彩字體");
        note("自動追蹤原廠時間／日期及內屏三鍵；鎖屏不擷取畫面、不修改解鎖或讀取通知內容。原廠白字仍可能可見。");
        addCheckBox(ShadeTextGradient.ENABLE,"啟用下拉面板字體實驗",false);
        addCheckBox("shade_text_lock_quick","鎖屏下拉快速設定也顯示七彩",false);
        addCheckBox("shade_text_lock_inner_notice","內螢幕鎖屏左側通知時間／日期也顯示七彩",false);
        LinearLayout quickColors=beginSettingsSection("快速設定面板色彩");
        addGradientSettings(ShadeTextGradient.QUICK,"快速設定面板");root=quickColors;
        LinearLayout noticeColors=beginSettingsSection("通知面板色彩");
        addGradientSettings(ShadeTextGradient.NOTIFY,"通知面板");root=noticeColors;
        addGradientColor("shade_text_backdrop","實驗文字局部底色／透明度",0xff505050);
        note("鎖屏原廠輪廓單次繪製：時間與日期獨立。只調整既有遮罩邊緣透明度，不擴張筆畫。0＝原樣；舊版白邊加粗設定不再套用。");
        addSlider("shade_lock_clock_ink_alpha_v216","鎖屏時鐘輪廓邊緣增益",0,0,20,"%");
        addSlider("shade_lock_date_ink_alpha_v216","鎖屏日期輪廓邊緣增益",0,0,20,"%");
        LinearLayout headerAlignParent=beginSettingsSection("自動定位與時間／日期精準疊合");
        note("自動定位使用三星提供的時間及日期字元座標，不擷取螢幕。若系統未提供，沿用原有位置及手動校正。內外螢幕獨立開關。");
        addCheckBox("shade_text_auto_outer","外螢幕時間／日期自動定位",false);
        addCheckBox("shade_text_auto_inner","內螢幕時間／日期自動定位",false);
        note("像素模式需另行啟用：Android 14 以上在解鎖時暫時擷取原廠面板視窗，只分析時間／日期範圍，不保存或上傳畫面。鎖屏不擷取；可沿用相同文字的記憶體輪廓。內螢幕即使未取得精細字元座標，也可用已確認且範圍合理的原廠時間日期元件進行像素辨識。外螢幕維持原方式；低信心仍沿用字元或手動定位。每個未辨識標籤最多四次，解鎖面板每分鐘最多八輪，內外屏原廠數字輪廓可跨分鐘學習；鎖屏不取樣。診斷保留各面板最近有效紀錄。");
        addCheckBox("shade_text_pixel_outer","外螢幕原廠文字像素辨識",false);
        addCheckBox("shade_text_pixel_inner","內螢幕原廠文字像素辨識",false);
        Button pixelReset=new Button(this);pixelReset.setText("重新自動定位（下次開啟面板）");root.addView(pixelReset);pixelReset.setOnClickListener(v->settings.edit().putInt("shade_text_pixel_reset",settings.getInt("shade_text_pixel_reset",0)+1).apply());
        LinearLayout manualShadeParent=beginSettingsSection("進階手動備援校正");
        note("原廠輪廓成功時不使用以下拉桿。只有原廠辨識不足、使用手動備援時才需要調整。");
        addSlider("shade_text_clock_scale","下拉時間字體大小",80,50,100,"%");
        addSlider("shade_text_date_scale","下拉日期及固定文字大小",76,50,100,"%");
        addSlider("shade_text_cover_stroke","七彩文字覆蓋粗細（0＝原樣；每格約0.1 dp）",8,0,20,"");
        note("舊版共同偏移值只在沒有個別設定時作為備援，以下直接調整四組獨立面板。");
        note("以下為四組獨立手動校正；像素輪廓成功時直接沿用原廠筆畫，不套用手動粗細或偏移。");
        for(String display:new String[]{"outer","inner"})for(String area:new String[]{"quick","notice"}){
            LinearLayout parent=beginSettingsSection((display.equals("outer")?"外螢幕":"內螢幕")+"｜"+(area.equals("quick")?"快速設定":"通知面板")+"獨立校正");
            for(String part:new String[]{"clock","date"}){
                String title=part.equals("clock")?"時間":"日期";
                String old="shade_text_"+display+"_"+part+"_";
                String prefix="shade_text_"+display+"_"+area+"_"+part+"_";
                addSlider(prefix+"width",title+"寬度",settings.getInt(old+"width",100),70,130,"%");
                addSlider(prefix+"x",title+"左右偏移",settings.getInt(old+"x",0),-8,8," dp");
                addSlider(prefix+"y",title+"上下偏移",settings.getInt(old+"y",0),-8,8," dp");
                addSlider(prefix+"stroke",title+"覆蓋粗細",settings.getInt("shade_text_cover_stroke",8),0,20,"");
            }
            Button resetPanel=new Button(this);resetPanel.setText("恢復此面板手動校正預設值");root.addView(resetPanel);
            resetPanel.setOnClickListener(v->new android.app.AlertDialog.Builder(this).setTitle("恢復此面板手動校正？").setMessage("時間與日期寬度 100%、左右及上下 0 dp、覆蓋粗細 8。其他面板及自動定位設定不變。").setNegativeButton("取消",null).setPositiveButton("恢復",(d,w)->{android.content.SharedPreferences.Editor ed=settings.edit();for(String part:new String[]{"clock","date"}){String prefix="shade_text_"+display+"_"+area+"_"+part+"_";ed.putInt(prefix+"width",100).putInt(prefix+"x",0).putInt(prefix+"y",0).putInt(prefix+"stroke",8);}ed.apply();recreate();}).show());
            root=parent;
        }
        root=manualShadeParent;
        root=headerAlignParent;
        Button shadeDiag=new Button(this);shadeDiag.setText("查看／複製下拉面板診斷");root.addView(shadeDiag);
        shadeDiag.setOnClickListener(v->{
            final String record="4.31-TEST337\n"+WalletQuiet335.report337()+"\n"+ShadeTextGradient.report;
            android.app.AlertDialog dialog=new android.app.AlertDialog.Builder(this)
                .setTitle("下拉面板診斷").setMessage(record)
                .setNegativeButton("關閉",null).setPositiveButton("複製完整報告",null).create();
            dialog.setOnShowListener(d->{
                android.widget.TextView message=dialog.findViewById(android.R.id.message);
                if(message!=null)message.setTextIsSelectable(true);
                dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener(button->{
                    android.content.ClipboardManager clipboard=(android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
                    if(clipboard!=null){
                        clipboard.setPrimaryClip(android.content.ClipData.newPlainText("下拉面板診斷",record));
                        android.widget.Toast.makeText(this,"完整診斷報告已複製",android.widget.Toast.LENGTH_SHORT).show();
                    }
                });
            });
            dialog.show();
        });
        root=shadeParent;
        LinearLayout liveParent=beginSettingsSection("快速面板・通知七彩主題（實驗）");
        addCheckBox(PanelLiveColors.ENABLE,"啟用文字與圖標自動辨識",false);
        addCheckBox(PanelLiveColors.PREFIX+"lock","鎖屏面板也啟用（僅已知系統控制項）",false);
        addCheckBox(PanelLiveColors.NATIVE,"原廠像素輪廓（實驗：僅解鎖快速設定）",false);
        note("啟用原廠像素輪廓後，僅在解鎖快速設定視窗取樣已辨識的控制項區域，於本機記憶體重著色，不儲存或上傳畫面；鎖屏與通知面板不取樣。新增底部卡片結構及深淺圖標輪廓辨識；內屏疑似跑馬燈長標籤無精細字元時保留原廠，避免重疊。");
        LinearLayout liveTextParent=beginSettingsSection("快速設定功能文字");
        addLiveColors(PanelLiveColors.TEXT,"功能文字");root=liveTextParent;
        LinearLayout liveNoticeParent=beginSettingsSection("通知面板系統文字");
        addLiveColors(PanelLiveColors.NOTICE,"通知系統文字");root=liveNoticeParent;
        LinearLayout liveIconParent=beginSettingsSection("快速設定圖標");
        addLiveColors(PanelLiveColors.ICON,"圖標");root=liveIconParent;
        Button liveDiag=new Button(this);liveDiag.setText("查看／複製七彩面板辨識診斷");root.addView(liveDiag);
        liveDiag.setOnClickListener(v->{String report=WalletQuiet335.report337()+"\n"+PanelLiveColors.report;new android.app.AlertDialog.Builder(this).setTitle("七彩面板辨識診斷").setMessage(report).setPositiveButton("複製",(d,w)->{android.content.ClipboardManager cb=(android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);cb.setPrimaryClip(android.content.ClipData.newPlainText("七彩面板診斷",report));}).setNegativeButton("關閉",null).show();});
        root=liveParent;

        heading("主畫面字體七彩",18);
        note("三星 One UI Home 專用（實驗）。只在解鎖主畫面／應用程式清單辨識原廠名稱輪廓；不修改圖示、桌布、日曆內容或其他 APP。原廠未提供可靠位置時保留原字。");
        if(!settings.contains(HomeLabelColors.PREFIX+"mode"))settings.edit().putInt(HomeLabelColors.PREFIX+"mode",3).apply();
        addCheckBox(HomeLabelColors.ENABLE,"啟用主畫面字體七彩",false);
        LinearLayout homeLabelParent=beginSettingsSection("主畫面字體七彩｜詳細設定");
        addCheckBox(HomeLabelColors.PREFIX+"outer","外螢幕",true);
        addCheckBox(HomeLabelColors.PREFIX+"inner","內螢幕",true);
        addCheckBox(HomeLabelColors.PREFIX+"icons","主畫面 APP 名稱",true);
        addCheckBox(HomeLabelColors.PREFIX+"drawer","應用程式清單名稱",true);
        addCheckBox(HomeLabelColors.PREFIX+"folders","資料夾名稱",true);
        addCheckBox(HomeLabelColors.PREFIX+"widgets","小工具標題（不含內容）",true);
        addCheckBox(HomeLabelColors.PREFIX+"follow","跟隨下拉通知系統文字顏色",true);
        note("關閉跟隨後使用下方獨立色彩；亮度與透明度沿用色盤和覆蓋不透明度，不強行加粗原廠字形。直向、左右橫向均重新定位。");
        addLiveColors(HomeLabelColors.PREFIX,"主畫面文字");
        Button homeDiag=new Button(this);homeDiag.setText("查看／複製主畫面字體診斷");root.addView(homeDiag);
        homeDiag.setOnClickListener(v->{String report=HomeLabelColors.report;new android.app.AlertDialog.Builder(this).setTitle("主畫面字體七彩診斷").setMessage(report).setPositiveButton("複製",(d,x)->{android.content.ClipboardManager cb=(android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);cb.setPrimaryClip(android.content.ClipData.newPlainText("主畫面字體診斷",report));}).setNegativeButton("關閉",null).show();});
        root=homeLabelParent;

        heading("底部七彩導覽列", 18);
        LinearLayout navGradientParent = beginSettingsSection("三鍵顯示與色彩");
        note("須開啟原本底部三鍵顯示總開關。此處僅改顏色，不會修改已校正的位置。");
        LinearLayout navColors=beginSettingsSection("三鍵色彩與漸層");
        addGradientSettings(RainbowGradient.NAV,"三鍵");root=navColors;
        root = navGradientParent;
        navigationSummary = label("", 15);
        root.addView(navigationSummary);
        refreshNavigationSummary();
        note("已勾選的設定會自動儲存，日常使用不必重複設定。像素辨識可能短暫擷取畫面至記憶體，可在下方設定關閉。");
        LinearLayout navigationParent = beginSettingsSection("自動定位與功能開關");
        addCheckBox("navigation_color_enabled", "底部三鍵跟隨狀態列七彩變色", false);
        addCheckBox("navigation_individual_colors", "三鍵不同顏色（關閉＝三鍵同色）", true);
        addCheckBox("navigation_fold_compat", "摺疊回外螢幕自動恢復（相容模式）", true);
        note("若三星摺疊後誤報導覽列隱藏，嘗試恢復外螢幕七彩三鍵；全螢幕影片若出現多餘圖案，可關閉此相容模式。");
        note("免 Root 透明圖層，不修改原廠按鍵、不攔截觸控。外螢幕直向三鍵保持原設定；橫向依左右側原廠節點定位，未取得節點時以側邊比例預估；內螢幕可另行啟用。手勢、鍵盤及鎖屏不顯示。三星系統可能遮住圖層或仍顯示白色原鍵，若重疊請關閉。");
        heading("外螢幕原廠三鍵自動對位（獨立設定）",18);
        addCheckBox("navigation_outer_pixel_align","外螢幕原廠圖案自動對位（主桌面／解鎖）",false);
        addCheckBox("navigation_outer_pixel_apps","外螢幕一般APP也使用像素自動對位",false);
        note("兩項預設關閉，不影響內螢幕原設定。開啟後僅在外屏直向三鍵模式、解鎖及穩定場景優先擷取原廠底部導覽視窗（Android 14以上）；若不可用才沿用完整螢幕辨識，只分析底部三鍵，不儲存、不上傳。一般APP需另行開啟；鎖屏、通知面板、鍵盤、浮窗不主動截圖。首次三鍵辨識通過即停止；只有失敗才複查，一般場景最多兩次辨識、解鎖後最多三次辨識。同輪亮屏已驗證的場景直接恢復座標，不反覆截圖；已有同場景測量座標時，完整截圖每輪亮屏最多一次，失敗保留舊座標，下次亮屏再確認；原廠視窗辨識時彩色三鍵保持顯示。辨識失敗保留手動定位或同場景已驗證位置。");
        heading("內螢幕七彩三鍵（獨立設定）",18);
        addCheckBox("navigation_inner_enabled","展開大螢幕時顯示七彩三鍵",false);
        note("需開啟上方七彩三鍵總開關。預設依三星 SystemUI 三鍵節點定位；未取得完整節點則不繪製。預設只讀節點範圍，不讀文字、不截圖、不上傳；下方像素對位另行開啟；不修改外螢幕校正。先保留原廠圖案，確認內屏顯示與觸控正常後再設定 NavStar 透明圖案。");
        addCheckBox("navigation_inner_manual","內螢幕手動定位（不使用原廠節點）",false);
        heading("內螢幕原廠三鍵自動對位",18);
        note("預設關閉。開啟後，Android 無障礙服務會在內屏穩定主桌面、解鎖或場景切換時短暫擷取完整螢幕至記憶體，僅分析底部三鍵附近的像素，不儲存、不上傳畫面，不變更手動設定。辨識不確定時保留手動位置，辨識時彩色鍵可能短暫消失，原廠按鍵仍可使用。");
        addCheckBox("navigation_inner_pixel_align","原廠圖案自動對位（主桌面／解鎖後複查）",false);
        note("需開啟內螢幕手動定位。解鎖後會安排最多兩次辨識；第二次保留前次成功的位置，直到取得可信的新結果。若系統未授予截圖能力，請自行重新啟用彩色狀態列無障礙服務。");
        addCheckBox("navigation_inner_pixel_apps","一般APP也使用像素自動對位（另行啟用）",false);
        note("此項會在一般APP切換時暫時擷取完整螢幕。若不希望擷取個人或敏感APP的畫面，請保持關閉。鎖屏、通知面板與可辨識浮窗不主動截圖。 浮窗解鎖或切換背景APP時優先恢復該APP已驗證座標；沒有紀錄時，參考同內屏版面且一致的已辨識座標。參考值不是該APP實測，僅暫存數值，不另行截圖。");
        note("僅在原廠導覽列可見且三鍵模式時繪製。若原廠節點無法取得，可試手動定位；三星工作列靠右時，可將三鍵分別向右調整。");
        root = navigationParent;
        LinearLayout outerParent = beginSettingsSection("外螢幕進階手動校正");
        addSlider("navigation_icon_size", "導覽鍵圖案大小", 20, 14, 28, " dp");
        addSlider("navigation_spread", "左右導覽鍵離中心距離", 29, 20, 36, " %");
        addSlider("navigation_vertical", "導覽鍵上下微調（10＝置中）", 10, 0, 20, " dp");
        addCheckBox("navigation_reverse", "交換最近使用與返回圖案位置", false);
        heading("三鍵獨立位置微調（12＝原位）", 16);
        addSlider("navigation_recent_x", "最近使用鍵｜左右", 12, 0, 24, " dp");
        addSlider("navigation_recent_y", "最近使用鍵｜上下", 12, 0, 24, " dp");
        addSlider("navigation_home_x", "主畫面鍵｜左右", 12, 0, 24, " dp");
        addSlider("navigation_home_y", "主畫面鍵｜上下", 12, 0, 24, " dp");
        addSlider("navigation_back_x", "返回鍵｜左右", 12, 0, 24, " dp");
        addSlider("navigation_back_y", "返回鍵｜上下", 12, 0, 24, " dp");
        note("小於12向左／上，大於12向右／下。只移動彩色圖案，原廠觸控區不變。");
        heading("三鍵像素級精準校正（每次 1 px）", 18);
        note("保留上方原設定。以下使用＋／－立即微調，點數值歸零。位置、寬、高、筆畫粗細各自獨立；主畫面鍵另可調圓角。");
        String[] fineKeys = {"recent","home","back"};
        String[] fineNames = {"最近使用鍵","主畫面鍵","返回鍵"};
        String[] fineFields = {"x","y","width","height","stroke"};
        String[] fineLabels = {"左右","上下","寬度","高度","線條粗細"};
        for (int i=0;i<3;i++) {
            heading(fineNames[i], 16);
            for (int j=0;j<5;j++) {
                int limit = j==4 ? 8 : 16;
                addNavigationFineStepper("navigation_fine_"+fineKeys[i]+"_"+fineFields[j],fineLabels[j],limit);
            }
            if(i==0) {
                addNavigationFineStepper("navigation_recent_gap_adjust","三條線獨立間距",8);
                addSlider("navigation_recent_coverage","最近使用鍵防露白補償",1,0,6," px");
                note("三條線間距可單獨微調，補償只加寬筆畫，不移動中心。補償 0 不額外加寬。");
            }
            if(i==1) {
                addNavigationFineStepper("navigation_fine_home_corner","圓角",12);
                addSlider("navigation_home_coverage", "主畫面鍵防露白輪廓補償", 2, 0, 6, " px");
                note("僅加寬主鍵彩色筆畫，不移動中心、不更改原廠觸控。預設 2 px（內外各約 1 px）；若太粗可調 0。");
            }
        }
        root = outerParent;
        LinearLayout innerParent = beginSettingsSection("內螢幕進階手動校正");
        addSlider("navigation_inner_recent_percent","內屏最近使用鍵｜水平位置",22,1,99," %");
        addSlider("navigation_inner_home_percent","內屏主畫面鍵｜水平位置",50,1,99," %");
        addSlider("navigation_inner_back_percent","內屏返回鍵｜水平位置",78,1,99," %");
        addSlider("navigation_inner_icon_size","內屏導覽鍵大小",18,14,28," dp");
        addSlider("navigation_inner_vertical","內屏三鍵上下（10＝置中）",10,0,20," dp");
        heading("內螢幕三鍵獨立像素校正（每次 1 px）",16);
        for(int i=0;i<3;i++) {
            heading("內屏"+fineNames[i],16);
            for(int j=0;j<5;j++) addNavigationFineStepper("navigation_inner_fine_"+fineKeys[i]+"_"+fineFields[j],fineLabels[j],j==4?8:16);
            if(i==0) {
                addNavigationFineStepper("navigation_inner_recent_gap_adjust","三條線獨立間距",8);
                addSlider("navigation_inner_recent_coverage","最近使用鍵筆畫補償",1,0,6," px");
            }
            if(i==1) {
                addNavigationFineStepper("navigation_inner_fine_home_corner","圓角",12);
                addSlider("navigation_inner_home_coverage","主畫面鍵筆畫補償",2,0,6," px");
            }
        }
        heading("內螢幕三星主畫面｜獨立位置校正",18);
        addCheckBox("navigation_inner_launcher_profile","三星主畫面自動套用獨立位置（手動定位時）",true);
        note("一般APP沿用原本內屏數值。僅在三星 One UI 主畫面使用下方額外偏移，返回一般APP自動復原；不修改已儲存的三鍵校正。保留已儲存的個別校正。");
        addCheckBox("navigation_inner_popup_preview","浮動設定視窗依背景自動預覽校正",true);
        note("開啟後，設定浮窗在三星主畫面上才預覽主畫面校正；浮窗在LINE、電話等APP上或分割畫面時使用一般APP校正。下拉通知面板時保留背景配置，浮動視窗依背後的主畫面或一般APP定位。可在進階相容性與故障排查查看目前場景。");
        addNavigationFineStepper("navigation_inner_app_group_x","一般APP三鍵整體左右",48);
        addNavigationFineStepper("navigation_inner_app_group_y","一般APP三鍵整體上下（負值向上）",48);
        addNavigationFineStepper("navigation_inner_launcher_group_x","主畫面三鍵整體左右",48);
        addSlider("navigation_inner_launcher_vertical","主畫面三鍵額外上下（負值向上）",-20,-40,20," dp");
        for(int i=0;i<3;i++) {
            heading("主畫面專用｜"+fineNames[i],16);
            addNavigationFineStepper("navigation_inner_launcher_"+fineKeys[i]+"_x","額外左右",32);
            addNavigationFineStepper("navigation_inner_launcher_"+fineKeys[i]+"_y","額外上下",32);
        }
        root = innerParent;
        LinearLayout supportParent = beginSettingsSection("進階相容性與故障排查");
        addCheckBox("navigation_native_compare", "原廠三鍵比對模式（只暫停底部彩色鍵）", false);
        note("開啟後保留上方七彩狀態列及邊框，只顯示原廠底部三鍵。關閉即可恢復原本彩色三鍵與校正數值。未讀取畫面或取得原廠圖案座標。");
        addCheckBox("navigation_native_probe", "原廠三鍵節點診斷（預設關閉）", false);
        note("只在開啟時嘗試讀取三星 SystemUI 底部導覽鍵節點範圍，不擷取畫面、不讀取文字、不上傳資料。節點中心不一定等於實際圖案中心；此開關只用於診斷，不修改校正數值。");
        addSlider("navigation_wake_settle_seconds", "亮屏後等待原廠導覽列穩定（0＝立即）", 0, 0, 30, " 秒");
        note("預設 0 秒，不延遲顯示。若亮屏原廠鍵暫時偏移，可試 2～30 秒；等待期間仍可使用原廠鍵。此選項不會改動已儲存的座標，也不保證消除原廠位移。");
        Button navDiagnostic = new Button(this);
        navDiagnostic.setText("查看／複製定位診斷");
        root.addView(navDiagnostic);
        navDiagnostic.setOnClickListener(v -> {
            final String record = OverlayService.navigationDiagnostic + "\n\n"
                + OverlayService.nativeNavigationReport + "\n\n"
                + OverlayService.pixelNavigationReport + "\n\n"
                + OverlayService.navigationWakeTrace;
            new android.app.AlertDialog.Builder(this)
                .setTitle("導覽列定位診斷")
                .setMessage("僅記錄導覽列區域、彩色圖層座標及辨識結果，不含截圖或其他APP文字。\n\n" + record)
                .setNegativeButton("關閉", null)
                .setPositiveButton("複製", (d, which) -> {
                    android.content.ClipboardManager clipboard =
                        (android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
                    if (clipboard != null) clipboard.setPrimaryClip(
                        android.content.ClipData.newPlainText("導覽列定位診斷", record));
                }).show();
        });
        root = supportParent;

        Button start = new Button(this);
        start.setText("啟動／更新彩色狀態列");
        root.addView(start);
        start.setOnClickListener(v -> {
            settings.edit().putBoolean("enabled", true).apply();
            requestOptionalPermissions();
            if (!isAccessibilityEnabled()) {
                state.setText("請在無障礙設定裡啟用『三星彩色狀態列 V3』。啟用後會自動顯示。若系統提示受限制，請先查看 App 資訊的安全設定。");
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                return;
            }
            updateOverlay();
            state.setText("已要求更新無障礙彩色狀態列。");
        });
        Button stop = new Button(this);
        stop.setText("停止彩色狀態列");
        root.addView(stop);
        stop.setOnClickListener(v -> {
            settings.edit().putBoolean("enabled", false).apply();
            updateOverlay();
            state.setText("已停止彩色列畫面。如不再使用，可至系統無障礙設定關閉此服務。");
        });
        state = label("狀態：等待啟動。若訊號或藍牙資料未顯示，請確認權限與系統限制。", 14);
        root.addView(state);
        setContentView(scroll);styleSettings(root);
    }

    private void addStatusMarginSliders(String profile){
        String prefix="status_margin_"+profile+"_";
        addSlider(prefix+"left","左側間距（時間／日期／星期）",settings.getInt("left",12),0,80," dp");
        addSlider(prefix+"right","右側間距（訊號／電池）",settings.getInt("right",12),0,80," dp");
        addSlider(prefix+"top_edge_gap","上方間距（整排上下）",settings.getInt("top_edge_gap",4),0,16," dp");
        Button reset=new Button(this);reset.setText("恢復"+("inner".equals(profile)?"內":"外")+"螢幕預設邊距");root.addView(reset);
        reset.setOnClickListener(v->new android.app.AlertDialog.Builder(this).setTitle("恢復此螢幕的預設邊距？").setMessage("左側 12 dp、右側 12 dp、上方 4 dp。另一螢幕設定不變。").setNegativeButton("取消",null).setPositiveButton("恢復",(d,w)->{settings.edit().putInt(prefix+"left",12).putInt(prefix+"right",12).putInt(prefix+"top_edge_gap",4).apply();recreate();}).show());
    }
    private void addLiveColors(String prefix,String title){
        LinearLayout host=root;
        Spinner mode=gradientChoice(prefix+"mode",title+"色彩模式",PanelLiveColors.MODES);
        LinearLayout fixed=new LinearLayout(this);fixed.setOrientation(1);host.addView(fixed);root=fixed;
        addGradientColor(prefix+"fixed",title+"固定單色",Color.WHITE);
        LinearLayout custom=new LinearLayout(this);custom.setOrientation(1);host.addView(custom);root=custom;
        for(int i=0;i<3;i++)addGradientColor(prefix+"custom"+(i+1),title+"自訂色 "+(i+1),RainbowGradient.CUSTOM_DEFAULTS[i]);
        LinearLayout speed=new LinearLayout(this);speed.setOrientation(1);host.addView(speed);root=speed;addSlider(prefix+"speed","流動速度",4,1,10,"");
        LinearLayout direction=new LinearLayout(this);direction.setOrientation(1);host.addView(direction);root=direction;gradientChoice(prefix+"direction","漸層方向",new String[]{"向右","向左","向下","向上"});
        LinearLayout opacity=new LinearLayout(this);opacity.setOrientation(1);host.addView(opacity);root=opacity;addSlider(prefix+"opacity","覆蓋不透明度",100,0,100,"%");
        root=host;
        Runnable refresh=()->{int m=mode.getSelectedItemPosition();fixed.setVisibility(m==1?View.VISIBLE:View.GONE);custom.setVisibility(m==2||m==4?View.VISIBLE:View.GONE);speed.setVisibility(m>=3?View.VISIBLE:View.GONE);direction.setVisibility(m>=2?View.VISIBLE:View.GONE);opacity.setVisibility(m>0?View.VISIBLE:View.GONE);};
        gradientListener(mode,prefix+"mode",refresh);refresh.run();
    }
    private void addGradientSettings(String prefix,String title){
        LinearLayout host=root;
        Spinner mode=gradientChoice(prefix+"mode",title+"色彩模式",RainbowGradient.BATTERY.equals(prefix)?new String[]{"原本變色方式","動態漸層","固定漸層","固定單色","跟隨狀態列漸層"}:ShadeTextGradient.NOTIFY.equals(prefix)?new String[]{"原本系統顏色","動態漸層","固定漸層","固定單色","跟隨快速設定面板"}:ShadeTextGradient.QUICK.equals(prefix)?new String[]{"原本系統顏色","動態漸層","固定漸層","固定單色"}:RainbowGradient.MODES);
        LinearLayout paletteGroup=new LinearLayout(this);paletteGroup.setOrientation(LinearLayout.VERTICAL);host.addView(paletteGroup);root=paletteGroup;
        Spinner palette=gradientChoice(prefix+"palette",title+"漸層色盤",RainbowGradient.PALETTES);
        LinearLayout customGroup=new LinearLayout(this);customGroup.setOrientation(LinearLayout.VERTICAL);paletteGroup.addView(customGroup);root=customGroup;
        for(int i=0;i<3;i++)addGradientColor(prefix+"custom"+(i+1),title+"自訂色 "+(i+1),RainbowGradient.CUSTOM_DEFAULTS[i]);
        LinearLayout fixedGroup=new LinearLayout(this);fixedGroup.setOrientation(LinearLayout.VERTICAL);host.addView(fixedGroup);root=fixedGroup;
        addGradientColor(prefix+"fixed_color",title+"固定單色",Color.WHITE);
        LinearLayout speedGroup=new LinearLayout(this);speedGroup.setOrientation(LinearLayout.VERTICAL);host.addView(speedGroup);root=speedGroup;
        addSlider(prefix+"speed",title+"流動速度",4,1,10,"");
        LinearLayout directionGroup=new LinearLayout(this);directionGroup.setOrientation(LinearLayout.VERTICAL);host.addView(directionGroup);root=directionGroup;
        gradientChoice(prefix+"direction",title+"流動方向",new String[]{"向右","向左","向下","向上"});
        root=host;
        Runnable refresh=()->{int m=mode.getSelectedItemPosition();boolean gradient=m==1||m==2;paletteGroup.setVisibility(gradient?View.VISIBLE:View.GONE);customGroup.setVisibility(gradient&&palette.getSelectedItemPosition()==5?View.VISIBLE:View.GONE);fixedGroup.setVisibility(m==3?View.VISIBLE:View.GONE);speedGroup.setVisibility(m==1?View.VISIBLE:View.GONE);directionGroup.setVisibility(gradient?View.VISIBLE:View.GONE);};
        gradientListener(mode,prefix+"mode",refresh);gradientListener(palette,prefix+"palette",refresh);refresh.run();
    }
    private void addGradientColor(String key,String name,int def){
        Button b=new Button(this);colorButton(b,name,settings.getInt(key,def));
        if("shade_text_backdrop".equals(key)) backdropButton(b,name,settings.getInt(key,def),settings.getInt("shade_text_backdrop_opacity",0));
        root.addView(b);
        b.setOnClickListener(v->showColorPicker(key,name,def,b));
    }
    private Spinner gradientChoice(String key,String name,String[] values){
        root.addView(label(name,15));Spinner spinner=new Spinner(this);
        spinner.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,values));
        spinner.setSelection(Math.max(0,Math.min(values.length-1,settings.getInt(key,0))));root.addView(spinner);
        gradientListener(spinner,key,()->{});return spinner;
    }
    private void gradientListener(Spinner spinner,String key,Runnable refresh){
        spinner.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){
            public void onNothingSelected(android.widget.AdapterView<?> p){}
            public void onItemSelected(android.widget.AdapterView<?> p,View v,int pos,long id){if(settings.getInt(key,0)!=pos)settings.edit().putInt(key,pos).apply();refresh.run();}
        });
    }

    private void addRainbowEditor(int index) {
        String key = "rainbow_" + index;
        String title = "第 " + (index + 1) + " 色";
        Button button = new Button(this);
        colorButton(button, title, settings.getInt(key, SEVEN_COLORS[index]));
        root.addView(button);
        button.setOnClickListener(v -> showColorPicker(key, title, SEVEN_COLORS[index], button));
    }

 private String hexColor(int color){return String.format(java.util.Locale.ROOT,"#%06X",color&0xffffff);}
 private void colorButton(Button b,String label,int color){
  b.setText(label+"  "+hexColor(color));
  android.graphics.drawable.GradientDrawable chip=new android.graphics.drawable.GradientDrawable();
  chip.setColor(color);chip.setCornerRadius(dp(4));chip.setStroke(dp(1),0xff888888);chip.setBounds(0,0,dp(26),dp(26));
  b.setCompoundDrawables(chip,null,null,null);b.setCompoundDrawablePadding(dp(8));
 }
 private android.graphics.drawable.Drawable alphaSwatch(int color,int opacity){
  final int alpha=Math.round(Math.max(0,Math.min(100,opacity))*255f/100f);
  return new android.graphics.drawable.Drawable(){
   private final android.graphics.Paint p=new android.graphics.Paint();
   @Override public void draw(android.graphics.Canvas c){android.graphics.Rect r=getBounds();int step=Math.max(1,dp(7));int save=c.save();c.clipRect(r);
    for(int y=r.top;y<r.bottom;y+=step)for(int x=r.left;x<r.right;x+=step){p.setColor((((x-r.left)/step+(y-r.top)/step)&1)==0?0xffeeeeee:0xffa0a0a0);c.drawRect(x,y,x+step,y+step,p);}
    p.setColor((color&0xffffff)|(alpha<<24));c.drawRect(r,p);c.restoreToCount(save);
   }
   @Override public void setAlpha(int a){} @Override public void setColorFilter(android.graphics.ColorFilter f){}
   @Override public int getOpacity(){return android.graphics.PixelFormat.OPAQUE;}
  };
 }
 private void backdropButton(Button b,String label,int color,int opacity){
  opacity=Math.max(0,Math.min(100,opacity));
  b.setText(label+"  "+hexColor(color)+"｜透明 "+(100-opacity)+"%");
  android.graphics.drawable.Drawable chip=alphaSwatch(color,opacity);chip.setBounds(0,0,dp(26),dp(26));
  b.setCompoundDrawables(chip,null,null,null);b.setCompoundDrawablePadding(dp(8));
 }
 private void showColorPicker(String key,String label,int def,Button target){
  final boolean backdrop="shade_text_backdrop".equals(key);
  final int originalOpacity=backdrop?Math.max(0,Math.min(100,settings.getInt("shade_text_backdrop_opacity",0))):100;
  final int[] opacity={originalOpacity};
  final int original=settings.getInt(key,def);
  final int[] selected={original};
  final boolean[] updating={false};
  ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);
  LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);panel.setPadding(dp(16),dp(8),dp(16),dp(12));scroll.addView(panel);
  LinearLayout samples=new LinearLayout(this);samples.setOrientation(LinearLayout.HORIZONTAL);panel.addView(samples);
  TextView before=new TextView(this),after=new TextView(this);
  for(TextView sw:new TextView[]{before,after}){sw.setGravity(android.view.Gravity.CENTER);sw.setTextSize(14);sw.setMinHeight(dp(52));samples.addView(sw,new LinearLayout.LayoutParams(0,dp(58),1));}
  before.setText("目前 "+hexColor(original));before.setBackgroundColor(original);before.setTextColor(contrast(original));
  if(backdrop){before.setText("目前 "+hexColor(original)+"\n透明 "+(100-originalOpacity)+"%");before.setBackground(alphaSwatch(original,originalOpacity));before.setTextColor(contrast(blendPreview(original,originalOpacity)));}
  final TextView alphaLabel=new TextView(this);
  final SeekBar alphaBar=new SeekBar(this);alphaBar.setMax(100);
  TextView tip=new TextView(this);tip.setText("點選色塊，或使用下方拉桿微調任意顏色");panel.addView(tip);
  int[] colors={
   0xffffebee,0xffffe0b2,0xfffff9c4,0xffdcedc8,0xffb2ebf2,0xffe1bee7,
   0xfff44336,0xffff9800,0xffffeb3b,0xff8bc34a,0xff00bcd4,0xffab47bc,
   0xffe91e63,0xffff5722,0xffffc107,0xff4caf50,0xff2196f3,0xff673ab7,
   0xffad1457,0xffbf360c,0xff9e7900,0xff00796b,0xff0d47a1,0xff4a148c,
   0xfff8fafc,0xffd9e0e8,0xffaeb8c5,0xff7c8796,0xff616161,0xff303030,
   0xffffffff,0xffffd700,0xff00ff88,0xff00ffff,0xffff00ff,0xff000000
  };
  final TextView[] cells=new TextView[colors.length];
  final SeekBar[] bars=new SeekBar[3];final TextView[] labels=new TextView[3];
  final EditText hex=new EditText(this);hex.setSingleLine(true);hex.setTextSize(16);hex.setHint("#RRGGBB");
  hex.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS|android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
  final Runnable sync=()->{
   updating[0]=true;
   int c=selected[0];after.setText("選擇 "+hexColor(c));after.setBackgroundColor(c);after.setTextColor(contrast(c));
   if(backdrop){after.setText("選擇 "+hexColor(c)+"\n透明 "+(100-opacity[0])+"%");after.setBackground(alphaSwatch(c,opacity[0]));after.setTextColor(contrast(blendPreview(c,opacity[0])));alphaBar.setProgress(100-opacity[0]);alphaLabel.setText("透明度："+(100-opacity[0])+"%（100%＝完全透明）");}
   int[] values={android.graphics.Color.red(c),android.graphics.Color.green(c),android.graphics.Color.blue(c)};
   String[] names={"紅 R","綠 G","藍 B"};
   for(int i=0;i<3;i++){bars[i].setProgress(values[i]);labels[i].setText(names[i]+"："+values[i]);}
   String h=hexColor(c);if(!h.equalsIgnoreCase(hex.getText().toString())){hex.setText(h);hex.setSelection(h.length());}
   for(int i=0;i<colors.length;i++){
    android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable();bg.setColor(colors[i]);bg.setCornerRadius(dp(5));
    bg.setStroke(dp(colors[i]==c?3:1),colors[i]==c?contrast(colors[i]):0xff9e9e9e);cells[i].setBackground(bg);
    cells[i].setText(colors[i]==c?"✓":"");cells[i].setTextColor(contrast(colors[i]));
   }
   updating[0]=false;
  };
  for(int row=0;row<6;row++){
   LinearLayout line=new LinearLayout(this);line.setOrientation(LinearLayout.HORIZONTAL);panel.addView(line);
   for(int col=0;col<6;col++){
    final int index=row*6+col;TextView cell=new TextView(this);cells[index]=cell;
    cell.setGravity(android.view.Gravity.CENTER);cell.setTextSize(20);cell.setContentDescription("色塊 "+hexColor(colors[index]));
    LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(39),1);lp.setMargins(dp(2),dp(2),dp(2),dp(2));line.addView(cell,lp);
    cell.setOnClickListener(v->{selected[0]=colors[index];sync.run();});
   }
  }
  String[] names={"紅 R","綠 G","藍 B"};int[] tint={0xffe53935,0xff43a047,0xff1e88e5};
  for(int i=0;i<3;i++){
   final int index=i;TextView t=new TextView(this);labels[i]=t;t.setText(names[i]);panel.addView(t);
   SeekBar bar=new SeekBar(this);bars[i]=bar;bar.setMax(255);bar.setProgressTintList(android.content.res.ColorStateList.valueOf(tint[i]));bar.setThumbTintList(android.content.res.ColorStateList.valueOf(tint[i]));panel.addView(bar);
   bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
    public void onStartTrackingTouch(SeekBar b){}public void onStopTrackingTouch(SeekBar b){}
    public void onProgressChanged(SeekBar b,int progress,boolean user){if(!user||updating[0])return;int[] rgb={android.graphics.Color.red(selected[0]),android.graphics.Color.green(selected[0]),android.graphics.Color.blue(selected[0])};rgb[index]=progress;selected[0]=android.graphics.Color.rgb(rgb[0],rgb[1],rgb[2]);sync.run();}
   });
  }
  if(backdrop){panel.addView(alphaLabel);panel.addView(alphaBar);alphaBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
   public void onStartTrackingTouch(SeekBar b){} public void onStopTrackingTouch(SeekBar b){}
   public void onProgressChanged(SeekBar b,int progress,boolean user){if(user&&!updating[0]){opacity[0]=100-progress;sync.run();}}
  });}
  TextView code=new TextView(this);code.setText("色碼（可選填）");panel.addView(code);panel.addView(hex);
  hex.addTextChangedListener(new android.text.TextWatcher(){
   public void beforeTextChanged(CharSequence s,int st,int count,int after){}
   public void onTextChanged(CharSequence s,int st,int before,int count){}
   public void afterTextChanged(android.text.Editable e){
    if(updating[0])return;String t=e.toString().trim();if(t.matches("#?[0-9a-fA-F]{6}")){selected[0]=android.graphics.Color.parseColor(t.startsWith("#")?t:"#"+t);sync.run();hex.setError(null);}
   }
  });
  sync.run();
  android.app.AlertDialog dialog=new android.app.AlertDialog.Builder(this).setTitle(label+"｜自訂色盤").setView(scroll)
   .setNegativeButton("取消",null).setNeutralButton("還原原色",null).setPositiveButton("套用",null).create();
  dialog.setOnShowListener(d->{
   dialog.getButton(android.app.AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v->{selected[0]=original;opacity[0]=originalOpacity;sync.run();});
   dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
    String t=hex.getText().toString().trim();if(!t.matches("#?[0-9a-fA-F]{6}")){hex.setError("請選色或輸入 6 位色碼");return;}
    android.content.SharedPreferences.Editor edit=settings.edit().putInt(key,selected[0]);if(backdrop)edit.putInt("shade_text_backdrop_opacity",opacity[0]);edit.apply();
    if(backdrop)backdropButton(target,label,selected[0],opacity[0]);else colorButton(target,label,selected[0]);refreshPreview();dialog.dismiss();
   });
  });
  dialog.show();
  if(dialog.getWindow()!=null)dialog.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN|android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
 }
 private int blendPreview(int c,int opacity){float a=opacity/100f;return android.graphics.Color.rgb(Math.round(android.graphics.Color.red(c)*a+199*(1-a)),Math.round(android.graphics.Color.green(c)*a+199*(1-a)),Math.round(android.graphics.Color.blue(c)*a+199*(1-a)));}
 private int contrast(int c){return (android.graphics.Color.red(c)*299+android.graphics.Color.green(c)*587+android.graphics.Color.blue(c)*114)>145000?0xff111111:0xffffffff;}

    private void applyChosenColor(int color) {
        int at = colorTarget.getSelectedItemPosition();
        if (at < 0 || at >= COLOR_KEYS.length) return;
        color = 0xFF000000 | (color & 0xFFFFFF);
        settings.edit().putInt(COLOR_KEYS[at], color).apply();
        hexField.setText(String.format(java.util.Locale.US, "#%06X", color & 0xFFFFFF));
        refreshPreview();
    }

    private void refreshPreview() {
        if (colorPreview == null || colorTarget == null) return;
        int at = colorTarget.getSelectedItemPosition();
        if (at < 0 || at >= COLOR_KEYS.length) at = 0;
        int color=getIndividualColor(settings,at);
        if(colorPreview instanceof Button)colorButton((Button)colorPreview,"開啟自訂色盤（36 色／RGB）",color);
        else colorPreview.setBackgroundColor(color);
    }

    private int dp(float v) { return (int)(v * getResources().getDisplayMetrics().density + 0.5f); }
    private TextView label(String value, int sp) {
        TextView t = new TextView(this);
        t.setText(value); t.setTextColor(settingsForeground()); t.setTextSize(sp);
        t.setPadding(0, dp(8), 0, dp(5));
        return t;
    }
    // TEST135: UI-only grouping. No preference defaults, keys or rendering paths change.
    private void refreshNavigationSummary() {
        if (navigationSummary == null || settings == null) return;
        boolean enabled = settings.getBoolean("navigation_color_enabled", false);
        boolean outer = settings.getBoolean("navigation_outer_pixel_align", false)
                && settings.getBoolean("navigation_outer_pixel_apps", false);
        boolean inner = settings.getBoolean("navigation_inner_enabled", false)
                && settings.getBoolean("navigation_inner_manual", false)
                && settings.getBoolean("navigation_inner_pixel_align", false)
                && settings.getBoolean("navigation_inner_pixel_apps", false);
        if (!enabled || settings.getBoolean("navigation_native_compare", false)) {
            navigationSummary.setText("七彩三鍵目前未啟用或處於原廠比對模式");
        } else {
            navigationSummary.setText("外螢幕自動對位：" + (outer ? "已設定" : "未完整啟用")
                + "｜內螢幕自動對位：" + (inner ? "已設定" : "未完整啟用"));
        }
    }
    private LinearLayout beginSettingsSection(String name) {
        LinearLayout parent = root;
        Button toggle = new Button(this);
        toggle.setAllCaps(false);
        toggle.setText("展開｜" + name);
        parent.addView(toggle);
        LinearLayout section = new LinearLayout(this);
        StatusSettingsPages.section(section,name);
        section.setOrientation(LinearLayout.VERTICAL);
        section.setVisibility(View.GONE);
        parent.addView(section);
        toggle.setOnClickListener(v -> {
            boolean open = section.getVisibility() != View.VISIBLE;
            section.setVisibility(open ? View.VISIBLE : View.GONE);
            toggle.setText((open ? "收合｜" : "展開｜") + name);
        });
        root = section;
        return parent;
    }

    private void heading(String value, int sp) { root.addView(label(value, sp)); }
    private void note(String value) { root.addView(label(value, 13)); }

    private void addCheckBox(String key, String text, boolean def) {
        CheckBox box = new CheckBox(this);
        box.setText(text); box.setTextColor(settingsForeground()); box.setTextSize(15);
        box.setChecked(settings.getBoolean(key, def));
        root.addView(box);
        box.setOnCheckedChangeListener((button, checked) -> {
            settings.edit().putBoolean(key, checked).apply();
            refreshNavigationSummary();
        });
    }

    private void addSlider(String key, String title, int def, int min, int max, String unit) {
        int initial = Math.max(min, Math.min(max, settings.getInt(key, def)));
        TextView caption = label(title + "：" + initial + unit, 15);
        StatusSettingsPages.control(caption,key);root.addView(caption);
        SeekBar bar = new SeekBar(this);StatusSettingsPages.control(bar,key);
        bar.setMax(max - min); bar.setProgress(initial - min);
        root.addView(bar);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                int value = progress + min;
                caption.setText(title + "：" + value + unit);
                // Only persist at the end of dragging. Writing every step caused
                // the accessibility overlay to be repeatedly removed and recreated.
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {
                settings.edit().putInt(key, seekBar.getProgress() + min).apply();
            }
        });
    }

    private void addNavigationFineStepper(String key, String title, int limit) {
        LinearLayout line = new LinearLayout(this);StatusSettingsPages.control(line,key);
        line.setOrientation(LinearLayout.HORIZONTAL);
        line.setGravity(Gravity.CENTER_VERTICAL);
        TextView caption = label(title,15);
        line.addView(caption,new LinearLayout.LayoutParams(0,-2,1f));
        Button minus = new Button(this), value = new Button(this), plus = new Button(this);
        minus.setText("−"); plus.setText("＋");
        minus.setContentDescription(title+" 減少一像素");
        plus.setContentDescription(title+" 增加一像素");
        value.setContentDescription(title+" 歸零");
        minus.setMinimumWidth(0); minus.setMinWidth(0);
        plus.setMinimumWidth(0); plus.setMinWidth(0);
        value.setMinimumWidth(0); value.setMinWidth(0);
        float density = getResources().getDisplayMetrics().density;
        int buttonWidth = Math.round(48*density), valueWidth = Math.round(78*density);
        line.addView(minus,new LinearLayout.LayoutParams(buttonWidth,-2));
        line.addView(value,new LinearLayout.LayoutParams(valueWidth,-2));
        line.addView(plus,new LinearLayout.LayoutParams(buttonWidth,-2));
        Runnable refresh = () -> {
            int v = Math.max(-limit,Math.min(limit,settings.getInt(key,0)));
            value.setText((v>0?"+":"")+v+" px");
            minus.setEnabled(v>-limit);
            plus.setEnabled(v<limit);
        };
        minus.setOnClickListener(v -> { settings.edit().putInt(key,Math.max(-limit,settings.getInt(key,0)-1)).apply(); refresh.run(); });
        plus.setOnClickListener(v -> { settings.edit().putInt(key,Math.min(limit,settings.getInt(key,0)+1)).apply(); refresh.run(); });
        value.setOnClickListener(v -> { settings.edit().putInt(key,0).apply(); refresh.run(); });
        root.addView(line);
        refresh.run();
    }

    private void updateOverlayIfEnabled() {
        if (settings.getBoolean("enabled", false) && isAccessibilityEnabled()) updateOverlay();
    }
    private void updateOverlay() {
        // A connected AccessibilityService receives SharedPreferences callbacks.
        // This token also forces a rebuild when the user taps "update" without edits.
        settings.edit().putLong("refresh_token", System.nanoTime()).apply();
    }

    private boolean isAccessibilityEnabled() {
        AccessibilityManager manager = (AccessibilityManager) getSystemService(ACCESSIBILITY_SERVICE);
        if (manager == null) return false;
        ComponentName component = new ComponentName(this, OverlayService.class);
        String wanted = component.flattenToString();
        String shortName = component.flattenToShortString();
        List<AccessibilityServiceInfo> enabled = manager.getEnabledAccessibilityServiceList(
            AccessibilityServiceInfo.FEEDBACK_ALL_MASK);
        for (AccessibilityServiceInfo info : enabled) {
            if (wanted.equals(info.getId()) || shortName.equals(info.getId())
                || component.equals(ComponentName.unflattenFromString(info.getId()))) return true;
        }
        return false;
    }

    private void requestOptionalPermissions() {
        ArrayList<String> needed = new ArrayList<>();
        if (checkSelfPermission(Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED)
            needed.add(Manifest.permission.READ_PHONE_STATE);
        if (Build.VERSION.SDK_INT >= 31 && checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)
            != PackageManager.PERMISSION_GRANTED) needed.add(Manifest.permission.BLUETOOTH_CONNECT);
        if (!needed.isEmpty()) requestPermissions(needed.toArray(new String[0]), 102);
    }
}
