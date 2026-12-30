package vn.ancarauto.app

import android.app.Application
import android.content.Context
import java.io.File

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        ctx = this
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            // Ghi lại dòng lỗi đầu tiên trong code của app; lần mở sau gửi về trang Theo dõi
            runCatching {
                val at = e.stackTrace.firstOrNull { it.className.startsWith(BuildConfig.APPLICATION_ID) }
                crashFile().writeText("${e.javaClass.simpleName}: ${e.message.orEmpty().take(90)} (${at?.fileName}:${at?.lineNumber})")
            }
            prev?.uncaughtException(t, e)
        }
        Store.init(this)
        Catalog.init(this)
    }

    companion object {
        lateinit var ctx: Context private set
        private fun crashFile() = File(ctx.filesDir, "crash.txt")
        fun takeCrash(): String? = runCatching { crashFile().takeIf { it.exists() }?.readText()?.also { crashFile().delete() } }.getOrNull()
    }
}
