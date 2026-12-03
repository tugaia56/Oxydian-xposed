package it.tugaia56.obsidian.ui.fragments;

import android.os.Bundle;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.text.InputFilter;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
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
import it.tugaia56.obsidian.utils.QsFolderIcons;
import it.tugaia56.obsidian.utils.QsFolders;

/** Una cartella della tendina: nome libero e riquadri contenuti (nell'ordine in cui vengono accesi). */
public class QsFolderEditFragment extends Fragment {

    private static final String ARG_INDEX = "index";

    private static final String[] EMOJIS = {
            "🏠", "🚗", "💼", "⭐", "❤️", "🎵", "🌙", "⚡", "📶", "🔧", "🛡️", "📞",
            "💡", "🔋", "📷", "🎮", "✈️", "🔔", "🔒", "🌍", "☀️", "🎬", "💊", "🛒"
    };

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

        List<Object> actions = new ArrayList<>();
        actions.add(new ListWidgetAdapter.ListItem(getString(R.string.qs_folder_add_tile), null, this::addToPanel));
        actions.add(new ListWidgetAdapter.ListItem(getString(R.string.qs_folder_clear), null, this::confirmClear));
        for (Object row : actions) ((ListWidgetAdapter.ListItem) row).noChevron = true;
        GroupUtils.addGroup(chain, actions);

        String icon = ObsidianPrefs.getString(QsFolders.iconKey(index()), "");
        boolean mini = icon.isEmpty(), emoji = icon.startsWith(QsFolders.EMOJI);
        chain.add(new SectionTitleAdapter(List.of(getString(R.string.qs_folder_icon))));
        List<Object> icons = new ArrayList<>();
        icons.add(new ListWidgetAdapter.ListItem(getString(R.string.qs_folder_icon_mini), mini ? "\u2713" : null,
                () -> {
                    ObsidianPrefs.putString(QsFolders.iconKey(index()), "");
                    rebuild();
                }));
        icons.add(new ListWidgetAdapter.ListItem(getString(R.string.qs_folder_icon_symbol),
                mini || emoji ? null : "\u2713 " + getString(QsFolders.symbolName(icon)), this::showIconDialog));
        icons.add(new ListWidgetAdapter.ListItem(getString(R.string.qs_folder_icon_emoji),
                emoji ? "\u2713 " + icon.substring(QsFolders.EMOJI.length()) : null, this::showEmojiDialog));
        for (Object row : icons) ((ListWidgetAdapter.ListItem) row).noChevron = true;
        GroupUtils.addGroup(chain, icons);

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

    /** La griglia dei simboli: il tocco sceglie subito. */
    private void showIconDialog() {
        float dp = getResources().getDisplayMetrics().density;
        String current = ObsidianPrefs.getString(QsFolders.iconKey(index()), "");
        AlertDialog[] dialog = new AlertDialog[1];

        LinearLayout box = new LinearLayout(requireContext());
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding((int) (16 * dp), (int) (8 * dp), (int) (16 * dp), 0);

        GridLayout grid = new GridLayout(requireContext());
        grid.setColumnCount(2);
        for (String key : QsFolderIcons.SYMBOLS.keySet()) {
            int color = key.equals(current) ? ObsidianTheme.accentColor() : ObsidianTheme.textColor();
            LinearLayout cell = new LinearLayout(requireContext());
            cell.setGravity(Gravity.CENTER_VERTICAL);
            cell.setPadding((int) (8 * dp), 0, 0, 0);
            ImageView image = new ImageView(requireContext());
            image.setImageBitmap(QsFolderIcons.symbol(key, (int) (24 * dp)));
            image.setColorFilter(color);
            cell.addView(image);
            TextView label = new TextView(requireContext());
            label.setText(QsFolders.symbolName(key));
            label.setTextSize(14);
            label.setTextColor(color);
            label.setPadding((int) (12 * dp), 0, 0, 0);
            cell.addView(label);
            cell.setOnClickListener(v -> choose(key, dialog[0]));
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams(
                    GridLayout.spec(GridLayout.UNDEFINED), GridLayout.spec(GridLayout.UNDEFINED, 1f));
            lp.width = 0;
            lp.height = (int) (48 * dp);
            grid.addView(cell, lp);
        }
        box.addView(grid, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        ScrollView scroll = new ScrollView(requireContext());
        scroll.addView(box);

        dialog[0] = new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.qs_folder_icon_symbol)
                .setView(scroll)
                .setNegativeButton(R.string.cancel, null)
                .show();
        ObsidianTheme.themeDialog(dialog[0]);
    }

