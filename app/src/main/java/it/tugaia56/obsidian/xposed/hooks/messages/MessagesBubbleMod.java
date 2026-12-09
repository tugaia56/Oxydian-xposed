package it.tugaia56.obsidian.xposed.hooks.messages;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.SystemClock;

import it.tugaia56.obsidian.xposed.bridge.XC_MethodHook;
import it.tugaia56.obsidian.xposed.bridge.XposedBridge;
import it.tugaia56.obsidian.xposed.bridge.XposedHelpers;
import it.tugaia56.obsidian.xposed.bridge.XC_LoadPackage;
import it.tugaia56.obsidian.xposed.XposedMods;

/**
 * Google Messaggi: bolle della chat. La chat e' scritta in Compose, quindi i colori delle bolle non
 * passano dalle risorse (verificato provando oltre 140 colori con overlay: nessun effetto). Si
 * lavora a livello di disegno: Compose, alla fine, chiama Canvas.drawRoundRect/drawPath.
 *
 * Misurato sul telefono: le bolle sono forme riempite con angoli di 20 dp; quelle ricevute (IN)
 * hanno il colore scuro del tema, quelle inviate (OUT) un grigio chiaro.
 *
 *  - Colore delle bolle inviate: stock / scuro come le IN / accento al 50%.
 *  - Bordo sottile attorno a tutte le bolle (bianco sulle IN, accento sulle OUT).
 *  - Angolo a punta (0 dp): in basso a destra sulle OUT, in basso a sinistra sulle IN.
 *
 * Le scelte arrivano da proprieta' di sistema (persist.obsidian.msg_*), perche' l'app Messaggi non
 * vede le preferenze di Oxydian (stesso metodo usato dagli hook SystemUI per gli stili).
 */
public class MessagesBubbleMod extends XposedMods {

    public static final String PKG = "com.google.android.apps.messaging";
    public static final String PROP_OUT = "persist.obsidian.msg_out_dark";   // "0" stock, "1" scure come le IN, "2" accento al 50%, "3" colore scelto
    public static final String PROP_OUT_COLOR = "persist.obsidian.msg_out_color";  // ARGB (intero), usato con modo 3
    public static final String PROP_IN_COLOR = "persist.obsidian.msg_in_color";    // "0" = originale, altrimenti ARGB (intero)
    public static final String PROP_BORDER = "persist.obsidian.msg_border";  // "0" spento, "1".."8" spessore (mezzi dp)
    public static final String PROP_TAIL = "persist.obsidian.msg_tail";      // "1" angolo a punta
    public static final String PROP_BORDER_IN = "persist.obsidian.msg_border_in";   // "accent" o colore ARGB (intero)
    public static final String PROP_BORDER_OUT = "persist.obsidian.msg_border_out"; // "accent" o colore ARGB (intero)

    private static final int DEFAULT_IN_COLOR = 0xFF1C2029;
    private static final float BUBBLE_RADIUS_DP = 20f;

    private volatile int mInColor = DEFAULT_IN_COLOR;
    private volatile int mOutMode = 2;
    private volatile int mOutCustom = 0xFF2B2F3A;
    private volatile int mInCustom = 0;   // 0 = colore originale delle bolle ricevute
    private volatile int mBorderHalfDp = 2;
    private volatile boolean mTail = true;
    private long mPropsAt = 0;
    private Paint mStroke;
    private Paint mStrokeIn;
    private int mStrokeColor = it.tugaia56.obsidian.xposed.utils.AccentUtil.themeAccent(0xFF908DFF);      // accento dell'utente
    private volatile int mBorderInColor = 0xFFFFFFFF;
    private volatile int mBorderOutColor = it.tugaia56.obsidian.xposed.utils.AccentUtil.themeAccent(0xFF908DFF);
    private float mDensity = 3f;
    private final ThreadLocal<Boolean> mBusy = new ThreadLocal<>();
    // Testo delle bolle inviate: quando la bolla cambia colore, il testo (scuro) va reso chiaro.
    // mInOut = l'ultima forma grande disegnata e' una bolla OUT; mLastIn = e' una bolla IN.
    private volatile boolean mInOut = false;
    private volatile boolean mLastIn = false;
    private volatile int mInText = 0xFFEAEAFC;
    // Colori scuri del testo visti dentro le bolle OUT: se l'app ridisegna solo il testo (senza la bolla),
    // il testo con uno di questi colori va comunque schiarito.
    private final java.util.Set<Integer> mOutText = java.util.concurrent.ConcurrentHashMap.newKeySet();

