package vn.ancarauto.app.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import vn.ancarauto.app.BuildConfig
import vn.ancarauto.app.Catalog
import vn.ancarauto.app.Cloud
import vn.ancarauto.app.Crypto
import vn.ancarauto.app.Nav
import vn.ancarauto.app.R
import vn.ancarauto.app.Screen
import vn.ancarauto.app.Source
import vn.ancarauto.app.Store
import vn.ancarauto.app.Updater
import vn.ancarauto.app.text
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun BigButton(text: String, busy: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    Button(onClick, Modifier.fillMaxWidth().height(52.dp), enabled = enabled && !busy) {
        if (busy) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.5.dp) else Text(text, fontSize = 16.sp)
    }
}

@Composable
fun ErrorText(text: String?) { if (text != null) Text(text, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }

@Composable
fun LoginScreen(gate: Boolean = false) {
    val cfg = Store.config; val scope = rememberCoroutineScope()
    var creating by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf(Store.email) }
    var pw by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    var forgot by remember { mutableStateOf(false) }
    val hide = LocalSoftwareKeyboardController.current
    fun submit() {
        if (busy || email.isBlank() || pw.isEmpty()) return
        hide?.hide()
        if (creating && pw.length < 8) { err = "Mật khẩu cần ít nhất 8 ký tự"; return }
        busy = true; err = null
        scope.launch {
            try { Cloud.signIn(email, pw, if (creating) name else null); if (!gate) Nav.reset() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { err = e.message ?: "Không đăng nhập được" } finally { busy = false }
        }
    }
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(24.dp, 12.dp, 24.dp, 24.dp), Arrangement.spacedBy(16.dp)) {
        if (!gate) Box(Modifier.padding(start = 0.dp)) { IconBtn(R.drawable.ic_arrow_left, "Quay lại") { Nav.back() } }
        Box(Modifier.padding(top = if (gate) 48.dp else 4.dp).size(64.dp).clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.primary), Alignment.Center) { Ic(R.drawable.ic_play_fill, size = 30.dp, tint = MaterialTheme.colorScheme.onPrimary) }
        Text(if (creating) "Tạo tài khoản" else "Chào bạn trở lại", style = MaterialTheme.typography.headlineMedium)
        Text("Đăng nhập để giữ nguồn, kênh yêu thích, lịch sử và cài đặt trên mọi máy.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (creating) Field("Tên của bạn", name, { name = it })
        Field("Email", email, { email = it }, keyboard = KeyboardType.Email)
        Field("Mật khẩu", pw, { pw = it }, secret = true, onDone = { submit() })
        if (creating) Text("Ít nhất 8 ký tự. Nguồn phát được mã hoá bằng mật khẩu này, máy chủ không đọc được, nên hãy nhớ kỹ.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        ErrorText(err)
        BigButton(if (creating) "Tạo tài khoản" else "Đăng nhập", busy, email.isNotBlank() && pw.isNotEmpty()) { submit() }
        if (cfg.on("register")) OutlinedButton({ creating = !creating; err = null }, Modifier.fillMaxWidth().height(52.dp), colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface)) { Text(if (creating) "Tôi đã có tài khoản" else "Tạo tài khoản mới") }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            if (!creating) TextButton({ forgot = true }) { Text("Quên mật khẩu?", color = LocalAccent.current) }
            if (gate && cfg.on("guest")) TextButton({ Store.asGuest() }) { Text("Dùng không cần tài khoản", color = LocalAccent.current) }
        }
    }
    if (forgot) AlertDialog({ forgot = false }, { TextButton({ forgot = false }) { Text("Đã hiểu") } }, title = { Text("Quên mật khẩu") },
        text = { Text("Mật khẩu không lưu ở máy chủ nên không gửi lại qua email được. " + if (cfg.supportEmail.isNotBlank()) "Hãy gửi email tới ${cfg.supportEmail} để được đặt lại." else "Hãy liên hệ người quản trị để được đặt lại.") })
}

