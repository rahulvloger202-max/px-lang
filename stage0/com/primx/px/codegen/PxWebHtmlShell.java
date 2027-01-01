package com.primx.px.codegen;

import com.primx.px.*;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

final class PxWebHtmlShell {

    private PxWebHtmlShell() {}

    public static String buildReactiveWebHtml(PxAnalyzer.Result analysis) {
        String title = (analysis != null && analysis.program != null && analysis.program.appConfig != null
        && analysis.program.appConfig.name != null && !analysis.program.appConfig.name.trim().isEmpty())
        ? analysis.program.appConfig.name.trim() : "PrimX Web";
        int bgInt = PxLiveWidgets.resolveAppBgColor(analysis != null ? analysis.program : null);
        boolean light = PxLiveWidgets.isLightColor(bgInt);
        String bg = PxLiveWidgets.toHexColor(bgInt), fg = light ? "#0F172A" : "#F0F6FC", card = light ? "#FFFFFF" : "#161B22";
        String border = light ? "#CBD5E1" : "#30363D";
        StringBuilder h = new StringBuilder(8192);
        h.append("<!doctype html><html><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">")
        .append("<meta name=\"theme-color\" content=\"#2563EB\"><link rel=\"manifest\" href=\"manifest.json\">")
        .append("<title>").append(PxWebFlutterGen.escHtml(title)).append("</title><style>")
        .append("*{box-sizing:border-box;font-family:system-ui,-apple-system,sans-serif}body{margin:0;background:").append(bg)
        .append(";color:").append(fg).append(";min-height:100vh;display:flex;flex-direction:column}#app{flex:1;display:flex;flex-direction:column;min-height:100vh}")
        .append(".bar{display:flex;gap:10px;align-items:center;padding:12px 14px;background:").append(card).append(";border-bottom:1px solid ").append(border).append("}")
        .append(".bbar{border-bottom:0;border-top:1px solid ").append(border).append(";margin-top:auto}.body{flex:1;padding:16px;overflow:auto}")
        .append(".card{background:").append(card).append(";border:1px solid ").append(border).append(";border-radius:14px;padding:14px;margin:8px 0}")
        .append(".row{display:flex;gap:8px;align-items:center}.row>.txt,.row>.col{flex:1}.col{display:flex;flex-direction:column;gap:6px}.grid{display:grid;gap:10px;margin:8px 0}")
        .append(".btn{background:#238636;color:#fff;border:0;border-radius:12px;padding:11px 18px;font-weight:700;font-size:14px;cursor:pointer}")
        .append(".inp{flex:1;width:100%;padding:11px 14px;border-radius:20px;border:1px solid ").append(border).append(";background:").append(bg)
        .append(";color:").append(fg).append(";font-size:15px;outline:none}.txt{margin:4px 0;line-height:1.4}")
        .append(".chip{display:inline-flex;align-items:center;padding:5px 12px;border-radius:14px;background:#21262D;color:#C9D1D9;border:1px solid ").append(border).append(";font-size:13px;font-weight:700}")
        .append(".badge{display:inline-flex;align-items:center;padding:2px 8px;border-radius:12px;background:#E74C3C;color:#fff;font-size:11px;font-weight:700}")
        .append(".fab{position:fixed;right:20px;bottom:24px;width:54px;height:54px;border-radius:50%;background:#2962FF;color:#fff;border:0;font-size:22px;font-weight:700;cursor:pointer;box-shadow:0 6px 18px rgba(0,0,0,.35)}")
        .append(".hero{border-radius:18px;padding:20px;margin:8px 0;color:#fff;background:linear-gradient(135deg,#2563EB,#7C3AED);box-shadow:0 10px 28px rgba(37,99,235,.28)}")
        .append(".tabs{display:inline-flex;gap:4px;padding:4px;border-radius:14px;background:").append(card).append(";border:1px solid ").append(border).append(";margin:8px 0;overflow-x:auto;max-width:100%}")
        .append(".tab{border:0;background:transparent;color:#94A3B8;padding:9px 16px;border-radius:11px;font-weight:700;font-size:13.5px;cursor:pointer;white-space:nowrap;transition:all .15s}")
        .append(".tab.on{background:#2563EB;color:#fff;box-shadow:0 3px 10px rgba(37,99,235,.35)}")
        .append(".avatar{border-radius:50%;display:inline-flex;align-items:center;justify-content:center;font-weight:800;color:#fff;background:#2563EB;object-fit:cover;flex-shrink:0}")
        .append(".icbtn{display:inline-flex;align-items:center;justify-content:center;border:0;border-radius:50%;background:transparent;color:inherit;cursor:pointer;padding:7px;flex-shrink:0}")
        .append(".btn{transition:transform .12s,filter .15s}.btn:active,.fab:active{transform:scale(.96)}.card{transition:transform .15s,box-shadow .15s}")
        .append("@media(min-width:860px){.body{max-width:980px;width:100%;margin:0 auto;padding:24px}}")
        .append("#toast{position:fixed;top:16px;left:50%;transform:translateX(-50%);background:#1F6FEB;color:#fff;padding:10px 18px;border-radius:22px;font-weight:700;display:none;z-index:999}")
        .append("#modalBg{position:fixed;inset:0;background:rgba(0,0,0,.65);display:none;align-items:center;justify-content:center;z-index:1000;padding:16px}")
        .append("#modalBox{background:#161B22;color:#F0F6FC;border:1px solid #30363D;border-radius:18px;padding:18px;width:100%;max-width:400px}")
        .append("</style>")
        .append(PxLibManager.buildWebHeadTags((analysis != null && analysis.entryModule != null) ? analysis.entryModule.dir : null, analysis))
        .append("</head><body><div id=\"app\"></div><div id=\"toast\"></div><div id=\"modalBg\"><div id=\"modalBox\"></div></div><script>\n")
        .append("const S={};let _scr=\"\",_navHist=[],_navArg=null,_tt=null,_rendering=false;\n")
        .append("function pxStr(v){return v==null?\"\":String(v);}\n")
        .append("function pxBool(v){if(v==null)return false;if(typeof v==='boolean')return v;if(typeof v==='number')return v!==0;if(typeof v==='string'){let t=v.trim().toLowerCase();return t!==''&&t!=='false'&&t!=='nahi'&&t!=='0';}if(Array.isArray(v))return v.length>0;return true;}\n")
        .append("function pxAdd(a,b){if(Array.isArray(a)&&Array.isArray(b))return a.concat(b);if(typeof a==='string'||typeof b==='string')return pxStr(a)+pxStr(b);return Number(a||0)+Number(b||0);}\n")
        .append("function pxMul(a,b){if(typeof a==='string'&&typeof b==='number')return a.repeat(Math.max(0,b|0));if(typeof b==='string'&&typeof a==='number')return b.repeat(Math.max(0,a|0));return Number(a||0)*Number(b||0);}\n")
        .append("function pxRange(a,b){const r=[];a=Number(a||0)|0;b=Number(b||0)|0;for(let i=a;i<=b&&r.length<50000;i++)r.push(i);return r;}\n")
        .append("function pxIn(a,b){if(Array.isArray(b))return b.includes(a);if(b&&typeof b==='object')return pxStr(a) in b;return pxStr(b).includes(pxStr(a));}\n")
        .append("function pxSlice(o,s0,e0){if(o==null)return null;const sz=o.length||0;let st=Number(s0||0)|0,en=e0>=9e15?sz:(Number(e0||0)|0);if(st<0)st+=sz;if(en<0)en+=sz;st=Math.max(0,Math.min(sz,st));en=Math.max(st,Math.min(sz,en));return o.slice(st,en);}\n")
        .append("function pxLen(v){if(v==null)return 0;if(Array.isArray(v)||typeof v==='string')return v.length;if(typeof v==='object')return Object.keys(v).length;return pxStr(v).length;}\n")
        .append("function pxProp(o,p){if(o==null)return null;if(p==='len'||p==='size'||p==='lambai'||p==='ginti')return pxLen(o);if(p==='empty'||p==='khali')return pxLen(o)===0;if(p==='first'||p==='pehla')return Array.isArray(o)?o[0]:null;if(p==='last'||p==='aakhiri')return Array.isArray(o)?o[o.length-1]:null;return o[p];}\n")
        .append("function pxToast(m){const t=document.getElementById('toast');t.textContent=pxStr(m);t.style.display='block';clearTimeout(_tt);_tt=setTimeout(()=>t.style.display='none',2200);}\n")
        .append("function pxAssetUrl(u){const s=pxStr(u).trim();if(!s)return '';if(s.startsWith('http')||s.startsWith('data:')||s.startsWith('blob:')||s.startsWith('/'))return s;return s;}\n")
        .append("const net={_st:0,_err:'',async fetch(m,u,b,hd){try{const opt={method:pxStr(m||'GET').toUpperCase(),headers:hd||{}};if(b!=null&&opt.method!=='GET'&&opt.method!=='HEAD'){opt.body=typeof b==='string'?b:JSON.stringify(b);if(!opt.headers['Content-Type'])opt.headers['Content-Type']='application/json';}const r=await fetch(pxStr(u),opt);this._st=r.status;const tx=await r.text();this._err=r.ok?'':('HTTP '+r.status);return{ok:r.ok,status:r.status,body:tx,error:this._err};}catch(e){this._st=-1;this._err=String(e);return{ok:false,status:-1,body:'',error:this._err};}},async get(u,hd){return (await this.fetch('GET',u,null,hd)).body;},async post(u,b,hd){return (await this.fetch('POST',u,b,hd)).body;},status(){return this._st;},error(){return this._err;},online(){return navigator.onLine;},encode:(s)=>encodeURIComponent(pxStr(s))},http=net,jaal=net;\n")
        .append("const db={set:(k,v)=>(localStorage.setItem('px_db:'+pxStr(k),pxStr(v)),true),get:(k,d)=>localStorage.getItem('px_db:'+pxStr(k))??(d??''),has:(k)=>localStorage.getItem('px_db:'+pxStr(k))!==null,del:(k)=>(localStorage.removeItem('px_db:'+pxStr(k)),true),keys:()=>Object.keys(localStorage).filter(k=>k.startsWith('px_db:')).map(k=>k.slice(6))},khata=db;\n")
        .append("const file={exists:(p)=>localStorage.getItem('px_fs:'+pxStr(p))!==null,read:(p)=>localStorage.getItem('px_fs:'+pxStr(p))??'',write:(p,v)=>(localStorage.setItem('px_fs:'+pxStr(p),pxStr(v)),true),append:(p,v)=>(localStorage.setItem('px_fs:'+pxStr(p),(localStorage.getItem('px_fs:'+pxStr(p))??'')+pxStr(v)),true),delete:(p)=>(localStorage.removeItem('px_fs:'+pxStr(p)),true),list:()=>Object.keys(localStorage).filter(k=>k.startsWith('px_fs:')).map(k=>k.slice(6)),async asset(p){try{const r=await fetch('assets/'+pxStr(p).replace(/^\\//,''));return r.ok?await r.text():'';}catch(e){return '';}}},fs=file,faile=file;\n")
        .append("const dialog={_open(html){const bg=document.getElementById('modalBg'),bx=document.getElementById('modalBox');bx.innerHTML=html;bg.style.display='flex';return bx;},close(){document.getElementById('modalBg').style.display='none';},alert(t,m,ok){return new Promise(r=>{const bx=this._open('<h3 style=\"margin:0 0 8px\">'+pxStr(m?t:'Notice')+'</h3><p style=\"color:#94A3B8;margin:0 0 16px\">'+pxStr(m??t)+'</p><div style=\"text-align:right\"><button class=\"btn\" id=\"_mOk\">'+pxStr(ok||'OK')+'</button></div>');bx.querySelector('#_mOk').onclick=()=>{this.close();r(true);};});},confirm(t,m,ok,cn){return new Promise(r=>{const bx=this._open('<h3 style=\"margin:0 0 8px\">'+pxStr(m?t:'Confirm')+'</h3><p style=\"color:#94A3B8;margin:0 0 16px\">'+pxStr(m??t)+'</p><div style=\"display:flex;gap:8px;justify-content:flex-end\"><button class=\"btn\" style=\"background:#21262D\" id=\"_mCn\">'+pxStr(cn||'Cancel')+'</button><button class=\"btn\" id=\"_mOk\">'+pxStr(ok||'OK')+'</button></div>');bx.querySelector('#_mCn').onclick=()=>{this.close();r(false);};bx.querySelector('#_mOk').onclick=()=>{this.close();r(true);};});},prompt(t,h,df){return new Promise(r=>{const bx=this._open('<h3 style=\"margin:0 0 12px\">'+pxStr(t)+'</h3><input class=\"inp\" id=\"_mIn\" placeholder=\"'+pxStr(h||'')+'\" value=\"'+pxStr(df||'')+'\"><div style=\"display:flex;gap:8px;justify-content:flex-end;margin-top:14px\"><button class=\"btn\" style=\"background:#21262D\" id=\"_mCn\">Cancel</button><button class=\"btn\" id=\"_mOk\">OK</button></div>');const inp=bx.querySelector('#_mIn');inp.focus();bx.querySelector('#_mCn').onclick=()=>{this.close();r('');};bx.querySelector('#_mOk').onclick=()=>{this.close();r(inp.value);};});},loading(m){this._open('<div style=\"font-weight:700\">'+pxStr(m||'Loading...')+'</div>');return true;}},sandesh=dialog;\n")
        .append("const _cvState={tx:0,ty:0,dn:false,fn:null};function _cvEl(){return document.querySelector('canvas');}function _cvCtx(){const c=_cvEl();return c?c.getContext('2d'):null;}\n")
        .append("const canvas={clear(col){const c=_cvEl(),x=_cvCtx();if(!c||!x)return;x.fillStyle=col||'#0D1117';x.fillRect(0,0,c.width,c.height);},rect(a,b,w,h,col){const x=_cvCtx();if(!x)return;x.fillStyle=col||'#fff';x.fillRect(a,b,w,h);},circle(a,b,r,col){const x=_cvCtx();if(!x)return;x.fillStyle=col||'#fff';x.beginPath();x.arc(a,b,r,0,Math.PI*2);x.fill();},line(x1,y1,x2,y2,w,col){const x=_cvCtx();if(!x)return;x.strokeStyle=col||'#fff';x.lineWidth=w||2;x.beginPath();x.moveTo(x1,y1);x.lineTo(x2,y2);x.stroke();},text(s,a,b,sz,col){const x=_cvCtx();if(!x)return;x.fillStyle=col||'#fff';x.font='bold '+(sz||16)+'px sans-serif';x.fillText(pxStr(s),a,b);},width:()=>_cvEl()?.width||320,height:()=>_cvEl()?.height||260,touchX:()=>_cvState.tx,touchY:()=>_cvState.ty,touching:()=>_cvState.dn,onTouch(fn){_cvState.fn=fn;}},chitra=canvas;\n")
        .append("const _tmrs={};const timer={start(id,ms,fn){if(!fn){fn=ms;ms=id;id='default';}this.stop(id);_tmrs[id]=setInterval(()=>fn(),Math.max(30,Number(ms||100)));return true;},after:(ms,fn)=>(setTimeout(()=>fn(),Math.max(10,Number(ms||100))),true),stop:(id)=>(clearInterval(_tmrs[id||'default']),delete _tmrs[id||'default'],true),stopAll:()=>{for(const k in _tmrs){clearInterval(_tmrs[k]);delete _tmrs[k];}return true;}},samay=timer;\n")
        .append("const nav={go:(s,a)=>pxGo(pxStr(s),a),back:()=>pxBack(),arg:()=>_navArg,current:()=>_scr,canBack:()=>_navHist.length>0},disha=nav;\n")
        .append("const hw={vibrate:(ms)=>navigator.vibrate&&navigator.vibrate(ms||40),copy:(t)=>navigator.clipboard&&navigator.clipboard.writeText(pxStr(t)),speak:(t)=>window.speechSynthesis&&speechSynthesis.speak(new SpeechSynthesisUtterance(pxStr(t))),notify:(t,b)=>window.Notification&&Notification.requestPermission().then(p=>p==='granted'&&new Notification(pxStr(t),{body:pxStr(b||'')})),share:(t)=>navigator.share&&navigator.share({text:pxStr(t)}),openUrl:(u)=>window.open(pxStr(u),'_blank'),deviceName:()=>navigator.userAgent,cpuCores:()=>navigator.hardwareConcurrency||4,battery:()=>100,charging:()=>true,paste:async()=>navigator.clipboard&&navigator.clipboard.readText?await navigator.clipboard.readText():'',pickFile:(m)=>new Promise(r=>{const i=document.createElement('input');i.type='file';if(m)i.accept=pxStr(m);i.onchange=()=>r(i.files&&i.files[0]?URL.createObjectURL(i.files[0]):'');i.click();}),pickImage(){return this.pickFile('image/*');}},yantra=hw;\n")
        .append("function pxSha256(s){const b=new TextEncoder().encode(pxStr(s)),l=b.length*8,p=new Uint8Array(((b.length+8>>6)+1)*64);p.set(b);p[b.length]=128;new DataView(p.buffer).setUint32(p.length-4,l);const H=[0x6a09e667,0xbb67ae85,0x3c6ef372,0xa54ff53a,0x510e527f,0x9b05688c,0x1f83d9ab,0x5be0cd19],K=[0x428a2f98,0x71374491,0xb5c0fbcf,0xe9b5dba5,0x3956c25b,0x59f111f1,0x923f82a4,0xab1c5ed5,0xd807aa98,0x12835b01,0x243185be,0x550c7dc3,0x72be5d74,0x80deb1fe,0x9bdc06a7,0xc19bf174,0xe49b69c1,0xefbe4786,0x0fc19dc6,0x240ca1cc,0x2de92c6f,0x4a7484aa,0x5cb0a9dc,0x76f988da,0x983e5152,0xa831c66d,0xb00327c8,0xbf597fc7,0xc6e00bf3,0xd5a79147,0x06ca6351,0x14292967,0x27b70a85,0x2e1b2138,0x4d2c6dfc,0x53380d13,0x650a7354,0x766a0abb,0x81c2c92e,0x92722c85,0xa2bfe8a1,0xa81a664b,0xc24b8b70,0xc76c51a3,0xd192e819,0xd6990624,0xf40e3585,0x106aa070,0x19a4c116,0x1e376c08,0x2748774c,0x34b0bcb5,0x391c0cb3,0x4ed8aa4a,0x5b9cca4f,0x682e6ff3,0x748f82ee,0x78a5636f,0x84c87814,0x8cc70208,0x90befffa,0xa4506ceb,0xbef9a3f7,0xc67178f2],r=(x,n)=>(x>>>n)|(x<<32-n),W=new Uint32Array(64),dv=new DataView(p.buffer);for(let o=0;o<p.length;o+=64){for(let i=0;i<16;i++)W[i]=dv.getUint32(o+i*4);for(let i=16;i<64;i++)W[i]=(r(W[i-15],7)^r(W[i-15],18)^(W[i-15]>>>3))+W[i-16]+(r(W[i-2],17)^r(W[i-2],19)^(W[i-2]>>>10))+W[i-7]|0;let[a,b0,c,d,e,f,g,h]=H;for(let i=0;i<64;i++){const t1=h+(r(e,6)^r(e,11)^r(e,25))+((e&f)^(~e&g))+K[i]+W[i]|0,t2=(r(a,2)^r(a,13)^r(a,22))+((a&b0)^(a&c)^(b0&c))|0;h=g;g=f;f=e;e=d+t1|0;d=c;c=b0;b0=a;a=t1+t2|0;}[a,b0,c,d,e,f,g,h].forEach((v,i)=>H[i]=H[i]+v|0);}return H.map(v=>(v>>>0).toString(16).padStart(8,'0')).join('');}\n")
        .append("function pxHex(s){return Array.from(new TextEncoder().encode(pxStr(s))).map(b=>b.toString(16).padStart(2,'0')).join('');}\n")
        .append("function pxUnhex(h){const c=pxStr(h).replace(/\\s+/g,''),a=new Uint8Array(c.length/2);for(let i=0;i<a.length;i++)a[i]=parseInt(c.substr(i*2,2),16)||0;return new TextDecoder().decode(a);}\n")
        .append("function pxXor(s,k){const a=pxStr(s),b=pxStr(k);if(!b)return a;let o='';for(let i=0;i<a.length;i++)o+=String.fromCharCode(a.charCodeAt(i)^b.charCodeAt(i%b.length));return o;}\n")
        .append("const sys={time:()=>Date.now(),timeMs:()=>Date.now(),uuid:()=>crypto.randomUUID?crypto.randomUUID():String(Math.random()),sha256:pxSha256,hex:pxHex,hexEncode:pxHex,unhex:pxUnhex,hexDecode:pxUnhex,xor:pxXor,b64Encode:(s)=>btoa(unescape(encodeURIComponent(pxStr(s)))),b64Decode:(s)=>decodeURIComponent(escape(atob(pxStr(s)))),env:()=>'',cwd:()=>'/',os:()=>'web',arch:()=>'js'},tantra=sys,gupt=sys;\n")
        .append("const regex={match:(t,p)=>new RegExp(pxStr(p)).test(pxStr(t)),find:(t,p)=>(pxStr(t).match(new RegExp(pxStr(p)))||[''])[0],findAll:(t,p)=>pxStr(t).match(new RegExp(pxStr(p),'g'))||[],replace:(t,p,r)=>pxStr(t).replace(new RegExp(pxStr(p),'g'),pxStr(r)),split:(t,p)=>pxStr(t).split(new RegExp(pxStr(p)))};\n")
        .append("const dt={now:()=>Date.now(),iso:(ms)=>new Date(ms||Date.now()).toISOString(),year:(ms)=>new Date(ms||Date.now()).getFullYear(),month:(ms)=>new Date(ms||Date.now()).getMonth()+1,day:(ms)=>new Date(ms||Date.now()).getDate(),hour:(ms)=>new Date(ms||Date.now()).getHours(),minute:(ms)=>new Date(ms||Date.now()).getMinutes(),second:(ms)=>new Date(ms||Date.now()).getSeconds()};\n")
        .append("const json={parse:(s)=>{try{return JSON.parse(pxStr(s));}catch(e){return null;}},stringify:(v)=>JSON.stringify(v),encode:(v)=>JSON.stringify(v)};\n")
        .append("const data={count:(l)=>Array.isArray(l)?l.length:0,sum:(l)=>l.reduce((x,y)=>x+Number(y||0),0),mean:(l)=>l.length?l.reduce((x,y)=>x+Number(y||0),0)/l.length:0,avg:(l)=>data.mean(l),min:(l)=>Math.min(...l),max:(l)=>Math.max(...l)},stats=data,aankda=data;\n")
        .append("let _aud=null;const media={play(u){try{if(_aud)_aud.pause();_aud=new Audio(pxStr(u));_aud.play();return true;}catch(e){return false;}},pause:()=>!!(_aud&&(_aud.pause(),true)),resume:()=>!!(_aud&&(_aud.play(),true)),stop:()=>!!(_aud&&(_aud.pause(),_aud.currentTime=0,true)),playing:()=>!!(_aud&&!_aud.paused),pos:()=>_aud?Math.round(_aud.currentTime*1000):0,duration:()=>_aud&&_aud.duration?Math.round(_aud.duration*1000):0},awaz=media;\n")
        .append("const xml={parse(s){try{const d=new DOMParser().parseFromString(pxStr(s),'text/xml');const w=(el)=>({tag:el.tagName,attrs:Object.fromEntries([...el.attributes].map(a=>[a.name,a.value])),text:el.textContent.trim(),children:[...el.children].map(w)});return d.documentElement?w(d.documentElement):null;}catch(e){return null;}},find(nd,tg){const o=[];const f=(n)=>{if(!n)return;if(n.tag===tg)o.push(n);(n.children||[]).forEach(f);};f(nd);return o;}};\n")
        .append("const ml={dot:(x,y)=>x.reduce((s,v,i)=>s+Number(v||0)*Number(y[i]||0),0),norm:(x)=>Math.sqrt(x.reduce((s,v)=>s+Number(v||0)**2,0)),normalize:(x)=>{const n=ml.norm(x);return x.map(v=>n?Number(v||0)/n:0);},cosine:(x,y)=>{const d=ml.norm(x)*ml.norm(y);return d?ml.dot(x,y)/d:0;},add:(x,y)=>x.map((v,i)=>Number(v||0)+Number(y[i]||0)),sub:(x,y)=>x.map((v,i)=>Number(v||0)-Number(y[i]||0)),scale:(x,k)=>x.map(v=>Number(v||0)*Number(k||0)),relu:(v)=>Array.isArray(v)?v.map(x=>Math.max(0,Number(x||0))):Math.max(0,Number(v||0)),sigmoid:(v)=>Array.isArray(v)?v.map(x=>1/(1+Math.exp(-Number(x||0)))):1/(1+Math.exp(-Number(v||0))),tanh:(v)=>Array.isArray(v)?v.map(x=>Math.tanh(Number(x||0))):Math.tanh(Number(v||0)),softmax:(x)=>{const m=Math.max(...x.map(Number)),e=x.map(v=>Math.exp(Number(v)-m)),s=e.reduce((a,b)=>a+b,0);return e.map(v=>s?v/s:0);},argmax:(x)=>x.reduce((b,v,i,a)=>Number(v)>Number(a[b])?i:b,0),matmul:(A,B)=>A.map(r=>B[0].map((_,c)=>r.reduce((s,v,k)=>s+Number(v)*Number(B[k][c]),0))),zeros:(n,c)=>c?Array.from({length:n},()=>Array(c).fill(0)):Array(n).fill(0),mse:(p,t)=>p.length?p.reduce((s,v,i)=>s+(Number(v)-Number(t[i]||0))**2,0)/p.length:0},vec=ml;\n")
        .append("const game={hitRect:(x1,y1,w1,h1,x2,y2,w2,h2)=>x1<x2+w2&&x1+w1>x2&&y1<y2+h2&&y1+h1>y2,takkar:(...a)=>game.hitRect(...a),hitCircle:(x1,y1,r1,x2,y2,r2)=>(x1-x2)**2+(y1-y2)**2<=(r1+r2)**2,golTakkar:(...a)=>game.hitCircle(...a),pointInRect:(px,py,rx,ry,rw,rh)=>px>=rx&&px<=rx+rw&&py>=ry&&py<=ry+rh,dist:(x1,y1,x2,y2)=>Math.hypot(x2-x1,y2-y1),doori:(...a)=>game.dist(...a),lerp:(a,b,t)=>a+(b-a)*t,clamp:(v,lo,hi)=>Math.max(lo,Math.min(hi,v)),angle:(x1,y1,x2,y2)=>Math.atan2(y2-y1,x2-x1)*180/Math.PI,moveX:(x,ang,d)=>x+Math.cos(ang*Math.PI/180)*d,moveY:(y,ang,d)=>y+Math.sin(ang*Math.PI/180)*d},khel=game;\n")
        .append("const _wss={};const ws={connect(a,b,c,d){const hi=c!==undefined&&!pxStr(a).startsWith('ws')&&pxStr(b).startsWith('ws');const id=hi?pxStr(a):'default',url=hi?pxStr(b):pxStr(a),onM=hi?c:b,onC=hi?d:c;this.close(id);try{const s=new WebSocket(url);_wss[id]=s;s.onmessage=(e)=>{if(typeof onM==='function'){onM(e.data);pxRender();}};s.onclose=()=>{delete _wss[id];if(typeof onC==='function'){onC(id);pxRender();}};return true;}catch(e){return false;}},jodo:(...a)=>ws.connect(...a),send(a,b){const id=b!==undefined?pxStr(a):'default',msg=b!==undefined?pxStr(b):pxStr(a),s=_wss[id];if(s&&s.readyState===1){s.send(msg);return true;}return false;},bhejo:(...a)=>ws.send(...a),close(id){const k=pxStr(id||'default');if(_wss[k]){_wss[k].close();delete _wss[k];}return true;},band:(id)=>ws.close(id),connected:(id)=>!!(_wss[pxStr(id||'default')]&&_wss[pxStr(id||'default')].readyState===1),juda:(id)=>ws.connected(id)},websocket=ws;\n")
        .append("function pxGrad(s){let r=pxStr(s).trim(),d='135deg';if(r.startsWith('h:')||r.startsWith('H:')){d='90deg';r=r.slice(2);}else if(r.startsWith('v:')||r.startsWith('V:')){d='180deg';r=r.slice(2);}return 'linear-gradient('+d+','+r+')';}\n")
        .append("function pxSvg(n){const k=pxStr(n||'star').toLowerCase(),P={home:'M3 11l9-7 9 7M6 10v9h12v-9',search:'M10.5 4.5a6 6 0 1 0 0 12 6 6 0 0 0 0-12zm4.5 10.5l5 5',bell:'M12 4a5 5 0 0 0-5 5l-2 7h14l-2-7a5 5 0 0 0-5-5zm-2 15a2 2 0 0 0 4 0',settings:'M12 9a3 3 0 1 0 0 6 3 3 0 0 0 0-6zm0-5a8 8 0 1 0 0 16 8 8 0 0 0 0-16z',add:'M12 5v14M5 12h14',plus:'M12 5v14M5 12h14',close:'M6 6l12 12M18 6L6 18',back:'M19 12H5m6-6l-6 6 6 6',menu:'M4 6h16M4 12h16M4 18h16',check:'M4 12l5 5L20 6',heart:'M12 20S4 15 4 9a4.5 4.5 0 0 1 8-2.8A4.5 4.5 0 0 1 20 9c0 6-8 11-8 11z',user:'M12 8a4 4 0 1 0 0-8 4 4 0 0 0 0 8zm-7 12c2-5 12-5 14 0',trash:'M4 6h16m-2 0l-1 14H7L6 6m3 0V4h6v2',send:'M3 11l18-7-7 18-3-8z',play:'M7 4l13 8-13 8z',lock:'M6 10h12v10H6zm2 0V7a4 4 0 0 1 8 0v3',edit:'M14 4l6 6L9 21H3v-6z',star:'M12 3l2.7 5.5 6 .9-4.3 4.2 1 6L12 16.8 6.6 19.6l1-6-4.3-4.2 6-.9z'};return '<svg width=\"20\" height=\"20\" viewBox=\"0 0 24 24\" fill=\"none\" stroke=\"currentColor\" stroke-width=\"2.2\" stroke-linecap=\"round\" stroke-linejoin=\"round\"><path d=\"'+(P[k]||P.star)+'\"/></svg>';}\n")
        .append("function pxCall(o,m,a){if(o==null)return null;if(typeof o[m]==='function')return o[m](...a);if(Array.isArray(o)){if(m==='add'||m==='push'||m==='jodo'){o.push(a[0]);return true;}if(m==='pop'||m==='nikalo')return o.pop();if(m==='clear'||m==='saaf'){o.length=0;return true;}if(m==='remove'||m==='hatao'){const i=o.indexOf(a[0]);if(i>=0)o.splice(i,1);return i>=0;}if(m==='removeAt'){return o.splice(Number(a[0]|0),1)[0];}if(m==='join'||m==='milao')return o.join(a[0]??', ');if(m==='sort'||m==='kram')return o.sort();if(m==='reverse'||m==='ulto')return o.reverse();if(m==='len'||m==='lambai')return o.length;}if(typeof o==='object'){if(m==='set'||m==='rakho'){o[a[0]]=a[1];return true;}if(m==='get'||m==='lo')return o[a[0]]??a[1]??null;if(m==='has'||m==='hai')return a[0] in o;if(m==='keys'||m==='kunji')return Object.keys(o);if(m==='values'||m==='maan')return Object.values(o);}if(typeof o==='string'){if(m==='upper'||m==='bada')return o.toUpperCase();if(m==='lower'||m==='chhota')return o.toLowerCase();if(m==='trim'||m==='saaf')return o.trim();if(m==='split'||m==='tukde')return o.split(a[0]??' ');if(m==='replace'||m==='badlo')return o.replaceAll(pxStr(a[0]),pxStr(a[1]));if(m==='contains'||m==='shaamil')return o.includes(pxStr(a[0]));if(m==='startsWith')return o.startsWith(pxStr(a[0]));if(m==='endsWith')return o.endsWith(pxStr(a[0]));if(m==='substr')return o.slice(Number(a[0]|0),a[1]!=null?Number(a[1]|0):undefined);}return null;}\n")
        .append("function pxBuiltin(n,a){if(n==='print'||n==='show'||n==='dikhao'||n==='likho'||n==='bolo'){pxToast(a[0]);return null;}if(n==='go'||n==='jao'){pxGo(pxStr(a[0]),a[1]);return null;}if(n==='sleep'||n==='ruko')return new Promise(r=>setTimeout(r,Math.max(0,Number(a[0]||100))));if(n==='await'||n==='intezaar')return Array.isArray(a[0])?Promise.all(a[0]):Promise.resolve(a[0]);if(n==='async'||n==='saath')return Promise.resolve().then(()=>typeof a[0]==='function'?a[0](a[1]):null);if(n==='parallel'||n==='ek_saath')return Promise.all((a[0]||[]).map(f=>typeof f==='function'?f():null));if(n==='len'||n==='lambai'||n==='ginti')return pxLen(a[0]);if(n==='toNum'||n==='ank')return Number(a[0]||0);if(n==='toDec'||n==='dashamlav')return Number(a[0]||0);if(n==='toText'||n==='shabd')return pxStr(a[0]);if(n==='toFlag')return pxBool(a[0]);if(n==='abs')return Math.abs(Number(a[0]||0));if(n==='sqrt'||n==='vargmool')return Math.sqrt(Math.max(0,Number(a[0]||0)));if(n==='pow')return Math.pow(Number(a[0]||0),Number(a[1]||1));if(n==='min')return Math.min(Number(a[0]||0),Number(a[1]||0));if(n==='max')return Math.max(Number(a[0]||0),Number(a[1]||0));if(n==='round')return Math.round(Number(a[0]||0));if(n==='floor')return Math.floor(Number(a[0]||0));if(n==='ceil')return Math.ceil(Number(a[0]||0));if(n==='sin')return Math.sin(Number(a[0]||0));if(n==='cos')return Math.cos(Number(a[0]||0));if(n==='tan')return Math.tan(Number(a[0]||0));if(n==='atan2')return Math.atan2(Number(a[0]||0),Number(a[1]||0));if(n==='log')return Math.log(Math.max(1e-12,Number(a[0]||1)));if(n==='exp')return Math.exp(Number(a[0]||0));if(n==='upper'||n==='bada')return pxStr(a[0]).toUpperCase();if(n==='lower'||n==='chhota')return pxStr(a[0]).toLowerCase();if(n==='trim'||n==='saaf')return pxStr(a[0]).trim();if(n==='startsWith')return pxStr(a[0]).startsWith(pxStr(a[1]));if(n==='endsWith')return pxStr(a[0]).endsWith(pxStr(a[1]));if(n==='indexOf')return pxStr(a[0]).indexOf(pxStr(a[1]));if(n==='substr'){const s=pxStr(a[0]),st=Math.max(0,Number(a[1]||0)|0),en=a[2]!=null?Math.max(st,Number(a[2])|0):s.length;return s.slice(st,en);}if(n==='split'||n==='tukde')return pxStr(a[0]).split(a[1]??' ');if(n==='replace'||n==='badlo')return pxStr(a[0]).replaceAll(pxStr(a[1]),pxStr(a[2]));if(n==='contains'||n==='shaamil')return pxIn(a[1],a[0]);if(n==='bytes'){if(typeof a[0]==='string')return Array.from(new TextEncoder().encode(a[0]));if(Array.isArray(a[0]))return a[0].map(v=>Number(v||0)&255);return new Array(Math.max(0,Number(a[0]||0)|0)).fill(0);}if(n==='ord')return pxStr(a[0]).charCodeAt(0)||0;if(n==='chr')return String.fromCharCode(Number(a[0]||0));if(n==='random'||n==='andaza'){const lo=a.length>=2?Number(a[0]):0,hi=a.length>=2?Number(a[1]):Number(a[0]||100);return Math.floor(Math.random()*(hi-lo+1))+lo;}if(n==='keys'||n==='kunji')return Object.keys(a[0]||{});if(n==='values'||n==='maan')return Object.values(a[0]||{});if(n==='range'||n==='seema')return pxRange(a.length>=2?a[0]:0,(a.length>=2?a[1]:a[0])-1);if(n==='clone'||n==='nakal')return structuredClone(a[0]);if(n==='merge'||n==='milana')return Array.isArray(a[0])?a[0].concat(a[1]):Object.assign({},a[0],a[1]);if(n==='unique'||n==='anokha')return Array.from(new Set(a[0]||[]));if(n==='flatten'||n==='seedha')return (a[0]||[]).flat();if(n==='type'||n==='prakar')return a[0]==null?'null':Array.isArray(a[0])?'list':typeof a[0]==='number'?'num':typeof a[0]==='boolean'?'flag':typeof a[0]==='string'?'text':'map';if(typeof S[n]==='function')return S[n](...a);if(typeof globalThis[n]==='function')return globalThis[n](...a);return null;}\n");

        PxWebFlutterGen.WebModCtx wctx = new PxWebFlutterGen.WebModCtx(analysis);
        PxWebFlutterGen.TL_WCTX.set(wctx);
        Set<String> fnNames = new HashSet<String>();
        Set<String> clsNames = new HashSet<String>();
        String firstScr = "";
        try {
            if (analysis != null && analysis.topoOrder != null) {
                for (PxAnalyzer.ModuleUnit mu : analysis.topoOrder) {
                    if (mu == null || mu.program == null) continue;
                    String pfx = wctx.pfx(mu);
                    for (PxAst.FunctionDecl f : mu.program.functions) fnNames.add(pfx + f.name);
                    for (PxAst.ClassDecl c : mu.program.classes) clsNames.add(pfx + c.name);
                    if (mu.webAliases != null) {
                        for (String wa : mu.webAliases) {
                            String safe = PxProjectCompiler.safeJavaId(wa);
                            h.append("if(typeof ").append(safe).append("!=='undefined')S[").append(PxWebFlutterGen.jsStr(wa)).append("]=").append(safe).append(";\n");
                        }
                    }
                }
            }
            if (analysis != null && analysis.allScreens != null) {
                for (PxAst.ScreenDecl sc : analysis.allScreens.values()) {
                    for (PxAst.FunctionDecl f : sc.methods) fnNames.add(f.name);
                }
            }
            Set<String> asyncFns = PxWebStmtEmitter.computeWebAsyncFns(analysis, wctx);
            Set<String> emptyLocals = Collections.emptySet();

            if (analysis != null && analysis.topoOrder != null) {
                for (PxAnalyzer.ModuleUnit mu : analysis.topoOrder) {
                    if (mu == null || mu.program == null) continue;
                    wctx.cur = mu;
                    String pfx = wctx.pfx(mu);
                    for (PxAst.ClassDecl c : mu.program.classes) PxWebStmtEmitter.emitWebClass(pfx + c.name, mu, c, fnNames, clsNames, asyncFns, h);
                }
                for (PxAnalyzer.ModuleUnit mu : analysis.topoOrder) {
                    if (mu == null || mu.program == null) continue;
                    wctx.cur = mu;
                    String pfx = wctx.pfx(mu);
                    PxWebStmtEmitter.emitWebStmts(mu.program.topLevelStmts, fnNames, clsNames, asyncFns, emptyLocals, false, h);
                    for (PxAst.FunctionDecl f : mu.program.functions) PxWebStmtEmitter.emitWebFn(pfx + f.name, f, fnNames, clsNames, asyncFns, h);
                }
            }
            wctx.cur = wctx.entry;
            if (analysis != null && analysis.allScreens != null && !analysis.allScreens.isEmpty()) {
                firstScr = analysis.allScreens.keySet().iterator().next();
                for (PxAst.ScreenDecl sc : analysis.allScreens.values()) {
                    for (PxAst.AssignStmt st : sc.states) {
                        if (st.target instanceof PxAst.IdentExpr) {
                            h.append("S[").append(PxWebFlutterGen.jsStr(((PxAst.IdentExpr) st.target).name)).append("]=")
                            .append(PxWebExprEmitter.emitWebExpr(st.value, fnNames, clsNames, asyncFns, emptyLocals, false)).append(";\n");
                        }
                    }
                    for (PxAst.FunctionDecl f : sc.methods) PxWebStmtEmitter.emitWebFn(f.name, f, fnNames, clsNames, asyncFns, h);
                    h.append("function _scr_").append(PxProjectCompiler.safeJavaId(sc.name)).append("(root){\n");
                    PxWebUiEmitter.emitWebUi(sc.items, "root", fnNames, clsNames, asyncFns, emptyLocals, h);
                    h.append("}\n");
                }
            }
        } finally {
            PxWebFlutterGen.TL_WCTX.remove();
        }
        h.append("const _SCRS={");
        if (analysis != null && analysis.allScreens != null) {
            int idx = 0;
            for (String sn : analysis.allScreens.keySet()) {
                if (idx++ > 0) h.append(',');
                h.append(PxWebFlutterGen.jsStr(sn)).append(":_scr_").append(PxProjectCompiler.safeJavaId(sn));
            }
        }
        h.append("};\nfunction pxGo(n,a){if(_SCRS[n]){if(_scr&&_scr!==n)_navHist.push({s:_scr,a:_navArg});_scr=n;_navArg=a??null;pxRender();}}\n")
        .append("function pxBack(){if(!_navHist.length)return false;const p=_navHist.pop();_scr=p.s;_navArg=p.a;pxRender();return true;}\n")
        .append("function pxRender(){if(_rendering)return;_rendering=true;try{const r=document.getElementById('app');const ae=document.activeElement;const bk=ae&&ae.dataset?ae.dataset.pxBind:null;const sp=bk?ae.selectionStart:0;r.innerHTML='';if(_SCRS[_scr])_SCRS[_scr](r);else r.innerHTML='<div class=\"body\"><h2>")
        .append(PxWebFlutterGen.escHtml(title)).append("</h2></div>';if(bk){const ni=r.querySelector('[data-px-bind=\"'+bk+'\"]');if(ni){ni.focus();try{ni.setSelectionRange(sp,sp);}catch(e){}}}}finally{_rendering=false;}}\n");
        if (fnNames.contains("main")) {
            h.append("(async()=>{await pxFn_main();pxRender();})();\n");
        }
        h.append("_scr=").append(PxWebFlutterGen.jsStr(firstScr)).append(";pxRender();\nif('serviceWorker' in navigator&&location.protocol!=='file:')navigator.serviceWorker.register('./sw.js').catch(()=>{});\n</script></body></html>\n");
        return h.toString();
    }
}
