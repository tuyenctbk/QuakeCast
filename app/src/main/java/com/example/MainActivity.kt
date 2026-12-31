package com.example

import com.example.review.InAppReviewAndShareManager

import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import com.example.update.InAppUpdateController
import com.example.update.InAppUpdateHost

import android.app.UiModeManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.mobile.MobileMainScreen
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.QuakeCastTheme
import com.example.ui.theme.ThemeManager
import com.example.ui.tv.TvScreenSaverScreen
import com.example.viewmodel.QuakeCastViewModel

class MainActivity : ComponentActivity() {
    private lateinit var inAppReviewAndShareManager: InAppReviewAndShareManager

    private lateinit var inAppUpdateController: InAppUpdateController

    private val inAppUpdateLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        inAppUpdateController.handleActivityResult(result.resultCode)
    }


    private var viewModelRef: QuakeCastViewModel? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        inAppReviewAndShareManager = InAppReviewAndShareManager(this).also {
            it.recordAppLaunch()
        }
        inAppUpdateController = InAppUpdateController(this).also {
            it.attach(inAppUpdateLauncher)
        }
        inAppUpdateController.checkForUpdates(manual = false, autoLaunchFlow = true)
        enableEdgeToEdge()

        val uiModeManager = getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
        val isTelevision = uiModeManager?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION
            || packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
            || packageManager.hasSystemFeature("android.hardware.type.television")

        setContent {
            InAppUpdateHost(controller = inAppUpdateController) {

            val viewModel: QuakeCastViewModel = viewModel()
            viewModelRef = viewModel
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()

            LaunchedEffect(Unit) {
                viewModel.initDatabase(this@MainActivity)
            }

            // Auto-switch to TV mode if running on an Android TV / Leanback device
            LaunchedEffect(isTelevision) {
                if (isTelevision && !uiState.isTvMode) {
                    viewModel.setTvMode(true)
                }
            }

            // If on mobile and in TV mode, hardware back button exits TV mode
            BackHandler(enabled = uiState.isTvMode && !isTelevision) {
                viewModel.setTvMode(false)
            }

            var appThemeMode by remember {
                mutableStateOf(ThemeManager.getSavedThemeMode(this@MainActivity))
            }

            QuakeCastTheme(themeMode = appThemeMode) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    Crossfade(
                        targetState = uiState.isTvMode,
                        animationSpec = tween(350),
                        label = "mode_transition"
                    ) { tvMode ->
                        if (tvMode) {
                            TvScreenSaverScreen(
                                significantQuakes = uiState.significantQuakes,
                                currentIndex = uiState.tvIndex,
                                selectedQuake = uiState.selectedQuake,
                                isPaused = !uiState.isAutoRotate,
                                isLoading = uiState.isLoading,
                                onTogglePause = { viewModel.toggleAutoRotate() },
                                onRefresh = { viewModel.loadEarthquakes() },
                                onNext = { viewModel.navigateTvNext() },
                                onPrevious = { viewModel.navigateTvPrevious() },
                                onSelectQuake = { viewModel.selectQuake(it) },
                                onExitTvMode = {
                                    if (isTelevision) {
                                        finish()
                                    } else {
                                        viewModel.setTvMode(false)
                                    }
                                }
                            )
                        } else {
                            MobileMainScreen(
                                viewModel = viewModel,
                                uiState = uiState,
                                appThemeMode = appThemeMode,
                                onUpdateThemeMode = { newMode ->
                                    appThemeMode = newMode
                                    ThemeManager.saveThemeMode(this@MainActivity, newMode)
                                },
                                onToggleTvMode = { viewModel.setTvMode(true) }
                            )
                        }
                    }
                }
            }
        
            }
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        viewModelRef?.let { vm ->
            if (vm.uiState.value.isTvMode) {
                when (keyCode) {
                    KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_DOWN -> {
                        vm.navigateTvNext()
                        return true
                    }
                    KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_UP -> {
                        vm.navigateTvPrevious()
                        return true
                    }
                    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_SPACE -> {
                        vm.toggleAutoRotate()
                        return true
                    }
                }
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onStart() {
        super.onStart()
        if (::inAppUpdateController.isInitialized) inAppUpdateController.onStart()
    }

    override fun onResume() {
        super.onResume()
        if (::inAppUpdateController.isInitialized) inAppUpdateController.resumeStalledUpdateIfNeeded()
    }

    override fun onStop() {
        if (::inAppUpdateController.isInitialized) inAppUpdateController.onStop()
        super.onStop()
    }

    override fun onDestroy() {
        if (::inAppUpdateController.isInitialized) inAppUpdateController.onDestroy()
        super.onDestroy()
    }
}
