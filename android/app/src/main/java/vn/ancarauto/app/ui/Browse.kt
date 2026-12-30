package vn.ancarauto.app.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import vn.ancarauto.app.Catalog
import vn.ancarauto.app.Channel
import vn.ancarauto.app.Kind
import vn.ancarauto.app.Nav
import vn.ancarauto.app.Playback
import vn.ancarauto.app.R
import vn.ancarauto.app.Screen
import vn.ancarauto.app.Store
import vn.ancarauto.app.text
import java.text.Normalizer

val favChannels: List<Channel> get() = Store.favs.live.mapNotNull { Catalog.find(it.first) }
fun liveChannels() = if (Store.config.on("live")) Catalog.channels.filter { it.kind == Kind.LIVE } else emptyList()
fun movieChannels() = if (Store.config.on("movies")) Catalog.channels.filter { it.kind == Kind.MOVIE } else emptyList()
fun sourceName(id: String) = Store.sources[id]?.text("name") ?: "Trong máy"

@Composable
fun HomeScreen() {
    val cfg = Store.config
    val favs = favChannels
    val lives by remember { derivedStateOf { liveChannels().take(6) } }
    val movies by remember { derivedStateOf { movieChannels().take(15) } }
    val resume = Store.history.live.filter { (_, o) -> o.optLong("u") > 0 && o.optLong("u") - o.optLong("p") > 30_000 && o.optLong("p") > 10_000 }
        .mapNotNull { (id, o) -> Catalog.find(id)?.let { it to o } }.take(10)
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Row(
                Modifier.statusBarsPadding().padding(16.dp, 12.dp, 16.dp, 4.dp).fillMaxWidth().height(56.dp).clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh).clickable(role = Role.Button) { Nav.go(Screen.Search) }.padding(start = 16.dp, end = 6.dp),
                Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
            ) {
                Ic(R.drawable.ic_search)
                Text("Tìm kênh, phim", Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Box(
                    Modifier.size(44.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary)
                        .clickable(role = Role.Button, onClickLabel = "Tài khoản") { Nav.go(if (Store.loggedIn) Screen.Account else Screen.Login) }, Alignment.Center,
                ) {
                    if (Store.loggedIn) Text(Store.userName.take(1).uppercase(), color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Medium)
                    else Ic(R.drawable.ic_user, "Đăng nhập", tint = MaterialTheme.colorScheme.onPrimary)
                }
            }
        }
        if (Catalog.loading) item { LinearProgressIndicator(Modifier.fillMaxWidth().padding(16.dp, 6.dp)) }
        cfg.notice?.let { n -> item { Notice(n) } }
        if (Catalog.ready && Store.sourceList.isEmpty() && Store.files.isEmpty()) item {
            Empty(R.drawable.ic_list_video, "Thêm nguồn đầu tiên", "App không kèm sẵn kênh hay phim. Dán đường dẫn M3U, nhập tài khoản Xtream hoặc chọn video trong máy.", "Thêm nguồn") { Nav.go(Screen.EditSource(null)) }
        }
        for (b in cfg.blocks) when (b) {
            "car" -> if (cfg.on("car")) item {
                Row(
                    Modifier.padding(16.dp, 8.dp).fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(LocalRadius.current.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer).clickable(role = Role.Button) { Nav.go(Screen.Car) }.padding(horizontal = 16.dp),
                    Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
                ) {
                    val c = MaterialTheme.colorScheme.onPrimaryContainer
                    Ic(R.drawable.ic_car, tint = c)
                    Text("Mở chế độ xe", Modifier.weight(1f), color = c, fontWeight = FontWeight.Medium)
                    Ic(R.drawable.ic_chevron_right, size = 22.dp, tint = c)
                }
            }
            "resume" -> if (resume.isNotEmpty()) {
                item { SectionTitle("Xem tiếp") }
                item { LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) { items(resume, key = { it.first.id }) { (c, o) -> ResumeCard(c, o) } } }
            }
            "fav" -> if (favs.isNotEmpty()) {
                item { SectionTitle("Yêu thích", if (favs.size > 8) "Xem hết" else null) { Nav.go(Screen.Library) } }
                item {
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(favs.take(20), key = { it.id }) { c ->
                            Column(Modifier.width(80.dp).clip(MaterialTheme.shapes.medium).clickable(role = Role.Button) { Nav.play(c, favs) }, Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
                                Logo(c.name, c.logo, Modifier.fillMaxWidth().height(62.dp), 16.dp, 19)
                                Text(c.name, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
            "live" -> if (lives.isNotEmpty()) {
                item { SectionTitle("Kênh trực tiếp", "Xem hết") { Nav.go(Screen.Live) } }
                items(lives, key = { "l" + it.id }) { c -> Box(Modifier.padding(horizontal = 8.dp)) { ChannelRow(c, c.group) { Nav.play(c, liveChannels()) } } }
            }
            "movies" -> if (movies.isNotEmpty()) {
                item { SectionTitle("Phim", "Xem hết") { Nav.go(Screen.Movies(null)) } }
                item { LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) { items(movies, key = { it.id }) { c -> Poster(c, Modifier.width(112.dp)) { Nav.play(c, listOf(c)) } } } }
            }
            "local" -> if (cfg.on("local") && Store.files.isNotEmpty()) {
                item { SectionTitle("Video trong máy") }
                items(Store.files.take(4), key = { "f" + it.id }) { c -> Box(Modifier.padding(horizontal = 8.dp)) { ChannelRow(c, "Trong máy") { Nav.play(c, Store.files) } } }
            }
        }
    }
}

@Composable
private fun Notice(n: JSONObject) {
    val ctx = LocalContext.current
    val url = n.text("url")
    Row(
        Modifier.padding(16.dp, 8.dp).fillMaxWidth().clip(RoundedCornerShape(LocalRadius.current.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(enabled = url.startsWith("http"), role = Role.Button) { runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } }.padding(16.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) { Ic(R.drawable.ic_megaphone); Text(n.text("text"), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium) }
}

@Composable
private fun ResumeCard(c: Channel, o: JSONObject) {
    val p = o.optLong("p"); val u = o.optLong("u").coerceAtLeast(1)
    Column(Modifier.width(240.dp).clip(RoundedCornerShape(LocalRadius.current.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).clickable(role = Role.Button) { Nav.play(c, listOf(c)) }) {
        Logo(c.name, c.logo, Modifier.fillMaxWidth().height(110.dp), 0.dp, 28)
        LinearProgressIndicator({ p.toFloat() / u }, Modifier.fillMaxWidth(), drawStopIndicator = {})
        Column(Modifier.padding(14.dp, 10.dp)) {
            Text(c.name, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("Còn ${((u - p) / 60_000).coerceAtLeast(1)} phút", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun Poster(c: Channel, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(modifier.clip(MaterialTheme.shapes.medium).clickable(role = Role.Button, onClick = onClick), Arrangement.spacedBy(6.dp)) {
        Logo(c.name, c.logo, Modifier.fillMaxWidth().aspectRatio(.68f), 16.dp, 24)
        Text(c.name, style = MaterialTheme.typography.labelMedium, maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun GroupChips(groups: List<String>, sel: String?, onPick: (String?) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Chip("Tất cả", sel == null) { onPick(null) } }
        items(groups) { g -> Chip(g, g == sel) { onPick(g) } }
    }
}

@Composable
fun LiveScreen() {
    var group by rememberSaveable { mutableStateOf<String?>(null) }
    var src by rememberSaveable { mutableStateOf<String?>(null) }
    val all by remember { derivedStateOf { liveChannels() } }
    val inSrc = remember(all, src) { if (src == null) all else all.filter { it.sourceId == src } }
    val groups = remember(inSrc) { inSrc.map { it.group }.distinct() }
    val sel = group?.takeIf { it in groups }
    val list = remember(inSrc, sel) { if (sel == null) inSrc else inSrc.filter { it.group == sel } }
    val sources = Store.sourceList
    Column(Modifier.fillMaxSize()) {
        TopBar("Trực tiếp") {
            IconBtn(R.drawable.ic_search, "Tìm kênh") { Nav.go(Screen.Search) }
            IconBtn(R.drawable.ic_plus, "Thêm nguồn") { Nav.go(Screen.EditSource(null)) }
        }
        if (Catalog.loading) LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 16.dp))
        if (sources.size > 1) Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
            Chip("Mọi nguồn", src == null) { src = null }
            sources.forEach { s -> Chip(s.name, src == s.id) { src = s.id } }
        }
        if (groups.size > 1) GroupChips(groups, sel) { group = it }
        if (list.isEmpty() && Catalog.ready && !Catalog.loading) Empty(R.drawable.ic_tv, "Chưa có kênh nào", if (sources.isEmpty()) "Thêm danh sách M3U hoặc tài khoản Xtream để xem kênh." else "Các nguồn của bạn không có kênh trực tiếp, hoặc đang lỗi.", if (sources.isEmpty()) "Thêm nguồn" else "Xem các nguồn") { Nav.go(if (sources.isEmpty()) Screen.EditSource(null) else Screen.Sources) }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(8.dp, 8.dp, 8.dp, 24.dp)) {
            items(list, key = { it.id }) { c -> ChannelRow(c, if (sel == null) c.group else sourceName(c.sourceId), Playback.channel?.id == c.id) { Nav.play(c, list) } }
        }
    }
}

@Composable
fun MoviesScreen(start: String?) {
    var group by rememberSaveable { mutableStateOf(start) }
    val all by remember { derivedStateOf { movieChannels() } }
    val groups = remember(all) { all.map { it.group }.distinct() }
    val list = remember(all, group) { if (group == null) all else all.filter { it.group == group } }
    Column(Modifier.fillMaxSize()) {
        TopBar("Phim", back = true) { IconBtn(R.drawable.ic_search, "Tìm phim") { Nav.go(Screen.Search) } }
        GroupChips(groups, group) { group = it }
        LazyVerticalGrid(GridCells.Adaptive(104.dp), contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 24.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(list, key = { it.id }) { c -> Poster(c) { Nav.play(c, listOf(c)) } }
        }
    }
}

/** Bỏ dấu để gõ "phim xua" vẫn ra "Phim Xưa". */
fun plain(s: String) = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").replace('đ', 'd')

suspend fun search(q: String, limit: Int = 200): List<Channel> = withContext(Dispatchers.Default) {
    val words = plain(q).split(' ').filter { it.isNotBlank() }
    if (words.isEmpty()) emptyList()
    else (Catalog.channels + Store.files).asSequence().filter { c -> val n = plain(c.name); words.all { it in n } }
        .filter { Store.config.on(when (it.kind) { Kind.LIVE -> "live"; Kind.MOVIE -> "movies"; Kind.FILE -> "local" }) }.take(limit).toList()
}

@Composable
fun SearchScreen() {
    var q by rememberSaveable { mutableStateOf("") }
    var res by remember { mutableStateOf<List<Channel>?>(null) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    LaunchedEffect(q) { if (q.isBlank()) res = null else { delay(200); res = search(q) } }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.statusBarsPadding().padding(4.dp, 8.dp, 16.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconBtn(R.drawable.ic_arrow_left, "Quay lại") { Nav.back() }
            Field("Tìm kênh, phim", q, { q = it }, Modifier.weight(1f).focusRequester(focus))
        }
        val r = res
        if (r != null && r.isEmpty()) Empty(R.drawable.ic_search, "Không tìm thấy", "Thử từ ngắn hơn. Gõ không dấu cũng được.")
        LazyColumn(contentPadding = PaddingValues(8.dp, 0.dp, 8.dp, 24.dp)) {
            items(r.orEmpty(), key = { it.id }) { c -> ChannelRow(c, "${c.group}, ${sourceName(c.sourceId)}") { Nav.play(c, if (c.kind == Kind.LIVE) r.orEmpty().filter { it.kind == Kind.LIVE } else listOf(c)) } }
        }
    }
}

@Composable
fun LibraryScreen() {
    var tab by rememberSaveable { mutableStateOf(0) }
    var ask by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        val add = uris.map { u ->
            runCatching { ctx.contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            val name = runCatching {
                ctx.contentResolver.query(u, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
            }.getOrNull() ?: "Video"
            Store.fileChannel(u.toString(), name.substringBeforeLast('.'))
        }
        if (add.isNotEmpty()) Store.saveFiles(add + Store.files)
    }
    Column(Modifier.fillMaxSize()) {
        TopBar("Thư viện") {
            if (tab == 2) IconBtn(R.drawable.ic_plus, "Chọn video") { pick.launch(arrayOf("video/*", "audio/*")) }
            if (tab == 1 && Store.history.live.isNotEmpty()) IconBtn(R.drawable.ic_trash_2, "Xoá lịch sử") { ask = true }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
            Chip("Yêu thích", tab == 0) { tab = 0 }
            Chip("Lịch sử", tab == 1) { tab = 1 }
            if (Store.config.on("local")) Chip("Video trong máy", tab == 2) { tab = 2 }
        }
        when (tab) {
            0 -> favChannels.let { l ->
                if (l.isEmpty()) Empty(R.drawable.ic_heart, "Chưa có mục yêu thích", "Bấm hình trái tim cạnh tên kênh để lưu vào đây. Các kênh này cũng hiện trong chế độ xe.")
                else LazyColumn(contentPadding = PaddingValues(8.dp, 8.dp, 8.dp, 24.dp)) { items(l, key = { it.id }) { c -> ChannelRow(c, c.group) { Nav.play(c, l) } } }
            }
            1 -> Store.history.live.mapNotNull { (id, o) -> Catalog.find(id)?.let { it to o } }.let { l ->
                if (l.isEmpty()) Empty(R.drawable.ic_history, "Chưa xem gì", "Kênh và phim bạn đã mở sẽ hiện ở đây.")
                else LazyColumn(contentPadding = PaddingValues(8.dp, 8.dp, 8.dp, 24.dp)) {
                    items(l, key = { it.first.id }) { (c, o) ->
                        val left = o.optLong("u") - o.optLong("p")
                        ChannelRow(c, if (o.optLong("u") > 0) (if (left < 30_000) "Đã xem hết" else "Còn ${(left / 60_000).coerceAtLeast(1)} phút") else c.group) { Nav.play(c, listOf(c)) }
                    }
                }
            }
            else -> Store.files.let { l ->
                if (l.isEmpty()) Empty(R.drawable.ic_smartphone, "Chưa chọn video nào", "Chọn video có sẵn trong máy để xem không cần mạng.", "Chọn video") { pick.launch(arrayOf("video/*", "audio/*")) }
                else LazyColumn(contentPadding = PaddingValues(8.dp, 8.dp, 8.dp, 24.dp)) {
                    items(l, key = { it.id }) { c ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.weight(1f)) { ChannelRow(c, "Trong máy") { Nav.play(c, l) } }
                            IconBtn(R.drawable.ic_x, "Bỏ ${c.name} khỏi danh sách", size = 20.dp) { Store.saveFiles(Store.files.filter { it.id != c.id }) }
                        }
                    }
                    item { Text("Bỏ khỏi danh sách không xoá tệp gốc.", Modifier.fillMaxWidth().padding(16.dp), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center) }
                }
            }
        }
    }
    if (ask) AlertDialog({ ask = false }, { TextButton({ Store.history.remove(Store.history.live.map { it.first }); ask = false }) { Text("Xoá") } }, dismissButton = { TextButton({ ask = false }) { Text("Giữ lại") } },
        title = { Text("Xoá lịch sử xem?") }, text = { Text("Lịch sử trên các máy khác cùng tài khoản cũng bị xoá.") })
}
