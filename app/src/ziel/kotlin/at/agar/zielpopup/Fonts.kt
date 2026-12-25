package at.agar.zielpopup

import android.content.Context
import android.graphics.Typeface
import android.view.View
import android.view.ViewGroup
import android.widget.TextView

/** Google Sans (SIL Open Font License) – wird beim Bauen mitgeliefert, sonst Systemschrift */
object Fonts {
    private var regular: Typeface? = null
    private var medium: Typeface? = null
    private var bold: Typeface? = null
    private val ours = HashSet<Typeface>()

    private fun load(ctx: Context, weight: Int, fallback: Typeface): Typeface = try {
        ctx.applicationContext.assets.open("fonts/gsans.ttf").close() // Schrift vorhanden?
        Typeface.Builder(ctx.applicationContext.assets, "fonts/gsans.ttf")
            .setFontVariationSettings("'wght' $weight")
            .build() ?: fallback
    } catch (_: Throwable) {
        fallback
    }

    @Synchronized
    private fun init(ctx: Context) {
        if (regular != null) return
        regular = load(ctx, 400, Typeface.create("sans-serif", Typeface.NORMAL))
        medium = load(ctx, 500, Typeface.create("sans-serif-medium", Typeface.NORMAL))
        bold = load(ctx, 700, Typeface.create("sans-serif", Typeface.BOLD))
        ours.add(regular!!); ours.add(medium!!); ours.add(bold!!)
    }

    fun regular(ctx: Context): Typeface { init(ctx); return regular!! }
    fun medium(ctx: Context): Typeface { init(ctx); return medium!! }
    fun bold(ctx: Context): Typeface { init(ctx); return bold!! }

    /** Alle Texte einer Ansicht auf Google Sans umstellen (schon gesetzte Schnitte bleiben) */
    fun applyTree(v: View?) {
        if (v == null) return
        if (v is TextView) {
            // Google Sans bringt sehr viel Leerraum über/unter jeder Zeile mit -> weglassen
            if (v.includeFontPadding) v.includeFontPadding = false
            val tf = v.typeface
            if (tf == null || tf !in ours) {
                v.typeface = if (tf != null && tf.isBold) bold(v.context) else regular(v.context)
            }
        }
        if (v is ViewGroup) for (i in 0 until v.childCount) applyTree(v.getChildAt(i))
    }
}
