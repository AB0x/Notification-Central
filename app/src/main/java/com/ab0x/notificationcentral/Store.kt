package com.ab0x.notificationcentral

import android.content.Context
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Three small JSON files in the app's private storage. Only [Repo]'s single thread calls this. */
class Store(c: Context) {
    private val dir = c.filesDir
    val avatars = File(dir, "avatars").apply { mkdirs() }

    private fun <T> read(name: String, map: (JSONObject) -> T): List<T> = try {
        val a = JSONArray(String(AtomicFile(File(dir, name)).readFully()))
        List(a.length()) { a.getJSONObject(it) }.mapNotNull { runCatching { map(it) }.getOrNull() }
    } catch (_: Exception) {
        emptyList()
    }

    private fun write(name: String, items: List<JSONObject>) {
        val f = AtomicFile(File(dir, name))
        val out = f.startWrite()
        try {
            out.write(JSONArray(items).toString().toByteArray())
            f.finishWrite(out)
        } catch (e: Exception) {
            f.failWrite(out)
        }
    }

    fun people() = read("people.json", Person::from)
    fun events() = read("events.json", Event::from)
    fun rules() = read("rules.json", Rule::from)
    fun savePeople(l: Collection<Person>) = write("people.json", l.map { it.json() })
    fun saveEvents(l: Collection<Event>) = write("events.json", l.map { it.json() })
    fun saveRules(l: Collection<Rule>) = write("rules.json", l.map { it.json() })
}
