package org.openhds.mobile.activity;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

import org.json.JSONArray;
import org.json.JSONObject;
import org.openhds.mobile.InstanceProviderAPI;
import org.openhds.mobile.InstanceProviderAPI.InstanceColumns;
import org.openhds.mobile.R;
import org.openhds.mobile.forms.FormEntryActivity;
import org.openhds.mobile.forms.FormServerClient;
import org.openhds.mobile.forms.FormStorage;
import org.openhds.mobile.forms.FormsDatabaseHelper;
import org.openhds.mobile.utilities.LayoutUtils;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.AsyncTask;
import android.os.Bundle;
import android.preference.PreferenceManager;
import android.util.Log;
import android.util.TypedValue;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * Supervisor back-check visits. "Get back-checks" downloads the houses the web app sampled
 * (GET /api/rest/fieldwork/backchecks/tablet, blind: no answers), the supervisor opens one,
 * fills the backcheck_visit form by asking the household, and sends it to the form server.
 */
public class BackcheckActivity extends Activity {

	private static final String TAG = "Backchecks";
	public static final String EXTRA_SUPERVISOR = "supervisor";
	private static final String PREF_LIST = "backcheck_list";
	public static final String FORM_ID = "backcheck_visit";

	private String supervisor;
	private LinearLayout listBox;
	private Button sendButton;

	public static Intent intent(Context c, String supervisor) {
		return new Intent(c, BackcheckActivity.class).putExtra(EXTRA_SUPERVISOR, supervisor);
	}

	@Override
	protected void attachBaseContext(Context base) {
		super.attachBaseContext(org.openhds.mobile.utilities.Translations.wrap(base));
	}

	@Override
	protected void onCreate(Bundle state) {
		super.onCreate(state);
		supervisor = getIntent().getStringExtra(EXTRA_SUPERVISOR);
		setTitle(R.string.bc_title);
		if (getActionBar() != null) {
			getActionBar().setDisplayHomeAsUpEnabled(true);
		}
		ScrollView scroll = new ScrollView(this);
		scroll.setBackgroundResource(R.color.ohds_background);
		LinearLayout root = new LinearLayout(this);
		root.setOrientation(LinearLayout.VERTICAL);
		root.setPadding(dp(16), dp(16), dp(16), dp(16));
		scroll.addView(root);
		LinearLayout top = card(root, getString(R.string.bc_title), getString(R.string.bc_help));
		Button get = button(top, getString(R.string.bc_get), R.drawable.ic_download);
		get.setOnClickListener(new View.OnClickListener() {
			public void onClick(View v) {
				new FetchTask().execute();
			}
		});
		sendButton = button(top, getString(R.string.bc_send), R.drawable.ic_upload);
		sendButton.setOnClickListener(new View.OnClickListener() {
			public void onClick(View v) {
				new SendTask().execute();
			}
		});
		listBox = new LinearLayout(this);
		listBox.setOrientation(LinearLayout.VERTICAL);
		root.addView(listBox);
		setContentView(scroll);
	}

	@Override
	protected void onResume() {
		super.onResume();
		reload();
	}

	@Override
	public boolean onOptionsItemSelected(MenuItem item) {
		if (item.getItemId() == android.R.id.home) {
			finish();
			return true;
		}
		return super.onOptionsItemSelected(item);
	}

	private void reload() {
		listBox.removeAllViews();
		sendButton.setVisibility(readyIds().length > 0 ? View.VISIBLE : View.GONE);
		JSONArray list;
		try {
			list = new JSONArray(PreferenceManager.getDefaultSharedPreferences(this).getString(PREF_LIST, "[]"));
		} catch (Exception e) {
			list = new JSONArray();
		}
		if (list.length() == 0) {
			TextView t = new TextView(this);
			t.setText(R.string.bc_none);
			t.setTextColor(getResources().getColor(R.color.ohds_text_secondary));
			t.setPadding(dp(4), dp(8), dp(4), dp(8));
			listBox.addView(t);
			return;
		}
		for (int i = 0; i < list.length(); i++) {
			final JSONObject o = list.optJSONObject(i);
			if (o == null) {
				continue;
			}
			String state = instanceStatus(o.optLong("id"));
			int stateText = state == null ? R.string.bc_state_todo
					: InstanceProviderAPI.STATUS_INCOMPLETE.equals(state) ? R.string.bc_state_draft
							: InstanceProviderAPI.STATUS_SUBMITTED.equals(state) ? R.string.bc_state_sent
									: R.string.bc_state_ready;
			LinearLayout row = card(listBox, o.optString("locationName") + "  (" + o.optString("locationId") + ")",
					getString(R.string.bc_row, o.optString("village"), o.optString("fieldWorker"),
							org.openhds.mobile.utilities.EthiopianCalendar.display(this, o.optString("dueDate")),
							getString(stateText)));
			row.setClickable(true);
			row.setOnClickListener(new View.OnClickListener() {
				public void onClick(View v) {
					open(o);
				}
			});
		}
	}

