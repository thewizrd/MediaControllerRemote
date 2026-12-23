package com.thewizrd.mediacontroller.remote.services.background

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.annotation.OptIn
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.media3.common.DeviceInfo
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.Player.Commands
import androidx.media3.common.Player.RepeatMode
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaNotification
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.thewizrd.mediacontroller.remote.BuildConfig
import com.thewizrd.mediacontroller.remote.MainActivity
import com.thewizrd.mediacontroller.remote.R
import com.thewizrd.mediacontroller.remote.media.BaseRemotePlayer
import com.thewizrd.mediacontroller.remote.media.RemoteTimeline
import com.thewizrd.mediacontroller.remote.media.createPositionInfo
import com.thewizrd.mediacontroller.remote.model.AppleMusicControlButtons
import com.thewizrd.mediacontroller.remote.model.MediaPlaybackAutoRepeatMode
import com.thewizrd.mediacontroller.remote.model.SessionInfo
import com.thewizrd.mediacontroller.remote.model.getKey
import com.thewizrd.mediacontroller.remote.preferences.PREFKEY_LASTSERVICEADDRESS
import com.thewizrd.mediacontroller.remote.preferences.dataStore
import com.thewizrd.mediacontroller.remote.viewmodels.AMPlayerState
import com.thewizrd.mediacontroller.remote.viewmodels.AMRemoteViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt
import androidx.media3.session.R as mediaSessionRes
import androidx.media3.ui.R as mediaUiRes

