package com.thewizrd.mediacontroller.remote.viewmodels

import android.app.Application
import android.util.Log
import androidx.lifecycle.viewModelScope
import com.github.druk.rx2dnssd.BonjourService
import com.github.druk.rx2dnssd.Rx2Dnssd
import com.github.druk.rx2dnssd.Rx2DnssdEmbedded
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.cancellable
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.reactive.asFlow

open class MDnsDiscoveryViewModel internal constructor(
    app: Application,
    private val dnssd: Rx2Dnssd,
    private val ioDispatcher: CoroutineDispatcher
) : BaseDiscoveryViewModel(app) {
    companion object {
        const val TAG = "MDnsDiscovery"
    }

    constructor(app: Application) : this(
        app = app,
        dnssd = Rx2DnssdEmbedded(app.applicationContext),
        ioDispatcher = Dispatchers.IO
    )

    private var browserJob: Job? = null
    private var resolveJob: Job? = null

    override fun initializeDiscovery() {
        stopDiscoveryTimer()
        browserJob?.cancel()
        resolveJob?.cancel()
        resolveJob = null

        browserJob = dnssd.browse(SERVICE_TYPE, "local.")
            .compose(dnssd.resolve())
            .compose(dnssd.queryIPRecords())
            .asFlow()
            .cancellable()
            .onStart {
                // Update to searching state
                _remoteServiceState.update {
                    it.copy(
                        discoveryState = DiscoveryState.SEARCHING,
                        serviceInfo = null
                    )
                }
            }
            .onCompletion {
                browserJob = null
            }
            .catch {
                Log.e(TAG, "Error", it)
            }
            .onEach { service ->
                if (currentCoroutineContext().isActive) {
                    if (service.isLost) {
                        serviceLost()
                    } else {
                        serviceResolved(service)
                    }
                }
            }
            .flowOn(ioDispatcher)
            .launchIn(viewModelScope)

        startDiscoveryTimer()
    }

    override fun stopDiscovery() {
        browserJob?.cancel()
        browserJob = null
        resolveJob?.cancel()
        resolveJob = null

        super.stopDiscovery()
    }

    private fun serviceResolved(service: BonjourService) {
        // Service found; stop timer
        stopDiscoveryTimer()

        val hostAddress = service.inetAddresses.firstOrNull()?.hostAddress ?: return
        val serviceAddress = "http://${hostAddress}:${service.port}"

        resolveJob?.cancel()
        resolveJob = viewModelScope.launch {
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
                serviceLost()
            }
        }
    }

    private fun serviceLost() {
        // Service removed
        stopDiscoveryTimer()
        resetServiceState()
    }
}