	/** Status of the back-check form saved on this tablet for this back-check, or null. */
	private String instanceStatus(long backcheckId) {
		Cursor c = getContentResolver().query(InstanceColumns.CONTENT_URI, new String[] { InstanceColumns.STATUS },
				InstanceColumns.JR_FORM_ID + "=? AND " + InstanceColumns.DISPLAY_SUBTEXT + "=?",
				new String[] { FORM_ID, "backcheck:" + backcheckId }, InstanceColumns._ID + " DESC");
		if (c == null) {
			return null;
		}
		try {
			return c.moveToFirst() ? c.getString(0) : null;
		} finally {
			c.close();
		}
	}

	private long[] readyIds() {
		Cursor c = getContentResolver().query(InstanceColumns.CONTENT_URI, new String[] { InstanceColumns._ID },
				InstanceColumns.JR_FORM_ID + "=? AND " + InstanceColumns.STATUS + " IN (?,?)",
				new String[] { FORM_ID, InstanceProviderAPI.STATUS_COMPLETE, InstanceProviderAPI.STATUS_SUBMISSION_FAILED },
				null);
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

	/** Opens the back-check form for this house, creating it (prefilled) the first time. */
	private void open(final JSONObject o) {
		final long id = o.optLong("id");
		Cursor c = getContentResolver().query(InstanceColumns.CONTENT_URI, new String[] { InstanceColumns._ID },
				InstanceColumns.JR_FORM_ID + "=? AND " + InstanceColumns.DISPLAY_SUBTEXT + "=?",
				new String[] { FORM_ID, "backcheck:" + id }, InstanceColumns._ID + " DESC");
		long existing = -1;
		if (c != null) {
			if (c.moveToFirst()) {
				existing = c.getLong(0);
			}
			c.close();
		}
		Uri uri;
		if (existing >= 0) {
			uri = ContentUris.withAppendedId(InstanceColumns.CONTENT_URI, existing);
		} else {
			if (!formInstalled()) {
				new AlertDialog.Builder(this).setMessage(R.string.bc_form_missing)
						.setPositiveButton(android.R.string.ok, null).show();
				return;
			}
			String today = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
			String xml = "<backcheck_visit id=\"backcheck_visit\"><start/><end/><deviceid/><backcheckId>" + id
					+ "</backcheckId><locationId>" + esc(o.optString("locationId")) + "</locationId><supervisorId>"
					+ esc(supervisor == null ? "" : supervisor) + "</supervisorId><visitDate>" + today
					+ "</visitDate><headName/><residentCount/><births_since_last_round/><deaths_since_last_round/>"
					+ "<outmigrations_since_last_round/><inmigrations_since_last_round/><notes/><processedByMirth/>"
					+ "<meta><instanceID/></meta></backcheck_visit>";
			try {
				FormStorage.init(this);
				String name = FORM_ID + "_" + id + "_" + System.currentTimeMillis();
				File dir = new File(FormStorage.instancesDir(), name);
				dir.mkdirs();
				File f = new File(dir, name + ".xml");
				OutputStream out = new java.io.FileOutputStream(f);
				out.write(xml.getBytes("UTF-8"));
				out.close();
				ContentValues v = new ContentValues();
				v.put(InstanceColumns.DISPLAY_NAME, getString(R.string.bc_instance_name, o.optString("locationName")));
				v.put(InstanceColumns.DISPLAY_SUBTEXT, "backcheck:" + id);
				v.put(InstanceColumns.JR_FORM_ID, FORM_ID);
				v.put(InstanceColumns.INSTANCE_FILE_PATH, f.getAbsolutePath());
				v.put(InstanceColumns.STATUS, InstanceProviderAPI.STATUS_INCOMPLETE);
				v.put(InstanceColumns.LAST_STATUS_CHANGE_DATE, System.currentTimeMillis());
				uri = getContentResolver().insert(InstanceColumns.CONTENT_URI, v);
			} catch (Exception e) {
				Log.e(TAG, "Could not create the back-check form", e);
				return;
			}
			new Thread(new Runnable() {
				public void run() {
					try {
						httpPost(base() + "/api/rest/fieldwork/backchecks/" + id + "/started?supervisor="
								+ URLEncoder.encode(supervisor == null ? "" : supervisor, "UTF-8"));
					} catch (Exception e) {
						Log.w(TAG, "Could not mark back-check " + id + " started", e);
					}
				}
			}).start();
		}
		startActivity(new Intent(Intent.ACTION_EDIT, uri, this, FormEntryActivity.class));
	}

	private boolean formInstalled() {
		Cursor c = getContentResolver().query(org.openhds.mobile.FormsProviderAPI.FormsColumns.CONTENT_URI,
				new String[] { org.openhds.mobile.FormsProviderAPI.FormsColumns._ID },
				org.openhds.mobile.FormsProviderAPI.FormsColumns.JR_FORM_ID + "=?", new String[] { FORM_ID }, null);
		if (c == null) {
			return false;
		}
		try {
			return c.getCount() > 0;
		} finally {
			c.close();
		}
	}

	private static String esc(String s) {
		return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
	}

	private class FetchTask extends AsyncTask<Void, Void, String> {
		private ProgressDialog progress;
		private int count;

		@Override
		protected void onPreExecute() {
			progress = ProgressDialog.show(BackcheckActivity.this, null, getString(R.string.bc_getting), true, false);
		}

		@Override
		protected String doInBackground(Void... v) {
			try {
				String json = httpGet(base() + "/api/rest/fieldwork/backchecks/tablet?supervisor="
						+ URLEncoder.encode(supervisor == null ? "" : supervisor, "UTF-8"));
				JSONArray list = new JSONArray(json);
				count = list.length();
				PreferenceManager.getDefaultSharedPreferences(BackcheckActivity.this).edit()
						.putString(PREF_LIST, list.toString()).apply();
				return null;
			} catch (Exception e) {
				Log.e(TAG, "Could not get back-checks", e);
				return e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
			}
		}

		@Override
		protected void onPostExecute(String error) {
			progress.dismiss();
			reload();
			if (!isFinishing()) {
				new AlertDialog.Builder(BackcheckActivity.this)
						.setMessage(error != null ? getString(R.string.bc_failed, error) : getString(R.string.bc_got, count))
						.setPositiveButton(android.R.string.ok, null).show();
			}
		}
	}

	private class SendTask extends AsyncTask<Void, Void, FormServerClient.Result> {
		private ProgressDialog progress;

		@Override
		protected void onPreExecute() {
			progress = ProgressDialog.show(BackcheckActivity.this, null, getString(R.string.returned_sending), true, false);
		}

		@Override
		protected FormServerClient.Result doInBackground(Void... v) {
			return FormServerClient.fromPreferences(BackcheckActivity.this).upload(BackcheckActivity.this, readyIds());
		}

		@Override
		protected void onPostExecute(FormServerClient.Result r) {
			progress.dismiss();
			reload();
			StringBuilder msg = new StringBuilder(getString(R.string.returned_sent_result, r.ok, r.failed));
			for (String e : r.errors) {
				msg.append("\n").append(e);
			}
			if (!isFinishing()) {
				new AlertDialog.Builder(BackcheckActivity.this).setMessage(msg.toString())
						.setPositiveButton(android.R.string.ok, null).show();
			}
		}
	}

	private String base() {
		String url = PreferenceManager.getDefaultSharedPreferences(this)
				.getString(getString(R.string.openhds_server_url_key), "");
		if (url == null || url.trim().length() == 0) {
			url = getString(R.string.default_openhdsserver);
		}
		url = url.trim();
		while (url.endsWith("/")) {
			url = url.substring(0, url.length() - 1);
		}
		return url;
	}

	private static String httpGet(String url) throws Exception {
		HttpURLConnection con = (HttpURLConnection) new URL(url).openConnection();
		con.setConnectTimeout(20000);
		con.setReadTimeout(60000);
		con.setRequestProperty("Accept", "application/json");
		return read(con);
	}

	private static String httpPost(String url) throws Exception {
		HttpURLConnection con = (HttpURLConnection) new URL(url).openConnection();
		con.setConnectTimeout(20000);
		con.setReadTimeout(60000);
		con.setRequestMethod("POST");
		con.setDoOutput(true);
		OutputStream out = con.getOutputStream();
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
			throw new java.io.IOException("The server does not offer back-checks yet (HTTP 404). Update the web app.");
		}
		if (code >= 400) {
			throw new java.io.IOException("HTTP " + code);
		}
		return buf.toString("UTF-8");
	}

