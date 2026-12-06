package it.tugaia56.obsidian.xposed.bridge;

import android.util.Log;

import java.lang.reflect.Constructor;
import java.lang.reflect.Executable;
import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.LinkedHashSet;
import java.util.Set;

import io.github.libxposed.api.XposedInterface;

/**
 * Ponte fra il codice scritto per le vecchie API di Xposed e le API 102 (libxposed): stessi nomi e stesso comportamento,
 * cosi' nelle mod cambiano solo gli import. Chi avvia il modulo chiama {@link #attach} prima di tutto.
 */
public final class XposedBridge {

    private static final String TAG = "Oxydian";
    private static XposedInterface framework;
    private static boolean attached;

    private XposedBridge() {}

    public static void attach(XposedInterface xposed) { framework = xposed; attached = true; }

    /** Falso nel processo di Oxydian stesso: li' le API di Xposed non ci sono e niente si puo' agganciare. */
    public static boolean isAttached() { return attached; }

    public static XposedInterface framework() { return framework; }

    public static void log(String text) {
        if (!attached) { Log.i(TAG, String.valueOf(text)); return; }
        framework.log(Log.INFO, TAG, String.valueOf(text));
    }

    public static void log(Throwable t) {
        if (!attached) { Log.e(TAG, String.valueOf(t), t); return; }
        framework.log(Log.ERROR, TAG, String.valueOf(t), t);
    }

    public static XC_MethodHook.Unhook hookMethod(Member method, XC_MethodHook callback) {
        if (!(method instanceof Method) && !(method instanceof Constructor)) {
            throw new IllegalArgumentException("Only methods and constructors can be hooked: " + method);
        }
        if (Modifier.isAbstract(method.getModifiers())) {
            throw new IllegalArgumentException("Cannot hook abstract methods: " + method);
        }
        XposedInterface.HookHandle handle = framework.hook((Executable) method)
                .setPriority(callback.priority)
                // le eccezioni delle mod le fermiamo noi in XC_MethodHook.run; quelle dell'originale devono passare
                .setExceptionMode(XposedInterface.ExceptionMode.PASSTHROUGH)
                .intercept(callback::run);
        return new XC_MethodHook.Unhook(method, handle);
    }

    public static Set<XC_MethodHook.Unhook> hookAllMethods(Class<?> clazz, String name, XC_MethodHook callback) {
        Set<XC_MethodHook.Unhook> out = new LinkedHashSet<>();
        for (Method method : clazz.getDeclaredMethods()) {
            if (method.getName().equals(name) && !Modifier.isAbstract(method.getModifiers())) {
                out.add(hookMethod(method, callback));
            }
        }
        return out;
    }

    public static Set<XC_MethodHook.Unhook> hookAllConstructors(Class<?> clazz, XC_MethodHook callback) {
        Set<XC_MethodHook.Unhook> out = new LinkedHashSet<>();
        for (Constructor<?> constructor : clazz.getDeclaredConstructors()) {
            out.add(hookMethod(constructor, callback));
        }
        return out;
    }

    /** Chiama il metodo vero, saltando gli agganci. */
    public static Object invokeOriginalMethod(Member method, Object thisObject, Object[] args) throws Throwable {
        if (!(method instanceof Method m)) throw new IllegalArgumentException("Not a method: " + method);
        return framework.getInvoker(m).setType(XposedInterface.Invoker.Type.ORIGIN).invoke(thisObject, args);
    }

    public static void deoptimizeMethod(Member method) {
        framework.deoptimize((Executable) method);
    }
}
