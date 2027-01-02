package com.localdictation.app

import android.app.AlertDialog
import android.content.Context
import android.content.DialogInterface
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckedTextView
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ImageView
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView

/** Shared tokens and native components. Keep visual decisions here, not in feature controllers. */
internal class VoiceDesign(private val context: Context) {
    object Space {
        const val XS = 4
        const val S = 8
        const val M = 12
        const val L = 16
        const val XL = 20
        const val XXL = 24
        const val TOUCH = 48
    }
    object Radius {
        const val SMALL = 10
        const val CONTROL = 14
        const val CARD = 18
        const val DIALOG = 24
        const val PILL = 100
    }
    enum class TextRole(val sp: Float, val bold: Boolean = false) {
        DISPLAY(46f, true), SCREEN(25f, true), TITLE(22f, true),
        HEADING(17f, true), BODY(16f), DETAIL(14f), ACTION(15f, true)
    }
    enum class Action { PRIMARY, SECONDARY, DANGER, DANGER_OUTLINE }

    val blue = context.getColor(R.color.voice_blue)
    val ink = context.getColor(R.color.voice_ink)
    val surface = context.getColor(R.color.voice_surface)
    val canvas = context.getColor(R.color.voice_canvas)
    val muted = context.getColor(R.color.voice_muted)
    val disabled = context.getColor(R.color.voice_disabled)
    val border = context.getColor(R.color.voice_border)
    val soft = context.getColor(R.color.voice_soft)
    val danger = context.getColor(R.color.voice_danger)
    val pressed = context.getColor(R.color.voice_pressed)
    val inactive = context.getColor(R.color.voice_inactive)
    private val rippleColor = context.getColor(R.color.voice_ripple)

    fun dp(value: Int) = (value * context.resources.displayMetrics.density + 0.5f).toInt()

    fun rounded(fill: Int, radius: Int = Radius.CONTROL, outline: Int? = null, stroke: Int = 1) =
        GradientDrawable().apply {
            setColor(fill)
            cornerRadius = dp(radius).toFloat()
            if (outline != null) setStroke(dp(stroke), outline)
        }

    fun ripple(fill: Int, radius: Int = Radius.CONTROL) =
        RippleDrawable(ColorStateList.valueOf(rippleColor), rounded(fill, radius), rounded(canvas, radius))

