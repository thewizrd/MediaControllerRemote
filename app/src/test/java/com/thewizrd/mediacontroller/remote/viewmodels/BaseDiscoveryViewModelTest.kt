package com.thewizrd.mediacontroller.remote.viewmodels

import android.app.Application
import android.net.Uri
import com.thewizrd.mediacontroller.remote.utils.ErrorMessage
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

@OptIn(ExperimentalCoroutinesApi::class)
class BaseDiscoveryViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private class TestDiscoveryViewModel(
        app: Application,
        private val savedAddressProvider: suspend () -> String? = { null },
        private val availabilityCheck: suspend (String) -> Boolean = { false },
        private val onSaveAddress: suspend (String) -> Unit = {},
        private val onInitializeDiscovery: () -> Unit = {}
    ) : BaseDiscoveryViewModel(app) {
        var initializeDiscoveryCount = 0
            private set
        var stopDiscoveryCount = 0
            private set

        override var DISCOVERY_TIMEOUT: Long = 5_000L

        override suspend fun getLastServiceAddress(): String? = savedAddressProvider()

        override suspend fun checkServerAvailability(serviceAddress: String): Boolean {
            return availabilityCheck(serviceAddress)
        }

        override suspend fun saveLastServiceAddress(serviceAddress: String) {
            onSaveAddress(serviceAddress)
        }

        override fun initializeDiscovery() {
            initializeDiscoveryCount++
            onInitializeDiscovery()
        }

        override fun stopDiscovery() {
            stopDiscoveryCount++
            super.stopDiscovery()
        }

        fun triggerStartTimer() = startDiscoveryTimer()

        fun triggerStopTimer() = stopDiscoveryTimer()
    }

    private fun mockUri(host: String, port: Int): Uri {
        val uri = mock<Uri>()
        whenever(uri.host).thenReturn(host)
        whenever(uri.port).thenReturn(port)
        return uri
    }

    @Test
    fun init_usesSavedAddressWhenAvailable() = runTest(mainDispatcherRule.dispatcher) {
        val vm = TestDiscoveryViewModel(
            app = mock(),
            savedAddressProvider = { "http://192.168.1.5:50000" },
            availabilityCheck = { it == "http://192.168.1.5:50000" }
        )

        vm.init()
        advanceUntilIdle()

        assertEquals(DiscoveryState.DISCOVERED, vm.remoteServiceState.value.discoveryState)
        assertEquals("http://192.168.1.5:50000", vm.remoteServiceState.value.serviceInfo)
        assertEquals(0, vm.initializeDiscoveryCount)
    }

    @Test
    fun init_fallsBackToDiscoveryWhenSavedAddressUnavailable() = runTest(mainDispatcherRule.dispatcher) {
        val vm = TestDiscoveryViewModel(
            app = mock(),
            savedAddressProvider = { "http://192.168.1.5:50000" },
            availabilityCheck = { false }
        )

        vm.init()
        advanceUntilIdle()

        assertEquals(1, vm.initializeDiscoveryCount)
        assertEquals(DiscoveryState.SEARCHING, vm.remoteServiceState.value.discoveryState)
    }

    @Test
    fun init_cancelledByStopDiscoveryDuringCheck_doesNotDiscover() = runTest(mainDispatcherRule.dispatcher) {
        val availabilityGate = CompletableDeferred<Boolean>()
        val vm = TestDiscoveryViewModel(
            app = mock(),
            savedAddressProvider = { "http://192.168.1.5:50000" },
            availabilityCheck = { availabilityGate.await() }
        )

        vm.init()
        runCurrent()
        assertEquals(DiscoveryState.SEARCHING, vm.remoteServiceState.value.discoveryState)

        vm.stopDiscovery()
        availabilityGate.complete(true)
        advanceUntilIdle()

        assertEquals(DiscoveryState.NOT_FOUND, vm.remoteServiceState.value.discoveryState)
        assertNull(vm.remoteServiceState.value.serviceInfo)
        assertEquals(0, vm.initializeDiscoveryCount)
    }

    @Test
    fun requestConnect_awaitsSaveBeforeEmittingDiscovered() = runTest(mainDispatcherRule.dispatcher) {
        val saveGate = CompletableDeferred<Unit>()
        val savedAddresses = mutableListOf<String>()
        val vm = TestDiscoveryViewModel(
            app = mock(),
            availabilityCheck = { true },
            onSaveAddress = { address ->
                saveGate.await()
                savedAddresses.add(address)
            }
        )

        vm.requestConnect(mockUri("10.0.0.2", 50000))
        runCurrent()

        assertEquals(DiscoveryState.SEARCHING, vm.remoteServiceState.value.discoveryState)
        assertTrue(savedAddresses.isEmpty())

        saveGate.complete(Unit)
        advanceUntilIdle()

        assertEquals(listOf("http://10.0.0.2:50000"), savedAddresses)
        assertEquals(DiscoveryState.DISCOVERED, vm.remoteServiceState.value.discoveryState)
        assertEquals("http://10.0.0.2:50000", vm.remoteServiceState.value.serviceInfo)
    }

    @Test
    fun requestConnect_cancelledDuringSave_doesNotEmitDiscovered() = runTest(mainDispatcherRule.dispatcher) {
        val saveGate = CompletableDeferred<Unit>()
        val vm = TestDiscoveryViewModel(
            app = mock(),
            availabilityCheck = { true },
            onSaveAddress = { saveGate.await() }
        )

        vm.requestConnect(mockUri("10.0.0.2", 50000))
        runCurrent()

        vm.stopDiscovery()
        saveGate.complete(Unit)
        advanceUntilIdle()

        assertEquals(DiscoveryState.NOT_FOUND, vm.remoteServiceState.value.discoveryState)
        assertNull(vm.remoteServiceState.value.serviceInfo)
    }

    @Test
    fun requestConnect_whenUnavailable_emitsErrorAndResetsState() = runTest(mainDispatcherRule.dispatcher) {
        val vm = TestDiscoveryViewModel(
            app = mock(),
            availabilityCheck = { false }
        )

        val errorDeferred = async { vm.errorMessagesFlow.first() }
        runCurrent()

        vm.requestConnect(mockUri("10.0.0.2", 50000))
        advanceUntilIdle()

        val error = errorDeferred.await()
        assertTrue(error is ErrorMessage.String)
        assertEquals(DiscoveryState.NOT_FOUND, vm.remoteServiceState.value.discoveryState)
    }

    @Test
    fun discoveryTimer_timesOutAndStopsDiscoveryUnlessCancelled() = runTest(mainDispatcherRule.dispatcher) {
        val vm = TestDiscoveryViewModel(app = mock())

        vm.triggerStartTimer()
        advanceTimeBy(4_999L)
        runCurrent()
        assertEquals(0, vm.stopDiscoveryCount)

        advanceTimeBy(1L)
        runCurrent()
        assertEquals(1, vm.stopDiscoveryCount)
        assertEquals(DiscoveryState.NOT_FOUND, vm.remoteServiceState.value.discoveryState)

        vm.triggerStartTimer()
        vm.triggerStopTimer()
        advanceTimeBy(10_000L)
        runCurrent()
        assertEquals(1, vm.stopDiscoveryCount)
    }
}
