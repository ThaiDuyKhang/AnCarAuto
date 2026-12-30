package vn.ancarauto.app

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject

/**
 * Bảng đồng bộ: mỗi mục có t (lúc sửa); mục xoá để lại dấu d=1 để máy khác xoá theo.
 * Chỉ dùng trên luồng chính.
 */
class Table(private val prefs: SharedPreferences, val kind: String) {
    var items: Map<String, JSONObject> by mutableStateOf(load())
        private set
    val dirty: MutableSet<String> = HashSet(prefs.getStringSet("dirty_$kind", emptySet()) ?: emptySet())

    private fun load(): Map<String, JSONObject> {
        val o = runCatching { JSONObject(prefs.getString("tb_$kind", "{}") ?: "{}") }.getOrDefault(JSONObject())
        return o.keys().asSequence().associateWith { o.getJSONObject(it) }
    }

    private fun save() {
        val o = JSONObject(); for ((k, v) in items) o.put(k, v)
        prefs.edit().putString("tb_$kind", o.toString()).putStringSet("dirty_$kind", HashSet(dirty)).apply()
    }

    /** Mục còn sống, mới sửa đứng trước. */
    val live: List<Pair<String, JSONObject>>
        get() = items.filter { it.value.optInt("d") == 0 }.toList().sortedByDescending { it.second.optLong("t") }

    operator fun get(id: String): JSONObject? = items[id]?.takeIf { it.optInt("d") == 0 }

    fun put(id: String, o: JSONObject, sync: Boolean = true) {
        items = items + (id to o.put("t", System.currentTimeMillis()))
        if (sync) dirty += id
        save()
    }

    fun remove(ids: Collection<String>) {
        val t = System.currentTimeMillis()
        items = items + ids.associateWith { JSONObject().put("t", t).put("d", 1) }
        dirty += ids
        save()
    }

    fun merge(remote: Map<String, JSONObject>) {
        val newer = remote.filter { (id, v) -> v.optLong("t") > (items[id]?.optLong("t") ?: -1) }
        if (newer.isEmpty()) return
        items = items + newer; dirty -= newer.keys
        save()
    }

    /** Đã gửi xong: chỉ bỏ dấu những mục chưa bị sửa thêm trong lúc gửi. */
    fun sent(snapshot: Map<String, Long>) {
        dirty.removeAll { id -> snapshot[id] == items[id]?.optLong("t") }
        save()
    }

    fun trim(max: Int) {
        if (items.size <= max) return
        items = items.entries.sortedByDescending { it.value.optLong("t") }.take(max).associate { it.key to it.value }
        dirty.retainAll(items.keys)
        save()
    }

    fun markAll() { dirty += items.keys; save() }
    fun clear() { items = emptyMap(); dirty.clear(); save() }
}

/** Mọi thứ app lưu trong máy. Màn hình Compose đọc trực tiếp và tự vẽ lại khi đổi. */
object Store {
    private lateinit var p: SharedPreferences
    lateinit var sources: Table private set
    lateinit var favs: Table private set
    lateinit var history: Table private set
    lateinit var settings: Table private set
    val tables get() = listOf(sources, favs, history, settings)

    var token by mutableStateOf(""); private set
    var email by mutableStateOf(""); private set
    var userName by mutableStateOf(""); private set
    var encKey: ByteArray? = null; private set
    var guest by mutableStateOf(false); private set
    var lastSync by mutableStateOf(0L)
    var config by mutableStateOf(Config(JSONObject())); private set
    var files by mutableStateOf<List<Channel>>(emptyList()); private set
    lateinit var deviceId: String private set

    val loggedIn get() = token.isNotEmpty()

    fun init(ctx: Context) {
        p = ctx.getSharedPreferences("ancarauto", Context.MODE_PRIVATE)
        sources = Table(p, "sources"); favs = Table(p, "favs"); history = Table(p, "history"); settings = Table(p, "settings")
        token = p.getString("token", "")!!; email = p.getString("email", "")!!; userName = p.getString("name", "")!!
        encKey = p.getString("enc", null)?.let { Base64.decode(it, Base64.NO_WRAP) }
        guest = p.getBoolean("guest", false); lastSync = p.getLong("lastSync", 0)
        config = Config(runCatching { JSONObject(p.getString("config", "{}")!!) }.getOrDefault(JSONObject()))
        deviceId = p.getString("device", null) ?: Crypto.randomHex(16).also { p.edit().putString("device", it).apply() }
        files = runCatching { JSONArray(p.getString("files", "[]")).objects() }.getOrDefault(emptyList()).map { fileChannel(it.text("uri"), it.text("name")) }
    }

    fun fileChannel(uri: String, name: String) = Channel(sha1(uri), "file", name, "", "Video trong máy", Kind.FILE, listOf(Stream(uri)))

