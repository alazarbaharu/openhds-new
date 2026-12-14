package org.openhds.mobile.utilities;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.json.JSONArray;
import org.json.JSONObject;
import org.openhds.mobile.InstanceProviderAPI;
import org.openhds.mobile.InstanceProviderAPI.InstanceColumns;
import org.openhds.mobile.forms.FormsDatabaseHelper;

import android.content.Context;
import android.database.Cursor;
import android.util.Log;

/**
 * The web app's consent rules for one village (GET /api/rest/tablet/consent?village=):
 * whether routine HDSS consent is off, optional or required, and which people are in a
 * nested study that needs consent, with their latest consent on the server. Saved per
 * village so the tablet can use them offline. No file (older server) means consent is off.
 */
public final class ConsentRules {

	public static final String OFF = "off";
	public static final String OPTIONAL = "optional";
	public static final String REQUIRED = "required";
	private static final String TAG = "ConsentRules";

	/** One person and study that consent can be recorded for. */
	public static class Entry {
		public String extId;
		public String study;
		public String studyName;
		public String participantId;
		/** GIVEN, REFUSED, WITHDRAWN or null, from the server or a form finished on this tablet. */
		public String consent;
		/** True when the latest answer comes from a form on this tablet not yet on the server. */
		public boolean fromTablet;
		public boolean isStudy;
	}

	public final String hdssMode;
	public final String hdssStudy;
	private final Map<String, String> studyNames = new LinkedHashMap<String, String>();
	private final List<Entry> people = new ArrayList<Entry>();

	private ConsentRules(JSONObject o) {
		String m = o == null ? OFF : o.optString("hdssConsent", OFF).toLowerCase(java.util.Locale.US);
		boolean on = o == null || o.optBoolean("enabled", true);
		hdssMode = on && (OPTIONAL.equals(m) || REQUIRED.equals(m)) ? m : OFF;
		hdssStudy = o == null ? "HDSS" : o.optString("hdssStudy", "HDSS");
		if (o == null) {
			return;
		}
		JSONArray s = o.optJSONArray("studies");
		for (int i = 0; s != null && i < s.length(); i++) {
			JSONObject st = s.optJSONObject(i);
			if (st != null) {
				studyNames.put(st.optString("code"), st.optString("name", st.optString("code")));
			}
		}
		if (o.has("enabled") && !o.optBoolean("enabled", true)) {
			return; // the web app has consent switched off here
		}
		JSONArray p = o.optJSONArray("participants");
		if (p == null) {
			p = o.optJSONArray("people");
		}
		for (int i = 0; p != null && i < p.length(); i++) {
			JSONObject x = p.optJSONObject(i);
			if (x == null || x.optString("extId").length() == 0) {
				continue;
			}
			Entry e = new Entry();
			e.extId = x.optString("extId");
			e.study = x.optString("study", hdssStudy);
			e.studyName = studyNames.containsKey(e.study) ? studyNames.get(e.study) : e.study;
			e.participantId = x.isNull("participantId") ? null : x.optString("participantId");
			e.consent = x.isNull("consent") ? null : x.optString("consent");
			e.isStudy = !e.study.equals(hdssStudy);
			people.add(e);
		}
	}

	public boolean hdssOn() {
		return !OFF.equals(hdssMode);
	}

	/** Study people (and listed HDSS entries) of these residents, with answers finished on this tablet applied. */
	public List<Entry> entriesFor(Context c, List<String> residentExtIds) {
		List<Entry> out = new ArrayList<Entry>();
		for (Entry e : people) {
			if (residentExtIds.contains(e.extId)) {
				out.add(copy(e));
			}
		}
		if (hdssOn()) {
			for (String id : residentExtIds) {
				boolean listed = false;
				for (Entry e : out) {
					listed |= e.extId.equals(id) && e.study.equals(hdssStudy);
				}
				if (!listed) {
					Entry e = new Entry();
					e.extId = id;
					e.study = hdssStudy;
					e.studyName = hdssStudy;
					out.add(e);
				}
			}
		}
		for (Entry e : out) {
			String local = localAnswer(c, e.extId, e.study);
			if (local != null) {
				e.consent = local;
				e.fromTablet = true;
			}
		}
		return out;
	}

	/** Entries that still need consent: study people without GIVEN/REFUSED/WITHDRAWN, and HDSS when required. */
	public List<Entry> missing(Context c, List<String> residentExtIds) {
		List<Entry> out = new ArrayList<Entry>();
		for (Entry e : entriesFor(c, residentExtIds)) {
			if (e.consent == null && (e.isStudy || REQUIRED.equals(hdssMode))) {
				out.add(e);
			}
		}
		return out;
	}

	private static Entry copy(Entry e) {
		Entry n = new Entry();
		n.extId = e.extId;
		n.study = e.study;
		n.studyName = e.studyName;
		n.participantId = e.participantId;
		n.consent = e.consent;
		n.isStudy = e.isStudy;
		return n;
	}

