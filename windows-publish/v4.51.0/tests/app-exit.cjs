'use strict';
// Drives the installed app through WebView2's debugging port. The game page is
// a small stand-in, so no account is needed and nothing is sent to the server.
const {execFileSync}=require('node:child_process');
const port=process.argv[2],app=process.argv[3],wait=ms=>new Promise(r=>setTimeout(r,ms));
const until=async(what,test)=>{for(let i=0;i<120;i++){if(await test().catch(()=>false)){console.log('ok: '+what);return;}await wait(500);}throw Error('FAIL: '+what);};
(async()=>{
 let target;
 await until('the launcher opened',async()=>target=(await (await fetch('http://127.0.0.1:'+port+'/json')).json()).find(t=>t.type==='page'&&t.url.endsWith('/launcher')));
 const ws=new WebSocket(target.webSocketDebuggerUrl);await new Promise((r,j)=>{ws.onopen=r;ws.onerror=j;});
 let id=0;const open=new Map();
 const send=(method,params={})=>new Promise((r,j)=>{open.set(++id,[r,j]);ws.send(JSON.stringify({id,method,params}));});
 const game='<!doctype html><title>stand-in</title><div class="game-shell"><canvas id="arena"></canvas></div><script>var net={}</script>';
 ws.onmessage=event=>{
  const m=JSON.parse(event.data);
  if(m.id){const [r,j]=open.get(m.id);m.error?j(Error(m.error.message)):r(m.result);}
  else if(m.method==='Fetch.requestPaused')send('Fetch.fulfillRequest',{requestId:m.params.requestId,responseCode:200,responseHeaders:[{name:'Content-Type',value:'text/html'}],body:Buffer.from(game).toString('base64')});
 };
 const run=async expression=>(await send('Runtime.evaluate',{expression,returnByValue:true})).result.value;
 await send('Fetch.enable',{patterns:[{urlPattern:'*://keyboardheroes.com.tr/play*'}]});
 // The launcher opens the browser and listens; this test answers in the browser's place.
 const listening=()=>execFileSync('netstat',['-ano','-p','TCP'],{encoding:'utf8'}).split('\n').map(l=>l.trim().split(/\s+/)).filter(l=>l[3]==='LISTENING'&&l[4]===app&&l[1].startsWith('127.0.0.1:')).map(l=>l[1].split(':')[1]);
 let back;
 await until('the launcher waits for the browser',async()=>{
  if(await run('location.pathname==="/launcher"&&window.__KEYBOARDHEROES_GOOGLE===true')!==true)return false;
  await run('window.khGoogle={receive:a=>window.answer=a};chrome.webview.postMessage("google-signin:'+'a'.repeat(43)+':tr")');
  await wait(1500);back=listening()[0];return !!back;
 });
 const page=await fetch('http://127.0.0.1:'+back+'/?code=test-1.x');
 if(page.status!==200||!(await page.text()).includes('Google girişi tamam'))throw Error('FAIL: the browser page');
 await until('the answer reaches the launcher page',async()=>await run('window.answer&&window.answer.code')==='test-1.x');
 const at='location.pathname+(innerWidth>=screen.width&&innerHeight>=screen.height?" full":" window")';
 await until('the game fills the screen',async()=>{await run('location.pathname==="/launcher"&&chrome.webview.postMessage("launcher-play")');return await run(at)==='/play full';});
 await run('location.href="/launcher"');
 await until('signing out returns to the framed launcher',async()=>await run(at)==='/launcher window');
 await until('playing again works after signing in',async()=>{await run('location.pathname==="/launcher"&&chrome.webview.postMessage("launcher-play")');return await run(at)==='/play full';});
 await run('chrome.webview.postMessage("quit-app")').catch(()=>{});
 await until('the close button ends the app',()=>fetch('http://127.0.0.1:'+port+'/json').then(()=>false,()=>true));
 process.exit(0);
})().catch(error=>{console.error(error.message);process.exit(1);});
