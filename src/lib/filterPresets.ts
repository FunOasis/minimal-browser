/**
 * Curated opt-in filter list presets.
 * Zero lists are enabled by default — users explicitly choose which lists to enable.
 */
export interface FilterPreset {
  id: string;
  name: string;
  description: string;
  kind: 'blocklist' | 'cosmetic';
  url: string;
}

export const FILTER_PRESETS: FilterPreset[] = [
  {
    id: 'peter-lowe',
    name: "Peter Lowe's Ad & Tracker List",
    description: 'Lightweight classic hosts list for ads and trackers.',
    kind: 'blocklist',
    url: 'https://pgl.yoyo.org/adservers/serverlist.php?hostformat=hosts&showintro=0&mimetype=plaintext',
  },
  {
    id: 'steven-black',
    name: 'StevenBlack Unified Hosts',
    description: 'Curated adware and malware domains in hosts format.',
    kind: 'blocklist',
    url: 'https://raw.githubusercontent.com/StevenBlack/hosts/master/hosts',
  },
  {
    id: 'adguard-dns',
    name: 'AdGuard DNS Filter',
    description: 'Comprehensive ad, tracker, and telemetry blocking rules.',
    kind: 'blocklist',
    url: 'https://adguardteam.github.io/AdGuardSDNSFilter/Filters/filter.txt',
  },
  {
    id: 'easyprivacy',
    name: 'EasyPrivacy',
    description: 'Blocks web trackers, analytics, and telemetry beacons.',
    kind: 'blocklist',
    url: 'https://easylist.to/easylist/easyprivacy.txt',
  },
  {
    id: 'easylist-cosmetic',
    name: 'EasyList (Cosmetic)',
    description: 'Hides ad containers and empty placeholders via CSS.',
    kind: 'cosmetic',
    url: 'https://easylist.to/easylist/easylist.txt',
  },
  {
    id: 'fanboy-annoyance',
    name: "Fanboy's Annoyance List",
    description: 'Hides cookie banners, social widgets, and popups.',
    kind: 'cosmetic',
    url: 'https://easylist.to/easylist/fanboy-annoyance.txt',
  },
];
