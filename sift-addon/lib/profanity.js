// Shared profanity matcher. Works as a classic script (content scripts, pages) – exposes globalThis.PF
(function (g) {
  // "*" at end = any suffix, "*" at start = any prefix. Plain = exact word.
  const LISTS = {
    mild: ['damn', 'damned', 'dammit', 'damnit', 'hell', 'hellhole', 'crap*', 'ass', 'asses', 'arse', 'piss*',
      'bloody', 'bugger*', 'badass', 'smartass', 'dumbass', 'jackass', 'butthole', 'screw you', 'sucks'],
    moderate: ['*shit*', '*bitch*', 'bastard*', '*asshole*', 'arsehole*', 'dick', 'dicks', 'dickhead*', 'douche*',
      'goddamn*', 'goddam', 'prick*', 'twat*', 'wank*', 'bollocks', 'slut*', 'whore*', 'cock', 'cocks',
      'cocksuck*', 'pussy', 'pussies', 'tits', 'titties', 'boobs', 'skank*', 'hoe', 'hoes', 'balls'],
    strong: ['*fuck*', '*fuk*', 'fck*', 'fcuk*', 'effing', 'cunt*', 'motherf*', 'nigger*', 'nigga*', 'faggot*',
      'fag', 'fags', 'retard', 'retarded', 'spic', 'spics', 'chink*', 'kike*', 'tranny', 'dyke*', 'wetback*'],
    blasphemy: ['oh my god', 'oh my gosh', 'my god', 'jesus christ', 'jesus', 'christ', 'god', 'lord', 'omg']
  };

  let rx = null;
  let allow = new Set();

  const esc = (s) => s.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
  function toPattern(w) {
    w = w.trim().toLowerCase();
    if (!w) return null;
    let pre = '', post = '';
    if (w.startsWith('*')) { pre = '[\\p{L}]*'; w = w.slice(1); }
    if (w.endsWith('*')) { post = '[\\p{L}\']*'; w = w.slice(0, -1); }
    return pre + esc(w).replace(/\s+/g, '[\\s\\-]+') + post;
  }

  function configure(opts = {}) {
    const levels = opts.levels || { mild: true, moderate: true, strong: true, blasphemy: false };
    let words = [];
    for (const k of Object.keys(LISTS)) if (levels[k]) words = words.concat(LISTS[k]);
    words = words.concat(opts.custom || []);
    allow = new Set((opts.allow || []).map((w) => w.trim().toLowerCase()).filter(Boolean));
    const pats = words.map(toPattern).filter(Boolean).sort((a, b) => b.length - a.length);
    // masked words that are already censored by the source: f**k, s***, sh*t, b!tch
    pats.push('[\\p{L}]{1,3}[*#@$%!]{2,}[\\p{L}]{0,3}', '[\\p{L}]{1,3}\\*[\\p{L}]{1,4}');
    rx = new RegExp('(?<![\\p{L}\\p{N}])(?:' + pats.join('|') + ')(?![\\p{L}\\p{N}])', 'giu');
  }

  function find(text) {
    if (!rx) configure();
    const out = [];
    if (!text) return out;
    rx.lastIndex = 0;
    let m;
    while ((m = rx.exec(text))) {
      if (m[0].length === 0) { rx.lastIndex++; continue; }
      if (!allow.has(m[0].toLowerCase())) out.push({ start: m.index, end: m.index + m[0].length, word: m[0] });
    }
    return out;
  }

  const GRAWLIX = '#$%&@!';
  function mask(word, style) {
    switch (style) {
      case 'first': return word[0] + word.slice(1).replace(/\S/g, '*');
      case 'grawlix': return word.replace(/\S/g, (_, i) => GRAWLIX[i % GRAWLIX.length]);
      case 'bleep': return '[bleep]';
      case 'remove': return '';
      default: return word.replace(/\S/g, '*');
    }
  }

  function censor(text, style) {
    const hits = find(text);
    if (!hits.length) return text;
    let out = '', last = 0;
    for (const h of hits) { out += text.slice(last, h.start) + mask(h.word, style); last = h.end; }
    return (out + text.slice(last)).replace(/ {2,}/g, ' ');
  }

  g.PF = { LISTS, configure, find, censor, test: (t) => find(t).length > 0 };
})(typeof globalThis !== 'undefined' ? globalThis : self);
