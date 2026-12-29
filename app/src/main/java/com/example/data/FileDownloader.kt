package com.example.data

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.example.core.DownloadEntry
import com.example.core.DownloadStatus
import com.example.core.Scoring
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.util.concurrent.ConcurrentHashMap

/**
 * Zero-permission file downloader writing to MediaStore Downloads (API 29+)
 * or app-specific external Downloads (API 24-28), with progress & cancellation.
 */
class FileDownloader(private val context: Context) {
    private val activeJobs = ConcurrentHashMap<Long, Job>()

    fun registerJob(id: Long, job: Job) {
        activeJobs[id] = job
    }

    fun cancel(id: Long) {
        activeJobs.remove(id)?.cancel()
    }

    suspend fun download(
        entry: DownloadEntry,
        onProgress: (DownloadEntry) -> Unit
    ): DownloadEntry = withContext(Dispatchers.IO) {
        if (!Scoring.isSafeHttpUrl(entry.url)) {
            return@withContext entry.copy(status = DownloadStatus.FAILED, error = "Unsupported URL")
        }

        val safeName = Scoring.sanitizeFilename(entry.name)
        val mime = entry.mime.ifBlank { "application/octet-stream" }
        var conn: HttpURLConnection? = null
        var outputStream: OutputStream? = null
        var localPath: String? = null
        var mediaUri: android.net.Uri? = null

        try {
            var currentUrl = entry.url
            var redirects = 0
            while (redirects < 5) {
                conn = (URI(currentUrl).toURL().openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    connectTimeout = 15_000
                    readTimeout = 30_000
                    setRequestProperty("User-Agent", "MinimalBrowser/1.0 (Android)")
                }
                val code = conn.responseCode
                if (code in 300..399) {
                    val loc = conn.getHeaderField("Location") ?: error("Redirect missing location")
                    currentUrl = URI(currentUrl).resolve(loc).toString()
                    if (!Scoring.isSafeHttpUrl(currentUrl)) error("Blocked redirect scheme")
                    conn.disconnect()
                    redirects++
                    continue
                }
                if (code !in 200..299) {
                    return@withContext entry.copy(status = DownloadStatus.FAILED, error = "HTTP $code")
                }
                break
            }

            val connection = conn ?: error("Connection failed")
            val totalSize = connection.contentLengthLong.takeIf { it > 0L } ?: -1L
            val resolvedMime = connection.contentType?.substringBefore(';')?.trim()?.ifBlank { mime } ?: mime

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, safeName)
                    put(MediaStore.Downloads.MIME_TYPE, resolvedMime)
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                mediaUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: error("Could not create download file")
                outputStream = resolver.openOutputStream(mediaUri) ?: error("Could not open output stream")
                localPath = mediaUri.toString()
            } else {
                val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
                dir.mkdirs()
                val file = File(dir, safeName)
                outputStream = FileOutputStream(file)
                localPath = file.absolutePath
            }

            var downloaded = 0L
            var lastReportedPct = -1
            val buf = ByteArray(16 * 1024)

            connection.inputStream.use { input ->
                outputStream.use { out ->
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buf)
                        if (read <= 0) break
                        out.write(buf, 0, read)
                        downloaded += read
                        if (totalSize > 0L) {
                            val pct = ((downloaded * 100L) / totalSize).toInt().coerceIn(0, 100)
                            if (pct != lastReportedPct && (pct == 100 || pct - lastReportedPct >= 5)) {
                                lastReportedPct = pct
                                onProgress(
                                    entry.copy(
                                        status = DownloadStatus.RUNNING,
                                        progress = pct,
                                        size = downloaded
                                    )
                                )
                            }
                        }
                    }
                    out.flush()
                }
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && mediaUri != null) {
                val done = ContentValues().apply {
                    put(MediaStore.Downloads.IS_PENDING, 0)
                }
                context.contentResolver.update(mediaUri, done, null, null)
            }

            entry.copy(
                name = safeName,
                mime = resolvedMime,
                size = downloaded,
                status = DownloadStatus.COMPLETED,
                progress = 100,
                error = null,
                localPath = localPath
            )
        } catch (ce: CancellationException) {
            cleanupPartial(mediaUri, localPath)
            throw ce
        } catch (e: Exception) {
            cleanupPartial(mediaUri, localPath)
            entry.copy(
                status = DownloadStatus.FAILED,
                error = e.message?.take(60) ?: "Download failed"
            )
        } finally {
            activeJobs.remove(entry.id)
            conn?.disconnect()
        }
    }

    private fun cleanupPartial(mediaUri: android.net.Uri?, localPath: String?) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && mediaUri != null) {
                context.contentResolver.delete(mediaUri, null, null)
            } else if (!localPath.isNullOrBlank()) {
                File(localPath).delete()
            }
        }
    }
}
