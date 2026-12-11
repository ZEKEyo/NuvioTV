// Multi-source Dubtitle & Closed-Caption (CC) aggregator for Nuvio Sift.
// Zero npm dependencies (uses Node 18+ fetch + built-in zlib for .zip subtitle archives).

const zlib = require('zlib');

const ARM_API = 'https://arm.haglund.dev/api/v2/ids';
const KITSU_META = 'https://anime-kitsu.strem.fun/meta/series';
const OPENSUBTITLES_V3 = 'https://opensubtitles-v3.strem.io';
const SUBDL_API = 'https://api.subdl.com/api/v1/subtitles';
const SUBDL_DL_BASE = 'https://dl.subdl.com';
const WYZIE_API = 'https://sub.wyzie.io/search';

const ALLOWED_SUB_HOSTS = [
  /(^|\.)strem\.io$/i,
  /(^|\.)opensubtitles\.(org|com)$/i,
  /(^|\.)subdl\.com$/i,
  /(^|\.)subsource\.net$/i,
  /(^|\.)wyzie\.io$/i,
];

const kitsuCache = new Map();
const armCache = new Map();

async function fetchJson(url, headers = {}, timeoutMs = 6000) {
  const ctrl = new AbortController();
  const timer = setTimeout(() => ctrl.abort(), timeoutMs);
  try {
    const r = await fetch(url, {
      headers: { 'user-agent': 'NuvioSift/1.2', ...headers },
      signal: ctrl.signal,
    });
    if (!r.ok) throw new Error(`${url} -> ${r.status}`);
    return await r.json();
  } finally {
    clearTimeout(timer);
  }
}

/**
 * Maps a Kitsu ID (`kitsu:6448:10`) or IMDb/TMDB ID into all canonical IDs for multi-provider search.
 */
async function resolveMediaIds(type, id) {
  const result = {
    originalType: type,
    originalId: id,
    searchType: type,
    searchId: id,
    imdbId: null,
    tmdbId: null,
    season: null,
    episode: null,
    isAnime: false,
    cacheKeys: [id],
  };

  if (id.startsWith('kitsu:')) {
    result.isAnime = true;
    const [, show, ep] = id.split(':');
    if (show) {
      let meta = kitsuCache.get(show);
      if (!meta) {
        try {
          meta = (await fetchJson(`${KITSU_META}/kitsu:${show}.json`)).meta || {};
          kitsuCache.set(show, meta);
        } catch (e) {
          console.warn('kitsu meta failed:', e.message);
          meta = {};
        }
      }
      const videos = meta.videos || [];
      const video = ep ? videos.find((v) => v.id === `kitsu:${show}:${ep}`) : videos[0];
      let imdb = (video && video.imdb_id) || meta.imdb_id || null;
      let tmdb = null;

      // Enrich with ARM v2 if Kitsu meta lacked IMDb or to obtain TMDB ID for SubDL/Wyzie.
      if (!imdb || !tmdb) {
        let arm = armCache.get(show);
        if (!arm) {
          try {
            arm = await fetchJson(`${ARM_API}?source=kitsu&id=${encodeURIComponent(show)}`, {}, 3500);
            armCache.set(show, arm || {});
          } catch {
            arm = {};
          }
        }
        if (!imdb && arm.imdb) imdb = arm.imdb;
        if (arm.themoviedb) tmdb = String(arm.themoviedb);
      }

      if (imdb) {
        result.imdbId = imdb;
        result.tmdbId = tmdb;
        if (!ep) {
          result.searchType = 'movie';
          result.searchId = imdb;
        } else {
          const season = video && video.imdbSeason != null ? Number(video.imdbSeason) : 1;
          const episode = video && video.imdbEpisode != null ? Number(video.imdbEpisode) : Number(ep);
          result.season = season;
          result.episode = episode;
          result.searchType = 'series';
          result.searchId = `${imdb}:${season}:${episode}`;
        }
        if (!result.cacheKeys.includes(result.searchId)) result.cacheKeys.push(result.searchId);
      }
    }
    return result;
  }

  if (id.startsWith('tt')) {
    const parts = id.split(':');
    result.imdbId = parts[0];
    if (parts.length >= 3) {
      result.season = Number(parts[1]) || 1;
      result.episode = Number(parts[2]) || 1;
      result.searchType = 'series';
    }
  } else if (id.startsWith('tmdb:')) {
    const parts = id.split(':');
    result.tmdbId = parts[1];
    if (parts.length >= 4) {
      result.season = Number(parts[2]) || 1;
      result.episode = Number(parts[3]) || 1;
      result.searchType = 'series';
    }
  }

  return result;
}

