package vn.ancarauto.app

import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

enum class Kind { LIVE, MOVIE, FILE }

/** Một địa chỉ phát. Có nguồn bắt buộc gửi kèm Referer hoặc User-Agent. */
data class Stream(val url: String, val referer: String = "", val userAgent: String = "")

data class Channel(
    val id: String,
    val sourceId: String,
    val name: String,
    val logo: String,
    val group: String,
    val kind: Kind,
    val streams: List<Stream>,
)

data class Source(
    val id: String,
    val type: String, // m3u | xtream
    val name: String,
    val url: String,
    val user: String = "",
    val pass: String = "",
) {
    fun json(): JSONObject = JSONObject().put("type", type).put("name", name).put("url", url).put("user", user).put("pass", pass)

    companion object {
        fun of(id: String, o: JSONObject) =
            Source(id, o.optString("type", "m3u"), o.optString("name"), o.optString("url"), o.optString("user"), o.optString("pass"))
    }
}

fun sha1(s: String): String =
    MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }.take(20)

fun JSONArray.objects(): List<JSONObject> = (0 until length()).mapNotNull { optJSONObject(it) }

/** org.json trả về chữ "null" khi trường là null; hàm này trả về chuỗi rỗng. */
fun JSONObject.text(key: String): String = if (isNull(key)) "" else optString(key)
