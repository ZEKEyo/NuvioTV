// Vercel serverless entry: every path is routed here by vercel.json
const { handler } = require('../lib/addon.js');
module.exports = (req, res) => handler(req, res);
