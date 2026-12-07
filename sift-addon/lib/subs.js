// Subtitle parsing + profanity interval builder. Classic script, exposes globalThis.SUBS
(function (g) {
  function ts(s) {
    s = s.trim().replace(',', '.');
    const p = s.split(':').map(Number);
    if (p.some(isNaN)) return NaN;
    return p.length === 3 ? p[0] * 3600 + p[1] * 60 + p[2] : p.length === 2 ? p[0] * 60 + p[1] : p[0];
  }

  function parseASS(text) {
    const cues = [];
    let fmt = null;
    for (const line of text.split('\n')) {
      if (/^Format:/i.test(line) && !fmt) fmt = null;
      if (/^\[Events\]/i.test(line)) fmt = 'pending';
      if (fmt === 'pending' && /^Format:/i.test(line)) {
        fmt = line.slice(7).split(',').map((s) => s.trim().toLowerCase());
        continue;
      }
      if (/^Dialogue:/i.test(line) && Array.isArray(fmt)) {
        const parts = line.slice(9).split(',');
        const textIdx = fmt.indexOf('text');
        const rec = {};
        fmt.forEach((k, i) => { rec[k] = i === textIdx ? parts.slice(i).join(',') : (parts[i] || '').trim(); });
        const t = (rec.text || '').replace(/\{[^}]*\}/g, '').replace(/\\N/gi, '\n').replace(/\\h/g, ' ');
        cues.push({ start: ts(rec.start), end: ts(rec.end), text: t });
      }
    }
    return cues.filter((c) => !isNaN(c.start)).sort((a, b) => a.start - b.start);
  }

  function parse(text, name = '') {
    text = text.replace(/^﻿/, '').replace(/\r\n?/g, '\n');
    if (/\.(ass|ssa)$/i.test(name) || /^\[Script Info\]/m.test(text)) return parseASS(text);
    const cues = [];
    const blocks = text.split(/\n{2,}/);
    const re = /((?:\d+:)?\d{1,2}:\d{2}[.,]\d{1,3})\s*-->\s*((?:\d+:)?\d{1,2}:\d{2}[.,]\d{1,3})/;
    for (const b of blocks) {
      const lines = b.split('\n');
      const i = lines.findIndex((l) => re.test(l));
      if (i < 0) continue;
      const m = lines[i].match(re);
      const body = lines.slice(i + 1).join('\n').trim();
      if (!body) continue;
      cues.push({ start: ts(m[1]), end: ts(m[2]), text: body });
    }
    return cues.sort((a, b) => a.start - b.start);
  }

  const strip = (t) => t.replace(/<[^>]*>/g, '').replace(/\{[^}]*\}/g, '');

  // Build mute intervals for a cue. mode 'word' estimates word timing from char position.
  function intervalsFor(cue, opts) {
    const plain = strip(cue.text);
    const hits = PF.find(plain);
    if (!hits.length) return [];
    const pad = opts.padding ?? 0.3;
    if (opts.muteMode === 'line') return [{ s: cue.start - 0.1, e: cue.end + 0.1, w: hits.map((h) => h.word).join(', ') }];
    const L = Math.max(plain.length, 1), d = cue.end - cue.start;
    return hits.map((h) => ({
      s: Math.max(cue.start, cue.start + d * (h.start / L) - pad) - 0.05,
      e: Math.min(cue.end, cue.start + d * (h.end / L) + pad) + 0.05,
      w: h.word
    }));
  }

  function merge(iv) {
    iv = iv.slice().sort((a, b) => a.s - b.s);
    const out = [];
    for (const x of iv) {
      const l = out[out.length - 1];
      if (l && x.s <= l.e + 0.05) { l.e = Math.max(l.e, x.e); l.w += ', ' + x.w; } else out.push({ ...x });
    }
    return out;
  }

  // binary search: is t inside any merged interval
  function inside(merged, t) {
    let lo = 0, hi = merged.length - 1;
    while (lo <= hi) {
      const mid = (lo + hi) >> 1, x = merged[mid];
      if (t < x.s) hi = mid - 1; else if (t >= x.e) lo = mid + 1; else return x;
    }
    return null;
  }

  g.SUBS = { parse, strip, intervalsFor, merge, inside };
})(typeof globalThis !== 'undefined' ? globalThis : self);
