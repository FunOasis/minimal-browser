package com.example.core

import kotlinx.serialization.Serializable
import java.net.URI
import java.util.concurrent.ConcurrentHashMap

@Serializable
data class DomainScopedRule(
    val host: String,
    val thirdPartyOnly: Boolean = false,
    val firstPartyOnly: Boolean = false,
    val includeDomains: List<String> = emptyList(),
    val excludeDomains: List<String> = emptyList()
)

@Serializable
data class ParsedSubscriptionList(
    val hosts: List<String> = emptyList(),
    val thirdPartyHosts: List<String> = emptyList(),
    val scopedBlocks: List<DomainScopedRule> = emptyList(),
    val allowHosts: List<String> = emptyList(),
    val scopedAllows: List<DomainScopedRule> = emptyList()
)

object AdBlockParser {
    private val COSMETIC_MARKERS = arrayOf("##", "#@#", "#?#", "#$#", "#%#", "#@?#", "#@$#", "#@%#")
    private val VALID_HOST_RE = Regex("^(?=.{1,253}$)(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z]{2,63}$")
    private val IGNORED_HOSTS = setOf(
        "localhost", "localhost.localdomain", "local", "broadcasthost",
        "ip6-localhost", "ip6-loopback", "ip6-localnet", "ip6-mcastprefix",
        "ip6-allnodes", "ip6-allrouters", "ip6-allhosts",
        "0.0.0.0", "127.0.0.1", "255.255.255.255"
    )
    private val TWO_PART_TLDS = setOf(
        "co.uk", "org.uk", "ac.uk", "com.au", "co.jp", "com.br", "co.in", "net.au"
    )
    private val SUPPORTED_NETWORK_TOKENS = setOf(
        "important", "all", "document", "subdocument", "script", "image",
        "stylesheet", "xmlhttprequest", "xhr", "ping", "media", "object", "font", "other"
    )

    private fun isCosmeticLine(line: String): Boolean = COSMETIC_MARKERS.any { line.contains(it) }

    fun isValidHostname(raw: String): Boolean {
        val h = raw.trim().lowercase()
        if (h.isEmpty() || h in IGNORED_HOSTS) return false
        return VALID_HOST_RE.matches(h)
    }

    internal fun normalizeHost(raw: String): String =
        raw.trim().lowercase().removePrefix("www.")

    internal fun matchesHostSuffix(host: String, target: String): Boolean =
        host.isNotEmpty() && target.isNotEmpty() && (host == target || host.endsWith(".$target"))

    internal fun isSameSite(reqHost: String, pageHost: String): Boolean {
        val a = normalizeHost(reqHost)
        val b = normalizeHost(pageHost)
        if (a.isEmpty() || b.isEmpty()) return false
        if (a == b) return true
        val partsA = a.split('.')
        val partsB = b.split('.')
        if (partsA.size >= 2 && partsB.size >= 2) {
            val tailA = partsA.takeLast(2).joinToString(".")
            val tailB = partsB.takeLast(2).joinToString(".")
            val takeA = if (tailA in TWO_PART_TLDS && partsA.size >= 3) partsA.takeLast(3).joinToString(".") else tailA
            val takeB = if (tailB in TWO_PART_TLDS && partsB.size >= 3) partsB.takeLast(3).joinToString(".") else tailB
            return takeA == takeB
        }
        return false
    }

    private data class ParsedOptions(
        val thirdPartyOnly: Boolean,
        val firstPartyOnly: Boolean,
        val includeDomains: List<String>,
        val excludeDomains: List<String>,
        val unsupported: Boolean
    )

    private fun parseRuleOptions(optStr: String): ParsedOptions {
        var thirdPartyOnly = false
        var firstPartyOnly = false
        val includeDomains = mutableListOf<String>()
        val excludeDomains = mutableListOf<String>()

        for (rawTok in optStr.split(',')) {
            val tok = rawTok.trim().lowercase()
            if (tok.isEmpty()) continue
            when {
                tok == "third-party" || tok == "3p" -> thirdPartyOnly = true
                tok == "~third-party" || tok == "first-party" || tok == "1p" || tok == "~3p" -> firstPartyOnly = true
                tok.startsWith("domain=") -> {
                    for (dRaw in tok.substring(7).split('|')) {
                        val neg = dRaw.startsWith('~')
                        val clean = normalizeHost(if (neg) dRaw.substring(1) else dRaw)
                        if (!isValidHostname(clean)) continue
                        if (neg) excludeDomains.add(clean) else includeDomains.add(clean)
                    }
                }
                tok in SUPPORTED_NETWORK_TOKENS -> Unit
                tok == "badfilter" || tok.startsWith("redirect") || tok.startsWith("csp") || tok.startsWith("removeparam") -> {
                    return ParsedOptions(thirdPartyOnly, firstPartyOnly, includeDomains, excludeDomains, true)
                }
            }
        }
        return ParsedOptions(thirdPartyOnly, firstPartyOnly, includeDomains, excludeDomains, false)
    }

