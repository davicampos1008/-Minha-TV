package com.example.player

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackGroup
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import com.example.data.local.ChannelEntity
import com.example.data.model.ChannelStatus
import com.example.data.model.SecurityLevel
import com.example.domain.LinkSecurityAnalyzer
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient

data class PlayerDiagnostics(
    val title: String,
    val detail: String,
    val suggestedStatus: ChannelStatus,
    val isProtocolOrCorsNote: Boolean = false,
)

data class VideoQualityTrack(
    val id: String,
    val label: String,
    val height: Int,
    val bitrate: Int,
    val groupIndex: Int,
    val trackIndex: Int,
    val isSelected: Boolean,
)

data class EmbeddedSubtitleTrack(
    val id: String,
    val label: String,
    val language: String,
    val groupIndex: Int,
    val trackIndex: Int,
    val isSelected: Boolean,
)

data class EmbeddedAudioTrack(
    val id: String,
    val label: String,
    val language: String,
    val groupIndex: Int,
    val trackIndex: Int,
    val isSelected: Boolean,
)

data class PlayerUiState(
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val isMuted: Boolean = false,
    val playbackSpeed: Float = 1.0f,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    val bufferedPercentage: Int = 0,
    val videoBitrateKbps: Int = 0,
    val currentPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    val activeStreamUrl: String = "",
    val activeSubtitleLabel: String? = null,
    val videoQualities: List<VideoQualityTrack> = emptyList(),
    val embeddedSubtitles: List<EmbeddedSubtitleTrack> = emptyList(),
    val embeddedAudioTracks: List<EmbeddedAudioTrack> = emptyList(),
    val subtitlesEnabled: Boolean = true,
    val error: PlayerDiagnostics? = null,
)