    fun circle(fill: Int, inset: Int = 0) = InsetDrawable(
        GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(fill) }, dp(inset))

    fun recordBackground(active: Boolean) = StateListDrawable().apply {
        addState(intArrayOf(-android.R.attr.state_enabled), rounded(inactive, Radius.PILL))
        addState(intArrayOf(android.R.attr.state_pressed), rounded(if (active) danger else pressed, Radius.PILL))
        addState(intArrayOf(), rounded(if (active) danger else blue, Radius.PILL))
    }

    fun stopSquare(size: Int) = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        setColor(canvas)
        setSize(dp(size), dp(size))
    }

    fun typography(view: TextView, role: TextRole = TextRole.BODY, color: Int = ink) {
        view.textSize = role.sp
        view.typeface = Typeface.create("sans-serif", if (role.bold) Typeface.BOLD else Typeface.NORMAL)
        view.setTextColor(color)
    }
    fun text(value: CharSequence = "", role: TextRole = TextRole.BODY,
             color: Int = if (role == TextRole.DETAIL) muted else ink) =
        TextView(context).apply { text = value; typography(this, role, color) }

    fun divider() = View(context).apply { setBackgroundColor(border) }

    fun panel(horizontal: Int = Space.XL, vertical: Int = Space.S) =
        LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(horizontal), dp(vertical), dp(horizontal), dp(vertical))
        }

    fun addAction(parent: LinearLayout, view: View) {
        parent.addView(view, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(Space.S) })
    }

    fun button(value: CharSequence, style: Action = Action.SECONDARY, onClick: (() -> Unit)? = null) =
        Button(context).apply {
            text = value
            styleButton(this, style)
            if (onClick != null) setOnClickListener { onClick() }
        }

    fun styleButton(button: Button, style: Action = Action.SECONDARY, icon: Int? = null) {
        val filled = style == Action.PRIMARY || style == Action.DANGER
        val accent = if (style == Action.DANGER || style == Action.DANGER_OUTLINE) danger else blue
        val fg = if (filled) canvas else accent
        val colors = ColorStateList(
            arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf()),
            intArrayOf(disabled, fg))
        button.isAllCaps = false
        button.backgroundTintList = null
        button.background = RippleDrawable(
            ColorStateList.valueOf(if (filled) 0x33FFFFFF else rippleColor),
            StateListDrawable().apply {
                addState(intArrayOf(-android.R.attr.state_enabled), rounded(surface, outline = border))
                if (!filled) addState(intArrayOf(android.R.attr.state_activated), rounded(soft, outline = accent))
                addState(intArrayOf(), if (filled) rounded(accent) else rounded(canvas, outline = accent))
            }, rounded(canvas))
        typography(button, TextRole.ACTION, fg)
        button.setTextColor(colors)
        button.minWidth = 0; button.minimumWidth = 0
        val height = dp(if (icon == null) Space.TOUCH else 68)
        button.minHeight = height; button.minimumHeight = height
        button.setPadding(dp(if (icon == null) Space.M else Space.S), dp(Space.S),
            dp(if (icon == null) Space.M else Space.S), dp(Space.S))
        button.gravity = Gravity.CENTER
        button.elevation = 0f
        button.stateListAnimator = null
        if (icon != null) {
            button.setCompoundDrawablesRelativeWithIntrinsicBounds(0, icon, 0, 0)
            button.compoundDrawablePadding = dp(Space.XS)
            button.compoundDrawableTintList = colors
        }
    }

    fun field(hint: CharSequence = "", multiline: Boolean = false) =
        EditText(context).apply {
            this.hint = hint
            setSingleLine(!multiline)
            typography(this, TextRole.BODY)
            setHintTextColor(muted)
            backgroundTintList = null
            background = StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_focused), rounded(surface, outline = blue))
                addState(intArrayOf(), rounded(surface, outline = border))
            }
            minHeight = dp(Space.TOUCH)
            setPadding(dp(Space.L), dp(Space.M), dp(Space.L), dp(Space.M))
        }

    data class SectionViews(val outer: LinearLayout, val header: LinearLayout, val body: LinearLayout,
                            val arrow: ImageView, val description: TextView, val title: String)

    fun section(title: String, description: String, icon: Int): SectionViews {
        val outer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(surface, Radius.CARD)
        }
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(76)
            setPadding(dp(Space.M), dp(Space.M), dp(Space.M), dp(Space.M))
            background = ripple(surface, Radius.CARD)
            isClickable = true; isFocusable = true
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
        }
        outer.addView(header, LinearLayout.LayoutParams(-1, -2))
        header.addView(ImageView(context).apply {
            setImageResource(icon); setColorFilter(blue)
            background = rounded(soft, Radius.CONTROL)
            setPadding(dp(10), dp(10), dp(10), dp(10))
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(dp(44), dp(44)).apply { marginEnd = dp(Space.M) })
        val subtitle = text(description, TextRole.DETAIL).apply { setPadding(0, dp(Space.XS), 0, 0) }
        val copy = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            addView(text(title, TextRole.HEADING))
            addView(subtitle)
        }
        header.addView(copy, LinearLayout.LayoutParams(0, -2, 1f))
        val arrow = ImageView(context).apply {
            setImageResource(R.drawable.voice_chevron); setColorFilter(blue)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        header.addView(arrow, LinearLayout.LayoutParams(dp(24), dp(24)).apply { marginStart = dp(Space.S) })
        val body = panel(Space.L, Space.S).apply {
            visibility = View.GONE
            addView(divider(), LinearLayout.LayoutParams(-1, dp(1)).apply { bottomMargin = dp(Space.M) })
        }
        outer.addView(body)
        return SectionViews(outer, header, body, arrow, subtitle, title)
    }

    fun overlayButton(label: String, description: String, onClick: () -> Unit) =
        Button(context).apply {
            text = label
            contentDescription = description
            isAllCaps = false
            typography(this, TextRole.TITLE, canvas)
            gravity = Gravity.CENTER
            minWidth = 0; minimumWidth = 0; minHeight = 0; minimumHeight = 0
            setPadding(0, 0, 0, 0)
            backgroundTintList = null
            background = circle(blue, 2)
            isFocusable = false
            foregroundGravity = Gravity.CENTER
            setOnClickListener { onClick() }
        }

    fun styleSwitch(control: Switch) {
        control.thumbTintList = ColorStateList(
            arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(border, blue, disabled))
        control.trackTintList = ColorStateList(
            arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(surface, context.getColor(R.color.voice_track_active), border))
    }

    fun toggle(title: String, detail: String, control: Switch) = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = dp(Space.TOUCH)
        setPadding(0, dp(Space.S), 0, dp(Space.S))
        val copy = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(text(title, TextRole.HEADING))
            addView(text(detail, TextRole.DETAIL).apply { setPadding(0, dp(Space.XS), 0, 0) })
        }
        addView(copy, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(Space.M) })
        control.contentDescription = title
        styleSwitch(control)
        addView(control, LinearLayout.LayoutParams(-2, -2))
        setOnClickListener { if (control.isEnabled) control.isChecked = !control.isChecked }
    }

    /** Rows with predictable type/spacing, including native checked rows for accessible choices. */
    fun listAdapter(items: List<String>, singleChoice: Boolean = false): ArrayAdapter<String> {
        val layout = if (singleChoice) android.R.layout.simple_list_item_single_choice else android.R.layout.simple_list_item_1
        return object : ArrayAdapter<String>(context, layout, items) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val row = super.getView(position, convertView, parent) as TextView
                typography(row, TextRole.BODY)
                row.minHeight = dp(Space.TOUCH)
                row.setPadding(dp(Space.L), dp(Space.M), dp(Space.L), dp(Space.M))
                if (row is CheckedTextView) row.checkMarkTintList = ColorStateList.valueOf(blue)
                return row
            }
        }
    }

    /** Search result: title and metadata share the same typography roles as cards. */
    fun catalogAdapter(items: List<String>) = object : ArrayAdapter<String>(context, android.R.layout.simple_list_item_1, items) {
        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val row = (convertView as? LinearLayout) ?: panel(Space.M, Space.S).apply {
                minimumHeight = dp(60)
                addView(text("", TextRole.HEADING))
                addView(text("", TextRole.DETAIL).apply { setPadding(0, dp(Space.XS), 0, 0) })
            }
            val parts = getItem(position).orEmpty().split("\n", limit = 2)
            (row.getChildAt(0) as TextView).text = parts.first()
            (row.getChildAt(1) as TextView).text = parts.getOrElse(1) { "" }
            return row
        }
    }

    /** Reference sheet: sections and rows, not a wall of text. Uses the same tokens as settings. */
    fun commandGuide(help: String): ScrollView {
        val chunks = help.split("\n\n")
        val content = panel(Space.XL, Space.S)
        content.addView(text(chunks.firstOrNull().orEmpty(), TextRole.DETAIL))
        for ((index, group) in chunks.drop(1).withIndex()) {
            val lines = group.lines()
            if (lines.all { " → " in it }) {
                val section = if (index == 0) "Formato" else "Puntuación"
                content.addView(text(section, TextRole.HEADING).apply {
                    setPadding(0, dp(Space.L), 0, dp(Space.S))
                })
                val card = panel(Space.M, Space.XS).apply { background = rounded(surface, Radius.CARD) }
                for ((i, line) in lines.withIndex()) {
                    val (spoken, value) = line.split(" → ", limit = 2)
                    if (i > 0) card.addView(divider(), LinearLayout.LayoutParams(-1, dp(1)))
                    val row = LinearLayout(context).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        minimumHeight = dp(44)
                        setPadding(0, dp(Space.S), 0, dp(Space.S))
                        addView(text(spoken), LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(Space.S) })
                        addView(text(value, TextRole.ACTION, blue).apply {
                            gravity = Gravity.CENTER
                            background = rounded(soft, Radius.SMALL)
                            minWidth = dp(32)
                            maxWidth = dp(108)
                            setPadding(dp(Space.S), dp(Space.XS), dp(Space.S), dp(Space.XS))
                        }, LinearLayout.LayoutParams(-2, -2))
                    }
                    card.addView(row, LinearLayout.LayoutParams(-1, -2))
                }
                content.addView(card, LinearLayout.LayoutParams(-1, -2))
            } else {
                content.addView(text(group, TextRole.DETAIL).apply { setPadding(0, dp(Space.M), 0, 0) })
            }
        }
        return ScrollView(context).apply { addView(content); isFillViewport = false }
    }

    fun dialog() = VoiceDialogBuilder(context, this)

    internal fun decorateDialog(dialog: AlertDialog, destructive: Boolean) {
        dialog.window?.let { window ->
            window.setBackgroundDrawable(rounded(canvas, Radius.DIALOG))
            window.decorView.clipToOutline = true
            val width = minOf(dp(480), context.resources.displayMetrics.widthPixels - dp(32)).coerceAtLeast(dp(200))
            window.setLayout(width, WindowManager.LayoutParams.WRAP_CONTENT)
        }
        dialog.findViewById<TextView>(android.R.id.message)?.let {
            typography(it, TextRole.BODY)
            it.setLineSpacing(dp(2).toFloat(), 1f)
        }
        dialog.listView?.apply {
            divider = ColorDrawable(border)
            dividerHeight = dp(1)
        }
        val positive = dialog.getButton(DialogInterface.BUTTON_POSITIVE)
        val negative = dialog.getButton(DialogInterface.BUTTON_NEGATIVE)
        val neutral = dialog.getButton(DialogInterface.BUTTON_NEUTRAL)
        if (positive?.visibility == View.VISIBLE)
            styleButton(positive, if (destructive) Action.DANGER else Action.PRIMARY)
        if (negative?.visibility == View.VISIBLE)
            styleButton(negative, if (positive?.visibility == View.VISIBLE) Action.SECONDARY else Action.PRIMARY)
        if (neutral?.visibility == View.VISIBLE) styleButton(neutral, Action.DANGER_OUTLINE)
    }
}

