package com.thewizrd.mediacontroller.remote.ui.views

import android.content.res.Configuration
import android.graphics.Bitmap
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material.icons.rounded.PlayCircleFilled
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOn
import androidx.compose.material.icons.rounded.RepeatOneOn
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.ShuffleOn
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Devices
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceIn
import androidx.core.graphics.ColorUtils
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.thewizrd.mediacontroller.remote.R
import com.thewizrd.mediacontroller.remote.model.AppleMusicControlButtons
import com.thewizrd.mediacontroller.remote.model.MediaPlaybackAutoRepeatMode
import com.thewizrd.mediacontroller.remote.model.PlayPauseStopButtonState
import com.thewizrd.mediacontroller.remote.model.TrackData
import com.thewizrd.mediacontroller.remote.model.VolumeState
import com.thewizrd.mediacontroller.remote.model.getKey
import com.thewizrd.mediacontroller.remote.ui.theme.MediaControllerRemoteTheme
import com.thewizrd.mediacontroller.remote.ui.theme.MinContrastOfPrimaryVsSurface
import com.thewizrd.mediacontroller.remote.ui.util.DynamicThemePrimaryColorsFromImage
import com.thewizrd.mediacontroller.remote.ui.util.contrastAgainst
import com.thewizrd.mediacontroller.remote.ui.util.isEnabled
import com.thewizrd.mediacontroller.remote.ui.util.rememberDominantColorState
import com.thewizrd.mediacontroller.remote.ui.util.verticalGradientScrim
import com.thewizrd.mediacontroller.remote.viewmodels.AMPlayerState
import com.thewizrd.mediacontroller.remote.viewmodels.BaseDiscoveryViewModel
import com.thewizrd.mediacontroller.remote.viewmodels.MediaControllerViewModel
import com.thewizrd.mediacontroller.remote.viewmodels.MediaControllerViewModel.ControllerState
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.seconds

@Composable
fun PlayerScreen(
    modifier: Modifier = Modifier,
    discoveryViewModel: BaseDiscoveryViewModel,
    viewModelStoreOwner: ViewModelStoreOwner = LocalViewModelStoreOwner.current!!
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val mediaCtrlrViewModel = viewModel<MediaControllerViewModel>(
        viewModelStoreOwner = viewModelStoreOwner
    )

    val playerState by mediaCtrlrViewModel.playerState.collectAsState()
    val controllerState by mediaCtrlrViewModel.controllerState.collectAsState()

    Crossfade(
        targetState = controllerState == ControllerState.CONNECTED,
        label = "PlayerLoadingCrossfade"
    ) { isConnected ->
        if (isConnected) {
            PlayerScreen(
                modifier = modifier,
                playerState = playerState,
                commandHandler = { command ->
                    mediaCtrlrViewModel.sendPlayerCommand(command)
                },
                onVolumeChanged = { volume ->
                    mediaCtrlrViewModel.updateVolume(volume)
                },
                onMuteChanged = { isMuted ->
                    mediaCtrlrViewModel.setMute(isMuted)
                },
                onPositionChanged = { position ->
                    mediaCtrlrViewModel.updatePlayerPosition(position.toLong() * 1000)
                }
            )
        } else {
            PlayerLoadingScreen(modifier = modifier)
        }
    }

    LaunchedEffect(controllerState) {
        if (controllerState == ControllerState.DISCONNECTED) {
            discoveryViewModel.initializeDiscovery()
        }
    }

    LaunchedEffect(playerState.isPlaying) {
        while (isActive && playerState.isPlaying) {
            mediaCtrlrViewModel.updatePlayerPosition()
            delay(1.seconds)
        }
    }

    DisposableEffect(lifecycleOwner) {
        onDispose {
            if (controllerState == ControllerState.CONNECTED && !playerState.isPlaying && playerState.trackData == null) {
                mediaCtrlrViewModel.releaseController()
            }

            viewModelStoreOwner.viewModelStore.clear()
        }
    }
}

