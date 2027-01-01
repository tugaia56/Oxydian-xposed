package it.tugaia56.obsidian.xposed.hooks.systemui;

import static it.tugaia56.obsidian.xposed.bridge.XposedHelpers.findClass;
import static it.tugaia56.obsidian.xposed.bridge.XposedHelpers.getObjectField;
import static it.tugaia56.obsidian.utils.Constants.Packages.SYSTEM_UI;
import static it.tugaia56.obsidian.xposed.XPrefs.Xprefs;

import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextClock;

import androidx.core.content.res.ResourcesCompat;

import it.tugaia56.obsidian.xposed.bridge.XC_MethodHook;
import it.tugaia56.obsidian.xposed.bridge.XposedBridge;
import it.tugaia56.obsidian.xposed.bridge.XC_LoadPackage;
import it.tugaia56.obsidian.BuildConfig;
import it.tugaia56.obsidian.R;
import it.tugaia56.obsidian.xposed.XposedMods;
import it.tugaia56.obsidian.xposed.utils.ViewHelper;

/**
 * Orologio personalizzato AOD — real hook sullo STESSO punto di aggancio di AodWeather
 * (AodClockLayout.initForAodApk/performTimeUpdate). Confermato via log dispositivo: quando
 * il device entra davvero in doze/AOD (non l'anteprima), OplusKeyguardStyleClock.
 * onUiStateChanged (usato da LockscreenClockMod per condividere lo stato con la Schermata di
 * Blocco) non viene MAI chiamato — l'AOD "schermo parziale" di questo OOS16 viene disegnato
 * da un percorso completamente separato (l'"AOD APK"), esattamente quello che AodWeather già
 * usa con successo. Stessi 61 stili/tag della Schermata di Blocco, stesse chiavi prefs AOD
 * già esposte da AodClockFragment (aod_custom_clock_*).
 */
public class AodClockMod extends XposedMods {

    private static final String KEY_SWITCH       = "aod_custom_clock_switch";
    private static final String KEY_STYLE        = "aod_custom_clock_style";
    private static final String KEY_COLOR_SWITCH = "aod_custom_color_switch";
    private static final String KEY_LINE_HEIGHT  = "aod_clock_line_height";
    private static final String KEY_TEXT_SCALING = "aod_text_scaling";
    private static final String KEY_FORMAT       = "aod_clock_custom_format";
    private static final String KEY_CUSTOM_FONT  = "aod_custom_font";

    private static final String KEY_ANALOG_DIAL  = "aod_analog_dial_color";
    private static final String KEY_ANALOG_HANDS = "aod_analog_hands_color";
    private static final String KEY_ANALOG_IMG   = "aod_analog_img_color";
    private static final String KEY_ANALOG_SIZE  = "aod_analog_size";
    private static final String KEY_ANALOG_OFFSET = "aod_analog_offset";        // dp, + = più in basso rispetto al centro
    /** Lato dell'orologio analogico al 100 %: le immagini dei quadranti sono da 840 px. */
    private static final int ANALOG_BASE_DP = 196;

    private static final String COLOR_ACCENT1 = "aod_clock_color_code_accent1";
    private static final String COLOR_ACCENT2 = "aod_clock_color_code_accent2";
    private static final String COLOR_ACCENT3 = "aod_clock_color_code_accent3";
    private static final String COLOR_TEXT2   = "aod_clock_color_code_text2";
    private static final String COLOR_TEXT1   = "aod_clock_color_code_text1";

    // Stessi cursori "Margine superiore/inferiore AOD" esposti nella schermata SdB — un solo
    // controllo per l'utente, applicato ad entrambi i punti di aggancio AOD (schermo intero
    // condiviso con SdB, e questo, schermo parziale).
    private static final String KEY_TOP_MARGIN        = "lockscreen_top_margin";
    private static final String KEY_BOTTOM_MARGIN_AOD = "lockscreen_bottom_margin_aod";

    private static final String TAG_MARKER = "obsidian_aod_clock";

