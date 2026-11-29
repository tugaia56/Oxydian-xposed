package it.tugaia56.obsidian.ui.fragments;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.ConcatAdapter;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.topjohnwu.superuser.Shell;

import java.util.ArrayList;
import java.util.List;

import it.tugaia56.obsidian.R;
import it.tugaia56.obsidian.ui.adapters.GroupUtils;
import it.tugaia56.obsidian.ui.adapters.ListWidgetAdapter;
import it.tugaia56.obsidian.ui.adapters.SectionTitleAdapter;
import it.tugaia56.obsidian.utils.ObsidianPrefs;
import it.tugaia56.obsidian.utils.ObsidianTheme;
import it.tugaia56.obsidian.xposed.hooks.sdmaid.SdMaidMod;

/**
 * SD Maid SE: stile della barra in basso (con le card) e dei pulsanti. Le scelte vengono scritte come proprieta' di
 * sistema, che la mod {@link SdMaidMod} legge dentro l'app. Serve la spunta su SD Maid nell'ambito di Oxydian in LSPosed.
 */
public class SdMaidFragment extends Fragment {

    private static final String PREF_BAR = "sdm_bar_style";
    private static final String PREF_BUTTONS = "sdm_button_style";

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
        applyProps(false);
    }

    private void rebuild() {
        List<RecyclerView.Adapter<?>> chain = new ArrayList<>();
        chain.add(new SectionTitleAdapter(List.of(getString(R.string.sdm_note))));
        List<Object> rows = new ArrayList<>();
        rows.add(row(R.string.sdm_bar_title, PREF_BAR, 1));
        rows.add(row(R.string.sdm_buttons_title, PREF_BUTTONS, 0));
        GroupUtils.addGroup(chain, rows);
        mRv.setAdapter(new ConcatAdapter(chain.toArray(new RecyclerView.Adapter<?>[0])));
    }

    private ListWidgetAdapter.ListItem row(int title, String pref, int def) {
        String[] names = getResources().getStringArray(R.array.sdm_style_entries);
        int current = Math.max(0, Math.min(names.length - 1, ObsidianPrefs.getInt(pref, def)));
        return new ListWidgetAdapter.ListItem(getString(title), names[current], () -> {
            final int[] sel = {current};
            ObsidianTheme.themeDialog(new MaterialAlertDialogBuilder(requireContext())
                    .setTitle(title)
                    .setSingleChoiceItems(names, current, (d, which) -> sel[0] = which)
                    .setPositiveButton(R.string.apply, (d, w) -> {
                        ObsidianPrefs.putInt(pref, sel[0]);
                        rebuild();
                        applyProps(true);
                    })
                    .setNegativeButton(R.string.close, null)
                    .show());
        });
    }

    /** Scrive le scelte; dopo una scelta chiude SD Maid, cosi' le ridisegna alla riapertura. */
    private void applyProps(boolean tell) {
        int bar = ObsidianPrefs.getInt(PREF_BAR, 1), buttons = ObsidianPrefs.getInt(PREF_BUTTONS, 0);
        String stop = tell ? "am force-stop " + SdMaidMod.PKG : "true";
        new Thread(() -> Shell.cmd("setprop " + SdMaidMod.PROP_BAR + " " + bar,
                "setprop " + SdMaidMod.PROP_BUTTONS + " " + buttons, stop).exec()).start();
        if (tell) Toast.makeText(requireContext(), R.string.sdm_applied, Toast.LENGTH_SHORT).show();
    }
}
