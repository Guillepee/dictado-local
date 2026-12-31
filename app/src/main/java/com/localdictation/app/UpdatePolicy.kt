package com.localdictation.app

import java.net.URL

internal object UpdatePolicy {
    const val REPO = "Guillepee/dictado-local"
    const val APK_NAME = "Dictado-Local-signed.apk"
    const val MAX_APK_BYTES = 100L * 1024 * 1024
    private val versionPattern = Regex("v?(0|[1-9][0-9]{0,5})\\.(0|[1-9][0-9]{0,5})\\.(0|[1-9][0-9]{0,5})")
    private val digestPattern = Regex("sha256:([0-9a-fA-F]{64})")

    fun versionParts(value: String): List<Int>? =
        versionPattern.matchEntire(value)?.groupValues?.drop(1)?.map { it.toInt() }

    fun newer(candidate: String, installed: String): Boolean {
        val a = versionParts(candidate) ?: return false
        val b = versionParts(installed) ?: return false
        for (i in a.indices) if (a[i] != b[i]) return a[i] > b[i]
        return false
    }

    fun sha256(digest: String): String? =
        digestPattern.matchEntire(digest)?.groupValues?.get(1)?.lowercase(java.util.Locale.ROOT)

    // All requests are anonymous. Reject unexpected redirect hosts.
    fun allowed(url: URL): Boolean = url.protocol == "https" && url.userInfo == null &&
        (url.port == -1 || url.port == 443) &&
        url.host.lowercase(java.util.Locale.ROOT) in setOf(
            "api.github.com", "github.com", "release-assets.githubusercontent.com",
            "objects.githubusercontent.com", "github-releases.githubusercontent.com",
            "github-production-release-asset-2e65be.s3.amazonaws.com"
        )

}
