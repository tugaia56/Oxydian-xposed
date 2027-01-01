package it.tugaia56.obsidian.xposed.bridge;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

/** Le funzioni di XposedHelpers che le mod usano, con la riflessione di Java. */
public final class XposedHelpers {

    private static final Map<String, Field> FIELDS = new ConcurrentHashMap<>();
    /** Campi e metodi gia' cercati: rifare la ricerca ad ogni chiamata bloccava l'avvio di SystemUI (ANR). */
    private static final Set<String> NO_FIELD = ConcurrentHashMap.newKeySet();
    private static final Map<List<Object>, Method> METHODS = new ConcurrentHashMap<>();
    private static final java.util.Map<List<Object>, NoSuchMethodError> MISSING_METHODS =
            new java.util.concurrent.ConcurrentHashMap<>();
    private static final WeakHashMap<Object, Map<String, Object>> EXTRA = new WeakHashMap<>();

    private static final Map<String, Class<?>> PRIMITIVES = new HashMap<>();
    private static final Map<Class<?>, Class<?>> BOXED = new HashMap<>();

    static {
        Class<?>[][] pairs = {{boolean.class, Boolean.class}, {byte.class, Byte.class}, {char.class, Character.class},
                {short.class, Short.class}, {int.class, Integer.class}, {long.class, Long.class},
                {float.class, Float.class}, {double.class, Double.class}, {void.class, Void.class}};
        for (Class<?>[] p : pairs) {
            PRIMITIVES.put(p[0].getName(), p[0]);
            BOXED.put(p[0], p[1]);
        }
    }

    private XposedHelpers() {}

    public static class ClassNotFoundError extends Error {
        public ClassNotFoundError(Throwable cause) { super(cause); }
    }

    public static class InvocationTargetError extends Error {
        public InvocationTargetError(Throwable cause) { super(cause); }
    }

    // ── classi ──────────────────────────────────────────────────────────────

    public static Class<?> findClass(String name, ClassLoader loader) {
        if (loader == null) loader = ClassLoader.getSystemClassLoader();
        Class<?> primitive = PRIMITIVES.get(name);
        if (primitive != null) return primitive;
        int dimensions = 0;
        while (name.endsWith("[]")) {
            name = name.substring(0, name.length() - 2);
            dimensions++;
        }
        Class<?> found = PRIMITIVES.get(name);
        if (found == null) found = load(name, loader);
        for (int i = 0; i < dimensions; i++) found = java.lang.reflect.Array.newInstance(found, 0).getClass();
        return found;
    }

    /** Accetta anche le classi interne scritte col punto ("a.Esterna.Interna"). */
    private static Class<?> load(String name, ClassLoader loader) {
        ClassNotFoundException first = null;
        String candidate = name;
        while (true) {
            try {
                return Class.forName(candidate, false, loader);
            } catch (ClassNotFoundException e) {
                if (first == null) first = e;
                int dot = candidate.lastIndexOf('.');
                if (dot < 0) throw new ClassNotFoundError(first);
                candidate = candidate.substring(0, dot) + '$' + candidate.substring(dot + 1);
            }
        }
    }

    public static Class<?> findClassIfExists(String name, ClassLoader loader) {
        try {
            return findClass(name, loader);
        } catch (ClassNotFoundError e) {
            return null;
        }
    }

    // ── campi ───────────────────────────────────────────────────────────────

    public static Field findField(Class<?> clazz, String name) {
        String key = System.identityHashCode(clazz) + "|" + clazz.getName() + "#" + name;
        Field cached = FIELDS.get(key);
        if (cached != null && cached.getDeclaringClass().isAssignableFrom(clazz)) return cached;
        if (NO_FIELD.contains(key)) throw new NoSuchFieldError(clazz.getName() + "#" + name);
        for (Class<?> c = clazz; c != null; c = c.getSuperclass()) {
            try {
                Field field = c.getDeclaredField(name);
                field.setAccessible(true);
                FIELDS.put(key, field);
                return field;
            } catch (NoSuchFieldException ignored) {}
        }
        NO_FIELD.add(key);
        throw new NoSuchFieldError(clazz.getName() + "#" + name);
    }

    public static Field findFieldIfExists(Class<?> clazz, String name) {
        try {
            return findField(clazz, name);
        } catch (NoSuchFieldError e) {
            return null;
        }
    }

    private static Object read(Field field, Object target) {
        try {
            return field.get(target);
        } catch (IllegalAccessException e) {
            throw new IllegalAccessError(e.getMessage());
        }
    }

    private static void write(Field field, Object target, Object value) {
        try {
            field.set(target, value);
        } catch (IllegalAccessException e) {
            throw new IllegalAccessError(e.getMessage());
        }
    }

    public static Object getObjectField(Object o, String name) { return read(findField(o.getClass(), name), o); }

    public static void setObjectField(Object o, String name, Object v) { write(findField(o.getClass(), name), o, v); }

    public static int getIntField(Object o, String name) { return (int) number(getObjectField(o, name)); }

