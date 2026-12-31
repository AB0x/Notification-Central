package com.ab0x.notificationcentral.ui

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ab0x.notificationcentral.Access
import com.ab0x.notificationcentral.Person
import com.ab0x.notificationcentral.R
import com.ab0x.notificationcentral.Repo
import com.ab0x.notificationcentral.Target
import com.ab0x.notificationcentral.alert

sealed interface Route {
    data object Home : Route
    data object Setup : Route
    data class App(val pkg: String) : Route
    data class Edit(val target: Target) : Route
    data class PickSound(val current: String?, val title: String, val phone: Boolean = false, val onPick: (String?) -> Unit) : Route
    data class PickVibe(val current: List<Long>?, val on: Boolean, val onPick: (List<Long>?, Boolean) -> Unit) : Route
}

class Nav {
    val stack = mutableStateListOf<Route>(Route.Home)
    fun go(r: Route) { stack.add(r) }
    fun back() { if (stack.size > 1) stack.removeAt(stack.lastIndex) }
}

@Composable
fun Root() {
    val c = LocalContext.current
    val nav = remember { Nav() }
    var ready by remember { mutableStateOf(Access.hasListener(c) && Access.hasLink(c)) }
    var skipped by rememberSaveable { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        ready = Access.hasListener(c) && Access.hasLink(c)
        onPauseOrDispose { }
    }
    val holder = rememberSaveableStateHolder()

    if (!ready && !skipped) {
        SetupScreen(onDone = { ready = true }, onSkip = { skipped = true }, onBack = null)
        return
    }
    BackHandler(nav.stack.size > 1) { nav.back() }
    val top = nav.stack.last()
    holder.SaveableStateProvider("${nav.stack.size}") {
        when (top) {
            Route.Home -> Home(nav)
            Route.Setup -> SetupScreen(onDone = { ready = true }, onSkip = null, onBack = nav::back)
            is Route.App -> AppScreen(top.pkg, nav)
            is Route.Edit -> EditScreen(top.target, nav)
            is Route.PickSound -> SoundScreen(top, nav)
            is Route.PickVibe -> VibeScreen(top, nav)
        }
    }
    FailureDialog()
    LaunchedEffect(nav.stack.size) { com.ab0x.notificationcentral.Sounds.stop() }
}

private enum class Tab(val label: String, @param:DrawableRes val icon: Int) {
    RECENT("Recent", R.drawable.i_recent),
    CHATS("Chats", R.drawable.i_person),
    APPS("Apps", R.drawable.i_apps),
    PHONE("Phone", R.drawable.i_phone),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Home(nav: Nav) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var q by rememberSaveable { mutableStateOf("") }
    val loading by Repo.loading.collectAsStateWithLifecycle()
    val holder = rememberSaveableStateHolder()
    Scaffold(
        topBar = {
            Column {
                TopAppBar(title = { Text("Notification Central") })
                if (tab != 3) SearchBox(q, { q = it }, "Search contacts, groups and apps")
            }
        },
        bottomBar = {
            NavigationBar {
                Tab.entries.forEach { t ->
                    NavigationBarItem(
                        selected = tab == t.ordinal, onClick = { tab = t.ordinal },
                        icon = { Glyph(t.icon, tint = androidx.compose.material3.LocalContentColor.current) },
                        label = { Text(t.label) },
                    )
                }
            }
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            holder.SaveableStateProvider(tab) {
                when (Tab.entries[tab]) {
                    Tab.RECENT -> if (q.isBlank()) Recent(nav) else SearchAll(q, nav)
                    Tab.CHATS -> Chats(q, nav)
                    Tab.APPS -> Apps(q, nav)
                    Tab.PHONE -> PhoneTab(nav)
                }
            }
        }
    }
}

@Composable
fun SearchBox(q: String, set: (String) -> Unit, hint: String) = TextField(
    q, set, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
    placeholder = { Text(hint) }, singleLine = true, shape = CircleShape,
    leadingIcon = { Glyph(R.drawable.i_search) },
    trailingIcon = { if (q.isNotEmpty()) IconBtn(R.drawable.i_close, "Clear search") { set("") } },
    colors = TextFieldDefaults.colors(
        focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
    ),
)

@Composable
private fun <T> Chips(all: List<T>, selected: T, label: (T) -> String, pick: (T) -> Unit) = Row(
    Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp),
) { all.forEach { FilterChip(it == selected, { pick(it) }, { Text(label(it)) }) } }

