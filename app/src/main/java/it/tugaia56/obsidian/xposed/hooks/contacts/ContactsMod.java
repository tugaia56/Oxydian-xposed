package it.tugaia56.obsidian.xposed.hooks.contacts;

import android.util.SparseIntArray;
import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Resources;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.ImageView;

import it.tugaia56.obsidian.xposed.bridge.XC_MethodHook;
import it.tugaia56.obsidian.xposed.bridge.XposedBridge;
import it.tugaia56.obsidian.xposed.bridge.XposedHelpers;
import it.tugaia56.obsidian.xposed.bridge.XC_LoadPackage;
import it.tugaia56.obsidian.xposed.XposedMods;

/**
 * Google Contatti. L'app dichiara una sola risorsa "overlayable" (e non e' un colore), quindi gli
 * overlay di Oxydian Theme non possono cambiarla (STATE_NO_IDMAP: "no resources were overlaid").
 * Si lavora quindi da dentro l'app:
 *  - l'elenco dei contatti e' scritto in Compose: i colori non passano dalle risorse, quindi (come per
 *    le bolle di Messaggi) si interviene sul disegno, Canvas.drawRoundRect/drawPath: le card larghe e
 *    scure prendono lo sfondo scelto, e con "con bordo" un bordo nell'accento;
 *  - pulsante +: View normale, si tinge con l'accento da un listener di layout; la pillola della scheda
 *    selezionata si riconosce dal disegno (piena, 56 x 32 dp) e prende l'accento;
 *  - aggancio di Resources.getColor per i colori dinamici dell'app (hookColors);
 *  - il lilla "secondary" di sistema (scritte e stella di "Preferiti", lettere) non passa da getColor:
 *    si sostituisce al momento del disegno, come il blu fisso; lo stesso per il rosa "tertiary" (nuvoletta
 *    della sincronizzazione nella scheda Organizza);
 *  - la card "E' il compleanno di..." nella scheda di un contatto (rosa "tertiary container") diventa una card come le
 *    altre, il suo pulsante accento al 20% e le scritte scure sopra il rosa diventano chiare;
 *  - le righe di "Recenti" (scheda In evidenza) sono rettangoli semplici in surface_bright: prendono lo stesso
 *    fondo delle card, e il bordo si mette come primo piano della riga, con gli angoli del gruppo.
 *
 * La scelta delle card (con/senza bordo) e' quella unica per tutte le app ({@link it.tugaia56.obsidian.xposed.utils.CardStyle}).
 * Serve la spunta su Contatti nell'ambito di Oxydian in LSPosed.
 */
public class ContactsMod extends XposedMods {

    public static final String PKG = "com.google.android.contacts";
    private static final int BLUE_GRAY_DARK = 0xFF1B2029;

    private volatile boolean mBorder = true;
    private volatile int mAccent = it.tugaia56.obsidian.xposed.utils.AccentUtil.themeAccent(0xFF908DFF);
    private volatile int mFillNoBorder = 0xFF2B2F3A;
    private long mPropsAt = 0;
    private volatile int mBg = BLUE_GRAY_DARK;          // sfondo del Theme (system_background_dark)
    private volatile int mContainer = 0;                // colore "contenitore" che l'app usa come sfondo (system_surface_container_dark)
    private static final int APP_BLUE = 0xFF0091FF;     // blu fisso di icona e scritta della scheda selezionata
    private volatile int mSecondary = 0;                // lilla "secondary" di sistema (scritte e stella dell'elenco)
    private volatile int mBright = 0;                   // surface_bright di sistema (righe di "Recenti")
    private volatile int mTertiary = 0;                 // rosa "tertiary" di sistema (nuvoletta in Organizza)
    private volatile int mTertiaryBox = 0;              // rosa pieno della card del compleanno (tertiary container)
    private volatile int mOnTertiary = 0, mOnTertiaryBox = 0;   // scritte scure sopra il rosa
    private volatile int mText = 0xFFEAE1FF;            // scritte normali (on_surface)
    private float mDensity = 3f;
    private float mScreenW = 1080f;
    private Paint mStroke;
    private final ThreadLocal<Boolean> mBusy = new ThreadLocal<>();

