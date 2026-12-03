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
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Group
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
import com.vqzjcrz.quietsms.ui.theme.Ty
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
fun Avatar(title: String, key: String, photo: String?, group: Boolean, size: Dp = 48.dp) {
    val bmp = rememberBitmap(photo?.let(Uri::parse), 192)
    Box(
        modifier = Modifier.size(size).clip(CircleShape).background(avatarColor(key)),
        contentAlignment = Alignment.Center,
    ) {
        when {
            bmp != null -> Image(bmp, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(size))
            group -> Icon(Icons.Outlined.Group, contentDescription = null, tint = Color.White, modifier = Modifier.size(size * 0.46f))
            else -> {
                val initial = title.firstOrNull { it.isLetter() }?.uppercaseChar()?.toString() ?: "#"
                Text(initial, color = Color.White, style = Ty.headline.copy(fontSize = (size.value * 0.375f).sp, lineHeight = (size.value * 0.5f).sp))
            }
        }
    }
}

/** 48dp icon button. Plain by default; [filled] gives it a tonal circle. */
@Composable
fun RoundButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    filled: Boolean = false,
    size: Dp = 48.dp,
    badge: Boolean = false,
    tint: Color? = null,
) {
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
        Icon(icon, contentDescription = null, tint = tint ?: if (filled) p.text else p.sub, modifier = Modifier.size(24.dp))
        if (badge) {
            Box(Modifier.align(Alignment.TopEnd).padding(top = 12.dp, end = 12.dp).size(8.dp).clip(CircleShape).background(p.accent))
        }
    }
}

/** Back arrow + title row used by every sub-screen. */
@Composable
fun ScreenHeader(title: String, onBack: () -> Unit, actions: @Composable RowScope.() -> Unit = {}) {
    val p = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(start = 4.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RoundButton(Icons.AutoMirrored.Filled.ArrowBack, "Back", onBack, tint = p.text)
        Spacer(Modifier.width(4.dp))
        Text(title, style = Ty.title, color = p.text, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        actions()
    }
}

/** Sentence-case list subheader in the accent color (Material 3 style). */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = Ty.label,
        color = LocalPalette.current.accentText,
        modifier = modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 8.dp),
    )
}

/** Grouped list card: white surface, hairline border, 16dp corners. */
@Composable
fun QCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val p = LocalPalette.current
    Column(
        modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(RoundedCornerShape(16.dp)).background(p.surface)
            .border(1.dp, p.line, RoundedCornerShape(16.dp)),
        content = content,
    )
}

@Composable
fun Divider(inset: Dp = 0.dp) {
    Box(Modifier.fillMaxWidth().padding(start = inset).height(1.dp).background(LocalPalette.current.line))
}

/** Material 3 switch: 52x32 track, 24dp thumb when on, 16dp outlined thumb when off. */
@Composable
fun QSwitch(checked: Boolean) {
    val p = LocalPalette.current
    Box(
        Modifier.width(52.dp).height(32.dp).clip(RoundedCornerShape(16.dp))
            .background(if (checked) p.accent else p.surface2)
            .border(2.dp, if (checked) p.accent else p.sub, RoundedCornerShape(16.dp))
            .padding(horizontal = if (checked) 4.dp else 6.dp),
        contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Box(Modifier.size(if (checked) 24.dp else 16.dp).clip(CircleShape).background(if (checked) p.onAccent else p.sub))
    }
}

/** Material 3 radio button. */
@Composable
fun QRadio(selected: Boolean) {
    val p = LocalPalette.current
    Box(
        Modifier.size(20.dp).clip(CircleShape).border(2.dp, if (selected) p.accent else p.sub, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) Box(Modifier.size(10.dp).clip(CircleShape).background(p.accent))
    }
}

@Composable
fun ToggleRow(title: String, desc: String?, checked: Boolean, divider: Boolean = true, onChange: (Boolean) -> Unit) {
    val p = LocalPalette.current
    Column {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 72.dp).clickable(role = Role.Switch) { onChange(!checked) }.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, style = Ty.item, color = p.text)
                if (desc != null) Text(desc, style = Ty.bodySmall, color = p.sub, modifier = Modifier.padding(top = 2.dp))
            }
            Spacer(Modifier.width(16.dp))
            QSwitch(checked)
        }
        if (divider) Divider()
    }
}

@Composable
fun NavRow(title: String, value: String? = null, desc: String? = null, divider: Boolean = true, onClick: () -> Unit) {
    val p = LocalPalette.current
    Column {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, style = Ty.item.copy(fontWeight = FontWeight.Normal), color = p.text)
                if (desc != null) Text(desc, style = Ty.bodySmall, color = p.sub, modifier = Modifier.padding(top = 2.dp))
            }
            if (value != null) Text(value, style = Ty.bodySmall, color = p.sub, modifier = Modifier.padding(start = 12.dp))
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null,
                tint = p.sub, modifier = Modifier.padding(start = 4.dp).size(20.dp),
            )
        }
        if (divider) Divider()
    }
}

