package com.primx.px;
import java.util.Locale;
public final class PxLiveWidgets {
    private PxLiveWidgets() {}
    public static int parseColor(String hex, int def) {
        if (hex == null) return def;
        String s = hex.trim();
        if (s.isEmpty()) return def;
        String low = s.toLowerCase(Locale.US);
        if ("white".equals(low) || "safed".equals(low)) return 0xFFFFFFFF;
        if ("light".equals(low)) return 0xFFF8FAFC;
        if ("dark".equals(low)) return 0xFF0D1117;
        if ("black".equals(low) || "kala".equals(low) || "amoled".equals(low)) return 0xFF000000;
        if ("red".equals(low) || "laal".equals(low)) return 0xFFEF4444;
        if ("green".equals(low) || "hara".equals(low)) return 0xFF10B981;
        if ("blue".equals(low) || "neela".equals(low)) return 0xFF2962FF;
        if ("yellow".equals(low) || "peela".equals(low)) return 0xFFFACC15;
        if ("orange".equals(low)) return 0xFFF97316;
        if ("purple".equals(low)) return 0xFF8B5CF6;
        if ("pink".equals(low)) return 0xFFEC4899;
        if ("cyan".equals(low)) return 0xFF06B6D4;
        if ("gray".equals(low) || "grey".equals(low)) return 0xFF64748B;
        if ("transparent".equals(low)) return 0;
        if (s.startsWith("#")) s = s.substring(1);
        if (s.length() == 3) s = "" + s.charAt(0) + s.charAt(0) + s.charAt(1) + s.charAt(1) + s.charAt(2) + s.charAt(2);
        try {
            long v = Long.parseLong(s, 16);
            if (s.length() == 6) v |= 0xFF000000L;
            return (int) v;
        } catch (Throwable t) { return def; }
    }
    public static boolean isLightColor(int c) {
        return (0.299 * ((c >> 16) & 255) + 0.587 * ((c >> 8) & 255) + 0.114 * (c & 255)) / 255.0 > 0.55;
    }
    public static String toHexColor(int c) { return String.format(Locale.US, "#%06X", (0xFFFFFF & c)); }
    public static int resolveAppBgColor(PxAst.Program prog) {
        int fb = 0xFF0D1117;
        if (prog == null || prog.appConfig == null || prog.appConfig.props == null) return fb;
        for (String k : new String[]{"bg", "background", "bgcolor", "piche", "color", "theme"}) {
            PxAst.Expr e = prog.appConfig.props.get(k);
            if (e instanceof PxAst.LiteralExpr && ((PxAst.LiteralExpr) e).value != null) {
                int p = parseColor(String.valueOf(((PxAst.LiteralExpr) e).value), Integer.MIN_VALUE);
                if (p != Integer.MIN_VALUE) return p;
            }
        }
        return fb;
    }
    public static int resolveScreenBgColor(PxAst.Program prog, PxAst.ScreenDecl sc) {
        int base = resolveAppBgColor(prog);
        if (sc != null && sc.states != null) {
            for (PxAst.AssignStmt st : sc.states) {
                if (st.target instanceof PxAst.IdentExpr) {
                    String n = ((PxAst.IdentExpr) st.target).name.toLowerCase(Locale.US);
                    if (("bg".equals(n) || "background".equals(n) || "piche".equals(n))
                            && st.value instanceof PxAst.LiteralExpr && ((PxAst.LiteralExpr) st.value).value != null) {
                        int p = parseColor(String.valueOf(((PxAst.LiteralExpr) st.value).value), Integer.MIN_VALUE);
                        if (p != Integer.MIN_VALUE) return p;
                    }
                }
            }
        }
        return base;
    }
}
