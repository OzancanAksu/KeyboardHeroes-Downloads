'use strict';
// Drives the installed Store package through WebView2's debugging port. The game page is a
// small stand-in and the server says it is newer than the app; no account is needed.
const {execFileSync}=require('node:child_process'),fs=require('node:fs');
const [port,app,picture]=process.argv.slice(2),wait=ms=>new Promise(r=>setTimeout(r,ms));
const until=async(what,test)=>{let last='';for(let i=0;i<120;i++){try{if(last=await test()){console.log('ok: '+what);return;}}catch(e){last=e.message;}await wait(500);}throw Error('FAIL: '+what+' ('+last+')');};
const expect=(what,ok)=>{if(!ok)throw Error('FAIL: '+what);console.log('ok: '+what);};
const powershell=command=>execFileSync('powershell',['-NoProfile','-Command',command],{encoding:'utf8',timeout:40000});
(async()=>{
 let target;
 await until('the launcher opened',async()=>target=(await (await fetch('http://127.0.0.1:'+port+'/json')).json()).find(t=>t.type==='page'&&t.url.endsWith('/launcher')));
 const ws=new WebSocket(target.webSocketDebuggerUrl);await new Promise((r,j)=>{ws.onopen=r;ws.onerror=j;});
 let id=0;const open=new Map();
 const send=(method,params={})=>new Promise((r,j)=>{open.set(++id,[r,j]);ws.send(JSON.stringify({id,method,params}));setTimeout(()=>j(Error('no answer to '+method+' '+(params.expression||''))),15000).unref();});
 const answer=(requestId,type,body)=>send('Fetch.fulfillRequest',{requestId,responseCode:200,responseHeaders:[{name:'Content-Type',value:type}],body:Buffer.from(body).toString('base64')});
 ws.onmessage=event=>{
  const m=JSON.parse(event.data);
  if(m.id){const [r,j]=open.get(m.id);m.error?j(Error(m.error.message)):r(m.result);}
  else if(m.method==='Fetch.requestPaused'){
   if(new URL(m.params.request.url).pathname==='/version')answer(m.params.requestId,'application/json','{"version":"2.2.7","release":"99.0.0","content":"99.0.0"}');
   else answer(m.params.requestId,'text/html','<!doctype html><title>stand-in</title><div class="game-shell"><canvas id="arena"></canvas></div><script>var net={}</script>');
  }
 };
 const run=async expression=>(await send('Runtime.evaluate',{expression,returnByValue:true,userGesture:true})).result.value;
 await send('Fetch.enable',{patterns:[{urlPattern:'*://keyboardheroes.com.tr/play*'},{urlPattern:'*://keyboardheroes.com.tr/version*'}]});
 expect('the server can tell that this is the Store app',/ KeyboardHeroesDesktop\/\d+\.\d+\.\d+ KeyboardHeroesStore\/\d+\.\d+\.\d+$/.test(await run('navigator.userAgent')));
 expect('the first start follows the language of Windows',await run('window.__KEYBOARDHEROES_LANGUAGE')==='en');
 await until('the launcher page is complete',()=>run('document.readyState==="complete"&&!!window.khLauncher'));
 // A newer website version must neither start an update nor lock the player out.
 await run('window.states=[];{const real=khLauncher.setUpdate;khLauncher.setUpdate=(...a)=>{states.push(a.join("|"));return real.apply(khLauncher,a);};}chrome.webview.postMessage("launcher-retry")');
 await until('a newer server does not lock the Store app out',async()=>{if(await run('states.some(s=>s.startsWith("ready"))'))return true;throw Error(await run('states.join(" ; ")'));});
 expect('no app update is offered',await run('states.every(s=>/^(?:checking|ready)/.test(s))'));
 if(picture){await wait(2500);powershell(`Add-Type -AssemblyName System.Windows.Forms,System.Drawing;$b=[Windows.Forms.Screen]::PrimaryScreen.Bounds;$i=New-Object Drawing.Bitmap $b.Width,$b.Height;[Drawing.Graphics]::FromImage($i).CopyFromScreen($b.Location,[Drawing.Point]::Empty,$b.Size);$i.Save('${picture}',[Drawing.Imaging.ImageFormat]::Jpeg)`);console.log('ok: picture '+fs.statSync(picture).size);}
 // Pages outside the game stay outside: the legal ones open in the browser, others nowhere.
 await run('window.open("https://keyboardheroes.com.tr/terms?lang=en");window.open("https://keyboardheroes.com.tr/setup");location.href="https://keyboardheroes.com.tr/setup"');
 const browsers=()=>powershell("Get-CimInstance Win32_Process | Where-Object {$_.Name -ne 'powershell.exe'} | ForEach-Object {$_.CommandLine}");
 await until('the terms open in the browser',async()=>browsers().includes('keyboardheroes.com.tr/terms?lang=en'));
 expect('the website download does not open',!browsers().includes('keyboardheroes.com.tr/setup')&&await run('location.pathname')==='/launcher');
 // The launcher opens the browser and listens; this test answers in the browser's place.
 const listening=()=>execFileSync('netstat',['-ano','-p','TCP'],{encoding:'utf8'}).split('\n').map(l=>l.trim().split(/\s+/)).filter(l=>l[3]==='LISTENING'&&l[4]===app&&l[1].startsWith('127.0.0.1:')).map(l=>l[1].split(':')[1]);
 let back;
 await until('the app waits for the browser',async()=>{
  await run('window.khGoogle={receive:a=>window.answer=a};chrome.webview.postMessage("google-signin:'+'a'.repeat(43)+':en")');
  await wait(1500);back=listening()[0];return !!back;
 });
 const page=await fetch('http://127.0.0.1:'+back+'/?code=test-1.x');
 expect('the browser page',page.status===200&&(await page.text()).includes('Google sign-in is done'));
 await until('the answer reaches the launcher page',async()=>await run('window.answer&&window.answer.code')==='test-1.x');
 const at='location.pathname+(innerWidth>=screen.width&&innerHeight>=screen.height?" full":" window")';
 const play=async()=>{await run('location.pathname==="/launcher"&&chrome.webview.postMessage("launcher-play")');return await run(at)==='/play full';};
 await until('the game fills the screen',play);
 await run('location.href="/launcher"');
 await until('signing out returns to the framed launcher',async()=>await run(at)==='/launcher window');
 await until('playing again works after signing in',play);
 await run('chrome.webview.postMessage("quit-app")').catch(()=>{});
 await until('the close button ends the app',()=>fetch('http://127.0.0.1:'+port+'/json').then(()=>false,()=>true));
 process.exit(0);
})().catch(error=>{console.error(error.message);process.exit(1);});
