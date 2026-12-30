package vn.ancarauto.app

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat

/** Xe đang đỗ hay chạy, đo bằng GPS ngay trên máy. Không lưu và không gửi vị trí. */
object Motion : LocationListener {
    enum class State { UNKNOWN, STOPPED, MOVING }

    var state by mutableStateOf(State.UNKNOWN); private set
    /** Người lái xác nhận đã đỗ. Dừng đèn đỏ cũng là "đã dừng", nên máy không tự bật hình; xe lăn bánh là phải xác nhận lại. */
    private var confirmed by mutableStateOf(false)
    private var slowSince = 0L
    private var running = false

    val showPicture get() = confirmed && state == State.STOPPED
    fun confirmParked() { if (state == State.STOPPED) confirmed = true }

    fun allowed(ctx: Context) =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    fun start(ctx: Context) {
        if (running || !allowed(ctx)) return
        val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        if (LocationManager.GPS_PROVIDER !in lm.allProviders) return
        runCatching { lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, this, Looper.getMainLooper()); running = true }
    }

    fun stop(ctx: Context) {
        if (running) (ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager).removeUpdates(this)
        running = false; state = State.UNKNOWN; slowSince = 0; confirmed = false
    }

    override fun onLocationChanged(l: Location) {
        if (!l.hasSpeed()) return
        state = next(state, l.speed, l.elapsedRealtimeNanos / 1_000_000)
    }

    /** Trên 9 km/giờ là đang chạy. Dưới 3 km/giờ liên tục 5 giây là đã dừng. */
    fun next(cur: State, speed: Float, ms: Long): State {
        if (speed > 2.5f) { slowSince = 0; confirmed = false; return State.MOVING }
        if (speed > 0.8f) { slowSince = 0; return cur }
        if (slowSince == 0L) slowSince = ms
        return if (ms - slowSince >= 5000) State.STOPPED else cur
    }

    // Android 8-9 vẫn gọi các hàm này
    @Deprecated("Deprecated in Java") override fun onStatusChanged(p: String?, s: Int, e: android.os.Bundle?) = Unit
    override fun onProviderEnabled(provider: String) = Unit
    override fun onProviderDisabled(provider: String) { state = State.UNKNOWN; slowSince = 0; confirmed = false }
}
