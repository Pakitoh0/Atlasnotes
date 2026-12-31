"use strict";
const $=s=>document.querySelector(s), canvas=$("canvas"), ctx=canvas.getContext("2d");
const es=navigator.language.startsWith("es"), t=(a,b)=>es?a:b;
if(!es){
  document.documentElement.lang="en";
  for(const [key,value] of Object.entries({"h1":"Connect your board","#help":"Enter the Web key from the terminal. Then confirm your board on the tablet with the Tablet key.","label[for=code]":"Web key","button[type=submit]":"Connect over USB","#follow span":"Follow tablet","#pen span":"Draw","#text span":"Text","#pan span":"Pan","#fit":"Fit","#end":"Disconnect","#penopts label span":"Colour","#penopts label:last-child span":"Width","#math span":"Formula","#texthelp":"Added to the document open on the tablet.","#panopts span":"Drag to move the view; the wheel zooms.","#keys":"Enter: place · Shift+Enter: new line · Esc: cancel","#cancel":"Cancel","#put":"Place on tablet"})) $(key).textContent=value;
  canvas.setAttribute("aria-label","Board");
  $("#color").setAttribute("aria-label","Stroke colour");$("#width").setAttribute("aria-label","Stroke width");
  $("#note").setAttribute("aria-label","Text for the tablet. Enter places it, Shift+Enter breaks the line, Esc cancels");
  $("#note").placeholder="Type here…";$("#grip").setAttribute("aria-label","Drag to move the text");$("nav").setAttribute("aria-label","Tools");
}
let token="",seq=-1,board=null,zoom=1,x=0,y=0,mode="pan",drag=null,line=[],pending=0,stopped=false,notice=0;
// The tablet's view and the pictures of what lies under its ink (PDF, images, template), by id:
// every area already seen stays, the newest on top.
let follow=true;const pics=new Map();
// Pictures the helper let go of, shown until the ones that replace them load: an edit does not blink.
let stale=[];
// Text sent from here, grey where it was put until a picture painted after the tablet took it.
let ghosts=[],noteAt=null,grip=null;
// Text goes over as words or, where the tablet knows how, as a formula in LaTeX.
let formula=false;
// A formula of the tablet being put right here: {id,base,rect,was}, and `clash` once the tablet refused the change.
let fixing=null,hovered=null;
// Corrections on their way: the tablet takes each one or says why not. They outlive a cut cable.
let fixes=[],keep=null;
// Once the tablet takes a text, a short "done" mark stays beside it, even after the picture repaints.
let dones=[];
// A note with a PDF arrives page by page: a bar counts them, once per connection, without blocking.
let linked=false,linking=false;
function showLoading(){
  const l=board?.linking;
  if(l)linking=true;else if(board&&linking)linked=true;
  const on=!!l&&!linked;
  $("#loading").hidden=!on;
  if(on){
    $("#loading span").textContent=t("Enlazando PDF…","Linking PDF…")+" "+l[0]+"/"+l[1];
    $("#loading i").style.width=Math.max(4,Math.round(l[0]/l[1]*100))+"%";
  }
}
// The PC pen: opaque colour as Kotlin's signed ARGB Int, width in board px.
const pen=()=>({tool:"pen",argb:0xff000000|parseInt($("#color").value.slice(1),16),width:Number($("#width").value)});
const statusText=msg=>$("#status").textContent=msg;
async function api(data){
  const res=await fetch("/api",{method:"POST",headers:{"Content-Type":"application/json","Authorization":token},body:JSON.stringify(data),signal:AbortSignal.timeout(6000)});
  if(!res.ok)throw Error(String(res.status));
  return res.json();
}
function render(){
  const d=devicePixelRatio;
  ctx.setTransform(d,0,0,d,0,0);ctx.clearRect(0,0,canvas.width/d,canvas.height/d);
  ctx.translate(x,y);ctx.scale(zoom,zoom);ctx.lineCap="round";ctx.lineJoin="round";
  function path(points,color,width){
    if(!points.length)return;
    ctx.strokeStyle=color;ctx.lineWidth=width;ctx.beginPath();ctx.moveTo(points[0],points[1]);
    for(let i=2;i<points.length;i+=2)ctx.lineTo(points[i],points[i+1]);
    if(points.length===2)ctx.lineTo(points[0]+.01,points[1]);ctx.stroke();
  }
  for(const {img,rect:[l,t,r,b]} of stale)ctx.drawImage(img,l,t,r-l,b-t);
  // Whole pages first; the sharper views of the tablet's zoom on top.
  for(const bg of [...board?.pages||[],...board?.bgs||[]]){const p=pics.get(bg.id);if(p?.img){const [l,t,r,b]=bg.rect;ctx.drawImage(p.img,l,t,r-l,b-t)}}
  ctx.strokeStyle="#8886";ctx.lineWidth=1/zoom;
  for(const {rect:[l,t,r,b]} of board?.pages||[])ctx.strokeRect(l,t,r-l,b-t);
  if(board?.page){
    ctx.strokeStyle="#8888";ctx.lineWidth=1/zoom;ctx.strokeRect(0,0,...board.page);
  }
  for(const [argb,width,points] of board?.ink||[]){
    const r=argb>>16&255,g=argb>>8&255,b=argb&255;
    // Over the tablet's own paper the ink keeps its colour.
    const dark=![...pics.values()].some(p=>p.img)&&matchMedia("(prefers-color-scheme:dark)").matches;
    path(points,dark&&r+g+b<180?"#eeeadd":"rgba("+[r,g,b,(argb>>>24)/255].join(",")+")",width);
  }
  path(line.flat(),$("#color").value,Number($("#width").value));
  ctx.fillStyle="#8888";ctx.font="18px system-ui,sans-serif";ctx.textBaseline="top";
  for(const g of ghosts)g.text.split("\n").forEach((row,i)=>ctx.fillText(row,g.at[0],g.at[1]+i*24));
  // Status marks, in screen pixels so they read the same at any zoom.
  ctx.setTransform(d,0,0,d,0,0);ctx.font="13px system-ui,sans-serif";ctx.textBaseline="middle";
  const now=Date.now();dones=dones.filter(m=>m.until>now);
  const marks=[...ghosts.filter(g=>g.seen===undefined).map(g=>({at:g.at,rows:g.text.split("\n").length,label:t("Enviando a la tablet…","Sending to tablet…"),ok:false})),...dones];
  for(const m of marks){
    const w=ctx.measureText(m.label).width+18,mx=x+m.at[0]*zoom,my=y+(m.at[1]+m.rows*24)*zoom+6;
    ctx.fillStyle=m.ok?"#dcefe6":"#eceeec";ctx.beginPath();ctx.roundRect(mx,my,w,22,11);ctx.fill();
    ctx.fillStyle=m.ok?"#14533f":"#4d5a55";ctx.fillText(m.label,mx+9,my+11);
  }
  const f=!canvas.hidden&&mode==="text"&&board?.edit&&(fixing||hovered);
  if(f){const [l,a,r,b]=f.rect;ctx.strokeStyle=getComputedStyle(document.documentElement).getPropertyValue("--accent");ctx.lineWidth=2;ctx.beginPath();ctx.roundRect(x+l*zoom-4,y+a*zoom-4,(r-l)*zoom+8,(b-a)*zoom+8,6);ctx.stroke()}
  placeNote();
}
function resize(){
  canvas.style.height=Math.max(100,innerHeight-$("header").offsetHeight)+"px";
  canvas.width=canvas.clientWidth*devicePixelRatio;canvas.height=canvas.clientHeight*devicePixelRatio;followView(true);render();
}
function fit(){
  let l=Infinity,r=-Infinity,a=Infinity,b=-Infinity;
  if(board?.page){l=0;a=0;[r,b]=board.page;}
  for(const [,,p] of board?.ink||[])for(let i=0;i<p.length;i+=2){
    l=Math.min(l,p[i]);r=Math.max(r,p[i]);a=Math.min(a,p[i+1]);b=Math.max(b,p[i+1]);
  }
  zoom=Number.isFinite(l)?Math.min(3,canvas.clientWidth/(r-l+100),canvas.clientHeight/(b-a+100)):1;
  x=canvas.clientWidth/2-(Number.isFinite(l)?(r+l)*zoom/2:0);
  y=canvas.clientHeight/2-(Number.isFinite(a)?(b+a)*zoom/2:0);render();
}
// Shows what the tablet shows, whole, centred in the window: eases towards it every frame
// (about 90 ms to settle) instead of jumping, unless asked to snap or the system asks for less motion.
let glide=null,glideAt=0;
const still=matchMedia("(prefers-reduced-motion:reduce)");
function followView(snap){
  if(!follow||!board?.view)return;
  const [l,t,r,b]=board.view,w=canvas.clientWidth,h=canvas.clientHeight;
  if(!w||!h)return;
  const z=Math.min(w/(r-l),h/(b-t)),to=[z,w/2-(l+r)/2*z,h/2-(t+b)/2*z];
  if(snap||still.matches){glide=null;[zoom,x,y]=to;return}
  if(Math.abs(to[0]-zoom)<1e-9&&Math.abs(to[1]-x)<.5&&Math.abs(to[2]-y)<.5)return;
  // A new target while moving keeps the pace: no restart, so steps stay even.
  if(!glide){glideAt=performance.now();requestAnimationFrame(step)}
  glide=to;
}
function step(now){
  if(!glide)return;
  const k=1-Math.exp(-Math.max(0,now-glideAt)/30);glideAt=now;
  [zoom,x,y]=[zoom,x,y].map((a,i)=>a+(glide[i]-a)*k);
  if(Math.abs(glide[0]-zoom)<1e-4*glide[0]&&Math.abs(glide[1]-x)<.3&&Math.abs(glide[2]-y)<.3){[zoom,x,y]=glide;glide=null}
  else requestAnimationFrame(step);
  render();
}
function setFollow(on){
  follow=on;$("#follow").setAttribute("aria-pressed",String(on));
  glide=null;
  if(on){followView();render()}
}
const settled=()=>{if(![...pics.values()].some(p=>!p.img))stale=[]};
// Keeps the pictures the helper still lists, fetching the new ones.
function syncPictures(){
  const list=[...board?.pages||[],...board?.bgs||[]],ids=new Set(list.map(bg=>bg.id));
  for(const [id,p] of pics)if(!ids.has(id)){if(p.img)stale.push(p);pics.delete(id)}
  for(const bg of list)if(!pics.has(bg.id))loadPicture(bg);
  settled();
}
async function loadPicture(bg){
  pics.set(bg.id,{img:null,rect:bg.rect});
  try{
    const res=await api({bg:bg.id});
    const img=new Image();
    img.onload=()=>{
      const p=pics.get(bg.id);if(!p||!board)return;
      p.img=img;settled();showLoading();
      ghosts=ghosts.filter(g=>g.seen===undefined||bg.id<=g.seen);render();
    };
    img.src="data:image/"+(res.t==="webp"?"webp":"jpeg")+";base64,"+res.data;
  }catch{pics.delete(bg.id);settled()}
}
function closeNote(){$("#box").hidden=true;noteAt=null;grip=null;fixing=null;hovered=null;$("#note").value="";$("#put").disabled=true;showKind();render()}
// Only an automatic number («Teorema 1»), which the note writes by itself.
const isNumber=latex=>/^\s*(\\(label|ref|eqref)\{[^{}]*\}\s*)+$/.test(latex);
// The formula under the pointer, the smallest where they overlap; a little slack makes the short ones easy to hit.
function formulaAt(e){
  const u=(e.offsetX-x)/zoom,v=(e.offsetY-y)/zoom,s=5/zoom;let best=null,size=Infinity;
  for(const [id,base,l,t,r,b,latex] of board?.formulas||[]){
    if(isNumber(latex))continue;
    const a=(r-l)*(b-t);
    if(u>=l-s&&u<=r+s&&v>=t-s&&v<=b+s&&a<size){size=a;best={id,base,rect:[l,t,r,b],was:latex}}
  }
  return best;
}
function openFix(f,text){
  fixing=f;noteAt=[f.rect[0],f.rect[3]];$("#note").value=text;$("#put").disabled=!text.trim();$("#box").hidden=false;showKind();render();$("#note").focus();
}
async function sendFix(){
  const text=$("#note").value.trim().replace(/\s*\n\s*/g," "),f=fixing;
  if(!text||f.clash&&f.clash!=="changed"&&f.clash!=="typing"&&f.clash!=="invalid")return;
  closeNote();canvas.focus();
  if(text===f.was)return;
  // Its own number comes with the answer: the refused try's would bring that refusal back.
  const fix={id:f.id,base:f.base,rect:f.rect,was:f.was,text};fixes.push(fix);render();
  fix.op=await push({formula:f.id,base:f.base,text},t("Cola llena: corrección no enviada","Queue full: correction not sent"));
  if(fix.op===null){fixes=fixes.filter(o=>o!==fix);if(board&&!noteAt)openFix(f,text)}
  else if(board)settleFixes();
}
// What became of the corrections: done, or refused with a reason and the text kept to choose with.
function settleFixes(){
  const no=new Map((board.refused||[]).map(r=>[r[0],r]));
  for(const f of fixes)if(f.op!=null&&!f.clash&&board.accepted>=f.op){
    if(no.has(f.op)){const [,why,base,now]=no.get(f.op);f.clash=why;if(base){f.base=base;f.was=now}}
    else{f.done=true;dones.push({at:[f.rect[0],f.rect[3]],rows:0,label:t("✓ Corregida en la tablet","✓ Corrected on tablet"),ok:true,until:Date.now()+2500});setTimeout(render,2600)}
  }
  fixes=fixes.filter(f=>!f.done);
  const f=fixes.find(f=>f.clash);
  if(!f||noteAt)return;
  fixes=fixes.filter(o=>o!==f);
  const now=(board.formulas||[]).find(n=>n[0]===f.id);
  if(now)f.rect=now.slice(2,6);
  if(mode!=="text")tool("text");
  openFix(f,f.text);
}
// The box sits on the note itself: it follows the view when the tablet scrolls or zooms.
function placeNote(){
  if(!noteAt||$("#box").hidden)return;
  const r=canvas.getBoundingClientRect(),box=$("#box");
  if(fixing){
    // Clear of the formula being corrected: under it, else over it, else beside it; with no room, on the wider side.
    const g=10,w=box.offsetWidth,h=box.offsetHeight,[l,a,q,b]=fixing.rect;
    const L=r.left+x+l*zoom,T=r.top+y+a*zoom,R=r.left+x+q*zoom,B=r.top+y+b*zoom;
    const inX=v=>Math.max(8,Math.min(innerWidth-w-8,v)),inY=v=>Math.max(8,Math.min(innerHeight-h-8,v));
    const under=innerHeight-8-B-g,over=T-g-8;
    const [left,top]=under>=h?[inX(L-28),B+g]:over>=h?[inX(L-28),T-g-h]:innerWidth-8-R-g>=w?[R+g,inY(T)]:L-g-8>=w?[L-g-w,inY(T)]:[inX(L-28),inY(under>over?B+g:T-g-h)];
    // Out of sight, the formula takes the box no further than the window's edge.
    box.style.left=inX(left)+"px";box.style.top=inY(top)+"px";return;
  }
  box.style.left=Math.max(8,Math.min(innerWidth-box.offsetWidth-8,r.left+x+noteAt[0]*zoom-28))+"px";
  box.style.top=Math.max(8,Math.min(innerHeight-box.offsetHeight-8,r.top+y+noteAt[1]*zoom-10))+"px";
}
function openNote(e){
  // A click elsewhere with text already typed moves the box there and keeps the text.
  if(fixing)return;
  const f=!$("#note").value.trim()&&formulaAt(e);
  if(f)return openFix(f,f.was);
  noteAt=point(e);$("#box").hidden=false;placeNote();showHint();
  // Focused in the same click, so the first keys are not lost.
  $("#note").focus();
}
function showHint(){
  const on=!!board?.edit&&mode==="text"&&!canvas.hidden;
  $("#hint").hidden=!on;if(!on)return;
  $("#hint span").textContent=fixing?t("Corriges una fórmula de la tablet","You are correcting a formula on the tablet"):noteAt
    ?t("Arrastra ⠿ para moverlo · Intro o «"+$("#put").textContent+"» para ponerlo","Drag ⠿ to move it · Enter or “"+$("#put").textContent+"” to place it")
    :board.formulas?.length?t("Haz clic donde quieras poner el texto, o en una fórmula para corregirla","Click where you want the text, or on a formula to correct it"):t("Haz clic donde quieras poner el texto","Click where you want the text");
}
// Names things after the open document: a note takes a text box, a board a sticky.
let kind;
const isMath=()=>!!fixing||formula&&!!board?.math;
const named=(note,board,other)=>kind==="note"?note:kind==="board"?board:other;
function showKind(){
  const math=isMath();
  $("#math").hidden=!board?.math;$("#math").disabled=!!fixing;$("#math").setAttribute("aria-pressed",String(math));
  $("#note").spellcheck=!math;$("#note").placeholder=math?"\\frac{a}{b}":t("Escribe aquí…","Type here…");
  $("#texthelp").textContent=fixing?t("Un deshacer en la tablet la deja como estaba","One undo on the tablet puts it back"):math?t("Escribe LaTeX: en la tablet queda como fórmula","Type LaTeX: it becomes a formula on the tablet"):named(t("Se crea como cuadro de texto","Creates a text box"),t("Se crea como pósit","Creates a sticky note"),t("Se añade al documento abierto en la tablet.","Added to the document open on the tablet."));
  // A refused change says why and keeps what was typed; only one that can still land has a button to send it.
  const why=fixing?.clash,lost=why&&!["changed","typing","invalid"].includes(why);
  $("#was").hidden=!why;$("#put").hidden=!!lost;$("#grip").hidden=!!fixing;$("#keys").hidden=!!lost;
  $("#keys").textContent=fixing?t("Intro: corregir · Esc: cancelar","Enter: correct · Esc: cancel"):t("Intro: poner · Mayús+Intro: línea nueva · Esc: cancelar","Enter: place · Shift+Enter: new line · Esc: cancel");
  $("#was").textContent=!why?"":why==="changed"?t("Ha cambiado en la tablet mientras la corregías. Ahora es:\n","It changed on the tablet while you were correcting it. It is now:\n")+fixing.was
    :why==="typing"?t("La están escribiendo en la tablet. No se ha cambiado nada.","It is being typed in on the tablet. Nothing was changed.")
    :why==="invalid"?t("La tablet no puede componer este LaTeX. No se ha cambiado nada.","The tablet cannot set this LaTeX. Nothing was changed.")
    :why==="locked"?t("Está bloqueada en la tablet. No se ha cambiado nada.","It is locked on the tablet. Nothing was changed.")
    :t("Ya no está en la tablet, o está en otro párrafo. No se ha vuelto a crear; tu texto sigue aquí por si quieres copiarlo.","It is no longer on the tablet, or it moved to another paragraph. It was not created again; your text is still here to copy.");
  $("#cancel").textContent=lost?t("Cerrar","Close"):why==="changed"?t("Dejar la de la tablet","Keep the tablet's"):t("Cancelar","Cancel");
  $("#put").textContent=why==="changed"?t("Usar la mía","Use mine"):why==="typing"?t("Reintentar","Try again"):fixing?t("Corregir","Correct"):math?t("Poner fórmula","Place formula"):named(t("Poner en la nota","Place in note"),t("Poner pósit","Place sticky"),t("Poner en la tablet","Place on tablet"));
  showHint();
}
// Strokes and text share the helper's queue; a full queue drops only this one.
async function push(data,what){
  try{const id=(await api(data)).queued;pending=Math.max(pending,id);if(board?.accepted>=pending)pending=0;return id}
  catch(e){
    if(e.message==="429"){notice=Date.now()+3000;statusText(what)}
    else closeBoard();
    return null;
  }
}
async function sendNote(){
  if(fixing)return sendFix();
  const text=$("#note").value.trim(),at=noteAt,math=isMath();closeNote();
  if(!text||!at)return;
  const ghost={at,text};ghosts.push(ghost);render();canvas.focus();
  ghost.id=await push(math?{text,at,math}:{text,at},t("Cola llena: texto descartado","Queue full: text dropped"));
  if(ghost.id===null){ghosts=ghosts.filter(g=>g!==ghost);render()}
}
function tool(value){
  mode=value;canvas.style.cursor=value==="pen"?"crosshair":value==="text"?"text":"grab";
  if(value!=="text")closeNote();
  hovered=null;
  for(const id of ["pan","pen","text"]){$("#"+id).setAttribute("aria-pressed",String(id===mode));$("#"+id+"opts").hidden=id!==mode}
  showHint();
}
function closeBoard(){
  stopped=true;board=null;token="";line=[];drag=null;pics.clear();stale=[];ghosts=[];fixes=[];keep=null;closeNote();render();$("#loading").hidden=true;
  canvas.hidden=true;$("nav").hidden=true;$("#end").hidden=true;showHint();statusText(t("Sesión finalizada. Vuelve a abrir Dual en la tablet.","Session ended. Open Dual on your tablet again."));
}
async function poll(){
  try{
    const win=[Math.round(canvas.clientWidth*devicePixelRatio),Math.round(canvas.clientHeight*devicePixelRatio)];
    const next=await api(win[0]>=64&&win[1]>=64?{seq,win}:{seq}); if(stopped)return;
    seq=next.seq;
    if(next.offline){
      // A correction half written waits for the cable: on return the tablet says whether it still fits.
      if(fixing&&!keep)keep={...fixing,text:$("#note").value};
      board=null;line=[];drag=null;pics.clear();stale=[];ghosts=[];closeNote();render();$("#loading").hidden=true;
      $("#pen").disabled=true;$("#text").disabled=true;showHint();
      statusText(t("USB desconectado · reconectando…","USB disconnected · reconnecting…"));
      setTimeout(poll,120);return;
    }
    if(next.board){
      const first=!board;board=next.board;
      // Sheets lie on a plain desk; the dots are for boards. An older app sends no kind: only its PDF tells a note.
      canvas.classList.toggle("doc",board.doc?board.doc==="note":!!(board.pdf||board.pages?.length));
      if(board.doc!==kind||!!board.math===$("#math").hidden){kind=board.doc;showKind()}
      if(first){
        $("main").hidden=true;canvas.hidden=false;$("nav").hidden=false;$("#end").hidden=false;
        $("#pen").disabled=!board.edit;$("#text").disabled=!board.edit;tool(board.edit?"pen":"pan");resize();fit();
      }
      syncPictures();
      // Taken by the tablet: the text shows in the next picture after the newest one now.
      for(const g of ghosts)if(g.seen===undefined&&g.id!=null&&board.accepted>=g.id){
        g.seen=board.bg?.id||0;
        dones.push({at:g.at,rows:g.text.split("\n").length,label:named(t("✓ En la nota","✓ In note"),t("✓ En la pizarra","✓ On board"),t("✓ En la tablet","✓ On tablet")),ok:true,until:Date.now()+2500});
        setTimeout(render,2600);
      }
      if(keep&&board.edit&&!noteAt){const k=keep;keep=null;if(mode!=="text")tool("text");openFix(k,k.text)}
      settleFixes();
      followView();
      showLoading();
      if(board.accepted>=pending)pending=0;
      render();
    }
    const label=!board?t("Esperando a la tablet…","Waiting for tablet…"):pending?t("Enviando…","Sending…"):board.edit?t("En la tablet · guardado sin confirmar","On tablet · save unconfirmed"):t("Solo lectura · para dibujar y escribir, vuelve a conectar Dual marcando «Permitir dibujar y escribir» en la tablet","Read only · to draw and type, connect Dual again with “Allow drawing and typing” ticked on the tablet");
    if(Date.now()>notice&&$("#status").textContent!==label)statusText(label);
    // Following the tablet polls a little faster, so its moves reach the window sooner.
    setTimeout(poll,board?(follow?30:45):300);
  }catch{closeBoard()}
}
$("form").onsubmit=async e=>{
  e.preventDefault();const code=$("#code").value.trim();$("#code").value="";
  try{token=(await api({code})).token;$("button[type=submit]").disabled=true;poll()}
  catch{statusText(t("Clave inválida o caducada","Invalid or expired key"))}
};
$("#fit").onclick=()=>{setFollow(false);fit()};$("#follow").onclick=()=>setFollow(!follow);$("#pan").onclick=()=>tool("pan");$("#pen").onclick=()=>tool("pen");$("#text").onclick=()=>tool("text");
$("#math").onclick=()=>{formula=!formula;showKind();if(noteAt)$("#note").focus()};
$("#note").oninput=()=>{$("#put").disabled=!$("#note").value.trim()};
$("#put").onclick=sendNote;$("#cancel").onclick=()=>{closeNote();canvas.focus()};
$("#grip").onpointerdown=e=>{if(!noteAt)return;e.preventDefault();$("#grip").setPointerCapture(e.pointerId);grip={id:e.pointerId,cx:e.clientX,cy:e.clientY,at:noteAt}};
$("#grip").onpointermove=e=>{
  if(grip?.id!==e.pointerId)return;
  let u=grip.at[0]+(e.clientX-grip.cx)/zoom,v=grip.at[1]+(e.clientY-grip.cy)/zoom;
  if(board?.page){u=Math.max(0,Math.min(board.page[0],u));v=Math.max(0,Math.min(board.page[1],v))}
  noteAt=[Math.round(u*10)/10,Math.round(v*10)/10];placeNote();
};
$("#grip").onpointerup=$("#grip").onpointercancel=e=>{if(grip?.id===e.pointerId){grip=null;$("#note").focus()}};
$("#note").onkeydown=e=>{
  if(e.key==="Enter"&&!e.shiftKey&&!e.isComposing){e.preventDefault();sendNote()}
  else if(e.key==="Escape"){e.preventDefault();closeNote();canvas.focus()}
};
$("#end").onclick=async()=>{try{await api({close:true})}finally{closeBoard()}};
canvas.onwheel=e=>{
  e.preventDefault();setFollow(false);const z=Math.max(.02,Math.min(12,zoom*Math.exp(-e.deltaY*.001)));
  x=e.offsetX-(e.offsetX-x)*z/zoom;y=e.offsetY-(e.offsetY-y)*z/zoom;zoom=z;render();
};
function point(e){
  const u=Math.round((e.offsetX-x)/zoom*10)/10, v=Math.round((e.offsetY-y)/zoom*10)/10;
  return board?.page ? [Math.max(0,Math.min(board.page[0],u)),Math.max(0,Math.min(board.page[1],v))] : [u,v];
}
canvas.onpointerdown=e=>{
  if(!board||drag||e.button!==0)return;
  if(mode==="text"){if(board.edit){e.preventDefault();openNote(e)}return}
  canvas.setPointerCapture(e.pointerId);drag=e;
  if(mode==="pen" && board.edit)line=[point(e)];
};
canvas.onpointermove=e=>{
  if(mode==="text"&&board?.edit&&!noteAt){
    const f=formulaAt(e);canvas.style.cursor=f?"pointer":"text";
    if(f?.id!==hovered?.id){hovered=f;render()}
  }
  if(drag?.pointerId!==e.pointerId)return;
  if(line.length){if(line.length<1024)line.push(point(e))}
  else{if(follow)setFollow(false);x+=e.clientX-drag.clientX;y+=e.clientY-drag.clientY}
  drag=e;render();
};
canvas.onpointercancel=()=>{line=[];drag=null;render()};
canvas.onpointerup=async e=>{
  if(drag?.pointerId!==e.pointerId)return;
  drag=null;if(!line.length)return;
  if(line.length<1024)line.push(point(e));
  const points=line;line=[];render();
  await push({points,...pen()},t("Cola llena: trazo descartado","Queue full: stroke dropped"));
};
window.onresize=resize;
// A longer status can wrap the header onto two lines: the board shrinks to fit instead of overflowing.
new ResizeObserver(()=>{if(!canvas.hidden)resize()}).observe($("header"));
window.onpagehide=()=>{if(token)fetch("/api",{method:"POST",keepalive:true,headers:{"Content-Type":"application/json","Authorization":token},body:'{"close":true}'});closeBoard()};