	private LinearLayout card(LinearLayout root, String title, String help) {
		LinearLayout c = new LinearLayout(this);
		c.setOrientation(LinearLayout.VERTICAL);
		c.setBackgroundResource(R.drawable.card_bg);
		c.setPadding(dp(16), dp(14), dp(16), dp(14));
		LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
				ViewGroup.LayoutParams.WRAP_CONTENT);
		lp.bottomMargin = dp(10);
		root.addView(c, lp);
		TextView t = new TextView(this);
		t.setText(title);
		t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
		t.setTypeface(Typeface.DEFAULT_BOLD);
		t.setTextColor(getResources().getColor(R.color.ohds_text));
		c.addView(t);
		TextView h = new TextView(this);
		h.setText(help);
		h.setTextColor(getResources().getColor(R.color.ohds_text_secondary));
		h.setPadding(0, dp(4), 0, dp(2));
		c.addView(h);
		return c;
	}

	private Button button(LinearLayout parent, String text, int icon) {
		Button b = new Button(this);
		b.setText(text);
		LayoutUtils.setIcon(b, icon);
		LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
				ViewGroup.LayoutParams.WRAP_CONTENT);
		lp.topMargin = dp(8);
		parent.addView(b, lp);
		return b;
	}

	private int dp(int v) {
		return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
	}
}