@OptIn(UnstableApi::class)
class AMControllerService : CustomMediaControllerService() {
    companion object {
        private const val JOB_ID = 1000
        private const val NOT_CHANNEL_ID = "MediaController.amcontrollerservice"

        private const val ACTION_START_SERVICE = "MediaController.Remote.action.START_SERVICE"
        private const val ACTION_PLAY_PAUSE_STOP = "MediaController.Remote.action.PLAY_PAUSE_STOP"
        private const val ACTION_SKIP_FORWARD = "MediaController.Remote.action.SKIP_FORWARD"
        private const val ACTION_SKIP_BACK = "MediaController.Remote.action.SKIP_BACK"
        private const val ACTION_STOP_SERVICE = "MediaController.Remote.action.STOP_SERVICE"
        private const val ACTION_STOP_SERVICE_IF_NEEDED =
            "MediaController.Remote.action.STOP_SERVICE_IF_NEEDED"
        private const val ACTION_TOGGLE_SHUFFLE = "MediaController.Remote.action.TOGGLE_SHUFFLE"
        private const val ACTION_TOGGLE_REPEAT = "MediaController.Remote.action.TOGGLE_REPEAT"
        const val ACTION_SELECT_SESSION = "MediaController.Remote.action.SELECT_SESSION"

        private const val EXTRA_SERVICE_URL = "MediaController.Remote.extra.SERVICE_URL"
        const val EXTRA_SESSION_ID = "MediaController.Remote.extra.SESSION_ID"
        const val EXTRA_SESSIONS_JSON = "MediaController.Remote.extra.SESSIONS_JSON"

        private const val SESSION_CMD_TOGGLE_SHUFFLE_ON = "${ACTION_TOGGLE_SHUFFLE}-${false}"
        private const val SESSION_CMD_TOGGLE_SHUFFLE_OFF = "${ACTION_TOGGLE_SHUFFLE}-${true}"
        private const val SESSION_CMD_TOGGLE_REPEAT_ALL =
            "${ACTION_TOGGLE_REPEAT}-${Player.REPEAT_MODE_ALL}"
        private const val SESSION_CMD_TOGGLE_REPEAT_ONE =
            "${ACTION_TOGGLE_REPEAT}-${Player.REPEAT_MODE_ONE}"
        private const val SESSION_CMD_TOGGLE_REPEAT_OFF =
            "${ACTION_TOGGLE_REPEAT}-${Player.REPEAT_MODE_OFF}"

        fun startService(context: Context, serviceUrl: String) {
            val intent = Intent(context.applicationContext, AMControllerService::class.java)
                .setAction(ACTION_START_SERVICE)
                .putExtra(EXTRA_SERVICE_URL, serviceUrl)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stopService(context: Context) {
            context.stopService(
                Intent(context.applicationContext, AMControllerService::class.java)
                    .setAction(ACTION_STOP_SERVICE)
            )
        }

        fun stopServiceIfNeeded(context: Context) {
            runCatching {
                context.startService(
                    Intent(context.applicationContext, AMControllerService::class.java)
                        .setAction(ACTION_STOP_SERVICE_IF_NEEDED)
                )
            }.onFailure { e ->
                if (e is IllegalStateException) {
                    Log.w("AMController", "Unable to send stopServiceIfNeeded in background", e)
                } else {
                    throw e
                }
            }
        }

        fun requestAction(context: Context, action: String) {
            val intent = Intent(context.applicationContext, AMControllerService::class.java)
                .setAction(action)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private lateinit var notificationManager: NotificationManagerCompat
    private lateinit var notificationProvider: MediaNotification.Provider
    private lateinit var actionFactory: MediaNotification.ActionFactory
    private lateinit var mainHandler: Handler

    private var mediaSession: MediaSession? = null
    private var baseServiceUrl: String? = null
    private var playerState: AMPlayerState? = null
    private var currentSessions: List<SessionInfo> = emptyList()
    private var routingControllerId: String? = null
    private var remoteOutputRouter: RemoteOutputRouter? = null

    private val moshi = Moshi.Builder().build()
    private val sessionListAdapter by lazy {
        val type = Types.newParameterizedType(List::class.java, SessionInfo::class.java)
        moshi.adapter<List<SessionInfo>>(type).lenient()
    }

    private lateinit var amRemoteViewModel: Lazy<AMRemoteViewModel>

    private var startedByUser = false
    private var isConnected = false
    private var remoteConnectionJob: Job? = null
    private var progressJob: Job? = null

    override fun onCreate() {
        super.onCreate()

        mainHandler = Handler(Looper.getMainLooper())
        notificationManager = NotificationManagerCompat.from(this@AMControllerService)
        notificationProvider = DefaultMediaNotificationProvider.Builder(this)
            .setChannelId(NOT_CHANNEL_ID)
            .setNotificationId(JOB_ID)
            .build()
            .apply {
                setSmallIcon(R.drawable.note_icon)
            }
            .also {
                setMediaNotificationProvider(it)
            }
        actionFactory = AMActionFactory()

        amRemoteViewModel = createRemoteViewModelLazy()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            remoteOutputRouter = RemoteOutputRouter(
                context = applicationContext,
                mainHandler = mainHandler,
                onRoutingControllerChanged = { controllerId ->
                    updateRoutingControllerId(controllerId)
                },
                onVolumeChangeRequested = { volume ->
                    launchWithInitializedViewModel { vm ->
                        vm.updateVolume(volume / 100f)
                    }
                },
                onStopRequested = {
                    stopService()
                }
            )
        }

        initializeSessionAndPlayer()
        setListener(MediaSessionServiceListener())
    }

    private fun createRemoteViewModelLazy(): Lazy<AMRemoteViewModel> {
        return viewModels<AMRemoteViewModel>(
            factoryProducer = {
                viewModelFactory {
                    initializer {
                        val url = checkNotNull(baseServiceUrl) {
                            "baseServiceUrl must be initialized before creating AMRemoteViewModel"
                        }
                        AMRemoteViewModel(url)
                    }
                }
            }
        )
    }

    private inline fun launchWithInitializedViewModel(
        crossinline block: suspend (AMRemoteViewModel) -> Unit
    ) {
        val vm = if (amRemoteViewModel.isInitialized()) {
            amRemoteViewModel.value
        } else {
            return
        }
        scope.launch {
            block(vm)
        }
    }

    private fun resetRemoteConnection() {
        remoteConnectionJob?.cancel()
        remoteConnectionJob = null
        progressJob?.cancel()
        progressJob = null
        if (amRemoteViewModel.isInitialized()) {
            amRemoteViewModel.value.stopPolling()
        }
        viewModelStore.clear()
        amRemoteViewModel = createRemoteViewModelLazy()
        isConnected = false
        playerState = null
        currentSessions = emptyList()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            remoteOutputRouter?.stop()
        }
        updateRoutingControllerId(null)
        mediaSession?.sessionExtras = buildSessionsExtras(emptyList())
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val result = super.onStartCommand(intent, flags, startId)

        when (intent?.action) {
            ACTION_START_SERVICE -> {
                startedByUser = true
                intent.getStringExtra(EXTRA_SERVICE_URL)?.let { url ->
                    initializeSessionAndPlayer()
                    if (url != baseServiceUrl) {
                        if (isConnected || amRemoteViewModel.isInitialized()) {
                            resetRemoteConnection()
                        }
                        baseServiceUrl = url
                    }
                    initializeAMRemote()
                } ?: stopService()
            }

            ACTION_PLAY_PAUSE_STOP -> {
                launchWithInitializedViewModel { vm ->
                    vm.sendCommand(AppleMusicControlButtons.PLAYPAUSESTOP)
                }
            }

            ACTION_SKIP_BACK -> {
                launchWithInitializedViewModel { vm ->
                    vm.sendCommand(AppleMusicControlButtons.SKIPBACK)
                }
            }

            ACTION_SKIP_FORWARD -> {
                launchWithInitializedViewModel { vm ->
                    vm.sendCommand(AppleMusicControlButtons.SKIPFORWARD)
                }
            }

            ACTION_TOGGLE_SHUFFLE -> {
                launchWithInitializedViewModel { vm ->
                    vm.sendCommand(AppleMusicControlButtons.SHUFFLE)
                }
            }

            ACTION_TOGGLE_REPEAT -> {
                launchWithInitializedViewModel { vm ->
                    vm.sendCommand(AppleMusicControlButtons.REPEAT)
                }
            }

            ACTION_STOP_SERVICE -> {
                stopService()
            }

            ACTION_STOP_SERVICE_IF_NEEDED -> {
                val session = mediaSession
                if (session == null || shouldStopForeground(session)) {
                    stopService()
                }
            }
        }

        return result
    }

    fun stopService() {
        Util.postOrRun(mainHandler) {
            startedByUser = false
            resetRemoteConnection()
            baseServiceUrl = null
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()

            // Release media session
            releaseMediaSession()
        }
    }

    private fun releaseMediaSession() {
        mediaSession?.player?.release()
        mediaSession?.release()
        mediaSession = null
    }

    override fun onDestroy() {
        if (BuildConfig.DEBUG) {
            Log.d("AMController", "onDestroy")
        }
        remoteConnectionJob?.cancel()
        remoteConnectionJob = null
        runCatching {
            if (amRemoteViewModel.isInitialized()) {
                amRemoteViewModel.value.stopPolling()
            }
        }
        progressJob?.cancel()
        scope.cancel()
        isConnected = false
        playerState = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            remoteOutputRouter?.stop()
            remoteOutputRouter = null
        }
        routingControllerId = null
        releaseMediaSession()
        super.onDestroy()
    }

