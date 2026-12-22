package com.primx.px;

import java.util.Collections;
import java.util.List;
import java.util.Map;

public final class PxAst {

    private PxAst() {
    }

    public static final class Span {
        public final String file;
        public final int line;
        public final int col;

        public Span(String file, int line, int col) {
            this.file = (file == null || file.isEmpty()) ? "main.px" : file;
            this.line = line;
            this.col = col;
        }

        public static Span from(PxToken tok) {
            return new Span(tok.fileName, tok.line, tok.column);
        }

        @Override
        public String toString() {
            return file + ":" + line + ":" + col;
        }
    }

    // ==================== TOP LEVEL ====================

    public static final class Program {
        public final String fileName;
        public final AppConfig appConfig;
        public final List<String> permissions;
        public final List<String> deniedPermissions;
        public final List<UseDecl> uses;
        public final List<ClassDecl> classes;
        public final List<FunctionDecl> functions;
        public final List<ScreenDecl> screens;
        public final List<Stmt> topLevelStmts;
        public final Span span;

        public Program(String fileName,
        AppConfig appConfig,
        List<String> permissions,
        List<UseDecl> uses,
        List<FunctionDecl> functions,
        List<ScreenDecl> screens,
        List<Stmt> topLevelStmts,
        Span span) {
            this(fileName, appConfig, permissions, Collections.<String>emptyList(), uses,
            Collections.<ClassDecl>emptyList(), functions, screens, topLevelStmts, span);
        }

        public Program(String fileName,
        AppConfig appConfig,
        List<String> permissions,
        List<UseDecl> uses,
        List<ClassDecl> classes,
        List<FunctionDecl> functions,
        List<ScreenDecl> screens,
        List<Stmt> topLevelStmts,
        Span span) {
            this(fileName, appConfig, permissions, Collections.<String>emptyList(), uses,
            classes, functions, screens, topLevelStmts, span);
        }

        public Program(String fileName,
        AppConfig appConfig,
        List<String> permissions,
        List<String> deniedPermissions,
        List<UseDecl> uses,
        List<ClassDecl> classes,
        List<FunctionDecl> functions,
        List<ScreenDecl> screens,
        List<Stmt> topLevelStmts,
        Span span) {
            this.fileName = (fileName == null || fileName.isEmpty()) ? "main.px" : fileName;
            this.appConfig = appConfig;
            this.permissions = permissions;
            this.deniedPermissions = deniedPermissions == null ? Collections.<String>emptyList() : deniedPermissions;
            this.uses = uses;
            this.classes = classes == null ? Collections.<ClassDecl>emptyList() : classes;
            this.functions = functions;
            this.screens = screens;
            this.topLevelStmts = topLevelStmts;
            this.span = span;
        }
    }

    public static final class AppConfig {
        public final String target;
        public final String name;
        public final Map<String, Expr> props;
        public final Span span;

        public AppConfig(String name, Map<String, Expr> props, Span span) {
            this("app", name, props, span);
        }

        public AppConfig(String target, String name, Map<String, Expr> props, Span span) {
            this.target = (target == null || target.trim().isEmpty()) ? "app" : target.trim();
            this.name = name;
            this.props = props;
            this.span = span;
        }
    }

    public static final class UseDecl {
        public final String modulePath;
        public final String alias;
        public final boolean isNativeHeader;
        public final String kind; // "px", "native", "java", "lib", "web"
        public final Span span;

        public UseDecl(String modulePath, String alias, boolean isNativeHeader, Span span) {
            this(modulePath, alias, isNativeHeader, isNativeHeader ? "native" : "px", span);
        }

        public UseDecl(String modulePath, String alias, boolean isNativeHeader, String kind, Span span) {
            this.modulePath = modulePath;
            this.alias = alias;
            this.isNativeHeader = isNativeHeader;
            this.kind = (kind == null || kind.isEmpty()) ? (isNativeHeader ? "native" : "px") : kind;
            this.span = span;
        }
    }

