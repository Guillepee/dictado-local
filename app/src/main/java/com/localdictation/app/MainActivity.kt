package com.localdictation.app

import android.Manifest
import android.app.AlertDialog
import android.content.ComponentName
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import android.accessibilityservice.AccessibilityServiceInfo
import android.os.Build
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.*
import java.io.File
import java.io.BufferedInputStream
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.GZIPInputStream

class MainActivity : Activity() {
    private val executor = Executors.newSingleThreadExecutor()
    private val recording = AtomicBoolean(false)
    private var busy = false
    @Volatile private var destroyed = false
    private lateinit var status: TextView
    private lateinit var record: Button
    private lateinit var result: EditText
    private lateinit var livePreview: TextView
    private lateinit var language: EditText
    private lateinit var models: ModelFiles
    private lateinit var modelButton: Button
    private lateinit var vadButton: Button
    private lateinit var downloadAsrButton: Button
    private lateinit var downloadVadButton: Button
    private lateinit var downloadAllButton: Button
    private lateinit var floatingButton: Button
    private val registry = EngineRegistry(listOf(TinyAsrEngine()))
    private val updates by lazy { UpdateController(this) }
    private val prefs by lazy { getSharedPreferences("dictation", MODE_PRIVATE) }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val dir = File(filesDir, "models").apply { mkdirs() }
        models = ModelFiles(File(dir, "asr.tzf"), File(dir, "vad.onnx"))
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = (24 * resources.displayMetrics.density).toInt()
            setPadding(p,p,p,p)
        }
        fun label(s: String) = TextView(this).apply { text = s; textSize = 16f }
        fun button(s: String, cb: () -> Unit) = Button(this).apply { text = s; setOnClickListener { cb() } }
        layout.addView(label("Dictado Local").apply { textSize = 28f })
        layout.addView(label("Motor: TinyASR · Audio procesado en este dispositivo"))
        layout.addView(button("Buscar actualizaciones") { updates.show() })
        floatingButton = button("Activar dictado flotante") { configureFloating() }
        layout.addView(floatingButton)
        layout.addView(label("El botón aparece solo al escribir en otras aplicaciones. Requiere Android 13 o superior."))
        modelButton = button("Importar / reemplazar modelo ASR") { pick(1) }
        vadButton = button("Importar / reemplazar VAD") { pick(2) }
        layout.addView(label("Modelos de reconocimiento"))
        downloadAllButton = button("Descargar modelos necesarios (34 MB)") { downloadModels(listOfNotNull(ModelDownload.ASR.takeUnless { models.acoustic.isFile }, ModelDownload.VAD.takeUnless { models.vad.isFile })) }
        downloadAsrButton = button("Descargar TinyASR") { downloadModels(listOf(ModelDownload.ASR)) }
        downloadVadButton = button("Descargar Silero VAD") { downloadModels(listOf(ModelDownload.VAD)) }
        layout.addView(downloadAllButton); layout.addView(downloadAsrButton); layout.addView(downloadVadButton)
        layout.addView(modelButton); layout.addView(vadButton)
        val cacheButton = Button(this)
        fun refreshCacheLabel() {
            val seconds = ModelCacheSettings.normalize(prefs.getInt(ModelCacheSettings.PREF_KEY, ModelCacheSettings.DEFAULT_SECONDS))
            cacheButton.text = "Caché del modelo: " + ModelCacheSettings.label(seconds)
        }
        refreshCacheLabel()
        cacheButton.setOnClickListener {
            val current = ModelCacheSettings.normalize(prefs.getInt(ModelCacheSettings.PREF_KEY, ModelCacheSettings.DEFAULT_SECONDS))
            AlertDialog.Builder(this)
                .setTitle("Mantener modelo en RAM")
                .setSingleChoiceItems(ModelCacheSettings.options.map { ModelCacheSettings.label(it) }.toTypedArray(),
                    ModelCacheSettings.options.indexOf(current)) { dialog, which ->
                    val seconds = ModelCacheSettings.options[which]
                    prefs.edit().putInt(ModelCacheSettings.PREF_KEY, seconds).apply()
                    TinyAsrModelCache.configure(seconds)
                    refreshCacheLabel()
                    dialog.dismiss()
                }
                .setNegativeButton("Cerrar", null)
                .show()
        }
        layout.addView(cacheButton)
        layout.addView(button("Liberar modelo de RAM") {
            TinyAsrModelCache.invalidate()
            Toast.makeText(this, "El modelo se liberará al terminar el dictado activo, si lo hay.", Toast.LENGTH_SHORT).show()
        })
        language = EditText(this).apply { hint = "Idioma (es, en...)"; setSingleLine(true); setText(prefs.getString("language", "es")) }
        layout.addView(language)
        layout.addView(CheckBox(this).apply {
            text = "Puntuación natural (español): menos puntos por pausas breves"
            isChecked = PunctuationMode.fromPreference(prefs.getString(PunctuationMode.PREF_KEY, null)) == PunctuationMode.NATURAL
            setOnCheckedChangeListener { _, checked ->
                prefs.edit().putString(PunctuationMode.PREF_KEY,
                    (if (checked) PunctuationMode.NATURAL else PunctuationMode.ORIGINAL).name).apply()
            }
        })
        val previewToggle = CheckBox(this).apply {
            text = "Mostrar texto provisional mientras hablo"
            isChecked = prefs.getBoolean(StreamingSettings.PREVIEW, true)
            isEnabled = prefs.getBoolean(StreamingSettings.ENABLED, true)
            setOnCheckedChangeListener { _, checked -> prefs.edit().putBoolean(StreamingSettings.PREVIEW, checked).apply() }
        }
        layout.addView(CheckBox(this).apply {
            text = "Inferencia en streaming"
            isChecked = prefs.getBoolean(StreamingSettings.ENABLED, true)
            setOnCheckedChangeListener { _, checked ->
                prefs.edit().putBoolean(StreamingSettings.ENABLED, checked).apply()
                previewToggle.isEnabled = checked
            }
        })
        layout.addView(previewToggle)
        val dictionary = DictionaryPreferences(prefs)
        layout.addView(CheckBox(this).apply {
            text = "Usar diccionario personalizado"
            isChecked = dictionary.enabled
            setOnCheckedChangeListener { _, checked -> dictionary.enabled = checked }
        })
        layout.addView(button("Editar diccionario") { DictionaryDialog(this, dictionary).show() })
        record = button("Grabar") { if (recording.get()) { recording.set(false); record.isEnabled = false } else start() }
        layout.addView(record)
        status = label(""); layout.addView(status)
        livePreview = label("").apply { visibility = android.view.View.GONE; maxLines = 5; ellipsize = android.text.TextUtils.TruncateAt.END }
        layout.addView(livePreview)
        result = EditText(this).apply { hint = "El texto aparecerá aquí"; minLines = 4; gravity = android.view.Gravity.TOP }
        layout.addView(result)
        layout.addView(button("Copiar texto") {
            (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Dictado", result.text.toString()))
        })
        setContentView(ScrollView(this).apply { addView(layout) })
        settingsState()
    }
    private fun settingsState() {
        if (::floatingButton.isInitialized) updateFloatingState()
        record.isEnabled = !busy && models.acoustic.isFile && models.vad.isFile
        modelButton.isEnabled = !busy; vadButton.isEnabled = !busy; language.isEnabled = !busy
        downloadAllButton.isEnabled = !busy && !(models.acoustic.isFile && models.vad.isFile)
        downloadAllButton.text = if (models.acoustic.isFile && models.vad.isFile) "Modelos necesarios instalados" else "Descargar modelos necesarios (hasta 34 MB)"
        downloadAsrButton.isEnabled = !busy; downloadVadButton.isEnabled = !busy
        downloadAsrButton.text = if (models.acoustic.isFile) "TinyASR instalado · Volver a descargar (32 MB)" else "Descargar TinyASR (32 MB)"
        downloadVadButton.text = if (models.vad.isFile) "Silero VAD instalado · Volver a descargar (2 MB)" else "Descargar Silero VAD (2 MB)"
        status.text = if (models.acoustic.isFile && models.vad.isFile) "Modelos instalados. Listo para dictar sin conexión." else "Descargá los modelos o importalos manualmente."
    }
    private fun updateFloatingState() {
        val manager = getSystemService(ACCESSIBILITY_SERVICE) as AccessibilityManager
        val component = ComponentName(this, DictationAccessibilityService::class.java)
        val enabled = manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK).any {
            val service = it.resolveInfo.serviceInfo
            ComponentName(service.packageName, service.name) == component
        }
        floatingButton.isEnabled = !busy && Build.VERSION.SDK_INT >= 33
        floatingButton.text = if (enabled) "Dictado flotante activado · Ajustes" else "Activar dictado flotante"
    }

    private fun configureFloating() {
        if (Build.VERSION.SDK_INT < 33) return
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 11)
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Dictado en otras aplicaciones")
            .setMessage("Para mostrar el botón cuando escribís, habilitá Dictado Local en Accesibilidad. El servicio detecta el campo enfocado e inserta únicamente el texto que dictás. No registra el contenido de otras aplicaciones, no guarda audio ni lo envía a Internet. Podés desactivarlo en cualquier momento.")
            .setPositiveButton("Abrir Accesibilidad") { _, _ -> startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    override fun onResume() {
        super.onResume()
        if (::floatingButton.isInitialized) updateFloatingState()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 11 && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) configureFloating()
    }

    private fun downloadModels(items: List<ModelDownload>) {
        if (busy || items.isEmpty()) return
        busy = true; settingsState(); status.text = "Preparando descarga..."
        executor.execute {
            val error = runCatching {
                for (item in items) {
                    val target = if (item == ModelDownload.ASR) models.acoustic else models.vad
                    ModelDownloader.install(item, target, { destroyed }) { progress ->
                        runOnUiThread { if (!destroyed) status.text = "${item.title}: $progress" }
                    }
                    TinyAsrModelCache.invalidate()
                }
            }.exceptionOrNull()
            runOnUiThread {
                if (!destroyed) {
                    busy = false; settingsState()
                    if (error != null) status.text = "No se pudo descargar: ${error.message ?: "Comprobá la conexión y reintentá."}"
                }
            }
        }
    }
    private fun pick(which: Int) {
        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply { type = "*/*"; addCategory(Intent.CATEGORY_OPENABLE) }, which)
    }
    @Deprecated("Legacy activity result")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode,resultCode,data)
        if (resultCode != RESULT_OK || requestCode !in 1..2) return
        val uri = data?.data ?: return
        val target = if (requestCode == 1) models.acoustic else models.vad
        busy = true; settingsState(); status.text = "Importando..."
        executor.execute {
            val tmp = File(target.parentFile, target.name + ".tmp")
            val error = runCatching {
                val input = requireNotNull(contentResolver.openInputStream(uri))
                BufferedInputStream(input).use { raw ->
                    raw.mark(2); val gz = raw.read() == 31 && raw.read() == 139; raw.reset()
                    val decoded = if (gz) GZIPInputStream(raw) else raw
                    decoded.use { stream ->
                        tmp.outputStream().use { out ->
                            val buf = ByteArray(65536); var total = 0L
                            while (true) {
                                val n = stream.read(buf); if (n < 0) break
                                total += n; require(total <= 256L * 1024 * 1024) { "Archivo demasiado grande" }
                                out.write(buf, 0, n)
                            }
                            require(total > 0) { "Archivo vacío" }
                        }
                    }
                }
                check(tmp.renameTo(target)) { "No se pudo instalar el archivo" }
                TinyAsrModelCache.invalidate()
            }.exceptionOrNull()
            tmp.delete()
            runOnUiThread { if (!destroyed) { busy = false; settingsState(); error?.let { status.text = "Error: ${it.message}" } } }
        }
    }
    private fun start() {
        if (busy) return
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 10); return
        }
        val lang = language.text.toString().trim().ifBlank { "es" }
        prefs.edit().putString("language",lang).apply()
        val punctuation = PunctuationMode.fromPreference(prefs.getString(PunctuationMode.PREF_KEY, null))
        val dictionary = DictionaryPreferences(prefs).snapshot()
        val streaming = prefs.getBoolean(StreamingSettings.ENABLED, true)
        val preview = streaming && prefs.getBoolean(StreamingSettings.PREVIEW, true)
        livePreview.text = ""; livePreview.visibility = android.view.View.GONE
        busy = true; recording.set(true); settingsState(); record.isEnabled = true
        record.text = "Terminar"; status.text = "Escuchando... (máximo 60 s)"
        executor.execute {
            val outcome = runCatching {
                runDictation(registry.get("tinyasr"), lang, models, punctuation, dictionary, streaming,
                    { recording.get() }, { destroyed },
                    {
                        recording.set(false)
                        runOnUiThread { if (!destroyed) { record.isEnabled = false; status.text = "Finalizando dictado..." } }
                    },
                    { text -> if (preview) runOnUiThread {
                        if (!destroyed && busy) {
                            livePreview.text = "Vista previa: " + text.takeLast(280)
                            livePreview.visibility = if (text.isBlank()) android.view.View.GONE else android.view.View.VISIBLE
                        }
                    } })
            }
            runOnUiThread {
                if (!destroyed) {
                    recording.set(false); busy = false; record.text = "Grabar"; settingsState()
                    livePreview.text = ""; livePreview.visibility = android.view.View.GONE
                    outcome.onSuccess { result.setText(it.text); status.text = if (it.text.isBlank()) "No se detectó voz." else "Transcripción terminada · cierre " + it.finalizationMs + " ms" + when (it.modelReused) { true -> " · modelo reutilizado"; false -> " · modelo cargado"; null -> "" } }
                        .onFailure { status.text = "Error: ${it.message ?: it.javaClass.simpleName}" }
                }
            }
        }
    }
    override fun onPause() { recording.set(false); super.onPause() }
    override fun onDestroy() { updates.close(); destroyed = true; recording.set(false); executor.shutdown(); super.onDestroy() }
}
