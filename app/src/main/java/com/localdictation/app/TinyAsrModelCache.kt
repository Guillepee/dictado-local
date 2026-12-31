package com.localdictation.app

import java.io.File

internal object ModelCacheSettings {
    const val PREF_KEY = "model_cache_seconds"
    const val DEFAULT_SECONDS = 120
    val options = listOf(0, 30, 120, 300, 600)
    fun normalize(seconds: Int) = seconds.takeIf { it in options } ?: DEFAULT_SECONDS
    fun label(seconds: Int) = when (seconds) {
        0 -> "Desactivada"
        30 -> "30 segundos"
        else -> (seconds / 60).toString() + " min"
    }
}

/** File identity changes on manual import/download; explicit invalidation also covers
 * replacements that happen to have identical timestamps and sizes. */
internal data class ModelFileStamp(val path: String, val size: Long, val modified: Long) {
    companion object {
        fun of(file: File): ModelFileStamp {
            require(file.isFile) { "Importá el modelo y VAD" }
            return ModelFileStamp(file.absolutePath, file.length(), file.lastModified())
        }
    }
}
internal data class ModelPairKey(val acoustic: ModelFileStamp, val vad: ModelFileStamp) {
    companion object {
        fun of(files: ModelFiles) = ModelPairKey(ModelFileStamp.of(files.acoustic), ModelFileStamp.of(files.vad))
    }
}

/** Shared by the Activity and accessibility service in the same Android process. */
internal object TinyAsrModelCache {
    private val cache = IdleModelCache<ModelPairKey, Long>(
        load = { key -> NativeTinyAsr.loadModels(key.acoustic.path, key.vad.path).also { check(it != 0L) } },
        dispose = { NativeTinyAsr.freeModels(it) },
        nowMs = { android.os.SystemClock.elapsedRealtime() }
    )

    fun acquire(files: ModelFiles) = cache.acquire(ModelPairKey.of(files))
    fun configure(seconds: Int) = cache.setRetention(ModelCacheSettings.normalize(seconds) * 1000L)
    fun invalidate() = cache.invalidate()
}