@Composable
fun PlayerScreen(
    modifier: Modifier = Modifier,
    playerState: AMPlayerState,
    commandHandler: (String) -> Unit = {},
    onVolumeChanged: (Float) -> Unit = {},
    onMuteChanged: (Boolean) -> Unit = {},
    onPositionChanged: (Float) -> Unit = {}
) {
    val focusRequester = remember { FocusRequester() }
    var keyVolume by remember {
        mutableFloatStateOf(playerState.volumeState?.volume ?: 1f)
    }

    Surface(modifier) {
        PlayerContent(
            modifier = Modifier
                .onKeyEvent { event ->
                    when (event.key) {
                        Key.VolumeUp -> {
                            if (playerState.volumeState != null) {
                                keyVolume = (keyVolume + 0.05f).fastCoerceIn(0f, 1f)
                                onVolumeChanged(keyVolume)
                                true
                            } else {
                                false
                            }
                        }

                        Key.VolumeDown -> {
                            if (playerState.volumeState != null) {
                                keyVolume = (keyVolume - 0.05f).fastCoerceIn(0f, 1f)
                                onVolumeChanged(keyVolume)
                                true
                            } else {
                                false
                            }
                        }

                        Key.VolumeMute -> {
                            if (playerState.volumeState != null) {
                                onMuteChanged(!playerState.volumeState.isMuted)
                                true
                            } else {
                                false
                            }
                        }

                        else -> false
                    }
                }
                .focusRequester(focusRequester)
                .focusable(),
            playerState = playerState,
            commandHandler = commandHandler,
            onVolumeChanged = onVolumeChanged,
            onMuteChanged = onMuteChanged,
            onPositionChanged = onPositionChanged
        )

        LaunchedEffect(Unit) {
            focusRequester.requestFocus()
        }

        LaunchedEffect(playerState.volumeState?.volume) {
            delay(1.seconds)
            if (isActive && playerState.volumeState != null) {
                keyVolume = playerState.volumeState.volume
            }
        }
    }
}

