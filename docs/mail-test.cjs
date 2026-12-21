// Loopback-only SMTP sink, temporary TLS certificate, synthetic H2 accounts.
const fs=require('fs'),tls=require('tls'),crypto=require('crypto'),cp=require('child_process'),path=require('path'),assert=require('assert/strict');
const bin=path.join(process.env.JAVA_HOME,'bin'),dir=fs.mkdtempSync(path.resolve('server/target/smtp-')),pfx=path.join(dir,'qa.p12'),passphrase=crypto.randomBytes(16).toString('hex'),sleep=t=>new Promise(r=>setTimeout(r,t))
let app,sink,received=''
;(async()=>{
cp.execFileSync(path.join(bin,'keytool.exe'),['-genkeypair','-alias','loopback','-dname','CN=localhost','-ext','SAN=ip:127.0.0.1','-validity','1','-keyalg','RSA','-storetype','PKCS12','-keystore',pfx,'-storepass',passphrase],{stdio:'ignore',windowsHide:true})
sink=tls.createServer({pfx:fs.readFileSync(pfx),passphrase},sock=>{
 let pending='',auth=0,body=false,data=''
 const reply=s=>sock.write(s+'\r\n')
 reply('220 localhost ESMTP')
 sock.on('data',buf=>{
 pending+=buf
 while(pending.includes('\r\n')){
 const i=pending.indexOf('\r\n'),line=pending.slice(0,i);pending=pending.slice(i+2)
 if(body){if(line!=='.'){data+=line+'\r\n';continue}
 const text=Buffer.from(data.split('\r\n\r\n')[1]||'','base64').toString()
 received=text.match(/\d{6}/)?.[0]||'';body=false;reply('250 accepted');continue}
 if(auth){reply(--auth?'334 UGFzc3dvcmQ6':'235 success');continue}
 if(line.startsWith('EHLO'))reply('250-localhost\r\n250 AUTH LOGIN')
 else if(line.startsWith('AUTH LOGIN')){auth=2;reply('334 VXNlcm5hbWU6')}
 else if(line==='DATA'){body=true;reply('354 go')}
 else if(line==='QUIT'){reply('221 bye');sock.end()}
 else reply('250 OK')
 }
 })
})
await new Promise(r=>sink.listen(0,'127.0.0.1',r))
app=cp.spawn(path.join(bin,'java.exe'),['-Djavax.net.ssl.trustStore='+pfx,'-Djavax.net.ssl.trustStorePassword='+passphrase,'-jar','server/target/syncmusic-web-3.0.0.jar','--server.address=127.0.0.1','--server.port=18792','--spring.datasource.url=jdbc:h2:mem:mail;MODE=MySQL;DATABASE_TO_LOWER=TRUE'],{windowsHide:true,env:{SystemRoot:process.env.SystemRoot,TEMP:dir,TMP:dir,SYNCMUSIC_SMTP_HOST:'127.0.0.1',SYNCMUSIC_SMTP_PORT:String(sink.address().port),SYNCMUSIC_SMTP_MODE:'ssl',SYNCMUSIC_SMTP_FROM:'sender@example.invalid',SYNCMUSIC_SMTP_USER:'test',SYNCMUSIC_SMTP_PASSWORD:passphrase}})
const log=fs.createWriteStream('docs/mail-server.log');app.stdout.pipe(log);app.stderr.pipe(log)
const base='http://127.0.0.1:18792/api/auth'
for(let n=0;n<80;n++){try{if((await(await fetch(base)).json()).mailConfigured)break}catch{}await sleep(250)}
async function post(data,route='/email',negative=false){
 const res=await fetch(base+route,{method:'POST',headers:{'X-SyncMusic':'web','Content-Type':'application/json'},body:JSON.stringify(data)})
 const result=await res.json().catch(()=>({}));assert.equal(res.ok&&result.ok!==false,!negative,(data.action||route)+' '+res.status);return result
}
const username='qauser',user={username,email:'tester@example.invalid',termsVersion:'review-2026-12-16',privacyRead:true}
const passwords=[0,1].map(()=>crypto.randomBytes(9).toString('hex')+'A1!')
for(const purpose of ['REGISTER','RESET']){
 received=''
 const req={...user,purpose}
 const {challenge}=await post({...req,action:'REQUEST'})
 for(let i=0;i<60&&!received;i++)await sleep(150)
 assert(received,'mail not received')
 await post({...req,action:'VERIFY',challenge,code:received==='000000'?'111111':'000000'},'/email',true)
 const {grant}=await post({...req,action:'VERIFY',challenge,code:received})
 const password=passwords[+(purpose==='RESET')]
 await post({...req,action:'FINISH',grant,nickname:'테스트 사용자',password})
 if(purpose==='RESET')await post({username,password:passwords[0]},'/login',true)
 assert((await post({username,password},'/login')).profile.verified)
 console.log(purpose,'TLS mail, wrong-code rejection, verification and login PASS')
}
})().catch(e=>{console.error(e.message);process.exitCode=1}).finally(()=>{app?.kill();sink?.close();fs.rmSync(pfx,{force:true});if(!fs.readdirSync(dir).length)fs.rmdirSync(dir)})