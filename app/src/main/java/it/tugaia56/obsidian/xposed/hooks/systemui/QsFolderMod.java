package it.tugaia56.obsidian.xposed.hooks.systemui;

import static it.tugaia56.obsidian.xposed.XPrefs.Xprefs;

import android.app.Dialog;
import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.ColorStateList;
import android.content.res.Resources;
import android.database.ContentObserver;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ImageSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

import it.tugaia56.obsidian.BuildConfig;
import it.tugaia56.obsidian.R;
import it.tugaia56.obsidian.utils.Constants;
import it.tugaia56.obsidian.utils.EmojiDrawable;
import it.tugaia56.obsidian.utils.QsFolderIcons;
import it.tugaia56.obsidian.utils.QsFolders;
import it.tugaia56.obsidian.xposed.ResourceManager;
import it.tugaia56.obsidian.xposed.XposedMods;
import it.tugaia56.obsidian.xposed.bridge.XC_LoadPackage;
import it.tugaia56.obsidian.xposed.bridge.XC_MethodHook;
import it.tugaia56.obsidian.xposed.bridge.XposedBridge;
import it.tugaia56.obsidian.xposed.bridge.XposedHelpers;
import it.tugaia56.obsidian.xposed.utils.AccentUtil;

/**
 * Cartelle della tendina: il tocco su un riquadro "cartella" di Oxydian apre una finestrella con i riquadri scelti.
 * I riquadri dentro sono quelli veri di SystemUI (creati dalla sua fabbrica), quindi stato e azione sono gli stessi.
 */
public class QsFolderMod extends XposedMods {

    private static final int TYPE_STATUS_BAR_SUB_PANEL = 2017;
    private static final String SERVICE = "it.tugaia56.obsidian.tiles.FolderTileService$";
    private static final String[] NUMBERS = {"One", "Two", "Three", "Four", "Five", "Six", "Seven", "Eight"};
    private static final String[] LIST_KEYS = {"oplus_sysui_qs_tiles", "sysui_qs_tiles"};
    private static final String HIDDEN_KEY = "oxydian_qs_hidden";

    private final Handler mMain = new Handler(Looper.getMainLooper());
    private volatile Object mFactory;
    private Dialog mDialog;
    /** Tendina "separata" di OxygenOS: tiene lei posto e pagina di ogni riquadro, l'elenco nelle impostazioni non basta. */
    private volatile Object mSeparate;
    private ClassLoader mLoader;
    private boolean mHasSeparateLayout;
    /** Android puro recente: l'elenco vero sta in SystemUI, quello scritto nelle impostazioni da fuori viene cancellato. */
    private volatile Object mCurrent;
    private boolean mHasInteractor;
    private final Map<String, Object> mEmojiIcons = new ConcurrentHashMap<>();
    private final Map<String, CharSequence> mIconLabels = new ConcurrentHashMap<>();

    public QsFolderMod(Context context) { super(context); }

    private final Runnable mArrange = this::arrange;

    @Override public void updatePrefs(String... key) {
        if (key.length == 0 || key[0].startsWith("qs_folder")) arrangeSoon();
        if (key.length == 0 || key[0].startsWith("qs_folder") || key[0].startsWith("qs_tile_border")) {
            mMain.post(() -> {
                mMediaVersion++;
                for (View panel : mMediaPanels.keySet()) panel.invalidate();
            });
        }
    }

    private void arrangeSoon() {
        mMain.removeCallbacks(mArrange);
        mMain.postDelayed(mArrange, 1500);
    }

    @Override
    public boolean listensTo(String packageName) {
        return Constants.Packages.SYSTEM_UI.equals(packageName);
    }