    public ContactsMod(Context context) {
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

    /** Accento scelto dall'utente (Oxydian lo scrive in una proprieta' leggibile da ogni processo). */
    static int accent() {
        try {
            String a1 = prop("persist.obsidian.dst.a1", "");
            if (!a1.isEmpty()) return 0xFF000000 | Integer.parseInt(a1);
        } catch (NumberFormatException ignored) {}
        try {
            Resources r = appResources();
            int id = r.getIdentifier("accent_material_dark", "color", "android");
            if (id != 0) return r.getColor(id, null);
        } catch (Throwable ignored) {}
        return it.tugaia56.obsidian.xposed.utils.AccentUtil.themeAccent(0xFF908DFF);
    }

    /** Risorse dell'app (con gli overlay di Oxydian Theme applicati): Resources.getSystem() ha i colori originali di
     *  Android, non quelli del tema, e dava il colore "strano" alle card senza bordo. */
    private static Resources appResources() {
        try {
            android.app.Application app = it.tugaia56.obsidian.xposed.bridge.AndroidAppHelper.currentApplication();
            if (app != null) return app.getResources();
        } catch (Throwable ignored) {}
        return Resources.getSystem();
    }

    private void refreshProps() {
        long now = SystemClock.elapsedRealtime();
        if (now - mPropsAt < 2000) return;
        mPropsAt = now;
        try {
            android.app.Application app = it.tugaia56.obsidian.xposed.bridge.AndroidAppHelper.currentApplication();
            if (app != null) mBorder = !it.tugaia56.obsidian.xposed.utils.CardStyle.borderless(app);
        } catch (Throwable ignored) {}
        mAccent = accent();
        try {
            Resources r = appResources();
            mDensity = r.getDisplayMetrics().density;
            mScreenW = r.getDisplayMetrics().widthPixels;
            int id = r.getIdentifier("button_material_dark", "color", "android");
            if (id != 0) mFillNoBorder = r.getColor(id, null);
            id = r.getIdentifier("system_background_dark", "color", "android");
            if (id != 0) mBg = 0xFF000000 | (r.getColor(id, null) & 0xFFFFFF);
            id = r.getIdentifier("system_surface_container_dark", "color", "android");
            if (id != 0) mContainer = 0xFF000000 | (r.getColor(id, null) & 0xFFFFFF);
            id = r.getIdentifier("system_surface_bright_dark", "color", "android");
            if (id != 0) mBright = 0xFF000000 | (r.getColor(id, null) & 0xFFFFFF);
            id = r.getIdentifier("system_tertiary_dark", "color", "android");
            if (id != 0) mTertiary = 0xFF000000 | (r.getColor(id, null) & 0xFFFFFF);
            id = r.getIdentifier("system_tertiary_container_dark", "color", "android");
            if (id != 0) mTertiaryBox = 0xFF000000 | (r.getColor(id, null) & 0xFFFFFF);
            id = r.getIdentifier("system_on_tertiary_dark", "color", "android");
            if (id != 0) mOnTertiary = 0xFF000000 | (r.getColor(id, null) & 0xFFFFFF);
            id = r.getIdentifier("system_on_tertiary_container_dark", "color", "android");
            if (id != 0) mOnTertiaryBox = 0xFF000000 | (r.getColor(id, null) & 0xFFFFFF);
            id = r.getIdentifier("system_on_surface_dark", "color", "android");
            if (id != 0) mText = 0xFF000000 | (r.getColor(id, null) & 0xFFFFFF);
            id = r.getIdentifier("system_secondary_dark", "color", "android");
            if (id != 0) mSecondary = 0xFF000000 | (r.getColor(id, null) & 0xFFFFFF);
        } catch (Throwable ignored) {}
    }

    /** Colori fissi o di sistema che nei Contatti diventano accento (la trasparenza resta). */
    private boolean toAccent(int c) {
        int rgb = c & 0xFFFFFF;
        return rgb == (APP_BLUE & 0xFFFFFF) || (mSecondary != 0 && rgb == (mSecondary & 0xFFFFFF))
                || (mTertiary != 0 && rgb == (mTertiary & 0xFFFFFF));
    }

    /** Scritte e icone scure pensate per stare sopra il rosa: senza il rosa diventano chiare. */
    private boolean toText(int c) {
        int rgb = c & 0xFFFFFF;
        return (mOnTertiary != 0 && rgb == (mOnTertiary & 0xFFFFFF))
                || (mOnTertiaryBox != 0 && rgb == (mOnTertiaryBox & 0xFFFFFF));
    }

    /** Card "E' il compleanno di..." nella scheda di un contatto. */
    private boolean isBirthdayCard(Paint p, float w, float h) {
        return mTertiaryBox != 0 && p.getStyle() == Paint.Style.FILL && p.getShader() == null
                && (p.getColor() & 0xFFFFFF) == (mTertiaryBox & 0xFFFFFF) && w >= mScreenW * 0.7f && h >= 40 * mDensity;
    }

    /** Il suo pulsante "Aggiungi notifica". */
    private boolean isBirthdayButton(Paint p, float w, float h) {
        return mTertiary != 0 && p.getStyle() == Paint.Style.FILL && p.getShader() == null
                && (p.getColor() & 0xFFFFFF) == (mTertiary & 0xFFFFFF)
                && w >= 80 * mDensity && h >= 32 * mDensity && h <= 72 * mDensity;
    }

    private static float luma(int c) {
        return (0.299f * ((c >> 16) & 0xFF) + 0.587f * ((c >> 8) & 0xFF) + 0.114f * (c & 0xFF)) / 255f;
    }

    /** Card della lista: forma piena, opaca, larga (quasi tutto lo schermo), bassa, di colore scuro. */
    private boolean isCard(Paint p, float w, float h) {
        if (p.getStyle() != Paint.Style.FILL || p.getShader() != null) return false;
        int c = p.getColor();
        // le righe dei contatti sono semitrasparenti (colore di superficie al 70%): si accettano anche quelle
        if ((c >>> 24) < 128) return false;
        // la barra di navigazione in basso (alta 64 dp) non e' una card
        if (Math.abs(h / mDensity - 64f) < 1.5f) return false;
        // niente barra di navigazione a tutta larghezza: le card dei contatti hanno un margine ai lati
        if (w < mScreenW * 0.7f || w > mScreenW * 0.985f || h < 40 * mDensity || h > 160 * mDensity) return false;
        float l = luma(c);
        return l > 0.08f && l < 0.45f;
    }

    /** Riquadro della scheda selezionata nella barra in basso: pillola di circa 56 x 32 dp, piena e opaca. */
    private boolean isPill(Paint p, float w, float h) {
        if (p.getStyle() != Paint.Style.FILL || p.getShader() != null) return false;
        if ((p.getColor() >>> 24) < 200) return false;
        return w >= 48 * mDensity && w <= 72 * mDensity && h >= 28 * mDensity && h <= 38 * mDensity;
    }

    /** Barra di navigazione in basso (senza la pillola della ROM): piena, larga tutto lo schermo, alta 56-90 dp. */
    private boolean isBottomBar(Paint p, float w, float h) {
        if (p.getStyle() != Paint.Style.FILL || p.getShader() != null || (p.getColor() >>> 24) != 255) return false;
        return w >= mScreenW * 0.98f && h >= 56 * mDensity && h <= 90 * mDensity;
    }

    private Paint mLine;
    /** Linea accento sul bordo alto della barra. */
    private void topLine(Canvas cv, float l, float t, float r) {
        if (mLine == null) { mLine = new Paint(Paint.ANTI_ALIAS_FLAG); mLine.setStyle(Paint.Style.FILL); }
        mLine.setColor(mAccent);
        mBusy.set(Boolean.TRUE);
        try { cv.drawRect(l, t, r, t + Math.max(1f, mDensity), mLine); } finally { mBusy.remove(); }
    }

    /** Sfondo dell'app: forma grande e piena nel colore "contenitore" della palette di sistema (piu' chiaro dello sfondo del Theme). */
    private boolean isBg(Paint p, float w, float h) {
        if (mContainer == 0 || p.getStyle() != Paint.Style.FILL || p.getShader() != null) return false;
        if (p.getColor() != mContainer) return false;
        return w >= mScreenW * 0.7f && h >= 20 * mDensity;
    }

    private int fill() {
        return mBorder ? it.tugaia56.obsidian.xposed.utils.AccentUtil.themeBackground(BLUE_GRAY_DARK) : mFillNoBorder;
    }

    private Paint stroke() {
        if (mStroke == null) {
            mStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
            mStroke.setStyle(Paint.Style.STROKE);
        }
        mStroke.setStrokeWidth(Math.max(1f, mDensity));
        mStroke.setColor(mAccent);
        return mStroke;
    }

    /** Il bordo dei riquadri con i colori del "Bordo sfumato" del modulo (spento: colore pieno di prima). */
    private Paint stroke(float l, float t, float r, float b) {
        Paint p = stroke();
        p.setShader(null);
        it.tugaia56.obsidian.xposed.utils.GradientBorder.tint(p, l, t, r, b);
        return p;
    }

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) throws Throwable {
        hookColors();
        XC_MethodHook roundRect = new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam param) {
                try {
                    if (mBusy.get() != null) return;
                    refreshProps();
                    Object[] a = param.args;
                    Paint p; float l, t, r, b;
                    if (a.length == 7 && a[6] instanceof Paint) {
                        p = (Paint) a[6];
                        l = (Float) a[0]; t = (Float) a[1]; r = (Float) a[2]; b = (Float) a[3];
                    } else if (a.length == 4 && a[0] instanceof RectF && a[3] instanceof Paint) {
                        p = (Paint) a[3];
                        RectF rc = (RectF) a[0];
                        l = rc.left; t = rc.top; r = rc.right; b = rc.bottom;
                    } else return;
                    float w = r - l, h = b - t;
                    if (isBottomBar(p, w, h)) {
                        param.setObjectExtra("oc", p.getColor());
                        param.setObjectExtra("bar", new float[]{l, t, r});
                        p.setColor(mBg);
                        return;
                    }
                    if (isBg(p, w, h)) {
                        param.setObjectExtra("oc", p.getColor());
                        p.setColor(mBg);
                        return;
                    }
                    if (isPill(p, w, h)) {
                        param.setObjectExtra("oc", p.getColor());
                        p.setColor(mAccent);
                        return;
                    }
                    if (isBirthdayButton(p, w, h)) {
                        param.setObjectExtra("oc", p.getColor());
                        p.setColor(0x33000000 | (mAccent & 0xFFFFFF));
                        return;
                    }
                    if (!isBirthdayCard(p, w, h) && !isCard(p, w, h)) return;
                    param.setObjectExtra("oc", p.getColor());
                    param.setObjectExtra("card", Boolean.TRUE);
                    p.setColor(fill());
                } catch (Throwable ignored) {}
            }

