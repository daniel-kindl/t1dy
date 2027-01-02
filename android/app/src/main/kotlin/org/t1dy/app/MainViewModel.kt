package org.t1dy.app

import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.t1dy.app.data.LoginStore
import org.t1dy.core.GlucoseUnit
import org.t1dy.core.ReadingMonitor
import org.t1dy.core.Screen
import org.t1dy.share.Credentials
import org.t1dy.share.LoginResult

enum class Page { LOGIN, MAIN, SETTINGS }

enum class LoginError { WRONG_LOGIN, LOCKED, OFFLINE, UNREACHABLE, BUSY, SHARE_PROBLEM }

/** [page] is null until T1Dy knows whether somebody is logged in. */
data class AppState(
    val page: Page? = null,
    val username: String? = null,
    val unit: GlucoseUnit = GlucoseUnit.MMOL_PER_LITER,
    val loggingIn: Boolean = false,
    val loginError: LoginError? = null,
)

class MainViewModel(
    private val monitor: ReadingMonitor,
    private val login: LoginStore,
    private val checkLogin: suspend (Credentials) -> LoginResult,
    private val online: StateFlow<Boolean>,
    private val preferences: SharedPreferences,
) : ViewModel() {
    private val mutableState = MutableStateFlow(AppState(unit = storedUnit()))
    val state: StateFlow<AppState> = mutableState.asStateFlow()
    val screen: StateFlow<Screen> = monitor.screen
    private var refreshing: Job? = null
    private var loggingIn: Job? = null

    init {
        viewModelScope.launch {
            val username = login.username()
            if (username != null) monitor.load()
            mutableState.update { it.copy(username = username, page = if (username == null) Page.LOGIN else Page.MAIN) }
        }
    }

    /** Runs while the app is visible. Without a login there is nothing to read. */
    suspend fun watch() =
        state.map { it.username != null }.distinctUntilChanged().collectLatest { loggedIn -> if (loggedIn) monitor.watch() }

    /** Decides the screen for the time now, before an old one can be drawn. */
    fun comeToFront() = monitor.evaluate()

    fun logIn(
        username: String,
        password: String,
    ) {
        if (state.value.loggingIn) return
        mutableState.update { it.copy(loggingIn = true, loginError = null) }
        loggingIn =
            viewModelScope.launch {
                val credentials = Credentials(username.trim(), password)
                val error = checkLogin(credentials).toError()
                if (error == null) {
                    login.save(credentials)
                    mutableState.update { it.copy(username = credentials.username, page = Page.MAIN, loggingIn = false) }
                    checkAgain()
                } else {
                    mutableState.update { it.copy(loggingIn = false, loginError = error) }
                }
            }
    }

    fun logOut() {
        viewModelScope.launch {
            // A login that still runs would store itself after the logout.
            loggingIn?.cancelAndJoin()
            login.delete()
            mutableState.update { it.copy(username = null, page = Page.LOGIN, loggingIn = false, loginError = null) }
        }
    }

    fun checkAgain() {
        if (refreshing?.isActive == true) return
        refreshing = viewModelScope.launch { monitor.refresh() }
    }

    fun show(page: Page) = mutableState.update { it.copy(page = page, loginError = null) }

    fun setUnit(unit: GlucoseUnit) {
        preferences.edit { putString(UNIT, unit.name) }
        mutableState.update { it.copy(unit = unit) }
    }

    private fun storedUnit() = GlucoseUnit.entries.find { it.name == preferences.getString(UNIT, null) } ?: GlucoseUnit.MMOL_PER_LITER

    private fun LoginResult.toError() =
        when (this) {
            LoginResult.ACCEPTED -> null
            LoginResult.WRONG_LOGIN -> LoginError.WRONG_LOGIN
            LoginResult.LOCKED -> LoginError.LOCKED
            LoginResult.BUSY -> LoginError.BUSY
            LoginResult.SHARE_PROBLEM -> LoginError.SHARE_PROBLEM
            LoginResult.UNREACHABLE -> if (online.value) LoginError.UNREACHABLE else LoginError.OFFLINE
        }

    private companion object {
        const val UNIT = "unit"
    }
}
