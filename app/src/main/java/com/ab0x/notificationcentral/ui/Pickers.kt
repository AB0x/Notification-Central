package com.ab0x.notificationcentral.ui

import android.media.RingtoneManager
import android.net.Uri
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.ab0x.notificationcentral.Sounds
import com.ab0x.notificationcentral.Tone
import com.ab0x.notificationcentral.Vibes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
private fun Choice(title: String, on: Boolean, pick: () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(onClick = pick).heightIn(min = 52.dp).padding(horizontal = 16.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    RadioButton(on, null, Modifier.padding(end = 14.dp))
    Text(title, style = MaterialTheme.typography.bodyLarge)
}

@Composable
private fun UseBar(label: String, enabled: Boolean, use: () -> Unit) = Surface(tonalElevation = 3.dp) {
    Button(use, Modifier.fillMaxWidth().padding(16.dp).height(52.dp), enabled = enabled) { Text(label) }
}

/** Tap to hear, then "Use". */
@Composable
fun SoundScreen(r: Route.PickSound, nav: Nav) {
    val c = LocalContext.current
    val scope = rememberCoroutineScope()
    var sel by rememberSaveable { mutableStateOf(r.current) }
    var q by rememberSaveable { mutableStateOf("") }
    var tick by remember { mutableIntStateOf(0) }
    val lists by produceState<List<Pair<String, List<Tone>>>>(emptyList(), tick) {
        value = withContext(Dispatchers.IO) {
            val seen = HashSet<String>()
            listOf(
                "My files" to Sounds.mine(c),
                "Notification sounds" to Sounds.list(c, RingtoneManager.TYPE_NOTIFICATION),
                "Ringtones" to Sounds.list(c, RingtoneManager.TYPE_RINGTONE),
                "Alarms" to Sounds.list(c, RingtoneManager.TYPE_ALARM),
            ).map { (h, l) -> h to l.filter { seen.add(it.uri) } }
        }
    }
    val file = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { src: Uri? ->
        if (src != null) scope.launch {
            withContext(Dispatchers.IO) { runCatching { Sounds.import(c, src) } }
                .onSuccess { sel = it.uri; tick++; Sounds.play(c, it.uri) }
                .onFailure { c.toast("Could not add this file: ${it.message}") }
        }
    }
    fun pick(uri: String?) { sel = uri; Sounds.play(c, uri) }

    Page("Sound for ${r.title}", nav::back) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().imePadding()) {
            SearchBox(q, { q = it }, "Search sounds")
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 16.dp)) {
                if (q.isBlank()) {
                    item {
                        FilledTonalButton({ file.launch(arrayOf("audio/*")) }, Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                            Text("Add my own audio file")
                        }
                    }
                    if (!r.phone) item { Choice("Phone default", sel == Sounds.PHONE_DEFAULT) { pick(Sounds.PHONE_DEFAULT) } }
                    item { Choice("No sound", sel == null) { pick(null) } }
                }
                lists.forEach { (h, all) ->
                    val l = all.filter { q.isBlank() || it.title.contains(q, true) }
                    if (l.isNotEmpty()) {
                        item(h) { Header(h) }
                        items(l, key = { it.uri }) { Choice(it.title, sel == it.uri) { pick(it.uri) } }
                    }
                }
            }
            UseBar("Use this sound", sel != r.current) { nav.back(); r.onPick(sel) }
        }
    }
}

@Composable
fun VibeScreen(r: Route.PickVibe, nav: Nav) {
    val c = LocalContext.current
    var on by remember { mutableStateOf(r.on) }
    var sel by remember { mutableStateOf(r.current) }
    var mine by remember { mutableStateOf(r.current?.takeIf { p -> Vibes.presets.none { it.pattern == p } }) }
    var last by remember { mutableStateOf(0L) }
    fun pick(p: List<Long>?) { on = true; sel = p; Vibes.play(c, p) }

    Page("Vibration", nav::back) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            LazyColumn(Modifier.weight(1f)) {
                item { Choice("No vibration", !on) { on = false } }
                items(Vibes.presets) { v -> Choice(v.name, on && sel == v.pattern) { pick(v.pattern) } }
                item { Header("Make your own") }
                item {
                    Box(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(120.dp).clip(RoundedCornerShape(24.dp))
                            .background(MaterialTheme.colorScheme.secondaryContainer)
                            .pointerInput(Unit) {
                                detectTapGestures(onPress = {
                                    val down = SystemClock.uptimeMillis()
                                    val old = mine.orEmpty()
                                    // A pause of over 2 seconds starts a new pattern.
                                    val fresh = old.isEmpty() || last == 0L || down - last > 2000 || old.size >= 20
                                    tryAwaitRelease()
                                    val up = SystemClock.uptimeMillis()
                                    val buzz = (up - down).coerceIn(30, 1500)
                                    val p = if (fresh) listOf(0, buzz) else old + listOf((down - last).coerceAtLeast(30), buzz)
                                    last = up
                                    mine = p; sel = p; on = true
                                })
                            },
                        Alignment.Center,
                    ) {
                        Text(
                            "Tap the rhythm here\nHold longer for a longer buzz",
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        )
                    }
                }
                item {
                    val m = mine
                    if (m != null) Row(Modifier.padding(16.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                        FilledTonalButton({ pick(m) }) { Text("Feel it") }
                        TextButton({ mine = null; sel = r.current; last = 0 }) { Text("Start over") }
                    }
                }
            }
            UseBar("Use this vibration", on != r.on || sel != r.current) { nav.back(); r.onPick(if (on) sel else null, on) }
        }
    }
}