/**
 * Scores how likely a subtitle entry is an English Dubtitle / Closed Caption (CC/SDH/HI)
 * rather than a Japanese-audio translation.
 */
function dubtitleHintScore(item) {
  const hay = `${item.release || ''} ${item.label || ''} ${item.url || ''}`.toLowerCase();
  let score = 0;
  if (item.hi) score += 25;
  if (/\bdubtitle|\bdub[\s._-]?(cc|sub|script)|\benglish[\s._-]?\(?dub\)?/i.test(hay)) score += 40;
  if (/\b(cc|sdh|hi)\b|\[cc\]|\(cc\)|closed[\s._-]?caption/i.test(hay)) score += 24;
  if (/\b(netflix|nf|hulu|funimation|funi|crunchyroll|cr|hidive|amzn|amazon|web-dl|webrip)\b/i.test(hay)) score += 10;
  if (/\b(dual[\s._-]?audio|english[\s._-]?us|en-us)\b/i.test(hay)) score += 8;
  if (/\bsigns?\s*(&|and)\s*songs?\b|\bforced\b/i.test(hay)) score -= 20;
  return score;
}

function iso3ToIso2(lang) {
  const map = { eng: 'en', spa: 'es', fre: 'fr', ger: 'de', por: 'pt', pob: 'pt', ita: 'it', dut: 'nl' };
  return map[lang] || lang.slice(0, 2);
}

async function fetchOpenSubtitlesV3(media, extra) {
  const url = `${OPENSUBTITLES_V3}/subtitles/${media.searchType}/${encodeURIComponent(media.searchId)}${extra ? '/' + extra : ''}.json`;
  try {
    const data = await fetchJson(url, {}, 5500);
    return (data.subtitles || [])
      .filter((s) => s && s.url && s.lang)
      .map((s) => ({
        provider: 'OpenSubtitles',
        lang: s.lang,
        url: s.url,
        release: s.id || '',
        hi: /sdh|hi|_cc\b/i.test(`${s.id || ''} ${s.url || ''}`),
      }));
  } catch (e) {
    console.warn('OpenSubtitles-v3 failed:', e.message);
    return [];
  }
}

async function fetchSubDL(media, langs, apiKey) {
  if (!apiKey || (!media.imdbId && !media.tmdbId)) return [];
  try {
    const params = new URLSearchParams({
      api_key: apiKey,
      languages: langs.map((l) => iso3ToIso2(l).toUpperCase()).join(','),
      subs_per_page: '20',
      type: media.searchType === 'movie' ? 'movie' : 'tv',
    });
    if (media.imdbId) params.set('imdb_id', media.imdbId);
    else if (media.tmdbId) params.set('tmdb_id', media.tmdbId);
    if (media.season != null) params.set('season_number', String(media.season));
    if (media.episode != null) params.set('episode_number', String(media.episode));

    const data = await fetchJson(`${SUBDL_API}?${params.toString()}`, {}, 5500);
    const subs = Array.isArray(data.subtitles) ? data.subtitles : [];
    const iso2To3 = Object.fromEntries(langs.map((l) => [iso3ToIso2(l).toLowerCase(), l]));
    return subs
      .filter((s) => s && s.url)
      .map((s) => {
        const dlUrl = s.url.startsWith('http') ? s.url : `${SUBDL_DL_BASE}${s.url.startsWith('/') ? '' : '/'}${s.url}`;
        const langCode = iso2To3[(s.lang || s.language || 'en').toLowerCase().slice(0, 2)] || 'eng';
        return {
          provider: 'SubDL',
          lang: langCode,
          url: dlUrl,
          release: s.release_name || s.name || '',
          hi: Boolean(s.hi),
        };
      });
  } catch (e) {
    console.warn('SubDL failed:', e.message);
    return [];
  }
}

