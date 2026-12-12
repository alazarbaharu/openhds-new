package org.openhds.mobile.forms;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.openhds.mobile.FormsProviderAPI.FormsColumns;
import org.openhds.mobile.InstanceProviderAPI.InstanceColumns;
import org.openhds.mobile.R;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Color;
import android.os.AsyncTask;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.Menu;
import android.view.MenuItem;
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
 * Blank forms: pick which forms to download from the form server (some or
 * all), and see or delete the blank forms already on this tablet.
 */
public class BlankFormsActivity extends Activity {

	@Override
	protected void attachBaseContext(android.content.Context base) {
		super.attachBaseContext(org.openhds.mobile.utilities.Translations.wrap(base));
	}


	public static final String EXTRA_USERNAME = "username";
	public static final String EXTRA_PASSWORD = "password";

	public static Intent intent(Context context, String fallbackUser, String fallbackPassword) {
		Intent i = new Intent(context, BlankFormsActivity.class);
		i.putExtra(EXTRA_USERNAME, fallbackUser);
		i.putExtra(EXTRA_PASSWORD, fallbackPassword);
		return i;
	}

	private static final int MODE_SERVER = 0, MODE_TABLET = 1;
	private static final int MENU_RESTORE = 1;

	private static class Row {
		String formId;
		String title;
		String detail;
		String[] serverEntry; // [formID, url, name, version] for server rows
	}

	private final List<Row> rows = new ArrayList<Row>();
	private final Set<String> selected = new HashSet<String>();
	private List<String[]> serverForms; // cached after the first load

	private org.openhds.mobile.utilities.TabStrip modeTabs;
	private CheckBox selectAll;
	private TextView summary;
	private TextView empty;
	private Button actionButton;
	private RowAdapter adapter;
	private boolean updatingSelectAll;

	@Override
	protected void onCreate(Bundle savedInstanceState) {
		super.onCreate(savedInstanceState);
		setTitle(R.string.blank_forms_title);
		FormStorage.init(this);
		buildLayout();
		if (savedInstanceState != null) {
			modeTabs.select(savedInstanceState.getInt("tab", 0), false);
		}
		reload();
	}

	@Override
	protected void onSaveInstanceState(Bundle out) {
		super.onSaveInstanceState(out);
		out.putInt("tab", modeTabs.getSelected());
	}

	private int dp(int v) {
		return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
	}

	private int mode() {
		return modeTabs.getSelected();
	}

