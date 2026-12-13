package org.openhds.mobile.utilities;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.text.DateFormat;
import java.util.Arrays;
import java.util.Date;

import org.json.JSONObject;
import org.openhds.mobile.R;
import org.openhds.mobile.forms.FormServerClient;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.net.Uri;
import android.os.AsyncTask;
import android.os.Build;
import android.preference.PreferenceManager;
import android.provider.Settings;
import android.util.Log;
import android.widget.Toast;

import androidx.core.content.FileProvider;

/**
 * Updates the app from the OpenHDS server (web app: Configuration > Tablet app,
 * GET /api/rest/tablet/info and /api/rest/tablet/apk).
 *
 * The login screen checks at most once an hour; Preferences > App update checks
 * on request. When the server's APK differs from the installed one, the app
 * offers to download it, checks that it is the same app, signed with the same
 * key and newer, then hands it to Android's installer. Updating keeps all the
 * data on the tablet.
 */
public final class AppUpdate {

	private static final String TAG = "AppUpdate";
	private static final String PREFS = "openhds_app_update";
	private static final String KEY_LAST_CHECK = "last_check";
	private static final String KEY_SKIP_SHA = "skip_sha";
	private static final String KEY_OWN_SHA = "own_sha";
	private static final String KEY_OWN_STAMP = "own_stamp";
	private static final long CHECK_EVERY = 60 * 60 * 1000L;

	private AppUpdate() {
	}

	/** What the server offers. */
	public static class Info {
		public boolean available;
		public long size;
		public String version, uploadedAt, sha256;
		/** null when the server's app is not this one */
		public boolean newer;
		public String error;
	}

	private static SharedPreferences prefs(Context c) {
		return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
	}

	static String baseUrl(Context context) {
		String url = PreferenceManager.getDefaultSharedPreferences(context)
				.getString(context.getString(R.string.openhds_server_url_key), "");
		if (url == null || url.trim().length() == 0) {
			url = context.getString(R.string.default_openhdsserver);
		}
		url = url.trim();
		while (url.endsWith("/")) {
			url = url.substring(0, url.length() - 1);
		}
		return url + "/api/rest/tablet";
	}

	public static String installedVersion(Context c) {
		try {
			PackageInfo p = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
			return p.versionName + " (" + p.versionCode + ")";
		} catch (PackageManager.NameNotFoundException e) {
			return "?";
		}
	}

	// ---------------- checking ----------------

	/** Asks the server. Runs on a background thread. */
	public static Info check(Context context) {
		Context c = context.getApplicationContext();
		Info info = new Info();
		try {
			JSONObject o = new JSONObject(get(baseUrl(c) + "/info"));
			info.available = o.optBoolean("available", false);
			info.size = o.optLong("size", 0);
			info.version = o.optString("version", "");
			info.uploadedAt = o.optString("uploadedAt", "");
			info.sha256 = o.optString("sha256", "").toLowerCase(java.util.Locale.US);
			prefs(c).edit().putLong(KEY_LAST_CHECK, System.currentTimeMillis()).commit();
			if (!info.available) {
				return info;
			}
			if (info.sha256.length() > 0) {
				String own = ownSha256(c);
				String skip = prefs(c).getString(KEY_SKIP_SHA, "");
				// Same file as installed, or a file already found not to be newer.
				info.newer = !info.sha256.equals(own) && !info.sha256.equals(skip);
			} else {
				info.newer = true; // no checksum: decided after the download
			}
		} catch (Exception e) {
			Log.w(TAG, "Update check failed", e);
			info.error = e.getMessage();
		}
		return info;
	}

	/** SHA-256 of the installed APK, cached until the app changes. */
	static String ownSha256(Context c) throws Exception {
		PackageInfo p = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
		String stamp = p.lastUpdateTime + ":" + p.versionCode;
		SharedPreferences sp = prefs(c);
		if (stamp.equals(sp.getString(KEY_OWN_STAMP, null))) {
			return sp.getString(KEY_OWN_SHA, "");
		}
		String sha = sha256(new File(c.getPackageCodePath()));
		sp.edit().putString(KEY_OWN_STAMP, stamp).putString(KEY_OWN_SHA, sha).commit();
		return sha;
	}

	static String sha256(File f) throws Exception {
		MessageDigest md = MessageDigest.getInstance("SHA-256");
		InputStream in = new FileInputStream(f);
		try {
			byte[] b = new byte[65536];
			int n;
			while ((n = in.read(b)) != -1) {
				md.update(b, 0, n);
			}
		} finally {
			in.close();
		}
		StringBuilder s = new StringBuilder();
		for (byte x : md.digest()) {
			s.append(String.format("%02x", x));
		}
		return s.toString();
	}

	// ---------------- downloading ----------------

