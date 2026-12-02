package it.tugaia56.obsidian.xposed.hooks.printershare;

import android.content.Context;
import android.view.View;
import android.widget.TextView;

import it.tugaia56.obsidian.xposed.bridge.XC_MethodHook;
import it.tugaia56.obsidian.xposed.bridge.XposedBridge;
import it.tugaia56.obsidian.xposed.bridge.XposedHelpers;
import it.tugaia56.obsidian.xposed.bridge.XC_LoadPackage;
import it.tugaia56.obsidian.xposed.XposedMods;

/**
 * PrinterShare: le scritte nel vecchio azzurro di Android 4 (es. "Aggiungi a mano") in accento. Il colore e' scritto
 * dentro le pagine dell'app, quindi Oxydian Theme non puo' cambiarlo; tutto il resto di PrinterShare lo fa il Theme.
 */
public class PrinterShareMod extends XposedMods {

    public static final String PKG = "com.dynamixsoftware.printershare";
    private static final int HOLO_BLUE = 0xFF33B5E5;

    public PrinterShareMod(Context context) { super(context); }

    @Override public void updatePrefs(String... Key) {}

    @Override public boolean listensTo(String packageName) { return PKG.equals(packageName); }

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) throws Throwable {
        XposedHelpers.findAndHookMethod(View.class, "onAttachedToWindow", new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                try {
                    if (!(param.thisObject instanceof TextView)) return;
                    TextView text = (TextView) param.thisObject;
                    if (text.getCurrentTextColor() != HOLO_BLUE) return;
                    Context ctx = text.getContext();
                    int id = ctx.getResources().getIdentifier("accent_material_dark", "color", "android");
                    text.setTextColor(id != 0 ? ctx.getColor(id) : it.tugaia56.obsidian.xposed.utils.AccentUtil.themeAccent(0xFF908DFF));
                } catch (Throwable t) {
                    XposedBridge.log("[ Obsidian ] PrinterShareMod: " + t);
                }
            }
        });
        XposedBridge.log("[ Obsidian ] PrinterShareMod: hooks installed in " + PKG);
    }
}
