// Configure page: pick options, get the URL to paste into Nuvio (or Stremio).
const LANGS = [['eng', 'English'], ['spa', 'Spanish'], ['fre', 'French'], ['ger', 'German'], ['por', 'Portuguese'],
  ['pob', 'Portuguese (BR)'], ['ita', 'Italian'], ['dut', 'Dutch']];

function configurePage(cfg, origin) {
  const esc = (s) => String(s || '').replace(/[&<>"]/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[c]));
  return `<!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Sift – Nuvio Profanity Filter & Dubtitle Hub</title>
<style>
 body{font:16px system-ui,sans-serif;background:#0e1014;color:#eceef2;max-width:560px;margin:0 auto;padding:24px}
 h1{font-size:24px;margin:0 0 4px} p{color:#a3a9b6} fieldset{border:1px solid #2a2f3a;border-radius:12px;margin:16px 0;padding:12px 16px}
 legend{color:#a3a9b6;font-size:13px;text-transform:uppercase;letter-spacing:.06em} label{display:block;margin:8px 0}
 select,input[type=text],input[type=number]{background:#171a21;color:#eee;border:1px solid #333a48;border-radius:8px;padding:8px;font:inherit;width:100%;box-sizing:border-box}
 button,a.btn{display:inline-block;background:#4263eb;color:#fff;border:0;border-radius:10px;padding:12px 16px;font:inherit;text-decoration:none;cursor:pointer;margin:4px 4px 4px 0}
 code{display:block;word-break:break-all;background:#171a21;padding:10px;border-radius:8px;font-size:13px;margin-top:8px}
 .grid{display:grid;grid-template-columns:1fr 1fr}
 .hint{font-size:13px;color:#8c93a3;margin:4px 0 8px}
</style></head><body>
<h1>🔇 Nuvio Sift</h1>
<p>Profanity-filtered subtitles &amp; anime Dubtitle Hub for Nuvio (iPhone &amp; Android TV) and Stremio — by ZEKEyo.</p>
<form id="f">
<fieldset><legend>Subtitle languages</legend><div class="grid">
${LANGS.map(([c, n]) => `<label><input type="checkbox" name="lang" value="${c}" ${cfg.langs.includes(c) ? 'checked' : ''}> ${n}</label>`).join('')}
</div></fieldset>
<fieldset><legend>Profanity Filter</legend><div class="grid">
<label><input type="checkbox" name="lv" value="mild" ${cfg.levels.mild ? 'checked' : ''}> Mild (damn, hell)</label>
<label><input type="checkbox" name="lv" value="moderate" ${cfg.levels.moderate ? 'checked' : ''}> Moderate (s-word)</label>
<label><input type="checkbox" name="lv" value="strong" ${cfg.levels.strong ? 'checked' : ''}> Strong (f-word, slurs)</label>
<label><input type="checkbox" name="lv" value="blasphemy" ${cfg.levels.blasphemy ? 'checked' : ''}> Religious (OMG)</label></div>
<label>Extra words (comma separated, * = wildcard)<input type="text" name="custom" value="${esc(cfg.custom.join(', '))}"></label>
<label>Never filter<input type="text" name="allow" value="${esc(cfg.allow.join(', '))}"></label>
</fieldset>
<fieldset><legend>Dubtitles &amp; Optional Providers</legend>
<label><input type="checkbox" name="preferDubtitles" ${cfg.preferDubtitles !== false ? 'checked' : ''}> Prefer CC / SDH / Dubtitle tracks first (best for anime dubs)</label>
<label><input type="checkbox" name="rawDubtitles" ${cfg.rawDubtitles !== false ? 'checked' : ''}> Also offer uncensored (raw) CC &amp; cached AI dubtitles for anime</label>
<p class="hint">Optional: paste free API keys below to sweep SubDL (CC/HI) and Wyzie alongside OpenSubtitles &amp; the Sift Dubtitle Cache.</p>
<label>SubDL API key (free at subdl.com)<input type="text" name="subdlKey" value="${esc(cfg.subdlKey)}" placeholder="optional"></label>
<label>Wyzie API key (free at sub.wyzie.io/redeem)<input type="text" name="wyzieKey" value="${esc(cfg.wyzieKey)}" placeholder="optional"></label>
</fieldset>
<fieldset><legend>Formatting &amp; Timing</legend>
<label>Censor style <select name="style">
${[['full', '****'], ['first', 'f***'], ['grawlix', '#$%&!'], ['bleep', '[bleep]'], ['remove', 'remove the word']].map(([v, n]) => `<option value="${v}" ${cfg.style === v ? 'selected' : ''}>${n}</option>`).join('')}
</select></label>
<label>Mute <select name="mode"><option value="word" ${cfg.mode === 'word' ? 'selected' : ''}>just the word</option><option value="line" ${cfg.mode === 'line' ? 'selected' : ''}>the whole subtitle line (safest)</option></select></label>
<label>Extra mute padding (seconds)<input type="number" name="pad" step="0.05" min="0" max="2" value="${cfg.pad}"></label>
<label>Subtitle choices per language<input type="number" name="perLang" min="1" max="15" value="${cfg.perLang}"></label>
<label><input type="checkbox" name="muteOnly" ${cfg.muteOnly ? 'checked' : ''}> Also offer a "mute only" track (mutes profanity without showing subtitles)</label>
</fieldset>
</form>
<div id="out"></div>
<script>
const f=document.getElementById('f'),out=document.getElementById('out');
function b64u(s){return btoa(unescape(encodeURIComponent(s))).replace(/\\+/g,'-').replace(/\\//g,'_').replace(/=+$/,'')}
function render(){
 const d=new FormData(f), list=k=>(d.get(k)||'').split(',').map(s=>s.trim()).filter(Boolean);
 const cfg={langs:d.getAll('lang'),levels:{mild:false,moderate:false,strong:false,blasphemy:false},custom:list('custom'),allow:list('allow'),
  style:d.get('style'),mode:d.get('mode'),pad:Number(d.get('pad'))||0,perLang:Number(d.get('perLang'))||6,muteOnly:!!d.get('muteOnly'),
  preferDubtitles:!!d.get('preferDubtitles'),rawDubtitles:!!d.get('rawDubtitles')};
 const subdl=(d.get('subdlKey')||'').trim(); if(subdl) cfg.subdlKey=subdl;
 const wyzie=(d.get('wyzieKey')||'').trim(); if(wyzie) cfg.wyzieKey=wyzie;
 d.getAll('lv').forEach(l=>cfg.levels[l]=true);
 if(!cfg.langs.length)cfg.langs=['eng'];
 const url=${JSON.stringify(origin)}+'/'+b64u(JSON.stringify(cfg))+'/manifest.json';
 out.innerHTML='<fieldset><legend>Install</legend><p>In Nuvio: <b>Settings → Addons → Install addon</b>, then paste this URL:</p><code id="u"></code>'+
  '<button type="button" id="copy">Copy URL</button><a class="btn" id="st">Open in Stremio</a></fieldset>';
 document.getElementById('u').textContent=url;
 document.getElementById('st').href=url.replace(/^https?:/,'stremio:');
 document.getElementById('copy').onclick=()=>navigator.clipboard.writeText(url).then(()=>document.getElementById('copy').textContent='Copied ✓');
}
f.addEventListener('input',render);render();
</script></body></html>`;
}

module.exports = { configurePage };
