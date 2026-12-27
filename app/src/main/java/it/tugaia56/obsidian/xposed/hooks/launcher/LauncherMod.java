package it.tugaia56.obsidian.xposed.hooks.launcher;

import java.util.List;
import static it.tugaia56.obsidian.xposed.bridge.XposedBridge.hookAllConstructors;
import static it.tugaia56.obsidian.xposed.bridge.XposedBridge.hookAllMethods;
import static it.tugaia56.obsidian.xposed.bridge.XposedHelpers.callMethod;
import static it.tugaia56.obsidian.xposed.bridge.XposedHelpers.callStaticMethod;
import static it.tugaia56.obsidian.xposed.bridge.XposedHelpers.findAndHookMethod;
import static it.tugaia56.obsidian.xposed.bridge.XposedHelpers.findClass;
import static it.tugaia56.obsidian.xposed.bridge.XposedHelpers.getAdditionalInstanceField;
import static it.tugaia56.obsidian.xposed.bridge.XposedHelpers.getIntField;
import static it.tugaia56.obsidian.xposed.bridge.XposedHelpers.getObjectField;
import static it.tugaia56.obsidian.xposed.bridge.XposedHelpers.getStaticIntField;
import static it.tugaia56.obsidian.xposed.bridge.XposedHelpers.setAdditionalInstanceField;
import static it.tugaia56.obsidian.xposed.bridge.XposedHelpers.setBooleanField;
import static it.tugaia56.obsidian.xposed.bridge.XposedHelpers.setIntField;
import static it.tugaia56.obsidian.xposed.bridge.XposedHelpers.setObjectField;
import static it.tugaia56.obsidian.xposed.bridge.XposedHelpers.setStaticBooleanField;
import static it.tugaia56.obsidian.utils.Constants.Packages.LAUNCHER;
import static it.tugaia56.obsidian.xposed.XPrefs.Xprefs;
import static it.tugaia56.obsidian.xposed.utils.ViewHelper.dp2px;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Process;
import android.provider.Settings;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.util.Pair;
import android.widget.Toast;

import java.util.ArrayList;

import it.tugaia56.obsidian.xposed.bridge.XC_MethodHook;
import it.tugaia56.obsidian.xposed.bridge.XposedBridge;
import it.tugaia56.obsidian.xposed.bridge.XC_LoadPackage;
import it.tugaia56.obsidian.xposed.XposedMods;

/**
 * Real OC Launcher.java mechanism, ported one section at a time. So far: hide app labels
 * (Home/Drawer), the full "Recenti" section (Apri Dettagli App, Disabilita Pagina Recenti
 * Precedente, Sostituisci Blocco), Rimuovi Impaginazione (Home + Cartelle), Nascondi
 * Scroller, Comportamento Personalizzato Swipe Destro (Discover/Shelf panel), Sfondo
 * Dock (ported from OC's DockBackground.java — solid/"Materiale" blur via OplusBlurProperties,
 * Android 15+ only), and Riordina Layout Drawer (colonne del cassetto app). Rest of OC's
 * Launcher.java (Home/Folder columns-rows, force-dock) is next, one at a time so each can
 * be tested in isolation.
 *
 * Icone a Tema (Forza/Alternativa monocroma) was attempted and reverted 2026-08-28 — see
 * [[project_launcher_mods_rollout]] memory: the OEM's own themed-icon pipeline barely fires
 * on the test device (getIconThemeDrawable never called; getMonochrome only fires on a fresh
 * icon-cache build, which needs a genuine device reboot and even then wasn't visually
 * changing icons), so the feature never worked reliably and the user asked to drop it rather
 * than keep chasing it. Ported utility class GoogleMonochromeIconFactory.java was removed too.
 *
 * Forza Dock a Colonne was also attempted and reverted the same day: isDockerMax5 lifted the
 * cap check but the dock stayed at 5 icons regardless, and a follow-up dedicated
 * getDockerNumShownHotseatIcons hook (tried across 4 candidate classes, found via dex-string
 * grep) had zero effect either — "hooked OK" logs proved nothing since hookAllMethods no-ops
 * silently on a non-matching method name. Never confirmed working; dropped per user request.
 */
public class LauncherMod extends XposedMods {

    private static final String KEY_HIDE_DESKTOP_LABELS = "desktop_hide_app_labels";
    private static final String KEY_HIDE_DRAWER_LABELS   = "drawer_hide_app_labels";
    private static final String KEY_OPEN_APP_DETAILS     = "launcher_open_app_details";
    private static final String KEY_DISABLE_PREV_RECENTS = "disable_previous_recents";
    private static final String KEY_REPLACE_LOCK         = "replace_lock";
    private static final String KEY_REMOVE_HOME_PAGE     = "remove_home_pagination";
    private static final String KEY_REMOVE_FOLDER_PAGE   = "remove_folder_pagination";
    private static final String KEY_HIDE_SCROLLER        = "hide_scroller";
    private static final String KEY_SWIPE_RIGHT_ENABLED  = "launcher_custom_shelf_switch";
    private static final String KEY_SWIPE_RIGHT_MODE     = "laucher_shelf_custom"; // matches OC/UI exactly
    private static final String KEY_REARRANGE_HOME = "rearrange_home";
    private static final String KEY_LAUNCHER_COLUMNS = "launcher_columns";
    private static final String KEY_LAUNCHER_ROWS    = "launcher_rows";
    private static final String KEY_REARRANGE_DRAWER = "rearrange_drawer";
    private static final String KEY_DRAWER_COLUMNS   = "drawer_columns";
    private static final String KEY_REARRANGE_FOLDER   = "rearrange_folder";
    private static final String KEY_FOLDER_MAX_COLUMNS = "folder_max_columns";
    private static final String KEY_FOLDER_MAX_ROWS    = "folder_max_rows";
    private static final String KEY_REARRANGE_PREVIEW  = "rearrange_preview";
    private static final String KEY_DOCK_BG          = "dockBackground";
    private static final String KEY_DOCK_BG_MATERIAL = "dockBackgroundMaterial";
    private static final String KEY_DOCK_BG_AMOUNT   = "dockBackgroundMaterialAmount";
    private static final String KEY_DOCK_BG_RADIUS   = "dockBackgroundRadius";
    private static final String KEY_DOCK_MAX_LIMIT   = "removeDockMaxLimit";
    private static final String KEY_AUTO_CLOSE_FOLDER = "autoCloseFolder";
    private static final String KEY_RECENTS_ICON_ROUND = "launcher_recents_icon_round";
    private static final String KEY_RECENTS_ICON_SIZE  = "launcher_recents_icon_size";
    private static final int RECENTS_ICON_ROUND_DEFAULT = 30;
    /** Misure delle icone della fila in basso nelle recenti (recent dock). L'icona sopra la scheda non si ingrandisce. */
    private static final String[] RECENTS_ICON_DIMENS = {
            "recent_dock_icon_size", "recent_dock_icon_default_size", "recent_dock_icon_size_foldscreen_expand",
    };
    private static final int[] DOCK_BLUR_AMOUNTS = { 240, 300, 480, 660, 800 };

    private int mRecentsIconRound = RECENTS_ICON_ROUND_DEFAULT;
    private int mRecentsIconSize = 100;
    private java.util.Set<Integer> mRecentsIconDimenIds;
    private boolean mHideDesktopLabels = false;
    private boolean mHideDrawerLabels  = false;
    private boolean mOpenAppDetails       = false;
    private boolean mDisablePrevRecents   = false;
    private boolean mReplaceLock          = false;
    private boolean mPageIndicatorTapOn   = false;
    private String  mPageIndicatorTapPkg  = "";
    private boolean mRemoveHomePagination   = false;
    private boolean mRemoveFolderPagination = false;
    private boolean mHideScroller           = false;
    private boolean mCustomShelfBehavior    = false;
    private int mShelfBehavior              = 2; // SHELF_STOCK — matches default when disabled

