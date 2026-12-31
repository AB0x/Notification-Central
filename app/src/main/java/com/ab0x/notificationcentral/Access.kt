package com.ab0x.notificationcentral

import android.app.NotificationManager
import android.companion.AssociationInfo
import android.companion.AssociationRequest
import android.companion.CompanionDeviceManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.service.notification.NotificationListenerService

/**
 * The two switches the app needs.
 *
 * 1. Notification access: see what arrives and where it comes from.
 * 2. The companion link: Android only lets a notification listener read and edit other apps'
 *    channels when it has a companion association. A self-managed association is a public API
 *    and needs no real device.
 */
object Access {
    fun component(c: Context) = ComponentName(c, NcListener::class.java)

    fun hasListener(c: Context): Boolean =
        c.getSystemService(NotificationManager::class.java).isNotificationListenerAccessGranted(component(c))

    private fun cdm(c: Context) = c.getSystemService(CompanionDeviceManager::class.java)

    fun hasLink(c: Context): Boolean = runCatching { cdm(c).myAssociations.isNotEmpty() }.getOrDefault(false)

    fun link(c: Context, done: (String?) -> Unit) {
        if (hasLink(c)) return done(null)
        try {
            val request = AssociationRequest.Builder()
                .setSelfManaged(true)
                .setDisplayName(c.getString(R.string.app_name))
                .build()
            cdm(c).associate(request, c.mainExecutor, object : CompanionDeviceManager.Callback() {
                override fun onAssociationPending(intentSender: android.content.IntentSender) {
                    // Android only asks here on versions that want a confirmation screen.
                    runCatching { c.startIntentSender(intentSender, null, 0, 0, 0) }
                        .onFailure { done(it.message ?: "Android could not show its confirmation screen") }
                }

                override fun onAssociationCreated(associationInfo: AssociationInfo) = done(null)
                override fun onFailure(error: CharSequence?) = done(error?.toString() ?: "Android refused the link")
            })
        } catch (e: Exception) {
            done(e.message ?: e.javaClass.simpleName)
        }
    }

    fun rebind(c: Context) {
        if (hasListener(c) && NcListener.live == null) {
            runCatching { NotificationListenerService.requestRebind(component(c)) }
        }
    }

    fun listenerSettings(c: Context) = Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
        .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, component(c).flattenToString())

    fun appInfo(pkg: String) =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", pkg, null))

    fun systemPage(pkg: String, channelId: String?, convId: String?): Intent =
        if (channelId == null) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, pkg)
        } else {
            Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, pkg)
                .putExtra(Settings.EXTRA_CHANNEL_ID, channelId)
                .apply { if (convId != null) putExtra(Settings.EXTRA_CONVERSATION_ID, convId) }
        }
}
