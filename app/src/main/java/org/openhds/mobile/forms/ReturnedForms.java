package org.openhds.mobile.forms;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;

import org.json.JSONArray;
import org.json.JSONObject;
import org.openhds.mobile.InstanceProviderAPI;
import org.openhds.mobile.InstanceProviderAPI.InstanceColumns;
import org.openhds.mobile.R;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.preference.PreferenceManager;
import android.util.Log;

/**
 * Forms that the data manager sent back to the field for correction ("return to field").
 *
 * The web app lists them at GET /api/rest/returnedforms?fieldWorker=X. Each one is saved on the
 * tablet as an instance with status "returned" and the data manager's note. When the field worker
 * saves it, FormEntryActivity gives it a new instanceID and keeps the old one in meta/deprecatedID;
 * after it is sent, the web app is told with POST /api/rest/returnedforms/{id}/resubmitted.
 * Nothing else on the tablet is downloaded or changed.
 */
public final class ReturnedForms {

	private static final String TAG = "ReturnedForms";
	private static final String API_PATH = "/api/rest/returnedforms";

	private ReturnedForms() {
	}

	public static class Result {
		public int added;
		public int alreadyHere;
		public String error;
	}

	private static String baseUrl(Context context) {
		String url = PreferenceManager.getDefaultSharedPreferences(context)
				.getString(context.getString(R.string.openhds_server_url_key), "");
		if (url == null || url.trim().length() == 0) {
			url = context.getString(R.string.default_openhdsserver);
		}
		url = url.trim();
		while (url.endsWith("/")) {
			url = url.substring(0, url.length() - 1);
		}
		return url;
	}

	/** Downloads the forms returned to this field worker. Runs on a background thread. */
	public static Result fetch(Context context, String fieldWorkerExtId) {
		Result r = new Result();
		try {
			String json = get(baseUrl(context) + API_PATH + "?fieldWorker="
					+ URLEncoder.encode(fieldWorkerExtId, "UTF-8"));
			JSONArray list = new JSONArray(json);
			for (int i = 0; i < list.length(); i++) {
				JSONObject o = list.getJSONObject(i);
				long id = o.getLong("id");
				if (exists(context, id)) {
					r.alreadyHere++;
				} else {
					save(context, o);
					r.added++;
				}
				try {
					post(baseUrl(context) + API_PATH + "/" + id + "/downloaded", "");
				} catch (Exception e) {
					Log.w(TAG, "Could not mark " + id + " downloaded", e);
				}
			}
		} catch (Exception e) {
			Log.e(TAG, "Could not get returned forms", e);
			r.error = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
		}
		return r;
	}

	/** Saves one returned form as an instance; public for tests. */
	public static void save(Context context, JSONObject o) throws Exception {
		long id = o.getLong("id");
		String formId = o.getString("formId");
		String xml = o.getString("xml");
		String note = o.optString("note", "");
		JSONArray fields = o.optJSONArray("fields");
		StringBuilder f = new StringBuilder();
		if (fields != null) {
			for (int i = 0; i < fields.length(); i++) {
				f.append(f.length() == 0 ? "" : ",").append(fields.getString(i));
			}
		}
		FormStorage.init(context);
		String name = formId + "_returned_" + id;
		File dir = new File(FormStorage.instancesDir(), name);
		ContentValues v = new ContentValues();
		String key = o.optString("recordKey", "");
		v.put(InstanceColumns.DISPLAY_NAME, key.length() > 0 ? key : displayName(xml, formId));
		v.put(InstanceColumns.JR_FORM_ID, formId);
		v.put(InstanceColumns.INSTANCE_FILE_PATH, new File(dir, name + ".xml").getAbsolutePath());
		v.put(InstanceColumns.STATUS, InstanceProviderAPI.STATUS_RETURNED);
		v.put(InstanceColumns.LAST_STATUS_CHANGE_DATE, System.currentTimeMillis());
		v.put(InstanceColumns.DISPLAY_SUBTEXT, note);
		v.put(FormsDatabaseHelper.INSTANCE_XML, xml);
		v.put(FormsDatabaseHelper.RETURNED_ID, id);
		v.put(FormsDatabaseHelper.RETURNED_NOTE, note);
		v.put(FormsDatabaseHelper.RETURNED_FIELDS, f.toString());
		context.getContentResolver().insert(InstanceColumns.CONTENT_URI, v);
	}

	private static String displayName(String xml, String formId) {
		java.util.regex.Matcher m = java.util.regex.Pattern.compile("<instanceName>\\s*([^<]+?)\\s*</instanceName>")
				.matcher(xml);
		return m.find() ? m.group(1) : formId;
	}

	private static boolean exists(Context context, long returnedId) {
		Cursor c = context.getContentResolver().query(InstanceColumns.CONTENT_URI,
				new String[] { InstanceColumns._ID }, FormsDatabaseHelper.RETURNED_ID + "=?",
				new String[] { String.valueOf(returnedId) }, null);
		if (c == null) {
			return false;
		}
		try {
			return c.getCount() > 0;
		} finally {
			c.close();
		}
	}

