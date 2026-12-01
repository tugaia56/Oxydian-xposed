package it.tugaia56.test102;

import java.util.ArrayList;
import java.util.List;

import it.tugaia56.obsidian.xposed.bridge.XC_MethodHook;
import it.tugaia56.obsidian.xposed.bridge.XposedBridge;
import it.tugaia56.obsidian.xposed.bridge.XposedHelpers;

/** Prove del ponte: classi finte nostre, agganciate e controllate una per una. */
final class SelfTest {

    static class Base {
        private String secret = "base";
        String hello(String who) { return "ciao " + who; }
    }

    static class Target extends Base {
        private int counter;
        private float ratio = 1.5f;
        private boolean flag;
        static int total = 7;
        String name;

        Target() { this.name = "vuoto"; }

        Target(String name) { this.name = name; }

        String join(String a, String b) { counter++; return a + b; }

        int twice(int v) { return v * 2; }

        static String stat(String s) { return "[" + s + "]"; }

        String boom() { throw new IllegalStateException("boom"); }

        String boom2() { throw new IllegalStateException("boom2"); }

        String safe(String s) { return "safe " + s; }

        String safe2(String s) { return "safe2 " + s; }

        String over(int v) { return "int " + v; }

        String over(String v) { return "string " + v; }

        String extra(String v) { return v; }

        String original(String v) { return "orig " + v; }

        String temp() { return "originale"; }

        String order(String v) { return v; }

        static class Inner {}
    }

    private static final List<String> failures = new ArrayList<>();
    private static int checks;

    private static void check(String what, Object expected, Object actual) {
        checks++;
        if (!java.util.Objects.equals(expected, actual)) failures.add(what + ": atteso " + expected + ", avuto " + actual);
    }

    private interface Step { void run() throws Throwable; }

    private static void step(String what, Step s) {
        try {
            s.run();
        } catch (Throwable t) {
            checks++;
            failures.add(what + ": " + t);
        }
    }

