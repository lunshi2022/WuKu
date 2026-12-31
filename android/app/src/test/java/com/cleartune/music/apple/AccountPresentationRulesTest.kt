package com.cleartune.music.apple

import com.cleartune.music.data.Account
import com.cleartune.music.data.VipStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AccountPresentationRulesTest {
    @Test
    fun vipExpiryDateReducesOfficialTimestampToCalendarDate() {
        assertEquals("2030-01-01", vipExpiryDate("2030-01-01 00:00:00"))
        assertEquals("2030-01-01", vipExpiryDate("2030-01-01T00:00:00"))
        assertEquals("2030-01-01", vipExpiryDate("2030-01-01"))
        assertNull(vipExpiryDate(null))
        assertNull(vipExpiryDate(""))
        assertNull(vipExpiryDate("not-a-date"))
        assertNull(vipExpiryDate("2027-13-40"))
    }

    @Test
    fun activeMemberStatusIncludesOfficialExpiryWhenAvailable() {
        val withExpiry = Account(
            authenticated = true,
            nickname = "测试用户",
            avatarUrl = "",
            userId = "1",
            vip = VipStatus(checked = true, verified = true, active = true, labels = listOf("VIP"), expiresAt = "2030-01-01 00:00:00"),
        )
        assertEquals("有效会员 · 有效期至 2030-01-01", accountEntitlementStatus(withExpiry))
        val withoutExpiry = withExpiry.copy(vip = withExpiry.vip.copy(expiresAt = null))
        assertEquals("账号已连接 · 有效会员", accountEntitlementStatus(withoutExpiry))
    }
}
