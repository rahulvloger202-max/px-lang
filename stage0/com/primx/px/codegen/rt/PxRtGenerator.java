package com.primx.px.codegen.rt;

public final class PxRtGenerator {
    private PxRtGenerator() {}

    public static String generate(String pkg) {
        StringBuilder s = new StringBuilder(28000);
        PxRtCore.append(s, pkg);
        PxRtUi.append(s);
        PxRtModulesPart1.append(s);
        PxRtModulesPart2.append(s);
        PxRtDialogs.append(s);
        PxRtBridge.append(s);
        PxRtLangPart1.append(s);
        PxRtLangPart2.append(s);
        s.append("}\n");
        return s.toString();
    }
}
