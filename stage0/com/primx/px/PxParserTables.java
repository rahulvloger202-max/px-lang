package com.primx.px;

import java.util.Locale;

public final class PxParserTables {

    private PxParserTables() {
    }

    public static String normalizeTarget(String raw) {
        if (raw == null) return null;
        if ("app".equals(raw) || "android".equals(raw) || "aap".equals(raw) || "game".equals(raw) || "khel".equals(raw)) return "app";
        if ("web".equals(raw) || "website".equals(raw) || "site".equals(raw) || "jaal".equals(raw)) return "web";
        if ("console".equals(raw) || "cli".equals(raw) || "script".equals(raw) || "terminal".equals(raw)
                || "ai".equals(raw) || "ml".equals(raw) || "dimag".equals(raw)
                || "db".equals(raw) || "database".equals(raw) || "khata".equals(raw)
                || "tool".equals(raw) || "lib".equals(raw) || "library".equals(raw)) return "console";
        if ("server".equals(raw) || "api".equals(raw) || "seva".equals(raw)) return "server";
        if ("native".equals(raw) || "cpp".equals(raw) || "asli".equals(raw)) return "native";
        if ("desktop".equals(raw) || "pc".equals(raw) || "windows".equals(raw) || "linux".equals(raw) || "mac".equals(raw) || "macos".equals(raw)) return "desktop";
        if ("wasm".equals(raw) || "webassembly".equals(raw)) return "wasm";
        if ("universal".equals(raw) || "all".equals(raw) || "sabhi".equals(raw)) return "universal";
        if ("flutter".equals(raw)) return "flutter";
        if ("xml".equals(raw)) return "xml";
        return null;
    }

    public static String normalizeWidgetName(String w) {
        String lw = w.toLowerCase(Locale.US);
        if (lw.equals("text") || lw.equals("likha") || lw.equals("textview")) return "text";
        if (lw.equals("button") || lw.equals("btn") || lw.equals("batan")) return "button";
        if (lw.equals("input") || lw.equals("textfield") || lw.equals("edittext") || lw.equals("likhobox")) return "input";
        if (lw.equals("card") || lw.equals("patra")) return "card";
        if (lw.equals("box") || lw.equals("container") || lw.equals("dabba")) return "box";
        if (lw.equals("row") || lw.equals("katar") || lw.equals("hbox")) return "row";
        if (lw.equals("col") || lw.equals("column") || lw.equals("stambh") || lw.equals("vbox")) return "col";
        if (lw.equals("list") || lw.equals("listview") || lw.equals("soochi")) return "list";
        if (lw.equals("scroll") || lw.equals("scrollview") || lw.equals("khiska")) return "scroll";
        if (lw.equals("image") || lw.equals("img") || lw.equals("tasveer") || lw.equals("imageview")) return "image";
        if (lw.equals("chip") || lw.equals("billa")) return "chip";
        if (lw.equals("badge") || lw.equals("nishaan")) return "badge";
        if (lw.equals("canvas") || lw.equals("chitra")) return "canvas";
        if (lw.equals("topbar") || lw.equals("appbar") || lw.equals("uparbar")) return "topbar";
        if (lw.equals("bottombar") || lw.equals("navbar") || lw.equals("neechebar")) return "bottombar";
        if (lw.equals("icon") || lw.equals("chinh")) return "icon";
        if (lw.equals("fab") || lw.equals("floatingactionbutton") || lw.equals("golbatan")) return "fab";
        if (lw.equals("toggle") || lw.equals("switch") || lw.equals("kholband")) return "toggle";
        if (lw.equals("slider") || lw.equals("seekbar") || lw.equals("patti")) return "slider";
        if (lw.equals("divider") || lw.equals("hr") || lw.equals("rekha")) return "divider";
        if (lw.equals("spacer") || lw.equals("jagah")) return "spacer";
        if (lw.equals("grid") || lw.equals("gridview") || lw.equals("jaali")) return "grid";
        if (lw.equals("video") || lw.equals("videoview")) return "video";
        if (lw.equals("web") || lw.equals("webview")) return "web";
        if (lw.equals("tabs") || lw.equals("tabbar") || lw.equals("tab")) return "tabs";
        if (lw.equals("avatar") || lw.equals("dp") || lw.equals("profilepic")) return "avatar";
        if (lw.equals("hero") || lw.equals("banner")) return "hero";
        if (lw.equals("progress") || lw.equals("pragati")) return "bar";
        return lw;
    }

