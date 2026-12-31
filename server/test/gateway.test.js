'use strict';

const test = require('node:test');
const assert = require('node:assert/strict');
const { createApp } = require('../src/app');

const HEADERS = { 'content-type': 'application/json', 'x-install-id': 'test-install-0001' };

function fakeUpstream() {
  const state = {
    dailyCount: 30,
    memberCount: 30,
    memberFails: false,
    memberCalls: 0,
    memberCookies: [],
    memberSeedIds: [],
    vip: { verified: true, active: true, tier: 'svip', labels: ['SVIP'], expiresAt: '2027-01-01 00:00:00' },
    vipFails: false,
    qrCode: 1,
    mode: 'member',
  };
  return {
    state,
    platform: 'standard',
    deviceCookieFor: (seed) => ({ KUGOU_API_MID: `mid-${seed}`, KUGOU_API_DEV: 'TESTDEVICE' }),
    async qrCreate() {
      return { key: 'do-not-leak-this-key', imageDataUri: 'data:image/png;base64,TEST' };
    },
    async qrCheck(cookie) {
      if (state.qrCode !== 4) return { code: state.qrCode, status: state.qrCode === 2 ? 'scanned' : 'waiting', cookie };
      return {
        code: 4,
        status: 'confirmed',
        cookie: { ...cookie, token: 'secret-token', userid: '90001' },
      };
    },
    async userDetail() {
      return { nickname: '音浪测试员', avatarUrl: '', userId: '90001' };
    },
    async vipDetail() {
      if (state.vipFails) {
        const error = new Error('lookup failed');
        error.code = 'UPSTREAM_REJECTED';
        throw error;
      }
      return state.vip;
    },
    async dailyRecommend(cookie) {
      const authenticated = Boolean(cookie.token);
      const count = authenticated ? state.dailyCount : 30;
      return {
        date: '20261217',
        coverUrl: 'https://example.invalid/daily.jpg',
        subtitle: '',
        declaredCount: count,
        moreSongIds: Array.from({ length: count }, (_, index) => 700000000 + index + 1),
        items: Array.from({ length: count }, (_, index) => ({
          id: `HASH${String(index + 1).padStart(3, '0')}`,
          hash: `HASH${String(index + 1).padStart(3, '0')}`,
          title: `真实上游测试曲目 ${index + 1}`,
          artist: '测试歌手',
          album: '测试专辑',
          coverUrl: '',
          durationMs: 180000,
          audioId: String(index + 1),
          albumId: '',
        })),
        responseCookie: cookie,
      };
    },
    async memberDailyRecommend(songIds, cookie) {
      state.memberCalls += 1;
      state.memberCookies.push(cookie);
      state.memberSeedIds.push(songIds);
      if (state.memberFails) {
        const error = new Error('VIP bonus endpoint failed');
        error.code = 'UPSTREAM_REJECTED';
        throw error;
      }
      return {
        date: '20261217',
        coverUrl: 'https://example.invalid/member-daily.jpg',
        subtitle: '',
        declaredCount: state.memberCount,
        items: Array.from({ length: state.memberCount }, (_, index) => ({
          id: `VIPHASH${String(index + 1).padStart(3, '0')}`,
          hash: `VIPHASH${String(index + 1).padStart(3, '0')}`,
          title: `官方会员特权加赠 ${index + 1}`,
          artist: '测试歌手',
          album: '测试专辑',
          coverUrl: '',
          durationMs: 180000,
          audioId: `vip-${index + 1}`,
          albumId: '',
        })),
        responseCookie: cookie,
      };
    },
    async searchSongs(keyword) {
      return [{ id: 'SEARCH1', hash: 'SEARCH1', title: keyword, artist: '测试歌手', album: '', coverUrl: '', durationMs: 0, audioId: '', albumId: '' }];
    },
  };
}

async function withServer(fn) {
  const upstream = fakeUpstream();
  const app = createApp({ upstream, clock: () => Date.parse('2026-12-17T11:30:00Z'), logger: { warn() {} } });
  const server = await new Promise((resolve) => {
    const listening = app.listen(0, '127.0.0.1', () => resolve(listening));
  });
  const base = `http://127.0.0.1:${server.address().port}`;
  try {
    await fn({ base, upstream, state: upstream.state });
  } finally {
    await new Promise((resolve) => server.close(resolve));
  }
}

async function json(path, options = {}) {
  const response = await fetch(`${options.base}${path}`, {
    ...options,
    headers: { ...HEADERS, ...(options.headers || {}) },
  });
  return { response, body: await response.json() };
}

