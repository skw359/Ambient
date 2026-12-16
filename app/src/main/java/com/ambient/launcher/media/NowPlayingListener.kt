package com.ambient.launcher.media

import android.service.notification.NotificationListenerService

/**
 * Android only lets an app see another app's media session if it has an enabled notification
 * listener. This is that listener, and it is deliberately empty: Ambient never reads, stores or
 * dismisses notifications. Off until the user allows it (Settings > Now playing).
 */
class NowPlayingListener : NotificationListenerService()