@Composable
private fun Recent(nav: Nav) {
    val events by Repo.events.collectAsStateWithLifecycle()
    val apps by Repo.apps.collectAsStateWithLifecycle()
    val rules by Repo.rules.collectAsStateWithLifecycle()
    val people by Repo.people.collectAsStateWithLifecycle()
    LazyColumn(Modifier.fillMaxSize()) {
        if (events.isEmpty()) item {
            Empty("Nothing has arrived yet", "Every new notification is listed here with where it came from. Tap one to choose its sound.")
        }
        items(events, key = { it.key }) { e ->
            val t = if (e.convId != null) Target.Chat(e.pkg, e.convId) else Target.Channel(e.pkg, e.channelId)
            val label = apps[e.pkg]?.label ?: e.pkg
            val p = people["${e.pkg}|${e.convId}"]
            val from = when {
                p == null -> "$label · ${e.channelName}"
                p.group -> "$label · Group"
                else -> "$label · Contact"
            }
            SourceRow(
                e.title.ifBlank { label }, from, Repo.current(t, apps)?.alert(), Repo.ruleFor(t, rules) != null,
                ago(e.time) + if (e.count > 1) "\n×${e.count}" else "",
                { if (p != null) PersonIcon(p) else AppIcon(e.pkg) },
            ) { nav.go(Route.Edit(t)) }
        }
        if (events.isNotEmpty()) item {
            TextButton({ Repo.clearHistory() }, Modifier.padding(horizontal = 8.dp)) { Text("Clear this list") }
        }
    }
}

private enum class ChatFilter(val label: String) { ALL("All"), CONTACTS("Contacts"), GROUPS("Groups"), CHANGED("Changed") }

@Composable
private fun allChats(): List<Person> {
    val seen by Repo.people.collectAsStateWithLifecycle()
    val apps by Repo.apps.collectAsStateWithLifecycle()
    return remember(seen, apps) {
        // Chats that already had their own settings before this app was installed.
        val known = apps.values.flatMap { a ->
            a.channels.filter { it.conversationId != null && seen["${a.pkg}|${it.conversationId}"] == null }
                .map { Person(a.pkg, it.conversationId!!, it.parentChannelId!!, it.name.toString(), false, 0) }
        }.distinctBy { it.key }
        (seen.values + known).sortedByDescending { it.lastSeen }
    }
}

@Composable
private fun ChatRow(p: Person, nav: Nav) {
    val apps by Repo.apps.collectAsStateWithLifecycle()
    val rules by Repo.rules.collectAsStateWithLifecycle()
    val t = Target.Chat(p.pkg, p.convId)
    SourceRow(
        p.name, (apps[p.pkg]?.label ?: p.pkg) + if (p.group) " · Group" else " · Contact",
        Repo.current(t, apps)?.alert(), Repo.ruleFor(t, rules) != null, ago(p.lastSeen), { PersonIcon(p) },
    ) { nav.go(Route.Edit(t)) }
}

@Composable
private fun Chats(q: String, nav: Nav) {
    val chats = allChats()
    val apps by Repo.apps.collectAsStateWithLifecycle()
    val rules by Repo.rules.collectAsStateWithLifecycle()
    var f by rememberSaveable { mutableStateOf(ChatFilter.ALL) }
    val shown = chats.filter { p ->
        (q.isBlank() || p.name.contains(q, true) || apps[p.pkg]?.label?.contains(q, true) == true) && when (f) {
            ChatFilter.ALL -> true
            ChatFilter.CONTACTS -> !p.group
            ChatFilter.GROUPS -> p.group
            ChatFilter.CHANGED -> rules["${p.pkg}|chat|${p.convId}"] != null
        }
    }
    Column {
        Chips(ChatFilter.entries, f, { it.label }) { f = it }
        LazyColumn(Modifier.fillMaxSize().imePadding(), contentPadding = PaddingValues(bottom = 24.dp)) {
            if (shown.isEmpty()) item {
                if (chats.isEmpty()) Empty(
                    "No chats yet",
                    "A contact or group appears here the first time it sends you a message after you install this app. That goes for WhatsApp, SMS, Telegram and other chat apps.",
                ) else Empty("No match", "Someone missing? They appear after their next message.")
            }
            items(shown, key = { it.key }) { ChatRow(it, nav) }
        }
    }
}

