package it.tugaia56.obsidian.ui.fragments;

import android.os.Bundle;
import android.text.InputFilter;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;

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
import it.tugaia56.obsidian.ui.adapters.SectionTitleAdapter;
import it.tugaia56.obsidian.ui.adapters.SwitchWidgetAdapter;
import it.tugaia56.obsidian.utils.ObsidianPrefs;
import it.tugaia56.obsidian.utils.ObsidianTheme;
import it.tugaia56.obsidian.utils.QsFolders;

/** Una cartella della tendina: nome libero e riquadri contenuti (nell'ordine in cui vengono accesi). */
public class QsFolderEditFragment extends Fragment {

    private static final String ARG_INDEX = "index";

    private RecyclerView mRv;

    public static QsFolderEditFragment of(int index) {
        QsFolderEditFragment fragment = new QsFolderEditFragment();
        Bundle args = new Bundle();
        args.putInt(ARG_INDEX, index);
        fragment.setArguments(args);
        return fragment;
    }

    private int index() {
        return requireArguments().getInt(ARG_INDEX, 1);
    }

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

        String name = ObsidianPrefs.getString(QsFolders.nameKey(index()), "");
        chain.add(new ListWidgetAdapter(List.of(new ListWidgetAdapter.ListItem(
                getString(R.string.qs_folder_name),
                name.isEmpty() ? getString(QsFolders.defaultName(index())) : name,
                this::showNameDialog))));

        chain.add(new SectionTitleAdapter(List.of(getString(R.string.qs_folder_tiles))));
        List<String> chosen = QsFolders.split(ObsidianPrefs.getString(QsFolders.tilesKey(index()), ""));
        // un riquadro sta in una sola cartella: quelli delle altre non vengono riproposti
        List<String> elsewhere = new ArrayList<>();
        for (int other = 1; other <= QsFolders.COUNT; other++) {
            if (other != index()) elsewhere.addAll(QsFolders.split(ObsidianPrefs.getString(QsFolders.tilesKey(other), "")));
        }
        List<Object> rows = new ArrayList<>();
        for (int i = 0; i < QsFolders.SPECS.length; i++) {
            final String spec = QsFolders.SPECS[i];
            if (elsewhere.contains(spec) && !chosen.contains(spec)) continue;
            SwitchWidgetAdapter.SwitchItem item = new SwitchWidgetAdapter.SwitchItem(
                    getString(QsFolders.LABELS[i]), null, chosen.contains(spec), null);
            item.onChanged = () -> {
                List<String> now = QsFolders.split(ObsidianPrefs.getString(QsFolders.tilesKey(index()), ""));
                now.remove(spec);
                if (item.checked) now.add(spec);
                ObsidianPrefs.putString(QsFolders.tilesKey(index()), String.join(",", now));
            };
            rows.add(item);
        }
        GroupUtils.addGroup(chain, rows);

        mRv.setAdapter(new ConcatAdapter(chain.toArray(new RecyclerView.Adapter<?>[0])));
    }

    private void showNameDialog() {
        EditText input = new EditText(requireContext());
        input.setSingleLine();
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(24)});
        input.setHint(QsFolders.defaultName(index()));
        input.setText(ObsidianPrefs.getString(QsFolders.nameKey(index()), ""));
        input.setSelection(input.getText().length());
        input.setTextColor(ObsidianTheme.textColor());
        input.setHintTextColor(ObsidianTheme.textColor(0x66));
        FrameLayout box = new FrameLayout(requireContext());
        int side = Math.round(24 * getResources().getDisplayMetrics().density);
        box.setPadding(side, side / 3, side, 0);
        box.addView(input);

        ObsidianTheme.themeDialog(new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.qs_folder_name)
                .setView(box)
                .setPositiveButton(R.string.apply, (d, w) -> {
                    ObsidianPrefs.putString(QsFolders.nameKey(index()), input.getText().toString().trim());
                    rebuild();
                })
                .setNegativeButton(R.string.cancel, null)
                .show());
    }
}
