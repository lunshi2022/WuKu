'use strict';

const test = require('node:test');
const assert = require('node:assert/strict');
const { createApp } = require('../src/app');

async function withServer(upstream, run) {
  const app = createApp({ upstream, logger: { warn() {} } });
  const server = await new Promise((resolve) => {
    const listening = app.listen(0, '127.0.0.1', () => resolve(listening));
  });
  try {
    await run(`http://127.0.0.1:${server.address().port}`);
  } finally {
    await new Promise((resolve) => server.close(resolve));
  }
}

function lyricUpstream() {
  const calls = [];
  return {
    calls,
    platform: 'standard',
    deviceCookieFor: (seed) => ({ KUGOU_API_MID: `mid-${seed}` }),
    async lyricsFor(track, cookie) {
      calls.push({ track, cookie });
      return {
        available: true,
        lyricId: 'fixture-42',
        format: 'krc',
        lines: [{ timeMs: 1000, endMs: 5000, text: 'Hello world!', words: [
          { startMs: 1000, endMs: 1500, text: 'Hello' },
          { startMs: 1500, endMs: 1900, text: ' ' },
          { startMs: 1900, endMs: 3000, text: 'world' },
          { startMs: 3000, endMs: 3900, text: '!' },
        ] }],
      };
    },
  };
}

test('lyrics route forwards only sanitised track metadata and returns real word timings', async () => {
  const upstream = lyricUpstream();
  await withServer(upstream, async (base) => {
    const query = new URLSearchParams({ title: 'Fixture Song', artist: 'Fixture Artist', hash: 'ABC', albumAudioId: '123', durationMs: '200000', cookie: 'must-not-forward' });
    const response = await fetch(`${base}/api/lyrics?${query}`, { headers: { 'x-install-id': 'lyrics-test-install' } });
    assert.equal(response.status, 200);
    const body = await response.json();
    assert.equal(body.ok, true);
    assert.equal(body.format, 'krc');
    assert.equal(body.lines[0].words.length, 4);
    assert.equal(body.lines[0].words.map((word) => word.text).join(''), body.lines[0].text);
  });
  assert.equal(upstream.calls.length, 1);
  assert.deepEqual(upstream.calls[0].track, { title: 'Fixture Song', artist: 'Fixture Artist', hash: 'ABC', albumAudioId: '123', durationMs: 200000 });
  assert.equal(upstream.calls[0].cookie.cookie, undefined);
});

test('lyrics route rejects an empty track title with a clear client error', async () => {
  const upstream = lyricUpstream();
  await withServer(upstream, async (base) => {
    const response = await fetch(`${base}/api/lyrics?title=%20%20`, { headers: { 'x-install-id': 'lyrics-test-install' } });
    assert.equal(response.status, 400);
    const body = await response.json();
    assert.equal(body.ok, false);
    assert.equal(body.error.code, 'EMPTY_TRACK');
  });
  assert.equal(upstream.calls.length, 0);
});

function playbackUpstream() {
  return {
    platform: 'standard',
    deviceCookieFor: (seed) => ({ KUGOU_API_MID: `mid-${seed}` }),
    async songUrl(request, cookie) {
      if (request.quality === 'flac') {
        const error = new Error('not entitled');
        error.code = 'PLAYBACK_NOT_ENTITLED';
        error.httpStatus = 403;
        error.publicMessage = '当前账号没有以所选音质播放这首歌的权益。';
        throw error;
      }
      if (request.quality === '320') {
        const error = new Error('verification');
        error.code = 'PLAYBACK_VERIFICATION_REQUIRED';
        error.httpStatus = 403;
        error.publicMessage = '需要完成播放安全验证。';
        throw error;
      }
      return { url: 'https://audio.invalid/fixture.mp3', quality: request.quality, source: 'fixture' };
    },
  };
}

test('song URL route returns a resolved URL without caching and surfaces honest entitlement failures', async () => {
  await withServer(playbackUpstream(), async (base) => {
    const headers = { 'x-install-id': 'playback-test-install' };
    const ok = await fetch(`${base}/api/song/url?hash=ABC&quality=128`, { headers });
    assert.equal(ok.status, 200);
    assert.equal(ok.headers.get('cache-control'), 'no-store');
    const okBody = await ok.json();
    assert.equal(okBody.ok, true);
    assert.equal(okBody.quality, '128');

    const notEntitled = await fetch(`${base}/api/song/url?hash=ABC&quality=flac`, { headers });
    assert.equal(notEntitled.status, 403);
    const denied = await notEntitled.json();
    assert.equal(denied.ok, false);
    assert.equal(denied.error.code, 'PLAYBACK_NOT_ENTITLED');
    assert.match(denied.error.message, /权益/);

    const verify = await fetch(`${base}/api/song/url?hash=ABC&quality=320`, { headers });
    assert.equal(verify.status, 403);
    const verification = await verify.json();
    assert.equal(verification.error.code, 'PLAYBACK_VERIFICATION_REQUIRED');
    assert.doesNotMatch(JSON.stringify(verification), /audio\.invalid/);
  });
});
