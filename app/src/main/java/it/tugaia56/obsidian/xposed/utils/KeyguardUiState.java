package it.tugaia56.obsidian.xposed.utils;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.PowerManager;

import java.util.function.IntConsumer;

import it.tugaia56.obsidian.xposed.bridge.XC_MethodHook;
import it.tugaia56.obsidian.xposed.bridge.XposedBridge;
import it.tugaia56.obsidian.xposed.bridge.XposedHelpers;

/**
 * Stato UI della Schermata di Blocco / AOD (SHADE=1, LS=2, AOD=3), condiviso dai mod che
 * iniettano contenuti nel contenitore dell'orologio OEM (orologio, meteo, widget).
 *
 * Fino a OOS 16.0 la notifica arrivava da OplusKeyguardStyleClock.onUiStateChanged(int); con
 * OOS 16.1 quella classe è un semplice FrameLayout senza il metodo e la notifica passa da
 * ThemePlugin.onUiStateChanged(int, boolean). hookAllMethods() su un metodo inesistente non dà
 * errore: i mod restavano sempre in "Schermata di Blocco" e i loro contenuti comparivano
 * (rimpiccioliti) anche nell'AOD "Workshop". Si agganciano quindi entrambi i punti, e in più si
 * considera AOD qualunque momento in cui lo schermo non è interattivo.
 */
public final class KeyguardUiState {
    public static final int AOD = 3;
    /** Schermo spento con AOD disegnato dal suo layout (AodClockLayout): i contenuti iniettati
     *  nel contenitore della lockscreen non vanno mostrati, sarebbero doppioni. */
    public static final int SUPPRESSED = -1;

    private static final java.util.concurrent.CopyOnWriteArrayList<Runnable> sRefreshers =
            new java.util.concurrent.CopyOnWriteArrayList<>();

    private KeyguardUiState() {}

    private static volatile java.lang.ref.WeakReference<android.view.View> sAodLayout;

    /** Memorizza l'AodClockLayout reale di OOS (chiamato dai suoi hook): serve a sapere se in
     *  questo momento l'AOD è disegnato dal suo layout. */
    public static void registerAodLayout(Object layout) {
        if (layout instanceof android.view.View v) {
            java.lang.ref.WeakReference<android.view.View> cur = sAodLayout;
            if (cur == null || cur.get() != v) sAodLayout = new java.lang.ref.WeakReference<>(v);
        }
    }

    public static android.view.View getAodLayout() {
        java.lang.ref.WeakReference<android.view.View> r = sAodLayout;
        return r == null ? null : r.get();
    }

    private static boolean aodLayoutVisible() {
        java.lang.ref.WeakReference<android.view.View> r = sAodLayout;
        android.view.View v = r == null ? null : r.get();
        return v != null && v.getVisibility() == android.view.View.VISIBLE && v.isAttachedToWindow();
    }

    /** Stato da usare al posto di quello notificato da OOS: tiene conto di schermo spento/AOD. */
    public static int effective(Context ctx, int uiState) {
        if (!isDozing(ctx)) return uiState;
        return aodLayoutVisible() ? SUPPRESSED : AOD;
    }

    public static void hook(ClassLoader cl, IntConsumer onState) {
        String[] classes = {
                "com.oplus.keyguard.OplusKeyguardStyleClock",   // OOS <= 16.0
                "com.oplus.keyguard.plugin.ThemePlugin"         // OOS 16.1
        };
        for (String name : classes) {
            try {
                Class<?> c = XposedHelpers.findClassIfExists(name, cl);
                if (c == null) continue;
                int n = XposedBridge.hookAllMethods(c, "onUiStateChanged", new XC_MethodHook() {
                    @Override protected void afterHookedMethod(MethodHookParam p) {
                        if (p.args.length > 0 && p.args[0] instanceof Integer) {
                            onState.accept((Integer) p.args[0]);
                        }
                    }
                }).size();
                XposedBridge.log("[ Obsidian ] KeyguardUiState: " + name + ".onUiStateChanged hooks=" + n);
            } catch (Throwable t) {
                XposedBridge.log("[ Obsidian ] KeyguardUiState: hook " + name + " failed: " + t);
            }
        }
        // ColorOS 17: lo stato arriva come enum SmoothTransitionUiState (UNKNOW_STATE, UNLOCK, KEYGUARD,
        // WORKSHOP_AOD, NORMAL_AOD, PANORAMIC_AOD, AOD_OFF, OCCLUDED): si traduce per nome in 1/2/3
        try {
            Class<?> c = XposedHelpers.findClassIfExists(
                    "com.oplus.systemui.keyguard.clockstyle.KeyguardStyleClockControllerImpl$keyguardStyleServiceCallback$1", cl);
            if (c != null) {
                int n = XposedBridge.hookAllMethods(c, "onUiStateChanged", new XC_MethodHook() {
                    @Override protected void afterHookedMethod(MethodHookParam p) {
                        if (p.args.length == 0 || !(p.args[0] instanceof Enum<?> e)) return;
                        String s = e.name();
                        if ("KEYGUARD".equals(s)) onState.accept(2);
                        else if ("UNLOCK".equals(s)) onState.accept(1);
                        else if (s.endsWith("_AOD")) onState.accept(AOD);
                    }
                }).size();
                XposedBridge.log("[ Obsidian ] KeyguardUiState: COS17 keyguardStyleServiceCallback.onUiStateChanged hooks=" + n);
            }
        } catch (Throwable t) {
            XposedBridge.log("[ Obsidian ] KeyguardUiState: COS17 hook failed: " + t);
        }
    }

