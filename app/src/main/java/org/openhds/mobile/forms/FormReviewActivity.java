package org.openhds.mobile.forms;

import java.io.File;
import java.io.FileInputStream;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.openhds.mobile.FormsProviderAPI.FormsColumns;
import org.openhds.mobile.InstanceProviderAPI;
import org.openhds.mobile.InstanceProviderAPI.InstanceColumns;
import org.openhds.mobile.R;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.graphics.Color;
import android.os.AsyncTask;
import android.os.Bundle;
import android.preference.PreferenceManager;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.Spinner;
import android.widget.TextView;

/**
 * Lets a supervisor see every form collected on this tablet, grouped by form,
 * look at the answers in any of them, and send all or only the selected ones
 * to the form server.
 */
public class FormReviewActivity extends Activity {

	public static final String EXTRA_USERNAME = "username";
	public static final String EXTRA_PASSWORD = "password";

	public static Intent intent(Context context, String fallbackUser, String fallbackPassword) {
		Intent i = new Intent(context, FormReviewActivity.class);
		i.putExtra(EXTRA_USERNAME, fallbackUser);
		i.putExtra(EXTRA_PASSWORD, fallbackPassword);
		return i;
	}

	/** Status filter choices, in spinner order. */
	private static final int SHOW_READY = 0, SHOW_ALL = 1, SHOW_DRAFTS = 2, SHOW_SENT = 3, SHOW_FAILED = 4;

	private static class Row {
		long id;
		String jrFormId;
		String name;
		String status;
		long date;
		String error;
		String path;
		String xml;
	}

	private final List<Row> all = new ArrayList<Row>();
	private final List<Row> shown = new ArrayList<Row>();
	private final Set<Long> selected = new HashSet<Long>();
	private final Map<String, String> formTitles = new HashMap<String, String>();
	private final Map<String, String> formPaths = new HashMap<String, String>();
	private final List<String> formFilter = new ArrayList<String>();

	private Spinner formSpinner;
	private Spinner statusSpinner;
	private CheckBox selectAll;
	private TextView summary;
	private Button sendButton;
	private RowAdapter adapter;
	private boolean updatingSelectAll;

	@Override
	protected void onCreate(Bundle savedInstanceState) {
		super.onCreate(savedInstanceState);
		setTitle(R.string.review_title);
		FormStorage.init(this);
		buildLayout();
		if (savedInstanceState != null) {
			long[] sel = savedInstanceState.getLongArray("selected");
			if (sel != null) {
				for (long id : sel) {
					selected.add(id);
				}
			}
		}
	}

	@Override
	protected void onResume() {
		super.onResume();
		reload();
	}

	@Override
	protected void onSaveInstanceState(Bundle out) {
		super.onSaveInstanceState(out);
		long[] sel = new long[selected.size()];
		int i = 0;
		for (Long id : selected) {
			sel[i++] = id;
		}
		out.putLongArray("selected", sel);
	}

	private int dp(int v) {
		return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
	}

