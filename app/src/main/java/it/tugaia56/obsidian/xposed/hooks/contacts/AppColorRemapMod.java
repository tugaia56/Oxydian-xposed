package it.tugaia56.obsidian.xposed.hooks.contacts;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.Paint;
import android.os.SystemClock;

import java.util.HashMap;
import java.util.Map;

import it.tugaia56.obsidian.xposed.bridge.XC_MethodHook;
import it.tugaia56.obsidian.xposed.bridge.XposedBridge;
import it.tugaia56.obsidian.xposed.bridge.XposedHelpers;
import it.tugaia56.obsidian.xposed.bridge.XC_LoadPackage;
import it.tugaia56.obsidian.xposed.XposedMods;

/**
 * App di Google scritte in Compose: i colori non passano dalle risorse, quindi un overlay non li cambia. Qui si sostituiscono, solo in
 * queste app, alcuni colori esatti nel momento in cui l'app li assegna a un pennello (Paint.setColor) o a un filtro colore
 * (tinta delle icone). ACC = accento scelto nel Theme (persist.oxytheme.accent), BG = sfondo del Theme, BTN = button_material_dark.
 *
 *  - Meteo (com.google.android.apps.weather): il pulsante di ricerca della localita' (lilla #dbcafb) diventa accento; la card rossa
 *    (filtro #871f21) prende lo sfondo del Theme con bordo accento e il suo testo (#ff9993) diventa bianco.
 *  - Solid Explorer (pl.solidexplorer2): tema predefinito dell'app, con i colori scelti dall'utente (vedi MAP).
 *    La lente del Meteo (#4d4169) non si riesce a raggiungere (non passa da nessuna chiamata Java di disegno): resta scura.
 */
public class AppColorRemapMod extends XposedMods {

    private static final int ACC = 0;   // segnaposto: accento
    private static final int BG = 1;    // segnaposto: sfondo del Theme (system_background_dark)
    private static final int BTN = 2;   // segnaposto: button_material_dark
    private static final int ACC50 = 5;   // segnaposto: accento al 50%
    private static final int SOLID_ACCENT_SLOT = 3;   // Solid Explorer: 4o colore del selettore (viola #673ab7) = accento del Theme
    private static final Map<String, int[][]> MAP = new HashMap<>();
    // solo per i filtri colore (le icone colorate): non tocca sfondi e testi dello stesso colore
    private static final Map<String, int[][]> ICONS = new HashMap<>();
    // card riempite con un filtro colore di questo colore: sfondo del Theme + bordo accento
    private static final Map<String, int[]> CARD = new HashMap<>();
    static {
        MAP.put("com.google.android.apps.weather", new int[][]{{0xFFDBCAFB, ACC}, {0xFF4D4169, 0xFFFFFFFF}, {0xFFFF9993, 0xFFFFFFFF}});
        // Solid Explorer: il suo overlay non si puo' piu' fare (le risorse hanno due pacchetti e il primo non e' il suo). tema Material: 583b68/dbcafb -> accento; temi Scuro (sfondo 303030) e Onice (sfondo nero 000000, intestazione 171717): -> sfondo del Theme; primario/secondario si scelgono nell'app; l'accento del Theme e' anche tra i colori primario/secondario
        // 222222 = fondo dei dialoghi del tema scuro
        MAP.put("pl.solidexplorer2", new int[][]{{0xFF583B68, ACC}, {0xFFDBCAFB, ACC}, {0xFF303030, BG}, {0xFF000000, BG}, {0xFF171717, BG}, {0xFF222222, BG}});
        // Sicurezza personale: le pagine Impostazioni e il testo di "Configura" non seguono le risorse (restano i colori originali)
        MAP.put("com.google.android.apps.safetyhub", new int[][]{{0xFF292D36, BG}, {0xFF131314, BG}, {0xFF101319, BTN}, {0xFF303030, 0xFFFFFFFF}});
        // Pixolor: il pulsante X per chiudere il cerchio diventa rosso trasparente (e0d32f2f) -> accento. Solo con quella
        // trasparenza esatta (terzo valore): i rossi veri che l'app misura e mostra non si toccano
        MAP.put("com.embermitre.pixolor.app", new int[][]{{0xE0D32F2F, ACC, 1}});
        // MEGA: le schermate hanno i colori scritti nell'app (l'overlay del Theme colora solo lo splash): sfondo -> Theme,
        // riquadri -> card, rosso di MEGA e pulsante bianco -> accento
        MAP.put("mega.privacy.android.app", new int[][]{{0xFF151616, BG}, {0xFF303233, BTN}, {0xFF494A4D, BTN},
                {0xFFF23433, ACC}, {0xFFFB6361, ACC}, {0xFFF4F4F5, ACC}, {0xFF222324, BTN},
                {0xFFFAFAFB, ACC50}, {0xFF09BF5B, ACC}});   // i cerchi di "Fai di piu' con MEGA": accento trasparente
        ICONS.put("mega.privacy.android.app", new int[][]{{0xFF04101E, 0xFFFFFFFF}, {0xFF303233, 0xFFFFFFFF}});   // icone scure su + e cerchi: bianche
        CARD.put("com.google.android.apps.weather", new int[]{0xFF871F21, 0xFF101319, 0xFF0E0E0E});
    }

