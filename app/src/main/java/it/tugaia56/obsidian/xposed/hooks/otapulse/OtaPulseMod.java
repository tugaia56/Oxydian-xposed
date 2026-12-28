package it.tugaia56.obsidian.xposed.hooks.otapulse;

import android.app.Application;
import android.content.Context;
import android.content.res.Resources;
import android.graphics.BlendMode;
import android.graphics.BlendModeColorFilter;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

import it.tugaia56.obsidian.xposed.XposedMods;
import it.tugaia56.obsidian.xposed.bridge.AndroidAppHelper;
import it.tugaia56.obsidian.xposed.bridge.XC_LoadPackage;
import it.tugaia56.obsidian.xposed.bridge.XC_MethodHook;
import it.tugaia56.obsidian.xposed.bridge.XposedBridge;
import it.tugaia56.obsidian.xposed.bridge.XposedHelpers;
import it.tugaia56.obsidian.xposed.utils.AccentUtil;

/**
 * OTA Pulse (Compose): l'app calcola i suoi colori dall'accento di sistema, quindi cambiano con l'accento. Le parti si
 * riconoscono dalla chiarezza del colore (L*) e dalla forma, non dal valore esatto:
 * sfondo e barra in basso = sfondo del Theme (la barra con bordo accento), card grande e pulsante "Verifica" = sfondo con
 * bordo accento, riquadro interno ed etichette = grigio delle tessere senza bordo, pillola del tab attivo = accento pieno
 * con icona e scritta bianche. Tutto il tema dell'app sta qui (nel Theme non c'e' niente, per non avere doppioni).
 */
public class OtaPulseMod extends XposedMods {

    public static final String PKG = "com.abhinav.otapulse";

    private static final int HOLO_PAGE = 0x0D0D1A;
    private static int sPage = it.tugaia56.obsidian.xposed.utils.AccentUtil.themeBackground(), sTile = 0xFF242832, sAccent = 0xFF908DFF;
    private static volatile boolean sReady;

    public OtaPulseMod(Context context) { super(context); }

    @Override public void updatePrefs(String... Key) {}

    @Override public boolean listensTo(String packageName) { return PKG.equals(packageName); }

    private static int color(Resources r, String name, int fallback) {
        int id = r.getIdentifier(name, "color", "android");
        return id != 0 ? 0xFF000000 | r.getColor(id, null) : fallback;
    }

    private static void load() {
        if (sReady) return;
        try {
            Application app = AndroidAppHelper.currentApplication();
            if (app == null) return;
            Resources r = app.getResources();
            sPage = color(r, "background_dark", sPage);
            sTile = color(r, "button_material_dark", sTile);
            sAccent = 0xFF000000 | AccentUtil.systemAccent();
            sReady = true;
        } catch (Throwable ignored) {}
    }

    // ── riconoscimento del colore ─────────────────────────────────────────────

