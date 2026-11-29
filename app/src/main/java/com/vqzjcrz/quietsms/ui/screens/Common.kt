package com.vqzjcrz.quietsms.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.text.format.DateFormat
import android.text.format.DateUtils
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Group
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vqzjcrz.quietsms.ui.theme.LocalPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.Date
import kotlin.math.abs

// ------------------------------------------------------------------ images

object ImageCache {
    private val cache = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 8).toInt()) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    fun load(context: Context, uri: Uri, maxDim: Int): Bitmap? {
        val k = "$uri@$maxDim"
        cache.get(k)?.let { return it }
        return try {
            val src = ImageDecoder.createSource(context.contentResolver, uri)
            val bmp = ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
                val w = info.size.width
                val h = info.size.height
                val scale = maxDim.toFloat() / maxOf(w, h)
                if (scale < 1f) decoder.setTargetSize((w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1))
            }
            cache.put(k, bmp)
            bmp
        } catch (e: Exception) {
            null
        }
    }
}

@Composable
fun rememberBitmap(uri: Uri?, maxDim: Int): ImageBitmap? {
    val ctx = LocalContext.current
    val state by produceState<ImageBitmap?>(initialValue = null, uri, maxDim) {
        value = if (uri == null) null else withContext(Dispatchers.IO) { ImageCache.load(ctx, uri, maxDim)?.asImageBitmap() }
    }
    return state
}

// ------------------------------------------------------------------ building blocks

private val avatarColors = listOf(
    Color(0xFF4F5BD5), Color(0xFF00796B), Color(0xFFC2410C), Color(0xFF7B3FA0),
    Color(0xFF2E7D32), Color(0xFFAD1457), Color(0xFF00838F), Color(0xFF546E7A),
)

fun avatarColor(key: String): Color = avatarColors[abs(key.hashCode()) % avatarColors.size]

@Composable
fun Avatar(title: String, key: String, photo: String?, group: Boolean, size: Dp = 52.dp) {
    val bmp = rememberBitmap(photo?.let(Uri::parse), 192)
    Box(
        modifier = Modifier.size(size).clip(CircleShape).background(avatarColor(key)),
        contentAlignment = Alignment.Center,
    ) {
        when {
            bmp != null -> Image(bmp, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(size))
            group -> Icon(Icons.Filled.Group, contentDescription = null, tint = Color.White, modifier = Modifier.size(size * 0.46f))
            else -> {
                val initial = title.firstOrNull { it.isLetter() }?.uppercaseChar()?.toString() ?: "#"
                Text(initial, color = Color.White, fontWeight = FontWeight.Bold, fontSize = (size.value * 0.37f).sp)
            }
        }
    }
}

/** 44dp round button on surface2, like the previews' header buttons. */
@Composable
fun RoundButton(icon: ImageVector, label: String, onClick: () -> Unit, filled: Boolean = true, size: Dp = 44.dp, badge: Boolean = false) {
    val p = LocalPalette.current
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .background(if (filled) p.surface2 else Color.Transparent)
            .clickable(onClickLabel = label, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = p.text, modifier = Modifier.size(22.dp))
        if (badge) {
            Box(
                Modifier.align(Alignment.TopEnd).padding(top = 9.dp, end = 9.dp).size(11.dp).clip(CircleShape)
                    .background(p.surface2).padding(2.dp).clip(CircleShape).background(p.accent),
            )
        }
    }
}

/** Back arrow + title row used by every sub-screen. */
@Composable
fun ScreenHeader(title: String, onBack: () -> Unit, actions: @Composable RowScope.() -> Unit = {}) {
    val p = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(start = 8.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RoundButton(Icons.AutoMirrored.Filled.ArrowBack, "Back", onBack, filled = false)
        Spacer(Modifier.width(6.dp))
        Text(title, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = p.text, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        actions()
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        fontSize = 13.sp,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = 0.5.sp,
        color = LocalPalette.current.sub,
        modifier = modifier.padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 10.dp),
    )
}

/** Rounded surface card holding rows. */
@Composable
fun QCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(RoundedCornerShape(20.dp)).background(LocalPalette.current.surface),
        content = content,
    )
}

@Composable
fun QSwitch(checked: Boolean) {
    val p = LocalPalette.current
    Box(
        Modifier.width(50.dp).height(30.dp).clip(RoundedCornerShape(15.dp)).background(if (checked) p.accent else p.off).padding(3.dp),
        contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Box(Modifier.size(24.dp).clip(CircleShape).background(if (checked) p.onAccent else Color.White))
    }
}

@Composable
fun ToggleRow(title: String, desc: String?, checked: Boolean, divider: Boolean = true, onChange: (Boolean) -> Unit) {
    val p = LocalPalette.current
    Column {
        Row(
            Modifier.fillMaxWidth().clickable(role = Role.Switch) { onChange(!checked) }.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = p.text)
                if (desc != null) Text(desc, fontSize = 13.sp, color = p.sub, lineHeight = 18.sp, modifier = Modifier.padding(top = 2.dp))
            }
            Spacer(Modifier.width(14.dp))
            QSwitch(checked)
        }
        if (divider) Box(Modifier.fillMaxWidth().height(1.dp).background(p.surface2))
    }
}

