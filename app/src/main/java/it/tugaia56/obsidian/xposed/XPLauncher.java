package it.tugaia56.obsidian.xposed;

import static it.tugaia56.obsidian.xposed.bridge.XposedBridge.hookAllMethods;
import static it.tugaia56.obsidian.xposed.bridge.XposedBridge.log;
import static it.tugaia56.obsidian.xposed.bridge.XposedHelpers.findAndHookMethod;
import static it.tugaia56.obsidian.xposed.XPrefs.Xprefs;

import android.annotation.SuppressLint;
import android.app.Instrumentation;
import android.content.Context;
import android.util.Log;
import java.util.ArrayList;
import java.util.List;

import it.tugaia56.obsidian.xposed.bridge.XC_MethodHook;
import it.tugaia56.obsidian.xposed.bridge.XC_LoadPackage;
import it.tugaia56.obsidian.BuildConfig;
import it.tugaia56.obsidian.utils.Constants;
import it.tugaia56.obsidian.xposed.hooks.framework.CorePatchMod;
import it.tugaia56.obsidian.xposed.hooks.framework.DstCpbStyle;
import it.tugaia56.obsidian.xposed.hooks.framework.DstDialogStyle;
import it.tugaia56.obsidian.xposed.hooks.framework.LuckyExtrasMod;
import it.tugaia56.obsidian.xposed.hooks.framework.LuckyScreenshotMod;
import it.tugaia56.obsidian.xposed.hooks.framework.ScreenshotEnablerMod;

public class XPLauncher {

    public static ArrayList<XposedMods> runningMods = new ArrayList<>();
    @SuppressLint("StaticFieldLeak") public static Context mContext = null;

    /**
     * Oxydian e' pensato per OxygenOS / ColorOS: sulle altre ROM (AOSP, LineageOS, Matrixx, crDroid...)
     * le sue mod di Impostazioni e SystemUI cambierebbero l'aspetto senza che l'utente abbia scelto niente.
     * Quindi su ROM diverse non si installa nessun hook.
     */
    private static Boolean sOplusRom = null;

