package com.ab0x.notificationcentral

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Build
import android.os.Process
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.Executors

/** Thrown when only Android's own settings page can make the change. */
class NeedsSystemPage(message: String) : Exception(message)

data class Failure(val why: String, val pkg: String, val channelId: String?, val convId: String?)

/** Everything the app knows. All work runs on one thread, so there is nothing to lock. */
object Repo {
    private val worker = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + worker)
    private lateinit var ctx: Context
    private lateinit var store: Store

    val connected = MutableStateFlow(false)
    val linked = MutableStateFlow(false)
    val loading = MutableStateFlow(false)
    val apps = MutableStateFlow<Map<String, AppSource>>(emptyMap())
    val people = MutableStateFlow<Map<String, Person>>(emptyMap())
    val events = MutableStateFlow<List<Event>>(emptyList())
    val rules = MutableStateFlow<Map<String, Rule>>(emptyMap())
    val silentApps = MutableStateFlow(0)
    val failure = MutableStateFlow<Failure?>(null)

    private val me = Process.myUserHandle()

    fun init(c: Context) {
        ctx = c.applicationContext
        store = Store(ctx)
        scope.launch {
            people.value = store.people().associateBy { it.key }
            events.value = store.events()
            rules.value = store.rules().associateBy { it.key }
        }
    }

    fun onConnected() {
        connected.value = true
        scope.launch {
            val l = NcListener.live ?: return@launch
            runCatching {
                val map = l.currentRanking
                l.activeNotifications.orEmpty().sortedBy { it.postTime }.forEach { sbn ->
                    val r = NotificationListenerService.Ranking()
                    if (sbn.user == me && map.getRanking(sbn.key, r)) record(sbn, r)
                }
            }
            loadAll()
        }
    }

    fun refresh() {
        scope.launch { loadAll() }
    }

    private fun loadAll() {
        linked.value = Access.hasLink(ctx)
        if (NcListener.live == null || !linked.value) return
        loading.value = true
        try {
            val out = HashMap<String, AppSource>()
            var none = 0
            for (info in ctx.packageManager.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(0))) {
                val a = read(info) ?: continue
                if (a.channels.isEmpty()) none++ else out[a.pkg] = a
            }
            apps.value = out
            silentApps.value = none
            adoptOutsideChanges()
        } finally {
            loading.value = false
        }
    }

    private fun read(info: ApplicationInfo): AppSource? {
        val l = NcListener.live ?: return null
        val pm = ctx.packageManager
        val pkg = info.packageName
        val channels = try {
            l.getNotificationChannels(pkg, me).orEmpty()
        } catch (_: Exception) {
            return null
        }
        val groups = if (channels.any { it.group != null }) {
            runCatching { l.getNotificationChannelGroups(pkg, me).orEmpty() }.getOrDefault(emptyList())
                .associate { it.id to (it.name?.toString() ?: "") }
        } else emptyMap()
        val blocked = info.targetSdkVersion >= 33 &&
            pm.checkPermission(Manifest.permission.POST_NOTIFICATIONS, pkg) != PackageManager.PERMISSION_GRANTED
        return AppSource(
            pkg, pm.getApplicationLabel(info).toString(),
            info.flags and ApplicationInfo.FLAG_SYSTEM != 0, blocked, channels, groups,
        )
    }

    private fun reload(pkg: String): AppSource? {
        val a = try {
            read(ctx.packageManager.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0)))
        } catch (_: PackageManager.NameNotFoundException) {
            null
        } ?: return null
        apps.value = if (a.channels.isEmpty()) apps.value - pkg else apps.value + (pkg to a)
        return a
    }

    /** If a setting was changed in Android's own settings, that is what the user wants now. */
    private fun adoptOutsideChanges() {
        val next = rules.value.mapValues { (_, r) ->
            val now = apps.value[r.pkg]?.channel(r.channelId)?.alert()
            if (now == null || now == r.wanted) r else r.copy(wanted = now)
        }
        if (next != rules.value) {
            rules.value = next
            store.saveRules(next.values)
        }
    }

    // ---- what arrives ----

    fun onPosted(sbn: StatusBarNotification, r: NotificationListenerService.Ranking) {
        scope.launch {
            val p = record(sbn, r) ?: return@launch
            // The app was reinstalled, or moved this chat to another category: carry the choice over.
            val rule = rules.value["${p.pkg}|chat|${p.convId}"]
            val app = apps.value[p.pkg]
            if (rule != null && app != null && app.conversation(p.convId, p.parentId) == null) {
                runCatching { change(Target.Chat(p.pkg, p.convId)) { rule.wanted } }
            }
        }
    }

    private fun record(sbn: StatusBarNotification, r: NotificationListenerService.Ranking): Person? {
        val n = sbn.notification
        if (sbn.packageName == ctx.packageName || n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return null
        val channel = r.channel ?: return null
        val x = n.extras
        val title = (x.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)
            ?: x.getCharSequence(Notification.EXTRA_TITLE))?.toString().orEmpty()
        val chatStyle = x.getString(Notification.EXTRA_TEMPLATE) == Notification.MessagingStyle::class.java.name
        val convId = n.shortcutId?.takeIf { it.isNotEmpty() && (r.isConversation || chatStyle) }

        var person: Person? = null
        if (convId != null) {
            val old = people.value["${sbn.packageName}|$convId"]
            val name = r.conversationShortcutInfo?.shortLabel?.toString()?.takeIf { it.isNotBlank() }
                ?: title.ifBlank { old?.name ?: "Chat" }
            person = Person(
                sbn.packageName, convId, channel.parentChannelId ?: channel.id, name,
                x.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION), sbn.postTime,
            )
            people.value += person.key to person
            saveAvatar(person, n)
        }

        val prev = events.value.firstOrNull { it.key == sbn.key }
        if (prev != null && prev.time == sbn.postTime) return person
        val e = Event(
            sbn.key, sbn.packageName, channel.parentChannelId ?: channel.id, channel.name?.toString().orEmpty(), convId,
            person?.name ?: title, sbn.postTime, (prev?.count ?: 0) + 1,
        )
        events.value = (listOf(e) + events.value.filter { it.key != sbn.key }).take(500)
        saveSoon()
        return person
    }

    fun avatar(p: Person) = File(store.avatars, Integer.toHexString(p.key.hashCode()) + ".png")

    private fun saveAvatar(p: Person, n: Notification) {
        val f = avatar(p)
        if (System.currentTimeMillis() - f.lastModified() < 7 * 86_400_000L) return
        runCatching {
            val d = n.getLargeIcon()?.loadDrawable(ctx) ?: return
            val b = Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888)
            d.setBounds(0, 0, 120, 120)
            d.draw(Canvas(b))
            f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    private var saving: Job? = null
    private fun saveSoon() {
        if (saving?.isActive == true) return
        saving = scope.launch {
            delay(2000)
            store.savePeople(people.value.values)
            store.saveEvents(events.value)
        }
    }

    fun clearHistory() {
        scope.launch {
            events.value = emptyList()
            store.saveEvents(emptyList())
        }
    }

    fun onChannelModified(pkg: String, channel: NotificationChannel, type: Int) {
        scope.launch {
            if (apps.value.isEmpty()) return@launch
            reload(pkg)
            val rule = rules.value["$pkg|${channel.id}"]
            if (type == NotificationListenerService.NOTIFICATION_CHANNEL_OR_GROUP_ADDED && rule != null) {
                // The app was reinstalled or rebuilt its categories: put the user's choice back.
                runCatching { change(Target.Channel(pkg, channel.id)) { rule.wanted } }
            } else if (type == NotificationListenerService.NOTIFICATION_CHANNEL_OR_GROUP_UPDATED) {
                adoptOutsideChanges()
            }
        }
    }

    // ---- changing things ----

    fun person(t: Target.Chat): Person? = people.value["${t.pkg}|${t.convId}"]
        ?: apps.value[t.pkg]?.channels?.firstOrNull { it.conversationId == t.convId }
            ?.let { Person(t.pkg, t.convId, it.parentChannelId!!, it.name.toString(), false, 0) }

    /** The channel that decides how this target alerts right now. */
    fun current(t: Target, all: Map<String, AppSource> = apps.value): NotificationChannel? {
        val app = all[t.pkg] ?: return null
        return when (t) {
            is Target.Channel -> app.channel(t.id)
            is Target.Chat -> person(t)?.let { app.conversation(it.convId, it.parentId) ?: app.channel(it.parentId) }
            is Target.WholeApp -> null
        }
    }

    fun ruleFor(t: Target, all: Map<String, Rule> = rules.value): Rule? = when (t) {
        is Target.Channel -> all["${t.pkg}|${t.id}"]
        is Target.Chat -> all["${t.pkg}|chat|${t.convId}"]
        is Target.WholeApp -> null
    }

    suspend fun set(t: Target, edit: (Alert) -> Alert): Result<Unit> = withContext(worker) {
        runCatching {
            if (t is Target.WholeApp) {
                val app = apps.value[t.pkg] ?: error("This app is no longer installed")
                app.wholeAppChannels().forEach { change(Target.Channel(t.pkg, it.id), edit) }
            } else change(t, edit)
        }
    }

    /** Saves in the background. Runs to the end even if the screen that asked for it has closed. */
    fun save(t: Target, edit: (Alert) -> Alert) {
        scope.launch { set(t, edit).onFailure { report(t, it) } }
    }

    fun putBack(t: Target) {
        scope.launch { undo(t).onFailure { report(t, it) } }
    }

    private fun report(t: Target, e: Throwable) {
        val ch = current(t)
        val why = if (e is SecurityException) "Android refused this change." else e.message ?: "Could not save"
        failure.value = Failure(why, t.pkg, ch?.parentChannelId ?: ch?.id, (t as? Target.Chat)?.convId)
    }

    /** Categories that ring now. Silent ones and incoming calls are left as they are. */
    fun AppSource.wholeAppChannels() = categories.filter { it.alert().audible && !it.isCall }

    private fun change(t: Target, edit: (Alert) -> Alert) {
        val l = NcListener.live ?: error("Notification access is not connected. Open Setup and switch it on.")
        val app = reload(t.pkg) ?: error("Full control is off. Open Setup and switch it on.")
        val inherited = current(t) ?: error("This source no longer exists in ${app.label}")
        val before = inherited.alert()
        val wanted = edit(before)
        val rule = ruleFor(t)

        val target: NotificationChannel
        if (t is Target.Chat && inherited.conversationId == null) {
            if (wanted == before) return
            if (Build.VERSION.SDK_INT < 36) {
                throw NeedsSystemPage("On this Android version a chat's first change has to be made on Android's own page.")
            }
            target = l.createConversationNotificationChannelForPackage(t.pkg, me, inherited.id, t.convId)
                ?: throw NeedsSystemPage("Android did not create separate settings for this chat.")
            person(t)?.let { target.name = it.name }
        } else target = inherited

        target.write(wanted)
        l.updateNotificationChannel(t.pkg, me, target)
        val saved = reload(t.pkg)?.channel(target.id)?.alert()
        if (saved == null || saved.sound != wanted.sound || saved.importance != wanted.importance) {
            throw NeedsSystemPage("${app.label} does not allow this change.")
        }
        val next = Rule(t.pkg, target.id, target.conversationId, target.parentChannelId, rule?.original ?: before, saved)
        rules.value += next.key to next
        store.saveRules(rules.value.values)
    }

    suspend fun undo(t: Target): Result<Unit> = withContext(worker) {
        runCatching {
            val r = ruleFor(t) ?: return@runCatching
            change(t) { r.original }
            rules.value -= r.key
            store.saveRules(rules.value.values)
        }
    }

    /** Test hook: waits until everything queued so far is done. */
    suspend fun settle() = withContext(worker) { }
}
