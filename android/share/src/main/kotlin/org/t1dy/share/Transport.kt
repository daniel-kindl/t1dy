package org.t1dy.share

import java.time.Instant

/** An answer of the Share server. [date] is the time in its header. */
public class HttpAnswer(
    public val status: Int,
    public val body: String,
    public val date: Instant? = null,
)

/** Sends one POST with a JSON body. Throws an [java.io.IOException] when no answer arrives in time. */
public fun interface Transport {
    public suspend fun post(
        endpoint: String,
        query: Map<String, String>,
        body: String,
    ): HttpAnswer
}
