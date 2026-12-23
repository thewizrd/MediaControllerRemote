package com.thewizrd.mediacontroller.remote.services.background

import android.media.MediaRoute2Info
import android.media.MediaRoute2ProviderService
import android.media.RouteDiscoveryPreference
import android.media.RoutingSessionInfo
import android.os.Build
import android.os.Bundle
import androidx.annotation.RequiresApi

@RequiresApi(Build.VERSION_CODES.R)
class RemoteMediaRouteProviderService : MediaRoute2ProviderService() {
    companion object {
        const val FEATURE_REMOTE_PLAYBACK =
            "com.thewizrd.mediacontroller.remote.CATEGORY_REMOTE_PLAYBACK"
        const val ROUTE_ID_PC = "remote_pc_route"
        const val SESSION_ID_PC = "remote_pc_session"
    }

    private val sessionLock = Any()
    private var activeSessionInfo: RoutingSessionInfo? = null

    override fun onCreate() {
        super.onCreate()
        RemoteRouteRegistry.attachProvider(this)
        syncRoutesAndSession()
    }

    override fun onDestroy() {
        clearRoutesAndSession()
        RemoteRouteRegistry.detachProvider(this)
        super.onDestroy()
    }

    override fun onDiscoveryPreferenceChanged(preference: RouteDiscoveryPreference) {
        super.onDiscoveryPreferenceChanged(preference)
        syncRoutesAndSession()
    }

    override fun onCreateSession(
        requestId: Long,
        packageName: String,
        routeId: String,
        sessionHints: Bundle?
    ) {
        val state = RemoteRouteRegistry.getState()
        val deviceName = state.deviceName
        if (packageName != this.packageName || routeId != ROUTE_ID_PC || deviceName.isNullOrBlank()) {
            notifyRequestFailed(requestId, REASON_ROUTE_NOT_AVAILABLE)
            return
        }

        val sessionInfo = buildSessionInfo(packageName, deviceName, state.volume)
        synchronized(sessionLock) {
            activeSessionInfo = sessionInfo
        }
        notifySessionCreated(requestId, sessionInfo)
    }

    override fun onReleaseSession(requestId: Long, sessionId: String) {
        val released = synchronized(sessionLock) {
            if (activeSessionInfo?.id == sessionId) {
                activeSessionInfo = null
                true
            } else {
                false
            }
        }

        if (released) {
            notifySessionReleased(sessionId)
        } else {
            notifyRequestFailed(requestId, REASON_UNKNOWN_ERROR)
        }
    }

    override fun onSelectRoute(requestId: Long, sessionId: String, routeId: String) {
        notifyRequestFailed(requestId, REASON_REJECTED)
    }

    override fun onDeselectRoute(requestId: Long, sessionId: String, routeId: String) {
        notifyRequestFailed(requestId, REASON_REJECTED)
    }

    override fun onTransferToRoute(requestId: Long, sessionId: String, routeId: String) {
        val session = synchronized(sessionLock) { activeSessionInfo }
        if (session != null && session.id == sessionId && routeId == ROUTE_ID_PC) {
            notifySessionUpdated(session)
        } else {
            notifyRequestFailed(requestId, REASON_REJECTED)
        }
    }

    override fun onSetRouteVolume(requestId: Long, routeId: String, volume: Int) {
        if (routeId != ROUTE_ID_PC) {
            notifyRequestFailed(requestId, REASON_ROUTE_NOT_AVAILABLE)
            return
        }

        handleVolumeRequest(volume)
    }

    override fun onSetSessionVolume(requestId: Long, sessionId: String, volume: Int) {
        val matches = synchronized(sessionLock) { activeSessionInfo?.id == sessionId }
        if (!matches) {
            notifyRequestFailed(requestId, REASON_UNKNOWN_ERROR)
            return
        }

        handleVolumeRequest(volume)
    }

    private fun handleVolumeRequest(volume: Int) {
        val clamped = volume.coerceIn(0, 100)
        RemoteRouteRegistry.updateVolumeFromSystem(clamped)
        syncRoutesAndSession()
    }