	private void buildLayout() {
		int pad = dp(12);
		LinearLayout root = new LinearLayout(this);
		root.setOrientation(LinearLayout.VERTICAL);
		root.setPadding(pad, pad, pad, pad);

		formSpinner = new Spinner(this);
		root.addView(formSpinner);
		statusSpinner = new Spinner(this);
		ArrayAdapter<String> statuses = new ArrayAdapter<String>(this, android.R.layout.simple_spinner_item,
				new String[] { getString(R.string.review_show_ready), getString(R.string.review_show_all),
						getString(R.string.review_show_drafts), getString(R.string.review_show_sent),
						getString(R.string.review_show_failed) });
		statuses.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
		statusSpinner.setAdapter(statuses);
		root.addView(statusSpinner);

		LinearLayout bar = new LinearLayout(this);
		bar.setGravity(Gravity.CENTER_VERTICAL);
		selectAll = new CheckBox(this);
		selectAll.setText(R.string.review_select_all);
		bar.addView(selectAll, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
		summary = new TextView(this);
		bar.addView(summary);
		root.addView(bar);

		ListView list = new ListView(this);
		adapter = new RowAdapter();
		list.setAdapter(adapter);
		TextView empty = new TextView(this);
		empty.setText(R.string.review_empty);
		empty.setPadding(0, dp(24), 0, 0);
		empty.setGravity(Gravity.CENTER_HORIZONTAL);
		root.addView(empty);
		list.setEmptyView(empty);
		root.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

		sendButton = new Button(this);
		root.addView(sendButton);
		setContentView(root);

		AdapterView.OnItemSelectedListener refilter = new AdapterView.OnItemSelectedListener() {
			public void onItemSelected(AdapterView<?> p, View v, int pos, long id) {
				applyFilter();
			}

			public void onNothingSelected(AdapterView<?> p) {
			}
		};
		formSpinner.setOnItemSelectedListener(refilter);
		statusSpinner.setOnItemSelectedListener(refilter);
		selectAll.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
			public void onCheckedChanged(CompoundButton b, boolean checked) {
				if (updatingSelectAll) {
					return;
				}
				for (Row r : shown) {
					if (sendable(r)) {
						if (checked) {
							selected.add(r.id);
						} else {
							selected.remove(r.id);
						}
					}
				}
				adapter.notifyDataSetChanged();
				updateSummary();
			}
		});
		list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
			public void onItemClick(AdapterView<?> p, View v, int pos, long id) {
				showAnswers(shown.get(pos));
			}
		});
		sendButton.setOnClickListener(new View.OnClickListener() {
			public void onClick(View v) {
				sendSelected();
			}
		});
	}

	private static boolean sendable(Row r) {
		return !InstanceProviderAPI.STATUS_INCOMPLETE.equals(r.status);
	}

	// ---------------- data ----------------

	private void reload() {
		formTitles.clear();
		formPaths.clear();
		Cursor f = getContentResolver().query(FormsColumns.CONTENT_URI,
				new String[] { FormsColumns.JR_FORM_ID, FormsColumns.DISPLAY_NAME, FormsColumns.FORM_FILE_PATH }, null,
				null, null);
		if (f != null) {
			while (f.moveToNext()) {
				formTitles.put(f.getString(0), f.getString(1));
				formPaths.put(f.getString(0), f.getString(2));
			}
			f.close();
		}

		all.clear();
		Cursor c = getContentResolver().query(InstanceColumns.CONTENT_URI,
				new String[] { InstanceColumns._ID, InstanceColumns.JR_FORM_ID, InstanceColumns.DISPLAY_NAME,
						InstanceColumns.STATUS, InstanceColumns.LAST_STATUS_CHANGE_DATE, FormsDatabaseHelper.LAST_ERROR,
						InstanceColumns.INSTANCE_FILE_PATH, FormsDatabaseHelper.INSTANCE_XML },
				null, null, InstanceColumns.LAST_STATUS_CHANGE_DATE + " DESC");
		if (c != null) {
			while (c.moveToNext()) {
				Row r = new Row();
				r.id = c.getLong(0);
				r.jrFormId = c.getString(1);
				r.name = c.getString(2);
				r.status = c.getString(3);
				r.date = c.getLong(4);
				r.error = c.getString(5);
				r.path = c.getString(6);
				r.xml = c.getString(7);
				all.add(r);
			}
			c.close();
		}

		// Form spinner: "All forms (n)" then one entry per form that has data.
		Map<String, Integer> counts = new LinkedHashMap<String, Integer>();
		for (Row r : all) {
			Integer n = counts.get(r.jrFormId);
			counts.put(r.jrFormId, n == null ? 1 : n + 1);
		}
		String keep = formSpinner.getSelectedItemPosition() > 0 && formSpinner.getSelectedItemPosition() < formFilter.size()
				? formFilter.get(formSpinner.getSelectedItemPosition()) : null;
		formFilter.clear();
		List<String> labels = new ArrayList<String>();
		formFilter.add(null);
		labels.add(getString(R.string.review_all_forms, all.size()));
		for (Map.Entry<String, Integer> e : counts.entrySet()) {
			formFilter.add(e.getKey());
			labels.add(title(e.getKey()) + " (" + e.getValue() + ")");
		}
		ArrayAdapter<String> fa = new ArrayAdapter<String>(this, android.R.layout.simple_spinner_item, labels);
		fa.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
		formSpinner.setAdapter(fa);
		int pos = keep == null ? 0 : Math.max(0, formFilter.indexOf(keep));
		formSpinner.setSelection(pos);

		// Forget selections of rows that no longer exist or can't be sent.
		Set<Long> valid = new HashSet<Long>();
		for (Row r : all) {
			if (sendable(r)) {
				valid.add(r.id);
			}
		}
		selected.retainAll(valid);
		applyFilter();
	}

	private String title(String jrFormId) {
		String t = formTitles.get(jrFormId);
		return t == null || t.length() == 0 ? jrFormId : t;
	}

	private void applyFilter() {
		int fp = formSpinner.getSelectedItemPosition();
		String form = fp >= 0 && fp < formFilter.size() ? formFilter.get(fp) : null;
		int show = statusSpinner.getSelectedItemPosition();
		shown.clear();
		for (Row r : all) {
			if (form != null && !form.equals(r.jrFormId)) {
				continue;
			}
			boolean ok;
			switch (show) {
			case SHOW_READY:
				ok = InstanceProviderAPI.STATUS_COMPLETE.equals(r.status)
						|| InstanceProviderAPI.STATUS_SUBMISSION_FAILED.equals(r.status);
				break;
			case SHOW_DRAFTS:
				ok = InstanceProviderAPI.STATUS_INCOMPLETE.equals(r.status);
				break;
			case SHOW_SENT:
				ok = InstanceProviderAPI.STATUS_SUBMITTED.equals(r.status);
				break;
			case SHOW_FAILED:
				ok = InstanceProviderAPI.STATUS_SUBMISSION_FAILED.equals(r.status);
				break;
			default:
				ok = true;
			}
			if (ok) {
				shown.add(r);
			}
		}
		adapter.notifyDataSetChanged();
		updateSummary();
	}

	private void updateSummary() {
		int shownSendable = 0;
		int shownSelected = 0;
		for (Row r : shown) {
			if (sendable(r)) {
				shownSendable++;
				if (selected.contains(r.id)) {
					shownSelected++;
				}
			}
		}
		updatingSelectAll = true;
		selectAll.setEnabled(shownSendable > 0);
		selectAll.setChecked(shownSendable > 0 && shownSelected == shownSendable);
		updatingSelectAll = false;
		summary.setText(getString(R.string.review_selected_count, selected.size()));
		sendButton.setText(getString(R.string.review_send_selected, selected.size()));
		sendButton.setEnabled(!selected.isEmpty());
	}

	private String statusLabel(String status) {
		if (InstanceProviderAPI.STATUS_INCOMPLETE.equals(status)) {
			return getString(R.string.review_status_draft);
		} else if (InstanceProviderAPI.STATUS_COMPLETE.equals(status)) {
			return getString(R.string.review_status_ready);
		} else if (InstanceProviderAPI.STATUS_SUBMITTED.equals(status)) {
			return getString(R.string.review_status_sent);
		} else if (InstanceProviderAPI.STATUS_SUBMISSION_FAILED.equals(status)) {
			return getString(R.string.review_status_failed);
		}
		return status;
	}

	private class RowAdapter extends BaseAdapter {
		public int getCount() {
			return shown.size();
		}

		public Object getItem(int position) {
			return shown.get(position);
		}

		public long getItemId(int position) {
			return shown.get(position).id;
		}

		public View getView(int position, View convertView, ViewGroup parent) {
			LinearLayout row;
			CheckBox box;
			TextView t1;
			TextView t2;
			if (convertView == null) {
				row = new LinearLayout(FormReviewActivity.this);
				row.setGravity(Gravity.CENTER_VERTICAL);
				row.setPadding(0, dp(6), 0, dp(6));
				box = new CheckBox(FormReviewActivity.this);
				box.setFocusable(false);
				row.addView(box);
				LinearLayout texts = new LinearLayout(FormReviewActivity.this);
				texts.setOrientation(LinearLayout.VERTICAL);
				t1 = new TextView(FormReviewActivity.this);
				t1.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
				t2 = new TextView(FormReviewActivity.this);
				t2.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
				texts.addView(t1);
				texts.addView(t2);
				row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
				row.setTag(new Object[] { box, t1, t2 });
			} else {
				row = (LinearLayout) convertView;
			}
			Object[] tag = (Object[]) row.getTag();
			box = (CheckBox) tag[0];
			t1 = (TextView) tag[1];
			t2 = (TextView) tag[2];

			final Row r = shown.get(position);
			t1.setText(r.name == null || r.name.equals(r.jrFormId) ? title(r.jrFormId) : r.name);
			StringBuilder sub = new StringBuilder(title(r.jrFormId)).append("  ·  ").append(statusLabel(r.status));
			if (r.date > 0) {
				sub.append("  ·  ").append(DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
						.format(new Date(r.date)));
			}
			if (r.error != null && InstanceProviderAPI.STATUS_SUBMISSION_FAILED.equals(r.status)) {
				sub.append("\n").append(r.error);
			}
			t2.setText(sub.toString());
			t2.setTextColor(InstanceProviderAPI.STATUS_SUBMISSION_FAILED.equals(r.status) ? Color.rgb(230, 90, 80)
					: Color.GRAY);

			box.setOnCheckedChangeListener(null);
			box.setEnabled(sendable(r));
			box.setChecked(selected.contains(r.id));
			box.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
				public void onCheckedChanged(CompoundButton b, boolean checked) {
					if (checked) {
						selected.add(r.id);
					} else {
						selected.remove(r.id);
					}
					updateSummary();
				}
			});
			return row;
		}
	}

	// ---------------- viewing answers ----------------

	private void showAnswers(final Row r) {
		final String formPath = formPaths.get(r.jrFormId);
		if (formPath == null) {
			new AlertDialog.Builder(this).setMessage(getString(R.string.form_definition_missing, r.jrFormId))
					.setPositiveButton(android.R.string.ok, null).show();
			return;
		}
		final ProgressDialog progress = ProgressDialog.show(this, null, getString(R.string.form_loading), true, false);
		new AsyncTask<Void, Void, Object>() {
			@Override
			protected Object doInBackground(Void... p) {
				try {
					byte[] data;
					File f = r.path == null ? null : new File(r.path);
					if (f != null && f.exists()) {
						FileInputStream in = new FileInputStream(f);
						data = FormInstaller.readAll(in);
						in.close();
					} else {
						data = r.xml == null ? null : r.xml.getBytes("UTF-8");
					}
					FileInputStream formIn = new FileInputStream(formPath);
					FormSession s;
					try {
						s = FormSession.open(formIn, data, false, "");
					} finally {
						formIn.close();
					}
					s.setLanguageFor(Locale.getDefault().getLanguage());
					return s.questionList();
				} catch (Exception e) {
					return e;
				}
			}

			@Override
			@SuppressWarnings("unchecked")
			protected void onPostExecute(Object result) {
				progress.dismiss();
				if (result instanceof Exception) {
					new AlertDialog.Builder(FormReviewActivity.this)
							.setMessage(getString(R.string.form_load_failed) + "\n" + ((Exception) result).getMessage())
							.setPositiveButton(android.R.string.ok, null).show();
					return;
				}
				showAnswerList(r, (List<FormSession.JumpItem>) result);
			}
		}.execute();
	}

	private void showAnswerList(Row r, List<FormSession.JumpItem> items) {
		final String noAnswer = getString(R.string.form_no_answer);
		ArrayAdapter<FormSession.JumpItem> a = new ArrayAdapter<FormSession.JumpItem>(this,
				android.R.layout.simple_list_item_2, android.R.id.text1, items) {
			@Override
			public View getView(int position, View convertView, ViewGroup parent) {
				View v = super.getView(position, convertView, parent);
				FormSession.JumpItem it = getItem(position);
				((TextView) v.findViewById(android.R.id.text1))
						.setText(it.path.length() > 0 ? it.path + "  ›  " + it.label : it.label);
				((TextView) v.findViewById(android.R.id.text2))
						.setText(it.answer == null || it.answer.length() == 0 ? noAnswer : it.answer);
				return v;
			}
		};
		ListView lv = new ListView(this);
		lv.setAdapter(a);
		new AlertDialog.Builder(this).setTitle(r.name == null ? title(r.jrFormId) : r.name).setView(lv)
				.setPositiveButton(android.R.string.ok, null).show();
	}

	// ---------------- sending ----------------

	private void sendSelected() {
		SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(this);
		final String url = prefs.getString(getString(R.string.form_server_url_key), "");
		if (url.trim().length() == 0) {
			new AlertDialog.Builder(this).setMessage(R.string.form_server_missing)
					.setPositiveButton(android.R.string.ok, null).show();
			return;
		}
		String user = prefs.getString(getString(R.string.form_server_username_key), "");
		String pass = prefs.getString(getString(R.string.form_server_password_key), "");
		if (user.trim().length() == 0) {
			user = getIntent().getStringExtra(EXTRA_USERNAME);
			pass = getIntent().getStringExtra(EXTRA_PASSWORD);
		}
		final String fUser = user;
		final String fPass = pass;
		final long[] ids = new long[selected.size()];
		int i = 0;
		for (Long id : selected) {
			ids[i++] = id;
		}
		final ProgressDialog progress = ProgressDialog.show(this, null, getString(R.string.send_forms_progress), true,
				false);
		new AsyncTask<Void, Void, FormServerClient.Result>() {
			@Override
			protected FormServerClient.Result doInBackground(Void... p) {
				return new FormServerClient(url, fUser, fPass).upload(FormReviewActivity.this, ids);
			}

			@Override
			protected void onPostExecute(FormServerClient.Result r) {
				progress.dismiss();
				selected.clear();
				reload();
				StringBuilder msg = new StringBuilder(getString(R.string.send_forms_result, r.ok, r.failed));
				for (String e : r.errors) {
					msg.append("\n\n").append(e);
				}
				new AlertDialog.Builder(FormReviewActivity.this).setMessage(msg.toString())
						.setPositiveButton(android.R.string.ok, null).show();
			}
		}.execute();
	}
}