    public static long getLongField(Object o, String name) { Object v = getObjectField(o, name); return v instanceof Long ? (Long) v : (long) number(v); }

    public static float getFloatField(Object o, String name) { return (float) number(getObjectField(o, name)); }

    /** Come Field.getInt/getFloat...: un campo piu' stretto (int, short, char) si legge anche come tipo piu' largo. */
    private static double number(Object value) {
        if (value instanceof Character) return (Character) value;
        return ((Number) value).doubleValue();
    }

    public static boolean getBooleanField(Object o, String name) { return (Boolean) getObjectField(o, name); }

    public static void setIntField(Object o, String name, int v) { setObjectField(o, name, v); }

    public static void setLongField(Object o, String name, long v) { setObjectField(o, name, v); }

    public static void setFloatField(Object o, String name, float v) { setObjectField(o, name, v); }

    public static void setBooleanField(Object o, String name, boolean v) { setObjectField(o, name, v); }

    public static Object getStaticObjectField(Class<?> c, String name) { return read(findField(c, name), null); }

    public static void setStaticObjectField(Class<?> c, String name, Object v) { write(findField(c, name), null, v); }

    public static int getStaticIntField(Class<?> c, String name) { return (Integer) getStaticObjectField(c, name); }

    public static boolean getStaticBooleanField(Class<?> c, String name) { return (Boolean) getStaticObjectField(c, name); }

    public static void setStaticIntField(Class<?> c, String name, int v) { setStaticObjectField(c, name, v); }

    public static void setStaticBooleanField(Class<?> c, String name, boolean v) { setStaticObjectField(c, name, v); }

    // ── metodi ──────────────────────────────────────────────────────────────

    private static Class<?>[] types(ClassLoader loader, Object[] specs, int count) {
        Class<?>[] out = new Class<?>[count];
        for (int i = 0; i < count; i++) {
            Object spec = specs[i];
            if (spec instanceof Class<?> c) out[i] = c;
            else if (spec instanceof String s) out[i] = findClass(s, loader);
            else throw new IllegalArgumentException("Parameter type must be Class or String: " + spec);
        }
        return out;
    }

    private static String describe(Class<?> clazz, String name, Class<?>[] types) {
        return clazz.getName() + "#" + name + Arrays.toString(types);
    }

    /** Solo i metodi dichiarati in questa classe, con i tipi esatti. */
    public static Method findMethodExact(Class<?> clazz, String name, Object... parameterTypes) {
        Class<?>[] types = types(clazz.getClassLoader(), parameterTypes, parameterTypes.length);
        try {
            Method method = clazz.getDeclaredMethod(name, types);
            method.setAccessible(true);
            return method;
        } catch (NoSuchMethodException e) {
            throw new NoSuchMethodError(describe(clazz, name, types));
        }
    }

    public static Method findMethodExactIfExists(Class<?> clazz, String name, Object... parameterTypes) {
        try {
            return findMethodExact(clazz, name, parameterTypes);
        } catch (NoSuchMethodError | ClassNotFoundError e) {
            return null;
        }
    }

    public static XC_MethodHook.Unhook findAndHookMethod(Class<?> clazz, String name, Object... typesAndCallback) {
        XC_MethodHook callback = callback(typesAndCallback);
        Class<?>[] types = types(clazz.getClassLoader(), typesAndCallback, typesAndCallback.length - 1);
        return XposedBridge.hookMethod(findMethodExact(clazz, name, (Object[]) types), callback);
    }

    public static XC_MethodHook.Unhook findAndHookMethod(String className, ClassLoader loader, String name,
                                                         Object... typesAndCallback) {
        return findAndHookMethod(findClass(className, loader), name, typesAndCallback);
    }

    public static XC_MethodHook.Unhook findAndHookConstructor(Class<?> clazz, Object... typesAndCallback) {
        XC_MethodHook callback = callback(typesAndCallback);
        Class<?>[] types = types(clazz.getClassLoader(), typesAndCallback, typesAndCallback.length - 1);
        try {
            return XposedBridge.hookMethod(clazz.getDeclaredConstructor(types), callback);
        } catch (NoSuchMethodException e) {
            throw new NoSuchMethodError(describe(clazz, "<init>", types));
        }
    }

    public static XC_MethodHook.Unhook findAndHookConstructor(String className, ClassLoader loader,
                                                              Object... typesAndCallback) {
        return findAndHookConstructor(findClass(className, loader), typesAndCallback);
    }

    private static XC_MethodHook callback(Object[] typesAndCallback) {
        if (typesAndCallback.length == 0 || !(typesAndCallback[typesAndCallback.length - 1] instanceof XC_MethodHook c)) {
            throw new IllegalArgumentException("No callback defined");
        }
        return c;
    }

