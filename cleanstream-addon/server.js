// Run locally:  node server.js   (then open http://<this-pc-ip>:7000 from your phone/TV)
const http = require('http');
const os = require('os');
const { handler } = require('./lib/addon.js');

const PORT = Number(process.env.PORT) || 7000;
http.createServer(handler).listen(PORT, '0.0.0.0', () => {
  const ips = Object.values(os.networkInterfaces()).flat().filter((i) => i && i.family === 'IPv4' && !i.internal).map((i) => i.address);
  console.log(`Clean Stream addon running:`);
  console.log(`  this PC:        http://localhost:${PORT}/configure`);
  for (const ip of ips) console.log(`  other devices:  http://${ip}:${PORT}/configure`);
});
