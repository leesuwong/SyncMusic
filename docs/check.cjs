const {chromium}=require('../web/node_modules/playwright-core'),path=require('path'),fs=require('fs'),assert=require('node:assert/strict')
const slow=process.argv.includes('--slow-start')
const root='http://127.0.0.1:18786',sleep=ms=>new Promise(r=>setTimeout(r,ms)),errors=[],checks=[]
const wav=Buffer.alloc(261*16000+44);wav.write('RIFF');wav.write('WAVEfmt ',8);wav.write('data',36)
for(const [i,n] of [[4,wav.length-8],[16,16],[20,65537],[24,8000],[28,16000],[32,1048578],[40,wav.length-44]])wav.writeUInt32LE(n,i)
for(let k=44;k<wav.length;k+=2)wav.writeInt16LE(Math.round(Math.sin(k*.18)*(1+Math.sin(k*.00001))*580),k)
const btn=(p,name)=>p.getByRole('button',{name,exact:true}).first()
const click=async(p,name)=>btn(p,name).click()
const capture=async(p,name)=>{await p.evaluate(()=>document.fonts.ready);await p.waitForTimeout(760);await p.screenshot({path:'docs/screens/'+name+'.png'});console.log(name)}
async function media(p){
p.setDefaultTimeout(6000)
p.on('pageerror',e=>errors.push(e.message));p.on('console',m=>{if(m.type()==='error')errors.push(m.text())})
await p.route('https://art.example.invalid/**',r=>r.request().url().endsWith('/7.png')?r.fulfill({headers:{'access-control-allow-origin':'*'},body:"broken image",contentType:"image/png"}):r.fulfill({headers:{'access-control-allow-origin':'*'},path:'server/target/art/'+r.request().url().split('/').pop(),contentType:'image/png'}))
await p.route('**/api/stream/*',r=>{let start=Number(r.request().headers().range?.match(/bytes=(\d+)/)?.[1]||0);return r.fulfill({status:206,headers:{'accept-ranges':'bytes','content-range':'bytes '+start+'-'+(wav.length-1)+'/'+wav.length},contentType:'audio/wav',body:wav.subarray(start)})})
await p.goto(root);await btn(p,'게스트로 계속하기').waitFor()}
async function inspect(p,name){
const info=await p.evaluate(()=>{const delta=s=>{const e=document.querySelector(s);return e?e.scrollWidth-e.clientWidth:0};const box=s=>document.querySelector(s)?.getBoundingClientRect();let boxLP=box('.album .record'),sleeve=box('.album .sleeve'),bottom=box('footer')
return {w:innerWidth,h:innerHeight,overflow:['html','.shell','main','article','.roomgrid','.shared','.together','footer','header'].filter(s=>delta(s)>2),square:!boxLP||Math.abs(boxLP.width-boxLP.height)<2&&Math.abs(sleeve.width-sleeve.height)<2,dock:!bottom||bottom.bottom<=innerHeight+2&&box('main').bottom<=bottom.top+1}})
checks.push({name,...info});if(info.overflow.length||!info.square||!info.dock)console.log('layout issue',name,info)}
;(async()=>{
const jdk=path.join(process.env.JAVA_HOME,'bin'),qa=path.resolve('server/target/qa')
const exec=(tool,args,cwd)=>require('node:child_process').execFileSync(path.join(jdk,tool+'.exe'),args,{cwd,windowsHide:true})
fs.mkdirSync(qa,{recursive:true});fs.mkdirSync('docs/screens',{recursive:true})
exec('jar',['xf','../syncmusic-web-3.0.0.jar','BOOT-INF/lib'],qa)
exec('javac',['-encoding','UTF-8','-cp','server/target/classes;server/target/qa/BOOT-INF/lib/*','-d',qa,'docs/SignatureFixture.java'],process.cwd())
const b=await chromium.launch({executablePath:process.env.QA_CHROME||undefined,args:['--mute-audio','--autoplay-policy=no-user-gesture-required']})
const p=await b.newPage({recordVideo:process.env.RECORD?{dir:'server/target/recordings',size:{width:1152,height:720}}:undefined,hasTouch:true,viewport:{width:1440,height:900},serviceWorkers:'block'}),q=await b.newPage({serviceWorkers:'block'})
const log=fs.createWriteStream('docs/qa-server.log'); const server=require('node:child_process').spawn(path.join(jdk,'java.exe'),['-cp','server/target/qa;server/target/classes;server/target/qa/BOOT-INF/lib/*','syncmusic.SignatureFixture'],{windowsHide:true}); server.stdout.pipe(log);server.stderr.pipe(log)
try{
for(let i=0;i<65;i++){await sleep(220);if(fs.readFileSync('docs/qa-server.log','utf8').includes('SIGNATURE_READY'))break;if(server.exitCode!=null) throw Error('boot')}
if(!fs.existsSync('server/target/art/7.png')){
const art=await b.newPage({viewport:{width:1440,height:940},deviceScaleFactor:2})
fs.mkdirSync('server/target/art',{recursive:true})
for(let j=0;j<8;j++){
 const bg=['#d68e9c','#5c92ca','#7d9c76','#d08054','#463871','#fa9664','#92b4b5','#657bac'][j]
 await art.setContent('<div style="width:360px;height:360px;background:linear-gradient(20deg,'+bg+',#ffe8cf);color:white;display:grid;place-items:center;font:italic 48px Georgia">Track 0'+(j+1)+'</div>')
 await art.locator("div").screenshot({path:'server/target/art/'+j+'.png'})
}
await art.close()}
await p.route('**/api/search?*',r=>r.fulfill({json:[{song:{externalId:'demo1',title:'Blue Hour',artist:'Yunseo'},cover:'https://art.example.invalid/1.png'}]}))
await media(p);assert.equal((await (await p.request.get(root+'/api/auth')).json()).mailConfigured,false);await capture(p,'login')
await click(p,'회원가입');assert(await btn(p,'인증번호 받기').isDisabled());await capture(p,'signup');await click(p,'로그인으로 돌아가기');await click(p,'게스트로 계속하기');await p.locator('.studio').waitFor()
const post=async data=>{const r=await p.request.post(root+'/api/music',{headers:{'X-SyncMusic':'web'},data});assert(r.ok(),JSON.stringify(data)+' '+r.status());return r.json()}
await p.request.get(root+'/api/music')
let id;for(const [name,ids] of [['나른한 오후',[2,5,1,0]],['새벽 드라이브',[4,7,3]],['주말의 여유',[1,6,0]]]){
id=(await post({op:'create',name})).id
for(const j of ids)await post({op:'add',list:id,url:'/api/stream/demo'+j})}
for(let j=6;j>=0;j--){const url='/api/stream/demo'+j
if([0,2,3,4].includes(j))await post({op:'like',url})
if(j){const {token}=await post({op:'prepare',url});await post({op:'started',token})}}
await p.reload();await p.locator('.sigRecent .sigCard').first().waitFor();if(!slow){await capture(p,'idle');await click(p,'다크 모드');await capture(p,'dark-idle');await click(p,'라이트 모드')
await click(p,'좋아요');await p.locator('.playrow').filter({hasText:'Late Evening'}).click();await p.waitForFunction(()=>document.querySelector('footer audio').currentTime>0)
await click(p,'홈');const rail=p.locator('footer .sigRail input')
await sleep(750);const box=await rail.boundingBox();await p.mouse.move(box.x+20,box.y+12);await p.mouse.down();await p.mouse.move(box.x+box.width*.37,box.y+12,{steps:6});await p.mouse.up();await p.mouse.move(0,0)
await p.waitForFunction(()=>document.querySelector('footer audio').currentTime>80)
await capture(p,'playing')
const card=p.locator('.sigRecent>div').first()
assert.equal(await card.locator('.songtools').evaluate(e=>getComputedStyle(e).opacity),'0')
await card.locator('.sigCard').focus();await sleep(300);assert.equal(await card.locator('.songtools').evaluate(e=>getComputedStyle(e).opacity),'1')
await card.locator('.sigCard').blur()
const tone=()=>p.locator('.studio').evaluate(e=>e.style.getPropertyValue('--album-tone'))
const initialTone=await tone()
assert(await p.locator('.rotor .label img').count()>0)
await p.locator('.sigRecent .sigCard').filter({hasText:'Blue Hour'}).first().click()
await p.locator('.studio h1').filter({hasText:'Blue Hour'}).waitFor()
await sleep(1200);assert.notEqual(await tone(),initialTone);await capture(p,'ocean')
await p.locator('.sigRecent .sigCard').filter({hasText:'Late Evening'}).first().click()
await sleep(1050);await rail.press('ArrowRight')
if(process.argv[2]==='short')return
const rot=()=>p.locator('.studio .rotor').evaluate(e=>getComputedStyle(e).transform)
const before=await rot();await sleep(250);assert.notEqual(before,await rot())
await p.locator('.sigPrimary').click();await sleep(1450);const paused=await rot();await sleep(420);assert.equal(paused,await rot());await p.locator('.sigPrimary').click()
await click(p,'다크 모드');await capture(p,'dark');await click(p,'라이트 모드')
for(const [width,height] of [[1920,1080],[1536,864],[1440,900],[1366,768],[1024,768],[768,1024],[430,932],[390,844],[360,800],[344,882],[844,390],[320,730],[884,1104]]){
await p.setViewportSize({width,height});await sleep(180);await inspect(p,'home');if([390,768,320].includes(width))await capture(p,'mobile'+width)}
await p.setViewportSize({width:390,height:844});await sleep(350);await click(p,'전체 플레이어 열기');await capture(p,'expanded');const touchBox=await rail.boundingBox()
await p.touchscreen.tap(touchBox.x+touchBox.width*.6,touchBox.y+12)
await p.waitForFunction(()=>document.querySelector('footer audio').currentTime>145)
console.log("seeked");await p.locator(".shrink").click();await p.setViewportSize({width:1440,height:900});await p.locator("aside").getByText("보관함",{exact:true}).click();await capture(p,'library')
await click(p,'나른한 오후');await capture(p,'playlist')
const songs=p.locator('.musicrow .playrow');const first=await songs.first().innerText()
await p.locator('.grip').first().dragTo(songs.nth(2))
await songs.nth(2).filter({hasText:first.split('\n')[0]}).waitFor()
await p.locator('.grip').nth(2).press('Alt+ArrowUp');await songs.nth(1).filter({hasText:first.split('\n')[0]}).waitFor()
await p.locator('.musicrow .pop button').first().click();await sleep(700);assert(await p.locator('.musicrow .panel').first().isVisible());await p.keyboard.press('Escape')
await p.locator('.musicrow .pop button').first().click();await p.getByText('목록에서 제거',{exact:true}).click()
await p.waitForFunction(()=>document.querySelectorAll('.musicrow').length===3)
await p.locator('.libFilter input').fill('Late Evening');assert.equal(await songs.count(),1)
await p.keyboard.press('Control+k');await p.keyboard.press('Escape');assert.equal(await p.locator('.suggestions').count(),0)
await p.keyboard.press('Control+k');await p.locator('header input').fill('새벽');await p.locator('.suggestions').getByText('새벽 드라이브').click();await p.locator('.playrow').filter({hasText:'매우 긴'}).click()
await click(p,'홈');await capture(p,'alternate');
await p.waitForFunction(()=>{const a=document.querySelector('footer audio');return !a.paused&&a.currentTime>.2})
assert.equal(await p.locator('.studio .sleeve img').count(),0)
assert(await p.locator('.studio .sleeve .sky').isVisible())
console.log('PASS broken album fallback during playback')
await p.setViewportSize({width:320,height:770});await sleep(540);await inspect(p,'long title');await p.setViewportSize({width:1440,height:900})
await p.locator('.sigRecent .sigCard').filter({hasText:'Blue Hour'}).first().click()
await p.waitForFunction(()=>document.querySelector('.studio .sleeve img')?.naturalWidth>0)
console.log('PASS valid cover after broken image')
await p.keyboard.press('Control+k');await p.locator('header input').fill('Blue');await p.locator('header input').press('Enter');await p.locator('.browser .listen').filter({hasText:'Blue Hour'}).waitFor()
await p.locator('aside').getByText('인기 차트').click();await p.locator('.playrow').first().waitFor()
await p.locator('aside').getByText('설정',{exact:true}).click();await capture(p,'settings');await click(p,'홈')
await click(p,'다크 모드');await p.reload();await p.locator('.shell[data-theme=Midnight] .studio').waitFor()
}
await q.route('**/api/music',async r=>{await sleep(600);await r.continue()},{times:1})
q.on("websocket",ws=>ws.on("framereceived",e=>{const {type}=JSON.parse(e.payload);if(["left","joined","error"].includes(type))console.log("guest event",type)}))
await media(q);await click(q,'게스트로 계속하기')
for(const t of [p,q]){await t.locator('aside nav button').filter({hasText:'함께 듣기'}).first().click();await t.getByPlaceholder('방에서 사용할 이름').fill(t===p?'수현':'민지')}
await p.getByPlaceholder('음악방 이름').fill('늦은 밤, 우리의 음악');await click(p,'방 만들기')
await q.locator('.available button').first().click();await q.locator('.compose').waitFor()
const add=p.locator('.addShared')
await add.getByText('좋아요',{exact:true}).click();await add.locator('.candidate').filter({hasText:'Late Evening'}).first().click()
await p.locator('.sharedRow').first().waitFor();await add.getByText('플레이리스트',{exact:true}).click()
await add.locator('.candidate:not(:disabled)').first().click()
await q.locator('.sharedRow').nth(1).waitFor();await p.locator('.communal h3 button').first().click()
if(slow)await q.route('**/api/stream/*',async r=>{await sleep(14000);await r.fallback()},{times:1})
for(const t of [p,q])await t.locator('.listenNow').click()
await p.locator('footer [aria-label="함께 듣기 재생"]').click()
const compare=async paused=>{await sleep(1200);const values=await Promise.all([p,q].map(t=>t.locator('audio[data-shared]').evaluate(a=>[a.currentTime,a.paused])))
console.log('shared',values);assert(values.every(v=>v[0]>0&&v[1]===paused)&&Math.abs(values[0][0]-values[1][0])<.32)}
if(slow){
 await sleep(15500)
 console.log("guest",await q.locator("audio[data-shared]").evaluate(a=>({time:a.currentTime,paused:a.paused,ready:a.readyState})))
 await compare(false);console.log('PASS 14s delayed stream start');return
}
await compare(false)
for(const [t,msg] of [[q,'오늘 선곡 너무 좋다 ☁️'],[p,'다음 곡도 같이 듣자!'],[q,'좋아, 이 곡은 내 목록에도 넣어야겠다']]){await t.locator('textarea').fill(msg);await t.locator('textarea').press('Enter');await p.locator('.log').getByText(msg).waitFor()}
assert(await q.locator('footer .sigRail input').isDisabled())
await p.locator('footer .sigRail input').press('ArrowRight')
await sleep(450);await p.locator('footer .sigRail input').click({position:{x:180,y:14}})
await compare(false)
await p.waitForFunction(()=>document.querySelector('footer .markers b')?.textContent==='2')
await p.locator('footer .markers').first().hover();await p.locator('.markerInfo').waitFor();await p.mouse.move(0,0)
await p.locator('.reportMenu button').first().click();await p.getByText('메시지 신고',{exact:true}).click();await p.locator('.safetySheet[open]').waitFor();await p.keyboard.press('Escape')
await p.locator('.roomhead').scrollIntoViewIfNeeded();await capture(p,'room');await click(p,'라이트 모드');await capture(p,'room-light');await click(p,'다크 모드');await click(p,'채팅 접기');await capture(p,'collapsed');await click(p,'채팅 열기')
await p.locator('footer [aria-label="함께 듣기 일시정지"]').click();await compare(true)
await p.locator('footer [aria-label="함께 듣기 재생"]').click();await compare(false)
const startedAt=Date.now(),reconnect=q.waitForEvent('websocket');server.stdin.write('x');await reconnect;await q.locator('.connected').waitFor()
await Promise.all([p,q].map(t=>t.waitForFunction(()=>{const a=document.querySelector('audio[data-shared]');return !a.paused&&!a.seeking&&a.readyState>=3})))
console.log('two players resumed ms',Date.now()-startedAt);await compare(false)
const nextSong=await p.locator('.sharedRow').nth(1).locator('button span div').first().evaluate(el=>el.firstChild.textContent)
await p.locator('footer [aria-label="다음 곡"]').click();await q.locator('.sharedInfo').getByText(nextSong.trim().split('\n')[0],{exact:true}).waitFor();await compare(false)
await p.locator('.syncCheck').click();await compare(false)
for(const width of [1440,1024,768,390,344,320,884]){await p.setViewportSize({width,height:850});await sleep(350);await inspect(p,'room');if(width===390)await capture(p,'mobile-chat')}
await p.setViewportSize({width:1440,height:900});await click(p,'홈');await compare(false)
await click(p,'개인 감상으로 전환');assert(await p.locator('audio[data-shared]').evaluate(a=>a.paused))
const offline=await b.newPage();await offline.goto(root)
await offline.waitForFunction(async()=>!!(await navigator.serviceWorker.getRegistration())?.active,{},{timeout:7000})
await offline.context().setOffline(true);await offline.goto(root+'/login');await offline.getByText('인터넷 연결을 기다리고 있어요').waitFor({timeout:5000});console.log('offline PASS')
assert.deepEqual(errors,[]);assert(checks.every(c=>!c.overflow.length&&c.square&&c.dock));console.log('PASS',checks.length)
} catch(e){console.error(String(e).slice(0,670));console.log(await p.locator('body').innerText().then(s=>s.slice(0,520)));await p.screenshot({path:'docs/failed.png'});throw e}
finally{server.kill();console.log('errors',errors.slice(0,4));if(!slow)fs.writeFileSync('docs/qa.json',JSON.stringify({checks,errors},null,2));const recording=await p.video()?.path();await p.context().close();await b.close();if(recording)fs.copyFileSync(recording,"docs/Signature.webm")}
})().catch(e=>{console.error(e);process.exitCode=1})