	/** Result of a download: the file to install, or why not. */
	public static class Download {
		public File file;
		public String newVersion;
		public String problem;
		public boolean notNewer;
	}

	public interface Progress {
		void onProgress(int percent);
	}

	/** Downloads and checks the server's APK. Runs on a background thread. */
	public static Download download(Context context, Info info, Progress progress) {
		Context c = context.getApplicationContext();
		Download d = new Download();
		File dir = new File(c.getCacheDir(), "updates");
		dir.mkdirs();
		File apk = new File(dir, "openhds-update.apk");
		try {
			HttpURLConnection con = (HttpURLConnection) new URL(baseUrl(c) + "/apk").openConnection();
			con.setConnectTimeout(20000);
			con.setReadTimeout(60000);
			int code = con.getResponseCode();
			if (code != 200) {
				con.disconnect();
				throw new IOException("HTTP " + code);
			}
			long total = con.getContentLength() > 0 ? con.getContentLength() : info.size;
			InputStream in = con.getInputStream();
			OutputStream out = new FileOutputStream(apk);
			try {
				byte[] b = new byte[65536];
				long done = 0;
				int n, last = -1;
				while ((n = in.read(b)) != -1) {
					out.write(b, 0, n);
					done += n;
					int pct = total > 0 ? (int) (done * 100 / total) : 0;
					if (progress != null && pct != last) {
						progress.onProgress(pct);
						last = pct;
					}
				}
			} finally {
				out.close();
				in.close();
				con.disconnect();
			}
			if (info.sha256 != null && info.sha256.length() > 0 && !info.sha256.equals(sha256(apk))) {
				d.problem = c.getString(R.string.update_bad_download);
				return d;
			}
			PackageManager pm = c.getPackageManager();
			PackageInfo mine = pm.getPackageInfo(c.getPackageName(), signatureFlag());
			PackageInfo theirs = pm.getPackageArchiveInfo(apk.getAbsolutePath(), signatureFlag());
			if (theirs == null || !c.getPackageName().equals(theirs.packageName)) {
				d.problem = c.getString(R.string.update_not_openhds);
				return d;
			}
			d.newVersion = theirs.versionName + " (" + theirs.versionCode + ")";
			if (theirs.versionCode <= mine.versionCode) {
				d.notNewer = true;
				if (info.sha256 != null) {
					prefs(c).edit().putString(KEY_SKIP_SHA, info.sha256).commit();
				}
				return d;
			}
			Boolean same = sameSigner(mine, theirs);
			if (same != null && !same) {
				d.problem = c.getString(R.string.update_other_key);
				return d;
			}
			d.file = apk;
		} catch (Exception e) {
			Log.w(TAG, "Update download failed", e);
			d.problem = c.getString(R.string.update_download_failed, String.valueOf(e.getMessage()));
		}
		return d;
	}

	@SuppressWarnings("deprecation")
	private static int signatureFlag() {
		return Build.VERSION.SDK_INT >= 28 ? PackageManager.GET_SIGNING_CERTIFICATES : PackageManager.GET_SIGNATURES;
	}

	/** True/false when both signers are known, null when Android does not say. */
	@SuppressWarnings("deprecation")
	private static Boolean sameSigner(PackageInfo a, PackageInfo b) {
		Signature[] sa, sb;
		if (Build.VERSION.SDK_INT >= 28) {
			sa = a.signingInfo == null ? null : a.signingInfo.getApkContentsSigners();
			sb = b.signingInfo == null ? null : b.signingInfo.getApkContentsSigners();
		} else {
			sa = a.signatures;
			sb = b.signatures;
		}
		if (sa == null || sb == null || sa.length == 0 || sb.length == 0) {
			return null;
		}
		return Arrays.equals(sa, sb);
	}

	// ---------------- installing ----------------

