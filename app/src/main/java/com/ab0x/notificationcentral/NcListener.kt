package com.ab0x.notificationcentral

import android.app.NotificationChannel
import android.os.Process
import android.os.UserHandle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

class NcListener : NotificationListenerService() {

    override fun onListenerConnected() {
        live = this
        Repo.onConnected()
    }

    override fun onListenerDisconnected() {
        if (live === this) live = null
        Repo.connected.value = false
    }

    override fun onDestroy() {
        if (live === this) live = null
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification, map: RankingMap) {
        if (sbn.user != Process.myUserHandle()) return
        val r = Ranking()
        if (map.getRanking(sbn.key, r)) Repo.onPosted(sbn, r)
    }

    override fun onNotificationChannelModified(
        pkg: String, user: UserHandle, channel: NotificationChannel, modificationType: Int,
    ) {
        if (user == Process.myUserHandle()) Repo.onChannelModified(pkg, channel, modificationType)
    }

    companion object {
        @Volatile
        var live: NcListener? = null
    }
}
