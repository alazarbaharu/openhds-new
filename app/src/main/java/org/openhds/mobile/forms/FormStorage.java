package org.openhds.mobile.forms;

import java.io.File;

import android.content.Context;

/**
 * Folders for form definitions and filled-in instances. Everything lives in the
 * app's own storage, so no "All files access" permission is needed.
 */
public final class FormStorage {

	private static File baseDir;

	private FormStorage() {
	}

	public static synchronized void init(Context context) {
		if (baseDir != null) {
			return;
		}
		File dir = context.getApplicationContext().getExternalFilesDir(null);
		if (dir == null) {
			dir = context.getApplicationContext().getFilesDir();
		}
		baseDir = dir;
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
		return new File(base(), "import-forms");
	}
}
