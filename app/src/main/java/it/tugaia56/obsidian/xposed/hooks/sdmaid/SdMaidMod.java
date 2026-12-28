package it.tugaia56.obsidian.xposed.hooks.sdmaid;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

import it.tugaia56.obsidian.xposed.bridge.XC_MethodHook;
import it.tugaia56.obsidian.xposed.bridge.XposedBridge;
import it.tugaia56.obsidian.xposed.bridge.XC_LoadPackage;
import it.tugaia56.obsidian.xposed.XposedMods;

/**
 * SD Maid SE con lo stile "Material You" (colori del telefono): le card hanno lo stesso colore dello sfondo e non si
 * vedono, la barra in basso e' un blocco tutto accento e i pulsanti sono tutti pieni. Gli stili si scelgono nella pagina
 * SD Maid di Oxydian (App): 0 originale, 1 sfondo con bordo accento, 2 grigio, 3 accento leggero.
 * L'app e' in Compose (overlay inutile): si agisce sul disegno delle forme grandi. Il pulsante tondo centrale e il pulsante Elimina prendono l'accento (testo/icona bianchi).
 */
public class SdMaidMod extends XposedMods {

    public static final String PKG = "eu.darken.sdmse";

    public SdMaidMod(Context context) { super(context); }

    @Override public void updatePrefs(String... Key) {}

    @Override public boolean listensTo(String packageName) { return PKG.equals(packageName); }

    public static final String PROP_BAR = "persist.obsidian.sdm_bar";          // barra in basso e card; di serie 1
    public static final String PROP_BUTTONS = "persist.obsidian.sdm_buttons";  // pulsanti; di serie 0

    private int mAccent = 0xFF908DFF, mBackground = it.tugaia56.obsidian.xposed.utils.AccentUtil.themeBackground(), mCard = 0xFF232936, mBar = 1, mButtons = 0;
    // scelta unica "Bordo delle card": senza bordo card e pannello sono pieni nella tinta scelta, la barra resta
    // scura (per non confondersi con le card) e i pulsanti prendono il viola leggero
    private boolean mBorderless;
    private int mCardFill, mBarFill, mButtonFill = 0x80908DFF;
    // rosa del pulsante tondo mentre scansiona e il suo testo/icona (colori fissi dell'app, misurati sullo schermo)
    private static final int TERTIARY = 0xFFF180BF, ON_TERTIARY = 0xFF520039, PINK_TEXT = 0xFFFF8FCC, OUTLINE = 0xFF7A6F9B;
    private long mAt = 0;

    // rosso "errore" del pulsante Elimina e il suo testo/icona (valori fissi di Material 3, scuro)
    private static final int ERROR = 0xFFF2B8B5, ON_ERROR = 0xFF601410;

    private static String prop(String key) {
        try {
            Class<?> sp = Class.forName("android.os.SystemProperties");
            return String.valueOf(it.tugaia56.obsidian.xposed.bridge.XposedHelpers.callStaticMethod(sp, "get", key, "")).trim();
        } catch (Throwable t) {
            return "";
        }
    }

    private static int number(String key, int def) {
        try {
            return Integer.parseInt(prop(key));
        } catch (NumberFormatException e) {
            return def;
        }
    }

    private static int color(Resources r, String name, int fallback) {
        int id = r.getIdentifier(name, "color", "android");
        return id != 0 ? 0xFF000000 | r.getColor(id, null) : fallback;
    }