    public static final class FieldDecl {
        public final String name;
        public final String typeName;
        public final Expr defaultValue;
        public final Span span;

        public FieldDecl(String name, String typeName, Expr defaultValue, Span span) {
            this.name = name;
            this.typeName = typeName;
            this.defaultValue = defaultValue;
            this.span = span;
        }
    }

    public static final class ClassDecl {
        public final boolean isStruct;
        public final boolean isShared;
        public final String name;
        public final String superClass;
        public final List<FieldDecl> fields;
        public final List<FunctionDecl> methods;
        public final Span span;

        public ClassDecl(boolean isStruct,
        boolean isShared,
        String name,
        String superClass,
        List<FieldDecl> fields,
        List<FunctionDecl> methods,
        Span span) {
            this.isStruct = isStruct;
            this.isShared = isShared;
            this.name = name;
            this.superClass = superClass;
            this.fields = fields;
            this.methods = methods;
            this.span = span;
        }
    }

    public static final class Param {
        public final String name;
        public final String typeName;
        public final Expr defaultValue;
        public final Span span;

        public Param(String name, String typeName, Expr defaultValue, Span span) {
            this.name = name;
            this.typeName = typeName;
            this.defaultValue = defaultValue;
            this.span = span;
        }
    }

    public static final class FunctionDecl {
        public final boolean isNative;
        public final boolean isShared;
        public final String name;
        public final List<Param> params;
        public final String returnType;
        public final List<Stmt> body;
        public final Span span;

        public FunctionDecl(boolean isNative,
        boolean isShared,
        String name,
        List<Param> params,
        String returnType,
        List<Stmt> body,
        Span span) {
            this.isNative = isNative;
            this.isShared = isShared;
            this.name = name;
            this.params = params;
            this.returnType = returnType;
            this.body = body;
            this.span = span;
        }
    }

    // ==================== REACTIVE DECLARATIVE UI ====================

    public static final class ScreenDecl {
        public final String name;
        public final List<AssignStmt> states;
        public final List<FunctionDecl> methods;
        public final List<UiItem> items;
        public final Span span;

        public ScreenDecl(String name,
        List<AssignStmt> states,
        List<FunctionDecl> methods,
        List<UiItem> items,
        Span span) {
            this.name = name;
            this.states = states;
            this.methods = methods;
            this.items = items;
            this.span = span;
        }
    }

    public static abstract class UiItem {
        public final Span span;

        protected UiItem(Span span) {
            this.span = span;
        }
    }

    public static final class UiWidget extends UiItem {
        public final String widgetType;
        public final List<Expr> positionalArgs;
        public final Map<String, Expr> props;
        public final Map<String, List<Stmt>> events;
        public final List<UiItem> children;

        public UiWidget(String widgetType,
        List<Expr> positionalArgs,
        Map<String, Expr> props,
        Map<String, List<Stmt>> events,
        List<UiItem> children,
        Span span) {
            super(span);
            this.widgetType = widgetType;
            this.positionalArgs = positionalArgs;
            this.props = props;
            this.events = events;
            this.children = children;
        }
    }

    public static final class UiBranch {
        public final Expr condition;
        public final List<UiItem> body;
        public final Span span;

        public UiBranch(Expr condition, List<UiItem> body, Span span) {
            this.condition = condition;
            this.body = body;
            this.span = span;
        }
    }

    public static final class UiIf extends UiItem {
        public final List<UiBranch> branches;
        public final List<UiItem> elseBranch;

        public UiIf(List<UiBranch> branches, List<UiItem> elseBranch, Span span) {
            super(span);
            this.branches = branches;
            this.elseBranch = elseBranch;
        }
    }

    public static final class UiFor extends UiItem {
        public final String varName;
        public final Expr iterable;
        public final List<UiItem> body;

        public UiFor(String varName, Expr iterable, List<UiItem> body, Span span) {
            super(span);
            this.varName = varName;
            this.iterable = iterable;
            this.body = body;
        }
    }

