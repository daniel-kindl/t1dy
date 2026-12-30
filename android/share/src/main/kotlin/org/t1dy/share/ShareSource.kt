package org.t1dy.share

import java.time.Duration
import org.t1dy.core.GlucoseSource
import org.t1dy.core.SourceId
import org.t1dy.core.SourceResult

/** Reads the owner's readings from Dexcom Share. */
public class ShareSource(private val transport: Transport, private val account: ShareAccount) : GlucoseSource {
    override val id: SourceId = ID

    override suspend fun latest(window: Duration): SourceResult = TODO()

    /** Checks a login with Share and stores nothing. */
    public suspend fun check(credentials: Credentials): LoginResult = TODO()

    public companion object {
        public val ID: SourceId = SourceId("dexcom-share")
    }
}
