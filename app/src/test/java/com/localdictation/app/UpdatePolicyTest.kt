package com.localdictation.app

import java.net.URL
import org.junit.Assert.*
import org.junit.Test

class UpdatePolicyTest {
    @Test fun comparesNumericVersions() {
        assertTrue(UpdatePolicy.newer("v0.10.0", "0.9.0"))
        assertFalse(UpdatePolicy.newer("v0.7.0", "0.7.0"))
        assertFalse(UpdatePolicy.newer("v0.6.0", "0.7.0"))
    }
    @Test fun rejectsInvalidVersions() {
        assertFalse(UpdatePolicy.newer("v0.8.0-beta", "0.7.0"))
        assertFalse(UpdatePolicy.newer("v00.8.0", "0.7.0"))
        assertFalse(UpdatePolicy.newer("v9999999999.8.0", "0.7.0"))
    }
    @Test fun validatesDigest() {
        val hex = "AB".repeat(32)
        assertEquals(hex.lowercase(), UpdatePolicy.sha256("sha256:$hex"))
        assertNull(UpdatePolicy.sha256("sha256:bad"))
    }
    @Test fun deniesCleartextAndUntrustedHosts() {
        assertFalse(UpdatePolicy.allowed(URL("http://api.github.com/repos/Guillepee/dictado-local/releases/latest")))
        assertFalse(UpdatePolicy.allowed(URL("https://api.github.com.example.org/")))
        assertFalse(UpdatePolicy.allowed(URL("https://api.github.com:444/")))
        assertFalse(UpdatePolicy.allowed(URL("https://name@api.github.com/")))
    }
    @Test fun permitsExpectedGitHubHosts() {
        assertTrue(UpdatePolicy.allowed(URL("https://release-assets.githubusercontent.com/path")))
        assertTrue(UpdatePolicy.allowed(URL("https://github.com/Guillepee/dictado-local/releases")))
        assertTrue(UpdatePolicy.allowed(URL("https://api.github.com/repos/Guillepee/dictado-local/releases/latest")))
        assertFalse(UpdatePolicy.allowed(URL("https://example.com/file.apk")))
    }
}
