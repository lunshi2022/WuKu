'use strict';

const { summarizeVip } = require('./entitlement');
const {
  normalizeProfile,
  normalizeDailyResponse,
  normalizeSong,
  normalizeArtist,
  normalizeAlbum,
  normalizeChart,
  normalizePlaylist,
  normalizeChartSongs,
  normalizePlaylistTracks,
  normalizeHotGroups,
} = require('./normalize');

// The upstream package reads process.env.platform while it is being loaded.
// "standard" targets the regular KuGou account/product. Set
// KUGOU_UPSTREAM_PLATFORM=lite to experiment with KuGou Concept Edition.
const UPSTREAM_PLATFORM = process.env.KUGOU_UPSTREAM_PLATFORM === 'lite' ? 'lite' : 'standard';
if (UPSTREAM_PLATFORM === 'lite') process.env.platform = 'lite';
else delete process.env.platform;

const api = require('../vendor/kugou-api/main.js');
const vendorConfig = require('../vendor/kugou-api/util/config.json');
const { cryptoMd5 } = require('../vendor/kugou-api/util/crypto');
const { calculateMid } = require('../vendor/kugou-api/util/util');

// The regular /everyday_song_recommend endpoint returns only the public
// batch (30 songs), even for a verified VIP. The official Android client
// (v11.3.2, DailyBillFragment.v() -> protocol.c.a()) gets the extra member
// privilege batch from a separate official endpoint: /everyday/api/v1/more.
// It posts the public batch's mixsongid values in `current_lists` and receives
// up to 30 additional songs. These constants mirror that client request.
const MEMBER_MORE_CLIENTVER = 11320;
const MEMBER_MORE_APPKEY = 'OIlwieks28dk2k092lksi2UIkp';

class UpstreamError extends Error {
  constructor(message, code = 'UPSTREAM_ERROR', details = null, options = {}) {
    super(message);
    this.name = 'UpstreamError';
    this.code = code;
    this.details = details;
    if (Number.isInteger(options.httpStatus)) this.httpStatus = options.httpStatus;
    if (typeof options.publicMessage === 'string') this.publicMessage = options.publicMessage;
  }
}

/**
 * Derive a stable virtual device from the app's random installation id.
 * Different installations never share a guest cookie or token.
 */
function deviceCookieFor(seed) {
  const guid = cryptoMd5(`cleartune-device:${seed}`);
  return {
    KUGOU_API_PLATFORM: UPSTREAM_PLATFORM === 'lite' ? 'lite' : '',
    KUGOU_API_MID: calculateMid(guid),
    KUGOU_API_GUID: guid,
    KUGOU_API_DEV: cryptoMd5(`cleartune-dev:${seed}`).toUpperCase().slice(0, 10),
    KUGOU_API_MAC: '02:00:00:00:00:00',
    KUGOU_API_WEBGL: BigInt(`0x${cryptoMd5(`cleartune-webgl:${seed}`).slice(0, 16)}`).toString(10),
  };
}

function assertOk(wrapper, label) {
  const body = wrapper?.body;
  if (!body || typeof body !== 'object') {
    throw new UpstreamError(`${label} returned an empty response`, 'EMPTY_UPSTREAM_RESPONSE');
  }
  if (body.status === 0 || (body.error_code && body.error_code !== 0)) {
    throw new UpstreamError(`${label} was rejected by upstream`, 'UPSTREAM_REJECTED', {
      upstreamStatus: body.status,
      errorCode: body.error_code,
    });
  }
  return body;
}

function mergeCookies(cookie, setCookies) {
  const merged = { ...cookie };
  for (const raw of Array.isArray(setCookies) ? setCookies : []) {
    const text = String(raw);
    const first = text.indexOf('=');
    if (first < 1) continue;
    const key = text.slice(0, first).trim();
    const value = text.slice(first + 1).split(';')[0].trim();
    if (key && value) merged[key] = decodeURIComponentSafe(value);
  }
  return merged;
}

function decodeURIComponentSafe(value) {
  try {
    return decodeURIComponent(value);
  } catch {
    return value;
  }
}

async function qrCreate(cookie) {
  const result = await api.login_qr_key({ cookie });
  const body = assertOk(result, 'QR key');
  const data = body.data || {};
  if (!data.qrcode || !data.qrcode_img) {
    throw new UpstreamError('QR key response omitted the image or key', 'BAD_QR_RESPONSE');
  }
  return { key: String(data.qrcode), imageDataUri: String(data.qrcode_img) };
}

