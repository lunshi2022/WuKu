'use strict';

const test = require('node:test');
const assert = require('node:assert/strict');
const { normalizeSong, normalizeDailyResponse, normalizeCover, normalizePlaylist } = require('../src/normalize');

test('cover normalisation upgrades insecure and protocol-relative URLs', () => {
  assert.equal(normalizeCover('http://imge.kugou.com/x/{size}.jpg'), 'https://imge.kugou.com/x/320.jpg');
  assert.equal(normalizeCover('//imge.kugou.com/x.jpg'), 'https://imge.kugou.com/x.jpg');
  assert.equal(normalizeCover('javascript:alert(1)'), '');
  assert.equal(normalizeCover(''), '');
});

test('song normalisation handles upstream field aliases and durations', () => {
  const fromDaily = normalizeSong({
    hash: 'abc123',
    songname: '  示例 歌曲 ',
    author_name: '歌手甲',
    album_name: '专辑乙',
    timelength: 245000,
    sizable_cover: 'http://imge.kugou.com/a/{size}.jpg',
    album_audio_id: 1234,
  });
  assert.deepEqual(fromDaily, {
    id: 'ABC123',
    title: '示例 歌曲',
    artist: '歌手甲',
    album: '专辑乙',
    hash: 'ABC123',
    coverUrl: 'https://imge.kugou.com/a/320.jpg',
    durationMs: 245000,
    audioId: '1234',
    albumId: '',
  });

  const fromSearch = normalizeSong({ FileHash: 'def456', SongName: undefined, songname: '另一首', singername: '歌手丙', duration: 120 });
  assert.equal(fromSearch.hash, 'DEF456');
  assert.equal(fromSearch.durationMs, 120000);
  assert.equal(fromSearch.artist, '歌手丙');
});

test('daily response keeps every upstream song in order', () => {
  const wrapper = {
    status: 1,
    data: {
      creation_date: '20261217',
      song_list_size: 2,
      cover_img_url: 'http://imge.kugou.com/daily.jpg',
      song_list: [
        { hash: 'a', songname: '第一首', author_name: '甲' },
        { hash: 'b', songname: '第二首', singername: '乙' },
      ],
    },
  };
  const normalized = normalizeDailyResponse(wrapper);
  assert.equal(normalized.date, '20261217');
  assert.equal(normalized.coverUrl, 'https://imge.kugou.com/daily.jpg');
  assert.equal(normalized.declaredCount, 2);
  assert.deepEqual(normalized.items.map((song) => song.title), ['第一首', '第二首']);
});

test('playlist cover selection skips creator avatars on recommended rows', () => {
  const recommended = normalizePlaylist({
    global_collection_id: 'collection_3_1_2_0',
    specialname: '推荐歌单',
    imgurl: 'http://imge.kugou.com/soft/collection/{size}/cover.jpg',
    pic: 'http://imge.kugou.com/kugouicon/165/avatar.jpg',
  }, { includePicFallback: false });
  assert.equal(recommended.coverUrl, 'https://imge.kugou.com/soft/collection/320/cover.jpg');

  const avatarOnly = normalizePlaylist({
    global_collection_id: 'collection_3_1_2_0',
    specialname: '无封面推荐',
    pic: 'http://imge.kugou.com/kugouicon/165/avatar.jpg',
  }, { includePicFallback: false });
  assert.equal(avatarOnly.coverUrl, '');

  const detail = normalizePlaylist({
    listid: 146,
    name: '详情歌单',
    pic: 'http://c1.kgimg.com/custom/{size}/cover.jpg',
  });
  assert.equal(detail.coverUrl, 'https://c1.kgimg.com/custom/320/cover.jpg');
});
