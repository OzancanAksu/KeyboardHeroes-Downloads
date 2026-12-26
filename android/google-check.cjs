'use strict';
// Runs one expression in the page of the debug build (devtools on port 9222) and
// waits until it is true. Usage: google-check.cjs "expression"
(async()=>{
 for(let i=0;i<30;i++){
  try{
   const target=(await (await fetch('http://127.0.0.1:9222/json')).json()).find(t=>/android-launcher/.test(t.url));
   const ws=new WebSocket(target.webSocketDebuggerUrl);await new Promise((r,j)=>{ws.onopen=r;ws.onerror=j;});
   const value=await new Promise(r=>{ws.onmessage=e=>r(JSON.parse(e.data).result?.result?.value);ws.send(JSON.stringify({id:1,method:'Runtime.evaluate',params:{expression:process.argv[2],returnByValue:true}}));});
   ws.close();if(value===true)return;
  }catch{}
  await new Promise(r=>setTimeout(r,1000));
 }
 throw Error('FAIL: '+process.argv[2]);
})().catch(error=>{console.error(error.message);process.exit(1);});
