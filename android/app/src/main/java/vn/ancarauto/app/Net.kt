package vn.ancarauto.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

class ApiError(val status: Int, message: String) : Exception(message)

object Net {
    const val UA = "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"
    private const val MAX = 80 * 1024 * 1024

    /** Mở kết nối GET, tự theo chuyển hướng cả giữa http và https (HttpURLConnection không làm việc này). */
    fun open(start: String): HttpURLConnection {
        var url = URL(start)
        repeat(6) {
            val c = url.openConnection() as HttpURLConnection
            c.connectTimeout = 15_000
            c.readTimeout = 40_000
            c.instanceFollowRedirects = false
            c.setRequestProperty("User-Agent", UA)
            val code = c.responseCode
            if (code in 300..399) {
                val to = c.getHeaderField("Location") ?: throw IOException("Máy chủ chuyển hướng sai")
                c.disconnect()
                url = URL(url, to)
                if (url.protocol != "http" && url.protocol != "https") throw IOException("Máy chủ chuyển hướng sai")
            } else {
                if (code !in 200..299) { c.disconnect(); throw IOException(httpMessage(code)) }
                return c
            }
        }
        throw IOException("Máy chủ chuyển hướng quá nhiều lần")
    }

    fun httpMessage(code: Int) = when (code) {
        401, 403 -> "Nguồn từ chối truy cập (mã $code)"
        404 -> "Không thấy danh sách ở địa chỉ này (mã 404)"
        in 500..599 -> "Máy chủ nguồn đang lỗi (mã $code)"
        else -> "Nguồn trả về mã $code"
    }

    suspend fun text(url: String): String = withContext(Dispatchers.IO) {
        val c = open(url)
        try { c.inputStream.use { read(it) } } finally { c.disconnect() }
    }

    private fun read(s: InputStream): String {
        val out = ByteArrayOutputStream(); val buf = ByteArray(64 * 1024)
        while (true) {
            val n = s.read(buf); if (n < 0) break
            out.write(buf, 0, n)
            if (out.size() > MAX) throw IOException("Danh sách quá lớn (trên 80 MB)")
        }
        return out.toString("UTF-8")
    }

    /** Gọi máy chủ AnCarAuto. body = null là GET. */
    suspend fun api(path: String, body: JSONObject? = null, token: String = Store.token): JSONObject = withContext(Dispatchers.IO) {
        val c = URL(BuildConfig.API + path).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 12_000
            c.readTimeout = 20_000
            c.instanceFollowRedirects = false
            if (token.isNotEmpty()) c.setRequestProperty("Authorization", "Bearer $token")
            if (body != null) {
                c.requestMethod = "POST"
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json")
                c.outputStream.use { it.write(body.toString().toByteArray()) }
            }
            val code = c.responseCode
            val text = (if (code in 200..299) c.inputStream else c.errorStream)?.use { read(it) }.orEmpty()
            val json = runCatching { JSONObject(text) }.getOrNull()
            if (code !in 200..299) throw ApiError(code, json?.text("error")?.ifBlank { null } ?: "Máy chủ trả về mã $code")
            json ?: throw ApiError(code, "Máy chủ trả về dữ liệu lạ")
        } catch (e: IOException) {
            throw ApiError(0, "Không kết nối được máy chủ. Hãy kiểm tra mạng.")
        } finally {
            c.disconnect()
        }
    }
}
