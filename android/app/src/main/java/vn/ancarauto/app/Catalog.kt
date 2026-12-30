package vn.ancarauto.app

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException

/** Tải và giữ danh sách kênh của mọi nguồn. Bản tải về lưu trong máy, 12 giờ mới tải lại. */
object Catalog {
    var channels by mutableStateOf<List<Channel>>(emptyList()); private set
    var loading by mutableStateOf(false); private set
    var ready by mutableStateOf(false); private set
    var errors by mutableStateOf<Map<String, String>>(emptyMap()); private set
    private var byId: Map<String, Channel> = emptyMap()
    private lateinit var dir: File
    private var again = false
    private const val FRESH = 12 * 3600_000L

    fun init(ctx: Context) { dir = File(ctx.filesDir, "sources").apply { mkdirs() } }

    fun find(id: String): Channel? = byId[id] ?: Store.files.firstOrNull { it.id == id }
    fun count(sourceId: String) = channels.count { it.sourceId == sourceId }
    fun forget(sourceId: String) { dir.listFiles { f -> f.name.startsWith("$sourceId.") }?.forEach { it.delete() } }

    /** Gọi trên luồng chính. Đang tải mà gọi thêm thì tải lại một lượt nữa khi xong. */
    suspend fun refresh(force: Boolean = false) {
        if (loading) { again = true; return }
        loading = true
        try {
            do {
                again = false
                val list = Store.sourceList
                val got = LinkedHashMap<String, List<Channel>>(); val err = HashMap<String, String>()
                if (!ready) show(list, got.apply { putAll(withContext(Dispatchers.Default) { list.associate { it.id to cached(it) } }) })
                for (s in list) {
                    try { got[s.id] = load(s, force) }
                    catch (e: CancellationException) { throw e }
                    catch (e: Exception) { err[s.id] = message(e); got[s.id] = withContext(Dispatchers.Default) { cached(s) } }
                }
                show(list, got); errors = err; ready = true
            } while (again)
        } finally { loading = false; ready = true }
    }

    private fun show(list: List<Source>, got: Map<String, List<Channel>>) {
        channels = list.flatMap { got[it.id].orEmpty() }
        byId = channels.associateBy { it.id }
    }

    fun message(e: Exception) = when (e) {
        is java.net.UnknownHostException -> "Không tìm thấy máy chủ của nguồn"
        is java.net.SocketTimeoutException -> "Nguồn trả lời quá chậm"
        is javax.net.ssl.SSLException -> "Kết nối bảo mật tới nguồn bị lỗi"
        is IOException, is IllegalStateException -> e.message ?: "Không tải được nguồn"
        else -> "Không đọc được nguồn"
    }

    private fun parts(s: Source) = if (s.type == "xtream")
        listOf("get_live_categories", "get_live_streams", "get_vod_categories", "get_vod_streams") else listOf("m3u")

    private fun file(s: Source, part: String) = File(dir, "${s.id}.${sha1(s.url + s.user + s.pass)}.$part")

    private fun cached(s: Source): List<Channel> = runCatching {
        val f = parts(s).map { file(s, it) }
        if (!f[0].exists()) emptyList() else build(s, f.map { if (it.exists()) it.readText() else "[]" })
    }.getOrDefault(emptyList())

    /** Tải thử một nguồn. Nguồn hỏng hoặc rỗng thì ném lỗi có lời giải thích. */
    suspend fun load(s: Source, force: Boolean): List<Channel> {
        val first = file(s, parts(s)[0])
        if (!force && first.exists() && System.currentTimeMillis() - first.lastModified() < FRESH) {
            val c = withContext(Dispatchers.Default) { cached(s) }
            if (c.isNotEmpty()) return c
        }
        val texts = if (s.type == "xtream") {
            val info = runCatching { JSONObject(Net.text(xtreamApi(s, ""))) }.getOrElse { if (it is IOException) throw it else throw IOException("Địa chỉ này không phải máy chủ Xtream") }
            if (info.optJSONObject("user_info")?.optInt("auth", 1) == 0) throw IOException("Tên hoặc mật khẩu Xtream chưa đúng")
            parts(s).mapIndexed { i, a -> runCatching { Net.text(xtreamApi(s, "&action=$a")) }.getOrElse { if (i < 2) throw it else "[]" } }
        } else listOf(Net.text(s.url))
        val list = withContext(Dispatchers.Default) { build(s, texts) }
        if (list.isEmpty()) throw IOException("Không thấy kênh nào trong nguồn này")
        withContext(Dispatchers.IO) {
            forget(s.id)
            parts(s).forEachIndexed { i, a -> file(s, a).writeText(texts[i]) }
        }
        return list
    }

    private fun build(s: Source, t: List<String>): List<Channel> =
        if (s.type == "xtream") xtream(s, t) else M3u.parse(t[0], s.id)

    // ---------------- Xtream ----------------
    fun xtreamBase(url: String): String {
        val u = Uri.parse(if (url.startsWith("http", true)) url.trim() else "http://${url.trim()}")
        return "${u.scheme}://${u.encodedAuthority}"
    }

    private fun xtreamApi(s: Source, rest: String) =
        "${xtreamBase(s.url)}/player_api.php?username=${Uri.encode(s.user)}&password=${Uri.encode(s.pass)}$rest"

    private fun xtream(s: Source, t: List<String>): List<Channel> {
        val a = t.map { runCatching { JSONArray(it) }.getOrDefault(JSONArray()).objects() }
        val base = xtreamBase(s.url); val auth = "${Uri.encode(s.user)}/${Uri.encode(s.pass)}"
        val live = a[0].associate { it.text("category_id") to it.text("category_name") }
        val vod = a[2].associate { it.text("category_id") to it.text("category_name") }
        return a[1].map { o ->
            val id = o.text("stream_id")
            Channel("${s.id}-l$id", s.id, o.text("name"), o.text("stream_icon"), live[o.text("category_id")] ?: "Khác", Kind.LIVE,
                listOf(Stream("$base/live/$auth/$id.m3u8"), Stream("$base/live/$auth/$id.ts")))
        } + a[3].map { o ->
            val id = o.text("stream_id"); val ext = o.text("container_extension").ifBlank { "mp4" }
            Channel("${s.id}-v$id", s.id, o.text("name"), o.text("stream_icon"), vod[o.text("category_id")] ?: "Phim", Kind.MOVIE,
                listOf(Stream("$base/movie/$auth/$id.$ext")))
        }
    }
}
