package com.thewizrd.mediacontroller.remote.viewmodels

import android.os.Bundle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import com.thewizrd.mediacontroller.remote.model.MediaPlaybackAutoRepeatMode
import com.thewizrd.mediacontroller.remote.model.PlayPauseStopButtonState
import com.thewizrd.mediacontroller.remote.model.SessionInfo
import com.thewizrd.mediacontroller.remote.model.VolumeState
import com.thewizrd.mediacontroller.remote.services.background.AMControllerService
import com.thewizrd.mediacontroller.remote.viewmodels.MediaControllerViewModel.ControllerState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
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
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@OptIn(ExperimentalCoroutinesApi::class)
class MediaControllerViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private fun createMockController(
        isLoading: Boolean = false,
        mediaItemCount: Int = 1,
        mediaMetadata: MediaMetadata = MediaMetadata.Builder()
            .setTitle("Test Track")
            .setArtist("Test Artist")
            .setAlbumTitle("Test Album")
            .build(),
        durationMs: Long = 180_000L,
        contentPositionMs: Long = 45_000L,
        isPlaying: Boolean = true,
        shuffleModeEnabled: Boolean = true,
        repeatMode: Int = Player.REPEAT_MODE_ALL,
        isLive: Boolean = false,
        skipBackAvailable: Boolean = true,
        skipForwardAvailable: Boolean = true,
        seekAvailable: Boolean = true,
        deviceVolumeAvailable: Boolean = true,
        deviceVolume: Int = 65,
        isDeviceMuted: Boolean = false
    ): MediaController {
        val controller = mock<MediaController>()
        whenever(controller.isLoading).thenReturn(isLoading)
        whenever(controller.mediaItemCount).thenReturn(mediaItemCount)
        whenever(controller.mediaMetadata).thenReturn(mediaMetadata)
        whenever(controller.duration).thenReturn(durationMs)
        whenever(controller.contentPosition).thenReturn(contentPositionMs)
        whenever(controller.isPlaying).thenReturn(isPlaying)
        whenever(controller.shuffleModeEnabled).thenReturn(shuffleModeEnabled)
        whenever(controller.repeatMode).thenReturn(repeatMode)
        whenever(controller.isCurrentMediaItemLive).thenReturn(isLive)
        whenever(controller.isCommandAvailable(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM))
            .thenReturn(skipBackAvailable)
        whenever(controller.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM))
            .thenReturn(skipForwardAvailable)
        whenever(controller.isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM))
            .thenReturn(seekAvailable)
        whenever(controller.isCommandAvailable(Player.COMMAND_GET_DEVICE_VOLUME))
            .thenReturn(deviceVolumeAvailable)
        whenever(controller.deviceVolume).thenReturn(deviceVolume)
        whenever(controller.isDeviceMuted).thenReturn(isDeviceMuted)
        return controller
    }

    @Test
    fun initController_onConnectionFailure_transitionsToDisconnected() = runTest(mainDispatcherRule.dispatcher) {
        val vm = MediaControllerViewModel(
            ctx = mock(),
            controllerFactory = { throw IllegalStateException("connection refused") },
            autoInit = false
        )

        val collectorJob = launch { vm.controllerState.collect {} }
        runCurrent()
        assertEquals(ControllerState.LOADING, vm.controllerState.value)

        vm.initController()
        advanceUntilIdle()

        assertEquals(ControllerState.DISCONNECTED, vm.controllerState.value)
        collectorJob.cancel()
    }

    @Test
    fun initController_onCancellation_doesNotSwallowCancellationIntoDisconnected() =
        runTest(mainDispatcherRule.dispatcher) {
            val connectGate = CompletableDeferred<MediaController>()
            val vm = MediaControllerViewModel(
                ctx = mock(),
                controllerFactory = { connectGate.await() },
                autoInit = false
            )

            val store = ViewModelStore()
            val provider = ViewModelProvider(
                store,
                object : ViewModelProvider.Factory {
                    @Suppress("UNCHECKED_CAST")
                    override fun <T : ViewModel> create(modelClass: Class<T>): T = vm as T
                }
            )
            provider[MediaControllerViewModel::class.java]

            val collectorJob = launch { vm.controllerState.collect {} }
            vm.initController()
            runCurrent()
            assertEquals(ControllerState.LOADING, vm.controllerState.value)

            // Clearing ViewModelStore cancels viewModelScope while controllerFactory is suspended
            store.clear()
            advanceUntilIdle()

            assertEquals(ControllerState.LOADING, vm.controllerState.value)
            collectorJob.cancel()
        }

    @Test
    fun initController_whenLoadingThenReady_transitionsFromLoadingToConnected() =
        runTest(mainDispatcherRule.dispatcher) {
            val controller = createMockController(isLoading = true)
            var capturedSessionListener: MediaController.Listener? = null

            val vm = MediaControllerViewModel(
                ctx = mock(),
                controllerFactory = { listener ->
                    capturedSessionListener = listener
                    controller
                },
                autoInit = false
            )

            val controllerStateJob = launch { vm.controllerState.collect {} }
            val playerStateJob = launch { vm.playerState.collect {} }

            vm.initController()
            advanceUntilIdle()

            // Still loading because controller.isLoading == true
            assertEquals(ControllerState.LOADING, vm.controllerState.value)

            val playerListenerCaptor = argumentCaptor<Player.Listener>()
            verify(controller).addListener(playerListenerCaptor.capture())

            // Simulate loading finished
            whenever(controller.isLoading).thenReturn(false)
            val events = mock<Player.Events>()
            whenever(
                events.containsAny(
                    Player.EVENT_IS_LOADING_CHANGED,
                    Player.EVENT_METADATA,
                    Player.EVENT_MEDIA_METADATA_CHANGED,
                    Player.EVENT_PLAYLIST_METADATA_CHANGED
                )
            ).thenReturn(true)
            playerListenerCaptor.firstValue.onEvents(controller, events)
            advanceUntilIdle()

            assertEquals(ControllerState.CONNECTED, vm.controllerState.value)
            assertEquals("Test Track", vm.playerState.value.trackData?.name)
            assertEquals("Test Artist", vm.playerState.value.trackData?.artist)
            assertEquals("Test Album", vm.playerState.value.trackData?.album)
            assertEquals(180, vm.playerState.value.trackData?.duration)
            assertEquals(45, vm.playerState.value.trackData?.progress)
            assertTrue(vm.playerState.value.isPlaying)
            assertEquals(PlayPauseStopButtonState.PAUSE, vm.playerState.value.playPauseStopButtonState)
            assertEquals(MediaPlaybackAutoRepeatMode.LIST, vm.playerState.value.repeatMode)
            assertEquals(VolumeState(0.65f, false), vm.playerState.value.volumeState)

            // Simulate disconnect
            capturedSessionListener?.onDisconnected(controller)
            advanceUntilIdle()
            assertEquals(ControllerState.DISCONNECTED, vm.controllerState.value)

            controllerStateJob.cancel()
            playerStateJob.cancel()
        }

    @Test
    fun updatePlayerState_withZeroMediaItems_stillPopulatesNonTrackState() =
        runTest(mainDispatcherRule.dispatcher) {
            val controller = createMockController(
                isLoading = false,
                mediaItemCount = 0,
                isPlaying = false,
                shuffleModeEnabled = true,
                repeatMode = Player.REPEAT_MODE_ONE,
                isLive = true,
                skipBackAvailable = true,
                skipForwardAvailable = false,
                seekAvailable = false,
                deviceVolume = 40,
                isDeviceMuted = true
            )

            val vm = MediaControllerViewModel(
                ctx = mock(),
                controllerFactory = { controller },
                autoInit = false
            )

            val controllerStateJob = launch { vm.controllerState.collect {} }
            val playerStateJob = launch { vm.playerState.collect {} }

            vm.initController()
            advanceUntilIdle()

            assertEquals(ControllerState.CONNECTED, vm.controllerState.value)
            val state = vm.playerState.value
            assertNull(state.trackData)
            assertNull(state.artwork)
            assertEquals(false, state.isPlaying)
            assertEquals(PlayPauseStopButtonState.PLAY, state.playPauseStopButtonState)
            assertEquals(true, state.shuffleEnabled)
            assertEquals(MediaPlaybackAutoRepeatMode.TRACK, state.repeatMode)
            assertEquals(true, state.isRadio)
            assertEquals(true, state.skipBackEnabled)
            assertEquals(false, state.skipForwardEnabled)
            assertEquals(false, state.seekEnabled)
            assertEquals(VolumeState(0.40f, true), state.volumeState)

            controllerStateJob.cancel()
            playerStateJob.cancel()
        }

    @Test
    fun updatePlayerState_withEmptyMetadata_stillPopulatesNonTrackState() =
        runTest(mainDispatcherRule.dispatcher) {
            val controller = createMockController(
                isLoading = false,
                mediaItemCount = 1,
                mediaMetadata = MediaMetadata.EMPTY,
                isPlaying = true,
                shuffleModeEnabled = true,
                repeatMode = Player.REPEAT_MODE_ALL,
                deviceVolume = 80,
                isDeviceMuted = false
            )

            val vm = MediaControllerViewModel(
                ctx = mock(),
                controllerFactory = { controller },
                autoInit = false
            )

            val controllerStateJob = launch { vm.controllerState.collect {} }
            val playerStateJob = launch { vm.playerState.collect {} }

            vm.initController()
            advanceUntilIdle()

            assertEquals(ControllerState.CONNECTED, vm.controllerState.value)
            val state = vm.playerState.value
            assertNull(state.trackData)
            assertNull(state.artwork)
            assertEquals(true, state.isPlaying)
            assertEquals(PlayPauseStopButtonState.PAUSE, state.playPauseStopButtonState)
            assertEquals(true, state.shuffleEnabled)
            assertEquals(MediaPlaybackAutoRepeatMode.LIST, state.repeatMode)
            assertEquals(VolumeState(0.80f, false), state.volumeState)

            controllerStateJob.cancel()
            playerStateJob.cancel()
        }

    @Test
    fun sessions_readsInitialExtrasUpdatesOnExtrasChangedAndClearsOnDisconnect() =
        runTest(mainDispatcherRule.dispatcher) {
            val initialExtras = mock<Bundle>()
            whenever(initialExtras.getString(AMControllerService.EXTRA_SESSIONS_JSON)).thenReturn(
                """[{"key":"AMPreview","displayName":"Apple Music","isActive":true,"isPlaying":true,"isSelected":true}]"""
            )

            val controller = createMockController(isLoading = false)
            whenever(controller.sessionExtras).thenReturn(initialExtras)

            var capturedSessionListener: MediaController.Listener? = null
            val vm = MediaControllerViewModel(
                ctx = mock(),
                controllerFactory = { listener ->
                    capturedSessionListener = listener
                    controller
                },
                autoInit = false
            )

            val sessionsJob = launch { vm.sessions.collect {} }

            vm.initController()
            advanceUntilIdle()

            assertEquals(
                listOf(
                    SessionInfo(
                        key = "AMPreview",
                        displayName = "Apple Music",
                        isActive = true,
                        isPlaying = true,
                        isSelected = true
                    )
                ),
                vm.sessions.value
            )

            val updatedExtras = mock<Bundle>()
            whenever(updatedExtras.getString(AMControllerService.EXTRA_SESSIONS_JSON)).thenReturn(
                """[
                    {"key":"AMPreview","displayName":"Apple Music","isActive":true,"isPlaying":false,"isSelected":false},
                    {"key":"iTunes","displayName":"iTunes","isActive":true,"isPlaying":true,"isSelected":true}
                ]"""
            )
            capturedSessionListener?.onExtrasChanged(controller, updatedExtras)
            advanceUntilIdle()

            assertEquals(
                listOf(
                    SessionInfo(
                        key = "AMPreview",
                        displayName = "Apple Music",
                        isActive = true,
                        isPlaying = false,
                        isSelected = false
                    ),
                    SessionInfo(
                        key = "iTunes",
                        displayName = "iTunes",
                        isActive = true,
                        isPlaying = true,
                        isSelected = true
                    )
                ),
                vm.sessions.value
            )

            capturedSessionListener?.onDisconnected(controller)
            advanceUntilIdle()
            assertTrue(vm.sessions.value.isEmpty())

            sessionsJob.cancel()
        }

    @Test
    fun selectSession_sendsSelectSessionCustomCommand() =
        runTest(mainDispatcherRule.dispatcher) {
            val controller = createMockController(isLoading = false)
            val vm = MediaControllerViewModel(
                ctx = mock(),
                controllerFactory = { controller },
                autoInit = false
            )

            vm.initController()
            advanceUntilIdle()

            vm.selectSession("iTunes")

            val commandCaptor = argumentCaptor<SessionCommand>()
            verify(controller).sendCustomCommand(commandCaptor.capture(), any())
            assertEquals(
                AMControllerService.ACTION_SELECT_SESSION,
                commandCaptor.firstValue.customAction
            )
        }
}
