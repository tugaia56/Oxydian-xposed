package it.tugaia56.obsidian.ui.fragments;

import android.os.Bundle;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.pm.ServiceInfo;
import android.graphics.Paint;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.inputmethod.EditorInfo;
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
import androidx.emoji2.emojipicker.EmojiPickerView;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.ConcatAdapter;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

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

        List<String[]> available = availableTiles();
        List<String> chosen = QsFolders.split(ObsidianPrefs.getString(QsFolders.tilesKey(index()), ""));
        List<String> title = new ArrayList<>(List.of(activeTitle(available, chosen)));
        SectionTitleAdapter titleAdapter = new SectionTitleAdapter(title);
        chain.add(titleAdapter);
        // un riquadro sta in una sola cartella: quelli delle altre non vengono riproposti
        List<String> elsewhere = new ArrayList<>();
        for (int other = 1; other <= QsFolders.COUNT; other++) {
            if (other != index()) elsewhere.addAll(QsFolders.split(ObsidianPrefs.getString(QsFolders.tilesKey(other), "")));
        }
        List<Object> rows = new ArrayList<>();
        for (String[] tile : available) {
            final String spec = tile[0];
            if (elsewhere.contains(spec) && !chosen.contains(spec)) continue;
            SwitchWidgetAdapter.SwitchItem item = new SwitchWidgetAdapter.SwitchItem(
                    tile[1], tile[2], chosen.contains(spec), null);
            item.onChanged = () -> {
                List<String> now = QsFolders.split(ObsidianPrefs.getString(QsFolders.tilesKey(index()), ""));
                now.remove(spec);
                if (item.checked) now.add(spec);
                ObsidianPrefs.putString(QsFolders.tilesKey(index()), String.join(",", now));
                title.set(0, activeTitle(available, now));
                titleAdapter.notifyItemChanged(0);
            };
            rows.add(item);
        }
        GroupUtils.addGroup(chain, rows);

        mRv.setAdapter(new ConcatAdapter(chain.toArray(new RecyclerView.Adapter<?>[0])));
    }

    /** Tutti i riquadri sceglibili: quelli di sistema, poi quelli di Oxydian e delle altre app. Voce = {nome interno, scritta, app o null}. */
    private List<String[]> availableTiles() {
        List<String[]> list = new ArrayList<>();
        for (int i = 0; i < QsFolders.SPECS.length; i++) list.add(new String[]{QsFolders.SPECS[i], getString(QsFolders.LABELS[i]), null});
        PackageManager pm = requireContext().getPackageManager();
        List<String[]> apps = new ArrayList<>();
        for (ResolveInfo found : pm.queryIntentServices(new Intent("android.service.quicksettings.action.QS_TILE"), 0)) {
            ServiceInfo info = found.serviceInfo;
            // le cartelle non stanno una dentro l'altra
            if (info == null || info.name.startsWith("it.tugaia56.obsidian.tiles.FolderTileService")) continue;
            String app = String.valueOf(info.applicationInfo.loadLabel(pm));
            apps.add(new String[]{"custom(" + new ComponentName(info.packageName, info.name).flattenToShortString() + ")",
                    String.valueOf(info.loadLabel(pm)), app, info.packageName});
        }
        String own = requireContext().getPackageName();
        apps.sort((a, b) -> {
            boolean ownA = own.equals(a[3]), ownB = own.equals(b[3]);
            if (ownA != ownB) return ownA ? -1 : 1;
            int byApp = a[2].compareToIgnoreCase(b[2]);
            return byApp != 0 ? byApp : a[1].compareToIgnoreCase(b[1]);
        });
        for (String[] app : apps) list.add(new String[]{app[0], app[1], app[2]});
        return list;
    }

    /** "Riquadri attivi n. x": quanti ne ha scelti questa cartella (quelli di app tolte non contano). */
    private String activeTitle(List<String[]> available, List<String> chosen) {
        int n = 0;
        for (String[] tile : available) {
            if (chosen.contains(tile[0])) n++;
        }
        return getString(R.string.qs_folder_tiles_count, n);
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

    /**
     * Il selettore di Google: tutte le emoji divise per categoria, il tocco sceglie subito. Sopra, la ricerca per nome:
     * con almeno due lettere al posto del selettore compaiono tutte le emoji che le contengono.
     */
    private void showEmojiDialog() {
        float dp = getResources().getDisplayMetrics().density;
        AlertDialog[] dialog = new AlertDialog[1];
        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(requireContext());

        EmojiPickerView picker = new EmojiPickerView(builder.getContext());
        picker.setEmojiGridColumns(7);
        picker.setOnEmojiPickedListener(item -> choose(QsFolders.EMOJI + item.getEmoji(), dialog[0]));
        FrameLayout area = new FrameLayout(requireContext());
        // larghezza fissa: con una larghezza "a misura" la libreria crea le caselle prima di conoscerla,
        // le fa larghe zero (nessuna emoji) e al tocco finisce la memoria
        int width = Math.min((int) (320 * dp), getResources().getDisplayMetrics().widthPixels - (int) (72 * dp));
        area.addView(picker, new FrameLayout.LayoutParams(width, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER_HORIZONTAL));

        List<String> found = new ArrayList<>();
        RecyclerView results = new RecyclerView(builder.getContext());
        results.setLayoutManager(new GridLayoutManager(requireContext(), 7));
        results.setAdapter(emojiAdapter(found, symbol -> choose(QsFolders.EMOJI + symbol, dialog[0])));
        results.setVisibility(View.GONE);
        area.addView(results, new FrameLayout.LayoutParams(width, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER_HORIZONTAL));

        EditText search = new EditText(requireContext());
        search.setSingleLine();
        search.setHint(R.string.qs_folder_emoji_search);
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        search.setTextColor(ObsidianTheme.textColor());
        search.setHintTextColor(ObsidianTheme.textColor(0x66));

        LinearLayout box = new LinearLayout(requireContext());
        box.setOrientation(LinearLayout.VERTICAL);
        box.setFocusableInTouchMode(true);   // la tastiera si apre solo toccando la ricerca
        box.addView(search, new LinearLayout.LayoutParams(width, ViewGroup.LayoutParams.WRAP_CONTENT));
        ((LinearLayout.LayoutParams) search.getLayoutParams()).gravity = Gravity.CENTER_HORIZONTAL;
        box.addView(area, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (int) (400 * dp)));
        // con la tastiera aperta resta meno posto
        search.setOnFocusChangeListener((v, focus) -> {
            area.getLayoutParams().height = (int) ((focus ? 240 : 400) * dp);
            area.requestLayout();
        });

        List<String[]> names = emojiNames();
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable text) {
                String query = plain(text.toString().trim());
                boolean searching = query.length() >= 2;
                found.clear();
                if (searching) found.addAll(matching(names, query));
                results.getAdapter().notifyDataSetChanged();
                results.scrollToPosition(0);
                results.setVisibility(searching ? View.VISIBLE : View.GONE);
                picker.setVisibility(searching ? View.GONE : View.VISIBLE);
            }
        });

        dialog[0] = builder
                .setTitle(R.string.qs_folder_icon_emoji)
                .setView(box)
                .setNegativeButton(R.string.cancel, null)
                .show();
        ObsidianTheme.themeDialog(dialog[0]);
    }

    /** Emoji e loro nomi (italiano, altrimenti inglese), solo quelle che il telefono sa disegnare. */
    private List<String[]> emojiNames() {
        boolean italian = "it".equals(getResources().getConfiguration().getLocales().get(0).getLanguage());
        List<String[]> list = new ArrayList<>();
        Paint paint = new Paint();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(requireContext().getAssets()
                .open(italian ? "emoji_names_it.txt" : "emoji_names_en.txt"), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                int tab = line.indexOf('\t');
                if (line.startsWith("#") || tab <= 0) continue;
                String emoji = line.substring(0, tab);
                if (paint.hasGlyph(emoji)) list.add(new String[]{emoji, line.substring(tab + 1)});
            }
        } catch (IOException ignored) {}
        return list;
    }

    /** Senza maiuscole e senza accenti, come i nomi nell'elenco. */
    private static String plain(String text) {
        return Normalizer.normalize(text.toLowerCase(Locale.ROOT), Normalizer.Form.NFD).replaceAll("\\p{Mn}+", "");
    }

    /** Tutte quelle che contengono le lettere: prima dove una parola comincia cosi', poi le altre. */
    private static List<String> matching(List<String[]> names, String query) {
        List<String> first = new ArrayList<>(), then = new ArrayList<>();
        for (String[] entry : names) {
            String words = "|" + entry[1];
            if (!words.contains(query)) continue;
            (words.contains("|" + query) || words.contains(" " + query) ? first : then).add(entry[0]);
        }
        first.addAll(then);
        return first;
    }

    private static RecyclerView.Adapter<RecyclerView.ViewHolder> emojiAdapter(List<String> emoji, Consumer<String> picked) {
        return new RecyclerView.Adapter<RecyclerView.ViewHolder>() {
            @NonNull
            @Override public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
                TextView cell = new TextView(parent.getContext());
                cell.setTextSize(26);
                cell.setTextColor(0xFFFFFFFF);
                cell.setGravity(Gravity.CENTER);
                cell.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        Math.round(46 * parent.getResources().getDisplayMetrics().density)));
                return new RecyclerView.ViewHolder(cell) {};
            }

            @Override public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
                String symbol = emoji.get(position);
                ((TextView) holder.itemView).setText(symbol);
                holder.itemView.setOnClickListener(v -> picked.accept(symbol));
            }

            @Override public int getItemCount() {
                return emoji.size();
            }
        };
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
