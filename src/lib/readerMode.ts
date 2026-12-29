import { prettyHost } from './scoring';

export type ReaderBlock =
  | { type: 'heading'; level: 2 | 3; text: string }
  | { type: 'paragraph'; text: string }
  | { type: 'quote'; text: string }
  | { type: 'code'; text: string }
  | { type: 'list'; ordered: boolean; items: string[] }
  | { type: 'image'; src: string; alt: string };

export interface ReadableArticle {
  title: string;
  byline: string | null;
  siteName: string;
  url: string;
  readingMinutes: number;
  wordCount: number;
  blocks: ReaderBlock[];
}

const NOISE_SELECTORS = [
  'script',
  'style',
  'noscript',
  'template',
  'svg',
  'canvas',
  'iframe',
  'form',
  'button',
  'input',
  'select',
  'textarea',
  'nav',
  'footer',
  'aside',
  '[role="navigation"]',
  '[role="banner"]',
  '[role="contentinfo"]',
  '[role="complementary"]',
  '[aria-hidden="true"]',
  '.advertisement',
  '.ad-container',
  '.ad-slot',
  '.social-share',
  '.share-buttons',
  '.newsletter-signup',
  '.cookie-banner',
  '.comments',
  '#comments',
].join(',');

function normalizeSpace(text: string): string {
  return text.replace(/\s+/g, ' ').trim();
}

function resolveHttpUrl(raw: string | null, base: string): string | null {
  if (!raw) return null;
  try {
    const u = new URL(raw.trim(), base);
    if (u.protocol === 'http:' || u.protocol === 'https:') {
      return u.toString();
    }
    return null;
  } catch {
    return null;
  }
}

function linkDensity(el: Element): number {
  const totalLen = normalizeSpace(el.textContent || '').length;
  if (totalLen === 0) return 1;
  let linkLen = 0;
  el.querySelectorAll('a').forEach((a) => {
    linkLen += normalizeSpace(a.textContent || '').length;
  });
  return linkLen / totalLen;
}

function scoreCandidate(el: Element): number {
  const tag = el.tagName.toLowerCase();
  const paragraphs = Array.from(el.querySelectorAll('p'));
  let score = 0;

  if (tag === 'article') score += 35;
  else if (tag === 'main' || el.getAttribute('role') === 'main') score += 28;
  else if (tag === 'section') score += 8;

  for (const p of paragraphs) {
    const len = normalizeSpace(p.textContent || '').length;
    if (len >= 40) score += Math.min(20, len / 30);
  }

  const density = linkDensity(el);
  score *= Math.max(0.15, 1 - density * 0.9);
  return score;
}

function findArticleRoot(doc: Document): Element {
  const explicit = doc.querySelector('article, main, [role="main"]');
  const candidates = Array.from(doc.querySelectorAll('article, main, [role="main"], section, div'));

  let best: Element = explicit || doc.body;
  let bestScore = best ? scoreCandidate(best) : 0;

  for (const el of candidates) {
    const textLen = normalizeSpace(el.textContent || '').length;
    if (textLen < 200) continue;
    const sc = scoreCandidate(el);
    if (sc > bestScore) {
      bestScore = sc;
      best = el;
    }
  }
  return best || doc.body;
}

