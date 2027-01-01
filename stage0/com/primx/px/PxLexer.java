package com.primx.px;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class PxLexer {

    public static final class PxLexException extends RuntimeException {
        private static final long serialVersionUID = 1L;
        public final String fileName;
        public final int line;
        public final int column;

        public PxLexException(String message, int line, int column) {
            this(message, "main.px", line, column);
        }

        public PxLexException(String message, String fileName, int line, int column) {
            super(fileName + ":" + line + ":" + column + " -> " + message);
            this.fileName = (fileName == null || fileName.isEmpty()) ? "main.px" : fileName;
            this.line = line;
            this.column = column;
        }
    }

    private static final Map<String, PxToken.Type> KEYWORDS = new HashMap<String, PxToken.Type>();

    static {
        // Core Structural Keywords (English + Python/Java aliases)
        KEYWORDS.put("app", PxToken.Type.KW_APP);
        KEYWORDS.put("allow", PxToken.Type.KW_ALLOW);
        KEYWORDS.put("use", PxToken.Type.KW_USE);
        KEYWORDS.put("import", PxToken.Type.KW_USE);
        KEYWORDS.put("share", PxToken.Type.KW_SHARE);
        KEYWORDS.put("export", PxToken.Type.KW_SHARE);
        KEYWORDS.put("as", PxToken.Type.KW_AS);
        KEYWORDS.put("screen", PxToken.Type.KW_SCREEN);
        KEYWORDS.put("class", PxToken.Type.KW_CLASS);
        KEYWORDS.put("struct", PxToken.Type.KW_STRUCT);
        KEYWORDS.put("fn", PxToken.Type.KW_FN);
        KEYWORDS.put("native", PxToken.Type.KW_NATIVE);
        KEYWORDS.put("let", PxToken.Type.KW_LET);
        KEYWORDS.put("var", PxToken.Type.KW_LET);
        KEYWORDS.put("local", PxToken.Type.KW_LET);
        KEYWORDS.put("if", PxToken.Type.KW_IF);
        KEYWORDS.put("elif", PxToken.Type.KW_ELIF);
        KEYWORDS.put("else", PxToken.Type.KW_ELSE);
        KEYWORDS.put("for", PxToken.Type.KW_FOR);
        KEYWORDS.put("in", PxToken.Type.KW_IN);
        KEYWORDS.put("while", PxToken.Type.KW_WHILE);
        KEYWORDS.put("match", PxToken.Type.KW_MATCH);
        KEYWORDS.put("case", PxToken.Type.KW_CASE);
        KEYWORDS.put("default", PxToken.Type.KW_DEFAULT);
        KEYWORDS.put("try", PxToken.Type.KW_TRY);
        KEYWORDS.put("catch", PxToken.Type.KW_CATCH);
        KEYWORDS.put("finally", PxToken.Type.KW_FINALLY);
        KEYWORDS.put("throw", PxToken.Type.KW_THROW);
        KEYWORDS.put("return", PxToken.Type.KW_RETURN);
        KEYWORDS.put("break", PxToken.Type.KW_BREAK);
        KEYWORDS.put("continue", PxToken.Type.KW_CONTINUE);

        // Hinglish Aliases (Mixed English + Hinglish supported seamlessly)
        KEYWORDS.put("parda", PxToken.Type.KW_SCREEN);
        KEYWORDS.put("page", PxToken.Type.KW_SCREEN);
        KEYWORDS.put("ijazat", PxToken.Type.KW_ALLOW);
        KEYWORDS.put("lao", PxToken.Type.KW_USE);
        KEYWORDS.put("baanto", PxToken.Type.KW_SHARE);
        KEYWORDS.put("varg", PxToken.Type.KW_CLASS);
        KEYWORDS.put("naksha", PxToken.Type.KW_STRUCT);
        KEYWORDS.put("kaam", PxToken.Type.KW_FN);
        KEYWORDS.put("tez", PxToken.Type.KW_NATIVE);
        KEYWORDS.put("naya", PxToken.Type.KW_LET);
        KEYWORDS.put("rakh", PxToken.Type.KW_LET);
        KEYWORDS.put("agar", PxToken.Type.KW_IF);
        KEYWORDS.put("warna_agar", PxToken.Type.KW_ELIF);
        KEYWORDS.put("nahi_to", PxToken.Type.KW_ELIF);
        KEYWORDS.put("warna", PxToken.Type.KW_ELSE);
        KEYWORDS.put("har", PxToken.Type.KW_FOR);
        KEYWORDS.put("mein", PxToken.Type.KW_IN);
        KEYWORDS.put("jabtak", PxToken.Type.KW_WHILE);
        KEYWORDS.put("jab_tak", PxToken.Type.KW_WHILE);
        KEYWORDS.put("milao", PxToken.Type.KW_MATCH);
        KEYWORDS.put("agar_ho", PxToken.Type.KW_CASE);
        KEYWORDS.put("baaki", PxToken.Type.KW_DEFAULT);
        KEYWORDS.put("koshish", PxToken.Type.KW_TRY);
        KEYWORDS.put("chuk", PxToken.Type.KW_TRY);
        KEYWORDS.put("pakdo", PxToken.Type.KW_CATCH);
        KEYWORDS.put("sambhalo", PxToken.Type.KW_CATCH);
        KEYWORDS.put("antmein", PxToken.Type.KW_FINALLY);
        KEYWORDS.put("aakhir", PxToken.Type.KW_FINALLY);
        KEYWORDS.put("fenko", PxToken.Type.KW_THROW);
        KEYWORDS.put("bhejo", PxToken.Type.KW_RETURN);
        KEYWORDS.put("wapas", PxToken.Type.KW_RETURN);
        KEYWORDS.put("roko", PxToken.Type.KW_BREAK);
        KEYWORDS.put("aage", PxToken.Type.KW_CONTINUE);

        // Values, Self-Reference & Logical Operators
        KEYWORDS.put("this", PxToken.Type.KW_THIS);
        KEYWORDS.put("self", PxToken.Type.KW_THIS);
        KEYWORDS.put("khud", PxToken.Type.KW_THIS);
        KEYWORDS.put("super", PxToken.Type.KW_SUPER);
        KEYWORDS.put("upar", PxToken.Type.KW_SUPER);
        KEYWORDS.put("true", PxToken.Type.KW_TRUE);
        KEYWORDS.put("haan", PxToken.Type.KW_TRUE);
        KEYWORDS.put("sahi", PxToken.Type.KW_TRUE);
        KEYWORDS.put("false", PxToken.Type.KW_FALSE);
        KEYWORDS.put("nahi", PxToken.Type.KW_FALSE);
        KEYWORDS.put("galat", PxToken.Type.KW_FALSE);
        KEYWORDS.put("null", PxToken.Type.KW_NULL);
        KEYWORDS.put("khali", PxToken.Type.KW_NULL);
        KEYWORDS.put("and", PxToken.Type.AND);
        KEYWORDS.put("aur", PxToken.Type.AND);
        KEYWORDS.put("or", PxToken.Type.OR);
        KEYWORDS.put("ya", PxToken.Type.OR);
        KEYWORDS.put("not", PxToken.Type.NOT);
        KEYWORDS.put("deny", PxToken.Type.KW_DENY);
        KEYWORDS.put("mana", PxToken.Type.KW_DENY);
        KEYWORDS.put("band", PxToken.Type.KW_DENY);
        KEYWORDS.put("jaisa", PxToken.Type.KW_AS);
        KEYWORDS.put("ya_fir", PxToken.Type.KW_ELIF);
        KEYWORDS.put("vidhi", PxToken.Type.KW_FN);
        KEYWORDS.put("chala", PxToken.Type.KW_FN);
        KEYWORDS.put("nahi_hai", PxToken.Type.NOT);
        KEYWORDS.put("def", PxToken.Type.KW_FN);
        KEYWORDS.put("me", PxToken.Type.KW_IN);
        KEYWORDS.put("except", PxToken.Type.KW_CATCH);
        KEYWORDS.put("True", PxToken.Type.KW_TRUE);
        KEYWORDS.put("sach", PxToken.Type.KW_TRUE);
        KEYWORDS.put("False", PxToken.Type.KW_FALSE);
        KEYWORDS.put("jhooth", PxToken.Type.KW_FALSE);
        KEYWORDS.put("None", PxToken.Type.KW_NULL);
        KEYWORDS.put("none", PxToken.Type.KW_NULL);
        KEYWORDS.put("tod", PxToken.Type.KW_BREAK);
        KEYWORDS.put("jab", PxToken.Type.KW_WHILE);
        KEYWORDS.put("elseif", PxToken.Type.KW_ELIF);
        KEYWORDS.put("nahito", PxToken.Type.KW_ELIF);
        KEYWORDS.put("const", PxToken.Type.KW_LET);
        KEYWORDS.put("pakka", PxToken.Type.KW_LET);
        KEYWORDS.put("sthir", PxToken.Type.KW_LET);
        KEYWORDS.put("func", PxToken.Type.KW_FN);
        KEYWORDS.put("function", PxToken.Type.KW_FN);
        KEYWORDS.put("kriya", PxToken.Type.KW_FN);
        KEYWORDS.put("switch", PxToken.Type.KW_MATCH);
        KEYWORDS.put("chuno", PxToken.Type.KW_MATCH);
        KEYWORDS.put("lautao", PxToken.Type.KW_RETURN);
        KEYWORDS.put("agla", PxToken.Type.KW_CONTINUE);
        KEYWORDS.put("khatam", PxToken.Type.KW_BREAK);
        KEYWORDS.put("galti", PxToken.Type.KW_THROW);
        KEYWORDS.put("uthao", PxToken.Type.KW_THROW);
    }

    private final String fileName;
    private final String source;
    private final int length;
    private int pos = 0;
    private int line = 1;
    private int column = 1;
    private int groupingDepth = 0;
    private boolean recoverErrors = false;
    private final List<PxLexException> errors = new ArrayList<PxLexException>();
    private final List<int[]> openGroups = new ArrayList<int[]>();

    public PxLexer(String source) {
        this("main.px", source, 1, 1);
    }

    public PxLexer(String fileName, String source) {
        this(fileName, source, 1, 1);
    }

    public PxLexer(String fileName, String source, int startLine, int startCol) {
        this.fileName = (fileName == null || fileName.isEmpty()) ? "main.px" : fileName;
        this.source = (source == null) ? "" : source;
        this.length = this.source.length();
        this.line = Math.max(1, startLine);
        this.column = Math.max(1, startCol);
    }

    public PxLexer setRecoverErrors(boolean recover) {
        this.recoverErrors = recover;
        return this;
    }

    public List<PxLexException> getErrors() {
        return errors;
    }

    private void recordOrThrow(String msg, int errLine, int errCol) {
        PxLexException ex = new PxLexException(msg, fileName, errLine, errCol);
        if (recoverErrors) {
            errors.add(ex);
            return;
        }
        throw ex;
    }

    public List<PxToken> tokenize() {
        openGroups.clear();
        List<PxToken> tokens = new ArrayList<PxToken>();
        List<Integer> indentStack = new ArrayList<Integer>();
        indentStack.add(Integer.valueOf(0));

        boolean atLineStart = true;
        int lineIndent = 0;

        while (!isAtEnd()) {
            char c = peek();

            if (atLineStart) {
                if (c == ' ') { lineIndent += 1; advance(); continue; }
                if (c == '\t') { lineIndent += 4; advance(); continue; }
                if (c == '\r') { advance(); continue; }
                if (c == '\n') { advance(); lineIndent = 0; continue; }
                if ((c == '*' && groupingDepth == 0) || c == '#' || (c == '/' && peekNext() == '/')) {
                    skipLineComment();
                    continue;
                }
                if (c == '/' && peekNext() == '*') {
                    if (skipBlockComment()) lineIndent = 0;
                    continue;
                }
                if (c == '{' || c == '}' || c == ';') {
                    advance();
                    continue;
                }
                atLineStart = false;
                if (groupingDepth == 0) {
                    int top = indentStack.get(indentStack.size() - 1).intValue();
                    if (lineIndent > top) {
                        indentStack.add(Integer.valueOf(lineIndent));
                        tokens.add(tok(PxToken.Type.INDENT, "", line, 1));
                    } else if (lineIndent < top) {
                        while (indentStack.size() > 1
                        && lineIndent < indentStack.get(indentStack.size() - 1).intValue()) {
                            indentStack.remove(indentStack.size() - 1);
                            tokens.add(tok(PxToken.Type.DEDENT, "", line, 1));
                        }
                        if (lineIndent != indentStack.get(indentStack.size() - 1).intValue()) {
                            recordOrThrow("Inconsistent indentation (spaces barabar rakho)", line, 1);
                            indentStack.add(Integer.valueOf(lineIndent));
                        }
                    }
                }
                continue;
            }

            if (c == ' ' || c == '\t' || c == '\r') { advance(); continue; }
            if (c == '#') {
                if (isInlineHexColor()) {
                    tokens.add(readInlineHexColor());
                } else {
                    skipLineComment();
                }
                continue;
            }
            if (c == '/' && peekNext() == '/') { skipLineComment(); continue; }
            if (c == '/' && peekNext() == '*') { skipBlockComment(); continue; }
            if (c == '{') {
                int bLine = line, bCol = column;
                advance();
                int look = pos;
                while (look < length && (source.charAt(look) == ' ' || source.charAt(look) == '\t')) look++;
                if (groupingDepth == 0 && look < length) {
                    char nc = source.charAt(look);
                    boolean inlineBody = (nc != '\n' && nc != '\r' && nc != '}' && nc != '#'
                            && !(nc == '/' && look + 1 < length && source.charAt(look + 1) == '/'));
                    if (inlineBody && !tokens.isEmpty() && tokens.get(tokens.size() - 1).type != PxToken.Type.COLON) {
                        tokens.add(tok(PxToken.Type.COLON, ":", bLine, bCol));
                    }
                }
                continue;
            }
            if (c == '}') {
                advance();
                continue;
            }
            if (c == ';') {
                int scLine = line, scCol = column;
                advance();
                if (groupingDepth == 0 && !tokens.isEmpty()) {
                    PxToken.Type last = tokens.get(tokens.size() - 1).type;
                    if (last != PxToken.Type.NEWLINE && last != PxToken.Type.INDENT && last != PxToken.Type.DEDENT) {
                        tokens.add(tok(PxToken.Type.NEWLINE, "\\n", scLine, scCol));
                    }
                }
                continue;
            }

            if (c == '\n') {
                int nlLine = line;
                int nlCol = column;
                advance();
                if (groupingDepth == 0 && !tokens.isEmpty()) {
                    PxToken.Type last = tokens.get(tokens.size() - 1).type;
                    if (last != PxToken.Type.NEWLINE && last != PxToken.Type.INDENT && last != PxToken.Type.DEDENT) {
                        tokens.add(tok(PxToken.Type.NEWLINE, "\\n", nlLine, nlCol));
                    }
                }
                atLineStart = true;
                lineIndent = 0;
                continue;
            }

            if ((c == 'f' || c == 'F') && (peekNext() == '"' || peekNext() == '\'')) {
                int sLine = line, sCol = column;
                advance();
                tokens.add(readString(peek(), true, sLine, sCol));
                continue;
            }

            if (c == '"' || c == '\'') {
                tokens.add(readString(c, false, line, column));
                continue;
            }

            if (isDigit(c)) {
                tokens.add(readNumber());
                continue;
            }

            if (isIdentStart(c)) {
                tokens.add(readIdentifierOrKeyword());
                continue;
            }

            PxToken sym = readSymbol();
            if (sym != null) tokens.add(sym);
        }

        if (!tokens.isEmpty()) {
            PxToken.Type last = tokens.get(tokens.size() - 1).type;
            if (last != PxToken.Type.NEWLINE && last != PxToken.Type.INDENT && last != PxToken.Type.DEDENT) {
                tokens.add(tok(PxToken.Type.NEWLINE, "\\n", line, column));
            }
        }
        while (indentStack.size() > 1) {
            indentStack.remove(indentStack.size() - 1);
            tokens.add(tok(PxToken.Type.DEDENT, "", line, column));
        }
        for (int i = openGroups.size() - 1; i >= 0; i--) {
            int[] g = openGroups.get(i);
            recordOrThrow("Bracket '" + (char) g[0] + "' band nahi kiya gaya", g[1], g[2]);
        }
        tokens.add(tok(PxToken.Type.EOF, "", line, column));
        return tokens;
    }

    private boolean isInlineHexColor() {
        int p = pos + 1;
        int hexCount = 0;
        while (p < length) {
            char ch = source.charAt(p);
            boolean hex = (ch >= '0' && ch <= '9') || (ch >= 'a' && ch <= 'f') || (ch >= 'A' && ch <= 'F');
            if (!hex) break;
            hexCount++;
            p++;
        }
        if (hexCount != 3 && hexCount != 6 && hexCount != 8) return false;
        return p >= length || !isIdentPart(source.charAt(p));
    }

    private PxToken readInlineHexColor() {
        int sLine = line, sCol = column, sPos = pos;
        advance();
        while (!isAtEnd()) {
            char ch = peek();
            boolean hex = (ch >= '0' && ch <= '9') || (ch >= 'a' && ch <= 'f') || (ch >= 'A' && ch <= 'F');
            if (!hex) break;
            advance();
        }
        return tok(PxToken.Type.STRING, source.substring(sPos, pos), sLine, sCol);
    }

    private PxToken readString(char quote, boolean isFStr, int sLine, int sCol) {
        advance();
        boolean isTriple = (peek() == quote && peekNext() == quote);
        if (isTriple) {
            advance();
            advance();
        }
        StringBuilder sb = new StringBuilder();
        while (!isAtEnd()) {
            if (isTriple) {
                if (peek() == quote && peekNext() == quote && (pos + 2 < length && source.charAt(pos + 2) == quote)) {
                    advance();
                    advance();
                    advance();
                    return tok(isFStr ? PxToken.Type.FSTRING : PxToken.Type.STRING, sb.toString(), sLine, sCol);
                }
            } else if (peek() == quote) {
                advance();
                return tok(isFStr ? PxToken.Type.FSTRING : PxToken.Type.STRING, sb.toString(), sLine, sCol);
            }
            if (!isTriple && peek() == '\n') {
                recordOrThrow("String band nahi ki gayi (closing quote lagao)", sLine, sCol);
                return tok(isFStr ? PxToken.Type.FSTRING : PxToken.Type.STRING, sb.toString(), sLine, sCol);
            }
            char c = advance();
            if (c == '\r') continue;
            if (c == '\\') {
                if (isAtEnd()) {
                    recordOrThrow("Adhura escape sequence", line, column);
                    break;
                }
                char e = advance();
                if (e == 'n') sb.append('\n');
                else if (e == 't') sb.append('\t');
                else if (e == 'r') sb.append('\r');
                else if (e == '"') sb.append('"');
                else if (e == '\'') sb.append('\'');
                else if (e == '\\') sb.append('\\');
                else sb.append(e);
            } else {
                sb.append(c);
            }
        }
        recordOrThrow(isTriple ? "Triple-quote string band nahi ki gayi" : "String band nahi ki gayi", sLine, sCol);
        return tok(isFStr ? PxToken.Type.FSTRING : PxToken.Type.STRING, sb.toString(), sLine, sCol);
    }

    private PxToken readNumber() {
        int sLine = line, sCol = column;
        if (peek() == '0' && (peekNext() == 'x' || peekNext() == 'X')) {
            advance(); advance();
            long val = 0L; int digits = 0;
            while (!isAtEnd()) {
                char c = peek();
                if (c == '_') { advance(); continue; }
                int d = (c >= '0' && c <= '9') ? (c - '0') : (c >= 'a' && c <= 'f') ? (10 + c - 'a') : (c >= 'A' && c <= 'F') ? (10 + c - 'A') : -1;
                if (d < 0) break;
                val = (val << 4) | (long) d; digits++; advance();
            }
            if (digits == 0) {
                recordOrThrow("Invalid hex number", sLine, sCol);
                return tok(PxToken.Type.NUMBER_INT, "0", sLine, sCol);
            }
            return tok(PxToken.Type.NUMBER_INT, String.valueOf(val), sLine, sCol);
        }
        if (peek() == '0' && (peekNext() == 'b' || peekNext() == 'B')) {
            advance(); advance();
            long val = 0L; int digits = 0;
            while (!isAtEnd()) {
                char c = peek();
                if (c == '_') { advance(); continue; }
                if (c != '0' && c != '1') break;
                val = (val << 1) | (long) (c - '0'); digits++; advance();
            }
            if (digits == 0) {
                recordOrThrow("Invalid binary number", sLine, sCol);
                return tok(PxToken.Type.NUMBER_INT, "0", sLine, sCol);
            }
            return tok(PxToken.Type.NUMBER_INT, String.valueOf(val), sLine, sCol);
        }
        StringBuilder sb = new StringBuilder();
        boolean dec = false;
        while (!isAtEnd() && (isDigit(peek()) || peek() == '_')) {
            char c = advance();
            if (c != '_') sb.append(c);
        }
        if (!isAtEnd() && peek() == '.' && isDigit(peekNext())) {
            dec = true;
            sb.append(advance());
            while (!isAtEnd() && (isDigit(peek()) || peek() == '_')) {
                char c = advance();
                if (c != '_') sb.append(c);
            }
        }
        return tok(dec ? PxToken.Type.NUMBER_DEC : PxToken.Type.NUMBER_INT, sb.toString(), sLine, sCol);
    }

    private PxToken readIdentifierOrKeyword() {
        int sLine = line, sCol = column, sPos = pos;
        while (!isAtEnd() && isIdentPart(peek())) advance();
        String word = source.substring(sPos, pos);
        PxToken.Type kw = KEYWORDS.get(word);
        return tok(kw != null ? kw : PxToken.Type.IDENTIFIER, word, sLine, sCol);
    }

    private PxToken readSymbol() {
        int sLine = line, sCol = column;
        char c = advance();
        switch (c) {
        case ':': return tok(PxToken.Type.COLON, ":", sLine, sCol);
        case ',': return tok(PxToken.Type.COMMA, ",", sLine, sCol);
        case '(':
            groupingDepth++;
            openGroups.add(new int[] { '(', sLine, sCol });
            return tok(PxToken.Type.LPAREN, "(", sLine, sCol);
        case ')':
            if (groupingDepth > 0) groupingDepth--;
            if (openGroups.isEmpty()) {
                recordOrThrow("Extra ')' mila bina '(' ke", sLine, sCol);
            } else {
                int[] top = openGroups.remove(openGroups.size() - 1);
                if (top[0] != '(') {
                    recordOrThrow("Bracket mismatch: line " + top[1] + " ka '" + (char) top[0] + "' ke liye ')' galat hai", sLine, sCol);
                }
            }
            return tok(PxToken.Type.RPAREN, ")", sLine, sCol);
        case '[':
            groupingDepth++;
            openGroups.add(new int[] { '[', sLine, sCol });
            return tok(PxToken.Type.LBRACKET, "[", sLine, sCol);
        case ']':
            if (groupingDepth > 0) groupingDepth--;
            if (openGroups.isEmpty()) {
                recordOrThrow("Extra ']' mila bina '[' ke", sLine, sCol);
            } else {
                int[] top = openGroups.remove(openGroups.size() - 1);
                if (top[0] != '[') {
                    recordOrThrow("Bracket mismatch: line " + top[1] + " ka '" + (char) top[0] + "' ke liye ']' galat hai", sLine, sCol);
                }
            }
            return tok(PxToken.Type.RBRACKET, "]", sLine, sCol);
        case '.': return match('.') ? tok(PxToken.Type.RANGE, "..", sLine, sCol) : tok(PxToken.Type.DOT, ".", sLine, sCol);
        case '=':
            if (match('=')) return tok(PxToken.Type.EQ, "==", sLine, sCol);
            if (match('>')) return tok(PxToken.Type.FAT_ARROW, "=>", sLine, sCol);
            return tok(PxToken.Type.ASSIGN, "=", sLine, sCol);
        case '?':
            if (match('.')) return tok(PxToken.Type.SAFE_DOT, "?.", sLine, sCol);
            if (match('?')) return tok(PxToken.Type.NULL_COALESCE, "??", sLine, sCol);
            return tok(PxToken.Type.QUESTION, "?", sLine, sCol);
        case '!': return match('=') ? tok(PxToken.Type.NEQ, "!=", sLine, sCol) : tok(PxToken.Type.NOT, "!", sLine, sCol);
        case '@': return tok(PxToken.Type.AT, "@", sLine, sCol);
            case '+':
                if (match('+')) return tok(PxToken.Type.INC, "++", sLine, sCol);
                return match('=') ? tok(PxToken.Type.PLUS_ASSIGN, "+=", sLine, sCol) : tok(PxToken.Type.PLUS, "+", sLine, sCol);
        case '*':
                if (match('*')) return tok(PxToken.Type.POW, "**", sLine, sCol);
                return match('=') ? tok(PxToken.Type.STAR_ASSIGN, "*=", sLine, sCol) : tok(PxToken.Type.STAR, "*", sLine, sCol);
        case '/': return match('=') ? tok(PxToken.Type.SLASH_ASSIGN, "/=", sLine, sCol) : tok(PxToken.Type.SLASH, "/", sLine, sCol);
        case '%': return match('=') ? tok(PxToken.Type.PERCENT_ASSIGN, "%=", sLine, sCol) : tok(PxToken.Type.PERCENT, "%", sLine, sCol);
        case '-':
                if (match('-')) return tok(PxToken.Type.DEC, "--", sLine, sCol);
                if (match('>')) return tok(PxToken.Type.ARROW, "->", sLine, sCol);
            if (match('=')) return tok(PxToken.Type.MINUS_ASSIGN, "-=", sLine, sCol);
            return tok(PxToken.Type.MINUS, "-", sLine, sCol);
        case '<':
            if (match('=')) return tok(PxToken.Type.LTE, "<=", sLine, sCol);
            if (match('<')) return tok(PxToken.Type.SHL, "<<", sLine, sCol);
            return tok(PxToken.Type.LT, "<", sLine, sCol);
        case '>':
            if (match('=')) return tok(PxToken.Type.GTE, ">=", sLine, sCol);
            if (match('>')) return tok(PxToken.Type.SHR, ">>", sLine, sCol);
            return tok(PxToken.Type.GT, ">", sLine, sCol);
        case '&': return match('&') ? tok(PxToken.Type.AND, "&&", sLine, sCol) : tok(PxToken.Type.BIT_AND, "&", sLine, sCol);
        case '|': return match('|') ? tok(PxToken.Type.OR, "||", sLine, sCol) : tok(PxToken.Type.BIT_OR, "|", sLine, sCol);
        case '^': return tok(PxToken.Type.BIT_XOR, "^", sLine, sCol);
        case '~': return tok(PxToken.Type.BIT_NOT, "~", sLine, sCol);
        case ';':
        case '{':
        case '}': return null;
        default:
            recordOrThrow("Anjaan symbol: '" + c + "'", sLine, sCol);
            return null;
        }
    }

    private void skipLineComment() {
        while (!isAtEnd() && peek() != '\n') advance();
    }

    private boolean skipBlockComment() {
        int sLine = line, sCol = column;
        boolean crossedNl = false;
        advance(); advance();
        while (!isAtEnd()) {
            if (peek() == '*' && peekNext() == '/') {
                advance(); advance();
                return crossedNl;
            }
            if (advance() == '\n') crossedNl = true;
        }
        recordOrThrow("Block comment '/*' band nahi kiya gaya ('*/' lagao)", sLine, sCol);
        return crossedNl;
    }

    private PxToken tok(PxToken.Type t, String v, int l, int c) {
        return new PxToken(t, v, fileName, l, c);
    }

    private boolean isAtEnd() { return pos >= length; }
    private char peek() { return isAtEnd() ? '\0' : source.charAt(pos); }
    private char peekNext() { return (pos + 1 >= length) ? '\0' : source.charAt(pos + 1); }
    private char advance() {
        char c = source.charAt(pos++);
        if (c == '\n') { line++; column = 1; } else { column++; }
        return c;
    }
    private boolean match(char expected) {
        if (isAtEnd() || source.charAt(pos) != expected) return false;
        advance();
        return true;
    }
    private boolean isDigit(char c) { return c >= '0' && c <= '9'; }
    private boolean isIdentStart(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || c == '_' || (c > 127 && Character.isLetter(c));
    }
    private boolean isIdentPart(char c) {
        return isIdentStart(c) || isDigit(c) || (c > 127 && Character.isLetterOrDigit(c));
    }
}
