'use strict';
// Asks the page of a debuggable build (devtools on port 9222) how much of the display it
// gets. Usage: layout-check.cjs menu|combat phone|phone-no-hole|tablet API-LEVEL
const [state,device,level]=process.argv.slice(2),api=Number(level);
const page=`(async()=>{
 const combat=${state==='combat'};
 // The support page has the same viewport as the game, which strangers cannot open.
 // The app accepts these commands from the game's address alone.
 history.replaceState(null,'','/play');
 KeyboardHeroesAndroid.postMessage(combat?'game-landscape':'game-menu');
 // What the browser itself reports as covered: top, right, bottom, left.
 const covered=()=>{
  let probe=document.getElementById('kh-probe');
  if(!probe){probe=document.createElement('div');probe.id='kh-probe';document.body.append(probe);}
  probe.style.cssText='position:fixed;z-index:99999;pointer-events:none;border:3px solid #0f0;top:env(safe-area-inset-top,0px);right:env(safe-area-inset-right,0px);bottom:env(safe-area-inset-bottom,0px);left:env(safe-area-inset-left,0px)';
  const box=probe.getBoundingClientRect(),n=Math.round;
  return [n(box.top),n(innerWidth-box.right),n(innerHeight-box.bottom),n(box.left)];
 };
 // Pages that do not ask for the hole stay beside it; the game asks and draws under it.
 await new Promise(r=>setTimeout(r,2500));const beside=window.khAsked?null:innerWidth,besideSafe=window.khAsked?null:covered();window.khAsked=true;
 let told=null;window.khEdges=v=>{told=v;};const edges=KeyboardHeroesAndroid.edges();
 await new Promise(r=>setTimeout(r,2000));
 history.replaceState(null,'','/support');
 return {beside,besideSafe,edges:told||edges,width:innerWidth,height:innerHeight,screenWidth:screen.width,screenHeight:screen.height,browser:/Chrome\\/([0-9]+)/.exec(navigator.userAgent)[1],
  safe:covered()};
})()`;
const sleep=ms=>new Promise(r=>setTimeout(r,ms));
async function connect(){
 const target=(await (await fetch('http://127.0.0.1:9222/json')).json()).find(t=>/keyboardheroes/.test(t.url));
 const ws=new WebSocket(target.webSocketDebuggerUrl);await new Promise((r,j)=>{ws.onopen=r;ws.onerror=j;});
 return {ws,url:target.url,run:expression=>new Promise(r=>{ws.onmessage=e=>r(JSON.parse(e.data));ws.send(JSON.stringify({id:1,method:'Runtime.evaluate',params:{expression,returnByValue:true,awaitPromise:true}}));})};
}
(async()=>{
 let tab=await connect();
 if(!/\/support/.test(tab.url)){
  await tab.run("location.href='/support',0");tab.ws.close();await sleep(6000);tab=await connect();
 }
 const answer=await tab.run(page);tab.ws.close();
 const seen=answer.result?.result?.value;console.log(state,device,JSON.stringify(seen||answer));
 const near=(a,b)=>Math.abs(a-b)<=2,fail=text=>{throw Error('FAIL '+state+' '+device+': '+text);};
 if(!seen)fail('no answer from the page');
 const full=near(seen.width,seen.screenWidth)&&near(seen.height,seen.screenHeight);
 // Android 11 and later hide the bars everywhere, older ones in fights only.
 if(state==='combat'||api>=30){if(!near(seen.height,seen.screenHeight))fail('the picture must cover the system bars');}
 else if(full)fail('menus must stay clear of the system bars');
 if(api>=35){
  const [left,,right]=seen.edges.split(',').map(Number);
  if(!full)fail('the picture must fill the display');
  if(device==='phone'){
   if(left+right<10)fail('the page was not told where the camera hole is');
   if(seen.beside!==null&&!near(seen.beside,seen.screenWidth-left-right))fail('other pages must stay beside the camera hole');
  }else if(left+right>0)fail('a camera hole was reported where there is none');
 }else if(device!=='phone'&&state==='combat'&&!full)fail('a fight must fill the display');
 // Beside the hole nothing is covered, so a page must not be told to pad again. Under the
 // hole the browser may report it too, but only as wide as the app does.
 if(seen.besideSafe?.some(v=>v>0))fail('a page beside the hole is padded twice');
 const [holeLeft,,holeRight]=(seen.edges||'0,0,0,0').split(',').map(Number),[top,right,bottom,leftSafe]=seen.safe;
 if(top>0||bottom>0)fail('the page is told that hidden bars cover it');
 if((right>0&&!near(right,holeRight))||(leftSafe>0&&!near(leftSafe,holeLeft)))fail('the browser and the app disagree about the camera hole');
})().catch(error=>{console.error(error.message);process.exit(1);});
