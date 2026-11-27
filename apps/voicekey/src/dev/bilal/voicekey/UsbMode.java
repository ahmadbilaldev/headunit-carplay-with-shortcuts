package dev.bilal.voicekey;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbManager;
import android.util.Log;
import java.net.NetworkInterface;

/**
 * Read-only view of the CarPlay USB state, for the log: am broadcast -n dev.bilal.voicekey/.UsbMode
 *
 * Wired CarPlay needs the USB port switched from host mode to "carplay" device mode
 * (sys.usb.state=carplay, ncm0 present). The vendor USB daemon does that at boot.
 * DO NOT call the daemon's switchToCarplay / resumeUSBOTG (binder "usb_daemon",
 * com.autochips.usbd.IUSBDService, transactions 6 and 7) from an app: on this firmware that
 * ended in a kernel oops in usb_control_msg and a reboot.
 */
public class UsbMode extends BroadcastReceiver {
    static final int APPLE_VENDOR = 1452;

    @Override public void onReceive(Context c, Intent i) {
        if (i.hasExtra("reboot")) { c.startForegroundService(new Intent(c, KeyService.class).putExtra("reboot", i.getIntExtra("reboot", 1))); return; }
        String act = i.getStringExtra("do");
        Log.e(KeyService.TAG, "usb state: " + state(c) + " carplay: " + CarPlay.describe()
            + ("enable".equals(act) ? " enable() -> " + CarPlay.enable() : "") + ("disable".equals(act) ? " disable() -> " + CarPlay.disable() : ""));
    }

    static boolean carplayLinkUp() {
        try { return NetworkInterface.getByName("ncm0") != null; } catch (Exception e) { return false; }
    }

    /** An iPhone visible to Android's USB host stack means the port is still in host mode. */
    static boolean iphoneInHostMode(Context c) {
        try {
            UsbManager um = (UsbManager) c.getSystemService(Context.USB_SERVICE);
            for (UsbDevice dev : um.getDeviceList().values()) if (dev.getVendorId() == APPLE_VENDOR) return true;
        } catch (Exception e) { }
        return false;
    }

    /** "carplay" once the port has been switched; "adb" (or similar) while it is still an ordinary host port. */
    static String usbConfig() {
        try { return (String) Class.forName("android.os.SystemProperties").getMethod("get", String.class, String.class).invoke(null, "sys.usb.state", ""); }
        catch (Throwable t) { return ""; }
    }

    static boolean switched() { return "carplay".equals(usbConfig()); }

    static String state(Context c) { return "iphoneHost=" + iphoneInHostMode(c) + " ncm0=" + carplayLinkUp() + " usb=" + usbConfig(); }
}