test('health and guest daily return live-shaped data without an account', async () => {
  await withServer(async ({ base }) => {
    const health = await json('/api/health', { base });
    assert.equal(health.response.status, 200);
    assert.equal(health.body.upstreamPlatform, 'standard');
    assert.deepEqual(health.body.dailyQuota, { base: 30, memberBonus: 30 });

    const guest = await json('/api/daily', { base });
    assert.equal(guest.response.status, 200);
    assert.equal(guest.body.demo, false);
    assert.equal(guest.body.totalCount, 30);
    assert.equal(guest.body.account, null);
    assert.equal(guest.body.entitlement.status, 'guest');
    assert.equal(guest.body.items.length, 30);
  });
});

test('QR login creates an opaque server session and keeps secrets out of responses', async () => {
  await withServer(async ({ base, state }) => {
    const started = await json('/api/auth/qr/start', { base, method: 'POST' });
    assert.equal(started.response.status, 200);
    assert.equal(started.body.ok, true);
    assert.equal(started.body.imageDataUri, 'data:image/png;base64,TEST');
    assert.equal(JSON.stringify(started.body).includes('do-not-leak-this-key'), false);

    const waiting = await json(`/api/auth/qr/status?session=${started.body.qrSessionId}`, { base });
    assert.equal(waiting.body.status, 'waiting');

    state.qrCode = 4;
    const confirmed = await json(`/api/auth/qr/status?session=${started.body.qrSessionId}`, { base });
    assert.equal(confirmed.response.status, 200);
    assert.equal(confirmed.body.status, 'confirmed');
    assert.match(confirmed.body.sessionToken, /^[a-f0-9]{48}$/);
    assert.equal(confirmed.body.account.nickname, '音浪测试员');
    assert.equal(confirmed.body.account.vip.active, true);
    assert.deepEqual(confirmed.body.account.vip.labels, ['SVIP']);
    assert.equal(JSON.stringify(confirmed.body).includes('secret-token'), false);

    const reused = await json(`/api/auth/qr/status?session=${started.body.qrSessionId}`, { base });
    assert.equal(reused.body.status, 'expired');
  });
});

test('entitled account receives the public 30 plus the official VIP bonus 30 from /more', async () => {
  await withServer(async ({ base, state }) => {
    state.dailyCount = 30;
    state.memberCount = 30;
    const started = await json('/api/auth/qr/start', { base, method: 'POST' });
    state.qrCode = 4;
    const login = await json(`/api/auth/qr/status?session=${started.body.qrSessionId}`, { base });
    const auth = { Authorization: `Bearer ${login.body.sessionToken}` };

    const daily = await json('/api/daily', { base, headers: auth });
    assert.equal(daily.response.status, 200);
    assert.equal(daily.body.totalCount, 60);
    assert.equal(daily.body.declaredCount, 60);
    assert.equal(daily.body.items.length, 60);
    assert.equal(daily.body.items[0].title, '真实上游测试曲目 1');
    assert.equal(daily.body.items[29].title, '真实上游测试曲目 30');
    assert.equal(daily.body.items[30].title, '官方会员特权加赠 1');
    assert.equal(daily.body.items[59].title, '官方会员特权加赠 30');
    assert.equal(new Set(daily.body.items.map((item) => item.id)).size, 60);
    assert.equal(daily.body.entitlement.status, 'member_bonus_received');
    assert.equal(daily.body.entitlement.baseReceived, 30);
    assert.equal(daily.body.entitlement.bonusReceived, 30);
    assert.equal(daily.body.entitlement.bonusError, null);
    assert.deepEqual(daily.body.memberBonus, {
      requested: true,
      delivered: 30,
      declaredCount: 30,
      date: '20261217',
      source: 'kugou-official-daily-more',
      error: null,
    });
    assert.equal(daily.body.account.vip.active, true);
    assert.equal(state.memberCalls, 1);
    assert.equal(state.memberCookies[0].token, 'secret-token');
    assert.deepEqual(state.memberSeedIds[0], Array.from({ length: 30 }, (_, index) => 700000000 + index + 1));
  });
});

test('verified member whose VIP bonus call returns no extra songs gets an explicit missing-bonus state', async () => {
  await withServer(async ({ base, state }) => {
    state.dailyCount = 30;
    state.memberCount = 0;
    const started = await json('/api/auth/qr/start', { base, method: 'POST' });
    state.qrCode = 4;
    const login = await json(`/api/auth/qr/status?session=${started.body.qrSessionId}`, { base });
    const daily = await json('/api/daily', { base, headers: { Authorization: `Bearer ${login.body.sessionToken}` } });
    assert.equal(daily.body.totalCount, 30);
    assert.equal(daily.body.entitlement.status, 'member_bonus_missing');
    assert.equal(daily.body.entitlement.bonusExpected, 30);
    assert.equal(daily.body.entitlement.bonusReceived, 0);
    assert.equal(daily.body.memberBonus.requested, true);
    assert.equal(daily.body.memberBonus.error, null);
  });
});

