package com.example.data

import com.example.core.Scoring
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URI

sealed class FetchListResult {
    data class Ok(
        val body: String,
        val byteSize: Long,
        val etag: String?,
        val lastModified: String?
    ) : FetchListResult()

    data class NotModified(
        val etag: String?,
        val lastModified: String?
    ) : FetchListResult()

    data class Error(val message: String) : FetchListResult()
}

/**
 * Safely fetches user-opted-in blocklist and cosmetic subscription lists with:
 *  - strict http/https scheme validation
 *  - loopback/private/link-local IP blocking
 *  - manual redirect hop validation (max 5 hops)
 *  - size cap (18 MB)
 *  - ETag / If-Modified-Since conditional GET support
 */
object ListFetcher {
    private const val MAX_BYTES = 18 * 1024 * 1024
    private const val MAX_REDIRECTS = 5
    private const val CONNECT_TIMEOUT_MS = 12_000
    private const val READ_TIMEOUT_MS = 25_000

    private fun isPublicUrl(url: String): Boolean {
        if (!Scoring.isSafeHttpUrl(url)) return false
        return try {
            val host = URI(url).host?.lowercase() ?: return false
            if (host == "localhost" || host.endsWith(".local")) return false
            val addresses = InetAddress.getAllByName(host)
            addresses.all { addr ->
                !addr.isLoopbackAddress &&
                    !addr.isSiteLocalAddress &&
                    !addr.isLinkLocalAddress &&
                    !addr.isAnyLocalAddress &&
                    !addr.isMulticastAddress
            }
        } catch (_: Exception) {
            false
        }
    }

    suspend fun fetchList(
        url: String,
        etag: String? = null,
        lastModified: String? = null
    ): FetchListResult = withContext(Dispatchers.IO) {
        var current = url.trim()
        if (!isPublicUrl(current)) {
            return@withContext FetchListResult.Error("Invalid or blocked URL")
        }

        for (hop in 0..MAX_REDIRECTS) {
            var conn: HttpURLConnection? = null
            try {
                conn = (URI(current).toURL().openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                    requestMethod = "GET"
                    setRequestProperty("User-Agent", "MinimalBrowser/1.0 (Android)")
                    setRequestProperty("Accept", "text/plain,*/*;q=0.5")
                    if (!etag.isNullOrBlank()) setRequestProperty("If-None-Match", etag)
                    if (!lastModified.isNullOrBlank()) setRequestProperty("If-Modified-Since", lastModified)
                }

                val code = conn.responseCode
                if (code in 300..399) {
                    val loc = conn.getHeaderField("Location")
                        ?: return@withContext FetchListResult.Error("Redirect missing location")
                    val resolved = URI(current).resolve(loc).toString()
                    if (!isPublicUrl(resolved)) {
                        return@withContext FetchListResult.Error("Redirect blocked")
                    }
                    current = resolved
                    continue
                }

                val newEtag = conn.getHeaderField("ETag") ?: etag
                val newLastMod = conn.getHeaderField("Last-Modified") ?: lastModified

                if (code == HttpURLConnection.HTTP_NOT_MODIFIED) {
                    return@withContext FetchListResult.NotModified(newEtag, newLastMod)
                }
                if (code !in 200..299) {
                    return@withContext FetchListResult.Error("HTTP $code")
                }

                val out = ByteArrayOutputStream()
                val buf = ByteArray(16 * 1024)
                var total = 0L
                conn.inputStream.use { input ->
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        total += n
                        if (total > MAX_BYTES) {
                            return@withContext FetchListResult.Error("List exceeds 18 MB limit")
                        }
                        out.write(buf, 0, n)
                    }
                }
                val text = out.toString(Charsets.UTF_8.name())
                return@withContext FetchListResult.Ok(text, total, newEtag, newLastMod)
            } catch (e: Exception) {
                return@withContext FetchListResult.Error(e.message?.take(80) ?: "Network error")
            } finally {
                conn?.disconnect()
            }
        }
        FetchListResult.Error("Too many redirects")
    }
}
