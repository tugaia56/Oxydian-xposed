package it.tugaia56.obsidian.xposed.utils;

import android.content.res.Resources;
import android.content.res.TypedArray;
import android.util.TypedValue;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import it.tugaia56.obsidian.xposed.bridge.XC_MethodHook;
import it.tugaia56.obsidian.xposed.bridge.XposedBridge;

/**
 * Cambia il valore di alcune misure (raggi degli angoli) agganciando la loro lettura. Sostituisce
 * XResources.setReplacement(..., DimensionReplacement), che le API 102 non hanno; gli overlay creati da comando non
 * accettano le misure.
 * <p>
 * Si agganciano sia Resources (letture dal codice) sia TypedArray (misure scritte negli XML).
 */
public final class DimenReplacer {

    private static final class Entry {
        final String pkg, name;
        volatile float dp;
        Entry(String pkg, String name, float dp) {
            this.pkg = pkg;
            this.name = name;
            this.dp = dp;
        }
    }

    private static final Map<String, Entry> ENTRIES = new ConcurrentHashMap<>();
    private static final Set<String> NAMES = ConcurrentHashMap.newKeySet();
    private static final String[] METHODS = {"getDimension", "getDimensionPixelSize", "getDimensionPixelOffset"};
    private static volatile boolean installed;

    private DimenReplacer() {}

    /** La misura pkg:dimen/name vale dp (in tutto il processo in cui si chiama). */
    public static synchronized void replace(String pkg, String name, float dp) {
        String key = pkg + ":" + name;
        Entry entry = ENTRIES.get(key);
        if (entry != null) entry.dp = dp;
        else ENTRIES.put(key, new Entry(pkg, name, dp));
        NAMES.add(name);
        if (!installed) install();
    }

    private static void install() {
        installed = true;
        for (String method : METHODS) {
            XposedBridge.hookAllMethods(Resources.class, method, new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam param) {
                    Resources res = (Resources) param.thisObject;
                    apply(param, method, res, (Integer) param.args[0]);
                }
            });
            XposedBridge.hookAllMethods(TypedArray.class, method, new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam param) {
                    TypedArray array = (TypedArray) param.thisObject;
                    int id = array.getResourceId((Integer) param.args[0], 0);
                    if (id != 0) apply(param, method, array.getResources(), id);
                }
            });
        }
    }

    private static void apply(XC_MethodHook.MethodHookParam param, String method, Resources res, int id) {
        Entry entry = find(res, id);
        if (entry == null) return;
        float px = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, entry.dp, res.getDisplayMetrics());
        if ("getDimension".equals(method)) param.setResult(px);
        else if ("getDimensionPixelSize".equals(method)) param.setResult(px > 0 ? Math.max(1, Math.round(px)) : 0);
        else param.setResult((int) px);
    }

    /** Dal numero al nome (lettura diretta) invece che dal nome al numero (ricerca lenta, rifatta ad ogni misura se il nome non c'e'). */
    private static Entry find(Resources res, int id) {
        if (id == 0) return null;
        try {
            String name = res.getResourceEntryName(id);
            if (!NAMES.contains(name)) return null;
            Entry entry = ENTRIES.get(res.getResourcePackageName(id) + ":" + name);
            return entry != null && "dimen".equals(res.getResourceTypeName(id)) ? entry : null;
        } catch (Resources.NotFoundException e) {
            return null;
        }
    }
}
