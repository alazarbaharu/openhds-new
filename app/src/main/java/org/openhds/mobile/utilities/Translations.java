package org.openhds.mobile.utilities;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.json.JSONArray;
import org.json.JSONObject;

import android.annotation.TargetApi;
import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.os.Build;
import android.os.Bundle;
import android.preference.PreferenceManager;
import android.util.AttributeSet;
import android.util.SparseArray;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.TextView;

/**
 * App languages and translations.
 *
 * The app ships its own translations (res/values-xx), so it works before the
 * first sync and without a network. At each sync it downloads the site's
 * languages and the texts edited on the web app (Configuration > Languages and
 * translations, Tablet app), saved in translations.json. Those edits win over
 * the built-in texts, so translators' changes reach the tablets without a new
 * APK. A language the app doesn't ship (for example Somali) shows the web
 * texts, and English for anything not translated yet.
 *
 * Text keys are the Android string names; array items are name[index].
 */
public final class Translations {

	public static final String PREF_LANGUAGE = "displayLanguage";
	/** Set once the user picked a language, so the site default no longer applies. */
	private static final String PREF_USER_CHOSE = "displayLanguage_chosen";
	private static final String FILE = "translations.json";
	private static final String ANDROID_NS = "http://schemas.android.com/apk/res/android";

	/** Languages built into the app, in the order they are listed. */
	public static final String[][] BUILT_IN = { { "en", "English" }, { "sw", "Kiswahili" },
			{ "pt", "Português" }, { "fr", "Français" }, { "es", "Español" }, { "am", "አማርኛ (Amharic)" },
			{ "om", "Afaan Oromoo (Oromo)" }, { "ti", "ትግርኛ (Tigrinya)" } };
	/** The app's original translations, listed right after English. */
	private static final String[] ORIGINAL = { "sw", "pt", "fr", "es" };

	private static Map<String, Map<String, String>> texts;
	private static List<String[]> siteLanguages;
	private static String siteDefault;

	private Translations() {
	}

	// ---- Chosen language ----

	public static String language(Context c) {
		SharedPreferences p = PreferenceManager.getDefaultSharedPreferences(appContext(c));
		String lang = p.getString(PREF_LANGUAGE, null);
		if (!p.getBoolean(PREF_USER_CHOSE, false)) {
			// Until someone picks a language on this tablet, follow the site default.
			load(c);
			if (siteDefault != null) {
				return siteDefault;
			}
		}
		return lang == null || lang.length() == 0 ? "en" : lang;
	}

	public static void setLanguage(Context c, String lang) {
		PreferenceManager.getDefaultSharedPreferences(appContext(c)).edit().putString(PREF_LANGUAGE, lang)
				.putBoolean(PREF_USER_CHOSE, true).commit();
	}

	private static Context appContext(Context c) {
		Context a = c.getApplicationContext();
		return a != null ? a : c;
	}

	/**
	 * Languages for the Settings list: English, the app's original
	 * translations, then the Ethiopian (and any other) languages the site
	 * offers, or the built-in ones before the first sync. Each entry is {code, name}.
	 */
	public static List<String[]> choices(Context c) {
		load(c);
		List<String[]> out = new ArrayList<String[]>();
		out.add(new String[] { "en", "English" });
		for (String code : ORIGINAL) {
			out.add(new String[] { code, builtInName(code) });
		}
		if (siteLanguages != null && !siteLanguages.isEmpty()) {
			for (String[] l : siteLanguages) {
				if (!contains(out, l[0])) {
					out.add(new String[] { l[0], l[1] == null || l[1].length() == 0 ? builtInName(l[0]) : l[1] });
				}
			}
		} else {
			for (String[] l : BUILT_IN) {
				if (!contains(out, l[0])) {
					out.add(l);
				}
			}
		}
		return out;
	}

	private static boolean contains(List<String[]> list, String code) {
		for (String[] l : list) {
			if (l[0].equals(code)) {
				return true;
			}
		}
		return false;
	}

	private static String builtInName(String code) {
		for (String[] l : BUILT_IN) {
			if (l[0].equals(code)) {
				return l[1];
			}
		}
		return code;
	}

	// ---- Downloaded texts ----

	private static synchronized void load(Context c) {
		if (texts != null) {
			return;
		}
		texts = new HashMap<String, Map<String, String>>();
		siteLanguages = new ArrayList<String[]>();
		File f = new File(appContext(c).getFilesDir(), FILE);
		if (!f.exists()) {
			return;
		}
		try {
			FileInputStream in = new FileInputStream(f);
			byte[] b;
			try {
				b = new byte[(int) f.length()];
				int n = 0;
				while (n < b.length) {
					int r = in.read(b, n, b.length - n);
					if (r < 0) break;
					n += r;
				}
			} finally {
				in.close();
			}
			parse(new String(b, "UTF-8"));
		} catch (Exception e) {
			texts.clear();
			siteLanguages.clear();
		}
	}