async function qrCheck(cookie, key) {
  const result = await api.login_qr_check({ key, cookie });
  const body = assertOk(result, 'QR status');
  const data = body.data || {};
  const code = Number(data.status);
  const mergedCookie = mergeCookies(cookie, result.cookie);

  // Older gateway responses put credentials under data; newer ones may only
  // deliver them through Set-Cookie. Support both explicitly.
  if (code === 4) {
    if (data.token) mergedCookie.token = String(data.token);
    if (data.userid) mergedCookie.userid = String(data.userid);
    for (const keyName of ['t1', 'vip_type', 'vip_token']) {
      if (data[keyName] !== undefined && data[keyName] !== null) {
        mergedCookie[keyName] = String(data[keyName]);
      }
    }
    if (!mergedCookie.token || !mergedCookie.userid) {
      throw new UpstreamError('QR confirmed but credentials were missing', 'INCOMPLETE_QR_CREDENTIALS');
    }
  }

  const statusByCode = new Map([
    [0, 'expired'],
    [1, 'waiting'],
    [2, 'scanned'],
    [4, 'confirmed'],
  ]);
  return {
    code,
    status: statusByCode.get(code) || 'unknown',
    cookie: mergedCookie,
  };
}

async function userDetail(cookie) {
  const result = await api.user_detail({ cookie });
  const body = assertOk(result, 'User profile');
  return normalizeProfile(body);
}

async function vipDetail(cookie) {
  const result = await api.user_vip_detail({ cookie });
  const body = assertOk(result, 'VIP detail');
  return summarizeVip(body.data || {});
}

async function dailyRecommend(cookie) {
  const dailyPlatform = process.env.KUGOU_DAILY_PLATFORM || 'ios';
  const result = await api.everyday_recommend({ platform: dailyPlatform, cookie });
  const body = assertOk(result, 'Daily recommendation');
  const data = body.data || {};
  if (!Array.isArray(data.song_list)) {
    throw new UpstreamError('Daily recommendation payload had no song list', 'BAD_DAILY_RESPONSE');
  }
  const normalized = normalizeDailyResponse(body);
  return {
    ...normalized,
    rawDeclaredCount: Number(data.song_list_size) || 0,
    // Raw audio ids used by the official "listen to 30 more" endpoint.
    moreSongIds: data.song_list
      .map((song) => Number(song?.mixsongid ?? song?.album_audio_id ?? song?.audio_id ?? song?.songid))
      .filter((id) => Number.isFinite(id) && id > 0)
      .map((id) => Math.trunc(id)),
    /** Kept server-side only; never forwarded to the Android client. */
    responseCookie: mergeCookies(cookie, result.cookie),
  };
}

async function searchSongs(keyword, cookie) {
  const query = String(keyword || '').trim();
  if (!query) return [];
  const result = await api.search({
    keywords: query,
    type: 'song',
    page: 1,
    pagesize: 24,
    cookie,
  });
  const body = assertOk(result, 'Search');
  const data = body.data || {};
  const list = data.info || data.lists || data.song_list || data.list || [];
  return (Array.isArray(list) ? list : []).map(normalizeSong).filter((song) => song.hash);
}

/**
 * Claim the official VIP "listen to 30 more songs" privilege batch for today.
 * The caller must pass the raw mixsongid values of the public daily batch and
 * an already verified, active member session. The upstream decides whether
 * and how many extra songs to deliver; nothing is synthesized here.
 */
