package it.tugaia56.obsidian.xposed.hooks.systemui;

import static it.tugaia56.obsidian.xposed.XPrefs.Xprefs;

import android.app.Dialog;
import android.content.ComponentName;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Resources;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import it.tugaia56.obsidian.BuildConfig;
import it.tugaia56.obsidian.R;
import it.tugaia56.obsidian.utils.Constants;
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
    private static final String[] NUMBERS = {"One", "Two", "Three", "Four"};

    private final Handler mMain = new Handler(Looper.getMainLooper());
    private volatile Object mFactory;
    private Dialog mDialog;

    public QsFolderMod(Context context) { super(context); }

    @Override public void updatePrefs(String... key) {}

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
        note(ok + " hooks installed");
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
        int page = color(r, "background_dark", 0xFF1B2029), tileColor = color(r, "button_material_dark", 0xFF242832);
        int accent = 0xFF000000 | AccentUtil.systemAccent();

        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        int pad = (int) (18 * dp);
        box.setPadding(pad, pad, pad, pad);
        GradientDrawable background = new GradientDrawable();
        background.setColor(page);
        background.setCornerRadius(28 * dp);
        background.setStroke(Math.round(1.5f * dp), accent);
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
                for (Cell cell : cells) update(context, cell, accent, tileColor);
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

    private void update(Context context, Cell cell, int accent, int tileColor) {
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
