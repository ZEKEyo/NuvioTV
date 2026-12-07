// Turns a subtitle file into a censored SRT. Every stretch of time where a swear word is spoken
// gets its own cue ending in an invisible U+2060 marker, which the patched Nuvio player mutes on.
require('./profanity.js');
require('./subs.js');
const { PF, SUBS } = globalThis;

const MARK = '\u2060';

function fmt(t) {
  t = Math.max(0, t);
  const ms = Math.round(t * 1000);
  const h = Math.floor(ms / 3600000), m = Math.floor(ms / 60000) % 60, s = Math.floor(ms / 1000) % 60;
  const p = (n, w = 2) => String(n).padStart(w, '0');
  return `${p(h)}:${p(m)}:${p(s)},${p(ms % 1000, 3)}`;
}

/**
 * @param {string} text  original subtitle file (srt/vtt/ass)
 * @param {object} cfg   { levels, custom, allow, style, mode:'word'|'line', pad, muteOnly }
 * @returns {{srt: string, mutes: number}}
 */
function cleanSubtitles(text, cfg, name = '') {
  PF.configure({ levels: cfg.levels, custom: cfg.custom, allow: cfg.allow });
  const cues = SUBS.parse(text, name);
  const out = [];
  let mutes = 0;
  const emit = (s, e, t) => { if (e - s >= 0.04 && t) out.push({ s, e, t }); };

  for (const c of cues) {
    const shown = cfg.muteOnly ? '' : PF.censor(c.text, cfg.style || 'full');
    const windows = SUBS.merge(SUBS.intervalsFor({ start: c.start, end: c.end, text: c.text }, { padding: cfg.pad ?? 0.3, muteMode: cfg.mode || 'word' }))
      .map((w) => ({ s: Math.max(c.start, w.s), e: Math.min(c.end, w.e) }))
      .filter((w) => w.e > w.s);
    if (!windows.length) { emit(c.start, c.end, shown); continue; }
    let cur = c.start;
    for (const w of windows) {
      emit(cur, w.s, shown);
      emit(w.s, w.e, shown + MARK);
      cur = w.e; mutes++;
    }
    emit(cur, c.end, shown);
  }
  // SRT can't hold overlapping cues well in every player; they are already ordered by start time.
  const srt = out.map((c, i) => `${i + 1}\n${fmt(c.s)} --> ${fmt(c.e)}\n${c.t}\n`).join('\n');
  return { srt, mutes };
}

module.exports = { cleanSubtitles, MARK };
