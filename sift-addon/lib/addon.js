// Sift – Stremio/Nuvio subtitles addon. Zero dependencies; Node 18+.
const { cleanSubtitles } = require('./clean.js');
const { configurePage } = require('./configure.js');
const { homePage } = require('./home.js');

const VERSION = '1.0.0';
const UPSTREAM = 'https://opensubtitles-v3.strem.io';
const ALLOWED_SUB_HOSTS = [/(^|\.)strem\.io$/i, /(^|\.)opensubtitles\.(org|com)$/i];

const DEFAULT_CFG = {
  langs: ['eng'],
  levels: { mild: false, moderate: true, strong: true, blasphemy: false },
  custom: [], allow: [],
  style: 'full', mode: 'word', pad: 0.3,
  perLang: 3,        // how many alternative subtitle files per language
  muteOnly: true     // also offer an invisible "mute only" track
};

const b64e = (s) => Buffer.from(s, 'utf8').toString('base64url');
const b64d = (s) => Buffer.from(s, 'base64url').toString('utf8');

function readCfg(seg) {
  if (!seg) return { ...DEFAULT_CFG };
  try {
    const c = JSON.parse(b64d(seg));
    return { ...DEFAULT_CFG, ...c, levels: { ...DEFAULT_CFG.levels, ...(c.levels || {}) } };
  } catch { return null; }
}

function manifest(cfg) {
  const levels = Object.entries(cfg.levels).filter(([, v]) => v).map(([k]) => k).join(', ');
  return {
    id: 'community.sift.profanity',
    version: VERSION,
    name: 'Sift',
    description: `Profanity-filtered subtitles (${cfg.langs.join(', ')} · ${levels || 'nothing'}). ` +
      'With the Nuvio Sift TV app, swear words are muted too.',
    logo: 'https://raw.githubusercontent.com/twitter/twemoji/master/assets/72x72/1f507.png',
    resources: ['subtitles'],
    types: ['movie', 'series', 'anime', 'other'],
    idPrefixes: ['tt', 'kitsu', 'tmdb'],
    catalogs: [],
    behaviorHints: { configurable: true, configurationRequired: false }
  };
}

async function fetchJson(url) {
  const r = await fetch(url, { headers: { 'user-agent': 'Sift/' + VERSION } });
  if (!r.ok) throw new Error(`${url} -> ${r.status}`);
  return r.json();
}

// OpenSubtitles knows titles by IMDb id only, so anime ids (kitsu:ID:EP) are mapped to the IMDb
// series and its season/episode through the Kitsu addon's metadata.
const KITSU_META = 'https://anime-kitsu.strem.fun/meta/series';
const kitsuCache = new Map();
async function kitsuToImdb(id) {
  const [, show, ep] = id.split(':');
  if (!show) return null;
  let meta = kitsuCache.get(show);
  if (!meta) {
    meta = (await fetchJson(`${KITSU_META}/kitsu:${show}.json`)).meta || {};
    kitsuCache.set(show, meta);
  }
  const videos = meta.videos || [];
  const video = ep ? videos.find((v) => v.id === `kitsu:${show}:${ep}`) : videos[0];
  const imdb = (video && video.imdb_id) || meta.imdb_id;
  if (!imdb) return null;
  if (!ep) return { type: 'movie', id: imdb };
  const season = video && video.imdbSeason != null ? video.imdbSeason : 1;
  const episode = video && video.imdbEpisode != null ? video.imdbEpisode : Number(ep);
  return { type: 'series', id: `${imdb}:${season}:${episode}` };
}

