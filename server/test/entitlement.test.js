'use strict';

const test = require('node:test');
const assert = require('node:assert/strict');
const {
  countDailyBatches,
  summarizeVip,
  classifyEntitlement,
} = require('../src/entitlement');

test('daily batches split at 30 without losing extra songs', () => {
  assert.deepEqual(countDailyBatches(0), { total: 0, base: 0, bonus: 0, baseQuota: 30, bonusQuota: 30 });
  assert.deepEqual(countDailyBatches(30), { total: 30, base: 30, bonus: 0, baseQuota: 30, bonusQuota: 30 });
  assert.deepEqual(countDailyBatches(60), { total: 60, base: 30, bonus: 30, baseQuota: 30, bonusQuota: 30 });
  assert.equal(countDailyBatches(72).bonus, 42);
  assert.equal(countDailyBatches('abc').total, 0);
  assert.equal(countDailyBatches(-3).total, 0);
});

test('VIP summary recognises all active products and rejects inactive ones', () => {
  const both = summarizeVip({
    is_vip: 1,
    busi_vip: [
      { product_type: 'svip', is_vip: 1, vip_end_time: '2027-01-01 00:00:00' },
      { product_type: 'tvip', is_vip: 1, vip_end_time: '2026-12-31 00:00:00' },
      { product_type: 'dvip', is_vip: 0 },
    ],
  });
  assert.equal(both.verified, true);
  assert.equal(both.active, true);
  assert.deepEqual(both.labels, ['SVIP', '畅听 VIP']);
  assert.equal(both.expiresAt, '2027-01-01 00:00:00');

  const inactive = summarizeVip({ is_vip: 0, busi_vip: [{ product_type: 'svip', is_vip: 0 }] });
  assert.equal(inactive.verified, true);
  assert.equal(inactive.active, false);
  assert.deepEqual(inactive.labels, []);

  const scalar = summarizeVip({ is_vip: 1, vip_type: 3 });
  assert.equal(scalar.active, true);
  assert.deepEqual(scalar.labels, ['VIP']);
});

test('a verified member receives all 60 upstream songs and the bonus is labelled', () => {
  const result = classifyEntitlement({
    authenticated: true,
    vipState: { checked: true, verified: true, active: true, labels: ['SVIP'] },
    totalCount: 60,
  });
  assert.equal(result.status, 'member_bonus_received');
  assert.equal(result.totalReceived, 60);
  assert.equal(result.baseReceived, 30);
  assert.equal(result.bonusReceived, 30);
  assert.equal(result.bonusExpected, 30);
  assert.match(result.detail, /官方基础推荐 30 首 \+ 官方会员特权加赠 30 首，共 60 首/);
  assert.equal(result.bonusError, null);
});

test('a verified member whose upstream batch is only 30 is surfaced, never padded', () => {
  const result = classifyEntitlement({
    authenticated: true,
    vipState: { checked: true, verified: true, active: true, labels: ['SVIP'] },
    totalCount: 30,
  });
  assert.equal(result.status, 'member_bonus_missing');
  assert.equal(result.totalReceived, 30);
  assert.equal(result.bonusExpected, 30);
  assert.equal(result.bonusReceived, 0);
  assert.match(result.detail, /不用其他接口的歌曲冒充会员日推/);
});

test('partial bonus and non-member cases are distinct', () => {
  const partial = classifyEntitlement({
    authenticated: true,
    vipState: { checked: true, verified: true, active: true, labels: ['VIP'] },
    totalCount: 45,
  });
  assert.equal(partial.status, 'member_bonus_partial');
  assert.equal(partial.bonusReceived, 15);
  assert.match(partial.detail, /官方会员特权加赠 15 首/);

  const nonMember = classifyEntitlement({
    authenticated: true,
    vipState: { checked: true, verified: true, active: false, labels: [] },
    totalCount: 30,
  });
  assert.equal(nonMember.status, 'not_member');
  assert.equal(nonMember.bonusExpected, 0);
});

test('guest and failed VIP lookup never claim a member entitlement', () => {
  const guest = classifyEntitlement({
    authenticated: false,
    vipState: { checked: false, active: false, verified: false },
    totalCount: 30,
  });
  assert.equal(guest.status, 'guest');
  assert.equal(guest.verified, false);
  assert.equal(guest.active, false);

  const unverified = classifyEntitlement({
    authenticated: true,
    vipState: { checked: false, verified: false, active: false },
    totalCount: 30,
  });
  assert.equal(unverified.status, 'unverified');
  assert.equal(unverified.verified, false);
});

test('a failed member-bonus fetch is reported as retryable, never as a delivered bonus', () => {
  const failed = classifyEntitlement({
    authenticated: true,
    vipState: { checked: true, verified: true, active: true, labels: ['VIP'] },
    totalCount: 30,
    memberBonusError: 'UPSTREAM_REJECTED',
  });
  assert.equal(failed.status, 'member_bonus_unavailable');
  assert.equal(failed.bonusReceived, 0);
  assert.equal(failed.bonusExpected, 30);
  assert.equal(failed.bonusError, 'UPSTREAM_REJECTED');
  assert.match(failed.detail, /官方基础推荐 30 首已正常展示/);
  assert.doesNotMatch(failed.detail, /本次未下发|仅下发/);

  const sanitized = classifyEntitlement({
    authenticated: true,
    vipState: { checked: true, verified: true, active: true, labels: ['VIP'] },
    totalCount: 30,
    memberBonusError: 'bad detail with spaces',
  });
  assert.equal(sanitized.status, 'member_bonus_missing');
  assert.equal(sanitized.bonusError, null);
});