/** Underlined tabs with an optional count badge on each. */
@Composable
fun UnderlineTabs(tabs: List<Pair<String, Int>>, selected: Int, onSelect: (Int) -> Unit) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            tabs.forEachIndexed { i, (label, count) ->
                val on = i == selected
                Box(
                    Modifier.weight(1f).height(48.dp).clickable(role = Role.Tab) { onSelect(i) },
                    contentAlignment = Alignment.Center,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(label, style = Ty.button.copy(fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium), color = if (on) p.accentText else p.sub, maxLines = 1, softWrap = false)
                        if (count > 0) {
                            Spacer(Modifier.width(8.dp))
                            Box(
                                Modifier.defaultMinSize(minWidth = 20.dp).height(20.dp).clip(RoundedCornerShape(10.dp))
                                    .background(if (on) p.accent else p.surface2).padding(horizontal = 6.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(count.toString(), style = Ty.caption.copy(fontWeight = FontWeight.SemiBold), color = if (on) p.onAccent else p.sub)
                            }
                        }
                    }
                    if (on) {
                        Box(
                            Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 24.dp).height(3.dp)
                                .clip(RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp)).background(p.accent),
                        )
                    }
                }
            }
        }
        Divider()
    }
}

/** Small reason/label tag. */
@Composable
fun Tag(text: String, warn: Boolean = false) {
    val p = LocalPalette.current
    Text(
        text,
        style = Ty.caption.copy(fontWeight = FontWeight.Medium),
        color = if (warn) p.warnText else p.onAccentContainer,
        modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(if (warn) p.warnBg else p.accentContainer).padding(horizontal = 8.dp, vertical = 4.dp),
    )
}

/** Text button (no fill) in the accent color. */
@Composable
fun QTextButton(text: String, onClick: () -> Unit, color: Color? = null) {
    val p = LocalPalette.current
    Box(
        Modifier.heightIn(min = 40.dp).clip(RoundedCornerShape(20.dp)).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = Ty.button, color = color ?: p.accentText)
    }
}

/** Outlined pill button. */
@Composable
fun QOutlinedButton(text: String, onClick: () -> Unit) {
    val p = LocalPalette.current
    Box(
        Modifier.height(36.dp).clip(RoundedCornerShape(18.dp)).border(1.dp, p.off, RoundedCornerShape(18.dp))
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = Ty.button, color = p.accentText)
    }
}

@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val p = LocalPalette.current
    Box(
        modifier.height(52.dp).clip(RoundedCornerShape(26.dp)).background(if (enabled) p.accent else p.surface2)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = Ty.button.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold), color = if (enabled) p.onAccent else p.sub)
    }
}

/** 48dp pill input with placeholder, used for search and entry fields. */
@Composable
fun PillField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    leading: ImageVector? = null,
    keyboardOptions: androidx.compose.foundation.text.KeyboardOptions = androidx.compose.foundation.text.KeyboardOptions.Default,
    keyboardActions: androidx.compose.foundation.text.KeyboardActions = androidx.compose.foundation.text.KeyboardActions.Default,
    trailing: @Composable (() -> Unit)? = null,
) {
    val p = LocalPalette.current
    Row(
        modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(24.dp)).background(p.surface2)
            .padding(start = 16.dp, end = if (trailing != null) 4.dp else 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            Icon(leading, contentDescription = null, tint = p.sub, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(12.dp))
        }
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Text(placeholder, style = Ty.body, color = p.sub)
            androidx.compose.foundation.text.BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = Ty.body.copy(color = p.text),
                cursorBrush = androidx.compose.ui.graphics.SolidColor(p.accent),
                keyboardOptions = keyboardOptions,
                keyboardActions = keyboardActions,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        trailing?.invoke()
    }
}

@Composable
fun BusyOverlay(text: String) {
    val p = LocalPalette.current
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.25f)), contentAlignment = Alignment.Center) {
        Surface(shape = RoundedCornerShape(24.dp), color = p.surface, shadowElevation = 6.dp) {
            Row(Modifier.padding(24.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(24.dp), color = p.accent, strokeWidth = 2.5.dp)
                Spacer(Modifier.width(16.dp))
                Text(text, style = Ty.body, color = p.text)
            }
        }
    }
}

/** Quiet notice with text actions (setup hints in the inbox). */
@Composable
fun Banner(text: String, actions: List<Pair<String, () -> Unit>>, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    Column(
        modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).clip(RoundedCornerShape(16.dp)).background(p.surface2)
            .padding(start = 16.dp, end = 4.dp, top = 12.dp, bottom = 4.dp),
    ) {
        Text(text, style = Ty.bodySmall, color = p.text, modifier = Modifier.padding(end = 12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            actions.forEach { (label, action) -> QTextButton(label, action) }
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
