package org.openhds.mobile.fragment;

import static org.openhds.mobile.utilities.ConfigUtils.getPreferenceString;
import static org.openhds.mobile.utilities.ConfigUtils.getResourceString;
import static org.openhds.mobile.utilities.MessageUtils.showLongToast;
import static org.openhds.mobile.utilities.UrlUtils.isValidUrl;

import org.openhds.mobile.OpenHDSApplication;
import org.openhds.mobile.R;

import android.content.SharedPreferences;
import android.content.SharedPreferences.OnSharedPreferenceChangeListener;
import android.os.Bundle;
import android.preference.EditTextPreference;
import android.preference.ListPreference;
import android.preference.Preference;
import android.preference.PreferenceFragment;
import android.preference.PreferenceManager;

public class LoginPreferenceFragment extends PreferenceFragment implements
		OnSharedPreferenceChangeListener {

	@Override
	public void onCreate(Bundle savedInstanceState) {
		super.onCreate(savedInstanceState);

		// Load the preferences from an XML resource
		addPreferencesFromResource(R.xml.preferences);
		
		//Dynamically set default value of ListPreference according to settings
        SharedPreferences settings = PreferenceManager.getDefaultSharedPreferences(getActivity());
        String defaultLang = getString(R.string.locale_lang);
        String lang = settings.getString(getString(R.string.locale_lang), defaultLang);
		ListPreference languagePreferenceList = (ListPreference) findPreference ("displayLanguage");
		languagePreferenceList.setValue(lang);
	}

	@Override
	public boolean onPreferenceTreeClick(android.preference.PreferenceScreen screen, Preference preference) {
		if ("qr_scan_settings".equals(preference.getKey())) {
			org.openhds.mobile.utilities.ConfigQr.scan(this);
			return true;
		}
		if ("qr_show_settings".equals(preference.getKey())) {
			org.openhds.mobile.utilities.ConfigQr.show(getActivity());
			return true;
		}
		return super.onPreferenceTreeClick(screen, preference);
	}

	@Override
	public void onActivityResult(int requestCode, int resultCode, android.content.Intent data) {
		if (org.openhds.mobile.utilities.ConfigQr.handleResult(getActivity(), requestCode, resultCode, data)) {
			// Show the scanned values in the server fields.
			SharedPreferences p = PreferenceManager.getDefaultSharedPreferences(getActivity());
			int[] keys = { R.string.openhds_server_url_key, R.string.form_server_url_key,
					R.string.form_server_username_key, R.string.form_server_password_key };
			for (int k : keys) {
				Preference pref = findPreference(getString(k));
				if (pref instanceof android.preference.EditTextPreference) {
					((android.preference.EditTextPreference) pref).setText(p.getString(getString(k), ""));
				}
			}
			refreshPreferenceSummary(getString(R.string.openhds_server_url_key));
			return;
		}
		super.onActivityResult(requestCode, resultCode, data);
	}

	@Override
	public void onResume() {
		super.onResume();

		PreferenceManager.getDefaultSharedPreferences(getActivity())
				.registerOnSharedPreferenceChangeListener(this);
		refreshPreferenceSummary(getResourceString(getActivity(),
				R.string.openhds_server_url_key));
	}

	@Override
	public void onPause() {
		super.onPause();
		PreferenceManager.getDefaultSharedPreferences(getActivity())
				.unregisterOnSharedPreferenceChangeListener(this);

	}

	public void onSharedPreferenceChanged(SharedPreferences sharedPreferences,
			String key) {
			
		if(key.equals("displayLanguage")){
			String language = sharedPreferences.getString("displayLanguage",getString(R.string.locale_lang));
			
			((OpenHDSApplication)getActivity().getApplicationContext()).changeLang(language);
		}
		else if((key.equals(getResourceString(getActivity(),
				(R.string.openhds_server_url_key))))){
			updatePreference(key);
		}
		
	}

	private void updatePreference(String key) {
		if (validatePreference(key)) {
			refreshPreferenceSummary(key);
		} else {
			showInvalidPreferenceSummary(key);
			showLongToast(getActivity(), R.string.preference_invalid_warning);
		}
	}

	private boolean validatePreference(String key) {
		Preference preference = findPreference(key);
		if (null == preference) {
			return false;
		}

		if (key.equals(getResourceString(getActivity(),
				(R.string.openhds_server_url_key)))) {
			String newUrl = getPreferenceString(getActivity(), key, "");
			return isValidUrl(newUrl);
		}
		else if(key.equals("displayLanguage")){
			return true;
		}

		return false;
	}

	private void refreshPreferenceSummary(String key) {
		Preference preference = findPreference(key);
		if (null == preference) {
			return;
		}

		if (key.equals(getResourceString(getActivity(),
				(R.string.openhds_server_url_key)))) {
			EditTextPreference editTextPreference = (EditTextPreference) preference;
			editTextPreference.setSummary(editTextPreference.getText());
		}
	}

	private void showInvalidPreferenceSummary(String key) {
		Preference preference = findPreference(key);
		if (null == preference) {
			return;
		}

		preference.setSummary(getResourceString(getActivity(),
				(R.string.preference_invalid_label)));
	}
}
