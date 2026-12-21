// Local isolated DB. Real Audius responses. No interception, sign-in or mail.
const fs=require("fs"),path=require("path"),assert=require("node:assert/strict"),{chromium}=require("../web/node_modules/playwright-core")
const root='http://127.0.0.1:18795',sleep=ms=>new Promise(r=>setTimeout(r,ms))
const server=require("node:child_process").spawn(path.join(process.env.JAVA_HOME,"bin","java.exe"),["-jar","server/target/syncmusic-web-3.0.0.jar","--server.address=127.0.0.1","--server.port=18795","--spring.datasource.url=jdbc:h2:mem:live;MODE=MySQL;DATABASE_TO_LOWER=TRUE"],{windowsHide:true,env:{SystemRoot:process.env.SystemRoot,TEMP:process.env.TEMP,TMP:process.env.TMP}})
const log=fs.createWriteStream('docs/live-server.log');server.stdout.pipe(log);server.stderr.pipe(log)
let b
async function browser(){
 const page=await b.newPage({viewport:{width:1366,height:768},serviceWorkers:'block'})
 page.setDefaultTimeout(12000)
 page.on("response",r=>{if(r.status()>=400||r.request().resourceType()==="media")console.log('response',new URL(r.url()).hostname,r.status(),r.request().resourceType())})
 page.on('requestfailed',r=>{if(r.resourceType()==='media')console.log('media error',new URL(r.url()).hostname,r.failure().errorText)})
 page.on("pageerror",e=>console.log('browser error',e.name))
 await page.goto(root);await page.locator('.guestEntry').click();await page.locator('.studio').waitFor()
 return page
}
;(async()=>{try{
 for(let i=0;i<90;i++){if(server.exitCode!==null)throw Error('server stopped');try{if((await fetch(root+'/healthz')).ok)break}catch{}await sleep(300)}
 b=await chromium.launch({executablePath:process.env.QA_CHROME||undefined,args:['--mute-audio','--autoplay-policy=no-user-gesture-required']})
 const p=await browser(),input=p.locator('header input')
 const response=p.waitForResponse(r=>r.url().includes('/api/search?'),{timeout:30000})
 await input.fill(process.env.TEST_QUERY||'night');await input.press("Enter")
 const res=await response;assert.equal(res.status(),200);const list=await res.json();console.log('public tracks',list.length);assert(list.length>0)
 const song=p.locator('.browser .listen'),audio=p.locator('footer audio')
 const playing=()=>p.waitForFunction(()=>{const a=document.querySelector('footer audio');return !a.paused&&a.readyState>=2&&a.currentTime>.5},null,{timeout:22000})
 let index=-1
 for(let i=0;i<Math.min(list.length,3);i++){
 await song.nth(i).click()
 try{await playing();index=i;break}catch{console.log('play failed',i,await audio.evaluate(a=>a.error?.code))}
 }
 assert(index>=0,'No playable song')
 const len=await audio.evaluate(a=>a.duration);console.log('personal playback seconds',len)
 await p.locator('footer .controls button').nth(2).click();assert(await audio.evaluate(a=>a.paused))
 await p.locator('footer .sigRail input').press('Shift+ArrowRight')
 await p.waitForFunction(()=>document.querySelector('footer audio').currentTime>4)
 await p.locator('footer .controls button').nth(2).click();await playing();console.log('PASS pause/seek/resume')
 const q=await browser()
 for(const t of [p,q]){await t.locator("aside").getByText("함께 듣기",{exact:true}).click();await t.getByPlaceholder('방에서 사용할 이름').fill(t===p?'호스트':'참여자')}
 await p.getByPlaceholder('음악방 이름').fill('동기화 확인');await p.getByRole('button',{name:'방 만들기'}).click()
 await q.locator('.available button').first().click();await q.locator('.compose').waitFor()
 const field=p.locator('.addShared input').first();await field.fill(process.env.TEST_QUERY||"night");await field.press("Enter")
 await p.locator('.candidate').filter({hasText:list[index].song.title}).first().click({timeout:30000})
 await q.locator('.sharedRow').first().waitFor()
 for(const t of [p,q])await t.locator('.listenNow').click()
 for(const [i,t] of [p,q].entries()){
  t.on('console',line=>{if(line.text().startsWith('media:'))console.log(i,line.text())})
  await t.locator('audio[data-shared]').evaluate(a=>{
   const start=performance.now()
   for(const event of ['playing','pause','error','loadedmetadata','waiting','stalled','seeked'])a.addEventListener(event,()=>console.log('media:',Math.round(performance.now()-start),event,a.readyState,a.currentTime.toFixed(2),a.error?.code||0))
  })
 }
 await p.locator('footer .controls button').nth(2).click()
 await Promise.all([p,q].map(t=>t.waitForFunction(()=>{const a=document.querySelector('audio[data-shared]');return a.currentTime>.5&&!a.paused},null,{timeout:35000}))).catch(async error=>{for(const t of [p,q])console.log(await t.locator("audio[data-shared]").evaluate(a=>({ready:a.readyState,time:a.currentTime,paused:a.paused,error:a.error?.code,notice:document.querySelector(".warning")?.textContent})));throw error})
 const diffs=[]
 const seconds=Math.min(120, Math.max(12,Number(process.env.SAMPLE_SECONDS)||12),Math.floor(len)-5)
 assert(seconds>=12)
 let previous=[0,0]
 for(let i=0;i<seconds;i++){
 await sleep(1000);const [a,c]=await Promise.all([p,q].map(t=>t.locator('audio[data-shared]').evaluate(a=>a.paused?-1:a.currentTime)))
 assert(a>previous[0]&&c>previous[1],"shared playback stalled");previous=[a,c];diffs.push(Math.round(Math.abs(a-c)*1000))}
 const order=[...diffs].sort((a,b)=>a-b)
 const pct=n=>order[Math.ceil(n*order.length)-1]
 const stats={samples:diffs.length,p50:pct(.5),p95:pct(.95),p99:pct(.99),max:order.at(-1)}
 fs.writeFileSync('docs/live-metrics.json',JSON.stringify({unit:'ms',stats,diffs},null,2))
 console.log("shared currentTime difference ms",JSON.stringify(stats));assert(Math.max(...diffs)<320);console.log("PASS live listening")
 }finally{server.kill();await b?.close()}})().catch(e=>{console.error(e.message.slice(0,280));process.exitCode=1})