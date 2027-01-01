package it.tugaia56.obsidian.ui.fragments;

import android.app.AlertDialog;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.RemoteViews;
import android.widget.TextView;
import android.widget.Toast;
import androidx.fragment.app.Fragment;
import com.topjohnwu.superuser.Shell;
import it.tugaia56.obsidian.R;
import it.tugaia56.obsidian.ui.adapters.ListWidgetAdapter;
import it.tugaia56.obsidian.utils.ObsidianPrefs;
import it.tugaia56.obsidian.utils.ObsidianTheme;
import java.util.ArrayList;
import java.util.List;

/** Scelta "meteo Oxydian o un widget" delle pagine meteo (schermata di blocco e AOD). */
final class WeatherWidgetPicker {

    /** Id dei due host dei widget in SystemUI (LockAppWidget.HOST_ID e AOD_HOST_ID). */
    static final int LOCK_HOST_ID = 2909;
    static final int AOD_HOST_ID = 2910;

    private final Fragment mFragment;
    private final String mKey;
    private final int mHostId;
    private final Runnable mRebuild;

    WeatherWidgetPicker(Fragment fragment, String key, int hostId, Runnable rebuild) {
        mFragment = fragment;
        mKey = key;
        mHostId = hostId;
        mRebuild = rebuild;
    }

    ListWidgetAdapter.ListItem choiceItem() {
        String title = getString(R.string.weather_style_title);
        ComponentName chosen = ComponentName.unflattenFromString(ObsidianPrefs.getString(mKey, ""));
        String label = getString(R.string.weather_style_oxydian);
        if (chosen != null) {
            for (AppWidgetProviderInfo info : AppWidgetManager.getInstance(requireContext()).getInstalledProviders()) {
                if (chosen.equals(info.provider)) { label = widgetLabel(info); break; }
            }
        }
        return new ListWidgetAdapter.ListItem(title, label, () -> showWidgetDialog(title));
    }

    /** Riga "Impostazioni widget", solo se il widget scelto ha una sua pagina di configurazione. */
    ListWidgetAdapter.ListItem settingsItem() {
        ComponentName chosen = ComponentName.unflattenFromString(ObsidianPrefs.getString(mKey, ""));
        if (chosen == null) return null;
        for (AppWidgetProviderInfo info : AppWidgetManager.getInstance(requireContext()).getInstalledProviders()) {
            if (!chosen.equals(info.provider) || info.configure == null) continue;
            ComponentName configure = info.configure;
            ListWidgetAdapter.ListItem item = new ListWidgetAdapter.ListItem(
                    getString(R.string.weather_widget_settings), getString(R.string.weather_widget_settings_summary),
                    () -> openWidgetSettings(chosen, configure));
            item.useAccentColor = false;
            return item;
        }
        return null;
    }

    /** La pagina spesso non e' esportata e l'id del widget appartiene a SystemUI: servono i permessi root. */
    private void openWidgetSettings(ComponentName provider, ComponentName configure) {
        Shell.cmd("dumpsys appwidget").submit(result -> {
            if (!isAdded()) return;
            int id = 0, found = 0;
            boolean ours = false;
            for (String line : result.getOut()) {
                String t = line.trim();
                int at = t.indexOf("] id=");
                if (at >= 0) {
                    try { id = Integer.parseInt(t.substring(at + 5).trim()); } catch (NumberFormatException e) { id = 0; }
                    ours = false;
                } else if (t.startsWith("host=")) {
                    ours = t.contains("hostId:" + mHostId + ", pkg:com.android.systemui");
                } else if (ours && t.startsWith("provider=")
                        && t.contains("ComponentInfo{" + provider.flattenToString() + "}")) {
                    found = id;
                }
            }
            if (found == 0) {
                Toast.makeText(requireContext(), R.string.weather_widget_settings_wait, Toast.LENGTH_LONG).show();
                return;
            }
            Shell.cmd("am start -a android.appwidget.action.APPWIDGET_CONFIGURE -n '" + configure.flattenToString()
                    + "' --ei appWidgetId " + found).submit();
        });
    }

