const {chromium}=require('playwright'),fs=require('fs');const A=process.argv[2],O=process.argv[3];
(async()=>{const b=await chromium.launch();fs.mkdirSync(O,{recursive:true});
for(const scheme of['light','dark']){const c=await b.newContext({viewport:{width:412,height:867},deviceScaleFactor:2,colorScheme:scheme,hasTouch:true,isMobile:true,locale:'he-IL'});
 const errs=[];const open=async n=>{const p=await c.newPage();p.on('pageerror',e=>errs.push(n+': '+e));p.on('console',m=>{if(m.type()=='error')errs.push(n+': '+m.text())});await p.route('**/*',r=>r.fulfill({contentType:'text/html; charset=utf-8',body:fs.readFileSync(`${A}/${n}.html`)}));await p.goto(`https://app-${n}.invalid/`);return p};
 const shot=(p,n)=>p.screenshot({path:`${O}/${n}_${scheme}.png`});
 let p=await open('tip');await p.fill('#sum','348');await p.tap('#more');await p.tap('#more');await p.waitForTimeout(400);await shot(p,'tip');
 p=await open('list');await shot(p,'list0');for(const t of['3 עגבניות','חלב','לחם','גבינה צהובה','עוף','נייר סופג','מלפפונים 5','גלידה','בלונים']){await p.fill('#t',t);await p.tap('#add button')}
 await p.tap('.item >> nth=1');await p.tap('.item >> nth=2');await p.waitForTimeout(500);await p.evaluate(()=>scrollTo(0,0));await shot(p,'list');
 p=await open('memory');const cards=await p.$$eval('.c',l=>l.map(x=>x.dataset.p));const pair=v=>cards.map((x,i)=>x==v?i:-1).filter(i=>i>=0);
 const u=[...new Set(cards)];for(const v of u.slice(0,3)){for(const i of pair(v)){await p.tap(`.c >> nth=${i}`);await p.waitForTimeout(150)}await p.waitForTimeout(500)}
 await p.tap(`.c >> nth=${pair(u[4])[0]}`);await p.waitForTimeout(500);await shot(p,'memory');await p.tap(`.c >> nth=${pair(u[4])[1]}`);await p.waitForTimeout(500);
 for(const v of u.filter((_,i)=>i>2&&i!=4)){for(const i of pair(v)){await p.tap(`.c >> nth=${i}`);await p.waitForTimeout(150)}await p.waitForTimeout(400)}await p.waitForTimeout(1300);await shot(p,'memory_win');
 p=await open('wheel');await shot(p,'wheel');await p.tap('#hub');await p.waitForTimeout(4800);await shot(p,'wheel_win');console.log('wheel',await p.textContent('#out'));
 p=await open('train');await p.waitForTimeout(300);await shot(p,'train0');await p.tap('#go');
 // A simple driver: steers to the passenger to get a long train.
 await p.evaluate(()=>{speed=9;window.bot=setInterval(()=>{if(mode!='play')return;const h=cells[0],d=h.b,opts=[d,[d[1],d[0]],[-d[1],-d[0]]];const n=o=>({x:(h.x+d[0]+o[0]+2*W)%W,y:(h.y+d[1]+o[1]+2*H)%H});
   const ok=o=>{const q=n(o);return !cells.some(c=>same(c,q))&&!rocks.some(r=>same(r,q))};const dist=o=>{const q=n(o);return Math.abs(q.x-food.x)+Math.abs(q.y-food.y)};const best=opts.filter(ok).sort((a,b)=>dist(a)-dist(b))[0];if(best){turns=[best];speed=9}},16)});
 await p.waitForTimeout(14000);await shot(p,'train');console.log('train riders',await p.textContent('#n'));await p.evaluate(()=>{clearInterval(bot);rocks.push({x:(cells[0].x+2*cells[0].b[0]+W)%W,y:(cells[0].y+2*cells[0].b[1]+H)%H,k:0});rocks.push({x:(cells[0].x+cells[0].b[0]+W)%W,y:(cells[0].y+cells[0].b[1]+H)%H,k:1})});await p.waitForTimeout(1600);await shot(p,'train_over');
 console.log(scheme,'errors:',errs);await c.close()}
await b.close()})().catch(e=>{console.error(e);process.exit(1)})
