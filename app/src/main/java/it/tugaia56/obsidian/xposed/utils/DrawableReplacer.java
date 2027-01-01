package it.tugaia56.obsidian.xposed.utils;

import android.content.res.Resources;
import android.graphics.drawable.Drawable;
import android.util.TypedValue;

import java.util.Map;
import java.util.Set;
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
    /** Solo i nomi (senza pacchetto) da sostituire: scarta subito tutti gli altri disegni. */
    private static final Set<String> NAMES = ConcurrentHashMap.newKeySet();
    private static volatile boolean installed;

    private DrawableReplacer() {}

    /** Il disegno pkg:drawable/name viene creato da loader (in tutto il processo in cui si chiama). */
    public static synchronized void replace(String pkg, String name, Loader loader) {
        ENTRIES.put(pkg + ":" + name, new Entry(pkg, name, loader));
        NAMES.add(name);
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
                        Entry entry = find(res, id);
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

    /**
     * Dal numero al nome e' una lettura diretta; dal nome al numero (getIdentifier) e' una ricerca lenta, che rifatta per ogni
     * Resources bloccava l'avvio di SystemUI (ANR).
     */
    private static Entry find(Resources res, int id) {
        try {
            String name = res.getResourceEntryName(id);
            if (!NAMES.contains(name)) return null;
            Entry entry = ENTRIES.get(res.getResourcePackageName(id) + ":" + name);
            return entry != null && "drawable".equals(res.getResourceTypeName(id)) ? entry : null;
        } catch (Resources.NotFoundException e) {
            return null;
        }
    }
}
