package com.localdictation.app

import android.Manifest
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.view.Gravity
import android.view.View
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
    private lateinit var record: ImageButton
    private lateinit var recordLabel: TextView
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
        val blue = getColor(R.color.voice_blue)
        val ink = getColor(R.color.voice_ink)
        val surface = getColor(R.color.voice_surface)
        fun dp(value: Int) = (value * resources.displayMetrics.density + 0.5f).toInt()
        fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
            setColor(color); cornerRadius = dp(radius).toFloat()
        }
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(24), dp(24), dp(24))
            setBackgroundColor(Color.WHITE)
            isFocusableInTouchMode = true
        }
        fun label(s: String) = TextView(this).apply { text = s; textSize = 16f; setTextColor(ink) }
        fun button(s: String, cb: () -> Unit) = Button(this).apply {
            text = s; isAllCaps = false; minHeight = dp(48)
            setOnClickListener { cb() }
        }
        fun sectionTitle(s: String) = label(s).apply {
            textSize = 18f; setTypeface(typeface, Typeface.BOLD)
            setPadding(0, dp(20), 0, dp(8))
        }
        fun centered(view: View, width: Int, height: Int, top: Int = 0, bottom: Int = 0) {
            layout.addView(view, LinearLayout.LayoutParams(width, height).apply {
                gravity = Gravity.CENTER_HORIZONTAL; topMargin = dp(top); bottomMargin = dp(bottom)
            })
        }
        centered(ImageView(this).apply {
            setImageResource(R.drawable.voice_mark); setColorFilter(blue)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, dp(52), dp(52))
        centered(label("Voice").apply {
            textSize = 46f; gravity = Gravity.CENTER; setTypeface(Typeface.create("sans-serif-black", Typeface.NORMAL))
            letterSpacing = -0.04f
        }, -1, -2, 0, 12)
        status = label("").apply {
            gravity = Gravity.CENTER; textSize = 15f
            background = rounded(surface, 24)
            setPadding(dp(16), dp(10), dp(16), dp(10))
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        centered(status, -1, -2, 0, 24)
        record = ImageButton(this).apply {
            background = StateListDrawable().apply {
                addState(intArrayOf(-android.R.attr.state_enabled), rounded(0xFFB9C6E6.toInt(), 100))
                addState(intArrayOf(android.R.attr.state_pressed), rounded(0xFF1035A6.toInt(), 100))
                addState(intArrayOf(), rounded(blue, 100))
            }
            setPadding(dp(36), dp(36), dp(36), dp(36))
            scaleType = ImageView.ScaleType.FIT_CENTER
            setOnClickListener { if (recording.get()) { recording.set(false); isEnabled = false } else start() }
        }
        centered(record, dp(144), dp(144))
        recordLabel = label("").apply {
            gravity = Gravity.CENTER; textSize = 21f; setTypeface(typeface, Typeface.BOLD)
        }
        centered(recordLabel, -1, -2, 12, 20)
        renderRecord(false)
        fun quickAction(button: Button) {
            button.background = android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x221746D1),
                null, rounded(Color.WHITE, 16))
            button.setTextColor(android.content.res.ColorStateList(
                arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf()),
                intArrayOf(0xFF667180.toInt(), ink)))
            button.elevation = 0f; button.stateListAnimator = null
        }
        val quick = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = rounded(surface, 16)
        }
        floatingButton = button("Dictado flotante") { configureFloating() }
        quickAction(floatingButton)
        quick.addView(floatingButton, LinearLayout.LayoutParams(0, -2, 1f))
        val settings = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val settingsButton = button("Ajustes") {
            val open = settings.visibility != View.VISIBLE
            settings.visibility = if (open) View.VISIBLE else View.GONE
            if (open) settings.post {
                settings.requestRectangleOnScreen(android.graphics.Rect(0, 0, settings.width, dp(220)), false)
            }
        }
        quickAction(settingsButton)
        quick.addView(settingsButton, LinearLayout.LayoutParams(0, -2, 1f))
        layout.addView(quick)
        livePreview = label("").apply {
            visibility = View.GONE; maxLines = 5; ellipsize = android.text.TextUtils.TruncateAt.END
            setTextColor(blue); setPadding(0, dp(16), 0, dp(8))
        }
        layout.addView(livePreview)
        result = EditText(this).apply {
            hint = "El texto aparecerá aquí"; minLines = 4; gravity = Gravity.TOP
            textSize = 17f; setTextColor(ink); setHintTextColor(0xFF667180.toInt())
            background = rounded(surface, 16); setPadding(dp(16), dp(16), dp(16), dp(16))
        }
        centered(result, -1, -2, 16, 8)
        layout.addView(button("Copiar texto") {
            (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Dictado", result.text.toString()))
        })
        layout.addView(settings)
        settings.addView(sectionTitle("Dictado y modelos"))
        settings.addView(label("TinyASR · Procesamiento en este dispositivo"))
        settings.addView(button("Buscar actualizaciones") { updates.show() })
        settings.addView(label("El botón flotante aparece al escribir en otras aplicaciones. Requiere Android 13 o superior."))
        modelButton = button("Importar / reemplazar modelo ASR") { pick(1) }
        vadButton = button("Importar / reemplazar VAD") { pick(2) }
        settings.addView(sectionTitle("Modelos de reconocimiento"))
        downloadAllButton = button("Descargar modelos necesarios (34 MB)") { downloadModels(listOfNotNull(ModelDownload.ASR.takeUnless { models.acoustic.isFile }, ModelDownload.VAD.takeUnless { models.vad.isFile })) }
        downloadAsrButton = button("Descargar TinyASR") { downloadModels(listOf(ModelDownload.ASR)) }
        downloadVadButton = button("Descargar Silero VAD") { downloadModels(listOf(ModelDownload.VAD)) }
        settings.addView(downloadAllButton); settings.addView(downloadAsrButton); settings.addView(downloadVadButton)
        settings.addView(modelButton); settings.addView(vadButton)
        val cacheButton = button("") {}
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
        settings.addView(cacheButton)
        settings.addView(button("Liberar modelo de RAM") {
            TinyAsrModelCache.invalidate()
            Toast.makeText(this, "El modelo se liberará al terminar el dictado activo, si lo hay.", Toast.LENGTH_SHORT).show()
        })
        language = EditText(this).apply { hint = "Idioma (es, en...)"; setSingleLine(true); setText(prefs.getString("language", "es")) }
        settings.addView(language)
        settings.addView(CheckBox(this).apply {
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
        settings.addView(CheckBox(this).apply {
            text = "Inferencia en streaming"
            isChecked = prefs.getBoolean(StreamingSettings.ENABLED, true)
            setOnCheckedChangeListener { _, checked ->
                prefs.edit().putBoolean(StreamingSettings.ENABLED, checked).apply()
                previewToggle.isEnabled = checked
            }
        })
        settings.addView(previewToggle)
        val dictionary = DictionaryPreferences(prefs)
        settings.addView(CheckBox(this).apply {
            text = "Usar diccionario personalizado"
            isChecked = dictionary.enabled
            setOnCheckedChangeListener { _, checked -> dictionary.enabled = checked }
        })
        settings.addView(button("Editar diccionario") { DictionaryDialog(this, dictionary).show() })
        settings.visibility = if (models.acoustic.isFile && models.vad.isFile) View.GONE else View.VISIBLE
        setContentView(ScrollView(this).apply {
            addView(layout); isFillViewport = true
            if (Build.VERSION.SDK_INT >= 35) setOnApplyWindowInsetsListener { view, insets ->
                val types = android.view.WindowInsets.Type.systemBars() or
                    android.view.WindowInsets.Type.displayCutout() or android.view.WindowInsets.Type.ime()
                val safe = insets.getInsets(types)
                view.setPadding(safe.left, safe.top, safe.right, safe.bottom)
                insets
            }
        })
        layout.requestFocus()
        settingsState()
    }
    private fun renderRecord(active: Boolean) {
        record.setImageResource(if (active) R.drawable.voice_stop else R.drawable.voice_mark)
        record.setColorFilter(Color.WHITE)
        record.contentDescription = if (active) "Terminar dictado" else "Empezar a dictar"
        recordLabel.text = record.contentDescription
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
        status.text = if (models.acoustic.isFile && models.vad.isFile) "Listo para dictar · Sin conexión" else "Descargá los modelos o importalos manualmente."
    }
    private fun updateFloatingState() {
        val manager = getSystemService(ACCESSIBILITY_SERVICE) as AccessibilityManager
        val component = ComponentName(this, DictationAccessibilityService::class.java)
        val enabled = manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK).any {
            val service = it.resolveInfo.serviceInfo
            ComponentName(service.packageName, service.name) == component
        }
        floatingButton.isEnabled = !busy && Build.VERSION.SDK_INT >= 33
        floatingButton.text = if (enabled) "Flotante activo" else "Dictado flotante"
    }

    private fun configureFloating() {
        if (Build.VERSION.SDK_INT < 33) return
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 11)
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Dictado en otras aplicaciones")
            .setMessage("Para mostrar el botón cuando escribís, habilitá Voice en Accesibilidad. El servicio detecta el campo enfocado e inserta únicamente el texto que dictás. No registra el contenido de otras aplicaciones, no guarda audio ni lo envía a Internet. Podés desactivarlo en cualquier momento.")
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
        renderRecord(true); status.text = "Escuchando... (máximo 60 s)"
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
                    recording.set(false); busy = false; renderRecord(false); settingsState()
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
