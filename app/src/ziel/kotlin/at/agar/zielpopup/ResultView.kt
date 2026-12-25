package at.agar.zielpopup

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.RippleDrawable
import android.net.Uri
import android.widget.Toast
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Zeichnet ein Ergebnis – gleich im Popup und in der App.
 *  Kopf:  was ist es (groß) · Adresse · Uhrzeit
 *  Liste: LED links · Kategorie · Name + Meter · Öffnungszeiten · Trennstrich
 * Sortieren und Filtern nach den Einstellungen passiert hier.
 */
object ResultView {
    private const val MAX_ROWS = 60

    // ---------------------------------------------------------------- Kopf

    fun header(ctx: Context, r: AnalysisResult): LinearLayout {
        val box = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }

        // Bezirk als kleine Glas-Kapsel über allem
        if (r.headline != null) r.district?.let { d -> box.addView(pill(ctx, d), wrap(ctx, 0)) }

        box.addView(TextView(ctx).apply {
            text = r.headline ?: r.title
            textSize = 22f
            setTextColor(Glass.TEXT)
            typeface = Fonts.bold(context)
            letterSpacing = -0.01f
            setLineSpacing(0f, 1.05f)
            setPadding(0, if (r.headline != null && r.district != null) ctx.dp(8) else 0, 0, 0)
        })
        if (r.headline == null) return box