private enum class AppFilter(val label: String) { ALL("All"), RINGS("Makes sound"), CHANGED("Changed"), MINE("Installed by me"), SYSTEM("System") }

@Composable
private fun Apps(q: String, nav: Nav) {
    val apps by Repo.apps.collectAsStateWithLifecycle()
    val rules by Repo.rules.collectAsStateWithLifecycle()
    val none by Repo.silentApps.collectAsStateWithLifecycle()
    val linked by Repo.linked.collectAsStateWithLifecycle()
    var f by rememberSaveable { mutableStateOf(AppFilter.ALL) }
    val changed = remember(rules) { rules.values.map { it.pkg }.toSet() }
    val shown = remember(apps, q, f, changed) {
        apps.values.filter { a ->
            (q.isBlank() || a.label.contains(q, true) || a.pkg.contains(q, true) ||
                a.categories.any { it.name.toString().contains(q, true) }) && when (f) {
                AppFilter.ALL -> true
                AppFilter.RINGS -> !a.blocked && a.channels.any { it.alert().audible }
                AppFilter.CHANGED -> a.pkg in changed
                AppFilter.MINE -> !a.system
                AppFilter.SYSTEM -> a.system
            }
        }.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })
    }
    Column {
        Chips(AppFilter.entries, f, { it.label }) { f = it }
        LazyColumn(Modifier.fillMaxSize().imePadding(), contentPadding = PaddingValues(bottom = 24.dp)) {
            if (!linked) item {
                Empty("Full control is off", "Switch it on to list the notifications of every app on the phone.")
                TextButton({ nav.go(Route.Setup) }, Modifier.fillMaxWidth()) { Text("Open setup") }
            }
            items(shown, key = { it.pkg }) { a ->
                val n = a.categories.size
                val loud = a.categories.count { it.alert().audible }
                SourceRow(
                    a.label,
                    if (a.blocked) "All notifications are off in Android"
                    else "$n ${if (n == 1) "category" else "categories"}, $loud ${if (loud == 1) "makes" else "make"} sound",
                    null, a.pkg in changed, null, { AppIcon(a.pkg) },
                ) { nav.go(Route.App(a.pkg)) }
            }
            if (linked && q.isBlank() && f == AppFilter.ALL && apps.isNotEmpty()) item {
                Text(
                    "$none other installed apps have never set up a notification. They appear here once they do.",
                    Modifier.padding(16.dp), style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                )
            } else if (linked && shown.isEmpty()) item { Empty("No match", "Try another word or filter.") }
        }
    }
}

@Composable
private fun SearchAll(q: String, nav: Nav) {
    val apps by Repo.apps.collectAsStateWithLifecycle()
    val rules by Repo.rules.collectAsStateWithLifecycle()
    val chats = allChats().filter { it.name.contains(q, true) }
    val hits = apps.values.filter { it.label.contains(q, true) }.sortedBy { it.label.lowercase() }
    val cats = apps.values.flatMap { a -> a.categories.filter { it.name.toString().contains(q, true) }.map { a to it } }
    LazyColumn(Modifier.fillMaxSize().imePadding(), contentPadding = PaddingValues(bottom = 24.dp)) {
        if (chats.isNotEmpty()) item { Header("Contacts and groups") }
        items(chats, key = { it.key }) { ChatRow(it, nav) }
        if (hits.isNotEmpty()) item { Header("Apps") }
        items(hits, key = { "a" + it.pkg }) { a ->
            SourceRow(a.label, "Whole app", null, false, null, { AppIcon(a.pkg) }) { nav.go(Route.App(a.pkg)) }
        }
        if (cats.isNotEmpty()) item { Header("Notification categories") }
        items(cats, key = { (a, ch) -> "c${a.pkg}|${ch.id}" }) { (a, ch) ->
            val t = Target.Channel(a.pkg, ch.id)
            SourceRow(ch.name.toString(), a.label, ch.alert(), Repo.ruleFor(t, rules) != null, null, { AppIcon(a.pkg) }) {
                nav.go(Route.Edit(t))
            }
        }
        if (chats.isEmpty() && hits.isEmpty() && cats.isEmpty()) item {
            Empty("No match", "A contact or group appears after its next message.")
        }
    }
}
