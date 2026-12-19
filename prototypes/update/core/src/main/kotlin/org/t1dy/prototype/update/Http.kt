package org.t1dy.prototype.update

/** Plain HttpURLConnection GETs with manual redirects, so a Range header survives the redirect. */
class Http(val connectTimeoutMs: Int = 10_000, val readTimeoutMs: Int = 20_000)
