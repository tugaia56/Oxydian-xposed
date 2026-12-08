package it.tugaia56.obsidian.xposed.hooks.systemui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;

import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;

import it.tugaia56.obsidian.utils.Constants;
import it.tugaia56.obsidian.xposed.XposedMods;
import it.tugaia56.obsidian.xposed.bridge.XC_LoadPackage;
import it.tugaia56.obsidian.xposed.bridge.XC_MethodHook;
import it.tugaia56.obsidian.xposed.bridge.XposedBridge;
import it.tugaia56.obsidian.xposed.bridge.XposedHelpers;

/**
 * Animazione dei tasti del PIN nella schermata di blocco (tastierino di OxygenOS, un'unica vista che disegna tutti i
 * tasti): il tasto toccato si ingrandisce (o si stringe) e torna con un rimbalzo. La scelta sta in Oxydian Theme
 * (Tastierino PIN) e arriva come proprieta' di sistema: nel modulo non c'e' nessuna pagina. Di serie spenta.
 */
public class PinEffectsMod extends XposedMods {

    private static final String PROP_BOUNCE = "persist.oxytheme.pin_bounce";

    private static final String KEYBOARD = "com.coui.appcompat.lockview.COUINumericKeyboard";

    private static final class Key {
        float scale = 1f;
        ValueAnimator animator;
    }

    private static final class State {
        final Key[] keys = new Key[12];
        final Map<Integer, Integer> pointers = new HashMap<>();   // dito -> tasto

        State() {
            for (int i = 0; i < keys.length; i++) keys[i] = new Key();
        }
    }

    private static final String COS17_KEY = "com.coui.appcompat.passworddial.key.PasswordDialKeyView";

    private final Map<View, State> mStates = new WeakHashMap<>();
    private final Map<View, Key> mCos17Keys = new WeakHashMap<>();
    /** Scala del tasto premuto: 0 = nessuna animazione. */
    private float mPressed;
    private long mReadAt;

    public PinEffectsMod(Context context) { super(context); }

    @Override
    public void updatePrefs(String... key) {}

    @Override
    public boolean listensTo(String packageName) {
        return Constants.Packages.SYSTEM_UI.equals(packageName);
    }

    /** Le scelte del Theme, rilette al massimo una volta al secondo (si disegna di continuo). */
    private void read() {
        long now = android.os.SystemClock.uptimeMillis();
        if (now - mReadAt < 1000) return;
        mReadAt = now;
        String bounce = value(PROP_BOUNCE);
        mPressed = "1".equals(bounce) ? 1.25f : "2".equals(bounce) ? 0.12f : 0f;   // 1 = si ingrandisce, 2 = si stringe
    }

    private static String value(String key) {
        try {
            Class<?> sp = Class.forName("android.os.SystemProperties");
            return (String) sp.getMethod("get", String.class, String.class).invoke(null, key, "");
        } catch (Throwable t) {
            return "";
        }
    }

    private State state(View v) {
        State s = mStates.get(v);
        if (s == null) {
            s = new State();
            mStates.put(v, s);
        }
        return s;
    }

