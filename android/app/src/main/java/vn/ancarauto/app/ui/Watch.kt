package vn.ancarauto.app.ui

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.ActivityInfo
import android.media.AudioManager
import android.speech.RecognizerIntent
import android.view.ViewGroup
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import vn.ancarauto.app.Channel
import vn.ancarauto.app.Kind
import vn.ancarauto.app.MainActivity
import vn.ancarauto.app.Motion
import vn.ancarauto.app.Nav
import vn.ancarauto.app.Playback
import vn.ancarauto.app.R
import vn.ancarauto.app.Screen
import vn.ancarauto.app.Store
import java.util.Locale

/** Màn hình ngang, ẩn thanh hệ thống, không tự tắt màn hình. */
@Composable
private fun Immersive() {
    val view = LocalView.current; val act = LocalContext.current as Activity
    DisposableEffect(Unit) {
        val old = act.requestedOrientation
        act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        val bars = WindowCompat.getInsetsController(act.window, view)
        bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars.hide(WindowInsetsCompat.Type.systemBars())
        view.keepScreenOn = true
        onDispose {
            view.keepScreenOn = false; act.requestedOrientation = old; bars.show(WindowInsetsCompat.Type.systemBars())
            act.window.attributes = act.window.attributes.apply { screenBrightness = -1f }
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
fun Video(modifier: Modifier, resize: Int = AspectRatioFrameLayout.RESIZE_MODE_FIT) {
    AndroidView(
        { c -> PlayerView(c).apply { useController = false; layoutParams = ViewGroup.LayoutParams(-1, -1); setShutterBackgroundColor(android.graphics.Color.BLACK); player = Playback.player } },
        modifier, onRelease = { it.player = null }, update = { it.resizeMode = resize },
    )
}

@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen() {
    val c = Playback.channel
    LaunchedEffect(c == null) { if (c == null) Nav.back() }
    if (c == null) return
    val pip = MainActivity.inPip
    Immersive()
    DisposableEffect(Unit) { Playback.hideVideo(false); onDispose { } }
    var ctl by remember { mutableStateOf(true) }
    var locked by remember { mutableStateOf(false) }
    var list by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf("") }
    var resize by rememberSaveable { mutableIntStateOf(0) }
    var hint by remember { mutableStateOf("") }
    var touch by remember { mutableIntStateOf(0) }
    val modes = listOf(AspectRatioFrameLayout.RESIZE_MODE_FIT to "Vừa khung", AspectRatioFrameLayout.RESIZE_MODE_ZOOM to "Lấp đầy", AspectRatioFrameLayout.RESIZE_MODE_FILL to "Kéo giãn")
    LaunchedEffect(ctl, touch, Playback.isPlaying, list, menu) { if (ctl && Playback.isPlaying && !list && menu.isEmpty()) { delay(4000); ctl = false } }
    LaunchedEffect(hint) { if (hint.isNotEmpty()) { delay(900); hint = "" } }
    val act = LocalContext.current as MainActivity
    val audio = remember { act.getSystemService(AudioManager::class.java) }
    Box(
        Modifier.fillMaxSize().background(Color.Black)
            .pointerInput(locked) {
                detectTapGestures(
                    onTap = { if (list) list = false else ctl = !ctl },
                    onDoubleTap = { o -> if (!locked && !Playback.isLive) { val d = if (o.x > size.width / 2) 10_000 else -10_000; Playback.seekTo(Playback.position + d); hint = if (d > 0) "Tới 10 giây" else "Lùi 10 giây" } },
                )
            }
            .pointerInput(locked) {
                if (locked) return@pointerInput
                var acc = 0f; var bright = true
                detectVerticalDragGestures(onDragStart = {
                    bright = it.x < size.width / 2
                    acc = if (bright) act.window.attributes.screenBrightness.let { b -> if (b < 0) .5f else b } else audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                }) { _, dy ->
                    acc = (acc - dy / size.height).coerceIn(0f, 1f)
                    if (bright) act.window.attributes = act.window.attributes.apply { screenBrightness = acc.coerceAtLeast(.02f) }
                    else audio.setStreamVolume(AudioManager.STREAM_MUSIC, Math.round(acc * audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)), 0)
                    hint = (if (bright) "Độ sáng " else "Âm lượng ") + "${(acc * 100).toInt()}%"
                }
            },
    ) {
        Video(Modifier.fillMaxSize(), modes[resize].first)
        if (pip) return@Box
        if (Playback.buffering && Playback.error == null) Column(Modifier.align(Alignment.Center), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            if (Playback.status.isNotEmpty()) Text(Playback.status, color = Color.White)
        }
        Playback.error?.let { e ->
            Column(Modifier.align(Alignment.Center).padding(32.dp), Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally) {
                Ic(R.drawable.ic_triangle_alert, size = 34.dp, tint = Color.White)
                Text(e, color = Color.White, textAlign = TextAlign.Center)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { TextButton({ Playback.resume() }) { Text("Thử lại", color = MaterialTheme.colorScheme.primary) }; if (Playback.queue.size > 1) TextButton({ Playback.step(1) }) { Text("Kênh kế tiếp", color = MaterialTheme.colorScheme.primary) } }
            }
        }
        AnimatedVisibility(ctl, enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .5f)).windowInsetsPadding(WindowInsets.displayCutout).padding(8.dp)) {
                if (locked) IconBtn(R.drawable.ic_unlock, "Mở khoá màn hình", Modifier.align(Alignment.TopEnd), tint = Color.White) { locked = false }
                else {
                    Row(Modifier.align(Alignment.TopStart).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        IconBtn(R.drawable.ic_arrow_left, "Quay lại", tint = Color.White) { Nav.back() }
                        Column(Modifier.weight(1f)) {
                            Text(c.name, color = Color.White, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(listOfNotNull(c.group, Playback.videoHeight.takeIf { it > 0 }?.let { "${it}p" }).joinToString(", "), color = Color(0xFFF0E2D9), style = MaterialTheme.typography.bodySmall, maxLines = 1)
                        }
                        FavButton(c, Color.White)
                        if (Store.config.on("pip")) IconBtn(R.drawable.ic_picture_in_picture_2, "Cửa sổ nhỏ", tint = Color.White) { act.enterPip() }
                        IconBtn(R.drawable.ic_lock, "Khoá màn hình", tint = Color.White) { locked = true }
                    }
                    if (Playback.error == null) Row(Modifier.align(Alignment.Center), Arrangement.spacedBy(28.dp), Alignment.CenterVertically) {
                        val many = Playback.queue.size > 1
                        if (many) RoundBtn(R.drawable.ic_skip_back, "Kênh trước", 56.dp, Color.Transparent, Color.White) { Playback.step(-1); touch++ }
                        if (!Playback.buffering) RoundBtn(if (Playback.isPlaying) R.drawable.ic_pause_fill else R.drawable.ic_play_fill, if (Playback.isPlaying) "Tạm dừng" else "Phát", 76.dp, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary) { Playback.toggle(); touch++ }
                        else Spacer(Modifier.size(76.dp))
                        if (many) RoundBtn(R.drawable.ic_skip_forward, "Kênh sau", 56.dp, Color.Transparent, Color.White) { Playback.step(1); touch++ }
                    }
                    Column(Modifier.align(Alignment.BottomStart).fillMaxWidth()) {
                        if (!Playback.isLive && Playback.duration > 0) SeekRow { touch++ }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (Playback.isLive) Text("Trực tiếp", Modifier.padding(start = 8.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFFBA1A1A)).padding(10.dp, 5.dp), color = Color.White, style = MaterialTheme.typography.labelLarge)
                            Spacer(Modifier.weight(1f))
                            if (Playback.tracks.groups.count { it.type == C.TRACK_TYPE_AUDIO } > 1) IconBtn(R.drawable.ic_audio_lines, "Đường tiếng", tint = Color.White) { menu = "audio" }
                            if (Playback.tracks.groups.any { it.type == C.TRACK_TYPE_TEXT }) IconBtn(R.drawable.ic_captions, "Phụ đề", tint = Color.White) { menu = "text" }
                            IconBtn(R.drawable.ic_timer, "Hẹn giờ tắt", tint = if (Playback.sleepAt > 0) MaterialTheme.colorScheme.primary else Color.White) { menu = "sleep" }
                            IconBtn(R.drawable.ic_maximize, "Tỉ lệ khung hình", tint = Color.White) { resize = (resize + 1) % modes.size; hint = modes[resize].second; touch++ }
                            IconBtn(R.drawable.ic_gauge, "Chất lượng", tint = Color.White) { menu = "video" }
                            if (Playback.queue.size > 1) IconBtn(R.drawable.ic_list_video, "Danh sách kênh", tint = Color.White) { list = true }
                        }
                    }
                }
            }
        }
        if (hint.isNotEmpty()) Text(hint, Modifier.align(Alignment.TopCenter).padding(top = 64.dp).clip(CircleShape).background(Color(0xCC261D17)).padding(18.dp, 10.dp), color = Color.White)
        AnimatedVisibility(list, Modifier.align(Alignment.CenterEnd), enter = fadeIn(), exit = fadeOut()) { QueuePanel(c) }
    }
    if (menu.isNotEmpty()) TrackMenu(menu) { menu = "" }
}

