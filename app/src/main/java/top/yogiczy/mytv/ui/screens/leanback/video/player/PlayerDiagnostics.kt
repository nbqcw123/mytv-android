package top.yogiczy.mytv.ui.screens.leanback.video.player

import kotlinx.serialization.Serializable

/** 供局域网 WebUI /api/diag 读取的只读播放器快照 */
object PlayerDiagnostics {
    @Volatile
    private var snapshot: Snapshot = Snapshot()

    fun update(block: Snapshot.() -> Snapshot) {
        snapshot = block(snapshot)
    }

    fun get(): Snapshot = snapshot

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
    )
}
