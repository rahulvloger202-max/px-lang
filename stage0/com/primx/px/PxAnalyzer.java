package com.primx.px;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class PxAnalyzer {

    public static final class Diagnostic {
        public final boolean isError;
        public final String fileName;
        public final int line;
        public final int column;
        public final String message;
        public final String hint;
        public final String sourceLine;

        public Diagnostic(boolean isError, PxAst.Span span, String message) {
            this(isError, span, message, null);
        }

        public Diagnostic(boolean isError, PxAst.Span span, String message, String hint) {
            this(isError, span != null ? span.file : "main.px",
                    span != null ? span.line : 1, span != null ? span.col : 1, message, hint, null);
        }

        public Diagnostic(boolean isError, String fileName, int line, int column, String message) {
            this(isError, fileName, line, column, message, null, null);
        }

        public Diagnostic(boolean isError, String fileName, int line, int column, String message, String hint, String sourceLine) {
            this.isError = isError;
            this.fileName = (fileName == null || fileName.isEmpty()) ? "main.px" : fileName;
            this.line = Math.max(1, line);
            this.column = Math.max(1, column);
            this.message = message;
            this.hint = hint;
            this.sourceLine = sourceLine;
        }

        Diagnostic withSourceLine(String srcLine) {
            return new Diagnostic(isError, fileName, line, column, message, hint, srcLine);
        }

        @Override
        public String toString() {
            StringBuilder sb = new StringBuilder();
            sb.append(isError ? "[ERROR " : "[WARN ").append(fileName).append(':').append(line).append(':').append(column)
                    .append("] ").append(message);
            if (sourceLine != null) {
                String num = String.valueOf(line);
                sb.append("\n  ").append(num).append(" | ").append(sourceLine);
                sb.append("\n  ");
                for (int i = 0; i < num.length(); i++) sb.append(' ');
                sb.append(" | ");
                int pad = Math.min(Math.max(0, column - 1), sourceLine.length());
                for (int i = 0; i < pad; i++) sb.append(sourceLine.charAt(i) == '\t' ? '\t' : ' ');
                sb.append("^^^");
            }
            if (hint != null && !hint.isEmpty()) sb.append("\n  Hint: ").append(hint);
            return sb.toString();
        }
    }

    public static final class ModuleUnit {
        public final String key;
        public final String fileName;
        public final File dir;
        public final PxAst.Program program;
        public final Map<String, ModuleUnit> imports = new LinkedHashMap<String, ModuleUnit>();
        public final Map<String, PxAst.FunctionDecl> functions = new LinkedHashMap<String, PxAst.FunctionDecl>();
        public final Map<String, PxAst.ClassDecl> classes = new LinkedHashMap<String, PxAst.ClassDecl>();
        public final Set<String> sharedNames = new HashSet<String>();
        public final Set<String> privateNames = new HashSet<String>();
        public final Map<String, String> javaImports = new LinkedHashMap<String, String>();
        public final Set<String> webAliases = new HashSet<String>();
        public final Map<String, PxAst.ScreenDecl> screens = new LinkedHashMap<String, PxAst.ScreenDecl>();

        public ModuleUnit(String key, String fileName, File dir, PxAst.Program program) {
            this.key = key;
            this.fileName = fileName;
            this.dir = dir;
            this.program = program;
        }
    }

    public static final class Result {
        public final PxAst.Program program;
        public final ModuleUnit entryModule;
        public final List<ModuleUnit> topoOrder;
        public final Map<String, PxAst.ScreenDecl> allScreens;
        public final List<String> allPermissions;
        public final List<String> deniedPermissions;
        public final String targetMode;
        public final boolean strictMode;
        public final List<Diagnostic> diagnostics;
        public final int errorCount;
        public final int warningCount;

        public Result(PxAst.Program program,
                      ModuleUnit entryModule,
                      List<ModuleUnit> topoOrder,
                      Map<String, PxAst.ScreenDecl> allScreens,
                      List<String> allPermissions,
                      List<Diagnostic> diagnostics) {
            this(program, entryModule, topoOrder, allScreens, allPermissions,
                    new ArrayList<String>(), "app", false, diagnostics);
        }

        public Result(PxAst.Program program,
                      ModuleUnit entryModule,
                      List<ModuleUnit> topoOrder,
                      Map<String, PxAst.ScreenDecl> allScreens,
                      List<String> allPermissions,
                      List<String> deniedPermissions,
                      String targetMode,
                      boolean strictMode,
                      List<Diagnostic> diagnostics) {
            this.program = program;
            this.entryModule = entryModule;
            this.topoOrder = topoOrder;
            this.allScreens = allScreens;
            this.allPermissions = allPermissions;
            this.deniedPermissions = deniedPermissions != null ? deniedPermissions : new ArrayList<String>();
            this.targetMode = (targetMode == null || targetMode.trim().isEmpty()) ? "app" : targetMode.trim();
            this.strictMode = strictMode;
            this.diagnostics = diagnostics;
            int e = 0, w = 0;
            for (int i = 0; i < diagnostics.size(); i++) {
                if (diagnostics.get(i).isError) e++; else w++;
            }
            this.errorCount = e;
            this.warningCount = w;
        }

        public boolean hasErrors() { return errorCount > 0; }

        public String formatReport() {
            if (diagnostics.isEmpty()) return "PX Clean: 0 errors, 0 warnings";
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < diagnostics.size(); i++) {
                if (i > 0) sb.append('\n');
                sb.append(diagnostics.get(i).toString());
            }
            return sb.toString();
        }
    }

    private static final Set<String> BUILTIN_MODULES = new HashSet<String>(Arrays.asList(
            "net", "http", "jaal", "json", "file", "fs", "faile", "db", "khata", "hw", "yantra",
            "sys", "tantra", "canvas", "chitra", "media", "awaz", "dialog", "sandesh",
            "android", "java", "timer", "samay", "crypto", "gupt", "sh", "nav", "disha",
            "server", "seva", "regex", "dt", "sock", "socket", "taar", "data", "stats", "aankda",
            "xml", "web", "flutter", "ml", "vec", "ai", "dimag", "game", "khel", "ws", "websocket"
    ));

    private static final Set<String> BUILTIN_FNS = new HashSet<String>(Arrays.asList(
            "print", "show", "dikhao", "likho", "bolo", "input", "pucho", "go", "jao", "async", "saath",
            "parallel", "ek_saath", "await", "intezaar", "sleep", "ruko", "eval", "chalao",
            "toNum", "ank", "toDec", "dashamlav", "toText", "shabd", "toFlag",
            "len", "lambai", "ginti", "random", "andaza", "abs", "sqrt", "vargmool",
            "pow", "min", "max", "upper", "bada", "lower", "chhota", "trim", "saaf",
            "startsWith", "endsWith", "indexOf", "substr", "round", "floor", "ceil",
            "sin", "cos", "tan", "atan2", "log", "exp", "isInstance", "contains", "shaamil",
            "replace", "badlo", "split", "tukde", "bytes", "keys", "kunji", "values", "maan",
            "range", "seema", "clone", "nakal", "merge", "milana", "unique", "anokha",
            "flatten", "seedha", "type", "prakar", "ord", "chr"
    ));

    private static final Map<String, Set<String>> MODULE_METHODS = new HashMap<String, Set<String>>();
    static {
        regMod(new String[]{"net", "http", "jaal"}, "get", "lao", "post", "bhejo", "fetch", "req", "download", "cancel", "status", "error", "online", "encode", "dns");
        regMod(new String[]{"json"}, "parse", "padho", "stringify", "encode", "likho");
        regMod(new String[]{"file", "fs", "faile"}, "dir", "jagah", "exists", "hai", "isDir", "folderHai", "size", "aakar", "mkdir", "folderBanao", "delete", "mitao", "read", "padho", "readBytes", "bytesPadho", "write", "likho", "writeBytes", "bytesLikho", "append", "jodo", "list", "soochi", "copy", "nakal", "move", "rename", "bhejo", "zip", "unzip", "walk", "cwd", "asset");
        regMod(new String[]{"db", "khata"}, "set", "get", "has", "del", "keys", "sql", "query", "open", "kholo", "save", "bachao", "rakho", "lo", "hai", "mitao", "kunji", "insert", "daalo", "find", "dhundo", "findOne", "ekDhundo", "update", "badlo", "chhano", "index", "soochiBanao", "drop", "tableMitao", "stats", "jaankari", "count", "gino", "deleteWhere", "hatao", "tables", "soochi", "vecPut", "yaadRakho", "vecSearch", "yaadDhundo", "vecCount", "vecClear");
        regMod(new String[]{"hw", "yantra"}, "vibrate", "kampan", "torch", "beep", "copy", "nakal", "paste", "chipkao", "battery", "charging", "ramFreeMb", "cpuCores", "cpuTempC", "deviceName", "hasPerm", "askPerm", "openSettings", "missingPerms", "pickFile", "pickImage", "takePhoto", "speak", "bolo", "notify", "share", "baanto", "openUrl", "kholo", "keepAwake", "accelX", "accelY", "accelZ", "gyroX", "gyroY", "gyroZ", "light", "proximity", "lat", "lon", "videos", "audios", "music", "images", "photos");
        regMod(new String[]{"sys", "sh", "crypto", "tantra", "gupt"}, "run", "shell", "exitCode", "env", "args", "exit", "cwd", "time", "timeMs", "samay", "uuid", "sha256", "md5", "b64Encode", "b64Decode", "sha512", "hmacSha256", "hex", "hexEncode", "unhex", "hexDecode", "xor", "aesEncrypt", "lock", "aesDecrypt", "unlock", "os", "arch");
        regMod(new String[]{"media", "awaz"}, "play", "pause", "resume", "stop", "seek", "loop", "playing", "pos", "duration");
        regMod(new String[]{"dialog", "sandesh"}, "alert", "confirm", "prompt", "menu", "sheet", "loading", "close");
        regMod(new String[]{"timer", "samay"}, "start", "after", "baad", "stop", "stopAll", "running");
        regMod(new String[]{"canvas", "chitra"}, "clear", "rect", "circle", "line", "text", "width", "height", "touchX", "touchY", "touching", "onTouch");
        regMod(new String[]{"server", "seva"}, "start", "chalu", "stop", "band", "running", "chaluHai", "port", "ip", "route", "rasta", "get", "post", "put", "del", "delete", "serveStatic", "files", "clearRoutes");
        regMod(new String[]{"regex"}, "match", "exact", "find", "findAll", "groups", "replace", "split");
        regMod(new String[]{"dt"}, "now", "format", "parse", "iso", "addDays", "year", "month", "day", "weekday", "hour", "minute", "second");
        regMod(new String[]{"nav", "disha"}, "go", "jao", "back", "arg", "current", "canBack");
        regMod(new String[]{"sock", "socket", "taar"}, "resolve", "ip", "ping", "janch", "scan", "khoj", "tcp", "bhejo", "tls", "ssl", "surakshit", "udp");
        regMod(new String[]{"data", "stats", "aankda"}, "csv", "parseCsv", "toCsv", "table", "talika", "groupBy", "samooh", "count", "ginti", "sum", "jod", "mean", "avg", "ausat", "min", "kam", "max", "zyada", "median", "madhya", "std");
        regMod(new String[]{"xml"}, "parse", "padho", "find", "khojo");
        regMod(new String[]{"ml", "vec", "ai", "dimag"}, "dot", "norm", "normalize", "cosine", "add", "sub", "mul", "scale", "relu", "sigmoid", "tanh", "softmax", "argmax", "matmul", "zeros", "ones", "rand", "mse", "tensor", "fromList", "toList", "shape", "item", "sum", "mean", "embed", "mlp", "train", "predict", "save", "load", "llm", "llmTrain", "llmGen", "llmSave", "llmLoad", "llmInfo", "tokenize", "detokenize", "attention", "shunya", "ek", "andaza", "patra", "soochiSe", "soochi", "aakar", "maan", "kul", "ausat", "guna", "jod", "ghata", "bhaagGuna", "nap", "samaanta", "ankit", "jaal", "sikhao", "batao", "bachao", "kholo", "bhashaJaal", "bhashaSikhao", "likho", "bhashaBachao", "bhashaKholo", "bhashaJaankari", "tukde", "jodShabd", "dhyan");
        regMod(new String[]{"game", "khel"}, "hitRect", "takkar", "hitCircle", "golTakkar", "pointInRect", "dist", "doori", "lerp", "clamp", "angle", "moveX", "moveY");
        regMod(new String[]{"ws", "websocket"}, "connect", "jodo", "send", "bhejo", "close", "band", "connected", "juda");
        regMod(new String[]{"android", "java"}, "context", "ctx", "activity", "act", "view", "animate", "new", "create", "static", "field", "call", "get", "set", "onClick", "addView", "ui", "loadDex", "loadClass", "proxy", "impl");
    }

    private static void regMod(String[] names, String... methods) {
        Set<String> s = new HashSet<String>(Arrays.asList(methods));
        for (String n : names) MODULE_METHODS.put(n, s);
    }

    private static final Map<String, String> STDLIB_SOURCES = new LinkedHashMap<String, String>();

    static {
        STDLIB_SOURCES.put("math",
                "share PI = 3.141592653589793\n"
                + "share fn clamp(v, lo, hi):\n"
                + "  if v < lo: return lo\n"
                + "  if v > hi: return hi\n"
                + "  return v\n"
                + "share fn lerp(a, b, t):\n"
                + "  return a + (b - a) * t\n"
                + "share fn dist(x1, y1, x2, y2):\n"
                + "  dx = x2 - x1\n"
                + "  dy = y2 - y1\n"
                + "  return sqrt(dx * dx + dy * dy)\n"
                + "share fn degToRad(deg):\n"
                + "  return deg * 0.017453292519943295\n"
                + "share fn radToDeg(rad):\n"
                + "  return rad * 57.29577951308232\n");

        STDLIB_SOURCES.put("store",
                "share fn save(key, val):\n"
                + "  return db.set(key, json.stringify(val))\n"
                + "share fn load(key, fallback = null):\n"
                + "  raw = db.get(key, \"\")\n"
                + "  if raw == \"\": return fallback\n"
                + "  res = json.parse(raw)\n"
                + "  if res == null: return fallback\n"
                + "  return res\n"
                + "share fn saveList(key, items):\n"
                + "  return db.set(key, json.stringify(items))\n"
                + "share fn loadList(key):\n"
                + "  res = load(key, [])\n"
                + "  if type(res) == \"list\": return res\n"
                + "  return []\n"
                + "share fn remove(key):\n"
                + "  return db.del(key)\n");

        STDLIB_SOURCES.put("ui",
                "share fn formatTime(ms):\n"
                + "  total = toNum(ms) / 1000\n"
                + "  if total < 0: total = 0\n"
                + "  mins = total / 60\n"
                + "  secs = total % 60\n"
                + "  sStr = toText(secs)\n"
                + "  if secs < 10: sStr = \"0\" + sStr\n"
                + "  return toText(mins) + \":\" + sStr\n"
                + "share fn formatSize(b):\n"
                + "  n = toDec(b)\n"
                + "  if n < 1024: return toText(toNum(n)) + \" B\"\n"
                + "  if n < 1048576: return toText(round(n / 102.4) / 10.0) + \" KB\"\n"
                + "  return toText(round(n / 104857.6) / 10.0) + \" MB\"\n"
                + "share fn percent(part, total):\n"
                + "  if total == 0: return 0\n"
                + "  return round((toDec(part) * 100.0) / toDec(total))\n"
                + "share fn clampText(txt, maxLen = 40):\n"
                + "  s = toText(txt)\n"
                + "  if len(s) <= maxLen: return s\n"
                + "  if maxLen <= 3: return substr(s, 0, maxLen)\n"
                + "  return substr(s, 0, maxLen - 3) + \"...\"\n"
                + "share fn confirmDelete(itemName):\n"
                + "  return dialog.confirm(\"Delete\", \"Delete '\" + toText(itemName) + \"'?\", \"Delete\", \"Cancel\")\n");

        STDLIB_SOURCES.put("ai",
                "share fn gemini(prompt, apiKey, model = \"gemini-2.5-flash\"):\n"
                + "  url = \"https://generativelanguage.googleapis.com/v1beta/models/\" + model + \":generateContent?key=\" + apiKey\n"
                + "  part = [\"text\": toText(prompt)]\n"
                + "  content = [\"parts\": [part]]\n"
                + "  payload = [\"contents\": [content]]\n"
                + "  res = net.fetch(\"POST\", url, payload)\n"
                + "  if not res.ok: return \"Error: \" + toText(res.error)\n"
                + "  data = json.parse(res.body)\n"
                + "  if data == null: return \"\"\n"
                + "  cands = data[\"candidates\"]\n"
                + "  if cands == null or len(cands) == 0: return \"\"\n"
                + "  parts = cands[0][\"content\"][\"parts\"]\n"
                + "  if parts == null or len(parts) == 0: return \"\"\n"
                + "  return toText(parts[0][\"text\"])\n"
                + "share fn ask(prompt, apiKey, model = \"gpt-4o-mini\", endpoint = \"https://api.openai.com/v1/chat/completions\"):\n"
                + "  if startsWith(model, \"gemini\"): return gemini(prompt, apiKey, model)\n"
                + "  hdrs = [\"Authorization\": \"Bearer \" + apiKey, \"Content-Type\": \"application/json\"]\n"
                + "  msg = [\"role\": \"user\", \"content\": toText(prompt)]\n"
                + "  payload = [\"model\": model, \"messages\": [msg]]\n"
                + "  res = net.fetch(\"POST\", endpoint, payload, hdrs)\n"
                + "  if not res.ok: return \"Error: \" + toText(res.error)\n"
                + "  data = json.parse(res.body)\n"
                + "  if data == null: return \"\"\n"
                + "  choices = data[\"choices\"]\n"
                + "  if choices == null or len(choices) == 0: return \"\"\n"
                + "  return toText(choices[0][\"message\"][\"content\"])\n");

        STDLIB_SOURCES.put("test",
                "share fn eq(actual, expected, msg = \"\")\n"
                + "  if actual != expected\n"
                + "    throw (msg != \"\" ? msg : (\"Expected \" + toText(expected) + \" but got \" + toText(actual)))\n"
                + "  return true\n"
                + "share fn neq(actual, banned, msg = \"\")\n"
                + "  if actual == banned\n"
                + "    throw (msg != \"\" ? msg : (\"Expected value != \" + toText(banned)))\n"
                + "  return true\n"
                + "share fn ok(cond, msg = \"Assertion failed\")\n"
                + "  if not cond: throw msg\n"
                + "  return true\n"
                + "share fn near(a, b, eps = 0.0001, msg = \"\")\n"
                + "  if abs(toDec(a) - toDec(b)) > toDec(eps)\n"
                + "    throw (msg != \"\" ? msg : (\"Expected \" + toText(a) + \" ~= \" + toText(b)))\n"
                + "  return true\n"
                + "share fn throws(f, msg = \"Expected error was not thrown\")\n"
                + "  let caught = false\n"
                + "  try\n"
                + "    f()\n"
                + "  catch e\n"
                + "    caught = true\n"
                + "  if not caught: throw msg\n"
                + "  return true\n");

        STDLIB_SOURCES.put("str",
                "share fn repeat(s, n)\n"
                + "  let out = \"\"\n"
                + "  let t = toText(s)\n"
                + "  let lim = toNum(n)\n"
                + "  let i = 0\n"
                + "  while i < lim\n"
                + "    out += t\n"
                + "    i += 1\n"
                + "  return out\n"
                + "share fn padLeft(s, width, ch = \" \")\n"
                + "  let t = toText(s)\n"
                + "  let need = toNum(width) - len(t)\n"
                + "  if need <= 0: return t\n"
                + "  return repeat(ch, need) + t\n"
                + "share fn padRight(s, width, ch = \" \")\n"
                + "  let t = toText(s)\n"
                + "  let need = toNum(width) - len(t)\n"
                + "  if need <= 0: return t\n"
                + "  return t + repeat(ch, need)\n"
                + "share fn reverse(s)\n"
                + "  let t = toText(s)\n"
                + "  let out = \"\"\n"
                + "  let i = len(t) - 1\n"
                + "  while i >= 0\n"
                + "    out += t[i]\n"
                + "    i -= 1\n"
                + "  return out\n"
                + "share fn lines(s)\n"
                + "  return split(replace(toText(s), \"\\r\\n\", \"\\n\"), \"\\n\")\n"
                + "share fn words(s)\n"
                + "  let raw = split(replace(replace(trim(toText(s)), \"\\t\", \" \"), \"\\n\", \" \"), \" \")\n"
                + "  let out = []\n"
                + "  for w in raw\n"
                + "    if len(w) > 0: out.add(w)\n"
                + "  return out\n"
                + "share fn count(s, sub)\n"
                + "  let t = toText(s)\n"
                + "  let p = toText(sub)\n"
                + "  if len(p) == 0: return 0\n"
                + "  let n = 0\n"
                + "  let rest = t\n"
                + "  while true\n"
                + "    let ix = indexOf(rest, p)\n"
                + "    if ix < 0: break\n"
                + "    n += 1\n"
                + "    rest = substr(rest, ix + len(p))\n"
                + "  return n\n"
                + "share fn lastIndexOf(s, sub)\n"
                + "  let t = toText(s)\n"
                + "  let p = toText(sub)\n"
                + "  let found = -1\n"
                + "  let pos = 0\n"
                + "  while pos <= len(t) - len(p)\n"
                + "    if substr(t, pos, pos + len(p)) == p: found = pos\n"
                + "    pos += 1\n"
                + "  return found\n"
                + "share fn isDigit(ch)\n"
                + "  let c = ord(ch)\n"
                + "  return c >= 48 and c <= 57\n"
                + "share fn isAlpha(ch)\n"
                + "  let c = ord(ch)\n"
                + "  return (c >= 65 and c <= 90) or (c >= 97 and c <= 122) or c == 95\n" + "\nshare fn split(s, sep)\n" + "  let out = []\n" + "  let cur = \"\"\n" + "  let i = 0\n" + "  let n = len(s)\n" + "  let m = len(sep)\n" + "  if m == 0\n" + "    out.add(s)\n" + "    return out\n" + "  while i < n\n" + "    if i + m <= n and substr(s, i, i + m) == sep\n" + "      out.add(cur)\n" + "      cur = \"\"\n" + "      i = i + m\n" + "    else\n" + "      cur = cur + substr(s, i, i + 1)\n" + "      i = i + 1\n" + "  out.add(cur)\n" + "  return out\n");

        STDLIB_SOURCES.put("cli",
                "share fn arg(idx, fallback = \"\")\n"
                + "  let a = sys.args()\n"
                + "  let i = toNum(idx)\n"
                + "  if i >= 0 and i < len(a): return a[i]\n"
                + "  return fallback\n"
                + "share fn hasFlag(flag)\n"
                + "  for x in sys.args()\n"
                + "    if x == flag: return true\n"
                + "  return false\n"
                + "share fn opt(name, fallback = \"\")\n"
                + "  let a = sys.args()\n"
                + "  let pref = name + \"=\"\n"
                + "  let i = 0\n"
                + "  while i < len(a)\n"
                + "    let cur = toText(a[i])\n"
                + "    if startsWith(cur, pref): return substr(cur, len(pref))\n"
                + "    if cur == name and i + 1 < len(a): return a[i + 1]\n"
                + "    i += 1\n"
                + "  return fallback\n"
                + "share fn color(code, txt)\n"
                + "  return chr(27) + \"[\" + toText(code) + \"m\" + toText(txt) + chr(27) + \"[0m\"\n"
                + "share fn green(txt): return color(32, txt)\n"
                + "share fn red(txt): return color(31, txt)\n"
                + "share fn yellow(txt): return color(33, txt)\n"
                + "share fn cyan(txt): return color(36, txt)\n"
                + "share fn bold(txt): return color(1, txt)\n"
                + "share fn bar(done, total, width = 24)\n"
                + "  let tot = toNum(total)\n"
                + "  let pct = tot <= 0 ? 0 : min(100, max(0, (toNum(done) * 100) / tot))\n"
                + "  let fill = (pct * toNum(width)) / 100\n"
                + "  let out = \"[\"\n"
                + "  let i = 0\n"
                + "  while i < toNum(width)\n"
                + "    out += (i < fill ? \"#\" : \"-\")\n"
                + "    i += 1\n"
                + "  return out + \"] \" + toText(pct) + \"%\"\n");

        STDLIB_SOURCES.put("http_api",
                "share fn bearer(token, extra = [:])\n"
                + "  let h = [\"Authorization\": \"Bearer \" + toText(token), \"Content-Type\": \"application/json\"]\n"
                + "  for k in keys(extra)\n"
                + "    h[k] = extra[k]\n"
                + "  return h\n"
                + "share fn query(params)\n"
                + "  let parts = []\n"
                + "  for k in keys(params)\n"
                + "    parts.add(net.encode(k) + \"=\" + net.encode(params[k]))\n"
                + "  return parts.join(\"&\")\n"
                + "share fn reqJson(method, url, body = null, hdrs = [:])\n"
                + "  let res = net.fetch(method, url, body, hdrs)\n"
                + "  return [\"ok\": res.ok, \"status\": res.status, \"data\": json.parse(res.body), \"raw\": res.body, \"error\": res.error]\n"
                + "share fn getJson(url, hdrs = [:]): return reqJson(\"GET\", url, null, hdrs)\n"
                + "share fn postJson(url, body, hdrs = [:]): return reqJson(\"POST\", url, body, hdrs)\n"
                + "share fn putJson(url, body, hdrs = [:]): return reqJson(\"PUT\", url, body, hdrs)\n"
                + "share fn delJson(url, hdrs = [:]): return reqJson(\"DELETE\", url, null, hdrs)\n");

        STDLIB_SOURCES.put("bin",
                "share fn u16le(v)\n"
                + "  let n = toNum(v)\n"
                + "  return [n & 255, (n >> 8) & 255]\n"
                + "share fn u32le(v)\n"
                + "  let n = toNum(v)\n"
                + "  return [n & 255, (n >> 8) & 255, (n >> 16) & 255, (n >> 24) & 255]\n"
                + "share fn u32be(v)\n"
                + "  let n = toNum(v)\n"
                + "  return [(n >> 24) & 255, (n >> 16) & 255, (n >> 8) & 255, n & 255]\n"
                + "share fn readU16le(arr, off = 0)\n"
                + "  let o = toNum(off)\n"
                + "  return (toNum(arr[o]) & 255) | ((toNum(arr[o + 1]) & 255) << 8)\n"
                + "share fn readU32le(arr, off = 0)\n"
                + "  let o = toNum(off)\n"
                + "  return (toNum(arr[o]) & 255) | ((toNum(arr[o + 1]) & 255) << 8) | ((toNum(arr[o + 2]) & 255) << 16) | ((toNum(arr[o + 3]) & 255) << 24)\n"
                + "share fn uleb128(v)\n"
                + "  let n = toNum(v) & 0xFFFFFFFF\n"
                + "  let out = []\n"
                + "  while true\n"
                + "    let b = n & 127\n"
                + "    n = n >> 7\n"
                + "    if n != 0\n"
                + "      out.add(b | 128)\n"
                + "    else\n"
                + "      out.add(b)\n"
                + "      break\n"
                + "  return out\n"
                + "share fn strBytes(s)\n"
                + "  let t = toText(s)\n"
                + "  let out = []\n"
                + "  let i = 0\n"
                + "  while i < len(t)\n"
                + "    let c = ord(t[i])\n"
                + "    if c < 128\n"
                + "      out.add(c)\n"
                + "    elif c < 2048\n"
                + "      out.add(192 | (c >> 6))\n"
                + "      out.add(128 | (c & 63))\n"
                + "    else\n"
                + "      out.add(224 | (c >> 12))\n"
                + "      out.add(128 | ((c >> 6) & 63))\n"
                + "      out.add(128 | (c & 63))\n"
                + "    i += 1\n"
                + "  return out\n"
                + "share fn hex(arr)\n"
                + "  let hx = \"0123456789abcdef\"\n"
                + "  let out = \"\"\n"
                + "  for b in arr\n"
                + "    let v = toNum(b) & 255\n"
                + "    out += hx[(v >> 4) & 15] + hx[v & 15]\n"
                + "  return out\n"
                + "share fn adler32(arr, start = 0)\n"
                + "  let s1 = 1\n"
                + "  let s2 = 0\n"
                + "  let i = toNum(start)\n"
                + "  while i < len(arr)\n"
                + "    s1 = (s1 + (toNum(arr[i]) & 255)) % 65521\n"
                + "    s2 = (s2 + s1) % 65521\n"
                + "    i += 1\n"
                + "  return ((s2 << 16) | s1) & 0xFFFFFFFF\n"
                + "share fn crc32(arr)\n"
                + "  let c = 0xFFFFFFFF\n"
                + "  for b in arr\n"
                + "    c = (c ^ (toNum(b) & 255)) & 0xFFFFFFFF\n"
                + "    let k = 0\n"
                + "    while k < 8\n"
                + "      if (c & 1) != 0\n"
                + "        c = ((c >> 1) ^ 0xEDB88320) & 0xFFFFFFFF\n"
                + "      else\n"
                + "        c = (c >> 1) & 0xFFFFFFFF\n"
                + "      k += 1\n"
                + "  return (c ^ 0xFFFFFFFF) & 0xFFFFFFFF\n");
    }

    private static final Set<String> KNOWN_WIDGETS = new HashSet<String>(Arrays.asList(
            "topbar", "appbar", "bottombar", "navbar", "col", "row", "scroll", "card", "list",
            "stack", "overlay", "box", "text", "input", "button", "btn", "icon", "fab",
            "image", "img", "video", "canvas", "toggle", "slider", "bar", "web", "webview",
            "spacer", "divider", "dialog", "xml", "flutter", "grid", "chip", "badge",
            "tabs", "avatar", "hero", "progress"
    ));

    private PxAnalyzer() {
    }

    public static Result analyze(String source, File baseDir) {
        return analyze(source, baseDir, "main.px");
    }

    public static Result analyzeFile(File pxFile) {
        if (pxFile == null || !pxFile.isFile()) {
            List<Diagnostic> diags = new ArrayList<Diagnostic>();
            diags.add(new Diagnostic(true, pxFile != null ? pxFile.getName() : "main.px", 1, 1, "PX file nahi mili"));
            return new Result(null, null, new ArrayList<ModuleUnit>(),
                    new LinkedHashMap<String, PxAst.ScreenDecl>(), new ArrayList<String>(), diags);
        }
        return analyze(readUtf8(pxFile), pxFile.getParentFile(), pxFile.getName());
    }

    public static Result analyzeProjectInRam(File projectDir, Map<String, String> ramFiles) {
        String entryName = "main.px";
        String entrySrc = null;
        if (ramFiles != null) {
            if (ramFiles.containsKey("main.px")) entrySrc = ramFiles.get("main.px");
            else if (!ramFiles.isEmpty()) {
                Map.Entry<String, String> first = ramFiles.entrySet().iterator().next();
                entryName = first.getKey();
                entrySrc = first.getValue();
            }
        }
        if (entrySrc == null && projectDir != null) {
            File mf = new File(projectDir, "main.px");
            if (mf.isFile()) entrySrc = readUtf8(mf);
        }
        return analyzeWithRam(entrySrc == null ? "" : entrySrc, projectDir, entryName, ramFiles);
    }

    public static Result analyze(String source, File baseDir, String entryFileName) {
        return analyzeWithRam(source, baseDir, entryFileName, null);
    }

    public static Result analyzeWithRam(String source, File baseDir, String entryFileName, Map<String, String> ramFiles) {
        String rootName = (entryFileName == null || entryFileName.trim().isEmpty()) ? "main.px" : entryFileName.trim();
        List<Diagnostic> diags = new ArrayList<Diagnostic>();
        Map<String, ModuleUnit> loaded = new LinkedHashMap<String, ModuleUnit>();
        Map<String, Integer> color = new HashMap<String, Integer>(); // 1 = visiting, 2 = visited
        List<ModuleUnit> topo = new ArrayList<ModuleUnit>();
        Map<String, String[]> fileLines = new HashMap<String, String[]>();

        ModuleUnit entry = loadModule("__entry__", rootName, source == null ? "" : source,
                baseDir, baseDir, loaded, color, topo, diags, fileLines, ramFiles);
        if (entry == null) {
            return new Result(null, null, topo, new LinkedHashMap<String, PxAst.ScreenDecl>(),
                    new ArrayList<String>(), attachSourceLines(diags, fileLines));
        }

        String targetMode = (entry.program.appConfig != null && entry.program.appConfig.target != null)
                ? entry.program.appConfig.target : "app";
        boolean strictMode = false;
        if (entry.program.appConfig != null && entry.program.appConfig.props.containsKey("strict")) {
            PxAst.Expr se = entry.program.appConfig.props.get("strict");
            if (se instanceof PxAst.LiteralExpr && Boolean.TRUE.equals(((PxAst.LiteralExpr) se).value)) {
                strictMode = true;
            }
        }

        Map<String, PxAst.ScreenDecl> allScreens = new LinkedHashMap<String, PxAst.ScreenDecl>();
        Set<String> allPerms = new LinkedHashSet<String>();
        Set<String> permsLower = new HashSet<String>();
        Set<String> deniedPerms = new LinkedHashSet<String>();
        Set<String> deniedLower = new HashSet<String>();

        loadPermissionsFolder(baseDir, ramFiles, allPerms, permsLower, deniedPerms, deniedLower, diags, fileLines);

        for (ModuleUnit m : topo) {
            for (String p : m.program.permissions) {
                expandPermEntry(p, allPerms, permsLower);
            }
            for (String dp : m.program.deniedPermissions) {
                expandPermEntry(dp, deniedPerms, deniedLower);
            }
            for (PxAst.ScreenDecl sc : m.program.screens) {
                if (allScreens.containsKey(sc.name)) {
                    diags.add(new Diagnostic(true, sc.span, "Duplicate screen '" + sc.name + "'"));
                } else {
                    allScreens.put(sc.name, sc);
                    m.screens.put(sc.name, sc);
                }
            }
        }
        if (!strictMode) {
            Set<String> inferred = new LinkedHashSet<String>();
            for (ModuleUnit m : topo) inferModulePerms(m, inferred);
            for (String p : inferred) {
                if (!deniedLower.contains(permBaseName(p))) expandPermEntry(p, allPerms, permsLower);
            }
        }
        permsLower.removeAll(deniedLower);
        List<String> finalPerms = new ArrayList<String>();
        for (String p : allPerms) {
            if (!deniedLower.contains(permBaseName(p))) finalPerms.add(p);
        }

        for (ModuleUnit m : topo) {
            checkModule(m, allScreens, permsLower, diags);
        }

        return new Result(entry.program, entry, topo, allScreens, finalPerms,
                new ArrayList<String>(deniedPerms), targetMode, strictMode, attachSourceLines(diags, fileLines));
    }

    private static ModuleUnit loadModule(String key,
                                         String fileName,
                                         String source,
                                         File curDir,
                                         File rootDir,
                                         Map<String, ModuleUnit> loaded,
                                         Map<String, Integer> color,
                                         List<ModuleUnit> topo,
                                         List<Diagnostic> diags,
                                         Map<String, String[]> fileLines,
                                         Map<String, String> ramFiles) {
        color.put(key, Integer.valueOf(1));
        String safeSrc = source == null ? "" : source;
        fileLines.put(fileName, safeSrc.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1));
        PxAst.Program prog;
        try {
            PxLexer lex = new PxLexer(fileName, safeSrc).setRecoverErrors(true);
            List<PxToken> tokens = lex.tokenize();
            for (PxLexer.PxLexException le : lex.getErrors()) {
                diags.add(new Diagnostic(true, le.fileName, le.line, le.column, stripPosPrefix(le.getMessage()), "Quote, symbol ya indentation check karo", null));
            }
            PxParser parser = new PxParser(tokens).setRecoverErrors(true);
            prog = parser.parseProgram();
            for (PxParser.PxParseException pe : parser.getErrors()) {
                diags.add(new Diagnostic(true, pe.fileName, pe.line, pe.column, stripPosPrefix(pe.getMessage()), "Is line ka syntax structure check karo", null));
            }
        } catch (Throwable t) {
            String msg = (t.getMessage() != null && !t.getMessage().isEmpty()) ? t.getMessage() : t.getClass().getSimpleName();
            diags.add(new Diagnostic(true, fileName, 1, 1, stripPosPrefix(msg)));
            color.put(key, Integer.valueOf(2));
            return null;
        }

        ModuleUnit mod = new ModuleUnit(key, fileName, curDir, prog);
        loaded.put(key, mod);

        for (PxAst.ClassDecl cls : prog.classes) {
            if (mod.classes.containsKey(cls.name)) {
                diags.add(new Diagnostic(true, cls.span, "Duplicate class/struct '" + cls.name + "'"));
            } else {
                mod.classes.put(cls.name, cls);
                if (cls.isShared) mod.sharedNames.add(cls.name);
                else mod.privateNames.add(cls.name);
            }
        }

        for (PxAst.FunctionDecl fn : prog.functions) {
            if (mod.functions.containsKey(fn.name)) {
                diags.add(new Diagnostic(true, fn.span, "Duplicate function '" + fn.name + "'"));
            } else {
                mod.functions.put(fn.name, fn);
                if (fn.isShared) mod.sharedNames.add(fn.name);
                else mod.privateNames.add(fn.name);
            }
        }
        for (PxAst.Stmt st : prog.topLevelStmts) {
            if (st instanceof PxAst.AssignStmt) {
                PxAst.AssignStmt a = (PxAst.AssignStmt) st;
                if (a.target instanceof PxAst.IdentExpr) {
                    String vn = ((PxAst.IdentExpr) a.target).name;
                    if (a.isShared) { mod.sharedNames.add(vn); mod.privateNames.remove(vn); }
                    else if (!mod.sharedNames.contains(vn)) mod.privateNames.add(vn);
                }
            }
        }

        for (PxAst.UseDecl u : prog.uses) {
            if ("java".equals(u.kind)) {
                mod.javaImports.put(u.alias, u.modulePath);
                continue;
            }
            if ("web".equals(u.kind)) {
                mod.webAliases.add(u.alias);
                continue;
            }
            if ("lib".equals(u.kind) || u.isNativeHeader || BUILTIN_MODULES.contains(u.modulePath)) continue;
            if (mod.imports.containsKey(u.alias)) {
                diags.add(new Diagnostic(true, u.span, "Duplicate module alias '" + u.alias + "'"));
                continue;
            }
            File targetFile = resolveModuleFile(u.modulePath, curDir, rootDir);
            if (targetFile == null) {
                String stdSrc = STDLIB_SOURCES.get(u.modulePath);
                if (stdSrc != null) {
                    String stdKey = "__std__:" + u.modulePath;
                    ModuleUnit dep = loaded.get(stdKey);
                    if (dep == null) {
                        dep = loadModule(stdKey, u.modulePath + ".px", stdSrc,
                                curDir, rootDir, loaded, color, topo, diags, fileLines, ramFiles);
                    }
                    if (dep != null) mod.imports.put(u.alias, dep);
                    continue;
                }
                String ramModSrc = lookupRamModule(u.modulePath, ramFiles);
                if (ramModSrc != null) {
                    String ramKey = "__ram__:" + u.modulePath;
                    ModuleUnit dep = loaded.get(ramKey);
                    if (dep == null) {
                        dep = loadModule(ramKey, u.modulePath.endsWith(".px") ? u.modulePath : (u.modulePath + ".px"),
                                ramModSrc, curDir, rootDir, loaded, color, topo, diags, fileLines, ramFiles);
                    }
                    if (dep != null) mod.imports.put(u.alias, dep);
                    continue;
                }
                diags.add(new Diagnostic(true, u.span, "Module '" + u.modulePath + "' nahi mila (" + u.modulePath + ".px check karo)"));
                continue;
            }
            String depKey;
            try { depKey = targetFile.getCanonicalPath(); } catch (Throwable t) { depKey = targetFile.getAbsolutePath(); }
            Integer state = color.get(depKey);
            if (state != null && state.intValue() == 1) {
                diags.add(new Diagnostic(true, u.span, "Circular module import detected: '" + fileName + "' -> '" + targetFile.getName() + "'"));
                continue;
            }
            ModuleUnit dep = loaded.get(depKey);
            if (dep == null) {
                String depSrc = lookupRamFile(targetFile, ramFiles);
                if (depSrc == null) depSrc = readUtf8(targetFile);
                dep = loadModule(depKey, targetFile.getName(), depSrc,
                        targetFile.getParentFile(), rootDir, loaded, color, topo, diags, fileLines, ramFiles);
            }
            if (dep != null) mod.imports.put(u.alias, dep);
        }

        color.put(key, Integer.valueOf(2));
        topo.add(mod);
        return mod;
    }

    private static void checkModule(ModuleUnit mod,
                                    Map<String, PxAst.ScreenDecl> allScreens,
                                    Set<String> perms,
                                    List<Diagnostic> diags) {
        checkStmts(mod.program.topLevelStmts, mod, allScreens, perms, false, false, false, diags);
        for (PxAst.ClassDecl cls : mod.program.classes) {
            if (cls.superClass != null) {
                if (cls.superClass.equals(cls.name)) {
                    diags.add(new Diagnostic(true, cls.span, "Class '" + cls.name + "' khud se inherit nahi kar sakti"));
                } else if (cls.superClass.indexOf('.') > 0) {
                    int dot = cls.superClass.indexOf('.');
                    String al = cls.superClass.substring(0, dot);
                    String cn = cls.superClass.substring(dot + 1);
                    ModuleUnit dep = mod.imports.get(al);
                    if (dep == null || !dep.classes.containsKey(cn)) {
                        diags.add(new Diagnostic(true, cls.span, "Parent class '" + cls.superClass + "' nahi mili"));
                    } else if (!dep.sharedNames.contains(cn)) {
                        diags.add(new Diagnostic(true, cls.span, "Parent class '" + cls.superClass + "' private hai ('share' lagao)"));
                    }
                } else if (!mod.classes.containsKey(cls.superClass)) {
                    diags.add(new Diagnostic(true, cls.span, "Parent class '" + cls.superClass + "' nahi mili"));
                }
            }
            for (PxAst.FieldDecl fd : cls.fields) {
                checkExpr(fd.defaultValue, mod, allScreens, perms, false, diags);
                checkTypeHint(fd.typeName, fd.defaultValue, fd.span, diags);
            }
            Set<String> seenMethods = new HashSet<String>();
            for (PxAst.FunctionDecl m : cls.methods) {
                if (!seenMethods.add(m.name)) {
                    diags.add(new Diagnostic(true, m.span, "Duplicate method '" + m.name + "' in '" + cls.name + "'"));
                }
                checkStmts(m.body, mod, allScreens, perms, false, true, true, diags);
            }
        }
        for (PxAst.FunctionDecl fn : mod.program.functions) {
            checkStmts(fn.body, mod, allScreens, perms, false, true, false, diags);
        }
        for (PxAst.ScreenDecl sc : mod.program.screens) {
            for (PxAst.AssignStmt st : sc.states) {
                checkExpr(st.value, mod, allScreens, perms, false, diags);
            }
            for (PxAst.FunctionDecl m : sc.methods) {
                checkStmts(m.body, mod, allScreens, perms, false, true, false, diags);
            }
            checkUiItems(sc.items, mod, allScreens, perms, diags);
        }
    }

    private static void checkUiItems(List<PxAst.UiItem> items,
                                     ModuleUnit mod,
                                     Map<String, PxAst.ScreenDecl> allScreens,
                                     Set<String> perms,
                                     List<Diagnostic> diags) {
        if (items == null) return;
        for (PxAst.UiItem item : items) {
            if (item instanceof PxAst.UiWidget) {
                PxAst.UiWidget w = (PxAst.UiWidget) item;
                if (!KNOWN_WIDGETS.contains(w.widgetType)) {
                    diags.add(new Diagnostic(false, w.span, "Unknown UI widget '" + w.widgetType + "'"));
                }
                for (PxAst.Expr arg : w.positionalArgs) checkExpr(arg, mod, allScreens, perms, false, diags);
                for (PxAst.Expr pv : w.props.values()) checkExpr(pv, mod, allScreens, perms, false, diags);
                for (List<PxAst.Stmt> body : w.events.values()) {
                    checkStmts(body, mod, allScreens, perms, false, true, false, diags);
                }
                checkUiItems(w.children, mod, allScreens, perms, diags);
            } else if (item instanceof PxAst.UiIf) {
                PxAst.UiIf uif = (PxAst.UiIf) item;
                for (PxAst.UiBranch b : uif.branches) {
                    checkExpr(b.condition, mod, allScreens, perms, false, diags);
                    checkUiItems(b.body, mod, allScreens, perms, diags);
                }
                checkUiItems(uif.elseBranch, mod, allScreens, perms, diags);
            } else if (item instanceof PxAst.UiFor) {
                PxAst.UiFor uf = (PxAst.UiFor) item;
                checkExpr(uf.iterable, mod, allScreens, perms, false, diags);
                checkUiItems(uf.body, mod, allScreens, perms, diags);
            }
        }
    }

    private static void checkStmts(List<PxAst.Stmt> stmts,
                                   ModuleUnit mod,
                                   Map<String, PxAst.ScreenDecl> allScreens,
                                   Set<String> perms,
                                   boolean inLoop,
                                   boolean inCallable,
                                   boolean inClass,
                                   List<Diagnostic> diags) {
        if (stmts == null) return;
        for (PxAst.Stmt s : stmts) {
            if (s instanceof PxAst.AssignStmt) {
                PxAst.AssignStmt a = (PxAst.AssignStmt) s;
                checkExpr(a.target, mod, allScreens, perms, inClass, diags);
                checkExpr(a.value, mod, allScreens, perms, inClass, diags);
                checkTypeHint(a.typeHint, a.value, a.span, diags);
            } else if (s instanceof PxAst.IfStmt) {
                PxAst.IfStmt ifs = (PxAst.IfStmt) s;
                for (PxAst.IfBranch b : ifs.branches) {
                    checkExpr(b.condition, mod, allScreens, perms, inClass, diags);
                    checkStmts(b.body, mod, allScreens, perms, inLoop, inCallable, inClass, diags);
                }
                checkStmts(ifs.elseBranch, mod, allScreens, perms, inLoop, inCallable, inClass, diags);
            } else if (s instanceof PxAst.ForStmt) {
                PxAst.ForStmt f = (PxAst.ForStmt) s;
                checkExpr(f.iterable, mod, allScreens, perms, inClass, diags);
                checkStmts(f.body, mod, allScreens, perms, true, inCallable, inClass, diags);
            } else if (s instanceof PxAst.WhileStmt) {
                PxAst.WhileStmt w = (PxAst.WhileStmt) s;
                checkExpr(w.condition, mod, allScreens, perms, inClass, diags);
                checkStmts(w.body, mod, allScreens, perms, true, inCallable, inClass, diags);
            } else if (s instanceof PxAst.MatchStmt) {
                PxAst.MatchStmt ms = (PxAst.MatchStmt) s;
                checkExpr(ms.target, mod, allScreens, perms, inClass, diags);
                for (PxAst.MatchCase mc : ms.cases) {
                    for (PxAst.Expr pat : mc.patterns) checkExpr(pat, mod, allScreens, perms, inClass, diags);
                    checkStmts(mc.body, mod, allScreens, perms, inLoop, inCallable, inClass, diags);
                }
                checkStmts(ms.defaultBody, mod, allScreens, perms, inLoop, inCallable, inClass, diags);
            } else if (s instanceof PxAst.TryStmt) {
                PxAst.TryStmt ts = (PxAst.TryStmt) s;
                checkStmts(ts.tryBody, mod, allScreens, perms, inLoop, inCallable, inClass, diags);
                checkStmts(ts.catchBody, mod, allScreens, perms, inLoop, inCallable, inClass, diags);
                checkStmts(ts.finallyBody, mod, allScreens, perms, inLoop, inCallable, inClass, diags);
            } else if (s instanceof PxAst.ThrowStmt) {
                checkExpr(((PxAst.ThrowStmt) s).value, mod, allScreens, perms, inClass, diags);
            } else if (s instanceof PxAst.ReturnStmt) {
                if (!inCallable) diags.add(new Diagnostic(true, s.span, "'return' sirf fn ya event block ke andar use karo"));
                checkExpr(((PxAst.ReturnStmt) s).value, mod, allScreens, perms, inClass, diags);
            } else if (s instanceof PxAst.BreakStmt) {
                if (!inLoop) diags.add(new Diagnostic(true, s.span, "'break' sirf for/while loop ke andar use karo"));
            } else if (s instanceof PxAst.ContinueStmt) {
                if (!inLoop) diags.add(new Diagnostic(true, s.span, "'continue' sirf for/while loop ke andar use karo"));
            } else if (s instanceof PxAst.ExprStmt) {
                checkExpr(((PxAst.ExprStmt) s).expr, mod, allScreens, perms, inClass, diags);
            }
        }
    }

    private static void checkExpr(PxAst.Expr e,
                                  ModuleUnit mod,
                                  Map<String, PxAst.ScreenDecl> allScreens,
                                  Set<String> perms,
                                  boolean inClass,
                                  List<Diagnostic> diags) {
        if (e == null) return;
        if (e instanceof PxAst.ThisExpr) {
            if (!inClass) diags.add(new Diagnostic(true, e.span, "'this' sirf class ya struct ke method ke andar use karo"));
        } else if (e instanceof PxAst.SuperExpr) {
            if (!inClass) diags.add(new Diagnostic(true, e.span, "'super' sirf class ya struct ke method ke andar use karo"));
        } else if (e instanceof PxAst.TernaryExpr) {
            PxAst.TernaryExpr t = (PxAst.TernaryExpr) e;
            checkExpr(t.condition, mod, allScreens, perms, inClass, diags);
            checkExpr(t.thenExpr, mod, allScreens, perms, inClass, diags);
            checkExpr(t.elseExpr, mod, allScreens, perms, inClass, diags);
        } else if (e instanceof PxAst.LambdaExpr) {
            PxAst.LambdaExpr lm = (PxAst.LambdaExpr) e;
            for (PxAst.Param p : lm.params) checkExpr(p.defaultValue, mod, allScreens, perms, inClass, diags);
            if (lm.exprBody != null) checkExpr(lm.exprBody, mod, allScreens, perms, inClass, diags);
            if (lm.blockBody != null) checkStmts(lm.blockBody, mod, allScreens, perms, false, true, inClass, diags);
        } else if (e instanceof PxAst.UnaryExpr) {
            checkExpr(((PxAst.UnaryExpr) e).right, mod, allScreens, perms, inClass, diags);
        } else if (e instanceof PxAst.BinaryExpr) {
            PxAst.BinaryExpr b = (PxAst.BinaryExpr) e;
            checkExpr(b.left, mod, allScreens, perms, inClass, diags);
            checkExpr(b.right, mod, allScreens, perms, inClass, diags);
        } else if (e instanceof PxAst.RangeExpr) {
            PxAst.RangeExpr r = (PxAst.RangeExpr) e;
            checkExpr(r.start, mod, allScreens, perms, inClass, diags);
            checkExpr(r.end, mod, allScreens, perms, inClass, diags);
        } else if (e instanceof PxAst.ListExpr) {
            for (PxAst.Expr el : ((PxAst.ListExpr) e).elements) checkExpr(el, mod, allScreens, perms, inClass, diags);
        } else if (e instanceof PxAst.MapExpr) {
            for (PxAst.MapEntry en : ((PxAst.MapExpr) e).entries) {
                checkExpr(en.key, mod, allScreens, perms, inClass, diags);
                checkExpr(en.value, mod, allScreens, perms, inClass, diags);
            }
        } else if (e instanceof PxAst.IndexExpr) {
            PxAst.IndexExpr ix = (PxAst.IndexExpr) e;
            checkExpr(ix.object, mod, allScreens, perms, inClass, diags);
            checkExpr(ix.index, mod, allScreens, perms, inClass, diags);
        } else if (e instanceof PxAst.MemberExpr) {
            PxAst.MemberExpr m = (PxAst.MemberExpr) e;
            checkExpr(m.object, mod, allScreens, perms, inClass, diags);
            if (m.object instanceof PxAst.IdentExpr) {
                String alias = ((PxAst.IdentExpr) m.object).name;
                ModuleUnit dep = mod.imports.get(alias);
                if (dep != null && !dep.sharedNames.contains(m.property)) {
                    if (dep.privateNames.contains(m.property)) {
                        diags.add(new Diagnostic(true, m.span, "'" + alias + "." + m.property
                                + "' private hai — " + dep.fileName + " mein 'share' lagao"));
                    } else {
                        diags.add(new Diagnostic(true, m.span, "Module '" + alias + "' (" + dep.fileName
                                + ") mein '" + m.property + "' nahi mila"));
                    }
                }
            }
        } else if (e instanceof PxAst.CallExpr) {
            PxAst.CallExpr c = (PxAst.CallExpr) e;
            checkExpr(c.callee, mod, allScreens, perms, inClass, diags);
            for (PxAst.CallArg a : c.args) checkExpr(a.value, mod, allScreens, perms, inClass, diags);
            checkCallSemantics(c, mod, allScreens, perms, diags);
        }
    }

    private static void checkTypeHint(String typeHint, PxAst.Expr val, PxAst.Span span, List<Diagnostic> diags) {
        if (typeHint == null || val == null) return;
        String t = typeHint.trim().toLowerCase(Locale.US);
        int lt = t.indexOf('<');
        if (lt > 0) t = t.substring(0, lt).trim();
        if (val instanceof PxAst.LiteralExpr) {
            Object v = ((PxAst.LiteralExpr) val).value;
            if (v == null) return;
            if (("num".equals(t) || "int".equals(t) || "i8".equals(t) || "i16".equals(t) || "i32".equals(t) || "i64".equals(t) || "long".equals(t) || "ank".equals(t)) && !(v instanceof Long)) {
                diags.add(new Diagnostic(false, span, "Type mismatch: '" + typeHint + "' expected, mila literal " + v));
            } else if (("dec".equals(t) || "double".equals(t) || "float".equals(t) || "f32".equals(t) || "f64".equals(t) || "dashamlav".equals(t)) && !(v instanceof Number)) {
                diags.add(new Diagnostic(false, span, "Type mismatch: '" + typeHint + "' expected, mila literal " + v));
            } else if (("flag".equals(t) || "bool".equals(t) || "boolean".equals(t)) && !(v instanceof Boolean)) {
                diags.add(new Diagnostic(false, span, "Type mismatch: '" + typeHint + "' expected, mila literal " + v));
            } else if (("text".equals(t) || "string".equals(t) || "str".equals(t) || "shabd".equals(t)) && !(v instanceof String)) {
                diags.add(new Diagnostic(false, span, "Type mismatch: '" + typeHint + "' expected, mila literal " + v));
            }
        }
    }

    private static void checkArity(PxAst.FunctionDecl fn, List<PxAst.CallArg> args, PxAst.Span span, List<Diagnostic> diags) {
        if (fn == null || args == null) return;
        for (PxAst.CallArg a : args) if (a.name != null) return;
        int req = 0;
        for (PxAst.Param p : fn.params) if (p.defaultValue == null) req++;
        int got = args.size(), max = fn.params.size();
        if (got < req || got > max) {
            diags.add(new Diagnostic(false, span, "Function '" + fn.name + "' ko "
                    + (req == max ? String.valueOf(max) : (req + ".." + max)) + " args chahiye, mile: " + got));
        }
    }

    private static void checkCallSemantics(PxAst.CallExpr c,
                                           ModuleUnit mod,
                                           Map<String, PxAst.ScreenDecl> allScreens,
                                           Set<String> perms,
                                           List<Diagnostic> diags) {
        if (c.callee instanceof PxAst.IdentExpr) {
            String fn = ((PxAst.IdentExpr) c.callee).name;
            if (("go".equals(fn) || "jao".equals(fn)) && !c.args.isEmpty() && c.args.get(0).value instanceof PxAst.LiteralExpr) {
                Object v = ((PxAst.LiteralExpr) c.args.get(0).value).value;
                if (v instanceof String && !allScreens.isEmpty() && !allScreens.containsKey(v)) {
                    diags.add(new Diagnostic(true, c.span, "Screen '" + v + "' nahi mili (go(\"" + v + "\"))"));
                }
            }
            if (mod != null && mod.functions.containsKey(fn)) {
                checkArity(mod.functions.get(fn), c.args, c.span, diags);
            }
            return;
        }
        if (c.callee instanceof PxAst.MemberExpr && ((PxAst.MemberExpr) c.callee).object instanceof PxAst.IdentExpr) {
            String obj = ((PxAst.IdentExpr) ((PxAst.MemberExpr) c.callee).object).name;
            String prop = ((PxAst.MemberExpr) c.callee).property;
            if (mod != null && mod.imports.containsKey(obj)) {
                ModuleUnit dep = mod.imports.get(obj);
                if (dep != null && dep.functions.containsKey(prop)) {
                    checkArity(dep.functions.get(prop), c.args, c.span, diags);
                }
            }
            if (!mod.imports.containsKey(obj) && MODULE_METHODS.containsKey(obj)) {
                Set<String> valid = MODULE_METHODS.get(obj);
                if (!valid.contains(prop)) {
                    String sug = suggestClosest(prop, valid);
                    diags.add(new Diagnostic(true, c.span,
                            "Module '" + obj + "' mein '" + prop + "' method nahi hai",
                            sug != null ? ("Did you mean '" + obj + "." + sug + "'?") : null));
                }
            }
            if (("nav".equals(obj) || "disha".equals(obj)) && ("go".equals(prop) || "jao".equals(prop)) && !c.args.isEmpty() && c.args.get(0).value instanceof PxAst.LiteralExpr) {
                Object v = ((PxAst.LiteralExpr) c.args.get(0).value).value;
                if (v instanceof String && !allScreens.isEmpty() && !allScreens.containsKey(v)) {
                    diags.add(new Diagnostic(true, c.span, "Screen '" + v + "' nahi mili (nav.go(\"" + v + "\"))"));
                }
            } else if (((("net".equals(obj) || "jaal".equals(obj)) && ("get".equals(prop) || "post".equals(prop) || "fetch".equals(prop) || "req".equals(prop) || "download".equals(prop)))
                    || (("server".equals(obj) || "seva".equals(obj)) && "start".equals(prop))
                    || "sock".equals(obj) || "socket".equals(obj) || "taar".equals(obj)
                    || "ws".equals(obj) || "websocket".equals(obj))
                    && !hasAny(perms, "internet", "net", "jaal", "all", "sab")) {
                diags.add(new Diagnostic(false, c.span, "Missing permission: top par 'allow net' ya 'ijazat jaal' lagao"));
            } else if ("hw".equals(obj) || "yantra".equals(obj)) {
                if ("videos".equals(prop) && !hasAny(perms, "video", "videos", "media", "storage", "files", "all_files")) {
                    diags.add(new Diagnostic(false, c.span, "Missing permission: 'allow video' lagao"));
                } else if (("audios".equals(prop) || "music".equals(prop)) && !hasAny(perms, "music", "songs", "media", "storage", "files", "all_files")) {
                    diags.add(new Diagnostic(false, c.span, "Missing permission: 'allow music' lagao"));
                } else if (("images".equals(prop) || "photos".equals(prop)) && !hasAny(perms, "images", "photos", "gallery", "media", "storage", "files", "all_files")) {
                    diags.add(new Diagnostic(false, c.span, "Missing permission: 'allow images' lagao"));
                } else if (("lat".equals(prop) || "lon".equals(prop)) && !hasAny(perms, "location", "gps", "bg_location")) {
                    diags.add(new Diagnostic(false, c.span, "Missing permission: 'allow location' lagao"));
                } else if ("btDevices".equals(prop) && !hasAny(perms, "bluetooth", "bt")) {
                    diags.add(new Diagnostic(false, c.span, "Missing permission: 'allow bluetooth' lagao"));
                }
            }
        }
    }

    private static File resolveModuleFile(String modPath, File curDir, File rootDir) {
        if (modPath != null && (modPath.startsWith("github:") || modPath.startsWith("http://") || modPath.startsWith("https://"))) {
            return resolveRemoteModule(modPath, rootDir != null ? rootDir : curDir);
        }
        String rel = modPath.endsWith(".px") ? modPath : (modPath.replace('.', '/') + ".px");
        String dirRel = modPath.endsWith(".px") ? modPath.substring(0, modPath.length() - 3) : modPath.replace('.', '/');
        File[] bases = new File[] {
                curDir, rootDir,
                rootDir != null ? new File(rootDir, "screens") : null,
                rootDir != null ? new File(rootDir, "lib") : null,
                rootDir != null ? new File(rootDir, "libs") : null,
                rootDir != null ? new File(rootDir, "src") : null,
                rootDir != null ? new File(rootDir, "modules") : null
        };
        for (int i = 0; i < bases.length; i++) {
            if (bases[i] == null) continue;
            File f = new File(bases[i], rel);
            if (f.isFile()) return f;
            File fMain = new File(bases[i], dirRel + "/main.px");
            if (fMain.isFile()) return fMain;
            File fIdx = new File(bases[i], dirRel + "/index.px");
            if (fIdx.isFile()) return fIdx;
        }
        return null;
    }

    private static File resolveRemoteModule(final String spec, File baseDir) {
        if (baseDir == null || spec == null || spec.trim().isEmpty()) return null;
        final String clean = spec.trim();
        String safeKey = clean.replaceAll("[^a-zA-Z0-9._-]", "_");
        if (!safeKey.endsWith(".px")) safeKey = safeKey + ".px";
        File cacheDir = new File(baseDir, ".px_cache");
        final File cached = new File(cacheDir, safeKey);
        if (cached.isFile() && cached.length() > 0L) return cached;
        final String[] urls;
        if (clean.startsWith("github:")) {
            String rest = clean.substring(7).replaceAll("^/+", "");
            String[] parts = rest.split("/", 3);
            if (parts.length < 2) return null;
            String filePart = (parts.length >= 3 && !parts[2].isEmpty()) ? parts[2] : "main.px";
            if (!filePart.endsWith(".px")) filePart = filePart + ".px";
            urls = new String[] {
                    "https://raw.githubusercontent.com/" + parts[0] + "/" + parts[1] + "/main/" + filePart,
                    "https://raw.githubusercontent.com/" + parts[0] + "/" + parts[1] + "/master/" + filePart
            };
        } else {
            urls = new String[] { clean };
        }
        final boolean[] ok = new boolean[1];
        Thread t = new Thread(new Runnable() {
            @Override public void run() {
                for (int i = 0; i < urls.length; i++) {
                    java.net.HttpURLConnection conn = null;
                    java.io.InputStream is = null;
                    java.io.FileOutputStream fos = null;
                    try {
                        conn = (java.net.HttpURLConnection) new java.net.URL(urls[i]).openConnection();
                        conn.setConnectTimeout(6000);
                        conn.setReadTimeout(8000);
                        conn.setInstanceFollowRedirects(true);
                        conn.setRequestProperty("User-Agent", "PrimX-PM/5.0");
                        if (conn.getResponseCode() >= 200 && conn.getResponseCode() < 300) {
                            if (cached.getParentFile() != null && !cached.getParentFile().exists()) cached.getParentFile().mkdirs();
                            is = conn.getInputStream();
                            fos = new java.io.FileOutputStream(cached);
                            byte[] buf = new byte[4096]; int n;
                            while ((n = is.read(buf)) != -1) fos.write(buf, 0, n);
                            fos.flush();
                            ok[0] = true;
                            return;
                        }
                    } catch (Throwable ignored) {
                    } finally {
                        if (fos != null) try { fos.close(); } catch (Throwable ignored) {}
                        if (is != null) try { is.close(); } catch (Throwable ignored) {}
                        if (conn != null) try { conn.disconnect(); } catch (Throwable ignored) {}
                    }
                }
            }
        }, "PrimX-PkgFetch");
        t.start();
        try { t.join(8500L); } catch (InterruptedException ignored) { Thread.currentThread().interrupt(); }
        return (ok[0] && cached.isFile()) ? cached : null;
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

    private static String permBaseName(String raw) {
        if (raw == null) return "";
        String s = raw.trim().toLowerCase(Locale.US);
        int idx = s.indexOf('(');
        return (idx >= 0 ? s.substring(0, idx) : s).trim();
    }

    private static void expandPermEntry(String raw, Set<String> outRaw, Set<String> outLower) {
        if (raw == null || raw.trim().isEmpty()) return;
        String clean = raw.trim();
        String base = permBaseName(clean);
        outRaw.add(clean);
        outLower.add(base);
        if ("all".equals(base) || "sab".equals(base)) {
            String[] g = { "internet", "net", "files", "storage", "media", "video", "music", "images",
                    "camera", "mic", "location", "bluetooth", "vibrate", "notify", "shell" };
            for (String x : g) { outRaw.add(x); outLower.add(x); }
        } else if ("hardware".equals(base) || "yantra".equals(base)) {
            String[] g = { "camera", "mic", "location", "bluetooth", "vibrate", "notify" };
            for (String x : g) { outRaw.add(x); outLower.add(x); }
        } else if ("media".equals(base)) {
            String[] g = { "video", "music", "images" };
            for (String x : g) { outRaw.add(x); outLower.add(x); }
        } else if ("net".equals(base) || "jaal".equals(base)) {
            outRaw.add("internet"); outLower.add("internet"); outLower.add("net");
        } else if ("files".equals(base) || "faile".equals(base)) {
            outRaw.add("storage"); outLower.add("storage"); outLower.add("files");
        }
    }

    private static List<Diagnostic> attachSourceLines(List<Diagnostic> raw, Map<String, String[]> fileLines) {
        List<Diagnostic> out = new ArrayList<Diagnostic>(raw.size());
        for (int i = 0; i < raw.size(); i++) {
            Diagnostic d = raw.get(i);
            String[] lines = fileLines.get(d.fileName);
            String srcLine = (lines != null && d.line >= 1 && d.line <= lines.length) ? lines[d.line - 1] : null;
            out.add(d.withSourceLine(srcLine));
        }
        return out;
    }

    private static String stripPosPrefix(String msg) {
        if (msg == null) return "Syntax error";
        int idx = msg.indexOf(" -> ");
        return idx >= 0 ? msg.substring(idx + 4) : msg;
    }

    private static void loadPermissionsFolder(File baseDir, Map<String, String> ramFiles,
                                              Set<String> allPerms, Set<String> permsLower,
                                              Set<String> deniedPerms, Set<String> deniedLower,
                                              List<Diagnostic> diags, Map<String, String[]> fileLines) {
        Map<String, String> permSources = new LinkedHashMap<String, String>();
        if (baseDir != null) {
            File permDir = new File(baseDir, "permissions");
            if (permDir.isDirectory()) {
                File[] files = permDir.listFiles();
                if (files != null) {
                    Arrays.sort(files);
                    for (File f : files) {
                        if (f.isFile() && f.getName().toLowerCase(Locale.US).endsWith(".px")) {
                            String rel = "permissions/" + f.getName();
                            String src = lookupRamFile(f, ramFiles);
                            if (src == null) src = readUtf8(f);
                            permSources.put(rel, src);
                        }
                    }
                }
            }
        }
        if (ramFiles != null) {
            for (Map.Entry<String, String> en : ramFiles.entrySet()) {
                String k = en.getKey();
                if (k == null) continue;
                String norm = k.replace('\\', '/');
                if (norm.startsWith("permissions/") && norm.toLowerCase(Locale.US).endsWith(".px")
                        && !permSources.containsKey(norm)) {
                    permSources.put(norm, en.getValue() == null ? "" : en.getValue());
                }
            }
        }
        for (Map.Entry<String, String> en : permSources.entrySet()) {
            String fName = en.getKey(), src = en.getValue();
            fileLines.put(fName, src.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1));
            try {
                PxLexer lex = new PxLexer(fName, src).setRecoverErrors(true);
                List<PxToken> toks = lex.tokenize();
                for (PxLexer.PxLexException le : lex.getErrors()) {
                    diags.add(new Diagnostic(true, le.fileName, le.line, le.column, stripPosPrefix(le.getMessage()), "permissions file syntax check karo", null));
                }
                PxParser p = new PxParser(toks).setRecoverErrors(true);
                PxAst.Program pr = p.parseProgram();
                for (PxParser.PxParseException pe : p.getErrors()) {
                    diags.add(new Diagnostic(true, pe.fileName, pe.line, pe.column, stripPosPrefix(pe.getMessage()), "permissions file mein allow/deny likho", null));
                }
                for (String perm : pr.permissions) expandPermEntry(perm, allPerms, permsLower);
                for (String dp : pr.deniedPermissions) expandPermEntry(dp, deniedPerms, deniedLower);
            } catch (Throwable t) {
                diags.add(new Diagnostic(true, fName, 1, 1, stripPosPrefix(t.getMessage())));
            }
        }
    }

    private static void inferModulePerms(ModuleUnit mod, Set<String> out) {
        if (mod == null || mod.program == null) return;
        inferStmtPerms(mod.program.topLevelStmts, mod, out);
        for (PxAst.ClassDecl cls : mod.program.classes) {
            for (PxAst.FieldDecl fd : cls.fields) inferExprPerms(fd.defaultValue, mod, out);
            for (PxAst.FunctionDecl m : cls.methods) {
                for (PxAst.Param p : m.params) inferExprPerms(p.defaultValue, mod, out);
                inferStmtPerms(m.body, mod, out);
            }
        }
        for (PxAst.FunctionDecl fn : mod.program.functions) {
            for (PxAst.Param p : fn.params) inferExprPerms(p.defaultValue, mod, out);
            inferStmtPerms(fn.body, mod, out);
        }
        for (PxAst.ScreenDecl sc : mod.program.screens) {
            for (PxAst.AssignStmt st : sc.states) inferExprPerms(st.value, mod, out);
            for (PxAst.FunctionDecl m : sc.methods) inferStmtPerms(m.body, mod, out);
            inferUiPerms(sc.items, mod, out);
        }
    }

    private static void inferUiPerms(List<PxAst.UiItem> items, ModuleUnit mod, Set<String> out) {
        if (items == null) return;
        for (PxAst.UiItem it : items) {
            if (it instanceof PxAst.UiWidget) {
                PxAst.UiWidget w = (PxAst.UiWidget) it;
                if ("web".equals(w.widgetType) || "webview".equals(w.widgetType)
                        || "image".equals(w.widgetType) || "img".equals(w.widgetType) || "video".equals(w.widgetType)) {
                    PxAst.Expr src = !w.positionalArgs.isEmpty() ? w.positionalArgs.get(0) : w.props.get("src");
                    if (src instanceof PxAst.LiteralExpr && ((PxAst.LiteralExpr) src).value instanceof String) {
                        String u = ((String) ((PxAst.LiteralExpr) src).value).trim().toLowerCase(Locale.US);
                        if (u.startsWith("http://") || u.startsWith("https://")) out.add("net");
                    }
                }
                for (PxAst.Expr a : w.positionalArgs) inferExprPerms(a, mod, out);
                for (PxAst.Expr p : w.props.values()) inferExprPerms(p, mod, out);
                for (List<PxAst.Stmt> b : w.events.values()) inferStmtPerms(b, mod, out);
                inferUiPerms(w.children, mod, out);
            } else if (it instanceof PxAst.UiIf) {
                PxAst.UiIf uif = (PxAst.UiIf) it;
                for (PxAst.UiBranch b : uif.branches) {
                    inferExprPerms(b.condition, mod, out);
                    inferUiPerms(b.body, mod, out);
                }
                inferUiPerms(uif.elseBranch, mod, out);
            } else if (it instanceof PxAst.UiFor) {
                PxAst.UiFor uf = (PxAst.UiFor) it;
                inferExprPerms(uf.iterable, mod, out);
                inferUiPerms(uf.body, mod, out);
            }
        }
    }

    private static void inferStmtPerms(List<PxAst.Stmt> stmts, ModuleUnit mod, Set<String> out) {
        if (stmts == null) return;
        for (PxAst.Stmt s : stmts) {
            if (s instanceof PxAst.AssignStmt) {
                inferExprPerms(((PxAst.AssignStmt) s).target, mod, out);
                inferExprPerms(((PxAst.AssignStmt) s).value, mod, out);
            } else if (s instanceof PxAst.IfStmt) {
                for (PxAst.IfBranch b : ((PxAst.IfStmt) s).branches) {
                    inferExprPerms(b.condition, mod, out);
                    inferStmtPerms(b.body, mod, out);
                }
                inferStmtPerms(((PxAst.IfStmt) s).elseBranch, mod, out);
            } else if (s instanceof PxAst.ForStmt) {
                inferExprPerms(((PxAst.ForStmt) s).iterable, mod, out);
                inferStmtPerms(((PxAst.ForStmt) s).body, mod, out);
            } else if (s instanceof PxAst.WhileStmt) {
                inferExprPerms(((PxAst.WhileStmt) s).condition, mod, out);
                inferStmtPerms(((PxAst.WhileStmt) s).body, mod, out);
            } else if (s instanceof PxAst.MatchStmt) {
                PxAst.MatchStmt ms = (PxAst.MatchStmt) s;
                inferExprPerms(ms.target, mod, out);
                for (PxAst.MatchCase mc : ms.cases) {
                    for (PxAst.Expr p : mc.patterns) inferExprPerms(p, mod, out);
                    inferStmtPerms(mc.body, mod, out);
                }
                inferStmtPerms(ms.defaultBody, mod, out);
            } else if (s instanceof PxAst.TryStmt) {
                PxAst.TryStmt ts = (PxAst.TryStmt) s;
                inferStmtPerms(ts.tryBody, mod, out);
                inferStmtPerms(ts.catchBody, mod, out);
                inferStmtPerms(ts.finallyBody, mod, out);
            } else if (s instanceof PxAst.ThrowStmt) {
                inferExprPerms(((PxAst.ThrowStmt) s).value, mod, out);
            } else if (s instanceof PxAst.ReturnStmt) {
                inferExprPerms(((PxAst.ReturnStmt) s).value, mod, out);
            } else if (s instanceof PxAst.ExprStmt) {
                inferExprPerms(((PxAst.ExprStmt) s).expr, mod, out);
            }
        }
    }

    private static void inferExprPerms(PxAst.Expr e, ModuleUnit mod, Set<String> out) {
        if (e == null) return;
        if (e instanceof PxAst.CallExpr) {
            PxAst.CallExpr c = (PxAst.CallExpr) e;
            inferExprPerms(c.callee, mod, out);
            for (PxAst.CallArg a : c.args) inferExprPerms(a.value, mod, out);
            if (c.callee instanceof PxAst.MemberExpr && ((PxAst.MemberExpr) c.callee).object instanceof PxAst.IdentExpr) {
                String obj = ((PxAst.IdentExpr) ((PxAst.MemberExpr) c.callee).object).name;
                String prop = ((PxAst.MemberExpr) c.callee).property;
                if (!mod.imports.containsKey(obj)) {
                    if ("net".equals(obj) || "http".equals(obj) || "jaal".equals(obj)
                            || "server".equals(obj) || "seva".equals(obj)
                            || "sock".equals(obj) || "socket".equals(obj) || "taar".equals(obj)
                            || "ws".equals(obj) || "websocket".equals(obj)) {
                        out.add("net");
                    } else if ("hw".equals(obj) || "yantra".equals(obj)) {
                        if ("vibrate".equals(prop) || "kampan".equals(prop)) out.add("vibrate");
                        else if ("torch".equals(prop) || "takePhoto".equals(prop)) out.add("camera");
                        else if ("videos".equals(prop)) out.add("video");
                        else if ("audios".equals(prop) || "music".equals(prop)) out.add("music");
                        else if ("images".equals(prop) || "photos".equals(prop) || "pickImage".equals(prop)) out.add("images");
                        else if ("pickFile".equals(prop)) out.add("files");
                        else if ("lat".equals(prop) || "lon".equals(prop)) out.add("location");
                        else if ("notify".equals(prop)) out.add("notify");
                        else if ("btDevices".equals(prop)) out.add("bluetooth");
                    }
                }
            }
        } else if (e instanceof PxAst.MemberExpr) {
            inferExprPerms(((PxAst.MemberExpr) e).object, mod, out);
        } else if (e instanceof PxAst.IndexExpr) {
            inferExprPerms(((PxAst.IndexExpr) e).object, mod, out);
            inferExprPerms(((PxAst.IndexExpr) e).index, mod, out);
        } else if (e instanceof PxAst.BinaryExpr) {
            inferExprPerms(((PxAst.BinaryExpr) e).left, mod, out);
            inferExprPerms(((PxAst.BinaryExpr) e).right, mod, out);
        } else if (e instanceof PxAst.UnaryExpr) {
            inferExprPerms(((PxAst.UnaryExpr) e).right, mod, out);
        } else if (e instanceof PxAst.TernaryExpr) {
            PxAst.TernaryExpr t = (PxAst.TernaryExpr) e;
            inferExprPerms(t.condition, mod, out);
            inferExprPerms(t.thenExpr, mod, out);
            inferExprPerms(t.elseExpr, mod, out);
        } else if (e instanceof PxAst.LambdaExpr) {
            PxAst.LambdaExpr lm = (PxAst.LambdaExpr) e;
            inferExprPerms(lm.exprBody, mod, out);
            inferStmtPerms(lm.blockBody, mod, out);
        } else if (e instanceof PxAst.RangeExpr) {
            inferExprPerms(((PxAst.RangeExpr) e).start, mod, out);
            inferExprPerms(((PxAst.RangeExpr) e).end, mod, out);
        } else if (e instanceof PxAst.ListExpr) {
            for (PxAst.Expr el : ((PxAst.ListExpr) e).elements) inferExprPerms(el, mod, out);
        } else if (e instanceof PxAst.MapExpr) {
            for (PxAst.MapEntry en : ((PxAst.MapExpr) e).entries) {
                inferExprPerms(en.key, mod, out);
                inferExprPerms(en.value, mod, out);
            }
        }
    }

    private static String lookupRamModule(String modPath, Map<String, String> ramFiles) {
        if (ramFiles == null || modPath == null) return null;
        String rel = modPath.endsWith(".px") ? modPath : (modPath.replace('.', '/') + ".px");
        if (ramFiles.containsKey(rel)) return ramFiles.get(rel);
        if (ramFiles.containsKey("screens/" + rel)) return ramFiles.get("screens/" + rel);
        if (ramFiles.containsKey("lib/" + rel)) return ramFiles.get("lib/" + rel);
        for (Map.Entry<String, String> e : ramFiles.entrySet()) {
            if (e.getKey() != null && (e.getKey().equals(rel) || e.getKey().endsWith("/" + rel))) return e.getValue();
        }
        return null;
    }

    private static String lookupRamFile(File f, Map<String, String> ramFiles) {
        if (ramFiles == null || f == null) return null;
        if (ramFiles.containsKey(f.getAbsolutePath())) return ramFiles.get(f.getAbsolutePath());
        if (ramFiles.containsKey(f.getName())) return ramFiles.get(f.getName());
        return null;
    }

    public static String suggestClosest(String word, Set<String> candidates) {
        if (word == null || candidates == null || candidates.isEmpty()) return null;
        String lw = word.toLowerCase(Locale.US);
        String best = null;
        int bestDist = 3;
        for (String cand : candidates) {
            int dist = editDistance(lw, cand.toLowerCase(Locale.US));
            if (dist < bestDist) {
                bestDist = dist;
                best = cand;
            }
        }
        return best;
    }

    private static int editDistance(String a, String b) {
        int m = a.length(), n = b.length();
        if (Math.abs(m - n) > 3) return 4;
        int[] prev = new int[n + 1], cur = new int[n + 1];
        for (int j = 0; j <= n; j++) prev[j] = j;
        for (int i = 1; i <= m; i++) {
            cur[0] = i;
            for (int j = 1; j <= n; j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                cur[j] = Math.min(Math.min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost);
            }
            int[] tmp = prev; prev = cur; cur = tmp;
        }
        return prev[n];
    }

    private static boolean hasAny(Set<String> set, String... keys) {
        for (int i = 0; i < keys.length; i++) {
            if (set.contains(keys[i])) return true;
        }
        return false;
    }
}