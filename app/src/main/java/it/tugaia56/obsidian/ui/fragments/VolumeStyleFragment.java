package it.tugaia56.obsidian.ui.fragments;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import it.tugaia56.obsidian.ui.activity.MainActivity;


import java.util.List;

import it.tugaia56.obsidian.R;
import it.tugaia56.obsidian.ui.adapters.NavAdapter;

/**
 * Sub-screen for Volume Adjust Icon presets.
 * Two NavItems: Round (RVD) and Square (SVD).
 * Selecting one preset automatically clears the other so they stay mutually exclusive.
 */
public class VolumeStyleFragment extends Fragment {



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

        List<NavAdapter.NavItem> items = List.of(

                new NavAdapter.NavItem(
                        R.drawable.ic_sysui_volume,
                        getString(R.string.vol_panel_section),
                        getString(R.string.vol_panel_section_summary),
                        () -> navigate(new VolumePanelFragment(),
                                getString(R.string.vol_panel_section))),

                new NavAdapter.NavItem(
                        R.drawable.ic_sysui_volume,
                        getString(R.string.vol_btn_section),
                        getString(R.string.vol_btn_section_summary),
                        () -> navigate(new VolumeButtonsFragment(),
                                getString(R.string.vol_btn_section)))
        );

        ((RecyclerView) view).setAdapter(new NavAdapter(items, 0xFF536DFE)); // indigo accent, colore categoria "Pannello Volume"
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private void navigate(Fragment fragment, String title) {
        if (getActivity() instanceof MainActivity)
            ((MainActivity) getActivity()).navigateTo(fragment, title);
    }
}
