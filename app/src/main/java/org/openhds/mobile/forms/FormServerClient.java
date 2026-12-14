package org.openhds.mobile.forms;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.apache.http.HttpResponse;
import org.apache.http.auth.AuthScope;
import org.apache.http.auth.UsernamePasswordCredentials;
import org.apache.http.client.methods.HttpGet;
import org.apache.http.client.methods.HttpHead;
import org.apache.http.client.methods.HttpPost;
import org.apache.http.entity.ByteArrayEntity;
import org.apache.http.impl.client.DefaultHttpClient;
import org.apache.http.params.BasicHttpParams;
import org.apache.http.params.HttpConnectionParams;
import org.apache.http.params.HttpParams;
import org.apache.http.util.EntityUtils;
import org.openhds.mobile.InstanceProviderAPI;
import org.openhds.mobile.InstanceProviderAPI.InstanceColumns;
import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserFactory;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.util.Log;

/**
 * Talks the OpenRosa protocol (what ODK Collect used) to the form server:
 * ODK Aggregate, ODK Central, or anything that accepts OpenRosa submissions.
 * Submitted forms end up in that server's database (MySQL for Aggregate),
 * exactly as when ODK Collect sent them.
 */
public class FormServerClient {

	private static final String TAG = "FormServerClient";

	public static class Result {
		public int ok;
		public int failed;
		public final List<String> errors = new ArrayList<String>();
	}

	private final String baseUrl;
	private final DefaultHttpClient client;

	/**
	 * @param baseUrl server URL, e.g. http://host:8080/ODKAggregate, or an ODK Central
	 *                project URL (…/v1/key/TOKEN/projects/1)
	 */
	public FormServerClient(String baseUrl, String username, String password) {
		String b = baseUrl.trim();
		while (b.endsWith("/")) {
			b = b.substring(0, b.length() - 1);
		}
		if (b.endsWith("/submission")) {
			b = b.substring(0, b.length() - "/submission".length());
		}
		this.baseUrl = b;
		HttpParams params = new BasicHttpParams();
		HttpConnectionParams.setConnectionTimeout(params, 30000);
		HttpConnectionParams.setSoTimeout(params, 120000);
		client = new DefaultHttpClient(params);
		if (username != null && username.length() > 0) {
			// DefaultHttpClient answers both Basic and Digest challenges (Aggregate uses Digest).
			client.getCredentialsProvider().setCredentials(AuthScope.ANY,
					new UsernamePasswordCredentials(username, password == null ? "" : password));
		}
	}

	private static void openRosaHeaders(org.apache.http.HttpRequest r) {
		r.setHeader("X-OpenRosa-Version", "1.0");
		r.setHeader("Accept-Language", "en");
	}

	/**
	 * A client for the form server set in Preferences, or null when no URL is
	 * set. Without a username in Preferences, the given login is used.
	 */
	public static FormServerClient fromPreferences(Context context, String fallbackUser, String fallbackPassword) {
		android.content.SharedPreferences prefs = android.preference.PreferenceManager.getDefaultSharedPreferences(context);
		String url = prefs.getString(context.getString(org.openhds.mobile.R.string.form_server_url_key), "");
		if (url == null || url.trim().length() == 0) {
			return null;
		}
		String user = prefs.getString(context.getString(org.openhds.mobile.R.string.form_server_username_key), "");
		String pass = prefs.getString(context.getString(org.openhds.mobile.R.string.form_server_password_key), "");
		if (user == null || user.trim().length() == 0) {
			user = fallbackUser;
			pass = fallbackPassword;
		}
		return new FormServerClient(url, user, pass);
	}

	/** A client for the form server set in Preferences, or null when none is set. */
	public static FormServerClient fromPreferences(Context context) {
		android.content.SharedPreferences prefs = android.preference.PreferenceManager.getDefaultSharedPreferences(context);
		String url = prefs.getString(context.getString(org.openhds.mobile.R.string.form_server_url_key), "");
		if (url == null || url.trim().length() == 0) {
			return null;
		}
		return new FormServerClient(url,
				prefs.getString(context.getString(org.openhds.mobile.R.string.form_server_username_key), ""),
				prefs.getString(context.getString(org.openhds.mobile.R.string.form_server_password_key), ""));
	}

	// ---------------- upload ----------------

	/** Sends every finished (or previously failed) form. */
	public Result uploadFinished(Context context) {
		return upload(context, null);
	}

