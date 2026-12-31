package com.v2ray.ang.ui.server

import com.v2ray.ang.ui.mobile.server.DialModeHelper
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class DialModeHelperTest {

    @Test
    fun formatsPlainAndNormalizedDomains() {
        assertEquals("Decoy222.auto.cloudflare.com", DialModeHelper.formatCustomDecoyDomain("cloudflare.com"))
        assertEquals("Decoy222.auto.example.org", DialModeHelper.formatCustomDecoyDomain("  Example.ORG  "))
        assertEquals("Decoy222.auto.sub.example.com", DialModeHelper.formatCustomDecoyDomain("https://sub.example.com/path?a=1#b"))
        assertEquals("Decoy222.auto.example.com", DialModeHelper.formatCustomDecoyDomain("http://example.com/"))
        assertEquals("Decoy222.auto.chatgpt.com", DialModeHelper.formatCustomDecoyDomain("Decoy222.auto.chatgpt.com"))
        assertEquals("Decoy222.auto.chatgpt.com", DialModeHelper.formatCustomDecoyDomain("decoy222.auto.CHATGPT.com."))
    }

    @Test
    fun rejectsInvalidDomainsAndIpLiterals() {
        assertNull(DialModeHelper.formatCustomDecoyDomain(""))
        assertNull(DialModeHelper.formatCustomDecoyDomain("   "))
        assertNull(DialModeHelper.formatCustomDecoyDomain("localhost"))
        assertNull(DialModeHelper.formatCustomDecoyDomain("1.1.1.1"))
        assertNull(DialModeHelper.formatCustomDecoyDomain("::1"))
        assertNull(DialModeHelper.formatCustomDecoyDomain("bad_domain.com"))
        assertNull(DialModeHelper.formatCustomDecoyDomain("a b.com"))
        assertNull(DialModeHelper.formatCustomDecoyDomain("-leading.com"))
        assertNull(DialModeHelper.formatCustomDecoyDomain("trailing-.com"))
        assertNull(DialModeHelper.formatCustomDecoyDomain("example.com:443"))
        assertNull(DialModeHelper.formatCustomDecoyDomain("${"a".repeat(64)}.com"))
        assertNull(DialModeHelper.formatCustomDecoyDomain("${"a".repeat(60)}.${"b".repeat(60)}.${"c".repeat(60)}.${"d".repeat(60)}.com"))
    }

    @Test
    fun extractsCustomDecoyDomainOnlyForAutoPrefix() {
        assertEquals("chatgpt.com", DialModeHelper.extractCustomDecoyDomain("Decoy222.auto.chatgpt.com"))
        assertEquals("example.com", DialModeHelper.extractCustomDecoyDomain("  decoy222.auto.example.com "))
        assertEquals("", DialModeHelper.extractCustomDecoyDomain("oob.0"))
        assertEquals("", DialModeHelper.extractCustomDecoyDomain("Decoy222.swap.10.example.com"))
        assertEquals("", DialModeHelper.extractCustomDecoyDomain(""))
    }

    @Test
    fun confirmsPresetReplacementOnlyForCustomValues() {
        val presets = setOf("oob.0", "oob.0,0", "ttl.10", "Decoy222.auto.chatgpt.com")
        assertFalse(DialModeHelper.shouldConfirmPresetReplacement("", presets))
        assertFalse(DialModeHelper.shouldConfirmPresetReplacement("   ", presets))
        assertFalse(DialModeHelper.shouldConfirmPresetReplacement("oob.0", presets))
        assertFalse(DialModeHelper.shouldConfirmPresetReplacement("Decoy222.auto.chatgpt.com", presets))
        assertTrue(DialModeHelper.shouldConfirmPresetReplacement("Decoy222.auto.example.com", presets))
        assertTrue(DialModeHelper.shouldConfirmPresetReplacement("Decoy222.swap.10.example.com", presets))
    }
}
