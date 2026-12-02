package dev.bilal.headunit;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** The one screen: check the unit, turn the feature on, restart, turn it off again. */
public class SetupActivity extends Activity implements View.OnClickListener, CompoundButton.OnCheckedChangeListener {
    static final int CHECK = 1, ENABLE = 2, RESTART = 3, DISABLE = 4, UNINSTALL = 5;
    static final int BG = 0xFF111113, CARD = 0xFF1C1C1E, TEXT = 0xFFF2F2F7, DIM = 0xFF98989F, GREEN = 0xFF30D158, AMBER = 0xFFFFD60A, RED = 0xFFFF453A, BLUE = 0xFF0A84FF;

    final Handler h = new Handler(Looper.getMainLooper());
    LinearLayout list;
    TextView status;
    Button bCheck, bEnable, bRestart, bDisable, bUninstall;
    CheckBox cAuto, cKeys;
    boolean busy, supported;
    CarService car;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        car = new CarService(this, null);
        car.bind();
        float dp = getResources().getDisplayMetrics().density;
        int pad = (int) (20 * dp);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad);
        root.setBackgroundColor(BG);

        root.addView(text("Head Unit Enabler", 24, TEXT, true));
        root.addView(text("Turns on the wired phone projection this head unit already has. Experimental. "
            + "Nothing is flashed or removed, and Turn off puts every setting back.", 14, DIM, false));
        root.addView(text(Unit.model(), 13, DIM, false));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, pad / 2, 0, pad / 2);
        bCheck = button(row, "1  Check my unit", CHECK, BLUE);
        bEnable = button(row, "2  Turn on", ENABLE, GREEN);
        bRestart = button(row, "3  Restart unit", RESTART, BLUE);
        root.addView(row);

        status = text("Tap Check my unit. It only reads; it changes nothing.", 16, TEXT, false);
        status.setPadding(0, 0, 0, pad / 2);
        root.addView(status);

        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        root.addView(list);

        cAuto = box(root, "Restart by itself if a plugged-in phone fails to connect (at most once every 10 minutes)", Prefs.autoRestart(this));
        cKeys = box(root, "Steering-wheel voice button: press = phone screen, 3 presses = fix, 4 = restart, hold = home", Prefs.shortcuts(this));
        cKeys.setVisibility(Unit.hasPackage(this, Unit.BW_CAR_PKG) ? View.VISIBLE : View.GONE);

        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        row2.setPadding(0, pad / 2, 0, 0);
        bDisable = button(row2, "Turn off", DISABLE, RED);
        bUninstall = button(row2, "Uninstall", UNINSTALL, 0xFF3A3A3C);
        root.addView(row2);

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(BG);
        sv.addView(root);
        setContentView(sv);
        refresh();
    }

    @Override protected void onDestroy() { try { unbindService(car); } catch (Exception e) { } super.onDestroy(); }

    TextView text(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(sp); t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(0, 6, 0, 6);
        return t;
    }

    Button button(LinearLayout row, String label, int id, int color) {
        float dp = getResources().getDisplayMetrics().density;
        Button b = new Button(this);
        b.setText(label); b.setAllCaps(false); b.setTextSize(17); b.setTextColor(Color.WHITE); b.setId(id);
        GradientDrawable g = new GradientDrawable(); g.setColor(color); g.setCornerRadius(14 * dp);
        b.setBackground(g);
        b.setOnClickListener(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, (int) (64 * dp), 1);   // big targets for a car
        lp.rightMargin = (int) (12 * dp);
        row.addView(b, lp);
        return b;
    }

    CheckBox box(LinearLayout root, String label, boolean on) {
        CheckBox c = new CheckBox(this);
        c.setText(label); c.setTextSize(15); c.setTextColor(TEXT); c.setChecked(on);
        c.setPadding(8, 14, 0, 14);
        c.setOnCheckedChangeListener(this);
        root.addView(c);
        return c;
    }

    void refresh() {
        boolean on = Prefs.enabled(this);
        bCheck.setEnabled(!busy);
        bEnable.setEnabled(!busy && supported && !on);
        bRestart.setEnabled(!busy);
        bDisable.setEnabled(!busy && on);
        bUninstall.setEnabled(!busy && !on);
        float off = 0.35f;
        bEnable.setAlpha(bEnable.isEnabled() ? 1 : off); bDisable.setAlpha(bDisable.isEnabled() ? 1 : off);
        bUninstall.setAlpha(bUninstall.isEnabled() ? 1 : off); bCheck.setAlpha(bCheck.isEnabled() ? 1 : off); bRestart.setAlpha(bRestart.isEnabled() ? 1 : off);
        bEnable.setText(on ? "2  Turned on" : "2  Turn on");
    }

    @Override public void onCheckedChanged(CompoundButton b, boolean on) {
        Prefs.set(this, b == cAuto ? "autoRestart" : "shortcuts", on);
        if (b == cKeys && Prefs.enabled(this)) {          // restart the service so it (un)registers the key
            stopService(new Intent(this, CoreService.class));
            try { startForegroundService(new Intent(this, CoreService.class)); } catch (Exception e) { }
        }
    }

    @Override public void onClick(View v) {
        int id = v.getId();
        if (id == UNINSTALL) { startActivity(new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + getPackageName()))); return; }
        if (id == RESTART) {
            status.setText("Restarting the head unit… keep the phone plugged in.");
            if (car.connected() && car.restartUnit()) return;
        }
        busy = true; refresh();
        status.setText(id == CHECK ? "Checking…" : id == ENABLE ? "Turning on…" : id == DISABLE ? "Turning off…" : "Restarting…");
        new Thread(new Job(this, id)).start();
    }

    void show(Setup.Report r) {
        list.removeAllViews();
        for (Setup.Item i : r.items) {
            TextView t = text((i.status == Setup.OK ? "✓  " : i.status == Setup.WARN ? "!  " : "✕  ") + i.name + "\n     " + i.detail, 15,
                i.status == Setup.OK ? GREEN : i.status == Setup.WARN ? AMBER : RED, false);
            list.addView(t);
        }
        supported = r.supported;
        status.setText(r.supported
            ? (Prefs.enabled(this) ? "This unit is supported and the feature is on." : "This unit looks supported. Tap Turn on, then Restart unit.")
            : "This unit is not supported. Nothing was changed.");
    }

    /** Worker-thread job; posts its result back to the screen. */
    static final class Job implements Runnable {
        final SetupActivity a; final int what;
        Setup.Report report; String message; boolean failed;
        Job(SetupActivity a, int what) { this.a = a; this.what = what; }
        @Override public void run() {
            try {
                if (what == CHECK) report = Setup.check(a);
                else if (what == ENABLE) { message = Setup.enable(a); a.startForegroundService(new Intent(a, CoreService.class)); }
                else if (what == DISABLE) { message = Setup.disable(a); a.stopService(new Intent(a, CoreService.class)); }
                else if (what == RESTART) { Setup.rebootViaShell(); message = "Restart requested."; }
            } catch (Exception e) { failed = true; message = "That did not work: " + e.getMessage() + ". Nothing else was changed."; }
            a.h.post(new Done(this));
        }
    }
    static final class Done implements Runnable {
        final Job j; Done(Job j) { this.j = j; }
        @Override public void run() {
            SetupActivity a = j.a;
            a.busy = false;
            if (j.report != null) a.show(j.report);
            if (j.message != null) a.status.setText(j.message);
            a.refresh();
        }
    }
}
