package com.thewizrd.mediacontroller.remote.ui.views

import android.content.res.Configuration
import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOn
import androidx.compose.material.icons.rounded.RepeatOneOn
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.ShuffleOn
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconToggleButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Devices
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.thewizrd.mediacontroller.remote.R
import com.thewizrd.mediacontroller.remote.model.AppleMusicControlButtons
import com.thewizrd.mediacontroller.remote.model.MediaPlaybackAutoRepeatMode
import com.thewizrd.mediacontroller.remote.model.PlayPauseStopButtonState
import com.thewizrd.mediacontroller.remote.model.SessionInfo
import com.thewizrd.mediacontroller.remote.model.TrackData
import com.thewizrd.mediacontroller.remote.model.VolumeState
import com.thewizrd.mediacontroller.remote.model.getKey
import com.thewizrd.mediacontroller.remote.ui.theme.MediaControllerRemoteTheme
import com.thewizrd.mediacontroller.remote.ui.theme.MinContrastOfPrimaryVsSurface
import com.thewizrd.mediacontroller.remote.ui.util.DynamicThemePrimaryColorsFromImage
import com.thewizrd.mediacontroller.remote.ui.util.contrastAgainst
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
    val sessions by mediaCtrlrViewModel.sessions.collectAsState()
    val controllerState by mediaCtrlrViewModel.controllerState.collectAsState()

    Crossfade(
        targetState = controllerState == ControllerState.CONNECTED,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "PlayerLoadingCrossfade"
    ) { isConnected ->
        if (isConnected) {
            PlayerScreen(
                modifier = modifier,
                playerState = playerState,
                sessions = sessions,
                onSessionSelected = { sessionId ->
                    mediaCtrlrViewModel.selectSession(sessionId)
                },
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
    sessions: List<SessionInfo> = emptyList(),
    onSessionSelected: (String) -> Unit = {},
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
                                if (event.type == KeyEventType.KeyDown) {
                                    val newVolume =
                                        ((keyVolume * 100f).roundToInt() + 5).coerceIn(0, 100)
                                    keyVolume = newVolume / 100f
                                    onVolumeChanged(keyVolume)
                                }
                                true
                            } else {
                                false
                            }
                        }

                        Key.VolumeDown -> {
                            if (playerState.volumeState != null) {
                                if (event.type == KeyEventType.KeyDown) {
                                    val newVolume =
                                        ((keyVolume * 100f).roundToInt() - 5).coerceIn(0, 100)
                                    keyVolume = newVolume / 100f
                                    onVolumeChanged(keyVolume)
                                }
                                true
                            } else {
                                false
                            }
                        }

                        Key.VolumeMute -> {
                            if (playerState.volumeState != null) {
                                if (event.type == KeyEventType.KeyDown) {
                                    onMuteChanged(!playerState.volumeState.isMuted)
                                }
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
            sessions = sessions,
            onSessionSelected = onSessionSelected,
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
    sessions: List<SessionInfo> = emptyList(),
    onSessionSelected: (String) -> Unit = {},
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
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.24f),
                    startYPercentage = 1f,
                    endYPercentage = 0f,
                    decay = 1.4f
                )
                .systemBarsPadding()
                .padding(horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            TopAppBar(
                sessions = sessions,
                onSessionSelected = onSessionSelected
            )

            if (isLandscape) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier
                            .weight(0.95f)
                            .fillMaxHeight(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        PlayerAlbumArt(
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .padding(top = 4.dp),
                            artworkBitmap = playerState.artwork?.bitmap,
                            isPlaying = playerState.isPlaying
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        PlayerMetadata(
                            playerState = playerState,
                            isCompact = true
                        )
                        Spacer(modifier = Modifier.height(4.dp))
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
                            isLandscape = true,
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
                        .widthIn(max = 560.dp)
                        .fillMaxSize()
                        .padding(horizontal = 8.dp)
                ) {
                    Spacer(modifier = Modifier.weight(0.8f))
                    PlayerAlbumArt(
                        modifier = Modifier.weight(9.5f),
                        artworkBitmap = playerState.artwork?.bitmap,
                        isPlaying = playerState.isPlaying
                    )
                    Spacer(modifier = Modifier.height(28.dp))
                    PlayerMetadata(
                        playerState = playerState,
                        isCompact = false
                    )
                    Spacer(modifier = Modifier.height(24.dp))
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.weight(9.5f)
                    ) {
                        PlayerControls(
                            playerState = playerState,
                            isLandscape = false,
                            commandHandler = commandHandler,
                            onVolumeChanged = onVolumeChanged,
                            onMuteChanged = onMuteChanged,
                            onPositionChanged = onPositionChanged
                        )
                    }
                    Spacer(modifier = Modifier.weight(0.8f))
                }
            }
        }
    }
}

