package app.webmirror.android.independent

import android.annotation.SuppressLint
import android.app.ActivityOptions
import android.content.*
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.os.*
import android.view.*
import androidx.annotation.Keep

/** Only a scoped Shizuku user service runs this class, as shell. No socket or command interpreter. */
@Keep
class DisplayUserService @Keep constructor(private val appContext: Context) : IDisplayService.Stub() {
    private val allowedUid = appContext.packageManager.getApplicationInfo(appContext.packageName, 0).uid
    private var owner: IBinder? = null
    private var display: VirtualDisplay? = null
    private var surface: Surface? = null
    private var width = 0
    private var height = 0
    private var down = 0L
    private val pointers = linkedMapOf<Int, Pair<Float,Float>>()
    private val death = IBinder.DeathRecipient { synchronized(this) { shell { cleanup() }; owner = null } }
    private fun gate() {
        check(Binder.getCallingUid() == allowedUid) { "Caller is not this fork" }
        check(Build.VERSION.SDK_INT >= 34) { "Independent own-focus display requires Android 14 or later" }
        check(Process.myUid() == 2000) { "Start Shizuku using wireless debugging (shell), not root" }
    }
    private fun session() { gate(); check(owner?.isBinderAlive == true) { "Owner disconnected" } }
    private inline fun <T> shell(block: () -> T): T {
        val token = Binder.clearCallingIdentity()
        try { return block() } finally { Binder.restoreCallingIdentity(token) }
    }
    @Synchronized override fun attachOwner(value: IBinder) {
        gate(); check(owner == null) { "Already owned" }; value.linkToDeath(death, 0); owner = value
    }
    // Shell-only hidden flags (touch/trusted/own-focus) are intentionally outside the public @IntDef.
    @SuppressLint("WrongConstant")
    @Synchronized override fun create(value: Surface, w: Int, h: Int, dpi: Int): Int {
        session(); check(display == null); validate(w,h,dpi)
        surface = value
        return shell {
            try {
                val thread = Class.forName("android.app.ActivityThread")
                val current = thread.getMethod("currentActivityThread").invoke(null)
                    ?: thread.getMethod("systemMain").invoke(null)
                val system = thread.getMethod("getSystemContext").invoke(current) as Context
                val context = ShellDisplayContext(system)
                val ctor = DisplayManager::class.java.getDeclaredConstructor(Context::class.java).apply { isAccessible = true }
                val dm = ctor.newInstance(context)
                // scrcpy NewDisplayCapture flags: independent, touch-capable, destroy tasks on removal.
                val flags = DisplayManager.VIRTUAL_DISPLAY_FLAG_PUBLIC or DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY or
                    (1 shl 6) or (1 shl 8) or (1 shl 10) or (1 shl 11) or (1 shl 14)
                display = dm.createVirtualDisplay("WebMirror Seeker", w, h, dpi, value, flags)
                    ?: error("OEM refused independent virtual display")
                check(display!!.display.displayId > 0) { "Refusing physical display" }
                freezeRotation(display!!.display.displayId)
                // Probe display-targeted injection before declaring this backend ready.
                val probe = MotionEvent.obtain(0, SystemClock.uptimeMillis(), MotionEvent.ACTION_CANCEL, 0f, 0f, 0).apply { source=InputDevice.SOURCE_TOUCHSCREEN }
                try { inject(probe) } finally { probe.recycle() }
                surface = value; width = w; height = h
                display!!.display.displayId
            } catch (e: Exception) { cleanup(); throw IllegalStateException("Independent display unsupported: ${e.message}", e) }
        }
    }
    private fun freezeRotation(id: Int) {
        check(id > 0)
        val sm=Class.forName("android.os.ServiceManager")
        val binder=sm.getMethod("getService",String::class.java).invoke(null,"window")
        val wm=Class.forName("android.view.IWindowManager\$Stub").getMethod("asInterface",IBinder::class.java).invoke(null,binder)
        try {
            wm.javaClass.getMethod("freezeDisplayRotation",Int::class.javaPrimitiveType,Int::class.javaPrimitiveType,String::class.java)
                .invoke(wm,id,0,"WebMirror Seeker")
        } catch(_:NoSuchMethodException) {
            wm.javaClass.getMethod("freezeDisplayRotation",Int::class.javaPrimitiveType,Int::class.javaPrimitiveType).invoke(wm,id,0)
        }
        // No fallback to freezeRotation(), which would mutate physical display rotation.
    }
    private fun validate(w: Int,h: Int,d: Int) { require(w in 64..1920 && h in 64..1920 && w%2==0 && h%2==0 && d in 120..480) }
    @Synchronized override fun resize(value: Surface,w: Int,h: Int,dpi: Int) {
        session(); validate(w,h,dpi); shell {
            val vd = display ?: error("Display not created")
            cancelTouch(); vd.surface = null; vd.resize(w,h,dpi); vd.surface = value
            surface?.release(); surface = value; width=w; height=h
        }
    }
    @Synchronized override fun releaseDisplay() { gate(); shell { cleanup() } }
    private fun cleanup() {
        try { cancelTouch() } catch (_: Exception) {}
        try { display?.release() } finally { display=null; surface?.release(); surface=null }
    }
    @Synchronized override fun destroy() { check(Binder.getCallingUid() == allowedUid || Binder.getCallingUid() == Process.myUid()); shell { cleanup() }; owner?.unlinkToDeath(death,0); owner=null; kotlin.system.exitProcess(0) }
    @Synchronized override fun launch(component: String) {
        session(); shell {
            val cn = ComponentName.unflattenFromString(component) ?: error("Invalid app")
            check(LaunchableApps.list(appContext).any { it.component == component }) { "App not in safe launcher list" }
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(cn)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
            val options = ActivityOptions.makeBasic().setLaunchDisplayId(display?.display?.displayId ?: error("No display")).toBundle()
            // IActivityManager's stable startActivityAsUser entry; no text is interpreted as shell commands.
            val am = Class.forName("android.app.ActivityManager").getMethod("getService").invoke(null)
            val method = am.javaClass.methods.firstOrNull { it.name == "startActivityAsUser" && it.parameterTypes.size == 11 }
                ?: error("OEM ActivityManager launch signature unsupported")
            val result = method.invoke(am, null, "com.android.shell", intent, null, null, null, 0, 0, null, options, allowedUid / 100000) as Int
            check(result >= 0) { "Launch rejected ($result)" }
        }
    }
    private fun inject(event: android.view.InputEvent) {
        val id = display?.display?.displayId ?: error("No independent display")
        check(id > 0)
        android.view.InputEvent::class.java.getMethod("setDisplayId", Int::class.javaPrimitiveType).invoke(event,id)
        val cls = Class.forName("android.hardware.input.InputManager")
        val im = cls.getMethod("getInstance").invoke(null)
        check(cls.getMethod("injectInputEvent", android.view.InputEvent::class.java, Int::class.javaPrimitiveType).invoke(im,event,0) == true) { "Input injection rejected" }
    }
    @Synchronized override fun touch(action: Int,pointerId: Int,x: Float,y: Float) {
        session(); require(action in listOf(0,1,2,3)); require(pointerId in 0..9)
        require(x.isFinite() && y.isFinite() && x in 0f..1f && y in 0f..1f)
        shell {
            if(action==3) { cancelTouch(); return@shell }
            if(action==0) {
                check(pointerId !in pointers && pointers.size<10) { "Invalid pointer down" }
                if(pointers.isEmpty()) down=SystemClock.uptimeMillis()
            } else check(pointerId in pointers) { "Unknown pointer" }
            pointers[pointerId]=Pair(x*(width-1),y*(height-1))
            val index=pointers.keys.indexOf(pointerId)
            val motion=when {
                action==0 && pointers.size>1 -> MotionEvent.ACTION_POINTER_DOWN or (index shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
                action==1 && pointers.size>1 -> MotionEvent.ACTION_POINTER_UP or (index shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
                else -> action
            }
            sendMotion(motion)
            if(action==1) { pointers.remove(pointerId); if(pointers.isEmpty()) down=0 }
        }
    }
    private fun sendMotion(action: Int) {
        val properties=pointers.keys.map { id -> MotionEvent.PointerProperties().apply { this.id=id; toolType=MotionEvent.TOOL_TYPE_FINGER } }.toTypedArray()
        val coords=pointers.values.map { position -> MotionEvent.PointerCoords().apply { x=position.first; y=position.second; pressure=1f; size=0.1f } }.toTypedArray()
        val event=MotionEvent.obtain(down,SystemClock.uptimeMillis(),action,pointers.size,properties,coords,0,0,1f,1f,0,0,InputDevice.SOURCE_TOUCHSCREEN,0)
        try { inject(event) } finally { event.recycle() }
    }
    private fun cancelTouch() {
        if(pointers.isEmpty()) return
        try { sendMotion(MotionEvent.ACTION_CANCEL) } finally { pointers.clear(); down=0 }
    }
    private fun sendKey(code: Int) {
        val now=SystemClock.uptimeMillis()
        inject(KeyEvent(now,now,KeyEvent.ACTION_DOWN,code,0)); inject(KeyEvent(now,now,KeyEvent.ACTION_UP,code,0))
    }
    @Synchronized override fun key(keyCode: Int) {
        session(); require(keyCode in listOf(4,3,67,66,61,21,22)); shell { sendKey(keyCode) }
    }
    @Synchronized override fun text(value: String) {
        session(); require(value.length in 1..1024 && value.none { it=='\u0000' })
        shell {
            val events=KeyCharacterMap.load(KeyCharacterMap.VIRTUAL_KEYBOARD).getEvents(value.toCharArray())
                ?: error("Text not representable by Android virtual keyboard; use the app IME")
            for(event in events) inject(event)
        }
    }
}