    static void run() {
        Class<?> T = Target.class;

        step("prima/dopo", () -> {
            XposedHelpers.findAndHookMethod(T, "join", String.class, "java.lang.String", new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam p) { p.args[0] = "X"; }
                @Override protected void afterHookedMethod(MethodHookParam p) { p.setResult(p.getResult() + "!"); }
            });
            Target t = new Target();
            check("argomenti e risultato cambiati", "Xb!", t.join("a", "b"));
            check("originale chiamato", 1, t.counter);
        });

        step("salto originale", () -> {
            XposedBridge.hookAllMethods(T, "twice", new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam p) { p.setResult(99); }
            });
            check("setResult prima", 99, new Target().twice(5));
        });

        step("statico", () -> {
            XposedHelpers.findAndHookMethod(T, "stat", String.class, new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam p) {
                    p.setResult((p.thisObject == null ? "S" : "?") + p.getResult());
                }
            });
            check("metodo statico", "S[a]", Target.stat("a"));
        });

        step("eccezione originale", () -> {
            final Throwable[] seen = new Throwable[1];
            XposedBridge.hookAllMethods(T, "boom", new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam p) { seen[0] = p.getThrowable(); }
            });
            String message = null;
            try { new Target().boom(); } catch (IllegalStateException e) { message = e.getMessage(); }
            check("eccezione arriva al chiamante", "boom", message);
            check("la mod la vede", true, seen[0] != null);
        });

        step("eccezione sostituita", () -> {
            XposedBridge.hookAllMethods(T, "boom2", new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam p) { p.setResult("salvato"); }
            });
            check("setResult dopo un errore", "salvato", new Target().boom2());
        });

        step("errore nella mod", () -> {
            XposedBridge.hookAllMethods(T, "safe", new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam p) { throw new RuntimeException("mod rotta (voluto)"); }
            });
            XposedBridge.hookAllMethods(T, "safe2", new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam p) {
                    p.setResult("sbagliato");
                    throw new RuntimeException("mod rotta (voluto)");
                }
            });
            check("errore prima: l'app continua", "safe a", new Target().safe("a"));
            check("errore dopo: risultato conservato", "safe2 a", new Target().safe2("a"));
        });

        step("tutti i metodi", () -> check("due versioni agganciate", 2,
                XposedBridge.hookAllMethods(T, "over", new XC_MethodHook() {}).size()));

        step("costruttori", () -> {
            XposedHelpers.findAndHookConstructor(T, String.class, new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam p) { p.args[0] = "nuovo " + p.args[0]; }
                @Override protected void afterHookedMethod(MethodHookParam p) { ((Target) p.thisObject).counter = 42; }
            });
            Target t = new Target("a");
            check("argomento del costruttore", "nuovo a", t.name);
            check("oggetto del costruttore", 42, t.counter);
            check("hookAllConstructors", 2, XposedBridge.hookAllConstructors(T, new XC_MethodHook() {}).size());
        });

        step("valori extra", () -> {
            XposedBridge.hookAllMethods(T, "extra", new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam p) { p.setObjectExtra("k", "v"); }
                @Override protected void afterHookedMethod(MethodHookParam p) { p.setResult(p.getObjectExtra("k")); }
            });
            check("setObjectExtra", "v", new Target().extra("z"));
        });

        step("originale diretto", () -> {
            XposedBridge.hookAllMethods(T, "original", new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam p) { p.setResult("finto"); }
            });
            Target t = new Target();
            check("agganciato", "finto", t.original("a"));
            check("invokeOriginalMethod", "orig a", XposedBridge.invokeOriginalMethod(
                    XposedHelpers.findMethodExact(T, "original", String.class), t, new Object[]{"a"}));
        });

        step("togliere l'aggancio", () -> {
            XC_MethodHook.Unhook u = XposedHelpers.findAndHookMethod(T, "temp", new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam p) { p.setResult("agganciato"); }
            });
            check("prima di togliere", "agganciato", new Target().temp());
            u.unhook();
            check("dopo aver tolto", "originale", new Target().temp());
        });

        step("priorita", () -> {
            for (int priority : new int[]{10, 90}) {
                XposedHelpers.findAndHookMethod(T, "order", String.class, new XC_MethodHook(priority) {
                    @Override protected void beforeHookedMethod(MethodHookParam p) { p.args[0] = p.args[0] + "," + priority; }
                });
            }
            check("prima la piu' alta", "0,90,10", new Target().order("0"));
        });

        step("campi", () -> {
            Target t = new Target();
            check("campo privato della classe base", "base", XposedHelpers.getObjectField(t, "secret"));
            XposedHelpers.setObjectField(t, "secret", "nuovo");
            check("campo scritto", "nuovo", XposedHelpers.getObjectField(t, "secret"));
            XposedHelpers.setIntField(t, "counter", 5);
            check("int", 5, XposedHelpers.getIntField(t, "counter"));
            check("float", 1.5f, XposedHelpers.getFloatField(t, "ratio"));
            XposedHelpers.setBooleanField(t, "flag", true);
            check("boolean", true, XposedHelpers.getBooleanField(t, "flag"));
            check("statico", 7, XposedHelpers.getStaticIntField(T, "total"));
            XposedHelpers.setStaticIntField(T, "total", 8);
            check("statico scritto", 8, XposedHelpers.getStaticObjectField(T, "total"));
        });

        step("chiamate", () -> {
            Target t = new Target();
            XposedHelpers.setAdditionalInstanceField(t, "a", "b");
            check("campo aggiunto", "b", XposedHelpers.getAdditionalInstanceField(t, "a"));
            XposedHelpers.removeAdditionalInstanceField(t, "a");
            check("campo tolto", null, XposedHelpers.getAdditionalInstanceField(t, "a"));
            check("metodo ereditato", "ciao tu", XposedHelpers.callMethod(t, "hello", "tu"));
            check("scelta per int", "int 3", XposedHelpers.callMethod(t, "over", 3));
            check("scelta per testo", "string x", XposedHelpers.callMethod(t, "over", "x"));
            check("argomento nullo", "ciao null", XposedHelpers.callMethod(t, "hello", (Object) null));
            check("metodo statico", "S[q]", XposedHelpers.callStaticMethod(T, "stat", "q"));
            check("newInstance", "nuovo z", ((Target) XposedHelpers.newInstance(T, "z")).name);
            check("libreria di sistema", "7", XposedHelpers.callStaticMethod(String.class, "valueOf", 7));
            String wrapped = null;
            try { XposedHelpers.callMethod(t, "boom"); } catch (XposedHelpers.InvocationTargetError e) { wrapped = e.getCause().getMessage(); }
            check("errore del metodo chiamato", "boom", wrapped);
        });

        step("classi", () -> {
            ClassLoader l = SelfTest.class.getClassLoader();
            check("primitiva", int.class, XposedHelpers.findClass("int", l));
            check("vettore", String[].class, XposedHelpers.findClass("java.lang.String[]", l));
            check("interna col punto", Target.Inner.class,
                    XposedHelpers.findClass("it.tugaia56.test102.SelfTest.Target.Inner", l));
            check("classe mancante", null, XposedHelpers.findClassIfExists("non.esiste.Classe", l));
        });

        XposedBridge.log("PONTE: " + (checks - failures.size()) + "/" + checks + " controlli riusciti");
        for (String f : failures) XposedBridge.log("PONTE FALLITO: " + f);
    }
}
