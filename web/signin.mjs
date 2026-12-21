import {spawn} from 'node:child_process'
import {chromium} from 'playwright-core'
import assert from 'node:assert/strict'
import fs from 'node:fs'

import {execFileSync} from 'node:child_process'
import {randomBytes} from 'node:crypto'
import {pathToFileURL} from 'node:url'
import {tmpdir} from 'node:os'
import {once} from 'node:events'
const env=process.env,bin=env.JAVA_HOME+'/bin/',root='https://127.0.0.1:18768'
env.TEST_SECRET=randomBytes(18).toString('hex')+'aB1!'
const probe=mode=>execFileSync(bin+'java.exe',['-cp','.;BOOT-INF/lib/*','LegacyProbe',mode],{cwd:env.LEGACY_COMPAT||'../compat',windowsHide:true})
assert.match(env.TEST_DB||'',/^syncmusic_test_[0-9a-f]{8}$/)
assert(env.SYNC_DB_URL?.startsWith('jdbc:mysql://127.0.0.1:33764/'+env.TEST_DB+'?'))
env.SYNC_ADMIN_EMAIL="bridge@example.invalid"
probe('seed')
const mysql=input=>execFileSync(process.env.TEST_MYSQL,['--no-defaults','--host=127.0.0.1','--port=33764','-uwebtest','--batch','--skip-column-names','--default-character-set=utf8mb4',process.env.TEST_DB],{input,encoding:'utf8',windowsHide:true,stdio:['pipe','pipe','ignore']}).trim()
const history=()=>mysql('select version,checksum from flyway_schema_history order by installed_rank')
const initial=history()
const wav=Buffer.alloc(650044)
wav.write('RIFF');wav.write('WAVEfmt ',8);wav.write('data',36)
for(const [i,n] of [[4,650036],[16,16],[20,65537],[24,16000],[28,32000],[32,1048578],[40,650000]])wav.writeUInt32LE(n,i)
for(let i=44;i<wav.length;i+=2)wav.writeInt16LE(Math.sin(i*.08)*550,i)
const hex=wav.subarray(0,120).toString('hex')
for(let id of [1,2])mysql("INSERT INTO songs(title,artist,file_name,file_hash,duration_ms,file_size,mime_type) VALUES('Old track','Archive','old.wav',sha2('"+id+"',256),1000,120,'audio/wav'); INSERT INTO song_files(song_id,file_data) VALUES("+id+",unhex('"+hex+"'))")
mysql('INSERT INTO user_uploads(user_id,song_id) VALUES(1,1)')
const folder=fs.mkdtempSync(tmpdir()+'/sync8-'),store=folder+'/test.p12'
Object.assign(env,{SYNC_TLS_PASSWORD:randomBytes(16).toString('hex'),SYNC_TLS_STORE:pathToFileURL(store).href,SPRING_PROFILES_ACTIVE:'tls',SYNC_TLS_PORT:'18768'})
execFileSync(bin+'keytool.exe',['-genkeypair','-alias','tls','-dname','CN=127.0.0.1','-keyalg','RSA','-ext','SAN=ip:127.0.0.1','-validity','1','-keystore',store,'-storetype','PKCS12','-storepass:env','SYNC_TLS_PASSWORD'],{windowsHide:true})
let server
const log=fs.createWriteStream('../docs/legacy-server.log')
const browsers=await Promise.all([chromium.launch(),chromium.launch()])
const [p,q]=await Promise.all(browsers.map(b=>b.newPage({ignoreHTTPSErrors:true,viewport:{width:1440,height:930}})))
const btn=(page,name)=>page.getByRole('button',{name,exact:true}).first()
const media=page=>page.locator('audio[data-shared]')
const wait=ms=>new Promise(r=>setTimeout(r,ms))
const sync=async label=>{
 const pos=await Promise.all([p,q].map(page=>media(page).evaluate(a=>a.currentTime)))
 console.log(label,pos,'offset ms',Math.round(Math.abs(pos[0]-pos[1])*1000))
 assert(pos.every(x=>x>0)&&Math.abs(pos[0]-pos[1])<.32)
}
const hear=async page=>page.waitForFunction(()=>{let a=document.querySelector('audio[data-shared]');return a.currentTime>.15&&!a.paused&&a.readyState>=2},null,{timeout:26000})
const snap=(page,name)=>page.screenshot({path:'../server/target/'+name+'.png'})