@Composable
fun AccountScreen() {
    val scope = rememberCoroutineScope()
    var dlg by remember { mutableStateOf("") }
    var a by remember { mutableStateOf("") }; var b by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }; var err by remember { mutableStateOf<String?>(null) }
    var msg by remember { mutableStateOf<String?>(null) }
    if (!Store.loggedIn) { LoginScreen(); return }
    fun act(f: suspend () -> Unit) {
        busy = true; err = null
        scope.launch { try { f(); dlg = "" } catch (e: CancellationException) { throw e } catch (e: Exception) { err = e.message } finally { busy = false } }
    }
    Column(Modifier.fillMaxSize()) {
        TopBar("Tài khoản", back = true)
        Row(Modifier.padding(16.dp).fillMaxWidth().clip(RoundedCornerShape(LocalRadius.current.dp)).background(MaterialTheme.colorScheme.primaryContainer).padding(16.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            Box(Modifier.size(52.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary), Alignment.Center) { Text(Store.userName.take(1).uppercase(), color = MaterialTheme.colorScheme.onPrimary, fontSize = 20.sp) }
            Column { Text(Store.userName, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onPrimaryContainer); Text(Store.email, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer) }
        }
        SetRow(R.drawable.ic_refresh_cw, "Đồng bộ ngay", msg ?: if (Store.lastSync > 0) "Lần cuối ${SimpleDateFormat("HH:mm dd/MM", Locale.US).format(Date(Store.lastSync))}" else "Chưa đồng bộ", chevron = false) {
            msg = "Đang đồng bộ…"; scope.launch { msg = Cloud.sync() }
        }
        SetRow(R.drawable.ic_key_round, "Đổi mật khẩu", "Các máy khác sẽ bị đăng xuất") { a = ""; b = ""; err = null; dlg = "pw" }
        SetRow(R.drawable.ic_log_out, "Đăng xuất", "Xoá nguồn và lịch sử khỏi máy này") { err = null; dlg = "out" }
        SetRow(R.drawable.ic_trash_2, "Xoá tài khoản", "Xoá hẳn dữ liệu trên máy chủ") { a = ""; err = null; dlg = "del" }
    }
    if (dlg.isNotEmpty()) AlertDialog(
        { if (!busy) dlg = "" },
        confirmButton = {
            TextButton({
                when (dlg) {
                    "pw" -> if (b.length < 8) err = "Mật khẩu mới cần ít nhất 8 ký tự" else act { Cloud.changePassword(a, b) }
                    "out" -> act { Cloud.signOut(); Nav.reset() }
                    else -> act { Cloud.deleteAccount(a); Nav.reset() }
                }
            }, enabled = !busy) { Text(when { busy -> "Đang làm…"; dlg == "pw" -> "Đổi"; dlg == "out" -> "Đăng xuất"; else -> "Xoá hẳn" }) }
        },
        dismissButton = { TextButton({ dlg = "" }, enabled = !busy) { Text("Đóng") } },
        title = { Text(when (dlg) { "pw" -> "Đổi mật khẩu"; "out" -> "Đăng xuất?"; else -> "Xoá tài khoản?" }) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when (dlg) {
                    "pw" -> { Field("Mật khẩu hiện tại", a, { a = it }, secret = true); Field("Mật khẩu mới", b, { b = it }, secret = true) }
                    "out" -> Text("Dữ liệu đã đồng bộ vẫn còn trong tài khoản, đăng nhập lại là có.")
                    else -> { Text("Nguồn, yêu thích, lịch sử và cài đặt trong tài khoản sẽ mất hẳn."); Field("Mật khẩu", a, { a = it }, secret = true) }
                }
                ErrorText(err)
            }
        },
    )
}

