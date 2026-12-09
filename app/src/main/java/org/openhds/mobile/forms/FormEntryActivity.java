package org.openhds.mobile.forms;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.javarosa.core.model.FormIndex;
import org.javarosa.core.model.ValidateOutcome;
import org.javarosa.core.model.data.IAnswerData;
import org.javarosa.form.api.FormEntryCaption;
import org.javarosa.form.api.FormEntryController;
import org.javarosa.form.api.FormEntryPrompt;
import org.openhds.mobile.FormsProviderAPI.FormsColumns;
import org.openhds.mobile.InstanceProviderAPI;
import org.openhds.mobile.InstanceProviderAPI.InstanceColumns;
import org.openhds.mobile.R;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.ContentValues;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.AsyncTask;
import android.os.Bundle;
import android.provider.Settings;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Fills in an OpenHDS form inside the app (replaces opening ODK Collect).
 * Started with ACTION_EDIT on an instance URI from {@link LocalFormsProvider};
 * returns RESULT_OK once the form is saved as complete.
 */
public class FormEntryActivity extends Activity {

	private static final String TAG = "FormEntryActivity";

	/** Intent that opens an instance in this activity (instead of ODK Collect). */
	public static Intent editIntent(Context context, Uri instanceUri) {
		Intent i = new Intent(Intent.ACTION_EDIT, instanceUri);
		i.setClass(context, FormEntryActivity.class);
		return i;
	}

	private Uri instanceUri;
	private File instanceFile;
	private FormSession session;

	private TextView titleView;
	private LinearLayout questionsView;
	private ScrollView scroll;
	private Button backButton;
	private Button nextButton;
	private final List<QuestionWidget> widgets = new ArrayList<QuestionWidget>();
	private QuestionWidget.TextWidget pendingScan;

	@Override
	protected void onCreate(Bundle savedInstanceState) {
		super.onCreate(savedInstanceState);
		getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
		buildLayout();
		instanceUri = getIntent().getData();
		if (instanceUri == null) {
			finish();
			return;
		}
		@SuppressWarnings("deprecation")
		Object retained = getLastNonConfigurationInstance();
		if (retained instanceof Object[]) {
			Object[] r = (Object[]) retained;
			session = (FormSession) r[0];
			instanceFile = (File) r[1];
			showScreen();
		} else {
			new LoadTask().execute();
		}
	}

	@Override
	@SuppressWarnings("deprecation")
	public Object onRetainNonConfigurationInstance() {
		if (session == null) {
			return null;
		}
		saveCurrentAnswers(false);
		return new Object[] { session, instanceFile };
	}

	// ---------------- layout ----------------

