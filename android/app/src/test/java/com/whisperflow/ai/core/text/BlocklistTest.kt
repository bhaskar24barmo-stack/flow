package com.whisperflow.ai.core.text

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BlocklistTest {

    @Test fun defaultPackagesIncludeBankingAndPasswordManagers() {
        assertTrue(Blocklist.DEFAULT_PACKAGES.contains("com.x8bit.bitwarden"))
        assertTrue(Blocklist.DEFAULT_PACKAGES.contains("com.phonepe.app"))
        assertTrue(Blocklist.DEFAULT_PACKAGES.contains("com.google.android.apps.walletnfcrel"))
    }

    @Test fun isBlockedMatchesCaseInsensitivelyWhenEnabled() {
        val set = setOf("com.example.bank")
        assertTrue(Blocklist.isBlocked("com.example.bank", set, enabled = true))
        assertTrue(Blocklist.isBlocked("COM.EXAMPLE.BANK", set, enabled = true))
        assertFalse(Blocklist.isBlocked("com.whatsapp", set, enabled = true))
    }

    @Test fun isBlockedReturnsFalseWhenDisabledOrPackageBlank() {
        val set = setOf("com.example.bank")
        assertFalse(Blocklist.isBlocked("com.example.bank", set, enabled = false))
        assertFalse(Blocklist.isBlocked(null, set, enabled = true))
        assertFalse(Blocklist.isBlocked("   ", set, enabled = true))
    }

    @Test fun normalizePackageNameValidatesFormat() {
        assertEquals("com.bank.app", Blocklist.normalizePackageName("  Com.Bank.App "))
        assertNull(Blocklist.normalizePackageName(""))
        assertNull(Blocklist.normalizePackageName("singleword"))
        assertNull(Blocklist.normalizePackageName("com.bad package"))
        assertNull(Blocklist.normalizePackageName("123.invalid.pkg"))
    }

    @Test fun addAndRemovePackageWorkCleanly() {
        val initial = setOf("com.one.app")
        val added = Blocklist.addPackage(initial, "Com.Two.App")!!
        assertEquals(setOf("com.one.app", "com.two.app"), added)
        assertNull(Blocklist.addPackage(initial, "not a package"))

        val removed = Blocklist.removePackage(added, "COM.ONE.APP")
        assertEquals(setOf("com.two.app"), removed)
    }
}
