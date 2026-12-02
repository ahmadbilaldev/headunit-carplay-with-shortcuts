package dev.bilal.headunit;

import android.content.Intent;
import android.service.notification.NotificationListenerService;

/**
 * Boot anchor. Some head units force-stop third-party apps at shutdown, and a force-stopped app gets no
 * BOOT_COMPLETED. The system does re-bind enabled notification listeners, so this one (which never looks
 * at a notification) is what starts the app again.
 */
public class Wake extends NotificationListenerService {
    @Override public void onListenerConnected() {
        if (Prefs.enabled(this)) try { startForegroundService(new Intent(this, CoreService.class)); } catch (Exception e) { }
    }
}