    /** Quanto bene gli argomenti entrano in questi parametri: -1 = no, piu' alto = piu' preciso. */
    private static int score(Class<?>[] parameters, Object[] args) {
        if (parameters.length != args.length) return -1;
        int total = 0;
        for (int i = 0; i < args.length; i++) {
            Class<?> p = parameters[i];
            if (args[i] == null) {
                if (p.isPrimitive()) return -1;
                continue;
            }
            Class<?> actual = args[i].getClass();
            Class<?> boxed = p.isPrimitive() ? BOXED.get(p) : p;
            if (boxed == actual) total += 100;
            else if (boxed.isAssignableFrom(actual)) total += 50;
            else if (p.isPrimitive() && widens(actual, p)) total += 10;
            else return -1;
        }
        return total;
    }

    private static boolean widens(Class<?> from, Class<?> to) {
        int a = rank(from), b = rank(BOXED.get(to));
        return a > 0 && b > 0 && a < b;
    }

    private static int rank(Class<?> c) {
        if (c == Byte.class) return 1;
        if (c == Short.class || c == Character.class) return 2;
        if (c == Integer.class) return 3;
        if (c == Long.class) return 4;
        if (c == Float.class) return 5;
        if (c == Double.class) return 6;
        return 0;
    }

    /** La scelta dipende solo da classe, nome e tipi degli argomenti: si cerca una volta sola. */
    private static Method findMethodBestMatch(Class<?> clazz, String name, Object[] args) {
        List<Object> key = new ArrayList<>(args.length + 2);
        key.add(clazz);
        key.add(name);
        for (Object arg : args) key.add(arg == null ? null : arg.getClass());
        Method cached = METHODS.get(key);
        if (cached != null) return cached;
        // anche il "non c'e'" si ricorda: prima ogni chiamata a un metodo assente rifaceva tutta la ricerca
        NoSuchMethodError missing = MISSING_METHODS.get(key);
        if (missing != null) throw missing;
        Method found;
        try {
            found = searchMethod(clazz, name, args);
        } catch (NoSuchMethodError e) {
            MISSING_METHODS.put(key, e);
            throw e;
        }
        METHODS.put(key, found);
        return found;
    }

    private static Method searchMethod(Class<?> clazz, String name, Object[] args) {
        Method best = null;
        int bestScore = -1;
        for (Class<?> c = clazz; c != null; c = c.getSuperclass()) {
            for (Method m : c.getDeclaredMethods()) {
                if (!m.getName().equals(name)) continue;
                int s = score(m.getParameterTypes(), args);
                if (s > bestScore) {
                    best = m;
                    bestScore = s;
                }
            }
        }
        // metodi predefiniti delle interfacce
        if (best == null) {
            for (Method m : clazz.getMethods()) {
                if (m.getName().equals(name) && score(m.getParameterTypes(), args) > bestScore) {
                    best = m;
                    bestScore = score(m.getParameterTypes(), args);
                }
            }
        }
        if (best == null) throw new NoSuchMethodError(clazz.getName() + "#" + name + " " + Arrays.toString(args));
        best.setAccessible(true);
        return best;
    }

    private static Object invoke(Method method, Object target, Object[] args) {
        try {
            return method.invoke(target, args);
        } catch (IllegalAccessException e) {
            throw new IllegalAccessError(e.getMessage());
        } catch (InvocationTargetException e) {
            throw new InvocationTargetError(e.getCause());
        }
    }

    public static Object callMethod(Object target, String name, Object... args) {
        if (args == null) args = new Object[]{null};
        return invoke(findMethodBestMatch(target.getClass(), name, args), target, args);
    }

    public static Object callStaticMethod(Class<?> clazz, String name, Object... args) {
        if (args == null) args = new Object[]{null};
        return invoke(findMethodBestMatch(clazz, name, args), null, args);
    }

    public static Object newInstance(Class<?> clazz, Object... args) {
        if (args == null) args = new Object[]{null};
        Constructor<?> best = null;
        int bestScore = -1;
        for (Constructor<?> c : clazz.getDeclaredConstructors()) {
            int s = score(c.getParameterTypes(), args);
            if (s > bestScore) {
                best = c;
                bestScore = s;
            }
        }
        if (best == null) throw new NoSuchMethodError(clazz.getName() + "#<init> " + Arrays.toString(args));
        best.setAccessible(true);
        try {
            return best.newInstance(args);
        } catch (IllegalAccessException e) {
            throw new IllegalAccessError(e.getMessage());
        } catch (InvocationTargetException e) {
            throw new InvocationTargetError(e.getCause());
        } catch (InstantiationException e) {
            throw new InstantiationError(e.getMessage());
        }
    }

    // ── valori aggiunti agli oggetti ────────────────────────────────────────

    public static Object setAdditionalInstanceField(Object o, String key, Object value) {
        synchronized (EXTRA) {
            return EXTRA.computeIfAbsent(o, k -> new HashMap<>()).put(key, value);
        }
    }

    public static Object getAdditionalInstanceField(Object o, String key) {
        synchronized (EXTRA) {
            Map<String, Object> map = EXTRA.get(o);
            return map == null ? null : map.get(key);
        }
    }

    public static Object removeAdditionalInstanceField(Object o, String key) {
        synchronized (EXTRA) {
            Map<String, Object> map = EXTRA.get(o);
            return map == null ? null : map.remove(key);
        }
    }
}
