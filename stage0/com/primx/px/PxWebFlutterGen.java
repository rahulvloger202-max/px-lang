package com.primx.px;

import java.util.Collections;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

final class PxWebFlutterGen {

    private static final class WebModCtx {
        final PxAnalyzer.ModuleUnit entry;
        final java.util.Map<String, String> modPfx = new java.util.HashMap<String, String>();
        final java.util.Map<String, Set<String>> modGlobals = new java.util.HashMap<String, Set<String>>();
        PxAnalyzer.ModuleUnit cur;

        WebModCtx(PxAnalyzer.Result analysis) {
            this.entry = analysis != null ? analysis.entryModule : null;
            this.cur = this.entry;
            if (analysis != null && analysis.topoOrder != null) {
                for (int i = 0; i < analysis.topoOrder.size(); i++) {
                    PxAnalyzer.ModuleUnit mu = analysis.topoOrder.get(i);
                    if (mu == null) continue;
                    modPfx.put(mu.key, mu == entry ? "" : ("m" + i + "_"));
                    Set<String> g = new HashSet<String>();
                    if (mu.program != null) collectTop(mu.program.topLevelStmts, g);
                    modGlobals.put(mu.key, g);
                }
            }
        }

        private static void collectTop(List<PxAst.Stmt> stmts, Set<String> out) {
            if (stmts == null) return;
            for (PxAst.Stmt s : stmts) {
                if (s instanceof PxAst.AssignStmt && ((PxAst.AssignStmt) s).target instanceof PxAst.IdentExpr) {
                    out.add(((PxAst.IdentExpr) ((PxAst.AssignStmt) s).target).name);
                }
            }
        }

        String pfx(PxAnalyzer.ModuleUnit mu) {
            if (mu == null || mu == entry) return "";
            String p = modPfx.get(mu.key);
            return p != null ? p : "";
        }

        PxAnalyzer.ModuleUnit importedMod(String alias) {
            return (cur != null && alias != null) ? cur.imports.get(alias) : null;
        }

        String resolveGlobal(String name) {
            if (cur != null && cur != entry) {
                Set<String> g = modGlobals.get(cur.key);
                if (g != null && g.contains(name)) return pfx(cur) + name;
            }
            return null;
        }

        String resolveFn(String name, Set<String> fnNames) {
            String qp = pfx(cur) + name;
            if (fnNames.contains(qp)) return qp;
            return fnNames.contains(name) ? name : null;
        }

        String resolveCls(String name, Set<String> clsNames) {
            String qp = pfx(cur) + name;
            if (clsNames.contains(qp)) return qp;
            return clsNames.contains(name) ? name : null;
        }

        String resolveSuper(PxAnalyzer.ModuleUnit owner, String rawSuper, Set<String> clsNames) {
            if (rawSuper == null || rawSuper.isEmpty()) return null;
            int dot = rawSuper.indexOf('.');
            if (dot > 0 && owner != null) {
                PxAnalyzer.ModuleUnit dep = owner.imports.get(rawSuper.substring(0, dot));
                String cn = rawSuper.substring(dot + 1);
                if (dep != null && clsNames.contains(pfx(dep) + cn)) return pfx(dep) + cn;
                return clsNames.contains(cn) ? cn : null;
            }
            String qp = pfx(owner) + rawSuper;
            if (clsNames.contains(qp)) return qp;
            return clsNames.contains(rawSuper) ? rawSuper : null;
        }
    }

    private static final ThreadLocal<WebModCtx> TL_WCTX = new ThreadLocal<WebModCtx>();

    private PxWebFlutterGen() {
    }