    fun saveFiles(list: List<Channel>) {
        files = list.distinctBy { it.id }
        p.edit().putString("files", JSONArray(files.map { JSONObject().put("uri", it.streams[0].url).put("name", it.name) }).toString()).apply()
    }

    fun saveConfig(o: JSONObject) { config = Config(o); p.edit().putString("config", o.toString()).apply() }
    fun asGuest() { guest = true; p.edit().putBoolean("guest", true).apply() }

    fun signIn(newToken: String, mail: String, name: String, enc: ByteArray) {
        token = newToken; email = mail; userName = name; encKey = enc
        p.edit().putString("token", newToken).putString("email", mail).putString("name", name)
            .putString("enc", Base64.encodeToString(enc, Base64.NO_WRAP)).apply()
        tables.forEach { it.markAll() } // dữ liệu lúc còn là khách được gộp vào tài khoản
        setRev(JSONObject())
    }

    fun changeEnc(enc: ByteArray) {
        encKey = enc
        p.edit().putString("enc", Base64.encodeToString(enc, Base64.NO_WRAP)).apply()
        sources.markAll()
    }

    /** Phiên hết hạn: giữ dữ liệu, chỉ bỏ token. Bấm đăng xuất: xoá luôn dữ liệu của tài khoản khỏi máy. */
    fun signOut(wipe: Boolean) {
        token = ""; encKey = null; lastSync = 0
        p.edit().remove("token").remove("enc").remove("lastSync").apply()
        if (wipe) {
            email = ""; userName = ""; guest = false
            p.edit().remove("email").remove("name").remove("guest").apply()
            tables.forEach { it.clear() }
            setRev(JSONObject())
        }
    }

    fun rev(): JSONObject = runCatching { JSONObject(p.getString("rev", "{}")!!) }.getOrDefault(JSONObject())
    fun setRev(o: JSONObject) = p.edit().putString("rev", o.toString()).apply()
    fun synced() { lastSync = System.currentTimeMillis(); p.edit().putLong("lastSync", lastSync).apply() }

    // ---- nguồn, yêu thích, lịch sử, cài đặt ----
    val sourceList: List<Source> get() = sources.live.map { (id, o) -> Source.of(id, o) }.sortedBy { it.name.lowercase() }

    fun isFav(id: String) = favs[id] != null
    fun toggleFav(c: Channel) {
        if (isFav(c.id)) favs.remove(listOf(c.id)) else favs.put(c.id, brief(c), sync = c.kind != Kind.FILE)
    }

    private fun brief(c: Channel) = JSONObject().put("n", c.name).put("l", c.logo.take(400)).put("g", c.group).put("s", c.sourceId).put("k", c.kind.name)

    /** Video trong máy chỉ lưu lịch sử tại máy, không đồng bộ tên tệp lên máy chủ. */
    fun remember(c: Channel, pos: Long, dur: Long) {
        history.put(c.id, brief(c).put("p", pos).put("u", dur), sync = c.kind != Kind.FILE)
        history.trim(200)
    }

    fun flag(key: String, dflt: Boolean): Boolean = settings[key]?.optBoolean("v", dflt) ?: dflt
    fun str(key: String, dflt: String): String = settings[key]?.text("v")?.ifEmpty { dflt } ?: dflt
    fun set(key: String, v: Any) = settings.put(key, JSONObject().put("v", v))
}

/** Cấu hình do trang admin quyết định. Thiếu trường nào thì dùng mặc định. */
class Config(val raw: JSONObject) {
    private val look = raw.optJSONObject("look") ?: JSONObject()
    private val flags = raw.optJSONObject("flags") ?: JSONObject()
    val version = raw.optInt("v")
    val name = look.text("name").ifBlank { "AnCarAuto" }
    val seed = look.text("seed").takeIf { Regex("#[0-9A-Fa-f]{6}").matches(it) } ?: "#FF8A34"
    val font = look.text("font").ifBlank { "roboto" }
    val radius = look.optInt("radius", 20)
    val dark = look.text("dark").ifBlank { "system" }
    val blocks: List<String> = look.optJSONArray("blocks")?.objects()?.filter { it.optBoolean("on") }?.map { it.text("id") }
        ?: listOf("car", "resume", "fav", "live", "movies", "local")

    fun on(flag: String) = flags.optBoolean(flag, flag != "maintenance")
    val notice = raw.optJSONObject("notice")?.takeIf { it.optBoolean("on") && it.text("text").isNotBlank() }
    val suggested: List<JSONObject> = raw.optJSONArray("sources")?.objects() ?: emptyList()
    val apk: JSONObject? = raw.optJSONObject("apk")?.takeIf { it.text("url").startsWith("https://") }
    val supportEmail = raw.optJSONObject("support")?.text("email").orEmpty()
    val privacy = raw.optJSONObject("support")?.text("privacy").orEmpty()
}
