package com.primx.px.codegen.rt;

final class PxRtLangPart2 {
    private PxRtLangPart2() {}

    static void append(StringBuilder s) {

        s.append("            else if (\"heart\".equals(k) || \"heart_filled\".equals(k)) { p.moveTo(12f, 20.2f); p.cubicTo(4.5f, 15.2f, 3f, 9.8f, 5.5f, 6.5f); p.cubicTo(7.4f, 4.2f, 10.6f, 4.6f, 12f, 7.2f); p.cubicTo(13.4f, 4.6f, 16.6f, 4.2f, 18.5f, 6.5f); p.cubicTo(21f, 9.8f, 19.5f, 15.2f, 12f, 20.2f); p.close(); c.drawPath(p, \"heart_filled\".equals(k) ? fp : sp); }\n");
        s.append("            else if (\"comment\".equals(k) || \"chat\".equals(k)) { p.moveTo(4.5f, 5.5f); p.lineTo(19.5f, 5.5f); p.lineTo(19.5f, 16f); p.lineTo(10f, 16f); p.lineTo(5.5f, 20f); p.lineTo(5.5f, 16f); p.lineTo(4.5f, 16f); p.close(); c.drawPath(p, sp); }\n");
        s.append("            else if (\"bookmark\".equals(k) || \"bookmark_filled\".equals(k)) { p.moveTo(6f, 4f); p.lineTo(18f, 4f); p.lineTo(18f, 20f); p.lineTo(12f, 15.5f); p.lineTo(6f, 20f); p.close(); c.drawPath(p, \"bookmark_filled\".equals(k) ? fp : sp); }\n");
        s.append("            else if (\"user\".equals(k) || \"profile\".equals(k)) { c.drawCircle(12f, 8f, 3.8f, sp); p.moveTo(5f, 19.5f); p.quadTo(12f, 13.5f, 19f, 19.5f); c.drawPath(p, sp); }\n");
        s.append("            else if (\"bell\".equals(k) || \"notify\".equals(k)) { p.moveTo(12f, 21f); p.quadTo(14f, 21f, 14f, 19f); p.lineTo(10f, 19f); p.quadTo(10f, 21f, 12f, 21f); c.drawPath(p, fp); p.reset(); p.moveTo(12f, 4f); p.cubicTo(8f, 4f, 7f, 7f, 7f, 10f); p.lineTo(5f, 17f); p.lineTo(19f, 17f); p.lineTo(17f, 10f); p.cubicTo(17f, 7f, 16f, 4f, 12f, 4f); p.close(); c.drawPath(p, sp); }\n");
        s.append("            else if (\"mic\".equals(k)) { rf.set(9f, 3f, 15f, 13f); c.drawRoundRect(rf, 3f, 3f, sp); p.moveTo(6f, 12f); p.quadTo(6f, 18f, 12f, 18f); p.quadTo(18f, 18f, 18f, 12f); c.drawPath(p, sp); c.drawLine(12f, 18f, 12f, 21f, sp); c.drawLine(9f, 21f, 15f, 21f, sp); }\n");
        s.append("            else if (\"camera\".equals(k)) { rf.set(4f, 7f, 20f, 19f); c.drawRoundRect(rf, 2f, 2f, sp); p.moveTo(8f, 7f); p.lineTo(10f, 4f); p.lineTo(14f, 4f); p.lineTo(16f, 7f); c.drawPath(p, sp); c.drawCircle(12f, 13f, 3f, sp); }\n");
        s.append("            else if (\"lock\".equals(k)) { rf.set(6f, 10f, 18f, 20f); c.drawRoundRect(rf, 2f, 2f, sp); p.moveTo(8f, 10f); p.lineTo(8f, 7f); p.quadTo(12f, 2f, 16f, 7f); p.lineTo(16f, 10f); c.drawPath(p, sp); c.drawCircle(12f, 15f, 1f, fp); }\n");
        s.append("            else if (\"trash\".equals(k) || \"delete\".equals(k)) { c.drawLine(4f, 6f, 20f, 6f, sp); p.moveTo(8f, 6f); p.lineTo(8f, 4f); p.lineTo(16f, 4f); p.lineTo(16f, 6f); c.drawPath(p, sp); p.reset(); p.moveTo(6f, 6f); p.lineTo(7f, 19f); p.quadTo(7.5f, 21f, 12f, 21f); p.quadTo(16.5f, 21f, 17f, 19f); p.lineTo(18f, 6f); c.drawPath(p, sp); }\n");
        s.append("            else if (\"edit\".equals(k) || \"pencil\".equals(k)) { p.moveTo(14f, 4f); p.lineTo(20f, 10f); p.lineTo(9f, 21f); p.lineTo(3f, 21f); p.lineTo(3f, 15f); p.close(); c.drawPath(p, sp); c.drawLine(12f, 6f, 18f, 12f, sp); }\n");
        s.append("            else { p.moveTo(12f, 3.5f); p.lineTo(14.6f, 9f); p.lineTo(20.5f, 9.8f); p.lineTo(16.2f, 14f); p.lineTo(17.2f, 20f); p.lineTo(12f, 17f); p.lineTo(6.8f, 20f); p.lineTo(7.8f, 14f); p.lineTo(3.5f, 9.8f); p.lineTo(9.4f, 9f); p.close(); c.drawPath(p, sp); }\n");
        s.append("            c.restore();\n        }\n    }\n");
        s.append("    public static final class PxVideoView extends FrameLayout {\n");
        s.append("        private final android.widget.VideoView vv; private volatile MediaPlayer mp; private volatile boolean prep = false, loop = false, mute = false; private volatile float spd = 1f; private volatile long dur = 0L;\n");
        s.append("        public PxVideoView(Context ctx) { super(ctx); setBackgroundColor(Color.BLACK); vv = new android.widget.VideoView(ctx); LayoutParams lp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT); lp.gravity = Gravity.CENTER; addView(vv, lp);\n");
        s.append("            vv.setOnPreparedListener(new MediaPlayer.OnPreparedListener() { @Override public void onPrepared(MediaPlayer p) { mp = p; prep = true; try { dur = p.getDuration(); p.setLooping(loop); p.setVolume(mute ? 0f : 1f, mute ? 0f : 1f); } catch (Throwable ignored) {} vv.start(); applySpd(p, spd); } });\n");
        s.append("            vv.setOnErrorListener(new MediaPlayer.OnErrorListener() { @Override public boolean onError(MediaPlayer p, int w, int e) { prep = false; return true; } }); }\n");
        s.append("        public void play(final String src) { if (src == null || src.trim().isEmpty()) return; final String s0 = src.trim(); post(new Runnable() { @Override public void run() { prep = false; mp = null; dur = 0L; try { vv.stopPlayback(); if (s0.startsWith(\"content://\") || s0.startsWith(\"http://\") || s0.startsWith(\"https://\") || s0.startsWith(\"file://\")) vv.setVideoURI(Uri.parse(s0)); else vv.setVideoPath(s0); vv.requestFocus(); vv.start(); } catch (Throwable ignored) {} } }); }\n");
        s.append("        public boolean pauseVideo() { post(new Runnable() { @Override public void run() { try { if (vv.isPlaying()) vv.pause(); } catch (Throwable ignored) {} } }); return true; }\n");
        s.append("        public boolean resumeVideo() { post(new Runnable() { @Override public void run() { try { vv.start(); if (mp != null && prep) applySpd(mp, spd); } catch (Throwable ignored) {} } }); return true; }\n");
        s.append("        public boolean stopVideo() { prep = false; mp = null; post(new Runnable() { @Override public void run() { try { vv.stopPlayback(); } catch (Throwable ignored) {} } }); return true; }\n");
        s.append("        public boolean seekToMs(final long ms) { post(new Runnable() { @Override public void run() { try { if (prep) vv.seekTo((int) Math.max(0L, ms)); } catch (Throwable ignored) {} } }); return true; }\n");
        s.append("        public boolean setSpeed(double r) { final float c = (float) Math.max(0.25, Math.min(4.0, r)); spd = c; post(new Runnable() { @Override public void run() { if (mp != null && prep) applySpd(mp, c); } }); return Build.VERSION.SDK_INT >= 23; }\n");
        s.append("        public boolean setLooping(final boolean on) { loop = on; post(new Runnable() { @Override public void run() { if (mp != null && prep) try { mp.setLooping(on); } catch (Throwable ignored) {} } }); return true; }\n");
        s.append("        public boolean setMuted(final boolean on) { mute = on; post(new Runnable() { @Override public void run() { if (mp != null && prep) try { mp.setVolume(on ? 0f : 1f, on ? 0f : 1f); } catch (Throwable ignored) {} } }); return true; }\n");
        s.append("        public boolean isPlayingNow() { try { return prep && vv.isPlaying(); } catch (Throwable t) { return false; } }\n");
        s.append("        public long getPosMs() { try { return prep ? (long) vv.getCurrentPosition() : 0L; } catch (Throwable t) { return 0L; } }\n");
        s.append("        public long getDurationMs() { try { if (prep) { int d = vv.getDuration(); if (d > 0) dur = d; } } catch (Throwable ignored) {} return dur; }\n");
        s.append("        public void release() { stopVideo(); }\n");
        s.append("        private void applySpd(MediaPlayer p, float s0) { if (Build.VERSION.SDK_INT >= 23 && p != null) try { if (Math.abs(s0 - 1f) >= 0.01f || p.isPlaying()) p.setPlaybackParams(p.getPlaybackParams().setSpeed(s0)); } catch (Throwable ignored) {} }\n    }\n");
        s.append("    public static final class PxCanvasView extends View {\n");
        s.append("        public interface OnCanvasTouchListener { void onTouch(long xDp, long yDp, boolean down); }\n");
        s.append("        private static final class Cmd { final int t; final float a, b, c, d, sw; final int col; final String txt; Cmd(int t, float a, float b, float c, float d, float sw, int col, String txt) { this.t = t; this.a = a; this.b = b; this.c = c; this.d = d; this.sw = sw; this.col = col; this.txt = txt; } }\n");
        s.append("        private final float den; private final Paint fp = new Paint(Paint.ANTI_ALIAS_FLAG), sp = new Paint(Paint.ANTI_ALIAS_FLAG), tp = new Paint(Paint.ANTI_ALIAS_FLAG); private final RectF rf = new RectF(); private final Path clip = new Path(); private final List<Cmd> cmds = new ArrayList<Cmd>();\n");
        s.append("        private volatile int bg = 0xFF0D1117; private volatile float rad = 16f; private volatile long lx = 0L, ly = 0L; private volatile boolean down = false; private OnCanvasTouchListener lst;\n");
        s.append("        public PxCanvasView(Context ctx) { super(ctx); den = ctx.getResources().getDisplayMetrics().density; fp.setStyle(Paint.Style.FILL); sp.setStyle(Paint.Style.STROKE); sp.setStrokeCap(Paint.Cap.ROUND); sp.setStrokeJoin(Paint.Join.ROUND); tp.setStyle(Paint.Style.FILL); tp.setTypeface(Typeface.DEFAULT_BOLD); }\n");
        s.append("        public void setCanvasBackground(int c) { bg = c; postInvalidate(); }\n");
        s.append("        public void setCornerRadiusDp(float r) { rad = Math.max(0f, r); postInvalidate(); }\n");
        s.append("        public void setOnCanvasTouchListener(OnCanvasTouchListener l) { lst = l; }\n");
        s.append("        public void clearCanvas() { synchronized (cmds) { cmds.clear(); } postInvalidate(); }\n");
        s.append("        public void clearCanvas(int c) { bg = c; clearCanvas(); }\n");
        s.append("        public void drawRectDp(float x, float y, float w, float h, int c) { add(new Cmd(1, x, y, w, h, 0f, c, null)); }\n");
        s.append("        public void drawCircleDp(float x, float y, float r, int c) { add(new Cmd(2, x, y, r, 0f, 0f, c, null)); }\n");
        s.append("        public void drawLineDp(float x1, float y1, float x2, float y2, float w, int c) { add(new Cmd(3, x1, y1, x2, y2, Math.max(1f, w), c, null)); }\n");
        s.append("        public void drawTextDp(String s0, float x, float y, float sz, int c) { add(new Cmd(4, x, y, Math.max(8f, sz), 0f, 0f, c, s0 == null ? \"\" : s0)); }\n");
        s.append("        public long getWidthDp() { return Math.round(getWidth() / den); } public long getHeightDp() { return Math.round(getHeight() / den); }\n");
        s.append("        public long getLastTouchXDp() { return lx; } public long getLastTouchYDp() { return ly; } public boolean isTouching() { return down; }\n");
        s.append("        private void add(Cmd c) { synchronized (cmds) { if (cmds.size() >= 3000) cmds.remove(0); cmds.add(c); } postInvalidate(); }\n");
        s.append("        @Override protected void onDraw(Canvas cv) {\n");
        s.append("            super.onDraw(cv); float w = getWidth(), h = getHeight(); if (w <= 0f || h <= 0f) return; rf.set(0f, 0f, w, h); cv.save();\n");
        s.append("            if (rad > 0f) { clip.reset(); clip.addRoundRect(rf, rad * den, rad * den, Path.Direction.CW); cv.clipPath(clip); }\n");
        s.append("            fp.setColor(bg); cv.drawRect(rf, fp);\n");
        s.append("            synchronized (cmds) { for (int i = 0; i < cmds.size(); i++) { Cmd m = cmds.get(i); if (m.t == 1) { fp.setColor(m.col); cv.drawRect(m.a * den, m.b * den, (m.a + m.c) * den, (m.b + m.d) * den, fp); } else if (m.t == 2) { fp.setColor(m.col); cv.drawCircle(m.a * den, m.b * den, m.c * den, fp); } else if (m.t == 3) { sp.setColor(m.col); sp.setStrokeWidth(m.sw * den); cv.drawLine(m.a * den, m.b * den, m.c * den, m.d * den, sp); } else if (m.t == 4) { tp.setColor(m.col); tp.setTextSize(m.c * den); cv.drawText(m.txt, m.a * den, m.b * den, tp); } } }\n");
        s.append("            cv.restore();\n        }\n");
        s.append("        @Override public boolean performClick() { return super.performClick(); }\n");
        s.append("        @Override public boolean onTouchEvent(MotionEvent e) {\n");
        s.append("            int a = e.getActionMasked(); lx = Math.round(e.getX() / den); ly = Math.round(e.getY() / den);\n");
        s.append("            if (a == MotionEvent.ACTION_DOWN) { down = true; ViewParent p = getParent(); if (p != null) p.requestDisallowInterceptTouchEvent(true); if (lst != null) lst.onTouch(lx, ly, true); performClick(); return true; }\n");
        s.append("            if (a == MotionEvent.ACTION_MOVE) { down = true; if (lst != null) lst.onTouch(lx, ly, true); return true; }\n");
        s.append("            if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) { down = false; ViewParent p = getParent(); if (p != null) p.requestDisallowInterceptTouchEvent(false); if (lst != null) lst.onTouch(lx, ly, false); return true; }\n");
        s.append("            return super.onTouchEvent(e);\n        }\n    }\n");
    }
}
