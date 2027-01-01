package com.primx.px.codegen;

import com.primx.px.*;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

final class PxWebUiEmitter {

    private PxWebUiEmitter() {}

    public static void emitWebUi(List<PxAst.UiItem> items, String parent, Set<String> fnNames, Set<String> clsNames, Set<String> asyncFns, Set<String> locs, StringBuilder h) {
        if (items == null) return;
        for (PxAst.UiItem it : items) {
            if (it instanceof PxAst.UiIf) {
                PxAst.UiIf uif = (PxAst.UiIf) it;
                for (int i = 0; i < uif.branches.size(); i++) {
                    PxAst.UiBranch b = uif.branches.get(i);
                    h.append(i == 0 ? "if(pxBool(" : "else if(pxBool(").append(PxWebExprEmitter.emitWebExpr(b.condition, fnNames, clsNames, asyncFns, locs, false)).append(")){\n");
                    emitWebUi(b.body, parent, fnNames, clsNames, asyncFns, locs, h);
                    h.append("}\n");
                }
                if (uif.elseBranch != null) { h.append("else{\n"); emitWebUi(uif.elseBranch, parent, fnNames, clsNames, asyncFns, locs, h); h.append("}\n"); }
            } else if (it instanceof PxAst.UiFor) {
                PxAst.UiFor uf = (PxAst.UiFor) it;
                Set<String> nl = new HashSet<String>(locs); nl.add(uf.varName);
                h.append("for(const ").append(uf.varName).append(" of (").append(PxWebExprEmitter.emitWebExpr(uf.iterable, fnNames, clsNames, asyncFns, locs, false)).append("||[])){\n");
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
                        h.append(el).append(".innerHTML='<strong style=\"font-size:18px\">'+pxStr(").append(PxWebExprEmitter.emitWebExpr(w.positionalArgs.get(0), fnNames, clsNames, asyncFns, locs, false)).append(")+'</strong>';\n");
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
                        h.append("const _ld=").append(PxWebExprEmitter.emitWebExpr(w.positionalArgs.get(0), fnNames, clsNames, asyncFns, locs, false)).append("||[];for(let index=0;index<_ld.length;index++){const ").append(iv).append("=_ld[index];\n");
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
                        .append(PxWebExprEmitter.emitWebExpr(w.positionalArgs.get(0), fnNames, clsNames, asyncFns, locs, false)).append(");").append(el).append(".appendChild(_ht);}\n");
                    }
                    if (w.props.containsKey("subtitle")) {
                        h.append("{const _hs=document.createElement('div');_hs.style.cssText='font-size:13.5px;opacity:.9;margin:6px 0 10px';_hs.textContent=pxStr(")
                        .append(PxWebExprEmitter.emitWebExpr(w.props.get("subtitle"), fnNames, clsNames, asyncFns, locs, false)).append(");").append(el).append(".appendChild(_hs);}\n");
                    }
                } else if ("avatar".equals(wt)) {
                    String szE = w.props.containsKey("size") ? PxWebExprEmitter.emitWebExpr(w.props.get("size"), fnNames, clsNames, asyncFns, locs, false) : "46";
                    String srcE = !w.positionalArgs.isEmpty() ? PxWebExprEmitter.emitWebExpr(w.positionalArgs.get(0), fnNames, clsNames, asyncFns, locs, false) : "\"P\"";
                    h.append(el).append(".className='avatar';").append(el).append(".style.width=Number(").append(szE).append(")+'px';")
                    .append(el).append(".style.height=Number(").append(szE).append(")+'px';")
                    .append("{const _av=pxStr(").append(srcE).append(").trim();if(_av.startsWith('http')||_av.includes('/')||_av.endsWith('.png')||_av.endsWith('.jpg')){const _im=document.createElement('img');_im.src=pxAssetUrl(_av);_im.style.cssText='width:100%;height:100%;border-radius:50%;object-fit:cover';").append(el).append(".appendChild(_im);}else{").append(el).append(".textContent=(_av||'P').slice(0,2).toUpperCase();}}\n");
                } else if ("tabs".equals(wt)) {
                    String itE = !w.positionalArgs.isEmpty() ? PxWebExprEmitter.emitWebExpr(w.positionalArgs.get(0), fnNames, clsNames, asyncFns, locs, false) : "[]";
                    PxAst.Expr acExpr = w.props.containsKey("active") ? w.props.get("active") : w.props.get("value");
                    String acE = acExpr != null ? PxWebExprEmitter.emitWebExpr(acExpr, fnNames, clsNames, asyncFns, locs, false) : "0";
                    List<PxAst.Stmt> chg = w.events.get("change");
                    h.append(el).append(".className='tabs';{const _tl=").append(itE).append("||[];const _ac=").append(acE).append(";const _nm=typeof _ac==='number';_tl.forEach((_lb,_ti)=>{const _tb=document.createElement('button');_tb.className='tab'+((_nm?_ac===_ti:pxStr(_ac)===pxStr(_lb))?' on':'');_tb.textContent=pxStr(_lb);");
                    if (chg != null && !chg.isEmpty()) {
                        Set<String> nl = new HashSet<String>(locs); nl.add("value"); nl.add("index"); nl.add("label");
                        h.append("_tb.onclick=async function(){const value=_nm?_ti:pxStr(_lb),index=_ti,label=pxStr(_lb);\n");
                        PxWebStmtEmitter.emitWebStmts(chg, fnNames, clsNames, asyncFns, nl, false, h);
                        h.append("pxRender();};");
                    }
                    h.append(el).append(".appendChild(_tb);});}\n");
                } else if ("video".equals(wt)) {
                    h.append(el).append(".controls=true;").append(el).append(".style.cssText='width:100%;border-radius:14px;background:#000';\n");
                    if (!w.positionalArgs.isEmpty()) h.append(el).append(".src=pxAssetUrl(").append(PxWebExprEmitter.emitWebExpr(w.positionalArgs.get(0), fnNames, clsNames, asyncFns, locs, false)).append(");\n");
                } else if ("chip".equals(wt) || "badge".equals(wt)) {
                    String defTxt = "badge".equals(wt) ? "\"1\"" : "\"Chip\"";
                    h.append(el).append(".className='").append(wt).append("';").append(el).append(".textContent=pxStr(")
                    .append(!w.positionalArgs.isEmpty() ? PxWebExprEmitter.emitWebExpr(w.positionalArgs.get(0), fnNames, clsNames, asyncFns, locs, false) : defTxt).append(");\n");
                } else if ("grid".equals(wt)) {
                    String cols = !w.positionalArgs.isEmpty() ? PxWebExprEmitter.emitWebExpr(w.positionalArgs.get(0), fnNames, clsNames, asyncFns, locs, false) : "2";
                    h.append(el).append(".className='grid';").append(el).append(".style.gridTemplateColumns='repeat('+(").append(cols).append("||2)+',1fr)';\n");
                } else if ("button".equals(wt) || "btn".equals(wt)) {
                    h.append(el).append(".className='btn';").append(el).append(".textContent=pxStr(")
                    .append(!w.positionalArgs.isEmpty() ? PxWebExprEmitter.emitWebExpr(w.positionalArgs.get(0), fnNames, clsNames, asyncFns, locs, false) : "\"Button\"").append(");\n");
                } else if ("fab".equals(wt) || "icon".equals(wt)) {
                    String icArg = !w.positionalArgs.isEmpty() ? PxWebExprEmitter.emitWebExpr(w.positionalArgs.get(0), fnNames, clsNames, asyncFns, locs, false) : ("\"add\"");
                    h.append(el).append(".className='").append("fab".equals(wt) ? "fab" : "icbtn").append("';")
                    .append(el).append(".innerHTML=pxSvg(").append(icArg).append(");\n");
                } else if ("input".equals(wt)) {
                    h.append(el).append(".className='inp';\n");
                    if (w.props.containsKey("hint")) h.append(el).append(".placeholder=pxStr(").append(PxWebExprEmitter.emitWebExpr(w.props.get("hint"), fnNames, clsNames, asyncFns, locs, false)).append(");\n");
                    if (!w.positionalArgs.isEmpty() && w.positionalArgs.get(0) instanceof PxAst.IdentExpr) {
                        String bv = ((PxAst.IdentExpr) w.positionalArgs.get(0)).name;
                        h.append(el).append(".dataset.pxBind=").append(PxWebFlutterGen.jsStr(bv)).append(";").append(el).append(".value=pxStr(S[")
                        .append(PxWebFlutterGen.jsStr(bv)).append("]);").append(el).append(".oninput=function(){S[").append(PxWebFlutterGen.jsStr(bv)).append("]=this.value;pxRender();};\n");
                    }
                } else if ("image".equals(wt) || "img".equals(wt)) {
                    if (!w.positionalArgs.isEmpty()) h.append(el).append(".src=pxAssetUrl(").append(PxWebExprEmitter.emitWebExpr(w.positionalArgs.get(0), fnNames, clsNames, asyncFns, locs, false)).append(");").append(el).append(".style.maxWidth='100%';").append(el).append(".style.borderRadius='12px';\n");
                } else if ("canvas".equals(wt)) {
                    h.append(el).append(".width=360;").append(el).append(".height=").append(w.props.containsKey("height") ? PxWebExprEmitter.emitWebExpr(w.props.get("height"), fnNames, clsNames, asyncFns, locs, false) : "260").append(";").append(el).append(".style.width='100%';").append(el).append(".style.borderRadius='14px';").append(el).append(".style.background='#0D1117';\n");
                    h.append(el).append(".onpointerdown=(e)=>{const r=").append(el).append(".getBoundingClientRect();_cvState.tx=Math.round(e.clientX-r.left);_cvState.ty=Math.round(e.clientY-r.top);_cvState.dn=true;if(_cvState.fn)_cvState.fn({x:_cvState.tx,y:_cvState.ty,down:true});};\n");
                    h.append(el).append(".onpointerup=()=>{_cvState.dn=false;if(_cvState.fn)_cvState.fn({x:_cvState.tx,y:_cvState.ty,down:false});};\n");
                } else if ("web".equals(wt) || "webview".equals(wt)) {
                    if (!w.positionalArgs.isEmpty()) h.append(el).append(".src=pxStr(").append(PxWebExprEmitter.emitWebExpr(w.positionalArgs.get(0), fnNames, clsNames, asyncFns, locs, false)).append(");").append(el).append(".style.width='100%';").append(el).append(".style.height='360px';").append(el).append(".style.border='0';\n");
                } else if ("text".equals(wt)) {
                    h.append(el).append(".className='txt';").append(el).append(".textContent=pxStr(")
                    .append(!w.positionalArgs.isEmpty() ? PxWebExprEmitter.emitWebExpr(w.positionalArgs.get(0), fnNames, clsNames, asyncFns, locs, false) : "\"\"").append(");\n");
                } else if ("toggle".equals(wt)) {
                    h.append("const _cb=document.createElement('input');_cb.type='checkbox';");
                    if (w.props.containsKey("value")) h.append("_cb.checked=pxBool(").append(PxWebExprEmitter.emitWebExpr(w.props.get("value"), fnNames, clsNames, asyncFns, locs, false)).append(");");
                    List<PxAst.Stmt> chg = w.events.get("change");
                    if (chg != null && !chg.isEmpty()) {
                        Set<String> nl = new HashSet<String>(locs); nl.add("value");
                        h.append("_cb.onchange=async function(){const value=this.checked;\n");
                        PxWebStmtEmitter.emitWebStmts(chg, fnNames, clsNames, asyncFns, nl, false, h);
                        h.append("pxRender();};");
                    }
                    h.append("const _sp=document.createElement('span');_sp.textContent=pxStr(")
                    .append(!w.positionalArgs.isEmpty() ? PxWebExprEmitter.emitWebExpr(w.positionalArgs.get(0), fnNames, clsNames, asyncFns, locs, false) : "\"\"")
                    .append(");").append(el).append(".className='row';").append(el).append(".appendChild(_cb);").append(el).append(".appendChild(_sp);\n");
                } else if ("slider".equals(wt) || "bar".equals(wt)) {
                    h.append("const _sl=document.createElement('input');_sl.type='range';");
                    if ("bar".equals(wt)) h.append("_sl.disabled=true;");
                    if (w.props.containsKey("max")) h.append("_sl.max=Number(").append(PxWebExprEmitter.emitWebExpr(w.props.get("max"), fnNames, clsNames, asyncFns, locs, false)).append("||100);");
                    if (w.props.containsKey("value")) h.append("_sl.value=Number(").append(PxWebExprEmitter.emitWebExpr(w.props.get("value"), fnNames, clsNames, asyncFns, locs, false)).append("||0);");
                    List<PxAst.Stmt> chg = "slider".equals(wt) ? w.events.get("change") : null;
                    if (chg != null && !chg.isEmpty()) {
                        Set<String> nl = new HashSet<String>(locs); nl.add("value");
                        h.append("_sl.oninput=async function(){const value=Number(this.value||0);\n");
                        PxWebStmtEmitter.emitWebStmts(chg, fnNames, clsNames, asyncFns, nl, false, h);
                        h.append("pxRender();};");
                    }
                    h.append("_sl.style.width='100%';").append(el).append(".appendChild(_sl);\n");
                }
                if (w.props.containsKey("color")) h.append(el).append(".style.color=pxStr(").append(PxWebExprEmitter.emitWebExpr(w.props.get("color"), fnNames, clsNames, asyncFns, locs, false)).append(");\n");
                if (w.props.containsKey("bg")) h.append(el).append(".style.background=pxStr(").append(PxWebExprEmitter.emitWebExpr(w.props.get("bg"), fnNames, clsNames, asyncFns, locs, false)).append(");\n");
                if (w.props.containsKey("gradient")) h.append(el).append(".style.background=pxGrad(").append(PxWebExprEmitter.emitWebExpr(w.props.get("gradient"), fnNames, clsNames, asyncFns, locs, false)).append(");\n");
                if (w.props.containsKey("shadow")) h.append(el).append(".style.boxShadow='0 8px 24px rgba(0,0,0,.32)';\n");
                if (w.props.containsKey("bold")) h.append("if(pxBool(").append(PxWebExprEmitter.emitWebExpr(w.props.get("bold"), fnNames, clsNames, asyncFns, locs, false)).append("))").append(el).append(".style.fontWeight='700';\n");
                if (w.props.containsKey("size")) h.append(el).append(".style.fontSize=Number(").append(PxWebExprEmitter.emitWebExpr(w.props.get("size"), fnNames, clsNames, asyncFns, locs, false)).append(")+'px';\n");
                if (w.props.containsKey("radius")) h.append(el).append(".style.borderRadius=Number(").append(PxWebExprEmitter.emitWebExpr(w.props.get("radius"), fnNames, clsNames, asyncFns, locs, false)).append(")+'px';\n");
                if (w.props.containsKey("padding")) h.append(el).append(".style.padding=Number(").append(PxWebExprEmitter.emitWebExpr(w.props.get("padding"), fnNames, clsNames, asyncFns, locs, false)).append(")+'px';\n");
                if (w.props.containsKey("margin")) h.append(el).append(".style.margin=Number(").append(PxWebExprEmitter.emitWebExpr(w.props.get("margin"), fnNames, clsNames, asyncFns, locs, false)).append(")+'px';\n");
                if (w.props.containsKey("gap")) h.append(el).append(".style.gap=Number(").append(PxWebExprEmitter.emitWebExpr(w.props.get("gap"), fnNames, clsNames, asyncFns, locs, false)).append(")+'px';\n");
                if (w.props.containsKey("border")) h.append(el).append(".style.border='1px solid '+pxStr(").append(PxWebExprEmitter.emitWebExpr(w.props.get("border"), fnNames, clsNames, asyncFns, locs, false)).append(");\n");
                if (w.props.containsKey("align")) h.append(el).append(".style.textAlign=pxStr(").append(PxWebExprEmitter.emitWebExpr(w.props.get("align"), fnNames, clsNames, asyncFns, locs, false)).append(");\n");
                if (w.props.containsKey("font")) h.append("{const _fn=pxStr(").append(PxWebExprEmitter.emitWebExpr(w.props.get("font"), fnNames, clsNames, asyncFns, locs, false)).append(");if(_fn==='mono'||_fn==='code')").append(el).append(".style.fontFamily='monospace';else if(_fn==='serif')").append(el).append(".style.fontFamily='serif';}\n");
                if (w.props.containsKey("opacity")) h.append(el).append(".style.opacity=Number(").append(PxWebExprEmitter.emitWebExpr(w.props.get("opacity"), fnNames, clsNames, asyncFns, locs, false)).append(");\n");
                if (w.props.containsKey("width")) h.append("{const _wd=pxStr(").append(PxWebExprEmitter.emitWebExpr(w.props.get("width"), fnNames, clsNames, asyncFns, locs, false)).append(");").append(el).append(".style.width=_wd==='wrap'?'auto':_wd==='full'?'100%':(Number(_wd)+'px');}\n");
                if (w.props.containsKey("height")) h.append(el).append(".style.height=Number(").append(PxWebExprEmitter.emitWebExpr(w.props.get("height"), fnNames, clsNames, asyncFns, locs, false)).append(")+'px';\n");
                if (w.props.containsKey("visible")) h.append("if(!pxBool(").append(PxWebExprEmitter.emitWebExpr(w.props.get("visible"), fnNames, clsNames, asyncFns, locs, false)).append("))").append(el).append(".style.display='none';\n");
                List<PxAst.Stmt> tap = w.events.get("tap") != null ? w.events.get("tap") : w.events.get("click");
                if (tap != null && !tap.isEmpty()) {
                    h.append(el).append(".onclick=async function(){\n");
                    PxWebStmtEmitter.emitWebStmts(tap, fnNames, clsNames, asyncFns, locs, false, h);
                    h.append("pxRender();};\n");
                }
                if (!"list".equals(wt)) emitWebUi(w.children, el, fnNames, clsNames, asyncFns, locs, h);
                h.append(parent).append(".appendChild(").append(el).append(");}\n");
            }
        }
    }
}
