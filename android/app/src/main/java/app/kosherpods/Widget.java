package app.kosherpods;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.view.View;
import android.widget.RemoteViews;

import java.util.List;

/** Home-screen player: what's on, or the last episode, with play and skip. */
public class Widget extends AppWidgetProvider {
    private static String artFor;
    private static Bitmap art;

    @Override public void onUpdate(Context c, AppWidgetManager m, int[] ids) { update(c); }

    static void update(final Context c) {
        if (android.os.Looper.myLooper() != android.os.Looper.getMainLooper()) { final Context app = c.getApplicationContext(); Net.MAIN.post(() -> update(app)); return; }      // it asks the player, which answers on one thread only
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        ComponentName me = new ComponentName(c, Widget.class);
        if (m == null || m.getAppWidgetIds(me).length == 0) return;
        PlayerService s = PlayerService.get();
        Episode e = s == null ? null : s.episode();
        final boolean live = e != null;
        List<Episode> h = new Library(c).history();
        if (e == null && !h.isEmpty() && new Store(c).isAllowed(h.get(0).feedUrl)) e = h.get(0);
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget);
        v.setTextViewText(R.id.widget_title, e == null ? "Ta Shma" : e.title);
        v.setTextViewText(R.id.widget_show, e == null ? "Nothing playing" : e.showTitle);
        v.setImageViewResource(R.id.widget_play, live && s.isPlaying() ? R.drawable.ic_pause_fill : R.drawable.ic_play_arrow_fill);
        int skips = live ? View.VISIBLE : View.GONE;
        v.setViewVisibility(R.id.widget_back, skips);
        v.setViewVisibility(R.id.widget_ahead, skips);
        v.setViewVisibility(R.id.widget_play, e == null ? View.GONE : View.VISIBLE);
        int f = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        v.setOnClickPendingIntent(R.id.widget_root, PendingIntent.getActivity(c, 20, new Intent(c, live ? PlayerActivity.class : MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), f));
        Intent play = new Intent(c, PlayerService.class).setAction(PlayerService.ACTION_WIDGET);
        v.setOnClickPendingIntent(R.id.widget_play, android.os.Build.VERSION.SDK_INT >= 26 ? PendingIntent.getForegroundService(c, 21, play, f) : PendingIntent.getService(c, 21, play, f));
        v.setOnClickPendingIntent(R.id.widget_back, PendingIntent.getService(c, 22, new Intent(c, PlayerService.class).setAction(PlayerService.ACTION_BACK), f));
        v.setOnClickPendingIntent(R.id.widget_ahead, PendingIntent.getService(c, 23, new Intent(c, PlayerService.class).setAction(PlayerService.ACTION_SKIP), f));
        final String url = e == null ? "" : e.art();
        if (url.equals(artFor) && art != null) v.setImageViewBitmap(R.id.widget_art, art);
        else v.setImageViewResource(R.id.widget_art, R.mipmap.ic_launcher);
        m.updateAppWidget(me, v);
        if (url.isEmpty() || url.equals(artFor)) return;
        artFor = url;
        art = null;
        final Context app = c.getApplicationContext();
        Net.async(() -> ImageLoader.fetch(app, url, 240), (b, x) -> { if (!url.equals(artFor)) return; if (b == null) artFor = null; else { art = b; update(app); } });
    }
}
