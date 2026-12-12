package org.openhds.mobile.activity;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.Map;

import org.openhds.mobile.R;
import org.openhds.mobile.forms.FormStorage;
import org.openhds.mobile.utilities.DataTransfer;
import org.openhds.mobile.utilities.LayoutUtils;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.ActivityNotFoundException;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.AsyncTask;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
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

import androidx.core.content.FileProvider;

/**
 * Share all data on this tablet with another tablet: save it as a file, send
 * it by Bluetooth, or share it with Quick Share (or any app), protected by a
 * password. The other tablet imports the file here too.
 */
public class DataTransferActivity extends Activity {

	@Override
	protected void attachBaseContext(android.content.Context base) {
		super.attachBaseContext(org.openhds.mobile.utilities.Translations.wrap(base));
	}


	private static final int REQ_SAVE = 1;
	private static final int REQ_OPEN = 2;
	private static final String MIME = "application/zip";
	private static final String[] BLUETOOTH_PACKAGES = { "com.android.bluetooth", "com.google.android.bluetooth",
			"com.mediatek.bluetooth" };

	private static final int ACTION_SAVE = 0, ACTION_BLUETOOTH = 1, ACTION_SHARE = 2;

	private EditText password, confirm;
	private File lastExport;

	@Override
	protected void onCreate(Bundle state) {
		super.onCreate(state);
		setTitle(R.string.transfer_title);
		if (getActionBar() != null) {
			getActionBar().setDisplayHomeAsUpEnabled(true);
		}
		ScrollView scroll = new ScrollView(this);
		scroll.setBackgroundResource(R.color.ohds_background);
		LinearLayout root = new LinearLayout(this);
		root.setOrientation(LinearLayout.VERTICAL);
		root.setPadding(dp(16), dp(16), dp(16), dp(16));
		scroll.addView(root);

		LinearLayout send = card(root, R.string.transfer_send_title, R.string.transfer_send_help);
		password = new EditText(this);
		password.setHint(R.string.transfer_password);
		password.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
		password.setTypeface(Typeface.DEFAULT);
		send.addView(password);
		confirm = new EditText(this);
		confirm.setHint(R.string.transfer_password_again);
		confirm.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
		confirm.setTypeface(Typeface.DEFAULT);
		send.addView(confirm);
		send.addView(button(R.string.transfer_bluetooth, R.drawable.ic_bluetooth, true, ACTION_BLUETOOTH));
		send.addView(button(R.string.transfer_share, R.drawable.ic_share, true, ACTION_SHARE));
		send.addView(button(R.string.transfer_save, R.drawable.ic_download_teal, false, ACTION_SAVE));

		LinearLayout receive = card(root, R.string.transfer_receive_title, R.string.transfer_receive_help);
		Button open = new Button(this);
		open.setText(R.string.transfer_import);
		LayoutUtils.setIcon(open, R.drawable.ic_upload);
		open.setOnClickListener(new View.OnClickListener() {
			public void onClick(View v) {
				chooseImportFile();
			}
		});
		receive.addView(open);

		setContentView(scroll);
		handleIncoming(getIntent());
	}

	@Override
	protected void onNewIntent(Intent intent) {
		super.onNewIntent(intent);
		handleIncoming(intent);
	}

	/** A file shared to OpenHDS from Files, Bluetooth or Quick Share. */
	private void handleIncoming(Intent i) {
		if (i == null) {
			return;
		}
		Uri uri = null;
		if (Intent.ACTION_SEND.equals(i.getAction())) {
			uri = i.getParcelableExtra(Intent.EXTRA_STREAM);
		} else if (Intent.ACTION_VIEW.equals(i.getAction())) {
			uri = i.getData();
		}
		if (uri != null) {
			askImportPassword(uri);
		}
	}

	@Override
	public boolean onOptionsItemSelected(MenuItem item) {
		if (item.getItemId() == android.R.id.home) {
			finish();
			return true;
		}
		return super.onOptionsItemSelected(item);
	}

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