	/** The answer of the newest consent form finished on this tablet for this person and study, or null. */
	static String localAnswer(Context c, String extId, String study) {
		Cursor cur = c.getContentResolver().query(InstanceColumns.CONTENT_URI,
				new String[] { FormsDatabaseHelper.INSTANCE_XML, InstanceColumns.STATUS },
				InstanceColumns.JR_FORM_ID + "=? AND " + InstanceColumns.DISPLAY_SUBTEXT + "=?",
				new String[] { ConsentCapture.FORM_ID, ConsentCapture.subtext(extId, study) }, InstanceColumns._ID + " DESC");
		if (cur == null) {
			return null;
		}
		try {
			while (cur.moveToNext()) {
				if (InstanceProviderAPI.STATUS_INCOMPLETE.equals(cur.getString(1))) {
					continue;
				}
				String xml = cur.getString(0);
				String s = xml == null ? null : between(xml, "<status>", "</status>");
				if (s != null && s.length() > 0) {
					return s;
				}
			}
			return null;
		} finally {
			cur.close();
		}
	}

	private static String between(String s, String a, String b) {
		int i = s.indexOf(a);
		int j = i < 0 ? -1 : s.indexOf(b, i + a.length());
		return j < 0 ? null : s.substring(i + a.length(), j).trim();
	}

	// ---- storage ----

	private static File dir(Context c) {
		File d = new File(c.getFilesDir(), "consent");
		d.mkdirs();
		return d;
	}

	private static File file(Context c, String village) {
		return new File(dir(c), village.replaceAll("[^A-Za-z0-9_.-]", "_") + ".json");
	}

	/** The saved rules for this village; consent off when none were downloaded. */
	public static ConsentRules forVillage(Context c, String village) {
		if (village == null) {
			return new ConsentRules(null);
		}
		File f = file(c, village);
		if (!f.exists()) {
			return new ConsentRules(null);
		}
		try {
			InputStream in = new FileInputStream(f);
			try {
				return new ConsentRules(new JSONObject(read(in)));
			} finally {
				in.close();
			}
		} catch (Exception e) {
			Log.w(TAG, "Bad consent rules file " + f, e);
			return new ConsentRules(null);
		}
	}

	/**
	 * Downloads the rules of these villages. A server without the endpoint (404) turns consent off
	 * for them. Returns false when the server could not be reached.
	 */
	public static boolean download(Context c, String baseUrl, List<String> villages) {
		for (String v : villages) {
			try {
				HttpURLConnection con = (HttpURLConnection) new URL(baseUrl + "/api/rest/tablet/consent?village="
						+ URLEncoder.encode(v, "UTF-8")).openConnection();
				con.setConnectTimeout(15000);
				con.setReadTimeout(30000);
				con.setRequestProperty("Accept", "application/json");
				int code = con.getResponseCode();
				if (code == 404) {
					file(c, v).delete();
					continue;
				}
				if (code != 200) {
					Log.w(TAG, "Consent rules for " + v + ": HTTP " + code);
					continue;
				}
				String body;
				InputStream in = con.getInputStream();
				try {
					body = read(in);
				} finally {
					in.close();
				}
				new JSONObject(body); // must parse
				File tmp = new File(dir(c), "download.tmp");
				FileOutputStream out = new FileOutputStream(tmp);
				try {
					out.write(body.getBytes("UTF-8"));
				} finally {
					out.close();
				}
				tmp.renameTo(file(c, v));
			} catch (Exception e) {
				Log.w(TAG, "Could not download consent rules for " + v, e);
				return false;
			}
		}
		return true;
	}

	/** Villages that have houses on this tablet. */
	public static List<String> villagesOnTablet(Context c) {
		List<String> out = new ArrayList<String>();
		Cursor cur = c.getContentResolver().query(org.openhds.mobile.OpenHDS.Locations.CONTENT_ID_URI_BASE,
				new String[] { org.openhds.mobile.OpenHDS.Locations.COLUMN_LOCATION_HIERARCHY }, null, null, null);
		if (cur == null) {
			return out;
		}
		try {
			while (cur.moveToNext()) {
				if (cur.getString(0) != null && cur.getString(0).length() > 0 && !out.contains(cur.getString(0))) {
					out.add(cur.getString(0));
				}
			}
		} finally {
			cur.close();
		}
		return out;
	}

	/** The OpenHDS server address from Preferences, without a trailing slash. */
	public static String serverUrl(Context c) {
		String url = android.preference.PreferenceManager.getDefaultSharedPreferences(c)
				.getString(c.getString(org.openhds.mobile.R.string.openhds_server_url_key), "");
		if (url == null || url.trim().length() == 0) {
			url = c.getString(org.openhds.mobile.R.string.default_openhdsserver);
		}
		url = url.trim();
		while (url.endsWith("/")) {
			url = url.substring(0, url.length() - 1);
		}
		return url;
	}

	private static String read(InputStream in) throws java.io.IOException {
		ByteArrayOutputStream buf = new ByteArrayOutputStream();
		byte[] b = new byte[8192];
		int n;
		while ((n = in.read(b)) > 0) {
			buf.write(b, 0, n);
		}
		return buf.toString("UTF-8");
	}
}
