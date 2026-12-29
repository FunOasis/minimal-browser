# Minimal Browser

A small, fast React + TypeScript rewrite of the Android [Minimal Browser](https://github.com/FunOasis/minimal-browser). Ships with zero bundled ad-blocklists and zero telemetry. Every network-facing feature is opt-in.

## Features

**Browsing**
- Multi-tab (up to 10 tabs, LRU eviction) with idle auto-freeze (configurable foreground/background thresholds)
- Session restore across reloads (`localStorage`)
- Per-tab JavaScript toggle (enforced via iframe `sandbox` attribute)
- Per-host Desktop/Mobile User-Agent override (`m.` mobile subdomain parent promotion)
- Find-in-page with live match highlighting and prev/next navigation
- TLD-excluding autocomplete suggestions ranked from browsing history
- Clean `minimal://home` start page with Brave Search and direct URL entry

**Ad Blocking & Privacy** (opt-in — ships with zero lists)
- Host-based blocking using a 64-bit FNV-1a reversed-label sorted `BigUint64Array` (`HostSet`)
- EasyList-format cosmetic filtering (`##` / `#@#` rules, domain includes/negations, safety-checked selectors) injected as a single `<style>` block per page
- Custom blocklist hosts, URL substring patterns, and `@@` exception rules
- Tracking-parameter stripping (`utm_*`, `fbclid`, `gclid`, etc.) on main-frame navigations
- Per-site disable blocking toggle and blocked-request inspector modal

**Storage & Utilities**
- History (searchable, sortable by most recent / A–Z / most visited, clear older than 30 days / clear all)
- Bookmarks (searchable, sortable, toggle from overflow menu)
- Encrypted password vault using Web Crypto API (`AES-256-GCM`) with autofill pill, save-password prompt, per-site "never save" list, add / edit / delete / clear all
- Downloads manager backed by the safe `/api/download` streaming endpoint

## Architecture

- **Frontend (`src/`)**: React 19, TypeScript, Vite, Tailwind CSS v4
- **Backend (`server.ts`)**: Express server hosting Vite middleware (dev) or `dist/` (production) with SSRF-hardened routes:
  - `POST /api/fetch-page` — fetches remote pages with private-IP blocking, redirect hop validation, and size caps
  - `POST /api/fetch-list` — fetches user-supplied blocklist and cosmetic subscription lists with conditional GET support
  - `GET /api/download` — streams file downloads with attachment headers and `nosniff`

## Limitations (Web vs. Android)

- Cross-origin sites are fetched through the server proxy and rendered in a sandboxed `<iframe>` (`allow-forms allow-scripts` when JS is on, `allow-forms` when JS is off; never combined with `allow-same-origin`). Complex SPAs that rely on cookies, client-side `history.pushState`, or authenticated sessions may not behave identically to a native WebView.
- Password vault encryption uses browser Web Crypto (`AES-256-GCM`) with a locally stored device key instead of Android Keystore.
- Native OS features such as launcher shortcuts, status-bar download notifications, and `WorkManager` background refresh are omitted.
- Subscription list storage uses browser `localStorage`, which has lower quota (~5–10 MB) than native app files.

## Development

```bash
npm install
npm run dev
```

Build for production:

```bash
npm run build
npm start
```

## License

MIT