	private Button button(int text, int icon, boolean primary, final int action) {
		Button b = new Button(this);
		b.setText(text);
		if (!primary) {
			b.setBackgroundResource(R.drawable.btn_secondary);
			b.setTextColor(getResources().getColorStateList(R.color.btn_secondary_text));
		}
		LayoutUtils.setIcon(b, icon);
		LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
				ViewGroup.LayoutParams.WRAP_CONTENT);
		lp.topMargin = dp(8);
		b.setLayoutParams(lp);
		b.setOnClickListener(new View.OnClickListener() {
			public void onClick(View v) {
				startExport(action);
			}
		});
		return b;
	}

	// ---- Export ----

	private void startExport(final int action) {
		final String pw = password.getText().toString();
		if (pw.length() < 4) {
			password.setError(getString(R.string.transfer_password_short));
			return;
		}
		if (!pw.equals(confirm.getText().toString())) {
			confirm.setError(getString(R.string.transfer_password_mismatch));
			return;
		}
		FormStorage.init(this);
		File dir = new File(getCacheDir(), "exports");
		dir.mkdirs();
		// Keep only the newest export: these files hold personal data.
		File[] old = dir.listFiles();
		if (old != null) {
			for (File f : old) {
				f.delete();
			}
		}
		String stamp = new SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(new Date());
		final File out = new File(dir, "openhds-data-" + stamp + ".zip");
		final ProgressDialog pd = progress(R.string.transfer_exporting);
		new AsyncTask<Void, String, Object>() {
			@Override
			protected Object doInBackground(Void... v) {
				try {
					return DataTransfer.export(getContentResolver(), out, pw.toCharArray(),
							getString(R.string.transfer_readme), new DataTransfer.Progress() {
								public void step(String what) {
									publishProgress(what);
								}
							});
				} catch (Exception e) {
					return e;
				}
			}

			@Override
			protected void onProgressUpdate(String... s) {
				pd.setMessage(getString(R.string.transfer_exporting) + "\n" + s[0]);
			}

			@Override
			protected void onPostExecute(Object r) {
				dismiss(pd);
				if (r instanceof Exception) {
					out.delete();
					error(getString(R.string.transfer_export_failed, ((Exception) r).getMessage()));
					return;
				}
				lastExport = out;
				DataTransfer.Result res = (DataTransfer.Result) r;
				Toast.makeText(DataTransferActivity.this,
						getString(R.string.transfer_export_done, res.totalRecords(), res.instances), Toast.LENGTH_LONG)
						.show();
				deliver(action, out);
			}
		}.execute();
	}

	private void deliver(int action, File f) {
		if (action == ACTION_SAVE) {
			Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
			i.addCategory(Intent.CATEGORY_OPENABLE);
			i.setType(MIME);
			i.putExtra(Intent.EXTRA_TITLE, f.getName());
			try {
				startActivityForResult(i, REQ_SAVE);
			} catch (ActivityNotFoundException e) {
				error(getString(R.string.transfer_no_app));
			}
			return;
		}
		Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", f);
		Intent send = new Intent(Intent.ACTION_SEND);
		send.setType(MIME);
		send.putExtra(Intent.EXTRA_STREAM, uri);
		send.putExtra(Intent.EXTRA_SUBJECT, f.getName());
		send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
		if (action == ACTION_BLUETOOTH) {
			for (String pkg : BLUETOOTH_PACKAGES) {
				Intent bt = new Intent(send);
				bt.setPackage(pkg);
				if (bt.resolveActivity(getPackageManager()) != null) {
					try {
						startActivity(bt);
						return;
					} catch (ActivityNotFoundException ignored) {
					}
				}
			}
			Toast.makeText(this, R.string.transfer_bluetooth_fallback, Toast.LENGTH_LONG).show();
		}
		Intent chooser = Intent.createChooser(send, getString(R.string.transfer_share));
		if (Build.VERSION.SDK_INT >= 24) {
			// This screen can receive files too; don't offer sending the file to ourselves.
			chooser.putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS,
					new android.content.ComponentName[] { new android.content.ComponentName(this, DataTransferActivity.class) });
		}
		try {
			startActivity(chooser);
		} catch (ActivityNotFoundException e) {
			error(getString(R.string.transfer_no_app));
		}
	}

	@Override
	protected void onActivityResult(int request, int result, Intent data) {
		super.onActivityResult(request, result, data);
		if (result != RESULT_OK || data == null || data.getData() == null) {
			return;
		}
		if (request == REQ_SAVE && lastExport != null) {
			try {
				OutputStream out = getContentResolver().openOutputStream(data.getData());
				InputStream in = new FileInputStream(lastExport);
				byte[] buf = new byte[16 * 1024];
				int n;
				while ((n = in.read(buf)) > 0) {
					out.write(buf, 0, n);
				}
				in.close();
				out.close();
				Toast.makeText(this, R.string.transfer_saved, Toast.LENGTH_LONG).show();
			} catch (Exception e) {
				error(getString(R.string.transfer_export_failed, e.getMessage()));
			}
		} else if (request == REQ_OPEN) {
			askImportPassword(data.getData());
		}
	}

	// ---- Import ----

	private void chooseImportFile() {
		Intent i = new Intent(Build.VERSION.SDK_INT >= 19 ? Intent.ACTION_OPEN_DOCUMENT : Intent.ACTION_GET_CONTENT);
		i.addCategory(Intent.CATEGORY_OPENABLE);
		i.setType("*/*");
		try {
			startActivityForResult(i, REQ_OPEN);
		} catch (ActivityNotFoundException e) {
			error(getString(R.string.transfer_no_app));
		}
	}

	private void askImportPassword(final Uri uri) {
		final EditText pw = new EditText(this);
		pw.setHint(R.string.transfer_password);
		pw.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
		pw.setTypeface(Typeface.DEFAULT);
		LinearLayout box = new LinearLayout(this);
		box.setPadding(dp(24), dp(8), dp(24), 0);
		box.addView(pw, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
				ViewGroup.LayoutParams.WRAP_CONTENT));
		new AlertDialog.Builder(this).setTitle(R.string.transfer_import_title)
				.setMessage(R.string.transfer_import_message).setView(box)
				.setPositiveButton(R.string.transfer_import, new DialogInterface.OnClickListener() {
					public void onClick(DialogInterface d, int w) {
						runImport(uri, pw.getText().toString());
					}
				}).setNegativeButton(R.string.cancel_lbl, null).show();
	}

	private void runImport(final Uri uri, final String pw) {
		FormStorage.init(this);
		final ProgressDialog pd = progress(R.string.transfer_importing);
		new AsyncTask<Void, String, Object>() {
			@Override
			protected Object doInBackground(Void... v) {
				InputStream in = null;
				try {
					in = getContentResolver().openInputStream(uri);
					return DataTransfer.importFile(getContentResolver(), in, pw.toCharArray(),
							new DataTransfer.Progress() {
								public void step(String what) {
									publishProgress(what);
								}
							});
				} catch (Exception e) {
					return e;
				} finally {
					try {
						if (in != null) {
							in.close();
						}
					} catch (Exception ignored) {
					}
				}
			}

			@Override
			protected void onProgressUpdate(String... s) {
				pd.setMessage(getString(R.string.transfer_importing) + "\n" + s[0]);
			}

			@Override
			protected void onPostExecute(Object r) {
				dismiss(pd);
				if (r instanceof DataTransfer.WrongPasswordException) {
					error(getString(R.string.transfer_wrong_password));
				} else if (r instanceof Exception) {
					error(getString(R.string.transfer_import_failed, ((Exception) r).getMessage()));
				} else {
					showImportResult((DataTransfer.Result) r);
				}
			}
		}.execute();
	}

	private void showImportResult(DataTransfer.Result r) {
		StringBuilder sb = new StringBuilder();
		sb.append(getString(R.string.transfer_import_summary, r.totalRecords(), r.totalSkipped(), r.instances,
				r.instancesSkipped, r.blankForms));
		sb.append("\n");
		for (Map.Entry<String, int[]> e : r.tables.entrySet()) {
			if (e.getValue()[0] + e.getValue()[1] > 0) {
				sb.append("\n").append(getString(R.string.transfer_import_table, e.getKey(), e.getValue()[0],
						e.getValue()[1]));
			}
		}
		new AlertDialog.Builder(this).setTitle(R.string.transfer_import_done).setMessage(sb.toString())
				.setPositiveButton(android.R.string.ok, null).show();
	}

	// ---- Dialog helpers ----

	private ProgressDialog progress(int msg) {
		ProgressDialog pd = new ProgressDialog(this);
		pd.setMessage(getString(msg));
		pd.setCancelable(false);
		pd.show();
		return pd;
	}

	private void dismiss(ProgressDialog pd) {
		if (pd.isShowing() && !isFinishing()) {
			pd.dismiss();
		}
	}

	private void error(String msg) {
		if (isFinishing()) {
			return;
		}
		new AlertDialog.Builder(this).setMessage(msg).setPositiveButton(android.R.string.ok, null).show();
	}
}
