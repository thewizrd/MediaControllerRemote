package com.thewizrd.mediacontroller.remote.viewmodels

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.thewizrd.mediacontroller.remote.BuildConfig
import com.thewizrd.mediacontroller.remote.model.AMEventType
import com.thewizrd.mediacontroller.remote.model.AMRemoteCommand
import com.thewizrd.mediacontroller.remote.model.ArtworkResponse
import com.thewizrd.mediacontroller.remote.model.EventMessage
import com.thewizrd.mediacontroller.remote.model.PlayerStateResponse
import com.thewizrd.mediacontroller.remote.model.SessionInfo
import com.thewizrd.mediacontroller.remote.model.TrackData
import com.thewizrd.mediacontroller.remote.model.VolumeState
import com.thewizrd.mediacontroller.remote.model.getKey
import com.thewizrd.mediacontroller.remote.model.http.createRetrofitBuilder
import com.thewizrd.mediacontroller.remote.services.AMRemoteService
import com.thewizrd.mediacontroller.remote.services.createAMRemoteService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.cancellable
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import retrofit2.HttpException
import retrofit2.await
import retrofit2.create
import java.io.EOFException
import java.io.IOException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit

class AMRemoteViewModel internal constructor(
    private val amRemoteService: AMRemoteService,
    private val eventServiceFactory: () -> AMRemoteService,
    private val pingService: AMRemoteService,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val defaultDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val heartbeatIntervalMs: Long = HEARTBEAT_INTERVAL_MS,
    private val heartbeatRetryDelayMs: Long = HEARTBEAT_RETRY_DELAY_MS
) : ViewModel() {
    companion object {
        private const val HEARTBEAT_INTERVAL_MS = 10_000L
        private const val HEARTBEAT_RETRY_DELAY_MS = 2_000L

        private fun createEventService(serviceBaseUrl: String): AMRemoteService {
            return createRetrofitBuilder()
                .baseUrl(serviceBaseUrl)
                .client(
                    OkHttpClient.Builder()
                        .connectTimeout(5, TimeUnit.SECONDS)
                        .readTimeout(0, TimeUnit.SECONDS) // keep-alive
                        .retryOnConnectionFailure(false)
                        .cache(null)
                        .build()
                )
                .build()
                .create()
        }

        private fun createPingService(serviceBaseUrl: String): AMRemoteService {
            return createRetrofitBuilder()
                .baseUrl(serviceBaseUrl)
                .client(
                    OkHttpClient.Builder()
                        .connectTimeout(5, TimeUnit.SECONDS)
                        .writeTimeout(5, TimeUnit.SECONDS)
                        .readTimeout(5, TimeUnit.SECONDS)
                        .callTimeout(5, TimeUnit.SECONDS)
                        .retryOnConnectionFailure(false)
                        .cache(null)
                        .build()
                )
                .build()
                .create()
        }
    }

    constructor(serviceBaseUrl: String) : this(
        amRemoteService = createAMRemoteService(serviceBaseUrl),
        eventServiceFactory = { createEventService(serviceBaseUrl) },
        pingService = createPingService(serviceBaseUrl)
    )

    private val _playerState = MutableStateFlow(AMPlayerState())
    private val _sessions = MutableStateFlow<List<SessionInfo>>(emptyList())
    private val _serverName = MutableStateFlow<String?>(null)
    private val _connectionErrors =
        MutableSharedFlow<Throwable>(replay = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    private var pollerJob: Job? = null
    private var heartbeatJob: Job? = null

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

    val serverName = _serverName.stateIn(
        viewModelScope,
        SharingStarted.Lazily,
        _serverName.value
    )

    private val moshi = Moshi.Builder().build()

    private val eventMessageAdapter by lazy {
        moshi.adapter(EventMessage::class.java).lenient()
    }

    private val playerStateAdapter by lazy {
        moshi.adapter(PlayerStateResponse::class.java).lenient()
    }

    private val artworkAdapter by lazy {
        moshi.adapter(ArtworkResponse::class.java).lenient()
    }

    private val volumeAdapter by lazy {
        moshi.adapter(VolumeState::class.java).lenient()
    }

    private val trackDataAdapter by lazy {
        moshi.adapter(TrackData::class.java).lenient()
    }

    private val sessionListAdapter by lazy {
        val type = Types.newParameterizedType(List::class.java, SessionInfo::class.java)
        moshi.adapter<List<SessionInfo>>(type).lenient()
    }

    private val amEventFlow = flow {
        supervisorScope {
            runCatching {
                val amSubService = eventServiceFactory()
                val response = amSubService.subscribeToEvents().await()

                response.use {
                    it.byteStream().bufferedReader().use { reader ->
                        while (coroutineContext.isActive) {
                            val line = reader.readLine()
                                ?: throw EOFException("Event stream closed by server")

                            when {
                                line.startsWith("data: ") -> {
                                    runCatching {
                                        val json = line.substringAfter("data: ")
                                        val event = eventMessageAdapter.fromJson(json)!!
                                        emit(event)
                                    }.onFailure {
                                        Log.e("AMRemote", "error reading player state", it)
                                    }
                                }

                                line.isEmpty() -> {
                                    // empty line; data terminator
                                }
                            }
                        }
                    }
                }
            }.onFailure {
                if (it is CancellationException) throw it
                Log.e("AMRemote", "error getting player state", it)
                throw it
            }
        }
    }
        .retryWhen { cause, attempt ->
            if (cause is CancellationException) {
                false
            } else if (cause is SocketTimeoutException || cause is SocketException || cause is EOFException) {
                false
            } else if (cause is IOException && attempt < 2) {
                delay(1000L * (attempt + 1))
                true
            } else {
                false
            }
        }
        .cancellable()

    val connectionErrors: SharedFlow<Throwable> = _connectionErrors.asSharedFlow()

    fun startPolling() {
        pollerJob?.cancel()
        pollerJob = viewModelScope.launch(defaultDispatcher) {
            supervisorScope {
                amEventFlow.flowOn(ioDispatcher)
                    .catch {
                        heartbeatJob?.cancel()
                        handleConnectionError(it)
                    }
                    .collect { event ->
                        if (BuildConfig.DEBUG) {
                            Log.d("AMRemote", "event received - ${event.eventType}")
                        }

                        when (event.eventType) {
                            AMEventType.TRACK_CHANGE,
                            AMEventType.PLAYER_STATE_CHANGED -> {
                                val payload = playerStateAdapter.fromJsonValue(event.payload)!!

                                if (BuildConfig.DEBUG) {
                                    Log.d(
                                        "AMRemote",
                                        "artwork - ${payload.artwork != null}; hash = ${payload.artwork?.hashCode() ?: 0}"
                                    )
                                }

                                val oldState = _playerState.value
                                val newState = payload.toAMPlayerState()

                                _playerState.update {
                                    if (event.eventType == AMEventType.PLAYER_STATE_CHANGED) {
                                        newState.copy(
                                            artwork = newState.artwork?.takeIf { it.artworkBytes != null }
                                                ?: oldState.artwork,
                                            trackData = newState.trackData ?: oldState.trackData,
                                            volumeState = newState.volumeState
                                                ?: oldState.volumeState
                                        )
                                    } else {
                                        // Copy new state with existing artwork
                                        if (newState.artwork?.artworkBytes != null) {
                                            newState.copy(
                                                volumeState = newState.volumeState
                                                    ?: oldState.volumeState
                                            )
                                        } else {
                                            newState.copy(
                                                artwork = it.artwork,
                                                volumeState = newState.volumeState
                                                    ?: oldState.volumeState
                                            )
                                        }
                                    }
                                }

                                if (event.eventType == AMEventType.TRACK_CHANGE) {
                                    // Track change
                                    if (BuildConfig.DEBUG) {
                                        Log.d(
                                            "AMRemote",
                                            "track change - old = ${oldState.trackData?.getKey()}; new = ${newState.trackData?.getKey()}"
                                        )
                                    }
                                    if (oldState.trackData?.getKey() != newState.trackData?.getKey() && newState.trackData?.name != null && newState.artwork?.artworkBytes == null) {
                                        if (BuildConfig.DEBUG) {
                                            Log.d("AMRemote", "track change; fetching artwork")
                                        }
                                        _playerState.update { it.copy(artwork = null) }
                                    }
                                }
                            }

                            AMEventType.ARTWORK_CHANGED -> {
                                val artworkResponse = artworkAdapter.fromJsonValue(event.payload)
                                _playerState.update { it.copy(artwork = artworkResponse?.toArtwork()) }
                            }

                            AMEventType.VOLUME_CHANGED -> {
                                val volumeState = volumeAdapter.fromJsonValue(event.payload)
                                _playerState.update { it.copy(volumeState = volumeState) }
                            }

                            AMEventType.PLAYBACK_POSITION_CHANGED -> {
                                val oldTrackState = _playerState.value.trackData
                                val newTrackState = trackDataAdapter.fromJsonValue(event.payload)

                                _playerState.update {
                                    it.copy(
                                        trackData = oldTrackState?.let { t ->
                                            t.copy(progress = newTrackState?.progress ?: t.progress)
                                        }
                                    )
                                }
                            }

                            AMEventType.SESSIONS_CHANGED -> {
                                val updatedSessions =
                                    sessionListAdapter.fromJsonValue(event.payload)
                                if (updatedSessions != null) {
                                    _sessions.value = updatedSessions
                                }
                            }
                        }
                    }
            }
        }
        heartbeatJob?.cancel()
        heartbeatJob = viewModelScope.launch(ioDispatcher) {
            var consecutiveFailures = 0
            while (isActive) {
                delay(if (consecutiveFailures == 0) heartbeatIntervalMs else heartbeatRetryDelayMs)

                val pingResult = runCatching {
                    pingService.ping().await()
                }

                if (pingResult.isSuccess) {
                    consecutiveFailures = 0
                } else {
                    val error = pingResult.exceptionOrNull()
                    if (error is CancellationException) throw error

                    consecutiveFailures++
                    Log.w("AMRemote", "heartbeat ping failed ($consecutiveFailures)", error)

                    if (consecutiveFailures >= 2) {
                        val connectionError = when (error) {
                            is IOException -> error
                            is HttpException -> error
                            else -> IOException("Lost connection to remote server", error)
                        }
                        pollerJob?.cancel()
                        handleConnectionError(connectionError)
                        break
                    }
                }
            }
        }
    }

    fun stopPolling() {
        pollerJob?.cancel()
        pollerJob = null
        heartbeatJob?.cancel()
        heartbeatJob = null
    }

    suspend fun updatePlayerState(includeArtwork: Boolean = false) = withContext(Dispatchers.IO) {
        runCatching {
            val state = amRemoteService.getPlayerState(includeArtwork).await()

            _playerState.update {
                if (includeArtwork) {
                    withContext(Dispatchers.IO) {
                        state.toAMPlayerState()
                    }
                } else {
                    state.toAMPlayerState().copy(
                        artwork = it.artwork
                    )
                }
            }
        }.onFailure {
            Log.e("AMRemote", "error getting player state", it)
            handleConnectionError(it)
        }
    }

    private suspend fun updateArtwork() = withContext(Dispatchers.IO) {
        runCatching {
            val artworkData = amRemoteService.getArtwork().await()

            _playerState.update {
                it.copy(artwork = artworkData.toArtwork())
            }
        }.onFailure {
            Log.e("AMRemote", "error getting player state", it)
            handleConnectionError(it)
        }
    }

    suspend fun sendCommand(@AMRemoteCommand command: String) = withContext(Dispatchers.IO) {
        runCatching {
            amRemoteService.sendPlayerCommand(command).await()
        }.onFailure {
            Log.e("AMRemote", "error sending command", it)
            handleConnectionError(it)
        }
    }

    suspend fun updateVolume(volume: Float) = withContext(Dispatchers.IO) {
        runCatching {
            amRemoteService.updateVolume(volume).await()
        }.onFailure {
            Log.e("AMRemote", "error updating volume", it)
            handleConnectionError(it)
        }
    }

    suspend fun setMute(isMuted: Boolean) = withContext(Dispatchers.IO) {
        runCatching {
            amRemoteService.setMute(isMuted).await()
        }.onFailure {
            Log.e("AMRemote", "error setting mute", it)
            handleConnectionError(it)
        }
    }

    suspend fun updatePlaybackPosition(positionInSeconds: Double) = withContext(Dispatchers.IO) {
        runCatching {
            amRemoteService.updatePlaybackPosition(positionInSeconds).await()
        }.onFailure {
            Log.e("AMRemote", "error setting playback position", it)
            handleConnectionError(it)
        }
    }

    suspend fun updateSessions() = withContext(Dispatchers.IO) {
        runCatching {
            val sessions = amRemoteService.getSessions().await()
            _sessions.value = sessions
        }.onFailure {
            Log.e("AMRemote", "error getting sessions", it)
        }
    }

    suspend fun updateServerInfo() = withContext(Dispatchers.IO) {
        runCatching {
            val info = amRemoteService.getServerInfo().await()
            val machineName = info.machineName?.trim()?.takeIf { it.isNotEmpty() }
            if (machineName != null) {
                _serverName.value = machineName
            }
        }.onFailure {
            Log.d("AMRemote", "unable to fetch server info", it)
        }
    }

    suspend fun setActiveSession(sessionId: String) = withContext(Dispatchers.IO) {
        runCatching {
            amRemoteService.setActiveSession(sessionId).await()
        }.onFailure {
            Log.e("AMRemote", "error setting active session", it)
            handleConnectionError(it)
        }
    }

    private fun handleConnectionError(ex: Throwable) {
        if (ex is IOException || ex is HttpException) {
            _connectionErrors.tryEmit(ex)
        }
    }

    override fun onCleared() {
        stopPolling()
        super.onCleared()
    }
}