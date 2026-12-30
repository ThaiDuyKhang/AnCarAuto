package vn.ancarauto.app

import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService

/**
 * Trình phát dùng chung cho màn xem, chế độ xe, cửa sổ nhỏ và nghe nền.
 * Cách xử lý nguồn lỗi mượn từ SóngTV: nối lại nguồn đang xem trước, rồi mới thử địa chỉ kế tiếp.
 */
@OptIn(UnstableApi::class)
object Playback {
    private const val FIRST_FRAME = 15_000L
    private const val STALL = 25_000L

    var channel by mutableStateOf<Channel?>(null); private set
    var queue by mutableStateOf<List<Channel>>(emptyList()); private set
    var isPlaying by mutableStateOf(false); private set
    var buffering by mutableStateOf(false); private set
    var isLive by mutableStateOf(false); private set
    var status by mutableStateOf(""); private set
    var error by mutableStateOf<String?>(null); private set
    var position by mutableStateOf(0L); private set
    var duration by mutableStateOf(0L); private set
    var videoHeight by mutableStateOf(0); private set
    var tracks by mutableStateOf(Tracks.EMPTY); private set
    var videoOff by mutableStateOf(false); private set
    var sleepAt by mutableStateOf(0L); private set

    private val h = Handler(Looper.getMainLooper())
    private var idx = 0
    private var mimeTry = 0
    private var reconnects = 0
    private var worked = false
    private var counted = false
    private var pendingSeek = 0L
    private var lastTick = 0L
    private var watchedMs = 0L
    private var lastSave = 0L
    private val watchdog = Runnable { fail("hết thời gian chờ") }
    private val stall = Runnable { fail("đứng hình quá lâu") }
    private val retry = Runnable { open() }

    val player: ExoPlayer by lazy { build() }
    val session: MediaSession by lazy {
        MediaSession.Builder(App.ctx, SessionPlayer(player)).setSessionActivity(
            PendingIntent.getActivity(App.ctx, 0, Intent(App.ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT),
        ).build()
    }

    /** Nút bài trước / bài sau trên tai nghe, vô lăng và thông báo chuyển kênh. */
    private class SessionPlayer(p: Player) : ForwardingPlayer(p) {
        override fun getAvailableCommands(): Player.Commands = super.getAvailableCommands().buildUpon()
            .addAll(Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_PREVIOUS, Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM).build()
        override fun isCommandAvailable(command: Int) = availableCommands.contains(command)
        override fun hasNextMediaItem() = queue.size > 1
        override fun hasPreviousMediaItem() = queue.size > 1
        override fun seekToNext() = step(1)
        override fun seekToNextMediaItem() = step(1)
        override fun seekToPrevious() = step(-1)
        override fun seekToPreviousMediaItem() = step(-1)
        override fun play() = resume()
    }

    private fun build() = ExoPlayer.Builder(App.ctx)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
        .setHandleAudioBecomingNoisy(true)
        .setWakeMode(C.WAKE_MODE_NETWORK)
        .build().apply { addListener(Listener) }

    private object Listener : Player.Listener {
        override fun onPlaybackStateChanged(state: Int) {
            buffering = state == Player.STATE_BUFFERING
            h.removeCallbacks(stall)
            when (state) {
                Player.STATE_BUFFERING -> if (worked) h.postDelayed(stall, STALL)
                Player.STATE_READY -> ready()
                Player.STATE_ENDED -> {
                    val c = channel ?: return
                    if (isLive) fail("luồng bị ngắt")
                    else { save(force = true); if (Store.flag("autonext", false) && queue.lastOrNull()?.id != c.id) step(1) }
                }
                else -> Unit
            }
        }

        override fun onIsPlayingChanged(playing: Boolean) { isPlaying = playing; if (playing) { lastTick = now(); h.removeCallbacks(tick); h.post(tick) } }
        override fun onTracksChanged(t: Tracks) { tracks = t }
        override fun onVideoSizeChanged(v: androidx.media3.common.VideoSize) { videoHeight = v.height }
        override fun onPlayerError(e: PlaybackException) {
            if (e.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) { player.seekToDefaultPosition(); player.prepare(); return }
            fail(reason(e))
        }
    }

    private fun now() = System.currentTimeMillis()

    private fun reason(e: PlaybackException) = when (e.errorCode) {
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED, PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT -> "không kết nối được nguồn"
        PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS -> "nguồn từ chối hoặc đã tắt"
        PlaybackException.ERROR_CODE_DECODING_FAILED, PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED, PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES -> "máy không giải mã được định dạng này"
        PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND, PlaybackException.ERROR_CODE_IO_NO_PERMISSION -> "không mở được tệp"
        else -> e.errorCodeName.removePrefix("ERROR_CODE_").lowercase().replace('_', ' ')
    }

    // ---------------- điều khiển ----------------
    fun play(c: Channel, list: List<Channel>) {
        save(force = true)
        queue = list.ifEmpty { listOf(c) }.let { l -> if (l.any { it.id == c.id }) l else listOf(c) + l }
        channel = c
        idx = 0; mimeTry = 0; reconnects = 0; worked = false; counted = false
        position = 0; duration = 0; videoHeight = 0; tracks = Tracks.EMPTY; isLive = c.kind == Kind.LIVE
        // Địa chỉ phát được lần trước thì thử trước
        val good = goodUrl[c.id]
        if (good != null) idx = c.streams.indexOfFirst { it.url == good }.coerceAtLeast(0)
        val old = Store.history[c.id]
        pendingSeek = if (old == null) 0L else old.optLong("p").let { if (old.optLong("u") - it < 30_000) 0L else it }
        Store.remember(c, pendingSeek, old?.optLong("u") ?: 0L)
        runCatching { App.ctx.startService(Intent(App.ctx, PlaybackService::class.java)) }
        open()
    }

    fun step(d: Int) {
        val q = queue; val i = q.indexOfFirst { it.id == channel?.id }
        if (q.size > 1 && i >= 0) play(q[(i + d + q.size) % q.size], q)
    }

    fun resume() {
        val c = channel ?: return
        if (error != null || player.playbackState == Player.STATE_IDLE) { idx = 0; mimeTry = 0; reconnects = 0; open(); return }
        if (player.playbackState == Player.STATE_ENDED && c.kind != Kind.LIVE) player.seekTo(0)
        // Kênh trực tiếp tạm dừng lâu thì nhảy về hiện tại
        if (c.kind == Kind.LIVE && player.isCurrentMediaItemLive && player.currentLiveOffset > 60_000) player.seekToDefaultPosition()
        player.play()
    }

    fun pause() { player.pause(); save(force = true) }
    fun toggle() = if (player.playWhenReady && error == null) pause() else resume()
    fun seekTo(ms: Long) { if (!isLive) { player.seekTo(ms.coerceIn(0, maxOf(0, duration - 1000))); position = player.currentPosition } }

    fun stop() {
        save(force = true)
        listOf(watchdog, stall, retry, tick).forEach { h.removeCallbacks(it) }
        player.stop(); player.clearMediaItems()
        channel = null; error = null; status = ""; buffering = false; sleepAt = 0
    }

    /** Tắt hình, giữ tiếng: chế độ xe và nút Chỉ nghe. Bộ giải mã hình cũng nghỉ nên đỡ tốn pin và 4G. */
    fun hideVideo(off: Boolean) {
        if (videoOff == off) return
        videoOff = off
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, off).build()
    }

