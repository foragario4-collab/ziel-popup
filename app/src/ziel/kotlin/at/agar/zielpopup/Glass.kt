package at.agar.zielpopup

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** "Liquid Glass"-Look: durchscheinende Flächen, feiner heller Rand, Glanz oben */
object Glass {
    /** Dunkel- oder Hellmodus – vor dem Aufbau jeder Ansicht mit refresh() bestimmen */
    @Volatile var isDark = true
        private set

    fun refresh(ctx: Context) {
        isDark = when (Prefs.theme(ctx)) {
            1 -> true
            2 -> false
            else -> (ctx.resources.configuration.uiMode and
                    android.content.res.Configuration.UI_MODE_NIGHT_MASK) != android.content.res.Configuration.UI_MODE_NIGHT_NO
        }
    }

    private fun c(dark: Long, light: Long): Int = (if (isDark) dark else light).toInt()

    val TEXT get() = c(0xFFF1F2F6, 0xFF1B1C20)
    val TEXT_SOFT get() = c(0xFFAEB2BC, 0xFF5F6470)
    val TEXT_FAINT get() = c(0xFF8A8F99, 0xFF80858F)
    /** Schrift auf Akzent-Flächen */
    val ON_ACCENT get() = c(0xFF0A2A5E, 0xFFFFFFFF)
    val GREEN get() = c(0xFF8DF5A6, 0xFF146C2E)
    val GREY get() = c(0xFFC9CBD6, 0xFF6B6F7A)
    val RED get() = c(0xFFFF9C8F, 0xFFB3261E)
    val ORANGE get() = c(0xFFFFC46B, 0xFF8A5300)
    val DANGER get() = c(0xFFFF8A80, 0xFFB3261E)

    /** Flächen */
    val CARD get() = c(0xFF1A1C21, 0xFFFFFFFF)
    val FIELD get() = c(0xFF262931, 0xFFEEF0F4)
    val BUTTON2 get() = c(0xFF2A2D35, 0xFFE6E8ED)
    val POPUP get() = c(0xFF1A1C21, 0xFFFFFFFF)
    val DIALOG get() = c(0xFF1E2026, 0xFFFFFFFF)
    val SEG_BG get() = c(0xFF1E2026, 0xFFE6E8ED)
    val SEG_THUMB get() = c(0xFF3A3F4B, 0xFFFFFFFF)
    val SW_TRACK_OFF get() = c(0xFF2A2D35, 0xFFE2E4EA)
    val SW_RIM_OFF get() = c(0xFF5F636E, 0xFF8E929C)
    val SW_KNOB_OFF get() = c(0xFF8E929C, 0xFF6B6F7A)
    val HINT get() = c(0xFF7D828D, 0xFF8A8F99)
    val PILL get() = c(0xFF243A5E, 0xFFD3E3FD)
    val PILL_TEXT get() = c(0xFFF1F2F6, 0xFF0A2A5E)
    val MOSQUE get() = c(0xFF1D3B2B, 0xFFDDF3E4)
    val BLOB get() = c(0x553A6FD8, 0x2E3A6FD8)

    /** Durchsichtiges Weiß (für Dunkel) wird im Hellmodus zu durchsichtigem Schwarz */
    fun ink(color: Int): Int {
        if (isDark) return color
        val a = color ushr 24
        if (a == 0xFF || (color and 0x00FFFFFF) != 0x00FFFFFF) return color
        return ((a * 0.55f).toInt().coerceIn(0x0A, 0xFF) shl 24)
    }

    /** Akzentfarbe (Hellblau wie bei Private Lock) */
    val ACCENT get() = c(0xFFA8C7FA, 0xFF0B57D0)

    /** LED-Farben im Popup: grün offen, rot geschlossen, weiß unklar */
    val LED_GREEN = 0xFF4CD964.toInt()
    val LED_RED = 0xFFFF453A.toInt()
    val LED_WHITE = 0xFFFFFFFF.toInt()