    // ==================== STATEMENTS ====================

    public static abstract class Stmt {
        public final Span span;

        protected Stmt(Span span) {
            this.span = span;
        }
    }

    public static final class AssignStmt extends Stmt {
        public final Expr target;
        public final String typeHint;
        public final Expr value;
        public final boolean isShared;
        public final boolean isLocal;

        public AssignStmt(Expr target, String typeHint, Expr value, boolean isShared, Span span) {
            this(target, typeHint, value, isShared, false, span);
        }

        public AssignStmt(Expr target, String typeHint, Expr value, boolean isShared, boolean isLocal, Span span) {
            super(span);
            this.target = target;
            this.typeHint = typeHint;
            this.value = value;
            this.isShared = isShared;
            this.isLocal = isLocal;
        }
    }

    public static final class IfBranch {
        public final Expr condition;
        public final List<Stmt> body;
        public final Span span;

        public IfBranch(Expr condition, List<Stmt> body, Span span) {
            this.condition = condition;
            this.body = body;
            this.span = span;
        }
    }

    public static final class IfStmt extends Stmt {
        public final List<IfBranch> branches;
        public final List<Stmt> elseBranch;

        public IfStmt(List<IfBranch> branches, List<Stmt> elseBranch, Span span) {
            super(span);
            this.branches = branches;
            this.elseBranch = elseBranch;
        }
    }

    public static final class ForStmt extends Stmt {
        public final String varName;
        public final Expr iterable;
        public final List<Stmt> body;

        public ForStmt(String varName, Expr iterable, List<Stmt> body, Span span) {
            super(span);
            this.varName = varName;
            this.iterable = iterable;
            this.body = body;
        }
    }

    public static final class WhileStmt extends Stmt {
        public final Expr condition;
        public final List<Stmt> body;

        public WhileStmt(Expr condition, List<Stmt> body, Span span) {
            super(span);
            this.condition = condition;
            this.body = body;
        }
    }

    public static final class MatchCase {
        public final List<Expr> patterns;
        public final List<Stmt> body;
        public final Span span;

        public MatchCase(List<Expr> patterns, List<Stmt> body, Span span) {
            this.patterns = patterns;
            this.body = body;
            this.span = span;
        }
    }

    public static final class MatchStmt extends Stmt {
        public final Expr target;
        public final List<MatchCase> cases;
        public final List<Stmt> defaultBody;

        public MatchStmt(Expr target, List<MatchCase> cases, List<Stmt> defaultBody, Span span) {
            super(span);
            this.target = target;
            this.cases = cases;
            this.defaultBody = defaultBody;
        }
    }

    public static final class TryStmt extends Stmt {
        public final List<Stmt> tryBody;
        public final String catchVar;
        public final List<Stmt> catchBody;
        public final List<Stmt> finallyBody;

        public TryStmt(List<Stmt> tryBody,
        String catchVar,
        List<Stmt> catchBody,
        List<Stmt> finallyBody,
        Span span) {
            super(span);
            this.tryBody = tryBody;
            this.catchVar = catchVar;
            this.catchBody = catchBody;
            this.finallyBody = finallyBody;
        }
    }

    public static final class ThrowStmt extends Stmt {
        public final Expr value;

        public ThrowStmt(Expr value, Span span) {
            super(span);
            this.value = value;
        }
    }

    public static final class ReturnStmt extends Stmt {
        public final Expr value;

        public ReturnStmt(Expr value, Span span) {
            super(span);
            this.value = value;
        }
    }

    public static final class BreakStmt extends Stmt {
        public BreakStmt(Span span) {
            super(span);
        }
    }

    public static final class ContinueStmt extends Stmt {
        public ContinueStmt(Span span) {
            super(span);
        }
    }

    public static final class ExprStmt extends Stmt {
        public final Expr expr;

        public ExprStmt(Expr expr, Span span) {
            super(span);
            this.expr = expr;
        }
    }

