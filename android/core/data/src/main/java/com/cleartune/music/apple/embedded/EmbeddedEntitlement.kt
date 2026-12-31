package com.cleartune.music.apple.embedded

import org.json.JSONObject

/**
 * Maps the account's verified VIP state and the actual number of songs
 * received into the daily-recommendation entitlement UI payload. Never
 * inflates counts, never treats an unverified or inactive account as a member.
 */
internal object EntitlementPolicy {
    fun classify(
        authenticated: Boolean,
        vipState: VipState?,
        vipChecked: Boolean,
        totalCount: Int,
        memberBonusError: String?,
    ): JSONObject {
        val total = totalCount.coerceAtLeast(0)
        val base = minOf(total, 30)
        val bonus = (total - 30).coerceAtLeast(0)
        val verified = authenticated && vipChecked && (vipState?.verified != false) && vipState != null
        val active = verified && vipState.active
        val labels = if (active) vipState.labels else emptyList()
        val safeError = memberBonusError?.takeIf { Regex("^[A-Z0-9_]+$").matches(it) }
        val status: String
        val title: String
        val detail: String
        val labelText = labels.joinToString(" · ")
        when {
            !authenticated -> {
                status = "guest"
                title = "游客模式"
                detail = "已取得官方今日推荐 $total 首。登录并核验会员后，才会判断是否包含加赠批次。"
            }
            !verified -> {
                status = "unverified"
                title = "会员权益待核验"
                detail = "已登录，但本次未能向上游确认会员状态；仅展示实际收到的 $total 首。"
            }
            !active -> {
                status = "not_member"
                title = "当前账号未核验到有效会员"
                detail = "官方本次返回 $total 首。基础额度为 30 首，未检测到有效会员加赠权益。"
            }
            bonus >= 30 -> {
                status = "member_bonus_received"
                title = "已核验 $labelText"
                detail = "官方基础推荐 $base 首 + 官方会员特权加赠 $bonus 首，共 $total 首，全部保留。"
            }
            bonus > 0 -> {
                status = "member_bonus_partial"
                title = "已核验 $labelText"
                detail = "官方基础推荐 $base 首 + 官方会员特权加赠 $bonus 首，共 $total 首；加赠少于预期的 30 首，按实际数量展示。"
            }
            safeError != null -> {
                status = "member_bonus_unavailable"
                title = "已核验 $labelText · 会员加赠本次未取到"
                detail = "官方基础推荐 $total 首已正常展示；会员特权加赠本次获取失败（$safeError），没有用其他歌曲补位，可稍后重试。"
            }
            else -> {
                status = "member_bonus_missing"
                title = "已核验 $labelText，但上游只返回 $total 首"
                detail = "本次官方会员特权加赠没有返回额外歌曲。客户端保留官方原样的 $total 首基础推荐，不用其他接口的歌曲冒充会员日推。"
            }
        }
        return JSONObject().apply {
            put("status", status)
            put("title", title)
            put("detail", detail)
            put("verified", verified)
            put("active", active)
            put("labels", KugouNormalize.jsonArrayOfStrings(labels))
            put("baseQuota", 30)
            put("bonusExpected", if (active) 30 else 0)
            put("baseReceived", base)
            put("bonusReceived", bonus)
            put("totalReceived", total)
            if (safeError != null) put("bonusError", safeError)
        }
    }
}
