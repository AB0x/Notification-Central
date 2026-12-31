package com.ab0x.notificationcentral

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibratorManager
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.provider.Settings
import android.webkit.MimeTypeMap
import java.util.concurrent.ConcurrentHashMap

data class Tone(val title: String, val uri: String)

object Sounds {
    val PHONE_DEFAULT: String = Settings.System.DEFAULT_NOTIFICATION_URI.toString()
    private val titles = ConcurrentHashMap<String, String>()
    private var playing: Ringtone? = null

    fun title(c: Context, uri: String?): String = when {
        uri.isNullOrEmpty() -> "No sound"
        uri == PHONE_DEFAULT -> "Phone default"
        else -> titles.getOrPut(uri) {
            val u = Uri.parse(uri)
            if (u.scheme == ContentResolver.SCHEME_ANDROID_RESOURCE) "App's own sound"
            else runCatching { RingtoneManager.getRingtone(c, u)?.getTitle(c) }.getOrNull() ?: "Custom sound"
        }
    }

    fun list(c: Context, type: Int): List<Tone> = runCatching {
        val m = RingtoneManager(c).apply { setType(type) }
        val cur = m.cursor
        buildList {
            while (cur.moveToNext()) {
                val t = cur.getString(RingtoneManager.TITLE_COLUMN_INDEX) ?: continue
                add(Tone(t, m.getRingtoneUri(cur.position).toString()))
            }
        }.distinctBy { it.uri }
    }.getOrDefault(emptyList())

    /** Audio files the user added through this app. */
    fun mine(c: Context): List<Tone> = runCatching {
        c.contentResolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE),
            "${MediaStore.Audio.Media.OWNER_PACKAGE_NAME}=?", arrayOf(c.packageName),
            "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE",
        )!!.use { q ->
            buildList {
                while (q.moveToNext()) add(
                    Tone(q.getString(1), "${MediaStore.Audio.Media.EXTERNAL_CONTENT_URI}/${q.getLong(0)}"),
                )
            }
        }
    }.getOrDefault(emptyList())

    /** Copies a file into the phone's Notifications folder, so Android itself can play it. */
    fun import(c: Context, src: Uri, fallbackName: String = "My sound"): Tone {
        val r = c.contentResolver
        val name = r.query(src, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: fallbackName
        val title = name.substringBeforeLast('.')
        val v = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, name)
            put(MediaStore.Audio.Media.TITLE, title)
            put(MediaStore.Audio.Media.MIME_TYPE, r.getType(src)
                ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.').lowercase())
                ?: "audio/mpeg")
            put(MediaStore.Audio.Media.RELATIVE_PATH, "Notifications/Notification Central")
            put(MediaStore.Audio.Media.IS_NOTIFICATION, 1)
            put(MediaStore.Audio.Media.IS_PENDING, 1)
        }
        val dst = r.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, v) ?: error("The phone refused the file")
        try {
            r.openInputStream(src)!!.use { i -> r.openOutputStream(dst)!!.use { o -> i.copyTo(o) } }
            r.update(dst, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
        } catch (e: Exception) {
            r.delete(dst, null, null)
            throw e
        }
        titles[dst.toString()] = title
        return Tone(title, dst.toString())
    }

    fun play(c: Context, uri: String?) {
        stop()
        if (uri.isNullOrEmpty()) return
        playing = runCatching {
            RingtoneManager.getRingtone(c, Uri.parse(uri))?.apply {
                audioAttributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
                play()
            }
        }.getOrNull()
    }

    fun stop() {
        runCatching { playing?.stop() }
        playing = null
    }
}

data class Vibe(val name: String, val pattern: List<Long>?)

object Vibes {
    /** pattern: wait, buzz, wait, buzz... in milliseconds. null is the phone's own pattern. */
    val presets = listOf(
        Vibe("Phone default", null),
        Vibe("Tick", listOf(0, 60)),
        Vibe("Short", listOf(0, 200)),
        Vibe("Long", listOf(0, 900)),
        Vibe("Double", listOf(0, 150, 120, 150)),
        Vibe("Triple", listOf(0, 120, 100, 120, 100, 120)),
        Vibe("Heartbeat", listOf(0, 90, 110, 220, 500, 90, 110, 220)),
        Vibe("Knock knock", listOf(0, 80, 90, 80, 350, 80, 90, 80)),
        Vibe("Urgent", listOf(0, 400, 120, 400, 120, 400, 120, 400)),
        Vibe("SOS", listOf(0, 100, 100, 100, 100, 100, 250, 300, 100, 300, 100, 300, 250, 100, 100, 100, 100, 100)),
    )

    fun name(a: Alert): String = when {
        !a.vibrate -> "No vibration"
        else -> presets.firstOrNull { it.pattern == a.pattern }?.name ?: "Custom pattern"
    }

    fun play(c: Context, pattern: List<Long>?) {
        val v = c.getSystemService(VibratorManager::class.java).defaultVibrator
        v.cancel()
        val p = pattern ?: listOf(0L, 250L, 250L, 250L)
        if (p.sum() <= 0) return
        v.vibrate(
            VibrationEffect.createWaveform(p.toLongArray(), -1),
            VibrationAttributes.createForUsage(VibrationAttributes.USAGE_NOTIFICATION),
        )
    }
}
