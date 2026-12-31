'use strict';

const test = require('node:test');
const assert = require('node:assert/strict');
const {
  parseLrc,
  parseKrc,
  parseKrcLine,
  pickLyricCandidate,
  isDisplayableLyricLine,
  displayableLyricLines,
  isLeadingMetadataLine,
} = require('../src/upstream');

test('KRC parser keeps real word offsets, gaps and character-exact text', () => {
  const sample = [
    '[id:$00000000]',
    '[ti:Synthetic timing fixture]',
    '[language:eyJmaXh0dXJlIjp0cnVlfQ==]',
    '[1000,4000]<0,500,0>Hello<500,400,0> <900,1100,0>world<2000,900,0>!',
    '[5400,3000]<0,300,0>   <300,500,0>Second<800,300,0> <1100,800,0>line<1900,600,0> here',
    '[9000,1000]plain text without tags',
  ].join('\n');
  const lines = parseKrc(sample);
  assert.equal(lines.length, 3);

  const first = lines[0];
  assert.equal(first.timeMs, 1000);
  assert.equal(first.endMs, 5000);
  assert.equal(first.text, 'Hello world!');
  assert.equal(first.words.map((word) => word.text).join(''), first.text);
  assert.deepEqual(first.words.map((word) => [word.startMs, word.endMs, word.text]), [
    [1000, 1500, 'Hello'],
    [1500, 1900, ' '],
    [1900, 3000, 'world'],
    [3000, 3900, '!'],
  ]);

  const second = lines[1];
  assert.equal(second.text, 'Second line here');
  assert.equal(second.words.map((word) => word.text).join(''), second.text);
  assert.equal(second.words[0].text, 'Second');
  assert.equal(second.words[1].text, ' ');
  assert.equal(second.words[1].startMs, 6200);
  assert.equal(second.words.at(-1).endMs, 7900);

  // A metadata-free line still becomes readable plain text with no fake words.
  assert.deepEqual(lines[2], { timeMs: 9000, endMs: 10000, text: 'plain text without tags', words: [] });
});

test('KRC parser trims boundary whitespace, sorts lines and rejects junk safely', () => {
  const early = parseKrcLine('[200,1000]<0,100,0>  Hi<100,100,0>   ');
  assert.equal(early.text, 'Hi');
  assert.deepEqual(early.words, [{ startMs: 200, endMs: 300, text: 'Hi' }]);
  assert.equal(parseKrcLine('[oops]not a timed line'), null);
  assert.equal(parseKrcLine('[10,20]<0,0,0>   '), null);
  assert.equal(parseKrcLine(''), null);
  assert.deepEqual(parseKrc(undefined), []);
  assert.deepEqual(parseKrc('nothing timed here'), []);

  const sorted = parseKrc('[500,1000]<0,100,0>later\n[100,1000]<0,100,0>earlier');
  assert.deepEqual(sorted.map((line) => line.text), ['earlier', 'later']);
  // Optional third KRC token may be negative; zero duration stays safe.
  const zero = parseKrcLine('[300,0]<50,0,-1>Z');
  assert.deepEqual(zero.words, [{ startMs: 350, endMs: 350, text: 'Z' }]);
});

test('LRC parser remains the line-synced fallback and strips inline tags', () => {
  const lines = parseLrc('[00:01.20][00:03.50]Shared line\n[01:02.345]Second line\n[offset text without time]');
  assert.deepEqual(lines, [
    { timeMs: 1200, text: 'Shared line' },
    { timeMs: 3500, text: 'Shared line' },
    { timeMs: 62345, text: 'Second line' },
  ]);
});

test('lyric candidate ranking rejects unrelated titles and prefers matching artist/duration', () => {
  const candidates = [
    { id: '1', accesskey: 'a', song: 'Different Song', singer: 'Nobody', duration: 200000 },
    { id: '2', accesskey: 'b', song: 'Sea Wide Sky', singer: 'Another Artist', duration: 200000 },
    { id: '3', accesskey: 'c', song: 'Sea Wide Sky', singer: 'Right Artist', duration: 200400 },
  ];
  const picked = pickLyricCandidate(candidates, { title: 'Sea Wide Sky', artist: 'Right Artist', durationMs: 200000 });
  assert.equal(picked.id, '3');
  assert.equal(pickLyricCandidate(candidates.slice(0, 1), { title: 'Sea Wide Sky', artist: 'Right Artist', durationMs: 200000 }), null);
});

test('credit blocks and timed promotional lines never become karaoke lyrics', () => {
  for (const line of [
    '作词：苏瓦', '作曲: 罗嘉娴', '编曲：森森', '制作人：幕青L', '推广协力：示例团队', '词：某词人', '曲：某曲人',
    '和音/人声录音指导：示例老师', '人声录音：示例录音棚', '音乐制作：@示例工作室', '项目统筹：示例', '发行人：示例', '经纪公司：示例', '词曲管理：示例版权公司', '录音版权：示例文化传播有限公司', '母带后期处理工程师：示例', 'OP：示例音乐',
    '「本歌曲翻唱由某某提供生产能力 一键翻唱如此简单！', '下载酷狗音乐客户端收听更多好听歌曲',
  ]) {
    assert.equal(isDisplayableLyricLine(line), false, line);
  }
  for (const line of ['今天的风很温柔', '我在听一首关于告别的歌', 'Hello world', '作曲系的同学', 'OP', '可是你对我说：别回头', '我在唱一首歌：关于青春', '妈妈：今天吃什么']) {
    assert.equal(isDisplayableLyricLine(line), true, line);
  }
  const kept = displayableLyricLines([
    { timeMs: 0, text: '作词：某词人', words: [] },
    { timeMs: 18000, text: '第一句真正的歌词', words: [{ startMs: 18000, endMs: 19000, text: '第一句真正的歌词' }] },
  ]);
  assert.deepEqual(kept.map((line) => line.text), ['第一句真正的歌词']);
});

