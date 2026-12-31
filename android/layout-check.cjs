'use strict';
// Asks the page of a debuggable build (devtools on port 9222) how much of the display it
// gets. Usage: layout-check.cjs menu|combat phone|tablet
const [state,device]=process.argv.slice(2);
const page=`(async()=>{
 const combat=${state==='combat'};
 document.querySelector('meta[name=viewport]').content='width=device-width,initial-scale=1,viewport-fit=cover';
 // The app accepts the full-screen command from the game page alone.
 history.replaceState(null,'',combat?'/play':'/android-launcher');
 if(combat)KeyboardHeroesAndroid.postMessage('game-landscape');
 else{history.replaceState(null,'','/play');KeyboardHeroesAndroid.postMessage('game-menu');}
 await new Promise(r=>setTimeout(r,2500));
 if(!combat)history.replaceState(null,'','/android-launcher');
 let probe=document.getElementById('kh-probe');
 if(!probe){probe=document.createElement('div');probe.id='kh-probe';document.body.append(probe);}
 probe.style.cssText='position:fixed;z-index:99999;pointer-events:none;border:3px solid #0f0;top:env(safe-area-inset-top,0px);right:env(safe-area-inset-right,0px);bottom:env(safe-area-inset-bottom,0px);left:env(safe-area-inset-left,0px)';
 const box=probe.getBoundingClientRect(),n=Math.round;
 return {width:innerWidth,height:innerHeight,screenWidth:screen.width,screenHeight:screen.height,
  safe:[n(box.top),n(innerWidth-box.right),n(innerHeight-box.bottom),n(box.left)]};
})()`;
(async()=>{
 const target=(await (await fetch('http://127.0.0.1:9222/json')).json()).find(t=>/keyboardheroes/.test(t.url));
 const ws=new WebSocket(target.webSocketDebuggerUrl);await new Promise((r,j)=>{ws.onopen=r;ws.onerror=j;});
 const answer=await new Promise(r=>{ws.onmessage=e=>r(JSON.parse(e.data));ws.send(JSON.stringify({id:1,method:'Runtime.evaluate',params:{expression:page,returnByValue:true,awaitPromise:true}}));});
 ws.close();
 const seen=answer.result?.result?.value;console.log(state,device,JSON.stringify(seen||answer));
 const near=(a,b)=>Math.abs(a-b)<=2,fail=text=>{throw Error('FAIL '+state+' '+device+': '+text);};
 if(!seen)fail('no answer from the page');
 const full=near(seen.width,seen.screenWidth)&&near(seen.height,seen.screenHeight);
 if(state==='combat'){
  if(!full)fail('a fight must fill the display');
  if(device==='phone'&&!(seen.safe[1]>10||seen.safe[3]>10))fail('the page does not learn where the camera hole is');
 }else{
  if(full)fail('menus must stay clear of the system bars');
  if(seen.safe.some(v=>v>0))fail('menus are padded twice');
 }
})().catch(error=>{console.error(error.message);process.exit(1);});