@Composable
private fun PlayerControls(
    playerState: AMPlayerState,
    isLandscape: Boolean,
    commandHandler: (String) -> Unit = {},
    onVolumeChanged: (Float) -> Unit = {},
    onMuteChanged: (Boolean) -> Unit = {},
    onPositionChanged: (Float) -> Unit = {}
) {
    if (playerState.isRadio) {
        PlayerLiveIndicator(isPlaying = playerState.isPlaying)
    } else {
        PlayerSlider(
            isSeekEnabled = playerState.seekEnabled,
            progress = playerState.trackData?.progress?.toFloat() ?: 0f,
            duration = (playerState.trackData?.duration ?: 1).toFloat(),
            onPositionChanged = onPositionChanged
        )
    }

    Spacer(modifier = Modifier.height(if (isLandscape) 12.dp else 16.dp))

    PlayerButtons(
        playerState = playerState,
        isCompact = isLandscape,
        commandHandler = commandHandler
    )

    if (playerState.volumeState != null) {
        Spacer(modifier = Modifier.height(if (isLandscape) 16.dp else 28.dp))
        PlayerVolume(
            volume = playerState.volumeState.volume,
            isMuted = playerState.volumeState.isMuted,
            isLandscape = isLandscape,
            onVolumeChanged = onVolumeChanged,
            onMuteChanged = onMuteChanged
        )
    }
}

@Composable
private fun PlayerLiveIndicator(
    isPlaying: Boolean
) {
    val waveAmplitude by animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0f,
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "LiveWaveAmplitude"
    )

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        LinearWavyProgressIndicator(
            progress = { 1f },
            modifier = Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            stopSize = 0.dp,
            amplitude = { waveAmplitude }
        )

        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.onPrimaryContainer)
                )
                Text(
                    text = "LIVE",
                    style = MaterialTheme.typography.labelSmallEmphasized
                )
            }
        }
    }
}

