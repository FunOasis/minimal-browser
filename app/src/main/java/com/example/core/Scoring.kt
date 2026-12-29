package com.example.core

import java.net.URI
import java.net.URLEncoder
import java.util.Locale

object Scoring {
    fun prettyHost(url: String): String {
        if (url.isEmpty() || url.startsWith("minimal://")) return ""
        return try {
            URI(url).host?.lowercase()?.removePrefix("www.") ?: ""
        } catch (_: Exception) {
            ""
        }
    }

    fun normalizeHostInput(input: String): String {
        var h = input.trim().lowercase()
        if (h.contains("://")) h = h.substringAfter("://")
        h = h.split('/', '?', '#')[0].substringBefore(':')
        return h.removePrefix("www.")
    }

    fun displayUrl(url: String): String =
        if (url.startsWith("minimal://")) "" else url

    fun isSafeHttpUrl(raw: String?): Boolean {
        if (raw.isNullOrBlank()) return false
        return try {
            val u = URI(raw.trim())
            val scheme = u.scheme?.lowercase()
            (scheme == "http" || scheme == "https") && !u.host.isNullOrBlank()
        } catch (_: Exception) {
            false
        }
    }

    fun normalizeUrlInput(input: String): String {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return HOME_URL
        if (trimmed.equals(HOME_URL, ignoreCase = true)) return HOME_URL
        if (Regex("^https?://", RegexOption.IGNORE_CASE).containsMatchIn(trimmed)) return trimmed
        if (trimmed.contains(' ') || !trimmed.contains('.')) {
            val encoded = URLEncoder.encode(trimmed, "UTF-8")
            return "https://search.brave.com/search?q=$encoded"
        }
        return "https://$trimmed"
    }

    fun mobileSubdomainParent(host: String): String? {
        if (!host.startsWith("m.")) return null
        val parent = host.substring(2)
        return if (parent.contains('.')) parent else null
    }

    fun hostInList(host: String, list: List<String>): Boolean {
        var cur = host.trim().lowercase().removePrefix("www.")
        if (cur.isEmpty() || list.isEmpty()) return false
        val set = list.map { it.trim().lowercase() }.toHashSet()
        while (cur.isNotEmpty()) {
            if (cur in set) return true
            val dot = cur.indexOf('.')
            if (dot < 0) break
            cur = cur.substring(dot + 1)
        }
        return false
    }

    fun shouldFreezeTab(
        isActive: Boolean,
        isBackgrounded: Boolean,
        lastUsedAt: Long,
        now: Long,
        freezeIdleForegroundMinutes: Int,
        freezeIdleBackgroundMinutes: Int
    ): Boolean {
        val minutes = if (isBackgrounded) freezeIdleBackgroundMinutes else freezeIdleForegroundMinutes
        if (minutes <= 0) return false
        if (isActive && !isBackgrounded) return false
        return now - lastUsedAt >= minutes * 60_000L
    }

    /**
     * Exact TLD-excluding match scoring for address-bar autocomplete suggestions.
     * Lower score is better; -1 means no match.
     */
    fun scoreMatch(entry: HistoryEntry, rawQuery: String): Int {
        val q = rawQuery.trim().lowercase()
        if (q.isEmpty()) return -1
        val url = entry.url.lowercase()
        val title = entry.title.lowercase()

        val looksLikeUrl = q.contains("://") || (q.length >= 4 && q.contains('.'))
        if (looksLikeUrl) {
            val urlNoScheme = if (url.contains("://")) url.substringAfter("://") else url
            if (url == q || urlNoScheme == q) return 0
            if (url.startsWith(q) || urlNoScheme.startsWith(q)) return 1
            if (url.contains(q)) return 2
            return -1
        }

        val host = try {
            URI(url).host?.lowercase() ?: return -1
        } catch (_: Exception) {
            return -1
        }
        if (host.isEmpty()) return -1

        val labels = host.split('.')
        val nonTldLabels = if (labels.size > 1) labels.dropLast(1) else labels

        if (nonTldLabels.any { it.isNotEmpty() && it.startsWith(q) }) return 0
        if (host.startsWith(q)) return 1

        val urlNoScheme = if (url.contains("://")) url.substringAfter("://") else url
        val slashIdx = urlNoScheme.indexOf('/')
        if (slashIdx >= 0) {
            val path = urlNoScheme.substring(slashIdx)
            if (path.split('/', '?', '&', '=', '#', ';').any { it.isNotEmpty() && it.startsWith(q) }) return 2
        }

        if (title.isNotEmpty() && title.startsWith(q)) return 3
        if (title.split(Regex("[\\s\\-_/.:,()\\[\\]|]+")).any { it.isNotEmpty() && it.startsWith(q) }) return 3

        if (nonTldLabels.any { it.isNotEmpty() && it.contains(q) }) return 4

        if (slashIdx >= 0 && urlNoScheme.substring(slashIdx).contains(q)) return 5
        if (title.contains(q)) return 6

        return -1
    }

    fun getSuggestions(entries: List<HistoryEntry>, query: String, limit: Int = 6): List<HistoryEntry> {
        val q = query.trim().lowercase()
        if (q.isEmpty() || entries.isEmpty()) return emptyList()
        val scored = ArrayList<Pair<HistoryEntry, Int>>()
        for (entry in entries) {
            val score = scoreMatch(entry, q)
            if (score >= 0) scored.add(entry to score)
        }
        if (scored.isEmpty()) return emptyList()

        val prefix = scored.filter { it.second <= 3 }
        val pool = if (prefix.isNotEmpty()) prefix else scored
        return pool.sortedWith(
            compareBy<Pair<HistoryEntry, Int>> { it.second }
                .thenByDescending { it.first.lastVisited }
                .thenByDescending { it.first.visitCount }
        ).take(limit).map { it.first }
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val mb = bytes.toDouble() / (1024.0 * 1024.0)
        if (bytes >= 1024L * 1024L) {
            return if (bytes >= 10L * 1024L * 1024L) {
                String.format(Locale.US, "%.0f MB", mb)
            } else {
                String.format(Locale.US, "%.1f MB", mb)
            }
        }
        if (bytes >= 1024L) return "${Math.round(bytes / 1024.0)} KB"
        return "$bytes B"
    }

    fun formatAge(ms: Long, now: Long = System.currentTimeMillis()): String {
        if (ms <= 0L) return "never"
        val diff = now - ms
        if (diff < 0L) return "just now"
        val mins = diff / 60_000L
        if (mins < 1L) return "just now"
        if (mins < 60L) return "${mins}m ago"
        val hours = mins / 60L
        if (hours < 24L) return "${hours}h ago"
        val days = hours / 24L
        return "${days}d ago"
    }

    fun sanitizeFilename(name: String): String {
        var s = name.replace('/', '_').replace('\\', '_').trim().trimEnd('.')
        if (s.isEmpty() || s == "." || s == "..") s = "download"
        if (s.length > 180) {
            val dot = s.lastIndexOf('.')
            if (dot > 0) {
                val ext = s.substring(dot + 1)
                val keep = maxOf(1, 180 - ext.length - 1)
                s = "${s.substring(0, keep)}.$ext"
            } else {
                s = s.substring(0, 180)
            }
        }
        return s
    }
}