    fun parseSubscriptionList(text: String): ParsedSubscriptionList {
        if (text.isEmpty()) return ParsedSubscriptionList()
        val hosts = HashSet<String>()
        val thirdPartyHosts = HashSet<String>()
        val scopedBlocks = ArrayList<DomainScopedRule>()
        val allowHosts = HashSet<String>()
        val scopedAllows = ArrayList<DomainScopedRule>()

        for (raw in text.lineSequence()) {
            var line = raw.trim()
            if (line.isEmpty() || line.startsWith('#') || line.startsWith('!') || line.startsWith('[')) continue
            if (isCosmeticLine(line)) continue

            val hashPos = line.indexOf('#')
            if (hashPos > 0) line = line.substring(0, hashPos).trim()
            if (line.isEmpty()) continue

            val isAllow = line.startsWith("@@")
            if (isAllow) line = line.substring(2).trim()

            if (line.startsWith("||")) {
                var body = line.substring(2)
                var optStr = ""
                val dollarIdx = body.indexOf('$')
                if (dollarIdx >= 0) {
                    optStr = body.substring(dollarIdx + 1)
                    body = body.substring(0, dollarIdx)
                }
                val cut = body.indexOfFirst { it == '^' || it == '/' || it == ':' }
                val pathAfter = if (cut >= 0) body.substring(cut) else ""
                val host = (if (cut >= 0) body.substring(0, cut) else body).trim().lowercase()
                if (!isValidHostname(host)) continue
                if (pathAfter.startsWith('/') && pathAfter.length > 1) continue

                val opts = if (optStr.isNotEmpty()) parseRuleOptions(optStr) else ParsedOptions(false, false, emptyList(), emptyList(), false)
                if (opts.unsupported) continue

                val hasDomainScope = opts.includeDomains.isNotEmpty() || opts.excludeDomains.isNotEmpty()
                when {
                    isAllow -> {
                        if (!hasDomainScope && !opts.thirdPartyOnly && !opts.firstPartyOnly) {
                            allowHosts.add(host)
                        } else if (scopedAllows.size < 25_000) {
                            scopedAllows.add(
                                DomainScopedRule(host, opts.thirdPartyOnly, opts.firstPartyOnly, opts.includeDomains, opts.excludeDomains)
                            )
                        }
                    }
                    !hasDomainScope && !opts.thirdPartyOnly && !opts.firstPartyOnly -> hosts.add(host)
                    !hasDomainScope && opts.thirdPartyOnly && !opts.firstPartyOnly -> thirdPartyHosts.add(host)
                    scopedBlocks.size < 25_000 -> scopedBlocks.add(
                        DomainScopedRule(host, opts.thirdPartyOnly, opts.firstPartyOnly, opts.includeDomains, opts.excludeDomains)
                    )
                }
                continue
            }

            if (isAllow) continue

            val parts = line.split(Regex("\\s+"))
            val candidate = (if (parts.size >= 2) parts[1] else parts[0]).lowercase()
            if (parts.size >= 2 && parts[0] !in setOf("0.0.0.0", "127.0.0.1", "::", "::1")) continue
            if (!isValidHostname(candidate)) continue
            hosts.add(candidate)
        }

        return ParsedSubscriptionList(
            hosts = hosts.toList(),
            thirdPartyHosts = thirdPartyHosts.toList(),
            scopedBlocks = scopedBlocks,
            allowHosts = allowHosts.toList(),
            scopedAllows = scopedAllows
        )
    }

    fun parseCustomHosts(text: String): Set<String> {
        val out = HashSet<String>()
        if (text.isEmpty()) return out
        for (raw in text.lineSequence()) {
            var t = raw.trim()
            if (t.isEmpty() || t.startsWith('#') || t.startsWith('!')) continue
            if (isCosmeticLine(t)) continue
            val hashPos = t.indexOf('#')
            if (hashPos > 0) t = t.substring(0, hashPos).trim()
            val parts = t.split(Regex("\\s+"))
            val host = (if (parts.size >= 2) parts[1] else parts[0]).lowercase()
            if (isValidHostname(host)) out.add(host)
        }
        return out
    }