    // ==================== EXPRESSIONS ====================

    public static abstract class Expr {
        public final Span span;

        protected Expr(Span span) {
            this.span = span;
        }
    }

    public static final class LiteralExpr extends Expr {
        public final Object value;

        public LiteralExpr(Object value, Span span) {
            super(span);
            this.value = value;
        }
    }

    public static final class IdentExpr extends Expr {
        public final String name;

        public IdentExpr(String name, Span span) {
            super(span);
            this.name = name;
        }
    }

    public static final class ThisExpr extends Expr {
        public ThisExpr(Span span) {
            super(span);
        }
    }

    public static final class SuperExpr extends Expr {
        public SuperExpr(Span span) {
            super(span);
        }
    }

    public static final class TernaryExpr extends Expr {
        public final Expr condition;
        public final Expr thenExpr;
        public final Expr elseExpr;

        public TernaryExpr(Expr condition, Expr thenExpr, Expr elseExpr, Span span) {
            super(span);
            this.condition = condition;
            this.thenExpr = thenExpr;
            this.elseExpr = elseExpr;
        }
    }

    public static final class LambdaExpr extends Expr {
        public final List<Param> params;
        public final Expr exprBody;
        public final List<Stmt> blockBody;

        public LambdaExpr(List<Param> params, Expr exprBody, List<Stmt> blockBody, Span span) {
            super(span);
            this.params = params;
            this.exprBody = exprBody;
            this.blockBody = blockBody;
        }
    }

    public static final class UnaryExpr extends Expr {
        public final PxToken.Type op;
        public final Expr right;

        public UnaryExpr(PxToken.Type op, Expr right, Span span) {
            super(span);
            this.op = op;
            this.right = right;
        }
    }

    public static final class BinaryExpr extends Expr {
        public final Expr left;
        public final PxToken.Type op;
        public final Expr right;

        public BinaryExpr(Expr left, PxToken.Type op, Expr right, Span span) {
            super(span);
            this.left = left;
            this.op = op;
            this.right = right;
        }
    }

    public static final class RangeExpr extends Expr {
        public final Expr start;
        public final Expr end;

        public RangeExpr(Expr start, Expr end, Span span) {
            super(span);
            this.start = start;
            this.end = end;
        }
    }

    public static final class CallArg {
        public final String name;
        public final Expr value;
        public final Span span;

        public CallArg(String name, Expr value, Span span) {
            this.name = name;
            this.value = value;
            this.span = span;
        }
    }

    public static final class CallExpr extends Expr {
        public final Expr callee;
        public final List<CallArg> args;

        public CallExpr(Expr callee, List<CallArg> args, Span span) {
            super(span);
            this.callee = callee;
            this.args = args;
        }
    }

    public static final class MemberExpr extends Expr {
        public final Expr object;
        public final String property;
        public final boolean nullSafe;

        public MemberExpr(Expr object, String property, Span span) {
            this(object, property, false, span);
        }

        public MemberExpr(Expr object, String property, boolean nullSafe, Span span) {
            super(span);
            this.object = object;
            this.property = property;
            this.nullSafe = nullSafe;
        }
    }

    public static final class IndexExpr extends Expr {
        public final Expr object;
        public final Expr index;

        public IndexExpr(Expr object, Expr index, Span span) {
            super(span);
            this.object = object;
            this.index = index;
        }
    }

    public static final class ListExpr extends Expr {
        public final List<Expr> elements;

        public ListExpr(List<Expr> elements, Span span) {
            super(span);
            this.elements = elements;
        }
    }

    public static final class MapEntry {
        public final Expr key;
        public final Expr value;

        public MapEntry(Expr key, Expr value) {
            this.key = key;
            this.value = value;
        }
    }

    public static final class MapExpr extends Expr {
        public final List<MapEntry> entries;

        public MapExpr(List<MapEntry> entries, Span span) {
            super(span);
            this.entries = entries;
        }
    }
}
