package com.ab0x.notificationcentral

import android.media.RingtoneManager
import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Drives the real app on a real Android system, with a second app sending the notifications. */
@RunWith(AndroidJUnit4::class)
class EndToEndTest {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val c = ins.targetContext
    private val d = UiDevice.getInstance(ins)
    private val demo = "com.ab0x.demochat"

    private fun sh(cmd: String): String = ParcelFileDescriptor.AutoCloseInputStream(
        ins.uiAutomation.executeShellCommand(cmd),
    ).use { String(it.readBytes()) }

    private fun until(what: String, ms: Long = 20_000, ok: () -> Boolean) {
        val end = System.currentTimeMillis() + ms
        while (!ok()) {
            if (System.currentTimeMillis() > end) { shot("failed"); throw AssertionError("Timed out: $what") }
            Thread.sleep(200)
        }
    }

    private fun post(id: String, name: String, group: Boolean = false) =
        sh("am broadcast -n $demo/.Post --es id $id --es name $name --ez group $group")

    private fun shot(name: String) {
        d.waitForIdle(1500)
        Thread.sleep(700)
        sh("mkdir -p /sdcard/Download/shots")
        sh("screencap -p /sdcard/Download/shots/$name.png")
    }

    private fun tap(text: String) {
        val o = d.wait(Until.findObject(By.text(text)), 10_000)
        if (o == null) { shot("failed"); throw AssertionError("No \"$text\" on screen") }
        o.click()
        d.waitForIdle()
    }

    /** What Android itself says the newest notification of this chat will play. */
    private fun ringing(id: String): String {
        val l = NcListener.live!!
        val sbn = l.activeNotifications.first { it.packageName == demo && it.notification.shortcutId == id }
        val r = android.service.notification.NotificationListenerService.Ranking()
        assertTrue(l.currentRanking.getRanking(sbn.key, r))
        return r.channel.sound.toString()
    }