    /** Runde LED; weiß bekommt einen feinen grauen Rand */
    fun dot(ctx: Context, color: Int, sizeDp: Int = 12) = android.view.View(ctx).apply {
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(color)
            if (color == LED_WHITE) setStroke(ctx.dp(1).coerceAtLeast(1), 0xFF8A8C96.toInt())
        }
        layoutParams = android.widget.LinearLayout.LayoutParams(ctx.dp(sizeDp), ctx.dp(sizeDp))
    }

    fun ledColor(s: OpenState) = when (s) {
        OpenState.OPEN -> LED_GREEN
        OpenState.CLOSED -> LED_RED
        OpenState.UNKNOWN -> LED_WHITE
    }

    /** Glasfläche: Füllung + Glanzverlauf + heller Rand */
    fun surface(ctx: Context, radiusDp: Int, fill: Int = 0x17FFFFFF, stroke: Int = 0x99FFFFFF.toInt()): Drawable =
        GlassDrawable(ctx.dp(radiusDp).toFloat(), ink(fill), ink(stroke), ctx.dp(1).toFloat().coerceAtLeast(1.5f))

    /** Runde Antipp-Markierung: füllt die ganze Fläche mit runden Ecken aus (nie eckig) */
    fun ripple(ctx: Context, radiusDp: Int, color: Int = 0x24FFFFFF, content: Drawable? = null): RippleDrawable =
        RippleDrawable(
            ColorStateList.valueOf(ink(color)),
            content,
            GradientDrawable().apply {
                cornerRadius = ctx.dp(radiusDp).toFloat()
                setColor(Color.WHITE)
            }
        )

    /** Zeile etwas über den Kartenrand ziehen, damit die Markierung die ganze Breite füllt */
    fun bleed(ctx: Context, v: View, dpX: Int) {
        v.setPadding(v.paddingLeft + ctx.dp(dpX), v.paddingTop, v.paddingRight + ctx.dp(dpX), v.paddingBottom)
        val lp = (v.layoutParams as? android.view.ViewGroup.MarginLayoutParams)
            ?: LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        lp.leftMargin -= ctx.dp(dpX)
        lp.rightMargin -= ctx.dp(dpX)
        v.layoutParams = lp
    }

    fun pressable(ctx: Context, radiusDp: Int, fill: Int, stroke: Int = 0x66FFFFFF): Drawable =
        ripple(ctx, radiusDp, 0x33FFFFFF, surface(ctx, radiusDp, fill, stroke))

    fun button(ctx: Context, label: String, primary: Boolean = false, onClick: () -> Unit) =
        TextView(ctx).apply {
            text = label
            includeFontPadding = false
            textSize = 15.5f
            setTextColor(if (primary) ON_ACCENT else TEXT)
            typeface = Fonts.medium(context)
            letterSpacing = 0.01f
            gravity = Gravity.CENTER
            setPadding(ctx.dp(20), ctx.dp(15), ctx.dp(20), ctx.dp(15))
            background = ripple(ctx, 28, if (primary) 0x33000000 else 0x26FFFFFF,
                GradientDrawable().apply {
                    cornerRadius = ctx.dp(28).toFloat()
                    setColor(if (primary) ACCENT else BUTTON2)
                }
            )
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
            pressEffect(this)
        }

    /** Federnder Druck-Effekt: Knopf wird beim Antippen kurz kleiner und springt zurück */
    @SuppressLint("ClickableViewAccessibility")
    fun pressEffect(v: View, scale: Float = 0.96f) {
        v.setOnTouchListener { view, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> view.animate().scaleX(scale).scaleY(scale)
                    .setDuration(110).setInterpolator(DecelerateInterpolator()).start()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> view.animate().scaleX(1f).scaleY(1f)
                    .setDuration(420).setInterpolator(OvershootInterpolator(3f)).start()
            }
            false
        }
    }

    fun input(ctx: Context, hintText: String, single: Boolean) = EditText(ctx).apply {
        hint = hintText
        setHintTextColor(HINT)
        setTextColor(TEXT)
        textSize = 17f
        setSingleLine(single)
        typeface = Fonts.regular(ctx)
        includeFontPadding = false
        background = GradientDrawable().apply {
            cornerRadius = ctx.dp(18).toFloat()
            setColor(FIELD)
        }
        setPadding(ctx.dp(18), ctx.dp(14), ctx.dp(18), ctx.dp(14))
    }

    fun label(ctx: Context, s: String, sizeSp: Float = 14f, color: Int = TEXT_SOFT, bold: Boolean = false) =
        TextView(ctx).apply {
            text = s
            textSize = sizeSp
            setTextColor(color)
            includeFontPadding = false
            typeface = if (bold) Fonts.bold(context) else Fonts.regular(context)
        }

    /** Hintergrund der App: tiefer Farbverlauf */
    fun backdrop(): Drawable = GradientDrawable(
        GradientDrawable.Orientation.TL_BR,
        if (isDark) intArrayOf(0xFF101114.toInt(), 0xFF0E0F12.toInt(), 0xFF0B0C0E.toInt())
        else intArrayOf(0xFFF6F7FA.toInt(), 0xFFF1F3F7.toInt(), 0xFFEDEFF3.toInt())
    )

    /** Weiche Farbkugel: Farbverlauf zur Mitte hin, läuft am Rand unsichtbar aus (keine harten Kanten) */
    fun blob(ctx: Context, color: Int, sizeDp: Int) = android.view.View(ctx).apply {
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            gradientType = GradientDrawable.RADIAL_GRADIENT
            gradientRadius = ctx.dp(sizeDp) / 2f
            colors = intArrayOf(color, color and 0x00FFFFFF or 0x40000000, color and 0x00FFFFFF)
        }
        layoutParams = android.widget.FrameLayout.LayoutParams(ctx.dp(sizeDp), ctx.dp(sizeDp))
    }

    fun stateColor(s: OpenState?) = when (s) {
        OpenState.OPEN -> GREEN
        OpenState.UNKNOWN -> GREY
        OpenState.CLOSED -> RED
        null -> TEXT
    }

    @Suppress("unused")
    fun transparent() = Color.TRANSPARENT
}

