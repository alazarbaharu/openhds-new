package org.openhds.mobile.forms;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.util.Log;

/**
 * Folders for form definitions and filled-in instances. They live in the app's
 * private internal storage (not Android/data on the shared storage), so they
 * cannot be copied off the tablet over USB or read by other apps, and Android's
 * storage encryption protects them while the tablet is locked. Only the
 * import-forms folder stays on the shared storage, so forms can be dropped in.
 */
public final class FormStorage {

	private static File baseDir;
	private static File importBase;

	private FormStorage() {
	}

	public static synchronized void init(Context context) {
		if (baseDir != null) {
			return;
		}
		Context app = context.getApplicationContext();
		File external = app.getExternalFilesDir(null);
		baseDir = app.getFilesDir();
		importBase = external != null ? external : baseDir;
		if (external != null && !external.equals(baseDir)) {
			moveToPrivate(app, external, baseDir);
		}
		formsDir().mkdirs();
		instancesDir().mkdirs();
		importDir().mkdirs();
	}

	private static File base() {
		if (baseDir == null) {
			throw new IllegalStateException("FormStorage.init() was not called");
		}
		return baseDir;
	}

	/** Installed blank forms (XForm XML). */
	public static File formsDir() {
		return new File(base(), "forms");
	}

	/** Filled-in form instances, one folder per instance. */
	public static File instancesDir() {
		return new File(base(), "instances");
	}

	/**
	 * Drop updated or extra XForm XML files here (Android/data/org.openhds.mobile/files/import-forms)
	 * and they are installed the next time the app starts.
	 */
	public static File importDir() {
		base();
		return new File(importBase, "import-forms");
	}

	// ---- One-time move from Android/data (shared storage) to private storage ----

	/**
	 * Moves forms and instances saved by older versions out of the shared
	 * storage, and points the forms database at the new paths.
	 */
	private static void moveToPrivate(Context c, File from, File to) {
		String[] folders = { "forms", "instances" };
		boolean any = false;
		for (String f : folders) {
			File src = new File(from, f);
			if (!src.isDirectory()) {
				continue;
			}
			try {
				copyTree(src, new File(to, f));
				any = true;
			} catch (IOException e) {
				Log.e("FormStorage", "Could not move " + src + "; keeping it", e);
				return; // keep everything where it was; try again next start
			}
		}
		if (!any) {
			return;
		}
		// Paths may have been saved as /sdcard/..., /storage/emulated/0/... and so on,
		// so match on the part that is the same everywhere.
		String oldPrefix = "/Android/data/" + c.getPackageName() + "/files/";
		String newPrefix = to.getAbsolutePath() + "/";
		try {
			FormsDatabaseHelper helper = new FormsDatabaseHelper(c);
			SQLiteDatabase db = helper.getWritableDatabase();
			db.beginTransaction();
			try {
				repoint(db, FormsDatabaseHelper.INSTANCES_TABLE, org.openhds.mobile.InstanceProviderAPI.InstanceColumns.INSTANCE_FILE_PATH,
						oldPrefix, newPrefix);
				repoint(db, FormsDatabaseHelper.FORMS_TABLE, org.openhds.mobile.FormsProviderAPI.FormsColumns.FORM_FILE_PATH, oldPrefix,
						newPrefix);
				db.setTransactionSuccessful();
			} finally {
				db.endTransaction();
			}
			helper.close();
		} catch (RuntimeException e) {
			Log.e("FormStorage", "Could not update form paths; keeping the old files", e);
			return;
		}
		for (String f : folders) {
			deleteTree(new File(from, f));
		}
		Log.i("FormStorage", "Moved forms and instances to private storage");
	}

	private static void repoint(SQLiteDatabase db, String table, String column, String oldPrefix, String newPrefix) {
		Cursor cur = db.query(table, new String[] { "_id", column }, column + " LIKE ?",
				new String[] { "%" + oldPrefix + "%" }, null, null, null);
		try {
			while (cur.moveToNext()) {
				String path = cur.getString(1);
				ContentValues v = new ContentValues();
				v.put(column, newPrefix + path.substring(path.indexOf(oldPrefix) + oldPrefix.length()));
				db.update(table, v, "_id=?", new String[] { String.valueOf(cur.getLong(0)) });
			}
		} finally {
			cur.close();
		}
	}

	private static void copyTree(File src, File dst) throws IOException {
		if (src.isDirectory()) {
			dst.mkdirs();
			File[] kids = src.listFiles();
			if (kids != null) {
				for (File k : kids) {
					copyTree(k, new File(dst, k.getName()));
				}
			}
			return;
		}
		if (dst.exists() && dst.length() == src.length()) {
			return; // copied by an earlier, interrupted run
		}
		InputStream in = new FileInputStream(src);
		try {
			OutputStream out = new FileOutputStream(dst);
			try {
				byte[] b = new byte[65536];
				int n;
				while ((n = in.read(b)) != -1) {
					out.write(b, 0, n);
				}
			} finally {
				out.close();
			}
		} finally {
			in.close();
		}
	}

	private static void deleteTree(File f) {
		File[] kids = f.listFiles();
		if (kids != null) {
			for (File k : kids) {
				deleteTree(k);
			}
		}
		f.delete();
	}
}
