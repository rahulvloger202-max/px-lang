package com.primx.px;

public final class PxToken {

    public enum Type {
        // Core Structural Keywords (English + Hinglish aliases)
        KW_APP,
        KW_ALLOW,
        KW_DENY,
        KW_USE,
        KW_SHARE,
        KW_AS,
        KW_SCREEN,
        KW_CLASS,
        KW_STRUCT,
        KW_FN,
        KW_NATIVE,
        KW_LET,
        KW_IF,
        KW_ELIF,
        KW_ELSE,
        KW_FOR,
        KW_IN,
        KW_WHILE,
        KW_MATCH,
        KW_CASE,
        KW_DEFAULT,
        KW_TRY,
        KW_CATCH,
        KW_FINALLY,
        KW_THROW,
        KW_RETURN,
        KW_BREAK,
        KW_CONTINUE,

        // Value & Logic Keywords
        KW_THIS,
        KW_SUPER,
        KW_TRUE,
        KW_FALSE,
        KW_NULL,
        AND,
        OR,
        NOT,

        // Literals & Contextual Identifiers (text, button, card, icon, etc.)
        IDENTIFIER,
        NUMBER_INT,
        NUMBER_DEC,
        STRING,
        FSTRING,

        // Core Structural Symbols (:, =, ., (), [])
        COLON,
        ASSIGN,
        DOT,
        RANGE,
        COMMA,
        LPAREN,
        RPAREN,
        LBRACKET,
        RBRACKET,
        ARROW,
        FAT_ARROW,
        SAFE_DOT,
        NULL_COALESCE,
        QUESTION,
        AT,
        POW,
        INC,
        DEC,

        // Compound Assignments
        PLUS_ASSIGN,
        MINUS_ASSIGN,
        STAR_ASSIGN,
        SLASH_ASSIGN,
        PERCENT_ASSIGN,

        // Arithmetic, Comparison & Bitwise Operators
        PLUS,
        MINUS,
        STAR,
        SLASH,
        PERCENT,
        EQ,
        NEQ,
        LT,
        LTE,
        GT,
        GTE,
        BIT_AND,
        BIT_OR,
        BIT_XOR,
        BIT_NOT,
        SHL,
        SHR,

        // Indentation & Line Boundaries
        NEWLINE,
        INDENT,
        DEDENT,
        EOF
    }

    public final Type type;
    public final String value;
    public final String fileName;
    public final int line;
    public final int column;

    public PxToken(Type type, String value, int line, int column) {
        this(type, value, "main.px", line, column);
    }

    public PxToken(Type type, String value, String fileName, int line, int column) {
        this.type = type;
        this.value = value;
        this.fileName = (fileName == null || fileName.isEmpty()) ? "main.px" : fileName;
        this.line = line;
        this.column = column;
    }

    public boolean isKeyword() {
        return type.name().startsWith("KW_")
                || ((type == Type.AND || type == Type.OR || type == Type.NOT)
                && value != null && !value.isEmpty() && Character.isLetter(value.charAt(0)));
    }

    @Override
    public String toString() {
        return type.name() + "('" + value + "') @ " + fileName + ":" + line + ":" + column;
    }
}
