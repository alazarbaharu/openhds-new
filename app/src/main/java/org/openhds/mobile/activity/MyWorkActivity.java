package org.openhds.mobile.activity;

import java.text.DateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Map;

import org.openhds.mobile.InstanceProviderAPI;
import org.openhds.mobile.InstanceProviderAPI.InstanceColumns;
import org.openhds.mobile.R;
import org.openhds.mobile.database.queries.Converter;
import org.openhds.mobile.database.queries.Queries;
import org.openhds.mobile.forms.FormReviewActivity;
import org.openhds.mobile.forms.FormServerClient;
import org.openhds.mobile.forms.FormsDatabaseHelper;
import org.openhds.mobile.forms.ReturnedForms;
import org.openhds.mobile.utilities.LayoutUtils;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Typeface;
import android.os.AsyncTask;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** "My work": the field worker's own numbers for today and this week, and what still needs doing. */
public class MyWorkActivity extends Activity {

	public static final String EXTRA_FIELD_WORKER = "fieldWorker";

	private LinearLayout root;
	private String fieldWorker;

	public static Intent intent(Context c, String fieldWorkerExtId) {
		return new Intent(c, MyWorkActivity.class).putExtra(EXTRA_FIELD_WORKER, fieldWorkerExtId);
	}

	@Override
	protected void attachBaseContext(Context base) {
		super.attachBaseContext(org.openhds.mobile.utilities.Translations.wrap(base));
	}

	@Override
	protected void onCreate(Bundle state) {
		super.onCreate(state);
		fieldWorker = getIntent().getStringExtra(EXTRA_FIELD_WORKER);
		setTitle(R.string.mywork_title);
		if (getActionBar() != null) {
			getActionBar().setDisplayHomeAsUpEnabled(true);
		}
		ScrollView scroll = new ScrollView(this);
		scroll.setBackgroundResource(R.color.ohds_background);
		root = new LinearLayout(this);
		root.setOrientation(LinearLayout.VERTICAL);
		root.setPadding(dp(16), dp(16), dp(16), dp(16));
		scroll.addView(root);
		setContentView(scroll);
	}

	@Override
	protected void onResume() {
		super.onResume();
		new LoadTask().execute();
	}

	@Override
	public boolean onOptionsItemSelected(MenuItem item) {
		if (item.getItemId() == android.R.id.home) {
			finish();
			return true;
		}
		return super.onOptionsItemSelected(item);
	}

	static class Numbers {
		int today, week, drafts, waiting, failed, sentWeek, returned;
		long lastSent;
		String lastSync;
		final Map<String, Integer> weekByForm = new LinkedHashMap<String, Integer>();
	}

	private class LoadTask extends AsyncTask<Void, Void, Numbers> {
		@Override
		protected Numbers doInBackground(Void... v) {
			return count();
		}

		@Override
		protected void onPostExecute(Numbers n) {
			if (!isFinishing()) {
				show(n);
			}
		}
	}

