package dev.bilal.voicekey;

/**
 * The head unit's own CarPlay switch, through its framework class com.autochips.carplay.CarplayManager
 * (the same class the CarPlay screen app uses). enable() is what arms the unit to hand the USB port to
 * an iPhone; it is normally called once at boot.
 */
final class CarPlay {
    private static Object mgr() throws Exception {
        return Class.forName("com.autochips.carplay.CarplayManager").getMethod("getDefaultManager").invoke(null);
    }
    private static Object call(String m) {
        try { Object o = mgr(); return o == null ? "no-manager" : o.getClass().getMethod(m).invoke(o); }
        catch (Throwable t) { return "err:" + (t.getCause() != null ? t.getCause() : t); }
    }
    static boolean isEnabled() { return Boolean.TRUE.equals(call("isEnabled")); }
    static Object enable() { return call("enable"); }
    static String describe() { return "enabled=" + call("isEnabled") + " state=" + call("getEnableState"); }
}
