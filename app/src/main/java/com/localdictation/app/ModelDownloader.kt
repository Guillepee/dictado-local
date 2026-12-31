package com.localdictation.app

import java.io.File
import java.io.IOException
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.zip.GZIPInputStream
import java.util.Locale

/** Built-in, verified catalog. No arbitrary executable code, no upload or audio input. */
enum class ModelDownload(val title: String, val filename: String, val sha256: String) {
    ASR("TinyASR", "en-es-it-pt.tzf.gz", "7f2dcfcf16abd076769291aff538afa48ae08697c1ec69b90c7b9896f28b2e20"),
    VAD("Silero VAD", "silero_vad.onnx.gz", "4f4fd094f7d05a852d037c5c190c91fd2c0b87047f4f788da63ad7322e7fbc13");

    val url: URL get() = URL("https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/$filename")
}

object ModelDownloader {
    private const val MAX_BYTES = 256L * 1024 * 1024

    fun install(model: ModelDownload, target: File, cancelled: () -> Boolean, progress: (String) -> Unit) {
        val parent = requireNotNull(target.parentFile)
        val archive = File.createTempFile("download-", ".gz", parent)
        var decoded: File? = null
        try {
            val unpacked = File.createTempFile("model-", ".tmp", parent)
            decoded = unpacked
            download(model, archive, cancelled, progress)
            checkActive(cancelled)
            progress("Verificando y descomprimiendo...")
            GZIPInputStream(archive.inputStream().buffered()).use { input ->
                unpacked.outputStream().buffered().use { output ->
                    val buf = ByteArray(65536)
                    var total = 0L
                    while (true) {
                        checkActive(cancelled)
                        val count = input.read(buf)
                        if (count < 0) break
                        total += count
                        require(total <= MAX_BYTES) { "Modelo descomprimido demasiado grande" }
                        output.write(buf, 0, count)
                    }
                    require(total > 0) { "Modelo vacío" }
                }
            }
            checkActive(cancelled)
            // Same-directory atomic replacement: retain a working model on download failure.
            Files.move(unpacked.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            progress("Instalado")
        } finally {
            archive.delete()
            decoded?.delete()
        }
    }

    private fun checkActive(cancelled: () -> Boolean) {
        if (cancelled()) throw IOException("Descarga cancelada")
    }

    private fun download(model: ModelDownload, output: File, cancelled: () -> Boolean, progress: (String) -> Unit) {
        var url = model.url
        // Hugging Face uses HTTPS redirects to its model storage CDN.
        repeat(8) {
            checkActive(cancelled)
            require(url.protocol == "https") { "Redirección no segura" }
            val conn = url.openConnection() as HttpsURLConnection
            conn.instanceFollowRedirects = false
            conn.connectTimeout = 15000
            conn.readTimeout = 30000
            conn.requestMethod = "GET"
            conn.setRequestProperty("Accept-Encoding", "identity")
            try {
                val code = conn.responseCode
                if (code in 300..399) {
                    url = URL(url, conn.getHeaderField("Location") ?: throw IOException("Redirección inválida"))
                    return@repeat
                }
                if (code != 200) throw IOException("Error HTTP $code")
                val length = conn.contentLengthLong
                require(length <= MAX_BYTES) { "Archivo demasiado grande" }
                val digest = MessageDigest.getInstance("SHA-256")
                var total = 0L
                var last = -1L
                conn.inputStream.buffered().use { input ->
                    output.outputStream().buffered().use { out ->
                        val buffer = ByteArray(65536)
                        while (true) {
                            checkActive(cancelled)
                            val count = input.read(buffer)
                            if (count < 0) break
                            total += count
                            require(total <= MAX_BYTES) { "Archivo demasiado grande" }
                            digest.update(buffer, 0, count)
                            out.write(buffer, 0, count)
                            val step = if (length > 0) total * 100 / length else total / (1024 * 1024)
                            if (step != last) {
                                last = step
                                progress(if (length > 0) "Descargando ${step.coerceIn(0, 100)}%" else "Descargando $step MB")
                            }
                        }
                    }
                }
                if (length >= 0 && total != length) throw IOException("Descarga incompleta")
                val hash = digest.digest().joinToString("") { String.format(Locale.ROOT, "%02x", it.toInt() and 255) }
                if (hash != model.sha256) throw IOException("El archivo no coincide con la versión verificada")
                return
            } finally {
                conn.disconnect()
            }
        }
        throw IOException("Demasiadas redirecciones")
    }
}