    static String buildReactiveWebHtml(PxAnalyzer.Result analysis) {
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
        .append("<title>").append(escHtml(title)).append("</title><style>")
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

        WebModCtx wctx = new WebModCtx(analysis);
        TL_WCTX.set(wctx);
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
                            h.append("if(typeof ").append(safe).append("!=='undefined')S[").append(jsStr(wa)).append("]=").append(safe).append(";\n");
                        }
                    }
                }
            }
            if (analysis != null && analysis.allScreens != null) {
                for (PxAst.ScreenDecl sc : analysis.allScreens.values()) {
                    for (PxAst.FunctionDecl f : sc.methods) fnNames.add(f.name);
                }
            }
            Set<String> asyncFns = computeWebAsyncFns(analysis, wctx);
            Set<String> emptyLocals = Collections.emptySet();

            if (analysis != null && analysis.topoOrder != null) {
                for (PxAnalyzer.ModuleUnit mu : analysis.topoOrder) {
                    if (mu == null || mu.program == null) continue;
                    wctx.cur = mu;
                    String pfx = wctx.pfx(mu);
                    for (PxAst.ClassDecl c : mu.program.classes) emitWebClass(pfx + c.name, mu, c, fnNames, clsNames, asyncFns, h);
                }
                for (PxAnalyzer.ModuleUnit mu : analysis.topoOrder) {
                    if (mu == null || mu.program == null) continue;
                    wctx.cur = mu;
                    String pfx = wctx.pfx(mu);
                    emitWebStmts(mu.program.topLevelStmts, fnNames, clsNames, asyncFns, emptyLocals, false, h);
                    for (PxAst.FunctionDecl f : mu.program.functions) emitWebFn(pfx + f.name, f, fnNames, clsNames, asyncFns, h);
                }
            }
            wctx.cur = wctx.entry;
            if (analysis != null && analysis.allScreens != null && !analysis.allScreens.isEmpty()) {
                firstScr = analysis.allScreens.keySet().iterator().next();
                for (PxAst.ScreenDecl sc : analysis.allScreens.values()) {
                    for (PxAst.AssignStmt st : sc.states) {
                        if (st.target instanceof PxAst.IdentExpr) {
                            h.append("S[").append(jsStr(((PxAst.IdentExpr) st.target).name)).append("]=")
                            .append(emitWebExpr(st.value, fnNames, clsNames, asyncFns, emptyLocals, false)).append(";\n");
                        }
                    }
                    for (PxAst.FunctionDecl f : sc.methods) emitWebFn(f.name, f, fnNames, clsNames, asyncFns, h);
                    h.append("function _scr_").append(PxProjectCompiler.safeJavaId(sc.name)).append("(root){\n");
                    emitWebUi(sc.items, "root", fnNames, clsNames, asyncFns, emptyLocals, h);
                    h.append("}\n");
                }
            }
        } finally {
            TL_WCTX.remove();
        }
        h.append("const _SCRS={");
        if (analysis != null && analysis.allScreens != null) {
            int idx = 0;
            for (String sn : analysis.allScreens.keySet()) {
                if (idx++ > 0) h.append(',');
                h.append(jsStr(sn)).append(":_scr_").append(PxProjectCompiler.safeJavaId(sn));
            }
        }
        h.append("};\nfunction pxGo(n,a){if(_SCRS[n]){if(_scr&&_scr!==n)_navHist.push({s:_scr,a:_navArg});_scr=n;_navArg=a??null;pxRender();}}\n")
        .append("function pxBack(){if(!_navHist.length)return false;const p=_navHist.pop();_scr=p.s;_navArg=p.a;pxRender();return true;}\n")
        .append("function pxRender(){if(_rendering)return;_rendering=true;try{const r=document.getElementById('app');const ae=document.activeElement;const bk=ae&&ae.dataset?ae.dataset.pxBind:null;const sp=bk?ae.selectionStart:0;r.innerHTML='';if(_SCRS[_scr])_SCRS[_scr](r);else r.innerHTML='<div class=\"body\"><h2>")
        .append(escHtml(title)).append("</h2></div>';if(bk){const ni=r.querySelector('[data-px-bind=\"'+bk+'\"]');if(ni){ni.focus();try{ni.setSelectionRange(sp,sp);}catch(e){}}}}finally{_rendering=false;}}\n");
        if (fnNames.contains("main")) {
            h.append("(async()=>{await pxFn_main();pxRender();})();\n");
        }
        h.append("_scr=").append(jsStr(firstScr)).append(";pxRender();\nif('serviceWorker' in navigator&&location.protocol!=='file:')navigator.serviceWorker.register('./sw.js').catch(()=>{});\n</script></body></html>\n");
        return h.toString();
    }

    private static Set<String> computeWebAsyncFns(PxAnalyzer.Result analysis, WebModCtx wctx) {
        Set<String> asyncSet = new HashSet<String>();
        if (analysis == null) return asyncSet;
        List<String> keys = new ArrayList<String>();
        List<PxAst.FunctionDecl> all = new ArrayList<PxAst.FunctionDecl>();
        if (analysis.topoOrder != null) {
            for (PxAnalyzer.ModuleUnit mu : analysis.topoOrder) {
                if (mu == null || mu.program == null) continue;
                String pfx = wctx.pfx(mu);
                for (PxAst.FunctionDecl f : mu.program.functions) { keys.add(pfx + f.name); all.add(f); }
                for (PxAst.ClassDecl c : mu.program.classes) {
                    for (PxAst.FunctionDecl m : c.methods) { keys.add(m.name); all.add(m); }
                }
            }
        }
        if (analysis.allScreens != null) {
            for (PxAst.ScreenDecl sc : analysis.allScreens.values()) {
                for (PxAst.FunctionDecl f : sc.methods) { keys.add(f.name); all.add(f); }
            }
        }
        boolean changed = true;
        while (changed) {
            changed = false;
            for (int i = 0; i < all.size(); i++) {
                String k = keys.get(i);
                PxAst.FunctionDecl f = all.get(i);
                if (!asyncSet.contains(k) && stmtsNeedAsync(f.body, asyncSet)) {
                    asyncSet.add(k);
                    asyncSet.add(f.name);
                    changed = true;
                }
            }
        }
        return asyncSet;
    }

    private static boolean stmtsNeedAsync(List<PxAst.Stmt> stmts, Set<String> asyncSet) {
        if (stmts == null) return false;
        for (PxAst.Stmt s : stmts) {
            if (s instanceof PxAst.AssignStmt && exprNeedsAsync(((PxAst.AssignStmt) s).value, asyncSet)) return true;
            if (s instanceof PxAst.ReturnStmt && exprNeedsAsync(((PxAst.ReturnStmt) s).value, asyncSet)) return true;
            if (s instanceof PxAst.ExprStmt && exprNeedsAsync(((PxAst.ExprStmt) s).expr, asyncSet)) return true;
            if (s instanceof PxAst.IfStmt) {
                for (PxAst.IfBranch b : ((PxAst.IfStmt) s).branches) {
                    if (exprNeedsAsync(b.condition, asyncSet) || stmtsNeedAsync(b.body, asyncSet)) return true;
                }
                if (stmtsNeedAsync(((PxAst.IfStmt) s).elseBranch, asyncSet)) return true;
            }
            if (s instanceof PxAst.ForStmt && (exprNeedsAsync(((PxAst.ForStmt) s).iterable, asyncSet) || stmtsNeedAsync(((PxAst.ForStmt) s).body, asyncSet))) return true;
            if (s instanceof PxAst.WhileStmt && (exprNeedsAsync(((PxAst.WhileStmt) s).condition, asyncSet) || stmtsNeedAsync(((PxAst.WhileStmt) s).body, asyncSet))) return true;
            if (s instanceof PxAst.TryStmt) {
                PxAst.TryStmt ts = (PxAst.TryStmt) s;
                if (stmtsNeedAsync(ts.tryBody, asyncSet) || stmtsNeedAsync(ts.catchBody, asyncSet) || stmtsNeedAsync(ts.finallyBody, asyncSet)) return true;
            }
        }
        return false;
    }

    private static boolean exprNeedsAsync(PxAst.Expr e, Set<String> asyncSet) {
        if (e == null) return false;
        if (e instanceof PxAst.CallExpr) {
            PxAst.CallExpr c = (PxAst.CallExpr) e;
            for (PxAst.CallArg a : c.args) if (exprNeedsAsync(a.value, asyncSet)) return true;
            if (c.callee instanceof PxAst.IdentExpr) {
                String fn = ((PxAst.IdentExpr) c.callee).name;
                if ("sleep".equals(fn) || "ruko".equals(fn) || "await".equals(fn) || "intezaar".equals(fn)
                        || "input".equals(fn) || "pucho".equals(fn) || "parallel".equals(fn) || "ek_saath".equals(fn)
                        || asyncSet.contains(fn)) return true;
            } else if (c.callee instanceof PxAst.MemberExpr) {
                PxAst.MemberExpr m = (PxAst.MemberExpr) c.callee;
                if (m.object instanceof PxAst.IdentExpr) {
                    String on = ((PxAst.IdentExpr) m.object).name;
                    if ("net".equals(on) || "http".equals(on) || "jaal".equals(on)
                            || "dialog".equals(on) || "sandesh".equals(on)) return true;
                    if (("hw".equals(on) || "yantra".equals(on)) && ("pickFile".equals(m.property) || "pickImage".equals(m.property))) return true;
                    if (("file".equals(on) || "fs".equals(on)) && "asset".equals(m.property)) return true;
                }
                if (asyncSet.contains(m.property)) return true;
            }
        } else if (e instanceof PxAst.BinaryExpr) {
            return exprNeedsAsync(((PxAst.BinaryExpr) e).left, asyncSet) || exprNeedsAsync(((PxAst.BinaryExpr) e).right, asyncSet);
        } else if (e instanceof PxAst.UnaryExpr) {
            return exprNeedsAsync(((PxAst.UnaryExpr) e).right, asyncSet);
        } else if (e instanceof PxAst.TernaryExpr) {
            PxAst.TernaryExpr t = (PxAst.TernaryExpr) e;
            return exprNeedsAsync(t.condition, asyncSet) || exprNeedsAsync(t.thenExpr, asyncSet) || exprNeedsAsync(t.elseExpr, asyncSet);
        }
        return false;
    }

    private static void emitWebClass(String qClsName, PxAnalyzer.ModuleUnit owner, PxAst.ClassDecl c, Set<String> fnNames, Set<String> clsNames, Set<String> asyncFns, StringBuilder h) {
        h.append("class ").append(PxProjectCompiler.safeJavaId(qClsName));
        if (c.superClass != null) {
            WebModCtx wctx = TL_WCTX.get();
            String qSup = wctx != null ? wctx.resolveSuper(owner, c.superClass, clsNames) : null;
            if (qSup == null) qSup = c.superClass.indexOf('.') >= 0 ? c.superClass.substring(c.superClass.indexOf('.') + 1) : c.superClass;
            h.append(" extends ").append(PxProjectCompiler.safeJavaId(qSup));
        }
        h.append("{\nconstructor(..._a){\n");
        if (c.superClass != null) h.append("super(..._a);\n");
        Set<String> emptyLocs = Collections.emptySet();
        for (PxAst.FieldDecl fd : c.fields) {
            h.append("this.").append(fd.name).append('=').append(emitWebExpr(fd.defaultValue, fnNames, clsNames, asyncFns, emptyLocs, false)).append(";\n");
        }
        boolean hasInit = false;
        for (PxAst.FunctionDecl m : c.methods) if ("init".equals(m.name)) { hasInit = true; break; }
        if (hasInit) {
            h.append("this.init(..._a);\n");
        } else {
            for (int i = 0; i < c.fields.size(); i++) {
                h.append("if(_a.length>").append(i).append(")this.").append(c.fields.get(i).name).append("=_a[").append(i).append("];\n");
            }
        }
        h.append("}\ntoMap(){return Object.assign({},this);}\n");
        for (PxAst.FunctionDecl m : c.methods) {
            boolean isAs = asyncFns.contains(m.name);
            Set<String> locs = new HashSet<String>();
            h.append(isAs ? "async " : "").append(PxProjectCompiler.safeJavaId(m.name)).append("(");
            for (int i = 0; i < m.params.size(); i++) {
                if (i > 0) h.append(',');
                String pn = m.params.get(i).name;
                locs.add(pn);
                h.append(pn);
                if (m.params.get(i).defaultValue != null) {
                    h.append('=').append(emitWebExpr(m.params.get(i).defaultValue, fnNames, clsNames, asyncFns, locs, false));
                }
            }
            h.append("){\n");
            emitWebStmts(m.body, fnNames, clsNames, asyncFns, locs, true, h);
            h.append("}\n");
        }
        h.append("}\n");
    }

    private static void emitWebFn(String qFnName, PxAst.FunctionDecl f, Set<String> fnNames, Set<String> clsNames, Set<String> asyncFns, StringBuilder h) {
        Set<String> locs = new HashSet<String>();
        boolean isAs = asyncFns.contains(qFnName);
        h.append(isAs ? "async function pxFn_" : "function pxFn_").append(PxProjectCompiler.safeJavaId(qFnName)).append("(");
        for (int i = 0; i < f.params.size(); i++) {
            if (i > 0) h.append(',');
            String pn = f.params.get(i).name;
            locs.add(pn);
            h.append(pn);
            if (f.params.get(i).defaultValue != null) {
                h.append('=').append(emitWebExpr(f.params.get(i).defaultValue, fnNames, clsNames, asyncFns, locs, false));
            }
        }
        h.append("){\n");
        emitWebStmts(f.body, fnNames, clsNames, asyncFns, locs, false, h);
        h.append("}\n");
    }

    private static void emitWebStmts(List<PxAst.Stmt> stmts, Set<String> fnNames, Set<String> clsNames, Set<String> asyncFns, Set<String> locs, boolean inClass, StringBuilder h) {
        if (stmts == null) return;
        for (PxAst.Stmt s : stmts) {
            if (s instanceof PxAst.AssignStmt) {
                PxAst.AssignStmt a = (PxAst.AssignStmt) s;
                if (a.isLocal && a.target instanceof PxAst.IdentExpr && locs instanceof HashSet) {
                    String vn = ((PxAst.IdentExpr) a.target).name;
                    String rhs = emitWebExpr(a.value, fnNames, clsNames, asyncFns, locs, inClass);
                    if (locs.add(vn)) h.append("let ").append(vn).append('=').append(rhs).append(";\n");
                    else h.append(vn).append('=').append(rhs).append(";\n");
                } else {
                    h.append(emitWebExpr(a.target, fnNames, clsNames, asyncFns, locs, inClass)).append('=').append(emitWebExpr(a.value, fnNames, clsNames, asyncFns, locs, inClass)).append(";\n");
                }
            } else if (s instanceof PxAst.IfStmt) {
                PxAst.IfStmt ifs = (PxAst.IfStmt) s;
                for (int i = 0; i < ifs.branches.size(); i++) {
                    PxAst.IfBranch b = ifs.branches.get(i);
                    h.append(i == 0 ? "if(pxBool(" : "else if(pxBool(").append(emitWebExpr(b.condition, fnNames, clsNames, asyncFns, locs, inClass)).append(")){\n");
                    emitWebStmts(b.body, fnNames, clsNames, asyncFns, locs, inClass, h);
                    h.append("}\n");
                }
                if (ifs.elseBranch != null) { h.append("else{\n"); emitWebStmts(ifs.elseBranch, fnNames, clsNames, asyncFns, locs, inClass, h); h.append("}\n"); }
            } else if (s instanceof PxAst.ForStmt) {
                PxAst.ForStmt f = (PxAst.ForStmt) s;
                Set<String> nl = new HashSet<String>(locs); nl.add(f.varName);
                h.append("for(const ").append(f.varName).append(" of (").append(emitWebExpr(f.iterable, fnNames, clsNames, asyncFns, locs, inClass)).append("||[])){\n");
                emitWebStmts(f.body, fnNames, clsNames, asyncFns, nl, inClass, h);
                h.append("}\n");
            } else if (s instanceof PxAst.WhileStmt) {
                PxAst.WhileStmt w = (PxAst.WhileStmt) s;
                h.append("for(let _g=0;_g<500000&&pxBool(").append(emitWebExpr(w.condition, fnNames, clsNames, asyncFns, locs, inClass)).append(");_g++){\n");
                emitWebStmts(w.body, fnNames, clsNames, asyncFns, locs, inClass, h);
                h.append("}\n");
            } else if (s instanceof PxAst.ReturnStmt) {
                PxAst.ReturnStmt r = (PxAst.ReturnStmt) s;
                h.append("return ").append(r.value != null ? emitWebExpr(r.value, fnNames, clsNames, asyncFns, locs, inClass) : "null").append(";\n");
            } else if (s instanceof PxAst.BreakStmt) { h.append("break;\n"); }
            else if (s instanceof PxAst.ContinueStmt) { h.append("continue;\n"); }
            else if (s instanceof PxAst.TryStmt) {
                PxAst.TryStmt ts = (PxAst.TryStmt) s;
                h.append("try{\n");
                emitWebStmts(ts.tryBody, fnNames, clsNames, asyncFns, locs, inClass, h);
                h.append("}catch(_e){\n");
                if (ts.catchVar != null && !ts.catchVar.isEmpty()) {
                    h.append("const ").append(ts.catchVar).append("=(_e&&_e.message)?_e.message:String(_e);\n");
                }
                if (ts.catchBody != null) emitWebStmts(ts.catchBody, fnNames, clsNames, asyncFns, locs, inClass, h);
                h.append("}");
                if (ts.finallyBody != null) { h.append("finally{\n"); emitWebStmts(ts.finallyBody, fnNames, clsNames, asyncFns, locs, inClass, h); h.append("}"); }
                h.append("\n");
            } else if (s instanceof PxAst.MatchStmt) {
                PxAst.MatchStmt ms = (PxAst.MatchStmt) s;
                String mv = "_mt" + (System.identityHashCode(ms) & 0xFFFF);
                h.append("{const ").append(mv).append('=').append(emitWebExpr(ms.target, fnNames, clsNames, asyncFns, locs, inClass)).append(";\n");
                for (int i = 0; i < ms.cases.size(); i++) {
                    PxAst.MatchCase mc = ms.cases.get(i);
                    h.append(i == 0 ? "if(" : "else if(");
                    for (int j = 0; j < mc.patterns.size(); j++) {
                        if (j > 0) h.append("||");
                        h.append(mv).append("==").append(emitWebExpr(mc.patterns.get(j), fnNames, clsNames, asyncFns, locs, inClass));
                    }
                    h.append("){\n");
                    emitWebStmts(mc.body, fnNames, clsNames, asyncFns, locs, inClass, h);
                    h.append("}\n");
                }
                if (ms.defaultBody != null) {
                    h.append(ms.cases.isEmpty() ? "{\n" : "else{\n");
                    emitWebStmts(ms.defaultBody, fnNames, clsNames, asyncFns, locs, inClass, h);
                    h.append("}\n");
                }
                h.append("}\n");
            } else if (s instanceof PxAst.ThrowStmt) {
                h.append("throw new Error(pxStr(").append(emitWebExpr(((PxAst.ThrowStmt) s).value, fnNames, clsNames, asyncFns, locs, inClass)).append("));\n");
            } else if (s instanceof PxAst.ExprStmt) {
                PxAst.Expr ex = ((PxAst.ExprStmt) s).expr;
                if (ex instanceof PxAst.IdentExpr) {
                    String rawFn = ((PxAst.IdentExpr) ex).name;
                    WebModCtx wctx = TL_WCTX.get();
                    String qFn = wctx != null ? wctx.resolveFn(rawFn, fnNames) : (fnNames.contains(rawFn) ? rawFn : null);
                    if (qFn != null && !locs.contains(rawFn)) {
                        h.append(asyncFns.contains(qFn) ? "await pxFn_" : "pxFn_").append(PxProjectCompiler.safeJavaId(qFn)).append("();\n");
                    } else {
                        h.append(emitWebExpr(ex, fnNames, clsNames, asyncFns, locs, inClass)).append(";\n");
                    }
                } else {
                    h.append(emitWebExpr(ex, fnNames, clsNames, asyncFns, locs, inClass)).append(";\n");
                }
            }
        }
    }

    private static void emitWebUi(List<PxAst.UiItem> items, String parent, Set<String> fnNames, Set<String> clsNames, Set<String> asyncFns, Set<String> locs, StringBuilder h) {
        if (items == null) return;
        for (PxAst.UiItem it : items) {
            if (it instanceof PxAst.UiIf) {
                PxAst.UiIf uif = (PxAst.UiIf) it;
                for (int i = 0; i < uif.branches.size(); i++) {
                    PxAst.UiBranch b = uif.branches.get(i);
                    h.append(i == 0 ? "if(pxBool(" : "else if(pxBool(").append(emitWebExpr(b.condition, fnNames, clsNames, asyncFns, locs, false)).append(")){\n");
                    emitWebUi(b.body, parent, fnNames, clsNames, asyncFns, locs, h);
                    h.append("}\n");
                }
                if (uif.elseBranch != null) { h.append("else{\n"); emitWebUi(uif.elseBranch, parent, fnNames, clsNames, asyncFns, locs, h); h.append("}\n"); }
            } else if (it instanceof PxAst.UiFor) {
                PxAst.UiFor uf = (PxAst.UiFor) it;
                Set<String> nl = new HashSet<String>(locs); nl.add(uf.varName);
                h.append("for(const ").append(uf.varName).append(" of (").append(emitWebExpr(uf.iterable, fnNames, clsNames, asyncFns, locs, false)).append("||[])){\n");
                emitWebUi(uf.body, parent, fnNames, clsNames, asyncFns, nl, h);
                h.append("}\n");
            } else if (it instanceof PxAst.UiWidget) {
                PxAst.UiWidget w = (PxAst.UiWidget) it;
                String wt = w.widgetType;
                String el = "_e" + (System.identityHashCode(w) & 0xFFFF);
                String tag = ("button".equals(wt) || "btn".equals(wt) || "fab".equals(wt) || "icon".equals(wt)) ? "button"
                : "input".equals(wt) ? "input" : "divider".equals(wt) ? "hr"
                : ("image".equals(wt) || "img".equals(wt)) ? "img"
                : "video".equals(wt) ? "video"
                : "canvas".equals(wt) ? "canvas"
                : ("web".equals(wt) || "webview".equals(wt)) ? "iframe" : "div";
                h.append("{const ").append(el).append("=document.createElement('").append(tag).append("');\n");
                if ("topbar".equals(wt) || "appbar".equals(wt)) {
                    h.append(el).append(".className='bar';\n");
                    if (!w.positionalArgs.isEmpty() && w.children.isEmpty()) {
                        h.append(el).append(".innerHTML='<strong style=\"font-size:18px\">'+pxStr(").append(emitWebExpr(w.positionalArgs.get(0), fnNames, clsNames, asyncFns, locs, false)).append(")+'</strong>';\n");
                    }
                } else if ("bottombar".equals(wt) || "navbar".equals(wt)) {
                    h.append(el).append(".className='bar bbar';\n");
                } else if ("scroll".equals(wt)) {
                    h.append(el).append(".className='body';\n");
                } else if ("list".equals(wt)) {
                    h.append(el).append(".className='body';\n");
                    if (!w.positionalArgs.isEmpty()) {
                        String iv = "item";
                        PxAst.Expr ve = w.props.containsKey("var") ? w.props.get("var") : w.props.get("as");
                        if (ve instanceof PxAst.LiteralExpr && ((PxAst.LiteralExpr) ve).value instanceof String) iv = ((String) ((PxAst.LiteralExpr) ve).value).trim();
                        Set<String> nl = new HashSet<String>(locs); nl.add(iv); nl.add("index");
                        h.append("const _ld=").append(emitWebExpr(w.positionalArgs.get(0), fnNames, clsNames, asyncFns, locs, false)).append("||[];for(let index=0;index<_ld.length;index++){const ").append(iv).append("=_ld[index];\n");
                        emitWebUi(w.children, el, fnNames, clsNames, asyncFns, nl, h);
                        h.append("}\n");
                    }
                } else if ("card".equals(wt) || "box".equals(wt)) {
                    h.append(el).append(".className='card';\n");
                } else if ("row".equals(wt)) {
                    h.append(el).append(".className='row';\n");
                } else if ("col".equals(wt)) {
                    h.append(el).append(".className='col';\n");
                } else if ("hero".equals(wt)) {
                    h.append(el).append(".className='hero';\n");
                    if (!w.positionalArgs.isEmpty()) {
                        h.append("{const _ht=document.createElement('div');_ht.style.cssText='font-size:22px;font-weight:800';_ht.textContent=pxStr(")
                        .append(emitWebExpr(w.positionalArgs.get(0), fnNames, clsNames, asyncFns, locs, false)).append(");").append(el).append(".appendChild(_ht);}\n");
                    }
                    if (w.props.containsKey("subtitle")) {
                        h.append("{const _hs=document.createElement('div');_hs.style.cssText='font-size:13.5px;opacity:.9;margin:6px 0 10px';_hs.textContent=pxStr(")
                        .append(emitWebExpr(w.props.get("subtitle"), fnNames, clsNames, asyncFns, locs, false)).append(");").append(el).append(".appendChild(_hs);}\n");
                    }
                } else if ("avatar".equals(wt)) {
                    String szE = w.props.containsKey("size") ? emitWebExpr(w.props.get("size"), fnNames, clsNames, asyncFns, locs, false) : "46";
                    String srcE = !w.positionalArgs.isEmpty() ? emitWebExpr(w.positionalArgs.get(0), fnNames, clsNames, asyncFns, locs, false) : "\"P\"";
                    h.append(el).append(".className='avatar';").append(el).append(".style.width=Number(").append(szE).append(")+'px';")
                    .append(el).append(".style.height=Number(").append(szE).append(")+'px';")
                    .append("{const _av=pxStr(").append(srcE).append(").trim();if(_av.startsWith('http')||_av.includes('/')||_av.endsWith('.png')||_av.endsWith('.jpg')){const _im=document.createElement('img');_im.src=pxAssetUrl(_av);_im.style.cssText='width:100%;height:100%;border-radius:50%;object-fit:cover';").append(el).append(".appendChild(_im);}else{").append(el).append(".textContent=(_av||'P').slice(0,2).toUpperCase();}}\n");
                } else if ("tabs".equals(wt)) {
                    String itE = !w.positionalArgs.isEmpty() ? emitWebExpr(w.positionalArgs.get(0), fnNames, clsNames, asyncFns, locs, false) : "[]";
                    PxAst.Expr acExpr = w.props.containsKey("active") ? w.props.get("active") : w.props.get("value");
                    String acE = acExpr != null ? emitWebExpr(acExpr, fnNames, clsNames, asyncFns, locs, false) : "0";
                    List<PxAst.Stmt> chg = w.events.get("change");
                    h.append(el).append(".className='tabs';{const _tl=").append(itE).append("||[];const _ac=").append(acE).append(";const _nm=typeof _ac==='number';_tl.forEach((_lb,_ti)=>{const _tb=document.createElement('button');_tb.className='tab'+((_nm?_ac===_ti:pxStr(_ac)===pxStr(_lb))?' on':'');_tb.textContent=pxStr(_lb);");
                    if (chg != null && !chg.isEmpty()) {
                        Set<String> nl = new HashSet<String>(locs); nl.add("value"); nl.add("index"); nl.add("label");
                        h.append("_tb.onclick=async function(){const value=_nm?_ti:pxStr(_lb),index=_ti,label=pxStr(_lb);\n");
                        emitWebStmts(chg, fnNames, clsNames, asyncFns, nl, false, h);
                        h.append("pxRender();};");
                    }
                    h.append(el).append(".appendChild(_tb);});}\n");
                } else if ("video".equals(wt)) {
                    h.append(el).append(".controls=true;").append(el).append(".style.cssText='width:100%;border-radius:14px;background:#000';\n");
                    if (!w.positionalArgs.isEmpty()) h.append(el).append(".src=pxAssetUrl(").append(emitWebExpr(w.positionalArgs.get(0), fnNames, clsNames, asyncFns, locs, false)).append(");\n");
                } else if ("chip".equals(wt) || "badge".equals(wt)) {
                    String defTxt = "badge".equals(wt) ? "\"1\"" : "\"Chip\"";
                    h.append(el).append(".className='").append(wt).append("';").append(el).append(".textContent=pxStr(")
                    .append(!w.positionalArgs.isEmpty() ? emitWebExpr(w.positionalArgs.get(0), fnNames, clsNames, asyncFns, locs, false) : defTxt).append(");\n");
                } else if ("grid".equals(wt)) {
                    String cols = !w.positionalArgs.isEmpty() ? emitWebExpr(w.positionalArgs.get(0), fnNames, clsNames, asyncFns, locs, false) : "2";
                    h.append(el).append(".className='grid';").append(el).append(".style.gridTemplateColumns='repeat('+(").append(cols).append("||2)+',1fr)';\n");
                } else if ("button".equals(wt) || "btn".equals(wt)) {
                    h.append(el).append(".className='btn';").append(el).append(".textContent=pxStr(")
                    .append(!w.positionalArgs.isEmpty() ? emitWebExpr(w.positionalArgs.get(0), fnNames, clsNames, asyncFns, locs, false) : "\"Button\"").append(");\n");
                } else if ("fab".equals(wt) || "icon".equals(wt)) {
                    String icArg = !w.positionalArgs.isEmpty() ? emitWebExpr(w.positionalArgs.get(0), fnNames, clsNames, asyncFns, locs, false) : ("\"add\"");
                    h.append(el).append(".className='").append("fab".equals(wt) ? "fab" : "icbtn").append("';")
                    .append(el).append(".innerHTML=pxSvg(").append(icArg).append(");\n");
                } else if ("input".equals(wt)) {
                    h.append(el).append(".className='inp';\n");
                    if (w.props.containsKey("hint")) h.append(el).append(".placeholder=pxStr(").append(emitWebExpr(w.props.get("hint"), fnNames, clsNames, asyncFns, locs, false)).append(");\n");
                    if (!w.positionalArgs.isEmpty() && w.positionalArgs.get(0) instanceof PxAst.IdentExpr) {
                        String bv = ((PxAst.IdentExpr) w.positionalArgs.get(0)).name;
                        h.append(el).append(".dataset.pxBind=").append(jsStr(bv)).append(";").append(el).append(".value=pxStr(S[")
                        .append(jsStr(bv)).append("]);").append(el).append(".oninput=function(){S[").append(jsStr(bv)).append("]=this.value;pxRender();};\n");
                    }
                } else if ("image".equals(wt) || "img".equals(wt)) {
                    if (!w.positionalArgs.isEmpty()) h.append(el).append(".src=pxAssetUrl(").append(emitWebExpr(w.positionalArgs.get(0), fnNames, clsNames, asyncFns, locs, false)).append(");").append(el).append(".style.maxWidth='100%';").append(el).append(".style.borderRadius='12px';\n");
                } else if ("canvas".equals(wt)) {
                    h.append(el).append(".width=360;").append(el).append(".height=").append(w.props.containsKey("height") ? emitWebExpr(w.props.get("height"), fnNames, clsNames, asyncFns, locs, false) : "260").append(";").append(el).append(".style.width='100%';").append(el).append(".style.borderRadius='14px';").append(el).append(".style.background='#0D1117';\n");
                    h.append(el).append(".onpointerdown=(e)=>{const r=").append(el).append(".getBoundingClientRect();_cvState.tx=Math.round(e.clientX-r.left);_cvState.ty=Math.round(e.clientY-r.top);_cvState.dn=true;if(_cvState.fn)_cvState.fn({x:_cvState.tx,y:_cvState.ty,down:true});};\n");
                    h.append(el).append(".onpointerup=()=>{_cvState.dn=false;if(_cvState.fn)_cvState.fn({x:_cvState.tx,y:_cvState.ty,down:false});};\n");
                } else if ("web".equals(wt) || "webview".equals(wt)) {
                    if (!w.positionalArgs.isEmpty()) h.append(el).append(".src=pxStr(").append(emitWebExpr(w.positionalArgs.get(0), fnNames, clsNames, asyncFns, locs, false)).append(");").append(el).append(".style.width='100%';").append(el).append(".style.height='360px';").append(el).append(".style.border='0';\n");
                } else if ("text".equals(wt)) {
                    h.append(el).append(".className='txt';").append(el).append(".textContent=pxStr(")
                    .append(!w.positionalArgs.isEmpty() ? emitWebExpr(w.positionalArgs.get(0), fnNames, clsNames, asyncFns, locs, false) : "\"\"").append(");\n");
                } else if ("toggle".equals(wt)) {
                    h.append("const _cb=document.createElement('input');_cb.type='checkbox';");
                    if (w.props.containsKey("value")) h.append("_cb.checked=pxBool(").append(emitWebExpr(w.props.get("value"), fnNames, clsNames, asyncFns, locs, false)).append(");");
                    List<PxAst.Stmt> chg = w.events.get("change");
                    if (chg != null && !chg.isEmpty()) {
                        Set<String> nl = new HashSet<String>(locs); nl.add("value");
                        h.append("_cb.onchange=async function(){const value=this.checked;\n");
                        emitWebStmts(chg, fnNames, clsNames, asyncFns, nl, false, h);
                        h.append("pxRender();};");
                    }
                    h.append("const _sp=document.createElement('span');_sp.textContent=pxStr(")
                    .append(!w.positionalArgs.isEmpty() ? emitWebExpr(w.positionalArgs.get(0), fnNames, clsNames, asyncFns, locs, false) : "\"\"")
                    .append(");").append(el).append(".className='row';").append(el).append(".appendChild(_cb);").append(el).append(".appendChild(_sp);\n");
                } else if ("slider".equals(wt) || "bar".equals(wt)) {
                    h.append("const _sl=document.createElement('input');_sl.type='range';");
                    if ("bar".equals(wt)) h.append("_sl.disabled=true;");
                    if (w.props.containsKey("max")) h.append("_sl.max=Number(").append(emitWebExpr(w.props.get("max"), fnNames, clsNames, asyncFns, locs, false)).append("||100);");
                    if (w.props.containsKey("value")) h.append("_sl.value=Number(").append(emitWebExpr(w.props.get("value"), fnNames, clsNames, asyncFns, locs, false)).append("||0);");
                    List<PxAst.Stmt> chg = "slider".equals(wt) ? w.events.get("change") : null;
                    if (chg != null && !chg.isEmpty()) {
                        Set<String> nl = new HashSet<String>(locs); nl.add("value");
                        h.append("_sl.oninput=async function(){const value=Number(this.value||0);\n");
                        emitWebStmts(chg, fnNames, clsNames, asyncFns, nl, false, h);
                        h.append("pxRender();};");
                    }
                    h.append("_sl.style.width='100%';").append(el).append(".appendChild(_sl);\n");
                }
                if (w.props.containsKey("color")) h.append(el).append(".style.color=pxStr(").append(emitWebExpr(w.props.get("color"), fnNames, clsNames, asyncFns, locs, false)).append(");\n");
                if (w.props.containsKey("bg")) h.append(el).append(".style.background=pxStr(").append(emitWebExpr(w.props.get("bg"), fnNames, clsNames, asyncFns, locs, false)).append(");\n");
                if (w.props.containsKey("gradient")) h.append(el).append(".style.background=pxGrad(").append(emitWebExpr(w.props.get("gradient"), fnNames, clsNames, asyncFns, locs, false)).append(");\n");
                if (w.props.containsKey("shadow")) h.append(el).append(".style.boxShadow='0 8px 24px rgba(0,0,0,.32)';\n");
                if (w.props.containsKey("bold")) h.append("if(pxBool(").append(emitWebExpr(w.props.get("bold"), fnNames, clsNames, asyncFns, locs, false)).append("))").append(el).append(".style.fontWeight='700';\n");
                if (w.props.containsKey("size")) h.append(el).append(".style.fontSize=Number(").append(emitWebExpr(w.props.get("size"), fnNames, clsNames, asyncFns, locs, false)).append(")+'px';\n");
                if (w.props.containsKey("radius")) h.append(el).append(".style.borderRadius=Number(").append(emitWebExpr(w.props.get("radius"), fnNames, clsNames, asyncFns, locs, false)).append(")+'px';\n");
                if (w.props.containsKey("padding")) h.append(el).append(".style.padding=Number(").append(emitWebExpr(w.props.get("padding"), fnNames, clsNames, asyncFns, locs, false)).append(")+'px';\n");
                if (w.props.containsKey("margin")) h.append(el).append(".style.margin=Number(").append(emitWebExpr(w.props.get("margin"), fnNames, clsNames, asyncFns, locs, false)).append(")+'px';\n");
                if (w.props.containsKey("gap")) h.append(el).append(".style.gap=Number(").append(emitWebExpr(w.props.get("gap"), fnNames, clsNames, asyncFns, locs, false)).append(")+'px';\n");
                if (w.props.containsKey("border")) h.append(el).append(".style.border='1px solid '+pxStr(").append(emitWebExpr(w.props.get("border"), fnNames, clsNames, asyncFns, locs, false)).append(");\n");
                if (w.props.containsKey("align")) h.append(el).append(".style.textAlign=pxStr(").append(emitWebExpr(w.props.get("align"), fnNames, clsNames, asyncFns, locs, false)).append(");\n");
                if (w.props.containsKey("font")) h.append("{const _fn=pxStr(").append(emitWebExpr(w.props.get("font"), fnNames, clsNames, asyncFns, locs, false)).append(");if(_fn==='mono'||_fn==='code')").append(el).append(".style.fontFamily='monospace';else if(_fn==='serif')").append(el).append(".style.fontFamily='serif';}\n");
                if (w.props.containsKey("opacity")) h.append(el).append(".style.opacity=Number(").append(emitWebExpr(w.props.get("opacity"), fnNames, clsNames, asyncFns, locs, false)).append(");\n");
                if (w.props.containsKey("width")) h.append("{const _wd=pxStr(").append(emitWebExpr(w.props.get("width"), fnNames, clsNames, asyncFns, locs, false)).append(");").append(el).append(".style.width=_wd==='wrap'?'auto':_wd==='full'?'100%':(Number(_wd)+'px');}\n");
                if (w.props.containsKey("height")) h.append(el).append(".style.height=Number(").append(emitWebExpr(w.props.get("height"), fnNames, clsNames, asyncFns, locs, false)).append(")+'px';\n");
                if (w.props.containsKey("visible")) h.append("if(!pxBool(").append(emitWebExpr(w.props.get("visible"), fnNames, clsNames, asyncFns, locs, false)).append("))").append(el).append(".style.display='none';\n");
                List<PxAst.Stmt> tap = w.events.get("tap") != null ? w.events.get("tap") : w.events.get("click");
                if (tap != null && !tap.isEmpty()) {
                    h.append(el).append(".onclick=async function(){\n");
                    emitWebStmts(tap, fnNames, clsNames, asyncFns, locs, false, h);
                    h.append("pxRender();};\n");
                }
                if (!"list".equals(wt)) emitWebUi(w.children, el, fnNames, clsNames, asyncFns, locs, h);
                h.append(parent).append(".appendChild(").append(el).append(");}\n");
            }
        }
    }

    private static String emitWebExpr(PxAst.Expr e, Set<String> fnNames, Set<String> clsNames, Set<String> asyncFns, Set<String> locs, boolean inClass) {
        if (e == null) return "null";
        if (e instanceof PxAst.LiteralExpr) {
            Object v = ((PxAst.LiteralExpr) e).value;
            if (v == null) return "null";
            return (v instanceof String) ? jsStr((String) v) : String.valueOf(v);
        }
        if (e instanceof PxAst.ThisExpr) return "this";
        if (e instanceof PxAst.SuperExpr) return "super";
        if (e instanceof PxAst.IdentExpr) {
            String n = ((PxAst.IdentExpr) e).name;
            if (locs.contains(n) || "net".equals(n) || "http".equals(n) || "jaal".equals(n)
            || "hw".equals(n) || "yantra".equals(n) || "db".equals(n) || "khata".equals(n)
            || "file".equals(n) || "fs".equals(n) || "faile".equals(n) || "dialog".equals(n) || "sandesh".equals(n)
            || "canvas".equals(n) || "chitra".equals(n) || "timer".equals(n) || "samay".equals(n)
            || "nav".equals(n) || "disha".equals(n) || "sys".equals(n) || "tantra".equals(n) || "gupt".equals(n)
            || "regex".equals(n) || "dt".equals(n) || "json".equals(n) || "data".equals(n) || "stats".equals(n) || "aankda".equals(n)
            || "media".equals(n) || "awaz".equals(n) || "xml".equals(n)
            || "ml".equals(n) || "vec".equals(n) || "game".equals(n) || "khel".equals(n)
            || "ws".equals(n) || "websocket".equals(n)) return n;
            WebModCtx wctx = TL_WCTX.get();
            String gName = wctx != null ? wctx.resolveGlobal(n) : null;
            if (gName != null) return "S[" + jsStr(gName) + "]";
            String qFn = wctx != null ? wctx.resolveFn(n, fnNames) : (fnNames.contains(n) ? n : null);
            if (qFn != null) return "pxFn_" + PxProjectCompiler.safeJavaId(qFn);
            return "S[" + jsStr(n) + "]";
        }
        if (e instanceof PxAst.TernaryExpr) {
            PxAst.TernaryExpr t = (PxAst.TernaryExpr) e;
            return "(pxBool(" + emitWebExpr(t.condition, fnNames, clsNames, asyncFns, locs, inClass) + ")?("
                    + emitWebExpr(t.thenExpr, fnNames, clsNames, asyncFns, locs, inClass) + "):(" + emitWebExpr(t.elseExpr, fnNames, clsNames, asyncFns, locs, inClass) + "))";
        }
        if (e instanceof PxAst.LambdaExpr) {
            PxAst.LambdaExpr lm = (PxAst.LambdaExpr) e;
            Set<String> nl = new HashSet<String>(locs);
            StringBuilder lb = new StringBuilder("((");
            for (int i = 0; i < lm.params.size(); i++) {
                if (i > 0) lb.append(',');
                String pn = lm.params.get(i).name;
                nl.add(pn);
                lb.append(pn);
            }
            lb.append(")=>");
            if (lm.exprBody != null) {
                lb.append('(').append(emitWebExpr(lm.exprBody, fnNames, clsNames, asyncFns, nl, inClass)).append("))");
            } else {
                lb.append("{\n");
                emitWebStmts(lm.blockBody, fnNames, clsNames, asyncFns, nl, inClass, lb);
                lb.append("})");
            }
            return lb.toString();
        }
        if (e instanceof PxAst.UnaryExpr) {
            PxAst.UnaryExpr u = (PxAst.UnaryExpr) e;
            return u.op == PxToken.Type.NOT ? ("(!pxBool(" + emitWebExpr(u.right, fnNames, clsNames, asyncFns, locs, inClass) + "))")
            : ("(-Number(" + emitWebExpr(u.right, fnNames, clsNames, asyncFns, locs, inClass) + "))");
        }
        if (e instanceof PxAst.BinaryExpr) {
            PxAst.BinaryExpr b = (PxAst.BinaryExpr) e;
            String l = emitWebExpr(b.left, fnNames, clsNames, asyncFns, locs, inClass), r = emitWebExpr(b.right, fnNames, clsNames, asyncFns, locs, inClass);
            if (b.op == PxToken.Type.PLUS) return "pxAdd(" + l + "," + r + ")";
            if (b.op == PxToken.Type.STAR) return "pxMul(" + l + "," + r + ")";
            if (b.op == PxToken.Type.AND) return "(pxBool(" + l + ")&&pxBool(" + r + "))";
            if (b.op == PxToken.Type.OR) return "(pxBool(" + l + ")||pxBool(" + r + "))";
            if (b.op == PxToken.Type.NULL_COALESCE) return "((" + l + ")??(" + r + "))";
            if (b.op == PxToken.Type.KW_IN) return "pxIn(" + l + "," + r + ")";
            return "(" + l + PxCppCodeGen.cppOp(b.op) + r + ")";
        }
        if (e instanceof PxAst.RangeExpr) {
            PxAst.RangeExpr r = (PxAst.RangeExpr) e;
            return "pxRange(" + emitWebExpr(r.start, fnNames, clsNames, asyncFns, locs, inClass) + "," + emitWebExpr(r.end, fnNames, clsNames, asyncFns, locs, inClass) + ")";
        }
        if (e instanceof PxAst.ListExpr) {
            StringBuilder lb = new StringBuilder("[");
            List<PxAst.Expr> els = ((PxAst.ListExpr) e).elements;
            for (int i = 0; i < els.size(); i++) { if (i > 0) lb.append(','); lb.append(emitWebExpr(els.get(i), fnNames, clsNames, asyncFns, locs, inClass)); }
            return lb.append(']').toString();
        }
        if (e instanceof PxAst.MapExpr) {
            StringBuilder mb = new StringBuilder("{");
            List<PxAst.MapEntry> ens = ((PxAst.MapExpr) e).entries;
            for (int i = 0; i < ens.size(); i++) {
                if (i > 0) mb.append(',');
                mb.append('[').append(emitWebExpr(ens.get(i).key, fnNames, clsNames, asyncFns, locs, inClass)).append("]:").append(emitWebExpr(ens.get(i).value, fnNames, clsNames, asyncFns, locs, inClass));
            }
            return mb.append('}').toString();
        }
        if (e instanceof PxAst.MemberExpr) {
            PxAst.MemberExpr m = (PxAst.MemberExpr) e;
            if (m.object instanceof PxAst.ThisExpr) return "this." + m.property;
            if (m.object instanceof PxAst.IdentExpr) {
                WebModCtx wctx = TL_WCTX.get();
                PxAnalyzer.ModuleUnit dep = wctx != null ? wctx.importedMod(((PxAst.IdentExpr) m.object).name) : null;
                if (dep != null) {
                    String dp = wctx.pfx(dep);
                    if (fnNames.contains(dp + m.property)) return "pxFn_" + PxProjectCompiler.safeJavaId(dp + m.property);
                    return "S[" + jsStr(dp + m.property) + "]";
                }
            }
            return "pxProp(" + emitWebExpr(m.object, fnNames, clsNames, asyncFns, locs, inClass) + "," + jsStr(m.property) + ")";
        }
        if (e instanceof PxAst.IndexExpr) {
            PxAst.IndexExpr ix = (PxAst.IndexExpr) e;
            if (ix.index instanceof PxAst.RangeExpr) {
                PxAst.RangeExpr re = (PxAst.RangeExpr) ix.index;
                return "pxSlice(" + emitWebExpr(ix.object, fnNames, clsNames, asyncFns, locs, inClass) + ","
                        + emitWebExpr(re.start, fnNames, clsNames, asyncFns, locs, inClass) + ","
                        + emitWebExpr(re.end, fnNames, clsNames, asyncFns, locs, inClass) + ")";
            }
            return "(" + emitWebExpr(ix.object, fnNames, clsNames, asyncFns, locs, inClass) + ")[" + emitWebExpr(ix.index, fnNames, clsNames, asyncFns, locs, inClass) + "]";
        }
        if (e instanceof PxAst.CallExpr) {
            PxAst.CallExpr c = (PxAst.CallExpr) e;
            StringBuilder ab = new StringBuilder();
            for (int i = 0; i < c.args.size(); i++) { if (i > 0) ab.append(','); ab.append(emitWebExpr(c.args.get(i).value, fnNames, clsNames, asyncFns, locs, inClass)); }
            if (c.callee instanceof PxAst.MemberExpr) {
                PxAst.MemberExpr m = (PxAst.MemberExpr) c.callee;
                if (m.object instanceof PxAst.SuperExpr) {
                    return (asyncFns.contains(m.property) ? "(await super." : "super.") + PxProjectCompiler.safeJavaId(m.property) + "(" + ab + ")" + (asyncFns.contains(m.property) ? ")" : "");
                }
                if (m.object instanceof PxAst.IdentExpr) {
                    String on = ((PxAst.IdentExpr) m.object).name;
                    WebModCtx wctx = TL_WCTX.get();
                    PxAnalyzer.ModuleUnit dep = wctx != null ? wctx.importedMod(on) : null;
                    if (dep != null) {
                        String dp = wctx.pfx(dep);
                        if (clsNames.contains(dp + m.property)) return "(new " + PxProjectCompiler.safeJavaId(dp + m.property) + "(" + ab + "))";
                        String qFn = dp + m.property;
                        if (fnNames.contains(qFn)) {
                            return (asyncFns.contains(qFn) ? "(await pxFn_" : "pxFn_") + PxProjectCompiler.safeJavaId(qFn) + "(" + ab + ")" + (asyncFns.contains(qFn) ? ")" : "");
                        }
                    }
                    if ("net".equals(on) || "http".equals(on) || "jaal".equals(on)
                            || "dialog".equals(on) || "sandesh".equals(on)) {
                        boolean isAsync = !"close".equals(m.property) && !"loading".equals(m.property)
                                && !"status".equals(m.property) && !"error".equals(m.property) && !"online".equals(m.property) && !"encode".equals(m.property);
                        return (isAsync ? "(await " : "") + on + "." + m.property + "(" + ab + ")" + (isAsync ? ")" : "");
                    }
                    if (("hw".equals(on) || "yantra".equals(on)) && ("pickFile".equals(m.property) || "pickImage".equals(m.property))) {
                        return "(await " + on + "." + m.property + "(" + ab + "))";
                    }
                    if (("file".equals(on) || "fs".equals(on)) && "asset".equals(m.property)) {
                        return "(await " + on + ".asset(" + ab + "))";
                    }
                    if ("hw".equals(on) || "yantra".equals(on) || "db".equals(on) || "khata".equals(on)
                    || "file".equals(on) || "fs".equals(on) || "faile".equals(on)
                    || "canvas".equals(on) || "chitra".equals(on) || "timer".equals(on) || "samay".equals(on)
                    || "nav".equals(on) || "disha".equals(on) || "sys".equals(on) || "tantra".equals(on) || "gupt".equals(on)
                    || "regex".equals(on) || "dt".equals(on) || "json".equals(on) || "data".equals(on) || "stats".equals(on) || "aankda".equals(on)
                    || "media".equals(on) || "awaz".equals(on) || "xml".equals(on)
                    || "ml".equals(on) || "vec".equals(on) || "game".equals(on) || "khel".equals(on)
                    || "ws".equals(on) || "websocket".equals(on)) {
                        return on + "." + m.property + "(" + ab + ")";
                    }
                }
                if (asyncFns.contains(m.property)) {
                    return "(await " + emitWebExpr(m.object, fnNames, clsNames, asyncFns, locs, inClass) + "." + PxProjectCompiler.safeJavaId(m.property) + "(" + ab + "))";
                }
                return "pxCall(" + emitWebExpr(m.object, fnNames, clsNames, asyncFns, locs, inClass) + "," + jsStr(m.property) + ",[" + ab + "])";
            }
            if (c.callee instanceof PxAst.IdentExpr) {
                String fn = ((PxAst.IdentExpr) c.callee).name;
                WebModCtx wctx = TL_WCTX.get();
                String qCls = wctx != null ? wctx.resolveCls(fn, clsNames) : (clsNames.contains(fn) ? fn : null);
                if (qCls != null) return "(new " + PxProjectCompiler.safeJavaId(qCls) + "(" + ab + "))";
                String qFn = wctx != null ? wctx.resolveFn(fn, fnNames) : (fnNames.contains(fn) ? fn : null);
                if (qFn != null && !locs.contains(fn)) {
                    return (asyncFns.contains(qFn) ? "(await pxFn_" : "pxFn_") + PxProjectCompiler.safeJavaId(qFn) + "(" + ab + ")" + (asyncFns.contains(qFn) ? ")" : "");
                }
                boolean isAsyncBuiltin = "sleep".equals(fn) || "ruko".equals(fn) || "await".equals(fn) || "intezaar".equals(fn)
                        || "parallel".equals(fn) || "ek_saath".equals(fn);
                if ("input".equals(fn) || "pucho".equals(fn)) return "(await dialog.prompt(" + ab + "))";
                return (isAsyncBuiltin ? "(await pxBuiltin(" : "pxBuiltin(") + jsStr(fn) + ",[" + ab + "])" + (isAsyncBuiltin ? ")" : "");
            }
        }
        return "null";
    }

    private static String jsStr(String s) {
        return "\"" + PxProjectCompiler.escJava(s).replace("<", "\\u003c") + "\"";
    }

    static String buildFlutterMainDart(PxAnalyzer.Result analysis, String title) {
        WebModCtx wctx = new WebModCtx(analysis);
        TL_WCTX.set(wctx);
        try {
            Set<String> fnNames = new HashSet<String>();
            if (analysis != null && analysis.topoOrder != null) {
                for (PxAnalyzer.ModuleUnit mu : analysis.topoOrder) {
                    if (mu == null || mu.program == null) continue;
                    String pfx = wctx.pfx(mu);
                    for (PxAst.FunctionDecl f : mu.program.functions) fnNames.add(pfx + f.name);
                }
            }
            if (analysis != null && analysis.allScreens != null) {
                for (PxAst.ScreenDecl sc : analysis.allScreens.values()) {
                    for (PxAst.FunctionDecl f : sc.methods) fnNames.add(f.name);
                }
            }

            StringBuilder d = new StringBuilder(4096);
            d.append("import 'package:flutter/material.dart';\n")
            .append("void main() => runApp(const MaterialApp(debugShowCheckedModeBanner: false, home: PxApp()));\n")
            .append("class PxApp extends StatefulWidget {\n  const PxApp({super.key});\n  @override State<PxApp> createState() => _PxAppState();\n}\n")
            .append("class _PxAppState extends State<PxApp> {\n")
            .append("  final Map<String, dynamic> state = {};\n")
            .append("  final Map<String, TextEditingController> ctrls = {};\n")
            .append("  bool pxBool(dynamic v) { if (v == null) return false; if (v is bool) return v; if (v is num) return v != 0; if (v is String) return v.isNotEmpty && v != 'false' && v != '0'; if (v is Iterable) return v.isNotEmpty; if (v is Map) return v.isNotEmpty; return true; }\n")
            .append("  dynamic pxAdd(dynamic a, dynamic b) { if (a is String || b is String) return '${a ?? ''}${b ?? ''}'; if (a is List && b is List) return [...a, ...b]; return (a is num ? a : 0) + (b is num ? b : 0); }\n")
            .append("  int pxLen(dynamic v) { if (v is String) return v.length; if (v is Iterable) return v.length; if (v is Map) return v.length; return '${v ?? ''}'.length; }\n")
            .append("  String pxSubstr(dynamic s, dynamic st0, [dynamic en0]) { final t = '${s ?? ''}'; final st = ((st0 is num ? st0.toInt() : 0)).clamp(0, t.length); final en = en0 == null ? t.length : ((en0 is num ? en0.toInt() : t.length)).clamp(st, t.length); return t.substring(st, en); }\n")
            .append("  void pxToast(dynamic msg) { if (!mounted) return; ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text('${msg ?? ''}'), duration: const Duration(seconds: 2))); }\n");

            if (analysis != null && analysis.topoOrder != null) {
                for (PxAnalyzer.ModuleUnit mu : analysis.topoOrder) {
                    if (mu == null || mu.program == null) continue;
                    wctx.cur = mu;
                    String pfx = wctx.pfx(mu);
                    for (PxAst.FunctionDecl f : mu.program.functions) emitDartFn(pfx + f.name, f, fnNames, d);
                }
            }
            wctx.cur = wctx.entry;
            if (analysis != null && analysis.allScreens != null) {
                for (PxAst.ScreenDecl sc : analysis.allScreens.values()) {
                    for (PxAst.FunctionDecl f : sc.methods) emitDartFn(f.name, f, fnNames, d);
                }
            }

            d.append("  @override void initState() {\n    super.initState();\n");
            Set<String> emptyLocs = Collections.emptySet();
            if (analysis != null && analysis.topoOrder != null) {
                for (PxAnalyzer.ModuleUnit mu : analysis.topoOrder) {
                    if (mu == null || mu.program == null) continue;
                    wctx.cur = mu;
                    emitDartStmts(mu.program.topLevelStmts, fnNames, emptyLocs, "    ", d);
                }
            }
            wctx.cur = wctx.entry;
            if (analysis != null && analysis.allScreens != null) {
                for (PxAst.ScreenDecl sc : analysis.allScreens.values()) {
                    for (PxAst.AssignStmt st : sc.states) {
                        if (st.target instanceof PxAst.IdentExpr) {
                            String vn = ((PxAst.IdentExpr) st.target).name;
                            d.append("    state['").append(PxProjectCompiler.escJava(vn)).append("'] = ")
                            .append(dartExpr(st.value, fnNames, emptyLocs)).append(";\n");
                        }
                    }
                }
            }
            d.append("  }\n  @override void dispose() {\n    for (final c in ctrls.values()) c.dispose();\n    super.dispose();\n  }\n")
            .append("  TextEditingController ctrlFor(String key) {\n    final c = ctrls.putIfAbsent(key, () => TextEditingController(text: '${state[key] ?? \"\"}'));\n")
            .append("    final cur = '${state[key] ?? \"\"}'; if (c.text != cur) c.text = cur; return c;\n  }\n")
            .append("  @override Widget build(BuildContext context) {\n")
            .append("    return Scaffold(\n")
            .append("      backgroundColor: const Color(0xFF0D1117),\n")
            .append("      appBar: AppBar(backgroundColor: const Color(0xFF161B22), foregroundColor: Colors.white, title: const Text('")
            .append(PxProjectCompiler.escJava(title)).append("')),\n")
            .append("      body: ListView(padding: const EdgeInsets.all(16), children: [\n");
            if (analysis != null && analysis.allScreens != null && !analysis.allScreens.isEmpty()) {
                appendFlutterItems(analysis.allScreens.values().iterator().next().items, fnNames, emptyLocs, d);
            }
            return d.append("      ]),\n    );\n  }\n}\n").toString();
        } finally {
            TL_WCTX.remove();
        }
    }

    private static void emitDartFn(String qFnName, PxAst.FunctionDecl f, Set<String> fnNames, StringBuilder d) {
        Set<String> locs = new HashSet<String>();
        d.append("  dynamic pxFn_").append(PxProjectCompiler.safeJavaId(qFnName)).append("(");
        for (int i = 0; i < f.params.size(); i++) {
            if (i > 0) d.append(", ");
            String pn = PxProjectCompiler.safeJavaId(f.params.get(i).name);
            locs.add(f.params.get(i).name);
            d.append("dynamic ").append(pn);
        }
        d.append(") {\n");
        emitDartStmts(f.body, fnNames, locs, "    ", d);
        d.append("    return null;\n  }\n");
    }

    private static void emitDartStmts(List<PxAst.Stmt> stmts, Set<String> fnNames, Set<String> locs, String ind, StringBuilder d) {
        if (stmts == null) return;
        for (PxAst.Stmt s : stmts) {
            if (s instanceof PxAst.AssignStmt) {
                PxAst.AssignStmt a = (PxAst.AssignStmt) s;
                if (a.isLocal && a.target instanceof PxAst.IdentExpr && locs instanceof HashSet) {
                    String vn = ((PxAst.IdentExpr) a.target).name;
                    String rhs = dartExpr(a.value, fnNames, locs);
                    if (locs.add(vn)) d.append(ind).append("dynamic ").append(PxProjectCompiler.safeJavaId(vn)).append(" = ").append(rhs).append(";\n");
                    else d.append(ind).append(PxProjectCompiler.safeJavaId(vn)).append(" = ").append(rhs).append(";\n");
                } else {
                    d.append(ind).append(dartExpr(a.target, fnNames, locs)).append(" = ").append(dartExpr(a.value, fnNames, locs)).append(";\n");
                }
            } else if (s instanceof PxAst.IfStmt) {
                PxAst.IfStmt ifs = (PxAst.IfStmt) s;
                for (int i = 0; i < ifs.branches.size(); i++) {
                    PxAst.IfBranch b = ifs.branches.get(i);
                    d.append(ind).append(i == 0 ? "if (pxBool(" : "else if (pxBool(").append(dartExpr(b.condition, fnNames, locs)).append(")) {\n");
                    emitDartStmts(b.body, fnNames, new HashSet<String>(locs), ind + "  ", d);
                    d.append(ind).append("}\n");
                }
                if (ifs.elseBranch != null) {
                    d.append(ind).append("else {\n");
                    emitDartStmts(ifs.elseBranch, fnNames, new HashSet<String>(locs), ind + "  ", d);
                    d.append(ind).append("}\n");
                }
            } else if (s instanceof PxAst.ForStmt) {
                PxAst.ForStmt f = (PxAst.ForStmt) s;
                Set<String> nl = new HashSet<String>(locs); nl.add(f.varName);
                d.append(ind).append("for (final ").append(PxProjectCompiler.safeJavaId(f.varName))
                .append(" in (").append(dartExpr(f.iterable, fnNames, locs)).append(" as Iterable? ?? const [])) {\n");
                emitDartStmts(f.body, fnNames, nl, ind + "  ", d);
                d.append(ind).append("}\n");
            } else if (s instanceof PxAst.WhileStmt) {
                PxAst.WhileStmt w = (PxAst.WhileStmt) s;
                d.append(ind).append("while (pxBool(").append(dartExpr(w.condition, fnNames, locs)).append(")) {\n");
                emitDartStmts(w.body, fnNames, new HashSet<String>(locs), ind + "  ", d);
                d.append(ind).append("}\n");
            } else if (s instanceof PxAst.ReturnStmt) {
                PxAst.ReturnStmt r = (PxAst.ReturnStmt) s;
                d.append(ind).append("return ").append(r.value != null ? dartExpr(r.value, fnNames, locs) : "null").append(";\n");
            } else if (s instanceof PxAst.BreakStmt) {
                d.append(ind).append("break;\n");
            } else if (s instanceof PxAst.ContinueStmt) {
                d.append(ind).append("continue;\n");
            } else if (s instanceof PxAst.ExprStmt) {
                PxAst.Expr ex = ((PxAst.ExprStmt) s).expr;
                if (ex instanceof PxAst.IdentExpr && fnNames.contains(((PxAst.IdentExpr) ex).name)) {
                    d.append(ind).append("pxFn_").append(PxProjectCompiler.safeJavaId(((PxAst.IdentExpr) ex).name)).append("();\n");
                } else {
                    d.append(ind).append(dartExpr(ex, fnNames, locs)).append(";\n");
                }
            }
        }
    }

    private static String dartExpr(PxAst.Expr e, Set<String> fnNames, Set<String> locs) {
        if (e == null) return "null";
        if (e instanceof PxAst.LiteralExpr) {
            Object v = ((PxAst.LiteralExpr) e).value;
            if (v == null) return "null";
            if (v instanceof Boolean) return ((Boolean) v).booleanValue() ? "true" : "false";
            if (v instanceof Number) return String.valueOf(v);
            return "'" + PxProjectCompiler.escJava(String.valueOf(v)).replace("'", "\\'").replace("$", "\\$") + "'";
        }
        if (e instanceof PxAst.IdentExpr) {
            String n = ((PxAst.IdentExpr) e).name;
            if (locs.contains(n)) return PxProjectCompiler.safeJavaId(n);
            WebModCtx wctx = TL_WCTX.get();
            String gName = wctx != null ? wctx.resolveGlobal(n) : null;
            return "state['" + PxProjectCompiler.escJava(gName != null ? gName : n) + "']";
        }
        if (e instanceof PxAst.ListExpr) {
            StringBuilder sb = new StringBuilder("<dynamic>[");
            List<PxAst.Expr> els = ((PxAst.ListExpr) e).elements;
            for (int i = 0; i < els.size(); i++) { if (i > 0) sb.append(", "); sb.append(dartExpr(els.get(i), fnNames, locs)); }
            return sb.append("]").toString();
        }
        if (e instanceof PxAst.MapExpr) {
            StringBuilder sb = new StringBuilder("<String, dynamic>{");
            List<PxAst.MapEntry> ens = ((PxAst.MapExpr) e).entries;
            for (int i = 0; i < ens.size(); i++) {
                if (i > 0) sb.append(", ");
                sb.append("'${").append(dartExpr(ens.get(i).key, fnNames, locs)).append("}': ").append(dartExpr(ens.get(i).value, fnNames, locs));
            }
            return sb.append("}").toString();
        }
        if (e instanceof PxAst.RangeExpr) {
            PxAst.RangeExpr r = (PxAst.RangeExpr) e;
            return "List.generate(((" + dartExpr(r.end, fnNames, locs) + ") - (" + dartExpr(r.start, fnNames, locs) + ") + 1).clamp(0, 50000), (i) => (" + dartExpr(r.start, fnNames, locs) + ") + i)";
        }
        if (e instanceof PxAst.UnaryExpr) {
            PxAst.UnaryExpr u = (PxAst.UnaryExpr) e;
            return u.op == PxToken.Type.NOT ? ("(!pxBool(" + dartExpr(u.right, fnNames, locs) + "))") : ("(-(" + dartExpr(u.right, fnNames, locs) + "))");
        }
        if (e instanceof PxAst.BinaryExpr) {
            PxAst.BinaryExpr b = (PxAst.BinaryExpr) e;
            String l = dartExpr(b.left, fnNames, locs), r = dartExpr(b.right, fnNames, locs);
            if (b.op == PxToken.Type.PLUS) return "pxAdd(" + l + ", " + r + ")";
            if (b.op == PxToken.Type.AND) return "(pxBool(" + l + ") && pxBool(" + r + "))";
            if (b.op == PxToken.Type.OR) return "(pxBool(" + l + ") || pxBool(" + r + "))";
            if (b.op == PxToken.Type.NULL_COALESCE) return "((" + l + ") ?? (" + r + "))";
            return "(" + l + " " + PxCppCodeGen.cppOp(b.op) + " " + r + ")";
        }
        if (e instanceof PxAst.IndexExpr) {
            PxAst.IndexExpr ix = (PxAst.IndexExpr) e;
            return "(" + dartExpr(ix.object, fnNames, locs) + ")[" + dartExpr(ix.index, fnNames, locs) + "]";
        }
        if (e instanceof PxAst.MemberExpr) {
            PxAst.MemberExpr m = (PxAst.MemberExpr) e;
            if (m.object instanceof PxAst.IdentExpr) {
                WebModCtx wctx = TL_WCTX.get();
                PxAnalyzer.ModuleUnit dep = wctx != null ? wctx.importedMod(((PxAst.IdentExpr) m.object).name) : null;
                if (dep != null) return "state['" + PxProjectCompiler.escJava(wctx.pfx(dep) + m.property) + "']";
            }
            if ("len".equals(m.property) || "size".equals(m.property) || "lambai".equals(m.property)) {
                return "pxLen(" + dartExpr(m.object, fnNames, locs) + ")";
            }
            return "(" + dartExpr(m.object, fnNames, locs) + ")['" + PxProjectCompiler.escJava(m.property) + "']";
        }
        if (e instanceof PxAst.CallExpr) {
            PxAst.CallExpr c = (PxAst.CallExpr) e;
            StringBuilder ab = new StringBuilder();
            for (int i = 0; i < c.args.size(); i++) { if (i > 0) ab.append(", "); ab.append(dartExpr(c.args.get(i).value, fnNames, locs)); }
            if (c.callee instanceof PxAst.MemberExpr) {
                PxAst.MemberExpr m = (PxAst.MemberExpr) c.callee;
                String p = m.property;
                if (m.object instanceof PxAst.IdentExpr) {
                    WebModCtx wctx = TL_WCTX.get();
                    PxAnalyzer.ModuleUnit dep = wctx != null ? wctx.importedMod(((PxAst.IdentExpr) m.object).name) : null;
                    if (dep != null && fnNames.contains(wctx.pfx(dep) + p)) {
                        return "pxFn_" + PxProjectCompiler.safeJavaId(wctx.pfx(dep) + p) + "(" + ab + ")";
                    }
                }
                if ("add".equals(p) || "push".equals(p) || "jodo".equals(p)) return "(" + dartExpr(m.object, fnNames, locs) + " as List).add(" + ab + ")";
                if ("clear".equals(p) || "saaf".equals(p)) return "(" + dartExpr(m.object, fnNames, locs) + ").clear()";
                if ("remove".equals(p) || "hatao".equals(p)) return "(" + dartExpr(m.object, fnNames, locs) + ").remove(" + ab + ")";
                return "null";
            }
            if (c.callee instanceof PxAst.IdentExpr) {
                String fn = ((PxAst.IdentExpr) c.callee).name;
                if ("print".equals(fn) || "show".equals(fn) || "dikhao".equals(fn) || "likho".equals(fn) || "bolo".equals(fn)) {
                    return "pxToast(" + (ab.length() == 0 ? "''" : ab.toString()) + ")";
                }
                if ("len".equals(fn) || "lambai".equals(fn) || "ginti".equals(fn)) return "pxLen(" + ab + ")";
                if ("toText".equals(fn) || "shabd".equals(fn)) return "'${" + (ab.length() == 0 ? "''" : ab.toString()) + " ?? ''}'";
                if ("toNum".equals(fn) || "ank".equals(fn)) return "(num.tryParse('${" + (ab.length() == 0 ? "0" : ab.toString()) + "}')?.toInt() ?? 0)";
                if ("trim".equals(fn) || "saaf".equals(fn)) return "'${" + ab + " ?? ''}'.trim()";
                if ("upper".equals(fn) || "bada".equals(fn)) return "'${" + ab + " ?? ''}'.toUpperCase()";
                if ("lower".equals(fn) || "chhota".equals(fn)) return "'${" + ab + " ?? ''}'.toLowerCase()";
                if ("startsWith".equals(fn) && c.args.size() >= 2) return "'${" + dartExpr(c.args.get(0).value, fnNames, locs) + " ?? ''}'.startsWith('${" + dartExpr(c.args.get(1).value, fnNames, locs) + " ?? ''}')";
                if ("endsWith".equals(fn) && c.args.size() >= 2) return "'${" + dartExpr(c.args.get(0).value, fnNames, locs) + " ?? ''}'.endsWith('${" + dartExpr(c.args.get(1).value, fnNames, locs) + " ?? ''}')";
                if ("indexOf".equals(fn) && c.args.size() >= 2) return "'${" + dartExpr(c.args.get(0).value, fnNames, locs) + " ?? ''}'.indexOf('${" + dartExpr(c.args.get(1).value, fnNames, locs) + " ?? ''}')";
                if ("substr".equals(fn) && c.args.size() >= 2) return "pxSubstr(" + ab + ")";
                if ("replace".equals(fn) && c.args.size() >= 3) return "'${" + dartExpr(c.args.get(0).value, fnNames, locs) + " ?? ''}'.replaceAll('${" + dartExpr(c.args.get(1).value, fnNames, locs) + " ?? ''}', '${" + dartExpr(c.args.get(2).value, fnNames, locs) + " ?? ''}')";
                if ("split".equals(fn) && c.args.size() >= 1) return "'${" + dartExpr(c.args.get(0).value, fnNames, locs) + " ?? ''}'.split('${" + (c.args.size() >= 2 ? dartExpr(c.args.get(1).value, fnNames, locs) : "' '") + " ?? ' '}')";
                WebModCtx wctx = TL_WCTX.get();
                String qFn = wctx != null ? wctx.resolveFn(fn, fnNames) : (fnNames.contains(fn) ? fn : null);
                if (qFn != null) return "pxFn_" + PxProjectCompiler.safeJavaId(qFn) + "(" + ab + ")";
            }
        }
        return "null";
    }

    private static void appendFlutterItems(List<PxAst.UiItem> items, Set<String> fnNames, Set<String> locs, StringBuilder d) {
        if (items == null) return;
        for (PxAst.UiItem it : items) {
            if (it instanceof PxAst.UiIf) {
                PxAst.UiIf uif = (PxAst.UiIf) it;
                for (PxAst.UiBranch b : uif.branches) {
                    d.append("        if (pxBool(").append(dartExpr(b.condition, fnNames, locs)).append(")) ...[\n");
                    appendFlutterItems(b.body, fnNames, locs, d);
                    d.append("        ],\n");
                }
                if (uif.elseBranch != null) appendFlutterItems(uif.elseBranch, fnNames, locs, d);
                continue;
            }
            if (it instanceof PxAst.UiFor) {
                PxAst.UiFor uf = (PxAst.UiFor) it;
                Set<String> nl = new HashSet<String>(locs); nl.add(uf.varName);
                d.append("        for (final ").append(PxProjectCompiler.safeJavaId(uf.varName))
                .append(" in (").append(dartExpr(uf.iterable, fnNames, locs)).append(" as Iterable? ?? const [])) ...[\n");
                appendFlutterItems(uf.body, fnNames, nl, d);
                d.append("        ],\n");
                continue;
            }
            if (!(it instanceof PxAst.UiWidget)) continue;
            PxAst.UiWidget w = (PxAst.UiWidget) it;
            String wt = w.widgetType;
            if ("button".equals(wt) || "btn".equals(wt)) {
                String lbl = !w.positionalArgs.isEmpty() ? ("'${" + dartExpr(w.positionalArgs.get(0), fnNames, locs) + " ?? ''}'") : "'Button'";
                d.append("        Padding(padding: const EdgeInsets.only(bottom: 10), child: ElevatedButton(\n")
                .append("          onPressed: () => setState(() {\n");
                if (w.events != null) {
                    for (List<PxAst.Stmt> body : w.events.values()) emitDartStmts(body, fnNames, new HashSet<String>(locs), "            ", d);
                }
                d.append("          }),\n          child: Text(").append(lbl).append("),\n        )),\n");
            } else if ("input".equals(wt)) {
                String bv = (!w.positionalArgs.isEmpty() && w.positionalArgs.get(0) instanceof PxAst.IdentExpr)
                ? ((PxAst.IdentExpr) w.positionalArgs.get(0)).name : "_input";
                String hint = (w.props != null && w.props.get("hint") instanceof PxAst.LiteralExpr)
                ? PxProjectCompiler.escJava(String.valueOf(((PxAst.LiteralExpr) w.props.get("hint")).value)).replace("'", "\\'") : "";
                d.append("        Padding(padding: const EdgeInsets.only(bottom: 10), child: TextField(\n")
                .append("          controller: ctrlFor('").append(PxProjectCompiler.escJava(bv)).append("'),\n")
                .append("          style: const TextStyle(color: Colors.white),\n")
                .append("          onChanged: (v) => setState(() => state['").append(PxProjectCompiler.escJava(bv)).append("'] = v),\n")
                .append("          decoration: InputDecoration(hintText: '").append(hint).append("', border: const OutlineInputBorder()),\n")
                .append("        )),\n");
            } else if ("text".equals(wt)) {
                String txt = !w.positionalArgs.isEmpty() ? ("'${" + dartExpr(w.positionalArgs.get(0), fnNames, locs) + " ?? ''}'") : "''";
                d.append("        Padding(padding: const EdgeInsets.symmetric(vertical: 6), child: Text(").append(txt)
                .append(", style: const TextStyle(color: Colors.white, fontSize: 15))),\n");
            } else if ("row".equals(wt)) {
                d.append("        Row(children: [\n");
                appendFlutterItems(w.children, fnNames, locs, d);
                d.append("        ]),\n");
            } else if ("card".equals(wt) || "box".equals(wt) || "hero".equals(wt)) {
                d.append("        Card(color: const Color(0xFF161B22), margin: const EdgeInsets.only(bottom: 10), child: Padding(padding: const EdgeInsets.all(14), child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [\n");
                appendFlutterItems(w.children, fnNames, locs, d);
                d.append("        ]))),\n");
            } else if (!w.children.isEmpty()) {
                appendFlutterItems(w.children, fnNames, locs, d);
            }
        }
    }

    static String escHtml(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    static String createAppTemplate(String appName, String pkgName) {
        String name = (appName == null || appName.trim().isEmpty()) ? "MyPrimXApp" : appName.trim();
        String pkg = (pkgName == null || pkgName.trim().isEmpty()) ? "com.primx.myapp" : pkgName.trim();
        return "# PrimX Universal .px — Clean Zero-Bracket Syntax\n"
        + "app \"" + name + "\"\n"
        + "  package: " + pkg + "\n"
        + "  theme: dark\n\n"
        + "allow net vibrate notify\n\n"
        + "items = []\n"
        + "note = \"\"\n"
        + "status = \"Ready\"\n\n"
        + "fn addNote\n"
        + "  if note == \"\": return\n"
        + "  items.add note\n"
        + "  note = \"\"\n"
        + "  status = \"Total: {items.len}\"\n"
        + "  hw.vibrate 30\n\n"
        + "screen Main\n"
        + "  topbar\n"
        + "    text \"" + name + "\" bold=true\n"
        + "    text status color=#79C0FF\n"
        + "  scroll\n"
        + "    for item in items\n"
        + "      card\n"
        + "        text item\n"
        + "  bottombar\n"
        + "    input note hint=\"Kuch likho...\"\n"
        + "    button \"Add\" on tap: addNote\n";
    }

    static String createConsoleTemplate(String scriptName) {
        String name = (scriptName == null || scriptName.trim().isEmpty()) ? "PrimX Script" : scriptName.trim();
        return "# " + name + " — Clean Zero-Bracket Script\n"
        + "console \"" + name + "\"\n"
        + "  theme: dark\n\n"
        + "total = 0\n"
        + "for i in 1..10\n"
        + "  total += i\n"
        + "print \"Sum 1..10: {total}\"\n";
    }
}