@Composable
fun NavRow(title: String, value: String? = null, desc: String? = null, divider: Boolean = true, onClick: () -> Unit) {
    val p = LocalPalette.current
    Column {
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 15.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = p.text)
                if (desc != null) Text(desc, fontSize = 13.sp, color = p.sub, lineHeight = 18.sp, modifier = Modifier.padding(top = 2.dp))
            }
            if (value != null) Text(value, fontSize = 14.sp, color = p.sub, modifier = Modifier.padding(start = 12.dp))
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null,
                tint = p.sub, modifier = Modifier.padding(start = 6.dp).size(20.dp),
            )
        }
        if (divider) Box(Modifier.fillMaxWidth().height(1.dp).background(p.surface2))
    }
}

/** Pill chip used for inbox filters. */
@Composable
fun FilterPill(label: String, selected: Boolean, onClick: () -> Unit) {
    val p = LocalPalette.current
    Box(
        Modifier.height(34.dp).clip(RoundedCornerShape(17.dp)).background(if (selected) p.accent else p.surface2)
            .clickable(role = Role.Tab, onClick = onClick).padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, fontSize = 14.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold, color = if (selected) p.onAccent else p.text)
    }
}

/** Small reason/label tag. */
@Composable
fun Tag(text: String, warn: Boolean = false) {
    val p = LocalPalette.current
    Text(
        text,
        fontSize = 11.sp,
        fontWeight = FontWeight.ExtraBold,
        color = if (warn) p.warnText else p.chipText,
        modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(if (warn) p.warnBg else p.chip).padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val p = LocalPalette.current
    Box(
        modifier.height(54.dp).clip(RoundedCornerShape(18.dp)).background(if (enabled) p.accent else p.off)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = if (enabled) p.onAccent else p.sub, fontSize = 16.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun BusyOverlay(text: String) {
    val p = LocalPalette.current
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.25f)), contentAlignment = Alignment.Center) {
        Surface(shape = RoundedCornerShape(24.dp), color = p.surface, shadowElevation = 8.dp) {
            Row(Modifier.padding(24.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(28.dp), color = p.accent)
                Spacer(Modifier.width(16.dp))
                Text(text, color = p.text, fontSize = 15.sp)
            }
        }
    }
}

/** Tinted card with optional text buttons (setup hints in the inbox). */
@Composable
fun Banner(text: String, actions: List<Pair<String, () -> Unit>>, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    Column(
        modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).clip(RoundedCornerShape(18.dp)).background(p.chip)
            .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp),
    ) {
        Text(text, color = p.chipText, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, lineHeight = 19.sp, modifier = Modifier.padding(end = 8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            actions.forEach { (label, action) ->
                Text(
                    label, color = p.chipText, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp,
                    modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClick = action).padding(horizontal = 12.dp, vertical = 10.dp),
                )
            }
        }
    }
}

val ScreenPadding = PaddingValues(bottom = 32.dp)

// ------------------------------------------------------------------ time formatting

fun formatListTime(context: Context, ms: Long): String {
    if (ms <= 0) return ""
    val now = System.currentTimeMillis()
    return when {
        DateUtils.isToday(ms) -> DateFormat.getTimeFormat(context).format(Date(ms))
        DateUtils.isToday(ms + DateUtils.DAY_IN_MILLIS) -> "Yesterday"
        now - ms < 6 * DateUtils.DAY_IN_MILLIS -> DateUtils.formatDateTime(context, ms, DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_ABBREV_WEEKDAY)
        sameYear(ms, now) -> DateUtils.formatDateTime(context, ms, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_NO_YEAR or DateUtils.FORMAT_ABBREV_MONTH)
        else -> DateUtils.formatDateTime(context, ms, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_NUMERIC_DATE)
    }
}

fun formatTime(context: Context, ms: Long): String = DateFormat.getTimeFormat(context).format(Date(ms))

fun formatDay(context: Context, ms: Long): String = when {
    DateUtils.isToday(ms) -> "Today"
    DateUtils.isToday(ms + DateUtils.DAY_IN_MILLIS) -> "Yesterday"
    else -> DateUtils.formatDateTime(
        context, ms,
        DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_SHOW_DATE or (if (sameYear(ms, System.currentTimeMillis())) DateUtils.FORMAT_NO_YEAR else 0),
    )
}

fun sameDay(a: Long, b: Long): Boolean {
    val ca = Calendar.getInstance().apply { timeInMillis = a }
    val cb = Calendar.getInstance().apply { timeInMillis = b }
    return ca.get(Calendar.YEAR) == cb.get(Calendar.YEAR) && ca.get(Calendar.DAY_OF_YEAR) == cb.get(Calendar.DAY_OF_YEAR)
}

private fun sameYear(a: Long, b: Long): Boolean {
    val ca = Calendar.getInstance().apply { timeInMillis = a }
    val cb = Calendar.getInstance().apply { timeInMillis = b }
    return ca.get(Calendar.YEAR) == cb.get(Calendar.YEAR)
}
