package net.kdt.pojavlaunch;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import net.kdt.pojavlaunch.infinity.core.InfinityDesignStore;
import net.kdt.pojavlaunch.infinity.core.InfinityPrefs;
import net.kdt.pojavlaunch.prefs.LauncherPreferences;
import net.kdt.pojavlaunch.tasks.AsyncAssetManager;

import java.io.File;

public class TestStorageActivity extends Activity {
    private static final int REQUEST_STORAGE_REQUEST_CODE = 1;
    private static final long MIN_SPLASH_MS = 650L;

    private AlertDialog mPermissionRequestDialog;
    private boolean mPermsRequired = false;
    private boolean mPermsDialogShown = false;
    private boolean mLaunching = false;
    private long mCreatedAtMs;
    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private TextView mStatusText;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mCreatedAtMs = System.currentTimeMillis();
        setContentView(R.layout.activity_infinity_splash);
        mStatusText = findViewById(R.id.splash_status);

        // Apply custom loading screen & custom launcher logo when configured in Customize Studio
        try {
            if (Tools.DIR_DATA != null) {
                InfinityDesignStore.ThemeConfig theme = InfinityDesignStore.active().getTheme();
                ImageView splashBg = findViewById(R.id.splash_bg);
                if (splashBg != null) {
                    String customBg = theme.getCustomLoadingBgPath();
                    if (customBg != null && !customBg.isEmpty() && new File(customBg).isFile()) {
                        Bitmap bmp = BitmapFactory.decodeFile(customBg);
                        if (bmp != null) {
                            splashBg.setImageBitmap(bmp);
                            splashBg.setAlpha(0.68f);
                        }
                    } else {
                        String biomeId = InfinityDesignStore.active().getBackground().getBiomeId();
                        splashBg.setImageResource(InfinityDesignStore.BiomeBg.Companion.fromId(biomeId).getDrawableRes());
                    }
                }
                ImageView splashLogo = findViewById(R.id.splash_logo);
                String customLogo = theme.getCustomLogoPath();
                if (splashLogo != null && customLogo != null && !customLogo.isEmpty() && new File(customLogo).isFile()) {
                    Bitmap lb = BitmapFactory.decodeFile(customLogo);
                    if (lb != null) splashLogo.setImageBitmap(lb);
                }
            }
        } catch (Throwable ignored) {}

        View center = findViewById(R.id.splash_center_group);
        if (center != null && InfinityPrefs.isAnimationsEnabled(this)) {
            center.setAlpha(0f);
            center.setScaleX(0.92f);
            center.setScaleY(0.92f);
            center.animate()
                    .alpha(1f)
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(420L)
                    .setInterpolator(new DecelerateInterpolator())
                    .start();
        }

        mPermsDialogShown = false;
        if (Build.VERSION.SDK_INT >= 23 && Build.VERSION.SDK_INT < 29 && !isStorageAllowed(this)) {
            mPermsRequired = true;
            if (mStatusText != null) mStatusText.setText("Waiting for storage permission…");
        } else {
            exit();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!mPermsRequired) return;
        if (!mPermsDialogShown) requestStoragePermission();
        else showRerequestDialog();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (mPermissionRequestDialog != null) mPermissionRequestDialog.dismiss();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        mHandler.removeCallbacksAndMessages(null);
    }

    private void showRerequestDialog() {
        if (mPermissionRequestDialog != null) mPermissionRequestDialog.dismiss();
        mPermissionRequestDialog = new AlertDialog.Builder(this)
                .setTitle(R.string.global_error)
                .setMessage(R.string.toast_permission_denied)
                .setPositiveButton(android.R.string.ok, (d, i) -> requestStoragePermission())
                .show();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_STORAGE_REQUEST_CODE) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                mPermsRequired = false;
                exit();
            } else {
                mPermsDialogShown = true;
                showRerequestDialog();
            }
        }
    }

    public static boolean isStorageAllowed(Context context) {
        int result1 = ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE);
        int result2 = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE);
        return result1 == PackageManager.PERMISSION_GRANTED
                && result2 == PackageManager.PERMISSION_GRANTED;
    }

    private void requestStoragePermission() {
        ActivityCompat.requestPermissions(
                this,
                new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE, Manifest.permission.READ_EXTERNAL_STORAGE},
                REQUEST_STORAGE_REQUEST_CODE
        );
    }

    private void exit() {
        if (mLaunching) return;
        mLaunching = true;
        if (!Tools.checkStorageRoot(this)) {
            startActivity(new Intent(this, MissingStorageActivity.class));
            finish();
            return;
        }
        if (mStatusText != null) mStatusText.setText(R.string.inf_initializing);
        LauncherPreferences.loadPreferences(this);
        AsyncAssetManager.unpackComponents(this);
        AsyncAssetManager.unpackSingleFiles(this);

        long elapsed = System.currentTimeMillis() - mCreatedAtMs;
        long delay = InfinityPrefs.isAnimationsEnabled(this) ? Math.max(0L, MIN_SPLASH_MS - elapsed) : 0L;
        mHandler.postDelayed(() -> {
            if (isFinishing() || isDestroyed()) return;
            Intent intent = new Intent(this, LauncherActivity.class);
            startActivity(intent);
            overridePendingTransition(R.anim.inf_fade_in, R.anim.inf_fade_out);
            finish();
        }, delay);
    }
}