@Composable
fun SourcesScreen() {
    val scope = rememberCoroutineScope()
    var del by remember { mutableStateOf<Source?>(null) }
    Column(Modifier.fillMaxSize()) {
        TopBar("Nguồn phát", back = true) {
            IconBtn(R.drawable.ic_refresh_cw, "Tải lại mọi nguồn") { Cloud.scope.launch { Catalog.refresh(force = true) } }
            IconBtn(R.drawable.ic_plus, "Thêm nguồn") { Nav.go(Screen.EditSource(null)) }
        }
        if (Catalog.loading) LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 16.dp))
        val list = Store.sourceList
        if (list.isEmpty()) Empty(R.drawable.ic_server, "Chưa có nguồn nào", "Thêm danh sách M3U hoặc tài khoản Xtream của bạn.", "Thêm nguồn") { Nav.go(Screen.EditSource(null)) }
        Column(Modifier.verticalScroll(rememberScrollState())) {
            for (s in list) Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { Nav.go(Screen.EditSource(s.id)) }.padding(20.dp, 10.dp, 8.dp, 10.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                Ic(if (s.type == "xtream") R.drawable.ic_key_round else R.drawable.ic_list_video)
                Column(Modifier.weight(1f)) {
                    Text(s.name, style = MaterialTheme.typography.bodyLarge)
                    val e = Catalog.errors[s.id]
                    Text(e ?: "${Catalog.count(s.id)} kênh và phim", style = MaterialTheme.typography.bodySmall, color = if (e != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconBtn(R.drawable.ic_trash_2, "Xoá ${s.name}", size = 22.dp) { del = s }
            }
        }
    }
    del?.let { s ->
        AlertDialog({ del = null }, { TextButton({ Store.sources.remove(listOf(s.id)); Catalog.forget(s.id); del = null; Cloud.scope.launch { Catalog.refresh() } }) { Text("Xoá") } }, dismissButton = { TextButton({ del = null }) { Text("Giữ lại") } },
            title = { Text("Xoá ${s.name}?") }, text = { Text("Kênh của nguồn này biến mất khỏi app và khỏi các máy khác cùng tài khoản.") })
    }
}

@Composable
private fun TypeCard(icon: Int, text: String, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.heightIn(min = 84.dp).clip(RoundedCornerShape(16.dp)).background(if (on) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface)
            .border(if (on) 2.dp else 1.dp, if (on) LocalAccent.current else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp)).clickable(role = Role.RadioButton, onClick = onClick).padding(8.dp),
        Arrangement.spacedBy(8.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
    ) { Ic(icon, tint = if (on) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant); Text(text, style = MaterialTheme.typography.labelLarge, color = if (on) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface) }
}

