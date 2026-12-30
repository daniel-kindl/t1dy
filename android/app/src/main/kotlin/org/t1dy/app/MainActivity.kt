package org.t1dy.app

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.launch
import org.t1dy.app.ui.LoginPage
import org.t1dy.app.ui.MainPage
import org.t1dy.app.ui.SettingsPage
import org.t1dy.app.ui.T1DyTheme

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels {
        viewModelFactory {
            initializer {
                val app = application as T1DyApplication
                val preferences = app.getSharedPreferences("settings", MODE_PRIVATE)
                MainViewModel(app.monitor, app.login, app.share::check, app.connectivity.online, preferences)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { T1DyTheme { Pages() } }
        waitForFirstPage()
        lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.STARTED) { viewModel.watch() } }
    }

    override fun onStart() {
        super.onStart()
        viewModel.comeToFront()
    }

    @Composable
    private fun Pages() {
        val state by viewModel.state.collectAsStateWithLifecycle()
        val screen by viewModel.screen.collectAsStateWithLifecycle()
        val canGoBack = state.page == Page.SETTINGS || (state.page == Page.LOGIN && state.username != null)
        BackHandler(enabled = canGoBack) { viewModel.show(Page.MAIN) }
        when (state.page) {
            Page.LOGIN -> {
                LoginPage(
                    username = state.username.orEmpty(),
                    busy = state.loggingIn,
                    error = state.loginError,
                    onLogIn = viewModel::logIn,
                )
            }

            Page.MAIN -> {
                MainPage(
                    screen = screen,
                    unit = state.unit,
                    onSettings = { viewModel.show(Page.SETTINGS) },
                    onLogIn = { viewModel.show(Page.LOGIN) },
                    onClockSettings = { startActivity(Intent(Settings.ACTION_DATE_SETTINGS)) },
                    onCheckAgain = viewModel::checkAgain,
                )
            }

            Page.SETTINGS -> {
                SettingsPage(
                    username = state.username.orEmpty(),
                    unit = state.unit,
                    version = BuildConfig.VERSION_NAME,
                    onUnit = viewModel::setUnit,
                    onLogOut = viewModel::logOut,
                    onBack = { viewModel.show(Page.MAIN) },
                )
            }

            null -> {
                Unit
            }
        }
    }

    /** Keeps the splash screen until the first page is known, so no wrong page flashes. */
    private fun waitForFirstPage() {
        val content = findViewById<View>(android.R.id.content)
        content.viewTreeObserver.addOnPreDrawListener(
            object : ViewTreeObserver.OnPreDrawListener {
                override fun onPreDraw(): Boolean {
                    val ready = viewModel.state.value.page != null
                    if (ready) content.viewTreeObserver.removeOnPreDrawListener(this)
                    return ready
                }
            },
        )
    }
}