    fun parseCustomPatterns(text: String): List<String> {
        if (text.isEmpty()) return emptyList()
        val out = LinkedHashSet<String>()
        for (raw in text.lineSequence()) {
            val t = raw.trim().lowercase()
            if (t.isEmpty() || t.startsWith('#') || t.startsWith('!') || t.startsWith("@@")) continue
            out.add(t)
        }
        return out.toList()
    }

    fun parseCustomExceptions(text: String): List<String> {
        if (text.isEmpty()) return emptyList()
        val out = LinkedHashSet<String>()
        for (raw in text.lineSequence()) {
            var t = raw.trim().lowercase()
            if (t.isEmpty() || t.startsWith('#') || t.startsWith('!') || !t.startsWith("@@")) continue
            t = t.substring(2).trim()
            if (t.startsWith("||")) t = t.substring(2)
            if (t.startsWith('|')) t = t.substring(1)
            if (t.endsWith('^') || t.endsWith('|')) t = t.substring(0, t.length - 1)
            if (t.isNotEmpty()) out.add(t)
        }
        return out.toList()
    }

    internal fun extractHost(url: String): String? {
        return try {
            URI(url).host?.lowercase()?.takeIf { it.isNotEmpty() }
        } catch (_: Exception) {
            val afterScheme = if (url.contains("://")) url.substringAfter("://") else url
            val host = afterScheme.split('/', '?', '#')[0].substringBefore(':').trim().lowercase()
            if (host.isEmpty() || !host.contains('.') || host.contains(' ')) null else host
        }
    }

    internal fun matchesScopedRule(rule: DomainScopedRule, reqHost: String, pageHost: String): Boolean {
        if (!matchesHostSuffix(reqHost, rule.host)) return false
        val pHost = normalizeHost(pageHost)
        if (rule.thirdPartyOnly) {
            if (pHost.isEmpty() || isSameSite(reqHost, pHost)) return false
        }
        if (rule.firstPartyOnly) {
            if (pHost.isEmpty() || !isSameSite(reqHost, pHost)) return false
        }
        if (rule.includeDomains.isNotEmpty()) {
            if (pHost.isEmpty() || rule.includeDomains.none { matchesHostSuffix(pHost, it) }) return false
        }
        if (rule.excludeDomains.isNotEmpty() && pHost.isNotEmpty()) {
            if (rule.excludeDomains.any { matchesHostSuffix(pHost, it) }) return false
        }
        return true
    }
}

class AdBlockerEngine {
    @Volatile private var snapshot = EngineSnapshot.EMPTY
    private val cache = ConcurrentHashMap<String, Boolean>()
    private val cacheLimit = 4000

    private data class EngineSnapshot(
        val hostSet: HostSet,
        val thirdPartyHostSet: HostSet,
        val allowHostSet: HostSet,
        val scopedBlocksByHost: Map<String, List<DomainScopedRule>>,
        val scopedAllows: List<DomainScopedRule>,
        val patterns: List<String>,
        val exceptions: List<String>,
        val disabledHosts: Set<String>,
        val hostCount: Int,
        val scopedBlockCount: Int
    ) {
        companion object {
            val EMPTY = EngineSnapshot(
                HostSet.EMPTY, HostSet.EMPTY, HostSet.EMPTY,
                emptyMap(), emptyList(), emptyList(), emptyList(),
                emptySet(), 0, 0
            )
        }
    }