	private Numbers count() {
		Numbers n = new Numbers();
		Calendar cal = Calendar.getInstance();
		cal.set(Calendar.HOUR_OF_DAY, 0);
		cal.set(Calendar.MINUTE, 0);
		cal.set(Calendar.SECOND, 0);
		cal.set(Calendar.MILLISECOND, 0);
		long today = cal.getTimeInMillis();
		cal.set(Calendar.DAY_OF_WEEK, cal.getFirstDayOfWeek());
		long week = cal.getTimeInMillis();
		if (week > today) {
			week -= 7 * 86400000L;
		}
		Cursor c = getContentResolver().query(InstanceColumns.CONTENT_URI,
				new String[] { InstanceColumns.JR_FORM_ID, InstanceColumns.STATUS, InstanceColumns.LAST_STATUS_CHANGE_DATE,
						FormsDatabaseHelper.SUBMITTED_DATE },
				null, null, null);
		if (c != null) {
			try {
				while (c.moveToNext()) {
					String status = c.getString(1);
					long changed = c.getLong(2);
					long sent = c.isNull(3) ? 0 : c.getLong(3);
					if (InstanceProviderAPI.STATUS_INCOMPLETE.equals(status)) {
						n.drafts++;
						continue;
					}
					if (InstanceProviderAPI.STATUS_RETURNED.equals(status)) {
						n.returned++;
						continue;
					}
					if (InstanceProviderAPI.STATUS_COMPLETE.equals(status)) {
						n.waiting++;
					} else if (InstanceProviderAPI.STATUS_SUBMISSION_FAILED.equals(status)) {
						n.waiting++;
						n.failed++;
					}
					// Finished date: when it was sent, or its last change if not sent yet.
					long finished = sent > 0 ? Math.min(sent, changed > 0 ? changed : sent) : changed;
					if (finished >= today) {
						n.today++;
					}
					if (finished >= week) {
						n.week++;
						String form = ReturnedForms.formTitle(this, c.getString(0));
						Integer k = n.weekByForm.get(form);
						n.weekByForm.put(form, k == null ? 1 : k + 1);
					}
					if (sent >= week) {
						n.sentWeek++;
					}
					n.lastSent = Math.max(n.lastSent, sent);
				}
			} finally {
				c.close();
			}
		}
		try {
			Cursor s = Queries.getAllSettings(getContentResolver());
			n.lastSync = Converter.convertToSettings(s).getDateOfLastSync();
			s.close();
		} catch (Exception e) {
			n.lastSync = null;
		}
		return n;
	}

	private void show(Numbers n) {
		root.removeAllViews();
		LinearLayout tiles = new LinearLayout(this);
		tiles.setOrientation(LinearLayout.HORIZONTAL);
		root.addView(tiles);
		tile(tiles, n.today, R.string.mywork_today, false);
		tile(tiles, n.week, R.string.mywork_week, false);
		LinearLayout tiles2 = new LinearLayout(this);
		tiles2.setOrientation(LinearLayout.HORIZONTAL);
		root.addView(tiles2);
		tile(tiles2, n.waiting, R.string.mywork_waiting, n.waiting > 0);
		tile(tiles2, n.returned, R.string.mywork_returned, n.returned > 0);
		tile(tiles2, n.drafts, R.string.mywork_drafts, false);

		LinearLayout status = card();
		text(status, getString(R.string.mywork_last_sync,
				n.lastSync == null || n.lastSync.length() == 0 ? getString(R.string.sync_last_sync_unavailable) : n.lastSync), false);
		text(status, getString(R.string.mywork_last_sent, n.lastSent == 0 ? getString(R.string.mywork_never)
				: DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(new Date(n.lastSent))), false);
		text(status, getString(R.string.mywork_sent_week, n.sentWeek), false);
		autoSendStatus(status, n);
		if (n.failed > 0) {
			text(status, getString(R.string.mywork_failed, n.failed), true);
		}
		if (n.waiting > 0) {
			Button send = button(getString(R.string.mywork_send, n.waiting), R.drawable.ic_upload);
			send.setOnClickListener(new View.OnClickListener() {
				public void onClick(View v) {
					new SendTask().execute();
				}
			});
			status.addView(send);
		}
		if (n.returned > 0) {
			Button ret = button(getString(R.string.returned_title) + " (" + n.returned + ")", R.drawable.ic_download);
			ret.setOnClickListener(new View.OnClickListener() {
				public void onClick(View v) {
					startActivity(ReturnedFormsActivity.intent(MyWorkActivity.this, fieldWorker));
				}
			});
			status.addView(ret);
		}
		Button review = button(getString(R.string.review_title), R.drawable.ic_list);
		review.setOnClickListener(new View.OnClickListener() {
			public void onClick(View v) {
				startActivity(FormReviewActivity.intent(MyWorkActivity.this, null, null));
			}
		});
		status.addView(review);

		if (!n.weekByForm.isEmpty()) {
			LinearLayout byForm = card();
			TextView t = text(byForm, getString(R.string.mywork_by_form), false);
			t.setTypeface(Typeface.DEFAULT_BOLD);
			for (Map.Entry<String, Integer> e : n.weekByForm.entrySet()) {
				text(byForm, e.getKey() + ": " + e.getValue(), false);
			}
		}
	}