async function memberDailyRecommend(songIds, cookie) {
  const seedIds = (Array.isArray(songIds) ? songIds : [])
    .map((id) => Number(id))
    .filter((id) => Number.isFinite(id) && id > 0)
    .map((id) => Math.trunc(id));
  if (seedIds.length === 0) {
    throw new UpstreamError('Member bonus requires the public daily song ids', 'BAD_MEMBER_DAILY_INPUT');
  }
  const appid = vendorConfig.appid;
  const clientver = MEMBER_MORE_CLIENTVER;
  const clienttime = Math.floor(Date.now() / 1000);
  const userid = Number(cookie?.userid) || 0;
  const mid = cookie?.KUGOU_API_MID || '';
  const body = {
    appid,
    clientver,
    platform: 'android',
    clienttime,
    key: cryptoMd5(`${appid}${MEMBER_MORE_APPKEY}${clientver}${clienttime}`),
    userid,
    mid,
    area_code: 1,
    fakem: '',
    current_lists: seedIds.map((songid) => ({ songid })),
  };
  const result = await api.createRequest({
    baseURL: 'http://everydayrec.service.kugou.com',
    url: '/everyday/api/v1/more',
    method: 'POST',
    encryptType: 'android',
    params: {
      appid,
      clientver,
      platform: 'android',
      clienttime,
      userid: String(userid),
      mid,
      area_code: 1,
    },
    data: body,
    cookie,
    headers: {
      'Content-Type': 'application/json',
      'User-Agent': `Android10-${clientver}-${appid}-46-0-DiscoveryDRADProtocol-wifi`,
    },
  });
  const responseBody = assertOk(result, 'Member bonus daily recommendation');
  const data = responseBody.data || {};
  if (!Array.isArray(data.song_list)) {
    throw new UpstreamError('Member bonus payload had no song list', 'BAD_MEMBER_DAILY_RESPONSE');
  }
  const normalized = normalizeDailyResponse(responseBody);
  return {
    ...normalized,
    rawDeclaredCount: Number(data.song_list_size) || normalized.items.length,
    responseCookie: mergeCookies(cookie, result.cookie),
  };
}

const PLAYBACK_QUALITIES = new Map([
  ['128', '128'],
  ['320', '320'],
  ['flac', 'flac'],
  ['high', 'high'],
]);

