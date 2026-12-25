package app.kosherpods;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.view.KeyEvent;

/** A headset or car's Play button when the app isn't running: carries on with the last episode. */
public class HeadsetReceiver extends BroadcastReceiver {
    @SuppressWarnings("deprecation")
    @Override public void onReceive(Context c, Intent i) {
        KeyEvent k = i.getParcelableExtra(Intent.EXTRA_KEY_EVENT);
        if (!Intent.ACTION_MEDIA_BUTTON.equals(i.getAction()) || k == null || k.getAction() != KeyEvent.ACTION_DOWN || k.getRepeatCount() > 0) return;
        int code = k.getKeyCode();
        if (code != KeyEvent.KEYCODE_MEDIA_PLAY && code != KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE && code != KeyEvent.KEYCODE_HEADSETHOOK) return;
        Library lib = new Library(c);
        if (lib.history().isEmpty() || !new Store(c).isAllowed(lib.history().get(0).feedUrl)) return;
        Intent s = new Intent(c, PlayerService.class).setAction(PlayerService.ACTION_LAST);
        try {
            if (android.os.Build.VERSION.SDK_INT >= 26) c.startForegroundService(s); else c.startService(s);
        } catch (RuntimeException ignored) {          // Android may refuse from the background
        }
    }
}
