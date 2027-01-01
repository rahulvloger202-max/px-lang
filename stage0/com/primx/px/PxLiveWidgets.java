package com.primx.px;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Bitmap;
import android.graphics.Rect;
import java.io.InputStream;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Build;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import com.primx.px.dex.PxApkPacker;

public final class PxLiveWidgets {

    private PxLiveWidgets() {
    }

    public static int dp(Context ctx, int v) {
        return Math.round(v * ctx.getResources().getDisplayMetrics().density);
    }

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
        if ("transparent".equals(low)) return Color.TRANSPARENT;
        if (s.startsWith("#") && s.length() == 4) {
            s = "#" + s.charAt(1) + s.charAt(1) + s.charAt(2) + s.charAt(2) + s.charAt(3) + s.charAt(3);
        } else if (!s.startsWith("#") && (s.length() == 6 || s.length() == 8) && s.matches("[0-9a-fA-F]+")) {
            s = "#" + s;
        }
        if (s.startsWith("#")) {
            String h = s.substring(1);
            try {
                if (h.length() == 6) return (int) (0xFF000000L | Long.parseLong(h, 16));
                if (h.length() == 8) return (int) Long.parseLong(h, 16);
            } catch (Throwable ignored) {}
        }
        try { return Color.parseColor(s); } catch (Throwable t) { return def; }
    }

    public static boolean isLightColor(int color) {
        int r = (color >> 16) & 0xFF;
        int g = (color >> 8) & 0xFF;
        int b = color & 0xFF;
        double lum = (0.299 * r + 0.587 * g + 0.114 * b) / 255.0;
        return lum > 0.55;
    }

    public static String toHexColor(int color) {
        return String.format(Locale.US, "#%06X", (0xFFFFFF & color));
    }

    public static int resolveAppBgColor(PxAst.Program prog) {
        int fallback = 0xFF0D1117;
        if (prog == null || prog.appConfig == null || prog.appConfig.props == null) return fallback;
        String[] keys = new String[] { "bg", "background", "bgcolor", "piche", "color", "theme" };
        for (int i = 0; i < keys.length; i++) {
            PxAst.Expr e = prog.appConfig.props.get(keys[i]);
            if (e instanceof PxAst.LiteralExpr && ((PxAst.LiteralExpr) e).value != null) {
                int parsed = parseColor(String.valueOf(((PxAst.LiteralExpr) e).value), Integer.MIN_VALUE);
                if (parsed != Integer.MIN_VALUE) return parsed;
            }
        }
        return fallback;
    }

    public static int resolveScreenBgColor(PxAst.Program prog, PxAst.ScreenDecl screen) {
        int base = resolveAppBgColor(prog);
        if (screen != null && screen.states != null) {
            for (PxAst.AssignStmt st : screen.states) {
                if (st.target instanceof PxAst.IdentExpr) {
                    String n = ((PxAst.IdentExpr) st.target).name.toLowerCase(Locale.US);
                    if (("bg".equals(n) || "background".equals(n) || "piche".equals(n))
                            && st.value instanceof PxAst.LiteralExpr && ((PxAst.LiteralExpr) st.value).value != null) {
                        int parsed = parseColor(String.valueOf(((PxAst.LiteralExpr) st.value).value), Integer.MIN_VALUE);
                        if (parsed != Integer.MIN_VALUE) return parsed;
                    }
                }
            }
        }
        return base;
    }

    public static GradientDrawable roundBg(int col, int rad) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(col);
        gd.setCornerRadius(rad);
        return gd;
    }

    public static GradientDrawable roundBorderBg(int col, int rad, int sw, int scol) {
        GradientDrawable gd = roundBg(col, rad);
        gd.setStroke(sw, scol);
        return gd;
    }

    public static GradientDrawable gradientBg(String spec, int rad, int sw, int scol) {
        GradientDrawable.Orientation ori = GradientDrawable.Orientation.TL_BR;
        String raw = spec == null ? "" : spec.trim();
        if (raw.startsWith("h:") || raw.startsWith("H:")) {
            ori = GradientDrawable.Orientation.LEFT_RIGHT;
            raw = raw.substring(2).trim();
        } else if (raw.startsWith("v:") || raw.startsWith("V:")) {
            ori = GradientDrawable.Orientation.TOP_BOTTOM;
            raw = raw.substring(2).trim();
        }
        String[] parts = raw.split(",");
        List<Integer> cols = new ArrayList<Integer>();
        for (int i = 0; i < parts.length; i++) {
            String p = parts[i].trim();
            if (!p.isEmpty()) cols.add(Integer.valueOf(parseColor(p, 0xFF2563EB)));
        }
        if (cols.isEmpty()) {
            cols.add(Integer.valueOf(0xFF2563EB));
            cols.add(Integer.valueOf(0xFF7C3AED));
        } else if (cols.size() == 1) {
            cols.add(cols.get(0));
        }
        int[] arr = new int[cols.size()];
        for (int i = 0; i < cols.size(); i++) arr[i] = cols.get(i).intValue();
        GradientDrawable gd = new GradientDrawable(ori, arr);
        gd.setCornerRadius(rad);
        if (sw > 0) gd.setStroke(sw, scol);
        return gd;
    }

    public static void packGridRows(Context ctx, LinearLayout grid, List<View> cells, int cols, int gap) {
        for (int i = 0; i < cells.size(); i += cols) {
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            for (int c = 0; c < cols; c++) {
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (c < cols - 1) clp.rightMargin = gap;
                if (i + c < cells.size()) {
                    View cell = cells.get(i + c);
                    if (cell.getParent() instanceof ViewGroup) ((ViewGroup) cell.getParent()).removeView(cell);
                    row.addView(cell, clp);
                } else {
                    row.addView(new View(ctx), clp);
                }
            }
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i + cols < cells.size()) rlp.bottomMargin = gap;
            grid.addView(row, rlp);
        }
    }

    public static View buildXmlNodeView(Context ctx, String rawOrPath) {
        String xml = rawOrPath == null ? "" : rawOrPath.trim();
        try {
            if (!xml.startsWith("<") && !xml.isEmpty()) {
                File f = new File(xml);
                if (f.isFile()) {
                    FileInputStream fis = new FileInputStream(f);
                    ByteArrayOutputStream bos = new ByteArrayOutputStream();
                    byte[] buf = new byte[4096];
                    int n;
                    while ((n = fis.read(buf)) != -1) bos.write(buf, 0, n);
                    fis.close();
                    xml = new String(bos.toByteArray(), "UTF-8").trim();
                }
            }
            if (!xml.startsWith("<")) return null;
            org.w3c.dom.Document doc = javax.xml.parsers.DocumentBuilderFactory.newInstance()
                    .newDocumentBuilder().parse(new ByteArrayInputStream(xml.getBytes("UTF-8")));
            return inflateXmlElem(ctx, doc.getDocumentElement());
        } catch (Throwable t) {
            TextView err = new TextView(ctx);
            err.setText("XML Error: " + t.getMessage());
            err.setTextColor(Color.parseColor("#FCA5A5"));
            return err;
        }
    }

    private static View inflateXmlElem(Context ctx, org.w3c.dom.Element el) {
        String tag = el.getTagName();
        String txt = el.getAttribute("android:text");
        if (txt.isEmpty()) txt = el.getAttribute("text");
        String bg = el.getAttribute("android:background");
        if (bg.isEmpty()) bg = el.getAttribute("bg");
        String col = el.getAttribute("android:textColor");
        if (col.isEmpty()) col = el.getAttribute("color");
        View v;
        if ("LinearLayout".equals(tag) || "col".equals(tag) || "row".equals(tag)) {
            LinearLayout ll = new LinearLayout(ctx);
            String ori = el.getAttribute("android:orientation");
            ll.setOrientation(("horizontal".equalsIgnoreCase(ori) || "row".equals(tag))
                    ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
            org.w3c.dom.NodeList nl = el.getChildNodes();
            for (int i = 0; i < nl.getLength(); i++) {
                if (nl.item(i) instanceof org.w3c.dom.Element) {
                    View cv = inflateXmlElem(ctx, (org.w3c.dom.Element) nl.item(i));
                    if (cv != null) ll.addView(cv);
                }
            }
            v = ll;
        } else if ("Button".equals(tag)) {
            TextView b = new TextView(ctx);
            b.setText(txt.isEmpty() ? "Button" : txt);
            b.setTextColor(parseColor(col, Color.WHITE));
            b.setTypeface(Typeface.DEFAULT_BOLD);
            b.setGravity(Gravity.CENTER);
            b.setPadding(dp(ctx, 14), dp(ctx, 10), dp(ctx, 14), dp(ctx, 10));
            b.setBackground(roundBg(parseColor(bg, 0xFF238636), dp(ctx, 12)));
            v = b;
        } else if ("EditText".equals(tag)) {
            EditText et = new EditText(ctx);
            et.setHint(el.getAttribute("android:hint"));
            et.setText(txt);
            et.setTextColor(parseColor(col, Color.WHITE));
            et.setHintTextColor(0xFF8B949E);
            v = et;
        } else {
            TextView tv = new TextView(ctx);
            tv.setText(txt);
            tv.setTextColor(parseColor(col, 0xFFF0F6FC));
            tv.setPadding(dp(ctx, 4), dp(ctx, 4), dp(ctx, 4), dp(ctx, 4));
            v = tv;
        }
        if (!bg.isEmpty() && !"Button".equals(tag)) v.setBackgroundColor(parseColor(bg, Color.TRANSPARENT));
        return v;
    }

    public static class PxVideoView extends FrameLayout {
        private final android.widget.VideoView vv;
        private volatile MediaPlayer mp;
        private volatile boolean prepared = false, looping = false, muted = false;
        private volatile float speed = 1.0f;
        private volatile long cachedDurMs = 0L;

        public PxVideoView(Context ctx) {
            super(ctx);
            setBackgroundColor(Color.BLACK);
            vv = new android.widget.VideoView(ctx);
            LayoutParams lp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            lp.gravity = Gravity.CENTER;
            addView(vv, lp);
            vv.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                @Override public void onPrepared(MediaPlayer p) {
                    mp = p; prepared = true;
                    try {
                        cachedDurMs = (long) p.getDuration();
                        p.setLooping(looping);
                        p.setVolume(muted ? 0f : 1f, muted ? 0f : 1f);
                    } catch (Throwable ignored) {}
                    vv.start();
                    applySpeed(p, speed);
                }
            });
            vv.setOnErrorListener(new MediaPlayer.OnErrorListener() {
                @Override public boolean onError(MediaPlayer p, int w, int e) { prepared = false; return true; }
            });
        }

        public void play(final String src) {
            if (src == null || src.trim().isEmpty()) return;
            final String s = src.trim();
            post(new Runnable() {
                @Override public void run() {
                    prepared = false; mp = null; cachedDurMs = 0L;
                    try {
                        vv.stopPlayback();
                        if (s.startsWith("content://") || s.startsWith("http://") || s.startsWith("https://") || s.startsWith("file://"))
                            vv.setVideoURI(Uri.parse(s));
                        else vv.setVideoPath(s);
                        vv.requestFocus(); vv.start();
                    } catch (Throwable ignored) {}
                }
            });
        }

        public boolean pauseVideo() { post(new Runnable() { @Override public void run() { try { if (vv.isPlaying()) vv.pause(); } catch (Throwable ignored) {} } }); return true; }
        public boolean resumeVideo() { post(new Runnable() { @Override public void run() { try { vv.start(); if (mp != null && prepared) applySpeed(mp, speed); } catch (Throwable ignored) {} } }); return true; }
        public boolean stopVideo() { prepared = false; mp = null; post(new Runnable() { @Override public void run() { try { vv.stopPlayback(); } catch (Throwable ignored) {} } }); return true; }
        public boolean seekToMs(final long ms) { post(new Runnable() { @Override public void run() { try { if (prepared) vv.seekTo((int) Math.max(0L, ms)); } catch (Throwable ignored) {} } }); return true; }
        public boolean setSpeed(double r) {
            final float c = (float) Math.max(0.25, Math.min(4.0, r)); speed = c;
            post(new Runnable() { @Override public void run() { if (mp != null && prepared) applySpeed(mp, c); } });
            return Build.VERSION.SDK_INT >= 23;
        }
        public boolean setLooping(final boolean on) { looping = on; post(new Runnable() { @Override public void run() { if (mp != null && prepared) try { mp.setLooping(on); } catch (Throwable ignored) {} } }); return true; }
        public boolean setMuted(final boolean on) { muted = on; post(new Runnable() { @Override public void run() { if (mp != null && prepared) try { mp.setVolume(on ? 0f : 1f, on ? 0f : 1f); } catch (Throwable ignored) {} } }); return true; }
        public boolean isPlayingNow() { try { return prepared && vv.isPlaying(); } catch (Throwable t) { return false; } }
        public long getPosMs() { try { return prepared ? (long) vv.getCurrentPosition() : 0L; } catch (Throwable t) { return 0L; } }
        public long getDurationMs() { try { if (prepared) { int d = vv.getDuration(); if (d > 0) cachedDurMs = d; } } catch (Throwable ignored) {} return cachedDurMs; }
        public void release() { stopVideo(); }

        private void applySpeed(MediaPlayer p, float s) {
            if (Build.VERSION.SDK_INT < 23 || p == null) return;
            try { if (Math.abs(s - 1.0f) >= 0.01f || p.isPlaying()) p.setPlaybackParams(p.getPlaybackParams().setSpeed(s)); } catch (Throwable ignored) {}
        }
    }

    public static class PxCanvasView extends View {
        public interface OnCanvasTouchListener { void onTouch(long xDp, long yDp, boolean down); }
        private static final class Cmd {
            final int t; final float a, b, c, d, sw; final int col; final String txt;
            Cmd(int t, float a, float b, float c, float d, float sw, int col, String txt) {
                this.t = t; this.a = a; this.b = b; this.c = c; this.d = d; this.sw = sw; this.col = col; this.txt = txt;
            }
        }

        private final float den;
        private final Paint fp = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint sp = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rf = new RectF();
        private final Path clip = new Path();
        private final List<Cmd> cmds = new ArrayList<Cmd>();
        private volatile int bg = 0xFF0D1117;
        private volatile float rad = 16f;
        private volatile long lx = 0L, ly = 0L;
        private volatile boolean down = false;
        private OnCanvasTouchListener listener;

        public PxCanvasView(Context ctx) {
            super(ctx); den = ctx.getResources().getDisplayMetrics().density;
            fp.setStyle(Paint.Style.FILL);
            sp.setStyle(Paint.Style.STROKE); sp.setStrokeCap(Paint.Cap.ROUND); sp.setStrokeJoin(Paint.Join.ROUND);
            tp.setStyle(Paint.Style.FILL); tp.setTypeface(Typeface.DEFAULT_BOLD);
        }

        public void setCanvasBackground(int c) { bg = c; postInvalidate(); }
        public void setCornerRadiusDp(float r) { rad = Math.max(0f, r); postInvalidate(); }
        public void setOnCanvasTouchListener(OnCanvasTouchListener l) { listener = l; }
        public void clearCanvas() { synchronized (cmds) { cmds.clear(); } postInvalidate(); }
        public void clearCanvas(int c) { bg = c; clearCanvas(); }
        public void drawRectDp(float x, float y, float w, float h, int c) { add(new Cmd(1, x, y, w, h, 0f, c, null)); }
        public void drawCircleDp(float x, float y, float r, int c) { add(new Cmd(2, x, y, r, 0f, 0f, c, null)); }
        public void drawLineDp(float x1, float y1, float x2, float y2, float w, int c) { add(new Cmd(3, x1, y1, x2, y2, Math.max(1f, w), c, null)); }
        public void drawTextDp(String s, float x, float y, float sz, int c) { add(new Cmd(4, x, y, Math.max(8f, sz), 0f, 0f, c, s == null ? "" : s)); }
        public long getWidthDp() { return Math.round(getWidth() / den); }
        public long getHeightDp() { return Math.round(getHeight() / den); }
        public long getLastTouchXDp() { return lx; }
        public long getLastTouchYDp() { return ly; }
        public boolean isTouching() { return down; }

        private void add(Cmd c) { synchronized (cmds) { if (cmds.size() >= 3000) cmds.remove(0); cmds.add(c); } postInvalidate(); }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth(), h = getHeight(); if (w <= 0f || h <= 0f) return;
            rf.set(0f, 0f, w, h); canvas.save();
            if (rad > 0f) { clip.reset(); clip.addRoundRect(rf, rad * den, rad * den, Path.Direction.CW); canvas.clipPath(clip); }
            fp.setColor(bg); canvas.drawRect(rf, fp);
            synchronized (cmds) {
                for (int i = 0; i < cmds.size(); i++) {
                    Cmd m = cmds.get(i);
                    if (m.t == 1) { fp.setColor(m.col); canvas.drawRect(m.a * den, m.b * den, (m.a + m.c) * den, (m.b + m.d) * den, fp); }
                    else if (m.t == 2) { fp.setColor(m.col); canvas.drawCircle(m.a * den, m.b * den, m.c * den, fp); }
                    else if (m.t == 3) { sp.setColor(m.col); sp.setStrokeWidth(m.sw * den); canvas.drawLine(m.a * den, m.b * den, m.c * den, m.d * den, sp); }
                    else if (m.t == 4) { tp.setColor(m.col); tp.setTextSize(m.c * den); canvas.drawText(m.txt, m.a * den, m.b * den, tp); }
                }
            }
            canvas.restore();
        }

        @Override public boolean performClick() { return super.performClick(); }
        @Override public boolean onTouchEvent(MotionEvent e) {
            int a = e.getActionMasked(); lx = Math.round(e.getX() / den); ly = Math.round(e.getY() / den);
            if (a == MotionEvent.ACTION_DOWN) { down = true; ViewParent p = getParent(); if (p != null) p.requestDisallowInterceptTouchEvent(true); if (listener != null) listener.onTouch(lx, ly, true); performClick(); return true; }
            if (a == MotionEvent.ACTION_MOVE) { down = true; if (listener != null) listener.onTouch(lx, ly, true); return true; }
            if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) { down = false; ViewParent p = getParent(); if (p != null) p.requestDisallowInterceptTouchEvent(false); if (listener != null) listener.onTouch(lx, ly, false); return true; }
            return super.onTouchEvent(e);
        }
    }

    public static class PxIconView extends View {
        private final float den;
        private final Paint sp = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fp = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final RectF rf = new RectF();
        private volatile String iconName = "star";
        private volatile int iconColor = Color.WHITE;
        private volatile File projectDir;
        private volatile Bitmap vectorBmp;

        public PxIconView(Context ctx) {
            super(ctx); den = ctx.getResources().getDisplayMetrics().density;
            sp.setStyle(Paint.Style.STROKE); sp.setStrokeCap(Paint.Cap.ROUND); sp.setStrokeJoin(Paint.Join.ROUND); sp.setStrokeWidth(2.0f);
            fp.setStyle(Paint.Style.FILL);
        }

        public void setProjectDir(File dir) { this.projectDir = dir; refreshVectorBmp(); postInvalidate(); }
        public void setIcon(String name) { iconName = (name == null || name.trim().isEmpty()) ? "star" : name.trim(); refreshVectorBmp(); postInvalidate(); }
        public String getIcon() { return iconName; }
        public void setIconColor(int col) { iconColor = col; postInvalidate(); }

        private void refreshVectorBmp() {
            vectorBmp = null;
            String n = iconName;
            if (n == null || (!n.endsWith(".xml") && !n.startsWith("<"))) return;
            try {
                String xml = n.startsWith("<") ? n : readIconXml(n);
                if (xml != null && xml.trim().startsWith("<")) {
                    vectorBmp = PxApkPacker.renderVectorXmlToBitmap(xml, Math.max(64, Math.round(48f * den)));
                }
            } catch (Throwable ignored) {}
        }

        private String readIconXml(String path) {
            try {
                File f = new File(path);
                if (!f.isFile() && projectDir != null) {
                    File[] cands = { new File(projectDir, path), new File(projectDir, "vector/" + path),
                            new File(projectDir, "assets/vector/" + path), new File(projectDir, "assets/" + path) };
                    for (File c : cands) if (c.isFile()) { f = c; break; }
                }
                if (f.isFile()) {
                    FileInputStream fis = new FileInputStream(f);
                    ByteArrayOutputStream bos = new ByteArrayOutputStream();
                    byte[] buf = new byte[4096]; int r;
                    while ((r = fis.read(buf)) != -1) bos.write(buf, 0, r);
                    fis.close();
                    return new String(bos.toByteArray(), "UTF-8");
                }
                String[] aPaths = { path, "vector/" + path };
                for (String ap : aPaths) {
                    try {
                        InputStream is = getContext().getAssets().open(ap);
                        ByteArrayOutputStream bos = new ByteArrayOutputStream();
                        byte[] buf = new byte[4096]; int r;
                        while ((r = is.read(buf)) != -1) bos.write(buf, 0, r);
                        is.close();
                        return new String(bos.toByteArray(), "UTF-8");
                    } catch (Throwable ignored) {}
                }
            } catch (Throwable ignored) {}
            return null;
        }

        @Override protected void onMeasure(int wms, int hms) {
            int def = Math.round(40f * den);
            setMeasuredDimension(resolveSize(def, wms), resolveSize(def, hms));
        }

        @Override protected void onDraw(Canvas c) {
            super.onDraw(c);
            int aw = getWidth() - getPaddingLeft() - getPaddingRight();
            int ah = getHeight() - getPaddingTop() - getPaddingBottom();
            if (aw <= 0 || ah <= 0) return;
            Bitmap vb = vectorBmp;
            if (vb != null && !vb.isRecycled()) {
                int szI = Math.min(aw, ah);
                int lx = getPaddingLeft() + (aw - szI) / 2;
                int ly = getPaddingTop() + (ah - szI) / 2;
                c.drawBitmap(vb, null, new Rect(lx, ly, lx + szI, ly + szI), null);
                return;
            }
            float sz = Math.min(aw, ah);
            sp.setColor(iconColor); fp.setColor(iconColor);
            c.save();
            c.translate(getPaddingLeft() + (aw - sz) * 0.5f, getPaddingTop() + (ah - sz) * 0.5f);
            c.scale(sz / 24f, sz / 24f);
            String k = iconName.toLowerCase(Locale.US);
            path.reset();
            if ("play".equals(k)) { path.moveTo(7f, 4.5f); path.lineTo(19.5f, 12f); path.lineTo(7f, 19.5f); path.close(); c.drawPath(path, fp); }
            else if ("pause".equals(k)) { rf.set(6f, 4.5f, 10.2f, 19.5f); c.drawRoundRect(rf, 1.2f, 1.2f, fp); rf.set(13.8f, 4.5f, 18f, 19.5f); c.drawRoundRect(rf, 1.2f, 1.2f, fp); }
            else if ("stop".equals(k)) { rf.set(5.5f, 5.5f, 18.5f, 18.5f); c.drawRoundRect(rf, 2f, 2f, fp); }
            else if ("add".equals(k) || "plus".equals(k) || "fab".equals(k)) { c.drawLine(12f, 5f, 12f, 19f, sp); c.drawLine(5f, 12f, 19f, 12f, sp); }
            else if ("close".equals(k) || "x".equals(k)) { c.drawLine(6f, 6f, 18f, 18f, sp); c.drawLine(18f, 6f, 6f, 18f, sp); }
            else if ("back".equals(k)) { c.drawLine(19f, 12f, 5.5f, 12f, sp); path.moveTo(11.5f, 6f); path.lineTo(5.5f, 12f); path.lineTo(11.5f, 18f); c.drawPath(path, sp); }
            else if ("menu".equals(k)) { c.drawLine(4f, 6.5f, 20f, 6.5f, sp); c.drawLine(4f, 12f, 20f, 12f, sp); c.drawLine(4f, 17.5f, 20f, 17.5f, sp); }
            else if ("search".equals(k)) { c.drawCircle(10.5f, 10.5f, 6.2f, sp); c.drawLine(15.2f, 15.2f, 20f, 20f, sp); }
            else if ("check".equals(k) || "done".equals(k)) { path.moveTo(4.5f, 12.5f); path.lineTo(9.8f, 17.8f); path.lineTo(19.5f, 6.8f); c.drawPath(path, sp); }
            else if ("home".equals(k)) { path.moveTo(3.5f, 11.2f); path.lineTo(12f, 4f); path.lineTo(20.5f, 11.2f); c.drawPath(path, sp); path.reset(); path.moveTo(6f, 10f); path.lineTo(6f, 19.5f); path.lineTo(18f, 19.5f); path.lineTo(18f, 10f); c.drawPath(path, sp); }
            else if ("settings".equals(k) || "gear".equals(k)) { c.drawCircle(12f, 12f, 3.2f, sp); c.drawCircle(12f, 12f, 7.2f, sp); }
            else if ("send".equals(k) || "share".equals(k)) { path.moveTo(3.5f, 11.5f); path.lineTo(20.5f, 4.5f); path.lineTo(13.5f, 20.5f); path.lineTo(11f, 13.5f); path.close(); c.drawPath(path, sp); }
            else if ("heart".equals(k) || "heart_filled".equals(k)) { path.moveTo(12f, 20.2f); path.cubicTo(4.5f, 15.2f, 3f, 9.8f, 5.5f, 6.5f); path.cubicTo(7.4f, 4.2f, 10.6f, 4.6f, 12f, 7.2f); path.cubicTo(13.4f, 4.6f, 16.6f, 4.2f, 18.5f, 6.5f); path.cubicTo(21f, 9.8f, 19.5f, 15.2f, 12f, 20.2f); path.close(); c.drawPath(path, "heart_filled".equals(k) ? fp : sp); }
            else if ("comment".equals(k) || "chat".equals(k)) { path.moveTo(4.5f, 5.5f); path.lineTo(19.5f, 5.5f); path.lineTo(19.5f, 16f); path.lineTo(10f, 16f); path.lineTo(5.5f, 20f); path.lineTo(5.5f, 16f); path.lineTo(4.5f, 16f); path.close(); c.drawPath(path, sp); }
            else if ("bookmark".equals(k) || "bookmark_filled".equals(k)) { path.moveTo(6f, 4f); path.lineTo(18f, 4f); path.lineTo(18f, 20f); path.lineTo(12f, 15.5f); path.lineTo(6f, 20f); path.close(); c.drawPath(path, "bookmark_filled".equals(k) ? fp : sp); }
            else if ("user".equals(k) || "profile".equals(k)) { c.drawCircle(12f, 8f, 3.8f, sp); path.moveTo(5f, 19.5f); path.quadTo(12f, 13.5f, 19f, 19.5f); c.drawPath(path, sp); }
            else if ("bell".equals(k) || "notify".equals(k)) { path.moveTo(12f, 21f); path.quadTo(14f, 21f, 14f, 19f); path.lineTo(10f, 19f); path.quadTo(10f, 21f, 12f, 21f); c.drawPath(path, fp); path.reset(); path.moveTo(12f, 4f); path.cubicTo(8f, 4f, 7f, 7f, 7f, 10f); path.lineTo(5f, 17f); path.lineTo(19f, 17f); path.lineTo(17f, 10f); path.cubicTo(17f, 7f, 16f, 4f, 12f, 4f); path.close(); c.drawPath(path, sp); }
            else if ("mic".equals(k)) { rf.set(9f, 3f, 15f, 13f); c.drawRoundRect(rf, 3f, 3f, sp); path.moveTo(6f, 12f); path.quadTo(6f, 18f, 12f, 18f); path.quadTo(18f, 18f, 18f, 12f); c.drawPath(path, sp); c.drawLine(12f, 18f, 12f, 21f, sp); c.drawLine(9f, 21f, 15f, 21f, sp); }
            else if ("camera".equals(k)) { rf.set(4f, 7f, 20f, 19f); c.drawRoundRect(rf, 2f, 2f, sp); path.moveTo(8f, 7f); path.lineTo(10f, 4f); path.lineTo(14f, 4f); path.lineTo(16f, 7f); c.drawPath(path, sp); c.drawCircle(12f, 13f, 3f, sp); }
            else if ("lock".equals(k)) { rf.set(6f, 10f, 18f, 20f); c.drawRoundRect(rf, 2f, 2f, sp); path.moveTo(8f, 10f); path.lineTo(8f, 7f); path.quadTo(12f, 2f, 16f, 7f); path.lineTo(16f, 10f); c.drawPath(path, sp); c.drawCircle(12f, 15f, 1f, fp); }
            else if ("trash".equals(k) || "delete".equals(k)) { c.drawLine(4f, 6f, 20f, 6f, sp); path.moveTo(8f, 6f); path.lineTo(8f, 4f); path.lineTo(16f, 4f); path.lineTo(16f, 6f); c.drawPath(path, sp); path.reset(); path.moveTo(6f, 6f); path.lineTo(7f, 19f); path.quadTo(7.5f, 21f, 12f, 21f); path.quadTo(16.5f, 21f, 17f, 19f); path.lineTo(18f, 6f); c.drawPath(path, sp); }
            else if ("edit".equals(k) || "pencil".equals(k)) { path.moveTo(14f, 4f); path.lineTo(20f, 10f); path.lineTo(9f, 21f); path.lineTo(3f, 21f); path.lineTo(3f, 15f); path.close(); c.drawPath(path, sp); c.drawLine(12f, 6f, 18f, 12f, sp); }
            else { path.moveTo(12f, 3.5f); path.lineTo(14.6f, 9f); path.lineTo(20.5f, 9.8f); path.lineTo(16.2f, 14f); path.lineTo(17.2f, 20f); path.lineTo(12f, 17f); path.lineTo(6.8f, 20f); path.lineTo(7.8f, 14f); path.lineTo(3.5f, 9.8f); path.lineTo(9.4f, 9f); path.close(); c.drawPath(path, sp); }
            c.restore();
        }
    }
}