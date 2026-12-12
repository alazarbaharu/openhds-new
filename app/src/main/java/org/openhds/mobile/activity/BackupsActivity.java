package org.openhds.mobile.activity;

import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import org.openhds.mobile.R;
import org.openhds.mobile.utilities.Backup;
import org.openhds.mobile.utilities.LayoutUtils;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.AsyncTask;
import android.os.Bundle;
import android.text.InputType;
import android.text.format.Formatter;
import android.util.TypedValue;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Backups of the data collected on this tablet: back up now, see the saved
 * backups, send them with Telegram, WhatsApp... or copy them to a computer.
 */
public class BackupsActivity extends Activity {

	@Override
	protected void attachBaseContext(android.content.Context base) {
		super.attachBaseContext(org.openhds.mobile.utilities.Translations.wrap(base));
	}


	private static final String MIME = "application/zip";

	private LinearLayout listBox;
	private TextView status;

	@Override
	protected void onCreate(Bundle state) {
		super.onCreate(state);
		setTitle(R.string.backup_title);
		if (getActionBar() != null) {
			getActionBar().setDisplayHomeAsUpEnabled(true);
		}
		ScrollView scroll = new ScrollView(this);
		scroll.setBackgroundResource(R.color.ohds_background);
		LinearLayout root = new LinearLayout(this);
		root.setOrientation(LinearLayout.VERTICAL);
		root.setPadding(dp(16), dp(16), dp(16), dp(16));
		scroll.addView(root);

		LinearLayout make = card(root, R.string.backup_title, R.string.backup_help);
		status = new TextView(this);
		status.setTextColor(getResources().getColor(R.color.ohds_text));
		make.addView(status);
		make.addView(button(R.string.backup_now, R.drawable.ic_save, true, new View.OnClickListener() {
			public void onClick(View v) {
				backupNow();
			}
		}));
		make.addView(button(R.string.backup_change_password, 0, false, new View.OnClickListener() {
			public void onClick(View v) {
				askPassword(BackupsActivity.this, null);
			}
		}));

		LinearLayout saved = card(root, R.string.backup_saved_title, R.string.backup_saved_help);
		saved.addView(button(R.string.backup_share_all, R.drawable.ic_share, true, new View.OnClickListener() {
			public void onClick(View v) {
				shareAll();
			}
		}));
		listBox = new LinearLayout(this);
		listBox.setOrientation(LinearLayout.VERTICAL);
		saved.addView(listBox);

		card(root, R.string.backup_pc_title, R.string.backup_pc_help);
		card(root, R.string.backup_restore_title, R.string.backup_restore_help);

		setContentView(scroll);
		if (Backup.password(this) == null) {
			askPassword(this, new Runnable() {
				public void run() {
					refresh();
				}
			});
		}
	}

	@Override
	protected void onResume() {
		super.onResume();
		refresh();
	}

	@Override
	public boolean onOptionsItemSelected(MenuItem item) {
		if (item.getItemId() == android.R.id.home) {
			finish();
			return true;
		}
		return super.onOptionsItemSelected(item);
	}

	private void refresh() {
		long last = Backup.lastBackupTime(this);
		String when = last == 0 ? getString(R.string.backup_never)
				: DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(new Date(last));
		status.setText(getString(Backup.password(this) == null ? R.string.backup_status_no_password
				: R.string.backup_status, when));
		new AsyncTask<Void, Void, List<Backup.Item>>() {
			@Override
			protected List<Backup.Item> doInBackground(Void... v) {
				return Backup.list(BackupsActivity.this);
			}

			@Override
			protected void onPostExecute(List<Backup.Item> items) {
				showList(items);
			}
		}.execute();
	}

