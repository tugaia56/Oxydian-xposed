package it.tugaia56.obsidian.xposed.bridge;

import android.content.res.AssetManager;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.util.DisplayMetrics;

import java.lang.reflect.Method;

/**
 * Le risorse del modulo (disegni, testi) lette dal file APK, per i processi delle altre app. Prende il posto di
 * XModuleResources.createInstance, che le API 102 non hanno.
 */
public final class ModuleResources {

    private ModuleResources() {}

    /** Risorse dell'APK in apkPath; null se non si riesce. */
    public static Resources create(String apkPath) {
        if (apkPath == null) return null;
        try {
            AssetManager assets = AssetManager.class.getDeclaredConstructor().newInstance();
            Method addAssetPath = AssetManager.class.getDeclaredMethod("addAssetPath", String.class);
            addAssetPath.setAccessible(true);
            Object cookie = addAssetPath.invoke(assets, apkPath);
            if (cookie instanceof Integer && (Integer) cookie == 0) return null;
            Resources system = Resources.getSystem();
            DisplayMetrics metrics = new DisplayMetrics();
            metrics.setTo(system.getDisplayMetrics());
            Configuration config = new Configuration(system.getConfiguration());
            return new Resources(assets, metrics, config);
        } catch (Throwable t) {
            XposedBridge.log("[ Obsidian ] ModuleResources.create failed: " + t);
            return null;
        }
    }
}