    public static boolean handles(String pkg) { return MAP.containsKey(pkg); }

    private volatile int mAccent = 0xFFE05D00;
    private volatile int mBg = 0;    // 0 = sfondo del Theme non ancora letto: non si sostituisce niente
    private volatile int mBtn = 0;
    /** La lettura dei colori del Theme ripassa dai nostri agganci: intanto non si sostituisce niente. */
    private final ThreadLocal<Boolean> mReading = new ThreadLocal<>();
    private long mAt = 0;
    private int[][] mRules = new int[0][];

    public AppColorRemapMod(Context context) { super(context); }

    @Override public void updatePrefs(String... Key) {}

    @Override public boolean listensTo(String packageName) { return handles(packageName); }

    private void refreshAccent() {
        long now = SystemClock.elapsedRealtime();
        if (mReading.get() != null || now - mAt < 2000) return;
        mReading.set(Boolean.TRUE);
        try {
            readColors();
            mAt = now;
        } finally {
            mReading.remove();
        }
    }

    private void readColors() {
        try {
            android.app.Application app0 = it.tugaia56.obsidian.xposed.bridge.AndroidAppHelper.currentApplication();
            Resources r0 = app0 != null ? app0.getResources() : Resources.getSystem();
            int id0 = r0.getIdentifier("system_background_dark", "color", "android");
            if (id0 == 0) id0 = android.R.color.background_dark;
            mBg = 0xFF000000 | (r0.getColor(id0, null) & 0xFFFFFF);
            int id1 = r0.getIdentifier("button_material_dark", "color", "android");
            if (id1 != 0) mBtn = 0xFF000000 | (r0.getColor(id1, null) & 0xFFFFFF);
        } catch (Throwable ignored) {}
        try {
            Class<?> sp = Class.forName("android.os.SystemProperties");
            String v = String.valueOf(XposedHelpers.callStaticMethod(sp, "get", "persist.oxytheme.accent", "")).trim();
            if (v.length() >= 6) { mAccent = 0xFF000000 | (int) Long.parseLong(v.substring(v.length() - 6), 16); return; }
        } catch (Throwable ignored) {}
        try {
            android.app.Application app = it.tugaia56.obsidian.xposed.bridge.AndroidAppHelper.currentApplication();
            Resources r = app != null ? app.getResources() : Resources.getSystem();
            int id = r.getIdentifier("accent_material_dark", "color", "android");
            if (id != 0) mAccent = 0xFF000000 | (r.getColor(id, null) & 0xFFFFFF);
        } catch (Throwable ignored) {}
    }

