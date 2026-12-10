package it.tugaia56.obsidian.xposed.hooks.plus;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.net.Uri;
import android.os.Environment;
import android.os.FileObserver;
import android.os.Handler;
import android.os.Looper;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.view.View;
import android.view.Window;
import android.widget.Button;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import it.tugaia56.obsidian.xposed.bridge.XC_MethodHook;
import it.tugaia56.obsidian.xposed.bridge.XposedBridge;
import it.tugaia56.obsidian.xposed.bridge.XposedHelpers;
import it.tugaia56.obsidian.xposed.bridge.XC_LoadPackage;
import it.tugaia56.obsidian.xposed.XposedMods;

/**
 * Plus Messenger, "Salva tema": Plus salva solo in Android/data/.../Telegram/Themes, una cartella che i gestori file
 * non mostrano. Dopo il salvataggio si chiede dove metterne una copia: Download/Temi Plus o una cartella a scelta.
 * Non si aggancia il codice di Plus (i nomi cambiano a ogni versione): si guarda quando compare il file nella cartella.
 */
public class PlusSaveThemeMod extends XposedMods {

    private static final String TAG = "[ Obsidian ] PlusSaveThemeMod: ";
    private static final int REQUEST_FOLDER = 0x4F58;
    private static final String PREFS = "oxy_plus_theme";
    private static final String KEY_FOLDER = "folder";

    private final Handler main = new Handler(Looper.getMainLooper());
    private WeakReference<Activity> current = new WeakReference<>(null);
    private FileObserver observer;   // va tenuto, altrimenti smette di guardare
    private File pending;
    private String lastName = "";
    private long lastTime;

    public PlusSaveThemeMod(Context context) { super(context); }

    @Override public void updatePrefs(String... Key) {}

    @Override public boolean listensTo(String packageName) { return PlusPickerMod.PKG.equals(packageName); }

    private static boolean italian() { return "it".equals(Locale.getDefault().getLanguage()); }

    private static String text(String it, String en) { return italian() ? it : en; }

    private void startWatching(Context ctx) {
        if (observer != null) return;
        File base = ctx.getExternalFilesDir(null);
        if (base == null) return;
        File dir = new File(base, "Telegram/Themes");
        if (!dir.isDirectory() && !dir.mkdirs()) return;
        observer = new FileObserver(dir, FileObserver.CLOSE_WRITE | FileObserver.MOVED_TO) {
            @Override
            public void onEvent(int event, String name) {
                if (name == null || !name.toLowerCase(Locale.ROOT).endsWith(".xml")) return;
                main.post(() -> saved(new File(dir, name)));
            }
        };
        observer.startWatching();
        XposedBridge.log(TAG + "watching " + dir);
    }

    private void saved(File file) {
        long now = System.currentTimeMillis();
        if (file.getName().equals(lastName) && now - lastTime < 3000) return;   // un solo avviso per salvataggio
        lastName = file.getName();
        lastTime = now;
        // un attimo di attesa: Plus chiude la sua finestra "Salva tema" e mostra il suo avviso
        main.postDelayed(() -> ask(file), 600);
    }

