package com.thewizrd.mediacontroller.remote.viewmodels

import android.annotation.SuppressLint
import android.app.Application
import android.content.Context
import android.net.nsd.DiscoveryRequest
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.os.ext.SdkExtensions
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

open class NSDDiscoveryViewModel internal constructor(
    app: Application,
    private val ioDispatcher: CoroutineDispatcher,
    private val nsdExecutor: ExecutorService,
    private val sdkIntProvider: () -> Int,
    private val extensionVersionProvider: () -> Int
) : BaseDiscoveryViewModel(app),
    NsdManager.DiscoveryListener,
    NsdManager.ResolveListener {
    companion object {
        const val TAG = "NSDDiscovery"
    }

    constructor(app: Application) : this(
        app = app,
        ioDispatcher = Dispatchers.IO,
        nsdExecutor = Executors.newSingleThreadExecutor(),
        sdkIntProvider = { Build.VERSION.SDK_INT },
        extensionVersionProvider = {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                SdkExtensions.getExtensionVersion(Build.VERSION_CODES.TIRAMISU)
            } else {
                0
            }
        }
    )

    private val nsdManager = app.getSystemService(Context.NSD_SERVICE) as NsdManager
    private val nsdLock = Any()

    private var discoveryJob: Job? = null
    private var resolveJob: Job? = null
    private var discoveryGeneration = 0L

    @Volatile
    private var isDiscoveryActive = false

    @Volatile
    private var activeServiceInfoCallback: Any? = null

    @SuppressLint("NewApi")
    override fun initializeDiscovery() {
        val generation: Long
        synchronized(nsdLock) {
            generation = ++discoveryGeneration
            discoveryJob?.cancel()
            resolveJob?.cancel()
            resolveJob = null
        }

        discoveryJob = viewModelScope.launch(ioDispatcher) {
            try {
                synchronized(nsdLock) {
                    if (generation != discoveryGeneration) return@launch

                    stopNsdDiscoveryLocked()
                    stopDiscoveryTimer()

                    _remoteServiceState.update {
                        it.copy(
                            discoveryState = DiscoveryState.SEARCHING,
                            serviceInfo = null
                        )
                    }

                    startDiscoveryTimer()

                    if (sdkIntProvider() >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
                        extensionVersionProvider() >= 22
                    ) {
                        val discoveryRequest = createDiscoveryRequest()

                        val callback = createServiceInfoCallback(generation)
                        activeServiceInfoCallback = callback

                        nsdManager.registerServiceInfoCallback(
                            discoveryRequest,
                            nsdExecutor,
                            callback
                        )
                    } else {
                        isDiscoveryActive = true
                        nsdManager.discoverServices(
                            SERVICE_TYPE,
                            NsdManager.PROTOCOL_DNS_SD,
                            this@NSDDiscoveryViewModel
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Error initializing NSD discovery", e)
                synchronized(nsdLock) {
                    if (generation == discoveryGeneration) {
                        stopNsdDiscoveryLocked()
                        stopDiscoveryTimer()
                        resetServiceState()
                    }
                }
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    @SuppressLint("NewApi")
    internal open fun createDiscoveryRequest(): DiscoveryRequest {
        return DiscoveryRequest.Builder(SERVICE_TYPE)
            .setFlags(DiscoveryRequest.FLAG_SHOW_PICKER)
            .setDisplayNameAttribute(DISPLAY_NAME_ATTRIBUTE)
            .build()
    }

    @SuppressLint("NewApi")
    private fun stopNsdDiscoveryLocked() {
        isDiscoveryActive = false

        runCatching {
            nsdManager.stopServiceDiscovery(this@NSDDiscoveryViewModel)
        }

        if (sdkIntProvider() >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            unregisterActiveServiceInfoCallbackLocked()
            runCatching {
                nsdManager.stopServiceResolution(this)
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun unregisterActiveServiceInfoCallbackLocked() {
        val callback = activeServiceInfoCallback as? NsdManager.ServiceInfoCallback ?: return
        activeServiceInfoCallback = null
        runCatching {
            nsdManager.unregisterServiceInfoCallback(callback)
        }
    }

    override fun stopDiscovery() {
        synchronized(nsdLock) {
            discoveryGeneration++
            discoveryJob?.cancel()
            discoveryJob = null
            resolveJob?.cancel()
            resolveJob = null
            stopNsdDiscoveryLocked()
            super.stopDiscovery()
        }
    }

    override fun onStartDiscoveryFailed(serviceType: String?, errorCode: Int) {
        Log.e(TAG, "Discovery failed: Error code:$errorCode")
        synchronized(nsdLock) {
            if (isDiscoveryActive) {
                stopNsdDiscoveryLocked()
                stopDiscoveryTimer()
                resetServiceState()
            }
        }
    }

    override fun onStopDiscoveryFailed(serviceType: String?, errorCode: Int) {
        Log.e(TAG, "Discovery failed: Error code:$errorCode")
        synchronized(nsdLock) {
            isDiscoveryActive = false
            runCatching {
                nsdManager.stopServiceDiscovery(this)
            }
        }
    }

    override fun onDiscoveryStarted(serviceType: String?) {
        Log.d(TAG, "Service discovery started")
    }

    override fun onDiscoveryStopped(serviceType: String?) {
        Log.i(TAG, "Discovery stopped: $serviceType")
        synchronized(nsdLock) {
            isDiscoveryActive = false
        }
    }

    @SuppressLint("NewApi")
    override fun onServiceFound(serviceInfo: NsdServiceInfo?) {
        // A service was found! Do something with it.
        Log.d(TAG, "Service discovery success - $serviceInfo")

        synchronized(nsdLock) {
            if (!isDiscoveryActive) return

            if (serviceInfo?.serviceType?.trimEnd('.') == SERVICE_TYPE) {
                if (sdkIntProvider() >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    unregisterActiveServiceInfoCallbackLocked()

                    val callback = createServiceInfoCallback(discoveryGeneration)
                    activeServiceInfoCallback = callback
                    nsdManager.registerServiceInfoCallback(
                        serviceInfo,
                        nsdExecutor,
                        callback
                    )
                } else if (sdkIntProvider() >= Build.VERSION_CODES.TIRAMISU) {
                    @Suppress("DEPRECATION")
                    nsdManager.resolveService(serviceInfo, nsdExecutor, this)
                } else {
                    @Suppress("DEPRECATION")
                    nsdManager.resolveService(serviceInfo, this)
                }
            }
        }
    }

    override fun onServiceLost(serviceInfo: NsdServiceInfo?) {
        synchronized(nsdLock) {
            if (isDiscoveryActive && serviceInfo?.serviceType?.trimEnd('.') == SERVICE_TYPE) {
                // Service removed
                stopDiscoveryTimer()
                resetServiceState()
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun createServiceInfoCallback(generation: Long): NsdManager.ServiceInfoCallback {
        return object : NsdManager.ServiceInfoCallback {

            override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) {
                Log.e(TAG, "Service info callback registration failed: Error code: $errorCode")
                synchronized(nsdLock) {
                    if (activeServiceInfoCallback === this) {
                        activeServiceInfoCallback = null
                        stopNsdDiscoveryLocked()
                        stopDiscoveryTimer()
                        resetServiceState()
                    }
                }
            }

            override fun onServiceUpdated(serviceInfo: NsdServiceInfo) {
                handleResolvedService(serviceInfo, callback = this, generation = generation)
            }

            override fun onServiceLost() {
                synchronized(nsdLock) {
                    if (activeServiceInfoCallback === this) {
                        // Service removed
                        stopNsdDiscoveryLocked()
                        stopDiscoveryTimer()
                        resetServiceState()
                    }
                }
            }

            override fun onServiceInfoCallbackUnregistered() {
                synchronized(nsdLock) {
                    if (activeServiceInfoCallback === this) {
                        activeServiceInfoCallback = null
                        if (_remoteServiceState.value.discoveryState == DiscoveryState.SEARCHING) {
                            stopDiscoveryTimer()
                            resetServiceState()
                        }
                    }
                }
            }
        }
    }

    override fun onServiceResolved(serviceInfo: NsdServiceInfo?) {
        if (serviceInfo == null) return
        handleResolvedService(serviceInfo, callback = null, generation = null)
    }

    @SuppressLint("NewApi")
    private fun handleResolvedService(
        serviceInfo: NsdServiceInfo,
        callback: Any?,
        generation: Long?
    ) {
        if (serviceInfo.serviceType?.trimEnd('.') != SERVICE_TYPE) return

        val hostName = serviceInfo.attributes["hostname"]?.decodeToString()?.takeIf { it.isNotBlank() }
            ?: if (sdkIntProvider() >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                serviceInfo.hostAddresses.firstOrNull()?.hostName
            } else {
                @Suppress("DEPRECATION")
                serviceInfo.host?.hostName
            }?.takeIf { it.isNotBlank() }
            ?: return

        val port = serviceInfo.attributes["port"]?.decodeToString()?.takeIf { it.isNotBlank() }
            ?: serviceInfo.port.toString()

        val serviceAddress = "http://${hostName}:${port}"

        synchronized(nsdLock) {
            if (callback != null) {
                if (activeServiceInfoCallback !== callback || generation != discoveryGeneration) {
                    return
                }
            } else if (!isDiscoveryActive) {
                return
            }

            val currentGeneration = discoveryGeneration

            // Service resolved with valid host; stop timer and active NSD discovery/callbacks
            stopDiscoveryTimer()
            stopNsdDiscoveryLocked()

            resolveJob?.cancel()
            resolveJob = viewModelScope.launch {
                // Store server address before notifying observers
                saveLastServiceAddress(serviceAddress)

                ensureActive()

                synchronized(nsdLock) {
                    if (currentGeneration != discoveryGeneration) return@launch
                    _remoteServiceState.update {
                        it.copy(
                            discoveryState = DiscoveryState.DISCOVERED,
                            serviceInfo = serviceAddress
                        )
                    }
                }
            }
        }
    }

    override fun onResolveFailed(serviceInfo: NsdServiceInfo?, errorCode: Int) {
        Log.e(TAG, "Resolve failed: $errorCode")
        synchronized(nsdLock) {
            if (isDiscoveryActive) {
                stopNsdDiscoveryLocked()
                stopDiscoveryTimer()
                resetServiceState()
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        nsdExecutor.shutdown()
    }
}