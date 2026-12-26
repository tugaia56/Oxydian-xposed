package it.tugaia56.obsidian.xposed;

import android.content.pm.ApplicationInfo;

import io.github.libxposed.api.XposedModule;
import it.tugaia56.obsidian.xposed.bridge.XC_InitPackageResources;
import it.tugaia56.obsidian.xposed.bridge.XC_LoadPackage;
import it.tugaia56.obsidian.xposed.bridge.XposedBridge;

/**
 * Ingresso del modulo con le API Xposed 102 (elencato in META-INF/xposed/java_init.list). Il framework carica il modulo
 * in ogni processo dell'ambito: qui si riportano le tre fasi di prima (avvio del processo, risorse, caricamento
 * dell'app) alle classi che gia' le gestivano.
 */
public class MainHook extends XposedModule {

    private final XPLauncher      launcher        = new XPLauncher();
    private final ResourceManager resourceManager = new ResourceManager();

    private String  processName;
    private boolean enabled;
    private String  tabsOnly;   // YouTube / YT Music: li' solo i tab in basso, niente stili del modulo (finestre, misure, disegni)

    @Override
    public void onModuleLoaded(ModuleLoadedParam param) {
        XposedBridge.attach(this);
        processName = param.getProcessName();
        try {
            ApplicationInfo own = getModuleApplicationInfo();
            ResourceManager.modulePath = own != null ? own.sourceDir : null;
        } catch (Throwable t) {
            XposedBridge.log("[ Obsidian ] getModuleApplicationInfo failed: " + t);
        }
        SafeGuard.init(processName);                                   // protezione ciclo SystemUI (vedi SafeGuard)
        String base = processName.split(":")[0];
        if (it.tugaia56.obsidian.xposed.hooks.youtube.YouTubeTabMod.handles(base)) tabsOnly = base;
        enabled = XPLauncher.isOplusRom() && SafeGuard.level() < 3 && tabsOnly == null;    // altre ROM: niente hook globali
        if (!enabled) return;
        try {
            resourceManager.init(ResourceManager.modulePath);           // hook comuni a tutti i processi
        } catch (Throwable t) {
            XposedBridge.log("[ Obsidian ] ResourceManager.init failed: " + t);
        }
        // le sostituzioni di misure e disegni del framework valgono in ogni processo
        applyResources("android");
    }

    @Override
    public void onSystemServerStarting(SystemServerStartingParam param) {
        XC_LoadPackage.LoadPackageParam lp = new XC_LoadPackage.LoadPackageParam();
        lp.packageName = "android";
        lp.processName = "android";
        lp.classLoader = param.getClassLoader();
        lp.isFirstApplication = true;
        load(lp);
    }

    @Override
    public void onPackageReady(PackageReadyParam param) {
        XC_LoadPackage.LoadPackageParam lp = new XC_LoadPackage.LoadPackageParam();
        lp.packageName = param.getPackageName();
        if (tabsOnly != null && !tabsOnly.equals(lp.packageName)) return;   // webview, gms... caricati dentro YouTube
        lp.processName = processName;
        lp.classLoader = param.getClassLoader();
        lp.appInfo = param.getApplicationInfo();
        lp.isFirstApplication = param.isFirstPackage();
        if (tabsOnly == null) applyResources(lp.packageName);
        load(lp);
    }

    private void load(XC_LoadPackage.LoadPackageParam lp) {
        try {
            launcher.handleLoadPackage(lp);
        } catch (Throwable t) {
            XposedBridge.log("[ Obsidian ] handleLoadPackage(" + lp.packageName + ") failed: " + t);
        }
    }

    /** Il vecchio handleInitPackageResources: le risorse si cambiano con DimenReplacer e DrawableReplacer. */
    private void applyResources(String packageName) {
        if (SafeGuard.level() >= 2) return;      // protezione ciclo SystemUI (vedi SafeGuard)
        if (!XPLauncher.isOplusRom()) return;    // su Android puro nessuna sostituzione di risorse
        try {
            resourceManager.handleInitPackageResources(new XC_InitPackageResources.InitPackageResourcesParam(packageName));
        } catch (Throwable t) {
            XposedBridge.log("[ Obsidian ] applyResources(" + packageName + ") failed: " + t);
        }
    }
}
