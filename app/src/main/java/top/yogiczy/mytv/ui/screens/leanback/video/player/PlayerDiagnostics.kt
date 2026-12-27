package top.yogiczy.mytv.ui.screens.leanback.video.player

import kotlinx.serialization.Serializable
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 供局域网 WebUI /api/diag 读取的只读播放器快照 */
object PlayerDiagnostics {
    /** 事件环形缓冲保留条数 */
    private const val MAX_EVENTS = 120

    private val timeFormat = ThreadLocal.withInitial { SimpleDateFormat("HH:mm:ss.SSS", Locale.US) }

    @Volatile
    private var snapshot: Snapshot = Snapshot()

    fun update(block: Snapshot.() -> Snapshot) {
        synchronized(this) {
            snapshot = snapshot.block()
        }
    }

    fun get(): Snapshot = snapshot

    /** 记录一条带时间戳的播放事件（音频诊断用），保留最近 MAX_EVENTS 条 */
    fun event(message: String) {
        val line = "${timeFormat.get()?.format(Date()) ?: ""} $message"
        update { copy(audioEvents = (audioEvents + line).takeLast(MAX_EVENTS)) }
    }

    /** 切换频道时清空上一个频道的格式/事件，避免诊断信息串台 */
    fun resetForNewSource() {
        update {
            copy(
                videoMimeType = "",
                videoWidth = 0,
                videoHeight = 0,
                videoFrameRate = 0f,
                videoDecoder = "",
                audioMimeType = "",
                audioDecoder = "",
                audioTracks = "",
                status = "",
                audioEvents = emptyList(),
            )
        }
    }

    @Serializable
    data class Snapshot(
        val url: String = "",
        val contentType: String = "",
        val videoMimeType: String = "",
        val videoWidth: Int = 0,
        val videoHeight: Int = 0,
        val videoFrameRate: Float = 0f,
        val videoDecoder: String = "",
        val audioMimeType: String = "",
        val audioDecoder: String = "",
        val decoderMode: String = "",
        val audioPassthrough: Boolean = false,
        val autoFrameRate: Boolean = false,
        val rtspForceTcp: Boolean = false,
        val updatedAt: Long = 0L,
        /** 当前轨道列表（音频组逐条：编码/声道/采样率/是否受支持/是否选中） */
        val audioTracks: String = "",
        /** 每秒刷新的播放状态摘要（位置、缓冲、选中的音频轨道） */
        val status: String = "",
        /** 最近音频/播放事件（带时间戳） */
        val audioEvents: List<String> = emptyList(),
    )
}
