package it.tugaia56.obsidian.ui.fragments;

import android.os.Bundle;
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
import it.tugaia56.obsidian.ui.adapters.ListWidgetAdapter;
import it.tugaia56.obsidian.utils.AppUtils;
import it.tugaia56.obsidian.utils.DstFabricatedUtil;
import it.tugaia56.obsidian.utils.ObsidianPrefs;
import it.tugaia56.obsidian.utils.ObsidianTheme;

/** I due pulsanti sotto la barra del volume (Impostazioni e Sottotitoli): colore e forma scelti separatamente. */
public class VolumeButtonsFragment extends Fragment {

    private static final String PREF_RVD = "DST_PRESET_RVD";   // vecchio "Tondo": si legge ancora
    private static final String PREF_SVD = "DST_PRESET_SVD";   // il colore scelto si salva qui
    private static final String PREF_SHAPE = "DST_VOL_BTN_SHAPE";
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
        String[] shapes = getResources().getStringArray(R.array.vol_btn_shape_names);
        int color = colorIndex(), shape = Math.max(0, Math.min(shapes.length - 1, shapeIndex()));

        List<Object> rows = new ArrayList<>();
        rows.add(new ListWidgetAdapter.ListItem(getString(R.string.vol_btn_color),
                color < 0 ? getString(R.string.vol_btn_original) : colors[color],
                () -> choose(R.string.vol_btn_color, colors, color, which -> {
                    ObsidianPrefs.putInt(PREF_SHAPE, shape);   // la forma resta quella che si vedeva
                    ObsidianPrefs.putString(PREF_SVD, "DSTSVD" + COLORS[which]);
                    ObsidianPrefs.remove(PREF_RVD);
                })));
        // nessuna scelta (dopo "Originale"): la riga dice "Originale", non la forma di ripiego
        boolean shapeOriginal = ObsidianPrefs.getInt(PREF_SHAPE, -1) < 0 && preset().isEmpty();
        rows.add(new ListWidgetAdapter.ListItem(getString(R.string.vol_btn_shape),
                shapeOriginal ? getString(R.string.vol_btn_original) : shapes[shape],
                () -> choose(R.string.vol_btn_shape, shapes, shapeOriginal ? -1 : shape, which -> {
                    ObsidianPrefs.putInt(PREF_SHAPE, which);
                    // la forma la disegna il modulo: senza un colore scelto si parte dall'accento
                    if (preset().isEmpty()) ObsidianPrefs.putString(PREF_SVD, "DSTSVDAccent");
                })));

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
                    ObsidianPrefs.remove(PREF_SHAPE);
                    saved();
                })
                .setNegativeButton(R.string.close, null)
                .show());
    }

    private void saved() {
        DstFabricatedUtil.saveBootProps();   // lette da SystemUI all'avvio
        rebuild();
        AppUtils.showRestartReminder(requireContext());
    }
}
