package it.tugaia56.obsidian.ui.fragments;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.TypedValue;
import android.widget.Checkable;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.ConcatAdapter;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.ArrayList;
import java.util.List;

import it.tugaia56.obsidian.R;
import it.tugaia56.obsidian.ui.adapters.GroupUtils;
import org.greenrobot.eventbus.EventBus;
import org.greenrobot.eventbus.Subscribe;

import it.tugaia56.obsidian.ui.activity.MainActivity;
import it.tugaia56.obsidian.ui.adapters.ListWidgetAdapter;
import it.tugaia56.obsidian.ui.events.ColorSelectedEvent;
import it.tugaia56.obsidian.utils.AppUtils;
import it.tugaia56.obsidian.utils.DstFabricatedUtil;
import it.tugaia56.obsidian.utils.ObsidianPrefs;
import it.tugaia56.obsidian.utils.ObsidianTheme;

/** I due pulsanti sotto la barra del volume (Impostazioni e Sottotitoli): colore e forma scelti separatamente. */
public class VolumeButtonsFragment extends Fragment {

    private static final String PREF_RVD = "DST_PRESET_RVD";   // vecchio "Tondo": si legge ancora
    private static final String PREF_SVD = "DST_PRESET_SVD";   // il colore scelto si salva qui
    private static final String PREF_SHAPE = "DST_VOL_BTN_SHAPE";
    private static final String PREF_GEAR = "DST_VOL_GEAR_COLOR";
    private static final String PREF_ICON_MODE = "DST_VOL_BTN_ICON_MODE";     // 0 originale, 1 accento, 2 scelto
    private static final String PREF_ICON_COLOR = "DST_VOL_BTN_ICON_COLOR";
    private static final int DIALOG_ICON = PREF_ICON_COLOR.hashCode();
    private static final String[] COLORS = {"Accent", "AccentShade", "DarkGray", "LightGray",
            "White", "Outlined", "SemiTrasp", "OutlinedTrasp"};