            @Override protected void afterHookedMethod(MethodHookParam param) {
                try {
                    Object oc = param.getObjectExtra("oc");
                    if (oc == null) return;
                    Object[] a = param.args;
                    Paint p = a.length == 7 ? (Paint) a[6] : (Paint) a[3];
                    p.setColor((Integer) oc);
                    Object bar = param.getObjectExtra("bar");
                    if (bar != null) { float[] f = (float[]) bar; topLine((Canvas) param.thisObject, f[0], f[1], f[2]); return; }
                    if (!mBorder || param.getObjectExtra("card") == null) return;
                    mBusy.set(Boolean.TRUE);
                    try {
                        Canvas cv = (Canvas) param.thisObject;
                        if (a.length == 7) {
                            float inset = Math.max(1f, mDensity) / 2f;
                            cv.drawRoundRect((Float) a[0] + inset, (Float) a[1] + inset, (Float) a[2] - inset, (Float) a[3] - inset,
                                    (Float) a[4], (Float) a[5], stroke((Float) a[0], (Float) a[1], (Float) a[2], (Float) a[3]));
                        } else {
                            RectF rc = (RectF) a[0];
                            cv.drawRoundRect(rc, (Float) a[1], (Float) a[2], stroke(rc.left, rc.top, rc.right, rc.bottom));
                        }
                    } finally {
                        mBusy.remove();
                    }
                } catch (Throwable ignored) {}
            }
        };
        XC_MethodHook drawPath = new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam param) {
                try {
                    if (mBusy.get() != null) return;
                    refreshProps();
                    if (param.args.length != 2 || !(param.args[0] instanceof Path) || !(param.args[1] instanceof Paint)) return;
                    Path path = (Path) param.args[0];
                    Paint p = (Paint) param.args[1];
                    if (p.getStyle() != Paint.Style.FILL || p.getShader() != null) return;
                    RectF box = new RectF();
                    path.computeBounds(box, true);
                    if (isBirthdayButton(p, box.width(), box.height())) {
                        param.setObjectExtra("oc", p.getColor());
                        p.setColor(0x33000000 | (mAccent & 0xFFFFFF));
                        return;
                    }
                    if (toText(p.getColor())) {
                        param.setObjectExtra("oc", p.getColor());
                        p.setColor((p.getColor() & 0xFF000000) | (mText & 0xFFFFFF));
                        return;
                    }
                    if (toAccent(p.getColor())) {
                        param.setObjectExtra("oc", p.getColor());
                        p.setColor((p.getColor() & 0xFF000000) | (mAccent & 0xFFFFFF));
                        return;
                    }
                    RectF b = new RectF();
                    path.computeBounds(b, true);
                    if (isBottomBar(p, b.width(), b.height())) {
                        param.setObjectExtra("oc", p.getColor());
                        param.setObjectExtra("bar", new float[]{b.left, b.top, b.right});
                        p.setColor(mBg);
                        return;
                    }
                    if (isBg(p, b.width(), b.height())) {
                        param.setObjectExtra("oc", p.getColor());
                        p.setColor(mBg);
                        return;
                    }
                    if (isPill(p, b.width(), b.height())) {
                        param.setObjectExtra("oc", p.getColor());
                        p.setColor(mAccent);
                        return;
                    }
                    if (!isBirthdayCard(p, b.width(), b.height()) && !isCard(p, b.width(), b.height())) return;
                    param.setObjectExtra("oc", p.getColor());
                    param.setObjectExtra("card", Boolean.TRUE);
                    p.setColor(fill());
                } catch (Throwable ignored) {}
            }

            @Override protected void afterHookedMethod(MethodHookParam param) {
                try {
                    Object oc = param.getObjectExtra("oc");
                    if (oc == null) return;
                    Paint p = (Paint) param.args[1];
                    p.setColor((Integer) oc);
                    Object bar = param.getObjectExtra("bar");
                    if (bar != null) { float[] f = (float[]) bar; topLine((Canvas) param.thisObject, f[0], f[1], f[2]); return; }
                    if (!mBorder || param.getObjectExtra("card") == null) return;
                    mBusy.set(Boolean.TRUE);
                    try {
                        android.graphics.RectF pb = new android.graphics.RectF();
                        ((Path) param.args[0]).computeBounds(pb, true);
                        ((Canvas) param.thisObject).drawPath((Path) param.args[0], stroke(pb.left, pb.top, pb.right, pb.bottom));
                    } finally {
                        mBusy.remove();
                    }
                } catch (Throwable ignored) {}
            }
        };
        // drawRect: lo sfondo a tutto schermo; drawTextRun/drawText: la scritta della scheda selezionata (blu fisso -> accento)
        XC_MethodHook paintSwap = new XC_MethodHook() {
            private Paint paintOf(Object[] a) {
                for (int i = a.length - 1; i >= 0; i--) if (a[i] instanceof Paint) return (Paint) a[i];
                return null;
            }
            @Override protected void beforeHookedMethod(MethodHookParam param) {
                try {
                    if (mBusy.get() != null) return;
                    Paint p = paintOf(param.args);
                    if (p == null) return;
                    refreshProps();
                    int c = p.getColor();
                    if (toText(c)) {
                        param.setObjectExtra("oc", c);
                        p.setColor((c & 0xFF000000) | (mText & 0xFFFFFF));
                        return;
                    }
                    if (toAccent(c)) {
                        param.setObjectExtra("oc", c);
                        p.setColor((c & 0xFF000000) | (mAccent & 0xFFFFFF));
                        return;
                    }
                    if (c == mContainer && mContainer != 0 && "drawRect".equals(param.method.getName())
                            && p.getStyle() == Paint.Style.FILL && p.getShader() == null) {
                        Object[] a = param.args;
                        float w, h;
                        if (a.length >= 5 && a[0] instanceof Float) { w = (Float) a[2] - (Float) a[0]; h = (Float) a[3] - (Float) a[1]; }
                        else if (a[0] instanceof RectF) { w = ((RectF) a[0]).width(); h = ((RectF) a[0]).height(); }
                        else if (a[0] instanceof android.graphics.Rect) { w = ((android.graphics.Rect) a[0]).width(); h = ((android.graphics.Rect) a[0]).height(); }
                        else return;
                        if (w >= mScreenW * 0.7f && h >= 20 * mDensity) {
                            param.setObjectExtra("oc", c);
                            p.setColor(mBg);
                        }
                    } else if ("drawRect".equals(param.method.getName())) {
                        Object[] a = param.args;
                        float l, t, r, b2;
                        if (a.length >= 5 && a[0] instanceof Float) { l = (Float) a[0]; t = (Float) a[1]; r = (Float) a[2]; b2 = (Float) a[3]; }
                        else if (a[0] instanceof RectF) { l = ((RectF) a[0]).left; t = ((RectF) a[0]).top; r = ((RectF) a[0]).right; b2 = ((RectF) a[0]).bottom; }
                        else if (a[0] instanceof android.graphics.Rect) { l = ((android.graphics.Rect) a[0]).left; t = ((android.graphics.Rect) a[0]).top; r = ((android.graphics.Rect) a[0]).right; b2 = ((android.graphics.Rect) a[0]).bottom; }
                        else return;
                        if (mBright != 0 && c == mBright && p.getStyle() == Paint.Style.FILL && p.getShader() == null
                                && r - l >= mScreenW * 0.7f && b2 - t >= 40 * mDensity && b2 - t <= 160 * mDensity) {
                            param.setObjectExtra("oc", c);
                            p.setColor(fill());
                            return;
                        }
                        if (isBottomBar(p, r - l, b2 - t)) {
                            param.setObjectExtra("oc", c);
                            param.setObjectExtra("bar", new float[]{l, t, r});
                            p.setColor(mBg);
                        }
                    }
                } catch (Throwable ignored) {}
            }
            @Override protected void afterHookedMethod(MethodHookParam param) {
                try {
                    Object oc = param.getObjectExtra("oc");
                    if (oc == null) return;
                    Paint p = paintOf(param.args);
                    if (p != null) p.setColor((Integer) oc);
                    Object bar = param.getObjectExtra("bar");
                    if (bar != null) { float[] f = (float[]) bar; topLine((Canvas) param.thisObject, f[0], f[1], f[2]); }
                } catch (Throwable ignored) {}
            }
        };
        for (String cls : new String[]{"android.graphics.Canvas", "android.graphics.BaseRecordingCanvas",
                "android.graphics.RecordingCanvas"}) {
            try {
                Class<?> c = Class.forName(cls);
                XposedBridge.hookAllMethods(c, "drawRoundRect", roundRect);
                XposedBridge.hookAllMethods(c, "drawPath", drawPath);
                XposedBridge.hookAllMethods(c, "drawRect", paintSwap);
                XposedBridge.hookAllMethods(c, "drawTextRun", paintSwap);
                XposedBridge.hookAllMethods(c, "drawText", paintSwap);
            } catch (Throwable ignored) {}
        }
        // RisingOS "LiquidTabBars": trasforma la barra in basso in una pillola di vetro che copre il pulsante + e la colora di blu.
        // Nei Contatti si spegne: il suo onLayout non fa niente, cosi' resta la barra normale dell'app.
        try {
            Class<?> liquid = Class.forName("com.android.internal.penguin.glass.LiquidTabBars");
            XposedBridge.hookAllMethods(liquid, "onLayout", new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam param) { param.setResult(null); }
            });
            XposedBridge.log("[ Obsidian ] ContactsMod: LiquidTabBars off");
        } catch (Throwable t) { XposedBridge.log("[ Obsidian ] ContactsMod: LiquidTabBars hook failed: " + t); }
        // icona della scheda selezionata: Compose la colora con un filtro (tinta); il blu fisso diventa l'accento
        XC_MethodHook filterColor = new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam param) {
                try {
                    if (param.args.length > 0 && param.args[0] instanceof Integer && toAccent((Integer) param.args[0])) {
                        refreshProps();
                        param.args[0] = (((Integer) param.args[0]) & 0xFF000000) | (mAccent & 0xFFFFFF);
                    } else if (param.args.length > 0 && param.args[0] instanceof Integer && toText((Integer) param.args[0])) {
                        param.args[0] = (((Integer) param.args[0]) & 0xFF000000) | (mText & 0xFFFFFF);
                    }
                } catch (Throwable ignored) {}
            }
        };
        try { XposedHelpers.findAndHookMethod(Paint.class, "setColor", int.class, filterColor); } catch (Throwable ignored) {}
        try { XposedBridge.hookAllMethods(android.graphics.ColorFilter.class, "tint", filterColor); } catch (Throwable ignored) {}
        try { XposedBridge.hookAllConstructors(android.graphics.PorterDuffColorFilter.class, filterColor); } catch (Throwable ignored) {}
        try { XposedBridge.hookAllConstructors(android.graphics.BlendModeColorFilter.class, filterColor); } catch (Throwable ignored) {}

        // Pulsante + e scheda selezionata: View normali, si tingono con l'accento a ogni layout.
        // Quando l'activity compare: piu' punti di aggancio, perche' alcuni onResume sono "inlined" dal runtime.
        XC_MethodHook onShow = new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam param) {
                try {
                    if (param.thisObject instanceof Activity) watch((Activity) param.thisObject);
                } catch (Throwable t) { XposedBridge.log("[ Obsidian ] ContactsMod watch: " + t); }
            }
        };
        for (String m : new String[]{"onStart", "onPostResume", "onWindowFocusChanged", "onResume"}) {
            try { XposedBridge.hookAllMethods(Activity.class, m, onShow); } catch (Throwable ignored) {}
        }
        try {
            Class<?> people = XposedHelpers.findClassIfExists("com.android.contacts.activities.PeopleActivity", lpparam.classLoader);
            if (people != null) for (String m : new String[]{"onResume", "onStart", "onPostResume"}) {
                try { XposedBridge.hookAllMethods(people, m, onShow); } catch (Throwable ignored) {}
            }
        } catch (Throwable ignored) {}
        XposedBridge.log("[ Obsidian ] ContactsMod: canvas hooks installed");
    }

    private static final int TAG_WATCH = 0x4f787943;

    private void watch(final Activity act) {
        final View decor = act.getWindow().getDecorView();
        if (decor.getTag(TAG_WATCH) != null) return;
        decor.setTag(TAG_WATCH, Boolean.TRUE);
        final long[] last = {0};
        final Runnable late = () -> {
            try { tint(act, decor); } catch (Throwable t) { XposedBridge.log("[ Obsidian ] ContactsMod tint: " + t); }
        };
        decor.getViewTreeObserver().addOnGlobalLayoutListener(() -> {
            long now = SystemClock.elapsedRealtime();
            decor.removeCallbacks(late);
            decor.postDelayed(late, 450);
            if (now - last[0] < 400) return;
            last[0] = now;
            try { tint(act, decor); } catch (Throwable t) { XposedBridge.log("[ Obsidian ] ContactsMod tint: " + t); }
        });
    }

    /** Bordo delle righe di "Recenti": angoli grandi in cima e in fondo al gruppo, piccoli in mezzo. */
    private void recentBorders(View decor, Resources r) {
        int id = r.getIdentifier("recent_contacts_recycler_view", "id", PKG);
        View list = id != 0 ? decor.findViewById(id) : null;
        if (!(list instanceof ViewGroup)) return;
        ViewGroup rows = (ViewGroup) list;
        int n = rows.getChildCount();
        float big = 16 * mDensity, small = 4 * mDensity;
        for (int i = 0; i < n; i++) {
            View row = rows.getChildAt(i);
            if (!mBorder) { row.setForeground(null); continue; }
            float top = row.getTop() == 0 ? big : small;
            float bottom = row.getBottom() >= rows.getHeight() - mDensity ? big : small;
            android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
            it.tugaia56.obsidian.xposed.utils.GradientBorder.setStroke(g, Math.round(Math.max(1f, mDensity)), mAccent);
            g.setCornerRadii(new float[]{top, top, top, top, bottom, bottom, bottom, bottom});
            // in fondo a ogni riga c'e' uno spazio di 2 dp: il bordo si ferma prima, come nell'elenco
            row.setForeground(new android.graphics.drawable.InsetDrawable(g, 0, 0, 0, Math.round(2 * mDensity)));
        }
    }

    private void tint(Activity act, View decor) {
        refreshProps();
        Resources r = act.getResources();
        recentBorders(decor, r);
        int accent = mAccent;
        int fabId = r.getIdentifier("floating_action_button", "id", PKG);
        if (fabId != 0) {
            View fab = decor.findViewById(fabId);
            if (fab != null) {
                fab.setBackgroundTintList(ColorStateList.valueOf(accent));
                if (fab instanceof ImageView) ((ImageView) fab).setImageTintList(ColorStateList.valueOf(0xFFFFFFFF));
            }
        }
    }

    /**
     * Colori dinamici dell'app (sfondo, pulsante +, scheda selezionata). Si aggancia la lettura del colore invece di
     * sostituire la risorsa: le API 102 non permettono piu' di sostituirla.
     */
    private static void hookColors() {
        final String[][] map = {
                {"background", "b"}, {"surface", "b"}, {"surface_bright", "b"}, {"surface_dim", "b"},
                {"surface_container", "b"}, {"surface_container_low", "b"}, {"surface_container_lowest", "b"},
                {"surface_container_high", "b"}, {"surface_container_highest", "b"}, {"surface_variant", "b"},
                {"primary_container", "a"}, {"secondary_container", "a"},
                {"on_primary_container", "w"}, {"on_secondary_container", "w"},
        };
        final SparseIntArray colors = new SparseIntArray();
        final boolean[] ready = {false};
        XposedBridge.hookAllMethods(Resources.class, "getColor", new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam param) {
                int id = (Integer) param.args[0];
                if ((id >>> 24) != 0x7f) return;   // solo i colori dell'app
                synchronized (colors) {
                    if (!ready[0]) {
                        ready[0] = true;   // prima di leggere i colori del Theme: la lettura ripassa di qui
                        Resources res = (Resources) param.thisObject;
                        int bg = it.tugaia56.obsidian.xposed.utils.AccentUtil.themeBackground(BLUE_GRAY_DARK), acc = accent();
                        for (String[] m : map) {
                            int target = res.getIdentifier("gm3_sys_color_dynamic_dark_" + m[0], "color", PKG);
                            if (target != 0) colors.put(target, "b".equals(m[1]) ? bg : "a".equals(m[1]) ? acc : 0xFFFFFFFF);
                        }
                        XposedBridge.log("[ Obsidian ] ContactsMod: " + colors.size() + " app colours hooked");
                    }
                    int i = colors.indexOfKey(id);
                    if (i >= 0) param.setResult(colors.valueAt(i));
                }
            }
        });
    }
}
