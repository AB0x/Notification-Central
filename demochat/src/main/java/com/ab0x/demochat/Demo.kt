package com.ab0x.demochat

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Person
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager

class Main : Activity()

/** Behaves like a chat app: one category for messages, one for groups, a shortcut per chat. */
class Post : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("msg", "Messages", NotificationManager.IMPORTANCE_HIGH))
        nm.createNotificationChannel(NotificationChannel("grp", "Group messages", NotificationManager.IMPORTANCE_DEFAULT))
        nm.createNotificationChannel(NotificationChannel("backup", "Backup progress", NotificationManager.IMPORTANCE_LOW))
        val id = i.getStringExtra("id") ?: return
        val name = i.getStringExtra("name")!!.replace('_', ' ')
        val group = i.getBooleanExtra("group", false)
        val who = Person.Builder().setName(if (group) "Tester" else name).setKey(id).build()
        c.getSystemService(ShortcutManager::class.java).pushDynamicShortcut(
            ShortcutInfo.Builder(c, id).setShortLabel(name).setLongLived(true).setPerson(who)
                .setIntent(Intent(c, Main::class.java).setAction(Intent.ACTION_VIEW)).build(),
        )
        val style = Notification.MessagingStyle(Person.Builder().setName("Me").build())
            .addMessage("Test message", System.currentTimeMillis(), who)
        if (group) style.setConversationTitle(name).setGroupConversation(true)
        nm.notify(
            id.hashCode(),
            Notification.Builder(c, if (group) "grp" else "msg").setSmallIcon(android.R.drawable.sym_action_chat)
                .setShortcutId(id).setStyle(style).build(),
        )
    }
}
