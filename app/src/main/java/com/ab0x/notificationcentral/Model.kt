package com.ab0x.notificationcentral

import android.app.NotificationChannel
import android.app.NotificationManager
import android.media.AudioAttributes
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject

/** The part of a notification channel that this app lets the user change. */
data class Alert(
    val importance: Int,
    val sound: String?,
    val vibrate: Boolean,
    val pattern: List<Long>?,
    val badge: Boolean,
    val lockscreen: Int,
    val bypassDnd: Boolean,
) {
    val level: Level get() = Level.of(importance)
    val audible: Boolean get() = importance >= NotificationManager.IMPORTANCE_DEFAULT && sound != null
    val vibrates: Boolean get() = importance >= NotificationManager.IMPORTANCE_DEFAULT && vibrate

    fun json(): JSONObject = JSONObject().put("i", importance).put("s", sound).put("v", vibrate)
        .put("p", pattern?.let { JSONArray(it) }).put("b", badge).put("l", lockscreen).put("d", bypassDnd)

    companion object {
        fun from(o: JSONObject) = Alert(
            o.getInt("i"), o.str("s"), o.getBoolean("v"),
            o.optJSONArray("p")?.let { a -> List(a.length()) { a.getLong(it) } },
            o.getBoolean("b"), o.getInt("l"), o.optBoolean("d"),
        )
    }
}

enum class Level(val label: String, val hint: String, val importance: Int) {
    OFF("Off", "Never shown", NotificationManager.IMPORTANCE_NONE),
    SILENT("Silent", "Shown, but no sound or vibration", NotificationManager.IMPORTANCE_LOW),
    SOUND("Sound", "Rings, without covering the screen", NotificationManager.IMPORTANCE_DEFAULT),
    POPUP("Pop-up", "Rings and drops down over the screen", NotificationManager.IMPORTANCE_HIGH);

    companion object {
        fun of(importance: Int) = when {
            importance <= NotificationManager.IMPORTANCE_NONE -> OFF
            importance <= NotificationManager.IMPORTANCE_LOW -> SILENT
            importance == NotificationManager.IMPORTANCE_DEFAULT -> SOUND
            else -> POPUP
        }
    }
}

fun JSONObject.str(k: String): String? = if (isNull(k)) null else getString(k)

fun NotificationChannel.alert() = Alert(
    importance, sound?.toString(), shouldVibrate(), vibrationPattern?.toList()?.takeIf { it.isNotEmpty() },
    canShowBadge(), lockscreenVisibility, canBypassDnd(),
)

fun NotificationChannel.write(a: Alert) {
    importance = a.importance
    setSound(
        a.sound?.let(Uri::parse),
        audioAttributes ?: AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
    )
    // Setting a pattern also switches vibration on or off, so the switch goes last.
    vibrationPattern = if (a.vibrate) a.pattern?.toLongArray() else null
    enableVibration(a.vibrate)
    setShowBadge(a.badge)
    lockscreenVisibility = a.lockscreen
    setBypassDnd(a.bypassDnd)
}

/** Ringing calls keep their own tone when a whole app is changed at once. */
val NotificationChannel.isCall: Boolean
    get() = audioAttributes?.usage == AudioAttributes.USAGE_NOTIFICATION_RINGTONE

data class AppSource(
    val pkg: String,
    val label: String,
    val system: Boolean,
    val blocked: Boolean,
    val channels: List<NotificationChannel>,
    val groups: Map<String, String>,
) {
    fun channel(id: String) = channels.firstOrNull { it.id == id }
    fun conversation(convId: String, parent: String) =
        channels.firstOrNull { it.conversationId == convId && it.parentChannelId == parent }

    val categories: List<NotificationChannel> get() = channels.filter { it.conversationId == null }
}

/** One chat inside an app: a contact or a group. */
data class Person(
    val pkg: String,
    val convId: String,
    val parentId: String,
    val name: String,
    val group: Boolean,
    val lastSeen: Long,
) {
    val key get() = "$pkg|$convId"
    fun json(): JSONObject = JSONObject().put("pkg", pkg).put("c", convId).put("p", parentId)
        .put("n", name).put("g", group).put("t", lastSeen)

    companion object {
        fun from(o: JSONObject) = Person(
            o.getString("pkg"), o.getString("c"), o.getString("p"), o.getString("n"),
            o.getBoolean("g"), o.getLong("t"),
        )
    }
}

/** One arrival. The message text is never stored, only who/what it came from. */
data class Event(
    val key: String,
    val pkg: String,
    val channelId: String,
    val channelName: String,
    val convId: String?,
    val title: String,
    val time: Long,
    val count: Int,
) {
    fun json(): JSONObject = JSONObject().put("k", key).put("pkg", pkg).put("c", channelId)
        .put("cn", channelName).put("v", convId).put("n", title).put("t", time).put("x", count)

    companion object {
        fun from(o: JSONObject) = Event(
            o.getString("k"), o.getString("pkg"), o.getString("c"), o.getString("cn"),
            o.str("v"), o.getString("n"), o.getLong("t"), o.getInt("x"),
        )
    }
}

/** A change made here: what it was before, and what the user wants. */
data class Rule(
    val pkg: String,
    val channelId: String,
    val convId: String?,
    val parentId: String?,
    val original: Alert,
    val wanted: Alert,
) {
    val key get() = if (convId != null) "$pkg|chat|$convId" else "$pkg|$channelId"
    fun json(): JSONObject = JSONObject().put("pkg", pkg).put("c", channelId).put("v", convId)
        .put("p", parentId).put("o", original.json()).put("w", wanted.json())

    companion object {
        fun from(o: JSONObject) = Rule(
            o.getString("pkg"), o.getString("c"), o.str("v"), o.str("p"),
            Alert.from(o.getJSONObject("o")), Alert.from(o.getJSONObject("w")),
        )
    }
}

sealed interface Target {
    val pkg: String

    data class Channel(override val pkg: String, val id: String) : Target
    data class Chat(override val pkg: String, val convId: String) : Target
    data class WholeApp(override val pkg: String) : Target
}