@Composable
private fun TopAppBar(
    sessions: List<SessionInfo> = emptyList(),
    onSessionSelected: (String) -> Unit = {}
) {
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE &&
            configuration.smallestScreenWidthDp < 600
    val selectedSession = remember(sessions) {
        sessions.firstOrNull { it.isSelected } ?: sessions.firstOrNull()
    }
    val canSwitch = sessions.size > 1
    var expanded by remember { mutableStateOf(false) }

    LaunchedEffect(canSwitch) {
        if (!canSwitch) {
            expanded = false
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = if (isLandscape) 4.dp else 24.dp)
            .padding(vertical = if (isLandscape) 2.dp else 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        if (selectedSession != null) {
            Box {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.78f),
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    tonalElevation = 2.dp
                ) {
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable(
                                enabled = canSwitch,
                                onClickLabel = stringResource(R.string.label_switch_session),
                                onClick = { expanded = true }
                            )
                            .padding(
                                horizontal = if (isLandscape) 12.dp else 14.dp,
                                vertical = if (isLandscape) 4.dp else 8.dp
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = if (selectedSession.isPlaying) {
                                Icons.Rounded.GraphicEq
                            } else {
                                Icons.Rounded.MusicNote
                            },
                            contentDescription = null,
                            tint = if (selectedSession.isPlaying) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = selectedSession.displayName,
                            style = MaterialTheme.typography.labelLargeEmphasized,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 200.dp)
                        )
                        if (canSwitch) {
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowDown,
                                contentDescription = stringResource(R.string.label_switch_session),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                DropdownMenu(
                    expanded = expanded,
                    onDismissRequest = { expanded = false }
                ) {
                    sessions.forEach { session ->
                        DropdownMenuItem(
                            text = {
                                Column {
                                    Text(
                                        text = session.displayName,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = if (session.isSelected) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        }
                                    )
                                    if (session.isPlaying) {
                                        Text(
                                            text = stringResource(R.string.label_session_playing),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = if (session.isPlaying) {
                                        Icons.Rounded.GraphicEq
                                    } else {
                                        Icons.Rounded.MusicNote
                                    },
                                    contentDescription = null,
                                    tint = if (session.isSelected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                            },
                            trailingIcon = if (session.isSelected) {
                                {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            } else {
                                null
                            },
                            onClick = {
                                expanded = false
                                if (!session.isSelected) {
                                    onSessionSelected(session.key)
                                }
                            }
                        )
                    }
                }
            }
        } else {
            Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
fun PlayerAlbumArt(
    modifier: Modifier = Modifier,
    artworkBitmap: Bitmap? = null,
    isPlaying: Boolean = false
) {
    val scale by animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0.94f,
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "AlbumArtScale"
    )

    Surface(
        modifier = modifier
            .sizeIn(maxWidth = 460.dp, maxHeight = 460.dp)
            .aspectRatio(1f)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 6.dp,
        shadowElevation = 12.dp
    ) {
        if (artworkBitmap != null) {
            Image(
                bitmap = artworkBitmap.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            val primaryTint = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(primaryTint, Color.Transparent)
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.MusicNote,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxSize(fraction = 0.36f)
                )
            }
        }
    }
}

@Composable
private fun PlayerMetadata(
    playerState: AMPlayerState,
    isCompact: Boolean = false
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 24.dp)
            .padding(horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(if (isCompact) 2.dp else 4.dp)
    ) {
        val trackData = playerState.trackData

        if (trackData != null) {
            if (trackData.name != null) {
                Text(
                    text = trackData.name,
                    style = if (isCompact) {
                        MaterialTheme.typography.titleLargeEmphasized
                    } else {
                        MaterialTheme.typography.headlineSmallEmphasized
                    },
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    modifier = Modifier.basicMarquee()
                )
            }
            if (trackData.artist != null) {
                Text(
                    text = trackData.artist,
                    style = if (isCompact) {
                        MaterialTheme.typography.bodyLarge
                    } else {
                        MaterialTheme.typography.titleMedium
                    },
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    modifier = Modifier.basicMarquee()
                )
            }
            if (trackData.album != null) {
                Text(
                    text = trackData.album,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                    maxLines = 1,
                    modifier = Modifier.basicMarquee()
                )
            }
        } else {
            Text(
                text = "Not Playing",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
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
                thumbColor = MaterialTheme.colorScheme.primary,
                activeTrackColor = MaterialTheme.colorScheme.primary,
                inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                disabledThumbColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
                disabledActiveTrackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
                disabledInactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest.copy(
                    alpha = 0.5f
                )
            ),
            interactionSource = interactionSource
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp)
        ) {
            val progressStr = remember(sliderState.value) {
                sliderState.value.formatDurationString()
            }
            val durationStr = remember(duration) {
                duration.formatDurationString()
            }
            val timestampStyle = MaterialTheme.typography.labelMediumEmphasized.copy(
                fontFeatureSettings = "tnum"
            )
            Text(
                text = progressStr,
                style = timestampStyle,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.weight(1f, fill = true))
            Text(
                text = durationStr,
                style = timestampStyle,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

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
    isCompact: Boolean = false,
    commandHandler: (String) -> Unit = {}
) {
    val toggleButtonSize = if (isCompact) 44.dp else 48.dp
    val skipButtonSize = if (isCompact) 52.dp else 56.dp
    val heroWidth = if (isCompact) 76.dp else 88.dp
    val heroHeight = if (isCompact) 64.dp else 72.dp
    val spacing = if (isCompact) 10.dp else 14.dp

    val toggleColors = IconButtonDefaults.filledTonalIconToggleButtonColors(
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        checkedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
        checkedContentColor = MaterialTheme.colorScheme.onSecondaryContainer
    )

    val skipColors = IconButtonDefaults.filledTonalIconButtonColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.85f),
        contentColor = MaterialTheme.colorScheme.onSurface,
        disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.45f),
        disabledContentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
    )

    val playColors = IconButtonDefaults.filledIconToggleButtonColors(
        containerColor = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
        checkedContainerColor = MaterialTheme.colorScheme.primary,
        checkedContentColor = MaterialTheme.colorScheme.onPrimary
    )

    val toggleShapes = IconButtonDefaults.toggleableShapes(
        shape = IconButtonDefaults.smallRoundShape,
        pressedShape = IconButtonDefaults.smallPressedShape,
        checkedShape = IconButtonDefaults.smallSelectedRoundShape
    )

    val skipShapes = IconButtonDefaults.shapes(
        shape = IconButtonDefaults.mediumRoundShape,
        pressedShape = IconButtonDefaults.mediumPressedShape
    )

    val playShapes = IconButtonDefaults.toggleableShapes(
        shape = IconButtonDefaults.extraLargeRoundShape,
        pressedShape = IconButtonDefaults.extraLargePressedShape,
        checkedShape = IconButtonDefaults.extraLargeSelectedRoundShape
    )

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing, Alignment.CenterHorizontally)
    ) {
        FilledTonalIconToggleButton(
            checked = playerState.shuffleEnabled,
            onCheckedChange = {
                commandHandler.invoke(AppleMusicControlButtons.SHUFFLE)
            },
            shapes = toggleShapes,
            colors = toggleColors,
            modifier = Modifier.size(toggleButtonSize)
        ) {
            Icon(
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
                modifier = Modifier.size(22.dp)
            )
        }

        FilledTonalIconButton(
            onClick = {
                commandHandler.invoke(AppleMusicControlButtons.SKIPBACK)
            },
            shapes = skipShapes,
            enabled = playerState.skipBackEnabled,
            colors = skipColors,
            modifier = Modifier.size(skipButtonSize)
        ) {
            Icon(
                imageVector = Icons.Rounded.SkipPrevious,
                contentDescription = "Skip Back",
                modifier = Modifier.size(28.dp)
            )
        }

        val motionScheme = MaterialTheme.motionScheme
        FilledIconToggleButton(
            checked = playerState.isPlaying,
            onCheckedChange = {
                commandHandler.invoke(AppleMusicControlButtons.PLAYPAUSESTOP)
            },
            shapes = playShapes,
            colors = playColors,
            modifier = Modifier.size(width = heroWidth, height = heroHeight)
        ) {
            AnimatedContent(
                targetState = playerState.playPauseStopButtonState,
                transitionSpec = {
                    (fadeIn(motionScheme.fastEffectsSpec()) +
                            scaleIn(
                                initialScale = 0.8f,
                                animationSpec = motionScheme.fastSpatialSpec()
                            )) togetherWith
                            (fadeOut(motionScheme.fastEffectsSpec()) +
                                    scaleOut(
                                        targetScale = 0.8f,
                                        animationSpec = motionScheme.fastSpatialSpec()
                                    ))
                },
                label = "PlayPauseIcon"
            ) { buttonState ->
                val icon = when (buttonState) {
                    PlayPauseStopButtonState.STOP -> Icons.Rounded.Stop
                    PlayPauseStopButtonState.PAUSE -> Icons.Rounded.Pause
                    else -> Icons.Rounded.PlayArrow
                }
                val description = when (buttonState) {
                    PlayPauseStopButtonState.STOP -> "Stop"
                    PlayPauseStopButtonState.PAUSE -> "Pause"
                    else -> "Play"
                }
                Icon(
                    imageVector = icon,
                    contentDescription = description,
                    modifier = Modifier.size(if (isCompact) 32.dp else 36.dp)
                )
            }
        }

        FilledTonalIconButton(
            onClick = {
                commandHandler.invoke(AppleMusicControlButtons.SKIPFORWARD)
            },
            shapes = skipShapes,
            enabled = playerState.skipForwardEnabled,
            colors = skipColors,
            modifier = Modifier.size(skipButtonSize)
        ) {
            Icon(
                imageVector = Icons.Rounded.SkipNext,
                contentDescription = "Skip Forward",
                modifier = Modifier.size(28.dp)
            )
        }

        val isRepeatActive = playerState.repeatMode != MediaPlaybackAutoRepeatMode.NONE
        FilledTonalIconToggleButton(
            checked = isRepeatActive,
            onCheckedChange = {
                commandHandler.invoke(AppleMusicControlButtons.REPEAT)
            },
            shapes = toggleShapes,
            colors = toggleColors,
            modifier = Modifier.size(toggleButtonSize)
        ) {
            Icon(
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
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
private fun PlayerVolume(
    modifier: Modifier = Modifier,
    volume: Float,
    isMuted: Boolean = false,
    isLandscape: Boolean = false,
    onVolumeChanged: (Float) -> Unit = {},
    onMuteChanged: (Boolean) -> Unit = {}
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val isDragged by interactionSource.collectIsDraggedAsState()

    val sliderState = rememberSliderState(
        value = volume,
        trackRange = 0f..1f
    )
    val isScrubbing = isPressed || isDragged
    var delayUpdate by remember { mutableStateOf(false) }

    Surface(
        modifier = modifier
            .widthIn(max = 420.dp)
            .fillMaxWidth(if (isLandscape) 0.94f else 0.90f),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.78f),
        tonalElevation = 2.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 8.dp, end = 16.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            FilledTonalIconToggleButton(
                checked = isMuted,
                onCheckedChange = { onMuteChanged(!isMuted) },
                shapes = IconButtonDefaults.toggleableShapes(
                    shape = IconButtonDefaults.smallRoundShape,
                    pressedShape = IconButtonDefaults.smallPressedShape,
                    checkedShape = IconButtonDefaults.smallSelectedRoundShape
                ),
                colors = IconButtonDefaults.filledTonalIconToggleButtonColors(
                    containerColor = Color.Transparent,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    checkedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                    checkedContentColor = MaterialTheme.colorScheme.onSecondaryContainer
                ),
                modifier = Modifier.size(40.dp)
            ) {
                Icon(
                    imageVector = if (isMuted) {
                        Icons.AutoMirrored.Rounded.VolumeOff
                    } else {
                        Icons.AutoMirrored.Rounded.VolumeUp
                    },
                    contentDescription = if (isMuted) "Unmute" else "Mute",
                    modifier = Modifier.size(20.dp)
                )
            }

            Slider(
                state = sliderState,
                onValueChange = {
                    sliderState.value = it
                },
                modifier = Modifier.weight(1f),
                onValueChangeFinished = {
                    onVolumeChanged(sliderState.value)
                },
                colors = SliderDefaults.colors(
                    thumbColor = MaterialTheme.colorScheme.primary,
                    activeTrackColor = MaterialTheme.colorScheme.primary,
                    inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                ),
                interactionSource = interactionSource
            )

            Text(
                modifier = Modifier.widthIn(min = 32.dp),
                text = sliderState.value.times(100).roundToInt().toString(),
                textAlign = TextAlign.End,
                style = MaterialTheme.typography.labelLargeEmphasized.copy(
                    fontFeatureSettings = "tnum"
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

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
    val defaultPrimary = MaterialTheme.colorScheme.primary
    val defaultOnPrimary = MaterialTheme.colorScheme.onPrimary
    val dominantColorState = rememberDominantColorState(
        defaultColor = defaultPrimary,
        defaultOnColor = defaultOnPrimary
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
                        drawRect(surfaceColor.copy(alpha = 0.88f))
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

    MediaControllerRemoteTheme(darkTheme = true, dynamicColor = false) {
        Box {
            PlayerScreen(
                playerState = playerState,
                sessions = listOf(
                    SessionInfo(
                        key = "AMPreview",
                        displayName = "Apple Music",
                        isActive = true,
                        isPlaying = true,
                        isSelected = true
                    ),
                    SessionInfo(
                        key = "iTunes",
                        displayName = "iTunes",
                        isActive = true,
                        isPlaying = false,
                        isSelected = false
                    )
                )
            )
        }
    }
}

@Preview(name = "Live Radio", device = Devices.PHONE)
@Composable
private fun PreviewPlayerRadioContent() {
    val playerState = AMPlayerState(
        isPlaying = true,
        playPauseStopButtonState = PlayPauseStopButtonState.STOP,
        shuffleEnabled = false,
        repeatMode = MediaPlaybackAutoRepeatMode.NONE,
        skipBackEnabled = false,
        skipForwardEnabled = false,
        seekEnabled = false,
        isRadio = true,
        trackData = TrackData(
            name = "Apple Music 1",
            artist = "Live Radio Show",
            album = "Beats Radio"
        ),
        volumeState = VolumeState(0.75f, isMuted = false)
    )

    MediaControllerRemoteTheme(darkTheme = true, dynamicColor = false) {
        Box {
            PlayerScreen(
                playerState = playerState,
                sessions = listOf(
                    SessionInfo(
                        key = "AMPreview",
                        displayName = "Apple Music",
                        isActive = true,
                        isPlaying = true,
                        isSelected = true
                    ),
                    SessionInfo(
                        key = "iTunes",
                        displayName = "iTunes",
                        isActive = true,
                        isPlaying = false,
                        isSelected = false
                    )
                )
            )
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
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.24f),
                startYPercentage = 1f,
                endYPercentage = 0f,
                decay = 1.4f
            )
            .systemBarsPadding()
            .padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        TopAppBar()

        if (isLandscape) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier
                        .weight(0.95f)
                        .fillMaxHeight(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    ShimmerPlaceholder(
                        shimmerProgress = shimmerProgress,
                        shape = MaterialTheme.shapes.extraLarge,
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .padding(top = 4.dp)
                            .sizeIn(maxWidth = 460.dp, maxHeight = 460.dp)
                            .aspectRatio(1f)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    PlayerMetadataPlaceholder(shimmerProgress = shimmerProgress)
                    Spacer(modifier = Modifier.height(4.dp))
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
                    .widthIn(max = 560.dp)
                    .fillMaxSize()
                    .padding(horizontal = 8.dp)
            ) {
                Spacer(modifier = Modifier.weight(0.8f))
                ShimmerPlaceholder(
                    shimmerProgress = shimmerProgress,
                    shape = MaterialTheme.shapes.extraLarge,
                    modifier = Modifier
                        .weight(9.5f)
                        .sizeIn(maxWidth = 460.dp, maxHeight = 460.dp)
                        .aspectRatio(1f)
                )
                Spacer(modifier = Modifier.height(28.dp))
                PlayerMetadataPlaceholder(shimmerProgress = shimmerProgress)
                Spacer(modifier = Modifier.height(24.dp))
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.weight(9.5f)
                ) {
                    PlayerControlsPlaceholder(
                        shimmerProgress = shimmerProgress,
                        isLandscape = false
                    )
                }
                Spacer(modifier = Modifier.weight(0.8f))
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
                .height(26.dp)
        )
        ShimmerPlaceholder(
            shimmerProgress = shimmerProgress,
            shape = CircleShape,
            modifier = Modifier
                .width(140.dp)
                .height(18.dp)
        )
        ShimmerPlaceholder(
            shimmerProgress = shimmerProgress,
            shape = CircleShape,
            modifier = Modifier
                .width(110.dp)
                .height(14.dp)
        )
    }
}

@Composable
private fun PlayerControlsPlaceholder(
    shimmerProgress: () -> Float,
    isLandscape: Boolean
) {
    val toggleButtonSize = if (isLandscape) 44.dp else 48.dp
    val skipButtonSize = if (isLandscape) 52.dp else 56.dp
    val heroWidth = if (isLandscape) 76.dp else 88.dp
    val heroHeight = if (isLandscape) 64.dp else 72.dp
    val spacing = if (isLandscape) 10.dp else 14.dp

    // Slider placeholder
    Column(modifier = Modifier.fillMaxWidth()) {
        Spacer(modifier = Modifier.height(12.dp))
        ShimmerPlaceholder(
            shimmerProgress = shimmerProgress,
            shape = CircleShape,
            modifier = Modifier
                .fillMaxWidth()
                .height(12.dp)
        )
        Spacer(modifier = Modifier.height(12.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp)
        ) {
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
    }

    Spacer(modifier = Modifier.height(if (isLandscape) 12.dp else 16.dp))

    // Buttons placeholder
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing, Alignment.CenterHorizontally)
    ) {
        ShimmerPlaceholder(
            shimmerProgress = shimmerProgress,
            shape = CircleShape,
            modifier = Modifier.size(toggleButtonSize)
        )
        ShimmerPlaceholder(
            shimmerProgress = shimmerProgress,
            shape = CircleShape,
            modifier = Modifier.size(skipButtonSize)
        )
        ShimmerPlaceholder(
            shimmerProgress = shimmerProgress,
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier.size(width = heroWidth, height = heroHeight)
        )
        ShimmerPlaceholder(
            shimmerProgress = shimmerProgress,
            shape = CircleShape,
            modifier = Modifier.size(skipButtonSize)
        )
        ShimmerPlaceholder(
            shimmerProgress = shimmerProgress,
            shape = CircleShape,
            modifier = Modifier.size(toggleButtonSize)
        )
    }

    // Volume pill placeholder
    Spacer(modifier = Modifier.height(if (isLandscape) 16.dp else 28.dp))
    ShimmerPlaceholder(
        shimmerProgress = shimmerProgress,
        shape = CircleShape,
        modifier = Modifier
            .widthIn(max = 420.dp)
            .fillMaxWidth(if (isLandscape) 0.94f else 0.90f)
            .height(56.dp)
    )
}

@Preview(device = Devices.PHONE)
@Preview(name = "Landscape", device = "spec:width=640dp,height=360dp,dpi=420")
@Preview(device = Devices.TABLET)
@Composable
private fun PreviewPlayerLoadingContent() {
    MediaControllerRemoteTheme(darkTheme = true, dynamicColor = false) {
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