    fun update(
        subscriptionHosts: Iterable<String>,
        thirdPartyHosts: Iterable<String> = emptyList(),
        allowHosts: Iterable<String> = emptyList(),
        scopedBlocks: List<DomainScopedRule> = emptyList(),
        scopedAllows: List<DomainScopedRule> = emptyList(),
        customBlocklist: String,
        customFilters: String,
        disabledHosts: Iterable<String>
    ) {
        val mergedHosts = HashSet<String>()
        subscriptionHosts.forEach { if (it.isNotEmpty()) mergedHosts.add(it.lowercase()) }
        mergedHosts.addAll(AdBlockParser.parseCustomHosts(customBlocklist))

        val hostSet = HostSet.from(mergedHosts)
        val thirdPartySet = HostSet.from(thirdPartyHosts)
        val allowSet = HostSet.from(allowHosts)

        val scopedMap = HashMap<String, MutableList<DomainScopedRule>>()
        for (r in scopedBlocks) {
            scopedMap.getOrPut(r.host) { mutableListOf() }.add(r)
        }

        val disabledSet = disabledHosts.map { AdBlockParser.normalizeHost(it) }.filter { it.isNotEmpty() }.toSet()
        val patterns = AdBlockParser.parseCustomPatterns(customFilters)
        val exceptions = AdBlockParser.parseCustomExceptions(customFilters)

        snapshot = EngineSnapshot(
            hostSet = hostSet,
            thirdPartyHostSet = thirdPartySet,
            allowHostSet = allowSet,
            scopedBlocksByHost = scopedMap,
            scopedAllows = scopedAllows.toList(),
            patterns = patterns,
            exceptions = exceptions,
            disabledHosts = disabledSet,
            hostCount = hostSet.size + thirdPartySet.size + scopedBlocks.size,
            scopedBlockCount = scopedBlocks.size
        )
        cache.clear()
    }

    fun setDisabledHosts(hosts: Iterable<String>) {
        val disabledSet = hosts.map { AdBlockParser.normalizeHost(it) }.filter { it.isNotEmpty() }.toSet()
        snapshot = snapshot.copy(disabledHosts = disabledSet)
        cache.clear()
    }

    fun setCustomFilters(customFilters: String) {
        snapshot = snapshot.copy(
            patterns = AdBlockParser.parseCustomPatterns(customFilters),
            exceptions = AdBlockParser.parseCustomExceptions(customFilters)
        )
        cache.clear()
    }

    fun isHostDisabled(host: String): Boolean {
        val s = snapshot
        var cur = AdBlockParser.normalizeHost(host)
        if (cur.isEmpty() || s.disabledHosts.isEmpty()) return false
        while (cur.isNotEmpty()) {
            if (cur in s.disabledHosts) return true
            val dot = cur.indexOf('.')
            if (dot < 0) break
            cur = cur.substring(dot + 1)
        }
        return false
    }

    fun isBlocked(url: String, pageHost: String? = null): Boolean {
        if (url.isEmpty()) return false
        val s = snapshot
        val pHost = pageHost?.let { AdBlockParser.normalizeHost(it) } ?: ""
        if (pHost.isNotEmpty() && isHostDisabled(pHost)) return false

        val lower = url.lowercase()
        val cacheKey = "$pHost\u0000$lower"
        cache[cacheKey]?.let { return it }

        val host = AdBlockParser.extractHost(lower)
        val blocked = when {
            s.exceptions.any { lower.contains(it) } -> false
            host != null && s.allowHostSet.matches(host) -> false
            host != null && s.scopedAllows.any { AdBlockParser.matchesScopedRule(it, host, pHost) } -> false
            host != null && s.hostSet.matches(host) -> true
            host != null && pHost.isNotEmpty() && s.thirdPartyHostSet.matches(host) && !AdBlockParser.isSameSite(host, pHost) -> true
            host != null && matchesAnyScopedBlock(s, host, pHost) -> true
            s.patterns.any { lower.contains(it) } -> true
            else -> false
        }

        if (cache.size >= cacheLimit) cache.clear()
        cache[cacheKey] = blocked
        return blocked
    }

    private fun matchesAnyScopedBlock(s: EngineSnapshot, reqHost: String, pageHost: String): Boolean {
        if (s.scopedBlocksByHost.isEmpty()) return false
        var cur = AdBlockParser.normalizeHost(reqHost)
        while (cur.isNotEmpty()) {
            val rules = s.scopedBlocksByHost[cur]
            if (rules != null && rules.any { AdBlockParser.matchesScopedRule(it, reqHost, pageHost) }) {
                return true
            }
            val dot = cur.indexOf('.')
            if (dot < 0) break
            cur = cur.substring(dot + 1)
        }
        return false
    }

    fun stats(cosmeticCount: Int = 0): FilterStats {
        val s = snapshot
        return FilterStats(
            hosts = s.hostCount,
            thirdPartyHosts = s.thirdPartyHostSet.size,
            allowHosts = s.allowHostSet.size + s.scopedAllows.size,
            patterns = s.patterns.size,
            exceptions = s.exceptions.size,
            cosmetics = cosmeticCount
        )
    }
}