test('a failed VIP bonus request keeps the base list and reports retryable unavailability', async () => {
  await withServer(async ({ base, state }) => {
    state.memberFails = true;
    const started = await json('/api/auth/qr/start', { base, method: 'POST' });
    state.qrCode = 4;
    const login = await json(`/api/auth/qr/status?session=${started.body.qrSessionId}`, { base });
    const auth = { Authorization: `Bearer ${login.body.sessionToken}` };

    let daily = await json('/api/daily', { base, headers: auth });
    assert.equal(daily.response.status, 200);
    assert.equal(daily.body.items.length, 30);
    assert.equal(daily.body.totalCount, 30);
    assert.equal(daily.body.declaredCount, 30);
    assert.equal(daily.body.entitlement.status, 'member_bonus_unavailable');
    assert.equal(daily.body.entitlement.bonusError, 'UPSTREAM_REJECTED');
    assert.equal(daily.body.entitlement.bonusReceived, 0);
    assert.equal(daily.body.memberBonus.error, 'UPSTREAM_REJECTED');
    assert.equal(daily.body.memberBonus.delivered, 0);
    assert.match(daily.body.entitlement.detail, /基础推荐 30 首已正常展示/);
    assert.match(daily.body.entitlement.detail, /没有用其他歌曲补位/);
    assert.equal(JSON.stringify(daily.body).includes('secret-token'), false);

    state.memberFails = false;
    daily = await json('/api/daily?refresh=1', { base, headers: auth });
    assert.equal(daily.body.totalCount, 60);
    assert.equal(daily.body.entitlement.status, 'member_bonus_received');
    assert.equal(daily.body.entitlement.bonusReceived, 30);
    assert.equal(state.memberCalls, 2);
  });
});

test('non-member, failed VIP lookup and expired sessions do not masquerade as entitled', async () => {
  await withServer(async ({ base, state }) => {
    const started = await json('/api/auth/qr/start', { base, method: 'POST' });
    state.qrCode = 4;
    state.vip = { verified: true, active: false, tier: 'none', labels: [], expiresAt: null };
    const login = await json(`/api/auth/qr/status?session=${started.body.qrSessionId}`, { base });
    const auth = { Authorization: `Bearer ${login.body.sessionToken}` };
    let daily = await json('/api/daily', { base, headers: auth });
    assert.equal(daily.body.entitlement.status, 'not_member');
    assert.equal(daily.body.memberBonus.requested, false);
    assert.equal(state.memberCalls, 0);

    state.vipFails = true;
    daily = await json('/api/daily?refresh=1', { base, headers: auth });
    assert.equal(daily.body.entitlement.status, 'unverified');
    assert.equal(daily.body.account.vip.verified, false);
    assert.equal(daily.body.memberBonus.requested, false);
    assert.equal(state.memberCalls, 0);

    const expired = await json('/api/daily', { base, headers: { Authorization: 'Bearer 000000000000000000000000000000000000000000000000' } });
    assert.equal(expired.response.status, 401);
    assert.equal(expired.body.error.code, 'SESSION_EXPIRED');

    const guest = await json('/api/daily', { base });
    assert.equal(guest.body.entitlement.status, 'guest');
    assert.equal(guest.body.totalCount, 30);
    assert.equal(guest.body.memberBonus.requested, false);
    assert.equal(state.memberCalls, 0);
  });
});

test('search and logout endpoints work with the server-side session', async () => {
  await withServer(async ({ base, state }) => {
    const started = await json('/api/auth/qr/start', { base, method: 'POST' });
    state.qrCode = 4;
    const login = await json(`/api/auth/qr/status?session=${started.body.qrSessionId}`, { base });
    const auth = { Authorization: `Bearer ${login.body.sessionToken}` };
    const me = await json('/api/me', { base, headers: auth });
    assert.equal(me.body.account.nickname, '音浪测试员');

    const search = await json('/api/search?q=%E6%B5%B7%E9%98%94%E5%A4%A9%E7%A9%BA', { base, headers: auth });
    assert.equal(search.response.status, 200);
    assert.equal(search.body.items[0].title, '海阔天空');

    await json('/api/auth/logout', { base, method: 'POST', headers: auth });
    const afterLogout = await json('/api/me', { base, headers: auth });
    assert.equal(afterLogout.response.status, 401);
  });
});
