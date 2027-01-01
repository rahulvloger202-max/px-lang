package com.primx.px;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.ColorDrawable;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.LruCache;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.CompoundButton;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.ListView;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

import java.io.File;
import java.io.InputStream;
import java.net.URL;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import com.primx.px.dex.PxApkPacker;

public final class PxLiveRuntime {

    public interface OnLogListener {
        void onLog(String message);
        void onError(String error);
    }

    private static final class ReactiveBinding {
        final Set<String> deps = new HashSet<String>();
        final List<ReactiveBinding> children = new ArrayList<ReactiveBinding>();
        final Runnable apply;
        boolean disposed = false;
        ReactiveBinding(Runnable apply) { this.apply = apply; }
    }

    private final Context context;
    private final PxAnalyzer.Result analysis;
    private final OnLogListener logListener;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final ExecutorService mediaPool = Executors.newCachedThreadPool();
    private final LruCache<String, Bitmap> imageCache = new LruCache<String, Bitmap>(48);
    private final Map<String, View> widgetsById = new HashMap<String, View>();
    private final Map<String, PxAst.FunctionDecl> screenMethods = new HashMap<String, PxAst.FunctionDecl>();
    private final List<ReactiveBinding> bindings = new ArrayList<ReactiveBinding>();
    private final Set<String> dirtyVars = new HashSet<String>();
    private static final class NavEntry {
        final String screenName;
        final Object payload;
        NavEntry(String screenName, Object payload) {
            this.screenName = screenName;
            this.payload = payload;
        }
    }

    private final Deque<NavEntry> navStack = new ArrayDeque<NavEntry>();
    private volatile Object currentNavArg = null;
    private static final Map<String, Map<String, Object>> HOT_STATE_CACHE = new HashMap<String, Map<String, Object>>();
    private final String hotStateKey;

    private final PxCoreModules modules;
    private final PxVm vm;

    private FrameLayout rootHost;
    private TextView bannerView;
    private Runnable hideBannerTask;
    private PxVm.Scope screenScope;
    private String currentScreenName = "";
    private boolean currentThemeLight = false;
    private volatile boolean stopped = false;
    private volatile boolean topLevelStarted = false;
    private volatile boolean flushScheduled = false;
    private volatile Set<String> activeReadTracker = null;
    private ReactiveBinding activeOwner = null;

    public PxLiveRuntime(Context context, PxAst.Program program, OnLogListener logListener) {
        this(context, wrapProgram(program), logListener);
    }

    public PxLiveRuntime(Context context, PxAnalyzer.Result analysis, OnLogListener logListener) {
        this.context = context;
        this.analysis = analysis;
        this.logListener = logListener;
        String baseP = (analysis != null && analysis.entryModule != null && analysis.entryModule.dir != null)
        ? analysis.entryModule.dir.getAbsolutePath() + "/" : "";
        String fnP = (analysis != null && analysis.entryModule != null && analysis.entryModule.fileName != null)
        ? analysis.entryModule.fileName : "main.px";
        this.hotStateKey = baseP + fnP;
        this.modules = new PxCoreModules(context, widgetsById,
        new PxCoreModules.TickDispatcher() {
            @Override public void dispatch(Runnable task) {
                if (!stopped && !worker.isShutdown()) worker.execute(task);
            }
        },
        new PxCoreModules.CallbackInvoker() {
            @Override public void invoke(String fnName, Object arg) { invokeFnAsync(fnName, arg); }
        });
        this.vm = new PxVm(context, analysis, modules, new PxVm.HostBridge() {
            @Override public void onPrint(String msg) {
                showBanner(msg);
                if (logListener != null) logListener.onLog(msg);
            }
            @Override public void onNavigate(String screenName, Object payload) {
                navigateTo(screenName, payload);
            }
        });
        this.modules.setSyncInvoker(new PxCoreModules.SyncInvoker() {
            @Override public Object call(String fnName, Object arg) {
                List<Object> a = new ArrayList<Object>();
                if (arg != null) a.add(arg);
                return vm.invokeByName(fnName, a, screenScope);
            }
        });
        this.modules.setNavBridge(new PxCoreModules.NavBridge() {
            @Override public void go(String screenName, Object payload) { navigateTo(screenName, payload); }
            @Override public boolean back() { return navigateBack(); }
            @Override public Object arg() { return currentNavArg; }
            @Override public String current() { return currentScreenName; }
            @Override public boolean canBack() { return !navStack.isEmpty(); }
        });
        this.vm.setStateListener(new PxVm.StateListener() {
            @Override public void onRead(String name) {
                Set<String> tr = activeReadTracker;
                if (tr != null) tr.add(name);
            }
            @Override public void onWrite(String name) {
                scheduleReactiveFlush(name);
            }
        });
    }

    private static PxAnalyzer.Result wrapProgram(PxAst.Program p) {
        PxAnalyzer.ModuleUnit u = new PxAnalyzer.ModuleUnit("__entry__", p.fileName, null, p);
        for (PxAst.FunctionDecl f : p.functions) u.functions.put(f.name, f);
        Map<String, PxAst.ScreenDecl> sc = new LinkedHashMap<String, PxAst.ScreenDecl>();
        for (PxAst.ScreenDecl s : p.screens) sc.put(s.name, s);
        return new PxAnalyzer.Result(p, u, Collections.singletonList(u), sc,
        p.permissions, Collections.<PxAnalyzer.Diagnostic>emptyList());
    }

    public View buildLiveView() {
        rootHost = new FrameLayout(context);
        int appBg = PxLiveWidgets.resolveAppBgColor(analysis != null ? analysis.program : null);
        currentThemeLight = PxLiveWidgets.isLightColor(appBg);
        rootHost.setBackgroundColor(appBg);
        attachBanner();
        modules.setProjectDir(analysis != null && analysis.entryModule != null ? analysis.entryModule.dir : null);
        modules.configurePermissions(analysis.allPermissions, analysis.deniedPermissions, analysis.strictMode);
        boolean autoPermSheet = true;
        if (analysis.program != null && analysis.program.appConfig != null && analysis.program.appConfig.props.containsKey("perm_screen")) {
            PxAst.Expr pe = analysis.program.appConfig.props.get("perm_screen");
            if (pe instanceof PxAst.LiteralExpr && Boolean.FALSE.equals(((PxAst.LiteralExpr) pe).value)) autoPermSheet = false;
        }
        if (autoPermSheet && !analysis.allPermissions.isEmpty()) {
            modules.showPermissionGateIfNeeded(analysis.allPermissions);
        }
        worker.execute(new Runnable() {
            @Override public void run() {
                if (stopped) return;
                try {
                    vm.initModules();
                } catch (Throwable t) {
                    if (!stopped) reportError(formatErr(t));
                }
                if (stopped) return;
                mainHandler.post(new Runnable() {
                    @Override public void run() {
                        if (stopped) return;
                        if (currentScreenName.isEmpty()) {
                            if (!analysis.allScreens.isEmpty()) {
                                PxAst.ScreenDecl first = analysis.allScreens.values().iterator().next();
                                renderScreen(first);
                            } else {
                                renderConsoleFallback();
                            }
                        }
                    }
                });
            }
        });
        return rootHost;
    }

