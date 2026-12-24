package app.webmirror.android.independent

import org.junit.Assert.*
import org.junit.Test

class ViewportTest {
    @Test fun invalidReportsFailClosed() {
        for(v in listOf(Double.NaN,Double.POSITIVE_INFINITY,-1.0,0.0,10001.0)) assertNull(Viewport.from(v,720.0,1.0))
        assertNull(Viewport.from(1280.0,720.0,20.0))
        assertNull(Viewport.from(9000.0,200.0,1.0))
    }
    @Test fun boundedEvenAspectAndPerDisplayDpi() {
        val size=Viewport.from(1400.0,700.0,3.0)!!
        assertEquals(1920,size.width);assertEquals(960,size.height)
        assertEquals(219,size.dpi)
        assertEquals(Viewport(1280,720,160),Viewport.from(1280.0,720.0,1.0))
    }
    @Test fun ownerCannotBeStolenAndDisconnectAllowsSuccessor() {
        val owner=DisplayOwner()
        assertTrue(owner.accepts(4));assertFalse(owner.accepts(5));assertFalse(owner.release(5))
        assertTrue(owner.accepts(4));assertTrue(owner.release(4));assertTrue(owner.accepts(5))
        owner.clear();assertTrue(owner.accepts(6))
    }
}