@Composable
fun EditSourceScreen(id: String?) {
    val old = remember(id) { id?.let { i -> Store.sources[i]?.let { Source.of(i, it) } } }
    var type by rememberSaveable { mutableStateOf(old?.type ?: "m3u") }
    var name by rememberSaveable { mutableStateOf(old?.name ?: "") }
    var url by rememberSaveable { mutableStateOf(old?.url ?: "") }
    var user by rememberSaveable { mutableStateOf(old?.user ?: "") }
    var pass by rememberSaveable { mutableStateOf(old?.pass ?: "") }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val xtream = type == "xtream"
    Column(Modifier.fillMaxSize().imePadding()) {
        TopBar(if (old == null) "Thêm nguồn" else "Sửa nguồn", back = true)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), Arrangement.spacedBy(16.dp)) {
            if (old == null) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TypeCard(R.drawable.ic_list_video, "M3U", !xtream, Modifier.weight(1f)) { type = "m3u"; err = null }
                if (Store.config.on("xtream")) TypeCard(R.drawable.ic_key_round, "Xtream", xtream, Modifier.weight(1f)) { type = "xtream"; err = null }
                if (Store.config.on("local")) TypeCard(R.drawable.ic_smartphone, "Trong máy", false, Modifier.weight(1f)) { Nav.go(Screen.Library) }
            }
            Field("Tên nguồn", name, { name = it })
            Field(if (xtream) "Địa chỉ máy chủ" else "Đường dẫn M3U", url, { url = it }, keyboard = KeyboardType.Uri, hint = if (xtream) "http://maychu.com:8080" else "https://…/kenh.m3u")
            if (xtream) { Field("Tên đăng nhập", user, { user = it }, keyboard = KeyboardType.Ascii); Field("Mật khẩu", pass, { pass = it }, secret = true) }
            ErrorText(err)
            if (old == null && !xtream && Store.config.suggested.isNotEmpty()) {
                Text("Nguồn gợi ý", style = MaterialTheme.typography.titleMedium)
                for (s in Store.config.suggested) Row(
                    Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(MaterialTheme.colorScheme.surfaceContainerHigh).clickable(role = Role.Button) { name = s.text("name"); url = s.text("url") }.padding(16.dp),
                    Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
                ) { Ic(R.drawable.ic_list_video); Column { Text(s.text("name"), fontWeight = FontWeight.Medium); if (s.text("note").isNotBlank()) Text(s.text("note"), style = MaterialTheme.typography.bodySmall) } }
            }
        }
        Column(Modifier.navigationBarsPadding().padding(16.dp, 8.dp, 16.dp, 16.dp), Arrangement.spacedBy(12.dp)) {
            Text("App không cung cấp kênh hay phim. Hãy dùng nguồn bạn có quyền xem.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            BigButton("Kiểm tra và lưu", busy) {
                val u = url.trim().let { if (it.isNotEmpty() && !it.contains("://")) "http://$it" else it }
                err = when {
                    Uri.parse(u).host.isNullOrBlank() || !(u.startsWith("http://", true) || u.startsWith("https://", true)) -> "Đường dẫn chưa đúng. Hãy dán cả phần http:// hoặc https://"
                    xtream && (user.isBlank() || pass.isBlank()) -> "Cần cả tên đăng nhập và mật khẩu"
                    old == null && Store.sourceList.size >= 30 -> "Tối đa 30 nguồn"
                    else -> null
                }
                if (err != null) return@BigButton
                busy = true
                val s = Source(old?.id ?: Crypto.randomHex(6), type, name.trim().ifBlank { Uri.parse(u).host ?: "Nguồn" }, u, user.trim(), pass.trim())
                scope.launch {
                    try {
                        Catalog.load(s, force = true)
                        Store.sources.put(s.id, s.json())
                        Cloud.scope.launch { Catalog.refresh(); Cloud.sync() }
                        Nav.back()
                    } catch (e: CancellationException) { throw e } catch (e: Exception) { err = Catalog.message(e) } finally { busy = false }
                }
            }
        }
    }
}