    private Uri lastFolder(Activity activity) {
        String s = activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_FOLDER, null);
        return s == null ? null : Uri.parse(s);
    }

    private static String folderLabel(Uri tree) {
        String id = DocumentsContract.getTreeDocumentId(tree);
        return id.startsWith("primary:") ? id.substring("primary:".length()) : id;
    }

    private void ask(File file) {
        Activity activity = current.get();
        if (activity == null || activity.isFinishing() || !file.isFile()) return;
        try {
            List<String> labels = new ArrayList<>();
            List<Runnable> actions = new ArrayList<>();
            labels.add("Download/Temi Plus");
            actions.add(() -> copyToDownload(activity, file));
            Uri last = lastFolder(activity);
            if (last != null) {
                labels.add(folderLabel(last));
                actions.add(() -> copyToFolder(activity, file, last));
            }
            labels.add(text("Scegli un'altra cartella…", "Choose another folder…"));
            actions.add(() -> {
                pending = file;
                activity.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION), REQUEST_FOLDER);
            });
            AlertDialog dialog = new AlertDialog.Builder(activity, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                    .setTitle(text("Copia del tema in…", "Copy the theme to…"))
                    .setItems(labels.toArray(new String[0]), (d, which) -> actions.get(which).run())
                    .setNegativeButton(text("No, grazie", "No, thanks"), null)
                    .show();
            style(activity, dialog);
        } catch (Throwable t) {
            XposedBridge.log(TAG + t);
        }
    }

    /** Stessi colori della finestra dei colori: sfondo del Theme, angoli tondi, bordo e tasto in accento. */
    private static void style(Context ctx, AlertDialog dialog) {
        int accent = PlusPickerMod.accent(ctx);
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(ctx.getColor(android.R.color.background_dark));
        shape.setCornerRadius(PlusPickerMod.dp(ctx, 16));
        it.tugaia56.obsidian.xposed.utils.GradientBorder.setStroke(shape, Math.max(1, PlusPickerMod.dp(ctx, 1.5f)), accent);
        Window window = dialog.getWindow();
        if (window != null) window.setBackgroundDrawable(new InsetDrawable(shape, PlusPickerMod.dp(ctx, 16)));
        // alcune versioni di Android danno uno sfondo anche al riquadro interno, che coprirebbe il nostro
        int id = ctx.getResources().getIdentifier("parentPanel", "id", "android");
        View panel = id == 0 ? null : dialog.findViewById(id);
        if (panel != null) panel.setBackground(null);
        Button no = dialog.getButton(AlertDialog.BUTTON_NEGATIVE);
        if (no != null) no.setTextColor(accent);
    }

    private static void write(File from, OutputStream out) throws java.io.IOException {
        try (InputStream in = new FileInputStream(from); OutputStream o = out) {
            byte[] buffer = new byte[8192];
            int n;
            while ((n = in.read(buffer)) > 0) o.write(buffer, 0, n);
        }
    }

    /** Il tema e, se c'e', la sua immagine di sfondo (Plus la salva accanto, con lo stesso nome + _wallpaper.jpg). */
    private static List<File> themeFiles(File xml) {
        List<File> files = new ArrayList<>();
        files.add(xml);
        File wallpaper = new File(xml.getParentFile(), xml.getName().replaceFirst("(?i)\\.xml$", "") + "_wallpaper.jpg");
        if (wallpaper.isFile()) files.add(wallpaper);
        return files;
    }

    private static String mime(File file) { return file.getName().endsWith(".jpg") ? "image/jpeg" : "text/xml"; }

    private void copyToDownload(Context ctx, File theme) {
        try {
            for (File file : themeFiles(theme)) {
            ContentValues values = new ContentValues();
            values.put(MediaStore.MediaColumns.DISPLAY_NAME, file.getName());
            values.put(MediaStore.MediaColumns.MIME_TYPE, mime(file));
            values.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Temi Plus");
            ContentResolver resolver = ctx.getContentResolver();
            Uri uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
            write(file, resolver.openOutputStream(uri));
            }
            done(ctx, "Download/Temi Plus");
        } catch (Throwable t) {
            failed(ctx, t);
        }
    }

    private void copyToFolder(Context ctx, File theme, Uri tree) {
        try {
            ContentResolver resolver = ctx.getContentResolver();
            Uri dir = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree));
            for (File file : themeFiles(theme)) {
                Uri doc = DocumentsContract.createDocument(resolver, dir, mime(file), file.getName());
                write(file, resolver.openOutputStream(doc));
            }
            done(ctx, folderLabel(tree));
        } catch (Throwable t) {
            failed(ctx, t);
        }
    }

    private static void done(Context ctx, String where) {
        Toast.makeText(ctx, text("Copiato in ", "Copied to ") + where, Toast.LENGTH_LONG).show();
    }

    private static void failed(Context ctx, Throwable t) {
        XposedBridge.log(TAG + t);
        Toast.makeText(ctx, text("Copia non riuscita", "Copy failed"), Toast.LENGTH_LONG).show();
    }

    private void folderChosen(Activity activity, int resultCode, Intent data) {
        File file = pending;
        pending = null;
        if (resultCode != Activity.RESULT_OK || data == null || data.getData() == null || file == null) return;
        Uri tree = data.getData();
        try {
            activity.getContentResolver().takePersistableUriPermission(tree,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        } catch (SecurityException ignored) {}
        activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_FOLDER, tree.toString()).apply();
        copyToFolder(activity, file, tree);
    }

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) throws Throwable {
        XposedHelpers.findAndHookMethod(Activity.class, "onResume", new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                try {
                    Activity activity = (Activity) param.thisObject;
                    current = new WeakReference<>(activity);
                    startWatching(activity);
                } catch (Throwable t) {
                    XposedBridge.log(TAG + t);
                }
            }
        });
        // la risposta del selettore di cartelle (i parametri di questo metodo cambiano tra le versioni di Android)
        XposedBridge.hookAllMethods(Activity.class, "dispatchActivityResult", new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                try {
                    int request = 0, result = 0, ints = 0;
                    Intent data = null;
                    for (Object arg : param.args) {
                        if (arg instanceof Integer) {
                            if (ints++ == 0) request = (Integer) arg;
                            else if (ints == 2) result = (Integer) arg;
                        } else if (arg instanceof Intent) {
                            data = (Intent) arg;
                        }
                    }
                    if (request == REQUEST_FOLDER) folderChosen((Activity) param.thisObject, result, data);
                } catch (Throwable t) {
                    XposedBridge.log(TAG + t);
                }
            }
        });
        XposedBridge.log(TAG + "hooks installed in " + PlusPickerMod.PKG);
    }
}
