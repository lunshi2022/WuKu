'use strict';

const crypto = require('node:crypto');
const express = require('express');
const { classifyEntitlement } = require('./entitlement');

const QR_TTL_MS = 10 * 60 * 1000;
const LOGIN_TTL_MS = 7 * 24 * 60 * 60 * 1000;
const VIP_CACHE_TTL_MS = 2 * 60 * 1000;

function randomToken(bytes = 24) {
  return crypto.randomBytes(bytes).toString('hex');
}

function sendError(res, status, code, message) {
  return res.status(status).json({ ok: false, error: { code, message } });
}

function bearerToken(req) {
  const header = req.headers.authorization || '';
  const match = /^Bearer\s+([a-f0-9]{32,96})$/i.exec(header);
  return match ? match[1] : '';
}

function installSeed(req) {
  const raw = String(req.headers['x-install-id'] || '');
  if (/^[A-Za-z0-9._-]{8,96}$/.test(raw)) return raw;
  // A missing header still gets an isolated ephemeral device; it is never
  // mixed with a real account cookie.
  return `ephemeral-${randomToken(16)}`;
}

/**
 * Build the gateway. `upstream` is injected so tests can exercise every
 * entitlement branch without touching a real account or the network.
 */
function createApp({
  upstream,
  clock = () => Date.now(),
  logger = console,
  initialSessions = [],
  legacyGatewayUrl = process.env.LEGACY_GATEWAY_URL || '',
}) {
  const app = express();
  const legacyOrigin = typeof legacyGatewayUrl === 'string' ? legacyGatewayUrl.replace(/\/+$/, '') : '';
  app.disable('x-powered-by');
  app.use(express.json({ limit: '32kb' }));

  /** @type {Map<string, {cookie: object, key: string, createdAt: number}>} */
  const qrSessions = new Map();
  /** @type {Map<string, object>} */
  const loggedSessions = new Map();
  // Optional in-memory hand-off used by a supervised hot restart. Sessions are
  // never serialized by the gateway itself; server.js does not supply this.
  for (const seed of Array.isArray(initialSessions) ? initialSessions : []) {
    if (!seed || !/^[a-f0-9]{32,96}$/.test(String(seed.token || '')) || !seed.cookie || typeof seed.cookie !== 'object') continue;
    loggedSessions.set(seed.token, {
      cookie: { ...seed.cookie },
      createdAt: Number(seed.createdAt) || clock(),
      profile: seed.profile || null,
      vipCache: seed.vipCache || null,
    });
  }

  function purge(now) {
    for (const [id, record] of qrSessions) {
      if (now - record.createdAt > QR_TTL_MS) qrSessions.delete(id);
    }
    for (const [token, session] of loggedSessions) {
      if (now - session.createdAt > LOGIN_TTL_MS) loggedSessions.delete(token);
    }
  }

  function currentSession(req) {
    const now = clock();
    purge(now);
    const token = bearerToken(req);
    return token ? { token, session: loggedSessions.get(token) || null } : { token: '', session: null };
  }

  async function refreshVip(session, { force = false } = {}) {
    const now = clock();
    const cached = session.vipCache;
    if (!force && cached && now - cached.checkedAt < VIP_CACHE_TTL_MS) return cached;

    try {
      const state = await upstream.vipDetail(session.cookie);
      session.vipCache = { checkedAt: now, state, error: null };
    } catch (error) {
      const code = typeof error?.code === 'string' ? error.code : 'VIP_LOOKUP_FAILED';
      logger.warn?.(`[vip] lookup failed: ${code}`);
      session.vipCache = {
        checkedAt: now,
        state: { verified: false, active: false, labels: [], tier: 'unknown', expiresAt: null },
        error: code,
      };
    }
    return session.vipCache;
  }

  function accountView(session) {
    const profile = session.profile || {};
    const cache = session.vipCache || {
      checkedAt: 0,
      state: { verified: false, active: false, labels: [], tier: 'unknown', expiresAt: null },
      error: null,
    };
    return {
      authenticated: true,
      nickname: profile.nickname || '酷狗用户',
      avatarUrl: profile.avatarUrl || '',
      userId: profile.userId || String(session.cookie.userid || ''),
      vip: {
        checked: Boolean(cache.checkedAt),
        checkedAt: cache.checkedAt ? new Date(cache.checkedAt).toISOString() : null,
        verified: cache.state.verified === true,
        active: cache.state.active === true,
        tier: cache.state.tier || 'unknown',
        labels: cache.state.labels || [],
        expiresAt: cache.state.expiresAt || null,
        error: cache.error || null,
      },
    };
  }

  /**
   * Optional migration bridge for an older gateway that still owns an opaque
   * in-memory account session. Only account/daily routes are forwarded, and
   * only an opaque Bearer token is relayed — never an upstream cookie.
   */
  async function proxyLegacy(req, res) {
    const headers = { accept: 'application/json' };
    if (req.headers.authorization) headers.authorization = req.headers.authorization;
    if (req.headers['x-install-id']) headers['x-install-id'] = String(req.headers['x-install-id']);
    const init = { method: req.method, headers, signal: AbortSignal.timeout(65_000) };
    if (!['GET', 'HEAD'].includes(req.method) && req.body && typeof req.body === 'object') {
      headers['content-type'] = 'application/json';
      init.body = JSON.stringify(req.body);
    }
    const response = await fetch(`${legacyOrigin}${req.originalUrl}`, init);
    const text = await response.text();
    res.status(response.status).type('application/json').send(text);
  }

  app.get('/api/health', (req, res) => {
    res.json({
      ok: true,
      service: 'cleartune-gateway',
      version: '0.1.0',
      upstream: 'KuGouMusicApi 1.6.3 (vendored, MIT)',
      upstreamPlatform: upstream.platform,
      dailyQuota: { base: 30, memberBonus: 30 },
      serverTime: new Date(clock()).toISOString(),
    });
  });

  app.post('/api/auth/qr/start', async (req, res, next) => {
    try {
      purge(clock());
      const cookie = upstream.deviceCookieFor(installSeed(req));
      const qr = await upstream.qrCreate(cookie);
      const id = randomToken(18);
      qrSessions.set(id, { cookie, key: qr.key, createdAt: clock() });
      res.json({
        ok: true,
        qrSessionId: id,
        imageDataUri: qr.imageDataUri,
        expiresInSeconds: Math.floor(QR_TTL_MS / 1000),
        hint: '请使用官方酷狗音乐 App 扫码，并在手机上确认登录；本客户端不会看到你的密码。',
      });
    } catch (error) {
      next(error);
    }
  });

  app.get('/api/auth/qr/status', async (req, res, next) => {
    try {
      purge(clock());
      const id = String(req.query.session || '');
      const pending = qrSessions.get(id);
      if (!pending) {
        return res.json({ ok: true, status: 'expired', message: '二维码会话已过期，请重新生成。' });
      }

      const check = await upstream.qrCheck(pending.cookie, pending.key);
      if (check.code === 0) {
        qrSessions.delete(id);
        return res.json({ ok: true, status: 'expired', message: '二维码已过期，请重新生成。' });
      }
      if (check.code !== 4) {
        return res.json({ ok: true, status: check.status, message: check.status === 'scanned' ? '已扫码，请在手机上确认。' : '等待扫码…' });
      }

      qrSessions.delete(id);
      const session = {
        cookie: { ...pending.cookie, ...check.cookie },
        createdAt: clock(),
        profile: null,
        vipCache: null,
      };
      const [profileResult] = await Promise.allSettled([
        upstream.userDetail(session.cookie),
        refreshVip(session, { force: true }),
      ]);
      if (profileResult.status === 'fulfilled') session.profile = profileResult.value;
      const token = randomToken(24);
      loggedSessions.set(token, session);
      res.json({
        ok: true,
        status: 'confirmed',
        sessionToken: token,
        expiresInSeconds: Math.floor(LOGIN_TTL_MS / 1000),
        account: accountView(session),
      });
    } catch (error) {
      next(error);
    }
  });

  app.get('/api/me', async (req, res, next) => {
    try {
      const { token, session } = currentSession(req);
      if (!session && token && legacyOrigin) return await proxyLegacy(req, res);
      if (!session) return sendError(res, 401, 'UNAUTHENTICATED', '请先扫码登录。');
      await refreshVip(session, { force: req.query.refresh === '1' });
      res.json({ ok: true, account: accountView(session) });
    } catch (error) {
      next(error);
    }
  });

  app.post('/api/auth/logout', async (req, res, next) => {
    const { token, session } = currentSession(req);
    if (token && session) loggedSessions.delete(token);
    else if (token && legacyOrigin) {
      try {
        return await proxyLegacy(req, res);
      } catch (error) {
        return next(error);
      }
    }
    res.json({ ok: true });
  });

  app.get('/api/daily', async (req, res, next) => {
    try {
      const { token, session } = currentSession(req);
      if (token && !session) {
        if (legacyOrigin) return await proxyLegacy(req, res);
        return sendError(res, 401, 'SESSION_EXPIRED', '登录会话已过期，请重新扫码；当前不会用游客结果冒充账号推荐。');
      }

      const guestCookie = upstream.deviceCookieFor(installSeed(req));
      const cookie = session ? { ...guestCookie, ...session.cookie } : guestCookie;
      const daily = await upstream.dailyRecommend(cookie);

      let account = null;
      let vipCache = null;
      if (session) {
        session.cookie = { ...session.cookie, ...daily.responseCookie };
        vipCache = await refreshVip(session, { force: req.query.refresh === '1' });
        account = accountView(session);
      }

      // Public daily songs and the VIP "listen to 30 more" privilege are two
      // official batches. Only a verified, active member gets the second one;
      // the app never fills the gap with another source or forged state.
      const memberEligible = Boolean(session && vipCache && vipCache.checkedAt && vipCache.state.verified && vipCache.state.active);
      const memberBonus = {
        requested: memberEligible,
        delivered: 0,
        declaredCount: 0,
        date: null,
        source: memberEligible ? 'kugou-official-daily-more' : null,
        error: null,
      };
      let bonusItems = [];
      if (memberEligible) {
        try {
          const memberDaily = await upstream.memberDailyRecommend(daily.moreSongIds, { ...session.cookie });
          if (memberDaily.responseCookie) session.cookie = { ...session.cookie, ...memberDaily.responseCookie };
          const seen = new Set(daily.items.map((item) => item.id || item.hash).filter(Boolean));
          bonusItems = memberDaily.items.filter((item) => {
            const key = item.id || item.hash;
            if (!key) return true;
            if (seen.has(key)) return false;
            seen.add(key);
            return true;
          });
          memberBonus.delivered = bonusItems.length;
          memberBonus.declaredCount = memberDaily.declaredCount;
          memberBonus.date = memberDaily.date || daily.date || null;
        } catch (error) {
          const raw = typeof error?.code === 'string' ? error.code : error?.body?.error_code ? `UPSTREAM_${error.body.error_code}` : 'MEMBER_DAILY_UNAVAILABLE';
          memberBonus.error = /^[A-Z0-9_]+$/.test(raw) ? raw : 'MEMBER_DAILY_UNAVAILABLE';
          logger.warn?.(`[member-daily] unavailable: ${memberBonus.error}`);
        }
      }
      const items = [...daily.items, ...bonusItems];

      const entitlement = classifyEntitlement({
        authenticated: Boolean(session),
        vipState: vipCache
          ? { checked: Boolean(vipCache.checkedAt), ...vipCache.state }
          : { checked: false, active: false, verified: false },
        totalCount: items.length,
        memberBonusError: memberBonus.error,
      });

      res.json({
        ok: true,
        demo: false,
        source: 'kugou-upstream',
        fetchedAt: new Date(clock()).toISOString(),
        date: daily.date,
        coverUrl: daily.coverUrl,
        subtitle: daily.subtitle,
        declaredCount: daily.declaredCount + memberBonus.declaredCount,
        totalCount: items.length,
        account,
        entitlement,
        memberBonus,
        items,
      });
    } catch (error) {
      next(error);
    }
  });

  app.get('/api/search', async (req, res, next) => {
    try {
      const keyword = String(req.query.q || '').trim().slice(0, 80);
      if (!keyword) return sendError(res, 400, 'EMPTY_QUERY', '请输入歌名、歌手或关键词。');
      const { session } = currentSession(req);
      const cookie = session
        ? { ...upstream.deviceCookieFor(installSeed(req)), ...session.cookie }
        : upstream.deviceCookieFor(installSeed(req));
      const items = await upstream.searchSongs(keyword, cookie);
      res.json({ ok: true, query: keyword, total: items.length, items });
    } catch (error) {
      next(error);
    }
  });

  // ---------------------------------------------------------------------
  // Apple-Music-style client capabilities. Every item is real upstream data;
  // none of these routes synthesize catalogue entries or bypass paywalls.
  // ---------------------------------------------------------------------
  function requestCookie(req) {
    const { session } = currentSession(req);
    const guest = upstream.deviceCookieFor(installSeed(req));
    return session ? { ...guest, ...session.cookie } : guest;
  }

  app.get('/api/browse', async (req, res, next) => {
    try {
      const data = await upstream.browse(requestCookie(req));
      res.json({ ok: true, source: 'kugou-upstream', ...data });
    } catch (error) {
      next(error);
    }
  });

  app.get('/api/charts/:id', async (req, res, next) => {
    try {
      const data = await upstream.chartSongs(req.params.id, requestCookie(req));
      res.json({ ok: true, source: 'kugou-upstream', ...data });
    } catch (error) {
      next(error);
    }
  });

  app.get('/api/playlists/:id', async (req, res, next) => {
    try {
      const data = await upstream.playlistTracks(req.params.id, requestCookie(req));
      res.json({ ok: true, source: 'kugou-upstream', ...data });
    } catch (error) {
      next(error);
    }
  });

  app.get('/api/search/explore', async (req, res, next) => {
    try {
      const keyword = String(req.query.q || '').trim().slice(0, 80);
      if (!keyword) return sendError(res, 400, 'EMPTY_QUERY', '请输入歌名、歌手或关键词。');
      const data = await upstream.searchExplore(keyword, requestCookie(req));
      res.json({ ok: true, query: keyword, ...data });
    } catch (error) {
      next(error);
    }
  });

  app.get('/api/lyrics', async (req, res, next) => {
    try {
      const title = String(req.query.title || '').trim().slice(0, 120);
      if (!title) return sendError(res, 400, 'EMPTY_TRACK', '缺少歌曲名称，无法查找歌词。');
      const track = {
        title,
        artist: String(req.query.artist || '').trim().slice(0, 120),
        hash: String(req.query.hash || '').slice(0, 64),
        albumAudioId: String(req.query.albumAudioId || '').slice(0, 32),
        durationMs: Number(req.query.durationMs) || 0,
      };
      const lyrics = await upstream.lyricsFor(track, requestCookie(req));
      res.json({ ok: true, ...lyrics });
    } catch (error) {
      next(error);
    }
  });

  app.get('/api/song/url', async (req, res, next) => {
    try {
      const { token, session } = currentSession(req);
      if (token && !session && legacyOrigin) {
        return sendError(
          res,
          403,
          'PLAYBACK_RELOGIN_REQUIRED',
          '当前是旧版网关的登录会话，播放服务需要重新验证账号。请重新扫码登录，不会影响原账号。',
        );
      }
      const cookie = session
        ? { ...upstream.deviceCookieFor(installSeed(req)), ...session.cookie }
        : upstream.deviceCookieFor(installSeed(req));
      const result = await upstream.songUrl({
        hash: String(req.query.hash || ''),
        albumAudioId: String(req.query.albumAudioId || ''),
        albumId: String(req.query.albumId || ''),
        quality: String(req.query.quality || '128'),
      }, cookie);
      // The URL is short-lived and only returned to the authenticated device;
      // never log it or include upstream credentials in the payload.
      res.set('Cache-Control', 'no-store').json({ ok: true, ...result });
    } catch (error) {
      const code = typeof error?.code === 'string' && /^[A-Z0-9_]+$/.test(error.code) ? error.code : 'PLAYBACK_UNAVAILABLE';
      if (typeof error?.httpStatus === 'number' || error?.publicMessage) {
        logger.warn?.(`[playback] ${code}`);
        return sendError(res, error.httpStatus || 502, code, error.publicMessage || '暂时无法播放这首歌，请稍后再试。');
      }
      next(error);
    }
  });

  app.use((req, res) => sendError(res, 404, 'NOT_FOUND', '接口不存在。'));

  // Never log cookies, tokens, QR keys or upstream query strings.
  app.use((error, req, res, next) => {
    if (res.headersSent) return next(error);
    const code = typeof error?.code === 'string' && /^[A-Z0-9_]+$/.test(error.code) ? error.code : 'GATEWAY_ERROR';
    if (code !== 'UPSTREAM_REJECTED') logger.warn?.(`[gateway] ${req.path} -> ${code}`);
    if (Number.isInteger(error?.httpStatus) && typeof error?.publicMessage === 'string') {
      return sendError(res, error.httpStatus, code, error.publicMessage);
    }
    const isUpstream = code === 'UPSTREAM_REJECTED' || code === 'EMPTY_UPSTREAM_RESPONSE' || code === 'BAD_DAILY_RESPONSE';
    sendError(res, isUpstream ? 502 : 500, code, isUpstream ? '酷狗上游暂时拒绝了请求，请稍后重试。' : '网关暂时无法完成请求。');
  });

  return app;
}

module.exports = { createApp, QR_TTL_MS, LOGIN_TTL_MS, VIP_CACHE_TTL_MS };
