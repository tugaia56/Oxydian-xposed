package it.tugaia56.obsidian.xposed.hooks.dialer;

import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Resources;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.View;
import android.view.ViewTreeObserver;
import android.widget.TextView;

import it.tugaia56.obsidian.xposed.bridge.XC_MethodHook;
import it.tugaia56.obsidian.xposed.bridge.XposedBridge;
import it.tugaia56.obsidian.xposed.bridge.XposedHelpers;
import it.tugaia56.obsidian.xposed.bridge.XC_LoadPackage;
import it.tugaia56.obsidian.xposed.XposedMods;

/**
 * Telefono Google: sfondo, bordo e colore dei numeri del tastierino; con una di queste scelte attiva anche il pannello
 * del tastierino prende lo sfondo del Theme e il pulsante "Chiama" l'accento con scritta e cornetta bianche (nella
 * versione 248 i nomi dei colori sono nascosti e il Theme non li raggiunge piu'). Il Theme (overlay) non puo' dare un bordo ai tasti,
 * e il colore dei numeri e' lo stesso di quasi tutto il testo dell'app.
 * Le scelte arrivano da proprieta' di sistema (persist.obsidian.dial_*), perche' l'app Telefono non vede le
 * preferenze di Oxydian; si applicano quando il tastierino viene ricreato (chiudere e riaprire l'app).
 */
public class DialerKeypadMod extends XposedMods {

    public static final String PKG = "com.google.android.dialer";
    public static final String PROP_FILL = "persist.obsidian.dial_fill";                 // "0" originale, "1" accento, "2" colore scelto
    public static final String PROP_FILL_COLOR = "persist.obsidian.dial_fill_color";     // ARGB (intero)
    public static final String PROP_BORDER = "persist.obsidian.dial_border";             // "0" spento, "1".."8" spessore (mezzi dp)
    public static final String PROP_BORDER_COLOR = "persist.obsidian.dial_border_color"; // "accent" o colore ARGB (intero)

    public static final String PROP_FAV_BORDER = "persist.obsidian.dial_favborder";      // "1" bordo sulle foto dei Preferiti (di serie spento)
    public static final String PROP_FAV_BIG = "persist.obsidian.dial_favbig";            // "1" foto dei Preferiti ingrandite (di serie spento)

    public static final String PROP_NUMBER = "persist.obsidian.dial_number";             // "0" originale, "accent" o colore ARGB (intero)

    /** "1": la chiamata in arrivo apre subito la schermata intera anche con il telefono in uso (di serie spento). */
    public static final String PROP_FULL_CALL = "persist.obsidian.dial_fullcall";
    public static final String PROP_PHOTO = "persist.obsidian.dial_photo";               // foto del contatto in chiamata: "0" piccola, "1" normale, "2" grande, "3" molto grande
    public static final String PROP_CALL_BTN = "persist.obsidian.dial_callbtn";         // "1" colori dei pulsanti della chiamata (di serie spento)

    public static final String PROP_SLIDER = "persist.obsidian.dial_slider";          // tasto Rifiuta/Rispondi: "0" originale, "1" accento, "2" scuro con bordo

    public static final String PROP_SLIDER_BG = "persist.obsidian.dial_slider_bg";     // striscia dietro il tasto (Android puro): "0" originale, "1" bordo, "2" scura con bordo

    private static final String ORIGINAL = "oxy_dial_original_bg";
    private static final String ORIGINAL_TEXT = "oxy_dial_original_text";
    private static final String WATCHED = "oxy_dial_watched";

    public DialerKeypadMod(Context context) { super(context); }

    @Override public void updatePrefs(String... Key) {}

    @Override public boolean listensTo(String packageName) { return PKG.equals(packageName); }

    /** Angoli dello schermo: il telefono ne dichiara un raggio, ma su vetri molto curvi (OP10) sembrano piu' grandi. */
    private static float cornerScale() {
        try {
            boolean pure = prop("ro.build.version.oplusrom", "").isEmpty() && prop("ro.build.version.opporom", "").isEmpty();
            // su Android puro (OP10, vetro curvo) l'angolo reale e' circa una volta e mezza quello dichiarato
            return Math.max(0.5f, Math.min(3f, Float.parseFloat(prop("persist.obsidian.dial_corner", pure ? "1.5" : "1"))));
        } catch (Throwable t) {
            return 1f;
        }
    }

    private static String prop(String key, String def) {
        try {
            Class<?> sp = Class.forName("android.os.SystemProperties");
            String v = (String) XposedHelpers.callStaticMethod(sp, "get", key, def);
            return v == null || v.isEmpty() ? def : v.trim();
        } catch (Throwable t) {
            return def;
        }
    }

    private static int intProp(String key, int def) {
        try {
            return Integer.parseInt(prop(key, String.valueOf(def)));
        } catch (NumberFormatException e) {
            return def;
        }
    }

    private static int accent(Context ctx) {
        try {
            String v = prop("persist.oxytheme.accent", "");
            if (v.length() >= 6) return 0xFF000000 | (int) Long.parseLong(v.substring(v.length() - 6), 16);
        } catch (NumberFormatException ignored) {}
        Resources r = ctx.getResources();
        int id = r.getIdentifier("accent_material_dark", "color", "android");
        return id != 0 ? r.getColor(id, null) : it.tugaia56.obsidian.xposed.utils.AccentUtil.themeAccent(0xFF908DFF);
    }

    /** Colore del numero grande (le lettere sotto restano come sono). */
    private void styleNumber(View key) {
        TextView number = number(key);
        if (number == null) return;
        String c = prop(PROP_NUMBER, "0");
        Object saved = XposedHelpers.getAdditionalInstanceField(number, ORIGINAL_TEXT);
        if ("0".equals(c)) {
            if (saved instanceof ColorStateList) number.setTextColor((ColorStateList) saved);
            return;
        }
        if (saved == null) XposedHelpers.setAdditionalInstanceField(number, ORIGINAL_TEXT, number.getTextColors());
        int color;
        try {
            color = "accent".equals(c) ? accent(key.getContext()) : 0xFF000000 | Integer.parseInt(c);
        } catch (NumberFormatException e) {
            color = accent(key.getContext());
        }
        number.setTextColor(color);
        keepNumberColor(key, color);
    }

    private static TextView number(View key) {
        int id = key.getResources().getIdentifier("dialpad_key_number", "id", PKG);
        View v = id == 0 ? null : key.findViewById(id);
        return v instanceof TextView ? (TextView) v : null;
    }