/**
 * Liquid-Glass-Fläche:
 *  - durchscheinende Füllung
 *  - Glanzlicht oben (wie Licht, das auf Glas fällt)
 *  - leichtes Leuchten unten (Lichtbrechung)
 *  - Rand mit Lichtverlauf: oben links hell, Mitte zart, unten rechts wieder heller
 */
class GlassDrawable(
    private val radius: Float,
    fill: Int,
    private val rim: Int,
    private val strokeW: Float
) : Drawable() {
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fill }
    private val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = strokeW }
    private val rect = RectF()

    override fun onBoundsChange(b: Rect) {
        super.onBoundsChange(b)
        val half = strokeW / 2
        rect.set(b.left + half, b.top + half, b.right - half, b.bottom - half)
        val top = b.top.toFloat()
        val bottom = b.bottom.toFloat()
        val h = b.height().toFloat()
        sheenPaint.shader = LinearGradient(0f, top, 0f, top + h * 0.55f, 0x40FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP)
        glowPaint.shader = LinearGradient(0f, bottom - h * 0.35f, 0f, bottom, 0x00FFFFFF, 0x14FFFFFF, Shader.TileMode.CLAMP)
        val rimSoft = (rim and 0x00FFFFFF) or 0x1A000000
        val rimMid = (rim and 0x00FFFFFF) or 0x59000000
        rimPaint.shader = LinearGradient(
            b.left.toFloat(), top, b.right.toFloat(), bottom,
            intArrayOf(rim, rimSoft, rimSoft, rimMid),
            floatArrayOf(0f, 0.4f, 0.7f, 1f),
            Shader.TileMode.CLAMP
        )
    }

    private val hairPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = strokeW.coerceAtMost(2f)
        // moderner Look: Rand nur ganz zart, Farbe vom Rand übernehmen
        val a = ((rim ushr 24) * 0.28f).toInt().coerceIn(0x10, 0x30)
        color = (a shl 24) or (rim and 0x00FFFFFF)
    }

    override fun draw(c: Canvas) {
        c.drawRoundRect(rect, radius, radius, fillPaint)
        c.drawRoundRect(rect, radius, radius, hairPaint)
    }

    override fun getOutline(outline: Outline) {
        outline.setRoundRect(bounds, radius)
        outline.alpha = 0.25f
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {}
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

/** ScrollView mit Höchsthöhe – damit lange Listen im Popup scrollen statt den Bildschirm zu füllen */
class MaxHeightScrollView(ctx: Context, private val maxHeightPx: Int) : ScrollView(ctx) {
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, android.view.View.MeasureSpec.makeMeasureSpec(maxHeightPx, android.view.View.MeasureSpec.AT_MOST))
    }
}

