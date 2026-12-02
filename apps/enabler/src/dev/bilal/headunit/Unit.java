package dev.bilal.headunit;

import android.content.Context;
import android.content.pm.PackageManager;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbManager;

/** Read-only facts about the head unit. Nothing here changes anything. */
final class Unit {
    static final int APPLE_VENDOR = 1452;
    static final String CARPLAY_SERVICE_PKG = "com.autochips.carplay";
    static final String BW_CAR_PKG = "com.bw.car";

    static String prop(String key) {
        try { return (String) Class.forName("android.os.SystemProperties").getMethod("get", String.class, String.class).invoke(null, key, ""); }
        catch (Throwable t) { return ""; }
    }

    static boolean hasPackage(Context c, String pkg) {
        try { c.getPackageManager().getPackageInfo(pkg, 0); return true; } catch (PackageManager.NameNotFoundException e) { return false; }
    }

    /** "carplay" once the USB port has been handed to the phone. */
    static boolean linkUp() { return "carplay".equals(prop("sys.usb.state")); }

    /** An iPhone listed as an ordinary USB device: plugged in, but the port has not been handed over. */
    static boolean iphoneAsPlainUsb(Context c) {
        try {
            UsbManager um = (UsbManager) c.getSystemService(Context.USB_SERVICE);
            for (UsbDevice d : um.getDeviceList().values()) if (d.getVendorId() == APPLE_VENDOR) return true;
        } catch (Exception e) { }
        return false;
    }

    static boolean stuck(Context c) { return iphoneAsPlainUsb(c) && !linkUp(); }

    static String describe(Context c) {
        return "usb=" + prop("sys.usb.state") + " iphoneAsUsb=" + iphoneAsPlainUsb(c) + " enabled=" + Link.call("isEnabled");
    }

    static String model() { return prop("ro.build.display.id") + " / Android " + prop("ro.build.version.release"); }
}
