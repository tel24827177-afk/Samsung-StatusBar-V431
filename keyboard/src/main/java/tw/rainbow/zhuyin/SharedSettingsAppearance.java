package tw.rainbow.zhuyin;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.*;
import java.util.WeakHashMap;
import org.json.JSONObject;

/** Integrated settings UI only. Never feeds the common accent into the IME renderer. */
public class SharedSettingsAppearance extends Activity {
    private boolean dark;
    private int accent;
    private int rainbowFingerprint;
    private View contentRoot;
    private final WeakHashMap<View, Boolean> styled = new WeakHashMap<>();
    private final ViewTreeObserver.OnGlobalLayoutListener layoutListener = () -> {
        if (contentRoot != null) styleTree(contentRoot);
    };

    @Override public void onCreate(Bundle state) {
        SharedPreferences appearance = getSharedPreferences("wallpaper_ui", MODE_PRIVATE);
        dark = appearance.getBoolean("dark", false);
        accent = appearance.getInt("accent", 0);
        rainbowFingerprint=RainbowUi.fingerprint(this);
        setTheme((dark || RainbowUi.synced(this)) ? android.R.style.Theme_Material_NoActionBar
                      : android.R.style.Theme_Material_Light_NoActionBar);
        super.onCreate(state);
        RainbowUi.window(this);
        repairTest242Skin(this);
    }

    @Override protected void onResume() {
        super.onResume();
        SharedPreferences appearance = getSharedPreferences("wallpaper_ui", MODE_PRIVATE);
        if (dark != appearance.getBoolean("dark", false)
                || accent != appearance.getInt("accent", 0) || rainbowFingerprint!=RainbowUi.fingerprint(this)) {
            recreate();
            return;
        }
        if (contentRoot != null) styleTree(contentRoot);
    }

    @Override public void onContentChanged() {
        super.onContentChanged();
        View root = findViewById(android.R.id.content);
        if (root == contentRoot) return;
        detachLayoutListener();
        contentRoot = root;
        if (root != null) root.getViewTreeObserver().addOnGlobalLayoutListener(layoutListener);
    }

    private void detachLayoutListener() {
        if (contentRoot != null && contentRoot.getViewTreeObserver().isAlive())
            contentRoot.getViewTreeObserver().removeOnGlobalLayoutListener(layoutListener);
    }

    @Override protected void onDestroy() {
        detachLayoutListener();
        contentRoot = null;
        styled.clear();
        super.onDestroy();
    }

    private void styleTree(View view) {
        if(RainbowUi.synced(this)){if(view==contentRoot&&!styled.containsKey(view))view.setBackground(RainbowUi.pageBackground(this));RainbowUi.styleTree(view,styled);return;}
        if (accent == 0 || "palette-swatch".equals(view.getTag())) return;
        if (!styled.containsKey(view)) {
            styled.put(view, Boolean.TRUE);
            int control = accent | 0xff000000;
            ColorStateList active = new ColorStateList(
                new int[][]{{-android.R.attr.state_enabled},{android.R.attr.state_checked},{}},
                new int[]{dark ? 0xff555555 : 0xffbbbbbb, control,
                    dark ? 0xff999999 : 0xff777777});
            if (view instanceof Switch) {
                Switch sw = (Switch) view;
                sw.setThumbTintList(active);
                sw.setTrackTintList(new ColorStateList(
                    new int[][]{{android.R.attr.state_checked},{}},
                    new int[]{(control & 0xffffff) | 0x66000000,
                        dark ? 0xff555555 : 0xffbdbdbd}));
            } else if (view instanceof CompoundButton) {
                ((CompoundButton)view).setButtonTintList(active);
            } else if (view instanceof Button) {
                Button b = (Button)view;
                b.setBackgroundTintList(ColorStateList.valueOf(control));
                int brightness = (Color.red(control)*299+Color.green(control)*587+Color.blue(control)*114)/1000;
                b.setTextColor(brightness > 145 ? Color.BLACK : Color.WHITE);
            }
            if (view instanceof SeekBar) {
                SeekBar bar = (SeekBar)view;
                bar.setProgressTintList(ColorStateList.valueOf(control));
                bar.setThumbTintList(ColorStateList.valueOf(control));
            }
            if (view instanceof EditText)
                view.setBackgroundTintList(ColorStateList.valueOf(control));
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup)view;
            for (int i=0; i<group.getChildCount(); i++) styleTree(group.getChildAt(i));
        }
    }

    /** Repair only TEST242-generated skins; leave all other user-selected skins unchanged.
     *  The original unsaved skin fields were overwritten by TEST242, so restore the
     *  saved copy if available, or the legacy skin/retained photo as appropriate.
     *  Keep the pre-repair JSON locally; never remove photo or model files.
     */
    static synchronized void repairTest242Skin(Context context) {
        SharedPreferences p = context.getSharedPreferences("style", Context.MODE_PRIVATE);
        if (p.getBoolean("test243SkinRepairDone", false)) return;
        SharedPreferences.Editor e = p.edit();
        for (String slot : new String[]{"theme26Outer", "theme26Inner"}) {
            String raw = p.getString(slot, "");
            if (raw.isEmpty()) continue;
            try {
                JSONObject json = new JSONObject(raw);
                if (!"共用介面主題".equals(json.optString("name"))) continue;
                if (!json.optBoolean("solidBackground") || json.optInt("opacity") != 100
                        || json.optInt("brightness") != 100) continue;
                e.putString("test243Backup_" + slot, raw);
                ThemeStore.Style saved = null;
                String id = json.optString("id");
                if (!id.isEmpty()) {
                    for (ThemeStore.Style item : ThemeStore.saved(p)) {
                        if (id.equals(item.id)) { saved = item; break; }
                    }
                }
                if (saved != null) {
                    e.putString(slot, saved.json().toString());
                } else if (json.optString("photo").isEmpty()) {
                    e.remove(slot);
                } else {
                    ThemeStore.Style photo = ThemeStore.Style.read(json);
                    photo.name = "我的照片";
                    photo.solidBackground = false;
                    photo.customBg = 0;
                    photo.customKey = 0;
                    photo.brightness = 65;
                    photo.opacity = 25;
                    e.putString(slot, photo.json().toString());
                }
            } catch (Exception ignored) {
                // Preserve malformed/unrecognized data for manual recovery.
            }
        }
        e.putBoolean("test243SkinRepairDone", true).apply();
    }
}
