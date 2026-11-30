package com.tvhome.modern;

import android.service.notification.NotificationListenerService;

/**
 * Exists only so the home may ask Android which media sessions are active (Spotify, YouTube...):
 * MediaSessionManager.getActiveSessions() requires an enabled notification listener of this app.
 * Enable once with
 *   adb shell cmd notification allow_listener com.tvhome.modern/com.tvhome.modern.MediaListener
 * It reads no notifications.
 */
public class MediaListener extends NotificationListenerService {
}
