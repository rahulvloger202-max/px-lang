package com.primx.px;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class PxRamProjectChecker {

    public static final class RamIssue {
        public final String filePath;
        public final int line;
        public final int colStart;
        public final int colLen;
        public final String message;
        public final boolean isWarning;

        public RamIssue(String filePath, int line, int colStart, int colLen, String message, boolean isWarning) {
            this.filePath = filePath;
            this.line = Math.max(1, line);
            this.colStart = Math.max(0, colStart);
            this.colLen = Math.max(1, colLen);
            this.message = message;
            this.isWarning = isWarning;
        }
    }

    private static final class ScopeBox {
        final ScopeBox parent;
        final Set<String> names = new HashSet<String>();

        ScopeBox(ScopeBox parent) {
            this.parent = parent;
        }

        boolean has(String n) {
            for (ScopeBox c = this; c != null; c = c.parent) {
                if (c.names.contains(n)) return true;
            }
            return false;
        }

        void collectAll(Set<String> out) {
            for (ScopeBox c = this; c != null; c = c.parent) {
                out.addAll(c.names);
            }
        }
    }

    private static final Set<String> BUILTIN_GLOBALS = new HashSet<String>(Arrays.asList(
    "net", "http", "jaal", "json", "file", "fs", "faile", "db", "khata", "hw", "yantra",
    "sys", "tantra", "canvas", "chitra", "media", "awaz", "dialog", "sandesh",
    "android", "java", "timer", "samay", "crypto", "gupt", "sh", "nav", "disha",
    "server", "seva", "regex", "dt", "sock", "socket", "taar", "data", "stats", "aankda",
    "xml", "web", "flutter", "ml", "vec", "ai", "dimag", "game", "khel", "ws", "websocket",
    "print", "show", "dikhao", "likho", "bolo", "input", "pucho", "go", "jao", "async", "saath",
    "parallel", "ek_saath", "await", "intezaar", "sleep", "ruko", "eval", "chalao",
    "toNum", "ank", "toDec", "dashamlav", "toText", "shabd", "toFlag",
    "len", "lambai", "ginti", "random", "andaza", "abs", "sqrt", "vargmool",
    "pow", "min", "max", "upper", "bada", "lower", "chhota", "trim", "saaf",
    "startsWith", "endsWith", "indexOf", "substr", "round", "floor", "ceil",
    "sin", "cos", "tan", "atan2", "log", "exp", "isInstance", "contains", "shaamil",
    "replace", "badlo", "split", "tukde", "bytes", "keys", "kunji", "values", "maan",
    "range", "seema", "clone", "nakal", "merge", "milana", "unique", "anokha",
    "flatten", "seedha", "type", "prakar", "ord", "chr", "pass"
    ));

    private PxRamProjectChecker() {
    }

    public static List<RamIssue> checkSingleFileInRam(String filePath, String content) {
        File f = filePath != null ? new File(filePath) : null;
        File dir = f != null ? f.getParentFile() : null;
        return checkProjectInRam(dir, f, content);
    }

    public static List<RamIssue> checkProjectInRam(File projectDir, File activeFile, String unsavedContent) {
        List<RamIssue> out = new ArrayList<RamIssue>();
        Set<String> dedup = new HashSet<String>();
        List<File> pxFiles = new ArrayList<File>();
        if (projectDir != null && projectDir.isDirectory()) {
            collectPxFiles(projectDir, pxFiles);
        }
        if (activeFile != null && activeFile.getName().toLowerCase(Locale.US).endsWith(".px")) {
            boolean found = false;
            String actPath = safeCanon(activeFile);
            for (File f : pxFiles) {
                if (safeCanon(f).equals(actPath)) { found = true; break; }
            }
            if (!found) pxFiles.add(activeFile);
        }
        if (pxFiles.isEmpty()) return out;

        String actCanon = activeFile != null ? safeCanon(activeFile) : "";
        Map<String, String> ramFiles = new LinkedHashMap<String, String>();
        Map<String, String> nameToPath = new HashMap<String, String>();
        Map<String, String[]> pathToLines = new HashMap<String, String[]>();

        File entryFile = null;
        for (File f : pxFiles) {
            String abs = f.getAbsolutePath();
            boolean isAct = !actCanon.isEmpty() && safeCanon(f).equals(actCanon) && unsavedContent != null;
            String src = isAct ? unsavedContent : readUtf8(f);
            ramFiles.put(abs, src);
            ramFiles.put(f.getName(), src);
            nameToPath.put(f.getName(), abs);
            nameToPath.put(abs, abs);
            pathToLines.put(abs, splitLines(src));
            if (projectDir != null) {
                String pAbs = projectDir.getAbsolutePath();
                if (abs.startsWith(pAbs) && abs.length() > pAbs.length() + 1) {
                    String rel = abs.substring(pAbs.length() + 1).replace('\\', '/');
                    ramFiles.put(rel, src);
                    nameToPath.put(rel, abs);
                }
            }
            if ("main.px".equalsIgnoreCase(f.getName())) entryFile = f;
        }
        if (entryFile == null) entryFile = (activeFile != null && activeFile.getName().toLowerCase(Locale.US).endsWith(".px")) ? activeFile : pxFiles.get(0);

        Set<String> checkedCanon = new HashSet<String>();
        runEntryAnalysis(entryFile, projectDir, ramFiles, nameToPath, pathToLines, checkedCanon, out, dedup);

        for (File f : pxFiles) {
            if (checkedCanon.contains(safeCanon(f))) continue;
            runEntryAnalysis(f, f.getParentFile() != null ? f.getParentFile() : projectDir,
            ramFiles, nameToPath, pathToLines, checkedCanon, out, dedup);
        }
        return out;
    }

    private static void runEntryAnalysis(File entryFile, File baseDir, Map<String, String> ramFiles,
    Map<String, String> nameToPath, Map<String, String[]> pathToLines,
    Set<String> checkedCanon, List<RamIssue> out, Set<String> dedup) {
        if (entryFile == null) return;
        String entryAbs = entryFile.getAbsolutePath();
        String entrySrc = ramFiles.get(entryAbs);
        if (entrySrc == null) entrySrc = readUtf8(entryFile);
        checkedCanon.add(safeCanon(entryFile));

        PxAnalyzer.Result res = PxAnalyzer.analyzeWithRam(entrySrc, baseDir, entryFile.getName(), ramFiles);
        for (PxAnalyzer.Diagnostic d : res.diagnostics) {
            String fullPath = resolveFullPath(d.fileName, entryAbs, baseDir, nameToPath);
            int colStart = Math.max(0, d.column - 1);
            int colLen = measureTokenLen(pathToLines.get(fullPath), d.line, colStart);
            String msg = d.message;
            if (d.hint != null && !d.hint.isEmpty()) msg = msg + " (" + d.hint + ")";
            addIssue(out, dedup, fullPath, d.line, colStart, colLen, msg, !d.isError);
        }

        for (PxAnalyzer.ModuleUnit mod : res.topoOrder) {
            if (mod == null || mod.program == null) continue;
            if (mod.key != null && mod.key.startsWith("__std__:")) continue;
            String modPath = resolveFullPath(mod.fileName, entryAbs, baseDir, nameToPath);
            checkedCanon.add(safeCanon(new File(modPath)));
            checkModuleSymbols(mod, res, modPath, out, dedup);
        }
    }

    private static void checkModuleSymbols(PxAnalyzer.ModuleUnit mod, PxAnalyzer.Result res,
    String modPath, List<RamIssue> out, Set<String> dedup) {
        ScopeBox root = new ScopeBox(null);
        root.names.addAll(BUILTIN_GLOBALS);
        root.names.addAll(mod.imports.keySet());
        for (PxAst.UseDecl u : mod.program.uses) {
            if (u.alias != null) root.names.add(u.alias);
        }
        root.names.addAll(mod.functions.keySet());
        root.names.addAll(mod.classes.keySet());
        for (PxAst.ScreenDecl sc : mod.program.screens) {
            root.names.add(sc.name);
            for (PxAst.AssignStmt st : sc.states) {
                if (st.target instanceof PxAst.IdentExpr) root.names.add(((PxAst.IdentExpr) st.target).name);
            }
            for (PxAst.FunctionDecl m : sc.methods) root.names.add(m.name);
        }
        if (mod == res.entryModule && res.allScreens != null) {
            for (PxAst.ScreenDecl sc : res.allScreens.values()) {
                for (PxAst.AssignStmt st : sc.states) {
                    if (st.target instanceof PxAst.IdentExpr) root.names.add(((PxAst.IdentExpr) st.target).name);
                }
                for (PxAst.FunctionDecl m : sc.methods) root.names.add(m.name);
            }
        }
        collectAssignedNames(mod.program.topLevelStmts, root.names);

        checkStmtList(mod.program.topLevelStmts, root, root, null, mod, modPath, out, dedup);

        for (PxAst.FunctionDecl fn : mod.program.functions) {
            ScopeBox fnSc = new ScopeBox(root);
            for (PxAst.Param p : fn.params) {
                checkExprSym(p.defaultValue, fnSc, null, mod, modPath, out, dedup);
                fnSc.names.add(p.name);
            }
            checkStmtList(fn.body, fnSc, fnSc, null, mod, modPath, out, dedup);
        }

        for (PxAst.ClassDecl cls : mod.program.classes) {
            Set<String> classMembers = collectClassMembers(cls, mod);
            for (PxAst.FieldDecl fd : cls.fields) {
                checkExprSym(fd.defaultValue, root, null, mod, modPath, out, dedup);
            }
            for (PxAst.FunctionDecl m : cls.methods) {
                ScopeBox mSc = new ScopeBox(root);
                mSc.names.add("this");
                mSc.names.add("super");
                for (PxAst.Param p : m.params) {
                    checkExprSym(p.defaultValue, mSc, classMembers, mod, modPath, out, dedup);
                    mSc.names.add(p.name);
                }
                checkStmtList(m.body, mSc, mSc, classMembers, mod, modPath, out, dedup);
            }
        }

        for (PxAst.ScreenDecl sc : mod.program.screens) {
            ScopeBox scBox = new ScopeBox(root);
            for (PxAst.AssignStmt st : sc.states) {
                checkExprSym(st.value, scBox, null, mod, modPath, out, dedup);
                if (st.target instanceof PxAst.IdentExpr) scBox.names.add(((PxAst.IdentExpr) st.target).name);
            }
            for (PxAst.FunctionDecl m : sc.methods) {
                ScopeBox mSc = new ScopeBox(scBox);
                for (PxAst.Param p : m.params) {
                    checkExprSym(p.defaultValue, mSc, null, mod, modPath, out, dedup);
                    mSc.names.add(p.name);
                }
                checkStmtList(m.body, mSc, mSc, null, mod, modPath, out, dedup);
            }
            checkUiList(sc.items, scBox, mod, modPath, out, dedup);
        }
    }

    private static Set<String> collectClassMembers(PxAst.ClassDecl cls, PxAnalyzer.ModuleUnit mod) {
        Set<String> members = new HashSet<String>();
        members.add("toMap");
        Set<String> guard = new HashSet<String>();
        PxAst.ClassDecl cur = cls;
        PxAnalyzer.ModuleUnit curMod = mod;
        while (cur != null && guard.add(cur.name)) {
            for (PxAst.FieldDecl f : cur.fields) members.add(f.name);
            for (PxAst.FunctionDecl m : cur.methods) {
                members.add(m.name);
                collectThisAssignments(m.body, members);
            }
            if (cur.superClass == null) break;
            int dot = cur.superClass.indexOf('.');
            if (dot > 0 && curMod != null) {
                PxAnalyzer.ModuleUnit dep = curMod.imports.get(cur.superClass.substring(0, dot));
                cur = dep != null ? dep.classes.get(cur.superClass.substring(dot + 1)) : null;
                curMod = dep;
            } else {
                cur = curMod != null ? curMod.classes.get(cur.superClass) : null;
            }
        }
        return members;
    }

    private static void collectThisAssignments(List<PxAst.Stmt> stmts, Set<String> out) {
        if (stmts == null) return;
        for (PxAst.Stmt s : stmts) {
            if (s instanceof PxAst.AssignStmt) {
                PxAst.Expr t = ((PxAst.AssignStmt) s).target;
                if (t instanceof PxAst.MemberExpr && ((PxAst.MemberExpr) t).object instanceof PxAst.ThisExpr) {
                    out.add(((PxAst.MemberExpr) t).property);
                }
            } else if (s instanceof PxAst.IfStmt) {
                for (PxAst.IfBranch b : ((PxAst.IfStmt) s).branches) collectThisAssignments(b.body, out);
                collectThisAssignments(((PxAst.IfStmt) s).elseBranch, out);
            } else if (s instanceof PxAst.ForStmt) {
                collectThisAssignments(((PxAst.ForStmt) s).body, out);
            } else if (s instanceof PxAst.WhileStmt) {
                collectThisAssignments(((PxAst.WhileStmt) s).body, out);
            } else if (s instanceof PxAst.TryStmt) {
                PxAst.TryStmt ts = (PxAst.TryStmt) s;
                collectThisAssignments(ts.tryBody, out);
                collectThisAssignments(ts.catchBody, out);
                collectThisAssignments(ts.finallyBody, out);
            }
        }
    }

    private static void collectAssignedNames(List<PxAst.Stmt> stmts, Set<String> out) {
        if (stmts == null) return;
        for (PxAst.Stmt s : stmts) {
            if (s instanceof PxAst.AssignStmt && ((PxAst.AssignStmt) s).target instanceof PxAst.IdentExpr) {
                out.add(((PxAst.IdentExpr) ((PxAst.AssignStmt) s).target).name);
            } else if (s instanceof PxAst.IfStmt) {
                for (PxAst.IfBranch b : ((PxAst.IfStmt) s).branches) collectAssignedNames(b.body, out);
                collectAssignedNames(((PxAst.IfStmt) s).elseBranch, out);
            } else if (s instanceof PxAst.ForStmt) {
                collectAssignedNames(((PxAst.ForStmt) s).body, out);
            } else if (s instanceof PxAst.WhileStmt) {
                collectAssignedNames(((PxAst.WhileStmt) s).body, out);
            } else if (s instanceof PxAst.TryStmt) {
                PxAst.TryStmt ts = (PxAst.TryStmt) s;
                collectAssignedNames(ts.tryBody, out);
                collectAssignedNames(ts.catchBody, out);
                collectAssignedNames(ts.finallyBody, out);
            } else if (s instanceof PxAst.MatchStmt) {
                PxAst.MatchStmt ms = (PxAst.MatchStmt) s;
                for (PxAst.MatchCase mc : ms.cases) collectAssignedNames(mc.body, out);
                collectAssignedNames(ms.defaultBody, out);
            }
        }
    }

    private static void checkUiList(List<PxAst.UiItem> items, ScopeBox scope, PxAnalyzer.ModuleUnit mod,
    String modPath, List<RamIssue> out, Set<String> dedup) {
        if (items == null) return;
        for (PxAst.UiItem it : items) {
            if (it instanceof PxAst.UiWidget) {
                PxAst.UiWidget w = (PxAst.UiWidget) it;
                for (PxAst.Expr a : w.positionalArgs) checkExprSym(a, scope, null, mod, modPath, out, dedup);
                for (PxAst.Expr p : w.props.values()) checkExprSym(p, scope, null, mod, modPath, out, dedup);
                for (Map.Entry<String, List<PxAst.Stmt>> ev : w.events.entrySet()) {
                    ScopeBox evSc = new ScopeBox(scope);
                    if ("change".equals(ev.getKey())) {
                        evSc.names.add("value");
                        evSc.names.add("index");
                        evSc.names.add("label");
                    }
                    if ("touch".equals(ev.getKey())) {
                        evSc.names.add("x"); evSc.names.add("y"); evSc.names.add("down");
                    }
                    checkStmtList(ev.getValue(), evSc, evSc, null, mod, modPath, out, dedup);
                }
                ScopeBox childSc = scope;
                if ("list".equals(w.widgetType) && !w.positionalArgs.isEmpty()) {
                    childSc = new ScopeBox(scope);
                    String iv = "item";
                    PxAst.Expr ve = w.props.containsKey("var") ? w.props.get("var") : w.props.get("as");
                    if (ve instanceof PxAst.LiteralExpr && ((PxAst.LiteralExpr) ve).value instanceof String) {
                        iv = ((String) ((PxAst.LiteralExpr) ve).value).trim();
                    }
                    childSc.names.add(iv);
                    childSc.names.add("index");
                }
                checkUiList(w.children, childSc, mod, modPath, out, dedup);
            } else if (it instanceof PxAst.UiIf) {
                PxAst.UiIf uif = (PxAst.UiIf) it;
                for (PxAst.UiBranch b : uif.branches) {
                    checkExprSym(b.condition, scope, null, mod, modPath, out, dedup);
                    checkUiList(b.body, new ScopeBox(scope), mod, modPath, out, dedup);
                }
                checkUiList(uif.elseBranch, new ScopeBox(scope), mod, modPath, out, dedup);
            } else if (it instanceof PxAst.UiFor) {
                PxAst.UiFor uf = (PxAst.UiFor) it;
                checkExprSym(uf.iterable, scope, null, mod, modPath, out, dedup);
                ScopeBox fSc = new ScopeBox(scope);
                fSc.names.add(uf.varName);
                checkUiList(uf.body, fSc, mod, modPath, out, dedup);
            }
        }
    }

    private static void checkStmtList(List<PxAst.Stmt> stmts, ScopeBox scope, ScopeBox assignTarget,
    Set<String> classMembers, PxAnalyzer.ModuleUnit mod,
    String modPath, List<RamIssue> out, Set<String> dedup) {
        if (stmts == null) return;
        for (PxAst.Stmt s : stmts) {
            if (s instanceof PxAst.AssignStmt) {
                PxAst.AssignStmt a = (PxAst.AssignStmt) s;
                checkExprSym(a.value, scope, classMembers, mod, modPath, out, dedup);
                if (a.target instanceof PxAst.IdentExpr) {
                    assignTarget.names.add(((PxAst.IdentExpr) a.target).name);
                } else {
                    checkExprSym(a.target, scope, classMembers, mod, modPath, out, dedup);
                }
            } else if (s instanceof PxAst.IfStmt) {
                PxAst.IfStmt ifs = (PxAst.IfStmt) s;
                for (PxAst.IfBranch b : ifs.branches) {
                    checkExprSym(b.condition, scope, classMembers, mod, modPath, out, dedup);
                    checkStmtList(b.body, new ScopeBox(scope), assignTarget, classMembers, mod, modPath, out, dedup);
                }
                checkStmtList(ifs.elseBranch, new ScopeBox(scope), assignTarget, classMembers, mod, modPath, out, dedup);
            } else if (s instanceof PxAst.ForStmt) {
                PxAst.ForStmt f = (PxAst.ForStmt) s;
                checkExprSym(f.iterable, scope, classMembers, mod, modPath, out, dedup);
                ScopeBox lSc = new ScopeBox(scope);
                lSc.names.add(f.varName);
                checkStmtList(f.body, lSc, assignTarget, classMembers, mod, modPath, out, dedup);
            } else if (s instanceof PxAst.WhileStmt) {
                PxAst.WhileStmt w = (PxAst.WhileStmt) s;
                checkExprSym(w.condition, scope, classMembers, mod, modPath, out, dedup);
                checkStmtList(w.body, new ScopeBox(scope), assignTarget, classMembers, mod, modPath, out, dedup);
            } else if (s instanceof PxAst.MatchStmt) {
                PxAst.MatchStmt ms = (PxAst.MatchStmt) s;
                checkExprSym(ms.target, scope, classMembers, mod, modPath, out, dedup);
                for (PxAst.MatchCase mc : ms.cases) {
                    for (PxAst.Expr p : mc.patterns) checkExprSym(p, scope, classMembers, mod, modPath, out, dedup);
                    checkStmtList(mc.body, new ScopeBox(scope), assignTarget, classMembers, mod, modPath, out, dedup);
                }
                checkStmtList(ms.defaultBody, new ScopeBox(scope), assignTarget, classMembers, mod, modPath, out, dedup);
            } else if (s instanceof PxAst.TryStmt) {
                PxAst.TryStmt ts = (PxAst.TryStmt) s;
                checkStmtList(ts.tryBody, new ScopeBox(scope), assignTarget, classMembers, mod, modPath, out, dedup);
                if (ts.catchBody != null) {
                    ScopeBox cSc = new ScopeBox(scope);
                    if (ts.catchVar != null && !ts.catchVar.isEmpty()) cSc.names.add(ts.catchVar);
                    checkStmtList(ts.catchBody, cSc, assignTarget, classMembers, mod, modPath, out, dedup);
                }
                checkStmtList(ts.finallyBody, new ScopeBox(scope), assignTarget, classMembers, mod, modPath, out, dedup);
            } else if (s instanceof PxAst.ThrowStmt) {
                checkExprSym(((PxAst.ThrowStmt) s).value, scope, classMembers, mod, modPath, out, dedup);
            } else if (s instanceof PxAst.ReturnStmt) {
                checkExprSym(((PxAst.ReturnStmt) s).value, scope, classMembers, mod, modPath, out, dedup);
            } else if (s instanceof PxAst.ExprStmt) {
                checkExprSym(((PxAst.ExprStmt) s).expr, scope, classMembers, mod, modPath, out, dedup);
            }
        }
    }

    private static void checkExprSym(PxAst.Expr e, ScopeBox scope, Set<String> classMembers,
    PxAnalyzer.ModuleUnit mod, String modPath,
    List<RamIssue> out, Set<String> dedup) {
        if (e == null) return;
        if (e instanceof PxAst.IdentExpr) {
            String n = ((PxAst.IdentExpr) e).name;
            if (!scope.has(n)) {
                Set<String> all = new HashSet<String>();
                scope.collectAll(all);
                String sug = PxAnalyzer.suggestClosest(n, all);
                String msg = "Undefined variable '" + n + "'" + (sug != null ? (" (Did you mean '" + sug + "'?)") : "");
                addSpanIssue(out, dedup, modPath, e.span, n.length(), msg, false);
            }
        } else if (e instanceof PxAst.CallExpr) {
            PxAst.CallExpr c = (PxAst.CallExpr) e;
            if (c.callee instanceof PxAst.IdentExpr) {
                String fn = ((PxAst.IdentExpr) c.callee).name;
                if (!scope.has(fn)) {
                    Set<String> all = new HashSet<String>();
                    scope.collectAll(all);
                    String sug = PxAnalyzer.suggestClosest(fn, all);
                    String msg = "Undefined function '" + fn + "()'" + (sug != null ? (" (Did you mean '" + sug + "'?)") : "");
                    addSpanIssue(out, dedup, modPath, c.callee.span, fn.length(), msg, false);
                }
            } else {
                checkExprSym(c.callee, scope, classMembers, mod, modPath, out, dedup);
            }
            for (PxAst.CallArg a : c.args) checkExprSym(a.value, scope, classMembers, mod, modPath, out, dedup);
        } else if (e instanceof PxAst.MemberExpr) {
            PxAst.MemberExpr m = (PxAst.MemberExpr) e;
            checkExprSym(m.object, scope, classMembers, mod, modPath, out, dedup);
            if (m.object instanceof PxAst.ThisExpr && classMembers != null && !classMembers.contains(m.property)) {
                String sug = PxAnalyzer.suggestClosest(m.property, classMembers);
                String msg = "Class mein 'this." + m.property + "' nahi mila" + (sug != null ? (" (Did you mean '" + sug + "'?)") : "");
                addSpanIssue(out, dedup, modPath, m.span, m.property.length() + 1, msg, false);
            }
        } else if (e instanceof PxAst.IndexExpr) {
            PxAst.IndexExpr ix = (PxAst.IndexExpr) e;
            checkExprSym(ix.object, scope, classMembers, mod, modPath, out, dedup);
            checkExprSym(ix.index, scope, classMembers, mod, modPath, out, dedup);
        } else if (e instanceof PxAst.TernaryExpr) {
            PxAst.TernaryExpr t = (PxAst.TernaryExpr) e;
            checkExprSym(t.condition, scope, classMembers, mod, modPath, out, dedup);
            checkExprSym(t.thenExpr, scope, classMembers, mod, modPath, out, dedup);
            checkExprSym(t.elseExpr, scope, classMembers, mod, modPath, out, dedup);
        } else if (e instanceof PxAst.LambdaExpr) {
            PxAst.LambdaExpr lm = (PxAst.LambdaExpr) e;
            ScopeBox lSc = new ScopeBox(scope);
            for (PxAst.Param p : lm.params) {
                checkExprSym(p.defaultValue, lSc, classMembers, mod, modPath, out, dedup);
                lSc.names.add(p.name);
            }
            if (lm.exprBody != null) checkExprSym(lm.exprBody, lSc, classMembers, mod, modPath, out, dedup);
            if (lm.blockBody != null) checkStmtList(lm.blockBody, lSc, lSc, classMembers, mod, modPath, out, dedup);
        } else if (e instanceof PxAst.UnaryExpr) {
            checkExprSym(((PxAst.UnaryExpr) e).right, scope, classMembers, mod, modPath, out, dedup);
        } else if (e instanceof PxAst.BinaryExpr) {
            PxAst.BinaryExpr b = (PxAst.BinaryExpr) e;
            checkExprSym(b.left, scope, classMembers, mod, modPath, out, dedup);
            checkExprSym(b.right, scope, classMembers, mod, modPath, out, dedup);
        } else if (e instanceof PxAst.RangeExpr) {
            PxAst.RangeExpr r = (PxAst.RangeExpr) e;
            checkExprSym(r.start, scope, classMembers, mod, modPath, out, dedup);
            checkExprSym(r.end, scope, classMembers, mod, modPath, out, dedup);
        } else if (e instanceof PxAst.ListExpr) {
            for (PxAst.Expr el : ((PxAst.ListExpr) e).elements) checkExprSym(el, scope, classMembers, mod, modPath, out, dedup);
        } else if (e instanceof PxAst.MapExpr) {
            for (PxAst.MapEntry en : ((PxAst.MapExpr) e).entries) {
                checkExprSym(en.key, scope, classMembers, mod, modPath, out, dedup);
                checkExprSym(en.value, scope, classMembers, mod, modPath, out, dedup);
            }
        }
    }

    private static void addSpanIssue(List<RamIssue> out, Set<String> dedup, String filePath,
    PxAst.Span span, int len, String msg, boolean isWarn) {
        int line = span != null ? span.line : 1;
        int col = span != null ? Math.max(0, span.col - 1) : 0;
        addIssue(out, dedup, filePath, line, col, Math.max(1, len), msg, isWarn);
    }

    private static void addIssue(List<RamIssue> out, Set<String> dedup, String filePath,
    int line, int colStart, int colLen, String msg, boolean isWarn) {
        String key = filePath + "|" + line + "|" + msg;
        if (dedup.add(key)) {
            out.add(new RamIssue(filePath, line, colStart, colLen, msg, isWarn));
        }
    }

    private static void collectPxFiles(File dir, List<File> out) {
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            String n = f.getName();
            if (f.isDirectory()) {
                if (".git".equals(n) || ".gradle".equals(n) || "build".equals(n) || ".px_cache".equals(n)) continue;
                collectPxFiles(f, out);
            } else if (n.toLowerCase(Locale.US).endsWith(".px")) {
                out.add(f);
            }
        }
    }

    private static String resolveFullPath(String name, String fallback, File baseDir, Map<String, String> map) {
        if (name != null && map.containsKey(name)) return map.get(name);
        if (name != null && baseDir != null) {
            File f = new File(baseDir, name);
            if (f.isFile()) return f.getAbsolutePath();
        }
        return fallback != null ? fallback : (name != null ? name : "main.px");
    }

    private static int measureTokenLen(String[] lines, int lineNum, int colStart) {
        if (lines == null || lineNum < 1 || lineNum > lines.length) return 1;
        String ln = lines[lineNum - 1];
        if (colStart < 0 || colStart >= ln.length()) return 1;
        int i = colStart;
        char c0 = ln.charAt(i);
        if (Character.isLetterOrDigit(c0) || c0 == '_') {
            while (i < ln.length() && (Character.isLetterOrDigit(ln.charAt(i)) || ln.charAt(i) == '_')) i++;
            return Math.max(1, i - colStart);
        }
        return Math.max(1, Math.min(3, ln.length() - colStart));
    }

    private static String[] splitLines(String s) {
        return (s == null ? "" : s).replace("\r\n", "\n").replace('\r', '\n').split("\n", -1);
    }

    private static String safeCanon(File f) {
        if (f == null) return "";
        try { return f.getCanonicalPath(); } catch (Throwable t) { return f.getAbsolutePath(); }
    }

    private static String readUtf8(File f) {
        FileInputStream fis = null;
        try {
            fis = new FileInputStream(f);
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = fis.read(buf)) != -1) bos.write(buf, 0, n);
            return new String(bos.toByteArray(), "UTF-8");
        } catch (Throwable t) {
            return "";
        } finally {
            if (fis != null) try { fis.close(); } catch (Throwable ignored) {}
        }
    }

    public static void main(String[] args) {
        File dir = new File(args != null && args.length > 0 ? args[0] : ".");
        List<RamIssue> issues = checkProjectInRam(dir, null, null);
        if (issues.isEmpty()) {
            System.out.println("PX RAM CHECK CLEAN: 0 errors");
            return;
        }
        for (RamIssue it : issues) {
            System.out.println((it.isWarning ? "[WARN] " : "[ERROR] ") + it.filePath + ":" + it.line + ":" + (it.colStart + 1) + " -> " + it.message);
        }
    }
}