        if (r.title.isNotBlank()) {
            // Adresse antippen -> in Google Maps suchen
            val addrText = r.title.replace(Regex("""^[^\p{L}\p{N}]+"""), "").trim()
            box.addView(small(ctx, "$addrText  ›", 14.5f, Glass.TEXT_SOFT, 0).apply {
                isClickable = true
                setPadding(0, ctx.dp(5), 0, ctx.dp(5))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = ctx.dp(1) }
                Glass.bleed(ctx, this, 8)
                background = Glass.ripple(ctx, 12, 0x33FFFFFF)
                contentDescription = "$addrText in Google Maps öffnen"
                setOnClickListener { openMaps(ctx, addrText) }
            })
        }

        // Kacheln: Ankunft | Taxameter
        val tiles = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            isBaselineAligned = false
        }
        val fmt = SimpleDateFormat("HH:mm", Locale.GERMAN)
        val eta = r.etaMin
        val timeTile = if (eta != null && eta > 0)
            tile(ctx, "ANKUNFT", fmt.format(Date(r.time + eta * 60_000L)), "in $eta Min.", null)
        else tile(ctx, "GEPRÜFT", fmt.format(Date(r.time)), null, null)
        tiles.addView(timeTile, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
        r.fare?.let { f ->
            tiles.addView(tile(ctx, "TAXAMETER", f, r.fareDetail, r.fareBand),
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1.35f).apply {
                    leftMargin = ctx.dp(8)
                })
        }
        box.addView(tiles, lp(ctx, 12))

        // Nächste Moschee
        r.mosqueName?.let { name ->
            box.addView(mosqueTile(ctx, name, r.mosqueDetail, r.mosqueQuery), lp(ctx, 8))
        }
        return box
    }

    /** Kleine Glas-Kapsel, z. B. "2. Bezirk · Leopoldstadt" */
    private fun pill(ctx: Context, s: String) = TextView(ctx).apply {
        text = s
        textSize = 12.5f
        setTextColor(Glass.TEXT)
        typeface = Fonts.medium(context)
        letterSpacing = 0.02f
        setPadding(ctx.dp(11), ctx.dp(4), ctx.dp(11), ctx.dp(5))
        background = android.graphics.drawable.GradientDrawable().apply { cornerRadius = ctx.dp(14).toFloat(); setColor(0xFF243A5E.toInt()) }
    }

    /** Glas-Kachel: kleiner Titel in Großbuchstaben, großer Wert, Zusatzzeilen */
    private fun tile(ctx: Context, caption: String, value: String, sub: String?, sub2: String?) =
        LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(ctx.dp(12), ctx.dp(9), ctx.dp(12), ctx.dp(10))
            background = android.graphics.drawable.GradientDrawable().apply { cornerRadius = ctx.dp(20).toFloat(); setColor(0xFF262931.toInt()) }
            addView(TextView(ctx).apply {
                text = caption
                textSize = 11f
                letterSpacing = 0.06f
                setTextColor(Glass.TEXT_SOFT)
                typeface = Fonts.medium(context)
            })
            addView(TextView(ctx).apply {
                text = value
                textSize = 19f
                setTextColor(Glass.TEXT)
                typeface = Fonts.bold(context)
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                setPadding(0, ctx.dp(1), 0, 0)
            })
            sub?.let { addView(small(ctx, it, 12f, Glass.TEXT_SOFT, 1).apply { maxLines = 2 }) }
            sub2?.let { addView(small(ctx, it, 11.5f, 0x80FFFFFF.toInt(), 2).apply { maxLines = 2 }) }
        }

    /** Moschee-Kachel: antippen öffnet die Moschee in Google Maps */
    private fun mosqueTile(ctx: Context, name: String, detail: String?, query: String?) =
        LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(ctx.dp(12), ctx.dp(10), ctx.dp(12), ctx.dp(10))
            val found = query != null
            background = Glass.ripple(ctx, 20, 0x33FFFFFF,
                android.graphics.drawable.GradientDrawable().apply { cornerRadius = ctx.dp(20).toFloat(); setColor(if (found) 0xFF1D3B2B.toInt() else 0xFF262931.toInt()) }
            )
            addView(TextView(ctx).apply { text = "🕌"; textSize = 20f })
            val texts = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            texts.addView(TextView(ctx).apply {
                text = name
                textSize = 15f
                setTextColor(if (found) Glass.TEXT else Glass.TEXT_SOFT)
                typeface = Fonts.medium(context)
                maxLines = 2
                ellipsize = android.text.TextUtils.TruncateAt.END
            })
            detail?.let { texts.addView(small(ctx, it, 12.5f, Glass.TEXT_SOFT, 1)) }
            addView(texts, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                leftMargin = ctx.dp(10)
            })
            if (found) {
                addView(TextView(ctx).apply { text = "›"; textSize = 20f; setTextColor(Glass.TEXT_SOFT) })
                isClickable = true
                contentDescription = "$name in Google Maps öffnen"
                setOnClickListener { openMaps(ctx, query!!) }
                Glass.pressEffect(this, 0.97f)
            }
        }

    private fun wrap(ctx: Context, topDp: Int) = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = ctx.dp(topDp) }

    /** Öffnet die Adresse in Google Maps (Browser oder Maps-App) */
    fun openMaps(ctx: Context, address: String) {
        val isCoord = Regex("""^-?\d+\.\d+,-?\d+\.\d+$""").matches(address)
        val q = if (isCoord || address.contains("Wien", ignoreCase = true)) address else "$address, Wien"
        val url = "https://www.google.com/maps/search/?api=1&query=" + Uri.encode(q)
        try {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            OverlayPopup.hide(ctx, "Karte geöffnet")
        } catch (e: Exception) {
            Toast.makeText(ctx, "Kein Browser gefunden", Toast.LENGTH_SHORT).show()
        }
    }

    private fun timeText(r: AnalysisResult): String {
        val fmt = SimpleDateFormat("HH:mm", Locale.GERMAN)
        val eta = r.etaMin
        return if (eta != null && eta > 0) {
            "Ankunft ca. ${fmt.format(Date(r.time + eta * 60_000L))} · in $eta Min."
        } else {
            "Geprüft ${fmt.format(Date(r.time))}"
        }
    }

    // ---------------------------------------------------------------- Liste

    private const val BLEED = "bleed"

    /** Liste; antippbare Zeilen werden über den Rand gezogen, damit die runde Markierung die ganze Breite füllt */
    fun body(ctx: Context, r: AnalysisResult): LinearLayout {
        val list = bodyInner(ctx, r)
        for (i in 0 until list.childCount) {
            val c = list.getChildAt(i)
            if (c.tag == BLEED) {
                (c.layoutParams as? android.view.ViewGroup.MarginLayoutParams)?.let {
                    it.leftMargin -= ctx.dp(8)
                    it.rightMargin -= ctx.dp(8)
                    c.layoutParams = it
                }
            }
        }
        return list
    }

    private fun bodyInner(ctx: Context, r: AnalysisResult): LinearLayout {
        val list = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        // Adresse des Ziels ohne Symbol – für die Google-Suche beim Antippen
        val addr = r.title.replace(Regex("""^[^\p{L}\p{N}]+"""), "").trim()

        // Betriebe genau an der Adresse: der erste ist schon oben groß genannt -> nur Status
        r.exact.forEachIndexed { i, row ->
            if (i == 0) {
                list.addView(statusOnly(ctx, row, addr), lp(ctx, 10))
            } else {
                list.addView(line(ctx, 0x26FFFFFF), thin(ctx, 10))
                list.addView(rowView(ctx, row, null, addr), lp(ctx, 0))
            }
        }

        // Suche läuft, Fehler, Adresse nicht erkannt: nur Hinweise, keine Liste
        if (r.headline == null || r.headline.startsWith("❓")) {
            for (n in r.notes) list.addView(small(ctx, n, 14f, Glass.TEXT_SOFT, 6))
            return list
        }

        // Umkreis 0: nur die Adresse selbst – kein Umgebungs-Abschnitt
        if (!r.streetMode && r.radius <= 0) {
            for (n in r.notes) list.addView(small(ctx, n, 13f, Glass.TEXT_SOFT, 8))
            return list
        }

        val (shown, hidden) = visible(ctx, r)

        // kräftiger Strich zwischen Kopf und Liste
        list.addView(line(ctx, 0x4DFFFFFF), LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, ctx.dp(2).coerceAtLeast(2)
        ).apply { topMargin = ctx.dp(12) })

        val section = if (r.streetMode) "In der Gasse · ${shown.size} Orte" else "In der Nähe · bis ${r.radius} m"
        list.addView(small(ctx, section.uppercase(), 12f, Glass.TEXT_SOFT, 10).apply { letterSpacing = 0.08f })

        when {
            r.nearby.isEmpty() -> list.addView(small(ctx,
                if (r.streetMode) "Wohngegend – keine Lokale in der Gasse gefunden" else "Nichts im Umkreis von ${r.radius} m",
                15f, Glass.TEXT_SOFT, 8))
            shown.isEmpty() -> list.addView(small(ctx,
                "Alle ${r.nearby.size} Orte sind durch deine Filter ausgeblendet", 15f, Glass.TEXT_SOFT, 8))
            else -> shown.take(MAX_ROWS).forEachIndexed { i, row ->
                if (i > 0) list.addView(line(ctx, 0x33FFFFFF), thin(ctx, 0))
                list.addView(rowView(ctx, row, where(row, r.streetMode), addr), lp(ctx, 0))
            }
        }
        val extra = (shown.size - MAX_ROWS).coerceAtLeast(0)
        if (extra > 0) list.addView(small(ctx, "+ $extra weitere", 13f, Glass.TEXT_SOFT, 6))
        if (hidden > 0 && shown.isNotEmpty()) {
            list.addView(small(ctx, "$hidden ausgeblendet durch Filter", 12.5f, Glass.TEXT_SOFT, 8))
        }
        for (n in r.notes) list.addView(small(ctx, n, 13f, Glass.TEXT_SOFT, 8))
        return list
    }

    /** Filter + Sortierung aus den Einstellungen; liefert (angezeigt, Anzahl ausgeblendet) */
    fun visible(ctx: Context, r: AnalysisResult): Pair<List<PlaceRow>, Int> {
        val off = Prefs.catsOff(ctx)
        val onlyOpen = Prefs.onlyOpen(ctx)
        val showUnknown = Prefs.showUnknown(ctx)
        val filtered = r.nearby.filter { row ->
            (row.catKey == null || row.catKey !in off) && when (row.state) {
                OpenState.OPEN -> true
                OpenState.UNKNOWN -> showUnknown
                OpenState.CLOSED -> !onlyOpen
            }
        }
        val near: Comparator<PlaceRow> = if (r.streetMode) {
            compareBy<PlaceRow>({ houseNum(it.houseNo) }, { it.name.lowercase() })
        } else {
            compareBy<PlaceRow> { it.dist ?: Int.MAX_VALUE }
        }
        val sorted = if (Prefs.openFirst(ctx)) {
            filtered.sortedWith(compareBy<PlaceRow> { stateRank(it.state) }.then(near))
        } else {
            filtered.sortedWith(near)
        }
        return sorted to (r.nearby.size - filtered.size)
    }

    private fun stateRank(s: OpenState) = when (s) {
        OpenState.OPEN -> 0
        OpenState.UNKNOWN -> 1
        OpenState.CLOSED -> 2
    }

    private fun houseNum(h: String?): Int = h?.let { Regex("""\d+""").find(it)?.value?.toIntOrNull() } ?: Int.MAX_VALUE

    private fun where(row: PlaceRow, streetMode: Boolean): String? =
        if (!streetMode) row.dist?.let { "$it m" } else row.houseNo?.let { "Nr. $it" }

    // ---------------------------------------------------------------- Bausteine

    /** Ein Eintrag: LED links, rechts drei Zeilen */
    // ---------------------------------------------------------------- Antippen = Google-Suche

    /** Öffnet im Browser eine Google-Suche nach diesem Ort (Name + Adresse) */
    fun searchGoogle(ctx: Context, name: String, addr: String) {
        val city = if (addr.contains("Wien", ignoreCase = true) || addr.isBlank()) "" else " Wien"
        val q = "$name $addr$city".trim()
        val url = "https://www.google.com/search?q=" + Uri.encode(q)
        try {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            OverlayPopup.hide(ctx, "Google-Suche geöffnet")
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(ctx, "Kein Browser gefunden", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(ctx, "Suche konnte nicht geöffnet werden", Toast.LENGTH_SHORT).show()
        }
    }

    /** Macht eine Zeile antippbar: leichtes Aufleuchten + Lupe am Ende */
    private fun makeSearchable(ctx: Context, v: LinearLayout, name: String, addr: String) {
        if (name.isBlank()) return
        v.addView(TextView(ctx).apply {
            text = "🔍"
            textSize = 15f
            alpha = 0.75f
            setPadding(ctx.dp(10), 0, 0, 0)
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        v.isClickable = true
        v.isFocusable = true
        v.background = Glass.ripple(ctx, 14, 0x33FFFFFF)
        v.setPadding(v.paddingLeft + ctx.dp(8), v.paddingTop, v.paddingRight + ctx.dp(8), v.paddingBottom)
        v.tag = BLEED
        v.contentDescription = "$name bei Google suchen"
        v.setOnClickListener { searchGoogle(ctx, name, addr) }
    }

    private fun rowView(ctx: Context, row: PlaceRow, where: String?, addr: String): LinearLayout {
        val r = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, ctx.dp(11), 0, ctx.dp(11))
        }
        r.addView(Glass.dot(ctx, Glass.ledColor(row.state), 13), LinearLayout.LayoutParams(ctx.dp(13), ctx.dp(13)).apply {
            rightMargin = ctx.dp(14)
        })
        val texts = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(TextView(ctx).apply {
            text = row.head
            textSize = 13f
            setTextColor(Glass.TEXT_SOFT)
        })
        texts.addView(TextView(ctx).apply {
            text = if (where != null) "${row.name} · $where" else row.name
            textSize = 16.5f
            setTextColor(Glass.TEXT)
            typeface = Fonts.medium(context)
            setPadding(0, ctx.dp(1), 0, ctx.dp(1))
        })
        texts.addView(TextView(ctx).apply {
            text = row.info
            textSize = 13.5f
            setTextColor(Glass.TEXT_SOFT)
        })
        r.addView(texts, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        makeSearchable(ctx, r, row.name, addr)
        return r
    }

    /** Nur Status (für den Ort, der oben schon groß steht) */
    private fun statusOnly(ctx: Context, row: PlaceRow, addr: String): LinearLayout {
        val r = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        r.addView(Glass.dot(ctx, Glass.ledColor(row.state), 13), LinearLayout.LayoutParams(ctx.dp(13), ctx.dp(13)).apply {
            rightMargin = ctx.dp(14)
        })
        r.addView(TextView(ctx).apply {
            text = row.info
            textSize = 15f
            setTextColor(Glass.TEXT)
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        r.setPadding(0, ctx.dp(6), 0, ctx.dp(6))
        makeSearchable(ctx, r, row.name, addr)
        return r
    }

    private fun small(ctx: Context, s: String, size: Float, color: Int, topDp: Int) = TextView(ctx).apply {
        text = s
        textSize = size
        setTextColor(color)
        setPadding(0, ctx.dp(topDp), 0, 0)
    }

    private fun line(ctx: Context, color: Int) = View(ctx).apply { background = ColorDrawable(color) }

    private fun thin(ctx: Context, topDp: Int) = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, ctx.dp(1).coerceAtLeast(1)
    ).apply { topMargin = ctx.dp(topDp) }

    private fun lp(ctx: Context, topDp: Int) = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = ctx.dp(topDp) }
}
