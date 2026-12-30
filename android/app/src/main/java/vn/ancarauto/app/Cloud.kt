package vn.ancarauto.app

import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** Cấu hình, tài khoản, đồng bộ và thống kê. */
object Cloud {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val lock = Mutex()

    suspend fun loadConfig() { runCatching { Net.api("/api/config", token = "") }.onSuccess { Store.saveConfig(it) } }

    // ---------------- tài khoản ----------------
    suspend fun signIn(email: String, password: String, name: String?) {
        val mail = email.trim().lowercase()
        val k = withContext(Dispatchers.Default) { Crypto.derive(mail, password) }
        val b = JSONObject().put("email", mail).put("key", k.auth).put("device", Build.MODEL)
        if (name != null) b.put("name", name.trim())
        val r = Net.api(if (name != null) "/api/register" else "/api/login", b, "")
        Store.signIn(r.getString("token"), mail, r.getJSONObject("user").text("name"), k.enc)
        // Màn đăng nhập đóng ngay sau dòng trên và kéo theo việc của nó, nên phần tải dữ liệu chạy ở scope của app
        scope.launch { sync(); Catalog.refresh() }
    }

    suspend fun signOut() {
        runCatching { sync() }
        runCatching { Net.api("/api/logout", JSONObject()) }
        Store.sourceList.forEach { Catalog.forget(it.id) }
        Playback.stop()
        Store.signOut(wipe = true)
        scope.launch { Catalog.refresh() }
    }

    suspend fun changePassword(old: String, new: String) {
        val (a, b) = withContext(Dispatchers.Default) { Crypto.derive(Store.email, old) to Crypto.derive(Store.email, new) }
        Net.api("/api/password", JSONObject().put("oldKey", a.auth).put("newKey", b.auth))
        Store.changeEnc(b.enc)
        scope.launch { sync() }
    }

    suspend fun deleteAccount(password: String) {
        val k = withContext(Dispatchers.Default) { Crypto.derive(Store.email, password) }
        Net.api("/api/delete-account", JSONObject().put("key", k.auth))
        Playback.stop()
        Store.signOut(wipe = true)
        scope.launch { Catalog.refresh() }
    }

    // ---------------- đồng bộ ----------------
    /** Gửi các mục đã đổi, nhận các mục máy khác đổi. Trả về lỗi để màn hình hiện, hoặc null. */
    suspend fun sync(): String? {
        if (!Store.loggedIn || !Store.config.on("sync") || !lock.tryLock()) return null
        try {
            val enc = Store.encKey ?: return null
            val data = JSONObject(); val sent = HashMap<Table, Map<String, Long>>()
            for (t in Store.tables) {
                val ids = t.dirty.filter { t.items[it] != null }.take(400)
                if (ids.isEmpty()) continue
                val o = JSONObject()
                for (id in ids) {
                    val v = t.items.getValue(id)
                    o.put(id, if (t === Store.sources && v.optInt("d") == 0)
                        JSONObject().put("t", v.optLong("t")).put("x", Crypto.seal(enc, v.toString())) else v)
                }
                data.put(t.kind, o); sent[t] = ids.associateWith { t.items.getValue(it).optLong("t") }
            }
            val r = Net.api("/api/sync", JSONObject().put("rev", Store.rev()).put("data", data))
            sent.forEach { (t, s) -> t.sent(s) }
            val got = r.getJSONObject("data")
            var newSources = false
            for (t in Store.tables) {
                val o = got.optJSONObject(t.kind) ?: continue
                val m = HashMap<String, JSONObject>()
                for (id in o.keys()) {
                    val v = o.optJSONObject(id) ?: continue
                    if (t !== Store.sources || v.optInt("d") == 1) m[id] = v
                    // Không giải được (mã hoá bằng mật khẩu cũ) thì bỏ qua, giữ bản trong máy
                    else Crypto.open(enc, v.text("x"))?.let { m[id] = JSONObject(it).put("t", v.optLong("t")) }
                }
                val before = t.items
                t.merge(m)
                if (t === Store.sources && t.items !== before) newSources = true
            }
            Store.setRev(r.getJSONObject("rev"))
            Store.synced()
            if (newSources) scope.launch { Catalog.refresh() }
            return null
        } catch (e: ApiError) {
            if (e.status == 401) { Store.signOut(wipe = false); return "Phiên đăng nhập đã hết, hãy đăng nhập lại" }
            return e.message
        } finally { lock.unlock() }
    }

    // ---------------- thống kê ----------------
    private var plays = 0; private var fails = 0; private var watch = 0
    private val errors = ArrayList<JSONObject>()
    fun played() { plays++ }
    fun failed(msg: String) { fails++; if (errors.size < 3) errors += JSONObject().put("type", "play").put("msg", msg) }
    fun watched(sec: Int) { watch += sec }

    suspend fun ping() {
        val w = watch; val p = plays; val f = fails; val e = ArrayList(errors)
        val crash = App.takeCrash()
        if (crash != null) e.add(0, JSONObject().put("type", "crash").put("msg", crash))
        watch = 0; plays = 0; fails = 0; errors.clear()
        val b = JSONObject().put("id", Store.deviceId).put("model", "${Build.MANUFACTURER} ${Build.MODEL}").put("os", "Android ${Build.VERSION.RELEASE}")
            .put("app", BuildConfig.VERSION_NAME).put("code", BuildConfig.VERSION_CODE).put("mode", if (Nav.top == Screen.Car) "car" else "phone")
            .put("watching", Playback.isPlaying).put("watch", w).put("plays", p).put("fails", minOf(f, p)).put("errors", JSONArray(e))
        runCatching { Net.api("/api/ping", b) }
            .onSuccess { if (it.optInt("v") != Store.config.version) loadConfig() }
            .onFailure { watch += w; plays += p; fails += f }
    }

    private var started = false
    /** Chạy khi app đang mở hoặc đang phát: cứ 5 phút gộp gửi một lần để tiết kiệm lượt miễn phí của máy chủ. */
    fun start() {
        if (started) return
        started = true
        scope.launch {
            loadConfig()
            Catalog.refresh()
            sync()
            ping()
            while (true) {
                delay(5 * 60_000L)
                if (!MainActivity.visible && !Playback.isPlaying) continue
                if (Store.tables.any { it.dirty.isNotEmpty() } || System.currentTimeMillis() - Store.lastSync > 30 * 60_000) sync()
                ping()
            }
        }
    }
}