@Composable
fun PlayerContent(
    modifier: Modifier = Modifier,
    playerState: AMPlayerState,
    commandHandler: (String) -> Unit = {},
    onVolumeChanged: (Float) -> Unit = {},
    onMuteChanged: (Boolean) -> Unit = {},
    onPositionChanged: (Float) -> Unit = {}
) {
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE &&
            configuration.smallestScreenWidthDp < 600

    PlayerDynamicTheme(playerState) {
        Column(
            modifier = modifier
                .fillMaxSize()
                .verticalGradientScrim(
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.50f),
                    startYPercentage = 1f,
                    endYPercentage = 0f
                )
                .systemBarsPadding()
                .padding(horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            TopAppBar()

            if (isLandscape) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        PlayerAlbumArt(
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .padding(top = 8.dp),
                            artworkBitmap = playerState.artwork?.bitmap
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        PlayerMetadata(playerState = playerState)
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                    Spacer(modifier = Modifier.width(24.dp))
                    Column(
                        modifier = Modifier
                            .weight(1.25f)
                            .fillMaxHeight(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        PlayerControls(
                            playerState = playerState,
                            commandHandler = commandHandler,
                            onVolumeChanged = onVolumeChanged,
                            onMuteChanged = onMuteChanged,
                            onPositionChanged = onPositionChanged
                        )
                    }
                }
            } else {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 8.dp)
                ) {
                    Spacer(modifier = Modifier.weight(1f))
                    PlayerAlbumArt(
                        modifier = Modifier.weight(10f),
                        artworkBitmap = playerState.artwork?.bitmap
                    )
                    Spacer(modifier = Modifier.height(32.dp))
                    PlayerMetadata(playerState = playerState)
                    Spacer(modifier = Modifier.height(32.dp))
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.weight(10f)
                    ) {
                        PlayerControls(
                            playerState = playerState,
                            commandHandler = commandHandler,
                            onVolumeChanged = onVolumeChanged,
                            onMuteChanged = onMuteChanged,
                            onPositionChanged = onPositionChanged
                        )
                    }
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun PlayerControls(
    playerState: AMPlayerState,
    commandHandler: (String) -> Unit = {},
    onVolumeChanged: (Float) -> Unit = {},
    onMuteChanged: (Boolean) -> Unit = {},
    onPositionChanged: (Float) -> Unit = {}
) {
    if (playerState.isRadio) {
        Box(
            contentAlignment = Alignment.Center
        ) {
            PlayerSlider()
            Card(
                colors = CardDefaults.elevatedCardColors(
                    containerColor = Color(
                        ColorUtils.blendARGB(
                            MaterialTheme.colorScheme.primary.toArgb(),
                            Color.Black.toArgb(),
                            0.25f
                        )
                    ),
                    contentColor = Color(
                        ColorUtils.blendARGB(
                            MaterialTheme.colorScheme.onPrimary.toArgb(),
                            Color.Black.toArgb(),
                            0.25f
                        )
                    )
                )
            ) {
                Text(
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                    text = "LIVE",
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelSmall,
                    color = LocalContentColor.current
                )
            }
        }
    } else {
        PlayerSlider(
            isSeekEnabled = playerState.seekEnabled,
            progress = playerState.trackData?.progress?.toFloat() ?: 0f,
            duration = (playerState.trackData?.duration ?: 1).toFloat(),
            onPositionChanged = onPositionChanged
        )
    }
    PlayerButtons(
        modifier = Modifier.padding(vertical = 8.dp),
        playerState = playerState,
        commandHandler = commandHandler
    )
    if (playerState.volumeState != null) {
        val configuration = LocalConfiguration.current
        val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE &&
                configuration.smallestScreenWidthDp < 600
        Spacer(modifier = Modifier.height(if (isLandscape) 8.dp else 24.dp))
        PlayerVolume(
            volume = playerState.volumeState.volume,
            isMuted = playerState.volumeState.isMuted,
            onVolumeChanged = onVolumeChanged,
            onMuteChanged = onMuteChanged
        )
    }
}

@Composable
private fun TopAppBar() {
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE &&
            configuration.smallestScreenWidthDp < 600

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = if (isLandscape) 8.dp else 64.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Empty for now
        Spacer(Modifier.weight(1f))
    }
}

@Composable
fun PlayerAlbumArt(
    modifier: Modifier = Modifier,
    artworkBitmap: Bitmap? = null
) {
    if (artworkBitmap != null) {
        Image(
            bitmap = artworkBitmap.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier
                .sizeIn(maxWidth = 500.dp, maxHeight = 500.dp)
                .aspectRatio(1f)
                .clip(MaterialTheme.shapes.medium)
        )
    } else {
        Image(
            painter = painterResource(id = R.drawable.no_artwork),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier
                .sizeIn(maxWidth = 500.dp, maxHeight = 500.dp)
                .aspectRatio(1f)
                .clip(MaterialTheme.shapes.medium)
        )
    }
}

@Composable
private fun PlayerMetadata(
    playerState: AMPlayerState
) {
    Column(
        modifier = Modifier.heightIn(min = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        val trackData = playerState.trackData

        if (trackData != null) {
            if (trackData.name != null) {
                Text(
                    text = trackData.name,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    modifier = Modifier.basicMarquee()
                )
            }
            if (trackData.artist != null) {
                Text(
                    text = trackData.artist,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    fontWeight = FontWeight.Normal
                )
            }
            if (trackData.album != null) {
                Text(
                    text = trackData.album,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    modifier = Modifier.basicMarquee(),
                    fontWeight = FontWeight.Normal
                )
            }
        }
    }
}

@Composable
private fun PlayerSlider(
    isSeekEnabled: Boolean = false,
    progress: Float = 0f,
    duration: Float = 1f,
    onPositionChanged: (Float) -> Unit = {}
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        val interactionSource = remember { MutableInteractionSource() }
        val isPressed by interactionSource.collectIsPressedAsState()
        val isDragged by interactionSource.collectIsDraggedAsState()

        val maxDuration = duration.coerceAtLeast(0f)
        val sliderState = remember(maxDuration) {
            SliderState(
                value = progress.coerceIn(0f, maxDuration),
                trackRange = 0f..maxDuration
            )
        }
        val isScrubbing = isPressed || isDragged
        var delayUpdate by remember { mutableStateOf(false) }

        Row(modifier = Modifier.fillMaxWidth()) {
            val progressStr = remember(sliderState.value) {
                sliderState.value.formatDurationString()
            }
            val durationStr = remember(duration) {
                duration.formatDurationString()
            }
            Text(
                text = progressStr,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.weight(1f, fill = true))
            Text(
                text = durationStr,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Slider(
            state = sliderState,
            onValueChange = {
                sliderState.value = it
            },
            modifier = Modifier.fillMaxWidth(),
            enabled = isSeekEnabled,
            onValueChangeFinished = {
                onPositionChanged(sliderState.value)
            },
            colors = SliderDefaults.colors(
                activeTrackColor = Color(
                    ColorUtils.blendARGB(
                        MaterialTheme.colorScheme.primary.toArgb(),
                        Color.Black.toArgb(),
                        0.25f
                    )
                ),
                activeTickColor = Color(
                    ColorUtils.blendARGB(
                        MaterialTheme.colorScheme.primary.toArgb(),
                        Color.White.toArgb(),
                        0.25f
                    )
                )
            ),
            interactionSource = interactionSource
        )

        LaunchedEffect(isScrubbing) {
            if (!isScrubbing) {
                delayUpdate = true
            }
        }

        LaunchedEffect(isScrubbing, progress, sliderState) {
            if (!isScrubbing) {
                if (delayUpdate) {
                    delayUpdate = false
                    delay(2.seconds)
                }

                sliderState.value = progress
            }
        }
    }
}

@Composable
private fun PlayerButtons(
    modifier: Modifier = Modifier,
    playerState: AMPlayerState,
    commandHandler: (String) -> Unit = {},
    playerButtonSize: Dp = 72.dp,
    sideButtonSize: Dp = 48.dp,
    extraButtonSize: Dp = 32.dp,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        val sideButtonsModifier = Modifier
            .size(sideButtonSize)
            .clip(MaterialTheme.shapes.medium)
            .semantics { role = Role.Button }
        val extraButtonsModifier = Modifier
            .size(extraButtonSize)
            .clip(RoundedCornerShape(4.dp))
            .semantics { role = Role.Button }

        Image(
            imageVector = if (playerState.shuffleEnabled) {
                Icons.Rounded.ShuffleOn
            } else {
                Icons.Rounded.Shuffle
            },
            contentDescription = if (playerState.shuffleEnabled) {
                "Shuffle On"
            } else {
                "Shuffle Off"
            },
            contentScale = ContentScale.Fit,
            colorFilter = ColorFilter.tint(LocalContentColor.current),
            modifier = extraButtonsModifier.clickable {
                commandHandler.invoke(AppleMusicControlButtons.SHUFFLE)
            }
        )
        Spacer(modifier = Modifier.width(4.dp))
        Image(
            imageVector = Icons.Rounded.SkipPrevious,
            contentDescription = "Skip Back",
            contentScale = ContentScale.Fit,
            colorFilter = ColorFilter.tint(LocalContentColor.current.isEnabled(playerState.skipBackEnabled)),
            modifier = sideButtonsModifier.clickable {
                commandHandler.invoke(AppleMusicControlButtons.SKIPBACK)
            }
        )
        Image(
            imageVector = when (playerState.playPauseStopButtonState) {
                PlayPauseStopButtonState.STOP -> Icons.Rounded.StopCircle
                PlayPauseStopButtonState.PAUSE -> Icons.Rounded.PauseCircle
                PlayPauseStopButtonState.PLAY -> Icons.Rounded.PlayCircleFilled
                else -> Icons.Rounded.PlayCircleFilled
            },
            contentDescription = when (playerState.playPauseStopButtonState) {
                PlayPauseStopButtonState.STOP -> "Stop"
                PlayPauseStopButtonState.PAUSE -> "Pause"
                PlayPauseStopButtonState.PLAY -> "Play"
                else -> "Play"
            },
            contentScale = ContentScale.Fit,
            colorFilter = ColorFilter.tint(LocalContentColor.current),
            modifier = Modifier
                .size(playerButtonSize)
                .clip(RoundedCornerShape(playerButtonSize))
                .semantics { role = Role.Button }
                .clickable {
                    commandHandler.invoke(AppleMusicControlButtons.PLAYPAUSESTOP)
                }
        )
        Image(
            imageVector = Icons.Rounded.SkipNext,
            contentDescription = "Skip Forward",
            contentScale = ContentScale.Fit,
            colorFilter = ColorFilter.tint(LocalContentColor.current.isEnabled(playerState.skipForwardEnabled)),
            modifier = sideButtonsModifier.clickable {
                commandHandler.invoke(AppleMusicControlButtons.SKIPFORWARD)
            }
        )
        Spacer(modifier = Modifier.width(4.dp))
        Image(
            imageVector = when (playerState.repeatMode) {
                MediaPlaybackAutoRepeatMode.TRACK -> Icons.Rounded.RepeatOneOn
                MediaPlaybackAutoRepeatMode.LIST -> Icons.Rounded.RepeatOn
                else -> Icons.Rounded.Repeat
            },
            contentDescription = when (playerState.repeatMode) {
                MediaPlaybackAutoRepeatMode.TRACK -> "Repeat Track"
                MediaPlaybackAutoRepeatMode.LIST -> "Repeat On"
                else -> "Repeat Off"
            },
            contentScale = ContentScale.Fit,
            colorFilter = ColorFilter.tint(LocalContentColor.current),
            modifier = extraButtonsModifier.clickable {
                commandHandler.invoke(AppleMusicControlButtons.REPEAT)
            }
        )
    }
}

@Composable
private fun PlayerVolume(
    modifier: Modifier = Modifier,
    buttonSize: Dp = 32.dp,
    volume: Float,
    isMuted: Boolean = false,
    onVolumeChanged: (Float) -> Unit = {},
    onMuteChanged: (Boolean) -> Unit = {}
) {
    Row(
        modifier = modifier
            .widthIn(max = 600.dp)
            .fillMaxWidth(fraction = 0.6f),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
    ) {
        val buttonsModifier = Modifier
            .size(buttonSize)
            .clip(MaterialTheme.shapes.small)
            .semantics { role = Role.Button }

        val interactionSource = remember { MutableInteractionSource() }
        val isPressed by interactionSource.collectIsPressedAsState()
        val isDragged by interactionSource.collectIsDraggedAsState()

        val sliderState = rememberSliderState(
            value = volume,
            trackRange = 0f..1f
        )
        val isScrubbing = isPressed || isDragged
        var delayUpdate by remember { mutableStateOf(false) }

        Image(
            imageVector = if (isMuted) {
                Icons.AutoMirrored.Rounded.VolumeOff
            } else {
                Icons.AutoMirrored.Rounded.VolumeUp
            },
            contentDescription = "Mute",
            contentScale = ContentScale.Fit,
            colorFilter = ColorFilter.tint(LocalContentColor.current),
            modifier = buttonsModifier.clickable { onMuteChanged(!isMuted) }
        )

        Slider(
            state = sliderState,
            onValueChange = {
                sliderState.value = it
            },
            modifier = Modifier.weight(1f, fill = true),
            onValueChangeFinished = {
                onVolumeChanged(sliderState.value)
            },
            colors = SliderDefaults.colors(
                activeTrackColor = Color(
                    ColorUtils.blendARGB(
                        MaterialTheme.colorScheme.primary.toArgb(),
                        Color.Black.toArgb(),
                        0.25f
                    )
                ),
                activeTickColor = Color(
                    ColorUtils.blendARGB(
                        MaterialTheme.colorScheme.primary.toArgb(),
                        Color.White.toArgb(),
                        0.25f
                    )
                )
            ),
            interactionSource = interactionSource
        )

        Text(
            modifier = Modifier.widthIn(min = buttonSize),
            text = sliderState.value.times(100).roundToInt().toString(),
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.labelLarge
        )

        LaunchedEffect(isScrubbing) {
            if (!isScrubbing) {
                delayUpdate = true
            }
        }

        LaunchedEffect(isScrubbing, volume) {
            if (!isScrubbing) {
                if (delayUpdate) {
                    delayUpdate = false
                    delay(1.seconds)
                }

                sliderState.value = volume
            }
        }
    }
}

/**
 * Theme that updates the colors dynamically depending on the image
 * Source: Jetcaster (https://github.com/android/compose-samples/blob/main/Jetcaster/app/src/main/java/com/example/jetcaster/ui/player/PlayerScreen.kt)
 */
@Composable
private fun PlayerDynamicTheme(
    playerState: AMPlayerState,
    content: @Composable () -> Unit
) {
    val surfaceColor = MaterialTheme.colorScheme.surface
    val dominantColorState = rememberDominantColorState(
        defaultColor = MaterialTheme.colorScheme.surface
    ) { color ->
        // We want a color which has sufficient contrast against the surface color
        color.contrastAgainst(surfaceColor) >= MinContrastOfPrimaryVsSurface
    }
    DynamicThemePrimaryColorsFromImage(dominantColorState) {
        // Update the dominantColorState with colors coming from the image
        LaunchedEffect(playerState.artwork) {
            val key = playerState.trackData.getKey()

            if (key != null && playerState.artwork?.bitmap != null) {
                dominantColorState.updateColorsFromImage(key, playerState.artwork.bitmap, false)
            } else {
                dominantColorState.reset()
            }
        }
        Box {
            playerState.artwork?.bitmap?.asImageBitmap()?.let {
                ImageBackground(
                    bitmap = it,
                    overlay = {
                        drawRect(surfaceColor.copy(alpha = 0.9f))
                    }
                )
            }
            content()
        }
    }
}

@Composable
fun ImageBackground(
    bitmap: ImageBitmap,
    overlay: DrawScope.() -> Unit,
    modifier: Modifier = Modifier
) {
    Image(
        bitmap = bitmap,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        alignment = Alignment.Center,
        modifier = modifier
            .fillMaxSize()
            .drawWithCache {
                onDrawWithContent {
                    drawContent()
                    overlay()
                }
            }
    )
}

@Preview(device = Devices.PHONE)
@Preview(name = "Landscape", device = "spec:width=640dp,height=360dp,dpi=420")
@Preview(device = Devices.TABLET)
@Composable
private fun PreviewPlayerContent() {
    val playerState = AMPlayerState(
        isPlaying = true,
        playPauseStopButtonState = PlayPauseStopButtonState.PAUSE,
        shuffleEnabled = true,
        repeatMode = MediaPlaybackAutoRepeatMode.TRACK,
        skipBackEnabled = true,
        skipForwardEnabled = true,
        seekEnabled = true,
        trackData = TrackData(
            name = "Song Title",
            artist = "Artist",
            album = "Album",
            duration = TimeUnit.MINUTES.toSeconds(3).toInt(),
            progress = TimeUnit.MINUTES.toSeconds(1).toInt()
        ),
        volumeState = VolumeState(0.5f, isMuted = false)
    )

    MediaControllerRemoteTheme(darkTheme = true) {
        Box {
            PlayerScreen(playerState = playerState)
        }
    }
}

@Composable
private fun rememberShimmerProgress(): State<Float> {
    val transition = rememberInfiniteTransition(label = "ShimmerTransition")
    return transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "ShimmerProgress"
    )
}

@Composable
private fun ShimmerPlaceholder(
    shimmerProgress: () -> Float,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(8.dp)
) {
    val baseColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
    val highlightColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.20f)
    val shimmerColors = remember(baseColor, highlightColor) {
        listOf(baseColor, highlightColor, baseColor)
    }

    Box(
        modifier = modifier
            .clip(shape)
            .drawBehind {
                val progress = shimmerProgress()
                val bandWidth = maxOf(size.width, size.height).coerceAtLeast(1f) * 0.6f
                val endX = progress * (size.width + bandWidth)
                val endY = progress * (size.height + bandWidth)

                drawRect(
                    brush = Brush.linearGradient(
                        colors = shimmerColors,
                        start = Offset(endX - bandWidth, endY - bandWidth),
                        end = Offset(endX, endY)
                    )
                )
            }
    )
}

