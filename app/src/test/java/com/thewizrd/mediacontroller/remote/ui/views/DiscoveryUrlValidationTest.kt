package com.thewizrd.mediacontroller.remote.ui.views

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiscoveryUrlValidationTest {
    @Test
    fun normalizeManualServiceAddress_prependsHttpWhenSchemeMissing() {
        assertEquals("http://127.0.0.1:50000", normalizeManualServiceAddress("127.0.0.1:50000"))
        assertEquals("http://127.0.0.1:50000", normalizeManualServiceAddress("  127.0.0.1:50000  "))
    }

    @Test
    fun normalizeManualServiceAddress_preservesExplicitScheme() {
        assertEquals("http://127.0.0.1:50000", normalizeManualServiceAddress("http://127.0.0.1:50000"))
        assertEquals("https://example.com:8443", normalizeManualServiceAddress("https://example.com:8443"))
        assertEquals("HTTP://127.0.0.1:50000", normalizeManualServiceAddress("HTTP://127.0.0.1:50000"))
        assertEquals("ftp://127.0.0.1:21", normalizeManualServiceAddress("ftp://127.0.0.1:21"))
        assertEquals("httpx://127.0.0.1:50000", normalizeManualServiceAddress("httpx://127.0.0.1:50000"))
    }

    @Test
    fun isValidServiceUriComponents_acceptsValidHttpAndHttpsAddresses() {
        assertTrue(isValidServiceUriComponents("http", "127.0.0.1", 50000))
        assertTrue(isValidServiceUriComponents("https", "example.com", 443))
        assertTrue(isValidServiceUriComponents("HTTP", "192.168.1.10", 1))
        assertTrue(isValidServiceUriComponents("HTTPS", "192.168.1.10", 65535))
    }

    @Test
    fun isValidServiceUriComponents_rejectsInvalidSchemes() {
        assertFalse(isValidServiceUriComponents(null, "127.0.0.1", 50000))
        assertFalse(isValidServiceUriComponents("", "127.0.0.1", 50000))
        assertFalse(isValidServiceUriComponents("httpx", "127.0.0.1", 50000))
        assertFalse(isValidServiceUriComponents("ftp", "127.0.0.1", 21))
    }

    @Test
    fun isValidServiceUriComponents_rejectsBlankHostOrOutOfRangePort() {
        assertFalse(isValidServiceUriComponents("http", null, 50000))
        assertFalse(isValidServiceUriComponents("http", "", 50000))
        assertFalse(isValidServiceUriComponents("http", "   ", 50000))
        assertFalse(isValidServiceUriComponents("http", "127.0.0.1", -1))
        assertFalse(isValidServiceUriComponents("http", "127.0.0.1", 0))
        assertFalse(isValidServiceUriComponents("http", "127.0.0.1", 65536))
    }
}
