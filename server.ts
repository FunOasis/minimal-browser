import express, { type Request, type Response, type NextFunction } from 'express';
import http from 'http';
import https from 'https';
import dns from 'dns/promises';
import net from 'net';
import path from 'path';
import { fileURLToPath } from 'url';
import { createServer as createViteServer } from 'vite';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);

const PORT = Number(process.env.PORT) || 3000;
const HOST = '0.0.0.0';

const MOBILE_UA =
  'Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Mobile Safari/537.36';
const DESKTOP_UA =
  'Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36';
const LIST_UA = 'MinimalBrowser/1.0';

const IPV4_RE = /^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$/;

// -----------------------------------------------------------------------------
// Rate Limiter (sliding window per client IP)
// -----------------------------------------------------------------------------
const RATE_WINDOW_MS = 60_000;
const RATE_MAX_REQUESTS = 90;
const rateBuckets = new Map<string, number[]>();

const rateCleanupTimer = setInterval(() => {
  const cutoff = Date.now() - RATE_WINDOW_MS;
  for (const [ip, hits] of rateBuckets.entries()) {
    const active = hits.filter((ts) => ts > cutoff);
    if (active.length === 0) rateBuckets.delete(ip);
    else rateBuckets.set(ip, active);
  }
}, 60_000);
rateCleanupTimer.unref?.();

function getClientIp(req: Request): string {
  const forwarded = req.headers['x-forwarded-for'];
  if (typeof forwarded === 'string' && forwarded.trim()) {
    return forwarded.split(',')[0].trim();
  }
  return req.socket.remoteAddress || 'unknown';
}

function apiRateLimit(req: Request, res: Response, next: NextFunction): void {
  const ip = getClientIp(req);
  const now = Date.now();
  const cutoff = now - RATE_WINDOW_MS;
  const recent = (rateBuckets.get(ip) ?? []).filter((ts) => ts > cutoff);
  if (recent.length >= RATE_MAX_REQUESTS) {
    res.setHeader('Retry-After', '60');
    res.status(429).json({ error: 'Too many requests. Please slow down.' });
    return;
  }
  recent.push(now);
  rateBuckets.set(ip, recent);
  next();
}

// -----------------------------------------------------------------------------
// Same-Origin / CSRF Check
// -----------------------------------------------------------------------------
function getExpectedHost(req: Request): string {
  const xfHost = req.headers['x-forwarded-host'];
  if (typeof xfHost === 'string' && xfHost.trim()) {
    return xfHost.split(',')[0].trim().toLowerCase();
  }
  return String(req.headers.host || '').trim().toLowerCase();
}

function isSameOriginUrl(rawUrl: string | undefined, expectedHost: string): boolean {
  if (!rawUrl || !expectedHost) return false;
  try {
    return new URL(rawUrl).host.toLowerCase() === expectedHost;
  } catch {
    return false;
  }
}

function requireSameOrigin(req: Request, res: Response, next: NextFunction): void {
  const expectedHost = getExpectedHost(req);
  const origin = typeof req.headers.origin === 'string' ? req.headers.origin : undefined;
  const referer = typeof req.headers.referer === 'string' ? req.headers.referer : undefined;
  const customHeader = req.headers['x-requested-with'];

  if (req.method === 'POST') {
    const validOrigin = origin ? isSameOriginUrl(origin, expectedHost) : true;
    const validReferer = !origin && referer ? isSameOriginUrl(referer, expectedHost) : true;
    if (!validOrigin || !validReferer || customHeader !== 'MinimalBrowser') {
      res.status(403).json({ error: 'Cross-origin request rejected' });
      return;
    }
    next();
    return;
  }

  // For GET /api/download: if Origin or Referer is present, ensure it matches our host.
  if (origin && !isSameOriginUrl(origin, expectedHost)) {
    res.status(403).send('Cross-origin request rejected');
    return;
  }
  if (!origin && referer && !isSameOriginUrl(referer, expectedHost)) {
    res.status(403).send('Cross-origin request rejected');
    return;
  }
  next();
}

