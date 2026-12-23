package com.thewizrd.mediacontroller.remote.services.background

import android.content.Context
import android.media.MediaRoute2Info
import android.media.MediaRouter2
import android.media.RouteDiscoveryPreference
import android.media.RouteListingPreference
import android.os.Build
import android.os.Handler
import android.util.Log
import androidx.annotation.RequiresApi
import java.util.concurrent.Executor

@RequiresApi(Build.VERSION_CODES.R)
internal class RemoteOutputRouter(
    context: Context,
    private val mainHandler: Handler,
    private val onRoutingControllerChanged: (String?) -> Unit,
    private val onVolumeChangeRequested: (Int) -> Unit,
    private val onStopRequested: () -> Unit
) {
    companion object {
        private const val TAG = "RemoteOutputRouter"
    }

    private val mediaRouter2 = MediaRouter2.getInstance(context.applicationContext)
    private val callbackExecutor = Executor { runnable -> mainHandler.post(runnable) }

    private var isStarted = false
    private var hasEstablishedRemoteRoute = false
    private var transferPending = false
    private var routingController: MediaRouter2.RoutingController? = null

    private val routeCallback = object : MediaRouter2.RouteCallback() {
        @Deprecated("Deprecated in Java")
        override fun onRoutesAdded(routes: MutableList<MediaRoute2Info>) {
            if (isStarted) {
                transferToRemoteRouteIfAvailable()
            }
        }

        override fun onRoutesUpdated(routes: MutableList<MediaRoute2Info>) {
            if (isStarted) {
                transferToRemoteRouteIfAvailable()
            }
        }

        @Deprecated("Deprecated in Java")
        override fun onRoutesRemoved(routes: MutableList<MediaRoute2Info>) {
            if (routes.any { isOurRemoteRoute(it) } && routingController?.isReleased == true) {
                routingController = null
                transferPending = false
                onRoutingControllerChanged(null)
            }
        }
    }

    private val transferCallback = object : MediaRouter2.TransferCallback() {
        override fun onTransfer(
            oldController: MediaRouter2.RoutingController,
            newController: MediaRouter2.RoutingController
        ) {
            transferPending = false

            val remoteRoute = newController.selectedRoutes.firstOrNull { isOurRemoteRoute(it) }
            if (remoteRoute != null) {
                routingController = newController
                hasEstablishedRemoteRoute = true
                updateRouteListingPreference(remoteRoute.id)
                onRoutingControllerChanged(newController.id)
            } else {
                val shouldStop = isStarted && hasEstablishedRemoteRoute
                routingController = null
                hasEstablishedRemoteRoute = false
                onRoutingControllerChanged(null)
                if (shouldStop) {
                    onStopRequested()
                }
            }
        }

        override fun onTransferFailure(requestedRoute: MediaRoute2Info) {
            transferPending = false
            Log.w(TAG, "Failed to transfer to remote route: ${requestedRoute.name}")
        }

        override fun onStop(controller: MediaRouter2.RoutingController) {
            if (controller.id == routingController?.id) {
                val shouldStop = isStarted && hasEstablishedRemoteRoute
                routingController = null
                hasEstablishedRemoteRoute = false
                transferPending = false
                onRoutingControllerChanged(null)
                if (shouldStop) {
                    onStopRequested()
                }
            }
        }
    }

    fun start(deviceName: String, initialVolume: Int) {
        RemoteRouteRegistry.updateActiveRoute(
            name = deviceName,
            initialVolume = initialVolume,
            volumeChangeHandler = onVolumeChangeRequested
        )

        if (!isStarted) {
            isStarted = true
            val preference = RouteDiscoveryPreference.Builder(
                listOf(RemoteMediaRouteProviderService.FEATURE_REMOTE_PLAYBACK),
                true
            ).build()

            runCatching {
                mediaRouter2.registerRouteCallback(callbackExecutor, routeCallback, preference)
                mediaRouter2.registerTransferCallback(callbackExecutor, transferCallback)
            }.onFailure {
                Log.w(TAG, "Error registering MediaRouter2 callbacks", it)
            }
        }

        transferToRemoteRouteIfAvailable()
    }

    fun updateDeviceName(deviceName: String) {
        if (deviceName.isNotBlank()) {
            RemoteRouteRegistry.updateDeviceName(deviceName)
        }
    }

    fun updateVolume(volume: Int) {
        RemoteRouteRegistry.updateVolume(volume)
    }

    fun stop() {
        isStarted = false
        hasEstablishedRemoteRoute = false
        transferPending = false

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            try {
                mediaRouter2.routeListingPreference = null
            } catch (_: Exception) {
            }
        }

        val activeController = routingController
        routingController = null
        if (activeController != null && !activeController.isReleased) {
            try {
                activeController.release()
            } catch (_: Exception) {
            }
        }

        try {
            mediaRouter2.unregisterRouteCallback(routeCallback)
        } catch (_: Exception) {
        }
        try {
            mediaRouter2.unregisterTransferCallback(transferCallback)
        } catch (_: Exception) {
        }

        RemoteRouteRegistry.clearActiveRoute()
        onRoutingControllerChanged(null)
    }

    private fun transferToRemoteRouteIfAvailable() {
        val current = routingController
        if (current != null && !current.isReleased) {
            return
        }
        if (transferPending) {
            return
        }

        val remoteRoute = runCatching {
            mediaRouter2.routes.firstOrNull { isOurRemoteRoute(it) }
        }.getOrNull() ?: return

        updateRouteListingPreference(remoteRoute.id)

        transferPending = true
        runCatching {
            mediaRouter2.transferTo(remoteRoute)
        }.onFailure {
            transferPending = false
            Log.w(TAG, "Error transferring to remote route", it)
        }
    }

    private fun updateRouteListingPreference(routeId: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            return
        }

        try {
            val item = RouteListingPreference.Item.Builder(routeId)
                .setFlags(RouteListingPreference.Item.FLAG_ONGOING_SESSION)
                .setSelectionBehavior(RouteListingPreference.Item.SELECTION_BEHAVIOR_TRANSFER)
                .build()
            val preference = RouteListingPreference.Builder()
                .setItems(listOf(item))
                .setUseSystemOrdering(false)
                .build()
            mediaRouter2.setRouteListingPreference(preference)
        } catch (ex: Exception) {
            Log.w(TAG, "Error setting RouteListingPreference", ex)
        }
    }

    private fun isOurRemoteRoute(route: MediaRoute2Info): Boolean {
        return route.features.contains(RemoteMediaRouteProviderService.FEATURE_REMOTE_PLAYBACK)
    }
}