    public MessagesBubbleMod(Context context) {
        super(context);
    }

    @Override
    public void updatePrefs(String... Key) {}

    @Override
    public boolean listensTo(String packageName) {
        return PKG.equals(packageName);
    }

    private static String prop(String key, String def) {
        try {
            Class<?> sp = Class.forName("android.os.SystemProperties");
            return (String) XposedHelpers.callStaticMethod(sp, "get", key, def);
        } catch (Throwable t) {
            return def;
        }
    }

    private static int intProp(String key, int def, int min, int max) {
        try {
            return Math.max(min, Math.min(max, Integer.parseInt(prop(key, String.valueOf(def)))));
        } catch (NumberFormatException e) {
            return def;
        }
    }

    private void refreshProps() {
        long now = SystemClock.elapsedRealtime();
        if (now - mPropsAt < 2000) return;
        mPropsAt = now;
        mOutMode = intProp(PROP_OUT, 2, 0, 3);
        try {
            int oc = Integer.parseInt(prop(PROP_OUT_COLOR, "0"));
            if (oc != 0) mOutCustom = (oc >>> 24) == 0 ? (0xFF000000 | oc) : oc;
        } catch (NumberFormatException ignored) {}
        try {
            int ic = Integer.parseInt(prop(PROP_IN_COLOR, "0"));
            mInCustom = ic == 0 ? 0 : (0xFF000000 | ic);
        } catch (NumberFormatException e) {
            mInCustom = 0;
        }
        mBorderHalfDp = intProp(PROP_BORDER, 2, 0, 8);
        mTail = intProp(PROP_TAIL, 1, 0, 1) == 1;
        try {
            mDensity = Resources.getSystem().getDisplayMetrics().density;
            // Accento scelto dall'utente: Oxydian lo salva anche in questa proprieta' (leggibile da ogni processo)
            int c = 0;
            try {
                String a1 = prop("persist.obsidian.dst.a1", "");
                if (!a1.isEmpty()) c = 0xFF000000 | Integer.parseInt(a1);
            } catch (NumberFormatException ignored) {}
            if (c == 0) {
                Resources r = Resources.getSystem();
                int id = r.getIdentifier("accent_material_dark", "color", "android");
                c = id != 0 ? r.getColor(id, null) : it.tugaia56.obsidian.xposed.utils.AccentUtil.themeAccent(0xFF908DFF);
            }
            if (c != mStrokeColor) {
                mStrokeColor = c;
            }
        } catch (Throwable ignored) {}
        mBorderInColor = borderColor(prop(PROP_BORDER_IN, "-1"), 0xFFFFFFFF);
        mBorderOutColor = borderColor(prop(PROP_BORDER_OUT, "accent"), mStrokeColor);
    }

    /** "accent" = colore di accento; altrimenti un colore ARGB scritto come intero. */
    private int borderColor(String v, int def) {
        if (v == null || v.isEmpty()) return def;
        if ("accent".equals(v)) return mStrokeColor;
        try {
            return 0xFF000000 | Integer.parseInt(v);
        } catch (NumberFormatException e) {
            return def;
        }
    }

    /** Colore con cui si disegna la bolla OUT: scuro come le IN, oppure accento al 50% di trasparenza. */
    private int outFill() {
        if (mOutMode == 2) return (0x80 << 24) | (mStrokeColor & 0xFFFFFF);
        if (mOutMode == 3) return mOutCustom;
        return mInCustom != 0 ? mInCustom : mInColor;
    }

    /** Colore con cui disegnare una bolla (IN o OUT) data la sua tinta originale. */
    private int fillFor(boolean in, int orig) {
        if (in) return mInCustom != 0 ? mInCustom : orig;
        return mOutMode != 0 ? outFill() : orig;
    }