    public static String normalizePropName(String k) {
        String lk = k.toLowerCase(Locale.US);
        if (lk.equals("rang") || lk.equals("textcolor")) return "color";
        if (lk.equals("piche") || lk.equals("background") || lk.equals("backgroundcolor")) return "bg";
        if (lk.equals("aakar") || lk.equals("textsize")) return "size";
        if (lk.equals("mota") || lk.equals("fontweight")) return "bold";
        if (lk.equals("unchai")) return "height";
        if (lk.equals("chaudai")) return "width";
        if (lk.equals("golai") || lk.equals("cornerradius")) return "radius";
        if (lk.equals("sanket") || lk.equals("placeholder")) return "hint";
        if (lk.equals("faasla") || lk.equals("spacing")) return "gap";
        if (lk.equals("maan")) return "value";
        if (lk.equals("khambe") || lk.equals("columns")) return "cols";
        if (lk.equals("bahu_line") || lk.equals("ismultiline")) return "multiline";
        if (lk.equals("andar")) return "padding";
        if (lk.equals("bahar")) return "margin";
        if (lk.equals("siddh") || lk.equals("sthaan") || lk.equals("alignment") || lk.equals("gravity")) return "align";
        if (lk.equals("kinara") || lk.equals("strokecolor")) return "border";
        if (lk.equals("dhundhla") || lk.equals("alpha")) return "opacity";
        if (lk.equals("dikhe") || lk.equals("isvisible")) return "visible";
        if (lk.equals("lipi") || lk.equals("fontfamily")) return "font";
        if (lk.equals("grad") || lk.equals("rang_jod") || lk.equals("gradient")) return "gradient";
        if (lk.equals("elevation") || lk.equals("chhaya") || lk.equals("shadow")) return "shadow";
        if (lk.equals("sub") || lk.equals("up_naam") || lk.equals("subtitle")) return "subtitle";
        if (lk.equals("selected") || lk.equals("chuna") || lk.equals("active")) return "active";
        return k;
    }

    public static String normalizeEventName(String e) {
        String le = e.toLowerCase(Locale.US).replace("_", "");
        if (le.equals("onclick") || le.equals("ontap") || le.equals("chhuo") || le.equals("dabao") || le.equals("click") || le.equals("tap")) return "tap";
        if (le.equals("onchange") || le.equals("badlo") || le.equals("change")) return "change";
        if (le.equals("ontouch") || le.equals("sparsh") || le.equals("touch")) return "touch";
        if (le.startsWith("on")) return le.substring(2);
        return le;
    }

    public static boolean isKnownUiWord(String raw) {
        String w = normalizeWidgetName(raw);
        return "topbar".equals(w) || "appbar".equals(w) || "bottombar".equals(w) || "navbar".equals(w)
                || "col".equals(w) || "row".equals(w) || "scroll".equals(w) || "card".equals(w)
                || "list".equals(w) || "stack".equals(w) || "overlay".equals(w) || "box".equals(w)
                || "text".equals(w) || "input".equals(w) || "button".equals(w) || "btn".equals(w)
                || "icon".equals(w) || "fab".equals(w) || "image".equals(w) || "img".equals(w)
                || "video".equals(w) || "canvas".equals(w) || "toggle".equals(w) || "slider".equals(w)
                || "bar".equals(w) || "web".equals(w) || "webview".equals(w) || "spacer".equals(w)
                || "divider".equals(w) || "xml".equals(w) || "flutter".equals(w) || "grid".equals(w)
                || "chip".equals(w) || "badge".equals(w) || "tabs".equals(w) || "avatar".equals(w)
                || "hero".equals(w);
    }

    public static PxToken.Type matchWordOp(String w) {
        if ("eq".equals(w) || "barabar".equals(w) || "equals".equals(w)) return PxToken.Type.EQ;
        if ("neq".equals(w) || "alag".equals(w) || "not_equals".equals(w)) return PxToken.Type.NEQ;
        if ("plus".equals(w) || "jod".equals(w)) return PxToken.Type.PLUS;
        if ("minus".equals(w) || "ghata".equals(w)) return PxToken.Type.MINUS;
        if ("times".equals(w) || "guna".equals(w)) return PxToken.Type.STAR;
        if ("by".equals(w) || "bhaag".equals(w)) return PxToken.Type.SLASH;
        if ("mod".equals(w) || "shesh".equals(w)) return PxToken.Type.PERCENT;
        if ("lt".equals(w) || "kam".equals(w) || "kam_hai".equals(w) || "less_than".equals(w)) return PxToken.Type.LT;
        if ("lte".equals(w) || "kam_barabar".equals(w)) return PxToken.Type.LTE;
        if ("gt".equals(w) || "zyada".equals(w) || "zyada_hai".equals(w) || "greater_than".equals(w)) return PxToken.Type.GT;
        if ("gte".equals(w) || "zyada_barabar".equals(w)) return PxToken.Type.GTE;
        if ("to".equals(w) || "tak".equals(w) || "upto".equals(w)) return PxToken.Type.RANGE;
        if ("else_val".equals(w) || "warna_ye".equals(w)) return PxToken.Type.NULL_COALESCE;
        return null;
    }

    public static int infixPrec(PxToken.Type t) {
        switch (t) {
        case NULL_COALESCE: return 2;
        case OR: return 3;
        case AND: return 4;
        case BIT_OR: return 5;
        case BIT_XOR: return 6;
        case BIT_AND: return 7;
        case EQ: case NEQ: case LT: case LTE: case GT: case GTE: case KW_IN: return 8;
        case RANGE: return 9;
        case SHL: case SHR: return 10;
        case PLUS: case MINUS: return 11;
        case STAR: case SLASH: case PERCENT: return 12;
            case POW: return 13;
        default: return 0;
        }
    }
}