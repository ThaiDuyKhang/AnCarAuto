package vn.ancarauto.app

/** Đọc danh sách M3U (mượn từ SóngTV, thêm phần tiêu đề gắn sau dấu | và nhận biết phim). */
object M3u {
    private val ATTR = Regex("([A-Za-z0-9_-]+)=\"([^\"]*)\"")
    private val MOVIE = Regex("(/movie/|/series/|\\.(mp4|mkv|avi|mov|webm)(\\?|$))", RegexOption.IGNORE_CASE)

    fun parse(text: String, sourceId: String): List<Channel> {
        val out = LinkedHashMap<String, Channel>()
        var name = ""; var logo = ""; var group = ""; var referer = ""; var ua = ""
        for (raw in text.lineSequence()) {
            val line = raw.trim().trimStart('\uFEFF')
            if (line.isEmpty()) continue
            if (line.startsWith("#EXTINF", true)) {
                val a = HashMap<String, String>()
                for (m in ATTR.findAll(line)) a[m.groupValues[1].lowercase()] = m.groupValues[2]
                // Tên nằm sau dấu phẩy đầu tiên bên ngoài dấu nháy
                name = afterComma(line).ifEmpty { a["tvg-name"].orEmpty() }
                logo = a["tvg-logo"].orEmpty()
                group = a["group-title"].orEmpty()
                referer = a["http-referrer"] ?: a["referrer"].orEmpty()
                ua = a["http-user-agent"] ?: a["user-agent"].orEmpty()
                continue
            }
            if (line.startsWith("#EXTGRP:", true)) { if (group.isEmpty()) group = line.substringAfter(':').trim(); continue }
            if (line.startsWith("#EXTVLCOPT:", true)) {
                val v = line.substringAfter(':')
                if (v.startsWith("http-referrer=", true)) referer = v.substringAfter('=')
                if (v.startsWith("http-user-agent=", true)) ua = v.substringAfter('=')
                continue
            }
            if (line.startsWith("#")) continue
            if (line.startsWith("http://", true) || line.startsWith("https://", true)) {
                val url = line.substringBefore('|')
                for (p in line.substringAfter('|', "").split('&')) {
                    val v = p.substringAfter('=', "")
                    if (p.startsWith("user-agent=", true)) ua = v
                    if (p.startsWith("referer=", true)) referer = v
                }
                val n = name.ifEmpty { "Kênh ${out.size + 1}" }
                val g = group.ifBlank { "Khác" }
                val key = "$n|$g"
                val stream = Stream(url, referer, ua)
                val old = out[key]
                out[key] = old?.copy(streams = old.streams + stream) ?: Channel(
                    id = sha1("$sourceId|$key"), sourceId = sourceId, name = n, logo = logo, group = g,
                    kind = if (MOVIE.containsMatchIn(url)) Kind.MOVIE else Kind.LIVE, streams = listOf(stream),
                )
            }
            name = ""; logo = ""; group = ""; referer = ""; ua = ""
        }
        return out.values.toList()
    }

    private fun afterComma(line: String): String {
        var quoted = false
        for (i in line.indices) when (line[i]) {
            '"' -> quoted = !quoted
            ',' -> if (!quoted) return line.substring(i + 1).trim()
        }
        return ""
    }
}
