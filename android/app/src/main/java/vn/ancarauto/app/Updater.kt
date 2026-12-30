package vn.ancarauto.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/** Cập nhật từ trang của bạn: tải APK, so mã SHA-256 do trang admin công bố, rồi mở trình cài của Android. */
object Updater {
    var progress by mutableStateOf<Int?>(null); private set
    var error by mutableStateOf<String?>(null)
    var dismissed by mutableStateOf(false)
    private var ready: File? = null

    /** manual = người dùng tự bấm kiểm tra: bỏ qua phần trăm phát hành và công tắc thông báo. */
    fun available(manual: Boolean): JSONObject? {
        val a = Store.config.apk ?: return null
        if (a.optInt("code") <= BuildConfig.VERSION_CODE) return null
        if (manual || forced()) return a
        val bucket = Store.deviceId.take(6).toInt(16) % 100
        return a.takeIf { it.optBoolean("notify", true) && bucket < it.optInt("rollout", 100) }
    }

    fun forced(): Boolean = (Store.config.apk?.optInt("minCode") ?: 0) > BuildConfig.VERSION_CODE

    suspend fun run(ctx: Context) {
        val a = Store.config.apk ?: return
        if (progress != null) return
        error = null; progress = 0
        try {
            val f = withContext(Dispatchers.IO) {
                val dir = File(ctx.cacheDir, "apk").apply { deleteRecursively(); mkdirs() }
                val out = File(dir, "AnCarAuto-${a.optInt("code")}.apk"); val md = MessageDigest.getInstance("SHA-256")
                val c = Net.open(a.text("url"))
                try {
                    if (c.url.protocol != "https") throw IOException("Đường dẫn tải không an toàn")
                    val total = c.contentLengthLong; var done = 0L; val buf = ByteArray(64 * 1024)
                    c.inputStream.use { i ->
                        out.outputStream().use { o ->
                            while (true) {
                                ensureActive()
                                val n = i.read(buf); if (n < 0) break
                                o.write(buf, 0, n); md.update(buf, 0, n); done += n
                                if (total > 0) progress = (done * 100 / total).toInt()
                            }
                        }
                    }
                } finally { c.disconnect() }
                if (Crypto.hex(md.digest()) != a.text("sha256")) { out.delete(); throw IOException("Tệp tải về không khớp mã kiểm tra nên không được cài") }
                out
            }
            ready = f
            install(ctx)
        } catch (e: Exception) { error = e.message ?: "Tải không được" } finally { progress = null }
    }

    /** Gọi lại khi quay về app sau khi bật quyền cài. */
    fun install(ctx: Context) {
        val f = ready?.takeIf { it.exists() } ?: return
        if (!ctx.packageManager.canRequestPackageInstalls()) {
            runCatching { ctx.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))) }
            return
        }
        ready = null
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW).setDataAndType(FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f), "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
        )
    }
}