/**
 * Schalter im iOS-Stil: Knopf gleitet federnd hinüber und wird dabei kurz breiter (flüssiger Glas-Effekt).
 * onChange wird nur bei Antippen durch den Nutzer aufgerufen – wie beim normalen Switch.
 */
class GlassSwitch(ctx: Context) : View(ctx) {
    var isChecked = false
        private set
    var onChange: ((Boolean) -> Unit)? = null

    private var pos = 0f
    private var stretch = 0f
    private var posAnim: ValueAnimator? = null
    private var stretchAnim: ValueAnimator? = null
    private val evaluator = ArgbEvaluator()
    private val offColor = 0x33FFFFFF
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = ctx.dp(1).toFloat().coerceAtLeast(1f)
        color = 0x40FFFFFF
    }
    private val knobPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x38000000 }
    private val r = RectF()

    init {
        isClickable = true
        isFocusable = true
        setOnClickListener {
            if (isEnabled) setOn(!isChecked, animate = true, fromUser = true)
        }
    }

    fun setOn(checked: Boolean, animate: Boolean = false, fromUser: Boolean = false) {
        isChecked = checked
        val target = if (checked) 1f else 0f
        posAnim?.cancel()
        if (animate) {
            posAnim = ValueAnimator.ofFloat(pos, target).apply {
                duration = 440
                interpolator = OvershootInterpolator(1.3f)
                addUpdateListener { pos = it.animatedValue as Float; invalidate() }
                start()
            }
            stretchAnim?.cancel()
            stretchAnim = ValueAnimator.ofFloat(0f, 1f, 0f).apply {
                duration = 340
                interpolator = DecelerateInterpolator()
                addUpdateListener { stretch = it.animatedValue as Float; invalidate() }
                start()
            }
        } else {
            pos = target
            invalidate()
        }
        if (fromUser) onChange?.invoke(checked)
    }

    override fun setEnabled(enabled: Boolean) {
        super.setEnabled(enabled)
        alpha = if (enabled) 1f else 0.4f
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(context.dp(52), context.dp(32))
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val p = pos.coerceIn(0f, 1f)
        r.set(0f, 0f, w, h)
        trackPaint.color = evaluator.evaluate(p, Glass.SW_TRACK_OFF, Glass.ACCENT) as Int
        c.drawRoundRect(r, h / 2, h / 2, trackPaint)
        val half = rimPaint.strokeWidth / 2
        r.set(half, half, w - half, h - half)
        rimPaint.color = evaluator.evaluate(p, Glass.SW_RIM_OFF, Glass.ACCENT) as Int
        c.drawRoundRect(r, h / 2, h / 2, rimPaint)

        // Knopf: aus = klein und grau, an = groß und dunkelblau
        knobPaint.color = evaluator.evaluate(p, Glass.SW_KNOB_OFF, Glass.ON_ACCENT) as Int
        val inset = context.dp(4).toFloat() - p * context.dp(1)
        val kh = h - inset * 2
        val kw = kh + stretch * context.dp(7)
        val minX = inset
        val maxX = w - inset - kw
        val x = (minX + (maxX - minX) * pos).coerceIn(inset / 2, w - inset / 2 - kw)
        val drop = context.dp(1).toFloat() * 1.5f
        r.set(x, inset + drop, x + kw, inset + kh + drop)
        r.set(x, inset, x + kw, inset + kh)
        c.drawRoundRect(r, kh / 2, kh / 2, knobPaint)
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className = android.widget.Switch::class.java.name
        info.isCheckable = true
        info.isChecked = isChecked
    }
}

