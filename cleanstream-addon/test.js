// Offline end-to-end test: stubs the upstream addon, starts the server, hits every route.
const assert = require('assert');
const http = require('http');
const SRT = '1\n00:00:01,000 --> 00:00:04,000\nWhat the fuck is this?\n\n2\n00:00:05,000 --> 00:00:07,000\nHello there.\n\n3\n00:00:08,000 --> 00:00:10,000\n<i>Holy shit,</i> you bastard!\n';
globalThis.fetch = async (url) => {
  url = String(url);
  if (url.startsWith('https://opensubtitles-v3.strem.io/subtitles/series/tt0903747%3A1%3A1')) return { ok: true, json: async () => ({ subtitles: [
    { id: '1', url: 'https://subs5.strem.io/en/download/x/1', lang: 'eng' }, { id: '2', url: 'https://subs5.strem.io/x/2', lang: 'eng' }, { id: '3', url: 'https://subs5.strem.io/x/3', lang: 'spa' }] }) };
  if (url.startsWith('https://subs5.strem.io/')) return { ok: true, arrayBuffer: async () => Buffer.from(SRT) };
  throw new Error('unexpected ' + url);
};
const { handler, b64e } = require('./lib/addon.js');
const srv = http.createServer(handler).listen(0, async () => {
  const base = `http://localhost:${srv.address().port}`;
  const get = (p) => new Promise((res) => http.get(base + p, (r) => { let d = ''; r.on('data', (c) => (d += c)); r.on('end', () => res({ status: r.statusCode, body: d })); }));
  const m = JSON.parse((await get('/manifest.json')).body);
  assert.deepStrictEqual(m.resources, ['subtitles']);
  const cfg = b64e(JSON.stringify({ langs: ['eng'], style: 'first' }));
  const s = JSON.parse((await get(`/${cfg}/subtitles/series/tt0903747:1:1/filename=x.mkv.json`)).body);
  console.log(s.subtitles.map((x) => x.label + ' ' + x.lang));
  assert.strictEqual(s.subtitles.length, 3);
  const clean = await get(new URL(s.subtitles[0].url).pathname);
  console.log('--- clean.srt ---\n' + clean.body.replace(/⁠/g, '⟦MUTE⟧'));
  assert(!/fuck|shit|bastard/i.test(clean.body));
  const mute = await get(new URL(s.subtitles[1].url).pathname);
  console.log('--- mute.srt ---\n' + mute.body.replace(/⁠/g, '⟦MUTE⟧'));
  assert.strictEqual((await get(`/file/${b64e('http://169.254.169.254/x')}/clean.srt`)).status, 400);
  assert((await get('/configure')).body.includes('Clean Stream'));
  console.log('ALL OK'); srv.close();
});