    fun select(group: Tracks.Group, track: Int) {
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(group.type, false).setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, track)).build()
    }

    fun auto(type: Int, disabled: Boolean = false) {
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().clearOverridesOfType(type).setTrackTypeDisabled(type, disabled).build()
    }

    fun sleep(minutes: Int) { sleepAt = if (minutes == 0) 0 else now() + minutes * 60_000L }

    // ---------------- mở nguồn ----------------
    private val goodUrl = HashMap<String, String>()

    private fun mimes(url: String): List<String?> {
        val u = url.lowercase().substringBefore('?')
        return when {
            u.startsWith("content:") -> listOf(null)
            u.endsWith(".m3u8") -> listOf(MimeTypes.APPLICATION_M3U8, null)
            u.endsWith(".mpd") -> listOf(MimeTypes.APPLICATION_MPD)
            Regex("\\.(ts|mp4|mkv|webm|avi|mov|mp3|aac)$").containsMatchIn(u) -> listOf(null)
            else -> listOf(null, MimeTypes.APPLICATION_M3U8)
        }
    }

    private fun open() {
        val c = channel ?: return
        listOf(watchdog, stall, retry).forEach { h.removeCallbacks(it) }
        val s = c.streams.getOrNull(idx) ?: return
        error = null
        status = when {
            reconnects > 0 -> "Mất tín hiệu, đang nối lại (lần $reconnects)"
            idx > 0 -> "Đang thử địa chỉ ${idx + 1}/${c.streams.size}"
            else -> ""
        }
        buffering = true
        val headers = HashMap<String, String>()
        if (s.referer.isNotBlank()) {
            headers["Referer"] = s.referer
            val u = Uri.parse(s.referer)
            if (u.scheme != null && u.host != null) headers["Origin"] = "${u.scheme}://${u.host}"
        }
        val http = DefaultHttpDataSource.Factory().setUserAgent(s.userAgent.ifBlank { Net.UA }).setDefaultRequestProperties(headers)
            .setAllowCrossProtocolRedirects(true).setConnectTimeoutMs(15_000).setReadTimeoutMs(20_000)
        val item = MediaItem.Builder().setUri(s.url).setMimeType(mimes(s.url).getOrNull(mimeTry)).setMediaMetadata(
            MediaMetadata.Builder().setTitle(c.name).setArtist(c.group)
                .setArtworkUri(c.logo.takeIf { it.startsWith("http") }?.let { Uri.parse(it) }).build(),
        ).build()
        player.setMediaSource(
            DefaultMediaSourceFactory(DefaultDataSource.Factory(App.ctx, http)).setLoadErrorHandlingPolicy(Retry).createMediaSource(item),
        )
        player.prepare()
        player.playWhenReady = true
        h.postDelayed(watchdog, FIRST_FRAME)
    }

    /** Mạng chập chờn thì thử lại nhiều lần; nguồn trả về 4xx (đã tắt, bị chặn) thì báo ngay. */
    private object Retry : DefaultLoadErrorHandlingPolicy(6) {
        override fun getRetryDelayMsFor(info: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
            val code = (info.exception as? HttpDataSource.InvalidResponseCodeException)?.responseCode ?: 0
            return if (code in 400..499 && !worked) C.TIME_UNSET else super.getRetryDelayMsFor(info)
        }
    }

    private fun ready() {
        h.removeCallbacks(watchdog)
        val c = channel ?: return
        if (!counted) { counted = true; Cloud.played() }
        worked = true; status = ""; error = null
        // Chỉ xoá số lần nối lại khi đã chạy ổn 20 giây, tránh nối lại mãi một nguồn chập chờn
        h.postDelayed({ if (channel === c && isPlaying) reconnects = 0 }, 20_000)
        goodUrl[c.id] = c.streams[idx].url
        duration = player.duration.takeIf { it != C.TIME_UNSET } ?: 0L
        // Danh sách M3U hay lẫn video thường vào nhóm kênh: có thời lượng cố định thì cho tua
        isLive = player.isCurrentMediaItemLive || (c.kind == Kind.LIVE && duration == 0L)
        if (pendingSeek > 0 && !isLive) player.seekTo(pendingSeek)
        pendingSeek = 0
    }

    private fun fail(why: String) {
        val c = channel ?: return
        listOf(watchdog, stall).forEach { h.removeCallbacks(it) }
        if (!isLive) pendingSeek = maxOf(pendingSeek, player.currentPosition)
        player.stop()
        when {
            worked && reconnects < 4 -> { reconnects++; buffering = true; status = "Mất tín hiệu, đang nối lại (lần $reconnects)"; h.postDelayed(retry, 1200L * reconnects) }
            !worked && mimeTry + 1 < mimes(c.streams[idx].url).size -> { mimeTry++; open() }
            idx + 1 < c.streams.size -> { idx++; mimeTry = 0; reconnects = 0; worked = false; open() }
            else -> {
                if (!counted) { counted = true; Cloud.played() }
                buffering = false; status = ""
                error = "Không phát được ${c.name}: $why."
                Cloud.failed(why)
                goodUrl.remove(c.id)
            }
        }
    }

    private val tick = object : Runnable {
        override fun run() {
            if (!isPlaying) { save(force = true); return }
            val t = now()
            watchedMs += (t - lastTick).coerceIn(0, 5000); lastTick = t
            if (watchedMs >= 1000) { Cloud.watched((watchedMs / 1000).toInt()); watchedMs %= 1000 }
            position = player.currentPosition
            if (!isLive) duration = player.duration.takeIf { it != C.TIME_UNSET } ?: 0L
            save()
            if (sleepAt in 1..t) { sleepAt = 0; pause() }
            h.postDelayed(this, 1000)
        }
    }

    private fun save(force: Boolean = false) {
        val c = channel ?: return
        if (isLive || duration <= 0 || pendingSeek > 0) return
        if (!force && now() - lastSave < 15_000) return
        lastSave = now()
        Store.remember(c, player.currentPosition.coerceAtMost(duration), duration)
    }
}

@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    override fun onCreate() { super.onCreate(); addSession(Playback.session) }
    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession = Playback.session

    /** Vuốt app khỏi danh sách gần đây thì dừng hẳn. */
    override fun onTaskRemoved(rootIntent: Intent?) { Playback.stop(); stopSelf() }
}
