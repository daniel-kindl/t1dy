package org.t1dy.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.t1dy.app.data.LoginStore
import org.t1dy.core.ClockEvidence
import org.t1dy.core.ClockReading
import org.t1dy.core.GlucoseSource
import org.t1dy.core.GlucoseUnit
import org.t1dy.core.Intake
import org.t1dy.core.Observation
import org.t1dy.core.ObservationStore
import org.t1dy.core.ReadingMonitor
import org.t1dy.core.SourceId
import org.t1dy.core.SourceResult
import org.t1dy.share.Credentials
import org.t1dy.share.LoginResult
import java.time.Duration
import java.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class MainViewModelTest {
    private class FakeLogin(
        var saved: Credentials? = null,
    ) : LoginStore {
        override suspend fun username() = saved?.username

        override suspend fun save(credentials: Credentials) {
            saved = credentials
        }

        override suspend fun delete() {
            saved = null
        }
    }

    private class EmptyStore : ObservationStore {
        override suspend fun add(
            intake: Intake,
            receivedAt: Instant,
        ) = Unit

        override suspend fun newest(): Observation? = null

        override suspend fun since(start: Instant) = emptyList<Observation>()

        override suspend fun clockEvidence() = ClockEvidence.NONE

        override suspend fun saveClockEvidence(evidence: ClockEvidence) = Unit
    }

    private class CountingSource : GlucoseSource {
        override val id = SourceId("test")
        var calls = 0

        override suspend fun latest(window: Duration): SourceResult {
            calls++
            return SourceResult.Samples(emptyList())
        }
    }

    private val main = StandardTestDispatcher()
    private val source = CountingSource()
    private val login = FakeLogin()
    private val online = MutableStateFlow(true)
    private var answer = LoginResult.ACCEPTED
    private val preferences =
        ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("test", Context.MODE_PRIVATE)

    @Before
    fun setMain() = Dispatchers.setMain(main)

    @After
    fun resetMain() = Dispatchers.resetMain()

    private fun viewModel(checkLogin: suspend (Credentials) -> LoginResult = { answer }): MainViewModel {
        val clock = { ClockReading(Instant.EPOCH, Duration.ZERO, 1) }
        return MainViewModel(ReadingMonitor(source, EmptyStore(), clock, online), login, checkLogin, online, preferences)
    }

    private fun TestScope.watch(viewModel: MainViewModel) {
        backgroundScope.launch { viewModel.watch() }
        runCurrent()
    }

    @Test
    fun `without a login the source is not read`() =
        runTest(main) {
            val viewModel = viewModel()
            watch(viewModel)
            assertEquals(Page.LOGIN, viewModel.state.value.page)
            assertEquals(0, source.calls)
        }

    @Test
    fun `a good login is stored and the source is read`() =
        runTest(main) {
            val viewModel = viewModel()
            watch(viewModel)
            viewModel.logIn(" anna ", " secret ")
            runCurrent()
            assertEquals(Credentials("anna", " secret "), login.saved)
            assertEquals(Page.MAIN, viewModel.state.value.page)
            assertTrue(source.calls > 0)
        }

    @Test
    fun `a failed login is not stored and has its reason`() =
        runTest(main) {
            val viewModel = viewModel()
            watch(viewModel)
            answer = LoginResult.WRONG_LOGIN
            viewModel.logIn("anna", "wrong")
            runCurrent()
            assertEquals(LoginError.WRONG_LOGIN, viewModel.state.value.loginError)
            assertNull(login.saved)

            answer = LoginResult.UNREACHABLE
            online.value = false
            viewModel.logIn("anna", "secret")
            runCurrent()
            assertEquals(LoginError.OFFLINE, viewModel.state.value.loginError)
        }

    @Test
    fun `a second tap sends the login only once`() =
        runTest(main) {
            var checks = 0
            val result = CompletableDeferred<LoginResult>()
            val viewModel =
                viewModel {
                    checks++
                    result.await()
                }
            repeat(2) { viewModel.logIn("anna", "secret") }
            runCurrent()
            assertEquals(1, checks)
        }

    @Test
    fun `a logout deletes the login and stops reading`() =
        runTest(main) {
            login.saved = Credentials("anna", "secret")
            val viewModel = viewModel()
            watch(viewModel)
            viewModel.logOut()
            runCurrent()
            assertNull(login.saved)
            assertEquals(Page.LOGIN, viewModel.state.value.page)
            val calls = source.calls
            testScheduler.advanceTimeBy(Duration.ofMinutes(20).toMillis())
            runCurrent()
            assertEquals(calls, source.calls)
        }

    @Test
    fun `a logout ends a login that still runs`() =
        runTest(main) {
            login.saved = Credentials("anna", "old")
            val result = CompletableDeferred<LoginResult>()
            val viewModel = viewModel { result.await() }
            runCurrent()
            viewModel.logIn("anna", "new")
            runCurrent()
            viewModel.logOut()
            runCurrent()
            result.complete(LoginResult.ACCEPTED)
            runCurrent()
            assertNull(login.saved)
            assertEquals(Page.LOGIN, viewModel.state.value.page)
            assertEquals(false, viewModel.state.value.loggingIn)
        }

    @Test
    fun `the unit is mmol per liter until the person changes it`() =
        runTest(main) {
            assertEquals(GlucoseUnit.MMOL_PER_LITER, viewModel().state.value.unit)
            viewModel().setUnit(GlucoseUnit.MG_PER_DECILITER)
            assertEquals(GlucoseUnit.MG_PER_DECILITER, viewModel().state.value.unit)
        }
}
