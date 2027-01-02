package com.localdictation.app

import android.Manifest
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
    private lateinit var modelStatus: TextView
    private lateinit var record: ImageButton
    private lateinit var recordLabel: TextView
    private lateinit var result: EditText
    private lateinit var livePreview: TextView
    private lateinit var language: Button
    private val library by lazy { ModelLibrary(this) }
    private lateinit var modelButton: Button
    private lateinit var vadButton: Button
    private lateinit var catalogButton: Button
    private lateinit var downloadAllButton: Button
    private lateinit var floatingButton: Button
    private lateinit var settingsButton: Button
    private lateinit var modelSummary: TextView
    private lateinit var modelHeader: View
    private var settingsVisible = false
    private var expandedSection: String? = null
    private var returnToDictation: (() -> Unit)? = null
    private var backCallback: android.window.OnBackInvokedCallback? = null
    private val design by lazy { VoiceDesign(this) }
    private val registry = VoiceEngines.createRegistry()
    private val updates by lazy { UpdateController(this) }
    private val prefs by lazy { getSharedPreferences("dictation", MODE_PRIVATE) }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // ModelLibrary creates the private directory and preserves the existing files.
        val blue = design.blue
        val ink = design.ink
        val surface = design.surface
        fun dp(value: Int) = design.dp(value)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(24), dp(24), dp(24))
            setBackgroundColor(design.canvas)
            isFocusableInTouchMode = true
        }
        fun label(s: String) = design.text(s)
        fun button(s: String, primary: Boolean = false, cb: () -> Unit) =
            design.button(s, if (primary) VoiceDesign.Action.PRIMARY else VoiceDesign.Action.SECONDARY, cb)
        fun detail(s: String) = design.text(s, VoiceDesign.TextRole.DETAIL).apply {
            setPadding(0, 0, 0, dp(VoiceDesign.Space.S))
        }
        // Both screens use the same views and preferences; no activity restart on navigation.
        val settingsPage = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundColor(design.canvas)
            isFocusableInTouchMode = true
        }
        val settings = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(24))
        }
        val settingsScroll = ScrollView(this).apply {
            isFillViewport = true; addView(settings)
            clipToPadding = false; isVerticalScrollBarEnabled = false
        }
        val sections = linkedMapOf<String, VoiceDesign.SectionViews>()

        fun selectSection(key: String?, scrollTo: Boolean = false) {
            expandedSection = key
            sections.forEach { (id, section) ->
                val open = id == key
                section.body.visibility = if (open) View.VISIBLE else View.GONE
                section.arrow.rotation = if (open) 180f else 0f
                section.header.contentDescription = section.title + ". " + section.description.text +
                    if (open) ". Expandido. Tocá para contraer." else ". Contraído. Tocá para expandir."
                if (Build.VERSION.SDK_INT >= 30) {
                    section.header.stateDescription = if (open) "Expandido" else "Contraído"
                }
            }
            if (scrollTo && key != null) {
                val target = sections[key]?.outer
                settingsScroll.post {
                    if (expandedSection == key && target != null) settingsScroll.smoothScrollTo(0, target.top)
                }
            }
        }

        fun card(key: String, title: String, description: String, icon: Int): LinearLayout {
            val section = design.section(title, description, icon)
            settings.addView(section.outer, LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = dp(VoiceDesign.Space.M)
            })
            sections[key] = section
            section.header.setOnClickListener { selectSection(if (expandedSection == key) null else key, scrollTo = true) }
            return section.body
        }
        fun action(parent: LinearLayout, control: View) = design.addAction(parent, control)
        fun toggle(title: String, description: String, control: Switch) =
            design.toggle(title, description, control)
        fun centered(view: View, width: Int, height: Int, top: Int = 0, bottom: Int = 0) {
            layout.addView(view, LinearLayout.LayoutParams(width, height).apply {
                gravity = Gravity.CENTER_HORIZONTAL; topMargin = dp(top); bottomMargin = dp(bottom)
            })
        }
        centered(ImageView(this).apply {
            setImageResource(R.drawable.voice_mark_header); setColorFilter(blue)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, dp(52), dp(52))
        centered(design.text("Voice", VoiceDesign.TextRole.DISPLAY).apply {
            gravity = Gravity.CENTER
            letterSpacing = -0.04f
        }, -1, -2, 0, 12)
        status = design.text("", VoiceDesign.TextRole.DETAIL, ink).apply {
            gravity = Gravity.CENTER
            background = design.rounded(surface, VoiceDesign.Radius.DIALOG)
            setPadding(dp(16), dp(10), dp(16), dp(10))
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        centered(status, -1, -2, 0, 24)
        record = ImageButton(this).apply {
            background = design.recordBackground(false)
            setPadding(dp(22), dp(22), dp(22), dp(22))
            scaleType = ImageView.ScaleType.FIT_CENTER
            setOnClickListener { if (recording.get()) { recording.set(false); isEnabled = false } else start() }
        }
        centered(record, dp(144), dp(144))
        recordLabel = design.text("", VoiceDesign.TextRole.TITLE).apply {
            gravity = Gravity.CENTER
        }
        centered(recordLabel, -1, -2, 12, 20)
        renderRecord(false)
        fun quickAction(button: Button, icon: Int) =
            design.styleButton(button, VoiceDesign.Action.SECONDARY, icon)
        val quick = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        floatingButton = button("Activar flotante") { configureFloating() }
        quickAction(floatingButton, R.drawable.voice_floating_window)
        quick.addView(floatingButton, LinearLayout.LayoutParams(0, -1, 1f).apply { marginEnd = dp(6) })
        val homeScroll = ScrollView(this).apply {
            addView(layout); isFillViewport = true
        }
        fun showSettings(section: String? = null) {
            if (settingsVisible) return
            settingsVisible = true
            // Leave editing focus on the main screen before switching pages.
            (getSystemService(INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager)
                .hideSoftInputFromWindow(layout.windowToken, 0)
            homeScroll.visibility = View.GONE
            settingsPage.visibility = View.VISIBLE
            selectSection(section)
            settingsScroll.scrollTo(0, 0)
            settingsPage.requestFocus()
            if (Build.VERSION.SDK_INT >= 33) {
                val callback = android.window.OnBackInvokedCallback { returnToDictation?.invoke() }
                backCallback = callback
                onBackInvokedDispatcher.registerOnBackInvokedCallback(
                    android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, callback)
            }
        }
        returnToDictation = {
            if (settingsVisible) {
                val keyboard = getSystemService(INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
                keyboard.hideSoftInputFromWindow(settingsPage.windowToken, 0)
                if (Build.VERSION.SDK_INT >= 33) {
                    backCallback?.let { onBackInvokedDispatcher.unregisterOnBackInvokedCallback(it) }
                    backCallback = null
                }
                settingsVisible = false
                settingsPage.visibility = View.GONE
                homeScroll.visibility = View.VISIBLE
                expandedSection = null
                layout.requestFocus()
            }
        }
        settingsButton = button("Ajustes") { showSettings() }
        quickAction(settingsButton, R.drawable.voice_settings_gear)
        quick.addView(settingsButton, LinearLayout.LayoutParams(0, -1, 1f).apply { marginStart = dp(6) })
        layout.addView(quick, LinearLayout.LayoutParams(-1, -2))
        livePreview = label("").apply {
            visibility = View.GONE; maxLines = 5; ellipsize = android.text.TextUtils.TruncateAt.END
            setTextColor(blue); setPadding(0, dp(16), 0, dp(8))
        }
        layout.addView(livePreview)
        result = design.field("El texto aparecerá aquí", multiline = true).apply {
            minLines = 4; gravity = Gravity.TOP
        }
        centered(result, -1, -2, 16, 8)
        layout.addView(button("Copiar texto", primary = true) {
            (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Dictado", result.text.toString()))
        })
        val settingsHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(8), dp(20), dp(8))
        }
        settingsHeader.addView(ImageButton(this).apply {
            setImageResource(R.drawable.voice_back); setColorFilter(blue)
            contentDescription = "Volver al dictado"
            scaleType = ImageView.ScaleType.CENTER
            background = design.ripple(design.canvas, VoiceDesign.Radius.DIALOG)
            setOnClickListener { returnToDictation?.invoke() }
        }, LinearLayout.LayoutParams(dp(48), dp(48)).apply { marginEnd = dp(8) })
        settingsHeader.addView(design.text("Ajustes", VoiceDesign.TextRole.SCREEN),
            LinearLayout.LayoutParams(0, -2, 1f))
        settingsPage.addView(settingsHeader, LinearLayout.LayoutParams(-1, -2))
        settingsPage.addView(design.divider(),
            LinearLayout.LayoutParams(-1, dp(1)))
        settingsPage.addView(settingsScroll, LinearLayout.LayoutParams(-1, 0, 1f))

        val dictationCard = card("dictation", "Dictado", "Idioma, puntuación y streaming", R.drawable.voice_settings_mic)
        dictationCard.addView(design.text("Idioma", VoiceDesign.TextRole.HEADING))
        language = button("Seleccionar idioma") { chooseLanguage() }
        action(dictationCard, language)
        val punctuationOptions = listOf(PunctuationMode.ORIGINAL, PunctuationMode.NATURAL, PunctuationMode.FLUID)
        val punctuationButton = button("") {}
        fun updatePunctuationLabel() {
            val mode = PunctuationMode.fromPreference(prefs.getString(PunctuationMode.PREF_KEY, null))
            punctuationButton.text = "Puntuación: " + mode.label
        }
        updatePunctuationLabel()
        punctuationButton.setOnClickListener {
            val current = PunctuationMode.fromPreference(prefs.getString(PunctuationMode.PREF_KEY, null))
            design.dialog().setTitle("Puntuación en español")
                .setSingleChoiceItems(arrayOf("Original · sin ajustes", "Natural · pausas hasta 0,75 s",
                    "Fluida · pausas hasta 1,5 s"), punctuationOptions.indexOf(current)) { dialog, index ->
                    prefs.edit().putString(PunctuationMode.PREF_KEY, punctuationOptions[index].name).apply()
                    updatePunctuationLabel()
                    dialog.dismiss()
                }
                .setNegativeButton("Cerrar", null).show()
        }
        action(dictationCard, punctuationButton)
        dictationCard.addView(detail("Fluida evita más puntos al hacer pausas para pensar. Solo se aplica al español."))
        val previewToggle = Switch(this).apply {
            isChecked = prefs.getBoolean(StreamingSettings.PREVIEW, true)
            isEnabled = prefs.getBoolean(StreamingSettings.ENABLED, true)
            setOnCheckedChangeListener { _, checked -> prefs.edit().putBoolean(StreamingSettings.PREVIEW, checked).apply() }
        }
        val streamingToggle = Switch(this).apply {
            isChecked = prefs.getBoolean(StreamingSettings.ENABLED, true)
            setOnCheckedChangeListener { _, checked ->
                prefs.edit().putBoolean(StreamingSettings.ENABLED, checked).apply()
                previewToggle.isEnabled = checked
            }
        }
        dictationCard.addView(toggle("Inferencia en streaming", "Procesa el audio mientras hablás.", streamingToggle))
        dictationCard.addView(toggle("Vista previa", "Muestra el texto provisional durante el dictado.", previewToggle))
        val commandsToggle = Switch(this).apply {
            isChecked = prefs.getBoolean(VoiceCommands.PREF_KEY, false)
            setOnCheckedChangeListener { _, checked -> prefs.edit().putBoolean(VoiceCommands.PREF_KEY, checked).apply() }
        }
        dictationCard.addView(toggle("Comandos de voz (español)", "Decí nueva línea, nuevo párrafo o comando coma/punto.", commandsToggle))
        action(dictationCard, button("Ver comandos de voz") {
            design.dialog().setTitle("Comandos de voz")
                .setView(design.commandGuide(VoiceCommands.HELP)).setPositiveButton("Cerrar", null).show()
        })
        dictationCard.addView(detail("Duración máxima: 5 minutos en streaming; 60 segundos en modo clásico."))
        val dictionary = DictionaryPreferences(prefs)
        val dictionaryCard = card("dictionary", "Diccionario", "Palabras y reemplazos personalizados", R.drawable.voice_settings_book)
        val dictionaryToggle = Switch(this).apply {
            isChecked = dictionary.enabled
            setOnCheckedChangeListener { _, checked -> dictionary.enabled = checked }
        }
        dictionaryCard.addView(toggle("Diccionario personalizado", "Aplica tus reemplazos al texto reconocido.", dictionaryToggle))
        action(dictionaryCard, button("Editar diccionario") { DictionaryDialog(this, dictionary).show() })
        val modelsCard = card("models", "Modelos de reconocimiento", "TinyASR + Silero VAD", R.drawable.voice_settings_layers)
        val modelSection = requireNotNull(sections["models"])
        modelSummary = modelSection.description
        modelHeader = modelSection.header
        modelStatus = design.text("", VoiceDesign.TextRole.HEADING, blue).apply { setPadding(0, 0, 0, dp(8)) }
        modelsCard.addView(modelStatus)
        catalogButton = button("Catálogo de modelos", primary = true) { showCatalog() }
        downloadAllButton = button("Instalar modelo seleccionado") {
            val profile = library.selection().profile
            if (profile.custom && !library.installed(profile)) pick(1)
            else downloadProfile(profile, replace = false, activate = true)
        }
        modelButton = button("Importar modelo personalizado") { pick(1) }
        vadButton = button("Administrar Silero VAD") { showVadOptions() }
        action(modelsCard, downloadAllButton)
        action(modelsCard, catalogButton)
        action(modelsCard, modelButton)
        action(modelsCard, vadButton)
        val memoryCard = card("performance", "Rendimiento", "Caché y uso de memoria RAM", R.drawable.voice_settings_speed)
        memoryCard.addView(detail("Mantener el modelo en RAM acelera el inicio del siguiente dictado."))
        val cacheButton = button("") {}
        fun refreshCacheLabel() {
            val seconds = ModelCacheSettings.normalize(prefs.getInt(ModelCacheSettings.PREF_KEY, ModelCacheSettings.DEFAULT_SECONDS))
            cacheButton.text = "Caché del modelo: " + ModelCacheSettings.label(seconds)
        }
        refreshCacheLabel()
        cacheButton.setOnClickListener {
            val current = ModelCacheSettings.normalize(prefs.getInt(ModelCacheSettings.PREF_KEY, ModelCacheSettings.DEFAULT_SECONDS))
            design.dialog()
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
        action(memoryCard, cacheButton)
        action(memoryCard, button("Liberar modelo de RAM") {
            TinyAsrModelCache.invalidate()
            Toast.makeText(this, "El modelo se liberará al terminar el dictado activo, si lo hay.", Toast.LENGTH_SHORT).show()
        })
        val appVersion = packageManager.getPackageInfo(packageName, 0).versionName
        val appCard = card("application", "Aplicación", "Voice · Versión " + appVersion, R.drawable.voice_settings_gear)
        appCard.addView(detail("El botón flotante aparece al escribir en otras aplicaciones (Android 13 o superior)."))
        action(appCard, button("Configurar dictado flotante") { configureFloating() }.apply { isEnabled = Build.VERSION.SDK_INT >= 33 })
        // Keep updates visible: checking them should never require opening a category.
        action(settings, button("Buscar actualizaciones", primary = true) { updates.show() })
        selectSection(null)

        val root = FrameLayout(this).apply {
            setBackgroundColor(design.canvas)
            addView(homeScroll, FrameLayout.LayoutParams(-1, -1))
            addView(settingsPage, FrameLayout.LayoutParams(-1, -1))
            if (Build.VERSION.SDK_INT >= 35) setOnApplyWindowInsetsListener { view, insets ->
                val types = android.view.WindowInsets.Type.systemBars() or
                    android.view.WindowInsets.Type.displayCutout() or android.view.WindowInsets.Type.ime()
                val safe = insets.getInsets(types)
                view.setPadding(safe.left, safe.top, safe.right, safe.bottom)
                insets
            }
        }
        settingsPage.visibility = View.GONE
        setContentView(root)
        layout.requestFocus()
        if (savedInstanceState?.getBoolean("settings_visible") == true) {
            showSettings(savedInstanceState.getString("settings_section"))
        } else if (savedInstanceState == null && !library.selection().ready) {
            showSettings("models")
        }
        settingsState()
    }
    private fun renderRecord(active: Boolean) {
        val padding = ((if (active) 36 else 22) * resources.displayMetrics.density + 0.5f).toInt()
        record.background = design.recordBackground(active)
        record.setPadding(padding, padding, padding, padding)
        record.setImageResource(if (active) R.drawable.voice_stop else R.drawable.voice_mark)
        record.setColorFilter(design.canvas)
        record.contentDescription = if (active) "Terminar dictado" else "Empezar a dictar"
        recordLabel.text = record.contentDescription
    }

    private fun settingsState() {
        if (::floatingButton.isInitialized) updateFloatingState()
        val selected = library.selection()
        val profile = selected.profile
        val installed = selected.ready
        record.isEnabled = !busy && installed
        settingsButton.isEnabled = !busy
        catalogButton.isEnabled = !busy
        modelButton.isEnabled = !busy; vadButton.isEnabled = !busy; language.isEnabled = !busy
        language.text = ModelCatalog.languageName(selected.language) + " (" + selected.language + ")"
        downloadAllButton.isEnabled = !busy && !installed
        downloadAllButton.visibility = if (installed) View.GONE else View.VISIBLE
        downloadAllButton.text = if (profile.custom && !library.installed(profile)) "Importar modelo personalizado" else "Instalar archivos necesarios"
        modelStatus.text = if (installed) "Activo: " + profile.title + " · " + profile.engineId
            else "Seleccionado: " + profile.title + " · Faltan archivos"
        modelSummary.text = if (installed) "Activo · " + ModelCatalog.languageName(selected.language)
            else "Faltan archivos por instalar"
        val modelState = if (expandedSection == "models") "Expandido. Tocá para contraer." else "Contraído. Tocá para expandir."
        modelHeader.contentDescription = "Modelos de reconocimiento. " + modelSummary.text + ". " + modelState
        status.text = if (installed) "Listo para dictar · Sin conexión" else "Instalá los modelos desde Ajustes."
    }

    private fun showCatalog() {
        if (!busy) ModelCatalogDialog(this, library) { showModelOptions(it) }.show()
    }

    private fun showModelOptions(profile: ModelPackage) {
        if (busy) return
        val installed = library.installed(profile)
        val active = library.selection().profile.id == profile.id
        val choices = mutableListOf<Pair<String, () -> Unit>>()
        fun option(label: String, action: () -> Unit) { choices.add(label to action) }
        if (installed && !active && library.vad.isFile) option("Activar este modelo") { activateProfile(profile) }
        if (installed && !library.vad.isFile) option("Descargar VAD y activar") {
            downloadProfile(profile, replace = false, activate = true)
        }
        if (active && library.selection().ready) option("Elegir idioma") { chooseLanguage() }
        if (profile.custom) option(if (installed) "Reemplazar archivo personalizado" else "Importar archivo .tzf") { pick(1) }
        else option(if (installed) "Volver a descargar" else "Descargar y activar (~" + profile.sizeMb + " MB)") {
            downloadProfile(profile, replace = installed, activate = !installed || active)
        }
        if (installed && !active) option("Eliminar descarga") {
            design.dialog().setTitle("¿Eliminar este paquete?")
                .setMessage(profile.title + "\nNo se elimina Silero VAD ni el modelo activo.")
                .setDestructiveButton("Eliminar") { _, _ ->
                    runCatching { library.remove(profile) }
                        .onSuccess { settingsState(); showCatalog() }
                        .onFailure { Toast.makeText(this, it.message ?: "No se pudo eliminar", Toast.LENGTH_LONG).show() }
                }
                .setNegativeButton("Cancelar", null).show()
        }
        val title = profile.title + if (active) " · Seleccionado" else ""
        design.dialog().setTitle(title)
            .setItems(choices.map { it.first }.toTypedArray()) { _, which -> choices[which].second() }
            .setNegativeButton("Volver al catálogo") { _, _ -> showCatalog() }.show()
    }

    private fun activateProfile(profile: ModelPackage) {
        if (busy) return
        val token = ModelAccess.gate.write()
        if (token == null) {
            Toast.makeText(this, "Esperá a que termine el dictado actual.", Toast.LENGTH_SHORT).show()
            return
        }
        busy = true; settingsState(); modelStatus.text = "Verificando compatibilidad..."
        executor.execute {
            val error = runCatching {
                token.use {
                    validateAndActivate(profile)
                }
            }.exceptionOrNull()
            runOnUiThread {
                if (!destroyed) {
                    busy = false; settingsState()
                    if (error != null) modelStatus.text = "No se pudo activar: " + (error.message ?: "Modelo incompatible")
                    else Toast.makeText(this, "Modelo activo: " + profile.title, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun validateAndActivate(profile: ModelPackage) {
        // Abort before changing preferences if the bundled runtime cannot load this package.
        val files = profile.files(library.root)
        require(files.acoustic.isFile && files.vad.isFile) { "Faltan archivos del modelo." }
        check(profile.engineId == "tinyasr") { "Motor no disponible." }
        TinyAsrModelCache.acquire(files).use { /* Check the model can load; cache owns the pointer. */ }
        library.select(profile)
    }

    private fun chooseLanguage() {
        if (busy) return
        val selected = library.selection()
        if (selected.profile.custom) {
            val input = design.field("Código del idioma (es, en...)").apply { setText(selected.language) }
            val panel = design.panel().apply { addView(input) }
            val dialog = design.dialog().setTitle("Idioma del modelo personalizado")
                .setView(panel).setNegativeButton("Cancelar", null).setPositiveButton("Guardar", null).create()
            dialog.show()
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val value = input.text.toString().trim().lowercase(java.util.Locale.ROOT)
                if (!ModelCatalog.validLanguage(value)) input.error = "Ingresá un código válido."
                else {
                    library.setLanguage(value); settingsState(); dialog.dismiss()
                }
            }
            return
        }
        val codes = selected.profile.languages
        val labels = codes.map { ModelCatalog.languageName(it) + " (" + it + ")" }.toTypedArray()
        design.dialog().setTitle("Idioma del dictado")
            .setSingleChoiceItems(labels, codes.indexOf(selected.language)) { dialog, index ->
                library.setLanguage(codes[index]); settingsState(); dialog.dismiss()
            }.setNegativeButton("Cerrar", null).show()
    }

    private fun showVadOptions() {
        if (busy) return
        design.dialog().setTitle("Silero VAD · Compartido")
            .setItems(arrayOf(if (library.vad.isFile) "Volver a descargar (2 MB)" else "Descargar (2 MB)", "Importar archivo ONNX")) { _, index ->
                if (index == 0) installDownloads(listOf(ModelDownload.VAD to library.vad), null) else pick(2)
            }.setNegativeButton("Cerrar", null).show()
    }

    private fun downloadProfile(profile: ModelPackage, replace: Boolean, activate: Boolean) {
        val items = mutableListOf<Pair<ModelDownload, File>>()
        val files = profile.files(library.root)
        if (!files.acoustic.isFile || replace) {
            val download = profile.download
            if (download == null) { pick(1); return }
            items.add(download to files.acoustic)
        }
        if (!library.vad.isFile) items.add(ModelDownload.VAD to library.vad)
        if (items.isEmpty()) {
            if (activate) activateProfile(profile)
            return
        }
        installDownloads(items, profile.takeIf { activate })
    }

    private fun updateFloatingState() {
        val manager = getSystemService(ACCESSIBILITY_SERVICE) as AccessibilityManager
        val component = ComponentName(this, DictationAccessibilityService::class.java)
        val enabled = manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK).any {
            val service = it.resolveInfo.serviceInfo
            ComponentName(service.packageName, service.name) == component
        }
        floatingButton.isEnabled = !busy && Build.VERSION.SDK_INT >= 33
        floatingButton.isActivated = enabled
        floatingButton.text = if (enabled) "Flotante activo" else "Activar flotante"
    }

    private fun configureFloating() {
        if (Build.VERSION.SDK_INT < 33) return
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 11)
            return
        }
        design.dialog()
            .setTitle("Dictado en otras aplicaciones")
            .setMessage("Para mostrar el botón cuando escribís, habilitá Voice en Accesibilidad. El servicio detecta el campo enfocado e inserta únicamente el texto que dictás. No registra el contenido de otras aplicaciones, no guarda audio ni lo envía a Internet. Podés desactivarlo en cualquier momento.")
            .setPositiveButton("Abrir Accesibilidad") { _, _ -> startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    override fun onResume() {
        super.onResume()
        updates.onResume()
        if (::floatingButton.isInitialized) updateFloatingState()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 11 && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) configureFloating()
    }

    private fun installDownloads(items: List<Pair<ModelDownload, File>>, activate: ModelPackage?) {
        if (busy || items.isEmpty()) return
        val token = ModelAccess.gate.write()
        if (token == null) {
            Toast.makeText(this, "Esperá a que termine el dictado actual.", Toast.LENGTH_SHORT).show()
            return
        }
        busy = true; settingsState(); status.text = "Preparando descarga..."; modelStatus.text = status.text
        executor.execute {
            val error = runCatching {
                token.use {
                    for ((item, target) in items) {
                        ModelDownloader.install(item, target, { destroyed }) { progress ->
                            runOnUiThread { if (!destroyed) { status.text = "${item.title}: $progress"; modelStatus.text = status.text } }
                        }
                        TinyAsrModelCache.invalidate()
                    }
                    if (activate != null) validateAndActivate(activate)
                }
            }.exceptionOrNull()
            runOnUiThread {
                if (!destroyed) {
                    busy = false; settingsState()
                    if (error != null) { status.text = "No se pudo descargar: ${error.message ?: "Comprobá la conexión y reintentá."}"; modelStatus.text = status.text }
                    else if (activate != null) Toast.makeText(this, "Modelo instalado y activo", Toast.LENGTH_SHORT).show()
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
        if (updates.onActivityResult(requestCode)) return
        if (resultCode != RESULT_OK || requestCode !in 1..2) return
        val uri = data?.data ?: return
        if (busy) return
        val token = ModelAccess.gate.write()
        if (token == null) {
            Toast.makeText(this, "Esperá a que termine el dictado actual.", Toast.LENGTH_SHORT).show()
            return
        }
        val target = if (requestCode == 1) ModelCatalog.custom.files(library.root).acoustic else library.vad
        busy = true; settingsState(); status.text = "Importando..."; modelStatus.text = status.text
        executor.execute {
            val error = runCatching {
                token.use {
                    val tmp = File.createTempFile("import-", if (requestCode == 1) ".tzf" else ".onnx", library.root)
                    try {
                val input = requireNotNull(contentResolver.openInputStream(uri))
                BufferedInputStream(input).use { raw ->
                    raw.mark(2); val gz = raw.read() == 31 && raw.read() == 139; raw.reset()
                    val decoded = if (gz) GZIPInputStream(raw) else raw
                    decoded.use { stream ->
                        tmp.outputStream().use { out ->
                            val buf = ByteArray(65536); var total = 0L
                            while (true) {
                                val n = stream.read(buf); if (n < 0) break
                                check(!destroyed) { "Importación cancelada" }
                                total += n; require(total <= 256L * 1024 * 1024) { "Archivo demasiado grande" }
                                out.write(buf, 0, n)
                            }
                            require(total > 0) { "Archivo vacío" }
                        }
                    }
                }
                check(!destroyed) { "Importación cancelada" }
                // Validate a user-supplied replacement against the other installed file when possible.
                val other = if (requestCode == 1) library.vad else library.selection().files.acoustic
                if (other.isFile) {
                    TinyAsrModelCache.invalidate()
                    val asr = if (requestCode == 1) tmp else other
                    val vad = if (requestCode == 1) other else tmp
                    val handle = NativeTinyAsr.loadModels(asr.absolutePath, vad.absolutePath)
                    check(handle != 0L) { "Archivo incompatible con TinyASR" }
                    NativeTinyAsr.freeModels(handle)
                }
                java.nio.file.Files.move(tmp.toPath(), target.toPath(),
                    java.nio.file.StandardCopyOption.ATOMIC_MOVE, java.nio.file.StandardCopyOption.REPLACE_EXISTING)
                TinyAsrModelCache.invalidate()
                if (requestCode == 1 && library.vad.isFile) library.select(ModelCatalog.custom)
                    } finally { tmp.delete() }
                }
            }.exceptionOrNull()
            runOnUiThread { if (!destroyed) { busy = false; settingsState(); error?.let { status.text = "Error: ${it.message}"; modelStatus.text = status.text } } }
        }
    }
    private fun start() {
        if (busy) return
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 10); return
        }
        val lease = runCatching { library.beginSession() }.getOrElse {
            status.text = it.message ?: "Modelo no disponible."
            return
        }
        val selected = lease.selection
        val punctuation = PunctuationMode.fromPreference(prefs.getString(PunctuationMode.PREF_KEY, null))
        val dictionary = DictionaryPreferences(prefs).snapshot()
        val engine = registry.get(selected.profile.engineId)
        val streaming = prefs.getBoolean(StreamingSettings.ENABLED, true) && engine is StreamingSpeechEngine
        val voiceCommands = prefs.getBoolean(VoiceCommands.PREF_KEY, false)
        val preview = streaming && prefs.getBoolean(StreamingSettings.PREVIEW, true)
        livePreview.text = ""; livePreview.visibility = android.view.View.GONE
        busy = true; recording.set(true); settingsState(); record.isEnabled = true
        renderRecord(true); record.keepScreenOn = true
        status.text = (if (streaming) "Escuchando... (máximo 5 min)" else "Escuchando... (máximo 60 s)") +
            if (voiceCommands && VoiceCommands.supportsLanguage(selected.language)) " · comandos activos" else ""
        executor.execute {
            val outcome = runCatching {
                lease.use {
                runDictation(engine, selected.language, selected.files, punctuation, dictionary, streaming, voiceCommands,
                    { recording.get() }, { destroyed },
                    {
                        recording.set(false)
                        runOnUiThread { if (!destroyed) { record.isEnabled = false; record.keepScreenOn = false; status.text = "Finalizando dictado..." } }
                    },
                    { text -> if (preview) runOnUiThread {
                        if (!destroyed && busy) {
                            livePreview.text = "Vista previa: " + text.takeLast(280)
                            livePreview.visibility = if (text.isBlank()) android.view.View.GONE else android.view.View.VISIBLE
                        }
                    } })
                }
            }
            runOnUiThread {
                if (!destroyed) {
                    recording.set(false); busy = false; record.keepScreenOn = false; renderRecord(false); settingsState()
                    livePreview.text = ""; livePreview.visibility = android.view.View.GONE
                    outcome.onSuccess { result.setText(it.text); status.text = if (it.text.isEmpty()) "No se detectó voz." else "Transcripción terminada · cierre " + it.finalizationMs + " ms" + when (it.modelReused) { true -> " · modelo reutilizado"; false -> " · modelo cargado"; null -> "" } }
                        .onFailure { status.text = "Error: ${it.message ?: it.javaClass.simpleName}" }
                }
            }
        }
    }
    override fun onPause() { updates.onPause(); recording.set(false); super.onPause() }
    @Deprecated("Legacy Android back")
    override fun onBackPressed() {
        if (settingsVisible) returnToDictation?.invoke() else super.onBackPressed()
    }
    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("settings_visible", settingsVisible)
        outState.putString("settings_section", expandedSection)
        super.onSaveInstanceState(outState)
    }
    override fun onDestroy() {
        if (Build.VERSION.SDK_INT >= 33) {
            backCallback?.let { onBackInvokedDispatcher.unregisterOnBackInvokedCallback(it) }
            backCallback = null
        }
        returnToDictation = null
        updates.close(); destroyed = true; recording.set(false); executor.shutdown(); super.onDestroy()
    }
}
