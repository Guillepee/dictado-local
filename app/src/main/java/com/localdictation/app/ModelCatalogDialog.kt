package com.localdictation.app

import android.app.Activity
import android.text.Editable
import android.text.TextWatcher
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.ListView
import java.text.Normalizer
import java.util.Locale

/** Searchable, installed-first catalog. All actions are delegated to the existing Activity. */
internal class ModelCatalogDialog(
    private val activity: Activity,
    private val library: ModelLibrary,
    private val onChoose: (ModelPackage) -> Unit
) {
    fun show() {
        val design = VoiceDesign(activity)
        val panel = design.panel().apply { isFocusableInTouchMode = true }
        val search = design.field("Buscar por idioma o código").apply {
            inputType = android.text.InputType.TYPE_CLASS_TEXT
        }
        panel.addView(search, LinearLayout.LayoutParams(-1, -2))
        val count = design.text("", VoiceDesign.TextRole.DETAIL, design.blue).apply {
            setPadding(0, design.dp(8), 0, design.dp(8))
        }
        panel.addView(count)
        val list = ListView(activity).apply {
            divider = android.graphics.drawable.ColorDrawable(design.border)
            dividerHeight = design.dp(1)
        }
        val height = minOf(design.dp(340), (activity.resources.displayMetrics.heightPixels * 0.42f).toInt())
        panel.addView(list, LinearLayout.LayoutParams(-1, height))
        val active = library.selection()
        val ordered = ModelCatalog.packages.sortedWith(
            compareBy<ModelPackage> {
                when {
                    it.id == active.profile.id -> 0
                    library.installed(it) -> 1
                    it.custom -> 2
                    else -> 3
                }
            }.thenBy { it.title })
        var displayed = ordered
        fun normalize(value: String): String = Normalizer.normalize(value.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
        fun describe(profile: ModelPackage): String {
            val installed = library.installed(profile)
            val state = when {
                profile.id == active.profile.id && active.ready -> "Activo"
                profile.id == active.profile.id && installed -> "Seleccionado · Falta VAD"
                profile.id == active.profile.id -> "Seleccionado · Sin descargar"
                installed -> if (library.vad.isFile) "Instalado" else "Descargado · Falta VAD"
                profile.custom -> "Importación manual"
                else -> "Disponible para descargar"
            }
            val size = if (installed) " · " + String.format(Locale.getDefault(), "%.1f MB", profile.files(library.root).acoustic.length() / 1_000_000.0)
                else profile.sizeMb?.let { " · ~" + String.format(Locale.getDefault(), "%.1f MB", it) }.orEmpty()
            return profile.title + "\n" + state + size
        }
        fun filter(value: String) {
            val query = normalize(value.trim())
            displayed = ordered.filter { profile ->
                normalize(profile.title + " " + profile.id + " " + profile.languages.joinToString(" ") + " " + profile.engineId)
                    .contains(query)
            }
            count.text = displayed.size.toString() + if (displayed.size == 1) " paquete" else " paquetes"
            list.adapter = design.catalogAdapter(displayed.map(::describe))
        }
        filter("")
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { filter(s?.toString().orEmpty()) }
            override fun afterTextChanged(s: Editable?) {}
        })
        val dialog = design.dialog().setTitle("Catálogo de modelos")
            .setView(panel).setNegativeButton("Cerrar", null).create()
        list.setOnItemClickListener { _, _, position, _ ->
            val selected = displayed.getOrNull(position) ?: return@setOnItemClickListener
            dialog.dismiss()
            onChoose(selected)
        }
        dialog.show()
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
        panel.requestFocus()
    }
}
