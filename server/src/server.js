'use strict';

require('dotenv').config({ quiet: true });

const { createApp } = require('./app');
const upstream = require('./upstream');

// The v2 Apple-Music-inspired client and gateway default to 8788. Existing
// deployments can still pin PORT=8787.
const PORT = Number(process.env.PORT || 8788);
const HOST = process.env.HOST || '127.0.0.1';

const app = createApp({ upstream: { ...upstream, platform: upstream.UPSTREAM_PLATFORM } });
const server = app.listen(PORT, HOST, () => {
  console.log(`[cleartune-gateway] http://${HOST}:${PORT} | upstream=${upstream.UPSTREAM_PLATFORM}`);
});

function shutdown() {
  server.close(() => process.exit(0));
}

process.on('SIGINT', shutdown);
process.on('SIGTERM', shutdown);