	/** Hands the APK to Android's installer, after asking for "Install unknown apps" if needed. */
	public static void install(Activity a, File apk) {
		if (Build.VERSION.SDK_INT >= 26 && !a.getPackageManager().canRequestPackageInstalls()) {
			Toast.makeText(a, R.string.update_allow_install, Toast.LENGTH_LONG).show();
			a.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
					Uri.parse("package:" + a.getPackageName())));
			return;
		}
		Intent i = new Intent(Intent.ACTION_VIEW);
		Uri uri;
		if (Build.VERSION.SDK_INT >= 24) {
			uri = FileProvider.getUriForFile(a, a.getPackageName() + ".fileprovider", apk);
			i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
		} else {
			apk.setReadable(true, false);
			apk.getParentFile().setExecutable(true, false);
			a.getCacheDir().setExecutable(true, false);
			uri = Uri.fromFile(apk);
		}
		i.setDataAndType(uri, "application/vnd.android.package-archive");
		i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
		a.startActivity(i);
	}

	// ---------------- screens ----------------

	/** On the login screen: checks at most once an hour and offers a newer app. */
	public static void checkQuietly(final Activity a) {
		if (System.currentTimeMillis() - prefs(a).getLong(KEY_LAST_CHECK, 0) < CHECK_EVERY) {
			return;
		}
		new CheckTask(a, false).execute();
	}

	/** From Preferences: always checks and says what it found. */
	public static void checkNow(Activity a) {
		new CheckTask(a, true).execute();
	}

	private static class CheckTask extends AsyncTask<Void, Void, Info> {
		private final Activity a;
		private final boolean manual;
		private ProgressDialog progress;

		CheckTask(Activity a, boolean manual) {
			this.a = a;
			this.manual = manual;
		}

		@Override
		protected void onPreExecute() {
			if (manual) {
				progress = ProgressDialog.show(a, null, a.getString(R.string.update_checking), true, false);
			}
		}

		@Override
		protected Info doInBackground(Void... v) {
			Info i = check(a);
			i.newer = i.newer && i.error == null;
			if (i.newer) {
				pendingForms = FormServerClient.countPending(a);
			}
			return i;
		}

		private int pendingForms;

		@Override
		protected void onPostExecute(Info info) {
			if (progress != null) {
				progress.dismiss();
			}
			if (a.isFinishing()) {
				return;
			}
			if (info.newer) {
				offer(a, info, pendingForms);
			} else if (manual) {
				String msg = info.error != null ? a.getString(R.string.update_check_failed, info.error)
						: !info.available ? a.getString(R.string.update_none_on_server)
								: a.getString(R.string.update_up_to_date, installedVersion(a));
				new AlertDialog.Builder(a).setTitle(R.string.update_title).setMessage(msg)
						.setPositiveButton(android.R.string.ok, null).show();
			}
		}
	}

	static void offer(final Activity a, final Info info, int pendingForms) {
		StringBuilder msg = new StringBuilder();
		msg.append(a.getString(R.string.update_available,
				info.version == null || info.version.length() == 0 ? "?" : info.version,
				info.uploadedAt == null ? "" : info.uploadedAt, installedVersion(a),
				String.format(java.util.Locale.US, "%.1f", info.size / 1048576.0)));
		if (pendingForms > 0) {
			msg.append("\n\n").append(a.getString(R.string.update_unsent, pendingForms));
		}
		new AlertDialog.Builder(a).setTitle(R.string.update_title).setMessage(msg.toString())
				.setPositiveButton(R.string.update_now, new DialogInterface.OnClickListener() {
					public void onClick(DialogInterface d, int w) {
						new DownloadTask(a, info).execute();
					}
				}).setNegativeButton(R.string.update_later, null).show();
	}

	private static class DownloadTask extends AsyncTask<Void, Integer, Download> {
		private final Activity a;
		private final Info info;
		private ProgressDialog progress;

		DownloadTask(Activity a, Info info) {
			this.a = a;
			this.info = info;
		}

		@Override
		protected void onPreExecute() {
			progress = new ProgressDialog(a);
			progress.setMessage(a.getString(R.string.update_downloading));
			progress.setProgressStyle(ProgressDialog.STYLE_HORIZONTAL);
			progress.setMax(100);
			progress.setCancelable(false);
			progress.show();
		}

		@Override
		protected Download doInBackground(Void... v) {
			return download(a, info, new Progress() {
				public void onProgress(int percent) {
					publishProgress(percent);
				}
			});
		}

		@Override
		protected void onProgressUpdate(Integer... p) {
			progress.setProgress(p[0]);
		}

		@Override
		protected void onPostExecute(final Download d) {
			progress.dismiss();
			if (a.isFinishing()) {
				return;
			}
			if (d.file != null) {
				install(a, d.file);
				return;
			}
			String msg = d.notNewer ? a.getString(R.string.update_not_newer, d.newVersion, installedVersion(a)) : d.problem;
			new AlertDialog.Builder(a).setTitle(R.string.update_title).setMessage(msg)
					.setPositiveButton(android.R.string.ok, null).show();
		}
	}

	private static String get(String url) throws Exception {
		HttpURLConnection con = (HttpURLConnection) new URL(url).openConnection();
		con.setConnectTimeout(15000);
		con.setReadTimeout(30000);
		con.setRequestProperty("Accept", "application/json");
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
			throw new IOException("The server has no Tablet app page yet (HTTP 404). Update the web app.");
		}
		if (code >= 400) {
			throw new IOException("HTTP " + code);
		}
		return buf.toString("UTF-8");
	}

	/** For the Preferences summary. */
	public static String lastCheckText(Context c) {
		long t = prefs(c).getLong(KEY_LAST_CHECK, 0);
		return t == 0 ? null : DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(new Date(t));
	}
}
