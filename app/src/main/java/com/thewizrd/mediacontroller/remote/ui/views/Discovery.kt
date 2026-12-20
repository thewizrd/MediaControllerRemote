@file:OptIn(ExperimentalMaterial3Api::class)

package com.thewizrd.mediacontroller.remote.ui.views

import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DesktopMac
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.thewizrd.mediacontroller.remote.R
import com.thewizrd.mediacontroller.remote.utils.ErrorMessage
import com.thewizrd.mediacontroller.remote.viewmodels.BaseDiscoveryViewModel
import com.thewizrd.mediacontroller.remote.viewmodels.DiscoveryState
import com.thewizrd.mediacontroller.remote.viewmodels.ServiceState
import kotlinx.coroutines.launch

@Composable
fun DiscoveryScreen(
    modifier: Modifier = Modifier,
    discoveryViewModel: BaseDiscoveryViewModel,
    serviceState: ServiceState
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { paddingValues ->
        // A surface container using the 'background' color from the theme
        Surface(
            modifier = modifier
                .fillMaxSize()
                .padding(paddingValues),
            color = MaterialTheme.colorScheme.background
        ) {
            DiscoveryView(
                discoveryState = serviceState.discoveryState,
                onInitializeDiscovery = {
                    discoveryViewModel.init()
                },
                onStopDiscovery = {
                    discoveryViewModel.stopDiscovery()
                },
                onRequestConnect = {
                    discoveryViewModel.requestConnect(it)
                },
                onError = {
                    lifecycleOwner.lifecycleScope.launch {
                        discoveryViewModel.postErrorMessage(it)
                    }
                }
            )
        }

        LaunchedEffect(lifecycleOwner) {
            discoveryViewModel.errorMessagesFlow.collect { error ->
                when (error) {
                    is ErrorMessage.String -> {
                        snackbarHostState.showSnackbar(
                            message = error.message,
                            duration = SnackbarDuration.Short
                        )
                    }

                    is ErrorMessage.Resource -> {
                        snackbarHostState.showSnackbar(
                            message = context.getString(error.stringId),
                            duration = SnackbarDuration.Short
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun DiscoveryView(
    modifier: Modifier = Modifier,
    discoveryState: DiscoveryState,
    onInitializeDiscovery: () -> Unit = {},
    onStopDiscovery: () -> Unit = {},
    onRequestConnect: (Uri) -> Unit = {},
    onError: (ErrorMessage) -> Unit = {}
) {
    var showManualConnectDialog by remember { mutableStateOf(false) }

    LaunchedEffect(discoveryState) {
        if (discoveryState == DiscoveryState.DISCOVERED) {
            showManualConnectDialog = false
        }
    }

    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            when (discoveryState) {
                DiscoveryState.SEARCHING -> {
                    Text(text = stringResource(id = R.string.message_looking_for_remote_service))
                    Spacer(modifier = Modifier.height(4.dp))
                    CircularProgressIndicator(modifier = Modifier.size(24.dp))
                    Spacer(modifier = Modifier.height(4.dp))
                    FilledTonalButton(
                        modifier = Modifier.padding(ButtonDefaults.TextButtonContentPadding),
                        onClick = onStopDiscovery
                    ) {
                        Text(text = stringResource(id = R.string.action_stop))
                    }
                }

                DiscoveryState.DISCOVERED -> {
                    Text(text = stringResource(id = R.string.message_remote_service_found))
                }

                else -> {
                    // Unknown state; not found
                    Text(text = stringResource(id = R.string.message_remote_service_not_found))
                    FilledTonalButton(
                        modifier = Modifier.padding(ButtonDefaults.ButtonWithIconContentPadding),
                        onClick = onInitializeDiscovery
                    ) {
                        Icon(
                            modifier = Modifier.size(ButtonDefaults.IconSize),
                            imageVector = Icons.Rounded.Search,
                            contentDescription = "Search"
                        )
                        Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
                        Text(text = stringResource(id = R.string.action_search))
                    }
                    FilledTonalButton(
                        modifier = Modifier.padding(ButtonDefaults.ButtonWithIconContentPadding),
                        onClick = {
                            onStopDiscovery()
                            showManualConnectDialog = true
                        }
                    ) {
                        Icon(
                            modifier = Modifier.size(ButtonDefaults.IconSize),
                            imageVector = Icons.Rounded.DesktopMac,
                            contentDescription = stringResource(R.string.label_connect)
                        )
                        Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
                        Text(text = stringResource(R.string.label_connect))
                    }
                }
            }
        }
    }

    if (showManualConnectDialog && discoveryState != DiscoveryState.DISCOVERED) {
        var text by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = {
                text = ""
                showManualConnectDialog = false
            },
            title = {
                Text(stringResource(R.string.prompt_connect_remote))
            },
            text = {
                TextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    placeholder = {
                        Text("ex.) 127.0.0.1:50000")
                    }
                )
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        text = ""
                        showManualConnectDialog = false
                    }
                ) {
                    Text(text = stringResource(android.R.string.cancel))
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val uri = normalizeManualServiceAddress(text).toUri()

                        if (isValidServiceUriComponents(uri.scheme, uri.host, uri.port)) {
                            onRequestConnect(uri)
                        } else {
                            onError(ErrorMessage.String("Invalid service address"))
                        }

                        showManualConnectDialog = false
                    }
                ) {
                    Text(text = stringResource(android.R.string.ok))
                }
            },
        )
    }
}

internal fun normalizeManualServiceAddress(input: String): String {
    val address = input.trim()
    return if (!address.contains("://")) {
        "http://$address"
    } else {
        address
    }
}

internal fun isValidServiceUriComponents(
    scheme: String?,
    host: String?,
    port: Int
): Boolean {
    val hasValidScheme = scheme.equals("http", ignoreCase = true) ||
            scheme.equals("https", ignoreCase = true)
    return hasValidScheme && !host.isNullOrBlank() && port in 1..65535
}

@Preview(showBackground = true, widthDp = 360, heightDp = 480)
@Composable
private fun DiscoverySearchingView() {
    DiscoveryView(discoveryState = DiscoveryState.SEARCHING) {}
}

@Preview(showBackground = true, widthDp = 360, heightDp = 480)
@Composable
private fun DiscoveryFoundView() {
    DiscoveryView(discoveryState = DiscoveryState.DISCOVERED) {}
}

@Preview(showBackground = true, widthDp = 360, heightDp = 480)
@Composable
private fun DiscoveryNotFoundView() {
    DiscoveryView(discoveryState = DiscoveryState.NOT_FOUND) {}
}