	private static void parse(String json) throws Exception {
		JSONObject o = new JSONObject(json);
		siteDefault = o.optString("default", null);
		if (siteDefault != null && siteDefault.length() == 0) {
			siteDefault = null;
		}
		JSONArray langs = o.optJSONArray("languages");
		if (langs != null) {
			for (int i = 0; i < langs.length(); i++) {
				JSONObject l = langs.optJSONObject(i);
				if (l != null && l.optString("code").length() > 0) {
					siteLanguages.add(new String[] { l.optString("code"), l.optString("name") });
				}
			}
		}
		JSONObject t = o.optJSONObject("texts");
		if (t != null) {
			for (Iterator<String> it = t.keys(); it.hasNext();) {
				String lang = it.next();
				JSONObject m = t.optJSONObject(lang);
				if (m == null) continue;
				Map<String, String> map = new HashMap<String, String>();
				for (Iterator<String> k = m.keys(); k.hasNext();) {
					String key = k.next();
					String v = m.optString(key, null);
					if (v != null && v.length() > 0) {
						map.put(key, v);
					}
				}
				texts.put(lang, map);
			}
		}
	}

	/**
	 * Saves what the server sent at sync. Returns true when the language
	 * shown changed (the site default changed and the user never chose one).
	 */
	public static synchronized boolean save(Context c, String json) throws Exception {
		String before = language(c);
		// Check it parses before replacing the old file.
		texts = new HashMap<String, Map<String, String>>();
		siteLanguages = new ArrayList<String[]>();
		parse(json);
		FileOutputStream out = new FileOutputStream(new File(appContext(c).getFilesDir(), FILE));
		try {
			out.write(json.getBytes("UTF-8"));
		} finally {
			out.close();
		}
		resourceCache.clear();
		return !before.equals(language(c));
	}

	static String text(Context c, String lang, String key) {
		load(c);
		Map<String, String> m = texts.get(lang);
		return m == null ? null : m.get(key);
	}

	private static boolean hasTexts(Context c, String lang) {
		load(c);
		Map<String, String> m = texts.get(lang);
		return m != null && !m.isEmpty();
	}

	// ---- Applying them ----

	private static final Map<String, TranslatedResources> resourceCache = new HashMap<String, TranslatedResources>();

	/**
	 * Wraps a base context (in attachBaseContext) so it uses the chosen
	 * language and the texts edited on the web.
	 */
	public static Context wrap(Context base) {
		String lang = language(base);
		Locale locale = new Locale(lang);
		Locale.setDefault(locale);
		Configuration config = new Configuration(base.getResources().getConfiguration());
		Context localized = base;
		if (!lang.equals(currentLanguage(config))) {
			setLocale(config, locale);
			localized = localize(base, config);
		}
		final Resources res = new TranslatedResources(base, localized.getResources(), lang);
		return new ContextWrapper(localized) {
			@Override
			public Resources getResources() {
				return res;
			}
		};
	}

	@SuppressWarnings("deprecation")
	private static String currentLanguage(Configuration config) {
		return config.locale == null ? "" : config.locale.getLanguage();
	}

	@SuppressWarnings("deprecation")
	private static void setLocale(Configuration config, Locale locale) {
		if (Build.VERSION.SDK_INT >= 17) {
			config.setLocale(locale);
		} else {
			config.locale = locale;
		}
	}

	@TargetApi(17)
	@SuppressWarnings("deprecation")
	private static Context localize(Context base, Configuration config) {
		if (Build.VERSION.SDK_INT >= 17) {
			return base.createConfigurationContext(config);
		}
		base.getResources().updateConfiguration(config, base.getResources().getDisplayMetrics());
		return base;
	}

	/** Resources that return the web-edited text for a string when there is one. */
	static class TranslatedResources extends Resources {
		private final Context context;
		private final String lang;
		private final String pkg;
		private final SparseArray<String> names = new SparseArray<String>();

		@SuppressWarnings("deprecation")
		TranslatedResources(Context context, Resources base, String lang) {
			super(base.getAssets(), base.getDisplayMetrics(), base.getConfiguration());
			this.context = context;
			this.lang = lang;
			this.pkg = context.getPackageName();
		}

		private String name(int id) {
			String n = names.get(id);
			if (n == null) {
				try {
					n = pkg.equals(getResourcePackageName(id)) ? getResourceEntryName(id) : "";
				} catch (Resources.NotFoundException e) {
					n = "";
				}
				names.put(id, n);
			}
			return n.length() == 0 ? null : n;
		}

