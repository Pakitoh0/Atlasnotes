const { chromium } = require('playwright-core');
const lab = process.argv.includes('--lab');
const physical = lab && process.argv.includes('--cable');
const origin = 'http://127.0.0.1:18765';
async function openBoard() {
  const code = require('fs').readFileSync(0,'utf8').trim();
  const browser = await chromium.launch({
    executablePath:'/usr/bin/chromium', headless:lab, chromiumSandbox:true,
    args:['--disable-background-networking','--disable-sync','--no-first-run']
  });
  let stage = 'apertura';
  try {
    const page = await browser.newPage({locale:'es-ES', viewport:null});
    if(lab) page.on("pageerror",e=>console.error("JS",e.name,e.message.slice(0,80)));
    await page.route('**/*', route => route.request().url().startsWith(origin+'/')
      ? route.continue() : route.abort());
    await page.addInitScript(key => document.addEventListener('DOMContentLoaded', () => {
      document.querySelector('main').hidden = true;
      document.querySelector('#code').value = key;
      document.querySelector('form').requestSubmit();
    }, {once:true}), code);
    await page.goto(origin+'/');
    stage = 'conexión';
    if(lab) await page.exposeFunction('labReport', info => console.error('LAB',info));
    if(lab) await page.evaluate(()=>{
      let previous='';
      setInterval(()=>{
        const state=[stopped,board?.ink?.length,board?.accepted,board?.page?.length,document.querySelector('#status').textContent].join(' ');
        if(state!==previous){previous=state;window.labReport(state)}
      },180);
    });
    await page.waitForSelector('canvas:visible',{timeout:18000});
    if (lab) {
      stage = 'trazos iniciales';
      await page.waitForFunction(()=>board?.ink?.length===2, null, {timeout:5000});
      await page.mouse.move(355,312);
      await page.mouse.down();
      for(let i=1;i<=64;i++) await page.mouse.move(355+i*8,312-68*Math.sin(i*Math.PI/16));
      await page.mouse.up();
      stage = 'sincronización';
      await page.waitForFunction(()=>board?.accepted>=1 && board.ink.length===4,null,{timeout:5000});
      if (physical || process.argv.includes('--cut')) {
        const wait = predicate => page.waitForFunction(predicate,null,{timeout:13000});
        const retained = await page.evaluate(()=>JSON.stringify(board.ink));
        if (physical) {
          stage='esperar cable';
          console.log('READY_FOR_CABLE');
          await page.waitForFunction(()=>board===null && !stopped,null,{timeout:175000});
          console.log('PC_CLEARED');
          stage='restaurar USB';
          await page.waitForFunction(()=>board?.ink.length===5 && board.accepted===1,null,{timeout:38000});
          console.log('OFFLINE_INK_RECEIVED');
        } else {
          stage='cola';
          console.log('HOLD');
          await page.waitForTimeout(500);
        }
        await page.mouse.move(580,250);
        await page.mouse.down();
        await page.mouse.move(660,310,{steps:10});
        await page.mouse.up();
        if (!physical) {
          await wait(()=>pending===2);
          console.log('CUT');
          stage = 'primer corte';
          await wait(()=>board===null && !stopped);
          console.log('OK: PC vacío durante corte');
        }
        stage='volver del corte';
        await wait(()=>board?.ink.length===6 && board.accepted===2);
        if(await page.evaluate(()=>JSON.stringify(board.ink.slice(0,4)))!==retained) throw Error();
        console.log('OK: 4 originales + 1 sin USB + 1 del PC');
        stage='borrado';
        await wait(()=>board?.ink.length===0);
        const clean=()=>page.evaluate(()=>{
          const ref=document.createElement('canvas');
          ref.width=canvas.width; ref.height=canvas.height;
          const empty=ref.getContext('2d');
          if(board.page){
            empty.setTransform(ctx.getTransform());
            empty.lineCap='round';empty.lineJoin='round';
            empty.strokeStyle='#8888';empty.lineWidth=1/zoom;
            empty.strokeRect(0,0,...board.page);
          }
          const image=context=>context.getImageData(0,0,canvas.width,canvas.height).data;
          const pixels=image(ctx),expected=image(empty);
          for(let i=0;i<pixels.length;i++) if(pixels[i]!==expected[i]) return false;
          return !line.length && !drag && !pending;
        });
        if(!await clean()) throw Error();
        if (!physical) {
          console.log('CUT');
          stage='segundo corte';
        await wait(()=>board===null && !stopped);
        await wait(()=>board?.ink.length===0 && board.accepted===2);
          if(!await clean()) throw Error();
        }
        console.log('OK: sin tinta ni píxeles fantasma');
      } else console.log('Dual OK · cuatro trazos sincronizados');
    }
    stage = 'cierre';
    await page.waitForFunction(()=>document.querySelector('canvas').hidden,null,{timeout:physical?35000:lab?16000:0});
  } catch (error) {
    if (lab || browser.isConnected() && stage !== 'cierre') throw new Error(stage);
  } finally { await browser.close(); }
}
openBoard().catch(error=>{
  console.error('Dual · fallo de apertura o sesión',error.name, error.message.length < 25 ? error.message : '');
  process.exitCode=1;
});