    private static double linear(int channel) {
        double v = channel / 255.0;
        return v <= 0.04045 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4);
    }

    /** Chiarezza L* (0..100). */
    private static double lstar(int c) {
        double y = 0.2126 * linear((c >> 16) & 255) + 0.7152 * linear((c >> 8) & 255) + 0.0722 * linear(c & 255);
        return y > 0.008856 ? 116 * Math.cbrt(y) - 16 : 903.3 * y;
    }

    private static int chroma(int c) {
        int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
        return Math.max(r, Math.max(g, b)) - Math.min(r, Math.min(g, b));
    }

    private static boolean neutral(int c, double from, double to) {
        if (chroma(c) > 22) return false;
        double l = lstar(c);
        return l >= from && l <= to;
    }

    private static boolean vivid(int c, double from, double to) {
        if (chroma(c) <= 30) return false;
        double l = lstar(c);
        return l >= from && l <= to;
    }

    private static int alpha(int c, int a) { return (a << 24) | (c & 0x00FFFFFF); }

    // ── hook ──────────────────────────────────────────────────────────────────

    /** Che cosa fare con una forma: colore nuovo del riempimento (o null) e se aggiungere il bordo accento. */
    private static final class Change {
        final int color;
        final boolean border;
        /** Bordo a pillola anche se il disegno ha un raggio piu' piccolo (pulsante ritagliato da fuori). */
        boolean pill;

        Change(int color, boolean border) {
            this.color = color;
            this.border = border;
        }
    }

    private static Change shape(int c, boolean stroke, float w, float h, float dp) {
        int a = c >>> 24;
        float wd = w / dp, hd = h / dp;
        if (a == 0) return null;
        if (!stroke && (c & 0x00FFFFFF) == HOLO_PAGE) return new Change(alpha(sPage, a), false);   // tema Holographic
        // interruttori: spenti = contorno e pallino accento su fondo trasparente; accesi = accento con pallino bianco
        boolean track = wd >= 47 && wd <= 54 && hd >= 27 && hd <= 34;
        boolean thumb = wd >= 15 && wd <= 29 && Math.abs(wd - hd) < 1;
        if (track && stroke && neutral(c, 50, 70)) return new Change(sAccent, false);
        if (track && !stroke && neutral(c, 24, 40)) return new Change(0, false);
        if (track && !stroke && vivid(c, 74, 84)) return new Change(sAccent, false);
        if (thumb && !stroke && neutral(c, 50, 70)) return new Change(sAccent, false);
        if (thumb && !stroke && a == 0xFF && vivid(c, 12, 30) && chroma(c) > 80) return new Change(0xFFFFFFFF, false);
        if (stroke) {
            if (!neutral(c, 27, 33)) return null;
            // bordo della barra in basso: accento pieno; gli altri bordini (card interne, etichette) si tolgono
            return wd > 150 && hd > 48 && hd < 64 ? new Change(sAccent, false) : new Change(0, false);
        }
        // pillola del tab attivo (e la sua animazione): accento pieno, icona e scritta bianche
        if (Math.abs(hd - 44) < 2 && wd >= 20 && wd <= 140) return new Change(alpha(sAccent, a), false);
        if (neutral(c, 4.5, 7.5)) return new Change(a == 0xFF ? sPage : sTile, false);        // sfondo / riquadro interno
        if (neutral(c, 8.5, 12) && wd > 250 && hd > 50) return new Change(sPage, true);        // card (tutte le pagine)
        if (neutral(c, 15, 19) && a < 0xC0) return new Change(sPage, false);                   // etichette nel riquadro
        if (neutral(c, 20, 24) && Math.abs(hd - 56) < 4) return new Change(sPage, false);      // barra in basso
        if (vivid(c, 74, 84) && wd > 250 && Math.abs(hd - 56) < 6) {
            Change button = new Change(sPage, true);                                          // pulsante Verifica
            button.pill = true;
            return button;
        }
        if (a < 0xA0 && (c & 0x00FFFFFF) == (sAccent & 0x00FFFFFF)) return new Change(alpha(sAccent, 0x33), false);  // versione
        if (a == 0xFF && vivid(c, 74, 84)) return new Change(sAccent, false);                      // altri riempimenti lilla
        return null;
    }

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lp) throws Throwable {
        final float dp = Resources.getSystem().getDisplayMetrics().density;
        final Paint border = new Paint(Paint.ANTI_ALIAS_FLAG);
        border.setStyle(Paint.Style.STROKE);
        border.setStrokeWidth(1.5f * dp);
        final RectF box = new RectF();
        Class<?> canvas = XposedHelpers.findClass("android.graphics.BaseRecordingCanvas", lp.classLoader);

        XC_MethodHook shapes = new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam p) {
                try {
                    load();
                    Object last = p.args[p.args.length - 1];
                    if (!sReady || !(last instanceof Paint)) return;
                    Paint paint = (Paint) last;
                    Object a0 = p.args[0];
                    float w, h;
                    if (a0 instanceof Float && p.args.length >= 5) {
                        w = (Float) p.args[2] - (Float) a0;
                        h = (Float) p.args[3] - (Float) p.args[1];
                    } else if (a0 instanceof RectF) {
                        w = ((RectF) a0).width();
                        h = ((RectF) a0).height();
                    } else if (a0 instanceof Path) {
                        RectF b = new RectF();
                        ((Path) a0).computeBounds(b, true);
                        w = b.width();
                        h = b.height();
                    } else return;
                    // la sfumatura della card grande: via (resta il fondo con il bordo)
                    if (paint.getShader() != null) return;
                    int old = paint.getColor();
                    Change change = shape(old, paint.getStyle() == Paint.Style.STROKE, w, h, dp);
                    if (change == null) return;
                    p.setObjectExtra("old", old);
                    p.setObjectExtra("change", change);
                    paint.setColor(change.color);
                } catch (Throwable ignored) {}
            }

            @Override protected void afterHookedMethod(MethodHookParam p) {
                try {
                    Change change = (Change) p.getObjectExtra("change");
                    if (change == null) return;
                    ((Paint) p.args[p.args.length - 1]).setColor((Integer) p.getObjectExtra("old"));
                    if (!change.border) return;
                    Canvas cv = (Canvas) p.thisObject;
                    border.setColor(sAccent);
                    float half = border.getStrokeWidth() / 2f;
                    Object a0 = p.args[0];
                    String name = p.method.getName();
                    if (a0 instanceof Path) {
                        cv.drawPath((Path) a0, border);
                        return;
                    }
                    int radius;
                    if (a0 instanceof RectF) {
                        box.set((RectF) a0);
                        radius = 1;
                    } else {
                        box.set((Float) a0, (Float) p.args[1], (Float) p.args[2], (Float) p.args[3]);
                        radius = 4;
                    }
                    box.inset(half, half);
                    // il pulsante e' ritagliato a pillola da fuori (il raggio del disegno e' piu' piccolo): il bordo segue la pillola
                    if (change.pill) cv.drawRoundRect(box, box.height() / 2f, box.height() / 2f, border);
                    else if (name.equals("drawRoundRect")) cv.drawRoundRect(box, (Float) p.args[radius], (Float) p.args[radius + 1], border);
                    else cv.drawRect(box, border);
                } catch (Throwable ignored) {}
            }
        };
        int ok = 0;
        for (String method : new String[]{"drawRect", "drawRoundRect", "drawPath"}) {
            try { ok += XposedBridge.hookAllMethods(canvas, method, shapes).size(); }
            catch (Throwable t) { XposedBridge.log("[ Obsidian ] OtaPulseMod " + method + ": " + t); }
        }

        try {
            ok += XposedBridge.hookAllMethods(canvas, "drawColor", new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam p) {
                    try {
                        load();
                        if (!sReady) return;
                        if (p.args[0] instanceof Integer && (((Integer) p.args[0]) & 0x00FFFFFF) == HOLO_PAGE) {
                            p.args[0] = alpha(sPage, ((Integer) p.args[0]) >>> 24);
                        }
                    } catch (Throwable ignored) {}
                }
            }).size();
        } catch (Throwable t) { XposedBridge.log("[ Obsidian ] OtaPulseMod drawColor: " + t); }

        // scritte: lilla -> accento; scuro "sopra l'accento" (pulsante, pillola) -> bianco
        XC_MethodHook text = new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam p) {
                try {
                    load();
                    Object last = p.args[p.args.length - 1];
                    if (!sReady || !(last instanceof Paint)) return;
                    Paint paint = (Paint) last;
                    int old = paint.getColor(), n = ink(old);
                    if (n == old) return;
                    p.setObjectExtra("old", old);
                    paint.setColor(n);
                } catch (Throwable ignored) {}
            }

            @Override protected void afterHookedMethod(MethodHookParam p) {
                try {
                    Object old = p.getObjectExtra("old");
                    if (old != null) ((Paint) p.args[p.args.length - 1]).setColor((Integer) old);
                } catch (Throwable ignored) {}
            }
        };
        for (String method : new String[]{"drawTextRun", "drawText"}) {
            try { ok += XposedBridge.hookAllMethods(canvas, method, text).size(); }
            catch (Throwable t) { XposedBridge.log("[ Obsidian ] OtaPulseMod " + method + ": " + t); }
        }
        // icone (tinte con un filtro colore)
        try {
            XposedHelpers.findAndHookConstructor(BlendModeColorFilter.class, int.class, BlendMode.class, new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam p) {
                    try {
                        load();
                        if (sReady) p.args[0] = ink((Integer) p.args[0]);
                    } catch (Throwable ignored) {}
                }
            });
            ok++;
        } catch (Throwable t) { XposedBridge.log("[ Obsidian ] OtaPulseMod filter: " + t); }

        // sfumatura viola della card grande -> trasparente
        try {
            XposedBridge.hookAllConstructors(android.graphics.LinearGradient.class, new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam p) {
                    try {
                        load();
                        for (int i = 0; i < p.args.length; i++) {
                            if (sReady && p.args[i] instanceof int[]) {
                                int[] stops = (int[]) p.args[i];
                                int[] copy = null;
                                for (int j = 0; j < stops.length; j++) {
                                    if ((stops[j] & 0x00FFFFFF) != HOLO_PAGE) continue;
                                    if (copy == null) copy = stops.clone();
                                    copy[j] = alpha(sPage, stops[j] >>> 24);
                                }
                                if (copy != null) p.args[i] = copy;
                            }
                            if (sReady && p.args[i] instanceof long[]) {
                                long[] stops = (long[]) p.args[i];
                                long[] copy = null;
                                for (int j = 0; j < stops.length; j++) {
                                    int argb = android.graphics.Color.toArgb(stops[j]);
                                    if ((argb & 0x00FFFFFF) != HOLO_PAGE) continue;
                                    if (copy == null) copy = stops.clone();
                                    copy[j] = android.graphics.Color.pack(alpha(sPage, argb >>> 24));
                                }
                                if (copy != null) p.args[i] = copy;
                            }
                            if (p.args[i] instanceof long[]) {
                                long[] a = (long[]) p.args[i];
                                if (a.length == 3 && neutral(android.graphics.Color.toArgb(a[2]), 8.5, 12)) p.args[i] = new long[a.length];
                            } else if (p.args[i] instanceof int[]) {
                                int[] a = (int[]) p.args[i];
                                if (a.length == 3 && neutral(a[2], 8.5, 12)) p.args[i] = new int[a.length];
                            }
                        }
                    } catch (Throwable ignored) {}
                }
            });
            ok++;
        } catch (Throwable t) { XposedBridge.log("[ Obsidian ] OtaPulseMod gradient: " + t); }
        ok += translate();
        ok += noSupportDialog(lp);
        XposedBridge.log("[ Obsidian ] OtaPulseMod: " + ok + " hooks installed");
    }

    /** Finestra "Sostieni lo sviluppatore": per l'app risulta appena mostrata. Nessun interruttore: vale solo dove
     *  persist.obsidian.ota_nodialog=1, agli altri resta la richiesta dello sviluppatore. */
    private int noSupportDialog(XC_LoadPackage.LoadPackageParam lp) {
        try {
            Class<?> properties = XposedHelpers.findClass("android.os.SystemProperties", lp.classLoader);
            if (!"1".equals(XposedHelpers.callStaticMethod(properties, "get", "persist.obsidian.ota_nodialog"))) return 0;
            return XposedBridge.hookAllMethods(XposedHelpers.findClass("android.app.SharedPreferencesImpl", lp.classLoader),
                    "getLong", new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam p) {
                    if ("last_shown_time".equals(p.args[0])) p.setResult(System.currentTimeMillis());
                }
            }).size();
        } catch (Throwable t) {
            XposedBridge.log("[ Obsidian ] OtaPulseMod dialog: " + t);
            return 0;
        }
    }

    // ── italiano ──────────────────────────────────────────────────────────────

    private static boolean italian() {
        Application app = AndroidAppHelper.currentApplication();
        return app != null && "it".equals(app.getResources().getConfiguration().getLocales().get(0).getLanguage());
    }

    /** La scritta italiana per un testo fisso del codice, o null. Compose passa spesso testi con formattazione
     *  (altezza di riga ecc.): le formattazioni si riportano sul testo nuovo. */
    private static CharSequence code(CharSequence text) {
        String s = text.toString();
        String it = OtaPulseItalian.CODE.get(s);
        if (it == null && s.startsWith("Style: ")) {
            String name = s.substring(7), translated = OtaPulseItalian.CODE.get(name);
            it = "Stile: " + (translated != null ? translated : name);
        }
        if (it == null && s.startsWith("Every ") && s.endsWith("h")) it = "Ogni " + s.substring(6, s.length() - 1) + " h";
        if (it == null || !italian()) return null;
        if (!(text instanceof android.text.Spanned)) return it;
        android.text.Spanned spanned = (android.text.Spanned) text;
        android.text.SpannableString out = new android.text.SpannableString(it);
        for (Object span : spanned.getSpans(0, s.length(), Object.class)) {
            int from = spanned.getSpanStart(span), to = spanned.getSpanEnd(span);
            int newTo = to >= s.length() ? it.length() : Math.min(to, it.length());
            out.setSpan(span, Math.min(from, newTo), newTo, spanned.getSpanFlags(span));
        }
        return out;
    }

    private int translate() {
        int ok = 0;
        // testi delle risorse (l'app li legge con getText / getString)
        try {
            ok += XposedBridge.hookAllMethods(Resources.class, "getText", new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam p) {
                    try {
                        if (p.args.length != 1) return;
                        Resources r = (Resources) p.thisObject;
                        int id = (Integer) p.args[0];
                        if ((id >>> 24) != 0x7f || !"it".equals(r.getConfiguration().getLocales().get(0).getLanguage())) return;
                        String it = OtaPulseItalian.RES.get(r.getResourceEntryName(id));
                        if (it != null) p.setResult(it);
                    } catch (Throwable ignored) {}
                }
            }).size();
        } catch (Throwable t) { XposedBridge.log("[ Obsidian ] OtaPulseMod getText: " + t); }
        // testi fissi: si cambiano dove Android li misura e li impagina (Compose passa di qui)
        XC_MethodHook layout = new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam p) {
                try {
                    if (p.args.length == 0 || !(p.args[0] instanceof CharSequence)) return;
                    CharSequence text = (CharSequence) p.args[0];
                    CharSequence it = code(text);
                    if (it == null) return;
                    // forme (testo, inizio, fine, ...): vale solo per il testo intero
                    if (p.args.length > 2 && p.args[1] instanceof Integer && p.args[2] instanceof Integer) {
                        if ((Integer) p.args[1] != 0 || (Integer) p.args[2] != text.length()) return;
                        p.args[2] = it.length();
                    }
                    p.args[0] = it;
                } catch (Throwable ignored) {}
            }
        };
        try { ok += XposedBridge.hookAllMethods(android.text.StaticLayout.Builder.class, "obtain", layout).size(); }
        catch (Throwable t) { XposedBridge.log("[ Obsidian ] OtaPulseMod StaticLayout: " + t); }
        for (String method : new String[]{"isBoring", "make"}) {
            try { ok += XposedBridge.hookAllMethods(android.text.BoringLayout.class, method, layout).size(); }
            catch (Throwable t) { XposedBridge.log("[ Obsidian ] OtaPulseMod " + method + ": " + t); }
        }
        try { ok += XposedBridge.hookAllConstructors(android.text.BoringLayout.class, layout).size(); }
        catch (Throwable t) { XposedBridge.log("[ Obsidian ] OtaPulseMod BoringLayout: " + t); }
        try { ok += XposedBridge.hookAllMethods(android.text.Layout.class, "getDesiredWidth", layout).size(); }
        catch (Throwable t) { XposedBridge.log("[ Obsidian ] OtaPulseMod width: " + t); }
        return ok;
    }

    private static int ink(int c) {
        if ((c >>> 24) != 0xFF) return c;
        if (vivid(c, 74, 84)) return sAccent;
        if (vivid(c, 12, 46)) return 0xFFFFFFFF;
        return c;
    }
}
