package com.thewizrd.mediacontroller.remote.viewmodels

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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.Executors

class NSDDiscoveryViewModel(app: Application) : BaseDiscoveryViewModel(app),
    NsdManager.DiscoveryListener,
    NsdManager.ResolveListener {
    companion object {
        const val TAG = "NSDDiscovery"
    }

    private val nsdManager = app.getSystemService(Context.NSD_SERVICE) as NsdManager
    private var discoveryJob: Job? = null

    @Volatile
    private var isDiscoveryActive = false

    @Volatile
    private var activeServiceInfoCallback: Any? = null

    override fun initializeDiscovery() {
        discoveryJob?.cancel()
        discoveryJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                stopNsdDiscovery()
                stopDiscoveryTimer()

                ensureActive()

                _remoteServiceState.update {
                    it.copy(
                        discoveryState = DiscoveryState.SEARCHING,
                        serviceInfo = null
                    )
                }

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
                    SdkExtensions.getExtensionVersion(Build.VERSION_CODES.TIRAMISU) >= 22
                ) {
                    val discoveryRequest = DiscoveryRequest.Builder(SERVICE_TYPE)
                        .setFlags(DiscoveryRequest.FLAG_SHOW_PICKER)
                        .build()

                    val callback = createServiceInfoCallback()
                    activeServiceInfoCallback = callback

                    nsdManager.registerServiceInfoCallback(
                        discoveryRequest,
                        Executors.newSingleThreadExecutor(),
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

                startDiscoveryTimer()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                e.printStackTrace()
                resetServiceState()
            }
        }
    }

    private fun stopNsdDiscovery() {
        isDiscoveryActive = false

        runCatching {
            nsdManager.stopServiceDiscovery(this@NSDDiscoveryViewModel)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            unregisterActiveServiceInfoCallback()
            runCatching {
                nsdManager.stopServiceResolution(this)
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun unregisterActiveServiceInfoCallback() {
        val callback = activeServiceInfoCallback as? NsdManager.ServiceInfoCallback ?: return
        activeServiceInfoCallback = null
        runCatching {
            nsdManager.unregisterServiceInfoCallback(callback)
        }
    }

    override fun stopDiscovery() {
        discoveryJob?.cancel()
        discoveryJob = null
        stopNsdDiscovery()
        super.stopDiscovery()
    }

    override fun onStartDiscoveryFailed(serviceType: String?, errorCode: Int) {
        Log.e(TAG, "Discovery failed: Error code:$errorCode")
        isDiscoveryActive = false
        runCatching {
            nsdManager.stopServiceDiscovery(this)
        }
        stopDiscoveryTimer()
        resetServiceState()
    }

    override fun onStopDiscoveryFailed(serviceType: String?, errorCode: Int) {
        Log.e(TAG, "Discovery failed: Error code:$errorCode")
        isDiscoveryActive = false
        runCatching {
            nsdManager.stopServiceDiscovery(this)
        }
    }

    override fun onDiscoveryStarted(serviceType: String?) {
        Log.d(TAG, "Service discovery started")
    }

    override fun onDiscoveryStopped(serviceType: String?) {
        Log.i(TAG, "Discovery stopped: $serviceType")
        isDiscoveryActive = false
    }

    override fun onServiceFound(serviceInfo: NsdServiceInfo?) {
        // A service was found! Do something with it.
        Log.d(TAG, "Service discovery success - $serviceInfo")

        if (!isDiscoveryActive) return

        if (serviceInfo?.serviceType?.trimEnd('.') == SERVICE_TYPE) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                unregisterActiveServiceInfoCallback()

                val callback = createServiceInfoCallback()
                activeServiceInfoCallback = callback
                nsdManager.registerServiceInfoCallback(
                    serviceInfo,
                    Executors.newSingleThreadExecutor(),
                    callback
                )
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                nsdManager.resolveService(serviceInfo, Executors.newSingleThreadExecutor(), this)
            } else {
                nsdManager.resolveService(serviceInfo, this)
            }
        }
    }

    override fun onServiceLost(serviceInfo: NsdServiceInfo?) {
        if (isDiscoveryActive && serviceInfo?.serviceType?.trimEnd('.') == SERVICE_TYPE) {
            // Service removed
            stopDiscoveryTimer()
            resetServiceState()
        }
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun createServiceInfoCallback(): NsdManager.ServiceInfoCallback {
        return object : NsdManager.ServiceInfoCallback {

            override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) {
                Log.e(TAG, "Service info callback registration failed: Error code: $errorCode")
                if (activeServiceInfoCallback === this) {
                    activeServiceInfoCallback = null
                    stopDiscoveryTimer()
                    resetServiceState()
                }
            }

            override fun onServiceUpdated(serviceInfo: NsdServiceInfo) {
                if (activeServiceInfoCallback === this) {
                    onServiceResolved(serviceInfo)
                }
            }

            override fun onServiceLost() {
                if (activeServiceInfoCallback === this) {
                    // Service removed
                    stopDiscoveryTimer()
                    resetServiceState()
                }
            }

            override fun onServiceInfoCallbackUnregistered() {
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

    override fun onServiceResolved(serviceInfo: NsdServiceInfo?) {
        if (serviceInfo?.serviceType?.trimEnd('.') == SERVICE_TYPE) {
            // Service found; stop timer and legacy discovery scan
            stopDiscoveryTimer()
            if (isDiscoveryActive) {
                isDiscoveryActive = false
                runCatching {
                    nsdManager.stopServiceDiscovery(this)
                }
            }

            val hostName = serviceInfo.attributes["hostname"]?.decodeToString()
                ?: if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    serviceInfo.hostAddresses.firstOrNull()?.hostName
                } else {
                    serviceInfo.host?.hostName
                } ?: return
            val port =
                serviceInfo.attributes["port"]?.decodeToString() ?: serviceInfo.port.toString()

            val serviceAddress = "http://${hostName}:${port}"

            // Store server address
            saveLastServiceAddress(serviceAddress)

            _remoteServiceState.update {
                it.copy(
                    discoveryState = DiscoveryState.DISCOVERED,
                    serviceInfo = serviceAddress
                )
            }
        }
    }

    override fun onResolveFailed(serviceInfo: NsdServiceInfo?, errorCode: Int) {
        Log.e(TAG, "Resolve failed: $errorCode")
        if (isDiscoveryActive) {
            resetServiceState()
        }
    }
}