    /** Le emoji piu' comuni a portata di tocco; sotto si puo' scrivere qualunque altra con la tastiera. */
    private void showEmojiDialog() {
        float dp = getResources().getDisplayMetrics().density;
        AlertDialog[] dialog = new AlertDialog[1];
        LinearLayout box = new LinearLayout(requireContext());
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding((int) (16 * dp), (int) (8 * dp), (int) (16 * dp), 0);

        GridLayout grid = new GridLayout(requireContext());
        grid.setColumnCount(6);
        for (String emoji : EMOJIS) {
            TextView cell = new TextView(requireContext());
            cell.setText(emoji);
            cell.setTextSize(24);
            cell.setGravity(Gravity.CENTER);
            cell.setOnClickListener(v -> choose(QsFolders.EMOJI + emoji, dialog[0]));
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams(
                    GridLayout.spec(GridLayout.UNDEFINED), GridLayout.spec(GridLayout.UNDEFINED, 1f));
            lp.width = 0;
            lp.height = (int) (48 * dp);
            grid.addView(cell, lp);
        }
        box.addView(grid, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        EditText other = new EditText(requireContext());
        other.setSingleLine();
        other.setFilters(new InputFilter[]{new InputFilter.LengthFilter(16)});
        other.setHint(R.string.qs_folder_emoji_other);
        other.setTextColor(ObsidianTheme.textColor());
        other.setHintTextColor(ObsidianTheme.textColor(0x66));
        box.addView(other);

        dialog[0] = new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.qs_folder_icon_emoji)
                .setView(box)
                .setPositiveButton(R.string.apply, (d, w) -> {
                    String typed = other.getText().toString().trim();
                    if (!typed.isEmpty()) choose(QsFolders.EMOJI + typed, dialog[0]);
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
        ObsidianTheme.themeDialog(dialog[0]);
    }

    private void choose(String symbol, AlertDialog dialog) {
        ObsidianPrefs.putString(QsFolders.iconKey(index()), symbol);
        dialog.dismiss();
        rebuild();
    }

    /** La aggiunge SystemUI (QsFolderMod); se nessuno risponde il modulo li' non e' attivo. */
    private void addToPanel() {
        Context app = requireContext().getApplicationContext();
        Intent intent = new Intent(QsFolders.ACTION_ADD)
                .setPackage("com.android.systemui")
                .putExtra(QsFolders.EXTRA_INDEX, index());
        app.sendOrderedBroadcast(intent, null, new BroadcastReceiver() {
            @Override public void onReceive(Context context, Intent done) {
                int result = getResultCode();
                Toast.makeText(app, result == QsFolders.ADDED ? R.string.qs_folder_added
                        : result == QsFolders.ALREADY_THERE ? R.string.qs_folder_already
                        : R.string.qs_folder_add_failed, Toast.LENGTH_LONG).show();
            }
        }, null, QsFolders.ADD_NO_ANSWER, null, null);
    }

    private void confirmClear() {
        ObsidianTheme.themeDialog(new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.qs_folder_clear)
                .setMessage(R.string.qs_folder_clear_confirm)
                .setPositiveButton(R.string.apply, (d, w) -> {
                    ObsidianPrefs.remove(QsFolders.nameKey(index()));
                    ObsidianPrefs.remove(QsFolders.tilesKey(index()));
                    ObsidianPrefs.remove(QsFolders.iconKey(index()));
                    rebuild();
                })
                .setNegativeButton(R.string.cancel, null)
                .show());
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
