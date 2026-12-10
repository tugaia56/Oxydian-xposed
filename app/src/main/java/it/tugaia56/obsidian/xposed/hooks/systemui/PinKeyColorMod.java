package it.tugaia56.obsidian.xposed.hooks.systemui;

import android.content.Context;
import android.graphics.Color;
import android.view.View;

import it.tugaia56.obsidian.utils.Constants;
import it.tugaia56.obsidian.xposed.XposedMods;
import it.tugaia56.obsidian.xposed.bridge.XC_LoadPackage;
import it.tugaia56.obsidian.xposed.bridge.XC_MethodHook;
import it.tugaia56.obsidian.xposed.bridge.XposedBridge;
import it.tugaia56.obsidian.xposed.bridge.XposedHelpers;

/**
 * ColorOS 17: sfondo e bordo dei tasti del PIN (nuovo tastierino COUIPasswordDial).
 *
 * I tasti non leggono piu' i colori coui_numeric_keyboard_*: li disegna un livello di vetro (PasswordDialKeyBlurHolder)
 * con due strati di fusione e un riflesso sul bordo. Oxydian Theme ("Sfondo dei tasti" e "Bordo dei tasti" su ColorOS 17)
 * scrive coui_numeric_keyboard_inner_gradient_color_1 e coui_numeric_keyboard_border_color, e lo spessore del bordo nella
 * proprieta' persist.oxytheme.pin_key_stroke (dp). Qui il riempimento diventa un terzo strato del vetro e il bordo un
 * anello in primo piano sul tasto (il riflesso di ColorOS e' troppo leggero per fare da bordo). Ognuno vale solo se e'
 * diverso dal valore di serie. Nessuna opzione nel modulo.
 */
public class PinKeyColorMod extends XposedMods {

    // valori di serie di ColorOS 17: se la risorsa ha ancora questo valore, nel Theme non c'e' una scelta
    private static final int STOCK_BORDER = 0x0DFFFFFF, STOCK_FILL = 0x8FFFFFFF;
    private static final String PROP_STROKE = "persist.oxytheme.pin_key_stroke";

    private Class<?> mBlendParam;
    private boolean mLogged, mRingLogged;
    private float mStrokeDp;
    private long mReadAt;

    public PinKeyColorMod(Context context) { super(context); }

    @Override public void updatePrefs(String... key) {}

    @Override
    public boolean listensTo(String packageName) {
        return Constants.Packages.SYSTEM_UI.equals(packageName);
    }

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lp) {
        Class<?> keyView = XposedHelpers.findClassIfExists(
                "com.coui.appcompat.passworddial.key.PasswordDialKeyView", lp.classLoader);
        if (keyView == null) return;   // non ColorOS 17

        // I due strati di ColorOS (modo 2 = overlay, modo 5 = luminosita') cambiano solo luce e contrasto, non la
        // tinta: si aggiunge uno strato in modo 1 (mescola normale) con il riempimento scelto nel Theme, pieno.
        Class<?> blurHolder = XposedHelpers.findClassIfExists(
                "com.coui.appcompat.passworddial.material.PasswordDialKeyBlurHolder", lp.classLoader);
        mBlendParam = XposedHelpers.findClassIfExists("com.oplus.posteffect.agsl.ShaderBlendParam", lp.classLoader);
        if (blurHolder != null && mBlendParam != null) {
            XposedBridge.hookAllMethods(blurHolder, "createMultiBlendParams", new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam p) {
                    if (!(p.getResult() instanceof java.util.List)) return;
                    int fill = themeColor("coui_numeric_keyboard_inner_gradient_color_1");
                    if (fill == STOCK_FILL || Color.alpha(fill) == 0) return;   // nessuno sfondo scelto nel Theme
                    try {
                        @SuppressWarnings("unchecked")
                        java.util.List<Object> list = (java.util.List<Object>) p.getResult();
                        list.add(XposedHelpers.newInstance(mBlendParam, 1, fill));
                        if (!mLogged) { mLogged = true; XposedBridge.log("[ Obsidian ] PinKeyColor: layers=" + list.size()); }
                    } catch (Throwable t) {
                        XposedBridge.log("[ Obsidian ] PinKeyColor blend: " + t);
                    }
                }
            });
        }

        // Bordo: anello in primo piano sul tasto (il tasto e' tondo: il vetro usa un raggio pari a meta' larghezza).
        // onDraw non e' dichiarato da PasswordDialKeyView (e' quello di TextView): si usa il primo piano della vista,
        // impostato quando il tasto si attacca alla finestra o cambia misura.
        XC_MethodHook ring = new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam p) {
                try { applyRing((View) p.thisObject); }
                catch (Throwable t) { XposedBridge.log("[ Obsidian ] PinKeyColor ring: " + t); }
            }
        };
        XposedBridge.hookAllMethods(keyView, "onAttachedToWindow", ring);
        XposedBridge.hookAllMethods(keyView, "onSizeChanged", ring);
        XposedBridge.log("[ Obsidian ] PinKeyColor: hooks installed");
    }

    // anelli messi da noi (un tag con un id di sistema non e' permesso)
    private final java.util.Map<View, android.graphics.drawable.Drawable> mRings = new java.util.WeakHashMap<>();

    private void applyRing(View v) {
        int c = themeColor("coui_numeric_keyboard_border_color");
        mReadAt = 0;   // rileggi lo spessore: si arriva qui solo quando il tastierino si (ri)crea
        readStroke();
        android.graphics.drawable.Drawable fg = v.getForeground();
        boolean ours = fg != null && fg == mRings.get(v);
        if (c == STOCK_BORDER || Color.alpha(c) == 0 || mStrokeDp <= 0f) {
            if (ours) { v.setForeground(null); mRings.remove(v); }
            return;
        }
        android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
        d.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        d.setColor(Color.TRANSPARENT);
        it.tugaia56.obsidian.xposed.utils.GradientBorder.setStroke(d, Math.max(1, Math.round(mStrokeDp * v.getResources().getDisplayMetrics().density)), c);
        v.setForeground(d);
        mRings.put(v, d);
        if (!mRingLogged) { mRingLogged = true; XposedBridge.log("[ Obsidian ] PinKeyColor: ring " + Integer.toHexString(c) + " " + mStrokeDp + "dp"); }
    }

    /** Spessore scelto nel Theme (dp), riletto al massimo una volta al secondo; 0 = nessun bordo. */
    private void readStroke() {
        long now = android.os.SystemClock.uptimeMillis();
        if (now - mReadAt < 1000) return;
        mReadAt = now;
        String v = "";
        try {
            Class<?> sp = Class.forName("android.os.SystemProperties");
            v = (String) sp.getMethod("get", String.class, String.class).invoke(null, PROP_STROKE, "");
        } catch (Throwable ignored) {}
        try { mStrokeDp = v == null || v.isEmpty() ? 1.5f : Float.parseFloat(v); }
        catch (NumberFormatException e) { mStrokeDp = 1.5f; }
    }

    private final java.util.Map<String, Integer> mResIds = new java.util.HashMap<>();

    /** Colore della risorsa di SystemUI (con gli overlay del Theme), 0 se manca. */
    private int themeColor(String name) {
        try {
            Integer id = mResIds.get(name);
            if (id == null) {
                id = mContext.getResources().getIdentifier(name, "color", mContext.getPackageName());
                mResIds.put(name, id);
            }
            return id == 0 ? 0 : mContext.getColor(id);
        } catch (Throwable t) {
            return 0;
        }
    }
}
