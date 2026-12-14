package org.openhds.mobile.utilities;

import java.io.File;
import java.io.FileOutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

import org.openhds.mobile.FormsProviderAPI.FormsColumns;
import org.openhds.mobile.InstanceProviderAPI;
import org.openhds.mobile.InstanceProviderAPI.InstanceColumns;
import org.openhds.mobile.R;
import org.openhds.mobile.forms.FormEntryActivity;
import org.openhds.mobile.forms.FormStorage;
import org.openhds.mobile.model.Individual;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.DialogInterface;
import android.database.Cursor;
import android.net.Uri;
import android.util.Log;

/**
 * Consent capture: opens the "consent" form for one person, prefilled with the person and field worker.
 * The form goes to the form server like the other forms; the web app's ODK migration writes it to its
 * consent table (with the signature or thumbprint photo).
 */
public final class ConsentCapture {

	public static final String FORM_ID = "consent";
	private static final String TAG = "ConsentCapture";

	private ConsentCapture() {
	}

	static String subtext(String extId, String study) {
		return "consent:" + extId + "|" + study;
	}

	/** Opens the consent form for this person: a draft if there is one, otherwise a new form. */
	public static void open(final Activity a, final Individual person, final String fieldWorker, final String study) {
		if (person == null || person.getExtId() == null) {
			return;
		}
		Cursor c = a.getContentResolver().query(InstanceColumns.CONTENT_URI,
				new String[] { InstanceColumns._ID, InstanceColumns.STATUS, InstanceColumns.LAST_STATUS_CHANGE_DATE },
				InstanceColumns.JR_FORM_ID + "=? AND " + InstanceColumns.DISPLAY_SUBTEXT + "=?",
				new String[] { FORM_ID, subtext(person.getExtId(), study) }, InstanceColumns._ID + " DESC");
		long draft = -1;
		long lastDone = 0;
		if (c != null) {
			try {
				while (c.moveToNext()) {
					String st = c.getString(1);
					if (InstanceProviderAPI.STATUS_INCOMPLETE.equals(st)) {
						if (draft < 0) {
							draft = c.getLong(0);
						}
					} else if (lastDone == 0) {
						lastDone = c.getLong(2);
					}
				}
			} finally {
				c.close();
			}
		}
		if (draft >= 0) {
			a.startActivity(FormEntryActivity.editIntent(a, ContentUris.withAppendedId(InstanceColumns.CONTENT_URI, draft)));
			return;
		}
		if (lastDone > 0) {
			String when = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date(lastDone));
			new AlertDialog.Builder(a).setMessage(a.getString(R.string.consent_already, when))
					.setPositiveButton(R.string.consent_new, new DialogInterface.OnClickListener() {
						public void onClick(DialogInterface d, int w) {
							create(a, person, fieldWorker, study);
						}
					}).setNegativeButton(android.R.string.cancel, null).show();
			return;
		}
		create(a, person, fieldWorker, study);
	}

	private static void create(Activity a, Individual person, String fieldWorker, String study) {
		if (!formInstalled(a)) {
			new AlertDialog.Builder(a).setMessage(R.string.consent_form_missing)
					.setPositiveButton(android.R.string.ok, null).show();
			return;
		}
		String name = fullName(person);
		String today = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
		String xml = "<consent id=\"consent\"><start/><end/><deviceid/><individualId>" + esc(person.getExtId())
				+ "</individualId><individualName>" + esc(name) + "</individualName><fieldWorkerId>"
				+ esc(fieldWorker == null ? "" : fieldWorker) + "</fieldWorkerId><study>" + esc(study) + "</study><formVersion/>"
				+ "<consentDate>" + today + "</consentDate><status/><givenBy/><giverName/><method/><signature/>"
				+ "<thumbprint/><witnessName/><note/><processedByMirth/><meta><instanceID/></meta></consent>";
		try {
			FormStorage.init(a);
			String file = FORM_ID + "_" + person.getExtId().replaceAll("[^A-Za-z0-9_-]", "_") + "_" + System.currentTimeMillis();
			File dir = new File(FormStorage.instancesDir(), file);
			dir.mkdirs();
			File f = new File(dir, file + ".xml");
			FileOutputStream out = new FileOutputStream(f);
			try {
				out.write(xml.getBytes("UTF-8"));
			} finally {
				out.close();
			}
			ContentValues v = new ContentValues();
			v.put(InstanceColumns.DISPLAY_NAME, a.getString(R.string.consent_instance_name, name, person.getExtId()) + " · " + study);
			v.put(InstanceColumns.DISPLAY_SUBTEXT, subtext(person.getExtId(), study));
			v.put(InstanceColumns.JR_FORM_ID, FORM_ID);
			v.put(InstanceColumns.INSTANCE_FILE_PATH, f.getAbsolutePath());
			v.put(InstanceColumns.STATUS, InstanceProviderAPI.STATUS_INCOMPLETE);
			v.put(InstanceColumns.LAST_STATUS_CHANGE_DATE, System.currentTimeMillis());
			Uri uri = a.getContentResolver().insert(InstanceColumns.CONTENT_URI, v);
			a.startActivity(FormEntryActivity.editIntent(a, uri));
		} catch (Exception e) {
			Log.e(TAG, "Could not create the consent form", e);
		}
	}

	static String fullName(Individual p) {
		StringBuilder s = new StringBuilder();
		for (String part : new String[] { p.getFirstName(), p.getMiddleName(), p.getLastName() }) {
			if (part != null && part.trim().length() > 0 && !"UNK".equalsIgnoreCase(part.trim())) {
				if (s.length() > 0) {
					s.append(' ');
				}
				s.append(part.trim());
			}
		}
		return s.toString();
	}

	private static boolean formInstalled(Activity a) {
		Cursor c = a.getContentResolver().query(FormsColumns.CONTENT_URI, new String[] { FormsColumns._ID },
				FormsColumns.JR_FORM_ID + "=?", new String[] { FORM_ID }, null);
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
		return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
	}
}
