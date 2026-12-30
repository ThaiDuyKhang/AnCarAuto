package vn.ancarauto.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class M3uTest {
    private val text = """
        #EXTM3U
        #EXTINF:-1 tvg-logo="http://a/l.png" group-title="Tin, tức",Tin 24, bản HD
        #EXTVLCOPT:http-user-agent=UA1
        http://a/1.m3u8
        #EXTINF:-1 tvg-logo="http://a/l.png" group-title="Tin, tức",Tin 24, bản HD
        http://b/1.m3u8|Referer=http://b/&User-Agent=UA2
        #EXTINF:-1,Phim Xưa
        #EXTGRP:Phim
        http://a/movie/u/p/9.mkv
        rtmp://khong/ho/tro
    """.trimIndent()

    @Test fun gopNguonCungTen() {
        val l = M3u.parse(text, "s1")
        assertEquals(2, l.size)
        assertEquals("Tin 24, bản HD", l[0].name)
        assertEquals("Tin, tức", l[0].group)
        assertEquals(listOf("UA1", "UA2"), l[0].streams.map { it.userAgent })
        assertEquals("http://b/", l[0].streams[1].referer)
        assertEquals("http://b/1.m3u8", l[0].streams[1].url)
    }

    @Test fun nhanBietPhim() {
        val m = M3u.parse(text, "s1")[1]
        assertEquals(Kind.MOVIE, m.kind); assertEquals("Phim", m.group)
    }

    @Test fun maKenhOnDinhTheoNguon() {
        assertEquals(M3u.parse(text, "s1")[0].id, M3u.parse(text, "s1")[0].id)
        assertNotEquals(M3u.parse(text, "s1")[0].id, M3u.parse(text, "s2")[0].id)
    }
}
