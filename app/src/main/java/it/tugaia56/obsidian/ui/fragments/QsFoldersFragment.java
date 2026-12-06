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
import it.tugaia56.obsidian.ui.adapters.GroupUtils;
import it.tugaia56.obsidian.ui.adapters.ListWidgetAdapter;
import it.tugaia56.obsidian.ui.adapters.SwitchWidgetAdapter;
import it.tugaia56.obsidian.utils.ObsidianPrefs;
import it.tugaia56.obsidian.utils.QsFolders;

/** "Cartelle tendina": le quattro cartelle, con nome e riquadri scelti; il tocco apre QsFolderEditFragment. */
public class QsFoldersFragment extends Fragment {

    private boolean mOptionsOpen;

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
        rebuild((RecyclerView) view);
        // il "?" in alto a destra apre la guida
        requireActivity().addMenuProvider(new androidx.core.view.MenuProvider() {
            @Override
            public void onCreateMenu(@NonNull android.view.Menu menu, @NonNull android.view.MenuInflater inflater) {
                android.view.MenuItem help = menu.add(android.view.Menu.NONE, 7001, 50, R.string.qs_folders_guide_title);
                help.setIcon(R.drawable.ic_help_circle);
                help.setIconTintList(android.content.res.ColorStateList.valueOf(it.tugaia56.obsidian.utils.ObsidianTheme.accentColor()));
                help.setShowAsAction(android.view.MenuItem.SHOW_AS_ACTION_ALWAYS);
            }

            @Override
            public boolean onMenuItemSelected(@NonNull android.view.MenuItem item) {
                if (item.getItemId() != 7001) return false;
                it.tugaia56.obsidian.utils.ObsidianTheme.themeDialog(new com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
                        .setTitle(R.string.qs_folders_guide_title)
                        .setMessage(R.string.qs_folders_guide)
                        .setPositiveButton(android.R.string.ok, null)
                        .show());
                return true;
            }
        }, getViewLifecycleOwner(), androidx.lifecycle.Lifecycle.State.RESUMED);
    }

    private void rebuild(RecyclerView view) {
        if (!isAdded()) return;
        QsFolders.syncMediaTiles(requireContext(), ObsidianPrefs.getPrefs());
        List<RecyclerView.Adapter<?>> chain = new ArrayList<>();

        // tutte le opzioni in una sola card col suo titolo, poi le cartelle
        List<Object> options = new ArrayList<>();
        SwitchWidgetAdapter.SwitchItem hide = new SwitchWidgetAdapter.SwitchItem(
                getString(R.string.qs_folder_hide), getString(R.string.qs_folder_hide_summary),
                ObsidianPrefs.getBoolean(QsFolders.HIDE_KEY, false), null);
        hide.onChanged = () -> ObsidianPrefs.putBoolean(QsFolders.HIDE_KEY, hide.checked);
        SwitchWidgetAdapter.SwitchItem big = new SwitchWidgetAdapter.SwitchItem(
                getString(R.string.qs_folder_big_icons), getString(R.string.qs_folder_big_icons_summary),
                ObsidianPrefs.getBoolean(QsFolders.BIG_ICONS_KEY, false), null);
        big.onChanged = () -> ObsidianPrefs.putBoolean(QsFolders.BIG_ICONS_KEY, big.checked);
        // su Android puro i riquadri messi in cartella non si tolgono (vedi QsFolderMod)
        if (!it.tugaia56.obsidian.ui.PureAndroidFilter.active()) options.add(hide);
        options.add(big);

        // due cartelle grandi al posto del riquadro musica: solo la tendina di OxygenOS ha quel riquadro
        if (!it.tugaia56.obsidian.ui.PureAndroidFilter.active()) {
            boolean on = ObsidianPrefs.getBoolean(QsFolders.MEDIA_KEY, false);
            SwitchWidgetAdapter.SwitchItem media = new SwitchWidgetAdapter.SwitchItem(
                    getString(R.string.qs_folder_media), getString(R.string.qs_folder_media_summary), on, null);
            media.onChanged = () -> {
                ObsidianPrefs.putBoolean(QsFolders.MEDIA_KEY, media.checked);
                view.post(() -> rebuild(view));
            };
            options.add(media);
            if (on) {
                boolean stack = ObsidianPrefs.getBoolean(QsFolders.MEDIA_STACK_KEY, false);
                for (boolean choice : new boolean[]{false, true}) {
                    ListWidgetAdapter.ListItem row = new ListWidgetAdapter.ListItem(
                            getString(choice ? R.string.qs_folder_media_horizontal : R.string.qs_folder_media_vertical),
                            stack == choice ? "\u2713" : null, () -> {
                                ObsidianPrefs.putBoolean(QsFolders.MEDIA_STACK_KEY, choice);
                                rebuild(view);
                            });
                    row.noChevron = true;
                    options.add(row);
                }
                for (int slot = 0; slot < 2; slot++) {
                    final int which = slot;
                    ListWidgetAdapter.ListItem row = new ListWidgetAdapter.ListItem(
                            getString(slot == 0 ? R.string.qs_folder_media_first : R.string.qs_folder_media_second),
                            name(QsFolders.mediaFolder(ObsidianPrefs.getPrefs(), slot)), () -> pickMedia(view, which));
                    row.noChevron = true;
                    options.add(row);
                }
            }
        }
        // la card "Opzioni" sta chiusa: un tocco sul titolo mostra le scelte
        ListWidgetAdapter.ListItem head = new ListWidgetAdapter.ListItem(
                getString(R.string.qs_folders_options_title) + (mOptionsOpen ? "  ▴" : "  ▾"), null, () -> {
                    mOptionsOpen = !mOptionsOpen;
                    rebuild(view);
                });
        head.noChevron = true;
        List<Object> card = new ArrayList<>();
        card.add(head);
        if (mOptionsOpen) card.addAll(options);
        GroupUtils.addGroup(chain, card);

        chain.add(new it.tugaia56.obsidian.ui.adapters.SectionTitleAdapter(List.of(getString(R.string.qs_folders_list_title))));

        List<Object> folders = new ArrayList<>();
        for (int i = 1; i <= QsFolders.COUNT; i++) {
            final int index = i;
            final String name = name(index);
            ListWidgetAdapter.ListItem item = new ListWidgetAdapter.ListItem(name, summary(index), () -> {
                if (getActivity() instanceof MainActivity) {
                    ((MainActivity) getActivity()).navigateTo(QsFolderEditFragment.of(index), name);
                }
            });
            item.useAccentColor = !QsFolders.split(ObsidianPrefs.getString(QsFolders.tilesKey(index), "")).isEmpty();
            folders.add(item);
        }
        GroupUtils.addGroup(chain, folders);

        view.setAdapter(new ConcatAdapter(chain.toArray(new RecyclerView.Adapter<?>[0])));
    }

    /** Le cartelle che stanno gia' nella tendina come riquadro piccolo. */
    private boolean[] smallFolders() {
        boolean[] small = new boolean[QsFolders.COUNT + 1];
        for (String key : new String[]{"oplus_sysui_qs_tiles", "sysui_qs_tiles"}) {
            String raw;
            try {
                raw = android.provider.Settings.Secure.getString(requireContext().getContentResolver(), key);
            } catch (RuntimeException e) {
                continue;
            }
            if (raw == null) continue;
            for (int i = 1; i <= QsFolders.COUNT; i++) {
                if (raw.contains(QsFolders.service(i) + ")")) small[i] = true;
            }
        }
        return small;
    }

    /** Una cartella o e' grande o e' piccola: qui compaiono solo quelle che non sono gia' piccole (ne' l'altra grande). */
    private void pickMedia(RecyclerView view, int slot) {
        int current = QsFolders.mediaFolder(ObsidianPrefs.getPrefs(), slot);
        int other = QsFolders.mediaFolder(ObsidianPrefs.getPrefs(), 1 - slot);
        boolean[] small = smallFolders();
        List<String> names = new ArrayList<>();
        List<Integer> folders = new ArrayList<>();
        for (int i = 1; i <= QsFolders.COUNT; i++) {
            if (i != current && (small[i] || i == other)) continue;
            names.add(name(i));
            folders.add(i);
        }
        it.tugaia56.obsidian.utils.ObsidianTheme.themeDialog(new com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
                .setTitle(slot == 0 ? R.string.qs_folder_media_first : R.string.qs_folder_media_second)
                .setSingleChoiceItems(names.toArray(new String[0]), folders.indexOf(current), (dialog, which) -> {
                    ObsidianPrefs.putString(slot == 0 ? QsFolders.MEDIA_FIRST_KEY : QsFolders.MEDIA_SECOND_KEY, String.valueOf(folders.get(which)));
                    dialog.dismiss();
                    rebuild(view);
                })
                .show());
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