    private static float centre(Object keyboard, String method, int i) {
        return ((Number) XposedHelpers.callMethod(keyboard, method, i)).floatValue();
    }

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lp) throws Throwable {
        if (!listensTo(lp.packageName)) return;
        Class<?> keyboard = XposedHelpers.findClassIfExists(KEYBOARD, lp.classLoader);
        Class<?> cos17Key = XposedHelpers.findClassIfExists(COS17_KEY, lp.classLoader);
        if (cos17Key != null) hookCos17(cos17Key);
        if (keyboard == null) {
            if (cos17Key != null) return;
            log("keyboard class not found");
            return;
        }

        // disegno di un tasto: (canvas, colonna, riga)
        XC_MethodHook draw = new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam p) {
                try {
                    read();
                    if (mPressed == 0f || p.args.length != 3) return;
                    View view = (View) p.thisObject;
                    Canvas canvas = (Canvas) p.args[0];
                    int column = (Integer) p.args[1], row = (Integer) p.args[2], index = row * 3 + column;
                    if (index < 0 || index > 11) return;
                    float cx = centre(view, "getCenterXForColumn", column), cy = centre(view, "getCenterYForRow", row);
                    float scale = state(view).keys[index].scale;
                    if (scale != 1f) {
                        canvas.save();
                        canvas.scale(scale, scale, cx, cy);
                        p.setObjectExtra("saved", Boolean.TRUE);
                    }
                } catch (Throwable t) {
                    log("draw: " + t);
                }
            }

            @Override protected void afterHookedMethod(MethodHookParam p) {
                if (p.getObjectExtra("saved") != null) ((Canvas) p.args[0]).restore();
            }
        };
        int ok = 0;
        for (String method : new String[]{"drawCell", "drawPressCircle", "drawLightEffect"}) {
            ok += XposedBridge.hookAllMethods(keyboard, method, draw).size();
        }
        ok += XposedBridge.hookAllMethods(keyboard, "onTouchEvent", new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam p) {
                try {
                    read();
                    if (mPressed == 0f) return;
                    View view = (View) p.thisObject;
                    MotionEvent event = (MotionEvent) p.args[0];
                    State s = state(view);
                    int action = event.getActionMasked(), pointer = event.getPointerId(event.getActionIndex());
                    if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) {
                        int column = ((Number) XposedHelpers.callMethod(view, "getColumnHit", event.getX(event.getActionIndex()))).intValue();
                        int row = ((Number) XposedHelpers.callMethod(view, "getRowHit", event.getY(event.getActionIndex()))).intValue();
                        int index = row * 3 + column;
                        if (column < 0 || row < 0 || index > 11 || !view.isEnabled()) return;
                        s.pointers.put(pointer, index);
                        animate(view, s.keys[index], mPressed, true);
                    } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP) {
                        Integer index = s.pointers.remove(pointer);
                        if (index != null) animate(view, s.keys[index], 1f, false);
                    } else if (action == MotionEvent.ACTION_CANCEL) {
                        for (Integer index : s.pointers.values()) animate(view, s.keys[index], 1f, false);
                        s.pointers.clear();
                    }
                } catch (Throwable t) {
                    log("touch: " + t);
                }
            }
        }).size();
        XposedBridge.log("[ Obsidian ] PinEffectsMod: " + ok + " hooks installed");
    }

    /**
     * ColorOS 17: ogni tasto e' una vista a se' (PasswordDialKeyView) con un suo leggero schiacciamento al tocco.
     * Con un effetto scelto nel Theme quello di ColorOS si spegne (si litigherebbero la scala della vista) e il tasto
     * si ingrandisce o si stringe come sul tastierino di OxygenOS; senza scelta torna quello di ColorOS.
     */
    private void hookCos17(Class<?> keyView) {
        XposedBridge.hookAllMethods(keyView, "dispatchTouchEvent", new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam p) {
                try {
                    read();
                    View view = (View) p.thisObject;
                    Key key = mCos17Keys.get(view);
                    if (mPressed == 0f) {
                        if (key != null) {   // effetto tolto nel Theme: torna quello di ColorOS
                            mCos17Keys.remove(view);
                            if (key.animator != null) key.animator.cancel();
                            view.setScaleX(1f);
                            view.setScaleY(1f);
                            XposedHelpers.callMethod(view, "setTouchDeformEnabled", true);
                        }
                        return;
                    }
                    if (key == null) {
                        key = new Key();
                        mCos17Keys.put(view, key);
                        XposedHelpers.callMethod(view, "setTouchDeformEnabled", false);
                    }
                    int action = ((MotionEvent) p.args[0]).getActionMasked();
                    if (action == MotionEvent.ACTION_DOWN) {
                        // ingrandimento piu' forte che su OxygenOS: ColorOS ingrandisce gia' un po' il tasto da se'
                        float to = mPressed > 1f ? 1.5f : mPressed;
                        if (view.isEnabled()) animateView(view, key, to, true);
                    } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                        animateView(view, key, 1f, false);
                    }
                } catch (Throwable t) {
                    log("cos17 touch: " + t);
                }
            }
        });
        XposedBridge.log("[ Obsidian ] PinEffectsMod: ColorOS 17 keys hooked");
    }

    private static void animateView(View view, Key key, float to, boolean press) {
        if (key.animator != null) key.animator.cancel();
        key.scale = view.getScaleX();
        ValueAnimator a = ValueAnimator.ofFloat(key.scale, to);
        a.setDuration(press ? 90 : 450);
        a.setInterpolator(press ? new DecelerateInterpolator() : new OvershootInterpolator(key.scale < 1f ? 2.5f : 5f));
        a.addUpdateListener(x -> {
            key.scale = (Float) x.getAnimatedValue();
            view.setScaleX(key.scale);
            view.setScaleY(key.scale);
        });
        key.animator = a;
        a.start();
    }

    private static void animate(View view, Key key, float to, boolean press) {
        if (key.animator != null) key.animator.cancel();
        ValueAnimator a = ValueAnimator.ofFloat(key.scale, to);
        a.setDuration(press ? 90 : 450);
        a.setInterpolator(press ? new DecelerateInterpolator() : new OvershootInterpolator(key.scale < 1f ? 2.5f : 5f));
        a.addUpdateListener(x -> {
            key.scale = (Float) x.getAnimatedValue();
            view.invalidate();
        });
        key.animator = a;
        a.start();
    }
}