@Composable
fun SettingsScreen() {
    val cfg = Store.config; val ctx = LocalContext.current; val scope = rememberCoroutineScope()
    var pick by remember { mutableStateOf("") }
    var info by remember { mutableStateOf<Pair<String, String>?>(null) }
    val themes = listOf("system" to "Theo máy", "light" to "Sáng", "dark" to "Tối"); val fonts = listOf("roboto" to "Roboto", "inter" to "Inter")
    Column(Modifier.fillMaxSize()) {
        TopBar("Cài đặt")
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            Row(
                Modifier.padding(16.dp, 4.dp, 16.dp, 10.dp).fillMaxWidth().clip(RoundedCornerShape(LocalRadius.current.dp)).background(MaterialTheme.colorScheme.primaryContainer)
                    .clickable(role = Role.Button) { Nav.go(if (Store.loggedIn) Screen.Account else Screen.Login) }.padding(16.dp),
                Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
            ) {
                val c = MaterialTheme.colorScheme.onPrimaryContainer
                Box(Modifier.size(52.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary), Alignment.Center) {
                    if (Store.loggedIn) Text(Store.userName.take(1).uppercase(), color = MaterialTheme.colorScheme.onPrimary, fontSize = 20.sp) else Ic(R.drawable.ic_user, tint = MaterialTheme.colorScheme.onPrimary)
                }
                Column(Modifier.weight(1f)) {
                    Text(if (Store.loggedIn) Store.userName else "Đăng nhập", fontWeight = FontWeight.Medium, color = c)
                    Text(if (!Store.loggedIn) "Để giữ dữ liệu trên mọi máy" else if (Store.lastSync > 0) "Đã đồng bộ lúc ${SimpleDateFormat("HH:mm dd/MM", Locale.US).format(Date(Store.lastSync))}" else "Chưa đồng bộ", style = MaterialTheme.typography.bodySmall, color = c)
                }
                Ic(R.drawable.ic_cloud, tint = c)
            }
            SetRow(R.drawable.ic_server, "Nguồn phát", "${Store.sourceList.size} nguồn, ${Catalog.channels.size} kênh và phim") { Nav.go(Screen.Sources) }
            SetRow(R.drawable.ic_palette, "Nền", themes.first { it.first == Store.str("theme", cfg.dark) }.second) { pick = "theme" }
            SetRow(R.drawable.ic_type, "Phông chữ", fonts.first { it.first == Store.str("font", cfg.font) }.second) { pick = "font" }
            if (cfg.on("car")) SetRow(R.drawable.ic_car, "Chế độ xe", "Nút lớn, tự tắt hình khi xe chạy") { Nav.go(Screen.Car) }
            HorizontalDivider(Modifier.padding(20.dp, 6.dp))
            if (cfg.on("pip")) SwitchRow(R.drawable.ic_picture_in_picture_2, "Cửa sổ nhỏ khi rời app", on = Store.flag("pip", true)) { Store.set("pip", it) }
            if (cfg.on("background")) SwitchRow(R.drawable.ic_moon, "Nghe nền khi tắt màn hình", on = Store.flag("bg", true)) { Store.set("bg", it) }
            SwitchRow(R.drawable.ic_list_video, "Tự phát video tiếp theo", on = Store.flag("autonext", false)) { Store.set("autonext", it) }
            HorizontalDivider(Modifier.padding(20.dp, 6.dp))
            val up = Updater.available(manual = true)
            SetRow(R.drawable.ic_download, if (up != null) "Cập nhật lên bản ${up.text("version")}" else "Kiểm tra bản mới", Updater.progress?.let { "Đang tải $it%" } ?: Updater.error ?: "Đang dùng bản ${BuildConfig.VERSION_NAME}", chevron = false) {
                scope.launch { if (up != null) Updater.run(ctx) else { Cloud.loadConfig(); if (Updater.available(true) == null) info = "Đã là bản mới nhất" to "Bạn đang dùng bản ${BuildConfig.VERSION_NAME}." } }
            }
            SetRow(R.drawable.ic_shield_check, "Riêng tư") {
                info = "Riêng tư" to cfg.privacy.ifBlank {
                    "App gửi về máy chủ: loại máy, phiên bản, số phút xem, số lượt phát và nội dung lỗi. App không gửi tên kênh, đường dẫn nguồn hay vị trí.\n\nKhi đăng nhập, nguồn phát được mã hoá bằng mật khẩu của bạn trước khi gửi. Yêu thích và lịch sử được lưu để đồng bộ giữa các máy."
                }
            }
            if (cfg.supportEmail.isNotBlank()) SetRow(R.drawable.ic_mail, "Liên hệ hỗ trợ", cfg.supportEmail) { runCatching { ctx.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:${cfg.supportEmail}"))) } }
        }
    }
    if (pick.isNotEmpty()) AlertDialog({ pick = "" }, { TextButton({ pick = "" }) { Text("Xong") } }, title = { Text(if (pick == "theme") "Nền" else "Phông chữ") }, text = {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((k, l) in if (pick == "theme") themes else fonts) Chip(l, Store.str(pick, if (pick == "theme") cfg.dark else cfg.font) == k) { Store.set(pick, k) }
        }
    })
    info?.let { (t, m) -> AlertDialog({ info = null }, { TextButton({ info = null }) { Text("Đóng") } }, title = { Text(t) }, text = { Text(m, Modifier.verticalScroll(rememberScrollState())) }) }
}