	/**
	 * Sends the given instances (by row id), or with {@code ids} null every
	 * finished or previously failed one. Drafts are never sent.
	 */
	public Result upload(Context context, long[] ids) {
		return upload(context, ids, 0);
	}

	/**
	 * Like {@link #uploadFinished(Context)}, but leaves forms finished less than
	 * {@code settleMs} ago: the screen that opened a form still reads it as
	 * "complete" to update the tablet's database just after it is saved.
	 */
	public Result uploadFinishedSettled(Context context, long settleMs) {
		return upload(context, null, settleMs);
	}

	private Result upload(Context context, long[] ids, long settleMs) {
		// One send at a time, so automatic sending and a Send button never
		// send the same form twice.
		synchronized (UPLOAD_LOCK) {
			return uploadLocked(context, ids, settleMs);
		}
	}

	private static final Object UPLOAD_LOCK = new Object();

	private Result uploadLocked(Context context, long[] ids, long settleMs) {
		Result result = new Result();
		ContentResolver resolver = context.getContentResolver();
		String where;
		String[] args;
		if (ids == null) {
			where = InstanceColumns.STATUS + "=? OR " + InstanceColumns.STATUS + "=?";
			args = new String[] { InstanceProviderAPI.STATUS_COMPLETE, InstanceProviderAPI.STATUS_SUBMISSION_FAILED };
			if (settleMs > 0) {
				where = "(" + where + ") AND (" + InstanceColumns.LAST_STATUS_CHANGE_DATE + " IS NULL OR "
						+ InstanceColumns.LAST_STATUS_CHANGE_DATE + "<=?)";
				args = new String[] { args[0], args[1], String.valueOf(System.currentTimeMillis() - settleMs) };
			}
		} else {
			if (ids.length == 0) {
				return result;
			}
			StringBuilder in = new StringBuilder();
			for (long id : ids) {
				in.append(in.length() == 0 ? "" : ",").append(id);
			}
			where = InstanceColumns._ID + " IN (" + in + ") AND " + InstanceColumns.STATUS + " NOT IN (?,?)";
			args = new String[] { InstanceProviderAPI.STATUS_INCOMPLETE, InstanceProviderAPI.STATUS_RETURNED };
		}
		Cursor c = resolver.query(InstanceColumns.CONTENT_URI, new String[] { InstanceColumns._ID,
				InstanceColumns.INSTANCE_FILE_PATH, InstanceColumns.DISPLAY_NAME, FormsDatabaseHelper.INSTANCE_XML,
				FormsDatabaseHelper.RETURNED_ID }, where, args, InstanceColumns._ID);
		if (c == null) {
			return result;
		}
		try {
			while (c.moveToNext()) {
				long id = c.getLong(0);
				String path = c.getString(1);
				String name = c.getString(2);
				String xml = c.getString(3);
				Uri uri = ContentUris.withAppendedId(InstanceColumns.CONTENT_URI, id);
				ContentValues v = new ContentValues();
				try {
					byte[] body = xml != null ? xml.getBytes("UTF-8") : readFile(new File(path));
					submit(new File(path).getName(), body, attachments(path, body));
					v.put(InstanceColumns.STATUS, InstanceProviderAPI.STATUS_SUBMITTED);
					v.put(FormsDatabaseHelper.SUBMITTED_DATE, System.currentTimeMillis());
					v.putNull(FormsDatabaseHelper.LAST_ERROR);
					result.ok++;
					if (!c.isNull(4)) {
						ReturnedForms.notifyResubmitted(context, c.getLong(4), new String(body, "UTF-8"));
					}
				} catch (Exception e) {
					Log.e(TAG, "Upload failed for " + name, e);
					v.put(InstanceColumns.STATUS, InstanceProviderAPI.STATUS_SUBMISSION_FAILED);
					v.put(FormsDatabaseHelper.LAST_ERROR, e.getMessage());
					result.failed++;
					result.errors.add(name + ": " + e.getMessage());
				}
				resolver.update(uri, v, null, null);
			}
		} finally {
			c.close();
		}
		return result;
	}

