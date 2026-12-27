package com.thewizrd.mediacontroller.remote.viewmodels

import com.thewizrd.mediacontroller.remote.services.AMRemoteService
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import retrofit2.Call
import retrofit2.Callback
import retrofit2.Response
import java.io.EOFException
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class AMRemoteViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private fun <T> immediateSuccessCall(value: T): Call<T> {
        val call = mock<Call<T>>()
        whenever(call.enqueue(org.mockito.kotlin.any())).thenAnswer { invocation ->
            val callback = invocation.getArgument<Callback<T>>(0)
            callback.onResponse(call, Response.success(value))
        }
        return call
    }

    private fun <T> immediateFailureCall(error: Throwable): Call<T> {
        val call = mock<Call<T>>()
        whenever(call.enqueue(org.mockito.kotlin.any())).thenAnswer { invocation ->
            val callback = invocation.getArgument<Callback<T>>(0)
            callback.onFailure(call, error)
        }
        return call
    }

    @Test
    fun sseStreamEof_emitsEofExceptionToConnectionErrors() = runTest(mainDispatcherRule.dispatcher) {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val remoteService = mock<AMRemoteService>()
        val eventService = mock<AMRemoteService>()
        val pingService = mock<AMRemoteService>()

        // Empty body immediately hits EOF (readLine() == null)
        val emptyBody = "".toResponseBody("text/event-stream".toMediaType())
        val sseCall = immediateSuccessCall(emptyBody)
        val pingCall = immediateSuccessCall(Unit)
        whenever(eventService.subscribeToEvents()).thenReturn(sseCall)
        whenever(pingService.ping()).thenReturn(pingCall)

        val vm = AMRemoteViewModel(
            amRemoteService = remoteService,
            eventServiceFactory = { eventService },
            pingService = pingService,
            ioDispatcher = dispatcher,
            defaultDispatcher = dispatcher,
            heartbeatIntervalMs = 60_000L,
            heartbeatRetryDelayMs = 5_000L
        )

        vm.startPolling()
        runCurrent()

        // Even a collector attached after the error occurred receives it (replay = 1)
        val emitted = vm.connectionErrors.first()
        assertTrue("Expected EOFException, got $emitted", emitted is EOFException)

        vm.stopPolling()
    }

    @Test
    fun heartbeatConsecutivePingFailures_emitsIoExceptionToConnectionErrors() =
        runTest(mainDispatcherRule.dispatcher) {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val remoteService = mock<AMRemoteService>()
            val eventService = mock<AMRemoteService>()
            val pingService = mock<AMRemoteService>()

            // Keep SSE subscription suspended (simulating a silent half-open TCP socket)
            val hangingCall = mock<Call<ResponseBody>>()
            val failedPingCall = immediateFailureCall<Unit>(IOException("host unreachable"))
            whenever(eventService.subscribeToEvents()).thenReturn(hangingCall)
            whenever(pingService.ping()).thenReturn(failedPingCall)

            val vm = AMRemoteViewModel(
                amRemoteService = remoteService,
                eventServiceFactory = { eventService },
                pingService = pingService,
                ioDispatcher = dispatcher,
                defaultDispatcher = dispatcher,
                heartbeatIntervalMs = 1_000L,
                heartbeatRetryDelayMs = 500L
            )

            val receivedErrors = mutableListOf<Throwable>()
            val collectorJob = launch {
                vm.connectionErrors.collect { receivedErrors.add(it) }
            }

            vm.startPolling()

            // First failure at 1000ms should not disconnect yet
            advanceTimeBy(1_100L)
            assertTrue(receivedErrors.isEmpty())

            // Second consecutive failure after 500ms retry delay should emit connection error
            advanceTimeBy(600L)
            assertTrue(
                "Expected IOException after consecutive ping failures, got $receivedErrors",
                receivedErrors.firstOrNull() is IOException
            )

            collectorJob.cancel()
            vm.stopPolling()
        }
}