	private void buildLayout() {
		int pad = dp(12);
		LinearLayout root = new LinearLayout(this);
		root.setOrientation(LinearLayout.VERTICAL);
		root.setPadding(pad, pad, pad, pad);

		modeTabs = new org.openhds.mobile.utilities.TabStrip(this);
		modeTabs.addTab(getString(R.string.blank_forms_on_server), R.drawable.ic_download_teal);
		modeTabs.addTab(getString(R.string.blank_forms_on_tablet), R.drawable.ic_form_teal);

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
		empty = new TextView(this);
		empty.setPadding(0, dp(24), 0, 0);
		empty.setGravity(Gravity.CENTER_HORIZONTAL);
		root.addView(empty);
		list.setEmptyView(empty);
		root.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

		actionButton = new Button(this);
		root.addView(actionButton);
		LinearLayout outer = new LinearLayout(this);
		outer.setOrientation(LinearLayout.VERTICAL);
		outer.addView(modeTabs);
		outer.addView(root, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
		setContentView(outer);

		modeTabs.setListener(new org.openhds.mobile.utilities.TabStrip.Listener() {
			public void onTabSelected(int index) {
				selected.clear();
				reload();
			}
		});
		selectAll.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
			public void onCheckedChanged(CompoundButton b, boolean checked) {
				if (updatingSelectAll) {
					return;
				}
				for (Row r : rows) {
					if (checked) {
						selected.add(r.formId);
					} else {
						selected.remove(r.formId);
					}
				}
				adapter.notifyDataSetChanged();
				updateSummary();
			}
		});
		list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
			public void onItemClick(AdapterView<?> p, View v, int pos, long id) {
				String formId = rows.get(pos).formId;
				if (!selected.remove(formId)) {
					selected.add(formId);
				}
				adapter.notifyDataSetChanged();
				updateSummary();
			}
		});
		actionButton.setOnClickListener(new View.OnClickListener() {
			public void onClick(View v) {
				if (mode() == MODE_SERVER) {
					downloadSelected();
				} else {
					confirmDelete();
				}
			}
		});
	}

	@Override
	public boolean onCreateOptionsMenu(Menu menu) {
		menu.add(0, MENU_RESTORE, 0, R.string.blank_forms_restore);
		return true;
	}

	@Override
	public boolean onOptionsItemSelected(MenuItem item) {
		if (item.getItemId() == MENU_RESTORE) {
			new AsyncTask<Void, Void, Void>() {
				@Override
				protected Void doInBackground(Void... p) {
					try {
						FormInstaller.restoreBuiltIns(BlankFormsActivity.this);
					} catch (Exception e) {
						// shown as nothing restored
					}
					return null;
				}

				@Override
				protected void onPostExecute(Void v) {
					reload();
				}
			}.execute();
			return true;
		}
		return super.onOptionsItemSelected(item);
	}

	// ---------------- data ----------------

	/** jrFormId -> [title, version, file path] for the forms on this tablet. */
	private Map<String, String[]> tabletForms() {
		Map<String, String[]> m = new HashMap<String, String[]>();
		Cursor c = getContentResolver().query(FormsColumns.CONTENT_URI, new String[] { FormsColumns.JR_FORM_ID,
				FormsColumns.DISPLAY_NAME, FormsColumns.JR_VERSION, FormsColumns.FORM_FILE_PATH }, null, null,
				FormsColumns.DISPLAY_NAME);
		if (c != null) {
			while (c.moveToNext()) {
				m.put(c.getString(0), new String[] { c.getString(1), c.getString(2), c.getString(3) });
			}
			c.close();
		}
		return m;
	}

	private void reload() {
		rows.clear();
		adapter.notifyDataSetChanged();
		if (mode() == MODE_SERVER) {
			actionButton.setVisibility(View.VISIBLE);
			if (serverForms == null) {
				loadServerList();
				return;
			}
			Map<String, String[]> onTablet = tabletForms();
			for (String[] f : serverForms) {
				Row r = new Row();
				r.formId = f[0];
				r.title = f[2];
				r.serverEntry = f;
				String[] t = onTablet.get(f[0]);
				StringBuilder d = new StringBuilder(f[0]);
				if (f[3] != null) {
					d.append("  ·  ").append(getString(R.string.blank_forms_version, f[3]));
				}
				d.append("  ·  ").append(getString(t == null ? R.string.blank_forms_not_on_tablet
						: R.string.blank_forms_already_on_tablet));
				r.detail = d.toString();
				rows.add(r);
			}
			empty.setText(R.string.blank_forms_server_empty);
		} else {
			Map<String, Integer> counts = savedCounts();
			for (Map.Entry<String, String[]> e : tabletForms().entrySet()) {
				Row r = new Row();
				r.formId = e.getKey();
				r.title = e.getValue()[0];
				String path = e.getValue()[2];
				boolean builtIn = path != null && FormInstaller.isBuiltIn(this, new java.io.File(path).getName());
				Integer n = counts.get(e.getKey());
				r.detail = e.getKey() + "  ·  "
						+ getString(builtIn ? R.string.blank_forms_built_in : R.string.blank_forms_downloaded)
						+ "  ·  " + getString(R.string.blank_forms_saved_count, n == null ? 0 : n);
				rows.add(r);
			}
			java.util.Collections.sort(rows, new java.util.Comparator<Row>() {
				public int compare(Row a, Row b) {
					return String.valueOf(a.title).compareToIgnoreCase(String.valueOf(b.title));
				}
			});
			empty.setText(R.string.blank_forms_tablet_empty);
		}
		adapter.notifyDataSetChanged();
		updateSummary();
	}

	private Map<String, Integer> savedCounts() {
		Map<String, Integer> m = new HashMap<String, Integer>();
		Cursor c = getContentResolver().query(InstanceColumns.CONTENT_URI, new String[] { InstanceColumns.JR_FORM_ID },
				null, null, null);
		if (c != null) {
			while (c.moveToNext()) {
				Integer n = m.get(c.getString(0));
				m.put(c.getString(0), n == null ? 1 : n + 1);
			}
			c.close();
		}
		return m;
	}

	private FormServerClient client() {
		FormServerClient client = FormServerClient.fromPreferences(this, getIntent().getStringExtra(EXTRA_USERNAME),
				getIntent().getStringExtra(EXTRA_PASSWORD));
		if (client == null) {
			new AlertDialog.Builder(this).setMessage(R.string.form_server_missing)
					.setPositiveButton(android.R.string.ok, null).show();
		}
		return client;
	}

	private void loadServerList() {
		final FormServerClient client = client();
		if (client == null) {
			empty.setText(R.string.form_server_missing);
			updateSummary();
			return;
		}
		empty.setText(R.string.blank_forms_loading);
		final ProgressDialog progress = ProgressDialog.show(this, null, getString(R.string.blank_forms_loading), true,
				false);
		new AsyncTask<Void, Void, Object>() {
			@Override
			protected Object doInBackground(Void... p) {
				try {
					return client.listForms();
				} catch (Exception e) {
					return e;
				}
			}

			@Override
			@SuppressWarnings("unchecked")
			protected void onPostExecute(Object result) {
				progress.dismiss();
				if (result instanceof Exception) {
					empty.setText(getString(R.string.blank_forms_list_failed, ((Exception) result).getMessage()));
					updateSummary();
					return;
				}
				serverForms = (List<String[]>) result;
				reload();
			}
		}.execute();
	}

	private void updateSummary() {
		updatingSelectAll = true;
		selectAll.setEnabled(!rows.isEmpty());
		selectAll.setChecked(!rows.isEmpty() && selected.size() == rows.size());
		updatingSelectAll = false;
		summary.setText(getString(R.string.review_selected_count, selected.size()));
		actionButton.setText(getString(mode() == MODE_SERVER ? R.string.blank_forms_download_selected
				: R.string.blank_forms_delete_selected, selected.size()));
		actionButton.setEnabled(!selected.isEmpty());
		boolean download = mode() == MODE_SERVER;
		actionButton.setBackgroundResource(download ? R.drawable.btn_primary : R.drawable.btn_secondary);
		actionButton.setTextColor(getResources().getColorStateList(
				download ? R.color.btn_primary_text : R.color.btn_secondary_text));
		org.openhds.mobile.utilities.LayoutUtils.setIcon(actionButton,
				download ? R.drawable.ic_download : R.drawable.ic_delete_teal);
	}

	private class RowAdapter extends BaseAdapter {
		public int getCount() {
			return rows.size();
		}

		public Object getItem(int position) {
			return rows.get(position);
		}

		public long getItemId(int position) {
			return position;
		}

		public View getView(int position, View convertView, ViewGroup parent) {
			LinearLayout row;
			if (convertView == null) {
				row = new LinearLayout(BlankFormsActivity.this);
				row.setGravity(Gravity.CENTER_VERTICAL);
				row.setPadding(0, dp(6), 0, dp(6));
				CheckBox box = new CheckBox(BlankFormsActivity.this);
				box.setFocusable(false);
				box.setClickable(false);
				row.addView(box);
				LinearLayout texts = new LinearLayout(BlankFormsActivity.this);
				texts.setOrientation(LinearLayout.VERTICAL);
				TextView t1 = new TextView(BlankFormsActivity.this);
				t1.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
				t1.setTextColor(getResources().getColor(R.color.ohds_text));
				TextView t2 = new TextView(BlankFormsActivity.this);
				t2.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
				t2.setTextColor(Color.GRAY);
				texts.addView(t1);
				texts.addView(t2);
				row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
				row.setTag(new View[] { box, t1, t2 });
			} else {
				row = (LinearLayout) convertView;
			}
			View[] tag = (View[]) row.getTag();
			Row r = rows.get(position);
			((CheckBox) tag[0]).setChecked(selected.contains(r.formId));
			((TextView) tag[1]).setText(r.title);
			((TextView) tag[2]).setText(r.detail);
			return row;
		}
	}

	// ---------------- actions ----------------

	private void downloadSelected() {
		final FormServerClient client = client();
		if (client == null) {
			return;
		}
		final List<String[]> wanted = new ArrayList<String[]>();
		for (Row r : rows) {
			if (selected.contains(r.formId)) {
				wanted.add(r.serverEntry);
			}
		}
		final ProgressDialog progress = ProgressDialog.show(this, null, getString(R.string.get_forms_progress), true,
				false);
		new AsyncTask<Void, Void, FormServerClient.Result>() {
			@Override
			protected FormServerClient.Result doInBackground(Void... p) {
				return client.download(BlankFormsActivity.this, wanted);
			}

			@Override
			protected void onPostExecute(FormServerClient.Result r) {
				progress.dismiss();
				selected.clear();
				reload();
				showResult(getString(R.string.get_forms_result, r.ok, r.failed), r.errors);
			}
		}.execute();
	}

	private void confirmDelete() {
		Map<String, Integer> counts = savedCounts();
		int withData = 0;
		for (String id : selected) {
			Integer n = counts.get(id);
			withData += n == null ? 0 : n;
		}
		String msg = getResources().getQuantityString(R.plurals.blank_forms_delete_confirm, selected.size(),
				selected.size());
		if (withData > 0) {
			msg += "\n\n" + getString(R.string.blank_forms_delete_keeps_data, withData);
		}
		Map<String, String[]> onTablet = tabletForms();
		for (String id : selected) {
			String[] f = onTablet.get(id);
			if (f != null && f[2] != null && FormInstaller.isBuiltIn(this, new java.io.File(f[2]).getName())) {
				msg += "\n\n" + getString(R.string.blank_forms_delete_builtin_warning);
				break;
			}
		}
		new AlertDialog.Builder(this).setTitle(R.string.blank_forms_delete_title).setMessage(msg)
				.setPositiveButton(R.string.delete_lbl_forms, new DialogInterface.OnClickListener() {
					public void onClick(DialogInterface d, int w) {
						for (String id : new ArrayList<String>(selected)) {
							FormInstaller.deleteForm(BlankFormsActivity.this, id);
						}
						selected.clear();
						reload();
					}
				}).setNegativeButton(R.string.cancel_lbl, null).show();
	}

	private void showResult(String headline, List<String> errors) {
		StringBuilder msg = new StringBuilder(headline);
		for (String e : errors) {
			msg.append("\n\n").append(e);
		}
		new AlertDialog.Builder(this).setMessage(msg.toString()).setPositiveButton(android.R.string.ok, null).show();
	}
}
