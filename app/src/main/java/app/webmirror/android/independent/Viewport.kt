package app.webmirror.android.independent

import kotlin.math.*

/** Independent geometry never reads or changes display 0. Even dimensions suit video encoders. */
data class Viewport(val width: Int, val height: Int, val dpi: Int) {
    companion object {
        fun from(cssW: Double, cssH: Double, dpr: Double): Viewport? {
            if (!cssW.isFinite() || !cssH.isFinite() || !dpr.isFinite() ||
                cssW !in 200.0..10000.0 || cssH !in 200.0..10000.0 || dpr !in 0.5..4.0 ||
                cssW / cssH !in 0.4..4.0) return null
            val scale = min(dpr, min(1920.0 / cssW, 1920.0 / cssH))
            return Viewport((cssW * scale).roundToInt() / 2 * 2,
                (cssH * scale).roundToInt() / 2 * 2, (160 * scale).roundToInt().coerceIn(120, 480))
        }
    }
}

/** First admitted viewer owns sizing until disconnect. Not the largest or latest viewer. */
class DisplayOwner {
    private var owner: Int? = null
    @Synchronized fun accepts(id: Int): Boolean { if (owner == null) owner = id; return owner == id }
    @Synchronized fun release(id: Int): Boolean { if (owner != id) return false; owner = null; return true }
    @Synchronized fun clear() { owner = null }
}