	/** Automatic sending: on/off, and what its last try did. */
	private void autoSendStatus(LinearLayout card, Numbers n) {
		if (!org.openhds.mobile.utilities.AutoSend.enabled(this)) {
			text(card, getString(R.string.mywork_auto_off), false);
			return;
		}
		text(card, getString(org.openhds.mobile.utilities.AutoSend.wifiOnly(this) ? R.string.mywork_auto_on_wifi
				: R.string.mywork_auto_on), false);
		org.openhds.mobile.utilities.AutoSend.Status a = org.openhds.mobile.utilities.AutoSend.lastRun(this);
		if (a.time > 0) {
			String when = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(new Date(a.time));
			if (a.failed > 0) {
				text(card, getString(R.string.mywork_auto_last_failed, when, a.failed)
						+ (a.error != null ? "\n" + a.error : ""), true);
			} else {
				text(card, getString(R.string.mywork_auto_last, when, a.ok), false);
			}
		}
	}

	private class SendTask extends AsyncTask<Void, Void, FormServerClient.Result> {
		private ProgressDialog progress;

		@Override
		protected void onPreExecute() {
			progress = ProgressDialog.show(MyWorkActivity.this, null, getString(R.string.returned_sending), true, false);
		}

		@Override
		protected FormServerClient.Result doInBackground(Void... v) {
			return FormServerClient.fromPreferences(MyWorkActivity.this).uploadFinished(MyWorkActivity.this);
		}

		@Override
		protected void onPostExecute(FormServerClient.Result r) {
			progress.dismiss();
			StringBuilder msg = new StringBuilder(getString(R.string.returned_sent_result, r.ok, r.failed));
			for (String e : r.errors) {
				msg.append("\n").append(e);
			}
			if (!isFinishing()) {
				new AlertDialog.Builder(MyWorkActivity.this).setMessage(msg.toString())
						.setPositiveButton(android.R.string.ok, null).show();
				new LoadTask().execute();
			}
		}
	}

	private void tile(LinearLayout row, int value, int label, boolean highlight) {
		LinearLayout t = new LinearLayout(this);
		t.setOrientation(LinearLayout.VERTICAL);
		t.setGravity(Gravity.CENTER);
		t.setBackgroundResource(R.drawable.card_bg);
		t.setPadding(dp(8), dp(16), dp(8), dp(16));
		LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
		lp.setMargins(dp(4), dp(4), dp(4), dp(8));
		TextView v = new TextView(this);
		v.setText(String.valueOf(value));
		v.setTextSize(TypedValue.COMPLEX_UNIT_SP, 34);
		v.setTypeface(Typeface.DEFAULT_BOLD);
		v.setGravity(Gravity.CENTER);
		v.setTextColor(getResources().getColor(highlight ? R.color.ohds_primary : R.color.ohds_text));
		t.addView(v);
		TextView l = new TextView(this);
		l.setText(label);
		l.setGravity(Gravity.CENTER);
		l.setTextColor(getResources().getColor(R.color.ohds_text_secondary));
		t.addView(l);
		row.addView(t, lp);
	}

	private LinearLayout card() {
		LinearLayout c = new LinearLayout(this);
		c.setOrientation(LinearLayout.VERTICAL);
		c.setBackgroundResource(R.drawable.card_bg);
		c.setPadding(dp(16), dp(16), dp(16), dp(16));
		LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
				ViewGroup.LayoutParams.WRAP_CONTENT);
		lp.setMargins(dp(4), dp(4), dp(4), dp(12));
		root.addView(c, lp);
		return c;
	}

	private TextView text(LinearLayout parent, String s, boolean warn) {
		TextView t = new TextView(this);
		t.setText(s);
		t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
		t.setPadding(0, dp(3), 0, dp(3));
		t.setTextColor(getResources().getColor(warn ? android.R.color.holo_red_dark : R.color.ohds_text));
		parent.addView(t);
		return t;
	}

	private Button button(String text, int icon) {
		Button b = new Button(this);
		b.setText(text);
		LayoutUtils.setIcon(b, icon);
		LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
				ViewGroup.LayoutParams.WRAP_CONTENT);
		lp.topMargin = dp(8);
		b.setLayoutParams(lp);
		return b;
	}

	private int dp(int v) {
		return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
	}
}
