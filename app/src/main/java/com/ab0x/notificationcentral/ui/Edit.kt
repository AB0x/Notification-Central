package com.ab0x.notificationcentral.ui

import android.app.Notification
import android.service.notification.NotificationListenerService.Ranking
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ab0x.notificationcentral.Access
import com.ab0x.notificationcentral.Alert
import com.ab0x.notificationcentral.Level
import com.ab0x.notificationcentral.R
import com.ab0x.notificationcentral.Repo
import com.ab0x.notificationcentral.Repo.wholeAppChannels
import com.ab0x.notificationcentral.Sounds
import com.ab0x.notificationcentral.Target
import com.ab0x.notificationcentral.Vibes
import com.ab0x.notificationcentral.alert
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Page(title: String, back: (() -> Unit)?, content: @Composable (PaddingValues) -> Unit) = Scaffold(
    topBar = {
        TopAppBar(
            title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            navigationIcon = { if (back != null) IconBtn(R.drawable.i_back, "Back", back) },
        )
    },
    content = content,
)

@Composable
fun OptionRow(icon: Int, title: String, value: String, onPlay: (() -> Unit)? = null, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 72.dp).padding(start = 20.dp, end = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Glyph(icon, tint = MaterialTheme.colorScheme.primary)
    Spacer(Modifier.width(18.dp))
    Column(Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (onPlay != null) IconBtn(R.drawable.i_play, "Try $title", onPlay)
    Glyph(R.drawable.i_next, null, Modifier.padding(end = 12.dp))
}

@Composable
private fun Toggle(title: String, hint: String, on: Boolean, set: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().clickable { set(!on) }.padding(horizontal = 20.dp, vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(hint, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Spacer(Modifier.width(12.dp))
    Switch(on, set)
}

/** All notifications of one app: change everything at once, one chat, or one category. */
@Composable
fun AppScreen(pkg: String, nav: Nav) {
    val c = LocalContext.current
    val apps by Repo.apps.collectAsStateWithLifecycle()
    val rules by Repo.rules.collectAsStateWithLifecycle()
    val people by Repo.people.collectAsStateWithLifecycle()
    val app = apps[pkg]
    val scope = rememberCoroutineScope()
    var failed by remember { mutableStateOf<String?>(null) }
    fun save(edit: (Alert) -> Alert) {
        scope.launch { Repo.set(Target.WholeApp(pkg), edit).onFailure { failed = it.message ?: "Could not save" } }
    }
    Page(app?.label ?: pkg, nav::back) { pad ->
        if (app == null) {
            Column(Modifier.padding(pad)) { Empty("Nothing to show", "This app has no notifications right now.") }
            return@Page
        }
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
            if (app.blocked) item {
                Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                    Text("Android is blocking all notifications from this app, so nothing below will ring.")
                    TextButton({ c.open(Access.systemPage(pkg, null, null)) }) { Text("Allow them") }
                }
            }
            val loud = app.wholeAppChannels()
            item { Header("Whole app") }
            item {
                val sounds = loud.map { it.alert().sound }.distinct()
                val vibes = loud.map { Vibes.name(it.alert()) }.distinct()
                if (loud.isEmpty()) Text(
                    "No category of this app makes a sound now. Open one below to give it a sound.",
                    Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                ) else Column {
                    val same = if (sounds.size == 1) soundTitle(sounds[0]) else "Different sounds"
                    OptionRow(R.drawable.i_sound, "Sound for everything", same) {
                        nav.go(Route.PickSound(sounds.singleOrNull(), app.label) { s -> if (s != null) save { it.copy(sound = s) } })
                    }
                    OptionRow(R.drawable.i_vibrate, "Vibration for everything", vibes.singleOrNull() ?: "Different patterns") {
                        nav.go(Route.PickVibe(loud[0].alert().pattern, loud[0].alert().vibrate) { p, on -> save { it.copy(pattern = p, vibrate = on) } })
                    }
                    Text(
                        "Applies to the ${loud.size} ${if (loud.size == 1) "category" else "categories"} that ring now. Contacts with their own sound keep it.",
                        Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            val chats = people.values.filter { it.pkg == pkg }.sortedByDescending { it.lastSeen }
            if (chats.isNotEmpty()) item { Header("Contacts and groups") }
            items(chats, key = { it.key }) { p ->
                val t = Target.Chat(pkg, p.convId)
                SourceRow(
                    p.name, if (p.group) "Group" else "Contact", Repo.current(t, apps)?.alert(),
                    Repo.ruleFor(t, rules) != null, ago(p.lastSeen), { PersonIcon(p) },
                ) { nav.go(Route.Edit(t)) }
            }
            app.categories.groupBy { it.group }.toList()
                .sortedBy { (g, _) -> app.groups[g].orEmpty() }
                .forEach { (g, list) ->
                    item { Header(app.groups[g]?.ifBlank { null } ?: "Categories") }
                    items(list.sortedBy { it.name.toString().lowercase() }, key = { "ch|${it.id}" }) { ch ->
                        val t = Target.Channel(pkg, ch.id)
                        SourceRow(
                            ch.name.toString(), ch.description.orEmpty(), ch.alert(), Repo.ruleFor(t, rules) != null, null,
                            { Glyph(alertGlyph(ch.alert())!!, null, Modifier.padding(8.dp).size(24.dp)) },
                        ) { nav.go(Route.Edit(t)) }
                    }
                }
        }
    }
    failed?.let { Failed(it, pkg, null, null) { failed = null } }
}

@Composable
private fun Failed(why: String, pkg: String, channel: String?, conv: String?, close: () -> Unit) {
    val c = LocalContext.current
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Not changed") },
        text = { Text("$why\n\nYou can still set it on Android's own page for this source.") },
        confirmButton = { TextButton({ close(); c.open(Access.systemPage(pkg, channel, conv)) }) { Text("Open Android's page") } },
        dismissButton = { TextButton(close) { Text("Close") } },
    )
}

/** Every setting of one source. Each tap is saved straight into Android. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditScreen(t: Target, nav: Nav) {
    val c = LocalContext.current
    val apps by Repo.apps.collectAsStateWithLifecycle()
    val rules by Repo.rules.collectAsStateWithLifecycle()
    val people by Repo.people.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var failed by remember { mutableStateOf<String?>(null) }

    val app = apps[t.pkg]
    val ch = Repo.current(t, apps)
    val person = (t as? Target.Chat)?.let { people["${t.pkg}|${t.convId}"] ?: Repo.person(it) }
    val rule = Repo.ruleFor(t, rules)
    val conv = (t as? Target.Chat)?.convId
    val baseId = ch?.parentChannelId ?: ch?.id

    fun save(edit: (Alert) -> Alert) {
        scope.launch { Repo.set(t, edit).onFailure { failed = it.message ?: "Could not save" } }
    }

    Page(person?.name ?: ch?.name?.toString() ?: "Notification", nav::back) { pad ->
        if (app == null || ch == null) {
            Column(Modifier.padding(pad)) {
                Empty("Can't change this yet", "Full control is off, or this source is gone from the phone.")
                TextButton({ nav.go(Route.Setup) }, Modifier.fillMaxWidth()) { Text("Open setup") }
            }
            return@Page
        }
        val a = ch.alert()
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState())) {
            Row(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (person != null) PersonIcon(person) else AppIcon(t.pkg)
                Spacer(Modifier.width(14.dp))
                Column {
                    Text(
                        app.label + when { person == null -> " · Category"; person.group -> " · Group"; else -> " · Contact" },
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        when {
                            rule != null -> "Changed by you"
                            conv != null && ch.conversationId == null -> "Follows \"${ch.name}\" in ${app.label}"
                            else -> "Original settings"
                        },
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                Level.entries.forEachIndexed { i, l ->
                    SegmentedButton(
                        selected = a.level == l, onClick = { save { it.copy(importance = l.importance) } },
                        shape = SegmentedButtonDefaults.itemShape(i, Level.entries.size), icon = {},
                    ) { Text(l.label, maxLines = 1) }
                }
            }
            Text(
                a.level.hint, Modifier.padding(horizontal = 20.dp),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.padding(4.dp))

            // Choosing a sound or a vibration for something silent also makes it ring.
            fun Alert.awake() = if (level == Level.OFF || level == Level.SILENT) copy(importance = Level.SOUND.importance) else this
            val quiet = a.level == Level.OFF || a.level == Level.SILENT
            OptionRow(
                R.drawable.i_sound, "Sound", if (quiet) "Muted while ${a.level.label.lowercase()}" else soundTitle(a.sound),
                if (a.audible) ({ Sounds.play(c, a.sound) }) else null,
            ) {
                nav.go(Route.PickSound(a.sound, person?.name ?: ch.name.toString()) { s ->
                    save { if (s == null) it.copy(sound = null) else it.copy(sound = s).awake() }
                })
            }
            OptionRow(
                R.drawable.i_vibrate, "Vibration", if (quiet) "Muted while ${a.level.label.lowercase()}" else Vibes.name(a),
                if (a.vibrates) ({ Vibes.play(c, a.pattern) }) else null,
            ) {
                nav.go(Route.PickVibe(a.pattern, a.vibrate) { p, on ->
                    save { it.copy(pattern = p, vibrate = on).let { n -> if (on) n.awake() else n } }
                })
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Toggle("Ring in Do Not Disturb", "Gets through when the phone is on Do Not Disturb", a.bypassDnd) { v -> save { it.copy(bypassDnd = v) } }
            Toggle("Dot on the app icon", "Shows that something is waiting", a.badge) { v -> save { it.copy(badge = v) } }
            Toggle(
                "Hide on the lock screen", "Nothing from this source shows until you unlock",
                a.lockscreen == Notification.VISIBILITY_SECRET,
            ) { v -> save { it.copy(lockscreen = if (v) Notification.VISIBILITY_SECRET else Ranking.VISIBILITY_NO_OVERRIDE) } }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))

            Row(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
                if (rule != null) OutlinedButton({
                    scope.launch { Repo.undo(t).onFailure { failed = it.message ?: "Could not undo" } }
                }) { Text("Put back original") }
                TextButton({ c.open(Access.systemPage(t.pkg, baseId, conv)) }) { Text("Android's page") }
            }
            SelectionContainer {
                Text(
                    buildString {
                        append("Source\nApp: ${t.pkg}\nCategory: ${app.channel(baseId!!)?.name ?: ch.name} ($baseId)")
                        if (conv != null) append("\nChat ID: $conv")
                    },
                    Modifier.padding(20.dp), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
    failed?.let { Failed(it, t.pkg, baseId, conv) { failed = null } }
}

