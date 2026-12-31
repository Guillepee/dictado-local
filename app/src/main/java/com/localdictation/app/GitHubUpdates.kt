package com.localdictation.app

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection

internal data class AvailableUpdate(val tag: String, val assetId: Long, val size: Long, val sha256: String)

internal class GitHubUpdates(private val context: Context) {
    private val api = "https://api.github.com/repos/" + UpdatePolicy.REPO
    private val pm = context.packageManager
    @Suppress("DEPRECATION")
    private val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
    @Suppress("DEPRECATION")
    val installed: PackageInfo get() = pm.getPackageInfo(context.packageName, flags)
    val directory = File(context.cacheDir, "updates")
    val apk = File(directory, "update.apk")

    private fun connection(start: URL, accept: String): HttpsURLConnection {
        var url = start
        repeat(6) {
            check(UpdatePolicy.allowed(url)) { "Redirección de descarga no permitida." }
            val conn = (url.openConnection() as HttpsURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 15000
                readTimeout = 20000
                setRequestProperty("Accept", accept)
                setRequestProperty("User-Agent", "Dictado-Local-Android")
                if (url.host.equals("api.github.com", true)) setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            }
            try {
                when (val status = conn.responseCode) {
                    200 -> return conn
                    301, 302, 303, 307, 308 -> {
                        val next = conn.getHeaderField("Location") ?: error("Redirección inválida.")
                        url = URL(url, next)
                        conn.disconnect()
                    }
                    401, 403, 404 -> error("No se pudo acceder a la última publicación pública de GitHub.")
                    else -> error("GitHub respondió con código $status.")
                }
            } catch (e: Exception) {
                conn.disconnect()
                throw e
            }
        }
        error("Demasiadas redirecciones.")
    }

    fun latest(): AvailableUpdate? {
        val conn = connection(URL("$api/releases/latest"), "application/vnd.github+json")
        val text = try {
            conn.inputStream.use { input ->
                val bytes = input.readNBytesCompat(1024 * 1024)
                bytes.toString(Charsets.UTF_8)
            }
        } finally { conn.disconnect() }
        val release = JSONObject(text)
        check(!release.optBoolean("draft") && !release.optBoolean("prerelease")) { "La publicación no es estable." }
        val tag = release.getString("tag_name")
        check(UpdatePolicy.versionParts(tag) != null) { "Versión publicada no válida." }
        if (!UpdatePolicy.newer(tag, installed.versionName.orEmpty())) return null
        val assets = release.getJSONArray("assets")
        for (i in 0 until assets.length()) {
            val asset = assets.getJSONObject(i)
            if (asset.optString("name") != UpdatePolicy.APK_NAME || asset.optString("state") != "uploaded") continue
            val size = asset.getLong("size")
            val id = asset.getLong("id")
            val digest = UpdatePolicy.sha256(asset.optString("digest"))
                ?: error("La publicación no incluye una huella SHA-256 válida.")
            check(size in 1..UpdatePolicy.MAX_APK_BYTES && id > 0) { "APK de tamaño o identificador inválido." }
            return AvailableUpdate(tag, id, size, digest)
        }
        error("La versión publicada no contiene un APK firmado.")
    }

    fun download(update: AvailableUpdate, cancelled: () -> Boolean, progress: (Int) -> Unit) {
        check(directory.isDirectory || directory.mkdirs()) { "No se pudo preparar la descarga." }
        val tmp = File(directory, "download.tmp.apk")
        apk.delete()
        tmp.delete()
        val conn = connection(URL("https://github.com/" + UpdatePolicy.REPO + "/releases/download/" + update.tag + "/" + UpdatePolicy.APK_NAME), "application/octet-stream")
        try {
            val md = MessageDigest.getInstance("SHA-256")
            var count = 0L
            var last = -1
            conn.inputStream.use { input ->
                tmp.outputStream().use { out ->
                    val buffer = ByteArray(65536)
                    while (true) {
                        check(!cancelled()) { "Descarga cancelada." }
                        val n = input.read(buffer)
                        if (n < 0) break
                        count += n
                        check(count <= update.size) { "Tamaño inesperado de la descarga." }
                        md.update(buffer, 0, n); out.write(buffer, 0, n)
                        val current = (count * 100 / update.size).toInt()
                        if (current != last) { progress(current); last = current }
                    }
                }
            }
            check(count == update.size && md.digest().toHex() == update.sha256) { "APK incompleto o huella incorrecta." }
            verifyArchive(tmp, update.tag)
            check(!cancelled()) { "Descarga cancelada." }
            check(tmp.renameTo(apk)) { "No se pudo guardar el APK." }
        } finally { conn.disconnect(); tmp.delete() }
    }

    @Suppress("DEPRECATION")
    fun verifyArchive(file: File, expectedTag: String? = null) {
        check(file.isFile) { "Descargá la actualización primero." }
        val current = installed
        val incoming = pm.getPackageArchiveInfo(file.absolutePath, flags) ?: error("El archivo no es un APK válido.")
        check(incoming.packageName == context.packageName) { "La aplicación no coincide." }
        fun code(info: PackageInfo): Long = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
        check(code(incoming) > code(current) && UpdatePolicy.newer(incoming.versionName.orEmpty(), current.versionName.orEmpty())) {
            "La actualización no es más reciente."
        }
        if (expectedTag != null) check(UpdatePolicy.versionParts(expectedTag) == UpdatePolicy.versionParts(incoming.versionName.orEmpty())) {
            "La versión del APK no coincide con la publicación."
        }
        fun signers(info: PackageInfo): Set<String> {
            val signatures = if (Build.VERSION.SDK_INT >= 28) info.signingInfo?.apkContentsSigners else info.signatures
            return signatures.orEmpty().map { MessageDigest.getInstance("SHA-256").digest(it.toByteArray()).toHex() }.toSet()
        }
        val trusted = signers(current)
        check(trusted.isNotEmpty() && trusted == signers(incoming)) { "La firma de la actualización no coincide." }
    }
}

internal fun ByteArray.toHex() = joinToString("") { "%02x".format(it.toInt() and 255) }

private fun java.io.InputStream.readNBytesCompat(limit: Int): ByteArray {
    val result = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
        val n = read(buffer)
        if (n < 0) break
        check(result.size() + n <= limit) { "Respuesta de GitHub demasiado grande." }
        result.write(buffer, 0, n)
    }
    return result.toByteArray()
}