    private boolean mEnabled;
    private int mStyle;
    private boolean mCustomColor;
    private int mAccent1 = it.tugaia56.obsidian.xposed.utils.AccentUtil.themeAccent(0xFF908DFF), mText1 = 0xFFFFFFFF;
    private int mAccent2, mAccent3, mText2;   // 0 = selettore spento
    private float mScale = 1f;
    private int mLineHeightDp;
    private String mDateFormat = "";
    private boolean mCustomFont;
    private boolean mDialOn, mHandsOn, mImgOn;
    private int mImgColor = 0xFFFFFFFF;
    private int mDialColor = 0xFFFFFFFF, mHandsColor = 0xFFFFFFFF;
    private float mAnalogSize = 1f;
    private int mAnalogOffsetDp;
    private int mTopMarginDp;
    private int mBottomMarginDp = 40;

    /** Obsidian's own package context — needed to inflate our own layouts/fonts/Lottie assets. */
    private Context appContext;

    private ViewGroup mRootLayout;
    private View mInjectedClock;
    private int mInjectedStyle = -1;

    public AodClockMod(Context context) {
        super(context);
        try {
            appContext = context.createPackageContext(BuildConfig.APPLICATION_ID, Context.CONTEXT_IGNORE_SECURITY);
        } catch (PackageManager.NameNotFoundException ignored) {}
    }

    /** "Accento" scelto: segue sempre l'accento attuale (Oxydian se impostato, altrimenti quello di Oxy Theme). */
    /** Colore di un selettore solo se e' acceso, altrimenti 0. */
    private int optColor(String key) {
        if (!Xprefs.getBoolean(key + "_on", false)) return 0;
        return resolveColor(key, 0xFFFFFFFF) | 0xFF000000;
    }

    private int resolveColor(String key, int def) {
        if (Xprefs.getBoolean(key + "_use_accent", false)) {
            if (Xprefs.getBoolean("DST_ACCENT1_on", false)) return Xprefs.getInt("DST_ACCENT1", it.tugaia56.obsidian.xposed.utils.AccentUtil.themeAccent(0xFF908DFF)) | 0xFF000000;
            return it.tugaia56.obsidian.xposed.utils.AccentUtil.systemAccent();
        }
        return Xprefs.getInt(key, def);
    }

    @Override
    public void updatePrefs(String... key) {
        if (Xprefs == null) return;
        mEnabled     = Xprefs.getBoolean(KEY_SWITCH, false);
        mStyle       = parseInt(Xprefs.getString(KEY_STYLE, "0"), 0);
        mCustomColor = Xprefs.getBoolean(KEY_COLOR_SWITCH, false);
        mAccent1     = resolveColor(COLOR_ACCENT1, mAccent1) | 0xFF000000;
        mAccent2     = optColor(COLOR_ACCENT2);
        mAccent3     = optColor(COLOR_ACCENT3);
        mText2       = optColor(COLOR_TEXT2);
        mText1       = resolveColor(COLOR_TEXT1, mText1) | 0xFF000000;
        mScale       = Xprefs.getInt(KEY_TEXT_SCALING, 100) / 100f;
        mLineHeightDp= Xprefs.getInt(KEY_LINE_HEIGHT, 0);
        mDateFormat  = Xprefs.getString(KEY_FORMAT, "");
        mCustomFont  = Xprefs.getBoolean(KEY_CUSTOM_FONT, false);
        mDialOn      = Xprefs.getBoolean(KEY_ANALOG_DIAL + "_on", false);
        mHandsOn     = Xprefs.getBoolean(KEY_ANALOG_HANDS + "_on", false);
        mImgOn       = Xprefs.getBoolean(KEY_ANALOG_IMG + "_on", false);
        mImgColor    = Xprefs.getInt(KEY_ANALOG_IMG, mImgColor) | 0xFF000000;
        mDialColor   = Xprefs.getInt(KEY_ANALOG_DIAL, mDialColor) | 0xFF000000;
        mHandsColor  = Xprefs.getInt(KEY_ANALOG_HANDS, mHandsColor) | 0xFF000000;
        mAnalogSize  = Xprefs.getInt(KEY_ANALOG_SIZE, 100) / 100f;
        mAnalogOffsetDp = Xprefs.getInt(KEY_ANALOG_OFFSET, 0);
        mTopMarginDp    = Xprefs.getInt(KEY_TOP_MARGIN, 0);
        mBottomMarginDp = Xprefs.getInt(KEY_BOTTOM_MARGIN_AOD, 40);
        placeClockView();
        if (mEnabled) new android.os.Handler(android.os.Looper.getMainLooper()).post(this::centerAodBlock);
    }