    /**
     * ColorOS 17: non c'e' piu' OplusKeyguardStyleBaseClock.getView(); il contenitore dell'orologio e'
     * CustomOplusKeyguardStyleClock, il pluginContainer di KeyguardPlugin (stesso punto usato da
     * Oxygen Customizer). Lo si consegna a {@code onContainer} quando il plugin viene preparato e quando
     * il contenitore cambia (setAlpha arriva anche a ogni animazione: si avvisa solo se e' un altro).
     * Restituisce false se la classe non esiste (OxygenOS 16 e precedenti).
     */
    public static boolean hookCos17ClockContainer(ClassLoader cl, java.util.function.Consumer<android.view.ViewGroup> onContainer) {
        Class<?> custom = XposedHelpers.findClassIfExists("com.oplus.systemui.keyguard.view.CustomOplusKeyguardStyleClock", cl);
        if (custom == null) return false;
        final java.lang.ref.WeakReference<?>[] last = {null};
        java.util.function.Consumer<Object> deliver = o -> {
            if (!(o instanceof android.view.ViewGroup g) || !custom.isInstance(g)) return;
            if (last[0] != null && last[0].get() == g) return;
            last[0] = new java.lang.ref.WeakReference<>(g);
            onContainer.accept(g);
        };
        try {
            Class<?> plugin = XposedHelpers.findClassIfExists("com.oplus.keyguard.plugin.KeyguardPlugin", cl);
            if (plugin != null) {
                XposedBridge.hookAllMethods(plugin, "setUp", new XC_MethodHook() {
                    @Override protected void afterHookedMethod(MethodHookParam p) {
                        try { deliver.accept(XposedHelpers.getObjectField(p.thisObject, "pluginContainer")); } catch (Throwable ignored) {}
                    }
                });
            }
            XposedBridge.hookAllMethods(custom, "setAlpha", new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam p) {
                    if (p.thisObject instanceof android.view.ViewGroup g && g.getChildCount() > 0) deliver.accept(g);
                }
            });
            XposedBridge.log("[ Obsidian ] KeyguardUiState: COS17 clock container hooked");
        } catch (Throwable t) {
            XposedBridge.log("[ Obsidian ] KeyguardUiState: COS17 clock container hook failed: " + t);
        }
        return true;
    }

    /** Schermo non interattivo = spento o AOD: lì i contenuti della lockscreen non vanno mostrati. */
    public static boolean isDozing(Context ctx) {
        try {
            PowerManager pm = (PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
            return pm != null && !pm.isInteractive();
        } catch (Throwable t) {
            return false;
        }
    }

    /** Richiama {@code refresh} quando lo schermo si accende o si spegne (entra/esce l'AOD). */
    public static void watchScreen(Context ctx, Runnable refresh) {
        sRefreshers.add(refresh);
        try {
            IntentFilter f = new IntentFilter();
            f.addAction(Intent.ACTION_SCREEN_ON);
            f.addAction(Intent.ACTION_SCREEN_OFF);
            ctx.registerReceiver(new BroadcastReceiver() {
                @Override public void onReceive(Context c, Intent i) {
                    try { refresh.run(); } catch (Throwable ignored) {}
                    if (Intent.ACTION_SCREEN_OFF.equals(i.getAction())) {
                        // il layout dell'AOD compare con ritardo: si ricontrolla nei primi secondi
                        android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
                        for (long d : new long[]{600, 1300, 2200, 3500}) h.postDelayed(refresh, d);
                    }
                }
            }, f, Context.RECEIVER_EXPORTED);
        } catch (Throwable t) {
            XposedBridge.log("[ Obsidian ] KeyguardUiState: watchScreen failed: " + t);
        }
    }
}
