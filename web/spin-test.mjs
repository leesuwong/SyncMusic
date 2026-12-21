import {chromium} from "playwright-core"
import {spawn} from "node:child_process"
import assert from 'node:assert/strict'
const server=spawn(process.env.JAVA_HOME+'/bin/java.exe',['-jar','../server/target/syncmusic-web-3.0.0.jar','--server.port=18788','--spring.datasource.url=jdbc:h2:mem:check;MODE=MySQL;DATABASE_TO_LOWER=TRUE'],{windowsHide:true,stdio:'ignore'})
const b=await chromium.launch()
try{
const root='http://127.0.0.1:18788'
for(let i=0;i<60;i++){try{if((await fetch(root)).ok)break}catch{}await new Promise(r=>setTimeout(r,350))}
for (let width of [1280,390,320]){
let p=await b.newPage({viewport:{width,height:800},reducedMotion:width===320?'reduce':'no-preference'})
p.setDefaultTimeout(5000)
await p.goto(root)
await p.getByPlaceholder('아이디 입력').fill('invalidtest')
await p.getByPlaceholder('비밀번호 입력').fill('invalidtest')
await p.locator('.authform button[type=submit]').click()
await p.locator('.failure').waitFor()
assert.equal(await p.locator('.entering').count(),0)
await p.locator('.guestEntry').click()
if(width!==320){
 await p.locator('.entering').waitFor()
 await p.waitForTimeout(460)
 await p.screenshot({path:'../server/target/spin'+width+'.png'})
}else assert.equal(await p.locator('.entering').count(),0)
await p.locator('.studio').waitFor()
console.log('PASS',width)
}
}finally{server.kill();await b.close()}
