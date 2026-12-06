package net.kdt.pojavlaunch.utils;


import static net.kdt.pojavlaunch.prefs.LauncherPreferences.DEFAULT_PREF;
import static net.kdt.pojavlaunch.prefs.LauncherPreferences.PREF_FORCE_ENGLISH;

import android.content.*;
import android.content.res.*;
import android.os.Build;
import android.os.LocaleList;

import androidx.preference.*;
import java.util.*;

public class LocaleUtils extends ContextWrapper {
    public static final String PREF_LANGUAGE_TAG = "infinity_language_tag";

    public LocaleUtils(Context base) {
        super(base);
    }

    public static String getSavedLanguageTag(Context context) {
        SharedPreferences pref = DEFAULT_PREF != null
                ? DEFAULT_PREF
                : PreferenceManager.getDefaultSharedPreferences(context);
        return pref.getString(PREF_LANGUAGE_TAG, "");
    }

    public static void setSavedLanguageTag(Context context, String tag) {
        SharedPreferences pref = DEFAULT_PREF != null
                ? DEFAULT_PREF
                : PreferenceManager.getDefaultSharedPreferences(context);
        pref.edit().putString(PREF_LANGUAGE_TAG, tag == null ? "" : tag.trim()).apply();
    }

    public static ContextWrapper setLocale(Context context) {
        if (DEFAULT_PREF == null) {
            DEFAULT_PREF = PreferenceManager.getDefaultSharedPreferences(context);
            // Too early to initialize all prefs here, as this is called by PojavApplication
            // before storage checks are done and before the storage paths are initialized.
            // So only initialize PREF_FORCE_ENGLISH for the check below.
            PREF_FORCE_ENGLISH = DEFAULT_PREF.getBoolean("force_english", false);
        }

        String savedTag = DEFAULT_PREF.getString(PREF_LANGUAGE_TAG, "");
        Locale targetLocale = null;
        if (savedTag != null && !savedTag.trim().isEmpty()) {
            targetLocale = Locale.forLanguageTag(savedTag.trim());
        } else if (PREF_FORCE_ENGLISH) {
            targetLocale = Locale.ENGLISH;
        }

        if (targetLocale != null) {
            Resources resources = context.getResources();
            Configuration configuration = resources.getConfiguration();

            configuration.setLocale(targetLocale);
            Locale.setDefault(targetLocale);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                LocaleList localeList = new LocaleList(targetLocale);
                LocaleList.setDefault(localeList);
                configuration.setLocales(localeList);
            }

            resources.updateConfiguration(configuration, resources.getDisplayMetrics());
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N_MR1) {
                context = context.createConfigurationContext(configuration);
            }
        }

        return new LocaleUtils(context);
    }
}
