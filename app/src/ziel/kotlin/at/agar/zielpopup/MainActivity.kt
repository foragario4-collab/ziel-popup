package at.agar.zielpopup

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.drawable.InsetDrawable
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/** Hauptseite: Ziel prüfen · Zuletzt geprüft · Einstellungen */
class MainActivity : Activity() {

    private val worker = Executors.newSingleThreadExecutor()

    private lateinit var input: EditText
    private lateinit var resultBox: LinearLayout
    private lateinit var statusBox: LinearLayout
    private lateinit var displayBox: LinearLayout
    private var lastResult: AnalysisResult? = null
    private lateinit var historyBox: LinearLayout
    private lateinit var settingsBox: LinearLayout

    private val accent = Glass.ACCENT

    // ---------------------------------------------------------------- Aufbau

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Glass.refresh(this)
        OsmClient.init(applicationContext)
        GoogleClient.init(applicationContext)

        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility =
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                    (if (Glass.isDark) 0 else View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR)

        val frame = FrameLayout(this)
        buildBackdrop(frame)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(56))
        }

        // Kopf
        root.addView(Glass.label(this, "Ziel", 36f, Glass.TEXT, bold = true).apply { letterSpacing = -0.02f })
        root.addView(Glass.label(this, "Was ist am Fahrtziel?", 16f), lp(dp(4)))
        // Status: feste Box, eine Zeile pro Status – nichts zum Seitwärts-Wischen
        statusBox = card(6)
        root.addView(statusBox, lp(dp(16)))

        // Ziel prüfen
        root.addView(sectionTitle("Ziel prüfen"), lp(dp(24)))
        val searchCard = card(18)
        input = Glass.input(this, "Adresse oder Gasse", single = true).apply {
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                    runCheck(); true
                } else false
            }
        }
        searchCard.addView(input, lp(0))
        searchCard.addView(Glass.button(this, "Prüfen", primary = true) { runCheck() }, lp(dp(12)))
        resultBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false // runde Markierung darf über den Rand der Zeile hinaus
            visibility = View.GONE
        }
        searchCard.addView(resultBox, lp(dp(16)))
        root.addView(searchCard, lp(dp(8)))

        // Taxameter-Rechner (Wiener Taxitarif)
        root.addView(sectionTitle("Taxameter-Rechner"), lp(dp(24)))
        root.addView(buildFareCard(), lp(dp(8)))

        // Zuletzt geprüft
        root.addView(sectionTitle("Zuletzt geprüft"), lp(dp(24)))
        historyBox = card(6)
        root.addView(historyBox, lp(dp(8)))

        // Darstellung: automatisch / dunkel / hell
        root.addView(sectionTitle("Darstellung"), lp(dp(24)))
        val themeBox = card(14)
        themeBox.addView(GlassSegmented(this, listOf("Automatisch", "Dunkel", "Hell"), Prefs.theme(this)) { i ->
            Prefs.setTheme(this@MainActivity, i)
            OverlayPopup.hide(this@MainActivity, "Darstellung geändert")
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ recreate() }, 280L)
        }, lp(0))
        themeBox.addView(Glass.label(this, "Automatisch = wie am Handy eingestellt · gilt auch für das Popup", 12.5f).apply {
            setPadding(dp(4), dp(10), 0, 0)
        })
        root.addView(themeBox, lp(dp(8)))

        // Anzeige im Popup: Sortieren, Filter, Umkreis, Kategorien
        root.addView(sectionTitle("Anzeige im Popup"), lp(dp(24)))
        displayBox = card(6)
        root.addView(displayBox, lp(dp(8)))
        buildDisplaySettings()

        // Einstellungen
        root.addView(sectionTitle("Einstellungen"), lp(dp(24)))
        settingsBox = card(6)
        root.addView(settingsBox, lp(dp(8)))

        // Fußzeile
        root.addView(Glass.label(
            this, "Version ${appVersion()}\nDaten: Stadt Wien · OpenStreetMap · optional Google", 12f
        ).apply { gravity = Gravity.CENTER }, lp(dp(28)))

        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            isVerticalFadingEdgeEnabled = true // Inhalt blendet am Rand weich aus
            setFadingEdgeLength(dp(20))
            addView(root)
        }
        // Inhalt beginnt unter der Statusleiste: beim Scrollen läuft kein Text mehr in die Uhr
        @Suppress("DEPRECATION")
        scroll.setOnApplyWindowInsetsListener { v, insets ->
            val p = v.layoutParams as FrameLayout.LayoutParams
            if (p.topMargin != insets.systemWindowInsetTop) {
                p.topMargin = insets.systemWindowInsetTop
                v.layoutParams = p
            }
            root.setPadding(dp(20), dp(16), dp(20), dp(24) + insets.systemWindowInsetBottom)
            insets
        }
        frame.addView(scroll, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
        ))
        setContentView(frame)
        // Google Sans für alle Texte – auch für später eingefügte Zeilen
        Fonts.applyTree(frame)
        frame.viewTreeObserver.addOnGlobalLayoutListener { Fonts.applyTree(frame) }
        enableRealBlur(frame)
        animateIn(root)
    }

    /** Beim Öffnen: Abschnitte gleiten nacheinander weich von unten herein */
    private fun animateIn(root: LinearLayout) {
        for (i in 0 until root.childCount) {
            val v = root.getChildAt(i)
            v.alpha = 0f
            v.translationY = dp(22).toFloat()
            v.animate().alpha(1f).translationY(0f)
                .setStartDelay(40L * i).setDuration(520)
                .setInterpolator(DecelerateInterpolator(2f)).start()
        }
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
        refreshHistory()
        refreshSettings()
        if (UpdateManager.dueForAutoCheck(this)) checkUpdates(manual = false)
    }

    override fun onDestroy() {
        super.onDestroy()
        worker.shutdown()
    }

    // ---------------------------------------------------------------- Ziel prüfen

    private fun runCheck() {
        val text = input.text.toString().trim()
        if (text.isEmpty()) return
        hideKeyboard()
        haptic(input)
        resultBox.visibility = View.VISIBLE
        resultBox.removeAllViews()
        resultBox.addView(loadingRow())
        OverlayPopup.show(this, AnalysisResult("🔎 Suche läuft …", notes = listOf(text)))
        val key = Prefs.activeKey(this)
        val radius = Prefs.radius(this)
        worker.execute {
            val result = try {
                Enrich.apply(this, Analyzer.analyze(text, key, radius), null)
            } catch (e: Exception) {
                AnalysisResult(
                    "⚠️ Fehler bei der Suche",
                    notes = listOf("${e.message ?: "Unbekannter Fehler"} – ist das Internet an?")
                )
            }
            History.add(this, text, result, "Manuell")
            runOnUiThread {
                if (isFinishing) return@runOnUiThread
                showResult(result)
                OverlayPopup.show(this, result)
                refreshHistory()
                refreshSettings()
            }
        }
    }

    private fun loadingRow(): View = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        addView(ProgressBar(this@MainActivity, null, android.R.attr.progressBarStyleSmall).apply {
            indeterminateTintList = ColorStateList.valueOf(accent)
        })
        addView(Glass.label(this@MainActivity, "Suche läuft …", 15f), LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { leftMargin = dp(10) })
    }

    // ---------------------------------------------------------------- Status oben

    private fun refreshStatus() {
        statusBox.removeAllViews()
        val mOn = mystroEnabled()
        val running = MystroReaderService.instance != null
        val (mText, mColor) = when {
            mOn && running -> "Läuft" to Glass.GREEN
            mOn -> "Hängt – aus & ein schalten" to Glass.ORANGE
            else -> "Aus" to Glass.ORANGE
        }
        statusRow("Mystro-Leser", mText, mColor) { openAccessibility() }
        statusBox.addView(separator())
        val oOk = overlayOk()
        statusRow("Popup", if (oOk) "Erlaubt" else "Erlauben", if (oOk) Glass.GREEN else Glass.ORANGE) { openOverlay() }
        statusBox.addView(separator())
        when {
            Prefs.rawKey(this) == null -> statusRow("Google", "Nur OpenStreetMap", Glass.GREY, null)
            Prefs.googleOn(this) -> statusRow("Google", "An", Glass.GREEN, null)
            else -> statusRow("Google", "Pausiert", Glass.ORANGE, null)
        }
        UpdateManager.knownUpdate(this)?.let { upd ->
            statusBox.addView(separator())
            statusRow("Update", "Build ${upd.build} verfügbar", Glass.GREEN) { updateDialog(upd) }
        }
    }

    /** Eine Status-Zeile: LED · Name · Zustand (in der LED-Farbe) */
    private fun statusRow(name: String, state: String, color: Int, onClick: (() -> Unit)?) {
        val r = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(48)
            setPadding(0, dp(10), 0, dp(10))
        }
        r.addView(Glass.dot(this, color, 12), LinearLayout.LayoutParams(dp(12), dp(12)).apply { rightMargin = dp(14) })
        r.addView(Glass.label(this, name, 16f, Glass.TEXT), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        r.addView(Glass.label(this, if (onClick != null) "$state  ›" else state, 15f, color))
        if (onClick != null) {
            r.isClickable = true
            r.background = Glass.ripple(this, 22)
            r.setOnClickListener { haptic(it); onClick() }
            Glass.pressEffect(r, 0.98f)
        }
        Glass.bleed(this, r, 12)
        statusBox.addView(r)
    }

    // ---------------------------------------------------------------- Ergebnis in der App

    private fun showResult(result: AnalysisResult) {
        lastResult = result
        resultBox.removeAllViews()
        resultBox.addView(ResultView.header(this, result), lp(0))
        resultBox.addView(ResultView.body(this, result), lp(dp(2)))
        Fonts.applyTree(resultBox)
        resultBox.alpha = 0f
        resultBox.translationY = dp(12).toFloat()
        resultBox.animate().alpha(1f).translationY(0f).setDuration(420)
            .setInterpolator(DecelerateInterpolator(2f)).start()
    }

    /** Nach einer Änderung in "Anzeige im Popup" das letzte Ergebnis neu zeichnen */
    private fun redrawResult() {
        lastResult?.let { if (resultBox.visibility == View.VISIBLE) showResult(it) }
    }

    // ---------------------------------------------------------------- Anzeige im Popup

    private fun buildDisplaySettings() {
        displayBox.removeAllViews()

        // Sortieren
        displayBox.addView(Glass.label(this, "Sortieren nach", 13f).apply { setPadding(0, dp(12), 0, dp(8)) })
        val openFirst = Prefs.openFirst(this)
        displayBox.addView(GlassSegmented(this, listOf("Nähe", "Geöffnet zuerst"), if (openFirst) 1 else 0) { i ->
            Prefs.setOpenFirst(this, i == 1); redrawResult()
        }, lp(0))
        displayBox.addView(Glass.label(this, "„Geöffnet zuerst“ = offene Orte oben, danach nach Nähe", 12.5f).apply {
            setPadding(dp(2), dp(8), 0, dp(12))
        })
        displayBox.addView(separator())

        // Filter
        displayBox.addView(row("Nur geöffnete anzeigen", null, switch(Prefs.onlyOpen(this)) { on ->
            Prefs.setOnlyOpen(this, on); redrawResult()
        }, onClick = null))
        displayBox.addView(separator())
        displayBox.addView(row("Unklare (weiß) anzeigen", "Orte ohne bekannte Öffnungszeiten", switch(Prefs.showUnknown(this)) { on ->
            Prefs.setShowUnknown(this, on); redrawResult()
        }, onClick = null))
        displayBox.addView(separator())

        // Moschee in der Nähe des Ziels
        displayBox.addView(row("🕌 Moschee in der Nähe", "Nächste Moschee vom Ziel aus", switch(Prefs.mosqueOn(this)) { on ->
            Prefs.setMosqueOn(this, on)
        }, onClick = null))
        val mosqueLine = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(4), 0, dp(12))
        }
        mosqueLine.addView(Glass.label(this, "Höchstens", 15f, Glass.TEXT))
        val minIn = Glass.input(this, "", single = true).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            gravity = Gravity.CENTER
            setText(Prefs.mosqueMinutes(this@MainActivity).toString())
            setSelection(text.length)
            addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: android.text.Editable?) {
                    s?.toString()?.toIntOrNull()?.takeIf { it > 0 }?.let { Prefs.setMosqueMinutes(this@MainActivity, it) }
                }
            })
        }
        mosqueLine.addView(minIn, LinearLayout.LayoutParams(dp(76), LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            leftMargin = dp(10); rightMargin = dp(10)
        })
        mosqueLine.addView(Glass.label(this, "Min.", 15f, Glass.TEXT),
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        displayBox.addView(mosqueLine)
        displayBox.addView(row("Zu Fuß rechnen", "Aus = mit dem Auto (Routenplanung)", switch(Prefs.mosqueWalk(this)) { on ->
            Prefs.setMosqueWalk(this, on)
        }, onClick = null))
        displayBox.addView(separator())

        // Umkreis
        fun radiusText(m: Int) = if (m <= 0) "Aus – nur Adresse" else "$m m"
        val radiusLabel = Glass.label(this, radiusText(Prefs.radius(this)), 16f, Glass.TEXT)
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(12), 0, 0)
        }
        head.addView(Glass.label(this, "Umkreis", 17f, Glass.TEXT), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        head.addView(radiusLabel)
        displayBox.addView(head)
        val step = 5
        displayBox.addView(SeekBar(this).apply {
            max = (Prefs.RADIUS_MAX - Prefs.RADIUS_MIN) / step
            progress = (Prefs.radius(this@MainActivity) - Prefs.RADIUS_MIN) / step
            progressTintList = ColorStateList.valueOf(accent)
            progressBackgroundTintList = ColorStateList.valueOf(Glass.ink(0x55FFFFFF))
            thumb = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.WHITE)
                setStroke(dp(1).coerceAtLeast(1), 0x33000000)
                setSize(dp(26), dp(26))
            }
            splitTrack = false
            setPadding(dp(4), dp(12), dp(4), dp(12))
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    radiusLabel.text = radiusText(Prefs.RADIUS_MIN + p * step)
                    if (fromUser) sb?.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {
                    Prefs.setRadius(this@MainActivity, Prefs.RADIUS_MIN + (sb?.progress ?: 0) * step)
                }
            })
        }, lp(0))
        displayBox.addView(Glass.label(this, "Ganz links = nur die Adresse, ohne Umgebung · gilt ab der nächsten Prüfung", 12.5f).apply { setPadding(0, 0, 0, dp(10)) })
        displayBox.addView(separator())

        // Kategorien, zwei Spalten
        displayBox.addView(Glass.label(this, "Kategorien", 13f).apply { setPadding(0, dp(12), 0, dp(4)) })
        val off = Prefs.catsOff(this)
        Cats.ALL.chunked(2).forEach { pair ->
            val line = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            pair.forEachIndexed { idx, c ->
                line.addView(GlassChip(this, "${c.emoji} ${c.label}", c.key !in off) { on ->
                    Prefs.setCatOn(this@MainActivity, c.key, on)
                    redrawResult()
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (idx == 1) leftMargin = dp(8)
                })
            }
            if (pair.size == 1) line.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f).apply { leftMargin = dp(8) })
            displayBox.addView(line, lp(dp(8)))
        }
        displayBox.addView(View(this), LinearLayout.LayoutParams(1, dp(8)))
    }

    private fun switch(checked: Boolean, onChange: (Boolean) -> Unit) = GlassSwitch(this).apply {
        setOn(checked)
        this.onChange = { on -> haptic(this); onChange(on) }
    }

    // ---------------------------------------------------------------- Verlauf

    private fun refreshHistory() {
        historyBox.removeAllViews()
        val items = History.all(this)
        if (items.isEmpty()) {
            historyBox.addView(Glass.label(this, "Noch keine Ziele geprüft.", 15f).apply {
                setPadding(0, dp(14), 0, dp(14))
            })
            return
        }
        items.forEachIndexed { i, h ->
            if (i > 0) historyBox.addView(separator())
            val sub = h.address + " · " + timeText(h.time) + (if (h.source == "Mystro") " · Mystro" else "")
            historyBox.addView(row(h.kind.ifEmpty { h.address }, sub, chevron()) {
                input.setText(h.input)
                runCheck()
            })
        }
        historyBox.addView(separator())
        historyBox.addView(row("Verlauf löschen", null, null, danger = true) {
            History.clear(this)
            refreshHistory()
        })
    }

    private fun timeText(t: Long): String {
        val then = Calendar.getInstance().apply { timeInMillis = t }
        val now = Calendar.getInstance()
        val sameDay = then.get(Calendar.YEAR) == now.get(Calendar.YEAR) &&
                then.get(Calendar.DAY_OF_YEAR) == now.get(Calendar.DAY_OF_YEAR)
        val fmt = if (sameDay) "HH:mm" else "dd.MM. HH:mm"
        return SimpleDateFormat(fmt, Locale.GERMAN).format(Date(t))
    }

    // ---------------------------------------------------------------- Einstellungen

    private fun refreshSettings() {
        settingsBox.removeAllViews()
        settingsBox.addView(row(
            "Mystro-Leser", "Liest das Fahrtziel automatisch aus Mystro",
            value(if (mystroEnabled()) "Ein" else "Aus")
        ) { openAccessibility() })
        settingsBox.addView(separator())
        settingsBox.addView(row(
            "Popup über anderen Apps", "Damit das Ergebnis über Uber erscheint",
            value(if (overlayOk()) "Erlaubt" else "Erlauben")
        ) { openOverlay() })
        settingsBox.addView(separator())

        val hasKey = Prefs.rawKey(this) != null
        val sw = GlassSwitch(this).apply {
            setOn(hasKey && Prefs.googleOn(this@MainActivity))
            isEnabled = hasKey
            onChange = { on ->
                haptic(this)
                Prefs.setGoogleOn(this@MainActivity, on)
                refreshStatus()
            }
        }
        settingsBox.addView(row(
            "Google Places",
            if (hasKey) "Mehr Lokale & Öffnungszeiten · aus = nur OpenStreetMap" else "Zuerst Schlüssel eintragen",
            sw, onClick = null
        ))
        settingsBox.addView(separator())
        settingsBox.addView(row(
            "Google-Schlüssel", if (hasKey) "Eingetragen" else "Nicht eingetragen", chevron()
        ) { keyDialog() })
        settingsBox.addView(separator())
        settingsBox.addView(row(
            "Google-Nutzung",
            "Heute ${GoogleClient.usedToday()} von ${GoogleClient.DAILY_LIMIT} · Monat ${GoogleClient.usedMonth()} von ca. 1.000 gratis",
            null, onClick = null
        ))
        settingsBox.addView(separator())
        settingsBox.addView(row("Verbindung testen", "Prüft alle Datenquellen", chevron()) { diagnoseDialog() })
        settingsBox.addView(separator())
        settingsBox.addView(row("Was hat der Leser gesehen?", "Zuletzt aus Mystro gelesener Text", chevron()) {
            readerDialog()
        })
        settingsBox.addView(separator())
        settingsBox.addView(row(
            "App-Update",
            "Installiert: Build ${UpdateManager.ownBuild(this).takeIf { it > 0 } ?: "–"} · neue Version von GitHub holen",
            chevron()
        ) { checkUpdates(manual = true) })
        settingsBox.addView(separator())
        settingsBox.addView(row("Schicht-Check", "Vor Schichtbeginn: prüft den echten Weg Leser → Popup", chevron()) {
            shiftCheck()
        })
        settingsBox.addView(separator())
        settingsBox.addView(row("Testfahrt simulieren", "Echte Mystro-Anfragen nachspielen – ohne online zu sein", chevron()) {
            simulateDialog()
        })
    }

    // ---------------------------------------------------------------- Testfahrten

    /** Texte genau so, wie Mystro sie bei echten Fahrten anzeigt (aus deinen Screenshots) */
    private val samples: List<Pair<String, List<String>>> = listOf(
        "REDROOF → Vienna Airport Terminal 1" to listOf(
            "Offline bleiben wenn die Fahrt endet", "UberX", "Carrie T", "4,45", "€-", "gesamtpreis",
            "€-", "€/Std.", "€-", "€/km", "1 Min. • 0,7 km", "REDROOF Vienna, Ob. Donaustraße 61, Wien",
            "Vienna Airport Terminal 1, Schwechat", "Karte", "Online gehen", "1794222222543"
        ),
        "Lilienbrunngasse 13 → Vienna Airport" to listOf(
            "Offline bleiben wenn die Fahrt endet", "UberX", "Hirokazu K", "5,00", "€-", "gesamtpreis",
            "€-", "€/Std.", "€-", "€/km", "1 Min.", "•", "0,3 km", "Lilienbrunngasse 13, Wien",
            "Vienna Airport, Schwechat", "Karte", "Online gehen"
        ),
        "Orpheum → Kellerberggasse 70" to listOf(
            "Karte zurücksetzen", "UberX", "Günter G", "4,73", "€-", "gesamtpreis", "€-", "€/Std.",
            "€-", "€/km", "2 Min. • 1,3 km", "Orpheum Wien GmbH, Orpheum, Steigenteschgasse 94B, Wien",
            "22 Min. • 24,4 km", "Kellerberggasse 70, Wien", "Karte", "Pausieren"
        )
    )

    // ---------------------------------------------------------------- Taxameter-Rechner

    /** km + Minuten eingeben -> Preis laut Wiener Taxameter (Tag und Nacht/Sonn-/Feiertag) */
    private fun buildFareCard(): LinearLayout {
        val c = card(18)
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val kmIn = Glass.input(this, "km", single = true).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            gravity = Gravity.CENTER
        }
        val minIn = Glass.input(this, "Minuten", single = true).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            gravity = Gravity.CENTER
        }
        row.addView(kmIn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(minIn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            leftMargin = dp(10)
        })
        c.addView(row, lp(0))
        val out = Glass.label(this, "", 16f, Glass.TEXT).apply { setLineSpacing(0f, 1.2f) }
        val hint = Glass.label(
            this,
            "Wiener Taxitarif (gültig ab 02.06.2023) · Weg und Zeit laufen gleichzeitig · " +
                    "Tag: werktags 6–23 Uhr · Nacht: 23–6 Uhr, Sonn- und Feiertage",
            12.5f
        )
        c.addView(out, lp(dp(14)))
        c.addView(hint, lp(dp(10)))

        fun update() {
            val km = kmIn.text.toString().replace(",", ".").toDoubleOrNull()
            val min = minIn.text.toString().toIntOrNull() ?: 0
            if (km == null || km <= 0) {
                out.text = "Strecke und Fahrzeit eingeben"
                out.setTextColor(Glass.TEXT_SOFT)
                return
            }
            val day = Taxameter.price(km, min, night = false)
            val night = Taxameter.price(km, min, night = true)
            val nowNight = Taxameter.isNightOrHoliday()
            val now = if (nowNight) night else day
            out.setTextColor(Glass.TEXT)
            out.text = "Jetzt (${if (nowNight) "Nacht/Sonn-/Feiertag" else "Tagtarif"}): ${Taxameter.euro(now)}\n" +
                    "Tagtarif: ${Taxameter.euro(day)}  ·  Nacht/Sonn-/Feiertag: ${Taxameter.euro(night)}\n" +
                    "Bei Bestellung +2 € → ${Taxameter.euro(now + 2.0)} · " +
                    "Preisband ±20 %: ${Taxameter.euro(now * 0.8)} – ${Taxameter.euro(now * 1.2)}"
        }
        val watcher = object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) { update() }
        }
        kmIn.addTextChangedListener(watcher)
        minIn.addTextChangedListener(watcher)
        update()
        return c
    }

    // ---------------------------------------------------------------- In-App-Update

    /** Fragt GitHub nach der neuesten Version. manual = true zeigt auch "Alles aktuell" bzw. Fehler an. */
    private fun checkUpdates(manual: Boolean) {
        val waiting = if (manual) dialog().setTitle("App-Update").setMessage("Suche nach neuer Version …").show().glassy() else null
        Thread {
            var release: UpdateManager.Release? = null
            var error: String? = null
            try {
                val rel = UpdateManager.fetchLatest()
                release = rel
                UpdateManager.rememberLatest(this, rel)
            } catch (e: Exception) {
                error = e.message ?: e.javaClass.simpleName
            }
            runOnUiThread {
                if (isFinishing) return@runOnUiThread
                waiting?.dismiss()
                refreshStatus()
                refreshSettings()
                val r = release
                val own = UpdateManager.ownBuild(this)
                if (r != null && r.build > own) {
                    if (manual) updateDialog(r)
                } else if (manual && r != null) {
                    dialog().setTitle("✅ App ist aktuell")
                        .setMessage("Installiert: Build ${if (own > 0) own else "–"}\nNeueste Version auf GitHub: Build ${r.build}")
                        .setPositiveButton("OK", null).show().glassy()
                } else if (manual) {
                    dialog().setTitle("Update-Prüfung fehlgeschlagen")
                        .setMessage(error ?: "Unbekannter Fehler")
                        .setPositiveButton("OK", null).show().glassy()
                }
            }
        }.start()
    }

    private fun updateDialog(r: UpdateManager.Release) {
        val own = UpdateManager.ownBuild(this)
        val size = if (r.sizeBytes > 0) " (%.1f MB)".format(Locale.GERMAN, r.sizeBytes / 1_000_000.0) else ""
        dialog()
            .setTitle("⬆️ Update verfügbar")
            .setMessage(
                "Neu: Build ${r.build}$size\nInstalliert: Build ${if (own > 0) own else "–"}\n\n" +
                        "Die App lädt das Update herunter, danach fragt Android einmal nach Bestätigung."
            )
            .setPositiveButton("Jetzt aktualisieren") { _, _ -> startUpdate(r) }
            .setNegativeButton("Später", null)
            .show().glassy()
    }

    private fun startUpdate(r: UpdateManager.Release) {
        // Android muss der App einmalig erlauben, Updates zu installieren
        if (Build.VERSION.SDK_INT >= 26 && !packageManager.canRequestPackageInstalls()) {
            dialog()
                .setTitle("Einmalige Erlaubnis nötig")
                .setMessage(
                    "Damit sich die App selbst aktualisieren kann, bitte im nächsten Fenster " +
                            "„Von dieser Quelle zulassen“ einschalten, zurückgehen und nochmal „Jetzt aktualisieren“ tippen."
                )
                .setPositiveButton("Zur Einstellung") { _, _ ->
                    startActivity(
                        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName"))
                    )
                }
                .setNegativeButton("Abbrechen", null)
                .show().glassy()
            return
        }
        val progress = dialog()
            .setTitle("Update wird geladen")
            .setMessage("0 %")
            .setCancelable(false)
            .show().glassy()
        Thread {
            try {
                val apk = UpdateManager.download(this, r) { pct ->
                    runOnUiThread { if (progress.isShowing) progress.setMessage("$pct %") }
                }
                runOnUiThread { if (progress.isShowing) progress.setMessage("Wird an Android übergeben …") }
                UpdateManager.install(this, apk)
                EventLog.add(this, "Update auf Build ${r.build} gestartet")
                runOnUiThread { if (progress.isShowing) progress.dismiss() }
            } catch (e: Exception) {
                EventLog.add(this, "Update-Download fehlgeschlagen: ${e.message ?: e.javaClass.simpleName}")
                runOnUiThread {
                    if (progress.isShowing) progress.dismiss()
                    if (!isFinishing) {
                        dialog().setTitle("Update fehlgeschlagen")
                            .setMessage(e.message ?: e.javaClass.simpleName)
                            .setPositiveButton("OK", null).show().glassy()
                    }
                }
            }
        }.start()
    }

    /**
     * Schicht-Check: schickt eine echte Mystro-Fahrt durch den LAUFENDEN Leser –
     * derselbe Weg wie im Auto (Erkennen → Suchen → Popup über anderen Apps).
     */
    private fun shiftCheck() {
        val svc = MystroReaderService.instance
        if (!mystroEnabled() || svc == null) {
            dialog()
                .setTitle("❌ Mystro-Leser läuft nicht")
                .setMessage(
                    if (mystroEnabled())
                        "Der Leser ist eingeschaltet, wurde von Android aber gestoppt.\n\n" +
                                "Bitte in den Bedienungshilfen „Ziel-Popup: Mystro-Leser“ AUS- und wieder EINschalten, " +
                                "dann den Schicht-Check wiederholen."
                    else
                        "Bitte in den Bedienungshilfen „Ziel-Popup: Mystro-Leser“ einschalten, " +
                                "dann den Schicht-Check wiederholen."
                )
                .setPositiveButton("Zu den Bedienungshilfen") { _, _ -> openAccessibility() }
                .setNegativeButton("Abbrechen", null)
                .show().glassy()
            return
        }
        dialog()
            .setTitle("Schicht-Check")
            .setMessage(
                "Die App geht gleich in den Hintergrund. Nach etwa 2 Sekunden muss oben ein Popup mit " +
                        "„Vienna Airport“ erscheinen – genau wie bei einer echten Fahrt.\n\n" +
                        "✅ Popup erscheint → alles bereit für die Schicht.\n" +
                        "❌ Kein Popup → App öffnen und unter „Was hat der Leser gesehen?“ ins Protokoll schauen."
            )
            .setPositiveButton("Starten") { _, _ ->
                EventLog.add(this, "Schicht-Check gestartet")
                moveTaskToBack(true)
                android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                    MystroReaderService.instance?.selfTest(samples[1].second)
                        ?: EventLog.add(applicationContext, "Schicht-Check: Leser nicht erreichbar")
                }, 1500L)
            }
            .setNegativeButton("Abbrechen", null)
            .show().glassy()
    }

    private fun simulateDialog() {
        // Ganz oben: die letzte ECHTE Fahrt, die der Leser in Mystro gesehen hat
        val p = Prefs.get(this)
        val realText = p.getString("last_trip_screen", null)
        val list = ArrayList<Pair<String, List<String>>>()
        if (realText != null) {
            val t = p.getLong("last_trip_time", 0L)
            val wann = SimpleDateFormat("dd.MM. HH:mm", Locale.GERMAN).format(Date(t))
            list.add("⭐ Letzte echte Mystro-Fahrt ($wann): ${p.getString("last_trip_label", "")}" to realText.split("\n"))
        }
        list.addAll(samples)
        val names = list.map { it.first }.toTypedArray()
        dialog()
            .setTitle("Testfahrt simulieren")
            .setItems(names) { _, which -> simulate(list[which].second) }
            .setNegativeButton("Abbrechen", null)
            .show().glassy()
    }

    /** Läuft exakt wie bei einer echten Fahrt: Ziel erkennen -> suchen -> Popup */
    private fun simulate(texts: List<String>) {
        // Läuft der Leser, geht der Test durch ihn – genau wie im Auto (Popup über anderen Apps)
        MystroReaderService.instance?.let { svc ->
            moveTaskToBack(true)
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ svc.selfTest(texts) }, 1200L)
            return
        }
        val dest = MystroParser.findDestination(texts)
        if (dest == null) {
            dialog().setTitle("Testfahrt").setMessage("Kein Ziel erkannt.").setPositiveButton("OK", null).show().glassy()
            return
        }
        val eta = MystroParser.findEtaMinutes(texts)
        OverlayPopup.show(this, AnalysisResult("🔎 Ziel: $dest"))
        val key = Prefs.activeKey(this)
        val radius = Prefs.radius(this)
        worker.execute {
            val res = try {
                Enrich.apply(this, Analyzer.analyze(dest, key, radius).copy(etaMin = eta), MystroParser.findTrip(texts))
            } catch (e: Exception) {
                AnalysisResult("⚠️ Fehler bei der Suche", notes = listOf(e.message ?: ""))
            }
            History.add(this, dest, res, "Test")
            runOnUiThread {
                if (isFinishing) return@runOnUiThread
                OverlayPopup.show(this, res)
                refreshHistory()
            }
        }
    }

    // ---------------------------------------------------------------- Dialoge

    private fun dialog() = AlertDialog.Builder(this, if (Glass.isDark) android.R.style.Theme_DeviceDefault_Dialog_Alert else android.R.style.Theme_DeviceDefault_Light_Dialog_Alert)

    /** Dialog im Glas-Look: dunkle Glasfläche, Knöpfe in der Akzentfarbe */
    private fun AlertDialog.glassy(): AlertDialog {
        window?.setBackgroundDrawable(InsetDrawable(
            GradientDrawable().apply {
                cornerRadius = dp(28).toFloat()
                setColor(Glass.DIALOG)
            }, dp(16)
        ))
        for (b in intArrayOf(AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEGATIVE, AlertDialog.BUTTON_NEUTRAL)) {
            getButton(b)?.setTextColor(accent)
        }
        Fonts.applyTree(window?.decorView)
        return this
    }

    private fun keyDialog() {
        val field = EditText(this).apply {
            setText(Prefs.rawKey(this@MainActivity) ?: "")
            hint = "AIza…"
            setSingleLine(true)
        }
        val box = FrameLayout(this).apply {
            setPadding(dp(22), dp(8), dp(22), 0)
            addView(field)
        }
        dialog()
            .setTitle("Google-Schlüssel")
            .setMessage("Wird nur auf diesem Handy gespeichert.")
            .setView(box)
            .setPositiveButton("Speichern") { _, _ ->
                Prefs.setKey(this, field.text.toString())
                if (Prefs.rawKey(this) != null) Prefs.setGoogleOn(this, true)
                refreshStatus(); refreshSettings()
            }
            .setNeutralButton("Löschen") { _, _ ->
                Prefs.setKey(this, null)
                refreshStatus(); refreshSettings()
            }
            .setNegativeButton("Abbrechen", null)
            .show().glassy()
    }

    private fun diagnoseDialog() {
        val d = dialog()
            .setTitle("Verbindung testen")
            .setMessage("Teste alle Datenquellen …")
            .setPositiveButton("OK", null)
            .show().glassy()
        val key = Prefs.activeKey(this)
        val hasRaw = Prefs.rawKey(this) != null
        worker.execute {
            val lines = try {
                val list = ArrayList(OsmClient.diagnose())
                if (key == null) {
                    list.add(if (hasRaw) "⏸ Google: pausiert" else "➖ Google: kein Schlüssel (nur OpenStreetMap)")
                } else {
                    list.add(
                        try {
                            val n = GoogleClient.nearby(key, 48.2085, 16.3731, 60.0).size
                            "✅ Google ($n Orte am Stephansplatz)"
                        } catch (e: Exception) {
                            "❌ ${e.message ?: "Google-Fehler"}"
                        }
                    )
                }
                list
            } catch (e: Exception) {
                listOf("Test abgebrochen: ${e.message ?: e.javaClass.simpleName}")
            }
            runOnUiThread {
                if (d.isShowing) d.setMessage(lines.joinToString("\n"))
                refreshSettings()
            }
        }
    }

    private fun readerDialog() {
        val p = Prefs.get(this)
        val t = p.getLong("last_read_time", 0L)
        val zeit = if (t == 0L) "noch nie" else java.text.SimpleDateFormat("dd.MM. HH:mm:ss", java.util.Locale.GERMAN).format(java.util.Date(t))
        val fmt = { x: Long ->
            if (x == 0L) "noch nie"
            else java.text.SimpleDateFormat("dd.MM. HH:mm:ss", java.util.Locale.GERMAN).format(java.util.Date(x))
        }
        val diag = "Leser gestartet: ${fmt(p.getLong("svc_connected", 0L))}\n" +
                "Letztes Ereignis: ${fmt(p.getLong("evt_time", 0L))}\n" +
                "Hinweis: ${p.getString("last_problem", null) ?: "–"}\n" +
                "Letztes Popup: ${p.getString("popup_status", null) ?: "noch keins"}\n\n" +
                "Protokoll (neueste oben):\n${EventLog.read(this)}\n\n" +
                "Zuletzt gesehene Apps:\n${p.getString("evt_apps", null) ?: "keine"}\n\n"
        val msg = diag + "Zuletzt gelesen: $zeit\n\nErkannte Zieladresse:\n" + (p.getString("last_dest", null) ?: "noch nichts") +
                "\n\nGelesener Text:\n" + (p.getString("last_screen", null) ?: "noch nichts gelesen")
        dialog().setTitle("Mystro-Leser").setMessage(msg).setPositiveButton("OK", null).show().glassy()
    }

    // ---------------------------------------------------------------- Bausteine

    private fun lp(top: Int) = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = top }

    private fun card(padV: Int): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        // Ohne diese zwei Zeilen schneidet Android die runde Markierung am Innenrand der Karte eckig ab
        clipToPadding = false
        clipChildren = false
        setPadding(dp(18), dp(padV), dp(18), dp(padV))
        background = GradientDrawable().apply {
            cornerRadius = dp(28).toFloat()
            setColor(Glass.CARD)
        }
    }

    private fun sectionTitle(s: String) = Glass.label(this, s, 14f, Glass.ACCENT).apply {
        typeface = Fonts.medium(this@MainActivity)
        letterSpacing = 0.01f
        setPadding(dp(8), 0, 0, 0)
    }

    private fun separator() = View(this).apply {
        background = ColorDrawable(Glass.ink(0x14FFFFFF))
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1)
    }

    private fun chevron() = Glass.label(this, "›", 24f)

    private fun value(s: String) = Glass.label(this, "$s  ›", 16f)

    private fun row(
        title: String,
        subtitle: String?,
        trailing: View?,
        danger: Boolean = false,
        onClick: (() -> Unit)?
    ): LinearLayout {
        val r = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(50)
            setPadding(0, dp(10), 0, dp(10))
        }
        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(Glass.label(this, title, 17f, if (danger) Glass.DANGER else Glass.TEXT))
        if (subtitle != null) texts.addView(Glass.label(this, subtitle, 13f), lp(dp(2)))
        r.addView(texts, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        if (trailing != null) {
            r.addView(trailing, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { leftMargin = dp(12) })
        }
        if (onClick != null) {
            r.isClickable = true
            r.background = Glass.ripple(this, 22)
            r.setOnClickListener { haptic(it); onClick() }
            Glass.pressEffect(r, 0.98f)
        }
        Glass.bleed(this, r, 12)
        return r
    }

    private fun haptic(v: View) {
        v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
    }

    private fun hideKeyboard() {
        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(input.windowToken, 0)
        input.clearFocus()
    }

    // ---------------------------------------------------------------- Hintergrund

    private fun buildBackdrop(frame: FrameLayout) {
        frame.background = Glass.backdrop()
        // nur ein zarter blauer Schimmer oben – ruhig und modern
        val blobs = listOf(
            Triple(Glass.BLOB, 520, Pair(-120, -220))
        )
        for ((color, size, pos) in blobs) {
            val b = Glass.blob(this, color, size)
            b.translationX = dp(pos.first).toFloat()
            b.translationY = dp(pos.second).toFloat()
            frame.addView(b)
        }
    }

    /** Ab Android 12: der Handy-Hintergrund scheint verschwommen durch (echtes Glas) */
    private fun enableRealBlur(frame: FrameLayout) {
        if (Build.VERSION.SDK_INT < 31) return
        val wm = getSystemService(WindowManager::class.java) ?: return
        if (!wm.isCrossWindowBlurEnabled) return
        window.setBackgroundBlurRadius(dp(70))
        frame.background = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            if (Glass.isDark) intArrayOf(0xE6101114.toInt(), 0xE00E0F12.toInt(), 0xEB0B0C0E.toInt())
            else intArrayOf(0xE6F6F7FA.toInt(), 0xE0F1F3F7.toInt(), 0xEBEDEFF3.toInt())
        )
    }

    // ---------------------------------------------------------------- System

    private fun mystroEnabled(): Boolean {
        val list = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            ?: return false
        return list.contains("$packageName/")
    }

    private fun overlayOk() = Settings.canDrawOverlays(this)

    private fun openAccessibility() {
        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    }

    private fun openOverlay() {
        startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
    }

    @Suppress("DEPRECATION")
    private fun appVersion(): String = try {
        (packageManager.getPackageInfo(packageName, 0).versionName ?: "?") +
                UpdateManager.ownBuild(this).let { if (it > 0) " · Build $it" else "" }
    } catch (e: Exception) {
        "?"
    }
}