    /** Luminosita' di un colore (anche semitrasparente) disegnato sopra lo sfondo scuro della chat. */
    private static float effLuma(int c) {
        float a = Color.alpha(c) / 255f;
        int bg = 0xFF0F131D;
        int r = Math.round(Color.red(c) * a + Color.red(bg) * (1 - a));
        int g = Math.round(Color.green(c) * a + Color.green(bg) * (1 - a));
        int b = Math.round(Color.blue(c) * a + Color.blue(bg) * (1 - a));
        return luma(Color.rgb(r, g, b));
    }

    private static float luma(int c) {
        return (0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)) / 255f;
    }

    /** Forma di una bolla: riempita, opaca, angoli ~20 dp, abbastanza grande. */
    private boolean isBubbleRR(Paint p, float w, float h, float rx, float ry) {
        if (p.getStyle() != Paint.Style.FILL || p.getShader() != null) return false;
        float r = BUBBLE_RADIUS_DP * mDensity;
        if (Math.abs(rx - r) > 3f || Math.abs(ry - r) > 3f) return false;
        return w >= 100 && h >= 50 && Color.alpha(p.getColor()) == 255;
    }

    private boolean isOutColor(int c) {
        float l = luma(c);
        return l > 0.7f && l < 0.97f;
    }

    private boolean isInColor(int c) {
        int rgb = c & 0xFFFFFF;
        return rgb != 0 && luma(c) < 0.25f;
    }

    /** Bordo: bianco sulle bolle ricevute (IN), colore di accento su quelle inviate (OUT). */
    private Paint stroke(boolean inBubble) {
        if (mStroke == null) {
            Paint s = new Paint(Paint.ANTI_ALIAS_FLAG);
            s.setStyle(Paint.Style.STROKE);
            mStroke = s;
        }
        if (mStrokeIn == null) {
            Paint s = new Paint(Paint.ANTI_ALIAS_FLAG);
            s.setStyle(Paint.Style.STROKE);
            mStrokeIn = s;
        }
        Paint out = inBubble ? mStrokeIn : mStroke;
        out.setColor(inBubble ? mBorderInColor : mBorderOutColor);
        out.setStrokeWidth(Math.max(1f, mBorderHalfDp * 0.5f * mDensity));
        return out;
    }

    /** Rettangolo con raggi diversi per angolo (alto-sx, alto-dx, basso-dx, basso-sx). */
    private static Path roundPath(float l, float t, float r, float b, float tl, float tr, float br, float bl) {
        Path p = new Path();
        p.addRoundRect(new RectF(l, t, r, b), new float[]{tl, tl, tr, tr, br, br, bl, bl}, Path.Direction.CW);
        return p;
    }

    /** Forma e bordo di una bolla con angoli uguali da rx; l'angolo a punta (se attivo) vale 0. */
    private Path[] bubbleShapes(float l, float t, float r, float b, float rx, boolean in, boolean[] join) {
        // angoli: alto-sx, alto-dx, basso-dx, basso-sx. "join" = angoli di unione tra bolle consecutive (0 dp)
        float tl = join != null && join[0] ? 0f : rx;
        float tr = join != null && join[1] ? 0f : rx;
        float br = join != null && join[2] ? 0f : rx;
        float bl = join != null && join[3] ? 0f : rx;
        if (mTail) { if (in) bl = 0f; else br = 0f; }
        float inset = stroke(in).getStrokeWidth() / 2f;
        Path shape = roundPath(l, t, r, b, tl, tr, br, bl);
        Path border = roundPath(l + inset, t + inset, r - inset, b - inset,
                tl == 0f ? 0f : Math.max(0f, tl - inset), tr == 0f ? 0f : Math.max(0f, tr - inset),
                br == 0f ? 0f : Math.max(0f, br - inset), bl == 0f ? 0f : Math.max(0f, bl - inset));
        return new Path[]{shape, border};
    }

    /** Angoli "piccoli" (di serie, per le bolle consecutive) del percorso originale: alto-sx, alto-dx, basso-dx, basso-sx. */
    private boolean[] smallCorners(Path path, RectF b) {
        boolean[] out = new boolean[4];
        float s = 3f * mDensity;
        RectF[] sq = {
                new RectF(b.left, b.top, b.left + s, b.top + s),
                new RectF(b.right - s, b.top, b.right, b.top + s),
                new RectF(b.right - s, b.bottom - s, b.right, b.bottom),
                new RectF(b.left, b.bottom - s, b.left + s, b.bottom)};
        for (int i = 0; i < 4; i++) {
            try {
                Path q = new Path();
                q.addRect(sq[i], Path.Direction.CW);
                Path inter = new Path();
                out[i] = inter.op(path, q, Path.Op.INTERSECT) && !inter.isEmpty();
            } catch (Throwable ignored) {}
        }
        return out;
    }

    private void markBubble(boolean in) {
        mInOut = !in;
        mLastIn = in;
    }

    /** Disegna riempimento (eventualmente ricolorato) e bordo di una bolla gia' trasformata. */
    private void drawBubble(Canvas canvas, Path shape, Path borderShape, Paint p, int origColor, boolean in) {
        mBusy.set(Boolean.TRUE);
        try {
            int fillColor = fillFor(in, origColor);
            p.setColor(fillColor);
            canvas.drawPath(shape, p);
            p.setColor(origColor);
            if (mBorderHalfDp > 0) canvas.drawPath(borderShape, stroke(in));
        } finally {
            mBusy.remove();
        }
    }

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) throws Throwable {
        XC_MethodHook roundRect = new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                try {
                    if (mBusy.get() != null) return;
                    refreshProps();
                    Object[] a = param.args;
                    Paint p;
                    float l, t, r, b, rx, ry;
                    if (a.length == 7 && a[6] instanceof Paint) {
                        p = (Paint) a[6];
                        l = (Float) a[0]; t = (Float) a[1]; r = (Float) a[2]; b = (Float) a[3];
                        rx = (Float) a[4]; ry = (Float) a[5];
                    } else if (a.length == 4 && a[0] instanceof RectF && a[3] instanceof Paint) {
                        p = (Paint) a[3];
                        RectF rc = (RectF) a[0];
                        l = rc.left; t = rc.top; r = rc.right; b = rc.bottom;
                        rx = (Float) a[1]; ry = (Float) a[2];
                    } else return;
                    float w = r - l, h = b - t;
                    boolean large = p.getStyle() == Paint.Style.FILL && p.getShader() == null && w >= 100 && h >= 50;
                    int c = p.getColor();
                    if (!isBubbleRR(p, w, h, rx, ry) || (!isInColor(c) && !isOutColor(c))) {
                        if (large) { mInOut = false; mLastIn = false; }
                        return;
                    }
                    boolean in = isInColor(c);
                    if (in) mInColor = c;
                    markBubble(in);
                    int fill = fillFor(in, c);
                    if (!mTail && mBorderHalfDp <= 0) {
                        if (fill != c) { param.setObjectExtra("oc", c); p.setColor(fill); }
                        return;
                    }
                    // Forma propria: angoli uguali + angolo a punta + bordo. Si disegna qui e si salta l'originale.
                    Path[] sh = bubbleShapes(l, t, r, b, rx, in, null);
                    drawBubble((Canvas) param.thisObject, sh[0], sh[1], p, c, in);
                    param.setResult(null);
                } catch (Throwable ignored) {}
            }

            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                try {
                    Object oc = param.getObjectExtra("oc");
                    if (oc == null) return;
                    Object[] a = param.args;
                    Paint p = a.length == 7 ? (Paint) a[6] : (Paint) a[3];
                    p.setColor((Integer) oc);
                } catch (Throwable ignored) {}
            }
        };
        XC_MethodHook drawPath = new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                try {
                    if (mBusy.get() != null) return;
                    refreshProps();
                    if (param.args.length != 2 || !(param.args[0] instanceof Path) || !(param.args[1] instanceof Paint))
                        return;
                    Path path = (Path) param.args[0];
                    Paint p = (Paint) param.args[1];
                    int c = p.getColor();
                    RectF b = new RectF();
                    boolean bubble = isBubblePath(p, path, b);
                    if (!bubble) {
                        if (p.getStyle() == Paint.Style.FILL && p.getShader() == null) {
                            path.computeBounds(b, true);
                            if (b.width() >= 100 && b.height() >= 50) { mInOut = false; mLastIn = false; }
                        }
                        return;
                    }
                    boolean in = isInColor(c);
                    if (in) mInColor = c;
                    markBubble(in);
                    int fill = fillFor(in, c);
                    if (!mTail && mBorderHalfDp <= 0) {
                        if (fill != c) { param.setObjectExtra("oc", c); p.setColor(fill); }
                        return;
                    }
                    // Bolle consecutive (forma "a percorso"): gli angoli piccoli di serie (unione) diventano 0 dp,
                    // gli altri 20 dp, piu' l'angolo a punta.
                    float rr = Math.min(BUBBLE_RADIUS_DP * mDensity, Math.min(b.width(), b.height()) / 2f);
                    Path[] sh = bubbleShapes(b.left, b.top, b.right, b.bottom, rr, in, smallCorners(path, b));
                    drawBubble((Canvas) param.thisObject, sh[0], sh[1], p, c, in);
                    param.setResult(null);
                } catch (Throwable ignored) {}
            }

            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                try {
                    Object oc = param.getObjectExtra("oc");
                    if (oc == null) return;
                    ((Paint) param.args[1]).setColor((Integer) oc);
                } catch (Throwable ignored) {}
            }
        };
        XC_MethodHook text = new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                try {
                    if (mBusy.get() != null || param.args.length == 0) return;
                    Object last = param.args[param.args.length - 1];
                    if (!(last instanceof Paint)) return;
                    Paint p = (Paint) last;
                    int c = p.getColor();
                    if (Color.alpha(c) != 255) return;
                    if (isOnAccent(p)) {
                        param.setObjectExtra("tc", c);
                        p.setColor(0xFFFFFFFF);
                        return;
                    }
                    if (mLastIn && !mInOut && luma(c) > 0.85f) {
                        mInText = c;                       // colore del testo delle bolle ricevute
                        // bolla ricevuta con un colore scelto e chiaro: il testo chiaro diventa scuro
                        if (mInCustom != 0 && effLuma(mInCustom) >= 0.6f) {
                            param.setObjectExtra("tc", c);
                            p.setColor(0xFF1B1B1F);
                        }
                    } else if (mOutMode != 0 && luma(c) < 0.45f) {
                        if (mInOut) mOutText.add(c);       // testo scuro dentro una bolla OUT: lo impariamo
                        // se la bolla OUT e' scura il testo scuro originale diventa chiaro; se e' chiara resta com'e'
                        if ((mInOut || mOutText.contains(c)) && effLuma(outFill()) < 0.5f) {
                            param.setObjectExtra("tc", c);
                            p.setColor(mInText);
                        }
                    }
                } catch (Throwable ignored) {}
            }

            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                try {
                    Object tc = param.getObjectExtra("tc");
                    if (tc == null) return;
                    ((Paint) param.args[param.args.length - 1]).setColor((Integer) tc);
                } catch (Throwable ignored) {}
            }
        };
        // Fondo della chat e pannelli del "Tema della chat" (senza immagine): colori calcolati dall'app, tinta viola/blu.
        // Grandi forme piene e scure diventano il background_dark del Theme.
        XC_MethodHook surface = new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                try {
                    if (mBusy.get() != null) return;
                    Object[] a = param.args;
                    if (a.length == 0 || !(a[a.length - 1] instanceof Paint)) return;
                    Paint p = (Paint) a[a.length - 1];
                    float w, h;
                    String name = param.method.getName();
                    if (a[0] instanceof Path) {
                        RectF b = new RectF();
                        ((Path) a[0]).computeBounds(b, true);
                        w = b.width(); h = b.height();
                    } else if (a[0] instanceof RectF) {
                        w = ((RectF) a[0]).width(); h = ((RectF) a[0]).height();
                    } else if (a[0] instanceof android.graphics.Rect) {
                        w = ((android.graphics.Rect) a[0]).width(); h = ((android.graphics.Rect) a[0]).height();
                    } else if (a.length >= 5 && a[0] instanceof Float) {
                        w = (Float) a[2] - (Float) a[0]; h = (Float) a[3] - (Float) a[1];
                    } else return;
                    // pagina "Tema della chat": e' una finestra (dialog) larga ~90% e i suoi fondi coprono tutto, bordo compreso.
                    // Dopo ogni fondo largo quanto la finestra si ridisegnano le linee dei lati (e sopra/sotto per il fondo intero).
                    {
                        android.util.DisplayMetrics dm = Resources.getSystem().getDisplayMetrics();
                        if (p.getStyle() == Paint.Style.FILL && w >= dm.widthPixels * 0.85f && w < dm.widthPixels - 4
                                && h >= dm.heightPixels * 0.04f && (isChatSurface(p, w, h) || p.getColor() == backgroundDark())) {
                            RectF bx = new RectF();
                            if (a[0] instanceof Path) ((Path) a[0]).computeBounds(bx, true);
                            else if (a[0] instanceof RectF) bx.set((RectF) a[0]);
                            else if (a[0] instanceof android.graphics.Rect) bx.set((android.graphics.Rect) a[0]);
                            else bx.set((Float) a[0], (Float) a[1], (Float) a[2], (Float) a[3]);
                            param.setObjectExtra("edge", new float[]{bx.left, bx.top, bx.right, bx.bottom, h >= dm.heightPixels * 0.85f ? 1f : 0f});
                        }
                    }
                    // barra di scrittura: pillola piena (angoli = meta' altezza), larga, scura
                    if (name.equals("drawRoundRect") && p.getStyle() == Paint.Style.FILL && p.getShader() == null
                            && Color.alpha(p.getColor()) == 255 && (p.getColor() & 0xFFFFFF) != 0 && luma(p.getColor()) < 0.25f) {
                        float rx = a.length == 7 ? (Float) a[4] : (Float) a[1];
                        android.util.DisplayMetrics dm = Resources.getSystem().getDisplayMetrics();
                        if (h >= 100 * dm.density / 3f && w >= dm.widthPixels * 0.5f && rx >= h / 2f - 3f) {
                            int bg = backgroundDark();
                            if (bg != 0) {
                                float[] box = a.length == 7
                                        ? new float[]{(Float) a[0], (Float) a[1], (Float) a[2], (Float) a[3], rx}
                                        : new float[]{((RectF) a[0]).left, ((RectF) a[0]).top, ((RectF) a[0]).right, ((RectF) a[0]).bottom, rx};
                                param.setObjectExtra("sc", p.getColor());
                                param.setObjectExtra("pill", box);
                                p.setColor(bg);
                                return;
                            }
                        }
                    }
                    if (!isChatSurface(p, w, h)) {
                        // testo e icone scuri sui pulsanti d'accento (es. "Scegli una foto"): bianchi
                        if (isOnAccent(p)) {
                            param.setObjectExtra("sc", p.getColor());
                            p.setColor(0xFFFFFFFF);
                        }
                        return;
                    }
                    // le bolle (anche grandi) non sono fondi: le gestiscono gli altri hook
                    if (a[0] instanceof Path && isBubblePath(p, (Path) a[0], new RectF())) return;
                    if (name.equals("drawRoundRect")) {
                        float rx = a.length == 7 ? (Float) a[4] : (Float) a[1], ry = a.length == 7 ? (Float) a[5] : (Float) a[2];
                        if (isBubbleRR(p, w, h, rx, ry)) return;
                    }
                    int bg = backgroundDark();
                    if (bg == 0) return;
                    param.setObjectExtra("sc", p.getColor());
                    p.setColor((p.getColor() & 0xFF000000) | (bg & 0xFFFFFF));
                    logSurface(name, (Integer) param.getObjectExtra("sc"), w, h);
                } catch (Throwable ignored) {}
            }

            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                try {
                    Object edge = param.getObjectExtra("edge");
                    if (edge != null && mBorderHalfDp > 0) {
                        float[] e = (float[]) edge;
                        Paint st = stroke(false);
                        float sw = st.getStrokeWidth();
                        Paint fill = new Paint(st);
                        fill.setStyle(Paint.Style.FILL);
                        Canvas cv = (Canvas) param.thisObject;
                        mBusy.set(Boolean.TRUE);
                        try {
                            cv.drawRect(e[0], e[1], e[0] + sw, e[3], fill);
                            cv.drawRect(e[2] - sw, e[1], e[2], e[3], fill);
                            if (e[4] > 0f) {
                                cv.drawRect(e[0], e[1], e[2], e[1] + sw, fill);
                                cv.drawRect(e[0], e[3] - sw, e[2], e[3], fill);
                            }
                        } finally {
                            mBusy.remove();
                        }
                    }
                    Object sc = param.getObjectExtra("sc");
                    if (sc == null) return;
                    ((Paint) param.args[param.args.length - 1]).setColor((Integer) sc);
                    Object pill = param.getObjectExtra("pill");
                    if (pill != null && mBorderHalfDp > 0) {   // bordo d'accento (stesso spessore e colore dei bordi delle bolle)
                        float[] b = (float[]) pill;
                        Paint st = stroke(false);
                        float in = st.getStrokeWidth() / 2f;
                        mBusy.set(Boolean.TRUE);
                        try {
                            ((Canvas) param.thisObject).drawRoundRect(b[0] + in, b[1] + in, b[2] - in, b[3] - in,
                                    Math.max(0f, b[4] - in), Math.max(0f, b[4] - in), st);
                        } finally {
                            mBusy.remove();
                        }
                    }
                } catch (Throwable ignored) {}
            }
        };
        // Icone (bitmap con filtro colore): quelle scure sui pulsanti d'accento diventano bianche
        XC_MethodHook bitmapTint = new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                try {
                    if (param.args.length == 0 || !(param.args[param.args.length - 1] instanceof Paint)) return;
                    Paint p = (Paint) param.args[param.args.length - 1];
                    android.graphics.ColorFilter f = p.getColorFilter();
                    if (f == null) return;
                    int c = ((Number) XposedHelpers.callMethod(f, "getColor")).intValue();
                    Paint t = new Paint();
                    t.setColor(c);
                    if (!isOnAccent(t)) return;
                    param.setObjectExtra("cf", f);
                    p.setColorFilter(new android.graphics.PorterDuffColorFilter(0xFFFFFFFF, android.graphics.PorterDuff.Mode.SRC_IN));
                } catch (Throwable ignored) {}
            }

            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                try {
                    Object f = param.getObjectExtra("cf");
                    if (f != null) ((Paint) param.args[param.args.length - 1]).setColorFilter((android.graphics.ColorFilter) f);
                } catch (Throwable ignored) {}
            }
        };
        XC_MethodHook colorFill = new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                try {
                    if (mBusy.get() != null || param.args.length == 0 || !(param.args[0] instanceof Integer)) return;
                    int c = (Integer) param.args[0];
                    Paint t = new Paint();
                    t.setColor(c);
                    android.util.DisplayMetrics dm = Resources.getSystem().getDisplayMetrics();
                    if (!isChatSurface(t, dm.widthPixels, dm.heightPixels)) return;
                    int bg = backgroundDark();
                    if (bg != 0) param.args[0] = bg;
                } catch (Throwable ignored) {}
            }
        };
        for (String cls : new String[]{"android.graphics.Canvas", "android.graphics.BaseRecordingCanvas",
                "android.graphics.RecordingCanvas"}) {
            try {
                Class<?> c = Class.forName(cls, false, lpparam.classLoader);
                XposedBridge.hookAllMethods(c, "drawColor", colorFill);
                XposedBridge.hookAllMethods(c, "drawBitmap", bitmapTint);
                XposedBridge.hookAllMethods(c, "drawRect", surface);
                XposedBridge.hookAllMethods(c, "drawRoundRect", surface);
                XposedBridge.hookAllMethods(c, "drawPath", surface);
                XposedBridge.hookAllMethods(c, "drawRoundRect", roundRect);
                XposedBridge.hookAllMethods(c, "drawPath", drawPath);
                XposedBridge.hookAllMethods(c, "drawText", text);
                XposedBridge.hookAllMethods(c, "drawTextRun", text);
            } catch (Throwable t) {
                XposedBridge.log("[ Obsidian ] MessagesBubbleMod: " + cls + " not hooked: " + t);
            }
        }
        XposedBridge.log("[ Obsidian ] MessagesBubbleMod: hooks installed in " + PKG);
    }

    private volatile int mBgDark = 0;
    private long mBgAt = 0;
    private final java.util.Set<Integer> mLogged = java.util.concurrent.ConcurrentHashMap.newKeySet();

    /** system_background_dark: il colore di sfondo scelto nel Theme (letto dal sistema, mai fisso). */
    private int backgroundDark() {
        long now = SystemClock.elapsedRealtime();
        if (mBgDark != 0 && now - mBgAt < 5000) return mBgDark;
        mBgAt = now;
        try {
            int id = Resources.getSystem().getIdentifier("system_background_dark", "color", "android");
            // le risorse dell'app (con gli overlay del Theme), non quelle nude del sistema
            Object app = XposedHelpers.callStaticMethod(Class.forName("android.app.ActivityThread"), "currentApplication");
            Resources r = app instanceof Context ? ((Context) app).getResources() : Resources.getSystem();
            if (id != 0) mBgDark = r.getColor(id, null);
        } catch (Throwable ignored) {}
        return mBgDark;
    }

    /** Grande forma piena, opaca, scura (o blu saturo come il pannello Colori/Sfondi), che non e' una bolla. */
    private boolean isChatSurface(Paint p, float w, float h) {
        try {
            if (p.getStyle() != Paint.Style.FILL || p.getShader() != null) return false;
            int c = p.getColor();
            if (Color.alpha(c) < 0xE0) return false;           // la barra in basso e' al 96%
            int rgb = c & 0xFFFFFF;
            if (rgb == 0) return false;                       // nero puro: video, immagini
            android.util.DisplayMetrics dm = Resources.getSystem().getDisplayMetrics();
            boolean big = w >= dm.widthPixels * 0.5f && h >= dm.heightPixels * 0.15f;
            boolean band = w >= dm.widthPixels * 0.85f && h >= dm.heightPixels * 0.04f;   // testata, barra in basso
            if (!big && !band) return false;
            int max = Math.max(Color.red(c), Math.max(Color.green(c), Color.blue(c)));
            int min = Math.min(Color.red(c), Math.min(Color.green(c), Color.blue(c)));
            float l = (max + min) / 510f;
            float s = max == min ? 0f : (max - min) / (float) (l > 0.5f ? 510 - max - min : max + min);
            if (!(l <= 0.2f || (s >= 0.9f && l <= 0.35f))) return false;
            return c != backgroundDark();
        } catch (Throwable t) {
            return false;
        }
    }

    /** Blu/viola saturo e scuro (il colore "sopra l'accento" dell'app, #1d00a5): non e' un fondo ne' una bolla. */
    private static boolean isOnAccent(Paint p) {
        try {
            int c = p.getColor();
            if (Color.alpha(c) != 255 || p.getShader() != null) return false;
            int max = Math.max(Color.red(c), Math.max(Color.green(c), Color.blue(c)));
            int min = Math.min(Color.red(c), Math.min(Color.green(c), Color.blue(c)));
            if (max == min) return false;
            float l = (max + min) / 510f;
            float s = (max - min) / (float) (l > 0.5f ? 510 - max - min : max + min);
            return s >= 0.9f && l <= 0.35f && Color.blue(c) == max;
        } catch (Throwable t) {
            return false;
        }
    }

    private void logSurface(String method, int color, float w, float h) {
        if (mLogged.add(color)) {
            XposedBridge.log("[ Obsidian ] MessagesBubbleMod: surface " + method + " #" + Integer.toHexString(color)
                    + " " + (int) w + "x" + (int) h + " -> background_dark");
        }
    }

    /** Percorso riempito, opaco, di dimensioni da bolla (le icone sono bianche pure e quadrate). */
    private boolean isBubblePath(Paint p, Path path, RectF out) {
        if (p.getStyle() != Paint.Style.FILL || p.getShader() != null || Color.alpha(p.getColor()) != 255)
            return false;
        int c = p.getColor();
        if (!isInColor(c) && !isOutColor(c)) return false;
        path.computeBounds(out, true);
        return out.width() >= 100 && out.height() >= 50 && out.height() < 1200;
    }
}
