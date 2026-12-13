"use strict";
const $=s=>document.querySelector(s), canvas=$("canvas"), ctx=canvas.getContext("2d");
const es=navigator.language.startsWith("es"), t=(a,b)=>es?a:b;
if(!es){
  document.documentElement.lang="en";
  for(const [key,value] of Object.entries({"h1":"Connect your board","#help":"Enter the Web key from the terminal. Then confirm your board on the tablet with the Tablet key.","label":"Web key","button[type=submit]":"Connect over USB","#pen":"Draw","#pan":"Pan","#fit":"Fit","#end":"Disconnect"})) $(key).textContent=value;
  canvas.setAttribute("aria-label","Board");
}
let token="",seq=-1,board=null,zoom=1,x=0,y=0,mode="pan",drag=null,line=[],pending=0,stopped=false;
const statusText=msg=>$("#status").textContent=msg;
async function api(data){
  const res=await fetch("/api",{method:"POST",headers:{"Content-Type":"application/json","Authorization":token},body:JSON.stringify(data),signal:AbortSignal.timeout(6000)});
  if(!res.ok)throw Error();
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
  for(const [argb,width,points] of board?.ink||[]){
    const r=argb>>16&255,g=argb>>8&255,b=argb&255;
    const dark=matchMedia("(prefers-color-scheme:dark)").matches;
    path(points,dark&&r+g+b<180?"#eeeadd":"rgba("+[r,g,b,(argb>>>24)/255].join(",")+")",width);
  }
  path(line.flat(),"#37997d",3);
}
function resize(){
  canvas.style.height=Math.max(100,innerHeight-$("header").offsetHeight)+"px";
  canvas.width=canvas.clientWidth*devicePixelRatio;canvas.height=canvas.clientHeight*devicePixelRatio;render();
}
function fit(){
  let l=Infinity,r=-Infinity,a=Infinity,b=-Infinity;
  for(const [,,p] of board?.ink||[])for(let i=0;i<p.length;i+=2){
    l=Math.min(l,p[i]);r=Math.max(r,p[i]);a=Math.min(a,p[i+1]);b=Math.max(b,p[i+1]);
  }
  zoom=Number.isFinite(l)?Math.min(3,canvas.clientWidth/(r-l+100),canvas.clientHeight/(b-a+100)):1;
  x=canvas.clientWidth/2-(Number.isFinite(l)?(r+l)*zoom/2:0);
  y=canvas.clientHeight/2-(Number.isFinite(a)?(b+a)*zoom/2:0);render();
}
function tool(value){
  mode=value;canvas.style.cursor=value==="pen"?"crosshair":"grab";
  for(const id of ["pan","pen"])$("#"+id).setAttribute("aria-pressed",String(id===mode));
}
function closeBoard(){
  stopped=true;board=null;token="";line=[];drag=null;render();
  canvas.hidden=true;$("nav").hidden=true;statusText(t("Sesión finalizada. Inicia otra desde la terminal.","Session ended. Start a new one in the terminal."));
}
async function poll(){
  try{
    const next=await api({seq}); if(stopped)return;
    seq=next.seq;
    if(next.board){
      const first=!board;board=next.board;
      if(first){
        $("main").hidden=true;canvas.hidden=false;$("nav").hidden=false;
        $("#pen").disabled=!board.edit;tool(board.edit?"pen":"pan");resize();fit();
      }
      if(board.accepted>=pending)pending=0;
      render();
    }
    const label=!board?t("Esperando a la tablet…","Waiting for tablet…"):pending?t("Enviando…","Sending…"):board.edit?t("En la tablet · guardado sin confirmar","On tablet · save unconfirmed"):t("Solo lectura","Read only");
    if($("#status").textContent!==label)statusText(label);
    setTimeout(poll,board?45:300);
  }catch{closeBoard()}
}
$("form").onsubmit=async e=>{
  e.preventDefault();const code=$("#code").value.trim();$("#code").value="";
  try{token=(await api({code})).token;$("button[type=submit]").disabled=true;poll()}
  catch{statusText(t("Clave inválida o caducada","Invalid or expired key"))}
};
$("#fit").onclick=fit;$("#pan").onclick=()=>tool("pan");$("#pen").onclick=()=>tool("pen");
$("#end").onclick=async()=>{try{await api({close:true})}finally{closeBoard()}};
canvas.onwheel=e=>{
  e.preventDefault();const z=Math.max(.02,Math.min(12,zoom*Math.exp(-e.deltaY*.001)));
  x=e.offsetX-(e.offsetX-x)*z/zoom;y=e.offsetY-(e.offsetY-y)*z/zoom;zoom=z;render();
};
const point=e=>[Math.round((e.offsetX-x)/zoom*10)/10,Math.round((e.offsetY-y)/zoom*10)/10];
canvas.onpointerdown=e=>{
  if(drag||e.button!==0)return;
  canvas.setPointerCapture(e.pointerId);drag=e;
  if(mode==="pen")line=[point(e)];
};
canvas.onpointermove=e=>{
  if(drag?.pointerId!==e.pointerId)return;
  if(line.length){if(line.length<1024)line.push(point(e))}
  else{x+=e.clientX-drag.clientX;y+=e.clientY-drag.clientY}
  drag=e;render();
};
canvas.onpointercancel=()=>{line=[];drag=null;render()};
canvas.onpointerup=async e=>{
  if(drag?.pointerId!==e.pointerId)return;
  drag=null;if(!line.length)return;
  if(line.length<1024)line.push(point(e));
  const points=line;line=[];render();
  try{pending=Math.max(pending,(await api({points})).queued);if(board?.accepted>=pending)pending=0}
  catch{closeBoard()}
};
window.onresize=resize;
window.onpagehide=()=>{if(token)fetch("/api",{method:"POST",keepalive:true,headers:{"Content-Type":"application/json","Authorization":token},body:'{"close":true}'});closeBoard()};