/**
 * Auswahl-Leiste (Segmented Control): das helle Glas-Element gleitet federnd
 * zur gewählten Option und wird beim Gleiten kurz größer.
 */
class GlassSegmented(
    ctx: Context,
    labels: List<String>,
    initial: Int,
    private val onSelect: (Int) -> Unit
) : LinearLayout(ctx) {
    private var current = initial
    private var pos = initial.toFloat()
    private var stretch = 0f
    private var posAnim: ValueAnimator? = null
    private var stretchAnim: ValueAnimator? = null
    private val items = ArrayList<TextView>()
    private val thumb = GlassDrawable(
        ctx.dp(18).toFloat(), Glass.SEG_THUMB, 0x00FFFFFF, ctx.dp(1).toFloat()
    )

    init {
        orientation = LinearLayout.HORIZONTAL
        val pad = ctx.dp(4)
        setPadding(pad, pad, pad, pad)
        background = GradientDrawable().apply {
            cornerRadius = ctx.dp(22).toFloat()
            setColor(Glass.SEG_BG)
        }
        setWillNotDraw(false)
        labels.forEachIndexed { i, s ->
            val t = TextView(ctx).apply {
                text = s
                textSize = 15f
                setTextColor(Glass.TEXT)
                typeface = Fonts.medium(context)
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setPadding(ctx.dp(6), ctx.dp(11), ctx.dp(6), ctx.dp(11))
                alpha = if (i == initial) 1f else 0.65f
                isClickable = true
                setOnClickListener { select(i) }
            }
            items.add(t)
            addView(t, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
    }

    fun select(i: Int) {
        if (i == current) return
        current = i
        posAnim?.cancel()
        posAnim = ValueAnimator.ofFloat(pos, i.toFloat()).apply {
            duration = 520
            interpolator = OvershootInterpolator(1.2f)
            addUpdateListener { pos = it.animatedValue as Float; invalidate() }
            start()
        }
        stretchAnim?.cancel()
        stretchAnim = ValueAnimator.ofFloat(0f, 1f, 0f).apply {
            duration = 380
            interpolator = DecelerateInterpolator()
            addUpdateListener { stretch = it.animatedValue as Float; invalidate() }
            start()
        }
        items.forEachIndexed { k, t -> t.animate().alpha(if (k == i) 1f else 0.65f).setDuration(250).start() }
        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        onSelect(i)
    }

    override fun dispatchDraw(c: Canvas) {
        val n = items.size
        if (n > 0 && width > 0) {
            val seg = (width - paddingLeft - paddingRight).toFloat() / n
            val sx = stretch * context.dp(6)
            val sy = stretch * context.dp(2)
            val left = paddingLeft + seg * pos - sx
            val right = paddingLeft + seg * (pos + 1) + sx
            thumb.setBounds(left.toInt(), (paddingTop - sy).toInt(), right.toInt(), (height - paddingBottom + sy).toInt())
            thumb.draw(c)
        }
        super.dispatchDraw(c)
    }
}

/** Kategorie-Chip zum An-/Ausschalten (statt Häkchen-Kästchen) */
class GlassChip(
    ctx: Context,
    label: String,
    on: Boolean,
    private val onToggle: (Boolean) -> Unit
) : TextView(ctx) {
    var isOn = on
        private set

    init {
        text = label
        textSize = 14.5f
        setTextColor(Glass.TEXT)
        gravity = Gravity.CENTER_VERTICAL
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        setPadding(ctx.dp(14), ctx.dp(10), ctx.dp(12), ctx.dp(10))
        isClickable = true
        isFocusable = true
        refresh()
        setOnClickListener {
            isOn = !isOn
            refresh()
            scaleX = 0.9f
            scaleY = 0.9f
            animate().scaleX(1f).scaleY(1f).setDuration(380).setInterpolator(OvershootInterpolator(3f)).start()
            performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            onToggle(isOn)
        }
    }

    private fun refresh() {
        background = if (isOn) Glass.surface(context, 18,
            (Glass.ACCENT and 0x00FFFFFF) or 0x40000000, (Glass.ACCENT and 0x00FFFFFF) or (0xCC000000).toInt())
        else Glass.surface(context, 18, 0x0FFFFFFF, 0x40FFFFFF)
        animate().alpha(if (isOn) 1f else 0.6f).setDuration(200).start()
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.isCheckable = true
        info.isChecked = isOn
    }
}

/**
 * Liquid Glass wie bei iOS 26 (für das Popup):
 *  - klarere, leicht getönte Füllung
 *  - diagonaler Lichtschimmer über die Fläche
 *  - Lichtkante: oben links und unten rechts hell, dazwischen fast unsichtbar
 *  - feine dunkle Innenkante für Tiefe
 */
class LiquidGlassDrawable(
    private val radius: Float,
    fill: Int,
    private val rimW: Float
) : Drawable() {
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fill }
    private val tintPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val innerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = rimW
        color = 0x2E000000
    }
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = rimW
    }
    private val rect = RectF()
    private val inner = RectF()
    private val sheenRect = RectF()

    override fun onBoundsChange(b: Rect) {
        super.onBoundsChange(b)
        val l = b.left.toFloat()
        val t = b.top.toFloat()
        val r = b.right.toFloat()
        val bt = b.bottom.toFloat()
        rect.set(l + rimW / 2, t + rimW / 2, r - rimW / 2, bt - rimW / 2)
        inner.set(rect.left + rimW, rect.top + rimW, rect.right - rimW, rect.bottom - rimW)
        tintPaint.shader = LinearGradient(
            l, t, r, bt,
            intArrayOf(0x29FFFFFF, 0x08FFFFFF, 0x14FFFFFF),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP
        )
        val h = b.height().toFloat()
        sheenRect.set(l + radius * 0.6f, t + rimW, l + b.width() * 0.6f, t + h * 0.22f + rimW)
        sheenPaint.shader = LinearGradient(0f, sheenRect.top, 0f, sheenRect.bottom, 0x47FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP)
        rimPaint.shader = LinearGradient(
            l, t, r, bt,
            intArrayOf(0xF2FFFFFF.toInt(), 0x40FFFFFF, 0x10FFFFFF, 0x33FFFFFF, 0xCCFFFFFF.toInt()),
            floatArrayOf(0f, 0.18f, 0.5f, 0.82f, 1f),
            Shader.TileMode.CLAMP
        )
    }

    private val hair = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = rimW.coerceAtMost(2f)
        color = Glass.ink(0x1FFFFFFF)
    }

    override fun draw(c: Canvas) {
        c.drawRoundRect(rect, radius, radius, fillPaint)
        c.drawRoundRect(rect, radius, radius, hair)
    }

    override fun getOutline(outline: Outline) {
        outline.setRoundRect(bounds, radius)
        outline.alpha = 0.35f
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {}
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