// -----------------------------------------------------------------------------
// IP & Host Validation + DNS Pinning (blocks private / loopback / rebinding)
// -----------------------------------------------------------------------------
function isPrivateIpv4(h: string): boolean {
  const m = IPV4_RE.exec(h);
  if (!m) return false;
  const octets = m.slice(1).map((n) => parseInt(n, 10));
  if (octets.some((v) => Number.isNaN(v) || v < 0 || v > 255)) return false;
  const [a, b, c] = octets;
  if (a === 0 || a === 10 || a === 127) return true;
  if (a === 100 && b >= 64 && b <= 127) return true; // CGNAT
  if (a === 169 && b === 254) return true; // link-local / cloud metadata
  if (a === 172 && b >= 16 && b <= 31) return true;
  if (a === 192 && b === 0 && c === 0) return true;
  if (a === 192 && b === 168) return true;
  if (a === 198 && (b === 18 || b === 19)) return true; // benchmark range
  if (a >= 224) return true; // multicast & reserved
  return false;
}

function isPrivateIpv6(h: string): boolean {
  const lower = h.toLowerCase();
  if (lower === '::1' || lower === '::') return true;
  if (lower.startsWith('fe80:') || lower.startsWith('fc') || lower.startsWith('fd') || lower.startsWith('ff')) {
    return true;
  }
  if (lower.startsWith('::ffff:')) {
    const rest = lower.slice(7);
    if (isPrivateIpv4(rest)) return true;
    const hexMatch = /^([0-9a-f]{1,4}):([0-9a-f]{1,4})$/.exec(rest);
    if (hexMatch) {
      const hi = parseInt(hexMatch[1], 16);
      const lo = parseInt(hexMatch[2], 16);
      const dotted = `${(hi >> 8) & 0xff}.${hi & 0xff}.${(lo >> 8) & 0xff}.${lo & 0xff}`;
      if (isPrivateIpv4(dotted)) return true;
    }
  }
  return false;
}

function isLocalOrPrivateHost(host: string): boolean {
  if (!host) return true;
  const h = host.trim().replace(/^\[|\]$/g, '').toLowerCase();
  if (!h || h === 'localhost' || h.endsWith('.local') || h.endsWith('.internal')) return true;
  return isPrivateIpv4(h) || isPrivateIpv6(h);
}

interface PinnedTarget {
  url: URL;
  address: string;
  family: 4 | 6;
}

async function resolveAndPinPublicUrl(rawUrl: string): Promise<PinnedTarget> {
  let parsed: URL;
  try {
    parsed = new URL(rawUrl);
  } catch {
    throw new Error('Invalid URL');
  }
  if (parsed.protocol !== 'http:' && parsed.protocol !== 'https:') {
    throw new Error('Only http and https URLs are supported');
  }
  if (parsed.username || parsed.password) {
    throw new Error('URLs with embedded credentials are not supported');
  }
  const hostname = parsed.hostname.replace(/^\[|\]$/g, '');
  if (isLocalOrPrivateHost(hostname)) {
    throw new Error('Blocked local or private network address');
  }

  const ipType = net.isIP(hostname);
  if (ipType === 4 || ipType === 6) {
    return { url: parsed, address: hostname, family: ipType };
  }

  let addresses: Array<{ address: string; family: number }>;
  try {
    addresses = await dns.lookup(hostname, { all: true, verbatim: true });
  } catch {
    throw new Error(`Could not resolve host ${hostname}`);
  }
  if (addresses.length === 0) {
    throw new Error(`Could not resolve host ${hostname}`);
  }
  for (const addr of addresses) {
    if (isLocalOrPrivateHost(addr.address)) {
      throw new Error('Blocked hostname resolving to private address');
    }
  }
  const chosen = addresses[0];
  return {
    url: parsed,
    address: chosen.address,
    family: chosen.family === 6 ? 6 : 4,
  };
}

function createPinnedLookup(pinnedAddress: string, pinnedFamily: 4 | 6) {
  return (
    _hostname: string,
    options: unknown,
    callback: (err: NodeJS.ErrnoException | null, address: string | Array<{ address: string; family: number }>, family?: number) => void
  ) => {
    const opts = typeof options === 'object' && options !== null ? (options as { all?: boolean }) : {};
    if (opts.all) {
      callback(null, [{ address: pinnedAddress, family: pinnedFamily }]);
      return;
    }
    callback(null, pinnedAddress, pinnedFamily);
  };
}

interface OpenedResponse {
  status: number;
  finalUrl: string;
  headers: http.IncomingHttpHeaders;
  req: http.ClientRequest;
  res: http.IncomingMessage;
}