    private fun initializeSessionAndPlayer() {
        if (mediaSession == null) {
            val player = MediaPlayer()

            mediaSession =
                MediaSession.Builder(this, player)
                    .setSessionActivity(getMainActivityIntent())
                    .setCallback(AMMediaSessionCallback())
                    .build()
        }
    }

    private fun initializeAMRemote() {
        if (!isConnected && baseServiceUrl != null) {
            isConnected = true
            remoteConnectionJob?.cancel()
            remoteConnectionJob = scope.launch {
                val vm = withContext(Dispatchers.Main.immediate) {
                    amRemoteViewModel.value
                }

                val initialResult = vm.updatePlayerState(true)
                ensureActive()

                if (initialResult.isFailure) {
                    withContext(Dispatchers.Main.immediate) {
                        stopService()
                    }
                    return@launch
                }

                vm.updateSessions()
                vm.updateServerInfo()
                vm.startPolling()

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val deviceName = vm.serverName.value
                        ?.takeIf { it.isNotBlank() }
                        ?: resolveFallbackDeviceName(baseServiceUrl)
                    val initialVolume = vm.playerState.value.volumeState?.volume
                        ?.times(100f)?.roundToInt() ?: 50
                    withContext(Dispatchers.Main.immediate) {
                        remoteOutputRouter?.start(deviceName, initialVolume)
                    }
                }

                launch(Dispatchers.Main.immediate) {
                    vm.connectionErrors.collectLatest {
                        if (it is IOException) {
                            stopService()
                        }
                    }
                }

                launch(Dispatchers.Main.immediate) {
                    vm.serverName.collect { name ->
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !name.isNullOrBlank()) {
                            remoteOutputRouter?.updateDeviceName(name)
                        }
                    }
                }

                launch(Dispatchers.Main.immediate) {
                    vm.sessions.collect { sessions ->
                        currentSessions = sessions
                        mediaSession?.sessionExtras = buildSessionsExtras(sessions)
                    }
                }

                launch(Dispatchers.Main.immediate) {
                    vm.playerState.collect { state ->
                        val oldState = playerState

                        playerState = state

                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            state.volumeState?.volume?.let { vol ->
                                remoteOutputRouter?.updateVolume((vol * 100f).roundToInt())
                            }
                        }

                        (mediaSession?.player as? MediaPlayer)?.invalidatePlayerState(
                            oldState,
                            state
                        )
                    }
                }
            }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        if (!isConnected && baseServiceUrl == null) {
            scope.launch {
                val url = applicationContext.dataStore.data.map {
                    it[PREFKEY_LASTSERVICEADDRESS]
                }.first()

                if (url != null) {
                    withContext(Dispatchers.Main.immediate) {
                        if (!isConnected && baseServiceUrl == null) {
                            baseServiceUrl = url
                            initializeAMRemote()
                        }
                    }
                }
            }
        }

        return mediaSession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopService()
        }
    }

    private inner class MediaPlayer : BaseRemotePlayer() {
        override fun getAvailableCommands(): Commands {
            return Commands.Builder()
                .apply {
                    if (playerState?.skipBackEnabled == true) {
                        add(Player.COMMAND_SEEK_TO_PREVIOUS)
                        add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                    }
                }
                .add(Player.COMMAND_PLAY_PAUSE)
                .add(Player.COMMAND_STOP)
                .apply {
                    if (playerState?.skipForwardEnabled == true) {
                        add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                        add(Player.COMMAND_SEEK_TO_NEXT)
                    }
                }
                .add(Player.COMMAND_SET_SHUFFLE_MODE)
                .add(Player.COMMAND_SET_REPEAT_MODE)
                .add(Player.COMMAND_GET_METADATA)
                .add(Player.COMMAND_GET_TIMELINE)
                .add(Player.COMMAND_GET_CURRENT_MEDIA_ITEM)
                .add(Player.COMMAND_RELEASE)
                .add(Player.COMMAND_GET_DEVICE_VOLUME)
                .add(Player.COMMAND_SET_DEVICE_VOLUME)
                .add(Player.COMMAND_SET_DEVICE_VOLUME_WITH_FLAGS)
                .add(Player.COMMAND_GET_VOLUME)
                .add(Player.COMMAND_SET_VOLUME)
                .add(Player.COMMAND_ADJUST_DEVICE_VOLUME)
                .add(Player.COMMAND_ADJUST_DEVICE_VOLUME_WITH_FLAGS)
                .apply {
                    if (playerState?.seekEnabled == true) {
                        add(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)
                    }
                }
                .build()
        }

        override fun getPlaybackState(): Int {
            return if (playerState?.trackData == null && playerState?.isPlaying == false) {
                Player.STATE_IDLE
            } else {
                Player.STATE_READY
            }
        }

        override fun isLoading(): Boolean = playerState == null

        override fun setPlayWhenReady(playWhenReady: Boolean) {
            launchWithInitializedViewModel { vm ->
                val result = vm.sendCommand(AppleMusicControlButtons.PLAYPAUSESTOP)

                if (result.isSuccess && !playWhenReady) {
                    progressJob?.cancel()
                }
            }
        }

        override fun getPlayWhenReady(): Boolean = playerState?.isPlaying == true

        override fun setRepeatMode(repeatMode: Int) {
            launchWithInitializedViewModel { vm ->
                vm.sendCommand(AppleMusicControlButtons.REPEAT)
            }
        }

        override fun getRepeatMode(): Int {
            return when (playerState?.repeatMode) {
                MediaPlaybackAutoRepeatMode.LIST -> REPEAT_MODE_ALL
                MediaPlaybackAutoRepeatMode.TRACK -> REPEAT_MODE_ONE
                else -> REPEAT_MODE_OFF
            }
        }

        override fun setShuffleModeEnabled(shuffleModeEnabled: Boolean) {
            launchWithInitializedViewModel { vm ->
                vm.sendCommand(AppleMusicControlButtons.SHUFFLE)
            }
        }

        override fun getShuffleModeEnabled(): Boolean = playerState?.shuffleEnabled == true

        override fun seekTo(
            mediaItemIndex: Int,
            positionMs: Long,
            seekCommand: Int,
            isRepeatingCurrentItem: Boolean
        ) {
            launchWithInitializedViewModel { vm ->
                when (seekCommand) {
                    COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                    COMMAND_SEEK_TO_NEXT -> {
                        vm.sendCommand(AppleMusicControlButtons.SKIPFORWARD)
                    }

                    COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
                    COMMAND_SEEK_TO_PREVIOUS -> {
                        vm.sendCommand(AppleMusicControlButtons.SKIPBACK)
                    }

                    COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM -> {
                        vm.updatePlaybackPosition(
                            positionMs.toDouble().div(1000)
                        )
                    }

                    else -> {}
                }
            }
        }

        override fun getVolume(): Float {
            return playerState?.volumeState?.volume ?: super.getVolume()
        }

        override fun setVolume(volume: Float) {
            launchWithInitializedViewModel { vm ->
                vm.updateVolume(volume)
            }
        }

        override fun getDeviceInfo(): DeviceInfo {
            return DeviceInfo.Builder(DeviceInfo.PLAYBACK_TYPE_REMOTE)
                .setMinVolume(0)
                .setMaxVolume(100)
                .setRoutingControllerId(routingControllerId)
                .build()
        }

        fun invalidateDeviceInfo() {
            Util.postOrRun(mainHandler) {
                listeners.queueEvent(Player.EVENT_DEVICE_INFO_CHANGED) {
                    it.onDeviceInfoChanged(deviceInfo)
                }
                listeners.flushEvents()
            }
        }

        override fun getDeviceVolume(): Int {
            return playerState?.volumeState?.volume?.times(100)?.roundToInt()
                ?: super.getDeviceVolume()
        }

        @Deprecated("Deprecated in Java")
        override fun setDeviceVolume(volume: Int) {
            launchWithInitializedViewModel { vm ->
                vm.updateVolume(volume / 100f)
            }
        }

        override fun setDeviceVolume(volume: Int, flags: Int) {
            deviceVolume = volume
        }

        override fun isDeviceMuted(): Boolean {
            return playerState?.volumeState?.isMuted ?: super.isDeviceMuted()
        }

        @Deprecated("Deprecated in Java")
        override fun setDeviceMuted(muted: Boolean) {
            launchWithInitializedViewModel { vm ->
                vm.setMute(muted)
            }
        }

        override fun setDeviceMuted(muted: Boolean, flags: Int) {
            isDeviceMuted = muted
        }

        @Deprecated("Deprecated in Java", ReplaceWith("increaseDeviceVolume(0)"))
        override fun increaseDeviceVolume() {
            volume = ((volume * 100f).roundToInt() + 5).coerceIn(0, 100) / 100f
        }

        override fun increaseDeviceVolume(flags: Int) {
            increaseDeviceVolume()
        }

        @Deprecated("Deprecated in Java", ReplaceWith("decreaseDeviceVolume(0)"))
        override fun decreaseDeviceVolume() {
            volume = ((volume * 100f).roundToInt() - 5).coerceIn(0, 100) / 100f
        }

        override fun decreaseDeviceVolume(flags: Int) {
            decreaseDeviceVolume()
        }

        override fun mute() {
            isDeviceMuted = true
        }

        override fun unmute() {
            isDeviceMuted = false
        }

        override fun stop() {
            stopService()
        }

        override fun release() {
            if (amRemoteViewModel.isInitialized()) {
                amRemoteViewModel.value.stopPolling()
            }
        }

        override fun getMediaMetadata(): MediaMetadata {
            return playerState?.trackData?.let {
                MediaMetadata.Builder()
                    .setTitle(it.name)
                    .setArtist(it.artist)
                    .setAlbumTitle(it.album)
                    .setArtworkData(
                        playerState?.artwork?.artworkBytes,
                        MediaMetadata.PICTURE_TYPE_FRONT_COVER
                    )
                    .setDurationMs(duration)
                    .setMediaType(
                        if (playerState?.isRadio == true) {
                            MediaMetadata.MEDIA_TYPE_RADIO_STATION
                        } else {
                            MediaMetadata.MEDIA_TYPE_MUSIC
                        }
                    )
                    .build()
            } ?: MediaMetadata.EMPTY
        }

        override fun getCurrentTimeline(): Timeline {
            return RemoteTimeline(isLive = playerState?.isRadio == true).apply {
                mediaMetadata = getMediaMetadata()
            }
        }

        override fun getDuration(): Long {
            return playerState?.trackData?.duration?.toLong()
                ?.takeIf { it >= 0 }
                ?.let { TimeUnit.SECONDS.toMillis(it) }
                ?: 0L
        }

        private var positionSupplier: (() -> Long)? = null

        override fun getCurrentPosition(): Long {
            return contentPosition
        }

        override fun getContentPosition(): Long {
            return if (isPlaying) {
                if (positionSupplier == null) {
                    val startTimeMs = System.currentTimeMillis()
                    positionSupplier = {
                        val currentTimeMs = System.currentTimeMillis()
                        getPositionMs() + (currentTimeMs - startTimeMs) + 2000
                    }
                }
                positionSupplier!!.invoke()
            } else {
                positionSupplier = null
                getPositionMs()
            }
        }

        private fun getPositionMs(): Long {
            return playerState?.trackData?.progress?.times(1000)?.toLong() ?: 0
        }

        fun invalidatePlayerState(oldState: AMPlayerState?, newState: AMPlayerState) {
            Util.postOrRun(mainHandler) {
                if (oldState == null) {
                    listeners.queueEvent(Player.EVENT_IS_LOADING_CHANGED) {
                        it.onIsLoadingChanged(isLoading)
                    }
                }
                if (newState.trackData?.getKey() != oldState?.trackData?.getKey() ||
                    newState.artwork != oldState?.artwork ||
                    newState.trackData?.duration != oldState?.trackData?.duration
                ) {
                    listeners.queueEvent(
                        Player.EVENT_MEDIA_METADATA_CHANGED,
                    ) {
                        it.onMediaMetadataChanged(mediaMetadata)
                    }
                    listeners.queueEvent(
                        Player.EVENT_TIMELINE_CHANGED,
                    ) {
                        it.onTimelineChanged(currentTimeline, TIMELINE_CHANGE_REASON_SOURCE_UPDATE)
                    }

                    positionSupplier = null
                }
                if (newState.isPlaying != oldState?.isPlaying) {
                    /*
                    listeners.queueEvent(
                        Player.EVENT_PLAYBACK_STATE_CHANGED,
                    ) {
                        it.onPlaybackStateChanged(playbackState)
                    }
                     */
                    listeners.queueEvent(
                        Player.EVENT_IS_PLAYING_CHANGED,
                    ) {
                        it.onIsPlayingChanged(isPlaying)
                    }
                    /*
                    listeners.queueEvent(
                        Player.EVENT_PLAY_WHEN_READY_CHANGED,
                    ) {
                        it.onPlayWhenReadyChanged(playWhenReady, PLAY_WHEN_READY_CHANGE_REASON_REMOTE)
                    }
                     */

                    positionSupplier = null
                }
                if (newState.repeatMode != oldState?.repeatMode) {
                    listeners.queueEvent(
                        Player.EVENT_REPEAT_MODE_CHANGED,
                    ) {
                        it.onRepeatModeChanged(repeatMode)
                    }
                }
                if (newState.shuffleEnabled != oldState?.shuffleEnabled) {
                    listeners.queueEvent(
                        Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
                    ) {
                        it.onShuffleModeEnabledChanged(shuffleModeEnabled)
                    }
                }
                if (newState.skipBackEnabled != oldState?.skipBackEnabled || newState.skipForwardEnabled != oldState?.skipForwardEnabled) {
                    listeners.queueEvent(
                        Player.EVENT_AVAILABLE_COMMANDS_CHANGED,
                    ) {
                        it.onAvailableCommandsChanged(availableCommands)
                    }
                }
                if (newState.isRadio != oldState?.isRadio) {
                    listeners.queueEvent(
                        Player.EVENT_TIMELINE_CHANGED,
                    ) {
                        it.onTimelineChanged(currentTimeline, TIMELINE_CHANGE_REASON_SOURCE_UPDATE)
                    }
                }
                if (newState.repeatMode != oldState?.repeatMode || newState.shuffleEnabled != oldState?.shuffleEnabled) {
                    mediaSession?.setCustomLayout(
                        getCustomCommands(
                            shuffleOn = shuffleModeEnabled,
                            repeatMode = repeatMode
                        )
                    )
                }
                if (newState.volumeState != oldState?.volumeState) {
                    listeners.queueEvent(Player.EVENT_DEVICE_VOLUME_CHANGED) {
                        it.onDeviceVolumeChanged(deviceVolume, isDeviceMuted)
                    }
                    listeners.queueEvent(Player.EVENT_VOLUME_CHANGED) {
                        it.onVolumeChanged(volume)
                    }
                }
                if (newState.trackData != null && newState.trackData.progress != oldState?.trackData?.progress) {
                    listeners.queueEvent(Player.EVENT_POSITION_DISCONTINUITY) {
                        it.onPositionDiscontinuity(
                            createPositionInfo(
                                positionMs = oldState?.trackData?.progress?.times(
                                    1000
                                )?.toLong(), player = this
                            ),
                            createPositionInfo(player = this),
                            Player.DISCONTINUITY_REASON_SEEK
                        )
                    }

                    positionSupplier = null
                }
                listeners.flushEvents()
            }
        }
    }

    private inner class MediaSessionServiceListener : Listener {
        /**
         * This method is only required to be implemented on Android 12 or above when an attempt is made
         * by a media controller to resume playback when the {@link MediaSessionService} is in the
         * background.
         */
        override fun onForegroundServiceStartNotAllowedException() {
            if (
                Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                // Notification permission is required but not granted
                return
            }

            ensureNotificationChannel()

            val builder =
                NotificationCompat.Builder(this@AMControllerService, NOT_CHANNEL_ID)
                    .setSmallIcon(R.drawable.note_icon)
                    .setContentText(getString(R.string.notification_fg_service_content_text))
                    .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                    .setAutoCancel(true)
                    .setContentIntent(getMainActivityIntent())
            notificationManager.notify(JOB_ID, builder.build())
        }
    }

    private fun getMainActivityIntent(): PendingIntent {
        return PendingIntent.getActivity(
            this@AMControllerService, 0,
            Intent(this@AMControllerService, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT < 26) return

        // Gets an instance of the NotificationManager service
        var mChannel = notificationManager.getNotificationChannel(NOT_CHANNEL_ID)
        val notChannelName =
            applicationContext.getString(mediaSessionRes.string.default_notification_channel_name)
        if (mChannel == null) {
            mChannel = NotificationChannel(
                NOT_CHANNEL_ID,
                notChannelName,
                NotificationManager.IMPORTANCE_DEFAULT
            )
        }

        // Configure the notification channel.
        mChannel.name = notChannelName
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            if (!mChannel.hasUserSetImportance()) {
                mChannel.importance = NotificationManager.IMPORTANCE_DEFAULT
            }
        }
        mChannel.setShowBadge(false)
        mChannel.enableLights(false)
        mChannel.enableVibration(false)
        notificationManager.createNotificationChannel(mChannel)
    }

    @SuppressLint("MissingPermission", "PrivateResource")
    override fun onUpdateNotification(session: MediaSession, startInForegroundRequired: Boolean) {
        if (!startedByUser && shouldStopForeground(session)) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            notificationManager.cancel(JOB_ID)
            return
        }

        Util.postOrRun(Handler(session.player.applicationLooper)) {
            val notification = notificationProvider.createNotification(
                session,
                session.customLayout,
                actionFactory
            ) { mediaNotification ->
                updateNotificationInternal(session, mediaNotification, startInForegroundRequired)
            }

            updateNotificationInternal(session, notification, startInForegroundRequired)
        }
    }

    private fun shouldStopForeground(session: MediaSession): Boolean {
        return !isSessionAdded(session) || session.player.playbackState == Player.STATE_IDLE || session.player.playbackState == Player.STATE_ENDED
    }

    @SuppressLint("MissingPermission")
    private fun updateNotificationInternal(
        session: MediaSession,
        mediaNotification: MediaNotification,
        startInForegroundRequired: Boolean
    ) {
        Util.postOrRun(mainHandler) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                // MediaNotificationManager: Call Notification.MediaStyle#setMediaSession() indirectly.
                val fwkToken = session.platformToken as? android.media.session.MediaSession.Token
                if (fwkToken != null) {
                    mediaNotification.notification.extras.putParcelable(
                        Notification.EXTRA_MEDIA_SESSION,
                        fwkToken
                    )
                }
            }

            if (startedByUser || startInForegroundRequired) {
                ServiceCompat.startForeground(
                    this@AMControllerService,
                    mediaNotification.notificationId,
                    mediaNotification.notification,
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                    } else {
                        0
                    }
                )
            } else {
                notificationManager.notify(
                    mediaNotification.notificationId,
                    mediaNotification.notification
                )

                if (!startedByUser && (session.player.playbackState == Player.STATE_IDLE || session.player.playbackState == Player.STATE_ENDED)) {
                    ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_DETACH)
                }
            }
        }
    }

    private inner class AMActionFactory : MediaNotification.ActionFactory {
        override fun createMediaAction(
            mediaSession: MediaSession,
            icon: IconCompat,
            title: CharSequence,
            command: Int
        ): NotificationCompat.Action {
            return NotificationCompat.Action(
                icon, title, createMediaActionPendingIntent(mediaSession, command)
            )
        }

        override fun createCustomAction(
            mediaSession: MediaSession,
            icon: IconCompat,
            title: CharSequence,
            customAction: String,
            extras: Bundle
        ): NotificationCompat.Action {
            return NotificationCompat.Action(icon, title, getActionPendingIntent(customAction))
        }

        override fun createCustomActionFromCustomCommandButton(
            mediaSession: MediaSession,
            customCommandButton: CommandButton
        ): NotificationCompat.Action {
            return NotificationCompat.Action(
                customCommandButton.iconResId,
                customCommandButton.displayName,
                customCommandButton.sessionCommand?.let {
                    getActionPendingIntent(it.customAction)
                } ?: createMediaActionPendingIntent(
                    mediaSession,
                    customCommandButton.playerCommand
                )
            )
        }

        override fun createMediaActionPendingIntent(
            mediaSession: MediaSession,
            command: Int
        ): PendingIntent {
            return when (command) {
                Player.COMMAND_SEEK_TO_PREVIOUS,
                Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM -> {
                    getActionPendingIntent(ACTION_SKIP_BACK)
                }

                Player.COMMAND_SEEK_TO_NEXT,
                Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM -> {
                    getActionPendingIntent(ACTION_SKIP_FORWARD)
                }

                Player.COMMAND_PLAY_PAUSE -> {
                    getActionPendingIntent(ACTION_PLAY_PAUSE_STOP)
                }

                Player.COMMAND_STOP -> {
                    getActionPendingIntent(ACTION_STOP_SERVICE)
                }

                Player.COMMAND_SET_SHUFFLE_MODE -> {
                    getActionPendingIntent(ACTION_TOGGLE_SHUFFLE)
                }

                Player.COMMAND_SET_REPEAT_MODE -> {
                    getActionPendingIntent(ACTION_TOGGLE_REPEAT)
                }

                else -> getActionPendingIntent("")
            }
        }

    }

    private fun getCustomCommands(
        shuffleOn: Boolean = mediaSession?.player?.shuffleModeEnabled == true,
        repeatMode: Int = mediaSession?.player?.repeatMode ?: Player.REPEAT_MODE_OFF
    ): List<CommandButton> {
        return listOf(getShuffleCommandButton(shuffleOn), getRepeatCommandButton(repeatMode))
    }

    private fun getShuffleCommandButton(
        shuffleOn: Boolean = mediaSession?.player?.shuffleModeEnabled == true,
        enabled: Boolean = true
    ): CommandButton {
        return CommandButton.Builder()
            .apply {
                setDisplayName(
                    getString(
                        if (shuffleOn) {
                            mediaUiRes.string.exo_controls_shuffle_on_description
                        } else {
                            mediaUiRes.string.exo_controls_shuffle_off_description
                        }
                    )
                )
                setEnabled(enabled)
                setIconResId(
                    if (shuffleOn) {
                        R.drawable.ic_rounded_shuffle_on
                    } else {
                        R.drawable.ic_rounded_shuffle
                    }
                )
                setSessionCommand(
                    SessionCommand(
                        "${ACTION_TOGGLE_SHUFFLE}-${shuffleOn}",
                        Bundle.EMPTY
                    )
                )
            }
            .build()
    }

    private fun getRepeatCommandButton(
        @RepeatMode repeatMode: Int = mediaSession?.player?.repeatMode ?: Player.REPEAT_MODE_OFF,
        enabled: Boolean = true
    ): CommandButton {
        return CommandButton.Builder()
            .apply {
                setDisplayName(
                    getString(
                        when (repeatMode) {
                            Player.REPEAT_MODE_ALL -> mediaUiRes.string.exo_controls_repeat_all_description
                            Player.REPEAT_MODE_ONE -> mediaUiRes.string.exo_controls_repeat_one_description
                            else -> mediaUiRes.string.exo_controls_repeat_off_description
                        }
                    )
                )
                setEnabled(enabled)
                setIconResId(
                    when (repeatMode) {
                        Player.REPEAT_MODE_ALL -> R.drawable.ic_rounded_repeat_on
                        Player.REPEAT_MODE_ONE -> R.drawable.ic_rounded_repeat_one_on
                        else -> R.drawable.ic_rounded_repeat
                    }
                )
                setSessionCommand(
                    SessionCommand(
                        "${ACTION_TOGGLE_REPEAT}-${repeatMode}",
                        Bundle.EMPTY
                    )
                )
            }
            .build()
    }

    private inner class AMMediaSessionCallback : MediaSession.Callback {
        override fun onConnectAsync(
            session: MediaSession,
            controller: MediaSession.ControllerInfo
        ): ListenableFuture<MediaSession.ConnectionResult> {
            val connectionResult =
                MediaSession.ConnectionResult.AcceptedResultBuilder(session, controller).build()
            val availableSessionCommands = connectionResult.availableSessionCommands.buildUpon()
                .apply {
                    if (controller.isTrusted) {
                        add(SessionCommand(SESSION_CMD_TOGGLE_SHUFFLE_OFF, Bundle.EMPTY))
                        add(SessionCommand(SESSION_CMD_TOGGLE_SHUFFLE_ON, Bundle.EMPTY))
                        add(SessionCommand(SESSION_CMD_TOGGLE_REPEAT_OFF, Bundle.EMPTY))
                        add(SessionCommand(SESSION_CMD_TOGGLE_REPEAT_ONE, Bundle.EMPTY))
                        add(SessionCommand(SESSION_CMD_TOGGLE_REPEAT_ALL, Bundle.EMPTY))
                        add(SessionCommand(ACTION_SELECT_SESSION, Bundle.EMPTY))
                    }
                }
                .build()

            return Futures.immediateFuture(
                MediaSession.ConnectionResult.AcceptedResultBuilder(session, controller)
                    .setAvailableSessionCommands(availableSessionCommands)
                    .setSessionExtras(buildSessionsExtras(currentSessions))
                    .build()
            )
        }

        override fun onPostConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo
        ) {
            super.onPostConnect(session, controller)
            // Let the controller know about the custom layout and available sessions right after it connected.
            session.setCustomLayout(controller, getCustomCommands())
            session.setSessionExtras(controller, buildSessionsExtras(currentSessions))
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle
        ): ListenableFuture<SessionResult> {
            val player = session.player

            when {
                customCommand.customAction == ACTION_SELECT_SESSION -> {
                    val sessionId = args.getString(EXTRA_SESSION_ID)
                        ?: customCommand.customExtras.getString(EXTRA_SESSION_ID)
                    if (!sessionId.isNullOrBlank()) {
                        launchWithInitializedViewModel { vm ->
                            vm.setActiveSession(sessionId)
                        }
                    }
                }

                customCommand.customAction.startsWith(ACTION_TOGGLE_SHUFFLE) -> {
                    val newState = player.shuffleModeEnabled.not()
                    player.shuffleModeEnabled = newState

                    player.addListener(object : Player.Listener {
                        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                            player.removeListener(this)
                            session.setCustomLayout(getCustomCommands())
                        }
                    })
                }

                customCommand.customAction.startsWith(ACTION_TOGGLE_REPEAT) -> {
                    val newState = player.repeatMode.minus(1).mod(3)
                    player.repeatMode = newState

                    player.addListener(object : Player.Listener {
                        override fun onRepeatModeChanged(repeatMode: Int) {
                            player.removeListener(this)
                            session.setCustomLayout(getCustomCommands())
                        }
                    })
                }
            }

            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS));
        }
    }

    private fun updateRoutingControllerId(controllerId: String?) {
        if (routingControllerId != controllerId) {
            routingControllerId = controllerId
            (mediaSession?.player as? MediaPlayer)?.invalidateDeviceInfo()
        }
    }

    private fun resolveFallbackDeviceName(serviceUrl: String?): String {
        val host = serviceUrl?.let { runCatching { Uri.parse(it).host }.getOrNull() }
            ?.takeIf { it.isNotBlank() }
        return host ?: getString(R.string.label_remote_pc)
    }

    private fun buildSessionsExtras(sessions: List<SessionInfo>): Bundle {
        val json = runCatching { sessionListAdapter.toJson(sessions) }.getOrNull().orEmpty()
        return Bundle().apply {
            putString(EXTRA_SESSIONS_JSON, json)
        }
    }

    private fun getActionPendingIntent(action: String): PendingIntent {
        return PendingIntent.getService(
            applicationContext,
            0,
            Intent(applicationContext, AMControllerService::class.java).apply {
                this.action = action
            },
            PendingIntent.FLAG_IMMUTABLE
        )
    }
}