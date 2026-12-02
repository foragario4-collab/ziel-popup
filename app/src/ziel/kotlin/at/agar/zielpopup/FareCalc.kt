package at.agar.zielpopup

/** Fahrpreis für eine Mystro-Fahrt: Mystro-Werte, sonst Route über OpenStreetMap berechnen */
object FareCalc {

    /** Liefert (Zeile, Preisband-Zeile) oder null */
    fun forTrip(trip: MystroParser.Trip): Pair<String, String>? {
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
        return Taxameter.line(f, estimated) to Taxameter.bandLine(f)
    }
}
