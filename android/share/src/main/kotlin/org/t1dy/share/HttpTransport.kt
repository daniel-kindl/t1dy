package org.t1dy.share

/** Talks to the Share server outside the US. */
public class HttpTransport : Transport {
    override suspend fun post(endpoint: String, query: Map<String, String>, body: String): HttpAnswer = TODO()
}
