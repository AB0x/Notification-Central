package com.ab0x.notificationcentral

import android.app.NotificationManager
import android.companion.AssociationInfo
import android.companion.AssociationRequest
import android.companion.CompanionDeviceManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.net.Uri
import android.provider.Settings
import android.service.notification.NotificationListenerService

/**
 * The two switches the app needs.
 *
 * 1. Notification access: see what arrives and where it comes from.
 * 2. The companion link: Android only lets a notification listener read and edit other apps'
 *    channels once the user has linked it to a device in Android's own dialog. Any device that is
 *    nearby will do, including a Wi-Fi router; the app never connects to it.
 */
object Access {
    fun component(c: Context) = ComponentName(c, NcListener::class.java)

    fun hasListener(c: Context): Boolean =
        c.getSystemService(NotificationManager::class.java).isNotificationListenerAccessGranted(component(c))

    private fun cdm(c: Context) = c.getSystemService(CompanionDeviceManager::class.java)

    fun hasLink(c: Context): Boolean = runCatching { cdm(c).myAssociations.isNotEmpty() }.getOrDefault(false)

    fun link(activity: Context, done: (String?) -> Unit) {
        if (hasLink(activity)) return done(null)
        try {
            // No filter: Android lists every Bluetooth and Wi-Fi device it can find.
            cdm(activity).associate(
                AssociationRequest.Builder().build(), activity.mainExecutor,
                object : CompanionDeviceManager.Callback() {
                    override fun onAssociationPending(intentSender: IntentSender) {
                        runCatching { activity.startIntentSender(intentSender, null, 0, 0, 0) }
                            .onFailure { done("Android could not open its device list.") }
                    }

                    override fun onAssociationCreated(associationInfo: AssociationInfo) = done(null)
                    override fun onFailure(error: CharSequence?) =
                        done("No device was chosen. Turn on Bluetooth and Wi-Fi, then try again.")
                },
            )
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