function extractAudioUrls(data) {
  const found = [];
  const push = (value) => {
    if (typeof value === 'string') {
      if (/^https?:\/\//i.test(value)) found.push(value);
      return;
    }
    if (Array.isArray(value)) {
      for (const entry of value) push(entry);
      return;
    }
    if (value && typeof value === 'object') {
      for (const key of ['url', 'urls', 'play_url', 'play_urls', 'backup_url', 'backup_urls', 'tracker_url']) {
        if (value[key]) push(value[key]);
      }
    }
  };
  for (const key of ['url', 'urls', 'play_url', 'play_urls', 'backup_url', 'backup_urls', 'tracker_url', 'tracker_urls']) {
    if (data?.[key]) push(data[key]);
  }
  return [...new Set(found)];
}

function playbackFailureFrom(body, fallbackCode = 'PLAYBACK_SOURCE_UNAVAILABLE') {
  const code = Number(body?.error_code ?? body?.errcode ?? 0);
  const rawMessage = String(body?.msg || body?.errmsg || body?.message || body?.error || '');
  if (code === 20028 || /需要验证|验证/.test(rawMessage)) {
    return new UpstreamError('Upstream requires playback verification', 'PLAYBACK_VERIFICATION_REQUIRED', { upstreamCode: code }, {
      httpStatus: 403,
      publicMessage: '酷狗要求完成播放安全验证，当前会话无法取流。请重新扫码登录后重试；客户端不会绕过上游验证。',
    });
  }
  if (code === 30010 || code === 30011 || code === 30012 || /VIP|会员|购买|付费/i.test(rawMessage)) {
    return new UpstreamError('Track quality is not entitled', 'PLAYBACK_NOT_ENTITLED', { upstreamCode: code }, {
      httpStatus: 403,
      publicMessage: '当前账号没有以所选音质播放这首歌的权益，可在设置中改用标准音质或选择其他歌曲。',
    });
  }
  return new UpstreamError(`No playable URL was returned (${fallbackCode})`, fallbackCode, { upstreamCode: code }, {
    httpStatus: 502,
    publicMessage: '暂时无法取得这首歌的播放地址，可能是版权或上游服务限制，请稍后再试。',
  });
}

/**
 * Resolve a time-limited audio URL through the official authenticated playback
 * endpoint. The gateway never fabricates an audio URL and never attempts to
 * bypass an upstream verification challenge.
 */
async function songUrl({ hash, albumAudioId = 0, albumId = 0, quality = '128' } = {}, cookie = {}) {
  const normalizedHash = String(hash || '').trim().toUpperCase();
  if (!/^[A-F0-9]{32}$/.test(normalizedHash)) {
    throw new UpstreamError('Invalid track hash', 'INVALID_TRACK', null, {
      httpStatus: 400,
      publicMessage: '这首歌缺少有效的播放标识，无法取流。',
    });
  }
  const selectedQuality = PLAYBACK_QUALITIES.get(String(quality)) || '128';
  const request = {
    hash: normalizedHash,
    album_audio_id: Number(albumAudioId) || 0,
    album_id: Number(albumId) || 0,
    quality: selectedQuality,
    cookie,
  };

  let firstError = null;
  try {
    const fresh = await api.song_url_new(request);
    const body = assertOk(fresh, 'Playback URL');
    const data = body.data || {};
    const urls = extractAudioUrls(data);
    if (urls.length > 0) {
      return {
        url: urls.find((entry) => entry.startsWith('https://')) || urls[0],
        quality: selectedQuality,
        format: String(data.extname || data.ext || data.format || '').slice(0, 12) || undefined,
        source: 'kugou-official-playback',
      };
    }
    firstError = playbackFailureFrom(body, 'PLAYBACK_SOURCE_UNAVAILABLE');
  } catch (error) {
    if (error instanceof UpstreamError) throw error;
    const body = error?.body || {};
    const structured = playbackFailureFrom(body, 'PLAYBACK_SOURCE_UNAVAILABLE');
    // A missing URL is more informative than the transport wrapper. Keep it
    // for the fallback decision below.
    firstError = structured;
  }
  if (firstError?.code === 'PLAYBACK_VERIFICATION_REQUIRED') throw firstError;

  // Some catalogue versions still answer on the legacy /v5/url endpoint. It is
  // only a second official lookup; no substitute audio source is ever used.
  try {
    const legacy = await api.song_url({ ...request, album_id: request.album_id });
    const body = assertOk(legacy, 'Legacy playback URL');
    const data = body.data || {};
    const urls = extractAudioUrls(data);
    if (urls.length > 0) {
      return {
        url: urls.find((entry) => entry.startsWith('https://')) || urls[0],
        quality: selectedQuality,
        format: String(data.extname || data.ext || '').slice(0, 12) || undefined,
        source: 'kugou-official-playback-legacy',
      };
    }
    throw playbackFailureFrom(body);
  } catch (error) {
    if (error instanceof UpstreamError && error.code === 'PLAYBACK_VERIFICATION_REQUIRED') throw error;
    if (error instanceof UpstreamError && error.httpStatus === 403) throw error;
    throw firstError || playbackFailureFrom(error?.body || {});
  }
}

async function charts(cookie) {
  const result = await api.rank_list({ cookie });
  const body = assertOk(result, 'Charts');
  const info = body.data?.info;
  return (Array.isArray(info) ? info : [])
    .map(normalizeChart)
    .filter((chart) => /^\d+$/.test(chart.id) && chart.title);
}

async function playlistList(cookie) {
  const result = await api.top_playlist({ cookie, pagesize: 12, page: 1 });
  const body = assertOk(result, 'Featured playlists');
  const list = body.data?.special_list;
  return (Array.isArray(list) ? list : [])
    .map((raw) => normalizePlaylist(raw, { includePicFallback: false }))
    .filter((playlist) => playlist.id);
}

async function hotSearches(cookie) {
  const result = await api.search_hot({ cookie });
  const body = assertOk(result, 'Hot searches');
  return normalizeHotGroups(body);
}

async function browse(cookie) {
  const names = ['charts', 'playlists', 'hotGroups'];
  const settled = await Promise.allSettled([charts(cookie), playlistList(cookie), hotSearches(cookie)]);
  const failed = settled.map((entry, index) => (entry.status === 'rejected' ? names[index] : null)).filter(Boolean);
  if (failed.length === names.length) throw settled[0].reason || new UpstreamError('Discovery unavailable', 'BROWSE_UNAVAILABLE');
  return {
    charts: settled[0].status === 'fulfilled' ? settled[0].value : [],
    playlists: settled[1].status === 'fulfilled' ? settled[1].value : [],
    hotGroups: settled[2].status === 'fulfilled' ? settled[2].value : [],
    partialFailures: failed,
  };
}

async function chartSongs(rankid, cookie) {
  const id = String(rankid || '');
  if (!/^\d{1,12}$/.test(id)) {
    throw new UpstreamError('Invalid chart id', 'INVALID_CHART_ID', null, { httpStatus: 400, publicMessage: '排行榜标识无效。' });
  }
  const result = await api.rank_audio({ cookie, rankid: Number(id), page: 1, pagesize: 30 });
  const body = assertOk(result, 'Chart songs');
  const normalized = normalizeChartSongs(body);
  return { id, ...normalized };
}

async function playlistTracks(globalCollectionId, cookie) {
  const id = String(globalCollectionId || '');
  if (!/^collection_\d+_\d+_\d+_\d+$/.test(id)) {
    throw new UpstreamError('Invalid playlist id', 'INVALID_PLAYLIST_ID', null, { httpStatus: 400, publicMessage: '歌单标识无效。' });
  }
  const result = await api.playlist_track_all({ cookie, id, page: 1, pagesize: 60 });
  const body = assertOk(result, 'Playlist tracks');
  const normalized = normalizePlaylistTracks(body);
  return { id, ...normalized };
}

async function searchExplore(keyword, cookie) {
  const query = String(keyword || '').trim();
  if (!query) return { songs: [], artists: [], albums: [] };
  const [songsResult, artistsResult, albumsResult] = await Promise.allSettled([
    searchSongs(query, cookie),
    api.search({ cookie, keywords: query, type: 'author', page: 1, pagesize: 8 }),
    api.search({ cookie, keywords: query, type: 'album', page: 1, pagesize: 8 }),
  ]);
  if (songsResult.status === 'rejected' && artistsResult.status === 'rejected' && albumsResult.status === 'rejected') {
    throw songsResult.reason || new UpstreamError('Search unavailable', 'SEARCH_UNAVAILABLE');
  }
  let artists = [];
  if (artistsResult.status === 'fulfilled') {
    try {
      const data = assertOk(artistsResult.value, 'Artist search').data || {};
      artists = (Array.isArray(data.lists) ? data.lists : []).map(normalizeArtist).filter((artist) => artist.id && artist.name !== '未知歌手').slice(0, 8);
    } catch { artists = []; }
  }
  let albums = [];
  if (albumsResult.status === 'fulfilled') {
    try {
      const data = assertOk(albumsResult.value, 'Album search').data || {};
      albums = (Array.isArray(data.lists) ? data.lists : []).map(normalizeAlbum).filter((album) => album.id && album.title !== '未知专辑').slice(0, 8);
    } catch { albums = []; }
  }
  return {
    songs: songsResult.status === 'fulfilled' ? songsResult.value : [],
    artists,
    albums,
    partialFailures: [
      songsResult.status === 'rejected' ? 'songs' : null,
      artistsResult.status === 'rejected' ? 'artists' : null,
      albumsResult.status === 'rejected' ? 'albums' : null,
    ].filter(Boolean),
  };
}

function normalizeForMatch(value) {
  return String(value || '').toLowerCase().replace(/[^\p{L}\p{N}]+/gu, ' ').trim();
}

/**
 * Rank upstream lyric candidates. A search result is accepted only when its
 * title plausibly matches the requested track, so an unrelated karaoke or
 * instrumental lyric is never shown as if it belonged to the song.
 */
function pickLyricCandidate(candidates, { title, artist, durationMs = 0 }) {
  const wantedTitle = normalizeForMatch(title);
  const wantedArtist = normalizeForMatch(artist);
  let best = null;
  for (const raw of Array.isArray(candidates) ? candidates : []) {
    if (!raw?.id || !raw?.accesskey) continue;
    const candidateTitle = normalizeForMatch(raw.song);
    const candidateArtist = normalizeForMatch(raw.singer);
    if (!candidateTitle || !wantedTitle) continue;
    let titleScore = 0;
    if (candidateTitle === wantedTitle) titleScore = 55;
    else if (candidateTitle.includes(wantedTitle) || wantedTitle.includes(candidateTitle)) titleScore = 40;
    else {
      const wantedTokens = new Set(wantedTitle.split(' ').filter(Boolean));
      const candidateTokens = new Set(candidateTitle.split(' ').filter(Boolean));
      const shared = [...wantedTokens].filter((token) => candidateTokens.has(token)).length;
      if (shared > 0) titleScore = Math.round(30 * shared / Math.max(wantedTokens.size, candidateTokens.size));
    }
    if (titleScore === 0) continue;
    let artistScore = 0;
    if (wantedArtist && candidateArtist) {
      if (candidateArtist === wantedArtist || candidateArtist.includes(wantedArtist) || wantedArtist.includes(candidateArtist)) artistScore = 25;
      else {
        const wantedTokens = wantedArtist.split(' ').filter(Boolean);
        const candidateTokens = candidateArtist.split(' ').filter(Boolean);
        if (wantedTokens.some((token) => candidateTokens.includes(token))) artistScore = 12;
      }
    }
    let durationScore = 0;
    const candidateDuration = Number(raw.duration) || 0;
    if (durationMs > 0 && candidateDuration > 0) {
      const diff = Math.abs(candidateDuration - durationMs);
      durationScore = diff <= 3000 ? 25 : diff <= 10000 ? 12 : diff <= 25000 ? 4 : -8;
    }
    const score = titleScore + artistScore + durationScore;
    if (score >= 45 && (!best || score > best.score)) best = { raw, score };
  }
  return best?.raw || null;
}

function parseLrc(raw) {
  const lines = [];
  for (const rawLine of String(raw || '').replace(/^\uFEFF/, '').split(/\r?\n/)) {
    const stamps = [];
    let rest = rawLine.trim();
    let match;
    const stampPattern = /^\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?\]/;
    while ((match = stampPattern.exec(rest))) {
      const minutes = Number(match[1]);
      const seconds = Number(match[2]);
      const fraction = match[3] ? Number(match[3].padEnd(3, '0').slice(0, 3)) : 0;
      stamps.push(minutes * 60000 + seconds * 1000 + fraction);
      rest = rest.slice(match[0].length).trimStart();
    }
    if (stamps.length === 0) continue;
    const text = rest.replace(/<[^>]+>/g, '').trim();
    if (!text) continue;
    for (const timeMs of stamps) lines.push({ timeMs, text });
  }
  lines.sort((a, b) => a.timeMs - b.timeMs);
  return lines;
}

