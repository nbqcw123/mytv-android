package top.yogiczy.mytv.ui.screens.leanback.video.player

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Display
import kotlin.math.abs

/**
 * 自动刷新率匹配（AFR）。
 *
 * 只在设备确实支持目标刷新率时切换；1200ms 防抖，避免换台时反复触发 HDMI 重协商。
 */
class AutoFrameRateMatcher(context: Context) {
    private val activity: Activity? = generateSequence(context) { ctx ->
        (ctx as? ContextWrapper)?.baseContext
    }.filterIsInstance<Activity>().firstOrNull()

    private val handler = Handler(Looper.getMainLooper())

    @Suppress("DEPRECATION")
    private val display: Display? = activity?.windowManager?.defaultDisplay

    @Suppress("DEPRECATION")
    private val originalRefreshRate: Float = display?.refreshRate ?: 0f

    @Suppress("DEPRECATION")
    private val supportedRates: FloatArray = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
        display?.supportedRefreshRates ?: floatArrayOf()
    } else {
        floatArrayOf()
    }

    private var pendingFrameRate = 0f
    private val debounceRunnable = Runnable { applyPending() }

    fun match(frameRate: Float) {
        if (frameRate <= 0f) return
        pendingFrameRate = frameRate
        handler.removeCallbacks(debounceRunnable)
        handler.postDelayed(debounceRunnable, 1200L)
    }

    private fun applyPending() {
        val window = activity?.window ?: return
        val target = targetRefreshRate(pendingFrameRate) ?: return
        @Suppress("DEPRECATION")
        val current = display?.refreshRate ?: 0f
        if (abs(current - target) < 0.6f) return
        if (supportedRates.none { abs(it - target) < 0.6f }) return

        val attrs = window.attributes
        if (abs(attrs.preferredRefreshRate - target) < 0.6f) return
        attrs.preferredRefreshRate = target
        window.attributes = attrs
    }

    fun restore() {
        handler.removeCallbacks(debounceRunnable)
        val window = activity?.window ?: return
        if (originalRefreshRate <= 0f) return
        val attrs = window.attributes
        attrs.preferredRefreshRate = originalRefreshRate
        window.attributes = attrs
    }

    companion object {
        /** 返回常见片源帧率对应的目标刷新率，找不到则返回 null（保持系统默认） */
        fun targetRefreshRate(frameRate: Float): Float? = when {
            abs(frameRate - 23.976f) < 0.15f -> pick(23.976f, 59.94f)
            abs(frameRate - 24f) < 0.15f -> pick(24f, 60f)
            abs(frameRate - 25f) < 0.15f -> pick(50f, 25f)
            abs(frameRate - 29.97f) < 0.15f -> pick(59.94f, 29.97f)
            abs(frameRate - 30f) < 0.15f -> pick(60f, 30f)
            else -> null
        }

        private fun pick(vararg candidates: Float): Float = candidates.first()
    }
}
