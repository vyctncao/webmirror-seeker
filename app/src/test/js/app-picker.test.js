'use strict';
const fs = require('fs'), path = require('path'), vm = require('vm'), assert = require('assert');
const src = fs.readFileSync(path.join(__dirname, '../../main/assets/web/player.js'), 'utf8');
const start = src.indexOf('// APP-PICKER-BEGIN'), end = src.indexOf('// APP-PICKER-END');
assert(start > 0 && end > start);
function element() {
  return {
    children: [], value: '', handlers: {},
    addEventListener(type, fn) { this.handlers[type] = fn; },
    appendChild(child) { this.children.push(child); },
    set textContent(value) { this.text = value; this.children = []; },
    get textContent() { return this.text; },
    set innerHTML(_) { throw new Error('App labels must never be parsed as HTML'); }
  };
}
const nodes = Object.fromEntries(['secondApps', 'appChoices', 'appsRefresh', 'appLaunch'].map(id => [id, element()]));
const sent = [], notices = [];
const context = vm.createContext({
  document: { getElementById: id => nodes[id], createElement: tag => { assert.equal(tag, 'option'); return element(); } },
  hello: null, ctl: { on: false }, send: message => sent.push(message), showNotice: (...args) => notices.push(args)
});
vm.runInContext(src.slice(start, end), context);
const click = id => nodes[id].handlers.click();
for (const hello of [null, {}, { independent: false }, { independent: true }]) {
  for (const owner of [false, true]) {
    context.hello = hello; context.ctl.on = owner; nodes.appChoices.value = 'safe.pkg/.Main';
    const before = sent.length;
    click('appsRefresh'); click('appLaunch');
    const allowed = !!(hello && hello.independent && owner);
    assert.equal(sent.length - before, allowed ? 2 : 0, 'Both refresh and launch require independent hello and control ownership');
    if (allowed) { assert.equal(sent[before].t, 'apps'); assert.equal(sent[before + 1].component, 'safe.pkg/.Main'); }
  }
}
context.hello = { independent: true }; context.ctl.on = true; nodes.appChoices.value = '';
const before = sent.length; click('appLaunch'); assert.equal(sent.length, before, 'No launch without selection');
const render = items => context.showApps(items);
render(Array.from({ length: 250 }, (_, i) => ({ label: 'App ' + i, component: 'pkg/.App' + i })));
assert.equal(nodes.appChoices.children.length, 200, 'List bounded to 200 options');
render([{ label: '<img src=x onerror=alert(1)>', component: 'pkg/.Safe' }, { label: 'x'.repeat(400), component: 'pkg/.Long' }]);
assert.equal(nodes.appChoices.children.length, 2);
assert.equal(nodes.appChoices.children[0].textContent, '<img src=x onerror=alert(1)>');
assert.equal(nodes.appChoices.children[1].textContent.length, 120, 'Label bounded');
render([null, 42, 'bad', {}, { label: 3, component: 'p/.A' }, { label: 'x', component: null }, { label: 'x', component: 'a'.repeat(513) }]);
assert.equal(nodes.appChoices.children.length, 0, 'Malformed entries rejected and stale options cleared');
for (const invalid of [null, {}, 4, 'bad']) { render([{ label: 'valid', component: 'p/.A' }]); render(invalid); assert.equal(nodes.appChoices.children.length, 0); }
// Server messages also require the authenticated independent session and local control owner.
assert(src.includes("if (hello && hello.independent && ctl.on) showApps(m.items);"));
console.log('app picker: gating matrix, bounded rendering, malformed data and text-only labels passed');
