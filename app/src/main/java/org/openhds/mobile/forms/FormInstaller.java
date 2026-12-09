package org.openhds.mobile.forms;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.math.BigInteger;
import java.security.MessageDigest;

import org.javarosa.core.model.FormDef;
import org.javarosa.core.model.instance.TreeElement;
import org.openhds.mobile.FormsProviderAPI.FormsColumns;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.res.AssetManager;
import android.database.Cursor;
import android.util.Log;

/**
 * Installs blank forms: the ones bundled in assets/forms, plus any XML dropped
 * into {@link FormStorage#importDir()}. A form with the same jrFormId replaces
 * the installed one when its content changes.
 */
public final class FormInstaller {

	private static final String TAG = "FormInstaller";
	private static final String ASSET_DIR = "forms";

	private FormInstaller() {
	}

	/** Runs the install in a background thread. */
	public static void installAsync(final Context context) {
		final Context app = context.getApplicationContext();
		new Thread(new Runnable() {
			public void run() {
				try {
					installAll(app);
				} catch (Exception e) {
					Log.e(TAG, "Form install failed", e);
				}
			}
		}, "form-installer").start();
	}

	public static synchronized int installAll(Context context) throws IOException {
		FormStorage.init(context);
		int installed = 0;
		AssetManager assets = context.getAssets();
		String[] names = assets.list(ASSET_DIR);
		if (names != null) {
			for (String name : names) {
				if (!name.toLowerCase().endsWith(".xml")) {
					continue;
				}
				File target = new File(FormStorage.formsDir(), name);
				InputStream in = assets.open(ASSET_DIR + "/" + name);
				try {
					installed += install(context, in, target) ? 1 : 0;
				} finally {
					in.close();
				}
			}
		}
		File[] imports = FormStorage.importDir().listFiles();
		if (imports != null) {
			for (File f : imports) {
				if (!f.getName().toLowerCase().endsWith(".xml")) {
					continue;
				}
				File target = new File(FormStorage.formsDir(), f.getName());
				InputStream in = new FileInputStream(f);
				try {
					installed += install(context, in, target) ? 1 : 0;
				} finally {
					in.close();
				}
			}
		}
		return installed;
	}

	/** Copies the form to {@code target} and registers it. Returns true if anything changed. */
	private static boolean install(Context context, InputStream source, File target) throws IOException {
		byte[] bytes = readAll(source);
		String md5 = md5(bytes);
		ContentResolver resolver = context.getContentResolver();

		Cursor existing = resolver.query(FormsColumns.CONTENT_URI, new String[] { FormsColumns._ID },
				FormsColumns.MD5_HASH + "=? AND " + FormsColumns.FORM_FILE_PATH + "=?",
				new String[] { md5, target.getAbsolutePath() }, null);
		try {
			if (existing != null && existing.moveToFirst() && target.exists()) {
				return false; // unchanged
			}
		} finally {
			if (existing != null) {
				existing.close();
			}
		}

		FormDef def;
		try {
			def = FormEngine.loadForm(new java.io.ByteArrayInputStream(bytes));
		} catch (Exception e) {
			Log.e(TAG, "Skipping invalid form " + target.getName(), e);
			return false;
		}
		TreeElement root = def.getMainInstance().getRoot();
		String jrFormId = root.getAttributeValue(null, "id");
		if (jrFormId == null) {
			jrFormId = root.getName();
		}
		String version = root.getAttributeValue(null, "version");

		OutputStream out = new FileOutputStream(target);
		try {
			out.write(bytes);
		} finally {
			out.close();
		}

		ContentValues v = new ContentValues();
		v.put(FormsColumns.DISPLAY_NAME, def.getTitle() != null ? def.getTitle() : jrFormId);
		v.put(FormsColumns.JR_FORM_ID, jrFormId);
		v.put(FormsColumns.JR_VERSION, version);
		v.put(FormsColumns.FORM_FILE_PATH, target.getAbsolutePath());
		v.put(FormsColumns.MD5_HASH, md5);
		v.put(FormsColumns.DATE, System.currentTimeMillis());
		int updated = resolver.update(FormsColumns.CONTENT_URI, v, FormsColumns.JR_FORM_ID + "=?",
				new String[] { jrFormId });
		if (updated == 0) {
			resolver.insert(FormsColumns.CONTENT_URI, v);
		}
		Log.i(TAG, "Installed form " + jrFormId + " from " + target.getName());
		return true;
	}

	static byte[] readAll(InputStream in) throws IOException {
		java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
		byte[] buf = new byte[8192];
		int n;
		while ((n = in.read(buf)) != -1) {
			out.write(buf, 0, n);
		}
		return out.toByteArray();
	}

	private static String md5(byte[] bytes) {
		try {
			MessageDigest md = MessageDigest.getInstance("MD5");
			return String.format("%032x", new BigInteger(1, md.digest(bytes)));
		} catch (Exception e) {
			return String.valueOf(bytes.length);
		}
	}
}
