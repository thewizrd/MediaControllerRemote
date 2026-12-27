package com.thewizrd.mediacontroller.remote.viewmodels

import android.app.Application
import android.content.ComponentName
import android.os.Bundle
import android.util.Log
import androidx.annotation.FloatRange
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.thewizrd.mediacontroller.remote.model.AMRemoteCommand
import com.thewizrd.mediacontroller.remote.model.AppleMusicControlButtons
import com.thewizrd.mediacontroller.remote.model.MediaPlaybackAutoRepeatMode
import com.thewizrd.mediacontroller.remote.model.PlayPauseStopButtonState
import com.thewizrd.mediacontroller.remote.model.SessionInfo
import com.thewizrd.mediacontroller.remote.model.TrackData
import com.thewizrd.mediacontroller.remote.model.VolumeState
import com.thewizrd.mediacontroller.remote.services.background.AMControllerService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

class MediaControllerViewModel internal constructor(
    private val ctx: Application,
    private val controllerFactory: suspend (MediaController.Listener) -> MediaController,
    autoInit: Boolean
) : AndroidViewModel(ctx) {
    constructor(ctx: Application) : this(
        ctx = ctx,
        controllerFactory = { listener ->
            MediaController.Builder(
                ctx,
                SessionToken(ctx, ComponentName(ctx, AMControllerService::class.java))
            )
                .setListener(listener)
                .buildAsync()
                .await()
        },
        autoInit = true
    )

    private var controller: MediaController? = null

    private val moshi = Moshi.Builder().build()
    private val sessionListAdapter by lazy {
        val type = Types.newParameterizedType(List::class.java, SessionInfo::class.java)
        moshi.adapter<List<SessionInfo>>(type).lenient()
    }

    private val _playerState = MutableStateFlow(AMPlayerState())
    private val _sessions = MutableStateFlow<List<SessionInfo>>(emptyList())
    private val _controllerState = MutableStateFlow(ControllerState.LOADING)

    val playerState = _playerState.stateIn(
        viewModelScope,
        SharingStarted.Lazily,
        _playerState.value
    )

    val sessions = _sessions.stateIn(
        viewModelScope,
        SharingStarted.Lazily,
        _sessions.value
    )

    val controllerState = _controllerState.stateIn(
        viewModelScope,
        SharingStarted.Lazily,
        _controllerState.value
    )

    init {
        if (autoInit) {
            initController()
        }
    }

    fun initController() {
        viewModelScope.launch {
            if (controller == null) {
                runCatching {
                    val listener = object : MediaController.Listener {
                        override fun onDisconnected(controller: MediaController) {
                            super.onDisconnected(controller)
                            _sessions.value = emptyList()
                            _controllerState.update { ControllerState.DISCONNECTED }
                        }

                        override fun onExtrasChanged(controller: MediaController, extras: Bundle) {
                            super.onExtrasChanged(controller, extras)
                            updateSessionsFromExtras(extras)
                        }
                    }

                    controllerFactory(listener)
                        .also {
                            it.addListener(mediaControllerListener)
                            controller = it
                            updateSessionsFromExtras(it.sessionExtras)

                            if (!it.isLoading) {
                                updatePlayerState()
                                _controllerState.update { ControllerState.CONNECTED }
                            }
                        }
                }.onFailure {
                    if (it is CancellationException) throw it
                    Log.e("MediaControllerVM", "Error connecting MediaController", it)
                    _controllerState.update { ControllerState.DISCONNECTED }
                }
            }
        }
    }

    fun releaseController() {
        controller?.release()
    }

    private fun updatePlayerState() {
        controller?.let { controller ->
            val mediaMetadata = controller.mediaMetadata
            val hasTrack = controller.mediaItemCount > 0 && mediaMetadata != MediaMetadata.EMPTY

            _playerState.update {
                it.copy(
                    trackData = if (hasTrack) {
                        TrackData(
                            duration = controller.duration.div(1000).toInt(),
                            name = mediaMetadata.title?.toString(),
                            artist = mediaMetadata.artist?.toString(),
                            album = mediaMetadata.albumTitle?.toString(),
                            progress = controller.contentPosition.div(1000).toInt(),
                        )
                    } else {
                        null
                    },
                    artwork = if (hasTrack) Artwork(mediaMetadata.artworkData) else null,
                    isPlaying = controller.isPlaying,
                    playPauseStopButtonState = when (controller.isPlaying) {
                        true -> PlayPauseStopButtonState.PAUSE
                        else -> PlayPauseStopButtonState.PLAY
                    },
                    skipBackEnabled = controller.isCommandAvailable(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM),
                    skipForwardEnabled = controller.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM),
                    shuffleEnabled = controller.shuffleModeEnabled,
                    seekEnabled = controller.isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM),
                    repeatMode = when (controller.repeatMode) {
                        Player.REPEAT_MODE_ONE -> MediaPlaybackAutoRepeatMode.TRACK
                        Player.REPEAT_MODE_ALL -> MediaPlaybackAutoRepeatMode.LIST
                        else -> MediaPlaybackAutoRepeatMode.NONE
                    },
                    isRadio = controller.isCurrentMediaItemLive,
                    volumeState = if (controller.isCommandAvailable(Player.COMMAND_GET_DEVICE_VOLUME)) {
                        VolumeState(controller.deviceVolume / 100f, controller.isDeviceMuted)
                    } else if (controller.isCommandAvailable(Player.COMMAND_GET_VOLUME)) {
                        VolumeState(controller.volume, controller.volume == 0f)
                    } else {
                        null
                    }
                )
            }
        } ?: run {
            _playerState.update {
                it.copy(trackData = null, artwork = null)
            }
        }
    }

    fun sendPlayerCommand(@AMRemoteCommand command: String) {
        when (command) {
            AppleMusicControlButtons.SKIPBACK -> {
                controller?.seekToPreviousMediaItem()
            }

            AppleMusicControlButtons.SKIPFORWARD -> {
                controller?.seekToNextMediaItem()
            }

            AppleMusicControlButtons.PLAYPAUSESTOP -> {
                if (controller?.isPlaying == true) controller?.pause() else controller?.play()
            }

            AppleMusicControlButtons.SHUFFLE -> {
                controller?.shuffleModeEnabled = controller?.shuffleModeEnabled?.not() ?: false
            }

            AppleMusicControlButtons.REPEAT -> {
                controller?.repeatMode =
                    controller?.repeatMode?.minus(1)?.mod(3) ?: Player.REPEAT_MODE_OFF
            }
        }
    }

    fun updatePlayerPosition() {
        controller?.takeIf { it.mediaItemCount != 0 && it.isPlaying }?.let { ctrlr ->
            _playerState.update {
                it.copy(
                    trackData = it.trackData?.copy(
                        progress = TimeUnit.MILLISECONDS.toSeconds(ctrlr.contentPosition).toInt()
                    )
                )
            }
        }
    }

    fun updateVolume(@FloatRange(from = 0.0, to = 1.0) volume: Float) {
        controller?.volume = volume
    }

    fun setMute(isMuted: Boolean) {
        controller?.isDeviceMuted = isMuted
    }

    fun updatePlayerPosition(positionMs: Long) {
        controller?.seekTo(positionMs)
    }

    fun selectSession(sessionId: String) {
        controller?.sendCustomCommand(
            SessionCommand(AMControllerService.ACTION_SELECT_SESSION, Bundle()),
            Bundle().apply {
                putString(AMControllerService.EXTRA_SESSION_ID, sessionId)
            }
        )
    }

    private fun updateSessionsFromExtras(extras: Bundle?) {
        val json = extras?.getString(AMControllerService.EXTRA_SESSIONS_JSON) ?: return
        if (json.isBlank()) {
            _sessions.value = emptyList()
            return
        }

        runCatching {
            sessionListAdapter.fromJson(json)
        }.onSuccess { parsed ->
            if (parsed != null) {
                _sessions.value = parsed
            }
        }.onFailure {
            Log.e("MediaControllerVM", "Error parsing sessions extras", it)
        }
    }

    private val mediaControllerListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (events.containsAny(
                    Player.EVENT_IS_LOADING_CHANGED,
                    Player.EVENT_METADATA,
                    Player.EVENT_MEDIA_METADATA_CHANGED,
                    Player.EVENT_PLAYLIST_METADATA_CHANGED
                )
            ) {
                if (!player.isLoading) {
                    updatePlayerState()
                    _controllerState.update { ControllerState.CONNECTED }
                }
            } else {
                if (events.containsAny(
                        Player.EVENT_PLAYBACK_STATE_CHANGED,
                        Player.EVENT_IS_PLAYING_CHANGED,
                        Player.EVENT_PLAY_WHEN_READY_CHANGED
                    )
                ) {
                    _playerState.update {
                        it.copy(
                            isPlaying = player.isPlaying,
                            playPauseStopButtonState = when (player.isPlaying) {
                                true -> PlayPauseStopButtonState.PAUSE
                                else -> PlayPauseStopButtonState.PLAY
                            }
                        )
                    }
                }

                if (events.contains(Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED)) {
                    _playerState.update {
                        it.copy(shuffleEnabled = player.shuffleModeEnabled)
                    }
                }

                if (events.contains(Player.EVENT_REPEAT_MODE_CHANGED)) {
                    _playerState.update {
                        it.copy(
                            repeatMode = when (player.repeatMode) {
                                Player.REPEAT_MODE_ONE -> MediaPlaybackAutoRepeatMode.TRACK
                                Player.REPEAT_MODE_ALL -> MediaPlaybackAutoRepeatMode.LIST
                                else -> MediaPlaybackAutoRepeatMode.NONE
                            }
                        )
                    }
                }

                if (events.containsAny(
                        Player.EVENT_DEVICE_VOLUME_CHANGED,
                        Player.EVENT_VOLUME_CHANGED
                    )
                ) {
                    _playerState.update {
                        it.copy(
                            volumeState = VolumeState(
                                volume = player.volume,
                                isMuted = player.isDeviceMuted
                            )
                        )
                    }
                }

                /*
                if (events.contains(Player.EVENT_POSITION_DISCONTINUITY)) {
                    _playerState.update {
                        it.copy(
                            trackData = it.trackData?.copy(progress = player.currentPosition.div(1000).toInt())
                        )
                    }
                }
                */
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            super.onPlayerError(error)
        }
    }

    enum class ControllerState {
        UNKNOWN, LOADING, CONNECTED, DISCONNECTED
    }

    override fun onCleared() {
        super.onCleared()
        controller?.release()
        controller = null
    }
}