	/** Photos and signatures saved next to the form that its answers name (ODK sends them with the XML). */
	static java.util.List<File> attachments(String instancePath, byte[] xml) throws IOException {
		java.util.List<File> out = new java.util.ArrayList<File>();
		if (instancePath == null) {
			return out;
		}
		File inst = new File(instancePath);
		File[] files = inst.getParentFile() == null ? null : inst.getParentFile().listFiles();
		if (files == null) {
			return out;
		}
		String text = new String(xml, "UTF-8");
		for (File f : files) {
			if (f.isFile() && !f.getName().endsWith(".xml") && text.contains(">" + f.getName() + "<")) {
				out.add(f);
			}
		}
		return out;
	}

	static String mediaType(String name) {
		String n = name.toLowerCase(java.util.Locale.US);
		if (n.endsWith(".png")) {
			return "image/png";
		}
		if (n.endsWith(".jpg") || n.endsWith(".jpeg")) {
			return "image/jpeg";
		}
		return "application/octet-stream";
	}

	private void submit(String fileName, byte[] xml, java.util.List<File> attachments) throws IOException {
		String url = baseUrl + "/submission";
		// A HEAD first lets the server issue its auth challenge, as ODK Collect does.
		HttpHead head = new HttpHead(url);
		openRosaHeaders(head);
		HttpResponse hr = client.execute(head);
		consume(hr);
		int hs = hr.getStatusLine().getStatusCode();
		if (hs == 401 || hs == 403) {
			throw new IOException("The form server refused the username/password (HTTP " + hs + ")");
		}

		String boundary = "----OpenHDS" + UUID.randomUUID().toString().replace("-", "");
		ByteArrayOutputStream body = new ByteArrayOutputStream();
		String head1 = "--" + boundary + "\r\n"
				+ "Content-Disposition: form-data; name=\"xml_submission_file\"; filename=\"" + fileName + "\"\r\n"
				+ "Content-Type: text/xml; charset=utf-8\r\n\r\n";
		body.write(head1.getBytes("UTF-8"));
		body.write(xml);
		for (File f : attachments) {
			String type = mediaType(f.getName());
			body.write(("\r\n--" + boundary + "\r\nContent-Disposition: form-data; name=\"" + f.getName()
					+ "\"; filename=\"" + f.getName() + "\"\r\nContent-Type: " + type + "\r\n\r\n").getBytes("UTF-8"));
			body.write(readFile(f));
		}
		body.write(("\r\n--" + boundary + "--\r\n").getBytes("UTF-8"));

		HttpPost post = new HttpPost(url);
		openRosaHeaders(post);
		ByteArrayEntity entity = new ByteArrayEntity(body.toByteArray());
		entity.setContentType("multipart/form-data; boundary=" + boundary);
		post.setEntity(entity);
		HttpResponse resp = client.execute(post);
		int status = resp.getStatusLine().getStatusCode();
		String text = resp.getEntity() == null ? "" : EntityUtils.toString(resp.getEntity());
		if (status == 201 || status == 202) {
			return;
		}
		if (status == 409 && text.toLowerCase().contains("already")) {
			return; // duplicate: the server already has this submission
		}
		throw new IOException("HTTP " + status + " " + resp.getStatusLine().getReasonPhrase()
				+ (text.length() > 0 ? ": " + shorten(text) : ""));
	}

	// ---------------- form download ----------------

	/** Downloads every form on the server's form list and installs it. */
	public Result downloadForms(Context context) {
		return downloadForms(context, null);
	}

	/**
	 * Downloads blank forms from the server's form list and installs them.
	 * With {@code onlyPrefix}, downloads just the forms whose ID starts with it
	 * (used to fetch a missing extra form on demand).
	 */
	public Result downloadForms(Context context, String onlyPrefix) {
		Result result = new Result();
		List<String[]> forms;
		try {
			forms = listForms();
		} catch (Exception e) {
			Log.e(TAG, "Form list failed", e);
			result.failed++;
			result.errors.add(e.getMessage());
			return result;
		}
		List<String[]> wanted = new ArrayList<String[]>();
		for (String[] f : forms) {
			if (onlyPrefix == null || f[0].toLowerCase(java.util.Locale.US)
					.startsWith(onlyPrefix.toLowerCase(java.util.Locale.US))) {
				wanted.add(f);
			}
		}
		return download(context, wanted);
	}

