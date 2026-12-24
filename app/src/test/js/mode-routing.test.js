// Source policy regression: keep Android SDK-independent checks on actual Compose wiring.
'use strict';
const fs = require('fs'), path = require('path'), assert = require('assert');
const read = file => fs.readFileSync(path.join(__dirname, '../../main/java/app/webmirror/android/ui/', file), 'utf8');
const home = read('HomeScreen.kt'), card = read('IndependentCard.kt');
assert(home.includes('val second = if (state.running || state.paused) state.video?.independent == true else selectedSecond'));
assert(home.includes('IndependentCard(second, { selectedSecond = it }, actions.onIndependent)'));
assert(home.includes('if (!second || state.running || state.paused) StartStopButton(actions.onStart, second)'));
assert(home.includes('if (state.paused && !second)'));
assert(home.includes('state.running && state.video?.independent == true -> "Second display"'));
assert(home.includes('if (state.running) MirrorService.stop(context) else onStart()'));
assert(card.includes('onSelectMode(true)') && card.includes('onSelectMode(false)'));
assert(!card.includes('var second by remember'));
assert(card.includes('Button(enabled=granted && !service.running,onClick=onStart)'));
console.log('mode routing: selection hoisting, independent start, active stop and mirror-only resume source policies passed');