	private void showList(List<Backup.Item> items) {
		listBox.removeAllViews();
		if (items.isEmpty()) {
			TextView t = new TextView(this);
			t.setText(R.string.backup_none);
			t.setTextColor(getResources().getColor(R.color.ohds_text_secondary));
			t.setPadding(0, dp(12), 0, 0);
			listBox.addView(t);
			return;
		}
		DateFormat df = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT);
		for (final Backup.Item i : items) {
			LinearLayout row = new LinearLayout(this);
			row.setOrientation(LinearLayout.VERTICAL);
			row.setPadding(0, dp(12), 0, dp(12));
			TextView name = new TextView(this);
			name.setText(i.name);
			name.setTypeface(Typeface.DEFAULT_BOLD);
			name.setTextColor(getResources().getColor(R.color.ohds_text));
			row.addView(name);
			TextView info = new TextView(this);
			info.setText(getString(i.isFull() ? R.string.backup_item_full : R.string.backup_item_inc,
					df.format(new Date(i.time)), Formatter.formatShortFileSize(this, i.size)));
			info.setTextColor(getResources().getColor(R.color.ohds_text_secondary));
			row.addView(info);
			row.setClickable(true);
			row.setOnClickListener(new View.OnClickListener() {
				public void onClick(View v) {
					share(java.util.Collections.singletonList(i));
				}
			});
			listBox.addView(row);
		}
	}

	private void backupNow() {
		if (Backup.password(this) == null) {
			askPassword(this, new Runnable() {
				public void run() {
					backupNow();
				}
			});
			return;
		}
		final ProgressDialog pd = new ProgressDialog(this);
		pd.setMessage(getString(R.string.backup_running));
		pd.setCancelable(false);
		pd.show();
		new AsyncTask<Void, Void, Object>() {
			@Override
			protected Object doInBackground(Void... v) {
				try {
					return Backup.run(BackupsActivity.this);
				} catch (Exception e) {
					return e;
				}
			}

			@Override
			protected void onPostExecute(Object r) {
				if (!isFinishing() && pd.isShowing()) {
					pd.dismiss();
				}
				if (r instanceof Exception) {
					message(getString(R.string.backup_failed, ((Exception) r).getMessage()));
				} else {
					Backup.Outcome o = (Backup.Outcome) r;
					if (o.item == null) {
						message(getString(R.string.backup_nothing_new));
					} else {
						message(getString(o.full ? R.string.backup_done_full : R.string.backup_done_inc, o.forms,
								o.records, o.item.name));
					}
				}
				refresh();
			}
		}.execute();
	}

	private void shareAll() {
		new AsyncTask<Void, Void, List<Backup.Item>>() {
			@Override
			protected List<Backup.Item> doInBackground(Void... v) {
				return Backup.list(BackupsActivity.this);
			}

			@Override
			protected void onPostExecute(List<Backup.Item> items) {
				if (items.isEmpty()) {
					message(getString(R.string.backup_none));
				} else {
					share(items);
				}
			}
		}.execute();
	}

	/** Opens the share list (Telegram, WhatsApp, Bluetooth, Quick Share, email...). */
	private void share(List<Backup.Item> items) {
		Intent send;
		if (items.size() == 1) {
			send = new Intent(Intent.ACTION_SEND);
			send.putExtra(Intent.EXTRA_STREAM, items.get(0).uri);
			send.putExtra(Intent.EXTRA_SUBJECT, items.get(0).name);
		} else {
			send = new Intent(Intent.ACTION_SEND_MULTIPLE);
			ArrayList<Uri> uris = new ArrayList<Uri>();
			for (Backup.Item i : items) {
				uris.add(i.uri);
			}
			send.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
		}
		send.setType(MIME);
		send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
		Intent chooser = Intent.createChooser(send, getString(R.string.backup_share_with));
		if (android.os.Build.VERSION.SDK_INT >= 24) {
			// Share data can receive files; don't offer sending a backup to ourselves.
			chooser.putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, new android.content.ComponentName[] {
					new android.content.ComponentName(this, DataTransferActivity.class) });
		}
		try {
			startActivity(chooser);
		} catch (ActivityNotFoundException e) {
			message(getString(R.string.transfer_no_app));
		}
	}

	/**
	 * Asks for the backup password (twice). Backups need it to be opened again,
	 * so it should be one the supervisor knows. Runs {@code then} once it is set.
	 */
	public static void askPassword(final Context c, final Runnable then) {
		int pad = (int) (24 * c.getResources().getDisplayMetrics().density);
		LinearLayout box = new LinearLayout(c);
		box.setOrientation(LinearLayout.VERTICAL);
		box.setPadding(pad, pad / 3, pad, 0);
		final EditText pw = new EditText(c);
		pw.setHint(R.string.transfer_password);
		pw.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
		pw.setTypeface(Typeface.DEFAULT);
		final EditText again = new EditText(c);
		again.setHint(R.string.transfer_password_again);
		again.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
		again.setTypeface(Typeface.DEFAULT);
		box.addView(pw);
		box.addView(again);
		final AlertDialog d = new AlertDialog.Builder(c).setTitle(R.string.backup_password_title)
				.setMessage(R.string.backup_password_message).setView(box)
				.setPositiveButton(android.R.string.ok, null).setNegativeButton(R.string.backup_later, null).create();
		d.setOnShowListener(new DialogInterface.OnShowListener() {
			public void onShow(DialogInterface di) {
				d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
					public void onClick(View v) {
						String p = pw.getText().toString();
						if (p.length() < 4) {
							pw.setError(c.getString(R.string.transfer_password_short));
							return;
						}
						if (!p.equals(again.getText().toString())) {
							again.setError(c.getString(R.string.transfer_password_mismatch));
							return;
						}
						Backup.setPassword(c, p);
						d.dismiss();
						Toast.makeText(c, R.string.backup_password_saved, Toast.LENGTH_LONG).show();
						if (then != null) {
							then.run();
						}
					}
				});
			}
		});
		d.show();
	}

	// ---- Layout helpers ----

	private int dp(int v) {
		return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
	}

	private LinearLayout card(LinearLayout root, int title, int help) {
		LinearLayout c = new LinearLayout(this);
		c.setOrientation(LinearLayout.VERTICAL);
		c.setBackgroundResource(R.drawable.card_bg);
		c.setPadding(dp(16), dp(16), dp(16), dp(16));
		LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
				ViewGroup.LayoutParams.WRAP_CONTENT);
		lp.bottomMargin = dp(16);
		root.addView(c, lp);
		TextView t = new TextView(this);
		t.setText(title);
		t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19);
		t.setTypeface(Typeface.DEFAULT_BOLD);
		t.setTextColor(getResources().getColor(R.color.ohds_text));
		c.addView(t);
		TextView h = new TextView(this);
		h.setText(help);
		h.setTextColor(getResources().getColor(R.color.ohds_text_secondary));
		h.setPadding(0, dp(4), 0, dp(8));
		c.addView(h);
		return c;
	}

	private Button button(int text, int icon, boolean primary, View.OnClickListener l) {
		Button b = new Button(this);
		b.setText(text);
		if (!primary) {
			b.setBackgroundResource(R.drawable.btn_secondary);
			b.setTextColor(getResources().getColorStateList(R.color.btn_secondary_text));
		}
		if (icon != 0) {
			LayoutUtils.setIcon(b, icon);
		}
		LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
				ViewGroup.LayoutParams.WRAP_CONTENT);
		lp.topMargin = dp(8);
		b.setLayoutParams(lp);
		b.setOnClickListener(l);
		return b;
	}

	private void message(String msg) {
		if (!isFinishing()) {
			new AlertDialog.Builder(this).setMessage(msg).setPositiveButton(android.R.string.ok, null).show();
		}
	}
}