	/** The server's form list: [formID, downloadUrl, name, version] for each blank form. */
	public List<String[]> listForms() throws Exception {
		HttpGet get = new HttpGet(baseUrl + "/formList");
		openRosaHeaders(get);
		HttpResponse resp = client.execute(get);
		int status = resp.getStatusLine().getStatusCode();
		String xml = resp.getEntity() == null ? "" : EntityUtils.toString(resp.getEntity());
		if (status == 401 || status == 403) {
			throw new IOException("The form server refused the username/password (HTTP " + status + ")");
		}
		if (status != 200) {
			throw new IOException("HTTP " + status + " getting the form list");
		}
		return parseFormList(xml);
	}

	/** Downloads and installs the given forms (entries from {@link #listForms()}). */
	public Result download(Context context, List<String[]> forms) {
		Result result = new Result();
		FormStorage.init(context);
		for (String[] f : forms) {
			String formId = f[0];
			String url = f[1];
			try {
				HttpGet dl = new HttpGet(url);
				openRosaHeaders(dl);
				HttpResponse r = client.execute(dl);
				if (r.getStatusLine().getStatusCode() != 200) {
					consume(r);
					throw new IOException("HTTP " + r.getStatusLine().getStatusCode());
				}
				File target = new File(FormStorage.importDir(), safeName(formId) + ".xml");
				InputStream in = r.getEntity().getContent();
				OutputStream out = new FileOutputStream(target);
				try {
					byte[] buf = new byte[8192];
					int n;
					while ((n = in.read(buf)) != -1) {
						out.write(buf, 0, n);
					}
				} finally {
					out.close();
					in.close();
				}
				result.ok++;
			} catch (Exception e) {
				result.failed++;
				result.errors.add(formId + ": " + e.getMessage());
			}
		}
		try {
			FormInstaller.installAll(context);
		} catch (Exception e) {
			result.errors.add(e.getMessage());
		}
		return result;
	}

	/** Returns [formID, downloadUrl, name, version] entries from an OpenRosa xforms list. */
	static List<String[]> parseFormList(String xml) throws Exception {
		List<String[]> list = new ArrayList<String[]>();
		XmlPullParser p = XmlPullParserFactory.newInstance().newPullParser();
		p.setInput(new StringReader(xml));
		String formId = null;
		String url = null;
		String name = null;
		String version = null;
		String tag = null;
		for (int e = p.getEventType(); e != XmlPullParser.END_DOCUMENT; e = p.next()) {
			if (e == XmlPullParser.START_TAG) {
				tag = p.getName();
				if ("xform".equals(tag)) {
					formId = null;
					url = null;
					name = null;
					version = null;
				}
			} else if (e == XmlPullParser.TEXT && tag != null) {
				if ("formID".equals(tag)) {
					formId = p.getText().trim();
				} else if ("downloadUrl".equals(tag)) {
					url = p.getText().trim();
				} else if ("name".equals(tag)) {
					name = p.getText().trim();
				} else if ("version".equals(tag)) {
					version = p.getText().trim();
				}
			} else if (e == XmlPullParser.END_TAG) {
				if ("xform".equals(p.getName()) && formId != null && url != null) {
					list.add(new String[] { formId, url, name == null || name.length() == 0 ? formId : name, version });
				}
				tag = null;
			}
		}
		return list;
	}

	private static String safeName(String s) {
		return s.replaceAll("[^A-Za-z0-9_.-]", "_");
	}

	private static void consume(HttpResponse r) {
		try {
			if (r.getEntity() != null) {
				r.getEntity().consumeContent();
			}
		} catch (IOException ignored) {
		}
	}

	private static String shorten(String s) {
		s = s.replaceAll("<[^>]+>", " ").replaceAll("\\s+", " ").trim();
		return s.length() > 200 ? s.substring(0, 200) + "…" : s;
	}

	private static byte[] readFile(File f) throws IOException {
		FileInputStream in = new FileInputStream(f);
		try {
			return FormInstaller.readAll(in);
		} finally {
			in.close();
		}
	}

	/** Number of finished forms waiting to be sent. */
	public static int countPending(Context context) {
		Cursor c = context.getContentResolver().query(InstanceColumns.CONTENT_URI, new String[] { InstanceColumns._ID },
				InstanceColumns.STATUS + "=? OR " + InstanceColumns.STATUS + "=?",
				new String[] { InstanceProviderAPI.STATUS_COMPLETE, InstanceProviderAPI.STATUS_SUBMISSION_FAILED }, null);
		if (c == null) {
			return 0;
		}
		try {
			return c.getCount();
		} finally {
			c.close();
		}
	}
}
