package app.kosherpods;

import android.app.Activity;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Set, change or remove the PIN that guards the allowed list. */
public class SettingsActivity extends Activity {
    private Store store;
    private TextView state;
    private EditText current, next, again;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        store = new Store(this);
        setTitle("");
        getActionBar().setDisplayHomeAsUpEnabled(true);
        getActionBar().setElevation(0);
        LinearLayout root = Ui.vertical(this, 20);
        root.addView(Ui.heading(this, "PIN lock"));
        root.addView(Ui.text(this, "With a PIN set, nobody can add or remove shows without it. Listening to approved shows never needs the PIN.", 15, Ui.SUBTLE, false));
        state = Ui.text(this, "", 16, Ui.TEXT, true);
        state.setPadding(0, Ui.dp(this, 16), 0, Ui.dp(this, 8));
        root.addView(state);
        current = pinField("Current PIN");
        next = pinField("New PIN (leave empty to remove)");
        again = pinField("Repeat new PIN");
        root.addView(current);
        root.addView(next);
        root.addView(again);
        Button save = Ui.primary(this, "Save");
        LinearLayout.LayoutParams lp = Ui.matchWrap();
        lp.topMargin = Ui.dp(this, 16);
        root.addView(save, lp);
        setContentView(root);
        save.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { save(); }
        });
        refresh();
    }

    private EditText pinField(String hint) {
        EditText e = Ui.field(this, hint);
        LinearLayout.LayoutParams lp = Ui.matchWrap();
        lp.topMargin = Ui.dp(this, 8);
        e.setLayoutParams(lp);
        e.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        return e;
    }

    private void refresh() {
        boolean has = store.hasPin();
        state.setText(has ? "PIN is on" : "PIN is off");
        current.setVisibility(has ? View.VISIBLE : View.GONE);
        current.setText("");
        next.setText("");
        again.setText("");
    }

    private void save() {
        if (store.hasPin() && !store.checkPin(current.getText().toString())) {
            Ui.toast(this, "Current PIN is wrong");
            return;
        }
        String n = next.getText().toString();
        if (!n.equals(again.getText().toString())) {
            Ui.toast(this, "New PINs don't match");
            return;
        }
        if (!n.isEmpty() && n.length() < 4) {
            Ui.toast(this, "Use at least 4 digits");
            return;
        }
        store.setPin(n);
        Ui.toast(this, n.isEmpty() ? "PIN removed" : "PIN saved");
        refresh();
    }

    @Override public boolean onNavigateUp() { finish(); return true; }
}
