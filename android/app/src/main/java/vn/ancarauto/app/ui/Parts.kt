package vn.ancarauto.app.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import vn.ancarauto.app.Channel
import vn.ancarauto.app.Nav
import vn.ancarauto.app.R
import vn.ancarauto.app.Store

@Composable
fun Ic(@DrawableRes id: Int, label: String? = null, size: Dp = 24.dp, tint: Color = MaterialTheme.colorScheme.onSurfaceVariant) =
    Icon(painterResource(id), label, Modifier.size(size), tint)

@Composable
fun IconBtn(@DrawableRes id: Int, label: String, modifier: Modifier = Modifier, size: Dp = 24.dp, tint: Color = MaterialTheme.colorScheme.onSurfaceVariant, onClick: () -> Unit) =
    IconButton(onClick, modifier) { Ic(id, label, size, tint) }

@Composable
fun TopBar(title: String, back: Boolean = false, actions: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.statusBarsPadding().fillMaxWidth().height(64.dp).padding(start = if (back) 4.dp else 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (back) IconBtn(R.drawable.ic_arrow_left, "Quay lại", tint = MaterialTheme.colorScheme.onSurface) { Nav.back() }
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        actions()
    }
}

private val TINTS = listOf(
    Color(0xFFD5E3FF) to Color(0xFF0F305F), Color(0xFFFFDCBD) to Color(0xFF5A3300), Color(0xFFCDEDA3) to Color(0xFF213600),
    Color(0xFFFFD9E2) to Color(0xFF5C1130), Color(0xFFC9E8F5) to Color(0xFF003544), Color(0xFFE9DDFF) to Color(0xFF3A1D71),
)

/** Logo kênh; không có hoặc tải lỗi thì hiện chữ viết tắt trên nền màu. */
@Composable
fun Logo(name: String, url: String, modifier: Modifier, corner: Dp = 14.dp, letters: Int = 15) {
    val (bg, fg) = TINTS[(name.hashCode() and 0x7fffffff) % TINTS.size]
    var loaded by remember(url) { mutableStateOf(false) }
    Box(modifier.clip(RoundedCornerShape(minOf(corner.value, LocalRadius.current.toFloat()).dp)).background(if (loaded) Color(0xFFF4EFEC) else bg), Alignment.Center) {
        if (!loaded) Text(initials(name), color = fg, fontSize = letters.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        if (url.startsWith("http")) AsyncImage(url, null, Modifier.fillMaxSize().padding(if (loaded) 5.dp else 0.dp), contentScale = ContentScale.Fit, onSuccess = { loaded = true })
    }
}

fun initials(name: String): String {
    val w = name.split(' ', '-', '_').filter { it.isNotBlank() }
    return when {
        w.isEmpty() -> "?"
        w[0].length <= 4 && w[0].any { it.isDigit() } -> w[0].uppercase()
        w.size == 1 -> w[0].take(3).uppercase()
        else -> w.take(3).joinToString("") { it.take(1) }.uppercase()
    }
}

@Composable
fun ChannelRow(c: Channel, sub: String, playing: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(if (playing) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
            .clickable(role = Role.Button, onClick = onClick).padding(start = 8.dp, top = 8.dp, bottom = 8.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        Logo(c.name, c.logo, Modifier.size(52.dp))
        Column(Modifier.weight(1f)) {
            Text(c.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        FavButton(c)
    }
}

@Composable
fun FavButton(c: Channel, tint: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    val on = Store.isFav(c.id)
    IconBtn(if (on) R.drawable.ic_heart_fill else R.drawable.ic_heart, if (on) "Bỏ yêu thích ${c.name}" else "Yêu thích ${c.name}", size = 22.dp, tint = if (on) MaterialTheme.colorScheme.error else tint) { Store.toggleFav(c) }
}

@Composable
fun SectionTitle(text: String, action: String? = null, onAction: () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 14.dp).heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        if (action != null) Text(action, Modifier.clip(MaterialTheme.shapes.small).clickable(role = Role.Button, onClick = onAction).padding(12.dp), color = LocalAccent.current, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
fun Chip(text: String, on: Boolean, onClick: () -> Unit) = FilterChip(on, onClick, { Text(text, maxLines = 1) })

@Composable
fun Empty(@DrawableRes icon: Int, title: String, text: String, action: String? = null, onAction: () -> Unit = {}) {
    Column(Modifier.fillMaxWidth().padding(32.dp), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
        Box(Modifier.size(72.dp).clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.primaryContainer), Alignment.Center) { Ic(icon, size = 32.dp, tint = MaterialTheme.colorScheme.onPrimaryContainer) }
        Spacer(Modifier.height(4.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        if (action != null) Button(onAction, Modifier.padding(top = 8.dp).heightIn(min = 48.dp)) { Text(action) }
    }
}

@Composable
fun SetRow(@DrawableRes icon: Int, title: String, sub: String? = null, chevron: Boolean = true, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(horizontal = 20.dp, vertical = 10.dp).heightIn(min = 40.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
        Ic(icon)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (sub != null) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (chevron) Ic(R.drawable.ic_chevron_right, size = 20.dp)
    }
}

@Composable
fun SwitchRow(@DrawableRes icon: Int, title: String, sub: String? = null, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(role = Role.Switch) { onChange(!on) }.padding(horizontal = 20.dp, vertical = 8.dp).heightIn(min = 44.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
        Ic(icon)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (sub != null) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(on, onChange)
    }
}

@Composable
fun Field(label: String, value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier, keyboard: KeyboardType = KeyboardType.Text, secret: Boolean = false, hint: String? = null, onDone: (() -> Unit)? = null) {
    var show by remember { mutableStateOf(false) }
    OutlinedTextField(
        value, onChange, modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true, shape = RoundedCornerShape(8.dp),
        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = LocalAccent.current, focusedLabelColor = LocalAccent.current, cursorColor = LocalAccent.current),
        placeholder = hint?.let { { Text(it) } },
        keyboardOptions = KeyboardOptions(keyboardType = if (secret) KeyboardType.Password else keyboard, autoCorrectEnabled = keyboard == KeyboardType.Text && !secret, imeAction = if (onDone != null) ImeAction.Done else ImeAction.Next),
        keyboardActions = if (onDone != null) KeyboardActions(onDone = { onDone() }) else KeyboardActions.Default,
        visualTransformation = if (secret && !show) PasswordVisualTransformation() else VisualTransformation.None,
        trailingIcon = if (secret) { { IconBtn(if (show) R.drawable.ic_eye_off else R.drawable.ic_eye, if (show) "Ẩn mật khẩu" else "Hiện mật khẩu", size = 22.dp) { show = !show } } } else null,
    )
}

@Composable
fun GapW(w: Int) = Spacer(Modifier.width(w.dp))

/** Nút chữ của Material dùng màu chính, quá nhạt trên nền sáng; ở đây dùng màu nhấn đậm hơn. */
@Composable
fun TextButton(onClick: () -> Unit, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) =
    androidx.compose.material3.TextButton(onClick, enabled = enabled, colors = ButtonDefaults.textButtonColors(contentColor = LocalAccent.current), content = content)

fun clock(ms: Long): String {
    val s = ms / 1000
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}
