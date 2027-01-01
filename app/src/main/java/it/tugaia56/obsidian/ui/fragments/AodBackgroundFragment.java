package it.tugaia56.obsidian.ui.fragments;

import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.ConcatAdapter;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import org.greenrobot.eventbus.EventBus;
import org.greenrobot.eventbus.Subscribe;
import org.greenrobot.eventbus.ThreadMode;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

import it.tugaia56.obsidian.R;
import it.tugaia56.obsidian.ui.activity.MainActivity;
import it.tugaia56.obsidian.ui.adapters.GroupUtils;
import it.tugaia56.obsidian.ui.adapters.ListWidgetAdapter;
import it.tugaia56.obsidian.ui.adapters.SliderWidgetAdapter;
import it.tugaia56.obsidian.ui.events.ColorSelectedEvent;
import it.tugaia56.obsidian.utils.AppUtils;
import it.tugaia56.obsidian.utils.ObsidianPrefs;
import it.tugaia56.obsidian.utils.ObsidianTheme;

/** Sfondo dell'AOD: nessuno, colore o immagine, con il velo "Scurisci" (vedi AodBackgroundMod). */
public class AodBackgroundFragment extends Fragment {

    private static final String KEY_MODE   = "aod_background_mode";
    private static final String KEY_COLOR  = "aod_background_color";
    private static final String KEY_DIM    = "aod_background_dim";
    private static final String KEY_STAMP  = "aod_background_stamp";   // cambia con l'immagine: avvisa il modulo
    private static final int COLOR_DIALOG_ID = 7741;

    private RecyclerView mRv;
    private ActivityResultLauncher<String> mPickImage;

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EventBus.getDefault().register(this);
        mPickImage = registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> {
            if (uri == null) return;
            if (copyImage(uri)) {
                ObsidianPrefs.putString(KEY_STAMP, String.valueOf(System.currentTimeMillis()));
                rebuild();
            } else {
                Toast.makeText(requireContext(), R.string.qs_header_pick_error, Toast.LENGTH_SHORT).show();
            }
        });
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        EventBus.getDefault().unregister(this);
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

    private static File imageFile() {
        return new File(Environment.getExternalStorageDirectory(), ".obsidian/aod_background");
    }

    private int mode() {
        try {
            return Integer.parseInt(ObsidianPrefs.getString(KEY_MODE, "0"));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private void rebuild() {
        if (mRv == null) return;
        int mode = mode();
        String[] modes = modes();
        List<Object> rows = new ArrayList<>();
        rows.add(new ListWidgetAdapter.ListItem(getString(R.string.aod_background_type),
                modes[mode >= 0 && mode < modes.length ? mode : 0], this::showModeDialog));
        if (mode == 1) {
            boolean accent = ObsidianPrefs.getBoolean(KEY_COLOR + "_use_accent", true);
            String value = accent ? getString(R.string.color_mode_accent)
                    : String.format("#%06X", ObsidianPrefs.getInt(KEY_COLOR, 0xFF000000) & 0xFFFFFF);
            rows.add(new ListWidgetAdapter.ListItem(getString(R.string.aod_background_color), value, this::showColorDialog));
        }
        if (mode == 2) {
            rows.add(new ListWidgetAdapter.ListItem(getString(R.string.aod_background_pick),
                    getString(imageFile().exists() ? R.string.aod_background_chosen : R.string.aod_background_missing),
                    () -> {
                        if (!AppUtils.hasStoragePermission()) AppUtils.requestStoragePermission(requireActivity());
                        else mPickImage.launch("image/*");
                    }));
        }
        if (mode != 0) {
            rows.add(new SliderWidgetAdapter.SliderItem(getString(R.string.aod_background_dim),
                    ObsidianPrefs.getInt(KEY_DIM, 50), 0, 90, "%", 50,
                    value -> ObsidianPrefs.putInt(KEY_DIM, value)));
        }
        List<RecyclerView.Adapter<?>> chain = new ArrayList<>();
        GroupUtils.addGroup(chain, rows);
        mRv.setAdapter(new ConcatAdapter(chain.toArray(new RecyclerView.Adapter<?>[0])));
    }

    private String[] modes() {
        return new String[]{getString(R.string.aod_background_none),
                getString(R.string.aod_background_color), getString(R.string.aod_background_image)};
    }

    private void showModeDialog() {
        final int[] selected = {mode()};
        ObsidianTheme.themeDialog(new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.aod_background_type)
                .setSingleChoiceItems(modes(), selected[0], (d, which) -> selected[0] = which)
                .setPositiveButton(R.string.apply, (d, w) -> {
                    ObsidianPrefs.putString(KEY_MODE, String.valueOf(selected[0]));
                    rebuild();
                })
                .setNegativeButton(R.string.cancel, null)
                .show());
    }

    private void showColorDialog() {
        String[] entries = {getString(R.string.color_mode_accent), getString(R.string.color_mode_custom)};
        final int[] selected = {ObsidianPrefs.getBoolean(KEY_COLOR + "_use_accent", true) ? 0 : 1};
        ObsidianTheme.themeDialog(new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.aod_background_color)
                .setSingleChoiceItems(entries, selected[0], (d, which) -> selected[0] = which)
                .setPositiveButton(R.string.apply, (d, w) -> {
                    if (selected[0] == 0) {
                        ObsidianPrefs.putBoolean(KEY_COLOR + "_use_accent", true);
                        rebuild();
                    } else if (getActivity() instanceof MainActivity activity) {
                        activity.showColorPickerDialog(COLOR_DIALOG_ID,
                                ObsidianPrefs.getInt(KEY_COLOR, 0xFF000000), true, true, true);
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show());
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onColorSelected(ColorSelectedEvent event) {
        if (event.dialogId() != COLOR_DIALOG_ID) return;
        ObsidianPrefs.putInt(KEY_COLOR, event.color());
        ObsidianPrefs.putBoolean(KEY_COLOR + "_use_accent", false);
        rebuild();
    }

    private boolean copyImage(Uri uri) {
        try {
            File dest = imageFile();
            File dir = dest.getParentFile();
            if (dir != null && !dir.exists() && !dir.mkdirs()) return false;
            try (InputStream in = requireContext().getContentResolver().openInputStream(uri);
                 FileOutputStream out = new FileOutputStream(dest)) {
                if (in == null) return false;
                byte[] buffer = new byte[8192];
                int n;
                while ((n = in.read(buffer)) > 0) out.write(buffer, 0, n);
            }
            return true;
        } catch (Throwable t) {
            return false;
        }
    }
}