    private boolean mDockBackground = false;
    private boolean mDockBackgroundMaterial = false;
    private int mDockBackgroundBlurAmount = DOCK_BLUR_AMOUNTS[0];
    private int mDockBackgroundRadius = 30;
    private boolean mRemoveDockMaxLimit = false;
    private boolean mAutoCloseFolder = false;
    private Object mBlurProp; // com.android.launcher3.uioverrides.states.blurdrawable.OplusBlurProperties instance

    private boolean mRearrangeHome = false;
    private int mMaxColumns = 5;
    private int mMaxRows = 6;
    private boolean mRearrangeDrawer = false;
    private int mDrawerColumns = 4;
    private boolean mRearrangeFolder = false;
    private int mFolderColumns = 3;
    private int mFolderRows = 3;
    private boolean mFolderPreview = false;

    private View mFastScrollView;

    public LauncherMod(Context context) {
        super(context);
    }

    @Override
    public void updatePrefs(String... key) {
        if (Xprefs == null) return;
        mHideDesktopLabels   = Xprefs.getBoolean(KEY_HIDE_DESKTOP_LABELS, false);
        mRecentsIconRound    = Xprefs.getInt(KEY_RECENTS_ICON_ROUND, RECENTS_ICON_ROUND_DEFAULT);
        mRecentsIconSize     = Xprefs.getInt(KEY_RECENTS_ICON_SIZE, 100);
        mPageIndicatorTapOn  = Xprefs.getBoolean("launcher_page_indicator_tap_on", false);
        mPageIndicatorTapPkg = Xprefs.getString("launcher_page_indicator_tap_pkg", "");
        mHideDrawerLabels    = Xprefs.getBoolean(KEY_HIDE_DRAWER_LABELS, false);
        mOpenAppDetails      = Xprefs.getBoolean(KEY_OPEN_APP_DETAILS, false);
        mDisablePrevRecents  = Xprefs.getBoolean(KEY_DISABLE_PREV_RECENTS, false);
        mReplaceLock         = Xprefs.getBoolean(KEY_REPLACE_LOCK, false);
        mRemoveHomePagination   = Xprefs.getBoolean(KEY_REMOVE_HOME_PAGE, false);
        mRemoveFolderPagination = Xprefs.getBoolean(KEY_REMOVE_FOLDER_PAGE, false);
        mHideScroller           = Xprefs.getBoolean(KEY_HIDE_SCROLLER, false);
        mCustomShelfBehavior    = Xprefs.getBoolean(KEY_SWIPE_RIGHT_ENABLED, false);
        mShelfBehavior          = Xprefs.getInt(KEY_SWIPE_RIGHT_MODE, 2);

        mDockBackground         = Xprefs.getBoolean(KEY_DOCK_BG, false);
        mDockBackgroundMaterial = Xprefs.getBoolean(KEY_DOCK_BG_MATERIAL, false);
        int amountIndex = Xprefs.getInt(KEY_DOCK_BG_AMOUNT, 0);
        mDockBackgroundBlurAmount = DOCK_BLUR_AMOUNTS[Math.max(0, Math.min(amountIndex, DOCK_BLUR_AMOUNTS.length - 1))];
        mDockBackgroundRadius = Xprefs.getInt(KEY_DOCK_BG_RADIUS, 30);
        mRemoveDockMaxLimit = Xprefs.getBoolean(KEY_DOCK_MAX_LIMIT, false);
        mAutoCloseFolder = Xprefs.getBoolean(KEY_AUTO_CLOSE_FOLDER, false);

        mRearrangeHome = Xprefs.getBoolean(KEY_REARRANGE_HOME, false);
        mMaxColumns    = Xprefs.getInt(KEY_LAUNCHER_COLUMNS, 4);
        mMaxRows       = Xprefs.getInt(KEY_LAUNCHER_ROWS, 4);

        mRearrangeDrawer = Xprefs.getBoolean(KEY_REARRANGE_DRAWER, false);
        mDrawerColumns   = Xprefs.getInt(KEY_DRAWER_COLUMNS, 4);

        mRearrangeFolder = Xprefs.getBoolean(KEY_REARRANGE_FOLDER, false);
        mFolderColumns   = Xprefs.getInt(KEY_FOLDER_MAX_COLUMNS, 3);
        mFolderRows      = Xprefs.getInt(KEY_FOLDER_MAX_ROWS, 3);
        mFolderPreview   = Xprefs.getBoolean(KEY_REARRANGE_PREVIEW, false);

        if (key.length > 0 && KEY_HIDE_SCROLLER.equals(key[0])) {
            updateFastScroll();
        }
    }

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) throws Throwable {
        hookHideLabels(lpparam);
        hookRecentsIcons(lpparam);
        hookPageIndicatorTap(lpparam);
        hookOpenAppDetails(lpparam);
        hookDisablePreviousRecents(lpparam);
        hookReplaceLock(lpparam);
        hookSwipeHomeCrash(lpparam);
        hookRemovePagination(lpparam);
        hookHideScroller(lpparam);
        hookSwipeRightBehavior(lpparam);
        hookDockBackground(lpparam);
        hookRemoveDockMaxLimit(lpparam);
        hookAutoCloseFolder(lpparam);
        hookDrawerColumns(lpparam);
        hookHomeLayout(lpparam);
    }

    // ── Rimuovi limite icone Dock — porting da LuckyTool (github.com/luckyzyx/LuckyTool,
    // RemoveDockerMaxNumberLimit.kt), verificato presente su questo device reale via grep sul
    // dex di OplusLauncher.apk (2026-09-02) prima del porting. Un tentativo precedente
    // (isDockerMax5 + getDockerNumShownHotseatIcons, vedi commento più sopra) aveva fallito
    // perché puntava a classi legacy che su questa build non controllano più il vero limite.
    //
    // 2026-09-03: primo porting inefficace confermato dal vivo dall'utente (non riusciva ad
    // aggiungere icone) — decompilato di nuovo con jadx per trovare il VERO gate: è
    // HotseatDragController.isHotseatShouldAcceptOnDrop() → isOutOfNormalAreaSpace(), che
    // confronta il conteggio attuale con ExpandConfig.getHotseatNormalItemMaxCount() — quel
    // metodo a sua volta chiama proprio getHotseatNormalItemsMaxCountBy(boolean,boolean) (il
    // metodo già agganciato, firma corretta), quindi l'hook di per sé era quello giusto. Il bug
    // vero era nella condizione "solo se colonne home > limite attuale": su telefono (non
    // tablet) il valore stock è già hardcoded a 5 (vedi ExpandConfig sorgente reale), stesso
    // ordine di grandezza delle colonne home — la condizione non scattava mai. Fix: forzare
    // sempre un valore più alto (colonne+3, minimo 8) quando il toggle è ON, senza confronti.
    /** Icone nelle recenti: arrotondamento e dimensione.
     *  - Arrotondamento: il launcher legge la forma delle icone dall'impostazione sicura
     *    "com.oplus.icons.icon_config" ({"smooth_corner":30,"smooth_weight":0.99,"min_corner":30}); dentro il launcher
     *    si risponde con il valore scelto (niente scrittura nelle impostazioni di sistema). Provato dal vivo
     *    cambiandola a mano: le icone delle recenti diventano piu' tonde o quadrate.
     *  - Dimensione: le misure delle icone (intestazione sopra la scheda e fila in basso) si moltiplicano per la
     *    percentuale scelta. Si vede dopo il riavvio del launcher. */
    private void hookRecentsIcons(XC_LoadPackage.LoadPackageParam lpparam) {
        try {
            XC_MethodHook cfg = new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam p) {
                    if (mRecentsIconRound == RECENTS_ICON_ROUND_DEFAULT) return;
                    if (p.args.length >= 2 && "com.oplus.icons.icon_config".equals(p.args[1])) {
                        p.setResult("{\"smooth_corner\": " + mRecentsIconRound + ", \"smooth_weight\": 0.99, \"min_corner\": "
                                + mRecentsIconRound + "}");
                    }
                }
            };
            XposedBridge.hookAllMethods(Settings.Secure.class, "getString", cfg);
            XposedBridge.hookAllMethods(Settings.Secure.class, "getStringForUser", cfg);

            XC_MethodHook dim = new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam p) {
                    if (mRecentsIconSize == 100 || p.args.length < 1 || !(p.args[0] instanceof Integer)) return;
                    java.util.Set<Integer> ids = recentsIconDimenIds();
                    if (ids == null || !ids.contains((Integer) p.args[0])) return;
                    Object r = p.getResult();
                    float f = mRecentsIconSize / 100f;
                    if (r instanceof Integer) p.setResult(Math.round((Integer) r * f));
                    else if (r instanceof Float) p.setResult((Float) r * f);
                }
            };
            XposedBridge.hookAllMethods(android.content.res.Resources.class, "getDimensionPixelSize", dim);
            XposedBridge.hookAllMethods(android.content.res.Resources.class, "getDimensionPixelOffset", dim);
            XposedBridge.hookAllMethods(android.content.res.Resources.class, "getDimension", dim);

            // Le misure scritte nei layout XML (@dimen/...) passano da TypedArray, con l'indice dell'attributo
            XC_MethodHook dimTa = new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam p) {
                    if (mRecentsIconSize == 100 || p.args.length < 1 || !(p.args[0] instanceof Integer)) return;
                    java.util.Set<Integer> ids = recentsIconDimenIds();
                    if (ids == null || ids.isEmpty()) return;
                    try {
                        android.util.TypedValue tv = ((android.content.res.TypedArray) p.thisObject).peekValue((Integer) p.args[0]);
                        if (tv == null || !ids.contains(tv.resourceId)) return;
                    } catch (Throwable t) { return; }
                    Object r = p.getResult();
                    float f = mRecentsIconSize / 100f;
                    if (r instanceof Integer && (Integer) r > 0) p.setResult(Math.round((Integer) r * f));
                    else if (r instanceof Float) p.setResult((Float) r * f);
                }
            };
            XposedBridge.hookAllMethods(android.content.res.TypedArray.class, "getDimensionPixelSize", dimTa);
            XposedBridge.hookAllMethods(android.content.res.TypedArray.class, "getDimensionPixelOffset", dimTa);
            XposedBridge.hookAllMethods(android.content.res.TypedArray.class, "getDimension", dimTa);
            XposedBridge.hookAllMethods(android.content.res.TypedArray.class, "getLayoutDimension", dimTa);
        } catch (Throwable t) {
            XposedBridge.log("[ Obsidian ] LauncherMod.hookRecentsIcons failed: " + t);
        }
    }

    /** Id delle misure da ingrandire, risolti una volta sola con le risorse del launcher. */
    private java.util.Set<Integer> recentsIconDimenIds() {
        if (mRecentsIconDimenIds != null) return mRecentsIconDimenIds;
        try {
            android.app.Application app = it.tugaia56.obsidian.xposed.bridge.AndroidAppHelper.currentApplication();
            if (app == null) return null;
            android.content.res.Resources res = app.getResources();
            java.util.Set<Integer> ids = new java.util.HashSet<>();
            for (String n : RECENTS_ICON_DIMENS) {
                int id = res.getIdentifier(n, "dimen", LAUNCHER);
                if (id != 0) ids.add(id);
            }
            mRecentsIconDimenIds = ids;
        } catch (Throwable ignored) {}
        return mRecentsIconDimenIds;
    }

    /** Tocco sull'indicatore di pagina (la voce "Cerca sul fondo" / Breeno): il Launcher chiede a
     *  IndicatorEntry.Companion.getIndicatorAppLaunchIntent(Context) quale intent lanciare — con
     *  l'opzione attiva lo sostituiamo con l'app scelta. Idea da Oxygen Customizer (2026-09-18),
     *  classe e metodo verificati nel dex reale di OplusLauncher su questo telefono. */
    private void hookPageIndicatorTap(XC_LoadPackage.LoadPackageParam lpparam) {
        try {
            Class<?> companion = lpparam.classLoader.loadClass(
                    "com.android.launcher3.search.IndicatorEntry$Companion");
            hookAllMethods(companion, "getIndicatorAppLaunchIntent", new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam param) {
                    if (!mPageIndicatorTapOn || mPageIndicatorTapPkg == null || mPageIndicatorTapPkg.isEmpty()) return;
                    try {
                        Context ctx = (Context) param.args[0];
                        android.content.Intent i = ctx.getPackageManager().getLaunchIntentForPackage(mPageIndicatorTapPkg);
                        if (i == null) return; // app rimossa: lascia l'azione stock
                        i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK
                                | android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP);
                        param.setResult(i);
                    } catch (Throwable ignored) {}
                }
            });
        } catch (Throwable t) {
            XposedBridge.log("[ Obsidian ] LauncherMod hookPageIndicatorTap failed: " + t);
        }
    }

    private void hookRemoveDockMaxLimit(XC_LoadPackage.LoadPackageParam lpparam) {
        try {
            Class<?> expandConfig = lpparam.classLoader.loadClass(
                    "com.android.launcher3.hotseat.expand.ExpandConfig");
            Class<?> launcherAppState = lpparam.classLoader.loadClass(
                    "com.android.launcher3.LauncherAppState");
            findAndHookMethod(expandConfig, "getHotseatNormalItemsMaxCountBy",
                    boolean.class, boolean.class, new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam param) {
                    if (!mRemoveDockMaxLimit) return;
                    try {
                        int col = 5;
                        Object state = callStaticMethod(launcherAppState, "getInstanceNoCreate");
                        if (state != null) {
                            Object idp = callMethod(state, "getInvariantDeviceProfile");
                            if (idp != null) col = (Integer) callMethod(idp, "getNumColumns");
                        }
                        param.setResult(Math.max(col + 3, 8));
                    } catch (Throwable ignored) {}
                }
            });
        } catch (Throwable t) {
            log("hookRemoveDockMaxLimit failed: " + t);
        }
    }

    // ── Chiudi automaticamente la cartella dopo aver aperto un'app — porting da LuckyTool
    // (EnableAutoCloseFolder.kt), verificato presente su questo device reale via grep sul dex
    // (2026-09-02). AbstractFloatingView.closeOpenViews() è il metodo generico del launcher che
    // chiude popup/overlay aperti; quando il bitmask "type" del chiamante include già
    // TYPE_FOLDER (il caso che scatta aprendo un'app da dentro una cartella) rinforziamo la
    // chiusura cercando a mano la cartella aperta nel DragLayer e chiamando close() su di essa —
    // hookAllMethods invece di un overload esatto perché il 4° parametro non è verificabile a
    // priori (stesso approccio difensivo già usato in hookHideLabels).
    private void hookAutoCloseFolder(XC_LoadPackage.LoadPackageParam lpparam) {
        try {
            Class<?> afv = lpparam.classLoader.loadClass("com.android.launcher3.AbstractFloatingView");
            int typeFolder = getStaticIntField(afv, "TYPE_FOLDER");
            hookAllMethods(afv, "closeOpenViews", new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam param) {
                    if (!mAutoCloseFolder) return;
                    if (param.args.length != 4) return;
                    try {
                        if (!(param.args[1] instanceof Boolean) || !(param.args[2] instanceof Integer)) return;
                        boolean animate = (Boolean) param.args[1];
                        int type = (Integer) param.args[2];
                        if ((type & typeFolder) == 0) return;

                        Object activityContext = param.args[0];
                        Object dragLayerObj = callMethod(activityContext, "getDragLayer");
                        if (!(dragLayerObj instanceof ViewGroup)) return;
                        ViewGroup dragLayer = (ViewGroup) dragLayerObj;
                        for (int i = 0; i < dragLayer.getChildCount(); i++) {
                            View child = dragLayer.getChildAt(i);
                            if (!afv.isInstance(child)) continue;
                            Object isFolderObj = callMethod(child, "isOfType", typeFolder);
                            if (Boolean.TRUE.equals(isFolderObj)) {
                                callMethod(child, "close", animate);
                            }
                        }
                    } catch (Throwable ignored) {}
                }
            });
        } catch (Throwable t) {
            log("hookAutoCloseFolder failed: " + t);
        }
    }

    // ── Nascondi Etichette (Home/Drawer) ────────────────────────────────────
    private void hookHideLabels(XC_LoadPackage.LoadPackageParam lpparam) {
        try {
            Class<?> bubbleTextView = lpparam.classLoader.loadClass("com.android.launcher3.BubbleTextView");
            // hookAllMethods (not findAndHookMethod with a guessed signature) — applyLabel has
            // multiple overloads across OOS versions, same approach OC's ReflectedClass.before() uses.
            hookAllMethods(bubbleTextView, "applyLabel", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    int display = getIntField(param.thisObject, "mDisplay");
                    int drawerDisplay = 1;
                    try {
                        drawerDisplay = getStaticIntField(bubbleTextView, "DISPLAY_ALL_APPS");
                    } catch (Throwable ignored) {}

                    boolean hide = (display == drawerDisplay) ? mHideDrawerLabels : mHideDesktopLabels;
                    if (hide) param.setResult(null);
                }
            });
        } catch (Throwable t) {
            log("hookHideLabels failed: " + t);
        }
    }

    // ── Apri Dettagli App (tieni premuto un'icona in Recenti/Dock) ──────────
    // ColorOS 17 (come OC f979ccf7/88295213): TaskKey e' offuscato (niente getPackageName/userId);
    // si usano Task.getPackageName()/getUserId() e, se mancano, l'Intent dentro la chiave. Le schede
    // dei Recenti si agganciano a OplusTaskHeaderView.setTitle(Task) quando esiste.
    private final java.util.Set<String> mDetailsLogged = new java.util.HashSet<>();

    private void hookOpenAppDetails(XC_LoadPackage.LoadPackageParam lpparam) {
        ClassLoader cl = lpparam.classLoader;
        Class<?> header = it.tugaia56.obsidian.xposed.bridge.XposedHelpers.findClassIfExists(
                "com.oplus.quickstep.views.OplusTaskHeaderView", cl);
        boolean headerHooked = false;
        if (header != null && hasDeclaredMethod(header, "setTitle")) {
            hookAllMethods(header, "setTitle", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (param.args.length == 0) return;
                    try {
                        bindAppDetails(param.args[0],
                                (View) callMethod(param.thisObject, "getTaskIcon"),
                                (View) callMethod(param.thisObject, "getTitleTv"));
                    } catch (Throwable t) {
                        logOnce("recents card", t);
                    }
                }
            });
            headerHooked = true;
        }
        if (!headerHooked) try {
            Class<?> oplusTaskViewImpl = findClass("com.android.quickstep.views.OplusTaskViewImpl", cl);
            hookAllMethods(oplusTaskViewImpl, "setIcon", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    try {
                        Object headerView = callMethod(param.thisObject, "getHeaderView");
                        if (headerView == null) return;
                        bindAppDetails(callMethod(param.thisObject, "getTask"),
                                (View) callMethod(headerView, "getTaskIcon"),
                                (View) callMethod(headerView, "getTitleTv"));
                    } catch (Throwable t) {
                        logOnce("recents card", t);
                    }
                }
            });
        } catch (Throwable t) {
            log("OplusTaskViewImpl not found: " + t);
        }

        try {
            Class<?> dockIconView = findClass("com.oplus.quickstep.dock.DockIconView", cl);
            hookAllMethods(dockIconView, "setIcon", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    try {
                        bindAppDetails(callMethod(param.thisObject, "getTask"), (View) param.thisObject);
                    } catch (Throwable t) {
                        logOnce("dock icon", t);
                    }
                }
            });
        } catch (Throwable t) {
            log("DockIconView not found: " + t);
        }
    }

    private void logOnce(String where, Throwable t) {
        if (mDetailsLogged.add(where)) log("hookOpenAppDetails (" + where + ") failed: " + t);
    }

    private static boolean hasDeclaredMethod(Class<?> c, String name) {
        for (java.lang.reflect.Method m : c.getDeclaredMethods()) if (m.getName().equals(name)) return true;
        return false;
    }

    private void bindAppDetails(Object task, View... views) {
        if (task == null) return;
        Object key = null;
        try { key = getObjectField(task, "key"); } catch (Throwable ignored) {}
        String pkgName = null;
        try { pkgName = (String) callMethod(task, "getPackageName"); } catch (Throwable ignored) {}
        if ((pkgName == null || pkgName.trim().isEmpty()) && key != null) {
            try { pkgName = (String) callMethod(key, "getPackageName"); } catch (Throwable ignored) {}
            if (pkgName == null || pkgName.isEmpty()) {
                Intent intent = findIntentField(key);
                if (intent != null) pkgName = intent.getComponent() != null
                        ? intent.getComponent().getPackageName() : intent.getPackage();
            }
        }
        if (pkgName == null || pkgName.isEmpty()) return;
        int userId = 0;
        try {
            userId = (int) callMethod(task, "getUserId");
        } catch (Throwable ignored) {
            if (key != null) try { userId = getIntField(key, "userId"); } catch (Throwable ignored2) {}
        }
        AppDetailsClickListener listener = new AppDetailsClickListener(pkgName, userId);
        for (View v : views) if (v != null) v.setOnLongClickListener(listener);
    }

    private static Intent findIntentField(Object obj) {
        for (Class<?> c = obj.getClass(); c != null; c = c.getSuperclass()) {
            for (java.lang.reflect.Field f : c.getDeclaredFields()) {
                if (f.getType() == Intent.class) {
                    try {
                        f.setAccessible(true);
                        return (Intent) f.get(obj);
                    } catch (Throwable ignored) {}
                }
            }
        }
        return null;
    }

    private class AppDetailsClickListener implements View.OnLongClickListener {
        final String pkgName;
        final int userId;

        AppDetailsClickListener(String pkgName, int userId) {
            this.pkgName = pkgName;
            this.userId = userId;
        }

        @Override
        public boolean onLongClick(View v) {
            if (!mOpenAppDetails) return false;
            Intent appDetails = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", pkgName, null));
            appDetails.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            appDetails.addFlags(Intent.FLAG_ACTIVITY_MULTIPLE_TASK);
            appDetails.putExtra("userId", userId);
            mContext.startActivity(appDetails);
            return true;
        }
    }

    // ── Disabilita Pagina Recenti Precedente ────────────────────────────────
    private void hookDisablePreviousRecents(XC_LoadPackage.LoadPackageParam lpparam) {
        try {
            Class<?> appFeatureUtils = findClass("com.android.common.util.AppFeatureUtils", lpparam.classLoader);
            hookAllMethods(appFeatureUtils, "isSupportAutoFocusToNextPageInOverviewState", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (mDisablePrevRecents) param.setResult(false);
                }
            });
        } catch (Throwable t) {
            log("hookDisablePreviousRecents failed: " + t);
        }
    }

    // ── Sostituisci Blocco: lo swipe-up-e-tieni in Recenti chiude l'app invece di bloccarla ──
    /**
     * Launcher OnePlus 17.6.5 (OOS 17): nel gesto "torna alla Home" il dato dell'animazione
     * $toHomeAnimRecord a volte e' null e onUpdate va in NullPointerException, chiudendo il launcher
     * (a raffica ColorOS riavvia il telefono). Successo con Nova come Home, anche senza il modulo.
     * Se il dato manca se ne presta uno vuoto per la sola durata del fotogramma: il codice del launcher
     * gestisce gia' "nessuna superficie icona" e "nessun animatore", e l'animazione va avanti.
     * Se non basta, l'errore viene comunque fermato qui (si perde solo quel fotogramma).
     */
    private void hookSwipeHomeCrash(XC_LoadPackage.LoadPackageParam lpparam) {
        try {
            Class<?> update = findClass("com.android.launcher3.anim.engine.creator.SwipeToHomeAnimCreator$Companion$buildSpringAnimation$7",
                    lpparam.classLoader);
            hookAllMethods(update, "onUpdate", new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam p) {
                    try {
                        if (getObjectField(p.thisObject, RECORD) != null) return;
                        Object empty = emptyRecord(p.thisObject.getClass());
                        if (empty == null) return;
                        setObjectField(p.thisObject, RECORD, empty);
                        p.setObjectExtra("lent", Boolean.TRUE);
                        noteSwipeFix("missing animation record replaced");
                    } catch (Throwable ignored) {}
                }

                @Override protected void afterHookedMethod(MethodHookParam p) {
                    if (p.getObjectExtra("lent") != null) {
                        try {
                            setObjectField(p.thisObject, RECORD, null);
                        } catch (Throwable ignored) {}
                    }
                    if (p.getThrowable() instanceof NullPointerException) {
                        noteSwipeFix("crash stopped: " + p.getThrowable().getMessage());
                        p.setResult(null);
                    }
                }
            });
        } catch (Throwable t) {
            log("swipe-home fix not installed: " + t);
        }
    }

    private static final String RECORD = "$toHomeAnimRecord";
    private static Object sEmptyRecord;
    private long mSwipeFixNoted;

    private static Object emptyRecord(Class<?> update) {
        if (sEmptyRecord != null) return sEmptyRecord;
        try {
            java.lang.reflect.Field field = update.getDeclaredField(RECORD);
            Class<?> record = field.getType();
            java.lang.reflect.Field slot = record.getDeclaredField("iconLayerSlot");
            slot.setAccessible(true);
            Class<?> unsafeClass = Class.forName("sun.misc.Unsafe");
            java.lang.reflect.Field one = unsafeClass.getDeclaredField("theUnsafe");
            one.setAccessible(true);
            java.lang.reflect.Method allocate = unsafeClass.getMethod("allocateInstance", Class.class);
            Object empty = allocate.invoke(one.get(null), record);   // senza costruttore: tutti i campi null
            slot.set(empty, allocate.invoke(one.get(null), slot.getType()));
            sEmptyRecord = empty;
        } catch (Throwable t) {
            XposedBridge.log("[ Obsidian ] LauncherMod: no empty record: " + t);
        }
        return sEmptyRecord;
    }

    /** Una riga nel log per ogni episodio, non una per fotogramma. */
    private void noteSwipeFix(String what) {
        long now = android.os.SystemClock.uptimeMillis();
        if (now - mSwipeFixNoted < 2000) return;
        mSwipeFixNoted = now;
        XposedBridge.log("[ Obsidian ] LauncherMod swipe-home: " + what);
    }

    private void hookReplaceLock(XC_LoadPackage.LoadPackageParam lpparam) {
        ClassLoader cl = lpparam.classLoader;

        try {
            Class<?> stackTouchCtrl = findClass(
                    "com.android.quickstep.uioverrides.touchcontrollers.OplusStackTaskViewTouchCtrl", cl);
            hookAllMethods(stackTouchCtrl, "onDragEnd", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (!mReplaceLock) return;
                    try {
                        Object recentsView = getObjectField(param.thisObject, "mRecentsView");
                        Object orientationHandler = callMethod(recentsView, "getPagedOrientationHandler");
                        int rotation = (int) callMethod(orientationHandler, "getRotation");
                        float displacement = (float) getObjectField(param.thisObject, "mDisplacement");
                        boolean isRtl = (boolean) getObjectField(param.thisObject, "mIsRtl");

                        boolean shouldKill;
                        if (rotation == 1) {
                            shouldKill = isRtl ? (displacement > 100.0f) : (displacement < -100.0f);
                        } else if (rotation == 3) {
                            shouldKill = isRtl ? (displacement < -100.0f) : (displacement > 100.0f);
                        } else {
                            shouldKill = (displacement > 200.0f);
                        }
                        if (!shouldKill) return;

                        param.setResult(null);
                        Object taskView = getObjectField(param.thisObject, "mTaskBeingDragged");
                        if (taskView == null) return;
                        Object task = callMethod(taskView, "getTask");
                        if (task == null) return;
                        killTaskPackage(taskView, task);
                    } catch (Throwable t) {
                        log("hookReplaceLock (stack onDragEnd) failed: " + t);
                    }
                }
            });
        } catch (Throwable t) {
            log("OplusStackTaskViewTouchCtrl not found: " + t);
        }

        try {
            Class<?> taskViewTouchCtrl = findClass(
                    "com.android.quickstep.uioverrides.touchcontrollers.OplusTaskViewTouchControllerImpl", cl);
            hookAllMethods(taskViewTouchCtrl, "onDragEnd", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (!mReplaceLock) return;
                    try {
                        Object taskBeingDragged = getObjectField(param.thisObject, "mTaskBeingDragged");
                        setAdditionalInstanceField(taskBeingDragged, "mShouldKill", true);
                    } catch (Throwable t) {
                        log("hookReplaceLock (task onDragEnd) failed: " + t);
                    }
                }
            });
        } catch (Throwable t) {
            log("OplusTaskViewTouchControllerImpl not found: " + t);
        }

        // ColorOS 17 (come OC 1003e330): OplusTaskViewTouchControllerImpl non c'e' piu'; onDragEnd(float)
        // sta in una classe (anche offuscata) sopra TaskViewTouchController: la si cerca alla prima istanza.
        try {
            Class<?> tvtc = it.tugaia56.obsidian.xposed.bridge.XposedHelpers.findClassIfExists(
                    "com.android.launcher3.uioverrides.touchcontrollers.TaskViewTouchController", cl);
            if (tvtc != null) hookAllConstructors(tvtc, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (mDragEndHooked) return;
                    java.lang.reflect.Method onDragEnd = findDragEnd(param.thisObject.getClass());
                    if (onDragEnd == null) {
                        log("TaskViewTouchController: onDragEnd(float) not found");
                        return;
                    }
                    mDragEndHooked = true;
                    XposedBridge.hookMethod(onDragEnd, new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam mp) {
                            if (!mReplaceLock) return;
                            try {
                                Object tv = getObjectField(mp.thisObject, "mTaskBeingDragged");
                                if (tv != null) setAdditionalInstanceField(tv, "mShouldKill", true);
                            } catch (Throwable ignored) {}
                        }

                        @Override
                        protected void afterHookedMethod(MethodHookParam mp) {
                            try {
                                Object tv = getObjectField(mp.thisObject, "mTaskBeingDragged");
                                if (tv != null) it.tugaia56.obsidian.xposed.bridge.XposedHelpers
                                        .removeAdditionalInstanceField(tv, "mShouldKill");
                            } catch (Throwable ignored) {}
                        }
                    });
                    log("TaskViewTouchController: hooked " + onDragEnd);
                }
            });
        } catch (Throwable t) {
            log("TaskViewTouchController hook failed: " + t);
        }
        XC_MethodHook killHook = new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                if (!mReplaceLock) return;
                try {
                    Object taskView = param.args[0];
                    boolean shouldKill = false;
                    try {
                        shouldKill = (boolean) getAdditionalInstanceField(taskView, "mShouldKill");
                    } catch (Throwable ignored) {}
                    // ColorOS 17.0.1: lo swipe puo' passare da altre classi, ma sempre da un onDragEnd
                    if (!shouldKill) shouldKill = calledFromDragEnd();
                    if (!shouldKill) return;
                    param.setResult(null);
                    Object task = callMethod(taskView, "getTask");
                    if (task == null) return;
                    killTaskPackage(taskView, task);
                } catch (Throwable t) {
                    log("hookReplaceLock (lock manager) failed: " + t);
                }
            }
        };
        try {
            Class<?> lockManager = it.tugaia56.obsidian.xposed.bridge.XposedHelpers.findClassIfExists(
                    "com.oplus.quickstep.applock.OplusLockManager", cl);
            if (lockManager != null) {
                hookAllMethods(lockManager, "unLockForPullDown", killHook);
                hookAllMethods(lockManager, "lockForPullDown", killHook);
            } else {
                // ColorOS 17.0.1 (OC fb484fe8): la classe e' offuscata e i due metodi sono
                // statici, void, con la scheda (una View) come unico argomento
                int hooked = 0;
                for (java.lang.reflect.Method m : findPullDownLockMethods(cl)) {
                    XposedBridge.hookMethod(m, killHook);
                    hooked++;
                }
                log("lock manager offuscato: " + hooked + " metodi agganciati");
            }
        } catch (Throwable t) {
            log("OplusLockManager not found: " + t);
        }
    }

    private volatile boolean mDragEndHooked = false;

    private static boolean calledFromDragEnd() {
        for (StackTraceElement e : Thread.currentThread().getStackTrace()) {
            if ("onDragEnd".equals(e.getMethodName())) return true;
        }
        return false;
    }

    /** La classe offuscata del blocco app e' quella che restituisce un IAppLockDataHandler. */
    private static java.util.List<java.lang.reflect.Method> findPullDownLockMethods(ClassLoader cl) {
        java.util.List<java.lang.reflect.Method> found = new ArrayList<>();
        for (char c = 'a'; c <= 'z'; c++) {
            Class<?> cls = it.tugaia56.obsidian.xposed.bridge.XposedHelpers.findClassIfExists(
                    "com.oplus.quickstep.applock." + c, cl);
            if (cls == null) continue;
            boolean isLockManager = false;
            for (java.lang.reflect.Method m : cls.getDeclaredMethods()) {
                if ("IAppLockDataHandler".equals(m.getReturnType().getSimpleName())) {
                    isLockManager = true;
                    break;
                }
            }
            if (!isLockManager) continue;
            for (java.lang.reflect.Method m : cls.getDeclaredMethods()) {
                Class<?>[] types = m.getParameterTypes();
                if (java.lang.reflect.Modifier.isStatic(m.getModifiers())
                        && m.getReturnType() == void.class
                        && types.length == 1 && View.class.isAssignableFrom(types[0])) {
                    found.add(m);
                }
            }
            break;
        }
        return found;
    }

    private static java.lang.reflect.Method findDragEnd(Class<?> cls) {
        for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
            try {
                return c.getDeclaredMethod("onDragEnd", float.class);
            } catch (NoSuchMethodException ignored) {}
        }
        return null;
    }

    private void killTaskPackage(Object taskView, Object task) {
        String packageName;
        try {
            packageName = (String) callMethod(task, "getPackageName");
        } catch (Throwable t) {
            log("killTaskPackage: getPackageName failed: " + t);
            return;
        }

        try {
            int accessibilityCloseId = mContext.getResources()
                    .getIdentifier("accessibility_close", "string", LAUNCHER);
            callMethod(taskView, "performAccessibilityAction", accessibilityCloseId, null);
        } catch (Throwable t) {
            log("killTaskPackage: dismiss card failed: " + t);
        }
        Toast.makeText(mContext, "App Killed", Toast.LENGTH_SHORT).show();

        // Actual kill happens off the touch-handling thread — forceStopPackageAsUser needs
        // FORCE_STOP_PACKAGES, which this launcher's priv-app whitelist doesn't grant on every
        // ROM (confirmed via SecurityException on this device); su fallback covers that case.
        final String pkg = packageName;
        new Thread(() -> forceStopPackage(pkg)).start();
    }

    private void forceStopPackage(String packageName) {
        try {
            callMethod(mContext.getSystemService(Context.ACTIVITY_SERVICE),
                    "forceStopPackageAsUser",
                    packageName,
                    callMethod(Process.myUserHandle(), "getIdentifier"));
            return;
        } catch (Throwable ignored) {
            // Expected when the launcher doesn't hold FORCE_STOP_PACKAGES — fall through to su.
        }
        try {
            java.lang.Process p = Runtime.getRuntime().exec(new String[]{"su", "-c", "am force-stop " + packageName});
            p.waitFor();
        } catch (Throwable t) {
            log("forceStopPackage: su fallback failed: " + t);
        }
    }

    // ── Rimuovi Impaginazione (Home + Cartelle, stesso hook per entrambe come in OC) ──────
    private void hookRemovePagination(XC_LoadPackage.LoadPackageParam lpparam) {
        XC_MethodHook pageIndicatorHook = new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                if (!mRemoveHomePagination && !mRemoveFolderPagination) return;
                View v = (View) param.thisObject;
                if (v.getParent() == null) return;
                String parentClass = v.getParent().getClass().getCanonicalName();
                if (parentClass == null) return;
                if (parentClass.equals("com.android.launcher3.OplusDragLayer")) {
                    if (mRemoveHomePagination) {
                        v.setVisibility(View.GONE);
                        param.setResult(null);
                    }
                } else if (parentClass.equals("android.widget.FrameLayout")) {
                    if (mRemoveFolderPagination) {
                        v.setVisibility(View.GONE);
                        param.setResult(null);
                    }
                }
            }
        };
        try {
            Class<?> pageIndicator = findClass("com.android.launcher.pageindicators.OplusPageIndicator", lpparam.classLoader);
            hookAllMethods(pageIndicator, "dispatchDraw", pageIndicatorHook);
            hookAllMethods(pageIndicator, "onDraw", pageIndicatorHook);
        } catch (Throwable t) {
            log("OplusPageIndicator not found: " + t);
        }

        try {
            Class<?> touchHelper = findClass("com.android.launcher.pageindicators.PageIndicatorTouchHelper", lpparam.classLoader);
            hookAllMethods(touchHelper, "dispatchTouchEvent", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (mRemoveHomePagination) param.setResult(false);
                }
            });
        } catch (Throwable t) {
            log("PageIndicatorTouchHelper not found: " + t);
        }
    }

    // ── Nascondi Scroller (barra a lettere del Drawer) ──────────────────────
    private void hookHideScroller(XC_LoadPackage.LoadPackageParam lpparam) {
        // Class name changed across OOS versions — try both, whichever exists on this ROM.
        String[] candidates = {
                "com.android.launcher3.allapps.OplusFastScrollLayout", // OOS 14-15
                "com.android.launcher3.allapps.LetterIndexFastScrollHelper" // OOS 13
        };
        for (String className : candidates) {
            try {
                Class<?> fastScrollClass = findClass(className, lpparam.classLoader);
                hookAllConstructors(fastScrollClass, new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        try {
                            if (className.endsWith("LetterIndexFastScrollHelper")) {
                                mFastScrollView = (View) getObjectField(param.thisObject, "mFastScroll");
                            } else {
                                mFastScrollView = (View) param.thisObject;
                            }
                            updateFastScroll();
                        } catch (Throwable t) {
                            log("hookHideScroller construction failed: " + t);
                        }
                    }
                });
                return; // found one candidate, no need to try the other
            } catch (Throwable ignored) {
                // try next candidate
            }
        }
        log("No fast-scroll class found on this ROM — Nascondi Scroller has no effect here");
    }

    private void updateFastScroll() {
        if (mFastScrollView == null) return;
        mFastScrollView.setVisibility(mHideScroller ? View.GONE : View.VISIBLE);
    }

    // ── Comportamento Personalizzato Swipe Destro (pannello Discover/Shelf) ─────────────────
    private void hookSwipeRightBehavior(XC_LoadPackage.LoadPackageParam lpparam) {
        try {
            Class<?> overlayProxy = findClass("com.android.overlay.OverlayProxy", lpparam.classLoader);
            hookAllMethods(overlayProxy, "getAssistScreenType", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (mCustomShelfBehavior) param.setResult(mShelfBehavior);
                }
            });
            hookAllMethods(overlayProxy, "setAssistScreenType", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (mCustomShelfBehavior) param.args[0] = mShelfBehavior;
                }
            });
        } catch (Throwable t) {
            log("OverlayProxy not found: " + t);
        }

        try {
            Class<?> featureOption = findClass("com.android.common.config.FeatureOption", lpparam.classLoader);
            hookAllMethods(featureOption, "getSShelfAssistantEnable", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (mCustomShelfBehavior) param.setResult(mShelfBehavior == 0);
                }
            });
            hookAllMethods(featureOption, "updateSupportShelfAssistant", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (!mCustomShelfBehavior) return;
                    try {
                        if (param.thisObject != null) {
                            setBooleanField(param.thisObject, "sShelfAssistantEnable", mShelfBehavior == 0);
                        } else {
                            // Some OOS versions expose a static overload of this method.
                            setStaticBooleanField(featureOption, "sShelfAssistantEnable", mShelfBehavior == 0);
                        }
                    } catch (Throwable t) {
                        log("hookSwipeRightBehavior (updateSupportShelfAssistant) failed: " + t);
                    }
                }
            });
        } catch (Throwable t) {
            log("FeatureOption not found: " + t);
        }
    }

    // ── Sfondo Dock (solo/pieno o "Materiale"/sfocato, richiede OOS con blur di sistema) ────
    private void hookDockBackground(XC_LoadPackage.LoadPackageParam lpparam) {
        if (Build.VERSION.SDK_INT < 35) return; // stesso limite di OC — il blur di sistema serve Android 15+
        ClassLoader cl = lpparam.classLoader;

        try {
            Class<?> oplusHotseat = findClass("com.android.launcher3.OplusHotseat", cl);

            hookAllMethods(oplusHotseat, "init", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    try {
                        if (mDockBackground) {
                            callMethod(param.thisObject, "setDockerBackground");
                        } else if (mDockBackgroundMaterial) {
                            initDockBlurBackground(param.thisObject);
                        }
                    } catch (Throwable t) {
                        log("hookDockBackground (init) failed: " + t);
                    }
                }
            });

            hookAllMethods(oplusHotseat, "onAttachedToWindow", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    try {
                        ViewGroup oplusHotseatView = (ViewGroup) param.thisObject;
                        oplusHotseatView.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
                            @Override
                            public boolean onPreDraw() {
                                oplusHotseatView.getViewTreeObserver().removeOnPreDrawListener(this);
                                if (mDockBackgroundMaterial) {
                                    try {
                                        initDockBlurBackground(oplusHotseatView);
                                    } catch (Throwable t) {
                                        log("initDockBlurBackground (onAttachedToWindow) failed: " + t);
                                    }
                                }
                                return true;
                            }
                        });
                    } catch (Throwable t) {
                        log("hookDockBackground (onAttachedToWindow) failed: " + t);
                    }
                }
            });

            hookAllMethods(oplusHotseat, "onDraw", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    try {
                        if (mDockBackground) {
                            callMethod(param.thisObject, "setDockerBackground");
                        } else if (!mDockBackgroundMaterial) {
                            View shortcutsAndWidgets = (View) getObjectField(param.thisObject, "mShortcutsAndWidgets");
                            if (shortcutsAndWidgets.getBackground() != null) {
                                shortcutsAndWidgets.setBackground(null);
                            }
                        }
                    } catch (Throwable t) {
                        log("hookDockBackground (onDraw) failed: " + t);
                    }
                }
            });
        } catch (Throwable t) {
            XposedBridge.log("[ Obsidian - LauncherMod ] OplusHotseat not found: " + t);
        }
    }

    private void initDockBlurBackground(Object oplusHotseat) {
        try {
            View shortcutsAndWidgets = (View) getObjectField(oplusHotseat, "mShortcutsAndWidgets");
            Context context = ((View) oplusHotseat).getContext();
            ClassLoader cl = oplusHotseat.getClass().getClassLoader();
            Class<?> blurPropsClass = findClass(
                    "com.android.launcher3.uioverrides.states.blurdrawable.OplusBlurProperties", cl);
            Object blurColorParams = callStaticMethod(blurPropsClass, "getBlurColorParams", context);
            Object blendMode = callMethod(blurColorParams, "getBlendMode");
            Object blendColor = callMethod(blurColorParams, "getBlendColor");
            Object mixColor = callMethod(blurColorParams, "getMixColor");

            if (mBlurProp == null) {
                Object prepared = callStaticMethod(blurPropsClass, "prepareBlur",
                        shortcutsAndWidgets, context, true, true, 3);
                if (prepared == null) return;
                callMethod(prepared, "setBlurCornerRadius", dp2px(mContext, mDockBackgroundRadius), false);
                callMethod(prepared, "setBlurParams", mDockBackgroundBlurAmount, blendMode, blendColor, mixColor);
                mBlurProp = prepared;
                return;
            }

            Class<?> layerBlurDrawableClass = findClass(
                    "com.android.launcher3.uioverrides.states.blurdrawable.LayerBlurDrawable", cl);
            if (!layerBlurDrawableClass.isInstance(shortcutsAndWidgets.getBackground())) {
                callMethod(mBlurProp, "setBlurBgToView", shortcutsAndWidgets);
            }
            callMethod(mBlurProp, "setBlurCornerRadius", dp2px(mContext, mDockBackgroundRadius), false);
            callMethod(mBlurProp, "setBlurParams", mDockBackgroundBlurAmount, blendMode, blendColor, mixColor);
        } catch (Throwable t) {
            log("initDockBlurBackground failed: " + t);
        }
    }

    /** Colonne del cassetto. Su ColorOS 17 la classe AllAppsParam e i nomi dei metodi sono offuscati: si trova
     *  dal tipo di DeviceProfile.mAllAppsParam, e si agganciano i metodi "numero colonne" (int, senza
     *  argomenti o con il solo ActivityContext), come fa OC. */
    private void hookAllAppsColumns(ClassLoader cl) {
        try {
            Class<?> param = null;
            try {
                param = findClass("com.android.launcher.layoutparam.AllAppsParam", cl);
            } catch (Throwable ignored) {}
            if (param == null) {
                param = findClass("com.android.launcher3.DeviceProfile", cl).getDeclaredField("mAllAppsParam").getType();
            }
            XC_MethodHook columns = new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam p) {
                    if (mRearrangeDrawer) p.setResult(mDrawerColumns);
                }
            };
            List<java.lang.reflect.Method> found = new ArrayList<>();
            for (java.lang.reflect.Method method : param.getDeclaredMethods()) {
                if (method.getName().equals("getNumAllAppsColumns")) found.add(method);
            }
            if (found.isEmpty()) {
                for (java.lang.reflect.Method method : param.getDeclaredMethods()) {
                    if (method.getReturnType() != int.class || java.lang.reflect.Modifier.isStatic(method.getModifiers())) continue;
                    Class<?>[] types = method.getParameterTypes();
                    if (types.length == 0 || (types.length == 1
                            && types[0].getName().equals("com.android.launcher3.views.ActivityContext"))) {
                        found.add(method);
                    }
                }
            }
            // un nome solo per metodo: hookAllMethods aggancia gia' tutti gli omonimi
            java.util.Set<String> names = new java.util.LinkedHashSet<>();
            for (java.lang.reflect.Method method : found) names.add(method.getName());
            for (String name : names) hookAllMethods(param, name, columns);
            if (names.isEmpty()) log("AllApps columns: no method found in " + param.getName());
        } catch (Throwable t) {
            log("AllApps columns hook failed: " + t);
        }
    }

    // ── Riordina Layout Drawer (colonne del cassetto app) + Cartelle (colonne/righe/anteprima) ──
    private void hookDrawerColumns(XC_LoadPackage.LoadPackageParam lpparam) {
        ClassLoader cl = lpparam.classLoader;

        try {
            Class<?> gridOption = findClass("com.android.launcher3.InvariantDeviceProfile$GridOption", cl);
            hookAllConstructors(gridOption, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    try {
                        if (mRearrangeDrawer) setIntField(param.thisObject, "numAllAppsColumns", mDrawerColumns);
                    } catch (Throwable t) {
                        log("hookDrawerColumns (GridOption) failed: " + t);
                    }
                    try {
                        if (mRearrangeFolder) {
                            setIntField(param.thisObject, "numFolderColumns", mFolderColumns);
                            setIntField(param.thisObject, "numFolderRows", mFolderRows);
                        }
                        if (mFolderPreview && mFolderColumns > 3) {
                            setIntField(param.thisObject, "numFolderPreview", mFolderColumns);
                        }
                    } catch (Throwable t) {
                        log("hookFolderLayout (GridOption) failed: " + t);
                    }
                }
            });
        } catch (Throwable t) {
            log("InvariantDeviceProfile$GridOption not found: " + t);
        }

        hookAllAppsColumns(cl);

        // Anteprima cartella (icona chiusa) — mostra righe/colonne piene invece della miniatura
        // 2x2 di default, solo per le cartelle con un singolo item 1x1.
        try {
            Class<?> folderInfo = findClass("com.android.launcher3.model.data.FolderInfo", cl);
            hookAllMethods(folderInfo, "getPreviewRow", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    try {
                        if (!mFolderPreview) return;
                        int spanX = getIntField(param.thisObject, "spanX");
                        int spanY = getIntField(param.thisObject, "spanY");
                        if (spanX == 1 && spanY == 1) param.setResult(mFolderRows);
                    } catch (Throwable t) {
                        log("hookFolderLayout (getPreviewRow) failed: " + t);
                    }
                }
            });
            hookAllMethods(folderInfo, "getPreviewColumn", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    try {
                        if (!mFolderPreview) return;
                        int spanX = getIntField(param.thisObject, "spanX");
                        int spanY = getIntField(param.thisObject, "spanY");
                        if (spanX == 1 && spanY == 1) param.setResult(mFolderColumns);
                    } catch (Throwable t) {
                        log("hookFolderLayout (getPreviewColumn) failed: " + t);
                    }
                }
            });
        } catch (Throwable t) {
            log("FolderInfo not found: " + t);
        }
    }

    // ── Disposizione Home (colonne/righe griglia) — sblocca il selettore nativo OOS ──────────
    // Diverso dagli altri: non forza direttamente una griglia, allarga la lista di opzioni che
    // il menu nativo "Disposizione griglia" della Home offre — l'utente sceglie lì il valore
    // finale, dentro il nuovo intervallo Min..mMaxColumns/mMaxRows.
    private void hookHomeLayout(XC_LoadPackage.LoadPackageParam lpparam) {
        ClassLoader cl = lpparam.classLoader;
        final int MIN_COLS = 3;
        final int MIN_ROWS = 4;

        try {
            Class<?> uiConfig = findClass("com.android.launcher.UiConfig", cl);

            hookAllMethods(uiConfig, "isSupportLayout", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (mRearrangeHome) param.setResult(true);
                }
            });

            if (Build.VERSION.SDK_INT >= 36) { // OOS16
                hookAllMethods(uiConfig, "getSupportLayout", new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        try {
                            if (!mRearrangeHome) return;
                            ArrayList<Pair<Integer, Pair<Integer, Integer>>> list = new ArrayList<>();
                            for (int col = MIN_COLS; col <= mMaxColumns; col++) {
                                for (int row = MIN_ROWS; row <= mMaxRows; row++) {
                                    list.add(Pair.create(col, Pair.create(row, row)));
                                }
                            }
                            param.setResult(list);
                        } catch (Throwable t) {
                            log("hookHomeLayout (getSupportLayout) failed: " + t);
                        }
                    }
                });
            }
        } catch (Throwable t) {
            log("UiConfig not found: " + t);
        }

        try {
            Class<?> toggleBarLayoutAdapter = findClass(
                    "com.android.launcher.togglebar.adapter.ToggleBarLayoutAdapter", cl);
            hookAllMethods(toggleBarLayoutAdapter, "initToggleBarLayoutConfigs", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    try {
                        if (!mRearrangeHome) return;
                        int[] minMaxRows = (int[]) getObjectField(param.thisObject, "MIN_MAX_ROW");
                        int[] minMaxColumns = (int[]) getObjectField(param.thisObject, "MIN_MAX_COLUMN");
                        minMaxRows[1] = mMaxRows;
                        minMaxColumns[1] = mMaxColumns;
                        setObjectField(param.thisObject, "MIN_MAX_ROW", minMaxRows);
                        setObjectField(param.thisObject, "MIN_MAX_COLUMN", minMaxColumns);
                    } catch (Throwable t) {
                        log("hookHomeLayout (initToggleBarLayoutConfigs) failed: " + t);
                    }
                }
            });
        } catch (Throwable t) {
            log("ToggleBarLayoutAdapter not found: " + t);
        }
    }

    @Override
    public boolean listensTo(String packageName) {
        return LAUNCHER.equals(packageName);
    }
}