/**
 * Parse one line of KuGou KRC into character/word timed text.
 * Format: [lineStartMs,lineDurationMs]<wordOffsetMs,wordDurationMs,0>word...
 * Word offsets are relative to the line start.
 */
function parseKrcLine(rawLine) {
  const header = /^\[(\d{1,9}),(\d{1,9})\](.*)$/.exec(String(rawLine || '').trim());
  if (!header) return null;
  const lineStart = Number(header[1]);
  const lineDuration = Number(header[2]);
  const body = header[3];
  const words = [];
  const tokenPattern = /<(\d+),(\d+),-?\d+>([^<]*)/g;
  let match;
  while ((match = tokenPattern.exec(body))) {
    const text = match[3];
    if (!text) continue;
    const start = lineStart + Number(match[1]);
    const duration = Number(match[2]);
    words.push({
      startMs: start,
      endMs: Math.max(start, start + duration),
      text,
    });
  }
  if (words.length === 0) {
    const plain = body.replace(/<[^>]+>/g, '').trim();
    if (!plain) return null;
    return { timeMs: lineStart, endMs: lineStart + lineDuration, text: plain, words: [] };
  }
  // Keep spaces that sit *between* words, but never leave boundary whitespace
  // in the line: the concatenated word texts must reproduce `text` exactly so
  // the Android karaoke renderer can map timing to characters without drift.
  while (words.length > 0 && words[0].text.trim() === '') words.shift();
  while (words.length > 0 && words[words.length - 1].text.trim() === '') words.pop();
  if (words.length === 0) return null;
  words[0] = { ...words[0], text: words[0].text.replace(/^\s+/, '') };
  words[words.length - 1] = { ...words[words.length - 1], text: words[words.length - 1].text.replace(/\s+$/, '') };
  const text = words.map((word) => word.text).join('');
  if (!text.trim()) return null;
  return { timeMs: lineStart, endMs: lineStart + Math.max(0, lineDuration), text, words };
}

