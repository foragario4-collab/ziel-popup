package at.agar.zielpopup

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.AccelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Schwebendes Glas-Fenster über Uber/Bolt.
 * Zeigt alle Treffer (scrollbar), gleitet weich ein,
 * schließt per ✕, Wischen nach oben, Tippen daneben oder nach 25 Sekunden.
 */
object OverlayPopup {
    private const val SHOW_MS = 25000L
    private const val OUTSIDE_GRACE_MS = 4000L
    private var current: View? = null
    private val handler = Handler(Looper.getMainLooper())
    private var appCtx: Context? = null
    private val autoHide = Runnable { appCtx?.let { hide(it, "Zeit abgelaufen") } }
    private var shownAt = 0L
    private var shownTitle = ""

    /** Ist gerade ein Popup sichtbar? */
    fun isShowing(): Boolean = current != null

    private var showMs = SHOW_MS

    /** durationMs: wie lange das Popup stehen bleibt (kurze Hinweise z. B. 3 Sekunden) */
    fun show(context: Context, result: AnalysisResult, durationMs: Long = SHOW_MS) {
        try {
            showInner(context, result, durationMs)
        } catch (e: Throwable) {
            // nie abstürzen – sonst schaltet Android den Mystro-Leser ab
            try {
                EventLog.add(context.applicationContext, "Popup-FEHLER: ${e.javaClass.simpleName} ${e.message ?: ""}")
            } catch (_: Throwable) {
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun showInner(context: Context, result: AnalysisResult, durationMs: Long) {
        showMs = durationMs
        val ctx = context.applicationContext
        appCtx = ctx
        // Kommt der Aufruf vom Mystro-Leser (Bedienungshilfe), nutzen wir dessen eigenes Overlay:
        // das braucht keine Popup-Berechtigung und wird von Android nie im Hintergrund blockiert.
        val fromA11y = context is android.accessibilityservice.AccessibilityService
        if (!fromA11y && !Settings.canDrawOverlays(ctx)) {
            status(ctx, "Popup-Berechtigung fehlt")
            EventLog.add(ctx, "Popup nicht möglich: Berechtigung fehlt")
            return
        }
        removeNow()
        Glass.refresh(ctx)
        val wm = (if (fromA11y) context else ctx).getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val windowType: Int =
            if (fromA11y) WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY else WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY

        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(ctx.dp(8), ctx.dp(16), ctx.dp(8), ctx.dp(16))
            background = LiquidGlassDrawable(ctx.dp(32).toFloat(), Glass.POPUP, ctx.dp(1).toFloat())
            elevation = ctx.dp(14).toFloat()
        }

        // Kopf: was ist es (groß) · Adresse · Uhrzeit + Schließen
        // ✕ liegt über der Ecke, damit die Kacheln die volle Breite nutzen
        val header = FrameLayout(ctx).apply {
            setPadding(ctx.dp(12), 0, ctx.dp(12), 0)
            clipToPadding = false
            clipChildren = false
        }
        header.addView(ResultView.header(ctx, result, 46), FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT
        ))
        header.addView(TextView(ctx).apply {
            text = "✕"
            textSize = 15f
            setTextColor(Glass.TEXT)
            gravity = Gravity.CENTER
            background = Glass.ripple(ctx, 18, 0x40FFFFFF,
                LiquidGlassDrawable(ctx.dp(18).toFloat(), Glass.BUTTON2, ctx.dp(1).toFloat()))
            contentDescription = "Schließen"
            setOnClickListener { hide(ctx, "✕ gedrückt") }
            Glass.pressEffect(this, 0.88f)
        }, FrameLayout.LayoutParams(ctx.dp(36), ctx.dp(36), Gravity.TOP or Gravity.END))
        box.addView(header)

        // Kopf nach oben wischen -> Popup wegwischen; loslassen ohne genug Weg -> federt zurück
        var downY = 0f
        var dragging = false
        header.setOnTouchListener { _, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downY = ev.rawY
                    dragging = true
                    restartTimer()
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (dragging) {
                        val dy = (ev.rawY - downY).coerceAtMost(0f)
                        box.translationY = dy
                        box.alpha = (1f + dy / ctx.dp(220)).coerceIn(0.3f, 1f)
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    dragging = false
                    if (box.translationY < -ctx.dp(50)) {
                        hide(ctx, "weggewischt")
                    } else {
                        box.animate().translationY(0f).alpha(1f).setDuration(420)
                            .setInterpolator(OvershootInterpolator(2f)).start()
                    }
                    true
                }
                else -> false
            }
        }

        // Liste, scrollbar bis ca. 55 % der Bildschirmhöhe
        val maxH = (ctx.resources.displayMetrics.heightPixels * 0.55).toInt()
        val scroll = MaxHeightScrollView(ctx, maxH).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            setPadding(ctx.dp(12), 0, ctx.dp(12), 0)
            clipToPadding = false
            clipChildren = false
            addView(ResultView.body(ctx, result))
            setOnTouchListener { _, ev ->
                if (ev.action == MotionEvent.ACTION_DOWN) restartTimer()
                false
            }
        }
        box.addView(scroll, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ))

        // Tippen außerhalb -> schließen, aber erst nach 4 Sekunden:
        // sonst schließt das Antippen von Uber/Mystro (z. B. Annehmen) das Popup sofort wieder.
        box.setOnTouchListener { _, ev ->
            if (ev.action == MotionEvent.ACTION_OUTSIDE &&
                System.currentTimeMillis() - shownAt > OUTSIDE_GRACE_MS) {
                hide(ctx, "Tippen daneben")
            }
            false
        }

        val params = WindowManager.LayoutParams(
            ctx.resources.displayMetrics.widthPixels - ctx.dp(20),
            WindowManager.LayoutParams.WRAP_CONTENT,
            windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = ctx.dp(40)
        }
        try {
            Fonts.applyTree(box)
            wm.addView(box, params)
        } catch (e: Exception) {
            status(ctx, "Popup-Fehler: ${e.javaClass.simpleName} ${e.message ?: ""}")
            EventLog.add(ctx, "Popup-FEHLER: ${e.javaClass.simpleName} ${e.message ?: ""}")
            return
        }
        current = box
        currentWm = wm
        shownAt = System.currentTimeMillis()
        shownTitle = result.headline ?: result.title
        status(ctx, (if (fromA11y) "Popup vom Leser angezeigt" else "Popup angezeigt") + ": " + result.title)
        EventLog.add(ctx, "Popup gezeigt: ${result.headline ?: result.title}")

        // federnd von oben hereingleiten (wie eine iPhone-Mitteilung)
        box.pivotX = ctx.resources.displayMetrics.widthPixels / 2f
        box.pivotY = 0f
        box.alpha = 0f
        box.translationY = -ctx.dp(44).toFloat()
        box.scaleX = 0.92f
        box.scaleY = 0.92f
        box.animate().alpha(1f).translationY(0f).scaleX(1f).scaleY(1f).setDuration(520)
            .setInterpolator(OvershootInterpolator(1.1f)).start()
        restartTimer()
    }

    private var currentWm: WindowManager? = null

    /** Für „Was hat der Leser gesehen?“: ob das letzte Popup wirklich erschienen ist */
    private fun status(ctx: Context, msg: String) {
        val t = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.GERMAN).format(java.util.Date())
        ctx.getSharedPreferences("einstellungen", Context.MODE_PRIVATE).edit()
            .putString("popup_status", "$t – $msg").apply()
    }

    private fun restartTimer() {
        handler.removeCallbacks(autoHide)
        handler.postDelayed(autoHide, showMs)
    }

    /** Mit Animation ausblenden */
    fun hide(context: Context, reason: String = "geschlossen") {
        handler.removeCallbacks(autoHide)
        val v = current ?: return
        current = null
        val secs = (System.currentTimeMillis() - shownAt) / 1000.0
        EventLog.add(context.applicationContext,
            "Popup zu ($reason) nach ${String.format(java.util.Locale.GERMAN, "%.1f", secs)} s: $shownTitle")
        val wm = currentWm ?: (context.applicationContext.getSystemService(Context.WINDOW_SERVICE) as WindowManager)
        v.animate().alpha(0f).translationY(v.translationY - v.context.dp(36))
            .scaleX(0.95f).scaleY(0.95f).setDuration(220)
            .setInterpolator(AccelerateInterpolator())
            .withEndAction { try { wm.removeView(v) } catch (_: Exception) { } }
            .start()
    }

    /** Sofort entfernen (wenn gleich ein neues Popup kommt) */
    private fun removeNow() {
        handler.removeCallbacks(autoHide)
        val v = current ?: return
        current = null
        try {
            currentWm?.removeView(v)
        } catch (_: Exception) {
        }
    }
}