async function fetchWyzie(media, langs, apiKey) {
  if (!apiKey || (!media.imdbId && !media.tmdbId)) return [];
  try {
    const params = new URLSearchParams({
      id: media.imdbId || media.tmdbId,
      language: langs.map(iso3ToIso2).join(','),
      key: apiKey,
    });
    if (media.season != null) params.set('season', String(media.season));
    if (media.episode != null) params.set('episode', String(media.episode));

    const data = await fetchJson(`${WYZIE_API}?${params.toString()}`, { 'x-api-key': apiKey }, 5500);
    const list = Array.isArray(data) ? data : (data.subtitles || []);
    const iso2To3 = Object.fromEntries(langs.map((l) => [iso3ToIso2(l).toLowerCase(), l]));
    return list
      .filter((s) => s && s.url)
      .map((s) => {
        const langCode = iso2To3[(s.language || 'en').toLowerCase().slice(0, 2)] || 'eng';
        return {
          provider: 'Wyzie',
          lang: langCode,
          url: s.url,
          release: s.display || s.releaseName || s.source || '',
          hi: Boolean(s.isHearingImpaired || s.hearingImpaired),
        };
      });
  } catch (e) {
    console.warn('Wyzie failed:', e.message);
    return [];
  }
}

/**
 * Pure-Node ZIP extractor for single-subtitle .zip archives returned by SubDL/SubSource.
 * Picks the largest .srt / .vtt / .ass file inside the archive.
 */
function extractSubtitleFromZip(buf) {
  if (!Buffer.isBuffer(buf) || buf.length < 30 || buf.readUInt32LE(0) !== 0x04034b50) return null;
  // Locate End of Central Directory (EOCD) record from end of buffer.
  let eocd = -1;
  for (let i = buf.length - 22; i >= Math.max(0, buf.length - 65557); i--) {
    if (buf.readUInt32LE(i) === 0x06054b50) { eocd = i; break; }
  }
  if (eocd < 0) return null;
  const cdOffset = buf.readUInt32LE(eocd + 16);
  const cdEntries = buf.readUInt16LE(eocd + 10);

  let pos = cdOffset;
  let best = null;
  for (let i = 0; i < cdEntries && pos + 46 <= buf.length; i++) {
    if (buf.readUInt32LE(pos) !== 0x02014b50) break;
    const method = buf.readUInt16LE(pos + 10);
    const compSize = buf.readUInt32LE(pos + 20);
    const uncompSize = buf.readUInt32LE(pos + 24);
    const nameLen = buf.readUInt16LE(pos + 28);
    const extraLen = buf.readUInt16LE(pos + 30);
    const commentLen = buf.readUInt16LE(pos + 32);
    const localOffset = buf.readUInt32LE(pos + 42);
    const name = buf.subarray(pos + 46, pos + 46 + nameLen).toString('utf8');
    pos += 46 + nameLen + extraLen + commentLen;

    if (!/\.(srt|vtt|ass|ssa)$/i.test(name) || name.startsWith('__MACOSX/')) continue;
    if (!best || uncompSize > best.uncompSize) {
      best = { name, method, compSize, uncompSize, localOffset };
    }
  }
  if (!best) return null;
  const lh = best.localOffset;
  if (lh + 30 > buf.length || buf.readUInt32LE(lh) !== 0x04034b50) return null;
  const lhNameLen = buf.readUInt16LE(lh + 26);
  const lhExtraLen = buf.readUInt16LE(lh + 28);
  const dataStart = lh + 30 + lhNameLen + lhExtraLen;
  const slice = buf.subarray(dataStart, dataStart + best.compSize);
  let rawBytes;
  if (best.method === 0) rawBytes = slice;
  else if (best.method === 8) rawBytes = zlib.inflateRawSync(slice);
  else return null;
  return { name: best.name, buffer: rawBytes };
}

async function fetchAggregatedSubtitles(cfg, media, extra) {
  const subdlKey = cfg.subdlKey || process.env.SUBDL_API_KEY || '';
  const wyzieKey = cfg.wyzieKey || process.env.WYZIE_API_KEY || '';
  const [osList, subdlList, wyzieList] = await Promise.all([
    fetchOpenSubtitlesV3(media, extra),
    fetchSubDL(media, cfg.langs, subdlKey),
    fetchWyzie(media, cfg.langs, wyzieKey),
  ]);

  const combined = [...subdlList, ...wyzieList, ...osList];
  const deduped = [];
  const seenUrls = new Set();
  for (const item of combined) {
    if (!item.url || seenUrls.has(item.url)) continue;
    seenUrls.add(item.url);
    deduped.push({ ...item, dubScore: dubtitleHintScore(item) });
  }

  if (cfg.preferDubtitles !== false) {
    deduped.sort((a, b) => b.dubScore - a.dubScore);
  }
  return deduped;
}

module.exports = {
  ALLOWED_SUB_HOSTS,
  resolveMediaIds,
  dubtitleHintScore,
  fetchAggregatedSubtitles,
  extractSubtitleFromZip,
};
