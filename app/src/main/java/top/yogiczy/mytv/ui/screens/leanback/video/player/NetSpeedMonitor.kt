package top.yogiczy.mytv.ui.screens.leanback.video.player

import android.net.TrafficStats
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.max

/**
 * 应用级常驻网速采样，供菜单 / 快捷菜单显示。
 *
 * 统计口径：
 * 1. 优先 Media3 播放流真实传输字节数（DefaultBandwidthMeter 上报），只统计当前频道
 *    的直播/点播流，不包含 EPG 下载、直播源刷新、WebUI 请求等后台流量。
 * 2. 若当前线路不经 Media3（如 webview:// 网页直播），回退到整机接收流量。
 *
 * 使用 SystemClock.elapsedRealtime() 单调时钟 + 浮点计算，避免墙上时钟校时导致
 * 除零或负数、低速率整数截断归零等问题；常驻采样避免每次打开菜单第一秒显示 0。
 */
object NetSpeedMonitor {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _bytesPerSecond = MutableStateFlow(0L)
    val bytesPerSecond: StateFlow<Long> = _bytesPerSecond

    /** Media3 播放流累计传输字节（本对象内单调累加，不受 BandwidthMeter reset 影响） */
    private val playbackBytes = AtomicLong(0L)
    private var lastMeterBytes = -1L
    @Volatile
    private var hasPlaybackData = false
    @Volatile
    private var lastMeterUpdateMs = 0L

    @Volatile
    private var started = false

    /** 由 Media3 AnalyticsListener.onBandwidthEstimate 回调更新 */
    fun onMeterBytesTransferred(totalBytesTransferred: Long) {
        if (totalBytesTransferred <= 0) return
        synchronized(this) {
            val delta = if (lastMeterBytes >= 0) {
                max(0L, totalBytesTransferred - lastMeterBytes)
            } else {
                totalBytesTransferred
            }
            lastMeterBytes = totalBytesTransferred
            if (delta > 0) {
                playbackBytes.addAndGet(delta)
                hasPlaybackData = true
                lastMeterUpdateMs = SystemClock.elapsedRealtime()
            }
        }
    }

    @Synchronized
    fun start() {
        if (started) return
        started = true
        scope.launch {
            var lastPlaybackBytes = playbackBytes.get()
            var lastTotalRxBytes = TrafficStats.getTotalRxBytes()
            var lastElapsedMs = SystemClock.elapsedRealtime()

            while (true) {
                delay(SAMPLE_INTERVAL_MS)
                val nowElapsedMs = SystemClock.elapsedRealtime()
                val elapsedMs = nowElapsedMs - lastElapsedMs
                if (elapsedMs <= 0L) {
                    lastElapsedMs = nowElapsedMs
                    continue
                }

                // 播放流字节超过 4 秒无更新，说明当前线路不经 Media3（如 webview:// 网页直播），
                // 此时回退到整机接收流量，避免一直显示 0B/s
                val usePlaybackMeter = hasPlaybackData
                    && nowElapsedMs - lastMeterUpdateMs < METER_STALE_MS
                val speed = if (usePlaybackMeter) {
                    val nowPlaybackBytes = playbackBytes.get()
                    val delta = nowPlaybackBytes - lastPlaybackBytes
                    lastPlaybackBytes = nowPlaybackBytes
                    delta * 1000.0 / elapsedMs
                } else {
                    // 兜底期间同步播放流基线，切回 Media3 统计时不会把这段字节一次性算进去
                    lastPlaybackBytes = playbackBytes.get()
                    val nowTotalRxBytes = TrafficStats.getTotalRxBytes()
                    val unsupported = TrafficStats.UNSUPPORTED.toLong()
                    val delta = if (nowTotalRxBytes != unsupported
                        && lastTotalRxBytes != unsupported
                        && nowTotalRxBytes >= lastTotalRxBytes
                    ) {
                        nowTotalRxBytes - lastTotalRxBytes
                    } else {
                        0L
                    }
                    lastTotalRxBytes = nowTotalRxBytes
                    delta * 1000.0 / elapsedMs
                }

                _bytesPerSecond.value = max(0L, speed.toLong())
                lastElapsedMs = nowElapsedMs
            }
        }
    }

    private const val SAMPLE_INTERVAL_MS = 1000L
    private const val METER_STALE_MS = 4000L
}
