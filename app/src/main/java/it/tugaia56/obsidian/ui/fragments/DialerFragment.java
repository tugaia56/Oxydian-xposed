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

import org.greenrobot.eventbus.EventBus;
import org.greenrobot.eventbus.Subscribe;
import org.greenrobot.eventbus.ThreadMode;

import java.util.ArrayList;
import java.util.List;

import it.tugaia56.obsidian.R;
import it.tugaia56.obsidian.ui.activity.MainActivity;
import it.tugaia56.obsidian.ui.adapters.GroupUtils;
import it.tugaia56.obsidian.ui.adapters.ListWidgetAdapter;
import it.tugaia56.obsidian.ui.adapters.SectionTitleAdapter;
import it.tugaia56.obsidian.ui.adapters.SliderWidgetAdapter;
import it.tugaia56.obsidian.ui.adapters.SwitchWidgetAdapter;
import it.tugaia56.obsidian.ui.events.ColorSelectedEvent;
import it.tugaia56.obsidian.utils.ObsidianPrefs;
import it.tugaia56.obsidian.utils.ObsidianTheme;
import it.tugaia56.obsidian.xposed.hooks.dialer.DialerKeypadMod;

/**
 * Telefono Google: sfondo, bordo e colore dei numeri del tastierino. Le scelte (salvate qui) vengono anche scritte come
 * proprieta' di sistema, che la mod {@link DialerKeypadMod} legge dentro l'app Telefono.
 * Serve la spunta su "Telefono" nell'ambito di Oxydian in LSPosed.
 */
public class DialerFragment extends Fragment {

    private static final String PREF_FILL_MODE = "dial_key_fill_mode";       // 0 originale, 1 accento, 2 colore scelto
    private static final String PREF_FILL_COLOR = "dial_key_fill_color";
    private static final String PREF_BORDER_ON = "dial_key_border_on";
    private static final String PREF_FAV_BIG = "dial_fav_big";
    private static final String PREF_CORNER = "dial_corner_level";            // 0 automatico, 1..5 = x1, x1.25, x1.5, x1.75, x2
    private static final float[] CORNER_SCALE = {0f, 1f, 1.25f, 1.5f, 1.75f, 2f};
    private static final String PREF_FULL_CALL = "dial_full_call";
    private static final String PREF_PHOTO = "dial_call_photo3";               // 0 normale, 1 molto grande, 2 enorme, 3 gigante
    private static final String PREF_CALL_BTN = "dial_call_buttons";
    private static final String PREF_SLIDER = "dial_slider_style";            // 0 originale, 1 accento, 2 scuro con bordo
    private static final String PREF_SLIDER_BG = "dial_slider_strip";         // Android puro: 0 originale, 1 bordo, 2 scura con bordo
    private static final String PREF_FAV_BORDER = "dial_fav_border";
    private static final String PREF_BORDER_W = "dial_key_border_width";     // mezzi dp, 1..8
    private static final String PREF_BORDER_MODE = "dial_key_border_mode";   // 0 accento, 1 colore scelto
    private static final String PREF_BORDER_COLOR = "dial_key_border_color";
    private static final String PREF_NUM_MODE = "dial_number_mode";          // 0 originale, 1 accento, 2 colore scelto
    private static final String PREF_NUM_COLOR = "dial_number_color";
    private static final int DIALOG_FILL = PREF_FILL_COLOR.hashCode();
    private static final int DIALOG_NUM = PREF_NUM_COLOR.hashCode();
    private static final int DIALOG_BORDER = PREF_BORDER_COLOR.hashCode();

    private RecyclerView mRv;

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EventBus.getDefault().register(this);
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        EventBus.getDefault().unregister(this);
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onColorSelected(ColorSelectedEvent event) {
        if (event.dialogId() == DIALOG_FILL) {
            ObsidianPrefs.putInt(PREF_FILL_COLOR, event.color());
            ObsidianPrefs.putInt(PREF_FILL_MODE, 2);
        } else if (event.dialogId() == DIALOG_NUM) {
            ObsidianPrefs.putInt(PREF_NUM_COLOR, event.color());
            ObsidianPrefs.putInt(PREF_NUM_MODE, 2);
        } else if (event.dialogId() == DIALOG_BORDER) {
            ObsidianPrefs.putInt(PREF_BORDER_COLOR, event.color());
            ObsidianPrefs.putInt(PREF_BORDER_MODE, 1);
        } else {
            return;
        }
        applyProps();
        rebuild();
    }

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

