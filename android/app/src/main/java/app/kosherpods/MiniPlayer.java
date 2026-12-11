package app.kosherpods;

import android.app.Activity;
import android.content.Intent;
import android.text.TextUtils;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** "Now playing" bar shown at the bottom of list screens. */
final class MiniPlayer implements PlayerService.Listener {
    final LinearLayout view;
    private final TextView title;
    private final Button toggle;

    MiniPlayer(final Activity a) {
        view = Ui.horizontal(a);
        LinearLayout card = Ui.card(a, false);
        card.setBackground(Ui.round(a, Ui.CARD_HI, 18));
        if (!Ui.compact(a)) card.setElevation(Ui.dp(a, 6));
        int m = Ui.dp(a, 10);
        view.setPadding(m, m / 2, m, m);
        view.addView(card, Ui.weight(1));
        LinearLayout texts = Ui.vertical(a, 0);
        texts.addView(Ui.label(a, "Now playing"));
        title = Ui.text(a, "", 15, Ui.TEXT, true);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(title);
        card.addView(texts, Ui.weight(1));
        toggle = Ui.primary(a, "Pause");
        card.addView(toggle);
        toggle.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                PlayerService s = PlayerService.get();
                if (s != null) s.toggle();
            }
        });
        view.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { a.startActivity(new Intent(a, PlayerActivity.class)); }
        });
        onStateChanged();
    }

    void attach() { PlayerService.addListener(this); onStateChanged(); }

    void detach() { PlayerService.removeListener(this); }

    @Override public void onStateChanged() {
        PlayerService s = PlayerService.get();
        if (s == null || s.episode() == null) { view.setVisibility(View.GONE); return; }
        view.setVisibility(View.VISIBLE);
        title.setText(s.episode().title);
        toggle.setText(s.isPreparing() ? "…" : s.isPlaying() ? "Pause" : "Play");
    }
}