async function boot(){
 server=spawn(bin+'java.exe',['-jar','../server/target/syncmusic-web-3.0.0.jar'],{windowsHide:true})
 server.stdout.pipe(log,{end:false});server.stderr.pipe(log,{end:false})
 for(let i=0;i<90;i++){try{if((await p.request.get(root)).ok())return}catch{}if(server.exitCode!==null)break;await wait(300)}
 throw Error('boot')
}
try{
 await boot()
 assert.equal(history(),initial,"Legacy migration history changed")
 const headers={'X-SyncMusic':'web'}
 assert.equal((await q.request.get(root+'/api/admin')).status(),401)
 for(const [page,username] of [[p,'bridgeuser'],[q,'bridgeother']]){
 await page.goto(root+'/login')
 await page.getByPlaceholder('아이디 입력').fill(username)
 await page.getByPlaceholder('비밀번호 입력').fill(env.TEST_SECRET)
 await page.locator('.authform button[type=submit]').click()
 await page.locator('.studio .sigLogo').waitFor({timeout:7000})
 assert.equal(new URL(page.url()).pathname,'/')
 assert((await page.context().cookies()).some(c=>c.secure&&c.httpOnly))
 } const get=(page,path,range)=>page.request.get(root+path,{headers:range?{Range:'bytes='+range}:{}})
 assert.equal(await (await get(p,'/api/admin/access')).json(),true)
 assert.equal(await (await get(q,'/api/admin/access')).json(),false)
 assert.equal((await get(q,'/api/admin')).status(),403)
 const overview=await get(p,'/api/admin')
 assert.equal(overview.status(),200)
 assert.equal((await overview.json()).total,2)
 await p.locator('header .pop > button').click()
 await btn(p,'관리자 페이지').click()
 await p.locator('h1').filter({hasText:'운영 현황'}).waitFor({timeout:10000})
 await p.getByText('bridgeother',{exact:false}).first().waitFor({timeout:10000})
 console.log('PASS admin anonymous=401, member=403, verified owner=200, local UI')
 await p.goto(root);await p.locator('.studio').waitFor()
 const upload=buffer=>p.request.post(root+'/api/uploads',{headers,multipart:{file:{name:'Midnight.wav',mimeType:'audio/wav',buffer}}})
 assert.equal((await p.request.post(root+'/api/uploads')).status(),403)
 assert.equal((await upload(Buffer.alloc(120))).status(),400)
 let r=await upload(wav);assert.equal(r.status(),200)
 const {url}=await r.json()
 assert((await (await get(p,url,'524280-524320')).body()).equals(wav.subarray(524280,524321)))
 assert((await (await get(p,url,'-42')).body()).equals(wav.subarray(-42)))
 assert.equal((await get(p,url,'900000-')).status(),416)
 assert.equal((await get(q,url)).status(),404)
 assert.equal((await get(q,'/api/legacy/1')).status(),404)
 assert.equal((await get(p,'/api/legacy/2')).status(),404)
 assert.equal((await (await get(p,'/api/legacy/1')).body()).toString('hex'),hex)
 console.log('PASS login HTTPS owner ranges')
 await p.goto(root);await p.locator('aside button').nth(1).click();assert.equal(await p.locator('input[type=file]').count(),0);await p.locator('aside').getByText('마이페이지',{exact:true}).click();await p.getByRole('button',{name:'내 음악',exact:true}).click();await p.locator('.listen').filter({hasText:'Midnight'}).first().waitFor({timeout:5000});await snap(p,'upload8');await p.locator('.listen').first().click();await p.waitForFunction(()=>document.querySelector('footer audio').currentTime>0.05)
 await p.locator('header .pop > button').click()
 await p.locator('header .panel').getByText('내 계정',{exact:true}).click()
 await p.getByRole('button',{name:'로그아웃'}).click()
 await p.locator('.guestEntry').waitFor({timeout:7000})
 probe('validate');console.log('PASS legacy credentials, migration history, login page, upload playback, logout')}finally{server?.kill();await Promise.all(browsers.map(b=>b.close()));fs.unlinkSync(store);fs.rmdirSync(folder)}
