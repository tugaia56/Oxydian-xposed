package it.tugaia56.test102;

import android.app.Activity;
import android.os.Bundle;
import android.util.Log;

import io.github.libxposed.api.XposedModule;

import it.tugaia56.obsidian.xposed.bridge.XC_MethodHook;
import it.tugaia56.obsidian.xposed.bridge.XposedBridge;
import it.tugaia56.obsidian.xposed.bridge.XposedHelpers;

/** Prova delle API 102 e del ponte: solo righe nel registro, nessuna modifica all'app. */
public class Entry extends XposedModule {

    private static final String TAG = "Test102";

    @Override
    public void onModuleLoaded(ModuleLoadedParam param) {
        XposedBridge.attach(this);
        log(Log.INFO, TAG, "caricato in " + param.getProcessName() + " | " + getFrameworkName() + " " + getFrameworkVersion()
                + " (" + getFrameworkVersionCode() + ") | api=" + getApiVersion());
    }

    @Override
    public void onPackageReady(PackageReadyParam param) {
        if (!"com.android.settings".equals(param.getPackageName()) || !param.isFirstPackage()) return;
        SelfTest.run();
        // un metodo vero di Android, agganciato col ponte
        XposedHelpers.findAndHookMethod(Activity.class, "onCreate", Bundle.class, new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam p) {
                XposedBridge.log("PONTE su Android: " + p.thisObject.getClass().getName());
            }
        });
    }
}
