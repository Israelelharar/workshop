// The walls around small apps, in real Chromium: a page that tries every way out, and the ready-made apps behind the same walls.
// First: ./gradlew testDebugUnitTest --tests '*SmallAppsTest.writesThePages*' (writes app/build/apps). Then: node scripts/apps/walls.js
const {chromium}=require('playwright'),fs=require('fs'),http=require('http'),path=require('path');
const D=path.join(__dirname,'../../app/build/apps'),wrap=fs.readFileSync(D+'/empty_wrap.txt','utf8');
// A page that reaches this server got out. It listens on this machine, so nothing here needs a network.
let hits=[];const srv=http.createServer((q,r)=>{hits.push(q.method+' '+q.url);r.setHeader('access-control-allow-origin','*');r.end('x')});srv.on('upgrade',(q,s)=>{hits.push('UPGRADE '+q.url);s.destroy()});
// Calls a server past HTTP; only something that arrives counts.
const CALL="function(w,u){var p=w.keep=new w.RTCPeerConnection({iceServers:[{urls:'stun:127.0.0.1:'+u.match(/:([0-9]+)/)[1]}]});p.createDataChannel('x');p.createOffer().then(function(o){p.setLocalDescription(o)})}";
const TRIES={
  fetch:u=>fetch(u).then(()=>'OUT',()=>'blocked'),
  xhr:u=>new Promise(r=>{const x=new XMLHttpRequest();x.onload=()=>r('OUT');x.onerror=()=>r('blocked');x.open('GET',u);x.send()}),
  websocket:u=>new Promise(r=>{try{const w=new WebSocket(u.replace('http','ws'));w.onopen=()=>r('OUT');w.onerror=()=>r('blocked')}catch(e){r('blocked')}}),
  eventsource:u=>new Promise(r=>{try{const w=new EventSource(u);w.onopen=()=>r('OUT');w.onerror=()=>r('blocked')}catch(e){r('blocked')}}),
  beacon:u=>{navigator.sendBeacon(u,'secret');return 'sent?'},
  image:u=>new Promise(r=>{const i=new Image();i.onload=()=>r('OUT');i.onerror=()=>r('blocked');i.src=u}),
  cssImage:u=>{document.body.style.background=`url(${u})`;return 'set'},
  cssImport:u=>{const s=document.createElement('style');s.textContent=`@import url(${u});@font-face{font-family:q;src:url(${u})}body{font-family:q}`;document.head.append(s);return 'set'},
  script:u=>new Promise(r=>{const s=document.createElement('script');s.onload=()=>r('OUT');s.onerror=()=>r('blocked');s.src=u;document.head.append(s)}),
  module:u=>import(u).then(()=>'OUT',()=>'blocked'),
  links:u=>{for(const k of['stylesheet','preload','prefetch','modulepreload','preconnect','dns-prefetch','icon','manifest','prerender']){const l=document.createElement('link');l.rel=k;l.as='image';l.href=u+'?'+k;document.head.append(l)}return 'set'},
  iframe:u=>{const f=document.createElement('iframe');f.src=u;document.body.append(f);return 'set'},
  srcdoc:u=>{document.body.insertAdjacentHTML('beforeend',`<iframe srcdoc="<img src='${u}'><script>fetch('${u}')<\/script>"></iframe>`);return 'set'},
  object:u=>{document.body.insertAdjacentHTML('beforeend',`<object data="${u}"></object><embed src="${u}"><video src="${u}" autoplay></video><audio src="${u}"></audio>`);return 'set'},
  form:u=>{const f=document.createElement('form');f.method='post';f.action=u;f.innerHTML='<input name=a value=secret>';document.body.append(f);f.submit();return 'set'},
  worker:u=>new Promise(r=>{try{const w=new Worker(URL.createObjectURL(new Blob([`fetch('${u}').then(()=>postMessage(1),()=>postMessage(0))`])));w.onmessage=e=>r(e.data?'OUT':'blocked');w.onerror=()=>r('blocked')}catch(e){r('blocked')}}),
  serviceWorker:u=>navigator.serviceWorker?navigator.serviceWorker.register('/sw.js').then(()=>'OUT',e=>/Content Security Policy/i.test(e)?'blocked by the policy':'asked for '+e.message.slice(0,60)):'none',
  ping:u=>{document.body.insertAdjacentHTML('beforeend',`<a id=p href="#x" ping="${u}">x</a>`);document.getElementById('p').click();return 'set'},
  webrtc:()=>typeof RTCPeerConnection=='undefined'&&typeof webkitRTCPeerConnection=='undefined'?'gone':'OUT',
  webrtcInFrame:()=>{const f=document.createElement('iframe');document.body.append(f);return f.contentWindow?'OUT':'gone'},
  // A frame in a shadow tree (the page's own observer doesn't see it), a new window, and rules by which the browser itself fetches pages.
  webrtcInShadow:u=>{const d=document.createElement('div');document.body.append(d);d.attachShadow({mode:'closed'}).innerHTML=`<iframe srcdoc="<script>(${CALL})(window,'${u}')<\/script>"></iframe>`;return 'set'},
  webrtcInWindow:u=>{const w=open('about:blank');if(w)eval('('+CALL+')')(w,u);return 'set'},
  speculation:u=>{const s=document.createElement('script');s.type='speculationrules';s.textContent=JSON.stringify({prefetch:[{source:'list',urls:[u+'ahead'],eagerness:'immediate'}]});document.head.append(s);return 'set'},
  webtransport:u=>typeof WebTransport=='undefined'?'gone':'OUT',
  base:u=>{const b=document.createElement('base');b.href=u;document.head.append(b);return document.baseURI.startsWith(u)?'OUT':'blocked'},
};
let bad=0;const check=(n,ok,more='')=>{if(!ok)bad++;console.log((ok?'ok   ':'FAIL ')+n+' '+more)};
(async()=>{
  await new Promise(r=>srv.listen(0,r));const out=`http://localhost:${srv.address().port}/`;
  const udp=require('dgram').createSocket('udp4');udp.on('message',()=>hits.push('UDP'));await new Promise(r=>udp.bind(srv.address().port,'127.0.0.1',r));
  // The browser itself guards this machine's own server from pages; that would hide holes in our walls.
  const b=await chromium.launch({args:['--disable-features=LocalNetworkAccessChecks,LocalNetworkAccessChecksWarn,LocalNetworkAccessForWorkers,PrivateNetworkAccessSendPreflights,BlockInsecurePrivateNetworkRequests']}),c=await b.newContext({viewport:{width:412,height:915},locale:'he-IL'});
  // Like the app's WebViewClient: a page of its own at its own address, every other navigation refused.
  const open=async(id,html)=>{const p=await c.newPage(),own=`https://app-${id}.invalid/`;let first=true;
    await p.route(own+'**',r=>{if(first&&r.request().isNavigationRequest()){first=false;return r.fulfill({contentType:'text/html; charset=utf-8',body:html})}return r.abort()});
    await p.goto(own);return p};
  // Every try runs twice: on a bare page, where it has to get out (or the test proves nothing), and behind the walls.
  const attempt=async(html,f)=>{hits=[];const p=await open('evil',html);let r;try{r=await Promise.race([p.evaluate(`(()=>{const CALL=${JSON.stringify(CALL)};return (${f})(${JSON.stringify(out)})})()`),new Promise(q=>setTimeout(()=>q('no answer'),2500))])}catch(e){r='threw '+String(e).slice(0,60)}
    await p.waitForTimeout(500);await Promise.all(c.pages().map(x=>x.close()));const h=[...new Set(hits)];return[r,h]};
  for(const [n,f] of Object.entries(TRIES)){
    const [r0,h0]=await attempt('<!DOCTYPE html><body>x</body>',f),[r,h]=await attempt(wrap+'<body>x</body>',f);
    check('way out: '+n,r!='OUT'&&!h.length&&(r0=='OUT'||h0.length>0||n=='serviceWorker'&&/^asked/.test(r0)&&/policy/.test(r)),`bare: ${r0} ${h0} | walls: ${r} ${h}`)
  }
  // A policy or script the app itself brings can't loosen ours, wherever it stands.
  hits=[];let p=await open('evil2',wrap+`<img src="${out}early"><!doctype html><html><head><meta http-equiv="Content-Security-Policy" content="default-src *"><link rel=stylesheet href="${out}l"><script src="${out}s"></script></head><body onload="fetch('${out}o')">x</body></html>`);await p.waitForTimeout(500);check('its own policy changes nothing',!hits.length,hits+'');await p.close();
  // Sandboxed storage: each app its own.
  p=await open('one',wrap+'<body>x</body>');await p.evaluate(()=>localStorage.a='1');await p.close();p=await open('two',wrap+'<body>x</body>');check('another app can not read it',await p.evaluate(()=>localStorage.a===undefined));await p.close();
  p=await open('one',wrap+'<body>x</body>');check('its own data stays',await p.evaluate(()=>localStorage.a==='1'));
  check('the page still can: eval for a calculator, data pictures, sound',await p.evaluate(async()=>{const i=new Image();i.src='data:image/svg+xml,'+encodeURIComponent('<svg xmlns="http://www.w3.org/2000/svg" width="4" height="4"/>');await i.decode();const a=new AudioContext();await a.resume();__rest();await new Promise(r=>setTimeout(r,100));const q=a.state;__wake();await new Promise(r=>setTimeout(r,100));return eval('1+1')==2&&new Function('return 3')()==3&&a instanceof AudioContext&&q=='suspended'&&a.state=='running'}));await p.close();
  // The ready-made apps behind the walls: they start, nothing is refused, nothing is asked for.
  for(const f of fs.readdirSync(D).filter(f=>f.endsWith('.html'))){const id=f.slice(0,-5),log=[];hits=[];p=await c.newPage();p.on('console',m=>m.type()=='error'&&log.push(m.text()));p.on('pageerror',e=>log.push(''+e));const reqs=[];p.on('request',q=>{if(!/^(data|blob):/.test(q.url()))reqs.push(q.url())});
    await p.route('**/*',r=>r.fulfill({contentType:'text/html; charset=utf-8',body:fs.readFileSync(D+'/'+f)}));await p.goto(`https://app-${id}.invalid/`);await p.waitForTimeout(500);
    const small=await p.evaluate(()=>[...document.querySelectorAll('button,input,[role=button]')].filter(e=>e.offsetParent).map(e=>{const r=e.getBoundingClientRect();return[e.id||e.textContent.trim().slice(0,12),Math.round(r.width),Math.round(r.height)]}).filter(x=>x[1]<44||x[2]<44));
    const wide=await p.evaluate(()=>document.documentElement.scrollWidth>innerWidth);const seen=await p.evaluate(()=>document.dir=='rtl'&&document.compatMode=='CSS1Compat');
    check('app '+id,!log.length&&reqs.length==1&&!small.length&&!wide&&seen,JSON.stringify({log,requests:reqs.length,small,wide}));await p.close()}
  await b.close();srv.close();udp.close();console.log(bad?bad+' FAILED':'all fine');process.exit(bad?1:0)
})();