function extractBlocks(root: Element, baseUrl: string): ReaderBlock[] {
  const blocks: ReaderBlock[] = [];
  const seenText = new Set<string>();

  const pushUniqueParagraph = (text: string, type: 'paragraph' | 'quote' = 'paragraph') => {
    const clean = normalizeSpace(text);
    if (clean.length < 18) return;
    if (seenText.has(clean)) return;
    seenText.add(clean);
    blocks.push({ type, text: clean });
  };

  const walk = (node: Element) => {
    const tag = node.tagName.toLowerCase();
    if (tag === 'h1') {
      // Top-level title is rendered in the reader header
      return;
    }
    if (tag === 'h2' || tag === 'h3' || tag === 'h4') {
      const text = normalizeSpace(node.textContent || '');
      if (text.length >= 2 && text.length <= 220 && !seenText.has(text)) {
        seenText.add(text);
        blocks.push({ type: 'heading', level: tag === 'h2' ? 2 : 3, text });
      }
      return;
    }
    if (tag === 'p') {
      // Preserve meaningful inline images inside paragraphs if present
      const img = node.querySelector('img[src]');
      if (img) {
        const src = resolveHttpUrl(img.getAttribute('src'), baseUrl);
        if (src) {
          blocks.push({ type: 'image', src, alt: normalizeSpace(img.getAttribute('alt') || '') });
        }
      }
      pushUniqueParagraph(node.textContent || '', 'paragraph');
      return;
    }
    if (tag === 'blockquote') {
      pushUniqueParagraph(node.textContent || '', 'quote');
      return;
    }
    if (tag === 'pre') {
      const codeText = (node.textContent || '').replace(/^\n+|\n+$/g, '');
      if (codeText.trim().length > 0 && codeText.length < 8000) {
        blocks.push({ type: 'code', text: codeText });
      }
      return;
    }
    if (tag === 'ul' || tag === 'ol') {
      const items = Array.from(node.querySelectorAll(':scope > li'))
        .map((li) => normalizeSpace(li.textContent || ''))
        .filter((t) => t.length >= 3);
      if (items.length > 0) {
        blocks.push({ type: 'list', ordered: tag === 'ol', items });
      }
      return;
    }
    if (tag === 'img') {
      const src = resolveHttpUrl(node.getAttribute('src'), baseUrl);
      if (src) {
        const width = Number(node.getAttribute('width') || 0);
        const height = Number(node.getAttribute('height') || 0);
        // Skip tiny tracking pixels/icons
        if ((width === 0 || width >= 120) && (height === 0 || height >= 80)) {
          blocks.push({ type: 'image', src, alt: normalizeSpace(node.getAttribute('alt') || '') });
        }
      }
      return;
    }
    if (tag === 'figure') {
      const img = node.querySelector('img[src]');
      if (img) {
        const src = resolveHttpUrl(img.getAttribute('src'), baseUrl);
        const caption = normalizeSpace(node.querySelector('figcaption')?.textContent || '');
        if (src) {
          blocks.push({
            type: 'image',
            src,
            alt: caption || normalizeSpace(img.getAttribute('alt') || ''),
          });
        }
      }
      return;
    }

    Array.from(node.children).forEach(walk);
  };

  walk(root);
  return blocks;
}

/**
 * Extracts structured, XSS-safe article blocks for Reader Mode.
 * Returns null if the page does not contain enough readable body text.
 */
export function extractReadableArticle(html: string, url: string): ReadableArticle | null {
  if (!html || typeof DOMParser === 'undefined') return null;

  const doc = new DOMParser().parseFromString(html, 'text/html');
  const titleMeta =
    doc.querySelector('meta[property="og:title"]')?.getAttribute('content') ||
    doc.querySelector('h1')?.textContent ||
    doc.querySelector('title')?.textContent ||
    prettyHost(url) ||
    url;
  const bylineMeta =
    doc.querySelector('meta[name="author"]')?.getAttribute('content') ||
    doc.querySelector('[rel="author"]')?.textContent ||
    doc.querySelector('.byline, .author')?.textContent ||
    null;
  const siteName =
    doc.querySelector('meta[property="og:site_name"]')?.getAttribute('content')?.trim() ||
    prettyHost(url) ||
    url;

  doc.querySelectorAll(NOISE_SELECTORS).forEach((el) => el.remove());

  const root = findArticleRoot(doc);
  const blocks = extractBlocks(root, url);

  let wordCount = 0;
  for (const b of blocks) {
    if (b.type === 'paragraph' || b.type === 'quote' || b.type === 'heading') {
      wordCount += b.text.split(/\s+/).filter(Boolean).length;
    } else if (b.type === 'list') {
      wordCount += b.items.join(' ').split(/\s+/).filter(Boolean).length;
    }
  }

  if (blocks.length === 0 || wordCount < 25) return null;

  const byline = bylineMeta ? normalizeSpace(bylineMeta).slice(0, 120) : null;
  return {
    title: normalizeSpace(titleMeta).slice(0, 240),
    byline: byline || null,
    siteName,
    url,
    wordCount,
    readingMinutes: Math.max(1, Math.round(wordCount / 220)),
    blocks,
  };
}
