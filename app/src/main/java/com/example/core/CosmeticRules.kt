package com.example.core

import java.net.URI

/**
 * EasyList cosmetic filter rule parser and CSS injector store.
 * Supports ## / #@# rules, generic rules, domain rules, negative domains (~domain##sel),
 * and strict selector safety checks. Drops procedural rules cleanly.
 */
class CosmeticRules private constructor(
    private val generic: List<String>,
    private val byDomain: Map<String, List<String>>,
    private val exceptionsByDomain: Map<String, Set<String>>,
    val genericCount: Int,
    val domainCount: Int,
    val domainKeys: Int
) {
    val totalCount: Int get() = genericCount + domainCount

    fun selectorsFor(url: String): List<String> {
        val host = hostOf(url) ?: return generic
        if (byDomain.isEmpty() && exceptionsByDomain.isEmpty()) return generic

        val out = LinkedHashSet<String>(generic)
        val suffixes = suffixesOf(host)
        for (s in suffixes) {
            byDomain[s]?.let { out.addAll(it) }
        }
        for (s in suffixes) {
            exceptionsByDomain[s]?.let { out.removeAll(it) }
        }
        return out.toList()
    }

    fun cssFor(url: String): String {
        val selectors = selectorsFor(url)
        if (selectors.isEmpty()) return ""
        val chunkSize = 400
        val sb = StringBuilder()
        var i = 0
        while (i < selectors.size) {
            val end = minOf(i + chunkSize, selectors.size)
            if (sb.isNotEmpty()) sb.append('\n')
            for (j in i until end) {
                if (j > i) sb.append(",\n")
                sb.append(selectors[j])
            }
            sb.append(" { display: none !important; }")
            i = end
        }
        return sb.toString()
    }

    companion object {
        val EMPTY = CosmeticRules(emptyList(), emptyMap(), emptyMap(), 0, 0, 0)

        private val FORBIDDEN = arrayOf(
            "{", "}", ";", "/*", "*/", "@", "`", "<", ">",
            ":has(", ":has-text(", ":matches-", ":xpath(",
            ":-abp-", ":contains(", ":watch-attr(",
            ":remove(", ":style(", ":if(", ":if-not(",
            ":-abp-contains("
        )

        private val PROCEDURAL_MARKERS = arrayOf("#?#", "#$#", "#%#", "#@?#", "#@$#", "#@%#")

        private data class Separator(val index: Int, val len: Int, val isException: Boolean)

        private fun findSeparator(line: String): Separator? {
            if (PROCEDURAL_MARKERS.any { line.contains(it) }) return null
            val idxHash = line.indexOf("##")
            val idxExc = line.indexOf("#@#")
            return when {
                idxExc >= 0 && (idxHash < 0 || idxExc < idxHash) -> Separator(idxExc, 3, true)
                idxHash >= 0 -> Separator(idxHash, 2, false)
                else -> null
            }
        }

        private fun isSafeSelector(sel: String): Boolean {
            if (sel.length > 400) return false
            if (FORBIDDEN.any { sel.contains(it) }) return false
            var paren = 0
            var sq = 0
            for (c in sel) {
                when (c) {
                    '(' -> paren++
                    ')' -> paren--
                    '[' -> sq++
                    ']' -> sq--
                }
                if (paren < 0 || sq < 0) return false
            }
            return paren == 0 && sq == 0
        }

        private fun parseDomainTokens(s: String): Pair<List<String>, List<String>> {
            if (s.isBlank()) return emptyList<String>() to emptyList()
            val positives = mutableListOf<String>()
            val negatives = mutableListOf<String>()
            for (part in s.split(',')) {
                var h = part.trim().lowercase().removePrefix("www.")
                if (h.isEmpty()) continue
                val isNeg = h.startsWith('~')
                if (isNeg) h = h.substring(1).trim()
                if (h.isEmpty() || !h.contains('.')) continue
                if (isNeg) negatives.add(h) else positives.add(h)
            }
            return positives to negatives
        }

        private fun hostOf(url: String): String? = try {
            URI(url).host?.lowercase()?.removePrefix("www.")?.takeIf { it.isNotEmpty() }
        } catch (_: Exception) {
            null
        }

        private fun suffixesOf(host: String): List<String> {
            val out = mutableListOf<String>()
            var cur = host
            while (true) {
                out.add(cur)
                val dot = cur.indexOf('.')
                if (dot < 0) break
                val rest = cur.substring(dot + 1)
                if (!rest.contains('.')) break
                cur = rest
            }
            return out
        }

        fun parse(text: String, genericCap: Int = 30_000, perDomainCap: Int = 800): CosmeticRules {
            if (text.isEmpty()) return EMPTY

            val generic = LinkedHashSet<String>()
            val byDomain = HashMap<String, LinkedHashSet<String>>()
            val exByDomain = HashMap<String, HashSet<String>>()

            for (raw in text.lineSequence()) {
                val line = raw.trim()
                if (line.isEmpty() || line.startsWith('!') || line.startsWith('[')) continue
                val sep = findSeparator(line) ?: continue

                val domainsPart = line.substring(0, sep.index)
                val selector = line.substring(sep.index + sep.len).trim()
                if (selector.isEmpty() || !isSafeSelector(selector)) continue

                val (positives, negatives) = parseDomainTokens(domainsPart)

                if (sep.isException) {
                    if (positives.isEmpty()) continue
                    for (h in positives) {
                        val set = exByDomain.getOrPut(h) { HashSet() }
                        if (set.size < perDomainCap) set.add(selector)
                    }
                    continue
                }

                if (positives.isEmpty() && negatives.isEmpty()) {
                    if (generic.size < genericCap) generic.add(selector)
                    continue
                }

                if (positives.isEmpty()) {
                    if (generic.size < genericCap) generic.add(selector)
                } else {
                    for (h in positives) {
                        val set = byDomain.getOrPut(h) { LinkedHashSet() }
                        if (set.size < perDomainCap) set.add(selector)
                    }
                }

                for (h in negatives) {
                    val set = exByDomain.getOrPut(h) { HashSet() }
                    if (set.size < perDomainCap) set.add(selector)
                }
            }

            var domainCount = 0
            val frozen = HashMap<String, List<String>>(byDomain.size)
            for ((k, v) in byDomain) {
                domainCount += v.size
                frozen[k] = v.toList()
            }

            return CosmeticRules(
                generic = generic.toList(),
                byDomain = frozen,
                exceptionsByDomain = exByDomain,
                genericCount = generic.size,
                domainCount = domainCount,
                domainKeys = byDomain.size
            )
        }
    }
}
