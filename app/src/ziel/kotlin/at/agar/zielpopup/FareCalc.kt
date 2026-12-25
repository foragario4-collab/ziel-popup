package at.agar.zielpopup

import android.content.Context

/** Fahrpreis für eine Mystro-Fahrt: Mystro-Werte, sonst Route über OpenStreetMap berechnen */
object FareCalc {

    data class Out(val price: String, val detail: String, val band: String)

    fun forTrip(trip: MystroParser.Trip): Out? {
        val km: Double
        val min: Int
        val estimated: Boolean
        if (trip.legKm != null && trip.legMin != null && trip.legKm > 0) {
            // Mystro zeigt Strecke und Dauer zum Ziel direkt an
            km = trip.legKm
            min = trip.legMin
            estimated = false
        } else {
            // Abholung und Ziel auf der Karte finden und die Strecke berechnen
            val from = trip.pickup?.let { OsmClient.searchPlace(it) } ?: return null
            val to = OsmClient.searchPlace(trip.dest) ?: return null
            val r = OsmClient.route(from.lat, from.lon, to.lat, to.lon) ?: return null
            km = r.first
            min = r.second
            estimated = true
        }
        val f = Taxameter.fare(km, min)
        val tarif = if (f.night) "Nacht/Sonn-/Feiertag" else "Tagtarif"
        return Out(
            (if (estimated) "ca. " else "") + Taxameter.euro(f.price),
            "${Taxameter.kmText(f.km)} · ${f.min} Min. · $tarif",
            "Bestellt ±20 %: ${Taxameter.euro(f.price * 0.8)} – ${Taxameter.euro(f.price * 1.2)}"
        )
    }
}

/** Ergänzt ein Ergebnis um Fahrpreis und nächste Moschee (läuft im Hintergrund-Thread!) */
object Enrich {
    fun apply(ctx: Context, res: AnalysisResult, trip: MystroParser.Trip?): AnalysisResult {
        var r = res
        if (trip != null) {
            try {
                FareCalc.forTrip(trip)?.let { r = r.copy(fare = it.price, fareDetail = it.detail, fareBand = it.band) }
            } catch (_: Throwable) {
            }
        }
        val lat = r.destLat
        val lon = r.destLon
        if (lat != null && lon != null && Prefs.mosqueOn(ctx) && r.headline?.startsWith("❓") != true) {
            val minutes = Prefs.mosqueMinutes(ctx)
            val walk = Prefs.mosqueWalk(ctx)
            try {
                val m = MosqueFinder.find(lat, lon, minutes, walk)
                r = if (m != null) {
                    r.copy(mosqueName = m.name, mosqueDetail = m.detail,
                        mosqueQuery = String.format(java.util.Locale.US, "%.6f,%.6f", m.lat, m.lon))
                } else {
                    r.copy(mosqueName = "Keine Moschee in $minutes Min. ${if (walk) "zu Fuß" else "mit dem Auto"}",
                        mosqueDetail = null, mosqueQuery = null)
                }
            } catch (_: Throwable) {
            }
        }
        return r
    }
}
