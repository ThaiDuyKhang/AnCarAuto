package vn.ancarauto.app

import android.Manifest
import android.app.PictureInPictureParams
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import kotlinx.coroutines.launch
import vn.ancarauto.app.ui.AccountScreen
import vn.ancarauto.app.ui.AppTheme
import vn.ancarauto.app.ui.CarScreen
import vn.ancarauto.app.ui.EditSourceScreen
import vn.ancarauto.app.ui.Empty
import vn.ancarauto.app.ui.HomeScreen
import vn.ancarauto.app.ui.Ic
import vn.ancarauto.app.ui.IconBtn
import vn.ancarauto.app.ui.LibraryScreen
import vn.ancarauto.app.ui.LiveScreen
import vn.ancarauto.app.ui.LoginScreen
import vn.ancarauto.app.ui.Logo
import vn.ancarauto.app.ui.MoviesScreen
import vn.ancarauto.app.ui.PlayerScreen
import vn.ancarauto.app.ui.SearchScreen
import vn.ancarauto.app.ui.SettingsScreen
import vn.ancarauto.app.ui.SourcesScreen
import vn.ancarauto.app.ui.isDark

class MainActivity : ComponentActivity() {
    private val askNotify = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        Cloud.start()
        setContent { AppTheme { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { Root() } } }
    }

    /** Hỏi quyền thông báo khi bắt đầu phát lần đầu, lúc đó mới cần nút điều khiển trên màn hình khoá. */
    fun askNotification() {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) askNotify.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun canPip() = packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)

    fun enterPip() {
        if (canPip()) runCatching { enterPictureInPictureMode(PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).build()) }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (Nav.top == Screen.Player && Playback.isPlaying && Store.config.on("pip") && Store.flag("pip", true)) enterPip()
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        inPip = isInPictureInPictureMode
    }

    override fun onStart() { super.onStart(); visible = true }

    override fun onResume() { super.onResume(); Updater.install(this) }

    override fun onStop() {
        super.onStop()
        visible = false
        // Đóng cửa sổ nhỏ hoặc không cho nghe nền thì dừng phát
        if (inPip || !Store.config.on("background") || !Store.flag("bg", true)) if (Playback.channel != null) Playback.pause()
        if (Store.tables.any { it.dirty.isNotEmpty() }) Cloud.scope.launch { Cloud.sync() }
    }

    companion object {
        var visible = false; private set
        var inPip by mutableStateOf(false); private set
    }
}

@Composable
private fun Root() {
    val cfg = Store.config; val top = Nav.top; val dark = isDark(); val view = LocalView.current
    val act = LocalContext.current as MainActivity
    val full = top == Screen.Player || top == Screen.Car
    LaunchedEffect(dark, full) { WindowCompat.getInsetsController(act.window, view).apply { isAppearanceLightStatusBars = !dark && !full; isAppearanceLightNavigationBars = !dark && !full } }
    LaunchedEffect(Playback.channel != null) { if (Playback.channel != null) act.askNotification() }
    LaunchedEffect(cfg.on("maintenance")) { if (cfg.on("maintenance") && Playback.channel != null) Playback.stop() }
    if (cfg.on("maintenance")) {
        Box(Modifier.fillMaxSize(), Alignment.Center) { val s = rememberCoroutineScope(); Empty(R.drawable.ic_refresh_cw, "Đang bảo trì", "App tạm dừng để nâng cấp. Mời bạn quay lại sau.", "Thử lại") { s.launch { Cloud.loadConfig() } } }
        return
    }
    if (!Store.loggedIn && !(Store.guest && cfg.on("guest"))) { LoginScreen(gate = true); UpdatePrompt(); return }
    BackHandler(Nav.canBack) { Nav.back() }
    val holder = rememberSaveableStateHolder()
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) {
            holder.SaveableStateProvider(top.toString()) {
                when (top) {
                    Screen.Home -> HomeScreen()
                    Screen.Live -> LiveScreen()
                    Screen.Library -> LibraryScreen()
                    Screen.Settings -> SettingsScreen()
                    Screen.Player -> PlayerScreen()
                    Screen.Car -> CarScreen()
                    Screen.Search -> SearchScreen()
                    Screen.Sources -> SourcesScreen()
                    Screen.Login -> LoginScreen()
                    Screen.Account -> AccountScreen()
                    is Screen.EditSource -> EditSourceScreen(top.id)
                    is Screen.Movies -> MoviesScreen(top.group)
                }
            }
        }
        if (!full && top != Screen.Login && top !is Screen.EditSource) MiniPlayer()
        if (top in Nav.tabs) NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
            for ((s, icon, label) in listOf(Triple(Screen.Home, R.drawable.ic_house, "Trang chủ"), Triple(Screen.Live, R.drawable.ic_tv, "Trực tiếp"), Triple(Screen.Library, R.drawable.ic_library, "Thư viện"), Triple(Screen.Settings, R.drawable.ic_sliders_horizontal, "Cài đặt"))) {
                if (s == Screen.Live && !cfg.on("live")) continue
                val on = top == s
                NavigationBarItem(on, { Nav.go(s) }, { Ic(icon, tint = if (on) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant) }, label = { Text(label) },
                    colors = NavigationBarItemDefaults.colors(indicatorColor = MaterialTheme.colorScheme.primaryContainer))
            }
        }
    }
    if (!full) UpdatePrompt()
}

@Composable
private fun MiniPlayer() {
    val c = Playback.channel ?: return
    Row(
        Modifier.padding(horizontal = 12.dp, vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.primaryContainer).clickable(role = Role.Button) { Nav.go(Screen.Player) }.padding(8.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        val fg = MaterialTheme.colorScheme.onPrimaryContainer
        Logo(c.name, c.logo, Modifier.size(42.dp), 12.dp, 12)
        Text(c.name, Modifier.weight(1f), color = fg, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        IconBtn(if (Playback.isPlaying) R.drawable.ic_pause_fill else R.drawable.ic_play_fill, if (Playback.isPlaying) "Tạm dừng" else "Phát", tint = fg) { Playback.toggle() }
        IconBtn(R.drawable.ic_x, "Tắt", tint = fg) { Playback.stop() }
    }
}

@Composable
private fun UpdatePrompt() {
    val a = Updater.available(manual = false) ?: return
    val forced = Updater.forced()
    if (Updater.dismissed && !forced) return
    val ctx = LocalContext.current; val s = rememberCoroutineScope()
    AlertDialog(
        { if (!forced) Updater.dismissed = true },
        confirmButton = { TextButton({ s.launch { Updater.run(ctx) } }, enabled = Updater.progress == null) { Text(Updater.progress?.let { "Đang tải $it%" } ?: "Cập nhật") } },
        dismissButton = if (forced) null else ({ TextButton({ Updater.dismissed = true }) { Text("Để sau") } }),
        title = { Text(if (forced) "Cần cập nhật để dùng tiếp" else "Có bản ${a.text("version")}") },
        text = { Text(listOfNotNull(a.text("notes").ifBlank { null }, Updater.error).joinToString("\n\n").ifBlank { "Tải xong, máy sẽ hỏi bạn xác nhận cài." }) },
    )
}