@OptIn(UnstableApi::class)
class MinhaTvPlayerEngine(
    private val context: Context,
    private val baseHttpClient: OkHttpClient,
    private val onChannelAutoStatus: (channelId: Long, status: ChannelStatus, reason: String) -> Unit,
    private val onCuratedFailoverTrigger: ((reason: String) -> Unit)? = null,
    private val onWatchFailoverTrigger: ((reason: String) -> Unit)? = null,
    private val onPositionUpdate: ((contentId: Long, positionMs: Long, durationMs: Long) -> Unit)? = null,
    private val onAnyPositionUpdate: ((positionMs: Long, durationMs: Long) -> Unit)? = null,
) {
    private val _uiState = MutableStateFlow(PlayerUiState())
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    private val watchdogScope = CoroutineScope(Dispatchers.Main.immediate + Job())
    private var firstFrameWatchdogJob: Job? = null
    private var stallWatchdogJob: Job? = null
    private var positionTickerJob: Job? = null

    private var currentChannel: ChannelEntity? = null
    private var activeContentId: Long? = null
    private var enableWatchFailover: Boolean = false
    private var pendingResumePositionMs: Long = 0L
    private var activeHeaders: Map<String, String> = emptyMap()
    private var activeMediaUrl: String = ""
    private var activeSubtitles: List<MediaItem.SubtitleConfiguration> = emptyList()
    private var hasRenderedFirstFrame = false
    private var exoPlayer: ExoPlayer? = null
    private var lastTracks: Tracks = Tracks.EMPTY

    private val listener =
        object : Player.Listener {
            override fun onRenderedFirstFrame() {
                hasRenderedFirstFrame = true
                firstFrameWatchdogJob?.cancel()
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                val buffering = playbackState == Player.STATE_BUFFERING
                _uiState.update { it.copy(isBuffering = buffering) }
                if (buffering && (activeContentId != null || enableWatchFailover)) {
                    startStallWatchdog()
                } else {
                    stallWatchdogJob?.cancel()
                }
                if (playbackState == Player.STATE_READY) {
                    hasRenderedFirstFrame = true
                    firstFrameWatchdogJob?.cancel()
                    stallWatchdogJob?.cancel()
                    _uiState.update { it.copy(error = null) }
                    val pendingSeek = pendingResumePositionMs
                    if (pendingSeek > 2000L) {
                        pendingResumePositionMs = 0L
                        exoPlayer?.seekTo(pendingSeek)
                    }
                    currentChannel?.let { ch ->
                        if (ch.id > 0L) {
                            onChannelAutoStatus(ch.id, ChannelStatus.ONLINE, "Reproduzido com sucesso no player")
                        }
                    }
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _uiState.update { it.copy(isPlaying = isPlaying) }
                if (isPlaying) {
                    startPositionTicker()
                } else {
                    positionTickerJob?.cancel()
                    saveCurrentPositionNow()
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                lastTracks = tracks
                val qualities = extractVideoQualities(tracks)
                val textTracks = extractEmbeddedSubtitles(tracks)
                val audioTracks = extractEmbeddedAudioTracks(tracks)
                val selectedEmbeddedText = textTracks.firstOrNull { it.isSelected }?.label
                _uiState.update { cur ->
                    val effectiveSubtitleLabel =
                        when {
                            activeSubtitles.isNotEmpty() -> cur.activeSubtitleLabel
                            !cur.subtitlesEnabled -> null
                            else -> selectedEmbeddedText
                        }
                    cur.copy(
                        videoQualities = qualities,
                        embeddedSubtitles = textTracks,
                        embeddedAudioTracks = audioTracks,
                        activeSubtitleLabel = effectiveSubtitleLabel,
                    )
                }
            }

            override fun onVideoSizeChanged(videoSize: androidx.media3.common.VideoSize) {
                _uiState.update {
                    it.copy(videoWidth = videoSize.width, videoHeight = videoSize.height)
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                firstFrameWatchdogJob?.cancel()
                stallWatchdogJob?.cancel()
                val ch = currentChannel
                val diag = classifyPlaybackError(error, ch)
                _uiState.update {
                    it.copy(
                        isPlaying = false,
                        isBuffering = false,
                        error = diag,
                    )
                }
                if (ch != null && ch.id > 0L) {
                    onChannelAutoStatus(ch.id, diag.suggestedStatus, diag.title)
                }
                if (activeContentId != null) {
                    onCuratedFailoverTrigger?.invoke(diag.title)
                } else if (enableWatchFailover) {
                    onWatchFailoverTrigger?.invoke(diag.title)
                }
            }
        }

    private var trackSelectorRef: DefaultTrackSelector? = null

    fun applyNetworkFluidityProfile(
        lowBandwidthFluid: Boolean,
        preferredQuality: String = "AUTO",
    ) {
        val selector = trackSelectorRef ?: return
        val builder =
            selector.buildUponParameters()
                .setAllowVideoMixedMimeTypeAdaptiveness(true)
                .setAllowAudioMixedMimeTypeAdaptiveness(true)
                .setExceedVideoConstraintsIfNecessary(true)
                .setForceLowestBitrate(false)

        when {
            lowBandwidthFluid -> {
                builder
                    .setMaxVideoSize(1280, 720)
                    .setMaxVideoBitrate(2_400_000)
            }
            preferredQuality.equals("720P", ignoreCase = true) -> {
                builder
                    .setMaxVideoSize(1280, 720)
                    .setMaxVideoBitrate(3_800_000)
            }
            preferredQuality.equals("1080P", ignoreCase = true) -> {
                builder
                    .setMaxVideoSize(1920, 1080)
                    .setMaxVideoBitrate(8_500_000)
            }
            else -> {
                builder.clearVideoSizeConstraints().setMaxVideoBitrate(Int.MAX_VALUE)
            }
        }
        selector.parameters = builder.build()
    }

    fun getOrCreatePlayer(): ExoPlayer {
        exoPlayer?.let { return it }
        // Fast-start + anti-freeze adaptive buffer (1s initial playback, 2.5s rebuffer, up to 50s ahead + 10s back-buffer)
        val renderersFactory =
            DefaultRenderersFactory(context)
                .setEnableDecoderFallback(true)
        val trackSelector =
            DefaultTrackSelector(context).apply {
                parameters =
                    buildUponParameters()
                        .setAllowVideoMixedMimeTypeAdaptiveness(true)
                        .setAllowAudioMixedMimeTypeAdaptiveness(true)
                        .setExceedVideoConstraintsIfNecessary(true)
                        .setPreferredAudioLanguages("pt-BR", "pt", "por")
                        .setPreferredTextLanguages("pt-BR", "pt", "por", "pob")
                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                        .build()
            }
        trackSelectorRef = trackSelector
        val loadControl =
            DefaultLoadControl.Builder()
                .setBufferDurationsMs(
                    15_000,
                    50_000,
                    1_000,
                    2_500,
                )
                .setBackBuffer(10_000, true)
                .setPrioritizeTimeOverSizeThresholds(true)
                .build()
        val player =
            ExoPlayer.Builder(context, renderersFactory)
                .setTrackSelector(trackSelector)
                .setLoadControl(loadControl)
                .setVideoScalingMode(C.VIDEO_SCALING_MODE_SCALE_TO_FIT)
                .build()
                .apply {
                    addListener(listener)
                    playWhenReady = true
                }
        exoPlayer = player
        return player
    }

    fun showResolvingOnlineStream() {
        firstFrameWatchdogJob?.cancel()
        stallWatchdogJob?.cancel()
        exoPlayer?.stop()
        _uiState.update {
            it.copy(
                isPlaying = false,
                isBuffering = true,
                error = null,
            )
        }
    }

    fun showCustomPlaybackError(title: String, detail: String) {
        firstFrameWatchdogJob?.cancel()
        stallWatchdogJob?.cancel()
        exoPlayer?.stop()
        _uiState.update {
            it.copy(
                isPlaying = false,
                isBuffering = false,
                error =
                    PlayerDiagnostics(
                        title = title,
                        detail = detail,
                        suggestedStatus = ChannelStatus.UNVERIFIABLE,
                    ),
            )
        }
    }

    fun playChannel(
        channel: ChannelEntity,
        resumePositionMs: Long = 0L,
        extraHeaders: Map<String, String> = emptyMap(),
        enableFailover: Boolean = false,
    ) {
        activeContentId = null
        enableWatchFailover = enableFailover
        pendingResumePositionMs = resumePositionMs
        activeSubtitles = emptyList()
        firstFrameWatchdogJob?.cancel()
        stallWatchdogJob?.cancel()
        currentChannel = channel

        val headers = HashMap<String, String>()
        extraHeaders.forEach { (k, v) ->
            if (k.isNotBlank() && v.isNotBlank()) headers[k] = v
        }
        if (channel.referrer.isNotBlank() && !headers.containsKey("Referer")) headers["Referer"] = channel.referrer
        if (channel.userAgent.isNotBlank() && !headers.containsKey("User-Agent")) headers["User-Agent"] = channel.userAgent
        playUrlInternal(channel.url, headers, resumeMs = resumePositionMs)
        if (enableFailover) {
            startFirstFrameWatchdog()
        }
    }

    fun playCuratedStream(
        contentId: Long,
        title: String,
        streamUrl: String,
        headers: Map<String, String>,
        resumePositionMs: Long = 0L,
    ) {
        activeContentId = contentId
        enableWatchFailover = false
        pendingResumePositionMs = resumePositionMs
        currentChannel =
            ChannelEntity(
                id = -contentId,
                sourceId = 0L,
                name = title,
                url = streamUrl,
                logoUrl = "",
                groupTitle = "",
                tvgId = "",
                userAgent = headers["User-Agent"].orEmpty(),
                referrer = headers["Referer"].orEmpty(),
                rawExtinf = "",
            )
        playUrlInternal(streamUrl, headers, resumePositionMs)
        startFirstFrameWatchdog()
    }

    fun attachSubtitle(uri: Uri, label: String, mimeType: String? = null) {
        val detectedMime =
            mimeType ?: when {
                uri.toString().lowercase().contains(".vtt") -> MimeTypes.TEXT_VTT
                uri.toString().lowercase().contains(".ass") || uri.toString().lowercase().contains(".ssa") -> MimeTypes.TEXT_SSA
                else -> MimeTypes.APPLICATION_SUBRIP
            }
        val config =
            MediaItem.SubtitleConfiguration.Builder(uri)
                .setMimeType(detectedMime)
                .setLanguage("pt")
                .setLabel(label)
                .setSelectionFlags(C.SELECTION_FLAG_DEFAULT or C.SELECTION_FLAG_FORCED)
                .build()
        activeSubtitles = listOf(config)
        exoPlayer?.let { player ->
            player.trackSelectionParameters =
                player.trackSelectionParameters
                    .buildUpon()
                    .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                    .build()
        }
        val curPos = exoPlayer?.currentPosition ?: 0L
        _uiState.update { it.copy(activeSubtitleLabel = label, subtitlesEnabled = true) }
        if (activeMediaUrl.isNotBlank()) {
            playUrlInternal(activeMediaUrl, activeHeaders, resumeMs = curPos)
        }
    }

    fun selectEmbeddedSubtitle(track: EmbeddedSubtitleTrack?) {
        val player = exoPlayer ?: return
        val builder = player.trackSelectionParameters.buildUpon()
        if (track == null) {
            activeSubtitles = emptyList()
            builder.clearOverridesOfType(C.TRACK_TYPE_TEXT)
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            player.trackSelectionParameters = builder.build()
            _uiState.update { it.copy(activeSubtitleLabel = null, subtitlesEnabled = false) }
        } else {
            val textGroups = lastTracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }
            val targetGroup: TrackGroup? = textGroups.getOrNull(track.groupIndex)?.mediaTrackGroup
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            if (targetGroup != null) {
                builder.setOverrideForType(TrackSelectionOverride(targetGroup, track.trackIndex))
            }
            player.trackSelectionParameters = builder.build()
            _uiState.update { it.copy(activeSubtitleLabel = track.label, subtitlesEnabled = true) }
        }
    }

    fun selectEmbeddedAudio(track: EmbeddedAudioTrack?) {
        val player = exoPlayer ?: return
        val builder = player.trackSelectionParameters.buildUpon()
        if (track == null) {
            builder.clearOverridesOfType(C.TRACK_TYPE_AUDIO)
        } else {
            val audioGroups = lastTracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
            val targetGroup: TrackGroup? = audioGroups.getOrNull(track.groupIndex)?.mediaTrackGroup
            if (targetGroup != null) {
                builder.setOverrideForType(TrackSelectionOverride(targetGroup, track.trackIndex))
            }
        }
        player.trackSelectionParameters = builder.build()
    }

    fun clearSubtitle() {
        val hadExternal = activeSubtitles.isNotEmpty()
        activeSubtitles = emptyList()
        exoPlayer?.let { player ->
            player.trackSelectionParameters =
                player.trackSelectionParameters
                    .buildUpon()
                    .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                    .build()
        }
        val curPos = exoPlayer?.currentPosition ?: 0L
        _uiState.update { it.copy(activeSubtitleLabel = null, subtitlesEnabled = false) }
        if (hadExternal && activeMediaUrl.isNotBlank()) {
            playUrlInternal(activeMediaUrl, activeHeaders, resumeMs = curPos)
        }
    }

    fun selectVideoQuality(option: VideoQualityTrack?) {
        val player = exoPlayer ?: return
        val builder = player.trackSelectionParameters.buildUpon()
        if (option == null) {
            builder.clearOverridesOfType(C.TRACK_TYPE_VIDEO)
        } else {
            val videoGroups = lastTracks.groups.filter { it.type == C.TRACK_TYPE_VIDEO }
            val targetGroup: TrackGroup? = videoGroups.getOrNull(option.groupIndex)?.mediaTrackGroup
            if (targetGroup != null) {
                builder.setOverrideForType(TrackSelectionOverride(targetGroup, option.trackIndex))
            }
        }
        player.trackSelectionParameters = builder.build()
    }

    fun showAllServersFailedError(detail: String) {
        firstFrameWatchdogJob?.cancel()
        stallWatchdogJob?.cancel()
        exoPlayer?.stop()
        _uiState.update {
            it.copy(
                isPlaying = false,
                isBuffering = false,
                error =
                    PlayerDiagnostics(
                        title = "Todos os servidores falharam",
                        detail = detail,
                        suggestedStatus = ChannelStatus.OFFLINE,
                    ),
            )
        }
    }

    private fun playUrlInternal(
        streamUrl: String,
        headers: Map<String, String>,
        resumeMs: Long,
    ) {
        val security = LinkSecurityAnalyzer.analyzeUrl(streamUrl)
        if (security.level == SecurityLevel.DANGEROUS) {
            exoPlayer?.stop()
            exoPlayer?.clearMediaItems()
            _uiState.update {
                it.copy(
                    isPlaying = false,
                    isBuffering = false,
                    error =
                        PlayerDiagnostics(
                            title = "Link bloqueado pela verificação de segurança",
                            detail = security.reasons.joinToString("\n"),
                            suggestedStatus = ChannelStatus.UNVERIFIABLE,
                        ),
                )
            }
            return
        }

        activeMediaUrl = streamUrl
        activeHeaders = headers
        pendingResumePositionMs = resumeMs
        hasRenderedFirstFrame = false

        val player = getOrCreatePlayer()
        val reqHeaders = HashMap<String, String>()
        var ua = "MinhaTV/1.0 (Android ExoPlayer)"
        headers.forEach { (k, v) ->
            if (k.equals("User-Agent", ignoreCase = true) && v.isNotBlank()) ua = v
            else if (k.isNotBlank() && v.isNotBlank()) reqHeaders[k] = v
        }

        val callClient =
            baseHttpClient.newBuilder()
                .connectTimeout(12, TimeUnit.SECONDS)
                .readTimeout(18, TimeUnit.SECONDS)
                .followRedirects(true)
                .followSslRedirects(true)
                .build()

        val dataSourceFactory =
            OkHttpDataSource.Factory(callClient)
                .setUserAgent(ua)
                .setDefaultRequestProperties(reqHeaders)

        val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory)
        val mediaItemBuilder = MediaItem.Builder().setUri(streamUrl)
        val lower = streamUrl.lowercase()
        when {
            lower.contains(".m3u8") -> mediaItemBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
            lower.contains(".mpd") -> mediaItemBuilder.setMimeType(MimeTypes.APPLICATION_MPD)
        }
        if (activeSubtitles.isNotEmpty()) {
            mediaItemBuilder.setSubtitleConfigurations(activeSubtitles)
        }

        _uiState.update {
            it.copy(
                isBuffering = true,
                error = null,
                activeStreamUrl = streamUrl,
                videoQualities = emptyList(),
                embeddedSubtitles = emptyList(),
                embeddedAudioTracks = emptyList(),
                activeSubtitleLabel = if (activeSubtitles.isNotEmpty()) it.activeSubtitleLabel else null,
            )
        }
        val mediaSource = mediaSourceFactory.createMediaSource(mediaItemBuilder.build())
        player.setMediaSource(mediaSource)
        player.prepare()
        player.playWhenReady = true
    }

    private fun startFirstFrameWatchdog() {
        firstFrameWatchdogJob?.cancel()
        firstFrameWatchdogJob =
            watchdogScope.launch {
                delay(10_000L)
                if (!hasRenderedFirstFrame) {
                    if (activeContentId != null) {
                        onCuratedFailoverTrigger?.invoke("Timeout de 10s sem primeiro quadro")
                    } else if (enableWatchFailover) {
                        onWatchFailoverTrigger?.invoke("Timeout de 10s sem primeiro quadro")
                    }
                }
            }
    }

    private fun startStallWatchdog() {
        stallWatchdogJob?.cancel()
        stallWatchdogJob =
            watchdogScope.launch {
                delay(8_000L)
                val player = exoPlayer
                if (player != null && player.playbackState == Player.STATE_BUFFERING) {
                    if (activeContentId != null) {
                        onCuratedFailoverTrigger?.invoke("Buffer travado por mais de 8s")
                    } else if (enableWatchFailover) {
                        onWatchFailoverTrigger?.invoke("Buffer travado por mais de 8s")
                    }
                }
            }
    }

    private fun startPositionTicker() {
        positionTickerJob?.cancel()
        positionTickerJob =
            watchdogScope.launch {
                while (isActive) {
                    val player = exoPlayer
                    if (player != null) {
                        val pos = player.currentPosition.coerceAtLeast(0L)
                        val dur = player.duration.takeIf { it > 0L } ?: 0L
                        val bufPct = player.bufferedPercentage.coerceIn(0, 100)
                        val brKbps = ((player.videoFormat?.bitrate ?: 0).coerceAtLeast(0)) / 1000
                        _uiState.update {
                            it.copy(
                                currentPositionMs = pos,
                                durationMs = dur,
                                bufferedPercentage = bufPct,
                                videoBitrateKbps = brKbps,
                            )
                        }
                        if (pos > 0L) {
                            activeContentId?.let { cid -> onPositionUpdate?.invoke(cid, pos, dur) }
                            onAnyPositionUpdate?.invoke(pos, dur)
                        }
                    }
                    delay(1000L)
                }
            }
    }

    private fun saveCurrentPositionNow() {
        val player = exoPlayer ?: return
        val pos = player.currentPosition.coerceAtLeast(0L)
        val dur = player.duration.takeIf { it > 0L } ?: 0L
        if (pos > 0L) {
            activeContentId?.let { cid -> onPositionUpdate?.invoke(cid, pos, dur) }
            onAnyPositionUpdate?.invoke(pos, dur)
        }
    }

    private fun extractVideoQualities(tracks: Tracks): List<VideoQualityTrack> {
        val out = mutableListOf<VideoQualityTrack>()
        val videoGroups = tracks.groups.filter { it.type == C.TRACK_TYPE_VIDEO }
        videoGroups.forEachIndexed { gIdx, group ->
            for (tIdx in 0 until group.length) {
                if (!group.isTrackSupported(tIdx)) continue
                val fmt = group.getTrackFormat(tIdx)
                val h = fmt.height.takeIf { it > 0 } ?: 0
                val br = fmt.bitrate.takeIf { it > 0 } ?: 0
                val label =
                    buildString {
                        if (h > 0) append("${h}p") else append("Vídeo")
                        if (br > 0) append(" (${br / 1000} kbps)")
                    }
                out +=
                    VideoQualityTrack(
                        id = "$gIdx:$tIdx",
                        label = label,
                        height = h,
                        bitrate = br,
                        groupIndex = gIdx,
                        trackIndex = tIdx,
                        isSelected = group.isTrackSelected(tIdx),
                    )
            }
        }
        return out.sortedByDescending { it.height * 10_000 + it.bitrate }
    }

    private fun extractEmbeddedSubtitles(tracks: Tracks): List<EmbeddedSubtitleTrack> {
        val out = mutableListOf<EmbeddedSubtitleTrack>()
        val textGroups = tracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }
        textGroups.forEachIndexed { gIdx, group ->
            for (tIdx in 0 until group.length) {
                if (!group.isTrackSupported(tIdx)) continue
                val fmt = group.getTrackFormat(tIdx)
                val lang = fmt.language.orEmpty().trim()
                val displayLang = formatTrackLanguage(lang)
                val label =
                    listOfNotNull(
                        fmt.label?.takeIf { it.isNotBlank() },
                        displayLang.takeIf { it.isNotBlank() && fmt.label?.contains(it, ignoreCase = true) != true },
                    ).joinToString(" • ").ifBlank { "Legenda #${out.size + 1}" }
                out +=
                    EmbeddedSubtitleTrack(
                        id = "txt:$gIdx:$tIdx",
                        label = label,
                        language = lang,
                        groupIndex = gIdx,
                        trackIndex = tIdx,
                        isSelected = group.isTrackSelected(tIdx),
                    )
            }
        }
        return out
    }

    private fun extractEmbeddedAudioTracks(tracks: Tracks): List<EmbeddedAudioTrack> {
        val out = mutableListOf<EmbeddedAudioTrack>()
        val audioGroups = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
        audioGroups.forEachIndexed { gIdx, group ->
            for (tIdx in 0 until group.length) {
                if (!group.isTrackSupported(tIdx)) continue
                val fmt = group.getTrackFormat(tIdx)
                val lang = fmt.language.orEmpty().trim()
                val displayLang = formatTrackLanguage(lang)
                val label =
                    listOfNotNull(
                        fmt.label?.takeIf { it.isNotBlank() },
                        displayLang.takeIf { it.isNotBlank() && fmt.label?.contains(it, ignoreCase = true) != true },
                    ).joinToString(" • ").ifBlank { "Áudio #${out.size + 1}" }
                out +=
                    EmbeddedAudioTrack(
                        id = "aud:$gIdx:$tIdx",
                        label = label,
                        language = lang,
                        groupIndex = gIdx,
                        trackIndex = tIdx,
                        isSelected = group.isTrackSelected(tIdx),
                    )
            }
        }
        return out
    }

    private fun formatTrackLanguage(code: String): String =
        when (code.lowercase()) {
            "pt-br", "pt_br", "pob", "pb" -> "Português (BR)"
            "pt", "por" -> "Português"
            "en", "eng" -> "Inglês"
            "es", "spa" -> "Espanhol"
            "ja", "jpn" -> "Japonês"
            "fr", "fra", "fre" -> "Francês"
            "it", "ita" -> "Italiano"
            "de", "deu", "ger" -> "Alemão"
            "" -> ""
            else -> code.uppercase()
        }

    fun togglePlayPause() {
        val player = exoPlayer ?: return
        if (player.isPlaying) {
            player.pause()
        } else {
            if (player.playbackState == Player.STATE_IDLE || player.playbackState == Player.STATE_ENDED) {
                reload()
            } else {
                player.play()
            }
        }
    }

    fun toggleMute() {
        val player = exoPlayer ?: return
        val nextMuted = !_uiState.value.isMuted
        player.volume = if (nextMuted) 0f else 1f
        _uiState.update { it.copy(isMuted = nextMuted) }
    }

    fun seekTo(positionMs: Long) {
        val player = exoPlayer ?: return
        val dur = player.duration.takeIf { it > 0L } ?: Long.MAX_VALUE
        val target = positionMs.coerceIn(0L, dur)
        player.seekTo(target)
        _uiState.update { it.copy(currentPositionMs = target) }
    }

    fun seekBy(deltaMs: Long) {
        val player = exoPlayer ?: return
        val cur = player.currentPosition.coerceAtLeast(0L)
        seekTo(cur + deltaMs)
    }

    fun setPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.5f, 2.0f)
        exoPlayer?.setPlaybackSpeed(clamped)
        _uiState.update { it.copy(playbackSpeed = clamped) }
    }

    fun reload() {
        if (activeMediaUrl.isNotBlank()) {
            playUrlInternal(activeMediaUrl, activeHeaders, resumeMs = exoPlayer?.currentPosition ?: 0L)
        } else {
            currentChannel?.let { playChannel(it) }
        }
    }

    fun stop() {
        firstFrameWatchdogJob?.cancel()
        stallWatchdogJob?.cancel()
        positionTickerJob?.cancel()
        saveCurrentPositionNow()
        exoPlayer?.stop()
        _uiState.update { it.copy(isPlaying = false, isBuffering = false) }
    }

    fun release() {
        firstFrameWatchdogJob?.cancel()
        stallWatchdogJob?.cancel()
        positionTickerJob?.cancel()
        saveCurrentPositionNow()
        exoPlayer?.removeListener(listener)
        exoPlayer?.release()
        exoPlayer = null
    }

    private fun classifyPlaybackError(
        error: PlaybackException,
        channel: ChannelEntity?,
    ): PlayerDiagnostics {
        val msg = error.cause?.message ?: error.message.orEmpty()
        val url = channel?.url.orEmpty()
        val isHttpCleartext = url.startsWith("http://", ignoreCase = true)

        return when (error.errorCode) {
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS -> {
                val code = Regex("""Response code:\s*(\d{3})""").find(msg)?.groupValues?.getOrNull(1)?.toIntOrNull()
                when (code) {
                    401, 403, 429 ->
                        PlayerDiagnostics(
                            title = "Acesso recusado pelo servidor (HTTP $code)",
                            detail = "O servidor bloqueou a reprodução (token expirado, User-Agent/Referer obrigatório ou restrição geográfica).",
                            suggestedStatus = ChannelStatus.UNVERIFIABLE,
                            isProtocolOrCorsNote = true,
                        )
                    404, 410 ->
                        PlayerDiagnostics(
                            title = "Canal não encontrado (HTTP $code)",
                            detail = "O endereço do fluxo retornou HTTP $code e parece fora do ar.",
                            suggestedStatus = ChannelStatus.OFFLINE,
                        )
                    else ->
                        PlayerDiagnostics(
                            title = "Erro HTTP ${code ?: ""} ao abrir o fluxo",
                            detail = msg.ifBlank { "O servidor retornou erro HTTP." },
                            suggestedStatus = ChannelStatus.OFFLINE,
                        )
                }
            }
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
                PlayerDiagnostics(
                    title = "Falha de conexão ou tempo esgotado",
                    detail =
                        buildString {
                            append("Não foi possível conectar ao servidor.")
                            if (isHttpCleartext) {
                                append("\nNota: este link usa HTTP simples.")
                            }
                        },
                    suggestedStatus = ChannelStatus.OFFLINE,
                )
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
            PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED,
            PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED ->
                PlayerDiagnostics(
                    title = "Formato ou codec não suportado",
                    detail = "O formato de vídeo/áudio não é suportado por este dispositivo.",
                    suggestedStatus = ChannelStatus.UNVERIFIABLE,
                    isProtocolOrCorsNote = true,
                )
            PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED,
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED ->
                PlayerDiagnostics(
                    title = "Playlist ou fluxo malformado",
                    detail = "O servidor retornou conteúdo inválido ou corrompido.",
                    suggestedStatus = ChannelStatus.UNVERIFIABLE,
                    isProtocolOrCorsNote = true,
                )
            else ->
                PlayerDiagnostics(
                    title = "Não foi possível reproduzir (${error.errorCodeName})",
                    detail = msg.ifBlank { "Erro desconhecido durante a reprodução." },
                    suggestedStatus = ChannelStatus.UNVERIFIABLE,
                    isProtocolOrCorsNote = true,
                )
        }
    }
}