    private void rebuild() {
        List<RecyclerView.Adapter<?>> chain = new ArrayList<>();
        chain.add(new SectionTitleAdapter(List.of(getString(R.string.dial_note))));
        chain.add(new SectionTitleAdapter(List.of(getString(R.string.dial_section_keys))));

        List<Object> rows = new ArrayList<>();
        rows.add(new ListWidgetAdapter.ListItem(getString(R.string.dial_fill_title), fillLabel(), this::showFillDialog));
        SwitchWidgetAdapter.SwitchItem border = new SwitchWidgetAdapter.SwitchItem(
                getString(R.string.dial_border_title), getString(R.string.dial_border_summary),
                ObsidianPrefs.getBoolean(PREF_BORDER_ON, false), null);
        border.onChanged = () -> {
            ObsidianPrefs.putBoolean(PREF_BORDER_ON, border.checked);
            applyProps();
            rebuild();
        };
        rows.add(border);
        if (ObsidianPrefs.getBoolean(PREF_BORDER_ON, false)) {
            rows.add(new ListWidgetAdapter.ListItem(getString(R.string.dial_border_color_title), borderLabel(), this::showBorderDialog));
            rows.add(new SliderWidgetAdapter.SliderItem(
                    getString(R.string.msg_border_width), ObsidianPrefs.getInt(PREF_BORDER_W, 3), 1, 8, "", 3,
                    value -> { ObsidianPrefs.putInt(PREF_BORDER_W, value); applyProps(); }));
        }
        rows.add(new ListWidgetAdapter.ListItem(getString(R.string.dial_number_title), numberLabel(), this::showNumberDialog));
        rows.add(new ListWidgetAdapter.ListItem(getString(R.string.dial_corner_title), cornerEntries()[cornerLevel()], this::showCornerDialog));
        GroupUtils.addGroup(chain, rows);

        chain.add(new SectionTitleAdapter(List.of(getString(R.string.dial_section_favs))));
        rows = new ArrayList<>();
        SwitchWidgetAdapter.SwitchItem favBig = new SwitchWidgetAdapter.SwitchItem(
                getString(R.string.dial_fav_big_title), getString(R.string.dial_fav_big_summary),
                ObsidianPrefs.getBoolean(PREF_FAV_BIG, false), null);
        favBig.onChanged = () -> {
            ObsidianPrefs.putBoolean(PREF_FAV_BIG, favBig.checked);
            applyProps();
        };
        // su Android puro il Telefono ha un'altra Home (tutto in un solo blocco Compose): ingrandire i Preferiti non e' possibile
        if (!it.tugaia56.obsidian.ui.PureAndroidFilter.active()) rows.add(favBig);
        SwitchWidgetAdapter.SwitchItem favBorder = new SwitchWidgetAdapter.SwitchItem(
                getString(R.string.dial_fav_border_title), getString(R.string.dial_fav_border_summary),
                ObsidianPrefs.getBoolean(PREF_FAV_BORDER, false), null);
        favBorder.onChanged = () -> {
            ObsidianPrefs.putBoolean(PREF_FAV_BORDER, favBorder.checked);
            applyProps();
        };
        rows.add(favBorder);
        GroupUtils.addGroup(chain, rows);

        chain.add(new SectionTitleAdapter(List.of(getString(R.string.dial_section_calls))));
        rows = new ArrayList<>();
        SwitchWidgetAdapter.SwitchItem fullCall = new SwitchWidgetAdapter.SwitchItem(
                getString(R.string.dial_full_call_title), getString(R.string.dial_full_call_summary),
                ObsidianPrefs.getBoolean(PREF_FULL_CALL, false), null);
        fullCall.onChanged = () -> {
            ObsidianPrefs.putBoolean(PREF_FULL_CALL, fullCall.checked);
            applyProps();
        };
        rows.add(fullCall);
        // su Android puro (RisingOS) il Telefono mostra gia' la foto a tutto schermo: la misura non serve
        if (!it.tugaia56.obsidian.ui.PureAndroidFilter.active()) {
            rows.add(new ListWidgetAdapter.ListItem(getString(R.string.dial_photo_title), photoLabel(), this::showPhotoDialog));
        }
        SwitchWidgetAdapter.SwitchItem callBtn = new SwitchWidgetAdapter.SwitchItem(
                getString(R.string.dial_callbtn_title), getString(R.string.dial_callbtn_summary),
                ObsidianPrefs.getBoolean(PREF_CALL_BTN, false), null);
        callBtn.onChanged = () -> {
            ObsidianPrefs.putBoolean(PREF_CALL_BTN, callBtn.checked);
            applyProps();
        };
        rows.add(callBtn);
        GroupUtils.addGroup(chain, rows);

        chain.add(new SectionTitleAdapter(List.of(getString(R.string.dial_section_slider))));
        rows = new ArrayList<>();
        rows.add(new ListWidgetAdapter.ListItem(getString(R.string.dial_slider_title), sliderEntries()[sliderStyle()], this::showSliderDialog));
        if (it.tugaia56.obsidian.ui.PureAndroidFilter.active()) {   // su ColorOS la striscia ha gia' il bordo
            rows.add(new ListWidgetAdapter.ListItem(getString(R.string.dial_strip_title), stripEntries()[stripStyle()], this::showStripDialog));
        }
        GroupUtils.addGroup(chain, rows);

        android.os.Parcelable state = mRv.getLayoutManager() != null
                ? mRv.getLayoutManager().onSaveInstanceState() : null;
        mRv.setAdapter(new ConcatAdapter(chain.toArray(new RecyclerView.Adapter<?>[0])));
        if (state != null && mRv.getLayoutManager() != null) mRv.getLayoutManager().onRestoreInstanceState(state);
    }