    /** OxygenOS/ColorOS? Su qualsiasi altra ROM il modulo resta spento (tranne la trasparenza di Impostazioni). */
    public static boolean isOplusRom() {
        if (sOplusRom == null) {
            boolean ok = false;
            try {
                Class<?> sp = Class.forName("android.os.SystemProperties");
                for (String key : new String[]{"ro.build.version.oplusrom", "ro.build.version.opporom"}) {
                    String v = (String) sp.getMethod("get", String.class, String.class).invoke(null, key, "");
                    if (v != null && !v.isEmpty()) { ok = true; break; }
                }
            } catch (Throwable t) {
                ok = true; // nel dubbio non si disattiva niente
            }
            sOplusRom = ok;
        }
        return sOplusRom;
    }

    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) throws Throwable {
        // protezione contro il ciclo di riavvio di SystemUI (vedi SafeGuard): livello 3 = nessun hook in SystemUI
        SafeGuard.init(lpparam.processName);
        if (SafeGuard.isSystemUi() && SafeGuard.level() >= 3) return;
        if (!isOplusRom()) {
            if (lpparam.packageName.equals(Constants.Packages.FRAMEWORK) && "android".equals(lpparam.processName)) {
                log("[ Obsidian ] ROM diversa da OxygenOS/ColorOS: nessuna mod attiva");
                // unica eccezione nel framework: Core Patch e Abilita screenshot (classi Android normali, solo in system_server;
                // senza il "Sistema" nell'ambito di Vector non scattano, e di serie sono spente)
                StringBuilder health = new StringBuilder();
                try { CorePatchMod.install(lpparam); health.append("CorePatchMod=OK"); }
                catch (Throwable t) { log("[ Obsidian ] CorePatchMod.install failed: " + t); health.append("CorePatchMod=FAIL:").append(t.getClass().getSimpleName()).append("::").append(sanitizeReason(String.valueOf(t.getMessage()))); }
                health.append(';');
                try { ScreenshotEnablerMod.install(lpparam); health.append("ScreenshotEnablerMod=OK"); }
                catch (Throwable t) { log("[ Obsidian ] ScreenshotEnablerMod.install failed: " + t); health.append("ScreenshotEnablerMod=FAIL:").append(t.getClass().getSimpleName()).append("::").append(sanitizeReason(String.valueOf(t.getMessage()))); }
                recordFrameworkHealth(health.toString());
            }
            // unica eccezione: Impostazioni (finestra trasparente, vedi SettingsWindowTransparencyMod); ModPacks
            // restituisce solo quella mod, tutto il resto del modulo resta spento su queste ROM
            if (lpparam.packageName.equals(Constants.Packages.SETTINGS) || lpparam.packageName.equals(Constants.Packages.SYSTEM_UI)
                    // Contatti e Messaggi di Google: i loro mod lavorano sul disegno dell'app (Compose), non sono di OxygenOS
                    || lpparam.packageName.equals(it.tugaia56.obsidian.xposed.hooks.contacts.ContactsMod.PKG)
                    || lpparam.packageName.equals(it.tugaia56.obsidian.xposed.hooks.messages.MessagesBubbleMod.PKG)
                    || lpparam.packageName.equals(it.tugaia56.obsidian.xposed.hooks.dialer.DialerKeypadMod.PKG)
                    || lpparam.packageName.equals(it.tugaia56.obsidian.xposed.hooks.otapulse.OtaPulseMod.PKG)
                    || lpparam.packageName.equals(it.tugaia56.obsidian.xposed.hooks.plus.PlusPickerMod.PKG)
                    || lpparam.packageName.equals(it.tugaia56.obsidian.xposed.hooks.contacts.ContactsSyncAdMod.PKG)
                    || lpparam.packageName.equals(it.tugaia56.obsidian.xposed.hooks.sdmaid.SdMaidMod.PKG)
                    || lpparam.packageName.equals(it.tugaia56.obsidian.xposed.hooks.nova.NovaMod.PKG)
                    || lpparam.packageName.equals(it.tugaia56.obsidian.xposed.hooks.tether.TetherSplashMod.PKG)
                    || lpparam.packageName.equals(it.tugaia56.obsidian.xposed.hooks.morphe.NexAlloyAppItalianMod.PKG)
                    || lpparam.packageName.equals(it.tugaia56.obsidian.xposed.hooks.printershare.PrinterShareMod.PKG)
                    || it.tugaia56.obsidian.xposed.hooks.contacts.RisingTabBarMod.handles(lpparam.packageName)
                    || it.tugaia56.obsidian.xposed.hooks.youtube.YouTubeTabMod.handles(lpparam.packageName)
                    // mod per singole app, non legati a OxygenOS: un mod nuovo di questo tipo in ModPacks va aggiunto anche qui
                    || lpparam.packageName.equals(it.tugaia56.obsidian.xposed.hooks.acalendar.ACalendarPlusMod.PKG)
                    || lpparam.packageName.equals(it.tugaia56.obsidian.xposed.hooks.garmin.GarminConnectMod.PKG)
                    || lpparam.packageName.equals(it.tugaia56.obsidian.xposed.hooks.garmin.GarminConnectMod.PKG_IQ)
                    || lpparam.packageName.equals(it.tugaia56.obsidian.xposed.hooks.wunderground.WundergroundMod.PKG)
                    || lpparam.packageName.equals(it.tugaia56.obsidian.xposed.hooks.alexa.AlexaColorMod.PKG)
                    || lpparam.packageName.equals(it.tugaia56.obsidian.xposed.hooks.colorremap.PayloadDumperMod.PKG)
                    || lpparam.packageName.equals(it.tugaia56.obsidian.xposed.hooks.logfox.LogFoxMod.PKG)
                    || it.tugaia56.obsidian.xposed.hooks.colorremap.ColorRemapMod.handles(lpparam.packageName)
                    || it.tugaia56.obsidian.xposed.hooks.contacts.AppColorRemapMod.handles(lpparam.packageName)) hookOtherPackage(lpparam);
            return;
        }
        log("[ Obsidian ] handleLoadPackage: " + lpparam.packageName);
        Log.d("ObsidianXP", "handleLoadPackage: " + lpparam.packageName);

        if (lpparam.packageName.equals(Constants.Packages.FRAMEWORK)) {
            hookFramework(lpparam);
        } else {
            hookOtherPackage(lpparam);
        }
    }

    private void hookFramework(XC_LoadPackage.LoadPackageParam lpparam) {
        // Install Dialog style hook in every process — handleLoadPackage("android") fires in
        // each process that loads the android framework, which is every app process.
        DstDialogStyle.hookDialogInProcess();

        // Core Patch / Enable Screenshot hooks target classes that only ever exist inside
        // system_server itself (PackageManagerService, WindowManagerService, DisplayControl…) —
        // unlike DstDialogStyle above, install these ONLY in system_server (processName=="android",
        // not just packageName=="android" which fires in every app process too), otherwise every
        // Class.forName() attempt below would just fail harmlessly in every other app but waste
        // work. Both hooks install once at zygote/system_server start — a code change here needs
        // a full device reboot to take effect, same as the "Raggio Finestre Dialogo" bug fixed
        // earlier today (SystemUI restart alone does NOT reload zygote-cached hooks).
        if ("android".equals(lpparam.processName)) {
            try { CorePatchMod.install(lpparam); } catch (Throwable t) {
                log("[ Obsidian ] CorePatchMod.install failed: " + t);
            }
            try { ScreenshotEnablerMod.install(lpparam); } catch (Throwable t) {
                log("[ Obsidian ] ScreenshotEnablerMod.install failed: " + t);
            }
            try { LuckyExtrasMod.install(lpparam); } catch (Throwable t) {
                log("[ Obsidian ] LuckyExtrasMod.install failed: " + t);
            }
        }

        boolean hooked = false;
        try {
            Class<?> PWM = lpparam.classLoader.loadClass("com.android.server.policy.PhoneWindowManager");
            hookAllMethods(PWM, "init", new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam p) {
                    if (mContext == null && p.args[0] instanceof Context) {
                        initContext((Context) p.args[0], lpparam);
                    }
                }
            });
            hooked = true;
            log("[ Obsidian ] hooked PhoneWindowManager.init");
        } catch (Throwable t) {
            log("[ Obsidian ] PhoneWindowManager not found: " + t.getMessage());
        }

        if (!hooked) {
            try {
                findAndHookMethod(Instrumentation.class, "newApplication",
                        ClassLoader.class, String.class, Context.class, new XC_MethodHook() {
                    @Override protected void afterHookedMethod(MethodHookParam p) {
                        if (mContext == null && p.args[2] instanceof Context) {
                            initContext((Context) p.args[2], lpparam);
                        }
                    }
                });
                log("[ Obsidian ] hooked Instrumentation.newApplication (framework fallback)");
            } catch (Throwable t) {
                log("[ Obsidian ] framework fallback hook failed: " + t.getMessage());
            }
        }
    }

    private void hookOtherPackage(XC_LoadPackage.LoadPackageParam lpparam) {
        if ("com.android.systemui".equals(lpparam.packageName) && SafeGuard.level() < 2) {
            it.tugaia56.obsidian.xposed.hooks.systemui.DstNotifBgView.hook(lpparam);
        }
        if ("com.oplus.appplatform".equals(lpparam.packageName)) {
            try { ScreenshotEnablerMod.installOplusAppPlatform(lpparam); } catch (Throwable t) {
                log("[ Obsidian ] ScreenshotEnablerMod.installOplusAppPlatform failed: " + t);
            }
        }
        if ("com.oplus.multiapp".equals(lpparam.packageName)) {
            try { LuckyExtrasMod.installMultiAppApp(lpparam); } catch (Throwable t) {
                log("[ Obsidian ] LuckyExtrasMod.installMultiAppApp failed: " + t);
            }
        }
        if ("com.oplus.screenshot".equals(lpparam.packageName)) {
            try { LuckyScreenshotMod.install(lpparam); } catch (Throwable t) {
                log("[ Obsidian ] LuckyScreenshotMod.install failed: " + t);
            }
        }
        Log.d("ObsidianXP", "hookOtherPackage: hooking Instrumentation for " + lpparam.packageName);
        try {
            findAndHookMethod(Instrumentation.class, "newApplication",
                    ClassLoader.class, String.class, Context.class, new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam p) {
                    Log.d("ObsidianXP", "newApplication fired, mContext=" + mContext + " pkg=" + lpparam.packageName);
                    // un solo avvio per PACCHETTO, non per processo: alcune ROM caricano nello stesso processo altri
                    // pacchetti (es. com.globaldrag.dragplugin in Discord) che arrivano per primi e, con un unico
                    // controllo per processo, impedivano l'avvio dei mod dell'app vera
                    if (p.args[2] instanceof Context && mInitPackages.add(lpparam.packageName)) {
                        initContext((Context) p.args[2], lpparam);
                    }
                }
            });
            Log.d("ObsidianXP", "hookOtherPackage: hook installed OK for " + lpparam.packageName);
        } catch (Throwable t) {
            Log.d("ObsidianXP", "hookOtherPackage FAILED for " + lpparam.packageName + ": " + t);
            log("[ Obsidian ] hookOtherPackage failed for " + lpparam.packageName + ": " + t.getMessage());
        }
    }

    /** Android puro: scrive lo stato delle mod del framework per "Stato Oxydian" (in system_server non c'e' il solito
     *  initContext): aspetta il contesto di sistema e il provider delle preferenze, poi salva la riga. */
    private void recordFrameworkHealth(String line) {
        new Thread(() -> {
            try {
                Context ctx = null;
                for (int i = 0; i < 60 && ctx == null; i++) {
                    try {
                        Object at = Class.forName("android.app.ActivityThread").getMethod("currentActivityThread").invoke(null);
                        if (at != null) ctx = (Context) at.getClass().getMethod("getSystemContext").invoke(at);
                    } catch (Throwable ignored) {}
                    if (ctx == null) Thread.sleep(2000);
                }
                if (ctx == null) return;
                XPrefs.init(ctx);
                for (int i = 0; i < 90; i++) {
                    try {
                        Xprefs.getBoolean("LoadTestBooleanValue", false);
                        Xprefs.edit()
                                .putString("mod_health_android", line)
                                .putLong("mod_health_android_ts", System.currentTimeMillis())
                                .apply();
                        return;
                    } catch (Throwable ignored) { Thread.sleep(2000); }
                }
            } catch (Throwable ignored) {}
        }, "ObsidianFwHealth").start();
    }

    /** Pacchetti del processo per cui i mod sono gia' stati avviati. */
    private final java.util.Set<String> mInitPackages = java.util.Collections.synchronizedSet(new java.util.HashSet<>());
    private boolean mCommonInitDone;

    private void initContext(Context ctx, XC_LoadPackage.LoadPackageParam lpparam) {
        Log.d("ObsidianXP", "initContext: " + lpparam.packageName);
        mContext = ctx;
        try {
            ResourceManager.modRes = ctx.createPackageContext(
                    BuildConfig.APPLICATION_ID, Context.CONTEXT_IGNORE_SECURITY).getResources();
            ModResHolder.modRes = ResourceManager.modRes;
        } catch (Throwable t) {
            // l'app del modulo puo' non essere visibile da questo processo: si legge il file APK direttamente
            android.content.res.Resources fromApk = it.tugaia56.obsidian.xposed.bridge.ModuleResources.create(ResourceManager.modulePath);
            if (fromApk != null) {
                ResourceManager.modRes = fromApk;
                ModResHolder.modRes = fromApk;
            } else {
                log("[ Obsidian ] modRes init failed: " + t.getMessage());
            }
        }

        // Re-register CPB and WiFi icon XResources replacements now that modRes is set.
        // This mirrors OC's initResources() called from updatePrefs():
        // late registration forces cache invalidation so newDrawable() fires on next request.
        try { DstCpbStyle.initResourcesLate(); } catch (Throwable ignored) {}
        try {
            it.tugaia56.obsidian.xposed.hooks.systemui.DstWifiIconStyle.initResourcesLate();
        } catch (Throwable ignored) {}
        try {
            it.tugaia56.obsidian.xposed.hooks.systemui.DstSignalIconStyle.initResourcesLate();
        } catch (Throwable ignored) {}

        if (!mCommonInitDone) {
            mCommonInitDone = true;
            XPrefs.init(ctx);
        }

        // 2026-09-06: richiesta esplicita dell'utente dopo aver notato ritardi al boot (sfondo/
        // accento lenti ad applicarsi, il launcher stock che a volte vince la corsa per lo slot
        // Home su Nova) — con ~70 pacchetti ora in scope, TUTTI questi processi partono e
        // installano i propri hook (reflection, findClass che spesso lancia eccezioni per le
        // build offuscate) nella stessa finestra critica del boot, competendo per CPU con
        // launcher/SystemUI. Le app in EXTRA_OEM_PACKAGES non si aprono mai "appena acceso il
        // telefono" (l'utente stesso: "non sono app che uso appena aperto il cellulare") — per
        // queste, ritardare l'intero avvio dei mod (Fase 1 + Fase 2 insieme, stesso ordine di
        // prima) libera CPU proprio nella finestra che conta di più. Le altre (Settings,
        // WirelessSettings, Battery, Phone... — CORE_PACKAGES) restano immediate: sono quelle il
        // cui ritardo di applicazione tema l'utente vuole vedere sparire, non allungare.
        Runnable startMods = () -> {
            // Phase 1 – install hooks immediately so they fire during SystemUI init.
            // Preference fields use preloaded/static values or Java defaults until Phase 2.
            // installHooks() already wraps every mod in try/catch (a class/method an OEM ROM
            // update renamed throws here) — the return value is that same pass/fail info,
            // just captured instead of only logged, for the "Stato Mod" diagnostic screen.
            String healthLine = installHooks(lpparam);

            // Phase 2 – background thread: wait for ContentProvider, then push live prefs.
            if (!ModPacks.getMods(lpparam.packageName).isEmpty()) {
                new Thread(() -> waitAndRefreshPrefs(lpparam, healthLine)).start();
            }
        };

        // 2026-09-12: il ritardo serve SOLO nella finestra di boot vera e propria (CPU
        // contesa da ~70 processi che partono insieme) — ma finora scattava ad OGNI primo
        // avvio di queste app, pure ore dopo l'accensione, quando non c'è alcuna
        // competizione per la CPU. L'utente ha notato l'attesa inutile su app aperte a
        // telefono già acceso da un pezzo ("tante app vanno subito"). Fix: applicare il
        // ritardo solo se siamo ancora dentro la finestra di boot (elapsedRealtime, che
        // conta dal boot e non dall'orologio di sistema) — altrimenti si parte subito.
        boolean nearBoot = android.os.SystemClock.elapsedRealtime() < BOOT_WINDOW_MS;
        if (isDeferredPackage(lpparam.packageName) && nearBoot) {
            new Thread(() -> {
                try { Thread.sleep(DEFERRED_STARTUP_DELAY_MS); } catch (InterruptedException ignored) {}
                startMods.run();
            }, "ObsidianDeferredStart").start();
        } else {
            startMods.run();
        }
    }

    private static final long DEFERRED_STARTUP_DELAY_MS = 20000;
    private static final long BOOT_WINDOW_MS = 90000;

    private static boolean isDeferredPackage(String packageName) {
        for (String p : it.tugaia56.obsidian.xposed.hooks.settings.SettingsCardBackgroundMod.EXTRA_OEM_PACKAGES) {
            if (p.equals(packageName)) return true;
        }
        return false;
    }

    /**
     * Phase 1: create each mod instance and install its hooks immediately.
     * updatePrefs() is NOT called here — Xprefs isn't ready yet.
     * Returns a compact "ModName=OK;ModName=FAIL:ExceptionType::message" line — same
     * try/catch that always ran here, just captured for the "Stato Mod" diagnostic screen
     * instead of only going to logcat.
     */
    private String installHooks(XC_LoadPackage.LoadPackageParam lpparam) {
        Log.d("ObsidianXP", "installHooks: " + lpparam.packageName
                + " mods=" + ModPacks.getMods(lpparam.packageName).size());
        StringBuilder health = new StringBuilder();
        for (Class<? extends XposedMods> mod : ModPacks.getMods(lpparam.packageName)) {
            try {
                Log.d("ObsidianXP", "installing: " + mod.getSimpleName());
                XposedMods inst = mod.getConstructor(Context.class).newInstance(mContext);
                if (!inst.listensTo(lpparam.packageName)) {
                    Log.d("ObsidianXP", mod.getSimpleName() + " listensTo=false, skipped");
                    continue;
                }
                inst.handleLoadPackage(lpparam);
                runningMods.add(inst);
                Log.d("ObsidianXP", "installed OK: " + mod.getSimpleName());
                log("[ Obsidian ] hooks installed: " + mod.getSimpleName()
                        + " for " + lpparam.packageName);
                if (health.length() > 0) health.append(';');
                health.append(mod.getSimpleName()).append("=OK");
            } catch (Throwable t) {
                Log.d("ObsidianXP", "installHooks FAILED: " + mod.getSimpleName() + ": " + t);
                log("[ Obsidian ] installHooks failed: " + mod.getSimpleName()
                        + ": " + t.getMessage());
                if (health.length() > 0) health.append(';');
                String reason = String.valueOf(t.getMessage());
                // Un'eccezione incapsulata (raro con i lanci diretti di XposedHelpers, ma
                // possibile) lascerebbe il messaggio esterno generico — aggiunge anche la
                // causa quando dice qualcosa di diverso, per non perdere l'indizio vero.
                Throwable cause = t.getCause();
                if (cause != null && cause != t && cause.getMessage() != null
                        && !cause.getMessage().equals(t.getMessage())) {
                    reason += " <- " + cause.getMessage();
                }
                health.append(mod.getSimpleName()).append("=FAIL:")
                        .append(t.getClass().getSimpleName()).append("::")
                        .append(sanitizeReason(reason));
            }
        }
        return health.toString();
    }

    /** Toglie separatori usati dal formato compatto ("dbmp;" / "=") e caratteri di riga dal
     *  messaggio di un'eccezione, e lo tronca — serve da indizio per risalire alla classe/
     *  metodo OOS rinominato, non da stacktrace completo. */
    private static String sanitizeReason(String message) {
        String s = message.replace(';', ',').replace('=', ':')
                .replace('\n', ' ').replace('\r', ' ').trim();
        return s.length() > 300 ? s.substring(0, 300) : s;
    }

    /**
     * Phase 2: waits for Obsidian's ContentProvider then calls updatePrefs() on every
     * running mod so they switch from default/preloaded values to the user's saved prefs.
     * On slow boots the app may start 10-30 s after SystemUI — we wait indefinitely.
     */
    private void waitAndRefreshPrefs(XC_LoadPackage.LoadPackageParam lpparam, String healthLine) {
        // 2026-09-05: il retry "per sempre" originale presumeva che ogni fallimento fosse un
        // problema di TIMING (il provider di Obsidian non ancora partito) — vero per la
        // maggior parte dei processi, ma falso per alcune app (com.oneplus.account,
        // com.oplus.games, confermato via logcat dal vivo: "Failed to find provider info"
        // ripetuto ogni secondo indefinitamente, MAI risolto) dove il vero blocco è il filtro
        // di visibilità pacchetti di Android — permanente, nessuna attesa lo risolve. Dopo
        // FALLBACK_ATTEMPTS tentativi si arrende al provider e passa al fallback file-based di
        // ogni mod, ma CONTINUA a ritentare in background nel caso raro in cui fosse davvero
        // solo lento — se il provider arriva più tardi, updatePrefs() sostituisce comunque i
        // valori approssimati del fallback con quelli reali.
        // 2026-09-06: era 15 (~15s) — con ~70 pacchetti ora in scope, l'utente ha notato un
        // ritardo reale nell'applicazione del tema dopo un riavvio (molti processi che partono
        // insieme al boot, ognuno bloccato fino a 15s prima di mostrare qualcosa). Il fallback
        // via system properties (preloadFallback, oggi solo SettingsCardBackgroundMod — quello
        // più visibile, tinge le card ovunque) è già affidabile quanto il provider reale, non
        // serve aspettargli così tanto prima di fidarsene: ridotto a 5 tentativi (~5s), stesso
        // meccanismo di sicurezza sotto (updatePrefs() corregge comunque con i valori veri non
        // appena il provider risponde, quindi nessun rischio di restare su un valore sbagliato).
        final int FALLBACK_ATTEMPTS = 5;
        boolean providerReady = false;
        for (int attempt = 0; attempt < FALLBACK_ATTEMPTS; attempt++) {
            try {
                Xprefs.getBoolean("LoadTestBooleanValue", false);
                providerReady = true;
                break;
            } catch (Throwable ignored) {
                try { Thread.sleep(1000); } catch (Throwable ignored2) {}
            }
        }
        if (!providerReady) {
            log("[ Obsidian ] Xprefs irraggiungibile dopo " + FALLBACK_ATTEMPTS
                    + " tentativi, uso il fallback file-based → " + lpparam.packageName);
            for (XposedMods mod : new ArrayList<>(runningMods)) {
                if (!mod.listensTo(lpparam.packageName)) continue;
                try { mod.preloadFallback(); } catch (Throwable ignored) {}
            }
            while (!providerReady) {
                try {
                    Xprefs.getBoolean("LoadTestBooleanValue", false);
                    providerReady = true;
                } catch (Throwable ignored) {
                    try { Thread.sleep(5000); } catch (Throwable ignored2) {}
                }
            }
        }
        log("[ Obsidian ] v" + BuildConfig.VERSION_NAME
                + " Xprefs ready → " + lpparam.packageName);
        // Se la primissima registrazione in XPrefs.init() era fallita (provider non ancora
        // vivo, vedi lì) il provider ora risponde davvero — ritenta la registrazione del
        // listener, altrimenti i futuri cambi di preferenza non arriverebbero mai a questo
        // processo pur avendo installato correttamente gli hook.
        XPrefs.ensureListenerRegistered();

        // Schermata "Stato Mod" (Impostazioni > Diagnostica) — scritto qui perché è il primo
        // punto in cui il ContentProvider è garantito raggiungibile; non aggiunge alcuna
        // attesa in più al boot (il retry sopra correva comunque per aggiornare le prefs).
        if (healthLine != null && !healthLine.isEmpty()) {
            try {
                Xprefs.edit()
                        .putString("mod_health_" + lpparam.packageName, healthLine)
                        .putLong("mod_health_" + lpparam.packageName + "_ts", System.currentTimeMillis())
                        .apply();
            } catch (Throwable ignored) {}
        }

        for (XposedMods mod : new ArrayList<>(runningMods)) {
            if (!mod.listensTo(lpparam.packageName)) continue;
            try { mod.updatePrefs(); } catch (Throwable ignored) {}
        }
    }
}
