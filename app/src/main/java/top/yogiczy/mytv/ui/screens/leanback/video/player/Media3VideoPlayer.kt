package top.yogiczy.mytv.ui.screens.leanback.video.player

import android.content.Context
import android.net.Uri
import android.view.SurfaceView
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.DefaultRenderersFactory.EXTENSION_RENDERER_MODE_OFF
import androidx.media3.exoplayer.DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON
import androidx.media3.exoplayer.DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.rtsp.RtspMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.upstream.DefaultBandwidthMeter
import androidx.media3.exoplayer.util.EventLogger
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.ts.TsExtractor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.yogiczy.mytv.ui.utils.SP
import androidx.media3.common.PlaybackException as Media3PlaybackException

@OptIn(UnstableApi::class)
class LeanbackMedia3VideoPlayer(
    private val context: Context,
    private val coroutineScope: CoroutineScope,
) : LeanbackVideoPlayer(coroutineScope) {

    private val renderersFactory = DefaultRenderersFactory(context).apply {
        setExtensionRendererMode(
            when (SP.videoPlayerDecoderMode) {
                SP.VideoPlayerDecoderMode.HARDWARE -> EXTENSION_RENDERER_MODE_OFF
                SP.VideoPlayerDecoderMode.SOFTWARE -> EXTENSION_RENDERER_MODE_PREFER
                SP.VideoPlayerDecoderMode.AUTO -> EXTENSION_RENDERER_MODE_ON
            }
        )
    }

    private val bandwidthMeter = DefaultBandwidthMeter.Builder(context).build()

    private val videoPlayer = ExoPlayer.Builder(context, renderersFactory)
        .setBandwidthMeter(bandwidthMeter)
        .apply {
            // 关闭 offload 可避免 AC3/E-AC3 在部分 HDMI 设备上无法进入直通路径
            if (SP.videoPlayerAudioPassthrough) {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(C.USAGE_MEDIA)
                        .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                        .build(),
                    false,
                )
            }
        }
        .build()
        .apply {
            playWhenReady = true
        }

    private val dataSourceFactory = DefaultDataSource.Factory(
        context,
        DefaultHttpDataSource.Factory().apply {
            setUserAgent(SP.videoPlayerUserAgent)
            setConnectTimeoutMs(SP.videoPlayerLoadTimeout.toInt())
            setReadTimeoutMs(SP.videoPlayerLoadTimeout.toInt())
            setKeepPostFor302Redirects(true)
            setAllowCrossProtocolRedirects(true)
        },
    )

    /**
     * 无扩展名的 http 流（udpxy 裸 MPEG-TS 等）用 ProgressiveMediaSource 加载。
     * Media3 的 TsExtractor 默认要读到 PAT/PMT 才确定音视频 PID；直播流无长度、
     * 部分老设备探测慢会卡在缓冲。这里显式开启 TS 提取器并允许更宽松的探测：
     * - MODE_SINGLE_PMT：IPTV 组播流通常单节目单 PMT，跳过多 PMT 探测，首帧更快
     */
    private val tsExtractorsFactory = DefaultExtractorsFactory().apply {
        setTsExtractorMode(TsExtractor.MODE_SINGLE_PMT)
    }

    private val contentTypeAttempts = mutableMapOf<Int, Boolean>()
    private var lastContentType: Int = C.CONTENT_TYPE_OTHER
    private var rtspRetriedWithTcp = false
    private var updatePositionJob: Job? = null
    private var stallCheckJob: Job? = null
    private var lastPositionMs = -1L
    private var lastVideoSize = VideoSize.UNKNOWN
    private var lastWasUhd = false
    private var audioUnderrunCount = 0
    private var lastUnderrunDiagAt = 0L

    private val frameRateMatcher = AutoFrameRateMatcher(context)

    @OptIn(UnstableApi::class)
    private fun prepare(uri: Uri, contentType: Int? = null) {
        val mediaItem = MediaItem.fromUri(uri)

        val type = contentType ?: Util.inferContentType(uri)
        val mediaSource = when (type) {
            C.CONTENT_TYPE_HLS -> HlsMediaSource.Factory(dataSourceFactory)
                .createMediaSource(mediaItem)

            C.CONTENT_TYPE_DASH -> DashMediaSource.Factory(dataSourceFactory)
                .createMediaSource(mediaItem)

            C.CONTENT_TYPE_RTSP -> RtspMediaSource.Factory()
                .setTimeoutMs(SP.videoPlayerRtspTcpTimeout)
                .setForceUseRtpTcp(SP.videoPlayerRtspForceTcp || rtspRetriedWithTcp)
                .createMediaSource(mediaItem)

            C.CONTENT_TYPE_OTHER -> ProgressiveMediaSource.Factory(dataSourceFactory, tsExtractorsFactory)
                .createMediaSource(mediaItem)

            else -> {
                triggerError(
                    PlaybackException.UNSUPPORTED_TYPE.copy(
                        errorCodeName = "${PlaybackException.UNSUPPORTED_TYPE.message}_$type"
                    )
                )
                null
            }
        }

        if (mediaSource != null) {
            contentTypeAttempts[type] = true
            lastContentType = type
            audioUnderrunCount = 0
            lastUnderrunDiagAt = 0L
            PlayerDiagnostics.resetForNewSource()
            PlayerDiagnostics.event("Prepare type=$type url=$uri")
            PlayerDiagnostics.update {
                copy(
                    url = uri.toString(),
                    contentType = when (type) {
                        C.CONTENT_TYPE_HLS -> "HLS"
                        C.CONTENT_TYPE_DASH -> "DASH"
                        C.CONTENT_TYPE_RTSP -> "RTSP"
                        C.CONTENT_TYPE_OTHER -> "Progressive"
                        else -> "Unsupported($type)"
                    },
                    decoderMode = SP.videoPlayerDecoderMode.name,
                    audioPassthrough = SP.videoPlayerAudioPassthrough,
                    autoFrameRate = SP.videoPlayerAutoFrameRate,
                    rtspForceTcp = SP.videoPlayerRtspForceTcp,
                    updatedAt = System.currentTimeMillis(),
                )
            }
            videoPlayer.setMediaSource(mediaSource)
            // 从 webview:// 网页线路切回普通线路时，此前 pause() 会把 playWhenReady
            // 置为 false，而 prepare() 不会自动恢复，导致切回后一直缓冲不播放。
            // 每次装载新源都显式恢复播放意图，确保所有换源路径行为一致。
            videoPlayer.playWhenReady = true
            videoPlayer.prepare()
            triggerPrepared()
        }

        resetStallDetector()
        updatePositionJob?.cancel()
        updatePositionJob = null
    }

    /** 首帧后长时间无进度：先 seek 回直播边沿，仍无进度则交给上层换线路 */
    private fun resetStallDetector() {
        stallCheckJob?.cancel()
        stallCheckJob = null
        lastPositionMs = -1L
    }

    private fun startStallDetector() {
        stallCheckJob?.cancel()
        val threshold = (SP.videoPlayerLoadTimeout * 1.5f).toLong().coerceAtLeast(5000L)
        stallCheckJob = coroutineScope.launch {
            var unchangedMs = 0L
            var seekAttempted = false
            while (true) {
                delay(1000L)
                if (videoPlayer.playbackState != Player.STATE_READY || !videoPlayer.isPlaying) {
                    unchangedMs = 0L
                    continue
                }
                val position = videoPlayer.currentPosition
                if (position == lastPositionMs) {
                    unchangedMs += 1000L
                } else {
                    unchangedMs = 0L
                    seekAttempted = false
                    lastPositionMs = position
                }

                if (unchangedMs >= threshold) {
                    if (!seekAttempted && videoPlayer.isCurrentMediaItemLive) {
                        seekAttempted = true
                        videoPlayer.seekToDefaultPosition()
                        unchangedMs = 0L
                        log.w("直播流无进度，已 seek 到直播边沿")
                    } else {
                        log.w("直播流持续无进度，触发换源")
                        triggerError(PlaybackException.LOAD_TIMEOUT)
                        break
                    }
                }
            }
        }
    }

    private val playerListener = object : Player.Listener {
        override fun onVideoSizeChanged(videoSize: VideoSize) {
            triggerResolution(videoSize.width, videoSize.height)

            // 老 SoC 从 1080p 切到 4K 时可能绿屏：重建 renderer 一次
            val isUhd = videoSize.width >= 3840
            if (isUhd && !lastWasUhd && SP.videoPlayerDecoderMode != SP.VideoPlayerDecoderMode.SOFTWARE) {
                lastWasUhd = true
                videoPlayer.currentMediaItem?.localConfiguration?.uri?.let {
                    log.i("切换到 4K，重建解码器")
                    prepare(it)
                }
            } else {
                lastWasUhd = isUhd
            }

            if (SP.videoPlayerAutoFrameRate && videoSize != lastVideoSize) {
                lastVideoSize = videoSize
                // Media3 1.3.1 的 VideoSize 没有 frameRate，帧率来自 Format
                frameRateMatcher.match(metadata.videoFrameRate)
            }
        }

        override fun onTracksChanged(tracks: Tracks) {
            val summary = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }.joinToString(" | ") { g ->
                (0 until g.length).joinToString(",") { i ->
                    val f = g.getTrackFormat(i)
                    "${f.sampleMimeType ?: "?"}/${f.channelCount}ch/${f.sampleRate}Hz" +
                        (if (g.isTrackSupported(i)) "" else "/UNSUPPORTED") +
                        (if (g.isTrackSelected(i)) "/SELECTED" else "")
                }
            }.ifEmpty { "none" }
            PlayerDiagnostics.update { copy(audioTracks = summary) }
            PlayerDiagnostics.event("TracksChanged groups=${tracks.groups.size} audio=[$summary]")
        }

        override fun onPlayerError(ex: Media3PlaybackException) {
            PlayerDiagnostics.event("PlayerError ${ex.errorCodeName}: ${ex.message}")
            // RTSP 在 UDP 无包时可强制切 RTP-over-TCP 重试一次
            if (lastContentType == C.CONTENT_TYPE_RTSP
                && !SP.videoPlayerRtspForceTcp
                && !rtspRetriedWithTcp
            ) {
                rtspRetriedWithTcp = true
                log.w("RTSP UDP 播放失败，改用 RTP-over-TCP 重试")
                videoPlayer.currentMediaItem?.localConfiguration?.uri?.let { prepare(it) }
                return
            }

            // 直播加载位置错误，回到直播边沿
            if (ex.errorCode == Media3PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
                videoPlayer.seekToDefaultPosition()
                videoPlayer.prepare()
                resetStallDetector()
            }
            // 容器类型判断错误时，按顺序尝试其他解析方式
            else if (ex.errorCode == Media3PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED) {
                val uri = videoPlayer.currentMediaItem?.localConfiguration?.uri
                if (uri != null) {
                    val fallback = listOf(
                        C.CONTENT_TYPE_HLS,
                        C.CONTENT_TYPE_DASH,
                        C.CONTENT_TYPE_OTHER,
                    ).firstOrNull { contentTypeAttempts[it] != true }

                    if (fallback != null) prepare(uri, fallback)
                    else triggerError(PlaybackException.UNSUPPORTED_TYPE)
                }
            } else {
                triggerError(PlaybackException(ex.errorCodeName, ex.errorCode))
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_BUFFERING) {
                triggerError(null)
                triggerBuffering(true)
            } else if (playbackState == Player.STATE_READY) {
                triggerReady()
                startStallDetector()

                updatePositionJob?.cancel()
                updatePositionJob = coroutineScope.launch {
                    triggerCurrentPosition(-1)
                    var tick = 0
                    while (true) {
                        triggerCurrentPosition(videoPlayer.currentPosition)
                        if (tick % 2 == 0) updateStatusLine()
                        tick++
                        delay(1000)
                    }
                }
            } else {
                resetStallDetector()
            }

            if (playbackState != Player.STATE_BUFFERING) triggerBuffering(false)
        }
    }

    private val metadataListener = @UnstableApi object : AnalyticsListener {
        override fun onBandwidthEstimate(
            eventTime: AnalyticsListener.EventTime,
            totalLoadTimeMs: Int,
            totalBytesTransferred: Long,
            bitrateEstimate: Long,
        ) {
            NetSpeedMonitor.onMeterBytesTransferred(totalBytesTransferred)
        }

        override fun onVideoInputFormatChanged(
            eventTime: AnalyticsListener.EventTime,
            format: Format,
            decoderReuseEvaluation: DecoderReuseEvaluation?,
        ) {
            metadata = metadata.copy(
                videoMimeType = format.sampleMimeType ?: "",
                videoWidth = format.width,
                videoHeight = format.height,
                videoColor = format.colorInfo?.toLogString() ?: "",
                videoFrameRate = format.frameRate,
                videoBitrate = format.bitrate,
            )
            PlayerDiagnostics.update {
                copy(
                    videoMimeType = metadata.videoMimeType,
                    videoWidth = metadata.videoWidth,
                    videoHeight = metadata.videoHeight,
                    videoFrameRate = metadata.videoFrameRate,
                    updatedAt = System.currentTimeMillis(),
                )
            }
            triggerMetadata(metadata)
        }

        override fun onVideoDecoderInitialized(
            eventTime: AnalyticsListener.EventTime,
            decoderName: String,
            initializedTimestampMs: Long,
            initializationDurationMs: Long,
        ) {
            metadata = metadata.copy(videoDecoder = decoderName)
            PlayerDiagnostics.update { copy(videoDecoder = decoderName) }
            triggerMetadata(metadata)
        }


        override fun onAudioEnabled(eventTime: AnalyticsListener.EventTime, decoderCounters: androidx.media3.exoplayer.DecoderCounters) {
            PlayerDiagnostics.event("AudioEnabled")
        }

        override fun onAudioDisabled(eventTime: AnalyticsListener.EventTime, decoderCounters: androidx.media3.exoplayer.DecoderCounters) {
            PlayerDiagnostics.event("AudioDisabled skipped=${decoderCounters.skippedOutputBufferCount} dropped=${decoderCounters.droppedBufferCount}")
        }

        override fun onAudioCodecError(eventTime: AnalyticsListener.EventTime, audioCodecError: Exception) {
            PlayerDiagnostics.event("AudioCodecError ${audioCodecError.javaClass.simpleName}: ${audioCodecError.message}")
        }

        override fun onAudioSinkError(eventTime: AnalyticsListener.EventTime, audioSinkError: Exception) {
            PlayerDiagnostics.event("AudioSinkError ${audioSinkError.javaClass.simpleName}: ${audioSinkError.message}")
        }

        override fun onAudioTrackInitialized(eventTime: AnalyticsListener.EventTime, audioTrackConfig: AudioSink.AudioTrackConfig) {
            PlayerDiagnostics.event(
                "AudioTrackInit enc=${audioTrackConfig.encoding} sr=${audioTrackConfig.sampleRate} " +
                    "chCfg=${audioTrackConfig.channelConfig} offload=${audioTrackConfig.offload} " +
                    "tunnel=${audioTrackConfig.tunneling} buf=${audioTrackConfig.bufferSize}"
            )
        }

        override fun onAudioTrackReleased(eventTime: AnalyticsListener.EventTime, audioTrackConfig: AudioSink.AudioTrackConfig) {
            PlayerDiagnostics.event(
                "AudioTrackReleased enc=${audioTrackConfig.encoding} sr=${audioTrackConfig.sampleRate} " +
                    "chCfg=${audioTrackConfig.channelConfig} offload=${audioTrackConfig.offload} tunnel=${audioTrackConfig.tunneling}"
            )
        }

        override fun onAudioUnderrun(eventTime: AnalyticsListener.EventTime, bufferSize: Int, bufferSizeMs: Long, elapsedSinceLastFeedMs: Long) {
            audioUnderrunCount++
            val now = System.currentTimeMillis()
            // 欠载可能每秒多次，首次及之后每 5 秒记录一条，避免冲掉关键事件
            if (audioUnderrunCount == 1 || now - lastUnderrunDiagAt >= 5000L) {
                lastUnderrunDiagAt = now
                PlayerDiagnostics.event("AudioUnderrun count=$audioUnderrunCount bufferSize=$bufferSize bufferSizeMs=$bufferSizeMs elapsedSinceLastFeedMs=$elapsedSinceLastFeedMs")
            }
        }

        override fun onAudioInputFormatChanged(
            eventTime: AnalyticsListener.EventTime,
            format: Format,
            decoderReuseEvaluation: DecoderReuseEvaluation?,
        ) {
            metadata = metadata.copy(
                audioMimeType = format.sampleMimeType ?: "",
                audioChannels = format.channelCount,
                audioSampleRate = format.sampleRate,
            )
            PlayerDiagnostics.update { copy(audioMimeType = metadata.audioMimeType) }
            PlayerDiagnostics.event(
                "AudioInputFormat mime=${format.sampleMimeType} ch=${format.channelCount} sr=${format.sampleRate} " +
                    "br=${format.bitrate} codecs=${format.codecs} id=${format.id} lang=${format.language}"
            )
            triggerMetadata(metadata)
        }

        override fun onAudioDecoderInitialized(
            eventTime: AnalyticsListener.EventTime,
            decoderName: String,
            initializedTimestampMs: Long,
            initializationDurationMs: Long,
        ) {
            metadata = metadata.copy(audioDecoder = decoderName)
            PlayerDiagnostics.update { copy(audioDecoder = decoderName) }
            PlayerDiagnostics.event("AudioDecoderInit name=$decoderName initMs=$initializationDurationMs")
            triggerMetadata(metadata)
        }

        override fun onAudioDecoderReleased(eventTime: AnalyticsListener.EventTime, decoderName: String) {
            PlayerDiagnostics.event("AudioDecoderReleased name=$decoderName")
        }
    }

    private fun updateStatusLine() {
        val selected = videoPlayer.currentTracks.groups
            .filter { it.type == C.TRACK_TYPE_AUDIO && it.isTrackSelected(0) }
            .map { it.getTrackFormat(0) }
            .joinToString("+") { "${it.sampleMimeType}@${it.sampleRate}/${it.channelCount}ch" }
            .ifEmpty { "none" }
        val status = "pos=${videoPlayer.currentPosition} state=${videoPlayer.playbackState} " +
            "playing=${videoPlayer.isPlaying} playWhenReady=${videoPlayer.playWhenReady} " +
            "buf=${videoPlayer.totalBufferedDuration} underrunCount=$audioUnderrunCount selAudio=$selected"
        PlayerDiagnostics.update { copy(status = status) }
    }

    private val eventLogger = EventLogger()

    override fun initialize() {
        super.initialize()
        videoPlayer.addListener(playerListener)
        videoPlayer.addAnalyticsListener(metadataListener)
        videoPlayer.addAnalyticsListener(eventLogger)
    }

    override fun release() {
        stallCheckJob?.cancel()
        updatePositionJob?.cancel()
        frameRateMatcher.restore()
        videoPlayer.removeListener(playerListener)
        videoPlayer.removeAnalyticsListener(metadataListener)
        videoPlayer.removeAnalyticsListener(eventLogger)
        videoPlayer.release()
        super.release()
    }

    @UnstableApi
    override fun prepare(url: String) {
        contentTypeAttempts.clear()
        rtspRetriedWithTcp = false
        lastVideoSize = VideoSize.UNKNOWN
        prepare(Uri.parse(url))
    }

    override fun play() = videoPlayer.play().also { PlayerDiagnostics.event("play()") }

    override fun pause() = videoPlayer.pause().also { PlayerDiagnostics.event("pause()") }

    override fun setVideoSurfaceView(surfaceView: SurfaceView) {
        videoPlayer.setVideoSurfaceView(surfaceView)
    }
}
