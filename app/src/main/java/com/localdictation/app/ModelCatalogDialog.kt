package com.localdictation.app

import android.app.Activity
import android.app.AlertDialog
import android.text.Editable
import android.text.TextWatcher
import android.view.WindowManager
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import java.text.Normalizer
import java.util.Locale

/** Searchable, installed-first catalog. All actions are delegated to the existing Activity. */
internal class ModelCatalogDialog(
    private val activity: Activity,
    private val library: ModelLibrary,
    private val onChoose: (ModelPackage) -> Unit
) {
    fun show() {
        val density = activity.resources.displayMetrics.density
        fun dp(value: Int) = (value * density + 0.5f).toInt()
        val panel = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(4), dp(18), dp(8))
            isFocusableInTouchMode = true
        }
        val search = EditText(activity).apply {
            hint = "Buscar por idioma o código"
            setSingleLine(true)
            inputType = android.text.InputType.TYPE_CLASS_TEXT
        }
        panel.addView(search, LinearLayout.LayoutParams(-1, -2))
        val count = TextView(activity).apply {
            setPadding(0, dp(8), 0, dp(8)); textSize = 13f
            setTextColor(activity.getColor(R.color.voice_blue))
        }
        panel.addView(count)
        val list = ListView(activity)
        val height = minOf(dp(340), (activity.resources.displayMetrics.heightPixels * 0.42f).toInt())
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
            list.adapter = ArrayAdapter(activity, android.R.layout.simple_list_item_1, displayed.map(::describe))
        }
        filter("")
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { filter(s?.toString().orEmpty()) }
            override fun afterTextChanged(s: Editable?) {}
        })
        val dialog = AlertDialog.Builder(activity).setTitle("Catálogo de modelos")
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
