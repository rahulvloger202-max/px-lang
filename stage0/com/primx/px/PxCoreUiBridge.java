package com.primx.px;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import dalvik.system.DexClassLoader;

import java.io.File;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;

public final class PxCoreUiBridge {

    public interface CallbackBridge {
        void fireDirect(Object fn, Object arg);
        void fireAsync(Object fn, Object arg);
        Object invokeSync(String fnName, Object arg);
        File resolveFile(String raw);
    }

    private interface DlgLauncher<T> { void show(CountDownLatch latch, AtomicReference<T> result); }
    private interface ObjTask { Object run(); }

    private static volatile Handler MAIN = null;
    private static boolean isMainThread() {
        try { return isMainThread(); }
        catch (Throwable ignored) { return true; }
    }
    private static Handler getMain() {
        Handler h = MAIN;
        if (h != null) return h;
        try {
            Looper lp = Looper.getMainLooper();
            if (lp != null) { h = new Handler(lp); MAIN = h; }
        } catch (Throwable ignored) {}
        return h;
    }
    private static void postMain(Runnable r) {
        Handler h = getMain();
        if (h != null) h.post(r); else r.run();
    }
    private static final Object NO_MATCH = new Object();
    private static final List<ClassLoader> extraDexLoaders = new ArrayList<ClassLoader>();
    private static final java.util.Set<String> loadedDexPaths = new java.util.HashSet<String>();

    private final Context context;
    private volatile Dialog activeDialog;

    public PxCoreUiBridge(Context context) {
        this.context = context;
    }

    // ==================== DIALOGS ====================

    public Object dispatchDialog(String m, List<Object> a) {
        if (!(context instanceof Activity)) return null;
        if ("alert".equals(m) && !a.isEmpty()) return Boolean.valueOf(dlgAlert(
                a.size() >= 2 ? PxVm.toStr(a.get(0)) : "Notice",
                a.size() >= 2 ? PxVm.toStr(a.get(1)) : PxVm.toStr(a.get(0)),
                a.size() >= 3 ? PxVm.toStr(a.get(2)) : "OK"));
        if ("confirm".equals(m) && !a.isEmpty()) return Boolean.valueOf(dlgConfirm(
                a.size() >= 2 ? PxVm.toStr(a.get(0)) : "Confirm",
                a.size() >= 2 ? PxVm.toStr(a.get(1)) : PxVm.toStr(a.get(0)),
                a.size() >= 3 ? PxVm.toStr(a.get(2)) : "OK",
                a.size() >= 4 ? PxVm.toStr(a.get(3)) : "Cancel"));
        if ("prompt".equals(m) && !a.isEmpty()) return dlgPrompt(PxVm.toStr(a.get(0)),
                a.size() >= 2 ? PxVm.toStr(a.get(1)) : "", a.size() >= 3 ? PxVm.toStr(a.get(2)) : "");
        if (("menu".equals(m) || "sheet".equals(m)) && a.size() >= 2 && a.get(1) instanceof List) {
            @SuppressWarnings("unchecked") List<Object> items = (List<Object>) a.get(1);
            return dlgMenu(PxVm.toStr(a.get(0)), items, "sheet".equals(m));
        }
        if ("loading".equals(m)) return Boolean.valueOf(dlgLoading(a.isEmpty() ? "Loading..." : PxVm.toStr(a.get(0))));
        if ("close".equals(m)) return Boolean.valueOf(dlgClose());
        return null;
    }

