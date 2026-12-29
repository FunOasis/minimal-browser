/**
 * Strips known tracking query parameters from URLs before they load.
 * Direct TypeScript port of Android UrlCleaner.kt.
 */
export const DEFAULT_REMOVE_PARAMS: string[] = [
  // Google Analytics / Ads
  'utm_source', 'utm_medium', 'utm_campaign', 'utm_term', 'utm_content',
  'utm_id', 'utm_name', 'utm_cid', 'utm_reader', 'utm_referrer',
  'gclid', 'gclsrc', 'dclid', 'gbraid', 'wbraid', '_ga', '_gl',
  // Facebook
  'fbclid',
  // Mailchimp
  'mc_eid', 'mc_cid',
  // Microsoft
  'msclkid',
  // Yandex
  'yclid',
  // Twitter
  'twclid',
  // Instagram
  'igshid',
  // HubSpot
  '_hsenc', '_hsmi',
  // Amazon / Adobe / Marketo / misc
  's_kwcid', 'mkt_tok',
  'vero_conv', 'vero_id',
  'oly_enc_id', 'oly_anon_id',
];

export function cleanUrl(url: string, params: Iterable<string>): string {
  const paramSet = new Set<string>();
  for (const p of params) {
    const k = p.trim().toLowerCase();
    if (k) paramSet.add(k);
  }
  if (paramSet.size === 0) return url;

  const q = url.indexOf('?');
  if (q < 0 || q === url.length - 1) return url;

  const hash = url.indexOf('#', q);
  const path = url.slice(0, q);
  const query = hash < 0 ? url.slice(q + 1) : url.slice(q + 1, hash);
  const frag = hash < 0 ? '' : url.slice(hash);

  const parts = query.split('&');
  const kept = parts.filter((part) => {
    const eq = part.indexOf('=');
    const key = (eq < 0 ? part : part.slice(0, eq)).toLowerCase();
    return !paramSet.has(key);
  });

  if (kept.length === parts.length) return url;
  const newQuery = kept.join('&');
  return newQuery ? `${path}?${newQuery}${frag}` : `${path}${frag}`;
}
