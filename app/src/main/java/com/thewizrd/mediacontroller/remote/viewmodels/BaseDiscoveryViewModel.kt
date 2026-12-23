package com.thewizrd.mediacontroller.remote.viewmodels

import android.app.Application
import android.net.Uri
import android.util.Log
import androidx.annotation.CallSuper
import androidx.annotation.StringRes
import androidx.datastore.preferences.core.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.thewizrd.mediacontroller.remote.model.http.createRetrofitBuilder
import com.thewizrd.mediacontroller.remote.preferences.PREFKEY_LASTSERVICEADDRESS
import com.thewizrd.mediacontroller.remote.preferences.dataStore
import com.thewizrd.mediacontroller.remote.services.AMRemoteService
import com.thewizrd.mediacontroller.remote.utils.ErrorMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import retrofit2.await
import retrofit2.create
import java.util.concurrent.TimeUnit

abstract class BaseDiscoveryViewModel(private val app: Application) : AndroidViewModel(app) {
    companion object {
        const val SERVICE_TYPE = "_itunes-smtc._tcp"
        const val SERVICE_NAME = "media-controller-remote"
        const val DISPLAY_NAME_ATTRIBUTE = "displayName"
    }

    private var initJob: Job? = null
    private var connectJob: Job? = null
    private val timerLock = Any()
    private var discoveryTimer: Job? = null
    protected open var DISCOVERY_TIMEOUT: Long = 30000

    protected val _remoteServiceState =
        MutableStateFlow(ServiceState(discoveryState = DiscoveryState.SEARCHING))

    val remoteServiceState = _remoteServiceState.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        _remoteServiceState.value
    )

    protected val _errorMessagesFlow = MutableSharedFlow<ErrorMessage>(replay = 0)

    val errorMessagesFlow: SharedFlow<ErrorMessage> = _errorMessagesFlow

    private val lastServiceAddressFlow by lazy {
        app.applicationContext.dataStore.data.map {
            it[PREFKEY_LASTSERVICEADDRESS]
        }
    }

    protected open suspend fun getLastServiceAddress(): String? {
        return lastServiceAddressFlow.firstOrNull()
    }

    abstract fun initializeDiscovery()

    @CallSuper
    open fun stopDiscovery() {
        initJob?.cancel()
        initJob = null
        connectJob?.cancel()
        connectJob = null
        stopDiscoveryTimer()
        resetServiceState()
    }

    fun init() {
        stopDiscovery()

        initJob = viewModelScope.launch {
            // Update to searching state
            _remoteServiceState.update {
                it.copy(
                    discoveryState = DiscoveryState.SEARCHING,
                    serviceInfo = null
                )
            }

            // Check if last server is available
            val lastServerAddress = getLastServiceAddress()
            val isAvailable =
                !lastServerAddress.isNullOrBlank() && checkServerAvailability(lastServerAddress)

            ensureActive()

            if (isAvailable) {
                _remoteServiceState.update {
                    it.copy(
                        discoveryState = DiscoveryState.DISCOVERED,
                        serviceInfo = lastServerAddress
                    )
                }
            } else {
                // Fallback to discovery
                initializeDiscovery()
            }
        }
    }

    open suspend fun checkServerAvailability(serviceAddress: String): Boolean {
        return withContext(Dispatchers.IO) {
            runCatching {
                val amRemoteService = createRetrofitBuilder()
                    .baseUrl(serviceAddress)
                    .client(
                        // fail fast
                        OkHttpClient.Builder()
                            .connectTimeout(5, TimeUnit.SECONDS)
                            .writeTimeout(5, TimeUnit.SECONDS)
                            .readTimeout(5, TimeUnit.SECONDS)
                            .callTimeout(5, TimeUnit.SECONDS)
                            .retryOnConnectionFailure(false)
                            .build()
                    )
                    .build()
                    .create<AMRemoteService>()

                amRemoteService.ping().await()

                // If we get here, we're good
                true
            }.getOrElse {
                if (it is CancellationException) throw it
                Log.e("BaseDiscovery", "Error", it)
                false
            }
        }
    }

    protected fun startDiscoveryTimer() {
        synchronized(timerLock) {
            discoveryTimer?.cancel()
            discoveryTimer = viewModelScope.launch {
                supervisorScope {
                    delay(DISCOVERY_TIMEOUT)

                    if (isActive) {
                        stopDiscovery()
                    }
                }
            }
        }
    }

    protected fun stopDiscoveryTimer() {
        synchronized(timerLock) {
            discoveryTimer?.cancel()
            discoveryTimer = null
        }
    }

    protected fun resetServiceState() {
        _remoteServiceState.update {
            it.copy(
                discoveryState = DiscoveryState.NOT_FOUND,
                serviceInfo = null
            )
        }
    }

    protected open suspend fun saveLastServiceAddress(serviceAddress: String) {
        app.dataStore.edit { prefs ->
            prefs[PREFKEY_LASTSERVICEADDRESS] = serviceAddress
        }
    }

    fun requestConnect(uri: Uri) {
        val serviceAddress = "http://${uri.host}:${uri.port}"

        stopDiscovery()

        connectJob = viewModelScope.launch {
            // Update to searching state
            _remoteServiceState.update {
                it.copy(
                    discoveryState = DiscoveryState.SEARCHING,
                    serviceInfo = null
                )
            }

            // Verify if service available
            val isAvailable = checkServerAvailability(serviceAddress)

            ensureActive()

            if (isAvailable) {
                // Store server address
                saveLastServiceAddress(serviceAddress)

                ensureActive()

                _remoteServiceState.update {
                    it.copy(
                        discoveryState = DiscoveryState.DISCOVERED,
                        serviceInfo = serviceAddress
                    )
                }
            } else {
                _errorMessagesFlow.emit(ErrorMessage.String("Failed to connect to server"))
                resetServiceState()
            }
        }
    }

    protected suspend fun postErrorMessage(@StringRes resId: Int) {
        postErrorMessage(ErrorMessage.Resource(resId))
    }

    protected suspend fun postErrorMessage(message: String) {
        postErrorMessage(ErrorMessage.String(message))
    }

    suspend fun postErrorMessage(error: ErrorMessage) {
        _errorMessagesFlow.emit(error)
    }

    override fun onCleared() {
        stopDiscovery()
        super.onCleared()
    }
}