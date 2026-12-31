package com.cleartune.music.apple.embedded

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EntitlementPolicyTest {
    private val member = VipState(verified = true, active = true, tier = "svip", labels = listOf("SVIP"))
    private val lapsed = VipState(verified = true, active = false, tier = "none")
    private val unverified = VipState(verified = false, active = false, tier = "unknown")

    @Test
    fun guestNeverClaimsMembershipOrExpectedBonus() {
        val result = EntitlementPolicy.classify(
            authenticated = false,
            vipState = member,
            vipChecked = true,
            totalCount = 45,
            memberBonusError = null,
        )
        assertEquals("guest", result.getString("status"))
        assertFalse(result.getBoolean("verified"))
        assertFalse(result.getBoolean("active"))
        assertEquals(0, result.getJSONArray("labels").length())
        assertEquals(30, result.getInt("baseReceived"))
        assertEquals(15, result.getInt("bonusReceived"))
        assertEquals(0, result.getInt("bonusExpected"))
    }

    @Test
    fun loggedInButUncheckedOrUnverifiedIsNeverTreatedAsMember() {
        val unchecked = EntitlementPolicy.classify(
            authenticated = true,
            vipState = member,
            vipChecked = false,
            totalCount = 60,
            memberBonusError = null,
        )
        assertEquals("unverified", unchecked.getString("status"))
        assertFalse(unchecked.getBoolean("verified"))
        assertFalse(unchecked.getBoolean("active"))
        assertEquals(0, unchecked.getInt("bonusExpected"))

        val missingState = EntitlementPolicy.classify(
            authenticated = true,
            vipState = null,
            vipChecked = true,
            totalCount = 60,
            memberBonusError = null,
        )
        assertEquals("unverified", missingState.getString("status"))
        assertFalse(missingState.getBoolean("verified"))

        val flagged = EntitlementPolicy.classify(
            authenticated = true,
            vipState = unverified,
            vipChecked = true,
            totalCount = 60,
            memberBonusError = null,
        )
        assertEquals("unverified", flagged.getString("status"))
        assertFalse(flagged.getBoolean("verified"))
        assertFalse(flagged.getBoolean("active"))
    }

    @Test
    fun verifiedAccountWithoutActiveVipReportsActualCountsOnly() {
        val result = EntitlementPolicy.classify(
            authenticated = true,
            vipState = lapsed,
            vipChecked = true,
            totalCount = 60,
            memberBonusError = null,
        )
        assertEquals("not_member", result.getString("status"))
        assertTrue(result.getBoolean("verified"))
        assertFalse(result.getBoolean("active"))
        assertEquals(30, result.getInt("baseReceived"))
        assertEquals(30, result.getInt("bonusReceived"))
        assertEquals(0, result.getInt("bonusExpected"))
        assertEquals(0, result.getJSONArray("labels").length())
    }

    @Test
    fun activeMemberReportsFullPartialAndMissingBonusByActualCounts() {
        val full = EntitlementPolicy.classify(
            authenticated = true,
            vipState = member,
            vipChecked = true,
            totalCount = 60,
            memberBonusError = null,
        )
        assertEquals("member_bonus_received", full.getString("status"))
        assertTrue(full.getBoolean("verified"))
        assertTrue(full.getBoolean("active"))
        assertEquals(listOf("SVIP"), full.getJSONArray("labels").let { array ->
            (0 until array.length()).map { array.getString(it) }
        })
        assertEquals(30, full.getInt("baseQuota"))
        assertEquals(30, full.getInt("bonusExpected"))
        assertEquals(30, full.getInt("baseReceived"))
        assertEquals(30, full.getInt("bonusReceived"))
        assertEquals(60, full.getInt("totalReceived"))

        val partial = EntitlementPolicy.classify(
            authenticated = true,
            vipState = member,
            vipChecked = true,
            totalCount = 45,
            memberBonusError = null,
        )
        assertEquals("member_bonus_partial", partial.getString("status"))
        assertEquals(15, partial.getInt("bonusReceived"))
        assertEquals(30, partial.getInt("bonusExpected"))

        val missing = EntitlementPolicy.classify(
            authenticated = true,
            vipState = member,
            vipChecked = true,
            totalCount = 30,
            memberBonusError = null,
        )
        assertEquals("member_bonus_missing", missing.getString("status"))
        assertEquals(0, missing.getInt("bonusReceived"))
        assertEquals(30, missing.getInt("totalReceived"))
        assertFalse(missing.has("bonusError"))
    }

    @Test
    fun bonusFailureIsReportedOnlyWhenTheCodeIsSafe() {
        val safe = EntitlementPolicy.classify(
            authenticated = true,
            vipState = member,
            vipChecked = true,
            totalCount = 30,
            memberBonusError = "MEMBER_DAILY_UNAVAILABLE",
        )
        assertEquals("member_bonus_unavailable", safe.getString("status"))
        assertEquals("MEMBER_DAILY_UNAVAILABLE", safe.getString("bonusError"))
        assertEquals(30, safe.getInt("totalReceived"))

        val unsafe = EntitlementPolicy.classify(
            authenticated = true,
            vipState = member,
            vipChecked = true,
            totalCount = 30,
            memberBonusError = "raw upstream text!",
        )
        assertEquals("member_bonus_missing", unsafe.getString("status"))
        assertFalse(unsafe.has("bonusError"))
    }

    @Test
    fun negativeOrZeroTotalsClampWithoutInventingSongs() {
        val negative = EntitlementPolicy.classify(
            authenticated = false,
            vipState = member,
            vipChecked = true,
            totalCount = -5,
            memberBonusError = null,
        )
        assertEquals("guest", negative.getString("status"))
        assertEquals(0, negative.getInt("totalReceived"))
        assertEquals(0, negative.getInt("baseReceived"))
        assertEquals(0, negative.getInt("bonusReceived"))
    }
}
