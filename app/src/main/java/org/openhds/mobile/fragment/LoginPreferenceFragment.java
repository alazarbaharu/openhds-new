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
		
		// Languages: English, the app's original translations, then the
		// languages the site offers (from the web app, at sync).
		final ListPreference languages = (ListPreference) findPreference(org.openhds.mobile.utilities.Translations.PREF_LANGUAGE);
		java.util.List<String[]> choices = org.openhds.mobile.utilities.Translations.choices(getActivity());
		CharSequence[] names = new CharSequence[choices.size()];
		CharSequence[] codes = new CharSequence[choices.size()];
		for (int i = 0; i < choices.size(); i++) {
			codes[i] = choices.get(i)[0];
			names[i] = choices.get(i)[1];
		}
		languages.setEntries(names);
		languages.setEntryValues(codes);
		String current = org.openhds.mobile.utilities.Translations.language(getActivity());
		languages.setValue(current);
		languages.setSummary(languages.getEntry() != null ? languages.getEntry() : current);
		Preference update = findPreference("app_update");
		if (update != null) {
			update.setSummary(getString(R.string.update_pref_summary,
					org.openhds.mobile.utilities.AppUpdate.installedVersion(getActivity())));
		}
		languages.setOnPreferenceChangeListener(new Preference.OnPreferenceChangeListener() {
			public boolean onPreferenceChange(Preference preference, Object value) {
				String lang = String.valueOf(value);
				if (lang.equals(org.openhds.mobile.utilities.Translations.language(getActivity()))) {
					return true;
				}
				// Saved here (the list itself isn't persisted); the change listener of
				// the screen recreates it in the new language.
				((OpenHDSApplication) getActivity().getApplicationContext()).changeLang(lang);
				return true;
			}
		});
	}

	@Override
	public boolean onPreferenceTreeClick(android.preference.PreferenceScreen screen, Preference preference) {
		if ("qr_scan_settings".equals(preference.getKey())) {
			org.openhds.mobile.utilities.ConfigQr.scan(this);
			return true;
		}
		if ("app_pin".equals(preference.getKey())) {
			org.openhds.mobile.utilities.AppLock.changePin(getActivity());
			return true;
		}
		if ("app_update".equals(preference.getKey())) {
			org.openhds.mobile.utilities.AppUpdate.checkNow(getActivity());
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
		if (org.openhds.mobile.utilities.AutoSend.PREF_ENABLED.equals(key)
				|| org.openhds.mobile.utilities.AutoSend.PREF_WIFI_ONLY.equals(key)) {
			org.openhds.mobile.utilities.AutoSend.schedule(getActivity(), true);
			return;
		}
			
		if((key.equals(getResourceString(getActivity(),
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
