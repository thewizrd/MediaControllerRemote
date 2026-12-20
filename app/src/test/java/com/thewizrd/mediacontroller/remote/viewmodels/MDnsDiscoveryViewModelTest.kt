package com.thewizrd.mediacontroller.remote.viewmodels

import android.app.Application
import com.github.druk.rx2dnssd.BonjourService
import com.github.druk.rx2dnssd.Rx2Dnssd
import io.reactivex.FlowableTransformer
import io.reactivex.processors.PublishProcessor
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import java.net.InetAddress

@OptIn(ExperimentalCoroutinesApi::class)
class MDnsDiscoveryViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private class TestMDnsDiscoveryViewModel(
        app: Application,
        dnssd: Rx2Dnssd,
        ioDispatcher: CoroutineDispatcher,
        private val availabilityCheck: suspend (String) -> Boolean = { true },
        private val onSaveAddress: suspend (String) -> Unit = {}
    ) : MDnsDiscoveryViewModel(app, dnssd, ioDispatcher) {
        override suspend fun checkServerAvailability(serviceAddress: String): Boolean {
            return availabilityCheck(serviceAddress)
        }

        override suspend fun saveLastServiceAddress(serviceAddress: String) {
            onSaveAddress(serviceAddress)
        }
    }

    private fun createMockDnssd(processor: PublishProcessor<BonjourService>): Rx2Dnssd {
        val dnssd = mock<Rx2Dnssd>()
        val passthrough = FlowableTransformer<BonjourService, BonjourService> { it }
        whenever(dnssd.browse(any(), any())).thenReturn(processor)
        whenever(dnssd.resolve()).thenReturn(passthrough)
        whenever(dnssd.queryIPRecords()).thenReturn(passthrough)
        return dnssd
    }

    private fun createBonjourService(
        hostAddress: String,
        port: Int = 50000,
        isLost: Boolean = false
    ): BonjourService {
        val service = mock<BonjourService>()
        val inet = mock<InetAddress>()
        whenever(inet.hostAddress).thenReturn(hostAddress)
        whenever(service.inetAddresses).thenReturn(listOf(inet))
        whenever(service.port).thenReturn(port)
        whenever(service.isLost).thenReturn(isLost)
        return service
    }

    @Test
    fun serviceResolved_awaitsAvailabilityAndSaveBeforeDiscovered() = runTest(mainDispatcherRule.dispatcher) {
        val ioDispatcher = StandardTestDispatcher(testScheduler)
        val processor = PublishProcessor.create<BonjourService>()
        val saveGate = CompletableDeferred<Unit>()
        val saved = mutableListOf<String>()

        val vm = TestMDnsDiscoveryViewModel(
            app = mock(),
            dnssd = createMockDnssd(processor),
            ioDispatcher = ioDispatcher,
            availabilityCheck = { it == "http://192.168.1.50:50000" },
            onSaveAddress = {
                saveGate.await()
                saved.add(it)
            }
        )

        vm.initializeDiscovery()
        runCurrent()

        processor.onNext(createBonjourService("192.168.1.50", 50000))
        runCurrent()

        assertEquals(DiscoveryState.SEARCHING, vm.remoteServiceState.value.discoveryState)

        saveGate.complete(Unit)
        advanceUntilIdle()

        assertEquals(listOf("http://192.168.1.50:50000"), saved)
        assertEquals(DiscoveryState.DISCOVERED, vm.remoteServiceState.value.discoveryState)
        assertEquals("http://192.168.1.50:50000", vm.remoteServiceState.value.serviceInfo)
    }

    @Test
    fun stopDiscovery_cancelsInFlightResolveJob() = runTest(mainDispatcherRule.dispatcher) {
        val ioDispatcher = StandardTestDispatcher(testScheduler)
        val processor = PublishProcessor.create<BonjourService>()
        val availabilityGate = CompletableDeferred<Boolean>()

        val vm = TestMDnsDiscoveryViewModel(
            app = mock(),
            dnssd = createMockDnssd(processor),
            ioDispatcher = ioDispatcher,
            availabilityCheck = { availabilityGate.await() }
        )

        vm.initializeDiscovery()
        runCurrent()

        processor.onNext(createBonjourService("192.168.1.50", 50000))
        runCurrent()

        vm.stopDiscovery()
        availabilityGate.complete(true)
        advanceUntilIdle()

        assertEquals(DiscoveryState.NOT_FOUND, vm.remoteServiceState.value.discoveryState)
        assertNull(vm.remoteServiceState.value.serviceInfo)
    }

    @Test
    fun newerServiceResolved_cancelsPreviousInFlightResolveJob() = runTest(mainDispatcherRule.dispatcher) {
        val ioDispatcher = StandardTestDispatcher(testScheduler)
        val processor = PublishProcessor.create<BonjourService>()
        val firstGate = CompletableDeferred<Boolean>()
        val secondGate = CompletableDeferred<Boolean>()

        val vm = TestMDnsDiscoveryViewModel(
            app = mock(),
            dnssd = createMockDnssd(processor),
            ioDispatcher = ioDispatcher,
            availabilityCheck = { address ->
                if (address.contains("192.168.1.10")) {
                    firstGate.await()
                } else {
                    secondGate.await()
                }
            }
        )

        vm.initializeDiscovery()
        runCurrent()

        processor.onNext(createBonjourService("192.168.1.10", 50000))
        runCurrent()

        processor.onNext(createBonjourService("192.168.1.20", 50000))
        runCurrent()

        secondGate.complete(true)
        firstGate.complete(true)
        advanceUntilIdle()

        assertEquals(DiscoveryState.DISCOVERED, vm.remoteServiceState.value.discoveryState)
        assertEquals("http://192.168.1.20:50000", vm.remoteServiceState.value.serviceInfo)
    }

    @Test
    fun serviceResolved_whenUnavailable_resetsStateToNotFound() = runTest(mainDispatcherRule.dispatcher) {
        val ioDispatcher = StandardTestDispatcher(testScheduler)
        val processor = PublishProcessor.create<BonjourService>()

        val vm = TestMDnsDiscoveryViewModel(
            app = mock(),
            dnssd = createMockDnssd(processor),
            ioDispatcher = ioDispatcher,
            availabilityCheck = { false }
        )

        vm.initializeDiscovery()
        runCurrent()

        processor.onNext(createBonjourService("192.168.1.50", 50000))
        advanceUntilIdle()

        assertEquals(DiscoveryState.NOT_FOUND, vm.remoteServiceState.value.discoveryState)
    }
}
