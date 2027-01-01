package com.localdictation.app

import android.content.Context
import java.io.File

/** Shared preferences and private file paths for both the Activity and floating dictation. */
internal class ModelLibrary(context: Context) {
    private val prefs = context.getSharedPreferences("dictation", Context.MODE_PRIVATE)
    val root = File(context.filesDir, "models").apply { mkdirs() }
    val vad: File get() = File(root, "vad.onnx")

    fun selection(): ModelSelection {
        val all = prefs.all // one coherent preference snapshot
        val profile = ModelCatalog.resolve(all[ModelCatalog.ACTIVE_KEY] as? String)
        return ModelSelection(profile, profile.files(root),
            profile.compatibleLanguage(all[ModelCatalog.LANGUAGE_KEY] as? String))
    }

    fun select(profile: ModelPackage): ModelSelection {
        val files = profile.files(root)
        require(files.acoustic.isFile && files.vad.isFile) { "Instalá el paquete y Silero VAD antes de activarlo." }
        val previous = selection()
        val requested = if (profile.id == previous.profile.id) previous.language else
            prefs.getString(ModelCatalog.languageKey(profile), previous.language)
        val language = profile.compatibleLanguage(requested)
        prefs.edit().putString(ModelCatalog.languageKey(previous.profile), previous.language)
            .putString(ModelCatalog.ACTIVE_KEY, profile.id)
            .putString(ModelCatalog.LANGUAGE_KEY, language)
            .putString(ModelCatalog.languageKey(profile), language).apply()
        return ModelSelection(profile, files, language)
    }

    fun setLanguage(requested: String) {
        val active = selection()
        val language = active.profile.compatibleLanguage(requested)
        require(language == requested) { "Idioma incompatible con el modelo activo." }
        prefs.edit().putString(ModelCatalog.LANGUAGE_KEY, language)
            .putString(ModelCatalog.languageKey(active.profile), language).apply()
    }

    fun installed(profile: ModelPackage) = profile.files(root).acoustic.isFile

    fun remove(profile: ModelPackage) {
        val token = ModelAccess.gate.write() ?: error("Hay un dictado o una descarga en curso.")
        token.use {
            require(selection().profile.id != profile.id) { "Activá otro modelo antes de eliminar este." }
            val file = profile.files(root).acoustic
            check(!file.exists() || file.delete()) { "No se pudo eliminar el archivo." }
            TinyAsrModelCache.invalidate()
        }
    }

    class Session(val selection: ModelSelection, private val token: AutoCloseable) : AutoCloseable {
        override fun close() = token.close()
    }
    fun beginSession(): Session {
        val token = ModelAccess.gate.read() ?: error("Esperá a que termine la instalación de modelos.")
        try {
            val selected = selection()
            check(selected.ready) { "Instalá el modelo y Silero VAD desde Ajustes." }
            return Session(selected, token)
        } catch (t: Throwable) {
            token.close()
            throw t
        }
    }
}
