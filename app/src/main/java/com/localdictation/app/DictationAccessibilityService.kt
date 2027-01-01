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
import android.graphics.drawable.InsetDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Toast
import android.widget.TextView
import android.text.TextUtils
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
    private val registry = VoiceEngines.createRegistry()
    private val library by lazy { ModelLibrary(this) }
    private lateinit var wm: WindowManager
    private var overlay: LinearLayout? = null
    private var primary: Button? = null
    private var cancel: Button? = null
    private var params: WindowManager.LayoutParams? = null
    private var previewView: TextView? = null
    private var previewParams: WindowManager.LayoutParams? = null
    private val positionPrefs by lazy { getSharedPreferences("floating_position", MODE_PRIVATE) }
    private var positionX: Float? = null
    private var positionY: Float? = null
    private var dragging = false
    private var keyboardTop = 0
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
        if (positionPrefs.contains("x") && positionPrefs.contains("y")) {
            positionX = positionPrefs.getFloat("x", 1f).coerceIn(0f, 1f)
            positionY = positionPrefs.getFloat("y", 0.5f).coerceIn(0f, 1f)
        }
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
        if (!library.selection().ready) { cancelSession(); hideOverlay(); return }
        session?.let {
            if (it.generation != generation || it.packageName != editor.packageName) cancelSession()
        }
        showOverlay(keyboard)
    }

    private fun dp(n: Int) = (n * resources.displayMetrics.density + 0.5f).toInt()

    // A 44dp visible circle inside a 48dp touch target. The same slot can hold an app logo later.
    private fun circle(color: Int, inset: Int = 2) = InsetDrawable(
        GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(color) }, dp(inset)
    )

    private fun screenArea(): Rect {
        val metrics = wm.currentWindowMetrics
        val bounds = metrics.bounds
        val insets = metrics.windowInsets.getInsetsIgnoringVisibility(
            WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
        )
        return Rect(insets.left, insets.top,
            (bounds.width() - insets.right).coerceAtLeast(insets.left + dp(48)),
            (bounds.height() - insets.bottom).coerceAtLeast(insets.top + dp(48)))
    }

    private fun cancelWidth() = if (cancel?.visibility == View.VISIBLE) dp(40) else 0

    private fun positionPanel(p: WindowManager.LayoutParams, area: Rect) {
        val width = dp(48)
        val extra = cancelWidth()
        val xRange = (area.width() - width).coerceAtLeast(0)
        val yRange = (area.height() - width).coerceAtLeast(0)
        val anchorX = area.left + ((positionX ?: 1f) * xRange).toInt()
        val anchorY = positionY?.let { area.top + (it * yRange).toInt() }
            ?: (keyboardTop - width - dp(8)).coerceIn(area.top, area.top + yRange)
        // Keep the microphone fixed when its optional cancel control appears on the left.
        val newX = (anchorX - extra).coerceIn(area.left, (area.right - width - extra).coerceAtLeast(area.left))
        val newY = anchorY.coerceIn(area.top, area.top + yRange)
        if (p.x != newX || p.y != newY) {
            p.x = newX; p.y = newY
            overlay?.let { runCatching { wm.updateViewLayout(it, p) } }
        }
        positionPreview(area)
    }

    private fun useDraggedPosition(anchorX: Int, anchorY: Int) {
        val area = screenArea()
        val xRange = (area.width() - dp(48)).coerceAtLeast(1)
        val yRange = (area.height() - dp(48)).coerceAtLeast(1)
        positionX = ((anchorX - area.left).toFloat() / xRange).coerceIn(0f, 1f)
        positionY = ((anchorY - area.top).toFloat() / yRange).coerceIn(0f, 1f)
        params?.let { positionPanel(it, area) }
    }

    private fun savePosition() {
        val x = positionX ?: return
        val y = positionY ?: return
        positionPrefs.edit().putFloat("x", x).putFloat("y", y).apply()
    }

    private fun attachDrag(button: Button) {
        val slop = ViewConfiguration.get(this).scaledTouchSlop
        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        button.setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    val p = params ?: return@setOnTouchListener false
                    downX = event.rawX; downY = event.rawY
                    startX = p.x + cancelWidth(); startY = p.y
                    dragging = false
                    view.isPressed = true
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    if (!dragging && (dx * dx + dy * dy) > slop.toFloat() * slop) {
                        dragging = true
                        view.isPressed = false
                    }
                    if (dragging) useDraggedPosition(startX + dx.toInt(), startY + dy.toInt())
                    true
                }
                MotionEvent.ACTION_UP -> {
                    view.isPressed = false
                    if (dragging) {
                        useDraggedPosition(startX + (event.rawX - downX).toInt(), startY + (event.rawY - downY).toInt())
                        savePosition()
                    } else {
                        view.performClick()
                    }
                    dragging = false
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    view.isPressed = false
                    if (dragging) savePosition()
                    dragging = false
                    true
                }
                else -> true
            }
        }
    }

    private fun showOverlay(keyboard: Rect) {
        keyboardTop = keyboard.top
        if (overlay == null) {
            val panel = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                elevation = dp(4).toFloat()
            }
            fun button(label: String, description: String, onClick: () -> Unit) = Button(this).apply {
                text = label
                contentDescription = description
                isAllCaps = false
                textSize = 20f
                gravity = Gravity.CENTER
                minWidth = 0; minimumWidth = 0; minHeight = 0; minimumHeight = 0
                setPadding(0, 0, 0, 0)
                setTextColor(Color.WHITE)
                background = circle(getColor(R.color.voice_blue))
                isFocusable = false
                setOnClickListener { onClick() }
            }
            primary = button("", "Iniciar dictado; arrastrar para mover") { handlePrimary() }.apply {
                foreground = null
                foregroundGravity = Gravity.CENTER
            }
            cancel = button("×", "Cancelar dictado") { cancelSession(); renderPhase() }.apply {
                textSize = 18f
                background = circle(Color.rgb(70, 70, 70), 3)
                visibility = View.GONE
            }
            panel.addView(cancel, LinearLayout.LayoutParams(dp(40), dp(40)))
            panel.addView(primary, LinearLayout.LayoutParams(dp(48), dp(48)))
            val p = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply { gravity = Gravity.TOP or Gravity.LEFT }
            renderPhase()
            positionPanel(p, screenArea())
            try {
                wm.addView(panel, p)
                overlay = panel; params = p
                primary?.let { attachDrag(it) }
            } catch (_: RuntimeException) {
                primary = null; cancel = null; return
            }
        }
        renderPhase()
        if (!dragging) params?.let { positionPanel(it, screenArea()) }
    }

    private fun renderPhase() {
        val active = session?.cancelled?.get() == false
        primary?.apply {
            keepScreenOn = phase == Phase.RECORDING && active
            val label = when (phase) {
                Phase.IDLE -> ""
                Phase.RECORDING -> if (active) "" else "…"
                Phase.PROCESSING -> "…"
            }
            if (text.toString() != label) text = label
            contentDescription = when (phase) {
                Phase.IDLE -> "Iniciar dictado; arrastrar para mover"
                Phase.RECORDING -> if (active) "Terminar dictado; arrastrar para mover" else "Deteniendo"
                Phase.PROCESSING -> "Procesando dictado; arrastrar para mover"
            }
            val color = when (phase) {
                Phase.IDLE -> getColor(R.color.voice_blue)
                Phase.RECORDING -> if (active) Color.rgb(167, 44, 47) else Color.DKGRAY
                Phase.PROCESSING -> Color.DKGRAY
            }
            // Remain touchable while processing so dragging still works.
            if (tag != color) {
                background = circle(color)
                foreground = when {
                    phase == Phase.IDLE -> getDrawable(R.drawable.voice_mark)?.mutate()?.apply { setTint(Color.WHITE) }
                    phase == Phase.RECORDING && active -> GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        setColor(Color.WHITE)
                        setSize(dp(10), dp(10))
                    }
                    else -> null
                }
                tag = color
            }
        }
        val nextVisibility = if (phase != Phase.IDLE && active) View.VISIBLE else View.GONE
        if (cancel?.visibility != nextVisibility) {
            cancel?.visibility = nextVisibility
            if (!dragging) params?.let { positionPanel(it, screenArea()) }
        }
    }

    // Separate, non-touchable window: the preview cannot steal focus or taps.
    private fun showPreview(text: String) {
        if (text.isBlank() || overlay == null || phase == Phase.IDLE) { hidePreview(); return }
        val area = screenArea()
        val value = if (text.length > 150) "… " + text.takeLast(150) else text
        if (previewView == null) {
            val view = TextView(this).apply {
                setTextColor(Color.WHITE)
                textSize = 13f
                maxLines = 3
                ellipsize = TextUtils.TruncateAt.END
                setPadding(dp(10), dp(6), dp(10), dp(6))
                background = GradientDrawable().apply { setColor(getColor(R.color.voice_ink)); cornerRadius = dp(12).toFloat() }
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                this.text = value
            }
            val p = WindowManager.LayoutParams(
                minOf(dp(228), area.width()), WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply { gravity = Gravity.TOP or Gravity.LEFT }
            previewView = view; previewParams = p
            positionPreview(area, false)
            try { wm.addView(view, p) } catch (_: RuntimeException) { previewView = null; previewParams = null }
        } else {
            previewView?.let { if (it.text.toString() != value) it.text = value }
            positionPreview(area)
        }
    }

    private fun positionPreview(area: Rect, attached: Boolean = true) {
        val view = previewView ?: return
        val p = previewParams ?: return
        val anchor = params ?: return
        val width = minOf(dp(228), area.width()).coerceAtLeast(1)
        view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        val h = view.measuredHeight
        val x = (anchor.x + cancelWidth() + dp(48) - width).coerceIn(area.left, (area.right - width).coerceAtLeast(area.left))
        val above = anchor.y - h - dp(6)
        val y = (if (above >= area.top) above else anchor.y + dp(54))
            .coerceIn(area.top, (area.bottom - h).coerceAtLeast(area.top))
        if (p.x != x || p.y != y || p.width != width) {
            p.x = x; p.y = y; p.width = width
            if (attached) runCatching { wm.updateViewLayout(view, p) }
        }
    }

    private fun hidePreview() {
        previewView?.let { runCatching { wm.removeViewImmediate(it) } }
        previewView = null; previewParams = null
    }

    private fun hideOverlay() {
        hidePreview()
        if (dragging) savePosition()
        dragging = false
        overlay?.let { runCatching { wm.removeViewImmediate(it) } }
        overlay = null; primary = null; cancel = null; params = null
    }

    private fun cancelSession() {
        hidePreview()
        session?.cancelled?.set(true)
        recording.set(false)
        renderPhase()
    }

    private fun handlePrimary() {
        if (phase == Phase.RECORDING && session?.cancelled?.get() == false) {
            recording.set(false)
            phase = Phase.PROCESSING
            renderPhase()
            return
        }
        if (phase != Phase.IDLE || keyboardBounds() == null) return
        val editor = eligibleEditor() ?: return
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            toast("Abrí Voice y concedé permiso de micrófono.")
            return
        }
        val lease = runCatching { library.beginSession() }.getOrElse {
            toast(it.message ?: "Modelo no disponible.")
            return
        }
        val selected = lease.selection
        val prefs = getSharedPreferences("dictation", MODE_PRIVATE)
        val punctuation = PunctuationMode.fromPreference(prefs.getString(PunctuationMode.PREF_KEY, null))
        val dictionary = DictionaryPreferences(prefs).snapshot()
        val engine = registry.get(selected.profile.engineId)
        val streaming = prefs.getBoolean(StreamingSettings.ENABLED, true) && engine is StreamingSpeechEngine
        val voiceCommands = prefs.getBoolean(VoiceCommands.PREF_KEY, false)
        val preview = streaming && prefs.getBoolean(StreamingSettings.PREVIEW, true)
        val current = Session(generation, editor.packageName)
        session = current
        recording.set(true)
        phase = Phase.RECORDING
        renderPhase()
        executor.execute {
            val outcome = runCatching {
                lease.use {
                runDictation(engine, selected.language, selected.files, punctuation, dictionary, streaming, voiceCommands,
                    { recording.get() }, { current.cancelled.get() },
                    {
                        recording.set(false)
                        main.post { if (session === current && !current.cancelled.get()) { phase = Phase.PROCESSING; renderPhase() } }
                    },
                    { text -> if (preview) main.post {
                        if (connected && session === current && !current.cancelled.get() &&
                            current.generation == generation && eligibleEditor()?.packageName == current.packageName &&
                            keyboardBounds() != null) showPreview(text)
                    } }).text
                }
            }
            main.post {
                if (session !== current) return@post
                hidePreview()
                session = null; phase = Phase.IDLE; recording.set(false)
                if (connected && !current.cancelled.get()) {
                    outcome.onSuccess { transcript ->
                        val target = eligibleEditor()
                        val stillValid = current.generation == generation && target?.packageName == current.packageName && keyboardBounds() != null
                        if (stillValid && transcript.isNotEmpty()) {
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

    private fun toast(text: String) { Toast.makeText(this, text, Toast.LENGTH_SHORT).show() }
}