@Composable
private fun SeekRow(onTouch: () -> Unit) {
    var drag by remember { mutableFloatStateOf(-1f) }
    val dur = Playback.duration.coerceAtLeast(1); val pos = if (drag >= 0) (drag * dur).toLong() else Playback.position
    Row(Modifier.padding(horizontal = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Text(clock(pos), color = Color.White, style = MaterialTheme.typography.bodySmall)
        Slider(pos.toFloat() / dur, { drag = it; onTouch() }, Modifier.weight(1f), onValueChangeFinished = { if (drag >= 0) Playback.seekTo((drag * dur).toLong()); drag = -1f })
        Text(clock(dur), color = Color.White, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun QueuePanel(cur: Channel) {
    val q = Playback.queue
    val st = rememberLazyListState((q.indexOfFirst { it.id == cur.id } - 2).coerceAtLeast(0))
    LazyColumn(Modifier.padding(12.dp).width(280.dp).fillMaxHeight().clip(RoundedCornerShape(24.dp)).background(Color(0xF2261D17)), st, PaddingValues(10.dp)) {
        itemsIndexed(q, key = { _, c -> c.id }) { _, c ->
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(if (c.id == cur.id) Color(0xFF6B3410) else Color.Transparent).clickable(role = Role.Button) { Playback.play(c, q) }.padding(10.dp, 8.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                Logo(c.name, c.logo, Modifier.size(38.dp), 10.dp, 11)
                Column { Text(c.name, color = Color.White, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis); Text(c.group, color = Color(0xFFE0CFC4), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
        }
    }
}

@Composable
private fun RoundBtn(icon: Int, label: String, size: Dp, bg: Color, fg: Color, onClick: () -> Unit) {
    Box(Modifier.size(size).clip(CircleShape).background(bg).clickable(role = Role.Button, onClick = onClick), Alignment.Center) { Ic(icon, label, size * .44f, fg) }
}

@Composable
private fun TrackMenu(kind: String, close: () -> Unit) {
    @Composable
    fun row(text: String, on: Boolean, f: () -> Unit) = Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable(role = Role.RadioButton) { f(); close() }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f)); if (on) Ic(R.drawable.ic_circle_check, "Đang chọn", 20.dp, LocalAccent.current)
    }
    val title = when (kind) { "audio" -> "Đường tiếng"; "text" -> "Phụ đề"; "video" -> "Chất lượng"; else -> "Hẹn giờ tắt" }
    AlertDialog(close, { TextButton(close) { Text("Đóng") } }, title = { Text(title) }, text = {
        Column(Modifier.heightIn(max = 280.dp).verticalScroll(rememberScrollState())) {
            if (kind == "sleep") {
                val left = ((Playback.sleepAt - System.currentTimeMillis()) / 60_000).coerceAtLeast(0) + 1
                if (Playback.sleepAt > 0) row("Đang hẹn: còn $left phút. Bấm để huỷ", true) { Playback.sleep(0) }
                for (m in listOf(15, 30, 60, 90)) row("Sau $m phút", false) { Playback.sleep(m) }
            } else {
                val type = when (kind) { "audio" -> C.TRACK_TYPE_AUDIO; "text" -> C.TRACK_TYPE_TEXT; else -> C.TRACK_TYPE_VIDEO }
                val params = Playback.player.trackSelectionParameters
                val forced = params.overrides.keys.any { it.type == type }
                if (kind == "text") row("Tắt phụ đề", type in params.disabledTrackTypes || Playback.tracks.groups.none { it.type == type && it.isSelected }) { Playback.auto(type, disabled = true) }
                else row("Tự động", !forced) { Playback.auto(type) }
                for (g in Playback.tracks.groups.filter { it.type == type }) for (i in 0 until g.length) {
                    if (!g.isTrackSupported(i)) continue
                    val f = g.getTrackFormat(i)
                    val name = if (kind == "video") (if (f.height > 0) "${f.height}p" else "Mức ${i + 1}") + (if (f.bitrate > 0) ", ${"%.1f".format(f.bitrate / 1e6)} Mb/giây" else "")
                    else f.label ?: f.language?.let { Locale(it).getDisplayLanguage(Locale("vi")).ifBlank { it } } ?: "Đường ${i + 1}"
                    row(name, g.isTrackSelected(i) && (forced || kind == "text")) { Playback.select(g, i) }
                }
            }
        }
    })
}

// ======================================================================
/**
 * Chế độ xe cho điện thoại gắn trên taplo: nút lớn, nền tối, ba cột.
 * Hình chỉ hiện khi GPS báo xe đã dừng VÀ người lái bấm xác nhận đã đỗ. Xe lăn bánh là tắt hình ngay, tiếng vẫn phát.
 */
@Composable
fun CarScreen() = AppTheme(dark = true) {
    val ctx = LocalContext.current; val scope = rememberCoroutineScope()
    Immersive()
    var tab by rememberSaveable { mutableIntStateOf(if (favChannels.isEmpty()) 1 else 0) }
    var onlyAudio by rememberSaveable { mutableStateOf(false) }
    var found by remember { mutableStateOf<Pair<String, List<Channel>>?>(null) }
    var granted by remember { mutableStateOf(Motion.allowed(ctx)) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted = Motion.allowed(ctx) }
    val voice = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val q = r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull() ?: return@rememberLauncherForActivityResult
        scope.launch { val l = search(q, 60); found = q to l; tab = 3; if (l.size == 1) Nav.play(l[0], l) }
    }
    val picture = Motion.showPicture && !onlyAudio
    DisposableEffect(granted) { if (granted) Motion.start(ctx); onDispose { Motion.stop(ctx) } }
    LaunchedEffect(picture) { Playback.hideVideo(!picture) }
    DisposableEffect(Unit) { onDispose { Playback.hideVideo(false) } }

    val list = when (tab) { 0 -> favChannels; 1 -> liveChannels(); 2 -> Store.history.live.mapNotNull { vn.ancarauto.app.Catalog.find(it.first) }.take(30); else -> found?.second.orEmpty() }
    Row(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).windowInsetsPadding(WindowInsets.displayCutout).padding(12.dp), Arrangement.spacedBy(12.dp)) {
        Column(Modifier.width(76.dp).fillMaxHeight(), Arrangement.spacedBy(8.dp)) {
            CarTab(R.drawable.ic_heart, "Yêu thích", tab == 0) { tab = 0 }
            CarTab(R.drawable.ic_tv, "Kênh", tab == 1) { tab = 1 }
            CarTab(R.drawable.ic_history, "Gần đây", tab == 2) { tab = 2 }
            CarTab(R.drawable.ic_mic, "Nói tên", tab == 3) {
                runCatching { voice.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM).putExtra(RecognizerIntent.EXTRA_LANGUAGE, "vi-VN").putExtra(RecognizerIntent.EXTRA_PROMPT, "Nói tên kênh")) }
            }
            CarTab(R.drawable.ic_log_out, "Thoát", false) { Nav.back() }
        }
        Box(Modifier.weight(1.15f).fillMaxHeight()) {
            if (list.isEmpty()) Text(
                when (tab) { 0 -> "Chưa có kênh yêu thích. Hãy thêm trước khi lái xe."; 3 -> found?.let { "Không thấy kênh nào tên \"${it.first}\"." } ?: "Bấm Nói tên rồi đọc tên kênh."; else -> "Chưa có kênh nào." },
                Modifier.align(Alignment.Center).padding(16.dp), fontSize = 18.sp, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurface,
            )
            LazyVerticalGrid(GridCells.Adaptive(156.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(list, key = { it.id }) { c ->
                    val on = Playback.channel?.id == c.id
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 80.dp).clip(RoundedCornerShape(20.dp)).background(if (on) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh)
                            .clickable(role = Role.Button) { Nav.play(c, if (c.kind == Kind.LIVE) list.filter { it.kind == Kind.LIVE } else listOf(c)) }.padding(10.dp),
                        Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
                    ) { Logo(c.name, c.logo, Modifier.size(56.dp), 16.dp, 17); Text(c.name, Modifier.weight(1f), fontSize = 17.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurface) }
                }
            }
        }
        Column(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.surfaceContainer).padding(12.dp), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
            val c = Playback.channel
            Box(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.Black), Alignment.Center) {
                if (c != null && picture) Video(Modifier.fillMaxSize())
                else Column(Modifier.padding(10.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
                    if (c != null) Logo(c.name, c.logo, Modifier.size(56.dp), 16.dp, 18)
                    val note = when {
                        c == null -> "Chọn một kênh để phát"
                        onlyAudio -> "Đang chỉ nghe"
                        !granted -> "Cần quyền vị trí để biết xe đã đỗ rồi mới hiện hình"
                        Motion.state == Motion.State.MOVING -> "Xe đang chạy, chỉ phát tiếng"
                        Motion.state == Motion.State.STOPPED -> null
                        else -> "Đang dò GPS, tạm thời chỉ phát tiếng"
                    }
                    if (note != null) Text(note, color = Color(0xFFE0CFC4), fontSize = 15.sp, textAlign = TextAlign.Center)
                    if (c != null && !onlyAudio && !granted) PillBtn("Cho phép vị trí") { ask.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)) }
                    if (c != null && !onlyAudio && granted && Motion.state == Motion.State.STOPPED) PillBtn("Xe đã đỗ, hiện hình") { Motion.confirmParked() }
                }
                if (c != null && Playback.buffering) CircularProgressIndicator(Modifier.align(Alignment.TopEnd).padding(10.dp).size(24.dp), strokeWidth = 3.dp)
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(Playback.error ?: c?.name ?: "AnCarAuto", Modifier.weight(1f), fontSize = 17.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis, color = if (Playback.error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
                IconBtn(if (onlyAudio) R.drawable.ic_video_off else R.drawable.ic_tv, if (onlyAudio) "Cho hiện hình khi đỗ" else "Chỉ nghe", tint = if (onlyAudio) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface) { onlyAudio = !onlyAudio }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                val s = MaterialTheme.colorScheme.surfaceContainerHighest
                RoundBtn(R.drawable.ic_skip_back, "Kênh trước", 68.dp, s, MaterialTheme.colorScheme.onSurface) { Playback.step(-1) }
                RoundBtn(if (Playback.isPlaying) R.drawable.ic_pause_fill else R.drawable.ic_play_fill, if (Playback.isPlaying) "Tạm dừng" else "Phát", 84.dp, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary) { Playback.toggle() }
                RoundBtn(R.drawable.ic_skip_forward, "Kênh sau", 68.dp, s, MaterialTheme.colorScheme.onSurface) { Playback.step(1) }
            }
        }
    }
}

@Composable
private fun PillBtn(text: String, onClick: () -> Unit) =
    Text(text, Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.primary).clickable(role = Role.Button, onClick = onClick).padding(20.dp, 13.dp), color = MaterialTheme.colorScheme.onPrimary, fontSize = 16.sp, fontWeight = FontWeight.Medium)

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.CarTab(icon: Int, text: String, on: Boolean, onClick: () -> Unit) {
    val fg = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    Column(
        Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh).clickable(role = Role.Button, onClick = onClick),
        Arrangement.spacedBy(3.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
    ) { Ic(icon, null, 26.dp, fg); Text(text, color = fg, fontSize = 12.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1) }
}
