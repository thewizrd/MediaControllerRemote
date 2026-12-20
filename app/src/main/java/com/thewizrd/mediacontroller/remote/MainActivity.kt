package com.thewizrd.mediacontroller.remote

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.HasDefaultViewModelProviderFactory
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.thewizrd.mediacontroller.remote.services.background.AMControllerService
import com.thewizrd.mediacontroller.remote.services.isServiceRunning
import com.thewizrd.mediacontroller.remote.ui.theme.MediaControllerRemoteTheme
import com.thewizrd.mediacontroller.remote.ui.views.DiscoveryScreen
import com.thewizrd.mediacontroller.remote.ui.views.PlayerScreen
import com.thewizrd.mediacontroller.remote.viewmodels.BaseDiscoveryViewModel
import com.thewizrd.mediacontroller.remote.viewmodels.DiscoveryState
import com.thewizrd.mediacontroller.remote.viewmodels.NSDDiscoveryViewModel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val mDnsDiscoveryViewModel: BaseDiscoveryViewModel by viewModels<NSDDiscoveryViewModel>()

    private val customViewModelStoreOwner =
        object : ViewModelStoreOwner, HasDefaultViewModelProviderFactory {
            override val defaultViewModelProviderFactory: ViewModelProvider.Factory
                get() = this@MainActivity.defaultViewModelProviderFactory

            override val viewModelStore: ViewModelStore = ViewModelStore()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)

        enableEdgeToEdge(
            // This app is only ever in dark mode, so hard code detectDarkMode to true.
            SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT, detectDarkMode = { true })
        )

        setContent {
            MediaControllerRemoteTheme(darkTheme = true) {
                val serviceState by mDnsDiscoveryViewModel.remoteServiceState.collectAsState()

                when (serviceState.discoveryState) {
                    DiscoveryState.DISCOVERED -> {
                        PlayerScreen(
                            discoveryViewModel = mDnsDiscoveryViewModel,
                            viewModelStoreOwner = customViewModelStoreOwner
                        )
                    }

                    else -> {
                        DiscoveryScreen(
                            discoveryViewModel = mDnsDiscoveryViewModel,
                            serviceState = serviceState
                        )
                    }
                }
            }
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                mDnsDiscoveryViewModel.remoteServiceState.collectLatest {
                    if (it.discoveryState == DiscoveryState.DISCOVERED && it.serviceInfo != null) {
                        AMControllerService.startService(applicationContext, it.serviceInfo)
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        mDnsDiscoveryViewModel.init()
    }

    override fun onStop() {
        super.onStop()
        mDnsDiscoveryViewModel.stopDiscovery()
        customViewModelStoreOwner.viewModelStore.clear()
        if (isServiceRunning(AMControllerService::class.java)) {
            AMControllerService.stopServiceIfNeeded(applicationContext)
        }
    }
}