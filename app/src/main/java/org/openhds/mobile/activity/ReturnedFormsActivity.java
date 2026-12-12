package org.openhds.mobile.activity;

import java.text.DateFormat;
import java.util.Date;

import org.openhds.mobile.InstanceProviderAPI;
import org.openhds.mobile.InstanceProviderAPI.InstanceColumns;
import org.openhds.mobile.R;
import org.openhds.mobile.forms.FormEntryActivity;
import org.openhds.mobile.forms.FormsDatabaseHelper;
import org.openhds.mobile.forms.ReturnedForms;
import org.openhds.mobile.utilities.LayoutUtils;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Typeface;
import android.os.AsyncTask;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * Forms the data manager returned to the field. "Get returned forms" downloads only these, so
 * the field worker does not need a full sync. Tapping one opens it with the data manager's note.
 */
public class ReturnedFormsActivity extends Activity {

	public static final String EXTRA_FIELD_WORKER = "fieldWorker";

	private String fieldWorker;
	private LinearLayout listBox;
	private Button sendButton;

	public static Intent intent(Context context, String fieldWorkerExtId) {
		Intent i = new Intent(context, ReturnedFormsActivity.class);
		i.putExtra(EXTRA_FIELD_WORKER, fieldWorkerExtId);
		return i;
	}

	@Override
	protected void attachBaseContext(Context base) {
		super.attachBaseContext(org.openhds.mobile.utilities.Translations.wrap(base));
	}

	@Override
	protected void onCreate(Bundle state) {
		super.onCreate(state);
		fieldWorker = getIntent().getStringExtra(EXTRA_FIELD_WORKER);
		setTitle(R.string.returned_title);
		if (getActionBar() != null) {
			getActionBar().setDisplayHomeAsUpEnabled(true);
		}
		ScrollView scroll = new ScrollView(this);
		scroll.setBackgroundResource(R.color.ohds_background);
		LinearLayout root = new LinearLayout(this);
		root.setOrientation(LinearLayout.VERTICAL);
		root.setPadding(dp(16), dp(16), dp(16), dp(16));
		scroll.addView(root);

		LinearLayout top = card(root, getString(R.string.returned_title), getString(R.string.returned_help));
		Button get = new Button(this);
		get.setText(R.string.returned_get);
		LayoutUtils.setIcon(get, R.drawable.ic_download);
		LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
				ViewGroup.LayoutParams.WRAP_CONTENT);
		lp.topMargin = dp(8);
		top.addView(get, lp);
		get.setOnClickListener(new View.OnClickListener() {
			public void onClick(View v) {
				new FetchTask().execute();
			}
		});

