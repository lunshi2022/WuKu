'use strict';

function cleanText(value, fallback = '') {
  if (value === null || value === undefined) return fallback;
  const text = String(value).replace(/\s+/g, ' ').trim();
  return text || fallback;
}

function toSafeInteger(value, fallback = 0) {
  const number = Number(value);
  return Number.isFinite(number) ? Math.trunc(number) : fallback;
}

function normalizeCover(raw) {
  let url = cleanText(raw);
  if (!url) return '';
  if (url.startsWith('//')) url = `https:${url}`;
  if (url.startsWith('http://')) url = `https://${url.slice(7)}`;
  if (!/^https:\/\//i.test(url)) return '';
  return url.replace(/\{size\}/gi, '320');
}

function firstNormalizedCover(item, keys) {
  if (!item || typeof item !== 'object') return '';
  for (const key of keys) {
    const cover = normalizeCover(item[key]);
    if (cover) return cover;
  }
  return '';
}

function artistFromRaw(item) {
  const direct = cleanText(
    item.author_name || item.singername || item.singer_name || item.SingerName || item.AuthorName,
  );
  if (direct) return direct;
  if (Array.isArray(item.Singers)) {
    const names = item.Singers.map((singer) => cleanText(singer?.name)).filter(Boolean);
    if (names.length) return names.join(' / ');
  }
  if (Array.isArray(item.singerinfo)) {
    const names = item.singerinfo.map((singer) => cleanText(singer?.name || singer?.singername)).filter(Boolean);
    if (names.length) return names.join(' / ');
  }
  if (Array.isArray(item.singers)) {
    const names = item.singers.map((singer) => cleanText(singer?.name)).filter(Boolean);
    if (names.length) return names.join(' / ');
  }
  const filename = cleanText(item.filename);
  if (filename.includes(' - ')) return cleanText(filename.split(' - ')[0]);
  return '未知歌手';
}

function normalizeSong(raw) {
  const item = raw && typeof raw === 'object' ? raw : {};
  let durationMs = toSafeInteger(item.timelength || item.timelen || item.time_length || item.Duration || item.duration, 0);
  if (durationMs > 0 && durationMs < 10000) durationMs *= 1000;
  else if (durationMs === 0) {
    durationMs = toSafeInteger(
      item.timelength_320 || item.timelength_flac
        || item.audio_info?.duration_128 || item.audio_info?.duration_320 || item.audio_info?.duration_flac,
      0,
    );
  }

  const hash = cleanText(
    item.hash || item.FileHash || item.audio_info?.hash_128 || item.deprecated?.hash,
  ).toUpperCase();
  const artist = artistFromRaw(item);
  let title = cleanText(
    item.songname || item.SongName || item.official_songname || item.name || item.FileName || item.filename,
    '未知歌曲',
  );
  if (artist !== '未知歌手' && title.startsWith(`${artist} - `)) {
    title = cleanText(title.slice(artist.length + 3), title);
  }
  const albumInfo = item.album_info || item.albuminfo || {};
  return {
    id: hash || cleanText(item.songid || item.audio_id || item.mixsongid, 'unknown'),
    title,
    artist,
    album: cleanText(item.album_name || item.albumname || item.albumName || item.AlbumName || albumInfo.album_name || albumInfo.name),
    hash,
    coverUrl: normalizeCover(
      item.sizable_cover || item.cover || item.imgurl || item.image || item.album_cover || item.album_img
        || item.AlbumImage || item.Image || albumInfo.sizable_cover || '',
    ),
    durationMs,
    audioId: cleanText(item.album_audio_id || item.mixsongid || item.audio_id || item.MixSongID || item.AudioID),
    albumId: cleanText(item.album_id || item.AlbumID),
  };
}

function normalizeDailyResponse(wrapper) {
  const body = wrapper?.body || wrapper || {};
  const data = body.data || {};
  const songs = Array.isArray(data.song_list) ? data.song_list : [];
  return {
    date: cleanText(data.creation_date),
    coverUrl: normalizeCover(data.cover_img_url),
    subtitle: cleanText(data.sub_title),
    declaredCount: toSafeInteger(data.song_list_size, songs.length),
    items: songs.map(normalizeSong).filter((song) => song.hash || song.title !== '未知歌曲'),
  };
}

function normalizeProfile(wrapper) {
  const body = wrapper?.body || wrapper || {};
  const data = body.data || {};
  return {
    nickname: cleanText(data.nickname || data.user_name || data.nick_name || data.username, '酷狗用户'),
    avatarUrl: normalizeCover(data.pic || data.picture || data.headimg || data.headimgurl || data.avatar || ''),
    userId: cleanText(data.userid || data.user_id || data.kugouid || ''),
  };
}

function normalizeArtist(raw) {
  const item = raw && typeof raw === 'object' ? raw : {};
  return {
    id: cleanText(item.AuthorId ?? item.author_id ?? item.id),
    name: cleanText(item.AuthorName || item.author_name || item.name, '未知歌手'),
    avatarUrl: normalizeCover(item.Avatar || item.avatar || item.FirstFrameImage || ''),
    songCount: toSafeInteger(item.AudioCount ?? item.audio_count, 0),
    albumCount: toSafeInteger(item.AlbumCount ?? item.album_count, 0),
    fansCount: toSafeInteger(item.FansNum ?? item.fans_num, 0),
  };
}

function normalizeAlbum(raw) {
  const item = raw && typeof raw === 'object' ? raw : {};
  return {
    id: cleanText(item.albumid ?? item.album_id ?? item.id),
    title: cleanText(item.albumname || item.album_name || item.title, '未知专辑'),
    artist: cleanText(item.singer || item.author_name || item.singername, '未知歌手'),
    coverUrl: normalizeCover(item.img || item.sizable_cover || item.cover || item.album_cover || ''),
    songCount: toSafeInteger(item.songcount ?? item.song_count, 0),
    publishDate: cleanText(item.publish_time || item.publish_date || ''),
  };
}

function normalizeChart(raw) {
  const item = raw && typeof raw === 'object' ? raw : {};
  return {
    id: cleanText(item.rankid ?? item.rank_id ?? item.id),
    title: cleanText(item.rankname || item.rank_name || item.name, '排行榜'),
    coverUrl: normalizeCover(item.album_img_9 || item.img_9 || item.imgurl || item.cover || ''),
    updateFrequency: cleanText(item.update_frequency || item.updateFrequency || ''),
    description: cleanText(item.intro || '').slice(0, 300),
    playCount: toSafeInteger(item.play_times ?? item.play_count, 0),
  };
}

function normalizePlaylist(raw, { includePicFallback = true } = {}) {
  const item = raw && typeof raw === 'object' ? raw : {};
  const tags = Array.isArray(item.tags)
    ? item.tags.map((tag) => cleanText(typeof tag === 'string' ? tag : tag?.tag_name)).filter(Boolean)
    : cleanText(item.tags).split(',').filter(Boolean);
  const coverKeys = [
    'imgurl', 'flexible_cover', 'sizable_cover', 'cover',
    ...(includePicFallback ? ['pic'] : []),
    'cover_url', 'img_url', 'imgurl2', 'image', 'img', 'coverUrl', 'ImgUrl',
  ];
  return {
    id: cleanText(item.global_collection_id || item.global_collection_id_str || item.specialid),
    title: cleanText(item.specialname || item.name || item.list_name, '精选歌单'),
    // special_recommend sets `pic` to the creator avatar; list_info/account rows use it as cover.
    coverUrl: firstNormalizedCover(item, coverKeys),
    creator: cleanText(item.nickname || item.list_create_username || item.username, '酷狗音乐'),
    description: cleanText(item.intro || '').slice(0, 300),
    playCount: toSafeInteger(item.play_count ?? item.play_times ?? item.heat, 0),
    trackCount: toSafeInteger(item.song_count ?? item.count ?? item.songcount ?? item.percount, 0),
    tags: tags.slice(0, 4),
  };
}

function normalizeChartSongs(wrapper) {
  const body = wrapper?.body || wrapper || {};
  const data = body.data || {};
  const list = Array.isArray(data.songlist) ? data.songlist : Array.isArray(data.songs) ? data.songs : [];
  return {
    total: toSafeInteger(data.total ?? body.total, list.length),
    songs: list.map(normalizeSong).filter((song) => song.hash),
  };
}

function normalizePlaylistTracks(wrapper) {
  const body = wrapper?.body || wrapper || {};
  const data = body.data || {};
  const list = Array.isArray(data.songs) ? data.songs : Array.isArray(data.songlist) ? data.songlist : [];
  return {
    total: toSafeInteger(data.count ?? body.total, list.length),
    playlist: data.list_info ? normalizePlaylist(data.list_info) : null,
    songs: list.map(normalizeSong).filter((song) => song.hash),
  };
}

function normalizeHotGroups(wrapper) {
  const body = wrapper?.body || wrapper || {};
  const data = body.data || {};
  const groups = Array.isArray(data.list) ? data.list : Array.isArray(data) ? data : [];
  return groups
    .map((group) => ({
      name: cleanText(group?.name, '热门搜索'),
      keywords: (Array.isArray(group?.keywords) ? group.keywords : [])
        .map((entry) => cleanText(typeof entry === 'string' ? entry : entry?.keyword || entry?.word))
        .filter(Boolean),
    }))
    .filter((group) => group.keywords.length > 0);
}

module.exports = {
  normalizeSong,
  normalizeDailyResponse,
  normalizeProfile,
  normalizeCover,
  normalizeArtist,
  normalizeAlbum,
  normalizeChart,
  normalizePlaylist,
  normalizeChartSongs,
  normalizePlaylistTracks,
  normalizeHotGroups,
};
