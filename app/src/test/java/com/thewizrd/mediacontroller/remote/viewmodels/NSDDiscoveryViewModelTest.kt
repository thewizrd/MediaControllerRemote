package com.thewizrd.mediacontroller.remote.viewmodels

import android.app.Application
import android.content.Context
import android.net.nsd.DiscoveryRequest
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import java.net.InetAddress
import java.util.concurrent.Executor
import java.util.concurrent.ExecutorService

@OptIn(ExperimentalCoroutinesApi::class)
class NSDDiscoveryViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private class TestNSDDiscoveryViewModel(
        app: Application,
        ioDispatcher: CoroutineDispatcher,
        nsdExecutor: ExecutorService,
        sdkInt: Int,
        extensionVersion: Int = 0,
        private val discoveryRequestMock: DiscoveryRequest = mock(),
        private val onSaveAddress: suspend (String) -> Unit = {}
    ) : NSDDiscoveryViewModel(
        app = app,
        ioDispatcher = ioDispatcher,
        nsdExecutor = nsdExecutor,
        sdkIntProvider = { sdkInt },
        extensionVersionProvider = { extensionVersion }
    ) {
        override var DISCOVERY_TIMEOUT: Long = 5_000L

        override suspend fun saveLastServiceAddress(serviceAddress: String) {
            onSaveAddress(serviceAddress)
        }

        override fun createDiscoveryRequest(): DiscoveryRequest = discoveryRequestMock
    }

    private fun createMockApp(nsdManager: NsdManager): Application {
        val app = mock<Application>()
        whenever(app.getSystemService(Context.NSD_SERVICE)).thenReturn(nsdManager)
        return app
    }

    @Suppress("DEPRECATION")
    private fun createLegacyServiceInfo(
        serviceType: String = BaseDiscoveryViewModel.SERVICE_TYPE,
        hostName: String?,
        port: Int = 50000,
        attributes: Map<String, ByteArray> = emptyMap()
    ): NsdServiceInfo {
        val info = mock<NsdServiceInfo>()
        whenever(info.serviceType).thenReturn(serviceType)
        whenever(info.attributes).thenReturn(attributes)
        whenever(info.port).thenReturn(port)
        if (hostName != null) {
            val inet = mock<InetAddress>()
            whenever(inet.hostName).thenReturn(hostName)
            whenever(info.host).thenReturn(inet)
            whenever(info.hostAddresses).thenReturn(listOf(inet))
        } else {
            whenever(info.host).thenReturn(null)
            whenever(info.hostAddresses).thenReturn(emptyList())
        }
        return info
    }

    @Test
    fun stopDiscovery_beforeIoStarts_preventsRegistrationAndTimer() = runTest(mainDispatcherRule.dispatcher) {
        val ioDispatcher = StandardTestDispatcher(testScheduler)
        val nsdManager = mock<NsdManager>()
        val executor = mock<ExecutorService>()
        val vm = TestNSDDiscoveryViewModel(
            app = createMockApp(nsdManager),
            ioDispatcher = ioDispatcher,
            nsdExecutor = executor,
            sdkInt = Build.VERSION_CODES.TIRAMISU
        )

        vm.initializeDiscovery()
        vm.stopDiscovery()
        advanceUntilIdle()

        verify(nsdManager, never()).discoverServices(
            any<String>(),
            any<Int>(),
            any<NsdManager.DiscoveryListener>()
        )
        assertEquals(DiscoveryState.NOT_FOUND, vm.remoteServiceState.value.discoveryState)
        assertNull(vm.remoteServiceState.value.serviceInfo)
    }

    @Test
    fun immediateResolutionDuringDiscoverServices_cancelsDiscoveryTimer() = runTest(mainDispatcherRule.dispatcher) {
        val ioDispatcher = StandardTestDispatcher(testScheduler)
        val nsdManager = mock<NsdManager>()
        val executor = mock<ExecutorService>()
        val saved = mutableListOf<String>()
        val resolvedInfo = createLegacyServiceInfo(hostName = "192.168.1.42", port = 50000)

        lateinit var vm: TestNSDDiscoveryViewModel
        doAnswer {
            vm.onServiceResolved(resolvedInfo)
            null
        }.whenever(nsdManager).discoverServices(
            any<String>(),
            any<Int>(),
            any<NsdManager.DiscoveryListener>()
        )

        vm = TestNSDDiscoveryViewModel(
            app = createMockApp(nsdManager),
            ioDispatcher = ioDispatcher,
            nsdExecutor = executor,
            sdkInt = Build.VERSION_CODES.TIRAMISU,
            onSaveAddress = { saved.add(it) }
        )

        vm.initializeDiscovery()
        advanceTimeBy(10_000L)
        advanceUntilIdle()

        assertEquals(listOf("http://192.168.1.42:50000"), saved)
        assertEquals(DiscoveryState.DISCOVERED, vm.remoteServiceState.value.discoveryState)
        assertEquals("http://192.168.1.42:50000", vm.remoteServiceState.value.serviceInfo)
    }

    @Test
    fun discoverServicesException_cleansUpActiveFlagAndResetsState() = runTest(mainDispatcherRule.dispatcher) {
        val ioDispatcher = StandardTestDispatcher(testScheduler)
        val nsdManager = mock<NsdManager>()
        val executor = mock<ExecutorService>()
        doThrow(IllegalStateException("nsd failure"))
            .whenever(nsdManager)
            .discoverServices(
                any<String>(),
                any<Int>(),
                any<NsdManager.DiscoveryListener>()
            )

        val vm = TestNSDDiscoveryViewModel(
            app = createMockApp(nsdManager),
            ioDispatcher = ioDispatcher,
            nsdExecutor = executor,
            sdkInt = Build.VERSION_CODES.TIRAMISU
        )

        vm.initializeDiscovery()
        advanceUntilIdle()

        assertEquals(DiscoveryState.NOT_FOUND, vm.remoteServiceState.value.discoveryState)

        // Flag should be cleared so late legacy callbacks are ignored
        vm.onServiceResolved(createLegacyServiceInfo(hostName = "192.168.1.42"))
        advanceUntilIdle()

        assertEquals(DiscoveryState.NOT_FOUND, vm.remoteServiceState.value.discoveryState)
    }

    @Test
    fun onServiceResolved_withMissingHost_doesNotStopDiscoveryOrTimer() = runTest(mainDispatcherRule.dispatcher) {
        val ioDispatcher = StandardTestDispatcher(testScheduler)
        val nsdManager = mock<NsdManager>()
        val executor = mock<ExecutorService>()
        val vm = TestNSDDiscoveryViewModel(
            app = createMockApp(nsdManager),
            ioDispatcher = ioDispatcher,
            nsdExecutor = executor,
            sdkInt = Build.VERSION_CODES.TIRAMISU
        )

        vm.initializeDiscovery()
        runCurrent()

        // Null host should be ignored without stopping discovery or timer
        vm.onServiceResolved(createLegacyServiceInfo(hostName = null))
        runCurrent()

        // Only the initial cleanup call inside initializeDiscovery should have occurred
        verify(nsdManager, times(1)).stopServiceDiscovery(vm)
        assertEquals(DiscoveryState.SEARCHING, vm.remoteServiceState.value.discoveryState)

        // Subsequent valid resolution still succeeds
        vm.onServiceResolved(createLegacyServiceInfo(hostName = "192.168.1.99", port = 50001))
        advanceUntilIdle()

        verify(nsdManager, times(2)).stopServiceDiscovery(vm)
        assertEquals(DiscoveryState.DISCOVERED, vm.remoteServiceState.value.discoveryState)
        assertEquals("http://192.168.1.99:50001", vm.remoteServiceState.value.serviceInfo)
    }

    @Test
    fun onServiceResolved_ignoredWhenDiscoveryInactive() = runTest(mainDispatcherRule.dispatcher) {
        val ioDispatcher = StandardTestDispatcher(testScheduler)
        val nsdManager = mock<NsdManager>()
        val executor = mock<ExecutorService>()
        val vm = TestNSDDiscoveryViewModel(
            app = createMockApp(nsdManager),
            ioDispatcher = ioDispatcher,
            nsdExecutor = executor,
            sdkInt = Build.VERSION_CODES.TIRAMISU
        )

        vm.initializeDiscovery()
        runCurrent()
        vm.stopDiscovery()
        runCurrent()

        vm.onServiceResolved(createLegacyServiceInfo(hostName = "192.168.1.42"))
        advanceUntilIdle()

        assertEquals(DiscoveryState.NOT_FOUND, vm.remoteServiceState.value.discoveryState)
    }

    @Test
    fun onResolveFailed_stopsDiscoveryAndTimerAndResetsState() = runTest(mainDispatcherRule.dispatcher) {
        val ioDispatcher = StandardTestDispatcher(testScheduler)
        val nsdManager = mock<NsdManager>()
        val executor = mock<ExecutorService>()
        val vm = TestNSDDiscoveryViewModel(
            app = createMockApp(nsdManager),
            ioDispatcher = ioDispatcher,
            nsdExecutor = executor,
            sdkInt = Build.VERSION_CODES.TIRAMISU
        )

        vm.initializeDiscovery()
        runCurrent()

        vm.onResolveFailed(createLegacyServiceInfo(hostName = "192.168.1.42"), NsdManager.FAILURE_INTERNAL_ERROR)
        runCurrent()

        verify(nsdManager, times(2)).stopServiceDiscovery(vm)
        assertEquals(DiscoveryState.NOT_FOUND, vm.remoteServiceState.value.discoveryState)
    }

    @Test
    fun serviceInfoCallback_gatesStaleCallbacks_unregistersOnSuccess_andAwaitsSave() =
        runTest(mainDispatcherRule.dispatcher) {
            val ioDispatcher = StandardTestDispatcher(testScheduler)
            val nsdManager = mock<NsdManager>()
            val executor = mock<ExecutorService>()
            val saveGate = CompletableDeferred<Unit>()
            val saved = mutableListOf<String>()

            val vm = TestNSDDiscoveryViewModel(
                app = createMockApp(nsdManager),
                ioDispatcher = ioDispatcher,
                nsdExecutor = executor,
                sdkInt = Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
                extensionVersion = 0,
                onSaveAddress = { address ->
                    saveGate.await()
                    saved.add(address)
                }
            )

            vm.initializeDiscovery()
            runCurrent()

            val firstService = createLegacyServiceInfo(hostName = "192.168.1.10", port = 50000)
            val secondService = createLegacyServiceInfo(hostName = "192.168.1.20", port = 50000)

            vm.onServiceFound(firstService)
            vm.onServiceFound(secondService)

            val callbackCaptor = argumentCaptor<NsdManager.ServiceInfoCallback>()
            val executorCaptor = argumentCaptor<Executor>()
            verify(nsdManager, times(2)).registerServiceInfoCallback(
                any<NsdServiceInfo>(),
                executorCaptor.capture(),
                callbackCaptor.capture()
            )

            // Same executor instance is reused across calls
            assertTrue(executorCaptor.firstValue === executor)
            assertTrue(executorCaptor.secondValue === executor)

            val staleCallback = callbackCaptor.firstValue
            val activeCallback = callbackCaptor.secondValue

            // First callback was unregistered when second service was found
            verify(nsdManager).unregisterServiceInfoCallback(staleCallback)

            // Stale callback events must be ignored
            staleCallback.onServiceUpdated(firstService)
            staleCallback.onServiceLost()
            staleCallback.onServiceInfoCallbackRegistrationFailed(NsdManager.FAILURE_INTERNAL_ERROR)
            staleCallback.onServiceInfoCallbackUnregistered()
            runCurrent()

            assertEquals(DiscoveryState.SEARCHING, vm.remoteServiceState.value.discoveryState)

            // Active callback with blank host must not unregister or stop timer
            activeCallback.onServiceUpdated(createLegacyServiceInfo(hostName = "   "))
            runCurrent()
            verify(nsdManager, never()).unregisterServiceInfoCallback(activeCallback)
            assertEquals(DiscoveryState.SEARCHING, vm.remoteServiceState.value.discoveryState)

            // Valid update unregisters activeCallback and awaits save before emitting DISCOVERED
            activeCallback.onServiceUpdated(secondService)
            runCurrent()

            verify(nsdManager).unregisterServiceInfoCallback(activeCallback)
            assertEquals(DiscoveryState.SEARCHING, vm.remoteServiceState.value.discoveryState)

            // Subsequent async unregister callback must not reset state
            activeCallback.onServiceInfoCallbackUnregistered()
            runCurrent()

            saveGate.complete(Unit)
            advanceUntilIdle()

            assertEquals(listOf("http://192.168.1.20:50000"), saved)
            assertEquals(DiscoveryState.DISCOVERED, vm.remoteServiceState.value.discoveryState)
            assertEquals("http://192.168.1.20:50000", vm.remoteServiceState.value.serviceInfo)
        }

    @Test
    fun api34Extension22_usesDiscoveryRequestAndCleansUpOnException() = runTest(mainDispatcherRule.dispatcher) {
        val ioDispatcher = StandardTestDispatcher(testScheduler)
        val nsdManager = mock<NsdManager>()
        val executor = mock<ExecutorService>()
        val discoveryRequest = mock<DiscoveryRequest>()

        doThrow(RuntimeException("picker failed"))
            .whenever(nsdManager)
            .registerServiceInfoCallback(eq(discoveryRequest), eq(executor), any())

        val vm = TestNSDDiscoveryViewModel(
            app = createMockApp(nsdManager),
            ioDispatcher = ioDispatcher,
            nsdExecutor = executor,
            sdkInt = Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
            extensionVersion = 22,
            discoveryRequestMock = discoveryRequest
        )

        vm.initializeDiscovery()
        advanceUntilIdle()

        verify(nsdManager).registerServiceInfoCallback(eq(discoveryRequest), eq(executor), any())
        verify(nsdManager).unregisterServiceInfoCallback(any())
        assertEquals(DiscoveryState.NOT_FOUND, vm.remoteServiceState.value.discoveryState)
    }

    @Test
    fun onCleared_shutsDownReusedExecutor() = runTest(mainDispatcherRule.dispatcher) {
        val ioDispatcher = StandardTestDispatcher(testScheduler)
        val nsdManager = mock<NsdManager>()
        val executor = mock<ExecutorService>()
        val vm = TestNSDDiscoveryViewModel(
            app = createMockApp(nsdManager),
            ioDispatcher = ioDispatcher,
            nsdExecutor = executor,
            sdkInt = Build.VERSION_CODES.TIRAMISU
        )

        val store = ViewModelStore()
        val provider = ViewModelProvider(
            store,
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return vm as T
                }
            }
        )
        provider[TestNSDDiscoveryViewModel::class.java]
        store.clear()

        verify(executor).shutdown()
    }
}
