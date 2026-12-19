package tw.rainbow.crystaltorch;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.os.Handler;
import android.os.Looper;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;
import android.widget.Toast;

/** User-operated quick settings switch; never dismisses the keyguard. */
public final class RainbowTorchTileService extends TileService {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private CameraManager manager;
    private String cameraId;
    private boolean registered;
    private boolean available;
    private boolean listening;
    private boolean enabled;
    private final CameraManager.TorchCallback callback = new CameraManager.TorchCallback() {
        @Override public void onTorchModeChanged(String id, boolean on) {
            if (!listening || !id.equals(cameraId)) return;
            available = true;
            enabled = on;
            publish();
        }
        @Override public void onTorchModeUnavailable(String id) {
            if (!listening || !id.equals(cameraId)) return;
            available = false;
            publish();
        }
    };

    @Override public void onStartListening() {
        super.onStartListening();
        listening = true;
        available = false;
        manager = getSystemService(CameraManager.class);
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            publish();
            return;
        }
        try {
            cameraId = null;
            for (String id : manager.getCameraIdList()) {
                CameraCharacteristics c = manager.getCameraCharacteristics(id);
                if (Boolean.TRUE.equals(c.get(CameraCharacteristics.FLASH_INFO_AVAILABLE))
                    && Integer.valueOf(CameraCharacteristics.LENS_FACING_BACK).equals(c.get(CameraCharacteristics.LENS_FACING))) {
                    cameraId = id;
                    break;
                }
            }
            if (cameraId != null && !registered) {
                manager.registerTorchCallback(callback, handler);
                registered = true;
            }
        } catch (Exception ignored) {
            available = false;
        }
        publish();
    }

    private void publish() {
        Tile tile = getQsTile();
        if (tile == null) return;
        tile.setLabel("七彩手電筒");
        tile.setState(!available ? Tile.STATE_UNAVAILABLE : enabled ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            tile.setSubtitle(!available ? "請先開啟 APP 授權或確認閃光燈" : enabled ? "已開啟" : "已關閉");
        }
        tile.updateTile();
    }

    @Override public void onClick() {
        super.onClick();
        if (!available || checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, "請先解鎖開啟七彩手電筒並允許相機權限", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            // System-delivered user click only. Reuse existing foreground torch service.
            // Do not launch an activity, request unlock, or change any lock-screen settings.
            startForegroundService(new Intent(this, TorchShortcutService.class).setAction(TorchShortcutService.TOGGLE));
        } catch (RuntimeException e) {
            Toast.makeText(this, "系統限制快速開關，請使用原廠閃光燈或解鎖後操作", Toast.LENGTH_SHORT).show();
        }
    }

    private void stopListening() {
        listening = false;
        if (registered && manager != null) {
            try { manager.unregisterTorchCallback(callback); } catch (RuntimeException ignored) {}
        }
        registered = false;
    }

    @Override public void onStopListening() {
        stopListening();
        super.onStopListening();
    }
    @Override public void onDestroy() {
        stopListening();
        super.onDestroy();
    }
}