function openPinnedRequest(
  target: PinnedTarget,
  headers: Record<string, string>,
  timeoutMs: number
): Promise<{ req: http.ClientRequest; res: http.IncomingMessage }> {
  return new Promise((resolve, reject) => {
    const isHttps = target.url.protocol === 'https:';
    const client = isHttps ? https : http;
    const req = client.request(
      target.url,
      {
        method: 'GET',
        headers,
        timeout: timeoutMs,
        servername: isHttps && net.isIP(target.url.hostname.replace(/^\[|\]$/g, '')) === 0
          ? target.url.hostname
          : undefined,
        lookup: createPinnedLookup(target.address, target.family) as never,
      },
      (res) => resolve({ req, res })
    );
    req.on('timeout', () => req.destroy(new Error('Request timed out')));
    req.on('error', reject);
    req.end();
  });
}

async function openSafeStream(
  startUrl: string,
  options: {
    headers: Record<string, string>;
    timeoutMs: number;
    maxRedirects: number;
  }
): Promise<OpenedResponse> {
  let currentUrl = startUrl;
  const carriedHeaders = { ...options.headers };

  for (let hop = 0; hop <= options.maxRedirects; hop++) {
    const target = await resolveAndPinPublicUrl(currentUrl);
    const { req, res } = await openPinnedRequest(target, carriedHeaders, options.timeoutMs);
    const status = res.statusCode ?? 0;

    if (status >= 300 && status < 400 && res.headers.location) {
      const next = new URL(res.headers.location, target.url).toString();
      res.resume();
      req.destroy();
      delete carriedHeaders['If-None-Match'];
      delete carriedHeaders['If-Modified-Since'];
      currentUrl = next;
      continue;
    }

    return { status, finalUrl: currentUrl, headers: res.headers, req, res };
  }
  throw new Error(`Too many redirects (>${options.maxRedirects})`);
}

function readStreamCapped(
  req: http.ClientRequest,
  stream: http.IncomingMessage,
  maxBytes: number
): Promise<Buffer> {
  return new Promise((resolve, reject) => {
    const chunks: Buffer[] = [];
    let total = 0;
    stream.on('data', (chunk: Buffer) => {
      total += chunk.length;
      if (total > maxBytes) {
        const err = new Error(`Response exceeds ${Math.round(maxBytes / (1024 * 1024))} MB limit`);
        stream.destroy(err);
        req.destroy(err);
        return;
      }
      chunks.push(chunk);
    });
    stream.on('end', () => resolve(Buffer.concat(chunks)));
    stream.on('error', reject);
    req.on('error', reject);
  });
}

function parseContentDispositionFilename(cd: string | undefined): string | null {
  if (!cd) return null;
  const star = /filename\*\s*=\s*([^;]+)/i.exec(cd);
  if (star?.[1]) {
    const raw = star[1].trim().replace(/^"|"$/g, '');
    const parts = raw.split("'");
    const encoded = parts.length >= 3 ? parts.slice(2).join("'") : raw;
    try {
      return decodeURIComponent(encoded);
    } catch {
      return encoded;
    }
  }
  const plain = /filename\s*=\s*"?([^";\r\n]*)"?/i.exec(cd);
  return plain?.[1]?.trim() || null;
}

