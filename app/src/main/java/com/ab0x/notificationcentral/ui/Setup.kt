package com.ab0x.notificationcentral.ui

import android.content.Intent
import android.media.AudioManager
import android.media.RingtoneManager
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ab0x.notificationcentral.Access
import com.ab0x.notificationcentral.R
import com.ab0x.notificationcentral.Repo
import com.ab0x.notificationcentral.Sounds

@Composable
private fun Step(done: Boolean, title: String, body: String, actions: @Composable () -> Unit) = Card(
    Modifier.fillMaxWidth(),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
) {
    Column(Modifier.padding(20.dp), Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            if (done) Glyph(R.drawable.i_check, "Done", tint = MaterialTheme.colorScheme.primary)
        }
        Text(body, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (!done) actions()
    }
}

@Composable
fun SetupScreen(onDone: () -> Unit, onSkip: (() -> Unit)?, onBack: (() -> Unit)?) {
    val c = LocalContext.current
    var access by remember { mutableStateOf(Access.hasListener(c)) }
    var link by remember { mutableStateOf(Access.hasLink(c)) }
    var error by remember { mutableStateOf<String?>(null) }
    fun check() {
        access = Access.hasListener(c)
        link = Access.hasLink(c)
        if (access && link && onBack == null) onDone()
    }
    LifecycleResumeEffect(Unit) { check(); onPauseOrDispose { } }

    Page(if (onBack == null) "Two switches to start" else "Setup", onBack) { pad ->
        Column(
            Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            Arrangement.spacedBy(16.dp),
        ) {
            Step(
                access, "1. Notification access",
                "Lets this app see what arrives and which app, contact or group sent it. Message text is never saved, and the app has no internet permission.",
            ) {
                Button({ c.open(Access.listenerSettings(c)) }) { Text("Switch on access") }
                Text(
                    "Switch greyed out? Try it once, then open App info, tap ⋮ at the top and choose \"Allow restricted settings\". Android asks this for apps installed from outside the Play Store.",
                    style = MaterialTheme.typography.bodySmall,
                )
                TextButton({ c.open(Access.appInfo(c.packageName)) }) { Text("Open App info") }
            }
            Step(
                link, "2. Full control",
                "Lets this app list and change the notification settings of every other app. Android allows that only after you link the app to a nearby device in its own list. Pick anything: your earbuds, watch, TV or Wi-Fi router. The app never connects to it.",
            ) {
                Button({
                    error = null
                    Access.link(c) { e -> if (e == null) { Repo.refresh(); check() } else error = e }
                }, enabled = access) { Text("Choose a device") }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
            if (onSkip != null) TextButton(onSkip) { Text("Look around first") }
        }
    }
}

/** The phone's own sounds and volumes, which every app set to "Phone default" follows. */
@Composable
fun PhoneTab(nav: Nav) {
    val c = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) { tick++; onPauseOrDispose { } }
    val linked by Repo.linked.collectAsStateWithLifecycle()
    val live by Repo.connected.collectAsStateWithLifecycle()

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
        Header("Phone sounds")
        val canWrite = remember(tick) { Settings.System.canWrite(c) }
        listOf(
            Triple("Ringtone", RingtoneManager.TYPE_RINGTONE, R.drawable.i_phone),
            Triple("Default notification sound", RingtoneManager.TYPE_NOTIFICATION, R.drawable.i_sound),
            Triple("Default alarm sound", RingtoneManager.TYPE_ALARM, R.drawable.i_recent),
        ).forEach { (name, type, icon) ->
            val now = remember(tick) { RingtoneManager.getActualDefaultRingtoneUri(c, type)?.toString() }
            OptionRow(icon, name, soundTitle(now), if (now != null) ({ Sounds.play(c, now) }) else null) {
                if (!canWrite) {
                    c.toast("Allow \"Modify system settings\" first, then come back")
                    c.open(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${c.packageName}")))
                } else nav.go(Route.PickSound(now, name.lowercase()) { s ->
                    if (s != Sounds.PHONE_DEFAULT) runCatching {
                        RingtoneManager.setActualDefaultRingtoneUri(c, type, s?.let(Uri::parse))
                    }.onFailure { c.toast("Android refused: ${it.message}") }
                })
            }
        }

        Header("Volume")
        Volume("Ringtone", AudioManager.STREAM_RING, tick)
        Volume("Notifications", AudioManager.STREAM_NOTIFICATION, tick)
        Volume("Alarms", AudioManager.STREAM_ALARM, tick)

        Header("This app")
        OptionRow(
            R.drawable.i_check, "Setup",
            if (live && linked) "Both switches are on" else "Something is off. Tap to fix it.",
        ) { nav.go(Route.Setup) }
    }
}

@Composable
private fun Volume(name: String, stream: Int, tick: Int) {
    val c = LocalContext.current
    val am = remember { c.getSystemService(AudioManager::class.java) }
    val min = am.getStreamMinVolume(stream).toFloat()
    val max = am.getStreamMaxVolume(stream).toFloat()
    var v by remember(tick) { mutableFloatStateOf(am.getStreamVolume(stream).toFloat()) }
    Column(Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) {
        Text(name, style = MaterialTheme.typography.titleMedium)
        Slider(
            v, { v = it }, valueRange = min..max, steps = (max - min).toInt() - 1,
            onValueChangeFinished = {
                runCatching { am.setStreamVolume(stream, v.toInt(), AudioManager.FLAG_PLAY_SOUND) }
                    .onFailure { c.toast("Android blocks this while Do Not Disturb is on") }
                v = am.getStreamVolume(stream).toFloat()
            },
        )
    }
}
