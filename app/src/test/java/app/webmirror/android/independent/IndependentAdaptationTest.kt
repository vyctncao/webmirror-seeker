package app.webmirror.android.independent

import app.webmirror.android.capture.Preset
import app.webmirror.android.stream.BitrateController
import app.webmirror.android.stream.ThermalPolicy
import org.junit.Assert.*
import org.junit.Test

class IndependentAdaptationTest {
    @Test fun criticalVideoCeilingWinsOverConfiguredMinimumAndRecoversAfterFullWindow() {
        val p=IndependentAdaptation()
        p.thermal.update(ThermalPolicy.STATUS_CRITICAL,null,0)
        p.configure(true,Preset.SMOOTHEST,9000,true,0)
        assertEquals(15,p.limits!!.fps)
        assertEquals(1_500_000,p.controller.floor)
        assertEquals(1_500_000,p.controller.ceiling)
        p.thermal.update(ThermalPolicy.STATUS_NONE,null,1000)
        assertNull(p.thermal.update(ThermalPolicy.STATUS_NONE,null,60999))
        assertNotNull(p.thermal.update(ThermalPolicy.STATUS_NONE,null,61000))
        p.configure(true,Preset.SMOOTHEST,800,true,61000)
        assertEquals(60,p.limits!!.fps)
        assertEquals(6_000_000,p.controller.ceiling)
    }
    @Test fun jpegCongestionAndRecoveryStayInsideThermalCaps() {
        val p=IndependentAdaptation()
        p.thermal.update(ThermalPolicy.STATUS_CRITICAL,null,0)
        p.configure(false,Preset.SHARPER,800,true,0)
        assertEquals(35,p.controller.value)
        val bad=listOf(BitrateController.ViewerSignal(1,500,0,0,5))
        assertNull(p.tick(1000,bad,150))
        assertNull(p.tick(2000,bad,150))
        assertEquals(30,p.tick(2500,bad,150))
        val calm=listOf(BitrateController.ViewerSignal(1,0,0,0,0))
        assertEquals(35,p.tick(4500,calm,150))
        assertEquals(35,p.controller.ceiling)
    }
    @Test fun disabledAdaptiveStillHasThermalProtection() {
        val p=IndependentAdaptation()
        p.thermal.update(ThermalPolicy.STATUS_SEVERE,null,0)
        p.configure(true,Preset.SMOOTHER,800,false,0)
        assertEquals(2_500_000,p.controller.value)
        val bad=listOf(BitrateController.ViewerSignal(1,500,0,0,5))
        for(t in 0..10000L step 500) assertNull(p.tick(t,bad,150))
        assertEquals(2_500_000,p.controller.value)
    }
    @Test fun initialLaunchWaitsForViewportAndDisconnectDiscardsOldApp() {
        val p=IndependentSessionPlan()
        p.queueLaunch("safe/.First")
        assertNull(p.takeLaunch())
        p.queueLaunch("safe/.Latest")
        p.report(Viewport(1280,720,160))
        assertEquals("safe/.Latest",p.takeLaunch())
        assertNull(p.takeLaunch())
        p.queueLaunch("safe/.Stale")
        p.disconnect()
        p.report(Viewport(1000,500,160))
        assertNull(p.takeLaunch())
    }
}
