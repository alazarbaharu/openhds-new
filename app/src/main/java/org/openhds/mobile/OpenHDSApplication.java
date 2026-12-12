package org.openhds.mobile;

import java.util.Locale;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.SharedPreferences.Editor;
import android.content.res.Configuration;
import android.preference.PreferenceManager;

import androidx.multidex.MultiDex;

/*
 * Handles on-the-fly internationalization of Application
 */
public class OpenHDSApplication extends Application {
	
	private Locale locale = null;

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(base);
        MultiDex.install(this);
    }
	
    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (locale != null) {
            Locale.setDefault(locale);
            Configuration config = new Configuration(newConfig);
            config.locale = locale;
            getBaseContext().getResources().updateConfiguration(config, getBaseContext().getResources().getDisplayMetrics());
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        org.openhds.mobile.utilities.CrashReport.install(this);
        org.openhds.mobile.forms.FormStorage.init(this);
        org.openhds.mobile.forms.CustomFieldInjector.init(this);
        org.openhds.mobile.forms.FormInstaller.installAsync(this);
        org.openhds.mobile.utilities.Backup.schedule(this);
        SharedPreferences settings = PreferenceManager.getDefaultSharedPreferences(this);
        String defaultLang = getString(R.string.locale_lang);
        String lang = settings.getString(getString(R.string.locale_lang), defaultLang);
        changeLang(lang); 
    }
    
    public void changeLang(String lang) {
        Configuration config = getBaseContext().getResources().getConfiguration();
        if (!"".equals(lang) && !config.locale.getLanguage().equals(lang)) {
            Editor ed = PreferenceManager.getDefaultSharedPreferences(this).edit();
            // Only the language changes; keep server addresses and passwords.
            ed.putString(getString(R.string.locale_lang), lang);
            ed.commit();

            locale = new Locale(lang);
            Locale.setDefault(locale);
            Configuration conf = new Configuration(config);
            conf.locale = locale;
            getBaseContext().getResources().updateConfiguration(conf, getBaseContext().getResources().getDisplayMetrics());
        }
    }
    
    public String getLang(){
        return PreferenceManager.getDefaultSharedPreferences(this).getString(this.getString(R.string.locale_lang), "");
    }
}
