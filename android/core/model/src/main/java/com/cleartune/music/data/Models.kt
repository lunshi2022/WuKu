package com.cleartune.music.data

data class Song(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val hash: String,
    val coverUrl: String,
    val durationMs: Long,
    val audioId: String,
    val albumId: String,
    /** Upstream primary artist id when the song row carried one; empty when unknown. */
    val artistId: String = "",
)

data class Entitlement(
    val status: String,
    val title: String,
    val detail: String,
    val verified: Boolean,
    val active: Boolean,
    val labels: List<String>,
    val baseQuota: Int,
    val bonusExpected: Int,
    val baseReceived: Int,
    val bonusReceived: Int,
    val totalReceived: Int,
)

data class VipStatus(
    val checked: Boolean = false,
    val checkedAt: String? = null,
    val verified: Boolean = false,
    val active: Boolean = false,
    val tier: String = "unknown",
    val labels: List<String> = emptyList(),
    val expiresAt: String? = null,
    val error: String? = null,
)

data class Account(
    val authenticated: Boolean,
    val nickname: String,
    val avatarUrl: String,
    val userId: String,
    val vip: VipStatus,
)

data class DailyPayload(
    val date: String,
    val coverUrl: String,
    val subtitle: String,
    val declaredCount: Int,
    val totalCount: Int,
    val fetchedAt: String,
    val account: Account?,
    val entitlement: Entitlement,
    val items: List<Song>,
)

data class QrStart(
    val qrSessionId: String,
    val imageDataUri: String,
    val expiresInSeconds: Int,
)

data class QrPoll(
    val status: String,
    val message: String,
    val sessionToken: String?,
    val account: Account?,
)

class ApiException(
    override val message: String,
    val code: String = "REQUEST_FAILED",
    val httpStatus: Int = 0,
) : Exception(message)
