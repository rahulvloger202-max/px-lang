package com.primx.px.dex;

import com.primx.px.*;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class PxDexCompiler {

    private static final String OBJ = "Ljava/lang/Object;";
    private static final String STR = "Ljava/lang/String;";
    private static final String MAP = "Ljava/util/HashMap;";
    private static final String ACT = "Landroid/app/Activity;";
    private static final String CTX = "Landroid/content/Context;";
    private static final String BDL = "Landroid/os/Bundle;";
    private static final String VIEW = "Landroid/view/View;";
    private static final String VG = "Landroid/view/ViewGroup;";
    private static final String LL = "Landroid/widget/LinearLayout;";
    private static final String FL = "Landroid/widget/FrameLayout;";
    private static final String SV = "Landroid/widget/ScrollView;";
    private static final String TV = "Landroid/widget/TextView;";
    private static final String ET = "Landroid/widget/EditText;";
    private static final String CSQ = "Ljava/lang/CharSequence;";
    private static final String OCL = "Landroid/view/View$OnClickListener;";
    private static final String CLR = "Landroid/graphics/Color;";
    private static final String DRW = "Landroid/graphics/drawable/Drawable;";
    private static final String GD = "Landroid/graphics/drawable/GradientDrawable;";
    private static final String VLP = "Landroid/view/ViewGroup$LayoutParams;";
    private static final String LLP = "Landroid/widget/LinearLayout$LayoutParams;";
    private static final String FLP = "Landroid/widget/FrameLayout$LayoutParams;";
    private static final String TW = "Landroid/text/TextWatcher;";
    private static final String EDT = "Landroid/text/Editable;";
    private static final String SW = "Landroid/widget/Switch;";
    private static final String SB = "Landroid/widget/SeekBar;";
    private static final String SBL = "Landroid/widget/SeekBar$OnSeekBarChangeListener;";
    private static final String PB = "Landroid/widget/ProgressBar;";
    private static final String TF = "Landroid/graphics/Typeface;";
    private static final String AL = "Ljava/util/ArrayList;";

    private static final class BoundIfSlot {
        final int id;
        final PxAst.UiIf uif;
        final int branchCount;

        BoundIfSlot(int id, PxAst.UiIf uif, int branchCount) {
            this.id = id;
            this.uif = uif;
            this.branchCount = branchCount;
        }
    }

    private static final class BoundForSlot {
        final int id;
        final PxAst.UiFor uf;
        final boolean inRow;
        final int gridCols;
        final int gridGap;

        BoundForSlot(int id, PxAst.UiFor uf, boolean inRow) {
            this(id, uf, inRow, 0, 0);
        }

        BoundForSlot(int id, PxAst.UiFor uf, boolean inRow, int gridCols, int gridGap) {
            this.id = id;
            this.uf = uf;
            this.inRow = inRow;
            this.gridCols = gridCols;
            this.gridGap = gridGap;
        }
    }

    private final String pkg;
    private final String appName;
    private final PxAnalyzer.Result analysis;
    private final boolean hasBgService;
    private final PxDexAssembler.DexWriter w = new PxDexAssembler.DexWriter();
    private final String mainDesc;
    private final String opsDesc;
    private final String svcDesc;
    private final String natDesc;
    private boolean hasNativeBridge = false;
    private final Map<String, PxAst.FunctionDecl> fnMap = new LinkedHashMap<String, PxAst.FunctionDecl>();
    private final Map<String, PxAst.ClassDecl> classMap = new LinkedHashMap<String, PxAst.ClassDecl>();
    private final PxDexCodeGen cg;
    private final List<PxAst.Expr> boundTextExprs = new ArrayList<PxAst.Expr>();
    private final List<String> boundInputVars = new ArrayList<String>();
    private final List<BoundIfSlot> boundIfSlots = new ArrayList<BoundIfSlot>();
    private final List<BoundForSlot> boundForSlots = new ArrayList<BoundForSlot>();
    private int clickSeq = 0;
    private int watchSeq = 0;
    private int seekSeq = 0;
    private boolean activeScreenHasBottomBar = false;

    public PxDexCompiler(String pkg, String appName, PxAnalyzer.Result analysis) {
        this(pkg, appName, analysis, false);
    }

    public PxDexCompiler(String pkg, String appName, PxAnalyzer.Result analysis, boolean hasBgService) {
        this.pkg = pkg;
        this.appName = appName;
        this.analysis = analysis;
        this.hasBgService = hasBgService;
        String base = "L" + pkg.replace('.', '/') + "/";
        this.mainDesc = base + "MainActivity;";
        this.opsDesc = base + "PxDexOps;";
        this.svcDesc = base + "PxService;";
        this.natDesc = base + "PxNative;";
        this.cg = new PxDexCodeGen(mainDesc, opsDesc, fnMap, classMap);
    }

    public byte[] compile() throws Exception {
        PxDexOps.emitPxDexOpsClass(w, opsDesc);
        if (hasBgService) emitPxServiceClass();
        cg.configureModules(analysis);
        java.util.Set<String> modAliases = new java.util.HashSet<String>();
        Map<String, String> javaImports = new LinkedHashMap<String, String>();
        Map<String, PxAnalyzer.ModuleUnit> fnOwners = new LinkedHashMap<String, PxAnalyzer.ModuleUnit>();
        Map<String, PxAnalyzer.ModuleUnit> classOwners = new LinkedHashMap<String, PxAnalyzer.ModuleUnit>();
        if (analysis != null) {
            if (analysis.topoOrder != null) {
                for (PxAnalyzer.ModuleUnit mu : analysis.topoOrder) {
                    if (mu == null || mu.program == null) continue;
                    String pfx = cg.modPrefix(mu);
                    if (mu.program.uses != null) {
                        for (PxAst.UseDecl ud : mu.program.uses) {
                            if ("java".equals(ud.kind) && ud.alias != null) {
                                javaImports.put(ud.alias, ud.modulePath);
                            } else if (!ud.isNativeHeader && "px".equals(ud.kind) && ud.alias != null) {
                                modAliases.add(ud.alias);
                            }
                        }
                    }
                    if (mu.program.functions != null) {
                        for (PxAst.FunctionDecl fn : mu.program.functions) {
                            String q = pfx + fn.name;
                            fnMap.put(q, fn);
                            fnOwners.put(q, mu);
                        }
                    }
                    if (mu.program.classes != null) {
                        for (PxAst.ClassDecl c : mu.program.classes) {
                            String q = pfx + c.name;
                            classMap.put(q, c);
                            classOwners.put(q, mu);
                            cg.registerClassOwner(q, mu);
                        }
                    }
                }
            }
            cg.setModuleAliases(modAliases);
            cg.setJavaImports(javaImports);
            if (analysis.allScreens != null) {
                for (PxAst.ScreenDecl sc : analysis.allScreens.values()) {
                    if (sc.methods != null) {
                        for (PxAst.FunctionDecl fn : sc.methods) {
                            fnMap.put(fn.name, fn);
                            fnOwners.put(fn.name, analysis.entryModule);
                        }
                    }
                }
            }
        }
        emitPxNativeClassIfAny();

        PxDexAssembler.DexClassDef mainCls = w.addClass(mainDesc, ACT, PxDexAssembler.DexWriter.ACC_PUBLIC, "Ljava/lang/Runnable;");
        w.addClassField(mainCls, "_g", MAP, PxDexAssembler.DexWriter.ACC_PUBLIC | PxDexAssembler.DexWriter.ACC_STATIC);
        w.addClassField(mainCls, "_act", mainDesc, PxDexAssembler.DexWriter.ACC_PUBLIC | PxDexAssembler.DexWriter.ACC_STATIC);
        w.addClassField(mainCls, "_scrs", MAP, PxDexAssembler.DexWriter.ACC_PUBLIC);
        w.addClassField(mainCls, "_hist", AL, PxDexAssembler.DexWriter.ACC_PUBLIC);
        w.addClassField(mainCls, "_cur", STR, PxDexAssembler.DexWriter.ACC_PUBLIC);

        PxDexAssembler.DexAsm clinit = new PxDexAssembler.DexAsm(w, 2, 0);
        clinit.newInstance(0, MAP);
        clinit.invoke(0x70, MAP, "<init>", "V", new String[0], 0);
        clinit.sputObj(0, mainDesc, "_g", MAP);
        clinit.retVoid();
        clinit.finish();
        w.addClassMethod(mainCls, "<clinit>", "V", new String[0],
                PxDexAssembler.DexWriter.ACC_STATIC | PxDexAssembler.DexWriter.ACC_CONSTRUCTOR, clinit.c);

        PxDexAssembler.DexAsm init = new PxDexAssembler.DexAsm(w, 2, 1);
        init.invoke(0x70, ACT, "<init>", "V", new String[0], 1);
        init.retVoid();
        init.finish();
        w.addClassMethod(mainCls, "<init>", "V", new String[0],
                PxDexAssembler.DexWriter.ACC_PUBLIC | PxDexAssembler.DexWriter.ACC_CONSTRUCTOR, init.c);

        for (Map.Entry<String, PxAst.FunctionDecl> fe : fnMap.entrySet()) {
            cg.setCurrentModule(fnOwners.get(fe.getKey()));
            compileFunction(mainCls, fe.getKey(), fe.getValue());
        }
        for (Map.Entry<String, PxAst.ClassDecl> ce : classMap.entrySet()) {
            cg.setCurrentModule(classOwners.get(ce.getKey()));
            compileClass(mainCls, ce.getKey(), ce.getValue());
        }
        cg.setCurrentModule(analysis != null ? analysis.entryModule : null);
        compilePxCallM(mainCls);

        compileOnCreate(mainCls);

        for (int i = 0; i < boundForSlots.size(); i++) {
            compileForSlot(mainCls, boundForSlots.get(i));
        }

        compileRefreshUi(mainCls);
        compileGoScreen(mainCls);
        compileAsyncSupport(mainCls);
        compileHeadlessMain(mainCls);
        compileLambdas(mainCls);
        compilePxCallFn(mainCls);
        return w.build();
    }

    private void compileHeadlessMain(PxDexAssembler.DexClassDef mainCls) {
        PxDexAssembler.DexAsm a = new PxDexAssembler.DexAsm(w, 16, 1);
        a.invoke(0x71, opsDesc, "setArgs", "V", new String[] { "[" + STR }, 15);
        a.sgetObj(0, mainDesc, "_g", MAP);
        a.ifZ(0x39, 0, "gok");
        a.newInstance(0, MAP);
        a.invoke(0x70, MAP, "<init>", "V", new String[0], 0);
        a.sputObj(0, mainDesc, "_g", MAP);
        a.label("gok");
        if (analysis != null && analysis.topoOrder != null && !analysis.topoOrder.isEmpty()) {
            for (PxAnalyzer.ModuleUnit mu : analysis.topoOrder) {
                if (mu.program != null && mu.program.topLevelStmts != null) {
                    cg.setCurrentModule(mu);
                    cg.emitStmts(a, mu.program.topLevelStmts, -1, false);
                }
            }
            cg.setCurrentModule(analysis.entryModule);
        } else if (analysis != null && analysis.program != null && analysis.program.topLevelStmts != null) {
            cg.emitStmts(a, analysis.program.topLevelStmts, -1, false);
        }
        if (fnMap.containsKey("main")) {
            a.constInt(0, 0);
            a.newArray(1, 0, "[" + OBJ);
            a.invoke(0x71, mainDesc, "pxFn_main", OBJ, new String[] { "[" + OBJ }, 1);
        }
        a.retVoid();
        a.finish();
        w.addClassMethod(mainCls, "main", "V", new String[] { "[" + STR },
                PxDexAssembler.DexWriter.ACC_PUBLIC | PxDexAssembler.DexWriter.ACC_STATIC, a.c);
    }

    private void compileFunction(PxDexAssembler.DexClassDef mainCls, String qFnName, PxAst.FunctionDecl fn) {
        PxDexAssembler.DexAsm a = new PxDexAssembler.DexAsm(w, 16, 1);
        a.newInstance(12, MAP);
        a.invoke(0x70, MAP, "<init>", "V", new String[0], 12);
        for (int i = 0; i < fn.params.size(); i++) {
            PxAst.Param p = fn.params.get(i);
            String lDef = cg.nextLbl("pdef"), lSet = cg.nextLbl("pset");
            a.ifZ(0x38, 15, lDef);
            a.arrayLen(2, 15);
            a.constInt(0, i);
            a.ifLe(2, 0, lDef);
            a.agetObj(1, 15, 0);
            a.gotoLabel(lSet);
            a.label(lDef);
            if (p.defaultValue != null) cg.emitExpr(a, p.defaultValue, 1, 12);
            else a.constInt(1, 0);
            a.label(lSet);
            a.constStr(0, p.name);
            a.invoke(0x6E, MAP, "put", OBJ, new String[] { OBJ, OBJ }, 12, 0, 1);
        }
        if (fn.isNative && hasNativeBridge && fn.params.size() <= 4) {
            emitNativeFastPath(a, qFnName, fn);
        }
        cg.emitStmts(a, fn.body, 12, true);
        a.constInt(0, 0);
        a.retObj(0);
        a.finish();
        w.addClassMethod(mainCls, "pxFn_" + PxProjectCompiler.safeJavaId(qFnName), OBJ, new String[] { "[" + OBJ },
                PxDexAssembler.DexWriter.ACC_PUBLIC | PxDexAssembler.DexWriter.ACC_STATIC, a.c);
    }

    private void compileOnCreate(PxDexAssembler.DexClassDef mainCls) {
        PxDexAssembler.DexAsm a = new PxDexAssembler.DexAsm(w, 16, 2);
        a.invoke(0x6F, ACT, "onCreate", "V", new String[] { BDL }, 14, 15);
        a.invoke(0x71, opsDesc, "permitNet", "V", new String[0]);
        a.sputObj(14, mainDesc, "_act", mainDesc);
        a.newInstance(0, MAP);
        a.invoke(0x70, MAP, "<init>", "V", new String[0], 0);
        a.sputObj(0, mainDesc, "_g", MAP);
        if (hasBgService) {
            String INTN = "Landroid/content/Intent;", CLS = "Ljava/lang/Class;", CPN = "Landroid/content/ComponentName;";
            int bs = a.c.pos();
            a.newInstance(0, INTN);
            a.constClass(1, svcDesc);
            a.invoke(0x70, INTN, "<init>", "V", new String[] { CTX, CLS }, 0, 14, 1);
            a.invoke(0x6E, CTX, "startService", CPN, new String[] { INTN }, 14, 0);
            int be = a.c.pos(); a.gotoLabel("pxSk_1"); int bh = a.c.pos(); a.moveExc(0); a.label("pxSk_1");
            a.addTry(bs, be, "Ljava/lang/Throwable;", bh);
        }

        if (analysis != null && analysis.topoOrder != null && !analysis.topoOrder.isEmpty()) {
            for (PxAnalyzer.ModuleUnit mu : analysis.topoOrder) {
                if (mu.program != null && mu.program.topLevelStmts != null) {
                    cg.setCurrentModule(mu);
                    cg.emitStmts(a, mu.program.topLevelStmts, -1, false);
                }
            }
            cg.setCurrentModule(analysis.entryModule);
        } else if (analysis != null && analysis.program != null && analysis.program.topLevelStmts != null) {
            cg.emitStmts(a, analysis.program.topLevelStmts, -1, false);
        }

        a.newInstance(0, MAP);
        a.invoke(0x70, MAP, "<init>", "V", new String[0], 0);
        a.iputObj(0, 14, mainDesc, "_scrs", MAP);
        a.newInstance(0, AL);
        a.invoke(0x70, AL, "<init>", "V", new String[0], 0);
        a.iputObj(0, 14, mainDesc, "_hist", AL);
        if (analysis != null && analysis.allPermissions != null && !analysis.allPermissions.isEmpty()) {
            List<String> rtPerms = new ArrayList<String>();
            for (String raw : analysis.allPermissions) {
                for (String rp : PxCoreModules.resolveRuntimePermissions(raw)) {
                    if (!"android.permission.INTERNET".equals(rp) && !"android.permission.VIBRATE".equals(rp)
                            && !"android.permission.FOREGROUND_SERVICE".equals(rp) && !rtPerms.contains(rp)) {
                        rtPerms.add(rp);
                    }
                }
            }
            if (!rtPerms.isEmpty()) {
                a.constInt(0, rtPerms.size());
                a.newArray(1, 0, "[" + STR);
                for (int pi = 0; pi < rtPerms.size(); pi++) {
                    a.constInt(0, pi);
                    a.constStr(2, rtPerms.get(pi));
                    a.aputObj(2, 1, 0);
                }
                a.invoke(0x71, opsDesc, "reqPerms", "V", new String[] { ACT, "[" + STR }, 14, 1);
            }
        }

        if (analysis != null && analysis.allScreens != null && !analysis.allScreens.isEmpty()) {
            boolean first = true;
            int scrIdx = 0;
            for (PxAst.ScreenDecl sc : analysis.allScreens.values()) {
                if (sc.states != null) {
                    for (PxAst.AssignStmt st : sc.states) {
                        if (st.target instanceof PxAst.IdentExpr) {
                            cg.emitExpr(a, st.value, 0, -1);
                            cg.storeVar(a, ((PxAst.IdentExpr) st.target).name, 0, -1);
                        }
                    }
                }
                String mName = "buildScreen_" + (scrIdx++);
                compileScreenBuilder(mainCls, sc, mName);
                a.invoke(0x6E, mainDesc, mName, VIEW, new String[0], 14);
                a.moveResObj(13);
                a.igetObj(0, 14, mainDesc, "_scrs", MAP);
                a.constStr(1, sc.name);
                a.invoke(0x6E, MAP, "put", OBJ, new String[] { OBJ, OBJ }, 0, 1, 13);
                if (first) {
                    a.constStr(0, sc.name);
                    a.iputObj(0, 14, mainDesc, "_cur", STR);
                    a.invoke(0x6E, ACT, "setContentView", "V", new String[] { VIEW }, 14, 13);
                    first = false;
                }
            }
        } else {
            a.newInstance(13, SV);
            a.invoke(0x70, SV, "<init>", "V", new String[] { CTX }, 13, 14);
            a.newInstance(0, TV);
            a.invoke(0x70, TV, "<init>", "V", new String[] { CTX }, 0, 14);
            a.constStr(1, appName);
            a.invoke(0x6E, TV, "setText", "V", new String[] { CSQ }, 0, 1);
            a.constInt(1, 0xFFFFFFFF);
            a.invoke(0x6E, TV, "setTextColor", "V", new String[] { "I" }, 0, 1);
            a.invoke(0x6E, VG, "addView", "V", new String[] { VIEW }, 13, 0);
            a.invoke(0x6E, ACT, "setContentView", "V", new String[] { VIEW }, 14, 13);
        }
        a.invoke(0x6E, mainDesc, "refreshUi", "V", new String[0], 14);
        if (fnMap.containsKey("main")) {
            a.constStr(0, "main");
            a.constInt(1, 0);
            a.invoke(0x6E, mainDesc, "startAsync", "V", new String[] { OBJ, OBJ }, 14, 0, 1);
        }
        a.retVoid();
        a.finish();
        w.addClassMethod(mainCls, "onCreate", "V", new String[] { BDL }, PxDexAssembler.DexWriter.ACC_PUBLIC, a.c);
    }

    private void compileScreenBuilder(PxDexAssembler.DexClassDef mainCls, PxAst.ScreenDecl sc, String mName) {
        List<PxAst.UiItem> topBars = new ArrayList<PxAst.UiItem>();
        List<PxAst.UiItem> bottomBars = new ArrayList<PxAst.UiItem>();
        List<PxAst.UiItem> fabs = new ArrayList<PxAst.UiItem>();
        List<PxAst.UiItem> bodyItems = new ArrayList<PxAst.UiItem>();
        if (sc.items != null) {
            for (PxAst.UiItem item : sc.items) {
                if (item instanceof PxAst.UiWidget) {
                    String wt = ((PxAst.UiWidget) item).widgetType == null ? "" : ((PxAst.UiWidget) item).widgetType.toLowerCase(Locale.US);
                    if ("topbar".equals(wt) || "appbar".equals(wt)) { topBars.add(item); continue; }
                    if ("bottombar".equals(wt) || "navbar".equals(wt)) { bottomBars.add(item); continue; }
                    if ("fab".equals(wt)) { fabs.add(item); continue; }
                }
                bodyItems.add(item);
            }
        }
        activeScreenHasBottomBar = !bottomBars.isEmpty();
        int scrBg = PxLiveWidgets.resolveScreenBgColor(analysis.program, sc);
        PxDexAssembler.DexAsm a = new PxDexAssembler.DexAsm(w, 16, 1);
        a.moveObj(14, 15);
        a.newInstance(15, FL);
        a.invoke(0x70, FL, "<init>", "V", new String[] { CTX }, 15, 14);
        a.constInt(0, scrBg);
        a.invoke(0x6E, VIEW, "setBackgroundColor", "V", new String[] { "I" }, 15, 0);

        a.newInstance(13, LL);
        a.invoke(0x70, LL, "<init>", "V", new String[] { CTX }, 13, 14);
        a.constInt(0, 1);
        a.invoke(0x6E, LL, "setOrientation", "V", new String[] { "I" }, 13, 0);

        if (!topBars.isEmpty()) emitUiItems(a, mainCls, topBars, 13, false, false, false);

        a.newInstance(0, SV);
        a.invoke(0x70, SV, "<init>", "V", new String[] { CTX }, 0, 14);
        a.constInt(1, 1);
        a.invoke(0x6E, SV, "setFillViewport", "V", new String[] { "Z" }, 0, 1);
        a.newInstance(12, LL);
        a.invoke(0x70, LL, "<init>", "V", new String[] { CTX }, 12, 14);
        a.constInt(1, 1);
        a.invoke(0x6E, LL, "setOrientation", "V", new String[] { "I" }, 12, 1);
        a.constInt(1, 32);
        a.invoke(0x6E, VIEW, "setPadding", "V", new String[] { "I", "I", "I", "I" }, 12, 1, 1, 1, 1);
        a.invoke(0x6E, VG, "addView", "V", new String[] { VIEW }, 0, 12);
        attachChild(a, 13, 0, -1, 0, 1f, 0, false);

        if (!bodyItems.isEmpty()) emitUiItems(a, mainCls, bodyItems, 12, false, false, false);
        if (!bottomBars.isEmpty()) emitUiItems(a, mainCls, bottomBars, 13, false, false, false);

        attachChild(a, 15, 13, -1, -1, 0f, 0, true);
        if (!fabs.isEmpty()) emitUiItems(a, mainCls, fabs, 15, false, false, true);

        activeScreenHasBottomBar = false;
        a.retObj(15);
        a.finish();
        w.addClassMethod(mainCls, mName, VIEW, new String[0], PxDexAssembler.DexWriter.ACC_PUBLIC, a.c);
    }

    private void emitUiItems(PxDexAssembler.DexAsm a, PxDexAssembler.DexClassDef mainCls,
            List<PxAst.UiItem> items, int parentReg, boolean inRow, boolean inLoopUi, boolean inStack) {
        if (items == null) return;
        for (PxAst.UiItem item : items) {
            if (item instanceof PxAst.UiIf) {
                emitUiIfItem(a, mainCls, (PxAst.UiIf) item, parentReg, inRow, inLoopUi, inStack);
                continue;
            }
            if (item instanceof PxAst.UiFor) {
                if (!inLoopUi) emitUiForSlot(a, mainCls, (PxAst.UiFor) item, parentReg, inRow);
                continue;
            }
            if (!(item instanceof PxAst.UiWidget)) continue;
            PxAst.UiWidget wg = (PxAst.UiWidget) item;
            String wt = wg.widgetType == null ? "" : wg.widgetType.toLowerCase(Locale.US);
            if ("text".equals(wt) || "title".equals(wt) || "label".equals(wt)) {
                bindTextWidget(a, mainCls, !wg.positionalArgs.isEmpty() ? wg.positionalArgs.get(0) : null,
                        litColor(wg, "color", 0xFFF0F6FC), litInt(wg, "size", "title".equals(wt) ? 22 : 15),
                        litBool(wg, "bold", "title".equals(wt)), litInt(wg, "padding", 4) * 3, inLoopUi);
                if (wg.props != null && wg.props.containsKey("bg")) {
                    emitRoundBg(a, 0, litColor(wg, "bg", 0xFF161B22), litInt(wg, "radius", 10) * 3f, 0, 0);
                }
                emitTapIfAny(a, wg, 0);
                attachChild(a, parentReg, 0, inRow ? 0 : -1, -2, inRow ? 1f : 0f, inRow ? 0 : 12, inStack);
            } else if ("button".equals(wt) || "btn".equals(wt) || "chip".equals(wt) || "badge".equals(wt) || "fab".equals(wt) || "icon".equals(wt)) {
                boolean isBtn = "button".equals(wt) || "btn".equals(wt);
                boolean isFab = "fab".equals(wt), isIcon = "icon".equals(wt), isBadge = "badge".equals(wt);
                PxAst.Expr lbl = !wg.positionalArgs.isEmpty() ? wg.positionalArgs.get(0) : null;
                int defBg = (isFab || isIcon) ? 0xFF2962FF : (isBadge ? 0xFFE74C3C : (isBtn ? 0xFF238636 : 0xFF21262D));
                int defSp = isFab ? 22 : (isIcon ? 16 : (isBadge ? 11 : (isBtn ? 14 : 13)));
                bindTextWidget(a, mainCls, isIcon ? null : lbl, litColor(wg, "color", 0xFFFFFFFF), litInt(wg, "size", defSp), true, 0, inLoopUi);
                if (isIcon) {
                    String icRaw = (lbl instanceof PxAst.LiteralExpr) ? String.valueOf(((PxAst.LiteralExpr) lbl).value) : "star";
                    a.constStr(1, mapIconGlyph(icRaw));
                    a.invoke(0x6E, TV, "setText", "V", new String[] { CSQ }, 0, 1);
                } else if (lbl == null) {
                    a.constStr(1, isFab ? "+" : (isBtn ? "Button" : (isBadge ? "1" : "Chip")));
                    a.invoke(0x6E, TV, "setText", "V", new String[] { CSQ }, 0, 1);
                }
                a.constInt(1, 17); a.invoke(0x6E, TV, "setGravity", "V", new String[] { "I" }, 0, 1);
                int pH = isBtn ? 36 : ((isFab || isIcon) ? 0 : 24), pV = isBtn ? 26 : ((isFab || isIcon) ? 0 : 12);
                a.constInt(1, pH); a.constInt(2, pV);
                a.invoke(0x6E, VIEW, "setPadding", "V", new String[] { "I", "I", "I", "I" }, 0, 1, 2, 1, 2);
                if (isFab || isIcon) {
                    a.constInt(1, litColor(wg, "bg", defBg));
                    a.invoke(0x71, opsDesc, "ovalBg", GD, new String[] { "I" }, 1); a.moveResObj(1);
                    a.invoke(0x6E, VIEW, "setBackground", "V", new String[] { DRW }, 0, 1);
                } else {
                    emitRoundBg(a, 0, litColor(wg, "bg", defBg), litInt(wg, "radius", isBtn ? 14 : 20) * 3f,
                            (isBtn || isBadge) ? 0 : 3, litColor(wg, "border", 0xFF30363D));
                }
                emitStyleFx(a, wg, 0, isBtn ? 14 : 20);
                emitTapIfAny(a, wg, 0);
                int icPx = litInt(wg, "size", isFab ? 56 : 36) * 3;
                if (isFab && inStack) {
                    a.constInt(1, icPx);
                    a.constInt(2, 54);
                    a.constInt(3, activeScreenHasBottomBar ? 210 : 66);
                    a.invoke(0x71, opsDesc, "fabParams", FLP, new String[] { "I", "I", "I" }, 1, 2, 3);
                    a.moveResObj(1);
                    a.invoke(0x6E, VIEW, "setLayoutParams", "V", new String[] { VLP }, 0, 1);
                    a.invoke(0x6E, VG, "addView", "V", new String[] { VIEW }, parentReg, 0);
                } else {
                    int wLp = (isFab || isIcon) ? icPx : ((isBtn && !inRow) ? -1 : -2);
                    int hLp = (isFab || isIcon) ? icPx : -2;
                    attachChild(a, parentReg, 0, wLp, hLp, 0f, inRow ? 0 : 16, inStack);
                }
            } else if ("input".equals(wt)) {
                a.newInstance(0, ET); a.invoke(0x70, ET, "<init>", "V", new String[] { CTX }, 0, 14);
                a.constInt(1, litBool(wg, "multiline", false) ? 0 : 1);
                a.invoke(0x6E, TV, "setSingleLine", "V", new String[] { "Z" }, 0, 1);
                a.constInt(1, litColor(wg, "color", 0xFFFFFFFF));
                a.invoke(0x6E, TV, "setTextColor", "V", new String[] { "I" }, 0, 1);
                a.constInt(1, 0xFF8B949E);
                a.invoke(0x6E, TV, "setHintTextColor", "V", new String[] { "I" }, 0, 1);
                a.constInt(1, 30); a.constInt(2, 22);
                a.invoke(0x6E, VIEW, "setPadding", "V", new String[] { "I", "I", "I", "I" }, 0, 1, 2, 1, 2);
                emitRoundBg(a, 0, litColor(wg, "bg", 0xFF0D1117), litInt(wg, "radius", 16) * 3f, 3, litColor(wg, "border", 0xFF30363D));
                if (wg.props != null && wg.props.get("hint") instanceof PxAst.LiteralExpr) {
                    a.constStr(1, String.valueOf(((PxAst.LiteralExpr) wg.props.get("hint")).value));
                    a.invoke(0x6E, TV, "setHint", "V", new String[] { CSQ }, 0, 1);
                }
                if (!wg.positionalArgs.isEmpty() && wg.positionalArgs.get(0) instanceof PxAst.IdentExpr) {
                    String bv = ((PxAst.IdentExpr) wg.positionalArgs.get(0)).name;
                    int etIdx = boundInputVars.size();
                    boundInputVars.add(bv);
                    String ef = "_et" + etIdx;
                    w.addClassField(mainCls, ef, ET, PxDexAssembler.DexWriter.ACC_PUBLIC);
                    a.iputObj(0, 14, mainDesc, ef, ET);
                    String wDesc = emitTextWatcherClass(bv);
                    a.newInstance(1, wDesc);
                    a.invoke(0x70, wDesc, "<init>", "V", new String[] { mainDesc }, 1, 14);
                    a.invoke(0x6E, TV, "addTextChangedListener", "V", new String[] { TW }, 0, 1);
                }
                attachChild(a, parentReg, 0, inRow ? 0 : -1, -2, inRow ? 1f : 0f, inRow ? 0 : 16, inStack);
            } else if ("toggle".equals(wt)) {
                a.newInstance(0, SW); a.invoke(0x70, SW, "<init>", "V", new String[] { CTX }, 0, 14);
                a.constInt(1, 0xFFFFFFFF); a.invoke(0x6E, TV, "setTextColor", "V", new String[] { "I" }, 0, 1);
                if (!wg.positionalArgs.isEmpty() && wg.positionalArgs.get(0) instanceof PxAst.LiteralExpr) {
                    a.constStr(1, String.valueOf(((PxAst.LiteralExpr) wg.positionalArgs.get(0)).value));
                    a.invoke(0x6E, TV, "setText", "V", new String[] { CSQ }, 0, 1);
                }
                a.constInt(1, litBool(wg, "value", false) ? 1 : 0);
                a.invoke(0x6E, SW, "setChecked", "V", new String[] { "Z" }, 0, 1);
                emitTapIfAny(a, wg, 0);
                List<PxAst.Stmt> chg = wg.events != null ? wg.events.get("change") : null;
                if (chg != null && !chg.isEmpty()) {
                    String cDesc = emitClickListenerClass(chg);
                    a.newInstance(1, cDesc);
                    a.invoke(0x70, cDesc, "<init>", "V", new String[] { mainDesc }, 1, 14);
                    a.invoke(0x6E, VIEW, "setOnClickListener", "V", new String[] { OCL }, 0, 1);
                }
                attachChild(a, parentReg, 0, inRow ? -2 : -1, -2, 0f, inRow ? 0 : 14, inStack);
            } else if ("slider".equals(wt) || "bar".equals(wt)) {
                String cls = "slider".equals(wt) ? SB : PB;
                a.newInstance(0, cls); a.invoke(0x70, cls, "<init>", "V", new String[] { CTX }, 0, 14);
                a.constInt(1, Math.max(1, litInt(wg, "max", 100)));
                a.invoke(0x6E, PB, "setMax", "V", new String[] { "I" }, 0, 1);
                a.constInt(1, litInt(wg, "value", 0));
                a.invoke(0x6E, PB, "setProgress", "V", new String[] { "I" }, 0, 1);
                List<PxAst.Stmt> chg = ("slider".equals(wt) && wg.events != null) ? wg.events.get("change") : null;
                if (chg != null && !chg.isEmpty()) {
                    String sDesc = emitSeekBarListenerClass(chg);
                    a.newInstance(1, sDesc);
                    a.invoke(0x70, sDesc, "<init>", "V", new String[] { mainDesc }, 1, 14);
                    a.invoke(0x6E, SB, "setOnSeekBarChangeListener", "V", new String[] { SBL }, 0, 1);
                }
                attachChild(a, parentReg, 0, inRow ? 0 : -1, -2, inRow ? 1f : 0f, inRow ? 0 : 16, inStack);
            } else if ("canvas".equals(wt)) {
                int hPx = litInt(wg, "height", 260) * 3;
                a.constInt(1, 720); a.constInt(2, hPx); a.constInt(3, litColor(wg, "bg", 0xFF0D1117));
                a.invoke(0x71, opsDesc, "cvInit", "Landroid/widget/ImageView;", new String[] { CTX, "I", "I", "I" }, 14, 1, 2, 3);
                a.moveResObj(0);
                emitTapIfAny(a, wg, 0);
                attachChild(a, parentReg, 0, -1, hPx, 0f, 16, inStack);
            } else if ("web".equals(wt) || "webview".equals(wt)) {
                int hPx = litInt(wg, "height", 360) * 3;
                PxAst.Expr srcE = !wg.positionalArgs.isEmpty() ? wg.positionalArgs.get(0) : (wg.props != null ? wg.props.get("src") : null);
                if (srcE != null) cg.emitExpr(a, srcE, 1, -1); else a.constStr(1, "");
                a.invoke(0x71, opsDesc, "mkWeb", "Landroid/webkit/WebView;", new String[] { CTX, OBJ }, 14, 1);
                a.moveResObj(0);
                attachChild(a, parentReg, 0, -1, hPx, 0f, 16, inStack);
            } else if ("image".equals(wt) || "img".equals(wt)) {
                int hPx = litInt(wg, "height", 200) * 3;
                PxAst.Expr srcE = !wg.positionalArgs.isEmpty() ? wg.positionalArgs.get(0) : (wg.props != null ? wg.props.get("src") : null);
                if (srcE != null) cg.emitExpr(a, srcE, 1, -1); else a.constStr(1, "");
                a.invoke(0x71, opsDesc, "mkImg", "Landroid/widget/ImageView;", new String[] { CTX, OBJ }, 14, 1);
                a.moveResObj(0);
                emitTapIfAny(a, wg, 0);
                attachChild(a, parentReg, 0, -1, hPx, 0f, 16, inStack);
            } else if ("video".equals(wt)) {
                int hPx = litInt(wg, "height", 230) * 3;
                PxAst.Expr srcE = !wg.positionalArgs.isEmpty() ? wg.positionalArgs.get(0) : (wg.props != null ? wg.props.get("src") : null);
                if (srcE != null) cg.emitExpr(a, srcE, 1, -1); else a.constStr(1, "");
                a.invoke(0x71, opsDesc, "mkVideo", "Landroid/widget/VideoView;", new String[] { CTX, OBJ }, 14, 1);
                a.moveResObj(0);
                emitTapIfAny(a, wg, 0);
                attachChild(a, parentReg, 0, -1, hPx, 0f, 16, inStack);
            } else if ("hero".equals(wt) && parentReg > 6) {
                int childReg = parentReg - 1;
                a.newInstance(childReg, LL); a.invoke(0x70, LL, "<init>", "V", new String[] { CTX }, childReg, 14);
                a.constInt(0, 1); a.invoke(0x6E, LL, "setOrientation", "V", new String[] { "I" }, childReg, 0);
                int hp = litInt(wg, "padding", 20) * 3;
                a.constInt(0, hp);
                a.invoke(0x6E, VIEW, "setPadding", "V", new String[] { "I", "I", "I", "I" }, childReg, 0, 0, 0, 0);
                String gSpec = litStr(wg, "gradient", (wg.props != null && wg.props.containsKey("bg")) ? "" : "#2563EB,#7C3AED");
                if (!gSpec.isEmpty()) {
                    a.constStr(1, gSpec); a.constInt(2, Float.floatToIntBits(litInt(wg, "radius", 18) * 3f));
                    a.constInt(3, 0); a.constInt(4, 0);
                    a.invoke(0x71, opsDesc, "gradBg", GD, new String[] { STR, "F", "I", "I" }, 1, 2, 3, 4); a.moveResObj(1);
                    a.invoke(0x6E, VIEW, "setBackground", "V", new String[] { DRW }, childReg, 1);
                } else {
                    emitRoundBg(a, childReg, litColor(wg, "bg", 0xFF2563EB), litInt(wg, "radius", 18) * 3f, 0, 0);
                }
                a.constInt(0, Float.floatToIntBits(litInt(wg, "shadow", 6) * 3f));
                a.invoke(0x6E, VIEW, "setElevation", "V", new String[] { "F" }, childReg, 0);
                if (!wg.positionalArgs.isEmpty()) {
                    bindTextWidget(a, mainCls, wg.positionalArgs.get(0), 0xFFFFFFFF, 22, true, 0, inLoopUi);
                    attachChild(a, childReg, 0, -1, -2, 0f, 8, false);
                }
                if (wg.props != null && wg.props.containsKey("subtitle")) {
                    bindTextWidget(a, mainCls, wg.props.get("subtitle"), 0xFFE2E8F0, 13, false, 0, inLoopUi);
                    attachChild(a, childReg, 0, -1, -2, 0f, 12, false);
                }
                emitUiItems(a, mainCls, wg.children, childReg, false, inLoopUi, false);
                emitTapIfAny(a, wg, childReg);
                attachChild(a, parentReg, childReg, inRow ? 0 : -1, -2, inRow ? 1f : 0f, inRow ? 0 : 18, inStack);
            } else if ("avatar".equals(wt)) {
                int avPx = litInt(wg, "size", 48) * 3;
                String rawAv = (!wg.positionalArgs.isEmpty() && wg.positionalArgs.get(0) instanceof PxAst.LiteralExpr && ((PxAst.LiteralExpr) wg.positionalArgs.get(0)).value != null)
                        ? String.valueOf(((PxAst.LiteralExpr) wg.positionalArgs.get(0)).value).trim() : "P";
                String initTxt = rawAv.isEmpty() ? "P" : rawAv.substring(0, Math.min(2, rawAv.length())).toUpperCase(Locale.US);
                bindTextWidget(a, mainCls, null, litColor(wg, "color", 0xFFFFFFFF), Math.max(12, litInt(wg, "size", 48) * 38 / 100), true, 0, inLoopUi);
                a.constStr(1, initTxt);
                a.invoke(0x6E, TV, "setText", "V", new String[] { CSQ }, 0, 1);
                a.constInt(1, 17); a.invoke(0x6E, TV, "setGravity", "V", new String[] { "I" }, 0, 1);
                a.constInt(1, litColor(wg, "bg", 0xFF2563EB));
                a.invoke(0x71, opsDesc, "ovalBg", GD, new String[] { "I" }, 1); a.moveResObj(1);
                a.invoke(0x6E, VIEW, "setBackground", "V", new String[] { DRW }, 0, 1);
                emitTapIfAny(a, wg, 0);
                attachChild(a, parentReg, 0, avPx, avPx, 0f, inRow ? 0 : 12, inStack);
            } else if ("tabs".equals(wt) && parentReg > 6) {
                int childReg = parentReg - 1;
                a.newInstance(childReg, LL); a.invoke(0x70, LL, "<init>", "V", new String[] { CTX }, childReg, 14);
                a.constInt(0, 0); a.invoke(0x6E, LL, "setOrientation", "V", new String[] { "I" }, childReg, 0);
                a.constInt(0, 12); a.invoke(0x6E, VIEW, "setPadding", "V", new String[] { "I", "I", "I", "I" }, childReg, 0, 0, 0, 0);
                emitRoundBg(a, childReg, 0xFF161B22, 42f, 3, 0xFF30363D);
                if (!wg.positionalArgs.isEmpty() && wg.positionalArgs.get(0) instanceof PxAst.ListExpr) {
                    List<PxAst.Expr> tEls = ((PxAst.ListExpr) wg.positionalArgs.get(0)).elements;
                    List<PxAst.Stmt> chg = wg.events != null ? wg.events.get("change") : null;
                    int tabBg = litColor(wg, "bg", 0xFF2563EB);
                    for (int ti = 0; ti < tEls.size(); ti++) {
                        bindTextWidget(a, mainCls, tEls.get(ti), 0xFFFFFFFF, 13, true, 0, inLoopUi);
                        a.constInt(1, 17); a.invoke(0x6E, TV, "setGravity", "V", new String[] { "I" }, 0, 1);
                        a.constInt(1, 24); a.constInt(2, 18);
                        a.invoke(0x6E, VIEW, "setPadding", "V", new String[] { "I", "I", "I", "I" }, 0, 1, 2, 1, 2);
                        emitRoundBg(a, 0, ti == 0 ? tabBg : 0xFF21262D, 33f, 0, 0);
                        if (chg != null && !chg.isEmpty()) {
                            String tLbl = (tEls.get(ti) instanceof PxAst.LiteralExpr && ((PxAst.LiteralExpr) tEls.get(ti)).value != null)
                                    ? String.valueOf(((PxAst.LiteralExpr) tEls.get(ti)).value) : String.valueOf(ti);
                            List<PxAst.Stmt> wrapped = new ArrayList<PxAst.Stmt>();
                            wrapped.add(new PxAst.AssignStmt(new PxAst.IdentExpr("index", wg.span), null, new PxAst.LiteralExpr(Long.valueOf(ti), wg.span), false, wg.span));
                            wrapped.add(new PxAst.AssignStmt(new PxAst.IdentExpr("value", wg.span), null, new PxAst.LiteralExpr(Long.valueOf(ti), wg.span), false, wg.span));
                            wrapped.add(new PxAst.AssignStmt(new PxAst.IdentExpr("label", wg.span), null, new PxAst.LiteralExpr(tLbl, wg.span), false, wg.span));
                            wrapped.addAll(chg);
                            String cDesc = emitClickListenerClass(wrapped);
                            a.newInstance(1, cDesc);
                            a.invoke(0x70, cDesc, "<init>", "V", new String[] { mainDesc }, 1, 14);
                            a.invoke(0x6E, VIEW, "setOnClickListener", "V", new String[] { OCL }, 0, 1);
                        }
                        attachChild(a, childReg, 0, 0, -2, 1f, 0, false);
                    }
                }
                attachChild(a, parentReg, childReg, -1, -2, 0f, 16, inStack);
            } else if ("divider".equals(wt) || "spacer".equals(wt)) {
                a.newInstance(0, VIEW); a.invoke(0x70, VIEW, "<init>", "V", new String[] { CTX }, 0, 14);
                if ("divider".equals(wt)) {
                    a.constInt(1, litColor(wg, "color", 0xFF30363D));
                    a.invoke(0x6E, VIEW, "setBackgroundColor", "V", new String[] { "I" }, 0, 1);
                    attachChild(a, parentReg, 0, -1, 3, 0f, 16, inStack);
                } else {
                    int sz = litInt(wg, "size", 12) * 3;
                    attachChild(a, parentReg, 0, inRow ? 0 : -1, inRow ? 2 : sz, inRow ? 1f : 0f, 0, inStack);
                }
            } else if ("list".equals(wt)) {
                if (!inLoopUi && !wg.positionalArgs.isEmpty()) {
                    String iv = "item";
                    PxAst.Expr ve = wg.props != null ? (wg.props.containsKey("var") ? wg.props.get("var") : wg.props.get("as")) : null;
                    if (ve instanceof PxAst.LiteralExpr && ((PxAst.LiteralExpr) ve).value instanceof String) {
                        iv = ((String) ((PxAst.LiteralExpr) ve).value).trim();
                    }
                    emitUiForSlotGrid(a, mainCls, new PxAst.UiFor(iv, wg.positionalArgs.get(0), wg.children, wg.span), parentReg, false, 0, 0);
                } else if (!inLoopUi && wg.children.size() == 1 && wg.children.get(0) instanceof PxAst.UiFor) {
                    emitUiForSlotGrid(a, mainCls, (PxAst.UiFor) wg.children.get(0), parentReg, false, 0, 0);
                } else if (parentReg > 6) {
                    int childReg = parentReg - 1;
                    a.newInstance(childReg, LL); a.invoke(0x70, LL, "<init>", "V", new String[] { CTX }, childReg, 14);
                    a.constInt(0, 1); a.invoke(0x6E, LL, "setOrientation", "V", new String[] { "I" }, childReg, 0);
                    emitUiItems(a, mainCls, wg.children, childReg, false, inLoopUi, false);
                    attachChild(a, parentReg, childReg, -1, -2, 0f, 16, inStack);
                }
            } else if ("grid".equals(wt)) {
                int cols = (!wg.positionalArgs.isEmpty() && wg.positionalArgs.get(0) instanceof PxAst.LiteralExpr
                        && ((PxAst.LiteralExpr) wg.positionalArgs.get(0)).value instanceof Number)
                        ? Math.max(1, Math.min(6, ((Number) ((PxAst.LiteralExpr) wg.positionalArgs.get(0)).value).intValue()))
                        : Math.max(1, Math.min(6, litInt(wg, "cols", 2)));
                int gap = litInt(wg, "gap", 8) * 3;
                if (!inLoopUi && wg.children.size() == 1 && wg.children.get(0) instanceof PxAst.UiFor) {
                    emitUiForSlotGrid(a, mainCls, (PxAst.UiFor) wg.children.get(0), parentReg, false, cols, gap);
                } else if (parentReg > 6) {
                    int childReg = parentReg - 1;
                    a.newInstance(childReg, LL); a.invoke(0x70, LL, "<init>", "V", new String[] { CTX }, childReg, 14);
                    a.constInt(0, 1); a.invoke(0x6E, LL, "setOrientation", "V", new String[] { "I" }, childReg, 0);
                    emitUiItems(a, mainCls, wg.children, childReg, false, inLoopUi, false);
                    a.constInt(0, cols); a.constInt(1, gap);
                    a.invoke(0x71, opsDesc, "packGrid", "V", new String[] { CTX, LL, "I", "I" }, 14, childReg, 0, 1);
                    attachChild(a, parentReg, childReg, inRow ? 0 : -1, -2, inRow ? 1f : 0f, inRow ? 0 : 16, inStack);
                }
            } else if (("stack".equals(wt) || "overlay".equals(wt)) && parentReg > 6) {
                int childReg = parentReg - 1;
                a.newInstance(childReg, FL); a.invoke(0x70, FL, "<init>", "V", new String[] { CTX }, childReg, 14);
                if (wg.props != null && wg.props.containsKey("bg")) {
                    emitRoundBg(a, childReg, litColor(wg, "bg", 0xFF161B22), litInt(wg, "radius", 14) * 3f, 0, 0);
                }
                emitUiItems(a, mainCls, wg.children, childReg, false, inLoopUi, true);
                emitTapIfAny(a, wg, childReg);
                attachChild(a, parentReg, childReg, inRow ? 0 : -1, -2, inRow ? 1f : 0f, inRow ? 0 : 16, inStack);
            } else if (("card".equals(wt) || "box".equals(wt) || "row".equals(wt) || "col".equals(wt)
                    || "topbar".equals(wt) || "appbar".equals(wt) || "bottombar".equals(wt) || "navbar".equals(wt)
                    || "scroll".equals(wt)) && parentReg > 6) {
                boolean isBar = "topbar".equals(wt) || "appbar".equals(wt) || "bottombar".equals(wt) || "navbar".equals(wt);
                boolean horiz = "row".equals(wt) || isBar;
                boolean isCard = "card".equals(wt);
                int childReg = parentReg - 1;
                a.newInstance(childReg, LL); a.invoke(0x70, LL, "<init>", "V", new String[] { CTX }, childReg, 14);
                a.constInt(0, horiz ? 0 : 1);
                a.invoke(0x6E, LL, "setOrientation", "V", new String[] { "I" }, childReg, 0);
                if (horiz) { a.constInt(0, 16); a.invoke(0x6E, LL, "setGravity", "V", new String[] { "I" }, childReg, 0); }
                if (isCard || isBar || (wg.props != null && wg.props.containsKey("bg"))) {
                    emitRoundBg(a, childReg, litColor(wg, "bg", 0xFF161B22), litInt(wg, "radius", isBar ? 0 : 14) * 3f,
                            isCard ? 3 : 0, litColor(wg, "border", 0xFF30363D));
                }
                int pad = litInt(wg, "padding", isCard ? 12 : (isBar ? 12 : 0)) * 3;
                if (pad > 0) {
                    a.constInt(0, pad);
                    a.invoke(0x6E, VIEW, "setPadding", "V", new String[] { "I", "I", "I", "I" }, childReg, 0, 0, 0, 0);
                }
                if (isBar && !wg.positionalArgs.isEmpty() && wg.children.isEmpty()) {
                    bindTextWidget(a, mainCls, wg.positionalArgs.get(0), 0xFFF0F6FC, 18, true, 6, inLoopUi);
                    emitLayoutParams(a, 0, 0, -2, 1f, 0);
                    a.invoke(0x6E, VG, "addView", "V", new String[] { VIEW }, childReg, 0);
                }
                emitUiItems(a, mainCls, wg.children, childReg, horiz, inLoopUi, false);
                emitStyleFx(a, wg, childReg, isBar ? 0 : 14);
                emitTapIfAny(a, wg, childReg);
                attachChild(a, parentReg, childReg, inRow ? 0 : -1, -2, inRow ? 1f : 0f, (inRow || isBar) ? 0 : 16, inStack);
            } else if (wg.children != null && !wg.children.isEmpty()) {
                emitUiItems(a, mainCls, wg.children, parentReg, inRow, inLoopUi, inStack);
            }
        }
    }

    private void attachChild(PxDexAssembler.DexAsm a, int parentReg, int viewReg,
            int wPx, int hPx, float weight, int botMargin, boolean inStack) {
        if (inStack) {
            a.constInt(1, wPx); a.constInt(2, hPx);
            a.invoke(0x71, opsDesc, "flParams", FLP, new String[] { "I", "I" }, 1, 2);
            a.moveResObj(1);
            a.invoke(0x6E, VIEW, "setLayoutParams", "V", new String[] { VLP }, viewReg, 1);
        } else {
            emitLayoutParams(a, viewReg, wPx, hPx, weight, botMargin);
        }
        a.invoke(0x6E, VG, "addView", "V", new String[] { VIEW }, parentReg, viewReg);
    }

    private String mapIconGlyph(String raw) {
        String k = raw == null ? "" : raw.trim().toLowerCase(Locale.US);
        if ("play".equals(k)) return "\u25B6";
        if ("pause".equals(k)) return "\u23F8";
        if ("stop".equals(k)) return "\u25A0";
        if ("add".equals(k) || "plus".equals(k)) return "+";
        if ("close".equals(k) || "x".equals(k)) return "\u2715";
        if ("back".equals(k)) return "\u2190";
        if ("menu".equals(k)) return "\u2630";
        if ("search".equals(k)) return "\u2315";
        if ("check".equals(k) || "done".equals(k)) return "\u2713";
        if ("heart".equals(k)) return "\u2665";
        if ("settings".equals(k) || "gear".equals(k)) return "\u2699";
        if ("send".equals(k) || "share".equals(k)) return "\u27A4";
        if ("trash".equals(k) || "delete".equals(k)) return "\u232B";
        if ("edit".equals(k) || "pencil".equals(k)) return "\u270E";
        return "\u2605";
    }

    private void emitUiIfItem(PxDexAssembler.DexAsm a, PxDexAssembler.DexClassDef mainCls,
            PxAst.UiIf uif, int parentReg, boolean inRow, boolean inLoopUi, boolean inStack) {
        if (inLoopUi) {
            String lEnd = cg.nextLbl("uie");
            for (PxAst.UiBranch br : uif.branches) {
                String lNext = cg.nextLbl("uin");
                cg.emitExpr(a, br.condition, 0, -1);
                a.invoke(0x71, opsDesc, "toBool", "Z", new String[] { OBJ }, 0); a.moveRes(0);
                a.ifZ(0x38, 0, lNext);
                emitUiItems(a, mainCls, br.body, parentReg, inRow, true, inStack);
                a.gotoLabel(lEnd); a.label(lNext);
            }
            if (uif.elseBranch != null) emitUiItems(a, mainCls, uif.elseBranch, parentReg, inRow, true, inStack);
            a.label(lEnd);
            return;
        }
        if (parentReg <= 6) return;
        int id = boundIfSlots.size();
        int total = uif.branches.size() + (uif.elseBranch != null ? 1 : 0);
        boundIfSlots.add(new BoundIfSlot(id, uif, total));
        int childReg = parentReg - 1;
        for (int b = 0; b < total; b++) {
            String fName = "_if_" + id + "_" + b;
            w.addClassField(mainCls, fName, LL, PxDexAssembler.DexWriter.ACC_PUBLIC);
            a.newInstance(childReg, LL); a.invoke(0x70, LL, "<init>", "V", new String[] { CTX }, childReg, 14);
            a.constInt(0, inRow ? 0 : 1); a.invoke(0x6E, LL, "setOrientation", "V", new String[] { "I" }, childReg, 0);
            List<PxAst.UiItem> body = (b < uif.branches.size()) ? uif.branches.get(b).body : uif.elseBranch;
            emitUiItems(a, mainCls, body, childReg, inRow, false, false);
            emitLayoutParams(a, childReg, inRow ? -2 : -1, -2, 0f, 0);
            a.iputObj(childReg, 14, mainDesc, fName, LL);
            a.invoke(0x6E, VG, "addView", "V", new String[] { VIEW }, parentReg, childReg);
        }
    }

    private void emitUiForSlot(PxDexAssembler.DexAsm a, PxDexAssembler.DexClassDef mainCls,
            PxAst.UiFor uf, int parentReg, boolean inRow) {
        emitUiForSlotGrid(a, mainCls, uf, parentReg, inRow, 0, 0);
    }

    private void emitUiForSlotGrid(PxDexAssembler.DexAsm a, PxDexAssembler.DexClassDef mainCls,
            PxAst.UiFor uf, int parentReg, boolean inRow, int gridCols, int gridGap) {
        int id = boundForSlots.size();
        boundForSlots.add(new BoundForSlot(id, uf, inRow, gridCols, gridGap));
        String fName = "_for" + id;
        w.addClassField(mainCls, fName, LL, PxDexAssembler.DexWriter.ACC_PUBLIC);
        a.newInstance(0, LL); a.invoke(0x70, LL, "<init>", "V", new String[] { CTX }, 0, 14);
        a.constInt(1, inRow ? 0 : 1); a.invoke(0x6E, LL, "setOrientation", "V", new String[] { "I" }, 0, 1);
        emitLayoutParams(a, 0, inRow ? -2 : -1, -2, 0f, 0);
        a.iputObj(0, 14, mainDesc, fName, LL);
        a.invoke(0x6E, VG, "addView", "V", new String[] { VIEW }, parentReg, 0);
    }

    private void compileForSlot(PxDexAssembler.DexClassDef mainCls, BoundForSlot slot) {
        PxDexAssembler.DexAsm a = new PxDexAssembler.DexAsm(w, 16, 2);
        a.ifZ(0x38, 15, "done");
        a.invoke(0x6E, VG, "removeAllViews", "V", new String[0], 15);
        cg.emitExpr(a, slot.uf.iterable, 0, -1);
        a.invoke(0x71, opsDesc, "toIter", AL, new String[] { OBJ }, 0); a.moveResObj(13);
        a.invoke(0x6E, AL, "size", "I", new String[0], 13); a.moveRes(11);
        a.constInt(12, 0);
        String lTop = cg.nextLbl("flp"), lEnd = cg.nextLbl("fle");
        a.label(lTop);
        a.ifGe(12, 11, lEnd);
        a.invoke(0x6E, AL, "get", OBJ, new String[] { "I" }, 13, 12); a.moveResObj(0);
        cg.storeVar(a, slot.uf.varName, 0, -1);
        a.newInstance(10, LL); a.invoke(0x70, LL, "<init>", "V", new String[] { CTX }, 10, 14);
        a.constInt(0, slot.inRow ? 0 : 1); a.invoke(0x6E, LL, "setOrientation", "V", new String[] { "I" }, 10, 0);
        emitUiItems(a, mainCls, slot.uf.body, 10, slot.inRow, true, false);
        emitLayoutParams(a, 10, slot.inRow ? -2 : -1, -2, 0f, 0);
        a.invoke(0x6E, VG, "addView", "V", new String[] { VIEW }, 15, 10);
        a.addIntLit8(12, 12, 1); a.gotoLabel(lTop);
        a.label(lEnd);
        if (slot.gridCols > 1) {
            a.constInt(0, slot.gridCols);
            a.constInt(1, slot.gridGap);
            a.invoke(0x71, opsDesc, "packGrid", "V", new String[] { CTX, LL, "I", "I" }, 14, 15, 0, 1);
        }
        a.label("done");
        a.retVoid(); a.finish();
        w.addClassMethod(mainCls, "renderFor_" + slot.id, "V", new String[] { LL }, PxDexAssembler.DexWriter.ACC_PUBLIC, a.c);
    }

    private void bindTextWidget(PxDexAssembler.DexAsm a, PxDexAssembler.DexClassDef mainCls,
            PxAst.Expr expr, int color, int sp, boolean bold, int padPx, boolean inLoopUi) {
        if (expr != null && inLoopUi) {
            cg.emitExpr(a, expr, 0, -1);
            a.invoke(0x71, opsDesc, "toStr", STR, new String[] { OBJ }, 0); a.moveResObj(5);
        }
        a.newInstance(0, TV); a.invoke(0x70, TV, "<init>", "V", new String[] { CTX }, 0, 14);
        a.constInt(1, color); a.invoke(0x6E, TV, "setTextColor", "V", new String[] { "I" }, 0, 1);
        a.constInt(1, Float.floatToIntBits((float) sp));
        a.invoke(0x6E, TV, "setTextSize", "V", new String[] { "F" }, 0, 1);
        if (bold) {
            a.constInt(1, 0); a.constInt(2, 1);
            a.invoke(0x6E, TV, "setTypeface", "V", new String[] { TF, "I" }, 0, 1, 2);
        }
        if (padPx > 0) {
            a.constInt(1, padPx);
            a.invoke(0x6E, VIEW, "setPadding", "V", new String[] { "I", "I", "I", "I" }, 0, 1, 1, 1, 1);
        }
        if (expr != null) {
            if (inLoopUi) {
                a.invoke(0x6E, TV, "setText", "V", new String[] { CSQ }, 0, 5);
            } else {
                int idx = boundTextExprs.size();
                boundTextExprs.add(expr);
                String fn = "_tv" + idx;
                w.addClassField(mainCls, fn, TV, PxDexAssembler.DexWriter.ACC_PUBLIC);
                a.iputObj(0, 14, mainDesc, fn, TV);
            }
        }
    }

    private void emitTapIfAny(PxDexAssembler.DexAsm a, PxAst.UiWidget wg, int viewReg) {
        List<PxAst.Stmt> tap = wg.events != null
                ? (wg.events.containsKey("tap") ? wg.events.get("tap") : wg.events.get("click")) : null;
        if (tap != null && !tap.isEmpty()) {
            String cDesc = emitClickListenerClass(tap);
            a.newInstance(1, cDesc);
            a.invoke(0x70, cDesc, "<init>", "V", new String[] { mainDesc }, 1, 14);
            a.invoke(0x6E, VIEW, "setOnClickListener", "V", new String[] { OCL }, viewReg, 1);
        }
    }

    private void emitRoundBg(PxDexAssembler.DexAsm a, int viewReg, int fill, float radPx, int strokePx, int strokeCol) {
        a.constInt(1, fill); a.constInt(2, Float.floatToIntBits(radPx));
        a.constInt(3, strokePx); a.constInt(4, strokeCol);
        a.invoke(0x71, opsDesc, "roundBg", GD, new String[] { "I", "F", "I", "I" }, 1, 2, 3, 4);
        a.moveResObj(1);
        a.invoke(0x6E, VIEW, "setBackground", "V", new String[] { DRW }, viewReg, 1);
    }

    private void emitLayoutParams(PxDexAssembler.DexAsm a, int viewReg, int wPx, int hPx, float weight, int botMargin) {
        a.constInt(1, wPx); a.constInt(2, hPx);
        a.constInt(3, Float.floatToIntBits(weight)); a.constInt(4, botMargin);
        a.invoke(0x71, opsDesc, "llParams", LLP, new String[] { "I", "I", "F", "I" }, 1, 2, 3, 4);
        a.moveResObj(1);
        a.invoke(0x6E, VIEW, "setLayoutParams", "V", new String[] { VLP }, viewReg, 1);
    }

    private int litColor(PxAst.UiWidget wg, String key, int def) {
        if (wg.props == null) return def;
        PxAst.Expr e = wg.props.get(key);
        if (e instanceof PxAst.LiteralExpr && ((PxAst.LiteralExpr) e).value != null) {
            return PxLiveWidgets.parseColor(String.valueOf(((PxAst.LiteralExpr) e).value), def);
        }
        return def;
    }

    private int litInt(PxAst.UiWidget wg, String key, int def) {
        if (wg.props == null) return def;
        PxAst.Expr e = wg.props.get(key);
        if (e instanceof PxAst.LiteralExpr && ((PxAst.LiteralExpr) e).value instanceof Number) {
            return ((Number) ((PxAst.LiteralExpr) e).value).intValue();
        }
        return def;
    }

    private boolean litBool(PxAst.UiWidget wg, String key, boolean def) {
        if (wg.props == null) return def;
        PxAst.Expr e = wg.props.get(key);
        if (e instanceof PxAst.LiteralExpr && ((PxAst.LiteralExpr) e).value instanceof Boolean) {
            return ((Boolean) ((PxAst.LiteralExpr) e).value).booleanValue();
        }
        return def;
    }

    private String litStr(PxAst.UiWidget wg, String key, String def) {
        if (wg.props == null) return def;
        PxAst.Expr e = wg.props.get(key);
        if (e instanceof PxAst.LiteralExpr && ((PxAst.LiteralExpr) e).value != null) {
            return String.valueOf(((PxAst.LiteralExpr) e).value).trim();
        }
        return def;
    }

    private void emitStyleFx(PxDexAssembler.DexAsm a, PxAst.UiWidget wg, int viewReg, int defRad) {
        if (wg.props == null) return;
        if (wg.props.containsKey("gradient")) {
            String gSpec = litStr(wg, "gradient", "#2563EB,#7C3AED");
            a.constStr(1, gSpec);
            a.constInt(2, Float.floatToIntBits(litInt(wg, "radius", defRad) * 3f));
            a.constInt(3, wg.props.containsKey("border") ? 3 : 0);
            a.constInt(4, litColor(wg, "border", 0xFF30363D));
            a.invoke(0x71, opsDesc, "gradBg", GD, new String[] { STR, "F", "I", "I" }, 1, 2, 3, 4);
            a.moveResObj(1);
            a.invoke(0x6E, VIEW, "setBackground", "V", new String[] { DRW }, viewReg, 1);
        }
        if (wg.props.containsKey("shadow")) {
            a.constInt(1, Float.floatToIntBits(litInt(wg, "shadow", 4) * 3f));
            a.invoke(0x6E, VIEW, "setElevation", "V", new String[] { "F" }, viewReg, 1);
        }
        if (wg.props.containsKey("opacity")) {
            PxAst.Expr oe = wg.props.get("opacity");
            if (oe instanceof PxAst.LiteralExpr && ((PxAst.LiteralExpr) oe).value instanceof Number) {
                float al = Math.max(0f, Math.min(1f, ((Number) ((PxAst.LiteralExpr) oe).value).floatValue()));
                a.constInt(1, Float.floatToIntBits(al));
                a.invoke(0x6E, VIEW, "setAlpha", "V", new String[] { "F" }, viewReg, 1);
            }
        }
        if (wg.props.containsKey("visible")) {
            PxAst.Expr ve = wg.props.get("visible");
            if (ve instanceof PxAst.LiteralExpr && Boolean.FALSE.equals(((PxAst.LiteralExpr) ve).value)) {
                a.constInt(1, 8);
                a.invoke(0x6E, VIEW, "setVisibility", "V", new String[] { "I" }, viewReg, 1);
            }
        }
    }

    private String emitClickListenerClass(List<PxAst.Stmt> body) {
        String desc = "L" + pkg.replace('.', '/') + "/MainActivity$Click" + (clickSeq++) + ";";
        PxDexAssembler.DexClassDef cls = w.addClass(desc, OBJ,
                PxDexAssembler.DexWriter.ACC_PUBLIC | PxDexAssembler.DexWriter.ACC_FINAL, OCL);
        w.addClassField(cls, "a", mainDesc, PxDexAssembler.DexWriter.ACC_PUBLIC);

        PxDexAssembler.DexAsm init = new PxDexAssembler.DexAsm(w, 3, 2);
        init.invoke(0x70, OBJ, "<init>", "V", new String[0], 1);
        init.iputObj(2, 1, desc, "a", mainDesc);
        init.retVoid();
        init.finish();
        w.addClassMethod(cls, "<init>", "V", new String[] { mainDesc },
                PxDexAssembler.DexWriter.ACC_PUBLIC | PxDexAssembler.DexWriter.ACC_CONSTRUCTOR, init.c);

        PxDexAssembler.DexAsm oc = new PxDexAssembler.DexAsm(w, 16, 2);
        cg.emitStmts(oc, body, -1, false);
        oc.igetObj(0, 14, desc, "a", mainDesc);
        oc.invoke(0x6E, mainDesc, "refreshUi", "V", new String[0], 0);
        oc.retVoid();
        oc.finish();
        w.addClassMethod(cls, "onClick", "V", new String[] { VIEW }, PxDexAssembler.DexWriter.ACC_PUBLIC, oc.c);
        return desc;
    }

    private String emitSeekBarListenerClass(List<PxAst.Stmt> body) {
        String LNG = "Ljava/lang/Long;";
        String desc = "L" + pkg.replace('.', '/') + "/MainActivity$Seek" + (seekSeq++) + ";";
        PxDexAssembler.DexClassDef cls = w.addClass(desc, OBJ,
                PxDexAssembler.DexWriter.ACC_PUBLIC | PxDexAssembler.DexWriter.ACC_FINAL, SBL);
        w.addClassField(cls, "a", mainDesc, PxDexAssembler.DexWriter.ACC_PUBLIC);

        PxDexAssembler.DexAsm init = new PxDexAssembler.DexAsm(w, 3, 2);
        init.invoke(0x70, OBJ, "<init>", "V", new String[0], 1);
        init.iputObj(2, 1, desc, "a", mainDesc);
        init.retVoid(); init.finish();
        w.addClassMethod(cls, "<init>", "V", new String[] { mainDesc },
                PxDexAssembler.DexWriter.ACC_PUBLIC | PxDexAssembler.DexWriter.ACC_CONSTRUCTOR, init.c);

        PxDexAssembler.DexAsm noop = new PxDexAssembler.DexAsm(w, 3, 2);
        noop.retVoid(); noop.finish();
        w.addClassMethod(cls, "onStartTrackingTouch", "V", new String[] { SB }, PxDexAssembler.DexWriter.ACC_PUBLIC, noop.c);

        PxDexAssembler.DexAsm noop2 = new PxDexAssembler.DexAsm(w, 3, 2);
        noop2.retVoid(); noop2.finish();
        w.addClassMethod(cls, "onStopTrackingTouch", "V", new String[] { SB }, PxDexAssembler.DexWriter.ACC_PUBLIC, noop2.c);

        PxDexAssembler.DexAsm oc = new PxDexAssembler.DexAsm(w, 16, 4);
        oc.ifZ(0x38, 15, "done");
        oc.intToLong(0, 14);
        oc.invoke(0x71, LNG, "valueOf", LNG, new String[] { "J" }, 0, 1);
        oc.moveResObj(0);
        cg.storeVar(oc, "value", 0, -1);
        cg.emitStmts(oc, body, -1, false);
        oc.igetObj(0, 12, desc, "a", mainDesc);
        oc.invoke(0x6E, mainDesc, "refreshUi", "V", new String[0], 0);
        oc.label("done");
        oc.retVoid(); oc.finish();
        w.addClassMethod(cls, "onProgressChanged", "V", new String[] { SB, "I", "Z" }, PxDexAssembler.DexWriter.ACC_PUBLIC, oc.c);
        return desc;
    }

    private String emitTextWatcherClass(String bindVar) {
        String desc = "L" + pkg.replace('.', '/') + "/MainActivity$Watch" + (watchSeq++) + ";";
        PxDexAssembler.DexClassDef cls = w.addClass(desc, OBJ,
                PxDexAssembler.DexWriter.ACC_PUBLIC | PxDexAssembler.DexWriter.ACC_FINAL, TW);
        w.addClassField(cls, "a", mainDesc, PxDexAssembler.DexWriter.ACC_PUBLIC);

        PxDexAssembler.DexAsm init = new PxDexAssembler.DexAsm(w, 3, 2);
        init.invoke(0x70, OBJ, "<init>", "V", new String[0], 1);
        init.iputObj(2, 1, desc, "a", mainDesc);
        init.retVoid(); init.finish();
        w.addClassMethod(cls, "<init>", "V", new String[] { mainDesc },
                PxDexAssembler.DexWriter.ACC_PUBLIC | PxDexAssembler.DexWriter.ACC_CONSTRUCTOR, init.c);

        PxDexAssembler.DexAsm noop = new PxDexAssembler.DexAsm(w, 5, 5);
        noop.retVoid(); noop.finish();
        w.addClassMethod(cls, "beforeTextChanged", "V", new String[] { CSQ, "I", "I", "I" }, PxDexAssembler.DexWriter.ACC_PUBLIC, noop.c);

        PxDexAssembler.DexAsm noop2 = new PxDexAssembler.DexAsm(w, 5, 5);
        noop2.retVoid(); noop2.finish();
        w.addClassMethod(cls, "onTextChanged", "V", new String[] { CSQ, "I", "I", "I" }, PxDexAssembler.DexWriter.ACC_PUBLIC, noop2.c);

        PxDexAssembler.DexAsm aft = new PxDexAssembler.DexAsm(w, 6, 2);
        aft.invoke(0x71, opsDesc, "toStr", STR, new String[] { OBJ }, 5); aft.moveResObj(0);
        aft.sgetObj(1, mainDesc, "_g", MAP);
        aft.constStr(2, bindVar);
        aft.invoke(0x6E, MAP, "get", OBJ, new String[] { OBJ }, 1, 2); aft.moveResObj(3);
        aft.invoke(0x71, opsDesc, "toStr", STR, new String[] { OBJ }, 3); aft.moveResObj(3);
        aft.invoke(0x6E, STR, "equals", "Z", new String[] { OBJ }, 0, 3); aft.moveRes(3);
        aft.ifZ(0x39, 3, "done");
        aft.invoke(0x6E, MAP, "put", OBJ, new String[] { OBJ, OBJ }, 1, 2, 0);
        aft.igetObj(0, 4, desc, "a", mainDesc);
        aft.invoke(0x6E, mainDesc, "refreshUi", "V", new String[0], 0);
        aft.label("done"); aft.retVoid(); aft.finish();
        w.addClassMethod(cls, "afterTextChanged", "V", new String[] { EDT }, PxDexAssembler.DexWriter.ACC_PUBLIC, aft.c);
        return desc;
    }

    private void compileRefreshUi(PxDexAssembler.DexClassDef mainCls) {
        PxDexAssembler.DexAsm a = new PxDexAssembler.DexAsm(w, 16, 1);
        for (int i = 0; i < boundTextExprs.size(); i++) {
            PxAst.Expr ex = boundTextExprs.get(i);
            if (ex == null) continue;
            cg.emitExpr(a, ex, 0, -1);
            a.invoke(0x71, opsDesc, "toStr", STR, new String[] { OBJ }, 0);
            a.moveResObj(0);
            a.igetObj(1, 15, mainDesc, "_tv" + i, TV);
            String skip = cg.nextLbl("sk");
            a.ifZ(0x38, 1, skip);
            a.invoke(0x6E, TV, "setText", "V", new String[] { CSQ }, 1, 0);
            a.label(skip);
        }
        for (int i = 0; i < boundInputVars.size(); i++) {
            String vn = boundInputVars.get(i);
            a.sgetObj(0, mainDesc, "_g", MAP);
            a.constStr(1, vn);
            a.invoke(0x6E, MAP, "get", OBJ, new String[] { OBJ }, 0, 1); a.moveResObj(0);
            a.invoke(0x71, opsDesc, "toStr", STR, new String[] { OBJ }, 0); a.moveResObj(0);
            a.igetObj(1, 15, mainDesc, "_et" + i, ET);
            String skip = cg.nextLbl("esk");
            a.ifZ(0x38, 1, skip);
            a.invoke(0x6E, TV, "getText", CSQ, new String[0], 1); a.moveResObj(2);
            a.invoke(0x71, opsDesc, "toStr", STR, new String[] { OBJ }, 2); a.moveResObj(2);
            a.invoke(0x6E, STR, "equals", "Z", new String[] { OBJ }, 0, 2); a.moveRes(2);
            a.ifZ(0x39, 2, skip);
            a.invoke(0x6E, TV, "setText", "V", new String[] { CSQ }, 1, 0);
            a.label(skip);
        }
        for (int i = 0; i < boundIfSlots.size(); i++) {
            BoundIfSlot slot = boundIfSlots.get(i);
            a.constInt(2, 8);
            for (int b = 0; b < slot.branchCount; b++) {
                a.igetObj(1, 15, mainDesc, "_if_" + slot.id + "_" + b, LL);
                String sk = cg.nextLbl("ig"); a.ifZ(0x38, 1, sk);
                a.invoke(0x6E, VIEW, "setVisibility", "V", new String[] { "I" }, 1, 2);
                a.label(sk);
            }
            String lEnd = cg.nextLbl("ife");
            for (int b = 0; b < slot.uif.branches.size(); b++) {
                String lNx = cg.nextLbl("ifn");
                cg.emitExpr(a, slot.uif.branches.get(b).condition, 0, -1);
                a.invoke(0x71, opsDesc, "toBool", "Z", new String[] { OBJ }, 0); a.moveRes(0);
                a.ifZ(0x38, 0, lNx);
                a.igetObj(1, 15, mainDesc, "_if_" + slot.id + "_" + b, LL);
                a.constInt(2, 0); a.invoke(0x6E, VIEW, "setVisibility", "V", new String[] { "I" }, 1, 2);
                a.gotoLabel(lEnd); a.label(lNx);
            }
            if (slot.uif.elseBranch != null) {
                a.igetObj(1, 15, mainDesc, "_if_" + slot.id + "_" + slot.uif.branches.size(), LL);
                a.constInt(2, 0); a.invoke(0x6E, VIEW, "setVisibility", "V", new String[] { "I" }, 1, 2);
            }
            a.label(lEnd);
        }
        for (int i = 0; i < boundForSlots.size(); i++) {
            BoundForSlot slot = boundForSlots.get(i);
            a.igetObj(0, 15, mainDesc, "_for" + slot.id, LL);
            a.invoke(0x6E, mainDesc, "renderFor_" + slot.id, "V", new String[] { LL }, 15, 0);
        }
        a.retVoid();
        a.finish();
        w.addClassMethod(mainCls, "refreshUi", "V", new String[0], PxDexAssembler.DexWriter.ACC_PUBLIC, a.c);
    }

    private void compileGoScreen(PxDexAssembler.DexClassDef mainCls) {
        PxDexAssembler.DexAsm a = new PxDexAssembler.DexAsm(w, 7, 2);
        a.invoke(0x71, opsDesc, "toStr", STR, new String[] { OBJ }, 6);
        a.moveResObj(0);
        a.igetObj(1, 5, mainDesc, "_scrs", MAP);
        a.ifZ(0x38, 1, "done");
        a.invoke(0x6E, MAP, "get", OBJ, new String[] { OBJ }, 1, 0);
        a.moveResObj(2);
        a.ifZ(0x38, 2, "done");
        a.checkCast(2, VIEW);
        a.igetObj(3, 5, mainDesc, "_cur", STR);
        a.ifZ(0x38, 3, "noPush");
        a.invoke(0x6E, STR, "equals", "Z", new String[] { OBJ }, 3, 0); a.moveRes(4);
        a.ifZ(0x39, 4, "noPush");
        a.igetObj(4, 5, mainDesc, "_hist", AL); a.ifZ(0x38, 4, "noPush");
        a.invoke(0x6E, AL, "add", "Z", new String[] { OBJ }, 4, 3);
        a.label("noPush");
        a.iputObj(0, 5, mainDesc, "_cur", STR);
        a.invoke(0x6E, ACT, "setContentView", "V", new String[] { VIEW }, 5, 2);
        a.invoke(0x6E, mainDesc, "refreshUi", "V", new String[0], 5);
        a.label("done");
        a.retVoid();
        a.finish();
        w.addClassMethod(mainCls, "goScreen", "V", new String[] { OBJ }, PxDexAssembler.DexWriter.ACC_PUBLIC, a.c);

        PxDexAssembler.DexAsm gb = new PxDexAssembler.DexAsm(w, 6, 1);
        gb.igetObj(0, 5, mainDesc, "_hist", AL); gb.ifZ(0x38, 0, "retF");
        gb.invoke(0x6E, AL, "size", "I", new String[0], 0); gb.moveRes(1); gb.ifZ(0x3D, 1, "retF");
        gb.addIntLit8(1, 1, -1);
        gb.invoke(0x6E, AL, "remove", OBJ, new String[] { "I" }, 0, 1); gb.moveResObj(2);
        gb.checkCast(2, STR);
        gb.igetObj(3, 5, mainDesc, "_scrs", MAP); gb.ifZ(0x38, 3, "retF");
        gb.invoke(0x6E, MAP, "get", OBJ, new String[] { OBJ }, 3, 2); gb.moveResObj(4); gb.ifZ(0x38, 4, "retF");
        gb.checkCast(4, VIEW);
        gb.iputObj(2, 5, mainDesc, "_cur", STR);
        gb.invoke(0x6E, ACT, "setContentView", "V", new String[] { VIEW }, 5, 4);
        gb.invoke(0x6E, mainDesc, "refreshUi", "V", new String[0], 5);
        gb.constInt(0, 1); gb.retInt(0);
        gb.label("retF"); gb.constInt(0, 0); gb.retInt(0);
        gb.finish();
        w.addClassMethod(mainCls, "goBack", "Z", new String[0], PxDexAssembler.DexWriter.ACC_PUBLIC, gb.c);

        PxDexAssembler.DexAsm bp = new PxDexAssembler.DexAsm(w, 2, 1);
        bp.invoke(0x6E, mainDesc, "goBack", "Z", new String[0], 1); bp.moveRes(0);
        bp.ifZ(0x39, 0, "done");
        bp.invoke(0x6F, ACT, "onBackPressed", "V", new String[0], 1);
        bp.label("done"); bp.retVoid(); bp.finish();
        w.addClassMethod(mainCls, "onBackPressed", "V", new String[0], PxDexAssembler.DexWriter.ACC_PUBLIC, bp.c);

        PxDexAssembler.DexAsm cs = new PxDexAssembler.DexAsm(w, 2, 1);
        cs.igetObj(0, 1, mainDesc, "_cur", STR); cs.ifZ(0x39, 0, "ok"); cs.constStr(0, "");
        cs.label("ok"); cs.retObj(0); cs.finish();
        w.addClassMethod(mainCls, "curScreen", STR, new String[0], PxDexAssembler.DexWriter.ACC_PUBLIC, cs.c);
    }

    private List<String> classChainKeys(String startKey) {
        List<String> chain = new ArrayList<String>();
        java.util.Set<String> seen = new java.util.HashSet<String>();
        String cur = startKey;
        while (cur != null && classMap.containsKey(cur) && seen.add(cur)) {
            chain.add(0, cur);
            PxAst.ClassDecl c = classMap.get(cur);
            cur = cg.resolveSuperKey(cg.getClassOwner(cur), c.superClass);
        }
        return chain;
    }

    private void compileClass(PxDexAssembler.DexClassDef mainCls, String qClsName, PxAst.ClassDecl cls) {
        String LHM = "Ljava/util/LinkedHashMap;";
        String cId = PxProjectCompiler.safeJavaId(qClsName);
        int PUB_ST = PxDexAssembler.DexWriter.ACC_PUBLIC | PxDexAssembler.DexWriter.ACC_STATIC;
        cg.setActiveSuperClass(cg.resolveSuperKey(cg.getClassOwner(qClsName), cls.superClass));
        for (PxAst.FunctionDecl m : cls.methods) {
            PxDexAssembler.DexAsm ma = new PxDexAssembler.DexAsm(w, 16, 2);
            ma.newInstance(12, MAP); ma.invoke(0x70, MAP, "<init>", "V", new String[0], 12);
            ma.constStr(0, "this"); ma.invoke(0x6E, MAP, "put", OBJ, new String[] { OBJ, OBJ }, 12, 0, 14);
            for (int i = 0; i < m.params.size(); i++) {
                PxAst.Param p = m.params.get(i);
                String lD = cg.nextLbl("md"), lS = cg.nextLbl("ms");
                ma.ifZ(0x38, 15, lD); ma.arrayLen(2, 15); ma.constInt(0, i); ma.ifLe(2, 0, lD);
                ma.agetObj(1, 15, 0); ma.gotoLabel(lS);
                ma.label(lD); if (p.defaultValue != null) cg.emitExpr(ma, p.defaultValue, 1, 12); else ma.constInt(1, 0);
                ma.label(lS); ma.constStr(0, p.name); ma.invoke(0x6E, MAP, "put", OBJ, new String[] { OBJ, OBJ }, 12, 0, 1);
            }
            cg.emitStmts(ma, m.body, 12, true);
            ma.constInt(0, 0); ma.retObj(0); ma.finish();
            w.addClassMethod(mainCls, "pxMeth_" + cId + "_" + PxProjectCompiler.safeJavaId(m.name), OBJ, new String[] { OBJ, "[" + OBJ }, PUB_ST, ma.c);
        }
        cg.setActiveSuperClass(null);

        List<String> chainKeys = classChainKeys(qClsName);
        List<PxAst.FieldDecl> allFields = new ArrayList<PxAst.FieldDecl>();
        String initOwnerId = null;
        for (int i = 0; i < chainKeys.size(); i++) {
            String ck = chainKeys.get(i);
            PxAst.ClassDecl c = classMap.get(ck);
            allFields.addAll(c.fields);
            for (PxAst.FunctionDecl m : c.methods) {
                if ("init".equals(m.name)) initOwnerId = PxProjectCompiler.safeJavaId(ck);
            }
        }

        PxDexAssembler.DexAsm a = new PxDexAssembler.DexAsm(w, 16, 1);
        a.newInstance(12, LHM); a.invoke(0x70, LHM, "<init>", "V", new String[0], 12);
        a.constStr(0, "__cls"); a.constStr(1, cls.name);
        a.invoke(0x6E, LHM, "put", OBJ, new String[] { OBJ, OBJ }, 12, 0, 1);
        a.constStr(0, "__ckey"); a.constStr(1, qClsName);
        a.invoke(0x6E, LHM, "put", OBJ, new String[] { OBJ, OBJ }, 12, 0, 1);
        for (int i = 0; i < allFields.size(); i++) {
            PxAst.FieldDecl f = allFields.get(i);
            if (f.defaultValue != null) cg.emitExpr(a, f.defaultValue, 1, -1); else a.constInt(1, 0);
            a.constStr(0, f.name); a.invoke(0x6E, LHM, "put", OBJ, new String[] { OBJ, OBJ }, 12, 0, 1);
        }
        if (initOwnerId != null) {
            a.invoke(0x71, mainDesc, "pxMeth_" + initOwnerId + "_init", OBJ, new String[] { OBJ, "[" + OBJ }, 12, 15);
        } else {
            for (int i = 0; i < allFields.size(); i++) {
                String sk = cg.nextLbl("fs");
                a.ifZ(0x38, 15, sk); a.arrayLen(2, 15); a.constInt(0, i); a.ifLe(2, 0, sk);
                a.agetObj(1, 15, 0); a.constStr(0, allFields.get(i).name);
                a.invoke(0x6E, LHM, "put", OBJ, new String[] { OBJ, OBJ }, 12, 0, 1);
                a.label(sk);
            }
        }
        a.retObj(12); a.finish();
        w.addClassMethod(mainCls, "pxNew_" + cId, OBJ, new String[] { "[" + OBJ }, PUB_ST, a.c);
    }

    private void compilePxCallM(PxDexAssembler.DexClassDef mainCls) {
        String JMAP = "Ljava/util/Map;";
        PxDexAssembler.DexAsm a = new PxDexAssembler.DexAsm(w, 8, 3);
        if (!classMap.isEmpty()) {
            a.ifZ(0x38, 5, "fb"); a.instanceOf(0, 5, JMAP); a.ifZ(0x38, 0, "fb");
            a.checkCast(5, JMAP); a.constStr(0, "__ckey");
            a.invoke(0x72, JMAP, "get", OBJ, new String[] { OBJ }, 5, 0); a.moveResObj(1);
            a.ifZ(0x39, 1, "ckOk");
            a.constStr(0, "__cls");
            a.invoke(0x72, JMAP, "get", OBJ, new String[] { OBJ }, 5, 0); a.moveResObj(1);
            a.ifZ(0x38, 1, "fb");
            a.label("ckOk");
            a.constStr(0, "toMap"); a.invoke(0x6E, STR, "equals", "Z", new String[] { OBJ }, 0, 6);
            a.moveRes(0); a.ifZ(0x38, 0, "clsDisp");
            a.retObj(5);
            a.label("clsDisp");
            for (String qKey : classMap.keySet()) {
                String nC = cg.nextLbl("nc");
                a.constStr(0, qKey); a.invoke(0x6E, STR, "equals", "Z", new String[] { OBJ }, 0, 1);
                a.moveRes(0); a.ifZ(0x38, 0, nC);
                List<String> chainKeys = classChainKeys(qKey);
                java.util.Set<String> emitted = new java.util.HashSet<String>();
                for (int ci = chainKeys.size() - 1; ci >= 0; ci--) {
                    String oKey = chainKeys.get(ci);
                    PxAst.ClassDecl owner = classMap.get(oKey);
                    String oId = PxProjectCompiler.safeJavaId(oKey);
                    for (PxAst.FunctionDecl m : owner.methods) {
                        if (!emitted.add(m.name)) continue;
                        String nM = cg.nextLbl("nm");
                        a.constStr(0, m.name); a.invoke(0x6E, STR, "equals", "Z", new String[] { OBJ }, 0, 6);
                        a.moveRes(0); a.ifZ(0x38, 0, nM);
                        a.invoke(0x71, mainDesc, "pxMeth_" + oId + "_" + PxProjectCompiler.safeJavaId(m.name), OBJ, new String[] { OBJ, "[" + OBJ }, 5, 7);
                        a.moveResObj(0); a.retObj(0); a.label(nM);
                    }
                }
                a.label(nC);
            }
        }
        a.label("fb");
        a.ifZ(0x38, 5, "opM");
        a.instanceOf(0, 5, "Ljava/util/List;"); a.ifZ(0x38, 0, "opM");
        a.constStr(0, "map"); a.invoke(0x6E, STR, "equals", "Z", new String[] { OBJ }, 0, 6); a.moveRes(0); a.ifZ(0x39, 0, "doHof");
        a.constStr(0, "filter"); a.invoke(0x6E, STR, "equals", "Z", new String[] { OBJ }, 0, 6); a.moveRes(0); a.ifZ(0x38, 0, "opM");
        a.label("doHof");
        a.invoke(0x71, mainDesc, "pxListHof", OBJ, new String[] { OBJ, STR, "[" + OBJ }, 5, 6, 7);
        a.moveResObj(0); a.retObj(0);
        a.label("opM");
        a.invoke(0x71, opsDesc, "callM", OBJ, new String[] { OBJ, STR, "[" + OBJ }, 5, 6, 7);
        a.moveResObj(0); a.retObj(0); a.finish();
        w.addClassMethod(mainCls, "pxCallM", OBJ, new String[] { OBJ, STR, "[" + OBJ },
                PxDexAssembler.DexWriter.ACC_PUBLIC | PxDexAssembler.DexWriter.ACC_STATIC, a.c);

        PxDexAssembler.DexAsm h = new PxDexAssembler.DexAsm(w, 11, 3);
        h.checkCast(8, "Ljava/util/List;");
        h.newInstance(0, AL); h.invoke(0x70, AL, "<init>", "V", new String[0], 0);
        h.ifZ(0x38, 10, "done"); h.arrayLen(1, 10); h.ifZ(0x3D, 1, "done");
        h.constInt(1, 0); h.agetObj(2, 10, 1);
        h.constStr(1, "filter"); h.invoke(0x6E, STR, "equals", "Z", new String[] { OBJ }, 1, 9); h.moveRes(3);
        h.invoke(0x72, "Ljava/util/List;", "size", "I", new String[0], 8); h.moveRes(4);
        h.constInt(5, 0);
        h.label("lp"); h.ifGe(5, 4, "done");
        h.invoke(0x72, "Ljava/util/List;", "get", OBJ, new String[] { "I" }, 8, 5); h.moveResObj(6);
        h.constInt(1, 1); h.newArray(7, 1, "[" + OBJ); h.constInt(1, 0); h.aputObj(6, 7, 1);
        h.invoke(0x71, mainDesc, "pxCallFn", OBJ, new String[] { OBJ, "[" + OBJ }, 2, 7); h.moveResObj(7);
        h.ifZ(0x39, 3, "doFilt");
        h.invoke(0x6E, AL, "add", "Z", new String[] { OBJ }, 0, 7); h.gotoLabel("nx");
        h.label("doFilt");
        h.invoke(0x71, opsDesc, "toBool", "Z", new String[] { OBJ }, 7); h.moveRes(1);
        h.ifZ(0x38, 1, "nx");
        h.invoke(0x6E, AL, "add", "Z", new String[] { OBJ }, 0, 6);
        h.label("nx"); h.addIntLit8(5, 5, 1); h.gotoLabel("lp");
        h.label("done"); h.retObj(0); h.finish();
        w.addClassMethod(mainCls, "pxListHof", OBJ, new String[] { OBJ, STR, "[" + OBJ },
                PxDexAssembler.DexWriter.ACC_PUBLIC | PxDexAssembler.DexWriter.ACC_STATIC, h.c);
    }

    private void compileLambdas(PxDexAssembler.DexClassDef mainCls) {
        int PUB_ST = PxDexAssembler.DexWriter.ACC_PUBLIC | PxDexAssembler.DexWriter.ACC_STATIC;
        String JMAP = "Ljava/util/Map;";
        List<PxAst.LambdaExpr> lams = cg.getLambdas();
        for (int idx = 0; idx < lams.size(); idx++) {
            cg.setCurrentModule(cg.getLambdaOwner(idx));
            PxAst.LambdaExpr lm = lams.get(idx);
            PxDexAssembler.DexAsm a = new PxDexAssembler.DexAsm(w, 16, 2);
            a.newInstance(12, MAP); a.invoke(0x70, MAP, "<init>", "V", new String[0], 12);
            String lNoCap = cg.nextLbl("ncap");
            a.ifZ(0x38, 14, lNoCap);
            a.invoke(0x6E, MAP, "putAll", "V", new String[] { JMAP }, 12, 14);
            a.label(lNoCap);
            for (int i = 0; i < lm.params.size(); i++) {
                PxAst.Param p = lm.params.get(i);
                String lD = cg.nextLbl("ld"), lS = cg.nextLbl("ls");
                a.ifZ(0x38, 15, lD); a.arrayLen(2, 15); a.constInt(0, i); a.ifLe(2, 0, lD);
                a.agetObj(1, 15, 0); a.gotoLabel(lS);
                a.label(lD); if (p.defaultValue != null) cg.emitExpr(a, p.defaultValue, 1, 12); else a.constInt(1, 0);
                a.label(lS); a.constStr(0, p.name); a.invoke(0x6E, MAP, "put", OBJ, new String[] { OBJ, OBJ }, 12, 0, 1);
            }
            if (lm.exprBody != null) {
                cg.emitExpr(a, lm.exprBody, 0, 12);
                a.retObj(0);
            } else {
                cg.emitStmts(a, lm.blockBody, 12, true);
                a.constInt(0, 0);
                a.retObj(0);
            }
            a.finish();
            w.addClassMethod(mainCls, "pxLam_" + idx, OBJ, new String[] { MAP, "[" + OBJ }, PUB_ST, a.c);
        }
    }

    private void compilePxCallFn(PxDexAssembler.DexClassDef mainCls) {
        String JMAP = "Ljava/util/Map;";
        int PUB_ST = PxDexAssembler.DexWriter.ACC_PUBLIC | PxDexAssembler.DexWriter.ACC_STATIC;
        PxDexAssembler.DexAsm a = new PxDexAssembler.DexAsm(w, 8, 2);
        a.ifZ(0x38, 6, "rNull");
        a.instanceOf(0, 6, JMAP); a.ifZ(0x38, 0, "tryStr");
        a.checkCast(6, JMAP);
        a.constStr(0, "__fn");
        a.invoke(0x72, JMAP, "get", OBJ, new String[] { OBJ }, 6, 0); a.moveResObj(1);
        a.ifZ(0x38, 1, "rNull");
        a.constStr(0, "__cap");
        a.invoke(0x72, JMAP, "get", OBJ, new String[] { OBJ }, 6, 0); a.moveResObj(2);
        a.checkCast(2, MAP);
        int lamCount = cg.getLambdas().size();
        for (int i = 0; i < lamCount; i++) {
            String nL = cg.nextLbl("nl");
            a.constStr(0, "__lam_" + i);
            a.invoke(0x6E, STR, "equals", "Z", new String[] { OBJ }, 0, 1); a.moveRes(0);
            a.ifZ(0x38, 0, nL);
            a.invoke(0x71, mainDesc, "pxLam_" + i, OBJ, new String[] { MAP, "[" + OBJ }, 2, 7);
            a.moveResObj(0); a.retObj(0);
            a.label(nL);
        }
        a.label("tryStr");
        a.instanceOf(0, 6, STR); a.ifZ(0x38, 0, "rNull");
        for (String fnName : fnMap.keySet()) {
            String nF = cg.nextLbl("nf");
            a.constStr(0, fnName);
            a.invoke(0x6E, STR, "equals", "Z", new String[] { OBJ }, 0, 6); a.moveRes(0);
            a.ifZ(0x38, 0, nF);
            a.invoke(0x71, mainDesc, "pxFn_" + PxProjectCompiler.safeJavaId(fnName), OBJ, new String[] { "[" + OBJ }, 7);
            a.moveResObj(0); a.retObj(0);
            a.label(nF);
        }
        a.label("rNull");
        a.constInt(0, 0); a.retObj(0); a.finish();
        w.addClassMethod(mainCls, "pxCallFn", OBJ, new String[] { OBJ, "[" + OBJ }, PUB_ST, a.c);
    }

    private void compileAsyncSupport(PxDexAssembler.DexClassDef mainCls) {
        String RUN = "Ljava/lang/Runnable;", THD = "Ljava/lang/Thread;", THR = "Ljava/lang/Throwable;";
        String ad = "L" + pkg.replace('.', '/') + "/MainActivity$AsyncRun;";

        PxDexAssembler.DexAsm rm = new PxDexAssembler.DexAsm(w, 2, 1);
        rm.invoke(0x6E, mainDesc, "refreshUi", "V", new String[0], 1);
        rm.retVoid(); rm.finish();
        w.addClassMethod(mainCls, "run", "V", new String[0], PxDexAssembler.DexWriter.ACC_PUBLIC, rm.c);

        PxDexAssembler.DexClassDef ac = w.addClass(ad, OBJ,
                PxDexAssembler.DexWriter.ACC_PUBLIC | PxDexAssembler.DexWriter.ACC_FINAL, RUN);
        w.addClassField(ac, "a", mainDesc, PxDexAssembler.DexWriter.ACC_PUBLIC);
        w.addClassField(ac, "fn", STR, PxDexAssembler.DexWriter.ACC_PUBLIC);
        w.addClassField(ac, "arg", OBJ, PxDexAssembler.DexWriter.ACC_PUBLIC);

        PxDexAssembler.DexAsm ci = new PxDexAssembler.DexAsm(w, 5, 4);
        ci.invoke(0x70, OBJ, "<init>", "V", new String[0], 1);
        ci.iputObj(2, 1, ad, "a", mainDesc);
        ci.iputObj(3, 1, ad, "fn", STR);
        ci.iputObj(4, 1, ad, "arg", OBJ);
        ci.retVoid(); ci.finish();
        w.addClassMethod(ac, "<init>", "V", new String[] { mainDesc, STR, OBJ },
                PxDexAssembler.DexWriter.ACC_PUBLIC | PxDexAssembler.DexWriter.ACC_CONSTRUCTOR, ci.c);

        PxDexAssembler.DexAsm ar = new PxDexAssembler.DexAsm(w, 5, 1);
        int ts = ar.c.pos();
        ar.igetObj(0, 4, ad, "a", mainDesc);
        ar.igetObj(1, 4, ad, "fn", STR);
        ar.igetObj(2, 4, ad, "arg", OBJ);
        ar.invoke(0x6E, mainDesc, "dispatchAsync", "V", new String[] { STR, OBJ }, 0, 1, 2);
        ar.invoke(0x6E, ACT, "runOnUiThread", "V", new String[] { RUN }, 0, 0);
        int te = ar.c.pos(); ar.retVoid(); int th = ar.c.pos(); ar.moveExc(0); ar.retVoid();
        ar.addTry(ts, te, THR, th); ar.finish();
        w.addClassMethod(ac, "run", "V", new String[0], PxDexAssembler.DexWriter.ACC_PUBLIC, ar.c);

        PxDexAssembler.DexAsm sa = new PxDexAssembler.DexAsm(w, 6, 3);
        sa.invoke(0x71, opsDesc, "toStr", STR, new String[] { OBJ }, 4); sa.moveResObj(0);
        sa.newInstance(1, ad);
        sa.invoke(0x70, ad, "<init>", "V", new String[] { mainDesc, STR, OBJ }, 1, 3, 0, 5);
        sa.newInstance(2, THD);
        sa.invoke(0x70, THD, "<init>", "V", new String[] { RUN }, 2, 1);
        sa.invoke(0x6E, THD, "start", "V", new String[0], 2);
        sa.retVoid(); sa.finish();
        w.addClassMethod(mainCls, "startAsync", "V", new String[] { OBJ, OBJ }, PxDexAssembler.DexWriter.ACC_PUBLIC, sa.c);

        PxDexAssembler.DexAsm da = new PxDexAssembler.DexAsm(w, 6, 3);
        da.ifZ(0x38, 5, "noArg");
        da.constInt(1, 1); da.newArray(2, 1, "[" + OBJ); da.constInt(1, 0); da.aputObj(5, 2, 1);
        da.gotoLabel("disp");
        da.label("noArg");
        da.constInt(1, 0); da.newArray(2, 1, "[" + OBJ);
        da.label("disp");
        for (String fnName : fnMap.keySet()) {
            String nL = cg.nextLbl("an");
            da.constStr(0, fnName);
            da.invoke(0x6E, STR, "equals", "Z", new String[] { OBJ }, 0, 4); da.moveRes(0);
            da.ifZ(0x38, 0, nL);
            da.invoke(0x71, mainDesc, "pxFn_" + PxProjectCompiler.safeJavaId(fnName), OBJ, new String[] { "[" + OBJ }, 2);
            da.retVoid(); da.label(nL);
        }
        da.retVoid(); da.finish();
        w.addClassMethod(mainCls, "dispatchAsync", "V", new String[] { STR, OBJ }, PxDexAssembler.DexWriter.ACC_PUBLIC, da.c);
        String HDL = "Landroid/os/Handler;", LPR = "Landroid/os/Looper;";
        PxDexAssembler.DexAsm ta = new PxDexAssembler.DexAsm(w, 8, 3);
        ta.invoke(0x71, opsDesc, "toLong", "J", new String[] { OBJ }, 6); ta.moveResWide(0);
        ta.invoke(0x71, opsDesc, "toStr", STR, new String[] { OBJ }, 7); ta.moveResObj(2);
        ta.constInt(4, 0);
        ta.newInstance(3, ad);
        ta.invoke(0x70, ad, "<init>", "V", new String[] { mainDesc, STR, OBJ }, 3, 5, 2, 4);
        ta.invoke(0x71, LPR, "getMainLooper", LPR, new String[0]); ta.moveResObj(4);
        ta.newInstance(2, HDL); ta.invoke(0x70, HDL, "<init>", "V", new String[] { LPR }, 2, 4);
        ta.invoke(0x6E, HDL, "postDelayed", "Z", new String[] { RUN, "J" }, 2, 3, 0, 1);
        ta.retVoid(); ta.finish();
        w.addClassMethod(mainCls, "startAfter", "V", new String[] { OBJ, OBJ }, PxDexAssembler.DexWriter.ACC_PUBLIC, ta.c);
    }

    private void emitPxServiceClass() {
        String SVC = "Landroid/app/Service;", INTN = "Landroid/content/Intent;", IBN = "Landroid/os/IBinder;";
        PxDexAssembler.DexClassDef cls = w.addClass(svcDesc, SVC, PxDexAssembler.DexWriter.ACC_PUBLIC);
        PxDexAssembler.DexAsm init = new PxDexAssembler.DexAsm(w, 2, 1);
        init.invoke(0x70, SVC, "<init>", "V", new String[0], 1);
        init.retVoid(); init.finish();
        w.addClassMethod(cls, "<init>", "V", new String[0],
                PxDexAssembler.DexWriter.ACC_PUBLIC | PxDexAssembler.DexWriter.ACC_CONSTRUCTOR, init.c);

        PxDexAssembler.DexAsm ob = new PxDexAssembler.DexAsm(w, 3, 2);
        ob.constInt(0, 0); ob.retObj(0); ob.finish();
        w.addClassMethod(cls, "onBind", IBN, new String[] { INTN }, PxDexAssembler.DexWriter.ACC_PUBLIC, ob.c);

        PxDexAssembler.DexAsm osc = new PxDexAssembler.DexAsm(w, 5, 4);
        osc.constInt(0, 1); osc.retInt(0); osc.finish();
        w.addClassMethod(cls, "onStartCommand", "I", new String[] { INTN, "I", "I" }, PxDexAssembler.DexWriter.ACC_PUBLIC, osc.c);
    }

    private String dexNativeType(String t) {
        if ("dec".equals(t) || "double".equals(t)) return "D";
        if ("flag".equals(t) || "bool".equals(t)) return "Z";
        if ("text".equals(t) || "string".equals(t)) return STR;
        if ("void".equals(t)) return "V";
        return "J";
    }

    private void emitPxNativeClassIfAny() {
        Map<String, PxAst.FunctionDecl> nats = new LinkedHashMap<String, PxAst.FunctionDecl>();
        for (Map.Entry<String, PxAst.FunctionDecl> fe : fnMap.entrySet()) {
            PxAst.FunctionDecl fn = fe.getValue();
            if (fn.isNative && fn.params.size() <= 4) nats.put(fe.getKey(), fn);
        }
        if (nats.isEmpty()) return;
        hasNativeBridge = true;
        int PUB_ST = PxDexAssembler.DexWriter.ACC_PUBLIC | PxDexAssembler.DexWriter.ACC_STATIC;
        PxDexAssembler.DexClassDef cls = w.addClass(natDesc, OBJ, PxDexAssembler.DexWriter.ACC_PUBLIC | PxDexAssembler.DexWriter.ACC_FINAL);
        w.addClassField(cls, "_loaded", "Z", PUB_ST);

        PxDexAssembler.DexAsm cl = new PxDexAssembler.DexAsm(w, 3, 0);
        int ts = cl.c.pos();
        cl.constStr(0, "px_native");
        cl.invoke(0x71, "Ljava/lang/System;", "loadLibrary", "V", new String[] { STR }, 0);
        cl.constInt(0, 1);
        cl.sputBool(0, natDesc, "_loaded");
        int te = cl.c.pos(); cl.retVoid(); int th = cl.c.pos(); cl.moveExc(0); cl.retVoid();
        cl.addTry(ts, te, "Ljava/lang/Throwable;", th);
        cl.finish();
        w.addClassMethod(cls, "<clinit>", "V", new String[0], PUB_ST | PxDexAssembler.DexWriter.ACC_CONSTRUCTOR, cl.c);

        for (Map.Entry<String, PxAst.FunctionDecl> ne : nats.entrySet()) {
            PxAst.FunctionDecl fn = ne.getValue();
            String[] pts = new String[fn.params.size()];
            for (int i = 0; i < fn.params.size(); i++) pts[i] = dexNativeType(fn.params.get(i).typeName);
            w.addClassMethod(cls, PxProjectCompiler.safeJavaId(ne.getKey()), dexNativeType(fn.returnType), pts,
                    PUB_ST | PxDexAssembler.DexWriter.ACC_NATIVE, null);
        }
    }

    private void emitNativeFastPath(PxDexAssembler.DexAsm a, String qFnName, PxAst.FunctionDecl fn) {
        String LNG = "Ljava/lang/Long;", DBL = "Ljava/lang/Double;", BOOL = "Ljava/lang/Boolean;";
        String lFall = cg.nextLbl("nfall");
        a.sgetBool(0, natDesc, "_loaded");
        a.ifZ(0x38, 0, lFall);
        int n = fn.params.size();
        String[] pts = new String[n];
        int slot = 0;
        for (int i = 0; i < n; i++) {
            String pt = dexNativeType(fn.params.get(i).typeName);
            pts[i] = pt;
            a.constStr(9, fn.params.get(i).name);
            a.invoke(0x6E, MAP, "get", OBJ, new String[] { OBJ }, 12, 9); a.moveResObj(9);
            if ("D".equals(pt)) {
                a.invoke(0x71, opsDesc, "toDouble", "D", new String[] { OBJ }, 9); a.moveResWide(slot);
                slot += 2;
            } else if ("Z".equals(pt)) {
                a.invoke(0x71, opsDesc, "toBool", "Z", new String[] { OBJ }, 9); a.moveRes(slot);
                slot += 1;
            } else if (STR.equals(pt)) {
                a.invoke(0x71, opsDesc, "toStr", STR, new String[] { OBJ }, 9); a.moveResObj(slot);
                slot += 1;
            } else {
                a.invoke(0x71, opsDesc, "toLong", "J", new String[] { OBJ }, 9); a.moveResWide(slot);
                slot += 2;
            }
        }
        String retT = dexNativeType(fn.returnType);
        a.invokeRange(0x77, natDesc, PxProjectCompiler.safeJavaId(qFnName), retT, pts, 0, slot);
        if ("V".equals(retT)) {
            a.constInt(0, 0); a.retObj(0);
        } else if ("D".equals(retT)) {
            a.moveResWide(0);
            a.invoke(0x71, DBL, "valueOf", DBL, new String[] { "D" }, 0, 1); a.moveResObj(0); a.retObj(0);
        } else if ("Z".equals(retT)) {
            a.moveRes(0);
            a.invoke(0x71, BOOL, "valueOf", BOOL, new String[] { "Z" }, 0); a.moveResObj(0); a.retObj(0);
        } else if (STR.equals(retT)) {
            a.moveResObj(0); a.retObj(0);
        } else {
            a.moveResWide(0);
            a.invoke(0x71, LNG, "valueOf", LNG, new String[] { "J" }, 0, 1); a.moveResObj(0); a.retObj(0);
        }
        a.label(lFall);
    }
}