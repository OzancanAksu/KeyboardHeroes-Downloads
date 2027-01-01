'use strict';
// Asks the app for a test ad as the game page does (devtools on port 9222) and prints every
// answer. Usage: ads-check.cjs  (exits with an error unless an ad really loads and opens)
const sleep=ms=>new Promise(r=>setTimeout(r,ms));
async function connect(){
 const target=(await (await fetch('http://127.0.0.1:9222/json')).json()).find(t=>/keyboardheroes/.test(t.url));
 const ws=new WebSocket(target.webSocketDebuggerUrl);await new Promise((r,j)=>{ws.onopen=r;ws.onerror=j;});
 return {ws,url:target.url,run:expression=>new Promise(r=>{ws.onmessage=e=>r(JSON.parse(e.data).result?.result?.value);ws.send(JSON.stringify({id:1,method:'Runtime.evaluate',params:{expression,returnByValue:true,awaitPromise:true}}));})};
}
(async()=>{
 let tab=await connect();
 await tab.run("location.href='/support',0");tab.ws.close();await sleep(6000);tab=await connect();
 const ask=(action,wait)=>tab.run(`new Promise(done=>{
  history.replaceState(null,'','/play');
  const stop=e=>{clearTimeout(t);removeEventListener('kh-reward',stop);done(e?JSON.stringify(e.detail):'no answer');};
  const t=setTimeout(stop,${wait});addEventListener('kh-reward',stop);
  ${action==='ticket'?"KeyboardHeroesAndroid.rewardFor('emulator-check-0001')":`KeyboardHeroesAndroid.reward('${action}')`};})`);
 console.log('status',await ask('status',5000));
 const started=Date.now(),ready=await ask('ticket',170000);
 console.log('ticket',ready,Date.now()-started+' ms');
 if(!/"ready"/.test(ready))throw Error('FAIL no test ad: '+ready);
 tab.run("KeyboardHeroesAndroid.reward('show'),0");await sleep(7000);tab.ws.close();
})().catch(error=>{console.error(error.message);process.exit(1);});
