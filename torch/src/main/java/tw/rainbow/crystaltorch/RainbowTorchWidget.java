package tw.rainbow.crystaltorch;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;

/** A user-placed widget. The host controls whether interaction is allowed while locked. */
public final class RainbowTorchWidget extends AppWidgetProvider {
    @Override public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        for (int id : ids) {
            RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.torch_widget);
            Intent toggle = new Intent(context, TorchShortcutService.class)
                .setAction(TorchShortcutService.TOGGLE);
            PendingIntent click = PendingIntent.getForegroundService(context, id, toggle,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            views.setOnClickPendingIntent(R.id.torch_widget_button, click);
            manager.updateAppWidget(id, views);
        }
    }
}
