package org.t1dy.prototype.share

import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse.BodyHandlers
import java.time.Duration

/** The live transport. The query holds the session ID, so the URL is never logged. */
class HttpTransport(private val baseUrl: String) : Transport {
    private val http: HttpClient = HttpClient.newBuilder().connectTimeout(TIMEOUT).build()

    override fun post(endpoint: String, query: Map<String, String>, body: String): HttpResponse {
        val queryText = query.entries.joinToString("&") { (key, value) -> "${encode(key)}=${encode(value)}" }
        val uri = URI.create(baseUrl + endpoint + if (queryText.isEmpty()) "" else "?$queryText")
        val request = HttpRequest.newBuilder(uri)
            .timeout(TIMEOUT)
            .header("Content-Type", "application/json")
            .header("Accept", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body))
            .build()
        val response = http.send(request, BodyHandlers.ofString())
        return HttpResponse(response.statusCode(), response.body())
    }

    private companion object {
        val TIMEOUT: Duration = Duration.ofSeconds(30)
        fun encode(text: String): String = URLEncoder.encode(text, Charsets.UTF_8)
    }
}
