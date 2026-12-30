package org.t1dy.share

/** An answer of the Share server. */
public class HttpAnswer(public val status: Int, public val body: String)

/** Sends one POST with a JSON body. Throws an [java.io.IOException] when no answer arrives in time. */
public fun interface Transport {
    public suspend fun post(endpoint: String, query: Map<String, String>, body: String): HttpAnswer
}
