package org.openhds.mobile.forms;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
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
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.Menu;
import android.view.MenuItem;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.Animation;
import android.view.animation.TranslateAnimation;
import android.widget.ArrayAdapter;
import android.widget.ListView;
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

	@Override
	protected void attachBaseContext(android.content.Context base) {
		super.attachBaseContext(org.openhds.mobile.utilities.Translations.wrap(base));
	}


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
	/** True when this form was already sent; its next save gets a new instanceID. */
	private boolean wasSubmitted;
	/** The instanceID the server already has for this form. */
	private String sentInstanceId;

	private TextView titleView;
	private LinearLayout questionsView;
	private ScrollView scroll;
	private Button backButton;
	private Button nextButton;
	private final List<QuestionWidget> widgets = new ArrayList<QuestionWidget>();
	private QuestionWidget.TextWidget pendingScan;
	/** The image question waiting for the camera or gallery (its key), kept across activity restarts. */
	private String pendingImageKey;
	private static final int REQUEST_PHOTO = 0x5101;
	private static final int REQUEST_PICK_IMAGE = 0x5102;
	private GestureDetector swipeDetector;

	/** Note from the data manager when this form was returned to the field, else null. */
	private String returnedNote;
	private String returnedFields;

	/** Set once the field worker has seen the possible-duplicates warning (or there were none). */
	private boolean duplicatesChecked;
	/** Set once the consistency checks passed or the field worker confirmed the warnings. */
	private boolean consistencyChecked;
	/** Opened for the first time (prefilled by OpenHDS, not yet saved by the field worker). */
	private boolean isNewForm;

	private static final int MENU_SAVE_DRAFT = 1;
	private static final int MENU_GO_TO = 2;
	private static final int MENU_LANGUAGE = 3;

	@Override
	protected void onCreate(Bundle savedInstanceState) {
		super.onCreate(savedInstanceState);
		if (savedInstanceState != null) {
			pendingImageKey = savedInstanceState.getString("pendingImageKey");
		}
		getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
		buildLayout();
		swipeDetector = new GestureDetector(this, new SwipeListener());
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
			wasSubmitted = (Boolean) r[2];
			sentInstanceId = (String) r[3];
			returnedNote = (String) r[4];
			showReturnedSubtitle();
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
		return new Object[] { session, instanceFile, wasSubmitted, sentInstanceId, returnedNote };
	}

	// ---------------- layout ----------------

	private void buildLayout() {
		LinearLayout root = new LinearLayout(this);
		root.setOrientation(LinearLayout.VERTICAL);
		int pad = dp(16);

		titleView = new TextView(this);
		titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
		titleView.setTextColor(getResources().getColor(R.color.ohds_primary));
		titleView.setTypeface(null, android.graphics.Typeface.BOLD);
		titleView.setPadding(pad, dp(12), pad, 0);
		root.addView(titleView);

		scroll = new ScrollView(this);
		questionsView = new LinearLayout(this);
		questionsView.setOrientation(LinearLayout.VERTICAL);
		questionsView.setPadding(dp(20), dp(20), dp(20), dp(20));
		questionsView.setBackgroundResource(R.drawable.card_bg);
		android.widget.FrameLayout.LayoutParams cardLp = new android.widget.FrameLayout.LayoutParams(
				ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
		cardLp.setMargins(pad, dp(10), pad, dp(10));
		scroll.addView(questionsView, cardLp);
		root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

		LinearLayout nav = new LinearLayout(this);
		nav.setPadding(pad, dp(4), pad, dp(8));
		backButton = new Button(this);
		backButton.setText(R.string.form_back);
		backButton.setBackgroundResource(R.drawable.btn_secondary);
		backButton.setTextColor(getResources().getColorStateList(R.color.btn_secondary_text));
		nextButton = new Button(this);
		nextButton.setText(R.string.form_next);
		LinearLayout.LayoutParams half = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
		nav.addView(backButton, half);
		LinearLayout.LayoutParams nextLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
		nextLp.leftMargin = dp(12);
		nav.addView(nextButton, nextLp);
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
						InstanceColumns.INSTANCE_FILE_PATH, FormsDatabaseHelper.INSTANCE_XML, InstanceColumns.STATUS,
						FormsDatabaseHelper.RETURNED_NOTE, FormsDatabaseHelper.RETURNED_FIELDS },
						null, null, null);
				if (c == null || !c.moveToFirst()) {
					return getString(R.string.form_instance_missing);
				}
				String jrFormId = c.getString(0);
				instanceFile = new File(c.getString(1));
				String savedXml = c.getString(2);
				boolean returned = InstanceProviderAPI.STATUS_RETURNED.equals(c.getString(3));
				// A returned form was already sent once: saving it gives it a new instanceID.
				wasSubmitted = returned || InstanceProviderAPI.STATUS_SUBMITTED.equals(c.getString(3));
				returnedNote = c.isNull(4) ? null : c.getString(4);
				returnedFields = c.isNull(5) ? null : c.getString(5);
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
				if (wasSubmitted && data != null) {
					java.util.regex.Matcher m = java.util.regex.Pattern
							.compile("<instanceID>\\s*([^<\\s]+)\\s*</instanceID>").matcher(new String(data, "UTF-8"));
					sentInstanceId = m.find() ? m.group(1) : null;
				}
				// The first time a form is opened, run its preloads (start time, device ID).
				boolean isNew = savedXml == null;
				isNewForm = isNew;
				String deviceId = Settings.Secure.getString(getContentResolver(), Settings.Secure.ANDROID_ID);
				FileInputStream formIn = new FileInputStream(formPath);
				try {
					session = FormSession.open(formIn, data, isNew, deviceId);
				} finally {
					formIn.close();
				}
				session.applyPreferredLanguage(FormEntryActivity.this);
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
			showReturnedNote();
			if (isNewForm) {
				new AlreadyRecordedTask().execute();
			}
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
		FormEntryController fec = session.getController();
		if (fec.getModel().getEvent() == FormEntryController.EVENT_END_OF_FORM) {
			return "";
		}
		String path = session.pathOf(fec.getModel().getFormIndex());
		return path.length() == 0 ? "" : "  ›  " + path;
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

	// ---------------- photos and signatures ----------------

	@Override
	protected void onSaveInstanceState(Bundle out) {
		super.onSaveInstanceState(out);
		out.putString("pendingImageKey", pendingImageKey);
	}

	/** A file saved next to this form (photo or signature), or null before the form is loaded. */
	File mediaFile(String name) {
		return instanceFile == null ? null : new File(instanceFile.getParentFile(), new File(name).getName());
	}

	void startSignature(final QuestionWidget.ImageWidget widget) {
		SignaturePad.show(this, new SignaturePad.Listener() {
			public void onSigned(android.graphics.Bitmap b) {
				String name = "signature_" + System.currentTimeMillis() + ".png";
				try {
					File f = mediaFile(name);
					f.getParentFile().mkdirs();
					FileOutputStream out = new FileOutputStream(f);
					try {
						b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out);
					} finally {
						out.close();
					}
					widget.setFile(name);
					widget.setError(null);
				} catch (IOException e) {
					Log.e(TAG, "Could not save the signature", e);
					Toast.makeText(FormEntryActivity.this, getString(R.string.form_save_failed) + " " + e.getMessage(),
							Toast.LENGTH_LONG).show();
				}
			}
		});
	}

	private File cameraFile() {
		File dir = new File(getCacheDir(), "camera");
		dir.mkdirs();
		return new File(dir, "photo.jpg");
	}

	private QuestionWidget.ImageWidget waitingForCamera;

	@Override
	public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
		super.onRequestPermissionsResult(requestCode, permissions, results);
		if (requestCode == REQUEST_PHOTO && waitingForCamera != null) {
			QuestionWidget.ImageWidget w = waitingForCamera;
			waitingForCamera = null;
			if (results.length > 0 && results[0] == android.content.pm.PackageManager.PERMISSION_GRANTED) {
				startPhoto(w, false);
			} else {
				Toast.makeText(this, R.string.form_no_camera, Toast.LENGTH_LONG).show();
			}
		}
	}

	void startPhoto(QuestionWidget.ImageWidget widget, boolean fromGallery) {
		// The app lists the camera permission (QR scanning), so the camera app needs it granted first.
		if (!fromGallery && android.os.Build.VERSION.SDK_INT >= 23
				&& checkSelfPermission(android.Manifest.permission.CAMERA) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
			waitingForCamera = widget;
			requestPermissions(new String[] { android.Manifest.permission.CAMERA }, REQUEST_PHOTO);
			return;
		}
		pendingImageKey = widget.key();
		// The camera app can push this screen out of memory: keep the answers so far.
		saveCurrentAnswers(false);
		save(false);
		Intent i;
		if (fromGallery) {
			i = new Intent(Intent.ACTION_GET_CONTENT);
			i.setType("image/*");
			i.addCategory(Intent.CATEGORY_OPENABLE);
		} else {
			File f = cameraFile();
			f.delete();
			Uri out = androidx.core.content.FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", f);
			i = new Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE);
			i.putExtra(android.provider.MediaStore.EXTRA_OUTPUT, out);
			i.setClipData(android.content.ClipData.newRawUri(null, out));
			i.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
		}
		try {
			startActivityForResult(i, fromGallery ? REQUEST_PICK_IMAGE : REQUEST_PHOTO);
		} catch (RuntimeException e) {
			pendingImageKey = null;
			Toast.makeText(this, fromGallery ? R.string.form_no_gallery : R.string.form_no_camera, Toast.LENGTH_LONG).show();
		}
	}

	private QuestionWidget.ImageWidget findImageWidget(String key) {
		for (QuestionWidget w : widgets) {
			if (w instanceof QuestionWidget.ImageWidget && ((QuestionWidget.ImageWidget) w).key().equals(key)) {
				return (QuestionWidget.ImageWidget) w;
			}
		}
		return null;
	}

	/** Copies a photo next to the form as a JPEG of at most 1600 px, so uploads stay small. */
	private void storePhoto(final Uri source, final String key) {
		new AsyncTask<Void, Void, String>() {
			@Override
			protected String doInBackground(Void... v) {
				File tmp = new File(getCacheDir(), "camera/in.jpg");
				try {
					if (source != null) {
						InputStream in = getContentResolver().openInputStream(source);
						FileOutputStream o = new FileOutputStream(tmp);
						try {
							byte[] buf = new byte[16384];
							int n;
							while ((n = in.read(buf)) > 0) {
								o.write(buf, 0, n);
							}
						} finally {
							in.close();
							o.close();
						}
					} else {
						tmp = cameraFile();
					}
					android.graphics.Bitmap b = QuestionWidget.ImageWidget.decode(tmp, 1600);
					if (b == null) {
						return null;
					}
					int max = Math.max(b.getWidth(), b.getHeight());
					if (max > 1600) {
						float s = 1600f / max;
						b = android.graphics.Bitmap.createScaledBitmap(b, Math.round(b.getWidth() * s),
								Math.round(b.getHeight() * s), true);
					}
					String name = "photo_" + System.currentTimeMillis() + ".jpg";
					File f = mediaFile(name);
					f.getParentFile().mkdirs();
					FileOutputStream out = new FileOutputStream(f);
					try {
						b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, out);
					} finally {
						out.close();
					}
					return name;
				} catch (Exception e) {
					Log.e(TAG, "Could not keep the photo", e);
					return null;
				} finally {
					new File(getCacheDir(), "camera/in.jpg").delete();
					cameraFile().delete();
				}
			}

			@Override
			protected void onPostExecute(String name) {
				if (name == null) {
					Toast.makeText(FormEntryActivity.this, R.string.form_photo_failed, Toast.LENGTH_LONG).show();
					return;
				}
				QuestionWidget.ImageWidget w = findImageWidget(key);
				if (w != null) {
					w.setFile(name);
					w.setError(null);
				}
			}
		}.execute();
	}

	/** Deletes photos and signatures that the finished form no longer uses. */
	private void removeUnusedMedia(byte[] xml) {
		File dir = instanceFile.getParentFile();
		File[] files = dir == null ? null : dir.listFiles();
		if (files == null) {
			return;
		}
		String text;
		try {
			text = new String(xml, "UTF-8");
		} catch (IOException e) {
			return;
		}
		for (File f : files) {
			if (f.equals(instanceFile) || f.getName().endsWith(".xml")) {
				continue;
			}
			if (!text.contains(">" + f.getName() + "<")) {
				f.delete();
			}
		}
	}

	@Override
	protected void onActivityResult(int requestCode, int resultCode, Intent data) {
		if (requestCode == REQUEST_PHOTO || requestCode == REQUEST_PICK_IMAGE) {
			String key = pendingImageKey;
			pendingImageKey = null;
			if (resultCode == RESULT_OK && key != null) {
				Uri src = requestCode == REQUEST_PICK_IMAGE ? (data == null ? null : data.getData()) : null;
				if (requestCode == REQUEST_PHOTO || src != null) {
					storePhoto(src, key);
				}
			}
			return;
		}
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

	// ---------------- swipe ----------------

	@Override
	public boolean dispatchTouchEvent(MotionEvent ev) {
		// Look at every touch first so a swipe works on top of text boxes and the scroll view.
		if (session != null && swipeDetector.onTouchEvent(ev)) {
			MotionEvent cancel = MotionEvent.obtain(ev);
			cancel.setAction(MotionEvent.ACTION_CANCEL);
			super.dispatchTouchEvent(cancel);
			cancel.recycle();
			return true;
		}
		return super.dispatchTouchEvent(ev);
	}

	private class SwipeListener extends GestureDetector.SimpleOnGestureListener {
		@Override
		public boolean onFling(MotionEvent e1, MotionEvent e2, float vx, float vy) {
			if (e1 == null || e2 == null) {
				return false;
			}
			float dx = e2.getX() - e1.getX();
			float dy = e2.getY() - e1.getY();
			// A clear sideways swipe: long enough, fast enough, and much more sideways than up/down.
			if (Math.abs(dx) < dp(100) || Math.abs(dx) < Math.abs(dy) * 2 || Math.abs(vx) < dp(300)) {
				return false;
			}
			if (dx < 0) {
				goNext();
			} else if (backButton.isEnabled()) {
				goBack();
			}
			return true;
		}
	}

	/** Slides the new screen in from the side it came from. */
	private void slideIn(boolean forward) {
		Animation a = new TranslateAnimation(Animation.RELATIVE_TO_PARENT, forward ? 1f : -1f,
				Animation.RELATIVE_TO_PARENT, 0f, Animation.RELATIVE_TO_PARENT, 0f, Animation.RELATIVE_TO_PARENT, 0f);
		a.setDuration(200);
		scroll.startAnimation(a);
	}

	// ---------------- menu: save draft, go to question ----------------

	@Override
	public boolean onCreateOptionsMenu(Menu menu) {
		menu.add(0, MENU_SAVE_DRAFT, 0, R.string.form_menu_save_draft)
				.setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS | MenuItem.SHOW_AS_ACTION_WITH_TEXT);
		menu.add(0, MENU_GO_TO, 1, R.string.form_menu_go_to)
				.setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS | MenuItem.SHOW_AS_ACTION_WITH_TEXT);
		menu.add(0, MENU_LANGUAGE, 2, R.string.form_menu_language).setIcon(R.drawable.ic_language)
				.setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS | MenuItem.SHOW_AS_ACTION_WITH_TEXT);
		return true;
	}

	@Override
	public boolean onOptionsItemSelected(MenuItem item) {
		if (session == null) {
			return true;
		}
		if (item.getItemId() == MENU_SAVE_DRAFT) {
			saveCurrentAnswers(false);
			if (save(false)) {
				Toast.makeText(this, R.string.form_draft_saved, Toast.LENGTH_SHORT).show();
			}
			return true;
		}
		if (item.getItemId() == MENU_GO_TO) {
			showQuestionList();
			return true;
		}
		if (item.getItemId() == MENU_LANGUAGE) {
			chooseLanguage();
			return true;
		}
		return super.onOptionsItemSelected(item);
	}

	/** Lets the data collector pick one of the form's translations; the choice is remembered. */
	private void chooseLanguage() {
		final String[] langs = session.getLanguages();
		if (langs.length < 2) {
			new AlertDialog.Builder(this).setMessage(R.string.form_language_only_one)
					.setPositiveButton(android.R.string.ok, null).show();
			return;
		}
		int current = java.util.Arrays.asList(langs).indexOf(session.getLanguage());
		new AlertDialog.Builder(this).setTitle(R.string.form_menu_language)
				.setSingleChoiceItems(langs, current, new DialogInterface.OnClickListener() {
					public void onClick(DialogInterface d, int which) {
						d.dismiss();
						saveCurrentAnswers(false);
						session.setLanguage(langs[which]);
						android.preference.PreferenceManager.getDefaultSharedPreferences(FormEntryActivity.this)
								.edit().putString(FormSession.PREF_FORM_LANGUAGE, langs[which]).commit();
						showScreen();
					}
				}).setNegativeButton(R.string.cancel_lbl, null).show();
	}

	/** Lists every question with its answer; tapping one jumps there. */
	private void showQuestionList() {
		saveCurrentAnswers(false);
		final List<FormSession.JumpItem> items = session.questionList(this);
		FormIndex here = session.getController().getModel().getFormIndex();
		int current = 0;
		for (int i = 0; i < items.size(); i++) {
			if (items.get(i).index.compareTo(here) <= 0) {
				current = i;
			}
		}
		final String noAnswer = getString(R.string.form_no_answer);
		ArrayAdapter<FormSession.JumpItem> adapter = new ArrayAdapter<FormSession.JumpItem>(this,
				android.R.layout.simple_list_item_2, android.R.id.text1, items) {
			@Override
			public View getView(int position, View convertView, ViewGroup parent) {
				View v = super.getView(position, convertView, parent);
				FormSession.JumpItem it = getItem(position);
				TextView t1 = (TextView) v.findViewById(android.R.id.text1);
				TextView t2 = (TextView) v.findViewById(android.R.id.text2);
				t1.setText(it.path.length() > 0 ? it.path + "  ›  " + it.label : it.label);
				t2.setText(it.answer == null || it.answer.length() == 0 ? noAnswer : it.answer);
				return v;
			}
		};
		ListView list = new ListView(this);
		list.setAdapter(adapter);
		list.setSelection(Math.max(0, current - 2));
		final AlertDialog dialog = new AlertDialog.Builder(this).setTitle(R.string.form_menu_go_to).setView(list)
				.setPositiveButton(R.string.form_go_to_end, new DialogInterface.OnClickListener() {
					public void onClick(DialogInterface d, int w) {
						session.jumpToEnd();
						showScreen();
					}
				}).setNegativeButton(android.R.string.cancel, null).create();
		list.setOnItemClickListener(new android.widget.AdapterView.OnItemClickListener() {
			public void onItemClick(android.widget.AdapterView<?> parent, View view, int position, long id) {
				dialog.dismiss();
				session.jumpTo(items.get(position).index);
				showScreen();
			}
		});
		dialog.show();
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
		slideIn(true);
	}

	private void goBack() {
		saveCurrentAnswers(false);
		int ev = session.step(false);
		if (ev == FormEntryController.EVENT_BEGINNING_OF_FORM) {
			session.step(true);
		}
		showScreen();
		slideIn(false);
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
		if (!consistencyChecked) {
			new ConsistencyTask().execute();
			return;
		}
		if (!duplicatesChecked && registersPerson()) {
			new DuplicateTask().execute();
			return;
		}
		session.finalizeInstance();
		if (save(true)) {
			Toast.makeText(this, R.string.form_saved_complete, Toast.LENGTH_SHORT).show();
			org.openhds.mobile.utilities.AutoSend.sendSoon(this);
			setResult(RESULT_OK);
			finish();
		}
	}

	/** True for forms that add a new person: they have first name and sex, and are not corrections. */
	private boolean registersPerson() {
		String id = session.getFormId();
		if (id != null && id.contains("correction")) {
			return false;
		}
		if (session.valueOf("firstName") == null || session.valueOf("gender") == null) {
			return false;
		}
		// An internal in-migration moves a person who is already registered.
		String type = session.valueOf("migrationType");
		return type == null || !type.toUpperCase(java.util.Locale.ROOT).startsWith("INTERNAL");
	}

	private class DuplicateTask extends AsyncTask<Void, Void, java.util.List<org.openhds.mobile.utilities.DuplicateCheck.Match>> {
		@Override
		protected java.util.List<org.openhds.mobile.utilities.DuplicateCheck.Match> doInBackground(Void... v) {
			java.util.Date dob = org.openhds.mobile.database.CorrectionUpdate.parseTabletDate(session.valueOf("dateOfBirth"));
			String last = session.valueOf("lastName");
			return org.openhds.mobile.utilities.DuplicateCheck.find(FormEntryActivity.this, session.valueOf("firstName"),
					last, session.valueOf("gender"), dob, firstNonNull(session.valueOf("individualId"), session.valueOf("childId")));
		}

		@Override
		protected void onPostExecute(java.util.List<org.openhds.mobile.utilities.DuplicateCheck.Match> matches) {
			if (isFinishing()) {
				return;
			}
			if (matches.isEmpty()) {
				duplicatesChecked = true;
				finishForm();
				return;
			}
			StringBuilder msg = new StringBuilder(getString(R.string.dup_message, session.valueOf("firstName")
					+ (session.valueOf("lastName") != null ? " " + session.valueOf("lastName") : "")));
			for (org.openhds.mobile.utilities.DuplicateCheck.Match m : matches) {
				msg.append("\n\n• ").append(m.firstName).append(m.lastName != null ? " " + m.lastName : "")
						.append(" (").append(m.extId).append(")\n   ")
						.append(getString(R.string.dup_details, "F".equals(m.gender) ? getString(R.string.dup_female)
								: getString(R.string.dup_male),
								m.dob == null ? "?" : org.openhds.mobile.utilities.EthiopianCalendar.display(FormEntryActivity.this, m.dob),
								m.residence == null ? "?" : m.residence));
				if ("DTH".equals(m.endType)) {
					msg.append(" · ").append(getString(R.string.dup_dead));
				} else if ("OMG".equals(m.endType)) {
					msg.append(" · ").append(getString(R.string.dup_moved_out));
				}
			}
			msg.append("\n\n").append(getString(R.string.dup_advice));
			new AlertDialog.Builder(FormEntryActivity.this).setTitle(R.string.dup_title).setMessage(msg.toString())
					.setNegativeButton(R.string.dup_go_back, null)
					.setPositiveButton(R.string.dup_different, new DialogInterface.OnClickListener() {
						public void onClick(DialogInterface d, int w) {
							duplicatesChecked = true;
							finishForm();
						}
					}).show();
		}
	}

	private static final String[] CHECK_FIELDS = { "dateOfBirth", "dateOfDeath", "dateOfMigration", "recordedDate",
			"visitDate", "individualId", "motherId", "fatherId", "visitId" };

	private java.util.Map<String, String> checkValues() {
		java.util.Map<String, String> values = new java.util.HashMap<String, String>();
		for (String k : CHECK_FIELDS) {
			String val = session.valueOf(k);
			if (val != null) {
				values.put(k, val);
			}
		}
		return values;
	}

	/** Message text for a problem: question labels for field names, E.C. dates when that calendar is on. */
	private String problemText(org.openhds.mobile.utilities.ConsistencyCheck.Problem p) {
		Object[] args = p.args.clone();
		if ((p.message == R.string.chk_future || p.message == R.string.chk_before_birth) && args.length > 0) {
			args[0] = session.questionLabel(String.valueOf(args[0]));
		}
		if (args.length > 1 && (p.message == R.string.evt_death || p.message == R.string.evt_outmigration
				|| p.message == R.string.evt_outcome || p.message == R.string.evt_observation)) {
			args[1] = org.openhds.mobile.utilities.EthiopianCalendar.display(this, String.valueOf(args[1]));
		}
		return getString(p.message, args);
	}

	/** For a new form: warns at once when the server already has this event (e.g. from another tablet). */
	private class AlreadyRecordedTask extends AsyncTask<Void, Void, java.util.List<org.openhds.mobile.utilities.ConsistencyCheck.Problem>> {
		@Override
		protected java.util.List<org.openhds.mobile.utilities.ConsistencyCheck.Problem> doInBackground(Void... v) {
			return org.openhds.mobile.utilities.ConsistencyCheck.alreadyRecorded(session.getFormId(), checkValues(),
					new TabletPeople());
		}

		@Override
		protected void onPostExecute(java.util.List<org.openhds.mobile.utilities.ConsistencyCheck.Problem> problems) {
			if (isFinishing() || problems.isEmpty()) {
				return;
			}
			StringBuilder msg = new StringBuilder(getString(R.string.evt_intro));
			for (org.openhds.mobile.utilities.ConsistencyCheck.Problem p : problems) {
				msg.append("\n\n• ").append(problemText(p));
			}
			new AlertDialog.Builder(FormEntryActivity.this).setTitle(R.string.evt_title).setMessage(msg.toString())
					.setPositiveButton(R.string.evt_continue, null)
					.setNegativeButton(R.string.evt_close, new DialogInterface.OnClickListener() {
						public void onClick(DialogInterface d, int w) {
							setResult(RESULT_CANCELED);
							finish();
						}
					}).show();
		}
	}

	private class ConsistencyTask extends AsyncTask<Void, Void, java.util.List<org.openhds.mobile.utilities.ConsistencyCheck.Problem>> {
		@Override
		protected java.util.List<org.openhds.mobile.utilities.ConsistencyCheck.Problem> doInBackground(Void... v) {
			return org.openhds.mobile.utilities.ConsistencyCheck.check(session.getFormId(), checkValues(),
					new TabletPeople(), org.openhds.mobile.utilities.ConsistencyCheck.Limits.from(FormEntryActivity.this),
					new java.util.Date());
		}

		@Override
		protected void onPostExecute(java.util.List<org.openhds.mobile.utilities.ConsistencyCheck.Problem> problems) {
			if (isFinishing()) {
				return;
			}
			if (problems.isEmpty()) {
				consistencyChecked = true;
				finishForm();
				return;
			}
			boolean anyError = false;
			for (org.openhds.mobile.utilities.ConsistencyCheck.Problem p : problems) {
				anyError |= p.error;
			}
			StringBuilder msg = new StringBuilder(getString(anyError ? R.string.chk_errors_intro : R.string.chk_warnings_intro));
			for (org.openhds.mobile.utilities.ConsistencyCheck.Problem p : problems) {
				if (anyError && !p.error) {
					continue; // show the impossible answers first
				}
				msg.append("\n\n• ").append(problemText(p));
			}
			AlertDialog.Builder b = new AlertDialog.Builder(FormEntryActivity.this)
					.setTitle(anyError ? R.string.chk_errors_title : R.string.chk_warnings_title)
					.setMessage(msg.toString());
			if (anyError) {
				b.setPositiveButton(R.string.chk_go_back, null);
			} else {
				b.setNegativeButton(R.string.chk_go_back, null).setPositiveButton(R.string.chk_confirm,
						new DialogInterface.OnClickListener() {
							public void onClick(DialogInterface d, int w) {
								consistencyChecked = true;
								finishForm();
							}
						});
			}
			b.show();
		}
	}

	/** People synced to the tablet, for the consistency checks. */
	private class TabletPeople implements org.openhds.mobile.utilities.ConsistencyCheck.People {
		private java.util.Map<String, ?> pending;

		public org.openhds.mobile.utilities.ConsistencyCheck.Person get(String extId) {
			android.database.Cursor c = getContentResolver().query(org.openhds.mobile.OpenHDS.Individuals.CONTENT_ID_URI_BASE,
					new String[] { org.openhds.mobile.OpenHDS.Individuals.COLUMN_INDIVIDUAL_GENDER,
							org.openhds.mobile.OpenHDS.Individuals.COLUMN_INDIVIDUAL_DOB,
							org.openhds.mobile.OpenHDS.Individuals.COLUMN_RESIDENCE_END_TYPE },
					org.openhds.mobile.OpenHDS.Individuals.COLUMN_INDIVIDUAL_EXTID + "=?", new String[] { extId }, null);
			if (c == null) {
				return null;
			}
			try {
				if (!c.moveToFirst()) {
					return null;
				}
				org.openhds.mobile.utilities.ConsistencyCheck.Person p = new org.openhds.mobile.utilities.ConsistencyCheck.Person();
				p.gender = c.getString(0);
				p.dob = org.openhds.mobile.database.CorrectionUpdate.parseTabletDate(c.getString(1));
				p.endType = c.getString(2);
				return p;
			} finally {
				c.close();
			}
		}

		public java.util.List<org.openhds.mobile.utilities.ConsistencyCheck.Event> events(String extId) {
			java.util.List<org.openhds.mobile.utilities.ConsistencyCheck.Event> out = new java.util.ArrayList<org.openhds.mobile.utilities.ConsistencyCheck.Event>();
			android.database.Cursor c = getContentResolver().query(org.openhds.mobile.OpenHDS.Events.CONTENT_ID_URI_BASE,
					new String[] { org.openhds.mobile.OpenHDS.Events.COLUMN_TYPE, org.openhds.mobile.OpenHDS.Events.COLUMN_DATE,
							org.openhds.mobile.OpenHDS.Events.COLUMN_VISIT },
					org.openhds.mobile.OpenHDS.Events.COLUMN_INDIVIDUAL + "=?", new String[] { extId },
					org.openhds.mobile.OpenHDS.Events.COLUMN_DATE);
			if (c == null) {
				return out;
			}
			try {
				while (c.moveToNext()) {
					out.add(new org.openhds.mobile.utilities.ConsistencyCheck.Event(c.getString(0), c.getString(1), c.getString(2)));
				}
			} finally {
				c.close();
			}
			return out;
		}

		public boolean hasPendingPregnancy(String motherId) {
			if (pending == null) {
				pending = PregnancyTracker.pending(getContentResolver());
			}
			return pending.containsKey(motherId);
		}
	}

	private static String firstNonNull(String a, String b) {
		return a != null ? a : b;
	}

	private void showReturnedSubtitle() {
		if (returnedNote != null && getActionBar() != null) {
			getActionBar().setSubtitle(getString(R.string.returned_subtitle, returnedNote));
		}
	}

	/** For a form returned to the field: shows the data manager's note and the questions to check. */
	private void showReturnedNote() {
		if (returnedNote == null) {
			return;
		}
		showReturnedSubtitle();
		StringBuilder msg = new StringBuilder(returnedNote);
		if (returnedFields != null && returnedFields.trim().length() > 0) {
			msg.append("\n\n").append(getString(R.string.returned_check_questions));
			for (String f : returnedFields.split(",")) {
				if (f.trim().length() > 0) {
					msg.append("\n• ").append(session.questionLabel(f.trim()));
				}
			}
		}
		new AlertDialog.Builder(this).setTitle(R.string.returned_note_title).setMessage(msg.toString())
				.setPositiveButton(android.R.string.ok, null).show();
	}

	/** Writes the answers to the instance file and SQLite. */
	private boolean save(boolean complete) {
		try {
			if (wasSubmitted) {
				session.renewInstanceId(sentInstanceId);
				wasSubmitted = false;
			}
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
			String name = session.instanceName();
			if (name != null) {
				v.put(InstanceColumns.DISPLAY_NAME, name);
			}
			getContentResolver().update(instanceUri, v, null, null);
			if (complete) {
				removeUnusedMedia(xml);
			}
			return true;
		} catch (Exception e) {
			Log.e(TAG, "Could not save form", e);
			Toast.makeText(this, getString(R.string.form_save_failed) + " " + e.getMessage(), Toast.LENGTH_LONG).show();
			return false;
		}
	}
}