    private static void note(String text) {
        XposedBridge.log("[ Obsidian ] QsFolderMod: " + text);
    }

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lp) throws Throwable {
        if (!listensTo(lp.packageName)) return;
        int ok = 0;
        for (String name : new String[]{"com.android.systemui.qs.tileimpl.QSFactoryImpl", "com.oplus.systemui.qs.tileimpl.OplusQSFactoryImpl"}) {
            Class<?> factory = XposedHelpers.findClassIfExists(name, lp.classLoader);
            if (factory == null) continue;
            ok += XposedBridge.hookAllMethods(factory, "createTile", new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam p) {
                    // la fabbrica di OnePlus avvolge quella di Android: quella esterna vince
                    if (p.getResult() != null && (mFactory == null || p.thisObject.getClass().getName().contains("Oplus"))) mFactory = p.thisObject;
                }
            }).size();
        }
        Class<?> custom = XposedHelpers.findClass("com.android.systemui.qs.external.CustomTile", lp.classLoader);
        ok += XposedBridge.hookAllMethods(custom, "handleClick", new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam p) {
                try {
                    ComponentName component = (ComponentName) XposedHelpers.getObjectField(p.thisObject, "mComponent");
                    if (!BuildConfig.APPLICATION_ID.equals(component.getPackageName()) || !component.getClassName().startsWith(SERVICE)) return;
                    String which = component.getClassName().substring(SERVICE.length());
                    for (int i = 0; i < NUMBERS.length; i++) {
                        if (!NUMBERS[i].equals(which)) continue;
                        final int index = i + 1;
                        final Context context = (Context) XposedHelpers.getObjectField(p.thisObject, "mContext");
                        mMain.post(() -> {
                            try {
                                show(context, index);
                            } catch (Throwable t) {
                                note("show: " + t);
                            }
                        });
                        p.setResult(null);
                    }
                } catch (Throwable t) {
                    note("click: " + t);
                }
            }
        }).size();
        Class<?> drawableIcon = XposedHelpers.findClass("com.android.systemui.qs.tileimpl.QSTileImpl$DrawableIcon", lp.classLoader);
        ok += XposedBridge.hookAllMethods(custom, "handleUpdateState", new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam p) {
                try {
                    int index = folderIndex(p.thisObject);
                    if (index == 0 || Xprefs == null) return;
                    if (Xprefs.getBoolean(QsFolders.BIG_ICONS_KEY, false) && isBig(folderSpec(index))) {
                        CharSequence label = iconLabel(Xprefs.getString(QsFolders.tilesKey(index), ""));
                        if (label != null) XposedHelpers.setObjectField(p.args[0], "label", label);
                    }
                    String icon = Xprefs.getString(QsFolders.iconKey(index), "");
                    if (!icon.startsWith(QsFolders.EMOJI)) return;
                    // la stessa icona finche' l'emoji non cambia, altrimenti la tendina la ridisegna di continuo
                    Object ready = mEmojiIcons.get(icon);
                    if (ready == null) {
                        ready = XposedHelpers.newInstance(drawableIcon, new EmojiDrawable(icon.substring(QsFolders.EMOJI.length()),
                                Math.round(24 * mContext.getResources().getDisplayMetrics().density)));
                        mEmojiIcons.put(icon, ready);
                    }
                    XposedHelpers.setObjectField(p.args[0], "icon", ready);
                    XposedHelpers.setObjectField(p.args[0], "iconSupplier", null);
                } catch (Throwable t) {
                    note("look: " + t);
                }
            }
        }).size();
        note(ok + " hooks installed");
        mLoader = lp.classLoader;
        Class<?> switcher = XposedHelpers.findClassIfExists(
                "com.oplus.systemui.plugins.qs.customize.viewmodel.interactor.TileConfigRepoSwitcher", lp.classLoader);
        mHasSeparateLayout = switcher != null;
        if (switcher != null) {
            XposedBridge.hookAllConstructors(switcher, new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam p) {
                    mSeparate = p.thisObject;
                    note("separate tile layout found");
                    arrangeSoon();
                }
            });
        }
        Class<?> current = switcher != null ? null : XposedHelpers.findClassIfExists(
                "com.android.systemui.qs.pipeline.domain.interactor.CurrentTilesInteractorImpl", lp.classLoader);
        mHasInteractor = current != null;
        if (current != null) {
            XposedBridge.hookAllConstructors(current, new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam p) {
                    mCurrent = p.thisObject;
                    note("tile list found");
                    arrangeSoon();
                }
            });
        }
        listenForAdd();
        watchMediaPanel(lp.classLoader);
        // anche la matita cambia l'elenco: una cartella aggiunta o tolta si porta dietro i suoi riquadri
        ContentObserver observer = new ContentObserver(mMain) {
            @Override public void onChange(boolean selfChange) {
                arrangeSoon();
            }
        };
        for (String key : LIST_KEYS) {
            mContext.getContentResolver().registerContentObserver(Settings.Secure.getUriFor(key), false, observer);
        }
        arrangeSoon();
    }

    /** Il tasto "Aggiungi alla tendina" del modulo: OxygenOS non da' retta alla richiesta di Android, si scrive l'elenco. */
    private void listenForAdd() {
        mContext.registerReceiver(new BroadcastReceiver() {
            @Override public void onReceive(Context context, Intent intent) {
                int index = intent.getIntExtra(QsFolders.EXTRA_INDEX, 0);
                if (index < 1 || index > QsFolders.COUNT) return;
                try {
                    int result = addTile(context.getContentResolver(), index);
                    if (isOrderedBroadcast()) setResultCode(result);
                } catch (Throwable t) {
                    note("add: " + t);
                }
            }
        }, new IntentFilter(QsFolders.ACTION_ADD), BuildConfig.APPLICATION_ID + ".permission.QS_FOLDER", null,
                Context.RECEIVER_EXPORTED);
    }

    /** L'elenco dei riquadri in uso: quello di OnePlus se c'e', altrimenti quello di Android. */
    private static String listKey(ContentResolver resolver) {
        String own = Settings.Secure.getString(resolver, LIST_KEYS[0]);
        return own == null || own.isEmpty() ? LIST_KEYS[1] : LIST_KEYS[0];
    }

    private static String folderSpec(int index) {
        return "custom(" + BuildConfig.APPLICATION_ID + "/" + QsFolders.service(index) + ")";
    }

    /**
     * Con l'interruttore acceso i riquadri delle cartelle presenti in tendina escono dall'elenco; il posto che avevano
     * viene segnato ("nome@posto") e ci tornano quando escono dalla cartella o si spegne l'interruttore.
     */
    private void arrange() {
        try {
            ContentResolver resolver = mContext.getContentResolver();
            String key = listKey(resolver);
            String raw = Settings.Secure.getString(resolver, key);
            if (Xprefs == null || raw == null || raw.isEmpty()) return;
            boolean layout = mHasSeparateLayout && LIST_KEYS[0].equals(key);
            // l'archivio nasce quando serve a OxygenOS: fino ad allora non si tocca niente
            if (layout && mSeparate == null) return;
            if (mHasInteractor && mCurrent == null) return;
            List<String> tiles = new ArrayList<>(Arrays.asList(raw.split(",")));
            Set<String> wanted = new HashSet<>();
            // Android puro: la ROM puo' tenere una sua disposizione, che mostrerebbe buchi senza icona al posto
            // dei riquadri tolti (RisingOS). Li' non si nasconde niente, e quelli tolti prima tornano.
            if (!mHasInteractor && Xprefs.getBoolean(QsFolders.HIDE_KEY, false)) {
                for (int i = 1; i <= QsFolders.COUNT; i++) {
                    boolean shown = tiles.contains(folderSpec(i)) || (Xprefs.getBoolean(QsFolders.MEDIA_KEY, false) && (i == QsFolders.mediaFolder(Xprefs, 0) || i == QsFolders.mediaFolder(Xprefs, 1)));
                    if (shown) wanted.addAll(QsFolders.split(Xprefs.getString(QsFolders.tilesKey(i), "")));
                }
            }

            TreeMap<Integer, String> back = new TreeMap<>();
            List<String> hidden = new ArrayList<>();
            String before = Settings.Secure.getString(resolver, HIDDEN_KEY);
            for (String entry : QsFolders.split(before)) {
                int at = entry.lastIndexOf('@');
                if (at < 0) continue;
                String spec = entry.substring(0, at);
                if (wanted.contains(spec)) {
                    hidden.add(entry);
                    continue;
                }
                int place = Integer.parseInt(entry.substring(at + 1));
                while (back.containsKey(place)) place++;
                back.put(place, spec);
            }
            List<Map.Entry<Integer, String>> returning = new ArrayList<>();
            for (Map.Entry<Integer, String> e : back.entrySet()) {
                if (tiles.contains(e.getValue())) continue;
                tiles.add(Math.min(e.getKey(), tiles.size()), e.getValue());
                returning.add(e);
            }
            List<String> full = new ArrayList<>(tiles);
            List<String> leaving = new ArrayList<>();
            for (String spec : full) {
                if (!wanted.contains(spec)) continue;
                hidden.removeIf(entry -> entry.startsWith(spec + "@"));
                hidden.add(spec + "@" + full.indexOf(spec));
                tiles.remove(spec);
                leaving.add(spec);
            }

            String now = String.join(",", hidden);
            if (!now.equals(before == null ? "" : before)) Settings.Secure.putString(resolver, HIDDEN_KEY, now);
            if (layout) {
                for (Map.Entry<Integer, String> e : returning) addToLayout(e.getValue(), e.getKey());
                if (!leaving.isEmpty()) {
                    // il posto da ricordare e' quello nell'elenco dell'archivio, diverso da quello delle impostazioni
                    List<String> order = layoutOrder();
                    if (order != null) {
                        for (String spec : leaving) {
                            if (!order.contains(spec)) continue;
                            hidden.removeIf(entry -> entry.startsWith(spec + "@"));
                            hidden.add(spec + "@" + order.indexOf(spec));
                        }
                        Settings.Secure.putString(resolver, HIDDEN_KEY, String.join(",", hidden));
                        note("places remembered: " + hidden);
                    }
                    removeFromLayout(leaving);
                }
                return;
            }
            String list = String.join(",", tiles);
            if (!list.equals(raw)) {
                if (mCurrent != null) {
                    List<Object> specs = new ArrayList<>();
                    for (String spec : tiles) specs.add(tileSpec(spec));
                    XposedHelpers.callMethod(mCurrent, "setTiles", specs);
                } else {
                    Settings.Secure.putString(resolver, key, list);
                }
                note("tiles arranged, hidden: " + now);
            }
        } catch (Throwable t) {
            note("arrange: " + t);
        }
    }

    /** Come il "+" della matita (posizione -1 = in fondo); OxygenOS scarta i doppioni da solo. */
    private void addToLayout(String spec, int position) throws Exception {
        // l'ultimo valore e' "salva": con false la modifica sparisce al riavvio dell'interfaccia
        callLayout("addTilesNonLoc", Collections.singletonList(spec), position, true);
        note("added to the layout: " + spec + " at " + position);
    }

    private void removeFromLayout(List<String> specs) throws Exception {
        callLayout("removeTiles", specs);
        note("removed from the layout: " + specs);
    }

    /** Chiama una funzione "suspend" dell'archivio dei riquadri: ai nostri argomenti si aggiunge l'oggetto di risposta. */
    private void callLayout(String name, Object... args) throws Exception {
        Object repository = XposedHelpers.callMethod(mSeparate, "getSrcTileConfigRepo");
        for (Method m : repository.getClass().getMethods()) {
            if (!m.getName().equals(name) || m.getParameterTypes().length != args.length + 1) continue;
            Object[] all = Arrays.copyOf(args, args.length + 1);
            all[args.length] = continuation(m.getParameterTypes()[args.length]);
            m.invoke(repository, all);
            return;
        }
        throw new NoSuchMethodException(name);
    }

    /** Il nome del riquadro sostituito dalle iconcine di cio' che contiene (al massimo due righe da tre). */
    private CharSequence iconLabel(String tiles) {
        // lo stesso oggetto finche' il contenuto non cambia, altrimenti la tendina ridisegna di continuo
        CharSequence ready = mIconLabels.get(tiles);
        if (ready != null) return ready;
        int size = Math.round(16 * mContext.getResources().getDisplayMetrics().density);
        SpannableStringBuilder text = new SpannableStringBuilder();
        int n = 0;
        for (String spec : QsFolders.split(tiles)) {
            Bitmap bitmap = QsFolderIcons.one(mContext, spec, size);
            if (bitmap == null) continue;
            if (n > 0) text.append(n % 3 == 0 ? "\n" : "  ");
            BitmapDrawable drawable = new BitmapDrawable(mContext.getResources(), bitmap);
            drawable.setBounds(0, 0, size, size);
            text.append(" ");
            text.setSpan(new ImageSpan(drawable, ImageSpan.ALIGN_CENTER), text.length() - 1, text.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            if (++n == 6) break;
        }
        if (n == 0) return null;
        mIconLabels.put(tiles, text);
        return text;
    }

    /** Il riquadro e' largo piu' di una casella? Lo sa solo la tendina separata di OxygenOS. */
    private boolean isBig(String spec) {
        if (mSeparate == null) return false;
        try {
            Object parts = layoutParts();
            if (parts == null) return false;
            for (Object config : (List<?>) XposedHelpers.callMethod(parts, "getFirst")) {
                if (!spec.equals(String.valueOf(XposedHelpers.callMethod(config, "getTileSpec")))) continue;
                Object size = XposedHelpers.callMethod(config, "getSize");
                return ((Number) XposedHelpers.callMethod(size, "getColSpan")).intValue() > 1;
            }
        } catch (Throwable t) {
            note("size: " + t);
        }
        return false;
    }

    /**
     * L'archivio dei riquadri: un flusso Kotlin che contiene una coppia, prima quelli a posto fisso (i grandi),
     * poi gli altri in fila. Null se non risponde subito.
     */
    private Object layoutParts() throws Exception {
        Object repository = XposedHelpers.callMethod(mSeparate, "getSrcTileConfigRepo");
        for (Method m : repository.getClass().getMethods()) {
            if (!m.getName().equals("tileConfigs") || m.getParameterTypes().length != 1) continue;
            Object flow = m.invoke(repository, continuation(m.getParameterTypes()[0]));
            Object value = flow == null ? null : XposedHelpers.callMethod(flow, "getValue");
            return value != null && value.getClass().getName().equals("kotlin.Pair") ? value : null;
        }
        return null;
    }

    /** I nomi dei riquadri nell'ordine dell'archivio; null se non risponde subito. */
    private List<String> layoutOrder() {
        try {
            Object parts = layoutParts();
            if (parts == null) return null;
            // il posto vale nella fila dei riquadri senza posto fisso
            List<String> order = new ArrayList<>();
            for (Object config : (List<?>) XposedHelpers.callMethod(parts, "getSecond")) {
                order.add(String.valueOf(XposedHelpers.callMethod(config, "getTileSpec")));
            }
            return order;
        } catch (Throwable t) {
            note("order: " + t);
        }
        return null;
    }

    /** Le funzioni "suspend" di Kotlin vogliono un oggetto a cui rispondere: qui serve solo a ricevere la fine. */
    private Object continuation(Class<?> type) throws Exception {
        Object empty = XposedHelpers.getStaticObjectField(
                XposedHelpers.findClass("kotlin.coroutines.EmptyCoroutineContext", mLoader), "INSTANCE");
        return Proxy.newProxyInstance(mLoader, new Class<?>[]{type}, (proxy, method, args) -> {
            switch (method.getName()) {
                case "getContext": return empty;
                case "hashCode": return System.identityHashCode(proxy);
                case "equals": return proxy == args[0];
                case "toString": return "OxydianContinuation";
                default: return null;
            }
        });
    }

    private int addTile(ContentResolver resolver, int index) throws Exception {
        if (mSeparate != null && LIST_KEYS[0].equals(listKey(resolver))) {
            addToLayout(folderSpec(index), -1);
            return QsFolders.ADDED;
        }
        String key = listKey(resolver);
        String tiles = Settings.Secure.getString(resolver, key);
        if (tiles == null || tiles.isEmpty()) return QsFolders.ADD_NO_ANSWER;
        String spec = folderSpec(index);
        for (String one : tiles.split(",")) {
            if (one.equals(spec)) return QsFolders.ALREADY_THERE;
        }
        if (mCurrent != null) {
            XposedHelpers.callMethod(mCurrent, "addTile", tileSpec(spec), -1);
            // la tendina di certe ROM riscrive subito la sua vecchia lista: si ricontrolla e si riprova
            keep(spec, 2);
            return QsFolders.ADDED;
        }
        return Settings.Secure.putString(resolver, key, tiles + "," + spec) ? QsFolders.ADDED : QsFolders.ADD_NO_ANSWER;
    }

    private void keep(String spec, int tries) {
        mMain.postDelayed(() -> {
            try {
                ContentResolver resolver = mContext.getContentResolver();
                String tiles = Settings.Secure.getString(resolver, listKey(resolver));
                if (tiles == null || Arrays.asList(tiles.split(",")).contains(spec)) return;
                XposedHelpers.callMethod(mCurrent, "addTile", tileSpec(spec), -1);
                note("added again: " + spec);
                if (tries > 1) keep(spec, tries - 1);
            } catch (Throwable t) {
                note("add again: " + t);
            }
        }, 2000);
    }

    /** Il nome di un riquadro nel formato che vuole SystemUI. */
    private Object tileSpec(String spec) throws Exception {
        Class<?> companion = XposedHelpers.findClass("com.android.systemui.qs.pipeline.shared.TileSpec$Companion", mLoader);
        Method create = companion.getDeclaredMethod("create", String.class);
        create.setAccessible(true);
        Object self = null;
        if (!java.lang.reflect.Modifier.isStatic(create.getModifiers())) {
            Class<?> type = XposedHelpers.findClass("com.android.systemui.qs.pipeline.shared.TileSpec", mLoader);
            self = XposedHelpers.getStaticObjectField(type, "Companion");
        }
        return create.invoke(self, spec);
    }

    /** Numero della cartella se il riquadro e' uno dei nostri, altrimenti 0. */
    private static int folderIndex(Object customTile) {
        ComponentName component = (ComponentName) XposedHelpers.getObjectField(customTile, "mComponent");
        if (!BuildConfig.APPLICATION_ID.equals(component.getPackageName())) return 0;
        for (int i = 1; i <= QsFolders.COUNT; i++) {
            if (QsFolders.service(i).equals(component.getClassName())) return i;
        }
        return 0;
    }

    private static int color(Resources r, String name, int fallback) {
        int id = r.getIdentifier(name, "color", "android");
        return id != 0 ? 0xFF000000 | r.getColor(id, null) : fallback;
    }

    private static boolean dialogStyle() {
        try {
            Class<?> sp = Class.forName("android.os.SystemProperties");
            return !String.valueOf(sp.getMethod("get", String.class, String.class).invoke(null, "persist.obsidian.dst.dlg_preset", "")).isEmpty();
        } catch (Throwable t) {
            return false;
        }
    }

    private static final class Cell {
        Object tile;
        ImageView circle;
        TextView label;
    }

    /** Bordo come i riquadri della tendina (scelta della pagina Riquadri); 0 = spento. */
    private static int tileBorder(int accent) {
        return !Xprefs.getBoolean("qs_tile_border_enabled", false) ? 0
                : Xprefs.getBoolean("qs_tile_border_custom_color_use_accent", false) ? accent
                : Xprefs.getInt("qs_tile_border_custom_color", accent);
    }

    // ── Due cartelle grandi al posto del riquadro musica (OxygenOS) ────────────

    private static final String MEDIA_TAG = "oxydian_media_folders";
    private final Map<View, Boolean> mMediaPanels = new WeakHashMap<>();
    /** Quello che la musica aveva messo, nascosto da noi: torna com'era spegnendo l'interruttore. */
    private final Map<View, Integer> mMediaHidden = new WeakHashMap<>();
    private int mMediaVersion = 1;

    private void watchMediaPanel(ClassLoader loader) {
        Class<?> media = XposedHelpers.findClassIfExists("com.oplus.systemui.qs.media.OplusQsBaseMediaPanelView", loader);
        if (media == null) return;
        XposedBridge.hookAllMethods(media, "onFinishInflate", new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam p) {
                if (!(p.thisObject instanceof ViewGroup)) return;
                ViewGroup panel = (ViewGroup) p.thisObject;
                mMediaPanels.put(panel, Boolean.TRUE);
                // prima di ogni disegno: OxygenOS rimette il riquadro musica quando vuole, qui lo si rinasconde
                ViewTreeObserver.OnPreDrawListener check = () -> {
                    try {
                        mediaFolders(panel);
                    } catch (Throwable t) {
                        note("media folders: " + t);
                    }
                    return true;
                };
                panel.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                    @Override public void onViewAttachedToWindow(View v) {
                        v.getViewTreeObserver().addOnPreDrawListener(check);
                    }
                    @Override public void onViewDetachedFromWindow(View v) {
                        v.getViewTreeObserver().removeOnPreDrawListener(check);
                    }
                });
                if (panel.isAttachedToWindow()) panel.getViewTreeObserver().addOnPreDrawListener(check);
            }
        });
    }

    private void mediaFolders(ViewGroup panel) {
        if (Xprefs == null) return;
        View ours = panel.findViewWithTag(MEDIA_TAG);
        boolean on = Xprefs.getBoolean(QsFolders.MEDIA_KEY, false);
        if (ours != null && (!on || !Integer.valueOf(mMediaVersion).equals(XposedHelpers.getAdditionalInstanceField(ours, MEDIA_TAG)))) {
            panel.removeView(ours);
            ours = null;
        }
        if (!on) {
            for (int i = 0; i < panel.getChildCount(); i++) {
                Integer before = mMediaHidden.remove(panel.getChildAt(i));
                if (before != null) panel.getChildAt(i).setVisibility(before);
            }
            return;
        }
        if (ours == null) {
            ours = mediaView(panel.getContext());
            XposedHelpers.setAdditionalInstanceField(ours, MEDIA_TAG, mMediaVersion);
            panel.addView(ours, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        for (int i = 0; i < panel.getChildCount(); i++) {
            View child = panel.getChildAt(i);
            // invisibile e non tolto: il riquadro tiene la sua misura e a OxygenOS non manca niente
            if (child != ours && child.getVisibility() == View.VISIBLE) {
                mMediaHidden.put(child, View.VISIBLE);
                child.setVisibility(View.INVISIBLE);
            }
        }
    }

    private View mediaView(Context context) {
        Resources r = context.getResources();
        float dp = r.getDisplayMetrics().density;
        int accent = 0xFF000000 | AccentUtil.systemAccent();
        int border = tileBorder(accent);
        // come i riquadri e i cursori accanto, che col bordo restano piu' chiari dello sfondo
        int fill = color(r, "button_material_dark", 0xFF242832);
        boolean stack = Xprefs.getBoolean(QsFolders.MEDIA_STACK_KEY, false);

        LinearLayout both = new LinearLayout(context);
        both.setTag(MEDIA_TAG);
        both.setOrientation(stack ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        for (int index = 1; index <= 2; index++) {
            final int folder = QsFolders.mediaFolder(Xprefs, index - 1);
            LinearLayout button = new LinearLayout(context);
            button.setOrientation(stack ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
            button.setGravity(Gravity.CENTER);
            GradientDrawable shape = new GradientDrawable();
            shape.setColor(fill);
            shape.setCornerRadius(1000 * dp);   // a pillola, come i cursori accanto
            if (border != 0) it.tugaia56.obsidian.xposed.utils.GradientBorder.setStroke(shape, Math.round(1.5f * dp), border);
            button.setBackground(shape);

            ImageView icon = new ImageView(context);
            icon.setImageBitmap(folderBitmap(context, folder, Math.round(30 * dp)));
            // mini icone del contenuto (stessa scelta del riquadro grande), altrimenti il nome
            View inside = Xprefs.getBoolean(QsFolders.BIG_ICONS_KEY, false)
                    ? miniIcons(context, folder, stack ? 3 : 2) : null;
            if (inside == null) {
                String name = Xprefs.getString(QsFolders.nameKey(folder), "");
                if (name.isEmpty()) name = ResourceManager.modRes.getString(QsFolders.defaultName(folder));
                TextView label = new TextView(context);
                label.setText(name);
                label.setTextColor(0xFFFFFFFF);
                label.setTextSize(13);
                label.setMaxLines(1);
                label.setEllipsize(TextUtils.TruncateAt.END);
                label.setGravity(Gravity.CENTER);
                label.setPadding(Math.round(4 * dp), 0, Math.round(4 * dp), 0);
                inside = label;
            }
            LinearLayout.LayoutParams iconSize = new LinearLayout.LayoutParams(Math.round(30 * dp), Math.round(30 * dp));
            if (stack) {
                button.addView(icon, iconSize);
                LinearLayout.LayoutParams next = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                next.leftMargin = Math.round(10 * dp);
                button.addView(inside, next);
            } else {
                // l'icona in basso, alla stessa altezza di sole e altoparlante dei cursori
                FrameLayout top = new FrameLayout(context);
                top.addView(inside, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
                button.addView(top, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
                if (border == 0) {
                    iconSize.bottomMargin = Math.round(13 * dp);
                    button.addView(icon, iconSize);
                } else {
                    // col bordo, l'icona ha il suo cerchio come nei riquadri (stesso centro di prima)
                    GradientDrawable ring = new GradientDrawable();
                    ring.setShape(GradientDrawable.OVAL);
                    ring.setColor(0);
                    it.tugaia56.obsidian.xposed.utils.GradientBorder.setStroke(ring, Math.round(1.5f * dp), border);
                    FrameLayout circle = new FrameLayout(context);
                    circle.setBackground(ring);
                    circle.addView(icon, new FrameLayout.LayoutParams(iconSize.width, iconSize.height, Gravity.CENTER));
                    LinearLayout.LayoutParams around = new LinearLayout.LayoutParams(Math.round(40 * dp), Math.round(40 * dp));
                    around.bottomMargin = Math.round(8 * dp);
                    button.addView(circle, around);
                }
            }

            button.setOnClickListener(v -> {
                try {
                    show(mContext, folder);
                } catch (Throwable t) {
                    note("media show: " + t);
                }
            });

            LinearLayout.LayoutParams lp = stack
                    ? new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
                    : new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            if (index == 2) {
                if (stack) lp.topMargin = Math.round(8 * dp);
                else lp.leftMargin = Math.round(8 * dp);
            }
            both.addView(button, lp);
        }
        return both;
    }

    /** Le icone di quello che sta nella cartella (al massimo sei), in colonne; null se non ce ne sono. */
    private static View miniIcons(Context context, int index, int columns) {
        float dp = context.getResources().getDisplayMetrics().density;
        int size = Math.round(16 * dp), gap = Math.round(4 * dp);
        GridLayout grid = new GridLayout(context);
        grid.setColumnCount(columns);
        for (String spec : QsFolders.split(Xprefs.getString(QsFolders.tilesKey(index), ""))) {
            Bitmap bitmap = QsFolderIcons.one(context, spec, size);
            if (bitmap == null) continue;
            ImageView one = new ImageView(context);
            one.setImageBitmap(bitmap);
            one.setPadding(gap, gap, gap, gap);
            grid.addView(one, new ViewGroup.LayoutParams(size + 2 * gap, size + 2 * gap));
            if (grid.getChildCount() == 6) break;
        }
        return grid.getChildCount() == 0 ? null : grid;
    }

    /** L'icona della cartella come sul suo riquadro: emoji, simbolo scelto o mini icone del contenuto. */
    private static Bitmap folderBitmap(Context context, int index, int size) {
        String icon = Xprefs.getString(QsFolders.iconKey(index), "");
        if (icon.startsWith(QsFolders.EMOJI)) {
            Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            EmojiDrawable emoji = new EmojiDrawable(icon.substring(QsFolders.EMOJI.length()), size);
            emoji.setBounds(0, 0, size, size);
            emoji.draw(new Canvas(bitmap));
            return bitmap;
        }
        Bitmap bitmap = icon.isEmpty() ? null : QsFolderIcons.symbol(icon, size);
        if (bitmap == null) bitmap = QsFolderIcons.mini(context, QsFolders.split(Xprefs.getString(QsFolders.tilesKey(index), "")), size);
        return bitmap != null ? bitmap : QsFolderIcons.symbol("extra", size);
    }

    private void show(Context context, int index) {
        if (mDialog != null && mDialog.isShowing()) mDialog.dismiss();
        if (mFactory == null) {
            note("no tile factory yet");
            return;
        }
        String name = Xprefs.getString(QsFolders.nameKey(index), "");
        if (name.isEmpty()) name = ResourceManager.modRes.getString(QsFolders.defaultName(index));
        List<String> specs = QsFolders.split(Xprefs.getString(QsFolders.tilesKey(index), ""));
        Resources r = context.getResources();
        float dp = r.getDisplayMetrics().density;
        int page = color(r, "background_dark", it.tugaia56.obsidian.xposed.utils.AccentUtil.themeBackground()), tileColor = color(r, "button_material_dark", 0xFF242832);
        int accent = 0xFF000000 | AccentUtil.systemAccent();
        int border = tileBorder(accent);
        boolean borderOffOnly = Xprefs.getBoolean("qs_tile_border_only_off", false);

        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        int pad = (int) (18 * dp);
        box.setPadding(pad, pad, pad, pad);
        GradientDrawable background = new GradientDrawable();
        background.setColor(page);
        background.setCornerRadius(28 * dp);
        it.tugaia56.obsidian.xposed.utils.GradientBorder.setStroke(background, Math.round(1.5f * dp), accent);
        // con uno "stile finestre" scelto (anche col bordo sfumato) lo disegna quello: niente fondo e bordo nostri sopra
        if (!dialogStyle()) box.setBackground(background);

        TextView title = new TextView(context);
        title.setText(name);
        title.setTextColor(0xFFFFFFFF);
        title.setTextSize(17);
        title.setPadding(0, 0, 0, pad / 2);
        box.addView(title);

        GridLayout grid = new GridLayout(context);
        grid.setColumnCount(specs.size() > 6 ? 3 : 2);
        box.addView(grid);

        final List<Cell> cells = new ArrayList<>();
        final Object token = new Object();
        for (String spec : specs) {
            try {
                Object tile = XposedHelpers.callMethod(mFactory, "createTile", spec);
                if (tile == null) {
                    note("tile not created: " + spec);
                    continue;
                }
                XposedHelpers.callMethod(tile, "setListening", token, true);
                XposedHelpers.callMethod(tile, "refreshState");
                Cell cell = new Cell();
                cell.tile = tile;
                LinearLayout item = new LinearLayout(context);
                item.setOrientation(LinearLayout.VERTICAL);
                item.setGravity(Gravity.CENTER_HORIZONTAL);
                item.setPadding((int) (12 * dp), (int) (8 * dp), (int) (12 * dp), (int) (8 * dp));
                cell.circle = new ImageView(context);
                int size = (int) (68 * dp), inner = (int) (20 * dp);
                cell.circle.setPadding(inner, inner, inner, inner);
                cell.circle.setScaleType(ImageView.ScaleType.FIT_CENTER);
                item.addView(cell.circle, new LinearLayout.LayoutParams(size, size));
                cell.label = new TextView(context);
                cell.label.setTextColor(0xFFFFFFFF);
                cell.label.setTextSize(12);
                cell.label.setGravity(Gravity.CENTER);
                cell.label.setMaxLines(1);
                cell.label.setWidth((int) (100 * dp));
                cell.label.setPadding(0, (int) (6 * dp), 0, 0);
                item.addView(cell.label);
                item.setOnClickListener(v -> {
                    try {
                        click(tile);
                    } catch (Throwable t) {
                        note("tap " + spec + ": " + t);
                    }
                });
                cells.add(cell);
                grid.addView(item);
            } catch (Throwable t) {
                note(spec + ": " + t);
            }
        }

        if (cells.isEmpty()) {
            TextView empty = new TextView(context);
            empty.setText(ResourceManager.modRes.getString(R.string.qs_folder_empty));
            empty.setTextColor(0xB3FFFFFF);
            empty.setGravity(Gravity.CENTER);
            empty.setMaxWidth((int) (220 * dp));
            box.addView(empty);
        }

        final Dialog dialog = new Dialog(context, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar);
        dialog.setContentView(box);
        dialog.setCanceledOnTouchOutside(true);
        Window window = dialog.getWindow();
        window.setType(TYPE_STATUS_BAR_SUB_PANEL);
        if (!dialogStyle()) window.setBackgroundDrawable(new ColorDrawable(0));
        window.setLayout(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT);

        final Runnable refresh = new Runnable() {
            @Override public void run() {
                if (!dialog.isShowing()) return;
                for (Cell cell : cells) update(context, cell, accent, border == 0 ? tileColor : page, border, borderOffOnly);
                mMain.postDelayed(this, 400);
            }
        };
        dialog.setOnDismissListener(d -> {
            mMain.removeCallbacks(refresh);
            for (Cell cell : cells) {
                try {
                    XposedHelpers.callMethod(cell.tile, "setListening", token, false);
                    XposedHelpers.callMethod(cell.tile, "destroy");
                } catch (Throwable t) {
                    note("close: " + t);
                }
            }
        });
        dialog.show();
        mDialog = dialog;
        mMain.post(refresh);
    }

    private static void click(Object tile) throws Exception {
        for (Method m : tile.getClass().getMethods()) {
            if (m.getName().equals("click") && m.getParameterTypes().length == 1) {
                m.invoke(tile, new Object[]{null});
                return;
            }
        }
        note("no click method");
    }

    private void update(Context context, Cell cell, int accent, int tileColor, int border, boolean borderOffOnly) {
        try {
            XposedHelpers.callMethod(cell.tile, "refreshState");
            Object state = XposedHelpers.callMethod(cell.tile, "getState");
            if (state == null) return;
            int s = XposedHelpers.getIntField(state, "state");
            CharSequence label = (CharSequence) XposedHelpers.getObjectField(state, "label");
            if (label == null) label = (CharSequence) XposedHelpers.callMethod(cell.tile, "getTileLabel");
            cell.label.setText(label);
            GradientDrawable circle = new GradientDrawable();
            circle.setShape(GradientDrawable.OVAL);
            circle.setColor(s == 2 ? accent : tileColor);
            if (border != 0 && !(borderOffOnly && s == 2)) {
                it.tugaia56.obsidian.xposed.utils.GradientBorder.setStroke(circle, Math.round(1.5f * context.getResources().getDisplayMetrics().density), border);
            }
            cell.circle.setBackground(circle);
            Object icon = XposedHelpers.getObjectField(state, "icon");
            if (icon == null) {
                Object supplier = XposedHelpers.getObjectField(state, "iconSupplier");
                if (supplier != null) icon = XposedHelpers.callMethod(supplier, "get");
            }
            if (icon != null) {
                Drawable d = (Drawable) XposedHelpers.callMethod(icon, "getDrawable", context);
                if (d != null) {
                    cell.circle.setImageDrawable(d);
                    cell.circle.setImageTintList(ColorStateList.valueOf(0xFFFFFFFF));
                }
            }
            cell.circle.setAlpha(s == 0 ? 0.4f : 1f);
        } catch (Throwable t) {
            note("update: " + t);
        }
    }
}