    private RecyclerView mRv;

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        RecyclerView rv = new RecyclerView(requireContext());
        rv.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        rv.setLayoutManager(new LinearLayoutManager(requireContext()));
        rv.setPadding(0, 12, 0, 24);
        rv.setClipToPadding(false);
        return rv;
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        mRv = (RecyclerView) view;
        rebuild();
    }

    /** La scelta salvata, "DSTSVD..." o la vecchia "DSTRVD..."; vuota = pulsanti originali. */
    private static String preset() {
        String svd = ObsidianPrefs.getString(PREF_SVD, "");
        return svd.isEmpty() ? ObsidianPrefs.getString(PREF_RVD, "") : svd;
    }

    private static int colorIndex() {
        String p = preset();
        for (int i = 0; i < COLORS.length; i++) {
            if (p.length() > 6 && p.substring(6).equals(COLORS[i])) return i;
        }
        return -1;
    }

    /** 0 = tonda ... 4 = squadrata. Senza scelta: tonda con le vecchie scelte "Tondo", poco arrotondata con "Squadrato". */
    private static int shapeIndex() {
        int saved = ObsidianPrefs.getInt(PREF_SHAPE, -1);
        if (saved >= 0) return saved;
        return preset().startsWith("DSTRVD") ? 0 : 3;
    }

    private void rebuild() {
        String[] colors = getResources().getStringArray(R.array.vol_btn_color_names);
        String[] shapes = getResources().getStringArray(R.array.vol_btn_button_shape_names);
        int color = colorIndex(), shape = Math.max(0, Math.min(shapes.length - 1, shapeIndex()));

        List<Object> rows = new ArrayList<>();
        rows.add(new ListWidgetAdapter.ListItem(getString(R.string.vol_btn_color),
                color < 0 ? getString(R.string.vol_btn_original) : colors[color],
                () -> choose(R.string.vol_btn_color, colors, color, which -> {
                    ObsidianPrefs.putString(PREF_SVD, "DSTSVD" + COLORS[which]);
                    ObsidianPrefs.remove(PREF_RVD);
                })));
        // nessuna scelta (dopo "Originale"): la riga dice "Originale", non la forma di ripiego
        boolean shapeOriginal = ObsidianPrefs.getInt(PREF_SHAPE, -1) < 0;
        rows.add(new ListWidgetAdapter.ListItem(getString(R.string.vol_btn_shape),
                shapeOriginal ? getString(R.string.vol_btn_original) : shapes[shape],
                () -> chooseShape(shapes, shapeOriginal ? -1 : shape, which -> {
                    ObsidianPrefs.putInt(PREF_SHAPE, which);
                })));

        boolean gearLike = ObsidianPrefs.getBoolean(PREF_GEAR, false);
        String[] gearNames = {getString(R.string.vol_btn_gear_stock), getString(R.string.vol_btn_gear_like)};
        rows.add(new ListWidgetAdapter.ListItem(getString(R.string.vol_btn_gear), gearNames[gearLike ? 1 : 0],
                () -> chooseGear(gearNames, gearLike ? 1 : 0)));

        int iconMode = Math.max(0, Math.min(2, ObsidianPrefs.getInt(PREF_ICON_MODE, 0)));
        String[] iconNames = {getString(R.string.vol_btn_original), getString(R.string.pin_style_accent),
                getString(R.string.pin_style_custom)};
        rows.add(new ListWidgetAdapter.ListItem(getString(R.string.vol_btn_icon_color), iconNames[iconMode],
                () -> chooseIcon(iconNames, iconMode)));

        List<RecyclerView.Adapter<?>> chain = new ArrayList<>();
        GroupUtils.addGroup(chain, rows);
        mRv.setAdapter(new ConcatAdapter(chain.toArray(new RecyclerView.Adapter<?>[0])));
    }

    private interface Choice { void save(int which); }

    private void choose(int title, String[] names, int current, Choice choice) {
        final int[] selected = {current};
        ObsidianTheme.themeDialog(new MaterialAlertDialogBuilder(requireContext())
                .setTitle(title)
                .setSingleChoiceItems(names, current, (d, which) -> selected[0] = which)
                .setPositiveButton(R.string.apply, (d, w) -> {
                    if (selected[0] < 0) return;
                    choice.save(selected[0]);
                    saved();
                })
                .setNeutralButton(R.string.vol_btn_original, (d, w) -> {
                    ObsidianPrefs.remove(PREF_SVD);
                    ObsidianPrefs.remove(PREF_RVD);
                    saved();
                })
                .setNegativeButton(R.string.close, null)
                .show());
    }

    /** Riga del dialogo forme: spunta a sinistra, nome, disegno bianco della forma a destra. */
    private static final class ShapeRow extends LinearLayout implements Checkable {
        final android.widget.RadioButton radio;
        final android.widget.TextView text;
        final ImageView shape;

        ShapeRow(Context c) {
            super(c);
            setOrientation(HORIZONTAL);
            setGravity(Gravity.CENTER_VERTICAL);
            int pad = dp(c, 20);
            setPadding(pad, dp(c, 6), pad, dp(c, 6));
            radio = new android.widget.RadioButton(c);
            radio.setClickable(false);
            radio.setFocusable(false);
            addView(radio, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(c, 44)));
            text = new android.widget.TextView(c);
            text.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
            text.setTextColor(Color.WHITE);
            text.setGravity(Gravity.CENTER_VERTICAL);
            text.setPadding(dp(c, 8), 0, 0, 0);
            addView(text, new LayoutParams(0, dp(c, 44), 1f));
            shape = new ImageView(c);
            addView(shape, new LayoutParams(dp(c, 44), dp(c, 36)));
        }

        @Override public void setChecked(boolean checked) { radio.setChecked(checked); }
        @Override public boolean isChecked() { return radio.isChecked(); }
        @Override public void toggle() { radio.toggle(); }
    }

    private static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    /** Disegno bianco della forma (raggi in proporzione a quelli dei pulsanti veri). */
    private static GradientDrawable shapeDrawing(Context c, int index) {
        float[] radiusDp = {0f, 10f, 8f, 5f, 2f};   // 0 = cerchio
        GradientDrawable d = new GradientDrawable();
        d.setColor(Color.TRANSPARENT);
        d.setStroke(dp(c, 2), Color.WHITE);   // solo il bordo, 2 dp
        if (index <= 0) {
            d.setShape(GradientDrawable.OVAL);
            d.setSize(dp(c, 32), dp(c, 32));
        } else {
            d.setShape(GradientDrawable.RECTANGLE);
            d.setCornerRadius(dp(c, radiusDp[Math.min(index, radiusDp.length - 1)]));
            d.setSize(dp(c, 40), dp(c, 32));
        }
        return d;
    }

    private void chooseShape(String[] names, int current, Choice choice) {
        final int[] selected = {current};
        android.widget.ArrayAdapter<String> adapter = new android.widget.ArrayAdapter<String>(requireContext(),
                android.R.layout.simple_list_item_single_choice, names) {
            @NonNull @Override public View getView(int position, @Nullable View convertView, @NonNull ViewGroup parent) {
                ShapeRow row = convertView instanceof ShapeRow ? (ShapeRow) convertView : new ShapeRow(getContext());
                row.text.setText(getItem(position));
                row.shape.setImageDrawable(shapeDrawing(getContext(), position));
                return row;
            }
        };
        ObsidianTheme.themeDialog(new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.vol_btn_shape)
                .setSingleChoiceItems(adapter, current, (d, which) -> selected[0] = which)
                .setPositiveButton(R.string.apply, (d, w) -> {
                    if (selected[0] < 0) return;
                    choice.save(selected[0]);
                    saved();
                })
                .setNeutralButton(R.string.vol_btn_original, (d, w) -> {
                    ObsidianPrefs.remove(PREF_SHAPE);
                    saved();
                })
                .setNegativeButton(R.string.close, null)
                .show());
    }

    private void chooseGear(String[] names, int current) {
        final int[] selected = {current};
        ObsidianTheme.themeDialog(new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.vol_btn_gear)
                .setSingleChoiceItems(names, current, (d, which) -> selected[0] = which)
                .setPositiveButton(R.string.apply, (d, w) -> {
                    ObsidianPrefs.putBoolean(PREF_GEAR, selected[0] == 1);
                    saved();
                })
                .setNegativeButton(R.string.close, null)
                .show());
    }

    private void chooseIcon(String[] names, int current) {
        final int[] selected = {current};
        ObsidianTheme.themeDialog(new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.vol_btn_icon_color)
                .setSingleChoiceItems(names, current, (d, which) -> selected[0] = which)
                .setPositiveButton(R.string.apply, (d, w) -> {
                    if (selected[0] == 2) {   // il colore si salva quando e' scelto nel selettore
                        if (getActivity() instanceof MainActivity) {
                            ((MainActivity) getActivity()).showColorPickerDialog(DIALOG_ICON,
                                    ObsidianPrefs.getInt(PREF_ICON_COLOR, Color.WHITE), false, true, true);
                        }
                        return;
                    }
                    ObsidianPrefs.putInt(PREF_ICON_MODE, selected[0]);
                    saved();
                })
                .setNegativeButton(R.string.close, null)
                .show());
    }

    @Override
    public void onStart() {
        super.onStart();
        EventBus.getDefault().register(this);
    }

    @Override
    public void onStop() {
        EventBus.getDefault().unregister(this);
        super.onStop();
    }

    @Subscribe
    public void onColorSelected(ColorSelectedEvent event) {
        if (event.dialogId() != DIALOG_ICON || mRv == null) return;
        ObsidianPrefs.putInt(PREF_ICON_COLOR, event.color());
        ObsidianPrefs.putInt(PREF_ICON_MODE, 2);
        saved();
    }

    private void saved() {
        DstFabricatedUtil.saveBootProps();   // lette da SystemUI all'avvio
        rebuild();
        AppUtils.showRestartReminder(requireContext());
    }
}
