'use strict';
const fs=require('fs'),path=require('path'),assert=require('assert');
const src=fs.readFileSync(path.join(__dirname,'../../main/assets/web/player.js'),'utf8');
const block=src.slice(src.indexOf('// VIEWPORT-REPORT-BEGIN'),src.indexOf('// VIEWPORT-SEND-END'));
let hello=null,pairing=false,window={innerWidth:1280,innerHeight:720,devicePixelRatio:2},sent=[],timers=[];
const api=new Function('get','send','setTimeout','clearTimeout','VIEW_DEBOUNCE_MS',
  'let viewTimer=null;'+block.replace(/\bhello\b/g,'get().hello').replace(/\bpairing\b/g,'get().pairing').replace(/\bwindow\b/g,'get().window')+'; return { usableViewport,sendView,scheduleView };')(
  ()=>({hello,pairing,window}),m=>sent.push(m),fn=>{timers.push(fn);return timers.length-1;},i=>{timers[i]=null;},300);
api.sendView(true); assert.equal(sent.length,0);
hello={};api.sendView(true);assert.equal(sent.length,1);assert.equal(sent[0].w,1280);
api.sendView(false);assert.equal(sent.length,1);
window.visualViewport={width:1100,height:600};api.scheduleView();api.scheduleView();timers.filter(Boolean).forEach(f=>f());assert.equal(sent.length,2);assert.equal(sent[1].w,1100);
hello=null;api.sendView(true);assert.equal(sent.length,2);hello={};api.sendView(true);assert.equal(sent.length,3);
pairing=true;api.sendView(true);assert.equal(sent.length,3);
assert.equal(api.usableViewport({innerWidth:NaN,innerHeight:500,devicePixelRatio:1}),null);
assert.equal(api.usableViewport({innerWidth:500,innerHeight:500,devicePixelRatio:100}),null);
assert(src.includes("visualViewport.addEventListener('resize', scheduleView)"));
console.log(JSON.stringify({suite:'viewport',passed:10,failed:0}));
