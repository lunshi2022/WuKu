'use strict';

/**
 * Pure, testable rules for the daily recommendation quota.
 *
 * KuGou's guest response exposes 30 songs. Third-party clients frequently
 * assume that is the only possible batch, even for an entitled account.
 * This module never invents songs: it only classifies what the upstream
 * actually delivered and compares it with the account's verified status.
 */

const BASE_DAILY_QUOTA = 30;
const MEMBER_BONUS_QUOTA = 30;

function toInteger(value, fallback = 0) {
  const number = Number(value);
  return Number.isFinite(number) ? Math.trunc(number) : fallback;
}

function countDailyBatches(totalCount) {
  const total = Math.max(0, toInteger(totalCount));
  const base = Math.min(total, BASE_DAILY_QUOTA);
  return {
    total,
    base,
    bonus: Math.max(0, total - BASE_DAILY_QUOTA),
    baseQuota: BASE_DAILY_QUOTA,
    bonusQuota: MEMBER_BONUS_QUOTA,
  };
}

function parseBooleanFlag(value) {
  return value === true || value === 1 || value === '1';
}

/**
 * Normalise the union-VIP response. A single account may hold several
 * products at once (for example SVIP and TVIP), so report all active ones.
 */
function summarizeVip(raw) {
  if (!raw || typeof raw !== 'object') {
    return { verified: false, active: false, tier: 'unknown', labels: [], expiresAt: null };
  }

  const products = [];
  if (Array.isArray(raw.busi_vip)) {
    for (const product of raw.busi_vip) {
      if (!product || !parseBooleanFlag(product.is_vip)) continue;
      const type = String(product.product_type || '').trim().toLowerCase();
      if (!type) continue;
      products.push({
        type,
        label: productLabel(type),
        expiresAt: product.vip_end_time || product.expire_time || null,
      });
    }
  }

  // Some gateway versions expose a scalar is_vip without the product array.
  const topLevelActive = parseBooleanFlag(raw.is_vip) || toInteger(raw.vip_type) > 0;
  if (products.length === 0 && topLevelActive) {
    products.push({ type: 'vip', label: productLabel('vip'), expiresAt: raw.vip_end_time || null });
  }

  const active = products.length > 0;
  const labels = [...new Set(products.map((product) => product.label))];
  const expiryCandidates = products
    .map((product) => product.expiresAt)
    .filter(Boolean)
    .map((value) => String(value));

  return {
    verified: true,
    active,
    tier: products[0]?.type || 'none',
    labels,
    expiresAt: expiryCandidates.length ? expiryCandidates.sort().at(-1) : null,
  };
}

function productLabel(type) {
  switch (type) {
    case 'svip':
      return 'SVIP';
    case 'tvip':
      return '畅听 VIP';
    case 'dvip':
      return 'VIP';
    case 'qvip':
      return '会员';
    case 'vip':
      return 'VIP';
    default:
      return type.toUpperCase();
  }
}

/**
 * Explain what the client received without ever upgrading the truth.
 *
 * vipState: { checked: boolean, active: boolean, labels?: string[], verified?: boolean }
 */
function classifyEntitlement({ authenticated, vipState = {}, totalCount, memberBonusError = null }) {
  const counts = countDailyBatches(totalCount);
  const verified = Boolean(authenticated && vipState.checked && vipState.verified !== false);
  const active = Boolean(verified && vipState.active);
  const labels = active && Array.isArray(vipState.labels) ? vipState.labels : [];
  const safeBonusError = typeof memberBonusError === 'string' && /^[A-Z0-9_]+$/.test(memberBonusError)
    ? memberBonusError
    : null;

  let status;
  let title;
  let detail;

  if (!authenticated) {
    status = 'guest';
    title = '游客模式';
    detail = `已取得官方今日推荐 ${counts.total} 首。登录并核验会员后，才会判断是否包含加赠批次。`;
  } else if (!verified) {
    status = 'unverified';
    title = '会员权益待核验';
    detail = `已登录，但本次未能向上游确认会员状态；仅展示实际收到的 ${counts.total} 首。`;
  } else if (!active) {
    status = 'not_member';
    title = '当前账号未核验到有效会员';
    detail = `官方本次返回 ${counts.total} 首。基础额度为 ${BASE_DAILY_QUOTA} 首，未检测到有效会员加赠权益。`;
  } else if (counts.bonus >= MEMBER_BONUS_QUOTA) {
    status = 'member_bonus_received';
    title = `已核验 ${labels.join(' · ')}`;
    detail = `官方基础推荐 ${counts.base} 首 + 官方会员特权加赠 ${counts.bonus} 首，共 ${counts.total} 首，全部保留。`;
  } else if (counts.bonus > 0) {
    status = 'member_bonus_partial';
    title = `已核验 ${labels.join(' · ')}`;
    detail = `官方基础推荐 ${counts.base} 首 + 官方会员特权加赠 ${counts.bonus} 首，共 ${counts.total} 首；加赠少于预期的 ${MEMBER_BONUS_QUOTA} 首，按实际数量展示。`;
  } else if (safeBonusError) {
    status = 'member_bonus_unavailable';
    title = `已核验 ${labels.join(' · ')} · 会员加赠本次未取到`;
    detail = `官方基础推荐 ${counts.total} 首已正常展示；会员特权加赠本次获取失败（${safeBonusError}），没有用其他歌曲补位，可稍后重试。`;
  } else {
    status = 'member_bonus_missing';
    title = `已核验 ${labels.join(' · ')}，但上游只返回 ${counts.total} 首`;
    detail = `本次官方会员特权加赠没有返回额外歌曲。客户端保留官方原样的 ${counts.total} 首基础推荐，不用其他接口的歌曲冒充会员日推。`;
  }

  return {
    status,
    title,
    detail,
    verified,
    active,
    labels,
    baseQuota: counts.baseQuota,
    bonusExpected: active ? MEMBER_BONUS_QUOTA : 0,
    baseReceived: counts.base,
    bonusReceived: counts.bonus,
    totalReceived: counts.total,
    bonusError: safeBonusError,
  };
}

module.exports = {
  BASE_DAILY_QUOTA,
  MEMBER_BONUS_QUOTA,
  countDailyBatches,
  summarizeVip,
  classifyEntitlement,
};