@Composable
fun PlayerLoadingScreen(
    modifier: Modifier = Modifier
) {
    Surface(modifier) {
        PlayerLoadingContent()
    }
}

@Composable
private fun PlayerLoadingContent(
    modifier: Modifier = Modifier
) {
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE &&
            configuration.smallestScreenWidthDp < 600
    val shimmerProgressState = rememberShimmerProgress()
    val shimmerProgress = remember(shimmerProgressState) {
        { shimmerProgressState.value }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalGradientScrim(
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.50f),
                startYPercentage = 1f,
                endYPercentage = 0f
            )
            .systemBarsPadding()
            .padding(horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        TopAppBar()

        if (isLandscape) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    ShimmerPlaceholder(
                        shimmerProgress = shimmerProgress,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .padding(top = 8.dp)
                            .sizeIn(maxWidth = 500.dp, maxHeight = 500.dp)
                            .aspectRatio(1f)
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    PlayerMetadataPlaceholder(shimmerProgress = shimmerProgress)
                    Spacer(modifier = Modifier.height(8.dp))
                }
                Spacer(modifier = Modifier.width(24.dp))
                Column(
                    modifier = Modifier
                        .weight(1.25f)
                        .fillMaxHeight(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    PlayerControlsPlaceholder(
                        shimmerProgress = shimmerProgress,
                        isLandscape = true
                    )
                }
            }
        } else {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 8.dp)
            ) {
                Spacer(modifier = Modifier.weight(1f))
                ShimmerPlaceholder(
                    shimmerProgress = shimmerProgress,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .weight(10f)
                        .sizeIn(maxWidth = 500.dp, maxHeight = 500.dp)
                        .aspectRatio(1f)
                )
                Spacer(modifier = Modifier.height(32.dp))
                PlayerMetadataPlaceholder(shimmerProgress = shimmerProgress)
                Spacer(modifier = Modifier.height(32.dp))
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.weight(10f)
                ) {
                    PlayerControlsPlaceholder(
                        shimmerProgress = shimmerProgress,
                        isLandscape = false
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun PlayerMetadataPlaceholder(
    shimmerProgress: () -> Float
) {
    Column(
        modifier = Modifier.heightIn(min = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        ShimmerPlaceholder(
            shimmerProgress = shimmerProgress,
            shape = CircleShape,
            modifier = Modifier
                .width(200.dp)
                .height(24.dp)
        )
        ShimmerPlaceholder(
            shimmerProgress = shimmerProgress,
            shape = CircleShape,
            modifier = Modifier
                .width(140.dp)
                .height(16.dp)
        )
        ShimmerPlaceholder(
            shimmerProgress = shimmerProgress,
            shape = CircleShape,
            modifier = Modifier
                .width(110.dp)
                .height(16.dp)
        )
    }
}

@Composable
private fun PlayerControlsPlaceholder(
    shimmerProgress: () -> Float,
    isLandscape: Boolean
) {
    // Slider placeholder
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth()) {
            ShimmerPlaceholder(
                shimmerProgress = shimmerProgress,
                shape = CircleShape,
                modifier = Modifier
                    .width(36.dp)
                    .height(14.dp)
            )
            Spacer(Modifier.weight(1f, fill = true))
            ShimmerPlaceholder(
                shimmerProgress = shimmerProgress,
                shape = CircleShape,
                modifier = Modifier
                    .width(36.dp)
                    .height(14.dp)
            )
        }
        Spacer(modifier = Modifier.height(16.dp))
        ShimmerPlaceholder(
            shimmerProgress = shimmerProgress,
            shape = CircleShape,
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
        )
        Spacer(modifier = Modifier.height(16.dp))
    }

    // Buttons placeholder
    Row(
        modifier = Modifier
            .padding(vertical = 8.dp)
            .fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        ShimmerPlaceholder(
            shimmerProgress = shimmerProgress,
            shape = CircleShape,
            modifier = Modifier.size(32.dp)
        )
        Spacer(modifier = Modifier.width(4.dp))
        ShimmerPlaceholder(
            shimmerProgress = shimmerProgress,
            shape = CircleShape,
            modifier = Modifier.size(48.dp)
        )
        ShimmerPlaceholder(
            shimmerProgress = shimmerProgress,
            shape = CircleShape,
            modifier = Modifier.size(72.dp)
        )
        ShimmerPlaceholder(
            shimmerProgress = shimmerProgress,
            shape = CircleShape,
            modifier = Modifier.size(48.dp)
        )
        Spacer(modifier = Modifier.width(4.dp))
        ShimmerPlaceholder(
            shimmerProgress = shimmerProgress,
            shape = CircleShape,
            modifier = Modifier.size(32.dp)
        )
    }

    // Volume placeholder
    Spacer(modifier = Modifier.height(if (isLandscape) 8.dp else 24.dp))
    Row(
        modifier = Modifier
            .widthIn(max = 600.dp)
            .fillMaxWidth(fraction = 0.6f),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
    ) {
        ShimmerPlaceholder(
            shimmerProgress = shimmerProgress,
            shape = CircleShape,
            modifier = Modifier.size(32.dp)
        )
        ShimmerPlaceholder(
            shimmerProgress = shimmerProgress,
            shape = CircleShape,
            modifier = Modifier
                .weight(1f, fill = true)
                .height(8.dp)
        )
        ShimmerPlaceholder(
            shimmerProgress = shimmerProgress,
            shape = CircleShape,
            modifier = Modifier
                .width(32.dp)
                .height(16.dp)
        )
    }
}

@Preview(device = Devices.PHONE)
@Preview(name = "Landscape", device = "spec:width=640dp,height=360dp,dpi=420")
@Preview(device = Devices.TABLET)
@Composable
private fun PreviewPlayerLoadingContent() {
    MediaControllerRemoteTheme(darkTheme = true) {
        Box {
            PlayerLoadingScreen()
        }
    }
}

private fun Float.formatDurationString(): String {
    val progress = toInt()

    return buildString {
        if (progress >= 3600) {
            append(progress % 3600)
            append(':')
            append(progress.minus(3600).div(60).toString().padStart(2, '0'))
            append(':')
            append(progress.mod(60).toString().padStart(2, '0'))
        } else {
            append(progress.div(60).toString().padStart(2, '0'))
            append(':')
            append(progress.mod(60).toString().padStart(2, '0'))
        }
    }
}