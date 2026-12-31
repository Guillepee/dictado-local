package com.localdictation.app

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.InputMethod
import android.app.KeyguardManager
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Toast
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * User-initiated only: observe focus/IME metadata, never read or store existing text.
 * Android 13's accessibility input connection inserts at the current selection.
 */
class DictationAccessibilityService : AccessibilityService() {
    private val main = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()
    private val recording = AtomicBoolean(false)
    private val registry = EngineRegistry(listOf(TinyAsrEngine()))
    private lateinit var wm: WindowManager
    private var overlay: LinearLayout? = null
    private var primary: Button? = null
    private var cancel: Button? = null
    private var params: WindowManager.LayoutParams? = null
    private var generation = 0L
    private var session: Session? = null
    private var phase = Phase.IDLE
    private var connected = false
    private val refresh = Runnable { refreshOverlay() }
    private enum class Phase { IDLE, RECORDING, PROCESSING }
    private class Session(val generation: Long, val packageName: String) {
        val cancelled = AtomicBoolean(false)
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        if (Build.VERSION.SDK_INT < 33) { disableSelf(); return }
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        connected = true
        scheduleRefresh()
    }

    override fun onCreateInputMethod(): InputMethod = object : InputMethod(this) {
        override fun onStartInput(attribute: EditorInfo, restarting: Boolean) {
            // Never carry a dictation from one editor/session to another.
            generation++
            cancelSession()
            scheduleRefresh()
        }
        override fun onFinishInput() {
            generation++
            cancelSession()
            scheduleRefresh()
            // Do not call the base implementation: it clears composing IME text.
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (connected) scheduleRefresh()
    }

    override fun onInterrupt() { cancelSession(); hideOverlay() }
    override fun onDestroy() {
        connected = false
        main.removeCallbacks(refresh)
        cancelSession()
        hideOverlay()
        executor.shutdown()
        super.onDestroy()
    }

    private fun scheduleRefresh() {
        main.removeCallbacks(refresh)
        main.post(refresh)
    }

    private fun models(): ModelFiles {
        val dir = File(filesDir, "models")
        return ModelFiles(File(dir, "asr.tzf"), File(dir, "vad.onnx"))
    }

    private fun eligibleEditor(): EditorInfo? {
        if (!connected || Build.VERSION.SDK_INT < 33) return null
        val keyguard = getSystemService(KEYGUARD_SERVICE) as KeyguardManager
        if (keyguard.isKeyguardLocked) return null
        val method = inputMethod ?: return null
        if (!method.currentInputStarted || method.currentInputConnection == null) return null
        val info = method.currentInputEditorInfo ?: return null
        val pkg = info.packageName ?: return null
        if (pkg == packageName || pkg == "com.android.systemui" || pkg == "com.android.settings") return null
        val klass = info.inputType and InputType.TYPE_MASK_CLASS
        val variation = info.inputType and InputType.TYPE_MASK_VARIATION
        if (klass != InputType.TYPE_CLASS_TEXT) return null
        if (variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
            variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
            variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD ||
            info.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0) return null
        // Only metadata, not node.text. Some custom editors expose no node.
        val node = findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        if (node != null && (node.isPassword || (node.packageName != null && node.packageName.toString() != pkg))) return null
        return info
    }

    private fun keyboardBounds(): Rect? {
        val keyboard = windows.firstOrNull { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD } ?: return null
        val rect = Rect()
        keyboard.getBoundsInScreen(rect)
        return rect.takeIf { it.height() > dp(60) && it.width() > 0 }
    }

    private fun refreshOverlay() {
        if (!connected) return
        val editor = eligibleEditor()
        val keyboard = keyboardBounds()
        if (editor == null || keyboard == null) {
            cancelSession()
            hideOverlay()
            return
        }
        val files = models()
        if (!files.acoustic.isFile || !files.vad.isFile) { cancelSession(); hideOverlay(); return }
        session?.let {
            if (it.generation != generation || it.packageName != editor.packageName) cancelSession()
        }
        showOverlay(keyboard)
    }

    private fun dp(n: Int) = (n * resources.displayMetrics.density + 0.5f).toInt()

    private fun showOverlay(keyboard: Rect) {
        val y = (keyboard.top - dp(58)).coerceAtLeast(0)
        if (overlay == null) {
            val panel = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(4), dp(4), dp(4), dp(4))
                background = GradientDrawable().apply {
                    setColor(Color.rgb(22, 75, 60)); cornerRadius = dp(28).toFloat()
                }
                elevation = dp(6).toFloat()
            }
            fun button(label: String, onClick: () -> Unit) = Button(this).apply {
                text = label
                isAllCaps = false
                minWidth = dp(48)
                minimumWidth = dp(48)
                minHeight = dp(44)
                minimumHeight = dp(44)
                setPadding(dp(10), 0, dp(10), 0)
                setTextColor(Color.WHITE)
                setBackgroundColor(Color.TRANSPARENT)
                isFocusable = false
                setOnClickListener { onClick() }
            }
            primary = button("🎙 Dictar") { handlePrimary() }
            cancel = button("Cancelar") { cancelSession(); renderPhase() }
            panel.addView(primary); panel.addView(cancel)
            val p = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply { gravity = Gravity.TOP or Gravity.END; x = dp(12); this.y = y }
            try {
                wm.addView(panel, p)
                overlay = panel; params = p
            } catch (_: RuntimeException) {
                primary = null; cancel = null; return
            }
        }
        if (params?.y != y) {
            params?.let { it.y = y; overlay?.let { view -> runCatching { wm.updateViewLayout(view, it) } } }
        }
        renderPhase()
    }

    private fun renderPhase() {
        val active = session?.cancelled?.get() == false
        primary?.text = when (phase) {
            Phase.IDLE -> "🎙 Dictar"
            Phase.RECORDING -> if (active) "■ Terminar" else "Deteniendo…"
            Phase.PROCESSING -> if (active) "Procesando…" else "Cancelando…"
        }
        primary?.isEnabled = phase == Phase.IDLE || (phase == Phase.RECORDING && active)
        cancel?.visibility = if (phase != Phase.IDLE && active) View.VISIBLE else View.GONE
    }

    private fun hideOverlay() {
        overlay?.let { runCatching { wm.removeViewImmediate(it) } }
        overlay = null; primary = null; cancel = null; params = null
    }

    private fun cancelSession() {
        session?.cancelled?.set(true)
        recording.set(false)
        renderPhase()
    }

    private fun handlePrimary() {
        if (phase == Phase.RECORDING) {
            recording.set(false)
            phase = Phase.PROCESSING
            renderPhase()
            return
        }
        if (phase != Phase.IDLE || keyboardBounds() == null) return
        val editor = eligibleEditor() ?: return
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            toast("Abrí Dictado Local y concedé permiso de micrófono.")
            return
        }
        val files = models()
        if (!files.acoustic.isFile || !files.vad.isFile) return
        val lang = getSharedPreferences("dictation", MODE_PRIVATE).getString("language", "es") ?: "es"
        val current = Session(generation, editor.packageName)
        session = current
        recording.set(true)
        phase = Phase.RECORDING
        renderPhase()
        executor.execute {
            val outcome = runCatching {
                val pcm = capture(current)
                check(!current.cancelled.get()) { "Dictado cancelado" }
                main.post { if (session === current) { phase = Phase.PROCESSING; renderPhase() } }
                registry.get("tinyasr").transcribe(pcm, lang, files)
            }
            main.post {
                if (session !== current) return@post
                session = null; phase = Phase.IDLE; recording.set(false)
                if (connected && !current.cancelled.get()) {
                    outcome.onSuccess { transcript ->
                        val target = eligibleEditor()
                        val stillValid = current.generation == generation && target?.packageName == current.packageName && keyboardBounds() != null
                        if (stillValid && transcript.isNotBlank()) {
                            val connection = inputMethod?.currentInputConnection
                            if (connection != null) runCatching {
                                connection.commitText(transcript, 1, null)
                            }.onFailure { toast("No se pudo insertar el dictado") }
                        } else if (stillValid) toast("No se detectó voz")
                    }.onFailure { toast(it.message ?: "Falló el dictado") }
                }
                scheduleRefresh()
            }
        }
    }

    private fun capture(current: Session): FloatArray {
        val min = AudioRecord.getMinBufferSize(16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        check(min > 0) { "Micrófono no compatible" }
        val audio = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, 16000, AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT, maxOf(min, 4096))
        val pcm = FloatArray(16000 * 60)
        var total = 0
        try {
            check(audio.state == AudioRecord.STATE_INITIALIZED) { "Micrófono no disponible" }
            if (!recording.get() || current.cancelled.get()) return FloatArray(0)
            audio.startRecording()
            check(audio.recordingState == AudioRecord.RECORDSTATE_RECORDING) { "Android no permitió grabar" }
            val buffer = ShortArray(1024)
            while (recording.get() && !current.cancelled.get() && total < pcm.size) {
                val n = audio.read(buffer, 0, minOf(buffer.size, pcm.size - total))
                check(n >= 0) { "Error del micrófono: $n" }
                if (audio.activeRecordingConfiguration?.isClientSilenced == true) throw IllegalStateException("Android silenció el micrófono")
                for (i in 0 until n) pcm[total++] = buffer[i] / 32768f
            }
        } finally {
            recording.set(false)
            if (audio.recordingState == AudioRecord.RECORDSTATE_RECORDING) audio.stop()
            audio.release()
        }
        return pcm.copyOf(total)
    }

    private fun toast(text: String) { Toast.makeText(this, text, Toast.LENGTH_SHORT).show() }
}