    private boolean dlgAlert(final String title, final String msg, String okLbl) {
        final String okTxt = (okLbl == null || okLbl.trim().isEmpty()) ? "OK" : okLbl.trim();
        return dlgBlocking(Boolean.FALSE, new DlgLauncher<Boolean>() {
            @Override public void show(final CountDownLatch l, final AtomicReference<Boolean> r) {
                final Dialog d = dlgBase(); LinearLayout c = dlgCard(false); dlgHeader(c, title, msg);
                LinearLayout row = dlgBtnRow();
                TextView ok = dlgBtn(okTxt, 0xFF238636, Color.WHITE);
                ok.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { r.set(Boolean.TRUE); d.dismiss(); } });
                row.addView(ok); c.addView(row);
                d.setOnDismissListener(new android.content.DialogInterface.OnDismissListener() { @Override public void onDismiss(android.content.DialogInterface di) { l.countDown(); } });
                dlgShow(d, c, false);
            }
        });
    }

    private boolean dlgConfirm(final String title, final String msg, String okLbl, String cancelLbl) {
        final String okTxt = (okLbl == null || okLbl.trim().isEmpty()) ? "Confirm" : okLbl.trim();
        final String cTxt = (cancelLbl == null || cancelLbl.trim().isEmpty()) ? "Cancel" : cancelLbl.trim();
        return dlgBlocking(Boolean.FALSE, new DlgLauncher<Boolean>() {
            @Override public void show(final CountDownLatch l, final AtomicReference<Boolean> r) {
                final Dialog d = dlgBase(); LinearLayout c = dlgCard(false); dlgHeader(c, title, msg);
                LinearLayout row = dlgBtnRow();
                TextView cn = dlgBtn(cTxt, 0xFF21262D, 0xFFC9D1D9);
                cn.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { r.set(Boolean.FALSE); d.dismiss(); } });
                TextView ok = dlgBtn(okTxt, 0xFF1F6FEB, Color.WHITE);
                ((LinearLayout.LayoutParams) ok.getLayoutParams()).leftMargin = dp(10);
                ok.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { r.set(Boolean.TRUE); d.dismiss(); } });
                row.addView(cn); row.addView(ok); c.addView(row);
                d.setOnDismissListener(new android.content.DialogInterface.OnDismissListener() { @Override public void onDismiss(android.content.DialogInterface di) { l.countDown(); } });
                dlgShow(d, c, false);
            }
        });
    }

    private String dlgPrompt(final String title, final String hint, final String def) {
        return dlgBlocking("", new DlgLauncher<String>() {
            @Override public void show(final CountDownLatch l, final AtomicReference<String> r) {
                final Dialog d = dlgBase(); LinearLayout c = dlgCard(false); dlgHeader(c, title, null);
                final EditText in = new EditText(context);
                in.setHint(hint == null ? "" : hint); in.setText(def == null ? "" : def);
                in.setSelection(in.getText().length()); in.setSingleLine(true);
                in.setTextColor(Color.WHITE); in.setHintTextColor(0xFF8B949E);
                in.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
                in.setPadding(dp(14), dp(12), dp(14), dp(12));
                in.setBackground(dlgRoundBg(0xFF0D1117, dp(12), dp(1), 0xFF30363D));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.bottomMargin = dp(16); c.addView(in, lp);
                LinearLayout row = dlgBtnRow();
                TextView cn = dlgBtn("Cancel", 0xFF21262D, 0xFFC9D1D9);
                cn.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { r.set(""); d.dismiss(); } });
                TextView ok = dlgBtn("OK", 0xFF238636, Color.WHITE);
                ((LinearLayout.LayoutParams) ok.getLayoutParams()).leftMargin = dp(10);
                ok.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { CharSequence cs = in.getText(); r.set(cs == null ? "" : cs.toString()); d.dismiss(); } });
                row.addView(cn); row.addView(ok); c.addView(row);
                d.setOnDismissListener(new android.content.DialogInterface.OnDismissListener() { @Override public void onDismiss(android.content.DialogInterface di) { l.countDown(); } });
                dlgShow(d, c, false);
            }
        });
    }

    private String dlgMenu(final String title, final List<Object> items, final boolean sheet) {
        if (items == null || items.isEmpty()) return "";
        return dlgBlocking("", new DlgLauncher<String>() {
            @Override public void show(final CountDownLatch l, final AtomicReference<String> r) {
                final Dialog d = dlgBase(); LinearLayout c = dlgCard(sheet);
                if (sheet) {
                    View h = new View(context); h.setBackground(dlgRoundBg(0xFF484F58, dp(3), 0, 0));
                    LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(dp(40), dp(4));
                    hlp.gravity = Gravity.CENTER_HORIZONTAL; hlp.bottomMargin = dp(14); c.addView(h, hlp);
                }
                dlgHeader(c, title, null);
                ScrollView sv = new ScrollView(context); sv.setVerticalScrollBarEnabled(false);
                LinearLayout lb = new LinearLayout(context); lb.setOrientation(LinearLayout.VERTICAL);
                for (int i = 0; i < items.size(); i++) {
                    final String lbl = PxVm.toStr(items.get(i));
                    TextView rw = new TextView(context); rw.setText(lbl); rw.setTextColor(0xFFF0F6FC);
                    rw.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f); rw.setSingleLine(true); rw.setEllipsize(TextUtils.TruncateAt.END);
                    rw.setPadding(dp(14), dp(13), dp(14), dp(13));
                    rw.setBackground(dlgRoundBg(0xFF21262D, dp(12), dp(1), 0xFF30363D));
                    LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    rlp.bottomMargin = dp(8);
                    rw.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { r.set(lbl); d.dismiss(); } });
                    lb.addView(rw, rlp);
                }
                sv.addView(lb, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                c.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                d.setOnDismissListener(new android.content.DialogInterface.OnDismissListener() { @Override public void onDismiss(android.content.DialogInterface di) { l.countDown(); } });
                dlgShow(d, c, sheet);
            }
        });
    }

    private boolean dlgLoading(final String msg) {
        postMain(new Runnable() {
            @Override public void run() {
                dlgCloseNow();
                try {
                    Dialog d = dlgBase(); d.setCancelable(false);
                    LinearLayout c = dlgCard(false);
                    LinearLayout rw = new LinearLayout(context); rw.setOrientation(LinearLayout.HORIZONTAL); rw.setGravity(Gravity.CENTER_VERTICAL);
                    ProgressBar pb = new ProgressBar(context);
                    LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(dp(28), dp(28)); plp.rightMargin = dp(14);
                    rw.addView(pb, plp);
                    TextView tv = new TextView(context); tv.setText(msg); tv.setTextColor(0xFFF0F6FC); tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
                    rw.addView(tv); c.addView(rw); dlgShow(d, c, false);
                } catch (Throwable ignored) {}
            }
        });
        return true;
    }

    public void showPermissionSheet(final List<String> missing,
                                    final Runnable onAllow,
                                    final Runnable onSettings) {
        if (!(context instanceof Activity) || missing == null || missing.isEmpty()) return;
        postMain(new Runnable() {
            @Override public void run() {
                dlgCloseNow();
                try {
                    final Dialog d = dlgBase();
                    LinearLayout c = dlgCard(true);
                    View h = new View(context);
                    h.setBackground(dlgRoundBg(0xFF484F58, dp(3), 0, 0));
                    LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(dp(40), dp(4));
                    hlp.gravity = Gravity.CENTER_HORIZONTAL;
                    hlp.bottomMargin = dp(14);
                    c.addView(h, hlp);
                    dlgHeader(c, "Permissions Required", "Is app ko sahi se chalne ke liye ye permissions chahiye:");
                    ScrollView sv = new ScrollView(context);
                    sv.setVerticalScrollBarEnabled(false);
                    LinearLayout lb = new LinearLayout(context);
                    lb.setOrientation(LinearLayout.VERTICAL);
                    for (int i = 0; i < missing.size(); i++) {
                        String p = missing.get(i);
                        int dot = p.lastIndexOf('.');
                        String shortName = (dot >= 0 ? p.substring(dot + 1) : p).replace('_', ' ');
                        TextView rw = new TextView(context);
                        rw.setText("• " + shortName);
                        rw.setTextColor(0xFFF0F6FC);
                        rw.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
                        rw.setPadding(dp(14), dp(11), dp(14), dp(11));
                        rw.setBackground(dlgRoundBg(0xFF21262D, dp(12), dp(1), 0xFF30363D));
                        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                        rlp.bottomMargin = dp(8);
                        lb.addView(rw, rlp);
                    }
                    sv.addView(lb, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                    LinearLayout.LayoutParams svLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    svLp.bottomMargin = dp(14);
                    c.addView(sv, svLp);
                    LinearLayout row = dlgBtnRow();
                    TextView btnLater = dlgBtn("Later", 0xFF21262D, 0xFFC9D1D9);
                    btnLater.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { d.dismiss(); } });
                    TextView btnSet = dlgBtn("Settings", 0xFF30363D, 0xFFF0F6FC);
                    ((LinearLayout.LayoutParams) btnSet.getLayoutParams()).leftMargin = dp(8);
                    btnSet.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { d.dismiss(); if (onSettings != null) onSettings.run(); } });
                    TextView btnOk = dlgBtn("Allow", 0xFF238636, Color.WHITE);
                    ((LinearLayout.LayoutParams) btnOk.getLayoutParams()).leftMargin = dp(8);
                    btnOk.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { d.dismiss(); if (onAllow != null) onAllow.run(); } });
                    row.addView(btnLater);
                    row.addView(btnSet);
                    row.addView(btnOk);
                    c.addView(row);
                    dlgShow(d, c, true);
                } catch (Throwable ignored) {}
            }
        });
    }

    @SuppressWarnings("deprecation")
    public static final class PxPickerFragment extends android.app.Fragment {
        private Intent pendingIntent;
        private int pendingCode;
        private CountDownLatch latch;
        private AtomicReference<String> result;

        void startPick(Intent intent, int code, CountDownLatch l, AtomicReference<String> r) {
            this.pendingIntent = intent;
            this.pendingCode = code;
            this.latch = l;
            this.result = r;
            try { startActivityForResult(intent, code); } catch (Throwable t) { finishPick(""); }
        }

        @Override public void onActivityResult(int req, int res, Intent data) {
            super.onActivityResult(req, res, data);
            if (req != pendingCode) return;
            String outPath = "";
            try {
                Activity act = getActivity();
                if (res == Activity.RESULT_OK && data != null && act != null) {
                    if (req == 9203 && data.getExtras() != null && data.getExtras().get("data") instanceof Bitmap) {
                        Bitmap bm = (Bitmap) data.getExtras().get("data");
                        File out = new File(act.getCacheDir(), "px_photo_" + System.currentTimeMillis() + ".jpg");
                        FileOutputStream fos = new FileOutputStream(out);
                        bm.compress(Bitmap.CompressFormat.JPEG, 92, fos);
                        fos.flush(); fos.close();
                        outPath = out.getAbsolutePath();
                    } else if (data.getData() != null) {
                        Uri u = data.getData();
                        String ext = (req == 9202) ? ".jpg" : ".bin";
                        String seg = u.getLastPathSegment();
                        if (seg != null && seg.contains(".")) {
                            String sExt = seg.substring(seg.lastIndexOf('.')).replaceAll("[^a-zA-Z0-9.]", "");
                            if (sExt.length() <= 8) ext = sExt;
                        }
                        File out = new File(act.getCacheDir(), "px_pick_" + System.currentTimeMillis() + ext);
                        InputStream is = act.getContentResolver().openInputStream(u);
                        if (is != null) {
                            FileOutputStream fos = new FileOutputStream(out);
                            byte[] buf = new byte[8192]; int n;
                            while ((n = is.read(buf)) > 0) fos.write(buf, 0, n);
                            fos.flush(); fos.close(); is.close();
                            outPath = out.getAbsolutePath();
                        }
                    }
                }
            } catch (Throwable ignored) {}
            finishPick(outPath);
        }

        private void finishPick(String path) {
            if (result != null) result.set(path == null ? "" : path);
            if (latch != null) latch.countDown();
            try {
                Activity act = getActivity();
                if (act != null) act.getFragmentManager().beginTransaction().remove(this).commitAllowingStateLoss();
            } catch (Throwable ignored) {}
        }
    }

    @SuppressWarnings("deprecation")
    public String pickFromActivity(final String mode, final String mime) {
        if (!(context instanceof Activity) || isMainThread()) return "";
        final CountDownLatch latch = new CountDownLatch(1);
        final AtomicReference<String> res = new AtomicReference<String>("");
        postMain(new Runnable() {
            @Override public void run() {
                try {
                    Activity act = (Activity) context;
                    PxPickerFragment f = new PxPickerFragment();
                    act.getFragmentManager().beginTransaction().add(f, "px_pick_" + System.nanoTime()).commitAllowingStateLoss();
                    act.getFragmentManager().executePendingTransactions();
                    Intent it; int code;
                    if ("photo".equals(mode)) {
                        it = new Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE);
                        code = 9203;
                    } else {
                        it = new Intent(Intent.ACTION_GET_CONTENT);
                        it.addCategory(Intent.CATEGORY_OPENABLE);
                        it.setType("image".equals(mode) ? "image/*" : (mime != null && !mime.trim().isEmpty() ? mime.trim() : "*/*"));
                        code = "image".equals(mode) ? 9202 : 9201;
                    }
                    f.startPick(it, code, latch, res);
                } catch (Throwable t) { latch.countDown(); }
            }
        });
        try { latch.await(); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); }
        return res.get();
    }

    public boolean dlgClose() { if (activeDialog == null) return true; postMain(new Runnable() { @Override public void run() { dlgCloseNow(); } }); return true; }
    private void dlgCloseNow() { Dialog d = activeDialog; activeDialog = null; if (d != null) try { if (d.isShowing()) d.dismiss(); } catch (Throwable ignored) {} }

    private <T> T dlgBlocking(final T fallback, final DlgLauncher<T> launcher) {
        if (isMainThread()) return fallback;
        final CountDownLatch latch = new CountDownLatch(1);
        final AtomicReference<T> res = new AtomicReference<T>(fallback);
        postMain(new Runnable() {
            @Override public void run() { dlgCloseNow(); try { launcher.show(latch, res); } catch (Throwable t) { latch.countDown(); } }
        });
        try { latch.await(); } catch (InterruptedException ignored) { Thread.currentThread().interrupt(); }
        return res.get();
    }

    private Dialog dlgBase() {
        Dialog d = new Dialog(context); d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        d.setCancelable(true); d.setCanceledOnTouchOutside(true); return d;
    }

    private void dlgShow(Dialog d, LinearLayout c, boolean sheet) {
        d.setContentView(c); Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.width = sheet ? ViewGroup.LayoutParams.MATCH_PARENT : (int) (context.getResources().getDisplayMetrics().widthPixels * 0.88f);
            lp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
            lp.gravity = sheet ? Gravity.BOTTOM : Gravity.CENTER; lp.dimAmount = 0.65f;
            w.setAttributes(lp); w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        }
        activeDialog = d; d.show();
    }

    private LinearLayout dlgCard(boolean sheet) {
        LinearLayout c = new LinearLayout(context); c.setOrientation(LinearLayout.VERTICAL); c.setPadding(dp(18), dp(18), dp(18), dp(16));
        GradientDrawable bg = new GradientDrawable(); bg.setColor(0xFF161B22); bg.setStroke(dp(1), 0xFF30363D);
        if (sheet) { float r = dp(20); bg.setCornerRadii(new float[] { r, r, r, r, 0f, 0f, 0f, 0f }); } else bg.setCornerRadius(dp(18));
        c.setBackground(bg); return c;
    }

    private void dlgHeader(LinearLayout c, String title, String msg) {
        if (title != null && !title.trim().isEmpty()) {
            TextView tv = new TextView(context); tv.setText(title.trim()); tv.setTextColor(Color.WHITE);
            tv.setTypeface(Typeface.DEFAULT_BOLD); tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17.5f);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = dp(msg != null && !msg.isEmpty() ? 8 : 14); c.addView(tv, lp);
        }
        if (msg != null && !msg.isEmpty()) {
            TextView tv = new TextView(context); tv.setText(msg); tv.setTextColor(0xFF8B949E); tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = dp(18); c.addView(tv, lp);
        }
    }

    private LinearLayout dlgBtnRow() { LinearLayout r = new LinearLayout(context); r.setOrientation(LinearLayout.HORIZONTAL); r.setGravity(Gravity.END); return r; }

    private TextView dlgBtn(String txt, int bgCol, int fgCol) {
        TextView tv = new TextView(context); tv.setText(txt); tv.setTextColor(fgCol); tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f); tv.setSingleLine(true); tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(18), dp(10), dp(18), dp(10)); tv.setBackground(dlgRoundBg(bgCol, dp(12), 0, 0));
        tv.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return tv;
    }

    private GradientDrawable dlgRoundBg(int col, int rPx, int sPx, int sCol) {
        GradientDrawable g = new GradientDrawable(); g.setColor(col); g.setCornerRadius(rPx);
        if (sPx > 0) g.setStroke(sPx, sCol); return g;
    }

    private int dp(int v) { return Math.round(v * context.getResources().getDisplayMetrics().density); }

    // ==================== ANDROID / JAVA REFLECTION & CANVAS ====================

    public Object dispatchAndroid(String m, List<Object> a, Map<String, View> widgets, final CallbackBridge cb) {
        if ("context".equals(m) || "ctx".equals(m)) return context;
        if ("activity".equals(m) || "act".equals(m)) return (context instanceof Activity) ? context : null;
        if ("view".equals(m) && !a.isEmpty()) return widgets != null ? widgets.get(PxVm.toStr(a.get(0))) : null;
        if ("animate".equals(m) && a.size() >= 4) {
            final View v = widgets != null ? widgets.get(PxVm.toStr(a.get(0))) : null;
            if (v != null) {
                final String prop = PxVm.toStr(a.get(1));
                final float val = (float) PxVm.toDouble(a.get(2));
                final long dur = PxVm.toLong(a.get(3));
                postMain(new Runnable() {
                    @Override public void run() {
                        if ("alpha".equals(prop) || "dhundhla".equals(prop)) v.animate().alpha(val).setDuration(dur).start();
                        else if ("scale".equals(prop) || "aakar".equals(prop)) v.animate().scaleX(val).scaleY(val).setDuration(dur).start();
                        else if ("moveX".equals(prop) || "khiskaX".equals(prop)) v.animate().translationX(val).setDuration(dur).start();
                        else if ("moveY".equals(prop) || "khiskaY".equals(prop)) v.animate().translationY(val).setDuration(dur).start();
                        else if ("rotate".equals(prop) || "ghuma".equals(prop)) v.animate().rotation(val).setDuration(dur).start();
                    }
                });
                return Boolean.TRUE;
            }
            return Boolean.FALSE;
        }
        if (("new".equals(m) || "create".equals(m)) && !a.isEmpty()) return javaCreate(PxVm.toStr(a.get(0)), sliceArgs(a, 1));
        if ("static".equals(m) && a.size() >= 2) return javaCallStatic(PxVm.toStr(a.get(0)), PxVm.toStr(a.get(1)), sliceArgs(a, 2));
        if ("field".equals(m) && a.size() >= 2) return javaStaticField(PxVm.toStr(a.get(0)), PxVm.toStr(a.get(1)));
        if ("call".equals(m) && a.size() >= 2) return javaInvokeMethod(a.get(0), PxVm.toStr(a.get(1)), sliceArgs(a, 2));
        if ("get".equals(m) && a.size() >= 2) return javaGetField(a.get(0), PxVm.toStr(a.get(1)));
        if ("set".equals(m) && a.size() >= 3) return Boolean.valueOf(javaSetField(a.get(0), PxVm.toStr(a.get(1)), a.get(2)));
        if ("onClick".equals(m) && a.size() >= 2 && a.get(0) instanceof View) {
            final View vw = (View) a.get(0); final Object fn = a.get(1); final Object py = a.size() >= 3 ? a.get(2) : null;
            runUiSync(new ObjTask() { @Override public Object run() { vw.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { cb.fireAsync(fn, py); } }); return Boolean.TRUE; } });
            return Boolean.TRUE;
        }
        if ("addView".equals(m) && a.size() >= 2 && a.get(0) instanceof ViewGroup && a.get(1) instanceof View) {
            final ViewGroup p = (ViewGroup) a.get(0); final View c = (View) a.get(1);
            runUiSync(new ObjTask() { @Override public Object run() { p.addView(c); return Boolean.TRUE; } });
            return Boolean.TRUE;
        }
        if ("ui".equals(m) && !a.isEmpty()) {
            final Object fn = a.get(0); final Object py = a.size() >= 2 ? a.get(1) : null;
            postMain(new Runnable() { @Override public void run() { cb.fireDirect(fn, py); } });
            return Boolean.TRUE;
        }
        if ("loadDex".equals(m) && !a.isEmpty()) return Boolean.valueOf(loadExternalDex(context, cb.resolveFile(PxVm.toStr(a.get(0)))));
        if ("loadClass".equals(m) && !a.isEmpty()) return resolveDexClass(PxVm.toStr(a.get(0)));
        if (("proxy".equals(m) || "impl".equals(m)) && a.size() >= 2) return createJavaProxy(PxVm.toStr(a.get(0)), a.get(1), cb);
        return null;
    }

    public Object dispatchCanvas(String m, List<Object> a, Map<String, View> widgets, final CallbackBridge cb) {
        PxLiveRuntime.PxCanvasView cv = null;
        int off = 0;
        if (!a.isEmpty() && a.get(0) instanceof String && widgets != null) {
            View v = widgets.get((String) a.get(0));
            if (v instanceof PxLiveRuntime.PxCanvasView) { cv = (PxLiveRuntime.PxCanvasView) v; off = 1; }
        }
        if (cv == null && widgets != null) {
            View def = widgets.get("__default_canvas__");
            if (def instanceof PxLiveRuntime.PxCanvasView) cv = (PxLiveRuntime.PxCanvasView) def;
            else for (View v : widgets.values()) if (v instanceof PxLiveRuntime.PxCanvasView) { cv = (PxLiveRuntime.PxCanvasView) v; break; }
        }
        if (cv == null) return null;
        int n = a.size() - off;
        if ("clear".equals(m)) {
            if (n >= 1) cv.clearCanvas(parseCanvasCol(PxVm.toStr(a.get(off)), 0xFF0D1117));
            else cv.clearCanvas();
            return Boolean.TRUE;
        }
        if ("rect".equals(m) && n >= 4) {
            cv.drawRectDp((float) PxVm.toDouble(a.get(off)), (float) PxVm.toDouble(a.get(off + 1)),
                    (float) PxVm.toDouble(a.get(off + 2)), (float) PxVm.toDouble(a.get(off + 3)),
                    n >= 5 ? parseCanvasCol(PxVm.toStr(a.get(off + 4)), Color.WHITE) : Color.WHITE);
            return Boolean.TRUE;
        }
        if ("circle".equals(m) && n >= 3) {
            cv.drawCircleDp((float) PxVm.toDouble(a.get(off)), (float) PxVm.toDouble(a.get(off + 1)),
                    (float) PxVm.toDouble(a.get(off + 2)),
                    n >= 4 ? parseCanvasCol(PxVm.toStr(a.get(off + 3)), Color.WHITE) : Color.WHITE);
            return Boolean.TRUE;
        }
        if ("line".equals(m) && n >= 4) {
            float sw = n >= 5 ? (float) PxVm.toDouble(a.get(off + 4)) : 2f;
            int col = n >= 6 ? parseCanvasCol(PxVm.toStr(a.get(off + 5)), Color.WHITE) : Color.WHITE;
            cv.drawLineDp((float) PxVm.toDouble(a.get(off)), (float) PxVm.toDouble(a.get(off + 1)),
                    (float) PxVm.toDouble(a.get(off + 2)), (float) PxVm.toDouble(a.get(off + 3)), sw, col);
            return Boolean.TRUE;
        }
        if ("text".equals(m) && n >= 3) {
            float sz = n >= 4 ? (float) PxVm.toDouble(a.get(off + 3)) : 16f;
            int col = n >= 5 ? parseCanvasCol(PxVm.toStr(a.get(off + 4)), Color.WHITE) : Color.WHITE;
            cv.drawTextDp(PxVm.toStr(a.get(off)), (float) PxVm.toDouble(a.get(off + 1)),
                    (float) PxVm.toDouble(a.get(off + 2)), sz, col);
            return Boolean.TRUE;
        }
        if ("width".equals(m)) return Long.valueOf(cv.getWidthDp());
        if ("height".equals(m)) return Long.valueOf(cv.getHeightDp());
        if ("touchX".equals(m)) return Long.valueOf(cv.getLastTouchXDp());
        if ("touchY".equals(m)) return Long.valueOf(cv.getLastTouchYDp());
        if ("touching".equals(m)) return Boolean.valueOf(cv.isTouching());
        if ("onTouch".equals(m) && n >= 1) {
            final Object fn = a.get(off);
            cv.setOnCanvasTouchListener(new PxLiveRuntime.PxCanvasView.OnCanvasTouchListener() {
                @Override public void onTouch(long xDp, long yDp, boolean down) {
                    PxVm.PxMap ev = new PxVm.PxMap();
                    ev.put("x", Long.valueOf(xDp));
                    ev.put("y", Long.valueOf(yDp));
                    ev.put("down", Boolean.valueOf(down));
                    cb.fireAsync(fn, ev);
                }
            });
            return Boolean.TRUE;
        }
        return null;
    }

    private static int parseCanvasCol(String hex, int def) {
        try { return Color.parseColor(hex.trim()); } catch (Throwable t) { return def; }
    }

    private static Object createJavaProxy(final String ifaceName, final Object fn, final CallbackBridge cb) {
        try {
            final Class<?> iface = resolveClass(ifaceName);
            return java.lang.reflect.Proxy.newProxyInstance(iface.getClassLoader(), new Class<?>[] { iface },
                    new java.lang.reflect.InvocationHandler() {
                        @Override public Object invoke(Object proxy, Method method, Object[] mArgs) {
                            String mn = method.getName();
                            if ("toString".equals(mn)) return "PxProxy(" + ifaceName + ")";
                            if ("hashCode".equals(mn)) return Integer.valueOf(System.identityHashCode(proxy));
                            if ("equals".equals(mn)) return Boolean.valueOf(proxy == (mArgs != null && mArgs.length > 0 ? mArgs[0] : null));
                            PxVm.PxMap ev = new PxVm.PxMap();
                            ev.put("method", mn);
                            PxVm.PxList al = new PxVm.PxList();
                            if (mArgs != null) for (Object o : mArgs) al.add(o);
                            ev.put("args", al);
                            Object res = null;
                            if (fn instanceof PxVm.PxCallable) res = ((PxVm.PxCallable) fn).call(Collections.<Object>singletonList(ev));
                            else if (cb != null && fn != null) res = cb.invokeSync(PxVm.toStr(fn), ev);
                            Class<?> rt = method.getReturnType();
                            if (rt == void.class) return null;
                            Object cv = coerceSingle(rt, res);
                            if (cv != NO_MATCH) return cv;
                            if (rt == boolean.class) return Boolean.FALSE;
                            if (rt == int.class) return Integer.valueOf(0);
                            if (rt == long.class) return Long.valueOf(0L);
                            if (rt == double.class) return Double.valueOf(0.0);
                            if (rt == float.class) return Float.valueOf(0f);
                            return null;
                        }
                    });
        } catch (Throwable t) { return null; }
    }

    public static Object javaCreate(final String clsName, final Object[] args) {
        try {
            final Class<?> cls = resolveClass(clsName);
            boolean ui = View.class.isAssignableFrom(cls) || Dialog.class.isAssignableFrom(cls)
                    || AlertDialog.Builder.class.isAssignableFrom(cls) || PopupWindow.class.isAssignableFrom(cls) || Toast.class.isAssignableFrom(cls);
            ObjTask t = new ObjTask() {
                @Override public Object run() {
                    try {
                        for (Constructor<?> c : cls.getConstructors()) {
                            Object[] cv = coerceArgs(c.getParameterTypes(), args);
                            if (cv != null) { c.setAccessible(true); return c.newInstance(cv); }
                        }
                        throw new NoSuchMethodException("No matching constructor: " + cls.getName());
                    } catch (Throwable e) { throw new RuntimeException(rootMsg(e)); }
                }
            };
            return (ui && !isMainThread()) ? runUiSync(t) : t.run();
        } catch (Throwable t) { throw new RuntimeException("android.new(" + clsName + ") failed: " + rootMsg(t)); }
    }

    public static Object javaCallStatic(String clsName, String mName, Object[] args) {
        try { return invokeDirect(resolveClass(clsName), null, mName, args); }
        catch (Throwable t) { throw new RuntimeException("android.static failed: " + rootMsg(t)); }
    }

    public static Object javaInvokeMethod(final Object target, final String mName, final Object[] args) {
        if (target == null) return null;
        boolean ui = target instanceof View || target instanceof Dialog || target instanceof Window
                || target instanceof AlertDialog.Builder || target instanceof PopupWindow || target instanceof Toast;
        ObjTask t = new ObjTask() { @Override public Object run() { return invokeDirect(target.getClass(), target, mName, args); } };
        return (ui && !isMainThread()) ? runUiSync(t) : t.run();
    }

    private static Object invokeDirect(Class<?> cls, Object target, String mName, Object[] args) {
        try {
            for (Method m : cls.getMethods()) {
                if (!m.getName().equals(mName)) continue;
                Object[] cv = coerceArgs(m.getParameterTypes(), args);
                if (cv != null) {
                    m.setAccessible(true); Object res = m.invoke(target, cv);
                    if (res instanceof Integer || res instanceof Short || res instanceof Byte) return Long.valueOf(((Number) res).longValue());
                    if (res instanceof Float) return Double.valueOf(((Float) res).doubleValue());
                    return res;
                }
            }
            throw new NoSuchMethodException(cls.getSimpleName() + "." + mName + "(" + args.length + ")");
        } catch (Throwable t) { throw new RuntimeException(rootMsg(t)); }
    }

    public static Object javaStaticField(String clsName, String fName) {
        try {
            Field f = resolveClass(clsName).getField(fName); f.setAccessible(true); Object v = f.get(null);
            if (v instanceof Integer) return Long.valueOf(((Integer) v).longValue());
            return (v instanceof Float) ? Double.valueOf(((Float) v).doubleValue()) : v;
        } catch (Throwable t) { return null; }
    }

    public static Object javaGetField(Object target, String fName) {
        if (target == null) return null;
        try {
            Field f = target.getClass().getField(fName); f.setAccessible(true); Object v = f.get(target);
            if (v instanceof Integer) return Long.valueOf(((Integer) v).longValue());
            return (v instanceof Float) ? Double.valueOf(((Float) v).doubleValue()) : v;
        } catch (Throwable t) { return null; }
    }

    public static boolean javaSetField(Object target, String fName, Object val) {
        if (target == null) return false;
        try {
            Field f = target.getClass().getField(fName); f.setAccessible(true);
            Object cv = coerceSingle(f.getType(), val); if (cv == NO_MATCH) return false;
            f.set(target, cv); return true;
        } catch (Throwable t) { return false; }
    }

    public static boolean loadExternalDex(Context context, File f) {
        if (context == null || f == null || !f.isFile()) return false;
        try {
            String key;
            try { key = f.getCanonicalPath() + ":" + f.length() + ":" + f.lastModified(); }
            catch (Throwable ignored) { key = f.getAbsolutePath(); }
            File optDir = new File(context.getCacheDir(), "px_dex_opt");
            if (!optDir.exists()) optDir.mkdirs();
            synchronized (extraDexLoaders) {
                if (!loadedDexPaths.add(key)) return true;
                ClassLoader parent = extraDexLoaders.isEmpty()
                        ? context.getClassLoader()
                        : extraDexLoaders.get(extraDexLoaders.size() - 1);
                extraDexLoaders.add(new DexClassLoader(f.getAbsolutePath(), optDir.getAbsolutePath(), null, parent));
            }
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private static Class<?> resolveDexClass(String className) {
        if (className == null || className.trim().isEmpty()) return null;
        try { return resolveClass(className); } catch (Throwable ignored) {}
        return null;
    }

    private static Class<?> resolveClass(String name) throws ClassNotFoundException {
        String n = name == null ? "" : name.trim();
        synchronized (extraDexLoaders) {
            for (int i = extraDexLoaders.size() - 1; i >= 0; i--) {
                try { return extraDexLoaders.get(i).loadClass(n); } catch (Throwable ignored) {}
            }
        }
        if (n.indexOf('.') < 0) {
            String[] ps = { "android.widget.", "android.view.", "android.app.", "android.graphics.", "android.content.", "java.lang.", "java.util." };
            for (String p : ps) { try { return Class.forName(p + n); } catch (ClassNotFoundException ignored) {} }
        }
        return Class.forName(n);
    }

    private static Object runUiSync(final ObjTask task) {
        if (isMainThread()) return task.run();
        final AtomicReference<Object> out = new AtomicReference<Object>();
        final AtomicReference<Throwable> err = new AtomicReference<Throwable>();
        final CountDownLatch l = new CountDownLatch(1);
        postMain(new Runnable() { @Override public void run() { try { out.set(task.run()); } catch (Throwable t) { err.set(t); } finally { l.countDown(); } } });
        try { l.await(); } catch (InterruptedException ignored) { Thread.currentThread().interrupt(); }
        if (err.get() != null) throw new RuntimeException(rootMsg(err.get()));
        return out.get();
    }

    private static Object[] sliceArgs(List<Object> a, int st) {
        int n = Math.max(0, a.size() - st); Object[] o = new Object[n];
        for (int i = 0; i < n; i++) o[i] = a.get(st + i); return o;
    }

    private static Object[] coerceArgs(Class<?>[] pt, Object[] args) {
        if (pt.length != args.length) return null;
        Object[] out = new Object[pt.length];
        for (int i = 0; i < pt.length; i++) { Object v = coerceSingle(pt[i], args[i]); if (v == NO_MATCH) return null; out[i] = v; }
        return out;
    }

    private static Object coerceSingle(Class<?> t, Object v) {
        if (v == null) return t.isPrimitive() ? NO_MATCH : null;
        if (t.isInstance(v)) return v;
        if (t == CharSequence.class && v instanceof String) return v;
        if (t == String.class) return PxVm.toStr(v);
        if ((t == int.class || t == Integer.class) && v instanceof Number) return Integer.valueOf(((Number) v).intValue());
        if ((t == long.class || t == Long.class) && v instanceof Number) return Long.valueOf(((Number) v).longValue());
        if ((t == float.class || t == Float.class) && v instanceof Number) return Float.valueOf(((Number) v).floatValue());
        if ((t == double.class || t == Double.class) && v instanceof Number) return Double.valueOf(((Number) v).doubleValue());
        if ((t == boolean.class || t == Boolean.class) && v instanceof Boolean) return v;
        if ((t == short.class || t == Short.class) && v instanceof Number) return Short.valueOf(((Number) v).shortValue());
        if ((t == byte.class || t == Byte.class) && v instanceof Number) return Byte.valueOf(((Number) v).byteValue());
        return NO_MATCH;
    }

    private static String rootMsg(Throwable t) {
        Throwable c = t; while (c.getCause() != null) c = c.getCause();
        return (c.getMessage() != null && !c.getMessage().isEmpty()) ? c.getMessage() : c.getClass().getSimpleName();
    }
}