    private int remap(int c) {
        if (mReading.get() != null) return c;
        for (int[] rule : mRules) {
            if (rule.length > 2 ? c == rule[0] : (c & 0xFFFFFF) == (rule[0] & 0xFFFFFF)) {   // 3 valori = anche la trasparenza deve coincidere
                refreshAccent();
                if (rule[1] == ACC50) return (mAccent & 0xFFFFFF) | 0x80000000;
                int to = rule[1] == ACC ? mAccent : rule[1] == BG ? mBg : rule[1] == BTN ? mBtn : rule[1];
                if (to == 0) return c;
                return (c & 0xFF000000) | (to & 0xFFFFFF);
            }
        }
        return c;
    }

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) throws Throwable {
        mRules = MAP.get(lpparam.packageName);
        if (mRules == null) return;
        XC_MethodHook first = new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam param) {
                try {
                    if (param.args.length > 0 && param.args[0] instanceof Integer) param.args[0] = remap((Integer) param.args[0]);
                } catch (Throwable ignored) {}
            }
        };
        try { XposedHelpers.findAndHookMethod(Paint.class, "setColor", int.class, first); } catch (Throwable t) { XposedBridge.log("[ Obsidian ] AppColorRemapMod setColor: " + t); }
        final int[][] icons = ICONS.get(lpparam.packageName);
        XC_MethodHook filter = icons == null ? first : new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam param) {
                try {
                    if (param.args.length == 0 || !(param.args[0] instanceof Integer)) return;
                    int c = (Integer) param.args[0];
                    for (int[] r : icons) if ((c & 0xFFFFFF) == (r[0] & 0xFFFFFF)) { param.args[0] = (c & 0xFF000000) | (r[1] & 0xFFFFFF); return; }
                    param.args[0] = remap(c);
                } catch (Throwable ignored) {}
            }
        };
        try { XposedBridge.hookAllConstructors(android.graphics.PorterDuffColorFilter.class, filter); } catch (Throwable ignored) {}
        try { XposedBridge.hookAllConstructors(android.graphics.BlendModeColorFilter.class, filter); } catch (Throwable ignored) {}
        // Paint.setColor(long): Compose assegna i colori come "color long" (API 26+); si converte in ARGB, si sostituisce e si riconverte
        try {
            XposedBridge.hookAllMethods(Paint.class, "setColor", new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam param) {
                    try {
                        if (param.args.length != 1 || !(param.args[0] instanceof Long)) return;
                        long l = (Long) param.args[0];
                        int argb = android.graphics.Color.toArgb(l);
                        int mapped = remap(argb);
                        if (mapped != argb) param.args[0] = android.graphics.Color.pack(mapped);
                    } catch (Throwable ignored) {}
                }
            });
        } catch (Throwable t) { XposedBridge.log("[ Obsidian ] AppColorRemapMod setColor(long): " + t); }
        // Paint.setColorFilter: la tinta delle icone puo' essere un filtro gia' creato; si legge il suo colore e, se serve, si sostituisce
        try {
            XposedBridge.hookAllMethods(Paint.class, "setColorFilter", new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam param) {
                    try {
                        if (param.args.length != 1 || param.args[0] == null) return;
                        Object f = param.args[0];
                        if (f instanceof android.graphics.BlendModeColorFilter) {
                            android.graphics.BlendModeColorFilter bf = (android.graphics.BlendModeColorFilter) f;
                            int c = bf.getColor(), m = remap(c);
                            if (m != c) param.args[0] = new android.graphics.BlendModeColorFilter(m, bf.getMode());
                        } else if (f instanceof android.graphics.PorterDuffColorFilter) {
                            int c = (Integer) XposedHelpers.callMethod(f, "getColor");
                            int m = remap(c);
                            if (m != c) param.args[0] = new android.graphics.PorterDuffColorFilter(m, (android.graphics.PorterDuff.Mode) XposedHelpers.callMethod(f, "getMode"));
                        }
                    } catch (Throwable ignored) {}
                }
            });
        } catch (Throwable t) { XposedBridge.log("[ Obsidian ] AppColorRemapMod setColorFilter: " + t); }
        // Card che il Meteo riempie con un filtro colore (es. avviso rosso): sfondo del Theme + bordo accento
        final int[] cardFrom = CARD.get(lpparam.packageName);
        if (cardFrom != null) {
            XC_MethodHook cardHook = new XC_MethodHook() {
                private boolean isCardColor(int c) {
                    for (int f : cardFrom) if ((c & 0xFFFFFF) == (f & 0xFFFFFF)) return true;
                    return false;
                }
                /** larghezza della forma in pixel (-1 se non si sa) */
                private float widthOf(String m, Object[] a) {
                    try {
                        if (m.equals("drawRoundRect") || m.equals("drawOval"))
                            return a[0] instanceof android.graphics.RectF ? ((android.graphics.RectF) a[0]).width() : (Float) a[2] - (Float) a[0];
                        if (m.equals("drawCircle")) return 2 * (Float) a[2];
                        if (m.equals("drawPath")) { android.graphics.RectF q = new android.graphics.RectF(); ((android.graphics.Path) a[0]).computeBounds(q, true); return q.width(); }
                    } catch (Throwable ignored) {}
                    return -1;
                }
                @Override protected void beforeHookedMethod(MethodHookParam param) {
                    try {
                        int pi = param.args.length - 1;
                        if (!(param.args[pi] instanceof Paint)) return;
                        float wpx = widthOf(param.method.getName(), param.args);
                        if (wpx < Resources.getSystem().getDisplayMetrics().widthPixels * 0.4f) return;   // solo card e tessere grandi
                        Paint P = (Paint) param.args[pi];
                        android.graphics.ColorFilter cf = P.getColorFilter();
                        Paint np = null;
                        if (cf != null) {
                            int c; Object mode;
                            if (cf instanceof android.graphics.BlendModeColorFilter) { c = ((android.graphics.BlendModeColorFilter) cf).getColor(); mode = ((android.graphics.BlendModeColorFilter) cf).getMode(); }
                            else if (cf instanceof android.graphics.PorterDuffColorFilter) { c = (Integer) XposedHelpers.callMethod(cf, "getColor"); mode = XposedHelpers.callMethod(cf, "getMode"); }
                            else return;
                            if (!isCardColor(c)) return;
                            refreshAccent(); if (mBg == 0) return;
                            np = new Paint(P);
                            np.setColorFilter(mode instanceof android.graphics.BlendMode
                                    ? new android.graphics.BlendModeColorFilter(mBg, (android.graphics.BlendMode) mode)
                                    : new android.graphics.PorterDuffColorFilter(mBg, (android.graphics.PorterDuff.Mode) mode));
                        } else if (P.getShader() == null && P.getStyle() == Paint.Style.FILL && ((P.getColor() >>> 24) == 0xFF) && (isCardColor(P.getColor()) || (P.getColor() & 0xFFFFFF) == 0x1B2029)) {
                            refreshAccent(); if (mBg == 0) return;
                            np = new Paint(P);
                            np.setColor((P.getColor() & 0xFF000000) | (mBg & 0xFFFFFF));
                        }
                        if (np == null) return;
                        param.args[pi] = np;
                        param.setObjectExtra("card", Boolean.TRUE);
                    } catch (Throwable ignored) {}
                }
                @Override protected void afterHookedMethod(MethodHookParam param) {
                    try {
                        if (param.getObjectExtra("card") == null) return;
                        Object[] a = param.args;
                        String m = param.method.getName();
                        float w = 1.5f * Resources.getSystem().getDisplayMetrics().density;
                        Paint sp = new Paint(Paint.ANTI_ALIAS_FLAG);
                        sp.setStyle(Paint.Style.STROKE);
                        sp.setStrokeWidth(w);
                        sp.setColor(mAccent);
                        android.graphics.Canvas cv = (android.graphics.Canvas) param.thisObject;
                        if (m.equals("drawPath")) {
                            android.graphics.RectF pb = new android.graphics.RectF();
                            ((android.graphics.Path) a[0]).computeBounds(pb, true);
                            it.tugaia56.obsidian.xposed.utils.GradientBorder.tint(sp, pb.left, pb.top, pb.right, pb.bottom);
                            cv.drawPath((android.graphics.Path) a[0], sp); return;
                        }
                        if (m.equals("drawCircle")) {
                            it.tugaia56.obsidian.xposed.utils.GradientBorder.tint(sp, (Float) a[0] - (Float) a[2], (Float) a[1] - (Float) a[2], (Float) a[0] + (Float) a[2], (Float) a[1] + (Float) a[2]);
                            cv.drawCircle((Float) a[0], (Float) a[1], Math.max(0, (Float) a[2] - w / 2), sp); return;
                        }
                        float l, t, r, b;
                        if (a[0] instanceof android.graphics.RectF) { android.graphics.RectF q = (android.graphics.RectF) a[0]; l = q.left; t = q.top; r = q.right; b = q.bottom; }
                        else { l = (Float) a[0]; t = (Float) a[1]; r = (Float) a[2]; b = (Float) a[3]; }
                        it.tugaia56.obsidian.xposed.utils.GradientBorder.tint(sp, l, t, r, b);
                        if (m.equals("drawOval")) { cv.drawOval(l + w / 2, t + w / 2, r - w / 2, b - w / 2, sp); return; }
                        float rx, ry;
                        if (a[0] instanceof android.graphics.RectF) { rx = (Float) a[1]; ry = (Float) a[2]; } else { rx = (Float) a[4]; ry = (Float) a[5]; }
                        cv.drawRoundRect(l + w / 2, t + w / 2, r - w / 2, b - w / 2, Math.max(0, rx - w / 2), Math.max(0, ry - w / 2), sp);
                    } catch (Throwable ignored) {}
                }
            };
            try {
                Class<?> rc = Class.forName("android.graphics.BaseRecordingCanvas");
                for (String m : new String[]{"drawRoundRect", "drawOval", "drawCircle", "drawPath"}) XposedBridge.hookAllMethods(rc, m, cardHook);
            } catch (Throwable t) { XposedBridge.log("[ Obsidian ] AppColorRemapMod card: " + t); }
        }
        if ("pl.solidexplorer2".equals(lpparam.packageName)) installSolidExplorer(lpparam);
        XposedBridge.log("[ Obsidian ] AppColorRemapMod: rules for " + lpparam.packageName);
    }

    /** Colori sostituiti nel momento del disegno, per le app che non passano da Paint.setColor. */
    private void installDrawRemap() {
        // sostituzione dei colori nel momento del disegno (su Android 16 Paint.setColor chiamato dal framework non passa dal nostro hook)
        try {
            XC_MethodHook drawHook = new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam param) {
                    try {
                        Object[] a = param.args;
                        if (param.method.getName().equals("drawColor")) {
                            if (a.length > 0 && a[0] instanceof Integer) { int c = (Integer) a[0]; int m = remap(c); if (m != c) a[0] = m; }
                            return;
                        }
                        int pi = a.length - 1;
                        if (!(a[pi] instanceof android.graphics.Paint)) return;
                        android.graphics.Paint P = (android.graphics.Paint) a[pi];
                        if (P.getShader() != null) return;
                        int c = P.getColor(), m = remap(c);
                        if (m == c) return;
                        android.graphics.Paint np = new android.graphics.Paint(P);
                        np.setColor(m);
                        a[pi] = np;
                    } catch (Throwable ignored) {}
                }
            };
            Class<?> rc = Class.forName("android.graphics.BaseRecordingCanvas");
            for (String m : new String[]{"drawRect", "drawRoundRect", "drawPath", "drawOval", "drawCircle", "drawArc", "drawPaint", "drawColor", "drawText", "drawTextRun"})
                XposedBridge.hookAllMethods(rc, m, drawHook);
        } catch (Throwable t) { XposedBridge.log("[ Obsidian ] AppColorRemapMod draw: " + t); }
    }

    /**
     * Solid Explorer: l'accento del Theme al posto del viola #673ab7 nel selettore di colore primario/secondario.
     */
    private void installSolidExplorer(final XC_LoadPackage.LoadPackageParam lpparam0) {
        // colore primario/accento salvato dall'app: se e' un accento del Theme (di adesso o di prima) si da' quello attuale
        try {
            final java.io.File seenFile = new java.io.File(lpparam0.appInfo.dataDir, "oxy_theme_accents.txt");
            XposedBridge.hookAllMethods(Class.forName("android.app.SharedPreferencesImpl"), "getInt", new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam param) {
                    try {
                        Object k = param.args[0];
                        if (!"color_accent".equals(k) && !"color_primary".equals(k)) return;
                        int v = (Integer) param.getResult() & 0xFFFFFF;
                        refreshAccent();
                        String now = Integer.toHexString(mAccent & 0xFFFFFF);
                        String seen = ",908dff,";
                        if (seenFile.exists()) seen += new String(java.nio.file.Files.readAllBytes(seenFile.toPath()));
                        if (!seen.contains("," + now + ",")) {
                            try (java.io.FileWriter w = new java.io.FileWriter(seenFile, true)) { w.write(now + ","); }
                        }
                        if (seen.contains("," + Integer.toHexString(v) + ",")) param.setResult(0xFF000000 | mAccent);
                    } catch (Throwable ignored) {}
                }
            });
        } catch (Throwable t) { XposedBridge.log("[ Obsidian ] AppColorRemapMod Solid accent prefs: " + t); }
        // menu a comparsa: sfondo del Theme con bordo accento (stesso colore della pagina, senza bordo si confondevano)
        try {
            XposedBridge.hookAllMethods(android.view.View.class, "onAttachedToWindow", new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam param) {
                    try {
                        if (!param.thisObject.getClass().getName().endsWith("PopupWindow$PopupDecorView")) return;
                        final android.view.ViewGroup decor = (android.view.ViewGroup) param.thisObject;
                        decor.post(() -> {
                            try {
                                android.view.View c = decor.getChildAt(0);
                                if (c == null || c.getBackground() == null) return;
                                refreshAccent(); if (mBg == 0) return;
                                float d = c.getResources().getDisplayMetrics().density;
                                int l = c.getPaddingLeft(), t = c.getPaddingTop(), r = c.getPaddingRight(), b = c.getPaddingBottom();
                                android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
                                g.setColor(mBg);
                                it.tugaia56.obsidian.xposed.utils.GradientBorder.setStroke(g, Math.round(1.5f * d), mAccent);
                                g.setCornerRadius(12f * d);
                                c.setBackground(g);
                                c.setPadding(l, t, r, b);
                            } catch (Throwable ignored) {}
                        });
                    } catch (Throwable ignored) {}
                }
            });
        } catch (Throwable t) { XposedBridge.log("[ Obsidian ] AppColorRemapMod Solid popup: " + t); }
        // colori di sfondo sostituiti alla creazione del drawable (su OxygenOS 16 gli sfondi non passano dalle chiamate di disegno che si intercettano)
        try {
            XposedBridge.hookAllConstructors(android.graphics.drawable.ColorDrawable.class, new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam param) {
                    try { if (param.args.length == 1 && param.args[0] instanceof Integer) param.args[0] = remap((Integer) param.args[0]); } catch (Throwable ignored) {}
                }
            });
            XposedBridge.hookAllMethods(android.graphics.drawable.ColorDrawable.class, "setColor", new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam param) {
                    try { if (param.args.length == 1 && param.args[0] instanceof Integer) param.args[0] = remap((Integer) param.args[0]); } catch (Throwable ignored) {}
                }
            });
        } catch (Throwable t) { XposedBridge.log("[ Obsidian ] AppColorRemapMod Solid ColorDrawable: " + t); }
        try {
            Class<?> msd = Class.forName("com.google.android.material.shape.MaterialShapeDrawable", false, lpparam0.classLoader);
            XposedBridge.hookAllMethods(msd, "setFillColor", new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam param) {
                    try {
                        if (param.args.length == 1 && param.args[0] instanceof android.content.res.ColorStateList) {
                            android.content.res.ColorStateList cs = (android.content.res.ColorStateList) param.args[0];
                            int c = cs.getDefaultColor(), m = remap(c);
                            if (m != c) param.args[0] = android.content.res.ColorStateList.valueOf(m);
                        }
                    } catch (Throwable ignored) {}
                }
            });
        } catch (Throwable t) { XposedBridge.log("[ Obsidian ] AppColorRemapMod Solid MaterialShapeDrawable: " + t); }
        // colori di risorsa (sfondi da @color/...): si sostituiscono quando il sistema carica la risorsa
        try {
            XposedBridge.hookAllMethods(Class.forName("android.content.res.ResourcesImpl"), "loadDrawable", new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam param) {
                    try {
                        Object r = param.getResult();
                        if (r instanceof android.graphics.drawable.ColorDrawable) {
                            int c = ((android.graphics.drawable.ColorDrawable) r).getColor(), m = remap(c);
                            if (m != c) param.setResult(new android.graphics.drawable.ColorDrawable(m));
                        }
                    } catch (Throwable ignored) {}
                }
            });
            XposedBridge.hookAllMethods(Resources.class, "getColor", new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam param) {
                    try {
                        Object r = param.getResult();
                        if (r instanceof Integer) { int c = (Integer) r, m = remap(c); if (m != c) param.setResult(m); }
                    } catch (Throwable ignored) {}
                }
            });
        } catch (Throwable t) { XposedBridge.log("[ Obsidian ] AppColorRemapMod Solid resources: " + t); }
        // sfondi a forma (<shape><solid>) e a colore: si sostituisce il riempimento quando il drawable viene assegnato alla vista
        try {
            XC_MethodHook bgHook = new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam param) {
                    try {
                        Object d = param.args.length > 0 ? param.args[0] : null;
                        if (d instanceof android.graphics.drawable.GradientDrawable) {
                            android.graphics.drawable.GradientDrawable g = (android.graphics.drawable.GradientDrawable) d;
                            android.content.res.ColorStateList cs = g.getColor();
                            if (cs == null) return;
                            int c = cs.getDefaultColor(), m = remap(c);
                            if (m == c) return;
                            android.graphics.drawable.GradientDrawable mg = (android.graphics.drawable.GradientDrawable) g.mutate();
                            mg.setColor(m);
                            param.args[0] = mg;
                        } else if (d instanceof android.graphics.drawable.ColorDrawable) {
                            android.graphics.drawable.ColorDrawable cd = (android.graphics.drawable.ColorDrawable) d;
                            int c = cd.getColor(), m = remap(c);
                            if (m != c) param.args[0] = new android.graphics.drawable.ColorDrawable(m);
                        }
                    } catch (Throwable ignored) {}
                }
            };
            XposedBridge.hookAllMethods(android.view.View.class, "setBackground", bgHook);
            XposedBridge.hookAllMethods(android.view.View.class, "setBackgroundDrawable", bgHook);
            XposedBridge.hookAllMethods(android.view.View.class, "setBackgroundColor", new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam param) {
                    try { param.args[0] = remap((Integer) param.args[0]); } catch (Throwable ignored) {}
                }
            });
        } catch (Throwable t) { XposedBridge.log("[ Obsidian ] AppColorRemapMod Solid background: " + t); }
        installDrawRemap();
        // selettore colori: il 4o dei 20 colori (viola #673ab7) diventa l'accento del Theme
        try {
            XposedBridge.hookAllMethods(Resources.class, "getIntArray", new XC_MethodHook() {
                private int mId = -1;
                @Override protected void afterHookedMethod(MethodHookParam param) {
                    try {
                        if (mId == -1) mId = ((Resources) param.thisObject).getIdentifier("theme_colors", "array", "pl.solidexplorer2");
                        if (mId == 0 || (Integer) param.args[0] != mId) return;
                        int[] a = (int[]) param.getResult();
                        if (a == null || a.length <= SOLID_ACCENT_SLOT) return;
                        refreshAccent();
                        int[] copy = a.clone();
                        copy[SOLID_ACCENT_SLOT] = mAccent;
                        param.setResult(copy);
                    } catch (Throwable ignored) {}
                }
            });
        } catch (Throwable t) { XposedBridge.log("[ Obsidian ] AppColorRemapMod Solid palette: " + t); }
        // stesso array letto come TypedArray (obtainTypedArray + getColor)
        try {
            final java.util.Map<Object, Boolean> palettes = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<Object, Boolean>());
            XposedBridge.hookAllMethods(Resources.class, "obtainTypedArray", new XC_MethodHook() {
                private int mId = -1;
                @Override protected void afterHookedMethod(MethodHookParam param) {
                    try {
                        if (mId == -1) mId = ((Resources) param.thisObject).getIdentifier("theme_colors", "array", "pl.solidexplorer2");
                        if (mId != 0 && (Integer) param.args[0] == mId && param.getResult() != null) palettes.put(param.getResult(), Boolean.TRUE);
                    } catch (Throwable ignored) {}
                }
            });
            XC_MethodHook lastOne = new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam param) {
                    try {
                        android.content.res.TypedArray ta = (android.content.res.TypedArray) param.thisObject;
                        if (!palettes.containsKey(ta) || (Integer) param.args[0] != SOLID_ACCENT_SLOT) return;
                        refreshAccent();
                        param.setResult(param.method.getName().equals("getColorStateList") ? (Object) android.content.res.ColorStateList.valueOf(mAccent) : (Object) Integer.valueOf(mAccent));
                    } catch (Throwable ignored) {}
                }
            };
            XposedBridge.hookAllMethods(android.content.res.TypedArray.class, "getColor", lastOne);
            XposedBridge.hookAllMethods(android.content.res.TypedArray.class, "getColorStateList", lastOne);
        } catch (Throwable t) { XposedBridge.log("[ Obsidian ] AppColorRemapMod Solid palette(TypedArray): " + t); }
    }
}
