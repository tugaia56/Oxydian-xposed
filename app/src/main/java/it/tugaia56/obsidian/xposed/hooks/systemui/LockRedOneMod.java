package it.tugaia56.obsidian.xposed.hooks.systemui;

import static it.tugaia56.obsidian.utils.Constants.Packages.SYSTEM_UI;
import static it.tugaia56.obsidian.xposed.XPrefs.Xprefs;
import static it.tugaia56.obsidian.xposed.bridge.XposedBridge.hookAllMethods;

import android.content.Context;
import android.graphics.Color;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableStringBuilder;
import android.view.View;
import android.widget.TextView;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

import it.tugaia56.obsidian.xposed.XposedMods;
import it.tugaia56.obsidian.xposed.bridge.XC_LoadPackage;
import it.tugaia56.obsidian.xposed.bridge.XC_MethodHook;
import it.tugaia56.obsidian.xposed.bridge.XposedBridge;

/**
 * "Uno rosso" dell'orologio di sistema sulla schermata di blocco di ColorOS 17, con una scelta separata da
 * quella delle Impostazioni rapide. Gli orologi di blocco sono plugin (Keyguard*Clocks) caricati in SystemUI
 * con un loro caricatore di classi: si aspetta che venga creato e li' si agganciano le funzioni che colorano
 * l'1 (il rosso e' scritto fisso nel loro codice). Va installato tra i primi, prima che il plugin sia caricato.
 */
public class LockRedOneMod extends XposedMods {

    public static final String KEY_MODE  = "OBS_LS_STOCK_RED_MODE";
    public static final String KEY_COLOR = "OBS_LS_STOCK_RED_COLOR";

    private int mMode;                  // 0 sistema, 1 spento, 2 accento, 3 colore scelto
    private int mColor = Color.RED;
    private final Set<Class<?>> mHooked = Collections.newSetFromMap(new WeakHashMap<>());
    private final Set<ClassLoader> mSeen = Collections.newSetFromMap(new WeakHashMap<>());

    public LockRedOneMod(Context context) { super(context); }

    @Override
    public void updatePrefs(String... key) {
        if (Xprefs == null) return;
        try { mMode = Integer.parseInt(Xprefs.getString(KEY_MODE, "0")); }
        catch (NumberFormatException e) { mMode = 0; }
        mColor = Xprefs.getInt(KEY_COLOR, Color.RED);
    }

    /** L'anteprima dell'editor di ColorOS la disegna l'app Sfondi, con lo stesso plugin. */
    public static final String WALLPAPERS = "com.oplus.wallpapers";

    @Override
    public boolean listensTo(String packageName) { return SYSTEM_UI.equals(packageName) || WALLPAPERS.equals(packageName); }

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lp) throws Throwable {
        if (!listensTo(lp.packageName) || Build.VERSION.SDK_INT < 37) return;
        XposedBridge.hookAllConstructors(dalvik.system.BaseDexClassLoader.class, new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam p) {
                if (p.args.length > 0 && p.args[0] instanceof String path && path.contains("Keyguard") && path.contains("Clock")) {
                    hookClockPlugin((ClassLoader) p.thisObject);
                }
            }
        });
        // il plugin puo' essere gia' caricato quando il modulo parte: lo si riconosce dalle sue scritte
        hookAllMethods(TextView.class, "onAttachedToWindow", new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam p) {
                Class<?> view = p.thisObject.getClass();
                if (!view.getName().startsWith("com.oplus.keyguard.clock.")) return;
                if (mSeen.add(view.getClassLoader())) hookClockPlugin(view.getClassLoader());
                if (mMode != 0) refresh((View) p.thisObject);
            }
        });
    }

    /** Ridisegna la cifra gia' scritta prima dell'aggancio. */
    private void refresh(View view) {
        view.post(() -> {
            try { it.tugaia56.obsidian.xposed.bridge.XposedHelpers.callMethod(view, "refreshHourRedOneMixVisuals"); }
            catch (Throwable ignored) {}
        });
    }

    private void hookClockPlugin(ClassLoader loader) {
        Class<?> utils;
        try { utils = Class.forName("com.oplus.keyguard.clock.common.util.OnePlusUtils", false, loader); }
        catch (Throwable notThisPlugin) { return; }
        synchronized (mHooked) { if (!mHooked.add(utils)) return; }
        // setOnePlusHourString(cifra, hdr, colore): tutto il rosso passa da qui
        hookAllMethods(utils, "setOnePlusHourString", new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam p) {
                if (p.args.length < 3 || !(p.args[2] instanceof Integer)) return;
                if (mMode == 1) p.setResult(new SpannableStringBuilder(String.valueOf(p.args[0])));   // cifra senza colore
                else if (mMode == 2) p.args[2] = accent();
                else if (mMode == 3) p.args[2] = mColor;
            }
        });
        deoptimize(utils);
        XposedBridge.log("[ Obsidian ] LockRedOneMod: lock red one: hooked");
        // le chiamate sono compilate una dentro l'altra: vanno sbloccati anche i metodi della vista, che si
        // puo' caricare solo quando il plugin e' pronto (dopo il costruttore del caricatore)
        new Handler(Looper.getMainLooper()).post(() -> {
            try {
                deoptimize(Class.forName("com.oplus.keyguard.clock.base.widget.CustomizedTextView", false, loader));
                XposedBridge.log("[ Obsidian ] LockRedOneMod: lock red one: view ready");
            } catch (Throwable t) {
                XposedBridge.log("[ Obsidian ] LockRedOneMod: lock red one: view " + t);
            }
            hookDigitalClock(loader);
        });
    }

    /** Orologio "digital": l'1 non e' una scritta colorata ma un colore dato dal suo coordinatore. */
    private void hookDigitalClock(ClassLoader loader) {
        try {
            Class<?> colors = Class.forName("com.oplus.keyguard.clock.digital.ui.controller.DigitalClockColorCoordinator", false, loader);
            hookAllMethods(colors, "resolveRedOneMaskColor", new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam p) {
                    if (p.getResult() == null) return;                       // non e' un 1 da colorare
                    if (mMode == 1) p.setResult(null);
                    else if (mMode == 2) p.setResult(accent());
                    else if (mMode == 3) p.setResult(mColor);
                }
            });
            deoptimize(colors);
            XposedBridge.log("[ Obsidian ] LockRedOneMod: lock red one: digital ready");
        } catch (Throwable t) {
            XposedBridge.log("[ Obsidian ] LockRedOneMod: lock red one: digital " + t);
        }
    }

    private static void deoptimize(Class<?> c) {
        for (java.lang.reflect.Method m : c.getDeclaredMethods()) {
            try { XposedBridge.deoptimizeMethod(m); } catch (Throwable ignored) {}
        }
    }

    private int accent() {
        try { return mContext.getColor(android.R.color.system_accent1_600); }
        catch (Throwable t) { return Color.RED; }
    }
}
