// Shared Sift AI Dubtitle Cache backed by Vercel Blob REST API (zero npm dependencies).
// Falls back to an in-memory map during local tests when BLOB_READ_WRITE_TOKEN is unset.

const BLOB_API = 'https://blob.vercel-storage.com';
const BLOB_API_VERSION = '7';
const MAX_SRT_BYTES = 600_000;
const MIN_CUES = 15;
const memCache = new Map();

function sanitizeKey(key) {
  if (!key || typeof key !== 'string') return null;
  const norm = key.trim().toLowerCase().replace(/[^a-z0-9:_-]/g, '_');
  if (!norm || norm.length > 120) return null;
  return norm.replace(/:/g, '__');
}

function countSrtCues(srt) {
  if (typeof srt !== 'string') return 0;
  const matches = srt.match(/\d{2}:\d{2}:\d{2}[,.]\d{3}\s*-->\s*\d{2}:\d{2}:\d{2}[,.]\d{3}/g);
  return matches ? matches.length : 0;
}

async function blobGet(pathname) {
  const token = process.env.BLOB_READ_WRITE_TOKEN;
  if (!token) return memCache.get(pathname) || null;
  try {
    const listUrl = `${BLOB_API}?prefix=${encodeURIComponent(pathname)}&limit=5`;
    const listRes = await fetch(listUrl, {
      headers: { authorization: `Bearer ${token}`, 'x-api-version': BLOB_API_VERSION },
    });
    if (!listRes.ok) return null;
    const data = await listRes.json();
    const match = (data.blobs || []).find((b) => b.pathname === pathname);
    if (!match || !match.url) return null;
    const itemRes = await fetch(match.url);
    if (!itemRes.ok) return null;
    return await itemRes.json();
  } catch (e) {
    console.warn('dubtitle cache get failed:', e.message);
    return null;
  }
}

async function blobPut(pathname, payload) {
  const token = process.env.BLOB_READ_WRITE_TOKEN;
  if (!token) {
    memCache.set(pathname, payload);
    return true;
  }
  try {
    const res = await fetch(`${BLOB_API}/${pathname}`, {
      method: 'PUT',
      headers: {
        authorization: `Bearer ${token}`,
        'x-api-version': BLOB_API_VERSION,
        'x-content-type': 'application/json',
        'x-add-random-suffix': '0',
        'x-allow-overwrite': '1',
      },
      body: JSON.stringify(payload),
    });
    if (!res.ok) {
      console.warn('dubtitle cache put failed:', res.status, await res.text());
      return false;
    }
    return true;
  } catch (e) {
    console.warn('dubtitle cache put error:', e.message);
    return false;
  }
}

async function getCachedDubtitle(keys) {
  const seen = new Set();
  for (const raw of keys || []) {
    const safe = sanitizeKey(raw);
    if (!safe || seen.has(safe)) continue;
    seen.add(safe);
    const entry = await blobGet(`dubtitles/${safe}.json`);
    if (entry && typeof entry.srt === 'string' && entry.srt.length > 0) {
      return { ...entry, safeKey: safe };
    }
  }
  return null;
}

async function saveCachedDubtitle({ contentKey, altKeys = [], srt, cueCount, wordCount = 0, durationMs = 0 }) {
  const primary = sanitizeKey(contentKey);
  if (!primary) return { ok: false, status: 400, error: 'invalid contentKey' };
  if (typeof srt !== 'string' || !srt.trim()) return { ok: false, status: 400, error: 'empty srt' };
  if (Buffer.byteLength(srt, 'utf8') > MAX_SRT_BYTES) return { ok: false, status: 413, error: 'srt too large' };

  const actualCues = countSrtCues(srt);
  if (actualCues < MIN_CUES) {
    return { ok: false, status: 400, error: `too few cues (${actualCues} < ${MIN_CUES})` };
  }

  const allSafe = Array.from(new Set([primary, ...altKeys.map(sanitizeKey).filter(Boolean)]));
  const existing = await getCachedDubtitle([contentKey, ...altKeys]);
  if (existing && (existing.cueCount || 0) > actualCues) {
    return { ok: true, status: 200, keptExisting: true, cueCount: existing.cueCount };
  }

  const payload = {
    contentKey,
    cueCount: Math.max(actualCues, Number(cueCount) || 0),
    wordCount: Number(wordCount) || 0,
    durationMs: Number(durationMs) || 0,
    updatedAt: new Date().toISOString(),
    srt,
  };

  let savedAny = false;
  for (const safe of allSafe) {
    if (await blobPut(`dubtitles/${safe}.json`, payload)) savedAny = true;
  }
  return savedAny
    ? { ok: true, status: 200, saved: true, cueCount: payload.cueCount, keys: allSafe }
    : { ok: false, status: 502, error: 'storage write failed' };
}

module.exports = { getCachedDubtitle, saveCachedDubtitle, sanitizeKey, countSrtCues, _memCache: memCache };
