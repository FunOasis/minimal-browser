import assert from 'node:assert/strict';
import { describe, it } from 'node:test';
import { AdBlockerEngine, parseSubscriptionHosts } from '../lib/adBlocker.ts';
import { buildBackupPayload, parseBackupPayload } from '../lib/backup.ts';
import { CosmeticRules } from '../lib/cosmeticRules.ts';
import { HostSet } from '../lib/hostSet.ts';
import {
  normalizeUrlInput,
  sanitizeFilename,
  scoreMatch,
  shouldFreezeTab,
} from '../lib/scoring.ts';
import { DEFAULT_PREFS } from '../lib/storage.ts';
import { cleanUrl, DEFAULT_REMOVE_PARAMS } from '../lib/urlCleaner.ts';

describe('HostSet', () => {
  it('matches exact hostnames and subdomains without false positives', () => {
    const set = HostSet.from(['doubleclick.net', 'ads.example.com']);
    assert.equal(set.size, 2);
    assert.equal(set.matches('doubleclick.net'), true);
    assert.equal(set.matches('ad.doubleclick.net'), true);
    assert.equal(set.matches('AD.DOUBLECLICK.NET'), true);
    assert.equal(set.matches('notdoubleclick.net'), false);
    assert.equal(set.matches('example.com'), false);
    assert.equal(set.matches('sub.ads.example.com'), true);
  });
});

describe('AdBlockerEngine', () => {
  it('parses hosts-file and Adblock-Plus syntaxes', () => {
    const parsed = parseSubscriptionHosts(
      [
        '# comment',
        '! adblock comment',
        '0.0.0.0 tracker.example.com',
        '127.0.0.1 analytics.test.org # inline comment',
        '||banners.adnet.io^$third-party',
        '0.0.0.0 localhost',
      ].join('\n')
    );
    assert.equal(parsed.has('tracker.example.com'), true);
    assert.equal(parsed.has('analytics.test.org'), true);
    assert.equal(parsed.has('banners.adnet.io'), true);
    assert.equal(parsed.has('localhost'), false);
  });

  it('blocks matching hosts and patterns while respecting exceptions and disabled sites', () => {
    const engine = new AdBlockerEngine();
    engine.update({
      subscriptionHosts: new Set(['doubleclick.net']),
      customBlocklist: 'tracker.local\n',
      customFilters: '/ads/\n@@/ads/allowed.js\n',
      disabledHosts: ['allowedsites.org'],
    });

    assert.equal(engine.isBlocked('https://ad.doubleclick.net/pixel.js', 'news.com'), true);
    assert.equal(engine.isBlocked('https://tracker.local/beacon', 'news.com'), true);
    assert.equal(engine.isBlocked('https://news.com/ads/banner.png', 'news.com'), true);
    assert.equal(engine.isBlocked('https://news.com/ads/allowed.js', 'news.com'), false);
    assert.equal(engine.isBlocked('https://ad.doubleclick.net/pixel.js', 'allowedsites.org'), false);
    assert.equal(engine.isHostDisabled('sub.allowedsites.org'), true);
  });
});

describe('CosmeticRules', () => {
  it('applies global and domain rules and respects #@# exceptions', () => {
    const rules = CosmeticRules.parse(
      [
        '! EasyList snippet',
        '##.global-ad',
        'news.com##.site-banner',
        'news.com#@#.global-ad',
        'example.com##div:has(.bad)', // procedural - ignored
      ].join('\n')
    );
    assert.equal(rules.totalCount, 2);
    const newsCss = rules.cssFor('https://www.news.com/article');
    assert.equal(newsCss.includes('.site-banner'), true);
    assert.equal(newsCss.includes('.global-ad'), false);

    const otherCss = rules.cssFor('https://blog.example.org/');
    assert.equal(otherCss.includes('.global-ad'), true);
    assert.equal(otherCss.includes('.site-banner'), false);
  });
});

