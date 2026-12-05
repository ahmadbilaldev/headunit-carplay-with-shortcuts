package dev.bilal.headunit;

import android.content.ComponentName;
import android.content.Context;
import java.util.ArrayList;
import java.util.List;

/** The compatibility check and the enable / turn-off steps. Runs on a worker thread. */
final class Setup {
    static final int OK = 0, WARN = 1, FAIL = 2;
    static final String ADB_HOST = "127.0.0.1";
    static final int ADB_PORT = 5555, TIMEOUT_MS = 15000;

    static final class Item {
        final String name, detail; final int status;
        Item(String n, int s, String d) { name = n; status = s; detail = d; }
    }
    static final class Report {
        final List<Item> items = new ArrayList<Item>();
        boolean supported = true;
        void add(String n, int s, String d) { items.add(new Item(n, s, d)); if (s == FAIL) supported = false; }
    }

    static LocalAdb adb() throws java.io.IOException { return LocalAdb.connect(ADB_HOST, ADB_PORT, TIMEOUT_MS); }

    /** Read-only. Changes nothing on the unit. */
    static Report check(Context c) {
        Report r = new Report();
        boolean svc = Unit.hasPackage(c, Unit.CARPLAY_SERVICE_PKG);
        r.add("Projection service in the firmware", svc ? OK : FAIL, svc ? Unit.CARPLAY_SERVICE_PKG : "not installed: this unit cannot do it");
        String sup = Unit.prop("ro.atc.carplay.support");
        r.add("Firmware reports support", "1".equals(sup) ? OK : FAIL, "ro.atc.carplay.support=" + (sup.isEmpty() ? "(unset)" : sup));
        r.add("Projection manager", Link.available() ? OK : FAIL, Link.available() ? "present" : "missing from this firmware");

        LocalAdb a = null;
        try {
            a = adb();
            String id = a.shell("id");
            r.add("Unit's debug port", id.contains("uid=") ? OK : FAIL, id.contains("uid=") ? "reachable" : "no shell");
            chip(r, a);
            r.add("Switch", OK, "global=" + a.shell("settings get global carplay_on") + " system=" + a.shell("settings get system carplay_on"));
        } catch (LocalAdb.AuthRequired e) {
            r.add("Unit's debug port", FAIL, "asks for authorisation; this app will not go past that");
        } catch (Exception e) {
            r.add("Unit's debug port", FAIL, "not reachable on this unit (turn on network debugging in Developer options)");
        } finally { if (a != null) a.close(); }
        return r;
    }

    /** The Apple authentication chip must answer at the address the firmware is configured for. */
    private static void chip(Report r, LocalAdb a) throws java.io.IOException {
        String cfg = Unit.prop("persist.carplay.i2c.slave_addr");
        int want = -1; try { want = Integer.parseInt(cfg.trim()); } catch (Exception e) { }
        String out = "";
        for (int i = 0; i < 5; i++) out += a.shell("i2cdetect -y -r 6 0x10 0x11 2>&1") + "\n";   // the chip sleeps: ask several times
        // The unit reads the chip itself at boot and logs it; that counts even when the probe sees nothing.
        boolean seenAtBoot = a.shell("logcat -d | grep -c 'MFICp]read result 1'").trim().matches("[1-9][0-9]*");
        Item v = chipVerdict(out, want, seenAtBoot);
        r.add(v.name, v.status, v.detail);
    }

    /** Pure: turns i2cdetect output and the configured address into a verdict. */
    /** An empty probe is "unknown", never "no chip": the chip sleeps and ignores most probes. */
    static Item chipVerdict(String out, int want, boolean seenAtBoot) {
        String n = "Authentication chip";
        String boot = seenAtBoot ? "the unit found it at boot" : null;
        if (out.contains("not found") || out.contains("inaccessible") || out.contains("No such file") || out.contains("denied"))
            return seenAtBoot ? new Item(n, OK, boot) : new Item(n, WARN, "cannot probe on this unit; plugging the phone in will tell");
        boolean at10 = false, at11 = false, sawRow = false;
        for (String line : out.split("\n")) {
            if (!line.startsWith("10:")) continue;
            sawRow = true;
            String[] t = line.substring(3).trim().split("\\s+");
            if (t.length > 0 && t[0].equalsIgnoreCase("10")) at10 = true;
            for (String x : t) if (x.equalsIgnoreCase("11")) at11 = true;
        }
        if (!sawRow) return seenAtBoot ? new Item(n, OK, boot) : new Item(n, WARN, "probe gave no answer; plugging the phone in will tell");
        if (at10 && at11) return new Item(n, WARN, "answers at both addresses; configured " + want);
        int found = at11 ? 0x11 : at10 ? 0x10 : -1;
        if (found < 0) return seenAtBoot ? new Item(n, OK, boot + " (asleep now)") : new Item(n, WARN, "did not answer. It sleeps, so this is not a no: check again, or plug the phone in");
        if (found == want) return new Item(n, OK, "answers at 0x" + Integer.toHexString(found) + ", as configured");
        return new Item(n, FAIL, "answers at 0x" + Integer.toHexString(found) + " but the firmware is set to " + want + ". Fixing that needs root: not supported");
    }

    static String listener(Context c) { return new ComponentName(c, Wake.class).flattenToString(); }

    /** Turns the unit's switch on, remembering what was there before. Returns a short log. */
    static String enable(Context c) throws Exception {
        LocalAdb a = adb();
        try {
            if (Prefs.get(c, "priorGlobal") == null) {
                Prefs.set(c, "priorGlobal", a.shell("settings get global carplay_on"));
                Prefs.set(c, "priorSystem", a.shell("settings get system carplay_on"));
            }
            a.shell("settings put global carplay_on 1");
            a.shell("settings put system carplay_on 1");
            a.shell("cmd notification allow_listener " + listener(c));
            String g = a.shell("settings get global carplay_on"), s = a.shell("settings get system carplay_on");
            if (!"1".equals(g) || !"1".equals(s)) throw new Exception("the unit did not accept the setting (global=" + g + " system=" + s + ")");
            Prefs.set(c, "enabled", true);
            return "Switch is on. Restart the unit to finish.";
        } finally { a.close(); }
    }

    /** Puts the switch back exactly as it was found. */
    static String disable(Context c) throws Exception {
        LocalAdb a = adb();
        try {
            String pg = Prefs.get(c, "priorGlobal"), ps = Prefs.get(c, "priorSystem");
            a.shell(pg == null || "null".equals(pg) ? "settings delete global carplay_on" : "settings put global carplay_on " + pg);
            a.shell(ps == null || "null".equals(ps) ? "settings put system carplay_on 0" : "settings put system carplay_on " + ps);
            a.shell("cmd notification disallow_listener " + listener(c));
            Prefs.set(c, "enabled", false);
            return "Switched off and restored (global=" + a.shell("settings get global carplay_on") + " system=" + a.shell("settings get system carplay_on") + "). You can uninstall now.";
        } finally { a.close(); }
    }

    /** Fallback restart for units without the BWIC car service. */
    static void rebootViaShell() {
        LocalAdb a = null;
        try { a = adb(); a.shell("reboot"); } catch (Exception e) { } finally { if (a != null) a.close(); }
    }
}
