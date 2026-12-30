package app.kosherpods;

import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Set, change or remove the PIN that guards the allowed list. */
public class PinActivity extends Base {
    private TextView state;
    private EditText current, next, again;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout page = Ui.vertical(this);
        page.addView(topBar("PIN lock"), Ui.matchWrap());
        ScrollView sc = new ScrollView(this);
        sc.setFocusable(false);
        LinearLayout box = Ui.vertical(this);
        box.setPadding(Ui.edge(this), Ui.dp(this, 4), Ui.edge(this), Ui.dp(this, 24));
        state = Ui.text(this, "", 18, Ui.TEXT, Ui.BOLD);
        box.addView(state);
        TextView t = Ui.text(this, "With a PIN set, nobody can add or block shows without it. Listening never needs the PIN.", 15, Ui.SUBTLE, Ui.REGULAR);
        t.setLineSpacing(0, 1.25f);
        box.addView(t, Ui.margins(this, Ui.matchWrap(), 0, 8, 0, 10));
        box.addView(current = pin("Current PIN"), Ui.margins(this, Ui.matchWrap(), 0, 8, 0, 0));
        box.addView(next = pin("New PIN"), Ui.margins(this, Ui.matchWrap(), 0, 8, 0, 0));
        box.addView(again = pin("Repeat new PIN"), Ui.margins(this, Ui.matchWrap(), 0, 8, 0, 0));
        box.addView(Ui.primary(this, "Save PIN", v -> save()), Ui.margins(this, Ui.matchWrap(), 0, 18, 0, 0));
        remove = Ui.button(this, "Turn off PIN", v -> { if (ok()) { store.setPin(""); Ui.toast(this, "PIN is off"); refresh(); } });
        box.addView(remove, Ui.margins(this, Ui.matchWrap(), 0, 8, 0, 0));
        sc.addView(box);
        page.addView(sc, Ui.fill());
        frame(page, false, false);
        refresh();
        final EditText first = store.hasPin() ? current : next;
        first.post(() -> { first.requestFocus(); ((android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).showSoftInput(first, 0); });
    }

    /** A PIN typed while no box is chosen must not open other screens. */
    @Override public boolean onKeyDown(int code, android.view.KeyEvent e) {
        if (code >= android.view.KeyEvent.KEYCODE_0 && code <= android.view.KeyEvent.KEYCODE_POUND && !(getCurrentFocus() instanceof EditText)) return true;
        return super.onKeyDown(code, e);
    }

    private TextView remove;

    private EditText pin(String hint) {
        EditText e = Ui.field(this, hint);
        e.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        e.setTypeface(Ui.font(this, Ui.REGULAR));
        return e;
    }

    private void refresh() {
        boolean has = store.hasPin();
        state.setText(has ? "PIN is on" : "PIN is off");
        current.setVisibility(has ? View.VISIBLE : View.GONE);
        remove.setVisibility(has ? View.VISIBLE : View.GONE);
        current.setText("");
        next.setText("");
        again.setText("");
    }

    private boolean ok() {
        int wait = store.pinWait();
        if (wait > 0) { Ui.toast(this, "Too many wrong tries. Wait " + (wait < 90 ? wait + " seconds" : (wait + 59) / 60 + " minutes")); return false; }
        if (!store.hasPin() || store.checkPin(current.getText().toString())) return true;
        Ui.toast(this, "Current PIN is wrong");
        return false;
    }

    private void save() {
        if (!ok()) return;
        String n = next.getText().toString();
        if (n.length() < 4) { Ui.toast(this, "Use at least 4 digits"); return; }
        if (!n.equals(again.getText().toString())) { Ui.toast(this, "The new PINs don't match"); return; }
        store.setPin(n);
        Ui.toast(this, "PIN saved");
        refresh();
    }
}