		String override(int id) {
			String n = name(id);
			return n == null ? null : text(context, lang, n);
		}

		@Override
		public CharSequence getText(int id) throws NotFoundException {
			String o = override(id);
			return o != null ? o : super.getText(id);
		}

		@Override
		public CharSequence getText(int id, CharSequence def) {
			String o = override(id);
			return o != null ? o : super.getText(id, def);
		}

		@Override
		public String getString(int id) throws NotFoundException {
			String o = override(id);
			return o != null ? o : super.getString(id);
		}

		@Override
		public String getString(int id, Object... formatArgs) throws NotFoundException {
			return String.format(getConfiguration().locale, getString(id), formatArgs);
		}

		@Override
		public String[] getStringArray(int id) throws NotFoundException {
			String[] a = super.getStringArray(id);
			String n = name(id);
			if (n != null) {
				for (int i = 0; i < a.length; i++) {
					String o = text(context, lang, n + "[" + i + "]");
					if (o != null) {
						a[i] = o;
					}
				}
			}
			return a;
		}

		@Override
		public CharSequence[] getTextArray(int id) throws NotFoundException {
			CharSequence[] a = super.getTextArray(id);
			String n = name(id);
			if (n != null) {
				for (int i = 0; i < a.length; i++) {
					String o = text(context, lang, n + "[" + i + "]");
					if (o != null) {
						a[i] = o;
					}
				}
			}
			return a;
		}
	}

	/**
	 * Texts written in layout files (android:text, android:hint) don't go
	 * through getString, so a layout factory puts the web-edited text on
	 * those views as they are created.
	 */
	public static void register(Application app) {
		app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
			public void onActivityCreated(Activity a, Bundle b) {
				installFactory(a);
			}

			public void onActivityStarted(Activity a) {
			}

			public void onActivityResumed(Activity a) {
			}

			public void onActivityPaused(Activity a) {
			}

			public void onActivityStopped(Activity a) {
			}

			public void onActivitySaveInstanceState(Activity a, Bundle b) {
			}

			public void onActivityDestroyed(Activity a) {
			}
		});
	}

	private static void installFactory(Activity a) {
		final String lang = language(a);
		if (!hasTexts(a, lang)) {
			return;
		}
		final LayoutInflater inflater = a.getLayoutInflater();
		if (inflater.getFactory() != null) {
			return;
		}
		final Context app = appContext(a);
		inflater.setFactory2(new LayoutInflater.Factory2() {
			public View onCreateView(View parent, String name, Context context, AttributeSet attrs) {
				int textId = attrs.getAttributeResourceValue(ANDROID_NS, "text", 0);
				int hintId = attrs.getAttributeResourceValue(ANDROID_NS, "hint", 0);
				String text = textId == 0 ? null : edited(app, lang, context, textId);
				String hint = hintId == 0 ? null : edited(app, lang, context, hintId);
				if (text == null && hint == null) {
					return null;
				}
				View v = create(inflater, name, context, attrs);
				if (v instanceof TextView) {
					if (text != null) {
						((TextView) v).setText(text);
					}
					if (hint != null) {
						((TextView) v).setHint(hint);
					}
				}
				return v;
			}

			public View onCreateView(String name, Context context, AttributeSet attrs) {
				return onCreateView(null, name, context, attrs);
			}
		});
	}

	private static String edited(Context app, String lang, Context context, int id) {
		try {
			Resources r = context.getResources();
			if (!app.getPackageName().equals(r.getResourcePackageName(id))) {
				return null;
			}
			return text(app, lang, r.getResourceEntryName(id));
		} catch (Exception e) {
			return null;
		}
	}

	private static final String[] PREFIXES = { "android.widget.", "android.view.", "android.webkit." };

	private static View create(LayoutInflater inflater, String name, Context context, AttributeSet attrs) {
		try {
			if (name.indexOf('.') >= 0) {
				return createView(inflater, context, name, null, attrs);
			}
			for (String prefix : PREFIXES) {
				try {
					return createView(inflater, context, name, prefix, attrs);
				} catch (ClassNotFoundException e) {
					// try the next package
				}
			}
		} catch (Exception e) {
			android.util.Log.w("Translations", "could not create " + name, e);
		}
		return null;
	}

	private static View createView(LayoutInflater inflater, Context context, String name, String prefix,
			AttributeSet attrs) throws ClassNotFoundException {
		Class<?> cls = Class.forName(prefix == null ? name : prefix + name, false, context.getClassLoader());
		try {
			return (View) cls.getConstructor(Context.class, AttributeSet.class).newInstance(context, attrs);
		} catch (ClassCastException e) {
			return null;
		} catch (ReflectiveOperationException e) {
			return null;
		}
	}
}
