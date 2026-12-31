package com.localdictation.app

import android.app.Activity
import android.app.AlertDialog
import android.text.InputFilter
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Settings only. No recording, networking or access to previous transcriptions. */
class DictionaryDialog(private val activity: Activity, private val store: DictionaryPreferences) {
    fun show() {
        val rules = store.rules()
        val items = if (rules.isEmpty()) arrayOf("Todavía no hay reglas. Tocá Agregar.")
        else rules.map { rule ->
            rule.heard + " → " + rule.replacement + if (rule.enabled) "" else " (desactivada)"
        }.toTypedArray()
        AlertDialog.Builder(activity)
            .setTitle("Diccionario personalizado")
            .setItems(items) { _, index -> if (rules.isEmpty()) edit(rules, null) else edit(rules, index) }
            .setPositiveButton("Agregar") { _, _ -> edit(rules, null) }
            .setNegativeButton("Cerrar", null)
            .show()
            .getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = rules.size < ReplacementDictionary.MAX_RULES
    }

    private fun edit(rules: List<ReplacementRule>, index: Int?) {
        val existing = index?.let { rules[it] }
        val density = activity.resources.displayMetrics.density
        val panel = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            val padding = (20 * density).toInt()
            setPadding(padding, 0, padding, padding)
        }
        fun field(label: String, hint: String, value: String): EditText {
            panel.addView(TextView(activity).apply { text = label })
            return EditText(activity).apply {
                this.hint = hint
                setSingleLine(true)
                inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                filters = arrayOf(InputFilter.LengthFilter(ReplacementDictionary.MAX_LENGTH))
                setText(value)
                panel.addView(this)
            }
        }
        val heard = field("Texto reconocido", "Ej.: git lab", existing?.heard.orEmpty())
        val replacement = field("Reemplazar por", "Ej.: GitLab", existing?.replacement.orEmpty())
        val enabled = CheckBox(activity).apply {
            text = "Regla activa"
            isChecked = existing?.enabled ?: true
            panel.addView(this)
        }
        panel.addView(TextView(activity).apply {
            text = "Se aplica al dictado completo, sin distinguir mayúsculas y sin modificar partes de otras palabras."
        })
        val builder = AlertDialog.Builder(activity)
            .setTitle(if (existing == null) "Nueva regla" else "Editar regla")
            .setView(ScrollView(activity).apply { addView(panel) })
            .setPositiveButton("Guardar", null)
            .setNegativeButton("Cancelar") { _, _ -> show() }
        if (index != null) builder.setNeutralButton("Eliminar") { _, _ ->
            AlertDialog.Builder(activity)
                .setTitle("¿Eliminar esta regla?")
                .setMessage(existing?.heard.orEmpty() + " → " + existing?.replacement.orEmpty())
                .setPositiveButton("Eliminar") { _, _ ->
                    store.save(rules.filterIndexed { i, _ -> i != index }); show()
                }
                .setNegativeButton("Cancelar") { _, _ -> show() }
                .show()
        }
        val dialog = builder.create()
        dialog.setOnCancelListener { show() }
        dialog.show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val rule = ReplacementRule(heard.text.toString().trim(), replacement.text.toString().trim(), enabled.isChecked)
            if (!ReplacementDictionary.valid(rule)) {
                if (rule.heard.isBlank()) heard.error = "Ingresá el texto reconocido."
                else if (rule.replacement.isBlank()) replacement.error = "Ingresá el reemplazo."
                else heard.error = "Usá una sola línea de hasta 120 caracteres."
                return@setOnClickListener
            }
            if (rules.indices.any { it != index && rules[it].heard.equals(rule.heard, ignoreCase = true) }) {
                heard.error = "Ya existe una regla para este texto."
                return@setOnClickListener
            }
            val updated = rules.toMutableList()
            if (index == null) {
                if (updated.size >= ReplacementDictionary.MAX_RULES) return@setOnClickListener
                updated.add(rule)
            } else updated[index] = rule
            store.save(updated)
            dialog.dismiss()
            show()
        }
    }
}