		sendButton = new Button(this);
		sendButton.setText(R.string.returned_send);
		LayoutUtils.setIcon(sendButton, R.drawable.ic_upload);
		top.addView(sendButton, new LinearLayout.LayoutParams(lp));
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
		sendButton.setVisibility(ReturnedForms.readyToSend(this).length > 0 ? View.VISIBLE : View.GONE);
		Cursor c = getContentResolver().query(InstanceColumns.CONTENT_URI,
				new String[] { InstanceColumns._ID, InstanceColumns.DISPLAY_NAME, InstanceColumns.JR_FORM_ID,
						InstanceColumns.STATUS, FormsDatabaseHelper.RETURNED_NOTE,
						InstanceColumns.LAST_STATUS_CHANGE_DATE },
				FormsDatabaseHelper.RETURNED_ID + " IS NOT NULL", null,
				InstanceColumns.LAST_STATUS_CHANGE_DATE + " DESC");
		int n = 0;
		if (c != null) {
			try {
				while (c.moveToNext()) {
					n++;
					addRow(c.getLong(0), c.getString(1), c.getString(2), c.getString(3), c.getString(4), c.getLong(5));
				}
			} finally {
				c.close();
			}
		}
		if (n == 0) {
			TextView none = new TextView(this);
			none.setText(R.string.returned_none);
			none.setTextColor(getResources().getColor(R.color.ohds_text_secondary));
			none.setPadding(dp(4), dp(8), dp(4), dp(8));
			listBox.addView(none);
		}
	}

	private void addRow(final long id, String name, String formId, String status, String note, long date) {
		int state;
		if (InstanceProviderAPI.STATUS_RETURNED.equals(status)) {
			state = R.string.returned_state_to_correct;
		} else if (InstanceProviderAPI.STATUS_INCOMPLETE.equals(status)) {
			state = R.string.returned_state_draft;
		} else if (InstanceProviderAPI.STATUS_SUBMITTED.equals(status)) {
			state = R.string.returned_state_sent;
		} else {
			state = R.string.returned_state_ready;
		}
		String form = ReturnedForms.formTitle(this, formId);
		String title = name == null || name.equals(formId) ? form : form + ": " + name;
		LinearLayout row = card(listBox, title, getString(state) + " · "
				+ DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(new Date(date)));
		if (note != null && note.length() > 0) {
			TextView t = new TextView(this);
			t.setText(getString(R.string.returned_note_label, note));
			t.setTextColor(getResources().getColor(R.color.ohds_text));
			row.addView(t);
		}
		row.setClickable(true);
		row.setOnClickListener(new View.OnClickListener() {
			public void onClick(View v) {
				Intent i = new Intent(Intent.ACTION_EDIT,
						ContentUris.withAppendedId(InstanceColumns.CONTENT_URI, id), ReturnedFormsActivity.this,
						FormEntryActivity.class);
				startActivity(i);
			}
		});
	}

	private class FetchTask extends AsyncTask<Void, Void, ReturnedForms.Result> {
		private ProgressDialog progress;

		@Override
		protected void onPreExecute() {
			progress = ProgressDialog.show(ReturnedFormsActivity.this, null, getString(R.string.returned_getting),
					true, false);
		}

		@Override
		protected ReturnedForms.Result doInBackground(Void... params) {
			return ReturnedForms.fetch(ReturnedFormsActivity.this, fieldWorker == null ? "" : fieldWorker);
		}

		@Override
		protected void onPostExecute(ReturnedForms.Result r) {
			progress.dismiss();
			reload();
			String msg = r.error != null ? getString(R.string.returned_failed, r.error)
					: r.added == 0 ? getString(R.string.returned_nothing_new)
							: getString(R.string.returned_added, r.added);
			if (!isFinishing()) {
				new AlertDialog.Builder(ReturnedFormsActivity.this).setMessage(msg)
						.setPositiveButton(android.R.string.ok, null).show();
			}
		}
	}

	private class SendTask extends AsyncTask<Void, Void, org.openhds.mobile.forms.FormServerClient.Result> {
		private ProgressDialog progress;

		@Override
		protected void onPreExecute() {
			progress = ProgressDialog.show(ReturnedFormsActivity.this, null, getString(R.string.returned_sending),
					true, false);
		}

		@Override
		protected org.openhds.mobile.forms.FormServerClient.Result doInBackground(Void... params) {
			return org.openhds.mobile.forms.FormServerClient.fromPreferences(ReturnedFormsActivity.this)
					.upload(ReturnedFormsActivity.this, ReturnedForms.readyToSend(ReturnedFormsActivity.this));
		}

		@Override
		protected void onPostExecute(org.openhds.mobile.forms.FormServerClient.Result r) {
			progress.dismiss();
			reload();
			StringBuilder msg = new StringBuilder(getString(R.string.returned_sent_result, r.ok, r.failed));
			for (String e : r.errors) {
				msg.append("\n").append(e);
			}
			if (!isFinishing()) {
				new AlertDialog.Builder(ReturnedFormsActivity.this).setMessage(msg.toString())
						.setPositiveButton(android.R.string.ok, null).show();
			}
		}
	}

	private LinearLayout card(LinearLayout root, String title, String help) {
		LinearLayout c = new LinearLayout(this);
		c.setOrientation(LinearLayout.VERTICAL);
		c.setBackgroundResource(R.drawable.card_bg);
		c.setPadding(dp(16), dp(16), dp(16), dp(16));
		LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
				ViewGroup.LayoutParams.WRAP_CONTENT);
		lp.bottomMargin = dp(12);
		root.addView(c, lp);
		TextView t = new TextView(this);
		t.setText(title);
		t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
		t.setTypeface(Typeface.DEFAULT_BOLD);
		t.setTextColor(getResources().getColor(R.color.ohds_text));
		c.addView(t);
		TextView h = new TextView(this);
		h.setText(help);
		h.setTextColor(getResources().getColor(R.color.ohds_text_secondary));
		h.setPadding(0, dp(4), 0, dp(4));
		c.addView(h);
		return c;
	}

	private int dp(int v) {
		return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
	}
}