    @Test
    fun everything() {
        sh("pm grant $demo android.permission.POST_NOTIFICATIONS")
        d.wakeUp(); sh("wm dismiss-keyguard")
        post("lina", "Lina_Sample"); post("omar", "Omar_Example"); post("trip", "Weekend_Trip", true)

        // Setup screen, before anything is allowed
        c.startActivity(c.packageManager.getLaunchIntentForPackage(c.packageName)!!.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
        assertNotNull(d.wait(Until.findObject(By.text("Switch on access")), 15_000))
        shot("1-setup")
        sh("cmd notification allow_listener ${Access.component(c).flattenToString()}")
        until("listener connects") { NcListener.live != null }

        // Leaving and returning is what a person does after the settings page
        d.pressHome(); Thread.sleep(800)
        c.startActivity(c.packageManager.getLaunchIntentForPackage(c.packageName)!!.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
        assertFalse(Access.hasLink(c))
        tap("Choose a device")
        // Android's own device list; on the test phone that is its virtual Wi-Fi router
        val list = d.wait(Until.findObject(By.res("com.android.companiondevicemanager:id/device_list")), 20_000)
        until("a device is found", 40_000) { (list?.childCount ?: 0) > 0 }
        shot("1b-android-list")
        list!!.children[0].click()
        until("link is made") { Access.hasLink(c) }
        until("all apps are listed") { Repo.apps.value.containsKey(demo) && !Repo.loading.value }
        assertTrue("system apps are listed too", Repo.apps.value.size > 3)
        until("chats are listed") { Repo.people.value.keys.count { it.startsWith("$demo|") } == 3 }
        assertTrue(Repo.people.value["$demo|trip"]!!.group)
        assertEquals("Lina Sample", Repo.people.value["$demo|lina"]!!.name)
        shot("2-recent")

        // Give one contact a sound and a vibration through the screens
        val defaultSound = ringing("omar")
        until("the phone's own sounds are ready", 90_000) { Sounds.list(c, RingtoneManager.TYPE_NOTIFICATION).size > 5 }
        tap("Lina Sample"); assertNotNull(d.wait(Until.findObject(By.text("Vibration")), 10_000)); shot("3-contact")
        tap("Sound"); assertNotNull(d.wait(Until.findObject(By.text("Use this sound")), 10_000)); Thread.sleep(1500); shot("4-sounds")
        val tones = Sounds.list(c, RingtoneManager.TYPE_NOTIFICATION)
        println("NCTEST tones: ${tones.size}")
        val tone = tones[2]
        tap(tone.title); tap("Use this sound")
        until("the sound is saved") { Repo.rules.value["$demo|chat|lina"]?.wanted?.sound == tone.uri }
        tap("Vibration"); assertNotNull(d.wait(Until.findObject(By.text("Heartbeat")), 10_000)); shot("5-vibration"); tap("Heartbeat"); tap("Use this vibration")
        until("the vibration is saved") { Repo.rules.value["$demo|chat|lina"]?.wanted?.pattern?.size == 8 }
        shot("6-contact-done")

        // The next message really uses it, and the other contact does not
        post("lina", "Lina_Sample"); post("omar", "Omar_Example")
        until("Lina rings with the new sound") { ringing("lina") == tone.uri }
        assertEquals(defaultSound, ringing("omar"))
        assertNotEquals(defaultSound, tone.uri)
        assertTrue("Android's own records agree", sh("dumpsys notification --noredact").contains("lina"))

        d.pressBack(); tap("Chats"); shot("7-chats"); tap("Apps"); shot("8-apps")
        tap("Demo Chat"); shot("9-app"); d.pressBack(); tap("Phone"); shot("10-phone")

        runBlocking {
            // Whole app: the contact keeps its own sound
            val other = tones[4].uri
            Repo.set(Target.WholeApp(demo)) { it.copy(sound = other) }.getOrThrow()
            assertEquals(other, Repo.current(Target.Channel(demo, "msg"))!!.alert().sound)
            assertEquals(other, Repo.current(Target.Channel(demo, "grp"))!!.alert().sound)
            assertEquals(tone.uri, Repo.current(Target.Chat(demo, "lina"))!!.alert().sound)
            assertEquals("silent stays silent", Level.SILENT, Repo.current(Target.Channel(demo, "backup"))!!.alert().level)

            // The user's own file
            val f = File(c.cacheDir, "tone.wav").apply { writeBytes(wav()) }
            val added = Sounds.import(c, android.net.Uri.fromFile(f), "My tone.wav")
            Repo.set(Target.Chat(demo, "trip")) { it.copy(sound = added.uri) }.getOrThrow()
            assertEquals(added.uri, Repo.current(Target.Chat(demo, "trip"))!!.alert().sound)
            assertEquals("My tone", Sounds.mine(c).single().title)

            // Off, then back to the original
            Repo.set(Target.Channel(demo, "grp")) { it.copy(importance = Level.OFF.importance) }.getOrThrow()
            assertEquals(Level.OFF, Repo.current(Target.Channel(demo, "grp"))!!.alert().level)
            Repo.undo(Target.Channel(demo, "grp")).getOrThrow()
            assertEquals(Level.SOUND, Repo.current(Target.Channel(demo, "grp"))!!.alert().level)
            assertEquals(defaultSound, Repo.current(Target.Channel(demo, "grp"))!!.alert().sound)
            Repo.undo(Target.Chat(demo, "lina")).getOrThrow()
            assertNull(Repo.ruleFor(Target.Chat(demo, "lina")))
        }
        println("NCTEST passed on API ${android.os.Build.VERSION.SDK_INT}, ${Repo.apps.value.size} apps")
    }

    private fun wav(): ByteArray {
        val n = 8000
        val b = java.nio.ByteBuffer.allocate(44 + n).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()).putInt(36 + n).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1)
            .putInt(8000).putInt(8000).putShort(1).putShort(8).put("data".toByteArray()).putInt(n)
        repeat(n) { b.put((128 + 60 * kotlin.math.sin(it * 0.5)).toInt().toByte()) }
        return b.array()
    }
}