/** Parse decoded KRC text. Metadata headers ([ti:…], [language:…]) are ignored. */
function parseKrc(raw) {
  const lines = [];
  for (const rawLine of String(raw || '').replace(/^\uFEFF/, '').split(/\r?\n/)) {
    const parsed = parseKrcLine(rawLine);
    if (parsed) lines.push(parsed);
  }
  lines.sort((a, b) => a.timeMs - b.timeMs);
  return lines;
}

const LYRIC_CREDIT_KEYWORDS = /(作词|作曲|填词|谱曲|编曲|制作|监制|出品|发行|混音|母带|录音|配唱|和声|和音|合声|人声|指导|统筹|企划|策划|营销|推广|协力|经纪|版权|词曲|OP|SP|吉他|贝斯|鼓手|键盘|弦乐|钢琴|封面|设计|鸣谢|感谢|导演|摄影|美术|宣发|宣传|演唱|原唱)/i;
const LYRIC_PROMO_MARKERS = [
  /本歌曲翻唱由/,
  /一键翻唱如此简单/,
  /更多好听(的)?(歌曲|音乐).*(酷狗|客户端|下载)/,
  /(下载|打开).*(酷狗音乐?|客户端).*(听歌|收听|发现更多)/,
];

/**
 * Lyrics feeds occasionally prepend a production-credit block or a timed
 * promotional line. They are real upstream text, but they are not lyrics and
 * should never occupy the karaoke focus. Only clearly non-lyric lines are
 * removed; everything else is returned verbatim.
 */
