package com.primx.px;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class PxParser {

    public static final class PxParseException extends RuntimeException {
        private static final long serialVersionUID = 1L;
        public final String fileName;
        public final int line;
        public final int column;

        public PxParseException(String message, int line, int column) {
            this(message, "main.px", line, column);
        }

        public PxParseException(String message, String fileName, int line, int column) {
            super(fileName + ":" + line + ":" + column + " -> " + message);
            this.fileName = (fileName == null || fileName.isEmpty()) ? "main.px" : fileName;
            this.line = line;
            this.column = column;
        }
    }

    private final List<PxToken> tokens;
    private final String fileName;
    private int pos = 0;
    private boolean recoverErrors = false;
    private final List<PxParseException> errors = new ArrayList<PxParseException>();

    public PxParser(List<PxToken> tokens) {
        this.tokens = tokens;
        this.fileName = (tokens != null && !tokens.isEmpty()) ? tokens.get(0).fileName : "main.px";
    }

    public PxParser setRecoverErrors(boolean recover) {
        this.recoverErrors = recover;
        return this;
    }

    public List<PxParseException> getErrors() {
        return errors;
    }

    public PxAst.Program parseProgram() {
        PxAst.AppConfig appConfig = null;
        List<String> permissions = new ArrayList<String>();
        List<String> deniedPermissions = new ArrayList<String>();
        List<PxAst.UseDecl> uses = new ArrayList<PxAst.UseDecl>();
        List<PxAst.ClassDecl> classes = new ArrayList<PxAst.ClassDecl>();
        List<PxAst.FunctionDecl> functions = new ArrayList<PxAst.FunctionDecl>();
        List<PxAst.ScreenDecl> screens = new ArrayList<PxAst.ScreenDecl>();
        List<PxAst.Stmt> topStmts = new ArrayList<PxAst.Stmt>();
        PxAst.Span startSpan = PxAst.Span.from(peek());

        skipNewlines();
        while (!isAtEnd()) {
            if (match(PxToken.Type.DEDENT)) {
                skipNewlines();
                continue;
            }
            int before = pos;
            try {
                if (isTargetHeaderStart()) {
                    appConfig = parseAppConfig();
                } else if (check(PxToken.Type.KW_ALLOW)) {
                    parsePermList(permissions, PxToken.Type.KW_ALLOW);
                } else if (check(PxToken.Type.KW_DENY)) {
                    parsePermList(deniedPermissions, PxToken.Type.KW_DENY);
                } else if (check(PxToken.Type.KW_USE)) {
                    uses.add(parseUse());
                } else if (check(PxToken.Type.KW_SHARE)) {
                    PxToken sh = advance();
                    if (check(PxToken.Type.KW_CLASS)) {
                        classes.add(parseClass(false, true));
                    } else if (check(PxToken.Type.KW_STRUCT)) {
                        classes.add(parseClass(true, true));
                    } else if (check(PxToken.Type.KW_NATIVE)) {
                        advance();
                        functions.add(parseFunction(true, true));
                    } else if (check(PxToken.Type.KW_FN)) {
                        functions.add(parseFunction(false, true));
                    } else {
                        PxAst.Stmt st = parseSimpleStmt(true);
                        if (!(st instanceof PxAst.AssignStmt)) {
                            throw error(sh, "'share' sirf class, struct, fn ya variable assignment ke aage lagao");
                        }
                        consumeLineEnd();
                        topStmts.add(st);
                    }
                } else if (check(PxToken.Type.AT)) {
                    List<String> decs = parseDecorators();
                    boolean decNative = hasNativeDecorator(decs);
                    boolean decShared = match(PxToken.Type.KW_SHARE);
                    if (match(PxToken.Type.KW_NATIVE)) decNative = true;
                    if (check(PxToken.Type.KW_FN)) {
                        functions.add(parseFunction(decNative, decShared));
                    } else if (check(PxToken.Type.KW_CLASS)) {
                        classes.add(parseClass(false, decShared));
                    } else if (check(PxToken.Type.KW_STRUCT)) {
                        classes.add(parseClass(true, decShared));
                    } else {
                        topStmts.add(parseStatement());
                    }
                } else if (check(PxToken.Type.KW_CLASS)) {
                    classes.add(parseClass(false, false));
                } else if (check(PxToken.Type.KW_STRUCT)) {
                    classes.add(parseClass(true, false));
                } else if (check(PxToken.Type.KW_NATIVE)) {
                    advance();
                    functions.add(parseFunction(true, false));
                } else if (check(PxToken.Type.KW_FN)) {
                    functions.add(parseFunction(false, false));
                } else if (check(PxToken.Type.KW_SCREEN)) {
                    screens.add(parseScreen());
                } else {
                    topStmts.add(parseStatement());
                }
            } catch (PxParseException pe) {
                if (!recoverErrors) throw pe;
                errors.add(pe);
                recoverLine(before);
            }
            skipNewlines();
        }
        return new PxAst.Program(fileName, appConfig, permissions, deniedPermissions, uses, classes, functions, screens, topStmts, startSpan);
    }

    private boolean isTargetHeaderStart() {
        if (check(PxToken.Type.KW_APP)) return true;
        if (check(PxToken.Type.KW_NATIVE)) {
            PxToken.Type n = peekNext().type;
            return n == PxToken.Type.STRING || (n == PxToken.Type.IDENTIFIER && peekAt(2).type != PxToken.Type.LPAREN);
        }
        if (!check(PxToken.Type.IDENTIFIER)) return false;
        if (normalizeTarget(peek().value) == null) return false;
        PxToken.Type n = peekNext().type;
        if (n == PxToken.Type.STRING) return true;
        if (n == PxToken.Type.IDENTIFIER) {
            PxToken.Type n2 = peekAt(2).type;
            return n2 == PxToken.Type.COLON || n2 == PxToken.Type.NEWLINE || n2 == PxToken.Type.EOF;
        }
        return false;
    }

    private String normalizeTarget(String raw) {
        return PxParserTables.normalizeTarget(raw);
    }

    private PxAst.AppConfig parseAppConfig() {
        PxToken kw = advance();
        String target = normalizeTarget(kw.value);
        if (target == null) target = "app";
        String appName = check(PxToken.Type.STRING) ? advance().value
        : consumeName("Project ka naam likho, jaise: app MyApp:");
        Map<String, PxAst.Expr> props = new LinkedHashMap<String, PxAst.Expr>();
        match(PxToken.Type.COLON);
        skipNewlines();
        if (match(PxToken.Type.INDENT)) {
            skipNewlines();
            while (!check(PxToken.Type.DEDENT) && !isAtEnd()) {
                String k = consumeName("Property ka naam chahiye");
                if (!match(PxToken.Type.ASSIGN) && !match(PxToken.Type.COLON)) {
                    throw error(peek(), "Property '" + k + "' ke baad ':' ya '=' lagao");
                }
                props.put(k, parseConfigValue());
                consumeLineEnd();
                skipNewlines();
            }
            consume(PxToken.Type.DEDENT, "Config block ka indentation band karo");
        }
        return new PxAst.AppConfig(target, appName, props, PxAst.Span.from(kw));
    }

    private PxAst.Expr parseConfigValue() {
        if (check(PxToken.Type.IDENTIFIER)) {
            int saved = pos;
            PxToken first = advance();
            StringBuilder sb = new StringBuilder(first.value);
            while (match(PxToken.Type.DOT)) sb.append('.').append(consumeName("Value part chahiye"));
            if (check(PxToken.Type.NEWLINE) || check(PxToken.Type.DEDENT) || isAtEnd()) {
                return new PxAst.LiteralExpr(sb.toString(), PxAst.Span.from(first));
            }
            pos = saved;
        }
        return parseExpr(0);
    }

    private void parsePermList(List<String> out, PxToken.Type kwType) {
        consume(kwType, kwType == PxToken.Type.KW_DENY ? "'deny' expected" : "'allow' expected");
        if (match(PxToken.Type.COLON) && check(PxToken.Type.NEWLINE)) {
            skipNewlines();
            consume(PxToken.Type.INDENT, "Permissions neeche indent karke likho");
            skipNewlines();
            while (!check(PxToken.Type.DEDENT) && !isAtEnd()) {
                out.add(readPermName());
                match(PxToken.Type.COMMA);
                skipNewlines();
            }
            consume(PxToken.Type.DEDENT, "Permission block band karo");
            return;
        }
        while (!check(PxToken.Type.NEWLINE) && !check(PxToken.Type.DEDENT) && !isAtEnd()) {
            out.add(readPermName());
            match(PxToken.Type.COMMA);
        }
        consumeLineEnd();
    }

    private String readPermName() {
        if (check(PxToken.Type.STRING)) return advance().value.trim();
        StringBuilder sb = new StringBuilder(consumeName("Permission ka naam chahiye"));
        while (match(PxToken.Type.DOT)) sb.append('.').append(consumeName("Permission part chahiye"));
        if (match(PxToken.Type.LPAREN)) {
            String sc = check(PxToken.Type.STRING) ? advance().value.trim() : consumeName("Scope chahiye");
            consume(PxToken.Type.RPAREN, "')' expected");
            sb.append('(').append(sc).append(')');
        }
        return sb.toString().trim();
    }

    private PxAst.UseDecl parseUse() {
        PxToken kw = consume(PxToken.Type.KW_USE, "'use' expected");
        boolean isNative = false;
        String kind = "px";
        String path;
        if (match(PxToken.Type.LT)) {
            isNative = true;
            kind = "native";
            StringBuilder hdr = new StringBuilder();
            while (!check(PxToken.Type.GT) && !check(PxToken.Type.NEWLINE) && !isAtEnd()) {
                hdr.append(advance().value);
            }
            consume(PxToken.Type.GT, "Native header ke baad '>' lagao");
            path = hdr.toString().trim();
        } else {
            if (check(PxToken.Type.IDENTIFIER)) {
                String tag = peek().value;
                PxToken.Type nt = peekNext().type;
                boolean hasTarget = (nt == PxToken.Type.STRING || nt == PxToken.Type.IDENTIFIER);
                if (hasTarget && ("java".equals(tag) || "android".equals(tag) || "lib".equals(tag) || "jar".equals(tag) || "aar".equals(tag) || "dex".equals(tag) || "web".equals(tag) || "js".equals(tag) || "css".equals(tag))) {
                    advance();
                    if ("java".equals(tag) || "android".equals(tag)) kind = "java";
                    else if ("web".equals(tag) || "js".equals(tag) || "css".equals(tag)) kind = "web";
                    else kind = "lib";
                }
            }
            if (check(PxToken.Type.STRING)) {
                path = advance().value.trim();
            } else {
                StringBuilder sb = new StringBuilder(consumeName("Module ka naam chahiye"));
                while (match(PxToken.Type.DOT)) sb.append('.').append(consumeName("Module segment chahiye"));
                path = sb.toString();
            }
            if ("px".equals(kind)) {
                String lp = path.toLowerCase(java.util.Locale.US);
                if (lp.endsWith(".jar") || lp.endsWith(".aar") || lp.endsWith(".dex") || lp.endsWith(".so")) {
                    kind = "lib";
                } else if (lp.endsWith(".js") || lp.endsWith(".css")) {
                    kind = "web";
                }
            }
        }
        String alias = match(PxToken.Type.KW_AS) ? consume(PxToken.Type.IDENTIFIER, "Alias naam chahiye").value : defaultAlias(path, kind);
        consumeLineEnd();
        return new PxAst.UseDecl(path, alias, isNative, kind, PxAst.Span.from(kw));
    }

    private String defaultAlias(String path, String kind) {
        String p = path.replace('\\', '/');
        String lp = p.toLowerCase(java.util.Locale.US);
        String[] exts = { ".px", ".jar", ".aar", ".dex", ".so", ".js", ".css" };
        for (int i = 0; i < exts.length; i++) {
            if (lp.endsWith(exts[i])) {
                p = p.substring(0, p.length() - exts[i].length());
                break;
            }
        }
        int slash = p.lastIndexOf('/');
        if (slash >= 0) p = p.substring(slash + 1);
        int dot = p.lastIndexOf('.');
        if ("java".equals(kind)) return dot >= 0 ? p.substring(dot + 1) : p;
        String base = dot >= 0 ? p.substring(dot + 1) : p;
        StringBuilder clean = new StringBuilder();
        for (int i = 0; i < base.length(); i++) {
            char c = base.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '_') clean.append(c);
            else clean.append('_');
        }
        return clean.length() == 0 ? "lib" : clean.toString();
    }

    private PxAst.ClassDecl parseClass(boolean isStruct, boolean isShared) {
        PxToken kw = consume(isStruct ? PxToken.Type.KW_STRUCT : PxToken.Type.KW_CLASS,
        isStruct ? "'struct' expected" : "'class' expected");
        PxToken name = consume(PxToken.Type.IDENTIFIER, (isStruct ? "Struct" : "Class") + " ka naam chahiye");
        String superClass = null;
        if (match(PxToken.Type.LPAREN)) {
            if (!check(PxToken.Type.RPAREN)) {
                StringBuilder sc = new StringBuilder(consumeName("Parent class ka naam chahiye"));
                while (match(PxToken.Type.DOT)) sc.append('.').append(consumeName("Parent class segment chahiye"));
                superClass = sc.toString();
            }
            consume(PxToken.Type.RPAREN, "')' expected");
        }
        consumeBlockColon((isStruct ? "'struct " : "'class ") + name.value + "' ke baad ':' ya nayi line lagao");
        skipNewlines();

        List<PxAst.FieldDecl> fields = new ArrayList<PxAst.FieldDecl>();
        List<PxAst.FunctionDecl> methods = new ArrayList<PxAst.FunctionDecl>();

        if (match(PxToken.Type.INDENT)) {
            skipNewlines();
            while (!check(PxToken.Type.DEDENT) && !isAtEnd()) {
                int before = pos;
                try {
                    if (check(PxToken.Type.AT)) {
                        List<String> decs = parseDecorators();
                        boolean decNative = hasNativeDecorator(decs);
                        boolean decShared = match(PxToken.Type.KW_SHARE);
                        if (match(PxToken.Type.KW_NATIVE)) decNative = true;
                        if (check(PxToken.Type.KW_FN)) methods.add(parseFunction(decNative, decShared));
                        else fields.add(parseFieldDecl());
                    } else if (check(PxToken.Type.KW_NATIVE)) {
                        advance();
                        methods.add(parseFunction(true, false));
                    } else if (check(PxToken.Type.KW_FN)) {
                        methods.add(parseFunction(false, false));
                    } else if (check(PxToken.Type.KW_SHARE)) {
                        advance();
                        if (check(PxToken.Type.KW_NATIVE)) {
                            advance();
                            methods.add(parseFunction(true, true));
                        } else if (check(PxToken.Type.KW_FN)) {
                            methods.add(parseFunction(false, true));
                        } else {
                            fields.add(parseFieldDecl());
                        }
                    } else {
                        PxToken next = peek();
                        if (next.type == PxToken.Type.IDENTIFIER && "pass".equals(next.value)
                        && (peekNext().type == PxToken.Type.NEWLINE || peekNext().type == PxToken.Type.DEDENT || peekNext().type == PxToken.Type.EOF)) {
                            advance();
                            consumeLineEnd();
                        } else {
                            fields.add(parseFieldDecl());
                        }
                    }
                } catch (PxParseException pe) {
                    if (!recoverErrors) throw pe;
                    errors.add(pe);
                    recoverLine(before);
                }
                skipNewlines();
            }
            consume(PxToken.Type.DEDENT, (isStruct ? "Struct '" : "Class '") + name.value + "' ka block band karo");
        }
        return new PxAst.ClassDecl(isStruct, isShared, name.value, superClass, fields, methods, PxAst.Span.from(kw));
    }

    private PxAst.FieldDecl parseFieldDecl() {
        PxToken fn = consume(PxToken.Type.IDENTIFIER, "Field ka naam ya 'fn' expected");
        String ft = null;
        PxAst.Expr defVal = null;
        if (match(PxToken.Type.COLON)) {
            if ((check(PxToken.Type.IDENTIFIER) || peek().isKeyword()) && (isTypeWithAssignStart()
                    || peekNext().type == PxToken.Type.NEWLINE || peekNext().type == PxToken.Type.DEDENT
                    || peekNext().type == PxToken.Type.EOF || peekNext().type == PxToken.Type.LT)) {
                String c = peek().value;
                if (isKnownTypeWord(c) || isTypeWithAssignStart()) {
                    ft = parseTypeName("Field type naam chahiye");
                    if (match(PxToken.Type.ASSIGN)) defVal = parseExpr(0);
                } else {
                    defVal = parseExpr(0);
                }
            } else {
                defVal = parseExpr(0);
            }
        } else if (match(PxToken.Type.ASSIGN)) {
            defVal = parseExpr(0);
        }
        consumeLineEnd();
        return new PxAst.FieldDecl(fn.value, ft, defVal, PxAst.Span.from(fn));
    }

    private PxAst.FunctionDecl parseFunction(boolean isNative, boolean isShared) {
        PxToken kw = consume(PxToken.Type.KW_FN, "'fn' ya 'kaam' expected");
        PxToken name = consume(PxToken.Type.IDENTIFIER, "Function ka naam chahiye");
        List<PxAst.Param> params = new ArrayList<PxAst.Param>();
        if (match(PxToken.Type.LPAREN)) {
            if (!check(PxToken.Type.RPAREN)) {
                do {
                    PxToken pn = consume(PxToken.Type.IDENTIFIER, "Parameter naam chahiye");
                    String pt = match(PxToken.Type.COLON) ? parseTypeName("Type naam chahiye") : null;
                    PxAst.Expr defVal = match(PxToken.Type.ASSIGN) ? parseExpr(0) : null;
                    params.add(new PxAst.Param(pn.value, pt, defVal, PxAst.Span.from(pn)));
                } while (match(PxToken.Type.COMMA) || (!check(PxToken.Type.RPAREN) && check(PxToken.Type.IDENTIFIER)));
            }
            consume(PxToken.Type.RPAREN, "')' expected");
        } else {
            while (check(PxToken.Type.IDENTIFIER)) {
                PxToken pn = advance();
                PxAst.Expr defVal = match(PxToken.Type.ASSIGN) ? parseExpr(0) : null;
                params.add(new PxAst.Param(pn.value, null, defVal, PxAst.Span.from(pn)));
                match(PxToken.Type.COMMA);
            }
        }
        String retType = match(PxToken.Type.ARROW) ? parseTypeName("Return type chahiye") : null;
        consumeBlockColon("Function header ke baad ':' ya nayi line lagao");
        return new PxAst.FunctionDecl(isNative, isShared, name.value, params, retType, parseBlock(), PxAst.Span.from(kw));
    }

    private PxAst.ScreenDecl parseScreen() {
        PxToken kw = consume(PxToken.Type.KW_SCREEN, "'screen' expected");
        PxToken name = consume(PxToken.Type.IDENTIFIER, "Screen ka naam chahiye");
        consumeBlockColon("'screen " + name.value + "' ke baad ':' ya nayi line lagao");
        skipNewlines();

        List<PxAst.AssignStmt> states = new ArrayList<PxAst.AssignStmt>();
        List<PxAst.FunctionDecl> methods = new ArrayList<PxAst.FunctionDecl>();
        List<PxAst.UiItem> items = new ArrayList<PxAst.UiItem>();

        if (match(PxToken.Type.INDENT)) {
            skipNewlines();
            while (!check(PxToken.Type.DEDENT) && !isAtEnd()) {
                int before = pos;
                try {
                    if (check(PxToken.Type.KW_NATIVE)) {
                        advance();
                        methods.add(parseFunction(true, false));
                    } else if (check(PxToken.Type.KW_FN)) {
                        methods.add(parseFunction(false, false));
                    } else if (isStateDeclStart()) {
                        PxToken id = advance();
                        String th = null;
                        if (match(PxToken.Type.COLON)) {
                            if (check(PxToken.Type.IDENTIFIER) && peekNext().type == PxToken.Type.ASSIGN) {
                                th = consumeName("Type chahiye");
                                consume(PxToken.Type.ASSIGN, "'=' expected");
                            }
                        } else {
                            consume(PxToken.Type.ASSIGN, "'=' ya ':' expected");
                        }
                        states.add(new PxAst.AssignStmt(new PxAst.IdentExpr(id.value, PxAst.Span.from(id)),
                        th, parseScreenStateValue(id.value), false, PxAst.Span.from(id)));
                        consumeLineEnd();
                    } else {
                        items.add(parseUiItem());
                    }
                } catch (PxParseException pe) {
                    if (!recoverErrors) throw pe;
                    errors.add(pe);
                    recoverLine(before);
                }
                skipNewlines();
            }
            consume(PxToken.Type.DEDENT, "Screen '" + name.value + "' ka block band karo");
        }
        return new PxAst.ScreenDecl(name.value, states, methods, items, PxAst.Span.from(kw));
    }

    private boolean isStateDeclStart() {
        if (!check(PxToken.Type.IDENTIFIER)) return false;
        PxToken.Type t1 = peekNext().type;
        if (t1 == PxToken.Type.ASSIGN) return true;
        if (t1 != PxToken.Type.COLON) return false;
        if (peekAt(2).type == PxToken.Type.IDENTIFIER && peekAt(3).type == PxToken.Type.ASSIGN) return true;
        return peekAt(2).type != PxToken.Type.NEWLINE && !isKnownUiWord(peek().value);
    }

    private PxAst.UiItem parseUiItem() {
        if (check(PxToken.Type.KW_IF)) return parseUiIf();
        if (check(PxToken.Type.KW_FOR)) return parseUiFor();
        return parseUiWidget();
    }

    private PxAst.UiIf parseUiIf() {
        PxToken kw = consume(PxToken.Type.KW_IF, "'if' expected");
        List<PxAst.UiBranch> branches = new ArrayList<PxAst.UiBranch>();
        PxAst.Expr cond = parseExpr(0);
        consumeBlockColon("':' ya nayi line expected after if condition");
        branches.add(new PxAst.UiBranch(cond, parseUiBlock(), PxAst.Span.from(kw)));

        List<PxAst.UiItem> elseBranch = null;
        while (true) {
            int saved = pos;
            skipNewlines();
            if (check(PxToken.Type.KW_ELIF)) {
                PxToken ek = advance();
                PxAst.Expr ec = parseExpr(0);
                consumeBlockColon("':' ya nayi line expected after elif");
                branches.add(new PxAst.UiBranch(ec, parseUiBlock(), PxAst.Span.from(ek)));
            } else if (check(PxToken.Type.KW_ELSE)) {
                advance();
                consumeBlockColon("':' ya nayi line expected after else");
                elseBranch = parseUiBlock();
                break;
            } else {
                pos = saved;
                break;
            }
        }
        return new PxAst.UiIf(branches, elseBranch, PxAst.Span.from(kw));
    }

    private PxAst.UiFor parseUiFor() {
        PxToken kw = consume(PxToken.Type.KW_FOR, "'for' expected");
        PxToken var = consume(PxToken.Type.IDENTIFIER, "Loop variable chahiye");
        consume(PxToken.Type.KW_IN, "'in' expected");
        PxAst.Expr iter = parseExpr(0);
        consumeBlockColon("':' ya nayi line expected after for loop");
        return new PxAst.UiFor(var.value, iter, parseUiBlock(), PxAst.Span.from(kw));
    }

    private PxAst.UiWidget parseUiWidget() {
        PxToken wt = consume(PxToken.Type.IDENTIFIER, "Widget ka naam chahiye");
        List<PxAst.Expr> posArgs = new ArrayList<PxAst.Expr>();
        Map<String, PxAst.Expr> props = new LinkedHashMap<String, PxAst.Expr>();
        Map<String, List<PxAst.Stmt>> events = new LinkedHashMap<String, List<PxAst.Stmt>>();
        List<PxAst.UiItem> children = new ArrayList<PxAst.UiItem>();

        boolean blockDone = false;
        while (!check(PxToken.Type.NEWLINE) && !check(PxToken.Type.COLON)
        && !check(PxToken.Type.DEDENT) && !isAtEnd()) {
            if (isEventClause()) {
                String evRaw = advance().value;
                if ("on".equals(evRaw) || "par".equals(evRaw)) evRaw = consumeName("Event naam chahiye");
                String ev = normalizeEventName(evRaw);
                consumeBlockColon("Event ke baad ':' ya nayi line lagao");
                events.put(ev, parseBlock());
                blockDone = true;
                break;
            }
            if (check(PxToken.Type.IDENTIFIER) && peekNext().type == PxToken.Type.ASSIGN) {
                String k = normalizePropName(advance().value);
                advance();
                props.put(k, parseUiPropValue(k));
            } else {
                posArgs.add(parseExpr(0));
            }
            match(PxToken.Type.COMMA);
        }

        if (!blockDone) {
            if (match(PxToken.Type.COLON)) {
                parseUiBlockInto(children, events, props);
            } else {
                consumeLineEnd();
                int saved = pos;
                skipNewlines();
                if (check(PxToken.Type.INDENT)) {
                    parseUiBlockBody(children, events, props);
                } else {
                    pos = saved;
                }
            }
        }
        return new PxAst.UiWidget(normalizeWidgetName(wt.value), posArgs, props, events, children, PxAst.Span.from(wt));
    }

    private List<PxAst.UiItem> parseUiBlock() {
        List<PxAst.UiItem> out = new ArrayList<PxAst.UiItem>();
        parseUiBlockInto(out, null, null);
        return out;
    }

    private void parseUiBlockInto(List<PxAst.UiItem> children,
    Map<String, List<PxAst.Stmt>> events,
    Map<String, PxAst.Expr> props) {
        if (!check(PxToken.Type.NEWLINE)) {
            children.add(parseUiItem());
            return;
        }
        skipNewlines();
        if (!check(PxToken.Type.INDENT)) {
            recordOrThrow(peek(), "UI block ke andar indent karo");
            return;
        }
        parseUiBlockBody(children, events, props);
    }

    private void parseUiBlockBody(List<PxAst.UiItem> children,
    Map<String, List<PxAst.Stmt>> events,
    Map<String, PxAst.Expr> props) {
        consume(PxToken.Type.INDENT, "UI block ke andar indent karo");
        skipNewlines();
        while (!check(PxToken.Type.DEDENT) && !isAtEnd()) {
            int before = pos;
            try {
                if (events != null && isEventClause()) {
                    String evRaw = advance().value;
                    if ("on".equals(evRaw) || "par".equals(evRaw)) evRaw = consumeName("Event naam chahiye");
                    String ev = normalizeEventName(evRaw);
                    consumeBlockColon("':' ya nayi line expected after event");
                    events.put(ev, parseBlock());
                } else if (props != null && check(PxToken.Type.IDENTIFIER) && (peekNext().type == PxToken.Type.ASSIGN
                || (peekNext().type == PxToken.Type.COLON && peekAt(2).type != PxToken.Type.NEWLINE && !isKnownUiWord(peek().value)))) {
                    String k = normalizePropName(advance().value);
                    advance();
                    props.put(k, parseUiPropValue(k));
                    consumeLineEnd();
                } else {
                    children.add(parseUiItem());
                }
            } catch (PxParseException pe) {
                if (!recoverErrors) throw pe;
                errors.add(pe);
                recoverLine(before);
            }
            skipNewlines();
        }
        consume(PxToken.Type.DEDENT, "UI block ka indentation band karo");
    }

    private boolean isEventClause() {
        if (!check(PxToken.Type.IDENTIFIER)) return false;
        String val = peek().value;
        PxToken.Type t1 = peekNext().type;
        if (val.startsWith("on") && val.length() > 2) {
            if (t1 == PxToken.Type.COLON) return true;
            if (t1 == PxToken.Type.NEWLINE && isNextNonNewlineIndent(2)) return true;
        }
        if (("on".equals(val) || "par".equals(val)) && (t1 == PxToken.Type.IDENTIFIER || peekNext().isKeyword())) {
            PxToken.Type t2 = peekAt(2).type;
            if (t2 == PxToken.Type.COLON) return true;
            if (t2 == PxToken.Type.NEWLINE && isNextNonNewlineIndent(3)) return true;
        }
        return false;
    }

    private PxAst.Expr parseUiPropValue(String propKey) {
        PxAst.Expr e = parseExpr(0);
        if (e instanceof PxAst.IdentExpr) {
            String low = ((PxAst.IdentExpr) e).name.toLowerCase(java.util.Locale.US);
            if (("bg".equals(propKey) || "color".equals(propKey) || "border".equals(propKey) || "theme".equals(propKey))
                    && isColorWord(low)) {
                return new PxAst.LiteralExpr(low, e.span);
            }
            if (("align".equals(propKey) && ("center".equals(low) || "left".equals(low) || "right".equals(low) || "start".equals(low) || "end".equals(low)))
                    || ("font".equals(propKey) && ("mono".equals(low) || "code".equals(low) || "serif".equals(low) || "sans".equals(low)))
                    || ("width".equals(propKey) && ("wrap".equals(low) || "full".equals(low)))) {
                return new PxAst.LiteralExpr(low, e.span);
            }
        }
        return e;
    }

    private PxAst.Expr parseScreenStateValue(String stateName) {
        PxAst.Expr e = parseExpr(0);
        if (e instanceof PxAst.IdentExpr && stateName != null) {
            String sn = stateName.toLowerCase(java.util.Locale.US);
            String low = ((PxAst.IdentExpr) e).name.toLowerCase(java.util.Locale.US);
            if (("bg".equals(sn) || "background".equals(sn) || "piche".equals(sn) || "theme".equals(sn)) && isColorWord(low)) {
                return new PxAst.LiteralExpr(low, e.span);
            }
        }
        return e;
    }

    private boolean isColorWord(String low) {
        return "white".equals(low) || "safed".equals(low) || "light".equals(low) || "dark".equals(low)
                || "black".equals(low) || "kala".equals(low) || "amoled".equals(low)
                || "red".equals(low) || "laal".equals(low) || "green".equals(low) || "hara".equals(low)
                || "blue".equals(low) || "neela".equals(low) || "yellow".equals(low) || "peela".equals(low)
                || "orange".equals(low) || "purple".equals(low) || "pink".equals(low) || "cyan".equals(low)
                || "gray".equals(low) || "grey".equals(low) || "transparent".equals(low);
    }

    private String normalizeWidgetName(String w) { return PxParserTables.normalizeWidgetName(w); }
    private String normalizePropName(String k) { return PxParserTables.normalizePropName(k); }
    private String normalizeEventName(String e) { return PxParserTables.normalizeEventName(e); }
    private boolean isKnownUiWord(String raw) { return PxParserTables.isKnownUiWord(raw); }

    // ==================== STATEMENTS ====================

    private List<PxAst.Stmt> parseBlock() {
        List<PxAst.Stmt> list = new ArrayList<PxAst.Stmt>();
        if (!check(PxToken.Type.NEWLINE)) {
            list.add(parseSimpleStmt(false));
            consumeLineEnd();
            return list;
        }
        skipNewlines();
        if (!match(PxToken.Type.INDENT)) {
            recordOrThrow(peek(), "Block ke liye indent chahiye");
            return list;
        }
        skipNewlines();
        while (!check(PxToken.Type.DEDENT) && !isAtEnd()) {
            int before = pos;
            try {
                list.add(parseStatement());
            } catch (PxParseException pe) {
                if (!recoverErrors) throw pe;
                errors.add(pe);
                recoverLine(before);
            }
            skipNewlines();
        }
        consume(PxToken.Type.DEDENT, "Block ka indentation band karo");
        return list;
    }

    private PxAst.Stmt parseStatement() {
        if (check(PxToken.Type.KW_IF)) return parseIfStmt();
        if (check(PxToken.Type.KW_FOR)) return parseForStmt();
        if (check(PxToken.Type.KW_WHILE)) return parseWhileStmt();
        if (check(PxToken.Type.KW_TRY)) return parseTryStmt();
        if (check(PxToken.Type.KW_MATCH)) return parseMatchStmt();
        PxAst.Stmt s = parseSimpleStmt(false);
        consumeLineEnd();
        return s;
    }

    private PxAst.IfStmt parseIfStmt() {
        PxToken kw = consume(PxToken.Type.KW_IF, "'if' expected");
        List<PxAst.IfBranch> branches = new ArrayList<PxAst.IfBranch>();
        PxAst.Expr cond = parseExpr(0);
        consumeBlockColon("':' ya nayi line expected after if condition");
        branches.add(new PxAst.IfBranch(cond, parseBlock(), PxAst.Span.from(kw)));

        List<PxAst.Stmt> elseBranch = null;
        while (true) {
            int saved = pos;
            skipNewlines();
            if (check(PxToken.Type.KW_ELIF)) {
                PxToken ek = advance();
                PxAst.Expr ec = parseExpr(0);
                consumeBlockColon("':' ya nayi line expected after elif");
                branches.add(new PxAst.IfBranch(ec, parseBlock(), PxAst.Span.from(ek)));
            } else if (check(PxToken.Type.KW_ELSE)) {
                advance();
                consumeBlockColon("':' ya nayi line expected after else");
                elseBranch = parseBlock();
                break;
            } else {
                pos = saved;
                break;
            }
        }
        return new PxAst.IfStmt(branches, elseBranch, PxAst.Span.from(kw));
    }

    private PxAst.ForStmt parseForStmt() {
        PxToken kw = consume(PxToken.Type.KW_FOR, "'for' expected");
        PxToken var = consume(PxToken.Type.IDENTIFIER, "Loop variable chahiye");
        consume(PxToken.Type.KW_IN, "'in' expected");
        PxAst.Expr iter = parseExpr(0);
        consumeBlockColon("':' ya nayi line expected after for loop");
        return new PxAst.ForStmt(var.value, iter, parseBlock(), PxAst.Span.from(kw));
    }

    private PxAst.WhileStmt parseWhileStmt() {
        PxToken kw = consume(PxToken.Type.KW_WHILE, "'while' expected");
        PxAst.Expr cond = parseExpr(0);
        consumeBlockColon("':' ya nayi line expected after while condition");
        return new PxAst.WhileStmt(cond, parseBlock(), PxAst.Span.from(kw));
    }

    private PxAst.MatchStmt parseMatchStmt() {
        PxToken kw = consume(PxToken.Type.KW_MATCH, "'match' expected");
        PxAst.Expr target = parseExpr(0);
        consumeBlockColon("'match' ke baad ':' ya nayi line lagao");
        skipNewlines();
        consume(PxToken.Type.INDENT, "'match' block ke andar indent karo");
        List<PxAst.MatchCase> cases = new ArrayList<PxAst.MatchCase>();
        List<PxAst.Stmt> defaultBody = null;
        skipNewlines();
        while (!check(PxToken.Type.DEDENT) && !isAtEnd()) {
            if (check(PxToken.Type.KW_CASE)) {
                PxToken ck = advance();
                List<PxAst.Expr> pats = new ArrayList<PxAst.Expr>();
                do {
                    pats.add(parseExpr(0));
                } while (match(PxToken.Type.COMMA));
                consumeBlockColon("'case' ke baad ':' ya nayi line lagao");
                cases.add(new PxAst.MatchCase(pats, parseBlock(), PxAst.Span.from(ck)));
            } else if (check(PxToken.Type.KW_DEFAULT) || check(PxToken.Type.KW_ELSE)) {
                advance();
                consumeBlockColon("'default' ke baad ':' ya nayi line lagao");
                defaultBody = parseBlock();
            } else {
                throw error(peek(), "'match' ke andar 'case' ya 'default' chahiye");
            }
            skipNewlines();
        }
        consume(PxToken.Type.DEDENT, "'match' block band karo");
        return new PxAst.MatchStmt(target, cases, defaultBody, PxAst.Span.from(kw));
    }

    private PxAst.TryStmt parseTryStmt() {
        PxToken kw = consume(PxToken.Type.KW_TRY, "'try' expected");
        consumeBlockColon("'try' ke baad ':' ya nayi line lagao");
        List<PxAst.Stmt> tryBody = parseBlock();

        String catchVar = null;
        List<PxAst.Stmt> catchBody = null;
        List<PxAst.Stmt> finallyBody = null;

        int saved = pos;
        skipNewlines();
        if (check(PxToken.Type.KW_CATCH)) {
            advance();
            if (match(PxToken.Type.LPAREN)) {
                catchVar = consume(PxToken.Type.IDENTIFIER, "Catch variable ka naam chahiye").value;
                consume(PxToken.Type.RPAREN, "')' expected");
            } else if (check(PxToken.Type.IDENTIFIER)) {
                catchVar = advance().value;
            }
            consumeBlockColon("'catch' ke baad ':' ya nayi line lagao");
            catchBody = parseBlock();
        } else {
            pos = saved;
        }

        saved = pos;
        skipNewlines();
        if (check(PxToken.Type.KW_FINALLY)) {
            advance();
            consumeBlockColon("'finally' ke baad ':' ya nayi line lagao");
            finallyBody = parseBlock();
        } else {
            pos = saved;
        }

        if (catchBody == null && finallyBody == null) {
            recordOrThrow(kw, "'try' block ke saath 'catch' ya 'finally' zaroori hai");
        }
        return new PxAst.TryStmt(tryBody, catchVar, catchBody, finallyBody, PxAst.Span.from(kw));
    }

    private PxAst.Stmt parseSimpleStmt(boolean isShared) {
        if (check(PxToken.Type.KW_RETURN)) {
            PxToken kw = advance();
            PxAst.Expr val = (check(PxToken.Type.NEWLINE) || check(PxToken.Type.DEDENT) || isAtEnd()) ? null : parseExpr(0);
            return new PxAst.ReturnStmt(val, PxAst.Span.from(kw));
        }
        if (check(PxToken.Type.KW_THROW)) {
            PxToken kw = advance();
            PxAst.Expr val = (check(PxToken.Type.NEWLINE) || check(PxToken.Type.DEDENT) || isAtEnd())
            ? new PxAst.LiteralExpr("Error", PxAst.Span.from(kw))
            : parseExpr(0);
            return new PxAst.ThrowStmt(val, PxAst.Span.from(kw));
        }
        if (check(PxToken.Type.KW_BREAK)) return new PxAst.BreakStmt(PxAst.Span.from(advance()));
        if (check(PxToken.Type.KW_CONTINUE)) return new PxAst.ContinueStmt(PxAst.Span.from(advance()));
        if (check(PxToken.Type.IDENTIFIER) && ("pass".equals(peek().value) || "chhodo".equals(peek().value))
                && (peekNext().type == PxToken.Type.NEWLINE || peekNext().type == PxToken.Type.DEDENT || peekNext().type == PxToken.Type.EOF)) {
            PxToken pt = advance();
            return new PxAst.ExprStmt(new PxAst.LiteralExpr(null, PxAst.Span.from(pt)), PxAst.Span.from(pt));
        }
        if (check(PxToken.Type.KW_LET)) {
            PxToken kw = advance();
            PxToken vn = consume(PxToken.Type.IDENTIFIER, "Variable ka naam chahiye");
            PxAst.IdentExpr idExpr = new PxAst.IdentExpr(vn.value, PxAst.Span.from(vn));
            String typeHint = null;
            PxAst.Expr rhs;
            if (match(PxToken.Type.COLON)) {
                if (isTypeWithAssignStart()) {
                    typeHint = parseTypeName("Type naam chahiye");
                    consume(PxToken.Type.ASSIGN, "'=' expected");
                    rhs = parseExpr(0);
                } else {
                    rhs = parseExpr(0);
                }
            } else if (match(PxToken.Type.ASSIGN)) {
                rhs = parseExpr(0);
            } else {
                rhs = new PxAst.LiteralExpr(null, PxAst.Span.from(kw));
            }
            return new PxAst.AssignStmt(idExpr, typeHint, rhs, isShared, true, PxAst.Span.from(kw));
        }

        PxAst.Expr left = parseExpr(0);
        if ((left instanceof PxAst.IdentExpr || left instanceof PxAst.MemberExpr || left instanceof PxAst.IndexExpr)
        && match(PxToken.Type.COLON)) {
            if (left instanceof PxAst.IdentExpr && check(PxToken.Type.IDENTIFIER) && peekNext().type == PxToken.Type.ASSIGN) {
                String typeHint = parseTypeName("Type naam chahiye");
                consume(PxToken.Type.ASSIGN, "'=' expected");
                return new PxAst.AssignStmt(left, typeHint, parseExpr(0), isShared, left.span);
            }
            return new PxAst.AssignStmt(left, null, parseExpr(0), isShared, left.span);
        }
        if (match(PxToken.Type.ASSIGN)) {
            checkAssignable(left, previous());
            return new PxAst.AssignStmt(left, null, parseExpr(0), isShared, left.span);
        }
        PxToken.Type compOp = matchCompoundOp();
        if (compOp != null) {
            PxToken opTok = previous();
            checkAssignable(left, opTok);
            PxAst.Expr rhs = new PxAst.BinaryExpr(left, compOp, parseExpr(0), PxAst.Span.from(opTok));
            return new PxAst.AssignStmt(left, null, rhs, isShared, left.span);
        }
        if (match(PxToken.Type.INC) || match(PxToken.Type.DEC)) {
            PxToken opTok = previous();
            checkAssignable(left, opTok);
            PxToken.Type bin = (opTok.type == PxToken.Type.INC) ? PxToken.Type.PLUS : PxToken.Type.MINUS;
            PxAst.Expr rhs = new PxAst.BinaryExpr(left, bin, new PxAst.LiteralExpr(Long.valueOf(1L), PxAst.Span.from(opTok)), PxAst.Span.from(opTok));
            return new PxAst.AssignStmt(left, null, rhs, isShared, left.span);
        }
        if ((left instanceof PxAst.IdentExpr || left instanceof PxAst.MemberExpr) && isBareArgStart()) {
            List<PxAst.CallArg> args = new ArrayList<PxAst.CallArg>();
            while (!check(PxToken.Type.NEWLINE) && !check(PxToken.Type.DEDENT) && !isAtEnd()) {
                PxAst.Expr ae = parseExpr(0);
                args.add(new PxAst.CallArg(null, ae, ae.span));
                match(PxToken.Type.COMMA);
            }
            return new PxAst.ExprStmt(new PxAst.CallExpr(left, args, left.span), left.span);
        }
        return new PxAst.ExprStmt(left, left.span);
    }

    private boolean isBareArgStart() {
        PxToken.Type t = peek().type;
        return t == PxToken.Type.STRING || t == PxToken.Type.FSTRING
        || t == PxToken.Type.NUMBER_INT || t == PxToken.Type.NUMBER_DEC
        || t == PxToken.Type.KW_TRUE || t == PxToken.Type.KW_FALSE
        || t == PxToken.Type.KW_NULL || t == PxToken.Type.IDENTIFIER
        || t == PxToken.Type.LBRACKET || t == PxToken.Type.KW_THIS;
    }

    // ==================== PRATT EXPRESSION PARSER ====================

    private PxAst.Expr parseExpr(int minPrec) {
        PxAst.Expr left = parsePrefix();
        while (true) {
            PxToken.Type t = peek().type;
            if (t == PxToken.Type.DOT || t == PxToken.Type.SAFE_DOT) {
                PxToken dot = advance();
                String prop = consumeName("'.' ke baad property naam chahiye");
                left = new PxAst.MemberExpr(left, prop, dot.type == PxToken.Type.SAFE_DOT, PxAst.Span.from(dot));
                continue;
            }
            if (t == PxToken.Type.LPAREN) {
                PxToken lp = advance();
                List<PxAst.CallArg> args = new ArrayList<PxAst.CallArg>();
                if (!check(PxToken.Type.RPAREN)) {
                    do {
                        if (check(PxToken.Type.RPAREN)) break;
                        if (check(PxToken.Type.IDENTIFIER) && peekNext().type == PxToken.Type.ASSIGN) {
                            PxToken an = advance(); advance();
                            args.add(new PxAst.CallArg(an.value, parseExpr(0), PxAst.Span.from(an)));
                        } else {
                            PxAst.Expr ae = parseExpr(0);
                            args.add(new PxAst.CallArg(null, ae, ae.span));
                        }
                    } while (match(PxToken.Type.COMMA));
                }
                consume(PxToken.Type.RPAREN, "')' expected");
                left = new PxAst.CallExpr(left, args, PxAst.Span.from(lp));
                continue;
            }
            if (t == PxToken.Type.LBRACKET) {
                PxToken lb = advance();
                PxAst.Expr idx;
                if (match(PxToken.Type.RANGE)) {
                    PxAst.Expr end = check(PxToken.Type.RBRACKET) ? null : parseExpr(0);
                    idx = new PxAst.RangeExpr(new PxAst.LiteralExpr(0L, PxAst.Span.from(lb)), end != null ? end : new PxAst.LiteralExpr(Long.MAX_VALUE, PxAst.Span.from(lb)), PxAst.Span.from(lb));
                } else {
                    idx = parseExpr(0);
                    if (match(PxToken.Type.RANGE)) {
                        PxAst.Expr end = check(PxToken.Type.RBRACKET) ? null : parseExpr(0);
                        idx = new PxAst.RangeExpr(idx, end != null ? end : new PxAst.LiteralExpr(Long.MAX_VALUE, PxAst.Span.from(lb)), PxAst.Span.from(lb));
                    }
                }
                consume(PxToken.Type.RBRACKET, "']' expected");
                left = new PxAst.IndexExpr(left, idx, PxAst.Span.from(lb));
                continue;
            }
            if (t == PxToken.Type.QUESTION && 1 > minPrec) {
                PxToken q = advance();
                PxAst.Expr thenE = parseExpr(0);
                consume(PxToken.Type.COLON, "Ternary '?' ke baad ':' lagao");
                PxAst.Expr elseE = parseExpr(0);
                left = new PxAst.TernaryExpr(left, thenE, elseE, PxAst.Span.from(q));
                continue;
            }
            int prec = infixPrec(t);
            PxToken.Type wordOp = null;
            if (prec <= 0 && t == PxToken.Type.IDENTIFIER && canFollowWordOp(peekNext().type)) {
                wordOp = matchWordOp(peek().value);
                if (wordOp != null) prec = infixPrec(wordOp);
            }
            if (prec <= minPrec) break;
            PxToken op = advance();
            PxToken.Type actualOp = wordOp != null ? wordOp : op.type;
            PxAst.Expr right = parseExpr(actualOp == PxToken.Type.POW ? prec - 1 : prec);
            if (actualOp == PxToken.Type.POW) {
                List<PxAst.CallArg> pargs = new ArrayList<PxAst.CallArg>(2);
                pargs.add(new PxAst.CallArg(null, left, left.span));
                pargs.add(new PxAst.CallArg(null, right, right.span));
                left = new PxAst.CallExpr(new PxAst.IdentExpr("pow", PxAst.Span.from(op)), pargs, PxAst.Span.from(op));
            } else {
                left = (actualOp == PxToken.Type.RANGE)
                        ? new PxAst.RangeExpr(left, right, PxAst.Span.from(op))
                        : new PxAst.BinaryExpr(left, actualOp, right, PxAst.Span.from(op));
            }
        }
        return left;
    }

    private PxAst.Expr parsePrefix() {
        PxToken tok = peek();
        if (match(PxToken.Type.NOT) || match(PxToken.Type.MINUS) || match(PxToken.Type.PLUS) || match(PxToken.Type.BIT_NOT)) {
            PxToken op = previous();
            PxAst.Expr r = parseExpr(13);
            return (op.type == PxToken.Type.PLUS) ? r : new PxAst.UnaryExpr(op.type, r, PxAst.Span.from(op));
        }
        if (match(PxToken.Type.NUMBER_INT)) return new PxAst.LiteralExpr(Long.valueOf(Long.parseLong(tok.value)), PxAst.Span.from(tok));
        if (match(PxToken.Type.NUMBER_DEC)) return new PxAst.LiteralExpr(Double.valueOf(Double.parseDouble(tok.value)), PxAst.Span.from(tok));
        if (match(PxToken.Type.STRING)) {
            if (tok.value.contains("{") && tok.value.contains("}")) {
                return parseFString(tok, false);
            }
            return new PxAst.LiteralExpr(tok.value, PxAst.Span.from(tok));
        }
        if (match(PxToken.Type.FSTRING)) return parseFString(tok, true);
        if (match(PxToken.Type.KW_TRUE)) return new PxAst.LiteralExpr(Boolean.TRUE, PxAst.Span.from(tok));
        if (match(PxToken.Type.KW_FALSE)) return new PxAst.LiteralExpr(Boolean.FALSE, PxAst.Span.from(tok));
        if (match(PxToken.Type.KW_NULL)) return new PxAst.LiteralExpr(null, PxAst.Span.from(tok));
        if (match(PxToken.Type.KW_THIS)) return new PxAst.ThisExpr(PxAst.Span.from(tok));
        if (match(PxToken.Type.KW_SUPER)) return new PxAst.SuperExpr(PxAst.Span.from(tok));
        if (check(PxToken.Type.KW_FN)) return parseFnLambda();
        if (check(PxToken.Type.IDENTIFIER) && peekNext().type == PxToken.Type.FAT_ARROW) {
            PxToken pn = advance();
            PxToken fa = advance();
            List<PxAst.Param> ps = new ArrayList<PxAst.Param>();
            ps.add(new PxAst.Param(pn.value, null, null, PxAst.Span.from(pn)));
            return new PxAst.LambdaExpr(ps, parseExpr(0), null, PxAst.Span.from(fa));
        }
        if (match(PxToken.Type.IDENTIFIER)) {
            PxAst.Span sp = PxAst.Span.from(tok);
            if ("khali_soochi".equals(tok.value) || "empty_list".equals(tok.value)) {
                return new PxAst.ListExpr(new ArrayList<PxAst.Expr>(), sp);
            }
            if ("khali_naksha".equals(tok.value) || "empty_map".equals(tok.value)) {
                return new PxAst.MapExpr(new ArrayList<PxAst.MapEntry>(), sp);
            }
            if ("khali_shabd".equals(tok.value) || "empty_text".equals(tok.value)) {
                return new PxAst.LiteralExpr("", sp);
            }
            return new PxAst.IdentExpr(tok.value, sp);
        }
        if (check(PxToken.Type.LPAREN) && isParenLambda()) return parseParenLambda();
        if (match(PxToken.Type.LPAREN)) {
            PxAst.Expr inner = parseExpr(0);
            consume(PxToken.Type.RPAREN, "')' expected");
            return inner;
        }
        if (match(PxToken.Type.LBRACKET)) return parseListOrMap(previous());
        throw error(tok, "Unexpected token: '" + tok.value + "'");
    }

    private boolean isParenLambda() {
        int i = pos + 1;
        int depth = 1;
        while (i < tokens.size() && depth > 0) {
            PxToken.Type t = tokens.get(i).type;
            if (t == PxToken.Type.LPAREN) depth++;
            else if (t == PxToken.Type.RPAREN) depth--;
            i++;
        }
        return depth == 0 && i < tokens.size() && tokens.get(i).type == PxToken.Type.FAT_ARROW;
    }

    private PxAst.LambdaExpr parseParenLambda() {
        PxToken lp = consume(PxToken.Type.LPAREN, "'(' expected");
        List<PxAst.Param> params = parseParamList();
        consume(PxToken.Type.RPAREN, "')' expected");
        consume(PxToken.Type.FAT_ARROW, "'=>' expected");
        return new PxAst.LambdaExpr(params, parseExpr(0), null, PxAst.Span.from(lp));
    }

    private PxAst.LambdaExpr parseFnLambda() {
        PxToken kw = consume(PxToken.Type.KW_FN, "'fn' expected");
        consume(PxToken.Type.LPAREN, "'(' expected");
        List<PxAst.Param> params = parseParamList();
        consume(PxToken.Type.RPAREN, "')' expected");
        if (match(PxToken.Type.ARROW)) parseTypeName("Return type chahiye");
        if (match(PxToken.Type.FAT_ARROW)) {
            return new PxAst.LambdaExpr(params, parseExpr(0), null, PxAst.Span.from(kw));
        }
        consume(PxToken.Type.COLON, "Lambda ke baad ':' ya '=>' lagao");
        if (!check(PxToken.Type.NEWLINE)) {
            List<PxAst.Stmt> single = new ArrayList<PxAst.Stmt>();
            single.add(parseSimpleStmt(false));
            return new PxAst.LambdaExpr(params, null, single, PxAst.Span.from(kw));
        }
        return new PxAst.LambdaExpr(params, null, parseBlock(), PxAst.Span.from(kw));
    }

    private List<PxAst.Param> parseParamList() {
        List<PxAst.Param> params = new ArrayList<PxAst.Param>();
        if (!check(PxToken.Type.RPAREN)) {
            do {
                PxToken pn = consume(PxToken.Type.IDENTIFIER, "Parameter naam chahiye");
                String pt = match(PxToken.Type.COLON) ? parseTypeName("Type naam chahiye") : null;
                PxAst.Expr defVal = match(PxToken.Type.ASSIGN) ? parseExpr(0) : null;
                params.add(new PxAst.Param(pn.value, pt, defVal, PxAst.Span.from(pn)));
            } while (match(PxToken.Type.COMMA));
        }
        return params;
    }

    private PxAst.Expr parseListOrMap(PxToken lb) {
        PxAst.Span sp = PxAst.Span.from(lb);
        if (match(PxToken.Type.RBRACKET)) return new PxAst.ListExpr(new ArrayList<PxAst.Expr>(), sp);
        if (match(PxToken.Type.COLON)) {
            consume(PxToken.Type.RBRACKET, "']' expected for empty map '[:]'");
            return new PxAst.MapExpr(new ArrayList<PxAst.MapEntry>(), sp);
        }
        PxAst.Expr first = parseExpr(0);
        if (match(PxToken.Type.COLON)) {
            List<PxAst.MapEntry> entries = new ArrayList<PxAst.MapEntry>();
            entries.add(new PxAst.MapEntry(first, parseExpr(0)));
            while (match(PxToken.Type.COMMA)) {
                if (check(PxToken.Type.RBRACKET)) break;
                PxAst.Expr k = parseExpr(0);
                consume(PxToken.Type.COLON, "Map mein ':' lagao");
                entries.add(new PxAst.MapEntry(k, parseExpr(0)));
            }
            consume(PxToken.Type.RBRACKET, "']' expected");
            return new PxAst.MapExpr(entries, sp);
        }
        List<PxAst.Expr> elems = new ArrayList<PxAst.Expr>();
        elems.add(first);
        while (match(PxToken.Type.COMMA)) {
            if (check(PxToken.Type.RBRACKET)) break;
            elems.add(parseExpr(0));
        }
        consume(PxToken.Type.RBRACKET, "']' expected");
        return new PxAst.ListExpr(elems, sp);
    }

    private PxAst.Expr parseFString(PxToken tok, boolean strict) {
        String s = tok.value;
        PxAst.Span sp = PxAst.Span.from(tok);
        if (s.isEmpty()) return new PxAst.LiteralExpr("", sp);
        List<PxAst.Expr> parts = new ArrayList<PxAst.Expr>();
        StringBuilder lit = new StringBuilder();
        int i = 0, n = s.length();
        while (i < n) {
            char c = s.charAt(i);
            if (c == '{') {
                if (i + 1 < n && s.charAt(i + 1) == '{') {
                    lit.append('{'); i += 2; continue;
                }
                int j = i + 1, depth = 1;
                while (j < n && depth > 0) {
                    char ch = s.charAt(j);
                    if (ch == '{') depth++;
                    else if (ch == '}') depth--;
                    if (depth > 0) j++;
                }
                if (j >= n) {
                    if (strict) throw error(tok, "f-string mein '}' band nahi hai");
                    lit.append(s.substring(i)); break;
                }
                String inner = s.substring(i + 1, j).trim();
                PxAst.Expr parsed = null;
                boolean looksLikeJson = !strict && (inner.indexOf(':') >= 0 || inner.startsWith("\""));
                if (!inner.isEmpty() && !looksLikeJson) {
                    try {
                        PxLexer subLex = new PxLexer(fileName, inner, tok.line, tok.column + i + 1);
                        PxParser sub = new PxParser(subLex.tokenize());
                        PxAst.Expr e = sub.parseExpr(0);
                        sub.skipNewlines();
                        if (sub.isAtEnd()) parsed = e;
                    } catch (Throwable ex) {
                        if (strict) recordOrThrow(tok, "f-string expression error: " + ex.getMessage());
                    }
                }
                if (parsed != null) {
                    if (lit.length() > 0) { parts.add(new PxAst.LiteralExpr(lit.toString(), sp)); lit.setLength(0); }
                    parts.add(parsed);
                } else {
                    lit.append(s, i, j + 1);
                }
                i = j + 1;
            } else if (c == '}' && i + 1 < n && s.charAt(i + 1) == '}') {
                lit.append('}'); i += 2;
            } else {
                lit.append(c); i++;
            }
        }
        if (lit.length() > 0) parts.add(new PxAst.LiteralExpr(lit.toString(), sp));
        if (parts.isEmpty()) return new PxAst.LiteralExpr("", sp);
        PxAst.Expr res = parts.get(0);
        if (!(res instanceof PxAst.LiteralExpr && ((PxAst.LiteralExpr) res).value instanceof String)) {
            res = new PxAst.BinaryExpr(new PxAst.LiteralExpr("", sp), PxToken.Type.PLUS, res, sp);
        }
        for (int k = 1; k < parts.size(); k++) res = new PxAst.BinaryExpr(res, PxToken.Type.PLUS, parts.get(k), sp);
        return res;
    }

    private boolean canFollowWordOp(PxToken.Type next) {
        return next != PxToken.Type.NEWLINE && next != PxToken.Type.DEDENT
        && next != PxToken.Type.EOF && next != PxToken.Type.COLON
        && next != PxToken.Type.COMMA && next != PxToken.Type.RPAREN
        && next != PxToken.Type.RBRACKET;
    }

    private PxToken.Type matchWordOp(String w) { return PxParserTables.matchWordOp(w); }
    private int infixPrec(PxToken.Type t) { return PxParserTables.infixPrec(t); }

    private PxToken.Type matchCompoundOp() {
        if (match(PxToken.Type.PLUS_ASSIGN)) return PxToken.Type.PLUS;
        if (match(PxToken.Type.MINUS_ASSIGN)) return PxToken.Type.MINUS;
        if (match(PxToken.Type.STAR_ASSIGN)) return PxToken.Type.STAR;
        if (match(PxToken.Type.SLASH_ASSIGN)) return PxToken.Type.SLASH;
        if (match(PxToken.Type.PERCENT_ASSIGN)) return PxToken.Type.PERCENT;
        return null;
    }

    private void checkAssignable(PxAst.Expr e, PxToken tok) {
        if (!(e instanceof PxAst.IdentExpr) && !(e instanceof PxAst.MemberExpr) && !(e instanceof PxAst.IndexExpr)) {
            throw error(tok, "Is expression mein value assign nahi ho sakti");
        }
    }

    private boolean isTypeWithAssignStart() {
        if (!check(PxToken.Type.IDENTIFIER) && !peek().isKeyword()) return false;
        int i = pos + 1;
        if (i < tokens.size() && tokens.get(i).type == PxToken.Type.LT) {
            int depth = 1;
            i++;
            while (i < tokens.size() && depth > 0 && tokens.get(i).type != PxToken.Type.NEWLINE) {
                PxToken.Type tt = tokens.get(i).type;
                if (tt == PxToken.Type.LT) depth++;
                else if (tt == PxToken.Type.GT) depth--;
                i++;
            }
            if (depth != 0) return false;
        }
        return i < tokens.size() && tokens.get(i).type == PxToken.Type.ASSIGN;
    }

    private List<String> parseDecorators() {
        List<String> decs = new ArrayList<String>();
        while (match(PxToken.Type.AT)) {
            String name = consumeName("Decorator naam chahiye (jaise @fast, @tez)");
            if (match(PxToken.Type.LPAREN)) {
                int depth = 1;
                while (!isAtEnd() && depth > 0) {
                    if (match(PxToken.Type.LPAREN)) depth++;
                    else if (match(PxToken.Type.RPAREN)) depth--;
                    else advance();
                }
            }
            decs.add(name.toLowerCase(java.util.Locale.US));
            skipNewlines();
        }
        return decs;
    }

    private static boolean hasNativeDecorator(List<String> decs) {
        for (int i = 0; i < decs.size(); i++) {
            String d = decs.get(i);
            if ("fast".equals(d) || "tez".equals(d) || "native".equals(d)
                    || "metal".equals(d) || "simd".equals(d) || "inline".equals(d)) return true;
        }
        return false;
    }

    private static boolean isKnownTypeWord(String c) {
        if (c == null) return false;
        String t = c.toLowerCase(java.util.Locale.US);
        return "num".equals(t) || "int".equals(t) || "i8".equals(t) || "i16".equals(t) || "i32".equals(t) || "i64".equals(t) || "long".equals(t) || "ank".equals(t)
                || "dec".equals(t) || "double".equals(t) || "float".equals(t) || "f32".equals(t) || "f64".equals(t) || "dashamlav".equals(t)
                || "text".equals(t) || "string".equals(t) || "str".equals(t) || "shabd".equals(t)
                || "flag".equals(t) || "bool".equals(t) || "boolean".equals(t)
                || "list".equals(t) || "soochi".equals(t) || "map".equals(t) || "naksha".equals(t)
                || "tensor".equals(t) || "patra".equals(t) || "vec".equals(t) || "model".equals(t) || "jaal".equals(t)
                || "db".equals(t) || "khata".equals(t) || "bytes".equals(t) || "any".equals(t) || "void".equals(t) || "shunya".equals(t);
    }

    private String parseTypeName(String msg) {
        StringBuilder sb = new StringBuilder(consumeName(msg));
        if (match(PxToken.Type.LT)) {
            sb.append('<');
            int depth = 1;
            while (!isAtEnd() && depth > 0 && !check(PxToken.Type.NEWLINE)) {
                PxToken t = advance();
                if (t.type == PxToken.Type.LT) depth++;
                else if (t.type == PxToken.Type.GT) depth--;
                sb.append(t.value);
            }
        }
        return sb.toString();
    }

    private String consumeName(String msg) {
        PxToken t = peek();
        if (t.type == PxToken.Type.IDENTIFIER || t.isKeyword()) return advance().value;
        throw error(t, msg + " (mila: '" + t.value + "')");
    }

    private void consumeLineEnd() {
        if (pos > 0 && previous().type == PxToken.Type.DEDENT) return;
        if (!check(PxToken.Type.NEWLINE) && !check(PxToken.Type.DEDENT) && !isAtEnd()) {
            throw error(peek(), "Nayi line chahiye (extra token: '" + peek().value + "')");
        }
        match(PxToken.Type.NEWLINE);
    }

    private void consumeBlockColon(String msg) {
        if (match(PxToken.Type.COLON)) return;
        if (check(PxToken.Type.NEWLINE) || check(PxToken.Type.INDENT)) return;
        throw error(peek(), msg + " (mila: '" + peek().value + "')");
    }

    private boolean isNextNonNewlineIndent(int offset) {
        int i = pos + offset;
        while (i < tokens.size() && tokens.get(i).type == PxToken.Type.NEWLINE) i++;
        return i < tokens.size() && tokens.get(i).type == PxToken.Type.INDENT;
    }

    private void recordOrThrow(PxToken tok, String msg) {
        PxParseException pe = error(tok, msg);
        if (recoverErrors) {
            errors.add(pe);
            return;
        }
        throw pe;
    }

    private void recoverLine(int before) {
        while (!isAtEnd() && !check(PxToken.Type.NEWLINE) && !check(PxToken.Type.DEDENT)) {
            advance();
        }
        if (check(PxToken.Type.NEWLINE)) advance();
        if (pos == before && !isAtEnd()) advance();
    }

    private void skipNewlines() { while (match(PxToken.Type.NEWLINE)) {} }
    private boolean match(PxToken.Type t) { if (check(t)) { advance(); return true; } return false; }
    private boolean check(PxToken.Type t) { return peek().type == t; }
    private PxToken consume(PxToken.Type t, String msg) {
        if (check(t)) return advance();
        throw error(peek(), msg + " (mila: '" + peek().value + "')");
    }
    private PxParseException error(PxToken t, String msg) {
        return new PxParseException(msg, t.fileName, t.line, t.column);
    }
    private PxToken advance() { if (!isAtEnd()) pos++; return previous(); }
    private boolean isAtEnd() { return peek().type == PxToken.Type.EOF; }
    private PxToken peek() { return tokens.get(pos); }
    private PxToken peekNext() { return peekAt(1); }
    private PxToken peekAt(int off) {
        int i = pos + off;
        return i < tokens.size() ? tokens.get(i) : tokens.get(tokens.size() - 1);
    }
    private PxToken previous() { return tokens.get(pos - 1); }
}
