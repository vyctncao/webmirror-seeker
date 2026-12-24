package app.webmirror.android.independent

import android.content.*
import android.os.*
import app.webmirror.android.capture.Preset
import app.webmirror.android.encode.*
import app.webmirror.android.input.*
import app.webmirror.android.stream.*
import rikka.shizuku.Shizuku
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/** All Binder, encoder, geometry and adaptation work is serialized off main. */
class IndependentDisplay(private val context: Context, private val hub: StreamHub,
    private val status: (String) -> Unit, private val readiness: (Boolean) -> Unit, private val fatal: (String) -> Unit) : InputSink {
    private val worker = ScheduledThreadPoolExecutor(1).apply {
        removeOnCancelPolicy = true
        setExecuteExistingDelayedTasksAfterShutdownPolicy(false)
        setContinueExistingPeriodicTasksAfterShutdownPolicy(false)
    }
    private val gate = Any()
    private val main = Handler(Looper.getMainLooper())
    private val owner = Binder()
    private var remote: IDisplayService? = null
    private var encoder: FrameEncoder? = null
    @Volatile private var closed = false
    private var bound = false
    private val plan = IndependentSessionPlan()
    private var geometry: Viewport? = null
    private var created = false
    private var connected = false
    private var mode = StreamHub.MODE_JPEG
    private var encoderFps = 0
    private var preset = app.webmirror.android.Settings(context).preset
    private var config = hub.config
    private val adaptation = IndependentAdaptation()
    private val thermalMonitor = ThermalMonitor(context)
    private var lastViewers = 0
    private var pending: ScheduledFuture<*>? = null
    private var watchdog: ScheduledFuture<*>? = null
    private var bindingTimeout: ScheduledFuture<*>? = null
    private var adaptiveTask: ScheduledFuture<*>? = null
    private val pointers = linkedMapOf<Int, Triple<Int,Float,Float>>()
    private val args = Shizuku.UserServiceArgs(ComponentName(context,DisplayUserService::class.java))
        .daemon(false).processNameSuffix("seeker_display").debuggable(false).version(1)
    private val death = IBinder.DeathRecipient { fail("Shizuku helper died. Stop and start again after authorizing Shizuku.") }
    private val shizukuDeath = Shizuku.OnBinderDeadListener { fail("Shizuku disconnected or permission revoked.") }
    private val connection = object: ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder) { work {
            binder.linkToDeath(death,0)
            remote = IDisplayService.Stub.asInterface(binder)
            remote!!.attachOwner(owner)
            connected = true
            bindingTimeout?.cancel(false)
            // A viewport may have arrived while binding. Never create at a guessed default size.
            val wanted = plan.viewport
            if (wanted != null) rebuild(wanted) else publish {
                hub.update { it.copy(mode=StreamHub.MODE_PAUSED) }
                status("Helper authorized • waiting for browser viewport")
            }
            publish { hub.setTypingKeyboard(true,true) }
        } }
        override fun onServiceDisconnected(name: ComponentName) { fail("Independent display helper disconnected") }
    }
    private fun now() = System.nanoTime() / 1_000_000
    private fun authorized() {
        check(Shizuku.pingBinder() && Shizuku.checkSelfPermission()==android.content.pm.PackageManager.PERMISSION_GRANTED) {
            "Shizuku authorization lost"
        }
    }
    /** Close and callback publication share this gate. No worker callback can publish after close. */
    private fun publish(block: () -> Unit) { synchronized(gate) { if (!closed) block() } }
    private fun runGuarded(block: () -> Unit) {
        if (closed) return
        try { authorized(); block() } catch(e: Exception) { fail(e.cause?.message ?: e.message ?: "Independent display operation failed") }
    }
    private fun work(block: () -> Unit) { synchronized(gate) {
        if (!closed) worker.execute { runGuarded(block) }
    } }
    private fun fail(message: String) { main.post { publish { fatal(message) } } }
    fun start() {
        authorized()
        Shizuku.addBinderDeadListener(shizukuDeath)
        hub.modeRequester = { _ -> work {
            geometry?.let { if(created && hub.wantedMode()!=mode) rebuild(it) }
        } }
        hub.keyframeRequester = { work { encoder?.requestKeyframe() } }
        // Queue thermal initialization before binding can enqueue display creation.
        work {
            thermalMonitor.start()
            sampleThermal()
            adaptiveTask = worker.scheduleWithFixedDelay({ runGuarded { adaptiveTick() } },
                BitrateController.TICK_MS, BitrateController.TICK_MS, TimeUnit.MILLISECONDS)
            watchdog = worker.scheduleWithFixedDelay({ runGuarded {} },2,2,TimeUnit.SECONDS)
            bindingTimeout = worker.schedule({ if(!connected && !closed) fail("Timed out binding Shizuku. Open Shizuku and authorize this fork.") },15,TimeUnit.SECONDS)
        }
        bound = true
        Shizuku.bindUserService(args,connection)
    }
    fun viewport(value: Viewport) { work {
        plan.report(value)
        if (created && value==geometry) return@work
        pending?.cancel(false)
        pending = worker.schedule({ runGuarded {
            if(remote!=null && (!created || plan.viewport!=geometry)) plan.viewport?.let { rebuild(it) }
        } },500,TimeUnit.MILLISECONDS)
    } }
    private fun sampleThermal() {
        val time = now()
        thermalMonitor.poll(time)
        adaptation.thermal.update(thermalMonitor.status,thermalMonitor.headroom,time)
    }
    private fun configureTarget(video: Boolean, reset: Boolean = false): Boolean =
        adaptation.configure(video,preset,config.minBitrateKbps,config.adaptiveBitrate,now(),reset)
    private fun publishTarget() { publish {
        val limits = adaptation.limits ?: return@publish
        val video = StreamHub.isVideoMode(mode)
        hub.fpsLimit = if(limits.hot) StreamHub.FPS_LIMIT_HOT else ""
        hub.targetText = if(video) "${adaptation.controller.value/1000}/${limits.ceiling/1000} kbps" else
            "${adaptation.controller.value}/${limits.ceiling} quality"
        hub.update { it.copy(fpsLimit=hub.fpsLimit) }
        status("Second display ready • ${limits.fps} fps • ${hub.targetText}" +
            (if(limits.hot) " • heat protection" else "") + " • browser audio disabled")
    } }
    private fun rebuild(value: Viewport, requested: String? = null) {
        val service = remote ?: return
        sampleThermal()
        if (closed) return
        publish { hub.setPhone(CodecSupport.phoneCaps(value.width,value.height,adaptation.thermal.limit.capFps(preset.fps))) }
        val selected = requested ?: hub.wantedMode()
        var actual = selected
        // Stop old output before a new codec can announce its format to the shared hub.
        val old = encoder
        old?.pause()
        configureTarget(StreamHub.isVideoMode(selected),true)
        var limits = adaptation.limits!!
        val next: FrameEncoder = if(StreamHub.isVideoMode(selected)) {
            try {
                val choice = hub.encoderFor(selected) ?: error("No compatible encoder")
                VideoEncoder(value.width,value.height,limits.fps,adaptation.controller.value,hub,config,selected,choice.first,choice.second)
            } catch(e:Exception) {
                actual = StreamHub.MODE_JPEG
                publish { hub.noteFallback("Independent display encoder unavailable: ${e.message}; JPEG used (not phone mirroring)") }
                configureTarget(false,true)
                limits = adaptation.limits!!
                JpegEncoder(value.width,value.height,limits.fps,adaptation.controller.value,hub)
            }
        } else JpegEncoder(value.width,value.height,limits.fps,adaptation.controller.value,hub)
        try {
            if (closed) { next.stop(); return }
            if(created) service.resize(next.surface,value.width,value.height,value.dpi)
            else { check(service.create(next.surface,value.width,value.height,value.dpi)>0); created=true }
            encoder=next; geometry=value; mode=actual; encoderFps=limits.fps; pointers.clear()
            publish {
                hub.fpsLimit=if(limits.hot) StreamHub.FPS_LIMIT_HOT else ""
                if(actual==StreamHub.MODE_JPEG) hub.onVideoConfig(actual,"",value.width,value.height,limits.fps)
                readiness(true)
            }
            old?.stop()
            publishTarget()
            // A phone launch before the first viewport is queued, and resize always precedes it.
            plan.takeLaunch()?.let { service.launch(it) }
        } catch(e:Exception) { next.stop(); throw e }
    }
    private fun adaptiveTick() {
        sampleThermal()
        val enc = encoder ?: return
        val changed = configureTarget(StreamHub.isVideoMode(mode))
        if (adaptation.limits!!.fps != encoderFps) {
            geometry?.let { rebuild(it,mode) }
            return
        }
        val time = now()
        val viewers = hub.viewerCount
        val firstViewer = viewers>0 && lastViewers==0
        if(firstViewer) configureTarget(StreamHub.isVideoMode(mode),true)
        lastViewers=viewers
        if(changed || firstViewer) enc.setTarget(adaptation.controller.value)
        val target = adaptation.tick(time,hub.congestionSignals(time),config.dropAfterMs)
        if(target!=null) enc.setTarget(target)
        if(changed || firstViewer || target!=null) publishTarget()
    }
    fun applySettings(value: Preset, updated: StreamConfig) { work {
        val rebuildEncoder = preset!=value || config.encoderKey!=updated.encoderKey
        preset=value; config=updated
        if(created && rebuildEncoder) geometry?.let { rebuild(it) }
        else if(created) {
            configureTarget(StreamHub.isVideoMode(mode),true)
            encoder?.setTarget(adaptation.controller.value)
            publishTarget()
        }
        // Preset maxLongSide/fitToViewer never alter independent viewport geometry.
    } }
    fun disconnect() { work {
        pending?.cancel(false)
        plan.disconnect()
        publish { readiness(false) }
        cancel()
        remote?.releaseDisplay()
        encoder?.stop(); encoder=null; created=false; geometry=null; lastViewers=0
        publish {
            hub.update { it.copy(mode=StreamHub.MODE_PAUSED) }
            status("Helper authorized • waiting for browser viewport")
        }
    } }
    fun launch(component: String) { work {
        plan.queueLaunch(component)
        if(!created || remote==null) {
            publish { hub.notice("Waiting for an authenticated browser viewport before launching the app.",5) }
        } else {
            // Flush the latest debounced geometry before a launch to avoid opening in stale dimensions.
            val wanted=plan.viewport
            if(wanted!=null && wanted!=geometry) { pending?.cancel(false); rebuild(wanted) }
            else plan.takeLaunch()?.let { remote!!.launch(it) }
        }
    } }
    override fun submit(ev: InputEvent) { work {
        val size=geometry ?: return@work
        if(!created || ev.streamW!=size.width || ev.streamH!=size.height) { cancel(); return@work }
        var point=pointers[ev.id]
        if(ev.action==InputAction.DOWN) {
            if(point!=null || pointers.size>=10) return@work
            val slot=(0..9).first { id -> pointers.values.none { it.first==id } }
            point=Triple(slot,0f,0f)
        }
        if(point==null) return@work
        if(ev.hasPosition) point=Triple(point.first,ev.x.toFloat(),ev.y.toFloat())
        pointers[ev.id]=point
        remote?.touch(when(ev.action) { InputAction.DOWN->0; InputAction.UP->1; InputAction.MOVE->2; InputAction.CANCEL->3 },point.first,point.second,point.third)
        if(ev.action==InputAction.CANCEL) pointers.clear()
        else if(ev.action==InputAction.UP) pointers.remove(ev.id)
    } }
    private fun cancel() { if(pointers.isNotEmpty()) { remote?.touch(3,0,0f,0f); pointers.clear() } }
    override fun releaseAll() { work { cancel() } }
    override fun pressKey(key: TypingKey) { work { if(created) remote?.key(key.keyCode) } }
    override fun typeText(text: String) { work { if(created) remote?.text(text) } }
    fun close() { synchronized(gate) {
        if(closed) return
        closed=true
        readiness(false)
        hub.modeRequester=null; hub.keyframeRequester=null
        pending?.cancel(false); adaptiveTask?.cancel(false); watchdog?.cancel(false); bindingTimeout?.cancel(false)
        Shizuku.removeBinderDeadListener(shizukuDeath)
        worker.execute {
            thermalMonitor.stop()
            try { remote?.releaseDisplay() } catch(_:Exception) {}
            try { remote?.asBinder()?.unlinkToDeath(death,0) } catch(_:Exception) {}
            try { encoder?.stop() } catch(_:Exception) {}
            encoder=null; remote=null; created=false
            main.post {
                if(bound) try { Shizuku.unbindUserService(args,connection,true) } catch(_:Exception) {}
                bound=false
            }
        }
        worker.shutdown()
    } }
}
