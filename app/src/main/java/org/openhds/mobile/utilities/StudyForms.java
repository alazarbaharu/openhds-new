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
import java.util.regex.Pattern;

import org.json.JSONArray;
import org.json.JSONObject;
import org.openhds.mobile.InstanceProviderAPI;
import org.openhds.mobile.InstanceProviderAPI.InstanceColumns;
import org.openhds.mobile.forms.FormsDatabaseHelper;

import android.content.Context;
import android.database.Cursor;
import android.util.Log;

/**
 * ODK forms linked to nested studies on the web app (GET /api/rest/tablet/studyforms?village=&fieldWorker=):
 * which participants of a village still miss which forms. Saved per village for offline use. A form counts
 * as collected here too once a finished copy on this tablet holds the person's ID (or participant ID).
 */
public final class StudyForms {

	private static final String TAG = "StudyForms";

	/** One linked form. */
	public static class Form {
		public String study;
		public String formId;
		public String title;
		public String idField;
	}

	/** One form one participant still needs. */
	public static class Task {
		public String extId;
		public String participantId;
		public String study;
		public Form form;
		/** True when a finished copy is on this tablet (waiting to be sent or already sent). */
		public boolean doneOnTablet;
	}

	private final Map<String, Form> forms = new LinkedHashMap<String, Form>();
	private final List<Task> tasks = new ArrayList<Task>();

	StudyForms(JSONObject o) {
		if (o == null) {
			return;
		}
		JSONArray f = o.optJSONArray("forms");
		for (int i = 0; f != null && i < f.length(); i++) {
			JSONObject x = f.optJSONObject(i);
			if (x == null || x.optString("formId").length() == 0) {
				continue;
			}
			Form form = new Form();
			form.study = x.optString("study");
			form.formId = x.optString("formId");
			form.title = x.optString("title", form.formId);
			if (form.title.length() == 0) {
				form.title = form.formId;
			}
			form.idField = x.optString("idField", "individualId");
			forms.put(key(form.study, form.formId), form);
		}
		JSONArray p = o.optJSONArray("participants");
		for (int i = 0; p != null && i < p.length(); i++) {
			JSONObject x = p.optJSONObject(i);
			JSONArray missing = x == null ? null : x.optJSONArray("missing");
			if (missing == null || x.optString("extId").length() == 0) {
				continue;
			}
			for (int j = 0; j < missing.length(); j++) {
				Form form = forms.get(key(x.optString("study"), missing.optString(j)));
				if (form == null) {
					form = new Form();
					form.study = x.optString("study");
					form.formId = missing.optString(j);
					form.title = form.formId;
					form.idField = "individualId";
				}
				Task t = new Task();
				t.extId = x.optString("extId");
				t.participantId = x.isNull("participantId") ? null : x.optString("participantId");
				t.study = x.optString("study");
				t.form = form;
				tasks.add(t);
			}
		}
	}

	private static String key(String study, String formId) {
		return study + "|" + formId;
	}

	/** The study forms these residents still need, each marked when a finished copy is on this tablet. */
	public List<Task> tasksFor(Context c, List<String> residentExtIds) {
		List<Task> out = new ArrayList<Task>();
		for (Task t : tasks) {
			if (residentExtIds.contains(t.extId)) {
				Task n = new Task();
				n.extId = t.extId;
				n.participantId = t.participantId;
				n.study = t.study;
				n.form = t.form;
				n.doneOnTablet = collectedOnTablet(c, t);
				out.add(n);
			}
		}
		return out;
	}

	/** Only the ones not collected on this tablet either. */
	public List<Task> missingFor(Context c, List<String> residentExtIds) {
		List<Task> out = new ArrayList<Task>();
		for (Task t : tasksFor(c, residentExtIds)) {
			if (!t.doneOnTablet) {
				out.add(t);
			}
		}
		return out;
	}

	/** A finished copy of this form whose ID field (or any field) holds the person's ID or participant ID. */
	static boolean collectedOnTablet(Context c, Task t) {
		Cursor cur = c.getContentResolver().query(InstanceColumns.CONTENT_URI,
				new String[] { FormsDatabaseHelper.INSTANCE_XML, InstanceColumns.STATUS },
				InstanceColumns.JR_FORM_ID + "=?", new String[] { t.form.formId }, null);
		if (cur == null) {
			return false;
		}
		try {
			while (cur.moveToNext()) {
				if (InstanceProviderAPI.STATUS_INCOMPLETE.equals(cur.getString(1)) || cur.getString(0) == null) {
					continue;
				}
				if (holds(cur.getString(0), t.form.idField, t.extId)
						|| (t.participantId != null && holds(cur.getString(0), null, t.participantId))) {
					return true;
				}
			}
			return false;
		} finally {
			cur.close();
		}
	}

	/** True when the XML has &lt;field&gt;value&lt;/field&gt; (any element when field is null), ignoring case. */
	static boolean holds(String xml, String field, String value) {
		String tag = field == null || field.length() == 0 ? "[A-Za-z_][\\w.-]*" : Pattern.quote(field);
		return Pattern.compile("<(" + tag + ")>\\s*" + Pattern.quote(value) + "\\s*</\\1>",
				Pattern.CASE_INSENSITIVE).matcher(xml).find();
	}

	// ---- storage ----

	private static File dir(Context c) {
		File d = new File(c.getFilesDir(), "studyforms");
		d.mkdirs();
		return d;
	}

	private static File file(Context c, String village) {
		return new File(dir(c), village.replaceAll("[^A-Za-z0-9_.-]", "_") + ".json");
	}

	/** The saved list for this village; empty when none was downloaded. */
	public static StudyForms forVillage(Context c, String village) {
		if (village == null) {
			return new StudyForms(null);
		}
		File f = file(c, village);
		if (!f.exists()) {
			return new StudyForms(null);
		}
		try {
			InputStream in = new FileInputStream(f);
			try {
				return new StudyForms(new JSONObject(read(in)));
			} finally {
				in.close();
			}
		} catch (Exception e) {
			Log.w(TAG, "Bad study forms file " + f, e);
			return new StudyForms(null);
		}
	}

	/**
	 * Downloads the lists of these villages. A server without the endpoint (404) clears them.
	 * Returns false when the server could not be reached.
	 */
	public static boolean download(Context c, String baseUrl, String fieldWorker, List<String> villages) {
		for (String v : villages) {
			try {
				String url = baseUrl + "/api/rest/tablet/studyforms?village=" + URLEncoder.encode(v, "UTF-8");
				if (fieldWorker != null && fieldWorker.length() > 0) {
					url += "&fieldWorker=" + URLEncoder.encode(fieldWorker, "UTF-8");
				}
				HttpURLConnection con = (HttpURLConnection) new URL(url).openConnection();
				con.setConnectTimeout(15000);
				con.setReadTimeout(30000);
				con.setRequestProperty("Accept", "application/json");
				int code = con.getResponseCode();
				if (code == 404) {
					file(c, v).delete();
					continue;
				}
				if (code != 200) {
					Log.w(TAG, "Study forms for " + v + ": HTTP " + code);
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
				Log.w(TAG, "Could not download study forms for " + v, e);
				return false;
			}
		}
		return true;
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