	/** Number of returned forms not corrected yet. */
	public static int countToCorrect(Context context) {
		Cursor c = context.getContentResolver().query(InstanceColumns.CONTENT_URI,
				new String[] { InstanceColumns._ID }, InstanceColumns.STATUS + "=?",
				new String[] { InstanceProviderAPI.STATUS_RETURNED }, null);
		if (c == null) {
			return 0;
		}
		try {
			return c.getCount();
		} finally {
			c.close();
		}
	}

	/** The form's title on this tablet, or its id. */
	public static String formTitle(Context context, String formId) {
		Cursor c = context.getContentResolver().query(org.openhds.mobile.FormsProviderAPI.FormsColumns.CONTENT_URI,
				new String[] { org.openhds.mobile.FormsProviderAPI.FormsColumns.DISPLAY_NAME },
				org.openhds.mobile.FormsProviderAPI.FormsColumns.JR_FORM_ID + "=?", new String[] { formId }, null);
		if (c == null) {
			return formId;
		}
		try {
			return c.moveToFirst() && c.getString(0) != null ? c.getString(0) : formId;
		} finally {
			c.close();
		}
	}

	/** Ids of corrected returned forms that are ready to send (or failed to send). */
	public static long[] readyToSend(Context context) {
		Cursor c = context.getContentResolver().query(InstanceColumns.CONTENT_URI,
				new String[] { InstanceColumns._ID }, FormsDatabaseHelper.RETURNED_ID + " IS NOT NULL AND "
						+ InstanceColumns.STATUS + " IN (?,?)",
				new String[] { InstanceProviderAPI.STATUS_COMPLETE, InstanceProviderAPI.STATUS_SUBMISSION_FAILED }, null);
		if (c == null) {
			return new long[0];
		}
		try {
			long[] ids = new long[c.getCount()];
			int i = 0;
			while (c.moveToNext()) {
				ids[i++] = c.getLong(0);
			}
			return ids;
		} finally {
			c.close();
		}
	}

	/** Called after a corrected returned form was sent to the form server. Best effort. */
	public static void notifyResubmitted(Context context, long returnedId, String xml) {
		try {
			String newId = match(xml, "instanceID");
			String oldId = match(xml, "deprecatedID");
			post(baseUrl(context) + API_PATH + "/" + returnedId + "/resubmitted",
					"instanceId=" + URLEncoder.encode(newId == null ? "" : newId, "UTF-8") + "&deprecatedId="
							+ URLEncoder.encode(oldId == null ? "" : oldId, "UTF-8"));
		} catch (Exception e) {
			Log.w(TAG, "Could not tell the server that " + returnedId + " was sent again", e);
		}
	}

	private static String match(String xml, String tag) {
		if (xml == null) {
			return null;
		}
		java.util.regex.Matcher m = java.util.regex.Pattern.compile("<" + tag + ">\\s*([^<\\s]+)\\s*</" + tag + ">")
				.matcher(xml);
		return m.find() ? m.group(1) : null;
	}

	/** Returned id of an instance, or -1. */
	public static long returnedId(ContentResolver resolver, android.net.Uri instanceUri) {
		Cursor c = resolver.query(instanceUri, new String[] { FormsDatabaseHelper.RETURNED_ID }, null, null, null);
		if (c == null) {
			return -1;
		}
		try {
			return c.moveToFirst() && !c.isNull(0) ? c.getLong(0) : -1;
		} finally {
			c.close();
		}
	}

	private static String get(String url) throws Exception {
		HttpURLConnection con = (HttpURLConnection) new URL(url).openConnection();
		con.setConnectTimeout(20000);
		con.setReadTimeout(60000);
		con.setRequestProperty("Accept", "application/json");
		return read(con);
	}

	private static String post(String url, String form) throws Exception {
		HttpURLConnection con = (HttpURLConnection) new URL(url).openConnection();
		con.setConnectTimeout(20000);
		con.setReadTimeout(60000);
		con.setRequestMethod("POST");
		con.setDoOutput(true);
		con.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
		OutputStream out = con.getOutputStream();
		out.write(form.getBytes("UTF-8"));
		out.close();
		return read(con);
	}

	private static String read(HttpURLConnection con) throws Exception {
		int code = con.getResponseCode();
		InputStream in = code >= 400 ? con.getErrorStream() : con.getInputStream();
		ByteArrayOutputStream buf = new ByteArrayOutputStream();
		if (in != null) {
			byte[] b = new byte[8192];
			int n;
			while ((n = in.read(b)) != -1) {
				buf.write(b, 0, n);
			}
			in.close();
		}
		con.disconnect();
		if (code == 404) {
			throw new java.io.IOException("The server does not offer returned forms yet (HTTP 404). Update the web app.");
		}
		if (code >= 400) {
			throw new java.io.IOException("HTTP " + code);
		}
		return buf.toString("UTF-8");
	}
}
