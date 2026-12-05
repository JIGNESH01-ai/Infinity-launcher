package net.kdt.pojavlaunch.fragments;

import net.kdt.pojavlaunch.extra.ExtraConstants;
import net.kdt.pojavlaunch.extra.ExtraCore;
import net.kdt.pojavlaunch.infinity.ui.HomeDashboardFragment;

/**
 * Retained for compatibility with legacy callers (such as {@link LocalLoginFragment})
 * while rendering the full Infinity Launcher horizontal Home Dashboard.
 */
public class MainMenuFragment extends HomeDashboardFragment {
    public static final String TAG = "MainMenuFragment";

    @Override
    public void onResume() {
        super.onResume();
        ExtraCore.setValue(ExtraConstants.REFRESH_ACCOUNT_SPINNER, true);
    }
}
