package com.example.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.example.data.local.ChannelEntity
import com.example.data.model.ChannelStatus
import com.example.data.model.SecurityLevel
import com.example.domain.LinkSecurityAnalyzer
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import okhttp3.OkHttpClient

data class PlayerDiagnostics(
    val title: String,
    val detail: String,
    val suggestedStatus: ChannelStatus,
    val isProtocolOrCorsNote: Boolean = false,
)

data class PlayerUiState(
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val isMuted: Boolean = false,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    val error: PlayerDiagnostics? = null,
)

@OptIn(UnstableApi::class)
class MinhaTvPlayerEngine(
    private val context: Context,
    private val baseHttpClient: OkHttpClient,
    private val onChannelAutoStatus: (channelId: Long, status: ChannelStatus, reason: String) -> Unit,
) {
    private val _uiState = MutableStateFlow(PlayerUiState())
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    private var currentChannel: ChannelEntity? = null
    private var exoPlayer: ExoPlayer? = null

    private val listener =
        object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                val buffering = playbackState == Player.STATE_BUFFERING
                _uiState.update { it.copy(isBuffering = buffering) }
                if (playbackState == Player.STATE_READY) {
                    _uiState.update { it.copy(error = null) }
                    currentChannel?.let { ch ->
                        onChannelAutoStatus(ch.id, ChannelStatus.ONLINE, "Reproduzido com sucesso no player")
                    }
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _uiState.update { it.copy(isPlaying = isPlaying) }
            }

            override fun onVideoSizeChanged(videoSize: androidx.media3.common.VideoSize) {
                _uiState.update {
                    it.copy(videoWidth = videoSize.width, videoHeight = videoSize.height)
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                val ch = currentChannel
                val diag = classifyPlaybackError(error, ch)
                _uiState.update {
                    it.copy(
                        isPlaying = false,
                        isBuffering = false,
                        error = diag,
                    )
                }
                if (ch != null) {
                    onChannelAutoStatus(ch.id, diag.suggestedStatus, diag.title)
                }
            }
        }

    fun getOrCreatePlayer(): ExoPlayer {
        exoPlayer?.let { return it }
        val player =
            ExoPlayer.Builder(context)
                .setVideoScalingMode(C.VIDEO_SCALING_MODE_SCALE_TO_FIT)
                .build()
                .apply {
                    addListener(listener)
                    playWhenReady = true
                }
        exoPlayer = player
        return player
    }

    fun playChannel(channel: ChannelEntity) {
        currentChannel = channel
        val security = LinkSecurityAnalyzer.analyzeUrl(channel.url)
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

        val player = getOrCreatePlayer()
        val headers = HashMap<String, String>()
        if (channel.referrer.isNotBlank()) {
            headers["Referer"] = channel.referrer
        }
        val ua = channel.userAgent.ifBlank { "MinhaTV/1.0 (Android ExoPlayer)" }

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
                .setDefaultRequestProperties(headers)

        val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory)
        val mediaItemBuilder = MediaItem.Builder().setUri(channel.url)
        val lower = channel.url.lowercase()
        when {
            lower.contains(".m3u8") -> mediaItemBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
            lower.contains(".mpd") -> mediaItemBuilder.setMimeType(MimeTypes.APPLICATION_MPD)
        }

        _uiState.update { it.copy(isBuffering = true, error = null) }
        val mediaSource = mediaSourceFactory.createMediaSource(mediaItemBuilder.build())
        player.setMediaSource(mediaSource)
        player.prepare()
        player.playWhenReady = true
    }

    fun togglePlayPause() {
        val player = exoPlayer ?: return
        if (player.isPlaying) {
            player.pause()
        } else {
            if (player.playbackState == Player.STATE_IDLE || player.playbackState == Player.STATE_ENDED) {
                currentChannel?.let { playChannel(it) }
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

    fun reload() {
        currentChannel?.let { playChannel(it) }
    }

    fun stop() {
        exoPlayer?.stop()
        _uiState.update { it.copy(isPlaying = false, isBuffering = false) }
    }

    fun release() {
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
                val codeMatch = Regex("""Response code:\s*(\d{3})""").find(msg)
                val code = codeMatch?.groupValues?.getOrNull(1)?.toIntOrNull()
                when (code) {
                    401, 403, 429 ->
                        PlayerDiagnostics(
                            title = "Acesso recusado pelo servidor (HTTP $code)",
                            detail = "O servidor bloqueou a reprodução (token expirado, User-Agent/Referer obrigatório ou restrição geográfica). Não foi marcado como offline.",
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
                            append("Não foi possível conectar ao servidor do canal.")
                            if (isHttpCleartext) {
                                append("\nNota: este link usa HTTP simples; em navegadores HTTPS ele também falharia por bloqueio de conteúdo misto.")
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
                    detail = "O servidor respondeu, mas o formato do vídeo/áudio não é suportado por este dispositivo ou não é um stream válido. Não foi marcado como offline.",
                    suggestedStatus = ChannelStatus.UNVERIFIABLE,
                    isProtocolOrCorsNote = true,
                )

            PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED,
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED ->
                PlayerDiagnostics(
                    title = "Playlist ou fluxo HLS malformado",
                    detail = "O servidor retornou conteúdo inválido (ex.: página HTML, erro de redirecionamento ou manifesto corrompido).",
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
