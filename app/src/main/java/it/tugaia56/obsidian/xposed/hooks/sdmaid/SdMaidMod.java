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
 * L'app e' in Compose (overlay inutile): si agisce sul disegno delle forme grandi. Il pulsante tondo centrale resta.
 */
public class SdMaidMod extends XposedMods {

    public static final String PKG = "eu.darken.sdmse";

    public SdMaidMod(Context context) { super(context); }

    @Override public void updatePrefs(String... Key) {}

    @Override public boolean listensTo(String packageName) { return PKG.equals(packageName); }

    public static final String PROP_BAR = "persist.obsidian.sdm_bar";          // barra in basso e card; di serie 1
    public static final String PROP_BUTTONS = "persist.obsidian.sdm_buttons";  // pulsanti; di serie 0

    private int mAccent = 0xFF908DFF, mBackground = 0xFF1B2029, mCard = 0xFF232936, mBar = 1, mButtons = 0;
    private long mAt = 0;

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

    /** La scritta "Pro" blu prende l'accento: arriva come colore del pennello, in intero o in "color long". */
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
                        if ((paint.getColor() & 0xFFFFFF) != PRO_BLUE) return;
                        refresh();
                        Paint changed = new Paint(paint);
                        changed.setColor((paint.getColor() & 0xFF000000) | (mAccent & 0xFFFFFF));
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
                        int c = (Integer) param.args[0];
                        if ((c & 0xFFFFFF) != PRO_BLUE) return;
                        refresh();
                        param.args[0] = (c & 0xFF000000) | (mAccent & 0xFFFFFF);
                    } catch (Throwable ignored) {}
                }
            });
        } catch (Throwable t) {
            XposedBridge.log("[ Obsidian ] SdMaidMod Pro: " + t);
        }
        XposedBridge.hookAllMethods(Paint.class, "setColor", new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                try {
                    if (param.args[0] instanceof Integer) {
                        int c = (Integer) param.args[0];
                        if ((c & 0xFFFFFF) != PRO_BLUE) return;
                        refresh();
                        param.args[0] = (c & 0xFF000000) | (mAccent & 0xFFFFFF);
                    } else if (param.args[0] instanceof Long) {
                        int c = android.graphics.Color.toArgb((Long) param.args[0]);
                        if ((c & 0xFFFFFF) != PRO_BLUE) return;
                        refresh();
                        param.args[0] = android.graphics.Color.pack((c & 0xFF000000) | (mAccent & 0xFFFFFF));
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
                    if (w < screen * 0.2f || h < 30 * density) return;
                    refresh();
                    boolean accented = near(paint.getColor(), mAccent);
                    boolean bar = accented && w >= screen * 0.98f && h < 160 * density;
                    boolean card = !accented && w >= screen * 0.8f && w < screen * 0.98f && h >= 40 * density && h < screen * 1.2f;
                    boolean button = accented && w < screen * 0.92f && h <= 60 * density && w >= h * 1.8f;
                    int style = bar || card ? mBar : button ? mButtons : 0;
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
                        fill = card ? mBackground : mix(mAccent, mBackground, 0.22f);
                        border = card;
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