    private int parseInt(String s, int def) {
        try { return Integer.parseInt(s); } catch (Throwable t) { return def; }
    }

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) throws Throwable {
        Class<?> aodClockLayout;
        try {
            aodClockLayout = findClass("com.oplus.systemui.aod.aodclock.off.AodClockLayout", lpparam.classLoader);
        } catch (Throwable t) {
            try {
                aodClockLayout = findClass("com.oplusos.systemui.aod.aodclock.off.AodClockLayout", lpparam.classLoader);
            } catch (Throwable t2) {
                dbg("AodClockLayout not found: " + t2);
                return;
            }
        }

        XposedBridge.hookAllMethods(aodClockLayout, "initForAodApk", new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam param) {
                it.tugaia56.obsidian.xposed.utils.KeyguardUiState.registerAodLayout(param.thisObject);
                try { onInit(param); } catch (Throwable t) { dbg("initForAodApk hook ERROR: " + t); }
            }
        });
        XposedBridge.hookAllMethods(aodClockLayout, "performTimeUpdate", new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam param) {
                it.tugaia56.obsidian.xposed.utils.KeyguardUiState.registerAodLayout(param.thisObject);
                try { if (mEnabled) { placeClockView(); centerAodBlock(); } } catch (Throwable t) { dbg("performTimeUpdate hook ERROR: " + t); }
            }
        });
        XposedBridge.hookAllConstructors(aodClockLayout, new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam param) {
                it.tugaia56.obsidian.xposed.utils.KeyguardUiState.registerAodLayout(param.thisObject);
            }
        });
        try {
            XposedBridge.hookAllMethods(aodClockLayout, "showClock", new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam param) {
                    if (!mEnabled) return;
                    android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
                    for (long d : new long[]{500, 1300, 2500, 4000}) h.postDelayed(() -> centerAodBlock(), d);
                }
            });
        } catch (Throwable t) { dbg("hook showClock(center) failed: " + t); }
        // OOS 16.1: initForAodApk/performTimeUpdate non scattano a ogni AOD; questi sì.
        for (String m : new String[]{"setVisibility", "onAttachedToWindow", "showClock", "hideClock"}) {
            try {
                XposedBridge.hookAllMethods(aodClockLayout, m, new XC_MethodHook() {
                    @Override protected void beforeHookedMethod(MethodHookParam param) {
                        it.tugaia56.obsidian.xposed.utils.KeyguardUiState.registerAodLayout(param.thisObject);
                    }
                    // Ogni volta che l'AOD compare si riapplica la posizione (orologio analogico):
                    // senza questo la nuova "Posizione verticale" aspettava il giro successivo.
                    @Override protected void afterHookedMethod(MethodHookParam param) {
                        if (!mEnabled || mStyle < 61) return;
                        if (m.equals("hideClock")) return;
                        if (m.equals("setVisibility") && !(param.args.length > 0 && param.args[0] instanceof Integer i && i == View.VISIBLE)) return;
                        android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
                        for (long d : new long[]{150, 600, 1500}) h.postDelayed(() -> centerAodBlock(), d);
                    }
                });
            } catch (Throwable t) { dbg("hook " + m + " failed: " + t); }
        }
        dbg("hooked AodClockLayout.initForAodApk/performTimeUpdate");
    }

    /** Trova il layout radice dell'AOD APK e nasconde l'orologio stock, esattamente come fa
     *  OC — la struttura interna (mAodViewFromApk -> v -> v2) è la stessa su questa famiglia
     *  di ROM, quindi si riusa la stessa navigazione invece di re-inventarla. */
    private void onInit(XC_MethodHook.MethodHookParam param) {
        if (!mEnabled) return;
        FrameLayout aodViewFromApk = (FrameLayout) getObjectField(param.thisObject, "mAodViewFromApk");
        mRootLayout = null;
        for (int i = 0; i < aodViewFromApk.getChildCount(); i++) {
            if (aodViewFromApk.getChildAt(i) instanceof ViewGroup v) {
                for (int j = 0; j < v.getChildCount(); j++) {
                    mRootLayout = v;
                    if (v.getChildAt(j) instanceof ViewGroup v2) {
                        for (int k = 0; k < v2.getChildCount(); k++) {
                            v.getChildAt(k).setVisibility(View.GONE);
                        }
                        break;
                    }
                }
            }
        }
        placeClockView();
    }

    /** Centra il blocco AOD (orologio + meteo) in verticale e lo fa oscillare di poco ogni minuto,
     *  come la protezione anti-burn-in di OOS. Si usa translationY sul layout dell'AOD: la posizione
     *  scelta da OOS (margine) resta com'è, qui si aggiunge solo lo scarto. */
    private void centerAodBlock() {
        try {
            if (!mEnabled) return;
            View layout = it.tugaia56.obsidian.xposed.utils.KeyguardUiState.getAodLayout();
            if (layout == null || layout.getHeight() == 0) return;
            layout.setTranslationY(0f);
            int[] loc = new int[2];
            layout.getLocationOnScreen(loc);
            int screenH = layout.getResources().getDisplayMetrics().heightPixels;
            int center = loc[1] + layout.getHeight() / 2;
            int shift = center - screenH / 2;                       // >0: il blocco è più in basso del centro
            shift = Math.max(-screenH / 8, Math.min(shift, screenH / 4));
            int minute = (int) ((System.currentTimeMillis() / 60000L) % 5L);
            int drift = (int) ((minute - 2) * 10 * layout.getResources().getDisplayMetrics().density / 2.75f);
            // Orologio analogico: il blocco viene centrato come sopra, e il "margine inferiore"
            // diventa uno spostamento verticale rispetto al centro (40 dp = nessuno spostamento,
            // più alto = l'orologio sale, più basso = scende). Con gli stili digitali il margine
            // continua a lavorare come prima.
            float offset = 0f;
            if (mStyle >= 61) offset = mAnalogOffsetDp * layout.getResources().getDisplayMetrics().density;
            float ty = -shift + drift + offset;
            if (mStyle >= 61) {
                // L'orologio analogico non deve uscire dallo schermo né finire sopra al foro della
                // telecamera: il blocco resta tra il bordo alto sicuro e il bordo basso.
                float dens = layout.getResources().getDisplayMetrics().density;
                int cutTop = 0;
                try {
                    android.view.WindowInsets wi = layout.getRootWindowInsets();
                    if (wi != null && wi.getDisplayCutout() != null) cutTop = wi.getDisplayCutout().getSafeInsetTop();
                    if (wi != null) cutTop = Math.max(cutTop, wi.getInsets(android.view.WindowInsets.Type.statusBars()).top);
                } catch (Throwable ignored) {}
                float minTop = Math.max(cutTop, 48 * dens) + 8 * dens;
                float maxBottom = screenH - 100 * dens;      // sopra l'icona dell'impronta (orologio + meteo)
                float top = loc[1] + ty, bottom = top + layout.getHeight();
                // prima il bordo basso e poi quello alto: se il blocco e' troppo grande si perde in fondo,
                // mai l'orologio in cima
                if (bottom > maxBottom) ty -= bottom - maxBottom;
                top = loc[1] + ty;
                if (top < minTop) ty += minTop - top;
            }
            layout.setTranslationY(ty);
        } catch (Throwable t) {
            dbg("centerAodBlock ERROR: " + t);
        }
    }

    private void placeClockView() {
        if (!mEnabled || mRootLayout == null) return;
        try {
            View existing = mRootLayout.findViewWithTag(TAG_MARKER);
            if (existing != null) {
                if (mInjectedClock == existing && mInjectedStyle == mStyle) {
                    applyStyling(existing);
                    applyMargins(existing);
                    return;
                }
                mRootLayout.removeView(existing);
            }
            mInjectedClock = null;
            mInjectedStyle = -1;

            View clockView = buildClockView();
            if (clockView == null) return;
            mInjectedClock = clockView;
            mInjectedStyle = mStyle;
            mRootLayout.addView(clockView, 0);
            applyMargins(clockView);
        } catch (Throwable t) {
            dbg("placeClockView ERROR: " + t);
        }
    }

    /** Va applicato DOPO che la view è agganciata a mRootLayout (addView) — appena
     *  inflazionata non ha ancora LayoutParams validi, vedi LockscreenClockMod. */
    private void applyMargins(View clockView) {
        // Orologio analogico: margini standard, la posizione si regola con "Posizione verticale".
        boolean analog = mStyle >= 61;
        ViewHelper.setMargins(clockView, mContext, 0, analog ? 0 : mTopMarginDp, 0, analog ? 40 : mBottomMarginDp);
        // Alcuni stili (es. con robottino) sono più larghi del contenitore che li regge e
        // sporgevano a sinistra, tagliando il fumetto: si usa tutta la larghezza e si centra.
        try {
            ViewGroup.LayoutParams lp = clockView.getLayoutParams();
            if (lp != null && lp.width != ViewGroup.LayoutParams.MATCH_PARENT) {
                lp.width = ViewGroup.LayoutParams.MATCH_PARENT;
                clockView.setLayoutParams(lp);
            }
            if (clockView instanceof android.widget.LinearLayout ll) {
                ll.setGravity(android.view.Gravity.CENTER_HORIZONTAL);
            }
        } catch (Throwable t) { dbg("center horizontally ERROR: " + t); }
    }

    /** Stesso schema di LockscreenClockMod: risolve "lockscreen_clock_&lt;stile&gt;" per nome,
     *  cosi i 61 stili sono condivisi tra Schermata di Blocco e AOD senza duplicare i layout. */
    private View buildClockView() {
        if (appContext == null) {
            dbg("appContext is null — cannot inflate our own layout");
            return null;
        }
        try {
            if (it.tugaia56.obsidian.utils.AodArtClockView.isArtStyle(mStyle)) {
                View art = it.tugaia56.obsidian.utils.AodArtClockView.create(appContext, mStyle);
                art.setTag(TAG_MARKER);
                applyStyling(art);
                return art;
            }
            int layoutId = appContext.getResources().getIdentifier(
                    "lockscreen_clock_" + mStyle, "layout", appContext.getPackageName());
            if (layoutId == 0) {
                dbg("layout lockscreen_clock_" + mStyle + " not found");
                return null;
            }
            View view = LayoutInflater.from(appContext).inflate(layoutId, null);
            view.setTag(TAG_MARKER);
            applyStyling(view);
            return view;
        } catch (Throwable t) {
            dbg("inflate lockscreen_clock_" + mStyle + " failed: " + t);
            return null;
        }
    }

    private void applyStyling(View clockView) {
        if (!(clockView instanceof ViewGroup group)) return;

        int systemAccent;
        systemAccent = it.tugaia56.obsidian.xposed.utils.AccentUtil.systemAccent();

        int accentColor = mCustomColor ? mAccent1 : systemAccent;
        int textColor = mCustomColor ? mText1 : 0xFFFFFFFF;
        if (it.tugaia56.obsidian.utils.AodArtClockView.style(clockView, accentColor, textColor, mAnalogSize, mDateFormat)) return;
        ViewHelper.findViewWithTagAndChangeColor(clockView, "accent1", accentColor);
        ViewHelper.findViewWithTagAndChangeColor(clockView, "accent2", mCustomColor && mAccent2 != 0 ? mAccent2 : accentColor);
        ViewHelper.findViewWithTagAndChangeColor(clockView, "accent3", mCustomColor && mAccent3 != 0 ? mAccent3 : accentColor);
        ViewHelper.findViewWithTagAndChangeColor(clockView, "text1", textColor);
        if (mCustomColor && mText2 != 0) ViewHelper.findViewWithTagAndChangeColor(clockView, "text2", mText2);

        applyAnalog(clockView);

        if (mScale != 1f) ViewHelper.applyTextScalingRecursively(group, mScale);
        if (mLineHeightDp != 0) ViewHelper.applyTextMarginRecursively(mContext, group, mLineHeightDp);

        if (mCustomFont && appContext != null) {
            try {
                Typeface tf = ResourcesCompat.getFont(appContext, R.font.bebasneue_bold);
                if (tf != null) ViewHelper.applyFontRecursively(group, tf);
            } catch (Throwable ignored) {}
        }

        if (!TextUtils.isEmpty(mDateFormat)) {
            View dateView = ViewHelper.findViewWithTag(clockView, "textClockDate");
            if (dateView instanceof TextClock textClock) {
                try {
                    textClock.setFormat12Hour(mDateFormat);
                    textClock.setFormat24Hour(mDateFormat);
                } catch (Throwable ignored) {}
            }
        }

        injectLottie(clockView);
    }

    /** Orologio analogico: colori scelti di quadrante e lancette, e dimensione. Se i colori sono
     *  spenti il quadrante resta tinto con l'accento (tag accent1) e le lancette come disegnate. */
    private void applyAnalog(View root) {
        android.widget.AnalogClock ac = findAnalog(root);
        if (ac == null) return;
        try {
            ViewHelper.applyDialColors(ac, mDialOn, mDialColor, mImgOn, mImgColor);
            android.content.res.ColorStateList hands = mHandsOn ? android.content.res.ColorStateList.valueOf(mHandsColor) : null;
            ac.setHourHandTintList(hands);
            ac.setMinuteHandTintList(hands);
            ac.setSecondHand(null); // nessuna lancetta dei secondi sull'AOD: consumerebbe batteria
            ViewGroup.LayoutParams lp = ac.getLayoutParams();
            if (lp != null) {
                int px = Math.round(ANALOG_BASE_DP * mAnalogSize * mContext.getResources().getDisplayMetrics().density);
                if (lp.width != px || lp.height != px) { lp.width = px; lp.height = px; ac.setLayoutParams(lp); }
            }
        } catch (Throwable t) { dbg("applyAnalog ERROR: " + t); }
    }

    private static android.widget.AnalogClock findAnalog(View v) {
        if (v instanceof android.widget.AnalogClock a) return a;
        if (v instanceof ViewGroup g) for (int i = 0; i < g.getChildCount(); i++) {
            android.widget.AnalogClock a = findAnalog(g.getChildAt(i));
            if (a != null) return a;
        }
        return null;
    }

    /** Costruita in Java, non dichiarata in XML — LayoutInflater non risolve
     *  com.airbnb.lottie.LottieAnimationView cross-processo via Xposed (classloader
     *  mismatch), stesso motivo/soluzione di LockscreenClockMod. */
    private void injectLottie(View clockView) {
        if (appContext == null) return;
        View slot = ViewHelper.findViewWithTag(clockView, "lottie");
        if (!(slot instanceof ViewGroup lottieSlot)) return;
        if (lottieSlot.getChildCount() > 0) return;
        int animRes = appContext.getResources().getIdentifier(
                "lottie_clock_style_" + mStyle, "raw", appContext.getPackageName());
        if (animRes == 0) return;
        try {
            com.airbnb.lottie.LottieAnimationView lottie = new com.airbnb.lottie.LottieAnimationView(appContext);
            lottie.setLayoutParams(new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            lottie.setAnimation(animRes);
            // ridisegna solo ai fotogrammi dell'animazione (24 al secondo), non a ogni aggiornamento dello schermo (120):
            // a 120 Hz teneva occupata la UI di continuo, e dopo un riavvio della UI il blocco schermo si bloccava a lungo
            lottie.setUseCompositionFrameRate(true);
            lottie.setRepeatCount(com.airbnb.lottie.LottieDrawable.INFINITE);
            lottie.playAnimation();
            lottieSlot.addView(lottie);
        } catch (Throwable t) {
            dbg("Lottie injection failed: " + t);
        }
    }

    private static void dbg(String msg) {
        XposedBridge.log("[ Obsidian ] AodClockMod: " + msg);
    }

    @Override public boolean listensTo(String packageName) { return SYSTEM_UI.equals(packageName); }
}