    internal fun syncRoutesAndSession() {
        val state = RemoteRouteRegistry.getState()
        val deviceName = state.deviceName

        if (deviceName.isNullOrBlank()) {
            clearRoutesAndSession()
            return
        }

        val route = buildRouteInfo(deviceName, state.volume)
        notifyRoutes(listOf(route))

        val updatedSession = synchronized(sessionLock) {
            val current = activeSessionInfo ?: return@synchronized null
            val rebuilt = buildSessionInfo(current.clientPackageName, deviceName, state.volume)
            activeSessionInfo = rebuilt
            rebuilt
        }

        if (updatedSession != null) {
            notifySessionUpdated(updatedSession)
        }
    }

    internal fun clearRoutesAndSession() {
        val previousSessionId = synchronized(sessionLock) {
            val id = activeSessionInfo?.id
            activeSessionInfo = null
            id
        }

        if (previousSessionId != null) {
            notifySessionReleased(previousSessionId)
        }

        notifyRoutes(emptyList())
    }

    private fun buildRouteInfo(deviceName: String, volume: Int): MediaRoute2Info {
        return MediaRoute2Info.Builder(ROUTE_ID_PC, deviceName)
            .addFeature(FEATURE_REMOTE_PLAYBACK)
            .setConnectionState(MediaRoute2Info.CONNECTION_STATE_CONNECTED)
            .setVolumeHandling(MediaRoute2Info.PLAYBACK_VOLUME_VARIABLE)
            .setVolumeMax(100)
            .setVolume(volume.coerceIn(0, 100))
            .apply {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    setType(MediaRoute2Info.TYPE_REMOTE_SPEAKER)
                    setVisibilityRestricted(setOf(packageName))
                }
            }
            .build()
    }

    private fun buildSessionInfo(
        clientPackageName: String,
        deviceName: String,
        volume: Int
    ): RoutingSessionInfo {
        return RoutingSessionInfo.Builder(SESSION_ID_PC, clientPackageName)
            .setName(deviceName)
            .addSelectedRoute(ROUTE_ID_PC)
            .setVolumeHandling(MediaRoute2Info.PLAYBACK_VOLUME_VARIABLE)
            .setVolumeMax(100)
            .setVolume(volume.coerceIn(0, 100))
            .build()
    }
}

@RequiresApi(Build.VERSION_CODES.R)
internal object RemoteRouteRegistry {
    internal data class RouteState(
        val deviceName: String?,
        val volume: Int
    )

    private val lock = Any()
    private var deviceName: String? = null
    private var volume: Int = 50
    private var onVolumeChangeRequested: ((Int) -> Unit)? = null
    private var provider: RemoteMediaRouteProviderService? = null

    fun attachProvider(service: RemoteMediaRouteProviderService) {
        synchronized(lock) {
            provider = service
        }
    }

    fun detachProvider(service: RemoteMediaRouteProviderService) {
        synchronized(lock) {
            if (provider === service) {
                provider = null
            }
        }
    }

    fun getState(): RouteState {
        synchronized(lock) {
            return RouteState(deviceName = deviceName, volume = volume)
        }
    }

    fun updateActiveRoute(
        name: String,
        initialVolume: Int,
        volumeChangeHandler: (Int) -> Unit
    ) {
        val currentProvider = synchronized(lock) {
            deviceName = name
            volume = initialVolume.coerceIn(0, 100)
            onVolumeChangeRequested = volumeChangeHandler
            provider
        }
        currentProvider?.syncRoutesAndSession()
    }

    fun updateDeviceName(name: String) {
        val currentProvider = synchronized(lock) {
            if (deviceName == name) return
            deviceName = name
            provider
        }
        currentProvider?.syncRoutesAndSession()
    }

    fun updateVolume(newVolume: Int) {
        val clamped = newVolume.coerceIn(0, 100)
        val currentProvider = synchronized(lock) {
            if (volume == clamped) return
            volume = clamped
            provider
        }
        currentProvider?.syncRoutesAndSession()
    }

    fun updateVolumeFromSystem(newVolume: Int) {
        val clamped = newVolume.coerceIn(0, 100)
        val callback = synchronized(lock) {
            volume = clamped
            onVolumeChangeRequested
        }
        callback?.invoke(clamped)
    }

    fun clearActiveRoute() {
        val currentProvider = synchronized(lock) {
            deviceName = null
            onVolumeChangeRequested = null
            provider
        }
        currentProvider?.clearRoutesAndSession()
    }
}
