package at.agar.zielpopup

import java.util.Locale

/**
 * Sucht die nächste Moschee rund um das Ziel – höchstens X Minuten entfernt (zu Fuß oder mit dem Auto).
 * Quelle: OpenStreetMap (Gebetshäuser mit Religion "muslim" und Namenssuche).
 */
object MosqueFinder {

    data class Hit(val name: String, val lat: Double, val lon: Double, val km: Double, val min: Int, val walk: Boolean) {
        val detail: String
            get() = String.format(Locale.GERMAN, "%.1f km · ca. %d Min. %s", km, min, if (walk) "zu Fuß" else "mit dem Auto")
    }

    private val NAME = Regex(
        """(?i)(moschee|mosque|d[žz]amij|camii|cami\b|mescid|masjid|islam|atib|igg[öo]|gebetsraum|gebetshaus|bosniak)"""
    )
    private val cache = HashMap<String, Pair<Long, Hit?>>()

    fun find(lat: Double, lon: Double, maxMin: Int, walk: Boolean): Hit? {
        val key = String.format(Locale.US, "%.3f_%.3f_%d_%b", lat, lon, maxMin, walk)
        cache[key]?.let { (t, h) -> if (System.currentTimeMillis() - t < 30 * 60 * 1000L) return h }

        // Luftlinie, die in dieser Zeit höchstens möglich ist: zu Fuß ~80 m/Min, Auto in der Stadt ~450 m/Min
        val maxStraightM = (if (walk) maxMin * 80 else maxMin * 450).coerceIn(300, 25_000)

        val candidates = LinkedHashMap<String, OsmPlace>()
        // 1. Gebetshäuser im Umkreis, Religion über die Zusatzdaten
        try {
            OsmClient.fastNear(lat, lon, maxStraightM, listOf("amenity:place_of_worship"))
                .filter { isMosque(it.tags) }
                .forEach { candidates[it.id] = it }
        } catch (_: Exception) {
        }
        // 2. Namenssuche – findet auch kleine Gebetsräume
        if (candidates.size < 3) {
            for (q in listOf("Moschee", "Mosque", "Džamija")) {
                try {
                    OsmClient.searchNear(q, lat, lon)
                        .filter { isMosque(it.tags) && distanceM(lat, lon, it.lat, it.lon) <= maxStraightM }
                        .forEach { candidates[it.id] = it }
                } catch (_: Exception) {
                }
                if (candidates.size >= 3) break
            }
        }

        // die drei nächsten (Luftlinie) genauer berechnen
        val best = candidates.values
            .sortedBy { distanceM(lat, lon, it.lat, it.lon) }
            .take(3)
            .mapNotNull { p -> travel(lat, lon, p, walk) }
            .filter { it.min <= maxMin }
            .minByOrNull { it.min }

        cache[key] = System.currentTimeMillis() to best
        return best
    }

    private fun isMosque(t: Map<String, String>): Boolean {
        if (t["religion"] == "muslim") return true
        if (t["religion"] != null && t["religion"] != "muslim") return false // Kirche, Synagoge …
        return NAME.containsMatchIn(t["name"] ?: "")
    }

    private fun travel(lat: Double, lon: Double, p: OsmPlace, walk: Boolean): Hit? {
        val name = p.tags["name"] ?: "Moschee"
        if (walk) {
            val km = distanceM(lat, lon, p.lat, p.lon) * 1.3 / 1000.0 // Umwege im Straßennetz
            val min = Math.round(km * 1000 / 80.0).toInt().coerceAtLeast(1)
            return Hit(name, p.lat, p.lon, km, min, true)
        }
        val r = try { OsmClient.route(lat, lon, p.lat, p.lon) } catch (e: Exception) { null }
        return if (r != null) {
            Hit(name, p.lat, p.lon, r.first, r.second, false)
        } else {
            // ohne Routenplanung: grob schätzen
            val km = distanceM(lat, lon, p.lat, p.lon) * 1.35 / 1000.0
            Hit(name, p.lat, p.lon, km, Math.round(km * 1000 / 450.0).toInt().coerceAtLeast(1), false)
        }
    }
}
