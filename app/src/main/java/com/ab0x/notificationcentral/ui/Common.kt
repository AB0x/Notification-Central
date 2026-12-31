package com.ab0x.notificationcentral.ui

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Bitmap
import android.graphics.Canvas
import android.text.format.DateUtils
import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ab0x.notificationcentral.Alert
import com.ab0x.notificationcentral.Level
import com.ab0x.notificationcentral.Person
import com.ab0x.notificationcentral.R
import com.ab0x.notificationcentral.Repo
import com.ab0x.notificationcentral.Sounds
import com.ab0x.notificationcentral.Vibes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

@Composable
fun NcTheme(content: @Composable () -> Unit) {
    val c = LocalContext.current
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) dynamicDarkColorScheme(c) else dynamicLightColorScheme(c),
        content = content,
    )
}

@Composable
fun Glyph(@DrawableRes id: Int, label: String? = null, modifier: Modifier = Modifier, tint: Color = MaterialTheme.colorScheme.onSurfaceVariant) =
    Icon(painterResource(id), label, modifier, tint)

@Composable
fun IconBtn(@DrawableRes id: Int, label: String, onClick: () -> Unit) =
    IconButton(onClick) { Glyph(id, label) }

private val icons = ConcurrentHashMap<String, ImageBitmap>()

@Composable
fun AppIcon(pkg: String, modifier: Modifier = Modifier.size(40.dp)) {
    val c = LocalContext.current
    val img by produceState(icons[pkg], pkg) {
        value = icons[pkg] ?: withContext(Dispatchers.IO) {
            runCatching {
                val d = c.packageManager.getApplicationIcon(pkg)
                val b = Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888)
                d.setBounds(0, 0, 120, 120)
                d.draw(Canvas(b))
                b.asImageBitmap().also { icons[pkg] = it }
            }.getOrNull()
        }
    }
    val i = img
    if (i != null) Image(i, null, modifier)
    else Box(modifier.clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant))
}

/** Photo (or a person/group symbol) with the app's icon on the corner. */
@Composable
fun PersonIcon(p: Person) {
    val img by produceState<ImageBitmap?>(null, p.key, p.lastSeen) {
        value = withContext(Dispatchers.IO) {
            Repo.avatar(p).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path)?.asImageBitmap() }
        }
    }
    Box(Modifier.size(44.dp)) {
        val i = img
        val m = Modifier.size(40.dp).clip(CircleShape)
        if (i != null) Image(i, null, m)
        else Box(m.background(MaterialTheme.colorScheme.secondaryContainer), Alignment.Center) {
            Glyph(if (p.group) R.drawable.i_group else R.drawable.i_person, tint = MaterialTheme.colorScheme.onSecondaryContainer)
        }
        AppIcon(p.pkg, Modifier.size(20.dp).align(Alignment.BottomEnd))
    }
}

@Composable
fun soundTitle(uri: String?): String {
    val c = LocalContext.current
    val t by produceState(if (uri == null) "No sound" else "…", uri) {
        value = withContext(Dispatchers.IO) { Sounds.title(c, uri) }
    }
    return t
}

/** "Chime · Double" or "Silent" or "Off". */
@Composable
fun alertLine(a: Alert?): String = when {
    a == null -> ""
    a.level == Level.OFF -> "Off"
    a.level == Level.SILENT -> "Silent"
    else -> soundTitle(a.sound) + if (a.vibrate) " · " + Vibes.name(a) else " · No vibration"
}

@DrawableRes
fun alertGlyph(a: Alert?): Int? = when {
    a == null -> null
    a.level == Level.OFF -> R.drawable.i_off
    a.audible -> R.drawable.i_sound
    a.vibrates -> R.drawable.i_vibrate
    else -> R.drawable.i_silent
}

/** The one row used for every source in the app. */
@Composable
fun SourceRow(
    title: String,
    source: String,
    alert: Alert?,
    changed: Boolean,
    trailing: String? = null,
    icon: @Composable () -> Unit,
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 72.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon()
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (source.isNotEmpty()) Text(
                source, style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            val line = alertLine(alert)
            if (line.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically) {
                val tint = if (changed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                alertGlyph(alert)?.let { Glyph(it, null, Modifier.size(16.dp), tint) }
                Spacer(Modifier.width(6.dp))
                Text(
                    line, style = MaterialTheme.typography.bodyMedium, color = tint,
                    fontWeight = if (changed) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            Text(trailing, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun Header(text: String) = Text(
    text, Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 6.dp).semantics { heading() },
    style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
)

@Composable
fun Empty(title: String, body: String) = Column(
    Modifier.fillMaxWidth().padding(32.dp), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally,
) {
    Text(title, style = MaterialTheme.typography.titleMedium)
    Text(
        body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
    )
}

fun ago(t: Long): String {
    val now = System.currentTimeMillis()
    return if (t <= 0) "" else if (now - t < 60_000) "Now"
    else DateUtils.getRelativeTimeSpanString(t, now, 60_000, DateUtils.FORMAT_ABBREV_RELATIVE).toString()
}

fun Context.open(i: Intent) {
    runCatching { startActivity(i) }.onFailure { toast("This phone has no page for that") }
}

fun Context.toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
