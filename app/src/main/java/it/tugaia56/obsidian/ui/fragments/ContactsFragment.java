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
import com.topjohnwu.superuser.Shell;

import java.util.ArrayList;
import java.util.List;

import it.tugaia56.obsidian.R;
import it.tugaia56.obsidian.ui.adapters.GroupUtils;
import it.tugaia56.obsidian.ui.adapters.ListWidgetAdapter;
import it.tugaia56.obsidian.ui.adapters.SectionTitleAdapter;
import it.tugaia56.obsidian.utils.ObsidianTheme;
import it.tugaia56.obsidian.xposed.utils.CardStyle;

/**
 * Google Contatti. Il bordo delle card e' la scelta unica per tutte le app (la stessa di Oxydian Theme, valore di sistema
 * {@link CardStyle#KEY}). Serve la spunta su Contatti nell'ambito di Oxydian in LSPosed.
 */
public class ContactsFragment extends Fragment {

    private RecyclerView mRv;

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container,
                             Bundle savedInstanceState) {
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

    private void rebuild() {
        List<RecyclerView.Adapter<?>> chain = new ArrayList<>();
        chain.add(new SectionTitleAdapter(List.of(getString(R.string.ct_note))));
        List<Object> rows = new ArrayList<>();
        rows.add(new ListWidgetAdapter.ListItem(getString(R.string.ct_card_title), cardLabel(), this::showCardDialog));
        GroupUtils.addGroup(chain, rows);
        mRv.setAdapter(new ConcatAdapter(chain.toArray(new RecyclerView.Adapter<?>[0])));
    }

    private static final int[] LABELS = {R.string.ct_card_border, R.string.ct_card_default, R.string.ct_card_mid, R.string.ct_card_light};

    private String cardLabel() {
        return getString(LABELS[CardStyle.mode(requireContext())]);
    }

    private void showCardDialog() {
        String[] entries = new String[LABELS.length];
        for (int i = 0; i < LABELS.length; i++) entries[i] = getString(LABELS[i]);
        final int[] sel = {CardStyle.mode(requireContext())};
        ObsidianTheme.themeDialog(new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.ct_card_title)
                .setSingleChoiceItems(entries, sel[0], (d, which) -> sel[0] = which)
                .setPositiveButton(R.string.apply, (d, w) -> save(sel[0]))
                .setNegativeButton(R.string.cancel, null)
                .show());
    }

    private void save(int mode) {
        new Thread(() -> {
            Shell.cmd("settings put global " + CardStyle.KEY + " " + mode).exec();
            mRv.post(() -> { if (isAdded()) rebuild(); });
        }).start();
    }
}
