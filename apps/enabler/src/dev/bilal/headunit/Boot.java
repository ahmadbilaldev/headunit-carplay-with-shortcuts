package dev.bilal.headunit;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class Boot extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        if (Prefs.enabled(c)) try { c.startForegroundService(new Intent(c, CoreService.class)); } catch (Exception e) { }
    }
}