/** Keep the platform dialog lifecycle, selection accessibility, back and keyboard behavior.
 * All in-app dialogs go through this builder so actions and title always share the same design.
 */
internal class VoiceDialogBuilder(context: Context, private val design: VoiceDesign) {
    private val native = AlertDialog.Builder(context, R.style.Theme_Voice_Dialog)
    private var destructive = false

    fun setTitle(title: CharSequence) = apply {
        native.setCustomTitle(design.text(title, VoiceDesign.TextRole.TITLE).apply {
            setPadding(design.dp(20), design.dp(20), design.dp(20), design.dp(12))
            if (android.os.Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true
        })
    }
    fun setMessage(message: CharSequence) = apply { native.setMessage(message) }
    fun setView(view: View) = apply { native.setView(view) }
    fun setItems(items: Array<String>, listener: DialogInterface.OnClickListener) = apply {
        native.setAdapter(design.listAdapter(items.toList()), listener)
    }
    fun setSingleChoiceItems(items: Array<String>, checked: Int, listener: DialogInterface.OnClickListener) = apply {
        native.setSingleChoiceItems(design.listAdapter(items.toList(), true), checked, listener)
    }
    fun setPositiveButton(text: CharSequence, listener: DialogInterface.OnClickListener?) = apply {
        native.setPositiveButton(text, listener)
    }
    fun setDestructiveButton(text: CharSequence, listener: DialogInterface.OnClickListener?) = apply {
        destructive = true
        native.setPositiveButton(text, listener)
    }
    fun setNegativeButton(text: CharSequence, listener: DialogInterface.OnClickListener?) = apply {
        native.setNegativeButton(text, listener)
    }
    fun setNeutralButton(text: CharSequence, listener: DialogInterface.OnClickListener?) = apply {
        native.setNeutralButton(text, listener)
    }
    fun create(): AlertDialog = native.create().also { d ->
        d.setOnShowListener { design.decorateDialog(d, destructive) }
    }
    fun show(): AlertDialog = create().also { it.show() }
}