    /** Colori del Theme (dalle risorse dell'app, che vedono gli overlay) e stili scelti; riletti ogni 2 secondi. */
    private void refresh() {
        long now = android.os.SystemClock.elapsedRealtime();
        if (mAt != 0 && now - mAt < 2000) return;
        mAt = now;
        mBar = number(PROP_BAR, 1);
        mButtons = number(PROP_BUTTONS, 0);
        android.app.Application app = it.tugaia56.obsidian.xposed.bridge.AndroidAppHelper.currentApplication();
        Resources r = app != null ? app.getResources() : Resources.getSystem();
        mBorderless = app != null && it.tugaia56.obsidian.xposed.utils.CardStyle.borderless(app);
        if (mBorderless) {
            mCardFill = it.tugaia56.obsidian.xposed.utils.CardStyle.fill(app);
            // con le card "Scuro" la barra scura si confonderebbe: in quel caso e' un gradino piu' chiara
            mBarFill = color(r, it.tugaia56.obsidian.xposed.utils.CardStyle.mode(app) == 1
                    ? "holo_light_primary_dark" : "button_material_dark", 0xFF242832);
            int ripple = r.getIdentifier("ripple_material_dark", "color", "android");
            if (ripple != 0) mButtonFill = r.getColor(ripple, null);
        }
        mBackground = color(r, "background_dark", mBackground);
        mCard = color(r, "button_material_dark", mCard);
        mAccent = color(r, "accent_material_dark", mAccent);
        String a = prop("persist.oxytheme.accent");
        if (a.length() >= 6) {
            try {
                mAccent = 0xFF000000 | (int) Long.parseLong(a.substring(a.length() - 6), 16);
            } catch (NumberFormatException ignored) {}
        }
    }

    private static int mix(int accent, int background, float amount) {
        int r = Math.round(((accent >> 16) & 0xFF) * amount + ((background >> 16) & 0xFF) * (1 - amount));
        int g = Math.round(((accent >> 8) & 0xFF) * amount + ((background >> 8) & 0xFF) * (1 - amount));
        int b = Math.round((accent & 0xFF) * amount + (background & 0xFF) * (1 - amount));
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    private static boolean near(int a, int b) {
        return Math.abs(((a >> 16) & 0xFF) - ((b >> 16) & 0xFF)) + Math.abs(((a >> 8) & 0xFF) - ((b >> 8) & 0xFF))
                + Math.abs((a & 0xFF) - (b & 0xFF)) < 24;
    }

    private static boolean bounds(String method, Object[] a, RectF out) {
        if ("drawPath".equals(method)) {
            ((Path) a[0]).computeBounds(out, true);
        } else if (a[0] instanceof RectF) {
            out.set((RectF) a[0]);
        } else if (a[0] instanceof Float) {
            out.set((Float) a[0], (Float) a[1], (Float) a[2], (Float) a[3]);
        } else {
            return false;
        }
        return true;
    }

    private static void stroke(Canvas canvas, String method, Object[] a, int color) {
        float density = Resources.getSystem().getDisplayMetrics().density;
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.5f * density);
        paint.setColor(color);
        if ("drawPath".equals(method)) {
            canvas.drawPath((Path) a[0], paint);
            return;
        }
        RectF box = new RectF();
        bounds(method, a, box);
        float inset = paint.getStrokeWidth() / 2f;
        box.inset(inset, inset);
        if ("drawRoundRect".equals(method)) {
            int r = a[0] instanceof RectF ? 1 : 4;
            canvas.drawRoundRect(box, Math.max(0, (Float) a[r] - inset), Math.max(0, (Float) a[r + 1] - inset), paint);
        } else {
            canvas.drawRect(box, paint);
        }
    }

    private static final int PRO_BLUE = 0x2962FF;   // la scritta "Pro" accanto al nome

    /**
     * Colori che l'app prende dalla palette Material You ma che nel Theme devono essere l'accento: la scritta "Pro" blu,
     * il rosa del pulsante tondo mentre scansiona e il rosso del pulsante Elimina. Il loro testo/icona scuro diventa bianco,
     * come sui pulsanti normali. L'opacita' resta quella originale.
     */
    private int remap(int c) {
        int rgb = c & 0xFFFFFF;
        if (rgb == PRO_BLUE) {
            refresh();
            return (c & 0xFF000000) | (mAccent & 0xFFFFFF);
        }
        int opaque = 0xFF000000 | rgb;
        refresh();
        if (near(opaque, TERTIARY) || near(opaque, PINK_TEXT) || near(opaque, OUTLINE) || near(opaque, ERROR)) return (c & 0xFF000000) | (mAccent & 0xFFFFFF);
        if (near(opaque, ON_TERTIARY) || near(opaque, ON_ERROR)) return (c & 0xFF000000) | 0xFFFFFF;
        return c;
    }