    /** L'app ricolora il tasto 1 (segreteria) dopo che e' comparso: il colore si ricontrolla prima di disegnare. */
    private static void keepNumberColor(View key, int color) {
        if (XposedHelpers.getAdditionalInstanceField(key, WATCHED) != null) return;
        XposedHelpers.setAdditionalInstanceField(key, WATCHED, Boolean.TRUE);
        key.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override
            public boolean onPreDraw() {
                if (!key.isAttachedToWindow()) {
                    ViewTreeObserver o = key.getViewTreeObserver();
                    if (o.isAlive()) o.removeOnPreDrawListener(this);
                    XposedHelpers.removeAdditionalInstanceField(key, WATCHED);
                    return true;
                }
                TextView n = number(key);
                if (n != null && n.getCurrentTextColor() != color) n.setTextColor(color);
                return true;
            }
        });
    }

    private void style(View key) {
        styleNumber(key);
        int mode = intProp(PROP_FILL, 0);
        int width = Math.max(0, Math.min(8, intProp(PROP_BORDER, 0)));
        Object saved = XposedHelpers.getAdditionalInstanceField(key, ORIGINAL);
        if (mode == 0 && width == 0) {
            if (saved instanceof Drawable) key.setBackground((Drawable) saved);
            return;
        }
        Drawable original = saved instanceof Drawable ? (Drawable) saved : key.getBackground();
        if (saved == null && original != null) XposedHelpers.setAdditionalInstanceField(key, ORIGINAL, original);

        Context ctx = key.getContext();
        int stroke = Math.round(width * 0.5f * ctx.getResources().getDisplayMetrics().density);
        String bc = prop(PROP_BORDER_COLOR, "accent");
        int borderColor;
        try {
            borderColor = "accent".equals(bc) ? accent(ctx) : 0xFF000000 | Integer.parseInt(bc);
        } catch (NumberFormatException e) {
            borderColor = accent(ctx);
        }

        GradientDrawable shape = new GradientDrawable();
        shape.setCornerRadius(10000f);   // stessa forma a pillola dei tasti di serie
        if (width > 0) it.tugaia56.obsidian.xposed.utils.GradientBorder.setStroke(shape, Math.max(1, stroke), borderColor);

        if (mode == 0 && original != null) {
            // sfondo di serie (con il suo effetto al tocco) piu' il solo bordo sopra
            key.setBackground(new LayerDrawable(new Drawable[]{original, shape}));
            return;
        }
        if (mode == 1) shape.setColor(accent(ctx));
        else if (mode == 2) shape.setColor(intProp(PROP_FILL_COLOR, accent(ctx)));
        GradientDrawable mask = new GradientDrawable();
        mask.setCornerRadius(10000f);
        mask.setColor(0xFFFFFFFF);
        key.setBackground(new RippleDrawable(ColorStateList.valueOf(0x40FFFFFF), shape, mask));
    }

    /** Il tastierino e' stato personalizzato (nel modulo)? Solo allora si toccano pannello e pulsante. */
    private static boolean customised() {
        return intProp(PROP_FILL, 0) != 0 || intProp(PROP_BORDER, 0) != 0 || !"0".equals(prop(PROP_NUMBER, "0"));
    }

    private static String idName(View v) {
        try {
            return v.getId() > 0 && (v.getId() >>> 24) == 0x7f ? v.getResources().getResourceEntryName(v.getId()) : "";
        } catch (Resources.NotFoundException e) {
            return "";
        }
    }

    private static int page(Context ctx) {
        Resources r = ctx.getResources();
        int id = r.getIdentifier("background_dark", "color", "android");
        return id != 0 ? 0xFF000000 | r.getColor(id, null) : it.tugaia56.obsidian.xposed.utils.AccentUtil.themeBackground();
    }

    /** Pannello (la forma con gli angoli in alto resta, cambia il colore) e pulsante di chiamata. */
    private void stylePanel(View v) {
        String name = idName(v);
        boolean panel = "dialpad_view".equals(name) || "dialpad_view_vertical".equals(name) || "dialpad_search_dialpad_view".equals(name)
                || "dialpad_call_buttons".equals(name) || "digits_container".equals(name);
        boolean call = name.startsWith("dialpad_") && name.endsWith("call_button");
        if (panel) mPanels.put(v, Boolean.TRUE);
        if ("incall_main_buttons_container".equals(name)) {
            mCallSheet = new java.lang.ref.WeakReference<>(v);
            return;
        }
        // pillola del tab attivo in basso: accento pieno (l'icona sopra e' bianca)
        if ("navigation_bar_item_active_indicator_view".equals(name)) {
            tint(v, accent(v.getContext()));
            watch(v, () -> tint(v, accent(v.getContext())));
            return;
        }
        // "Cerca nei contatti": ha il bordo, quindi dentro lo sfondo del Theme
        if ("search_bar".equals(name)) {
            tint(v, page(v.getContext()));
            watch(v, () -> tint(v, page(v.getContext())));
            return;
        }
        // barra in basso: sfondo del Theme con una riga sottile in alto
        if ("navigation_bar_layout".equals(name)) {
            Runnable bar = () -> {
                // il suo fondo ignora la tinta: si sostituisce
                int page = page(v.getContext());
                if (!(v.getBackground() instanceof android.graphics.drawable.ColorDrawable)
                        || ((android.graphics.drawable.ColorDrawable) v.getBackground()).getColor() != page) {
                    v.setBackgroundTintList(null);
                    v.setBackground(new android.graphics.drawable.ColorDrawable(page));
                }
                if (v.getForeground() instanceof BarFrame) {
                    ((BarFrame) v.getForeground()).setClosed(keypadFrame(v));
                } else {
                    Resources r = v.getResources();
                    android.view.WindowInsets insets = v.getRootWindowInsets();
                    android.view.RoundedCorner corner = insets == null ? null : insets.getRoundedCorner(android.view.RoundedCorner.POSITION_BOTTOM_LEFT);
                    if (corner == null) return;   // non ancora pronto: al prossimo disegno
                    int id = r.getIdentifier("ripple_material_dark", "color", "android");
                    int line = id != 0 ? r.getColor(id, null) : 0x80000000 | (accent(v.getContext()) & 0xFFFFFF);
                    BarFrame frame = new BarFrame(accent(v.getContext()), line, corner.getRadius() * cornerScale(), r.getDisplayMetrics().density);
                    frame.setClosed(keypadFrame(v));
                    v.setForeground(frame);
                }
            };
            bar.run();
            watch(v, bar);
            return;
        }
        if (!panel && !call) return;
        apply(v, call);
        // l'app rimette i suoi colori dopo: si ricontrolla prima di disegnare
        if (XposedHelpers.getAdditionalInstanceField(v, WATCHED) != null) return;
        XposedHelpers.setAdditionalInstanceField(v, WATCHED, Boolean.TRUE);
        v.getViewTreeObserver().addOnPreDrawListener(() -> {
            try {
                apply(v, call);
            } catch (Throwable ignored) {}
            return true;
        });
    }

    private final java.util.WeakHashMap<View, Boolean> mPanels = new java.util.WeakHashMap<>();

    /** Cornice chiusa solo col tastierino: appena si tocca un'altra scheda sparisce, senza aspettare che scivoli via. */
    private boolean keypadFrame(View bar) {
        int id = bar.getResources().getIdentifier("tab_dialpad", "id", PKG);
        View tab = id != 0 ? bar.findViewById(id) : null;
        if (tab != null && !tab.isSelected()) return false;
        return keypadOpen();
    }

    /** Il tastierino e' sullo schermo? */
    private boolean keypadOpen() {
        android.graphics.Rect seen = new android.graphics.Rect();
        for (View v : mPanels.keySet()) {
            if (v != null && v.isShown() && v.getGlobalVisibleRect(seen)
                    && seen.height() > 40 * v.getResources().getDisplayMetrics().density) return true;
        }
        return false;
    }

    /**
     * Cornice della barra in basso. Sempre: in alto una riga sottile (ripple_material_dark). Solo col tastierino aperto
     * (che continua sopra): ai lati e sotto il bordo del pannello, con gli angoli bassi tondi come lo schermo.
     */
    private static final class BarFrame extends Drawable {
        private final android.graphics.Paint mSides = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Paint mTop = new android.graphics.Paint();
        private final android.graphics.Path mPath = new android.graphics.Path();
        private final float mRadius, mRaise, mTopHeight;
        private boolean mClosed;

        void setClosed(boolean closed) {
            if (mClosed == closed) return;
            mClosed = closed;
            invalidateSelf();
        }

        BarFrame(int accent, int line, float screenRadius, float dp) {
            mSides.setStyle(android.graphics.Paint.Style.STROKE);
            mSides.setStrokeWidth(Math.round(1.5f * dp));
            mSides.setColor(accent);
            mTop.setColor(line);
            mTopHeight = Math.max(1, Math.round(0.75f * dp));
            mRaise = 3 * dp;                                  // la parte bassa sta un po' dentro, per non sparire sul bordo
            mRadius = Math.max(0, screenRadius - mRaise);
        }

        @Override protected void onBoundsChange(android.graphics.Rect b) {
            float half = mSides.getStrokeWidth() / 2f;
            float left = b.left + half, right = b.right - half, bottom = b.bottom - mRaise - half, r = mRadius;
            mPath.rewind();
            mPath.moveTo(left, b.top);
            mPath.lineTo(left, bottom - r);
            mPath.arcTo(left, bottom - 2 * r, left + 2 * r, bottom, 180, -90, false);
            mPath.lineTo(right - r, bottom);
            mPath.arcTo(right - 2 * r, bottom - 2 * r, right, bottom, 90, -90, false);
            mPath.lineTo(right, b.top);
        }

        @Override public void draw(android.graphics.Canvas canvas) {
            android.graphics.Rect b = getBounds();
            canvas.drawRect(b.left, b.top, b.right, b.top + mTopHeight, mTop);
            if (mClosed) {
                mSides.setShader(null);
                it.tugaia56.obsidian.xposed.utils.GradientBorder.tint(mSides, b.left, b.top, b.right, b.bottom);
                canvas.drawPath(mPath, mSides);
            }
        }

        @Override public void setAlpha(int alpha) { mSides.setAlpha(alpha); }

        @Override public void setColorFilter(android.graphics.ColorFilter filter) { mSides.setColorFilter(filter); }

        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }

    private static void tint(View v, int color) {
        if (v.getBackground() == null) return;
        if (v.getBackgroundTintList() == null || v.getBackgroundTintList().getDefaultColor() != color) {
            v.setBackgroundTintMode(android.graphics.PorterDuff.Mode.SRC_IN);
            v.setBackgroundTintList(ColorStateList.valueOf(color));
        }
    }

    /** L'app rimette i suoi colori dopo: si ricontrolla prima di ogni disegno. */
    private static void watch(View v, Runnable check) {
        if (XposedHelpers.getAdditionalInstanceField(v, WATCHED) != null) return;
        XposedHelpers.setAdditionalInstanceField(v, WATCHED, Boolean.TRUE);
        v.getViewTreeObserver().addOnPreDrawListener(() -> {
            try {
                check.run();
            } catch (Throwable ignored) {}
            return true;
        });
    }

    private void apply(View v, boolean call) {
        if (!call) {
            if ("dialpad_search_dialpad_view".equals(idName(v))) border(v);
            // i contenitori parenti del pannello hanno a volte il colore: si controlla fino a due livelli sopra
            View x = v;
            for (int i = 0; i < 3 && x != null; i++) {
                Drawable bg = x.getBackground();
                int color = page(v.getContext());
                if (bg != null && (x.getBackgroundTintList() == null || x.getBackgroundTintList().getDefaultColor() != color)) {
                    x.setBackgroundTintMode(android.graphics.PorterDuff.Mode.SRC_IN);
                    x.setBackgroundTintList(ColorStateList.valueOf(color));
                }
                x = "dialpad_search_dialpad_view".equals(idName(x)) ? null : x.getParent() instanceof View ? (View) x.getParent() : null;
            }
            return;
        }
        if (!(v instanceof TextView)) return;
        TextView button = (TextView) v;
        int acc = accent(v.getContext());
        if (button.getBackgroundTintList() == null || button.getBackgroundTintList().getDefaultColor() != acc) {
            button.setBackgroundTintList(ColorStateList.valueOf(acc));
        }
        if (button.getCurrentTextColor() != 0xFFFFFFFF) button.setTextColor(0xFFFFFFFF);
        // la cornetta: l'app la ritinge quando vuole, ogni disegno nuovo si colora una volta sola
        for (Drawable[] set : new Drawable[][]{button.getCompoundDrawablesRelative(), button.getCompoundDrawables()}) {
            for (Drawable d : set) {
                // un filtro colore, non una tinta: l'app rimette la sua tinta, il filtro vince sempre
                if (d != null && mWhiteIcons.put(d, Boolean.TRUE) == null) {
                    d.setColorFilter(0xFFFFFFFF, android.graphics.PorterDuff.Mode.SRC_IN);
                    button.invalidate();
                }
            }
        }
    }

    /** Bordo accento sopra e ai lati del pannello (sotto c'e' la barra: niente riga), con gli angoli in alto tondi. */
    private void border(View panel) {
        if (panel.getForeground() instanceof PanelBorder) return;
        float dp = panel.getResources().getDisplayMetrics().density;
        panel.setForeground(new PanelBorder(24 * dp, 1.5f * dp, accent(panel.getContext())));
    }

    private static final class PanelBorder extends Drawable {
        private final android.graphics.Paint mPaint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Path mPath = new android.graphics.Path();
        private final float mRadius;

        PanelBorder(float radius, float width, int color) {
            mRadius = radius;
            mPaint.setStyle(android.graphics.Paint.Style.STROKE);
            mPaint.setStrokeWidth(width);
            mPaint.setColor(color);
        }

        @Override protected void onBoundsChange(android.graphics.Rect bounds) {
            float half = mPaint.getStrokeWidth() / 2f;
            float left = bounds.left + half, right = bounds.right - half, top = bounds.top + half, r = mRadius - half;
            mPath.rewind();
            mPath.moveTo(left, bounds.bottom);
            mPath.lineTo(left, top + r);
            mPath.arcTo(left, top, left + 2 * r, top + 2 * r, 180, 90, false);
            mPath.lineTo(right - r, top);
            mPath.arcTo(right - 2 * r, top, right, top + 2 * r, 270, 90, false);
            mPath.lineTo(right, bounds.bottom);
        }

        @Override public void draw(android.graphics.Canvas canvas) { canvas.drawPath(mPath, mPaint); }

        @Override public void setAlpha(int alpha) { mPaint.setAlpha(alpha); }

        @Override public void setColorFilter(android.graphics.ColorFilter filter) { mPaint.setColorFilter(filter); }

        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }

    private final java.util.WeakHashMap<Drawable, Boolean> mWhiteIcons = new java.util.WeakHashMap<>();

    /**
     * Le card delle chiamate (Compose) sono disegnate col colore di sistema system_surface_container_high_dark: al loro
     * posto sfondo del Theme con bordo accento. Il colore si legge dal telefono (cambia col Theme).
     */
    private void cards(ClassLoader loader) {
        final float dp = Resources.getSystem().getDisplayMetrics().density;
        final android.graphics.Paint border = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        border.setStyle(android.graphics.Paint.Style.STROKE);
        border.setStrokeWidth(1.5f * dp);
        final android.graphics.RectF box = new android.graphics.RectF();
        XC_MethodHook draw = new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam p) {
                try {
                    Object last = p.args[p.args.length - 1];
                    if (!(last instanceof android.graphics.Paint) || !readCardColours()) return;
                    android.graphics.Paint paint = (android.graphics.Paint) last;
                    int old = paint.getColor();
                    if ((old & 0xFFFFFF) != mCard || paint.getStyle() != android.graphics.Paint.Style.FILL) return;
                    android.graphics.RectF size = bounds(p.args);
                    if (size == null) return;
                    // le card (piene e larghe) e il pulsante "Visualizza contatti" (stesso colore, un po' trasparente)
                    boolean card = (old >>> 24) == 0xFF && size.width() >= 200 * dp && size.height() >= 40 * dp;
                    boolean pill = (old >>> 24) != 0xFF && (old >>> 24) > 0x40 && size.width() >= 120 * dp
                            && size.width() <= 260 * dp && size.height() >= 28 * dp && size.height() <= 64 * dp;
                    if (!card && !pill) return;
                    if (!customised()) return;
                    p.setObjectExtra("old", old);
                    paint.setColor(0xFF000000 | mPage);
                } catch (Throwable ignored) {}
            }

            @Override protected void afterHookedMethod(MethodHookParam p) {
                try {
                    Object old = p.getObjectExtra("old");
                    if (old == null) return;
                    ((android.graphics.Paint) p.args[p.args.length - 1]).setColor((Integer) old);
                    android.graphics.Canvas canvas = (android.graphics.Canvas) p.thisObject;
                    border.setColor(0xFF000000 | mAccent);
                    // bordo sfumato del modulo (spento: resta il colore pieno)
                    border.setShader(null);
                    android.graphics.RectF gb = bounds(p.args);
                    if (gb != null) it.tugaia56.obsidian.xposed.utils.GradientBorder.tint(border, gb.left, gb.top, gb.right, gb.bottom);
                    float half = border.getStrokeWidth() / 2f;
                    if (p.args[0] instanceof android.graphics.Path) {
                        if (sheetBorder(canvas, bounds(p.args), border, dp)) return;
                        canvas.drawPath((android.graphics.Path) p.args[0], border);
                        return;
                    }
                    box.set(bounds(p.args));
                    box.inset(half, half);
                    if (p.method.getName().equals("drawRoundRect")) {
                        int radius = p.args[0] instanceof android.graphics.RectF ? 1 : 4;
                        canvas.drawRoundRect(box, (Float) p.args[radius], (Float) p.args[radius + 1], border);
                    } else canvas.drawRect(box, border);
                } catch (Throwable ignored) {}
            }
        };
        try {
            Class<?> canvas = XposedHelpers.findClass("android.graphics.BaseRecordingCanvas", loader);
            for (String method : new String[]{"drawRect", "drawRoundRect", "drawPath"}) XposedBridge.hookAllMethods(canvas, method, draw);
        } catch (Throwable t) {
            XposedBridge.log("[ Obsidian ] DialerKeypadMod cards: " + t);
        }
    }

    /** Il pannello dei pulsanti della chiamata: arriva in fondo allo schermo. */
    private java.lang.ref.WeakReference<View> mCallSheet;

    private View callSheet() {
        return mCallSheet == null ? null : mCallSheet.get();
    }

    /**
     * Bordo del pannello della chiamata: la forma disegnata dall'app ha il fondo dritto, che negli angoli tondi dello
     * schermo si perde. Al suo posto un bordo con gli angoli in basso tondi come lo schermo. False se la forma e' un'altra.
     */
    private boolean sheetBorder(android.graphics.Canvas canvas, android.graphics.RectF shape, android.graphics.Paint border, float dp) {
        View sheet = callSheet();
        if (sheet == null || Math.abs(shape.width() - sheet.getWidth()) > 1 || Math.abs(shape.height() - sheet.getHeight()) > 1) return false;
        android.view.WindowInsets insets = sheet.getRootWindowInsets();
        android.view.RoundedCorner corner = insets == null ? null : insets.getRoundedCorner(android.view.RoundedCorner.POSITION_BOTTOM_LEFT);
        if (corner == null) return false;
        float half = border.getStrokeWidth() / 2f, raise = 3 * dp;
        float top = 32 * dp - half, bottom = Math.max(0, corner.getRadius() * cornerScale() - raise);
        android.graphics.Path path = new android.graphics.Path();
        path.addRoundRect(new android.graphics.RectF(shape.left + half, shape.top + half, shape.right - half, shape.bottom - raise - half),
                new float[]{top, top, top, top, bottom, bottom, bottom, bottom}, android.graphics.Path.Direction.CW);
        canvas.drawPath(path, border);
        return true;
    }

    /**
     * Pulsanti attivi in chiamata (Vivavoce, Tastierino...): invece del quadrato bianco con l'icona accento, quadrato
     * accento con l'icona bianca. Compose disegna il quadrato e subito dopo la sua icona.
     */
    private void inCallButtons(ClassLoader loader) {
        final float dp = Resources.getSystem().getDisplayMetrics().density;
        final boolean[] iconNext = new boolean[1];
        XC_MethodHook draw = new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam p) {
                try {
                    if (callSheet() == null) return;
                    if ("drawBitmap".equals(p.method.getName())) {
                        if (!iconNext[0]) return;
                        // l'icona e' la prima immagine piccola dopo il quadrato: bianca, qualunque colore avesse
                        // (accento nella versione vecchia, viola scuro "on primary" in quella nuova)
                        for (Object arg : p.args) {
                            if (!(arg instanceof android.graphics.Bitmap)) continue;
                            iconNext[0] = false;
                            if (((android.graphics.Bitmap) arg).getWidth() <= 128) whiten(p);
                            break;
                        }
                        return;
                    }
                    Object last = p.args[p.args.length - 1];
                    if (!(last instanceof android.graphics.Paint)) return;
                    android.graphics.Paint paint = (android.graphics.Paint) last;
                    if (paint.getStyle() != android.graphics.Paint.Style.FILL) return;
                    // quadrato attivo: bianco (si ricolora in accento) oppure gia' accento (la versione nuova del Telefono)
                    boolean white = paint.getColor() == 0xFFFFFFFF;
                    if (!white && paint.getColor() != (0xFF000000 | mAccent)) return;
                    android.graphics.RectF size = bounds(p.args);
                    if (size == null || Math.abs(size.width() - 72 * dp) > 3 * dp || Math.abs(size.height() - 68 * dp) > 3 * dp) return;
                    if (!customised() || !readCardColours()) return;
                    if (white) {
                        p.setObjectExtra("button", paint);
                        paint.setColor(0xFF000000 | mAccent);
                    }
                    iconNext[0] = true;
                } catch (Throwable ignored) {}
            }

            @Override protected void afterHookedMethod(MethodHookParam p) {
                Object button = p.getObjectExtra("button");
                if (button != null) ((android.graphics.Paint) button).setColor(0xFFFFFFFF);
                Object icon = p.getObjectExtra("icon");
                if (icon != null) ((android.graphics.Paint) icon).setColorFilter((android.graphics.ColorFilter) p.getObjectExtra("iconFilter"));
            }
        };
        try {
            Class<?> canvas = XposedHelpers.findClass("android.graphics.BaseRecordingCanvas", loader);
            for (String method : new String[]{"drawRect", "drawRoundRect", "drawBitmap"}) XposedBridge.hookAllMethods(canvas, method, draw);
        } catch (Throwable t) {
            XposedBridge.log("[ Obsidian ] DialerKeypadMod in call: " + t);
        }
    }

    /**
     * Dal Telefono 250 la Home e' un solo riquadro Compose: la foto di un Preferito e' disegnata da vlh.a, che le da'
     * la misura con azj.g(modificatore, 56dp). Solo mentre gira vlh.a i 56dp diventano 84, con ai lati (dlz.cB e' il padding)
     * lo spazio che serve perche' sullo schermo ce ne stiano 3. I nomi sono offuscati e
     * cambiano a ogni versione del Telefono: senza la versione giusta non si aggancia niente.
     */
    private static final long NEW_HOME_VERSION = 20310948L;

    private void favBigNewHome(ClassLoader loader) {
        if (!"1".equals(prop(PROP_FAV_BIG, "0"))) return;
        try {
            if (mContext.getPackageManager().getPackageInfo(PKG, 0).getLongVersionCode() != NEW_HOME_VERSION) return;
            final ThreadLocal<Boolean> inPhoto = new ThreadLocal<>();
            Class<?> photo = XposedHelpers.findClass("vlh", loader);
            XposedBridge.hookAllMethods(photo, "a", new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam p) { inPhoto.set(Boolean.TRUE); }
                @Override protected void afterHookedMethod(MethodHookParam p) { inPhoto.set(Boolean.FALSE); }
            });
            final boolean[] logged = new boolean[1];
            final Class<?> padding = XposedHelpers.findClass("dlz", loader);
            XC_MethodHook size = new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam p) {
                    float dp = (Float) p.args[1];
                    if (inPhoto.get() != Boolean.TRUE || (dp != 56f && dp != 20f)) return;
                    // 3 Preferiti per schermata (16dp sono i margini della fila, 84 la foto)
                    int width = mContext.getResources().getConfiguration().smallestScreenWidthDp;
                    float side = Math.max(6f, ((width - 16) / 3f - 84f) / 2f);
                    // 56 = la foto; 20 = il pallino con la cornetta, che va tenuto attaccato alla foto
                    float start = dp == 56f ? side : 0f;
                    p.args[0] = XposedHelpers.callStaticMethod(padding, "cB", p.args[0], start, 0f, side, 0f);
                    if (dp != 56f) return;
                    p.args[1] = 84f;
                    if (logged[0]) return;
                    logged[0] = true;
                    XposedBridge.log("[ Obsidian ] DialerKeypadMod: favourite photo 56 -> 84");
                }
            };
            for (java.lang.reflect.Method m : XposedHelpers.findClass("azj", loader).getDeclaredMethods()) {
                Class<?>[] t = m.getParameterTypes();
                if ("g".equals(m.getName()) && t.length == 2 && t[1] == float.class) XposedBridge.hookMethod(m, size);
            }
            for (java.lang.reflect.Method m : photo.getDeclaredMethods()) {
                if ("a".equals(m.getName())) XposedBridge.deoptimizeMethod(m);
            }
        } catch (Throwable t) {
            XposedBridge.log("[ Obsidian ] DialerKeypadMod favBigNewHome: " + t);
        }
    }

    /** La striscia dei Preferiti: un riquadro Compose dentro l'elenco chiamate. */
    private static boolean isFavourites(View v) {
        if (!"androidx.compose.ui.platform.ComposeView".equals(v.getClass().getName())) return false;
        if (!(v.getParent() instanceof View) || ((View) v.getParent()).getId() != 2) return false;
        Object list = ((View) v.getParent()).getParent();
        return list instanceof View && "call_log_recycler_view".equals(idName((View) list));
    }

    /**
     * Foto dei Preferiti una volta e mezza: a quel solo riquadro si da' una densita' piu' alta, con le scritte
     * ridotte in proporzione perche' restino grandi come prima. Va fatto prima che Compose costruisca il contenuto.
     */
    private static void enlarge(View v) {
        Context ctx = v.getContext();
        android.content.res.Configuration now = ctx.getResources().getConfiguration();
        android.content.res.Configuration big = new android.content.res.Configuration();
        big.densityDpi = Math.round(now.densityDpi * 1.5f);
        big.fontScale = now.fontScale / 1.5f;
        android.view.ContextThemeWrapper wrapper = new android.view.ContextThemeWrapper(ctx, ctx.getTheme());
        wrapper.applyOverrideConfiguration(big);
        XposedHelpers.setObjectField(v, "mContext", wrapper);
        XposedBridge.log("[ Obsidian ] DialerKeypadMod: favourites enlarged");
    }


    private final java.util.Set<String> mPhotoSeen = new java.util.HashSet<>();

    /**
     * Bordo (accento, o sfumato col "Bordo sfumato" del modulo) attorno alle foto tonde dei Preferiti. Le foto sono
     * disegnate da Compose come immagini ritagliate in un cerchio: dopo averle disegnate si traccia l'anello dentro il
     * ritaglio. Si riconoscono dalla misura (quadrate e piu' grandi delle foto dell'elenco chiamate).
     */
    private void favBorder(ClassLoader loader) {
        final float dp = Resources.getSystem().getDisplayMetrics().density;
        final android.graphics.Paint ring = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        ring.setStyle(android.graphics.Paint.Style.STROKE);
        XC_MethodHook draw = new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam p) {
                try {
                    if (!(p.args[0] instanceof android.graphics.Bitmap)) return;
                    if (!"1".equals(prop(PROP_FAV_BORDER, "0")) || !readCardColours()) return;
                    float l, t, r, b;
                    if (p.args.length == 4 && p.args[2] instanceof android.graphics.RectF) {
                        android.graphics.RectF d = (android.graphics.RectF) p.args[2];
                        l = d.left; t = d.top; r = d.right; b = d.bottom;
                    } else if (p.args.length == 4 && p.args[2] instanceof android.graphics.Rect) {
                        android.graphics.Rect d = (android.graphics.Rect) p.args[2];
                        l = d.left; t = d.top; r = d.right; b = d.bottom;
                    } else return;
                    float w = r - l, h = b - t;
                    if (mPhotoSeen.add(Math.round(w / dp) + "x" + Math.round(h / dp))) {
                        XposedBridge.log("[ Obsidian ] DialerKeypadMod photo: " + Math.round(w / dp) + "x" + Math.round(h / dp) + " dp");
                    }
                    if (w < 52 * dp || w > 140 * dp || Math.abs(w - h) > 2 * dp) return;
                    float width = 2f * dp, half = width / 2f;
                    ring.setStrokeWidth(width);
                    ring.setColor(0xFF000000 | mAccent);
                    ring.setShader(null);
                    it.tugaia56.obsidian.xposed.utils.GradientBorder.tint(ring, l, t, r, b);
                    ((android.graphics.Canvas) p.thisObject).drawCircle((l + r) / 2f, (t + b) / 2f, w / 2f - half, ring);
                } catch (Throwable ignored) {}
            }
        };
        try {
            Class<?> canvas = XposedHelpers.findClass("android.graphics.BaseRecordingCanvas", loader);
            XposedBridge.hookAllMethods(canvas, "drawBitmap", draw);
        } catch (Throwable t) {
            XposedBridge.log("[ Obsidian ] DialerKeypadMod favBorder: " + t);
        }
    }

    /**
     * Il pallino con la cornetta sulle foto dei Preferiti ha il colore dello sfondo: al suo posto l'accento. Si
     * riconosce da come e' disegnato (pieno, tondo, piccolo, del colore dello sfondo).
     */
    private void badges(ClassLoader loader) {
        final float dp = Resources.getSystem().getDisplayMetrics().density;
        final java.util.Map<Object, Boolean> iconNext = new java.util.WeakHashMap<>();
        XC_MethodHook draw = new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam p) {
                try {
                    String drawn = p.method.getName();
                    if (("drawBitmap".equals(drawn) || "drawPath".equals(drawn)) && iconNext.remove(p.thisObject) != null) {
                        whiten(p);
                        return;
                    }
                    Object last = p.args[p.args.length - 1];
                    if (!(last instanceof android.graphics.Paint) || !readCardColours()) return;
                    android.graphics.Paint paint = (android.graphics.Paint) last;
                    int old = paint.getColor();
                    if ("drawBitmap".equals(drawn)) return;
                    if ((old >>> 24) != 0xFF || (old & 0xFFFFFF) != mPage || paint.getStyle() != android.graphics.Paint.Style.FILL) return;
                    float w, h;
                    if (p.method.getName().equals("drawCircle")) {
                        w = h = 2 * (Float) p.args[2];
                    } else {
                        android.graphics.RectF size = bounds(p.args);
                        if (size == null) return;
                        w = size.width();
                        h = size.height();
                    }
                    if (w < 14 * dp || w > 44 * dp || Math.abs(w - h) > 2 * dp || !customised()) return;
                    if (mBadgeSeen.add(p.method.getName() + " " + Math.round(w))) {
                        XposedBridge.log("[ Obsidian ] DialerKeypadMod badge: " + p.method.getName() + " " + w + "x" + h);
                    }
                    p.setObjectExtra("badge", old);
                    paint.setColor(0xFF000000 | mAccent);
                    iconNext.put(p.thisObject, Boolean.TRUE);
                } catch (Throwable ignored) {}
            }

            @Override protected void afterHookedMethod(MethodHookParam p) {
                Object old = p.getObjectExtra("badge");
                if (old != null) ((android.graphics.Paint) p.args[p.args.length - 1]).setColor((Integer) old);
                Object icon = p.getObjectExtra("icon");
                if (icon != null) ((android.graphics.Paint) icon).setColorFilter((android.graphics.ColorFilter) p.getObjectExtra("iconFilter"));
            }
        };
        try {
            Class<?> canvas = XposedHelpers.findClass("android.graphics.BaseRecordingCanvas", loader);
            for (String method : new String[]{"drawCircle", "drawOval", "drawRoundRect", "drawPath", "drawBitmap"}) {
                XposedBridge.hookAllMethods(canvas, method, draw);
            }
        } catch (Throwable t) {
            XposedBridge.log("[ Obsidian ] DialerKeypadMod badge: " + t);
        }
    }

    /** Il disegno in corso (la cornetta del pallino) esce bianco, qualunque colore avesse. */
    private static void whiten(XC_MethodHook.MethodHookParam p) {
        tint(p, 0xFFFFFFFF);
    }

    private static void tint(XC_MethodHook.MethodHookParam p, int color) {
        Class<?>[] types = ((java.lang.reflect.Method) p.method).getParameterTypes();
        for (int i = types.length - 1; i >= 0; i--) {
            if (types[i] != android.graphics.Paint.class) continue;
            if (p.args[i] == null) p.args[i] = new android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG);
            android.graphics.Paint paint = (android.graphics.Paint) p.args[i];
            p.setObjectExtra("icon", paint);
            p.setObjectExtra("iconFilter", paint.getColorFilter());
            paint.setColorFilter(new android.graphics.BlendModeColorFilter(color, android.graphics.BlendMode.SRC_IN));
            return;
        }
    }

    private final java.util.Set<String> mBadgeSeen = java.util.concurrent.ConcurrentHashMap.newKeySet();

    /** Il rosa "errore" di Material con cui l'app scrive le chiamate perse e bloccate. */
    private static final int PINK = 0xF2B8B5;

    private int mRippleId;

    /** Letto ogni volta (cambia col Theme): serve solo per le poche scritte rosa e per "Rifiuta". */
    private int ripple() {
        android.app.Application app = it.tugaia56.obsidian.xposed.bridge.AndroidAppHelper.currentApplication();
        if (app == null) return 0;
        if (mRippleId == 0) mRippleId = app.getResources().getIdentifier("ripple_material_dark", "color", "android");
        return mRippleId == 0 ? 0 : app.getResources().getColor(mRippleId, null);
    }

    /**
     * Scritte e freccette rosa delle chiamate perse o bloccate (Compose, nomi dei colori nascosti): al loro posto
     * ripple_material_dark. Si cambia il pennello solo per quel disegno.
     */
    private void pinkCalls(ClassLoader loader) {
        XC_MethodHook draw = new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam p) {
                try {
                    android.graphics.Paint paint = null;
                    for (int i = p.args.length - 1; i >= 0 && paint == null; i--) {
                        if (p.args[i] instanceof android.graphics.Paint) paint = (android.graphics.Paint) p.args[i];
                    }
                    if (paint == null) return;
                    android.graphics.ColorFilter filter = paint.getColorFilter();
                    boolean tinted = filter instanceof android.graphics.BlendModeColorFilter
                            && (((android.graphics.BlendModeColorFilter) filter).getColor() & 0xFFFFFF) == PINK;
                    boolean written = (paint.getColor() & 0xFFFFFF) == PINK;
                    if (!tinted && !written || !customised() || ripple() == 0) return;
                    if (tinted) {
                        p.setObjectExtra("filter", filter);
                        paint.setColorFilter(new android.graphics.BlendModeColorFilter(ripple(),
                                ((android.graphics.BlendModeColorFilter) filter).getMode()));
                    }
                    if (written) {
                        p.setObjectExtra("color", paint.getColor());
                        paint.setColor(ripple());
                    }
                    p.setObjectExtra("paint", paint);
                } catch (Throwable ignored) {}
            }

            @Override protected void afterHookedMethod(MethodHookParam p) {
                Object paint = p.getObjectExtra("paint");
                if (paint == null) return;
                Object color = p.getObjectExtra("color"), filter = p.getObjectExtra("filter");
                if (color != null) ((android.graphics.Paint) paint).setColor((Integer) color);
                if (filter != null) ((android.graphics.Paint) paint).setColorFilter((android.graphics.ColorFilter) filter);
            }
        };
        try {
            Class<?> canvas = XposedHelpers.findClass("android.graphics.BaseRecordingCanvas", loader);
            for (String method : new String[]{"drawText", "drawTextRun", "drawPath", "drawBitmap"}) {
                XposedBridge.hookAllMethods(canvas, method, draw);
            }
            // le freccette sono disegnate prima in un'immagine a parte (tela normale), poi incollata
            for (String method : new String[]{"drawPath", "drawBitmap"}) {
                XposedBridge.hookAllMethods(android.graphics.Canvas.class, method, draw);
            }
        } catch (Throwable t) {
            XposedBridge.log("[ Obsidian ] DialerKeypadMod pink: " + t);
        }
    }

    private static android.graphics.RectF bounds(Object[] a) {
        if (a[0] instanceof android.graphics.RectF) return (android.graphics.RectF) a[0];
        if (a[0] instanceof android.graphics.Path) {
            android.graphics.RectF r = new android.graphics.RectF();
            ((android.graphics.Path) a[0]).computeBounds(r, true);
            return r;
        }
        if (a[0] instanceof Float && a.length >= 5) return new android.graphics.RectF((Float) a[0], (Float) a[1], (Float) a[2], (Float) a[3]);
        return null;
    }

    private int mCard, mPage, mAccent;
    private boolean mCardColours;
    private long mColoursRead;

    /**
     * I colori cambiano mentre l'app e' aperta (al riavvio il Telefono parte prima che il Theme rimetta i suoi):
     * si rileggono, al massimo cinque volte al secondo perche' i disegni sono tantissimi.
     */
    private boolean readCardColours() {
        long now = android.os.SystemClock.uptimeMillis();
        if (mColoursRead != 0 && now - mColoursRead < 200) return mCardColours;
        android.app.Application app = it.tugaia56.obsidian.xposed.bridge.AndroidAppHelper.currentApplication();
        if (app == null) return false;
        Resources r = app.getResources();
        int id = r.getIdentifier("system_surface_container_high_dark", "color", "android");
        if (id == 0) return false;
        mColoursRead = now;
        mCard = r.getColor(id, null) & 0xFFFFFF;
        mPage = page(app) & 0xFFFFFF;
        mAccent = accent(app) & 0xFFFFFF;
        mCardColours = mCard != mPage;   // se sono uguali non c'e' niente da riconoscere
        return mCardColours;
    }

    private static long sLastIncoming;

    /**
     * Chiamata in arrivo con il telefono acceso e sbloccato: Android la mostra solo come notifica in alto. Qui, appena
     * l'app Telefono pubblica la notifica della chiamata (categoria "call" con intent a schermo intero), l'intent viene
     * lanciato subito, cosi' si apre la schermata con Rispondi e Rifiuta. Con telefono spento o bloccato ci pensa il sistema.
     */
    private void fullScreenCall() {
        XC_MethodHook h = new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                try {
                    if (!"1".equals(prop(PROP_FULL_CALL, "0"))) return;
                    android.app.Notification n = null;
                    for (Object a : param.args) if (a instanceof android.app.Notification) n = (android.app.Notification) a;
                    if (n != null && android.app.Notification.CATEGORY_CALL.equals(n.category)) {
                        XposedBridge.log("[ Obsidian ] DialerKeypadMod: call notification, fullScreenIntent=" + (n.fullScreenIntent != null));
                    }
                    if (n == null || n.fullScreenIntent == null || !android.app.Notification.CATEGORY_CALL.equals(n.category)) return;
                    long now = android.os.SystemClock.elapsedRealtime();
                    boolean fresh = now - sLastIncoming > 15000;   // gli aggiornamenti della stessa chiamata non la rilanciano
                    sLastIncoming = now;
                    if (!fresh) return;
                    Context ctx = param.thisObject instanceof Context ? (Context) param.thisObject
                            : (Context) XposedHelpers.getObjectField(param.thisObject, "mContext");
                    if (ctx == null) return;
                    android.os.PowerManager pm = (android.os.PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
                    android.app.KeyguardManager km = (android.app.KeyguardManager) ctx.getSystemService(Context.KEYGUARD_SERVICE);
                    if (pm == null || !pm.isInteractive() || (km != null && km.isKeyguardLocked())) return;
                    android.app.ActivityOptions o = android.app.ActivityOptions.makeBasic();
                    try {
                        XposedHelpers.callMethod(o, "setPendingIntentBackgroundActivityStartMode", 1);   // consentito
                    } catch (Throwable ignored) {}
                    n.fullScreenIntent.send(ctx, 0, null, null, null, null, o.toBundle());
                    XposedBridge.log("[ Obsidian ] DialerKeypadMod: incoming call -> full screen");
                } catch (Throwable t) {
                    XposedBridge.log("[ Obsidian ] DialerKeypadMod fullScreenCall: " + t);
                }
            }
        };
        XposedBridge.hookAllMethods(android.app.NotificationManager.class, "notify", h);
        XposedBridge.hookAllMethods(android.app.NotificationManager.class, "notifyAsUser", h);
        XposedBridge.hookAllMethods(android.app.Service.class, "startForeground", h);   // la chiamata in arrivo e' un servizio in primo piano
    }

    /**
     * Chiamata in arrivo: foto e numero stanno nello stesso riquadro Compose, quindi si da' al riquadro una densita'
     * diversa (le foto, in dp, cambiano misura) e si divide il fontScale per lo stesso fattore (le scritte restano uguali).
     * Va fatto prima che Compose costruisca il contenuto.
     */
    private static void incomingPhoto(View v) {
        float f = PHOTO_SCALE[Math.max(0, Math.min(3, intProp(PROP_PHOTO, 0)))];
        if (Math.abs(f - 1f) < 0.01f) return;
        Context ctx = v.getContext();
        android.content.res.Configuration now = ctx.getResources().getConfiguration();
        android.content.res.Configuration big = new android.content.res.Configuration();
        big.densityDpi = Math.round(now.densityDpi * f);
        big.fontScale = now.fontScale / f;
        android.view.ContextThemeWrapper wrapper = new android.view.ContextThemeWrapper(ctx, ctx.getTheme());
        wrapper.applyOverrideConfiguration(big);
        XposedHelpers.setObjectField(v, "mContext", wrapper);
        XposedBridge.log("[ Obsidian ] DialerKeypadMod: incoming photo x" + f);
    }

    /**
     * Chiamata in arrivo: la foto sta nel riquadro incall_data_container (nome e numero sono altrove), quindi basta
     * ingrandire quel riquadro attorno al centro della foto. Si cerca dall'Activity perche' l'aggancio all'attacco
     * delle view non scatta su questa schermata.
     */
    private static void incomingBox(final android.app.Activity act) {
        try {
            int id = act.getResources().getIdentifier("incall_data_container", "id", act.getPackageName());
            View box = id == 0 ? null : act.findViewById(id);
            if (box == null || !(box instanceof android.view.ViewGroup) || ((android.view.ViewGroup) box).getChildCount() == 0) return;
            float f = PHOTO_SCALE[Math.max(0, Math.min(3, intProp(PROP_PHOTO, 0)))];
            View photo = ((android.view.ViewGroup) box).getChildAt(0);
            float h = photo.getHeight() > 0 ? photo.getHeight() : 346f * 2;
            box.setPivotX(box.getWidth() / 2f);
            box.setPivotY(h / 2f);
            box.setScaleX(f);
            box.setScaleY(f);
            // la foto (raggio ~95dp attorno a 366dp) non deve salire sul numero: sopra resta libero fino a ~236dp
            box.setTranslationY(Math.max(0f, 95f * f - 124f) * box.getResources().getDisplayMetrics().density);
            if (!"1".equals(box.getTag(0x7f0b0000) == null ? "0" : "1")) {
                XposedBridge.log("[ Obsidian ] DialerKeypadMod: incoming photo x" + f + " box " + box.getWidth() + "x" + box.getHeight());
            }
        } catch (Throwable t) {
            XposedBridge.log("[ Obsidian ] DialerKeypadMod incomingBox: " + t);
        }
    }

    private static boolean isDark(int color) {
        return ((color >> 16) & 0xFF) < 0x40 && ((color >> 8) & 0xFF) < 0x40 && (color & 0xFF) < 0x40;
    }

    private static final float[] PHOTO_SCALE = {1f, 1.4f, 1.58f, 2.0f};

    /**
     * Foto del contatto in chiamata: e' dentro voice_center_fragment_container, che si ingrandisce (o riduce) attorno al
     * centro della foto; da una certa misura in su si abbassa un poco per non coprire il numero.
     */
    private static void photoSize(View v) {
        int level = Math.max(0, Math.min(3, intProp(PROP_PHOTO, 0)));
        float scale = PHOTO_SCALE[level];
        float dp = v.getResources().getDisplayMetrics().density;
        v.setPivotX(v.getWidth() > 0 ? v.getWidth() / 2f : 180 * dp);
        v.setPivotY(92 * dp);
        v.setScaleX(scale);
        v.setScaleY(scale);
        v.setTranslationY(Math.max(0f, 67.5f * scale - 82f) * dp);
    }

    /**
     * Pulsanti della chiamata: il rosso di "Chiudi" diventa accento con la cornetta bianca. In arrivo, l'onda scura
     * dello slider Rifiuta/Rispondi diventa accento.
     */
    private void callButtons(ClassLoader loader) {
        final float dp = Resources.getSystem().getDisplayMetrics().density;
        final boolean[] iconNext = new boolean[1];
        XC_MethodHook draw = new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam p) {
                try {
                    if (!"1".equals(prop(PROP_CALL_BTN, "0"))) return;
                    if ("drawBitmap".equals(p.method.getName())) {
                        // la cornetta e' la prima immagine piccola dopo il pulsante, oppure (premuto: Compose ridisegna solo il
                        // contenuto del pulsante, non la pillola) una piccola immagine con filtro scuro: sempre bianca
                        boolean dark = false;
                        for (Object arg : p.args) {
                            if (!(arg instanceof android.graphics.Paint)) continue;
                            android.graphics.ColorFilter f = ((android.graphics.Paint) arg).getColorFilter();
                            dark = f instanceof android.graphics.BlendModeColorFilter
                                    && isDark(((android.graphics.BlendModeColorFilter) f).getColor());
                        }
                        if (!iconNext[0] && !dark) return;
                        for (Object arg : p.args) {
                            if (!(arg instanceof android.graphics.Bitmap)) continue;
                            iconNext[0] = false;
                            if (((android.graphics.Bitmap) arg).getWidth() <= 128) whiten(p);
                            break;
                        }
                        return;
                    }
                    Object last = p.args[p.args.length - 1];
                    if (!(last instanceof android.graphics.Paint)) return;
                    android.graphics.Paint paint = (android.graphics.Paint) last;
                    if (paint.getStyle() != android.graphics.Paint.Style.FILL) return;
                    int c = paint.getColor();
                    if ((c & 0x00FFFFFF) == 0 && (c >>> 24) != 0) {
                        // Chiamata in arrivo: l'onda nera dietro il tasto da far scorrere (alta 72dp, parte dal centro
                        // di uno slider largo 288dp e sfuma allargandosi). Diventa accento, piu' tenue.
                        android.graphics.RectF wave = bounds(p.args);
                        if (wave == null || Math.abs(wave.height() - 72 * dp) > 2 * dp || wave.width() > 292 * dp
                                || Math.abs(wave.centerX() - 144 * dp) > 3 * dp || !readCardColours()) return;
                        p.setObjectExtra("button", paint);
                        p.setObjectExtra("buttonColor", c);
                        paint.setColor((((c >>> 24) / 2) << 24) | (mAccent & 0x00FFFFFF));
                        return;
                    }
                    if (c != 0xFFEE675C && c != 0xFF5BB974) return;
                    android.graphics.RectF size = bounds(p.args);
                    if (size == null) return;
                    int to;
                    // la larghezza di Chiudi segue quella dello schermo (152dp su OP12, 177dp su OP10)
                    if (c == 0xFFEE675C && size.width() > 140 * dp && size.width() < 240 * dp && Math.abs(size.height() - 72 * dp) < 4 * dp) {
                        if (!readCardColours()) return;
                        to = 0xFF000000 | mAccent;                                   // Chiudi (in chiamata): accento
                    } else if (Math.abs(size.width() - 88 * dp) < 6 * dp && Math.abs(size.height() - 72 * dp) < 6 * dp) {
                        if (!readCardColours()) return;
                        if (c == 0xFF5BB974) to = 0xFF000000 | mAccent;              // Rispondi: accento
                        else { to = ripple(); if (to == 0) return; }                // Rifiuta: ripple_material_dark
                    } else {
                        return;
                    }
                    p.setObjectExtra("button", paint);
                    p.setObjectExtra("buttonColor", c);
                    paint.setColor(to);
                    iconNext[0] = true;
                } catch (Throwable ignored) {}
            }

            @Override protected void afterHookedMethod(MethodHookParam p) {
                Object button = p.getObjectExtra("button");
                if (button != null) ((android.graphics.Paint) button).setColor((Integer) p.getObjectExtra("buttonColor"));
                Object icon = p.getObjectExtra("icon");
                if (icon != null) ((android.graphics.Paint) icon).setColorFilter((android.graphics.ColorFilter) p.getObjectExtra("iconFilter"));
            }
        };
        try {
            Class<?> canvas = XposedHelpers.findClass("android.graphics.BaseRecordingCanvas", loader);
            for (String method : new String[]{"drawRoundRect", "drawPath", "drawBitmap"}) XposedBridge.hookAllMethods(canvas, method, draw);
        } catch (Throwable t) {
            XposedBridge.log("[ Obsidian ] DialerKeypadMod call buttons: " + t);
        }
    }

    /** Le scritte dello slider, nelle lingue di Oxydian (l'app ha i nomi delle risorse offuscati). */
    private static final java.util.Set<String> SLIDER_WORDS = new java.util.HashSet<>(java.util.Arrays.asList(
            "Rifiuta", "Rispondi", "Decline", "Answer", "Ablehnen", "Annehmen", "Rechazar", "Responder", "Contestar",
            "Recusar", "Atender", "Отклонить", "Ответить", "Reddet", "Yanıtla", "Відхилити", "Відповісти",
            "Từ chối", "Trả lời", "Tolak", "Jawab", "拒绝", "接听"));
    private final java.util.Set<String> mSliderSeen = java.util.concurrent.ConcurrentHashMap.newKeySet();

    private void sliderFound(String what) {
        if (mSliderSeen.add(what)) XposedBridge.log("[ Obsidian ] DialerKeypadMod slider: " + what);
    }

    /**
     * Chiamata in arrivo: tasto da far scorrere (bianco, 96x72dp), cornetta verde e scritte Rifiuta/Rispondi.
     * Stile 1: tasto accento, cornetta e scritte bianche. Stile 2: tasto scuro con bordo, cornetta e scritte accento.
     */
    private void answerSlider(ClassLoader loader) {
        final float dp = Resources.getSystem().getDisplayMetrics().density;
        final boolean[] iconNext = new boolean[1];
        XC_MethodHook draw = new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam p) {
                try {
                    int style = intProp(PROP_SLIDER, 0);
                    int strip = intProp(PROP_SLIDER_BG, 0);
                    boolean stripOn = strip == 1 || strip == 2;
                    if (style != 1 && style != 2) {
                        if (!stripOn) return;
                    }
                    String m = p.method.getName();
                    Object last = p.args[p.args.length - 1];
                    android.graphics.Paint paint = last instanceof android.graphics.Paint ? (android.graphics.Paint) last : null;
                    if (stripOn && "drawRoundRect".equals(m) && paintStrip(p, paint, strip, dp)) return;
                    if (style != 1 && style != 2) return;
                    if (m.startsWith("drawText")) {
                        String text = drawnText(p.args);
                        if (paint == null || text == null || !SLIDER_WORDS.contains(text) || !readCardColours()) return;
                        keep(p, paint);
                        paint.setShader(null);   // il rosso/verde passa sulla scritta come sfumatura
                        paint.setColor((paint.getColor() & 0xFF000000) | (style == 1 ? 0x00FFFFFF : mAccent));
                        sliderFound("text " + text);
                        return;
                    }
                    int icon = 0xFF000000 | (style == 1 ? 0x00FFFFFF : mAccent);
                    if ("drawBitmap".equals(m)) {
                        boolean green = false;
                        if (paint != null && paint.getColorFilter() instanceof android.graphics.BlendModeColorFilter) {
                            green = (((android.graphics.BlendModeColorFilter) paint.getColorFilter()).getColor() & 0x00FFFFFF) == 0x5BB974;
                        }
                        for (Object arg : p.args) {
                            if (!(arg instanceof android.graphics.Bitmap)) continue;
                            if (((android.graphics.Bitmap) arg).getWidth() > 128 || !(green || iconNext[0])) return;
                            iconNext[0] = false;
                            if (!readCardColours()) return;
                            tint(p, 0xFF000000 | (style == 1 ? 0x00FFFFFF : mAccent));
                            sliderFound("handset bitmap");
                        }
                        return;
                    }
                    if (paint == null || paint.getStyle() != android.graphics.Paint.Style.FILL) return;
                    int c = paint.getColor();
                    android.graphics.RectF size = bounds(p.args);
                    if (size == null) return;
                    if ((c & 0x00FFFFFF) == 0x5BB974 && size.width() < 48 * dp && size.height() < 48 * dp) {
                        if (!readCardColours()) return;
                        keep(p, paint);
                        paint.setColor((c & 0xFF000000) | (icon & 0x00FFFFFF));
                        sliderFound("handset " + m);
                        return;
                    }
                    boolean white = ((c >> 16) & 0xFF) > 0xF0 && ((c >> 8) & 0xFF) > 0xF0 && (c & 0xFF) > 0xF0 && (c >>> 24) != 0;
                    if (!white || Math.abs(size.width() - 96 * dp) > 6 * dp || Math.abs(size.height() - 72 * dp) > 6 * dp
                            || !readCardColours()) return;
                    keep(p, paint);
                    paint.setColor((c & 0xFF000000) | (style == 1 ? mAccent : mPage));
                    if (style == 2) p.setObjectExtra("border", paint);
                    iconNext[0] = true;
                    sliderFound("knob " + m);
                } catch (Throwable t) {
                    sliderFound("error " + t);
                }
            }

            @Override protected void afterHookedMethod(MethodHookParam p) {
                try {
                    Object border = p.getObjectExtra("border");
                    if (border != null) {
                        android.graphics.Paint stroke = new android.graphics.Paint((android.graphics.Paint) border);
                        stroke.setStyle(android.graphics.Paint.Style.STROKE);
                        stroke.setStrokeWidth(1.5f * dp);
                        stroke.setColor((stroke.getColor() & 0xFF000000) | mAccent);
                        Object[] args = p.args.clone();
                        args[args.length - 1] = stroke;
                        XposedBridge.invokeOriginalMethod(p.method, p.thisObject, args);
                    }
                } catch (Throwable ignored) {}
                try {
                    Object strip = p.getObjectExtra("strip");
                    if (strip != null) outlineStrip(p, (float[]) strip, dp);
                } catch (Throwable ignored) {}
                Object paint = p.getObjectExtra("slider");
                if (paint != null) {
                    ((android.graphics.Paint) paint).setShader((android.graphics.Shader) p.getObjectExtra("sliderShader"));
                    ((android.graphics.Paint) paint).setColor((Integer) p.getObjectExtra("sliderColor"));
                }
                Object icon = p.getObjectExtra("icon");
                if (icon != null) ((android.graphics.Paint) icon).setColorFilter((android.graphics.ColorFilter) p.getObjectExtra("iconFilter"));
            }
        };
        try {
            Class<?> canvas = XposedHelpers.findClass("android.graphics.BaseRecordingCanvas", loader);
            for (String method : new String[]{"drawRoundRect", "drawPath", "drawBitmap", "drawText", "drawTextRun"}) {
                XposedBridge.hookAllMethods(canvas, method, draw);
            }
        } catch (Throwable t) {
            XposedBridge.log("[ Obsidian ] DialerKeypadMod slider: " + t);
        }
    }

    /**
     * La striscia dietro il tasto (alta 96dp, a capsula, si allarga mentre compare): su Android puro e' grigia e
     * senza bordo. Scelta 1: solo il bordo accento; scelta 2: fondo scuro come la pagina e bordo.
     */
    private boolean paintStrip(XC_MethodHook.MethodHookParam p, android.graphics.Paint paint, int strip, float dp) {
        if (paint == null || paint.getStyle() != android.graphics.Paint.Style.FILL) return false;
        int c = paint.getColor();
        if ((c >>> 24) < 0x80 || ((c >> 16) & 0xFF) > 0x70 || ((c >> 8) & 0xFF) > 0x70 || (c & 0xFF) > 0x70) return false;
        android.graphics.RectF r = bounds(p.args);
        if (r == null || Math.abs(r.height() - 96 * dp) > 3 * dp || r.width() < 90 * dp || r.width() > 380 * dp) return false;   // compare con un piccolo rimbalzo oltre la misura
        Object radius = p.args[p.args.length - 3];
        if (!(radius instanceof Float) || (Float) radius < 40 * dp || !readCardColours()) return false;
        if (strip == 2) {
            keep(p, paint);
            paint.setColor((c & 0xFF000000) | mPage);
        }
        p.setObjectExtra("strip", new float[]{r.left, r.top, r.right, r.bottom, (Float) radius, c >>> 24});
        sliderFound("strip");
        return true;
    }

    private void outlineStrip(XC_MethodHook.MethodHookParam p, float[] s, float dp) {
        android.graphics.Paint stroke = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        stroke.setStyle(android.graphics.Paint.Style.STROKE);
        stroke.setStrokeWidth(1.5f * dp);
        stroke.setColor((((int) s[5]) << 24) | mAccent);
        float in = 0.75f * dp;
        ((android.graphics.Canvas) p.thisObject).drawRoundRect(s[0] + in, s[1] + in, s[2] - in, s[3] - in,
                s[4] - in, s[4] - in, stroke);
    }

    private static void keep(XC_MethodHook.MethodHookParam p, android.graphics.Paint paint) {
        p.setObjectExtra("slider", paint);
        p.setObjectExtra("sliderColor", paint.getColor());
        p.setObjectExtra("sliderShader", paint.getShader());
    }

    /** La scritta passata a drawText/drawTextRun (char[] con indice e lunghezza, oppure testo con inizio e fine). */
    private static String drawnText(Object[] a) {
        if (a[0] instanceof char[]) {
            return a.length > 2 && a[1] instanceof Integer && a[2] instanceof Integer
                    ? new String((char[]) a[0], (Integer) a[1], (Integer) a[2]).trim() : null;
        }
        if (a[0] instanceof CharSequence) {
            CharSequence t = (CharSequence) a[0];
            return (a.length > 2 && a[1] instanceof Integer && a[2] instanceof Integer
                    ? t.subSequence((Integer) a[1], (Integer) a[2]) : t).toString().trim();
        }
        return null;
    }

    // --- DIAGNOSTICA TEMPORANEA (persist.obsidian.dial_dbg=1): elenca i disegni grandi della schermata di chiamata ---
    private final java.util.Set<String> mDbgSeen = java.util.concurrent.ConcurrentHashMap.newKeySet();

    private void dbgDraw(ClassLoader loader) {
        if (!"1".equals(prop("persist.obsidian.dial_dbg", "0"))) return;   // si aggancia solo se acceso prima di aprire il Telefono
        final float dp = Resources.getSystem().getDisplayMetrics().density;
        XC_MethodHook h = new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam p) {
                try {
                    if (!"1".equals(prop("persist.obsidian.dial_dbg", "0")) || mDbgSeen.size() > 600) return;
                    String m = p.method.getName();
                    StringBuilder sb = new StringBuilder(m);
                    android.graphics.RectF r = null;
                    if ("drawBitmap".equals(m)) {
                        for (Object a : p.args) if (a instanceof android.graphics.Bitmap) sb.append(" bmp=").append(((android.graphics.Bitmap) a).getWidth()).append("x").append(((android.graphics.Bitmap) a).getHeight());
                        for (Object a : p.args) if (a instanceof android.graphics.RectF) r = (android.graphics.RectF) a;
                    } else if ("drawCircle".equals(m)) {
                        float rad = (Float) p.args[2] / dp;
                        sb.append(" r=").append(Math.round(rad * 10) / 10f).append(" c=").append(Math.round((Float) p.args[0] / dp)).append(",").append(Math.round((Float) p.args[1] / dp));
                        if (rad < 12) return;
                    } else {
                        r = bounds(p.args);
                    }
                    if (m.startsWith("drawText")) sb.append(" '").append(drawnText(p.args)).append("'");
                    if (r != null) {
                        Object lp = p.args[p.args.length - 1];
                        if (lp instanceof android.graphics.Paint && (((android.graphics.Paint) lp).getColor() & 0x00FFFFFF) == 0
                                && Math.abs(r.height() - 72 * dp) < 2 * dp) return;
                        sb.append(" ").append(Math.round(r.width() / dp)).append("x").append(Math.round(r.height() / dp)).append("dp @").append(Math.round(r.left / dp)).append(",").append(Math.round(r.top / dp));
                        if (r.width() < 24 * dp && r.height() < 24 * dp && !"drawBitmap".equals(m)) return;
                    }
                    for (Object a : p.args) if (a instanceof android.graphics.Paint) {
                        android.graphics.Paint pt = (android.graphics.Paint) a;
                        sb.append(" col=").append(Integer.toHexString(pt.getColor())).append(" st=").append(pt.getStyle());
                        if (pt.getColorFilter() instanceof android.graphics.BlendModeColorFilter) sb.append(" cf=").append(Integer.toHexString(((android.graphics.BlendModeColorFilter) pt.getColorFilter()).getColor()));
                        if (pt.getShader() != null) sb.append(" shader");
                    }
                    if (mDbgSeen.add(sb + "|" + (android.os.SystemClock.uptimeMillis() / 8000))) XposedBridge.log("[ Obsidian ] DialerDbg " + sb);
                } catch (Throwable ignored) {}
            }
        };
        try {
            Class<?> canvas = XposedHelpers.findClass("android.graphics.BaseRecordingCanvas", loader);
            java.util.Set<String> names = new java.util.TreeSet<>();
            for (java.lang.reflect.Method m : canvas.getDeclaredMethods()) {
                String nm = m.getName();
                if (nm.startsWith("draw") || nm.startsWith("clip")) names.add(nm);
            }
            for (java.lang.reflect.Method m : canvas.getSuperclass().getDeclaredMethods()) {
                String nm = m.getName();
                if ((nm.startsWith("draw") || nm.startsWith("clip")) && !nm.equals("drawText") && !nm.equals("drawTextRun")) names.add(nm);
            }
            XposedBridge.log("[ Obsidian ] DialerDbg methods " + names);
            for (String method : names) {
                try { XposedBridge.hookAllMethods(canvas, method, h); } catch (Throwable ignored) {}
            }
        } catch (Throwable t) {
            XposedBridge.log("[ Obsidian ] DialerKeypadMod dbg: " + t);
        }
    }

    private static final java.util.WeakHashMap<View, Boolean> sHandled = new java.util.WeakHashMap<>();

    private void onAttached(View v) {
        try {
            if (sHandled.containsKey(v)) return;
            if ("voice_center_fragment_container".equals(idName(v))) { sHandled.put(v, true); photoSize(v); return; }
            if ("1".equals(prop("persist.obsidian.dial_dbg", "0"))) {
                String cn = v.getClass().getName(), id0 = idName(v);
                if (cn.contains("Compose") || id0.startsWith("incall") || id0.contains("contact"))
                    {
                    Object pa = v.getParent();
                    Object ga = pa instanceof View ? ((View) pa).getParent() : null;
                    XposedBridge.log("[ Obsidian ] DialerDbg attach " + cn + " id=" + id0 + " " + v.getWidth() + "x" + v.getHeight()
                            + " parent=" + (pa == null ? "-" : pa.getClass().getSimpleName() + "#" + (pa instanceof View ? ((View) pa).getId() : 0))
                            + " grand=" + (ga == null ? "-" : ga.getClass().getSimpleName() + ":" + (ga instanceof View ? idName((View) ga) : "")));
                }
            }
            if ("androidx.compose.ui.platform.ComposeView".equals(v.getClass().getName())) {
                boolean dataBox = false;
                Object up = v.getParent();
                for (int i = 0; i < 4 && up instanceof View; i++) {
                    if ("incall_data_container".equals(idName((View) up))) dataBox = true;
                    up = ((View) up).getParent();
                }
                if (dataBox) { sHandled.put(v, true); incomingPhoto(v); return; }
            }
            if (v.getClass().getName().endsWith(".DialpadKey")) style(v);
            else if (isFavourites(v)) { if ("1".equals(prop(PROP_FAV_BIG, "0"))) enlarge(v); }   // opzione a se': non dipende dai tasti
            else if (customised()) stylePanel(v);
        } catch (Throwable t) {
            XposedBridge.log("[ Obsidian ] DialerKeypadMod: " + t);
        }
    }

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) throws Throwable {
        XC_MethodHook attach = new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                onAttached((View) param.thisObject);
            }
        };
        XposedHelpers.findAndHookMethod(View.class, "onAttachedToWindow", attach);
        try {   // ART puo' inlinare View.onAttachedToWindow: il riquadro Compose si aggancia anche da qui
            Class<?> cv = XposedHelpers.findClass("androidx.compose.ui.platform.ComposeView", lpparam.classLoader);
            Class<?> base = cv.getSuperclass();   // AbstractComposeView (il nome puo' essere cambiato dal compilatore)
            XposedHelpers.findAndHookMethod(base, "onAttachedToWindow", attach);
            XposedBridge.log("[ Obsidian ] DialerKeypadMod: compose attach hook on " + base.getName());
        } catch (Throwable t) {
            XposedBridge.log("[ Obsidian ] DialerKeypadMod compose attach: " + t);
        }
        XC_MethodHook act = new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                final android.app.Activity a = (android.app.Activity) param.thisObject;
                if (!a.getClass().getName().endsWith("InCallActivity")) return;
                final View decor = a.getWindow().getDecorView();
                for (int ms : new int[]{0, 250, 700, 1500}) decor.postDelayed(new Runnable() {
                    @Override public void run() { incomingBox(a); }
                }, ms);
            }
        };
        XposedHelpers.findAndHookMethod(android.app.Activity.class, "onResume", act);
        XposedHelpers.findAndHookMethod(android.app.Activity.class, "onWindowFocusChanged", boolean.class, act);
        fullScreenCall();
        favBorder(lpparam.classLoader);
        favBigNewHome(lpparam.classLoader);
        cards(lpparam.classLoader);
        inCallButtons(lpparam.classLoader);
        pinkCalls(lpparam.classLoader);
        callButtons(lpparam.classLoader);
        answerSlider(lpparam.classLoader);
        dbgDraw(lpparam.classLoader);
        badges(lpparam.classLoader);
        XposedBridge.log("[ Obsidian ] DialerKeypadMod: hooks installed in " + PKG);
    }
}
