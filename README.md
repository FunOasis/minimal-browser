# Minimal Browser (Android)

A small, fast, privacy-first Android browser built with **Kotlin**, **Jetpack Compose**, **Material 3**, **Room**, and native **Android WebView**. Ships with zero bundled ad-blocklists and zero telemetry — every network-facing filter list is strictly opt-in.

## Features

- **Browsing**
  - Multi-tab browsing (up to 10 tabs, LRU eviction) with automatic idle tab freeze (configurable foreground/background thresholds)
  - Session restore across restarts
  - Per-tab JavaScript toggle
  - Per-host Desktop/Mobile User-Agent override (with `m.` subdomain parent promotion)
  - Native find-in-page with match counter and prev/next controls
  - TLD-excluding autocomplete suggestions ranked from local history
  - Clean `minimal://home` start page with Brave Search and direct URL entry
  - Distraction-free Reader Mode with Obsidian, Sepia, and Paper themes and adjustable font size
- **Ad Blocking & Privacy** (opt-in — ships with zero lists)
  - Host blocking via a 64-bit FNV-1a reversed-label sorted `LongArray` (`HostSet`)
  - ABP `||domain^`, `@@` allowlists, `$third-party` / `~third-party`, and `$domain=` scoped rules
  - EasyList cosmetic filtering (`##` / `#@#` rules with selector safety validation) injected as a single `<style>` block
  - Curated opt-in filter presets, custom host blocklist, custom URL patterns & exceptions, conditional GET auto-refresh
  - Tracking-parameter stripping (`utm_*`, `fbclid`, `gclid`, etc.) on main-frame navigations
  - Per-site disable blocking toggle and blocked-request inspector with one-tap allowlisting
- **Local Storage & Encrypted Vault**
  - History (searchable, sortable by most recent / A–Z / most visited, clear older than 30 days / clear all)
  - Bookmarks (searchable, sortable, toggle from overflow menu)
  - Downloads manager writing to Android `MediaStore.Downloads` with progress & cancellation (zero broad storage permissions)
  - Encrypted password vault (`PBKDF2WithHmacSHA256` 210,000 iterations + `AES-256-GCM`) with in-memory-only unlocked key, autofill pill, save-password prompt, and per-site "never save" list
  - Portable JSON backup export/import via Android Storage Access Framework (password vault intentionally excluded)

## Tech Stack

- Kotlin 2.2.21, Jetpack Compose, Material Design 3
- Room 2.8.1 (KSP 2.3.6) for local history, bookmarks, downloads, and filter list metadata
- Native Android `WebView` with real-time `shouldInterceptRequest` blocking
- Bundled Google Fonts: `DM Sans` and `JetBrains Mono`
- Target SDK 36, Min SDK 24, JDK 21, AGP 9.1.1, Gradle 9.3.1