    private String appLabel(String packageName) {
        PackageManager pm = requireContext().getPackageManager();
        try { return pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString(); }
        catch (PackageManager.NameNotFoundException e) { return packageName; }
    }

    private String widgetLabel(AppWidgetProviderInfo info) {
        String app = appLabel(info.provider.getPackageName());
        String name = info.loadLabel(requireContext().getPackageManager());
        return name.equals(app) ? app : app + " - " + name;
    }

    /** Anteprima del widget: immagine dell'app, oppure il suo layout di anteprima, oppure l'icona. */
    private View widgetPreview(AppWidgetProviderInfo info, ViewGroup parent) {
        Context context = requireContext();
        try {
            Drawable image = info.loadPreviewImage(context, 0);
            if (image == null && info.previewLayout != 0) {
                return new RemoteViews(info.provider.getPackageName(), info.previewLayout).apply(context, parent);
            }
            ImageView view = new ImageView(context);
            view.setImageDrawable(image != null ? image : info.loadIcon(context, 0));
            view.setScaleType(ImageView.ScaleType.FIT_CENTER);
            return view;
        } catch (Throwable t) {
            ImageView view = new ImageView(context);
            view.setImageDrawable(info.loadIcon(context, 0));
            return view;
        }
    }

    private void showWidgetDialog(String title) {
        List<AppWidgetProviderInfo> widgets = new ArrayList<>(
                AppWidgetManager.getInstance(requireContext()).getInstalledProviders());
        widgets.sort((a, b) -> widgetLabel(a).compareToIgnoreCase(widgetLabel(b)));
        AlertDialog[] dialog = new AlertDialog[1];

        ListView listView = new ListView(requireContext());
        listView.setAdapter(new BaseAdapter() {
            @Override public int getCount() { return widgets.size() + 1; }
            @Override public Object getItem(int position) { return position; }
            @Override public long getItemId(int position) { return position; }
            @Override public View getView(int position, View convertView, ViewGroup parent) {
                LinearLayout row = new LinearLayout(requireContext());
                row.setOrientation(LinearLayout.VERTICAL);
                row.setGravity(Gravity.CENTER_HORIZONTAL);
                row.setPadding(dp(16), dp(12), dp(16), dp(12));
                TextView text = new TextView(requireContext());
                text.setTextColor(ObsidianTheme.systemDialogTextColor(requireContext()));
                text.setTextSize(16);
                text.setGravity(Gravity.CENTER_HORIZONTAL);
                if (position == 0) {
                    text.setText(R.string.weather_style_oxydian);
                } else {
                    AppWidgetProviderInfo info = widgets.get(position - 1);
                    FrameLayout frame = new FrameLayout(requireContext());
                    frame.addView(widgetPreview(info, frame), new FrameLayout.LayoutParams(dp(240), dp(130), Gravity.CENTER));
                    row.addView(frame, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(130)));
                    text.setText(widgetLabel(info));
                }
                row.addView(text);
                // il tocco va alla riga, non ai pulsanti disegnati nell'anteprima
                return new FrameLayout(requireContext()) {
                    { addView(row); }
                    @Override public boolean onInterceptTouchEvent(android.view.MotionEvent ev) { return true; }
                };
            }
        });
        listView.setOnItemClickListener((parent, v, position, id) -> {
            ObsidianPrefs.putString(mKey,
                    position == 0 ? "" : widgets.get(position - 1).provider.flattenToString());
            dialog[0].dismiss();
            rebuild();
        });

        dialog[0] = new AlertDialog.Builder(requireContext())
                .setTitle(title)
                .setView(listView)
                .setNegativeButton(R.string.cancel, null)
                .show();
        ObsidianTheme.themeDialog(dialog[0]);
    }

    private Context requireContext() { return mFragment.requireContext(); }

    private String getString(int id) { return mFragment.getString(id); }

    private boolean isAdded() { return mFragment.isAdded(); }

    private void rebuild() { mRebuild.run(); }

    private int dp(int v) { return Math.round(v * requireContext().getResources().getDisplayMetrics().density); }
}