	private void buildLayout() {
		LinearLayout root = new LinearLayout(this);
		root.setOrientation(LinearLayout.VERTICAL);
		int pad = dp(16);

		titleView = new TextView(this);
		titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
		titleView.setPadding(pad, dp(8), pad, 0);
		root.addView(titleView);

		scroll = new ScrollView(this);
		questionsView = new LinearLayout(this);
		questionsView.setOrientation(LinearLayout.VERTICAL);
		questionsView.setPadding(pad, pad, pad, pad);
		scroll.addView(questionsView);
		root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

		LinearLayout nav = new LinearLayout(this);
		nav.setPadding(pad, dp(4), pad, dp(8));
		backButton = new Button(this);
		backButton.setText(R.string.form_back);
		nextButton = new Button(this);
		nextButton.setText(R.string.form_next);
		LinearLayout.LayoutParams half = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
		nav.addView(backButton, half);
		nav.addView(nextButton, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
		root.addView(nav);
		setContentView(root);

		backButton.setOnClickListener(new View.OnClickListener() {
			public void onClick(View v) {
				goBack();
			}
		});
		nextButton.setOnClickListener(new View.OnClickListener() {
			public void onClick(View v) {
				goNext();
			}
		});
	}

	private int dp(int v) {
		return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
	}

	// ---------------- loading ----------------

	private class LoadTask extends AsyncTask<Void, Void, String> {
		private ProgressDialog progress;

		@Override
		protected void onPreExecute() {
			progress = ProgressDialog.show(FormEntryActivity.this, null, getString(R.string.form_loading), true, false);
		}

		@Override
		protected String doInBackground(Void... params) {
			try {
				FormStorage.init(FormEntryActivity.this);
				Cursor c = getContentResolver().query(instanceUri, new String[] { InstanceColumns.JR_FORM_ID,
						InstanceColumns.INSTANCE_FILE_PATH, FormsDatabaseHelper.INSTANCE_XML }, null, null, null);
				if (c == null || !c.moveToFirst()) {
					return getString(R.string.form_instance_missing);
				}
				String jrFormId = c.getString(0);
				instanceFile = new File(c.getString(1));
				String savedXml = c.getString(2);
				c.close();

				String formPath = findFormPath(jrFormId);
				if (formPath == null) {
					return getString(R.string.form_definition_missing, jrFormId);
				}
				byte[] data = null;
				if (instanceFile.exists()) {
					FileInputStream in = new FileInputStream(instanceFile);
					data = FormInstaller.readAll(in);
					in.close();
				} else if (savedXml != null) {
					data = savedXml.getBytes("UTF-8");
				}
				// The first time a form is opened, run its preloads (start time, device ID).
				boolean isNew = savedXml == null;
				String deviceId = Settings.Secure.getString(getContentResolver(), Settings.Secure.ANDROID_ID);
				FileInputStream formIn = new FileInputStream(formPath);
				try {
					session = FormSession.open(formIn, data, isNew, deviceId);
				} finally {
					formIn.close();
				}
				session.setLanguageFor(Locale.getDefault().getLanguage());
				return null;
			} catch (Exception e) {
				Log.e(TAG, "Could not load form", e);
				return getString(R.string.form_load_failed) + "\n" + e.getMessage();
			}
		}

		@Override
		protected void onPostExecute(String error) {
			progress.dismiss();
			if (error != null) {
				new AlertDialog.Builder(FormEntryActivity.this).setMessage(error).setCancelable(false)
						.setPositiveButton(android.R.string.ok, new DialogInterface.OnClickListener() {
							public void onClick(DialogInterface d, int w) {
								finish();
							}
						}).show();
				return;
			}
			session.step(true);
			showScreen();
		}
	}

	private String findFormPath(String jrFormId) {
		Cursor c = getContentResolver().query(FormsColumns.CONTENT_URI, new String[] { FormsColumns.FORM_FILE_PATH },
				FormsColumns.JR_FORM_ID + "=?", new String[] { jrFormId }, null);
		try {
			if (c != null && c.moveToFirst()) {
				return c.getString(0);
			}
		} finally {
			if (c != null) {
				c.close();
			}
		}
		return null;
	}

	// ---------------- screens ----------------

	private void showScreen() {
		widgets.clear();
		questionsView.removeAllViews();
		FormEntryController fec = session.getController();
		int event = fec.getModel().getEvent();
		titleView.setText(session.getTitle() + breadcrumb());
		backButton.setEnabled(!isFirstScreen());

		if (event == FormEntryController.EVENT_END_OF_FORM) {
			TextView t = bigText(getString(R.string.form_end_title, session.getTitle()));
			questionsView.addView(t);
			questionsView.addView(normalText(getString(R.string.form_end_message)));
			nextButton.setText(R.string.form_finish);
		} else if (event == FormEntryController.EVENT_PROMPT_NEW_REPEAT) {
			String name = fec.getModel().getCaptionPrompt().getLongText();
			questionsView.addView(bigText(getString(R.string.form_add_repeat, name == null ? "" : name)));
			Button add = new Button(this);
			add.setText(R.string.form_add_repeat_yes);
			add.setOnClickListener(new View.OnClickListener() {
				public void onClick(View v) {
					session.getController().newRepeat();
					session.step(true);
					showScreen();
				}
			});
			questionsView.addView(add);
			nextButton.setText(R.string.form_add_repeat_no);
		} else {
			for (FormEntryPrompt p : session.currentPrompts()) {
				QuestionWidget w = QuestionWidget.create(this, p);
				widgets.add(w);
				questionsView.addView(w);
			}
			nextButton.setText(R.string.form_next);
		}
		scroll.scrollTo(0, 0);
	}

	/** "  ›  Group  ›  Repeat 2" so the user knows where they are. */
	private String breadcrumb() {
		StringBuilder b = new StringBuilder();
		FormEntryCaption[] levels = session.getController().getModel().getCaptionHierarchy();
		if (levels != null) {
			for (int i = 0; i < levels.length - 1; i++) {
				String t = levels[i].getLongText();
				if (t != null && t.length() > 0 && !"-".equals(t)) {
					b.append("  ›  ").append(t);
					if (levels[i].getMultiplicity() >= 0 && levels[i].repeats()) {
						b.append(" ").append(levels[i].getMultiplicity() + 1);
					}
				}
			}
		}
		return b.toString();
	}

	private boolean isFirstScreen() {
		FormEntryController fec = session.getController();
		FormIndex here = fec.getModel().getFormIndex();
		int ev = session.step(false);
		boolean first = ev == FormEntryController.EVENT_BEGINNING_OF_FORM;
		fec.jumpToIndex(here);
		return first;
	}

	private TextView bigText(String s) {
		TextView t = new TextView(this);
		t.setText(s);
		t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
		t.setGravity(Gravity.CENTER_HORIZONTAL);
		t.setPadding(0, dp(24), 0, dp(16));
		return t;
	}

	private TextView normalText(String s) {
		TextView t = new TextView(this);
		t.setText(s);
		t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
		return t;
	}

	// ---------------- barcode scanning ----------------

	void startScan(QuestionWidget.TextWidget widget) {
		pendingScan = widget;
		com.google.zxing.integration.android.IntentIntegrator integrator =
				new com.google.zxing.integration.android.IntentIntegrator(this);
		integrator.setPrompt(getString(R.string.form_scan_prompt));
		integrator.setBeepEnabled(true);
		integrator.setOrientationLocked(false);
		integrator.initiateScan();
	}

	@Override
	protected void onActivityResult(int requestCode, int resultCode, Intent data) {
		com.google.zxing.integration.android.IntentResult r =
				com.google.zxing.integration.android.IntentIntegrator.parseActivityResult(requestCode, resultCode, data);
		if (r != null) {
			if (r.getContents() != null && pendingScan != null) {
				pendingScan.setScannedText(r.getContents());
			}
			pendingScan = null;
			return;
		}
		super.onActivityResult(requestCode, resultCode, data);
	}

	// ---------------- navigation ----------------

	/**
	 * Stores the answers on screen. With {@code validate}, stops at the first
	 * invalid answer and shows the reason under it. Returns true if all were accepted.
	 */
	private boolean saveCurrentAnswers(boolean validate) {
		FormEntryController fec = session.getController();
		boolean ok = true;
		for (QuestionWidget w : widgets) {
			FormEntryPrompt p = w.getPrompt();
			if (p.isReadOnly()) {
				continue;
			}
			w.setError(null);
			IAnswerData answer;
			try {
				answer = w.getAnswer();
			} catch (IllegalArgumentException e) {
				w.setError(e.getMessage());
				ok = false;
				continue;
			}
			if (validate) {
				int r = fec.answerQuestion(p.getIndex(), answer, true);
				if (r == FormEntryController.ANSWER_REQUIRED_BUT_EMPTY) {
					String msg = p.getSpecialFormQuestionText("requiredMsg");
					w.setError(msg != null ? msg : getString(R.string.form_required));
					ok = false;
				} else if (r == FormEntryController.ANSWER_CONSTRAINT_VIOLATED) {
					String msg = p.getConstraintText();
					w.setError(msg != null ? msg : getString(R.string.form_invalid_answer));
					ok = false;
				}
			} else {
				fec.saveAnswer(p.getIndex(), answer, true);
			}
		}
		return ok;
	}

	private void goNext() {
		int event = session.getController().getModel().getEvent();
		if (event == FormEntryController.EVENT_END_OF_FORM) {
			finishForm();
			return;
		}
		if (event != FormEntryController.EVENT_PROMPT_NEW_REPEAT && !saveCurrentAnswers(true)) {
			Toast.makeText(this, R.string.form_fix_errors, Toast.LENGTH_SHORT).show();
			return;
		}
		session.step(true);
		showScreen();
	}

	private void goBack() {
		saveCurrentAnswers(false);
		int ev = session.step(false);
		if (ev == FormEntryController.EVENT_BEGINNING_OF_FORM) {
			session.step(true);
		}
		showScreen();
	}

	@Override
	public void onBackPressed() {
		if (session == null) {
			super.onBackPressed();
			return;
		}
		new AlertDialog.Builder(this).setTitle(session.getTitle())
				.setItems(new CharSequence[] { getString(R.string.form_save_draft), getString(R.string.form_discard),
						getString(android.R.string.cancel) }, new DialogInterface.OnClickListener() {
					public void onClick(DialogInterface d, int which) {
						if (which == 0) {
							saveCurrentAnswers(false);
							if (save(false)) {
								setResult(RESULT_CANCELED);
								finish();
							}
						} else if (which == 1) {
							setResult(RESULT_CANCELED);
							finish();
						}
					}
				}).show();
	}

	private void finishForm() {
		ValidateOutcome outcome = session.validate();
		if (outcome != null) {
			session.getController().jumpToIndex(outcome.failedPrompt);
			showScreen();
			saveCurrentAnswers(true); // shows the reason under the question
			Toast.makeText(this, R.string.form_fix_errors, Toast.LENGTH_LONG).show();
			return;
		}
		session.finalizeInstance();
		if (save(true)) {
			Toast.makeText(this, R.string.form_saved_complete, Toast.LENGTH_SHORT).show();
			setResult(RESULT_OK);
			finish();
		}
	}

	/** Writes the answers to the instance file and SQLite. */
	private boolean save(boolean complete) {
		try {
			byte[] xml = session.serialize();
			instanceFile.getParentFile().mkdirs();
			FileOutputStream out = new FileOutputStream(instanceFile);
			try {
				out.write(xml);
			} finally {
				out.close();
			}
			ContentValues v = new ContentValues();
			v.put(InstanceColumns.STATUS, complete ? InstanceProviderAPI.STATUS_COMPLETE
					: InstanceProviderAPI.STATUS_INCOMPLETE);
			v.put(FormsDatabaseHelper.INSTANCE_XML, new String(xml, "UTF-8"));
			getContentResolver().update(instanceUri, v, null, null);
			return true;
		} catch (Exception e) {
			Log.e(TAG, "Could not save form", e);
			Toast.makeText(this, getString(R.string.form_save_failed) + " " + e.getMessage(), Toast.LENGTH_LONG).show();
			return false;
		}
	}
}
