package org.t1dy.share

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import org.t1dy.core.GlucoseSource
import org.t1dy.core.SourceFailure
import org.t1dy.core.SourceId
import org.t1dy.core.SourceResult
import java.time.Duration
import kotlin.time.Duration.Companion.seconds

/** Reads the owner's readings from Dexcom Share. */
public class ShareSource(
    transport: Transport,
    private val account: ShareAccount,
) : GlucoseSource {
    override val id: SourceId = ID

    private class Session(
        val credentials: Credentials,
        val accountId: String,
        val sessionId: String,
    )

    private val api = ShareApi(transport)
    private val oneAtATime = Mutex()
    private var session: Session? = null

    /**
     * The fetch runs on when the caller stops, for example because the app is hidden. Otherwise a
     * rejection could get lost, and the next start would send the rejected login again.
     */
    override suspend fun latest(window: Duration): SourceResult {
        val ownScope = CoroutineScope(currentCoroutineContext().minusKey(Job))
        return ownScope.async { oneAtATime.withLock { fetch(window) } }.await()
    }

    private suspend fun fetch(window: Duration): SourceResult {
        val credentials = account.usableCredentials()
        if (credentials == null) {
            session = null
            return SourceResult.Failed(SourceFailure.LOGIN_FAILED)
        }
        return try {
            withinDeadline { read(credentials, window) }
        } catch (error: ShareException) {
            if (error.problem.isAboutLogin) {
                session = null
                account.markRejected(credentials)
            }
            SourceResult.Failed(error.problem.toFailure())
        }
    }

    /** Checks a login with Share and stores nothing. */
    public suspend fun check(credentials: Credentials): LoginResult =
        try {
            withinDeadline { newSession(credentials) }
            LoginResult.ACCEPTED
        } catch (error: ShareException) {
            error.problem.toLoginResult()
        }

    private suspend fun read(
        credentials: Credentials,
        window: Duration,
    ): SourceResult.Samples {
        val current = session?.takeIf { it.credentials == credentials } ?: newSession(credentials)
        session = current
        return try {
            api.readings(current.sessionId, window)
        } catch (error: ShareException) {
            // Share ends a session after about a day. One renewal is enough, more would be a loop.
            if (error.problem != ShareProblem.SESSION_ENDED) throw error
            session = null
            val renewed = Session(credentials, current.accountId, api.startSession(current.accountId, credentials.password))
            session = renewed
            api.readings(renewed.sessionId, window)
        }
    }

    private suspend fun newSession(credentials: Credentials): Session {
        val accountId = api.findAccount(credentials)
        return Session(credentials, accountId, api.startSession(accountId, credentials.password))
    }

    /** One limit for all requests of [work] together, with the DNS lookup and each connection try. */
    private suspend fun <T : Any> withinDeadline(work: suspend () -> T): T =
        withTimeoutOrNull(DEADLINE) { work() } ?: throw ShareException(ShareProblem.NO_ANSWER)

    private fun ShareProblem.toFailure() =
        when (this) {
            ShareProblem.WRONG_LOGIN, ShareProblem.LOCKED -> SourceFailure.LOGIN_FAILED
            ShareProblem.BUSY -> SourceFailure.BUSY
            ShareProblem.SESSION_ENDED, ShareProblem.SERVER -> SourceFailure.SOURCE_PROBLEM
            ShareProblem.NO_ANSWER -> SourceFailure.UNKNOWN
        }

    private fun ShareProblem.toLoginResult() =
        when (this) {
            ShareProblem.WRONG_LOGIN -> LoginResult.WRONG_LOGIN
            ShareProblem.LOCKED -> LoginResult.LOCKED
            ShareProblem.BUSY -> LoginResult.BUSY
            ShareProblem.SESSION_ENDED, ShareProblem.SERVER -> LoginResult.SHARE_PROBLEM
            ShareProblem.NO_ANSWER -> LoginResult.UNREACHABLE
        }

    public companion object {
        public val ID: SourceId = SourceId("dexcom-share")

        internal val DEADLINE = 30.seconds
    }
}
