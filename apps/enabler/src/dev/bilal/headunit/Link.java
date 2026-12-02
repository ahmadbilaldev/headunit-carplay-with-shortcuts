package dev.bilal.headunit;

import android.os.Handler;
import android.view.Surface;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.List;

/**
 * The unit's own phone-projection manager, com.autochips.carplay.CarplayManager, which lives on the
 * firmware's boot classpath. Reached by reflection so the app builds without vendor stubs and simply
 * reports "not supported" on units that lack it.
 * Screen logic follows github.com/riazosama/headunit-carplay (MIT).
 */
final class Link {
    static final String MANAGER = "com.autochips.carplay.CarplayManager";
    static final int CONNECTED = 2;          // CarplayCommon.CONNECTION_STATE_CONNECTED
    static final int ENTITY_CONTROLLER = 1;  // the phone owns the screen
    static final int URL_ID_EMPTY = 1;       // "show the phone's last screen"

    interface Events { void onPhoneConnected(); void onPhoneWantsScreen(); void onPhoneWantsCarUi(); }

    static boolean available() { try { Class.forName(MANAGER); return true; } catch (Throwable t) { return false; } }

    static Object manager() throws Exception { return Class.forName(MANAGER).getMethod("getDefaultManager").invoke(null); }

    /** Calls a no-argument method; returns its result or an "err:" string. */
    static Object call(String name) {
        try { Object m = manager(); return m == null ? "no-manager" : m.getClass().getMethod(name).invoke(m); }
        catch (Throwable t) { return "err:" + (t.getCause() != null ? t.getCause() : t).getClass().getSimpleName(); }
    }

    static boolean phoneConnected() { Object l = call("getConnectedDevices"); return l instanceof List && !((List<?>) l).isEmpty(); }

    static void requestPhoneScreen() {
        try { Object m = manager(); m.getClass().getMethod("requestDeviceUI", int.class, String.class).invoke(m, URL_ID_EMPTY, ""); } catch (Throwable t) { }
    }
    static void startVideo(Surface s) {
        try { Object m = manager(); m.getClass().getMethod("startVideo", Surface.class).invoke(m, s); } catch (Throwable t) { }
    }
    static void stopVideo() {
        try { Object m = manager(); m.getClass().getMethod("stopVideo", boolean.class).invoke(m, true); } catch (Throwable t) { }
    }
    static void touch(boolean pressed, int x, int y) {
        try { Object m = manager(); m.getClass().getMethod("updateTouchScreen", boolean.class, int.class, int.class).invoke(m, pressed, x, y); } catch (Throwable t) { }
    }

    /** Registers for connection events. Returns the vendor's result code, or -1. */
    static int listen(Events e) {
        try {
            Class<?> cb = Class.forName(MANAGER + "$CarplayCallback");
            Object proxy = Proxy.newProxyInstance(cb.getClassLoader(), new Class<?>[]{cb}, new Bridge(e));
            Object m = manager();
            Object r = m.getClass().getMethod("registerCallback", cb, Handler.class).invoke(m, proxy, null);
            return r instanceof Integer ? (Integer) r : 0;
        } catch (Throwable t) { return -1; }
    }

    /** Turns the vendor callback interface into our three events. */
    static final class Bridge implements InvocationHandler {
        final Events e; Bridge(Events e) { this.e = e; }
        @Override public Object invoke(Object p, Method m, Object[] a) {
            String n = m.getName();
            try {
                if ("onConnectionStateChanged".equals(n) && a != null && a.length == 2 && a[1] instanceof Integer && (Integer) a[1] == CONNECTED) e.onPhoneConnected();
                else if ("onResourceStateChanged".equals(n) && a != null && a.length == 1 && a[0] != null) {
                    Object screen = a[0].getClass().getMethod("getMainScreen").invoke(a[0]);
                    if (screen instanceof Integer && (Integer) screen == ENTITY_CONTROLLER) e.onPhoneWantsScreen();
                } else if ("onRequestAccessoryUI".equals(n)) e.onPhoneWantsCarUi();
                else if ("hashCode".equals(n)) return System.identityHashCode(p);
                else if ("equals".equals(n)) return p == a[0];
                else if ("toString".equals(n)) return "LinkBridge";
            } catch (Throwable t) { }
            Class<?> r = m.getReturnType();
            if (r == boolean.class) return false;
            if (r == int.class) return 0;
            return null;
        }
    }
}