async function subtitles(cfg, base, type, id, extra) {
  if (id.startsWith('kitsu:')) {
    try {
      const mapped = await kitsuToImdb(id);
      if (mapped) { type = mapped.type; id = mapped.id; }
    } catch (e) { console.warn('kitsu mapping failed: ' + e.message); }
  }
  const upstreamUrl = `${UPSTREAM}/subtitles/${type}/${encodeURIComponent(id)}${extra ? '/' + extra : ''}.json`;
  let list = [];
  try { list = (await fetchJson(upstreamUrl)).subtitles || []; } catch (e) { console.warn(e.message); }
  const out = [];
  for (const lang of cfg.langs) {
    const picks = list.filter((s) => s.lang === lang && s.url).slice(0, Math.max(1, cfg.perLang));
    picks.forEach((s, i) => {
      const src = b64e(s.url);
      out.push({ id: `sift-${lang}-${i + 1}`, url: `${base}/file/${src}/clean.srt`, lang, label: `Sift ${i + 1}` });
      if (cfg.muteOnly && i === 0) {
        out.push({ id: `sift-${lang}-mute`, url: `${base}/file/${src}/mute.srt`, lang, label: 'Sift – mute only (no text)' });
      }
    });
  }
  return { subtitles: out, cacheMaxAge: 3600 * 6 };
}

async function cleanFile(cfg, srcB64, variant) {
  const url = b64d(srcB64);
  const host = new URL(url).hostname;
  if (!ALLOWED_SUB_HOSTS.some((re) => re.test(host))) throw Object.assign(new Error('host not allowed'), { status: 400 });
  const r = await fetch(url, { headers: { 'user-agent': 'Sift/' + VERSION } });
  if (!r.ok) throw Object.assign(new Error('upstream ' + r.status), { status: 502 });
  const buf = Buffer.from(await r.arrayBuffer());
  let text = new TextDecoder('utf-8').decode(buf);
  if ((text.match(/\uFFFD/g) || []).length > 5) text = new TextDecoder('windows-1252').decode(buf);
  return cleanSubtitles(text, { ...cfg, muteOnly: variant === 'mute' }).srt;
}

function send(res, status, body, type = 'application/json; charset=utf-8', cache = 'public, max-age=21600') {
  res.writeHead(status, {
    'content-type': type,
    'access-control-allow-origin': '*',
    'access-control-allow-headers': '*',
    'cache-control': cache
  });
  res.end(typeof body === 'string' || Buffer.isBuffer(body) ? body : JSON.stringify(body));
}

async function handler(req, res) {
  try {
    if (req.method === 'OPTIONS') return send(res, 204, '');
    const host = req.headers['x-forwarded-host'] || req.headers.host;
    const proto = req.headers['x-forwarded-proto'] || (/^(localhost|127\.|192\.168\.|10\.)/.test(host) ? 'http' : 'https');
    const origin = `${proto}://${host}`;
    const path = decodeURIComponent(new URL(req.url, origin).pathname);
    let parts = path.split('/').filter(Boolean);

    // optional leading config segment
    let cfgSeg = '';
    const known = ['manifest.json', 'configure', 'subtitles', 'file'];
    if (parts.length && !known.includes(parts[0])) { cfgSeg = parts.shift(); }
    const cfg = readCfg(cfgSeg);
    if (!cfg) return send(res, 400, { error: 'bad config' });
    const base = origin + (cfgSeg ? '/' + cfgSeg : '');

    if (!parts.length && !cfgSeg) return send(res, 200, homePage(origin), 'text/html; charset=utf-8', 'public, max-age=600');
    if (!parts.length || parts[0] === 'configure') return send(res, 200, configurePage(cfg, origin), 'text/html; charset=utf-8', 'no-cache');
    if (parts[0] === 'manifest.json') return send(res, 200, manifest(cfg), undefined, 'public, max-age=3600');
    if (parts[0] === 'subtitles' && parts.length >= 3) {
      const type = parts[1];
      const last = parts.slice(2).join('/').replace(/\.json$/, '');
      const [id, ...rest] = last.split('/');
      return send(res, 200, await subtitles(cfg, base, type, id, rest.join('/')));
    }
    if (parts[0] === 'file' && parts.length === 3) {
      const variant = parts[2].replace(/\.srt$/, '');
      const srt = await cleanFile(cfg, parts[1], variant);
      return send(res, 200, srt, 'application/x-subrip; charset=utf-8', 'public, max-age=86400');
    }
    return send(res, 404, { error: 'not found' });
  } catch (e) {
    console.error(e);
    return send(res, e.status || 500, { error: String(e.message || e) });
  }
}

module.exports = { handler, manifest, readCfg, DEFAULT_CFG, b64e };