describe('cleanUrl', () => {
  it('strips tracking parameters and keeps functional query params', () => {
    const out = cleanUrl(
      'https://example.com/post?id=42&utm_source=newsletter&fbclid=abc123&gclid=xyz',
      DEFAULT_REMOVE_PARAMS
    );
    assert.equal(out, 'https://example.com/post?id=42');
  });
});

describe('scoring & utilities', () => {
  it('normalizes URL vs search input', () => {
    assert.equal(normalizeUrlInput('example.com'), 'https://example.com');
    assert.equal(normalizeUrlInput('https://openai.com'), 'https://openai.com');
    assert.equal(
      normalizeUrlInput('minimal browser privacy'),
      'https://search.brave.com/search?q=minimal%20browser%20privacy'
    );
  });

  it('excludes TLD from plain-word autocomplete matching', () => {
    const entry = {
      url: 'https://example.com/docs',
      title: 'Docs',
      lastVisited: Date.now(),
      visitCount: 2,
    };
    assert.equal(scoreMatch(entry, 'com'), -1);
    assert.equal(scoreMatch(entry, 'examp'), 0);
  });

  it('computes tab auto-freeze accurately', () => {
    const now = 600_000;
    assert.equal(
      shouldFreezeTab({
        isActive: true,
        isBackgrounded: false,
        lastUsedAt: 0,
        now,
        freezeIdleForegroundMinutes: 5,
        freezeIdleBackgroundMinutes: 2,
      }),
      false
    );
    assert.equal(
      shouldFreezeTab({
        isActive: false,
        isBackgrounded: false,
        lastUsedAt: now - 11 * 60_000,
        now,
        freezeIdleForegroundMinutes: 10,
        freezeIdleBackgroundMinutes: 2,
      }),
      true
    );
    assert.equal(
      shouldFreezeTab({
        isActive: true,
        isBackgrounded: true,
        lastUsedAt: now - 3 * 60_000,
        now,
        freezeIdleForegroundMinutes: 10,
        freezeIdleBackgroundMinutes: 2,
      }),
      true
    );
  });

  it('sanitizes filenames safely', () => {
    assert.equal(sanitizeFilename('../../secret/file.pdf.'), '.._.._secret_file.pdf');
    assert.equal(sanitizeFilename('...'), 'download');
  });
});

describe('backup', () => {
  it('round-trips valid backup payloads and rejects unsafe bookmark URLs', () => {
    const payload = buildBackupPayload({
      prefs: { ...DEFAULT_PREFS, desktopHosts: ['news.ycombinator.com'] },
      bookmarks: [
        { url: 'https://example.com', title: 'Example', createdAt: 1000 },
      ],
      blocklistEntries: [],
      cosmeticEntries: [],
    });

    const parsed = parseBackupPayload(JSON.stringify(payload));
    assert.equal(parsed.ok, true);
    if (parsed.ok) {
      assert.deepEqual(parsed.data.prefs.desktopHosts, ['news.ycombinator.com']);
      assert.equal(parsed.data.bookmarks.length, 1);
    }

    const malicious = parseBackupPayload(
      JSON.stringify({
        version: 1,
        bookmarks: [
          { url: 'javascript:alert(1)', title: 'Bad', createdAt: 1 },
          { url: 'https://good.example', title: 'Good', createdAt: 2 },
        ],
        subscriptionUrls: ['file:///etc/passwd', 'https://lists.example/hosts.txt'],
      })
    );
    assert.equal(malicious.ok, true);
    if (malicious.ok) {
      assert.equal(malicious.data.bookmarks.length, 1);
      assert.equal(malicious.data.bookmarks[0].url, 'https://good.example');
      assert.deepEqual(malicious.data.subscriptionUrls, ['https://lists.example/hosts.txt']);
    }

    const badVersion = parseBackupPayload(JSON.stringify({ version: 99 }));
    assert.equal(badVersion.ok, false);
  });
});
