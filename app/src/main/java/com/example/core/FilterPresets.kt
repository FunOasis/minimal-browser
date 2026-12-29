package com.example.core

/**
 * Curated opt-in filter list presets.
 * Zero lists are enabled by default — users explicitly choose which lists to enable.
 */
object FilterPresets {
    val ALL: List<FilterPreset> = listOf(
        FilterPreset(
            id = "peter-lowe",
            name = "Peter Lowe's Ad & Tracker List",
            description = "Lightweight classic hosts list for ads and trackers.",
            kind = FilterKind.BLOCKLIST,
            url = "https://pgl.yoyo.org/adservers/serverlist.php?hostformat=hosts&showintro=0&mimetype=plaintext"
        ),
        FilterPreset(
            id = "steven-black",
            name = "StevenBlack Unified Hosts",
            description = "Curated adware and malware domains in hosts format.",
            kind = FilterKind.BLOCKLIST,
            url = "https://raw.githubusercontent.com/StevenBlack/hosts/master/hosts"
        ),
        FilterPreset(
            id = "adguard-dns",
            name = "AdGuard DNS Filter",
            description = "Comprehensive ad, tracker, and telemetry blocking rules.",
            kind = FilterKind.BLOCKLIST,
            url = "https://adguardteam.github.io/AdGuardSDNSFilter/Filters/filter.txt"
        ),
        FilterPreset(
            id = "easyprivacy",
            name = "EasyPrivacy",
            description = "Blocks web trackers, analytics, and telemetry beacons.",
            kind = FilterKind.BLOCKLIST,
            url = "https://easylist.to/easylist/easyprivacy.txt"
        ),
        FilterPreset(
            id = "easylist-cosmetic",
            name = "EasyList (Cosmetic)",
            description = "Hides ad containers and empty placeholders via CSS.",
            kind = FilterKind.COSMETIC,
            url = "https://easylist.to/easylist/easylist.txt"
        ),
        FilterPreset(
            id = "fanboy-annoyance",
            name = "Fanboy's Annoyance List",
            description = "Hides cookie banners, social widgets, and popups.",
            kind = FilterKind.COSMETIC,
            url = "https://easylist.to/easylist/fanboy-annoyance.txt"
        )
    )
}
