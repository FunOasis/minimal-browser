package com.example.core

/**
 * Strips known tracking query parameters from URLs before they load.
 */
object UrlCleaner {
    val DEFAULT_REMOVE_PARAMS: List<String> = listOf(
        // Google Analytics / Ads
        "utm_source", "utm_medium", "utm_campaign", "utm_term", "utm_content",
        "utm_id", "utm_name", "utm_cid", "utm_reader", "utm_referrer",
        "gclid", "gclsrc", "dclid", "gbraid", "wbraid", "_ga", "_gl",
        // Facebook
        "fbclid",
        // Mailchimp
        "mc_eid", "mc_cid",
        // Microsoft
        "msclkid",
        // Yandex
        "yclid",
        // Twitter
        "twclid",
        // Instagram
        "igshid",
        // HubSpot
        "_hsenc", "_hsmi",
        // Amazon / Adobe / Marketo / misc
        "s_kwcid", "mkt_tok",
        "vero_conv", "vero_id",
        "oly_enc_id", "oly_anon_id"
    )

    fun cleanUrl(url: String, params: Iterable<String>): String {
        val paramSet = HashSet<String>()
        for (p in params) {
            val k = p.trim().lowercase()
            if (k.isNotEmpty()) paramSet.add(k)
        }
        if (paramSet.isEmpty()) return url

        val q = url.indexOf('?')
        if (q < 0 || q == url.length - 1) return url

        val hash = url.indexOf('#', q)
        val path = url.substring(0, q)
        val query = if (hash < 0) url.substring(q + 1) else url.substring(q + 1, hash)
        val frag = if (hash < 0) "" else url.substring(hash)

        val parts = query.split('&')
        val kept = parts.filter { part ->
            val eq = part.indexOf('=')
            val key = (if (eq < 0) part else part.substring(0, eq)).lowercase()
            key !in paramSet
        }

        if (kept.size == parts.size) return url
        val newQuery = kept.joinToString("&")
        return if (newQuery.isNotEmpty()) "$path?$newQuery$frag" else "$path$frag"
    }
}
