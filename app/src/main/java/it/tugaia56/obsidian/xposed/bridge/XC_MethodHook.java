package it.tugaia56.obsidian.xposed.bridge;

import java.lang.reflect.Member;
import java.util.HashMap;
import java.util.Map;

import io.github.libxposed.api.XposedInterface;

/** Come nelle vecchie API: codice prima e dopo il metodo, sopra la catena di intercettazione delle API 102. */
public abstract class XC_MethodHook {

    public static final int PRIORITY_DEFAULT = XposedInterface.PRIORITY_DEFAULT;

    final int priority;

    public XC_MethodHook() { this(PRIORITY_DEFAULT); }

    public XC_MethodHook(int priority) { this.priority = priority; }

    protected void beforeHookedMethod(MethodHookParam param) throws Throwable {}

    protected void afterHookedMethod(MethodHookParam param) throws Throwable {}

    /** Le stesse regole di prima: gli errori della mod si registrano e non rompono l'app. */
    Object run(XposedInterface.Chain chain) throws Throwable {
        MethodHookParam param = new MethodHookParam();
        param.method = chain.getExecutable();
        param.thisObject = chain.getThisObject();
        param.args = chain.getArgs().toArray();
        Object original = param.thisObject;

        try {
            beforeHookedMethod(param);
        } catch (Throwable t) {
            XposedBridge.log(t);
            param.result = null;
            param.throwable = null;
            param.returnEarly = false;
        }

        if (!param.returnEarly) {
            try {
                param.result = param.thisObject == original
                        ? chain.proceed(param.args)
                        : chain.proceedWith(param.thisObject, param.args);
            } catch (Throwable t) {
                param.throwable = t;
            }
        }

        Object result = param.result;
        Throwable throwable = param.throwable;
        try {
            afterHookedMethod(param);
        } catch (Throwable t) {
            XposedBridge.log(t);
            param.result = result;
            param.throwable = throwable;
        }

        if (param.throwable != null) throw param.throwable;
        return param.result;
    }

    public static final class MethodHookParam {
        public Member method;
        public Object thisObject;
        public Object[] args;

        private Object result;
        private Throwable throwable;
        private boolean returnEarly;
        private Map<String, Object> extra;

        public Object getResult() { return result; }

        public void setResult(Object value) {
            result = value;
            throwable = null;
            returnEarly = true;
        }

        public Throwable getThrowable() { return throwable; }

        public boolean hasThrowable() { return throwable != null; }

        public void setThrowable(Throwable t) {
            throwable = t;
            result = null;
            returnEarly = true;
        }

        public Object getResultOrThrowable() throws Throwable {
            if (throwable != null) throw throwable;
            return result;
        }

        public Object getObjectExtra(String key) { return extra == null ? null : extra.get(key); }

        public void setObjectExtra(String key, Object value) {
            if (extra == null) extra = new HashMap<>();
            extra.put(key, value);
        }
    }

    public static final class Unhook {
        private final Member method;
        private final XposedInterface.HookHandle handle;

        Unhook(Member method, XposedInterface.HookHandle handle) {
            this.method = method;
            this.handle = handle;
        }

        public Member getHookedMethod() { return method; }

        public void unhook() { handle.unhook(); }
    }
}