test('leading KRC title card matching track title and artist is dropped', () => {
  const track = { title: '半场烟雨', artist: '于朦胧、李子璇' };
  const timed = parseKrc([
    '[ti:半场烟雨 (《一伞烟雨》影视剧插曲)]',
    '[ar:于朦胧/李子璇]',
    '[149,3984]<0,100,0>半<100,100,0>场<200,100,0>烟<300,100,0>雨<400,100,0> <500,100,0>(<600,100,0>《<700,100,0>一<800,100,0>伞<900,100,0>烟<1000,100,0>雨<1100,100,0>》<1200,100,0>影<1300,100,0>视<1400,100,0>剧<1500,100,0>插<1600,100,0>曲<1700,100,0>)<1800,100,0> <1900,100,0>-<2000,100,0> <2100,100,0>于<2200,100,0>朦<2300,100,0>胧<2400,100,0>/<2500,100,0>李<2600,100,0>子<2700,100,0>璇',
    '[4341,1749]<0,100,0>词<100,100,0>：<200,100,0>刘<300,100,0>凤<400,100,0>瑶',
    '[32100,3550]<0,100,0>风<100,100,0>不<200,100,0>忍<300,100,0>凌<400,100,0>乱',
  ].join('\n'));
  assert.equal(timed.length, 3);
  const kept = displayableLyricLines(timed, track);
  assert.deepEqual(kept.map((line) => line.text), ['风不忍凌乱']);

  for (const [line, title, artist] of [
    ['半场烟雨 - 于朦胧/李子璇', '半场烟雨', '于朦胧、李子璇'],
    ['半场烟雨（《一伞烟雨》影视剧插曲） - 于朦胧 / 李子璇', '半场烟雨', '于朦胧、李子璇'],
    ['Sea Wide Sky (Original TV Series Soundtrack) - Right Artist', 'Sea Wide Sky', 'Right Artist'],
    ['Sea Wide Sky (Live) - Right/Artist', 'Sea Wide Sky', 'Right、Artist'],
    ['半场烟雨（《一伞烟雨》影视剧插曲）', '半场烟雨', '于朦胧、李子璇'],
  ]) {
    assert.equal(isLeadingMetadataLine({ timeMs: 149, text: line }, { title, artist }), true, line);
  }
});

test('metadata rule never removes ordinary lyrics that mention title or artist', () => {
  const track = { title: '半场烟雨', artist: '于朦胧、李子璇' };
  for (const [timeMs, line] of [
    [0, '半场烟雨里 我又想起你'],
    [0, '半场烟雨'],
    [0, '半场烟雨 (Live)'],
    [0, '半场烟雨 - 另一个歌手'],
    [0, '半场烟雨-于朦胧/李子璇'],
    [0, '于朦胧的雨 - 李子璇'],
    [0, '我在雨里想着你 - 于朦胧/李子璇'],
    [5500, '半场烟雨 (《一伞烟雨》影视剧插曲) - 于朦胧/李子璇'],
  ]) {
    assert.equal(isLeadingMetadataLine({ timeMs, text: line }, track), false, `${timeMs}: ${line}`);
  }
  const lines = [
    { timeMs: 6000, text: '第一句真正的歌词' },
    { timeMs: 7000, text: '半场烟雨 - 于朦胧/李子璇' },
  ];
  assert.deepEqual(displayableLyricLines(lines, track).map((line) => line.text), lines.map((line) => line.text));
});

test('LRC-only fallback keeps punctuation, English long lines, Japanese and Korean', () => {
  const raw = [
    '[ti:半场烟雨 (《一伞烟雨》影视剧插曲)]',
    '[ar:于朦胧/李子璇]',
    '[00:00.15]半场烟雨 (《一伞烟雨》影视剧插曲) - 于朦胧/李子璇',
    '[00:04.34]词：刘凤瑶/王健美/马力遥',
    '[00:05.50]风不忍凌乱，紧锁的眉间！',
    "[00:10.00]I'm singing in the rain, I'm singing in the rain — what a glorious feeling tonight!",
    '[00:15.00]君の名前を呼ぶ声が聞こえる。',
    '[00:20.00]너의 이름을 부르면 내 마음이 녹아내려.',
  ].join('\n');
  const parsed = parseLrc(raw);
  assert.equal(parsed.length, 6);
  assert.ok(parsed.every((line) => line.words === undefined || line.words.length === 0));
  const kept = displayableLyricLines(parsed, { title: '半场烟雨', artist: '于朦胧、李子璇' });
  assert.deepEqual(kept.map((line) => line.text), [
    '风不忍凌乱，紧锁的眉间！',
    "I'm singing in the rain, I'm singing in the rain — what a glorious feeling tonight!",
    '君の名前を呼ぶ声が聞こえる。',
    '너의 이름을 부르면 내 마음이 녹아내려.',
  ]);
});
