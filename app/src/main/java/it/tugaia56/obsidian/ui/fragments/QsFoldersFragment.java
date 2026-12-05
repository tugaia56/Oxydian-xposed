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

import java.util.ArrayList;
import java.util.List;

import it.tugaia56.obsidian.R;
import it.tugaia56.obsidian.ui.activity.MainActivity;
import it.tugaia56.obsidian.ui.adapters.ListWidgetAdapter;
import it.tugaia56.obsidian.ui.adapters.SwitchWidgetAdapter;
import it.tugaia56.obsidian.utils.ObsidianPrefs;
import it.tugaia56.obsidian.utils.QsFolders;

/** "Cartelle tendina": le quattro cartelle, con nome e riquadri scelti; il tocco apre QsFolderEditFragment. */
public class QsFoldersFragment extends Fragment {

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
        List<RecyclerView.Adapter<?>> chain = new ArrayList<>();

        ListWidgetAdapter.ListItem note = new ListWidgetAdapter.ListItem(
                getString(R.string.qs_folders_note), null, null);
        note.noChevron = true;
        chain.add(new ListWidgetAdapter(List.of(note)));

        SwitchWidgetAdapter.SwitchItem hide = new SwitchWidgetAdapter.SwitchItem(
                getString(R.string.qs_folder_hide), getString(R.string.qs_folder_hide_summary),
                ObsidianPrefs.getBoolean(QsFolders.HIDE_KEY, false), null);
        hide.onChanged = () -> ObsidianPrefs.putBoolean(QsFolders.HIDE_KEY, hide.checked);
        SwitchWidgetAdapter.SwitchItem big = new SwitchWidgetAdapter.SwitchItem(
                getString(R.string.qs_folder_big_icons), getString(R.string.qs_folder_big_icons_summary),
                ObsidianPrefs.getBoolean(QsFolders.BIG_ICONS_KEY, false), null);
        big.onChanged = () -> ObsidianPrefs.putBoolean(QsFolders.BIG_ICONS_KEY, big.checked);
        // su Android puro i riquadri messi in cartella non si tolgono (vedi QsFolderMod)
        chain.add(new SwitchWidgetAdapter(it.tugaia56.obsidian.ui.PureAndroidFilter.active() ? List.of(big) : List.of(hide, big)));

        for (int i = 1; i <= QsFolders.COUNT; i++) {
            final int index = i;
            final String name = name(index);
            ListWidgetAdapter.ListItem item = new ListWidgetAdapter.ListItem(name, summary(index), () -> {
                if (getActivity() instanceof MainActivity) {
                    ((MainActivity) getActivity()).navigateTo(QsFolderEditFragment.of(index), name);
                }
            });
            item.useAccentColor = !QsFolders.split(ObsidianPrefs.getString(QsFolders.tilesKey(index), "")).isEmpty();
            chain.add(new ListWidgetAdapter(List.of(item)));
        }

        ((RecyclerView) view).setAdapter(new ConcatAdapter(chain.toArray(new RecyclerView.Adapter<?>[0])));
    }

    private String name(int index) {
        String name = ObsidianPrefs.getString(QsFolders.nameKey(index), "");
        return name.isEmpty() ? getString(QsFolders.defaultName(index)) : name;
    }

    private String summary(int index) {
        StringBuilder out = new StringBuilder();
        for (String spec : QsFolders.split(ObsidianPrefs.getString(QsFolders.tilesKey(index), ""))) {
            for (int i = 0; i < QsFolders.SPECS.length; i++) {
                if (!QsFolders.SPECS[i].equals(spec)) continue;
                if (out.length() > 0) out.append(", ");
                out.append(getString(QsFolders.LABELS[i]));
            }
        }
        return out.length() == 0 ? getString(R.string.qs_folder_none) : out.toString();
    }
}
