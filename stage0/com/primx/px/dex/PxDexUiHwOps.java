package com.primx.px.dex;

final class PxDexUiHwOps {

    private PxDexUiHwOps() {}

    public static void emitUiHwOps(PxDexAssembler.DexWriter w, PxDexAssembler.DexClassDef ops, String opsDesc) {
        final int PUB_ST = PxDexAssembler.DexWriter.ACC_PUBLIC | PxDexAssembler.DexWriter.ACC_STATIC;
        final String OBJ = "Ljava/lang/Object;", STR = "Ljava/lang/String;", CSQ = "Ljava/lang/CharSequence;";
        final String CTX = "Landroid/content/Context;", THR = "Ljava/lang/Throwable;";
        final String INTN = "Landroid/content/Intent;", URI = "Landroid/net/Uri;";
        final String CBM = "Landroid/content/ClipboardManager;", CD = "Landroid/content/ClipData;", CDI = "Landroid/content/ClipData$Item;";
        final String ADB = "Landroid/app/AlertDialog$Builder;", AD = "Landroid/app/AlertDialog;", DOCL = "Landroid/content/DialogInterface$OnClickListener;";
        final String IV = "Landroid/widget/ImageView;", BMP = "Landroid/graphics/Bitmap;", BMPC = "Landroid/graphics/Bitmap$Config;";
        final String BMPF = "Landroid/graphics/BitmapFactory;", CNV = "Landroid/graphics/Canvas;", PNT = "Landroid/graphics/Paint;";
        final String WV = "Landroid/webkit/WebView;", WVS = "Landroid/webkit/WebSettings;", WVC = "Landroid/webkit/WebViewClient;";
        final String VV = "Landroid/widget/VideoView;", VG = "Landroid/view/ViewGroup;", VIEW = "Landroid/view/View;";
        final String LL = "Landroid/widget/LinearLayout;", AL = "Ljava/util/ArrayList;";
        final String VLP = "Landroid/view/ViewGroup$LayoutParams;", LLP = "Landroid/widget/LinearLayout$LayoutParams;";
        final String MLP = "Landroid/view/ViewGroup$MarginLayoutParams;", FLP = "Landroid/widget/FrameLayout$LayoutParams;";

        w.addClassField(ops, "_cvBmp", BMP, PUB_ST);
        w.addClassField(ops, "_cvCnv", CNV, PUB_ST);
        w.addClassField(ops, "_cvIv", IV, PUB_ST);
        w.addClassField(ops, "_cvPnt", PNT, PUB_ST);

        // hwOp(Context, int op, Object arg) -> String (0=copy, 1=paste, 2=share, 3=openUrl)
        PxDexAssembler.DexAsm a = new PxDexAssembler.DexAsm(w, 9, 3);
        a.ifZ(0x38, 6, "emp");
        int ts = a.c.pos();
        a.invoke(0x71, opsDesc, "toStr", STR, new String[] { OBJ }, 8); a.moveResObj(0);
        a.constInt(1, 0); a.ifEq(7, 1, "cp");
        a.constInt(1, 1); a.ifEq(7, 1, "ps");
        a.constInt(1, 2); a.ifEq(7, 1, "sh");
        // op 3: openUrl
        a.invoke(0x6E, STR, "trim", STR, new String[0], 0); a.moveResObj(0);
        a.invoke(0x71, URI, "parse", URI, new String[] { STR }, 0); a.moveResObj(1);
        a.constStr(2, "android.intent.action.VIEW");
        a.newInstance(3, INTN); a.invoke(0x70, INTN, "<init>", "V", new String[] { STR, URI }, 3, 2, 1);
        a.invoke(0x6E, CTX, "startActivity", "V", new String[] { INTN }, 6, 3);
        a.constStr(0, "true"); a.retObj(0);
        a.label("cp");
        a.constStr(1, "clipboard"); a.invoke(0x6E, CTX, "getSystemService", OBJ, new String[] { STR }, 6, 1); a.moveResObj(1);
        a.ifZ(0x38, 1, "emp"); a.checkCast(1, CBM);
        a.constStr(2, "px"); a.invoke(0x71, CD, "newPlainText", CD, new String[] { CSQ, CSQ }, 2, 0); a.moveResObj(2);
        a.invoke(0x6E, CBM, "setPrimaryClip", "V", new String[] { CD }, 1, 2);
        a.constStr(0, "true"); a.retObj(0);
        a.label("ps");
        a.constStr(1, "clipboard"); a.invoke(0x6E, CTX, "getSystemService", OBJ, new String[] { STR }, 6, 1); a.moveResObj(1);
        a.ifZ(0x38, 1, "emp"); a.checkCast(1, CBM);
        a.invoke(0x6E, CBM, "getPrimaryClip", CD, new String[0], 1); a.moveResObj(2);
        a.ifZ(0x38, 2, "emp"); a.invoke(0x6E, CD, "getItemCount", "I", new String[0], 2); a.moveRes(3); a.ifZ(0x3D, 3, "emp");
        a.constInt(3, 0); a.invoke(0x6E, CD, "getItemAt", CDI, new String[] { "I" }, 2, 3); a.moveResObj(2);
        a.invoke(0x6E, CDI, "coerceToText", CSQ, new String[] { CTX }, 2, 6); a.moveResObj(0);
        a.invoke(0x71, opsDesc, "toStr", STR, new String[] { OBJ }, 0); a.moveResObj(0); a.retObj(0);
        a.label("sh");
        a.constStr(1, "android.intent.action.SEND");
        a.newInstance(2, INTN); a.invoke(0x70, INTN, "<init>", "V", new String[] { STR }, 2, 1);
        a.constStr(1, "text/plain"); a.invoke(0x6E, INTN, "setType", INTN, new String[] { STR }, 2, 1);
        a.constStr(1, "android.intent.extra.TEXT"); a.invoke(0x6E, INTN, "putExtra", INTN, new String[] { STR, STR }, 2, 1, 0);
        a.constStr(1, "Share"); a.invoke(0x71, INTN, "createChooser", INTN, new String[] { INTN, CSQ }, 2, 1); a.moveResObj(2);
        a.invoke(0x6E, CTX, "startActivity", "V", new String[] { INTN }, 6, 2);
        a.constStr(0, "true"); a.retObj(0);
        int te = a.c.pos(); a.gotoLabel("emp"); int th = a.c.pos(); a.moveExc(0); a.label("emp"); a.constStr(0, ""); a.retObj(0);
        a.addTry(ts, te, THR, th); a.finish();
        w.addClassMethod(ops, "hwOp", STR, new String[] { CTX, "I", OBJ }, PUB_ST, a.c);

        // dlgAlert(Context, Object title, Object msg) -> void
        a = new PxDexAssembler.DexAsm(w, 7, 3);
        a.ifZ(0x38, 4, "done");
        ts = a.c.pos();
        a.newInstance(0, ADB); a.invoke(0x70, ADB, "<init>", "V", new String[] { CTX }, 0, 4);
        a.invoke(0x71, opsDesc, "toStr", STR, new String[] { OBJ }, 5); a.moveResObj(1);
        a.invoke(0x6E, ADB, "setTitle", ADB, new String[] { CSQ }, 0, 1);
        a.invoke(0x71, opsDesc, "toStr", STR, new String[] { OBJ }, 6); a.moveResObj(1);
        a.invoke(0x6E, ADB, "setMessage", ADB, new String[] { CSQ }, 0, 1);
        a.constStr(1, "OK"); a.constInt(2, 0);
        a.invoke(0x6E, ADB, "setPositiveButton", ADB, new String[] { CSQ, DOCL }, 0, 1, 2);
        a.invoke(0x6E, ADB, "show", AD, new String[0], 0);
        te = a.c.pos(); a.gotoLabel("done"); th = a.c.pos(); a.moveExc(0); a.label("done"); a.retVoid();
        a.addTry(ts, te, THR, th); a.finish();
        w.addClassMethod(ops, "dlgAlert", "V", new String[] { CTX, OBJ, OBJ }, PUB_ST, a.c);

        // cvInit(Context, int w, int h, int bg) -> ImageView
        a = new PxDexAssembler.DexAsm(w, 8, 4);
        a.newInstance(0, IV); a.invoke(0x70, IV, "<init>", "V", new String[] { CTX }, 0, 4);
        a.sgetObj(1, BMPC, "ARGB_8888", BMPC);
        a.invoke(0x71, BMP, "createBitmap", BMP, new String[] { "I", "I", BMPC }, 5, 6, 1); a.moveResObj(1);
        a.newInstance(2, CNV); a.invoke(0x70, CNV, "<init>", "V", new String[] { BMP }, 2, 1);
        a.invoke(0x6E, CNV, "drawColor", "V", new String[] { "I" }, 2, 7);
        a.newInstance(3, PNT); a.constInt(7, 1); a.invoke(0x70, PNT, "<init>", "V", new String[] { "I" }, 3, 7);
        a.invoke(0x6E, IV, "setImageBitmap", "V", new String[] { BMP }, 0, 1);
        a.sputObj(1, opsDesc, "_cvBmp", BMP);
        a.sputObj(2, opsDesc, "_cvCnv", CNV);
        a.sputObj(0, opsDesc, "_cvIv", IV);
        a.sputObj(3, opsDesc, "_cvPnt", PNT);
        a.retObj(0); a.finish();
        w.addClassMethod(ops, "cvInit", IV, new String[] { CTX, "I", "I", "I" }, PUB_ST, a.c);

        // cvOp(int op, Object[] args) -> void (0=clear, 1=rect, 2=circle, 3=line, 4=text)
        a = new PxDexAssembler.DexAsm(w, 14, 2);
        a.sgetObj(4, opsDesc, "_cvCnv", CNV); a.ifZ(0x38, 4, "done");
        a.sgetObj(9, opsDesc, "_cvPnt", PNT); a.ifZ(0x38, 9, "done");
        a.constInt(0, 0); a.ifEq(12, 0, "clr");
        a.ifZ(0x38, 13, "done"); a.arrayLen(10, 13);
        a.constInt(0, 1); a.ifEq(12, 0, "rc");
        a.constInt(0, 2); a.ifEq(12, 0, "ci");
        a.constInt(0, 3); a.ifEq(12, 0, "ln");
        // op 4: text(str, x, y, [size, col])
        a.constInt(0, 3); a.ifLt(10, 0, "done");
        a.constInt(0, 0); a.agetObj(5, 13, 0); a.invoke(0x71, opsDesc, "toStr", STR, new String[] { OBJ }, 5); a.moveResObj(5);
        a.constInt(0, 1); a.agetObj(1, 13, 0); a.invoke(0x71, opsDesc, "toLong", "J", new String[] { OBJ }, 1); a.moveResWide(0); a.longToFloat(6, 0);
        a.constInt(0, 2); a.agetObj(1, 13, 0); a.invoke(0x71, opsDesc, "toLong", "J", new String[] { OBJ }, 1); a.moveResWide(0); a.longToFloat(7, 0);
        a.constInt(2, Float.floatToIntBits(42f)); a.constInt(3, 0xFFFFFFFF);
        a.constInt(0, 3); a.ifLe(10, 0, "txS"); a.agetObj(1, 13, 0); a.invoke(0x71, opsDesc, "toLong", "J", new String[] { OBJ }, 1); a.moveResWide(0); a.longToFloat(2, 0);
        a.label("txS"); a.invoke(0x6E, PNT, "setTextSize", "V", new String[] { "F" }, 9, 2);
        a.constInt(0, 4); a.ifLe(10, 0, "txC"); a.agetObj(1, 13, 0); a.invoke(0x71, opsDesc, "parseCol", "I", new String[] { OBJ, "I" }, 1, 3); a.moveRes(3);
        a.label("txC"); a.invoke(0x6E, PNT, "setColor", "V", new String[] { "I" }, 9, 3);
        a.invoke(0x6E, CNV, "drawText", "V", new String[] { STR, "F", "F", PNT }, 4, 5, 6, 7, 9); a.gotoLabel("inv");
        a.label("clr");
        a.constInt(3, 0xFF0D1117); a.ifZ(0x38, 13, "clD"); a.arrayLen(10, 13); a.ifZ(0x3D, 10, "clD");
        a.constInt(0, 0); a.agetObj(1, 13, 0); a.invoke(0x71, opsDesc, "parseCol", "I", new String[] { OBJ, "I" }, 1, 3); a.moveRes(3);
        a.label("clD"); a.invoke(0x6E, CNV, "drawColor", "V", new String[] { "I" }, 4, 3); a.gotoLabel("inv");
        a.label("rc");
        a.constInt(0, 4); a.ifLt(10, 0, "done");
        a.constInt(0, 0); a.agetObj(1, 13, 0); a.invoke(0x71, opsDesc, "toLong", "J", new String[] { OBJ }, 1); a.moveResWide(0); a.longToFloat(5, 0);
        a.constInt(0, 1); a.agetObj(1, 13, 0); a.invoke(0x71, opsDesc, "toLong", "J", new String[] { OBJ }, 1); a.moveResWide(0); a.longToFloat(6, 0);
        a.constInt(0, 2); a.agetObj(1, 13, 0); a.invoke(0x71, opsDesc, "toLong", "J", new String[] { OBJ }, 1); a.moveResWide(0); a.longToFloat(7, 0); a.addFloat(7, 5, 7);
        a.constInt(0, 3); a.agetObj(1, 13, 0); a.invoke(0x71, opsDesc, "toLong", "J", new String[] { OBJ }, 1); a.moveResWide(0); a.longToFloat(8, 0); a.addFloat(8, 6, 8);
        a.constInt(3, 0xFFFFFFFF); a.constInt(0, 4); a.ifLe(10, 0, "rcC"); a.agetObj(1, 13, 0); a.invoke(0x71, opsDesc, "parseCol", "I", new String[] { OBJ, "I" }, 1, 3); a.moveRes(3);
        a.label("rcC"); a.invoke(0x6E, PNT, "setColor", "V", new String[] { "I" }, 9, 3);
        a.invokeRange(0x74, CNV, "drawRect", "V", new String[] { "F", "F", "F", "F", PNT }, 4, 6); a.gotoLabel("inv");
        a.label("ci");
        a.constInt(0, 3); a.ifLt(10, 0, "done");
        a.constInt(0, 0); a.agetObj(1, 13, 0); a.invoke(0x71, opsDesc, "toLong", "J", new String[] { OBJ }, 1); a.moveResWide(0); a.longToFloat(5, 0);
        a.constInt(0, 1); a.agetObj(1, 13, 0); a.invoke(0x71, opsDesc, "toLong", "J", new String[] { OBJ }, 1); a.moveResWide(0); a.longToFloat(6, 0);
        a.constInt(0, 2); a.agetObj(1, 13, 0); a.invoke(0x71, opsDesc, "toLong", "J", new String[] { OBJ }, 1); a.moveResWide(0); a.longToFloat(7, 0);
        a.constInt(3, 0xFFFFFFFF); a.constInt(0, 3); a.ifLe(10, 0, "ciC"); a.agetObj(1, 13, 0); a.invoke(0x71, opsDesc, "parseCol", "I", new String[] { OBJ, "I" }, 1, 3); a.moveRes(3);
        a.label("ciC"); a.invoke(0x6E, PNT, "setColor", "V", new String[] { "I" }, 9, 3);
        a.invoke(0x6E, CNV, "drawCircle", "V", new String[] { "F", "F", "F", PNT }, 4, 5, 6, 7, 9); a.gotoLabel("inv");
        a.label("ln");
        a.constInt(0, 4); a.ifLt(10, 0, "done");
        a.constInt(0, 0); a.agetObj(1, 13, 0); a.invoke(0x71, opsDesc, "toLong", "J", new String[] { OBJ }, 1); a.moveResWide(0); a.longToFloat(5, 0);
        a.constInt(0, 1); a.agetObj(1, 13, 0); a.invoke(0x71, opsDesc, "toLong", "J", new String[] { OBJ }, 1); a.moveResWide(0); a.longToFloat(6, 0);
        a.constInt(0, 2); a.agetObj(1, 13, 0); a.invoke(0x71, opsDesc, "toLong", "J", new String[] { OBJ }, 1); a.moveResWide(0); a.longToFloat(7, 0);
        a.constInt(0, 3); a.agetObj(1, 13, 0); a.invoke(0x71, opsDesc, "toLong", "J", new String[] { OBJ }, 1); a.moveResWide(0); a.longToFloat(8, 0);
        a.constInt(2, Float.floatToIntBits(4f)); a.constInt(3, 0xFFFFFFFF);
        a.constInt(0, 4); a.ifLe(10, 0, "lnW"); a.agetObj(1, 13, 0); a.invoke(0x71, opsDesc, "toLong", "J", new String[] { OBJ }, 1); a.moveResWide(0); a.longToFloat(2, 0);
        a.label("lnW"); a.invoke(0x6E, PNT, "setStrokeWidth", "V", new String[] { "F" }, 9, 2);
        a.constInt(0, 5); a.ifLe(10, 0, "lnC"); a.agetObj(1, 13, 0); a.invoke(0x71, opsDesc, "parseCol", "I", new String[] { OBJ, "I" }, 1, 3); a.moveRes(3);
        a.label("lnC"); a.invoke(0x6E, PNT, "setColor", "V", new String[] { "I" }, 9, 3);
        a.invokeRange(0x74, CNV, "drawLine", "V", new String[] { "F", "F", "F", "F", PNT }, 4, 6);
        a.label("inv");
        a.sgetObj(0, opsDesc, "_cvIv", IV); a.ifZ(0x38, 0, "done");
        a.invoke(0x6E, "Landroid/view/View;", "postInvalidate", "V", new String[0], 0);
        a.label("done"); a.retVoid(); a.finish();
        w.addClassMethod(ops, "cvOp", "V", new String[] { "I", "[" + OBJ }, PUB_ST, a.c);

        // mkWeb(Context, Object urlOrHtml) -> WebView
        a = new PxDexAssembler.DexAsm(w, 7, 2);
        a.newInstance(0, WV); a.invoke(0x70, WV, "<init>", "V", new String[] { CTX }, 0, 5);
        a.invoke(0x6E, WV, "getSettings", WVS, new String[0], 0); a.moveResObj(1);
        a.constInt(2, 1);
        a.invoke(0x6E, WVS, "setJavaScriptEnabled", "V", new String[] { "Z" }, 1, 2);
        a.invoke(0x6E, WVS, "setDomStorageEnabled", "V", new String[] { "Z" }, 1, 2);
        a.newInstance(1, WVC); a.invoke(0x70, WVC, "<init>", "V", new String[0], 1);
        a.invoke(0x6E, WV, "setWebViewClient", "V", new String[] { WVC }, 0, 1);
        a.invoke(0x71, opsDesc, "toStr", STR, new String[] { OBJ }, 6); a.moveResObj(1);
        a.invoke(0x6E, STR, "trim", STR, new String[0], 1); a.moveResObj(1);
        a.invoke(0x6E, STR, "length", "I", new String[0], 1); a.moveRes(2); a.ifZ(0x38, 2, "wD");
        a.constStr(2, "<"); a.invoke(0x6E, STR, "startsWith", "Z", new String[] { STR }, 1, 2); a.moveRes(2); a.ifZ(0x38, 2, "wU");
        a.constStr(2, "text/html"); a.constStr(3, "UTF-8");
        a.invoke(0x6E, WV, "loadData", "V", new String[] { STR, STR, STR }, 0, 1, 2, 3); a.gotoLabel("wD");
        a.label("wU"); a.invoke(0x6E, WV, "loadUrl", "V", new String[] { STR }, 0, 1);
        a.label("wD"); a.retObj(0); a.finish();
        w.addClassMethod(ops, "mkWeb", WV, new String[] { CTX, OBJ }, PUB_ST, a.c);

        // mkImg(Context, Object path) -> ImageView
        a = new PxDexAssembler.DexAsm(w, 5, 2);
        a.newInstance(0, IV); a.invoke(0x70, IV, "<init>", "V", new String[] { CTX }, 0, 3);
        ts = a.c.pos();
        a.invoke(0x71, opsDesc, "toStr", STR, new String[] { OBJ }, 4); a.moveResObj(1);
        a.invoke(0x6E, STR, "trim", STR, new String[0], 1); a.moveResObj(1);
        a.invoke(0x6E, STR, "length", "I", new String[0], 1); a.moveRes(2); a.ifZ(0x38, 2, "iD");
        a.invoke(0x71, BMPF, "decodeFile", BMP, new String[] { STR }, 1); a.moveResObj(1);
        a.ifZ(0x38, 1, "iD"); a.invoke(0x6E, IV, "setImageBitmap", "V", new String[] { BMP }, 0, 1);
        te = a.c.pos(); a.gotoLabel("iD"); th = a.c.pos(); a.moveExc(1); a.label("iD"); a.retObj(0);
        a.addTry(ts, te, THR, th); a.finish();
        w.addClassMethod(ops, "mkImg", IV, new String[] { CTX, OBJ }, PUB_ST, a.c);

        // mkVideo(Context, Object src) -> VideoView
        a = new PxDexAssembler.DexAsm(w, 6, 2);
        a.newInstance(0, VV); a.invoke(0x70, VV, "<init>", "V", new String[] { CTX }, 0, 4);
        ts = a.c.pos();
        a.invoke(0x71, opsDesc, "toStr", STR, new String[] { OBJ }, 5); a.moveResObj(1);
        a.invoke(0x6E, STR, "trim", STR, new String[0], 1); a.moveResObj(1);
        a.invoke(0x6E, STR, "length", "I", new String[0], 1); a.moveRes(2); a.ifZ(0x38, 2, "vD");
        a.constStr(2, "://"); a.invoke(0x6E, STR, "contains", "Z", new String[] { CSQ }, 1, 2); a.moveRes(2); a.ifZ(0x38, 2, "vP");
        a.invoke(0x71, URI, "parse", URI, new String[] { STR }, 1); a.moveResObj(2);
        a.invoke(0x6E, VV, "setVideoURI", "V", new String[] { URI }, 0, 2); a.gotoLabel("vS");
        a.label("vP");
        a.invoke(0x6E, VV, "setVideoPath", "V", new String[] { STR }, 0, 1);
        a.label("vS");
        a.invoke(0x6E, VV, "start", "V", new String[0], 0);
        te = a.c.pos(); a.gotoLabel("vD"); th = a.c.pos(); a.moveExc(1); a.label("vD"); a.retObj(0);
        a.addTry(ts, te, THR, th); a.finish();
        w.addClassMethod(ops, "mkVideo", VV, new String[] { CTX, OBJ }, PUB_ST, a.c);

        // flParams(int w, int h) -> FrameLayout.LayoutParams
        a = new PxDexAssembler.DexAsm(w, 4, 2);
        a.newInstance(0, FLP); a.invoke(0x70, FLP, "<init>", "V", new String[] { "I", "I" }, 0, 2, 3);
        a.retObj(0); a.finish();
        w.addClassMethod(ops, "flParams", FLP, new String[] { "I", "I" }, PUB_ST, a.c);

        // fabParams(int sz, int rightMargin, int bottomMargin) -> FrameLayout.LayoutParams
        a = new PxDexAssembler.DexAsm(w, 6, 3);
        a.constInt(1, 0x55);
        a.newInstance(0, FLP);
        a.invoke(0x70, FLP, "<init>", "V", new String[] { "I", "I", "I" }, 0, 3, 3, 1);
        a.constInt(2, 0);
        a.invoke(0x6E, MLP, "setMargins", "V", new String[] { "I", "I", "I", "I" }, 0, 2, 2, 4, 5);
        a.retObj(0); a.finish();
        w.addClassMethod(ops, "fabParams", FLP, new String[] { "I", "I", "I" }, PUB_ST, a.c);

        // permitNet() -> void (prevents NetworkOnMainThreadException in Direct DEX button taps)
        final String SM = "Landroid/os/StrictMode;", SMTP = "Landroid/os/StrictMode$ThreadPolicy;", SMTPB = "Landroid/os/StrictMode$ThreadPolicy$Builder;";
        a = new PxDexAssembler.DexAsm(w, 2, 0);
        int pnts = a.c.pos();
        a.newInstance(0, SMTPB);
        a.invoke(0x70, SMTPB, "<init>", "V", new String[0], 0);
        a.invoke(0x6E, SMTPB, "permitAll", SMTPB, new String[0], 0); a.moveResObj(0);
        a.invoke(0x6E, SMTPB, "build", SMTP, new String[0], 0); a.moveResObj(0);
        a.invoke(0x71, SM, "setThreadPolicy", "V", new String[] { SMTP }, 0);
        int pnte = a.c.pos(); a.retVoid(); int pnth = a.c.pos(); a.moveExc(0); a.retVoid();
        a.addTry(pnts, pnte, THR, pnth); a.finish();
        w.addClassMethod(ops, "permitNet", "V", new String[0], PUB_ST, a.c);

        // packGrid(Context, LinearLayout grid, int cols, int gap) -> void
        a = new PxDexAssembler.DexAsm(w, 15, 4);
        a.ifZ(0x38, 12, "done");
        a.ifZ(0x3D, 13, "done");
        a.invoke(0x6E, VG, "getChildCount", "I", new String[0], 12); a.moveRes(5);
        a.ifZ(0x3D, 5, "done");
        a.newInstance(6, AL); a.invoke(0x70, AL, "<init>", "V", new String[0], 6);
        a.constInt(7, 0);
        a.label("cpLp");
        a.ifGe(7, 5, "cpDn");
        a.invoke(0x6E, VG, "getChildAt", VIEW, new String[] { "I" }, 12, 7); a.moveResObj(0);
        a.invoke(0x6E, AL, "add", "Z", new String[] { OBJ }, 6, 0);
        a.addIntLit8(7, 7, 1); a.gotoLabel("cpLp");
        a.label("cpDn");
        a.invoke(0x6E, VG, "removeAllViews", "V", new String[0], 12);
        a.constInt(7, 0);
        a.label("rowLp");
        a.ifGe(7, 5, "done");
        a.newInstance(8, LL); a.invoke(0x70, LL, "<init>", "V", new String[] { CTX }, 8, 11);
        a.constInt(0, 0); a.invoke(0x6E, LL, "setOrientation", "V", new String[] { "I" }, 8, 0);
        a.constInt(9, 0);
        a.label("colLp");
        a.ifGe(9, 13, "colDn");
        a.newInstance(10, LLP);
        a.constInt(0, 0); a.constInt(1, -2); a.constInt(2, Float.floatToIntBits(1.0f));
        a.invoke(0x70, LLP, "<init>", "V", new String[] { "I", "I", "F" }, 10, 0, 1, 2);
        a.addIntLit8(0, 13, -1);
        a.ifGe(9, 0, "noR");
        a.constInt(0, 0);
        a.invoke(0x6E, MLP, "setMargins", "V", new String[] { "I", "I", "I", "I" }, 10, 0, 0, 14, 0);
        a.label("noR");
        a.addInt(0, 7, 9);
        a.ifGe(0, 5, "spCell");
        a.invoke(0x6E, AL, "get", OBJ, new String[] { "I" }, 6, 0); a.moveResObj(1);
        a.checkCast(1, VIEW);
        a.invoke(0x6E, VG, "addView", "V", new String[] { VIEW, VLP }, 8, 1, 10);
        a.gotoLabel("colNx");
        a.label("spCell");
        a.newInstance(1, VIEW); a.invoke(0x70, VIEW, "<init>", "V", new String[] { CTX }, 1, 11);
        a.invoke(0x6E, VG, "addView", "V", new String[] { VIEW, VLP }, 8, 1, 10);
        a.label("colNx");
        a.addIntLit8(9, 9, 1); a.gotoLabel("colLp");
        a.label("colDn");
        a.newInstance(10, LLP);
        a.constInt(0, -1); a.constInt(1, -2);
        a.invoke(0x70, LLP, "<init>", "V", new String[] { "I", "I" }, 10, 0, 1);
        a.addInt(0, 7, 13);
        a.ifGe(0, 5, "noB");
        a.constInt(0, 0);
        a.invoke(0x6E, MLP, "setMargins", "V", new String[] { "I", "I", "I", "I" }, 10, 0, 0, 0, 14);
        a.label("noB");
        a.invoke(0x6E, VG, "addView", "V", new String[] { VIEW, VLP }, 12, 8, 10);
        a.addInt(7, 7, 13); a.gotoLabel("rowLp");
        a.label("done"); a.retVoid(); a.finish();
        w.addClassMethod(ops, "packGrid", "V", new String[] { CTX, LL, "I", "I" }, PUB_ST, a.c);

        // reqPerms(Activity act, String[] perms) -> void
        a = new PxDexAssembler.DexAsm(w, 8, 2);
        a.ifZ(0x38, 6, "done");
        a.ifZ(0x38, 7, "done");
        int rts = a.c.pos();
        a.newInstance(0, AL); a.invoke(0x70, AL, "<init>", "V", new String[0], 0);
        a.arrayLen(1, 7); a.constInt(2, 0);
        a.label("rpL");
        a.ifGe(2, 1, "rpD");
        a.agetObj(3, 7, 2);
        a.ifZ(0x38, 3, "rpN");
        a.invoke(0x6E, CTX, "checkSelfPermission", "I", new String[] { STR }, 6, 3); a.moveRes(4);
        a.ifZ(0x38, 4, "rpN");
        a.invoke(0x6E, AL, "add", "Z", new String[] { OBJ }, 0, 3);
        a.label("rpN");
        a.addIntLit8(2, 2, 1); a.gotoLabel("rpL");
        a.label("rpD");
        a.invoke(0x6E, AL, "size", "I", new String[0], 0); a.moveRes(1);
        a.ifZ(0x3D, 1, "done");
        a.newArray(2, 1, "[" + STR);
        a.invoke(0x6E, AL, "toArray", "[" + OBJ, new String[] { "[" + OBJ }, 0, 2); a.moveResObj(2);
        a.checkCast(2, "[" + STR);
        a.constInt(3, 9015);
        a.invoke(0x6E, "Landroid/app/Activity;", "requestPermissions", "V", new String[] { "[" + STR, "I" }, 6, 2, 3);
        int rte = a.c.pos(); a.gotoLabel("done"); int rth = a.c.pos(); a.moveExc(0); a.label("done"); a.retVoid();
        a.addTry(rts, rte, THR, rth); a.finish();
        w.addClassMethod(ops, "reqPerms", "V", new String[] { "Landroid/app/Activity;", "[" + STR }, PUB_ST, a.c);

        // fileDir(Context ctx) -> String
        a = new PxDexAssembler.DexAsm(w, 4, 1);
        a.ifZ(0x38, 3, "fb");
        int fts = a.c.pos();
        a.invoke(0x6E, CTX, "getFilesDir", "Ljava/io/File;", new String[0], 3); a.moveResObj(0);
        a.ifZ(0x38, 0, "fb");
        a.invoke(0x6E, "Ljava/io/File;", "getAbsolutePath", STR, new String[0], 0); a.moveResObj(0);
        a.ifZ(0x38, 0, "fb");
        a.retObj(0);
        int fte = a.c.pos(); a.gotoLabel("fb"); int fth = a.c.pos(); a.moveExc(1); a.label("fb");
        a.constStr(0, "/storage/emulated/0");
        a.retObj(0);
        a.addTry(fts, fte, THR, fth); a.finish();
        w.addClassMethod(ops, "fileDir", STR, new String[] { CTX }, PUB_ST, a.c);

        // gradBg(String spec, float rad, int strokePx, int strokeCol) -> GradientDrawable
        final String GDO = "Landroid/graphics/drawable/GradientDrawable$Orientation;";
        final String GD = "Landroid/graphics/drawable/GradientDrawable;";
        a = new PxDexAssembler.DexAsm(w, 12, 4);
        a.ifZ(0x39, 8, "gOk");
        a.constStr(8, "#2563EB,#7C3AED");
        a.label("gOk");
        a.constStr(0, ",");
        a.invoke(0x6E, STR, "split", "[" + STR, new String[] { STR }, 8, 0); a.moveResObj(1);
        a.arrayLen(4, 1);
        a.constInt(5, 2);
        a.ifGe(4, 5, "szOk");
        a.constInt(5, 2);
        a.gotoLabel("mkArr");
        a.label("szOk");
        a.addIntLit8(5, 4, 0);
        a.label("mkArr");
        a.newArray(2, 5, "[I");
        a.constInt(3, 0);
        a.label("cLp");
        a.ifGe(3, 4, "cDn");
        a.agetObj(6, 1, 3);
        a.constInt(7, 0xFF2563EB);
        a.invoke(0x71, opsDesc, "parseCol", "I", new String[] { OBJ, "I" }, 6, 7); a.moveRes(6);
        a.aputInt(6, 2, 3);
        a.addIntLit8(3, 3, 1);
        a.gotoLabel("cLp");
        a.label("cDn");
        a.constInt(5, 2);
        a.ifGe(4, 5, "has2");
        a.constInt(3, 0);
        a.agetObj(6, 1, 3);
        a.constInt(7, 0xFF2563EB);
        a.invoke(0x71, opsDesc, "parseCol", "I", new String[] { OBJ, "I" }, 6, 7); a.moveRes(6);
        a.constInt(3, 1);
        a.aputInt(6, 2, 3);
        a.label("has2");
        a.sgetObj(4, GDO, "TL_BR", GDO);
        a.newInstance(0, GD);
        a.invoke(0x70, GD, "<init>", "V", new String[] { GDO, "[I" }, 0, 4, 2);
        a.invoke(0x6E, GD, "setCornerRadius", "V", new String[] { "F" }, 0, 9);
        a.ifZ(0x3D, 10, "noSt");
        a.invoke(0x6E, GD, "setStroke", "V", new String[] { "I", "I" }, 0, 10, 11);
        a.label("noSt");
        a.retObj(0);
        a.finish();
        w.addClassMethod(ops, "gradBg", GD, new String[] { STR, "F", "I", "I" }, PUB_ST, a.c);
    }
}