function isDisplayableLyricLine(text) {
  const normalized = String(text || '').replace(/^[\s"'“”‘’「」『』（）()【】]+/, '').trim();
  if (!normalized) return false;
  // A credit line has a short role label followed by a colon, e.g.
  // "和音/人声录音指导：…", "作词：…", "项目统筹：…", "OP：…".
  // Ordinary lyric sentences containing a colon do not carry a role label.
  const label = /^([^：:]{1,20})[：:]/.exec(normalized)?.[1]?.trim() || '';
  if (label && /^[\u4e00-\u9fffA-Za-z&/、·•\s]+$/.test(label)) {
    if (label === '词' || label === '曲' || LYRIC_CREDIT_KEYWORDS.test(label)) return false;
  }
  return !LYRIC_PROMO_MARKERS.some((pattern) => pattern.test(normalized));
}

// The same explainable first-line rule as the embedded Kotlin client. KRC/LRC
// feeds sometimes start with a timed copy of the [ti:]/[ar:] title card. Only
// the first timed line, within five seconds, that matches the known title plus
// artist (or the exact title plus an explicit film/TV/OST descriptor) is
// removed. Ordinary lyrics quoting the title or appearing later are kept.
const METADATA_LEAD_MAX_MS = 5000;
const METADATA_DASH = /\s+[-–—－]\s+/;
const TRAILING_BRACKET_NOTE = /^(.+?)\s*[（(【\[]\s*([^（()）【】\[\]]+?)\s*[）)】\]]\s*$/;
const METADATA_IDENTITY_NOISE = /[^\p{L}\p{N}]+/gu;
const ARTIST_DELIMITERS = /\s*(?:、|,|，|\/|／|&|＆|;|；|\||\+)\s*/;
const MEDIA_DESCRIPTOR_MARKERS = /(?:影视剧|电视剧|电影|网剧|短剧|微电影|动画|动漫|番剧|剧集|纪录片|综艺|广播剧|游戏|主题曲|片头曲|片尾曲|插曲|推广曲|宣传曲|概念曲|角色曲|人物曲|定情曲|原声|OST|soundtrack|theme\s*song|original\s+(?:motion\s+picture|series|soundtrack)|TV\s+series|motion\s+picture|film|drama|anime)/i;

function splitTitleAndNote(raw) {
  const trimmed = String(raw || '').trim();
  const match = TRAILING_BRACKET_NOTE.exec(trimmed);
  return match ? { core: match[1].trim(), note: match[2].trim() } : { core: trimmed, note: null };
}

function metadataIdentity(value) {
  return String(value || '').toLowerCase().replace(METADATA_IDENTITY_NOISE, '');
}

function artistTokens(value) {
  return new Set(String(value || '').split(ARTIST_DELIMITERS).map(metadataIdentity).filter(Boolean));
}

function artistsMatch(lineArtist, trackArtist) {
  const lineIdentity = metadataIdentity(lineArtist);
  const trackIdentity = metadataIdentity(trackArtist);
  if (!lineIdentity || !trackIdentity) return false;
  if (lineIdentity === trackIdentity) return true;
  const lineTokens = artistTokens(lineArtist);
  const trackTokens = artistTokens(trackArtist);
  if (lineTokens.size === 0 || trackTokens.size === 0) return false;
  const lineInTrack = [...lineTokens].every((token) => trackTokens.has(token));
  const trackInLine = [...trackTokens].every((token) => lineTokens.has(token));
  return lineInTrack || trackInLine;
}

function titleMatches(trackTitle, candidateLeft) {
  const trackCore = metadataIdentity(splitTitleAndNote(trackTitle).core);
  const candidateCore = metadataIdentity(splitTitleAndNote(candidateLeft).core);
  if (!trackCore || !candidateCore) return false;
  return candidateCore === trackCore || candidateCore === metadataIdentity(trackTitle);
}

function isLeadingMetadataLine(line, track) {
  const title = String(track?.title || '').trim();
  const artist = String(track?.artist || '').trim();
  if (!title || !line) return false;
  const timeMs = Number(line.timeMs);
  if (!Number.isFinite(timeMs) || timeMs < 0 || timeMs > METADATA_LEAD_MAX_MS) return false;
  const raw = String(line.text || '').replace(/\s+/g, ' ').trim();
  if (!raw) return false;
  const dash = METADATA_DASH.exec(raw);
  if (dash) {
    const left = raw.slice(0, dash.index).trim();
    const right = raw.slice(dash.index + dash[0].length).trim();
    if (!left || !right) return false;
    if (!titleMatches(title, left)) return false;
    if (!artist || !artistsMatch(right, artist)) return false;
    const note = splitTitleAndNote(left).note;
    if (note !== null && note.length > 80) return false;
    return true;
  }
  const parts = splitTitleAndNote(raw);
  if (parts.note === null || parts.note.length > 80 || !MEDIA_DESCRIPTOR_MARKERS.test(parts.note)) return false;
  return titleMatches(title, parts.core);
}

function displayableLyricLines(lines, track) {
  let list = Array.isArray(lines) ? lines : [];
  if (track && track.title && list.length > 0 && isLeadingMetadataLine(list[0], track)) {
    list = list.slice(1);
  }
  return list.filter((line) => isDisplayableLyricLine(line?.text));
}

async function lyricsFor(track, cookie) {
  const { title, artist } = track || {};
  if (!String(title || '').trim()) return { available: false, lines: [], reason: 'NOT_REQUESTED' };
  const queries = [`${title} ${artist || ''}`.trim(), String(title).trim()];
  let candidate = null;
  for (const keywords of [...new Set(queries)]) {
    try {
      const result = await api.search_lyric({
        cookie,
        keywords,
        hash: track.hash || '',
        album_audio_id: Number(track.albumAudioId) || 0,
        duration: Number(track.durationMs) || 0,
        man: 'yes',
      });
      const body = result?.body || {};
      const candidates = [...(Array.isArray(body.candidates) ? body.candidates : []), ...(Array.isArray(body.ai_candidates) ? body.ai_candidates : [])];
      candidate = pickLyricCandidate(candidates, track);
      if (candidate) break;
    } catch {
      // Try the next, simpler query. Upstream may return 404 for no lyrics.
    }
  }
  if (!candidate) return { available: false, lines: [], reason: 'NOT_FOUND' };

  // KuGou returns word-timed KRC for many tracks. Try it first so the client
  // can animate a real karaoke sweep; any failure here falls back to LRC.
  try {
    const result = await api.lyric({ cookie, id: candidate.id, accesskey: candidate.accesskey, fmt: 'krc', decode: true });
    const body = result?.body || {};
    const content = String(body.decodeContent || '');
    const timed = parseKrc(content);
    const displayable = displayableLyricLines(timed, track);
    if (displayable.length > 0) {
      return { available: true, lyricId: String(candidate.id), format: 'krc', lines: displayable };
    }
  } catch {
    // Fall through to line-synced LRC below.
  }

  try {
    const result = await api.lyric({ cookie, id: candidate.id, accesskey: candidate.accesskey, fmt: 'lrc', decode: true });
    const body = result?.body || {};
    const content = body.decodeContent || (body.content ? Buffer.from(String(body.content), 'base64').toString('utf8') : '');
    const lines = parseLrc(content);
    if (lines.length === 0) return { available: false, lines: [], reason: 'EMPTY' };
    const displayable = displayableLyricLines(lines, track);
    if (displayable.length === 0) return { available: false, lines: [], reason: 'CREDITS_ONLY' };
    return { available: true, lyricId: String(candidate.id), format: 'lrc', lines: displayable };
  } catch {
    return { available: false, lines: [], reason: 'FETCH_FAILED' };
  }
}

module.exports = {
  UPSTREAM_PLATFORM,
  UpstreamError,
  deviceCookieFor,
  qrCreate,
  qrCheck,
  userDetail,
  vipDetail,
  dailyRecommend,
  memberDailyRecommend,
  searchSongs,
  MEMBER_MORE_CLIENTVER,
  PLAYBACK_QUALITIES,
  songUrl,
  browse,
  chartSongs,
  playlistTracks,
  searchExplore,
  lyricsFor,
  pickLyricCandidate,
  isLeadingMetadataLine,
  parseLrc,
  parseKrc,
  parseKrcLine,
  isDisplayableLyricLine,
  displayableLyricLines,
  extractAudioUrls,
};