    private void hookProText() {
        // su Android 16 il testo puo' non passare da setColor: si ricontrolla nel momento in cui viene disegnato
        try {
            XC_MethodHook text = new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    try {
                        Object[] a = param.args;
                        if (a.length == 0 || !(a[a.length - 1] instanceof Paint)) return;
                        Paint paint = (Paint) a[a.length - 1];
                        int c = paint.getColor();
                        int mapped = remap(c);
                        if (mapped == c) return;
                        Paint changed = new Paint(paint);
                        changed.setColor(mapped);
                        a[a.length - 1] = changed;
                    } catch (Throwable ignored) {}
                }
            };
            Class<?> canvas = Class.forName("android.graphics.BaseRecordingCanvas");
            for (String method : new String[]{"drawText", "drawTextRun"}) XposedBridge.hookAllMethods(canvas, method, text);
            XposedBridge.hookAllConstructors(android.text.style.ForegroundColorSpan.class, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    try {
                        if (param.args.length != 1 || !(param.args[0] instanceof Integer)) return;
                        param.args[0] = remap((Integer) param.args[0]);
                    } catch (Throwable ignored) {}
                }
            });
        } catch (Throwable t) {
            XposedBridge.log("[ Obsidian ] SdMaidMod Pro: " + t);
        }
        XC_MethodHook filter = new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                try {
                    if (param.args.length > 0 && param.args[0] instanceof Integer) param.args[0] = remap((Integer) param.args[0]);
                } catch (Throwable ignored) {}
            }
        };
        try {
            XposedBridge.hookAllConstructors(android.graphics.PorterDuffColorFilter.class, filter);
            XposedBridge.hookAllConstructors(android.graphics.BlendModeColorFilter.class, filter);
        } catch (Throwable t) {
            XposedBridge.log("[ Obsidian ] SdMaidMod filter: " + t);
        }
        XposedBridge.hookAllMethods(Paint.class, "setColor", new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                try {
                    if (param.args[0] instanceof Integer) {
                        param.args[0] = remap((Integer) param.args[0]);
                    } else if (param.args[0] instanceof Long) {
                        int c = android.graphics.Color.toArgb((Long) param.args[0]);
                        int mapped = remap(c);
                        if (mapped != c) param.args[0] = android.graphics.Color.pack(mapped);
                    }
                } catch (Throwable ignored) {}
            }
        });
    }

    /**
     * La forma della barra (con il suo incavo) limitata a una pillola: quattro angoli uguali a quelli dello schermo. Il
     * margine tiene il bordo staccato dai lati: a filo, a destra e sinistra se ne vedeva meno e sembrava piu' sottile.
     */
    private static Path pillShape(Path bar, RectF box, float corner, float margin) {
        Path limit = new Path();
        RectF area = new RectF(box.left + margin, box.top, box.right - margin, box.bottom - margin);
        float radius = Math.max(0f, corner - margin);
        limit.addRoundRect(area, radius, radius, Path.Direction.CW);
        Path shaped = new Path(bar);
        return shaped.op(limit, Path.Op.INTERSECT) ? shaped : bar;
    }

    /** Raggio degli angoli bassi dello schermo (in pixel), cosi' il bordo segue il vetro; se non si sa, 34 dp. */
    private static float screenCorner(float density) {
        try {
            android.app.Application app = it.tugaia56.obsidian.xposed.bridge.AndroidAppHelper.currentApplication();
            android.view.Display display = app.getSystemService(android.hardware.display.DisplayManager.class)
                    .getDisplay(android.view.Display.DEFAULT_DISPLAY);
            android.view.RoundedCorner corner = display.getRoundedCorner(android.view.RoundedCorner.POSITION_BOTTOM_LEFT);
            if (corner != null && corner.getRadius() > 0) return corner.getRadius();
        } catch (Throwable ignored) {}
        return 34 * density;
    }

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) throws Throwable {
        XC_MethodHook shapes = new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                try {
                    Object[] a = param.args;
                    if (!(a[a.length - 1] instanceof Paint)) return;
                    Paint paint = (Paint) a[a.length - 1];
                    if (paint.getStyle() == Paint.Style.STROKE || paint.getShader() != null || (paint.getColor() >>> 24) != 0xFF) return;
                    RectF box = new RectF();
                    if (!bounds(param.method.getName(), a, box)) return;
                    float screen = Resources.getSystem().getDisplayMetrics().widthPixels;
                    float density = Resources.getSystem().getDisplayMetrics().density;
                    float w = box.width(), h = box.height();
                    if (w >= 44 * density && w <= 64 * density && h >= 26 * density && h <= 36 * density && w >= h * 1.4f) {
                        // switch spento: il fondo grigio diventa trasparente (colore dello sfondo); bordo e pallino sono
                        // l'accento (vedi remap). Quello acceso e' gia' accento e non si tocca
                        refresh();
                        int col = paint.getColor();
                        if (!near(col, mAccent) && !near(col, mBackground) && (col & 0xFFFFFF) != 0xFFFFFF) {
                            Paint track = new Paint(paint);
                            track.setColor(mBackground);
                            a[a.length - 1] = track;
                            return;
                        }
                    }
                    if (h >= 18 * density && h <= 32 * density && w >= 48 * density && w <= 160 * density && w >= h * 2f) {
                        // il chip con la quantita' ("517 MB") e' scuro come lo sfondo: sul pannello con bordo non si
                        // vedrebbe, quindi prende l'accento
                        refresh();
                        if (mBar >= 1 && near(paint.getColor(), mBackground)) {
                            Paint chip = new Paint(paint);
                            chip.setColor(mAccent);
                            a[a.length - 1] = chip;
                            return;
                        }
                    }
                    if (w < screen * 0.2f || h < 30 * density) return;
                    refresh();
                    boolean accented = near(paint.getColor(), mAccent);
                    boolean bar = (accented || a[0] instanceof Path) && w >= screen * 0.98f && h < 160 * density;
                    boolean card = !accented && w >= screen * 0.8f && w < screen * 0.98f && h >= 40 * density && h < screen * 1.2f;
                    boolean button = accented && w < screen * 0.92f && h <= 60 * density && w >= h * 1.8f;
                    // il pannello del risultato ("517 MB possono essere liberati") arriva pieno accento: come una card
                    boolean panel = accented && w >= screen * 0.8f && w < screen * 0.98f && h >= 100 * density && h < screen * 1.2f;
                    int style = bar || card || panel ? mBar : button ? mButtons : 0;
                    if (style < 1 || style > 3) return;
                    Integer fill = null;
                    boolean border;
                    if (style == 1) {            // sfondo con bordo accento
                        if (!card) fill = mBackground;
                        border = true;
                    } else if (style == 2) {     // grigio, senza bordo
                        fill = mCard;
                        border = false;
                    } else {                     // accento leggero; le card: sfondo del Theme con il bordo
                        fill = card || panel ? mBackground : mix(mAccent, mBackground, 0.22f);
                        border = card || panel;
                    }
                    if (mBorderless) {
                        fill = bar ? mBarFill : card || panel ? mCardFill : mButtonFill;
                        border = false;
                    }
                    if (bar && a[0] instanceof Path) {
                        // prima si copre tutta la fascia con lo sfondo: cosi' i bordi delle card dietro non spuntano
                        // dall'incavo ne' dagli angoli; poi la barra, con gli stessi angoli sopra e sotto
                        Paint cover = new Paint();
                        cover.setColor(mBackground);
                        ((Canvas) param.thisObject).drawRect(box, cover);
                        a[0] = pillShape((Path) a[0], box, screenCorner(density), 2f * density);
                    }
                    if (fill != null) {
                        Paint changed = new Paint(paint);
                        changed.setColor(fill);
                        a[a.length - 1] = changed;
                    }
                    if (!border) return;
                    param.setObjectExtra("border", mAccent);
                } catch (Throwable ignored) {}
            }

            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                try {
                    Object border = param.getObjectExtra("border");
                    if (border != null) stroke((Canvas) param.thisObject, param.method.getName(), param.args, (Integer) border);
                } catch (Throwable ignored) {}
            }
        };
        Class<?> canvas = Class.forName("android.graphics.BaseRecordingCanvas");
        for (String method : new String[]{"drawRect", "drawRoundRect", "drawPath"}) XposedBridge.hookAllMethods(canvas, method, shapes);
        hookProText();
        XposedBridge.log("[ Obsidian ] SdMaidMod: hooks installed in " + PKG);
    }
}
