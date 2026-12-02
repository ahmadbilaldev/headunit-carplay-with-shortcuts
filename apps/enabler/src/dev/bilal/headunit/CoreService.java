package dev.bilal.headunit;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbManager;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.Log;
import android.widget.Toast;

/**
 * Runs while the feature is enabled. Opens the phone's screen when a phone connects, watches for the
 * "plugged in but never handed over" state, and (optionally) handles the steering-wheel voice key.
 */
public class CoreService extends Service implements Link.Events, CarService.Keys {
    static final String TAG = "HeadUnitEnabler";
    static final long CHECK_AFTER_BOOT_MS = 60000, CHECK_AFTER_ATTACH_MS = 25000, RECHECK_MS = 20000, LOCKOUT_MS = 10 * 60 * 1000;
    static final long MULTI_PRESS_GAP_MS = 350, LONG_PRESS_MS = 600;
    static volatile CoreService self;

    final Handler h = new Handler(Looper.getMainLooper());
    CarService car;
    private Task watch, fire, hold;
    private Attach attach;
    int watchStep, presses;
    boolean isDown, held;

    @Override public void onCreate() {
        super.onCreate();
        self = this;
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("core", "Head Unit Enabler", NotificationManager.IMPORTANCE_MIN));
        startForeground(11, new Notification.Builder(this, "core").setSmallIcon(android.R.drawable.ic_menu_directions).setContentTitle("Phone screen ready").build());
        Log.e(TAG, "start; listen=" + Link.listen(this) + " " + Unit.describe(this));
        car = new CarService(this, Prefs.shortcuts(this) ? this : null);
        car.bind();
        attach = new Attach(this);
        registerReceiver(attach, new IntentFilter(UsbManager.ACTION_USB_DEVICE_ATTACHED));
        watchSoon(CHECK_AFTER_BOOT_MS);
    }

    @Override public void onDestroy() { self = null; try { unregisterReceiver(attach); } catch (Exception e) { } super.onDestroy(); }
    @Override public int onStartCommand(Intent i, int f, int id) { return START_STICKY; }
    @Override public IBinder onBind(Intent i) { return null; }

    // ---- phone events ---------------------------------------------------------------------------
    void showPhone() { try { startActivity(new Intent(this, ScreenActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP)); } catch (Exception e) { } }
    void goHome() { try { startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Exception e) { } }
    @Override public void onPhoneConnected() { h.post(new Task(this, Task.SHOW)); }
    @Override public void onPhoneWantsScreen() { h.post(new Task(this, Task.SHOW)); }
    @Override public void onPhoneWantsCarUi() { h.post(new Task(this, Task.HOME)); }

    // ---- watchdog -------------------------------------------------------------------------------
    void watchSoon(long delay) {
        if (watch == null) watch = new Task(this, Task.WATCH);
        watchStep = 0; h.removeCallbacks(watch); h.postDelayed(watch, delay);
    }

    void watchStep() {
        if (!Unit.stuck(this)) return;
        watchStep++;
        Log.e(TAG, "phone plugged in but not handed over, step " + watchStep + "; " + Unit.describe(this));
        if (watchStep == 1) { h.postDelayed(watch, RECHECK_MS); return; }      // give the firmware one more chance
        long now = System.currentTimeMillis(), last = Prefs.p(this).getLong("lastAutoRestart", 0);
        boolean lockedOut = now >= last && now - last < LOCKOUT_MS;
        if (Prefs.autoRestart(this) && !lockedOut) {
            Prefs.p(this).edit().putLong("lastAutoRestart", now).commit();
            toast("The phone did not connect. Restarting to fix it…");
            h.postDelayed(new Task(this, Task.RESTART_IF_STUCK), 2500);
        } else toast("The phone did not connect. Open Head Unit Enabler and tap Restart unit.");
    }

    void restartUnit(String why) {
        Log.e(TAG, "restart unit: " + why);
        toast("Restarting head unit…");
        if (car != null && car.connected() && car.restartUnit()) return;
        new Thread(new Task(this, Task.SHELL_REBOOT)).start();
    }

    void toast(String s) { try { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); } catch (Exception e) { } }

    // ---- optional steering-wheel voice key ---------------------------------------------------------
    // one press: phone screen. three: fix. four: restart. hold: home.
    @Override public void onVoiceKey(boolean down) { h.post(new Task(this, down ? Task.KEY_DOWN : Task.KEY_UP)); }

    void keyDown() {
        if (isDown) return;
        isDown = true; held = false;
        if (hold == null) hold = new Task(this, Task.HOLD);
        h.removeCallbacks(hold); h.postDelayed(hold, LONG_PRESS_MS);
    }
    void keyUp() {
        isDown = false;
        if (hold != null) h.removeCallbacks(hold);
        if (held) { held = false; return; }
        presses++;
        if (fire == null) fire = new Task(this, Task.FIRE);
        h.removeCallbacks(fire); h.postDelayed(fire, MULTI_PRESS_GAP_MS);
    }
    void fire() {
        int n = presses; presses = 0;
        if (n >= 4) restartUnit("four presses");
        else if (n == 3) fix();
        else showPhone();
    }
    void fix() {
        if (Unit.linkUp()) { toast("The phone link is up. Opening it."); showPhone(); }
        else if (Unit.iphoneAsPlainUsb(this)) restartUnit("fix: phone not handed over");
        else toast("No phone detected. Unplug and replug the cable.");
    }

    /** One named runnable for everything, because the build toolchain cannot dex anonymous classes. */
    static final class Task implements Runnable {
        static final int SHOW = 1, HOME = 2, WATCH = 3, RESTART_IF_STUCK = 4, SHELL_REBOOT = 5, KEY_DOWN = 6, KEY_UP = 7, HOLD = 8, FIRE = 9;
        final CoreService s; final int what;
        Task(CoreService s, int what) { this.s = s; this.what = what; }
        @Override public void run() {
            switch (what) {
                case SHOW: s.showPhone(); break;
                case HOME: s.goHome(); break;
                case WATCH: s.watchStep(); break;
                case RESTART_IF_STUCK: if (Unit.stuck(s)) s.restartUnit("auto: phone not handed over"); break;
                case SHELL_REBOOT: Setup.rebootViaShell(); break;
                case KEY_DOWN: s.keyDown(); break;
                case KEY_UP: s.keyUp(); break;
                case HOLD: if (s.isDown) { s.held = true; s.presses = 0; s.goHome(); } break;
                case FIRE: s.fire(); break;
            }
        }
    }

    /** An iPhone showing up as an ordinary USB device: check shortly whether the unit handed the port over. */
    static final class Attach extends BroadcastReceiver {
        final CoreService s; Attach(CoreService s) { this.s = s; }
        @Override public void onReceive(Context c, Intent i) {
            UsbDevice d = i.getParcelableExtra(UsbManager.EXTRA_DEVICE);
            if (d != null && d.getVendorId() == Unit.APPLE_VENDOR) s.watchSoon(CHECK_AFTER_ATTACH_MS);
        }
    }
}
