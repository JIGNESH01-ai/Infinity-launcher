package net.kdt.pojavlaunch;

import static android.content.res.Configuration.ORIENTATION_PORTRAIT;

import android.Manifest;
import android.animation.ValueAnimator;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.system.Os;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentContainerView;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentTransaction;
import androidx.lifecycle.Lifecycle;

import com.kdt.mcgui.ProgressLayout;

import net.kdt.pojavlaunch.authenticator.AuthType;
import net.kdt.pojavlaunch.authenticator.BackgroundLogin;
import net.kdt.pojavlaunch.authenticator.accounts.Account;
import net.kdt.pojavlaunch.authenticator.accounts.Accounts;
import net.kdt.pojavlaunch.authenticator.listener.LoginListener;
import net.kdt.pojavlaunch.extra.ExtraConstants;
import net.kdt.pojavlaunch.extra.ExtraCore;
import net.kdt.pojavlaunch.extra.ExtraListener;
import net.kdt.pojavlaunch.fragments.MicrosoftLoginFragment;
import net.kdt.pojavlaunch.fragments.SelectAuthFragment;
import net.kdt.pojavlaunch.infinity.core.AccountStore;
import net.kdt.pojavlaunch.infinity.core.AnimatedBackgroundView;
import net.kdt.pojavlaunch.infinity.core.AutoBackupManager;
import net.kdt.pojavlaunch.infinity.core.DownloadCenterManager;
import net.kdt.pojavlaunch.infinity.core.InfinityBranding;
import net.kdt.pojavlaunch.infinity.core.InfinityDesignStore;
import net.kdt.pojavlaunch.infinity.core.InfinityPrefs;
import net.kdt.pojavlaunch.infinity.core.InfinityToast;
import net.kdt.pojavlaunch.infinity.core.InfinityUi;
import net.kdt.pojavlaunch.infinity.core.NotificationCenterStore;
import net.kdt.pojavlaunch.infinity.ui.ContentHubFragment;
import net.kdt.pojavlaunch.infinity.ui.CustomizeStudioFragment;
import net.kdt.pojavlaunch.infinity.ui.HomeDashboardFragment;
import net.kdt.pojavlaunch.infinity.ui.InfinityNav;
import net.kdt.pojavlaunch.infinity.ui.SettingsHubFragment;
import net.kdt.pojavlaunch.infinity.ui.ToolsCenterFragment;
import net.kdt.pojavlaunch.infinity.ui.VersionsFragment;
import net.kdt.pojavlaunch.instances.Instance;
import net.kdt.pojavlaunch.instances.InstanceInstaller;
import net.kdt.pojavlaunch.instances.Instances;
import net.kdt.pojavlaunch.lifecycle.ContextAwareDoneListener;
import net.kdt.pojavlaunch.lifecycle.ContextExecutor;
import net.kdt.pojavlaunch.modloaders.modpacks.imagecache.IconCacheJanitor;
import net.kdt.pojavlaunch.prefs.LauncherPreferences;
import net.kdt.pojavlaunch.progresskeeper.ProgressKeeper;
import net.kdt.pojavlaunch.progresskeeper.TaskCountListener;
import net.kdt.pojavlaunch.services.ProgressServiceKeeper;
import net.kdt.pojavlaunch.tasks.AsyncVersionList;
import net.kdt.pojavlaunch.tasks.MoJsonDownloader;
import net.kdt.pojavlaunch.tasks.MoJsonExtras;
import net.kdt.pojavlaunch.utils.NotificationUtils;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class LauncherActivity extends BaseActivity implements LoginListener {
    public static final String SETTING_FRAGMENT_TAG = "SETTINGS_FRAGMENT";

    private View mShellRoot;
    private AnimatedBackgroundView mAnimatedBg;
    private LinearLayout mShellColumns;
    private LinearLayout mMainColumn;
    private LinearLayout mTopBar;
    private View mContentScrimHost;
    private LinearLayout mSidebar;
    private ImageView mSidebarLogo;
    private View mBrandTextGroup;
    private LinearLayout mSidebarProfile;
    private ImageView mSidebarAvatar;
    private View mSidebarProfileText;
    private TextView mSidebarUsername;
    private TextView mSidebarAccountType;
    private LinearLayout mNavContainer;
    private TextView mSidebarCredit;
    private LinearLayout mSidebarSocials;
    private ImageButton mMenuToggle;
    private ImageButton mBackButton;
    private TextView mTopTitle;
    private TextView mTopRamChip;
    private TextView mTopDlChip;
    private ImageButton mSearchButton;
    private ImageButton mNotifButton;
    private TextView mNotifBadge;
    private ImageButton mSettingsButton;
    private ProgressBar mAuthProgress;
    private TextView mNotificationBanner;
    private FragmentContainerView mFragmentView;
    private ProgressLayout mProgressLayout;

    private ProgressServiceKeeper mProgressServiceKeeper;
    private NotificationManager mNotificationManager;
    private static ActivityResultLauncher<String> mRequestPermissionLauncher;

    private final Map<InfinityNav, View> mNavViews = new EnumMap<>(InfinityNav.class);
    private InfinityNav mActiveTab = InfinityNav.HOME;
    private boolean mSidebarCollapsed = false;
    private final Handler mUiHandler = new Handler(Looper.getMainLooper());
    private final Runnable mNotifListener = this::refreshNotificationBadge;
    private final Runnable mHideBannerRunnable = () -> {
        if (mNotificationBanner != null) {
            mNotificationBanner.animate().alpha(0f).setDuration(180)
                    .withEndAction(() -> mNotificationBanner.setVisibility(View.GONE))
                    .start();
        }
    };

    private final DownloadCenterManager.Listener mDownloadQueueListener = items -> updateDownloadBadges(items);

    /* Sync sidebar active state, top title & back button with fragment transitions */
    private final FragmentManager.FragmentLifecycleCallbacks mFragmentCallbackListener =
            new FragmentManager.FragmentLifecycleCallbacks() {
                @Override
                public void onFragmentResumed(@NonNull FragmentManager fm, @NonNull Fragment f) {
                    if (f.getId() != R.id.container_fragment) return;
                    InfinityNav matched = InfinityNav.fromFragment(f);
                    if (matched != null) {
                        mActiveTab = matched;
                        mTopTitle.setText(matched.getLabel());
                        updateSidebarSelection(matched);
                        updateContentScrim(matched == InfinityNav.HOME);
                    }
                    int backCount = fm.getBackStackEntryCount();
                    mBackButton.setVisibility(backCount > 0 ? View.VISIBLE : View.GONE);
                    mSettingsButton.setImageResource(
                            matched == InfinityNav.SETTINGS ? R.drawable.ic_inf_home : R.drawable.ic_inf_settings
                    );
                    refreshRamChip();
                    refreshNotificationBadge();
                }
            };

    /* Listener for the back button in settings */
    private final ExtraListener<String> mBackPreferenceListener = (key, value) -> {
        if ("true".equals(value)) onBackPressed();
        return false;
    };

    /* Listener for the auth method selection screen */
    private final ExtraListener<Boolean> mSelectAuthMethod = (key, value) -> {
        FragmentManager manager = getSupportFragmentManager();
        if (!value || manager.isStateSaved()) return false;
        Tools.swapFragment(this, SelectAuthFragment.class, SelectAuthFragment.TAG, null);
        return false;
    };

    /* Login listeners migrated cleanly from legacy AccountSpinner */
    private class LoginExtraListener implements ExtraListener<String> {
        private final AuthType mAuthType;

        LoginExtraListener(AuthType authType) {
            this.mAuthType = authType;
        }

        @Override
        public boolean onValueSet(String key, @NonNull String value) {
            Tools.runOnUiThread(() -> {
                if (mAuthProgress != null) {
                    mAuthProgress.setVisibility(View.VISIBLE);
                    mAuthProgress.setProgress(0);
                }
            });
            BackgroundLogin backgroundLogin = mAuthType.createAuth();
            backgroundLogin.createAccount(LauncherActivity.this, value);
            return false;
        }
    }

    private final ExtraListener<String> mMicrosoftLoginListener = new LoginExtraListener(AuthType.MICROSOFT);
    private final ExtraListener<String> mElyByLoginListener = new LoginExtraListener(AuthType.ELY_BY);
    private final ExtraListener<String[]> mMojangLoginListener = (key, value) -> {
        try {
            if (value == null || value.length == 0 || !Tools.isValidString(value[0])) return false;
            Account account = Accounts.create(acc -> {
                acc.username = value[0].trim();
                acc.authType = AuthType.LOCAL;
                acc.isMicrosoft = false;
                acc.accessToken = "0";
                acc.refreshToken = "0";
                acc.profileId = AccountStore.INSTANCE.offlineUuidForUsername(acc.username);
            });
            onLoginDone(account);
        } catch (IOException e) {
            onLoginError(e);
        }
        return false;
    };

    private final ExtraListener<Boolean> mRefreshAccountsListener = (k, v) -> {
        refreshSidebarAccount();
        return false;
    };

    /* Settings shortcut button in top bar */
    private final View.OnClickListener mSettingButtonListener = v -> {
        InfinityUi.INSTANCE.clickFeedback(v);
        if (mActiveTab == InfinityNav.SETTINGS && getSupportFragmentManager().getBackStackEntryCount() == 0) {
            navigateToTab(InfinityNav.HOME.getId(), 0);
        } else {
            navigateToTab(InfinityNav.SETTINGS.getId(), SettingsHubFragment.TAB_ENGINE);
        }
    };

    private final ExtraListener<Boolean> mLaunchGameListener = (key, value) -> {
        if (!ProgressLayout.ensureNoOngoingTasks(this)) return false;

        Instance selectedInstance = Instances.loadSelectedInstance();
        if (selectedInstance == null) {
            InfinityToast.warn(this, getString(R.string.no_instance));
            return false;
        }
        if (selectedInstance.installer != null) {
            selectedInstance.installer.start();
            return false;
        }
        if (!Tools.isValidString(selectedInstance.versionId)) {
            InfinityToast.warn(this, getString(R.string.error_no_version));
            return false;
        }
        if (Accounts.getCurrent() == null) {
            InfinityToast.warn(this, getString(R.string.no_saved_accounts));
            navigateToTab(InfinityNav.ACCOUNTS.getId(), 0);
            return false;
        }
        String normalizedVersionId = MoJsonExtras.normalizeVersionId(selectedInstance.versionId);
        JVersionList.Version mcVersion = MoJsonExtras.getListedVersion(normalizedVersionId);
        new MoJsonDownloader().start(
                this.getAssets(),
                mcVersion,
                normalizedVersionId,
                new ContextAwareDoneListener(this, normalizedVersionId)
        );
        return false;
    };

    private final TaskCountListener mDoubleLaunchPreventionListener = taskCount -> {
        Tools.runOnUiThread(() -> {
            if (taskCount > 0 && mNotificationManager != null) {
                mNotificationManager.cancel(NotificationUtils.NOTIFICATION_ID_GAME_START);
            }
            updateDownloadBadges(DownloadCenterManager.INSTANCE.snapshot());
        });
        return false;
    };

    @Override
    protected boolean shouldIgnoreNotch() {
        return getResources().getConfiguration().orientation == ORIENTATION_PORTRAIT;
    }

    @Override
    public boolean setFullscreen() {
        return false;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        applyPreferredOrientation();
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_pojav_launcher);
        MoJsonDownloader.prepareSubstitutionMap(getAssets());

        try {
            Os.setenv("TMPDIR", Tools.DIR_CACHE.getAbsolutePath(), true);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }

        IconCacheJanitor.runJanitor();
        getWindow().setBackgroundDrawable(null);
        bindViews();
        applyShellAppearance();
        buildSidebarNav();
        wireFooterSocials();

        mRequestPermissionLauncher = this.registerForActivityResult(
                new ActivityResultContracts.RequestPermission(),
                isAllowed -> {
                    if (!isAllowed) {
                        Tools.runOnUiThread(() ->
                                Toast.makeText(this, R.string.notification_permission_toast, Toast.LENGTH_LONG).show());
                    }
                }
        );
        checkNotificationPermission();

        mNotificationManager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        ProgressKeeper.addTaskCountListener(mDoubleLaunchPreventionListener);
        ProgressKeeper.addTaskCountListener((mProgressServiceKeeper = new ProgressServiceKeeper(this)));
        ProgressKeeper.addTaskCountListener(mProgressLayout);

        mSettingsButton.setOnClickListener(mSettingButtonListener);
        mMenuToggle.setOnClickListener(v -> {
            InfinityUi.INSTANCE.clickFeedback(v);
            toggleSidebarCollapsed();
        });
        mBackButton.setOnClickListener(v -> {
            InfinityUi.INSTANCE.clickFeedback(v);
            onBackPressed();
        });
        mSidebarProfile.setOnClickListener(v -> {
            InfinityUi.INSTANCE.clickFeedback(v);
            navigateToTab(InfinityNav.ACCOUNTS.getId(), 0);
        });
        mTopRamChip.setOnClickListener(v -> {
            InfinityUi.INSTANCE.clickFeedback(v);
            navigateToTab(InfinityNav.TOOLS.getId(), ToolsCenterFragment.TAB_RAM_JAVA);
        });
        mTopDlChip.setOnClickListener(v -> {
            InfinityUi.INSTANCE.clickFeedback(v);
            navigateToTab(InfinityNav.DOWNLOADS.getId(), 0);
        });
        if (mSearchButton != null) {
            mSearchButton.setOnClickListener(v -> {
                InfinityUi.INSTANCE.clickFeedback(v);
                openGlobalSearchDialog();
            });
        }
        if (mNotifButton != null) {
            mNotifButton.setOnClickListener(v -> {
                InfinityUi.INSTANCE.clickFeedback(v);
                openNotificationCenterDialog();
            });
        }

        ExtraCore.addExtraListener(ExtraConstants.BACK_PREFERENCE, mBackPreferenceListener);
        ExtraCore.addExtraListener(ExtraConstants.SELECT_AUTH_METHOD, mSelectAuthMethod);
        ExtraCore.addExtraListener(ExtraConstants.LAUNCH_GAME, mLaunchGameListener);
        ExtraCore.addExtraListener(ExtraConstants.MOJANG_LOGIN_TODO, mMojangLoginListener);
        ExtraCore.addExtraListener(ExtraConstants.MICROSOFT_LOGIN_TODO, mMicrosoftLoginListener);
        ExtraCore.addExtraListener(ExtraConstants.ELYBY_LOGIN_TODO, mElyByLoginListener);
        ExtraCore.addExtraListener(ExtraConstants.REFRESH_ACCOUNT_SPINNER, mRefreshAccountsListener);

        if (!InfinityPrefs.isReduceBgTasksEnabled(this)) {
            new AsyncVersionList().getVersionList(versions -> ExtraCore.setValue(ExtraConstants.RELEASE_TABLE, versions));
        }

        mProgressLayout.observe(ProgressLayout.DOWNLOAD_GAME);
        mProgressLayout.observe(ProgressLayout.UNPACK_RUNTIME);
        mProgressLayout.observe(ProgressLayout.INSTALL_MODPACK);
        mProgressLayout.observe(ProgressLayout.AUTHENTICATE);
        mProgressLayout.observe(ProgressLayout.DOWNLOAD_VERSION_LIST);
        mProgressLayout.observe(ProgressLayout.INSTANCE_INSTALL);
        mProgressLayout.observe(ProgressLayout.DATA_MIGRATION);

        PojavApplication.sExecutorService.execute(() -> {
            AccountStore.INSTANCE.ensureDefaultAccountSelected(this);
            Account current = Accounts.getCurrent();
            Tools.runOnUiThread(this::refreshSidebarAccount);
            if (current != null) {
                refreshOnlineAccount(current);
            }
            try {
                File backup = AutoBackupManager.runIfDue(this);
                if (backup != null) {
                    NotificationCenterStore.record("Auto-backup saved: " + backup.getName(), "SUCCESS");
                }
            } catch (Throwable ignored) {}
        });

        updateSidebarSelection(InfinityNav.HOME);
        updateContentScrim(true);
        refreshRamChip();
        refreshNotificationBadge();
    }

    private void applyPreferredOrientation() {
        String mode = InfinityPrefs.getOrientationMode(this);
        if (InfinityPrefs.ORIENTATION_LANDSCAPE.equals(mode)) {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        } else {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_FULL_USER);
        }
    }

    /** Public live-refresh contract called by CustomizeStudioFragment & SettingsHubFragment. */
    public void applyDesignLive() {
        applyShellAppearance();
        buildSidebarNav();
        updateSidebarSelection(mActiveTab);
        updateContentScrim(mActiveTab == InfinityNav.HOME);
        refreshNotificationBadge();
    }

    private void applyShellAppearance() {
        InfinityDesignStore.DesignPreset design = InfinityDesignStore.active();
        InfinityDesignStore.ThemeConfig theme = design.getTheme();
        InfinityDesignStore.SidebarConfig sb = design.getSidebar();
        boolean amoled = InfinityPrefs.isAmoledMode(this);

        int bgBase = amoled ? Color.BLACK : theme.getBgColor();
        mShellRoot.setBackgroundColor(bgBase);

        // Full-bleed Minecraft biome / custom image / GIF / WebP / MP4 + built-in animated effects
        if (mAnimatedBg != null) {
            mAnimatedBg.applyConfig(
                    design.getBackground(),
                    design.getAnimated(),
                    bgBase,
                    design.getAnimation().getEnabled(),
                    false
            );
        }

        // Single sidebar positioning (LEFT default or RIGHT — NEVER duplicated)
        if (mShellColumns != null && mSidebar != null && mMainColumn != null) {
            boolean wantRight = "RIGHT".equals(sb.getPosition());
            boolean isRight = mShellColumns.indexOfChild(mSidebar) > mShellColumns.indexOfChild(mMainColumn);
            if (wantRight != isRight) {
                mShellColumns.removeView(mSidebar);
                if (wantRight) mShellColumns.addView(mSidebar);
                else mShellColumns.addView(mSidebar, 0);
            }
        }

        // Sidebar visual style & background color
        int sbColor = amoled ? Color.argb(242, 0, 0, 0) : theme.getSidebarColor();
        String sbStyle = sb.getStyle();
        int borderCol = theme.getBorderColor();
        if ("SOLID".equals(sbStyle)) {
            mSidebar.setBackgroundColor(Color.rgb(Color.red(sbColor), Color.green(sbColor), Color.blue(sbColor)));
        } else if ("BORDERED".equals(sbStyle)) {
            mSidebar.setBackground(InfinityUi.INSTANCE.roundedBg(sbColor, 0f, theme.getAccentColor(), InfinityUi.INSTANCE.dp(this, 1)));
        } else if ("FLOATING".equals(sbStyle)) {
            mSidebar.setBackground(InfinityUi.INSTANCE.roundedBg(sbColor, InfinityUi.INSTANCE.dp(this, 14), borderCol, InfinityUi.INSTANCE.dp(this, 1)));
        } else {
            mSidebar.setBackground(InfinityUi.INSTANCE.roundedBg(sbColor, 0f, borderCol, InfinityUi.INSTANCE.dp(this, 1)));
        }
        LinearLayout.LayoutParams sLp = (LinearLayout.LayoutParams) mSidebar.getLayoutParams();
        int floatMargin = "FLOATING".equals(sbStyle) ? InfinityUi.INSTANCE.dp(this, 6) : 0;
        sLp.setMargins(floatMargin, floatMargin, floatMargin, floatMargin);

        // Width & Icon-only state
        boolean compact = InfinityPrefs.isCompactMode(this);
        boolean iconOnly = mSidebarCollapsed || sb.getIconOnly();
        int expandedDp = compact ? Math.min(sb.getWidthDp(), 154) : sb.getWidthDp();
        int targetDp = iconOnly ? 58 : Math.max(120, Math.min(240, expandedDp));
        sLp.width = InfinityUi.INSTANCE.dp(this, targetDp);
        mSidebar.setLayoutParams(sLp);
        applySidebarTextVisibility(iconOnly);

        // Custom launcher logo
        if (mSidebarLogo != null) {
            String customLogo = theme.getCustomLogoPath();
            if (customLogo != null && !customLogo.isEmpty() && new File(customLogo).isFile()) {
                Bitmap lb = BitmapFactory.decodeFile(customLogo);
                if (lb != null) mSidebarLogo.setImageBitmap(lb);
                else mSidebarLogo.setImageResource(R.drawable.ic_infinity_emblem);
            } else {
                mSidebarLogo.setImageResource(R.drawable.ic_infinity_emblem);
            }
        }

        // Custom text color & typeface across shell chrome
        if (mTopTitle != null) mTopTitle.setTextColor(theme.getTextPrimaryColor());
        if (mMenuToggle != null) mMenuToggle.setColorFilter(theme.getTextPrimaryColor());
        if (mSearchButton != null) mSearchButton.setColorFilter(theme.getTextSecondaryColor());
        if (mNotifButton != null) mNotifButton.setColorFilter(theme.getTextSecondaryColor());
        if (mSettingsButton != null) mSettingsButton.setColorFilter(theme.getTextSecondaryColor());
        if (mTopRamChip != null) {
            mTopRamChip.setTextColor(theme.getTextSecondaryColor());
            mTopRamChip.setBackground(InfinityUi.INSTANCE.roundedBg(
                    InfinityUi.INSTANCE.alphaColor(theme.getCardColor(), 180),
                    InfinityUi.INSTANCE.dp(this, 8),
                    theme.getBorderColor(),
                    InfinityUi.INSTANCE.dp(this, 1)
            ));
        }
        InfinityUi.INSTANCE.applyTypefaceTree(mSidebar);
        if (mTopBar != null) InfinityUi.INSTANCE.applyTypefaceTree(mTopBar);
    }

    private void updateContentScrim(boolean isHome) {
        InfinityDesignStore.ThemeConfig theme = InfinityDesignStore.active().getTheme();
        boolean amoled = InfinityPrefs.isAmoledMode(this);
        int base = amoled ? Color.BLACK : theme.getBgColor();
        if (mTopBar != null) {
            int alpha = isHome ? 92 : 212;
            mTopBar.setBackgroundColor(Color.argb(alpha, Color.red(base), Color.green(base), Color.blue(base)));
        }
        if (mContentScrimHost != null) {
            if (isHome) {
                mContentScrimHost.setBackgroundColor(Color.TRANSPARENT);
            } else {
                mContentScrimHost.setBackgroundColor(Color.argb(176, Color.red(base), Color.green(base), Color.blue(base)));
            }
        }
    }

    private void applySidebarTextVisibility(boolean iconOnly) {
        int textVis = iconOnly ? View.GONE : View.VISIBLE;
        if (mBrandTextGroup != null) mBrandTextGroup.setVisibility(textVis);
        if (mSidebarProfileText != null) mSidebarProfileText.setVisibility(textVis);
        if (mSidebarCredit != null) mSidebarCredit.setVisibility(textVis);
        if (mSidebarSocials != null) mSidebarSocials.setVisibility(textVis);
        for (View row : mNavViews.values()) {
            View lbl = row.findViewById(R.id.inf_nav_label);
            if (lbl != null) lbl.setVisibility(textVis);
        }
    }

    private void buildSidebarNav() {
        mNavContainer.removeAllViews();
        mNavViews.clear();
        InfinityDesignStore.SidebarConfig sb = InfinityDesignStore.active().getSidebar();
        int spacingPx = InfinityUi.INSTANCE.dp(this, sb.getItemSpacingDp());
        boolean iconOnly = mSidebarCollapsed || sb.getIconOnly();
        LayoutInflater inflater = LayoutInflater.from(this);
        for (InfinityNav item : InfinityNav.orderedEntries()) {
            View row = inflater.inflate(R.layout.item_inf_nav, mNavContainer, false);
            ImageView icon = row.findViewById(R.id.inf_nav_icon);
            TextView label = row.findViewById(R.id.inf_nav_label);
            icon.setImageResource(item.getIconRes());
            label.setText(item.getLabel());
            label.setVisibility(iconOnly ? View.GONE : View.VISIBLE);
            if (row.getLayoutParams() instanceof LinearLayout.LayoutParams) {
                LinearLayout.LayoutParams rlp = (LinearLayout.LayoutParams) row.getLayoutParams();
                rlp.topMargin = spacingPx / 2;
                rlp.bottomMargin = spacingPx - (spacingPx / 2);
                row.setLayoutParams(rlp);
            }
            InfinityUi.INSTANCE.applyHoverEffect(row);
            row.setOnClickListener(v -> {
                InfinityUi.INSTANCE.clickFeedback(v);
                navigateToTab(item.getId(), 0);
            });
            mNavContainer.addView(row);
            mNavViews.put(item, row);
        }
        InfinityUi.INSTANCE.applyTypefaceTree(mNavContainer);
    }

    private void updateSidebarSelection(InfinityNav active) {
        InfinityDesignStore.ThemeConfig theme = InfinityDesignStore.active().getTheme();
        int accent = theme.getAccentColor();
        int primaryText = theme.getTextPrimaryColor();
        int muted = theme.getTextSecondaryColor();
        float radius = InfinityUi.INSTANCE.dp(this, Math.min(theme.getButtonRadiusDp(), 14));
        for (Map.Entry<InfinityNav, View> entry : mNavViews.entrySet()) {
            boolean isSelected = entry.getKey() == active;
            View row = entry.getValue();
            View indicator = row.findViewById(R.id.inf_nav_indicator);
            ImageView icon = row.findViewById(R.id.inf_nav_icon);
            TextView label = row.findViewById(R.id.inf_nav_label);

            indicator.setVisibility(isSelected ? View.VISIBLE : View.INVISIBLE);
            indicator.setBackground(InfinityUi.INSTANCE.roundedBg(accent, radius, Color.TRANSPARENT, 0));
            icon.setColorFilter(isSelected ? accent : muted);
            label.setTextColor(isSelected ? primaryText : muted);
            row.setBackground(isSelected
                    ? InfinityUi.INSTANCE.roundedBg(
                            InfinityUi.INSTANCE.alphaColor(accent, 38),
                            radius,
                            InfinityUi.INSTANCE.alphaColor(accent, 110),
                            InfinityUi.INSTANCE.dp(this, 1))
                    : null);
        }
    }

    private void toggleSidebarCollapsed() {
        InfinityDesignStore.DesignPreset design = InfinityDesignStore.active();
        InfinityDesignStore.SidebarConfig sb = design.getSidebar();
        mSidebarCollapsed = !mSidebarCollapsed;
        boolean iconOnly = mSidebarCollapsed || sb.getIconOnly();
        boolean compact = InfinityPrefs.isCompactMode(this);
        int expandedDp = compact ? Math.min(sb.getWidthDp(), 154) : sb.getWidthDp();
        int targetPx = InfinityUi.INSTANCE.dp(this, iconOnly ? 58 : Math.max(120, Math.min(240, expandedDp)));
        boolean smooth = design.getAnimation().getEnabled() && "SMOOTH".equals(design.getAnimation().getSidebarAnim());
        if (smooth) {
            int startPx = mSidebar.getWidth() > 0 ? mSidebar.getWidth() : mSidebar.getLayoutParams().width;
            long dur = Math.max(80L, (long) (180f / Math.max(0.3f, design.getAnimation().getSpeedMultiplier())));
            ValueAnimator va = ValueAnimator.ofInt(startPx, targetPx);
            va.setDuration(dur);
            va.addUpdateListener(anim -> {
                ViewGroup.LayoutParams lp = mSidebar.getLayoutParams();
                lp.width = (int) anim.getAnimatedValue();
                mSidebar.setLayoutParams(lp);
            });
            va.start();
        } else {
            ViewGroup.LayoutParams lp = mSidebar.getLayoutParams();
            lp.width = targetPx;
            mSidebar.setLayoutParams(lp);
        }
        applySidebarTextVisibility(iconOnly);
    }

    private void wireFooterSocials() {
        View yt = findViewById(R.id.inf_footer_yt);
        View ig = findViewById(R.id.inf_footer_ig);
        View dc = findViewById(R.id.inf_footer_dc);
        if (yt != null) yt.setOnClickListener(v -> InfinityBranding.openExternalLink(this, InfinityBranding.URL_YOUTUBE, "YouTube"));
        if (ig != null) ig.setOnClickListener(v -> InfinityBranding.openExternalLink(this, InfinityBranding.URL_INSTAGRAM, "Instagram"));
        if (dc != null) dc.setOnClickListener(v -> InfinityBranding.openExternalLink(this, InfinityBranding.URL_DISCORD, "Discord"));
        if (mSidebarCredit != null) {
            mSidebarCredit.setOnClickListener(v -> navigateToTab(InfinityNav.SETTINGS.getId(), SettingsHubFragment.TAB_ABOUT));
        }
    }

    /** Public contract used by Infinity fragments to navigate cleanly to any of the 12 sidebar tabs. */
    public void navigateToTab(@NonNull String tabId, int subTab) {
        navigateToTabInternal(tabId, subTab, null);
    }

    /** Public contract to jump directly into Content Hub with a prefilled Modrinth search query. */
    public void navigateToContentHubQuery(int subTab, @Nullable String query) {
        Bundle extra = new Bundle();
        if (query != null && !query.isEmpty()) extra.putString(ContentHubFragment.ARG_QUERY, query);
        navigateToTabInternal(InfinityNav.CONTENT_HUB.getId(), subTab, extra);
    }

    /** Public contract used by CustomizeStudioFragment to open the live Home Drag & Drop Layout Editor. */
    public void openHomeLayoutEditor() {
        Bundle extra = new Bundle();
        extra.putBoolean(HomeDashboardFragment.ARG_EDIT_LAYOUT, true);
        navigateToTabInternal(InfinityNav.HOME.getId(), 0, extra);
    }

    private void navigateToTabInternal(@NonNull String tabId, int subTab, @Nullable Bundle extra) {
        FragmentManager fm = getSupportFragmentManager();
        if (fm.isStateSaved()) return;

        InfinityNav target = InfinityNav.fromId(tabId);
        // Clear any pushed sub-screens (e.g. InstanceEditor, loader installer, OAuth)
        if (fm.getBackStackEntryCount() > 0) {
            fm.popBackStackImmediate(null, FragmentManager.POP_BACK_STACK_INCLUSIVE);
        }

        Bundle args = extra != null ? new Bundle(extra) : new Bundle();
        if (target == InfinityNav.VERSIONS) args.putInt(VersionsFragment.ARG_SUBTAB, subTab);
        else if (target == InfinityNav.CONTENT_HUB) args.putInt(ContentHubFragment.ARG_SUBTAB, subTab);
        else if (target == InfinityNav.CUSTOMIZE) args.putInt(CustomizeStudioFragment.ARG_SUBTAB, subTab);
        else if (target == InfinityNav.TOOLS) args.putInt(ToolsCenterFragment.ARG_SUBTAB, subTab);
        else if (target == InfinityNav.SETTINGS) args.putInt(SettingsHubFragment.ARG_SUBTAB, subTab);

        FragmentTransaction tx = fm.beginTransaction();
        InfinityDesignStore.AnimationConfig anim = InfinityDesignStore.active().getAnimation();
        if (anim.getEnabled() && InfinityPrefs.isAnimationsEnabled(this)) {
            String pt = anim.getPageTransition();
            if ("SLIDE".equals(pt)) {
                tx.setCustomAnimations(R.anim.inf_slide_in, R.anim.inf_slide_out);
            } else if ("ZOOM".equals(pt)) {
                tx.setCustomAnimations(R.anim.inf_zoom_in, R.anim.inf_zoom_out);
            } else if (!"NONE".equals(pt)) {
                tx.setCustomAnimations(R.anim.inf_fade_in, R.anim.inf_fade_out);
            }
        }
        tx.setReorderingAllowed(true);
        tx.replace(R.id.container_fragment, target.getFragmentClass(), args, target.getId());
        tx.commitAllowingStateLoss();

        mActiveTab = target;
        mTopTitle.setText(target.getLabel());
        mBackButton.setVisibility(View.GONE);
        updateSidebarSelection(target);
        updateContentScrim(target == InfinityNav.HOME);
        mSettingsButton.setImageResource(
                target == InfinityNav.SETTINGS ? R.drawable.ic_inf_home : R.drawable.ic_inf_settings
        );
    }

    /** Public contract called by HomeDashboardFragment after switching active Minecraft instance. */
    public void refreshTopStats() {
        refreshRamChip();
        refreshSidebarAccount();
        refreshNotificationBadge();
    }

    private void refreshNotificationBadge() {
        if (mNotifBadge == null || isFinishing() || isDestroyed()) return;
        int unread = NotificationCenterStore.unreadCount();
        if (unread > 0) {
            mNotifBadge.setVisibility(View.VISIBLE);
            mNotifBadge.setText(unread > 99 ? "99+" : String.valueOf(unread));
            mNotifBadge.setBackground(InfinityUi.INSTANCE.roundedBg(
                    InfinityDesignStore.active().getTheme().getAccentColor(),
                    InfinityUi.INSTANCE.dp(this, 7),
                    Color.TRANSPARENT,
                    0
            ));
        } else {
            mNotifBadge.setVisibility(View.GONE);
        }
    }

    /** Public Global Search across pages, installed instances, mods, worlds, themes & Modrinth Content Hub. */
    public void openGlobalSearchDialog() {
        int dp12 = InfinityUi.INSTANCE.dp(this, 12);
        int dp8 = InfinityUi.INSTANCE.dp(this, 8);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp12, dp8, dp12, dp8);

        EditText searchInput = new EditText(this);
        searchInput.setHint("Search tabs, versions, mods, worlds, themes, Modrinth…");
        searchInput.setSingleLine(true);
        searchInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        box.addView(searchInput);

        ScrollView scroll = new ScrollView(this);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, InfinityUi.INSTANCE.dp(this, 240));
        slp.topMargin = dp8;
        scroll.setLayoutParams(slp);
        LinearLayout results = new LinearLayout(this);
        results.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(results);
        box.addView(scroll);

        final AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Global Search")
                .setView(box)
                .setNegativeButton("Close", null)
                .create();

        final Runnable rebuild = () -> {
            results.removeAllViews();
            String q = searchInput.getText().toString().trim();
            String ql = q.toLowerCase(Locale.ROOT);
            int accent = InfinityDesignStore.active().getTheme().getAccentGlowColor();

            if (!q.isEmpty()) {
                addSearchRow(results, "Search Modrinth Mods for \"" + q + "\"", "Content Hub → Mods", accent, () -> {
                    dialog.dismiss();
                    navigateToContentHubQuery(ContentHubFragment.TAB_MODS, q);
                });
                addSearchRow(results, "Search Modrinth Modpacks for \"" + q + "\"", "Content Hub → Modpacks", accent, () -> {
                    dialog.dismiss();
                    navigateToContentHubQuery(ContentHubFragment.TAB_MODPACKS, q);
                });
                addSearchRow(results, "Search Texture Packs for \"" + q + "\"", "Content Hub → Texture Packs", accent, () -> {
                    dialog.dismiss();
                    navigateToContentHubQuery(ContentHubFragment.TAB_TEXTURES, q);
                });
                addSearchRow(results, "Search Shaders for \"" + q + "\"", "Content Hub → Shaders", accent, () -> {
                    dialog.dismiss();
                    navigateToContentHubQuery(ContentHubFragment.TAB_SHADERS, q);
                });
            }

            // 1. Launcher sidebar pages
            for (InfinityNav nav : InfinityNav.orderedEntries()) {
                if (ql.isEmpty() || nav.getLabel().toLowerCase(Locale.ROOT).contains(ql)
                        || nav.getId().toLowerCase(Locale.ROOT).contains(ql)) {
                    addSearchRow(results, nav.getLabel(), "Launcher Page", Color.WHITE, () -> {
                        dialog.dismiss();
                        navigateToTab(nav.getId(), 0);
                    });
                }
            }

            // 2. Installed Minecraft instances / versions
            try {
                List<Instance> all = Instances.loadAllInstances();
                for (Instance inst : all) {
                    String name = inst.name != null ? inst.name : inst.versionId;
                    String ver = inst.versionId != null ? inst.versionId : "";
                    if (ql.isEmpty() || name.toLowerCase(Locale.ROOT).contains(ql) || ver.toLowerCase(Locale.ROOT).contains(ql)) {
                        addSearchRow(results, name, "Profile • MC " + ver, Color.parseColor("#38BDF8"), () -> {
                            Instances.setSelectedInstance(inst);
                            refreshTopStats();
                            dialog.dismiss();
                            InfinityToast.success(this, "Selected profile: " + name);
                            navigateToTab(InfinityNav.HOME.getId(), 0);
                        });
                    }
                }
            } catch (Throwable ignored) {}

            // 3. Installed Mods & Worlds in active instance
            if (!ql.isEmpty()) {
                try {
                    Instance sel = Instances.loadSelectedInstance();
                    File gd = sel != null ? sel.getGameDirectory() : new File(Tools.DIR_GAME_NEW);
                    File[] mods = new File(gd, "mods").listFiles();
                    if (mods != null) {
                        int shown = 0;
                        for (File m : mods) {
                            if (m.isFile() && m.getName().toLowerCase(Locale.ROOT).contains(ql) && shown++ < 6) {
                                addSearchRow(results, m.getName(), "Installed Mod", Color.parseColor("#4ADE80"), () -> {
                                    dialog.dismiss();
                                    navigateToTab(InfinityNav.CONTENT_HUB.getId(), ContentHubFragment.TAB_MODS);
                                });
                            }
                        }
                    }
                    File[] saves = new File(gd, "saves").listFiles();
                    if (saves != null) {
                        int shown = 0;
                        for (File w : saves) {
                            if (w.isDirectory() && w.getName().toLowerCase(Locale.ROOT).contains(ql) && shown++ < 5) {
                                addSearchRow(results, w.getName(), "Minecraft World", Color.parseColor("#FBBF24"), () -> {
                                    dialog.dismiss();
                                    navigateToTab(InfinityNav.WORLDS.getId(), 0);
                                });
                            }
                        }
                    }
                } catch (Throwable ignored) {}

                // 4. Community & Saved Designs
                List<InfinityDesignStore.DesignPreset> designs = new ArrayList<>();
                designs.addAll(InfinityDesignStore.INSTANCE.listSavedDesigns());
                designs.addAll(InfinityDesignStore.INSTANCE.curatedCommunityThemes());
                int shown = 0;
                for (InfinityDesignStore.DesignPreset d : designs) {
                    if (d.getName().toLowerCase(Locale.ROOT).contains(ql) && shown++ < 5) {
                        addSearchRow(results, d.getName(), "Theme by " + d.getCreator() + " • Tap to apply", d.getTheme().getAccentGlowColor(), () -> {
                            InfinityDesignStore.replaceActive(d, this, true);
                            applyDesignLive();
                            dialog.dismiss();
                            InfinityToast.success(this, "Applied theme '" + d.getName() + "'.");
                        });
                    }
                }
            }
        };

        searchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { rebuild.run(); }
            @Override public void afterTextChanged(Editable s) {}
        });
        rebuild.run();
        dialog.show();
    }

    private void addSearchRow(LinearLayout parent, String title, String sub, int titleColor, Runnable onClick) {
        int dp8 = InfinityUi.INSTANCE.dp(this, 8);
        int dp5 = InfinityUi.INSTANCE.dp(this, 5);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(dp8, dp5, dp8, dp5);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = InfinityUi.INSTANCE.dp(this, 4);
        row.setLayoutParams(lp);
        row.setBackground(InfinityUi.INSTANCE.roundedBg(
                InfinityUi.INSTANCE.cardElevatedColor(this),
                InfinityUi.INSTANCE.dp(this, 7),
                InfinityUi.INSTANCE.borderColor(),
                InfinityUi.INSTANCE.dp(this, 1)
        ));
        TextView t = new TextView(this);
        t.setText(title);
        t.setTextColor(titleColor);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        t.setTypeface(null, Typeface.BOLD);
        TextView s = new TextView(this);
        s.setText(sub);
        s.setTextColor(InfinityUi.INSTANCE.textSecondaryColor());
        s.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f);
        row.addView(t);
        row.addView(s);
        row.setOnClickListener(v -> {
            InfinityUi.INSTANCE.clickFeedback(v);
            onClick.run();
        });
        parent.addView(row);
    }

    /** In-app Notification Center displaying timestamped launcher activity, downloads & warnings. */
    public void openNotificationCenterDialog() {
        List<NotificationCenterStore.Entry> list = NotificationCenterStore.snapshot();
        NotificationCenterStore.markAllRead();
        refreshNotificationBadge();

        int dp12 = InfinityUi.INSTANCE.dp(this, 12);
        ScrollView scroll = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp12, dp12, dp12, dp12);

        if (list.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("No notifications yet. Downloads, backups, mod installs, and status messages appear here.");
            empty.setTextColor(InfinityUi.INSTANCE.textSecondaryColor());
            empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            box.addView(empty);
        } else {
            for (NotificationCenterStore.Entry e : list) {
                int c;
                if ("SUCCESS".equals(e.getLevel())) c = ContextCompat.getColor(this, R.color.inf_success);
                else if ("WARNING".equals(e.getLevel())) c = ContextCompat.getColor(this, R.color.inf_warning);
                else if ("ERROR".equals(e.getLevel())) c = ContextCompat.getColor(this, R.color.inf_danger);
                else c = InfinityDesignStore.active().getTheme().getAccentGlowColor();

                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.VERTICAL);
                row.setPadding(InfinityUi.INSTANCE.dp(this, 9), InfinityUi.INSTANCE.dp(this, 6),
                        InfinityUi.INSTANCE.dp(this, 9), InfinityUi.INSTANCE.dp(this, 6));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.bottomMargin = InfinityUi.INSTANCE.dp(this, 5);
                row.setLayoutParams(lp);
                row.setBackground(InfinityUi.INSTANCE.roundedBg(
                        InfinityUi.INSTANCE.cardElevatedColor(this),
                        InfinityUi.INSTANCE.dp(this, 7),
                        InfinityUi.INSTANCE.alphaColor(c, 115),
                        InfinityUi.INSTANCE.dp(this, 1)
                ));
                TextView hdr = new TextView(this);
                hdr.setText(e.getLevel() + "  •  " + e.formattedTime());
                hdr.setTextColor(c);
                hdr.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f);
                hdr.setTypeface(null, Typeface.BOLD);
                TextView msg = new TextView(this);
                msg.setText(e.getMessage());
                msg.setTextColor(InfinityUi.INSTANCE.textPrimaryColor());
                msg.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.2f);
                row.addView(hdr);
                row.addView(msg);
                box.addView(row);
            }
        }
        scroll.addView(box);
        new AlertDialog.Builder(this)
                .setTitle("Notification Center (" + list.size() + ")")
                .setView(scroll)
                .setPositiveButton("Close", null)
                .setNeutralButton("Clear All", (d, w) -> {
                    NotificationCenterStore.clearAll();
                    refreshNotificationBadge();
                })
                .show();
    }

    /** Public contract used by AccountsFragment & SkinStudioFragment after account/skin changes. */
    public void refreshSidebarAccount() {
        PojavApplication.sExecutorService.execute(() -> {
            Account acc = null;
            try {
                Accounts.load();
                acc = Accounts.getCurrent();
            } catch (Exception ignored) {}
            final Account finalAcc = acc;
            final Bitmap avatar = AccountStore.getAvatarBitmap(finalAcc);
            Tools.runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (mSidebarAvatar != null) mSidebarAvatar.setImageBitmap(avatar);
                if (finalAcc == null) {
                    mSidebarUsername.setText("Add Account");
                    mSidebarAccountType.setText("Not signed in");
                    mSidebarAccountType.setTextColor(ContextCompat.getColor(this, R.color.inf_text_muted));
                } else {
                    mSidebarUsername.setText(finalAcc.username);
                    if (finalAcc.authType == AuthType.MICROSOFT && !finalAcc.isLocal()) {
                        String sub = Tools.isValidString(finalAcc.gamertag)
                                ? "Xbox • " + finalAcc.gamertag
                                : "Microsoft • Verified";
                        mSidebarAccountType.setText(sub);
                        mSidebarAccountType.setTextColor(ContextCompat.getColor(this, R.color.inf_success));
                    } else if (finalAcc.authType == AuthType.ELY_BY && !finalAcc.isLocal()) {
                        mSidebarAccountType.setText("Ely.by • Online");
                        mSidebarAccountType.setTextColor(ContextCompat.getColor(this, R.color.inf_accent_glow));
                    } else {
                        mSidebarAccountType.setText("Offline • Unofficial");
                        mSidebarAccountType.setTextColor(ContextCompat.getColor(this, R.color.inf_warning));
                    }
                }
            });
        });
    }

    /** Public contract used by AccountsFragment to refresh expired/selected Microsoft or Ely.by tokens. */
    public void refreshOnlineAccount(@Nullable Account account) {
        if (account == null) return;
        ProgressKeeper.waitUntilDone(() -> {
            Account reloaded = account.reload();
            if (reloaded == null) return;
            AuthType authType = reloaded.authType;
            if (authType != null && authType.requiresLogin() && System.currentTimeMillis() > reloaded.expiresAt) {
                Tools.runOnUiThread(() -> {
                    if (mAuthProgress != null) {
                        mAuthProgress.setVisibility(View.VISIBLE);
                        mAuthProgress.setProgress(1);
                    }
                });
                authType.createAuth().refreshAccount(this, reloaded);
            }
        });
    }

    /** Public contract used by InfinityToast to show an unobtrusive floating in-app banner. */
    public void showNotificationBanner(@NonNull String message, @NonNull String levelName) {
        Tools.runOnUiThread(() -> {
            if (mNotificationBanner == null || isFinishing() || isDestroyed()) return;
            int color;
            switch (levelName) {
                case "SUCCESS":
                    color = ContextCompat.getColor(this, R.color.inf_success);
                    break;
                case "WARNING":
                    color = ContextCompat.getColor(this, R.color.inf_warning);
                    break;
                case "ERROR":
                    color = ContextCompat.getColor(this, R.color.inf_danger);
                    break;
                default:
                    color = InfinityPrefs.getAccentColor(this);
                    break;
            }
            mNotificationBanner.setText(message);
            mNotificationBanner.setBackground(InfinityUi.INSTANCE.roundedBg(
                    Color.argb(238, 18, 23, 34),
                    InfinityUi.INSTANCE.dp(this, 10),
                    color,
                    InfinityUi.INSTANCE.dp(this, 1)
            ));
            mUiHandler.removeCallbacks(mHideBannerRunnable);
            mNotificationBanner.animate().cancel();
            mNotificationBanner.setAlpha(0f);
            mNotificationBanner.setVisibility(View.VISIBLE);
            mNotificationBanner.animate().alpha(1f).setDuration(150).start();
            mUiHandler.postDelayed(mHideBannerRunnable, "ERROR".equals(levelName) ? 4200L : 2700L);
        });
    }

    private void refreshRamChip() {
        if (mTopRamChip == null) return;
        Instance sel = null;
        try { sel = Instances.loadSelectedInstance(); } catch (Exception ignored) {}
        String dir = sel != null ? sel.getDirectoryName() : null;
        String ver = sel != null ? sel.versionId : null;
        int effMb = InfinityPrefs.resolveEffectiveRamMb(this, dir, ver);
        mTopRamChip.setText("RAM " + effMb + "M");
    }

    private void updateDownloadBadges(List<DownloadCenterManager.DownloadItem> items) {
        int qActive = 0;
        if (items != null) {
            for (DownloadCenterManager.DownloadItem it : items) {
                if (it.getStatus() == DownloadCenterManager.Status.DOWNLOADING
                        || it.getStatus() == DownloadCenterManager.Status.QUEUED) {
                    qActive++;
                }
            }
        }
        int totalActive = qActive + ProgressKeeper.getTaskCount();
        if (mTopDlChip != null) {
            if (totalActive > 0) {
                mTopDlChip.setVisibility(View.VISIBLE);
                mTopDlChip.setText("⬇ " + totalActive + " active");
            } else {
                mTopDlChip.setVisibility(View.GONE);
            }
        }
        View dlRow = mNavViews.get(InfinityNav.DOWNLOADS);
        if (dlRow != null) {
            TextView badge = dlRow.findViewById(R.id.inf_nav_badge);
            if (badge != null) {
                if (totalActive > 0) {
                    badge.setVisibility(View.VISIBLE);
                    badge.setText(String.valueOf(totalActive));
                } else {
                    badge.setVisibility(View.GONE);
                }
            }
        }
    }

    // ==================== LoginListener implementation ====================
    @Override
    public void onLoginDone(Account account) {
        AccountStore.recordLogin(account);
        Accounts.setCurrent(account);
        Tools.runOnUiThread(() -> {
            if (mAuthProgress != null) {
                mAuthProgress.setProgress(mAuthProgress.getMax());
                mAuthProgress.setVisibility(View.GONE);
            }
            InfinityToast.success(this, getString(R.string.main_login_done) + " (" + account.username + ")");
            refreshSidebarAccount();
            ExtraCore.setValue(ExtraConstants.REFRESH_ACCOUNT_SPINNER, true);
        });
    }

    @Override
    public void onLoginError(Throwable errorMessage) {
        Tools.runOnUiThread(() -> {
            if (mAuthProgress != null) mAuthProgress.setVisibility(View.GONE);
            if (getLifecycle().getCurrentState() != Lifecycle.State.RESUMED) return;
            Tools.showErrorRemote(errorMessage);
        });
    }

    @Override
    public void onLoginProgress(int step) {
        Tools.runOnUiThread(() -> {
            if (mAuthProgress != null) {
                mAuthProgress.setVisibility(View.VISIBLE);
                mAuthProgress.setProgress(step);
            }
        });
    }

    @Override
    public void setMaxLoginProgress(int max) {
        Tools.runOnUiThread(() -> {
            if (mAuthProgress != null) mAuthProgress.setMax(Math.max(1, max));
        });
    }

    // ==================== Lifecycle ====================
    @Override
    protected void onResume() {
        super.onResume();
        ContextExecutor.setActivity(this);
        InstanceInstaller.postInstallCheck(this);
        if (mAnimatedBg != null) mAnimatedBg.onHostResume();
        refreshSidebarAccount();
        refreshRamChip();
        refreshNotificationBadge();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (mAnimatedBg != null) mAnimatedBg.onHostPause();
        ContextExecutor.clearActivity();
    }

    @Override
    protected void onStart() {
        super.onStart();
        getSupportFragmentManager().registerFragmentLifecycleCallbacks(mFragmentCallbackListener, true);
        DownloadCenterManager.INSTANCE.addListener(mDownloadQueueListener);
        NotificationCenterStore.addListener(mNotifListener);
    }

    @Override
    protected void onStop() {
        DownloadCenterManager.INSTANCE.removeListener(mDownloadQueueListener);
        NotificationCenterStore.removeListener(mNotifListener);
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (mAnimatedBg != null) mAnimatedBg.release();
        mUiHandler.removeCallbacksAndMessages(null);
        mProgressLayout.cleanUpObservers();
        ProgressKeeper.removeTaskCountListener(mProgressLayout);
        ProgressKeeper.removeTaskCountListener(mProgressServiceKeeper);
        ProgressKeeper.removeTaskCountListener(mDoubleLaunchPreventionListener);
        ExtraCore.removeExtraListenerFromValue(ExtraConstants.BACK_PREFERENCE, mBackPreferenceListener);
        ExtraCore.removeExtraListenerFromValue(ExtraConstants.SELECT_AUTH_METHOD, mSelectAuthMethod);
        ExtraCore.removeExtraListenerFromValue(ExtraConstants.LAUNCH_GAME, mLaunchGameListener);
        ExtraCore.removeExtraListenerFromValue(ExtraConstants.MOJANG_LOGIN_TODO, mMojangLoginListener);
        ExtraCore.removeExtraListenerFromValue(ExtraConstants.MICROSOFT_LOGIN_TODO, mMicrosoftLoginListener);
        ExtraCore.removeExtraListenerFromValue(ExtraConstants.ELYBY_LOGIN_TODO, mElyByLoginListener);
        ExtraCore.removeExtraListenerFromValue(ExtraConstants.REFRESH_ACCOUNT_SPINNER, mRefreshAccountsListener);
        getSupportFragmentManager().unregisterFragmentLifecycleCallbacks(mFragmentCallbackListener);
    }

    @Override
    public void onBackPressed() {
        MicrosoftLoginFragment msFrag = (MicrosoftLoginFragment) getVisibleFragment(MicrosoftLoginFragment.TAG);
        if (msFrag != null && msFrag.canGoBack()) {
            msFrag.goBack();
            return;
        }
        FragmentManager fm = getSupportFragmentManager();
        if (fm.getBackStackEntryCount() > 0) {
            super.onBackPressed();
            return;
        }
        Fragment cur = fm.findFragmentById(R.id.container_fragment);
        if (!(cur instanceof HomeDashboardFragment)) {
            navigateToTab(InfinityNav.HOME.getId(), 0);
            return;
        }
        super.onBackPressed();
    }

    @SuppressWarnings("SameParameterValue")
    private Fragment getVisibleFragment(String tag) {
        Fragment fragment = getSupportFragmentManager().findFragmentByTag(tag);
        return (fragment != null && fragment.isVisible()) ? fragment : null;
    }

    public void askForPermission(int minApi, final String permission) {
        if (Build.VERSION.SDK_INT < minApi) return;
        mRequestPermissionLauncher.launch(permission);
    }

    public boolean checkForPermission(int minApi, final String permission) {
        return Build.VERSION.SDK_INT < minApi ||
                ContextCompat.checkSelfPermission(this, permission) != PackageManager.PERMISSION_DENIED;
    }

    public boolean checkForPermissionRationale(int minApi, final String permission) {
        return checkForPermission(minApi, permission)
                || ActivityCompat.shouldShowRequestPermissionRationale(this, permission);
    }

    private void checkNotificationPermission() {
        if (LauncherPreferences.PREF_SKIP_NOTIFICATION_PERMISSION_CHECK
                || this.checkForPermission(33, Manifest.permission.POST_NOTIFICATIONS)) {
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.notification_permission_dialog_title)
                .setMessage(R.string.notification_permission_dialog_text)
                .setPositiveButton(android.R.string.ok, (d, w) ->
                        askForPermission(33, Manifest.permission.POST_NOTIFICATIONS))
                .setNegativeButton(android.R.string.cancel, (d, w) -> {
                    LauncherPreferences.PREF_SKIP_NOTIFICATION_PERMISSION_CHECK = true;
                    LauncherPreferences.DEFAULT_PREF.edit()
                            .putBoolean(LauncherPreferences.PREF_KEY_SKIP_NOTIFICATION_CHECK, true)
                            .apply();
                })
                .show();
    }

    private void bindViews() {
        mShellRoot = findViewById(R.id.inf_shell_root);
        mAnimatedBg = findViewById(R.id.inf_animated_bg);
        mShellColumns = findViewById(R.id.inf_shell_columns);
        mMainColumn = findViewById(R.id.inf_main_column);
        mTopBar = findViewById(R.id.inf_topbar);
        mContentScrimHost = findViewById(R.id.inf_content_scrim_host);
        mSidebar = findViewById(R.id.inf_sidebar);
        mSidebarLogo = findViewById(R.id.inf_sidebar_logo);
        mBrandTextGroup = findViewById(R.id.inf_brand_text_group);
        mSidebarProfile = findViewById(R.id.inf_sidebar_profile);
        mSidebarAvatar = findViewById(R.id.inf_sidebar_avatar);
        mSidebarProfileText = findViewById(R.id.inf_sidebar_profile_text);
        mSidebarUsername = findViewById(R.id.inf_sidebar_username);
        mSidebarAccountType = findViewById(R.id.inf_sidebar_account_type);
        mNavContainer = findViewById(R.id.inf_nav_container);
        mSidebarCredit = findViewById(R.id.inf_sidebar_credit);
        mSidebarSocials = findViewById(R.id.inf_sidebar_socials);
        mMenuToggle = findViewById(R.id.inf_menu_toggle);
        mBackButton = findViewById(R.id.inf_back_button);
        mTopTitle = findViewById(R.id.inf_top_title);
        mTopRamChip = findViewById(R.id.inf_top_ram_chip);
        mTopDlChip = findViewById(R.id.inf_top_dl_chip);
        mSearchButton = findViewById(R.id.inf_btn_search);
        mNotifButton = findViewById(R.id.inf_btn_notif);
        mNotifBadge = findViewById(R.id.inf_notif_badge);
        mSettingsButton = findViewById(R.id.setting_button);
        mAuthProgress = findViewById(R.id.inf_auth_progress);
        mNotificationBanner = findViewById(R.id.inf_notification_banner);
        mFragmentView = findViewById(R.id.container_fragment);
        mProgressLayout = findViewById(R.id.progress_layout);
    }
}