    private String fillLabel() {
        int m = ObsidianPrefs.getInt(PREF_FILL_MODE, 0);
        if (m == 1) return getString(R.string.msg_border_accent);
        if (m == 2) return String.format("#%08X", ObsidianPrefs.getInt(PREF_FILL_COLOR, defaultColor()));
        return getString(R.string.msg_in_original);
    }

    private static int sliderStyle() {
        return Math.max(0, Math.min(2, ObsidianPrefs.getInt(PREF_SLIDER, 0)));
    }

    private String[] sliderEntries() {
        return new String[]{getString(R.string.msg_in_original), getString(R.string.msg_border_accent),
                getString(R.string.dial_slider_dark)};
    }

    private void showSliderDialog() {
        final int[] sel = {sliderStyle()};
        ObsidianTheme.themeDialog(new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.dial_slider_title)
                .setSingleChoiceItems(sliderEntries(), sel[0], (d, which) -> sel[0] = which)
                .setPositiveButton(R.string.apply, (d, w) -> {
                    ObsidianPrefs.putInt(PREF_SLIDER, sel[0]);
                    applyProps();
                    rebuild();
                })
                .setNegativeButton(R.string.close, null)
                .show());
    }

    private static int stripStyle() {
        return Math.max(0, Math.min(2, ObsidianPrefs.getInt(PREF_SLIDER_BG, 0)));
    }

    private String[] stripEntries() {
        return new String[]{getString(R.string.msg_in_original), getString(R.string.dial_strip_border),
                getString(R.string.dial_slider_dark)};
    }

    private void showStripDialog() {
        final int[] sel = {stripStyle()};
        ObsidianTheme.themeDialog(new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.dial_strip_title)
                .setSingleChoiceItems(stripEntries(), sel[0], (d, which) -> sel[0] = which)
                .setPositiveButton(R.string.apply, (d, w) -> {
                    ObsidianPrefs.putInt(PREF_SLIDER_BG, sel[0]);
                    applyProps();
                    rebuild();
                })
                .setNegativeButton(R.string.close, null)
                .show());
    }

    private String[] photoEntries() {
        return new String[]{getString(R.string.dial_photo_normal),
                getString(R.string.dial_photo_xlarge), getString(R.string.dial_photo_xxlarge), getString(R.string.dial_photo_giant)};
    }

    private String photoLabel() {
        return photoEntries()[Math.max(0, Math.min(3, ObsidianPrefs.getInt(PREF_PHOTO, 0)))];
    }

    private void showPhotoDialog() {
        final int[] sel = {Math.max(0, Math.min(3, ObsidianPrefs.getInt(PREF_PHOTO, 0)))};
        ObsidianTheme.themeDialog(new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.dial_photo_title)
                .setSingleChoiceItems(photoEntries(), sel[0], (d, which) -> sel[0] = which)
                .setPositiveButton(R.string.apply, (d, w) -> {
                    ObsidianPrefs.putInt(PREF_PHOTO, sel[0]);
                    applyProps();
                    rebuild();
                })
                .setNegativeButton(R.string.close, null)
                .show());
    }

    private static int cornerLevel() {
        return Math.max(0, Math.min(CORNER_SCALE.length - 1, ObsidianPrefs.getInt(PREF_CORNER, 0)));
    }

    private String[] cornerEntries() {
        java.text.NumberFormat nf = java.text.NumberFormat.getInstance();
        nf.setMaximumFractionDigits(2);
        String[] e = new String[CORNER_SCALE.length];
        e[0] = getString(R.string.dial_corner_auto);
        for (int i = 1; i < e.length; i++) e[i] = "×" + nf.format(CORNER_SCALE[i]);
        return e;
    }

    private void showCornerDialog() {
        final int[] sel = {cornerLevel()};
        ObsidianTheme.themeDialog(new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.dial_corner_title)
                .setSingleChoiceItems(cornerEntries(), sel[0], (d, which) -> sel[0] = which)
                .setPositiveButton(R.string.apply, (d, w) -> {
                    ObsidianPrefs.putInt(PREF_CORNER, sel[0]);
                    applyProps();
                    rebuild();
                })
                .setNegativeButton(R.string.close, null)
                .show());
    }

    private String numberLabel() {
        int m = ObsidianPrefs.getInt(PREF_NUM_MODE, 0);
        if (m == 1) return getString(R.string.msg_border_accent);
        if (m == 2) return String.format("#%06X", ObsidianPrefs.getInt(PREF_NUM_COLOR, defaultColor()) & 0xFFFFFF);
        return getString(R.string.msg_in_original);
    }

    private void showNumberDialog() {
        String[] entries = {getString(R.string.msg_in_original), getString(R.string.msg_border_accent), getString(R.string.msg_border_custom)};
        final int[] sel = {ObsidianPrefs.getInt(PREF_NUM_MODE, 0)};
        ObsidianTheme.themeDialog(new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.dial_number_title)
                .setSingleChoiceItems(entries, sel[0], (d, which) -> sel[0] = which)
                .setPositiveButton(R.string.apply, (d, w) -> {
                    if (sel[0] == 2) {
                        if (getActivity() instanceof MainActivity) {
                            ((MainActivity) getActivity()).showColorPickerDialog(DIALOG_NUM,
                                    ObsidianPrefs.getInt(PREF_NUM_COLOR, defaultColor()) | 0xFF000000, false, true, true);
                        }
                        return;
                    }
                    ObsidianPrefs.putInt(PREF_NUM_MODE, sel[0]);
                    applyProps();
                    rebuild();
                })
                .setNegativeButton(R.string.close, null)
                .show());
    }

    private String borderLabel() {
        if (ObsidianPrefs.getInt(PREF_BORDER_MODE, 0) == 0) return getString(R.string.msg_border_accent);
        return String.format("#%06X", ObsidianPrefs.getInt(PREF_BORDER_COLOR, defaultColor()) & 0xFFFFFF);
    }

    private static int defaultColor() {
        return it.tugaia56.obsidian.xposed.utils.AccentUtil.themeAccent(0xFF908DFF);
    }

    private void showFillDialog() {
        String[] entries = {getString(R.string.msg_in_original), getString(R.string.msg_border_accent), getString(R.string.msg_border_custom)};
        final int[] sel = {ObsidianPrefs.getInt(PREF_FILL_MODE, 0)};
        ObsidianTheme.themeDialog(new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.dial_fill_title)
                .setSingleChoiceItems(entries, sel[0], (d, which) -> sel[0] = which)
                .setPositiveButton(R.string.apply, (d, w) -> {
                    if (sel[0] == 2) {
                        if (getActivity() instanceof MainActivity) {
                            ((MainActivity) getActivity()).showColorPickerDialog(DIALOG_FILL,
                                    ObsidianPrefs.getInt(PREF_FILL_COLOR, defaultColor()), true, true, true);
                        }
                        return;
                    }
                    ObsidianPrefs.putInt(PREF_FILL_MODE, sel[0]);
                    applyProps();
                    rebuild();
                })
                .setNegativeButton(R.string.close, null)
                .show());
    }

    private void showBorderDialog() {
        String[] entries = {getString(R.string.msg_border_accent), getString(R.string.msg_border_custom)};
        final int[] sel = {ObsidianPrefs.getInt(PREF_BORDER_MODE, 0)};
        ObsidianTheme.themeDialog(new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.dial_border_color_title)
                .setSingleChoiceItems(entries, sel[0], (d, which) -> sel[0] = which)
                .setPositiveButton(R.string.apply, (d, w) -> {
                    if (sel[0] == 0) {
                        ObsidianPrefs.putInt(PREF_BORDER_MODE, 0);
                        applyProps();
                        rebuild();
                    } else if (getActivity() instanceof MainActivity) {
                        ((MainActivity) getActivity()).showColorPickerDialog(DIALOG_BORDER,
                                ObsidianPrefs.getInt(PREF_BORDER_COLOR, defaultColor()) | 0xFF000000, false, true, true);
                    }
                })
                .setNegativeButton(R.string.close, null)
                .show());
    }

    /** Scrive le scelte come proprieta' di sistema (le legge la mod dentro l'app Telefono). */
    private static void applyProps() {
        final int fill = ObsidianPrefs.getInt(PREF_FILL_MODE, 0);
        final int fillColor = ObsidianPrefs.getInt(PREF_FILL_COLOR, defaultColor());
        final int width = ObsidianPrefs.getBoolean(PREF_BORDER_ON, false) ? ObsidianPrefs.getInt(PREF_BORDER_W, 3) : 0;
        final String border = ObsidianPrefs.getInt(PREF_BORDER_MODE, 0) == 0 ? "accent"
                : String.valueOf(ObsidianPrefs.getInt(PREF_BORDER_COLOR, defaultColor()) | 0xFF000000);
        final int numMode = ObsidianPrefs.getInt(PREF_NUM_MODE, 0);
        final String number = numMode == 0 ? "0" : numMode == 1 ? "accent"
                : String.valueOf(ObsidianPrefs.getInt(PREF_NUM_COLOR, defaultColor()) | 0xFF000000);
        new Thread(() -> Shell.cmd(
                "setprop persist.obsidian.dial_corner \"" + (cornerLevel() == 0 ? "" : String.valueOf(CORNER_SCALE[cornerLevel()])) + "\"",
                "setprop " + DialerKeypadMod.PROP_FAV_BORDER + " " + (ObsidianPrefs.getBoolean(PREF_FAV_BORDER, false) ? "1" : "0"),
                "setprop " + DialerKeypadMod.PROP_PHOTO + " " + (it.tugaia56.obsidian.ui.PureAndroidFilter.active() ? 0 : Math.max(0, Math.min(3, ObsidianPrefs.getInt(PREF_PHOTO, 0)))),
                "setprop " + DialerKeypadMod.PROP_SLIDER + " " + sliderStyle(),
                "setprop " + DialerKeypadMod.PROP_SLIDER_BG + " " + stripStyle(),
                "setprop " + DialerKeypadMod.PROP_CALL_BTN + " " + (ObsidianPrefs.getBoolean(PREF_CALL_BTN, false) ? "1" : "0"),
                "setprop " + DialerKeypadMod.PROP_FULL_CALL + " " + (ObsidianPrefs.getBoolean(PREF_FULL_CALL, false) ? "1" : "0"),
                "setprop " + DialerKeypadMod.PROP_FAV_BIG + " " + (!it.tugaia56.obsidian.ui.PureAndroidFilter.active() && ObsidianPrefs.getBoolean(PREF_FAV_BIG, false) ? "1" : "0"),
                "setprop " + DialerKeypadMod.PROP_NUMBER + " " + number,
                "setprop " + DialerKeypadMod.PROP_FILL + " " + fill,
                "setprop " + DialerKeypadMod.PROP_FILL_COLOR + " " + fillColor,
                "setprop " + DialerKeypadMod.PROP_BORDER + " " + width,
                "setprop " + DialerKeypadMod.PROP_BORDER_COLOR + " " + border).exec()).start();
    }
}
