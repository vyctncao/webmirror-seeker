// Source wiring checks complement the executable Kotlin policies; these do not emulate Android.
'use strict';
const fs = require('fs'), path = require('path'), assert = require('assert');
const source = fs.readFileSync(path.join(__dirname, '../../main/java/app/webmirror/android/independent/IndependentDisplay.kt'), 'utf8');
const connect = source.slice(source.indexOf('override fun onServiceConnected'), source.indexOf('override fun onServiceDisconnected'));
assert(!source.includes('Viewport(1280,720,160)'), 'No guessed desktop size');
assert(connect.includes('val wanted = plan.viewport') && connect.includes('if (wanted != null) rebuild(wanted)'), 'Binding replays a viewport received before helper availability');
assert(source.includes('if(!created || remote==null)') && source.includes('plan.queueLaunch(component)'), 'Pre-display app choice queues instead of failing helper session');
assert(source.includes('if(wanted!=null && wanted!=geometry) { pending?.cancel(false); rebuild(wanted) }'), 'Launch flushes latest geometry');
assert(source.includes('plan.disconnect()'), 'Disconnect drops stale app/geometry state');
assert(source.includes('ScheduledThreadPoolExecutor(1)'), 'Single serialized worker');
assert(source.includes('setExecuteExistingDelayedTasksAfterShutdownPolicy(false)'));
assert(source.includes('setContinueExistingPeriodicTasksAfterShutdownPolicy(false)'));
assert(source.includes('private fun publish(block: () -> Unit) { synchronized(gate) { if (!closed) block() } }'));
assert(source.includes('private fun work(block: () -> Unit) { synchronized(gate)'));
assert(source.includes('thermalMonitor.stop()') && source.includes('adaptiveTask?.cancel(false)'));
assert(source.includes('enc.setTarget(target)') && source.includes('adaptation.tick(time,hub.congestionSignals(time),config.dropAfterMs)'));
assert(!source.includes('PhoneRotation') && !source.includes('smallestWidth'), 'Adaptation cannot mutate primary settings');
console.log('independent lifecycle: viewport/start ordering, queued launch, adaptive wiring and shutdown guards passed');
