package app.webmirror.android.independent

import app.webmirror.android.capture.Preset
import app.webmirror.android.stream.BitrateController
import app.webmirror.android.stream.ThermalPolicy

/** Worker-confined policy. No Android APIs and, deliberately, no geometry or physical-display settings. */
class IndependentAdaptation {
    data class Limits(val fps: Int, val floor: Int, val ceiling: Int, val hot: Boolean)
    val thermal = ThermalPolicy()
    val controller = BitrateController(0, 0)
    var limits: Limits? = null
        private set
    private var adaptive = true

    fun configure(video: Boolean, preset: Preset, minBitrateKbps: Int, enabled: Boolean, now: Long,
                  reset: Boolean = false): Boolean {
        val fps = thermal.limit.capFps(if (video) preset.fps else preset.jpegFps)
        val ceiling = if (video) thermal.limit.capBitrate(preset.bitrateAt(fps)) else
            minOf(preset.jpegQuality, when (thermal.limit.level) { 0 -> 100; 1 -> 60; 2 -> 45; else -> 35 })
        val floor = if (video) (minBitrateKbps.coerceIn(1, 100_000) * 1000).coerceAtMost(ceiling)
            else minOf(BitrateController.MIN_JPEG_QUALITY, ceiling)
        val next = Limits(fps, floor, ceiling, fps < (if (video) preset.fps else preset.jpegFps) ||
            ceiling < (if (video) preset.bitrateAt(fps) else preset.jpegQuality))
        val changed = limits != next || adaptive != enabled
        if (changed || reset) controller.configure(floor, ceiling, now)
        adaptive = enabled
        limits = next
        return changed
    }

    fun tick(now: Long, signals: List<BitrateController.ViewerSignal>, dropAfterMs: Int): Int? =
        if (adaptive) controller.tick(now, signals, dropAfterMs) else null
}

/** Initial geometry and launches wait for the first authenticated viewport, never an assumed Tesla size. */
class IndependentSessionPlan {
    var viewport: Viewport? = null
        private set
    private var pendingLaunch: String? = null
    fun report(value: Viewport) { viewport = value }
    fun queueLaunch(component: String) { pendingLaunch = component }
    fun takeLaunch(): String? {
        if (viewport == null) return null
        return pendingLaunch.also { pendingLaunch = null }
    }
    fun disconnect() { viewport = null; pendingLaunch = null }
}
