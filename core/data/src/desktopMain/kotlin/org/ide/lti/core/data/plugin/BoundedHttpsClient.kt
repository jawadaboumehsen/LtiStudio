/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.core.data.plugin

import kotlinx.coroutines.CancellationException
import org.ide.lti.core.domain.plugin.IndexFailure
import org.ide.lti.core.domain.plugin.PluginPackagePolicy
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI

internal sealed interface HttpsTextResult {
    data class Ok(val text: String) : HttpsTextResult
    data class NotFound(val failure: IndexFailure) : HttpsTextResult
    data class Failure(val reason: IndexFailure) : HttpsTextResult
}

internal class BoundedHttpsClient(private val connectionOpener: (URI) -> HttpURLConnection) {
    private sealed interface StepResult {
        data class Redirect(val nextUri: URI) : StepResult
        data class Done(val result: HttpsTextResult) : StepResult
    }

    @Suppress("ReturnCount")
    fun fetchText(initialUri: URI): HttpsTextResult {
        var currentUri = initialUri
        var redirects = 0
        while (redirects <= MAX_REDIRECTS) {
            when (val step = stepConnection(currentUri)) {
                is StepResult.Redirect -> {
                    redirects++
                    if (redirects > MAX_REDIRECTS) {
                        return HttpsTextResult.Failure(IndexFailure.Malformed("Too many redirects"))
                    }
                    currentUri = step.nextUri
                }

                is StepResult.Done -> return step.result
            }
        }
        return HttpsTextResult.Failure(IndexFailure.Malformed("Too many redirects"))
    }

    private fun stepConnection(currentUri: URI): StepResult {
        val conn = openConnectionOrNull(currentUri)
            ?: return StepResult.Done(HttpsTextResult.Failure(IndexFailure.Offline))
        return mapResponse(conn, currentUri)
    }

    private fun openConnectionOrNull(currentUri: URI): HttpURLConnection? = try {
        connectionOpener(currentUri).apply {
            instanceFollowRedirects = false
            requestMethod = "GET"
            setRequestProperty("User-Agent", "LtiStudio")
            if (currentUri.host.equals("api.github.com", ignoreCase = true)) {
                setRequestProperty("Accept", "application/vnd.github+json")
            }
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
        }
    } catch (_: IOException) {
        null
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    private fun mapResponse(conn: HttpURLConnection, currentUri: URI): StepResult = try {
        when (val code = conn.responseCode) {
            in REDIRECT_RANGE -> handleRedirect(conn, currentUri)

            in SUCCESS_RANGE -> StepResult.Done(handleSuccess(conn))

            HTTP_UNAUTHORIZED -> {
                conn.disconnect()
                StepResult.Done(HttpsTextResult.Failure(IndexFailure.Unauthenticated))
            }

            HTTP_FORBIDDEN -> handleForbidden(conn)

            HTTP_NOT_FOUND -> {
                conn.disconnect()
                StepResult.Done(HttpsTextResult.NotFound(IndexFailure.Malformed("HTTP 404")))
            }

            HTTP_TOO_MANY_REQUESTS -> {
                val retryAfter = conn.getHeaderField("Retry-After")?.trim()?.toLongOrNull()
                conn.disconnect()
                StepResult.Done(HttpsTextResult.Failure(IndexFailure.RateLimited(retryAfter)))
            }

            in HTTP_SERVER_ERROR_START..HTTP_SERVER_ERROR_END -> {
                conn.disconnect()
                StepResult.Done(HttpsTextResult.Failure(IndexFailure.ServerError(code)))
            }

            else -> {
                conn.disconnect()
                StepResult.Done(HttpsTextResult.Failure(IndexFailure.Malformed("HTTP $code")))
            }
        }
    } catch (_: IOException) {
        conn.disconnect()
        StepResult.Done(HttpsTextResult.Failure(IndexFailure.Offline))
    } catch (e: CancellationException) {
        conn.disconnect()
        throw e
    } catch (e: Exception) {
        conn.disconnect()
        StepResult.Done(HttpsTextResult.Failure(IndexFailure.Malformed(e.message ?: "Unknown error")))
    }

    private fun handleForbidden(conn: HttpURLConnection): StepResult {
        val remaining = conn.getHeaderField("X-RateLimit-Remaining")?.trim()
        val retryAfter = conn.getHeaderField("Retry-After")?.trim()?.toLongOrNull()
        conn.disconnect()
        val failure = if (remaining == "0") {
            IndexFailure.RateLimited(retryAfter)
        } else {
            IndexFailure.Unauthenticated
        }
        return StepResult.Done(HttpsTextResult.Failure(failure))
    }

    private fun handleRedirect(conn: HttpURLConnection, currentUri: URI): StepResult {
        val loc = conn.getHeaderField("Location")
        conn.disconnect()
        val nextUri = loc?.takeIf { it.isNotBlank() }?.let { runCatching { currentUri.resolve(it) }.getOrNull() }
        val failure = when {
            loc.isNullOrBlank() -> IndexFailure.Malformed("Redirect missing Location header")
            nextUri == null -> IndexFailure.Malformed("Invalid redirect URI: $loc")
            nextUri.scheme?.lowercase() != "https" || !nextUri.userInfo.isNullOrBlank() -> IndexFailure.InsecureSource
            else -> null
        }
        return if (failure != null) {
            StepResult.Done(HttpsTextResult.Failure(failure))
        } else {
            StepResult.Redirect(checkNotNull(nextUri))
        }
    }

    @Suppress("ReturnCount")
    private fun handleSuccess(conn: HttpURLConnection): HttpsTextResult {
        try {
            val maxBytes = PluginPackagePolicy.MANIFEST_MAX_BYTES
            if (conn.contentLengthLong > maxBytes) {
                return HttpsTextResult.Failure(IndexFailure.Malformed("index exceeds $maxBytes bytes"))
            }
            val text = readBoundedUtf8(conn.inputStream, maxBytes)
                ?: return HttpsTextResult.Failure(IndexFailure.Malformed("index exceeds $maxBytes bytes"))
            return HttpsTextResult.Ok(text)
        } finally {
            conn.disconnect()
        }
    }

    private fun readBoundedUtf8(input: InputStream, maxBytes: Long): String? {
        val buffer = ByteArray(PluginPackagePolicy.TRANSFER_CHUNK_BYTES.toInt())
        val baos = ByteArrayOutputStream()
        var totalBytes = 0L
        input.use { stream ->
            while (true) {
                val read = stream.read(buffer)
                if (read == -1) break
                totalBytes += read
                if (totalBytes > maxBytes) return null
                baos.write(buffer, 0, read)
            }
        }
        return baos.toString(Charsets.UTF_8)
    }

    private companion object {
        const val MAX_REDIRECTS = 5
        const val CONNECT_TIMEOUT_MS = 15000
        const val READ_TIMEOUT_MS = 30000
        const val HTTP_UNAUTHORIZED = 401
        const val HTTP_FORBIDDEN = 403
        const val HTTP_NOT_FOUND = 404
        const val HTTP_TOO_MANY_REQUESTS = 429
        const val HTTP_SERVER_ERROR_START = 500
        const val HTTP_SERVER_ERROR_END = 599
        val REDIRECT_RANGE = 300..399
        val SUCCESS_RANGE = 200..299
    }
}
