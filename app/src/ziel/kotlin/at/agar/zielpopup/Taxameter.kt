package at.agar.zielpopup

import java.util.Calendar
import java.util.Locale

/**
 * Wiener Taxitarif (Taxitarifverordnung, Fassung gültig ab 02.06.2023).
 * Weg- und Zeittarif laufen in Wien GLEICHZEITIG.
 *
 *  Tagtarif (werktags 6–23 Uhr):         3,80 € + 0,95 €/km (bis 5 km) + 0,58 €/km (ab 5 km) + 0,58 €/Min.
 *  Nacht (23–6 Uhr), Sonn- und Feiertag: 4,30 € + 1,09 €/km (bis 5 km) + 0,67 €/km (ab 5 km) + 0,67 €/Min.
 *  Zuschläge: Bestellung über Kommunikationsdienst 2 €, mehr als 4 Fahrgäste 2 €.
 *  Bestellte Fahrten (App/Funk): Preisband ±20 % um den Vergleichstarif.
 */
object Taxameter {

    data class Fare(val price: Double, val night: Boolean, val km: Double, val min: Int)

    private const val KM_STEP = 5.0

    fun isNightOrHoliday(c: Calendar = Calendar.getInstance()): Boolean {
        val h = c.get(Calendar.HOUR_OF_DAY)
        if (h >= 23 || h < 6) return true
        if (c.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY) return true
        return isHoliday(c)
    }

    fun price(km: Double, min: Int, night: Boolean, ordered: Boolean = false): Double {
        val k = km.coerceAtLeast(0.0)
        val m = min.coerceAtLeast(0)
        val near = minOf(k, KM_STEP)
        val far = (k - KM_STEP).coerceAtLeast(0.0)
        val p = if (night) {
            4.30 + near * 1.09 + far * 0.67 + m * 0.67
        } else {
            3.80 + near * 0.95 + far * 0.58 + m * 0.58
        }
        return p + (if (ordered) 2.0 else 0.0)
    }

    fun fare(km: Double, min: Int, at: Calendar = Calendar.getInstance()): Fare {
        val night = isNightOrHoliday(at)
        return Fare(price(km, min, night), night, km, min)
    }

    fun euro(v: Double): String = String.format(Locale.GERMAN, "€ %.2f", v)

    fun kmText(km: Double): String = String.format(Locale.GERMAN, "%.1f km", km)

    /** Zeile für das Popup, z. B. "🚕 ca. € 18,40 · 7,2 km · 16 Min. · Tagtarif" */
    fun line(f: Fare, estimated: Boolean): String {
        val tarif = if (f.night) "Nacht/Sonn-/Feiertag" else "Tagtarif"
        val pre = if (estimated) "ca. " else ""
        return "🚕 Taxameter $pre${euro(f.price)} · ${kmText(f.km)} · ${f.min} Min. · $tarif"
    }

    /** Preisband für bestellte Fahrten (±20 %) */
    fun bandLine(f: Fare): String =
        "Preisband bei Bestellung (±20 %): ${euro(f.price * 0.8)} – ${euro(f.price * 1.2)}"

    // ---------------------------------------------------------------- österreichische Feiertage

    private fun isHoliday(c: Calendar): Boolean {
        val d = c.get(Calendar.DAY_OF_MONTH)
        val mo = c.get(Calendar.MONTH) + 1
        val fixed = setOf(1 to 1, 6 to 1, 1 to 5, 15 to 8, 26 to 10, 1 to 11, 8 to 12, 25 to 12, 26 to 12)
        if ((d to mo) in fixed) return true
        val easter = easterSunday(c.get(Calendar.YEAR))
        val dayOfYear = c.get(Calendar.DAY_OF_YEAR)
        val e = easter.get(Calendar.DAY_OF_YEAR)
        // Ostermontag, Christi Himmelfahrt, Pfingstmontag, Fronleichnam
        return dayOfYear == e + 1 || dayOfYear == e + 39 || dayOfYear == e + 50 || dayOfYear == e + 60
    }

    /** Ostersonntag (Gauß/Meeus-Algorithmus) */
    private fun easterSunday(year: Int): Calendar {
        val a = year % 19
        val b = year / 100
        val cc = year % 100
        val d = b / 4
        val e = b % 4
        val f = (b + 8) / 25
        val g = (b - f + 1) / 3
        val h = (19 * a + b - d - g + 15) % 30
        val i = cc / 4
        val k = cc % 4
        val l = (32 + 2 * e + 2 * i - h - k) % 7
        val m = (a + 11 * h + 22 * l) / 451
        val month = (h + l - 7 * m + 114) / 31
        val day = ((h + l - 7 * m + 114) % 31) + 1
        return Calendar.getInstance().apply {
            clear()
            set(year, month - 1, day)
        }
    }
}
