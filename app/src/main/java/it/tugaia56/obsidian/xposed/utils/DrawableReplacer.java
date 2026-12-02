package it.tugaia56.obsidian.xposed.utils;

import android.content.res.Resources;
import android.graphics.drawable.Drawable;
import android.util.TypedValue;

import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

import it.tugaia56.obsidian.xposed.bridge.XC_MethodHook;
import it.tugaia56.obsidian.xposed.bridge.XposedBridge;
import it.tugaia56.obsidian.xposed.bridge.XposedHelpers;

/**
 * Sostituisce un disegno di un'app con uno creato dal codice. Prende il posto di
 * XResources.setReplacement(..., DrawableLoader), che le API 102 non hanno: si aggancia il punto da cui passa il
 * caricamento di ogni disegno (ResourcesImpl.loadDrawable), codice e XML compresi.
 */
public final class DrawableReplacer {

    /** Crea il disegno ogni volta che serve (come il vecchio DrawableLoader); null = si usa quello vero. */
    public interface Loader {
        Drawable newDrawable(Resources res, int id);
    }

    private static final class Entry {
        final String pkg, name;
        final Loader loader;

        Entry(String pkg, String name, Loader loader) {
            this.pkg = pkg;
            this.name = name;
            this.loader = loader;
        }
    }

    private static final Map<String, Entry> ENTRIES = new ConcurrentHashMap<>();
    /** Per ogni Resources: numero della risorsa -> sostituzione. Si calcola una volta sola. */
    private static final Map<Resources, Map<Integer, Entry>> BY_ID = new WeakHashMap<>();
    private static volatile boolean installed;

    private DrawableReplacer() {}

    /** Il disegno pkg:drawable/name viene creato da loader (in tutto il processo in cui si chiama). */
    public static synchronized void replace(String pkg, String name, Loader loader) {
        ENTRIES.put(pkg + ":" + name, new Entry(pkg, name, loader));
        synchronized (BY_ID) { BY_ID.clear(); }   // le risorse gia' viste vanno riviste con la voce nuova
        if (!installed) install();
    }

    private static void install() {
        installed = true;
        try {
            Class<?> impl = XposedHelpers.findClass("android.content.res.ResourcesImpl", null);
            XposedBridge.hookAllMethods(impl, "loadDrawable", new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam param) {
                    try {
                        Object[] a = param.args;
                        if (a.length < 3 || !(a[0] instanceof Resources) || !(a[2] instanceof Integer)) return;
                        Resources res = (Resources) a[0];
                        int id = (Integer) a[2];
                        if (id == 0) return;
                        Entry entry = lookup(res).get(id);
                        if (entry == null) return;
                        Drawable d = entry.loader.newDrawable(res, id);
                        if (d != null) param.setResult(d);
                    } catch (Throwable t) {
                        XposedBridge.log("[ Obsidian ] DrawableReplacer: " + t);
                    }
                }
            });
            XposedBridge.log("[ Obsidian ] DrawableReplacer: hook installed");
        } catch (Throwable t) {
            XposedBridge.log("[ Obsidian ] DrawableReplacer: install failed: " + t);
        }
    }

    private static Map<Integer, Entry> lookup(Resources res) {
        synchronized (BY_ID) {
            Map<Integer, Entry> map = BY_ID.get(res);
            if (map == null) {
                map = new HashMap<>();
                for (Entry entry : ENTRIES.values()) {
                    int id = res.getIdentifier(entry.name, "drawable", entry.pkg);
                    // lo stesso numero puo' esistere in un altro pacchetto: si controlla che sia proprio quello
                    if (id != 0 && entry.pkg.equals(res.getResourcePackageName(id))) map.put(id, entry);
                }
                BY_ID.put(res, map);
            }
            return map;
        }
    }
}
