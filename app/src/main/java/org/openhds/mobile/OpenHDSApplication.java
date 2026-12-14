package org.openhds.mobile;

import android.app.Application;
import android.content.Context;

import androidx.multidex.MultiDex;

/*
 * Handles on-the-fly internationalization of Application
 */
public class OpenHDSApplication extends Application {

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(base);
        MultiDex.install(this);
    }
	
    @Override
    public void onCreate() {
        super.onCreate();
        org.openhds.mobile.utilities.CrashReport.install(this);
        org.openhds.mobile.utilities.IdFormat.init(this);
        org.openhds.mobile.utilities.AppLock.install(this);
        org.openhds.mobile.utilities.Translations.register(this);
        org.openhds.mobile.forms.FormStorage.init(this);
        org.openhds.mobile.forms.CustomFieldInjector.init(this);
        org.openhds.mobile.forms.FormInstaller.installAsync(this);
        org.openhds.mobile.utilities.Backup.schedule(this);
        org.openhds.mobile.utilities.AutoSend.schedule(this, false);
    }

    /**
     * Switches the app language. Screens opened after this use it; the
     * caller recreates the screen that is showing.
     */
    public void changeLang(String lang) {
        org.openhds.mobile.utilities.Translations.setLanguage(this, lang);
        java.util.Locale.setDefault(new java.util.Locale(lang));
    }

    public String getLang() {
        return org.openhds.mobile.utilities.Translations.language(this);
    }
}