    private void renderConsoleFallback() {
        rootHost.removeAllViews();
        TextView tv = new TextView(context);
        tv.setText(analysis.program != null && analysis.program.appConfig != null
        ? analysis.program.appConfig.name : "PrimX Running");
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f);
        tv.setPadding(dp(20), dp(24), dp(20), dp(20));
        rootHost.addView(tv);
        attachBanner();
    }

    private void renderScreen(PxAst.ScreenDecl screen) {
        saveHotState();
        currentScreenName = screen.name;
        modules.stopAllTimers();
        releaseVideos();
        rootHost.removeAllViews();
        widgetsById.clear();
        screenMethods.clear();
        bindings.clear();

        screenScope = new PxVm.Scope(vm.entryScope(), true);
        for (PxAst.FunctionDecl fn : screen.methods) {
            screenMethods.put(fn.name, fn);
            vm.registerEntryFunction(fn);
            if (analysis.entryModule != null) analysis.entryModule.functions.put(fn.name, fn);
        }
        for (PxAst.AssignStmt st : screen.states) {
            if (st.target instanceof PxAst.IdentExpr) {
                String vn = ((PxAst.IdentExpr) st.target).name;
                Object initVal = vm.evalExpr(st.value, screenScope);
                Object cachedVal = loadHotState(screen.name, vn);
                vm.defineReactiveVar(screenScope, vn, cachedVal != null ? cachedVal : initVal);
            }
        }
        final int baseScreenBg = PxLiveWidgets.resolveScreenBgColor(analysis != null ? analysis.program : null, screen);
        boolean hasDynBg = screenScope.vars.containsKey("bg") || screenScope.vars.containsKey("background") || screenScope.vars.containsKey("piche")
                || vm.entryScope().vars.containsKey("bg") || vm.entryScope().vars.containsKey("background") || vm.entryScope().vars.containsKey("piche");
        if (hasDynBg) {
            bindReactive(new Runnable() {
                @Override public void run() {
                    Object dynBg = vm.readVar(screenScope, "bg");
                    if (dynBg == null) dynBg = vm.readVar(screenScope, "background");
                    if (dynBg == null) dynBg = vm.readVar(screenScope, "piche");
                    int bgCol = dynBg != null ? parseColor(PxVm.toStr(dynBg), baseScreenBg) : baseScreenBg;
                    currentThemeLight = PxLiveWidgets.isLightColor(bgCol);
                    if (rootHost != null) rootHost.setBackgroundColor(bgCol);
                }
            });
        } else {
            currentThemeLight = PxLiveWidgets.isLightColor(baseScreenBg);
            rootHost.setBackgroundColor(baseScreenBg);
        }

        List<PxAst.UiWidget> topBars = new ArrayList<PxAst.UiWidget>();
        List<PxAst.UiWidget> bottomBars = new ArrayList<PxAst.UiWidget>();
        List<PxAst.UiWidget> fabs = new ArrayList<PxAst.UiWidget>();
        List<PxAst.UiItem> bodyItems = new ArrayList<PxAst.UiItem>();
        boolean hasOwnScroll = false;

        for (PxAst.UiItem item : screen.items) {
            if (item instanceof PxAst.UiWidget) {
                PxAst.UiWidget w = (PxAst.UiWidget) item;
                if ("topbar".equals(w.widgetType) || "appbar".equals(w.widgetType)) { topBars.add(w); continue; }
                if ("bottombar".equals(w.widgetType) || "navbar".equals(w.widgetType)) { bottomBars.add(w); continue; }
                if ("fab".equals(w.widgetType)) { fabs.add(w); continue; }
                if ("scroll".equals(w.widgetType) || "list".equals(w.widgetType)) hasOwnScroll = true;
            }
            bodyItems.add(item);
        }

        LinearLayout scaffold = new LinearLayout(context);
        scaffold.setOrientation(LinearLayout.VERTICAL);

        for (PxAst.UiWidget tb : topBars) {
            View v = buildWidget(tb, screenScope, false, false);
            if (v != null) scaffold.addView(v);
        }

        if (hasOwnScroll) {
            LinearLayout bodyCol = new LinearLayout(context);
            bodyCol.setOrientation(LinearLayout.VERTICAL);
            bodyCol.setPadding(dp(14), topBars.isEmpty() ? dp(14) : dp(8), dp(14), dp(8));
            renderUiItems(bodyItems, bodyCol, screenScope, false, false);
            scaffold.addView(bodyCol, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        } else {
            ScrollView sv = new ScrollView(context);
            sv.setFillViewport(true);
            LinearLayout content = new LinearLayout(context);
            content.setOrientation(LinearLayout.VERTICAL);
            content.setPadding(dp(16), topBars.isEmpty() ? dp(18) : dp(12), dp(16),
            bottomBars.isEmpty() ? dp(72) : dp(16));
            renderUiItems(bodyItems, content, screenScope, false, false);
            sv.addView(content, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            scaffold.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        }

        for (PxAst.UiWidget bb : bottomBars) {
            View v = buildWidget(bb, screenScope, false, false);
            if (v != null) scaffold.addView(v);
        }

        rootHost.addView(scaffold, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        for (PxAst.UiWidget fab : fabs) {
            View fv = buildWidget(fab, screenScope, false, true);
            if (fv != null) {
                FrameLayout.LayoutParams flp = new FrameLayout.LayoutParams(dp(56), dp(56));
                flp.gravity = Gravity.BOTTOM | Gravity.END;
                flp.rightMargin = dp(20);
                flp.bottomMargin = bottomBars.isEmpty() ? dp(24) : dp(78);
                rootHost.addView(fv, flp);
            }
        }

        attachBanner();
        if (!topLevelStarted) {
            topLevelStarted = true;
            if (analysis.entryModule != null && analysis.entryModule.functions.containsKey("main")) {
                invokeFnAsync("main", null);
            }
        }
    }

    private void renderUiItems(List<PxAst.UiItem> items, ViewGroup parent, PxVm.Scope scope, boolean isRow, boolean isStack) {
        if (items == null) return;
        for (int i = 0; i < items.size(); i++) {
            PxAst.UiItem item = items.get(i);
            if (item instanceof PxAst.UiWidget) {
                View v = buildWidget((PxAst.UiWidget) item, scope, isRow, isStack);
                if (v != null) parent.addView(v);
            } else if (item instanceof PxAst.UiIf) {
                renderUiIf((PxAst.UiIf) item, parent, scope, isRow);
            } else if (item instanceof PxAst.UiFor) {
                renderUiFor((PxAst.UiFor) item, parent, scope, isRow);
            }
        }
    }

    private void renderUiIf(final PxAst.UiIf uif, ViewGroup parent, final PxVm.Scope scope, final boolean isRow) {
        final LinearLayout slot = new LinearLayout(context);
        slot.setOrientation(isRow ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        parent.addView(slot, new LinearLayout.LayoutParams(
        isRow ? ViewGroup.LayoutParams.WRAP_CONTENT : ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT));
        bindReactive(new Runnable() {
            @Override public void run() {
                slot.removeAllViews();
                boolean matched = false;
                for (PxAst.UiBranch b : uif.branches) {
                    if (PxVm.toBool(vm.evalExpr(b.condition, scope))) {
                        renderUiItems(b.body, slot, new PxVm.Scope(scope, false), isRow, false);
                        matched = true;
                        break;
                    }
                }
                if (!matched && uif.elseBranch != null) {
                    renderUiItems(uif.elseBranch, slot, new PxVm.Scope(scope, false), isRow, false);
                }
                if (isRow) {
                    for (int i = 0; i < slot.getChildCount(); i++) {
                        ViewGroup.LayoutParams clp = slot.getChildAt(i).getLayoutParams();
                        if (clp instanceof LinearLayout.LayoutParams && clp.width == 0 && ((LinearLayout.LayoutParams) clp).weight > 0f) {
                            clp.width = ViewGroup.LayoutParams.WRAP_CONTENT;
                            ((LinearLayout.LayoutParams) clp).weight = 0f;
                        }
                    }
                }
            }
        });
    }

    private void renderUiFor(final PxAst.UiFor uf, ViewGroup parent, final PxVm.Scope scope, final boolean isRow) {
        final LinearLayout slot = new LinearLayout(context);
        slot.setOrientation(isRow ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        parent.addView(slot, new LinearLayout.LayoutParams(
        isRow ? ViewGroup.LayoutParams.WRAP_CONTENT : ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT));
        bindReactive(new Runnable() {
            @Override public void run() {
                slot.removeAllViews();
                List<Object> list = vm.toIterable(vm.evalExpr(uf.iterable, scope));
                for (int i = 0; i < list.size(); i++) {
                    PxVm.Scope itemScope = new PxVm.Scope(scope, false);
                    itemScope.vars.put(uf.varName, list.get(i));
                    renderUiItems(uf.body, slot, itemScope, isRow, false);
                }
            }
        });
    }

    private View buildWidget(final PxAst.UiWidget w, final PxVm.Scope scope, boolean parentRow, boolean parentStack) {
        String wt = w.widgetType;
        ViewGroup.MarginLayoutParams lp = parentStack
        ? new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        : parentRow
        ? new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        : new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        View view;

        if ("topbar".equals(wt) || "appbar".equals(wt) || "bottombar".equals(wt) || "navbar".equals(wt)) {
            boolean isTop = "topbar".equals(wt) || "appbar".equals(wt);
            LinearLayout bar = new LinearLayout(context);
            bar.setOrientation(LinearLayout.HORIZONTAL);
            bar.setGravity(Gravity.CENTER_VERTICAL);
            String defBarBg = currentThemeLight ? "#FFFFFF" : "#161B22";
            bar.setBackgroundColor(parseColor(strProp(w, "bg", scope, defBarBg), currentThemeLight ? 0xFFFFFFFF : 0xFF161B22));
            bar.setPadding(dp(12), dp(isTop ? 10 : 8), dp(12), dp(isTop ? 10 : 8));
            if (Build.VERSION.SDK_INT >= 21) bar.setElevation(dp(isTop ? 4 : 8));
            if (!w.positionalArgs.isEmpty() && w.children.isEmpty()) {
                TextView tv = makeTextView(w.positionalArgs.get(0), w, scope, 18f, true, currentThemeLight ? "#0F172A" : "#F0F6FC");
                bar.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            }
            for (int i = 0; i < w.children.size(); i++) {
                PxAst.UiItem ci = w.children.get(i);
                if (ci instanceof PxAst.UiWidget) {
                    PxAst.UiWidget cw = (PxAst.UiWidget) ci;
                    View cv = buildWidget(cw, scope, true, false);
                    if (cv != null && cv.getLayoutParams() instanceof LinearLayout.LayoutParams) {
                        LinearLayout.LayoutParams clp = (LinearLayout.LayoutParams) cv.getLayoutParams();
                        boolean isIcon = "icon".equals(cw.widgetType) || "fab".equals(cw.widgetType);
                        boolean stretch = "input".equals(cw.widgetType) || "spacer".equals(cw.widgetType)
                        || (isTop && "text".equals(cw.widgetType));
                        if (!isIcon) {
                            clp.width = stretch ? 0 : ViewGroup.LayoutParams.WRAP_CONTENT;
                        }
                        clp.weight = stretch ? 1f : 0f;
                        if (i < w.children.size() - 1) clp.rightMargin = dp(8);
                    }
                    if (cv != null) bar.addView(cv);
                }
            }
            lp.bottomMargin = 0;
            view = bar;
        } else if ("list".equals(wt)) {
            PxAst.Expr dataExpr = null;
            String itemVar = "item";
            List<PxAst.UiItem> rowItems = null;
            if (!w.positionalArgs.isEmpty()) {
                dataExpr = w.positionalArgs.get(0);
                itemVar = strProp(w, "var", scope, strProp(w, "as", scope, "item"));
                rowItems = w.children;
            } else if (w.children.size() == 1 && w.children.get(0) instanceof PxAst.UiFor) {
                PxAst.UiFor uf = (PxAst.UiFor) w.children.get(0);
                dataExpr = uf.iterable;
                itemVar = uf.varName;
                rowItems = uf.body;
            }
            if (dataExpr != null && rowItems != null) {
                view = buildVirtualList(dataExpr, itemVar, rowItems, w, scope);
            } else {
                ScrollView sv = new ScrollView(context);
                sv.setFillViewport(true);
                LinearLayout inner = new LinearLayout(context);
                inner.setOrientation(LinearLayout.VERTICAL);
                renderUiItems(w.children, inner, scope, false, false);
                sv.addView(inner, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                view = sv;
            }
            lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        } else if ("scroll".equals(wt)) {
            ScrollView sv = new ScrollView(context);
            sv.setFillViewport(true);
            LinearLayout inner = new LinearLayout(context);
            inner.setOrientation(LinearLayout.VERTICAL);
            renderUiItems(w.children, inner, scope, false, false);
            sv.addView(inner, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
            view = sv;
        } else if ("grid".equals(wt)) {
            view = buildGridWidget(w, scope);
            lp.bottomMargin = parentStack ? 0 : dp(10);
        } else if ("stack".equals(wt) || "overlay".equals(wt)) {
            FrameLayout fl = new FrameLayout(context);
            renderUiItems(w.children, fl, scope, false, true);
            lp.bottomMargin = dp(10);
            view = fl;
        } else if ("row".equals(wt) || "col".equals(wt) || "card".equals(wt) || "box".equals(wt)) {
            boolean isRow = "row".equals(wt);
            boolean isCard = "card".equals(wt);
            LinearLayout box = new LinearLayout(context);
            box.setOrientation(isRow ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
            if (isRow) box.setGravity(Gravity.CENTER_VERTICAL);
            int pad = isCard ? dp(14) : 0;
            box.setPadding(pad, pad, pad, pad);
            if (isCard || w.props.containsKey("bg")) {
                String defCardBg = currentThemeLight ? "#FFFFFF" : "#161B22";
                int bg = parseColor(strProp(w, "bg", scope, defCardBg), currentThemeLight ? 0xFFFFFFFF : 0xFF161B22);
                int rad = dp((int) longProp(w, "radius", scope, 14L));
                int brd = currentThemeLight ? 0xFFCBD5E1 : 0xFF30363D;
                box.setBackground(isCard ? roundBorderBg(bg, rad, dp(1), brd) : roundBg(bg, rad));
            }
            renderUiItems(w.children, box, scope, isRow, false);
            int gap = dp((int) longProp(w, "gap", scope, isRow ? 8L : 0L));
            if (gap > 0) {
                for (int i = 0; i < box.getChildCount() - 1; i++) {
                    ViewGroup.LayoutParams clp = box.getChildAt(i).getLayoutParams();
                    if (clp instanceof LinearLayout.LayoutParams) {
                        if (isRow) ((LinearLayout.LayoutParams) clp).rightMargin = gap;
                        else ((LinearLayout.LayoutParams) clp).bottomMargin = gap;
                    }
                }
            }
            lp.bottomMargin = parentStack ? 0 : dp(10);
            view = box;
        } else if ("input".equals(wt)) {
            final EditText et = new EditText(context);
            boolean multi = PxVm.toBool(evalProp(w, "multiline", scope, Boolean.FALSE)) || longProp(w, "lines", scope, 1L) > 1L;
            et.setSingleLine(!multi);
            if (multi) {
                int lns = (int) Math.max(3L, longProp(w, "lines", scope, 4L));
                et.setMinLines(lns);
                et.setGravity(Gravity.TOP | Gravity.START);
            } else {
                et.setGravity(Gravity.CENTER_VERTICAL);
                String inType = strProp(w, "type", scope, "").toLowerCase(Locale.US);
                if ("number".equals(inType) || "num".equals(inType) || "ank".equals(inType)) {
                    et.setInputType(android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_FLAG_SIGNED);
                } else if ("decimal".equals(inType) || "dec".equals(inType)) {
                    et.setInputType(android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL | android.text.InputType.TYPE_NUMBER_FLAG_SIGNED);
                } else if ("password".equals(inType) || "pass".equals(inType) || "gupt".equals(inType)) {
                    et.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
                } else if ("email".equals(inType)) {
                    et.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
                } else if ("phone".equals(inType)) {
                    et.setInputType(android.text.InputType.TYPE_CLASS_PHONE);
                }
            }
            et.setTextColor(parseColor(strProp(w, "color", scope, currentThemeLight ? "#0F172A" : "#FFFFFF"), currentThemeLight ? 0xFF0F172A : Color.WHITE));
            et.setHintTextColor(currentThemeLight ? 0xFF64748B : 0xFF8B949E);
            et.setHint(strProp(w, "hint", scope, ""));
            et.setTextSize(TypedValue.COMPLEX_UNIT_SP, (float) longProp(w, "size", scope, 15L));
            et.setMinHeight(dp(44));
            et.setPadding(dp(14), dp(10), dp(14), dp(10));
            int inBg = parseColor(strProp(w, "bg", scope, currentThemeLight ? "#FFFFFF" : "#0D1117"), currentThemeLight ? 0xFFFFFFFF : 0xFF0D1117);
            int inRad = dp((int) longProp(w, "radius", scope, multi ? 14L : 22L));
            int inBrd = parseColor(strProp(w, "border", scope, currentThemeLight ? "#CBD5E1" : "#30363D"), currentThemeLight ? 0xFFCBD5E1 : 0xFF30363D);
            et.setBackground(roundBorderBg(inBg, inRad, dp(1), inBrd));
            if (!w.positionalArgs.isEmpty() && w.positionalArgs.get(0) instanceof PxAst.IdentExpr) {
                final String bindVar = ((PxAst.IdentExpr) w.positionalArgs.get(0)).name;
                final boolean[] syncing = new boolean[1];
                bindReactive(new Runnable() {
                    @Override public void run() {
                        String val = PxVm.toStr(vm.readVar(scope, bindVar));
                        if (!et.getText().toString().equals(val)) {
                            syncing[0] = true;
                            et.setText(val);
                            et.setSelection(val.length());
                            syncing[0] = false;
                        }
                    }
                });
                et.addTextChangedListener(new TextWatcher() {
                    @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
                    @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
                    @Override public void afterTextChanged(Editable s) {
                        if (!syncing[0]) {
                            syncing[0] = true;
                            vm.writeVar(scope, bindVar, s == null ? "" : s.toString());
                            syncing[0] = false;
                        }
                    }
                });
            }
            lp.bottomMargin = parentRow ? 0 : dp(10);
            view = et;
        } else if ("button".equals(wt) || "btn".equals(wt)) {
            final TextView btn = new TextView(context);
            btn.setGravity(Gravity.CENTER);
            btn.setTypeface(Typeface.DEFAULT_BOLD);
            btn.setSingleLine(true);
            btn.setEllipsize(TextUtils.TruncateAt.END);
            btn.setTextColor(parseColor(strProp(w, "color", scope, "#FFFFFF"), Color.WHITE));
            btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, (float) longProp(w, "size", scope, 14L));
            btn.setPadding(dp(16), dp(11), dp(16), dp(11));
            btn.setBackground(roundBg(parseColor(strProp(w, "bg", scope, "#238636"), 0xFF238636),
            dp((int) longProp(w, "radius", scope, 14L))));
            if (!w.positionalArgs.isEmpty()) {
                final PxAst.Expr lbl = w.positionalArgs.get(0);
                bindReactive(new Runnable() {
                    @Override public void run() { btn.setText(PxVm.toStr(vm.evalExpr(lbl, scope))); }
                });
            } else {
                btn.setText("Button");
            }
            lp.bottomMargin = parentRow ? 0 : dp(10);
            view = btn;
        } else if ("icon".equals(wt) || "fab".equals(wt)) {
            boolean isFab = "fab".equals(wt);
            PxIconView iv = new PxIconView(context);
            if (analysis != null && analysis.entryModule != null) iv.setProjectDir(analysis.entryModule.dir);
            String icName = !w.positionalArgs.isEmpty()
            ? PxVm.toStr(vm.evalExpr(w.positionalArgs.get(0), scope))
            : strProp(w, "icon", scope, isFab ? "add" : "star");
            iv.setIcon(icName);
            iv.setIconColor(parseColor(strProp(w, "color", scope, "#FFFFFF"), Color.WHITE));
            int sz = dp((int) longProp(w, "size", scope, isFab ? 56L : 36L));
            iv.setPadding(dp(isFab ? 15 : 7), dp(isFab ? 15 : 7), dp(isFab ? 15 : 7), dp(isFab ? 15 : 7));
            if (isFab || w.props.containsKey("bg")) {
                GradientDrawable gd = new GradientDrawable();
                gd.setShape(GradientDrawable.OVAL);
                gd.setColor(parseColor(strProp(w, "bg", scope, "#2962FF"), 0xFF2962FF));
                iv.setBackground(gd);
            }
            lp.width = sz; lp.height = sz;
            if (lp instanceof LinearLayout.LayoutParams) ((LinearLayout.LayoutParams) lp).weight = 0f;
            lp.bottomMargin = 0;
            view = iv;
        } else if ("image".equals(wt) || "img".equals(wt)) {
            final ImageView iv = new ImageView(context);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            lp.height = dp((int) longProp(w, "height", scope, 200L));
            lp.bottomMargin = parentStack ? 0 : dp(10);
            final PxAst.Expr srcExpr = !w.positionalArgs.isEmpty() ? w.positionalArgs.get(0) : w.props.get("src");
            if (srcExpr != null) {
                bindReactive(new Runnable() {
                    @Override public void run() { loadImageAsync(iv, PxVm.toStr(vm.evalExpr(srcExpr, scope))); }
                });
            }
            view = iv;
        } else if ("video".equals(wt)) {
            final PxVideoView vv = new PxVideoView(context);
            lp.height = dp((int) longProp(w, "height", scope, 230L));
            lp.bottomMargin = parentStack ? 0 : dp(10);
            final PxAst.Expr srcExpr = !w.positionalArgs.isEmpty() ? w.positionalArgs.get(0) : w.props.get("src");
            if (srcExpr != null) {
                bindReactive(new Runnable() {
                    @Override public void run() {
                        String u = PxVm.toStr(vm.evalExpr(srcExpr, scope));
                        if (!u.isEmpty()) vv.play(u);
                    }
                });
            }
            view = vv;
        } else if ("canvas".equals(wt)) {
            PxCanvasView cv = new PxCanvasView(context);
            cv.setCanvasBackground(parseColor(strProp(w, "bg", scope, "#0D1117"), 0xFF0D1117));
            if (w.props.containsKey("radius")) cv.setCornerRadiusDp((float) longProp(w, "radius", scope, 16L));
            lp.height = dp((int) longProp(w, "height", scope, 260L));
            lp.bottomMargin = parentStack ? 0 : dp(10);
            if (!widgetsById.containsKey("__default_canvas__")) widgetsById.put("__default_canvas__", cv);
            view = cv;
        } else if ("toggle".equals(wt)) {
            final Switch sw = new Switch(context);
            sw.setTextColor(currentThemeLight ? 0xFF0F172A : Color.WHITE);
            if (!w.positionalArgs.isEmpty()) {
                final PxAst.Expr lblE = w.positionalArgs.get(0);
                bindReactive(new Runnable() {
                    @Override public void run() { sw.setText(PxVm.toStr(vm.evalExpr(lblE, scope))); }
                });
            }
            if (w.props.containsKey("value")) {
                final PxAst.Expr valE = w.props.get("value");
                bindReactive(new Runnable() {
                    @Override public void run() {
                        boolean v = PxVm.toBool(vm.evalExpr(valE, scope));
                        if (sw.isChecked() != v) {
                            sw.setTag(Boolean.TRUE);
                            sw.setChecked(v);
                            sw.setTag(null);
                        }
                    }
                });
            }
            view = sw;
        } else if ("slider".equals(wt) || "bar".equals(wt)) {
            final ProgressBar pb = "slider".equals(wt)
            ? new SeekBar(context)
            : new ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal);
            pb.setMax((int) Math.max(1L, longProp(w, "max", scope, 100L)));
            if (w.props.containsKey("value")) {
                final PxAst.Expr valE = w.props.get("value");
                bindReactive(new Runnable() {
                    @Override public void run() {
                        int v = (int) PxVm.toLong(vm.evalExpr(valE, scope));
                        if (pb.getProgress() != v) pb.setProgress(v);
                    }
                });
            }
            view = pb;
        } else if ("web".equals(wt) || "webview".equals(wt) || "flutter".equals(wt)) {
            final WebView wv = new WebView(context);
            WebSettings ws = wv.getSettings();
            ws.setJavaScriptEnabled(true);
            ws.setDomStorageEnabled(true);
            wv.setWebViewClient(new WebViewClient());
            wv.setWebChromeClient(new android.webkit.WebChromeClient());
            wv.addJavascriptInterface(new Object() {
                @android.webkit.JavascriptInterface
                public void call(String fn, String arg) { invokeFnAsync(fn, arg); }
                @android.webkit.JavascriptInterface
                public void toast(String msg) { showBanner(msg); }
            }, "px");
            lp.height = dp((int) longProp(w, "height", scope, 360L));
            final PxAst.Expr srcExpr = !w.positionalArgs.isEmpty() ? w.positionalArgs.get(0) : w.props.get("src");
            if (srcExpr != null) {
                bindReactive(new Runnable() {
                    @Override public void run() {
                        String u = PxVm.toStr(vm.evalExpr(srcExpr, scope)).trim();
                        if (u.startsWith("<")) wv.loadDataWithBaseURL("https://primx.local/", u, "text/html", "UTF-8", null);
                        else if (!u.isEmpty()) wv.loadUrl(u);
                    }
                });
            }
            view = wv;
        } else if ("xml".equals(wt)) {
            final FrameLayout xmlHost = new FrameLayout(context);
            final PxAst.Expr xmlExpr = !w.positionalArgs.isEmpty() ? w.positionalArgs.get(0) : w.props.get("src");
            if (xmlExpr != null) {
                bindReactive(new Runnable() {
                    @Override public void run() {
                        xmlHost.removeAllViews();
                        View inflated = buildXmlNodeView(PxVm.toStr(vm.evalExpr(xmlExpr, scope)));
                        if (inflated != null) xmlHost.addView(inflated, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                    }
                });
            }
            lp.bottomMargin = parentStack ? 0 : dp(10);
            view = xmlHost;
        } else if ("spacer".equals(wt)) {
            view = new View(context);
            if (parentRow && lp instanceof LinearLayout.LayoutParams) { lp.width = 0; lp.height = dp(1); ((LinearLayout.LayoutParams) lp).weight = 1f; }
            else lp.height = dp((int) longProp(w, "size", scope, 12L));
        } else if ("divider".equals(wt)) {
            view = new View(context);
            view.setBackgroundColor(parseColor(strProp(w, "color", scope, currentThemeLight ? "#CBD5E1" : "#30363D"), currentThemeLight ? 0xFFCBD5E1 : 0xFF30363D));
            lp.height = dp(1);
            lp.bottomMargin = dp(8);
        } else if ("hero".equals(wt)) {
            LinearLayout hero = new LinearLayout(context);
            hero.setOrientation(LinearLayout.VERTICAL);
            int hp = dp((int) longProp(w, "padding", scope, 20L));
            hero.setPadding(hp, hp, hp, hp);
            int hRad = dp((int) longProp(w, "radius", scope, 18L));
            String gradSpec = strProp(w, "gradient", scope, w.props.containsKey("bg") ? "" : "#2563EB,#7C3AED");
            if (!gradSpec.isEmpty()) {
                hero.setBackground(PxLiveWidgets.gradientBg(gradSpec, hRad, 0, 0));
            } else {
                hero.setBackground(roundBg(parseColor(strProp(w, "bg", scope, "#2563EB"), 0xFF2563EB), hRad));
            }
            if (Build.VERSION.SDK_INT >= 21) hero.setElevation(dp((int) longProp(w, "shadow", scope, 6L)));
            if (!w.positionalArgs.isEmpty()) {
                TextView ht = makeTextView(w.positionalArgs.get(0), w, scope, 22f, true, "#FFFFFF");
                hero.addView(ht);
            }
            if (w.props.containsKey("subtitle")) {
                final TextView sub = new TextView(context);
                sub.setTextColor(0xFFE2E8F0);
                sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
                sub.setPadding(0, dp(6), 0, dp(w.children.isEmpty() ? 0 : 12));
                final PxAst.Expr subE = w.props.get("subtitle");
                bindReactive(new Runnable() {
                    @Override public void run() { sub.setText(PxVm.toStr(vm.evalExpr(subE, scope))); }
                });
                hero.addView(sub);
            }
            renderUiItems(w.children, hero, scope, false, false);
            lp.bottomMargin = parentStack ? 0 : dp(12);
            view = hero;
        } else if ("avatar".equals(wt)) {
            int sz = dp((int) longProp(w, "size", scope, 48L));
            String srcVal = !w.positionalArgs.isEmpty()
                    ? PxVm.toStr(vm.evalExpr(w.positionalArgs.get(0), scope)).trim()
                    : strProp(w, "src", scope, "P");
            boolean isMedia = srcVal.startsWith("http://") || srcVal.startsWith("https://")
                    || srcVal.startsWith("content://") || srcVal.startsWith("<")
                    || srcVal.contains("/") || srcVal.endsWith(".png") || srcVal.endsWith(".jpg") || srcVal.endsWith(".xml");
            GradientDrawable avBg = new GradientDrawable();
            avBg.setShape(GradientDrawable.OVAL);
            avBg.setColor(parseColor(strProp(w, "bg", scope, "#2563EB"), 0xFF2563EB));
            if (isMedia) {
                final ImageView av = new ImageView(context);
                av.setScaleType(ImageView.ScaleType.CENTER_CROP);
                av.setBackground(avBg);
                if (Build.VERSION.SDK_INT >= 21) av.setClipToOutline(true);
                final PxAst.Expr srcE = !w.positionalArgs.isEmpty() ? w.positionalArgs.get(0) : w.props.get("src");
                if (srcE != null) {
                    bindReactive(new Runnable() {
                        @Override public void run() { loadImageAsync(av, PxVm.toStr(vm.evalExpr(srcE, scope))); }
                    });
                }
                view = av;
            } else {
                final TextView av = new TextView(context);
                av.setGravity(Gravity.CENTER);
                av.setTypeface(Typeface.DEFAULT_BOLD);
                av.setTextColor(parseColor(strProp(w, "color", scope, "#FFFFFF"), Color.WHITE));
                av.setTextSize(TypedValue.COMPLEX_UNIT_SP, Math.max(12f, longProp(w, "size", scope, 48L) * 0.38f));
                av.setBackground(avBg);
                String init = srcVal.isEmpty() ? "P" : srcVal.substring(0, Math.min(2, srcVal.length())).toUpperCase(Locale.US);
                av.setText(init);
                view = av;
            }
            lp.width = sz;
            lp.height = sz;
            if (lp instanceof LinearLayout.LayoutParams) ((LinearLayout.LayoutParams) lp).weight = 0f;
            lp.bottomMargin = parentRow ? 0 : dp(8);
        } else if ("tabs".equals(wt)) {
            final android.widget.HorizontalScrollView hsv = new android.widget.HorizontalScrollView(context);
            hsv.setHorizontalScrollBarEnabled(false);
            final LinearLayout tabRow = new LinearLayout(context);
            tabRow.setOrientation(LinearLayout.HORIZONTAL);
            tabRow.setGravity(Gravity.CENTER_VERTICAL);
            tabRow.setPadding(dp(4), dp(4), dp(4), dp(4));
            tabRow.setBackground(roundBorderBg(
                    currentThemeLight ? 0xFFE2E8F0 : 0xFF161B22, dp(14), dp(1),
                    currentThemeLight ? 0xFFCBD5E1 : 0xFF30363D));
            hsv.addView(tabRow, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            final PxAst.Expr itemsExpr = !w.positionalArgs.isEmpty() ? w.positionalArgs.get(0) : null;
            final PxAst.Expr activeExpr = w.props.containsKey("active") ? w.props.get("active") : w.props.get("value");
            final List<PxAst.Stmt> tabChange = w.events.get("change");
            final int activeBg = parseColor(strProp(w, "bg", scope, "#2563EB"), 0xFF2563EB);
            bindReactive(new Runnable() {
                @Override public void run() {
                    tabRow.removeAllViews();
                    List<Object> tabItems = itemsExpr != null ? vm.toIterable(vm.evalExpr(itemsExpr, scope)) : Collections.<Object>emptyList();
                    final Object curSel = activeExpr != null ? vm.evalExpr(activeExpr, scope) : Long.valueOf(0L);
                    final boolean numMode = curSel instanceof Number;
                    long curIdx = numMode ? PxVm.toLong(curSel) : -1L;
                    String curStr = numMode ? "" : PxVm.toStr(curSel);
                    for (int ti = 0; ti < tabItems.size(); ti++) {
                        final int idx = ti;
                        final String lbl = PxVm.toStr(tabItems.get(ti));
                        boolean isSel = numMode ? (curIdx == idx) : curStr.equals(lbl);
                        TextView tv = new TextView(context);
                        tv.setText(lbl);
                        tv.setSingleLine(true);
                        tv.setTypeface(Typeface.DEFAULT_BOLD);
                        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
                        tv.setPadding(dp(16), dp(9), dp(16), dp(9));
                        tv.setTextColor(isSel ? Color.WHITE : (currentThemeLight ? 0xFF475569 : 0xFF94A3B8));
                        if (isSel) tv.setBackground(roundBg(activeBg, dp(11)));
                        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                        if (ti < tabItems.size() - 1) tlp.rightMargin = dp(4);
                        if (tabChange != null && !tabChange.isEmpty()) {
                            tv.setOnClickListener(new View.OnClickListener() {
                                @Override public void onClick(View v) {
                                    if (stopped || worker.isShutdown()) return;
                                    worker.execute(new Runnable() {
                                        @Override public void run() {
                                            if (stopped) return;
                                            try {
                                                PxVm.Scope evSc = new PxVm.Scope(scope, false);
                                                evSc.vars.put("value", numMode ? (Object) Long.valueOf(idx) : lbl);
                                                evSc.vars.put("index", Long.valueOf(idx));
                                                evSc.vars.put("label", lbl);
                                                vm.execBlock(tabChange, evSc);
                                            } catch (Throwable t) { if (!stopped) reportError(formatErr(t)); }
                                        }
                                    });
                                }
                            });
                        }
                        tabRow.addView(tv, tlp);
                    }
                }
            });
            lp.bottomMargin = parentRow ? 0 : dp(12);
            view = hsv;
        } else if ("chip".equals(wt) || "badge".equals(wt)) {
            boolean isBadge = "badge".equals(wt);
            final TextView tv = new TextView(context);
            tv.setTextColor(parseColor(strProp(w, "color", scope, isBadge ? "#FFFFFF" : "#C9D1D9"), isBadge ? Color.WHITE : 0xFFC9D1D9));
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, (float) longProp(w, "size", scope, isBadge ? 11L : 13L));
            tv.setTypeface(Typeface.DEFAULT_BOLD);
            tv.setGravity(Gravity.CENTER);
            tv.setSingleLine(true);
            int pxH = dp(isBadge ? 2 : 6), pxV = dp(isBadge ? 4 : 12);
            tv.setPadding(pxV, pxH, pxV, pxH);
            tv.setBackground(roundBorderBg(
            parseColor(strProp(w, "bg", scope, isBadge ? "#E74C3C" : "#21262D"), isBadge ? 0xFFE74C3C : 0xFF21262D),
            dp((int) longProp(w, "radius", scope, 12L)),
            isBadge ? 0 : dp(1),
            parseColor(strProp(w, "border", scope, "#30363D"), 0xFF30363D)
            ));
            PxAst.Expr lblExpr = !w.positionalArgs.isEmpty() ? w.positionalArgs.get(0) : null;
            if (lblExpr != null) {
                bindReactive(new Runnable() {
                    @Override public void run() { tv.setText(PxVm.toStr(vm.evalExpr(lblExpr, scope))); }
                });
            } else tv.setText(isBadge ? "1" : "Chip");
            lp.width = ViewGroup.LayoutParams.WRAP_CONTENT;
            if (lp instanceof LinearLayout.LayoutParams) ((LinearLayout.LayoutParams) lp).weight = 0f;
            lp.bottomMargin = (parentRow || parentStack) ? 0 : dp(8);
            view = tv;
        } else {
            PxAst.Expr txtExpr = !w.positionalArgs.isEmpty() ? w.positionalArgs.get(0) : null;
            view = makeTextView(txtExpr, w, scope, 15f, false, currentThemeLight ? "#0F172A" : "#F0F6FC");
            lp.bottomMargin = (parentRow || parentStack) ? 0 : dp(6);
        }

        if (w.props.containsKey("width")) {
            String ws = strProp(w, "width", scope, "");
            if ("wrap".equals(ws)) lp.width = ViewGroup.LayoutParams.WRAP_CONTENT;
            else if ("full".equals(ws)) lp.width = ViewGroup.LayoutParams.MATCH_PARENT;
            else if (!ws.isEmpty()) lp.width = dp((int) PxVm.toLong(ws));
            if (lp instanceof LinearLayout.LayoutParams) ((LinearLayout.LayoutParams) lp).weight = 0f;
        }
        if (w.props.containsKey("height")) {
            long h = longProp(w, "height", scope, 0L);
            if (h > 0) {
                lp.height = dp((int) h);
                if (lp instanceof LinearLayout.LayoutParams) ((LinearLayout.LayoutParams) lp).weight = 0f;
            }
        }
        view.setLayoutParams(lp);
        applyProStyleProps(view, lp, w, scope);

        String id = strProp(w, "id", scope, "");
        if (!id.isEmpty()) widgetsById.put(id, view);

        final List<PxAst.Stmt> tapBody = w.events.get("tap") != null ? w.events.get("tap") : w.events.get("click");
        if (tapBody != null && !tapBody.isEmpty()) {
            view.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { runEventAsync(tapBody, scope); }
            });
        }
        final List<PxAst.Stmt> changeBody = w.events.get("change");
        if (changeBody != null && !changeBody.isEmpty() && view instanceof CompoundButton) {
            ((CompoundButton) view).setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
                @Override public void onCheckedChanged(CompoundButton b, final boolean c) {
                    if (Boolean.TRUE.equals(b.getTag()) || stopped || worker.isShutdown()) return;
                    worker.execute(new Runnable() {
                        @Override public void run() {
                            if (stopped) return;
                            try {
                                PxVm.Scope evSc = new PxVm.Scope(scope, false);
                                evSc.vars.put("value", Boolean.valueOf(c));
                                vm.execBlock(changeBody, evSc);
                            } catch (Throwable t) { if (!stopped) reportError(formatErr(t)); }
                        }
                    });
                }
            });
        }
        if (changeBody != null && !changeBody.isEmpty() && view instanceof SeekBar) {
            ((SeekBar) view).setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override public void onProgressChanged(SeekBar sb, final int progress, boolean fromUser) {
                    if (!fromUser || stopped || worker.isShutdown()) return;
                    worker.execute(new Runnable() {
                        @Override public void run() {
                            if (stopped) return;
                            try {
                                PxVm.Scope evSc = new PxVm.Scope(scope, false);
                                evSc.vars.put("value", Long.valueOf(progress));
                                vm.execBlock(changeBody, evSc);
                            } catch (Throwable t) { if (!stopped) reportError(formatErr(t)); }
                        }
                    });
                }
                @Override public void onStartTrackingTouch(SeekBar sb) {}
                @Override public void onStopTrackingTouch(SeekBar sb) {}
            });
        }
        final List<PxAst.Stmt> touchBody = w.events.get("touch");
        if (touchBody != null && !touchBody.isEmpty() && view instanceof PxCanvasView) {
            ((PxCanvasView) view).setOnCanvasTouchListener(new PxCanvasView.OnCanvasTouchListener() {
                @Override public void onTouch(final long xDp, final long yDp, final boolean down) {
                    if (stopped || worker.isShutdown()) return;
                    worker.execute(new Runnable() {
                        @Override public void run() {
                            if (stopped) return;
                            try {
                                PxVm.Scope evSc = new PxVm.Scope(scope, false);
                                evSc.vars.put("x", Long.valueOf(xDp));
                                evSc.vars.put("y", Long.valueOf(yDp));
                                evSc.vars.put("down", Boolean.valueOf(down));
                                vm.execBlock(touchBody, evSc);
                            } catch (Throwable t) { if (!stopped) reportError(formatErr(t)); }
                        }
                    });
                }
            });
        }
        return view;
    }

    private View buildVirtualList(final PxAst.Expr dataExpr,
    final String itemVar,
    final List<PxAst.UiItem> rowItems,
    PxAst.UiWidget w,
    final PxVm.Scope scope) {
        final ListView lv = new ListView(context);
        lv.setDivider(new ColorDrawable(Color.TRANSPARENT));
        lv.setDividerHeight(dp((int) longProp(w, "gap", scope, 0L)));
        lv.setCacheColorHint(Color.TRANSPARENT);
        lv.setSelector(new ColorDrawable(Color.TRANSPARENT));
        final List<Object> data = new ArrayList<Object>();
        final BaseAdapter adapter = new BaseAdapter() {
            @Override public int getCount() { return data.size(); }
            @Override public Object getItem(int position) { return data.get(position); }
            @Override public long getItemId(int position) { return position; }
            @Override public View getView(int position, View convertView, ViewGroup parent) {
                LinearLayout rowRoot;
                if (convertView instanceof LinearLayout) {
                    rowRoot = (LinearLayout) convertView;
                    Object tag = rowRoot.getTag();
                    if (tag instanceof ReactiveBinding) disposeChildren((ReactiveBinding) tag);
                    rowRoot.removeAllViews();
                } else {
                    rowRoot = new LinearLayout(context);
                    rowRoot.setOrientation(LinearLayout.VERTICAL);
                    rowRoot.setLayoutParams(new AbsListView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                }
                ReactiveBinding rowOwner = new ReactiveBinding(null);
                rowRoot.setTag(rowOwner);
                Set<String> prevTracker = activeReadTracker;
                ReactiveBinding prevOwner = activeOwner;
                activeReadTracker = null;
                activeOwner = rowOwner;
                try {
                    PxVm.Scope itemScope = new PxVm.Scope(scope, false);
                    itemScope.vars.put(itemVar, data.get(position));
                    if (!"index".equals(itemVar)) itemScope.vars.put("index", Long.valueOf(position));
                    renderUiItems(rowItems, rowRoot, itemScope, false, false);
                } finally {
                    activeReadTracker = prevTracker;
                    activeOwner = prevOwner;
                }
                return rowRoot;
            }
        };
        lv.setAdapter(adapter);
        bindReactive(new Runnable() {
            @Override public void run() {
                List<Object> next = vm.toIterable(vm.evalExpr(dataExpr, scope));
                data.clear();
                data.addAll(next);
                adapter.notifyDataSetChanged();
            }
        });
        return lv;
    }

    private TextView makeTextView(final PxAst.Expr expr, PxAst.UiWidget w, final PxVm.Scope scope,
    float defSp, boolean defBold, String defCol) {
        final TextView tv = new TextView(context);
        tv.setTextColor(parseColor(strProp(w, "color", scope, defCol), Color.WHITE));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, (float) longProp(w, "size", scope, (long) defSp));
        if (PxVm.toBool(evalProp(w, "bold", scope, Boolean.valueOf(defBold)))) tv.setTypeface(Typeface.DEFAULT_BOLD);
        if (expr != null) {
            bindReactive(new Runnable() {
                @Override public void run() { tv.setText(PxVm.toStr(vm.evalExpr(expr, scope))); }
            });
        }
        return tv;
    }

    private void bindReactive(Runnable apply) {
        ReactiveBinding b = new ReactiveBinding(apply);
        bindings.add(b);
        if (activeOwner != null) activeOwner.children.add(b);
        evalBinding(b);
    }

    private void disposeChildren(ReactiveBinding b) {
        for (int i = 0; i < b.children.size(); i++) {
            ReactiveBinding child = b.children.get(i);
            child.disposed = true;
            disposeChildren(child);
            bindings.remove(child);
        }
        b.children.clear();
    }

    private void evalBinding(ReactiveBinding b) {
        if (b.disposed) return;
        disposeChildren(b);
        Set<String> prev = activeReadTracker;
        ReactiveBinding prevOwner = activeOwner;
        Set<String> tracked = new HashSet<String>();
        activeReadTracker = tracked;
        activeOwner = b;
        try {
            b.apply.run();
        } catch (Throwable t) {
            if (!stopped) reportError(formatErr(t));
        } finally {
            activeReadTracker = prev;
            activeOwner = prevOwner;
        }
        b.deps.clear();
        b.deps.addAll(tracked);
    }

    private void scheduleReactiveFlush(String varName) {
        if (stopped) return;
        synchronized (dirtyVars) {
            dirtyVars.add(varName);
            if (flushScheduled) return;
            flushScheduled = true;
        }
        mainHandler.post(new Runnable() {
            @Override public void run() {
                Set<String> batch;
                synchronized (dirtyVars) {
                    batch = new HashSet<String>(dirtyVars);
                    dirtyVars.clear();
                    flushScheduled = false;
                }
                if (stopped || batch.isEmpty()) return;
                List<ReactiveBinding> snap = new ArrayList<ReactiveBinding>(bindings);
                for (int i = 0; i < snap.size(); i++) {
                    ReactiveBinding b = snap.get(i);
                    if (b.disposed) continue;
                    for (String d : batch) {
                        if (b.deps.contains(d)) { evalBinding(b); break; }
                    }
                }
            }
        });
    }

    private void runEventAsync(final List<PxAst.Stmt> body, final PxVm.Scope parentScope) {
        worker.execute(new Runnable() {
            @Override public void run() {
                if (stopped) return;
                try { vm.execBlock(body, new PxVm.Scope(parentScope, false)); }
                catch (Throwable t) { if (!stopped) reportError(formatErr(t)); }
            }
        });
    }

    private void invokeFnAsync(final String fnName, final Object arg) {
        if (stopped || worker.isShutdown()) return;
        worker.execute(new Runnable() {
            @Override public void run() {
                if (stopped) return;
                try {
                    List<Object> a = new ArrayList<Object>();
                    if (arg != null) a.add(arg);
                    vm.invokeByName(fnName, a, screenScope);
                } catch (Throwable t) {
                    if (!stopped) reportError(formatErr(t));
                }
            }
        });
    }

    private void navigateTo(String screenName, Object payload) {
        final PxAst.ScreenDecl target = analysis.allScreens.get(screenName);
        if (target == null) { showBanner("Screen not found: " + screenName); return; }
        if (!currentScreenName.isEmpty() && !currentScreenName.equals(screenName)) {
            navStack.push(new NavEntry(currentScreenName, currentNavArg));
        }
        currentNavArg = payload;
        mainHandler.post(new Runnable() {
            @Override public void run() { renderScreen(target); }
        });
    }

    public boolean navigateBack() {
        if (navStack.isEmpty()) return false;
        final NavEntry prev = navStack.pop();
        final PxAst.ScreenDecl target = analysis.allScreens.get(prev.screenName);
        if (target == null) return false;
        currentNavArg = prev.payload;
        mainHandler.post(new Runnable() {
            @Override public void run() { renderScreen(target); }
        });
        return true;
    }

    private void loadImageAsync(final ImageView iv, final String src) {
        if (src == null || src.trim().isEmpty()) return;
        final String key = src.trim();
        iv.setTag(key);
        Bitmap cached = imageCache.get(key);
        if (cached != null && !cached.isRecycled()) { iv.setImageBitmap(cached); return; }
        mediaPool.execute(new Runnable() {
            @Override public void run() {
                Bitmap bmp = null;
                try {
                    if (key.endsWith(".mp4") || key.endsWith(".mkv") || key.contains("/video/media")) {
                        MediaMetadataRetriever mmr = new MediaMetadataRetriever();
                        try {
                            if (key.startsWith("content://")) mmr.setDataSource(context, Uri.parse(key));
                            else mmr.setDataSource(key);
                            bmp = mmr.getFrameAtTime(1000000L);
                        } finally {
                            try {
                                if (Build.VERSION.SDK_INT >= 29) mmr.close();
                                else mmr.release();
                            } catch (Throwable ignored) {}
                        }
                    } else if (key.startsWith("http://") || key.startsWith("https://")) {
                        InputStream is = new URL(key).openStream();
                        bmp = BitmapFactory.decodeStream(is);
                        is.close();
                    } else if (key.startsWith("content://")) {
                        InputStream is = context.getContentResolver().openInputStream(Uri.parse(key));
                        if (is != null) { bmp = BitmapFactory.decodeStream(is); is.close(); }
                    } else {
                        File projDir = (analysis != null && analysis.entryModule != null) ? analysis.entryModule.dir : null;
                        File local = new File(key);
                        if (!local.isFile() && projDir != null) {
                            File[] cands = { new File(projDir, key), new File(projDir, "assets/" + key),
                                    new File(projDir, "images/" + key), new File(projDir, "vector/" + key) };
                            for (File cf : cands) if (cf.isFile()) { local = cf; break; }
                        }
                        if (local.isFile()) {
                            if (local.getName().toLowerCase(Locale.US).endsWith(".xml")) {
                                bmp = PxApkPacker.renderVectorXmlToBitmap(new String(PxApkPacker.readBytes(local), "UTF-8"), 256);
                            } else {
                                bmp = BitmapFactory.decodeFile(local.getAbsolutePath());
                            }
                        } else if (key.startsWith("<")) {
                            bmp = PxApkPacker.renderVectorXmlToBitmap(key, 256);
                        } else {
                            String[] aNames = { key, "images/" + key, "vector/" + key };
                            for (String an : aNames) {
                                try {
                                    InputStream ais = context.getAssets().open(an);
                                    bmp = BitmapFactory.decodeStream(ais);
                                    ais.close();
                                    if (bmp != null) break;
                                } catch (Throwable ignored) {}
                            }
                        }
                    }
                } catch (Throwable ignored) {}
                if (bmp != null) {
                    imageCache.put(key, bmp);
                    final Bitmap fb = bmp;
                    mainHandler.post(new Runnable() {
                        @Override public void run() { if (key.equals(iv.getTag())) iv.setImageBitmap(fb); }
                    });
                }
            }
        });
    }

    private void attachBanner() {
        bannerView = new TextView(context);
        bannerView.setTextColor(Color.WHITE);
        bannerView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        bannerView.setTypeface(Typeface.DEFAULT_BOLD);
        bannerView.setPadding(dp(20), dp(12), dp(20), dp(12));
        bannerView.setBackground(roundBg(0xFF1F6FEB, dp(24)));
        bannerView.setVisibility(View.GONE);
        FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        bp.topMargin = dp(18);
        rootHost.addView(bannerView, bp);
    }

    private void showBanner(final String msg) {
        mainHandler.post(new Runnable() {
            @Override public void run() {
                if (bannerView == null) return;
                bannerView.setText(msg == null ? "" : msg);
                bannerView.setVisibility(View.VISIBLE);
                if (hideBannerTask != null) mainHandler.removeCallbacks(hideBannerTask);
                hideBannerTask = new Runnable() {
                    @Override public void run() { if (bannerView != null) bannerView.setVisibility(View.GONE); }
                };
                mainHandler.postDelayed(hideBannerTask, 2200L);
            }
        });
    }

    private String formatErr(Throwable t) {
        if (t == null) return "Runtime error";
        String m = t.getMessage();
        return (m != null && !m.isEmpty()) ? m : t.getClass().getSimpleName();
    }

    private void reportError(final String err) {
        final String msg = (err == null || err.isEmpty()) ? "Runtime error" : err;
        showBanner(msg);
        if (logListener != null) mainHandler.post(new Runnable() {
            @Override public void run() { logListener.onError(msg); }
        });
    }

    private void releaseVideos() {
        for (View v : widgetsById.values()) {
            if (v instanceof PxVideoView) ((PxVideoView) v).release();
        }
    }

    public void shutdown() {
        saveHotState();
        stopped = true;
        releaseVideos();
        imageCache.evictAll();
        vm.shutdown();
        modules.shutdown();
        mediaPool.shutdownNow();
        worker.shutdownNow();
    }

    private boolean isHotReloadEnabled() {
        if (analysis == null || analysis.program == null || analysis.program.appConfig == null) return true;
        PxAst.Expr e = analysis.program.appConfig.props.get("hot_reload");
        return !(e instanceof PxAst.LiteralExpr && Boolean.FALSE.equals(((PxAst.LiteralExpr) e).value));
    }

    private void saveHotState() {
        if (!isHotReloadEnabled() || screenScope == null || currentScreenName == null || currentScreenName.isEmpty()) return;
        String k = hotStateKey + "#" + currentScreenName;
        synchronized (HOT_STATE_CACHE) {
            Map<String, Object> snap = new HashMap<String, Object>();
            synchronized (screenScope.vars) {
                for (Map.Entry<String, Object> en : screenScope.vars.entrySet()) {
                    Object v = en.getValue();
                    if (v == null || v instanceof String || v instanceof Number || v instanceof Boolean
                    || v instanceof PxVm.PxList || v instanceof PxVm.PxMap) {
                        snap.put(en.getKey(), v);
                    }
                }
            }
            HOT_STATE_CACHE.put(k, snap);
        }
    }

    private Object loadHotState(String screenName, String varName) {
        if (!isHotReloadEnabled() || screenName == null || varName == null) return null;
        synchronized (HOT_STATE_CACHE) {
            Map<String, Object> snap = HOT_STATE_CACHE.get(hotStateKey + "#" + screenName);
            return snap != null ? snap.get(varName) : null;
        }
    }

    private View buildGridWidget(final PxAst.UiWidget w, final PxVm.Scope scope) {
        final int cols = (int) Math.max(1L, Math.min(6L, !w.positionalArgs.isEmpty()
        ? PxVm.toLong(vm.evalExpr(w.positionalArgs.get(0), scope)) : longProp(w, "cols", scope, 2L)));
        final int gap = dp((int) longProp(w, "gap", scope, 8L));
        final LinearLayout grid = new LinearLayout(context);
        grid.setOrientation(LinearLayout.VERTICAL);
        if (w.children.size() == 1 && w.children.get(0) instanceof PxAst.UiFor) {
            final PxAst.UiFor uf = (PxAst.UiFor) w.children.get(0);
            bindReactive(new Runnable() {
                @Override public void run() {
                    grid.removeAllViews();
                    List<Object> list = vm.toIterable(vm.evalExpr(uf.iterable, scope));
                    List<View> cells = new ArrayList<View>();
                    for (int i = 0; i < list.size(); i++) {
                        PxVm.Scope sc = new PxVm.Scope(scope, false);
                        sc.vars.put(uf.varName, list.get(i));
                        LinearLayout cell = new LinearLayout(context);
                        cell.setOrientation(LinearLayout.VERTICAL);
                        renderUiItems(uf.body, cell, sc, false, false);
                        cells.add(cell);
                    }
                    packGridRows(grid, cells, cols, gap);
                }
            });
        } else {
            List<View> cells = new ArrayList<View>();
            for (int i = 0; i < w.children.size(); i++) {
                PxAst.UiItem ci = w.children.get(i);
                if (ci instanceof PxAst.UiWidget) {
                    View cv = buildWidget((PxAst.UiWidget) ci, scope, false, false);
                    if (cv != null) cells.add(cv);
                }
            }
            packGridRows(grid, cells, cols, gap);
        }
        return grid;
    }

    private void packGridRows(LinearLayout grid, List<View> cells, int cols, int gap) {
        PxLiveWidgets.packGridRows(context, grid, cells, cols, gap);
    }

    private void applyProStyleProps(final View view, ViewGroup.MarginLayoutParams lp, PxAst.UiWidget w, final PxVm.Scope scope) {
        if (w.props.containsKey("padding")) {
            int p = dp((int) Math.max(0L, longProp(w, "padding", scope, 0L)));
            view.setPadding(p, p, p, p);
        }
        if (w.props.containsKey("margin")) {
            int mg = dp((int) Math.max(0L, longProp(w, "margin", scope, 0L)));
            lp.setMargins(mg, mg, mg, mg);
            view.setLayoutParams(lp);
        }
        if (w.props.containsKey("align")) {
            String al = strProp(w, "align", scope, "").toLowerCase(Locale.US);
            int gr = "center".equals(al) ? Gravity.CENTER
            : ("right".equals(al) || "end".equals(al)) ? (Gravity.END | Gravity.CENTER_VERTICAL)
            : (Gravity.START | Gravity.CENTER_VERTICAL);
            if (view instanceof TextView) ((TextView) view).setGravity(gr);
            else if (view instanceof LinearLayout) ((LinearLayout) view).setGravity(gr);
            if (lp instanceof FrameLayout.LayoutParams) {
                ((FrameLayout.LayoutParams) lp).gravity = gr;
                view.setLayoutParams(lp);
            }
        }
        if (w.props.containsKey("border")) {
            int bCol = parseColor(strProp(w, "border", scope, "#30363D"), 0xFF30363D);
            int bgCol = w.props.containsKey("bg") ? parseColor(strProp(w, "bg", scope, "#00000000"), Color.TRANSPARENT) : Color.TRANSPARENT;
            int rad = dp((int) longProp(w, "radius", scope, 12L));
            view.setBackground(roundBorderBg(bgCol, rad, dp(1), bCol));
        }
        if (w.props.containsKey("gradient")) {
            int rad = dp((int) longProp(w, "radius", scope, 14L));
            int sw = w.props.containsKey("border") ? dp(1) : 0;
            int sc = w.props.containsKey("border") ? parseColor(strProp(w, "border", scope, "#30363D"), 0xFF30363D) : 0;
            view.setBackground(PxLiveWidgets.gradientBg(strProp(w, "gradient", scope, "#2563EB,#7C3AED"), rad, sw, sc));
        }
        if (w.props.containsKey("shadow") && Build.VERSION.SDK_INT >= 21) {
            view.setElevation(dp((int) Math.max(0L, longProp(w, "shadow", scope, 4L))));
        }
        if (w.props.containsKey("font") && view instanceof TextView) {
            String fn = strProp(w, "font", scope, "").toLowerCase(Locale.US);
            int style = PxVm.toBool(evalProp(w, "bold", scope, Boolean.FALSE)) ? Typeface.BOLD : Typeface.NORMAL;
            if ("mono".equals(fn) || "code".equals(fn)) ((TextView) view).setTypeface(Typeface.MONOSPACE, style);
            else if ("serif".equals(fn)) ((TextView) view).setTypeface(Typeface.SERIF, style);
        }
        final PxAst.Expr scaleExpr = w.props.get("scale");
        if (scaleExpr != null) {
            bindReactive(new Runnable() {
                @Override public void run() {
                    float s = (float) PxVm.toDouble(vm.evalExpr(scaleExpr, scope));
                    view.setScaleX(s);
                    view.setScaleY(s);
                }
            });
        }
        final PxAst.Expr opExpr = w.props.get("opacity");
        if (opExpr != null) {
            bindReactive(new Runnable() {
                @Override public void run() {
                    float a = (float) Math.max(0.0, Math.min(1.0, PxVm.toDouble(vm.evalExpr(opExpr, scope))));
                    view.setAlpha(a);
                }
            });
        }
        final PxAst.Expr visExpr = w.props.get("visible");
        if (visExpr != null) {
            bindReactive(new Runnable() {
                @Override public void run() {
                    view.setVisibility(PxVm.toBool(vm.evalExpr(visExpr, scope)) ? View.VISIBLE : View.GONE);
                }
            });
        }
    }

    private Object evalProp(PxAst.UiWidget w, String k, PxVm.Scope sc, Object def) {
        PxAst.Expr e = w.props.get(k);
        return e == null ? def : vm.evalExpr(e, sc);
    }

    private String strProp(PxAst.UiWidget w, String k, PxVm.Scope sc, String def) {
        Object v = evalProp(w, k, sc, null);
        return v == null ? def : PxVm.toStr(v);
    }

    private long longProp(PxAst.UiWidget w, String k, PxVm.Scope sc, long def) {
        Object v = evalProp(w, k, sc, null);
        return v == null ? def : PxVm.toLong(v);
    }

    private View buildXmlNodeView(String rawOrPath) {
        return PxLiveWidgets.buildXmlNodeView(context, rawOrPath);
    }

    private int dp(int v) { return PxLiveWidgets.dp(context, v); }
    private int parseColor(String hex, int def) { return PxLiveWidgets.parseColor(hex, def); }
    private GradientDrawable roundBg(int col, int rad) { return PxLiveWidgets.roundBg(col, rad); }
    private GradientDrawable roundBorderBg(int col, int rad, int sw, int scol) { return PxLiveWidgets.roundBorderBg(col, rad, sw, scol); }

    public static final class PxVideoView extends PxLiveWidgets.PxVideoView {
        public PxVideoView(Context ctx) { super(ctx); }
    }

    public static final class PxCanvasView extends PxLiveWidgets.PxCanvasView {
        public PxCanvasView(Context ctx) { super(ctx); }
    }

    public static final class PxIconView extends PxLiveWidgets.PxIconView {
        public PxIconView(Context ctx) { super(ctx); }
    }
}