function safeDownloadFilename(raw: string): string {
  const cleaned = raw.replace(/[/\\"\r\n\0]/g, '_').trim();
  return cleaned || 'download';
}

// -----------------------------------------------------------------------------
// Express Server Setup
// -----------------------------------------------------------------------------
async function startServer() {
  const app = express();
  app.disable('x-powered-by');
  app.set('trust proxy', 1);
  app.use(express.json({ limit: '512kb' }));

  // Harden all API responses
  app.use('/api', (_req, res, next) => {
    res.setHeader('X-Content-Type-Options', 'nosniff');
    res.setHeader('Referrer-Policy', 'no-referrer');
    res.setHeader('Cross-Origin-Resource-Policy', 'same-origin');
    res.setHeader('Cache-Control', 'no-store');
    next();
  });

  app.use('/api', apiRateLimit, requireSameOrigin);

  // Fetch filter/cosmetic subscription lists safely
  app.post('/api/fetch-list', async (req, res) => {
    const rawUrl = typeof req.body?.url === 'string' ? req.body.url.trim() : '';
    const kind = req.body?.kind === 'cosmetic' ? 'cosmetic' : 'blocklist';
    const etag = typeof req.body?.etag === 'string' ? req.body.etag.slice(0, 512) : undefined;
    const lastModified =
      typeof req.body?.lastModified === 'string' ? req.body.lastModified.slice(0, 256) : undefined;

    if (!rawUrl) {
      res.status(400).json({ error: 'Missing URL' });
      return;
    }

    const headers: Record<string, string> = {
      'User-Agent': LIST_UA,
      Accept: 'text/plain, */*',
    };
    if (etag) headers['If-None-Match'] = etag;
    if (lastModified) headers['If-Modified-Since'] = lastModified;

    let opened: OpenedResponse | null = null;
    try {
      opened = await openSafeStream(rawUrl, {
        headers,
        timeoutMs: kind === 'cosmetic' ? 20_000 : 15_000,
        maxRedirects: 5,
      });

      const currentOpened = opened;
      req.on('close', () => {
        if (!res.writableEnded) currentOpened.req.destroy();
      });

      if (opened.status === 304) {
        opened.res.resume();
        res.json({
          notModified: true,
          etag: (opened.headers.etag as string) || etag || null,
          lastModified: (opened.headers['last-modified'] as string) || lastModified || null,
        });
        return;
      }

      if (opened.status < 200 || opened.status >= 300) {
        opened.res.resume();
        res.status(502).json({ error: `HTTP ${opened.status}` });
        return;
      }

      const maxBytes = kind === 'cosmetic' ? 12 * 1024 * 1024 : 20 * 1024 * 1024;
      const body = await readStreamCapped(opened.req, opened.res, maxBytes);
      res.json({
        notModified: false,
        text: body.toString('utf8'),
        byteSize: body.length,
        etag: (opened.headers.etag as string) || null,
        lastModified: (opened.headers['last-modified'] as string) || null,
      });
    } catch (err) {
      opened?.req.destroy();
      if (!res.headersSent) {
        res.status(400).json({ error: err instanceof Error ? err.message : 'Fetch failed' });
      }
    }
  });

  // Fetch a web page for the embedded Minimal Browser viewport
  app.post('/api/fetch-page', async (req, res) => {
    const rawUrl = typeof req.body?.url === 'string' ? req.body.url.trim() : '';
    const desktop = Boolean(req.body?.desktop);
    if (!rawUrl) {
      res.status(400).json({ error: 'Missing URL' });
      return;
    }

    let opened: OpenedResponse | null = null;
    try {
      opened = await openSafeStream(rawUrl, {
        headers: {
          'User-Agent': desktop ? DESKTOP_UA : MOBILE_UA,
          Accept: 'text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8',
          'Accept-Language': 'en-US,en;q=0.9',
        },
        timeoutMs: 15_000,
        maxRedirects: 10,
      });

      const currentOpened = opened;
      req.on('close', () => {
        if (!res.writableEnded) currentOpened.req.destroy();
      });

      const contentType = String(opened.headers['content-type'] || 'application/octet-stream');
      const contentDisposition = String(opened.headers['content-disposition'] || '');
      const lowerCt = contentType.toLowerCase();
      const isHtml =
        lowerCt.includes('text/html') ||
        lowerCt.includes('application/xhtml+xml') ||
        lowerCt.includes('text/plain') ||
        lowerCt.includes('application/xml') ||
        lowerCt.includes('text/xml');
      const isAttachment = contentDisposition.toLowerCase().includes('attachment');

      if (opened.status >= 400 && !isHtml) {
        opened.res.resume();
        res.json({
          ok: false,
          status: opened.status,
          finalUrl: opened.finalUrl,
          contentType,
          error: `HTTP ${opened.status}`,
        });
        return;
      }

      if (isAttachment || !isHtml) {
        opened.res.resume();
        const declaredLength = Number(opened.headers['content-length'] || 0) || 0;
        const filename = safeDownloadFilename(
          parseContentDispositionFilename(contentDisposition) ||
            new URL(opened.finalUrl).pathname.split('/').pop() ||
            `download_${Date.now()}`
        );
        res.json({
          ok: true,
          downloadable: true,
          status: opened.status,
          finalUrl: opened.finalUrl,
          contentType,
          contentLength: declaredLength,
          filename,
        });
        return;
      }

      const body = await readStreamCapped(opened.req, opened.res, 6 * 1024 * 1024);
      res.json({
        ok: true,
        downloadable: false,
        status: opened.status,
        finalUrl: opened.finalUrl,
        contentType,
        html: body.toString('utf8'),
      });
    } catch (err) {
      opened?.req.destroy();
      if (!res.headersSent) {
        res.json({
          ok: false,
          status: 0,
          finalUrl: rawUrl,
          error: err instanceof Error ? err.message : 'Unable to load page',
        });
      }
    }
  });

  // Stream a remote file download directly without buffering in RAM
  const MAX_DOWNLOAD_BYTES = 50 * 1024 * 1024;
  app.get('/api/download', async (req, res) => {
    const rawUrl = typeof req.query.url === 'string' ? req.query.url.trim() : '';
    if (!rawUrl) {
      res.status(400).send('Missing url');
      return;
    }

    let opened: OpenedResponse | null = null;
    try {
      opened = await openSafeStream(rawUrl, {
        headers: {
          'User-Agent': DESKTOP_UA,
          Accept: '*/*',
        },
        timeoutMs: 30_000,
        maxRedirects: 10,
      });

      if (opened.status < 200 || opened.status >= 300) {
        opened.res.resume();
        res.status(502).send(`HTTP ${opened.status}`);
        return;
      }

      const contentLengthHeader = opened.headers['content-length'];
      const declaredLength = contentLengthHeader ? Number(contentLengthHeader) : 0;
      if (declaredLength > MAX_DOWNLOAD_BYTES) {
        opened.res.resume();
        opened.req.destroy();
        res.status(413).send(`File exceeds ${MAX_DOWNLOAD_BYTES / (1024 * 1024)} MB limit`);
        return;
      }

      const ct = String(opened.headers['content-type'] || 'application/octet-stream');
      const cd = parseContentDispositionFilename(
        opened.headers['content-disposition'] as string | undefined
      );
      const urlName = new URL(opened.finalUrl).pathname.split('/').pop() || 'download';
      const safeName = safeDownloadFilename(cd || urlName);

      res.setHeader('Content-Type', ct);
      res.setHeader('Content-Disposition', `attachment; filename="${safeName}"`);
      if (declaredLength > 0 && Number.isFinite(declaredLength)) {
        res.setHeader('Content-Length', String(declaredLength));
      }

      const upstream = opened.res;
      const upstreamReq = opened.req;
      let streamedBytes = 0;

      res.on('close', () => {
        if (!res.writableEnded) {
          upstream.destroy();
          upstreamReq.destroy();
        }
      });

      upstream.on('data', (chunk: Buffer) => {
        streamedBytes += chunk.length;
        if (streamedBytes > MAX_DOWNLOAD_BYTES) {
          const err = new Error('Download exceeded maximum allowed size');
          upstream.destroy(err);
          upstreamReq.destroy(err);
          res.destroy(err);
        }
      });

      upstream.on('error', () => {
        if (!res.headersSent) res.status(502).send('Upstream transfer failed');
        else res.destroy();
      });

      upstream.pipe(res);
    } catch (err) {
      opened?.req.destroy();
      if (!res.headersSent) {
        res.status(400).send(err instanceof Error ? err.message : 'Download failed');
      }
    }
  });

  if (process.env.NODE_ENV === 'production') {
    const distPath = path.resolve(__dirname, __dirname.endsWith('dist-server') ? '../dist' : 'dist');
    app.use(express.static(distPath));
    app.get('*', (_req, res) => {
      res.sendFile(path.join(distPath, 'index.html'));
    });
  } else {
    const vite = await createViteServer({
      server: { middlewareMode: true, hmr: false },
      appType: 'spa',
    });
    app.use(vite.middlewares);
  }

  const server = app.listen(PORT, HOST, () => {
    console.log(`Minimal Browser listening on http://${HOST}:${PORT}`);
  });

  const shutdown = (signal: string) => {
    console.log(`Received ${signal}, closing server...`);
    server.close(() => process.exit(0));
    setTimeout(() => process.exit(0), 5_000).unref?.();
  };
  process.on('SIGTERM', () => shutdown('SIGTERM'));
  process.on('SIGINT', () => shutdown('SIGINT'));
}

startServer().catch((err) => {
  console.error('Failed to start server:', err);
  process.exit(1);
});
