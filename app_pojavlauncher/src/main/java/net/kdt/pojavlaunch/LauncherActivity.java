package net.kdt.pojavlaunch;

import static android.content.res.Configuration.ORIENTATION_PORTRAIT;

import android.Manifest;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.system.Os;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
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
import net.kdt.pojavlaunch.infinity.core.DownloadCenterManager;
import net.kdt.pojavlaunch.infinity.core.InfinityBranding;
import net.kdt.pojavlaunch.infinity.core.InfinityPrefs;
import net.kdt.pojavlaunch.infinity.core.InfinityToast;
import net.kdt.pojavlaunch.infinity.core.InfinityUi;
import net.kdt.pojavlaunch.infinity.ui.HomeDashboardFragment;
import net.kdt.pojavlaunch.infinity.ui.InfinityNav;
import net.kdt.pojavlaunch.infinity.ui.ModsFragment;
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

import java.io.IOException;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

public class LauncherActivity extends BaseActivity implements LoginListener {
    public static final String SETTING_FRAGMENT_TAG = "SETTINGS_FRAGMENT";

    private View mShellRoot;
    private ImageView mCustomBgImage;
    private LinearLayout mSidebar;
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
                    }
                    int backCount = fm.getBackStackEntryCount();
                    mBackButton.setVisibility(backCount > 0 ? View.VISIBLE : View.GONE);
                    mSettingsButton.setImageResource(
                            matched == InfinityNav.SETTINGS ? R.drawable.ic_inf_home : R.drawable.ic_inf_settings
                    );
                    refreshRamChip();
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
        });

        updateSidebarSelection(InfinityNav.HOME);
        refreshRamChip();
    }

    private void applyPreferredOrientation() {
        String mode = InfinityPrefs.getOrientationMode(this);
        if (InfinityPrefs.ORIENTATION_LANDSCAPE.equals(mode)) {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        } else {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_FULL_USER);
        }
    }

    private void applyShellAppearance() {
        boolean amoled = InfinityPrefs.isAmoledMode(this);
        if (amoled) {
            mShellRoot.setBackgroundColor(Color.BLACK);
            mSidebar.setBackgroundColor(Color.BLACK);
        }
        boolean compact = InfinityPrefs.isCompactMode(this);
        int widthDp = compact ? 150 : 176;
        ViewGroup.LayoutParams lp = mSidebar.getLayoutParams();
        lp.width = InfinityUi.INSTANCE.dp(this, widthDp);
        mSidebar.setLayoutParams(lp);

        String bgPath = InfinityPrefs.getCustomBackgroundPath(this);
        if (bgPath != null) {
            Bitmap bmp = BitmapFactory.decodeFile(bgPath);
            if (bmp != null) {
                mCustomBgImage.setImageBitmap(bmp);
                mCustomBgImage.setVisibility(View.VISIBLE);
                if (InfinityPrefs.isBlurEnabled(this) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    mCustomBgImage.setRenderEffect(
                            RenderEffect.createBlurEffect(18f, 18f, Shader.TileMode.CLAMP)
                    );
                }
            }
        } else {
            mCustomBgImage.setVisibility(View.GONE);
        }
    }

    private void buildSidebarNav() {
        mNavContainer.removeAllViews();
        mNavViews.clear();
        LayoutInflater inflater = LayoutInflater.from(this);
        for (InfinityNav item : InfinityNav.values()) {
            View row = inflater.inflate(R.layout.item_inf_nav, mNavContainer, false);
            ImageView icon = row.findViewById(R.id.inf_nav_icon);
            TextView label = row.findViewById(R.id.inf_nav_label);
            icon.setImageResource(item.getIconRes());
            label.setText(item.getLabel());
            row.setOnClickListener(v -> {
                InfinityUi.INSTANCE.clickFeedback(v);
                navigateToTab(item.getId(), 0);
            });
            mNavContainer.addView(row);
            mNavViews.put(item, row);
        }
    }

    private void updateSidebarSelection(InfinityNav active) {
        int accent = InfinityPrefs.getAccentColor(this);
        int muted = ContextCompat.getColor(this, R.color.inf_text_secondary);
        float radius = InfinityUi.INSTANCE.dp(this, 8);
        for (Map.Entry<InfinityNav, View> entry : mNavViews.entrySet()) {
            boolean isSelected = entry.getKey() == active;
            View row = entry.getValue();
            View indicator = row.findViewById(R.id.inf_nav_indicator);
            ImageView icon = row.findViewById(R.id.inf_nav_icon);
            TextView label = row.findViewById(R.id.inf_nav_label);

            indicator.setVisibility(isSelected ? View.VISIBLE : View.INVISIBLE);
            indicator.setBackground(InfinityUi.INSTANCE.roundedBg(accent, radius, Color.TRANSPARENT, 0));
            icon.setColorFilter(isSelected ? accent : muted);
            label.setTextColor(isSelected ? Color.WHITE : muted);
            row.setBackground(isSelected
                    ? InfinityUi.INSTANCE.roundedBg(
                            InfinityUi.INSTANCE.alphaColor(accent, 34),
                            radius,
                            InfinityUi.INSTANCE.alphaColor(accent, 95),
                            InfinityUi.INSTANCE.dp(this, 1))
                    : null);
        }
    }

    private void toggleSidebarCollapsed() {
        mSidebarCollapsed = !mSidebarCollapsed;
        boolean compact = InfinityPrefs.isCompactMode(this);
        int targetDp = mSidebarCollapsed ? 58 : (compact ? 150 : 176);
        ViewGroup.LayoutParams lp = mSidebar.getLayoutParams();
        lp.width = InfinityUi.INSTANCE.dp(this, targetDp);
        mSidebar.setLayoutParams(lp);

        int textVis = mSidebarCollapsed ? View.GONE : View.VISIBLE;
        mBrandTextGroup.setVisibility(textVis);
        mSidebarProfileText.setVisibility(textVis);
        mSidebarCredit.setVisibility(textVis);
        mSidebarSocials.setVisibility(textVis);
        for (View row : mNavViews.values()) {
            View lbl = row.findViewById(R.id.inf_nav_label);
            if (lbl != null) lbl.setVisibility(textVis);
        }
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
        FragmentManager fm = getSupportFragmentManager();
        if (fm.isStateSaved()) return;

        InfinityNav target = InfinityNav.fromId(tabId);
        // Clear any pushed sub-screens (e.g. InstanceEditor, loader installer, OAuth)
        if (fm.getBackStackEntryCount() > 0) {
            fm.popBackStackImmediate(null, FragmentManager.POP_BACK_STACK_INCLUSIVE);
        }

        Bundle args = new Bundle();
        if (target == InfinityNav.VERSIONS) args.putInt(VersionsFragment.ARG_SUBTAB, subTab);
        else if (target == InfinityNav.MODS) args.putInt(ModsFragment.ARG_SUBTAB, subTab);
        else if (target == InfinityNav.TOOLS) args.putInt(ToolsCenterFragment.ARG_SUBTAB, subTab);
        else if (target == InfinityNav.SETTINGS) args.putInt(SettingsHubFragment.ARG_SUBTAB, subTab);

        FragmentTransaction tx = fm.beginTransaction();
        if (InfinityPrefs.isAnimationsEnabled(this)) {
            tx.setCustomAnimations(R.anim.inf_fade_in, R.anim.inf_fade_out);
        }
        tx.setReorderingAllowed(true);
        tx.replace(R.id.container_fragment, target.getFragmentClass(), args, target.getId());
        tx.commitAllowingStateLoss();

        mActiveTab = target;
        mTopTitle.setText(target.getLabel());
        mBackButton.setVisibility(View.GONE);
        updateSidebarSelection(target);
        mSettingsButton.setImageResource(
                target == InfinityNav.SETTINGS ? R.drawable.ic_inf_home : R.drawable.ic_inf_settings
        );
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
        refreshSidebarAccount();
        refreshRamChip();
    }

    @Override
    protected void onPause() {
        super.onPause();
        ContextExecutor.clearActivity();
    }

    @Override
    protected void onStart() {
        super.onStart();
        getSupportFragmentManager().registerFragmentLifecycleCallbacks(mFragmentCallbackListener, true);
        DownloadCenterManager.INSTANCE.addListener(mDownloadQueueListener);
    }

    @Override
    protected void onStop() {
        DownloadCenterManager.INSTANCE.removeListener(mDownloadQueueListener);
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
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
        mCustomBgImage = findViewById(R.id.inf_custom_bg_image);
        mSidebar = findViewById(R.id.inf_sidebar);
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
        mSettingsButton = findViewById(R.id.setting_button);
        mAuthProgress = findViewById(R.id.inf_auth_progress);
        mNotificationBanner = findViewById(R.id.inf_notification_banner);
        mFragmentView = findViewById(R.id.container_fragment);
        mProgressLayout = findViewById(R.id.progress_layout);
    }
}
